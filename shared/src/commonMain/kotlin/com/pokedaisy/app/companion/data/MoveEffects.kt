package com.pokedaisy.app.companion.data

/*
 * What a move does past one plain hit, for the battle's numbers ([damageRange] and the races built on it): a move that
 * faints its user, damage that doesn't follow the formula, more than one hit a use, a turn spent charging or
 * recharging. Read from the game's own move effect ([MoveStats.effect]); a move with none known is one plain hit.
 */

/** Damage the formula doesn't give: a fixed amount ([MoveEffect.amount]), the user's level, half the target's HP left,
 *  Psywave's random share of the level, or Endeavor's cut down to the user's HP. */
enum class FixedDamage { AMOUNT, LEVEL, HALF_HP, PSYWAVE, ENDEAVOR, USER_HP }

/** Power that the battle decides: by the user's status, its HP, a random magnitude, the foe's status, or growing use
 *  after use (Rollout, Fury Cutter); the DS games' own: the foe asleep (Wake-Up Slap), at half HP or less (Brine), its HP
 *  left (Wring Out, Crush Grip), the two Speeds (Gyro Ball, Electro Ball), moving second (Payback), the foe's status (Hex)
 *  or poison (Venoshock), no held item (Acrobatics), the user's raised stats (Stored Power), Echoed Voice growing. */
enum class PowerRule {
    FACADE, ERUPTION, FLAIL, MAGNITUDE, SMELLINGSALT, ROLLOUT, FURY_CUTTER, REVENGE,
    WAKE_UP_SLAP, BRINE, WRING_OUT, GYRO_BALL, ELECTRO_BALL, PAYBACK, HEX, VENOSHOCK, ACROBATICS, STORED_POWER, ECHOED_VOICE,
}

/** When the move works at all: only on a sleeping target (Dream Eater), only while the user sleeps (Snore), only if the
 *  user isn't hit first that turn (Focus Punch), only on its first turn out (Fake Out). */
enum class MoveCondition { TARGET_ASLEEP, USER_ASLEEP, NOT_HIT_FIRST, FIRST_TURN }

/**
 * A move's effect on the numbers. [hitsMin]..[hitsMax] hits a use (each rolled), [tripleKick]: three hits growing by the
 * move's power each time. [charge] turns before each use deals its damage (a charging move, one that flies or digs
 * first), [recharge] turns after each use before the next. [unknownDamage]: its damage hangs on something the battle
 * doesn't read (the party for Beat Up): no number rather than a wrong one.
 */
data class MoveEffect(
    val selfFaint: Boolean = false,
    val fixed: FixedDamage? = null,
    val amount: Int = 0,
    val ohko: Boolean = false,
    val hitsMin: Int = 1,
    val hitsMax: Int = 1,
    val tripleKick: Boolean = false,
    val charge: Int = 0,
    val recharge: Int = 0,
    val unknownDamage: Boolean = false,
    /** Recoil: this share of the damage dealt hurts the user ([recoilDiv] = 4 is a quarter). 0 = none. */
    val recoilDiv: Int = 0,
    /** Drain: half of the damage dealt comes back to the user. */
    val drains: Boolean = false,
    /** The user's stats ([MonView.battleStats]' order: Attack, Defense, Speed, Sp. Atk, Sp. Def) that drop by [selfDropBy]
     *  stages after each use. */
    val selfDrops: List<Int> = emptyList(),
    val selfDropBy: Int = 0,
    val power: PowerRule? = null,
    val condition: MoveCondition? = null,
    /** It leaves the target at 1 HP: never a KO (False Swipe). */
    val leavesOne: Boolean = false,
    /** It lands two turns later (Future Sight, Doom Desire): typeless up to Gen 4. */
    val delayed: Boolean = false,
    /** A raised critical hit rate. */
    val highCrit: Boolean = false,
    /** Every hit a critical one (Storm Throw). */
    val alwaysCrit: Boolean = false,
    /** It hits with the target's own Attack (Foul Play). */
    val targetAttack: Boolean = false,
    /** A special move that hits the Defense (Psyshock, Psystrike, Secret Sword). */
    val hitsDefense: Boolean = false,
)

