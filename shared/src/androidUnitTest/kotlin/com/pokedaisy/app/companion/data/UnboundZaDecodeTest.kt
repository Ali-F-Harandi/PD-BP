package com.pokedaisy.app.companion.data

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/** English Unbound v2.1.1.1 with the unofficial ZA Megas patch v1.2: English's RAM and names, the Spanish ZA build's moved
 * tables (its 43 forms and 41 Mega Stones). The fixture is the user's English save booted in it (see its README). */
class UnboundZaDecodeTest {
    @After fun reset() {
        romGameCode = ""
        romLanguage = 'E'
    }

    private fun select() {
        activeGame = GameKind.UNBOUND
        romGameCode = NATIVE_UNBOUND_ZA.gameCode
        romLanguage = NATIVE_UNBOUND_ZA.language
    }

    @Test
    fun `party, bag and location decode, in English, with its added forms and Mega Stones`() {
        select()
        assertTrue(unboundEnZa)
        assertTrue(unboundZa)
        assertFalse(unboundEsZa)
        assertNull(localText)   // English: the bundled names, with the patch's additions over them
        val t = decodeNative("unbound_za", NATIVE_UNBOUND_ZA)
        assertEquals(listOf("Gible" to 11), t.party.map { speciesName(it.species) to it.level })
        assertEquals(listOf(496), t.party.map { it.species })
        assertEquals(listOf("Tackle", "Sand Attack", "Metal Claw"), t.party[0].moves.filter { it != 0 }.map { lookupMove(it).name })
        assertEquals(
            listOf("Potion" to 2, "Repel" to 2, "Berry Juice" to 1, "Costume Box" to 1, "Poké Ball" to 5),
            t.items.map { itemName(it.itemId) to it.quantity },
        )
        assertEquals(3 to 66, t.mapGroup to t.mapNum)
        assertEquals(3848L, t.money)
        assertPocketsInRange(t)
        // The added forms (254, an empty slot in English, and 1313) with their types, Fairy / Flying in Unbound's ids; an
        // old species keeps English's; the Mega Stones, in an old empty slot (54) and past English's last (729, 766).
        assertEquals("Clefable", speciesName(254))
        assertEquals("Magearna", speciesName(1313))
        assertEquals(SpeciesTypes(23, 2), activeSpeciesTypeData[254])
        assertEquals(speciesTypeDataUnbound[443], activeSpeciesTypeData[443])
        assertEquals(listOf("Clefablite", "Dragoninite", "Magearnite"), listOf(54, 729, 766).map { itemName(it) })
    }

    /** Its icons, read from its ROM at the ZA builds' places: an old species from its record, an added form (MEGA CLEFABLE)
     * coloured by the game's palette index, mostly pink; and a Mega Stone's bag icon. */
    @Test
    fun `its icons - the ZA builds' tables`() {
        val rom = RomFileReader.load("$RETAIL_ROM_DIR/Pokemon Unbound (v2.1.1.1) (ZA Megas v1.2).gba")
        assumeTrue("no Unbound ZA Megas ROM", rom != null)
        val before = UnboundIconSource.reader
        try {
            UnboundIconSource.reader = rom!!
            romGameCode = NATIVE_UNBOUND_ZA.gameCode
            for (species in listOf(496, 254, 1313)) assertTrue("icon $species", UnboundIconSource.get(species) != null)
            val clefable = UnboundIconSource.get(254)!!.argb.filter { it ushr 24 != 0 }
            val pinkish = clefable.count { ((it shr 16) and 0xFF) > (it and 0xFF) + 30 }
            assertTrue("$pinkish of ${clefable.size} pinkish", pinkish * 3 > clefable.size)
            assertTrue(UnboundIconSource.getItem(729) != null)
        } finally {
            UnboundIconSource.reader = before
            romGameCode = ""
            UnboundIconSource.get(1)   // drops the ZA build's cache
        }
    }
}
