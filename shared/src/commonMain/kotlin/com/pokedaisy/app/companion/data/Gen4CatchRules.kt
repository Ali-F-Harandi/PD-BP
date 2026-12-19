package com.pokedaisy.app.companion.data

/** Whose ball throw a [CatchRead] follows. */
enum class CatchFamily {
    /** Gen 3's Cmd_handleballthrow ([CatchRules]). */
    GEN3,
    /** pokeplatinum's BattleScript_CalcCatchShakes. */
    PLATINUM,
    /** pokeheartgold's BattleSystem_CalculateBallShakes: Platinum's balls, the Apricorn balls on top. */
    HEARTGOLD,
    /** Origin HeartGold's own throw, in 4.12 fixed point ([OriginCatchRules]). */
    ORIGIN,
}

/**
 * The Gen 4 ball throw (pokeplatinum's battle_script.c BattleScript_CalcCatchShakes, pokeheartgold's battle_command.c
 * BattleSystem_CalculateBallShakes): Gen 3's sums and shake check ([CatchChance.odds], [CatchChance.probability]) over
 * a multiplier and catch rate of its own. Its item ids, types and status bits are Gen 3's.
 */
internal object Gen4CatchRules {
    const val DUSK_BALL = 13
    const val HEAL_BALL = 14
    const val QUICK_BALL = 15
    const val CHERISH_BALL = 16
    const val FAST_BALL = 492
    const val LEVEL_BALL = 493
    const val LURE_BALL = 494
    const val HEAVY_BALL = 495
    const val LOVE_BALL = 496
    const val FRIEND_BALL = 497
    const val MOON_BALL = 498
    const val SPORT_BALL = 499
    const val PARK_BALL = 500

    /** BATTLE_TYPE_* (constants/battle.h, the same bits in both games). */
    const val BATTLE_TYPE_TRAINER = 0x1
    const val BATTLE_TYPE_LINK = 0x4
    const val BATTLE_TYPE_SAFARI = 0x20
    const val BATTLE_TYPE_FRONTIER = 0x80
    const val BATTLE_TYPE_PAL_PARK = 0x200
    const val BATTLE_TYPE_TUTORIAL = 0x400
    /** HeartGold's Bug-Catching Contest: its Sport Balls aren't the bag's. */
    const val BATTLE_TYPE_BUG_CONTEST = 0x1000

    /** The battles the CATCH line stays out of: a trainer's, a link or Frontier battle, Pal Park and the catching lesson
     * (both catch whatever is thrown, with balls of their own) and the Bug-Catching Contest. */
    const val REFUSED = BATTLE_TYPE_TRAINER or BATTLE_TYPE_LINK or BATTLE_TYPE_FRONTIER or BATTLE_TYPE_PAL_PARK or
        BATTLE_TYPE_TUTORIAL or BATTLE_TYPE_BUG_CONTEST

    /** enum BattleTerrain / Terrain: the Dive Ball's water, the Dusk Ball's cave. */
    const val TERRAIN_CAVE = 5
    const val TERRAIN_WATER = 7
    /** enum TimeOfDay: the Dusk Ball's two night times. */
    const val TIME_NIGHT = 3
    const val TIME_LATE_NIGHT = 4

    /** sSafariCatchRate / sSafariCatchRateStages: the catch rate times numerator / denominator by the foe's stage. */
    private val SAFARI_STAGES = arrayOf(
        10 to 40, 10 to 35, 10 to 30, 10 to 25, 10 to 20, 10 to 15, 10 to 10,
        15 to 10, 20 to 10, 25 to 10, 30 to 10, 35 to 10, 40 to 10,
    )

    /** sMoonBallPokemon (species ids). */
    private val MOON_BALL_SPECIES = intArrayOf(29, 30, 31, 32, 33, 34, 173, 35, 36, 174, 39, 40, 300, 301)

    /** The balls each game's switch knows past the Safari Ball; any other id falls to its default (x1). */
    private val PLATINUM_BALLS = setOf(
        CatchRules.NET_BALL, CatchRules.DIVE_BALL, CatchRules.NEST_BALL, CatchRules.REPEAT_BALL, CatchRules.TIMER_BALL,
        CatchRules.LUXURY_BALL, CatchRules.PREMIER_BALL, DUSK_BALL, HEAL_BALL, QUICK_BALL, CHERISH_BALL,
    )
    private val HEARTGOLD_BALLS = PLATINUM_BALLS + setOf(
        FAST_BALL, LEVEL_BALL, LURE_BALL, HEAVY_BALL, LOVE_BALL, FRIEND_BALL, MOON_BALL, SPORT_BALL, PARK_BALL,
    )

