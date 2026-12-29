@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, androidx.compose.ui.ExperimentalComposeUiApi::class,
    kotlin.experimental.ExperimentalNativeApi::class)

package com.pokedaisy.app.ios

import com.pokedaisy.app.companion.data.isGen5
import com.pokedaisy.app.companion.data.FfMenuWatch
import com.pokedaisy.app.companion.data.GameField

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.viewinterop.UIKitViewController
import androidx.compose.ui.viewinterop.UIKitInteropProperties
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.window.ComposeUIViewController
import com.pokedaisy.app.companion.GamePlayerLook
import com.pokedaisy.app.companion.GameRide
import com.pokedaisy.app.companion.PlayerLookSession
import com.pokedaisy.app.companion.data.AppearanceAssets
import com.pokedaisy.app.companion.FeatureTips
import com.pokedaisy.app.companion.TipId
import com.pokedaisy.app.companion.TelemetryStore
import com.pokedaisy.app.companion.StateSlotController
import com.pokedaisy.app.companion.data.StateFiles
import com.pokedaisy.app.companion.data.StateResume
import com.pokedaisy.app.companion.data.SnapshotCache
import com.pokedaisy.app.companion.data.hasData
import com.pokedaisy.app.core.PkApiCore
import com.pokedaisy.app.companion.i18n.tr
import com.pokedaisy.app.companion.ui.OptionConfirm
import com.pokedaisy.app.companion.ui.RunningGameStatusBar
import com.pokedaisy.app.companion.ui.rememberGbaTextMetrics
import com.pokedaisy.app.companion.data.Gen1Art
import com.pokedaisy.app.companion.data.Gen2Art
import com.pokedaisy.app.companion.data.NdsArt
import com.pokedaisy.app.companion.data.RomArt
import com.pokedaisy.app.companion.data.RomIdentityReader
import com.pokedaisy.app.companion.data.readBytes
import com.pokedaisy.app.companion.i18n.L10n
import com.pokedaisy.app.companion.ui.CompanionScreen
import com.pokedaisy.app.companion.ui.theme.AppTheme
import com.pokedaisy.app.game.GameViewController
import com.pokedaisy.app.game.RomPicker
import okio.FileSystem
import okio.Path
import okio.Path.Companion.toPath
import okio.buffer
import okio.use
import platform.Foundation.NSFileManager
import platform.Foundation.NSThread
import platform.UIKit.UIViewController
import platform.darwin.DISPATCH_TIME_NOW
import platform.darwin.dispatch_after
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue
import platform.darwin.dispatch_time
import kotlin.concurrent.Volatile

/** A save larger than this isn't one (a GBA flash chip is 128 KB; a Pokémon DS cart's flash is 512 KB). */
private const val MAX_SAVE_BYTES = com.pokedaisy.app.GameSaves.MAX_BYTES

internal enum class IosRomPlatform { GBA, GB, NDS }

/** Identifies a ROM's platform from its cart header (falling back to filename extension if unreadable). */
internal fun detectIosRomPlatform(path: Path): IosRomPlatform {
    val reader = RomIdentityReader.forPath(path)
    return when {
        reader.isNds() -> IosRomPlatform.NDS
        reader.isGameBoy() -> IosRomPlatform.GB
        else -> when (path.name.substringAfterLast('.', "").lowercase()) {
            "nds" -> IosRomPlatform.NDS
            "gb", "gbc" -> IosRomPlatform.GB
            else -> IosRomPlatform.GBA
        }
    }
}

/**
 * What the iPad app's Swift side calls (as `PokeDaisyHost.shared` in Swift; not `PokeDaisy`, which is the app's own
 * Swift module): [start] once at launch, [gameScreenViewController] for the game and companion, [games] /
 * [addGames] for the games added from Files, [closeGame] to close one. While a game runs,
 * [telemetry] reads it every half second, off the main thread (the core's reads may come from any thread), and the
 * companion follows it.
 */
object PokeDaisyHost {
    /** The companion's view of the running game; "starting…" until a game feeds it. */
    val telemetry = TelemetryStore()

    /** Swift's: CLOSE GAME / RESTART GAME in the companion's SETTINGS (the game's place is SwiftUI's to change). */
    var onCloseRequested: () -> Unit = {}
    var onRestartRequested: () -> Unit = {}

    // The running game's SETTINGS; null = NO GAME RUNNING.
    private var settings by mutableStateOf<IosCompanionSettings?>(null)
    private var battle by mutableStateOf<com.pokedaisy.app.companion.GameBattleInput?>(null)
    private var companionBattleInput by mutableStateOf<com.pokedaisy.app.companion.BattleInput?>(null)
    private var slots by mutableStateOf<StateSlotController?>(null)
    private var stateError by mutableStateOf<String?>(null)
    private var healShow by mutableStateOf<com.pokedaisy.app.companion.ui.HealShow?>(null)
    private var itemToastReset by mutableIntStateOf(0)
    private var activeRomPath by mutableStateOf<String?>(null)
    @Volatile private var activeGamePrefs: com.pokedaisy.app.Prefs = iosPreferences
    private var restartFresh = false
    private var started = false
    @Volatile private var game: GameViewController? = null
    private val touch = IosTouchControls({ game }, { settings })
    @Volatile private var screen: IosGameScreen? = null
    @Volatile private var playback: com.pokedaisy.app.companion.GameRuntime? = null
    /** Play time for the Library's support window, ticked with each sample (main thread). */
    private val playClock = com.pokedaisy.app.companion.PlayClock(iosPreferences)
    private var items by mutableStateOf<com.pokedaisy.app.companion.ItemUse?>(null)
    @Volatile private var evolution: com.pokedaisy.app.companion.FieldTradeEvolution? = null
    @Volatile private var quickHatch: com.pokedaisy.app.companion.FieldQuickHatch? = null
    @Volatile private var levelUp: com.pokedaisy.app.companion.FieldLevelUpAll? = null
    @Volatile private var wildPin: com.pokedaisy.app.companion.GameWildPin? = null
    @Volatile private var flash: com.pokedaisy.app.companion.FieldFlashAction? = null
    @Volatile private var dsFieldActions: IosDsFieldActions? = null
    private var fly by mutableStateOf<com.pokedaisy.app.companion.FlyAction?>(null)
    internal val hingeState = kotlinx.coroutines.flow.MutableStateFlow<IosHingeState?>(null)

    /** Called by `HingeContainerViewController` (iOS 27.1+) when the iPhone Duo hinge or division region updates. */
    fun updateHinge(
        present: Boolean,
        closed: Boolean,
        halfOpened: Boolean,
        hasDivision: Boolean,
        horizontal: Boolean,
        left: Int,
        top: Int,
        right: Int,
        bottom: Int,
    ) {
        if (present && !iosPreferences.foldSeen) iosPreferences.foldSeen = true
        val next = IosHingeState(present, closed, halfOpened, hasDivision, horizontal, left, top, right, bottom)
        if (hingeState.value != next) hingeState.value = next
    }

    /** Clears live hinge state when leaving a hinge-observing view controller (keeps persisted `foldSeen`). */
    fun clearHinge() {
        if (hingeState.value != null) hingeState.value = null
    }

    private inline fun onMain(crossinline block: () -> Unit) {
        if (NSThread.isMainThread) block() else dispatch_async(dispatch_get_main_queue()) { block() }
    }

    fun installCoopCrypto(primitives: IosCoopPrimitives) = IosCoopCrypto.install(primitives)

    fun receiveCoopInvite(link: String) = IosCoopHost.receiveInvite(link)

    fun installCoopNetwork(tcp: IosCoopTcpNative, discovery: IosCoopDiscovery) = IosCoopHost.install(tcp, discovery)

    /** Swift's, before [start]: what sends crash reports, in a build that can ([IosCrashReports]). */
    fun installCrashReporter(reporter: IosCrashReporter) = IosCrashReports.install(reporter)

    /** Sets the shared screens' hosts (fonts, pictures, settings, the manual). Safe to call more than once. */
    fun start() {
        if (started) return
        started = true
        DsGpuBootGuard.recoverIfArmed()
        IosHosts.install(appFilesDir())
        com.pokedaisy.app.companion.data.onGameIdentified = IosDiagnostics::gameIdentified
        com.pokedaisy.app.companion.ui.theme.AnimatedPictures.host = IosAnimatedPictures()
        IosTouchPreferences.changed = touch::releaseKeys
        IosTouchPreferences.install()
        IosAchievements.start()
        com.pokedaisy.app.companion.ui.AchievementIcons.shown = iosPreferences.raIcons
    }

