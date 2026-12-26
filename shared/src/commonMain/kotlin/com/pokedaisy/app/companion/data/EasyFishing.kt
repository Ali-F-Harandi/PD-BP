package com.pokedaisy.app.companion.data

import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized
import okio.Path

/**
 * EASY FISHING (SETTINGS > GAMEPLAY > QUALITY OF LIFE): a game option like INSTANT TEXT (the engine's applyTmPatch, all
 * or none). field_player_avatar.c's fishing task: Fishing_CheckForBite's coin toss (`bl Random; movs r1, #1;
 * ands r1, r0; cmp r1, #0; beq bite; movs r0, #FISHING_NO_BITE; strh r0, [task, #8]`) gets `b bite`, so a map with
 * Pokemon to fish always bites; Fishing_CheckMoreDots' `movs r0, #FISHING_START_ROUND; strh r0, [task, #8]` loses its
 * `strh`, so one round of dots is the whole game, as in FireRed. Both functions must sit three apart in one table of
 * the task's steps (CHECK_FOR_BITE 5, CHECK_MORE_DOTS 8).
 *
 * Found by agbcc's code: FireRed / LeafGreen / Emerald / Ruby / Sapphire in every language and the hacks that kept
 * that code; the newer engines' by what it does ([findNewer]). (ALWAYS CATCH is [AlwaysCatch].) On the DS it's [dsFind]: a native patch, not a file one.
 */
object EasyFishing {
    private const val ROM_BASE = 0x08000000L
    private val NOP = byteArrayOf(0xC0.toByte(), 0x46)

    private val cache = HashMap<String, InstantText.Patch?>()
    private val lock = SynchronizedObject()

    /** The DS carts EASY FISHING was played on (code to revision): Platinum (USA, rev 1), HeartGold and SoulSilver (USA),
     * Black, White, Black 2 and White 2 (USA / Europe), whose field code's bite roll pk_nds_field.cpp's
     * pk_nds_easy_fishing_tick patches while it's loaded. */
    val DS_CARTS = setOf("CPUE" to 1, "IPKE" to 0, "IPGE" to 0, "IRBO" to 0, "IRAO" to 0, "IREO" to 0, "IRDO" to 0) + DsBag.SAME_CODE_BUILDS

    /**
     * Whether a DS game has EASY FISHING: one of [DS_CARTS] (on every DS core), and not a hack that keeps a retail header ([hack]: its field code isn't proven the retail cart's).
     */
    fun dsFind(code: String, rev: Int, hack: Boolean): Boolean =
        !hack && (code to rev) in DS_CARTS

    /** The patch, or null where the code isn't found. Reads the file: off the UI thread; cached per file. */
    fun find(rom: Path): InstantText.Patch? {
        val key = fileKey(rom)
        synchronized(lock) { if (key in cache) return cache[key] }
        val found = runCatching { withRomFile(rom) { f -> FileLittleEndian(f).let { find(it) ?: findNewer(it) } } }.getOrNull()
        synchronized(lock) { cache[key] = found }
        return found
    }

    /** CheckForBite's coin toss made a bite, CheckMoreDots' next round dropped; null unless both are found. */
    fun find(rom: LittleEndianReader): InstantText.Patch? {
        var bite = -1
        var dots = -1
        var i = 4
        val end = rom.limit() - 12
        while (i < end) {
            val h = half(rom, i)
            if (h == 0x2101 && half(rom, i + 2) == 0x4001 && half(rom, i + 4) == 0x2900 &&
                half(rom, i + 6) and 0xFF80 == 0xD000 && half(rom, i + 8) and 0xF8FF == 0x200B &&
                half(rom, i + 10) and 0xFFC0 == 0x8100 && isBl(rom, i - 4)) {
                if (bite >= 0) return null
                bite = i + 6
            }
            if (h == 0x4281 && half(rom, i + 2) == 0xDD01 && half(rom, i + 4) == 0x2003 && half(rom, i + 6) and 0xFFC7 == 0x8100) {
                if (dots >= 0) return null
                dots = i + 6
            }
            i += 2
        }
        if (bite < 0 || dots < 0) return null
        val biteFn = functionStart(rom, bite, 0x100) ?: return null
        val dotsFn = functionStart(rom, dots, 0x100) ?: return null
        // The task's step table: CHECK_MORE_DOTS three entries after CHECK_FOR_BITE.
        val stepped = wordsAt(rom, ROM_BASE + biteFn + 1).any { e -> e + 12 + 4 <= rom.limit() && rom.getInt(e + 12).toLong() and 0xFFFFFFFFL == ROM_BASE + dotsFn + 1 }
        if (!stepped) return null
        val branch = half(rom, bite) and 0xFF
        val b = (0xE000 or branch).let { byteArrayOf((it and 0xFF).toByte(), (it shr 8).toByte()) }
        return InstantText.Patch(patch(rom, bite, b).writes + patch(rom, dots, NOP).writes)
    }

