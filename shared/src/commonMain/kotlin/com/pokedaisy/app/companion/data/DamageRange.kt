package com.pokedaisy.app.companion.data

import com.pokedaisy.app.companion.i18n.tr

/**
 * How much of the foe's HP a move takes (battle INFO's damage ranges): the games' damage formula from what the battle
 * has read - the attacker's level, the move's power and kind ([moveKind]: the physical stats, or the special ones),
 * the attacking and defending stat with their stages, the same-type bonus, the type matchup [MoveView.vs] already
 * carries - then the 85-100% roll. Left out: critical hits, abilities, held items, weather, screens and burns, so it's
 * a guide, not the game's exact number. The rolls follow the game's engine ([DamageFormula], [MoveSplit.formula]: Gen 3's,
 * or pokeemerald-expansion's for a game on it). The move's effect ([moveEffect]) is counted: fixed damage (the user's level,
 * a set amount, half the HP left), every hit of a multi-hit move, the target's halved Defense under a move that faints
 * its user (Gen 1 to 4), a turn charging or recharging ([turnsMin]). Null when something it needs wasn't read (stats,
 * the foe's HP) or the move does no damage it can work out (status moves, Counter's). It also counts the uses a KO takes
 * from the HP the foe has left ([DamageRange.hitsLabel]).
 */
data class DamageRange(
    /** The roll's lowest and highest share of the foe's full HP, in percent (rounded down / up). */
    val minPct: Int, val maxPct: Int,
    /** Even the lowest roll takes all the HP the foe has left. */
    val knocksOut: Boolean,
    /** Only a high roll does: the highest takes all the HP left, the lowest doesn't. */
    val mayKnockOut: Boolean = false,
    /** Hits to take the HP the foe has left: at the highest roll every time ([hitsMin]) and at the lowest ([hitsMax]).
     *  0 when the move does nothing to it. */
    val hitsMin: Int = 0, val hitsMax: Int = 0,
    /** What the move does past a plain hit (charging, fainting its user...); null for a plain hit. */
    val effect: MoveEffect? = null,
    /** It can't knock the foe out however often it's used (Endeavor stops at the user's HP). */
    val cantKo: Boolean = false,
) {
    /** Turns [hitsMin] / [hitsMax] uses take with the move's charging and recharging: what a race counts. */
    val turnsMin: Int get() = turnsFor(hitsMin, effect)
    val turnsMax: Int get() = turnsFor(hitsMax, effect)

    /** It can be raced with, use after use: not a move that faints its user, a one-hit KO's gamble or one that can't
     *  knock out. BEST, the coach's move and the switch-in's pick only take these. */
    val racing: Boolean get() = effect?.selfFaint != true && effect?.ohko != true && !cantKo && hitsMax > 0 &&
        effect?.delayed != true && effect?.condition != MoveCondition.FIRST_TURN && effect?.condition != MoveCondition.NOT_HIT_FIRST

    /** "40-47%"; just "KO" when even the lowest roll finishes the foe (the range says no more then), "KO?" when only a
     *  high roll does. */
    val label: String get() = when {
        knocksOut -> tr("KO")
        mayKnockOut -> tr("KO?")
        minPct == maxPct -> "$minPct%"
        else -> "$minPct-$maxPct%"
    }

    /** Beside [label], how many hits it takes when that's more than one: "2HKO" when every roll agrees, "2HKO?" when only
     *  high rolls do it in two (like "KO?"). Null for a KO in one (the label says it), for no damage, and past 4 hits. */
    val hitsLabel: String? get() {
        val e = effect
        // A move that faints its user is a one-off: no count of hits, the cost instead.
        if (e?.selfFaint == true) return tr("SELF-KO")
        if (e?.ohko == true) return tr("OHKO")
        if (cantKo) return tr("CAN'T KO")
        if (e?.condition == MoveCondition.FIRST_TURN) return tr("1ST TURN")
        if (e?.condition == MoveCondition.NOT_HIT_FIRST) return tr("IF NOT HIT")
        if (e?.delayed == true) return tr("LANDS LATER")
        // A charging or recharging move counts the turns a KO takes instead of its uses ("4 TURNS").
        val turns = turnsMin
        if (e != null && maxPct > 0 && turns > hitsMin && hitsMin <= MAX_HITS_SHOWN) {
            return if (hitsMin == hitsMax) tr("{0} TURNS", turns) else tr("{0} TURNS?", turns)
        }
        return when {
            hitsMin <= 1 || hitsMin > MAX_HITS_SHOWN -> null
            hitsMin == hitsMax -> tr("{0}HKO", hitsMin)
            else -> tr("{0}HKO?", hitsMin)
        }
    }
}

