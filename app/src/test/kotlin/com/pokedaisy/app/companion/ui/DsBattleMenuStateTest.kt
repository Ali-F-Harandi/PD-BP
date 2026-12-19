package com.pokedaisy.app.companion.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** A DS battle's Gen 3 menus on the D-pad: FireRed's 2 x 2 grids (no wrapping), A picks, B leaves the moves. */
class DsBattleMenuStateTest {
    private val picked = mutableListOf<String>()
    private val state = DsBattleMenuState().apply {
        pickAction = { picked += "action $it" }
        pickMove = { picked += "move $it" }
        back = { picked += "back" }
    }

    @Test
    fun theActionsAreATwoByTwoThatDoesNotWrap() {
        state.mode = 1
        assertTrue(state.key(MenuKey.RIGHT))
        assertEquals(1, state.actionCursor)   // BAG
        state.key(MenuKey.RIGHT)
        assertEquals(1, state.actionCursor)   // no wrap
        state.key(MenuKey.DOWN)
        assertEquals(3, state.actionCursor)   // RUN
        state.key(MenuKey.LEFT)
        assertEquals(2, state.actionCursor)   // POKéMON
        state.key(MenuKey.A)
        assertEquals(listOf("action 2"), picked)
        // B on the actions does nothing (the game's own B there doesn't either), but it's still the menu's.
        assertTrue(state.key(MenuKey.B))
        assertEquals(listOf("action 2"), picked)
    }

    @Test
    fun aMoveWithNoPpIsSkippedAndBGoesBack() {
        state.mode = 2
        state.moveEnabled = { it != 1 }
        state.key(MenuKey.RIGHT)
        assertEquals(0, state.moveCursor)    // move 2 is out of PP: the cursor stays
        state.key(MenuKey.DOWN)
        state.key(MenuKey.RIGHT)
        assertEquals(3, state.moveCursor)
        state.key(MenuKey.A)
        state.key(MenuKey.B)
        assertEquals(listOf("move 3", "back"), picked)
    }

    @Test
    fun aGreyedActionIsNotPicked() {
        state.mode = 1
        state.actionEnabled = { it != 3 }   // a trainer battle: no RUN
        state.actionCursor = 3
        state.key(MenuKey.A)
        assertTrue(picked.isEmpty())
    }

    @Test
    fun withNothingUpTheKeysAreTheGames() {
        assertFalse(state.key(MenuKey.A))
        assertFalse(state.key(MenuKey.DOWN))
    }

    @Test
    fun theMovesOpenOnTheLastOnePickedWhileTheSamePokemonIsOut() {
        state.openMoves("A", 4)
        state.mode = 2
        state.key(MenuKey.DOWN)
        state.key(MenuKey.RIGHT)
        state.key(MenuKey.A)
        assertEquals(3, state.moveCursor)
        state.mode = 0
        state.openMoves("A", 4)
        assertEquals(3, state.moveCursor)    // next turn, same Pokemon: still on it
        state.openMoves("A", 2)
        assertEquals(0, state.moveCursor)    // that move is gone
        state.moveCursor = 1
        state.openMoves("B", 4)
        assertEquals(0, state.moveCursor)    // another Pokemon came out
        state.moveCursor = 1
        state.moveFor = null                 // the battle ended
        state.openMoves("B", 4)
        assertEquals(0, state.moveCursor)
    }

    @Test
    fun sunMoonActionsFollowTheirPlates() {
        state.sm = true
        state.mode = 1
        state.key(MenuKey.RIGHT)
        assertEquals(SM_BALL, state.actionCursor)   // the ball button right of FIGHT
        state.key(MenuKey.LEFT)
        assertEquals(0, state.actionCursor)
        state.key(MenuKey.DOWN)
        assertEquals(3, state.actionCursor)   // RUN under FIGHT's middle
        state.key(MenuKey.LEFT)
        assertEquals(2, state.actionCursor)   // POKéMON
        state.key(MenuKey.RIGHT)
        state.key(MenuKey.RIGHT)
        assertEquals(1, state.actionCursor)   // BAG
        state.actionEnabled = { it != 3 && it != SM_BALL }  // a trainer: no RUN, no ball
        state.key(MenuKey.LEFT)
        assertEquals(2, state.actionCursor)   // over RUN to POKéMON
        state.key(MenuKey.UP)
        assertEquals(0, state.actionCursor)
        state.key(MenuKey.DOWN)
        assertEquals(2, state.actionCursor)   // no RUN under FIGHT: POKéMON
        state.key(MenuKey.UP)
        assertEquals(0, state.actionCursor)
        state.key(MenuKey.RIGHT)
        assertEquals(0, state.actionCursor)
        state.key(MenuKey.Y)
        assertEquals(emptyList<String>(), picked)   // no ball button in a trainer battle
        state.key(MenuKey.A)
        assertEquals(listOf("action 0"), picked)
    }

    @Test
    fun sunMoonYThrowsABall() {
        state.sm = true
        state.mode = 1
        state.key(MenuKey.Y)
        assertEquals(SM_BALL, state.actionCursor)
        assertEquals(listOf("action $SM_BALL"), picked)
    }

    @Test
    fun sunMoonMovesAreAColumn() {
        state.sm = true
        state.mode = 2
        state.moveEnabled = { it != 2 }
        state.key(MenuKey.DOWN)
        assertEquals(1, state.moveCursor)
        state.key(MenuKey.DOWN)
        assertEquals(1, state.moveCursor)     // move 3 is out of PP
        state.key(MenuKey.RIGHT)
        assertEquals(1, state.moveCursor)
        state.key(MenuKey.UP)
        assertEquals(0, state.moveCursor)
        state.key(MenuKey.B)
        assertEquals(listOf("back"), picked)
    }

    /** A double battle's second one: RUN's place is the way back, B's, and the cursor steps over it. */
    @Test
    fun theSecondOfTwoHasTheWayBackForRun() {
        state.second = true
        state.mode = 1
        state.actionEnabled = { it != 3 && it != SM_BALL }
        state.xy = true
        state.key(MenuKey.DOWN)
        assertEquals(1, state.actionCursor)   // BAG
        state.key(MenuKey.RIGHT)
        assertEquals(2, state.actionCursor)   // over the arrow to POKéMON
        state.key(MenuKey.LEFT)
        assertEquals(1, state.actionCursor)
        state.key(MenuKey.B)
        assertEquals(listOf("back"), picked)
        state.sm = true
        state.actionCursor = 0
        state.key(MenuKey.DOWN)
        assertEquals(2, state.actionCursor)
        state.key(MenuKey.B)
        assertEquals(listOf("back", "back"), picked)
        // The first one's B does nothing.
        state.second = false
        state.key(MenuKey.B)
        assertEquals(2, picked.size)
    }
}
