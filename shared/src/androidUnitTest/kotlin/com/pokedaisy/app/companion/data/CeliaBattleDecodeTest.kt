package com.pokedaisy.app.companion.data

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test

/** NATIVE_CELIA at a wild SEVIPER's action menu (species 25 there; the fixture's README): its struct BattlePokemon is its own ([CELIA_BATTLE_MON]). */
class CeliaBattleDecodeTest {
    private val t = readNativeTelemetry(FixtureMemoryReader.load("celia_battle"), NATIVE_CELIA)
    private val was = activeGame

    @Before fun game() { activeGame = GameKind.CELIA }
    @After fun back() { activeGame = was }

    @Test
    fun bothBattlersDecode() {
        assertTrue(t.inBattle)
        val me = t.battleMons[BATTLE_POS_PLAYER_LEFT]
        assertEquals(t.party[0].species, me.species)
        assertEquals(t.party[0].personality, me.personality)
        assertEquals(listOf(4, 18, 18), listOf(me.level, me.hp, me.maxHp))
        val foe = t.battleMons[BATTLE_POS_OPPONENT_LEFT]
        assertEquals("SEVIPER", speciesNamesCelia[foe.species]?.uppercase())
        assertEquals(listOf(5, 22, 22), listOf(foe.level, foe.hp, foe.maxHp))
        assertEquals(foe.type1, foe.type2)
        assertEquals("POISON", activeTypeNames[foe.type1]?.uppercase())
        // Nothing raised or lowered yet (6): a byte off reads the first as 0.
        for (b in listOf(me, foe)) assertEquals(List(7) { 6 }, b.statStages?.toList())
    }

    @Test
    fun theAbilityIsTheRomsOwn() {
        val rom = RomFileReader.load(RETAIL_ROM_DIR + "Pokemon Celia's Stupid Romhack (v1.1.4).gba")
        assumeTrue(rom != null)
        for (pos in listOf(BATTLE_POS_PLAYER_LEFT, BATTLE_POS_OPPONENT_LEFT)) {
            val b = t.battleMons[pos]
            val species = rom!!.readCoreMemory(POKEDEX_CELIA.speciesInfo + 28L * b.species, 28)
            assertTrue("${b.species}: ${b.ability}", b.ability in listOf(species[0x16], species[0x17]).map { it.toInt() and 0xFF })
        }
    }
}
