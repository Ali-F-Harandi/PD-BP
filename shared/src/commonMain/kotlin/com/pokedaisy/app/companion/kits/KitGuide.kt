package com.pokedaisy.app.companion.kits

import com.pokedaisy.app.companion.data.Boss
import com.pokedaisy.app.companion.data.GuideEntry
import com.pokedaisy.app.companion.data.GuidePage
import com.pokedaisy.app.companion.data.GuideSection
import com.pokedaisy.app.companion.data.Have
import com.pokedaisy.app.companion.data.OwnGuide

/**
 * A kit's own GUIDE (since 1.7.2): the boss order as facts in kit.toml (`[guide]`, `[guide.boss.<name>]`: which flag a
 * boss sets and which trainer it is; the teams are read from the ROM, NEXT BOSS and LEVEL CAP follow), and the pages its
 * maker wrote, in a text file of the kit's beside it ([KitGuideText], `guide.txt`).
 */
object KitGuide {
    private const val MAX_BOSSES = 120
    private const val MAX_TEAMS = 16
    private val BOSS = Regex("""guide\.boss\.[a-z0-9_-]{1,32}""")

    /** Whether [name] is a table of the guide at [root] ("guide", or a build's "build.x.guide"). */
    fun isTable(name: String, root: String): Boolean = name == root || name.startsWith("$root.boss.") && BOSS.matches("guide" + name.removePrefix(root))

    /** The bosses and `keep` of the tables at [root], or null when the kit has none there. */
    fun read(doc: KitTomlDoc, root: String): OwnGuide? {
        val tables = doc.tables.values.filter { isTable(it.name, root) }
        if (tables.isEmpty()) return null
        val top = doc.table(root)
        top?.entries?.keys?.firstOrNull { it != "keep" }?.let { throw KitError("Line ${top.lines[it]}: `$root.$it` isn't something [$root] has (keep)") }
        val keep = when (val v = top?.entries?.get("keep")) {
            null -> false
            is KitValue.Bool -> v.value
            else -> throw KitError("Line ${top.lines["keep"]}: `$root.keep` is true or false")
        }
        val bosses = tables.filter { it.name != root }.map { boss(it) }
        // The list draws one section a team, by its title: each needs its own.
        bosses.flatMap { b -> b.variants.map { "${b.title} ${it.first}" }.ifEmpty { listOf(b.title) } }.groupBy { it }
            .entries.firstOrNull { it.value.size > 1 }?.let { throw KitError("Two bosses are called \"${it.key}\": give each its own title (RIVAL 1, RIVAL 2)") }
        if (bosses.size > MAX_BOSSES) throw KitError("A kit's guide has $MAX_BOSSES bosses at most")
        return OwnGuide(emptyList(), bosses, keep)
    }