/** Past this many hits a count says little (a heal or a switch changes it): it isn't shown. */
const val MAX_HITS_SHOWN = 4

fun damageRange(attacker: MonView, defender: MonView, mv: MoveView, formula: DamageFormula = MoveSplit.formula): DamageRange? {
    if (defender.maxHp <= 0 || attacker.level !in 1..100) return null
    val fx = moveEffect(mv)
    if (fx?.unknownDamage == true) return null
    if (fx?.ohko == true) return ohkoRange(attacker, defender, mv, fx)
    val first = useDamage(attacker, defender, mv, fx, formula = formula) ?: return null
    val hp = defender.maxHp.toLong()
    val left = defender.hp.toLong()
    val cantKo = fx?.fixed == FixedDamage.ENDEAVOR || fx?.leavesOne == true
    // Uses to a KO, each worked out on the HP and the user's stages it would meet (a halving move, a growing one, a
    // move that lowers its user's stat): at the highest roll every time, then at the lowest.
    fun uses(low: Boolean): Int {
        if (left <= 0 || cantKo) return if (left <= 0) 0 else Int.MAX_VALUE
        var hpLeft = left
        var user = attacker
        for (n in 1..MAX_USES_COUNTED) {
            val d = useDamage(user, defender.copy(hp = hpLeft.toInt()), mv, fx, n, formula) ?: return Int.MAX_VALUE
            val dealt = if (low) d.min else d.max
            if (dealt <= 0) return Int.MAX_VALUE
            hpLeft -= dealt
            if (hpLeft <= 0) return n
            user = afterUse(user, fx)
        }
        return Int.MAX_VALUE
    }
    if (first.max <= 0) return DamageRange(0, 0, false, effect = fx, cantKo = cantKo)
    return DamageRange(
        (first.min * 100 / hp).toInt(), ((first.max * 100 + hp - 1) / hp).toInt(),
        knocksOut = !cantKo && defender.hp in 1..first.min,
        mayKnockOut = !cantKo && defender.hp > first.min && defender.hp <= first.max,
        hitsMin = uses(low = false),
        hitsMax = uses(low = true),
        effect = fx,
        cantKo = cantKo,
    )
}

/** Past this many uses the count stops (a halving move from full HP takes about eight). */
private const val MAX_USES_COUNTED = 12

/** The least and most damage one use does ([low] / high roll, every hit of it). */
internal class UseDamage(val min: Long, val max: Long)

/**
 * The damage the [use]-th use in a row of [mv] does to [defender] at the HP it has: the formula with the move's power
 * rule ([ruledPower]), every hit of a multi-hit move, the Defense halving under a move that faints its user (Gen 1 to 4),
 * or the move's fixed amount. It needs a sleeping target (Dream Eater) or user (Snore) to do anything; False Swipe and
 * Endeavor stop short of a KO. Null where it can't be worked out.
 */
internal fun useDamage(attacker: MonView, defender: MonView, mv: MoveView, fx: MoveEffect? = moveEffect(mv), use: Int = 1, formula: DamageFormula = MoveSplit.formula): UseDamage? {
    val hp = defender.hp.toLong()
    when (fx?.condition) {
        MoveCondition.TARGET_ASLEEP -> if (defender.status != "SLP") return UseDamage(0, 0)
        MoveCondition.USER_ASLEEP -> if (attacker.status != "SLP") return UseDamage(0, 0)
        MoveCondition.FIRST_TURN -> if (use > 1) return UseDamage(0, 0)
        else -> {}
    }
    val raw = if (fx?.fixed != null) fixedDamage(attacker, defender, mv, fx) else formulaDamage(attacker, defender, mv, fx, use, formula)
    raw ?: return null
    // False Swipe leaves 1 HP; Endeavor's cut already stops at the user's HP.
    if (fx?.leavesOne == true) return UseDamage(raw.min.coerceAtMost(hp - 1).coerceAtLeast(0), raw.max.coerceAtMost(hp - 1).coerceAtLeast(0))
    return raw
}