    /** One Compose host for the native Metal game surface, shared controls and companion. */
    fun gameScreenViewController(romPath: String, onFailed: () -> Unit): UIViewController {
        start()
        val platform = detectIosRomPlatform(romPath.toPath())
        val gameBoy = platform == IosRomPlatform.GB
        val nds = platform == IosRomPlatform.NDS
        val current = createGameController(romPath, platform, onFailed)
        val romHeaderCode = (current as? GameViewController)?.ndsGameCode.orEmpty()
        val gamePrefs = activeGamePrefs
        val panels = IosGameScreen(game, touch, gameBoy, nds, romCode = romHeaderCode, prefs = gamePrefs).also { screen = it }
        val currentSettings = settings
        val currentSlots = slots
        val currentCoop = coopGame
        panels.coopKey = { currentCoop?.key(it) == true }
        val currentRuntime = playback
        panels.isSettledOnField = { currentRuntime?.settledOnField == true }
        panels.isInBattle = { telemetry.snapshot.value.inBattle }
        com.pokedaisy.app.Hotkeys.dsActive = { action ->
            when (action) {
                com.pokedaisy.app.Hotkeys.Action.TOUCH_SCREEN -> screen?.dsFloats == true
                com.pokedaisy.app.Hotkeys.Action.DS_LAYOUT -> screen?.dsStageOn == true
                else -> false
            }
        }
        val title = iosRomTitle(romPath)
        val statusBar: @Composable () -> Unit = {
            val snapshot by telemetry.snapshot.collectAsState()
            RunningGameStatusBar(title, snapshot, FoundationDates::shortTime)
        }
        var quickActions: com.pokedaisy.app.companion.ui.GameQuickActions? = null
        val controller = current as? GameViewController
        if (controller != null && currentSettings != null && currentSlots != null && currentRuntime != null) {
            currentSettings.rewindUnavailable = panels::showRewindUnavailable
            val shortcuts = currentRuntime.bindActions(currentSettings, currentSlots,
                selectSlot = { currentSlots.select(it) }, companion = panels::toggleCompanion,
                rewindHold = controller.rewindHold, canRewind = { controller.canRewind },
                rewindDenied = currentSettings::showRewindDenied,
                hold = { action, down ->
                    when (action) {
                        com.pokedaisy.app.Hotkeys.Action.FF_HOLD -> currentSettings.holdFastForward(down)
                        com.pokedaisy.app.Hotkeys.Action.SLOWMO_HOLD -> currentSettings.holdSlowmo(down)
                        com.pokedaisy.app.Hotkeys.Action.REWIND_HOLD -> controller.applyRewindHold()
                        else -> Unit
                    }
                })
            currentSettings.actions = shortcuts
            touch.actions = shortcuts
            panels.canOpenQuickMenu = {
                game === current && game?.isRunning == true && !currentRuntime.blocked && currentCoop?.overlay?.takesKeys != true
            }
            // iOS's own hotkey actions, then the shared shortcuts: the hotkeys and the quick menu's tiles both come here.
            fun hostHotkey(e: com.pokedaisy.app.Hotkeys.Event) {
                when (e.action) {
                    com.pokedaisy.app.Hotkeys.Action.ZOOM -> if (e.pressed) {
                        if (currentSettings.battleZoomStep()) {
                            panels.showItemNotice(0, tr("BATTLE ZOOM") + ": " + tr(com.pokedaisy.app.companion.BattleZoom.label(currentSettings.battleZoom ?: 100)))
                        } else currentSettings.cycleZoom()
                    }
                    com.pokedaisy.app.Hotkeys.Action.SOFT_RESET -> if (e.pressed && currentCoop?.refuseBattle() != true) {
                        // SHINY HUNT: not over a shiny (as Android's).
                        if (currentRuntime.resetHeldForShiny()) panels.showItemNotice(0, tr("A shiny is out: SOFT RESET waits a moment"))
                        else {
                            controller.softReset()
                            panels.showItemNotice(0, tr("Soft reset"))
                        }
                    }
                    com.pokedaisy.app.Hotkeys.Action.CLOSE_APP -> if (e.pressed) finishClose()
                    com.pokedaisy.app.Hotkeys.Action.FREE_FLIGHT ->
                        if (e.pressed) quickActions?.run(com.pokedaisy.app.companion.QuickAction.FLIGHT)
                    com.pokedaisy.app.Hotkeys.Action.TOUCH_SCREEN -> if (e.pressed) panels.toggleDsTouch()
                    com.pokedaisy.app.Hotkeys.Action.DS_LAYOUT -> if (e.pressed) panels.nextDsLayout()
                    com.pokedaisy.app.Hotkeys.Action.THROW_BALL -> if (e.pressed) {
                        val ball = currentRuntime.lastBall
                        val no = if (ball == null) com.pokedaisy.app.companion.GameLastBall.Refusal.UNMAPPED
                            else ball.press(companionBattleInput?.busy == true)
                        if (no != null) panels.showItemNotice(0, tr(no.says))
                    }
                    else -> shortcuts.hotkey(e)
                }
            }
            quickActions = com.pokedaisy.app.companion.ui.GameQuickActions(
                panels.quickMenu, gamePrefs, currentSettings, { telemetry.snapshot.value }, { items }, { fly },
                ::hostHotkey,
                panels::showQuickNotice,
                active = { game === current && game?.isRunning == true && !currentRuntime.blocked },
                healed = { before -> onMain { healShow = com.pokedaisy.app.companion.ui.HealShow(before) } },
                registeredItems = { currentRuntime.registeredItems }, flash = { flash },
                leave = { onMain { if (panels.state.side.windowOpen) panels.state.hide() } },
                extra = object : com.pokedaisy.app.companion.ui.QuickActions {
                    override fun offered(action: com.pokedaisy.app.companion.QuickAction) =
                        action == com.pokedaisy.app.companion.QuickAction.COMPANION && !panels.portrait && panels.state.side.book == null ||
                            action == com.pokedaisy.app.companion.QuickAction.FLIGHT && fly?.canFreeFlight() == true ||
                            action == com.pokedaisy.app.companion.QuickAction.TOUCH_SCREEN && panels.dsFloats ||
                            action == com.pokedaisy.app.companion.QuickAction.TURBO ||
                            // The game's own reset: A + B + START + SELECT, a DS game's L + R + START + SELECT.
                            action == com.pokedaisy.app.companion.QuickAction.SOFT_RESET
                    override fun run(action: com.pokedaisy.app.companion.QuickAction) {
                        if (action == com.pokedaisy.app.companion.QuickAction.COMPANION) panels.toggleCompanion()
                        if (action == com.pokedaisy.app.companion.QuickAction.TOUCH_SCREEN) panels.toggleDsTouch()
                        if (action == com.pokedaisy.app.companion.QuickAction.TURBO) {
                            controller.turboLatch = if (controller.turboLatch != 0) 0 else com.pokedaisy.app.companion.data.CoreKey.A
                            panels.showItemNotice(0, tr("TURBO A") + ": " +
                                tr(if (controller.turboLatch != 0) "ON" else "OFF"))
                        }
                        if (action == com.pokedaisy.app.companion.QuickAction.FLIGHT) fly?.toggleFlight { result ->
                            if (result != null && result != com.pokedaisy.app.companion.data.FlyResult.OK)
                                panels.showQuickNotice(com.pokedaisy.app.companion.ui.flyMessage(result))
                        }
                    }
                    override fun riding() = currentRuntime.riding
                    override fun flying() = currentRuntime.flight?.state?.let { it != 0 } == true
                    override fun turbo() = controller.turboLatch != 0
                })
            game?.onHotkey = {
                if (it.action == com.pokedaisy.app.Hotkeys.Action.QUICK_MENU) panels.triggerQuickMenu(it.pressed)
                else if (!it.pressed || !panels.quickMenu.open) hostHotkey(it)
            }
        }
        val tips = if (current is GameViewController && currentRuntime != null && currentSettings != null) {
            quickActions?.let { IosGameTips(current, currentRuntime, currentSettings, panels,
                { telemetry.snapshot.value }, { items }, { fly }, it) }
        } else null
        return ComposeUIViewController(configure = { configureHost() }) {
            AppTheme { CompositionLocalProvider(com.pokedaisy.app.companion.ui.LocalClickSound provides ::playGameClick) {
                tips?.Clock()
                androidx.compose.foundation.layout.Box(Modifier.fillMaxSize().background(Color.Black).safeDrawingPadding()) {
                    panels.Content(
                        gameContent = { UIKitViewController(factory = { current }, modifier = Modifier.fillMaxSize(),
                            properties = UIKitInteropProperties(interactionMode = null)) },
                        companion = { Companion(panels, quickActions, statusBar.takeIf { currentSettings?.statusBar == true && currentSettings.statusBarOnCompanion }) },
                        statusBar = statusBar.takeIf { currentSettings?.statusBar == true && !currentSettings.statusBarOnCompanion },
                        dsBattleOverlay = {
                            if (nds) {
                                val snapshot by telemetry.snapshot.collectAsState()
                                val battleRead = com.pokedaisy.app.companion.ui.rememberBattleButtonsRead(snapshot)
                                val buttonsWanted = com.pokedaisy.app.companion.battleButtonsWanted(
                                    currentSettings?.battleButtons == true, true, panels.portrait || panels.state.side.controlsBelowGame || panels.state.side.windowOverride, snapshot) &&
                                    panels.dsFloats && !panels.dsPip
                                val dsStripShown = buttonsWanted && battleRead && !panels.state.side.windowOpen && !panels.quickMenu.open
                                val dsStripActive = !panels.dsWindowUp && !panels.state.side.windowOpen && !panels.quickMenu.open
                                val menuUp = panels.dsBattleMenu.mode != 0
                                androidx.compose.runtime.SideEffect {
                                    controller?.dsBattleMenuFloats = panels.dsFloats && !panels.dsPip && !buttonsWanted
                                    panels.state.tabRaised = menuUp || panels.dsCornerTaken
                                }
                                panels.DsBattleCaptureSync()
                                CompositionLocalProvider(
                                    com.pokedaisy.app.companion.ui.LocalGameSilent provides { companionBattleInput?.gameSilent == true },
                                ) {
                                    com.pokedaisy.app.companion.ui.DsBattleMenu(
                                        snapshot = snapshot,
                                        state = panels.dsBattleMenu,
                                        battleInput = companionBattleInput,
                                        picture = panels.dsTopPictureFrame(),
                                        shown = dsStripShown,
                                        active = dsStripActive,
                                        gameFills = panels.dsFill,
                                        hints = currentSettings?.showHints == true,
                                        onTapArea = touch::coverInWindow,
                                        notch = panels.bleed.left to panels.bleed.right,
                                    )
                                }
                            }
                        },
                        gameOverlay = {
                            val snapshot by telemetry.snapshot.collectAsState()
                            val clear = panels.hudClear()
                            val hudAlpha by animateFloatAsState(if (panels.quickMenu.open) 0.25f else 1f, label = "hudAlpha")
                            var battlePicking by remember { mutableStateOf(false) }
                            val panelClosed = panels.state.side.closed || panels.state.side.enabled && panels.state.side.isWindow
                            val hudShown = currentSettings != null && com.pokedaisy.app.companion.ui.fieldHudShown(
                                currentSettings.fieldHud, panels.portrait || panels.state.side.controlsBelowGame || panels.state.side.windowOverride, currentRuntime?.settledOnField == true, snapshot) &&
                                !panels.state.side.windowOpen && !panels.dsWindowUp
                            SideEffect {
                                panels.state.tabInHud = hudShown && panelClosed || battlePicking
                            }
                            currentSettings?.let { hudSettings ->
                                CompositionLocalProvider(
                                    com.pokedaisy.app.companion.ui.LocalPokemonPictures provides
                                        com.pokedaisy.app.companion.ui.fieldHudPokemonPictures(snapshot, gamePrefs),
                                ) {
                                    com.pokedaisy.app.companion.ui.FieldHud(snapshot, hudShown, hudSettings.fieldHudStyle,
                                        modifier = Modifier.graphicsLayer { alpha = hudAlpha },
                                        clearTop = clear.first, clearBottom = clear.second,
                                        itemUse = items, fly = fly, frame = panels.hudFrame(), avoid = panels.hudAvoid(),
                                        closePanels = panels.quickMenu.visit.toInt(),
                                        openPanel = com.pokedaisy.app.companion.ui.FieldHudPanel.SUMMARY to 0,
                                        openTick = tips?.summaryRequest ?: 0,
                                        onTap = { FeatureTips.used(TipId.HUD) },
                                        onInputCapture = { panels.captureOverlay(IosGameScreen.Overlay.FIELD_HUD, it) },
                                        onTouchScreen = if (nds && panels.dsFloats) panels::toggleDsTouch else null,
                                        dsCorner = panels.dsCornerTaken,
                                        dsClearBottom = panels.dsHudClear, dsRoom = panels.dsRoom, dsTouch = panels.dsTouch,
                                        onOpenCompanion = if (!panels.portrait && (!panels.state.side.shown || panels.state.side.isWindow))
                                            ({ panels.toggleCompanion() }) else null)
                                }
                                com.pokedaisy.app.companion.ui.MoveLearningOverlay(
                                    hudSettings.fieldHud, panels.portrait, snapshot, hudSettings.fieldHudStyle)
                            }
                            if (current is GameViewController && currentSettings?.showPerformance == true) {
                                Box(Modifier.fillMaxSize()) {
                                    val picture = panels.hudFrame()
                                    val inset = with(LocalDensity.current) { Modifier.padding(
                                        start = (picture?.left ?: 0f).coerceAtLeast(0f).toDp(),
                                        top = (picture?.top ?: 0f).coerceAtLeast(0f).toDp(),
                                    ) }
                                    IosPerformanceOverlay(current, telemetry, inset)
                                }
                            }
                            if (!nds) {
                                val battleRead = com.pokedaisy.app.companion.ui.rememberBattleButtonsRead(snapshot)
                                val buttons = com.pokedaisy.app.companion.battleButtonsWanted(
                                    currentSettings?.battleButtons == true, true, panels.portrait, snapshot) &&
                                    battleRead && !panels.state.side.windowOpen && !panels.quickMenu.open
                                com.pokedaisy.app.companion.ui.BattleButtons(snapshot, buttons, companionBattleInput,
                                    currentSettings?.showHints == true,
                                    modifier = Modifier.graphicsLayer { alpha = hudAlpha },
                                    core = panels.coreFrame(),
                                    clearTop = clear.first, clearBottom = clear.second, avoid = panels.hudAvoid(),
                                    allowPictureOverlap = true,
                                    onWindow = {
                                        battlePicking = it
                                        panels.captureOverlay(IosGameScreen.Overlay.BATTLE, it)
                                    },
                                    style = currentSettings?.battleStyle ?: com.pokedaisy.app.companion.BattleStyle.GEN4)
                                // HINTS ON GAME: each move's verdict inside the game's own move box, as on Android.
                                com.pokedaisy.app.companion.ui.GameMoveHints(snapshot,
                                    currentSettings?.hintsOnGame == true && currentSettings.showHints && currentSettings.battleInfo,
                                    panels.coreFrame(),
                                    modifier = Modifier.graphicsLayer { alpha = hudAlpha },
                                    wideView = panels.wideFrame())
                            }
                            quickActions?.let { actions ->
                                com.pokedaisy.app.companion.ui.QuickMenu(panels.quickMenu, snapshot, actions,
                                    currentSettings!!.quickMenuActions, gamePrefs.fieldHudStyle.look)
                            }
                            com.pokedaisy.app.companion.ui.HealedAnimation(
                                healShow,
                                currentSettings?.fieldHudStyle?.look ?: com.pokedaisy.app.companion.FieldHudLook.GAME,
                            ) { healShow = null }
                            tips?.Card()
                            com.pokedaisy.app.companion.ui.FlyStyleAskHost(
                                active = true, roomy = panels.portrait,
                                onAnswer = { currentRuntime?.flight?.answerStyle(it) })
                            currentCoop?.let { coop ->
                                com.pokedaisy.app.companion.ui.CoopGameOverlays(
                                    coop.overlay, coop.storyLock, coop.partnerName, proposalOnGameScreen = true,
                                    closeGame = ::finishClose, showNotice = coop.overlay::showNotice,
                                    captureInput = { panels.captureOverlay(IosGameScreen.Overlay.COOP, it) },
                                    speed = coop.speedRunner.speed.collectAsState().value, speedKeys = coop.speedKeys,
                                    onSpeedAsked = panels::hideCompanionForPrompt,
                                )
                            }
                            val asking = currentSettings?.battleRetryAsking == true
                            DisposableEffect(asking) {
                                panels.captureOverlay(IosGameScreen.Overlay.BATTLE_RETRY, asking)
                                onDispose { panels.captureOverlay(IosGameScreen.Overlay.BATTLE_RETRY, false) }
                            }
                            com.pokedaisy.app.companion.ui.BattleRetryAskHost(
                                asking = asking, active = true, roomy = panels.portrait,
                                modifier = Modifier.padding(top = with(LocalDensity.current) {
                                    maxOf(48.dp, clear.first.toDp()) + 4.dp
                                }),
                                onAnswer = { retry -> currentSettings?.answerBattleRetry(retry) })
                            com.pokedaisy.app.companion.ui.GameOverlayAlerts(
                                snapshot = snapshot,
                                achievements = IosAchievements.session,
                                itemPopupsOn = currentSettings?.itemPopups == true,
                                itemToastReset = itemToastReset,
                                clearTopPx = clear.first,
                                clearBottomPx = clear.second,
                                spoilersActive = true,
                                roomy = panels.portrait,
                            )
                        })
                    touch.EditorOverlay()
                    panels.customizeWizard?.let { wizard ->
                        val snapshot by telemetry.snapshot.collectAsState()
                        com.pokedaisy.app.companion.ui.CustomizeHost(
                            wizard = wizard,
                            snapshot = snapshot,
                            previewElsewhere = false,
                            back = panels.customizeBack,
                            overlays = panels.customizeOverlays,
                            onClose = { panels.closeCustomize(keep = true) },
                            overGame = true,
                        )
                    }
                }
            } }
        }
    }

