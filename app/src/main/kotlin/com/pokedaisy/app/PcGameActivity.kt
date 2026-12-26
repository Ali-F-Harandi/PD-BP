package com.pokedaisy.app

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.opengl.GLSurfaceView
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.util.Log
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.pokedaisy.app.companion.data.CoreKey
import com.pokedaisy.app.companion.data.GameKind
import com.pokedaisy.app.companion.data.SnapshotView
import com.pokedaisy.app.companion.data.activeGame
import com.pokedaisy.app.companion.i18n.tr
import com.pokedaisy.app.companion.ui.CompanionBack
import com.pokedaisy.app.companion.ui.CompanionKeys
import com.pokedaisy.app.companion.ui.MenuKey
import com.pokedaisy.app.companion.ui.CompanionScreen
import com.pokedaisy.app.companion.ui.OwnItemNames
import com.pokedaisy.app.companion.ui.TouchControls
import com.pokedaisy.app.companion.ui.TouchInput
import com.pokedaisy.app.companion.ui.AppBackdrop
import com.pokedaisy.app.companion.ui.OptionColors
import com.pokedaisy.app.companion.ui.OptionTitleWindow
import com.pokedaisy.app.companion.ui.rememberGbaTextMetrics
import com.pokedaisy.app.companion.ui.theme.AppTheme
import org.json.JSONObject
import java.io.File
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.concurrent.thread

/**
 * PC fan games (FeatureFlags.pcGames, a prototype; docs/specs/pc-fan-games.md): one Pokemon Essentials game on the
 * mkxp-z core ([PcCore]), drawn on this activity's GL thread. The game alone on the main screen; with a second screen
 * the companion there ([CompanionScreen]: PARTY, BAG, MAP, GUIDE, BATTLE), built from the game's own data through our
 * preload's mailbox ([PcCompanion]), BACK going back in it first, then twice closing the game. With one screen the
 * companion is a window over the running game ([PcCompanionWindow]): BACK or the edge tab opens it, the game's buttons
 * steer it while it's up, BACK held (or its CLOSE GAME) closes the game;
 * the games save in their own menus (their save folder is backed up before each start, [PcGames.backupSaves]).
 *
 * Resume: each pause and close writes a resume state ([PcGames.resumeState], the Ruby heap, ~100 MB gzipped) with the
 * save folders' fingerprint beside it; a fresh launch with RESUME GAMES on loads it after the first frame, only while
 * that fingerprint still holds (else it's set aside as `.replaced` and the game boots as usual). A quit from the game's
 * own menu drops it.
 */
class PcGameActivity : ComponentActivity() {

    companion object {
        /** The game's Game.ini. */
        const val EXTRA_GAME = "game"
        private const val TAG = "pokedaisy/pc"
        /** BACK held this long closes the game (one screen). */
        private const val BACK_HOLD_MS = 600L
    }

    private var gl: GLSurfaceView? = null
    private var audio: AudioTrack? = null
    @Volatile private var started = false
    @Volatile private var closing = false
    @Volatile private var resumed = false
    private var keyMask = 0
    private var stickMask = 0
    /** The on-screen controls' buttons held, as RetroPad bits ([touchBits]). */
    @Volatile private var touchMask = 0
    /** A real button played the game: AUTO's on-screen controls step aside, as PokeDaisyActivity's do. */
    private var physicalPadUsed by mutableStateOf(false)
    private var lastBack = 0L
    /** When BACK went down (one screen: held, it closes the game), and whether that hold already did. */
    private var backDownAt = 0L
    private var backHeld = false
    private var presentation: DualScreenPresentation? = null
    /** The companion is on a second screen; else it's [windowOpen] over the game. */
    private var secondScreen by mutableStateOf(false)
    /** One screen: the companion's window over the game, which keeps running under it. */
    private var windowOpen by mutableStateOf(false)
    /** The game's buttons for the window while it's open ([PcCompanionWindow]). */
    private val companionKeys = CompanionKeys()
    private var windowView: ComposeView? = null
    /** The stick's directions the window last had, so a push is one step. */
    private var stickKeys = 0
    private var ini: File? = null
    /** The state to load after the first frame (GL thread), or null. */
    @Volatile private var pendingResume: File? = null
    /** EXPAND's aspect for this run (PcGames.wideAspectFor), null = the game's own 4:3. Set once, as the game starts:
     * the preload makes the game's screen this wide as it boots. */
    private var wideAspect: Float? = null

    /** What the overlay says (loading, an error), null once the game shows. */
    private var notice by mutableStateOf<String?>(tr("LOADING..."))
    /** What the companion on the second screen shows ([PcCompanion]); LOADING until the game's data comes in. */
    private var snapshot by mutableStateOf(SnapshotView(connected = true, game = GameKind.ESSENTIALS))
    private var companion: PcCompanion? = null
    private val companionBack = CompanionBack()
    /** The companion's battle buttons: picks sent to the game's own menus ([PcBattleInput]). */
    private val battleInput = PcBattleInput()

