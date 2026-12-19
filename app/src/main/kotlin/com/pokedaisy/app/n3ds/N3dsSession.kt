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
) {
    val topView = SurfaceView(context)
    /** Over the top screen when it floats in (ONE SCREEN): drawn above the other surfaces. */
    val touchView = SurfaceView(context).apply { setZOrderMediaOverlay(true) }

    private val ui = Handler(Looper.getMainLooper())
    private val userDir = N3dsSaves.root(context).absolutePath
    private val appFiles = context.filesDir
    private var topReady = false
    private var touchReady = false
    private var thread: Thread? = null
    @Volatile private var running = false
    @Volatile private var paused = false

    val started get() = thread != null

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
            N3dsNative.setSurface(which, holder.surface)
            ready(true)
            maybeStart()
        }
        override fun surfaceDestroyed(holder: SurfaceHolder) {
            ready(false)
            if (!retired) N3dsNative.setSurface(which, null)
        }
    }

    /** Stopped for good: its surface callbacks no longer touch the native surfaces (the next game's by then). */
    @Volatile private var retired = false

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
            runCatching { stopping?.join(STOP_WAIT_MS) }
            N3dsNative.init(userDir)
            N3dsNative.setResolution(resolution)
            N3dsNative.setSpeed(speed)
            applyVolume()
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
            }
            ui.post { onEnded(result) }
        }, "pokedaisy-n3ds").also { it.start() }
        pump.start()
        sampler.start()
        scenes.start()
        camera.start()
    }

    /** Paused by the activity ([setPaused]): it's in the background. */
    val pausedNow get() = paused

    fun setPaused(p: Boolean) {
        paused = p
        if (started) N3dsNative.setPaused(p)
    }

    /** Stops the game for good (the activity leaves it); blocks until Azahar has shut down, a few seconds at most. */
    fun stop(after: () -> Unit = {}) {
        retired = true
        wanted = false
        running = false
        com.pokedaisy.app.GameVolume.removeListener(volumeListener)
        OwnItemNames.lookup = null
        com.pokedaisy.app.companion.data.itemIconLookup = null
        com.pokedaisy.app.companion.data.ownMoveFacts = null
        com.pokedaisy.app.companion.data.OwnTypeChart.names = emptyMap()
        com.pokedaisy.app.companion.data.OwnTypeChart.chart = emptyMap()
        ui.post { com.pokedaisy.app.companion.ui.XyMapNow.spot = null; com.pokedaisy.app.companion.ui.XyMapNow.places = emptyList(); com.pokedaisy.app.companion.ui.XyDexNow.rows = emptyList(); com.pokedaisy.app.companion.ui.XyDexNow.machineItems = emptySet(); com.pokedaisy.app.companion.ui.XyDexNow.bagItems = emptySet(); com.pokedaisy.app.companion.ui.XyDexNow.detail = null; com.pokedaisy.app.companion.ui.XyGuideNow.ready = false; com.pokedaisy.app.companion.ui.XyGuideNow.wild = emptyList(); com.pokedaisy.app.companion.ui.XyGuideNow.bosses = emptyList() }
        val game = thread ?: run { after(); return }
        thread = null
        // Off the UI thread (2026-11-29: a switch to another 3DS game froze the UI up to 5 s while Azahar shut down,
        // and a key press meanwhile was an ANR). The next game's thread waits for it ([stopping]); [after] (dropping
        // the views it draws into) runs on the UI thread once it's down.
        stopping = Thread({
            N3dsNative.stop()
            runCatching { game.join(STOP_WAIT_MS) }
            ui.post(after)
        }, "pokedaisy-n3ds-stop").also { it.start() }
    }

    // ---- input ---------------------------------------------------------------------------------------------------

    /** The hat / D-pad from joystick motion (the app's own input turns the stick into the D-pad; here it's the circle
     * pad's, [setStick]). */
    @Volatile private var hatBits = 0

    /** The left stick as the circle pad, and the hat as the D-pad. */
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
        val hx = event.getAxisValue(MotionEvent.AXIS_HAT_X)
        val hy = event.getAxisValue(MotionEvent.AXIS_HAT_Y)
        hatBits = (if (hx < -0.5f) com.pokedaisy.app.companion.data.CoreKey.LEFT else 0) or (if (hx > 0.5f) com.pokedaisy.app.companion.data.CoreKey.RIGHT else 0) or
            (if (hy < -0.5f) com.pokedaisy.app.companion.data.CoreKey.UP else 0) or (if (hy > 0.5f) com.pokedaisy.app.companion.data.CoreKey.DOWN else 0)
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
    private var lastPadY = Float.NaN

    private val pump = Thread({
        var last = -1
        var pass = 0
        var tap = 0
        while (running) {
            if (pass++ % 4 == 0) tap = input.tapMask()
            val now = buttons(input.mask or hatBits or tap)
            if (now != last) {
                if (now and N3dsNative.Button.X != 0 && (last == -1 || last and N3dsNative.Button.X == 0)) xPressedAt = android.os.SystemClock.uptimeMillis()
                N3dsNative.setButtons(now)
                last = now
            }
            // The circle pad turned as the camera is ([stickTurn]): up walks away from it, as in a modern game.
            val turn = Math.toRadians((stickTurn * STICK_TURN_SIGN).toDouble())
            val c = kotlin.math.cos(turn).toFloat()
            val sn = kotlin.math.sin(turn).toFloat()
            val px = stickX * c - stickY * sn
            val py = stickX * sn + stickY * c
            if (px != lastPadX || py != lastPadY) { N3dsNative.setStick(px, py); lastPadX = px; lastPadY = py }
            if (now != 0 || px != 0f || py != 0f) inputActiveAt = android.os.SystemClock.uptimeMillis()
            try { Thread.sleep(4) } catch (_: InterruptedException) { break }
        }
    }, "pokedaisy-n3ds-input")

    private fun touch(e: MotionEvent, which: Int = 1) {
        if (!started) return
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
        if (started) N3dsNative.touch(1, 0, 0, N3dsNative.TOUCH_UP)
    }

    // ---- speed and states ----------------------------------------------------------------------------------------

    /** 3DS RESOLUTION: the game drawn at this many times the console's own (Azahar's resolution factor). Set before the
     * game starts ([setResolution] changes it while it runs: Azahar reads the factor as it draws). */
    @Volatile var resolution: Int = com.pokedaisy.app.companion.n3dsResolutionDefault()
        private set

    fun setResolution(scale: Int) {
        resolution = scale
        if (started) N3dsNative.setResolution(scale)
    }

    /** SOUND > GAME VOLUME / MUTE GAME reach Azahar's own output (the GBA / DS engine's audio track isn't playing). A
     * core built before the call existed is left at full volume. */
    private fun applyVolume() {
        runCatching { N3dsNative.setVolume((com.pokedaisy.app.GameVolume.gain * 1000).toInt()) }
    }
    private val volumeListener: () -> Unit = { if (running) applyVolume() }

    /** Fast-forward at [percent] of real time (100 = normal, 0 = flat out). */
    fun setSpeed(percent: Int) {
        speed = percent
        if (started) N3dsNative.setSpeed(percent)
    }

    /** The speed asked for last, which a game that hasn't started yet takes as it starts (GAME SPEED is kept per game). */
    @Volatile private var speed = 100

    /** Off the UI thread: Azahar takes / loads it between two frames. [done] on the UI thread. */
    fun saveState(file: File, done: (Boolean) -> Unit) {
        if (!started) return done(false)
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
        if (!started) return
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
        if (!started || !file.isFile) return done(false)
        Thread { val ok = N3dsNative.loadState(file.absolutePath); ui.post { done(ok) } }.start()
    }

    /** [loadState] once the game has booted (Azahar takes no state before that): tried every [RETRY_MS] for up to
     * [BOOT_WAIT_MS]; [done] on the UI thread. For a game restarted where it was ([PokeDaisyActivity]'s turn). */
    fun loadStateWhenUp(file: File, done: (Boolean) -> Unit) {
        if (!file.isFile) return done(false)
        Thread {
            val until = android.os.SystemClock.uptimeMillis() + BOOT_WAIT_MS
            var ok = false
            while (!ok && !retired && android.os.SystemClock.uptimeMillis() < until) {
                ok = started && running && N3dsNative.loadState(file.absolutePath)
                if (!ok) Thread.sleep(RETRY_MS)
            }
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

    /** The game holds the player on the field ([Gen6Reader.Config.fieldHold]): its text box may be up; [onFieldHeld]. */
    @Volatile var fieldHeld = false
        private set
    private var freeReads = 0

    private val scenes = Thread({
        val config = Gen6Reader.configFor(titleId)
        var lastModules: String? = null
        // A change counts once two reads in a row agree (between two screens the modules come and go). Out of one of
        // the game's screens, the field counts only after a second of it: on the way back to the X menu the field's
        // module loads about a second before the menu is set again (the window went away and came back).
        var seen: Gen6Reader.Scene? = null
        var streak = 0
        var pass = 0
        var fieldReads = 0
        var shotAtRead = -1   // fieldReads at the last field picture since the field came back (-1: none yet)
        while (running && config != null && config.staticModule != 0) {
            if (!paused) {
                val modules = N3dsNative.modules(config.staticModule)
                if (modules != null) {
                    if (modules != lastModules) { Log.d(TAG, "modules: ${modules.replace('\n', ',')}"); lastModules = modules }
                    val onField = modules.split('\n').contains(config.fieldModule)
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
        for ((base, len) in listOf(0x005A6000 to 0x260000, 0x08000000 to 0xF00000)) {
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
        val config = Gen6Reader.configFor(titleId)
        while (running && config?.camera != null) {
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
        val cam = Gen6Reader.configFor(titleId)?.camera ?: return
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
        log = { com.pokedaisy.app.Diagnostics.note(Log.INFO, com.pokedaisy.app.Diagnostics.TAG, it) })

    /** The scene thread's battle read: its controller, then (with a command panel) the two battlers' records; Sun /
     * Moon's from their menu bytes and their battler pointers ([Gen6Reader.Config.battleMenu]). */
    private fun readBattle(config: Gen6Reader.Config, battleModules: String?) {
        if (battleModules == null) battleUiSure = false
        if (battleUiAt == 0) battleUiAt = config.battleUi
        val now = when {
            battleModules == null -> null
            config.battleUi != 0 -> {
                var ui = N3dsNative.readMemory(intArrayOf(battleUiAt, Gen6Reader.battleUiBytes(config)))
                if (!battleUiSure) {
                    if (Gen6Reader.battleUiAtMenu(ui)) battleUiSure = true
                    else findBattleUi(config)?.let { found ->
                        battleUiAt = found
                        battleUiSure = true
                        ui = N3dsNative.readMemory(intArrayOf(found, Gen6Reader.battleUiBytes(config)))
                    }
                }
                // Until the controller has shown a menu, what's at the address may be anything: no input read from it.
                if (!battleUiSure) ui = null
                val panel = Gen6Reader.commandPanel(ui)
                val (player, foe) = if (panel != 0) battlers(config, panel + config.panelPlayer, panel + config.panelFoe)
                    else battle?.player to battle?.foe
                val input = Gen6Reader.battleInput(ui, config.bagUiAt, config.screensAt)
                if (input != battle?.input) logBattleInput(input, ui, config)
                Gen6Reader.Battle(input, player, foe)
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
                val (player, foe) = battlers(config, config.battlerPlayer, config.battlerFoe)
                Gen6Reader.Battle(input, player, foe)
            }
            else -> null
        }
        // The foe's side from the battle's own objects (X / Y, Omega Ruby / Alpha Sapphire): read when the foe that's out
        // changes, and again until it holds up (a battle still being built reads as nothing).
        val foe = now?.foe
        val key = foe?.let { Triple(it.source, it.species, it.level) }
        var sideChanged = false
        if (foe == null) {
            if (foeSide != null) sideChanged = true
            foeSide = null
            foeKey = null
        } else if (key != foeKey && foe.source != 0) {
            Gen6Reader.foeSide(config, foe, gameMemory)?.let { foeSide = it; foeKey = key; sideChanged = true }
        }
        if (now == battle && !sideChanged) return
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

    /**
     * The controller looked for around [Gen6Reader.Config.battleUi] by its shape at a menu
     * ([Gen6Reader.battleUiCandidates]), each place checked by its command panel pointing at two battlers' records: the
     * one place that passes, else null. At most once a second (a battle's intro shows no menu for a few seconds).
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
                Gen6Reader.inHeap(rec) && Gen6Reader.battleMon(N3dsNative.readMemory(intArrayOf(rec, size)), config.battleMovesAt) != null
            }
        }
        if (found.size != 1) return null
        Log.i(TAG, "battle controller at 0x%08X (mapped 0x%08X)".format(found[0], config.battleUi))
        return found[0]
    }

    /** The foe's own record is read in this game's battles (X / Y, Omega Ruby / Alpha Sapphire): what SHINY ALERT needs. */
    val readsFoe: Boolean = (Gen6Reader.configFor(titleId)?.battleUi ?: 0) != 0
    @Volatile private var foeSide: Gen6Reader.FoeSide? = null
    private var foeKey: Triple<Int, Int, Int>? = null
    /** The player's trainer ID, public and secret (the last trainer read): a wild foe carries it. */
    @Volatile private var playerId: Pair<Int, Int>? = null
    private val gameMemory = Gen6Reader.Memory { address, n -> N3dsNative.readMemory(intArrayOf(address, n))?.takeIf { it.size >= n } }

    /** The battlers' records through the words at [playerAt] / [foeAt] (the last ones read where a word isn't one). */
    private fun battlers(config: Gen6Reader.Config, playerAt: Int, foeAt: Int): Pair<Gen6Reader.BattleMon?, Gen6Reader.BattleMon?> {
        var player: Gen6Reader.BattleMon? = battle?.player
        var foe: Gen6Reader.BattleMon? = battle?.foe
        val ptrs = N3dsNative.readMemory(intArrayOf(playerAt, 4, foeAt, 4))
        if (ptrs == null || ptrs.size < 8) return player to foe
        val b = java.nio.ByteBuffer.wrap(ptrs).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        val p = b.getInt(0).takeIf(Gen6Reader::inHeap)
        val f = b.getInt(4).takeIf(Gen6Reader::inHeap)
        val size = Gen6Reader.battleMonBytes(config)
        val ranges = listOfNotNull(p, f).flatMap { listOf(it, size) }.toIntArray()
        val recs = if (ranges.isEmpty()) null else N3dsNative.readMemory(ranges)
        if (recs != null && recs.size >= ranges.size / 2 * size) {
            var at = 0
            fun next() = recs.copyOfRange(at, at + size).also { at += size }
            if (p != null) player = Gen6Reader.battleMon(next(), config.battleMovesAt)
            if (f != null) foe = Gen6Reader.battleMon(next(), config.battleMovesAt)
        }
        return player to foe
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
    /** The same for anything that asks by item id (a held item in a summary): only what's already read, never a read. */
    private val heldItemIcon: (Int) -> String? = { id -> codeRead?.itemIcons?.getOrNull(id)?.let(layout::itemIconAsset) }
    /** The retail games whose trainer numbers [Gen6Trainers] knows (X / Y Legacy edits its trainers; Sun / Moon not yet). */
    private val bossGame = when (titleId) {
        N3dsCart.POKEMON_X_USA, N3dsCart.POKEMON_Y_USA -> Gen6Trainers.XY
        N3dsCart.POKEMON_OR_USA, N3dsCart.POKEMON_AS_USA -> Gen6Trainers.ORAS
        else -> null
    }
    private var bossBadges = -2
    private var bossChampion = false
    private var bossLanguage = -1

    private fun withBattle(view: SnapshotView): SnapshotView {
        val b = battle ?: return view.copy(inBattle = false, battlePlayer = emptyList(), battleOpponent = emptyList(),
            battleInputState = com.pokedaisy.app.companion.data.BATTLE_INPUT_NONE, isTrainerBattle = null, enemyParty = emptyList(), enemyActive = -1, enemyBattlers = emptyList())
        val t = text
        val side = foeSide
        val team = side?.let { N3dsCompanionData.mons(it.team, t, moveData, personalData, layout, personalInfo) }.orEmpty()
        val foeRecord = side?.let { Gen6Personal.index(personalInfo, it.active.species, it.active.form) }
        val wild = side?.let { s -> playerId?.let { (tid, sid) -> Gen6Reader.isWild(s.active, tid, sid) } }
        return view.copy(
            inBattle = true,
            // The player's battler is one of the party: its record there gives what the battle's own record isn't read
            // for (status, form, nickname, ability, item).
            battlePlayer = listOfNotNull(b.player?.let { N3dsCompanionData.battleMon(it, t, moveData, personalData, b.foe, layout, view.party, foeRecord) }),
            playerBattlers = listOfNotNull(b.player?.let { N3dsCompanionData.partyIndexOf(it, view.party) }),
            // The foe's own record gives its battler what the battle's record isn't read for: form, gender, shininess,
            // nature, IVs, ability and item.
            battleOpponent = listOfNotNull(b.foe?.let { N3dsCompanionData.battleMon(it, t, moveData, personalData, layout = layout, party = listOfNotNull(team.getOrNull(side?.activeIndex ?: -1))) }),
            battleInputState = b.input,
            // A trainer's whole party for the FOE TEAM strip; a wild battle has none.
            isTrainerBattle = wild?.let { !it },
            enemyParty = if (wild == false) team else emptyList(),
            enemyActive = if (wild == false) side?.activeIndex ?: -1 else -1,
            enemyBattlers = if (wild == false && side != null) listOf(side.activeIndex) else emptyList(),
        )
    }

    /** The touch screen pressed at ([x], [y]) of its 320 x 240 (or let go), wherever its surface is laid out. */
    private fun touchScreen(down: Boolean, x: Int, y: Int) {
        if (!started) return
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
        val config = Gen6Reader.configFor(titleId)
        var textLanguage = -1
        var placesLanguage = -2
        var boxTick = 0
        var dexMarks = 0
        var dexLanguage = -2
        var boxSum = -1L
        var boxLanguage = -2
        var boxesView: com.pokedaisy.app.companion.data.BoxesView? = null
        val zones = Gen6Zones.load(rom, layout)
        while (running) {
            if (config != null && !paused) {
                val sample = N3dsNative.readMemory(Gen6Reader.ranges(config))?.let { Gen6Reader.read(config, it) }
                if (sample != null) {
                    // Reloaded when the language changes: a read before the save is loaded (the title) has none yet.
                    if (text == null || sample.language != textLanguage) text = Gen6Text.load(rom, sample.language, layout)?.also { t ->
                        textLanguage = sample.language
                        Gen6Text.languageLetter(sample.language)?.let { l -> ui.post { com.pokedaisy.app.companion.i18n.L10n.applyGameLanguage(l) } }
                        val names = t.items
                        OwnItemNames.lookup = { id -> names.getOrNull(id) }
                        com.pokedaisy.app.companion.data.itemIconLookup = heldItemIcon
                        moveData?.let { com.pokedaisy.app.companion.data.ownMoveFacts = N3dsCompanionData.moveFacts(it, text) }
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
                        if (townMap != null) mapHere = townSpots[sample.zone]?.let {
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
                        mapHere = if (island != 0 && island == smLastIsland) smLast else null
                        // The MAP tab's places follow the island on show (its outdoor zones' arrival points), once an island and language.
                        if (mapHere != null && (smPlacesIsland != island || smPlacesLanguage != textLanguage)) {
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
                                        titleId == N3dsCart.POKEMON_MOON_USA,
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
                        playerGender = trainer?.let { if (it.female) 1 else 0 } ?: -1,
                        trainer = trainer?.let {
                            com.pokedaisy.app.companion.data.TrainerGlance(it.name, it.trainerId, it.hours, it.minutes, it.badges.takeIf { b -> b >= 0 }, it.dexCaught, it.dexSeen)
                        },
                        frameCounter = N3dsNative.frames(),
                        party = N3dsCompanionData.party(sample, text, moveData, personalData, layout, personalInfo),
                        items = N3dsCompanionData.bag(sample, text, itemIcon, machineNames()),
                        location = N3dsCompanionData.location(sample, text, zones),
                    )
                    // LEARN's TMs IN THE BAG.
                    val ids = sample.bag.map { it.id }.toSet()
                    if (ids != bagIds) { bagIds = ids; ui.post { com.pokedaisy.app.companion.ui.XyDexNow.bagItems = ids } }
                    if (!machinesSent) codeRead?.let { c ->
                        machinesSent = true
                        val all = c.machines.indices.map(Gen6Code::machineItem).toSet()
                        ui.post { com.pokedaisy.app.companion.ui.XyDexNow.machineItems = all }
                    }
                    lastView = view
                    val shown = withBattle(view)
                    // A girl hero's own pin, where the cart has one (Omega Ruby / Alpha Sapphire).
                    val spot = mapHere?.let { m -> if (trainer?.female == true && girlPin != null && m.pin == townMap?.pinAsset) m.copy(pin = girlPin) else m }
                    ui.post { com.pokedaisy.app.companion.ui.XyMapNow.spot = spot; onSnapshot(shown) }
                }
            }
            try { Thread.sleep(SAMPLE_MS) } catch (_: InterruptedException) { break }
        }
    }, "pokedaisy-n3ds-sample")

    companion object {
        private const val TAG = "pokedaisy/n3ds"
        /** The last game's shutdown, which the next game's thread waits for. */
        @Volatile private var stopping: Thread? = null
        private const val STOP_WAIT_MS = 5000L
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
        private const val SCENE_MS = 100L
        /** [findBattleUi] at most this often while a battle hasn't shown its controller. */
        private const val BATTLE_UI_SEARCH_MS = 1000L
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
