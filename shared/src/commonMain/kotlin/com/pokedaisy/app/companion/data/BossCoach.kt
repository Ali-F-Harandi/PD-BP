package com.pokedaisy.app.companion.data

import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/**
 * GUIDE > NEXT BOSS's coach: the next boss's team against the save's Pokémon (the party, then the PC's), which six to
 * bring and why, and what to watch for. The website's COACH (the cloud repo's `src/lib/cloud/coach.js`) in Kotlin: the
 * same rules, so the two give the same picks; keep them in step. Pure: [Facts] answers the matchups, the GUIDE screen
 * builds the [Mon]s from the game's own tables ([BossCoachInput]).
 *
 * The damage is the games' own formula (Gen 3 to 5) without critical hits, items, abilities or weather: "about". A boss's
 * stats are worked out from its level (middle IVs, no EVs); the save's own are read.
 */
object BossCoach {
    const val STATUS = 0
    const val PHYSICAL = 1
    const val SPECIAL = 2

    /** A move as the coach takes it: its type, power, kind ([STATUS] / [PHYSICAL] / [SPECIAL]) and accuracy (null: sure). */
    data class Move(val name: String, val type: Int, val power: Int, val category: Int, val accuracy: Int? = null)

    /**
     * A Pokémon: its stats in the game's order (HP, Attack, Defense, Speed, Sp. Atk, Sp. Def), null when not known.
     * [box]: where it is, -1 = the party, else the PC box's index.
     */
    data class Mon(
        val name: String, val species: Int, val level: Int, val types: List<Int>, val stats: List<Int>?,
        val hp: Int, val maxHp: Int, val moves: List<Move>, val box: Int = -1, val status: String = "",
    )

    /** What the coach asks of the game: one move's matchup against a defender's types, in percent (100 = 1x). */
    fun interface Facts {
        fun vs(move: Move, defTypes: List<Int>): Int
    }

    /** One move from one Pokémon at another: its matchup, the share of the defender's HP it takes (lowest and highest
     *  roll) and the hits to a KO from full HP ([hitsBest] at the highest rolls; 0 = it can't hurt it). */
    data class Hit(val move: String, val mult: Int, val minPct: Double, val maxPct: Double, val hitsBest: Int, val hitsWorst: Int)

    /** The stats a trainer's Pokémon has at [level] (the games' formula): IVs a guess (the middle), no EVs. [base] in the
     *  game's order. */
    fun estimateStats(base: List<Int>?, level: Int, iv: Int = 15): List<Int>? {
        if (base == null || base.size != 6) return null
        return base.mapIndexed { i, b ->
            if (i == 0) (2 * b + iv) * level / 100 + level + 10 else (2 * b + iv) * level / 100 + 5
        }
    }

    fun damage(att: Mon, def: Mon, move: Move, facts: Facts): Hit? {
        val a = att.stats ?: return null
        val d = def.stats ?: return null
        if (move.power <= 1 || move.category == STATUS) return null
        val atk = if (move.category == PHYSICAL) a[1] else a[4]
        val dfn = if (move.category == PHYSICAL) d[2] else d[5]
        val mult = if (def.types.isEmpty()) 100 else facts.vs(move, def.types)
        val stab = move.type in att.types
        val base = ((2 * att.level / 5 + 2) * move.power * atk / max(1, dfn)) / 50 + 2
        val withStab = if (stab) base * 3 / 2 else base
        val hi = if (mult == 0) 0 else max(1, withStab * mult / 100)
        val lo = if (mult == 0) 0 else max(1, hi * 85 / 100)
        val hp = max(1, def.maxHp)
        return Hit(
            move.name, mult, lo * 100.0 / hp, hi * 100.0 / hp,
            if (hi <= 0) 0 else ceil(hp.toDouble() / hi).toInt(), if (hi <= 0) 0 else ceil(hp.toDouble() / lo).toInt(),
        )
    }

    /** [att]'s best move at [def]: the most damage at the highest roll, accuracy counted; null when none hurts. */
    fun bestMove(att: Mon, def: Mon, facts: Facts): Hit? {
        var best: Hit? = null
        var bestScore = -1.0
        for (m in att.moves) {
            val r = damage(att, def, m, facts) ?: continue
            val score = r.maxPct * ((m.accuracy ?: 100) / 100.0)
            if (best == null || score > bestScore) { best = r; bestScore = score }
        }
        return best
    }

    /** One pair: your best move at them, theirs at you, and who's faster (1 you, -1 them, 0 a tie, null not known). */
    data class Cell(val you: Hit?, val them: Hit?, val faster: Int?)

    fun matchups(yours: List<Mon>, theirs: List<Mon>, facts: Facts): List<List<Cell>> = yours.map { y ->
        theirs.map { t ->
            val ys = y.stats
            val ts = t.stats
            Cell(
                bestMove(y, t, facts),
                if (t.moves.isEmpty()) null else bestMove(t, y, facts),
                if (ys == null || ts == null) null else ys[3].compareTo(ts[3]).coerceIn(-1, 1),
            )
        }
    }