    @Composable
    private fun Companion(panels: IosGameScreen, quickActions: com.pokedaisy.app.companion.ui.QuickActions?, statusBar: (@Composable () -> Unit)?) {
        val snapshot by telemetry.snapshot.collectAsState()
        val romPath = activeRomPath
        val askForSupport = remember(romPath) {
            romPath?.let { path ->
                {
                    platform.darwin.dispatch_async(
                        platform.darwin.dispatch_get_global_queue(platform.darwin.DISPATCH_QUEUE_PRIORITY_DEFAULT.toLong(), 0u),
                    ) {
                        val url = com.pokedaisy.app.companion.data.RomSupportRequestUrl.forPath(path.toPath())
                        onMain { IosUrls.open(url) }
                    }
                }
            }
        }
        val shareBestEffort = remember { IosBestEffortShare.sharing(appFilesDir()) }
        Box(Modifier.fillMaxSize()) {
            CompanionScreen(snapshot, slots = slots, settings = settings, battleInput = companionBattleInput, gamePick = telemetry.gamePick,
                back = panels.back, keys = panels.keys, clickSound = ::playGameClick, achievements = IosAchievements.session, statusBar = statusBar, itemUse = items, fly = fly,
                askForSupport = askForSupport, shareBestEffort = shareBestEffort, quickActions = quickActions)
            stateError?.let { message ->
                OptionConfirm(tr("SAVE STATES"), message, tr("OK"), rememberGbaTextMetrics(),
                    onConfirm = { stateError = null }, onDismiss = { stateError = null }, cancelLabel = null)
            }
        }
    }

    /** The games added from Files (their paths in the app's Documents/roms), by name. */
    fun games(): List<String> {
        val dir = RomPicker.romsDir
        val names = NSFileManager.defaultManager.contentsOfDirectoryAtPath(dir, error = null)?.filterIsInstance<String>().orEmpty()
        return names.filter { it.substringAfterLast('.', "").lowercase() in RomPicker.EXTENSIONS }
            .sortedBy { it.lowercase() }
            .map { "$dir/$it" }
    }

    private fun appearanceLibrary() = games().mapNotNull { path ->
        runCatching { AppearanceAssets.file(path.toPath()) }.getOrNull()
    }

    /** Files' picker over [from]; [onAdded] gets the games it copied in (none if cancelled). */
    fun addGames(from: UIViewController, onAdded: (List<String>) -> Unit) = RomPicker.pick(from, onAdded)

    /**
     * LOAD SAVE (the Android library's, for the iPad's game list): the save picked in Files at [fromPath] becomes
     * [romPath]'s battery save, the one before kept beside it as `<name>.backup-<yyyyMMdd-HHmmss>.sav`. The game must
     * not be running. Null when it worked, else what went wrong, for the player.
     */
    fun loadSave(romPath: String, fromPath: String): String? {
        val fs = FileSystem.SYSTEM
        val source = fromPath.toPath()
        val size = fs.metadataOrNull(source)?.size ?: return "Can't read that file"
        if (size !in 1L..MAX_SAVE_BYTES.toLong()) return "That isn't a game save"
        val bytes = runCatching { com.pokedaisy.app.GameSaves.readPicked(fs.source(source)) }
            .getOrNull() ?: return "Can't read that file"
        return loadSave(romPath, bytes)
    }

    /** The shared import dialog retains a bounded copy until the player confirms. */
    fun loadSave(romPath: String, bytes: ByteArray): String? {
        if (!recoverIosSaveTrades()) return iosSaveTradeRecoveryError()
        val current = RomPicker.savePathFor(romPath).toPath()
        return when (val result = com.pokedaisy.app.GameSaves.load(current, bytes,
            states = { iosStateFiles(romPath.toPath()) },
            beforeReplace = { StateFiles.backupBattery(current) })) {
            is com.pokedaisy.app.GameSaves.Result.Loaded -> null
            is com.pokedaisy.app.GameSaves.Result.Failed -> result.reason
        }
    }

    /** EXPORT SAVE: stages a copy of [romPath]'s battery save in [tempDir] under its `.sav` filename. */
    fun stageSaveForExport(romPath: String, tempDir: Path): com.pokedaisy.app.GameSaves.ExportFileResult {
        if (!recoverIosSaveTrades()) return com.pokedaisy.app.GameSaves.ExportFileResult.Failed(iosSaveTradeRecoveryError())
        return com.pokedaisy.app.GameSaves.exportTo(RomPicker.savePathFor(romPath).toPath(), tempDir)
    }

