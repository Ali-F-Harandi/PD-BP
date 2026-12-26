package com.pokedaisy.app.companion.data

import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized
import okio.Path

/**
 * ALWAYS CATCH (SETTINGS > GAMEPLAY > QUALITY OF LIFE): every ball thrown at a wild Pokémon catches it, a game option like
 * INSTANT TEXT (the engine's applyTmPatch, all or none).
 *
 * battle_script_commands.c's Cmd_handleballthrow works out the shakes, then sets them to BALL_3_SHAKES_SUCCESS when the
 * ball was a Master Ball (`if (gLastUsedItem == ITEM_MASTER_BALL) shakes = BALL_3_SHAKES_SUCCESS`). That test's `bne`
 * becomes a `nop`, so every ball gets the Master Ball's three shakes and the catch, with the game's own animation, text,
 * Pokédex entry and nickname prompt. Trainer battles and the tutorials are turned away before that point, as ever.
 *
 * Two shapes of the same test, both `ldrh rA, [rX]; cmp rA, #1; bne +0`:
 *  - agbcc (FireRed / LeafGreen / Emerald / Ruby / Sapphire in every revision and the hacks on their code): then
 *    `movs rS, #4`, the shake loop's backward `bcc` just before;
 *  - gcc (Modern Emerald): then `b <movs r1, #4; movs r0, #0; bl BtlController_EmitBallThrowAnim>`, the fall-through
 *    calling the same function with the counted shakes.
 * Taken only when that function is entry 0xEF (handleballthrow) of a battle script command table the code loads: CFRU's
 * hacks (Unbound, Amethyst) keep the old function but run their own catching from a new table. Theirs and the newer engines'
 * is found by its odds instead ([findOdds]).
 *
 * Played headless (a Lv70 RAYQUAZA at full HP, one ball): Royal Sapphire (retail Sapphire's code) and Modern Emerald
 * caught it with the patch and not without.
 */
object AlwaysCatch {
    private const val ROM_BASE = 0x08000000L
    /** B_SCR_OP_HANDLEBALLTHROW in every Gen 3 game. */
    private const val CMD_HANDLEBALLTHROW = 0xEF
    /** How far before the patch site the function may start (agbcc's 0x30F, gcc's 0x2FE). */
    private const val FN_REACH = 0x600
    private val NOP = byteArrayOf(0xC0.toByte(), 0x46)

    private val cache = HashMap<String, InstantText.Patch?>()
    private val lock = SynchronizedObject()

    /** The DS carts ALWAYS CATCH was played on (code to revision): Platinum (USA, rev 1), HeartGold and SoulSilver (USA),
     * Black, White, Black 2 and White 2 (USA / Europe), whose battle overlay's catch routine pk_nds_field.cpp's
     * pk_nds_always_catch_tick patches while it's loaded. */
    val DS_CARTS = setOf("CPUE" to 1, "IPKE" to 0, "IPGE" to 0, "IRBO" to 0, "IRAO" to 0, "IREO" to 0, "IRDO" to 0) + DsBag.SAME_CODE_BUILDS

    /**
     * Whether a DS game has ALWAYS CATCH: one of [DS_CARTS] (on every DS core), and not a hack that keeps a retail header
     * ([hack]: its battle code isn't proven the retail cart's). Boundless Black 2 ([boundless], its own code IMWE) runs
     * Black 2's: its builds proven on ([BoundlessBlack2.gen5QolProven]: v1.0.9, the Definitive Edition and v1.1.0,
     * 2026-12-13) keep Black 2's catch routine in overlay 167 byte for byte at its address (the bytes before it changed);
     * played headless on each (v1.0.9 and v1.1.0: a Lv 2-3 wild Pokemon at full HP broke out of a Poke Ball, the same throw
     * caught it with the patch; the Definitive Edition: the patch went in and the ball caught).
     */
    fun dsFind(code: String, rev: Int, hack: Boolean, boundless: BoundlessBlack2.Build? = null): Boolean =
        !hack && (code to rev) in DS_CARTS || code == BoundlessBlack2.CODE && BoundlessBlack2.gen5QolProven(boundless)