    private fun boss(t: KitTomlTable): Boss {
        val read = HashSet<String>()
        fun where(k: String) = "Line ${t.lines[k] ?: t.line}: `${t.name}.$k`"
        fun label(k: String): String {
            read += k
            val s = (t.entries[k] as? KitValue.Str)?.value?.trim() ?: throw KitError("${where(k)} should be a string")
            if (s.isEmpty() || s.length > KitLimits.LABEL_CHARS) throw KitError("${where(k)} should be 1 to ${KitLimits.LABEL_CHARS} characters")
            return s
        }
        fun num(k: String, range: LongRange): Int? {
            read += k
            val v = t.entries[k] ?: return null
            val n = (v as? KitValue.Num)?.value ?: throw KitError("${where(k)} should be a number")
            if (n !in range) throw KitError("${where(k)} is ${range.first} to ${range.last}")
            return n.toInt()
        }
        val title = label("title")
        // LEVEL CAP takes the league as one run, by this name ([com.pokedaisy.app.companion.data.LevelCap]).
        val place = label("where").let { if (it.lowercase().replace('é', 'e') == "pokemon league") "POKéMON LEAGUE" else it }
        val flag = num("flag", 1L..0xFFFFL)
        val doneVar = num("doneVar", VARS)
        val doneAt = num("doneAt", 1L..0xFFFFL)
        if ((flag == null) == (doneVar == null)) throw KitError("Line ${t.line}: [${t.name}] is done by a flag, or by doneVar and doneAt")
        if ((doneVar == null) != (doneAt == null)) throw KitError("Line ${t.line}: [${t.name}]'s doneVar and doneAt go together")
        val level = num("level", 1L..100L)
        val trainer = num("trainer", TRAINERS)
        read += "teams"
        val teams = when (val v = t.entries["teams"]) {
            null -> emptyList()
            is KitValue.Inline -> v.entries.map { (name, id) ->
                name.replace('_', ' ') to ((id as? KitValue.Num)?.value?.takeIf { it in TRAINERS }?.toInt()
                    ?: throw KitError("${where("teams")}: $name should be a trainer's number"))
            }.also { if (it.size !in 1..MAX_TEAMS) throw KitError("${where("teams")} has 1 to $MAX_TEAMS teams") }
            else -> throw KitError("${where("teams")} is { NAME = trainer, ... }")
        }
        val trainerVar = num("trainerVar", VARS)
        read += "trainers"
        val byVar = (t.entries["trainers"] as? KitValue.Arr)?.items?.map {
            (it as? KitValue.Num)?.value?.takeIf { n -> n in TRAINERS }?.toInt() ?: throw KitError("${where("trainers")} should be trainers' numbers")
        }
        if ((trainerVar == null) != (byVar == null) || byVar?.isEmpty() == true)
            throw KitError("Line ${t.line}: [${t.name}]'s trainerVar and trainers go together (the var's 0, 1, 2... pick the team)")
        if (listOf(trainer != null, teams.isNotEmpty(), byVar != null).count { it } > 1)
            throw KitError("Line ${t.line}: [${t.name}] has one of trainer, teams, or trainerVar and trainers")
        if (trainer == null && teams.isEmpty() && byVar == null && level == null)
            throw KitError("Line ${t.line}: [${t.name}] needs its trainer's number (or a level, when the team can't be read)")
        t.entries.keys.firstOrNull { it !in read }?.let { throw KitError("${where(it)} isn't something a boss has") }
        return Boss(
            title, place, flag ?: 0, variants = teams,
            doneIf = doneVar?.let { v -> { p -> p.variable(v) >= doneAt!! } },
            level = level,
        ) { p -> trainer ?: byVar?.let { it[p.variable(trainerVar!!).coerceIn(it.indices)] } ?: 0 }
    }

    private val VARS = 0x4000L..0xFFFFL
    /** A trainer's number; past 0xFFFF one of [com.pokedaisy.app.companion.data.GuideTables.altTrainers]' (1 << 16 | number). */
    private val TRAINERS = 1L..0xFFFFFL
}

/**
 * `guide.txt`: the pages a kit's maker wrote, as plain text.
 *
 *     # WHERE IS                 a page
 *     ## KEY ITEMS               a section of it (text right under it is its note)
 *     ### The bike               an entry: its title, always shown
 *     hint: Ask in the third town.        shown after one tap
 *     areas: ROUTE 3, OAKVALE             listed on HERE there, under TO DO
 *     has: item 259                       ticked once the player has it (item, flag or caught <dex number>)
 *     The shop's owner gives it away.     the answer, shown last; a blank line starts a new one
 *
 * Text and nothing else: no pictures, links or formatting. Lines starting with `//` are the maker's own notes.
 */
object KitGuideText {
    const val PAGES = 16
    const val SECTIONS = 300
    const val ENTRIES = 2000
    const val ANSWER_CHARS = 2000
    private const val AREAS = 12
    /** The GUIDE's own pages: one of the kit's can't take their place. */
    private val OWN_PAGES = setOf("HERE", "NEXT BOSS", "ALL BOSSES", "EVOLUTIONS")
    private val FIELD = Regex("""(hint|areas|has):\s*(.*)""")
    private val HAS = Regex("""(item|flag|caught)\s+(0x[0-9A-Fa-f]{1,6}|[0-9]{1,6})""")

    private class Entry(val title: String, val line: Int) {
        var hint: String? = null
        var areas: List<String> = emptyList()
        var have: Have? = null
        val text = ArrayList<String>()
    }
    private class Section(val heading: String, val line: Int) {
        val note = ArrayList<String>()
        val entries = ArrayList<Entry>()
    }
    private class Page(val title: String) { val sections = ArrayList<Section>() }

