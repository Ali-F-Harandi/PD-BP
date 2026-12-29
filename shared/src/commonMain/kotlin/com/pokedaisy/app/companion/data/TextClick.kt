package com.pokedaisy.app.companion.data

import okio.Path

/**
 * TEXT CLICK (SETTINGS > SOUND): the click when a button takes a dialogue to its next page, turned off by a small patch, a game
 * option like LOW HP BEEP (GameOptionPatches, all or none). Menus use the same sound and keep it: only the text printer's
 * own calls go.
 *
 * FireRed / LeafGreen / Emerald: text.c's TextPrinterWait and TextPrinterWaitWithDownArrow; Ruby / Sapphire: the two waits of
 * their own text engine. All of them are `ldr r0, =gMain; ldrh r1, [r0, #0x2E]; movs r0, #A_BUTTON | B_BUTTON; ands r0, r1;
 * cmp r0, #0`, a branch or two, then `movs r0, #SE_SELECT; bl PlaySE`: the `bl` becomes two `nop`s. Found by agbcc's code in
 * the ROM's first 64 KB, where every build keeps its text code; exactly two there, calling one PlaySE, or none. gcc's builds
 * (pokeemerald-expansion) are shaped differently and aren't looked for.
 *
 * A Game Boy cart's is [GbGamePatches]'.
 */
object TextClick {
    private const val ROM_BASE = 0x08000000L
    private const val SEARCH = 0x10000
    /** The press check up to its `cmp r0, #0`, after the `ldr r0, =gMain`. */
    private val PRESSED = intArrayOf(0x8DC1, 0x2003, 0x4008, 0x2800)
    /** `movs r0, #SE_SELECT` (5 in every Gen 3 song table). */
    private const val SELECT = 0x2005
    /** Where it sits after the `ldr`: past one halfword (Ruby / Sapphire's second wait) or two. */
    private val SELECT_AT = intArrayOf(12, 14)
    /** The Japanese Ruby / Sapphire's second wait: a `bne` over the not-pressed path, straight to the `movs`. */
    private const val BNE_SELECT = 0xD107
    private const val SELECT_AT_BNE = 28
    private const val WAITS = 2
    private val NOP2 = byteArrayOf(0xC0.toByte(), 0x46, 0xC0.toByte(), 0x46)

    /** The patch for [rom] (reads its first 64 KB: off the UI thread), null where the code isn't known. */
    fun find(rom: Path): InstantText.Patch? =
        runCatching { withRomFile(rom) { find(LittleEndianBytes(it.readUpTo(0, SEARCH))) } }.getOrNull()

    fun find(rom: LittleEndianReader): InstantText.Patch? {
        fun u16(at: Int) = rom.getShort(at).toInt() and 0xFFFF
        val end = minOf(rom.limit(), SEARCH) - 32
        val calls = (0 until end step 2).filter { o -> u16(o) and 0xFF00 == 0x4800 && PRESSED.indices.all { u16(o + 2 + 2 * it) == PRESSED[it] } }
            .mapNotNull { o ->
                (SELECT_AT.firstOrNull { u16(o + it) == SELECT }
                    ?: SELECT_AT_BNE.takeIf { u16(o + 10) == BNE_SELECT && u16(o + it) == SELECT })?.let { o + it + 2 }
            }
            .filter { u16(it) and 0xF800 == 0xF000 && u16(it + 2) and 0xF800 == 0xF800 }
        fun target(at: Int): Int {
            val offset = ((u16(at) and 0x7FF) shl 12) or ((u16(at + 2) and 0x7FF) shl 1)
            return at + 4 + (offset xor 0x400000) - 0x400000
        }
        if (calls.size != WAITS || calls.distinctBy(::target).size != 1) return null
        return InstantText.Patch(calls.map { at -> InstantText.Write(ROM_BASE + at, ByteArray(4) { rom.get(at + it) }, NOP2) })
    }
}
