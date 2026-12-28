package com.pokedaisy.app.companion.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Rect

/** The upright companion's saved shape and the host's current screen capabilities. */
data class PortraitPanelState(
    val enabled: Boolean = false,
    val ratio: Float = PortraitLayout.DEFAULT_RATIO,
    val hidden: Boolean = false,
    val underGame: Boolean = true,
    val expand: Boolean = false,
    val padStrip: Int = 0,
    val hinge: IntRange? = null,
    /** TABLETOP CONTROLS: the touch controls below the hinge, either side of a narrower companion. */
    val controlsBelowHinge: Boolean = false,
    val canHide: Boolean = true,
) {
    /** The companion is on screen: upright, and not folded away by its grip. */
    val shown: Boolean get() = enabled && !(hidden && canHide)
}

/**
 * Shared screen interaction state. Hosts supply storage and manual-input ownership; Compose owns the panels,
 * their grips and the space left for the native renderer and controls. No game frames pass through this state.
 */
class GameScreenState(
    side: SidePanelState = SidePanelState(),
    portrait: PortraitPanelState = PortraitPanelState(),
    private val saveSide: (SidePanelState) -> Unit = {},
    private val savePortrait: (PortraitPanelState) -> Unit = {},
    private val windowChanged: (Boolean) -> Unit = {},
    private val companionHidden: () -> Unit = {},
) {
    /** One installed preference contract for both hosts, including Android's separate DS companion ratio. */
    constructor(prefs: com.pokedaisy.app.Prefs, windowChanged: (Boolean) -> Unit = {}, companionHidden: () -> Unit = {}) : this(
        side = SidePanelState(window = prefs.companionWindow, docked = prefs.sidePanelDocked, widthFraction = prefs.sidePanelWidth),
        portrait = PortraitPanelState(ratio = prefs.portraitCompanionRatio, hidden = prefs.portraitCompanionHidden,
            underGame = prefs.portraitCompanionUnderGame),
        saveSide = { prefs.sidePanelWidth = it.widthFraction; prefs.sidePanelDocked = it.docked },
        savePortrait = {
            if (it.canHide) { prefs.portraitCompanionRatio = it.ratio; prefs.portraitCompanionHidden = it.hidden }
            else prefs.portraitDsRatio = it.ratio
        },
        windowChanged = windowChanged, companionHidden = companionHidden,
    )

    var side by mutableStateOf(side)
        private set
    var portrait by mutableStateOf(portrait)
        private set
    var openTabShown by mutableStateOf(true)
    var tabInHud by mutableStateOf(false)
    var tabRaised by mutableStateOf(false)

    // Updated by measurement, read only by event handlers. They do not trigger a second composition/layout pass.
    var width: Int = 0
        internal set
    var height: Int = 0
        internal set
    var gameHeight: Int = 0
        internal set
    var gripHeight: Int = 0
        internal set
    private var dragStart = 0
    private var dragWidth = 0
    private var dragHeight = 0
    internal var gripPlacement by mutableStateOf(PortraitLayout.Grip.ABOVE)

    /** Upright, the top strip the game keeps clear of (px): the camera cutout and the screen's rounded top corners. A
     * Galaxy S26's camera hole and corners covered the game's top (Discord, 2026-12-05). Set by the host from the
     * window's insets; 0 where it has none. */
    var topSafe by mutableStateOf(0)

    fun setSide(value: SidePanelState, save: Boolean = false) {
        val owned = side.windowOpen
        val wasShown = side.shown
        side = value
        if (owned != value.windowOpen) windowChanged(value.windowOpen)
        if (wasShown && !value.shown) companionHidden()
        if (save) saveSide(value)
    }

    fun setPortrait(value: PortraitPanelState, save: Boolean = false) {
        val wasShown = portrait.shown
        portrait = value
        if (wasShown && !value.shown) companionHidden()
        if (save) savePortrait(value)
    }

    fun show() = setSide(side.show())
    fun hide() = setSide(side.hide())
    fun toggleDock() = setSide(side.copy(docked = !side.docked), save = true)

    internal fun startSideDrag() { dragStart = side.arrange(width).panelWidth; dragWidth = width; dragHeight = height }
    internal fun dragSide(dx: Float) = setSide(side.resized(dragStart, dx, dragWidth))
    internal fun finishSideDrag() = setSide(side.snapped(dragWidth, dragHeight), save = true)

    private fun upright() = PortraitLayout.arrange(width, height, gameHeight, gripHeight, portrait.ratio,
        portrait.underGame, portrait.expand, portrait.padStrip, portrait.hidden && portrait.canHide)
    private fun reserve() = gripHeight + if (portrait.underGame && portrait.padStrip > 0) minOf(portrait.padStrip, height / 3) else 0

    fun togglePortrait() = setPortrait(portrait.copy(hidden = !portrait.hidden), save = true)
    internal fun stepPortrait() {
        if (portrait.hinge != null || width <= 0) return
        if (portrait.hidden && portrait.canHide) {
            setPortrait(portrait.copy(hidden = false), save = true)
            return
        }
        val now = upright().companionHeight.toFloat() / width
        val tap = PortraitLayout.tap(width, height, gameHeight, now, reserve(), canHide = portrait.canHide)
        setPortrait(portrait.copy(ratio = tap.ratio, hidden = tap.hide), save = true)
    }
    internal fun startPortraitDrag() {
        dragStart = upright().companionHeight
        dragWidth = width; dragHeight = height
        if (portrait.hidden && portrait.canHide) setPortrait(portrait.copy(hidden = false))
    }
    internal fun dragPortrait(dy: Float) {
        if (portrait.hinge != null || width <= 0) return
        val direction = if (portrait.underGame && !portrait.expand) 1 else -1
        setPortrait(portrait.copy(ratio = ((dragStart + direction * dy) / dragWidth.coerceAtLeast(1)).coerceAtLeast(0f)))
    }
    internal fun finishPortraitDrag() {
        if (portrait.hinge != null || width <= 0) return
        val ratio = if (width != dragWidth || height != dragHeight) portrait.ratio else
            PortraitLayout.snap(width, height, gameHeight, upright().companionHeight.toFloat() / width, reserve())
        setPortrait(portrait.copy(ratio = ratio), save = true)
    }
}

