package com.pokedaisy.app.companion.data

import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The battler [readGen5BattleInputAt] says the game is asking: the player's client points at the BTL_POKEPARAM it wants a
 * command for ([Gen5Battle.offAsking]), the battle party's member 0, then member 1 in a double battle once the first has
 * picked. The pointers are a player's White double battle's (headless, 2026-12-02: "What will Audino do?", then
 * "What will Patrat do?" after Audino's move and target). BATTLE BUTTONS' strip showed the first Pokemon's moves for the second.
 */
class Gen5DoubleBattleInputTest {
    private val battle = GEN5_WHITE.battle!!

    private fun memory(asking: Long, rule: Int = 1): MemoryReader {
        val mem = HashMap<Long, Byte>()
        fun word(at: Long, v: Long) { for (i in 0 until 4) mem[at + i] = (v shr (8 * i)).toByte() }
        val gs = 0x0224F76CL; val ps = 0x02250000L; val proc = 0x022594B8L; val param = 0x02260000L
        val main = 0x0226978CL; val client = 0x022728D4L
        word(battle.gameSystemPtr, gs)
        word(gs + battle.offProcSys, ps)
        word(ps + battle.offCurrentProc, proc)
        word(proc + battle.offProcOverlay, battle.battleOverlay.toLong())
        word(proc + battle.offProcParam, param)
        word(proc + battle.offProcWork, main)
        word(param + battle.offRule, rule.toLong())
        word(main + battle.offClient, client)
        word(main + battle.offParties, AUDINO)
        word(main + battle.offParties + 4, PATRAT)
        word(client + battle.offAsking, asking)
        return object : MemoryReader {
            override fun readCoreMemory(addr: Long, size: Int) = ByteArray(size) { mem[addr + it] ?: 0 }
        }
    }

    @Test fun `the first Pokemon is asked first`() {
        assertEquals(BATTLE_POS_PLAYER_LEFT, readGen5BattleInputAt(memory(AUDINO), battle).first)
    }

    @Test fun `the second once the first has picked`() {
        assertEquals(BATTLE_POS_PLAYER_RIGHT, readGen5BattleInputAt(memory(PATRAT), battle).first)
    }

    @Test fun `a single battle or no battle asks the first`() {
        assertEquals(BATTLE_POS_PLAYER_LEFT, readGen5BattleInputAt(memory(AUDINO, rule = 0), battle).first)
        assertEquals(BATTLE_POS_PLAYER_LEFT, readGen5BattleInputAt(memory(0), battle).first)
    }

    private companion object {
        const val AUDINO = 0x0226D6C4L
        const val PATRAT = 0x0226D8E8L
    }
}
