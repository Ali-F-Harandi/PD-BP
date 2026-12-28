package com.pokedaisy.app.companion.data

/**
 * What a DS cart's Pokémon can have besides their level-up moves and machines: what they hatch with, and what the game's
 * tutors teach. Read from the player's own cart for the DEX's MOVES page ([NdsArt]) and the save editor's CHECK. Every table is
 * found by its shape, never at an address, so a cart in another language and a hack read the same way; one that isn't whole
 * gives null (not read), never half a list. The C save tools have the same reader (3ds/core/pd_ds_moves.c): change both.
 *
 * [eggs]: a species' own list by its id. [tutors]: by its personal record's number, in the games' order.
 */
class DsMoves(private val eggs: Map<Int, List<Int>>?, private val tutors: ((record: Int) -> List<Int>?)?) {
    fun eggs(species: Int): List<Int>? = eggs?.let { it[species].orEmpty() }
    fun tutors(record: Int): List<Int>? = tutors?.invoke(record)

    companion object {
        /** Gen 4's species words: this + the species id. */
        private const val SPECIES = 20000
        /** The last move id any of these carts has (Boundless Black 2's are under 1000). */
        private const val MAX_MOVE = 1023
        private const val DRAGON_GEN4 = 16

        /** The tutors no table lists: the three for the starters' last stages and the one for Dragon types. The Gen 4 carts'
         * scripts ask for these species and for either type; Gen 5's personal record has a bit for each (0x38). */
        private const val GRASS = 338
        private const val FIRE = 307
        private const val WATER = 308
        private const val DRACO = 434
        private val STARTERS = listOf(3, 154, 254, 389).associateWith { GRASS } + listOf(6, 157, 257, 392).associateWith { FIRE } +
            listOf(9, 160, 260, 395).associateWith { WATER }
        private val GEN5_SPECIAL = listOf(520, 519, 518, GRASS, FIRE, WATER, DRACO)

        /** Platinum's tutors: 38 of { u16 move, four shard prices, u16 0, u32 place }, then five bytes of bits a record. */
        private const val PT_MOVES = 38
        private const val PT_STEP = 12
        private const val PT_BITS = 5
        /** HeartGold / SoulSilver's: 52 of { u16 move, u8 Battle Points, u8 place }; the bits are a file of eight bytes a record. */
        private const val HG_MOVES = 52
        private const val HG_BITS = 8
        /** Black 2 / White 2's: four lists of { u32 move, u32 shards, u32 place in the list }, in the overlay's order, and which
         * of the record's four words (from 0x3C) has each one's bits. */
        private val B2_LISTS = intArrayOf(13, 15, 15, 17)
        private val B2_WORDS = intArrayOf(2, 0, 3, 1)

        /** Diamond, Pearl and Platinum: overlay 5 has the egg moves, and Platinum's the tutors. */
        fun diamondPlatinum(overlay5: ByteArray, personal: (Int) -> ByteArray?, records: Int, platinum: Boolean) = DsMoves(
            eggWords(overlay5),
            if (platinum) platinumTutors(overlay5, records)?.let { t -> { r -> withSpecial(t(r), r, personal(r)) } }
            else { r -> withSpecial(emptyList(), r, personal(r)) },
        )

        /** HeartGold, SoulSilver and hg-engine's hacks: [eggFiles] is `/a/2/2/9`'s members, [bits] `waza_oshie.bin`. */
        fun heartGold(eggFiles: List<ByteArray?>, overlay1: ByteArray?, bits: ByteArray?, personal: (Int) -> ByteArray?, records: Int) = DsMoves(
            heartGoldEggs(eggFiles),
            if (overlay1 == null || bits == null) null
            else heartGoldTutors(overlay1, bits, records)?.let { t -> { r -> withSpecial(t(r), r, personal(r)) } },
        )

        /** Black to White 2: [eggFiles] is `/a/1/2/3`'s members (the sequels' `/a/1/2/4`), [overlay36] the sequels' alone. */
        fun gen5(eggFiles: List<ByteArray?>, overlay36: ByteArray?, sequel: Boolean, personal: (Int) -> ByteArray?, records: Int) = DsMoves(
            counted(eggFiles),
            if (!sequel) { r -> personal(r)?.let(::special5) } else overlay36?.let { black2Tutors(it, personal, records) },
        )

        /** Species words and moves to 0xFFFF, from No.1's: anywhere in [b]. */
        internal fun eggWords(b: ByteArray): Map<Int, List<Int>>? {
            for (at in 0..b.size - 4 step 2) if (u16(b, at) == SPECIES + 1) eggWordsAt(b, at)?.let { return it }
            return null
        }

        private fun eggWordsAt(b: ByteArray, at: Int): Map<Int, List<Int>>? {
            val out = LinkedHashMap<Int, List<Int>>()
            var moves = ArrayList<Int>()
            for (o in at..b.size - 2 step 2) {
                val w = u16(b, o)
                when {
                    w == 0xFFFF -> return out.takeIf { it.size >= 100 }
                    // The game takes the first row it meets.
                    w > SPECIES -> { moves = ArrayList(); if (w - SPECIES !in out) out[w - SPECIES] = moves }
                    w in 1..MAX_MOVE -> if (w !in moves) moves.add(w)
                    else -> return null
                }
            }
            return null
        }

        private fun heartGoldEggs(files: List<ByteArray?>): Map<Int, List<Int>>? {
            if (files.size > 1) return rows(files.size) { s -> files[s]?.let { toEnd(it, 0, it.size / 2) } }   // Origin HeartGold's: a member a species
            val b = files.firstOrNull() ?: return null
            eggWords(b)?.let { return it }
            // Heartfelt Gold's hg-engine: 24 words a species, filled up with 0xFFFF (an id it doesn't use: zeros).
            return if (b.size % 48 == 0) rows(b.size / 48) { s -> toEnd(b, s * 48, 24).takeWhile { it != 0 } } else null
        }

        /** Gen 5's: a u16 count, then as many moves. */
        private fun counted(files: List<ByteArray?>): Map<Int, List<Int>>? = rows(files.size) { s ->
            val b = files[s]?.takeIf { it.size >= 2 } ?: return@rows emptyList()
            val n = u16(b, 0)
            if (b.size < 2 + n * 2) null else List(n) { u16(b, 2 + it * 2) }
        }

        private fun toEnd(b: ByteArray, at: Int, max: Int): List<Int> =
            (0 until max).asSequence().map { u16(b, at + it * 2) }.takeWhile { it != 0xFFFF }.toList()

        /** Every species' row; null = one isn't moves, or too few have any: not that table. */
        private fun rows(count: Int, row: (Int) -> List<Int>?): Map<Int, List<Int>>? {
            val out = HashMap<Int, List<Int>>()
            for (s in 1 until count) {
                val l = row(s) ?: return null
                if (l.any { it !in 1..MAX_MOVE }) return null
                if (l.isNotEmpty()) out[s] = l.distinct()
            }
            return out.takeIf { it.size >= 100 }
        }

        internal fun platinumTutors(b: ByteArray, records: Int): ((Int) -> List<Int>?)? {
            val size = PT_MOVES * PT_STEP
            fun entry(o: Int) = u16(b, o) in 1..MAX_MOVE && u16(b, o + 6) == 0 && u16(b, o + 10) == 0 && u16(b, o + 8) <= 2 &&
                (2..5).sumOf { u8(b, o + it) } in 1..99
            for (o in 0..b.size - size step 2) {
                if (!entry(o) || (1 until PT_MOVES).any { !entry(o + it * PT_STEP) }) continue
                val moves = List(PT_MOVES) { u16(b, o + it * PT_STEP) }
                if (moves.toSet().size != PT_MOVES) continue
                return bitRows(moves, b, o + size, PT_BITS, records - 3, records)
            }
            return null
        }

        internal fun heartGoldTutors(b: ByteArray, bits: ByteArray, records: Int): ((Int) -> List<Int>?)? {
            fun entry(o: Int) = u16(b, o) in 1..MAX_MOVE && u8(b, o + 3) <= 3 && u8(b, o + 2).let { it % 8 == 0 && it <= 64 && (it == 0) == (u8(b, o + 3) == 3) }
            for (o in 0..b.size - HG_MOVES * 4 step 2) {
                if (!entry(o) || (1 until HG_MOVES).any { !entry(o + it * 4) }) continue
                val moves = List(HG_MOVES) { u16(b, o + it * 4) }
                if (moves.toSet().size != HG_MOVES) continue
                return bitRows(moves, bits, 0, HG_BITS, bits.size / HG_BITS, records)
            }
            return null
        }

        /** [count] rows of bits from [at]: No.1's first. The egg and the Bad Egg (494, 495) have none in the original games, so
         * the forms' come two sooner; HG Reloaded's list has a row for every record. Bits past the last move: not this table. */
        private fun bitRows(moves: List<Int>, b: ByteArray, at: Int, size: Int, count: Int, records: Int): ((Int) -> List<Int>?)? {
            val skips = when (count) { records - 3 -> true; records - 1 -> false; else -> return null }
            if (at + count * size > b.size) return null
            fun has(row: Int, bit: Int) = (u8(b, at + row * size + bit / 8) shr (bit % 8)) and 1 != 0
            if ((0 until count).any { r -> (moves.size until size * 8).any { has(r, it) } }) return null
            return { record ->
                val row = when { record < 1 -> -1; !skips || record < 494 -> record - 1; record < 496 -> -1; else -> record - 3 }
                if (row !in 0 until count) null else moves.filterIndexed { i, _ -> has(row, i) }
            }
        }

        private fun black2Tutors(b: ByteArray, personal: (Int) -> ByteArray?, records: Int): ((Int) -> List<Int>?)? {
            val lists = black2Lists(b) ?: return null
            // Boundless Black 2 teaches more than the overlay lists: its bits go past them, so its tutors aren't read.
            for (r in 1 until records) {
                val p = personal(r)?.takeIf { it.size == 0x4C } ?: continue
                if (B2_WORDS.withIndex().any { (i, w) -> u32(p, 0x3C + w * 4) shr B2_LISTS[i] != 0L }) return null
            }
            return { record ->
                personal(record)?.takeIf { it.size == 0x4C }?.let { p ->
                    lists.flatMapIndexed { i, l -> l.filterIndexed { bit, _ -> (u32(p, 0x3C + B2_WORDS[i] * 4) shr bit) and 1L != 0L } } + special5(p).orEmpty()
                }
            }
        }

        /** The four lists, each with every place from 0 on once. */
        internal fun black2Lists(b: ByteArray): List<List<Int>>? {
            val total = B2_LISTS.sum() * 12
            next@ for (at in 0..b.size - total step 4) {
                if (u32(b, at) !in 1..MAX_MOVE || u32(b, at + 8) >= B2_LISTS[0]) continue
                val out = ArrayList<List<Int>>()
                var o = at
                for (n in B2_LISTS) {
                    var places = 0L
                    val moves = ArrayList<Int>()
                    for (i in 0 until n) {
                        val move = u32(b, o)
                        val place = u32(b, o + 8)
                        if (move !in 1..MAX_MOVE || u32(b, o + 4) > 99 || place >= n) continue@next
                        places = places or (1L shl place.toInt())
                        moves += move.toInt()
                        o += 12
                    }
                    if (places != (1L shl n) - 1) continue@next
                    out += moves
                }
                return out
            }
            return null
        }

        private fun special5(p: ByteArray): List<Int>? =
            if (p.size < 0x3C) null else GEN5_SPECIAL.filterIndexed { i, _ -> (u8(p, 0x38) shr i) and 1 != 0 }

        private fun withSpecial(list: List<Int>?, record: Int, p: ByteArray?): List<Int>? {
            if (list == null || p == null || p.size < 8) return list
            return list + listOfNotNull(STARTERS[record], DRACO.takeIf { u8(p, 6) == DRAGON_GEN4 || u8(p, 7) == DRAGON_GEN4 })
        }

        private fun u8(b: ByteArray, o: Int) = b[o].toInt() and 0xFF
        private fun u16(b: ByteArray, o: Int) = u8(b, o) or (u8(b, o + 1) shl 8)
        private fun u32(b: ByteArray, o: Int) = u16(b, o).toLong() or (u16(b, o + 2).toLong() shl 16)
    }
}
