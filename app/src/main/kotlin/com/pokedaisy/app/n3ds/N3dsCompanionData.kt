package com.pokedaisy.app.n3ds

import com.pokedaisy.app.companion.data.GENDER_SYMBOL_UNKNOWN
import com.pokedaisy.app.companion.data.ExpProgress
import com.pokedaisy.app.companion.data.ItemView
import com.pokedaisy.app.companion.data.MonStats
import com.pokedaisy.app.companion.data.NO_NATURE
import com.pokedaisy.app.companion.data.gen3ExperienceTables
import com.pokedaisy.app.companion.data.MonView

/** A [Gen6Reader.Sample] as the companion's screens take it, names from the cart's own text ([Gen6Text]). */
object N3dsCompanionData {
    /** The party, its types, moves and matchups from the cart ([Gen6Personal], [Gen6Moves], [Gen6Types]) when they're
     * there: the PARTY tab and the HUD's summary. */
    fun party(
        sample: Gen6Reader.Sample, text: Gen6Text?, moves: List<Gen6Moves.Move>? = null, personal: List<IntArray>? = null,
        layout: N3dsLayout = N3dsLayout.XY, info: List<Gen6Personal.Info>? = null,
    ): List<MonView> = sample.party.map { monView(it, text, moves, personal, layout, info) }

    /** A battle's foe party ([Gen6Reader.FoeSide.team]) as party Pokémon are shown: the FOE TEAM strip, and what the
     * foe's battler takes its nature, stats, ability and item from. */
    fun mons(
        list: List<Gen6Reader.Mon>, text: Gen6Text?, moves: List<Gen6Moves.Move>?, personal: List<IntArray>?,
        layout: N3dsLayout, info: List<Gen6Personal.Info>?,
    ): List<MonView> = list.map { monView(it, text, moves, personal, layout, info) }

    /** The PC's boxes for the BOXES tab ([Gen6Reader.readBoxes]): each record as a party Pokémon is shown. The games'
     * wallpapers aren't drawn: every box gets the plain one. */
    fun boxes(
        boxes: Gen6Reader.Boxes, text: Gen6Text?, moves: List<Gen6Moves.Move>?, personal: List<IntArray>?,
        layout: N3dsLayout, info: List<Gen6Personal.Info>?,
    ): com.pokedaisy.app.companion.data.BoxesView = com.pokedaisy.app.companion.data.BoxesView(
        boxes.current,
        boxes.mons.mapIndexed { i, box ->
            com.pokedaisy.app.companion.data.BoxView(
                boxes.names[i].ifEmpty { "BOX ${i + 1}" }, PLAIN_WALLPAPER, box.map { m -> m?.let { monView(it, text, moves, personal, layout, info) } },
            )
        },
    )

    /** A wallpaper id none of the drawn ones has: the BOXES tab's plain one. */
    private const val PLAIN_WALLPAPER = 15

