package com.pokedaisy.app.companion.data


/** A move a party Pokémon could learn: at [level] (a level-up), or from the bag's [tm] ("TM35", "HM03"). */
data class LearnOption(val move: Int, val level: Int, val tm: String, val advice: MoveAdvice)

/** Whether a TM / HM suits a party Pokémon, as the game's own party screen says it (ABLE / NOT ABLE / LEARNED). */
enum class TmFit { ABLE, NOT_ABLE, LEARNED }

/** A party member ([index]) for a TM: whether it can learn it and, if so, the [advice]. */
data class TmLearner(val index: Int, val fit: TmFit, val advice: MoveAdvice?)

/**
 * The move advice's data: a party Pokémon's upcoming level-up moves and the TMs / HMs in the bag it
 * can learn ([options], the summary's CAN LEARN page), and who a TM suits ([learners], the ITEMS
 * tab). Reads the ROM (learnsets, gTMHMMoves, the TM compatibility bits), so - like [DexDetails] -
 * it runs on Compose's IO dispatcher and keeps what it worked out for the UI to start from.
 * The advice is for the original games ([movesAreVanilla]: their TM items are 289..346, their moves' effects known) and
 * the retail DS carts ([Gen4DexTables], their learnsets and machines from the cart, their moves' numbers from its move
 * records: [DsMoveStats]), Radical Red (its own move table, [CfruMoves]) and the pokeemerald-expansion hacks whose machines
 * are known ([ExpansionMachines], [ExpansionAdvice]: Wishes of Tomorrow 1.3.2, SoulGold 1.1.4 and 1.2.1); the DS hacks, the Game Boy games
 * ([GbLearnsets]) and an expansion hack whose move table isn't located (SoulGold 1.2) get the list alone ([advises] false).
 */
object MoveLearning {
    /** Upcoming level-up moves listed, at most. */
    private const val UPCOMING = 4

    private val optionsCache = LockedMap<List<Any?>, List<LearnOption>>()
    private val learnersCache = LockedMap<List<Any?>, List<TmLearner>>()

    /** Whether the running game gets the CAN LEARN list at all (no ROM read). */
    fun available(t: PokedexTables?, g: GuideTables?): Boolean =
        t != null && (t.gen4 != null || GbLearnsets.available(t) || gbaMachines && (hasLearnsets(t, g) || DexDetails.hasTeachable(t)))

    /** Whether its options carry a verdict: the original games' moves ([moveStats]), or a retail DS cart's from its own
     * move records ([DsMoveStats]; a hack's are its own). */
    val advises: Boolean get() = gbaMachines && !expansionListOnly || DsMoveStats.known()

    /** A GBA game whose TMs are read: the original games, a CFRU one ([CfruMoves]) or an expansion one ([expansion]). Their
     * moves' numbers are too, but for [expansionListOnly]. */
    private val gbaMachines: Boolean get() = movesAreVanilla || CfruMoves.known || expansion

    private val expansion: Boolean get() = ExpansionMachines.known

    /** An expansion game whose TMs are known but not what its moves do: the list, no verdicts. */
    private val expansionListOnly: Boolean get() = expansion && ExpansionAdvice.current == null

    /** No verdict (a DS hack, a Game Boy game, a DS cart whose move stats didn't load): nothing drawn. */
    private fun noAdvice(move: Int) = MoveAdvice(move, Verdict.UNSURE, 0, emptyList(), 0f)

    /** A DS, Game Boy or [expansionListOnly] bag's TMs / HMs it can learn, in machine order. */
    private fun dsMachines(t: PokedexTables, g: GuideTables?, mon: MonView, bag: List<ItemView>, known: Collection<Int>): List<LearnOption> {
        if (expansion) {
            val teach = DexDetails.teachable(t, g, mon.species).orEmpty().map { it.move }.toSet()
            return bag.map { it.itemId }.filter(::isTm).distinct().sorted().mapNotNull { item ->
                val move = tmMove(t, item) ?: return@mapNotNull null
                if (move !in teach || move in known) null else LearnOption(move, 0, tmLabel(item), noAdvice(move))
            }
        }
        val held = bag.mapNotNull { machineLabel(t, it.itemId) }.toSet()
        return DexDetails.teachable(t, g, mon.species).orEmpty()
            .filter { it.label in held && it.move !in known }
            .map { LearnOption(it.move, 0, it.label, noAdvice(it.move)) }
    }