/** Renderer/control viewports, not the native renderer's fitted picture. All rectangles are screen-local pixels. */
data class GameScreenFrames(
    val game: Rect, val controls: Rect, val companion: Rect,
    val companionShown: Boolean, val portrait: PortraitLayout.Arrangement? = null,
    /** What's drawn over the game (the HUD, pop-ups): [game], less what of it runs past the stage ([bled]). */
    val overlay: Rect = game,
)

/** How far (px) the screen goes on past the stage on each side: an iPhone's notch and home indicator. */
data class ScreenBleed(val left: Int = 0, val top: Int = 0, val right: Int = 0, val bottom: Int = 0) {
    companion object { val NONE = ScreenBleed() }
}

/**
 * The game's picture out to the screen's edges, past a [width] x [height] stage kept clear of an iPhone's notch and home
 * indicator (a Discord report: black bars round the game there, none on Android). Only where the game meets the stage's
 * edge, so never under a docked side panel; the controls, the HUD and the companion stay on the stage.
 */
fun GameScreenFrames.bled(width: Int, height: Int, by: ScreenBleed): GameScreenFrames = if (by == ScreenBleed.NONE) this else copy(
    game = Rect(
        if (game.left <= 0f) game.left - by.left else game.left,
        if (game.top <= 0f) game.top - by.top else game.top,
        if (game.right >= width) game.right + by.right else game.right,
        if (game.bottom >= height) game.bottom + by.bottom else game.bottom,
    ),
    overlay = overlay,
)

/** These frames [dy] px lower (the upright layout under [GameScreenState.topSafe]). */
fun GameScreenFrames.shiftedDown(dy: Int): GameScreenFrames = if (dy == 0) this else copy(
    game = game.translate(0f, dy.toFloat()), overlay = overlay.translate(0f, dy.toFloat()), controls = controls.translate(0f, dy.toFloat()),
    companion = companion.translate(0f, dy.toFloat()),
    portrait = portrait?.let { it.copy(gameBottom = it.gameBottom + dy, gameAreaBottom = it.gameAreaBottom + dy,
        companionTop = it.companionTop + dy, gripTop = it.gripTop + dy, padTop = it.padTop + dy, padBottom = it.padBottom + dy) },
)

/** TABLETOP CONTROLS > BOTTOM SIDES: the thumbs' room (px) on each side of the companion, in a half [width] px wide. */
fun tabletopSideMargin(width: Int): Int {
    val max = (width * 0.3f).toInt()
    return (width * 0.22f).toInt().coerceIn(minOf(120, max), max)
}

fun gameScreenFrames(width: Int, height: Int, gameHeight: Int, gripHeight: Int,
                     side: SidePanelState, portrait: PortraitPanelState): GameScreenFrames {
    val w = width.coerceAtLeast(0)
    val h = height.coerceAtLeast(0)
    fun rect(top: Int, bottom: Int, right: Int = w, left: Int = 0) = Rect(
        left.coerceIn(0, w).toFloat(), top.coerceIn(0, h).toFloat(),
        right.coerceIn(left.coerceIn(0, w), w).toFloat(), bottom.coerceIn(top.coerceIn(0, h), h).toFloat())
    if (portrait.enabled) {
        portrait.hinge?.let {
            if (portrait.controlsBelowHinge) {
                // The controls take the half below the fold, the companion its middle (a margin each side for the thumbs).
                val margin = tabletopSideMargin(w)
                return GameScreenFrames(rect(0, it.first), rect(it.last, h), rect(it.last, h, w - margin, margin), true)
            }
            return GameScreenFrames(rect(0, it.first), rect(0, it.first), rect(it.last, h), true)
        }
        val hidden = portrait.hidden && portrait.canHide
        val a = PortraitLayout.arrange(w, h, gameHeight, gripHeight, portrait.ratio,
            portrait.underGame, portrait.expand, portrait.padStrip, hidden)
        // Keep a hidden companion measured at its saved positive size so its navigation and scroll state survive.
        val visible = if (hidden) PortraitLayout.arrange(w, h, gameHeight, gripHeight, portrait.ratio,
            portrait.underGame, portrait.expand, portrait.padStrip) else a
        return GameScreenFrames(rect(0, a.gameAreaBottom), rect(a.padTop, a.padBottom),
            rect(visible.companionTop, visible.companionTop + visible.companionHeight), !hidden, a)
    }
    val a = side.arrange(w)
    val panel = if (side.isWindow) rect(0, h) else rect(0, h, left = w - a.panelWidth)
    val controlsW = w - a.controlsRightMargin
    val controlsTop = if (side.controlsBelowGame && gameHeight in 1 until h && PortraitLayout.padInGap(controlsW, h - gameHeight)) {
        gameHeight
    } else 0
    val gameBottom = if (controlsTop > 0) controlsTop else h
    return GameScreenFrames(rect(0, gameBottom, w - a.gameRightMargin), rect(controlsTop, h, controlsW),
        panel, side.shown)
}
