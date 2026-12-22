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
 * that code. (ALWAYS CATCH is [AlwaysCatch].) On the DS it's [dsFind]: a native patch, not a file one.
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
        val found = runCatching { withRomFile(rom) { find(FileLittleEndian(it)) } }.getOrNull()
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
