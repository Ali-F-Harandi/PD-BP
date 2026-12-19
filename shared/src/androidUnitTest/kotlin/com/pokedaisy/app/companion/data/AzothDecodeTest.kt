package com.pokedaisy.app.companion.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pokémon Azoth English Beta 33: Johto and Kanto on CFRU, FireRed rev 0's RAM, its own names
 * (gen_cfru_tables.py azoth). A new game played headless (the fixtures' READMEs say how). */
class AzothDecodeTest {
    @Test
    fun `the save - party, bag, money, place`() {
        activeGame = GameKind.AZOTH
        val t = decodeNative("azoth", NATIVE_AZOTH)
        // Given by the game's own givemon: PIKACHU Lv10, CLEFAIRY Lv12 (FAIRY here: CFRU's 23), TURTWIG Lv8 (past FireRed's 386).
        assertEquals(listOf("Pikachu" to 10, "Clefairy" to 12, "Turtwig" to 8), t.party.map { speciesName(it.species) to it.level })
        t.party.forEach { assertEquals(it.maxHp, it.hp) }
        assertEquals(23 to 23, activeSpeciesTypeData.getValue(35).let { it.type1 to it.type2 })
        // Five POTIONs given by additem, a sixth from the story.
        assertEquals(setOf("Potion" to 6, "Poké Ball" to 10), t.items.map { itemName(it.itemId) to it.quantity }.toSet())
        assertEquals(3000L, t.money)
        assertEquals("New Bark Town", activeMapSecData[t.regionMapSectionId]?.name)
        assertFalse(t.inBattle)
        assertPocketsInRange(t)
    }

    @Test
    fun `a wild battle`() {
        activeGame = GameKind.AZOTH
        val ram = FixtureMemoryReader.load("azoth_battle")
        val t = decodeNative("azoth_battle", NATIVE_AZOTH)
        assertTrue(t.inBattle)
        val me = t.battleMons[BATTLE_POS_PLAYER_LEFT]
        val foe = t.battleMons[BATTLE_POS_OPPONENT_LEFT]
        assertEquals("Pikachu" to 10, speciesName(me.species) to me.level)
        assertEquals(listOf(98, 86, 104, 24), me.moves.toList()) // Quick Attack, Thunder Wave, Double Team, Double Kick
        assertEquals("Bulbasaur" to 5, speciesName(foe.species) to foe.level)
        assertEquals(0 to BATTLE_INPUT_ACTION_SELECT, readNativeBattleInputFast(ram, NATIVE_AZOTH))
    }
}
