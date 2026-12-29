package com.pokedaisy.app.ios

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.offset
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import com.pokedaisy.app.CompanionShaders
import com.pokedaisy.app.DsTouchPane
import com.pokedaisy.app.companion.DsArrangement
import com.pokedaisy.app.companion.DsBox
import com.pokedaisy.app.companion.DsLayout
import com.pokedaisy.app.companion.DsLayouts
import com.pokedaisy.app.companion.GameAspect
import com.pokedaisy.app.companion.TouchStage
import com.pokedaisy.app.companion.data.GameField
import com.pokedaisy.app.companion.i18n.tr
import com.pokedaisy.app.companion.ui.*
import com.pokedaisy.app.companion.ui.theme.CustomLook
import com.pokedaisy.app.core.PkApiCore
import com.pokedaisy.app.game.GameViewController
import com.pokedaisy.app.game.IosNdsBottomBuffer
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import platform.darwin.DISPATCH_TIME_NOW
import platform.darwin.NSEC_PER_MSEC
import platform.darwin.dispatch_after
import platform.darwin.dispatch_get_main_queue
import platform.darwin.dispatch_time
import kotlin.math.roundToInt
import kotlin.time.DurationUnit
import kotlin.time.TimeSource

/** Pure, testable landscape DS stage arrangement matching Android `PokeDaisyActivity.syncDsStage`. */
internal data class DsStagePlan(
    val stageOn: Boolean,
    val chosen: DsLayout,
    val effectiveLayout: DsLayout,
    val fill: Boolean,
    val floats: Boolean,
    val pip: Boolean,
    val cornerTaken: Boolean,
    val arrangement: DsArrangement?,
    val topRect: Rect?,
    val hudClear: Float,
    val modalRect: Rect?,
    /** The empty corner over LARGE + SMALL's touch screen, for the HUD ([DsArrangement.room]). */
    val room: Rect? = null,
) {
    /** The touch screen, as [topRect] is placed. */
    val touchRect: Rect? get() {
        val top = topRect ?: return null
        val a = arrangement ?: return null
        val strip = top.top - a.top.top
        return a.touch?.let { Rect(it.left.toFloat(), it.top + strip, it.right.toFloat(), it.bottom + strip) }
    }

    /** Both screens together, as the top screen's rect: what SIDE BARS leaves free. */
    val contentRect: Rect? get() {
        val top = topRect ?: return null
        val a = arrangement ?: return top
        val touch = a.touch ?: return top
        val strip = top.top - a.top.top
        return Rect(minOf(top.left, touch.left.toFloat()), minOf(top.top, touch.top + strip),
            maxOf(top.right, touch.right.toFloat()), maxOf(top.bottom, touch.bottom + strip))
    }
}

/** Computes landscape DS layout geometry and flags for any container size (iPhone, iPad, Split View, Stage Manager). */
internal fun computeDsStagePlan(
    nds: Boolean,
    upright: Boolean,
    savedLayout: DsLayout,
    followed: Boolean,
    menuUp: Boolean,
    wideScene: Boolean,
    aspect: GameAspect,
    width: Int,
    height: Int,
    topStripHeight: Int,
    pipFramePx: Int,
    topAligned: Boolean = false,
    touchBeside: Boolean = false,
): DsStagePlan {
    val stageOn = nds && !upright
    val chosen = savedLayout.forGame(followed)
    val effectiveLayout = chosen.shown(menuUp, touchBeside)
    val fill = stageOn && aspect != GameAspect.ORIGINAL && (wideScene || aspect == GameAspect.STRETCH)
    val floats = stageOn && effectiveLayout.floats
    val pip = stageOn && effectiveLayout == DsLayout.PICTURE_IN_PICTURE
    val cornerTaken = stageOn && (effectiveLayout == DsLayout.LARGE_SMALL || effectiveLayout == DsLayout.PICTURE_IN_PICTURE)
    if (!stageOn || width <= 0 || height <= 0) {
        return DsStagePlan(
            stageOn = stageOn,
            chosen = chosen,
            effectiveLayout = effectiveLayout,
            fill = fill,
            floats = floats,
            pip = pip,
            cornerTaken = cornerTaken,
            arrangement = null,
            topRect = null,
            hudClear = 0f,
            modalRect = null,
        )
    }
    val strip = topStripHeight.coerceIn(0, height)
    val bodyH = (height - strip).coerceAtLeast(0)
    val rawArrangement = DsLayouts.arrange(effectiveLayout, width, bodyH, fill)
    val arrangement = if (topAligned && effectiveLayout == DsLayout.ONE_SCREEN && rawArrangement.touch == null) {
        val g = rawArrangement.top
        rawArrangement.copy(top = DsBox(g.left, 0, g.right, g.height))
    } else rawArrangement
    val g = arrangement.top
    val topRect = Rect(
        g.left.toFloat(),
        (g.top + strip).toFloat(),
        g.right.toFloat(),
        (g.bottom + strip).toFloat(),
    )
    val touch = arrangement.touch
    val frame = if (pip) pipFramePx else 0
    val hudClear = if (touch != null && g.height > 0 &&
        touch.left < g.right && touch.right > g.left && touch.top < g.bottom && touch.bottom > g.top
    ) {
        ((g.bottom - touch.top + frame * 3).toFloat() / g.height).coerceIn(0f, 1f)
    } else 0f
    val modalRect = if (menuUp) {
        val side = DsLayouts.arrange(DsLayout.SIDE_BY_SIDE, width, bodyH, fill = false)
        val t = side.top
        val b = side.touch ?: t
        Rect(
            t.left.toFloat(),
            (minOf(t.top, b.top) + strip).toFloat(),
            b.right.toFloat(),
            (maxOf(t.bottom, b.bottom) + strip).toFloat(),
        )
    } else null
    return DsStagePlan(
        stageOn = true,
        chosen = chosen,
        effectiveLayout = effectiveLayout,
        fill = fill,
        floats = floats,
        pip = pip,
        cornerTaken = cornerTaken,
        arrangement = arrangement,
        topRect = topRect,
        hudClear = hudClear,
        modalRect = modalRect,
        room = arrangement.room?.let { Rect(it.left.toFloat(), it.top.toFloat(), it.right.toFloat(), (it.bottom + strip).toFloat()) },
    )
}

/** Computes the next DS layout for the `DS LAYOUT` hotkey, skipping `ONE_SCREEN` when rules aren't followed. */
internal fun nextDsLayoutFor(current: DsLayout, followed: Boolean): DsLayout {
    val all = DsLayout.entries.filter { followed || it != DsLayout.ONE_SCREEN }
    val now = current.forGame(followed)
    val idx = all.indexOf(now).takeIf { it >= 0 } ?: 0
    return all[(idx + 1).mod(all.size)]
}

