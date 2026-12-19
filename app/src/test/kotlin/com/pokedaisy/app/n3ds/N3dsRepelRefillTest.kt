package com.pokedaisy.app.n3ds

import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** AUTO REFILL's writes on a 3DS game ([N3dsRepelRefill]): the counter up, the bag's entry down or out. */
class N3dsRepelRefillTest {
    private fun raw(count: Int, entries: List<Int>, capacity: Int): ByteArray {
        val b = ByteBuffer.allocate(2 + capacity * 4).order(ByteOrder.LITTLE_ENDIAN)
        b.putShort(count.toShort())
        entries.forEach { b.putInt(it) }
        return b.array()
    }

    private fun ints(bytes: ByteArray): List<Int> {
        val b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        return List(bytes.size / 4) { b.getInt() }
    }

    /** Sun / Moon: a u32 an entry (the id in 10 bits, the count in the next 10, a flag bit above kept). */
    @Test fun sunTakesOneAndAddsItsCount() {
        val flag = 1 shl 21
        val entries = listOf(1 or (5 shl 10), 77 or (995 shl 10) or flag, 79 or (3 shl 10))
        val plan = N3dsRepelRefill.plan(raw(30, entries, 6), 6, gen7 = true, item = 77, add = 500)!!
        assertArrayEquals(byteArrayOf((530 and 0xFF).toByte(), (530 ushr 8).toByte()), plan.count)
        assertEquals(4, plan.pocketFrom)
        assertEquals(listOf(77 or (994 shl 10) or flag), ints(plan.pocketBytes))
    }

    /** Omega Ruby: a u16 id and a u16 count; the last one goes, the entries after it move up a place. */
    @Test fun theLastOneLeavesTheBag() {
        val entries = listOf(4 or (9 shl 16), 79 or (1 shl 16), 80 or (2 shl 16), 81 or (7 shl 16))
        val plan = N3dsRepelRefill.plan(raw(12, entries, 8), 8, gen7 = false, item = 79, add = 100, max = 0xFF)!!
        assertArrayEquals(byteArrayOf(112), plan.count)
        assertEquals(4, plan.pocketFrom)
        assertEquals(listOf(80 or (2 shl 16), 81 or (7 shl 16), 0), ints(plan.pocketBytes))
    }

    /** Omega Ruby's count is one byte: 20 left and 250 more stop at 255, and the byte after it (what a bigger count ran into) is
     * neither read nor written. */
    @Test fun oneByteStopsAt255() {
        val entries = listOf(77 or (5 shl 16))
        val plan = N3dsRepelRefill.plan(raw(0x0100 or 20, entries, 4), 4, gen7 = false, item = 77, add = 250, atMost = 20, max = 0xFF)!!
        assertArrayEquals(byteArrayOf(255.toByte()), plan.count)
        assertEquals(listOf(77 or (4 shl 16)), ints(plan.pocketBytes))
        assertNull(N3dsRepelRefill.plan(raw(0x0100, entries, 4), 4, gen7 = false, item = 77, add = 250, max = 0xFF))
    }

    @Test fun nothingWithoutOneWorkingOrInTheBag() {
        val entries = listOf(79 or (1 shl 16))
        assertNull(N3dsRepelRefill.plan(raw(0, entries, 4), 4, gen7 = false, item = 79, add = 100))
        assertNull(N3dsRepelRefill.plan(raw(10, entries, 4), 4, gen7 = false, item = 77, add = 250))
        // Asked for at 12 steps, but another one went on since: not a second one.
        assertNull(N3dsRepelRefill.plan(raw(112, entries, 4), 4, gen7 = false, item = 79, add = 100, atMost = 20))
        assertEquals(120, N3dsRepelRefill.plan(raw(20, entries, 4), 4, gen7 = false, item = 79, add = 100, atMost = 20)!!.count[0].toInt())
    }
}
