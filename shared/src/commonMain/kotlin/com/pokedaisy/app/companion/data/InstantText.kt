package com.pokedaisy.app.companion.data

import okio.Path

/**
 * INSTANT TEXT (SETTINGS > GAMEPLAY, GitHub #111): a text box's words appear at once, whatever the game's own text speed,
 * and nothing else speeds up (TEXT SPEED runs the whole game faster instead, so it stops at what the device can run).
 *
 * The FireRed and Emerald engines print through `RenderFont`, which calls the font's function until it stops answering
 * RENDER_REPEAT, once a frame. [FONT_CODE] is that function rewritten in its own 40 bytes (no free ROM needed, the
 * literal after it and its call kept): it goes on after RENDER_PRINT too, so a frame draws letters up to the next control
 * code, where it answers RENDER_PRINT for the game to copy the window. Line ends, colours, page breaks and pauses stay the
 * game's; only the wait between two letters is gone (the printer's textSpeed set to 0). The game's own instant path
 * (a delay of 0, AddTextPrinter's loop) would lose everything after a page break.
 *
 * Ruby and Sapphire have their own text engine: UpdateWindowText prints a letter, then sets a delay ([RS_DELAY]). A `b`
 * back to its print call there prints on until something else stops it (a wait for a button, a pause, the end).
 *
 * Found by its code in the ROM's first 64 KB, where every build keeps it, all or nothing ([find]): retail in every
 * language and the hacks on agbcc's build of that code. The hacks on pokeemerald-expansion 1.14 and later get the engine's
 * own instant speed turned on ([findNewer]). The other gcc builds (the expansion before 1.14, the hacks whose speed code is
 * their own) print through a RenderFont built into RunTextPrinters, with no room to change it in place: there the font
 * table's functions change instead ([findFonts]).
 *
 * Patched through [com.pokedaisy.app.MgbaCore.pkRomPatch] in 1-4 byte pieces, the file's bytes kept for the Poller's hash
 * and RetroAchievements' (pk_cheats.c).
 */
object InstantText {
    /** [value] over the ROM's [expect] at bus address [addr]. */
    class Write(val addr: Long, val expect: ByteArray, val value: ByteArray)

    class Patch(val writes: List<Write>)

    /** Where to look: every engine keeps its text code at the ROM's start. */
    private const val SEARCH = 0x10000
    private const val ROM_BASE = 0x08000000L

    private const val ANY = -1
    private const val ANY_BL_HIGH = -2   // the first half of a `bl`: 0xF0-0xF7
    private const val ANY_BL_LOW = -3    // the second half: 0xF8-0xFF

    /** RenderFont as agbcc built it, through its `bx r1`; 40 bytes, the gFonts literal straight after. */
    private val FONT = intArrayOf(
        0x10, 0xB5, 0x04, 0x1C, 0x61, 0x79, 0x08, 0x48, 0x02, 0x68, 0x48, 0x00, 0x40, 0x18, 0x80, 0x00, 0x80, 0x18, 0x01, 0x68,
        0x20, 0x1C, ANY, ANY_BL_HIGH, ANY, ANY_BL_LOW, 0x00, 0x04, 0x00, 0x0C, 0x02, 0x28, 0xF0, 0xD0, 0x10, 0xBC, 0x02, 0xBC,
        0x08, 0x47,
    )

    /** Where RenderFont's call to `_call_via_r1` sits, and where [FONT_CODE] has it. */
    private const val FONT_CALL = 0x16
    private const val NEW_CALL = 0x12

