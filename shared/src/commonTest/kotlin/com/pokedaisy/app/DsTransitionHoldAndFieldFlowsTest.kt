package com.pokedaisy.app

import com.pokedaisy.app.companion.data.GameField
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Multiplatform tests for [DsTransitionHold] and [DsFieldStateTracker] (runs on both JVM and iOS simulator). */
class DsTransitionHoldAndFieldFlowsTest {
    @Test
    fun transitionHoldHoldsThroughFadeAndBlackThenReleasesAfterLitRun() {
        val hold = DsTransitionHold()
        // Touch-only fade first: held, but not fast (keeps game speed and audio).
        assertTrue(hold.step(fade = 0x0400, state = 0, inFlow = true, on = true))
        assertTrue(hold.holding)
        assertFalse(hold.fast)

        // Top screen starts fading too: escalates to fast.
        assertTrue(hold.step(fade = 0x0804, state = 0, inFlow = true, on = true))
        assertTrue(hold.fast)

        // Both screens black for 10 frames.
        val black = GameField.DARK_TOP or GameField.DARK_BOTTOM
        repeat(10) {
            assertTrue(hold.step(fade = 0x1010, state = black, inFlow = true, on = true))
        }

        // Next screen lit (even if top screen stays flat color like Black 2 party): holds LIT_FRAMES - 1, releases on LIT_FRAMES.
        repeat(DsTransitionHold.LIT_FRAMES - 1) {
            assertTrue(hold.step(fade = 0, state = GameField.DARK_TOP, inFlow = true, on = true))
        }
        assertFalse(hold.step(fade = 0, state = GameField.DARK_TOP, inFlow = true, on = true))
        assertFalse(hold.holding)
        assertFalse(hold.fast)
    }

    @Test
    fun transitionHoldGuardsBattleFlowShadeCapAndStageOff() {
        val hold = DsTransitionHold()
        // Never outside a menu flow or during battle.
        assertFalse(hold.step(fade = 0x0404, state = 0, inFlow = false, on = true))
        assertFalse(hold.step(fade = 0x0404, state = GameField.BATTLE, inFlow = true, on = true))

        // Partial shade held still is not a transition -> blocks until cleared.
        var still = 0
        while (hold.step(fade = 0x0606, state = 0, inFlow = true, on = true)) still++
        assertEquals(DsTransitionHold.STILL_FRAMES, still)
        assertFalse(hold.step(fade = 0x0606, state = 0, inFlow = true, on = true))
        assertFalse(hold.step(fade = 0, state = 0, inFlow = true, on = true))
        assertTrue(hold.step(fade = 0x0202, state = 0, inFlow = true, on = true))

        // Turning stage off releases immediately.
        assertFalse(hold.step(fade = 0x0404, state = 0, inFlow = true, on = false))

        // MAX_FRAMES cap prevents stuck holds.
        val capped = DsTransitionHold()
        val black = GameField.DARK_TOP or GameField.DARK_BOTTOM
        var count = 0
        while (capped.step(fade = 0x1010, state = black, inFlow = true, on = true)) count++
        assertEquals(DsTransitionHold.MAX_FRAMES, count)
        assertFalse(capped.step(fade = 0x1010, state = black, inFlow = true, on = true))
    }

    @Test
    fun transitionHoldReleasesAfterHalfLitWhenOnlyTopScreenIsLit() {
        val hold = DsTransitionHold()
        assertTrue(hold.step(fade = 0x0404, state = 0, inFlow = true, on = true))
        repeat(DsTransitionHold.HALF_LIT_FRAMES - 1) {
            assertTrue(hold.step(fade = 0, state = GameField.DARK_BOTTOM, inFlow = true, on = true))
        }
        assertFalse(hold.step(fade = 0, state = GameField.DARK_BOTTOM, inFlow = true, on = true))
    }

