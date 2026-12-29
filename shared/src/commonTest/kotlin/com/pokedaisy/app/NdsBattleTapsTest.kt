package com.pokedaisy.app

import com.pokedaisy.app.companion.data.BATTLE_INPUT_ACTION_SELECT
import com.pokedaisy.app.companion.data.BATTLE_INPUT_BAG_OPEN
import com.pokedaisy.app.companion.data.BATTLE_INPUT_BUSY
import com.pokedaisy.app.companion.data.BATTLE_INPUT_MOVE_SELECT
import com.pokedaisy.app.companion.data.BATTLE_INPUT_PARTY_OPEN
import com.pokedaisy.app.companion.data.BATTLE_INPUT_TARGET_SELECT
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** BATTLE BUTTONS on a DS game: the stylus taps a pick makes, frame by frame. */
class NdsBattleTapsTest {
    /** Each frame's stylus: (x, y) while down, null while up. */
    private val frames = mutableListOf<Pair<Int, Int>?>()
    private val taps = NdsBattleTaps { down, x, y -> frames += if (down) x to y else null }

    private fun run(n: Int) = repeat(n) { taps.tick() }

    /** The places the stylus went down, in order (a press held for several frames counts once). */
    private fun presses(): List<Pair<Int, Int>> =
        frames.withIndex().filter { (i, f) -> f != null && frames.getOrNull(i - 1) != f }.map { it.value!! }

    // Origin HeartGold drops a tap made while its panel slides in, so the pick had to be made again.
    @Test
    fun aPickWaitsForAPanelThatTakesNoTapYet() {
        var ready = false
        taps.takesTaps = { ready }
        taps.onState(BATTLE_INPUT_ACTION_SELECT)
        taps.selectMove(2)
        run(40)
        assertEquals(emptyList(), presses())
        ready = true
        run(5)
        assertEquals(listOf(128 to 90), presses())
        ready = false
        taps.onState(BATTLE_INPUT_MOVE_SELECT)
        run(20)
        assertEquals(listOf(128 to 90), presses())
        ready = true
        run(5)
        assertEquals(listOf(128 to 90, 64 to 113), presses())
        assertFalse(taps.busy)
    }

    // The second of two quick taps on a move: the panel it was for has gone, and its place is FIGHT on the next one.
    @Test
    fun aPickWaitingForAPanelThatWentIsDropped() {
        var ready = false
        taps.takesTaps = { ready }
        taps.onState(BATTLE_INPUT_MOVE_SELECT)
        taps.selectMove(0)
        run(3)
        taps.onState(BATTLE_INPUT_ACTION_SELECT)
        ready = true
        run(20)
        assertEquals(emptyList(), presses())
        assertFalse(taps.busy)
    }

    // A ready mark that never shows must not leave the battle buttons dead.
    @Test
    fun aPanelThatNeverSaysItIsReadyIsTappedAnyway() {
        taps.takesTaps = { false }
        taps.onState(BATTLE_INPUT_MOVE_SELECT)
        taps.selectMove(0)
        run(200)
        assertEquals(1, presses().size)
        assertFalse(taps.busy)
    }

    @Test
    fun aMoveIsFightThenItsCardOnceThePanelIsUp() {
        taps.onState(BATTLE_INPUT_ACTION_SELECT)
        taps.selectMove(2)
        assertTrue(taps.busy)
        run(20)
        // FIGHT pressed, then nothing until the battle reports the move panel.
        assertEquals(listOf(128 to 90), presses())
        taps.onState(BATTLE_INPUT_MOVE_SELECT)
        run(20)
        assertEquals(listOf(128 to 90, 64 to 113), presses())
        assertFalse(taps.busy)
    }

    @Test
    fun withThePanelUpOnlyTheCard() {
        taps.onState(BATTLE_INPUT_MOVE_SELECT)
        taps.selectMove(1)
        run(10)
        assertEquals(listOf(192 to 42), presses())
    }

