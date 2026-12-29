package com.pokedaisy.app

import com.pokedaisy.app.companion.data.GameField
import kotlinx.coroutines.flow.MutableStateFlow
import kotlin.concurrent.Volatile

/**
 * Multiplatform DS field-state flow and transition-hold tracker matching Android `EmulatorEngine.watchScreens()` and
 * `stepDsHold()` bit-for-bit.
 *
 * Fed on the emulator thread once per frame:
 * - [stepHold] runs immediately after `runFrame()` (before staging/publishing the frame) so the first faded frame is
 *   never shown.
 * - [observeField] updates the debounced DS UI flows ([dsTouchWanted], [dsMenuScreen], [dsMenuApp], [dsWideScene],
 *   [dsDark], [dsTouchBlank]) from `pk_nds_field_bits()`.
 */
class DsFieldStateTracker(
    val hold: DsTransitionHold = DsTransitionHold(),
) {
    val dsTouchWanted = MutableStateFlow(false)
    val dsMenuScreen = MutableStateFlow(false)
    val dsMenuApp = MutableStateFlow(false)
    /** The touch screen has something to look at while the player walks ([GameField.TOUCH_BESIDE]). */
    val dsTouchBeside = MutableStateFlow(false)
    val dsWideScene = MutableStateFlow(true)
    val dsDark = MutableStateFlow(false)
    val dsTouchBlank = MutableStateFlow(false)
    val dsHolding = MutableStateFlow(false)

    @Volatile var dsHeld: Boolean = false
        private set
    @Volatile var dsHeldFast: Boolean = false
        private set

    private var darkBefore = false
    private var fadeSeen = false
    private var fadeFrames = 0
    private var litFrames = 0
    private var touchFrames = 0
    private var menuFrames = 0
    private var appFrames = 0
    private var besideFrames = 0
    private var wideFrames = 0
    private var plainTopFrames = 0
    private var inFlowCached = false

    /** Runs right after `runFrame()`, before staging/publishing the frame. Returns true if the hold changed state. */
    fun stepHold(fade: Int, fieldState: Int, quickLoads: Boolean): Boolean {
        val held = hold.step(
            fade = fade,
            state = fieldState,
            inFlow = inFlowCached,
            on = quickLoads,
        )
        dsHeldFast = held && hold.fast
        if (held == dsHeld) return false
        dsHeld = held
        dsHolding.value = held
        return true
    }

    /** Updates all DS field-state flows from [fieldState] (`pk_nds_field_bits()`). */
    fun observeField(fieldState: Int, battleMenuFloats: Boolean) {
        val dark = fieldState and GameField.DARK_TOP != 0 && fieldState and GameField.DARK_BOTTOM != 0
        val bottomDark = fieldState and GameField.DARK_BOTTOM != 0
        // A menu screen's top half still black with its touch screen lit: the rest of a fade, for a moment. Longer, it's a
        // page that leaves the top screen one colour (HeartGold's phrase picker, Primo in Violet City: a plain yellow):
        // covered for good, the overworld's picture and the loader sat over a game that was waiting for a tap (PD-ERKNB5).
        val topDark = dsMenuScreen.value && fieldState and GameField.DARK_TOP != 0
        plainTopFrames = if (topDark && !bottomDark) plainTopFrames + 1 else 0
        val covered = dark || topDark && plainTopFrames < PLAIN_TOP_FRAMES
        if (dsDark.value != covered) dsDark.value = covered
        if (dsTouchBlank.value != bottomDark) dsTouchBlank.value = bottomDark
        val afterDark = darkBefore && !dark
        darkBefore = dark
        if (dark) return

        var want = fieldState and GameField.TOUCH != 0 ||
            battleMenuFloats && fieldState and GameField.TOUCH_BATTLE_MENU != 0
        val fades = fieldState and GameField.TOUCH_FADES != 0
        if (fades && dsTouchWanted.value && bottomDark) {
            dsTouchWanted.value = false
            inFlowCached = dsMenuScreen.value || dsMenuApp.value
            touchFrames = 0
            fadeSeen = true
            fadeFrames = 0
            litFrames = 0
        }
        if (want && !dsTouchWanted.value && fades) {
            if (bottomDark) {
                fadeSeen = true
                litFrames = 0
            } else {
                litFrames++
            }
            fadeFrames++
            if (!(fadeSeen && litFrames >= FADE_LIT_FRAMES) && fadeFrames < FADE_WAIT_FRAMES) {
                want = false
            }
        } else if (!want) {
            fadeSeen = false
            fadeFrames = 0
            litFrames = 0
        }

        val menu = fieldState and GameField.MENU != 0 &&
            fieldState and (GameField.BATTLE or GameField.TOUCH_ONLY or GameField.TOP_ONLY) == 0
        val app = fieldState and GameField.MENU != 0 && fieldState and GameField.BATTLE == 0
        val wide = fieldState and (GameField.SCREEN or GameField.BATTLE or GameField.STAGE) != 0

        fun settle(flow: MutableStateFlow<Boolean>, v: Boolean, frames: Int): Int {
            if (v == flow.value) return 0
            val n = frames + 1
            if (afterDark || n >= (if (v) TOUCH_ON_FRAMES else TOUCH_OFF_FRAMES)) {
                flow.value = v
                return 0
            }
            return n
        }

        touchFrames = settle(dsTouchWanted, want, touchFrames)
        if (dsTouchWanted.value) {
            fadeSeen = false
            fadeFrames = 0
            litFrames = 0
        }
        menuFrames = settle(dsMenuScreen, menu, menuFrames)
        appFrames = settle(dsMenuApp, app, appFrames)
        besideFrames = settle(dsTouchBeside, fieldState and GameField.TOUCH_BESIDE != 0, besideFrames)
        wideFrames = settle(dsWideScene, wide, wideFrames)
        inFlowCached = dsTouchWanted.value || dsMenuScreen.value || dsMenuApp.value
    }

    /** Ends any active transition hold (core start/stop, state load, or stage change). */
    fun endHold() {
        hold.release()
        dsHeld = false
        dsHeldFast = false
        dsHolding.value = false
    }

    /** Resets all flows and counters to initial defaults (new game / teardown). */
    fun reset() {
        endHold()
        dsTouchWanted.value = false
        dsMenuScreen.value = false
        dsMenuApp.value = false
        dsTouchBeside.value = false
        dsWideScene.value = true
        dsDark.value = false
        dsTouchBlank.value = false
        darkBefore = false
        fadeSeen = false
        fadeFrames = 0
        litFrames = 0
        touchFrames = 0
        menuFrames = 0
        appFrames = 0
        wideFrames = 0
        plainTopFrames = 0
        inFlowCached = false
    }

    companion object {
        /** Frames the game wants its touch screen before it floats in, and frames without before it goes. */
        const val TOUCH_ON_FRAMES = 2
        const val TOUCH_OFF_FRAMES = 6

        /** A menu screen's top screen one colour this long, its touch screen lit: the page's own, not a fade. */
        const val PLAIN_TOP_FRAMES = 45

        /** [GameField.TOUCH_FADES]: frames to wait for the new touch screen's fade before floating it in anyway. */
        const val FADE_WAIT_FRAMES = 90

        /** ...and frames it must stay lit first: the battle's own redraw between the bag and its commands lasts 5. */
        const val FADE_LIT_FRAMES = 12
    }
}
