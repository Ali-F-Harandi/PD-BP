package com.pokedaisy.app.companion.data

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * gEnemyParty (the battle INFO's FOE TEAM, the foes' IVs) in the games on FireRed 1.0's RAM that had no address for it: FireRed
 * rev 1's 0x0202402C, the foe battler's species and level in each battle fixture (a website report: Gaia's trainer battles showed
 * an empty FOE TEAM). And Gaia's own moves, which read "Move#N" in battle past FireRed's 354.
 */
class FireRedEngineFoeTeamTest {
    @Test fun `the foe's party is read where the foe battler came from`() {
        listOf(
            "gaia_battle" to NATIVE_GAIA_V3_2, "odyssey_battle" to NATIVE_ODYSSEY, "oops_all_eevees_battle" to NATIVE_OOPS_ALL_EEVEES,
            "radical_red_battle" to NATIVE_RADICAL_RED_V4_1, "rhythm_battle" to NATIVE_RHYTHM, "rhythm_v1_6_0_battle" to NATIVE_RHYTHM_V1_6_0,
            "rhythm_v1_7_1_battle" to NATIVE_RHYTHM_V1_7_1,
            "firered_randomized_rev0_battle" to NATIVE_FIRERED_REV0_RETAIL,
        ).forEach { (fixture, cfg) ->
            val t = readNativeTelemetry(FixtureMemoryReader.load(fixture), cfg)
            val foe = t.battleMons[1]
            assertEquals(fixture, listOf(foe.species to foe.level), t.battleFoes.map { it.species to it.level })
        }
    }

    @Test fun `Gaia names its moves past FireRed's`() {
        activeGame = GameKind.GAIA
        assertEquals("Roost", lookupMove(355).name)
        assertEquals("Icicle Crash", lookupMove(510).name)
        assertEquals("Pound", lookupMove(1).name)
    }
}
