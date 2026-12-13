package com.pokedaisy.app.companion.data

/**
 * How much of the foe's HP a move takes (battle INFO's damage ranges): the games' damage formula from what the battle
 * has read - the attacker's level, the move's power and kind ([moveKind]: the physical stats, or the special ones),
 * the attacking and defending stat with their stages, the same-type bonus, the type matchup [MoveView.vs] already
 * carries - then the 85-100% roll. Left out: critical hits, abilities, held items, weather, screens and burns, so it's
 * a guide, not the game's exact number. Null when something it needs wasn't read (stats, the foe's HP) or the move
 * does no regular damage (status moves, fixed-damage moves at power 1).
 */
data class DamageRange(
    /** The roll's lowest and highest share of the foe's full HP, in percent (rounded down / up). */
    val minPct: Int, val maxPct: Int,
    /** Even the lowest roll takes all the HP the foe has left. */
    val knocksOut: Boolean,
) {
    /** "40-47%"; just "KO" when even the lowest roll finishes the foe (the range says no more then). */
    val label: String get() = if (knocksOut) "KO" else if (minPct == maxPct) "$minPct%" else "$minPct-$maxPct%"
}

fun damageRange(attacker: MonView, defender: MonView, mv: MoveView): DamageRange? {
    if (mv.power <= 1 || defender.maxHp <= 0 || attacker.level !in 1..100) return null
    val kind = moveKind(mv) ?: return null
    if (kind == MoveKind.STATUS) return null
    val a = attacker.battleStats ?: return null
    val d = defender.battleStats ?: return null
    val pct = mv.vs.firstOrNull()?.pct ?: return null
    // battleStats: Attack, Defense, Speed, Sp. Atk, Sp. Def; statStages the same order.
    val (ai, di) = if (kind == MoveKind.PHYSICAL) 0 to 1 else 3 to 4
    val atk = staged(a.getOrNull(ai) ?: return null, attacker.statStages?.getOrNull(ai) ?: 0)
    val def = staged(d.getOrNull(di) ?: return null, defender.statStages?.getOrNull(di) ?: 0).coerceAtLeast(1)
    if (pct == 0) return DamageRange(0, 0, false)
    var base = ((2L * attacker.level / 5 + 2) * mv.power * atk / def) / 50 + 2
    if (mv.type in attacker.types) base = base * 3 / 2
    val max = base * pct / 100
    val min = max * 85 / 100
    val hp = defender.maxHp.toLong()
    return DamageRange(
        (min * 100 / hp).toInt(), ((max * 100 + hp - 1) / hp).toInt(),
        knocksOut = defender.hp in 1..min,
    )
}

/** A stat at a stage (-6..+6): 2 / (2 - s) below, (2 + s) / 2 above. */
private fun staged(stat: Int, stage: Int): Long {
    val s = stage.coerceIn(-6, 6)
    return if (s >= 0) stat.toLong() * (2 + s) / 2 else stat.toLong() * 2 / (2 - s)
}