    fun read(text: String): List<GuidePage> {
        val pages = ArrayList<Page>()
        var entries = 0
        for ((i, raw) in text.split('\n').withIndex()) {
            val n = i + 1
            fun fail(what: String): Nothing = throw KitError("${KitPackage.GUIDE} line $n: $what")
            if (raw.length > KitLimits.LINE_CHARS) fail("too long")
            val line = raw.trimEnd('\r').trim()
            if (line.any { it.isHiddenInAKit() }) fail("holds a hidden character")
            fun heading(marks: Int): String = line.drop(marks).trim().also {
                if (it.isEmpty() || it.length > KitLimits.LABEL_CHARS) fail("a heading is 1 to ${KitLimits.LABEL_CHARS} characters")
            }
            val page = pages.lastOrNull()
            val section = page?.sections?.lastOrNull()
            val entry = section?.entries?.lastOrNull()
            when {
                line.startsWith("//") -> Unit
                line.startsWith("### ") -> {
                    section ?: fail("an entry goes under a section (## ...)")
                    if (++entries > ENTRIES) fail("more than $ENTRIES entries")
                    section.entries += Entry(heading(4), n)
                }
                line.startsWith("## ") -> {
                    page ?: fail("a section goes on a page (# ...)")
                    val h = heading(3)
                    if (page.sections.any { it.heading == h }) fail("this page has a section \"$h\" already")
                    if (pages.sumOf { it.sections.size } >= SECTIONS) fail("more than $SECTIONS sections")
                    page.sections += Section(h, n)
                }
                line.startsWith("# ") -> {
                    val t = heading(2).uppercase().replace('É', 'é')
                    if (t in OWN_PAGES) fail("\"$t\" is a page the GUIDE makes itself: call yours something else")
                    if (pages.any { it.title == t }) fail("there's a page \"$t\" already")
                    if (pages.size >= PAGES) fail("more than $PAGES pages")
                    pages += Page(t)
                }
                line.startsWith("#") -> fail("a heading is #, ## or ### and a space")
                section == null -> if (line.isNotEmpty()) fail("text goes under a section (## ...)")
                entry == null -> section.note += line
                else -> {
                    val f = FIELD.matchEntire(line)?.takeIf { entry.text.all(String::isEmpty) }
                    when (f?.groupValues?.get(1)) {
                        "hint" -> entry.hint = f.groupValues[2].ifEmpty { fail("the hint is empty") }
                        "areas" -> entry.areas = f.groupValues[2].split(',').map { it.trim() }.filter { it.isNotEmpty() }.also {
                            if (it.size !in 1..AREAS) fail("1 to $AREAS areas")
                        }
                        "has" -> {
                            val m = HAS.matchEntire(f.groupValues[2].trim()) ?: fail("has: is item, flag or caught and a number")
                            val v = m.groupValues[2].let { if (it.startsWith("0x")) it.drop(2).toInt(16) else it.toInt() }
                            entry.have = when (m.groupValues[1]) { "item" -> Have.Item(v); "flag" -> Have.Flag(v); else -> Have.Caught(v) }
                        }
                        else -> entry.text += line
                    }
                }
            }
        }
        if (pages.isEmpty()) throw KitError("${KitPackage.GUIDE} has no page (# ...)")
        return pages.map { p ->
            if (p.sections.isEmpty()) throw KitError("${KitPackage.GUIDE}: the page \"${p.title}\" is empty")
            GuidePage(p.title, p.sections.map { s ->
                GuideSection(s.heading, s.entries.map { e ->
                    val answer = paragraphs(e.text)
                    if (answer.length > ANSWER_CHARS) throw KitError("${KitPackage.GUIDE} line ${e.line}: \"${e.title}\" is longer than $ANSWER_CHARS characters")
                    if (answer.isEmpty() && e.hint != null) throw KitError("${KitPackage.GUIDE} line ${e.line}: \"${e.title}\" has a hint but no answer")
                    GuideEntry(e.title, answer, e.hint, e.have, areas = e.areas)
                }, note = paragraphs(s.note).ifEmpty { null })
            })
        }
    }

    /** Lines joined as they'd read: one after another, a blank line starting a new one. */
    private fun paragraphs(lines: List<String>): String =
        lines.joinToString("\n").split(Regex("\n{2,}")).map { it.trim().replace('\n', ' ') }.filter { it.isNotEmpty() }.joinToString("\n")
}