    private fun monView(
        m: Gen6Reader.Mon, text: Gen6Text?, moves: List<Gen6Moves.Move>?, personal: List<IntArray>?,
        layout: N3dsLayout, info: List<Gen6Personal.Info>?,
    ): MonView = run {
        val species = text?.species?.getOrNull(m.species) ?: "#${m.species}"
        // A form with a record of its own (a Mega, Rotom's appliances, an Alolan one) has that record's types.
        val record = Gen6Personal.index(info, m.species, m.form)
        val types = if (m.isEgg) null else personal?.getOrNull(record)
        val matchups = types?.let { matchups(it[0], it[1]) }
        MonView(
            species = m.species,
            name = species,
            level = m.level,
            hp = m.hp,
            maxHp = m.maxHp,
            status = if (m.hp == 0) "FNT" else Gen6Reader.statusLabel(m.status),
            types = types?.distinct()?.mapNotNull { Gen6Moves.TYPES.getOrNull(it) }.orEmpty(),
            iconAsset = layout.iconIndex(m.species, m.form, m.female)?.let(layout::iconAsset),
            genderSymbol = when {
                m.genderless -> com.pokedaisy.app.companion.data.GENDER_SYMBOL_NONE
                m.female -> com.pokedaisy.app.companion.data.GENDER_SYMBOL_FEMALE
                else -> com.pokedaisy.app.companion.data.GENDER_SYMBOL_MALE
            },
            isEgg = m.isEgg,
            moves = if (m.isEgg) emptyList() else m.moves.toList().mapIndexedNotNull { i, id ->
                if (id == 0) return@mapIndexedNotNull null
                val data = moves?.getOrNull(id)
                com.pokedaisy.app.companion.data.MoveView(
                    name = text?.moves?.getOrNull(id) ?: "#$id",
                    type = data?.let { Gen6Moves.TYPES.getOrNull(it.type) } ?: "NORMAL",
                    pp = m.pp.getOrElse(i) { 0 },
                    power = data?.power ?: 0,
                    id = id,
                )
            },
            personality = m.encryptionConstant,
            heldItemId = m.heldItem,
            nickname = m.nickname.takeIf { it.isNotEmpty() },
            shiny = m.shiny,
            exp = if (m.isEgg) null else info?.getOrNull(record)?.let { expProgress(it.growth, m.level, m.exp) },
            // HP, ATTACK, DEFENSE, SPEED, SP. ATK, SP. DEF, as Gen 3's lists; the nature is the record's own byte.
            stats = MonStats(
                ivs = m.ivs.toList(), evs = m.evs.toList(), nature = m.nature.takeIf { it < 25 } ?: NO_NATURE,
                stats = listOf(m.maxHp) + m.stats.toList(),
            ).takeIf { !m.isEgg },
            abilityId = if (m.isEgg) 0 else m.ability,
            abilityName = text?.abilities?.getOrNull(m.ability)?.takeIf { !m.isEgg && m.ability != 0 && it.isNotBlank() },
            heldItem = text?.items?.getOrNull(m.heldItem)?.takeIf { m.heldItem != 0 && it.isNotBlank() },
            weaknesses = matchups?.weaknesses.orEmpty(),
            resistances = matchups?.resistances.orEmpty(),
            immunities = matchups?.immunities.orEmpty(),
        )
    }

    /** Where [exp] sits in [level] on the species' growth curve (the six curves are Gen 3's, by the same numbers). */
    fun expProgress(growth: Int, level: Int, exp: Long): ExpProgress? {
        val table = gen3ExperienceTables.getOrNull(growth) ?: return null
        val start = table.getOrNull(level)?.toLong() ?: return null
        return ExpProgress(exp, start, table.getOrNull(level + 1)?.toLong() ?: start)
    }

    /** Every attacking type against [t1] / [t2] by Gen 6's chart, sorted into the summary's three lists. */
    private fun matchups(t1: Int, t2: Int): com.pokedaisy.app.companion.data.TypeMatchups {
        val weak = mutableListOf<com.pokedaisy.app.companion.data.TypeMatchup>()
        val resist = mutableListOf<com.pokedaisy.app.companion.data.TypeMatchup>()
        val immune = mutableListOf<com.pokedaisy.app.companion.data.TypeMatchup>()
        for ((atk, name) in Gen6Moves.TYPES.withIndex()) {
            val pct = Gen6Types.multiplierPct(atk, t1, t2)
            val m = com.pokedaisy.app.companion.data.TypeMatchup(name, com.pokedaisy.app.companion.data.formatMultiplier(pct), pct)
            when {
                pct == 0 -> immune += m
                pct > 100 -> weak += m
                pct < 100 -> resist += m
            }
        }
        return com.pokedaisy.app.companion.data.TypeMatchups(weak.sortedByDescending { it.pct }, resist.sortedBy { it.pct }, immune)
    }

