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
     * inlined step counter. */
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

    /** The start of the low-HP sound in the hacks whose code writes it another way or has unrelated calls with the same
     * number, played headless in the first six (a lead with 2 HP into a wild battle: the sound's song on a player without,
     * never with), and none where no start is near a stop. */
    @Test
    fun beepInOtherBuilds() {
        for ((name, at) in listOf(
            "Pokemon Generation 3 Evolved (v1.0.26)" to "08081B8E",
            "Pokemon Wishes of Tomorrow (v1.3.2)" to "0807B03A",
            "Pokemon Super Emerald (v1.8)" to "08075C82",
            "Pokemon Monomyth (v1.2)" to "0805005E",
            "Pokemon RecordKeepers (v1.2.1)" to "0806FC74",
            "Pokemon Clover (v1.3.3)" to "080352A6",
            "Pokemon Radical Red (v4.1)" to "080352A6",
            "Pokemon SoulGold (v1.2.1)" to "0808066A",
            "Pokemon Heart and Soul Legends (M9.17f)" to "08081EEE",
            "Pokemon Light and Shadow (v2.0.4)" to "080798C4",
            "Pokemon Wild Indigo (v1.0.2)" to "0807B006",
            "Pokemon Dreamstone Mysteries" to "0806DBB8",
            "Pokemon Too Many Types 2 (v1.5.2)" to "08073D3A",
            // The lone call with the number there is a row of numbers, not the sound.
            "Pokemon Elite Redux (2.65.3b)" to null,
            "Pokemon R.O.W.E. (v2.1.9.1 Experimental)" to null,
        )) {
            val rom = File("$RETAIL_ROM_DIR$name.gba").takeIf { it.isFile } ?: continue
            val w = QuietPatches.find(rom.toOkioPath())?.beep?.writes?.single()
            assertEquals(name, at, w?.let { hex(it.addr) })
            if (w != null) assertEquals(name, "c046c046", w.value.joinToString("") { "%02x".format(it) })
        }
    }

    /** Field poison where the map header's register differs (Generation 3 Evolved) and where all of it is inlined (Heart and
     * Soul Legends: the fourth step's `bne` always taken). Each walked headless, a poisoned lead losing 14 HP without, 0 with. */
    @Test
    fun poisonInOtherBuilds() {
        for ((name, at, value) in listOf(
            Triple("Pokemon Generation 3 Evolved (v1.0.26)", "0814004C", "0020c046"),
            Triple("Pokemon Heart and Soul Legends (M9.17f)", "081749A8", "00e0"),
            Triple("Pokemon Heart and Soul Legends (M9.16)", "08179FA0", "00e0"),
        )) {
            val rom = File("$RETAIL_ROM_DIR$name.gba").takeIf { it.isFile } ?: continue
            val w = QuietPatches.find(rom.toOkioPath())!!.poison!!.writes.single()
            assertEquals(name, at, hex(w.addr))
            assertEquals(name, value, w.value.joinToString("") { "%02x".format(it) })
        }
        // No field poison in that game's own rules: nothing to turn off.
        val none = File(RETAIL_ROM_DIR + "Pokemon Wishes of Tomorrow (v1.3.2).gba").takeIf { it.isFile } ?: return
        assertNull(QuietPatches.find(none.toOkioPath())?.poison)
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
