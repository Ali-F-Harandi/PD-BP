package com.pokedaisy.app.companion.data

import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized
import okio.Path

/**
 * SKIP NICKNAMES (SETTINGS > GAMEPLAY > QUALITY OF LIFE): "Give a nickname?" is answered with NO and never shown, a game
 * option like EASY FISHING (the engine's applyTmPatch, all or none). Three places ask, each found by its own shape, no
 * address or language per game:
 *
 *  - **After a catch** ([catchSites], needed): the battle script's `printstring GIVENICKNAME; waitstate; setbyte
 *    gBattleCommunication, 0; trygivecaughtmonnick`. The question becomes three more `waitstate`s and the byte starts at 4,
 *    Cmd_trygivecaughtmonnick's own step after a NO: it still tells a full party from one with room, so the "sent to the PC"
 *    message stays. SoulGold asks "What would you like to do with X?" there instead, a menu with the party and the summary in
 *    it whose step 4 isn't a NO (played: the name came out blank), so its catch is left alone ([Sites.menu]). The expansion numbers these commands anew, so they're told by how they repeat: the Pokédex page's
 *    `printstring; waitstate; setbyte` right before, and the way out to `givecaughtmon; setbyte gBattleOutcome, CAUGHT`.
 *  - **After a gift** ([giftSites]): the field scripts' `msgbox TEXT, YESNO; goto_if VAR_RESULT ...` whose YES way fades to
 *    black and runs a `special; waitstate` with VAR_0x8004 set on the way (the slot just filled: the Name Rater's was picked
 *    by hand, so it stays). The msgbox becomes `setvar VAR_RESULT, NO`.
 *  - **After an egg hatches** ([eggTable]): CB2_EggHatch's switch, whose steps for the question go to its fade out and its
 *    way back to the field instead.
 *
 * A Game Boy cart's is [GbGamePatches]'.
 */
object SkipNicknames {
    private const val ROM_BASE = 0x08000000L
    private const val WINDOW = 1 shl 16
    private const val OVERLAP = 160

    private val cache = HashMap<String, InstantText.Patch?>()
    private val lock = SynchronizedObject()

    /** The patch, or null where the catch's question isn't found. Reads the file: off the UI thread; cached per file. */
    fun find(rom: Path): InstantText.Patch? {
        val key = fileKey(rom)
        synchronized(lock) { if (key in cache) return cache[key] }
        val found = runCatching { withRomFile(rom) { find(FileLittleEndian(it)) } }.getOrNull()
        synchronized(lock) { cache[key] = found }
        return found
    }

    fun find(rom: LittleEndianReader): InstantText.Patch? {
        val s = sites(rom)
        if (s.caught.isEmpty() || s.menu && s.gifts.isEmpty() && s.egg == null) return null
        fun write(at: Int, vararg v: Int) =
            InstantText.Write(ROM_BASE + at, ByteArray(v.size) { rom.get(at + it) }, ByteArray(v.size) { v[it].toByte() })
        val writes = ArrayList<InstantText.Write>()
        if (!s.menu) for (at in s.caught) {
            val wait = u8(rom, at + 3)
            writes += write(at, wait, wait, wait)
            writes += write(at + 9, ANSWERED_NO)
        }
        // setvar VAR_RESULT, NO; nop; nop; nop (four bytes at most a write: pk_cheats_patch).
        for (at in s.gifts) {
            writes += write(at, 0x16, 0x0D, 0x80, NO)
            writes += write(at + 4, 0, 0, 0, 0)
        }
        s.egg?.let { (table, n) ->
            // The question's text goes to the fade out, the wait for it to the way back (each step only counts on by one).
            for ((from, to) in listOf(n - 5 to n - 2, n - 4 to n - 1))
                writes += write(table + 4 * from, *IntArray(4) { u8(rom, table + 4 * to + it) })
        }
        return InstantText.Patch(writes)
    }

    /** Where [find]'s three questions are (ROM offsets): the catch's `printstring`s, the gifts' `msgbox`es, and the hatching's
     * switch table with its number of steps. [menu]: the catch asks more than the nickname (SoulGold). */
    internal class Sites(val caught: List<Int>, val gifts: List<Int>, val egg: Pair<Int, Int>?, val menu: Boolean)

