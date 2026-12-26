package com.pokedaisy.app.companion.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pokémon FireRed & LeafGreen+ v1.5.1: a pokefirered fork rebuilt, rev 0's code at its own addresses, FireRed's names.
 * A new game played headless (the fixtures' READMEs say how). */
class FrlgPlusDecodeTest {
    @Test
    fun `the save - party, bag in seven pockets, money, place`() {
        activeGame = GameKind.FIRERED
        assertNull(fireRedHackFor(NATIVE_FRLG_PLUS))
        val t = decodeNative("frlg_plus", NATIVE_FRLG_PLUS)
        // Given by the game's own givemon on a new game.
        assertEquals(listOf("PIKACHU" to 10, "CHARMANDER" to 12, "SNORLAX" to 8), t.party.map { speciesName(it.species) to it.level })
        t.party.forEach { assertEquals(it.maxHp, it.hp) }
        // One item in each of its seven pockets: ITEMS (Medicine's POTION, Held Items' LEFTOVERS), KEY ITEMS (opened from
        // one-byte indices), POKé BALLS, BERRIES. The TM Case's pocket is empty.
        assertEquals(
            setOf(13 to 5, 365 to 1, 364 to 1, 200 to 1, 4 to 10, 139 to 3),
            t.items.map { it.itemId to it.quantity }.toSet(),
        )
        assertEquals("ORAN BERRY", itemName(139))
        assertEquals(3000L, t.money)
        assertEquals("Pallet Town", activeMapSecData[t.regionMapSectionId]?.name)
        assertFalse(t.inBattle)
        assertPocketsInRange(t)
    }

    /** Its save keeps no copies of the seen flags (retail FireRed's two): asked to agree, they left the DEX empty. */
    @Test
    fun `the DEX - what the player was given is caught`() {
        activeGame = GameKind.FIRERED
        val dex = readPokedexState(FixtureMemoryReader.load("frlg_plus"), NATIVE_FRLG_PLUS, NATIVE_FRLG_PLUS.pokedex!!)!!
        assertEquals(setOf(4, 25, 143), dex.caught)
        assertEquals(setOf(4, 25, 143), dex.seen)
    }

    @Test
    fun `a wild battle`() {
        activeGame = GameKind.FIRERED
        val ram = FixtureMemoryReader.load("frlg_plus_battle")
        val t = decodeNative("frlg_plus_battle", NATIVE_FRLG_PLUS)
        assertTrue(t.inBattle)
        val me = t.battleMons[BATTLE_POS_PLAYER_LEFT]
        val foe = t.battleMons[BATTLE_POS_OPPONENT_LEFT]
        assertEquals("PIKACHU" to 10, speciesName(me.species) to me.level)
        assertEquals(listOf(84, 45, 39, 86), me.moves.toList())
        assertEquals("PIDGEY" to 5, speciesName(foe.species) to foe.level)
        assertEquals(0 to BATTLE_INPUT_ACTION_SELECT, readNativeBattleInputFast(ram, NATIVE_FRLG_PLUS))
    }
}
