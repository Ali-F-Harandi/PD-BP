package com.pokedaisy.app.companion.data

import okio.Path.Companion.toOkioPath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/** ALWAYS CATCH's place ([AlwaysCatch]): the Master Ball test's `bne` in Cmd_handleballthrow, pinned where it was played
 * headless (Royal Sapphire, Modern Emerald) and on retail FireRed rev 1 / Emerald and found in every retail cart; and
 * the sure catch's odds test in the hacks with their own ball code. Skips a ROM that isn't here. */
class AlwaysCatchTest {
    private fun hex(v: Long) = "%08X".format(v)
    private fun bytes(b: ByteArray) = b.joinToString("") { "%02x".format(it) }

    @Test
    fun pinnedPlaces() {
        for ((name, at, value) in listOf(
            Triple("Pokemon - FireRed Version (USA, Europe) (Rev 1).gba", "0802D77A", "0128c046"),
            Triple("Pokemon - Emerald Version (USA, Europe).gba", "0805660E", "0128c046"),
            // RiverTeal: retail's function behind a wrapper in the table's place (its own ball first), played headless.
            Triple("Pokemon RiverTeal (2026-12-07).gba", "0805660E", "0128c046"),
            // Retail Sapphire rev 1's code, played headless: caught with the patch, broke free without.
            Triple("Pokemon Royal Sapphire (v1.7).gba", "0802B8C6", "0128c046"),
            // gcc's shape (`cmp r3, #1; bne +0; b <the Master Ball's path>`), played headless the same way.
            Triple("Pokemon Modern Emerald (v3.6).gba", "08096008", "012bc046"),
        )) {
            val rom = File(RETAIL_ROM_DIR + name).takeIf { it.isFile } ?: continue
            val w = AlwaysCatch.find(rom.toOkioPath())!!.writes.single()
            assertEquals(name, at, hex(w.addr))
            assertEquals(name, value, bytes(w.value))
            assertEquals(name, value.substring(0, 4) + "00d1", bytes(w.expect))
        }
    }

    /** The hacks whose ball code is their own, by the sure catch's `odds > 254` ([AlwaysCatch.findOdds]): the compare's
     * place, and its branch before and after. The first five played headless; none is retail's dead copy (0802D6BC). */
    @Test
    fun hacksWithTheirOwnBallCode() {
        var seen = 0
        for ((name, want) in listOf(
            "Pokemon Pisces (v1.5.4)" to "080A03EC 59d9 c046",
            "Pokemon Wishes of Tomorrow (v1.3.2)" to "080AE1D0 1bd8 1be0",
            "Pokemon Generation 3 Evolved (v1.0.26)" to "080B47C4 1bd8 1be0",
            "Pokemon Quetzal (Alpha 9.0) (English)" to "08086896 00d8 00e0",
            "Pokemon Rhythm (v1.7.1)" to "09457912 1cd9 c046",
            "Pokemon Unbound (v2.1.1.1)" to "089C8D58 63d9 c046",
            "Pokemon Unbound (v2.1.1.1) (German v2.1.3)" to "089C8D58 63d9 c046",
            "Pokemon Radical Red (v4.1)" to "0907D552 1cd9 c046",
            "Pokemon Azoth (Beta 33) (English)" to "09D0F2D8 2ed9 c046",
            "Pokemon GS Chronicles (v2.7.6)" to "09C83EB2 58d9 c046",
            "Pokemon Sword and Shield Ultimate Plus (v1.2.1.2) (Casual and Performance Patch)" to "094572A2 1bd9 c046",
            "Pokemon Monomyth (v1.2)" to "08046974 35d9 c046",
            "Pokemon Epsilon Emerald (v1.0.6)" to "08873848 71d9 c046",
            "Pokemon Lazarus (v2.0)" to "080A7354 05d8 05e0",
            "Pokemon Emerald Seaglass (v3.0)" to "080A6286 00d8 00e0",
            "Pokemon Heart and Soul (v2.0.6)" to "080AD3B0 1dd8 1de0",
            "Pokemon SoulGold (v1.2.1)" to "080A6C90 55d8 55e0",
            "Pokemon Super Emerald (v1.8)" to "080A079C 00d9 c046",
            // Their code isn't told apart: retail's dead copy (Amethyst, Hyper Emerald), no odds at all (Elite Redux).
            "Pokemon Amethyst (v1.4.3)" to null,
            "Pokemon Hyper Emerald Lost Artifacts (v5.7)" to null,
            "Pokemon Elite Redux (2.65.5.2b)" to null,
        )) {
            val rom = File("$RETAIL_ROM_DIR$name.gba").takeIf { it.isFile } ?: continue
            val w = AlwaysCatch.find(rom.toOkioPath())?.writes?.single()
            assertEquals(name, want, w?.let { "${hex(it.addr)} ${bytes(it.expect.copyOfRange(2, 4))} ${bytes(it.value.copyOfRange(2, 4))}" })
            w?.let { assertEquals(name, bytes(it.expect.copyOf(2)), bytes(it.value.copyOf(2))) }
            seen++
        }
        println("own ball code: $seen ROMs")
    }

    @Test
    fun everyRetailBuild() {
        val dir = File(System.getProperty("multiRomDir") ?: RETAIL_ROM_DIR)
        assumeTrue(dir.isDirectory)
        var checked = 0
        for (f in retailRomFiles(dir).filter { listOf("Pirate", "Debug").none { x -> x in it.name } }) {
            assertNotNull(f.name, AlwaysCatch.find(f.toOkioPath()))
            checked++
        }
        assertTrue("checked $checked", checked >= 10)
    }

    @Test
    fun nothingInAnEmptyRom() {
        assertNull(AlwaysCatch.find(LittleEndianBytes(ByteArray(0x1000))))
    }
}