    /** A battler ([Gen6Reader.battleMon]) as the battle strip and BATTLE take it: its types and its moves with their
     * PP, types and power from the cart ([Gen6Moves], [Gen6Personal]); each damaging move's multiplier on each of [foes]
     * (the strip's verdicts: BATTLE HINTS decides whether they show). */
    fun battleMon(
        mon: Gen6Reader.BattleMon, text: Gen6Text?, moves: List<Gen6Moves.Move>?, personal: List<IntArray>?,
        foes: List<Gen6Reader.BattleMon> = emptyList(), layout: N3dsLayout = N3dsLayout.XY,
        /** The player's party, for the player's own battler: its record there fills what the battle's isn't read for. */
        party: List<MonView> = emptyList(),
        /** Each foe's personal record when it's a form with its own ([Gen6Personal.index]); null = its species'. */
        foeRecords: List<Int?> = emptyList(),
    ): MonView {
        val own = party.getOrNull(partyIndexOf(mon, party))
        if (own != null) return battleMon(mon, text, moves, personal, foes, layout, foeRecords = foeRecords).copy(
            // Its HP is the battle's (the party's follows it); a fainted one says so.
            status = if (mon.hp == 0) "FNT" else own.status.takeIf { it != "FNT" }.orEmpty(),
            types = own.types.ifEmpty { personal?.getOrNull(mon.species)?.distinct()?.mapNotNull { Gen6Moves.TYPES.getOrNull(it) }.orEmpty() },
            iconAsset = own.iconAsset, genderSymbol = own.genderSymbol, nickname = own.nickname, shiny = own.shiny,
            personality = own.personality, stats = own.stats, abilityId = own.abilityId, abilityName = own.abilityName,
            heldItem = own.heldItem, heldItemId = own.heldItemId,
            weaknesses = own.weaknesses, resistances = own.resistances, immunities = own.immunities,
        )
        val types = personal?.getOrNull(mon.species)
        val targets = foes.mapIndexedNotNull { i, f ->
            personal?.getOrNull(foeRecords.getOrNull(i) ?: f.species)?.let { (text?.species?.getOrNull(f.species) ?: "#${f.species}") to it }
        }
        return MonView(
            species = mon.species,
            name = text?.species?.getOrNull(mon.species) ?: "#${mon.species}",
            level = mon.level,
            hp = mon.hp,
            maxHp = mon.maxHp,
            status = if (mon.hp == 0) "FNT" else "",
            types = types?.distinct()?.mapNotNull { Gen6Moves.TYPES.getOrNull(it) }.orEmpty(),
            iconAsset = layout.iconIndex(mon.species, 0, false)?.let(layout::iconAsset),
            battleStats = mon.stats,
            statStages = mon.stages,
            moves = mon.moves.map { m ->
                val data = moves?.getOrNull(m.id)
                // A status move (category 0, no power) has no multiplier, as on the other games' cards. (2 is special: it
                // was left out here until 2026-12-15, so no special move had its mark: X on the RP6, Ember.)
                val vs = if (data == null || data.category == 0 || data.power == 0) emptyList() else targets.map { (name, types) ->
                    val pct = Gen6Types.multiplierPct(data.type, types[0], types[1])
                    com.pokedaisy.app.companion.data.MoveVsFoe(name, com.pokedaisy.app.companion.data.formatMultiplier(pct), pct)
                }
                com.pokedaisy.app.companion.data.MoveView(
                    name = text?.moves?.getOrNull(m.id) ?: "#${m.id}",
                    type = data?.let { Gen6Moves.TYPES.getOrNull(it.type) } ?: "NORMAL",
                    pp = m.pp,
                    power = data?.power ?: 0,
                    vs = vs,
                    id = m.id,
                    maxPp = m.maxPp,
                )
            },
        )
    }

    /** [team] with its member at [active] given [foe]'s HP as the battle has it now (FNT at 0); as it is otherwise. */
    fun withActiveHp(team: List<MonView>, active: Int, foe: Gen6Reader.BattleMon?): List<MonView> {
        val m = team.getOrNull(active) ?: return team
        if (foe == null || foe.species != m.species || foe.maxHp != m.maxHp) return team
        val status = if (foe.hp == 0) "FNT" else m.status.takeIf { it != "FNT" }.orEmpty()
        return team.toMutableList().also { it[active] = m.copy(hp = foe.hp, status = status) }
    }

    /**
     * The player's [party] with what the battle has of its Pokémon ([own], by their place in it): HP, level, PP and FNT. The
     * game writes the party only when the battle ends, so the PARTY tab and the battle's lists kept the HP it began with.
     * A Pokémon the battle set to a lower level (a facility's 50) or that doesn't match stays as it is, as on Black / White.
     */
    fun withBattle(party: List<MonView>, own: Map<Int, Gen6Reader.BattleMon>): List<MonView> = if (own.isEmpty()) party else party.mapIndexed { i, m ->
        val b = own[i]?.takeIf { !m.isEgg && it.species == m.species && it.maxHp > 0 && it.level >= m.level } ?: return@mapIndexed m
        m.copy(
            level = b.level, hp = b.hp, maxHp = b.maxHp,
            status = if (b.hp == 0) "FNT" else m.status.takeIf { it != "FNT" }.orEmpty(),
            moves = m.moves.map { mv -> b.moves.firstOrNull { it.id == mv.id }?.let { mv.copy(pp = it.pp) } ?: mv },
        )
    }

    /** Which of [party] a battler's record is: the same species and level (and max HP, where two match); -1 = none. */
    fun partyIndexOf(mon: Gen6Reader.BattleMon, party: List<MonView>): Int {
        val same = party.withIndex().filter { (_, p) -> !p.isEgg && p.species == mon.species && p.level == mon.level }
        return (same.firstOrNull { it.value.maxHp == mon.maxHp } ?: same.firstOrNull())?.index ?: -1
    }

