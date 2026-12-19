package com.pokedaisy.app.companion.data

import com.pokedaisy.app.companion.kits.KitMap
import com.pokedaisy.app.companion.kits.KitNames

/**
 * A game kit's own names and the data behind them ([KitNames]), read from the running ROM once when its game starts:
 * laid over its base game's like a hack's generated tables ([HackText], set as [emeraldHack] / [fireRedHack] by the
 * Poller, or as [kitOverlay] over a game whose kind has tables of its own). A name the ROM's table leaves empty, or that
 * doesn't read as text, is left out (the base game's stays). A pointer that isn't into the ROM reads nothing.
 */
object KitText {
    private val SPACES = Regex("\\s+")

    /** [n]'s names from the ROM [c] reads; with a `[map]` ([map]) its places' boxes on that map too. */
    fun read(c: MemoryReader, n: KitNames, map: KitMap? = null): HackText {
        fun bytes(at: Long, len: Int): ByteArray {
            val out = ByteArray(len)
            var off = 0
            while (off < len) {
                val k = minOf(4096, len - off)
                c.readCoreMemory(at + off, k).copyInto(out, off)
                off += k
            }
            return out
        }
        fun u8(b: ByteArray, o: Int) = b[o].toInt() and 0xFF
        fun u32(b: ByteArray, o: Int) = u8(b, o).toLong() or (u8(b, o + 1).toLong() shl 8) or
            (u8(b, o + 2).toLong() shl 16) or (u8(b, o + 3).toLong() shl 24)
        // Single spaces, as the app's own tables have them.
        fun text(raw: ByteArray, o: Int, len: Int): String? =
            Gen3Text.decode(raw, o, len).replace(SPACES, " ").trim()
                .takeIf { it.isNotEmpty() && Gen3Text.UNKNOWN !in it }
        fun textAt(p: Long, len: Int): String? =
            if (p !in 0x08000000L..0x09FFFFFFL) null else text(bytes(p, len), 0, len)
        /** Names of [count] records of [stride] bytes from [at]: the name at [nameAt] in each, or a pointer to it. */
        fun names(at: Long, count: Int, stride: Int, nameAt: Int, len: Int, pointer: Boolean, first: Int = 1): Map<Int, String> {
            if (at == 0L || count == 0) return emptyMap()
            val raw = bytes(at, count * stride)
            val out = HashMap<Int, String>()
            for (i in first until count) {
                val o = i * stride + nameAt
                (if (pointer) textAt(u32(raw, o), len) else text(raw, o, len))?.let { out[i] = it }
            }
            return out
        }
        val species = names(n.species, n.speciesCount,
            n.speciesStride.takeIf { it > 0 } ?: if (n.speciesPointers) 4 else n.speciesNameLength, n.speciesNameAt,
            n.speciesNameLength, n.speciesPointers)
        val types = HashMap<Int, SpeciesTypes>()
        var growth: ByteArray? = null
        var gender: IntArray? = null
        if (n.baseStats != 0L && n.speciesCount > 0) {
            val s = n.baseStatsStride
            val base = bytes(n.baseStats, n.speciesCount * s)
            for (id in 1 until n.speciesCount) types[id] = SpeciesTypes(u8(base, id * s + n.typesAt), u8(base, id * s + n.typesAt + 1))
            growth = ByteArray(n.speciesCount) { id -> base[id * s + n.growthAt] }
            if (n.genderAt >= 0) gender = IntArray(n.speciesCount) { id -> u8(base, id * s + n.genderAt) }
        }
        val moveNames = names(n.moves, n.moveCount, n.moveStride.takeIf { it > 0 } ?: if (n.movePointers) 4 else n.moveNameLength,
            n.moveNameAt, n.moveNameLength, n.movePointers)
        val moves = HashMap<Int, MoveInfo>()
        if (n.moveCount > 0) {
            val s = n.battleMovesStride
            val battle = if (n.battleMoves != 0L) bytes(n.battleMoves, n.moveCount * s) else null
            for (m in 1 until n.moveCount) {
                val name = moveNames[m] ?: moveData[m]?.name ?: continue
                val o = m * s
                val bits = if (n.movePacked && battle != null) u8(battle, o + n.typeAt) or (u8(battle, o + n.typeAt + 1) shl 8) else 0
                moves[m] = if (battle != null && n.movePacked) MoveInfo(name, bits and 0x1F, bits ushr 7)
                    else if (battle != null) MoveInfo(name, u8(battle, o + n.typeAt), u8(battle, o + n.powerAt))
                    else moveData[m]?.copy(name = name) ?: MoveInfo(name, 0)
            }
        }
        val items = names(n.items, n.itemCount, n.itemStride, n.itemNameAt, n.itemNameLength, n.itemNamePointer)
        val chart = if (n.typeChart != 0L) RandomizedRetail.typeChart(bytes(n.typeChart, 0x400)) else null
        val places = if (!n.hasMapSections) emptyMap() else names(n.mapSections, n.mapSectionCount, n.mapSectionStride,
            n.mapSectionNameAt, n.mapSectionNameLength, n.mapSectionNamePointer, first = 0)
            .mapKeys { (i, _) -> n.mapSectionFirst + i }
        return HackText(
            species = species, types = types, moves = moves, items = items, mapSecs = places,
            typeNames = n.typeNames, typeChart = chart?.takeIf { it.isNotEmpty() }, genderRatios = gender, ownCase = n.mixedCase,
            growthRates = growth, mapSecBoxes = map?.let { KitRegionMaps.boxes(c, n, it, places) }.orEmpty(),
        )
    }
}
