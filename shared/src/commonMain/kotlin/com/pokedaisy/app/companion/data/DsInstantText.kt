package com.pokedaisy.app.companion.data

/**
 * INSTANT TEXT on the Gen 4 DS games (2026-11-18): HeartGold / SoulSilver, Platinum and their language carts.
 *
 * Their text printer task (text.c's RunTextPrinter) renders one step a frame: `switch (RenderFont(printer))`, PRINT (a letter
 * drawn) copies the window to VRAM and goes on to the callback, FINISH destroys the printer, UPDATE (a delay, a wait for a
 * button, a line scrolling) runs the callback. Its one `bl RenderFont` is pointed at a routine of ours ([CODE], in the spare
 * ITCM at [ROUTINE]): RenderFont again after each letter, the printer's letter delay (+0x2A) zeroed, until it stops printing -
 * a wait, a page break, a scroll, a pause or the end - then PRINT back to the caller (which copies the window and runs its
 * callback); if the text ended there it copies the window itself and returns FINISH. So a page comes up whole, at any
 * TEXT SPEED, and every wait for A / B, scroll and page break still happens. At most 255 letters a frame.
 *
 * Found in the ARM9 as it runs ([find]: the call and the switch's compares around it, one place in every Gen 4 cart: HG / SS
 * 0x02020310 in English, French, German, Spanish, Italian and Europe rev 10, Japanese 0x0201FFB0, Korean 0x020202A8;
 * Platinum 0x0201D9A0, French / Spanish 0x0201DA10), RenderFont and CopyWindowToVram from that code's own calls. Played
 * headless on HeartGold: a wild battle's "Wild ... appeared!" and "Go! ...!" came up whole in one frame, the battle went on.
 *
 * Black / White / Black 2 / White 2 ([findGen5], 2026-12-13; no decomp, Black 2's read by hand): their printer counts a wait
 * down (+0x1E) and otherwise prints as many letters a step as the printer says (+0x1B, or +0x1D while a flag is set), leaving
 * the loop at any wait for A / B, page break or control code. Both loads become `movs r4, #0xFF`: no routine of ours, six
 * bytes in place. Black 0x0201CFCA, White 0x0201CFE6, Black 2 0x0202254E, White 2 0x0202257A. Played headless on Black 2: a
 * wild battle's "Wild ... appeared!" came up in 2 frames (13 without), "Go! ...!" whole, the battle went on.
 */
object DsInstantText {
    /**
     * Where the routine goes in the spare ITCM the call hook uses: pk_nds_call_abi.h's PK_NDS_INSTANT_TEXT_ADDR, a range
     * ([ROUTINE_MAX] bytes) its map keeps clear of the call helpers. DsInstantTextTest checks both agree with the header.
     */
    const val ROUTINE = 0x01FFF000L
    const val ROUTINE_MAX = 0x100

    /** The routine (`scripts/ds_instant_text.s`, assembled with llvm-mc for thumbv5te); its two calls are filled per cart. */
    private val CODE = hex("70b5041c0025201cfff7faff002807d10135ff2d0dd20026211c2a310e70f2e7002d07d0012804d16068fff7e9ff012000e0002070bd")
    private const val CALL_RENDER = 0x08
    private const val CALL_COPY = 0x2A

    /** The Gen 5 carts [findGen5] was played on (code to revision): USA / Europe. */
    val GEN5_CARTS = setOf("IRBO" to 0, "IRAO" to 0, "IREO" to 0, "IRDO" to 0)

    /**
     * Whether a Gen 5 game gets [findGen5]'s INSTANT TEXT: one of [GEN5_CARTS] off a hack's header ([hack]), or Boundless
     * Black 2 ([boundless], its own code IMWE) on a build Black 2's helpers were tried on ([BoundlessBlack2.gen5QolProven]):
     * its ARM9 keeps Black 2's printer at Black 2's address, the only one [findGen5] finds in its RAM. Played headless on
     * v1.0.9, v1.1.0 and the Definitive Edition (2026-12-13): "A wild ... appeared!" in 2 frames instead of 12-14.
     */
    fun gen5Offered(code: String, rev: Int, hack: Boolean, boundless: BoundlessBlack2.Build? = null): Boolean =
        !hack && (code to rev) in GEN5_CARTS || code == BoundlessBlack2.CODE && BoundlessBlack2.gen5QolProven(boundless)