/** The generation whose battle rules run (1 and 2 on the Game Boy, 3 on the GBA, 4 and 5 on the DS, 9 on an expansion game). */
internal val battleGeneration: Int get() = when {
    // A game on pokeemerald-expansion runs the later games' rules.
    MoveSplit.categories != null -> 9
    activeGame.isGen1 -> 1
    activeGame.isGen2 -> 2
    activeGame.isGen5 -> 5
    activeGame.isDsGame -> 4
    else -> 3
}

/** The original Game Boy carts, whose move ids and effects are the GBA games' first 251 ([MoveStatsGen.kt]). */
private val GAME_BOY_RETAIL = setOf(
    GameKind.YELLOW, GameKind.RED, GameKind.BLUE, GameKind.GREEN_JP, GameKind.CRYSTAL, GameKind.CRYSTAL_CLEAR, GameKind.GOLD, GameKind.SILVER,
)

/** The Game Boy's last move id (Gen 2's 251; Gen 1 stops at 165). */
private const val GAME_BOY_MOVES = 251

/** [id]'s effect name in the running game (gBattleMoves' EFFECT_* without the prefix); null where it isn't known. */
fun moveEffectName(id: Int): String? {
    if (id <= 0) return null
    moveStats(id)?.effect?.takeIf { it.isNotEmpty() }?.let { return it }
    // The Game Boy's moves are the GBA games' first 251, same ids and effects.
    if (activeGame in GAME_BOY_RETAIL && id <= GAME_BOY_MOVES) return vanillaMoveStats.getOrNull(id)?.effect
    return null
}

/** What [mv] does past a plain hit in the running game; null for a plain hit (or an effect the numbers don't need). A DS
 *  game's comes from its cart's own record where NdsArt kept it ([DsMoveStats.effect]). */
fun moveEffect(mv: MoveView): MoveEffect? {
    // A pokeemerald-expansion game's own, learned from its move table.
    ExpansionMoveEffects.effects?.let { return it.getOrNull(mv.id) }
    if (activeGame.isDsGame) DsMoveStats.effect(mv.id)?.let { return it.fx }
    return moveEffectOf(moveEffectName(mv.id))
}

