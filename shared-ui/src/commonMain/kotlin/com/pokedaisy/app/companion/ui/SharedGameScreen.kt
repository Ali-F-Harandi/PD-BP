package com.pokedaisy.app.companion.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import kotlin.math.roundToInt

/**
 * One screen assembly for Android and iOS: stable native renderer and input slots, shared panel geometry/chrome.
 * A hidden companion stays composed and measured, but is not placed or hit-tested. Native hosts clear its focus
 * when they release manual-input ownership. Screen overlays (FPS, key capture) remain above the companion.
 */
@Composable
fun GameScreen(
    state: GameScreenState, gameHeight: (Int) -> Int, modifier: Modifier = Modifier,
    game: @Composable () -> Unit, controls: @Composable () -> Unit,
    companion: @Composable () -> Unit,
    gameUnderlay: @Composable () -> Unit = {}, gameOverlay: @Composable () -> Unit = {},
    screenOverlay: @Composable () -> Unit = {}, pictureOverlay: @Composable () -> Unit = {},
    overlayRect: () -> Rect? = { null },
    screenOverlayTop: () -> Int = { 0 },
    /** Read at each tap's down: a tap on the game closes an open (undocked) side panel - the touch controls hidden. */
    dismissSideOnGameTap: () -> Boolean = { false }, chromeModifier: Modifier = Modifier,
    /** The touch controls above the HUD (read while placing, so a state read here lays out again): HUD > LAYOUT > WINGS
     * fills the sides where the buttons are, and its panels took their taps. The controls' view then passes a touch that
     * starts on no button down to the HUD (Android's TouchControlsView.passMisses). */
    controlsOnTop: () -> Boolean = { false },
    /** TABLETOP CONTROLS > BOTTOM SIDES: the controls laid over the companion between them, so a button that strays into the
     * middle stays pressable (the iPhone Duo's, whose controls pass a miss on). Android's are a view of their own, and Compose
     * gives a touch to the topmost view it lands in only: there the companion goes above, or nothing reached it (GitLab #20,
     * a Pixel Fold on 1.7.2 beta 1). */
    tabletopPanelUnderControls: Boolean = false,
    /** The game's picture runs this far past this composable's bounds ([GameScreenFrames.bled]), nothing else does. */
    bleed: ScreenBleed = ScreenBleed.NONE,
    onFrames: (GameScreenFrames, List<Rect>) -> Unit = { _, _ -> },
) {
    val side = state.side
    val portrait = state.portrait
    val reveal by animateFloatAsState(if (side.shown) 1f else 0f,
        tween<Float>(if (side.isWindow) 120 else 160).let { if (side.isWindow) it else it.unlessStill() }, label = "companionVisibility")
    // Hidden upright too (its grip tapped shut, as on a square screen): the achievements, item and tip pop-ups then go over
    // the game rather than to a companion nobody sees (an RG Rotate report).
    val companionVisible = portrait.shown || !portrait.enabled && (side.shown || reveal > 0f)
    val sideTabs = !portrait.enabled && side.enabled && !side.isWindow && side.book == null && (side.open || reveal > 0f)
    val minimum = LocalViewConfiguration.current.minimumTouchTargetSize
    val reserved = remember { arrayOf(emptyList<Rect>()) }
    val dismissOnTap by rememberUpdatedState(dismissSideOnGameTap)
    val outside = Modifier.pointerInput(state) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            val current = state.side
            val edge = state.width - current.arrange(state.width).panelWidth
            if (dismissOnTap() && current.sideShown && !current.isDocked && down.position.x < edge &&
                reserved[0].none { it.contains(down.position) }) state.hide()
        }
    }
    Layout(modifier = modifier.fillMaxSize().then(if (bleed == ScreenBleed.NONE) Modifier.clipToBounds() else Modifier).then(outside), content = {
        Box(Modifier.clipToBounds(), propagateMinConstraints = true) { game() }
        Box(Modifier.clipToBounds(), propagateMinConstraints = true) { controls() }
        Box(propagateMinConstraints = true) { gameOverlay() }
        // Past the stage: a window's dim goes on to the screen's edges, and a side panel's strip beside the notch is black
        // rather than a sliver of the game.
        val past = when {
            bleed == ScreenBleed.NONE -> Modifier.clipToBounds()
            portrait.enabled || side.isWindow -> Modifier
            else -> Modifier.drawBehind {
                drawRect(Color.Black, Offset(0f, -bleed.top.toFloat()),
                    Size(size.width + bleed.right, size.height + bleed.top + bleed.bottom))
            }.clipToBounds()
        }
        val shownBy = if (!portrait.enabled && side.isWindow) reveal else 1f
        // Modifier.alpha clips to its bounds while it fades, and cut the dim off at the stage's edge.
        val fading = if (bleed == ScreenBleed.NONE) Modifier.alpha(shownBy) else Modifier.graphicsLayer {
            alpha = shownBy
            compositingStrategy = CompositingStrategy.ModulateAlpha
        }
        Box(past.then(fading), propagateMinConstraints = true) {
            if (side.enabled || portrait.enabled) {
                CompositionLocalProvider(LocalCompanionVisible provides companionVisible) {
                    companion()
                }
            }
        }
        Box(chromeModifier) {
            if (portrait.enabled && portrait.hinge == null) {
                PanelResizeHandle(true, state::startPortraitDrag, state::dragPortrait, state::finishPortraitDrag) {
                    // The placement depends on the same arrangement as the companion below.
                    PortraitGrip(state.gripPlacement,
                        state::stepPortrait)
                }
            }
        }
        Box(chromeModifier) {
            if (sideTabs) {
                PanelResizeHandle(false, state::startSideDrag, state::dragSide, state::finishSideDrag) {
                    SidePanelHandle(side.docked, state::toggleDock)
                }
            }
        }
        Box(chromeModifier.alpha(if (side.docked) .35f else 1f)) {
            if (sideTabs) SidePanelCloseTab(state::hide)
        }
        Box(chromeModifier.alpha(if (side.docked && !side.isWindow) .35f else 1f)) {
            if (!portrait.enabled && side.closed && side.book == null && state.openTabShown && !state.tabInHud) SidePanelOpenTab(state::show)
        }
        Box(propagateMinConstraints = true) { screenOverlay() }
        Box(propagateMinConstraints = true) { gameUnderlay() }
        Box(propagateMinConstraints = true) { pictureOverlay() }
    }) { items, constraints ->
        val w = constraints.maxWidth
        val h = constraints.maxHeight
        val loose = Constraints(maxWidth = w, maxHeight = h)
        val grip = items[4].measure(loose)
        val handle = items[5].measure(loose)
        val close = items[6].measure(loose)
        val open = items[7].measure(loose)
        val gh = gameHeight(if (portrait.enabled) w else (w - side.arrange(w).gameRightMargin).coerceAtLeast(0))
        // Upright, everything starts under the camera cutout and the screen's rounded top corners ([GameScreenState.topSafe]).
        val top = if (portrait.enabled && portrait.hinge == null) state.topSafe.coerceIn(0, h / 4) else 0
        state.width = w; state.height = h - top; state.gameHeight = gh; state.gripHeight = grip.height
        val frames = gameScreenFrames(w, h - top, gh, grip.height, side, portrait).bled(w, h - top, bleed).shiftedDown(top)
        state.gripPlacement = frames.portrait?.grip ?: PortraitLayout.Grip.ABOVE
        val full = Rect(0f, 0f, w.toFloat(), h.toFloat())
        fun measured(index: Int, rect: Rect) = items[index].measure(Constraints.fixed(
            rect.width.roundToInt().coerceAtLeast(0), rect.height.roundToInt().coerceAtLeast(0)))
        val surface = measured(0, frames.game)
        val pad = measured(1, frames.controls)
        val picture = overlayRect()?.translate(frames.game.left, frames.game.top) ?: frames.overlay
        val hud = measured(2, picture)
        val underlay = measured(9, frames.game)
        val capture = measured(10, picture)
        // Window chrome computes its own density. Retain its composition with finite dimensions even during a
        // zero-size host transition; the outer screen clips it and no zero-size companion is ever placed.
        // Skip measuring the companion entirely while closed and not animating.
        val showPanel = w > 0 && h > 0 && (frames.companionShown || !portrait.enabled && side.enabled && reveal > 0f)
        val panel = if (showPanel) items[3].measure(Constraints.fixed(frames.companion.width.roundToInt().coerceAtLeast(64),
            frames.companion.height.roundToInt().coerceAtLeast(64))) else null
        val overlayTop = screenOverlayTop().coerceIn(0, h)
        val overlay = measured(8, Rect(0f, overlayTop.toFloat(), full.right, full.bottom))
        val gap = (12 * density).roundToInt()
        val slide = if (!portrait.enabled && !side.isWindow) ((frames.companion.width + handle.width + bleed.right) * (1f - reveal)).roundToInt() else 0
        val panelLeft = frames.companion.left.roundToInt() + slide
        fun chromeRect(x: Int, y: Int, width: Int, height: Int) = Rect(x.toFloat(), y.toFloat(), (x + width).toFloat(), (y + height).toFloat())
        val gripRect = chromeRect((w - grip.width) / 2, frames.portrait?.gripTop ?: 0, grip.width, grip.height)
        val handleRect = chromeRect(panelLeft - handle.width, gap, handle.width, handle.height)
        val closeRect = chromeRect(panelLeft - close.width, h - gap - close.height, close.width, close.height)
        val openRect = chromeRect(w - open.width, if (state.tabRaised) gap else h - gap - open.height, open.width, open.height)
        val chrome = listOf(gripRect, handleRect, closeRect, openRect).filter { it.width > 0 && it.height > 0 }.map {
            val dx = ((minimum.width.toPx() - it.width) / 2).coerceAtLeast(0f)
            val dy = ((minimum.height.toPx() - it.height) / 2).coerceAtLeast(0f)
            Rect((it.left - dx).coerceIn(0f, w.toFloat()), (it.top - dy).coerceIn(0f, h.toFloat()),
                (it.right + dx).coerceIn(0f, w.toFloat()), (it.bottom + dy).coerceIn(0f, h.toFloat()))
        }
        reserved[0] = chrome
        layout(w, h) {
            surface.place(frames.game.left.roundToInt(), frames.game.top.roundToInt())
            underlay.place(frames.game.left.roundToInt(), frames.game.top.roundToInt())
            // Placed later = drawn and hit above: the controls over the HUD only, still under the companion and pop-ups.
            // In Tabletop BOTTOM SIDES, the companion / DS touch screen sits between the left/right thumb controls on
            // the same half: with [tabletopPanelUnderControls] the panel goes under the pad (with passMisses) so controls
            // are never hidden by it.
            val padX = frames.controls.left.roundToInt()
            val padY = frames.controls.top.roundToInt()
            val panelUnderControls = tabletopPanelUnderControls && portrait.enabled && portrait.hinge != null && portrait.controlsBelowHinge
            if (panelUnderControls) panel?.place(panelLeft, frames.companion.top.roundToInt())
            if (controlsOnTop()) {
                hud.place(picture.left.roundToInt(), picture.top.roundToInt())
                pad.place(padX, padY)
            } else {
                pad.place(padX, padY)
                hud.place(picture.left.roundToInt(), picture.top.roundToInt())
            }
            if (!panelUnderControls) panel?.place(panelLeft, frames.companion.top.roundToInt())
            grip.place(gripRect.left.roundToInt(), gripRect.top.roundToInt())
            handle.place(handleRect.left.roundToInt(), handleRect.top.roundToInt())
            close.place(closeRect.left.roundToInt(), closeRect.top.roundToInt())
            open.place(openRect.left.roundToInt(), openRect.top.roundToInt())
            overlay.place(0, overlayTop)
            capture.place(picture.left.roundToInt(), picture.top.roundToInt())
            onFrames(frames, chrome)
        }
    }
}
