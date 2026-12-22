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
 * hacks (Unbound, Amethyst) keep the old function but run their own catching from a new table.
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
        val at = site(rom) ?: return null
        if (!live(rom, at)) return null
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
        val fn = tables.keys.maxOrNull() ?: return false
        val wanted = tables.getValue(fn).toHashSet()
        o = 0
        while (o + 4 <= n) {
            if (rom.getInt(o) in wanted) return true
            o += 4
        }
        return false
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
