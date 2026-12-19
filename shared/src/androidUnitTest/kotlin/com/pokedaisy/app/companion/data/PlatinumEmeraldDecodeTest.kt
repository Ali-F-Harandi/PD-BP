package com.pokedaisy.app.companion.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pokémon Platinum Emerald v0.52.1: pokeemerald-expansion 1.17.1, its own addresses and names (gen_expansion_tables.py
 * platinum_emerald). A new game played headless (the fixtures' READMEs say how). */
class PlatinumEmeraldDecodeTest {
    @Test
    fun `the save - party, bag, money, place`() {
        activeGame = GameKind.PLATINUM_EMERALD
        val t = decodeNative("platinum_emerald", NATIVE_PLATINUM_EMERALD)
        // Given by expansion's ScrCmd_createmon: PIKACHU Lv10, CLEFAIRY Lv12, TURTWIG Lv8.
        assertEquals(listOf("PIKACHU" to 10, "CLEFAIRY" to 12, "TURTWIG" to 8), t.party.map { speciesName(it.species) to it.level })
        t.party.forEach { assertEquals(it.maxHp, it.hp) }
        // Its new game hands out the TOWN MAP (713, a key item) too.
        assertEquals(setOf(28 to 5, 4 to 10, 713 to 1), t.items.map { it.itemId to it.quantity }.toSet())
        assertEquals("POTION", itemName(28))
        assertEquals(3000L, t.money)
        assertEquals("Pallet Town", activeMapSecData[t.regionMapSectionId]?.name)
        assertFalse(t.inBattle)
        assertPocketsInRange(t)
    }

    @Test
    fun `a wild battle`() {
        activeGame = GameKind.PLATINUM_EMERALD
        val ram = FixtureMemoryReader.load("platinum_emerald_battle")
        val t = decodeNative("platinum_emerald_battle", NATIVE_PLATINUM_EMERALD)
        assertTrue(t.inBattle)
        val me = t.battleMons[BATTLE_POS_PLAYER_LEFT]
        val foe = t.battleMons[BATTLE_POS_OPPONENT_LEFT]
        assertEquals("PIKACHU" to 10, speciesName(me.species) to me.level)
        assertEquals(listOf(84, 45, 39, 86), me.moves.toList()) // Thunder Shock, Growl, Tail Whip, Thunder Wave
        assertEquals("PIDGEY" to 5, speciesName(foe.species) to foe.level)
        assertEquals(0 to BATTLE_INPUT_ACTION_SELECT, readNativeBattleInputFast(ram, NATIVE_PLATINUM_EMERALD))
    }
}
