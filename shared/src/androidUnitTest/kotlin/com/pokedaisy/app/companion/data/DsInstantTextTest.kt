package com.pokedaisy.app.companion.data

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** INSTANT TEXT on the Gen 4 DS games ([DsInstantText]): the printer task's call found, the routine's calls filled, on / off. */
class DsInstantTextTest {
    private val mem = HashMap<Long, Byte>()
    private val read = { a: Long, n: Int -> ByteArray(n) { mem[a + it] ?: 0 } }
    private val write = { a: Long, b: ByteArray -> b.forEachIndexed { i, v -> mem[a + i] = v }; true }
    private fun put(a: Long, b: ByteArray) { write(a, b) }

    /** HeartGold's RunTextPrinter switch at [site] - 2, calling RenderFont at [render] and CopyWindowToVram at [copy]. */
    private fun task(at: Long, render: Long, copy: Long) {
        put(at, byteArrayOf(0x20, 0x1C))
        put(at + 2, DsInstantText.bl(at + 2, render))
        put(at + 6, byteArrayOf(0x00, 0x28, 0x04, 0xD0.toByte(), 0x01, 0x28, 0x0E, 0xD0.toByte(), 0x03, 0x28, 0x03, 0xD0.toByte(),
            0x10, 0xBD.toByte(), 0x60, 0x68))
        put(at + 22, DsInstantText.bl(at + 22, copy))
    }

    private fun target(b: ByteArray, at: Long): Long {
        val h1 = (b[0].toInt() and 0xFF) or ((b[1].toInt() and 0xFF) shl 8)
        val h2 = (b[2].toInt() and 0xFF) or ((b[3].toInt() and 0xFF) shl 8)
        var off = ((h1 and 0x7FF) shl 12) or ((h2 and 0x7FF) shl 1)
        if (off and 0x400000 != 0) off -= 0x800000
        return at + 4 + off
    }

    @Test fun heartGoldsTaskFoundAndTheRoutineCallsItsFunctions() {
        task(0x02020310, render = 0x02020358, copy = 0x0201D578)
        val f = DsInstantText.find(read)!!
        assertEquals(0x02020312L, f.site)
        assertEquals(DsInstantText.ROUTINE, target(f.patched, f.site))
        assertEquals(0x02020358L, target(f.routine.copyOfRange(0x08, 0x0C), DsInstantText.ROUTINE + 0x08))
        assertEquals(0x0201D578L, target(f.routine.copyOfRange(0x2A, 0x2E), DsInstantText.ROUTINE + 0x2A))
    }

    /** A task that jumps into the hack's own printer at its first instruction (HG Reloaded) is left alone. */
    @Test fun aTaskThatJumpsAwayIsntPatched() {
        task(0x02020310, render = 0x02020358, copy = 0x0201D578)
        put(0x020202EC, hex("004b184765a33d02"))
        assertNull(DsInstantText.find(read))
    }

    @Test fun onThenOffThenAStateFromTheOtherSetting() {
        task(0x0201D9A0, render = 0x0201D9E8, copy = 0x0201A000)   // Platinum's place
        val f = DsInstantText.find(read)!!
        DsInstantText.sync(f, true, read, write)
        assertArrayEquals(f.patched, read(f.site, 4))
        assertArrayEquals(f.routine, read(DsInstantText.ROUTINE, f.routine.size))
        DsInstantText.sync(f, false, read, write)
        assertArrayEquals(f.original, read(f.site, 4))
        // A state saved with it on, loaded with it off: put back on the next check.
        put(f.site, f.patched)
        DsInstantText.sync(f, false, read, write)
        assertArrayEquals(f.original, read(f.site, 4))
    }

    private fun hex(s: String) = ByteArray(s.length / 2) { s.substring(it * 2, it * 2 + 2).toInt(16).toByte() }

    /** Black 2's printer step (0x02022540): the wait test, the flag test, the two letters-a-step loads, the flags byte. */
    private fun gen5Step(at: Long) = put(at, hex("a87f002800d081e00807c00f01d06c7f00e0ec7e281c22300078c006c00f"))

    @Test fun gen5sPrinterIsChangedInPlaceWithNoRoutine() {
        gen5Step(0x02022540)
        val f = DsInstantText.find(read)!!
        assertEquals(0x0202254EL, f.site)
        assertEquals(0, f.routine.size)
        DsInstantText.sync(f, true, read, write)
        assertArrayEquals(hex("ff2400e0ff24"), read(f.site, 6))
        assertArrayEquals(ByteArray(8), read(DsInstantText.ROUTINE, 8))   // nothing in the ITCM
        // Found again once patched (a state saved with it on), and put back when off.
        val again = DsInstantText.find(read)!!
        assertEquals(f.site, again.site)
        DsInstantText.sync(again, false, read, write)
        assertArrayEquals(hex("6c7f00e0ec7e"), read(f.site, 6))
        gen5Step(0x02030540)
        assertNull(DsInstantText.find(read))   // two look-alikes: neither
    }

    @Test fun twoLookAlikesOrNoneFindNothing() {
        assertNull(DsInstantText.find(read))
        task(0x02020310, 0x02020358, 0x0201D578)
        task(0x02030310, 0x02020358, 0x0201D578)
        assertNull(DsInstantText.find(read))
    }

    /** The routine's place is the native call helpers' map's INSTANT TEXT range, so no helper is written over it. */
    @Test fun theRoutineSitsInTheRangeTheCallHelpersKeepClear() {
        val abi = listOf(File("../shared/src/commonMain/cpp/nds/pk_nds_call_abi.h"), File("shared/src/commonMain/cpp/nds/pk_nds_call_abi.h"))
            .first { it.isFile }.readText()
        fun define(name: String): Long =
            Regex("""#define $name (0x[0-9A-Fa-f]+)u""").find(abi)?.groupValues?.get(1)?.removePrefix("0x")?.toLong(16)
                ?: error("$name not in pk_nds_call_abi.h")
        assertEquals(define("PK_NDS_INSTANT_TEXT_ADDR"), DsInstantText.ROUTINE)
        assertEquals(define("PK_NDS_INSTANT_TEXT_MAX"), DsInstantText.ROUTINE_MAX.toLong())
        task(0x02020310, render = 0x02020358, copy = 0x0201D578)
        assertTrue(DsInstantText.find(read)!!.routine.size <= DsInstantText.ROUTINE_MAX)
    }

    @Test fun gen5InstantTextIsOfferedOnRetailAndTheBoundlessBuildsItWasTriedOn() {
        assertTrue(DsInstantText.gen5Offered("IREO", 0, hack = false))
        assertFalse(DsInstantText.gen5Offered("IREO", 0, hack = true))
        for (b in listOf(BoundlessBlack2.V1_0_9, BoundlessBlack2.DEFINITIVE, BoundlessBlack2.V1_1_0))
            assertTrue(DsInstantText.gen5Offered("IMWE", 0, hack = false, boundless = b))
        assertFalse(DsInstantText.gen5Offered("IMWE", 0, hack = false, boundless = BoundlessBlack2.V1_0_10))
        assertFalse(DsInstantText.gen5Offered("IMWE", 0, hack = false))
    }
}