/** iOS storage, controller and input-ownership adapter. Screen assembly and every panel gesture are shared. */
internal class IosGameScreen(
    private val game: GameViewController?,
    private val touch: IosTouchControls,
    private val gameBoy: Boolean,
    private val nds: Boolean = false,
    private val romCode: String = "",
    private val prefs: com.pokedaisy.app.Prefs = iosPreferences,
) {
    private val repeatClock = TimeSource.Monotonic.markNow()
    private fun menuTime() = repeatClock.elapsedNow().toDouble(DurationUnit.SECONDS)
    val back = CompanionBack()
    private val overlayBack = CompanionBack()
    private val overlayKeys = CompanionKeys()
    enum class Overlay { FIELD_HUD, BATTLE, BATTLE_RETRY, COOP, CUSTOMIZE }
    var customizeWizard by mutableStateOf<CustomizeWizard?>(null)
        private set
    val customizeBack = CompanionBack()
    val customizeOverlays = OverlayStack()

    fun openCustomize(targetPrefs: com.pokedaisy.app.Prefs = prefs) {
        if (closed || customizeWizard != null) return
        quickMenu.close()
        if (state.side.windowOpen) state.hide()
        touch.releaseKeys()
        game?.uiPaused = true
        val wizard = CustomizeWizard(WizardStep.forPlace(inGame = true), targetPrefs, inGame = true)
        customizeWizard = wizard
        CustomizeLive.begin(wizard)
        captureOverlay(Overlay.CUSTOMIZE, true)
    }

    fun closeCustomize(keep: Boolean = true) {
        val wizard = customizeWizard ?: return
        customizeWizard = null
        if (keep) wizard.keep()
        CustomizeLive.end()
        captureOverlay(Overlay.CUSTOMIZE, false)
        game?.uiPaused = false
        touch.releaseKeys()
    }
    var coopKey: (MenuKey) -> Boolean = { false }
    private var coopTouchKeys = 0
    private val capturedOverlays = mutableSetOf<Overlay>()
    private val overlayCaptured get() = capturedOverlays.isNotEmpty()
    val tipBlocked get() = quickMenu.open || state.side.windowOpen || overlayCaptured || rewindUnavailable ||
        quickNotice != null || game?.keyCapture?.active == true || game?.keyboardInputCaptured == true || dsWindowUp
    private var closed = false
    fun captureOverlay(owner: Overlay, on: Boolean) {
        if (closed) return
        val changed = if (on) capturedOverlays.add(owner) else capturedOverlays.remove(owner)
        if (changed) {
            if (owner == Overlay.COOP) {
                coopTouchKeys = 0
                if (on) quickMenu.close()
            }
            captureButtons()
            syncInputCapture()
        }
    }

    private fun coopTouch(buttons: Int): Boolean {
        if (Overlay.COOP !in capturedOverlays) return false
        val pressed = buttons and coopTouchKeys.inv()
        coopTouchKeys = buttons
        BUTTONS.firstOrNull { (bit, _) -> pressed and bit != 0 }?.let { (_, key) -> coopKey(key) }
        return true
    }

    val keys = CompanionKeys()
    private val textInputFocus = TextInputFocus { game?.keyboardInputCaptured = it }
    private var releaseFocus: () -> Unit = {}
    private var previousButtons = 0
    private var menuSuppressed = 0
    private var nextRepeat = 0.0
    private var portraitGripHeight = 0
    private var gameStatusBarHeight by mutableIntStateOf(0)
    private var density = 1f
    private var pictureAspect by mutableStateOf(prefs.gameAspect)
    private val gameOverlays = GameOverlays(IosOverlays.store).apply { key = prefs.overlay }
    private var expandedSupported by mutableStateOf(game?.wideSupported == true)
    val expanded get() = pictureAspect == GameAspect.WIDE && expandedSupported
    private var avoidNotch by mutableStateOf(prefs.avoidNotch)
    /** The screen has a notch or a Dynamic Island (an iPad's and a home-button iPhone's status bar is lower). */
    var hasNotch by mutableStateOf(false)
        private set
    /** How far the game's picture runs past the stage, which keeps to the safe area, now. */
    var bleed by mutableStateOf(ScreenBleed.NONE)
        private set
    private val stretched get() = pictureAspect == GameAspect.STRETCH
    private var companionShaders by mutableStateOf(readCompanionShaders())
    private var gameShaders by mutableStateOf(readGameShaders())
    private var companionCell by mutableStateOf(0f)

    // --- DS layout, floating window, transition hold & battle strip state ---
    val dsShots = IosDsShots { game?.captureTopFrameSnapshot() }
    val dsBattleMenu = DsBattleMenuState()
    var dsLayout by mutableStateOf(prefs.dsLayout)
        private set
    /** TOUCH SCREEN BORDER ([com.pokedaisy.app.Prefs.dsBorder]). */
    var dsBorder by mutableStateOf(prefs.dsBorder)
        private set
    var dsWindowManual by mutableStateOf(false)
    private var dsMenuUp by mutableStateOf(false)
    private var dsMenuApp by mutableStateOf(false)
    private var dsBeside by mutableStateOf(false)
    private var dsWide by mutableStateOf(true)
    private var dsTouchWanted by mutableStateOf(false)
    private var dsTouchBlank by mutableStateOf(false)
    private var dsDark by mutableStateOf(false)
    private var dsHolding by mutableStateOf(false)
    private var dsWindowOpen by mutableStateOf(false)
    var dsHudClear by mutableStateOf(0f)
        private set
    private var dsTopRect by mutableStateOf<Rect?>(null)
    private var dsRoomRect by mutableStateOf<Rect?>(null)
    private var dsTouchRect by mutableStateOf<Rect?>(null)
    /** The DS layout's touch screen, which no part of the HUD in the bar covers. */
    val dsTouch: Rect? get() = dsTouchRect?.takeIf { dsStageOn }
    /** The corner the HUD may take beside a DS game, only with no touch controls over it. */
    val dsRoom: Rect? get() = dsRoomRect?.takeIf { dsStageOn && !IosTouchPreferences.visible }
    var isSettledOnField: () -> Boolean = { false }
    var isInBattle: () -> Boolean = { false }

    val dsStageOn: Boolean get() = nds && !portrait
    // Pokemon Conquest is played on the lower screen, which Android makes the main picture (pk_nds_main_first) and iOS doesn't
    // yet: both screens stay up, never ONE SCREEN's upper one alone.
    val dsFollowed: Boolean get() = romCode !in com.pokedaisy.app.companion.data.Conquest.CODES &&
        (DsLayout.followed(romCode) || com.pokedaisy.app.companion.data.originHeartGold)
    val dsChosenLayout: DsLayout get() = dsLayout.forGame(dsFollowed)
    val dsEffectiveLayout: DsLayout get() = dsChosenLayout.shown(dsMenuUp, dsBeside)
    val dsFloats: Boolean get() = dsStageOn && dsEffectiveLayout.floats
    val dsPip: Boolean get() = dsStageOn && dsEffectiveLayout == DsLayout.PICTURE_IN_PICTURE
    private val dsEffectiveAspect: GameAspect get() =
        if (pictureAspect == GameAspect.WIDE && !expandedSupported) GameAspect.ORIGINAL else pictureAspect
    val dsFill: Boolean get() = dsStageOn && dsEffectiveAspect != GameAspect.ORIGINAL && (dsWide || dsEffectiveAspect == GameAspect.STRETCH)
    val dsCornerTaken: Boolean get() = dsStageOn && (dsEffectiveLayout == DsLayout.LARGE_SMALL || dsEffectiveLayout == DsLayout.PICTURE_IN_PICTURE)
    val dsWindowUp: Boolean get() = dsFloats && (dsTouchWanted || dsWindowManual)

    fun dsTopPictureFrame(): Rect? = dsTopRect ?: coreInGame()

    private fun releaseNdsTouch() {
        game?.ndsTouch(false, 0, 0) ?: PkApiCore.ndsTouch(false, 0, 0)
    }

    fun refreshDsLayout() {
        dsLayout = prefs.dsLayout
        dsBorder = prefs.dsBorder
        if (!dsFloats) dsWindowManual = false
        syncDsGameFlags()
        if (nds) releaseNdsTouch()
    }

    fun nextDsLayout() {
        if (!dsStageOn) return
        val next = nextDsLayoutFor(dsLayout, dsFollowed)
        prefs.dsLayout = next
        refreshDsLayout()
        showItemNotice(0, tr("DS LAYOUT") + ": " + tr(next.label), millis = DS_LAYOUT_NOTICE_MILLIS)
    }

    fun toggleDsTouch() {
        if (!dsFloats) return
        dsWindowManual = !dsWindowManual
        if (!dsWindowManual) releaseNdsTouch()
    }

    fun dismissDsTouch() {
        if (dsWindowManual) {
            dsWindowManual = false
            releaseNdsTouch()
            return
        }
        if (isInBattle()) return
        val currentGame = game ?: return
        currentGame.setPress(PkApiCore.KEY_B)
        dispatch_after(
            dispatch_time(DISPATCH_TIME_NOW, DS_B_PRESS_MS * NSEC_PER_MSEC.toLong()),
            dispatch_get_main_queue(),
        ) {
            if (!closed && game === currentGame) currentGame.setPress(0)
        }
    }

    private fun syncDsGameFlags() {
        val g = game ?: return
        if (!nds) return
        g.dsKeepStartMenu = dsStageOn && dsChosenLayout.floats
        g.dsQuickLoads = dsStageOn
    }

    // --- DS battle menu controller & touch routing (conflict-free with hotkeys & modals) ---
    private var dsBattleCaptured = false
    private var dsBattlePrevious = 0
    private var dsBattleSuppressed = 0
    private var dsBattleNextRepeat = 0.0
    private var dsBattleTouchPrevious = 0

    fun syncDsBattleCapture(active: Boolean) {
        val shouldCapture = !closed && dsStageOn && active && !modalInputCaptured &&
            game?.keyCapture?.active != true && game?.uiPaused != true
        if (shouldCapture == dsBattleCaptured) return
        dsBattleCaptured = shouldCapture
        if (shouldCapture) {
            dsBattleSuppressed = (game?.controllerButtons ?: 0) and DS_BATTLE_BUTTONS
            dsBattlePrevious = 0
            dsBattleNextRepeat = menuTime() + 0.35
            dsBattleTouchPrevious = 0
        } else {
            dsBattleSuppressed = 0
            dsBattlePrevious = 0
            dsBattleTouchPrevious = 0
        }
        game?.dsBattleMenuCaptured = shouldCapture
    }

    /**
     * Keeps [syncDsBattleCapture] in step with the strip: called from the DS battle overlay's composition, so the
     * strip coming up (its [DsBattleMenuState.mode]), a modal closing or the phone turning hand the buttons over again.
     * A SideEffect alone read them outside the composition and missed those changes: the strip showed with its cursor
     * on FIGHT and the D-pad never reached it.
     */
    @Composable
    fun DsBattleCaptureSync() {
        val up = dsBattleMenu.mode != 0
        val modal = modalInputCaptured
        val upright = portrait
        LaunchedEffect(up, modal, upright) {
            syncDsBattleCapture(up)
            // The game paused, a key being bound or the stage not on yet aren't Compose state: a strip that came up while
            // one of them held never got the buttons until a modal opened and closed (Discord, HeartGold on an iPhone,
            // ONE SCREEN: the D-pad moved nothing until the companion was opened). Asked again until it has them.
            while (up && !dsBattleCaptured) {
                delay(250)
                syncDsBattleCapture(true)
            }
        }
    }

    /** Clears hidden DS battle strip ownership, mode, tab elevation, and touch cover (e.g. on portrait rotation or dispose). */
    fun clearDsBattleOverlayState() {
        dsBattleMenu.mode = 0
        syncDsBattleCapture(false)
        state.tabRaised = dsCornerTaken
        touch.coverInWindow(null)
    }

    internal fun handleDsBattleButtons(buttons: Int) {
        if (!dsBattleCaptured || dsBattleMenu.mode == 0) return
        val masked = buttons and DS_BATTLE_BUTTONS
        dsBattleSuppressed = dsBattleSuppressed and masked
        val current = masked and dsBattleSuppressed.inv()
        val pressed = current and dsBattlePrevious.inv()
        val now = menuTime()
        val repeated = if (now >= dsBattleNextRepeat) current and DIRECTIONS else 0
        if (pressed != 0) dsBattleNextRepeat = now + 0.35 else if (repeated != 0) dsBattleNextRepeat = now + 0.1
        dsBattlePrevious = current
        for ((bit, key) in DS_BATTLE_KEY_MAP) {
            if (dsBattleMenu.mode == 0) break
            if (pressed and bit != 0 || repeated and bit != 0) {
                dsBattleMenu.key(key)
                if (pressed and bit != 0 && (key == MenuKey.A || key == MenuKey.B)) break
            }
        }
    }

    private fun handleDsBattleTouchKeys(buttons: Int): Boolean {
        if (!dsBattleCaptured || dsBattleMenu.mode == 0) {
            dsBattleTouchPrevious = 0
            return false
        }
        val battleBits = buttons and DS_BATTLE_BUTTONS
        val otherBits = buttons and DS_BATTLE_BUTTONS.inv()
        if (battleBits == 0 && dsBattleTouchPrevious == 0) return false
        val pressed = battleBits and dsBattleTouchPrevious.inv()
        dsBattleTouchPrevious = battleBits
        DS_BATTLE_KEY_MAP.firstOrNull { (bit, _) -> pressed and bit != 0 }?.let { (_, key) ->
            dsBattleMenu.key(key)
        }
        game?.takeUnless { it.uiPaused }?.let { it.touchKeys = otherBits; it.touchTurbo = 0 }
        return true
    }

    private fun readCompanionShaders() = CompanionShaders.settings(
        prefs.gbaColors, prefs.screenFilter, prefs.gridStrength, prefs.companionShaders)
    private fun readGameShaders() = CompanionShaders.settings(
        prefs.gbaColors, prefs.screenFilter, prefs.gridStrength, true)
    fun refreshPicture() {
        companionShaders = readCompanionShaders()
        gameShaders = readGameShaders()
        avoidNotch = prefs.avoidNotch
        pictureAspect = prefs.gameAspect
        gameOverlays.key = prefs.overlay
        expandedSupported = game?.wideSupported == true
        game?.expanded = expanded
        game?.stretch = if (nds) (dsStageOn && dsFill && pictureAspect == GameAspect.STRETCH && dsEffectiveLayout.floats) else stretched
        game?.pictureEffects = com.pokedaisy.app.companion.MetalScreenEffects.picture(prefs.screenFilter, prefs.gridStrength, prefs.gbaColors, prefs.unlitScreen)
            .copy(smoothing = IosSmoothing.program(prefs.smoothing))
        game?.camera?.let {
            it.lookAround = prefs.lookAround
            it.autoZoomText = prefs.expandZoomText
            it.autoZoomMenu = prefs.expandZoomMenu
            it.autoZoomBattle = prefs.expandZoomBattle
            it.autoZoomOther = prefs.expandZoomOther
        }
    }
    private val aspect = if (nds) DsLayouts.ASPECT else if (gameBoy) 160f / 144 else 1.5f
    private var frames by mutableStateOf<GameScreenFrames?>(null)
    private var modalInputCaptured by mutableStateOf(false)
    internal val stylusEnabled: Boolean
        get() = !modalInputCaptured && game?.keyCapture?.active != true && game?.uiPaused != true
    private var rewindUnavailable by mutableStateOf(false)
    private var itemNotice by mutableStateOf<ItemNotice?>(null)
    private var itemNoticeMillis = ITEM_NOTICE_MILLIS
    private var quickNotice by mutableStateOf<String?>(null)
    val quickMenu = QuickMenuState().also { it.onClose = ::syncInputCapture; it.onAimMove = IosTouchPreferences::tick }
    var canOpenQuickMenu: () -> Boolean = { false }
    fun showItemNotice(item: Int, message: String, millis: Long = ITEM_NOTICE_MILLIS, ok: Boolean = true) {
        com.pokedaisy.app.diag.Trail.note { "message: $message" }
        itemNoticeMillis = millis
        itemNotice = ItemNotice(item, message, ok)
    }
    fun showQuickNotice(message: String) {
        captureButtons()
        quickNotice = message
        syncInputCapture()
    }
    private fun captureButtons() {
        menuSuppressed = game?.controllerButtons ?: 0
        previousButtons = 0
        nextRepeat = menuTime() + .35
    }
    private fun syncInputCapture() {
        val captured = !closed && (quickMenu.open || state.side.windowOpen || overlayCaptured || rewindUnavailable || quickNotice != null)
        modalInputCaptured = captured
        game?.overlayMenuInputCaptured = !closed && overlayCaptured
        game?.quickMenuInputCaptured = !closed && quickMenu.open
        game?.companionInputCaptured = captured
        if (captured) syncDsBattleCapture(false)
        if (nds && captured) releaseNdsTouch()
        touch.releaseKeys()
    }
    fun triggerQuickMenu(pressed: Boolean) {
        if (!pressed) return
        if (!quickMenu.open && (!canOpenQuickMenu() || state.side.windowOpen || rewindUnavailable ||
                quickNotice != null || game?.keyCapture?.active == true || game?.keyboardInputCaptured == true ||
                game?.uiPaused == true)) return
        quickMenu.trigger(true)
        if (quickMenu.open) {
            com.pokedaisy.app.companion.FeatureTips.used(com.pokedaisy.app.companion.TipId.QUICK_MENU)
            quickMenu.labels = prefs.quickMenuLabels
            quickMenu.ring = prefs.quickMenuStyle == com.pokedaisy.app.companion.QuickMenuStyle.RING
            captureButtons()
            syncInputCapture()
        }
    }
    fun showRewindUnavailable() {
        quickMenu.close()
        captureButtons()
        rewindUnavailable = true
        syncInputCapture()
    }
    val state: GameScreenState = GameScreenState(prefs,
        windowChanged = { on ->
            if (on) quickMenu.close()
            captureButtons()
            syncInputCapture()
        },
        companionHidden = { releaseFocus() },
    )
    val portrait get() = state.portrait.enabled
    private var foldRevision by mutableIntStateOf(0)
    private var lastTouchUpright = false
    private var lastGameTopAligned = false
    fun refreshFold() { foldRevision++ }
    var window: Boolean
        get() = state.side.window
        set(on) { prefs.companionWindow = on; state.setSide(state.side.copy(window = on)) }

    init {
        if (nds) {
            state.setPortrait(state.portrait.copy(ratio = prefs.portraitDsRatio, canHide = false))
        }
        game?.onPictureChanged = ::refreshPicture
        game?.onGamePixel = { companionCell = CompanionShaders.cellSize(it, density) }
        refreshPicture()
        game?.onCompanionButtons = ::controllerInput
        game?.onCompanionAim = quickMenu::aim
        game?.onDsBattleButtons = ::handleDsBattleButtons
        touch.quickMenu = quickMenu
        touch.triggerQuickMenu = ::triggerQuickMenu
        touch.coopGameKeys = ::coopTouch
        touch.dsBattleKeys = ::handleDsBattleTouchKeys
        touch.previewStage = ::previewStage
        touch.beforeEdit = { quickMenu.close(); if (state.side.windowOpen) state.hide() }
    }

    private fun dsClearAcross(left: Float, right: Float): Pair<Int, Int> {
        val f = frames ?: return 0 to 0
        val dx = f.game.left - f.controls.left
        val (top, bottom) = touch.clearAcross(left + dx, right + dx)
        // From the game's own edges, which run past the controls' on an iPhone sideways.
        return (if (top > 0) top + (f.controls.top - f.game.top).roundToInt().coerceAtLeast(0) else 0) to
            (if (bottom > 0) bottom + (f.game.bottom - f.controls.bottom).roundToInt().coerceAtLeast(0) else 0)
    }

    @Composable
    fun Content(
        gameContent: @Composable () -> Unit,
        companion: @Composable () -> Unit,
        gameOverlay: @Composable () -> Unit = {},
        dsBattleOverlay: @Composable () -> Unit = {},
        statusBar: (@Composable () -> Unit)? = null,
    ) {
        val focus = LocalFocusManager.current
        DisposableEffect(focus) {
            releaseFocus = { focus.clearFocus(force = true) }
            onDispose { releaseFocus = {} }
        }
        // Collect live DS field-state flows from the emulator loop and latch them while DsTransitionHold is active.
        val idleFalse = remember { MutableStateFlow(false) }
        val idleTrue = remember { MutableStateFlow(true) }
        val wantedLive by (game?.dsTouchWanted ?: idleFalse).collectAsState()
        val menuLive by (game?.dsMenuScreen ?: idleFalse).collectAsState()
        val menuAppLive by (game?.dsMenuApp ?: idleFalse).collectAsState()
        val besideLive by (game?.dsTouchBeside ?: idleFalse).collectAsState()
        val wideLive by (game?.dsWideScene ?: idleTrue).collectAsState()
        val blankLive by (game?.dsTouchBlank ?: idleFalse).collectAsState()
        val darkLive by (game?.dsDark ?: idleFalse).collectAsState()
        val holdingLive by (game?.dsHolding ?: idleFalse).collectAsState()
        val latched = remember { arrayOfNulls<BooleanArray>(1) }
        if (!holdingLive || latched[0] == null) {
            latched[0] = booleanArrayOf(wantedLive, menuLive, menuAppLive, wideLive, blankLive, darkLive, besideLive)
        }
        val wanted = latched[0]!![0]
        val menu = latched[0]!![1]
        val beside = latched[0]!![6]
        val menuApp = latched[0]!![2]
        val wideScene = latched[0]!![3]
        val blank = latched[0]!![4]
        val dark = latched[0]!![5]

        val latestGameContent by rememberUpdatedState(gameContent)
        // Hoist the top-screen UIKitViewController host into movableContentOf so rotating between portrait and
        // landscape preserves the MTKView host without tearing it down.
        val stableGameContent = remember { movableContentOf { latestGameContent() } }

        // Periodic top-frame snapshot capture for DsShotBackdrop (matching Android PokeDaisyActivity.kt:3612-3621).
        if (nds && game != null) {
            LaunchedEffect(game) {
                while (true) {
                    delay(DS_SHOT_MS)
                    if (!dsStageOn || !game.isRunning) continue
                    val overworld = dsWide && isSettledOnField() && !game.dsTouchWanted.value && !dsWindowManual
                    if (overworld) dsShots.capture(intoField = true)
                    else if (!dsWide || !dsChosenLayout.floats) dsShots.capture(intoField = false)
                }
            }
        }

        val hinge by PokeDaisyHost.hingeState.collectAsState()
        val foldRev = foldRevision
        var stageOrigin by remember { mutableStateOf(Offset.Zero) }

        BoxWithConstraints(
            Modifier.fillMaxSize().onGloballyPositioned { stageOrigin = it.positionInWindow() },
        ) {
            @Suppress("UNUSED_EXPRESSION") foldRev
            density = LocalDensity.current.density
            portraitGripHeight = with(LocalDensity.current) { (rememberGbaTextMetrics().u.toPx() * 24).roundToInt() }
            val lightCompanion = com.pokedaisy.app.companion.LightCompanion.on
            val cellPx = companionCell.takeIf { it > 0f } ?: CompanionShaders.cellSize(0f, density)
            val effect = if (lightCompanion) null else IosCompanionEffects.effect(companionShaders, cellPx)
            val gameEffect = if (lightCompanion) null else IosCompanionEffects.effect(gameShaders, cellPx)
            // Tabs and grips clipped, as on Android: an unclipped shader effect smears its layer's edge pixels past it.
            val chrome = Modifier.graphicsLayer { renderEffect = effect }
            val chromeTabs = Modifier.graphicsLayer { renderEffect = effect; clip = effect != null }
            val gameChrome = Modifier.graphicsLayer { renderEffect = gameEffect }
            val gameScreenChrome = Modifier.graphicsLayer { renderEffect = gameEffect; clip = gameEffect != null }
            val compactText = minOf(maxWidth, maxHeight) >= 600.dp
            val visible = IosTouchPreferences.visible
            val barHeight = if (statusBar == null) 0 else with(LocalDensity.current) { statusBarHeight().roundToPx() }
            val pipFramePx = with(LocalDensity.current) { if (dsBorder) 2.dp.roundToPx() else 0 }
            val foldLayout = computeIosFoldLayout(
                hinge = hinge,
                stageX = stageOrigin.x.roundToInt(),
                stageY = stageOrigin.y.roundToInt(),
                stageW = constraints.maxWidth,
                stageH = constraints.maxHeight,
                foldMode = prefs.foldMode,
                touchVisible = visible,
                aspect = aspect,
                barHeight = barHeight,
            )
            val under = foldLayout.under
            val strip = if (visible && IosTouchPreferences.underGame)
                TouchGeometry.naturalHeight(IosTouchPreferences.style, constraints.maxWidth.toFloat(), density, gameBoy, ds = nds) else 0

            // Sideways the game's picture goes on to the screen's edges, as on Android; everything else stays on the stage,
            // which the host keeps in the safe area. Not with a touch skin (the game sits in its hole), a DS layout with both
            // screens up (the touch screen would be under the notch) or CUSTOMIZE over the game.
            val safe = WindowInsets.safeDrawing
            val here = LocalDensity.current
            val dir = LocalLayoutDirection.current
            val pastStage = ScreenBleed(safe.getLeft(here, dir), safe.getTop(here), safe.getRight(here, dir), safe.getBottom(here))
            val notched = maxOf(pastStage.left, pastStage.top, pastStage.right) >= with(here) { NOTCH_MIN.toPx() }
            val edges = if (under || foldLayout.controlsBelowGame || customizeWizard != null || nds && dsEffectiveLayout != DsLayout.ONE_SCREEN ||
                skinViewport(constraints.maxWidth, constraints.maxHeight, under) != null) ScreenBleed.NONE
            else pastStage.copy(left = if (avoidNotch) 0 else pastStage.left,
                // The picture ends at a docked side panel.
                right = if (avoidNotch || state.side.sideShown && state.side.isDocked) 0 else pastStage.right)

            // The effect's layer cuts off what's drawn past it, so a dim to the screen's edges needs one that reaches them.
            val bledChrome = if (effect == null || edges == ScreenBleed.NONE) chrome else Modifier
                .grown(edges.left, edges.top, edges.right, edges.bottom).then(chrome)
                .grown(-edges.left, -edges.top, -edges.right, -edges.bottom)

            SideEffect {
                bleed = edges
                hasNotch = notched
                gameStatusBarHeight = barHeight
                lastTouchUpright = foldLayout.touchUpright
                lastGameTopAligned = foldLayout.gameTopAligned
                dsTouchWanted = wanted
                dsMenuUp = menu
                dsMenuApp = menuApp
                dsBeside = beside
                dsWide = wideScene
                dsTouchBlank = blank
                dsDark = dark
                dsHolding = holdingLive
                val bookRange = if (foldLayout.book) foldLayout.fold!!.start..foldLayout.fold.end else null
                val hingeRange = if (foldLayout.tabletop) foldLayout.fold!!.start..foldLayout.fold.end else null
                val nextSide = state.side
                    .withBook(bookRange)
                    .withWindowOverride(foldLayout.closedWindowMode)
                    .copy(controlsBelowGame = foldLayout.controlsBelowGame)
                    .withEnabled(!under)
                val nextPortrait = state.portrait.copy(
                    enabled = under,
                    underGame = IosTouchPreferences.underGame,
                    padStrip = strip,
                    expand = expanded,
                    hinge = hingeRange,
                    controlsBelowHinge = prefs.tabletopControlsBottom,
                    canHide = !nds && !foldLayout.tabletop,
                )
                if (under) {
                    state.setSide(nextSide)
                    state.setPortrait(nextPortrait)
                } else {
                    state.setPortrait(nextPortrait)
                    state.setSide(nextSide)
                }
                val landscapeStage = nds && !under
                val eff = dsChosenLayout.shown(menu, beside)
                val dsStretch = landscapeStage && eff.floats && pictureAspect == GameAspect.STRETCH
                game?.stretch = if (nds) dsStretch else stretched || skinViewport(constraints.maxWidth, constraints.maxHeight, under) != null ||
                    (!under && !foldLayout.controlsBelowGame && !expanded && gameOverlays.key.isNotEmpty())
                if (nds && game != null) {
                    game.dsKeepStartMenu = landscapeStage && dsChosenLayout.floats
                    game.dsQuickLoads = landscapeStage
                }
                if (!landscapeStage) clearDsBattleOverlayState()
                if (!landscapeStage || !eff.floats) dsWindowManual = false
            }

            // Release stylus cleanly across orientation, layout, window, hold, or modal transitions.
            if (nds) {
                LaunchedEffect(under, foldLayout.fold, dsEffectiveLayout, dsWindowOpen, dsHolding, modalInputCaptured) {
                    releaseNdsTouch()
                }
            }

            val allowStylus = stylusEnabled
            // The status bar over the game, its words clear of the notch where the picture (in the middle) goes under it.
            val stripRoom = Modifier.layout { measurable, room ->
                val beside = (((frames?.game?.width ?: 0f).roundToInt() - room.maxWidth) / 2).coerceAtLeast(0)
                val left = (edges.left - beside).coerceAtLeast(0)
                val right = (edges.right - beside).coerceAtLeast(0)
                val bar = measurable.measure(room.offset(horizontal = -left - right))
                layout(room.maxWidth, bar.height) { bar.place(left, 0) }
            }
            CompositionLocalProvider(LocalScrimBleed provides with(here) {
                PaddingValues.Absolute(edges.left.toDp(), edges.top.toDp(), edges.right.toDp(), edges.bottom.toDp())
            }) { GameScreen(
                state,
                gameHeight = { (it / aspect).roundToInt() + barHeight },
                // HUD > FADE WHILE WALKING: a tap anywhere but on a touch control brings the HUD back.
                modifier = Modifier.hudFadeTaps { at ->
                    val f = frames
                    val p = touch.placed?.takeIf { IosTouchPreferences.visible }
                    f != null && p != null && TouchGeometry.hits(p, at.x - f.controls.left, at.y - f.controls.top, 10 * p.dp).isNotEmpty()
                },
                game = {
                    if (nds && !under && game != null) {
                        DsLandscapeStage(
                            savedLayout = dsLayout,
                            followed = dsFollowed,
                            menuUp = dsMenuUp,
                            touchBeside = dsBeside,
                            menuApp = dsMenuApp,
                            wideScene = dsWide,
                            aspect = dsEffectiveAspect,
                            topStripHeight = barHeight,
                            pipFramePx = pipFramePx,
                            topAligned = foldLayout.controlsBelowGame,
                            border = dsBorder,
                            hideInlineTouch = dsWindowOpen,
                            fieldShot = dsShots.field.value,
                            latestShot = dsShots.latest.value,
                            topStrip = statusBar?.let { bar -> { Box(chrome.then(stripRoom)) { bar() } } },
                            topScreen = stableGameContent,
                            bottomScreen = { mod, inlineInputAllowed ->
                                NdsBottomScreen(
                                    buffer = game.ndsBottomBuffer,
                                    modifier = mod.then(gameScreenChrome),
                                    stretch = true,
                                    centerVertically = true,
                                    active = inlineInputAllowed,
                                    inputEnabled = allowStylus && inlineInputAllowed && !dsHolding,
                                    isInputEnabled = { stylusEnabled && inlineInputAllowed && !dsWindowOpen && !dsHolding },
                                    onTouch = game::ndsTouch,
                                )
                            },
                            onPlan = { plan ->
                                dsTopRect = plan.topRect
                                dsHudClear = plan.hudClear
                                dsRoomRect = plan.room
                                dsTouchRect = plan.touchRect
                            },
                        )
                    } else {
                        SideEffect {
                            dsTopRect = null
                            dsHudClear = 0f
                            dsRoomRect = null
                            dsTouchRect = null
                        }
                        BoxWithConstraints(Modifier.fillMaxSize()) {
                            val w = constraints.maxWidth; val h = constraints.maxHeight
                            if (!nds) gameOverlays.Prepare(w, h, IosOverlays.revision)
                            val border = if (!nds && !under && !foldLayout.controlsBelowGame && !expanded && skinViewport(w, h, under) == null)
                                gameOverlays.placement(w, h, gameBoy, stretched) else null
                            // SIDE BARS, behind the game (an OVERLAY frame has that room to itself).
                            val bars = CustomLook.bars
                            if (bars != null && border == null) SideBarsFill(bars, fittedGamePicture(w.toFloat(), h.toFloat(), aspect,
                                foldLayout.gameTopAligned, fill = expanded || (!nds && stretched),
                                viewport = pictureViewport(w, h, under || foldLayout.controlsBelowGame), topStripHeight = barHeight)
                                .let { it.copy(top = it.top - barHeight) })
                            GamePicture(aspect, foldLayout.gameTopAligned, Modifier.fillMaxSize(), fill = expanded || (!nds && stretched),
                                viewport = { pw, ph -> pictureViewport(pw, ph, under || foldLayout.controlsBelowGame) }, topStripHeight = barHeight,
                                topStrip = statusBar?.let { bar -> { Box(chrome.then(stripRoom)) { bar() } } }, content = stableGameContent)
                            if (border != null) gameOverlays.Artwork(w, h, gameBoy, stretched, Modifier.fillMaxSize())
                        }
                    }
                },
                gameUnderlay = {
                    if (nds && !under && game != null) {
                        DsStageUnderlay(
                            game = game,
                            floats = dsFloats,
                            wanted = wanted,
                            border = dsBorder,
                            manual = dsWindowManual,
                            menu = menu,
                            menuApp = menuApp,
                            blank = blank,
                            dark = dark,
                            holding = holdingLive,
                            allowStylus = allowStylus,
                            isStylusEnabled = { stylusEnabled && !dsHolding },
                            dsShots = dsShots,
                            isInBattle = isInBattle,
                            clearFor = ::dsClearAcross,
                            onCloseManual = { dsWindowManual = false; releaseNdsTouch() },
                            onDismiss = ::dismissDsTouch,
                            onWindowOpenChanged = { dsWindowOpen = it },
                            onDisposeUnderlay = {
                                dsWindowOpen = false
                                clearDsBattleOverlayState()
                            },
                            bottomScreenEffect = gameScreenChrome,
                            battleOverlay = { Box(gameChrome, propagateMinConstraints = true) { dsBattleOverlay() } },
                        )
                    } else {
                        SideEffect {
                            dsWindowOpen = false
                            clearDsBattleOverlayState()
                        }
                    }
                },
                controls = {
                    val tabletopMargin = if (foldLayout.tabletop && prefs.tabletopControlsBottom) {
                        tabletopSideMargin(constraints.maxWidth).toFloat()
                    } else 0f
                    if (visible) touch.Controls(
                        gameBoy,
                        foldLayout.touchUpright,
                        ds = nds,
                        passMisses = nds || (foldLayout.tabletop && prefs.tabletopControlsBottom),
                        bottomAligned = foldLayout.controlsBelowGame,
                        sideMarginPx = tabletopMargin,
                    )
                },
                gameOverlay = {
                    CompositionLocalProvider(
                        LocalCompanionBack provides overlayBack,
                        LocalCompanionKeys provides overlayKeys,
                        LocalTextInputFocus provides textInputFocus,
                    ) {
                        Box(bledChrome, propagateMinConstraints = true) { gameOverlay() }
                    }
                },
                companion = {
                    CompositionLocalProvider(
                        LocalCompanionTopInset provides (frames?.portrait?.topInset(state.gripHeight) ?: 0),
                        LocalCompanionBack provides back,
                        LocalCompanionKeys provides keys,
                        LocalTextInputFocus provides textInputFocus,
                    ) {
                        // The same host/call site in either orientation keeps tab, scroll and navigation state.
                        val panelContent: @Composable () -> Unit = {
                            Box(bledChrome, propagateMinConstraints = true) {
                                SidePanelHost(window = !under && state.side.isWindow, onClose = state::hide, keys = keys,
                                    compactText = compactText, fullScreen = state.side.fullScreen, content = companion)
                            }
                        }
                        if (nds && under && game != null) {
                            DsTouchPane(
                                showCompanion = prefs.dsBottomCompanion,
                                onSwitch = { prefs.dsBottomCompanion = it },
                                switchShown = prefs.companionSwitch,
                                companion = panelContent,
                                screen = { mod ->
                                    NdsBottomScreen(
                                        buffer = game.ndsBottomBuffer,
                                        modifier = mod.then(gameScreenChrome),
                                        inputEnabled = allowStylus,
                                        isInputEnabled = { stylusEnabled },
                                        onTouch = game::ndsTouch,
                                    )
                                },
                                sideways = false,
                                onReleaseTouch = ::releaseNdsTouch,
                            )
                        } else {
                            panelContent()
                        }
                    }
                },
                pictureOverlay = {
                    Box(Modifier.fillMaxSize()) {
                        ItemNoticeHost(itemNotice, rememberGbaTextMetrics(),
                            Modifier.align(Alignment.TopCenter).padding(8.dp), millis = itemNoticeMillis) { itemNotice = null }
                    }
                    game?.keyCapture?.let { KeyCapturePopup(it) }
                    if (rewindUnavailable) {
                        val dismiss = {
                            rewindUnavailable = false
                            syncInputCapture()
                        }
                        OptionConfirm(tr("REWIND"), tr("Rewind is off - turn it on in SETTINGS"), tr("OK"),
                            rememberGbaTextMetrics(), onConfirm = dismiss, onDismiss = dismiss, cancelLabel = null)
                    }
                    quickNotice?.let { message ->
                        val dismiss = { quickNotice = null; syncInputCapture() }
                        OptionConfirm(tr("QUICK MENU"), message, tr("OK"), rememberGbaTextMetrics(),
                            onConfirm = dismiss, onDismiss = dismiss, cancelLabel = null)
                    }
                },
                dismissSideOnGameTap = { !visible }, chromeModifier = chromeTabs,
                tabletopPanelUnderControls = true, bleed = edges,
                onFrames = { measured, _ -> frames = measured; touch.stage = stage(measured, visible, upright = foldLayout.touchUpright) }) }
        }
    }

    /** The editor closes a modal window first; hidden controls use a correctly sized visible stand-in. */
    fun previewStage(otherOrientation: Boolean = false): TouchStage? {
        if (state.width <= 0 || state.height <= 0) return null
        val w = if (otherOrientation) state.height else state.width
        val h = if (otherOrientation) state.width else state.height
        val upright = h >= w
        val strip = if (IosTouchPreferences.underGame)
            TouchGeometry.naturalHeight(IosTouchPreferences.style, w.toFloat(), density, gameBoy) else 0
        val p = state.portrait.copy(enabled = upright, padStrip = strip, underGame = IosTouchPreferences.underGame)
        val side = state.side.withEnabled(!upright)
        val measured = gameScreenFrames(w, h, (w / aspect).roundToInt() + gameStatusBarHeight, if (upright) portraitGripHeight else 0, side, p)
        return stage(measured, true, w, h, upright)
    }

    private fun stage(f: GameScreenFrames, visible: Boolean, w: Int = state.width, h: Int = state.height,
                      upright: Boolean = lastTouchUpright): TouchStage {
        val picture = if (nds && !state.portrait.enabled && dsTopRect != null) {
            dsTopRect!!.translate(f.game.left, f.game.top)
        } else {
            pictureFrame(f, lastGameTopAligned).translate(f.game.left, f.game.top)
        }
        val area = if (visible) f.controls else Rect(0f, h.toFloat(), w.toFloat(), h.toFloat())
        val companion = f.companion.takeIf { f.companionShown && (state.portrait.enabled || !state.side.isWindow) }
        return TouchStage(w.toFloat(), h.toFloat(), density, upright, picture, area, companion, aspect, gameBoy, nds,
            sideMargin = if (state.portrait.hinge != null && state.portrait.controlsBelowHinge) tabletopSideMargin(w).toFloat() else 0f)
    }

    /** [this], in the game's box, in the box of what's drawn over it (smaller where the game runs past the stage). */
    private fun Rect.overGame(): Rect = frames?.let { translate(it.game.left - it.overlay.left, it.game.top - it.overlay.top) } ?: this

    fun hudFrame(): Rect? = if (dsStageOn && dsTopRect != null) {
        dsTopRect?.overGame()
    } else {
        frames?.let { f ->
            stage(f, IosTouchPreferences.visible).game.translate(-f.overlay.left, -f.overlay.top)
        }
    }

    private fun skinViewport(w: Int, h: Int, upright: Boolean, controlsWidth: Float? = null): Rect? {
        if (nds || upright || !IosTouchPreferences.visible) return null
        val skin = IosTouchSkins.selected(gameBoy, ds = nds) ?: return null
        val side = state.side.arrange(state.width)
        val controlsW = controlsWidth ?: (w + side.gameRightMargin - side.controlsRightMargin).toFloat()
        return skinFit(skin, controlsW, h.toFloat(), portrait = false)?.game
    }

    private fun pictureViewport(w: Int, h: Int, upright: Boolean, controlsWidth: Float? = null): Rect? {
        skinViewport(w, h, upright, controlsWidth)?.let { return it }
        if (nds || upright || expanded) return null
        return gameOverlays.picture(w, h, gameBoy, stretched)
    }

    private fun pictureFrame(f: GameScreenFrames, upright: Boolean): Rect {
        val viewport = pictureViewport(f.game.width.toInt(), f.game.height.toInt(), upright, f.controls.width)
        return fittedGamePicture(f.game.width, f.game.height, aspect, upright, fill = expanded || (!nds && stretched),
            viewport = viewport, topStripHeight = gameStatusBarHeight)
    }

    fun coreFrame(): Rect? = coreInGame()?.overGame()

    /** [coreFrame] in the game's own box. */
    private fun coreInGame(): Rect? = if (dsStageOn && dsTopRect != null) {
        dsTopRect
    } else {
        frames?.let { f ->
            val picture = pictureFrame(f, lastGameTopAligned)
            if (expanded) fittedGamePicture(picture.width, picture.height, aspect).translate(picture.left, picture.top)
            else picture
        }
    }

    /** EXPAND: the view showing the game's frame and its margins, as [coreFrame]; null without EXPAND. */
    fun wideFrame(): Rect? = if (nds || !expanded) null else frames?.let { pictureFrame(it, lastGameTopAligned).overGame() }

    private fun hudTouchInsets(): HudTouchInsets {
        val f = frames ?: return HudTouchInsets()
        val p = touch.placed?.takeIf { IosTouchPreferences.visible } ?: return HudTouchInsets()
        val picture = stage(f, true).game
        val (clearTop, clearBottom) = TouchGeometry.hudClear(p, picture.left - f.controls.left, picture.right - f.controls.left)
        val buttons = p.items.map { Rect(it.left, it.top, it.right, it.bottom) }
        return hudTouchInsets(f.controls, f.overlay, clearTop, clearBottom, columns = null, buttons = buttons)
    }

    fun hudClear(): Pair<Int, Int> = hudTouchInsets().let { it.clearTop to it.clearBottom }

    fun hudAvoid(): List<Rect> = hudTouchInsets().avoid

    private fun controllerInput(buttons: Int) {
        if (!state.side.windowOpen && !quickMenu.open && !overlayCaptured && !rewindUnavailable && quickNotice == null) return
        menuSuppressed = menuSuppressed and buttons
        val current = buttons and menuSuppressed.inv()
        val pressed = current and previousButtons.inv()
        val now = menuTime()
        val repeated = if (now >= nextRepeat) current and DIRECTIONS else 0
        if (pressed != 0) nextRepeat = now + .35 else if (repeated != 0) nextRepeat = now + .1
        previousButtons = current
        val menuVisit = quickMenu.visit
        for ((bit, key) in BUTTONS) {
            if (quickMenu.visit != menuVisit) break // A selection/back cannot feed another key into its new owner.
            if (!state.side.windowOpen && !quickMenu.open && !overlayCaptured && !rewindUnavailable && quickNotice == null) break
            when {
                pressed and bit != 0 -> menuKey(key, false)
                repeated and bit != 0 -> menuKey(key, true)
            }
            // Dismissal must not send a simultaneous A/START into a newly revealed owner before recomposition.
            if (pressed and bit != 0 && (key == MenuKey.B || key == MenuKey.START)) break
        }
    }
    private fun menuKey(key: MenuKey, repeat: Boolean) {
        if (rewindUnavailable || quickNotice != null) {
            if (!repeat && key in listOf(MenuKey.A, MenuKey.B, MenuKey.START)) {
                rewindUnavailable = false; quickNotice = null; syncInputCapture()
            }
            return
        }
        if (Overlay.CUSTOMIZE in capturedOverlays) {
            if (!repeat && key == MenuKey.B) {
                if (!customizeOverlays.dismissTop() && !customizeBack.back()) closeCustomize(keep = true)
            }
            return
        }
        if (Overlay.COOP in capturedOverlays && coopKey(key)) return
        if (quickMenu.open) { quickMenu.key(key); return }
        if (overlayCaptured) {
            if (key == MenuKey.B || key == MenuKey.START) {
                if (!repeat) overlayBack.back()
            } else overlayKeys.key(key, repeat)
            return
        }
        when (key) {
            MenuKey.B -> if (!repeat && !back.back()) state.hide()
            MenuKey.START -> if (!repeat) state.hide()
            else -> keys.key(key, repeat)
        }
    }
    /** A co-op prompt over the game (FAST FORWARD TOGETHER) shows: the side companion goes, so it isn't covered. */
    fun hideCompanionForPrompt() {
        if (!portrait && state.side.shown) state.hide()
    }

    fun toggleCompanion() {
        if (state.portrait.hinge != null || state.side.book != null) return
        if (portrait) state.togglePortrait()
        else if (state.side.shown) state.hide() else state.show()
    }

    fun close() {
        closeCustomize(keep = true)
        closed = true
        if (nds) releaseNdsTouch()
        dsShots.reset()
        dsWindowManual = false
        dsWindowOpen = false
        dsBattleCaptured = false
        capturedOverlays.clear()
        canOpenQuickMenu = { false }
        quickMenu.close()
        textInputFocus.clear()
        state.setSide(state.side.withEnabled(false))
        game?.onGamePixel = null
        game?.onCompanionButtons = {}
        game?.onCompanionAim = { _, _ -> false }
        game?.dsBattleMenuCaptured = false
        game?.onDsBattleButtons = {}
        game?.overlayMenuInputCaptured = false
        game?.quickMenuInputCaptured = false
        game?.companionInputCaptured = false
        touch.previewStage = null
        touch.beforeEdit = {}
        touch.quickMenu = null
        touch.triggerQuickMenu = {}
        touch.coopGameKeys = { false }
        touch.dsBattleKeys = { false }
        touch.coverInWindow(null)
        releaseFocus()
    }
    private companion object {
        const val DIRECTIONS = PkApiCore.KEY_UP or PkApiCore.KEY_DOWN or PkApiCore.KEY_LEFT or PkApiCore.KEY_RIGHT
        const val DS_BATTLE_BUTTONS = DIRECTIONS or PkApiCore.KEY_A or PkApiCore.KEY_B
        val BUTTONS = listOf(PkApiCore.KEY_B to MenuKey.B, PkApiCore.KEY_START to MenuKey.START,
            PkApiCore.KEY_L to MenuKey.L, PkApiCore.KEY_R to MenuKey.R, PkApiCore.KEY_UP to MenuKey.UP,
            PkApiCore.KEY_DOWN to MenuKey.DOWN, PkApiCore.KEY_LEFT to MenuKey.LEFT, PkApiCore.KEY_RIGHT to MenuKey.RIGHT,
            PkApiCore.KEY_A to MenuKey.A, PkApiCore.KEY_SELECT to MenuKey.SELECT)
        val DS_BATTLE_KEY_MAP = listOf(
            PkApiCore.KEY_UP to MenuKey.UP,
            PkApiCore.KEY_DOWN to MenuKey.DOWN,
            PkApiCore.KEY_LEFT to MenuKey.LEFT,
            PkApiCore.KEY_RIGHT to MenuKey.RIGHT,
            PkApiCore.KEY_A to MenuKey.A,
            PkApiCore.KEY_B to MenuKey.B,
        )
        /** The least a notch or Dynamic Island takes of an edge: an iPad's status bar is 24 to 32, a notch 44 and up. */
        val NOTCH_MIN = 40.dp
        const val DS_B_PRESS_MS = 80L
        const val DS_SHOT_MS = 1000L
        const val DS_LAYOUT_NOTICE_MILLIS = 1800L
    }
}