    /** How well a Pokémon does against a foe, 0 (nothing) to about 1.2: the share of their HP its best hit takes (its
     *  lowest roll), more for going first, less for what their best hit takes of it. */
    fun value(c: Cell): Double {
        val off = min(1.0, (c.you?.minPct ?: 0.0) / 100)
        val def = min(1.0, (c.them?.maxPct ?: 0.0) / 100)
        val fast = when (c.faster) { 1 -> 0.15; -1 -> -0.05; else -> 0.0 }
        return off + (if (off > 0) fast else 0.0) - 0.5 * def
    }

    /** A pick: the Pokémon, the foes (by index) it does well against, and its best hit at the first of them. */
    data class Pick(val mon: Mon, val answers: List<Int>, val best: Hit?)

    /**
     * The six to bring against [foes] from [candidates] (party and PC): picked one by one, each time the Pokémon that adds
     * the most to the team's answer to every foe (the best value any member has against it), ties to the higher level.
     * [cap]: only those at or under it.
     */
    fun bringThese(candidates: List<Mon>, foes: List<Mon>, facts: Facts, cap: Int? = null, size: Int = 6): List<Pick> {
        val pool = candidates.filter { it.stats != null && (cap == null || it.level <= cap) }
        if (pool.isEmpty() || foes.isEmpty()) return emptyList()
        val cells = matchups(pool, foes, facts)
        val grid = cells.map { row -> row.map(::value) }
        val best = DoubleArray(foes.size) { -1.0 }
        val used = HashSet<Int>()
        val team = ArrayList<Pick>()
        while (team.size < min(size, pool.size)) {
            var pick = -1
            var gain = Double.NEGATIVE_INFINITY
            for (i in pool.indices) {
                if (i in used) continue
                val row = grid[i]
                val g = row.indices.sumOf { j -> max(0.0, row[j] - max(0.0, best[j])) } + 0.05 * row.sum() / foes.size
                if (g > gain + 1e-9 || (kotlin.math.abs(g - gain) <= 1e-9 && pick >= 0 && pool[i].level > pool[pick].level)) { gain = g; pick = i }
            }
            if (pick < 0) break
            used += pick
            grid[pick].forEachIndexed { j, v -> if (v > best[j]) best[j] = v }
            val answers = foes.indices.filter { grid[pick][it] >= 0.5 }
            team += Pick(pool[pick], answers, answers.firstOrNull()?.let { cells[pick][it].you })
        }
        return team
    }

    /** What to watch for, most useful first. */
    sealed class Tip {
        /** Nobody in the party takes much of [foe]'s HP: [bestPct] at most (0: nothing hurts it). */
        data class NoAnswer(val foe: Mon, val bestPct: Int) : Tip()
        /** [foe]'s [move] is super effective on [hit] of the party (half of it or more). */
        data class Threat(val foe: Mon, val move: String, val hit: List<Mon>) : Tip()
        /** The party is well under their top level. */
        data class Levels(val yours: Int, val theirs: Int) : Tip()
        /** Some of the party is hurt or has a status. */
        data class Hurt(val who: List<Mon>) : Tip()
        /** Picks from the PC that answer the team better than the party does. */
        data class FromPc(val who: List<Mon>) : Tip()
    }

    fun tips(party: List<Mon>, pc: List<Mon>, foes: List<Mon>, facts: Facts): List<Tip> {
        if (party.isEmpty() || foes.isEmpty()) return emptyList()
        val out = ArrayList<Tip>()
        val grid = matchups(party, foes, facts)
        foes.indices.map { j -> j to (grid.maxOfOrNull { it[j].you?.maxPct ?: 0.0 } ?: 0.0) }
            .filter { it.second < 34 }.take(2)
            .forEach { (j, best) -> out += Tip.NoAnswer(foes[j], floor(best).toInt()) }
        val threats = LinkedHashMap<String, Tip.Threat>()
        for (f in foes) for (m in f.moves) {
            if (m.category == STATUS || m.power <= 1) continue
            val hit = party.filter { it.types.isNotEmpty() && facts.vs(m, it.types) >= 200 }
            val k = m.name.uppercase()
            if (hit.size >= 2 && hit.size * 2 >= party.size && (threats[k]?.hit?.size ?: 0) < hit.size) threats[k] = Tip.Threat(f, m.name, hit)
        }
        out += threats.values.sortedByDescending { it.hit.size }.take(2)
        val top = foes.maxOf { it.level }
        val avg = party.sumOf { it.level } / party.size
        if (avg < top - 4) out += Tip.Levels(avg, top)
        val hurt = party.filter { it.status.isNotEmpty() || (it.maxHp > 0 && it.hp < it.maxHp) }
        if (hurt.isNotEmpty()) out += Tip.Hurt(hurt)
        if (pc.isNotEmpty()) {
            val fromPc = bringThese(party + pc, foes, facts).filter { it.mon.box >= 0 && it.answers.isNotEmpty() }.map { it.mon }
            if (fromPc.isNotEmpty()) out += Tip.FromPc(fromPc)
        }
        return out
    }
}
