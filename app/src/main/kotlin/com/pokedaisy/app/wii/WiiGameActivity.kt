package com.pokedaisy.app.wii

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Bundle
import android.os.SystemClock
import android.util.Log
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.pokedaisy.app.DualScreenPresentation
import com.pokedaisy.app.Prefs
import com.pokedaisy.app.Screens
import com.pokedaisy.app.companion.data.GameKind
import com.pokedaisy.app.companion.data.MemoryReader
import com.pokedaisy.app.companion.data.PbrArt
import com.pokedaisy.app.companion.data.PbrReader
import com.pokedaisy.app.companion.data.RomArt
import com.pokedaisy.app.companion.data.SnapshotView
import com.pokedaisy.app.companion.data.TelemetryDecodeException
import com.pokedaisy.app.companion.data.activeGame
import com.pokedaisy.app.companion.data.battleRevolution
import com.pokedaisy.app.companion.data.buildSnapshotView
import com.pokedaisy.app.companion.i18n.tr
import com.pokedaisy.app.companion.ui.CompanionBack
import com.pokedaisy.app.companion.ui.CompanionKeys
import com.pokedaisy.app.companion.ui.CompanionScreen
import com.pokedaisy.app.companion.ui.MenuKey
import com.pokedaisy.app.PcCompanionWindow
import com.pokedaisy.app.companion.ui.OptionColors
import com.pokedaisy.app.companion.ui.theme.AppTheme
import java.io.File
import okio.Path.Companion.toOkioPath
import kotlin.concurrent.thread
import kotlin.math.abs

/**
 * A Wii game (FeatureFlags.wii, Battle Revolution first: docs/plans/battle-revolution.md) on Dolphin ([WiiNative]),
 * drawn by Dolphin into this activity's [SurfaceView]. Its own screen for now, like the PC games' first version. With a
 * second screen the companion is there ([CompanionScreen]: PARTY and, in a battle, BATTLE), fed by [PbrReader] about twice
 * a second; PBR runs as PLATINUM for the names and moves ([battleRevolution]).
 *
 * Controls: the device's buttons are the Wii Remote's (A, B, the D-pad; X = 2, Y = 1, START = +, SELECT = -), the
 * remote held upright, as the game starts (its OPTIONS can switch it to sideways, which turns the D-pad: [sideways]).
 * The pointer: a finger on the game aims it and lifting it presses A there; the right stick moves it. BACK closes the
 * game (the save is the game's own, written by its SAVE menu; [WiiFiles.backupSave] copies it before every start).
 */
class WiiGameActivity : ComponentActivity() {

    companion object {
        /** The last disc's shutdown (onDestroy), which the next disc's game thread waits for. */
        @Volatile private var stopping: Thread? = null
        /** The disc image's path. */
        const val EXTRA_DISC = "disc"
        /** Debug builds: a Dolphin state loaded once the game runs (a battle from native-capture/wii_dump). */
        const val EXTRA_STATE = "state"
        /** Debug builds: `adb shell am broadcast -a <this> --ei bits B --ei ms N [--ef x X --ef y Y]` holds [WiiNative.Button]
         * bits B for N ms (the pointer at X, Y first): exact presses for testing, which `input keyevent` can't give. */
        const val DEBUG_INPUT = "com.pokedaisy.app.debug.WII_INPUT"
        private const val TAG = "pokedaisy/wii"
        /** How long a tap's A is held, so the game reads it. */
        private const val TAP_A_MS = 80L
        /** How long the pointer rests where a finger put it before the tap's A: the game moves its highlight under the
         * pointer first, and an A sooner (a quick tap lifts in ~100 ms) pressed whatever was highlighted before. */
        private const val POINTER_SETTLE_MS = 200L
        /** The right stick's pointer speed: screen widths a second at full tilt. */
        private const val STICK_SPEED = 1.2f
        /**
         * Where the game draws the pointer for an aim (both -1..1, y up): about [POINT_X] x across, [POINT_Y] y + [POINT_Y0]
         * up and down, with the reach pk_wii gives the Wii Remote (SetPointerReach: no vertical offset, 40 / 32 degrees,
         * so the whole picture is within an aim of about 0.85). Fitted headless on Battle Revolution's hub (wii_dump, seven
         * aims); [touch] inverts it so the pointer lands under the finger.
         */
        private const val POINT_X = 1.17f
        private const val POINT_Y = 1.24f
        private const val POINT_Y0 = 0.06f
        /** How often the companion reads the battle. */
        private const val SAMPLE_MS = 500L
        private const val CURSOR_MS = 100L
        /** BACK held this long closes the game (one screen), as a GBA game's. */
        private const val BACK_HOLD_MS = 600L
        /** R2 held: the game at this many percent of real time. */
        private const val FF_PERCENT = 300
        /** A resume state is written once the game has run this long (not over its boot), and waited for this long. */
        private const val RESUME_MIN_FRAMES = 600L
        private const val RESUME_WAIT_MS = 15_000L
        /** Battle Revolution's game ids (RPBE01 the US disc; the others' letters after RPB). */
        private const val PBR_ID = "RPB"

        /** Dolphin is set up once per process ([WiiNative.init]); a second game in it reuses that. */
        @Volatile private var initialised = false
    }

