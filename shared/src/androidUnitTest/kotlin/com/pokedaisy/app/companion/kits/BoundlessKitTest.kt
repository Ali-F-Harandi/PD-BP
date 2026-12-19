package com.pokedaisy.app.companion.kits

import com.pokedaisy.app.companion.data.BoundlessBlack2
import com.pokedaisy.app.companion.data.GEN5_BLACK2
import com.pokedaisy.app.companion.data.GEN5_BLACK2_BOUNDLESS
import com.pokedaisy.app.companion.data.GEN5_BLACK2_BOUNDLESS_V1_0_8
import com.pokedaisy.app.companion.data.GameKind
import com.pokedaisy.app.companion.data.gen5BoundlessConfig
import com.pokedaisy.app.companion.data.isBoundless
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.util.zip.CRC32

/**
 * A DS kit's `[boundless]` (KitBoundless): a Boundless Black 2 build the app doesn't know, read as the built-in ones are
 * (BoundlessBlack2.Build), found by its ARM9 before the built-in builds, and read with a config at its own buffers.
 */
class BoundlessKitTest {
    @After fun tearDown() {
        BoundlessBlack2.kitBuilds = emptyList()
        GameKitRegistry.enabled = false
        GameKitRegistry.kits = emptyList()
    }

    private fun kit(table: String, game: String = "engine = 'black2'\ncode = 'IMWE'\nrevision = 0\ncrc32 = '0123abcd'") = """
format = 1
[kit]
id = 'test.boundless'
name = 'Boundless test'
author = 'Test'
version = 1
[game]
title = 'Boundless Black 2'
version = 'v9.9'
$game
$table
"""

    private fun refused(text: String, why: String) {
        try {
            GameKits.read(text, official = false)
            fail("taken:\n$text")
        } catch (e: KitError) {
            assertTrue("$why: ${e.message}", e.message.orEmpty().contains(why))
        }
    }

    private fun BoundlessBlack2.Build.fields() = listOf(arm9Crc, arm9Size, chart, newSpecies, itemIconGaps, itemIconGapCount,
        newMachines, itcmInArm9, ramShift)

    @Test
    fun aBuildSpelledOutIsTheAppsOwn() {
        val v = BoundlessBlack2.V1_0_9
        val k = GameKits.read(kit("""
            [boundless]
            arm9Crc = 0x${v.arm9Crc.toString(16)}
            arm9Size = 0x${v.arm9Size.toString(16)}
            chart = 0x${v.chart.toString(16)}
            newSpecies = 0x${v.newSpecies.toString(16)}
            itemIconGaps = 0x${v.itemIconGaps.toString(16)}
            itemIconGapCount = ${v.itemIconGapCount}
            newMachines = 0x${v.newMachines.toString(16)}
            itcmInArm9 = 0x${v.itcmInArm9.toString(16)}
            ramShift = 0x${v.ramShift.toString(16)}
        """.trimIndent()), official = false)
        val b = k.boundless!!
        assertNull(k.ds)
        assertEquals(GameKind.BLACK2, k.kind)
        assertEquals(v.fields(), b.fields())
        assertEquals("v9.9", b.version)
    }

    @Test
    fun aBuildOnABuiltInOneChangesWhatMoved() {
        val k = GameKits.read(kit("[boundless]\nbase = 'v1.0.9'\narm9Crc = 0x12345678\narm9Size = 0x90400\nitcmInArm9 = 0xBBD00"), official = false)
        val v = BoundlessBlack2.V1_0_9
        val b = k.boundless!!
        assertEquals(listOf(0x12345678L, 0x90400L, v.chart, v.newSpecies, v.itemIconGaps, v.itemIconGapCount, v.newMachines, 0xBBD00, v.ramShift),
            b.fields())
        // Builds: each its own crc32 and table on top of the kit's.
        val two = GameKits.read(kit("[boundless]\nbase = 'v1.0.9'\n[build.next]\ncrc32 = '0badf00d'\n[build.next.boundless]\narm9Crc = 0x0BADF00D",
            game = "engine = 'black2'\ncode = 'IMWE'\nrevision = 0"), official = false)
        assertNull(two.boundless)
        assertEquals(0x0BADF00DL, two.builds.single().boundless!!.arm9Crc)
        assertEquals(v.chart, two.builds.single().boundless!!.chart)
    }

    /** A kit over v1.1.0 keeps its moved ARM9 and its machines' records unless it says otherwise; an older base, the
     * defaults (from 1.7.1-beta.5). */
    @Test
    fun aBuildOnV1_1_0KeepsItsArm9OffsetAndMachines() {
        val v = BoundlessBlack2.V1_1_0
        val b = GameKits.read(kit("[boundless]\nbase = 'v1.1.0'\narm9Crc = 0x12345678\narm9Size = 0x92400"), official = false).boundless!!
        assertEquals(listOf(v.arm9Offset, v.machineCount.toLong(), v.machineStride.toLong()),
            listOf(b.arm9Offset, b.machineCount.toLong(), b.machineStride.toLong()))
        assertEquals(0x92400L, b.arm9Size)
        val old = GameKits.read(kit("[boundless]\nbase = 'v1.0.10'\narm9Crc = 0x12345678"), official = false).boundless!!
        assertEquals(listOf(BoundlessBlack2.SIG_ARM9_OFFSET, 25L, 6L),
            listOf(old.arm9Offset, old.machineCount.toLong(), old.machineStride.toLong()))
        val set = GameKits.read(kit("[boundless]\nbase = 'v1.0.10'\narm9Offset = 0x1D176000\nmachineCount = 101\nmachineStride = 8"),
            official = false).boundless!!
        assertEquals(listOf(0x1D176000L, 101L, 8L), listOf(set.arm9Offset, set.machineCount.toLong(), set.machineStride.toLong()))
        refused(kit("[boundless]\nbase = 'v1.1.0'\narm9Offset = 0x1D177000"), "arm9Offset")
        refused(kit("[boundless]\nbase = 'v1.1.0'\nmachineCount = 0"), "machineCount")
        refused(kit("[boundless]\nbase = 'v1.1.0'\nmachineStride = 2"), "machineStride")
    }