    /** A zone's wild Pokemon ([Gen6Wild]) for the HUD: per way of meeting them, each species once (its slots' chances
     * added, its levels' range), most common first. */
    fun wild(tables: List<Gen6Wild.Table>, text: Gen6Text?, layout: N3dsLayout = N3dsLayout.XY): List<com.pokedaisy.app.companion.ui.XyWildRow> = tables.flatMap { t ->
        t.slots.groupBy { it.species }.map { (species, slots) ->
            // Forms 30 / 31 are "any" (Scatterbug's patterns): the plain icon.
            val form = slots.first().form.takeIf { it < 30 } ?: 0
            com.pokedaisy.app.companion.ui.XyWildRow(
                method = t.method,
                name = text?.species?.getOrNull(species) ?: "#$species",
                iconAsset = layout.iconIndex(species, form, false)?.let(layout::iconAsset),
                minLevel = slots.minOf { it.minLevel },
                maxLevel = slots.maxOf { it.maxLevel },
                percent = slots.sumOf { it.percent },
                species = species,
            )
        }.sortedByDescending { it.percent }
    }

    /** The Town Map's places for the MAP tab: each zone's spot ([Gen6TownMap.spots]) under its place name, a place
     * once (many zones share one: a town and its houses). */
    fun places(spots: Map<Int, Gen6TownMap.Spot>, zones: IntArray?, text: Gen6Text?): List<com.pokedaisy.app.companion.ui.XyMapPlace> =
        spots.entries.sortedBy { it.key }.mapNotNull { (zone, s) ->
            val name = Gen6Zones.placeName(zones, text, zone)
            if (name.isBlank()) null else com.pokedaisy.app.companion.ui.XyMapPlace(name, s.x, s.y, s.w, s.h)
        }.distinctBy { Triple(it.name, it.x, it.y) }

    /** The DEX tab's list: every species by its National number, with the save's seen / caught marks. */
    fun dexRows(
        trainer: Gen6Reader.Trainer, text: Gen6Text?, personal: List<IntArray>?, layout: N3dsLayout,
        /** For SORT by a base stat ([Gen6Personal.info]); null = the rows carry none and SORT isn't offered. */
        info: List<Gen6Personal.Info>? = null,
    ): List<com.pokedaisy.app.companion.ui.XyDexRow> = (1 until trainer.seen.size).map { n ->
        com.pokedaisy.app.companion.ui.XyDexRow(
            number = n, species = n, name = text?.species?.getOrNull(n) ?: "#$n",
            iconAsset = layout.iconIndex(n, 0, false)?.let(layout::iconAsset),
            types = personal?.getOrNull(n)?.distinct()?.mapNotNull { Gen6Moves.TYPES.getOrNull(it) }.orEmpty(),
            seen = trainer.seen[n], caught = trainer.caught[n],
            // The entry page's order: HP, ATTACK, DEFENSE, SP. ATK, SP. DEF, SPEED (the cart keeps SPEED fourth).
            stats = info?.getOrNull(n)?.stats?.let { st -> listOf(st[0], st[1], st[2], st[4], st[5], st[3]) }.orEmpty(),
        )
    }

    /** Each machine's move name by the machine's bag item. */
    fun machineMoves(machines: List<Int>, text: Gen6Text?): Map<Int, String> =
        machines.withIndex().mapNotNull { (i, move) -> text?.moves?.getOrNull(move)?.let { Gen6Code.machineItem(i) to it } }.toMap()

    /** The move page's and the battle rows' facts for a 3DS game, from the cart's move records, and what it does in
     * the game's own words (the records' effect numbers aren't named). */
    fun moveFacts(moves: List<Gen6Moves.Move>, text: Gen6Text? = null): com.pokedaisy.app.companion.data.OwnMoveFacts = com.pokedaisy.app.companion.data.OwnMoveFacts(
        description = { id -> text?.moveDescription(id)?.takeIf { it.isNotEmpty() } },
        kind = { id ->
            when (moves.getOrNull(id)?.takeIf { id > 0 }?.category) {
                0 -> com.pokedaisy.app.companion.data.MoveKind.STATUS
                1 -> com.pokedaisy.app.companion.data.MoveKind.PHYSICAL
                2 -> com.pokedaisy.app.companion.data.MoveKind.SPECIAL
                else -> null
            }
        },
        stats = { id -> moves.getOrNull(id)?.takeIf { id > 0 }?.let { com.pokedaisy.app.companion.data.MoveStats("", it.accuracy, it.pp, 0, it.priority) } },
        info = { id ->
            moves.getOrNull(id)?.takeIf { id > 0 }?.let { mv ->
                val name = text?.moves?.getOrNull(id)?.takeIf { it.isNotEmpty() } ?: return@let null
                com.pokedaisy.app.companion.data.MoveInfo(name, mv.type, mv.power)
            }
        },
    )