    /**
     * The new RenderFont, Thumb, for a function on a 4-byte boundary (its `ldr` reaches the literal at +0x28):
     *
     *     00 push {r4, lr}            ; 02 adds r4, r0, #0
     *     04 loop: ldrb r1, [r4, #5]  ; the font id
     *     06 movs r0, #12             ; 08 muls r1, r0     ; sizeof(struct FontInfo)
     *     0A ldr r0, =gFonts          ; 0C ldr r0, [r0]    ; 0E ldr r1, [r0, r1]
     *     10 adds r0, r4, #0          ; 12 bl _call_via_r1
     *     16 lsrs r1, r0, #1          ; 18 bcs done        ; RENDER_FINISH 1, RENDER_UPDATE 3: the game's
     *     1A bne loop                 ; RENDER_REPEAT 2, as the original
     *     1C strb r0, [r4, #0x1D]     ; RENDER_PRINT 0: textSpeed = 0, no wait after a letter
     *     1E ldr r1, [r4]             ; 20 ldrb r1, [r1]   ; the next character
     *     22 cmp r1, #0xF7            ; 24 bcc loop        ; a plain one: go on; a control code: the game copies the window
     *     26 done: pop {r4, pc}       ; callers are all Thumb
     */
    private val FONT_CODE = bytes(
        0x10, 0xB5, 0x04, 0x1C, 0x61, 0x79, 0x0C, 0x20, 0x41, 0x43, 0x07, 0x48, 0x00, 0x68, 0x41, 0x58, 0x20, 0x1C, 0, 0, 0, 0,
        0x41, 0x08, 0x05, 0xD2, 0xF3, 0xD1, 0x60, 0x77, 0x21, 0x68, 0x09, 0x78, 0xF7, 0x29, 0xEE, 0xD3, 0x10, 0xBD,
    )

    /** Ruby / Sapphire's UpdateWindowText: its `PrintNextChar(win)` and the switch on the state after it. */
    private val RS_PRINT = intArrayOf(0x20, 0x1C, ANY, ANY_BL_HIGH, ANY, ANY_BL_LOW, 0xE0, 0x8A, 0x0A, 0x28, 0x25, 0xD8, 0x80, 0x00)

    /** Its `state = WIN_STATE_CHAR_DELAY; delayCounter = GetTextDelay(win)` and the `return 0` after it. */
    private val RS_DELAY = intArrayOf(
        0x03, 0x20, 0xE0, 0x82, 0x20, 0x1C, 0x00, 0xF0, ANY, ANY_BL_LOW, 0x60, 0x73, 0x00, 0x20, 0x10, 0xBC, 0x02, 0xBC, 0x08, 0x47,
    )

    /** How far past [RS_PRINT] [RS_DELAY] sits in UpdateWindowText (the jump table between them). */
    private const val RS_GAP = 0x58

    private fun bytes(vararg v: Int) = ByteArray(v.size) { v[it].toByte() }

    /** The patch for [rom] (reads its first 64 KB), null where the code isn't known. */
    fun find(rom: Path): Patch? = runCatching {
        withRomFile(rom) { f -> find(LittleEndianBytes(f.readUpTo(0, SEARCH))) ?: FileLittleEndian(f).let { findNewer(it) ?: findFonts(it) } }
    }.getOrNull()

