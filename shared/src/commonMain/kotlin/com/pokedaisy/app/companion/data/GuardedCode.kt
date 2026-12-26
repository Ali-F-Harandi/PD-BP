package com.pokedaisy.app.companion.data

import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized
import okio.Path

/**
 * The parts of its own code a hack checks while it runs: a list of (function, checksum, length) in the ROM. A game that
 * finds one of them changed stops on a screen of its own, so a game option whose patch would land in one isn't offered there
 * (GameOptions drops it: the row says N/A). What a hack's author guards stays as they made it: nothing here works around the
 * check, the list is only read to keep out of its way.
 *
 * Generation 3 Evolved 1.1.6 and later: 94 functions, StandardWildEncounter and handleballthrow's catch roll among them
 * (1.1.7's list at 0x08816824; with ALWAYS CATCH's one halfword in, the game stopped at its start, headless).
 *
 * The list is told by its shape: [MIN] entries in a row or more, each a code address, a word and a length of whole words, the
 * lengths and the addresses mostly different and most of them where code is (a font's or a sprite set's table repeats them).
 */
object GuardedCode {
    private const val ROM_BASE = 0x08000000L
    private const val MIN = 16
    /** Code sits in the ROM's first megabytes in every GBA game here; a list may name a table further up too. */
    private const val CODE_END = 0x400000
    private const val DATA_END = 0x800000
    private const val LONGEST = 0x4000

    private val cache = HashMap<String, List<LongRange>>()
    private val lock = SynchronizedObject()

    /** The guarded places of [rom], as bus addresses; none in nearly every game. Reads the file: off the UI thread; cached
     * per file. */
    fun find(rom: Path): List<LongRange> {
        val key = fileKey(rom)
        synchronized(lock) { cache[key]?.let { return it } }
        val found = runCatching { withRomFile(rom) { find(FileLittleEndian(it)) } }.getOrDefault(emptyList())
        synchronized(lock) { cache[key] = found }
        return found
    }

    fun find(rom: LittleEndianReader): List<LongRange> {
        // Only a pokeemerald-expansion build is known to have one: every other game skips the pass over its ROM.
        if (!AlwaysCatch.isExpansion(rom)) return emptyList()
        val out = ArrayList<LongRange>()
        // An entry is three words, so each of the three ways to line them up has its own run.
        val runs = Array(3) { ArrayList<LongRange>() }
        fun close(run: ArrayList<LongRange>) {
            if (run.size >= MIN && run.mapTo(HashSet()) { it.last - it.first }.size >= MIN / 2 &&
                run.mapTo(HashSet()) { it.first }.size >= run.size * 3 / 4 &&
                run.count { it.first < ROM_BASE + CODE_END } >= run.size * 3 / 4
            ) out += run
            run.clear()
        }
        var o = 0
        val end = rom.limit() - 12
        while (o <= end) {
            val run = runs[o / 4 % 3]
            val at = (rom.getInt(o).toLong() and 0xFFFFFFFFL) - ROM_BASE
            val len = if (at in 0x200 until DATA_END && at % 2 == 0L) rom.getInt(o + 8) else 0
            if (len in 4 until LONGEST && len % 4 == 0) run += ROM_BASE + at until ROM_BASE + at + len
            else if (run.isNotEmpty()) close(run)
            o += 4
        }
        runs.forEach(::close)
        return out
    }

    /** Whether any of [writes] changes a guarded place. */
    fun touched(guarded: List<LongRange>, writes: List<InstantText.Write>?): Boolean =
        guarded.isNotEmpty() && writes != null &&
            writes.any { w -> guarded.any { it.first < w.addr + w.value.size && w.addr <= it.last } }
}
