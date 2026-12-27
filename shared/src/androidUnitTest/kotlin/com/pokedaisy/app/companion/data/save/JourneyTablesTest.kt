package com.pokedaisy.app.companion.data.save

import com.pokedaisy.app.companion.data.AreaKind
import com.pokedaisy.app.companion.data.Boss
import com.pokedaisy.app.companion.data.CR_BADGE_FLAG
import com.pokedaisy.app.companion.data.G1_BADGE_FLAG
import com.pokedaisy.app.companion.data.GEN4_BADGE_FLAG
import com.pokedaisy.app.companion.data.GEN5_NATIONAL_DEX_FLAG
import com.pokedaisy.app.companion.data.GuideId
import com.pokedaisy.app.companion.data.SaveBank
import com.pokedaisy.app.companion.data.SaveProgress
import com.pokedaisy.app.companion.data.gameGuide
import com.pokedaisy.app.companion.data.mapSecData
import com.pokedaisy.app.companion.data.mapSecDataEmerald
import com.pokedaisy.app.companion.data.retailAreaThings
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * JOURNEY's lists for the computers' and consoles' save editor, `3ds/core/pd_journey_gen.c`: the bosses, the Pokémon met once and
 * the items lying around, out of the tables [SaveJourney] reads. A boss's rule is a lambda here, so it's found by trying flags
 * on it. Fails when the checked-in file is stale; write it again with
 * `UPDATE_JOURNEY=1 ./gradlew :shared:testDebugUnitTest --tests 'com.pokedaisy.app.companion.data.save.JourneyTablesTest'`.
 */