    /**
     * A bag item's machine label as the DEX's TM / HM list names it ("TM06", "HM01"), by its id; null = not a machine.
     * By id, not by the item's name: the French / Spanish / Italian carts call them CT / MT, the Japanese and Korean
     * ones spell them in their own script. The DS games keep the ids of Platinum / HeartGold (TM01-TM92 = 328-419,
     * HM01-HM08 = 420-427) and Black (the same TMs, HM01-HM06 = 420-425, TM93-TM95 = 618-620), the item tables'
     * (Gen4TablesHeartGold.kt, Gen5ItemsBlack.kt); Origin HeartGold adds TM93-TM130 at 537-574 ([OriginHeartGold.machine]).
     */
    fun machineLabel(t: PokedexTables, itemId: Int): String? {
        val g = t.gen4 ?: return GbLearnsets.machineLabel(t, itemId)
        if (g.boundless) boundlessMachine(itemId)?.let { return it.label }
        val hms = if (g.gen5) 6 else 8
        return when (itemId) {
            in DS_TM01 until DS_TM01 + 92 -> "TM" + (itemId - DS_TM01 + 1).pad(2)
            in DS_HM01 until DS_HM01 + hms -> "HM" + (itemId - DS_HM01 + 1).pad(2)
            in GEN5_TM93 until GEN5_TM93 + 3 -> if (g.gen5) "TM" + (itemId - GEN5_TM93 + 93) else null
            in OriginHeartGold.TM93_ITEM until OriginHeartGold.TM93_ITEM + 38 ->
                if (g.origin) "TM" + (itemId - OriginHeartGold.TM93_ITEM + 93) else null
            else -> null
        }
    }
    /** One of the machines Boundless Black 2 added past TM95 ([BoundlessBlack2.Data.machines]): only while it runs, so
     * no other game ever reads its item ids as machines. */
    private fun boundlessMachine(itemId: Int): BoundlessBlack2.Machine? =
        if (boundlessBlack2 && activeGame == GameKind.BLACK2 && itemId >= BoundlessBlack2.FIRST_MACHINE_ITEM) BoundlessBlack2.data?.shownMachine(itemId) else null

    /** The HMs Boundless Black 2 added (HM07): never forgotten, as retail's ([BoundlessBlack2.Machine.hm]). */
    fun boundlessHmMoves(t: Gen4DexTables): Set<Int> =
        if (t.boundless && boundlessBlack2) BoundlessBlack2.data?.shownMachines.orEmpty().filter { it.hm && it.move > 0 }.map { it.move }.toSet() else emptySet()

    private const val DS_TM01 = 328
    private const val DS_HM01 = 420
    private const val GEN5_TM93 = 618

    /** A DS machine item [itemId]'s place in [t]'s list (TMs, then HMs); null = not one. */
    private fun dsMachine(t: Gen4DexTables, itemId: Int): Int? = when {
        itemId in DS_TM01 until DS_HM01 -> itemId - DS_TM01
        t.gen5 && itemId in GEN5_TM93 until GEN5_TM93 + (t.tmCount - 92) -> 92 + itemId - GEN5_TM93
        itemId in DS_HM01 until DS_HM01 + (t.moves.size - t.tmCount) -> t.tmCount + itemId - DS_HM01
        else -> null
    }

