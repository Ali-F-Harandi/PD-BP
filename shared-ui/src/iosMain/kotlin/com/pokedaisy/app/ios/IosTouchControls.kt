@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.pokedaisy.app.ios

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import com.pokedaisy.app.companion.GameActions
import com.pokedaisy.app.companion.TouchButton
import com.pokedaisy.app.companion.TouchStage
import com.pokedaisy.app.companion.ui.gamePanelLayout
import com.pokedaisy.app.companion.ui.TouchControls
import com.pokedaisy.app.companion.ui.TouchInput
import com.pokedaisy.app.companion.ui.decodeImage
import com.pokedaisy.app.core.PkApiCore
import com.pokedaisy.app.game.GameViewController

/** The host's native presentation/input bridge. Drawing, hit testing, settings and editing come from shared UI. */
internal class IosTouchControls(
    private val game: () -> GameViewController?,
    private val settings: () -> IosCompanionSettings?,
) {
    var placed by mutableStateOf<com.pokedaisy.app.companion.ui.TouchGeometry.Placed?>(null)
        private set
    var stage by mutableStateOf<TouchStage?>(null)
    private var editingGame: GameViewController? = null
    private val editor = com.pokedaisy.app.companion.ui.TouchEditorState(
        read = { IosTouchPreferences.style }, write = { IosTouchPreferences.style = it },
        closed = {
            releaseKeys()
            editingGame?.let { it.uiPaused = false; it.resume() }
            editingGame = null
        })

    @Composable fun EditorOverlay() = editor.Content()
    var actions: GameActions? = null
    var quickMenu: com.pokedaisy.app.companion.ui.QuickMenuState? = null
    var triggerQuickMenu: (Boolean) -> Unit = {}
    var coopGameKeys: (Int) -> Boolean = { false }
    var dsBattleKeys: (Int) -> Boolean = { false }
    private var covered by mutableStateOf<Rect?>(null)
    private var controlsBoundsInWindow: Rect? = null
    private var inputEpoch by mutableIntStateOf(0)
    var previewStage: ((Boolean) -> TouchStage?)? = null
    var beforeEdit: () -> Unit = {}

    /** Converts a window-coordinate rect (e.g. from [DsBattleMenu.onTapArea]) into local [TouchControls] coordinates. */
    fun coverInWindow(rect: Rect?) {
        val local = if (rect == null) null else controlsBoundsInWindow?.let { bounds ->
            rect.translate(-bounds.left, -bounds.top)
        } ?: rect
        if (covered != local) covered = local
    }

    /** Clearance (top, bottom) px of touch controls across columns `[left, right)` in [TouchControls] coordinates. */
    fun clearAcross(left: Float, right: Float): Pair<Int, Int> {
        val p = placed?.takeIf { IosTouchPreferences.visible } ?: return 0 to 0
        val over = p.items.filter { it.right > left && it.left < right }
        val top = over.filter { it.cy < p.h / 2 }.maxOfOrNull { it.bottom } ?: 0f
        val bottom = over.filter { it.cy >= p.h / 2 }.minOfOrNull { it.top }?.let { p.h - it } ?: 0f
        return top.toInt().coerceAtLeast(0) to bottom.toInt().coerceAtLeast(0)
    }

    fun releaseKeys() {
        inputEpoch++
        game()?.let { it.touchKeys = 0; it.touchTurbo = 0; it.touchButtonKeys = emptySet() }
        actions?.cancelTouch()
    }

    fun close() {
        actions?.clear()
        settings()?.actions = null
        actions = null
        covered = null
        controlsBoundsInWindow = null
        dsBattleKeys = { false }
        releaseKeys()
        editingGame = null
        editor.dismiss()
        stage = null
    }

    @Composable
    fun Controls(gameBoy: Boolean, portrait: Boolean, ds: Boolean = false, passMisses: Boolean = false, bottomAligned: Boolean = false, sideMarginPx: Float = 0f) {
        val input = remember {
            TouchInput(
                onKeys = { keys, turbo ->
                    if (!coopGameKeys(keys) && !dsBattleKeys(keys)) {
                        game()?.takeUnless { it.uiPaused }?.let { it.touchKeys = keys; it.touchTurbo = turbo }
                    }
                },
                onAction = ::action,
                onPress = { IosTouchPreferences.feel(IosTouchPreferences.style.vibration) })
        }
        DisposableEffect(Unit) { onDispose { placed = null; covered = null; controlsBoundsInWindow = null; releaseKeys() } }
        val unavailable = buildSet {
            if (game()?.expanded != true) add(TouchButton.ZOOM)
            if (ds) add(TouchButton.REWIND)
        }
        // Changing ownership cancels existing fingers; only a new DOWN may play after a modal closes.
        val style = IosTouchPreferences.drawingStyle.let {
            if (bottomAligned) it.copy(position = com.pokedaisy.app.companion.TouchPosition.BOTTOM) else it
        }
        key(inputEpoch) {
            TouchControls(
                style.forButtons(IosTouchPreferences.buttons - unavailable),
                portrait,
                input,
                Modifier.fillMaxSize().onGloballyPositioned { controlsBoundsInWindow = it.boundsInWindow() },
                gameAspect = if (ds) com.pokedaisy.app.companion.DsLayouts.ASPECT else if (gameBoy) 160f / 144 else 1.5f,
                gameBoy = gameBoy,
                ffOn = settings()?.let { it.ffActive || it.ffToggled } == true,   // ffToggled: a co-op shared speed past 1x too
                ds = ds,
                skin = IosTouchSkins.selected(gameBoy, ds = ds),
                onPlaced = { placed = it },
                unavailable = unavailable,
                covered = covered,
                passMisses = passMisses,
                sideMarginPx = sideMarginPx,
            )
        }
    }

    /** A hidden pad still has an editable stand-in, using the same layout with controls enabled. */
    fun readStage(): TouchStage? = stage?.let {
        previewStage?.invoke(false) ?: if (IosTouchPreferences.visible) it else
            gamePanelLayout(it.w, it.h, it.dp, gameBoy = it.gameBoy, underGame = IosTouchPreferences.underGame, style = IosTouchPreferences.style, ds = it.ds)
    }

    fun edit() {
        if (editor.isOpen) return
        val current = game() ?: return
        beforeEdit()
        val measured = readStage() ?: return
        releaseKeys()
        current.uiPaused = true
        current.pause()
        editingGame = current
        editor.open(measured, IosTouchPreferences.buttons, current.captureThumbnail()?.let(::decodeImage), drawBackdrop = true)
    }

    fun editStandalone(stage: TouchStage? = null) {
        if (stage != null) editor.open(stage, IosTouchPreferences.buttons, drawBackdrop = true)
    }

    private fun action(button: TouchButton, down: Boolean) {
        if (button == TouchButton.QUICK_MENU) {
            if (game()?.let { it.isRunning && !it.uiPaused && (!it.companionInputCaptured || quickMenu?.open == true) } == true)
                triggerQuickMenu(down)
            return
        }
        if (game()?.let { it.isRunning && !it.uiPaused && !it.companionInputCaptured } != true) return
        if (settings() == null || actions?.touch(button, down) == true) return
        when (button) {
            TouchButton.ZOOM -> if (down) settings()?.cycleZoom()
            TouchButton.X, TouchButton.Y -> game()?.let { g ->
                val code = if (button == TouchButton.X) com.pokedaisy.app.companion.data.KeyCodes.BUTTON_X
                    else com.pokedaisy.app.companion.data.KeyCodes.BUTTON_Y
                g.touchButtonKeys = if (down) g.touchButtonKeys + code else g.touchButtonKeys - code
            }
            else -> Unit
        }
    }
}
