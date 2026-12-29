package com.pokedaisy.app.companion.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/** TEXT CLICK's places ([TextClick], [GbGamePatches.Found.click]): the shapes on made-up code, and the carts played headless.
 * Skips a ROM that isn't here. */
class TextClickTest {
    private fun bytes(b: ByteArray) = b.joinToString("") { "%02x".format(it) }
    private fun hex(s: String) = s.replace(" ", "").chunked(2).map { it.toInt(16).toByte() }.toByteArray()
    private fun rom(vararg at: Pair<Int, String>, size: Int = 0x20000) =
        ByteArray(size).also { r -> for ((o, h) in at) hex(h).copyInto(r, o) }
    private fun shown(p: InstantText.Patch?) = p?.writes?.map { "%x %s>%s".format(it.addr, bytes(it.expect), bytes(it.value)) }

    // FireRed's two waits (`movs r4, #1` before the sound), then Ruby's second one, without it. Both call 0x722CC.
    private val first = 0x565E to "0748 c18d 0320 0840 0028 03d0 0124 0520 6cf0 2dfe"
    private val second = 0x56A4 to "0648 c18d 0320 0840 0028 03d0 0124 0520 6cf0 0afe"

    @Test
    fun bothWaitsOrNothing() {
        assertEquals(listOf("800566e 6cf02dfe>c046c046", "80056b4 6cf00afe>c046c046"), shown(TextClick.find(LittleEndianBytes(rom(first, second)))))
        assertNull(TextClick.find(LittleEndianBytes(rom(first))))
        // The second one calling something else, and a third place: not the code we know.
        assertNull(TextClick.find(LittleEndianBytes(rom(first, 0x56A4 to second.second.replace("0afe", "0bfe")))))
        assertNull(TextClick.find(LittleEndianBytes(rom(first, second, 0x6000 to first.second))))
        // Past the text code's 64 KB the same shape is a menu's.
        assertNull(TextClick.find(LittleEndianBytes(rom(first, 0x156A4 to second.second))))
        assertNull(TextClick.find(LittleEndianBytes(ByteArray(0x20000))))
        assertNull(TextClick.find(LittleEndianBytes(ByteArray(8))))
    }

    @Test
    fun gameBoyShapes() {
        val header = 0x104 to "ceed"
        val gen1 = "fa30d1 fe04 2808 cd7f38 3e90 c3b123 0e41 c33937"
        val yellow = "fa2ad1 fe04 280b cd5238 cd3e37 3e90 c33822 0e41 c32f37"
        val gen2 = "fadcc2 a7 200e cdc50a d5 110800 cdb63c d1 c9 0e41 c34104"
        assertEquals(listOf("100038be c3b123>c9"), shown(GbGamePatches.find(rom(header, 0x38B2 to gen1))!!.click))
        assertEquals(listOf("1000389d c33822>c9"), shown(GbGamePatches.find(rom(header, 0x388E to yellow))!!.click))
        assertEquals(listOf("10000abc cdb63c>000000"), shown(GbGamePatches.find(rom(header, 0xAAF to gen2))!!.click))
        assertNull(GbGamePatches.find(rom(header, 0xAAF to gen2, 0x1AAF to gen2))!!.click)
        assertNull(GbGamePatches.find(rom(header))!!.click)
    }

    @Test
    fun retailCarts() {
        var seen = 0
        for ((name, at) in listOf(
            "Pokemon - FireRed Version (USA).gba" to listOf(0x0800566EL, 0x080056B4L),
            "Pokemon - Emerald Version (USA, Europe).gba" to listOf(0x0800568AL, 0x080056D0L),
            "Pokemon - Ruby Version (USA, Europe) (Rev 2).gba" to listOf(0x08003628L, 0x080045F0L),
            "Pocket Monsters - Ruby (Japan).gba" to listOf(0x08002F02L, 0x08003FDEL),
            "Pocket Monsters - Sapphire (Japan) (Rev 1).gba" to listOf(0x08002F02L, 0x08003FDEL),
        )) {
            val f = File(RETAIL_ROM_DIR + name).takeIf { it.isFile } ?: continue
            seen++
            assertEquals(name, at, TextClick.find(LittleEndianBytes(f.readBytes()))!!.writes.map { it.addr })
        }
        for ((name, at) in listOf(
            "Pokemon - Crystal Version (USA, Europe) (Rev 1).gbc" to 0xABC, "Pokemon - Kristall-Edition (Germany).gbc" to 0xABC,
            "Pokemon - Gold Version (USA, Europe) (SGB Enhanced) (GB Compatible).gbc" to 0xA6D,
            "Pokemon - Silberne Edition (Germany) (SGB Enhanced) (GB Compatible).gbc" to 0xA6D,
            "Pokemon - Rote Edition (Germany) (SGB Enhanced).gb" to 0x38BE, "Pokemon - Version Bleue (France) (SGB Enhanced).gb" to 0x38C1,
            "Pocket Monsters - Green Version (Japan) (En) (v1.0) (LandaR).gb" to 0x38ED,
            "Pokemon - Red Version (USA, Europe) (SGB Enhanced).gb" to 0x38A4,
            "Pokemon - Yellow Version - Special Pikachu Edition (USA, Europe) (CGB+SGB Enhanced).gb" to 0x389D,
        )) {
            val f = File(RETAIL_ROM_DIR.replace("/gba/", "/gbc/") + name).takeIf { it.isFile } ?: continue
            seen++
            assertEquals(name, listOf(GbGamePatches.TAG + at), GbGamePatches.find(f.readBytes())!!.click!!.writes.map { it.addr })
        }
        println("TextClickTest: $seen carts")
        assumeTrue(seen > 0)
    }
}
