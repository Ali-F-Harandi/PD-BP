package com.pokedaisy.app.companion.data

/**
 * The DS games' GUIDE data: HERE's wild Pokémon by map header and NEXT BOSS's teams, generated from pret's decomps by
 * scripts/gen_gen4_guide.py (GuideGen4PlatinumGen.kt, GuideGen4HeartGoldGen.kt: numbers only), picked for the save's
 * map and the DS clock's hour ([GEN4_VAR_HOUR], [readGen4Progress]). A DS game's map header is its map (the reader's
 * mapGroup is 0, mapNum the header).
 *
 * The time of day is each game's own (rtc.c / gf_rtc.c): morning 4:00-9:59, day 10:00-19:59 (HG / SS's evening counts
 * as day for wild Pokémon), night 20:00-3:59. Platinum's grass lists are the morning's, its slots 3 and 4 (10% each)
 * taking the set's day or night pair (WildEncounters_ReplaceTimedEncounters); HG / SS give every grass slot a species
 * for each time of day, and at night a GOOD ROD's slot 4 and a SUPER ROD's slot 2 catch the set's night fish
 * (EncSlotArray_Update_NightFishing). Swarms, the Poké Radar, the radio's Hoenn / Sinnoh sounds and the GBA cart in
 * Platinum's second slot are left out: HERE lists what the grass gives on a plain step.
 */
