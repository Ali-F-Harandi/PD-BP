package com.pokedaisy.app.companion.data

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** [StaleBattlers]: a Game Boy battle's first moments still hold the last battle's Pokémon in wBattleMon / wEnemyMon. */
class StaleBattlersTest {
    private val pika = Mon(25, 12, 30, 30, 0L, IntArray(4), IntArray(4))
    private fun mon(species: Int, level: Int) = Mon(species, level, 30, 30, 0L, IntArray(4), IntArray(4))
    private fun battler(species: Int, level: Int, maxHp: Int = 30) =
        BattleMon(species, level, 0, 0, maxHp, maxHp, 0L, IntArray(4), IntArray(4))
    private val none = battler(0, 0)
    private fun mons(foe: BattleMon, player: BattleMon = battler(25, 12)) = listOf(player, foe, none, none)
    private val geodude = battler(75, 25, 69)
    private val party = listOf(pika)

    /** A wild battle with [geodude] that ends, then the next battle starting at [frames]. */
    private fun afterWildGeodude(): StaleBattlers = StaleBattlers().also {
        assertTrue(it.fresh(true, 1000, mons(geodude), party, null, menuUp = false))
        assertTrue(it.fresh(false, 1500, mons(none), party, null, menuUp = false))
    }

    @Test fun aTrainerBattleHidesTheLastWildFoeUntilItsOwnIsOut() {
        val s = afterWildGeodude()
        val trainer = listOf(mon(35, 20), mon(36, 22))
        // "wants to battle!": the last wild foe still there (the player's side cleared), for as long as the player waits.
        assertFalse(s.fresh(true, 2000, mons(geodude, player = none), party, trainer, menuUp = false))
        assertFalse(s.fresh(true, 9000, mons(geodude, player = none), party, trainer, menuUp = false))
        assertTrue(s.fresh(true, 9100, mons(battler(35, 20), player = none), party, trainer, menuUp = false))
        // Once fresh, the battle stays shown.
        assertTrue(s.fresh(true, 9200, mons(geodude), party, trainer, menuUp = false))
    }

    @Test fun aWildBattleHidesTheLastFoeEvenWithChangedBytes() {
        val s = afterWildGeodude()
        // The same foe at full HP (the struct partly cleared): still the last battle's.
        assertFalse(s.fresh(true, 2000, mons(geodude.copy(hp = 69, status1 = 0)), party, null, menuUp = false))
        assertTrue(s.fresh(true, 2030, mons(battler(16, 5)), party, null, menuUp = false))
    }

    @Test fun theBattleMenuShowsThemAnyway() {
        val s = afterWildGeodude()
        assertFalse(s.fresh(true, 2000, mons(geodude), party, null, menuUp = false))
        // The same wild Pokémon again: shown once the game asks what to do.
        assertTrue(s.fresh(true, 2100, mons(geodude), party, null, menuUp = true))
    }

    @Test fun aPlayerBattlerNotInThePartyWaits() {
        val s = StaleBattlers()
        assertFalse(s.fresh(true, 100, mons(battler(16, 5), player = battler(4, 9)), party, null, menuUp = false))
        assertTrue(s.fresh(true, 130, mons(battler(16, 5)), party, null, menuUp = false))
    }

    @Test fun theSameFoeAtTheSameTimeIsNotStale() {
        val s = StaleBattlers()
        assertTrue(s.fresh(true, 1000, mons(geodude), party, null, menuUp = false))
        s.fresh(false, 1000, mons(none), party, null, menuUp = false)
        assertTrue(s.fresh(true, 1000, mons(geodude), party, null, menuUp = false))
    }

    @Test fun onlyAWaitingMenuCounts() {
        // BUSY is what the readers give through a whole battle, the intro's "wants to battle!" included.
        assertFalse(battleMenuWaits(BATTLE_INPUT_BUSY))
        assertFalse(battleMenuWaits(BATTLE_INPUT_NONE))
        assertFalse(battleMenuWaits(BATTLE_INPUT_PARTY_OPEN))
        assertTrue(battleMenuWaits(BATTLE_INPUT_ACTION_SELECT))
        assertTrue(battleMenuWaits(BATTLE_INPUT_MOVE_SELECT))
    }
}