    internal fun sites(rom: LittleEndianReader): Sites {
        val caught = ArrayList<Int>()
        val asks = ArrayList<Ask>()
        val eggs = LinkedHashSet<Pair<Int, Int>>()
        val limit = rom.limit()
        var menu = false
        val w = ByteArray(WINDOW + OVERLAP)
        var from = 0
        while (from < limit) {
            val n = minOf(w.size, limit - from)
            for (i in 0 until n) w[i] = rom.get(from + i)
            for (i in 0 until minOf(WINDOW, n - 32)) {
                val b = w[i].toInt() and 0xFF
                // setbyte's value and its address' top byte (EWRAM or IWRAM), 9 and 8 bytes into the question.
                if (i + 9 < n && w[i + 9].toInt() == 0 && (w[i + 8].toInt() or 1) == 3 && caughtAt(rom, w, i, from)) caught += from + i
                if (b == 0x0F && w[i + 1].toInt() == 0 && w[i + 6].toInt() == 9 && w[i + 7].toInt() == 5) askAt(rom, from + i)?.let { asks += it }
                if (b == 0xD8 && !menu && menuAt(w, i)) menu = true
                if ((b == 0x0B || b == 0x0C) && i and 1 == 0 && (w[i + 1].toInt() and 0xF8) == 0x28) eggAt(rom, from + i, b + 1)?.let { eggs += it }
            }
            from += WINDOW
        }
        return Sites(caught, giftSites(rom, asks), eggs.singleOrNull(), menu)
    }

    // --- After a catch ---

    /** gBattleCommunication[MULTIUSE_STATE] once the player has said NO. */
    private const val ANSWERED_NO = 4
    private const val OUTCOME_CAUGHT = 7

    /** Whether the bytes at [i] of [w] (ROM offset [from] + [i]) are the catch's question. */
    private fun caughtAt(rom: LittleEndianReader, w: ByteArray, i: Int, from: Int): Boolean {
        val print = w[i]; val wait = w[i + 3]; val set = w[i + 4]; val ask = w[i + 10]
        // The commands as retail numbers them, or the ones the Pokédex page before it used.
        val retail = print.toInt() == 0x10 && wait.toInt() == 0x3A && set.toInt() == 0x2E && ask == 0xF3.toByte()
        val at = from + i
        if (!retail) {
            if (at < 11) return false
            for (k in intArrayOf(0, 3, 4, 5, 6, 7, 8, 9)) if (rom.get(at - 11 + k) != w[i + k]) return false
        }
        if (setOf(print, wait, set, ask).size < 4 || (w[i + 2].toInt() and 0xFF) >= 5) return false
        fun outcome(o: Int) = o >= 0 && o + 6 <= rom.limit() && rom.get(o) == set && (rom.get(o + 4).toInt() or 1) == 3 && rom.get(o + 5).toInt() == OUTCOME_CAUGHT
        // `trygivecaughtmonnick END`: END is `givecaughtmon`, then the outcome.
        val end = rom.getInt(at + 11) - ROM_BASE.toInt()
        if (end >= 0 && end < rom.limit() - 8) {
            if (outcome(end + 1)) return true
            if (end in at + 16 until at + 100 && (retail || rom.get(end) == rom.get(at + 15))) return true
        }
        // The newer `trygivecaughtmonnick; givecaughtmon END`: END is the outcome.
        val after = rom.getInt(at + 12) - ROM_BASE.toInt()
        return after in at + 16 until at + 100 && outcome(after)
    }

    /** "do with {name}?", the end of SoulGold's question. */
    private val DO_WITH = byteArrayOf(0xD8.toByte(), 0xE3.toByte(), 0, 0xEB.toByte(), 0xDD.toByte(), 0xE8.toByte(), 0xDC.toByte(), 0, 0xFD.toByte())

    private fun menuAt(w: ByteArray, i: Int) =
        DO_WITH.indices.all { w[i + it] == DO_WITH[it] } && w[i + 10] == 0xAC.toByte() && w[i + 11] == 0xFF.toByte()

    // --- After a gift ---

    private const val NO = 0
    private const val VAR_8004 = 0x8004
    private const val VAR_RESULT = 0x800D

    /** A yes / no question at [at] whose YES way opens a screen: its [text], the [special] and whether VAR_0x8004 was [set]. */
    private class Ask(val at: Int, val text: Int, val special: Int, val set: Boolean)

    /** `loadword 0, TEXT; callstd YESNO; compare VAR_RESULT, 0 / 1; goto_if_eq TO` at [at]. */
    private fun askAt(rom: LittleEndianReader, at: Int): Ask? {
        if (at + 19 > rom.limit()) return null
        val text = rom.getInt(at + 2) - ROM_BASE.toInt()
        if (text !in 0 until rom.limit()) return null
        if (u8(rom, at + 8) != 0x21 || half(rom, at + 9) != VAR_RESULT || half(rom, at + 11) > 1) return null
        if (u8(rom, at + 13) != 0x06 || u8(rom, at + 14) != 1) return null
        val yes = if (half(rom, at + 11) == 1) rom.getInt(at + 15) - ROM_BASE.toInt() else at + 19
        val (special, set) = screenAfter(rom, yes) ?: return null
        return Ask(at, text, special, set)
    }

