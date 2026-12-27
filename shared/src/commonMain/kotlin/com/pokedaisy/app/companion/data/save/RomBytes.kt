package com.pokedaisy.app.companion.data.save

/**
 * A ROM as a hack's [Gen3Rules] read it. Whole while the rules load; then [keepRead] keeps only the 4 KB pages they read
 * (a few hundred KB of a 32 MB ROM), so the editor can hold many hacks' rules at once (the game list, the collection, MISSING
 * and trades read every save in the library). Rules are made through [compact], which reads everything they answer first.
 */
class RomBytes(full: ByteArray) {
    val size: Int = full.size
    private var full: ByteArray? = full
    private val touched = BooleanArray((size + PAGE - 1) / PAGE)
    private var pages: Map<Int, ByteArray> = emptyMap()

    /** The whole ROM, only while the rules load (their table scans). */
    val whole: ByteArray get() = full ?: error("the ROM was let go; only the pages read are kept")

    operator fun get(i: Int): Byte {
        full?.let { touched[i ushr SHIFT] = true; return it[i] }
        return pages[i ushr SHIFT]?.get(i and (PAGE - 1)) ?: 0
    }

    fun u8(off: Int): Int = get(off).toInt() and 0xFF
    fun u16(off: Int): Int = u8(off) or (u8(off + 1) shl 8)
    fun u32(off: Int): Long = u16(off).toLong() or (u16(off + 2).toLong() shl 16)
    fun copy(off: Int, n: Int): ByteArray = ByteArray(n) { if (off + it < size) get(off + it) else 0 }

    /** [n] bytes from the address [addr] (0x08000000 = the ROM's start), fewer at its end; [EggMoves]' reader. */
    fun at(addr: Long, n: Int): ByteArray {
        val off = addr - 0x08000000L
        return if (off !in 0 until size) ByteArray(0) else copy(off.toInt(), minOf(n.toLong(), size - off).toInt())
    }

    /** Lets the whole ROM go, keeping the pages read so far. */
    fun keepRead() {
        val f = full ?: return
        pages = touched.indices.filter { touched[it] }.associateWith { f.copyOfRange(it * PAGE, minOf(size, (it + 1) * PAGE)) }
        full = null
    }

    val keptBytes: Int get() = pages.values.sumOf { it.size }

    companion object {
        private const val SHIFT = 12
        private const val PAGE = 1 shl SHIFT

        /**
         * [make]'s rules over [rom], every answer they give read once (every species, move, item and ability, each
         * learnset to level 100, every level's experience, the trade evolutions), then the ROM cut down to the pages that
         * took ([keepRead]).
         */
        fun <R : Gen3Rules> compact(rom: ByteArray, make: (RomBytes) -> R): R {
            val bytes = RomBytes(rom)
            val rules = make(bytes)
            val last = rules.lastMove
            val abilities = HashSet<Int>()
            for (s in 0..rules.eggSpecies + 1) {
                rules.speciesName(s); rules.nationalDex(s); rules.genderRatio(s); rules.baseStats(s); rules.inRegionalDex(s); rules.types(s)
                rules.abilities(s).let { abilities += it }
                for (level in 0..100) rules.expForLevel(s, level)
                rules.learnable(s, 100)
                rules.eggMoves(s)
            }
            for (a in abilities) rules.abilityName(a)
            for (m in 0..last + 1) { rules.moveName(m); rules.basePp(m); rules.moveType(m) }
            for (i in 0..2100) { rules.itemName(i); rules.pocketOf(i); rules.tmHmMove(i); rules.isHm(i); rules.isMail(i) }
            BagPocket.entries.forEach { rules.bagItems(it) }
            rules.tradeEvolutions
            rules.holdable()
            bytes.keepRead()
            return rules
        }
    }
}
