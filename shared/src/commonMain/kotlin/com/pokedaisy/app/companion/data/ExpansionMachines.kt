package com.pokedaisy.app.companion.data

import kotlin.concurrent.Volatile

/**
 * What the TMs and HMs of a pokeemerald-expansion hack teach, by item id, read from its ROM ([PokedexTables.machineItems]):
 * its items are only "TM14", so the bag and the AREA map's item balls add the move, and LEARN knows the bag's TMs.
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

    /** The move item [itemId] teaches, as the game names it; null = not a machine here. */
    fun moveName(itemId: Int): String? = moves[itemId]?.let { lookupMove(it).name }

    /** "TM14" / "HM01", the item's own name, never translated. */
    fun label(itemId: Int): String = activeItemNames[itemId].orEmpty()

    fun hmMoves(): Set<Int> = moves.filterKeys { label(it).startsWith("HM") }.values.toSet()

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