/** [effect] (a [MoveStats.effect] name) as a [MoveEffect]. */
internal fun moveEffectOf(effect: String?): MoveEffect? = when (effect) {
    "EXPLOSION" -> MoveEffect(selfFaint = true)
    "LEVEL_DAMAGE" -> MoveEffect(fixed = FixedDamage.LEVEL)
    "SONICBOOM" -> MoveEffect(fixed = FixedDamage.AMOUNT, amount = 20)
    "DRAGON_RAGE" -> MoveEffect(fixed = FixedDamage.AMOUNT, amount = 40)
    "SUPER_FANG" -> MoveEffect(fixed = FixedDamage.HALF_HP)
    "PSYWAVE" -> MoveEffect(fixed = FixedDamage.PSYWAVE)
    "ENDEAVOR" -> MoveEffect(fixed = FixedDamage.ENDEAVOR)
    "OHKO" -> MoveEffect(ohko = true)
    "MULTI_HIT" -> MoveEffect(hitsMin = 2, hitsMax = 5)
    "DOUBLE_HIT", "TWINEEDLE" -> MoveEffect(hitsMin = 2, hitsMax = 2)
    "TRIPLE_KICK" -> MoveEffect(hitsMin = 3, hitsMax = 3, tripleKick = true)
    "SOLAR_BEAM", "RAZOR_WIND", "SKULL_BASH", "SEMI_INVULNERABLE" -> MoveEffect(charge = 1)
    "SKY_ATTACK" -> MoveEffect(charge = 1, highCrit = true)
    "RECHARGE" -> MoveEffect(recharge = 1)
    "BEAT_UP", "SPIT_UP", "PRESENT", "RETURN", "FRUSTRATION", "LOW_KICK", "COUNTER", "MIRROR_COAT", "BIDE" -> MoveEffect(unknownDamage = true)
    // Take Down, Submission: a quarter back; Double-Edge, Volt Tackle a third from Gen 3 on (a quarter before).
    "RECOIL" -> MoveEffect(recoilDiv = 4)
    "DOUBLE_EDGE" -> MoveEffect(recoilDiv = if (battleGeneration <= 2) 4 else 3)
    "ABSORB" -> MoveEffect(drains = true)
    "DREAM_EATER" -> MoveEffect(drains = true, condition = MoveCondition.TARGET_ASLEEP)
    "SNORE" -> MoveEffect(condition = MoveCondition.USER_ASLEEP)
    "FOCUS_PUNCH" -> MoveEffect(condition = MoveCondition.NOT_HIT_FIRST)
    "FAKE_OUT" -> MoveEffect(condition = MoveCondition.FIRST_TURN)
    "FALSE_SWIPE" -> MoveEffect(leavesOne = true)
    "FUTURE_SIGHT" -> MoveEffect(delayed = true)
    // Overheat, Psycho Boost: Sp. Atk two stages down after each; Superpower: Attack and Defense one each.
    "OVERHEAT" -> MoveEffect(selfDrops = listOf(3), selfDropBy = 2)
    "SUPERPOWER" -> MoveEffect(selfDrops = listOf(0, 1), selfDropBy = 1)
    "FACADE" -> MoveEffect(power = PowerRule.FACADE)
    "ERUPTION" -> MoveEffect(power = PowerRule.ERUPTION)
    "FLAIL" -> MoveEffect(power = PowerRule.FLAIL)
    "MAGNITUDE" -> MoveEffect(power = PowerRule.MAGNITUDE)
    "SMELLINGSALT" -> MoveEffect(power = PowerRule.SMELLINGSALT)
    "ROLLOUT" -> MoveEffect(power = PowerRule.ROLLOUT)
    "FURY_CUTTER" -> MoveEffect(power = PowerRule.FURY_CUTTER)
    "REVENGE" -> MoveEffect(power = PowerRule.REVENGE)
    "HIGH_CRITICAL", "BLAZE_KICK", "POISON_TAIL" -> MoveEffect(highCrit = true)
    else -> null
}

/** [base] power at the [use]-th use in a row (1 = the first), by [rule]; [user] / [target] as the battle has them. */
internal fun ruledPower(rule: PowerRule?, base: Int, use: Int, user: MonView, target: MonView, low: Boolean): Int = when (rule) {
    null, PowerRule.REVENGE -> base
    PowerRule.FACADE -> if (user.status in setOf("BRN", "PSN", "TOX", "PAR")) base * 2 else base
    PowerRule.ERUPTION -> if (user.maxHp <= 0) base else (base * user.hp / user.maxHp).coerceAtLeast(1)
    PowerRule.FLAIL -> flailPower(user)
    PowerRule.MAGNITUDE -> if (low) 10 else 150
    PowerRule.SMELLINGSALT -> if (target.status == "PAR") base * 2 else base
    // Rollout doubles over five turns in a row, then starts over; Fury Cutter doubles until it's used 5 times.
    PowerRule.ROLLOUT -> base shl ((use - 1) % 5)
    // Its power never passes 160, whatever it starts at (10 in Gen 3 / 4, 20 in Gen 5, 40 later).
    PowerRule.FURY_CUTTER -> (base shl (use - 1).coerceAtMost(4)).coerceAtMost(160)
    PowerRule.WAKE_UP_SLAP -> if (target.status == "SLP") base * 2 else base
    PowerRule.BRINE -> if (target.maxHp > 0 && target.hp * 2 <= target.maxHp) base * 2 else base
    PowerRule.WRING_OUT -> if (target.maxHp <= 0) 1 else (120 * target.hp / target.maxHp + (if (battleGeneration <= 4) 1 else 0)).coerceAtLeast(1)
    PowerRule.GYRO_BALL -> {
        val u = speedOf(user); val t = speedOf(target)
        if (u == null || t == null) 0 else (25 * t / u.coerceAtLeast(1) + 1).toInt().coerceAtMost(150)
    }
    PowerRule.ELECTRO_BALL -> {
        val u = speedOf(user); val t = speedOf(target)
        if (u == null || t == null) 0 else when (val r = u / t.coerceAtLeast(1)) { 0L -> 40; 1L -> 60; 2L -> 80; 3L -> 120; else -> if (r >= 4) 150 else 40 }
    }
    // Moving second is the race's to tell ([race]): here, its base power.
    PowerRule.PAYBACK -> base
    PowerRule.HEX -> if (target.status.isNotEmpty() && target.status != "OK") base * 2 else base
    PowerRule.VENOSHOCK -> if (target.status == "PSN" || target.status == "TOX") base * 2 else base
    // No held item reads the same as one that wasn't read: twice the power only as the high end of the range.
    PowerRule.ACROBATICS -> if (!low && user.heldItemId == 0 && user.heldItem == null) base * 2 else base
    PowerRule.STORED_POWER -> base + 20 * (user.statStages ?: emptyList()).sumOf { it.coerceAtLeast(0) }
    PowerRule.ECHOED_VOICE -> (base * use).coerceAtMost(200)
}

