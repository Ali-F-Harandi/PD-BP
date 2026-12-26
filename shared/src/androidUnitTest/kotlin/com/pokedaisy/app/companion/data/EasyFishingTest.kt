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

    /** The newer engines' two places ([EasyFishing.findNewer]): the roll that ends in "no bite" (its branch before and after),
     * and the `strh` that starts another round of dots. Called headless on the first ten, 16 bites each on a map made to have
     * fish: some "no bite" unpatched, 16 of 16 patched, and one round leads to the hook (EasyFishing's note in ROM_FEATURES). */
    @Test
    fun newerEngines() {
        fun hex(b: ByteArray) = b.joinToString("") { "%02x".format(it) }
        var seen = 0
        for ((name, want) in listOf(
            "Pokemon Emerald Imperium (v1.3.1)" to "0813BF82 d1d9 c046, 0813C0CC",
            "Pokemon SoulGold (v1.2.1)" to "08168F80 c0d8 c046, 08168BC0",
            "Pokemon Emerald Seaglass (v3.0)" to "0812F81A d7d9 c046, 0812F964",
            "Pokemon Wishes of Tomorrow (v1.3.2)" to "0815325A b7d3 c046, 08152EDC",
            "Pokemon Generation 3 Evolved (v1.0.26)" to "0815B5B8 bcd3 c046, 0815B278",
            "Pokemon Super Emerald (v1.8)" to "0815646C bcd3 c046, 081560F8",
            "Pokemon Platinum Emerald (v0.54.8)" to "081235C2 cad8 c046, 081230B0",
            "Super Mariomon (v1.5.2 Anniversary)" to "080B19BE 05d0 05e0",
            "Pokemon Pisces (v1.5.4)" to "080D91C6 05d0 05e0",
            "Pokemon R.O.W.E. (v2.1.9.1 Experimental)" to "080CB7FE 05d0 05e0",
            "Pokemon RecordKeepers (v1.2.1)" to "0812FAE8 a8d9 c046, 0812F270",
            "Pokemon Emerald Legacy (v1.1.4)" to "0808DC0A 05d0 05e0",
            // No roll there: every cast bites by itself (Lazarus), or rules of its own (Journey).
            "Pokemon Lazarus (v2.0)" to null,
            "Pokemon Journey (v1.0.4)" to null,
        )) {
            val f = File("$RETAIL_ROM_DIR$name.gba").takeIf { it.isFile } ?: continue
            val w = EasyFishing.find(f.toOkioPath())?.writes
            assertEquals(name, want, w?.let { "%08X ".format(it[0].addr) + hex(it[0].expect) + " " + hex(it[0].value) + (it.drop(1).joinToString("") { x -> ", %08X".format(x.addr) }) })
            seen++
        }
        println("newer engines: $seen ROMs")
    }
}