    @Test
    fun actionsAndTheirPlaces() {
        taps.onState(BATTLE_INPUT_ACTION_SELECT)
        for (i in 1..3) {
            taps.selectAction(i)
            run(10)
        }
        assertEquals(listOf(40 to 170, 215 to 170, 128 to 170), presses())
    }

    @Test
    fun nothingWhileTheTurnPlaysAndAPanelThatNeverComesGivesUp() {
        taps.onState(BATTLE_INPUT_BUSY)
        taps.selectAction(3)
        assertFalse(taps.busy)
        taps.onState(BATTLE_INPUT_ACTION_SELECT)
        taps.selectMove(0)
        run(200)
        assertEquals(listOf(128 to 90), presses())
        assertFalse(taps.busy)
    }

    @Test
    fun blackAndWhitePressTheirOwnButtons() {
        taps.layout = NdsBattleTaps.layoutFor("IRBO")
        taps.onState(BATTLE_INPUT_ACTION_SELECT)
        for (i in 1..3) {
            taps.selectAction(i)
            run(10)
        }
        taps.onState(BATTLE_INPUT_MOVE_SELECT)
        taps.selectMove(3)
        run(10)
        taps.back()
        run(10)
        assertEquals(listOf(30 to 172, 222 to 172, 128 to 178, 191 to 104, 230 to 175), presses())
        assertEquals(NdsBattleTaps.GEN5, NdsBattleTaps.layoutFor("IRAO"))
        assertEquals(NdsBattleTaps.GEN5, NdsBattleTaps.layoutFor("IREO"))
        assertEquals(NdsBattleTaps.PLATINUM, NdsBattleTaps.layoutFor("CPUE"))
        for (code in listOf("ADAE", "ADAI", "APAI", "CPUI")) assertEquals(NdsBattleTaps.PLATINUM, NdsBattleTaps.layoutFor(code))
        assertEquals(NdsBattleTaps.PLATINUM, NdsBattleTaps.layoutFor("APAE"))
        assertEquals(NdsBattleTaps.HEARTGOLD, NdsBattleTaps.layoutFor("IPKE"))
    }

    // The companion's BACK on HeartGold's bag or party: an arrow tapped while the screen fades in is dropped.
    @Test
    fun backClosesHeartGoldsBagAndPartyOnceTheyTakeATouch() {
        taps.layout = NdsBattleTaps.layoutFor("IPKE")
        taps.onState(BATTLE_INPUT_BAG_OPEN)
        taps.back()
        run(59)
        // The screen still fading in: no touch yet.
        assertEquals(emptyList<Pair<Int, Int>>(), presses())
        run(10)
        assertEquals(listOf(236 to 172), presses())
        // Up long enough already: at once.
        taps.onState(BATTLE_INPUT_ACTION_SELECT)
        taps.onState(BATTLE_INPUT_PARTY_OPEN)
        run(80)
        taps.back(); run(6)
        assertEquals(listOf(236 to 172, 236 to 172), presses())
        assertEquals(NdsBattleTaps.HEARTGOLD, NdsBattleTaps.layoutFor("IPKJ"))
        assertEquals(NdsBattleTaps.HEARTGOLD, NdsBattleTaps.layoutFor("IPGE"))
    }

    // The arrow is where the command panel has POKéMON: a BACK still waiting when the bag closes (B on the device) would
    // open the party.
    @Test
    fun backWaitingForTheBagLeavesTheCommandPanelAlone() {
        taps.layout = NdsBattleTaps.HEARTGOLD
        taps.onState(BATTLE_INPUT_BAG_OPEN)
        taps.back()
        run(20)
        taps.onState(BATTLE_INPUT_ACTION_SELECT)
        run(60)
        assertEquals(emptyList<Pair<Int, Int>>(), presses())
        assertFalse(taps.busy)
    }

    // Platinum's bag and party screen close by HeartGold's arrow (headless, 2026-12-15).
    @Test
    fun platinumsBackClosesTheBag() {
        taps.layout = NdsBattleTaps.layoutFor("CPUE")
        taps.onState(BATTLE_INPUT_BAG_OPEN)
        taps.back(); run(100)
        assertEquals(listOf(236 to 172), presses())
    }

