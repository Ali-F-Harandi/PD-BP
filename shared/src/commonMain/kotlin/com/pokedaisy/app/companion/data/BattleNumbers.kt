package com.pokedaisy.app.companion.data

/*
 * The battle's numbers beyond one move's damage (the Battle Cockpit's first slice): who moves first and which move is
 * the best pick against the foe. Pure: worked out from what the battle has read ([MonView.battleStats], [statStages],
 * [MonView.status], the moves' [DamageRange]s), shown by battle INFO and BATTLE BUTTONS' move list alike.
 */

/** Who acts first in a turn where both pick a move of the same priority. */
enum class TurnOrder { YOU_FIRST, FOE_FIRST, TIE }

/**
 * Whether [you] or [foe] moves first, by Speed: the battle's stat at its stage, a quarter of it while paralysed (Gen 3,
 * 4 and 5's rule). A tie is the game's coin flip. Null when either Speed wasn't read. Moves with a priority of their own
 * (a quick attack) go before this order; items and abilities that change Speed aren't counted.
 */
fun turnOrder(you: MonView, foe: MonView): TurnOrder? {
    val a = battleSpeed(you) ?: return null
    val b = battleSpeed(foe) ?: return null
    return when {
        a > b -> TurnOrder.YOU_FIRST
        a < b -> TurnOrder.FOE_FIRST
        else -> TurnOrder.TIE
    }
}

/** [mon]'s Speed as the battle uses it: battleStats' third (Attack, Defense, Speed, Sp. Atk, Sp. Def) at its stage. */
fun battleSpeed(mon: MonView): Long? {
    val speed = mon.battleStats?.getOrNull(2)?.takeIf { it > 0 } ?: return null
    val staged = staged(speed, mon.statStages?.getOrNull(2) ?: 0)
    // Paralysis quarters Speed up to Gen 6 and halves it after (an expansion game runs the later rule).
    return if (mon.status == "PAR") (if (battleGeneration >= 7) staged / 2 else staged / 4) else staged
}

/**
 * Which of [attacker]'s moves is the best hit on [defender] (the BEST tag): the one that faints it in the fewest hits at
 * the lowest roll, then at the highest, then the surer one (accuracy, where the game's move data is known), then the
 * bigger lowest roll, counted in turns (a charging move takes two a use). Only damaging moves with PP and a
 * [damageRange] that can be raced with ([DamageRange.racing]): a move that faints its user, a one-hit KO's gamble or
 * Endeavor is never picked. Null unless at least two moves could be: with one, there's no choice to make.
 */
fun bestMoveIndex(attacker: MonView, defender: MonView): Int? {
    val picks = attacker.moves.withIndex().mapNotNull { (i, mv) ->
        if (mv.pp <= 0) return@mapNotNull null
        val stats = moveStats(mv.id)
        val d = damageRange(attacker, defender, mv)?.takeIf { it.maxPct > 0 && it.racing } ?: return@mapNotNull null
        val accuracy = stats?.accuracy?.takeIf { it > 0 } ?: 100
        Pick(i, d, accuracy, d.effect?.highCrit == true)
    }
    if (picks.size < 2) return null
    return picks.sortedWith(
        compareBy<Pick> { it.d.turnsMax }.thenBy { it.d.turnsMin }.thenByDescending { it.accuracy }.thenByDescending { it.highCrit }.thenByDescending { it.d.minPct },
    ).first().index
}

private class Pick(val index: Int, val d: DamageRange, val accuracy: Int, val highCrit: Boolean)

/*
 * Hold to preview: what a move or a switch would lead to, the battle numbers run both ways. Held on a move or a
 * teammate, the battle screens show it in place; a tap still acts.
 */

/** How a turn would end for your side. */
enum class TurnOutcome {
    /** You move first and faint the foe whatever the roll: it never hits back. */
    KO_FIRST,
    /** Even its hardest hit at the highest roll leaves you standing. */
    SURVIVE,
    /** Only its high rolls faint you. */
    MAY_FAINT,
    /** Even its lowest roll of its hardest hit faints you. */
    FAINT,
}