    private lateinit var surface: SurfaceView
    private var gameThread: Thread? = null
    private var audioThread: Thread? = null
    private var sampleThread: Thread? = null
    /** Debug builds: the last sample logged, so each change is logged once. */
    private var lastSampleLog = ""
    /** What the companion shows: LOADING until a sample comes in. */
    private var snapshot by mutableStateOf(SnapshotView(connected = true, game = GameKind.PLATINUM))
    private val companionBack = CompanionBack()
    private var presentation: DualScreenPresentation? = null
    private var debugInput: android.content.BroadcastReceiver? = null
    @Volatile private var running = false
    private var keyBits = 0
    private var stickBits = 0
    private var tapA = false
    /** The companion's battle buttons' presses ([battleInput]), held with the player's. */
    @Volatile private var steerBits = 0
    /** The remote held sideways (the game's OPTIONS > sideways): the D-pad is turned a quarter. */
    private var sideways = false
    private var pointerX = 0f
    private var pointerY = 0f
    private var pointerOn = false
    private var stickX = 0f
    private var stickY = 0f
    private var lastStickAt = 0L
    /** When the finger on the game went down. */
    private var touchDownAt = 0L

    /** One screen: the companion's window over the game ([PcCompanionWindow], the PC games' and a GBA game's), its keys. */
    private var windowOpen by mutableStateOf(false)
    private val companionKeys = CompanionKeys()
    private var windowView: ComposeView? = null
    private var backDownAt = 0L
    private var backHeld = false
    private var lastBack = 0L
    private var stickKeys = 0