    /**
     * pokeemerald-expansion from 1.14 has an instant text speed of its own (the printers run until a wait, the engine's
     * own way), which GetPlayerTextSpeed answers when the save's option says so or when `FlagGet(FLAG_TEXT_SPEED_INSTANT)`
     * does - a flag most hacks leave at 0, so the call is there and always says no. Every such call near the text code
     * is replaced by the answer yes (`movs r0, #1; nop` over the `bl`), so the engine prints as on its own INSTANT.
     *
     * gcc builds GetPlayerTextSpeed into each of its users. Five are small routines of their own (the speed, the delay,
     * the repeats, the scroll speed, "is it instant"), each reading the option (`ldrb; lsls #29; lsrs #29; cmp #3;
     * bhi`: three bits of a SaveBlock2 byte, capped at INSTANT) and then testing FlagGet twice (`bl; cmp r0, #0; bne`
     * to the instant answer, and after mending a bad option `beq` back to the save's): those say which routine FlagGet
     * is and where the text code sits. RunTextPrinters right after them has two more copies with other branches. The
     * calls replaced are the ones to that routine with flag 0 (`movs r0, #0` before the `bl`, a `strb` between in the
     * mending path) from the first copy to [NEWER_SPAN] past the last: fourteen in every build measured.
     *
     * All or nothing: at least four small copies reading the same byte and calling one routine, and between
     * [NEWER_CALLS] such calls around them (the ROM has dozens of other FlagGet(0) calls elsewhere, for other switched-
     * off settings: never those). A build without the flag check (an older engine, a hack that took it out) has none.
     * Played headless (InstantTextTest's note): a long message shown by script, with and without the writes.
     */
    internal fun findNewer(rom: LittleEndianReader): Patch? {
        val n = rom.limit() and 1.inv()
        fun u16(at: Int) = rom.getShort(at).toInt() and 0xFFFF
        fun isCall(at: Int) = u16(at) and 0xF800 == 0xF000 && u16(at + 2) and 0xF800 == 0xF800
        val copies = ArrayList<Triple<Int, Int, Int>>()   // where, the option's byte, FlagGet
        var o = 6
        while (o + NEWER_REACH + 8 <= n) {
            // cmp rN, #3; bhi - after lsls #29 / lsrs #29 of a byte just loaded.
            if (u16(o) and 0xF8FF == 0x2803 && u16(o + 2) and 0xFF00 == 0xD800 &&
                u16(o - 2) and 0xFFC0 == 0x0F40 && u16(o - 4) and 0xFFC0 == 0x0740 && u16(o - 6) and 0xF800 == 0x7800
            ) {
                val tests = ArrayList<Pair<Int, Int>>()   // callee, the branch
                var q = o + 4
                while (q < o + NEWER_REACH) {
                    if (isCall(q)) {
                        if (u16(q + 4) == 0x2800 && u16(q + 6) and 0xFE00 == 0xD000) tests += blTarget(rom, q) to u16(q + 6)
                        q += 4
                    } else q += 2
                }
                val callee = tests.map { it.first }.distinct().singleOrNull()
                if (tests.size == 2 && callee != null && tests.count { it.second and 0x0100 != 0 } == 1) {
                    copies += Triple(o, u16(o - 6) shr 6 and 0x1F, callee)
                }
            }
            o += 2
        }
        if (copies.size !in NEWER_COPIES || copies.map { it.second to it.third }.distinct().size != 1) return null
        val flagGet = copies[0].third
        val writes = ArrayList<Write>()
        o = copies.first().first
        val end = minOf(copies.last().first + NEWER_SPAN, n - 4)
        while (o < end) {
            if (isCall(o)) {
                val zero = u16(o - 2) == MOVS_R0_0 || (u16(o - 4) == MOVS_R0_0 && u16(o - 2) and 0xF800 == 0x7000)
                if (zero && blTarget(rom, o) == flagGet) writes += Write(ROM_BASE + o, ByteArray(4) { rom.get(o + it) }, YES)
                o += 4
            } else o += 2
        }
        return if (writes.size in NEWER_CALLS) Patch(writes) else null
    }

    /** How far past a copy's `cmp #3` its second FlagGet test may be (0x32 in the engine's own builds). */
    private const val NEWER_REACH = 0x44
    /** The engine has five small copies; a hack may have dropped or added a user. */
    private val NEWER_COPIES = 4..8
    /** RunTextPrinters' calls end 0x20A past the last small copy at most in the builds measured. */
    private const val NEWER_SPAN = 0x300
    /** Fourteen in the engine's own builds: ten in the small copies, four in RunTextPrinters. */
    private val NEWER_CALLS = 12..24
    private const val MOVS_R0_0 = 0x2000
    /** `movs r0, #1; nop`. */
    private val YES = bytes(0x01, 0x20, 0xC0, 0x46)