    /**
     * The same two places in pokeemerald-expansion and its relatives, whose CHECK_FOR_BITE knows Suction Cups and Sticky Hold
     * (and, later, the rod's own odds), whose steps moved and whose compiler differs. CHECK_FOR_BITE is told by its opening,
     * `if (!DoesCurrentMapHaveFishingMons()) step = FISHING_NO_BITE` (`cmp r0, #0; bne; movs rX, #8..15; strh rX, [task, #8]`),
     * and by asking about both abilities (21 and 60). Its last roll goes to that same "no bite": one conditional branch back
     * to it, made a `nop`, or agbcc's coin toss as in [find], its `beq` made a `b`. Exactly one roll, else nothing (Journey has
     * three, and its own rules).
     *
     * The rounds: in the ten steps after it in the table, the one place that goes back to FISHING_INIT_DOTS (`movs rX, #3;
     * strh rX, [task, #8]`) loses its `strh`. Emerald Legacy, Pisces, R.O.W.E., Super Mariomon and Emerald Rogue have one round
     * already: only the bite. A game where every cast bites and hooks by itself (Lazarus, Dreamstone, Elite Redux) has no roll:
     * null, there's nothing to change.
     */
    internal fun findNewer(rom: LittleEndianReader): InstantText.Patch? {
        val n = rom.limit() and 3.inv()
        val found = ArrayList<InstantText.Patch>()
        var i = 0x40
        while (i < n - 0x200) {
            val store = half(rom, i)
            val to = half(rom, i + 2)
            // movs rX, #8..15; strh rX, [rT, #8], after `bl; (lsls r0, #24;) cmp r0, #0; bne`.
            if (store and 0xF8F8 == 0x2008 && to and 0xFFC0 == 0x8100 && to and 7 == (store shr 8 and 7) &&
                half(rom, i - 2) and 0xFF00 == 0xD100 && half(rom, i - 4) == 0x2800 &&
                isBl(rom, if (half(rom, i - 6) == 0x0600) i - 10 else i - 8)
            ) newerAt(rom, i, n)?.let { found += it }
            i += 2
        }
        return found.singleOrNull()
    }

    /** [findNewer]'s patch for the CHECK_FOR_BITE whose "no bite" is at [none]. */
    private fun newerAt(rom: LittleEndianReader, none: Int, n: Int): InstantText.Patch? {
        val fn = (none downTo none - 0x3E step 2).firstOrNull { half(rom, it) and 0xFF00 == 0xB500 } ?: return null
        val end = (fn + 0x10 until fn + 0x110 step 2).firstOrNull { half(rom, it) and 0xFF00 == 0xB500 } ?: (fn + 0x110)
        val numbers = (fn until end step 2).map { half(rom, it) }.filter { it and 0xF800 == 0x2000 || it and 0xF800 == 0x2800 || it and 0xF800 == 0x3800 }.map { it and 0xFF }
        if (ABILITY_SUCTION_CUPS !in numbers || ABILITY_STICKY_HOLD !in numbers) return null
        val rolls = (none + 4 until end step 2).filter {
            val b = half(rom, it)
            b and 0xF000 == 0xD000 && b and 0x0F00 < 0x0E00 && it + 4 + 2 * (b and 0xFF).toByte() == none
        }.map { patch(rom, it, NOP) } + (none + 4 until end - 10 step 2).filter {
            half(rom, it) == 0x2101 && half(rom, it + 2) == 0x4001 && half(rom, it + 4) == 0x2900 &&
                half(rom, it + 6) and 0xFF80 == 0xD000 && half(rom, it + 8) == half(rom, none)
        }.map { patch(rom, it + 6, byteArrayOf(rom.get(it + 6), 0xE0.toByte())) }
        val roll = rolls.singleOrNull() ?: return null
        val e = wordsAt(rom, ROM_BASE + fn + 1).singleOrNull() ?: return null
        val again = ArrayList<Int>()
        for (k in 1..10) {
            val p = if (e + 4 * k + 4 <= n) rom.getInt(e + 4 * k) else 0
            val step = p.toLong() - ROM_BASE - 1
            if (p and 1 == 0 || step !in 0L until n - 0x200L) break
            var o = step.toInt()
            while (o < step + 0x100 && (o == step.toInt() || half(rom, o) and 0xFF00 != 0xB500)) {
                val h = half(rom, o)
                if (h and 0xF8FF == 0x2003 && half(rom, o + 2) and 0xFFC7 == 0x8100 or (h shr 8 and 7)) again += o + 2
                o += 2
            }
        }
        return when (again.size) {
            0 -> roll
            1 -> InstantText.Patch(roll.writes + patch(rom, again[0], NOP).writes)
            else -> null
        }
    }

    private const val ABILITY_SUCTION_CUPS = 21
    private const val ABILITY_STICKY_HOLD = 60

    private fun patch(rom: LittleEndianReader, at: Int, value: ByteArray) =
        InstantText.Patch(listOf(InstantText.Write(ROM_BASE + at, ByteArray(value.size) { rom.get(at + it) }, value)))

    /** The nearest `push {..., lr}` at or before [at], within [reach] bytes. */
    private fun functionStart(rom: LittleEndianReader, at: Int, reach: Int): Int? {
        var o = at and 1.inv()
        while (o >= 0 && at - o <= reach) {
            if (half(rom, o) and 0xFF00 == 0xB500) return o
            o -= 2
        }
        return null
    }

    /** Where the aligned word [value] is in [rom] (at most [max] of them). */
    private fun wordsAt(rom: LittleEndianReader, value: Long, max: Int = 8): List<Int> {
        val out = ArrayList<Int>()
        val v = value.toInt()
        var i = 0
        val end = rom.limit() - 4
        while (i <= end && out.size < max) {
            if (rom.getInt(i) == v) out += i
            i += 4
        }
        return out
    }


    private fun isBl(rom: LittleEndianReader, at: Int) =
        at >= 0 && half(rom, at) and 0xF800 == 0xF000 && half(rom, at + 2) and 0xF800 == 0xF800

    private fun half(rom: LittleEndianReader, at: Int) = rom.getShort(at).toInt() and 0xFFFF
}