class Gen4World(
    wildRaw: List<String>,
    bossesRaw: List<String>,
    internal val heartGold: Boolean,
    /** The cart this world is, for a RANDOMIZE copy of it ([DsRandomizer.shuffle]). */
    private val code: String = "",
) : GuideWorld {
    internal class Slot(val min: Int, val max: Int, val species: IntArray)

    internal class EncSet(
        val grassRate: Int, val grass: List<Slot>,
        /** Platinum: slots 3 / 4's day and night species. */
        val day: IntArray, val night: IntArray,
        val surfRate: Int, val surf: List<Slot>,
        val rockRate: Int, val rock: List<Slot>,
        val rods: List<Pair<Int, List<Slot>>>,
        val nightFish: Int,
    )

    internal class Wild(val maps: Map<Int, Int>, val sets: Map<Int, EncSet>)

    private val wildRows = wildRaw
    internal val wild: Wild by lazy {
        val maps = HashMap<Int, Int>()
        val sets = HashMap<Int, EncSet>()
        fun ints(s: String) = s.split(',').filter { it.isNotEmpty() }.map { it.toInt() }.toIntArray()
        // "level:species" (Platinum's grass), "level:morn,day,nite" (HG / SS's grass), "min-max:species" (the rest).
        fun slots(s: String) = s.split(' ').filter { it.isNotEmpty() }.map { p ->
            val (lv, sp) = p.split(':')
            val range = lv.split('-').map { it.toInt() }
            Slot(range.first(), range.last(), ints(sp))
        }
        wildRows.asSequence().flatMap { it.lineSequence() }.filter { it.isNotBlank() }.forEach { line ->
            val f = line.split('|')
            when (f[0]) {
                "M" -> maps[f[1].toInt()] = f[2].toInt()
                "E" -> sets[f[1].toInt()] = if (heartGold) EncSet(
                    f[2].toInt(), slots(f[3]), IntArray(0), IntArray(0),
                    f[4].toInt(), slots(f[5]), f[6].toInt(), slots(f[7]),
                    listOf(f[8].toInt() to slots(f[9]), f[10].toInt() to slots(f[11]), f[12].toInt() to slots(f[13])),
                    f[14].toInt(),
                ) else EncSet(
                    f[2].toInt(), slots(f[3]), ints(f[4]), ints(f[5]),
                    f[6].toInt(), slots(f[7]), 0, emptyList(),
                    listOf(f[8].toInt() to slots(f[9]), f[10].toInt() to slots(f[11]), f[12].toInt() to slots(f[13])),
                    0,
                )
            }
        }
        Wild(maps, sets)
    }

    private val bossRows = bossesRaw
    /** Trainer id -> its team; boss key -> trainer id. */
    private val bosses: Pair<Map<Int, List<TrainerMon>>, Map<String, Int>> by lazy {
        val teams = HashMap<Int, List<TrainerMon>>()
        val keys = HashMap<String, Int>()
        bossRows.asSequence().flatMap { it.lineSequence() }.filter { it.isNotBlank() }.forEach { line ->
            val f = line.split('|')
            val id = f[1].toInt()
            keys[f[0]] = id
            teams[id] = f[2].split(';').map { m ->
                val p = m.split(' ')
                TrainerMon(p[1].toInt(), p[0].toInt(), p[2].toInt(), p.getOrElse(3) { "" }.split(',').filter { it.isNotEmpty() }.map { it.toInt() })
            }
        }
        teams to keys
    }

    /** Every map's grass and surf rates as the cart has them, [map header id, grass, surf] triples: WILD ENCOUNTERS back on
     *  puts a map's back from here (MgbaCore.pkNdsWildRates). */
    fun wildRates(): IntArray = wild.maps.flatMap { (map, set) ->
        val s = wild.sets[set] ?: return@flatMap emptyList()
        listOf(map, s.grassRate, s.surfRate)
    }.toIntArray()

    /**
     * OTHER VERSION (HeartGold / SoulSilver): every slot where [other]'s wild Pokémon differ from this game's, as
     * [map header id, offset, this game's species, the other's] quads, the offsets in the game's loaded EncounterData
     * (pokeheartgold include/wild_encounter.h: morning / day / night grass species from 0x14 / 0x2C / 0x44, two bytes
     * each; surf, rock smash, old / good / super rod slots from 0x64 / 0x78 / 0x80 / 0x94 / 0xA8, four bytes each with
     * the species at +2; the night fish at 0xC0). The core writes one or the other into the loaded table now and then
     * (pk_nds_field.cpp), so each encounter can be either version's. Both games' tables are the generator's (the decomp's
     * gs_enc_data.json, every HEARTGOLD / SOULSILVER branch), so no cart's data is added.
     */
    fun otherVersionSlots(other: Gen4World): IntArray {
        if (!heartGold || !other.heartGold) return IntArray(0)
        val out = ArrayList<Int>()
        for ((map, setId) in wild.maps) {
            val mine = wild.sets[setId] ?: continue
            val theirs = other.wild.sets[setId] ?: continue
            fun add(offset: Int, a: Int, b: Int) { if (a != b && a != 0 && b != 0) out += listOf(map, offset, a, b) }
            mine.grass.zip(theirs.grass).forEachIndexed { i, (x, y) ->
                for (t in 0 until minOf(3, x.species.size, y.species.size)) add(0x14 + t * 0x18 + i * 2, x.species[t], y.species[t])
            }
            fun water(base: Int, a: List<Slot>, b: List<Slot>) =
                a.zip(b).forEachIndexed { i, (x, y) -> add(base + i * 4 + 2, x.species.firstOrNull() ?: 0, y.species.firstOrNull() ?: 0) }
            water(0x64, mine.surf, theirs.surf)
            water(0x78, mine.rock, theirs.rock)
            for ((r, base) in listOf(0x80, 0x94, 0xA8).withIndex()) water(base, mine.rods.getOrNull(r)?.second.orEmpty(), theirs.rods.getOrNull(r)?.second.orEmpty())
            add(0xC0, mine.nightFish, theirs.nightFish)
        }
        return out.toIntArray()
    }

    /**
     * WILD PIN ([WildPin.gen4Pin]): [species] over map header [map]'s slots for [method] as the game's loaded table holds
     * them (Platinum's WildEncounters, HG / SS's EncounterData, MapHeaderData + 0x920: the layouts [DsRandomizer] reads),
     * or null when that way's slots don't have it. Each write is (offset | width << 16 | check << 24, the cart's value,
     * the pin's): the slots HERE lists are checked (their species, a RANDOMIZE cart's own, and levels), the words that can
     * stand in for them on a step (Platinum's day / night pair, swarm, Poké Radar and dual-slot species; HG / SS's radio
     * sounds, swarms and night fish) are taken as they are. Grass slots carry one level each, so the pin's slots take the
     * levels the species has on this map's grass in turn; a water / rock / rod slot takes its whole range.
     */
    fun pinWrites(map: Int, progress: SaveProgress?, method: WildPin.Method, species: Int): WildPin.Gen4Writes? {
        val setId = wild.maps[map] ?: return null
        val set = wild.sets[setId] ?: return null
        if (species !in 1..0x3FF) return null
        val time = timeOfDay(progress)
        val out = ArrayList<Int>()
        fun put(off: Int, width: Int, check: Boolean, orig: Int, value: Int) {
            out += off or (width shl 16) or ((if (check) 1 else 0) shl 24)
            out += orig
            out += value
        }
        // A list of {min, max, species}: the slots one way gives on a step now.
        class Now(val min: Int, val max: Int, val species: Int)
        return when (method) {
            WildPin.Method.LAND -> {
                if (set.grassRate == 0 || set.grass.size != 12) return null
                // The species each slot gives at each time of day (Platinum: slots 2 / 3 take the day / night pair).
                fun at(i: Int, t: Int): Int {
                    val s = set.grass[i]
                    return when {
                        heartGold -> cartAt(setId, DsRandomizer.hgGrassOffset(t.coerceIn(0, 2), i), s.species.getOrElse(t) { s.species.first() })
                        (i == 2 || i == 3) && t == DAY -> cartAt(setId, DsRandomizer.dayOffset(i - 2), set.day.getOrElse(i - 2) { s.species[0] })
                        (i == 2 || i == 3) && t == NIGHT -> cartAt(setId, DsRandomizer.nightOffset(i - 2), set.night.getOrElse(i - 2) { s.species[0] })
                        else -> cartAt(setId, DsRandomizer.grassOffset(i), s.species[0])
                    }
                }
                val levels = (0 until 12).filter { at(it, time) == species }.map { set.grass[it].min }.ifEmpty {
                    (0 until 12).filter { i -> (0..2).any { t -> at(i, t) == species } }.map { set.grass[it].min }
                }.sorted()
                if (levels.isEmpty() || levels.any { it !in 1..100 }) return null
                for (i in 0 until 12) {
                    val level = levels[i % levels.size]
                    if (heartGold) {
                        put(0x08 + i, 1, true, set.grass[i].min, level)
                        for (t in 0..2) put(0x14 + t * 0x18 + i * 2, 2, true, at(i, t), species)
                    } else {
                        put(4 + i * 8, 1, true, set.grass[i].min, level)
                        put(8 + i * 8, 4, true, at(i, MORNING), species)
                    }
                }
                if (heartGold) {
                    for (off in listOf(0x5C, 0x5E, 0x60, 0x62, 0xBC)) put(off, 2, false, 0, species)
                } else {
                    for (i in 0..1) put(DsRandomizer.dayOffset(i), 4, true, at(2 + i, DAY), species)
                    for (i in 0..1) put(DsRandomizer.nightOffset(i), 4, true, at(2 + i, NIGHT), species)
                    // Swarm (100, 104), Poké Radar (124 ..), dual slots (164 ..): as they are.
                    for (off in listOf(100, 104) + (0 until 4).map { 124 + it * 4 } + (0 until 10).map { 164 + it * 4 }) put(off, 4, false, 0, species)
                }
                WildPin.Gen4Writes(map, levels.first(), levels.last(), out.toIntArray())
            }
            else -> {
                // One table of water slots: Platinum {s8 max, s8 min, pad, u32 species} from [base] + 4, HG / SS {u8 min,
                // u8 max, u16 species} from [base].
                class Table(val base: Int, val rate: Int, val slots: List<Slot>, val offset: (Int) -> Int?, val night: Int = -1)
                fun rod(r: Int) = if (heartGold) DsRandomizer.hgRodOffset(r, 0) - 2 else DsRandomizer.rodOffset(r, 0) - 8
                val tables = when (method) {
                    WildPin.Method.WATER -> listOf(Table(
                        if (heartGold) 0x64 else 204, set.surfRate, set.surf,
                        { if (heartGold) DsRandomizer.hgSurfOffset(it) else DsRandomizer.surfOffset(it) },
                    ))
                    WildPin.Method.ROCK_SMASH -> if (!heartGold) return null else listOf(Table(0x78, set.rockRate, set.rock, { DsRandomizer.hgRockOffset(it) }))
                    else -> set.rods.mapIndexed { r, (rate, slots) ->
                        Table(rod(r), rate, slots, { if (heartGold) DsRandomizer.hgRodOffset(r, it) else DsRandomizer.rodOffset(r, it) },
                            night = if (heartGold) listOf(-1, 3, 1)[r] else -1)
                    }
                }.filter { it.rate != 0 && it.slots.isNotEmpty() }
                fun now(t: Table): List<Now> = t.slots.mapIndexed { i, s ->
                    val sp = if (i == t.night && set.nightFish != 0 && time == NIGHT) cartAt(setId, DsRandomizer.HG_NIGHT_FISH_OFFSET, set.nightFish)
                    else t.offset(i)?.let { cartAt(setId, it, s.species[0]) } ?: s.species[0]
                    Now(s.min, s.max, sp)
                }
                val all = tables.flatMap { now(it) }.filter { it.species == species }
                if (all.isEmpty() || all.any { it.min !in 1..100 || it.max !in it.min..100 }) return null
                var lo = 100
                var hi = 1
                for (t in tables) {
                    val mine = now(t).filter { it.species == species }.ifEmpty { all }
                    val min = mine.minOf { it.min }
                    val max = mine.maxOf { it.max }
                    lo = minOf(lo, min)
                    hi = maxOf(hi, max)
                    t.slots.forEachIndexed { i, s ->
                        val cart = t.offset(i)?.let { cartAt(setId, it, s.species[0]) } ?: s.species[0]
                        if (heartGold) {
                            put(t.base + i * 4, 1, true, s.min, min)
                            put(t.base + i * 4 + 1, 1, true, s.max, max)
                            put(t.base + i * 4 + 2, 2, true, cart, species)
                        } else {
                            put(t.base + 4 + i * 8, 1, true, s.max, max)
                            put(t.base + 5 + i * 8, 1, true, s.min, min)
                            put(t.base + 8 + i * 8, 4, true, cart, species)
                        }
                    }
                }
                if (tables.isEmpty()) return null
                if (heartGold) when (method) {
                    WildPin.Method.WATER -> put(0xBE, 2, false, 0, species)
                    WildPin.Method.FISHING -> { put(0xC0, 2, false, 0, species); put(0xC2, 2, false, 0, species) }
                    else -> {}
                }
                WildPin.Gen4Writes(map, lo, hi, out.toIntArray())
            }
        }
    }

    /** Set [setId]'s species at [offset] in a RANDOMIZE copy of this cart, else [was]. */
    private fun cartAt(setId: Int, offset: Int, was: Int): Int =
        DsRandomizer.shuffle?.takeIf { code.isNotEmpty() && it.game.code == code }?.speciesAt(setId, offset) ?: was

    /** NEXT BOSS's trainer id for boss [key] (the generator's: ROARK, WILL, ...). */
    fun trainer(key: String): Int = bosses.second[key] ?: error("no boss $key")

    override fun encounters(group: Int, num: Int, progress: SaveProgress?): MapEncounters = encountersAt(num, timeOfDay(progress))

    override fun wildMaps(): Collection<Int> = wild.maps.keys.sorted()

    /** Morning, day and night (the AREA page's bits 0, 1 and 3). */
    override fun encounterSets(num: Int): List<Pair<Int, MapEncounters>> =
        listOf(0 to encountersAt(num, MORNING), 1 to encountersAt(num, DAY), 3 to encountersAt(num, NIGHT))

    private fun encountersAt(num: Int, time: Int): MapEncounters {
        val setId = wild.maps[num]
        val set = setId?.let { wild.sets[it] } ?: return MapEncounters(emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), emptyList())
        // A Platinum the library's RANDOMIZE made: the cart's own species, slot for slot (levels and odds are the original's).
        val cart = DsRandomizer.shuffle?.takeIf { code.isNotEmpty() && it.game.code == code }
        fun cartAt(offset: Int, was: Int) = cart?.speciesAt(setId, offset) ?: was
        fun merge(rows: List<Triple<Int, IntRange, Int>>): List<EncounterSlot> =
            rows.filter { it.first != 0 }.groupBy { it.first }.map { (species, g) ->
                EncounterSlot(species, g.minOf { it.second.first }, g.maxOf { it.second.last }, g.sumOf { it.third })
            }.sortedByDescending { it.percent }
        val grass = if (set.grassRate == 0) emptyList() else merge(set.grass.mapIndexed { i, s ->
            val species = when {
                heartGold -> cartAt(DsRandomizer.hgGrassOffset(time.coerceIn(0, 2), i), s.species.getOrElse(time) { s.species.first() })
                i == 2 || i == 3 -> when (time) {
                    DAY -> cartAt(DsRandomizer.dayOffset(i - 2), set.day.getOrElse(i - 2) { s.species[0] })
                    NIGHT -> cartAt(DsRandomizer.nightOffset(i - 2), set.night.getOrElse(i - 2) { s.species[0] })
                    else -> cartAt(DsRandomizer.grassOffset(i), s.species[0])
                }
                else -> cartAt(DsRandomizer.grassOffset(i), s.species[0])
            }
            Triple(species, s.min..s.max, LAND_ODDS[i])
        })
        fun water(rate: Int, slots: List<Slot>, odds: List<Int>, night: Int = -1, offset: (Int) -> Int? = { null }) =
            if (rate == 0) emptyList() else merge(slots.mapIndexed { i, s ->
                val species = if (i == night && set.nightFish != 0 && time == NIGHT) cartAt(DsRandomizer.HG_NIGHT_FISH_OFFSET, set.nightFish)
                else offset(i)?.let { cartAt(it, s.species[0]) } ?: s.species[0]
                Triple(species, s.min..s.max, odds.getOrElse(i) { 0 })
            })
        val (old, good, superRod) = set.rods
        fun rod(which: Int, slot: Int) = if (heartGold) DsRandomizer.hgRodOffset(which, slot) else DsRandomizer.rodOffset(which, slot)
        return MapEncounters(
            grass = grass,
            water = water(set.surfRate, set.surf, WATER_ODDS) { if (heartGold) DsRandomizer.hgSurfOffset(it) else DsRandomizer.surfOffset(it) },
            rockSmash = water(set.rockRate, set.rock, ROCK_SMASH_ODDS) { if (heartGold) DsRandomizer.hgRockOffset(it) else null },
            oldRod = water(old.first, old.second, if (heartGold) HG_ROD_ODDS else PT_OLD_ROD_ODDS) { rod(0, it) },
            goodRod = water(good.first, good.second, if (heartGold) HG_ROD_ODDS else PT_ROD_ODDS, night = if (heartGold) 3 else -1) { rod(1, it) },
            superRod = water(superRod.first, superRod.second, if (heartGold) HG_ROD_ODDS else PT_ROD_ODDS, night = if (heartGold) 1 else -1) { rod(2, it) },
        )
    }

    override fun party(trainer: Int, progress: SaveProgress?): List<TrainerMon> =
        DsRandomizer.shuffle?.takeIf { code.isNotEmpty() && it.game.code == code }?.team(trainer) ?: bosses.first[trainer].orEmpty()

    override fun clockNote(progress: SaveProgress?): String = when (timeOfDay(progress)) {
        MORNING -> "MORNING"
        NIGHT -> "NIGHT"
        else -> "DAY"
    }

    private fun timeOfDay(progress: SaveProgress?): Int {
        val hour = progress?.variable(GEN4_VAR_HOUR) ?: gameNow().hour
        return when (hour) {
            in 4..9 -> MORNING
            in 10..19 -> DAY
            else -> NIGHT
        }
    }

    private companion object {
        // HG / SS's grass species order (morn, day, nite).
        const val MORNING = 0
        const val DAY = 1
        const val NIGHT = 2
        // Each game's slot rolls (wild_encounters.c / encounter_check.c): the same land and surf odds in both.
        val LAND_ODDS = listOf(20, 20, 10, 10, 10, 10, 5, 5, 4, 4, 1, 1)
        val WATER_ODDS = listOf(60, 30, 5, 4, 1)
        val PT_OLD_ROD_ODDS = listOf(60, 30, 5, 4, 1)
        val PT_ROD_ODDS = listOf(40, 40, 15, 4, 1)
        val HG_ROD_ODDS = listOf(40, 30, 15, 10, 5)
        val ROCK_SMASH_ODDS = listOf(80, 20)
    }
}