    /** The disc's game id (RPBE01), its resume state's name. */
    private var gameId: String? = null
    /** CLOSE GAME / BACK held: the resume state being written before the activity finishes. */
    @Volatile private var closing = false
    /** R2 held: fast-forward ([FF_PERCENT]). */
    private var fastForward = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowCompat.getInsetsController(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
        val disc = intent?.getStringExtra(EXTRA_DISC)?.let(::File)
        if (disc == null || !disc.isFile || !WiiNative.available) {
            Toast.makeText(this, tr("THE GAME DIDN'T START"), Toast.LENGTH_LONG).show()
            finish()
            return
        }
        surface = SurfaceView(this)
        surface.holder.addCallback(object : SurfaceHolder.Callback {
            override fun surfaceCreated(holder: SurfaceHolder) = WiiNative.setSurface(holder.surface)
            override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) =
                WiiNative.setSurface(holder.surface)
            override fun surfaceDestroyed(holder: SurfaceHolder) = WiiNative.setSurface(null)
        })
        surface.setOnTouchListener { v, e -> touch(v.width, v.height, e); true }
        setContentView(FrameLayout(this).apply {
            addView(surface)
            // The companion's window and its edge tab over the game (one screen; empty with a second screen).
            addView(ComposeView(this@WiiGameActivity).also { windowView = it }.apply { setContent { AppTheme { Window() } } })
        })
        if (com.pokedaisy.app.BuildConfig.DEBUG) registerDebugInput()
        // The disc's name and a spinner until Dolphin draws (a disc takes a few seconds to boot).
        startCover.show(runCatching { com.pokedaisy.app.GameTitles.label(this, com.pokedaisy.app.Prefs(this), disc) }.getOrNull()) {
            if (running) runCatching { WiiNative.frames() }.getOrDefault(0L) else 0L
        }
        start(disc)
    }

    private val startCover by lazy { com.pokedaisy.app.GameStartCover(this) }

    private fun start(disc: File) {
        // No console keys are built in: without the player's keys.bin the disc can't be read (the library asks for it).
        if (!WiiKeys.present(this)) {
            Log.w(TAG, "no keys.bin: back to the library")
            finish()
            return
        }
        running = true
        val gameId = WiiDisc.gameId(disc)
        this.gameId = gameId
        gameThread = thread(name = "pokedaisy-wii") {
            // The disc before this one may still be shutting down (onDestroy): Dolphin is one per process.
            runCatching { stopping?.join(10_000) }
            if (gameId != null) runCatching { WiiFiles.backupSave(this, gameId) }
                .onFailure { Log.w(TAG, "save backup failed", it) }
            if (!initialised) {
                initialised = WiiNative.init(WiiFiles.userDir(this).absolutePath, WiiFiles.sysDir(this).absolutePath,
                    com.pokedaisy.app.BuildConfig.DEBUG)
            }
            val status = if (initialised) WiiNative.run(disc.absolutePath) else 1
            Log.i(TAG, "game ended: $status")
            running = false
            runOnUiThread { if (!isFinishing) finish() }
        }
        audioThread = thread(name = "pokedaisy-wii-audio") { playAudio() }
        sampleThread = thread(name = "pokedaisy-wii-sample") { sample() }
        if (gameId?.startsWith(PBR_ID) == true) extractArt(disc)
    }

    /** RESUME GAMES: the state the game was left in, if the save is still the one it was made over (else it's set aside,
     * never loaded: [WiiFiles.resumeMatches]). */
    private fun resumePath(): String? {
        val id = gameId ?: return null
        if (!Prefs(this).autoResume) return null
        if (WiiFiles.resumeMatches(this, id)) return WiiFiles.resumeState(this, id).absolutePath
        WiiFiles.setResumeAside(this, id)
        return null
    }

    /** Writes the resume state ([WiiFiles.resumeState]) and the save's digest beside it; waits for Dolphin's writer (a
     * temp file renamed into place), at most [RESUME_WAIT_MS]. Off the UI thread. */
    private fun saveResume() {
        val id = gameId ?: return
        if (!running || WiiNative.frames() < RESUME_MIN_FRAMES) return
        val state = WiiFiles.resumeState(this, id)
        state.parentFile?.mkdirs()
        state.delete()
        WiiNative.saveState(state.absolutePath)
        val until = SystemClock.uptimeMillis() + RESUME_WAIT_MS
        while (!state.isFile && SystemClock.uptimeMillis() < until) SystemClock.sleep(50)
        if (state.isFile) WiiFiles.noteResume(this, id) else Log.w(TAG, "resume state not written")
    }

    /** CLOSE GAME, BACK held: the resume state first, then out (the game stops in onDestroy). */
    private fun closeGame() {
        if (closing) return
        closing = true
        if (!running) { finish(); return }
        thread(name = "pokedaisy-wii-close") {
            runCatching { saveResume() }.onFailure { Log.w(TAG, "resume state failed", it) }
            runOnUiThread { finish() }
        }
    }

    /** Battle Revolution's Pokemon faces for the companion, rebuilt from the player's disc once ([PbrArt]). */
    private fun extractArt(disc: File) {
        val dir = RomArt.dir(filesDir.toOkioPath())
        if (PbrArt.extracted(dir)) return
        thread(name = "pokedaisy-wii-art") {
            runCatching {
                val faces = WiiNative.readDiscFile(disc.absolutePath, PbrArt.FACE_ARCHIVE, 32 shl 20) ?: error("no ${PbrArt.FACE_ARCHIVE}")
                val table = WiiNative.readDiscFile(disc.absolutePath, PbrArt.TABLE_ARCHIVE, 32 shl 20) ?: error("no ${PbrArt.TABLE_ARCHIVE}")
                if (PbrArt.extract(faces, table, dir)) RomArt.announce() else error("the faces didn't read")
            }.onFailure { Log.w(TAG, "faces failed", it) }
        }
    }

    /** The game's memory as [PbrReader] reads it, one range a call. */
    private val memory = object : MemoryReader {
        override fun readCoreMemory(addr: Long, size: Int): ByteArray =
            WiiNative.readMemory(intArrayOf(addr.toInt(), size)) ?: throw TelemetryDecodeException("no game")
    }

    /** The companion's battle buttons: they steer the game's own menu ([PbrBattleInput]). */
    private val battleInput = PbrBattleInput(
        memory,
        hold = { bits -> steerBits = bits; pushButtons() },
        pointerOff = { pointerOn = false; WiiNative.setPointer(pointerX, pointerY, false) },
        frames = { WiiNative.frames() },
    )

    /** The battle read every [SAMPLE_MS] into [snapshot] while the game runs; the game's menu cursor more often
     * ([CURSOR_MS]), for the battle buttons' orange frame. */
    private fun sample() {
        var lastFrames = 0L
        var lastAt = SystemClock.uptimeMillis()
        var state = intent?.getStringExtra(EXTRA_STATE)?.takeIf { com.pokedaisy.app.BuildConfig.DEBUG } ?: resumePath()
        while (running) {
            repeat((SAMPLE_MS / CURSOR_MS).toInt()) {
                SystemClock.sleep(CURSOR_MS)
                if (snapshot.inBattle) battleInput.poll()
            }
            if (state != null && WiiNative.frames() > 120) {
                Log.i(TAG, "loading state $state")
                WiiNative.loadState(state)
                state = null
            }
            // Debug builds: the game's speed in the log every few seconds (VI fields a second; 60 = full speed).
            val now = SystemClock.uptimeMillis()
            if (com.pokedaisy.app.BuildConfig.DEBUG && now - lastAt >= 5000) {
                val frames = WiiNative.frames()
                Log.d(TAG, "fps=%.1f".format((frames - lastFrames) * 1000.0 / (now - lastAt)))
                lastFrames = frames
                lastAt = now
            }
            val t = runCatching { PbrReader.read(memory) }.getOrNull() ?: continue
            if (com.pokedaisy.app.BuildConfig.DEBUG) {
                val line = "battle=${t.inBattle} input=${t.battleInputState} focus=${runCatching { PbrReader.focus(memory) }.getOrNull()} " +
                    "out=${t.battleMons.filter { it.species != 0 }.joinToString { "${it.species}:${it.hp}/${it.maxHp}" }} " +
                    "party=${t.party.map { it.species }} foes=${t.enemyParty.map { it.species }}"
                if (line != lastSampleLog) Log.d(TAG, line)
                lastSampleLog = line
            }
            val view = runCatching { buildSnapshotView(t).copy(game = GameKind.PLATINUM) }
                .onFailure { Log.w(TAG, "snapshot failed", it) }.getOrNull() ?: continue
            runOnUiThread { snapshot = view }
        }
    }

    private fun showSecondScreen() {
        if (presentation != null) return
        val display = (if (Prefs(this).singleScreen) null else Screens.second(this)) ?: return
        presentation = DualScreenPresentation(this, display) { ctx: Context ->
            ComposeView(ctx).apply { setContent { AppTheme { CompanionScreen(snapshot = snapshot, battleInput = battleInput, back = companionBack) } } }
        }.also { runCatching { it.show() } }
    }

    /** The game's sound, pulled from Dolphin's mixer into a track of our own until the game ends. */
    private fun playAudio() {
        val rate = 48000
        val minBytes = AudioTrack.getMinBufferSize(rate, AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.ENCODING_PCM_16BIT)
        val track = AudioTrack.Builder()
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
            .setAudioFormat(AudioFormat.Builder().setSampleRate(rate).setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO).build())
            .setBufferSizeInBytes(minBytes * 2)
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()
        track.play()
        val buf = ShortArray(1024)
        try {
            while (running) {
                val frames = WiiNative.audio(buf)
                if (frames > 0) track.write(buf, 0, frames * 2) else SystemClock.sleep(4)
            }
        } finally {
            track.stop()
            track.release()
        }
    }

    // ---- input ----

    private fun keyBit(code: Int): Int = when (code) {
        KeyEvent.KEYCODE_BUTTON_A -> WiiNative.Button.A
        KeyEvent.KEYCODE_BUTTON_B -> WiiNative.Button.B
        KeyEvent.KEYCODE_BUTTON_X -> WiiNative.Button.TWO
        KeyEvent.KEYCODE_BUTTON_Y -> WiiNative.Button.ONE
        KeyEvent.KEYCODE_BUTTON_START -> WiiNative.Button.PLUS
        KeyEvent.KEYCODE_BUTTON_SELECT -> WiiNative.Button.MINUS
        KeyEvent.KEYCODE_DPAD_UP -> dpad(WiiNative.Button.UP)
        KeyEvent.KEYCODE_DPAD_DOWN -> dpad(WiiNative.Button.DOWN)
        KeyEvent.KEYCODE_DPAD_LEFT -> dpad(WiiNative.Button.LEFT)
        KeyEvent.KEYCODE_DPAD_RIGHT -> dpad(WiiNative.Button.RIGHT)
        else -> 0
    }

    /** A screen direction as the remote's own D-pad: held sideways its up points left. */
    private fun dpad(dir: Int): Int = if (!sideways) dir else when (dir) {
        WiiNative.Button.UP -> WiiNative.Button.RIGHT
        WiiNative.Button.DOWN -> WiiNative.Button.LEFT
        WiiNative.Button.LEFT -> WiiNative.Button.UP
        else -> WiiNative.Button.DOWN
    }

    private fun setFastForward(on: Boolean) {
        if (on == fastForward || !running) return
        fastForward = on
        WiiNative.setSpeed(if (on) FF_PERCENT else 100)
    }

    private fun pushButtons() {
        val bits = keyBits or stickBits or steerBits or (if (tapA) WiiNative.Button.A else 0)
        if (com.pokedaisy.app.BuildConfig.DEBUG) Log.d(TAG, "buttons ${Integer.toBinaryString(bits)}")
        WiiNative.setButtons(bits)
    }

    /** One screen: [PcCompanionWindow] (nothing with a second screen: the companion is there). */
    @androidx.compose.runtime.Composable
    private fun Window() {
        if (presentation != null) return
        val view = windowView ?: return
        val dm = resources.displayMetrics
        PcCompanionWindow(
            open = windowOpen, snapshot = snapshot, back = companionBack, keys = companionKeys, battleInput = battleInput,
            onOpen = ::openWindow, onClose = ::closeWindow, onCloseGame = { closeGame() },
            focusKeys = { key, repeat, start -> com.pokedaisy.app.sendFocusKey(view, key, repeat, start) },
            // A big screen gets the companion's text a step smaller, as a GBA game's window does.
            compactText = minOf(view.width / dm.xdpi, view.height / dm.ydpi) >= com.pokedaisy.app.companion.ui.COMPACT_TEXT_INCHES,
        )
    }

    /** The window over the game: the game's buttons are its while it's up, so none is left held in the game. */
    private fun openWindow() {
        if (presentation != null || windowOpen) return
        windowOpen = true
        keyBits = 0
        stickBits = 0
        stickKeys = 0
        pushButtons()
    }

    private fun closeWindow() {
        if (!windowOpen) return
        windowOpen = false
        windowView?.findFocus()?.clearFocus()
    }

    /** A device button as the window reads it. */
    private fun menuKeyFor(code: Int): MenuKey? = when (code) {
        KeyEvent.KEYCODE_DPAD_UP -> MenuKey.UP
        KeyEvent.KEYCODE_DPAD_DOWN -> MenuKey.DOWN
        KeyEvent.KEYCODE_DPAD_LEFT -> MenuKey.LEFT
        KeyEvent.KEYCODE_DPAD_RIGHT -> MenuKey.RIGHT
        KeyEvent.KEYCODE_BUTTON_A -> MenuKey.A
        KeyEvent.KEYCODE_BUTTON_B -> MenuKey.B
        KeyEvent.KEYCODE_BUTTON_X -> MenuKey.X
        KeyEvent.KEYCODE_BUTTON_Y -> MenuKey.Y
        KeyEvent.KEYCODE_BUTTON_L1 -> MenuKey.L
        KeyEvent.KEYCODE_BUTTON_R1 -> MenuKey.R
        KeyEvent.KEYCODE_BUTTON_START -> MenuKey.START
        KeyEvent.KEYCODE_BUTTON_SELECT -> MenuKey.SELECT
        else -> null
    }

    /** The window's keys, as SidePanel's: B is the companion's back (then closes it), START closes it. */
    private fun menuKey(key: MenuKey, repeat: Boolean) {
        when (key) {
            MenuKey.B -> if (!repeat && !companionBack.back()) closeWindow()
            MenuKey.START -> if (!repeat) closeWindow()
            else -> companionKeys.key(key, repeat)
        }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode == KeyEvent.KEYCODE_BACK) {
            if (presentation != null) {
                // The companion on the other screen: BACK is its back, and twice closes the game.
                if (event.action == KeyEvent.ACTION_UP && !companionBack.back()) {
                    val now = SystemClock.uptimeMillis()
                    if (now - lastBack < 2000) closeGame() else {
                        lastBack = now
                        Toast.makeText(this, tr("Press BACK again to close the game"), Toast.LENGTH_SHORT).show()
                    }
                }
                return true
            }
            // One screen, as a GBA game's: a tap is the companion's (open it, then its back, then close it); held, it
            // closes the game.
            val now = SystemClock.uptimeMillis()
            when (event.action) {
                KeyEvent.ACTION_DOWN -> if (event.repeatCount == 0) {
                    backDownAt = now
                    backHeld = false
                } else if (!backHeld && now - backDownAt >= BACK_HOLD_MS) {
                    backHeld = true
                    closeGame()
                }
                KeyEvent.ACTION_UP -> if (!backHeld) {
                    if (!windowOpen) openWindow() else if (!companionBack.back()) closeWindow()
                }
            }
            return true
        }
        if (windowOpen) {
            val key = menuKeyFor(event.keyCode) ?: return super.dispatchKeyEvent(event)
            if (event.action == KeyEvent.ACTION_DOWN) menuKey(key, event.repeatCount > 0)
            return true
        }
        // R2 held (a key on some pads, an axis on others: dispatchGenericMotionEvent): fast-forward.
        if (event.keyCode == KeyEvent.KEYCODE_BUTTON_R2) {
            if (event.repeatCount == 0) setFastForward(event.action == KeyEvent.ACTION_DOWN)
            return true
        }
        // L1 + R1 together: the remote held sideways or upright (until the companion follows the game's own option).
        if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0 &&
            (event.keyCode == KeyEvent.KEYCODE_BUTTON_L1 || event.keyCode == KeyEvent.KEYCODE_BUTTON_R1)) {
            sideways = !sideways
            Toast.makeText(this, tr(if (sideways) "WII REMOTE: SIDEWAYS" else "WII REMOTE: UPRIGHT"), Toast.LENGTH_SHORT).show()
            return true
        }
        val bit = keyBit(event.keyCode)
        if (bit == 0) return super.dispatchKeyEvent(event)
        if (!running) return true
        keyBits = when (event.action) {
            KeyEvent.ACTION_DOWN -> keyBits or bit
            KeyEvent.ACTION_UP -> keyBits and bit.inv()
            else -> keyBits
        }
        pushButtons()
        return true
    }

    override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean {
        if (!event.isFromSource(InputDevice.SOURCE_JOYSTICK) || event.action != MotionEvent.ACTION_MOVE)
            return super.dispatchGenericMotionEvent(event)
        // An analog R2 (Retroid's sends no key): fast-forward past half way.
        val trigger = maxOf(event.getAxisValue(MotionEvent.AXIS_RTRIGGER), event.getAxisValue(MotionEvent.AXIS_GAS))
        if ((trigger > 0.5f) != fastForward && (trigger > 0.5f || trigger < 0.3f)) setFastForward(trigger > 0.5f)
        // Left stick and hat: the D-pad.
        val x = event.getAxisValue(MotionEvent.AXIS_X).takeIf { abs(it) > 0.5f } ?: event.getAxisValue(MotionEvent.AXIS_HAT_X)
        val y = event.getAxisValue(MotionEvent.AXIS_Y).takeIf { abs(it) > 0.5f } ?: event.getAxisValue(MotionEvent.AXIS_HAT_Y)
        if (windowOpen) {
            // A push is one step of the window's cursor.
            val m = (if (x < -0.5f) 1 else 0) or (if (x > 0.5f) 2 else 0) or (if (y < -0.5f) 4 else 0) or (if (y > 0.5f) 8 else 0)
            val pushed = m and stickKeys.inv()
            stickKeys = m
            for ((b, k) in listOf(1 to MenuKey.LEFT, 2 to MenuKey.RIGHT, 4 to MenuKey.UP, 8 to MenuKey.DOWN)) if (pushed and b != 0) menuKey(k, false)
            return true
        }
        stickBits = (if (x < -0.5f) dpad(WiiNative.Button.LEFT) else 0) or (if (x > 0.5f) dpad(WiiNative.Button.RIGHT) else 0) or
            (if (y < -0.5f) dpad(WiiNative.Button.UP) else 0) or (if (y > 0.5f) dpad(WiiNative.Button.DOWN) else 0)
        // Right stick: the pointer, moved at a speed.
        stickX = event.getAxisValue(MotionEvent.AXIS_Z).takeIf { abs(it) > 0.15f } ?: 0f
        stickY = event.getAxisValue(MotionEvent.AXIS_RZ).takeIf { abs(it) > 0.15f } ?: 0f
        if (stickX != 0f || stickY != 0f) movePointerByStick()
        pushButtons()
        return true
    }

    private fun movePointerByStick() {
        val now = SystemClock.uptimeMillis()
        val dt = if (lastStickAt == 0L) 0.016f else ((now - lastStickAt).coerceAtMost(50)) / 1000f
        lastStickAt = now
        pointerOn = true
        pointerX = (pointerX + stickX * STICK_SPEED * 2 * dt).coerceIn(-1f, 1f)
        pointerY = (pointerY - stickY * STICK_SPEED * 2 * dt).coerceIn(-1f, 1f)
        WiiNative.setPointer(pointerX, pointerY, true)
    }

    /**
     * A finger on the game aims the pointer at it (the picture is 16:9, centred: Dolphin letterboxes it in the
     * surface; the aim the inverse of [POINT_X] / [POINT_Y]); lifting it presses A there.
     */
    private fun touch(width: Int, height: Int, e: MotionEvent) {
        if (!running || width == 0 || height == 0) return
        val gameW = minOf(width.toFloat(), height * 16f / 9f)
        val gameH = gameW * 9f / 16f
        val left = (width - gameW) / 2f
        val top = (height - gameH) / 2f
        val fx = (((e.x - left) / gameW) * 2f - 1f).coerceIn(-1f, 1f)
        val fy = (1f - ((e.y - top) / gameH) * 2f).coerceIn(-1f, 1f)
        pointerX = (fx / POINT_X).coerceIn(-1f, 1f)
        pointerY = ((fy - POINT_Y0) / POINT_Y).coerceIn(-1f, 1f)
        pointerOn = true
        WiiNative.setPointer(pointerX, pointerY, true)
        if (e.actionMasked == MotionEvent.ACTION_DOWN) touchDownAt = e.eventTime
        if (e.actionMasked == MotionEvent.ACTION_UP) {
            val wait = (POINTER_SETTLE_MS - (e.eventTime - touchDownAt)).coerceAtLeast(0)
            surface.postDelayed({
                tapA = true
                pushButtons()
                surface.postDelayed({ tapA = false; pushButtons() }, TAP_A_MS)
            }, wait)
        }
    }

    private fun registerDebugInput() {
        val receiver = object : android.content.BroadcastReceiver() {
            override fun onReceive(context: Context, intent: android.content.Intent) {
                // `--es save <file>` / `--es load <file>`: a state of the running game (testing from a battle).
                intent.getStringExtra("save")?.let { WiiNative.saveState(it); return }
                intent.getStringExtra("load")?.let { WiiNative.loadState(it); return }
                if (intent.hasExtra("x")) WiiNative.setPointer(intent.getFloatExtra("x", 0f), intent.getFloatExtra("y", 0f), true)
                val bits = intent.getIntExtra("bits", 0)
                WiiNative.setButtons(bits)
                surface.postDelayed({ pushButtons() }, intent.getIntExtra("ms", 100).toLong())
            }
        }
        androidx.core.content.ContextCompat.registerReceiver(this, receiver, android.content.IntentFilter(DEBUG_INPUT),
            androidx.core.content.ContextCompat.RECEIVER_EXPORTED)
        debugInput = receiver
    }

    // ---- lifecycle ----

    override fun onStop() {
        super.onStop()
        // Left for another app or HOME: the resume state, in case Android ends the app meanwhile (CLOSE GAME writes its own).
        if (running && !closing && !isFinishing) thread(name = "pokedaisy-wii-resume") {
            runCatching { saveResume() }.onFailure { Log.w(TAG, "resume state failed", it) }
        }
    }

    /** Dolphin's pause waits for its CPU thread to stop at a safe point, which can take longer than Android lets the UI
     * thread wait (2026-11-29: an ANR leaving Battle Revolution for another game). One thread, so pause and resume keep
     * their order. */
    private val pauseThread = java.util.concurrent.Executors.newSingleThreadExecutor { Thread(it, "pokedaisy-wii-pause") }

    private fun pauseGame(paused: Boolean) {
        pauseThread.execute { runCatching { if (running) WiiNative.setPaused(paused) } }
    }

    override fun onPause() {
        super.onPause()
        if (running) pauseGame(true)
        presentation?.dismiss()
        presentation = null
    }

    override fun onResume() {
        super.onResume()
        // The companion's tables: Platinum's, PBR's own screens only (ActiveTables' battleRevolution).
        activeGame = GameKind.PLATINUM
        battleRevolution = true
        OptionColors.inGame = true
        if (running) pauseGame(false)
        showSecondScreen()
    }

    override fun onDestroy() {
        val wasRunning = running
        running = false
        // Dolphin's shutdown off the UI thread (it can take seconds); the next disc's game thread waits for it.
        val game = gameThread
        val audio = audioThread
        val sample = sampleThread
        stopping = thread(name = "pokedaisy-wii-stop") {
            if (wasRunning) WiiNative.stop()
            runCatching { game?.join(8000); audio?.join(1000); sample?.join(1000) }
        }
        pauseThread.shutdown()
        battleRevolution = false
        debugInput?.let { unregisterReceiver(it) }
        super.onDestroy()
    }
}