    /**
     * The builds whose RenderFont is inlined: what it calls are the font functions, one a font, named by a table in the
     * ROM (gFontInfos: a pointer, the glyph's size, the colours; 12 bytes a font). Each is the same few lines (note the
     * font's number in the printer once, then `bl RenderText`), and three of them (FONT_SHORT_COPY_1 to 3) print exactly
     * what FONT_SHORT does. So those three fonts' entries point at FONT_SHORT's, and the room their functions leave (108
     * bytes at least, side by side) takes [fontLoop]: the font's own function called until it stops answering "a letter was
     * printed", as [FONT_CODE] does, stopping at a control code. The other fonts' entries point into it.
     *
     * All or nothing: one table in the ROM with the engine's glyph sizes, its first six functions calling one RenderText,
     * the three copies' entries the same as FONT_SHORT's but for the pointer, their functions side by side and named by
     * nothing else, and the printer's delay byte read off RenderText's own countdown ([delayByte]: its place moved with the
     * engine). Monomyth's compiler made one function of them all: null.
     */
    internal fun findFonts(rom: LittleEndianReader): Patch? {
        val n = rom.limit() and 3.inv()
        fun size(at: Int) = rom.getInt(at + 4) and 0xFFFF
        fun code(at: Int): Int? = rom.getInt(at).let { p -> (p.toLong() - ROM_BASE - 1).takeIf { p and 1 == 1 && it in 0L until n - 0x100L }?.toInt() }
        var table = -1
        var o = 0
        while (o + FONTS_READ * 12 <= n) {
            if (size(o) == FONT_SIZES[0] && FONT_SIZES.indices.all { size(o + 12 * it) == FONT_SIZES[it] && code(o + 12 * it) != null }) {
                if (table >= 0) return null
                table = o
            }
            o += 4
        }
        if (table < 0) return null
        val fns = List(FONTS_READ) { code(table + 12 * it) }
        val first = fns.take(FONT_SIZES.size).filterNotNull()
        if (first.distinct().size != FONT_SIZES.size || COPIES.any { c -> (4 until 12).any { rom.get(table + 12 * c + it) != rom.get(table + 12 * SHORT + it) } }) return null
        fun renders(f: Int) = (f until f + 0x38 step 2).firstOrNull { half(rom, it) and 0xF800 == 0xF000 && half(rom, it + 2) and 0xF800 == 0xF800 }?.let { blTarget(rom, it) }
        val render = renders(first[0]) ?: return null
        if (first.any { renders(it) != render } || render !in 0 until n - DELAY_REACH) return null
        val copies = COPIES.map { first[it] }.sorted()
        val step = copies[1] - copies[0]
        if (copies[2] - copies[1] != step || step !in 0x24..0x40 || copies[0] % 4 != 0) return null
        // Side by side with FONT_SHORT's, before or after: nothing else lies between them.
        if (first[SHORT] != copies[0] - step && first[SHORT] != copies[2] + step) return null
        val named = copies.map { (ROM_BASE + it + 1).toInt() }
        o = 0
        var words = 0
        while (o < n) { if (rom.getInt(o) in named) words++; o += 4 }
        if (words != COPIES.size) return null
        val delay = delayByte(rom, render) ?: return null
        val room = 3 * step
        // The fonts to run through the loop: whatever fits of those whose function is the same few lines.
        val looped = (listOf(0, 1, SHORT) + (FONT_SIZES.size until FONTS_READ).filter { i -> fns[i]?.let { renders(it) == render && it !in copies } == true })
            .take((room - LOOP_SIZE) / 8)
        val code = fontLoop(looped.map { (ROM_BASE + fns[it]!! + 1).toInt() }, delay)
        val at = copies[0]
        val writes = (code.indices step 4).map { i -> Write(ROM_BASE + at + i, ByteArray(4) { rom.get(at + i + it) }, code.copyOfRange(i, i + 4)) }
        val pointers = (looped + COPIES).sorted().map { font ->
            val e = table + 12 * font
            val to = (ROM_BASE + at + 4 * looped.indexOf(if (font in COPIES) SHORT else font) + 1).toInt()
            Write(ROM_BASE + e, ByteArray(4) { rom.get(e + it) }, bytes(to and 0xFF, to shr 8 and 0xFF, to shr 16 and 0xFF, to ushr 24))
        }
        return Patch(writes.filter { !it.expect.contentEquals(it.value) } + pointers)
    }