    // ---- the HUD over the game (SETTINGS > HUD, as the other games') ----
    private var hudOn by mutableStateOf(true)
    private var hudStyle by mutableStateOf(com.pokedaisy.app.companion.FieldHudStyle())
    private var touchStyle by mutableStateOf(com.pokedaisy.app.companion.TouchControlsStyle())
    /** The player walks the map with nothing in the way ([PcCompanion.onField]): the HUD shows only then. */
    private var onField by mutableStateOf(false)
    /** The map's wild Pokémon, the HUD's WILD ([PcCompanion.hudWild]). */
    private var hudWild by mutableStateOf<List<com.pokedaisy.app.companion.ui.HudWild>?>(null)
    /** Where the game's picture is in the view (px; [PcCore.pcPicture]): the HUD keeps to it. */
    private var picture by mutableStateOf<androidx.compose.ui.geometry.Rect?>(null)
    /** The on-screen controls' buttons (px): the HUD's corners move off them. */
    private var touchRects by mutableStateOf<List<androidx.compose.ui.geometry.Rect>>(emptyList())
    /** A HUD panel (BAG, MAP, WILD, a summary) is open: BACK closes it first, the game's buttons wait. */
    private var hudPanelOpen by mutableStateOf(false)
    private val hudBack = CompanionBack()