    /** What [find] found: the bytes to change ([site]: their address; [original] / [patched]) and the routine of ours they
     * call (empty for Gen 5's, changed in place). */
    class Found(val site: Long, val original: ByteArray, val patched: ByteArray, val routine: ByteArray)

    private const val ARM9 = 0x02000000L
    private const val SCAN = 0x100000
    private const val ANY = -1

    /** `adds r0, r4, #0; bl RenderFont; cmp r0, #0; beq; cmp r0, #1; beq; cmp r0, #3; beq; pop {r4, pc}; ldr r0, [r4, #4]`. */
    private val SIG = intArrayOf(
        0x20, 0x1C, ANY, ANY, ANY, ANY, 0x00, 0x28, 0x04, 0xD0, 0x01, 0x28, 0x0E, 0xD0, 0x03, 0x28, 0x03, 0xD0, 0x10, 0xBD, 0x60, 0x68,
    )

    /** How far into the printer task [SIG] sits, and what a task that jumps into a hack's own printer starts with
     * (`ldr r3, [pc]; bx r3`: HG Reloaded's): the code [SIG] finds never runs there. */
    private const val TASK = 0x24
    private val JUMPS_AWAY = hex("004b1847")

    /** The running hack prints with a printer of its own, where [find]'s patch would do nothing: HG Reloaded (its TEXT SPEED's
     * FAST puts a whole page up at once by itself). */
    val ownPrinter: Boolean get() = hgReloaded && activeGame == GameKind.HEARTGOLD

    /** The running game's printer task in its ARM9 (main RAM from 0x02000000), or null: not a Gen 4 printer, not found once.
     * Recognizes both unpatched (`bl RenderFont`) and already-patched (`bl ROUTINE`, e.g. from a state saved with Instant Text ON)
     * sites, recovering the verified original `RenderFont` target from the ITCM stub when patched. */
    fun find(read: (Long, Int) -> ByteArray): Found? {
        val ram = runCatching { read(ARM9, SCAN) }.getOrNull() ?: return null
        if (ram.size < SCAN) return null
        findGen5(ram)?.let { return it }
        val hits = ArrayList<Int>()
        var i = 0
        while (i + SIG.size + 6 <= ram.size && hits.size < 2) {
            if (matches(ram, i)) hits += i
            i += 2
        }
        val at = hits.singleOrNull() ?: return null
        if (at >= TASK && startsAt(ram, at - TASK, JUMPS_AWAY)) return null
        val site = ARM9 + at + 2
        val copy = blTargetAt(ARM9 + at + SIG.size, ram, at + SIG.size) ?: return null
        if (copy !in ARM9 until ARM9 + SCAN) return null
        val callTarget = blTargetAt(site, ram, at + 2) ?: return null
        val render = if (callTarget == ROUTINE) {
            recoverRenderFromRoutine(read, copy) ?: return null
        } else {
            callTarget
        }
        if (render !in ARM9 until ARM9 + SCAN) return null
        val routine = CODE.copyOf()
        bl(ROUTINE + CALL_RENDER, render).copyInto(routine, CALL_RENDER)
        bl(ROUTINE + CALL_COPY, copy).copyInto(routine, CALL_COPY)
        return Found(site, bl(site, render), bl(site, ROUTINE), routine)
    }

    /** `ldrb r0, [r5, #0x1E]; cmp r0, #0; beq +0; b <count down>; lsls r0, r1, #28; lsrs r0, r0, #31; beq +2`, then the two
     * letters-a-step loads (`ldrb r4, [r5, #0x1D]; b +0; ldrb r4, [r5, #0x1B]`, or ours) and `adds r0, r5, #0; adds r0, #0x22`. */
    private val GEN5_HEAD = hex("a87f002800d0")
    private val GEN5_MID = hex("0807c00f01d0")
    private val GEN5_LOADS = hex("6c7f00e0ec7e")
    private val GEN5_OURS = hex("ff2400e0ff24")
    private val GEN5_TAIL = hex("281c22300078c006c00f")

