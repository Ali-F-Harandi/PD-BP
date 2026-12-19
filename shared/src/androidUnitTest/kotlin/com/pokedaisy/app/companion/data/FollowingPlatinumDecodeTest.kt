package com.pokedaisy.app.companion.data

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/**
 * Following Platinum v1.1.3 and Following Renegade Platinum (its patch's v1.2.0): US Platinum rev 1 edited in place, its
 * header saying rev 0 (whose addresses are rev 1's). Platinum's save loads in both (the fixtures' READMEs) and the game's own
 * script commands run there as the app's PC call runs them: Platinum's reader
 * on their RAM, Following Renegade with Renegade Platinum's tables ([RenegadePlatinum]).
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
}