    /** The patch, or null. Reads the file (a window at a time): off the UI thread; cached per file. */
    fun find(rom: Path): InstantText.Patch? {
        val key = fileKey(rom)
        synchronized(lock) { if (key in cache) return cache[key] }
        val found = runCatching { withRomFile(rom) { find(FileLittleEndian(it)) } }.getOrNull()
        synchronized(lock) { cache[key] = found }
        return found
    }

    fun find(rom: LittleEndianReader): InstantText.Patch? {
        val at = site(rom)?.takeIf { live(rom, it) } ?: return findOdds(rom)
        return InstantText.Patch(listOf(InstantText.Write(ROM_BASE + at - 2, ByteArray(4) { rom.get(at - 2 + it) }, byteArrayOf(0x01, rom.get(at - 1)) + NOP)))
    }

    /** The `bne +0` (0xD100) after `cmp rA, #1`, in either shape; exactly one in the ROM, else null. */
    internal fun site(rom: LittleEndianReader): Int? {
        var at = -1
        var o = 16
        val end = rom.limit() - 16
        while (o < end) {
            val c = half(rom, o)
            if (c and 0xF8FF == 0x2801 && half(rom, o + 2) == 0xD100) {
                val ra = c shr 8 and 7
                val load = half(rom, o - 2)
                if (load and 0xFFC0 == 0x8800 && load and 7 == ra && (agbcc(rom, o) || gcc(rom, o))) {
                    if (at >= 0) return null
                    at = o + 2
                }
            }
            o += 2
        }
        return at.takeIf { it >= 0 }
    }

    /**
     * The hacks whose ball code is their own (CFRU's: Unbound, Radical Red, Azoth...; pokeemerald-expansion's and its older
     * relatives'): no Master Ball test after the shakes, but all of them first ask `if (odds > 254)`, a sure catch, the way
     * every Gen 3 game does. `cmp rN, #254` and its branch then always take that side: a `bls` past it becomes a `nop`, a
     * `bhi` to it a `b`.
     *
     * The compare is the odds' where the side taken for a sure catch throws with four shakes (`movs rX, #4` beside a
     * `movs rY, #0`), or the other works them out from 0xFF0000 / odds, itself or in a function it calls ([worksOutShakes]);
     * never the "balls thrown" counter's, a byte just loaded. And only where the battle runs it: the function holding it is
     * handleballthrow's (0xEF; 0xB0 to 0xD8 in the newest engines, which dropped commands) in a table the code loads. Where
     * that function is called by the command instead (SoulGold, Super Emerald, Platinum Emerald), an expansion ROM (RHHEXP:
     * no retail copy left lying in it) with one such compare in all is taken too. Anything else finds nothing.
     *
     * Played headless (2026-12-22; a foe at full HP made a rate-3 species, one Poke Ball, the same steps both times): it broke
     * free unpatched and was caught patched in Pisces, Wishes of Tomorrow 1.3.2, Generation 3 Evolved 1.0.26, Quetzal
     * Alpha 9.0 and Rhythm 1.7.1.
     */
    internal fun findOdds(rom: LittleEndianReader): InstantText.Patch? {
        val end = rom.limit() - 0x400
        val strong = ArrayList<Int>()
        val weak = ArrayList<Int>()
        var o = 16
        while (o < end) {
            if (half(rom, o) and 0xF8FF == 0x28FE) {
                val b = half(rom, o + 2)
                val far = o + 6 + ((((b and 0xFF) xor 0x80) - 0x80) shl 1)
                val past = o + 4
                val reg = half(rom, o) shr 8 and 7
                val counter = (1..3).any { val l = half(rom, o - 2 * it); l and 0xF807 == 0x7800 or reg || l and 0xFE07 == 0x5C00 or reg }
                val sides = when {
                    counter -> null
                    b and 0xFF00 == 0xD900 -> (if (b == 0xD900) jump(rom, past) ?: past else past) to far
                    b and 0xFF00 == 0xD800 -> far to if (b == 0xD800) jump(rom, past) ?: past else past
                    else -> null
                }
                if (sides != null && sides.first in 0 until end && sides.second in 0 until end) {
                    if (worksOutShakes(rom, sides.second, 0x90, callees = true)) strong += o
                    else if (throwsSure(rom, sides.first)) weak += o
                }
            }
            o += 2
        }
        val sites = strong + weak
        if (sites.isEmpty()) return null
        val at = run(rom, sites).let { if (it.isEmpty() && isExpansion(rom)) strong else it }.singleOrNull() ?: return null
        val b = half(rom, at + 2)
        val value = if (b and 0xFF00 == 0xD900) NOP else (0xE000 or ((((b and 0xFF) xor 0x80) - 0x80) and 0x7FF)).let { byteArrayOf(it.toByte(), (it shr 8).toByte()) }
        val word = ByteArray(4) { rom.get(at + it) }
        return InstantText.Patch(listOf(InstantText.Write(ROM_BASE + at, word, word.copyOfRange(0, 2) + value)))
    }

