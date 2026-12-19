package com.pokedaisy.app.companion.data

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Unbound v2.1.1.1 ES (the Spanish translation v1.25, its "No ZA" build): English Unbound's RAM, its names in Spanish. The fixture
 * is the user's English save booted in it (see its README). */
class UnboundEsDecodeTest {
    @After fun reset() {
        romGameCode = ""
        romLanguage = 'E'
    }

    private fun select() {
        activeGame = GameKind.UNBOUND
        romGameCode = NATIVE_UNBOUND_ES.gameCode
        romLanguage = NATIVE_UNBOUND_ES.language
    }

    @Test
    fun `party, bag and location decode, in Spanish`() {
        select()
        val t = decodeNative("unbound_es", NATIVE_UNBOUND_ES)
        assertEquals(listOf("Gible" to 11), t.party.map { speciesName(it.species) to it.level })
        assertEquals(listOf(496), t.party.map { it.species }) // Unbound's own ids, as in English
        assertEquals(listOf("Placaje", "Ataque Arena", "Garra Metal"), t.party[0].moves.filter { it != 0 }.map { lookupMove(it).name })
        // A move keeps Unbound's type / power under its Italian name.
        assertEquals(moveDataUnbound.getValue(t.party[0].moves[0]).copy(name = "Placaje"), activeMoveData.getValue(t.party[0].moves[0]))
        assertEquals(
            listOf("Poción" to 2, "Repelente" to 2, "Zumo de Baya" to 1, "Caja Trajes" to 1, "Poké Ball" to 5),
            t.items.map { itemName(it.itemId) to it.quantity },
        )
        assertEquals(3 to 66, t.mapGroup to t.mapNum)
        assertEquals("Cumbres Heladas", activeMapSecData[t.regionMapSectionId]!!.name)
        assertEquals(3848L, t.money)
        assertFalse(t.inBattle)
        assertPocketsInRange(t)
        // Its natures are Spanish too (the summary's STATS).
        assertEquals("Fuerte", localText!!.natures[0])
        assertEquals("Pueblo Bellin", activeMapSecData[89]!!.name)
    }

    /** The other v1.25 build, with Legends Z-A's Mega Evolutions: the same RAM (the same save, the same reads), its names
     * from its own moved tables, the added forms and Mega Stones among them. */
    @Test
    fun `the ZA build - the same reads, its added forms and Mega Stones`() {
        activeGame = GameKind.UNBOUND
        romGameCode = NATIVE_UNBOUND_ES_ZA.gameCode
        romLanguage = NATIVE_UNBOUND_ES_ZA.language
        assertTrue(unboundEsZa)
        val t = decodeNative("unbound_es_za", NATIVE_UNBOUND_ES_ZA)
        assertEquals(listOf("Gible" to 11), t.party.map { speciesName(it.species) to it.level })
        assertEquals(listOf("Placaje", "Ataque Arena", "Garra Metal"), t.party[0].moves.filter { it != 0 }.map { lookupMove(it).name })
        assertEquals(
            listOf("Poción" to 2, "Repelente" to 2, "Zumo de Baya" to 1, "Caja Trajes" to 1, "Poké Ball" to 5),
            t.items.map { itemName(it.itemId) to it.quantity },
        )
        assertEquals("Cumbres Heladas", activeMapSecData[t.regionMapSectionId]!!.name)
        assertEquals(3848L, t.money)
        assertPocketsInRange(t)
        // Its added forms: species 254 (an empty slot elsewhere) and 1313, Fairy / Flying in Unbound's ids (23, 2); a Mega Stone.
        assertEquals("Clefable", speciesName(254))
        assertEquals("Magearna", speciesName(1313))
        assertEquals(SpeciesTypes(23, 2), activeSpeciesTypeData[254])
        assertEquals(speciesTypeDataUnbound[443], activeSpeciesTypeData[443])
        assertEquals("Dragonitita", itemName(729))
    }

    /** The ZA build's icons, read from its ROM: an old species from its record as before, an added form (MEGA CLEFABLE, 254)
     * coloured by its palette index (its record has no palette): mostly pink, as the game draws it. */
    @Test
    fun `the ZA build's icons - its added forms by the game's palette index`() {
        val rom = RomFileReader.load("$RETAIL_ROM_DIR/Pokemon Unbound (v2.1.1.1) (Spanish v1.25).gba")
        org.junit.Assume.assumeTrue("no Unbound ES (ZA) ROM", rom != null)
        val before = UnboundIconSource.reader
        try {
            UnboundIconSource.reader = rom!!
            romGameCode = NATIVE_UNBOUND_ES_ZA.gameCode
            for (species in listOf(496, 254, 1313)) assertTrue("icon $species", UnboundIconSource.get(species) != null)
            val clefable = UnboundIconSource.get(254)!!.argb.filter { it ushr 24 != 0 }
            val pinkish = clefable.count { ((it shr 16) and 0xFF) > (it and 0xFF) + 30 }
            assertTrue("$pinkish of ${clefable.size} pinkish", pinkish * 3 > clefable.size)
        } finally {
            UnboundIconSource.reader = before
            romGameCode = ""
            UnboundIconSource.get(1)   // drops the ZA build's cache
        }
    }

    @Test
    fun `its POKéDEX page is metric with a decimal comma`() {
        assertEquals("0,7 m", formatDexHeight(POKEDEX_UNBOUND_ES, 7))
        assertEquals("69,0 kg", formatDexWeight(POKEDEX_UNBOUND_ES, 690))
    }
}