/**
 * A move's or a switch's what-if: [hitBack] = the foe's hardest hit on you (its range, of your HP) with [hitBackMove]'s
 * name, [dealt] = what you do to it (a switch: the newcomer's best move), and [outcome]. Null parts weren't read.
 */
data class WhatIf(
    val hitBack: DamageRange?,
    val hitBackMove: String?,
    val dealt: DamageRange?,
    val outcome: TurnOutcome?,
)

/**
 * Using [move] on [foe]: the foe's hardest hit back on [you] and how the turn ends, worst case over each move the foe could
 * reply with. A move that faints the foe for sure ([DamageRange.knocksOut]) before a reply lands (a higher priority than
 * it, or the same and faster by [turnOrder]) ends the turn before that reply; a reply that goes first (a protecting move,
 * a quick attack) is counted for what it does itself. [speedKnown] false (SPOILERS hiding the foe's Speed): only priority
 * says who's first, so KO FIRST never gives the Speeds away. Null when nothing of the foe's moves could be worked out
 * (its moves or stats unread).
 */
fun moveWhatIf(you: MonView, foe: MonView, move: MoveView, speedKnown: Boolean = true): WhatIf? {
    val dealt = damageRange(you, foe, move)
    val mine = moveStats(move.id)?.priority ?: 0
    val order = if (speedKnown) turnOrder(you, foe) else null
    // A charging move does nothing on its first turn: never a KO before the foe moves.
    // A delayed hit (Future Sight) lands turns later: never a KO before the foe moves either.
    val ko = (dealt?.effect?.charge ?: 0) == 0 && dealt?.effect?.delayed != true && dealt?.knocksOut == true
    fun firstOver(priority: Int) = mine > priority || (mine == priority && order == TurnOrder.YOU_FIRST)
    val replies = foe.moves.filter { it.pp != 0 }
    val back = hardestHit(foe, you) ?: return dealt?.let {
        // The foe's moves unread: first by priority over a plain move's 0.
        val first = if (replies.isEmpty()) firstOver(0) else replies.all { r -> firstOver(moveStats(r.id)?.priority ?: 0) }
        WhatIf(null, null, it, if (it.effect?.selfFaint == true) TurnOutcome.FAINT else if (first && ko) TurnOutcome.KO_FIRST else null)
    }
    // A move that faints its user ends your side of the turn whatever it does to the foe.
    if (dealt?.effect?.selfFaint == true) return WhatIf(back.second, back.first.name, dealt, TurnOutcome.FAINT)
    // Each reply on its own: its priority against yours, its own damage (a status move's none).
    val outcome = replies.maxOfOrNull { r ->
        if (ko && firstOver(moveStats(r.id)?.priority ?: 0)) TurnOutcome.KO_FIRST
        else damageRange(foe, you, against(r, you))?.let(::outcomeOf) ?: TurnOutcome.SURVIVE
    } ?: outcomeOf(back.second)
    return WhatIf(back.second, back.first.name, dealt, outcome)
}

/**
 * Sending [mate] in against [foe]: the switch takes the foe's hit this turn, so the foe's hardest hit on it, whether it
 * stays up, and the best it hits back with next turn ([bestMoveIndex]'s pick, else its hardest). [mate] is a party
 * Pokémon: its stats are the party's ([MonView.stats]), at no stage.
 */
fun switchWhatIf(mate: MonView, foe: MonView): WhatIf? {
    val inBattle = asBattler(mate) ?: return null
    val back = hardestHit(foe, inBattle)
    val moves = inBattle.moves.map { against(it, foe) }
    val attacker = inBattle.copy(moves = moves)
    val pick = bestMoveIndex(attacker, foe)?.let { moves[it] }
    val dealt = (pick?.let { damageRange(attacker, foe, it) }
        ?: moves.mapNotNull { damageRange(attacker, foe, it)?.takeIf { d -> d.racing } }.maxByOrNull { it.maxPct })
    if (back == null && dealt == null) return null
    return WhatIf(back?.second, back?.first?.name, dealt, back?.second?.let(::outcomeOf))
}

