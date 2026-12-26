package com.pokedaisy.app.companion.data.save

import com.pokedaisy.app.companion.i18n.tk
import com.pokedaisy.app.companion.i18n.tr

/** One Pokémon as the text that battle sites share says it. What the text leaves out is null (or empty). */
class MonSet(
    val species: String, val nickname: String? = null, val gender: Gen3Gender? = null, val item: String? = null,
    val ability: String? = null, val level: Int? = null, val shiny: Boolean? = null, val friendship: Int? = null, val nature: String? = null,
    /** Six in the games' order (HP, Attack, Defense, Speed, Sp. Atk, Sp. Def); one the line leaves out is 0 (EVs) or 31 (IVs). */
    val evs: IntArray? = null, val ivs: IntArray? = null,
    val moves: List<String> = emptyList(),
)

/**
 * Pokémon sets as text, the way Showdown and the sites around it write them: a Pokémon copied out ([write]) and one read ([parse]).
 * The Game Boy games' DVs are written as IVs twice their size and their stat experience as the EVs that give the same stats.
 */
object SetText {
    /** More text than any team has; a longer paste isn't read. */
    const val MAX_CHARS = 20_000
    private val STATS = listOf("HP" to 0, "Atk" to 1, "Def" to 2, "SpA" to 4, "SpD" to 5, "Spe" to 3)
    const val EV_FULL = 252