    /** `movs rX, #4` with a `movs rY, #0` within four instructions, in the first 0x20 bytes: BtlController_EmitBallThrowAnim's
     * sure catch. */
    private fun throwsSure(rom: LittleEndianReader, at: Int) = (at until at + 0x20 step 2).any { a ->
        half(rom, a) and 0xF8FF == 0x2004 && (-4..4).any { half(rom, a + 2 * it) and 0xF8FF == 0x2000 }
    }

    /** 0xFF0000 (what the odds divide) made or loaded within [len] bytes of [at], or in a function called from there. */
    private fun worksOutShakes(rom: LittleEndianReader, at: Int, len: Int, callees: Boolean): Boolean {
        for (a in at until minOf(at + len, rom.limit() - 12) step 2) {
            val h = half(rom, a)
            if (h and 0xF8FF == 0x20FF) {                                    // movs rX, #255; ... lsls rY, rX, #16
                val x = h shr 8 and 7
                if ((1..3).any { half(rom, a + 2 * it) and 0xFFF8 == 0x0400 or (x shl 3) }) return true
            } else if (h and 0xF800 == 0x4800) {
                val p = (a + 4 and 3.inv()) + (h and 0xFF) * 4
                if (p + 4 <= rom.limit() && rom.getInt(p) == 0xFF0000) return true
            }
        }
        return callees && (at until at + 0xA0 step 2).any { a ->
            blTarget(rom, a)?.let { it > 0 && it < rom.limit() - 0x100 && worksOutShakes(rom, it, 0x60, callees = false) } == true
        }
    }

    /** Which of [sites] sit in a function the battle runs as its ball command: the nearest `push` before it that a word names,
     * at one of [BALL_COMMANDS] of a table of Thumb functions whose address the code loads. */
    private fun run(rom: LittleEndianReader, sites: List<Int>): List<Int> {
        val n = rom.limit() and 3.inv()
        val starts = HashMap<Int, MutableList<Int>>()                       // a push's Thumb address -> the words naming it
        for (s in sites) for (q in s downTo maxOf(s - 0xA00, 0) step 2) if (half(rom, q) and 0xFF00 == 0xB500) starts[(ROM_BASE + q + 1).toInt()] = ArrayList()
        var o = 0
        while (o < n) { starts[rom.getInt(o)]?.add(o); o += 4 }
        val bases = HashMap<Int, MutableSet<Int>>()                         // a table's address -> the sites it would run
        for (s in sites) {
            val fn = (s downTo maxOf(s - 0xA00, 0) step 2).firstOrNull { starts[(ROM_BASE + it + 1).toInt()]?.isNotEmpty() == true } ?: continue
            for (w in starts.getValue((ROM_BASE + fn + 1).toInt())) for (command in BALL_COMMANDS) {
                val base = w - command * 4
                if (base >= 0 && (base until w step 4).all { val f = rom.getInt(it); f and 1 == 1 && f.toLong() - ROM_BASE in 1L until n.toLong() })
                    bases.getOrPut((ROM_BASE + base).toInt()) { HashSet() } += s
            }
        }
        if (bases.isEmpty()) return emptyList()
        val out = LinkedHashSet<Int>()
        o = 0
        while (o < n) { bases[rom.getInt(o)]?.let { out += it }; o += 4 }
        return out.toList()
    }

    internal fun isExpansion(rom: LittleEndianReader) = (0..0x400 - 6).any { o -> RHHEXP.indices.all { rom.get(o + it) == RHHEXP[it] } }

