package com.pokedaisy.app

import com.pokedaisy.app.companion.data.BATTLE_INPUT_ACTION_SELECT
import com.pokedaisy.app.companion.data.BATTLE_INPUT_BUSY
import com.pokedaisy.app.companion.data.BATTLE_INPUT_MOVE_SELECT
import com.pokedaisy.app.companion.data.BATTLE_INPUT_TARGET_SELECT
import com.pokedaisy.app.companion.data.CoreKey
import com.pokedaisy.app.companion.data.MemoryReader
import kotlin.test.*

/**
 * [BattleInputController] in a double battle, against a simulated Gen 3 game: each battler's own cursors, and a target
 * screen whose cursor RIGHT steps through the battlers the move can hit - 1 -> 0 -> 3 -> 1 for battler 2's move, as retail
 * Emerald's did headless (TATE&LIZA's double, gMultiUsePlayerCursor 0x03005D74).
 */
class DoublesBattleInputTest {
    private class Game : MemoryReader {
        val actionCursor = IntArray(4)
        val moveCursor = IntArray(4)
        var target = 1
        var order = listOf(1, 0, 3)
        val presses = mutableListOf<String>()

        override fun readCoreMemory(addr: Long, size: Int): ByteArray = when (addr) {
            in ACTION until ACTION + 4 -> byteArrayOf(actionCursor[(addr - ACTION).toInt()].toByte())
            in MOVE until MOVE + 4 -> byteArrayOf(moveCursor[(addr - MOVE).toInt()].toByte())
            TARGET -> byteArrayOf(target.toByte())
            else -> ByteArray(size)
        }

        fun press(key: String) {
            presses += key
            val i = order.indexOf(target)
            when (key) {
                "RIGHT" -> target = order[(i + 1) % order.size]
                "LEFT" -> target = order[(i + order.size - 1) % order.size]
            }
        }
    }

    private val input = GbaInput()
    private val game = Game()
    private val writes = mutableListOf<Pair<Long, Int>>()
    private val c = BattleInputController(input, game, log = {}, writer = { addr, bytes ->
        writes += addr to bytes[0].toInt()
        when (addr) {
            in ACTION until ACTION + 4 -> game.actionCursor[(addr - ACTION).toInt()] = bytes[0].toInt()
            in MOVE until MOVE + 4 -> game.moveCursor[(addr - MOVE).toInt()] = bytes[0].toInt()
        }
        true
    }).apply {
        cursorAddrs = BattleInputController.CursorAddrs(ACTION, MOVE, target = TARGET)
        doubles = true
    }

    private fun run(frames: Int) {
        var last = 0
        repeat(frames) {
            c.tick()
            val now = input.mask
            val new = now and last.inv()
            last = now
            for ((bit, name) in KEYS) if (new and bit != 0) game.press(name)
        }
    }

    @Test
    fun playsDoublesOnlyWithTheTargetCursor() {
        assertTrue(c.playsDoubles)
        c.cursorAddrs = BattleInputController.CursorAddrs(ACTION, MOVE)
        assertFalse(c.playsDoubles)
    }

    /** The second Pokémon's move goes in its own cursor cell, and the target screen waits for the player's pick. */
    @Test
    fun aMoveForTheSecondWaitsForItsTarget() {
        c.onState(2, BATTLE_INPUT_MOVE_SELECT)
        c.selectMove(1)
        run(10)
        assertEquals(1, game.moveCursor[2])
        assertEquals(listOf("A"), game.presses)
        game.presses.clear()
        c.onState(2, BATTLE_INPUT_TARGET_SELECT)
        run(40)
        // No A for the game's default target.
        assertEquals(emptyList(), game.presses)
        assertEquals(1, c.targetMove)
        assertEquals(1, c.targetOn)
    }

    @Test
    fun theTargetPickedIsTheOneTaken() {
        c.onState(2, BATTLE_INPUT_TARGET_SELECT)
        c.selectTarget(3)
        run(40)
        assertEquals(listOf("RIGHT", "RIGHT", "A"), game.presses)
        assertEquals(3, game.target)
    }

    @Test
    fun theDefaultTargetIsOneA() {
        c.onState(2, BATTLE_INPUT_TARGET_SELECT)
        c.selectTarget(1)
        run(20)
        assertEquals(listOf("A"), game.presses)
    }

    /** A battler the move can't reach: the controller stops, the game's screen stays (no A). */
    @Test
    fun anUnreachableTargetIsLeftToTheGame() {
        game.order = listOf(1, 3)
        c.onState(2, BATTLE_INPUT_TARGET_SELECT)
        c.selectTarget(0)
        run(120)
        assertFalse("A" in game.presses)
        assertFalse(c.isBusy)
    }

    /** A target pick made off the target screen does nothing. */
    @Test
    fun noTargetPickOffItsScreen() {
        c.onState(0, BATTLE_INPUT_ACTION_SELECT)
        c.selectTarget(3)
        run(20)
        assertEquals(emptyList(), game.presses)
    }

    /** A move picked from the first one's action menu is dropped when the game moves on to the second one. */
    @Test
    fun aPendingMoveStaysWithItsPokemon() {
        c.onState(2, BATTLE_INPUT_ACTION_SELECT)
        c.selectMove(3)
        run(10)
        game.presses.clear()
        // FIGHT taken: the second one's moves open; the pending move is its own, so it goes in.
        c.onState(2, BATTLE_INPUT_MOVE_SELECT)
        run(10)
        assertEquals(3, game.moveCursor[2])
        assertEquals(0, game.moveCursor[0])
    }

    @Test
    fun aPendingMoveForAnotherPokemonIsDropped() {
        c.onState(0, BATTLE_INPUT_ACTION_SELECT)
        c.selectMove(3)
        run(10)
        game.presses.clear()
        c.onState(2, BATTLE_INPUT_BUSY)
        c.onState(2, BATTLE_INPUT_MOVE_SELECT)
        run(10)
        assertEquals(0, game.moveCursor[2])
        assertEquals(emptyList(), game.presses)
    }

    /** A single battle keeps the game's default target (the old auto A). */
    @Test
    fun aSingleBattleStillTakesTheDefault() {
        c.doubles = false
        c.onState(0, BATTLE_INPUT_MOVE_SELECT)
        c.selectMove(0)
        run(10)
        game.presses.clear()
        c.onState(0, BATTLE_INPUT_TARGET_SELECT)
        run(10)
        assertEquals(listOf("A"), game.presses)
    }

    private companion object {
        const val ACTION = 0x02023FF8L
        const val MOVE = 0x02023FFCL
        const val TARGET = 0x03005D74L
        val KEYS = listOf(CoreKey.A to "A", CoreKey.B to "B", CoreKey.LEFT to "LEFT", CoreKey.RIGHT to "RIGHT",
            CoreKey.UP to "UP", CoreKey.DOWN to "DOWN")
    }
}