// The League's rematch teams (<KEY>_2, scripts/gen_gen4_rematch.py) ride along with the first ones.
val PLATINUM_WORLD = Gen4World(PT_WILD_RAW, PT_BOSSES_RAW + PT_REMATCH_RAW, heartGold = false, code = "CPUE")
/** Diamond's and Pearl's (scripts/gen_dp_world.py): Platinum's tables, the same teams in both. One League: no rematch teams. */
val DIAMOND_WORLD = Gen4World(DIAMOND_WILD_RAW, DP_BOSSES_RAW, heartGold = false, code = "ADAE")
val PEARL_WORLD = Gen4World(PEARL_WILD_RAW, DP_BOSSES_RAW, heartGold = false, code = "APAE")
val HEARTGOLD_WORLD = Gen4World(HG_WILD_RAW, HG_BOSSES_RAW + HG_REMATCH_RAW, heartGold = true, code = "IPKE")
val SOULSILVER_WORLD = Gen4World(SS_WILD_RAW, HG_BOSSES_RAW + HG_REMATCH_RAW, heartGold = true, code = "IPGE")

/** The retail Gen 4 cart's world WILD PIN reads, by its header code ([Gen4World]), or null. */
fun gen4World(code: String): Gen4World? = when (code) {
    "CPUE" -> PLATINUM_WORLD
    "IPKE" -> HEARTGOLD_WORLD
    "IPGE" -> SOULSILVER_WORLD
    else -> null
}

/** A boss NEXT BOSS shows: done once [done] is set, or by [doneIf]; its team is [world]'s for boss [key]. */
internal fun gen4Boss(world: Gen4World, title: String, where: String, key: String, done: Int, doneIf: ((SaveProgress) -> Boolean)? = null): Boss =
    Boss(title, where, done, doneIf = doneIf) { world.trainer(key) }
