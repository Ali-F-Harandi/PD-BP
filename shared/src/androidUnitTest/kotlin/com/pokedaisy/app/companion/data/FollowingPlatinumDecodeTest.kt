package com.pokedaisy.app.companion.data

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Following Platinum v1.1.3, its v1.1.2 Fairy Type build and Following Renegade Platinum (its patch's v1.2.0): US Platinum
 * rev 1 edited in place, its header saying rev 0 (whose addresses are rev 1's). Platinum's save loads in both (the fixtures' READMEs) and the game's own
 * script commands run there as the app's PC call runs them: Platinum's reader
 * on their RAM, Following Renegade and the Fairy Type build with Renegade Platinum's tables ([RenegadePlatinum]).
 */
class FollowingPlatinumDecodeTest {
    private fun read(fixture: String, renegade: Boolean): Telemetry {
        activeGame = GameKind.PLATINUM
        renegadePlatinum = renegade
        romLanguage = 'E'
        romGameCode = ""
        return readGen4Telemetry(FixtureMemoryReader.load(fixture), GEN4_PLATINUM_US)
    }

    @After
    fun reset() {
        renegadePlatinum = false
    }

    private fun check(t: Telemetry) {
        assertFalse(t.inBattle)
        // Platinum's save (no Pokémon yet) with MISMAGIUS Lv 30 and CLEFAIRY Lv 12 given by the game's own GivePokemon.
        assertEquals(listOf(429 to 30, 35 to 12), t.party.map { it.species to it.level })
        t.party.forEach { assertEquals(it.maxHp, it.hp) }
        assertEquals("Twinleaf Town", t.mapSecName)
        assertEquals(0, t.playerGender)
    }

    @Test
    fun `Following Platinum`() = check(read("following_platinum", renegade = false))

    @Test
    fun `Following Renegade Platinum`() = check(read("following_renegade_platinum", renegade = true))

    @Test
    fun `Following Platinum Fairy Type`() = check(read("following_platinum_fairy", renegade = true))

    @Test
    fun `Following Platinum Fairy Type - a wild battle, the foe Fairy from the battle`() {
        val t = read("following_platinum_fairy_battle", renegade = true)
        assertTrue(t.inBattle)
        val me = t.battleMons[BATTLE_POS_PLAYER_LEFT]
        val foe = t.battleMons[BATTLE_POS_OPPONENT_LEFT]
        assertEquals(429 to 30, me.species to me.level)
        assertEquals(81 to 81, me.hp to me.maxHp)
        assertEquals(7 to 7, me.type1 to me.type2)                                    // Ghost, as in retail
        assertEquals(209 to 5, foe.species to foe.level)
        assertEquals(9 to 9, foe.type1 to foe.type2)                                  // SNUBBULL: Fairy here
        assertEquals(listOf(209), t.battleFoes.map { it.species })
        assertEquals(BATTLE_INPUT_ACTION_SELECT, t.battleInputState)
    }
}
