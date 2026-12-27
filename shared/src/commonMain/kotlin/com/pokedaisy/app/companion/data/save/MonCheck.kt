package com.pokedaisy.app.companion.data.save

import com.pokedaisy.app.companion.i18n.tr

/**
 * CHECK on a Pokémon's page: whether what its record says could be true in this game. Only what the record itself and the game's
 * own tables can settle: an [State.ODD] line is one an honest Pokémon can have too (an egg move, an event), a [State.WRONG] one the
 * game never makes. Where and how it was met isn't looked at, and [notCovered] says so on the page.
 */
object MonCheck {
    enum class State { OK, ODD, WRONG }
    class Finding(val state: State, val text: String)
    class Result(val findings: List<Finding>, val notCovered: List<String>) {
        val worst: State get() = findings.maxOfOrNull { it.state } ?: State.OK
    }

    fun check(e: MonSaveEditor, at: MonRef): Result? {
        val (mon, level) = e.data.mon(at) ?: return null
        if (mon.isEmpty) return null
        val whole = !mon.isEgg && !mon.isBadEgg
        return check(mon, level, if (whole) e.learnable(at) else null, if (whole) e.eggMoves(at) else null)
    }

    /** [learnable]: the moves it could learn here by its level, null = not looked at; [eggMoves]: what it can have hatched
     * with, null = this game's aren't known. */
    fun check(mon: SaveMon, level: Int, learnable: Set<Int>?, eggMoves: Set<Int>? = null): Result {
        val out = ArrayList<Finding>()
        fun ok(text: String) { out += Finding(State.OK, text) }
        fun odd(text: String) { out += Finding(State.ODD, text) }
        fun wrong(text: String) { out += Finding(State.WRONG, text) }
        val g = mon.game
        val t = g.traits
        if (mon.isBadEgg) {
            wrong(tr("Its data is damaged: the game shows it as a Bad Egg"))
            return Result(out, emptyList())
        }
        if (mon.isEgg) return Result(listOf(Finding(State.OK, tr("An egg is looked at once it has hatched"))), emptyList())
        if (g.speciesName(mon.species) == null) {
            wrong(tr("This game has no such Pokémon"))
            return Result(out, emptyList())
        }

        when {
            level !in 1..100 || mon.exp > g.expForLevel(mon.species, 100) -> wrong(tr("It has more experience than level 100 needs"))
            // A hack whose growth rates changed since the save was made reads its experience as another level.
            t.met && mon.metLevel > level -> tr("It was met at level {0}, above the level it has", mon.metLevel).let { if (SetNames.retail(g)) wrong(it) else odd(it) }
            else -> ok(tr("Its level and experience go together"))
        }

        val ivs = mon.ivs
        val evs = mon.evs
        val statsOk = ivs.all { it in 0..t.ivMax } && evs.all { it in 0..t.evMax } && (t.evTotal == 0 || evs.sum() <= t.evTotal)
        when {
            !statsOk && t.evTotal > 0 -> wrong(tr("Its EVs are over the limit: {0} in a stat, {1} in all", t.evMax, t.evTotal))
            !statsOk -> wrong(tr("Its DVs or stat experience are over the limit"))
            t.dvs -> ok(tr("Its DVs and stat experience are within the limits"))
            else -> ok(tr("Its IVs and EVs are within the limits"))
        }

        if (t.nature && mon.nature !in 0..24) wrong(tr("There's no such nature"))
        if (t.gender) gender(mon, ::ok, ::wrong)
        if (t.ability) ability(mon, ::ok, ::odd, ::wrong)
        val rolled = personality(mon)
        if (rolled == true) ok(tr("Its nature and IVs come from one roll, the way this game makes wild Pokémon"))
        if (rolled == false) odd(tr("Its nature and IVs don't come from one roll, as a wild one's do here. Eggs, some events and a change in an editor give this too"))
        if (needsFateful(mon)) odd(tr("It lacks the mark its event gives, so it won't obey"))

        moves(mon, learnable, eggMoves, ::ok, ::odd, ::wrong)

        if (t.heldItem && mon.heldItem != 0 && g.itemName(mon.heldItem) == null) wrong(tr("It holds an item this game doesn't have"))
        return Result(out, notCovered(mon, rolled != null))
    }