    /** Gen 5's printer step in [ram] (the ARM9 from 0x02000000), found once, unpatched or ours already. */
    internal fun findGen5(ram: ByteArray): Found? {
        var at = -1
        var i = 0
        while (i + 32 <= ram.size) {
            if (startsAt(ram, i, GEN5_HEAD) && (ram[i + 7].toInt() and 0xF8) == 0xE0 && startsAt(ram, i + 8, GEN5_MID) &&
                (startsAt(ram, i + 14, GEN5_LOADS) || startsAt(ram, i + 14, GEN5_OURS)) && startsAt(ram, i + 20, GEN5_TAIL)) {
                if (at >= 0) return null
                at = i
            }
            i += 2
        }
        if (at < 0) return null
        return Found(ARM9 + at + 14, GEN5_LOADS.copyOf(), GEN5_OURS.copyOf(), ByteArray(0))
    }

    private fun startsAt(b: ByteArray, at: Int, p: ByteArray): Boolean {
        for (k in p.indices) if (b[at + k] != p[k]) return false
        return true
    }

    private fun recoverRenderFromRoutine(read: (Long, Int) -> ByteArray, expectedCopy: Long): Long? {
        val stub = runCatching { read(ROUTINE, CODE.size) }.getOrNull() ?: return null
        if (stub.size < CODE.size) return null
        for (k in CODE.indices) {
            if (k in CALL_RENDER until CALL_RENDER + 4 || k in CALL_COPY until CALL_COPY + 4) continue
            if (stub[k] != CODE[k]) return null
        }
        val stubCopy = blTargetAt(ROUTINE + CALL_COPY, stub, CALL_COPY) ?: return null
        if (stubCopy != expectedCopy) return null
        return blTargetAt(ROUTINE + CALL_RENDER, stub, CALL_RENDER)
    }

    private fun matches(b: ByteArray, at: Int): Boolean {
        for (k in SIG.indices) if (SIG[k] != ANY && (b[at + k].toInt() and 0xFF) != SIG[k]) return false
        // The call is a `bl` (its two halves' tops F0-F7 / F8-FF); the one after `ldr r0, [r4, #4]` too.
        return isBl(b, at + 2) && isBl(b, at + SIG.size)
    }

    private fun isBl(b: ByteArray, at: Int) =
        (b[at + 1].toInt() and 0xF8) == 0xF0 && (b[at + 3].toInt() and 0xF8) == 0xF8

    private fun blTargetAt(siteAddr: Long, b: ByteArray, at: Int): Long? {
        if (!isBl(b, at)) return null
        val h1 = (b[at].toInt() and 0xFF) or ((b[at + 1].toInt() and 0xFF) shl 8)
        val h2 = (b[at + 2].toInt() and 0xFF) or ((b[at + 3].toInt() and 0xFF) shl 8)
        var off = ((h1 and 0x7FF) shl 12) or ((h2 and 0x7FF) shl 1)
        if (off and 0x400000 != 0) off -= 0x800000
        return siteAddr + 4 + off
    }

    /** A Thumb `bl` at [at] to [target]. */
    fun bl(at: Long, target: Long): ByteArray {
        val off = (target - (at + 4)).toInt()
        val h1 = 0xF000 or ((off shr 12) and 0x7FF)
        val h2 = 0xF800 or ((off shr 1) and 0x7FF)
        return byteArrayOf(h1.toByte(), (h1 shr 8).toByte(), h2.toByte(), (h2 shr 8).toByte())
    }

    /**
     * Twice a second on the emu thread: on, the call pointed at the routine (written first) where it's still the game's own;
     * off, put back where it's ours. A state loaded from the other setting is set right the same way.
     */
    fun sync(f: Found, on: Boolean, read: (Long, Int) -> ByteArray, write: (Long, ByteArray) -> Boolean) {
        val now = runCatching { read(f.site, f.original.size) }.getOrNull() ?: return
        if (on && now.contentEquals(f.original)) {
            if (f.routine.isEmpty() || write(ROUTINE, f.routine)) write(f.site, f.patched)
        } else if (!on && now.contentEquals(f.patched)) {
            write(f.site, f.original)
        }
    }

    private fun hex(s: String) = ByteArray(s.length / 2) { s.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
}
