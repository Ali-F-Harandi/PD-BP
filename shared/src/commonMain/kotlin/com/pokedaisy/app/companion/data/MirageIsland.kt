package com.pokedaisy.app.companion.data

import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized
import okio.Path

/**
 * MIRAGE ISLAND (SETTINGS > GAMEPLAY > QUALITY OF LIFE): the island off Route 130 is always there, a game option like
 * ALWAYS CATCH (the engine's applyTmPatch, all or none).
 *
 * time_events.c's IsMirageIslandPresent (Ruby / Sapphire / Emerald) takes the day's number (GetMirageRnd: VarGet of
 * VAR_MIRAGE_RND_H 0x4024 and _L 0x4025) and answers TRUE only when a party Pokémon's personality's low half equals its
 * top half. Route 130's on-load script asks it for the island's layout, and the overworld for its sounds. Its first four
 * bytes become `movs r0, #1; bx lr`, so it always answers TRUE; the day's number, the party and the save are untouched.
 *
 * Found by code, no address per game:
 *  - GetMirageRnd: exactly one `push {..., lr}` followed by `ldr r0, =0x4024; bl f` and, within 0x20 bytes, `ldr r0,
 *    =0x4025; bl f` to the same f (VarGet);
 *  - IsMirageIslandPresent: exactly one `push {..., lr}; bl GetMirageRnd; lsrs rX, r0, #16` with a `movs r1, #11`
 *    (MON_DATA_SPECIES, its GetMonData) within 0x30 bytes.
 * That gives retail Emerald, Ruby and Sapphire in every revision (Japanese too) and the hacks on their code; the FireRed
 * family has no island, and gcc rebuilds (Modern Emerald, the expansion) build it another way: N/A.
 */
object MirageIsland {
    private const val ROM_BASE = 0x08000000L
    private const val VAR_MIRAGE_RND_H = 0x4024
    private const val VAR_MIRAGE_RND_L = 0x4025
    /** MON_DATA_SPECIES as `movs r1, #11`. */
    private const val MOVS_R1_SPECIES = 0x210B
    /** `movs r0, #1; bx lr`. */
    private val ANSWER_TRUE = byteArrayOf(0x01, 0x20, 0x70, 0x47)

    private val cache = HashMap<String, InstantText.Patch?>()
    private val lock = SynchronizedObject()

    /** The patch, or null where the code isn't found. Reads the file: off the UI thread; cached per file. */
    fun find(rom: Path): InstantText.Patch? {
        val key = fileKey(rom)
        synchronized(lock) { if (key in cache) return cache[key] }
        val found = runCatching { withRomFile(rom) { find(FileLittleEndian(it)) } }.getOrNull()
        synchronized(lock) { cache[key] = found }
        return found
    }

    fun find(rom: LittleEndianReader): InstantText.Patch? {
        val at = site(rom) ?: return null
        return InstantText.Patch(listOf(InstantText.Write(ROM_BASE + at, ByteArray(4) { rom.get(at + it) }, ANSWER_TRUE)))
    }

    /** IsMirageIslandPresent's start (a ROM offset), or null unless the getter and its caller are each found once. */
    internal fun site(rom: LittleEndianReader): Int? {
        var getter = -1
        // Every function that starts `push; bl X; lsrs rX, r0, #16` and reads a species soon after, by X.
        val callers = ArrayList<Pair<Int, Int>>()
        val end = rom.limit() - 0x40
        var o = 0
        while (o < end) {
            if (half(rom, o) and 0xFF00 == 0xB500) {
                if (literal(rom, o + 2) == VAR_MIRAGE_RND_H) {
                    val varGet = blTarget(rom, o + 4)
                    if (varGet != null && (o + 8 until o + 0x20 step 2).any { literal(rom, it) == VAR_MIRAGE_RND_L && blTarget(rom, it + 2) == varGet }) {
                        if (getter >= 0) return null
                        getter = o
                    }
                }
                val called = blTarget(rom, o + 2)
                if (called != null) {
                    val shift = half(rom, o + 6)
                    if (shift and 0xFFC0 == 0x0C00 && shift shr 3 and 7 == 0 &&
                        (o + 8 until o + 0x30 step 2).any { half(rom, it) == MOVS_R1_SPECIES }) callers += called to o
                }
            }
            o += 2
        }
        if (getter < 0) return null
        val sites = callers.filter { it.first == getter }
        return sites.singleOrNull()?.second
    }

    private fun half(rom: LittleEndianReader, at: Int) = rom.getShort(at).toInt() and 0xFFFF

    /** The word an `ldr rD, [pc, #imm]` at [at] loads, or null. */
    private fun literal(rom: LittleEndianReader, at: Int): Int? {
        val i = half(rom, at)
        if (i and 0xF800 != 0x4800) return null
        val p = ((at + 4) and 3.inv()) + (i and 0xFF) * 4
        return if (p + 4 <= rom.limit()) rom.getInt(p) else null
    }

    /** Where a Thumb `bl` at [at] goes (a ROM offset), or null. */
    private fun blTarget(rom: LittleEndianReader, at: Int): Int? {
        if (at + 4 > rom.limit()) return null
        val a = half(rom, at)
        val b = half(rom, at + 2)
        if (a shr 11 != 0x1E || b shr 11 != 0x1F) return null
        var off = ((a and 0x7FF) shl 12) or ((b and 0x7FF) shl 1)
        if (off and 0x400000 != 0) off -= 0x800000
        return at + 4 + off
    }
}