private fun outcomeOf(back: DamageRange): TurnOutcome = when {
    back.knocksOut -> TurnOutcome.FAINT
    back.mayKnockOut -> TurnOutcome.MAY_FAINT
    else -> TurnOutcome.SURVIVE
}

/**
 * What [move] of [mon]'s would do to [foe] (SUGGESTIONS' picks): [mon] as it would battle ([asBattler]: a party
 * Pokémon at its party stats, the one out at its battle stats and stages), the matchup worked out against [foe].
 */
fun pickDamage(mon: MonView, foe: MonView, move: MoveView): DamageRange? =
    asBattler(mon)?.let { damageRange(it, foe, against(move, foe)) }

/**
 * [mon]'s BEST move against [foe] ([bestMoveIndex], [mon] as it would battle) with its matchup, and what it does: so
 * SUGGESTIONS names the same move the move screens tag BEST. Null when the numbers can't pick one.
 */
fun bestPick(mon: MonView, foe: MonView): Pair<MoveView, DamageRange>? {
    val battler = asBattler(mon) ?: return null
    val aimed = battler.copy(moves = battler.moves.map { against(it, foe) })
    val i = bestMoveIndex(aimed, foe) ?: return null
    val mv = aimed.moves[i]
    return damageRange(aimed, foe, mv)?.let { mv to it }
}

/** [attacker]'s move that does the most to [defender] at the highest roll this turn, with its range: a move that faints
 *  its user counts here (it lands this turn). For the race over several turns, [raceThreat]. The coach's threat line
 *  (the foe's hardest hit on you): pass the foe through Spoilers first, hidden moves aren't counted. */
fun hardestHit(attacker: MonView, defender: MonView): Pair<MoveView, DamageRange>? =
    attacker.moves.filter { it.pp != 0 }.mapNotNull { mv ->
        val aimed = against(mv, defender)
        damageRange(attacker, defender, aimed)?.let { aimed to it }
    }.maxByOrNull { it.second.maxPct }

/**
 * The foe's best move in a race over turns: the fewest turns to faint you at the highest rolls ([turns]), then the biggest hit. A move that faints its user counts only where it can knock you out in one go
 * (else it spends the foe for a dent); a one-hit KO's gamble and Endeavor don't race.
 */
internal class RaceThreat(val move: MoveView, val range: DamageRange, val turns: Int, val uses: Int)

internal fun raceThreat(attacker: MonView, defender: MonView): RaceThreat? =
    attacker.moves.filter { it.pp != 0 }.mapNotNull { mv ->
        val aimed = against(mv, defender)
        val d = damageRange(attacker, defender, aimed)?.takeIf { it.maxPct > 0 } ?: return@mapNotNull null
        when {
            d.racing -> RaceThreat(aimed, d, d.turnsMin, d.hitsMin)
            d.effect?.selfFaint == true && d.knocksOut -> RaceThreat(aimed, d, 1, 1)
            d.effect?.selfFaint == true && d.mayKnockOut -> RaceThreat(aimed, d, 1, 1)
            else -> null
        }
    }.minWithOrNull(compareBy<RaceThreat> { it.turns }.thenByDescending { it.range.maxPct })

/** [mv] with its matchup against [defender] ([MoveView.vs]), worked out by the running game's chart. */
internal fun against(mv: MoveView, defender: MonView): MoveView {
    val fx = moveEffect(mv)
    if (mv.power <= 1 && fx?.fixed == null && fx?.ohko != true) return mv
    if (typeIdOf(mv.type) == TYPE_NONE) return mv
    val pct = chartPct(mv, defender)
    return mv.copy(vs = listOf(MoveVsFoe(defender.name, formatMultiplier(pct), pct)))
}

/** A party Pokémon as it would come into battle: its stats as [MonView.battleStats] (Attack, Defense, Speed, Sp. Atk,
 *  Sp. Def), no stages. Null when they weren't read. */
