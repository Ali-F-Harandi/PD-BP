package com.pokedaisy.app.n3ds

import java.io.File

/**
 * Three tables a 3DS Pokémon game keeps in its code, not in an archive (found in the X, Omega Ruby and Sun carts
 * 2026-12-04, by their contents so another revision's addresses don't matter):
 * - the machines' moves: a u16 a machine in the items' order (X / Y five HMs, Omega Ruby / Alpha Sapphire seven, Sun /
 *   Moon none), handed out as TM01 to TM100 and then the HMs: the order of a species' personal record's bits (+0x28,
 *   16 bytes).
 * - which picture of the item icon archive an item draws: a u32 an item (item 0 the
 *   blank last-but-one picture, then 0, 1, 2 ... for the first items).
 * - the species whose forms the Pokédex keeps (X / Y, Omega Ruby / Alpha Sapphire): species, how many forms, and whether
 *   they're Mega Evolutions, a u16 each, up to a zero.
 */
object Gen6Code {
    class Tables(
        /** A machine's move: index 0 = TM01. Empty = not found. */
        val machines: List<Int>,
        /** An item's picture in [N3dsLayout.itemIconPath]; null = not found (or this game has none mapped). */
        val itemIcons: IntArray?,
        /** The species whose forms the Pokédex keeps, in its order, each with how many. Empty = not found. */
        val dexForms: List<Pair<Int, Int>> = emptyList(),
    )

    private val cache = HashMap<String, Tables>()

    fun load(cart: File, layout: N3dsLayout, items: Int, iconFiles: Int): Tables? = synchronized(cache) {
        val key = "${cart.absolutePath}:${cart.length()}"
        cache[key] ?: runCatching {
            val raw = N3dsImage(cart).use { it.readExe(".code") } ?: return@runCatching null
            // Stored packed or plain (the extended header says which): the tables are looked for in both.
            val plain = find(raw, layout.family, items, iconFiles)
            if (plain.machines.isNotEmpty()) plain
            else find(runCatching { N3dsImage.unpackCode(raw) }.getOrNull() ?: return@runCatching plain, layout.family, items, iconFiles)
        }.getOrNull()?.also { cache[key] = it }
    }

    /** How many machines a family has: a hundred TMs and its HMs. */
    fun machineCount(family: N3dsLayout.Family): Int = when (family) {
        N3dsLayout.Family.XY -> 105
        N3dsLayout.Family.ORAS -> 107
        N3dsLayout.Family.SM -> 100
    }

    /** The bag item of machine [index] (0 = TM01): TM01-92 328.., TM93-95 618.., TM96-100 690.., the HMs 420.. (Omega
     * Ruby / Alpha Sapphire's HM07 came later: 737). */
    fun machineItem(index: Int): Int = when {
        index < 92 -> 328 + index
        index < 95 -> 618 + index - 92
        index < 100 -> 690 + index - 95
        index == 106 -> 737
        else -> 420 + index - 100
    }

    /** The code's list is in the items' order (TM01-92, the first HMs, TM93-100, then a later HM): put as the personal
     * records' bits are, every TM and then the HMs. */
    private fun ordered(raw: List<Int>, family: N3dsLayout.Family): List<Int> = when (family) {
        N3dsLayout.Family.XY -> raw.subList(0, 92) + raw.subList(97, 105) + raw.subList(92, 97)
        N3dsLayout.Family.ORAS -> raw.subList(0, 92) + raw.subList(98, 106) + raw.subList(92, 98) + raw.subList(106, 107)
        N3dsLayout.Family.SM -> raw
    }

    /** "TM06" / "HM01" for machine [index]. */
    fun machineLabel(index: Int): String = if (index < 100) "TM" + (index + 1).toString().padStart(2, '0') else "HM" + (index - 99).toString().padStart(2, '0')

    fun find(code: ByteArray, family: N3dsLayout.Family, items: Int, iconFiles: Int): Tables {
        fun u16(o: Int) = (code[o].toInt() and 0xFF) or ((code[o + 1].toInt() and 0xFF) shl 8)
        fun u32(o: Int) = u16(o) or (u16(o + 2) shl 16)
        val count = machineCount(family)
        var machines = emptyList<Int>()
        var icons: IntArray? = null
        var o = 0
        // TM02 to TM06 are the same five moves in all three families (TM01 isn't).
        while (o + 2 * count <= code.size && machines.isEmpty()) {
            if (u16(o + 2) == 337 && u16(o + 4) == 473 && u16(o + 6) == 347 && u16(o + 8) == 46 && u16(o + 10) == 92) {
                val list = List(count) { u16(o + 2 * it) }
                if (list.all { it in 1..1000 }) machines = ordered(list, family)
            }
            o += 2
        }
        if (iconFiles > 16 && items > 16) {
            o = 0
            scan@ while (o + 4 * items <= code.size) {
                if (u32(o + 4) == 0 && u32(o + 8) == 1 && u32(o + 12) == 2) {
                    var ok = u32(o) in 0 until iconFiles
                    var i = 1
                    while (ok && i <= 16) { ok = u32(o + 4 * i) == i - 1; i++ }
                    if (ok) {
                        val table = IntArray(items) { u32(o + 4 * it) }
                        if (table.all { it in 0 until iconFiles }) { icons = table; break@scan }
                    }
                }
                o += 4
            }
        }
        return Tables(machines, icons, dexForms(code))
    }

    /** Unown's 28 forms come first and Deoxys' four after them. */
    private fun dexForms(code: ByteArray): List<Pair<Int, Int>> {
        fun u16(o: Int) = (code[o].toInt() and 0xFF) or ((code[o + 1].toInt() and 0xFF) shl 8)
        var o = 0
        while (o + 10 <= code.size) {
            if (u16(o) == 201 && u16(o + 2) == 28 && u16(o + 4) == 0 && u16(o + 6) == 386 && u16(o + 8) == 4) {
                return generateSequence(o) { it + 6 }.takeWhile { it + 6 <= code.size && u16(it) != 0 }.map { u16(it) to u16(it + 2) }.toList()
            }
            o += 2
        }
        return emptyList()
    }
}