    /**
     * The new code for the fonts whose own functions are [fns], Thumb, on a 4-byte boundary:
     *
     *     per font: movs r1, #(4 * its place) ; b run
     *     run: push {r4, r5, lr}  ; movs r4, r0       ; adr r5, functions ; ldr r5, [r5, r1]
     *     loop: movs r0, r4       ; bl via
     *           cmp r0, #2        ; beq loop          ; RENDER_REPEAT, as the original
     *           cmp r0, #0        ; bne done          ; RENDER_FINISH 1, RENDER_UPDATE 3: the game's
     *           movs r1, #delay   ; strb r0, [r4, r1] ; RENDER_PRINT 0: no wait after a letter
     *           ldr r1, [r4]      ; ldrb r1, [r1]     ; the next character
     *           cmp r1, #0xF7     ; bcc loop          ; a plain one: go on; a control code: the game copies the window
     *     done: pop {r4, r5, pc}  ; via: bx r5
     *     functions: .word ...
     */
    private fun fontLoop(fns: List<Int>, delay: Int): ByteArray {
        val h = ArrayList<Int>()
        val run = fns.size * 2
        fns.indices.forEach { i -> h += 0x2100 or 4 * i; h += 0xE000 or (run - (h.size + 2) and 0x7FF) }
        val table = run + LOOP_SIZE / 2                                     // in halfwords, on a word
        h += 0xB530; h += 0x0004
        h += 0xA500 or (table - (h.size + 2 and 1.inv())) / 2
        h += 0x586D
        val loop = h.size
        h += 0x0020; h += 0xF000; h += 0xF800 or run + VIA - (h.size - 1 + 2)
        h += 0x2802; h += 0xD000 or (loop - (h.size + 2) and 0xFF)
        h += 0x2800; h += 0xD100 or (run + VIA - 1 - (h.size + 2))
        h += 0x2100 or delay; h += 0x5460; h += 0x6821; h += 0x7809
        h += 0x29F7; h += 0xD300 or (loop - (h.size + 2) and 0xFF)
        h += 0xBD30; h += 0x4728
        while (h.size < table) h += 0x46C0
        fns.forEach { h += it and 0xFFFF; h += it ushr 16 }
        return ByteArray(h.size * 2) { (h[it / 2] shr 8 * (it and 1)).toByte() }
    }

    /** The printer's delayCounter in RenderText at [f]: its pause counts it down (`ldrb rX, [r0, #k]; cmp rX, #0; ...;
     * subs rX, #1; strb rX, [r0, #k]`, the offset in a register where it's past 0x1F). The first one there. */
    private fun delayByte(rom: LittleEndianReader, f: Int): Int? {
        for (a in f + 8 until f + DELAY_REACH step 2) {
            val x = half(rom, a) and 7
            val dec = half(rom, a)
            val r = if (dec and 0xF8FF == 0x3801) dec shr 8 and 7 else if (dec and 0xFFC0 == 0x1E40 && dec shr 3 and 7 == x) x else continue
            val st = half(rom, a + 2)
            if (st and 7 != r) continue
            val base = st shr 3 and 7
            val loaded = (1..8).map { half(rom, a - 2 * it) }
            if (st and 0xF800 == 0x7000 && loaded.any { it == (st or 0x0800) }) return st shr 6 and 0x1F
            // strb rX, [rB, rO] with rO last set by a `movs`, and the matching ldrb before it.
            if (st and 0xFE00 == 0x5400 && loaded.any { it == (st or 0x0800) }) {
                val off = st shr 6 and 7
                for (reg in listOf(off, base)) loaded.firstOrNull { it and 0xFF00 == (0x2000 or (reg shl 8)) }?.let { return it and 0xFF }
            }
        }
        return null
    }

    private fun half(rom: LittleEndianReader, at: Int) = if (at in 0..rom.limit() - 2) rom.getShort(at).toInt() and 0xFFFF else 0

    /** gFontInfos' first six fonts, `maxLetterWidth | maxLetterHeight << 8`: small, normal, short and its three copies. */
    private val FONT_SIZES = listOf(0x0C05, 0x1006, 0x0E06, 0x0E06, 0x0E06, 0x0E06)
    private const val SHORT = 2
    private val COPIES = listOf(3, 4, 5)
    /** The table is read this far: the narrow fonts follow the braille one (6) and an empty one (9). */
    private const val FONTS_READ = 14
    /** [fontLoop]'s bytes without its 8 a font, and its `bx r5`'s halfword after the entries. */
    private const val LOOP_SIZE = 40
    private const val VIA = 18
    private const val DELAY_REACH = 0x700

