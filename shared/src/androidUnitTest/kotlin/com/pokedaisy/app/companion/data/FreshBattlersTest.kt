package com.pokedaisy.app.companion.data

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** [freshBattlers]: the first frames of a battle still hold the last battle's battlers in gBattleMons. */
class FreshBattlersTest {
    private fun mon(species: Int, level: Int) = Mon(species, level, 10, 10, 0L, IntArray(4), IntArray(4))
    private fun battler(species: Int, level: Int) = BattleMon(species, level, 0, 0, 10, 10, 0L, IntArray(4), IntArray(4))
    private val none = battler(0, 0)

    @Test fun theNewFoeIsFresh() {
        val mons = listOf(battler(25, 12), battler(16, 5), none, none)
        assertTrue(freshBattlers(mons, listOf(mon(25, 12)), listOf(mon(16, 5))))
    }

    @Test fun theLastBattlesFoeIsNot() {
        val mons = listOf(battler(25, 12), battler(19, 3), none, none)
        assertFalse(freshBattlers(mons, listOf(mon(25, 12)), listOf(mon(16, 5))))
    }

    @Test fun sameSpeciesAtAnotherLevelIsNot() {
        val mons = listOf(battler(25, 12), battler(16, 3), none, none)
        assertFalse(freshBattlers(mons, listOf(mon(25, 12)), listOf(mon(16, 5))))
    }

    @Test fun aPlayerBattlerNotInThePartyIsNot() {
        val mons = listOf(battler(4, 10), battler(16, 5), none, none)
        assertFalse(freshBattlers(mons, listOf(mon(25, 12)), listOf(mon(16, 5))))
    }

    @Test fun aMultiBattlesPartnerNeedNotBeInTheParty() {
        // Steven / the Frontier's partners: their Pokémon sit in party slots 3-5, past the count the party read takes.
        val mons = listOf(battler(25, 12), battler(16, 5), battler(376, 42), battler(19, 4))
        assertTrue(freshBattlers(mons, listOf(mon(25, 12)), listOf(mon(16, 5), mon(19, 4))))
    }

    @Test fun noBattlersYetIsNot() {
        assertFalse(freshBattlers(listOf(none, none, none, none), listOf(mon(25, 12)), listOf(mon(16, 5))))
    }
}