    fun write(mon: SaveMon, level: Int = mon.level): String {
        val g = mon.game
        val t = g.traits
        val form = SetNames.form(g, mon.species, formOf(mon))
        val species = (SetNames.species(g, mon.species) ?: "#${mon.species}") + (if (form.isEmpty()) "" else "-$form")
        return buildString {
            val nick = mon.nickname?.trim()?.takeIf { it.isNotEmpty() && !SetNames.isSpecies(g, mon.species, it) && it.none { c -> c == '\n' || c == '@' } }
            append(if (nick != null) "$nick ($species)" else species)
            if (t.gender && g.hasBothGenders(mon.species)) append(if (mon.gender == Gen3Gender.FEMALE) " (F)" else " (M)")
            if (t.heldItem && mon.heldItem != 0) SetNames.item(g, mon.heldItem)?.let { append(" @ $it") }
            append('\n')
            if (t.ability) SetNames.ability(g, mon.ability)?.let { append("Ability: $it\n") }
            append("Level: $level\n")
            if (t.shiny && mon.isShiny) append("Shiny: Yes\n")
            if (t.friendship) append("Happiness: ${mon.friendship}\n")
            append("EVs: ${stats(evsOf(mon), t.oneSpecial)}\n")
            if (t.nature) SetNames.natures.getOrNull(mon.nature)?.let { append("$it Nature\n") }
            append("IVs: ${stats(ivsOf(mon), t.oneSpecial)}\n")
            for (m in mon.moves) {
                if (m == 0) continue
                val type = if (m == SetNames.HIDDEN_POWER && SetNames.retail(g)) hiddenPower(mon)?.let { " [$it]" }.orEmpty() else ""
                append("- ${SetNames.move(g, m) ?: "#$m"}$type\n")
            }
        }
    }

    /** All six, so that pasting it back changes nothing. */
    internal fun stats(v: IntArray, oneSpecial: Boolean): String =
        STATS.filter { !(oneSpecial && it.second == 5) }.joinToString(" / ") { (name, i) -> "${v[i]} $name" }

    internal fun formOf(mon: SaveMon): Int = when (mon) {
        is Gen4BoxMon -> mon.form
        is Gen5BoxMon -> mon.form
        is Gen6BoxMon -> mon.form
        is Gen8BoxMon -> mon.form
        else -> 0
    }

    internal fun ivsOf(mon: SaveMon): IntArray = if (mon.game.traits.dvs) IntArray(6) { mon.ivs[it] * 2 } else mon.ivs

    internal fun evsOf(mon: SaveMon): IntArray = if (!mon.game.traits.dvs) mon.evs else IntArray(6) { i -> evFor(mon.evs[i]) }

    /** The EVs that raise a stat as much as this much stat experience. */
    private fun evFor(exp: Int): Int = kotlin.math.ceil(kotlin.math.sqrt(exp.toDouble())).toInt().coerceAtMost(255) / 4 * 4

    /** Hidden Power's type as this game works it out, or null in the first games. */
    fun hiddenPower(mon: SaveMon): String? {
        val iv = mon.ivs
        val n = when {
            mon.game.traits.oneSpecial -> return null
            mon.game.traits.dvs -> (iv[1] and 3) * 4 + (iv[2] and 3)
            else -> (0 until 6).sumOf { (iv[it] and 1) shl it } * 15 / 63
        }
        return SetNames.hiddenPowerTypes[n]
    }

    /** Whether ability [id]'s name in the text is the one the game's own list has: true on an English cart. */
    fun sameAbility(g: SaveGameData, id: Int): Boolean = SetNames.key(g.abilityName(id)) == SetNames.key(SetNames.ability(g, id).orEmpty())

    /** The sets in [text], in its order; empty when there are none. */
    fun parse(text: String): List<MonSet> {
        if (text.length > MAX_CHARS) return emptyList()
        val blocks = ArrayList<MutableList<String>>()
        var open = false
        for (raw in text.lines()) {
            val line = raw.trim()
            if (line.isEmpty() || line.startsWith("===")) { open = false; continue }
            if (!open) { blocks += mutableListOf<String>(); open = true }
            blocks.last() += line
        }
        return blocks.mapNotNull(::parseOne)
    }

    private fun parseOne(lines: List<String>): MonSet? {
        val head = lines.first()
        val at = head.lastIndexOf(" @ ")
        val item = if (at >= 0) head.substring(at + 3).trim().ifEmpty { null } else null
        var who = (if (at >= 0) head.substring(0, at) else head).trim()
        var gender: Gen3Gender? = null
        if (who.endsWith("(M)")) { gender = Gen3Gender.MALE; who = who.dropLast(3).trim() }
        else if (who.endsWith("(F)")) { gender = Gen3Gender.FEMALE; who = who.dropLast(3).trim() }
        var nick: String? = null
        if (who.endsWith(")")) {
            val open = who.lastIndexOf('(')
            if (open > 0) { nick = who.substring(0, open).trim().ifEmpty { null }; who = who.substring(open + 1, who.length - 1).trim() }
        }
        if (SetNames.key(who).isEmpty()) return null
        var ability: String? = null; var level: Int? = null; var shiny: Boolean? = null; var friendship: Int? = null; var nature: String? = null
        var evs: IntArray? = null; var ivs: IntArray? = null
        val moves = ArrayList<String>()
        for (line in lines.drop(1)) {
            val colon = line.indexOf(':')
            val value = if (colon >= 0) line.substring(colon + 1).trim() else ""
            when (if (colon >= 0) line.substring(0, colon).trim().lowercase() else "") {
                "ability", "trait" -> ability = value.ifEmpty { null }
                "level" -> level = value.toIntOrNull()
                "shiny" -> shiny = value.lowercase().let { if (it.startsWith("y")) true else if (it.startsWith("n")) false else null }
                "happiness", "friendship" -> friendship = value.toIntOrNull()
                "evs" -> evs = spread(value, 0) ?: return null
                "ivs" -> ivs = spread(value, 31) ?: return null
                else -> when {
                    line.startsWith("-") || line.startsWith("–") -> line.drop(1).substringBefore(" / ").trim().takeIf { SetNames.key(it).isNotEmpty() }?.let { moves += it }
                    line.lowercase().endsWith(" nature") -> nature = line.dropLast(7).trim()
                }
            }
        }
        // A line of plain words isn't a set.
        if (lines.size == 1 && item == null && gender == null) return null
        return MonSet(who, nick, gender, item, ability, level, shiny, friendship, nature, evs, ivs, moves.take(4))
    }

    private fun spread(value: String, rest: Int): IntArray? {
        val out = IntArray(6) { rest }
        for (part in value.split('/')) {
            val words = part.trim().split(' ').filter { it.isNotEmpty() }
            if (words.size < 2) return null
            val n = words[0].toIntOrNull() ?: return null
            when (SetNames.key(words.drop(1).joinToString(""))) {
                "hp" -> out[0] = n
                "atk", "attack" -> out[1] = n
                "def", "defense" -> out[2] = n
                "spe", "speed" -> out[3] = n
                "spa", "spatk" -> out[4] = n
                "spd", "spdef" -> out[5] = n
                "spc", "special" -> { out[4] = n; out[5] = n }
                else -> return null
            }
        }
        return out
    }
}

/** What pasting a set would do: a line per thing that changes, and one per thing the game wouldn't allow, with why. */
class SetPlan(val set: MonSet, val changes: List<Line>, val refused: List<Line>, val notes: List<String>) {
    class Line(val label: String, val text: String)
}

/**
 * A set pasted on a Pokémon the save already has, of the same species. Each part goes through the editor's own setters
 * ([MonSaveEditor]), so only what the game could have gets in: a level from its own up, abilities of its species, moves it can learn
 * here, items the editor offers. What the text doesn't mention stays, and so does what a refused part would have replaced.
 */
object SetPaste {
    /** What [text] would do to the Pokémon at [at], with nothing changed yet. */
    fun plan(e: MonSaveEditor, at: MonRef, text: String): SetPlan {
        val set = pick(e, at, text)
        val before = e.snapshot()
        try { return put(e, at, set) } finally { e.restore(before) }
    }

