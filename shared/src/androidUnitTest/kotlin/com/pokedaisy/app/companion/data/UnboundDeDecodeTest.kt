package com.pokedaisy.app.companion.data

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/** Unbound v2.1.1.1 DE (the German "DE Port", v2.1.3 and v2.0.0): English Unbound's RAM, its names in German. The fixtures
 * are the user's English save booted in each (see their READMEs). */
class UnboundDeDecodeTest {
    @After fun reset() {
        romGameCode = ""
        romLanguage = 'E'
    }

    @Test
    fun `party, bag and location decode, in German, in both builds`() {
        for (fixture in listOf("unbound_de", "unbound_de_v200")) {
            activeGame = GameKind.UNBOUND
            romGameCode = NATIVE_UNBOUND_DE.gameCode
            romLanguage = NATIVE_UNBOUND_DE.language
            val t = decodeNative(fixture, NATIVE_UNBOUND_DE)
            assertEquals(listOf("Kaumalat" to 11), t.party.map { speciesName(it.species) to it.level })
            assertEquals(listOf(496), t.party.map { it.species }) // Unbound's own ids, as in English
            assertEquals(listOf("Tackle", "Sandwirbel", "Metallklaue"), t.party[0].moves.filter { it != 0 }.map { lookupMove(it).name })
            // A move keeps Unbound's type / power under its German name.
            assertEquals(moveDataUnbound.getValue(t.party[0].moves[1]).copy(name = "Sandwirbel"), activeMoveData.getValue(t.party[0].moves[1]))
            assertEquals(
                listOf("Trank" to 2, "Schutz" to 2, "Beerensaft" to 1, "Kostümbox" to 1, "Pokéball" to 5),
                t.items.map { itemName(it.itemId) to it.quantity },
            )
            assertEquals(3 to 66, t.mapGroup to t.mapNum)
            assertEquals("Frosthöhen", activeMapSecData[t.regionMapSectionId]!!.name)
            assertEquals(3848L, t.money)
            assertFalse(t.inBattle)
            assertPocketsInRange(t)
            // Its natures are German too (the summary's STATS).
            assertEquals("Robust", localText!!.natures[0])
            assertEquals("Bellinburg", activeMapSecData[89]!!.name)
        }
    }

    @Test
    fun `its POKéDEX page is metric with a decimal comma`() {
        assertEquals("0,7 m", formatDexHeight(POKEDEX_UNBOUND_DE, 7))
        assertEquals("20,5 kg", formatDexWeight(POKEDEX_UNBOUND_DE, 205))
    }
}
