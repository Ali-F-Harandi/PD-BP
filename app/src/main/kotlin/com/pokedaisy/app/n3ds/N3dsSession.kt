package com.pokedaisy.app.n3ds

import okio.Path.Companion.toOkioPath
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.MotionEvent
import android.view.SurfaceHolder
import android.view.SurfaceView
import com.pokedaisy.app.GbaInput
import com.pokedaisy.app.PressKeeper
import com.pokedaisy.app.MgbaCore
import com.pokedaisy.app.companion.data.SnapshotView
import com.pokedaisy.app.companion.ui.OwnItemNames
import java.io.File

/**
 * A 3DS game in the game screen (PokeDaisyActivity, docs/3DS_GAMES_PLAN.md): Azahar on a thread of its own, drawing the
 * top screen into [topView] and the touch screen into [touchView] (the stage places both: DS LAYOUT's arrangement, the
 * floating window, the second display), the app's own input ([GbaInput]: the player's buttons, the touch controls) and
 * the circle pad, speed, states, and the companion's snapshot once a second (PARTY / BAG, [Gen6Reader]).
 *
 * Azahar keeps one game per process and is set up once ([N3dsNative.init]); this boots it when both surfaces are there
 * and stops it in [stop]. A pause holds it between two frames ([N3dsNative.setPaused]), the surfaces may come and go
 * meanwhile.
 */
