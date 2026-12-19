package com.pokedaisy.app.companion.data

import okio.Path.Companion.toOkioPath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/** LOW HP BEEP / FIELD POISON's places ([QuietPatches]): pinned on FireRed rev 1 and Emerald at what was played headless,
 * and found in every FireRed / LeafGreen / Emerald / Ruby / Sapphire cart. Skips a ROM that isn't here. */
class QuietPatchesTest {
    private fun hex(v: Long) = "%08X".format(v)

    @Test
    fun retailFireRedRev1AndEmerald() {
        File(RETAIL_ROM_DIR + "Pokemon - FireRed Version (USA, Europe) (Rev 1).gba").takeIf { it.isFile }?.let { rom ->
            val f = QuietPatches.find(rom.toOkioPath())!!
            assertEquals("080352BA", hex(f.beep!!.writes.single().addr))
            assertEquals("0806D7D8", hex(f.poison!!.writes.single().addr))
        }
        File(RETAIL_ROM_DIR + "Pokemon - Emerald Version (USA, Europe).gba").takeIf { it.isFile }?.let { rom ->
            val f = QuietPatches.find(rom.toOkioPath())!!
            assertEquals("0805E9F2", hex(f.beep!!.writes.single().addr))
            assertEquals("0809CBB6", hex(f.poison!!.writes.single().addr))
        }
    }

    /** gcc's shape ([QuietPatches] FIELD POISON's newer finder): Heart and Soul v2.0.6's DoPoisonFieldEffect call, after its
     * inlined step counter. Its low-HP beep isn't agbcc's: none. */
    @Test
    fun heartAndSoul() {
        val rom = File(RETAIL_ROM_DIR + "Pokemon Heart and Soul (v2.0.6).gba").takeIf { it.isFile } ?: return
        val f = QuietPatches.find(rom.toOkioPath())!!
        val w = f.poison!!.writes.single()
        assertEquals("08137890", hex(w.addr))
        assertEquals("0020c046", w.value.joinToString("") { "%02x".format(it) })
    }

    /** The same gcc shape in Dreamstone Mysteries and Platinum Emerald v0.52.1 / v0.54.8, each walked headless with a poisoned lead
     * (docs/ROM_FEATURES.md's FIELD POISON line): one place each. */
    @Test
    fun dreamstoneAndPlatinumEmerald() {
        for ((name, at) in listOf(
            "Pokemon Dreamstone Mysteries.gba" to "08125E4C",
            "Pokemon Platinum Emerald (v0.52.1).gba" to "081058CC",
            "Pokemon Platinum Emerald (v0.54.8).gba" to "0810704C",
            // Not inlined there: the `bl` itself, `subs r0, #2` after it.
            "Pokemon Modern Emerald (v3.6).gba" to "08106506",
        )) {
            val rom = File(RETAIL_ROM_DIR + name).takeIf { it.isFile } ?: continue
            val w = QuietPatches.find(rom.toOkioPath())!!.poison!!.writes.single()
            assertEquals(name, at, hex(w.addr))
            assertEquals(name, "0020c046", w.value.joinToString("") { "%02x".format(it) })
        }
    }

    @Test
    fun everyRetailBuild() {
        val dir = File(System.getProperty("multiRomDir") ?: RETAIL_ROM_DIR)
        assumeTrue(dir.isDirectory)
        var checked = 0
        for (f in retailRomFiles(dir).filter { listOf("Pirate", "Debug").none { x -> x in it.name } }) {
            val found = QuietPatches.find(f.toOkioPath())
            assertNotNull(f.name, found?.beep)
            assertNotNull(f.name, found?.poison)
            checked++
        }
        assertTrue("checked $checked", checked >= 15)
    }

    @Test
    fun nothingInAnEmptyRom() {
        assertNull(QuietPatches.find(LittleEndianBytes(ByteArray(0x1000))))
    }
}
