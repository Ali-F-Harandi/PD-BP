package com.pokedaisy.app.companion.data

import com.pokedaisy.app.companion.kits.KitNames

/**
 * A game kit's own names and the data behind them ([KitNames]), read from the running ROM once when its game starts:
 * laid over its base game's like a hack's generated tables ([HackText], set as [emeraldHack] / [fireRedHack] by the
 * Poller). A name the ROM's table leaves empty or that doesn't read as text is left out (the base game's stays).
 */
object KitText {
    private const val BASE_STRIDE = 28
    private const val MOVE_STRIDE = 12
    private const val ITEM_NAME = 14

    fun read(c: MemoryReader, n: KitNames): HackText {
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
        fun names(at: Long, count: Int, stride: Int, len: Int): Map<Int, String> {
            if (at == 0L || count == 0) return emptyMap()
            val raw = bytes(at, count * stride)
            val out = HashMap<Int, String>()
            for (i in 1 until count) {
                val s = Gen3Text.decode(raw, i * stride, len).trim()
                if (s.isNotEmpty() && Gen3Text.UNKNOWN !in s) out[i] = s
            }
            return out
        }
        val species = names(n.species, n.speciesCount, n.speciesNameLength, n.speciesNameLength)
        val types = HashMap<Int, SpeciesTypes>()
        var growth: ByteArray? = null
        if (n.baseStats != 0L && n.speciesCount > 0) {
            val base = bytes(n.baseStats, n.speciesCount * BASE_STRIDE)
            for (s in 1 until n.speciesCount) {
                types[s] = SpeciesTypes(base[s * BASE_STRIDE + 6].toInt() and 0xFF, base[s * BASE_STRIDE + 7].toInt() and 0xFF)
            }
            growth = ByteArray(n.speciesCount) { s -> base[s * BASE_STRIDE + 19] }
        }
        val moveNames = names(n.moves, n.moveCount, n.moveNameLength, n.moveNameLength)
        val moves = HashMap<Int, MoveInfo>()
        if (n.moveCount > 0) {
            val battle = if (n.battleMoves != 0L) bytes(n.battleMoves, n.moveCount * MOVE_STRIDE) else null
            for (m in 1 until n.moveCount) {
                val name = moveNames[m] ?: moveData[m]?.name ?: continue
                val o = m * MOVE_STRIDE
                moves[m] = if (battle != null) MoveInfo(name, battle[o + 2].toInt() and 0xFF, battle[o + 1].toInt() and 0xFF)
                    else moveData[m]?.copy(name = name) ?: MoveInfo(name, 0)
            }
        }
        val items = names(n.items, n.itemCount, n.itemStride, ITEM_NAME)
        val chart = if (n.typeChart != 0L) RandomizedRetail.typeChart(bytes(n.typeChart, 0x400)) else null
        return HackText(
            species = species, types = types, moves = moves, items = items, mapSecs = emptyMap(),
            typeChart = chart?.takeIf { it.isNotEmpty() }, ownCase = n.mixedCase, growthRates = growth,
        )
    }
}