private fun formulaDamage(attacker: MonView, defender: MonView, mv: MoveView, fx: MoveEffect?, use: Int, formula: DamageFormula): UseDamage? {
    val rule = fx?.power
    // A move whose power the battle decides carries 1 in the data: its rule gives it.
    val ruled = rule in POWER_FROM_BATTLE
    if (mv.power <= 1 && !ruled) return null
    val kind = moveKind(mv)?.takeIf { it != MoveKind.STATUS } ?: return null
    if (attacker.battleStats == null) return null
    val d = defender.battleStats ?: return null
    // Future Sight's damage lands typeless (no matchup, no same-type bonus) up to Gen 4.
    val typeless = fx?.delayed == true && battleGeneration <= 4
    val pct = if (typeless) 100 else mv.vs.firstOrNull()?.pct ?: return null
    // battleStats: Attack, Defense, Speed, Sp. Atk, Sp. Def; statStages the same order.
    // Psyshock's kind hits the Defense; Foul Play swings the target's own Attack.
    val (ai, di) = if (kind == MoveKind.PHYSICAL) 0 to 1 else if (fx?.hitsDefense == true) 3 to 1 else 3 to 4
    val swinger = if (fx?.targetAttack == true) defender else attacker
    val atk = staged((swinger.battleStats ?: return null).getOrNull(ai) ?: return null, swinger.statStages?.getOrNull(ai) ?: 0)
    var def = staged(d.getOrNull(di) ?: return null, defender.statStages?.getOrNull(di) ?: 0).coerceAtLeast(1)
    // Up to Gen 4 a move that faints its user halves the target's Defense first.
    if (fx?.selfFaint == true && battleGeneration <= 4) def = (def / 2).coerceAtLeast(1)
    if (pct == 0) return UseDamage(0, 0)
    val stab = !typeless && sameTypeBonus(mv, attacker)
    // One hit at [power] with the [roll] (85 lowest, 100 highest), in the engine's order and rounding.
    fun hit(power: Int, roll: Int): Long {
        var base = ((2L * attacker.level / 5 + 2) * power * atk / def) / 50 + 2
        // A critical hit is 2x up to Gen 5, 1.5x after (an expansion game).
        if (fx?.alwaysCrit == true) base = if (battleGeneration >= 6) base * 3 / 2 else base * 2
        return when (formula) {
            // Gen 3 never rounds a hit that lands down to 0 (ModulateDmgByType / the roll keep 1).
            DamageFormula.GEN3 -> ((if (stab) base * 3 / 2 else base) * pct / 100 * roll / 100).coerceAtLeast(1)
            DamageFormula.EXPANSION -> expansionRoll(base, roll, stab, pct)
        }
    }
    val lowPower = ruledPower(rule, mv.power, use, attacker, defender, low = true)
    val highPower = ruledPower(rule, mv.power, use, attacker, defender, low = false)
    // A power the battle decides from what isn't read (Gyro Ball without the Speeds): no number.
    if (lowPower <= 0 || highPower <= 0) return null
    // Every hit of a use rolled on its own: the fewest hits at the lowest roll, the most at the highest. Triple Kick's
    // three grow by the move's power each.
    return if (fx?.tripleKick == true) {
        UseDamage((1..fx.hitsMax).sumOf { hit(highPower * it, 85) }, (1..fx.hitsMax).sumOf { hit(highPower * it, 100) })
    } else {
        UseDamage(hit(lowPower, 85) * (fx?.hitsMin ?: 1), hit(highPower, 100) * (fx?.hitsMax ?: 1))
    }
}

/**
 * The moves the formula doesn't give: a set amount, the user's level, half the HP left (never below 1), Psywave's share
 * of the level (1 to 1.5x on the Game Boy, 0.5 to 1.5x after), Endeavor's cut to the user's HP. A type immunity still
 * stops them.
 */
