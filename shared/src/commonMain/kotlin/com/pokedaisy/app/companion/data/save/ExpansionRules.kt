package com.pokedaisy.app.companion.data.save

import com.pokedaisy.app.companion.data.EggMoves
import com.pokedaisy.app.companion.data.Gen3Text
import com.pokedaisy.app.companion.data.gen3ExperienceTables

/**
 * Where a pokeemerald-expansion game keeps what its [ExpansionGen3Rules] read: gSpeciesInfo (one record per species:
 * base stats first, the gender ratio, growth rate, three u16 abilities, the inline name, the game's own Pokédex number
 * and pointers to its level-up list, teachable list and evolutions), gMovesInfo (a name pointer first, the PP at
 * [movePpOff]), gItemsInfo (inline names; [items] is item 0's name, the other fields counted from each name) and its
 * ability names. The offsets are Seaglass's (expansion 1.9 / 1.10), read off its ROM entry by entry; Lazarus has the same
 * fields in 0xD4-byte species and 0x50-byte item records.
 */
data class ExpansionTables(
    val family: String,
    val speciesInfo: Long,
    val speciesStride: Int,
    /** gSpeciesInfo's count: ids 1 until it are species (eggs keep theirs and carry the egg bit). */
    val speciesCount: Int,
    val nameOff: Int = 0x2C,
    val nameLength: Int = 13,
    val genderOff: Int = 0x12,
    val growthOff: Int = 0x15,
    val abilitiesOff: Int = 0x18,
    val natDexOff: Int = 0x3C,
    val levelUpOff: Int,
    val teachableOff: Int,
    val evolutionsOff: Int,
    /** The game's own Pokédex: how many numbers (the save's dex bits) and the regional list (dex numbers). */
    val nationalCount: Int,
    val regionalOrder: Long,
    val regionalCount: Int,
    val moves: Long,
    val moveStride: Int,
    val movePpOff: Int = 0x0E,
    val items: Long,
    val itemStride: Int,
    val itemNameLength: Int = 20,
    /** From each item's name: its pocket (vanilla's numbers) and its secondaryId (a TM's move). */
    val itemPocketOff: Int = 0x2D,
    val itemSecondaryOff: Int = -0x10,
    /** The game's pocket numbers (null = vanilla's, [BagPocket.id]; Dreamstone numbers seven its own way). */
    val pocketIds: Map<Int, BagPocket>? = null,
    /** Newer builds (Wishes of Tomorrow, Heart and Soul): [items] is item 0's record, its name behind a pointer at its
     * start, the pocket a bitfield ([itemPocketOff]'s byte shifted right [itemPocketShift]). */
    val itemNamePtr: Boolean = false,
    val itemPocketShift: Int = 0,
    /** Their TM list (TMs, then HMs, by the item's name: TMnn / HMnn), instead of each item's secondaryId; 0 = none. */
    val tmMoves: Long = 0,
    val tmCount: Int = 100,
    /** Evolution records: [evoRecord] bytes {u16 method, u16 param, u16 target, ...}; trade at [evoTrade], trade holding an
     * item at [evoTradeItem] (Seaglass / Dreamstone 5 / 6, Lazarus one lower). [evoConditionsEnd] > 0: expansion 1.12+'s
     * records with a condition list behind +8 (trade is 2, holding an item its IF_HOLD_ITEM 7 condition). */
    val evoRecord: Int = 8,
    val evoTrade: Int = 5,
    val evoTradeItem: Int = 6,
    val evoConditionsEnd: Int = 0,
    /** Its records unencrypted (SoulGold's, through [SoulGoldSave]). */
    val plain: Boolean = false,
    /** Bytes per regional-dex entry (Heart and Soul, Wishes and SoulGold list u32s). */
    val regionalStride: Int = 2,
    val abilityNames: Long,
    val abilityNameStride: Int,
    val abilityNameLength: Int,
)

/**
 * A pokeemerald-expansion game's [Gen3Rules] (Seaglass first), read once from its ROM: its own species numbering and
 * Pokédex, its moves and items, the moves each species learns by level and by TM / HM / tutor (its teachable list), and
 * its trade evolutions. Its records are packed ([Gen3BoxMon]) and keep the ability bits apart from the personality.
 */
