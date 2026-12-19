package com.pokedaisy.app.companion.data

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Platinum Redux v4.0 ([RenegadePlatinum]'s REDUX_*): US Platinum rev 0 with its data files rewritten, read on Platinum's
 * reader with Renegade Platinum's way of taking a hack's tables from the cart. Platinum's save loads in it (the
 * platinum_redux fixtures' READMEs).
 */
class PlatinumReduxDecodeTest {
    private fun read(fixture: String): Telemetry {
        activeGame = GameKind.PLATINUM
        renegadePlatinum = true
        romLanguage = 'E'
        romGameCode = ""
        return readGen4Telemetry(FixtureMemoryReader.load(fixture), GEN4_PLATINUM_US)
    }

    @After
    fun reset() {
        renegadePlatinum = false
        RenegadePlatinum.platinumWorld = false
    }

    @Test
    fun `Platinum's save on its field`() {
        val t = read("platinum_redux")
        assertFalse(t.inBattle)
        // Platinum's save (no Pokémon yet) with MISMAGIUS Lv 30 and CLEFAIRY Lv 12 given by the game's own GivePokemon.
        assertEquals(listOf(429 to 30, 35 to 12), t.party.map { it.species to it.level })
        t.party.forEach { assertEquals(it.maxHp, it.hp) }
        assertEquals(92, t.party[0].maxHp)                                             // its own stats (81 in retail)
        assertEquals("Twinleaf Town", t.mapSecName)
        assertEquals(0, t.playerGender)
    }

    @Test
    fun `a wild battle - the battlers' types are its own`() {
        val t = read("platinum_redux_battle")
        assertTrue(t.inBattle)
        val me = t.battleMons[BATTLE_POS_PLAYER_LEFT]
        val foe = t.battleMons[BATTLE_POS_OPPONENT_LEFT]
        assertEquals(429 to 30, me.species to me.level)
        assertEquals(92 to 92, me.hp to me.maxHp)
        assertEquals(7 to 17, me.type1 to me.type2)                                   // MISMAGIUS: Ghost / Dark
        assertEquals(22 to 5, foe.species to foe.level)
        assertEquals(13 to 2, foe.type1 to foe.type2)                                 // FEAROW: Electric / Flying
        assertEquals(listOf(22), t.battleFoes.map { it.species })
        assertEquals(BATTLE_INPUT_ACTION_SELECT, t.battleInputState)
    }

    @Test
    fun `no GUIDE - its wild Pokemon and trainers are its own`() {
        activeGame = GameKind.PLATINUM
        renegadePlatinum = true
        RenegadePlatinum.platinumWorld = false
        assertNull(guideId(GameKind.PLATINUM, null))
    }
}