    /** The item id of [t]'s machine number [i] (the reverse of [dsMachine]). */
    private fun dsMachineItem(t: Gen4DexTables, i: Int): Int = when {
        i < 92 -> DS_TM01 + i
        i < t.tmCount -> GEN5_TM93 + i - 92
        else -> DS_HM01 + i - t.tmCount
    }

    /** A TM / HM item the advice can teach: the original games', or a retail DS cart's ([DsMoveStats]). */
    fun isTm(itemId: Int): Boolean = if (activeGame.isDsGame) DsMoveStats.known() &&
        (itemId in DS_TM01 until DS_HM01 + (if (activeGame.isGen5) 6 else 8) || activeGame.isGen5 && itemId in GEN5_TM93 until GEN5_TM93 + 3 ||
            boundlessMachine(itemId) != null)
        else movesAreVanilla && itemId in VANILLA_ITEM_TM01..VANILLA_ITEM_HM08 || CfruMoves.known && cfruMachine(itemId) != null ||
            expansion && itemId in ExpansionMachines.moves

    /** A CFRU machine item's place in gTMHMMoves (TM01..TM120, then HM01..HM08): the first 50 TMs and the HMs keep
     * FireRed's item ids, TM51 on follow each other from [CFRU_TM51]. Null = not a machine. */
    private fun cfruMachine(itemId: Int): Int? = when (itemId) {
        in VANILLA_ITEM_TM01 until VANILLA_ITEM_TM01 + 50 -> itemId - VANILLA_ITEM_TM01
        in VANILLA_ITEM_HM08 - 7..VANILLA_ITEM_HM08 -> CFRU_TMS + itemId - (VANILLA_ITEM_HM08 - 7)
        in CFRU_TM51 until CFRU_TM51 + CFRU_TMS - 50 -> 50 + itemId - CFRU_TM51
        else -> null
    }

    /** A GBA machine item's place in the running game's gTMHMMoves. */
    private fun gbaMachine(itemId: Int): Int? = if (CfruMoves.known) cfruMachine(itemId)
        else (itemId - VANILLA_ITEM_TM01).takeIf { itemId in VANILLA_ITEM_TM01..VANILLA_ITEM_HM08 }

    private const val CFRU_TMS = 120
    private const val CFRU_TM51 = 376

    /** "TM06" / "HM01" for a TM item. */
    fun tmLabel(itemId: Int): String {
        if (activeGame.isDsGame) return when {
            boundlessMachine(itemId) != null -> boundlessMachine(itemId)!!.label
            itemId >= GEN5_TM93 -> "TM" + (93 + itemId - GEN5_TM93)
            itemId >= DS_HM01 -> "HM" + (1 + itemId - DS_HM01).pad(2)
            else -> "TM" + (1 + itemId - DS_TM01).pad(2)
        }
        if (expansion) return ExpansionMachines.label(itemId)
        val i = gbaMachine(itemId) ?: (itemId - VANILLA_ITEM_TM01)
        if (CfruMoves.known) return DexDetails.machineLabel(i, CFRU_TMS)
        return if (i < 50) "TM${(i + 1).pad(2)}" else "HM${(i - 49).pad(2)}"
    }

    /** The move TM / HM item [itemId] teaches; null = not a TM or the table isn't read. */
    fun tmMove(t: PokedexTables, itemId: Int): Int? = if (!isTm(itemId)) null
        else if (expansion) ExpansionMachines.moves[itemId]
        else t.gen4?.let { d -> (if (d.boundless) boundlessMachine(itemId)?.move else null)
            ?: dsMachine(d, itemId)?.let { d.moves.getOrNull(it) }?.takeIf { it > 0 } }
            ?: DexDetails.tmhmMoves(t)?.getOrNull(gbaMachine(itemId) ?: -1)?.takeIf { it > 0 && t.gen4 == null }