    /** The game at [romPath] running, its battery save beside the others; closes the one before. [onFailed] hears a
     * game that won't open. */
    private fun createGameController(romPath: String, romPlatform: IosRomPlatform, onFailed: () -> Unit): UIViewController {
        val gba = romPlatform == IosRomPlatform.GBA
        val gameBoy = romPlatform == IosRomPlatform.GB
        val nds = romPlatform == IosRomPlatform.NDS
        val fresh = restartFresh
        restartFresh = false
        closeGame()
        telemetry.reset()
        activeRomPath = romPath
        val romCrcKey = kotlinx.atomicfu.atomic<String?>(null)
        val ownSettings = iosGameSettingsStore { romCrcKey.value }
        val gamePrefs = if (com.pokedaisy.app.companion.FlaggedFeatures.gameSettings) iosGamePreferences(ownSettings) else iosPreferences
        activeGamePrefs = gamePrefs
        val savePath = RomPicker.savePathFor(romPath)
        val files = runCatching {
            check(recoverIosSaveTrades())
            StateFiles.backupBattery(savePath.toPath())
            iosStateFiles(romPath.toPath()).also {
                if (fresh) StateResume.startFresh(it)
            }
        }.getOrElse { onFailed(); return UIViewController() }
        val g = GameViewController(romPath, savePath) {
            if (nds) DsGpuBootGuard.clear()
            onFailed()
        }
        g.dsInput = nds
        game = g
        val lookRenderer = GamePlayerLook(PkApiCore) { pin, installed ->
            wildPin?.onPinResult(pin, installed)
        }
        val ride = GameRide(PkApiCore)
        val currentLook = PlayerLookSession(gamePrefs, appFilesDir(), lookRenderer::select).also { playerLook = it }
        val currentCoop = IosCoopGame(romPath.toPath(), savePath.toPath(), appFilesDir(), currentLook,
            postToEmu = g::postToEmu, runBetweenFrames = g::runBetweenFrames) { g.frameGate = it }
            .also { coopGame = it }
        val ra = IosAchievements.session
        val currentWildPin = if (gba) com.pokedaisy.app.companion.GameWildPin(
            snapshot = { telemetry.snapshot.value },
            selectPin = lookRenderer::selectPin,
            clearPin = lookRenderer::clearPin,
            currentPin = { lookRenderer.pin },
            coop = { currentCoop.engaged },
            deliver = { action -> onMain { if (game === g) action() } },
            onAchievementsActive = ra::setWildPinActive,
        ).also { wildPin = it } else null
        com.pokedaisy.app.companion.WildPins.load(iosPreferences.wildPin, { iosPreferences.wildPin = it }, iosPreferences.wildPinKeep) { iosPreferences.wildPinKeep = it }
        com.pokedaisy.app.companion.WildPins.setPinned(null)
        com.pokedaisy.app.companion.WildPins.host = currentWildPin?.createHost()
        g.onForeground = {
            if (nds && gamePrefs.dsResolution > 1) DsGpuBootGuard.arm()
            currentCoop.resumeGame()
        }
        g.rewindAllowed = { !nds && !currentCoop.blocksLoad }
        val defaults = platform.Foundation.NSUserDefaults.standardUserDefaults
        var currentRuntime: com.pokedaisy.app.companion.GameRuntime? = null
        var activeCheats: com.pokedaisy.app.companion.GameCheats? = null
        val stateSnapshot = { telemetry.forState()?.takeIf { it.hasData && !it.unsupported }?.let(SnapshotCache::encode) }
        var restoredProgress: ByteArray? = null
        var flewAnywhere = false
        val (code, revision) = (if (gba || nds)
            RomIdentityReader.forPath(romPath.toPath()).header(nds = nds) else null) ?: (null to 0)
        val romOrigin = nds && com.pokedaisy.app.companion.data.DsWildRates.isOriginHeartGold(romPath.toPath(), code.orEmpty())
        // The ROM file's CRC32 and the game kit it's read with (KitMatch), worked out on the emulator's thread before the core
        // opens it: a DS kit's cart goes to the native side first, and the Poller matches kits by this CRC too.
        val openedCrc = kotlinx.atomicfu.atomic<Long?>(null)
        val openedKit = kotlinx.atomicfu.atomic<com.pokedaisy.app.companion.kits.GameKit?>(null)
        val dsCart = kotlinx.atomicfu.atomic(com.pokedaisy.app.companion.data.DsCartFeatures())
        if (nds) {
            g.gbaSlot = IosGbaSlotGame.of(romPath)
            g.onGbaSlotStored = { onMain { if (game === g) IosGbaSlotGame.takeNotice()?.let(currentCoop.overlay::showNotice) } }
        }
        g.beforeCoreStart = {
            val rom = romPath.toPath()
            val crc = runCatching { com.pokedaisy.app.companion.data.romCrc32(rom) }.getOrNull()
            val key = crc?.toString(16)?.padStart(8, '0')
            openedCrc.value = crc
            com.pokedaisy.app.companion.kits.GameKitRegistry.romCrc = key
            com.pokedaisy.app.companion.kits.GameKitRegistry.active = null
            // A blocked game's kit reads the companion (the Poller) and nothing else, as on Android.
            val allowed = key == null || com.pokedaisy.app.companion.data.BlockedGames.forCrc(key) == null
            val kit = if (allowed) runCatching { IosGameKits.forRom(rom, key) }.getOrNull() else null
            openedKit.value = kit
            if (kit != null) {
                IosGameKits.gameStarting(kit.info.id)
                // Still this game after half a minute: its kit didn't stop it.
                dispatch_after(dispatch_time(DISPATCH_TIME_NOW, com.pokedaisy.app.companion.kits.GameKitStore.SETTLED_MS * 1_000_000L), dispatch_get_main_queue()) {
                    if (game === g) IosGameKits.gameSettled()
                }
            }
            if (!com.pokedaisy.app.companion.kits.KitMatch.useDs(kit.takeIf { nds }, PkApiCore::ndsKitPort))
                com.pokedaisy.app.companion.data.Logs.i("game kit ${kit?.info?.id}: the DS core refused its cart's words")
            // Boundless Black 2's build (known, a kit's, or read off the cart): its ARM9's place for the native side.
            val boundless = if (nds && allowed && code == com.pokedaisy.app.companion.data.BoundlessBlack2.CODE)
                com.pokedaisy.app.companion.data.BoundlessBlack2.buildOf(rom) else null
            PkApiCore.ndsKitArm9(boundless?.arm9Size?.toInt() ?: 0, boundless?.arm9Offset?.toInt() ?: 0)
            if (nds) dsCart.value = com.pokedaisy.app.companion.data.DsWildRates.cartFeatures(rom, code.orEmpty(), revision)
        }
        fun stateLoaded(runtime: com.pokedaisy.app.companion.GameRuntime, state: Path, applyProgress: (ByteArray?) -> Unit) {
            lookRenderer.selectPin(null)
            currentWildPin?.resetCoreState()
            onMain {
                if (game === g) currentWildPin?.unpin()
                itemToastReset++
            }
            runtime.afterStateLoad(
                restoreProgress = { applyProgress(StateFiles.readAchievementProgress(state)) },
                settleAppearance = { if (currentLook.supported) lookRenderer.settle() },
                reinstallStoryLock = { currentCoop.storyLock?.requestReinstall() },
                companionState = state,
            )
            activeCheats?.apply()
            if (nds && com.pokedaisy.app.companion.data.DsWildRates.supportsCodeMods(code)) g.requestDsCodeSync()
        }
        val resume = StateResume(files,
            write = IosAchievements::writeState, read = { PkApiCore.loadState(it.toString()) },
            matchesSave = { PkApiCore.stateMatchesSave(it.toString()) },
            enabled = { iosPreferences.autoResume }, crashed = PkApiCore::gameCrashed,
            snapshot = stateSnapshot, loaded = { state ->
                // The startup state supplies progress to the achievement session once the ROM attaches.
                currentRuntime?.let { runtime -> stateLoaded(runtime, state) { restoredProgress = it } }
            })
        if (nds) {
            if (DsGpuBootGuard.recoverIfArmed(gamePrefs)) {
                iosPreferences.dsResolution = 1
            } else if (DsGpuBootGuard.recoveredAtLaunch && gamePrefs.dsResolution > 1) {
                gamePrefs.dsResolution = 1
            } else if (gamePrefs.dsResolution > 1) {
                DsGpuBootGuard.arm()
            }
            g.ndsGameCode = code.orEmpty()
            g.ndsCpuBoost = gamePrefs.dsCpuBoost
            g.ndsBattleZoom = gamePrefs.battleZoom
            g.ndsScale = gamePrefs.dsResolution
            g.onDsSoftwareModeApplied = {
                if (g.ndsScale <= 1 && gamePrefs.dsResolution <= 1) DsGpuBootGuard.clear()
            }
        }
        g.resetHeld = { currentRuntime?.resetHeldForShiny() == true }
        g.onResetHeld = { dispatch_async(dispatch_get_main_queue()) {
            if (game === g) screen?.showItemNotice(0, tr("A shiny is out: SOFT RESET waits a moment"))
        } }
        g.beforeSuspend = {
            FeatureTips.scheduler?.save()
            playClock.flush()
            val saved = currentCoop.saveForSuspend { g.withState { resume.save() } }
            if (!saved) resumeFailed()
            if (nds && g.isPauseParked) DsGpuBootGuard.clear()
            saved
        }
        val restart: () -> Unit = {
            // SHINY HUNT: not over a shiny (as Android's).
            if (currentRuntime?.resetHeldForShiny() == true) screen?.showItemNotice(0, tr("A shiny is out: RESTART waits a moment"))
            else if (!currentCoop.refuseBattle() && game === g && prepareClose()) { restartFresh = true; onRestartRequested() }
        }
        g.onResetRestarts = { dispatch_async(dispatch_get_main_queue()) { restart() } }
        settings = IosCompanionSettings(romPath, code, g,
            onClose = { if (game === g) finishClose() },
            onRestart = restart,
            onDisableResume = {
                runCatching { resume.startFresh(); true }.getOrElse { resumeFailed(); false }
            }, onEditTouch = { if (game === g) touch.edit() }, readTouchStage = { touch.readStage().takeIf { game === g } }, gameScreen = { screen.takeIf { game === g } }, playback = { currentRuntime },
            looks = currentLook,
            tradeSupported = { game === g && (evolution?.supported() == true || dsFieldActions?.canTradeEvo() == true) },
            dsHmSupported = { game === g && g.isRunning && nds && dsCart.value.hmFree && currentRuntime?.blocked != true && telemetry.snapshot.value.blocked == null },
            quickHatchAvailable = { game === g && quickHatch?.supported() == true },
            levelUpAll = { levelUp.takeIf { game === g } },
            coop = currentCoop.takeIf { IosCoopHost.enabled && !nds }, nds = nds,
            prefs = gamePrefs,
            gameSettingsStore = ownSettings,
            onEditHud = {
                if (game === g && !com.pokedaisy.app.companion.ui.HudEditor.open) {
                    screen?.let { s ->
                        s.quickMenu.close()
                        if (s.state.side.windowOpen || s.state.side.shown) s.state.hide()
                    }
                    val current = settings
                    if (current != null) {
                        com.pokedaisy.app.companion.ui.HudEditor.begin(current.fieldHudStyle) { places ->
                            current.setFieldHudStyle(current.fieldHudStyle.withPlaces(places))
                        }
                    }
                }
            },
            onCustomize = { if (game === g) screen?.openCustomize(gamePrefs) },
            onAnswerBattleRetry = { retry ->
                if (game === g && currentRuntime?.battleRetry?.answer(retry) == true) slots?.loadRetry()
            })
            .also { s ->
                L10n.apply(s.appLanguage, if (romOrigin) "IPKE" else code)
                g.rewindEnabled = !nds && s.rewind
            }
        battle = com.pokedaisy.app.companion.GameBattleInput(telemetry, if (gba) code else null, revision,
            changed = { sample() }, silent = { g.audioSilent },
            caller = { fn, a0, a1, a2, a3 ->
                if (PkApiCore.callSafe()) PkApiCore.call(fn, a0, a1, a2, a3) else com.pokedaisy.app.BattleInputController.CALL_NOT_NOW
            }, ballWriter = PkApiCore::write).also { b ->
            if (nds) {
                b.stateObserved = g.ndsTaps::onState
                g.ndsTaps.takesTaps = telemetry::dsPanelTakesTaps
            }
            // UNDO TURN from the BATTLE page (the main thread): its load parks the loop like BOSS RETRY's.
            b.onUndoTurn = { if (game === g) currentRuntime?.undoTurn() }
            g.frameKeys = if (nds) ({ it }) else b::keys
            g.holdPicture = { b.holdPicture }
            g.quietPress = { b.quietPress }
        }
        companionBattleInput = if (nds) {
            createIosDsBattleInput(
                taps = g.ndsTaps,
                audioSilent = { g.audioSilent },
                snapshot = { telemetry.snapshot.value },
                readTargetScreen = telemetry::targetScreen,
                closeCompanionWindow = { onMain { if (screen?.state?.side?.windowOpen == true) screen?.state?.hide() } },
            )
        } else battle
        var fieldTablesCrc = 0L
        var syncDsOptions: () -> Unit = {}
        var hmOwnedFrom: com.pokedaisy.app.companion.data.SnapshotView? = null
        playback = com.pokedaisy.app.companion.GameRuntime(
            com.pokedaisy.app.game.GameSession(PkApiCore, PkApiCore::callSafe) { where, error -> com.pokedaisy.app.companion.data.Logs.i("$where: $error") },
            telemetry, gamePrefs, battle!!, PkApiCore, { gba || gameBoy || nds },
            configureField = { if (gba) PkApiCore.configureField(fieldTablesCrc) else false },
            disableField = { if (gba) g.postToEmu { PkApiCore.configureField(0) } },
            restoreOptionPatchesOnClose = false,
            applyTint = PkApiCore::setTint).also { p ->
            currentRuntime = p
            p.bindShiny(PkApiCore)
            val currentSettings = settings!!
            syncDsOptions = {
                if (nds) {
                    val o = p.options
                    val allowed = !p.blocked && telemetry.snapshot.value.blocked == null
                    val dsCodeMods = allowed && com.pokedaisy.app.companion.data.DsWildRates.supportsCodeMods(code)
                    g.dsInstantText = dsCodeMods && !com.pokedaisy.app.companion.data.DsInstantText.ownPrinter && currentSettings.instantText
                    g.dsReusableTms = dsCodeMods && currentSettings.reusableTms
                    g.dsWildOff = allowed && o.wildEncounters == 0
                    g.dsExpShareMode = if (allowed) o.dsExpShareMode else 0
                    g.dsExpShareMask = if (allowed) o.expSharePartyMask else 0
                    val dsHmOn = allowed && dsCart.value.hmFree && currentSettings.hmFree
                    com.pokedaisy.app.companion.data.HmFree.dsActive = dsHmOn
                    g.dsHmFree = dsHmOn
                    // Gen 5: only the HMs the bag holds (Android's updateDsHmOwned), worked out when a new sample lands.
                    val snap = telemetry.snapshot.value
                    if (snap !== hmOwnedFrom) {
                        hmOwnedFrom = snap
                        if (snap.connected) g.dsHmOwned = com.pokedaisy.app.companion.data.DsHmFree.ownedMask(snap.game.isGen5, snap.items.map { it.itemId })
                    }
                    g.ndsCpuBoost = gamePrefs.dsCpuBoost
                    g.ndsBattleZoom = gamePrefs.battleZoom
                    val dsScale = if (DsGpuBootGuard.recoveredAtLaunch && gamePrefs.dsResolution > 1) {
                        gamePrefs.dsResolution = 1
                        1
                    } else {
                        gamePrefs.dsResolution
                    }
                    if (dsScale > 1) DsGpuBootGuard.arm()
                    g.ndsScale = dsScale
                }
            }
            currentSettings.playbackChanged = { p.settingsChanged(currentSettings, currentSettings.ffActive, currentSettings.slowmoHeld) }
            p.settingsChanged(currentSettings, currentSettings.ffActive, currentSettings.slowmoHeld)
            // FAST FORWARD TOGETHER: the shared runner feeds this run's speed hook (GameRuntime.coopSpeed), stepped every loop turn.
            currentCoop.speedRunner.hook = p.coopSpeed
            g.frameSpeed = {
                val speed = p.speed().let { if (it.isInfinite()) 0.0 else it.toDouble() }
                if (currentCoop.battleActive) 1.0
                else if (p.flight?.scenicAirborne == true && speed != 0.0) maxOf(speed, 2.0) else speed
            }
            g.requestedFrameSpeed = {
                val req = p.requestedSpeedNow().let { if (it.isInfinite()) 0.0 else it.toDouble() }
                if (currentCoop.battleActive) 1.0 else req
            }
            val currentBattleInput = battle!!
            // When the companion reads the game: Android's schedule, by the clock (fast-forward doesn't multiply it).
            val cadence = com.pokedaisy.app.companion.TelemetryCadence()
            val cadenceClock = kotlin.time.TimeSource.Monotonic.markNow()
            val gameOptions = p.options.also { o ->
                currentSettings.optionsChanged = {
                    o.settingsChanged(currentSettings)
                    syncDsOptions()
                }
                o.settingsChanged(currentSettings)
                syncDsOptions()
                p.readField = { if (gba) o.fieldState(PkApiCore::stepField, com.pokedaisy.app.companion.data.GameField.supportsRunIndoors(code.orEmpty())) else 0 }
                g.frameKeys = { held ->
                    val pollBattle = cadence.shouldPollBattle(cadenceClock.elapsedNow().inWholeMilliseconds, currentBattleInput.holdPicture)
                    if (nds) {
                        if (pollBattle) currentBattleInput.poll()
                        val builtIn = com.pokedaisy.app.companion.data.gameRunsByItself
                        val fieldScreen = g.ndsFieldState and GameField.SCREEN != 0
                        p.tipMoments.movement(held, g.ndsFieldState, fieldScreen, builtIn)
                        o.keys(held, g.ndsFieldState, fieldScreen, builtIn)
                    } else {
                        val builtIn = com.pokedaisy.app.companion.data.gameRunsByItself
                        p.tipMoments.movement(held, p.fieldState, p.onField, o.autoRun || builtIn)
                        currentBattleInput.keys(o.keys(held, p.fieldState, p.onField, builtIn), pollNow = pollBattle)
                    }
                }
            }
            g.beforeFrame = { work ->
                // The shared speed's turn, held or not (a joined battle's hold runs no frame): an end puts the player's own rules back.
                if (gba && p.stepCoopSpeed()) onMain { if (game === g) currentSettings.endSharedSpeed() }
                p.beforeFrame(work) {
                    p.serviceFramePatches(currentCoop.battleActive, { lookRenderer.service() }) {
                        currentCoop.storyLock?.requestReinstall()
                    }
                }
                if (work == com.pokedaisy.app.game.GameSession.FrameWork.ADVANCING) {
                    g.camera.flying = p.flight?.state?.let { it != 0 } == true
                    g.camera.flightZoom = p.flight?.scenicAirborne == true
                    if (gameBoy) p.gameBoyFields?.keepEncounters(PkApiCore, p.options.wildEncounters == 0)
                    if (nds) syncDsOptions()
                }
            }
            g.afterFrame = {
                if (gba) p.flight?.afterFrame()
                p.tick(
                    wideScene = if (g.expanded) (if (nds) PkApiCore.ndsWideScene else PkApiCore.wideScene) else -1,
                    dsFieldBits = if (nds) g.ndsFieldState else 0,
                )
                steadyMusic?.frame(
                    currentSettings.ffMusicMode,
                    p.requestedSpeedNow() > 1f,
                    currentSettings.clickSound,
                    dsHeldFast = nds && g.dsHeldFast,
                )
                // Native flags identify a clear field even while the callback watcher is learning it.
                val gameOwnsScreen = p.fieldState and (GameField.LOCKED or GameField.BATTLE or GameField.WINDOW) != 0
                val field = gba && !p.session.mapOpen && !gameOwnsScreen &&
                    (p.fieldState and GameField.KNOWN != 0 || p.onField && !FfMenuWatch.battling)
                if (gba && g.playingForward) currentCoop.afterFrame(field)
                if (field) lookRenderer.fieldFrame()
                if (gba) {
                    val battling = FfMenuWatch.battling || p.fieldState and GameField.BATTLE != 0
                    currentWildPin?.onFrame(battling) {
                        com.pokedaisy.app.companion.data.activeNativeConfig?.battleTypeFlags?.takeIf { it != 0L }
                            ?.let { PkApiCore.read(it, 4) }?.takeIf { it.size >= 4 }?.let { b ->
                                (b[0].toInt() and 0xFF) or (b[1].toInt() and 0xFF shl 8) or
                                    (b[2].toInt() and 0xFF shl 16) or (b[3].toInt() shl 24)
                            }
                    }
                }
                if (gba) ride.step(p.riding && !p.session.mapOpen && !gameOwnsScreen, lookRenderer.ride)
                if (!nds) gameOptions.markExp(PkApiCore::read, PkApiCore::write)
                val inBattle = currentBattleInput.gameState != com.pokedaisy.app.companion.data.BATTLE_INPUT_NONE
                if (cadence.shouldSample(cadenceClock.elapsedNow().inWholeMilliseconds, inBattle)) p.sample()
                // The player's tile between samples, for the AREA maps to follow (LivePosition).
                runCatching {
                    com.pokedaisy.app.companion.LivePosition.poll(
                        cadenceClock.elapsedNow().inWholeMilliseconds, com.pokedaisy.app.companion.data.InProcessReader,
                    )
                }
                // AUTO REFILL's count between samples.
                if (g.playingForward) runCatching {
                    p.autoRefill.poll(
                        cadenceClock.elapsedNow().inWholeMilliseconds, com.pokedaisy.app.companion.data.InProcessReader,
                    )
                }
            }
        }
        val p = playback!!
        val fields = com.pokedaisy.app.companion.data.FieldItemSupportCache()
        fun companionLive() = game === g && g.isRunning && !p.blocked && telemetry.snapshot.value.blocked == null
        fun live() = companionLive() && gba
        val readSupport = {
            val snapshot = telemetry.snapshot.value
            if (live()) fields.get(snapshot, code.orEmpty(), revision, telemetry.knownFieldItems()) else null
        }
        p.bindLastBall({ readSupport()?.fns?.removeBagItem ?: 0L }) {
            onMain { if (screen?.state?.side?.windowOpen == true) screen?.state?.hide() }
        }
        val currentSession = { p.session.takeIf { live() } }

        val gbFields = p.bindGameBoyFields(
            enabled = { game === g && g.isRunning && gameBoy && !p.blocked && telemetry.snapshot.value.blocked == null },
            rom = PkApiCore::rom, deliver = { result -> onMain { result() } }, handedOver = {
                onMain { if (screen?.state?.side?.windowOpen == true) screen?.state?.hide() }
            })
        p.bindRegisteredItems(readSupport, g::setPress) {
            onMain {
                if (live()) screen?.showQuickNotice(com.pokedaisy.app.companion.ui.itemUseMessage(
                    com.pokedaisy.app.companion.data.ItemUseOutcome(com.pokedaisy.app.companion.data.ItemUseResult.NOT_NOW)))
            }
        }
        // SAVE GAME: the save file backed up before the first one since the game opened, then its bytes for the trainer check.
        val gameSaveFile = savePath.toPath()
        var gameSaveBackedUp = false
        val gameSave = if (nds) null else p.bindGameSave(readSupport, { code }, PkApiCore::read, PkApiCore::rom,
            object : com.pokedaisy.app.companion.GameSaveAction.Host {
                override fun backUp(done: (ByteArray?) -> Unit) = platform.darwin.dispatch_async(
                    platform.darwin.dispatch_get_global_queue(platform.darwin.DISPATCH_QUEUE_PRIORITY_DEFAULT.toLong(), 0u)) {
                    if (!gameSaveBackedUp) gameSaveBackedUp = runCatching { StateFiles.backupBattery(gameSaveFile) != null }.getOrDefault(false)
                    done(if (!gameSaveBackedUp) null else runCatching { gameSaveFile.readBytes() }.getOrNull())
                }
                override fun press(keys: Int) = g.setPress(keys)
                override fun handedOver() { if (screen?.state?.side?.windowOpen == true) screen?.state?.hide() }
                override fun deliver(result: () -> Unit) = onMain { result(); if (companionLive()) sample() }
            })
        val verifiedTms = com.pokedaisy.app.companion.FieldTmSupport(PkApiCore::read)
        val sharedItems = com.pokedaisy.app.companion.FieldItemUse(
            support = readSupport, session = currentSession,
            inBattle = { telemetry.snapshot.value.inBattle },
            centerMetadata = { if (live()) p.options.discovery.center else null },
            tmMetadata = { if (live()) verifiedTms.get(telemetry.snapshot.value, code, revision) else null },
            handedOver = { onMain { if (screen?.state?.side?.windowOpen == true) screen?.state?.hide() } },
            deliver = { result -> onMain { result(); if (live()) sample() } },
        )
        val flashSupport = com.pokedaisy.app.companion.FieldFlashSupport(PkApiCore::read)
        flash = com.pokedaisy.app.companion.FieldFlashAction(sharedItems,
            { if (readSupport()?.fns?.party == null) null else flashSupport.get(telemetry.snapshot.value, code, revision) },
            { telemetry.snapshot.value }, PkApiCore::read) {
            onMain { if (screen?.state?.side?.windowOpen == true) screen?.state?.hide() }
        }
        val dsFields = IosDsFieldActions(
            active = { companionLive() && nds },
            session = { p.session.takeIf { companionLive() && nds } },
            snapshot = { telemetry.snapshot.value },
            handedOver = { onMain { if (game === g && screen?.state?.side?.windowOpen == true) screen?.state?.hide() } },
            deliver = { result -> onMain { result(); if (companionLive() && nds) sample() } },
            pcUsed = { onMain { if (game === g) FeatureTips.used(TipId.PC) } },
            flyUsed = { onMain { if (game === g) FeatureTips.used(TipId.FLY) } },
            fieldState = { g.ndsFieldState },
            cartFeatures = { dsCart.value },
            tradeEvoEnabled = { settings?.tradeEvolutions == true },
            cancelNative = {
                if (nds) {
                    if (g.isEmuThread) PkApiCore.ndsActionCancel()
                    else if (g.isRunning) g.postToEmu { PkApiCore.ndsActionCancel() }
                }
            },
        ).also { dsFieldActions = it }
        settings?.canAutoRefill = {
            dsFields.canRepel() || readSupport()?.let { fields -> fields.fns.repelItems.any(fields::canUse) } == true
        }
        val classicFly = com.pokedaisy.app.companion.ClassicFlyAction(sharedItems, readSupport, currentSession) {
            onMain { if (screen?.state?.side?.windowOpen == true) screen?.state?.hide() }
        }
        val sharedFly = com.pokedaisy.app.companion.GameFlyAction(
            gameBoy = { gbFields }, classic = classicFly, gbaAvailable = { readSupport()?.canFly == true },
            flight = { p.flight },
            flyUsed = { onMain { if (game === g) FeatureTips.used(TipId.FLY) } },
        )
        fly = object : com.pokedaisy.app.companion.FlyAction by sharedFly {
            override fun canFly() = dsFields.canFly() || sharedFly.canFly()
            override fun targets(done: (com.pokedaisy.app.companion.data.FlyTargets) -> Unit) {
                if (dsFields.canFly()) dsFields.targets(done) else sharedFly.targets(done)
            }
            override fun fly(
                mapsec: Int,
                targets: com.pokedaisy.app.companion.data.FlyTargets,
                done: (com.pokedaisy.app.companion.data.FlyResult) -> Unit,
            ) {
                if (dsFields.canFly()) dsFields.fly(mapsec, targets, done) else sharedFly.fly(mapsec, targets, done)
            }
            override val actionBadge get() = com.pokedaisy.app.companion.NewFeatures.badge(
                if (gbFields.available) com.pokedaisy.app.companion.NewFeatures.IOS_GB_FIELD_ACTIONS
                else if (canFreeFlight()) com.pokedaisy.app.companion.NewFeatures.IOS_FLIGHT
                else com.pokedaisy.app.companion.NewFeatures.IOS_CLASSIC_FLY)
            override fun canFreeFlight() = p.flight?.support() != null
            override fun flying() = p.flight?.state?.let { it != 0 } == true
            override fun toggleFlight(done: (com.pokedaisy.app.companion.data.FlyResult?) -> Unit) {
                p.flight?.toggle { result, notOnFoot ->
                    if (notOnFoot) screen?.showQuickNotice(tr("You can only take off from land."))
                    else done(result?.takeUnless { it == com.pokedaisy.app.companion.data.FlyResult.OK })
                }
            }
        }
        val partyActions = com.pokedaisy.app.companion.FieldPartyActions(
            sharedItems, currentSession, { telemetry.snapshot.value }, telemetry::knownPartyReorderConfig,
            { p.fieldState }, { result -> onMain { result(); if (live()) sample() } },
        )
        val tradeSupport = com.pokedaisy.app.companion.FieldTradeSupport(PkApiCore::read)
        val trades = com.pokedaisy.app.companion.FieldTradeEvolution(
            partyActions, sharedItems,
            { if (live()) tradeSupport.get(telemetry.snapshot.value, code, revision) else null },
            { settings?.tradeEvolutions == true }, { p.onField },
            { onMain { if (screen?.state?.side?.windowOpen == true) screen?.state?.hide() } },
        )
        evolution = trades
        val quickHatchUse = com.pokedaisy.app.companion.FieldQuickHatch(
            trades, sharedItems,
            counterOff = {
                if (live()) com.pokedaisy.app.companion.data.runningQuickHatchCounterOff(telemetry.snapshot.value.game, code.orEmpty())
                else null
            },
            config = { com.pokedaisy.app.companion.data.activeNativeConfig },
            enabled = { gamePrefs.quickHatch },
            onField = { p.onField },
            handedOver = { onMain { if (screen?.state?.side?.windowOpen == true) screen?.state?.hide() } },
        ).also { quickHatch = it }
        levelUp = com.pokedaisy.app.companion.FieldLevelUpAll(
            support = readSupport,
            session = currentSession,
            snapshot = { telemetry.snapshot.value },
            onField = { p.onField },
            deliver = { result -> onMain { result(); if (live()) sample() } },
            onApplied = { ra.setLevelUpUsed(true) },
        )
        val sharedPc = com.pokedaisy.app.companion.GamePcAction(
            gameBoy = { gbFields }, gba = sharedItems,
            handedOver = { onMain { if (game === g && screen?.state?.side?.windowOpen == true) screen?.state?.hide() } },
            pcUsed = { onMain { if (game === g) FeatureTips.used(TipId.PC) } },
        )
        items = object : com.pokedaisy.app.companion.ItemUse by quickHatchUse {
            override val evolveBadge get() = com.pokedaisy.app.companion.NewFeatures.badge(com.pokedaisy.app.companion.NewFeatures.IOS_TRADE_EVOLUTION)
            override val partyBadge get() = com.pokedaisy.app.companion.NewFeatures.badge(com.pokedaisy.app.companion.NewFeatures.IOS_PARTY_STORAGE)
            override val relearnBadge get() = com.pokedaisy.app.companion.NewFeatures.badge(com.pokedaisy.app.companion.NewFeatures.IOS_MOVE_SCREENS)
            override fun useBadge(itemId: Int) = relearnBadge.takeIf { sharedItems.canTeach(itemId) }
            override val centerBadge get() = com.pokedaisy.app.companion.NewFeatures.badge(com.pokedaisy.app.companion.NewFeatures.IOS_PARTY_SERVICES)
            override val actionBadge get() = com.pokedaisy.app.companion.NewFeatures.badge(
                if (gbFields.available) com.pokedaisy.app.companion.NewFeatures.IOS_GB_FIELD_ACTIONS
                else com.pokedaisy.app.companion.NewFeatures.IOS_FIELD_ITEMS)
            override fun canUse(itemId: Int) = dsFields.isRepel(itemId) || dsFields.canUseBag(itemId) || quickHatchUse.canUse(itemId)
            override fun canGive(itemId: Int) = dsFields.canGiveBag(itemId) || quickHatchUse.canGive(itemId)
            override fun marked(itemId: Int) = dsFields.isRepel(itemId) || dsFields.canUseBag(itemId) || dsFields.canGiveBag(itemId) || quickHatchUse.marked(itemId)
            override fun picksMon(itemId: Int) = dsFields.canUseBag(itemId) || quickHatchUse.picksMon(itemId)
            override fun picksMove(itemId: Int) = dsFields.picksMove(itemId) || quickHatchUse.picksMove(itemId)
            override fun use(itemId: Int, done: (com.pokedaisy.app.companion.data.ItemUseOutcome) -> Unit) =
                if (dsFields.isRepel(itemId)) dsFields.useRepel(itemId, done) else quickHatchUse.use(itemId, done)
            override fun targets(itemId: Int, give: Boolean, done: (com.pokedaisy.app.companion.data.PartyTargets) -> Unit) =
                if (if (give) dsFields.canGiveBag(itemId) else dsFields.canUseBag(itemId)) dsFields.bagTargets(itemId, give, done)
                else quickHatchUse.targets(itemId, give, done)
            override fun useOn(itemId: Int, target: com.pokedaisy.app.companion.data.PartyTarget, moveIndex: Int, done: (com.pokedaisy.app.companion.data.ItemUseOutcome) -> Unit) =
                if (dsFields.canUseBag(itemId)) dsFields.bagOnMon(com.pokedaisy.app.companion.data.DsBag.USE, itemId, target, moveIndex, done)
                else quickHatchUse.useOn(itemId, target, moveIndex, done)
            override fun give(itemId: Int, target: com.pokedaisy.app.companion.data.PartyTarget, done: (com.pokedaisy.app.companion.data.ItemUseOutcome) -> Unit) =
                if (dsFields.canGiveBag(itemId)) dsFields.bagOnMon(com.pokedaisy.app.companion.data.DsBag.GIVE, itemId, target, 0, done)
                else quickHatchUse.give(itemId, target, done)
            override fun canTake() = dsFields.canBag() || quickHatchUse.canTake()
            override fun heldItems(done: (com.pokedaisy.app.companion.data.PartyTargets) -> Unit) =
                if (dsFields.canBag()) dsFields.heldItems(done) else quickHatchUse.heldItems(done)
            override fun take(target: com.pokedaisy.app.companion.data.PartyTarget, done: (com.pokedaisy.app.companion.data.ItemUseOutcome) -> Unit) =
                if (dsFields.canBag()) dsFields.bagOnMon(com.pokedaisy.app.companion.data.DsBag.TAKE, 0, target, 0, done)
                else quickHatchUse.take(target, done)
            override fun canTradeEvolve() = if (dsFields.canTradeEvo()) dsFields.tradeEvoActive() else quickHatchUse.canTradeEvolve()
            override fun tradeEvolveTargets(done: (Map<Long, Int>) -> Unit) =
                if (dsFields.canTradeEvo()) dsFields.tradeEvolveTargets(done) else quickHatchUse.tradeEvolveTargets(done)
            override fun tradeEvolve(slot: Int, personality: Long, done: (com.pokedaisy.app.companion.data.TradeEvoResult) -> Unit) =
                if (dsFields.canTradeEvo()) dsFields.tradeEvolve(slot, personality, done) else quickHatchUse.tradeEvolve(slot, personality, done)
            override fun canSaveGame() = companionLive() && gameSave?.available() == true
            override fun saveGame(done: (com.pokedaisy.app.companion.data.GameSaveResult) -> Unit) =
                gameSave?.save(done) ?: done(com.pokedaisy.app.companion.data.GameSaveResult.FAILED)
            override fun canPc() = dsFields.canPc() || sharedPc.available()
            override fun openPc(done: (com.pokedaisy.app.companion.data.ItemUseOutcome) -> Unit) =
                if (dsFields.canPc()) dsFields.openPc(done) else sharedPc.open(done)
        }
        val currentSettings = settings!!
        val currentCheats = p.bindCheats(
            supported = gba || nds,
            openStore = { romCrcKey.value?.let { key -> com.pokedaisy.app.cheats.CheatStore.forCrc(appFilesDir(), key) } },
            enabled = { currentSettings.cheatsEnabled },
            submit = { text ->
                fun apply() {
                    if (g.isRunning) {
                        val effective = if (currentCoop.engaged) "" else text
                        val applied = if (nds) {
                            val w = com.pokedaisy.app.cheats.DsCheats.fromText(effective)
                            PkApiCore.ndsCheats(w.words, w.lengths)
                        } else {
                            PkApiCore.applyCheats(effective)
                        }
                        if (applied >= 0) ra.setCheatsActive(applied > 0)
                        else com.pokedaisy.app.companion.data.Logs.i("cheats didn't load")
                    }
                }
                if (g.isEmuThread) apply() else g.postToEmu(::apply)
            },
            ds = nds,
            refreshOnBind = false,
        ).also { activeCheats = it }
        val currentBattle = battle!!
        g.beforeRewind = { p.cancelFieldActions(); p.battleUndo.rewound(); dsFields.cancel(); currentBattle.cancel(); g.ndsTaps.cancel() }
        val currentOptions = p.options
        var lookScanStarted = false
        var achievementsAttached = false
        g.onCoreStarted = {
            if (game === g) {
                val computedCrc = openedCrc.value
                val crc = computedCrc ?: 0L
                val key = crc.toString(16).padStart(8, '0')
                romCrcKey.value = computedCrc?.let { key }
                g.rewindEnabled = !nds && gamePrefs.rewind
                p.autoRefill.refresh()
                p.battleRetry.refresh()
                p.battleUndo.refresh()
                onMain { if (game === g) currentSettings.syncFromPrefs() }
                val blocked = com.pokedaisy.app.companion.data.BlockedGames.forCrc(key) != null
                com.pokedaisy.app.companion.CatchGames.source = if (blocked) null else IosCatchGames(romPath)
                val tables = when {
                    blocked -> 0L
                    nds -> if (com.pokedaisy.app.companion.data.WideTables.ndsKnows(code.orEmpty(), revision) || romOrigin)
                        com.pokedaisy.app.game.NDS_WIDE_TABLES else 0L
                    else -> {
                        // A game kit's EXPAND and field reads: its row beside the built-in ones, for a ROM they don't have.
                        com.pokedaisy.app.companion.kits.KitMatch.addWide(openedKit.value, crc.toInt(),
                            { PkApiCore.wideKnows(it.toLong() and 0xFFFFFFFFL) }, { PkApiCore.wideRow(it.toLong() and 0xFFFFFFFFL) },
                            { own, base, row -> PkApiCore.addWideDerived(own.toLong() and 0xFFFFFFFFL, base.toLong() and 0xFFFFFFFFL, row) },
                        )?.let { com.pokedaisy.app.companion.data.Logs.i("game kit: EXPAND row ${if (it) "set" else "refused"}") }
                        com.pokedaisy.app.companion.data.WideTables(
                            { PkApiCore.wideKnows(it.toLong() and 0xFFFFFFFFL) },
                            { PkApiCore.fieldKnows(it.toLong() and 0xFFFFFFFFL) },
                            { own, base, row -> PkApiCore.addWideDerived(own.toLong() and 0xFFFFFFFFL, base.toLong() and 0xFFFFFFFFL, row) },
                            log = { com.pokedaisy.app.companion.data.Logs.i(it) },
                        ).resolve(romPath.toPath(), key).toLongOrNull(16) ?: 0L
                    }
                }
                fieldTablesCrc = if (nds) 0L else tables
                currentSettings.cameraRomKey = key
                g.camera.level = iosPreferences.zoomLevelFor(key)
                g.setExpandedTables(tables)
                if (nds) {
                    val rates = if (blocked) IntArray(0)
                        else com.pokedaisy.app.companion.data.DsWildRates.resolve(romPath.toPath(), code.orEmpty(), isOrigin = romOrigin) ?: IntArray(0)
                    PkApiCore.ndsWildRates(rates)
                    // Boundless Black 2's own ITCM code under the PC / FLY hook, put back after each job (and over a state
                    // that holds the hook's bytes): without it the next battle's bag and party screens hung. None for every
                    // other cart.
                    val itcm = if (blocked) null else com.pokedaisy.app.companion.data.DsWildRates.itcmKeep(romPath.toPath(), code.orEmpty())
                    PkApiCore.ndsKeepItcm(com.pokedaisy.app.companion.data.BoundlessBlack2.ITCM_KEEP_ADDR, itcm?.invoke() ?: ByteArray(0))
                }
                p.start(romPath.toPath(), if (gba) code else null, crc, gba = gba, areaMapCrc = if (nds) 0L else tables, nds = nds)
                if (!blocked) {
                    val click = IosGameClickSound(g, key).also { gameClick = it }
                    steadyMusic = IosSteadyMusic(g, romPath.toPath(), key, gba, click, nds = nds).also {
                        g.onMusicPause = it::pause
                    }
                }
                ride.reset()
                if (gba && code != null && !blocked) {
                    if (!lookScanStarted) {
                        lookScanStarted = true
                        onMain { if (game === g) currentLook.load(romPath.toPath(), code, key, library = ::appearanceLibrary) }
                    }
                    if (currentLook.supported) lookRenderer.service(force = true)
                }
                if (gba) p.bindFollower(PkApiCore, appFilesDir()) { current ->
                    AppearanceAssets(appFilesDir()).prepareFollowers(
                        AppearanceAssets.file(romPath.toPath()), ::appearanceLibrary, current,
                    )
                }
                if (gba) p.bindFlight {
                    com.pokedaisy.app.companion.GameFlight(p.session, PkApiCore, gamePrefs, readSupport,
                        kind = { telemetry.snapshot.value.game }, retail = telemetry::retailRom,
                        inBattle = { telemetry.snapshot.value.inBattle }, standing = { p.settledOnField && p.fieldState and com.pokedaisy.app.companion.data.GameField.LOCKED == 0 },
                        riding = { p.riding },
                        bike = { com.pokedaisy.app.companion.data.KeyItems.firstIn(telemetry.snapshot.value.items,
                            com.pokedaisy.app.companion.data.KeyItems.BIKES) },
                        useItem = { p.registeredItems?.use(it) },
                        keeper = com.pokedaisy.app.companion.data.FlightArea.Keeper(appFilesDir(), key),
                        deliver = { action -> onMain { action() } }, tookOff = { scenic ->
                            if (!scenic && game === g) FeatureTips.used(TipId.FLY)
                            if (currentSettings.flightArea != com.pokedaisy.app.companion.FlightAreaMode.SEEN) {
                                flewAnywhere = true
                                ra.setFlightAnywhere(true)
                            }
                            if (screen?.state?.side?.windowOpen == true) screen?.state?.hide()
                        }, turned = { screen?.showQuickNotice(tr("You haven't been there yet.")) },
                        askStyle = { com.pokedaisy.app.companion.ui.FlyStyleAsk.showing = true })
                }
                if (gba || gameBoy) {
                    currentOptions.start(romPath.toPath(),
                        configureWild = { addr, wasOff -> if (gba) g.runOnEmu { PkApiCore.configureWild(addr, wasOff) } == true else false },
                        ready = { currentOptions.settingsChanged(currentSettings) },
                        gameBoy = gameBoy, wildHeld = p.fieldReadable,
                        kit = { openedKit.value?.takeIf { it.config != null }?.features })
                } else if (nds && !blocked) {
                    val hack = com.pokedaisy.app.companion.data.DsWildRates.expShareUnproven(romPath.toPath(), code.orEmpty(), revision)
                    val boundless = if (code == com.pokedaisy.app.companion.data.BoundlessBlack2.CODE) {
                        com.pokedaisy.app.companion.data.BoundlessBlack2.buildOf(romPath.toPath())
                    } else null
                    val exp = com.pokedaisy.app.companion.data.ExpShare.dsFind(code.orEmpty(), revision, hack = hack, boundless = boundless)
                    currentOptions.setExpFound(exp)
                    currentOptions.settingsChanged(currentSettings)
                    syncDsOptions()
                }
                if (gba || nds) currentCheats.start()
                g.withState { resume.restore() }
                if (nds) syncDsOptions()
                if (gba && IosCoopHost.enabled) currentCoop.start(code, revision) { currentCheats.hasEnabledCheats }
                ra.setShinyOddsActive(p.shiny?.active == true)
                ra.setExpShareActive(currentOptions.expShareActive)
                ra.setAlwaysCatchActive(currentOptions.alwaysCatchActive)
                ra.setMirageIslandActive(currentOptions.mirageIslandActive)
                ra.setFlightAnywhere(false)
                achievementsAttached = true
                IosAchievements.attach(romPath.toPath(), restoredProgress, track = !blocked)
                restoredProgress = null
            }
        }
        g.beforeCoreStop = {
            currentWildPin?.resetCoreState()
            if (nds) steadyMusic?.invalidateDsOnEmuThread()
            if (achievementsAttached) IosAchievements.unload()
        }
        g.afterCoreStop = {
            if (openedKit.value != null) IosGameKits.gameSettled()
            if (nds) DsGpuBootGuard.clear()
            if (achievementsAttached) {
                achievementsAttached = false
                IosAchievements.detach()
            }
        }
        g.beforeStateChange = {
            currentSettings.releaseRewind()
            touch.releaseKeys()
            if (nds) PkApiCore.ndsTouch(false, 0, 0)
        }
        g.beforeStateTransaction = { p.cancelFieldActions(); dsFields.cancel(); currentBattle.cancel() }
        slots = p.bindStates { StateSlotController(files, onCore = g::withState,
            write = IosAchievements::writeState, read = {
                val ok = PkApiCore.loadState(it.toString())
                if (ok && nds) steadyMusic?.invalidateDsOnEmuThread()
                ok
            },
            allowed = { action ->
                when (action) {
                    com.pokedaisy.app.Hotkeys.Action.LOAD_STATE, com.pokedaisy.app.Hotkeys.Action.UNDO_LOAD -> !currentCoop.refuseLoad()
                    else -> !currentCoop.refuseBattle()
                }
            },
            beforeLoad = { StateFiles.backupBattery(savePath.toPath()) },
            thumbnail = { PkApiCore.stateThumbnail() },
            snapshot = stateSnapshot, loaded = { state -> stateLoaded(p, state, ra::loadProgress) },
            failed = { stateError = it },
            initialIndex = defaults.integerForKey("state_slot").toInt(),
            selected = { defaults.setInteger(it.toLong(), "state_slot") },
            // UNDO TURN loads only a turn whose save is the file's: the state never writes an older save back.
            matchesSave = { PkApiCore.stateMatchesSave(it.toString()) != 0 }) }
        val previousAfterFrame = g.afterFrame
        g.afterFrame = {
            previousAfterFrame()
            // UNDO TURN: a turn's state as its action menu opens, here between frames (never a co-op battle's). Straight to
            // the file: a full state transaction would reset the camera and the battle's input every turn.
            // A save the game is writing finishes first, as withState's transactions do.
            if (gba) p.battleUndo.service {
                !currentCoop.blocksLoad && PkApiCore.finishSave(600) < 600 && slots?.captureTurn(it, direct = true) == true
            }
            ra.onFrame(g.completedFrameWork) {
                ra.setShinyOddsActive(p.shiny?.active == true)
                ra.setExpShareActive(currentOptions.expShareActive)
                ra.setAlwaysCatchActive(currentOptions.alwaysCatchActive)
                ra.setMirageIslandActive(currentOptions.mirageIslandActive)
                if (flewAnywhere && currentSettings.flightArea == com.pokedaisy.app.companion.FlightAreaMode.SEEN) {
                    flewAnywhere = false
                    ra.setFlightAnywhere(false)
                }
            }
        }
        prefetchArt(romPath, romPlatform)
        val emuDispatcher = object : kotlinx.coroutines.CoroutineDispatcher() {
            override fun dispatch(context: kotlin.coroutines.CoroutineContext, block: kotlinx.coroutines.Runnable) {
                g.postToEmu { block.run() }
            }
        }
        p.startSampling(
            gameBoy = gameBoy,
            nds = nds,
            game = emuDispatcher,
            deliver = kotlinx.coroutines.Dispatchers.Main,
            current = { game === g && g.isRunning }, after = {
                playClock.tick(g.playingForward)
                currentOptions.settingsChanged(currentSettings)
                syncDsOptions()
                p.flight?.sync()
                p.battleRetry.observe(it, live() && !currentCoop.blocksLoad) { slots?.captureRetry() == true }
                if (live() || (companionLive() && dsFields.canRepel())) {
                    val steps = it.repelSteps ?: sharedItems.repelVar?.let { varId ->
                        it.progress?.variable(varId)?.let(sharedItems::repelSteps)
                    } ?: 0
                    p.autoRefill.observe(it, steps, prepare = { (item, added) ->
                        dsFields.prepareAutoRefill(item, added)
                            ?: readSupport()?.takeIf { fields -> fields.canUse(item) }?.let { fields ->
                                { calls, busy -> com.pokedaisy.app.companion.data.refillRepel(fields.fns, item, busy, calls) }
                            }
                    }, read = com.pokedaisy.app.companion.liveRepelSteps(sharedItems)) { item ->
                        onMain {
                            if (companionLive()) {
                                screen?.showItemNotice(item, tr("Another {0} went on", com.pokedaisy.app.companion.data.itemName(item)))
                                sample()
                            }
                        }
                    }
                }
                currentWildPin?.observeSnapshot(it)
                if (it.blocked == null) currentLook.observe(it) else currentLook.close()
                if (it.blocked != null) {
                    if (g.wideSupported) g.setExpandedTables(0)
                    syncDsOptions()
                }
            }, onShinyFound = { alert ->
                if (companionLive()) {
                    p.actions?.stopFastForward() ?: currentSettings.setFfToggled(false)
                    touch.releaseKeys()
                    g.releaseManualInput()
                    IosTouchPreferences.feel(IosTouchPreferences.style.vibration)
                    screen?.showItemNotice(0, alert.message(), com.pokedaisy.app.companion.GameShinyAlert.NOTICE_MILLIS)
                }
            }, onUncaughtFound = { alert ->
                // The line alone: only a shiny stops the game.
                if (companionLive()) screen?.showItemNotice(0, alert.message(), com.pokedaisy.app.companion.GameUncaughtAlert.NOTICE_MILLIS)
            }, onNuzlockeNotices = { notices ->
                if (companionLive()) screen?.showItemNotice(0, notices.joinToString("\n"),
                    com.pokedaisy.app.companion.Nuzlocke.NOTICE_MILLIS, ok = false)
            })
        return g
    }

