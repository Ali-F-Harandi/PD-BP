package com.pokedaisy.app.companion.data

import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * Mystery Dungeon's item descriptions, read from the player's carts ([PmdArt.redItemText], [PmdArt.explorersItemText]) and
 * never bundled: the game codes stripped to one line. Skipped without the ROMs; pins only the start of a line or two.
 */
class PmdItemTextTest {
    private val dir = java.io.File(RETAIL_ROM_DIR).parentFile

    private fun nds(name: String) = java.io.File(dir, "nds/Pokemon Mystery Dungeon - $name.nds")

    private fun messages(rom: java.io.File): ByteArray? = withRomFile(okio.Path.Companion.run { rom.absolutePath.toPath() }) { f ->
        NdsArt.file(f, f.readFully(0, 0x200), "MESSAGE/text_e.str")
    }

    @Test fun redRescueTeam() {
        val rom = java.io.File(dir, "gba/Pokemon Mystery Dungeon - Red Rescue Team (USA, Australia).gba")
        assumeTrue("no Red Rescue Team ROM at $rom", rom.isFile)
        val text = PmdArt.redItemText(rom.readBytes())
        assertEquals(itemNamesPmdRed.keys.max(), text.keys.max())
        assertEquals("A throwing item that inflicts damage if it hits.", text[1])
        // Colour codes gone, the apostrophe's ~27 a character.
        assertEquals(true, text[70]!!.startsWith("A food item that has no special effect. It does slightly fill the Pokémon's Belly."))
    }

    @Test fun redRescueTeamEurope() {
        // Five languages: itempara's text pointers are empty, the English table found by its first entry.
        val rom = java.io.File(dir, "gba/Pokemon Mystery Dungeon - Red Rescue Team (Europe) (En,Fr,De,Es,It).gba")
        assumeTrue("no European Red Rescue Team ROM at $rom", rom.isFile)
        val text = PmdArt.redItemText(rom.readBytes())
        assertEquals("No information available.", text[0])
        assertEquals(true, text[1]!!.startsWith("A throwing item that inflicts damage"))
        assertEquals(itemNamesPmdRed.keys.max(), text.keys.max())
    }

    @Test fun explorersCarts() {
        for ((name, count) in listOf("Explorers of Sky (USA)" to 1400, "Explorers of Time (USA)" to 1000,
            "Explorers of Darkness (Europe) (En,Fr,De,Es,It)" to 1000)) {
            val rom = nds(name)
            assumeTrue("no $name ROM at $rom", rom.isFile)
            val text = PmdArt.explorersItemText(messages(rom)!!)
            assertEquals(name, count, text.keys.max() + 1)
            assertEquals(name, "No information available.", text[0])
            // Oran Berry: [CS:E]HP[CR] read as its word.
            assertEquals(name, true, text[70]!!.startsWith("A food item that restores HP."))
        }
    }
}
