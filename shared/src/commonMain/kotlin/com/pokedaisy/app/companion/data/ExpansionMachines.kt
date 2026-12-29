package com.pokedaisy.app.companion.data

import kotlin.concurrent.Volatile

/**
 * What the TMs and HMs of a pokeemerald-expansion hack teach, by item id, read from its ROM ([PokedexTables.machineItems]),
 * or from its items' names where those say it (SoulGold's "TM13 Ice Beam": every build, wherever its table is). Items that are
 * only "TM14" get the move added in the bag and on the AREA map's item balls, and LEARN knows the bag's TMs.
 */
object ExpansionMachines {
    private const val MAX = 200
    /** Every build has at least the original games' 50 TMs: fewer rising pairs are some other data. */
    private const val MIN = 50

    @Volatile
    private var held: Pair<GameKind, Map<Int, Int>>? = null

    /** The running game's, item id to move id (from the Poller, once per game); empty for a game without the table. Kept
     * with its game: a 3DS or PC game started next doesn't go through the Poller. */
    val moves: Map<Int, Int> get() = held?.takeIf { it.first == activeGame }?.second.orEmpty()

    fun use(m: Map<Int, Int>?) {
        held = m?.let { activeGame to it }
    }

    val known: Boolean get() = moves.isNotEmpty()

    /** The move item [itemId] teaches, as the game names it; null = not a machine here, or its own name says the move already. */
    fun moveName(itemId: Int): String? = moves[itemId]?.takeIf { ' ' !in activeItemNames[itemId].orEmpty() }?.let { lookupMove(it).name }

    /** "TM14" / "HM01", the item's own name (without the move, where it has that too), never translated. */
    fun label(itemId: Int): String = activeItemNames[itemId].orEmpty().substringBefore(' ')

    fun hmMoves(): Set<Int> = moves.filterKeys { label(it).startsWith("HM") }.values.toSet()

    // SoulGold names its tenth "TM Hidden Power", with no number.
    private val NAMED = Regex("(?:TM|HM)\\d* (.+)")

    /** Item id to move id by the items' names ("TM13 Ice Beam"), those that name one of the game's moves (its "TM Case" doesn't);
     * null for a game that doesn't name them so. Checked against the ROM's own table (SoulGoldSummaryTest) for each game let in here. */
    fun byName(): Map<Int, Int>? {
        if (activeGame != GameKind.SOULGOLD) return null
        // Case aside: the item "TM.. Will-o-Wisp" is the move Will-O-Wisp.
        val ids = activeMoveData.entries.associate { it.value.name.lowercase() to it.key }
        val named = activeItemNames.entries.sortedBy { it.key }.mapNotNull { (item, name) -> NAMED.matchEntire(name)?.let { item to it.groupValues[1].lowercase() } }
        return named.mapNotNull { (item, move) -> ids[move]?.let { item to it } }.toMap().takeIf { it.size >= MIN }
    }

    /** Item id to move id. Null when the place doesn't hold the table: item ids that rise, each with a move the game has. */
    fun read(t: PokedexTables, rd: (Long, Int) -> ByteArray): Map<Int, Int>? {
        if (t.machineItems == 0L) return null
        val raw = runCatching { rd(t.machineItems, MAX * 4) }.getOrNull() ?: return null
        val out = LinkedHashMap<Int, Int>()
        var before = 0
        for (i in 0 until raw.size / 4) {
            val item = u16le(raw, i * 4)
            if (item == 0) return out.takeIf { it.size >= MIN }
            val move = u16le(raw, i * 4 + 2)
            if (item <= before || move == 0 || move !in activeMoveData) return null
            out[item] = move
            before = item
        }
        return null
    }
}