    /** Full-window shared library, setup and application settings. */
    fun libraryViewController(failed: String?, onPlay: (String) -> Unit): UIViewController {
        start()
        return IosLibraryHost(touch, onPlay, failed).controller()
    }

    private fun finishClose() {
        if (prepareClose()) onCloseRequested()
    }

    /** A game file opened from Files (RootView's onOpenURL), copied into the library: its path, null if it isn't one. */
    fun keepOpenedGame(url: platform.Foundation.NSURL): String? = RomPicker.keepOpened(url)

    /** It's about to play: RECENT has it, as a game picked in the list. */
    fun recordOpenedGame(romPath: String) = iosPreferences.recordRomPlayed(romPath.substringAfterLast('/'))

    /** Leaves the running game for one opened from Files, as CLOSE GAME does. False when it has to stay. */
    fun closeForOpenedGame(): Boolean = prepareClose().also { if (it) onCloseRequested() }

    val cantOpenText: String get() = tr("PokeDaisy can't open this kind of file")

    private fun prepareClose(): Boolean {
        if (game?.pause() != false) return true
        // A background capture may fail too, but an explicit close can keep the running moment available.
        game?.resume()
        return false
    }

    private fun resumeFailed() {
        stateError = tr("Couldn't update resume data. Keep an in-game save too.")
        platform.Foundation.NSLog("PokeDaisy: couldn't update resume data")
    }

