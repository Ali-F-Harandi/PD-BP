package com.pokedaisy.app.companion.data

import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/**
 * The POKéMON switch on Platinum, over dumps of a headless battle (POKEDAISY_PT_SWITCH_DUMPS: three in the party and the
 * second sent out, `e0` at the commands, `e1` the party screen, `e2` after a SHIFT back to the first). Opt-in: no dump is
 * committed.
 */
class PlatinumSwitchDumpTest {
    private fun reader(dir: File): MemoryReader {
        val ram = File(dir, "mainram.bin").readBytes()
        return object : MemoryReader {
            override fun readCoreMemory(addr: Long, size: Int) = ByteArray(size) { ram.getOrElse((addr - 0x02000000L).toInt() + it) { 0 } }
        }
    }

    @Test fun platinumsPartyScreenAndItsOrder() {
        val root = System.getenv("POKEDAISY_PT_SWITCH_DUMPS")?.let(::File)
        assumeTrue(root != null && File(root, "e2/mainram.bin").isFile)
        val b = GEN4_PLATINUM_US.battle!!
        val (d0, d1, d2) = listOf("e0", "e1", "e2").map { reader(File(root, it)) }
        assertEquals(BATTLE_INPUT_ACTION_SELECT, readGen4BattleInput(d0, b))
        assertEquals(BATTLE_INPUT_PARTY_OPEN, readGen4BattleInput(d1, b))
        fun u32(r: MemoryReader, a: Long): Long { val x = r.readCoreMemory(a, 4); return (0..3).fold(0L) { v, i -> v or ((x[i].toLong() and 0xFF) shl (8 * i)) } }
        val fs = u32(d0, b.fieldSystemPtr); val pm = u32(d0, fs); val child = u32(d0, pm + b.offChild); val bs = u32(d0, child + b.offAppData)
        val party = u32(d0, bs + b.offParties)
        val pids = (0 until 3).map { u32(d0, party + 8 + it * 0xEC) }
        println("PT pids ${pids.map { it.toString(16) }}")
        // The second is out: the first takes its place on the party screen.
        assertEquals(listOf(1, null, 2), pids.map { gen4SwitchSlot(d0, b, it) })
        assertEquals(listOf(1, null, 2), pids.map { gen4SwitchSlot(d1, b, it) })
        assertEquals(listOf(null, 1, 2), pids.map { gen4SwitchSlot(d2, b, it) })
    }
}