class N3dsSession(
    context: Context,
    val rom: File,
    val titleId: Long,
    private val input: GbaInput,
    /** The companion's snapshot, on the UI thread. */
    private val onSnapshot: (SnapshotView) -> Unit,
    /** The game stopped by itself (an error status) or after [stop], on the UI thread: Azahar's status, 0 = fine. */
    private val onEnded: (Int) -> Unit,
    /** The stage lays [touchView] out now; false = boot with the top surface alone (both screens on it). */
    private val wantsTouchSurface: () -> Boolean = { true },
    /** The game's scene changed ([scene]), on the UI thread. */
    private val onScene: (Gen6Reader.Scene) -> Unit = {},
    /** The battle's state changed ([battle]: its menu, the battlers), on the UI thread. */
    private val onBattle: (Gen6Reader.Battle?) -> Unit = {},
    /** The top screen in the field, every few seconds (the backdrop of the game's own screens), on the UI thread. */
    private val onFieldShot: (android.graphics.Bitmap) -> Unit = {},
    /** Whether that backdrop can show now (one screen held sideways): no picture is taken otherwise. Any thread. */
    private val wantsFieldShots: () -> Boolean = { true },
    /** [fieldHeld] changed (the UI thread). */
    private val onFieldHeld: (Boolean) -> Unit = {},
    /** A keep-away spray nearly out on the field (its steps left, [com.pokedaisy.app.companion.data.RepelRefill.REFILL_AT] or
     * fewer), on the UI thread: each count once, ten times a second, so AUTO REFILL is in time at 4x too. */
    private val onRepelLow: (Int) -> Unit = {},
    /** The core it runs on (3DS CORE, [N3dsNative.chosen]): bound on the game thread before the boot. */
    val core: com.pokedaisy.app.companion.N3dsCore = com.pokedaisy.app.companion.N3dsCore.AZAHAR,
    /**
     * The save's work before the boot ([N3dsSaves.importIfNewer], [N3dsSaves.prepare]), on the game thread once the game
     * before this one has stopped: never on the UI thread, where a slow SD card froze the app as the game opened (an ANR
     * in 1.7.2 beta 5). False = don't boot (it says why itself).
     */
    private val beforeBoot: () -> Boolean = { true },
) {
    val topView = SurfaceView(context)
    /** Over the top screen when it floats in (ONE SCREEN): drawn above the other surfaces. */
    val touchView = SurfaceView(context).apply { setZOrderMediaOverlay(true) }

    private val ui = Handler(Looper.getMainLooper())
    private val userDir = N3dsSaves.root(context).absolutePath
    private val appFiles = context.filesDir
    @Volatile private var topReady = false
    @Volatile private var touchReady = false
    private var thread: Thread? = null
    @Volatile private var running = false
    @Volatile private var paused = false

    val started get() = thread != null
    /** This game's core is bound ([N3dsNative.use], on the game thread): its natives can be called. Until then (a 3DS
     * game opened straight into a new process loads the library first) a call to one would crash. */
    @Volatile private var coreReady = false

    /** Booted with the main surface alone ([wantsTouchSurface] false: a phone held upright): Azahar draws both screens on
     * [topView], one over the other, and the touch screen is its lower part. Set as the game starts; fixed until it stops. */
    @Volatile var oneSurface = false
        private set

    init {
        topView.holder.addCallback(surfaceCallback(0) { topReady = it })
        touchView.holder.addCallback(surfaceCallback(1) { touchReady = it })
        touchView.setOnTouchListener { _, e -> touch(e); true }
        // Both screens on the main surface: a tap there is the touch screen's where Azahar drew it (one elsewhere is
        // ignored by Azahar). Until 1.7.0 beta 2 nothing took them: upright, the touch screen did nothing (a player's
        // report). With two surfaces the touches go on through to the stage, as before.
        topView.setOnTouchListener { _, e -> if (oneSurface) { touch(e, 0); true } else false }
    }

    private fun surfaceCallback(which: Int, ready: (Boolean) -> Unit) = object : SurfaceHolder.Callback {
        override fun surfaceCreated(holder: SurfaceHolder) = Unit
        override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
            // A stopped session's views go after it's down, while the next game may already own the native surfaces.
            if (retired) return
            // Only to this game's core once it's bound: before that the natives aren't registered (a 3DS game opened
            // straight into a new process crashed here) and the game thread hands the surfaces over after binding.
            // Ready first, so one of the two always does.
            ready(true)
            if (N3dsNative.bound == core) N3dsNative.setSurface(which, holder.surface)
            maybeStart()
        }
        override fun surfaceDestroyed(holder: SurfaceHolder) {
            ready(false)
            if (!retired && N3dsNative.bound == core) N3dsNative.setSurface(which, null)
        }
    }

    /** Stopped for good: its surface callbacks no longer touch the native surfaces (the next game's by then). */
    @Volatile private var retired = false

    /** The game thread ended before the core was up (the save's work refused the boot, no core, left meanwhile):
     * nothing will come up, so [loadStateWhenUp] stops waiting. */
    @Volatile var gaveUp = false
        private set

    /** Asked for by the activity once the game should play; it starts when both surfaces are there. */
    @Volatile private var wanted = false

    fun start() {
        wanted = true
        // A pause before the game thread started (the activity paused while it booted) must not outlive the start:
        // the sampler and the scene reader skip their work while [paused].
        if (started) setPaused(false) else { paused = false; maybeStart() }
    }

    /** The stage placed or dropped [touchView]: a game waiting on its surfaces may start now. */
    fun surfacesChanged() = maybeStart()

    private fun maybeStart() {
        if (!wanted || thread != null || !topReady || (wantsTouchSurface() && !touchReady)) return
        oneSurface = !(wantsTouchSurface() && touchReady)
        running = true
        thread = Thread({
            // The game before this one may still be shutting down ([stop]): Azahar is one per process.
            // (Its RESUME GAMES' state comes first: a few seconds more at most.)
            runCatching { stopping?.join(STOP_WAIT_MS * 3) }
            // A failure there refuses the boot: a save left without its format file or its backup must not boot.
            // Left meanwhile (stop gives up waiting for a core that never came): nothing boots either.
            if (!runCatching(beforeBoot).getOrElse { Log.w(TAG, "the save's work before the boot failed", it); false } || retired) {
                running = false
                gaveUp = true
                return@Thread
            }
            // 3DS CORE: this game's core gets the natives (docs/plans/azahar-rf-core.md). The surfaces went to the core
            // bound before (surfaceChanged on the UI thread): that one lets them go, this one takes them.
            if (N3dsNative.bound != core) {
                if (N3dsNative.bound != null) { N3dsNative.setSurface(0, null); N3dsNative.setSurface(1, null) }
                if (!N3dsNative.use(core)) {
                    running = false
                    gaveUp = true
                    Log.w(TAG, "${core.label} isn't here")
                    ui.post { onEnded(CORE_MISSING) }
                    return@Thread
                }
                if (topReady) N3dsNative.setSurface(0, topView.holder.surface)
                if (touchReady) N3dsNative.setSurface(1, touchView.holder.surface)
            }
            if (retired) { // left while the core was loading: stop didn't wait for it
                running = false
                gaveUp = true
                return@Thread
            }
            coreReady = true
            // A pause asked for while the core was loading.
            if (paused) N3dsNative.setPaused(true)
            // EXPAND and BATTLE ZOOM, set before the core was bound (held until now: applyWide waits for coreReady).
            applyWide()
            // The helpers call the core from their first pass (the pump's buttons, the reads): only once it's bound.
            pump.start()
            sampler.start()
            scenes.start()
            camera.start()
            N3dsNative.init(userDir)
            N3dsNative.setResolution(resolution)
            N3dsNative.setSpeed(speed)
            applyVolume()
            applyCheats()
            com.pokedaisy.app.GameVolume.addListener(volumeListener)
            // The game's own texture pack, when the player added one (the library's TEXTURE PACK).
            val texturePack = N3dsTexturePack.installed(java.io.File(userDir), titleId) != null
            N3dsNative.setCustomTextures(texturePack)
            com.pokedaisy.app.CrashReports.n3dsSettings(resolution, texturePack, oneSurface)
            val result = N3dsNative.run(rom.absolutePath, ONE_SURFACE_LAYOUT, !oneSurface)
            running = false
            Log.i(TAG, "game ended: $result")
            if (result == N3dsNative.STATUS_DEVICE_LOST) {
                Log.w("pokedaisy/diag", "3ds: the GPU driver lost the device, the game stopped")
                com.pokedaisy.app.CrashReports.nonFatal("3DS: GPU device lost")
            } else if (result != 0) {
                Log.w("pokedaisy/diag", "3ds: the game stopped by itself, status $result")
            }
            ui.post { onEnded(result) }
        }, "pokedaisy-n3ds").also { it.start() }
    }

    /** Paused by the activity ([setPaused]): it's in the background. */
    val pausedNow get() = paused

    fun setPaused(p: Boolean) {
        paused = p
        if (coreReady) N3dsNative.setPaused(p)
    }

    /**
     * RESUME GAMES' state ([N3dsResume]) into [file] now, on the calling thread (never the UI's): Azahar's state and,
     * beside it, the digest of the save in [saveFolder] and this game's core. Under the camera's lock like [saveState],
     * so two never meet in Azahar's one request slot. False when Azahar took none (still booting, its async work running,
     * a lost GPU): what was there before stays, with its own digest.
     */
    private fun writeResume(file: File, saveFolder: File): Boolean {
        if (!coreReady) return false
        file.parentFile?.mkdirs()
        val before = runCatching { N3dsResume.digest(saveFolder) }.getOrNull()
        val ok = synchronized(cameraLock) {
            cameraRestore()
            N3dsNative.saveState(file.absolutePath)
        }
        // The state from before stays: a report's log then says why the game opened further back.
        if (!ok) { Log.w(TAG, "resume state not written, the one before stays"); return false }
        return runCatching { N3dsResume.note(file, saveFolder, core.name, before) }
            .getOrElse { Log.w(TAG, "resume digest failed", it); N3dsResume.drop(file); false }
    }

    /** AUTO STATE: the resume state every this much play (ms; 0 = off), written to [autoStateTarget]'s file. */
    @Volatile var autoStateEveryMs = 0L
    /** The resume state's file and the save folder it goes with ([writeResume]'s), null = RESUME GAMES is off. */
    @Volatile var autoStateTarget: (() -> Pair<File, File>?)? = null
    private var autoStatePlayMs = 0L
    private var autoStateTickAt = 0L

    /** AUTO STATE, once a sample: the play since the last one counted (a pause doesn't), the state written as it's due. The
     * GBA and DS games' own is EmulatorEngine.autoState; a 3DS game had none, and a graphics driver that gives up on it
     * (Crashlytics, 1.7.1-beta: five players) took everything since the last in-game save. */
    private fun autoState() {
        val now = android.os.SystemClock.elapsedRealtime()
        val since = if (autoStateTickAt == 0L) 0L else (now - autoStateTickAt).coerceIn(0L, AUTO_STATE_MAX_GAP_MS)
        autoStateTickAt = now
        val every = autoStateEveryMs
        if (every <= 0L || paused || !running || retired) return
        autoStatePlayMs += since
        if (autoStatePlayMs < every) return
        autoStatePlayMs = 0L
        val (file, saveFolder) = autoStateTarget?.invoke() ?: return
        val ok = runCatching { writeResume(file, saveFolder) }.getOrDefault(false)
        Log.i(TAG, "auto state: $ok in ${android.os.SystemClock.elapsedRealtime() - now} ms")
        autoStateTickAt = android.os.SystemClock.elapsedRealtime()
    }

    /** [writeResume] off the UI thread: the game goes to the background (it may not come back if Android needs the memory). */
    fun saveResume(file: File, saveFolder: File) {
        if (!coreReady) return
        Thread({ writeResume(file, saveFolder) }, "pokedaisy-n3ds-resume").start()
    }

    /** Stops the game for good (the activity leaves it); blocks until Azahar has shut down, a few seconds at most.
     * [resume]: RESUME GAMES' state and the save folder it's taken over, written first ([writeResume]). */
    fun stop(resume: Pair<File, File>? = null, after: () -> Unit = {}) {
        retired = true
        wanted = false
        running = false
        com.pokedaisy.app.GameVolume.removeListener(volumeListener)
        OwnItemNames.lookup = null
        com.pokedaisy.app.companion.data.itemIconLookup = null
        com.pokedaisy.app.companion.data.ownSpeciesNames = null
        com.pokedaisy.app.companion.data.monIconLookup = null
        com.pokedaisy.app.companion.data.ownMoveFacts = null
        com.pokedaisy.app.companion.data.OwnTypeChart.names = emptyMap()
        com.pokedaisy.app.companion.data.OwnTypeChart.chart = emptyMap()
        ui.post { com.pokedaisy.app.companion.ui.XyMapNow.spot = null; com.pokedaisy.app.companion.ui.XyMapNow.places = emptyList(); com.pokedaisy.app.companion.ui.XyDexNow.rows = emptyList(); com.pokedaisy.app.companion.ui.XyDexNow.machineItems = emptySet(); com.pokedaisy.app.companion.ui.XyDexNow.bagItems = emptySet(); com.pokedaisy.app.companion.ui.XyDexNow.detail = null; com.pokedaisy.app.companion.ui.XyGuideNow.ready = false; com.pokedaisy.app.companion.ui.XyGuideNow.wild = emptyList(); com.pokedaisy.app.companion.ui.XyGuideNow.bosses = emptyList(); com.pokedaisy.app.companion.ui.XyBattleNow.foeRead = false }
        val game = thread ?: run { after(); return }
        thread = null
        // Off the UI thread (2026-11-29: a switch to another 3DS game froze the UI up to 5 s while Azahar shut down,
        // and a key press meanwhile was an ANR). The next game's thread waits for it ([stopping]); [after] (dropping
        // the views it draws into) runs on the UI thread once it's down.
        stopping = Thread({
            // Left while the core was still loading: its natives come with the bind, so wait for it (or the game
            // thread giving up) before asking it to stop. RESUME GAMES' state only from a game still running (one
            // that ended, a lost GPU's, left nothing to trust).
            val until = android.os.SystemClock.uptimeMillis() + STOP_WAIT_MS
            while (!coreReady && game.isAlive && android.os.SystemClock.uptimeMillis() < until) runCatching { Thread.sleep(10) }
            if (coreReady && resume != null && game.isAlive) runCatching { writeResume(resume.first, resume.second) }
            if (coreReady) N3dsNative.stop()
            runCatching { game.join(STOP_WAIT_MS) }
            ui.post(after)
        }, "pokedaisy-n3ds-stop").also { it.start() }
    }

    // ---- input ---------------------------------------------------------------------------------------------------

    /** The left stick as the circle pad, and the hat as the D-pad (the app's own input turns the stick into it too). */
    fun onMotion(event: MotionEvent) {
        fun dead(v: Float) = if (kotlin.math.abs(v) < STICK_DEAD) 0f else v
        val sx = dead(event.getAxisValue(MotionEvent.AXIS_X))
        val sy = dead(event.getAxisValue(MotionEvent.AXIS_Y))
        // The circle pad goes to the game from the input pump, turned with the camera ([stickTurn]).
        stickX = sx
        stickY = -sy
        // The right stick (most pads Z / RZ, some RX / RY): the field camera's turn and tilt.
        fun axis(a: Int, b: Int): Float {
            val va = event.getAxisValue(a)
            val vb = event.getAxisValue(b)
            return dead(if (kotlin.math.abs(va) >= kotlin.math.abs(vb)) va else vb)
        }
        lookX = axis(MotionEvent.AXIS_Z, MotionEvent.AXIS_RX)
        lookY = -axis(MotionEvent.AXIS_RZ, MotionEvent.AXIS_RY)
        input.setAxes(GbaInput.axisBits(0f, 0f, event.getAxisValue(MotionEvent.AXIS_HAT_X), event.getAxisValue(MotionEvent.AXIS_HAT_Y)))
    }

    /** The app's key mask ([GbaInput.mask]: GBA bits, the DS's X / Y) as the 3DS's buttons. */
    private fun buttons(mask: Int): Int {
        var b = 0
        if (mask and com.pokedaisy.app.companion.data.CoreKey.A != 0) b = b or N3dsNative.Button.A
        if (mask and com.pokedaisy.app.companion.data.CoreKey.B != 0) b = b or N3dsNative.Button.B
        if (mask and com.pokedaisy.app.companion.data.CoreKey.X != 0) b = b or N3dsNative.Button.X
        if (mask and com.pokedaisy.app.companion.data.CoreKey.Y != 0) b = b or N3dsNative.Button.Y
        if (mask and com.pokedaisy.app.companion.data.CoreKey.UP != 0) b = b or N3dsNative.Button.UP
        if (mask and com.pokedaisy.app.companion.data.CoreKey.DOWN != 0) b = b or N3dsNative.Button.DOWN
        if (mask and com.pokedaisy.app.companion.data.CoreKey.LEFT != 0) b = b or N3dsNative.Button.LEFT
        if (mask and com.pokedaisy.app.companion.data.CoreKey.RIGHT != 0) b = b or N3dsNative.Button.RIGHT
        if (mask and com.pokedaisy.app.companion.data.CoreKey.L != 0) b = b or N3dsNative.Button.L
        if (mask and com.pokedaisy.app.companion.data.CoreKey.R != 0) b = b or N3dsNative.Button.R
        if (mask and com.pokedaisy.app.companion.data.CoreKey.START != 0) b = b or N3dsNative.Button.START
        if (mask and com.pokedaisy.app.companion.data.CoreKey.SELECT != 0) b = b or N3dsNative.Button.SELECT
        return b
    }

    // The input every 4 ms: Azahar's HID reads our bits once a frame, the app's input has no listener of its own. A
    // press the hotkeys held back and let go (START / SELECT of a chord: GbaInput.tapMask) lasts a number of game frames,
    // so it's ticked once a 60 Hz frame here (every 4th pass), as the GBA / DS engine ticks it once a frame.
    /** When X last went down ([Gen6Reader.menuFromX]: Sun / Moon's X menu needs it). */
    @Volatile private var xPressedAt = 0L
    @Volatile private var stickX = 0f
    @Volatile private var stickY = 0f
    private var lastPadX = Float.NaN
    /** When the player last pressed or held a button or the circle pad (uptime ms): the field's picture waits for them
     * to stand still. */
    @Volatile private var inputActiveAt = 0L
    /** A direction was held since the last sample (the HUD's FADE WHILE WALKING). */
    @Volatile private var headed = false
    private var lastPadY = Float.NaN

    private val pump = Thread({
        var last = -1
        var pass = 0
        // Three 60 Hz frames a press at least and two between two, in this loop's 4 ms.
        input.setPressTicks(PressKeeper.MIN_TICKS * 4, PressKeeper.GAP_TICKS * 4)
        var tap = 0
        while (running) {
            if (pass++ % 4 == 0) tap = input.tapMask()
            val now = buttons(input.frameMask() or tap)
            if (now != last) {
                if (now and N3dsNative.Button.X != 0 && (last == -1 || last and N3dsNative.Button.X == 0)) xPressedAt = android.os.SystemClock.uptimeMillis()
                N3dsNative.setButtons(now)
                last = now
            }
            // The circle pad turned as the camera is ([stickTurn]): up walks away from it, as in a modern game.
            val turn = Math.toRadians((stickTurn * STICK_TURN_SIGN).toDouble())
            val c = kotlin.math.cos(turn).toFloat()
            val sn = kotlin.math.sin(turn).toFloat()
            // A controller's stick, else the touch controls' (their y runs down).
            val (sx, sy) = if (stickX != 0f || stickY != 0f) stickX to stickY else input.touchStickX to -input.touchStickY
            val px = sx * c - sy * sn
            val py = sx * sn + sy * c
            if (px != lastPadX || py != lastPadY) { N3dsNative.setStick(px, py); lastPadX = px; lastPadY = py }
            if (px != 0f || py != 0f || now and (N3dsNative.Button.UP or N3dsNative.Button.DOWN or N3dsNative.Button.LEFT or N3dsNative.Button.RIGHT) != 0) headed = true
            if (now != 0 || px != 0f || py != 0f) inputActiveAt = android.os.SystemClock.uptimeMillis()
            try { Thread.sleep(4) } catch (_: InterruptedException) { break }
        }
    }, "pokedaisy-n3ds-input")

    private fun touch(e: MotionEvent, which: Int = 1) {
        if (!coreReady) return
        val action = when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> N3dsNative.TOUCH_DOWN
            MotionEvent.ACTION_MOVE -> N3dsNative.TOUCH_MOVE
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> N3dsNative.TOUCH_UP
            else -> return
        }
        N3dsNative.touch(which, e.x.toInt(), e.y.toInt(), action)
    }

    /** A finger left down on the touch screen when it went away would stay down in the game. */
    fun releaseTouch() {
        if (coreReady) N3dsNative.touch(1, 0, 0, N3dsNative.TOUCH_UP)
    }

    // ---- speed and states ----------------------------------------------------------------------------------------

    /** 3DS RESOLUTION: the game drawn at this many times the console's own (Azahar's resolution factor). Set before the
     * game starts ([setResolution] changes it while it runs: Azahar reads the factor as it draws). */
    @Volatile var resolution: Int = com.pokedaisy.app.companion.n3dsResolutionDefault()
        private set

    fun setResolution(scale: Int) {
        resolution = scale
        if (coreReady) N3dsNative.setResolution(scale)
    }

    /** SOUND > GAME VOLUME / MUTE GAME reach Azahar's own output (the GBA / DS engine's audio track isn't playing). A
     * core built before the call existed is left at full volume. */
    private fun applyVolume() {
        runCatching { N3dsNative.setVolume(n3dsVolume(com.pokedaisy.app.GameVolume.gain)) }
    }
    private val volumeListener: () -> Unit = { if (running) applyVolume() }

    /** CHEATS: the codes that are on ([com.pokedaisy.app.cheats.N3dsCheats.codes]), before the game starts or while it
     * runs (Azahar takes them between two frames). */
    fun setCheats(codes: List<String>) {
        cheats = codes
        if (coreReady) applyCheats()
    }
    @Volatile private var cheats: List<String> = emptyList()
    private fun applyCheats() {
        runCatching { N3dsNative.setCheats(cheats.toTypedArray()) }.onFailure { Log.w(TAG, "cheats", it) }
    }

    /** Fast-forward at [percent] of real time (100 = normal, 0 = flat out). */
    fun setSpeed(percent: Int) {
        speed = percent
        if (coreReady) N3dsNative.setSpeed(percent)
    }

    /** The speed asked for last, which a game that hasn't started yet takes as it starts (GAME SPEED is kept per game). */
    @Volatile private var speed = 100

    /** Off the UI thread: Azahar takes / loads it between two frames. [done] on the UI thread. */
    fun saveState(file: File, done: (Boolean) -> Unit) {
        if (!coreReady) return done(false)
        file.parentFile?.mkdirs()
        Thread {
            // A state keeps the game's own camera: the pulled-back distance comes off for the save and goes back after.
            val ok = synchronized(cameraLock) {
                cameraRestore()
                N3dsNative.saveState(file.absolutePath)
            }
            ui.post { done(ok) }
        }.start()
    }

    /** The top screen as it shows now, [width] px wide, into [dest] (a state's thumbnail, as the GBA games' are):
     * Azahar's own screenshot of the next frame, off the UI thread. (A PixelCopy of the surface came out see-through:
     * Azahar's frames carry alpha 0.) */
    fun writeThumb(dest: File, width: Int = 160) {
        if (!coreReady) return
        Thread {
            val h = width * 3 / 5
            val px = screenshot(width, h) ?: return@Thread
            runCatching {
                val bmp = android.graphics.Bitmap.createBitmap(px, width, h, android.graphics.Bitmap.Config.ARGB_8888)
                dest.outputStream().use { bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 90, it) }
                bmp.recycle()
            }.onFailure { Log.w(TAG, "thumb write failed", it) }
        }.start()
    }

    fun loadState(file: File, done: (Boolean) -> Unit) {
        if (!coreReady || !file.isFile) return done(false)
        Thread { val ok = N3dsNative.loadState(file.absolutePath); if (ok) stateLoaded(); ui.post { done(ok) } }.start()
    }

    /** [loadState] once the game has booted (Azahar takes no state before that): tried every [RETRY_MS] for up to
     * [BOOT_WAIT_MS]; [done] on the UI thread. For a game restarted where it was ([PokeDaisyActivity]'s turn). [check]
     * first, once, after the save's work before the boot: false loads nothing. A boot that gave up ([gaveUp]) ends the wait. */
    fun loadStateWhenUp(file: File, check: (() -> Boolean)? = null, done: (Boolean) -> Unit) {
        if (!file.isFile) return done(false)
        Thread {
            val until = android.os.SystemClock.uptimeMillis() + BOOT_WAIT_MS
            var ok = false
            var checked = check == null
            while (!ok && !retired && !gaveUp && android.os.SystemClock.uptimeMillis() < until) {
                // [check] once the save's work before the boot is done (an edited copy brought in): coreReady comes after it.
                if (!checked && coreReady) {
                    checked = true
                    if (!runCatching(check!!).getOrDefault(false)) break
                }
                ok = checked && coreReady && running && N3dsNative.loadState(file.absolutePath)
                if (!ok) Thread.sleep(RETRY_MS)
            }
            if (ok) stateLoaded()
            ui.post { done(ok) }
        }.start()
    }

    // ---- the game's scene (what its touch screen shows) -----------------------------------------------------------

    /** What the game's screens show now ([Gen6Reader.sceneOf]), read ten times a second; [onScene] hears a change. */
    @Volatile var scene: Gen6Reader.Scene = Gen6Reader.Scene.FIELD
        private set
    private var sceneTold = false

    /** The field camera may be pulled back (the app's ZOOM): the game is on its field (its module loaded, not the
     * title's default FIELD), the X menu over it included. */
    @Volatile var zoomable = false
        private set

    /** The game's addresses: the cart's own ([Gen6Reader.configFor]), or with an update installed where [findGame] found them. */
    @Volatile private var config: Gen6Reader.Config? = Gen6Reader.configFor(titleId)
    private var moduleFound = false
    private var dataFound = false
    private var moduleAt = 0
    private var dataShift = 0
    private var searchedAt = 0L

    /**
     * An update installed in Azahar moves the game's data: until the static module and a loaded save are where [config] says,
     * they're looked for nearby ([Gen6Reader.findModule] / [Gen6Reader.findShift]), every [FIND_GAME_MS]. On the sampling
     * thread. A new game without a Pokémon yet just keeps being looked for.
     */
    private fun findGame() {
        val c = Gen6Reader.configFor(titleId) ?: return
        val now = android.os.SystemClock.uptimeMillis()
        if (moduleFound && dataFound || now - searchedAt < FIND_GAME_MS) return
        searchedAt = now
        if (!moduleFound && c.staticModule != 0) Gen6Reader.findModule(c, gameMemory)?.let { at ->
            moduleFound = true
            moduleAt = at
        }
        if (!dataFound) Gen6Reader.findShift(c, gameMemory)?.let { by ->
            dataFound = true
            dataShift = by
        }
        val next = Gen6Reader.updated(c, dataShift, if (moduleFound) moduleAt else c.staticModule)
        if (next == config) return
        config = next
        com.pokedaisy.app.Diagnostics.note(Log.INFO, com.pokedaisy.app.Diagnostics.TAG,
            "3ds game: not where it's mapped (an update?): data %+d, module 0x%08X (mapped 0x%08X)".format(dataShift, next.staticModule, c.staticModule))
    }

    /** The game holds the player on the field ([Gen6Reader.Config.fieldHold]): its text box may be up; [onFieldHeld]. */
    @Volatile var fieldHeld = false
        private set
    private var freeReads = 0

    /** WILD ENCOUNTERS ([N3dsWild]): the player's setting, asked by the scene loop, as the field's module comes back with the cart's table. */
    @Volatile var wantsWild: () -> Boolean = { true }
    val wildSupported: Boolean get() = N3dsWild.tableFor(Gen6Reader.configFor(titleId)) != null
    private var wildAt = 0
    private var wildLookedAt = 0L

    /** On the field: the table as the player wants it. A miss at its known place looks around it, every two seconds at most. */
    private fun keepWild(t: N3dsWild.Table) {
        fun at(a: Int) = N3dsNative.readMemory(intArrayOf(a, t.bytes.size))?.takeIf { it.size == t.bytes.size }
        fun known(b: ByteArray?) = b != null && (b.contentEquals(t.bytes) || b.contentEquals(t.off))
        if (wildAt == 0) wildAt = t.address
        var now = at(wildAt)
        if (!known(now)) {
            val ms = android.os.SystemClock.uptimeMillis()
            if (ms - wildLookedAt < WILD_LOOK_MS) return
            wildLookedAt = ms
            val from = t.address - N3dsWild.WINDOW
            val around = N3dsNative.readMemory(intArrayOf(from, 2 * N3dsWild.WINDOW)) ?: return
            wildAt = N3dsWild.find(t, from, around) ?: return
            now = at(wildAt)
        }
        val on = wantsWild()
        val want = N3dsWild.change(t, now ?: return, on) ?: return
        val ok = N3dsNative.writeMemory(wildAt, want)
        com.pokedaisy.app.Diagnostics.note(Log.INFO, com.pokedaisy.app.Diagnostics.TAG, "3ds wild encounters ${if (on) "on" else "off"}: ${if (ok) "set" else "not written"}")
    }

    private val scenes = Thread({
        var lastModules: String? = null
        // A change counts once two reads in a row agree (between two screens the modules come and go). Out of one of
        // the game's screens, the field counts only after a second of it: on the way back to the X menu the field's
        // module loads about a second before the menu is set again (the window went away and came back).
        var seen: Gen6Reader.Scene? = null
        var streak = 0
        var pass = 0
        var fieldReads = 0
        var shotAtRead = -1   // fieldReads at the last field picture since the field came back (-1: none yet)
        while (running) {
            val config = this.config?.takeIf { it.staticModule != 0 } ?: break
            if (!paused) {
                val modules = N3dsNative.modules(config.staticModule)
                if (modules != null) {
                    if (modules != lastModules) { Log.d(TAG, "modules: ${modules.replace('\n', ',')}"); lastModules = modules }
                    val onField = modules.split('\n').contains(config.fieldModule)
                    if (onField) N3dsWild.tableFor(config)?.let { keepWild(it) }
                    val menu = if (onField) fieldMenu(config) else null
                    val now = Gen6Reader.menuFromX(config, scene, Gen6Reader.sceneOf(modules, menu, config),
                        android.os.SystemClock.uptimeMillis() - xPressedAt)
                    streak = if (now == seen) streak + 1 else 1
                    val needed = when {
                        scene == Gen6Reader.Scene.SCREEN && now == Gen6Reader.Scene.FIELD -> SCREEN_TO_FIELD_READS
                        // Save's question going (back to the menu) leaves the menu unset for a read or two.
                        scene == Gen6Reader.Scene.MENU && now == Gen6Reader.Scene.FIELD -> 3
                        else -> 2
                    }
                    // (The first scene read is told too: the field is the default, so it wouldn't be a change.)
                    if (now != null && (now != scene || !sceneTold) && streak >= needed) {
                        scene = now
                        sceneTold = true
                        applyWide()
                        Log.i(TAG, "scene: $now")
                        ui.post { onScene(now) }
                    }
                    seen = now
                    // The game holding the player (talking, a scene, a door): the HUD's bottom row steps away at once and
                    // comes back after a few free reads (no blink between two lines or through a door).
                    val holdAt = if (onField && config.fieldHold != 0) Gen6Reader.chained(config.fieldHold, config.fieldHoldPath, ::readInt) else null
                    val heldNow = holdAt != null &&
                        (N3dsNative.readMemory(intArrayOf(holdAt, 4))?.takeIf { it.size == 4 }?.let { Gen6Reader.holdsField(config, it[0].toInt()) } == true)
                    freeReads = if (heldNow) 0 else freeReads + 1
                    val held = heldNow || freeReads < FIELD_FREE_READS
                    if (held != fieldHeld) { fieldHeld = held; ui.post { onFieldHeld(held) } }
                    // ZOOM's say: the field's module up and the scene the field (or the X menu over it).
                    val canZoom = onField &&
                        (scene == Gen6Reader.Scene.FIELD || scene == Gen6Reader.Scene.MENU)
                    zoomable = canZoom
                    readBattle(config, if (modules.split('\n').contains(config.battleModule)) modules else null)
                    watchRepel(config)
                }
                // Each picture makes Azahar render the frame again and wait for the whole GPU on the game's thread (a
                // hitch: on an Odin 3 Pro too, a micro stutter every few seconds while walking, Discord 1.7.0): taken only
                // where it can show, a second after the field came back, then every FIELD_SHOT_EVERY reads, each once the
                // player stands still (no button or circle pad for FIELD_SHOT_IDLE_MS), where a frame shown twice can't be
                // seen, or FIELD_SHOT_LATE reads past its time.
                if (scene == Gen6Reader.Scene.FIELD) fieldReads++ else { fieldReads = 0; shotAtRead = -1 }
                val overdue = if (shotAtRead < 0) fieldReads - FIELD_SHOT_FIRST else fieldReads - shotAtRead - FIELD_SHOT_EVERY
                val still = android.os.SystemClock.uptimeMillis() - inputActiveAt >= FIELD_SHOT_IDLE_MS
                if (fieldReads > 0 && overdue >= 0 && (still || overdue >= FIELD_SHOT_LATE) && wantsFieldShots()) {
                    fieldShot()
                    shotAtRead = fieldReads
                }
                pass++
                if (com.pokedaisy.app.BuildConfig.DEBUG) debugCommands(pass % FIELD_SHOT_EVERY == 1)
            }
            try { Thread.sleep(SCENE_MS) } catch (_: InterruptedException) { break }
        }
    }, "pokedaisy-n3ds-scene")

    /**
     * Debug builds: also `files/debug/n3ds_cmd`, lines of `poke <hex address> <hex bytes>` (written into the game's
     * memory) and `shot <name>` (the touch screen at 320 x 240 into `files/debug/<name>.png`), run in order, then
     * `n3ds_cmd.done` written (what adb waits for). How Pokemon X's party icons were read off the game.
     */
    private fun debugCommands(dumpTurn: Boolean) {
        val dir = File(userDir).parentFile?.let { File(it, "debug") } ?: return
        val cmd = File(dir, "n3ds_cmd")
        if (cmd.isFile) {
            val lines = runCatching { cmd.readLines() }.getOrDefault(emptyList())
            cmd.delete()
            for (line in lines) {
                val p = line.trim().split(Regex("\\s+"))
                when (p.getOrNull(0)) {
                    "poke" -> if (p.size == 3) {
                        val data = p[2].chunked(2).map { it.toInt(16).toByte() }.toByteArray()
                        N3dsNative.writeMemory(p[1].toLong(16).toInt(), data)
                    }
                    "shot" -> if (p.size == 2) {
                        val px = screenshot(320, 240, bottom = true)
                        if (px != null) runCatching {
                            val bmp = android.graphics.Bitmap.createBitmap(px, 320, 240, android.graphics.Bitmap.Config.ARGB_8888)
                            File(dir, p[1] + ".png").outputStream().use { bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
                        }
                    }
                }
            }
            File(dir, "n3ds_cmd.done").writeText(lines.size.toString())
        }
        if (dumpTurn) debugDump(dir)
    }

    /** Debug builds: `files/debug/n3ds_dump` there = the game's heap (0x08000000, 15 MB) and data (0x005A6000) written
     * to `files/debug/n3ds-<time>-<base>.bin`, the marker deleted (finding addresses on a device: diff two dumps). */
    private fun debugDump(dir: File) {
        val marker = File(dir, "n3ds_dump")
        if (!marker.isFile) return
        marker.delete()
        val stamp = System.currentTimeMillis()
        // (Sun / Moon's objects sit in the New 3DS's linear heap.)
        val linear = if ((Gen6Reader.configFor(titleId)?.battleMenu ?: 0) ushr 24 == 0x30) listOf(0x30000000 to 0xF00000) else emptyList()
        for ((base, len) in listOf(0x005A6000 to 0x260000, 0x08000000 to 0xF00000) + linear) {
            val ranges = IntArray(len / 0x100000 * 2 + 2).also { r ->
                var i = 0
                var a = 0
                while (a < len) { r[i++] = base + a; r[i++] = minOf(0x100000, len - a); a += 0x100000 }
            }.let { r -> r.copyOf(r.indexOfLast { it != 0 } + 1) }
            val bytes = N3dsNative.readMemory(ranges) ?: continue
            File(dir, "n3ds-$stamp-%08x.bin".format(base)).writeBytes(bytes)
        }
        Log.i(TAG, "dumped $stamp")
    }

    // ---- the field camera (ZOOM pulls it back, the right stick turns and tilts it) -----------------------------

    /** How far the field camera stands back, as a factor of the game's own distance (1 = the game's): ZOOM's steps,
     * set by the activity. Applied on the field only ([zoomable]), eased by [camera]. */
    @Volatile var cameraZoom = 1f

    // ---- EXPAND and BATTLE ZOOM (Azahar's video_core/pk_wide.h, docs/plans/3ds-expand-battle-zoom.md) ---------------

    /** EXPAND: the top screen widened to the screen (native works the widening out from the main surface's shape). */
    @Volatile var expand = false
        set(v) { field = v; applyWide() }

    /** BATTLE ZOOM, percent ([com.pokedaisy.app.Prefs.battleZoom]): a battle's 3D this much further back while [scene]
     * reads a battle; eased natively. */
    @Volatile var battleZoom = 100
        set(v) { field = v; applyWide() }

    private fun applyWide() {
        if (!coreReady) return // sent once the core is bound ([maybeStart])
        val zoom = if (scene == Gen6Reader.Scene.BATTLE && battleZoom > 100) battleZoom / 100f else 1f
        N3dsNative.setWide(expand, zoom)
    }

    /** The right stick, -1..1 (right and up positive): turns and tilts the field camera ([camera]). */
    @Volatile private var lookX = 0f
    @Volatile private var lookY = 0f

    /** The camera's turn now (degrees, the stick's, 0 off the field): the circle pad is turned by it in the pump. */
    @Volatile private var stickTurn = 0f

    private val cameraLock = Any()
    private var camSetup = 0                 // the camera setup's address (Gen6Reader.CAMERA_PATH) last seen
    private var camResolved = 0L             // when the path was last followed
    // Per camera field (pitch, yaw, distance): the game's own value, and the last one written (another value there = the
    // game set a new one, which becomes the base).
    private val camBase = FloatArray(CAM_FIELD_COUNT) { Float.NaN }
    private val camWritten = FloatArray(CAM_FIELD_COUNT) { Float.NaN }
    private var camShown = 1f                // the distance factor, eased toward [cameraZoom]
    private var yawOff = 0f                  // the stick's turn and tilt, degrees
    private var pitchOff = 0f
    private var camTick = 0L
    private var camZone = -1                 // the map the turn and tilt were set on (another map: back to the game's)

    /**
     * The camera's setup, rewritten from the game's own values: the distance times [camShown], the turn and tilt plus
     * the stick's (within [CAMERA_YAW_MAX], [CAMERA_PITCH_UP] / [CAMERA_PITCH_DOWN]: past them the map's edge and its unbuilt
     * sides show; Santalune Forest's top went black at 15° flatter).
     * Let go, the camera keeps its angle, walking too (the user's call: keep seeing round with it), and the circle pad is
     * turned with it ([stickTurn]); another map (the zone changes) starts again from the game's, which that map may need.
     * A battle or the game's own screens leave it as it was. Every 100 ms on the field, every frame while it moves.
     */
    private val camera = Thread({
        while (running) {
            val config = this.config?.takeIf { it.camera != null } ?: break
            var active = false
            if (!paused) synchronized(cameraLock) { active = cameraStep(config) }
            try { Thread.sleep(if (active) CAMERA_FRAME_MS else SCENE_MS) } catch (_: InterruptedException) { break }
        }
    }, "pokedaisy-n3ds-camera")

    private fun cameraStep(config: Gen6Reader.Config): Boolean {
        val now = System.nanoTime()
        val dt = if (camTick == 0L) 0.016f else ((now - camTick) / 1e9f).coerceIn(0f, 0.1f)
        camTick = now
        val field = zoomable
        // The path is followed again twice a second (and off the field): reading it costs a frame a step.
        if (camSetup == 0 || !field || now - camResolved > CAMERA_RESOLVE_NS) {
            val setup = if (field) cameraSetup(config) else 0
            camResolved = now
            if (setup == 0) { camSetup = 0; stickTurn = 0f; return false }
            // (A new setup keeps the bases: a value equal to the one written is still ours, another is the game's.)
            camSetup = setup
            val zone = N3dsNative.readMemory(intArrayOf(config.zone, 2))?.takeIf { it.size == 2 }
                ?.let { (it[0].toInt() and 0xFF) or ((it[1].toInt() and 0xFF) shl 8) }
            if (zone != null && zone != camZone) {
                if (camZone != -1) { yawOff = 0f; pitchOff = 0f }
                camZone = zone
            }
        }
        val setup = camSetup
        val cam = config.camera ?: return false
        val fields = camFields(cam)
        val blockLen = fields.max() + 4
        val block = N3dsNative.readMemory(intArrayOf(setup, blockLen))?.takeIf { it.size == blockLen } ?: return false
        val buf = java.nio.ByteBuffer.wrap(block).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        // Angles in degrees here whatever the game keeps them in.
        val unit = if (cam.radians) (180.0 / Math.PI).toFloat() else 1f
        val values = FloatArray(fields.size) { buf.getFloat(fields[it]) * (if (it == CAM_DISTANCE) 1f else unit) }
        // A distance of 0 or less, or a tilt not looking down: not the setup (memory reused), read again next time.
        if (!(values[CAM_DISTANCE] > 0f) || !(values[CAM_PITCH] < 0f)) { camResolved = 0L; camSetup = 0; return false }
        for (k in values.indices) if (camBase[k].isNaN() || values[k] != camWritten[k]) camBase[k] = values[k]

        val want = if (field) cameraZoom else 1f
        val zoomStep = CAMERA_ZOOM_RATE * dt
        camShown = if (kotlin.math.abs(want - camShown) <= zoomStep) want else camShown + kotlin.math.sign(want - camShown) * zoomStep
        val lx = if (field) lookX else 0f
        val ly = if (field) lookY else 0f
        val looking = lx != 0f || ly != 0f
        if (looking) {
            yawOff = (yawOff + lx * CAMERA_YAW_SPEED * dt).coerceIn(-CAMERA_YAW_MAX, CAMERA_YAW_MAX)
            pitchOff = (pitchOff + ly * CAMERA_PITCH_SPEED * dt).coerceIn(-CAMERA_PITCH_DOWN, CAMERA_PITCH_UP)
        }
        stickTurn = if (cam.turnsPad) yawOff else 0f
        val targets = floatArrayOf(
            // (Never past the bounds by the stick; a game angle already past one stays: Sun / Moon's rooms look 9
            // degrees down.)
            (camBase[CAM_PITCH] + pitchOff).coerceIn(
                minOf(CAMERA_PITCH_LOWEST, camBase[CAM_PITCH]), maxOf(CAMERA_PITCH_HIGHEST, camBase[CAM_PITCH])),
            camBase[CAM_YAW] + yawOff,
            camBase[CAM_DISTANCE] * camShown,
        )
        val untouched = yawOff == 0f && pitchOff == 0f && camShown == 1f
        // The game's own camera and nothing of ours left in it: leave it alone.
        if (untouched && camWritten.all { it.isNaN() }) return false
        if (targets.indices.any { targets[it] != values[it] }) {
            for (k in targets.indices) buf.putFloat(fields[k], targets[k] / (if (k == CAM_DISTANCE) 1f else unit))
            // One write for the three (X: pitch at +4 to the distance at +0x1C), the fields between as read.
            val from = fields.min()
            N3dsNative.writeMemory(setup + from, block.copyOfRange(from, blockLen))
            for (k in targets.indices) camWritten[k] = targets[k]
        }
        if (untouched) camWritten.fill(Float.NaN)
        return looking || camShown != want
    }

    /** The game's own camera written back (before a state is saved); the loop puts the zoom and the turn back after. */
    private fun cameraRestore() {
        val setup = camSetup
        val cam = config?.camera ?: return
        if (setup == 0 || camWritten.all { it.isNaN() } || camBase.any { it.isNaN() }) return
        val fields = camFields(cam)
        val blockLen = fields.max() + 4
        val block = N3dsNative.readMemory(intArrayOf(setup, blockLen))?.takeIf { it.size == blockLen } ?: return
        val buf = java.nio.ByteBuffer.wrap(block).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        val unit = if (cam.radians) (180.0 / Math.PI).toFloat() else 1f
        for (k in fields.indices) buf.putFloat(fields[k], camBase[k] / (if (k == CAM_DISTANCE) 1f else unit))
        val from = fields.min()
        N3dsNative.writeMemory(setup + from, block.copyOfRange(from, blockLen))
        for (k in fields.indices) camWritten[k] = camBase[k]
    }

    /** [Gen6Reader.Camera]'s pitch, yaw and distance offsets, in [CAM_PITCH] / [CAM_YAW] / [CAM_DISTANCE] order. */
    private fun camFields(c: Gen6Reader.Camera) = intArrayOf(c.pitch, c.yaw, c.distance)

    /** The field camera's settings ([Gen6Reader.Camera]): its pointers followed, 0 off the field. */
    private fun cameraSetup(config: Gen6Reader.Config): Int {
        val cam = config.camera ?: return 0
        var a = readInt(cam.root) ?: return 0
        for (off in cam.path) {
            if (!Gen6Reader.inHeap(a)) return 0
            a = readInt(a + off) ?: return 0
        }
        return if (Gen6Reader.inHeap(a)) a + cam.setupAt else 0
    }

    private fun readInt(addr: Int): Int? = N3dsNative.readMemory(intArrayOf(addr, 4))?.takeIf { it.size == 4 }
        ?.let { java.nio.ByteBuffer.wrap(it).order(java.nio.ByteOrder.LITTLE_ENDIAN).getInt(0) }

    private fun floatBytes(v: Float): ByteArray =
        java.nio.ByteBuffer.allocate(4).order(java.nio.ByteOrder.LITTLE_ENDIAN).putFloat(v).array()

    // ---- battles -------------------------------------------------------------------------------------------------

    /** The battle as last read ([Gen6Reader.Battle]); null out of battle. */
    @Volatile var battle: Gen6Reader.Battle? = null
        private set

    /** The battle strip's picks: the game's touch-screen buttons pressed ([N3dsBattleTaps]). */
    val battleTaps = N3dsBattleTaps(
        { battle?.input ?: com.pokedaisy.app.companion.data.BATTLE_INPUT_NONE }, ::touchScreen, N3dsBattleTaps.forTitle(titleId),
        log = { com.pokedaisy.app.Diagnostics.note(Log.INFO, com.pokedaisy.app.Diagnostics.TAG, it) },
        second = { battle?.let { b -> b.asking == 1 && b.players.size > 1 && b.input == com.pokedaisy.app.companion.data.BATTLE_INPUT_ACTION_SELECT } == true })

    /** AUTO REFILL can run: the game's keep-away count is mapped ([Gen6Reader.SaveBlocks.repel]). Not in an updated game
     * ([Gen6Reader.Config.shift]): it writes the bag, and nobody has seen it do that there. */
    val repelKnown: Boolean get() = config?.takeIf { it.shift == 0 }?.save?.let { it.repel >= 0 } == true

    /**
     * AUTO REFILL: another [item] ([steps] steps) on top of the spray working, one taken from the bag ([N3dsRepelRefill]).
     * Only on the free field (the game's FIELD scene, nothing holding the player); the bag is written before the count, so a
     * write that fails never gives a spray for nothing. Off the UI thread; false = nothing written.
     */
    fun refillRepel(item: Int, steps: Int): Boolean {
        val c = config?.takeIf { it.shift == 0 } ?: return false
        val blocks = c.save?.takeIf { it.repel >= 0 } ?: return false
        if (!coreReady || scene != Gen6Reader.Scene.FIELD || fieldHeld || battle != null) return false
        val pocket = c.pockets.firstOrNull { it.companionPocket == com.pokedaisy.app.companion.data.POCKET_ITEMS } ?: return false
        val pocketAt = c.bag + pocket.offset
        val counter = N3dsNative.readMemory(intArrayOf(c.bag + blocks.repel, 2)) ?: return false
        val entries = N3dsNative.readMemory(intArrayOf(pocketAt, pocket.capacity * 4)) ?: return false
        val plan = N3dsRepelRefill.plan(counter + entries, pocket.capacity, c.bagGen7, item, steps * blocks.repelPerStep,
            atMost = com.pokedaisy.app.companion.data.RepelRefill.REFILL_AT * blocks.repelPerStep, max = blocks.repelMax) ?: return false
        if (!N3dsNative.writeMemory(pocketAt + plan.pocketFrom, plan.pocketBytes)) return false
        val ok = N3dsNative.writeMemory(c.bag + blocks.repel, plan.count)
        com.pokedaisy.app.Diagnostics.note(Log.INFO, com.pokedaisy.app.Diagnostics.TAG, "3ds auto refill: item $item, +$steps steps, ${if (ok) "written" else "count not written"}")
        return ok
    }

    // ---- the bag on the party ([N3dsBag]) -----------------------------------------------------------------------

    /** What the cart's items do; null = not read (no USE, GIVE or TAKE then). The first call reads the cart. */
    private val itemData by lazy { Gen6Items.load(rom, layout) }
    /** [itemData] once it's there: what the bag's screen asks as it draws. */
    @Volatile private var itemsRead: List<Gen6Items.Item>? = null

    /** Reads [itemData], off the UI thread. */
    private fun readItems() { if (itemsRead == null && moveData != null) itemsRead = itemData }

    fun canUse(id: Int): Boolean = N3dsBag.canUse(itemsRead, id)
    fun picksMove(id: Int): Boolean = N3dsBag.picksMove(itemsRead, id)
    fun canHold(id: Int): Boolean = N3dsBag.canHold(itemsRead, id)
    val bagWorks: Boolean get() = itemsRead != null

    /** The field with nothing on it and nobody holding the player. */
    private val freeField: Boolean get() = coreReady && scene == Gen6Reader.Scene.FIELD && !fieldHeld && battle == null

    private fun basePp(move: Int) = moveData?.getOrNull(move)?.pp ?: 0

    private fun bagState(): N3dsBag.State? =
        Gen6Reader.configFor(titleId)?.let { c -> N3dsBag.state(c, N3dsNative.readMemory(N3dsBag.ranges(c))) }

    private fun notNow() = if (battle != null) com.pokedaisy.app.companion.data.ItemUseResult.IN_BATTLE else com.pokedaisy.app.companion.data.ItemUseResult.NOT_NOW

    /** Who USE or GIVE of [id] could go to. Off the UI thread, as the rest. */
    fun itemTargets(id: Int, give: Boolean): com.pokedaisy.app.companion.data.PartyTargets {
        val items = itemsRead
        if (!freeField) return com.pokedaisy.app.companion.data.PartyTargets(notNow())
        val s = bagState()
        if (items == null || s == null) return com.pokedaisy.app.companion.data.PartyTargets(com.pokedaisy.app.companion.data.ItemUseResult.FAILED)
        return N3dsBag.targets(s, items, id, give, ::basePp)
    }

    /** What each party Pokémon holds, for TAKE. */
    fun heldItems(): com.pokedaisy.app.companion.data.PartyTargets {
        val items = itemsRead
        val s = bagState()
        if (items == null || s == null) return com.pokedaisy.app.companion.data.PartyTargets(com.pokedaisy.app.companion.data.ItemUseResult.FAILED)
        return N3dsBag.held(s, items)
    }

    fun useItem(id: Int, t: com.pokedaisy.app.companion.data.PartyTarget, move: Int) = bagJob("use $id") { s, items -> N3dsBag.use(s, items, id, t, move, ::basePp) }
    fun giveItem(id: Int, t: com.pokedaisy.app.companion.data.PartyTarget) = bagJob("give $id") { s, items -> N3dsBag.give(s, items, id, t) }
    fun takeItem(t: com.pokedaisy.app.companion.data.PartyTarget) = bagJob("take") { s, items -> N3dsBag.take(s, items, t) }

    fun useRepel(id: Int, steps: Int) = bagJob("repel $id") { s, _ ->
        val repel = s.c.save?.repel ?: -1
        N3dsBag.useRepel(s, id, steps, (if (repel < 0) null else N3dsNative.readMemory(intArrayOf(s.c.bag + repel, 2))) ?: ByteArray(0))
    }

    /** One job on the free field: read, worked out, written, read back; what didn't take is put back whole. */
    private fun bagJob(what: String, plan: (N3dsBag.State, List<Gen6Items.Item>) -> N3dsBag.Plan): com.pokedaisy.app.companion.data.ItemUseOutcome {
        fun out(r: com.pokedaisy.app.companion.data.ItemUseResult) = com.pokedaisy.app.companion.data.ItemUseOutcome(r)
        val items = itemsRead ?: return out(com.pokedaisy.app.companion.data.ItemUseResult.FAILED)
        return fieldJob(what, { out(notNow()) }, out(com.pokedaisy.app.companion.data.ItemUseResult.FAILED)) { s -> plan(s, items).let { it.outcome to it.writes } }
    }

    /** [N3dsBag.tidy], once the player stands on the free field: after a start, and after a state (it may be from before).
     * ([zoomable]: the field's module is in, the save with it; the title reads FIELD too.) */
    private fun tidyBag() {
        val items = itemsRead ?: return
        if (bagTidied || !zoomable || !freeField || config?.let { it.bagGen7 || it.shift != 0 } != false) return
        fieldJob("bag pockets", { }, Unit) { s -> bagTidied = true; Unit to N3dsBag.tidy(s, items) }
    }
    @Volatile private var bagTidied = false

    private fun <R> fieldJob(what: String, notNow: () -> R, failed: R, plan: (N3dsBag.State) -> Pair<R, List<N3dsBag.Write>>): R = synchronized(bagLock) {
        if (!freeField) return notNow()
        val s = bagState() ?: return failed
        val (result, writes) = plan(s)
        if (writes.isEmpty()) return result
        // (The game may have opened a menu while the plan was worked out.)
        if (!freeField) return notNow()
        val checked = writes.filter { !it.counts }
        val ok = writes.all { N3dsNative.writeMemory(it.address, it.bytes) } &&
            N3dsNative.readMemory(checked.flatMap { listOf(it.address, it.bytes.size) }.toIntArray())
                ?.contentEquals(checked.fold(ByteArray(0)) { a, w -> a + w.bytes }) == true
        if (!ok) writes.forEach { N3dsNative.writeMemory(it.address, it.before) }
        com.pokedaisy.app.Diagnostics.note(Log.INFO, com.pokedaisy.app.Diagnostics.TAG, "3ds party: $what, $result${if (ok) "" else ", not written"}")
        return if (ok) result else failed
    }
    private val bagLock = Any()

    // ---- the party itself ([N3dsParty]) ------------------------------------------------------------------------------

    private fun centerJob(what: String, edit: (N3dsBag.State) -> N3dsParty.Edit<com.pokedaisy.app.companion.data.CenterResult>): com.pokedaisy.app.companion.data.CenterResult = fieldJob(
        what, { if (battle != null) com.pokedaisy.app.companion.data.CenterResult.IN_BATTLE else com.pokedaisy.app.companion.data.CenterResult.NOT_NOW }, com.pokedaisy.app.companion.data.CenterResult.FAILED,
    ) { s -> edit(s).let { it.result to it.writes } }

    /** The party can be changed: the cart's moves are read (their PP). */
    val partyWorks: Boolean get() = itemsRead != null

    /** The HMs' moves (the machines past the hundredth; Sun / Moon have none). */
    private val hmMoves: Set<Int> get() = codeRead?.machines?.drop(100)?.toSet().orEmpty()
    fun isHmMove(move: Int): Boolean = move in hmMoves

    /** The move the player saw in [slot]'s place [index] as they picked it to go (0 = none). */
    private fun moveSeen(slot: Int, index: Int): Int = lastView?.party?.getOrNull(slot)?.moves?.getOrNull(index)?.id ?: 0

    fun heal() = centerJob("heal") { N3dsParty.heal(it, ::basePp) }
    fun forget(slot: Int, personality: Long, index: Int, move: Int) = centerJob("forget") { N3dsParty.forget(it, slot, personality, index, move, hmMoves) }
    fun relearn(slot: Int, personality: Long, move: Int, over: Int): com.pokedaisy.app.companion.data.CenterResult {
        val seen = moveSeen(slot, over)
        return centerJob("relearn") { N3dsParty.relearn(it, slot, personality, move, over, seen, hmMoves, ::basePp) }
    }

    /** What the Move Reminder would give back: the level-up moves so far of its species and form that it doesn't know. */
    fun relearnable(mon: com.pokedaisy.app.companion.data.MonView): List<Int>? {
        val lists = Gen6Dex.levelUp(rom, layout) ?: return null
        val form = bagState()?.let { N3dsParty.formOf(it, mon.personality, mon.species) } ?: 0
        return N3dsParty.relearnable(lists.getOrNull(Gen6Personal.index(personalInfo, mon.species, form)) ?: lists.getOrNull(mon.species) ?: return null,
            mon.level, mon.moves.map { it.id })
    }

    fun nickname(slot: Int, personality: Long, name: String, speciesName: String): com.pokedaisy.app.companion.data.CenterResult {
        val c = Gen6Reader.configFor(titleId) ?: return com.pokedaisy.app.companion.data.CenterResult.FAILED
        val status = N3dsNative.readMemory(intArrayOf(c.myStatus, 0x170))?.takeIf { it.size == 0x170 } ?: return com.pokedaisy.app.companion.data.CenterResult.FAILED
        val id = java.nio.ByteBuffer.wrap(status).order(java.nio.ByteOrder.LITTLE_ENDIAN).getInt(0)
        val trainer = String(status, c.nameAt, 24, Charsets.UTF_16LE).substringBefore('\u0000')
        if (trainer.isEmpty()) return com.pokedaisy.app.companion.data.CenterResult.FAILED
        return centerJob("nickname") { N3dsParty.nickname(it, slot, personality, name, speciesName, id, trainer) }
    }

    fun hatch(slot: Int, personality: Long): com.pokedaisy.app.companion.data.HatchResult = fieldJob("hatch", { com.pokedaisy.app.companion.data.HatchResult.NOT_NOW }, com.pokedaisy.app.companion.data.HatchResult.FAILED) { s ->
        N3dsParty.hatch(s, slot, personality).let { it.result to it.writes }
    }

    fun reorderMoves(slot: Int, personality: Long, from: Int, to: Int): com.pokedaisy.app.companion.data.MoveOrderResult = fieldJob(
        "moves", { if (battle != null) com.pokedaisy.app.companion.data.MoveOrderResult.IN_BATTLE else com.pokedaisy.app.companion.data.MoveOrderResult.NOT_NOW }, com.pokedaisy.app.companion.data.MoveOrderResult.FAILED,
    ) { s -> N3dsParty.reorderMoves(s, slot, personality, from, to).let { it.result to it.writes } }

    fun swapParty(a: Int, personalityA: Long, b: Int, personalityB: Long): com.pokedaisy.app.companion.data.PartySwapResult = fieldJob(
        "order", { if (battle != null) com.pokedaisy.app.companion.data.PartySwapResult.IN_BATTLE else com.pokedaisy.app.companion.data.PartySwapResult.NOT_NOW }, com.pokedaisy.app.companion.data.PartySwapResult.FAILED,
    ) { s -> N3dsParty.swap(s, a, personalityA, b, personalityB).let { it.result to it.writes } }

    /** The machine bag item [id] is, by [Gen6Code]'s order; -1 = not one. */
    private fun machineOf(id: Int): Int = codeRead?.machines?.indices?.firstOrNull { Gen6Code.machineItem(it) == id } ?: -1
    fun canTeach(id: Int): Boolean = partyWorks && machineOf(id) >= 0

    private fun canLearn(machine: Int): (Int, Int) -> Boolean = { species, form ->
        val record = personalInfo?.getOrNull(Gen6Personal.index(personalInfo, species, form))
        record != null && record.machines.getOrElse(machine / 8) { 0 }.toInt() shr (machine % 8) and 1 != 0
    }

    fun teachTargets(id: Int): com.pokedaisy.app.companion.data.PartyTargets {
        if (!freeField) return com.pokedaisy.app.companion.data.PartyTargets(notNow())
        val n = machineOf(id)
        val s = bagState()
        if (n < 0 || s == null) return com.pokedaisy.app.companion.data.PartyTargets(com.pokedaisy.app.companion.data.ItemUseResult.FAILED)
        return N3dsParty.teachTargets(s, codeRead!!.machines[n], hmMoves, canLearn(n))
    }

    fun teach(id: Int, t: com.pokedaisy.app.companion.data.PartyTarget, over: Int): com.pokedaisy.app.companion.data.ItemUseOutcome {
        val n = machineOf(id)
        if (n < 0) return com.pokedaisy.app.companion.data.ItemUseOutcome(com.pokedaisy.app.companion.data.ItemUseResult.FAILED)
        val seen = moveSeen(t.slot, over)
        return fieldJob("machine $id", { com.pokedaisy.app.companion.data.ItemUseOutcome(notNow()) }, com.pokedaisy.app.companion.data.ItemUseOutcome(com.pokedaisy.app.companion.data.ItemUseResult.FAILED)) { s ->
            N3dsParty.useMachine(s, id, codeRead!!.machines[n], t, over, seen, hmMoves, canLearn(n), ::basePp).let { com.pokedaisy.app.companion.data.ItemUseOutcome(it.result) to it.writes }
        }
    }

    /** The steps left on the spray working (0 = none); null = not mapped or not read. */
    private fun readRepel(config: Gen6Reader.Config): Int? = config.save?.takeIf { it.repel >= 0 }?.let { blocks ->
        N3dsNative.readMemory(intArrayOf(config.bag + blocks.repel, 2))?.takeIf { it.size >= 2 }
            ?.let { Gen6Reader.repelSteps((it[0].toInt() and 0xFF) or ((it[1].toInt() and 0xFF) shl 8), blocks) }
    }

    /** [onRepelLow]: read while a sample says a spray is working. The once-a-second sample alone missed the last 20 steps
     * at 4x, and the game asked its "use another?" first (RP6, 2026-12-15). The scene thread. */
    private fun watchRepel(config: Gen6Reader.Config) {
        if (scene != Gen6Reader.Scene.FIELD || fieldHeld || battle != null || (lastView?.repelSteps ?: 0) == 0) { repelTold = 0; return }
        val steps = readRepel(config) ?: return
        if (steps != repelTold && steps in 1..com.pokedaisy.app.companion.data.RepelRefill.REFILL_AT) ui.post { onRepelLow(steps) }
        repelTold = steps
    }
    private var repelTold = 0

    /** The battle's party screen's order ([N3dsPartyOrder]), followed by [readBattle]. */
    private val partyOrder = N3dsPartyOrder()

    /** The companion's POKéMON pick works: a battle whose party is read, from the
     * command or move menu. Not while the game shows a screen of its own on the touch screen: X / ORAS read their faint
     * questions and the forget-a-move screen as the party ([Gen6Reader.Config.screensAt]), and the BATTLE tab's picker
     * would stand in for them; the game's own screen floats in there instead. */
    val canSwitch: Boolean get() = battleTaps.canSwitch && partyOrder.order.size > 1 &&
        battle?.input.let { it == com.pokedaisy.app.companion.data.BATTLE_INPUT_ACTION_SELECT || it == com.pokedaisy.app.companion.data.BATTLE_INPUT_MOVE_SELECT }

    /** The companion's POKéMON pick: [personality] (a party Pokémon's encryption constant, as the companion keys it)
     * sent out through the game's own party screen. [slot], its place in the party, tells two with one constant apart
     * (Pokémon made outside the game: 0), -1 = the first with it. */
    fun switchTo(personality: Long, slot: Int = -1) {
        val config = config ?: return
        fun isIt(obj: Int) = Gen6Reader.paramMon(config, obj, gameMemory)?.encryptionConstant == personality
        battleTaps.switchTo {
            val order = partyOrder.order
            val own = ownObjects.getOrNull(slot)?.takeIf { it in order && isIt(it) }
            // (One that's out is refused: a double battle's second sits past the place the taps refuse themselves.)
            (if (own != null) order.indexOf(own) else order.indexOfFirst(::isIt)).takeIf { it >= 0 && order[it] !in partyOrder.out }
        }
    }

    /** The player's party as the battle holds it: its Pokémon objects in the party's order ([Gen6Reader.playerList]), each
     * one's battle record seen so far (where it is, by object) and as last read. The scene thread's. */
    @Volatile private var ownObjects: List<Int> = emptyList()
    private val ownRecordAt = HashMap<Int, Int>()
    private val ownRead = HashMap<Int, Gen6Reader.BattleMon>()
    private var ownPass = 0
    /** Where the records of the player's battlers that are out sit, by their Pokémon object ([battlers]). */
    private var recordAt: Map<Int, Int> = emptyMap()
    private var ownLoads = 0
    /** [ownRead] by the place in the party, what [withBattle] puts on it. Kept past the battle's end until a sample has read
     * the party the game wrote back. */
    @Volatile private var ownNow: Map<Int, Gen6Reader.BattleMon> = emptyMap()

    /** Follows the player's Pokémon in the battle: the one out every read, the ones that were out once a second (a potion
     * or a status cure from the bench). True when something changed. */
    private fun readOwn(config: Gen6Reader.Config, players: List<Gen6Reader.BattleMon>): Boolean {
        // A state loaded: what was read belongs to the battle before it.
        val loaded = stateLoads
        if (loaded != ownLoads) { ownLoads = loaded; ownObjects = emptyList(); ownRecordAt.clear(); ownRead.clear(); ownPass = 0 }
        val lead = players.firstOrNull()
        if (lead == null || lead.source == 0) {
            if (battle == null && ownObjects.isNotEmpty()) { ownObjects = emptyList(); ownRecordAt.clear(); ownRead.clear(); ownPass = 0 }
            return false
        }
        val slow = ownPass++ % OWN_EVERY == 0
        if (lead.source !in ownObjects) {
            if (!slow && lead.source in ownRecordAt) return false
            // Another battle's objects: nothing kept from the last one.
            ownRecordAt.clear()
            ownRead.clear()
            ownObjects = Gen6Reader.playerList(config, lead, gameMemory).orEmpty()
            if (ownObjects.isEmpty()) { ownRecordAt[lead.source] = 0; return false }
        }
        for (p in players) {
            // (A partner's Pokémon out beside the player's isn't the player's.)
            if (p.source !in ownObjects) continue
            recordAt[p.source]?.let { ownRecordAt[p.source] = it }
            ownRead[p.source] = p
        }
        val out = players.map { it.source }
        val others = if (slow) ownRecordAt.filter { it.key !in out && it.value != 0 }.toList() else emptyList()
        if (others.isNotEmpty()) {
            val size = Gen6Reader.battleMonBytes(config)
            val bytes = N3dsNative.readMemory(others.flatMap { listOf(it.second, size) }.toIntArray())
            if (bytes != null && bytes.size >= others.size * size) others.forEachIndexed { i, (source, _) ->
                Gen6Reader.battleMon(bytes.copyOfRange(i * size, (i + 1) * size), config)?.takeIf { it.source == source }?.let { ownRead[source] = it }
            }
        }
        val now = HashMap<Int, Gen6Reader.BattleMon>()
        ownObjects.forEachIndexed { i, obj -> ownRead[obj]?.let { now[i] = it } }
        if (now == ownNow) return false
        ownNow = now
        return true
    }

    /** The scene thread's battle read: its controller, then (with a command panel) the two battlers' records; Sun /
     * Moon's from their menu bytes and their battler pointers ([Gen6Reader.Config.battleMenu]). */
    private fun readBattle(config: Gen6Reader.Config, battleModules: String?) {
        if (battleModules == null) {
            battleUiSure = false
            if (android.os.SystemClock.uptimeMillis() - stateLoadedAt > STATE_SETTLE_MS) stateLoadedAt = 0
        }
        if (battleUiAt == 0) battleUiAt = config.battleUi
        // Where this battle's controller is, until it has shown a menu there; [findBattleUi] looks for it otherwise.
        if (battleModules != null && !battleUiSure && config.battleUiRoot != 0)
            Gen6Reader.chained(config.battleUiRoot, config.battleUiPath, ::readInt)?.let { battleUiAt = it }
        val now = when {
            battleModules == null -> null
            config.battleUi != 0 -> {
                var ui = N3dsNative.readMemory(intArrayOf(battleUiAt, Gen6Reader.battleUiBytes(config)))
                if (!battleUiSure) {
                    if (Gen6Reader.battleUiAtMenu(ui)) battleUiSure = true
                    // A state loaded with the bag or the party up: no menu to see before that screen is closed.
                    else if (stateLoadedAt != 0L && Gen6Reader.battleUiAtScreen(ui, config)) battleUiSure = true
                    else findBattleUi(config)?.let { found ->
                        battleUiAt = found
                        battleUiSure = true
                        ui = N3dsNative.readMemory(intArrayOf(found, Gen6Reader.battleUiBytes(config)))
                    }
                }
                // Until the controller has shown a menu, what's at the address may be anything: no input read from it.
                if (!battleUiSure) ui = null
                val panel = Gen6Reader.commandPanel(ui)
                val out = if (panel != 0) battlers(config, panel, 0) else Out(battle?.players.orEmpty(), battle?.foes.orEmpty(), battle?.asking ?: 0)
                val input = Gen6Reader.battleInput(ui, config.bagUiAt, config.screensAt)
                if (input != battle?.input) logBattleInput(input, ui, config)
                Gen6Reader.Battle(input, out.players, out.foes, out.asking)
            }
            config.battleMenu != 0 -> {
                val menuAt = Gen6Reader.chained(config.battleMenu, config.battleMenuPath, ::readInt)
                val subAt = Gen6Reader.chained(config.battleSubmenu, config.battleSubmenuPath, ::readInt)
                val bytes = if (menuAt == null || subAt == null) null else N3dsNative.readMemory(intArrayOf(menuAt, 1, subAt, 1))
                val input = if (bytes != null && bytes.size >= 2)
                    Gen6Reader.battleInputSm(bytes[0].toInt() and 0xFF, bytes[1].toInt() and 0xFF)
                    else com.pokedaisy.app.companion.data.BATTLE_INPUT_NONE
                if (input != battle?.input) com.pokedaisy.app.Diagnostics.note(Log.INFO, com.pokedaisy.app.Diagnostics.TAG,
                    "3ds battle: state $input (menu bytes ${bytes?.joinToString(" ") { "%02x".format(it) }})")
                val asked = config.battleAskingPath?.let { Gen6Reader.chained(config.battleMenu, it, ::readInt) }?.let(::readInt) ?: 0
                val out = battlers(config, 0, asked)
                Gen6Reader.Battle(input, out.players, out.foes, out.asking)
            }
            else -> null
        }
        // The foe's side from the battle's own objects: read when a foe that's out
        // changes, and again until it holds up (a battle still being built reads as nothing).
        val foe = now?.foe
        val key = now?.foes?.map { Triple(it.source, it.species, it.level) }
        var sideChanged = false
        if (foe == null) {
            if (foeSide != null) sideChanged = true
            foeSide = null
            foeKey = null
        } else if (key != foeKey && foe.source != 0) {
            Gen6Reader.foeSide(config, foe, gameMemory)?.let { foeSide = it; foeKey = key; sideChanged = true }
        }
        // The party screen's order: the battle's list read again whenever the one out changes.
        val players = now?.players.orEmpty()
        val outNow = players.map { it.source }
        if (players.isEmpty()) { if (partyOrder.order.isNotEmpty()) partyOrder.reset() }
        else if (0 !in outNow && outNow != partyOrder.out)
            Gen6Reader.playerList(config, players[0], gameMemory)?.let { partyOrder.update(it, outNow) }
        val ownChanged = readOwn(config, players)
        if (now == battle && !sideChanged && !ownChanged) return
        // The cart's move and species tables, read here on the scene thread, never by the UI's first battle snapshot.
        if (now != null) { moveData; personalData }
        battle = now
        ui.post { onBattle(now) }
        publishBattle()
    }

    /**
     * A bug report's line for a change of the battle's state ([Gen6Reader.battleInput]'s answer) with what it came from: the
     * controller's address and whether it's trusted yet, the panels, +0x10 / +0x17 and the bag's and the other screens'
     * pointers. On a 1.7.1 beta an Odin 3's BAG / POKEMON stopped floating the touch screen in after a battle's first turn
     * (Discord, Pokemon X), which headless reads of the same controller never showed: this says which side failed.
     */
    private fun logBattleInput(input: Int, ui: ByteArray?, config: Gen6Reader.Config) {
        val line = StringBuilder("3ds battle: state $input, controller 0x%08X %s".format(battleUiAt, if (battleUiSure) "sure" else "not found yet"))
        if (ui != null && ui.size >= Gen6Reader.BATTLE_UI_BYTES) {
            val b = java.nio.ByteBuffer.wrap(ui).order(java.nio.ByteOrder.LITTLE_ENDIAN)
            line.append(", panels %08x %08x up %08x, +10 %d, +17 %d".format(b.getInt(0), b.getInt(4), b.getInt(0xC), b.getInt(0x10), ui[0x17].toInt()))
            if (config.bagUiAt != 0 && ui.size >= config.bagUiAt + 4) line.append(", bag %08x".format(b.getInt(config.bagUiAt)))
            for (at in config.screensAt) if (ui.size >= at + 4) line.append(", +%x %08x".format(at, b.getInt(at)))
        } else line.append(", no read")
        com.pokedaisy.app.Diagnostics.note(Log.INFO, com.pokedaisy.app.Diagnostics.TAG, line.toString())
    }

    /** Where the battle's controller is read ([Gen6Reader.Config.battleUi], or where [findBattleUi] found it: kept for the
     * session's later battles), and whether this battle has shown a menu there yet. */
    private var battleUiAt = 0
    private var battleUiSure = false
    private var battleUiSearchedAt = 0L
    /** When a state was last loaded ([loadState]); 0 once the game has been out of a battle since. */
    @Volatile private var stateLoadedAt = 0L
    /** How many were loaded. */
    @Volatile private var stateLoads = 0
    private fun stateLoaded() { bagTidied = false; stateLoads++; stateLoadedAt = android.os.SystemClock.uptimeMillis() }

    /**
     * The controller looked for around [Gen6Reader.Config.battleUi] by its shape at a menu
     * ([Gen6Reader.battleUiCandidates]), each place checked by its command panel pointing at two battlers' records: the
     * one place that passes, else null. Every [BATTLE_UI_SEARCH_MS] until the menu shows: Y puts the controller somewhere new in
     * nearly every battle, and once a second the companion's menu came up to a second after the game's (PD-F2LPZD, a Thor).
     */
    private fun findBattleUi(config: Gen6Reader.Config): Int? {
        val now = android.os.SystemClock.uptimeMillis()
        if (now - battleUiSearchedAt < BATTLE_UI_SEARCH_MS) return null
        battleUiSearchedAt = now
        val from = config.battleUi - Gen6Reader.BATTLE_UI_SEARCH
        val window = N3dsNative.readMemory(intArrayOf(from, 2 * Gen6Reader.BATTLE_UI_SEARCH)) ?: return null
        val size = Gen6Reader.battleMonBytes(config)
        val found = Gen6Reader.battleUiCandidates(window, from).filter { at ->
            val panel = Gen6Reader.commandPanel(window.copyOfRange(at - from, at - from + 4))
            val ptrs = N3dsNative.readMemory(intArrayOf(panel + config.panelPlayer, 4, panel + config.panelFoe, 4))
            if (ptrs == null || ptrs.size < 8) return@filter false
            val b = java.nio.ByteBuffer.wrap(ptrs).order(java.nio.ByteOrder.LITTLE_ENDIAN)
            listOf(b.getInt(0), b.getInt(4)).all { rec ->
                Gen6Reader.inHeap(rec) && Gen6Reader.battleMon(N3dsNative.readMemory(intArrayOf(rec, size)), config) != null
            }
        }
        if (found.size != 1) return null
        Log.i(TAG, "battle controller at 0x%08X (mapped 0x%08X)".format(found[0], config.battleUi))
        return found[0]
    }

    /** The foe's own record is read in this game's battles: what SHINY ALERT, NUZLOCKE and BOSS RETRY need. */
    val readsFoe: Boolean = Gen6Reader.configFor(titleId)?.foeRecords == true
    @Volatile private var foeSide: Gen6Reader.FoeSide? = null
    private var foeKey: List<Triple<Int, Int, Int>>? = null
    /** The player's trainer ID, public and secret (the last trainer read): a wild foe carries it. */
    @Volatile private var playerId: Pair<Int, Int>? = null
    private val gameMemory = Gen6Reader.Memory { address, n -> N3dsNative.readMemory(intArrayOf(address, n))?.takeIf { it.size >= n } }

    /** The battlers out on each side and which of the player's the game is asking ([Gen6Reader.Battle]). */
    private class Out(val players: List<Gen6Reader.BattleMon>, val foes: List<Gen6Reader.BattleMon>, val asking: Int)

    /** The battlers' records through the words [Gen6Reader.battlerWords] names ([base]: the command panel, 0 for Sun /
     * Moon), [asked] the record of the one the game is asking where those words don't say; the last ones read where they
     * don't hold up. */
    private fun battlers(config: Gen6Reader.Config, base: Int, asked: Int): Out {
        val last = Out(battle?.players.orEmpty(), battle?.foes.orEmpty(), battle?.asking ?: 0)
        val (at, count) = Gen6Reader.battlerWords(config)
        val bytes = N3dsNative.readMemory(intArrayOf(base + at, 4 * count)) ?: return last
        if (bytes.size < 4 * count) return last
        val b = java.nio.ByteBuffer.wrap(bytes).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        val places = config.battlePlacesPath?.let { Gen6Reader.chained(config.battleMenu, it, ::readInt) }?.let { N3dsNative.readMemory(intArrayOf(it, Gen6Reader.BATTLE_PLACES_BYTES)) }
        val records = Gen6Reader.battlerRecords(config, IntArray(count) { b.getInt(4 * it) }, places)
        val all = records.own + records.foes
        if (all.isEmpty()) return last
        val size = Gen6Reader.battleMonBytes(config)
        val recs = N3dsNative.readMemory(all.flatMap { listOf(it, size) }.toIntArray()) ?: return last
        if (recs.size < all.size * size) return last
        val mons = all.mapIndexed { i, _ -> Gen6Reader.battleMon(recs.copyOfRange(i * size, (i + 1) * size), config) }
        // The first of the player's is always one; another place counts only while its record belongs to the same battle.
        val lead = mons.firstOrNull() ?: return last
        fun side(from: Int, places: List<Int>) = places.mapIndexedNotNull { i, rec ->
            mons[from + i]?.takeIf { it.battle == lead.battle }?.let { rec to it }
        }
        val own = side(0, records.own)
        val foes = side(records.own.size, records.foes)
        if (records.own.isEmpty() || own.isEmpty()) return last
        recordAt = own.associate { (rec, m) -> m.source to rec }
        val asking = (records.asking.takeIf { it != 0 } ?: asked).let { rec -> own.indexOfFirst { it.first == rec } }
        return Out(own.map { it.second }, foes.map { it.second }, asking.coerceAtLeast(0))
    }

    /** The last snapshot with [battle]'s fields: the strip follows the battle at once, not at the next sample. */
    private fun publishBattle() {
        val view = lastView ?: return
        ui.post { onSnapshot(withBattle(view)) }
    }

    @Volatile private var lastView: SnapshotView? = null

    /** The wild Pokemon of the zone the player is in, for the HUD's WILD ([Gen6Wild]); empty where there are none. */
    @Volatile var wildHere: List<com.pokedaisy.app.companion.ui.XyWildRow> = emptyList()
        private set
    private var wildZone = -1

    /** The player's place on the Town Map ([Gen6TownMap]), for the HUD's MAP; null off the map (or unread). */
    @Volatile var mapHere: com.pokedaisy.app.companion.ui.XyMapSpot? = null
        private set
    /** [mapHere] as the zone gives it, with the boy's pin (the sampling thread's). */
    private var mapRead: com.pokedaisy.app.companion.ui.XyMapSpot? = null
    private var wildLanguage = -1
    @Volatile private var text: Gen6Text? = null
    /** Where this cart keeps what the companion reads ([N3dsLayout]: X / Y, Omega Ruby / Alpha Sapphire, Sun / Moon). */
    private val layout = N3dsLayout.forTitle(titleId)
    private val moveData by lazy { Gen6Moves.load(rom, layout) }
    private val personalData by lazy { Gen6Personal.load(rom, layout) }
    private val personalInfo by lazy { Gen6Personal.info(rom, layout) }
    /** The tables in the game's code: the machines' moves and the items' pictures (read once, on the sampling thread; a DEX entry's page reads it after). */
    private var codeRead: Gen6Code.Tables? = null
    private val codeTables: Gen6Code.Tables? get() = codeRead ?: text?.let { t ->
        // Once the text is in (the items' count sizes the picture table); a cart it can't be read from isn't tried again.
        (runCatching { Gen6Code.load(rom, layout, t.items.size, Gen6Icons.itemIconCount(rom, layout)) }.getOrNull() ?: Gen6Code.Tables(emptyList(), null)).also { codeRead = it }
    }
    private val itemIcon: (Int) -> String? = { id -> codeTables?.itemIcons?.getOrNull(id)?.let(layout::itemIconAsset) }
    private var bagIds: Set<Int> = emptySet()
    private var machinesSent = false
    private var battleToldUi = false
    private var machineNamesFor: Gen6Text? = null
    private var machineNamesRead: Map<Int, String> = emptyMap()
    /** The machines' move names in the text's language, worked out again when the language changes. */
    private fun machineNames(): Map<Int, String> {
        val t = text ?: return emptyMap()
        if (machineNamesFor !== t) {
            machineNamesRead = codeTables?.machines?.let { N3dsCompanionData.machineMoves(it, t) }.orEmpty()
            machineNamesFor = t
        }
        return machineNamesRead
    }
    /** A species' icon (its first form's) for the shared screens that draw one by number. */
    private val monIcon: (Int) -> String? = { id -> layout.iconIndex(id, 0, false)?.let(layout::iconAsset) }
    /** The Pokédex's caught marks by number ([SnapshotView.ownCaught]), made again when a mark changes. */
    @Volatile private var caughtSet: Set<Int>? = null
    /** The same for anything that asks by item id (a held item in a summary): only what's already read, never a read. */
    private val heldItemIcon: (Int) -> String? = { id -> codeRead?.itemIcons?.getOrNull(id)?.let(layout::itemIconAsset) }
    /** The games whose trainer numbers [Gen6Trainers] knows (X / Y Legacy keeps X's numbers with its own teams, read from
     * its cart; Sun / Moon not yet). */
    private val bossGame = when (titleId) {
        N3dsCart.POKEMON_X_USA, N3dsCart.POKEMON_Y_USA, N3dsCart.POKEMON_X_LEGACY, N3dsCart.POKEMON_Y_LEGACY -> Gen6Trainers.XY
        N3dsCart.POKEMON_OR_USA, N3dsCart.POKEMON_AS_USA -> Gen6Trainers.ORAS
        else -> null
    }
    private var bossBadges = -2
    private var bossChampion = false
    private var bossLanguage = -1

    private fun withBattle(view: SnapshotView): SnapshotView {
        val party = N3dsCompanionData.withBattle(view.party, ownNow)
        val b = battle ?: return view.copy(party = party, inBattle = false, battlePlayer = emptyList(), battleOpponent = emptyList(),
            battleInputState = com.pokedaisy.app.companion.data.BATTLE_INPUT_NONE, isTrainerBattle = null, enemyParty = emptyList(), enemyActive = -1, enemyBattlers = emptyList(),
            isDoubleBattle = false, battleActiveBattler = com.pokedaisy.app.companion.data.BATTLE_POS_PLAYER_LEFT)
        val t = text
        val side = foeSide
        fun placeOf(foe: Gen6Reader.BattleMon) = side?.objects?.indexOf(foe.source) ?: -1
        // The team is read when a foe that's out changes; the ones out follow their battle records' HP as the battle goes on.
        val team = side?.let { N3dsCompanionData.mons(it.team, t, moveData, personalData, layout, personalInfo) }.orEmpty()
            .let { read -> b.foes.fold(read) { l, f -> N3dsCompanionData.withActiveHp(l, placeOf(f), f) } }
        // A fainted one of two is out of it until another takes its place.
        fun standing(l: List<Gen6Reader.BattleMon>) = l.filter { it.hp > 0 }.ifEmpty { l.take(1) }
        // (The companion has two places a side: a triple battle's are the first and the one asked, else the second.)
        val players = standing(b.players).let { l -> if (l.size > 2) listOf(l[0], b.player?.takeIf { it in l && it != l[0] } ?: l[1]) else l }
        val foes = standing(b.foes)
        val foePlaces = foes.map(::placeOf)
        val foeRecords = foePlaces.map { i -> side?.team?.getOrNull(i)?.let { Gen6Personal.index(personalInfo, it.species, it.form) } }
        val wild = side?.let { s -> playerId?.let { (tid, sid) -> Gen6Reader.isWild(s.active, tid, sid) } }
        // Each one out, by its place in the battle's party (two of a species and level told apart), else by its looks.
        val outAt = players.map { p -> ownObjects.indexOf(p.source).takeIf { it in party.indices && ownNow[it] != null } }
        return view.copy(
            party = party,
            inBattle = true,
            isDoubleBattle = players.size > 1,
            battleActiveBattler = if (players.size > 1 && players.indexOf(b.player) == 1) com.pokedaisy.app.companion.data.BATTLE_POS_PLAYER_RIGHT
                else com.pokedaisy.app.companion.data.BATTLE_POS_PLAYER_LEFT,
            // The player's battler is one of the party: its record there gives what the battle's own record isn't read
            // for (status, form, nickname, ability, item).
            battlePlayer = players.mapIndexed { n, p ->
                N3dsCompanionData.battleMon(p, t, moveData, personalData, foes, layout, outAt[n]?.let { i -> listOf(party[i]) } ?: party, foeRecords)
            },
            playerBattlers = players.mapIndexed { n, p -> outAt[n] ?: N3dsCompanionData.partyIndexOf(p, party) },
            // The foe's own record gives its battler what the battle's record isn't read for: form, gender, shininess,
            // nature, IVs, ability and item.
            battleOpponent = foes.mapIndexed { n, f -> N3dsCompanionData.battleMon(f, t, moveData, personalData, layout = layout, party = listOfNotNull(team.getOrNull(foePlaces[n]))) },
            battleInputState = b.input,
            // A trainer's whole party for the FOE TEAM strip; a wild battle has none.
            isTrainerBattle = wild?.let { !it },
            enemyParty = if (wild == false) team else emptyList(),
            enemyActive = if (wild == false) foePlaces.firstOrNull() ?: -1 else -1,
            enemyBattlers = if (wild == false) foePlaces else emptyList(),
        )
    }

    /** The touch screen pressed at ([x], [y]) of its 320 x 240 (or let go), wherever its surface is laid out. */
    private fun touchScreen(down: Boolean, x: Int, y: Int) {
        if (!coreReady) return
        if (!down) { N3dsNative.touch(1, 0, 0, N3dsNative.TOUCH_UP); return }
        val w = touchView.width.takeIf { it > 0 } ?: return
        val h = touchView.height.takeIf { it > 0 } ?: return
        N3dsNative.touch(1, x * w / 320, y * h / 240, N3dsNative.TOUCH_DOWN)
    }

    /** Azahar takes one screenshot at a time (a second one while one is pending gets nothing, and they'd share its
     * buffer): every taker here goes through this, one after the other, trying again a moment later if the game's
     * renderer still had one pending. A state's thumbnail once lost to the field picture and was never written. */
    private val shotLock = Any()

    /** The field menu's bytes ([Gen6Reader.sceneOf]): the field's object from its root, then the pointer and flag in it. */
    private fun fieldMenu(config: Gen6Reader.Config): ByteArray? {
        if (config.fieldMenuWord != 0) {
            val menu = Gen6Reader.chained(config.fieldMenuWord, config.fieldMenuPath, ::readInt) ?: return null
            val hold = Gen6Reader.chained(config.fieldHold, config.fieldHoldPath, ::readInt) ?: return null
            return N3dsNative.readMemory(intArrayOf(menu, 1, hold, 1))
        }
        if (config.fieldMenuRoot == 0) return null
        val root = N3dsNative.readMemory(intArrayOf(config.fieldMenuRoot, 4))?.takeIf { it.size == 4 } ?: return null
        val obj = java.nio.ByteBuffer.wrap(root).order(java.nio.ByteOrder.LITTLE_ENDIAN).getInt(0)
        if (obj !in 0x08000000 until 0x0A000000) return null
        return N3dsNative.readMemory(intArrayOf(obj + config.fieldMenuOffset, Gen6Reader.FIELD_MENU_BYTES))
    }
    private fun screenshot(w: Int, h: Int, bottom: Boolean = false): IntArray? = synchronized(shotLock) {
        repeat(SHOT_TRIES) { i ->
            N3dsNative.screenshot(w, h, bottom)?.let { return it }
            if (!running) return null
            if (i < SHOT_TRIES - 1) Thread.sleep(SHOT_RETRY_MS)
        }
        null
    }

    private fun fieldShot() {
        val px = screenshot(FIELD_SHOT_W, FIELD_SHOT_H) ?: return
        // Not a fade's frame (a door, a screen opening): the backdrop would be black. Every 7th pixel's brightness.
        var sum = 0L
        var n = 0
        for (i in px.indices step 7) { val c = px[i]; sum += ((c shr 16) and 0xFF) + ((c shr 8) and 0xFF) + (c and 0xFF); n++ }
        if (n == 0 || sum / (3 * n) < FIELD_SHOT_DARK) return
        val bmp = runCatching { android.graphics.Bitmap.createBitmap(px, FIELD_SHOT_W, FIELD_SHOT_H, android.graphics.Bitmap.Config.ARGB_8888) }.getOrNull() ?: return
        ui.post { onFieldShot(bmp) }
    }

    // ---- the companion's snapshot -------------------------------------------------------------------------------

    private val sampler = Thread({
        // The cart's icons into rom-art once (a few hundred small files), before the first sample needs them.
        runCatching {
            if (Gen6Icons.extractTo(rom, com.pokedaisy.app.companion.data.RomArt.dir(appFiles.toOkioPath()).toFile(), layout)) com.pokedaisy.app.companion.data.RomArt.announce()
        }.onFailure { Log.w(TAG, "icons failed", it) }
        runCatching {
            if (Gen6Icons.extractItemsTo(rom, com.pokedaisy.app.companion.data.RomArt.dir(appFiles.toOkioPath()).toFile(), layout)) com.pokedaisy.app.companion.data.RomArt.announce()
        }.onFailure { Log.w(TAG, "item icons failed", it) }
        // The Town Map's picture and pin (once per cart), and every zone's place on it (X / Y, Omega Ruby / Alpha
        // Sapphire); Sun / Moon's islands' pictures, the pin following the player ([SmTownMap]).
        val townMap = Gen6TownMap.specFor(layout)
        val townSpots = if (townMap == null) emptyMap() else runCatching {
            if (Gen6TownMap.extractTo(rom, com.pokedaisy.app.companion.data.RomArt.dir(appFiles.toOkioPath()).toFile(), layout)) com.pokedaisy.app.companion.data.RomArt.announce()
            Gen6TownMap.spots(rom, layout)
        }.onFailure { Log.w(TAG, "town map failed", it) }.getOrDefault(emptyMap())
        val girlPin = townMap?.pinAssetGirl?.takeIf { java.io.File(com.pokedaisy.app.companion.data.RomArt.dir(appFiles.toOkioPath()).toFile(), it).isFile }
        val smZones = if (layout.family != N3dsLayout.Family.SM) null else runCatching {
            if (SmTownMap.extractTo(rom, com.pokedaisy.app.companion.data.RomArt.dir(appFiles.toOkioPath()).toFile())) com.pokedaisy.app.companion.data.RomArt.announce()
            SmTownMap.zones(rom)
        }.onFailure { Log.w(TAG, "town map failed", it) }.getOrNull()
        var smLast: com.pokedaisy.app.companion.ui.XyMapSpot? = null
        var smLastIsland = 0
        var smPlacesIsland = -1
        var smPlacesLanguage = -2
        var textLanguage = -1
        var placesLanguage = -2
        var boxTick = 0
        var dexMarks = 0
        var dexLanguage = -2
        var boxSum = -1L
        var boxLanguage = -2
        var boxesView: com.pokedaisy.app.companion.data.BoxesView? = null
        val zones = Gen6Zones.load(rom, layout)
        readItems()
        while (running) {
            if (config != null && !paused) findGame()
            val config = config
            if (config != null && !paused) {
                // No battle as the party is read: what's read is the game's own again ([ownNow]).
                val outside = battle == null
                val sample = N3dsNative.readMemory(Gen6Reader.ranges(config))?.let { Gen6Reader.read(config, it) }
                if (sample != null && sample.party.isNotEmpty()) tidyBag()
                if (sample != null) {
                    // Reloaded when the language changes: a read before the save is loaded (the title) has none yet.
                    if (text == null || sample.language != textLanguage) text = Gen6Text.load(rom, sample.language, layout)?.also { t ->
                        textLanguage = sample.language
                        Gen6Text.languageLetter(sample.language)?.let { l -> ui.post { com.pokedaisy.app.companion.i18n.L10n.applyGameLanguage(l) } }
                        val names = t.items
                        OwnItemNames.lookup = { id -> names.getOrNull(id) }
                        com.pokedaisy.app.companion.data.itemIconLookup = heldItemIcon
                        // The shared screens that name or draw a species by number (HUNT, NUZLOCKE): the cart's.
                        val species = t.species
                        com.pokedaisy.app.companion.data.ownSpeciesNames = { id -> species.getOrNull(id)?.takeIf { it.isNotEmpty() } }
                        com.pokedaisy.app.companion.data.monIconLookup = monIcon
                        // [t], not [text]: that one is only set once this block is done (it was the last language's, or
                        // none, so LEARN named and typed the moves by the older games' tables).
                        moveData?.let { com.pokedaisy.app.companion.data.ownMoveFacts = N3dsCompanionData.moveFacts(it, t) }
                        // The shared screens' type lists (the move page): Gen 6's chart, not the older games'.
                        com.pokedaisy.app.companion.data.OwnTypeChart.chart = Gen6Types.pairs
                        com.pokedaisy.app.companion.data.OwnTypeChart.names = Gen6Types.names
                    }
                    // The MAP tab's places: every spot of the Town Map under its zone's name, once a language.
                    if (placesLanguage != textLanguage && townSpots.isNotEmpty()) {
                        placesLanguage = textLanguage
                        val places = N3dsCompanionData.places(townSpots, zones, text)
                        ui.post { com.pokedaisy.app.companion.ui.XyMapNow.places = places }
                    }
                    // The HUD's WILD list follows the zone (built here, off the UI thread: the cart's zone archive).
                    if (sample.zone != wildZone || wildLanguage != textLanguage) {
                        wildZone = sample.zone
                        wildLanguage = textLanguage
                        val tables = Gen6Wild.load(rom, layout)
                        wildHere = N3dsCompanionData.wild(tables?.getOrNull(sample.zone).orEmpty(), text, layout)
                        val here = wildHere
                        if (tables != null) ui.post { com.pokedaisy.app.companion.ui.XyGuideNow.wild = here; com.pokedaisy.app.companion.ui.XyGuideNow.ready = true }
                        if (townMap != null) mapRead = townSpots[sample.zone]?.let {
                            com.pokedaisy.app.companion.ui.XyMapSpot(
                                townMap.map, townMap.pinAsset, townMap.width, townMap.height, it.x, it.y, it.w, it.h,
                            )
                        }
                    }
                    if (smZones != null && config.playerPos != 0) {
                        // Outdoors: the player's position on its island's picture; indoors: the last outdoor spot there.
                        val island = smZones.island.getOrElse(sample.zone) { 0 }
                        if (island != 0 && smZones.outdoor[sample.zone]) {
                            val posAt = Gen6Reader.chained(config.playerPos, config.playerPosPath, ::readInt)
                            if (posAt != null) N3dsNative.readMemory(intArrayOf(posAt, 12))?.takeIf { it.size == 12 }?.let { pos ->
                                val b = java.nio.ByteBuffer.wrap(pos).order(java.nio.ByteOrder.LITTLE_ENDIAN)
                                val (x, y) = SmTownMap.spot(b.getFloat(0), b.getFloat(8))
                                if (x in 0f..SmTownMap.SIZE.toFloat() && y in 0f..SmTownMap.SIZE.toFloat()) {
                                    smLast = com.pokedaisy.app.companion.ui.XyMapSpot(
                                        SmTownMap.asset(island), null, SmTownMap.SIZE, SmTownMap.SIZE, x, y, 10f, 10f,
                                    )
                                    smLastIsland = island
                                }
                            }
                        }
                        mapRead = if (island != 0 && island == smLastIsland) smLast else null
                        // The MAP tab's places follow the island on show (its outdoor zones' arrival points), once an island and language.
                        if (mapRead != null && (smPlacesIsland != island || smPlacesLanguage != textLanguage)) {
                            smPlacesIsland = island
                            smPlacesLanguage = textLanguage
                            val names = text
                            val places = SmTownMap.places(smZones, island) { z -> Gen6Zones.placeName(zones, names, z) }
                                .map { (name, x, y) -> com.pokedaisy.app.companion.ui.XyMapPlace(name, x, y, 12f, 12f) }
                            ui.post { com.pokedaisy.app.companion.ui.XyMapNow.places = places }
                        }
                    }
                    // The trainer (money, play time, badges, the Pokédex's counts) where the save's blocks are mapped.
                    val trainer = Gen6Reader.trainerRanges(config)?.let { N3dsNative.readMemory(it) }?.let { Gen6Reader.readTrainer(config, it) }
                    if (trainer != null) playerId = trainer.trainerId to trainer.secretId
                    // The PC's boxes, every fifth sample (216 KB): decoded again only when their bytes changed.
                    if (boxTick++ % 5 == 0) Gen6Reader.boxRanges(config)?.let { N3dsNative.readMemory(it) }?.let { raw ->
                        val sum = java.util.zip.CRC32().apply { update(raw) }.value
                        if (sum != boxSum || boxLanguage != textLanguage) {
                            boxSum = sum
                            boxLanguage = textLanguage
                            boxesView = Gen6Reader.readBoxes(raw, personalInfo, config.save ?: Gen6Reader.XY_SAVE)?.let { N3dsCompanionData.boxes(it, text, moveData, personalData, layout, personalInfo) }
                        }
                    }
                    // GUIDE > NEXT BOSS (X / Y, Omega Ruby / Alpha Sapphire: the cart's own teams), again when a badge or the language changed.
                    val bossGame = bossGame
                    if (trainer != null && bossGame != null && trainer.badges >= 0 && (trainer.badges != bossBadges || bossLanguage != textLanguage || trainer.champion != bossChampion)) {
                        bossBadges = trainer.badges
                        bossChampion = trainer.champion
                        bossLanguage = textLanguage
                        val ahead = Gen6Trainers.bosses(rom, bossGame)?.let { N3dsCompanionData.bosses(bossGame.ahead(trainer.badges), it, text, personalData, personalInfo, layout, bossGame, trainer.champion) }.orEmpty()
                        ui.post { com.pokedaisy.app.companion.ui.XyGuideNow.bosses = ahead }
                    }
                    // The DEX tab's list, again when a mark or the language changed; an entry's page is read as it opens.
                    if (trainer != null) {
                        val marks = java.util.Arrays.hashCode(trainer.seen) * 31 + java.util.Arrays.hashCode(trainer.caught)
                        if (marks != dexMarks || dexLanguage != textLanguage) {
                            dexMarks = marks
                            caughtSet = trainer.caught.indices.filter { trainer.caught[it] }.toSet()
                            dexLanguage = textLanguage
                            val rows = N3dsCompanionData.dexRows(trainer, text, personalData, layout, personalInfo)
                            val names = text
                            val detail = { species: Int ->
                                N3dsCompanionData.dexDetail(
                                    species, names, personalInfo, moveData, Gen6Dex.levelUp(rom, layout), Gen6Dex.evolutions(rom, layout),
                                    Gen6Wild.load(rom, layout), { zone -> Gen6Zones.placeName(zones, names, zone) }, layout.family == N3dsLayout.Family.SM,
                                    machines = codeTables?.machines,
                                    metric = dexLanguage != 2, // the save's language: 2 is English
                                    secondVersion = titleId == N3dsCart.POKEMON_Y_USA || titleId == N3dsCart.POKEMON_Y_LEGACY || titleId == N3dsCart.POKEMON_AS_USA ||
                                        titleId == N3dsCart.POKEMON_MOON_USA || titleId == N3dsCart.POKEMON_ULTRA_MOON,
                                )
                            }
                            ui.post { com.pokedaisy.app.companion.ui.XyDexNow.rows = rows; com.pokedaisy.app.companion.ui.XyDexNow.detail = detail }
                        }
                    }
                    val view = SnapshotView(
                        connected = true,
                        game = N3dsCart.kindOf(titleId),
                        pcBoxes = boxesView,
                        money = trainer?.money,
                        ownCaught = trainer?.let { caughtSet },
                        playerGender = trainer?.let { if (it.female) 1 else 0 } ?: -1,
                        trainer = trainer?.let {
                            com.pokedaisy.app.companion.data.TrainerGlance(it.name, it.trainerId, it.hours, it.minutes, it.badges.takeIf { b -> b >= 0 }, it.dexCaught, it.dexSeen)
                        },
                        frameCounter = N3dsNative.frames(),
                        party = N3dsCompanionData.party(sample, text, moveData, personalData, layout, personalInfo),
                        items = N3dsCompanionData.bag(sample, text, itemIcon, machineNames()),
                        location = N3dsCompanionData.location(sample, text, zones),
                        // The zone's place (its line in the place names) as the area: NUZLOCKE's one encounter an area,
                        // a town's buildings counted with it.
                        regionMapSectionId = zones?.getOrNull(sample.zone) ?: -1,
                        // The HUD's REPEL ([Gen6Reader.SaveBlocks.repel]).
                        repelSteps = readRepel(config),
                    )
                    // LEARN's TMs IN THE BAG.
                    val ids = sample.bag.map { it.id }.toSet()
                    if (ids != bagIds) { bagIds = ids; ui.post { com.pokedaisy.app.companion.ui.XyDexNow.bagItems = ids } }
                    // After the last game's clear (stop posts it), so posted from here, once.
                    if (!battleToldUi) { battleToldUi = true; val foe = readsFoe; ui.post { com.pokedaisy.app.companion.ui.XyBattleNow.foeRead = foe } }
                    if (!machinesSent) codeRead?.let { c ->
                        machinesSent = true
                        val all = c.machines.indices.map(Gen6Code::machineItem).toSet()
                        ui.post { com.pokedaisy.app.companion.ui.XyDexNow.machineItems = all }
                    }
                    lastView = view
                    if (outside && battle == null) ownNow = emptyMap()
                    val shown = withBattle(view)
                    // A girl hero's own pin, where the cart has one (Omega Ruby / Alpha Sapphire): on the HUD's map too.
                    val spot = mapRead?.let { m -> if (trainer?.female == true && girlPin != null && m.pin == townMap?.pinAsset) m.copy(pin = girlPin) else m }
                    mapHere = spot
                    val walked = headed && scene == Gen6Reader.Scene.FIELD
                    headed = false
                    ui.post {
                        if (walked) com.pokedaisy.app.companion.ui.HudFade.moved()
                        com.pokedaisy.app.companion.ui.XyMapNow.spot = spot; onSnapshot(shown)
                    }
                }
            }
            autoState()
            try { Thread.sleep(SAMPLE_MS) } catch (_: InterruptedException) { break }
        }
    }, "pokedaisy-n3ds-sample")

    companion object {
        private const val TAG = "pokedaisy/n3ds"
        /** The last game's shutdown, which the next game's thread waits for. */
        @Volatile private var stopping: Thread? = null
        private const val STOP_WAIT_MS = 5000L
        /** [onEnded]'s status when the game's core couldn't be bound (its library missing or not loading). */
        const val CORE_MISSING = -1
        /** Free reads (100 ms each) before the HUD's bottom row comes back. */
        private const val FIELD_FREE_READS = 3
        /** The camera's ease: this much of the factor a frame (about a quarter second from 1x to the farthest step). */
        private const val CAMERA_FRAME_MS = 16L
        private const val CAMERA_RESOLVE_NS = 500_000_000L
        /** The camera's fields ([Gen6Reader.Camera]) in this order: pitch and yaw (degrees here), the distance. */
        private const val CAM_FIELD_COUNT = 3
        private const val CAM_PITCH = 0
        private const val CAM_YAW = 1
        private const val CAM_DISTANCE = 2
        /** ZOOM's factor eases this much a second. */
        private const val CAMERA_ZOOM_RATE = 3f
        /** The right stick, fully pushed: degrees a second; how far it turns / tilts from the game's angle; and the tilt's
         * bounds (degrees, negative = looking down). */
        private const val CAMERA_YAW_SPEED = 90f
        private const val CAMERA_PITCH_SPEED = 45f
        private const val CAMERA_YAW_MAX = 40f
        private const val CAMERA_PITCH_UP = 8f
        private const val CAMERA_PITCH_DOWN = 15f
        private const val CAMERA_PITCH_LOWEST = -75f
        private const val CAMERA_PITCH_HIGHEST = -12f
        /** Which way the circle pad turns with a positive camera turn (checked on the RP6). */
        private const val STICK_TURN_SIGN = -1f
        /** Azahar's Default layout: only used if the touch screen's surface were missing at boot (it never is here). */
        private const val ONE_SURFACE_LAYOUT = 0
        private const val BOOT_WAIT_MS = 60_000L
        private const val RETRY_MS = 250L
        private const val STICK_DEAD = 0.12f
        private const val SAMPLE_MS = 1000L
        /** [autoState]: samples further apart than this (a sleep, a long read) count as this much play. */
        private const val AUTO_STATE_MAX_GAP_MS = 5_000L
        private const val SCENE_MS = 100L
        private const val WILD_LOOK_MS = 2000L
        /** [readOwn]'s once a second, in scene reads. */
        private const val OWN_EVERY = 10
        /** A loaded state's own modules are read by then. */
        private const val STATE_SETTLE_MS = 1000L
        /** [findBattleUi] at most this often while a battle hasn't shown its controller. */
        private const val BATTLE_UI_SEARCH_MS = 200L
        private const val FIND_GAME_MS = 2000L
        /** The field's picture every this many scene reads (5 s; it was every second, each one a GPU wait on the game's
         * thread), at the 3DS's own top-screen size; the first this many reads after the field comes back. */
        private const val FIELD_SHOT_EVERY = 50
        private const val FIELD_SHOT_FIRST = 10
        /** The player standing still this long (ms) before a field picture; else it waits up to [FIELD_SHOT_LATE] reads. */
        private const val FIELD_SHOT_IDLE_MS = 400L
        private const val FIELD_SHOT_LATE = 250
        /** Scene reads the field must hold coming out of one of the game's screens (see the scene thread). */
        private const val SCREEN_TO_FIELD_READS = 11
        /** [screenshot]'s tries, a frame or so apart. */
        private const val SHOT_TRIES = 3
        private const val SHOT_RETRY_MS = 20L
        /** A field picture darker than this on average (0-255) is a fade's, not kept. */
        private const val FIELD_SHOT_DARK = 24
        private const val FIELD_SHOT_W = 400
        private const val FIELD_SHOT_H = 240
    }
}
