package com.pokedaisy.app.companion.data

/**
 * Origin HeartGold's ball throw, read off its code (v4.0.3 + English patch rc8, in RAM during a battle): the capture
 * routine at 0x0222B0A4, its modified rate 0x0222B164, ball multipliers 0x0222B3F4, critical capture 0x0222B624, shake bar
 * 0x0222B6C8 and level penalty 0x0222B6EC. Every multiplier is 4.12 fixed point, applied as `(v * m + 0x800) >> 12`.
 *
 * Its build answers several of the throw's questions with a constant: the dark grass, Dive, Lure and Dusk checks are always
 * false, so those balls are x1, and the check that cuts a ball to x0.1 when the player's Pokemon is below the foe's level
 * is always on.
 */
internal object OriginCatchRules {
    /** The caught count runs over these species (the routine at 0x0202A318). */
    const val DEX_LAST = 1025
    /** The item the throw looks for in the bag to double the critical capture's odds. */
    const val CATCHING_CHARM = 740

    private const val ONE = 0x1000
    private const val TENTH = 0x19A
    private const val CAUGHT_AT = 255 shl 12

    private const val NET_BALL = 6
    private const val NEST_BALL = 8
    private const val REPEAT_BALL = 9
    private const val TIMER_BALL = 10
    private const val QUICK_BALL = 15
    private const val FAST_BALL = 492
    private const val LEVEL_BALL = 493
    private const val HEAVY_BALL = 495
    private const val LOVE_BALL = 496
    private const val MOON_BALL = 498
    private const val DREAM_BALL = 683
    private const val BEAST_BALL = 684
    private const val MOON_STONE = 81
    private const val COMATOSE = 213
    /** The battle condition slot the Dream Ball checks (sleep). */
    private const val SLEEP_SLOT = 2

    /** The Ultra Beasts the Beast Ball is for (the table at 0x0224D4E6); every other ball is x0.1 against them. */
    private val ULTRA_BEASTS = setOf(793, 794, 795, 796, 797, 798, 799, 803, 804)

    /** The level penalty's steps (0x0224E388): from the badge count up, every level the foe has past the step costs x0.8. */
    private val LEVEL_STEPS = intArrayOf(25, 30, 35, 40, 45, 50, 55, 60, 100)

    /**
     * [ball]'s chance against [read]'s foe, or null where it needs what wasn't read: the Repeat Ball without the Pokedex,
     * the critical capture without the caught count or the bag, the Moon Ball without the cart's evolutions. The Safari
     * Ball isn't thrown through this routine.
     */
    fun chance(ball: Int, read: CatchRead, caught: Boolean?, caughtCount: Int?, charm: Boolean?): Double? {
        if (ball == CatchRules.SAFARI_BALL) return null
        if (read.maxHp <= 0 || read.playerLevel <= 0 || read.badges < 0 || read.statusSlot < 0) return null
        val a = modifiedRate(ball, read, caught) ?: return null
        if (a >= CAUGHT_AT) return 1.0
        if (a <= 0) return 0.0
        val shake = minOf(shakeBar(a), 65536L) / 65536.0
        val crit = criticalThreshold(a, caughtCount ?: return null, charm ?: return null).coerceIn(0, 256) / 256.0
        val four = shake * shake * shake * shake
        return crit * shake + (1 - crit) * four
    }

    /**
     * The routine at 0x0222B164: the foe's catch rate worked into a 4.12 number the shake bar takes. Worked in 64 bits; a step
     * past what the game's 32-bit registers hold (a big HP total, a high rate and a strong ball) is null: the game's own
     * answer there isn't known, so no number rather than a wrapped one.
     */
    fun modifiedRate(ball: Int, read: CatchRead, caught: Boolean?): Int? {
        val hp3 = 3L * read.maxHp
        if (hp3 <= 0) return null
        var rate = read.catchRate
        if (ball == HEAVY_BALL) {
            val weight = read.weightHg.takeIf { it >= 0 } ?: return null
            rate += when {
                weight < 1000 -> -20
                weight < 2000 -> 0
                weight < 3000 -> 20
                else -> 30
            }
            if (rate <= 0) rate = 1
        }
        val left = s32((hp3 - 2L * read.hp) shl 12) ?: return null
        val x = s32(left * rate) ?: return null
        val balled = fx(x, ballMultiplier(ball, read, caught) ?: return null) ?: return null
        var t = fx(balled, levelPenalty(read.level, read.badges)) ?: return null
        t /= hp3
        if (read.level in 0..13) t = (s32((36L - 2 * read.level) * t) ?: return null) / 10
        t = when (read.statusSlot) {
            2, 3 -> fx(t, 0x2800) ?: return null
            1, 4, 5 -> fx(t, 0x1800) ?: return null
            else -> t
        }
        return fx(t, if (read.playerLevel < read.level) TENTH else ONE)?.toInt()
    }

    /** [v] where a 32-bit register holds it, else null. */
    private fun s32(v: Long): Long? = v.takeIf { it in Int.MIN_VALUE..Int.MAX_VALUE }