    // ---- ZOOM (R3) and the QUICK MENU (L3) ----
    /** ZOOM's level (R3 steps it: off, then the next whole-number scales); shown on the field only ([applyZoom]). */
    private var zoomLevel = 0
    /** A button the QUICK MENU presses for a moment (FF: the game's speed-up). */
    private var pulseMask = 0
    private val quickMenu = com.pokedaisy.app.companion.ui.QuickMenuState().also { q ->
        q.onRun = { action -> runQuick(action) }
    }
    private val quickActions = object : com.pokedaisy.app.companion.ui.QuickActions {
        override fun offered(action: com.pokedaisy.app.companion.QuickAction) = when (action) {
            com.pokedaisy.app.companion.QuickAction.FF, com.pokedaisy.app.companion.QuickAction.SAVE_STATE -> true
            com.pokedaisy.app.companion.QuickAction.LOAD_STATE -> ini?.let { PcGames.quickState(this@PcGameActivity, it).isFile } == true
            com.pokedaisy.app.companion.QuickAction.COMPANION -> !secondScreen
            else -> false
        }

        override fun run(action: com.pokedaisy.app.companion.QuickAction) = runQuick(action)

        override fun toGame() = closeWindow()
    }
    private var quickShown by mutableStateOf<Set<com.pokedaisy.app.companion.QuickAction>>(emptySet())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        goImmersive()
        val ini = intent?.getStringExtra(EXTRA_GAME)?.let { File(it) }
        this.ini = ini
        val root = FrameLayout(this)
        // The app's own touch controls over the game (TOUCH CONTROLS' style and layout), then the notice over both.
        root.addView(ComposeView(this).apply { setContent { AppTheme { Touch() } } })
        // The HUD over both (its parts step off the touch controls' buttons); untouched spots fall through to them.
        root.addView(CompanionColors.track(ComposeView(this)).apply { setContent { AppTheme { Hud() } } })
        // One screen: the companion's window over the game, and the tab that opens it.
        root.addView(CompanionColors.track(ComposeView(this)).also { windowView = it }.apply { setContent { AppTheme { Window() } } })
        root.addView(ComposeView(this).apply { setContent { AppTheme { Notice() } } })
        setContentView(root)
        if (ini == null || !ini.isFile) {
            notice = tr("NO GAME FOUND")
            return
        }
        // The whole screen (the game runs immersive): displayMetrics leaves the navigation bar out, 1920 x 1025 on the
        // Thor, which made the game wider than the screen and left bars round it.
        val screen = android.util.DisplayMetrics().also { @Suppress("DEPRECATION") windowManager.defaultDisplay.getRealMetrics(it) }
        wideAspect = if (screen.widthPixels > screen.heightPixels)
            PcGames.wideAspectFor(Prefs(this).gameAspect == com.pokedaisy.app.companion.GameAspect.WIDE, screen.widthPixels, screen.heightPixels)
        else null
        val wide = wideAspect
        thread(name = "pc-prepare") {
            val core = runCatching { PcGames.installCore(this) }.getOrNull()
            val sys = runCatching { PcGames.installPreloads(this, wide) }.getOrNull()
            val saves = PcGames.saveDir(this).apply { mkdirs() }
            val backedUp = PcGames.backupSaves(this)
            pendingResume = if (backedUp) resumeToLoad(ini) else null
            runOnUiThread {
                when {
                    core == null -> notice = tr("NO CORE: put {0} in {1}", PcGames.CORE_NAME, "Android/data/$packageName/files/pc/cores/")
                    sys == null -> notice = tr("COULDN'T SET UP THE GAME'S FILES")
                    !backedUp -> notice = tr("COULDN'T BACK UP THE SAVES: the game stays closed")
                    else -> startGame(root, core, ini, sys, saves)
                }
            }
        }
    }

    private fun startGame(root: FrameLayout, core: File, ini: File, sys: File, saves: File) {
        companion = PcCompanion(ini.parentFile ?: filesDir, filesDir)
        val view = GLSurfaceView(this)
        view.setEGLContextClientVersion(3)
        view.preserveEGLContextOnPause = true
        view.setRenderer(object : GLSurfaceView.Renderer {
            private var w = 1
            private var h = 1
            private val buf = ShortArray(48000)

            override fun onSurfaceCreated(unused: GL10?, config: EGLConfig?) {
                if (started) {
                    // The GL context went (preserveEGLContextOnPause can't always keep it): the core's textures
                    // with it. A prototype: close rather than draw garbage.
                    Log.w(TAG, "GL context lost: closing the game")
                    runOnUiThread { finish() }
                    return
                }
                val ok = PcCore.pcStart(core.path, ini.path, sys.path, saves.path)
                started = ok
                runOnUiThread {
                    if (ok) {
                        startAudio(PcCore.pcSampleRate())
                        if (pendingResume == null) notice = null else notice = tr("RESUMING...")
                        startMailbox()
                    } else notice = tr("THE GAME DIDN'T START")
                }
            }

            override fun onSurfaceChanged(unused: GL10?, width: Int, height: Int) {
                w = width
                h = height
            }

            override fun onDrawFrame(unused: GL10?) {
                if (!started || closing) return
                if (PcCore.pcFrame(w, h) < 0) {
                    // The game's own quit: its resume state would be older than what the player chose.
                    ini?.let { PcGames.resumeState(this@PcGameActivity, it).delete() }
                    closeGame(saveState = false)
                    return
                }
                pendingResume?.let { state ->
                    pendingResume = null
                    val ok = PcCore.pcLoadState(state.path)
                    if (!ok) Log.w(TAG, "resume state didn't load: the game goes on from its boot")
                    runOnUiThread { notice = null }
                }
                val n = PcCore.pcAudio(buf)
                if (n > 0) audio?.write(buf, 0, n, AudioTrack.WRITE_NON_BLOCKING)
            }
        })
        root.addView(view, 0, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        gl = view
        if (!resumed) view.onPause()
    }

    private fun startAudio(rate: Int) {
        val min = AudioTrack.getMinBufferSize(rate, AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.ENCODING_PCM_16BIT)
        audio = AudioTrack.Builder()
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
            .setAudioFormat(AudioFormat.Builder().setSampleRate(rate).setChannelMask(AudioFormat.CHANNEL_OUT_STEREO).setEncoding(AudioFormat.ENCODING_PCM_16BIT).build())
            .setBufferSizeInBytes(maxOf(min, rate / 10 * 4)) // ~100 ms
            .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
            .build()
            .also { if (resumed) it.play() }
    }

    /** The companion's data, 4 times a second while the game is in front (the preload's rate: the HUD comes and goes
     * with the field). The companion redraws only when something besides the frame count changed. */
    private fun startMailbox() {
        thread(name = "pc-mailbox", isDaemon = true) {
            while (!closing && !isDestroyed) {
                if (resumed && started) {
                    val c = companion
                    PcCore.pcMailbox()?.let { bytes ->
                        c?.snapshot(String(bytes, Charsets.UTF_8))?.let { view ->
                            val field = c.onField
                            val wild = c.hudWild
                            runOnUiThread {
                                if (isDestroyed) return@runOnUiThread
                                if (view.copy(frameCounter = 0) != snapshot.copy(frameCounter = 0)) snapshot = view
                                if (onField != field) { onField = field; applyZoom() }
                                if (wild != hudWild) hudWild = wild
                            }
                        }
                    }
                    runOnUiThread { if (!isDestroyed) refreshPrefs() }
                    val p = PcCore.pcPicture()
                    if (p.size == 4 && p[2] > 0 && p[3] > 0) {
                        val r = androidx.compose.ui.geometry.Rect(p[0].toFloat(), p[1].toFloat(), (p[0] + p[2]).toFloat(), (p[1] + p[3]).toFloat())
                        runOnUiThread { if (r != picture) picture = r }
                    }
                }
                SystemClock.sleep(250)
            }
        }
    }

    /** The resume state for [ini] if it should load now (RESUME GAMES on, its saves unchanged), else null. */
    private fun resumeToLoad(ini: File): File? {
        val state = PcGames.resumeState(this, ini)
        val sidecar = PcGames.sidecarFor(state)
        if (!state.isFile || !Prefs(this).autoResume) return null
        val json = runCatching { JSONObject(sidecar.readText()) }.getOrNull()
        val made = json?.optString("saves")
        val now = PcGames.savesFingerprint(this)
        // A state holds the screen it was made on (EXPAND's width is the game's own, as it booted): another one
        // doesn't load, and the game boots from its save. The state stays for when EXPAND is back as it was.
        if (kotlin.math.abs((json?.optDouble("wide", 0.0) ?: 0.0) - (wideAspect ?: 0f)) > 0.001) {
            Log.i(TAG, "resume state skipped: made with another EXPAND width")
            return null
        }
        if (made == now) return state
        // The saves changed since (played elsewhere, a save copied in): the state would bring older progress back.
        Log.w(TAG, "resume state set aside: the saves changed since it was made ($made -> $now)")
        state.renameTo(File(state.path + ".replaced"))
        sidecar.delete()
        return null
    }

    /** Queues a resume state write on the GL thread (before it pauses or the game unloads). */
    private fun queueStateSave(view: GLSurfaceView) {
        val game = ini ?: return
        if (!started || pendingResume != null) return // not running yet, or the resume hasn't even loaded
        val state = PcGames.resumeState(this, game)
        val text = JSONObject().put("saves", PcGames.savesFingerprint(this)).put("game", game.path)
            .put("wide", (wideAspect ?: 0f).toDouble()).toString()
        view.queueEvent { if (started) PcCore.pcSaveState(state.path, PcGames.sidecarFor(state).path, text) }
    }

    private fun closeGame(saveState: Boolean = true, thenRestart: Boolean = false) {
        if (closing) return
        closing = true
        PcCore.pcInput(0)
        // The game again from its save once this one's core has stopped (one core at a time): RESTART GAME.
        val again = { if (thenRestart) startActivity(Intent(intent).addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION)) }
        val view = gl
        if (view == null || !started) {
            again()
            finish()
            return
        }
        if (saveState) queueStateSave(view)
        view.queueEvent {
            PcCore.pcStop()
            started = false
            runOnUiThread {
                again()
                finish()
            }
        }
    }

    /** RESTART GAME: the game booted again from its save, the resume state dropped (it would bring the old run back). */
    private fun restartGame() {
        ini?.let { game ->
            val state = PcGames.resumeState(this, game)
            state.delete()
            PcGames.sidecarFor(state).delete()
        }
        closeGame(saveState = false, thenRestart = true)
    }

    /**
     * The companion's SETTINGS in a PC game: the app's own settings (Prefs, as the GBA games' companion keeps them),
     * only the rows that do something here ([PC_SETTINGS]); HUD and TOUCH CONTROLS show at once ([refreshPrefs]), ASPECT
     * (EXPAND) from the game's next start. No game buttons or hotkeys to rebind: the pad goes to the game as a PC
     * keyboard ([pcGameMask]).
     */
    private val pcSettings: com.pokedaisy.app.companion.CompanionSettings by lazy {
        val stored = com.pokedaisy.app.companion.PrefsCompanionSettings(Prefs(this))
        object : com.pokedaisy.app.companion.CompanionSettings, com.pokedaisy.app.companion.StoredCompanionSettings by stored {
            override val shownRows get() = PC_SETTINGS
            override val gameName get() = ini?.let { PcGames.displayTitle(PcGames.titleOf(it) ?: it.parentFile?.name.orEmpty()) }.orEmpty()
            override val romFileName get() = ini?.parentFile?.name.orEmpty()
            override val wideSupported get() = true
            override fun gbaControlBindings(): Map<GbaControls.Btn, List<String>> = emptyMap()
            override fun setGbaControlBinding(btn: GbaControls.Btn, keyName: String) {}
            override fun hotkeyBindings(): Map<Hotkeys.Action, List<String>> = emptyMap()
            override fun setHotkeyBinding(
                action: Hotkeys.Action, keyNames: List<String>?,
                takeFrom: List<Hotkeys.Action>,
            ) {}
            override fun restartGame() = runOnUiThread { this@PcGameActivity.restartGame() }
            override fun closeGame() = runOnUiThread { this@PcGameActivity.closeGame() }
        }
    }

    /** HUD and TOUCH CONTROLS as Prefs has them now: SETTINGS changes them while the game runs. */
    private fun refreshPrefs() {
        val p = Prefs(this)
        if (hudOn != p.fieldHud) hudOn = p.fieldHud
        p.fieldHudStyle.let { if (it != hudStyle) hudStyle = it }
        p.touchControlsStyle.let { if (it != touchStyle) touchStyle = it }
        quickMenu.ring = p.quickMenuStyle == com.pokedaisy.app.companion.QuickMenuStyle.RING
        quickMenu.labels = p.quickMenuLabels
        p.quickMenuActions.let { if (it != quickShown) quickShown = it }
        applyZoom()
    }

    /** ZOOM on the field only: menus, messages and battles get the whole picture back (as EXPAND's camera does). */
    private fun applyZoom() {
        if (started) PcCore.pcSetZoom(if (onField && !windowOpen && !hudPanelOpen && !quickMenu.open) zoomLevel else 0)
    }

    private fun stepZoom() {
        zoomLevel = (zoomLevel + 1) % 3
        applyZoom()
    }

    /** The QUICK MENU's tiles in a PC game. */
    private fun runQuick(action: com.pokedaisy.app.companion.QuickAction) {
        val game = ini ?: return
        val view = gl ?: return
        when (action) {
            com.pokedaisy.app.companion.QuickAction.COMPANION -> openWindow()
            // The game's own speed-up, as SELECT: pressed for a few frames.
            com.pokedaisy.app.companion.QuickAction.FF -> {
                pulseMask = 1 shl PcCore.SELECT
                sendInput()
                window.decorView.postDelayed({ pulseMask = 0; sendInput() }, 150)
            }
            com.pokedaisy.app.companion.QuickAction.SAVE_STATE -> {
                if (!started) return
                val state = PcGames.quickState(this, game)
                val text = JSONObject().put("saves", PcGames.savesFingerprint(this)).put("game", game.path)
                    .put("wide", (wideAspect ?: 0f).toDouble()).toString()
                view.queueEvent {
                    val ok = started && PcCore.pcSaveState(state.path, PcGames.sidecarFor(state).path, text)
                    runOnUiThread { quickNotice(if (ok) tr("STATE SAVED") else tr("THE STATE WASN'T SAVED")) }
                }
            }
            com.pokedaisy.app.companion.QuickAction.LOAD_STATE -> {
                if (!started) return
                val state = PcGames.quickState(this, game)
                val made = runCatching { JSONObject(PcGames.sidecarFor(state).readText()).optDouble("wide", 0.0) }.getOrDefault(0.0)
                // A state holds the screen it was made on: one made with EXPAND set another way doesn't fit this run.
                if (kotlin.math.abs(made - (wideAspect ?: 0f)) > 0.001) {
                    quickNotice(tr("This state was saved with EXPAND set another way"))
                    return
                }
                view.queueEvent {
                    val ok = started && PcCore.pcLoadState(state.path)
                    runOnUiThread { quickNotice(if (ok) tr("STATE LOADED") else tr("THE STATE WASN'T LOADED")) }
                }
            }
            else -> {}
        }
    }

    private fun quickNotice(text: String) = AppToast.show(this, text)

    override fun onResume() {
        super.onResume()
        resumed = true
        // The companion's look and lookups: a PC game's (its types, its bag's names: PcCompanion).
        activeGame = GameKind.ESSENTIALS
        OptionColors.inGame = true
        OwnItemNames.lookup = itemNames
        refreshPrefs()
        goImmersive()
        gl?.onResume()
        audio?.play()
        showSecondScreen()
    }

    override fun onPause() {
        super.onPause()
        resumed = false
        keyMask = 0
        stickMask = 0
        PcCore.pcInput(0)
        audio?.pause()
        // HOME, another app, the screen going off: the game waits here, and a resume state goes down in case Android
        // ends the app meanwhile (taken now, written on a thread of its own).
        gl?.let { if (!closing) queueStateSave(it) }
        gl?.onPause()
        presentation?.dismiss()
        presentation = null
        secondScreen = false
    }

    override fun onDestroy() {
        super.onDestroy()
        closing = true
        audio?.release()
        audio = null
        if (OwnItemNames.lookup === itemNames) OwnItemNames.lookup = null
    }

    /** The bag's names by the ids [PcCompanion] gave its rows. */
    private val itemNames: (Int) -> String? = { id -> companion?.itemNames?.get(id) }

    private fun goImmersive() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowCompat.getInsetsController(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
    }

    private fun showSecondScreen() {
        if (presentation != null) return
        val display = (if (Prefs(this).singleScreen) null else Screens.second(this)) ?: return
        presentation = DualScreenPresentation(this, display) { ctx: Context ->
            ComposeView(ctx).apply { setContent { AppTheme { CompanionScreen(snapshot = snapshot, settings = pcSettings, back = companionBack, battleInput = battleInput, quickActions = quickActions) } } }
        }.also { runCatching { it.show() } }
        secondScreen = true
        closeWindow()
    }

    /** One screen: the companion over the game. The game's buttons are the window's while it's up, so none is left
     * held in the game. */
    private fun openWindow() {
        if (secondScreen || notice != null || windowOpen) return
        windowOpen = true
        keyMask = 0
        stickMask = 0
        touchMask = 0
        stickKeys = 0
        sendInput()
    }

    private fun closeWindow() {
        if (!windowOpen) return
        windowOpen = false
        windowView?.findFocus()?.clearFocus()
    }

    // ---- input -------------------------------------------------------------------------------------------------

    private fun bitFor(code: Int): Int = when (code) {
        KeyEvent.KEYCODE_DPAD_UP -> PcCore.UP
        KeyEvent.KEYCODE_DPAD_DOWN -> PcCore.DOWN
        KeyEvent.KEYCODE_DPAD_LEFT -> PcCore.LEFT
        KeyEvent.KEYCODE_DPAD_RIGHT -> PcCore.RIGHT
        KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_SPACE, KeyEvent.KEYCODE_Z -> PcCore.A
        KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_ESCAPE, KeyEvent.KEYCODE_X -> PcCore.B
        KeyEvent.KEYCODE_BUTTON_X -> PcCore.X
        KeyEvent.KEYCODE_BUTTON_Y -> PcCore.Y
        KeyEvent.KEYCODE_BUTTON_L1 -> PcCore.L
        KeyEvent.KEYCODE_BUTTON_R1 -> PcCore.R
        KeyEvent.KEYCODE_BUTTON_L2 -> PcCore.L2
        KeyEvent.KEYCODE_BUTTON_R2 -> PcCore.R2
        KeyEvent.KEYCODE_BUTTON_THUMBL -> PcCore.L3
        KeyEvent.KEYCODE_BUTTON_THUMBR -> PcCore.R3
        KeyEvent.KEYCODE_BUTTON_START -> PcCore.START
        KeyEvent.KEYCODE_BUTTON_SELECT -> PcCore.SELECT
        else -> -1
    }

    /** HUD > FADE WHILE WALKING: a finger brings the HUD back, but not one on a touch control. */
    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (ev.actionMasked == MotionEvent.ACTION_DOWN || ev.actionMasked == MotionEvent.ACTION_POINTER_DOWN) {
            val at = androidx.compose.ui.geometry.Offset(ev.getX(ev.actionIndex), ev.getY(ev.actionIndex))
            if (touchRects.none { it.contains(at) }) com.pokedaisy.app.companion.ui.HudFade.tapped()
        }
        return super.dispatchTouchEvent(ev)
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (hudPanelOpen && !windowOpen && (event.keyCode == KeyEvent.KEYCODE_BACK || bitFor(event.keyCode) == PcCore.B)) {
            // A HUD panel over the game: BACK (or B) closes it, nothing else.
            if (event.action == KeyEvent.ACTION_UP) hudBack.back()
            return true
        }
        if (event.keyCode == KeyEvent.KEYCODE_BACK) {
            if (secondScreen || !started) {
                // The companion on the other screen: BACK is its back, and twice closes the game.
                if (event.action == KeyEvent.ACTION_UP && !companionBack.back()) {
                    val now = SystemClock.uptimeMillis()
                    if (now - lastBack < 2000 || !started) closeGame() else {
                        lastBack = now
                        AppToast.show(this, tr("Press BACK again to close the game"))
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
            if (event.action == KeyEvent.ACTION_DOWN) menuKeyFor(event.keyCode)?.let { menuKey(it, event.repeatCount > 0) }
            return bitFor(event.keyCode) >= 0 || super.dispatchKeyEvent(event)
        }
        // L3 opens and closes the QUICK MENU, R3 steps ZOOM: the app's, not the game's (none of these games used them).
        if (event.keyCode == KeyEvent.KEYCODE_BUTTON_THUMBL || event.keyCode == KeyEvent.KEYCODE_BUTTON_THUMBR) {
            if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0 && !hudPanelOpen) {
                if (event.keyCode == KeyEvent.KEYCODE_BUTTON_THUMBR) stepZoom()
                else {
                    if (!quickMenu.open) { keyMask = 0; stickMask = 0; sendInput() }
                    quickMenu.trigger(true)
                    applyZoom()
                }
            }
            return true
        }
        if (quickMenu.open) {
            if (event.action == KeyEvent.ACTION_DOWN) menuKeyFor(event.keyCode)?.let { quickMenu.key(it) }
            if (!quickMenu.open) applyZoom()
            return bitFor(event.keyCode) >= 0 || super.dispatchKeyEvent(event)
        }
        val bit = bitFor(event.keyCode)
        if (bit < 0) return super.dispatchKeyEvent(event)
        // A HUD panel is up: the D-pad and A move in it (Compose focus), the game waits.
        if (hudPanelOpen) return super.dispatchKeyEvent(event)
        when (event.action) {
            KeyEvent.ACTION_DOWN -> keyMask = keyMask or (1 shl bit)
            KeyEvent.ACTION_UP -> keyMask = keyMask and (1 shl bit).inv()
        }
        if (event.action == KeyEvent.ACTION_DOWN && !physicalPadUsed && event.source and InputDevice.SOURCE_TOUCHSCREEN == 0) physicalPadUsed = true
        sendInput()
        return true
    }

    override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean {
        if (event.source and InputDevice.SOURCE_JOYSTICK != InputDevice.SOURCE_JOYSTICK || event.action != MotionEvent.ACTION_MOVE) {
            return super.dispatchGenericMotionEvent(event)
        }
        if (quickMenu.open) {
            // The ring follows the left stick (pushed out past the dead zone).
            val sx = event.getAxisValue(MotionEvent.AXIS_X)
            val sy = event.getAxisValue(MotionEvent.AXIS_Y)
            if (sx * sx + sy * sy > 0.36f) quickMenu.aim(sx, sy)
            return true
        }
        val x = event.getAxisValue(MotionEvent.AXIS_X).takeIf { kotlin.math.abs(it) > 0.5f } ?: event.getAxisValue(MotionEvent.AXIS_HAT_X)
        val y = event.getAxisValue(MotionEvent.AXIS_Y).takeIf { kotlin.math.abs(it) > 0.5f } ?: event.getAxisValue(MotionEvent.AXIS_HAT_Y)
        var m = 0
        if (x < -0.5f) m = m or (1 shl PcCore.LEFT)
        if (x > 0.5f) m = m or (1 shl PcCore.RIGHT)
        if (y < -0.5f) m = m or (1 shl PcCore.UP)
        if (y > 0.5f) m = m or (1 shl PcCore.DOWN)
        if (windowOpen) {
            // A push is one step of the window's cursor.
            val pushed = m and stickKeys.inv()
            stickKeys = m
            for ((b, k) in listOf(PcCore.UP to MenuKey.UP, PcCore.DOWN to MenuKey.DOWN, PcCore.LEFT to MenuKey.LEFT, PcCore.RIGHT to MenuKey.RIGHT)) {
                if (pushed and (1 shl b) != 0) menuKey(k, false)
            }
            return true
        }
        stickMask = m
        sendInput()
        return true
    }

    /** A game button as the window reads it. */
    private fun menuKeyFor(code: Int): MenuKey? = when (bitFor(code)) {
        PcCore.UP -> MenuKey.UP
        PcCore.DOWN -> MenuKey.DOWN
        PcCore.LEFT -> MenuKey.LEFT
        PcCore.RIGHT -> MenuKey.RIGHT
        PcCore.A -> MenuKey.A
        PcCore.B -> MenuKey.B
        PcCore.L -> MenuKey.L
        PcCore.R -> MenuKey.R
        PcCore.START -> MenuKey.START
        PcCore.SELECT -> MenuKey.SELECT
        PcCore.X -> MenuKey.X
        PcCore.Y -> MenuKey.Y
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

    private fun sendInput() = PcCore.pcInput(pcGameMask(keyMask or stickMask or touchMask or pulseMask))

    /** The on-screen controls' GBA / DS buttons ([com.pokedaisy.app.companion.data.CoreKey]) as the core's RetroPad bits. */
    private fun touchBits(gba: Int): Int {
        var m = 0
        for ((core, pad) in CORE_TO_PAD) if (gba and core != 0) m = m or (1 shl pad)
        return m
    }

    private val CORE_TO_PAD = listOf(
        CoreKey.A to PcCore.A, CoreKey.B to PcCore.B, CoreKey.X to PcCore.X, CoreKey.Y to PcCore.Y,
        CoreKey.SELECT to PcCore.SELECT, CoreKey.START to PcCore.START, CoreKey.UP to PcCore.UP, CoreKey.DOWN to PcCore.DOWN,
        CoreKey.LEFT to PcCore.LEFT, CoreKey.RIGHT to PcCore.RIGHT, CoreKey.L to PcCore.L, CoreKey.R to PcCore.R,
    )

    // ---- what's drawn over the game and on the second screen -----------------------------------------------------

    /**
     * TOUCH CONTROLS as the other games have them (style, layout, skin left out), sideways, with X and Y (Essentials
     * games use more than A and B). AUTO shows them until a controller is there or used. FF, the QUICK MENU and the
     * state buttons do nothing here yet, so they're left off.
     */
    @Composable
    private fun Touch() {
        val style = touchStyle
        val shown = when (style.show) {
            com.pokedaisy.app.companion.TouchShow.ALWAYS -> true
            com.pokedaisy.app.companion.TouchShow.NEVER -> false
            com.pokedaisy.app.companion.TouchShow.AUTO -> !physicalPadUsed && !Controllers.anyConnected()
        }
        androidx.compose.runtime.SideEffect { shownTouch = shown && notice == null }
        if (!shown || notice != null) return
        TouchControls(
            style = style,
            portrait = false,
            input = androidx.compose.runtime.remember {
                TouchInput(onKeys = { gba, turbo ->
                    val bits = touchBits(gba or turbo)
                    if (hudPanelOpen) {
                        // A HUD panel is up: B closes it, as BACK does; the game waits.
                        if (bits and (1 shl PcCore.B) != 0 && touchMask and (1 shl PcCore.B) == 0) runOnUiThread { hudBack.back() }
                        touchMask = bits
                        return@TouchInput
                    }
                    touchMask = bits
                    sendInput()
                })
            },
            modifier = Modifier.fillMaxSize(),
            onPlaced = { placed ->
                touchRects = placed.items.map { androidx.compose.ui.geometry.Rect(it.left, it.top, it.right, it.bottom) }
            },
            gameAspect = wideAspect ?: (4f / 3f),
            ds = true,
            unavailable = PC_UNAVAILABLE,
        )
    }

    /** SETTINGS' rows in a PC game ([pcSettings]): those that do something here. */
    private val PC_SETTINGS = setOf(
            com.pokedaisy.app.companion.SharedSetting.THEME, com.pokedaisy.app.companion.SharedSetting.DARK_MODE,
            com.pokedaisy.app.companion.SharedSetting.TAB_BAR, com.pokedaisy.app.companion.SharedSetting.HUD,
            com.pokedaisy.app.companion.SharedSetting.TOUCH_CONTROLS, com.pokedaisy.app.companion.SharedSetting.ASPECT,
            com.pokedaisy.app.companion.SharedSetting.BATTLE_HINTS, com.pokedaisy.app.companion.SharedSetting.BATTLE_STYLE,
            com.pokedaisy.app.companion.SharedSetting.RESUME_GAMES, com.pokedaisy.app.companion.SharedSetting.CLICK_SOUND,
            com.pokedaisy.app.companion.SharedSetting.LANGUAGE, com.pokedaisy.app.companion.SharedSetting.HELP,
        )

    private val PC_UNAVAILABLE = com.pokedaisy.app.companion.TouchButton.entries.filter { it.extra }.toSet()

    /**
     * The HUD over the game, as the GBA and DS games have it (SETTINGS > HUD: its LAYOUT, LOOK, SIZE and parts): the
     * party (a tap opens its summary), the Town Map round the player (a tap opens the MAP), the balls and the bag, WILD
     * from the map's own encounters. Only while the player walks the map ([onField]); not in a battle, a menu, a
     * message or the companion's window. One screen: its COMPANION button opens the window.
     */
    @Composable
    private fun Hud() {
        if (notice != null) return
        val shown = com.pokedaisy.app.companion.ui.fieldHudShown(hudOn, false, onField, snapshot) && !windowOpen
        androidx.compose.runtime.SideEffect { hudShown = shown }
        androidx.compose.runtime.CompositionLocalProvider(
            com.pokedaisy.app.companion.ui.LocalCompanionBack provides hudBack,
        ) {
            com.pokedaisy.app.companion.ui.FieldHud(
                snapshot, shown, hudStyle,
                frame = picture,
                avoid = if (shownTouch) touchRects else emptyList(),
                wild = hudWild,
                onOpenCompanion = if (!secondScreen) ({ openWindow() }) else null,
                onPanel = { open ->
                    hudPanelOpen = open
                    // Nothing stays held in the game under a panel.
                    if (open) {
                        keyMask = 0
                        stickMask = 0
                        sendInput()
                    }
                    applyZoom()
                },
            )
            com.pokedaisy.app.companion.ui.QuickMenu(quickMenu, snapshot, quickActions, quickShown, hudStyle.look)
        }
    }

    /** The HUD is up (with its COMPANION button on one screen): the window's edge tab steps aside meanwhile. */
    private var hudShown by mutableStateOf(false)

    /** The on-screen controls are up ([Touch] says), so the HUD steps off them. */
    private var shownTouch by mutableStateOf(false)

    /** One screen: [PcCompanionWindow] once the game shows (nothing on a second-screen device: the companion is there). */
    @Composable
    private fun Window() {
        if (secondScreen || notice != null) return
        val view = windowView ?: return
        val dm = resources.displayMetrics
        PcCompanionWindow(
            settings = pcSettings,
            open = windowOpen, snapshot = snapshot, back = companionBack, keys = companionKeys, battleInput = battleInput, quickActions = quickActions,
            onOpen = ::openWindow, onClose = ::closeWindow, onCloseGame = { closeGame() },
            focusKeys = { key, repeat, start -> sendFocusKey(view, key, repeat, start) },
            // A big screen gets the companion's text a step smaller, as a GBA game's window does.
            compactText = minOf(view.width / dm.xdpi, view.height / dm.ydpi) >= com.pokedaisy.app.companion.ui.COMPACT_TEXT_INCHES,
            tabShown = !hudShown,
        )
    }

    @Composable
    private fun Notice() {
        val text = notice ?: return
        Box(Modifier.fillMaxSize()) {
            AppBackdrop()
            OptionTitleWindow(text, rememberGbaTextMetrics(), Modifier.align(Alignment.Center).padding(32.dp), titleMaxLines = 3)
        }
    }
}
