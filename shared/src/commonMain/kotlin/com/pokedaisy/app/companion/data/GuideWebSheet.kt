package com.pokedaisy.app.companion.data

import com.pokedaisy.app.companion.data.save.Gen3WebSheet

/**
 * The GUIDE as one JSON sheet, for the website's GUIDE tab (CLOUD SYNC, cloud.pokedaisy.com): the bosses in the game's
 * order with their teams, every area's wild Pokémon by method and time, what lies around each area, and the hand-written
 * pages. Built while the game runs, from what the companion's GUIDE reads ([gameGuide], [GuideRomSource], the guide's
 * [GuideWorld], [allAreaThings]): game data from the player's own ROM, names as the game prints them, never art. The
 * cloud keeps one copy per sheet, readable only by accounts that sent it (the cloud repo's functions/art.js), and the
 * website's `src/lib/cloud/guide.js` reads it: keep the two in step ([VERSION]).
 *
 * What the save has done (bosses beaten, where the player is) isn't in it: [progress] is a small block of its own,
 * written beside the sheet's name, so a sheet stays the same bytes for every save of the game.
 */
object GuideWebSheet {
    /** Bumped when the sheet changes shape: devices send theirs again. 2: the COACH's facts (species' types and base
     * stats, the game's moves and type chart). */
    const val VERSION = 2

    /** Rows at most, so a sheet stays small (the cloud's cap is 512 KB gzipped). */
    private const val MAX_AREAS = 600
    private const val MAX_BOSSES = 300

    private val METHODS = listOf("grass", "surf", "rockSmash", "oldRod", "goodRod", "superRod", "headbutt", "headbuttRare", "sand", "dive")
    private val TIMES = listOf("MORNING", "DAY", "EVENING", "NIGHT")

    /** What [build] reads: the snapshot's game, its guide's tables and the save's progress, and the Pokédex for numbers. */
    class Source(val game: GameKind?, val live: GuideTables?, val progress: SaveProgress, val mapGroup: Int, val dex: PokedexTables?) {
        val id: GuideId? = guideId(game, live)
        val guide: GameGuide? = gameGuide(id)
        val bosses: List<Boss> = guide?.let { it.bossesFor?.invoke(mapGroup) ?: it.bosses }.orEmpty()
        val world: GuideWorld? = guide?.world
        /** Whether there's anything to send: a guide with live tables or a world, or area data. */
        val usable: Boolean get() = id != null && (guide != null || live != null)

        fun party(trainer: Int): List<TrainerMon>? = world?.party(trainer, progress) ?: live?.let { GuideRomSource.party(it, trainer) }

        companion object {
            fun of(snap: SnapshotView): Source? {
                val p = snap.progress ?: return null
                return Source(snap.game, snap.guideTables, p, snap.mapGroup, snap.pokedex?.tables).takeIf { it.usable }
            }
        }
    }

    /**
     * Which sheet [s] makes, without reading the ROM: the guide, the save's teams and the randomizer's seed. The same
     * key, the same sheet: the app builds again only when it moves (a starter picked, a difficulty set).
     */
    fun key(s: Source): String = buildString {
        append(VERSION).append(':').append(s.id).append(':').append(s.live?.hashCode() ?: 0).append(':').append(GuideRandomizer.wildSeed)
        for (b in s.bosses.take(MAX_BOSSES)) { append('|'); b.teams(s.progress).forEach { append(it.second).append(',') } }
    }

    /** The save's place in the guide: bosses beaten (by index), the next one, the area the player is in. */
    data class Progress(val beaten: List<Int>, val next: Int?, val here: Int?) {
        fun toMap(): Map<String, Any?> = buildMap {
            put("beaten", beaten); put("next", next); put("here", here)
        }
    }

    fun progress(s: Source, snap: SnapshotView): Progress {
        val bosses = s.bosses.take(MAX_BOSSES)
        val beaten = bosses.indices.filter { runCatching { bosses[it].isDone(s.progress) }.getOrDefault(false) }
        val next = bosses.indices.firstOrNull { it !in beaten }
        val here = areaSection(snap.game, snap.mapNum, snap.regionMapSectionId).takeIf { it >= 0 }
        return Progress(beaten, next, here)
    }