    fun find(rom: LittleEndianReader): Patch? {
        val font = matches(rom, FONT)
        val print = matches(rom, RS_PRINT)
        val delay = matches(rom, RS_DELAY)
        return when {
            font.size == 1 && print.isEmpty() -> fontPatch(rom, font[0])
            font.isEmpty() && print.size == 1 && delay == listOf(print[0] + RS_GAP) -> rubyPatch(rom, print[0], delay[0])
            else -> null
        }
    }

    /**
     * The patch with its code at a game kit's places ([com.pokedaisy.app.companion.kits.KitFeatures]), anywhere in the ROM:
     * one = RenderFont, two = Ruby / Sapphire's PrintNextChar call and the delay after it. Null if the shapes aren't there.
     */
    fun findAt(rom: LittleEndianReader, at: List<Int>): Patch? = when (at.size) {
        1 -> at[0].takeIf { matchesAt(rom, it, FONT) && it + FONT_CODE.size <= rom.limit() }?.let { fontPatch(rom, it) }
        2 -> if (matchesAt(rom, at[0], RS_PRINT) && matchesAt(rom, at[1], RS_DELAY) && at[1] > at[0] && at[1] + 4 - at[0] <= 0x800)
            rubyPatch(rom, at[0], at[1]) else null
        else -> null
    }

    private fun matches(rom: LittleEndianReader, sig: IntArray): List<Int> {
        val out = ArrayList<Int>()
        val end = minOf(rom.limit(), SEARCH) - sig.size - 4
        var o = 0
        while (o <= end) {
            if (matchesAt(rom, o, sig)) out += o
            o += 2
        }
        return out
    }

    private fun matchesAt(rom: LittleEndianReader, o: Int, sig: IntArray): Boolean {
        if (o < 0 || o % 2 != 0 || o + sig.size + 4 > rom.limit()) return false
        return sig.indices.all { i ->
            val b = rom.get(o + i).toInt() and 0xFF
            when (sig[i]) {
                ANY -> true
                ANY_BL_HIGH -> b in 0xF0..0xF7
                ANY_BL_LOW -> b in 0xF8..0xFF
                else -> b == sig[i]
            }
        }
    }

    private fun fontPatch(rom: LittleEndianReader, at: Int): Patch? {
        if (at % 4 != 0) return null   // FONT_CODE's `ldr` counts on it
        val code = FONT_CODE.copyOf()
        bl(at + NEW_CALL, blTarget(rom, at + FONT_CALL)).copyInto(code, NEW_CALL)
        val writes = (0 until code.size step 4).map { i ->
            Write(ROM_BASE + at + i, ByteArray(4) { rom.get(at + i + it) }, code.copyOfRange(i, i + 4))
        }.filter { !it.expect.contentEquals(it.value) }
        return Patch(writes)
    }

    private fun rubyPatch(rom: LittleEndianReader, print: Int, delay: Int): Patch {
        val branch = 0xE000 or (((print - (delay + 4)) shr 1) and 0x7FF)
        return Patch(listOf(Write(ROM_BASE + delay, ByteArray(2) { rom.get(delay + it) }, bytes(branch and 0xFF, branch shr 8))))
    }

    /** Where the `bl` at [at] goes (a ROM offset). */
    private fun blTarget(rom: LittleEndianReader, at: Int): Int {
        val h1 = (rom.get(at).toInt() and 0xFF) or ((rom.get(at + 1).toInt() and 0xFF) shl 8)
        val h2 = (rom.get(at + 2).toInt() and 0xFF) or ((rom.get(at + 3).toInt() and 0xFF) shl 8)
        var hi = h1 and 0x7FF
        if (hi and 0x400 != 0) hi -= 0x800
        return at + 4 + (hi shl 12) + ((h2 and 0x7FF) shl 1)
    }

    /** A `bl` at [at] to [target], both ROM offsets. */
    private fun bl(at: Int, target: Int): ByteArray {
        val off = (target - (at + 4)) shr 1
        val h1 = 0xF000 or ((off shr 11) and 0x7FF)
        val h2 = 0xF800 or (off and 0x7FF)
        return bytes(h1 and 0xFF, h1 shr 8, h2 and 0xFF, h2 shr 8)
    }
}