private fun fixedDamage(attacker: MonView, defender: MonView, mv: MoveView, fx: MoveEffect): UseDamage {
    if ((mv.vs.firstOrNull()?.pct ?: chartPct(mv, defender)) == 0) return UseDamage(0, 0)
    val level = attacker.level.toLong()
    val hp = defender.hp.toLong()
    return when (fx.fixed) {
        FixedDamage.AMOUNT -> UseDamage(fx.amount.toLong(), fx.amount.toLong())
        FixedDamage.LEVEL -> UseDamage(level, level)
        FixedDamage.PSYWAVE -> if (battleGeneration <= 2) UseDamage(1, (level * 3 / 2 - 1).coerceAtLeast(1))
            else UseDamage((level / 2).coerceAtLeast(1), level * 3 / 2)
        FixedDamage.ENDEAVOR -> (hp - attacker.hp).coerceAtLeast(0).let { UseDamage(it, it) }
        // Final Gambit: the user's HP left, all of it.
        FixedDamage.USER_HP -> attacker.hp.toLong().coerceAtLeast(0).let { UseDamage(it, it) }
        FixedDamage.HALF_HP -> if (hp <= 0) UseDamage(0, 0) else (hp / 2).coerceAtLeast(1).let { UseDamage(it, it) }
        null -> UseDamage(0, 0)
    }
}

/** Power rules whose moves carry 1 in the data: the rule gives the whole power. */
private val POWER_FROM_BATTLE = setOf(PowerRule.FLAIL, PowerRule.MAGNITUDE, PowerRule.GYRO_BALL, PowerRule.WRING_OUT, PowerRule.ELECTRO_BALL)

/** A one-hit KO: the whole HP left, or nothing when the user is the lower level (or the type can't touch it). */
private fun ohkoRange(attacker: MonView, defender: MonView, mv: MoveView, fx: MoveEffect): DamageRange {
    if (attacker.level < defender.level || (mv.vs.firstOrNull()?.pct ?: chartPct(mv, defender)) == 0)
        return DamageRange(0, 0, false, effect = fx)
    return DamageRange(100, 100, knocksOut = false, mayKnockOut = defender.hp > 0, hitsMin = 1, hitsMax = Int.MAX_VALUE, effect = fx)
}

/** [user] after a use of a move that lowers its own stats (Overheat, Superpower). */
internal fun afterUse(user: MonView, fx: MoveEffect?): MonView {
    if (fx == null || fx.selfDrops.isEmpty()) return user
    val stages = (user.statStages ?: List(5) { 0 }).toMutableList()
    while (stages.size < 5) stages += 0
    for (i in fx.selfDrops) stages[i] = (stages[i] - fx.selfDropBy).coerceAtLeast(-6)
    return user.copy(statStages = stages)
}

/** [mv]'s matchup on [defender] by the running game's chart (percent; 100 for a typeless move): for a move whose
 *  [MoveView.vs] wasn't worked out, and [against]'s. */
internal fun chartPct(mv: MoveView, defender: MonView): Int {
    val atk = typeIdOf(mv.type).takeIf { it != TYPE_NONE } ?: return 100
    val d = defender.types.map(::typeIdOf)
    return moveMultiplierPct(mv.name, atk, d.getOrElse(0) { TYPE_NONE }, d.getOrElse(1) { TYPE_NONE }, d.getOrElse(2) { TYPE_NONE })
}

/** pokeemerald-expansion's damage at [roll] percent ([DamageFormula.EXPANSION]): the roll, then the same-type bonus and
 *  the matchup ([pct], percent) as 4.12 multipliers rounded half down; never under 1. */
internal fun expansionRoll(base: Long, roll: Int, stab: Boolean, pct: Int): Long {
    var d = base * roll / 100
    if (stab) d = halfDown(d, 0x1800)
    d = halfDown(d, pct * 0x1000L / 100)
    return d.coerceAtLeast(1)
}

/** [value] times a 4.12 fixed-point [modifier], rounded half down (expansion's uq4_12_multiply_by_int_half_down). */
private fun halfDown(value: Long, modifier: Long): Long = (value * modifier + 0x800 - 1) shr 12

/** A stat at a stage (-6..+6): 2 / (2 - s) below, (2 + s) / 2 above. */
internal fun staged(stat: Int, stage: Int): Long {
    val s = stage.coerceIn(-6, 6)
    return if (s >= 0) stat.toLong() * (2 + s) / 2 else stat.toLong() * 2 / (2 - s)
}

/** Whether [mv] gets the same-type bonus from [attacker]: by the type it hits with ([moveTypeFor]: Revelation Dance takes
 *  the user's first type, whatever type the game lists for it). */
internal fun sameTypeBonus(mv: MoveView, attacker: MonView): Boolean {
    val listed = typeIdOf(mv.type)
    val user = attacker.types.map(::typeIdOf)
    val hits = moveTypeFor(mv.name, listed, user)
    return if (hits == listed) mv.type in attacker.types else hits in user
}