    /** [s]'s sheet as JSON. Reads the ROM's tables: off the UI and emulator threads. */
    fun build(s: Source, title: String? = null): String {
        val names = Names()
        val bosses = s.bosses.take(MAX_BOSSES)
        val areas = areas(s)
        val things = s.id?.let { runCatching { allAreaThings(it) }.getOrDefault(emptyMap()) }.orEmpty()
        val o = Gen3WebSheet.Json()
        o.obj {
            field("v", VERSION)
            title?.let { field("title", it.take(80)) }
            field("guide", s.id?.name)
            field("verified", s.guide?.verified ?: false)
            key("bosses"); arr {
                for (b in bosses) obj {
                    field("title", b.title.take(60)); field("where", b.where.take(60)); field("flag", b.done)
                    key("teams"); arr {
                        for ((label, trainer) in runCatching { b.teams(s.progress) }.getOrDefault(emptyList())) obj {
                            field("label", label?.take(40))
                            key("mons"); arr {
                                for (m in runCatching { s.party(trainer) }.getOrNull().orEmpty().take(6)) obj {
                                    field("s", names.species(m.species)); field("lv", m.level)
                                    if (m.heldItem > 0) field("item", names.item(m.heldItem))
                                    key("moves"); arr { for (mv in m.moves.filter { it > 0 }.take(4)) value(names.move(mv)) }
                                }
                            }
                        }
                    }
                }
            }
            key("areas"); arr {
                val ids = (areas.keys + things.keys).distinct().take(MAX_AREAS)
                for (sec in ids) obj {
                    field("id", sec); field("name", areaName(s.game, sec).take(60))
                    val wild = areas[sec].orEmpty()
                    if (wild.isNotEmpty()) { key("wild"); arr {
                        for (r in wild) obj {
                            field("m", r.method); field("s", names.species(r.species)); field("min", r.min); field("max", r.max); field("pct", r.pct)
                            r.time?.let { field("time", it) }
                        }
                    } }
                    val here = things[sec].orEmpty()
                    if (here.isNotEmpty()) { key("things"); arr {
                        for (t in here.take(120)) obj {
                            field("k", t.kind.name)
                            when (t.kind) {
                                AreaKind.MON, AreaKind.EGG, AreaKind.TRADE -> field("s", names.species(t.id))
                                else -> field("item", names.item(t.id))
                            }
                            if (t.kind == AreaKind.TRADE && t.wants > 0) field("wants", names.species(t.wants))
                            if (t.qty > 1) field("qty", t.qty)
                            if (t.flag != 0) field("flag", t.flag)
                            if (t.where.isNotEmpty()) field("where", t.where.take(60))
                        }
                    } }
                }
            }
            key("notes"); arr {
                for (p in s.guide?.pages.orEmpty()) obj {
                    field("title", p.title.take(60))
                    key("sections"); arr {
                        for (sec in p.sections) obj {
                            field("heading", sec.heading.take(80)); sec.note?.let { field("note", it.take(200)) }
                            key("entries"); arr {
                                for (e in sec.entries) obj {
                                    field("title", e.title.take(120)); field("answer", e.answer.take(800))
                                    e.hint?.let { field("hint", it.take(400)) }
                                    if (e.areas.isNotEmpty()) { key("areas"); arr { e.areas.take(8).forEach { value(it.take(60)) } } }
                                }
                            }
                        }
                    }
                }
            }
            // Every species the sheet names: its id (the website's sprite sheet cell), National Pokédex number (caught marks)
            // and, where the Pokédex reads them, its types and base stats (the COACH's matchups).
            key("species"); arr {
                for ((id, name) in names.speciesSeen) arr {
                    val national = s.dex?.let { d -> runCatching { PokedexSource.nationalOf(d, id) }.getOrDefault(0) } ?: 0
                    value(id); value(name); value(national)
                    val e = s.dex?.takeIf { national > 0 }?.let { d -> runCatching { PokedexSource.entry(d, national) }.getOrNull() }
                    if (e != null && e.baseStats.size == 6) {
                        arr { value(e.type1); if (e.type2 != TYPE_NONE && e.type2 != e.type1) value(e.type2) }
                        // The game's order (HP, Atk, Def, Speed, Sp. Atk, Sp. Def), as the website's save readers keep them.
                        arr { for (i in GAME_STAT_ORDER) value(e.baseStats[i]) }
                    }
                }
            }
            coachFacts(this)
        }
        return o.toString()
    }

    /** [DexEntry.baseStats] (HP, Atk, Def, Sp. Atk, Sp. Def, Speed) in the game's order. */
    private val GAME_STAT_ORDER = intArrayOf(0, 1, 2, 5, 3, 4)

