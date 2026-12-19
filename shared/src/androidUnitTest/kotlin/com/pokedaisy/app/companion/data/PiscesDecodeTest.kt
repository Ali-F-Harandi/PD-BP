package com.pokedaisy.app.companion.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pokémon Pisces v1.5.4: an older pokeemerald-expansion on agbcc, its own addresses and names (gen_pisces_tables.py).
 * A new game played headless (the fixtures' READMEs say how). */
class PiscesDecodeTest {
    @Test
    fun `the save - party, bag in seven pockets, money, place`() {
        activeGame = GameKind.PISCES
        val t = decodeNative("pisces", NATIVE_PISCES)
        // Given by the game's own givemon: PIKACHU Lv10, CLEFAIRY Lv12 (FAIRY), its own KOMBAKYU (906) Lv8.
        assertEquals(listOf("Pikachu" to 10, "Clefairy" to 12, "Kombakyu" to 8), t.party.map { speciesName(it.species) to it.level })
        t.party.forEach { assertEquals(it.maxHp, it.hp) }
        assertEquals(18 to 18, activeSpeciesTypeData.getValue(35).let { it.type1 to it.type2 })
        assertEquals(setOf(28 to 5, 1 to 10, 520 to 3), t.items.map { it.itemId to it.quantity }.toSet())
        assertEquals("Potion", itemName(28))
        assertEquals(3000L, t.money)
        assertEquals("S.S. Tidal", activeMapSecData[t.regionMapSectionId]?.name)
        assertFalse(t.inBattle)
        assertPocketsInRange(t)
    }

    @Test
    fun `a wild battle`() {
        activeGame = GameKind.PISCES
        val ram = FixtureMemoryReader.load("pisces_battle")
        val t = decodeNative("pisces_battle", NATIVE_PISCES)
        assertTrue(t.inBattle)
        val me = t.battleMons[BATTLE_POS_PLAYER_LEFT]
        val foe = t.battleMons[BATTLE_POS_OPPONENT_LEFT]
        assertEquals("Pikachu" to 10, speciesName(me.species) to me.level)
        assertEquals(listOf(84, 45, 589, 98), me.moves.toList()) // Thunder Shock, Growl, Play Nice, Quick Attack
        assertEquals("Pidgey" to 5, speciesName(foe.species) to foe.level)
        assertEquals(0 to BATTLE_INPUT_ACTION_SELECT, readNativeBattleInputFast(ram, NATIVE_PISCES))
    }
}
