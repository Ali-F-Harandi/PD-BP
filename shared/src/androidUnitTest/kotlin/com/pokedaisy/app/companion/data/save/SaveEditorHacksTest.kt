package com.pokedaisy.app.companion.data.save

import com.pokedaisy.app.companion.data.NdsArt
import com.pokedaisy.app.companion.data.RETAIL_ROM_DIR
import com.pokedaisy.app.companion.data.RomIdentityReader
import java.io.File
import okio.Path.Companion.toOkioPath
import okio.Path.Companion.toPath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/** [SaveEditorHacks] off turns the ROM hacks away (GBA by hash, DS by family) and leaves retail carts alone. */
class SaveEditorHacksTest {
    private val gba = File(RETAIL_ROM_DIR)
    private val nds = File(File(RETAIL_ROM_DIR).parentFile, "nds")

    private fun <T> with(on: Boolean, block: () -> T): T {
        val was = SaveEditorHacks.enabled
        SaveEditorHacks.enabled = on
        try { return block() } finally { SaveEditorHacks.enabled = was }
    }

    private fun format(rom: File) =
        Gen3SaveReader.formatFor(RomIdentityReader.forPath(rom.absolutePath.toPath())) { rom.length() }

    @Test fun gbaHackOnlyWithTheFlag() {
        val rom = File(gba, "Pokemon Unbound (v2.1.1.1).gba")
        assumeTrue("needs the Unbound ROM", rom.isFile)
        assertNull(with(false) { format(rom) })
        assertEquals(Gen3SaveFormat.UNBOUND, with(true) { format(rom) })
    }

    @Test fun gbaRetailEitherWay() {
        val rom = gba.listFiles().orEmpty().firstOrNull { it.name.startsWith("Pokemon - Emerald Version (USA") && it.extension == "gba" }
        assumeTrue("needs retail Emerald", rom != null)
        assertEquals(Gen3SaveFormat.EMERALD, with(false) { format(rom!!) })
        assertEquals(Gen3SaveFormat.EMERALD, with(true) { format(rom!!) })
    }

    @Test fun dsHackOnlyWithTheFlag() {
        val rom = File(nds, "Pokemon Renegade Platinum (v1.3.0).nds")
        assumeTrue("needs the Renegade Platinum ROM", rom.isFile)
        assertTrue(SaveEditorHacks.isDsHack("CPUE", rom.toOkioPath()))
        assertNull(with(false) { NdsArt.readSaveTables(rom.toOkioPath()) })
        assertEquals("renegade-platinum", with(true) { NdsArt.readSaveTables(rom.toOkioPath()) }?.family)
    }

    @Test fun dsRetailEitherWay() {
        val rom = nds.listFiles().orEmpty().firstOrNull { it.name.startsWith("Pokemon - Platinum Version (USA) (Rev 1)") && it.extension == "nds" }
        assumeTrue("needs Platinum USA rev 1", rom != null)
        assertTrue(!SaveEditorHacks.isDsHack("CPUE", rom!!.toOkioPath()))
        assertNotNull(with(false) { NdsArt.readSaveTables(rom.toOkioPath()) })
    }
}