    /** Does what [plan] said. */
    fun apply(e: MonSaveEditor, at: MonRef, set: MonSet): SetPlan {
        val before = e.snapshot()
        try { return put(e, at, set) } catch (x: Throwable) { e.restore(before); throw x }
    }

    private fun pick(e: MonSaveEditor, at: MonRef, text: String): MonSet {
        val mon = e.monAt(at) ?: throw SaveEditRefused(tr("There's no Pokémon there"))
        val sets = SetText.parse(text)
        if (sets.isEmpty()) throw SaveEditRefused(tr("There's no Pokémon set in what you copied"))
        return sets.firstOrNull { fits(mon, it) } ?: throw SaveEditRefused(
            if (sets.size == 1) tr("That set is for {0}. Open that Pokémon to paste it", sets[0].species) else tr("None of those sets is for this Pokémon"),
        )
    }

    /** The set's species is [mon]'s, whatever form it names. */
    private fun fits(mon: SaveMon, set: MonSet): Boolean {
        if (SetNames.isSpecies(mon.game, mon.species, set.species)) return true
        var cut = set.species.lastIndexOf('-')
        while (cut > 0) {
            if (SetNames.isSpecies(mon.game, mon.species, set.species.substring(0, cut))) return true
            cut = set.species.lastIndexOf('-', cut - 1)
        }
        return false
    }