    private fun notCovered(mon: SaveMon, rolled: Boolean): List<String> = buildList {
        add(tr("Where and how it was met: whether that place has it, at that level, in that ball"))
        add(tr("Whether it evolved below the level it needs, and its ribbons, dates and trainer"))
        if (!rolled && mon.game.traits.nature) add(tr("Whether its nature and IVs come from one roll"))
        if (!SetNames.retail(mon.game)) add(tr("What this ROM hack changed that its ROM doesn't list"))
        add(tr("Online services have checks of their own: passing here doesn't mean passing theirs"))
    }

    /** Azurill's line: more females than what it grows into, so one can keep a gender its number doesn't give. */
    private val AZURILL_LINE = setOf(183, 184, 298)

    private fun gender(mon: SaveMon, ok: (String) -> Unit, wrong: (String) -> Unit) {
        val g = mon.game
        val fixed = when (g.genderRatio(mon.species)) {
            0 -> Gen3Gender.MALE
            254 -> Gen3Gender.FEMALE
            255 -> Gen3Gender.GENDERLESS
            else -> null
        }
        val byNumber = when {
            fixed != null -> fixed
            // The Game Boy games and Gen 3 keep no gender of their own to disagree with.
            mon !is Gen4BoxMon && mon !is Gen5BoxMon || g.nationalDex(mon.species) in AZURILL_LINE -> null
            else -> if ((mon.personality and 0xFF) < g.genderRatio(mon.species)) Gen3Gender.FEMALE else Gen3Gender.MALE
        }
        when {
            fixed == null && mon.gender == Gen3Gender.GENDERLESS || fixed != null && mon.gender != fixed -> wrong(tr("Its species can't have that gender"))
            byNumber != null && mon.gender != byNumber -> wrong(tr("Its gender isn't the one its personality gives"))
            else -> ok(tr("Its species can have that gender"))
        }
    }

    private fun ability(mon: SaveMon, ok: (String) -> Unit, odd: (String) -> Unit, wrong: (String) -> Unit) {
        val g = mon.game
        val name = g.abilityName(mon.ability).ifBlank { "#${mon.ability}" }
        val hidden = when (mon) {
            is Gen5BoxMon -> mon.hiddenAbility && (g as? Gen5GameData)?.hiddenAbility(mon.species) == mon.ability
            is Gen6BoxMon -> mon.hiddenAbility && (g as? Gen6GameData)?.hiddenAbility(mon.species, mon.form) == mon.ability
            else -> false
        }
        when {
            hidden || mon.ability in g.abilities(mon) -> ok(tr("Its species can have that ability"))
            // A form's own ability, or a hack's third one, isn't in the list the check has.
            !SetNames.retail(g) || SetText.formOf(mon) != 0 -> odd(tr("{0} isn't one of its species' two abilities. A form or a hidden ability can explain it", name))
            cameFromElsewhere(mon) -> odd(tr("Its species can't have {0} in this game. One from an older game can", name))
            else -> wrong(tr("Its species can't have {0}", name))
        }
    }

    /**
     * Its moves' PP and its species' abilities may be another game's: one brought from an older game keeps what it had there, and a ROM
     * hack's save may have been made by another version of the hack.
     */
    private fun cameFromElsewhere(mon: SaveMon): Boolean = !SetNames.retail(mon.game) || when (mon) {
        is Gen4BoxMon -> mon.originGame !in 7..12
        is Gen5BoxMon -> mon.metGameLabel !in setOf("WHITE", "BLACK", "WHITE 2", "BLACK 2")
        is Gen6BoxMon -> mon.version !in (if ((mon.game as? Gen6GameData)?.layout?.gen7 == true) 30..33 else 24..27)
        else -> false
    }

    private fun needsFateful(mon: SaveMon): Boolean =
        mon is Gen3BoxMon && SetNames.retail(mon.game) && mon.game.nationalDex(mon.species) in setOf(151, 386) && !mon.fatefulEncounter