    /** One 4.12 multiply as the game does it (a 64-bit product, rounded), null where the result leaves 32 bits. */
    private fun fx(v: Long, m: Int): Long? = s32((v * m + 0x800) shr 12)

    /** The routine at 0x0222B3C8 over 0x0222B3F4. */
    fun ballMultiplier(ball: Int, read: CatchRead, caught: Boolean?): Int? {
        val m = when (ball) {
            CatchRules.ULTRA_BALL -> 0x2000
            CatchRules.GREAT_BALL -> 0x1800
            NET_BALL -> if (read.type1 == CatchRules.NET_TYPE_A || read.type2 == CatchRules.NET_TYPE_A ||
                read.type1 == CatchRules.NET_TYPE_B || read.type2 == CatchRules.NET_TYPE_B) 0x3800 else ONE
            NEST_BALL -> if (read.level < 30) (minOf((41 - read.level) and 0xFFFF, 40) shl 12) / 10 else ONE
            REPEAT_BALL -> if (caught ?: return null) 0x3800 else ONE
            TIMER_BALL -> minOf(read.turnCounter * 0x4CD + ONE, 0x4000)
            QUICK_BALL -> if (read.turnCounter == 0) 0x5000 else ONE
            FAST_BALL -> if ((read.baseSpeed.takeIf { it >= 0 } ?: return null) >= 100) 0x4000 else ONE
            LEVEL_BALL -> {
                val mine = read.playerLevel
                when {
                    read.level <= mine / 4 -> 0x8000
                    read.level <= mine / 2 -> 0x4000
                    read.level < mine -> 0x2000
                    else -> ONE
                }
            }
            LOVE_BALL -> {
                if (read.gender < 0 || read.playerGender < 0 || read.playerSpecies <= 0) return null
                if (read.playerSpecies == read.species && read.playerGender != read.gender) 0x8000 else ONE
            }
            MOON_BALL -> if (evolvesByMoonStone(read.species) ?: return null) 0x4000 else ONE
            DREAM_BALL -> if (read.ability == COMATOSE || read.statusSlot == SLEEP_SLOT) 0x4000 else ONE
            BEAST_BALL -> if (read.species in ULTRA_BEASTS) 0x5000 else TENTH
            else -> ONE
        }
        return if (ball != BEAST_BALL && read.species in ULTRA_BEASTS) TENTH else m
    }

    /** The routine at 0x0222B6EC: x0.8 (a float) for every step the foe's level is past, from the badge count up. */
    fun levelPenalty(level: Int, badges: Int): Int {
        var f = 1.0f
        var i = badges
        while (i < LEVEL_STEPS.size && level > LEVEL_STEPS[i]) {
            f *= 0.8f
            i++
        }
        return (f * 4096f + 0.5f).toInt()
    }

    /** The routine at 0x0222B624: the critical capture's bar for `Random(256) <`; 0 = none. */
    fun criticalThreshold(a: Int, caughtCount: Int, charm: Boolean): Int {
        var m = when {
            caughtCount > 600 -> 0x2800
            caughtCount > 450 -> 0x2000
            caughtCount > 300 -> 0x1800
            caughtCount > 150 -> 0x1000
            caughtCount > 30 -> 0x800
            else -> return 0
        }
        if (charm) m *= 2
        return (fx32(minOf(a, CAUGHT_AT), m) / 6) shr 12
    }

    /** The routine at 0x0222B6C8: 65536 / (255 / a)^(1/4) through the DS's divider and square root, for `Random(65536) <`. */
    fun shakeBar(a: Int): Long = fxDiv(1L shl 28, fxSqrt(fxSqrt(fxDiv(0xFF000L, a.toLong())))) shr 12

    /** NitroSDK's FX_Div: the hardware's 64 / 32 divide of `x << 32`, rounded to 4.12. */
    private fun fxDiv(x: Long, y: Long): Long = if (y <= 0) 0 else ((((x shl 32) / y) + 0x80000) shr 20).toInt().toLong()

    /** NitroSDK's FX_Sqrt: the hardware's square root of `x << 32` (rounded down), rounded to 4.12. */
    private fun fxSqrt(x: Long): Long {
        if (x <= 0) return 0
        val v = x shl 32
        var r = kotlin.math.sqrt(v.toDouble()).toLong()
        while (r * r > v) r--
        while ((r + 1) * (r + 1) <= v) r++
        return (r + 0x200) shr 10
    }

    /** One 4.12 multiply as the game does it: a 64-bit product, rounded, back to 32 bits (small values only). */
    private fun fx32(v: Int, m: Int): Int = ((v.toLong() * m + 0x800) shr 12).toInt()

    /** The routine at 0x020723FC: one of the species' evolutions uses the Moon Stone. */
    private fun evolvesByMoonStone(species: Int): Boolean? {
        val evos = Gen4Dex.evolutions(GEN4_DEX_ORIGIN) ?: return null
        return evos[species].orEmpty().any { link -> link.reqs.any { it == EvoReq.UseItem(MOON_STONE) } }
    }
}