    /** Where the `b` or `bl` at [at] goes. */
    private fun jump(rom: LittleEndianReader, at: Int): Int? {
        val h = half(rom, at)
        return if (h and 0xF800 == 0xE000) at + 4 + ((((h and 0x7FF) xor 0x400) - 0x400) shl 1) else blTarget(rom, at)
    }

    /** handleballthrow's number: 0xEF, or where the newest engines have it (0xB6 to 0xD1 in the ones here). */
    private val BALL_COMMANDS = (0xB0..0xD8).toList() + CMD_HANDLEBALLTHROW
    private val RHHEXP = "RHHEXP".encodeToByteArray()

    /** `movs rS, #4` after the `bne`, the shake loop's `bcc` back just before the `ldrh`. */
    private fun agbcc(rom: LittleEndianReader, o: Int) =
        half(rom, o + 4) and 0xF8FF == 0x2004 && (2..7).any { half(rom, o - 2 * it) and 0xFF80 == 0xD380 }

    /** `b T; movs r1, rS; movs r0, #0; bl F` after the `bne`, T being `movs r1, #4; movs r0, #0; bl F`. */
    private fun gcc(rom: LittleEndianReader, o: Int): Boolean {
        val b = half(rom, o + 4)
        if (b and 0xF800 != 0xE000) return false
        val t = o + 8 + ((((b and 0x7FF) xor 0x400) - 0x400) shl 1)
        if (t < 0 || t + 8 > rom.limit()) return false
        if (half(rom, t) != 0x2104 || half(rom, t + 2) != 0x2000) return false
        if (half(rom, o + 6) and 0xFFC7 != 0x0001 || half(rom, o + 8) != 0x2000) return false
        val f = blTarget(rom, o + 10) ?: return false
        return f == blTarget(rom, t + 4)
    }

    /**
     * Whether the function the site at [at] is in runs: the nearest function start before it that some word in the ROM
     * points at as entry 0xEF of a table, that table's address being loaded by the code (a word in the ROM). Scans the
     * whole ROM twice.
     */
    private fun live(rom: LittleEndianReader, at: Int): Boolean {
        val n = rom.limit() and 3.inv()
        val lo = (ROM_BASE + at - FN_REACH).toInt()
        val hi = (ROM_BASE + at).toInt()
        // fn address -> tables holding it at handleballthrow's entry
        val tables = HashMap<Int, MutableList<Int>>()
        var o = CMD_HANDLEBALLTHROW * 4
        while (o + 4 <= n) {
            val w = rom.getInt(o)
            if (w in lo until hi && w and 1 == 1) {
                val start = (w.toLong() - 1 - ROM_BASE).toInt()
                if (half(rom, start) and 0xFF00 == 0xB500) tables.getOrPut(w) { ArrayList() } += (ROM_BASE + o - CMD_HANDLEBALLTHROW * 4).toInt()
            }
            o += 4
        }
        val fn = tables.keys.maxOrNull() ?: return wrapped(rom, at)
        val wanted = tables.getValue(fn).toHashSet()
        o = 0
        while (o + 4 <= n) {
            if (rom.getInt(o) in wanted) return true
            o += 4
        }
        return wrapped(rom, at)
    }

    /** No table holds it: the function round [at] behind a hack's wrapper in the table's place ([CatchChance.live]). */
    private fun wrapped(rom: LittleEndianReader, at: Int): Boolean {
        val start = (at downTo maxOf(0, at - FN_REACH) step 2).firstOrNull {
            (half(rom, it) == 0xB570 || half(rom, it) == 0xB5F0) && half(rom, it + 2) == 0x2400
        } ?: return false
        return CatchChance.live(rom, start)
    }

    private fun half(rom: LittleEndianReader, at: Int) = rom.getShort(at).toInt() and 0xFFFF

    private fun blTarget(rom: LittleEndianReader, at: Int): Int? {
        val h1 = half(rom, at)
        val h2 = half(rom, at + 2)
        if (h1 and 0xF800 != 0xF000 || h2 and 0xF800 != 0xF800) return null
        var hi = h1 and 0x7FF
        if (hi and 0x400 != 0) hi -= 0x800
        return at + 4 + (hi shl 12) + ((h2 and 0x7FF) shl 1)
    }
}