    private fun put(e: MonSaveEditor, at: MonRef, set: MonSet): SetPlan {
        val changes = ArrayList<SetPlan.Line>()
        val refused = ArrayList<SetPlan.Line>()
        val notes = ArrayList<String>()
        val first = e.monAt(at) ?: throw SaveEditRefused(tr("There's no Pokémon there"))
        if (first.isEgg || first.isBadEgg || first.isEmpty) throw SaveEditRefused(tr("Eggs stay as they are until they hatch."))
        val g = first.game
        val t = g.traits
        fun mon() = e.monAt(at)!!
        /** Runs one part; [why]: what to say when the game's rules refuse it without words of their own. */
        fun part(label: String, asked: String, why: String, change: () -> Unit): Boolean = try {
            change(); changes += SetPlan.Line(label, asked); true
        } catch (x: SaveEditRefused) {
            refused += SetPlan.Line(label, "$asked. ${x.message ?: why}"); false
        } catch (x: IllegalArgumentException) {
            refused += SetPlan.Line(label, "$asked. $why"); false
        }
        fun no(label: String, asked: String, why: String) { refused += SetPlan.Line(label, "$asked. $why") }
        val notHere = tr("This game doesn't have it")

        if (!SetNames.isSpecies(g, first.species, set.species)) {
            val own = SetNames.form(g, first.species, SetText.formOf(first))
            val name = SetNames.species(g, first.species).orEmpty()
            if (SetNames.key(set.species) != SetNames.key("$name-$own")) notes += tr("Its form stays as it is")
        }
        // Spaces at a name's ends don't survive the text.
        set.nickname?.takeIf { it != first.nickname?.trim() && !SetNames.isSpecies(g, first.species, it) }?.let { n ->
            when {
                !e.canWriteNames -> no(tk("NICKNAME"), n, tr("Names can't be changed in this save"))
                !e.isOwn(first) -> no(tk("NICKNAME"), n, tr("Only the trainer who caught it can rename it"))
                n.length > e.nicknameMax(at) || !e.canWrite(n) -> no(tk("NICKNAME"), n, tr("The game can't write that name"))
                else -> part(tk("NICKNAME"), n, tr("The game can't write that name")) { e.setNickname(at, n) }
            }
        }
        // The level first: what it can have learned depends on it.
        set.level?.takeIf { it != (e.data.mon(at)?.second ?: first.level) }?.let { lv ->
            part(tk("LEVEL"), "$lv", tr("It can only be from {0} to 100", e.levelAsRead(at))) { e.setLevel(at, lv) }
        }
        set.ivs?.let { iv ->
            val want = if (t.dvs) IntArray(6) { iv[it].coerceAtLeast(-1) / 2 } else iv
            // Gen 1's Special is one stat, and a Game Boy Pokémon's HP DV follows from the others.
            if (t.oneSpecial) want[5] = want[4]
            if (t.dvs) want[0] = mon().ivs[0]
            if (!want.contentEquals(mon().ivs)) {
                part(if (t.dvs) tk("DVs") else tk("IVs"), spread(want, t), tr("Each can be from 0 to {0}", t.ivMax)) { e.setIvs(at, want) }
            }
        }
        traits(e, at, set, ::part, ::no, ivsSet = set.ivs != null)
        set.evs?.let { ev ->
            val now = SetText.evsOf(mon())
            if (t.oneSpecial) { ev[5] = ev[4]; now[5] = ev[5] }
            if (!ev.contentEquals(now)) {
                // Stat experience the set doesn't change stays to the last point: many amounts are one EV number.
                val exact = mon().evs
                val want = if (t.dvs) IntArray(6) { if (ev[it] == now[it]) exact[it] else if (ev[it] >= SetText.EV_FULL) t.evMax else ev[it] * ev[it] } else ev
                val why = if (t.evTotal > 0) tr("Each can be up to {0}, all six up to {1}", t.evMax, t.evTotal) else tr("Each can be up to {0}", SetText.EV_FULL)
                if (ev.any { it !in 0..255 }) no(tk("EVs"), spread(ev, t), why)
                else part(tk("EVs"), spread(ev, t), why) { e.setEvs(at, want) }
            }
        }
        set.friendship?.takeIf { t.friendship && it != mon().friendship }?.let { f ->
            part(tk("FRIENDSHIP"), "$f", tr("Each can be from 0 to {0}", 255)) { e.setFriendship(at, f) }
        }
        set.item?.let { name ->
            val id = if (t.heldItem) SetNames.findItem(g, name) else null
            when {
                id == null -> no(tk("ITEM"), name, notHere)
                id == mon().heldItem -> Unit
                g.isMail(mon().heldItem) -> no(tk("ITEM"), name, tr("Mail stays with its letter"))
                !e.canEditItems -> no(tk("ITEM"), name, notHere)
                else -> part(tk("ITEM"), g.itemName(id) ?: name, if (e is Gen3SaveEditor) tr("It can't be given to hold") else tr("There's none in the bag")) { e.setHeldItem(at, id) }
            }
        }
        moves(e, at, set, changes, ::no, notes)
        set.moves.firstOrNull { SetNames.key(it).startsWith("hiddenpower") }?.let { m ->
            val asked = SetNames.key(m).removePrefix("hiddenpower")
            val has = SetText.hiddenPower(mon())
            if (asked.isNotEmpty() && has != null && SetNames.retail(g) && SetNames.key(has) != asked) notes += tr("Its IVs make Hidden Power another type than the set's")
        }
        return SetPlan(set, changes, refused, notes)
    }

    private fun spread(v: IntArray, t: SaveTraits): String = SetText.stats(v, t.oneSpecial)

