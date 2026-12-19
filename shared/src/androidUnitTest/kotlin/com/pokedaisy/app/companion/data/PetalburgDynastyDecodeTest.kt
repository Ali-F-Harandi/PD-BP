package com.pokedaisy.app.companion.data

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import java.io.File

/** Pokémon Petalburg Dynasty v1.9.1: 1.11.1's engine built earlier, every address a step from it
 * (NATIVE_PETALBURG_DYNASTY_V1_9_1, PETALBURG_DYNASTY_V1_9_1_ROM_TEXT). A new game played headless: the fixtures' READMEs
 * say what the game's own screens show. */
class PetalburgDynastyV191DecodeTest {
    private val previousGame = activeGame
    private val previousText = emeraldHack

    @Before fun names() {
        val f = File(RETAIL_ROM_DIR + "Pokemon Petalburg Dynasty (v1.9.1).gba")
        assumeTrue("Pokemon Petalburg Dynasty (v1.9.1).gba not here", f.isFile)
        val bytes = f.readBytes()
        activeGame = GameKind.PETALBURG_DYNASTY
        emeraldHack = PETALBURG_DYNASTY_V1_9_1_ROM_TEXT.read(RomFileReader(bytes), bytes.size.toLong())
    }

    @After fun restore() {
        activeGame = previousGame
        emeraldHack = previousText
    }

    @Test fun `the save - party, bag, money, place`() {
        val t = decodeNative("petalburg_dynasty_v1_9_1", NATIVE_PETALBURG_DYNASTY_V1_9_1)
        // Its party screen: the gym's Igglybuff, Lv5 25/25.
        assertEquals(listOf(Triple("Igglybuff", 5, 25)), t.party.map { Triple(speciesName(it.species), it.level, it.maxHp) })
        assertEquals(25, t.party[0].hp)
        assertEquals(listOf("Pound", "Sing", "Copycat", "Defense Curl"), t.party[0].moves.filter { it != 0 }.map { lookupMove(it).name })
        // Its BAG, pocket by pocket, and its LEADER CARD's money.
        assertEquals(setOf("Potion" to 3, "Repel" to 1, "Poké Ball" to 5, "TM01" to 1, "Oran Berry" to 2, "Rule Book" to 1),
            t.items.map { itemName(it.itemId) to it.quantity }.toSet())
        assertEquals(3750L, t.money)
        assertEquals("PETALBURG CITY", emeraldHack?.mapSecs?.get(t.regionMapSectionId))
        assertFalse(t.inBattle)
        assertPocketsInRange(t)
    }

    @Test fun `a wild battle`() {
        val t = decodeNative("petalburg_dynasty_v1_9_1_battle", NATIVE_PETALBURG_DYNASTY_V1_9_1)
        assertTrue(t.inBattle)
        val me = t.battleMons[BATTLE_POS_PLAYER_LEFT]
        val foe = t.battleMons[BATTLE_POS_OPPONENT_LEFT]
        assertEquals(Triple("Igglybuff", 5, 25), Triple(speciesName(me.species), me.level, me.hp))
        assertEquals(25, me.maxHp)
        assertEquals("Pidgey" to 5, speciesName(foe.species) to foe.level)
        assertEquals(20, foe.maxHp)   // gEnemyParty[0] says 20 / 20 too (its IVs rolled in this run)
    }
}