    /** GUIDE > NEXT BOSS: the trainers [ahead] ([Gen6Trainers.Game.ahead]) with their teams in the game's words. */
    fun bosses(
        ahead: List<Int>, teams: Map<Int, List<Gen6Trainers.Mon>>, text: Gen6Text?, personal: List<IntArray>?,
        info: List<Gen6Personal.Info>?, layout: N3dsLayout, game: Gen6Trainers.Game = Gen6Trainers.XY,
        /** The League's five once the save is in the Hall of Fame. */
        beaten: Boolean = false,
    ): List<com.pokedaisy.app.companion.ui.XyBoss> {
        val names = text?.lines(game.namesFile).orEmpty()
        return ahead.mapNotNull { id ->
            val team = teams[id] ?: return@mapNotNull null
            com.pokedaisy.app.companion.ui.XyBoss(
                name = names.getOrNull(id)?.takeIf { it.isNotBlank() } ?: "#$id",
                beaten = beaten && id in game.league,
                team = team.map { m ->
                    val form = info?.let { Gen6Personal.index(it, m.species, m.form) }
                    com.pokedaisy.app.companion.ui.XyBossMon(
                        species = m.species, name = text?.species?.getOrNull(m.species) ?: "#${m.species}",
                        iconAsset = layout.iconIndex(m.species, m.form, false)?.let(layout::iconAsset), level = m.level,
                        types = (form?.let { i -> info.getOrNull(i)?.let { listOf(it.type1, it.type2) } } ?: personal?.getOrNull(m.species)?.toList())
                            ?.distinct()?.mapNotNull { Gen6Moves.TYPES.getOrNull(it) }.orEmpty(),
                        moves = m.moves.map { text?.moves?.getOrNull(it) ?: "#$it" },
                    )
                },
            )
        }
    }