    @Test
    fun whatABoundlessKitCantBe() {
        refused(kit("[boundless]\nbase = 'v1.0.9'", game = "engine = 'black2'\ncode = 'IREO'\nrevision = 0\ncrc32 = '0123abcd'"), "Boundless")
        refused(kit("[boundless]\nbase = 'v1.0.9'", game = "engine = 'black'\ncode = 'IMWE'\nrevision = 0\ncrc32 = '0123abcd'"), "Boundless")
        refused(kit("[boundless]\nbase = 'v1.0.9'\n[ds]\nsSaveDataPtr = 0x02000000"), "[ds]")
        refused(kit("[boundless]\narm9Crc = 0x12345678"), "needs")
        refused(kit("[boundless]\nbase = 'v2.0'"), "base")
        refused(kit("[boundless]\nbase = 'v1.0.9'\narm9Size = 0x10"), "arm9Size")
        refused(kit("[boundless]\nbase = 'v1.0.9'\nramShift = 0x3"), "ramShift")
        refused(kit("[boundless]\nbase = 'v1.0.9'\nwhatever = 1"), "whatever")
    }

    /** A cart image just big enough for [BoundlessBlack2.buildOf]: the header and the ARM9 at its offset. */
    private fun cart(arm9: ByteArray): (Long, Int) -> ByteArray? {
        val head = ByteArray(0x30)
        "POKEMON B2".toByteArray().copyInto(head, 0)
        "IMWE".toByteArray().copyInto(head, 0x0C)
        fun put(at: Int, v: Long) { for (i in 0..3) head[at + i] = (v shr (8 * i)).toByte() }
        put(0x20, BoundlessBlack2.SIG_ARM9_OFFSET)
        put(0x2C, arm9.size.toLong())
        return { off, len ->
            when (off) {
                0L -> head.copyOf(len)
                BoundlessBlack2.SIG_ARM9_OFFSET -> arm9.copyOf(len)
                else -> null
            }
        }
    }

    @Test
    fun theKitsBuildIsFoundByItsArm9First() {
        val arm9 = ByteArray(0x90400) { (it * 31 + 7).toByte() }
        val crc = CRC32().apply { update(arm9) }.value
        val read = cart(arm9)
        assertNull(BoundlessBlack2.buildOf(read))
        val k = GameKits.read(kit("[boundless]\nbase = 'v1.0.9'\narm9Crc = 0x${crc.toString(16)}\narm9Size = 0x90400\nramShift = 0x100"),
            official = false)
        BoundlessBlack2.kitBuilds = listOf(k.boundless!!)
        assertSame(k.boundless, BoundlessBlack2.buildOf(read))
        // Its config: Boundless's, its buffers at its own shift, the same one each time.
        val cfg = gen5BoundlessConfig(k.boundless)
        assertTrue(cfg.isBoundless)
        assertEquals(0x02208904L + 0x100, cfg.extraDex!!.data)
        assertSame(cfg, gen5BoundlessConfig(k.boundless))
        // A build at a built-in one's shift shares its config.
        assertSame(GEN5_BLACK2_BOUNDLESS_V1_0_8, gen5BoundlessConfig(BoundlessBlack2.V1_0_9))
        assertSame(GEN5_BLACK2_BOUNDLESS, gen5BoundlessConfig(BoundlessBlack2.V1_0))
        assertFalse(GEN5_BLACK2.isBoundless)
    }

    @Test
    fun theKitsCartIsFoundByItsHeaderAndCrc() {
        val k = GameKits.read(kit("[boundless]\nbase = 'v1.0.9'\narm9Crc = 0x12345678"), official = false)
        GameKitRegistry.enabled = true
        GameKitRegistry.kits = listOf(k)
        assertSame(k.boundless, GameKitRegistry.forRom(null, "0123abcd", 512L shl 20, "IMWE", 0)!!.boundless)
        assertNull(GameKitRegistry.forRom(null, "0123abcd", 512L shl 20, "IREO", 0))
    }

    /** The official kit (kits/official/boundless-black2/kit.toml) carries v1.0.10 for a 1.7.1 that doesn't know it yet:
     * its build must be the app's own, field for field, and be found by the cart's CRC32. */
    @Test
    fun theOfficialKitsV1_0_10IsTheAppsOwn() {
        val file = listOf(java.io.File("../kits/official/boundless-black2/kit.toml"), java.io.File("kits/official/boundless-black2/kit.toml"))
            .first { it.isFile }
        val k = GameKits.read(file.readText(), official = true)
        val b = k.builds.single { it.game.gameVersion == "v1.0.10" }
        assertEquals(BoundlessBlack2.V1_0_10.fields(), b.boundless!!.fields())
        assertEquals(setOf(BoundlessBlack2.V1_0_10_SHA1), b.game.sha1s)
        GameKitRegistry.enabled = true
        GameKitRegistry.kits = listOf(k)
        assertEquals(BoundlessBlack2.V1_0_10.arm9Crc, GameKitRegistry.forRom(null, "244b8704", 512L shl 20, "IMWE", 0)!!.boundless!!.arm9Crc)
    }
}