class JourneyTablesTest {
    private val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "settings.gradle.kts").isFile }
    private val out = File(root, "3ds/core/pd_journey_gen.c")

    private val flagCount = 0x1000
    private val banks = listOf(G1_BADGE_FLAG to 16, CR_BADGE_FLAG to 16, GEN4_BADGE_FLAG to 16, GEN5_NATIONAL_DEX_FLAG to 1)
    private val every = (1 until flagCount) + banks.flatMap { (first, n) -> first until first + n }

    private fun progress(flags: Collection<Int>, vars: Map<Int, Int> = emptyMap()): SaveProgress {
        fun bits(first: Int, n: Int) = ByteArray((n + 7) / 8).also { b -> for (f in flags) if (f - first in 0 until n) b[(f - first) / 8] = (b[(f - first) / 8].toInt() or (1 shl ((f - first) % 8))).toByte() }
        val v = ByteArray(0x400)
        for ((id, value) in vars) { v[(id - 0x4000) * 2] = value.toByte(); v[(id - 0x4000) * 2 + 1] = (value shr 8).toByte() }
        return SaveProgress(bits(0, flagCount), v, flagBanks = banks.map { (first, n) -> SaveBank(first, 0, n) to bits(first, n) })
    }
    // Each asked of every rule: made once.
    private val none = progress(emptyList())
    private val all = progress(every)
    private val alone = every.map { it to progress(listOf(it)) }

    /** Done when a flag of [any] is set, or all of [all], or [unless] isn't, or [variable] is under [below]. */
    private class Rule(val any: List<Int>, val all: List<Int>, val unless: Int = 0, val variable: Int = 0, val below: Int = 0) {
        fun holds(p: SaveProgress) = any.any { p.flag(it) } || (all.isNotEmpty() && all.all { p.flag(it) }) || (unless != 0 && !p.flag(unless)) ||
            (below != 0 && p.variable(variable) < below)
    }

    private fun ruleOf(b: Boss): Rule {
        if (!b.isDone(none)) {
            val any = alone.filter { b.isDone(it.second) }.map { it.first }
            if (any.isNotEmpty()) return Rule(any, emptyList())
            assertTrue(b.isDone(all), "${b.title}: no flags make it done")
            return Rule(emptyList(), every.filter { !b.isDone(progress(every - it)) })
        }
        // Done until its rematch is on.
        val unless = alone.filter { !b.isDone(it.second) }.map { it.first }
        if (unless.isNotEmpty()) {
            val on = unless.single()
            return Rule(every.filter { it != on && b.isDone(progress(listOf(on, it))) }, emptyList(), unless = on)
        }
        val v = (0x4000 until 0x4200).single { !b.isDone(progress(emptyList(), mapOf(it to 0xFF))) }
        val below = (1..0xFF).first { !b.isDone(progress(emptyList(), mapOf(v to it))) }
        return Rule(every.filter { b.isDone(progress(listOf(it), mapOf(v to 0xFF))) }, emptyList(), variable = v, below = below)
    }

    /** The C menus' font has the straight apostrophe alone. */
    private fun c(s: String) = "\"" + s.replace("’", "'").replace("\\", "\\\\").replace("\"", "\\\"") + "\""

    private fun bosses(o: StringBuilder, name: String, guide: GuideId) {
        val list = gameGuide(guide, randomized = false)!!.bosses
        val rules = list.map(::ruleOf)
        val random = java.util.Random(5)
        for ((b, r) in list.zip(rules)) repeat(40) {
            val used = r.any + r.all + listOfNotNull(r.unless.takeIf { it != 0 })
            val p = progress(used.filter { random.nextBoolean() }, if (r.variable != 0) mapOf(r.variable to random.nextInt(12)) else emptyMap())
            assertEquals(b.isDone(p), r.holds(p), "$guide ${b.title}")
        }
        fun flags(l: List<Int>) = if (l.isEmpty()) "NULL" else l.joinToString(", ", "(const uint32_t[]) { ", ", 0 }") { "0x%X".format(it) }
        o.append("static const struct pd_journey_boss BOSSES_$name[] = {\n")
        for ((b, r) in list.zip(rules)) o.append(
            "    { ${c(b.title)}, ${c(b.where)}, ${flags(r.any)}, ${flags(r.all)}, 0x%X, 0x%X, %d, %b },\n".format(r.unless, r.variable, r.below, b.where in LEAGUE))
        o.append("};\n")
    }

    /** What the scripts ask about left out, and in the GBA games the key items and HMs; the DS carts file those themselves. */
    private fun items(o: StringBuilder, name: String, guide: GuideId, rules: Gen3Rules?, place: (Int) -> String?) {
        o.append("static const struct pd_journey_item ITEMS_$name[] = {\n")
        retailAreaThings(guide).flatMap { (sec, things) -> things.map { sec to it } }
            .filter { (_, t) -> (t.kind == AreaKind.ITEM || t.kind == AreaKind.HIDDEN) && t.flag > 0 && t.flag !in ASKED_ABOUT[guide].orEmpty() }
            .filter { (_, t) -> rules == null || !(rules.isHm(t.id) || rules.pocketOf(t.id).let { it == null || it == BagPocket.KEY }) }
            .distinctBy { it.second.flag }
            .forEach { (sec, t) -> o.append("    { ${c(place(sec) ?: "?")}, ${c(t.where)}, 0x%X, %d, %d, %b },\n".format(t.flag, t.id, t.qty, t.kind == AreaKind.HIDDEN)) }
        o.append("};\n")
    }

    private fun once(o: StringBuilder, layout: String) {
        o.append("static const struct pd_journey_once ONCE_${layout.uppercase()}[] = {\n")
        for (id in OneTime.entries) {
            val f = id.flags(layout) ?: continue
            var flag = 0
            var variable = 0
            var value = 0
            if (!f.needs(none)) {
                flag = alone.firstOrNull { f.needs(it.second) }?.first ?: 0
                if (flag == 0) (0x4000 until 0x4200).firstNotNullOf { v -> (1..15).firstOrNull { f.needs(progress(emptyList(), mapOf(v to it))) }?.let { v to it } }.let { variable = it.first; value = it.second }
            }
            o.append("    { %d, %d, %d, %d, %d, %d, %b, 0x%X, 0x%X, %d }, // %s\n".format(id.gen3, id.nationalId, id.other, f.caught, f.gone, f.fought, f.again, flag, variable, value, id.name))
        }
        o.append("};\n")
    }

    private fun table(): String {
        val o = StringBuilder("// Generated by shared's JourneyTablesTest from the app's own lists (UPDATE_JOURNEY=1) - do not hand-edit.\n#include \"pd_journey.h\"\n\n#include <stddef.h>\n\n")
        class Game(val name: String, val guide: GuideId, val once: String?, val items: Boolean)
        val games = listOf(
            Game("RUBY", GuideId.RUBY, null, true), Game("EMERALD", GuideId.EMERALD, "emerald", true), Game("FIRERED", GuideId.FIRERED, "frlg", true),
            Game("PLATINUM", GuideId.PLATINUM, null, true), Game("HEARTGOLD", GuideId.HEARTGOLD, "johto", true),
            Game("BLACK", GuideId.BLACK, null, false), Game("WHITE", GuideId.WHITE, null, false), Game("BLACK2", GuideId.BLACK2, null, false),
            Game("RED", GuideId.RED, null, false), Game("YELLOW", GuideId.YELLOW, null, false), Game("GOLD", GuideId.GOLD, null, false), Game("CRYSTAL", GuideId.CRYSTAL, null, false),
        )
        for (g in games) bosses(o, g.name, g.guide)
        items(o, "RUBY", GuideId.RUBY, Gen3SaveFormat.RUBY_SAPPHIRE.rules) { mapSecDataEmerald[it]?.name }
        items(o, "EMERALD", GuideId.EMERALD, Gen3SaveFormat.EMERALD.rules) { mapSecDataEmerald[it]?.name }
        items(o, "FIRERED", GuideId.FIRERED, Gen3SaveFormat.FIRERED_LEAFGREEN.rules) { mapSecData[it]?.name }
        items(o, "PLATINUM", GuideId.PLATINUM, null) { PT_PLACES[it] }
        items(o, "HEARTGOLD", GuideId.HEARTGOLD, null) { HG_PLACES[it] }
        for (l in listOf("emerald", "frlg", "johto")) once(o, l)
        fun part(name: String?, kind: String) = if (name == null) "NULL, 0" else "$kind$name, sizeof $kind$name / sizeof *$kind$name"
        o.append("\nconst struct pd_journey_tables pd_journey_tables[PD_JOURNEYS] = {\n")
        for (g in games) o.append("    [PD_JOURNEY_${g.name}] = { ${part(g.name, "BOSSES_")}, ${part(g.name.takeIf { g.items }, "ITEMS_")}, ${part(g.once?.uppercase(), "ONCE_")} },\n")
        return o.append("};\n").toString()
    }

    @Test fun theComputersListsAreTheApps() {
        val now = table()
        if (System.getenv("UPDATE_JOURNEY") != null) out.writeText(now)
        assertTrue(out.isFile && out.readText() == now, "3ds/core/pd_journey_gen.c is stale: run this test with UPDATE_JOURNEY=1")
    }
}
