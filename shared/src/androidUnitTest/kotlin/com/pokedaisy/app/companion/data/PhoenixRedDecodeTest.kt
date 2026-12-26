package com.pokedaisy.app.companion.data

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pokémon Phoenix Red v2.0: FireRed 1.0 edited in place, run as FIRERED with its own names, types and moves (ActiveTables'
 * fireRedHack, PhoenixRedGen.kt). Its fixtures are retail FireRed's save booted in it (the `phoenix_red` README says what
 * the game's own party screen shows); a scripted wild battle on the same save.
 */
class PhoenixRedDecodeTest {
    @After fun tearDown() {
        fireRedHack = null
    }

    private fun use() {
        activeGame = GameKind.FIRERED
        fireRedHack = fireRedHackFor(NATIVE_PHOENIX_RED)
    }

    @Test
    fun `retail FireRed's save - party, bag, money and map`() {
        use()
        val t = decodeNative("phoenix_red", NATIVE_PHOENIX_RED)
        // The game's party screen: Lv87 257/257, Lv19 46/46, Lv14 38/38, Lv19 56/56, Lv21 73/73, Lv25 82/82.
        assertEquals(
            listOf(
                Triple("CHARIZARD", 87, 257), Triple("MEOWTH", 19, 46), Triple("VOLTORB", 14, 38),
                Triple("PIDGEOTTO", 19, 56), Triple("GYARADOS", 21, 73), Triple("RHYHORN", 25, 82),
            ),
            t.party.map { Triple(speciesName(it.species).uppercase(), it.level, it.maxHp) },
        )
        assertEquals(t.party.map { it.maxHp }, t.party.map { it.hp })
        assertEquals(listOf("FLAMETHROWER", "DRAGON CLAW", "BLAST BURN", "WING ATTACK"), t.party[0].moves.map { lookupMove(it).name.uppercase() })
        // PIDGEOTTO's SCALD: one of the moves Phoenix Red put in FireRed's slots.
        assertEquals(listOf("FLY", "SCALD", "GUST", "QUICK ATTACK"), t.party[3].moves.map { lookupMove(it).name.uppercase() })
        // Its own types: CHARIZARD and GYARADOS are DRAGONs here.
        fun types(i: Int) = activeSpeciesTypeData[t.party[i].species]!!.let { activeTypeNames[it.type1]!!.uppercase() to activeTypeNames[it.type2]!!.uppercase() }
        assertEquals("FIRE" to "DRAGON", types(0))
        assertEquals("WATER" to "DRAGON", types(4))
        // The bag as the game's ITEMS pocket lists it.
        assertEquals(
            listOf("MOON STONE" to 2, "MAX ETHER" to 1, "FRESH WATER" to 1, "MAX REVIVE" to 1, "NUGGET" to 1),
            t.items.take(5).map { itemName(it.itemId).uppercase() to it.quantity },
        )
        assertEquals(334498L, t.money)
        assertEquals("CINNABAR ISLAND", activeMapSecData[t.regionMapSectionId]?.name?.uppercase())
        assertFalse(t.inBattle)
        assertPocketsInRange(t)
        // FAIRY is type 18, MOONBLAST one.
        assertEquals("FAIRY", activeTypeNames[18]?.uppercase())
        assertEquals(18, lookupMove(353).type)
    }

    @Test
    fun `a wild battle`() {
        use()
        val ram = FixtureMemoryReader.load("phoenix_red_battle")
        val t = decodeNative("phoenix_red_battle", NATIVE_PHOENIX_RED)
        assertTrue(t.inBattle)
        val me = t.battleMons[BATTLE_POS_PLAYER_LEFT]
        val foe = t.battleMons[BATTLE_POS_OPPONENT_LEFT]
        assertEquals("CHARIZARD" to 87, speciesName(me.species).uppercase() to me.level)
        assertEquals("PIKACHU" to 5, speciesName(foe.species).uppercase() to foe.level)
        assertEquals(listOf("FLAMETHROWER", "DRAGON CLAW", "BLAST BURN", "WING ATTACK"), me.moves.map { lookupMove(it).name.uppercase() })
        assertEquals(0 to BATTLE_INPUT_ACTION_SELECT, readNativeBattleInputFast(ram, NATIVE_PHOENIX_RED))
    }
}
