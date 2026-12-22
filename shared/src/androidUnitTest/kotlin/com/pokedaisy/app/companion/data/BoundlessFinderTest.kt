package com.pokedaisy.app.companion.data

import okio.Path.Companion.toOkioPath
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.io.RandomAccessFile

/**
 * A Boundless Black 2 build the app doesn't know, read off the cart ([BoundlessFinder]): every build it does know must come
 * out of the search as the row found by hand, and a cart where anything is missing, doubled or at odds with the rest must
 * be refused (skips without the ROMs: `-DromDir=`'s ../nds/).
 */
class BoundlessFinderTest {
    private val nds = File(File(RETAIL_ROM_DIR).parentFile, "nds")
    private fun rom(version: String) = File(nds, "Pokemon Boundless Black 2 $version.nds")
    private val carts = listOf(
        "(v1.0)" to BoundlessBlack2.V1_0, "(v1.0.8)" to BoundlessBlack2.V1_0_8, "(v1.0.9)" to BoundlessBlack2.V1_0_9,
        "(v1.0.9) (Definitive Edition)" to BoundlessBlack2.DEFINITIVE,
        "(v1.0.9) (Overworld Encounters)" to BoundlessBlack2.OVERWORLD, "(v1.0.10)" to BoundlessBlack2.V1_0_10,
        "(v1.1.0)" to BoundlessBlack2.V1_1_0, "(v1.1.0) (Definitive Edition)" to BoundlessBlack2.DEFINITIVE_V1_1_0,
    )

    @After fun tearDown() {
        boundlessBlack2 = false
        BoundlessBlack2.build = null
    }

    private fun reader(f: RandomAccessFile): (Long, Int) -> ByteArray? =
        { off, len -> if (off + len > f.length()) null else ByteArray(len).also { f.seek(off); f.readFully(it) } }

    private fun BoundlessBlack2.Build.places() = listOf(chart, newSpecies, itemIconGaps, itemIconGapCount, newMachines,
        machineCount, machineStride, itcmInArm9, ramShift, arm9Size, arm9Offset)

    @Test
    fun `every build the app knows is found with none known`() {
        val here = carts.filter { rom(it.first).isFile }
        assumeTrue("no Boundless Black 2 ROMs in $nds", here.isNotEmpty())
        for ((version, known) in here) RandomAccessFile(rom(version), "r").use { f ->
            val b = BoundlessBlack2.buildOf(reader(f), emptyList(), search = true)
            assertNotNull(version, b)
            assertEquals(version, known.places(), b!!.places())
            // The Definitive Editions changed one function the PC and FLY jobs call: off until someone has looked at it.
            assertEquals(version, "Definitive" !in version, b.calls)
            // With the builds known, the app's own row wins.
            assertTrue(version, BoundlessBlack2.buildOf(reader(f)) === known)
        }
    }

    @Test
    fun `a build found by itself reads its whole cart`() {
        val rom = rom("(v1.1.0)")
        assumeTrue("no ROM at $rom", rom.isFile)
        // v1.1.0 as the app would see it before it knew it: a copy isn't made, the row's CRC is what differs (one free byte
        // of the stored ARM9's unpacked front changed would do the same), so the tables are read with the found build.
        RandomAccessFile(rom, "r").use { f ->
            val found = BoundlessBlack2.buildOf(reader(f), emptyList(), search = true)!!
            BoundlessBlack2.kitBuilds = listOf(found)
            try {
                val d = NdsArt.readBoundless(rom.toOkioPath())!!
                assertTrue(d.build === found)
                assertEquals(BoundlessBlack2.NEW_SPECIES_COUNT, d.national.size)
                assertEquals(100, d.newMachines.size)
                assertEquals(431, d.newMachines[1178])
                assertEquals(BoundlessBlack2.ITCM_KEEP_LEN, d.itcm.size)
                assertTrue(gen5BoundlessConfig(found) === GEN5_BLACK2_BOUNDLESS_V1_1_0)
            } finally { BoundlessBlack2.kitBuilds = emptyList() }
        }
    }

    /** v1.1.0's ARM9 unpacked, its params saying so: what the search makes of it after [change], with [cart] over the rest of the cart's reads. */
    private fun found(change: (ByteArray) -> Unit = {}, cart: (Long, ByteArray) -> Unit = { _, _ -> }): BoundlessFinder.Result {
        val rom = rom("(v1.1.0)")
        assumeTrue("no ROM at $rom", rom.isFile)
        return RandomAccessFile(rom, "r").use { f ->
            val read = reader(f)
            val header = read(0, 0x200)!!
            val arm9 = Gen5Lz.arm9(read(BoundlessBlack2.V1_1_0.arm9Offset, BoundlessBlack2.V1_1_0.arm9Size.toInt())!!, header)!!.bytes.copyOf()
            val magic = (0 until arm9.size - 8 step 4).first { u32le(arm9, it) == 0xDEC00621L && u32le(arm9, it + 4) == 0x2106C0DEL }
            for (i in 0..3) arm9[magic - 0x1C + 0x14 + i] = 0
            change(arm9)
            BoundlessFinder.find({ off, len -> read(off, len)?.also { cart(off, it) } }, arm9, 0x1D200000L)
        }
    }