    /**
     * A DEX entry's page from the cart: base stats and abilities ([Gen6Personal.info]), the family's evolutions and the
     * level-up moves ([Gen6Dex]), and the places it's met wild ([wild]: every zone's tables, [placeOf] a zone's name).
     */
    fun dexDetail(
        species: Int, text: Gen6Text?, info: List<Gen6Personal.Info>?, moves: List<Gen6Moves.Move>?,
        levelUp: List<List<Gen6Dex.LevelMove>>?, evolutions: List<List<Gen6Dex.Evolution>>?,
        wild: List<List<Gen6Wild.Table>>?, placeOf: (Int) -> String, sunMoon: Boolean,
        /** Y / Alpha Sapphire: the cart's second Pokédex text. */
        secondVersion: Boolean = false,
        /** The machines' moves ([Gen6Code]); null = no TM / HM list. */
        machines: List<Int>? = null,
        /** HT / WT in metres and kilograms (every language but English, as the games print them). */
        metric: Boolean = false,
    ): com.pokedaisy.app.companion.ui.XyDexDetail? {
        val record = info?.getOrNull(species) ?: return null
        fun name(s: Int) = text?.species?.getOrNull(s) ?: "#$s"
        fun ability(id: Int) = text?.abilities?.getOrNull(id)?.takeIf { id != 0 && it.isNotBlank() }
        val st = record.stats
        // The family: up to its first stage, then every step down from there.
        val parents = HashMap<Int, Int>()
        evolutions?.take(info.size)?.forEachIndexed { from, list -> if (from in 1..(text?.species?.size ?: Int.MAX_VALUE)) list.forEach { parents.putIfAbsent(it.species, from) } }
        var root = species
        var guard = 0
        while (parents[root] != null && guard++ < 4) root = parents.getValue(root)
        val steps = ArrayList<com.pokedaisy.app.companion.ui.XyDexEvo>()
        val queue = ArrayDeque(listOf(root))
        val done = HashSet<Int>()
        while (queue.isNotEmpty() && steps.size < 16) {
            val s = queue.removeFirst()
            if (!done.add(s)) continue
            evolutions?.getOrNull(s).orEmpty().distinctBy { it.species to it.method }.forEach { e ->
                steps += com.pokedaisy.app.companion.ui.XyDexEvo(name(s), name(e.species), Gen6Dex.how(e, sunMoon, text), s, e.species)
                queue.add(e.species)
            }
        }
        val areas = LinkedHashMap<String, LinkedHashSet<String>>()
        wild?.forEachIndexed { zone, tables ->
            for (t in tables) if (t.slots.any { it.species == species }) {
                val place = placeOf(zone).ifBlank { continue }
                areas.getOrPut(place) { LinkedHashSet() } += t.method
            }
        }
        return com.pokedaisy.app.companion.ui.XyDexDetail(
            // HP, ATTACK, DEFENSE, SP. ATK, SP. DEF, SPEED (the record keeps SPEED fourth).
            stats = listOf(st[0], st[1], st[2], st[4], st[5], st[3]),
            abilities = listOfNotNull(ability(record.abilities[0]), ability(record.abilities[1]).takeIf { record.abilities[1] != record.abilities[0] }),
            hiddenAbility = ability(record.abilities[2]).takeIf { record.abilities[2] != record.abilities[0] },
            evolutions = steps,
            eggGroups = record.eggGroups.filter { it > 0 }.distinct().mapNotNull { com.pokedaisy.app.companion.data.eggGroupName(it) },
            genderRatio = if (record.eggGroups.isEmpty()) -1 else record.genderRatio,
            catchRate = if (record.eggGroups.isEmpty()) -1 else record.catchRate,
            height = record.heightCm.takeIf { it > 0 }?.let { cm ->
                if (metric) "${cm / 100}.${cm % 100 / 10} m" else com.pokedaisy.app.companion.data.formatDexHeight((cm + 5) / 10)
            },
            weight = record.weightHg.takeIf { it > 0 }?.let { hg ->
                if (metric) "${hg / 10}.${hg % 10} kg" else com.pokedaisy.app.companion.data.formatDexWeight(hg)
            },
            machines = machines.orEmpty().mapIndexedNotNull { i, move ->
                if (record.machines.getOrElse(i / 8) { 0 }.toInt() shr (i % 8) and 1 == 0) return@mapIndexedNotNull null
                com.pokedaisy.app.companion.ui.XyDexMachine(
                    Gen6Code.machineLabel(i), Gen6Code.machineItem(i), text?.moves?.getOrNull(move) ?: "#$move",
                    moves?.getOrNull(move)?.let { Gen6Moves.TYPES.getOrNull(it.type) } ?: "NORMAL", move,
                )
            },
            moves = levelUp?.getOrNull(species).orEmpty().map { lm ->
                com.pokedaisy.app.companion.ui.XyDexMove(
                    lm.level, text?.moves?.getOrNull(lm.move) ?: "#${lm.move}",
                    moves?.getOrNull(lm.move)?.let { Gen6Moves.TYPES.getOrNull(it.type) } ?: "NORMAL",
                    lm.move,
                )
            },
            areas = areas.map { (place, ways) -> "$place: " + ways.joinToString(", ") },
            category = text?.categories?.getOrNull(species)?.takeIf { it.isNotBlank() },
            text = text?.dexText(species, secondVersion)?.takeIf { it.isNotBlank() },
        )
    }

    /** Where the player is: the zone's place name ([Gen6Zones]), for the status bars (the Town Map's spot goes apart, XyMapNow). */
    fun location(sample: Gen6Reader.Sample, text: Gen6Text?, zones: IntArray?): com.pokedaisy.app.companion.data.LocationView =
        com.pokedaisy.app.companion.data.LocationView(Gen6Zones.placeName(zones, text, sample.zone), null, 0, 0, 0, 0)

    fun bag(
        sample: Gen6Reader.Sample, text: Gen6Text?, itemIcon: (Int) -> String? = { null },
        /** A TM's or HM's move by its item id ([machineMoves]): named after the machine, "TM06 Toxic", as the other games' bags. */
        machineMove: Map<Int, String> = emptyMap(),
    ): List<ItemView> = sample.bag.map { i ->
        ItemView(
            itemId = i.id, name = (text?.items?.getOrNull(i.id) ?: "#${i.id}").let { n -> machineMove[i.id]?.let { "$n $it" } ?: n }, quantity = i.count, iconAsset = itemIcon(i.id), pocket = i.pocket,
            description = text?.itemDescription(i.id).orEmpty(),
        )
    }
}