    /** Every TM / HM item's move name ("TOXIC" for TM06), for the bag's rows; empty where the TMs aren't read. */
    fun tmMoveNames(t: PokedexTables): Map<Int, String> {
        t.gen4?.let { d ->
            if (!DsMoveStats.known()) return emptyMap()
            val retail = d.moves.withIndex().filter { it.value > 0 }.associate { (i, move) -> dsMachineItem(d, i) to lookupMove(move).name }
            val added = if (d.boundless && boundlessBlack2) BoundlessBlack2.data?.shownMachines.orEmpty().filter { it.move > 0 }
                .associate { it.item to lookupMove(it.move).name } else emptyMap()
            return if (added.isEmpty()) retail else retail + added
        }
        // Named even where the advice can't be given; not again after a name that already says it (SoulGold's "TM13 Ice Beam").
        if (expansion) return ExpansionMachines.moves.keys.mapNotNull { item -> ExpansionMachines.moveName(item)?.let { item to it } }.toMap()
        if (!gbaMachines) return emptyMap()
        val moves = DexDetails.tmhmMoves(t) ?: return emptyMap()
        if (CfruMoves.known) return ((VANILLA_ITEM_TM01..VANILLA_ITEM_HM08) + (CFRU_TM51 until CFRU_TM51 + CFRU_TMS - 50)).mapNotNull { item ->
            cfruMachine(item)?.let(moves::getOrNull)?.takeIf { it > 0 }?.let { item to lookupMove(it).name }
        }.toMap()
        return moves.withIndex().filter { it.value > 0 }.associate { (i, move) -> VANILLA_ITEM_TM01 + i to lookupMove(move).name }
    }

    fun adviceMon(mon: MonView): AdviceMon = AdviceMon(
        types = mon.types.map(::typeIdOf).filter { it != TYPE_NONE },
        attack = mon.stats?.stats?.getOrNull(STAT_ATK),
        spAttack = mon.stats?.stats?.getOrNull(STAT_SPATK),
        level = mon.level,
        moves = mon.moves.map { it.id }.filter { it > 0 },
    )

    private fun hmMoves(t: PokedexTables): Set<Int> = t.gen4?.let { it.moves.drop(it.tmCount).toSet() + boundlessHmMoves(it) }
        ?: (if (expansion) ExpansionMachines.hmMoves() else null) ?: DexDetails.tmhmMoves(t)?.takeLast(8)?.toSet() ?: VANILLA_HM_MOVES

    private fun optionsKey(t: PokedexTables, g: GuideTables?, mon: MonView, bag: List<ItemView>): List<Any?> =
        listOf(t, g, activeGame, mon.species, mon.level, mon.moves.map { it.id }, mon.stats?.stats, bag.map { it.itemId }.filter(::isTm).sorted(), if (advises) null else bag.mapNotNull { machineLabel(t, it.itemId) }.sorted())

    fun cachedOptions(t: PokedexTables, g: GuideTables?, mon: MonView, bag: List<ItemView>): List<LearnOption>? =
        optionsCache[optionsKey(t, g, mon, bag)]

    /** The verdict on learning [move] for [mon], with this game's HMs unforgettable (the game's own pending move). */
    fun advise(t: PokedexTables, mon: MonView, move: Int): MoveAdvice {
        DsMoveStats.load()
        return MoveAdvisor.advise(adviceMon(mon), move, hmMoves(t))
    }

