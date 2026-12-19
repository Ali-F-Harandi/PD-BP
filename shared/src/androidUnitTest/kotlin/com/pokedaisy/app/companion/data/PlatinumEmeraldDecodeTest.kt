package com.pokedaisy.app.companion.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pokémon Platinum Emerald v0.52.1 and v0.54.8: pokeemerald-expansion 1.17.1, each build's own addresses, one set of names
 * (gen_expansion_tables.py platinum_emerald, v0.54.8's checked equal). A new game played headless in v0.52.1, its save booted
 * in both (the fixtures' READMEs say how). */
class PlatinumEmeraldDecodeTest {
    private val builds = listOf("platinum_emerald" to NATIVE_PLATINUM_EMERALD, "platinum_emerald_v0_54_8" to NATIVE_PLATINUM_EMERALD_V0_54_8)

    @Test
    fun `the save - party, bag, money, place`() = builds.forEach { (key, cfg) ->
        activeGame = GameKind.PLATINUM_EMERALD
        val t = decodeNative(key, cfg)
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
    fun `a wild battle`() = builds.forEach { (key, cfg) ->
        activeGame = GameKind.PLATINUM_EMERALD
        val ram = FixtureMemoryReader.load(key + "_battle")
        val t = decodeNative(key + "_battle", cfg)
        assertTrue(t.inBattle)
        val me = t.battleMons[BATTLE_POS_PLAYER_LEFT]
        val foe = t.battleMons[BATTLE_POS_OPPONENT_LEFT]
        assertEquals("PIKACHU" to 10, speciesName(me.species) to me.level)
        assertEquals(listOf(84, 45, 39, 86), me.moves.toList()) // Thunder Shock, Growl, Tail Whip, Thunder Wave
        assertEquals("PIDGEY" to 5, speciesName(foe.species) to foe.level)
        assertEquals(listOf("PIDGEY"), t.battleFoes.map { speciesName(it.species) })
        assertEquals(0 to BATTLE_INPUT_ACTION_SELECT, readNativeBattleInputFast(ram, cfg))
    }
}