    /** Nature, ability, gender and shininess together: in the older games one number decides all four. */
    private fun traits(e: MonSaveEditor, at: MonRef, set: MonSet, part: (String, String, String, () -> Unit) -> Boolean, no: (String, String, String) -> Unit, ivsSet: Boolean) {
        val mon = e.monAt(at)!!
        val g = mon.game
        val t = g.traits
        val none = tr("No Pokémon like that can exist")
        class Want(val label: String, val text: String, val nature: Int? = null, val shiny: Boolean? = null, val gender: Gen3Gender? = null, val ability: Int? = null)
        val wants = ArrayList<Want>()
        set.nature?.takeIf { t.nature }?.let { n ->
            val id = SetNames.findNature(n)
            if (id == null) no(tk("NATURE"), n, tr("There's no nature by that name")) else if (id != mon.nature) wants += Want(tk("NATURE"), SetNames.natures[id], nature = id)
        }
        set.ability?.takeIf { t.ability && !SetNames.isAbility(g, mon.ability, it) }?.let { a ->
            val list = g.abilities(mon)
            val i = list.indexOfFirst { SetNames.isAbility(g, it, a) }
            if (i < 0) no(tk("ABILITY"), a, tr("It can't have it here")) else wants += Want(tk("ABILITY"), g.abilityName(list[i]), ability = i)
        }
        set.gender?.takeIf { t.gender && it != mon.gender }?.let { s ->
            val name = if (s == Gen3Gender.FEMALE) tk("FEMALE") else tk("MALE")
            if (!g.hasBothGenders(mon.species)) no(tk("GENDER"), name, none) else wants += Want(tk("GENDER"), name, gender = s)
        }
        set.shiny?.takeIf { t.shiny && it != mon.isShiny }?.let { s -> wants += Want(tk("SHINY"), if (s) tk("YES") else tk("NO"), shiny = s) }
        if (wants.isEmpty()) return
        if (t.dvs && ivsSet) {
            // The set's own DVs decide these, and they're in already.
            for (w in wants) no(w.label, w.text, tr("Its DVs decide this"))
            return
        }
        fun roll(w: List<Want>) = e.reroll(
            at, nature = w.firstNotNullOfOrNull { it.nature }, shiny = w.firstNotNullOfOrNull { it.shiny },
            gender = w.firstNotNullOfOrNull { it.gender }, abilityNum = w.firstNotNullOfOrNull { it.ability },
        )
        val before = e.snapshot()
        val together = try { roll(wants); true } catch (x: SaveEditRefused) { false } catch (x: IllegalArgumentException) { false }
        if (together) wants.forEach { w -> part(w.label, w.text, none) {} }
        else {
            e.restore(before)
            wants.forEach { w -> part(w.label, w.text, none) { roll(listOf(w)) } }
        }
    }

    /** The set's moves it can have, in the set's order; a place the set leaves or can't fill keeps a move it knows. */
    private fun moves(e: MonSaveEditor, at: MonRef, set: MonSet, changes: MutableList<SetPlan.Line>, no: (String, String, String) -> Unit, notes: MutableList<String>) {
        if (set.moves.isEmpty()) return
        val mon = e.monAt(at)!!
        val g = mon.game
        val known = mon.moves.filter { it != 0 }
        val learnable = e.learnable(at)
        val take = ArrayList<Int>()
        for (text in set.moves) {
            val id = SetNames.findMove(g, if (SetNames.key(text).startsWith("hiddenpower")) "Hidden Power" else text)
            when {
                id == null -> no(tk("MOVES"), text, tr("This game doesn't have it"))
                id in take -> Unit
                id !in known && id !in learnable -> no(tk("MOVES"), g.moveName(id) ?: text, tr("It can't learn it here by this level"))
                else -> take += id
            }
        }
        for (m in known) if (take.size < maxOf(known.size, set.moves.size.coerceAtMost(4)) && m !in take) take += m
        if (take.isEmpty() || take == known) return
        try {
            e.setMoves(at, take)
        } catch (x: IllegalArgumentException) {
            no(tk("MOVES"), take.joinToString(", ") { g.moveName(it).orEmpty() }, tr("It can't learn it here by this level"))
            return
        }
        changes += SetPlan.Line(tk("MOVES"), take.joinToString(", ") { g.moveName(it) ?: "#$it" })
        for (m in known) if (m !in take && m !in learnable) notes += tr("It would forget {0}, which it can't learn again here", g.moveName(m) ?: "#$m")
    }
}
