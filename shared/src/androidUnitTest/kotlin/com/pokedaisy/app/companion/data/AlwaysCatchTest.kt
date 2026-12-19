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
 * headless (Royal Sapphire, Modern Emerald) and on retail FireRed rev 1 / Emerald, found in every retail cart, and turned
 * away where CFRU runs its own catching. Skips a ROM that isn't here. */
class AlwaysCatchTest {
    private fun hex(v: Long) = "%08X".format(v)
    private fun bytes(b: ByteArray) = b.joinToString("") { "%02x".format(it) }

    @Test
    fun pinnedPlaces() {
        for ((name, at, value) in listOf(
            Triple("Pokemon - FireRed Version (USA, Europe) (Rev 1).gba", "0802D77A", "0128c046"),
            Triple("Pokemon - Emerald Version (USA, Europe).gba", "0805660E", "0128c046"),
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

    /** CFRU's hacks keep the retail function, but no table the code loads points at it. */
    @Test
    fun notWhereCfruCatches() {
        for (name in listOf("Pokemon Unbound (v2.1.1.1).gba", "Pokemon Amethyst (v1.4.3).gba")) {
            val rom = File(RETAIL_ROM_DIR + name).takeIf { it.isFile } ?: continue
            assertNotNull(name, AlwaysCatch.site(LittleEndianBytes(rom.readBytes())))
            assertNull(name, AlwaysCatch.find(rom.toOkioPath()))
        }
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