    @Volatile private var playerLook: PlayerLookSession? = null
    @Volatile private var coopGame: IosCoopGame? = null
    @Volatile private var steadyMusic: IosSteadyMusic? = null
    @Volatile private var gameClick: IosGameClickSound? = null

    private fun playGameClick() {
        if (settings?.clickSound == true) gameClick?.play()
    }

    /** Writes the running game's save and closes it; the companion goes back to waiting. */
    fun closeGame() {
        com.pokedaisy.app.Hotkeys.dsActive = { false }
        com.pokedaisy.app.companion.ui.HudEditor.close()
        FeatureTips.endGame()
        stateError = null
        healShow = null
        itemToastReset = 0
        activeRomPath = null
        com.pokedaisy.app.companion.CatchGames.source = null
        activeGamePrefs = iosPreferences
        game?.pause()
        steadyMusic?.close()
        steadyMusic = null
        gameClick?.close()
        gameClick = null
        coopGame?.close()
        coopGame = null
        playerLook?.close()
        playerLook = null
        playback?.quiesce()
        com.pokedaisy.app.companion.data.HmFree.dsActive = false
        wildPin?.close()
        wildPin = null
        levelUp?.close()
        levelUp = null
        quickHatch = null
        dsFieldActions?.cancel()
        dsFieldActions = null
        items = null
        fly = null
        flash = null
        evolution = null
        playback?.close()
        playback = null
        com.pokedaisy.app.companion.LivePosition.clear()
        battle = null
        companionBattleInput = null
        screen?.close()
        screen = null
        touch.close()
        game?.close()
        game = null
        slots = null
        settings = null
        telemetry.reset()
    }

    /** The party art, region maps and card pieces the screens draw, rebuilt from the player's ROM the first time it
     * runs (as the Android app does on launch; RomArt / Gen1Art / Gen2Art / NdsArt scan in the background). */
    private fun prefetchArt(romPath: String, platform: IosRomPlatform) {
        val files = appFilesDir()
        val rom = romPath.toPath()
        when (platform) {
            IosRomPlatform.GBA -> RomArt.prefetch(files, "${rom.name}-${FileSystem.SYSTEM.metadataOrNull(rom)?.size ?: 0}", rom)
            IosRomPlatform.GB -> {
                Gen1Art.prefetch(files, rom)
                Gen2Art.prefetch(files, rom)
            }
            IosRomPlatform.NDS -> {
                NdsArt.prefetch(files, rom)
                com.pokedaisy.app.companion.data.ConquestArt.prefetch(files, rom)   // Pokemon Conquest's alone: any other cart is left at once
            }
        }
    }

    private fun sample() { playback?.sample() }
}
