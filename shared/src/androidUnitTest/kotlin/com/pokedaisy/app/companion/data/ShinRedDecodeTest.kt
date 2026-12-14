package com.pokedaisy.app.companion.data

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Shin Pokémon Red v1.25.0: Red's RAM ([GEN1_SHIN_RED]) over Red's tables but for its own moves, chart and item names
 * (gen_gen1_tables.py shin_red, [gen1Shin]). A new game played headless, the party copied from the retail Red save - see the
 * shin_red* fixtures' READMEs.
 */
class ShinRedDecodeTest {
    @After
    fun reset() {
        activeGame = GameKind.FIRERED
        gen1Shin = false
    }

    private fun shin() {
        activeGame = GameKind.RED
        gen1Shin = true
    }

    @Test
    fun `party, money, bag and place`() {
        shin()
        val t = readGen1Telemetry(FixtureMemoryReader.load("shin_red"), GEN1_SHIN_RED)
        assertFalse(t.inBattle)
        assertEquals(listOf("PIKACHU", "SANDSLASH", "SNORLAX", "LAPRAS", "PIDGEOT", "RATICATE"), t.party.map { speciesName(it.species) })
        assertTrue(t.party.all { it.level == 100 && it.hp == it.maxHp })
        assertEquals(3000L, t.money)
        assertEquals(listOf(20 to 5, 4 to 10, 0x11 to 2), t.items.map { it.itemId to it.quantity })
        assertEquals("PALLET TOWN", lookupLocation(t.regionMapSectionId).mapSecName)
    }

    @Test
    fun `Shin Blue - Shin Red's save, read as Blue`() {
        shin()
        activeGame = GameKind.BLUE
        val t = readGen1Telemetry(FixtureMemoryReader.load("shin_blue"), GEN1_SHIN_RED)
        assertEquals(6, t.party.size)
        assertEquals(3000L, t.money)
        assertEquals("TYPELESS", typeName(lookupMove(165).type))
    }

    @Test
    fun `a wild battle`() {
        shin()
        val t = readGen1Telemetry(FixtureMemoryReader.load("shin_red_battle"), GEN1_SHIN_RED)
        assertTrue(t.inBattle)
        val me = t.battleMons[BATTLE_POS_PLAYER_LEFT]
        val foe = t.battleMons[BATTLE_POS_OPPONENT_LEFT]
        assertEquals("PIKACHU" to 100, speciesName(me.species) to me.level)
        assertEquals("CHARMANDER" to 12, speciesName(foe.species) to foe.level)
        // Red's battle menu read off its tile map: the action menu waiting, the cursor on FIGHT.
        assertEquals(BATTLE_INPUT_ACTION_SELECT, readGen1BattleInput(FixtureMemoryReader.load("shin_red_battle"), GEN1_SHIN_RED).first)
    }

    @Test
    fun `its own moves, chart and items`() {
        shin()
        assertEquals("TYPELESS", typeName(lookupMove(165).type))     // STRUGGLE
        assertEquals(1, lookupMove(101).power)                         // NIGHT SHADE
        assertEquals(200, singleTypeMultiplierPct(8, 24))              // GHOST into PSYCHIC (Red: 0x)
        assertEquals("SURFBOARD", itemName(7))
        gen1Shin = false
        assertEquals(0, singleTypeMultiplierPct(8, 24))
        assertNull(gen1PictureGaps(GameKind.RED, GEN1_DEX_SHIN_RED, 25))
    }
}