    private fun moves(mon: SaveMon, learnable: Set<Int>?, eggMoves: Set<Int>?, ok: (String) -> Unit, odd: (String) -> Unit, wrong: (String) -> Unit) {
        val g = mon.game
        val moves = mon.moves.filter { it != 0 }
        var fine = true
        if (moves.isEmpty()) { wrong(tr("It knows no moves")); fine = false }
        if (moves.toSet().size != moves.size) { wrong(tr("It knows the same move twice")); fine = false }
        for ((i, m) in mon.moves.withIndex()) {
            if (m == 0) continue
            val name = g.moveName(m)
            when {
                name == null || g.basePp(m) == 0 -> { wrong(tr("It knows a move this game doesn't have")); fine = false }
                mon.pp[i] > g.ppWithBonus(m, (mon.ppBonuses shr (i * 2)) and 3) -> {
                    // A real X save has Pokémon caught in it with 25 PP for a move its cart gives 20.
                    if (cameFromElsewhere(mon) || mon is Gen6BoxMon) odd(tr("{0} has more PP than this cart gives it. One from an older game or another version of this one can", name))
                    else wrong(tr("{0} has more PP than it can have", name))
                    fine = false
                }
                learnable != null && m !in learnable && eggMoves != null && m in eggMoves -> ok(tr("{0} is an egg move: it can have hatched with it", name))
                learnable != null && m !in learnable && eggMoves != null -> {
                    odd(tr("{0} isn't a move it learns here by its level, TM, HM or tutor, or from an egg. An event's or one from another game looks the same", name))
                    fine = false
                }
                learnable != null && m !in learnable -> {
                    odd(tr("{0} isn't a move it learns here by its level, TM, HM or tutor. An egg move, an event's or one from another game looks the same", name))
                    fine = false
                }
            }
        }
        if (fine) ok(if (learnable != null) tr("It can learn all its moves here") else tr("Its moves and their PP are fine"))
    }

    // ---- The random numbers of Gen 3 and the first DS games ----

    /**
     * Whether the personality and the IVs are neighbours in the games' random numbers (LCRNG: x * 0x41C64E6D + 0x6073, the upper half
     * used): CreateBoxMon draws the personality's two halves and then the IVs' two, with now and then one number drawn between them.
     * Null where that says nothing: a hatched one, a ROM hack, a Colosseum / XD one, and the games with other random numbers.
     */
    fun personality(mon: SaveMon): Boolean? {
        if (!SetNames.retail(mon.game) || mon.metLevel == 0) return null
        val from = when (mon) {
            is Gen3BoxMon -> mon.metGame
            is Gen4BoxMon -> mon.originGame
            else -> return null
        }
        if (from !in MADE_BY_LCRNG) return null
        val iv = mon.ivs
        val one = rolled(
            (mon.personality and 0xFFFF).toInt(), ((mon.personality shr 16) and 0xFFFF).toInt(),
            iv[0] or (iv[1] shl 5) or (iv[2] shl 10), iv[3] or (iv[4] shl 5) or (iv[5] shl 10),
        )
        // The DS games build a shiny they give on purpose bit by bit, from fifteen numbers (GenerateShinyPersonality).
        return if (!one && mon is Gen4BoxMon && from in DS_GAMES && mon.isShiny) null else one
    }

    private val MADE_BY_LCRNG = setOf(1, 2, 3, 4, 5, 7, 8, 10, 11, 12)
    private val DS_GAMES = setOf(7, 8, 10, 11, 12)

    internal fun next(seed: Int): Int = seed * 0x41C64E6D + 0x6073

    internal fun rolled(low: Int, high: Int, iv1: Int, iv2: Int): Boolean {
        // FireRed's Unown draw the upper half first.
        for ((a, b) in listOf(low to high, high to low)) for (rest in 0..0xFFFF) {
            var s = next((a shl 16) or rest)
            if (s ushr 16 != b) continue
            s = next(s); val r3 = (s ushr 16) and 0x7FFF
            s = next(s); val r4 = (s ushr 16) and 0x7FFF
            s = next(s); val r5 = (s ushr 16) and 0x7FFF
            if (r3 == iv1 && (r4 == iv2 || r5 == iv2) || r4 == iv1 && r5 == iv2) return true
        }
        return false
    }
}