/**
 * Full 5-mode landscape DS stage (`ONE_SCREEN`, `SIDE_BY_SIDE`, `LARGE_SMALL`, `PICTURE_IN_PICTURE`, `STACKED`)
 * placed via [DsLayouts.arrange] over [DsShotBackdrop], keeping `topScreen` in a stable Compose slot across
 * layout switches, rotation, and iPad Split View / Stage Manager resizing.
 */
@Composable
private fun DsLandscapeStage(
    savedLayout: DsLayout,
    followed: Boolean,
    menuUp: Boolean,
    touchBeside: Boolean,
    menuApp: Boolean,
    wideScene: Boolean,
    aspect: GameAspect,
    topStripHeight: Int,
    pipFramePx: Int,
    topAligned: Boolean = false,
    /** TOUCH SCREEN BORDER: the frame round a menu page's two screens. */
    border: Boolean,
    hideInlineTouch: Boolean,
    fieldShot: ImageBitmap?,
    latestShot: ImageBitmap?,
    topStrip: (@Composable () -> Unit)?,
    topScreen: @Composable () -> Unit,
    bottomScreen: @Composable (Modifier, Boolean) -> Unit,
    onPlan: (DsStagePlan) -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val w = constraints.maxWidth.coerceAtLeast(0)
        val h = constraints.maxHeight.coerceAtLeast(0)
        val strip = if (topStrip != null) topStripHeight.coerceIn(0, h) else 0
        val plan = computeDsStagePlan(
            nds = true,
            upright = false,
            savedLayout = savedLayout,
            followed = followed,
            menuUp = menuUp,
            touchBeside = touchBeside,
            wideScene = wideScene,
            aspect = aspect,
            width = w,
            height = h,
            topStripHeight = strip,
            pipFramePx = pipFramePx,
            topAligned = topAligned,
        )
        SideEffect { onPlan(plan) }

        // Layer 0: SIDE BARS' black or pictures, else the game's backdrop (overworld for menus, else blurred latest top frame).
        val bars = CustomLook.bars
        if (bars != null) {
            SideBarsFill(bars, plan.contentRect)
        } else if (menuApp && fieldShot != null) {
            DsShotBackdrop(fieldShot, blurred = false, modal = plan.modalRect.takeIf { border })
        } else {
            DsShotBackdrop(latestShot, blurred = true, modal = plan.modalRect.takeIf { border })
        }

        val arr = plan.arrangement
        val touchBox = arr?.touch
        val pipFrame = if (plan.pip) pipFramePx else 0
        val showInlineTouch = touchBox != null && !hideInlineTouch

        Layout(
            content = {
                Box(propagateMinConstraints = true) { topScreen() }
                Box(
                    Modifier
                        .alpha(if (showInlineTouch) 1f else 0f)
                        .background(if (pipFrame > 0) Color.White else Color.Transparent)
                        .padding(with(LocalDensity.current) { pipFrame.toDp() }),
                    propagateMinConstraints = true,
                ) {
                    if (touchBox != null) {
                        bottomScreen(Modifier.fillMaxSize(), showInlineTouch)
                    }
                }
                if (topStrip != null) Box(propagateMinConstraints = true) { topStrip() }
            },
            modifier = Modifier.fillMaxSize(),
        ) { items, c ->
            val cw = c.maxWidth.coerceAtLeast(0)
            val ch = c.maxHeight.coerceAtLeast(0)
            val topBox = arr?.top
            val topW = topBox?.width?.coerceAtLeast(0) ?: cw
            val topH = topBox?.height?.coerceAtLeast(0) ?: (ch - strip).coerceAtLeast(0)
            val topPlaceable = items[0].measure(Constraints.fixed(topW, topH))
            val touchW = if (touchBox != null) (touchBox.width + pipFrame * 2).coerceAtLeast(0) else 0
            val touchH = if (touchBox != null) (touchBox.height + pipFrame * 2).coerceAtLeast(0) else 0
            val bottomPlaceable = items[1].measure(Constraints.fixed(touchW, touchH))
            val stripPlaceable = items.getOrNull(2)?.measure(Constraints.fixed(cw, strip))
            layout(cw, ch) {
                stripPlaceable?.place(0, 0)
                topPlaceable.place(topBox?.left ?: 0, (topBox?.top ?: 0) + strip)
                if (touchBox != null) {
                    bottomPlaceable.place(touchBox.left - pipFrame, touchBox.top + strip - pipFrame)
                }
            }
        }
    }
}

