package com.pokedaisy.app.companion.data

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Who is out in a Gen 5 battle of four. In a tag battle the partner's and the second foe's Pokemon are clients 2 and 3's, with
 * parties of their own; BATTLE showed the player's own second one and the first foe's instead (a player's Boundless Black 2,
 * 1.7.3 beta 3). The layout is a headless one's on that game: the parties at +0xCC, 0x1C apart, their ids 0, 12, 6 and 18 on.
 */
class Gen5TagBattleTest {
    private val battle = GEN5_BLACK2.battle!!

    /** [parties]: each client's species, the first one out. */
    private fun memory(rule: Int, vararg parties: List<Int>): MemoryReader {
        val mem = HashMap<Long, Byte>()
        fun put(at: Long, v: Long, n: Int) { for (i in 0 until n) mem[at + i] = (v shr (8 * i)).toByte() }
        val gs = 0x0224F76CL; val ps = 0x02250000L; val proc = 0x022914D8L; val param = 0x02291C30L; val main = 0x022A1C40L
        put(battle.gameSystemPtr, gs, 4)
        put(gs + battle.offProcSys, ps, 4)
        put(ps + battle.offCurrentProc, proc, 4)
        put(proc + battle.offProcOverlay, battle.battleOverlay.toLong(), 4)
        put(proc + battle.offProcParam, param, 4)
        put(proc + battle.offProcWork, main, 4)
        put(param + battle.offCompetitor, 1, 4)
        put(param + battle.offRule, rule.toLong(), 4)
        for ((client, party) in parties.withIndex()) {
            val list = main + 0xCC + client * 0x1C
            put(list + 0x18, party.size.toLong(), 4)
            for ((i, species) in party.withIndex()) {
                val mon = 0x022A5000L + client * 0x1000 + i * 0x224
                put(list + i * 4, mon, 4)
                put(mon + 0x0C, species.toLong(), 2)
                put(mon + 0x0E, 100, 2); put(mon + 0x10, 90, 2); put(mon + 0x18, 40, 1)
                put(mon + 0x19, listOf(0, 12, 6, 18)[client] + i.toLong(), 1)
            }
        }
        return object : MemoryReader {
            override fun readCoreMemory(addr: Long, size: Int) = ByteArray(size) { mem[addr + it] ?: 0 }
        }
    }

    private fun out(rule: Int, vararg parties: List<Int>): Gen5BattleRead =
        readGen5Battle(memory(rule, *parties), battle, 649, null)!!

    @Test fun `a tag battle shows the partner's and the second foe's`() {
        val b = out(1, listOf(498, 25), listOf(323, 41), listOf(501), listOf(42, 88))
        assertEquals(listOf(498, 323, 501, 42), b.mons.map { it.species })
        assertEquals(listOf(0, 0, -1, -1), b.places)      // neither is in the player's or the first foe's party
        assertEquals(setOf(0, 1), b.own.keys)
        assertTrue(b.doubles)
        assertFalse(b.plainDouble)
    }

    @Test fun `two trainers against one player`() {
        val b = out(1, listOf(498, 25), listOf(323, 41), emptyList(), listOf(42, 88))
        assertEquals(listOf(498, 323, 25, 42), b.mons.map { it.species })
        assertEquals(listOf(0, 0, 1, -1), b.places)
    }

    @Test fun `a plain double and a single stay as they were`() {
        val b = out(1, listOf(498, 25), listOf(323, 41))
        assertEquals(listOf(498, 323, 25, 41), b.mons.map { it.species })
        assertEquals(listOf(0, 0, 1, 1), b.places)
        assertTrue(b.plainDouble)
        assertEquals(listOf(498, 323, 0, 0), out(0, listOf(498, 25), listOf(323, 41)).mons.map { it.species })
    }
}