    @Test
    fun fieldTrackerDebouncesFlowsHoldsAcrossDarkAndResolvesImmediatelyAfterDark() {
        val tracker = DsFieldStateTracker()
        assertFalse(tracker.dsTouchWanted.value)
        assertFalse(tracker.dsMenuScreen.value)
        assertFalse(tracker.dsMenuApp.value)
        assertTrue(tracker.dsWideScene.value)

        // TOUCH requires TOUCH_ON_FRAMES consecutive frames to turn on.
        tracker.observeField(GameField.SCREEN or GameField.TOUCH, battleMenuFloats = false)
        assertFalse(tracker.dsTouchWanted.value)
        tracker.observeField(GameField.SCREEN or GameField.TOUCH, battleMenuFloats = false)
        assertTrue(tracker.dsTouchWanted.value)

        // Turning off requires TOUCH_OFF_FRAMES consecutive frames.
        repeat(DsFieldStateTracker.TOUCH_OFF_FRAMES - 1) {
            tracker.observeField(GameField.SCREEN, battleMenuFloats = false)
            assertTrue(tracker.dsTouchWanted.value)
        }
        tracker.observeField(GameField.SCREEN, battleMenuFloats = false)
        assertFalse(tracker.dsTouchWanted.value)

        // Open a touch menu, then go dark (both screens black): flows stay held while dark.
        repeat(DsFieldStateTracker.TOUCH_ON_FRAMES) {
            tracker.observeField(GameField.SCREEN or GameField.TOUCH, battleMenuFloats = false)
        }
        assertTrue(tracker.dsTouchWanted.value)

        val dark = GameField.DARK_TOP or GameField.DARK_BOTTOM
        tracker.observeField(dark, battleMenuFloats = false)
        assertTrue(tracker.dsDark.value)
        assertTrue(tracker.dsTouchBlank.value)
        assertTrue(tracker.dsTouchWanted.value) // held through black

        // First lit frame after dark decides all flows immediately (no debounce delay).
        tracker.observeField(GameField.MENU, battleMenuFloats = false)
        assertFalse(tracker.dsDark.value)
        assertFalse(tracker.dsTouchWanted.value)
        assertTrue(tracker.dsMenuScreen.value)
        assertTrue(tracker.dsMenuApp.value)
        assertFalse(tracker.dsWideScene.value)
    }

    @Test
    fun theDowsingMachineSitsBesideTheGameUntilItsPutAway() {
        val tracker = DsFieldStateTracker()
        repeat(DsFieldStateTracker.TOUCH_ON_FRAMES) {
            tracker.observeField(GameField.SCREEN or GameField.TOUCH_BESIDE, battleMenuFloats = false)
        }
        assertTrue(tracker.dsTouchBeside.value)
        assertFalse(tracker.dsTouchWanted.value) // not over the dimmed game: the player walks with it
        repeat(DsFieldStateTracker.TOUCH_OFF_FRAMES) { tracker.observeField(GameField.SCREEN, battleMenuFloats = false) }
        assertFalse(tracker.dsTouchBeside.value)
    }

    /** HeartGold's phrase picker (Primo, PD-ERKNB5): its top screen stays plain yellow, its touch screen waits for a tap. */
    @Test
    fun aMenuScreenWithAPlainTopIsCoveredOnlyForAMoment() {
        val tracker = DsFieldStateTracker()
        val page = GameField.MENU or GameField.LOCKED or GameField.TOUCH or GameField.DARK_TOP
        tracker.observeField(GameField.DARK_TOP or GameField.DARK_BOTTOM, battleMenuFloats = false)
        tracker.observeField(page, battleMenuFloats = false)
        assertTrue(tracker.dsMenuScreen.value)
        repeat(DsFieldStateTracker.PLAIN_TOP_FRAMES - 1) {
            tracker.observeField(page, battleMenuFloats = false)
            assertTrue(tracker.dsDark.value)
        }
        tracker.observeField(page, battleMenuFloats = false)
        assertFalse(tracker.dsDark.value)
        assertTrue(tracker.dsMenuScreen.value)
        // The black on the way out is a wait again.
        tracker.observeField(GameField.DARK_TOP or GameField.DARK_BOTTOM, battleMenuFloats = false)
        assertTrue(tracker.dsDark.value)
    }

