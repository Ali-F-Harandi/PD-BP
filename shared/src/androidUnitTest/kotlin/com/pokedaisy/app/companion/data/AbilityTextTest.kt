package com.pokedaisy.app.companion.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/** What an ability does ([PokedexSource.abilityDescription], by id), read from the player's ROMs from each place a game
 * keeps it: the pointers before the names (FireRed), after them (Emerald), the Game Freak header's (Amethyst) and the
 * expansion's gAbilitiesInfo records (Heart and Soul). The games' prose isn't copied here: each ability gets text of its
 * own, and the retail games say the same. Skips a ROM that isn't here. */
class AbilityTextTest {
    /** STENCH, OVERGROW, LEVITATE, AIR LOCK: the same ids in every Gen 3 table. */
    private val ids = listOf(1, 65, 26, 76)

    private fun read(path: String, tables: PokedexTables, game: GameKind): List<String?>? {
        val rom = RomFileReader.load(path) ?: return null
        activeGame = game
        PokedexSource.reader = rom
        val texts = ids.map { PokedexSource.abilityDescription(tables, it) }
        assertTrue(path, texts.all { !it.isNullOrBlank() && Gen3Text.UNKNOWN !in it })
        assertEquals(path, texts.size, texts.toSet().size)
        assertTrue(path, "GRASS" in texts[1]!!.uppercase())
        assertNull(path, PokedexSource.abilityDescription(tables, 0))
        assertNull(path, PokedexSource.abilityDescription(tables, 5000))
        return texts
    }

    @Test
    fun fireRedAndEmerald() {
        val seen = listOfNotNull(
            read(RomFileReader.FIRERED_REV1_PATH, POKEDEX_FIRERED_REV1, GameKind.FIRERED),
            read(RomFileReader.EMERALD_PATH, POKEDEX_EMERALD, GameKind.EMERALD),
        )
        assumeTrue("Retail ROMs not on this machine", seen.isNotEmpty())
        if (seen.size == 2) assertEquals(seen[0], seen[1])
    }

    @Test
    fun gameFreakHeader() {
        val texts = read(RETAIL_ROM_DIR + "Pokemon Amethyst (v1.3.0).gba", POKEDEX_AMETHYST, GameKind.AMETHYST)
        assumeTrue("Amethyst v1.3.0 not on this machine", texts != null)
    }

    @Test
    fun expansionRecords() {
        val texts = read(RETAIL_ROM_DIR + "Pokemon Heart and Soul (v2.0.6).gba", POKEDEX_HEART_AND_SOUL, GameKind.HEART_AND_SOUL)
        assumeTrue("Heart and Soul v2.0.6 not on this machine", texts != null)
    }
}