class ExpansionGen3Rules(private val rom: RomBytes, private val t: ExpansionTables) : Gen3Rules {
    constructor(rom: ByteArray, t: ExpansionTables) : this(RomBytes(rom), t)
    private fun off(addr: Long): Int = (addr - 0x08000000L).toInt()
    private fun inRom(addr: Long): Boolean = addr >= 0x08000000L && addr < 0x08000000L + rom.size
    private fun u8(addr: Long): Int = rom.u8(off(addr))
    private fun u16a(addr: Long): Int = rom.u16(off(addr))
    private fun u32a(addr: Long): Long = rom.u32(off(addr))
    private fun text(addr: Long, n: Int): String = Gen3Text.decode(rom.copy(off(addr), n), 0, n).trim()

    private fun info(species: Int): Long = t.speciesInfo + species.toLong() * t.speciesStride
    private fun isSpecies(species: Int): Boolean = species in 1 until t.speciesCount
    override val typeNames: Map<Int, String>? = Gen3TypeNames.find(rom.whole)
    // gSpeciesInfo's types after the six base stats (moves keep theirs in bit fields that differ by version: none read).
    override fun types(species: Int): IntArray? = if (isSpecies(species)) intArrayOf(u8(info(species) + 6), u8(info(species) + 7)) else null

    override val eggSpecies: Int get() = t.speciesCount
    override val family: String get() = t.family
    override val nationalCount: Int get() = t.nationalCount
    override val packedRecords: Boolean get() = true
    override val plainRecords: Boolean get() = t.plain
    override val abilityFromPersonality: Boolean get() = false

    override fun speciesName(species: Int): String? =
        if (isSpecies(species)) text(info(species) + t.nameOff, t.nameLength).ifEmpty { null } else null

    /** The moves with a name, from Pound on: the last of them. */
    override val lastMove: Int by lazy {
        var last = 0
        for (m in 1 until 2048) {
            val p = u32a(t.moves + m.toLong() * t.moveStride)
            if (!inRom(p + 16) || text(p, 16).isEmpty()) break
            last = m
        }
        last
    }

    override fun moveName(move: Int): String? =
        if (move in 1..lastMove) text(u32a(t.moves + move.toLong() * t.moveStride), 16).ifEmpty { null } else null
    override fun basePp(move: Int): Int = if (move in 1..lastMove) u8(t.moves + move.toLong() * t.moveStride + t.movePpOff) else 0

    /** gItemsInfo by id: name and pocket (null = none of the bag's: an unused record). The table ends at the first empty
     * name past item 0. */
    private class Item(val name: String, val pocket: BagPocket?)
    private val itemTable: List<Item> by lazy {
        val out = ArrayList<Item>()
        for (i in 0 until 2048) {
            val name = t.items + i.toLong() * t.itemStride
            if (!inRom(name + t.itemStride)) break
            val n = if (!t.itemNamePtr) text(name, t.itemNameLength)
                else u32a(name).let { p -> if (inRom(p + t.itemNameLength)) text(p, t.itemNameLength) else "" }
            if (i > 0 && n.isEmpty()) break
            val id = u8(name + t.itemPocketOff) shr t.itemPocketShift
            out += Item(n, t.pocketIds?.get(id) ?: BagPocket.entries.firstOrNull { it.id == id && t.pocketIds == null })
        }
        out
    }
    private fun realItem(item: Int): Item? =
        itemTable.getOrNull(item)?.takeIf { item > 0 && it.name.isNotEmpty() && !it.name.all { c -> c == '?' } }

    override fun itemName(item: Int): String? = realItem(item)?.name
    override fun isMail(item: Int): Boolean = realItem(item)?.name?.endsWith(" Mail", ignoreCase = true) == true
    override fun bagItems(pocket: BagPocket): List<Int> =
        if (pocket == BagPocket.KEY) emptyList() else itemTable.indices.filter { realItem(it)?.pocket == pocket }
    override fun pocketOf(item: Int): BagPocket? = realItem(item)?.pocket?.takeIf { it != BagPocket.KEY }
    override fun tmHmMove(item: Int): Int? {
        val i = realItem(item)?.takeIf { it.pocket == BagPocket.TMHM } ?: return null
        if (t.tmMoves == 0L) return u16a(t.items + item.toLong() * t.itemStride + t.itemSecondaryOff).takeIf { it in 1..lastMove }
        // "TM01", or SoulGold's "TM01 Work Up".
        val n = i.name.drop(2).takeWhile { it.isDigit() }.toIntOrNull() ?: return null
        val index = when {
            i.name.startsWith("TM") -> (n - 1).takeIf { n in 1..t.tmCount }
            i.name.startsWith("HM") -> (t.tmCount + n - 1).takeIf { n in 1..16 }
            else -> null
        } ?: return null
        return u16a(t.tmMoves + index * 2L).takeIf { it in 1..lastMove }
    }
    override fun isHm(item: Int): Boolean = realItem(item)?.let { it.pocket == BagPocket.TMHM && it.name.startsWith("HM") } == true