    /**
     * The running game's moves and type chart, for the website's COACH and damage calculator: the bosses' moves are
     * written by name, and a ROM hack's moves, types and chart are its own. `moves`: [id, name, type, power, category
     * (0 status, 1 physical, 2 special, -1 not known), accuracy (-1 not known)]; `types`: [id, name]; `chart`: [attacking,
     * defending, percent] for every matchup that isn't 1x.
     */
    private fun coachFacts(o: Gen3WebSheet.Json) {
        // Worked out first, written after: a failure leaves the sheet without them, never half a list.
        val facts = runCatching {
            val moves = activeMoveData.entries.filter { it.key > 0 }.sortedBy { it.key }.take(MAX_MOVES).map { (id, m) ->
                val name = lookupMove(id).name
                val kind = runCatching { moveKind(MoveView(name, typeName(m.type), 0, m.power, id = id)) }.getOrNull()
                val cat = when (kind) { MoveKind.STATUS -> 0; MoveKind.PHYSICAL -> 1; MoveKind.SPECIAL -> 2; null -> -1 }
                listOf(id, name.take(24), m.type, m.power, cat, runCatching { moveStats(id)?.accuracy }.getOrNull() ?: -1)
            }
            val types = activeTypeNames.entries.filter { it.key != TYPE_NONE }.sortedBy { it.key }.take(64).map { listOf(it.key, it.value.take(16)) }
            val chart = activeTypeEffectiveness.entries.filter { it.value != 100 }.sortedBy { it.key }.take(4096)
                .map { listOf(it.key / 100, it.key % 100, it.value) }
            Triple(moves, types, chart)
        }.onFailure { Logs.w("guide sheet: coach facts", it) }.getOrNull() ?: return
        with(o) {
            for ((name, rows) in listOf("moves" to facts.first, "types" to facts.second, "chart" to facts.third)) {
                key(name); arr { for (r in rows) arr { r.forEach { value(it) } } }
            }
        }
    }

    private const val MAX_MOVES = 2048

    /** The names the sheet writes, by id: species are written as their id (the `species` list names them), moves and
     * items as the game prints them. */
    private class Names {
        val speciesSeen = LinkedHashMap<Int, String>()
        fun species(id: Int): Int { if (id > 0 && id !in speciesSeen) speciesSeen[id] = speciesName(id).take(24); return id }
        fun move(id: Int): String = lookupMove(id).name.take(24)
        fun item(id: Int): String = itemName(id).take(24)
    }

    private class Row(val method: String, val species: Int, var min: Int, var max: Int, var pct: Int, val time: String?)

    /** Area -> its wild rows, a species once per method and time (its levels and best odds over the area's maps). */
    private fun areas(s: Source): Map<Int, List<Row>> {
        val out = LinkedHashMap<Int, LinkedHashMap<Triple<String, Int, String?>, Row>>()
        fun add(sec: Int, time: String?, e: MapEncounters) {
            val rows = out.getOrPut(sec) { LinkedHashMap() }
            listOf(e.grass, e.water, e.rockSmash, e.oldRod, e.goodRod, e.superRod, e.headbutt, e.headbuttRare, e.sand, e.dive)
                .forEachIndexed { i, slots ->
                    // Slots of one species in one table add up (the games list a species in several slots).
                    slots.groupBy { it.species }.forEach { (sp, list) ->
                        if (sp <= 0) return@forEach
                        val k = Triple(METHODS[i], sp, time)
                        val pct = list.sumOf { it.percent }
                        val cur = rows[k]
                        if (cur == null) rows[k] = Row(METHODS[i], sp, list.minOf { it.minLevel }, list.maxOf { it.maxLevel }, pct, time)
                        else { cur.min = minOf(cur.min, list.minOf { it.minLevel }); cur.max = maxOf(cur.max, list.maxOf { it.maxLevel }); cur.pct = maxOf(cur.pct, pct) }
                    }
                }
        }
        val world = s.world
        val live = s.live
        runCatching {
            if (world != null) {
                for (num in world.wildMaps()) {
                    val sec = areaSection(s.game, num, -1).takeIf { it >= 0 } ?: continue
                    for ((time, e) in world.encounterSets(num)) add(sec, TIMES.getOrNull(time), e)
                }
            } else if (live != null && hasCatchSpots(live)) {
                for (key in GuideRomSource.wildMapKeys(live)) {
                    val group = key shr 8
                    val num = key and 0xFF
                    val sec = if (!MapSections.known(live)) -1 - key else MapSections.mapsec(live, group, num) ?: continue
                    val sets = GuideRomSource.encounterSets(live, group, num)
                    sets.forEachIndexed { i, e -> add(sec, if (sets.size < 2) null else setLabel(live, group, num, i), e) }
                }
            }
        }.onFailure { Logs.w("guide sheet: wild areas", it) }
        return out.mapValues { it.value.values.toList() }
    }

    private fun setLabel(t: GuideTables, group: Int, num: Int, set: Int): String = when {
        (group shl 8 or num) in t.wildSetVars -> "SET ${set + 1}"
        t.wildSetVar != null -> when (set) { t.wildSetVar.daySet -> "DAY"; t.wildSetVar.nightSet -> "NIGHT"; 0 -> "ORIGINAL"; else -> "SET ${set + 1}" }
        t.timeOfDayWild != null -> TIMES.getOrElse(set) { "SET ${set + 1}" }
        t.nightWild != null -> if (t.isNightSet(set)) "NIGHT" else "DAY"
        else -> "SET ${set + 1}"
    }

    private fun areaName(game: GameKind?, sec: Int): String =
        if (sec < 0) "MAP ${(-1 - sec) shr 8}.${(-1 - sec) and 0xFF}"
        else areaSectionName(game, sec) ?: activeMapSecData[sec]?.name?.uppercase() ?: "AREA $sec"
}