internal fun asBattler(mon: MonView): MonView? {
    if (mon.battleStats != null) return mon
    val s = mon.stats?.stats?.takeIf { it.size >= 6 } ?: return null
    return mon.copy(battleStats = listOf(s[STAT_ATK], s[STAT_DEF], s[STAT_SPEED], s[STAT_SPATK], s[STAT_SPDEF]), statStages = null)
}

/** [mon] with the stats it would battle on: its own battle stats, else its party stats ([asBattler]), else as it is. A foe
 *  from the FOE TEAM strip (one tapped, or the one coming in next) has only its party record, and without this its
 *  damage numbers had nothing to work from. */
fun withBattleStats(mon: MonView): MonView = asBattler(mon) ?: mon

/**
 * How good sending [mate] in against [foe] is, as a 1v1 race in real damage (the switch-in pick, SUGGESTIONS' order):
 * the foe gets a free hit as it comes in, then each turn the faster one hits first. [tier]: 3 = it wins the race,
 * 2 = too close to call (or the foe's moves unknown), 1 = it loses, 0 = it faints coming in. Within a tier, a bigger
 * [margin] (hits it has to spare) and fewer [hits] to knock the foe out rank higher, then more [dealtPct].
 */
data class SwitchRank(val tier: Int, val margin: Int, val hits: Int, val dealtPct: Int) : Comparable<SwitchRank> {
    override fun compareTo(other: SwitchRank): Int =
        compareValuesBy(this, other, { it.tier }, { it.margin }, { -it.hits }, { it.dealtPct })
}

/**
 * [mate]'s [SwitchRank] against [foe]; null where the numbers can't be worked out (stats unread, no damaging move).
 * [staying]: [mate] is the one already out (at its battle stats and stages): staying in takes no free hit, so it ranks
 * against the switch-ins on the same race.
 */
fun switchRank(mate: MonView, foe: MonView, staying: Boolean = false): SwitchRank? {
    if (mate.hp <= 0 || mate.isEgg) return null
    val battler = asBattler(mate) ?: return null
    val pick = bestPick(battler, foe)
        ?: battler.moves.filter { it.pp != 0 }.mapNotNull { m -> against(m, foe).let { a -> damageRange(battler, foe, a)?.takeIf { d -> d.racing }?.let { a to it } } }
            .maxByOrNull { it.second.maxPct }
        ?: return null
    val (move, dealt) = pick
    if (dealt.maxPct <= 0 || dealt.hitsMax <= 0) return null
    // Turns to win at the lowest rolls: the safe count (a charging move's turns too).
    val hits = dealt.turnsMax
    val back = raceThreat(foe, battler)?.takeIf { it.range.maxPct > 0 }
        ?: return SwitchRank(2, 0, hits, dealt.maxPct)
    // It faints from the foe's hit as it comes in (none for the one staying in).
    if (!staying && back.turns <= 1 && (back.range.knocksOut || back.range.mayKnockOut) && (back.range.effect?.charge ?: 0) == 0)
        return SwitchRank(0, back.turns - 1, hits, dealt.maxPct)
    // The race played out: the foe's free hit as it comes in, then turn by turn, its worst case and its best.
    val first = moveGoesFirst(battler, move, foe, back.move)
    val worst = race(battler, move, foe, back.move, first, worst = true, freeHit = !staying)
    val best = race(battler, move, foe, back.move, first, worst = false, freeHit = !staying)
    if (worst == null || best == null) return SwitchRank(2, 0, hits, dealt.maxPct)
    // A sure win, then one the rolls or the speed tie decide, then a loss.
    val tier = when {
        worst.win -> 3
        best.win -> 2
        else -> 1
    }
    return SwitchRank(tier, worst.margin, hits, dealt.maxPct)
}

/** Whether [yourMove] goes before [foeMove]: a higher priority, or the same and faster. Null: a speed tie or a Speed
 *  unread at the same priority. */
