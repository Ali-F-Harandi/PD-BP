package com.pokedaisy.app.companion.data

import kotlin.concurrent.Volatile

/**
 * Each move's accuracy, PP and priority in a game on pokeemerald-expansion, read from the ROM's gMovesInfo (the table
 * [MoveSplit] reads the categories from, and only where that one checked out), so [moveStats] has them for the damage
 * ranges and the move advice as well as the move page ([MoveTexts], which reads what the move does).
 * Every build keeps accuracy in the low 7 bits at +0x0C (0 = never misses) and PP at +0x0E; the priority's 4 signed
 * bits move with the build's target field, so their place is learned from moves whose sign never changes. Hacks
 * rebalance the rest, so a table is taken on its shape (every accuracy up to 100, every PP up to 64), not on values.
 */
class ExpansionMoveFacts private constructor(private val stats: Array<MoveStats?>) {
    /** Move [id]'s facts; the effect stays empty (every build numbers them its own way: [ExpansionMoveEffects]). */
    fun stats(id: Int): MoveStats? = if (id > 0) stats.getOrNull(id) else null

    companion object {
        /** The running game's (from the Poller, once per game); null for a game without an expansion move table. */
        @Volatile
        var current: ExpansionMoveFacts? = null
            private set

        fun use(f: ExpansionMoveFacts?) {
            current = f
        }

        /** Reads [count] moves' facts from gMovesInfo at [base] ([stride] bytes an entry); null when it doesn't look
         *  like one. */
        fun read(reader: MemoryReader, base: Long, stride: Int, count: Int): ExpansionMoveFacts? {
            if (base <= 0L || stride < PP_OFF + 1 || count <= PLAIN.max()) return null
            val b = runCatching { reader.readCoreMemory(base, count * stride) }.getOrNull() ?: return null
            fun at(id: Int, off: Int) = b[id * stride + off].toInt() and 0xFF
            // An empty slot (no PP) has no facts; any other that breaks the shape means this isn't the layout.
            val used = (1 until count).filter { at(it, PP_OFF) > 0 }
            if (used.size * 10 < count * 8 || used.any { at(it, ACCURACY_OFF) and 0x7F > 100 || at(it, PP_OFF) > 64 }) return null
            fun nibble(id: Int, bit: Int) = ((at(id, bit / 8) ushr (bit % 8) and 0xF) xor 8) - 8
            val priority = ((PP_OFF + 1) * 8 until stride * 8 step 4).filter { bit ->
                PLAIN.all { nibble(it, bit) == 0 } && FIRST.all { nibble(it, bit) > 0 } && LAST.all { nibble(it, bit) < 0 }
            }.singleOrNull()
            val stats = arrayOfNulls<MoveStats>(count)
            for (id in used) stats[id] = MoveStats(
                "", at(id, ACCURACY_OFF) and 0x7F, at(id, PP_OFF), 0, priority?.let { nibble(id, it) } ?: 0,
            )
            return ExpansionMoveFacts(stats)
        }

        private const val ACCURACY_OFF = 0x0C
        private const val PP_OFF = 0x0E

        /** Tackle, Surf, Thunderbolt; Quick Attack, Protect, ExtremeSpeed; Whirlwind, Counter, Roar, Vital Throw. */
        private val PLAIN = listOf(33, 57, 85)
        private val FIRST = listOf(98, 182, 245)
        private val LAST = listOf(18, 68, 46, 233)
    }
}
