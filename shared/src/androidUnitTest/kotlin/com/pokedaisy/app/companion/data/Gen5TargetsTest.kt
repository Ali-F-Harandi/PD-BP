package com.pokedaisy.app.companion.data

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * The boxes the companion's target picker lights in Black, White and their sequels must be the ones the game lights. Each
 * kind of move was put in front of Black 2 headless on both Pokémon's turns (nds_dump, a wild battle made a double), and
 * a few in front of Black; the words are those battles' too.
 */
class Gen5TargetsTest {
    private val foes = listOf(TARGET_FOE_LEFT, TARGET_FOE_RIGHT)
    private val both = listOf(TARGET_PLAYER_LEFT, TARGET_PLAYER_RIGHT)

    @Test
    fun `every kind lights the game's boxes`() {
        for (asking in 0..1) {
            val self = listOf(both[asking]); val ally = listOf(both[1 - asking])
            val lit = listOf(
                foes + ally to false, both to false, ally to false, foes to false, foes + ally to true, foes to true, both to true,
                self to false, foes + both to true, self to false, foes + both to true, foes to true, both to true, self to false,
            )
            for ((kind, want) in lit.withIndex()) assertEquals(want, gen5TargetBoxes(kind, asking), "kind $kind, Pokemon $asking")
        }
    }

    /** A battle on its target screen: [rule], [others] = the third and fourth clients' party counts (a tag battle's). */
    private fun memory(battle: Gen5Battle, second: Boolean, actions: List<Long>, panel: Int = 3, rule: Long = 1, others: Long = 0, slide: Long = 0): MemoryReader {
        val mem = HashMap<Long, Byte>()
        fun word(at: Long, v: Long) { for (i in 0 until 4) mem[at + i] = (v shr (8 * i)).toByte() }
        val gs = 0x0223B280L; val ps = 0x02246000L; val proc = 0x02246B28L; val param = 0x02247290L; val main = 0x022572A0L
        val client = 0x022603FCL; val adapter = 0x02261000L; val view = 0x022844F8L; val scd = 0x02293104L; val input = 0x022C0648L
        word(battle.gameSystemPtr, gs); word(gs + battle.offProcSys, ps); word(ps + battle.offCurrentProc, proc)
        word(proc + battle.offProcOverlay, battle.battleOverlay.toLong())
        word(proc + battle.offProcParam, param); word(proc + battle.offProcWork, main)
        word(param + battle.offRule, rule)
        word(main + battle.offClient, client)
        word(main + battle.offParties, 0x0225B1E4L); word(main + battle.offParties + 4, 0x0225B408L)
        for (c in 2..3) word(main + battle.offParties + c * battle.partyStride + 0x18, others)
        word(client + battle.offAsking, if (second) 0x0225B408L else 0x0225B1E4L)
        word(client + battle.offAdapter, adapter); mem[adapter + battle.offAdapterCommand] = 3
        word(client + battle.offView, view); word(view + battle.offScd, scd); word(scd + battle.offInput, input)
        mem[input + battle.offPanel] = panel.toByte(); mem[scd + battle.offWaiting] = 1
        word(input + battle.offSlide, slide)
        for ((i, a) in actions.withIndex()) word(client + battle.offActions + i * 4, a)
        return object : MemoryReader {
            override fun readCoreMemory(addr: Long, size: Int) = ByteArray(size) { mem[addr + it] ?: 0 }
        }
    }

    private val black2 = GEN5_BLACK2.battle!!
    private val targets = IntArray(560).also { it[14] = 7; it[57] = 4 }

    @Test
    fun `the move is the asking Pokemon's`() {
        // TACKLE's word as the first picks, then SURF's as the second does (the first's has its target in it by then).
        assertEquals(TargetScreen(33, foes + TARGET_PLAYER_RIGHT, false), readGen5TargetScreen(memory(black2, false, listOf(0x10E1)), black2, targets))
        assertEquals(TargetScreen(57, foes + TARGET_PLAYER_LEFT, true), readGen5TargetScreen(memory(black2, true, listOf(0xC531, 0x1CE1)), black2, targets))
        // Black keeps the words 8 bytes earlier (its own battle: 406, then 196).
        val black = GEN5_BLACK.battle!!
        assertEquals(0x124, black.offActions)
        assertEquals(0x12C, black2.offActions)
        assertEquals(196, readGen5TargetScreen(memory(black, true, listOf(0xCB31, 0x6261)), black, targets)?.move)
    }

    @Test
    fun `only a plain double's target screen, once it has slid in`() {
        fun state(r: MemoryReader) = readGen5BattleInput(r, black2)
        assertEquals(BATTLE_INPUT_TARGET_SELECT, state(memory(black2, false, listOf(0x10E1))))
        assertEquals(BATTLE_INPUT_BUSY, state(memory(black2, false, listOf(0x10E1), slide = 0x022C0A8C)))
        // A triple's has six boxes, a tag battle's Pokémon are in parties of their own: the game's own screen.
        assertEquals(BATTLE_INPUT_BUSY, state(memory(black2, false, listOf(0x10E1), rule = 2)))
        assertEquals(BATTLE_INPUT_BUSY, state(memory(black2, false, listOf(0x10E1), others = 3)))
        assertNull(readGen5TargetScreen(memory(black2, false, listOf(0x10E1), panel = 2), black2, targets))
    }
}