    /** The first `fadescreen TO_BLACK; special X; waitstate` a script runs from [start] before any message or stop. */
    private fun screenAfter(rom: LittleEndianReader, start: Int): Pair<Int, Boolean>? {
        val back = ArrayList<Int>()
        var o = start
        var faded = false
        var set = false
        repeat(16) {
            if (o < 0 || o + 8 > rom.limit()) return null
            val c = u8(rom, o)
            if (c == 0x25 && faded && u8(rom, o + 3) == 0x27) return half(rom, o + 1) to set
            faded = c == 0x97 && u8(rom, o + 1) == 1
            // setvar, copyvar, setorcopyvar, specialvar
            if ((c == 0x16 || c == 0x19 || c == 0x1A || c == 0x26) && half(rom, o + 1) == VAR_8004) set = true
            when (c) {
                0x05 -> o = rom.getInt(o + 1) - ROM_BASE.toInt()
                0x04 -> { back += o + 5; o = rom.getInt(o + 1) - ROM_BASE.toInt() }
                0x03 -> o = back.removeLastOrNull() ?: return null
                else -> o += LENGTHS[c] ?: return null
            }
        }
        return null
    }

    /** The script commands a gift runs between its YES and the naming screen, and their lengths. */
    private val LENGTHS = mapOf(
        0x00 to 1, 0x01 to 1, 0x06 to 6, 0x07 to 6, 0x16 to 5, 0x17 to 5, 0x18 to 5, 0x19 to 5, 0x1A to 5, 0x21 to 5, 0x22 to 5, 0x23 to 5,
        0x25 to 3, 0x26 to 5, 0x27 to 1, 0x28 to 3, 0x29 to 3, 0x2A to 3, 0x2B to 3, 0x2F to 3, 0x30 to 1, 0x31 to 3, 0x32 to 1, 0x33 to 4,
        0x43 to 1, 0x4F to 7, 0x51 to 3, 0x53 to 3, 0x55 to 3, 0x5A to 1, 0x5B to 4, 0x66 to 1, 0x68 to 1, 0x69 to 1, 0x6A to 1, 0x6B to 1,
        0x6C to 1, 0x6D to 1, 0x7D to 4, 0x7E to 2, 0x7F to 4, 0x80 to 4, 0x97 to 2, 0x98 to 3,
    )

    /**
     * Which of [asks] are the nickname question: the special is the one most questions with a name in their text ({STR_VAR},
     * FD) run on a slot the script set (ChangePokemonNickname); its questions, and the others with the same words (a Pokémon
     * that went to a box has a special of its own).
     */
    private fun giftSites(rom: LittleEndianReader, asks: List<Ask>): List<Int> {
        fun names(text: Int): Boolean {
            for (o in text until minOf(text + 100, rom.limit())) when (u8(rom, o)) { 0xFD -> return true; 0xFF -> return false }
            return false
        }
        val special = asks.filter { it.set && names(it.text) }.groupingBy { it.special }.eachCount().maxByOrNull { it.value }?.key ?: return emptyList()
        val texts = asks.filter { it.set && it.special == special }.map { it.text }.toSet()
        return asks.filter { it.text in texts }.map { it.at }
    }

    // --- After an egg hatches ---

    /**
     * CB2_EggHatch's switch by its `cmp rX, #n - 1` at [at]: a table of [n] steps (Ruby / Sapphire 12, the others 13) whose
     * third waits 30 frames (`cmp rX, #30`) and whose first and last but one start the same palette fade.
     */
    private fun eggAt(rom: LittleEndianReader, at: Int, n: Int): Pair<Int, Int>? {
        for (o in at until at + 16 step 2) {
            val ldr = half(rom, o)
            if (ldr and 0xF800 != 0x4800) continue
            val lit = (o + 4 and 3.inv()) + (ldr and 0xFF) * 4
            if (lit + 4 > rom.limit()) continue
            val table = rom.getInt(lit) - ROM_BASE.toInt()
            if (table < 0 || table and 3 != 0 || table > rom.limit() - 4 * n) continue
            val steps = IntArray(n) { (rom.getInt(table + 4 * it) - ROM_BASE.toInt()) and 1.inv() }
            if (steps.any { it <= at - 0x100 || it >= at + 0x700 }) continue
            fun end(i: Int) = minOf(steps.filter { it > steps[i] }.minOrNull() ?: (steps[i] + 80), steps[i] + 300, rom.limit() - 4)
            if ((steps[2] until end(2) step 2).none { half(rom, it) and 0xF8FF == 0x281E }) continue
            fun calls(i: Int) = (steps[i] until end(i) step 2).mapNotNull { blTarget(rom, it) }.toSet()
            if ((calls(0) intersect calls(n - 2)).isEmpty()) continue
            return table to n
        }
        return null
    }

    private fun blTarget(rom: LittleEndianReader, at: Int): Int? {
        val hi = half(rom, at)
        val lo = half(rom, at + 2)
        if (hi and 0xF800 != 0xF000 || lo and 0xF800 != 0xF800) return null
        val d = ((hi and 0x7FF) shl 12) or ((lo and 0x7FF) shl 1)
        return at + 4 + if (d and 0x400000 != 0) d - 0x800000 else d
    }

    private fun u8(rom: LittleEndianReader, at: Int) = rom.get(at).toInt() and 0xFF
    private fun half(rom: LittleEndianReader, at: Int) = rom.getShort(at).toInt() and 0xFFFF
}