    // LAST BALL on Platinum (headless, 2026-12-15): BAG, the bag's fade, then its pocket, the ball's panel and USE, each screen
    // given time to slide in; or LAST USED ITEM and USE.
    @Test
    fun lastBallOpensTheBagAndUsesTheBall() {
        taps.layout = NdsBattleTaps.layoutFor("CPUE")
        taps.onState(BATTLE_INPUT_ACTION_SELECT)
        taps.throwBall(com.pokedaisy.app.companion.data.DsBallThrow.Slot(1))
        run(20)
        assertEquals(listOf(40 to 170), presses())
        taps.onState(BATTLE_INPUT_BAG_OPEN)
        run(50)
        // Still fading in: nothing yet.
        assertEquals(listOf(40 to 170), presses())
        run(300)
        assertEquals(listOf(40 to 170, 192 to 43, 192 to 31, 104 to 172), presses())
        assertFalse(taps.busy)
        frames.clear()
        taps.onState(BATTLE_INPUT_ACTION_SELECT)
        taps.throwBall(com.pokedaisy.app.companion.data.DsBallThrow.LastUsed)
        run(10)
        taps.onState(BATTLE_INPUT_BAG_OPEN)
        run(300)
        assertEquals(listOf(40 to 170, 104 to 172, 104 to 172), presses())
        // HeartGold's bag has the same places, and so has Black / White's (its BAG button elsewhere).
        frames.clear()
        taps.layout = NdsBattleTaps.layoutFor("IPKE")
        taps.onState(BATTLE_INPUT_ACTION_SELECT)
        taps.throwBall(com.pokedaisy.app.companion.data.DsBallThrow.LastUsed)
        run(10)
        taps.onState(BATTLE_INPUT_BAG_OPEN)
        run(300)
        assertEquals(listOf(40 to 170, 104 to 172, 104 to 172), presses())
        frames.clear()
        taps.layout = NdsBattleTaps.layoutFor("IRBO")
        taps.onState(BATTLE_INPUT_ACTION_SELECT)
        taps.throwBall(com.pokedaisy.app.companion.data.DsBallThrow.Slot(0))
        run(10)
        taps.onState(BATTLE_INPUT_BAG_OPEN)
        run(400)
        assertEquals(listOf(30 to 172, 192 to 43, 64 to 31, 104 to 172), presses())
    }

    @Test
    fun theCardWaitsForThePanelToStayUp() {
        // Black / White's move panel reports itself for a few frames between its two slides: not long enough to tap.
        taps.onState(BATTLE_INPUT_ACTION_SELECT)
        taps.selectMove(0)
        run(10)
        taps.onState(BATTLE_INPUT_MOVE_SELECT)
        run(3)
        taps.onState(BATTLE_INPUT_BUSY)
        run(6)
        assertEquals(listOf(128 to 90), presses())
        taps.onState(BATTLE_INPUT_MOVE_SELECT)
        run(10)
        assertEquals(listOf(128 to 90, 64 to 42), presses())
    }

    @Test
    fun aSwitchIsPokemonThenThePanelOnceTheScreenTakesTouchesThenShift() {
        taps.onState(BATTLE_INPUT_ACTION_SELECT)
        taps.switchTo(3)
        run(20)
        assertEquals(listOf(215 to 170), presses())
        // The party screen reported up: its panels wait out its fade (60 frames) before the panel, then SHIFT.
        taps.onState(BATTLE_INPUT_PARTY_OPEN)
        run(55)
        assertEquals(listOf(215 to 170), presses())
        run(30)
        assertEquals(listOf(215 to 170, 192 to 71, 128 to 80), presses())
        // The battle went on: no second try.
        taps.onState(BATTLE_INPUT_BUSY)
        run(100)
        assertEquals(3, presses().size)
        assertFalse(taps.busy)
    }

    @Test
    fun aSwitchTheScreenDroppedIsTriedOnceMore() {
        taps.onState(BATTLE_INPUT_PARTY_OPEN) // the player opened the party screen in the game: just the panel and SHIFT
        taps.switchTo(1)
        run(200)
        assertEquals(listOf(192 to 23, 128 to 80, 192 to 23, 128 to 80), presses())
        assertFalse(taps.busy)
    }