internal fun moveGoesFirst(you: MonView, yourMove: MoveView, foe: MonView, foeMove: MoveView): Boolean? {
    val mine = moveStats(yourMove.id)?.priority ?: 0
    val theirs = moveStats(foeMove.id)?.priority ?: 0
    if (mine != theirs) return mine > theirs
    return when (turnOrder(you, foe)) {
        TurnOrder.YOU_FIRST -> true
        TurnOrder.FOE_FIRST -> false
        else -> null
    }
}

/*
 * ONE-TAP MOVES' strip: the foe's threat and the coach's plan over the moves.
 */

/** How the race of hits looks with the coach's move. */
enum class CoachVerdict {
    /** The move faints the foe this turn whatever the roll, before it can hit back. */
    KO_NOW,
    /** You faint it first, whatever the rolls: fewer hits than it needs on you (or as many, moving first). */
    WINS,
    /** It faints you first, whatever the rolls. */
    LOSES,
    /** It comes down to the rolls (or the speed tie). */
    CLOSE,
    /** The foe's moves weren't read: only what your move does. */
    UNKNOWN,
}

/**
 * The coach's line: the BEST move ([bestMoveIndex]; with one damaging move, that one), the hits it takes to faint the foe at the lowest roll ([hits]),
 * the hits the foe's hardest move needs on you at its highest roll ([foeHits], null when its moves weren't read), and
 * who moves first. Null when the numbers can't pick a move: better no line than a wrong one.
 */
data class CoachPlan(val moveIndex: Int, val move: String, val hits: Int, val foeHits: Int?, val first: Boolean?, val verdict: CoachVerdict,
    /** The move's accuracy (100 where it never misses or isn't known): under 100, the plan holds only if it hits. */
    val accuracy: Int = 100)

fun coachPlan(you: MonView, foe: MonView): CoachPlan? {
    // The BEST move, or the only damaging one with PP (no choice to make, but the race still says who wins).
    val i = bestMoveIndex(you, foe)
        ?: you.moves.indices.singleOrNull { you.moves[it].pp > 0 && damageRange(you, foe, you.moves[it])?.let { d -> d.racing && d.maxPct > 0 } == true }
        ?: return null
    val mv = you.moves[i]
    val d = damageRange(you, foe, mv) ?: return null
    // Past a few hits, heals and switches change it: no plan.
    if (d.hitsMax <= 0 || d.turnsMax > COACH_MAX_HITS) return null
    val order = turnOrder(you, foe)
    val mine = moveStats(mv.id)?.priority ?: 0
    val theirs = foe.moves.filter { it.pp != 0 }.maxOfOrNull { moveStats(it.id)?.priority ?: 0 } ?: 0
    val first = when {
        mine != theirs -> mine > theirs
        order == null -> null
        order == TurnOrder.TIE -> null
        else -> order == TurnOrder.YOU_FIRST
    }
    val accuracy = moveStats(mv.id)?.accuracy?.takeIf { it in 1..99 } ?: 100
    val charging = (d.effect?.charge ?: 0) > 0
    if (d.knocksOut && first == true && !charging) return CoachPlan(i, mv.name, 1, null, true, CoachVerdict.KO_NOW, accuracy)
    val back = raceThreat(foe, you)?.takeIf { it.range.maxPct > 0 }
        ?: return CoachPlan(i, mv.name, d.hitsMax, null, first, CoachVerdict.UNKNOWN, accuracy)
    // The race played out turn by turn, the rolls against you and then for you, with what each move does past its hit
    // (recoil, draining, a turn charging, Focus Punch failing...).
    val raceFirst = moveGoesFirst(you, mv, foe, back.move)
    val worst = race(you, mv, foe, back.move, raceFirst, worst = true)
    val best = race(you, mv, foe, back.move, raceFirst, worst = false)
    val verdict = when {
        worst?.win == true -> CoachVerdict.WINS
        best?.win == false -> CoachVerdict.LOSES
        else -> CoachVerdict.CLOSE
    }
    return CoachPlan(i, mv.name, d.hitsMax, back.uses, first, verdict, accuracy)
}

/** The most hits the coach plans for. */
const val COACH_MAX_HITS = 6
