package com.pokedaisy.app.companion.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.pow

/**
 * The DS games' CATCH line ([Gen4CatchRules]): each ball's rule against numbers worked out by hand from pokeplatinum's
 * BattleScript_CalcCatchShakes and pokeheartgold's BattleSystem_CalculateBallShakes, including the places Gen 4 parts
 * from Gen 3 (the Timer Ball doesn't wrap, the Dive Ball goes by the battle's terrain, HeartGold clamps the Apricorn
 * balls' rates).
 */
class Gen4CatchChanceTest {
    private fun foe(
        family: CatchFamily = CatchFamily.HEARTGOLD, rate: Int = 45, hp: Int = 100, maxHp: Int = 100, status1: Int = 0,
        level: Int = 20, species: Int = 1, type1: Int = 0, type2: Int = 0, turn: Int = 0, terrain: Int = 0,
        time: Int = 1, safariStage: Int = 6, fishing: Boolean? = false, gender: Int = 0, playerSpecies: Int = 25,
        playerLevel: Int = 20, playerGender: Int = 0, baseSpeed: Int = 50, weightHg: Int = 100,
    ) = CatchRead(
        0, Gen4CatchRules.REFUSED, species, level, hp, maxHp, status1, type1, type2, rate, turn,
        family = family, terrain = terrain, timeOfDay = time, safariStage = safariStage, safariBalls = 30,
        fishing = fishing, gender = gender, playerSpecies = playerSpecies, playerLevel = playerLevel,
        playerGender = playerGender, baseSpeed = baseSpeed, weightHg = weightHg,
    )

    private fun shakes(b: Int) = (b / 65536.0).pow(4)

    private fun rm(ball: Int, read: CatchRead, caught: Boolean? = false) = Gen4CatchRules.rateAndMultiplier(ball, read, caught)

    @Test
    fun duskBallAtNightOrInACave() {
        // 45 * 35 / 10 = 157; 157 * 100 / 300 = 52. 16711680 / 52 = 321378, Sqrt 566, Sqrt 23; 1048560 / 23 = 45589.
        assertEquals(52L, CatchChance.odds(45, 35, 100, 100, 0))
        assertEquals(45589L, CatchChance.shakeOdds(52))
        assertEquals(shakes(45589), CatchChance.chance(Gen4CatchRules.DUSK_BALL, foe(time = Gen4CatchRules.TIME_NIGHT), null, -1)!!, 1e-12)
        assertEquals(45 to 35, rm(Gen4CatchRules.DUSK_BALL, foe(time = Gen4CatchRules.TIME_LATE_NIGHT)))
        assertEquals(45 to 35, rm(Gen4CatchRules.DUSK_BALL, foe(terrain = Gen4CatchRules.TERRAIN_CAVE)))
        assertEquals(45 to 10, rm(Gen4CatchRules.DUSK_BALL, foe()))
        assertNull(rm(Gen4CatchRules.DUSK_BALL, foe(time = -1)))
    }

    @Test
    fun quickBallOnTheFirstTurnOnly() {
        // 45 * 40 / 10 = 180; 180 / 3 = 60. 16711680 / 60 = 278528, Sqrt 527, Sqrt 22; 1048560 / 22 = 47661.
        assertEquals(47661L, CatchChance.shakeOdds(CatchChance.odds(45, 40, 100, 100, 0)))
        assertEquals(45 to 40, rm(Gen4CatchRules.QUICK_BALL, foe(turn = 0)))
        assertEquals(45 to 10, rm(Gen4CatchRules.QUICK_BALL, foe(turn = 1)))
    }

    @Test
    fun timerBallStopsAtFortyAndNeverWraps() {
        assertEquals(45 to 15, rm(CatchRules.TIMER_BALL, foe(turn = 5)))
        assertEquals(45 to 40, rm(CatchRules.TIMER_BALL, foe(turn = 30)))
        // Gen 3's u8 sum would wrap 250 + 10 to 4; Gen 4's int doesn't.
        assertEquals(45 to 40, rm(CatchRules.TIMER_BALL, foe(turn = 250)))
    }