    @Test
    fun fieldTrackerHandlesTouchOnlyTopOnlyAndBattleFadeRules() {
        val tracker = DsFieldStateTracker()
        // TOUCH_ONLY menu page: dsMenuApp true, dsMenuScreen false (floats alone over overworld).
        repeat(DsFieldStateTracker.TOUCH_ON_FRAMES) {
            tracker.observeField(GameField.MENU or GameField.TOUCH or GameField.TOUCH_ONLY, battleMenuFloats = false)
        }
        assertTrue(tracker.dsTouchWanted.value)
        assertTrue(tracker.dsMenuApp.value)
        assertFalse(tracker.dsMenuScreen.value)

        // TOP_ONLY menu page (Platinum party/options): dsMenuScreen false, dsMenuApp true.
        tracker.reset()
        repeat(DsFieldStateTracker.TOUCH_ON_FRAMES) {
            tracker.observeField(GameField.MENU or GameField.TOP_ONLY, battleMenuFloats = false)
        }
        assertFalse(tracker.dsMenuScreen.value)
        assertTrue(tracker.dsMenuApp.value)

        // Battle bag/party with TOUCH_FADES: waits for bottomDark then FADE_LIT_FRAMES lit frames, ends on first dark.
        tracker.reset()
        val bagFades = GameField.BATTLE or GameField.TOUCH or GameField.TOUCH_FADES
        tracker.observeField(bagFades or GameField.DARK_BOTTOM, battleMenuFloats = false)
        assertFalse(tracker.dsTouchWanted.value)
        repeat(DsFieldStateTracker.FADE_LIT_FRAMES - 1) {
            tracker.observeField(bagFades, battleMenuFloats = false)
            assertFalse(tracker.dsTouchWanted.value)
        }
        repeat(DsFieldStateTracker.TOUCH_ON_FRAMES) {
            tracker.observeField(bagFades, battleMenuFloats = false)
        }
        assertTrue(tracker.dsTouchWanted.value)

        // Closing bag: first dark bottom immediately drops dsTouchWanted.
        tracker.observeField(bagFades or GameField.DARK_BOTTOM, battleMenuFloats = false)
        assertFalse(tracker.dsTouchWanted.value)
    }

    @Test
    fun fieldTrackerHonorsBattleMenuFloatsAndStepHoldIntegration() {
        val tracker = DsFieldStateTracker()
        // TOUCH_BATTLE_MENU ignored when battleMenuFloats is false (DsBattleMenu handles it).
        repeat(DsFieldStateTracker.TOUCH_ON_FRAMES + 2) {
            tracker.observeField(GameField.BATTLE or GameField.TOUCH_BATTLE_MENU, battleMenuFloats = false)
        }
        assertFalse(tracker.dsTouchWanted.value)

        // Enabled when battleMenuFloats is true (BATTLE BUTTONS off or double battle).
        repeat(DsFieldStateTracker.TOUCH_ON_FRAMES) {
            tracker.observeField(GameField.BATTLE or GameField.TOUCH_BATTLE_MENU, battleMenuFloats = true)
        }
        assertTrue(tracker.dsTouchWanted.value)

        // stepHold triggers from active menu flow and updates dsHolding / dsHeld / dsHeldFast.
        tracker.reset()
        repeat(DsFieldStateTracker.TOUCH_ON_FRAMES) {
            tracker.observeField(GameField.SCREEN or GameField.TOUCH, battleMenuFloats = false)
        }
        assertTrue(tracker.stepHold(fade = 0x0404, fieldState = GameField.SCREEN or GameField.TOUCH, quickLoads = true))
        assertTrue(tracker.dsHeld)
        assertTrue(tracker.dsHeldFast)
        assertTrue(tracker.dsHolding.value)

        tracker.endHold()
        assertFalse(tracker.dsHeld)
        assertFalse(tracker.dsHeldFast)
        assertFalse(tracker.dsHolding.value)
    }
}