    @Test
    fun gen5SwitchWaitsLongerForItsPartyScreen() {
        // Black 2's (headless): POKéMON at its own place, then the party screen's panel only 75 frames after it's reported
        // up (a panel at 65 / 66 frames after POKéMON was lost or opened another page), then SHIFT at HeartGold's places.
        taps.layout = NdsBattleTaps.layoutFor("IREO")
        taps.onState(BATTLE_INPUT_ACTION_SELECT)
        taps.switchTo(2)
        run(10)
        assertEquals(listOf(222 to 172), presses())
        taps.onState(BATTLE_INPUT_PARTY_OPEN)
        run(70)
        assertEquals(listOf(222 to 172), presses())
        run(30)
        assertEquals(listOf(222 to 172, 64 to 71, 128 to 80), presses())
        taps.onState(BATTLE_INPUT_BUSY)
        run(100)
        assertFalse(taps.busy)
    }

    // HeartGold dropped a box tapped in the screen's first frames (it slides in), and headless every tap 6+ frames after
    // the move's landed: a pick that comes at once waits for the screen to settle.
    @Test
    fun aDoubleBattlesTargetWaitsForItsScreenThenTapsItsBox() {
        taps.layout = NdsBattleTaps.layoutFor("IPKE")
        taps.onState(BATTLE_INPUT_TARGET_SELECT)
        taps.selectTarget(1)
        run(6)
        assertEquals(emptyList(), presses())
        run(10)
        assertEquals(listOf(192 to 39), presses())
        assertFalse(taps.busy)
        // CANCEL goes back to the moves.
        taps.back()
        run(10)
        assertEquals(listOf(192 to 39, 128 to 175), presses())
    }

    @Test
    fun blacksTargetsAreItsOwnPlaces() {
        for (code in listOf("IRBO", "IRDO", "IMWE")) {
            frames.clear()
            taps.layout = NdsBattleTaps.layoutFor(code)
            taps.onState(BATTLE_INPUT_TARGET_SELECT)
            for (box in 0..3) { taps.selectTarget(box); run(20) }
            taps.back()
            run(20)
            assertEquals(listOf(63 to 45, 191 to 45, 63 to 92, 191 to 92, 230 to 175), presses(), code)
        }
    }

    @Test
    fun noTargetsWhereTheyArentMapped() {
        taps.layout = NdsBattleTaps.GEN4
        taps.onState(BATTLE_INPUT_TARGET_SELECT)
        taps.selectTarget(0)
        run(20)
        assertEquals(emptyList(), presses())
    }

    @Test
    fun cancelLiftsStylusAndClearsPendingSteps() {
        taps.onState(BATTLE_INPUT_ACTION_SELECT)
        taps.selectAction(0)
        run(2)
        assertTrue(taps.busy)
        assertEquals(128 to 90, frames.last())
        taps.cancel()
        assertFalse(taps.busy)
        assertEquals(null, frames.last())
    }

    @Test
    fun picksAttemptedDuringHoldAreDiscardedAndDoNotReplayAfterRelease() {
        taps.onState(BATTLE_INPUT_ACTION_SELECT)
        taps.selectAction(0)
        run(2)
        assertTrue(taps.busy)
        assertEquals(128 to 90, frames.last())

        // Entering hold cancels in-flight tap and lifts stylus immediately.
        taps.setHeld(true)
        assertFalse(taps.busy)
        assertEquals(null, frames.last())

        // Action picked while held is discarded immediately and never replays after hold release.
        frames.clear()
        taps.selectAction(1)
        assertFalse(taps.busy)
        run(5)
        assertTrue(frames.isEmpty())

        taps.setHeld(false)
        run(10)
        assertTrue(frames.isEmpty(), "Discarded hold pick must not replay after hold ends")

        // Fresh pick after hold release runs normally.
        taps.selectAction(2)
        assertTrue(taps.busy)
        run(6)
        assertEquals(listOf(215 to 170), presses())
    }
}
