package com.pokedaisy.app.companion.data

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import java.io.File

/** Pokémon Journey v1.0.3: pokeemerald-expansion 1.17.2's FireRed build, its own RAM (NATIVE_JOURNEY) and its names read
 * from the player's ROM (JOURNEY_ROM_TEXT). A new game played headless (the fixtures' READMEs say what the game's own
 * screens show). */
class JourneyDecodeTest {
    private val previousGame = activeGame
    private val previousText = emeraldHack

    @Before fun names() {
        val f = File(RETAIL_ROM_DIR + "Pokemon Journey (v1.0.3).gba")
        assumeTrue("Pokemon Journey (v1.0.3).gba not here", f.isFile)
        val bytes = f.readBytes()
        activeGame = GameKind.JOURNEY
        emeraldHack = JOURNEY_ROM_TEXT.read(RomFileReader(bytes), bytes.size.toLong())
    }

    @After fun restore() {
        activeGame = previousGame
        emeraldHack = previousText
    }

    @Test fun `the save - party, bag, money, place`() {
        val t = decodeNative("journey", NATIVE_JOURNEY)
        assertEquals(listOf(Triple("Bulbasaur", 5, 19), Triple("Hoppip", 3, 15)),
            t.party.map { Triple(speciesName(it.species), it.level, it.maxHp) })
        t.party.forEach { assertEquals(it.maxHp, it.hp) }
        assertEquals(listOf("Tackle", "Growl"), t.party[0].moves.filter { it != 0 }.map { lookupMove(it).name })
        assertEquals(listOf("Absorb", "Splash"), t.party[1].moves.filter { it != 0 }.map { lookupMove(it).name })
        // The starter's 12-letter nickname, typed with A's in the intro.
        assertEquals("Aaaaaaaaaaaa", t.party[0].nickname)
        assertEquals(setOf("Sweet Curry" to 1, "Herb Curry" to 1, "Curry" to 1, "Golden Curry" to 1, "Spicy Curry" to 1,
            "Exp. Share" to 1, "Poké Ball" to 9), t.items.map { itemName(it.itemId) to it.quantity }.toSet())
        assertEquals(5000L, t.money)
        // The place, as the Poller names it: gRegionMapEntries' name for the map's section.
        assertEquals("Route 1", emeraldHack?.mapSecs?.get(t.regionMapSectionId))
        assertFalse(t.inBattle)
        assertPocketsInRange(t)
    }

    @Test fun `a wild battle`() {
        val ram = FixtureMemoryReader.load("journey_battle")
        val t = decodeNative("journey_battle", NATIVE_JOURNEY)
        assertTrue(t.inBattle)
        val me = t.battleMons[BATTLE_POS_PLAYER_LEFT]
        val foe = t.battleMons[BATTLE_POS_OPPONENT_LEFT]
        assertEquals(Triple("Bulbasaur", 5, 19), Triple(speciesName(me.species), me.level, me.hp))
        assertEquals(listOf("Tackle", "Growl"), me.moves.filter { it != 0 }.map { lookupMove(it).name })
        assertEquals("Hoppip" to 4, speciesName(foe.species) to foe.level)
        assertEquals(listOf("Grass", "Flying"), activeSpeciesTypeData.getValue(foe.species).let { listOf(it.type1, it.type2) }.map { typeName(it) })
        assertEquals(0 to BATTLE_INPUT_ACTION_SELECT, readNativeBattleInputFast(ram, NATIVE_JOURNEY))
    }
}

/** Pokémon Journey v1.0.4: 1.0.3 rebuilt, every address moved (NATIVE_JOURNEY_V1_0_4, JOURNEY_V1_0_4_ROM_TEXT). The fixtures
 * are 1.0.3's save booted in it (their READMEs). */
class JourneyV104DecodeTest {
    private val previousGame = activeGame
    private val previousText = emeraldHack

    @Before fun names() {
        val f = File(RETAIL_ROM_DIR + "Pokemon Journey (v1.0.4).gba")
        assumeTrue("Pokemon Journey (v1.0.4).gba not here", f.isFile)
        val bytes = f.readBytes()
        activeGame = GameKind.JOURNEY
        emeraldHack = JOURNEY_V1_0_4_ROM_TEXT.read(RomFileReader(bytes), bytes.size.toLong())
    }

    @After fun restore() {
        activeGame = previousGame
        emeraldHack = previousText
    }

    @Test fun `1_0_3's save - party, bag, money, place`() {
        val t = decodeNative("journey_v1_0_4", NATIVE_JOURNEY_V1_0_4)
        assertEquals(listOf(Triple("Bulbasaur", 5, 19), Triple("Hoppip", 3, 15)),
            t.party.map { Triple(speciesName(it.species), it.level, it.maxHp) })
        assertEquals(listOf("Tackle", "Growl"), t.party[0].moves.filter { it != 0 }.map { lookupMove(it).name })
        assertEquals("Aaaaaaaaaaaa", t.party[0].nickname)
        assertEquals(setOf("Sweet Curry" to 1, "Herb Curry" to 1, "Curry" to 1, "Golden Curry" to 1, "Spicy Curry" to 1,
            "Exp. Share" to 1, "Poké Ball" to 9), t.items.map { itemName(it.itemId) to it.quantity }.toSet())
        assertEquals(5000L, t.money)
        assertEquals("Route 1", emeraldHack?.mapSecs?.get(t.regionMapSectionId))
        assertFalse(t.inBattle)
        assertPocketsInRange(t)
    }

    @Test fun `a wild battle`() {
        val ram = FixtureMemoryReader.load("journey_v1_0_4_battle")
        val t = decodeNative("journey_v1_0_4_battle", NATIVE_JOURNEY_V1_0_4)
        assertTrue(t.inBattle)
        val me = t.battleMons[BATTLE_POS_PLAYER_LEFT]
        val foe = t.battleMons[BATTLE_POS_OPPONENT_LEFT]
        assertEquals(Triple("Bulbasaur", 5, 19), Triple(speciesName(me.species), me.level, me.hp))
        assertEquals("Togepi" to 3, speciesName(foe.species) to foe.level)
        assertEquals(listOf("Fairy"), activeSpeciesTypeData.getValue(foe.species).let { listOf(it.type1, it.type2) }.map { typeName(it) }.distinct())
        assertEquals(0 to BATTLE_INPUT_ACTION_SELECT, readNativeBattleInputFast(ram, NATIVE_JOURNEY_V1_0_4))
    }
}
