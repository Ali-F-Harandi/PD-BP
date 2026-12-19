package com.pokedaisy.app.companion.data

import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/**
 * The POKéMON switch on Black, over dumps of a headless wild battle with six in the party (POKEDAISY_BW_SWITCH_DUMPS: `g0`
 * at the commands, `g1` the party screen, `g2` after a SHIFT to the second). Opt-in: no dump is committed.
 */
class BlackSwitchDumpTest {
    private fun reader(dir: File): MemoryReader {
        val ram = File(dir, "mainram.bin").readBytes()
        return object : MemoryReader {
            override fun readCoreMemory(addr: Long, size: Int) = ByteArray(size) { ram.getOrElse((addr - 0x02000000L).toInt() + it) { 0 } }
        }
    }

    @Test fun blacksPartyScreenAndItsOrder() {
        val root = System.getenv("POKEDAISY_BW_SWITCH_DUMPS")?.let(::File)
        assumeTrue(root != null && File(root, "g2/mainram.bin").isFile)
        val b = GEN5_BLACK.battle!!
        val (g0, g1, g2) = listOf("g0", "g1", "g2").map { reader(File(root, it)) }
        assertEquals(BATTLE_INPUT_ACTION_SELECT, readGen5BattleInput(g0, b))
        assertEquals(BATTLE_INPUT_PARTY_OPEN, readGen5BattleInput(g1, b))
        fun u32(r: MemoryReader, a: Long): Long { val x = r.readCoreMemory(a, 4); return (0..3).fold(0L) { v, i -> v or ((x[i].toLong() and 0xFF) shl (8 * i)) } }
        val gs = u32(g0, b.gameSystemPtr); val ps = u32(g0, gs + b.offProcSys); val proc = u32(g0, ps + b.offCurrentProc)
        val party = u32(g0, u32(g0, proc + b.offProcParam) + b.offPlayerParty)
        val pids = (0 until 6).map { u32(g0, party + 8 + it * 0xDC) }
        println("BW pids ${pids.map { it.toString(16) }}")
        assertEquals(listOf(null, 1, 2, 3, 4, 5), pids.map { gen5SwitchSlot(g0, b, it) })
        assertEquals(listOf(null, 1, 2, 3, 4, 5), pids.map { gen5SwitchSlot(g1, b, it) })
        assertEquals(listOf(1, null, 2, 3, 4, 5), pids.map { gen5SwitchSlot(g2, b, it) })
    }
}