    override fun abilityName(ability: Int): String = text(t.abilityNames + ability.toLong() * t.abilityNameStride, t.abilityNameLength)
    override fun nationalDex(species: Int): Int? =
        if (isSpecies(species)) u16a(info(species) + t.natDexOff).takeIf { it in 1..t.nationalCount } else null

    /** The three ability slots (a missing one is the first's): an [abilityNum] of 2 is the hidden one. */
    override fun abilities(species: Int): List<Int> {
        if (!isSpecies(species)) return listOf(0)
        val a = IntArray(3) { u16a(info(species) + t.abilitiesOff + it * 2L) }
        val first = a[0]
        val second = a[1].takeIf { it != 0 } ?: first
        return if (a[2] == 0) (if (second == first) listOf(first) else listOf(first, second)) else listOf(first, second, a[2])
    }
    override fun genderRatio(species: Int): Int = if (isSpecies(species)) u8(info(species) + t.genderOff) else 255
    override fun baseStats(species: Int): IntArray = if (isSpecies(species)) IntArray(6) { u8(info(species) + it) } else IntArray(6)
    override fun expForLevel(species: Int, level: Int): Long {
        if (!isSpecies(species)) return 0
        val rate = u8(info(species) + t.growthOff)
        return gen3ExperienceTables.getOrNull(rate)?.getOrNull(level)?.toLong() ?: 0
    }
    // Expansion's species are National Dex ids.
    override val unown: Int get() = 201
    override val wurmpleLine: IntRange get() = 265..269
    override val shedinja: Int get() = 292

    /** Every species' evolutions: [ExpansionTables.evoRecord]-byte records ending at method 0xFFFF; [Evo.item] the item a
     * trade wants held (0 none), -1 a trade the editor can't stand in for (for a given partner, or other conditions). */
    private class Evo(val method: Int, val param: Int, val target: Int, val item: Int = 0)
    private val evolutions: Array<List<Evo>> by lazy {
        Array(t.speciesCount) { s ->
            val p = if (s > 0) u32a(info(s) + t.evolutionsOff) else 0L
            if (!inRom(p)) emptyList() else buildList {
                for (i in 0 until 16) {
                    val r = p + i * t.evoRecord
                    if (!inRom(r + t.evoRecord)) break
                    val method = u16a(r)
                    if (method == 0xFFFF) break
                    if (method == 0) continue
                    add(Evo(method, u16a(r + 2), u16a(r + 4), if (t.evoConditionsEnd > 0) heldFor(u32a(r + 8)) else 0))
                }
            }
        }
    }

    /** A 1.12+ evolution's conditions ({u16 condition, u16 arg1, arg2, arg3} to [ExpansionTables.evoConditionsEnd]): the
     * item to hold (IF_HOLD_ITEM 7), 0 for none, -1 when any other condition stands. */
    private fun heldFor(params: Long): Int {
        if (!inRom(params)) return 0
        var item = 0
        for (i in 0 until 8) {
            val c = u16a(params + i * 8L)
            if (c >= t.evoConditionsEnd) break
            if (c == 7) item = u16a(params + i * 8L + 2) else return -1
        }
        return item
    }

    private val preEvolution: IntArray by lazy {
        IntArray(t.speciesCount).also { pre ->
            evolutions.forEachIndexed { s, list -> list.forEach { e -> if (isSpecies(e.target) && pre[e.target] == 0) pre[e.target] = s } }
        }
    }

    /** The trade evolutions the games' trade code goes through: EVO_TRADE / EVO_TRADE_ITEM in the older numbering, EVO_TRADE
     * with no condition or only a held item in 1.12+'s. */
    override val tradeEvolutions: List<TradeEvolution> by lazy {
        evolutions.withIndex().flatMap { (s, list) ->
            list.filter { isSpecies(it.target) }.mapNotNull { e ->
                when {
                    t.evoConditionsEnd > 0 -> if (e.method == 2 && e.item >= 0) TradeEvolution(s, e.item, e.target) else null
                    e.method == t.evoTrade -> TradeEvolution(s, 0, e.target)
                    e.method == t.evoTradeItem -> TradeEvolution(s, e.param, e.target)
                    else -> null
                }
            }
        }
    }

