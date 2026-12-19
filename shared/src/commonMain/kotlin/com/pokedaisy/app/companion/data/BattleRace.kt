package com.pokedaisy.app.companion.data

/*
 * The race behind the coach's line and the switch-in pick, played turn by turn: each side uses its one move every turn
 * (yours the coach's, the foe's its best in a race, [raceThreat]) in speed order, with what the moves do past the hit
 * counted as the game does it: a charging turn, a turn's rest after, recoil, draining, the user's stats dropping, power
 * growing, Revenge doubling after a hit, Focus Punch failing after one, a move that faints its user. Played twice: the
 * worst case for you (your lowest rolls, its highest; a speed tie goes its way) and the best (the other way round).
 */

/** How the race ends: whether you win it, and with how much to spare (your HP left, or the foe's when you lose, as
 *  shares of the full HP: [margin] > 0 a win). */
internal class RaceEnd(val win: Boolean, val margin: Int)

private class Racer(var mon: MonView, val move: MoveView, val fx: MoveEffect?) {
    var uses = 0
    var charged = false
    var resting = false
    var hitThisTurn = false
    var pending: Long = -1
    var pendingIn = 0
}

/** The most turns a race is played for: past it, it's a draw (no win for you). */
private const val RACE_TURNS = 30

/**
 * [you] using [yourMove] against [foe] using [foeMove], [youFirst] when your move goes first (null: a speed tie, decided
 * against you in the [worst] case). [freeHit]: the foe hits once before you act (you're switching in).
 */
internal fun race(you: MonView, yourMove: MoveView, foe: MonView, foeMove: MoveView, youFirst: Boolean?, worst: Boolean, freeHit: Boolean = false): RaceEnd? {
    if (you.hp <= 0 || foe.hp <= 0 || you.maxHp <= 0 || foe.maxHp <= 0) return null
    val a = Racer(you, yourMove, moveEffect(yourMove))
    val b = Racer(foe, foeMove, moveEffect(foeMove))
    // Your rolls low and its high in the worst case.
    fun act(attacker: Racer, defender: Racer, low: Boolean, second: Boolean) {
        if (attacker.mon.hp <= 0 || defender.mon.hp <= 0) return
        val fx = attacker.fx
        if (attacker.resting) { attacker.resting = false; return }
        if ((fx?.charge ?: 0) > 0 && !attacker.charged) { attacker.charged = true; return }
        attacker.charged = false
        attacker.uses++
        // Future Sight: the damage lands two turns on (one waiting at a time).
        if (fx?.delayed == true) {
            if (attacker.pending < 0) {
                val d = useDamage(attacker.mon, defender.mon, attacker.move, fx, attacker.uses) ?: return
                attacker.pending = if (low) d.min else d.max
                attacker.pendingIn = 2
            }
            return
        }
        val d = useDamage(attacker.mon, defender.mon, attacker.move, fx, attacker.uses) ?: return
        var dmg = if (low) d.min else d.max
        if (fx?.condition == MoveCondition.NOT_HIT_FIRST && attacker.hitThisTurn) dmg = 0
        if (fx?.power == PowerRule.REVENGE && attacker.hitThisTurn) dmg *= 2
        if (fx?.power == PowerRule.PAYBACK && second) dmg *= 2
        val dealt = dmg.coerceAtMost(defender.mon.hp.toLong())
        defender.mon = defender.mon.copy(hp = (defender.mon.hp - dealt).toInt())
        if (dealt > 0) defender.hitThisTurn = true
        var hp = attacker.mon.hp.toLong()
        if (fx?.selfFaint == true) hp = 0
        fx?.recoilDiv?.takeIf { it > 0 && dealt > 0 }?.let { hp -= (dealt / it).coerceAtLeast(1) }
        if (fx?.drains == true && dealt > 0) hp = (hp + (dealt / 2).coerceAtLeast(1)).coerceAtMost(attacker.mon.maxHp.toLong())
        attacker.mon = afterUse(attacker.mon.copy(hp = hp.coerceAtLeast(0).toInt()), fx)
        if ((fx?.recharge ?: 0) > 0 && defender.mon.hp > 0) attacker.resting = true
    }
    fun landPending(r: Racer, target: Racer) {
        if (r.pending < 0) return
        if (--r.pendingIn > 0) return
        val dealt = r.pending.coerceAtMost(target.mon.hp.toLong())
        target.mon = target.mon.copy(hp = (target.mon.hp - dealt).toInt())
        r.pending = -1
    }
    val first = youFirst ?: !worst
    if (freeHit) act(b, a, low = !worst, second = false)
    for (turn in 1..RACE_TURNS) {
        a.hitThisTurn = false; b.hitThisTurn = false
        if (a.mon.hp <= 0 || b.mon.hp <= 0) break
        if (first) { act(a, b, low = worst, second = false); act(b, a, low = !worst, second = true) }
        else { act(b, a, low = !worst, second = false); act(a, b, low = worst, second = true) }
        landPending(a, b); landPending(b, a)
        if (a.mon.hp <= 0 || b.mon.hp <= 0) break
    }
    // Both down (recoil, a move that faints its user): no win.
    val win = b.mon.hp <= 0 && a.mon.hp > 0
    val margin = if (win) a.mon.hp * 100 / you.maxHp else -(b.mon.hp * 100 / foe.maxHp).coerceAtLeast(1)
    return RaceEnd(win, margin)
}
