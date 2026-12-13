package com.pokedaisy.app.companion.data

/**
 * The move each TM / HM teaches in the running Game Boy game, by item id, for the bag's "TM01 MEGA PUNCH" (the games'
 * own PACK and ITEM lists print the move beside the number). Names come through [lookupMove], so they're in the game's
 * language and casing.
 *
 * Gen 1: the generated TechnicalMachines tables (`ItemDescriptionsTm*.kt`, gen_gen1_tables.py) say each machine's move by
 * name in the English tables it was read with; those names are mapped back to their ids there. Every language's Red /
 * Blue / Yellow teaches Yellow's moves (the carts' TechnicalMachines are English's bytes), so they read Yellow's.
 * Gen 2: the cart's own TMHMMoves ([Gen2DexTables.tmHmMoves], Polished Crystal's from its .sym), as the bag's
 * descriptions are read ([Gen2Dex.itemDescription]).
 */
object GbTmMoves {
    fun names(): Map<Int, String> = runCatching { ids() }.getOrDefault(emptyMap())
        .mapValues { lookupMove(it.value).name }

    /** Item id -> move id for the running game; empty when it isn't a Game Boy game or its tables aren't there. */
    fun ids(): Map<Int, Int> = when {
        activeGame.isGen1 -> gen1()
        activeGame.isGen2 -> gen2()
        else -> emptyMap()
    }

    private fun gen1(): Map<Int, Int> {
        val (text, moves) = when {
            activeGame.isPureRgb -> tmDescriptionsPureRgb to moveDataPureRgb
            activeGame == GameKind.BROWN -> tmDescriptionsBrown to moveDataBrown
            activeGame == GameKind.YELLOW_LEGACY -> tmDescriptionsYellowLegacy to moveDataYellowLegacy
            else -> tmDescriptionsYellow to moveDataYellow
        }
        return gen1Cache.getOrPut(text) { gen1Ids(text, moves) }
    }

    private val gen1Cache = LockedMap<Map<Int, String>, Map<Int, Int>>()

    /** "Teaches CUT to a POKéMON." -> CUT's id in [moves]. */
    internal fun gen1Ids(text: Map<Int, String>, moves: Map<Int, MoveInfo>): Map<Int, Int> {
        val byName = moves.entries.groupBy({ it.value.name }, { it.key }).mapValues { it.value.min() }
        return text.mapNotNull { (item, line) ->
            val name = line.removePrefix("Teaches ").substringBefore(" to a ")
            byName[name]?.let { item to it }
        }.toMap()
    }

    private fun gen2(): Map<Int, Int> {
        val t = activeGen2.pokedex?.gen2 ?: return emptyMap()
        val rom = Gen1Dex.rom ?: return emptyMap()
        val (bank, addr) = t.polished?.let { a -> (a[24] shr 16) to (a[24] and 0xFFFF) } ?: t.tmHmMoves
        val at = if (bank == 0) addr else bank * 0x4000 + (addr - 0x4000)
        return t.tmItems.withIndex().mapNotNull { (i, item) ->
            val move = rom.getOrNull(at + i)?.toInt()?.and(0xFF) ?: return@mapNotNull null
            if (move == 0) null else item to move
        }.toMap()
    }
}