    /** A u16 list from [p] to 0xFFFF (at most [max]). */
    private fun list(p: Long, step: Int, max: Int, each: (Long) -> Unit) {
        if (!inRom(p)) return
        for (i in 0 until max) {
            val a = p + i.toLong() * step
            if (!inRom(a + step) || u16a(a) == 0xFFFF) return
            each(a)
        }
    }

    /** Its level-up moves up to [level], its teachable list's (TMs, HMs, tutors), and its pre-evolutions'. */
    override fun learnable(species: Int, level: Int): Set<Int> {
        val out = HashSet<Int>()
        var s = species
        var guard = 0
        while (isSpecies(s) && guard++ < 4) {
            list(u32a(info(s) + t.levelUpOff), 4, 128) { a ->
                if (u16a(a + 2) <= level) u16a(a).takeIf { it in 1..lastMove }?.let { out += it }
            }
            list(u32a(info(s) + t.teachableOff), 2, 512) { a -> u16a(a).takeIf { it in 1..lastMove }?.let { out += it } }
            s = preEvolution[s]
        }
        return out
    }

    /** Its list's pointer is between the teachable list's and the evolutions' (older builds have none there). */
    override fun eggMoves(species: Int): Set<Int>? = if (t.evolutionsOff - t.teachableOff < 8) null else
        familyEggMoves(species, preEvolution) { s -> if (isSpecies(s)) EggMoves.list(u32a(info(s) + t.teachableOff + 4), rom::at) else emptyList() }

    private val regional: Set<Int> by lazy { (0 until t.regionalCount).map { u16a(t.regionalOrder + it.toLong() * t.regionalStride) }.toSet() }
    override fun inRegionalDex(species: Int): Boolean = nationalDex(species)?.let { it in regional } == true

    private companion object {
    }
}

/** [cfg]'s expansion tables (its pokedex's gSpeciesInfo, its items), with its gMovesInfo, which configs don't carry. */
fun expansionTables(
    cfg: com.pokedaisy.app.companion.data.NativeConfig, family: String, moves: Long, moveStride: Int,
    pocketIds: Map<Int, BagPocket>? = null,
    newerItems: Pair<Long, Int>? = null,
    /** Fields a game moved (TMT2's three types push the name to + 0x2E and the growth rate to + 0x17; its PP + 0x10). */
    nameOff: Int = 0x2C, growthOff: Int = 0x15, movePpOff: Int = 0x0E,
    plain: Boolean = false,
): ExpansionTables? {
    val dex = cfg.pokedex ?: return null
    val info = dex.expansion ?: return null
    val items = cfg.itemDescs ?: return null
    if (dex.regionalOrder == 0L || info.levelUpOff < 0 || info.teachableOff < 0 || info.evolutionsOff < 0) return null
    return ExpansionTables(
        family = family, speciesInfo = dex.speciesInfo, speciesStride = info.stride, speciesCount = dex.speciesCount,
        genderOff = info.genderOff, abilitiesOff = info.abilitiesOff, natDexOff = info.natDexOff,
        nameOff = nameOff, growthOff = growthOff, movePpOff = movePpOff,
        plain = plain, regionalStride = dex.regionalOrderStride,
        levelUpOff = info.levelUpOff, teachableOff = info.teachableOff, evolutionsOff = info.evolutionsOff,
        nationalCount = dex.nationalCount, regionalOrder = dex.regionalOrder, regionalCount = dex.regionalCount,
        moves = moves, moveStride = moveStride, items = items.base, itemStride = items.stride,
        pocketIds = pocketIds,
        evoRecord = dex.evoLayout?.record ?: 8,
        evoTrade = if (dex.evoLayout?.scheme == com.pokedaisy.app.companion.data.EvoScheme.EXPANSION_LAZARUS) 4 else 5,
        evoTradeItem = if (dex.evoLayout?.scheme == com.pokedaisy.app.companion.data.EvoScheme.EXPANSION_LAZARUS) 5 else 6,
        evoConditionsEnd = if (dex.evoLayout?.scheme == com.pokedaisy.app.companion.data.EvoScheme.EXPANSION_PARAMS) dex.evoLayout.conditionsEnd else 0,
        itemNamePtr = newerItems != null, itemPocketOff = if (newerItems != null) 0x0A else 0x2D, itemPocketShift = if (newerItems != null) 3 else 0,
        tmMoves = newerItems?.first ?: 0, tmCount = newerItems?.second ?: 100,
        abilityNames = dex.abilityNames, abilityNameStride = dex.abilityNameStride, abilityNameLength = dex.abilityNameLength,
    )
}