    private fun put16(d: ByteArray, at: Int, v: Int) { d[at] = v.toByte(); d[at + 1] = (v shr 8).toByte() }
    private fun refused(why: String, change: (ByteArray) -> Unit) {
        val r = found(change)
        assertNull(why, r.build)
        assertTrue("$why: ${r.why}", why in r.why)
    }

    @Test
    fun `anything missing, doubled or at odds is refused`() {
        val v = BoundlessBlack2.V1_1_0
        val ok = found()
        assertEquals(ok.why, v.places().dropLast(2), ok.build!!.places().dropLast(2))
        assertEquals(0x1D200000L, ok.build!!.arm9Offset)                       // wherever the cart keeps it
        // Each table broken, or put a second time over retail code in the middle of the ARM9.
        refused("the chart") { it[v.chart + 5] = 3 }
        refused("the chart: 2") { d -> d.copyInto(d, 0x40000, v.chart, v.chart + 324) }
        refused("the species words: 0") { put16(it, v.newSpecies + 20, 1026) }
        refused("the items without an icon") { put16(it, v.itemIconGaps + 2 * v.itemIconGapCount, 1179) }
        refused("icon members") { put16(it, v.itemIconGaps + 2 * (v.itemIconGapCount - 8), 1) }
        refused("no machines") { put16(it, v.newMachines + 2, 1) }
        refused("the machines: 1 lists, the code points at 0") { d ->
            for (o in 0 until d.size - 3 step 4) if (u32le(d, o) == 0x0221417AL) d[o + 3] = 0   // where v1.1.0 loads them
        }
        refused("the buffers") { d ->                                          // every word at the dex data
            for (o in 0 until d.size - 3 step 4) if (u32le(d, o) == v.dexData) d[o + 3] = 0
        }
        refused("the code doesn't name") { d ->
            for (o in 0 until d.size - 3 step 4) if (u32le(d, o) == GEN5_BLACK2.saveControlPtr) d[o + 3] = 0
        }
    }

    @Test
    fun `of two machine lists the one the code points at is read`() {
        val v = BoundlessBlack2.V1_1_0
        val r = found({ d ->
            d.copyInto(d, 0x40000, v.newMachines, v.newMachines + 800)
            put16(d, 0x40000 + 8 * 50 + 2, 5)
        })
        assertEquals(r.why, v.newMachines, r.build?.newMachines)
    }


    @Test
    fun `a cart with more species, items or moves is refused`() {
        // The archives' heads (BTAF's count at +0x18): one member more in the first one read.
        var first = true
        val r = found(cart = { _, b ->
            if (b.size == 0x1C && first) { first = false; put16(b, 0x18, 1600) }
        })
        assertNull(r.build)
        assertTrue(r.why, "1600 members" in r.why)
    }

    @Test
    fun `another game under Boundless's code is refused`() {
        val retail = File(nds, "Pokemon - Black Version 2 (USA, Europe) (NDSi Enhanced) [b].nds")
        assumeTrue("no ROM at $retail", retail.isFile)
        RandomAccessFile(retail, "r").use { f ->
            val read = reader(f)
            val asBoundless = { off: Long, len: Int ->
                read(off, len)?.also { if (off == 0L && len >= 0x10) BoundlessBlack2.CODE.encodeToByteArray().copyInto(it, 0x0C) }
            }
            assertTrue(BoundlessBlack2.isAnyBuild(asBoundless))
            assertNull(BoundlessBlack2.buildOf(asBoundless))
            assertNull(BoundlessBlack2.buildOf(read))
        }
    }

    @Test
    fun `PC and FLY are off only in a found build whose code isn't proven`() {
        fun build(calls: Boolean) = BoundlessBlack2.Build("", "", 0, 0, 0, 0, 0, 0, 0, 0, calls = calls)
        assertTrue(BoundlessBlack2.BUILDS.all { it.calls })
        BoundlessBlack2.build = build(false)
        assertFalse(BoundlessBlack2.callsOff)                                  // another game is running
        boundlessBlack2 = true
        assertTrue(BoundlessBlack2.callsOff)
        BoundlessBlack2.build = build(true)
        assertFalse(BoundlessBlack2.callsOff)
    }

    @Test
    fun `a soft reset restarts the game in the add-ons, and in a build nobody tried`() {
        val crash = BoundlessBlack2.BUILDS.filter { BoundlessBlack2.softResetCrashes(it) }
        assertEquals(setOf(BoundlessBlack2.DEFINITIVE, BoundlessBlack2.OVERWORLD, BoundlessBlack2.DEFINITIVE_V1_1_0), crash.toSet())
        BoundlessBlack2.build = BoundlessBlack2.DEFINITIVE_V1_1_0
        assertFalse(BoundlessBlack2.softResetCrashes)                          // another game is running
        boundlessBlack2 = true
        assertTrue(BoundlessBlack2.softResetCrashes)
        BoundlessBlack2.build = BoundlessBlack2.V1_1_0
        assertFalse(BoundlessBlack2.softResetCrashes)
        BoundlessBlack2.build = BoundlessBlack2.Build("", "", 0, 0, 0, 0, 0, 0, 0, 0)
        assertTrue(BoundlessBlack2.softResetCrashes)
    }
}
