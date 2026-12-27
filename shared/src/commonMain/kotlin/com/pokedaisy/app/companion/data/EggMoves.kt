package com.pokedaisy.app.companion.data

/**
 * The moves a Pokémon can have besides its level-up moves and machines: what it can hatch with, and what the original
 * games' tutors teach. Read from the player's ROM ([DexDetails]' MOVES page) or a save's own rules (CHECK).
 */
object EggMoves {
    /** gEggMoves' species words: this + the species id. */
    private const val SPECIES = 20000
    private const val CHUNK = 0x1000
    private const val MAX_WORDS = 40000
    private const val MAX_MOVE = 2000

    /**
     * A GBA game's gEggMoves by species id, found by the first of [pointers] (addresses of the word that points at it)
     * that leads to a well-formed table; null = none does. [read] gives n bytes from an address.
     */
    fun gba(pointers: List<Long> = EGG_MOVE_POINTERS, read: (Long, Int) -> ByteArray): Map<Int, List<Int>>? =
        pointers.firstNotNullOfOrNull { p -> runCatching { table(u32(read(p, 4), 0), read) }.getOrNull() }

    /** BULBASAUR's row first, at least a hundred species, every word a species or a move, 0xFFFF at the end. */
    private fun table(at: Long, read: (Long, Int) -> ByteArray): Map<Int, List<Int>>? {
        if (at % 2 != 0L || !Gfx.inRom(at) || u16(read(at, 2), 0) != SPECIES + 1) return null
        val out = LinkedHashMap<Int, List<Int>>()
        var moves = ArrayList<Int>()
        var count = 0
        var words = 0
        while (words < MAX_WORDS) {
            val chunk = read(at + words * 2L, CHUNK)
            if (chunk.size < 2) return null
            for (i in 0 until chunk.size / 2) {
                val w = u16(chunk, i * 2)
                when {
                    w == 0xFFFF -> return out.takeIf { it.size >= 100 && count >= it.size * 2 }
                    w > SPECIES -> {
                        moves = ArrayList()
                        // The game takes the first row it meets.
                        if (w - SPECIES !in out) out[w - SPECIES] = moves
                    }
                    w in 1..MAX_MOVE -> { if (w !in moves) moves.add(w); count++ }
                    else -> return null
                }
            }
            words += chunk.size / 2
        }
        return null
    }

    /** A pokeemerald-expansion species' own list at [ptr]: moves up to 0xFFFF (or 0). */
    fun list(ptr: Long, read: (Long, Int) -> ByteArray): List<Int> {
        if (ptr % 2 != 0L || !Gfx.inRom(ptr)) return emptyList()
        val raw = read(ptr, 2 * 64)
        return (0 until raw.size / 2).map { u16(raw, it * 2) }.takeWhile { it != 0xFFFF && it != 0 }.distinct()
    }

    /**
     * Gold, Silver and Crystal's EggMovePointers (bank 8: a word per species, the lists right behind it, each ending 0xFF),
     * by species - 1; null = not there. IVYSAUR and VENUSAUR share the empty list.
     */
    fun gameBoyColor(rom: ByteArray, count: Int = 251): List<List<Int>>? {
        val bank = 8 * 0x4000
        if (rom.size < bank + 0x4000) return null
        fun u8(o: Int) = rom[bank + o].toInt() and 0xFF
        fun word(o: Int) = u8(o) or (u8(o + 1) shl 8)
        fun list(p: Int): List<Int>? {
            if (p !in 0x4000..0x7FFF) return null
            val out = ArrayList<Int>()
            for (o in p - 0x4000 until 0x4000) { if (u8(o) == 0xFF) return out; if (u8(o) == 0 || out.size > 40) return null; out += u8(o) }
            return null
        }
        for (o in 0 until 0x4000 - count * 2) {
            if (word(o) != 0x4000 + o + count * 2 || word(o + 2) != word(o + 4) || word(o + 2) == word(o)) continue
            val all = (0 until count).map { list(word(o + it * 2)) }
            if (all.none { it == null } && all[0]!!.isNotEmpty() && all[1]!!.isEmpty()) return all.map { it!!.distinct() }
        }
        return null
    }

    /** What the original games' tutors can teach [species] (a species id), in the games' order; null = not that kind of
     * game, or its tables aren't where they were. */
    fun tutors(species: Int, read: (Long, Int) -> ByteArray): List<Int>? =
        TUTOR_POINTERS_FIRERED.firstNotNullOfOrNull { tutorsAt(it, 0x4C, 15, 2, species, read) }
            ?.let { it + CAPE_BRINK.filterKeys { s -> s == species }.values }
            ?: TUTOR_POINTERS_EMERALD.firstNotNullOfOrNull { tutorsAt(it, 0x24, 30, 4, species, read) }

    /** FireRed / LeafGreen's Cape Brink tutor, in the code rather than the table (CanLearnTutorMove). */
    private val CAPE_BRINK = mapOf(3 to 338, 6 to 307, 9 to 308)

    private fun tutorsAt(pointer: Long, step: Int, count: Int, bytes: Int, species: Int, read: (Long, Int) -> ByteArray): List<Int>? = runCatching {
        val moves = u32(read(pointer, 4), 0)
        if (!Gfx.inRom(moves) || u32(read(pointer + step, 4), 0) != moves + count * 2) return null
        val raw = read(moves, count * 2)
        val all = List(count) { u16(raw, it * 2) }
        if (all.any { it !in 1..MAX_MOVE } || all.toSet().size != count || species !in 1 until RETAIL_SPECIES) return null
        val bits = read(moves + count * 2 + species.toLong() * bytes, bytes)
        all.filterIndexed { i, _ -> (bits[i / 8].toInt() shr (i % 8)) and 1 != 0 }
    }.getOrNull()

    private const val RETAIL_SPECIES = 412

    private fun u16(b: ByteArray, o: Int) = (b[o].toInt() and 0xFF) or ((b[o + 1].toInt() and 0xFF) shl 8)
    private fun u32(b: ByteArray, o: Int) = u16(b, o).toLong() or (u16(b, o + 2).toLong() shl 16)
}
