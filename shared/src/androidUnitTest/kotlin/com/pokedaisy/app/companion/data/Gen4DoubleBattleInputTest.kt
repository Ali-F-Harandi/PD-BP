package com.pokedaisy.app.companion.data

import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The battler [readGen4BattleInputAt] says the game is asking: BattleContext.curCommandState is a byte a battler, and in a
 * double battle the player's second (battler 2) stays at INIT until the first is END (pokeplatinum's
 * BattleControllerPlayer_CommandSelectionInput). BATTLE BUTTONS' strip showed the first Pokemon's moves for the second.
 */
class Gen4DoubleBattleInputTest {
    private val battle = Gen4Battle(fieldSystemPtr = 0x02100000L, battleTemplate = 0x02200000L, offBattleInput = 0x200)

    /** A battle in main RAM: field system -> process manager -> the battle's app -> BattleSystem -> BattleContext. */
    private fun memory(states: IntArray, command: Int = 5, panelShown: Boolean = true): MemoryReader {
        val mem = HashMap<Long, Byte>()
        fun word(at: Long, v: Long) { for (i in 0 until 4) mem[at + i] = (v shr (8 * i)).toByte() }
        val fs = 0x02110000L; val pm = 0x02120000L; val child = 0x02130000L; val bs = 0x02140000L
        val ctx = 0x02150000L; val input = 0x02160000L
        word(battle.fieldSystemPtr, fs)
        word(fs, pm)
        word(pm + battle.offChild, child)
        word(battle.battleTemplate, 0x02012345L)
        word(child, 0x02012345L)
        word(child + battle.offAppData, bs)
        word(bs + battle.offBattleCtx, ctx)
        word(bs + battle.offBattleInput, input)
        word(input + battle.offPanelShown, if (panelShown) 0x02170000L else 0L)
        states.forEachIndexed { i, s -> mem[ctx + i] = s.toByte() }
        word(ctx + battle.offCommand, command.toLong())
        return object : MemoryReader {
            override fun readCoreMemory(addr: Long, size: Int) = ByteArray(size) { mem[addr + it] ?: 0 }
        }
    }

    @Test fun `a single battle asks battler 0`() {
        assertEquals(BATTLE_POS_PLAYER_LEFT to BATTLE_INPUT_MOVE_SELECT,
            readGen4BattleInputAt(memory(intArrayOf(4, 13, 0, 0)), battle))
    }

    @Test fun `a double battle asks the first, then the second once the first is done`() {
        // The first choosing its move; the second waiting at INIT.
        assertEquals(BATTLE_POS_PLAYER_LEFT to BATTLE_INPUT_MOVE_SELECT,
            readGen4BattleInputAt(memory(intArrayOf(4, 13, 0, 13)), battle))
        // The first END, the second on its commands, then its moves.
        assertEquals(BATTLE_POS_PLAYER_RIGHT to BATTLE_INPUT_ACTION_SELECT,
            readGen4BattleInputAt(memory(intArrayOf(14, 13, 1, 13)), battle))
        assertEquals(BATTLE_POS_PLAYER_RIGHT to BATTLE_INPUT_MOVE_SELECT,
            readGen4BattleInputAt(memory(intArrayOf(14, 13, 4, 13)), battle))
        // Its party screen too.
        assertEquals(BATTLE_POS_PLAYER_RIGHT to BATTLE_INPUT_PARTY_OPEN,
            readGen4BattleInputAt(memory(intArrayOf(14, 13, 10, 13)), battle))
    }

    @Test fun `the first picking its target stays the one asked`() {
        assertEquals(BATTLE_POS_PLAYER_LEFT to BATTLE_INPUT_TARGET_SELECT,
            readGen4BattleInputAt(memory(intArrayOf(6, 13, 0, 13)), battle))
    }

    @Test fun `no panel drawn or the turn playing is busy`() {
        assertEquals(BATTLE_INPUT_BUSY, readGen4BattleInput(memory(intArrayOf(14, 13, 1, 13), panelShown = false), battle))
        assertEquals(BATTLE_INPUT_BUSY, readGen4BattleInput(memory(intArrayOf(1, 13, 0, 13), command = 6), battle))
    }
}