/**
 * Floating DS stage underlay placed between the DS screens and `TouchControls` (matching Android's `dsWindowView`):
 * 1) `DsBattleMenu` (under the floating touch window's dim)
 * 2) Overworld dark-transition cover (`DsShotBackdrop` + `DsLoader`)
 * 3) Floating `DsTouchWindow` with frozen bottom-screen crossfade across `DsTransitionHold`
 * 4) `DsHeldShade` when a transition is held without a floating window up.
 */
@Composable
private fun DsStageUnderlay(
    game: GameViewController,
    floats: Boolean,
    wanted: Boolean,
    manual: Boolean,
    menu: Boolean,
    menuApp: Boolean,
    blank: Boolean,
    dark: Boolean,
    holding: Boolean,
    allowStylus: Boolean,
    isStylusEnabled: () -> Boolean,
    dsShots: IosDsShots,
    isInBattle: () -> Boolean,
    clearFor: (Float, Float) -> Pair<Int, Int>,
    onCloseManual: () -> Unit,
    onDismiss: () -> Unit,
    onWindowOpenChanged: (Boolean) -> Unit,
    onDisposeUnderlay: () -> Unit,
    border: Boolean,
    bottomScreenEffect: Modifier,
    battleOverlay: @Composable () -> Unit,
) {
    DisposableEffect(Unit) {
        onDispose { onDisposeUnderlay() }
    }
    // Capture frozen bottom-screen bitmap when a transition hold begins, so DsTouchWindow crossfades cleanly out.
    var frozen by remember(game) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(holding) {
        if (holding) {
            frozen = game.ndsBottomBuffer.snapshotBytes()?.let {
                decodeRgbaImageBitmap(it, IosNdsBottomBuffer.WIDTH, IosNdsBottomBuffer.HEIGHT)
            }
        }
    }

    val wantedNow = floats && (wanted || manual) && !menu
    val wasOpen = remember { booleanArrayOf(false) }
    var blankLong by remember { mutableStateOf(false) }
    LaunchedEffect(blank) {
        blankLong = false
        if (blank) {
            delay(DS_BLANK_WAIT_MS)
            blankLong = true
        }
    }
    val loading = wantedNow && blank && wasOpen[0] && (dark || !blankLong)
    val open = wantedNow && !blank || loading
    SideEffect {
        wasOpen[0] = open
        onWindowOpenChanged(open)
    }

    // 1. DS battle menu strip (kept visible under DsTouchWindow's dim when bag/party floats in).
    battleOverlay()

    // 2. Overworld cover over black transitions between menu and field.
    val field = dsShots.field.value
    val cover = dark && field != null && (menu || menuApp || wanted || manual)
    val coverAlpha by animateFloatAsState(
        if (cover) 1f else 0f,
        if (cover) snap() else tween(DS_COVER_FADE_MS),
        label = "dsCover",
    )
    val lastField = remember { mutableStateOf<ImageBitmap?>(null) }
    if (cover) lastField.value = field
    val coverShown = if (cover) 1f else coverAlpha
    if (coverShown > 0f) {
        lastField.value?.let { shot ->
            Box(Modifier.fillMaxSize().graphicsLayer { alpha = coverShown }) {
                DsShotBackdrop(shot, blurred = false, modal = null)
                if (cover && !open) DsLoader(ball = false)
            }
        }
    }

    // 3. Frozen overworld snapshot behind game-opened floating windows (not in battle).
    val inBattle = isInBattle()
    val sessionShot = remember { mutableStateOf<ImageBitmap?>(null) }
    val inSession = (open || wanted || menu || menuApp) && !inBattle
    val freezeBehind = open && (wanted || menuApp) && !inBattle
    LaunchedEffect(inSession) {
        if (!inSession) sessionShot.value = null
    }
    LaunchedEffect(freezeBehind) {
        if (!freezeBehind || sessionShot.value != null) return@LaunchedEffect
        if (game.ndsFieldState and GameField.BATTLE != 0) return@LaunchedEffect
        if (menuApp) {
            sessionShot.value = dsShots.field.value
            return@LaunchedEffect
        }
        repeat(DS_FREEZE_TRIES) {
            if (dsShots.capture(intoField = true) { if (sessionShot.value == null) sessionShot.value = it }) {
                return@LaunchedEffect
            }
            delay(16)
        }
    }
    val frozenBehind = if (freezeBehind) sessionShot.value else null

    DsTouchWindow(
        open = open,
        border = border,
        onClose = if (manual && !wanted) onCloseManual else null,
        clearFor = clearFor,
        onDismiss = onDismiss,
        behind = frozenBehind ?: if (menuApp) dsShots.field.value else null,
        loading = loading,
        backdrop = !cover,
        held = holding,
        frozen = frozen,
    ) { modifier ->
        NdsBottomScreen(
            buffer = game.ndsBottomBuffer,
            modifier = modifier.then(bottomScreenEffect),
            stretch = true,
            centerVertically = true,
            inputEnabled = allowStylus && !holding,
            isInputEnabled = isStylusEnabled,
            onTouch = game::ndsTouch,
        )
    }

    // 4. Held transition shade when no floating window is up (e.g., side-by-side menu returning to field).
    DsHeldShade(holding && !open)
}

/** What follows is laid out this many pixels larger on each side (smaller with negative ones), its own size and place kept. */
private fun Modifier.grown(left: Int, top: Int, right: Int, bottom: Int): Modifier = layout { measurable, constraints ->
    val inner = measurable.measure(constraints.offset(left + right, top + bottom))
    layout((inner.width - left - right).coerceAtLeast(0), (inner.height - top - bottom).coerceAtLeast(0)) { inner.place(-left, -top) }
}

private const val DS_COVER_FADE_MS = 150
private const val DS_BLANK_WAIT_MS = 1000L
private const val DS_FREEZE_TRIES = 10
