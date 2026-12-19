package com.pokedaisy.app.companion.data

import okio.Path.Companion.toOkioPath
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/** EASY FISHING's places ([EasyFishing]): pinned on English FireRed rev 1, Emerald and Ruby rev 1, found in every retail
 * cart. Skips a ROM that isn't here. */
class EasyFishingTest {
    private fun hex(v: Long) = "%08X".format(v)
    private fun rom(name: String) = File(RETAIL_ROM_DIR + name).takeIf { it.isFile }

    @Test
    fun englishRetail() {
        rom("Pokemon - Emerald Version (USA, Europe).gba")?.let {
            val f = EasyFishing.find(it.toOkioPath())!!
            assertEquals(listOf("0808CB22", "0808CC54"), f.writes.map { w -> hex(w.addr) })
            assertArrayEquals(byteArrayOf(0x05, 0xE0.toByte()), f.writes[0].value) // beq -> b
        }
        rom("Pokemon - FireRed Version (USA, Europe) (Rev 1).gba")?.let {
            assertEquals(listOf("0805D54C", "0805D666"), EasyFishing.find(it.toOkioPath())!!.writes.map { w -> hex(w.addr) })
        }
        rom("Pokemon - Ruby Version (USA, Europe) (Rev 1).gba")?.let {
            // The coin toss after Random, not ShowDots' "A pressed too early" test before it.
            assertEquals(listOf("0805A5AE", "0805A6C4"), EasyFishing.find(it.toOkioPath())!!.writes.map { w -> hex(w.addr) })
        }
    }

    @Test
    fun everyRetailBuild() {
        val dir = File(System.getProperty("multiRomDir") ?: RETAIL_ROM_DIR)
        assumeTrue(dir.isDirectory)
        var checked = 0
        for (f in retailRomFiles(dir).filter { listOf("Pirate", "Debug").none { x -> x in it.name } }) {
            assertNotNull(f.name, EasyFishing.find(f.toOkioPath()))
            checked++
        }
        assertTrue("checked $checked", checked >= 15)
    }

    @Test
    fun nothingInAnEmptyRom() {
        assertNull(EasyFishing.find(LittleEndianBytes(ByteArray(0x1000))))
    }
}