    @Test
    fun netNestRepeatAndDiveBalls() {
        assertEquals(45 to 30, rm(CatchRules.NET_BALL, foe(type2 = CatchRules.NET_TYPE_B)))
        assertEquals(45 to 10, rm(CatchRules.NET_BALL, foe()))
        assertEquals(45 to 35, rm(CatchRules.NEST_BALL, foe(level = 5)))
        assertEquals(45 to 10, rm(CatchRules.NEST_BALL, foe(level = 35)))
        assertEquals(45 to 30, rm(CatchRules.REPEAT_BALL, foe(), caught = true))
        assertNull(rm(CatchRules.REPEAT_BALL, foe(), caught = null))
        assertEquals(45 to 35, rm(CatchRules.DIVE_BALL, foe(terrain = Gen4CatchRules.TERRAIN_WATER)))
        assertEquals(45 to 10, rm(CatchRules.DIVE_BALL, foe()))
        assertNull(rm(CatchRules.DIVE_BALL, foe(terrain = -1)))
    }

    @Test
    fun safariBallRateFollowsTheStage() {
        assertEquals(45 to 15, rm(CatchRules.SAFARI_BALL, foe()))
        // Stage 0 (bait): 10 * 45 / 40 = 11; stage 12 (mud / rocks): 40 * 45 / 10 = 180.
        assertEquals(11 to 15, rm(CatchRules.SAFARI_BALL, foe(safariStage = 0)))
        assertEquals(180 to 15, rm(CatchRules.SAFARI_BALL, foe(safariStage = 12)))
        assertNull(rm(CatchRules.SAFARI_BALL, foe(safariStage = -1)))
    }

    @Test
    fun apricornBallsMoveTheRateAndClamp() {
        assertEquals(180 to 10, rm(Gen4CatchRules.FAST_BALL, foe(baseSpeed = 100)))
        assertEquals(45 to 10, rm(Gen4CatchRules.FAST_BALL, foe(baseSpeed = 99)))
        // 40 against 9: 40 / 4 = 10 > 9, so x8 = 360, clamped to 255; 40 against 15: x4.
        assertEquals(255 to 10, rm(Gen4CatchRules.LEVEL_BALL, foe(level = 9, playerLevel = 40)))
        assertEquals(180 to 10, rm(Gen4CatchRules.LEVEL_BALL, foe(level = 15, playerLevel = 40)))
        assertEquals(45 to 10, rm(Gen4CatchRules.LEVEL_BALL, foe(level = 40, playerLevel = 40)))
        assertEquals(135 to 10, rm(Gen4CatchRules.LURE_BALL, foe(fishing = true)))
        assertNull(rm(Gen4CatchRules.LURE_BALL, foe(fishing = null)))
        // The game's light-Pokemon branch always takes 20; a rate under 1 comes back as 1.
        assertEquals(25 to 10, rm(Gen4CatchRules.HEAVY_BALL, foe(weightHg = 100)))
        assertEquals(1 to 10, rm(Gen4CatchRules.HEAVY_BALL, foe(rate = 3, weightHg = 100)))
        assertEquals(85 to 10, rm(Gen4CatchRules.HEAVY_BALL, foe(weightHg = 4096)))
        assertEquals(255 to 10, rm(Gen4CatchRules.LOVE_BALL, foe(species = 25, gender = 1, playerGender = 0)))
        assertEquals(45 to 10, rm(Gen4CatchRules.LOVE_BALL, foe(species = 25, gender = 0, playerGender = 0)))
        assertEquals(180 to 10, rm(Gen4CatchRules.MOON_BALL, foe(species = 35)))
        assertEquals(45 to 15, rm(Gen4CatchRules.SPORT_BALL, foe()))
    }

    @Test
    fun platinumKnowsNoApricornBalls() {
        val pt = foe(family = CatchFamily.PLATINUM, baseSpeed = 120)
        assertNull(rm(Gen4CatchRules.FAST_BALL, pt))
        assertEquals(45 to 40, rm(Gen4CatchRules.QUICK_BALL, pt))
        assertEquals(1.0, CatchChance.chance(CatchRules.MASTER_BALL, pt, null, -1)!!, 0.0)
    }

    @Test
    fun theLineStaysOutOfTrainerAndScriptedBattles() {
        for (t in intArrayOf(0x1, 0x4, 0x80, 0x200, 0x400, 0x1000)) assertTrue(Gen4CatchRules.REFUSED and t != 0)
        assertEquals(0, Gen4CatchRules.REFUSED and Gen4CatchRules.BATTLE_TYPE_SAFARI)
    }
}