/** [mon]'s Speed at its stage for the moves whose power comes from it (the turn order's [battleSpeed] also quarters it
 *  under paralysis); null where it isn't read. */
private fun speedOf(mon: MonView): Long? {
    val s = mon.battleStats?.getOrNull(2)?.takeIf { it > 0 } ?: return null
    return staged(s, mon.statStages?.getOrNull(2) ?: 0)
}

/** Gen 4's last move effect number (Platinum, HeartGold / SoulSilver): Gen 5's own come after it. */
private const val LAST_GEN4_EFFECT = 276

/** The original games' effect numbers ([vanillaMoveStats]' EFFECT_* names), which the DS games kept for 0..213. */
private val GEN3_EFFECT_NUMBERS = mapOf(
    7 to "EXPLOSION", 87 to "LEVEL_DAMAGE", 130 to "SONICBOOM", 41 to "DRAGON_RAGE", 40 to "SUPER_FANG", 88 to "PSYWAVE",
    189 to "ENDEAVOR", 38 to "OHKO", 29 to "MULTI_HIT", 44 to "DOUBLE_HIT", 77 to "TWINEEDLE", 104 to "TRIPLE_KICK",
    151 to "SOLAR_BEAM", 39 to "RAZOR_WIND", 145 to "SKULL_BASH", 155 to "SEMI_INVULNERABLE", 75 to "SKY_ATTACK",
    80 to "RECHARGE", 154 to "BEAT_UP", 161 to "SPIT_UP", 122 to "PRESENT", 121 to "RETURN", 123 to "FRUSTRATION",
    196 to "LOW_KICK", 89 to "COUNTER", 144 to "MIRROR_COAT", 26 to "BIDE", 48 to "RECOIL", 198 to "DOUBLE_EDGE", 3 to "ABSORB",
    8 to "DREAM_EATER", 92 to "SNORE", 170 to "FOCUS_PUNCH", 158 to "FAKE_OUT", 101 to "FALSE_SWIPE", 148 to "FUTURE_SIGHT",
    204 to "OVERHEAT", 182 to "SUPERPOWER", 169 to "FACADE", 190 to "ERUPTION", 99 to "FLAIL", 126 to "MAGNITUDE",
    171 to "SMELLINGSALT", 117 to "ROLLOUT", 119 to "FURY_CUTTER", 185 to "REVENGE", 43 to "HIGH_CRITICAL", 200 to "BLAZE_KICK",
    209 to "POISON_TAIL",
)

/**
 * A DS move's effect from its record in the cart ([DsMoveStats]): [effect] the record's effect number (the original
 * games' numbering to 213, then Gen 4's and Gen 5's own, read off Platinum's and Black 2's moves); [hits] (Gen 5 only)
 * the record's hit count, most in the high half, fewest in the low; [drain] (Gen 5 only) the record's share of the
 * damage, recoil below 0 and draining above.
 */