    /**
     * [mon]'s next few level-up moves it doesn't know (its own level's too: that's the move the game is asking about while
     * it wants another forgotten), then the TMs / HMs in [bag] it can learn, each
     * with its [MoveAdvice] - the bag's best first. Empty for an egg or where nothing applies.
     */
    fun options(t: PokedexTables, g: GuideTables?, mon: MonView, bag: List<ItemView>): List<LearnOption> {
        val key = optionsKey(t, g, mon, bag)
        optionsCache[key]?.let { return it }
        if (mon.isEgg || mon.species <= 0 || !available(t, g)) return emptyList()
        // A DS cart's move stats from its extracted records (IO, here): without them, the list alone.
        if (!advises || activeGame.isDsGame && !DsMoveStats.load()) {
            val known = mon.moves.map { it.id }.filter { it > 0 }
            val levelUps = upcoming(DexDetails.levelUp(t, g, mon.species).orEmpty(), mon.level, known)
                .map { LearnOption(it.move, it.level, "", noAdvice(it.move)) }
            // Not kept while a DS cart's stats are still to come (its art being extracted): the next look has the verdicts.
            return (levelUps + dsMachines(t, g, mon, bag, known)).also { if (!advises) { if (optionsCache.size > 64) optionsCache.clear(); optionsCache[key] = it } }
        }
        val am = adviceMon(mon)
        val hms = hmMoves(t)
        fun advise(move: Int) = MoveAdvisor.advise(am, move, hms)
        val levelUps = upcoming(DexDetails.levelUp(t, g, mon.species).orEmpty(), mon.level, am.moves)
            .map { LearnOption(it.move, it.level, "", advise(it.move)) }
        val teach = DexDetails.teachable(t, g, mon.species).orEmpty().map { it.move }.toSet()
        val tms = bag.map { it.itemId }.filter(::isTm).distinct().sorted().mapNotNull { item ->
            val move = tmMove(t, item) ?: return@mapNotNull null
            if (move !in teach || move in am.moves) null else LearnOption(move, 0, tmLabel(item), advise(move))
        }.sortedWith(compareBy<LearnOption> { it.advice.verdict == Verdict.SKIP }.thenByDescending { it.advice.gain })
        return (levelUps + tms).also { if (optionsCache.size > 64) optionsCache.clear(); optionsCache[key] = it }
    }

    /** The level-up moves still to come at [level] (its own too), [known] left out. */
    internal fun upcoming(moves: List<LevelMove>, level: Int, known: Collection<Int>): List<LevelMove> =
        moves.filter { it.level >= level && it.move !in known }.distinctBy { it.move }.take(UPCOMING)

    private fun learnersKey(t: PokedexTables, g: GuideTables?, party: List<MonView>, itemId: Int): List<Any?> =
        listOf(t, g, activeGame, itemId, advises, party.map { listOf(it.species, it.level, it.isEgg, it.moves.map { m -> m.id }, it.stats?.stats) })

    fun cachedLearners(t: PokedexTables, g: GuideTables?, party: List<MonView>, itemId: Int): List<TmLearner>? =
        learnersCache[learnersKey(t, g, party, itemId)]

    /** Who in [party] can learn TM / HM [itemId], and the advice for each who can; null = not a TM here. */
    fun learners(t: PokedexTables, g: GuideTables?, party: List<MonView>, itemId: Int): List<TmLearner>? {
        val key = learnersKey(t, g, party, itemId)
        learnersCache[key]?.let { return it }
        if (t.gen4 != null && !DsMoveStats.load()) return null
        val move = tmMove(t, itemId) ?: return null
        val hms = hmMoves(t)
        return party.mapIndexed { i, mon ->
            val am = adviceMon(mon)
            when {
                mon.isEgg -> TmLearner(i, TmFit.NOT_ABLE, null)
                move in am.moves -> TmLearner(i, TmFit.LEARNED, null)
                DexDetails.teachable(t, g, mon.species).orEmpty().none { it.move == move } -> TmLearner(i, TmFit.NOT_ABLE, null)
                else -> TmLearner(i, TmFit.ABLE, if (expansionListOnly) noAdvice(move) else MoveAdvisor.advise(am, move, hms))
            }
        }.also { if (learnersCache.size > 64) learnersCache.clear(); learnersCache[key] = it }
    }

    /** The party member a TM suits best: the biggest gain among those it's worth teaching. */
    fun best(learners: List<TmLearner>): Int? = learners
        .filter { it.advice != null && it.advice.verdict != Verdict.SKIP && it.advice.verdict != Verdict.UNSURE }
        .maxByOrNull { it.advice!!.gain }?.index
}
