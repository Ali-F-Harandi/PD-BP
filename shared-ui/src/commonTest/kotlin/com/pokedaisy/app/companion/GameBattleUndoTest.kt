package com.pokedaisy.app.companion

import com.pokedaisy.app.Prefs
import com.pokedaisy.app.companion.data.BATTLE_INPUT_ACTION_SELECT
import com.pokedaisy.app.companion.data.BATTLE_INPUT_BUSY
import com.pokedaisy.app.companion.data.BATTLE_INPUT_MOVE_SELECT
import com.pokedaisy.app.companion.data.BATTLE_INPUT_NONE
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class GameBattleUndoTest {
    private fun undo(on: Boolean = true) = GameBattleUndo(Prefs(PrefsCompanionSettingsTest.Store())).also { it.set(on) }

    /** One turn: the battle runs, then the action menu opens and the host writes the turn's state. */
    private fun GameBattleUndo.turn(slots: MutableList<Int>, allowed: Boolean = true) {
        onState(BATTLE_INPUT_BUSY, allowed)
        onState(BATTLE_INPUT_ACTION_SELECT, allowed)
        service { slots += it; true }
    }

    @Test
    fun countsTurnsAndGoesBackOneAtATime() {
        val u = undo()
        val written = mutableListOf<Int>()
        u.turn(written)
        assertEquals(0, u.turns, "At the first turn's menu there is nothing before it.")
        // Moving between the battle's menus is the same turn.
        u.onState(BATTLE_INPUT_MOVE_SELECT, true); u.service { error("not a new turn") }
        u.onState(BATTLE_INPUT_ACTION_SELECT, true); u.service { error("not a new turn") }
        u.turn(written)
        u.turn(written)
        assertEquals(listOf(0, 1, 2), written)
        assertEquals(2, u.turns)
        // At turn 3's menu, UNDO goes to turn 2's start.
        assertEquals(1, u.take())
        assertTrue(u.afterLoad())
        u.onState(BATTLE_INPUT_ACTION_SELECT, true); u.service { error("the loaded turn isn't a new one") }
        assertEquals(1, u.turns)
        assertEquals(0, u.take())
        assertTrue(u.afterLoad())
        u.onState(BATTLE_INPUT_ACTION_SELECT, true)
        assertEquals(0, u.turns)
        assertNull(u.take())
    }

    @Test
    fun midTurnUndoReturnsToThatTurnsStartAndTheRingKeepsThree() {
        val u = undo()
        val written = mutableListOf<Int>()
        repeat(5) { u.turn(written) }
        assertEquals(listOf(0, 1, 2, 0, 1), written)
        assertEquals(GameBattleUndo.MAX_TURNS - 1, u.turns)
        u.onState(BATTLE_INPUT_BUSY, true)
        assertEquals(GameBattleUndo.MAX_TURNS, u.turns)
        assertEquals(1, u.take(), "Mid-turn, UNDO loads the turn just picked.")
    }

    @Test
    fun anotherLoadTheBattlesEndAndDisallowedBattlesEmptyTheRing() {
        val u = undo()
        val written = mutableListOf<Int>()
        repeat(2) { u.turn(written) }
        assertFalse(u.afterLoad(), "Someone else's load")
        assertEquals(0, u.turns)
        repeat(2) { u.turn(written) }
        u.onState(BATTLE_INPUT_NONE, true)
        assertEquals(0, u.turns)
        repeat(2) { u.turn(written) }
        u.onState(BATTLE_INPUT_BUSY, false)
        assertEquals(0, u.turns)
        u.turn(written, allowed = false)
        assertEquals(0, u.turns)
    }

    @Test
    fun offOrAFailedCaptureNeverCounts() {
        val off = undo(on = false)
        off.turn(mutableListOf()); off.turn(mutableListOf())
        assertEquals(0, off.turns)
        val u = undo()
        u.onState(BATTLE_INPUT_BUSY, true); u.onState(BATTLE_INPUT_ACTION_SELECT, true)
        u.service { false }
        u.onState(BATTLE_INPUT_BUSY, true)
        assertEquals(0, u.turns)
    }

    @Test
    fun aFailedLoadKeepsThePickedTurn() {
        val u = undo()
        val written = mutableListOf<Int>()
        repeat(3) { u.turn(written) }
        assertEquals(1, u.take())
        u.loadFailed()
        assertEquals(2, u.turns)
        assertEquals(1, u.take())
    }

    @Test
    fun aFailedLoadLosesNoTurnToTheNextWrite() {
        val u = undo()
        val written = mutableListOf<Int>()
        repeat(3) { u.turn(written) }       // slots 0, 1, 2: the game at turn 3's menu
        assertEquals(1, u.take())
        u.loadFailed()
        u.turn(written)                     // turn 4 goes in slot 0, turn 3 (slot 2) stays
        assertEquals(2, u.turns)
        assertEquals(2, u.take(), "UNDO from turn 4 goes back to turn 3, not past it.")
    }

    @Test
    fun noPickWhileATurnIsBeingWritten() {
        val u = undo()
        val written = mutableListOf<Int>()
        repeat(2) { u.turn(written) }
        u.onState(BATTLE_INPUT_BUSY, true)
        u.onState(BATTLE_INPUT_ACTION_SELECT, true)
        var picked: Int? = -2
        u.service { picked = u.take(); true }
        assertNull(picked, "A tap during the write must not pick from the ring the write is about to move.")
        assertEquals(2, u.turns)
    }

    @Test
    fun aRewindEmptiesTheRingAndWritesNoTurnUntilItStops() {
        val u = undo()
        val written = mutableListOf<Int>()
        repeat(3) { u.turn(written) }
        assertEquals(2, u.turns)
        // Held REWIND: back across turn 3's start into turn 2. The ring's turn 3 is a timeline that's gone.
        u.onState(BATTLE_INPUT_BUSY, true)
        u.rewound()
        assertEquals(0, u.turns)
        assertNull(u.take(), "UNDO must never load a turn from the rewound-away timeline.")
        // The battle poll still runs on rewind frames: a menu reached while rewinding writes nothing.
        u.onState(BATTLE_INPUT_ACTION_SELECT, true)
        u.rewound()
        u.service { error("no turn is written while rewinding") }
        // Once the rewind stops, turns count again.
        u.turn(written)
        u.turn(written)
        assertEquals(1, u.turns)
    }

    @Test
    fun aRefusedRunInATrainerBattleIsTheSameTurn() {
        val u = undo()
        val written = mutableListOf<Int>()
        fun trainerTurn() {
            u.onState(BATTLE_INPUT_BUSY, true, trainer = true)
            u.onState(BATTLE_INPUT_ACTION_SELECT, true, trainer = true, cursor = 0)
            u.service { written += it; true }
        }
        trainerTurn(); trainerTurn()
        assertEquals(1, u.turns)
        // RUN picked: "No! There's no running from a trainer battle!", then the same turn's menu again.
        repeat(4) {
            u.onState(BATTLE_INPUT_ACTION_SELECT, true, trainer = true, cursor = 3)
            u.onState(BATTLE_INPUT_BUSY, true, trainer = true)
            u.onState(BATTLE_INPUT_ACTION_SELECT, true, trainer = true, cursor = 3)
            u.service { error("a refused RUN is no new turn") }
        }
        assertEquals(1, u.turns)
        assertEquals(listOf(0, 1), written)
        // The turn after it (FIGHT this time) counts again.
        u.onState(BATTLE_INPUT_ACTION_SELECT, true, trainer = true, cursor = 0)
        trainerTurn()
        assertEquals(2, u.turns)
        // In a wild battle a RUN that fails is a turn: the foe moves.
        val wild = undo()
        val w = mutableListOf<Int>()
        wild.turn(w)
        wild.onState(BATTLE_INPUT_ACTION_SELECT, true, cursor = 3)
        wild.turn(w)
        assertEquals(1, wild.turns)
    }

    @Test
    fun refreshFollowsTheSwitchAsItIsNow() {
        val prefs = Prefs(PrefsCompanionSettingsTest.Store())
        val u = GameBattleUndo(prefs).also { it.set(true) }
        val written = mutableListOf<Int>()
        repeat(2) { u.turn(written) }
        assertEquals(1, u.turns)
        // A per-game value reset under it: the switch reads OFF now, and the tracker stops with it.
        prefs.battleUndo = false
        u.refresh()
        assertEquals(0, u.turns)
        u.turn(written)
        assertEquals(0, u.turns)
    }
}