internal fun dsMoveEffect(effect: Int, hits: Int = 0, drain: Int = 0): MoveEffect? {
    // Past Gen 4's last (276) the numbers are Gen 5's: a Gen 4 hack's own (hg-engine) mean something else.
    if (effect > LAST_GEN4_EFFECT && battleGeneration < 5) return null
    var fx = GEN3_EFFECT_NUMBERS[effect]?.let { moveEffectOf(it) } ?: when (effect) {
        217 -> MoveEffect(power = PowerRule.WAKE_UP_SLAP)
        218 -> MoveEffect(selfDrops = listOf(2), selfDropBy = 1)                 // Hammer Arm: Speed
        219 -> MoveEffect(power = PowerRule.GYRO_BALL)
        221 -> MoveEffect(power = PowerRule.BRINE)
        // Natural Gift, Metal Burst, Fling, Trump Card, Punishment; Gen 5's Heavy Slam / Heat Crash: power from what the battle
        // doesn't read (the berry, the damage taken, the item, PP, the foe's raised stats, weight).
        222, 227, 233, 235, 245, 291 -> MoveEffect(unknownDamage = true)
        229 -> MoveEffect(selfDrops = listOf(1, 4), selfDropBy = 1)              // Close Combat
        230 -> MoveEffect(power = PowerRule.PAYBACK)
        237 -> MoveEffect(power = PowerRule.WRING_OUT)
        253, 262 -> MoveEffect(recoilDiv = 3)                                    // Flare Blitz, Volt Tackle
        269 -> MoveEffect(recoilDiv = 2)                                         // Head Smash
        // Dive, Dig, Bounce, Shadow Force; Gen 5's Sky Drop, Freeze Shock, Ice Burn: a turn away first.
        255, 256, 263, 272, 311, 331, 332 -> MoveEffect(charge = 1)
        282 -> MoveEffect(hitsDefense = true)
        283 -> MoveEffect(power = PowerRule.VENOSHOCK)
        288 -> MoveEffect(alwaysCrit = true, highCrit = true)
        293 -> MoveEffect(power = PowerRule.ELECTRO_BALL)
        297 -> MoveEffect(targetAttack = true)
        302 -> MoveEffect(power = PowerRule.ECHOED_VOICE)
        305 -> MoveEffect(power = PowerRule.STORED_POWER)
        310 -> MoveEffect(power = PowerRule.HEX)
        317 -> MoveEffect(power = PowerRule.ACROBATICS)
        320 -> MoveEffect(fixed = FixedDamage.USER_HP, selfFaint = true)          // Final Gambit
        334 -> MoveEffect(selfDrops = listOf(2, 1, 4), selfDropBy = 1)            // V-create
        else -> null
    }
    // Gen 5's records say it themselves: the hit count, recoil or draining, the critical stage.
    val lo = hits and 0x0F
    val hi = hits ushr 4
    if (hi > 1 && lo in 1..hi && fx?.tripleKick != true) fx = (fx ?: MoveEffect()).copy(hitsMin = lo, hitsMax = hi)
    if (drain < 0) fx = (fx ?: MoveEffect()).copy(recoilDiv = (100 / -drain).coerceAtLeast(1))
    if (drain > 0 && fx?.fixed == null) fx = (fx ?: MoveEffect()).copy(drains = true)
    return fx
}

/** Flail / Reversal: the less HP left, the harder (Gen 4's thresholds, 64ths of the HP; 48ths before and after). */
private fun flailPower(user: MonView): Int {
    if (user.maxHp <= 0) return 20
    return if (battleGeneration == 4) {
        val p = 64 * user.hp / user.maxHp
        when { p <= 1 -> 200; p <= 5 -> 150; p <= 12 -> 100; p <= 21 -> 80; p <= 42 -> 40; else -> 20 }
    } else {
        val p = 48 * user.hp / user.maxHp
        when { p <= 1 -> 200; p <= 4 -> 150; p <= 9 -> 100; p <= 16 -> 80; p <= 32 -> 40; else -> 20 }
    }
}

/** Turns [uses] uses of a move take, its charging and recharging counted: the last use needs no recharge after it. */
internal fun turnsFor(uses: Int, fx: MoveEffect?): Int = when {
    uses <= 0 -> 0
    uses == Int.MAX_VALUE -> Int.MAX_VALUE
    fx == null -> uses
    else -> uses * (1 + fx.charge) + (uses - 1) * fx.recharge
}
