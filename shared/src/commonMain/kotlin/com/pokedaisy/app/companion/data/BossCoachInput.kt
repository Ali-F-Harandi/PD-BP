package com.pokedaisy.app.companion.data

/**
 * [BossCoach]'s Pokémon from the running game's own tables: the save's (party, PC) from what the companion reads, a
 * boss's from its trainer record with stats worked out from its level. Reads the ROM (base stats): off the UI thread.
 */
object BossCoachInput {
    /** The running game's matchups, with its own exceptions ([moveMultiplierPct]: Freeze-Dry, a reversing type...). */
    val facts = BossCoach.Facts { m, types ->
        moveMultiplierPct(m.name, m.type, types.getOrElse(0) { TYPE_NONE }, types.getOrElse(1) { TYPE_NONE }, types.getOrElse(2) { TYPE_NONE })
    }

    fun typesOf(species: Int): List<Int> {
        val st = activeSpeciesTypeData[species] ?: return emptyList()
        return listOf(st.type1, st.type2, st.type3).filter { it != TYPE_NONE }.distinct()
    }

    /** A move by its id, as the game has it; null for none or a move the tables don't know. */
    fun move(id: Int): BossCoach.Move? {
        if (id <= 0) return null
        val m = activeMoveData[id] ?: lookupMove(id).takeIf { it.name.isNotEmpty() }?.let { MoveInfo(it.name, it.type, it.power) } ?: return null
        val name = lookupMove(id).name
        val kind = runCatching { moveKind(MoveView(name, typeName(m.type), 0, m.power, id = id)) }.getOrNull()
        val cat = when (kind) { MoveKind.STATUS -> BossCoach.STATUS; MoveKind.PHYSICAL -> BossCoach.PHYSICAL; MoveKind.SPECIAL -> BossCoach.SPECIAL; null -> if (m.power > 1) BossCoach.PHYSICAL else BossCoach.STATUS }
        val acc = runCatching { moveStats(id)?.accuracy }.getOrNull()?.takeIf { it in 1..100 }
        return BossCoach.Move(name, m.type, m.power, cat, acc)
    }

    /** One of the save's Pokémon (a party slot, or a PC box's [box]); null for an egg or one whose stats weren't read. */
    fun own(m: MonView, box: Int = -1): BossCoach.Mon? {
        if (m.isEgg || m.species <= 0) return null
        val stats = m.stats?.stats?.takeIf { it.size == 6 && it.all { s -> s > 0 } } ?: return null
        val moves = m.moves.mapNotNull { mv -> move(mv.id) ?: mv.takeIf { it.power > 1 }?.let {
            BossCoach.Move(it.name, typeIdOf(it.type), it.power, BossCoach.PHYSICAL)
        } }
        return BossCoach.Mon(
            m.shownName, m.species, m.level, typesOf(m.species), stats,
            if (box >= 0) stats[0] else m.hp, stats[0], moves, box, if (box >= 0) "" else m.status,
        )
    }

    /** A boss's Pokémon: stats from its species' base stats at its level ([dex]: the game's Pokédex tables). */
    fun foe(t: TrainerMon, dex: PokedexTables?): BossCoach.Mon? {
        val base = baseStats(t.species, dex) ?: return null
        val stats = BossCoach.estimateStats(base, t.level) ?: return null
        return BossCoach.Mon(speciesName(t.species), t.species, t.level, typesOf(t.species), stats, stats[0], stats[0], t.moves.mapNotNull(::move))
    }

    /** [species]' base stats in the game's order (HP, Atk, Def, Speed, Sp. Atk, Sp. Def), from the ROM, else its Pokédex page. */
    private fun baseStats(species: Int, dex: PokedexTables?): List<Int>? {
        if (dex == null) return null
        runCatching { PokedexSource.baseStats(dex, species) }.getOrNull()?.takeIf { it.size == 6 }?.let { return it.toList() }
        val national = runCatching { PokedexSource.nationalOf(dex, species) }.getOrDefault(0).takeIf { it > 0 } ?: return null
        val e = runCatching { PokedexSource.entry(dex, national) }.getOrNull()?.takeIf { it.baseStats.size == 6 } ?: return null
        // The Pokédex page's order is HP, Atk, Def, Sp. Atk, Sp. Def, Speed.
        return listOf(e.baseStats[0], e.baseStats[1], e.baseStats[2], e.baseStats[5], e.baseStats[3], e.baseStats[4])
    }

    /** The coach's answer for one team, built once from the snapshot (party, boxes) and the team; null when too little is known. */
    class Plan(val team: List<BossCoach.Pick>, val tips: List<BossCoach.Tip>, val foes: List<BossCoach.Mon>)

    fun plan(team: List<TrainerMon>, party: List<MonView>, boxes: BoxesView?, dex: PokedexTables?): Plan? {
        val foes = team.mapNotNull { foe(it, dex) }
        if (foes.isEmpty() || foes.size < team.size / 2) return null
        val mine = party.mapNotNull { own(it) }
        if (mine.isEmpty()) return null
        val pc = boxes?.boxes.orEmpty().flatMapIndexed { i, b -> b.mons.mapNotNull { m -> m?.let { own(it, i) } } }
        val picks = BossCoach.bringThese(mine + pc, foes, facts)
        return Plan(picks, BossCoach.tips(mine, pc, foes, facts), foes)
    }
}