    fun knows(family: CatchFamily, ball: Int): Boolean = ball in CatchRules.MASTER_BALL..CatchRules.SAFARI_BALL ||
        ball in (if (family == CatchFamily.HEARTGOLD) HEARTGOLD_BALLS else PLATINUM_BALLS)

    /**
     * [ball]'s (catch rate, multiplier in tenths) against [read]'s foe, or null where it needs what wasn't read: the Repeat
     * Ball without the Pokédex ([caught] null), the Dive / Dusk Balls without the terrain or time, the Safari Ball without
     * its stage, the Lure Ball without the fishing bit, an Apricorn ball without the foe's base Speed / weight or the
     * player's battler.
     */
    fun rateAndMultiplier(ball: Int, read: CatchRead, caught: Boolean?): Pair<Int, Int>? {
        if (!knows(read.family, ball)) return null
        var rate = read.catchRate
        if (ball == CatchRules.SAFARI_BALL) {
            val (num, den) = SAFARI_STAGES.getOrNull(read.safariStage) ?: return null
            rate = num * rate / den
        }
        if (ball <= CatchRules.SAFARI_BALL) return rate to CatchRules.BONUSES[ball - CatchRules.ULTRA_BALL]
        var mult = CatchRules.PLAIN
        when (ball) {
            CatchRules.NET_BALL -> if (read.type1 == CatchRules.NET_TYPE_A || read.type2 == CatchRules.NET_TYPE_A ||
                read.type1 == CatchRules.NET_TYPE_B || read.type2 == CatchRules.NET_TYPE_B) mult = CatchRules.NET
            CatchRules.DIVE_BALL -> {
                if (read.terrain < 0) return null
                if (read.terrain == TERRAIN_WATER) mult = CatchRules.DIVE
            }
            CatchRules.NEST_BALL -> if (read.level < CatchRules.NEST_LEVEL) {
                mult = maxOf(CatchRules.NEST_LEVEL - read.level, CatchRules.NEST_MIN)
            }
            CatchRules.REPEAT_BALL -> if (caught ?: return null) mult = CatchRules.REPEAT
            CatchRules.TIMER_BALL -> mult = minOf(read.turnCounter + CatchRules.TIMER_BASE, CatchRules.TIMER_MAX)
            DUSK_BALL -> {
                if (read.terrain < 0 || read.timeOfDay < 0) return null
                if (read.timeOfDay == TIME_NIGHT || read.timeOfDay == TIME_LATE_NIGHT || read.terrain == TERRAIN_CAVE) mult = 35
            }
            QUICK_BALL -> if (read.turnCounter < 1) mult = 40
            FAST_BALL -> if ((read.baseSpeed.takeIf { it >= 0 } ?: return null) >= 100) rate *= 4
            LEVEL_BALL -> {
                val mine = read.playerLevel.takeIf { it > 0 } ?: return null
                val theirs = read.level
                rate *= when {
                    mine <= theirs -> 1
                    mine / 2 <= theirs -> 2
                    mine / 4 <= theirs -> 4
                    else -> 8
                }
            }
            LURE_BALL -> if (read.fishing ?: return null) rate *= 3
            HEAVY_BALL -> {
                val weight = read.weightHg.takeIf { it >= 0 } ?: return null
                // The game compares the catch rate where the weight belongs, so every light Pokemon loses 20.
                rate += when {
                    weight >= 4096 -> 40
                    weight >= 3072 -> 30
                    weight >= 2048 -> 20
                    rate < 1024 -> -20
                    else -> 0
                }
            }
            LOVE_BALL -> {
                if (read.playerSpecies <= 0 || read.gender < 0 || read.playerGender < 0) return null
                if (read.playerSpecies == read.species && read.playerGender != read.gender) rate *= 8
            }
            MOON_BALL -> if (read.species in MOON_BALL_SPECIES) rate *= 4
            SPORT_BALL -> mult = 15
        }
        // HeartGold clamps every special ball's rate (the Apricorn balls are the ones that move it).
        if (read.family == CatchFamily.HEARTGOLD) rate = when {
            rate > 0xFF -> 0xFF
            rate < 0 -> 1
            else -> rate
        }
        return rate to mult
    }
}
