package com.pokedaisy.app.companion.data

import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized
import okio.Path

/**
 * LAST BALL (the BATTLE tab's ball button): a Poké Ball thrown in one tap, without the bag. In Gen 3 the player's battle
 * controller picks BAG, the engine asks for an item (PlayerHandleChooseItem: a fade to black, then
 * `OpenBagAndChooseItem`, which opens the bag and leaves `CompleteWhenChoseItem` waiting), and the bag hands
 * `gSpecialVar_ItemId` back. The throw catches the controller at `OpenBagAndChooseItem`, before the bag opens: the ball
 * goes into `gSpecialVar_ItemId`, the controller is put on `CompleteWhenChoseItem` and the fade is turned round
 * (`BeginNormalPaletteFade(all, 0, 0, 0)`: a fade to nothing, the palettes as they were). The game then throws the ball
 * itself, with its own animation, text and catch.
 *
 * The bag checks the game makes before a throw ([canThrow]) are the companion's then: a wild battle, one foe, room for the
 * catch (a party under six or a box with a free slot), a ball in the bag.
 *
 * [find] reads the functions from the ROM, from the config's `completeWhenChoseItem` / `battlerControllerFuncs`: agbcc's
 * shape in FireRed / LeafGreen / Emerald (OpenBagAndChooseItem right before CompleteWhenChoseItem, PlayerHandleChooseItem the
 * one function holding it in its pool, its first call BeginNormalPaletteFade); Ruby / Sapphire's the same, OpenBagAndChooseItem
 * 4 bytes shorter. Played headless on FireRed rev 1, Emerald, Japanese Emerald, German FireRed and Ruby rev 1.
 */
object BattleBall {
    class Fns(
        val controllerFuncs: Long,
        val openBag: Long,
        val completeWhenChose: Long,
        val itemIdVar: Long,
        val paletteFade: Long,
        val beginNormalPaletteFade: Long,
        /** gPaletteFade's `active` bit: its byte, then its bit there (retail's +7, 0x80; Epsilon Emerald's +0x11, 0x01). */
        val paletteActiveOff: Int = 7,
        val paletteActiveMask: Int = 0x80,
    )

    private const val ROM_BASE = 0x08000000L
    /** OpenBagAndChooseItem's distance before CompleteWhenChoseItem in agbcc's builds: FireRed / LeafGreen / Emerald's, then
     * Ruby / Sapphire's (its function 4 bytes shorter). */
    private val OPEN_BAG_BEFORE = listOf(0x3C, 0x38)

    private val cache = HashMap<String, Fns?>()
    private val lock = SynchronizedObject()

    /** The functions in [rom] for a config with [completeWhenChose] / [controllerFuncs], or null. Reads the file (a window
     * at a time): off the UI thread; cached per file. */
    fun find(rom: Path, completeWhenChose: Long, controllerFuncs: Long): Fns? {
        if (completeWhenChose == 0L || controllerFuncs == 0L) return null
        val key = fileKey(rom) + ":" + completeWhenChose.toString(16)
        synchronized(lock) { if (key in cache) return cache[key] }
        val found = runCatching {
            withRomFile(rom) { find(FileLittleEndian(it), completeWhenChose, controllerFuncs) }
        }.getOrNull()
        synchronized(lock) { cache[key] = found }
        return found
    }

    fun find(rom: LittleEndianReader, completeWhenChose: Long, controllerFuncs: Long): Fns? {
        val c = ((completeWhenChose and 0xFFFFFFFEL) - ROM_BASE).toInt()
        if (c < 0 || c + 0x40 > rom.limit()) return null
        val ctl = controllerFuncs and 0xFFFFFFFFL
        return findAgbcc(rom, c, ctl) ?: findGcc(rom, c, ctl)
    }

    /** Original agbcc shape (retail FireRed / LeafGreen / Emerald / Ruby / Sapphire). */
    private fun findAgbcc(rom: LittleEndianReader, c: Int, ctl: Long): Fns? {
        if (c < 0x3C) return null
        // CompleteWhenChoseItem: push {lr}; ldr gMain; ldr r1,[r0,#4]; ldr BattleMainCB2; cmp; bne; ldr gPaletteFade; ...
        // ldr gSpecialVar_ItemId; ldrh r1,[r0].
        if (half(rom, c) != 0xB500 || half(rom, c + 0x1A) != 0x8801) return null
        val paletteFade = literal(rom, c + 0x0C) ?: return null
        val itemId = literal(rom, c + 0x18) ?: return null
        if (!ewram(paletteFade) || !ewram(itemId)) return null
        // The fade's `active` as the function tests it: a rebuild can have the shape with another struct (Epsilon Emerald's:
        // clearing retail's bit there left the fade to black running, and the battle went on in black).
        val active = activeBit(rom, c + 0x0E) ?: return null
        // OpenBagAndChooseItem: push {lr}; ldr gPaletteFade; ... ldr gBattlerControllerFuncs; ... ldr CompleteWhenChoseItem|1.
        // 0x3C bytes before CompleteWhenChoseItem in FireRed / LeafGreen / Emerald, 0x38 in Ruby / Sapphire.
        val o = OPEN_BAG_BEFORE.map { c - it }.firstOrNull { o ->
            half(rom, o) == 0xB500 && literal(rom, o + 2) == paletteFade && literal(rom, o + 0x0E) == ctl &&
                literal(rom, o + 0x18) == ROM_BASE + c + 1
        } ?: return null
        // PlayerHandleChooseItem: the one pool word OpenBagAndChooseItem|1; the function's first call is the fade.
        val want = (ROM_BASE + o + 1).toInt()
        var at = -1
        var i = 0
        while (i + 4 <= rom.limit()) {
            if (rom.getInt(i) == want) { if (at >= 0) return null; at = i }
            i += 4
        }
        if (at < 0) return null
        val start = (at - 2 downTo maxOf(0, at - 0x60) step 2).firstOrNull { half(rom, it) == 0xB530 } ?: return null
        // movs r0,#1; rsbs r0,r0,#0; movs r1,#0; str r1,[sp]; movs r2,#0; movs r3,#0x10; bl BeginNormalPaletteFade
        val call = start + 0x10
        if (half(rom, start + 4) != 0x2001 || half(rom, start + 0x0E) != 0x2310) return null
        val fade = blTarget(rom, call) ?: return null
        return Fns(ctl, ROM_BASE + o, ROM_BASE + c, itemId, paletteFade, ROM_BASE + fade, active.first, active.second)
    }

    /** arm-none-eabi-gcc shape (pokeemerald-expansion hacks): derives OpenBagAndChooseItem, gPaletteFade,
     * gSpecialVar_ItemId and BeginNormalPaletteFade structurally via literal-pool references and Thumb patterns. */
    private fun findGcc(rom: LittleEndianReader, c: Int, ctl: Long): Fns? {
        // 1. Scan CompleteWhenChoseItem for gPaletteFade (EWRAM -> ldrb [r, #imm]) and gSpecialVar_ItemId (EWRAM -> ldrh [r, #0]).
        val cEnd = fnEnd(rom, c, 0x48)
        var paletteFade: Long? = null
        var active: Pair<Int, Int>? = null
        var itemId: Long? = null
        var p = c
        while (p < cEnd) {
            val ins = half(rom, p)
            val lit = literal(rom, p)
            if (lit != null && ewram(lit)) {
                val reg = (ins shr 8) and 7
                var q = p + 2
                while (q < minOf(cEnd, p + 14)) {
                    val ni = half(rom, q)
                    if (paletteFade == null && (ni and 0xF800) == 0x7800 && ((ni shr 3) and 7) == reg) {
                        val off = (ni shr 6) and 0x1F
                        if (off in 4..20) { paletteFade = lit; active = activeBit(rom, q); break }
                    }
                    if (itemId == null && lit != paletteFade && (ni and 0xFFC0) == 0x8800 && ((ni shr 3) and 7) == reg) {
                        itemId = lit; break
                    }
                    if (writesLowReg(ni, reg)) break
                    q += if ((ni and 0xF800) == 0xF000) 4 else 2
                }
            }
            p += 2
        }
        val pf = paletteFade ?: return null
        val item = itemId ?: return null
        val (activeOff, activeMask) = active ?: return null

        // 2. Find OpenBagAndChooseItem: its literal pool holds CompleteWhenChoseItem|1 alongside gPaletteFade and controllerFuncs.
        val cwciPtr = (ROM_BASE + c + 1).toInt()
        val cwciPool = findWordNearThenAll(rom, c, cwciPtr) { at ->
            poolContains(rom, at, pf.toInt(), 0x20) && poolContains(rom, at, ctl.toInt(), 0x20)
        }.singleOrNull() ?: return null

        // Locate the first ldr loading gPaletteFade in OpenBagAndChooseItem; gcc may hoist ldr/lsls before push {lr}.
        val ldrFade = (maxOf(0, cwciPool - 0x48)..(cwciPool - 4) step 2).firstOrNull { o ->
            literal(rom, o) == pf
        } ?: return null

        // 3. Find PlayerHandleChooseItem: holds OpenBagAndChooseItem|1 in its pool alongside controllerFuncs.
        // Try exact entry point candidates right at or just before ldrFade (gcc may emit push/lsls before or after ldrFade).
        val candidates = (ldrFade downTo maxOf(0, ldrFade - 8) step 2).map { o -> o to (ROM_BASE + o + 1).toInt() }
        var openBag = -1
        var handlePool = -1
        for ((o, ptr) in candidates) {
            val hits = findWordNearThenAll(rom, c, ptr) { at -> poolContains(rom, at, ctl.toInt(), 0x20) }
            if (hits.size == 1) {
                if (openBag >= 0) return null
                openBag = o
                handlePool = hits[0]
            }
        }
        if (openBag < 0 || handlePool < 0) return null

        // 4. Find BeginNormalPaletteFade: the first bl in PlayerHandleChooseItem (before loading OpenBagAndChooseItem|1)
        // whose target function loads gPaletteFade.
        val ldrOpenBag = (handlePool - 2 downTo maxOf(0, handlePool - 0x60) step 2).firstOrNull { o ->
            literal(rom, o) == ROM_BASE + openBag + 1
        } ?: return null
        val fadeTarget = (maxOf(0, ldrOpenBag - 0x38)..(ldrOpenBag - 4) step 2).firstNotNullOfOrNull { o ->
            val tgt = blTarget(rom, o) ?: return@firstNotNullOfOrNull null
            if (tgt in 0 until rom.limit() - 0x20 && loadsWord(rom, tgt, pf, 0x40)) tgt else null
        } ?: return null

        return Fns(ctl, ROM_BASE + openBag, ROM_BASE + c, item, pf, ROM_BASE + fadeTarget, activeOff, activeMask)
    }

    /** The bit the code from [at] (`ldrb rD, [rB, #off]`) tests, as (offset, mask), null if it doesn't test one: `movs rM,
     * #mask; ands` / `tst`, `lsls rX, rD, #n` with the sign (or, at 31, anything left) asked about, or `cmp rD, #0x7F`
     * (over it = the top bit). */
    private fun activeBit(rom: LittleEndianReader, at: Int): Pair<Int, Int>? {
        val ldrb = half(rom, at)
        if (ldrb and 0xF800 != 0x7800) return null
        val off = (ldrb shr 6) and 0x1F
        val reg = ldrb and 7
        var mask = -1
        var maskReg = -1
        for (o in at + 2..at + 12 step 2) {
            val ins = half(rom, o)
            when {
                ins and 0xF800 == 0x2000 -> { maskReg = (ins shr 8) and 7; mask = ins and 0xFF }   // movs rM, #mask
                ins and 0xFFC0 == 0x4000 || ins and 0xFFC0 == 0x4200 -> {                           // ands / tst
                    val pair = setOf(ins and 7, (ins shr 3) and 7)
                    return if (mask > 0 && mask and (mask - 1) == 0 && pair == setOf(reg, maskReg)) off to mask else null
                }
                ins and 0xF800 == 0x0000 && (ins shr 3) and 7 == reg && (ins shr 6) and 0x1F in 24..31 ->   // lsls rX, rD, #n
                    return off to (1 shl (31 - ((ins shr 6) and 0x1F)))
                ins == 0x2800 or (reg shl 8) or 0x7F -> return off to 0x80
                ins and 0xF000 == 0xD000 -> return null
            }
        }
        return null
    }

    /** Whether Thumb-1 instruction [ni] writes to low register [reg] (0..7) or clobbers it via `bl`. */
    private fun writesLowReg(ni: Int, reg: Int): Boolean = when {
        ni < 0x2000 -> (ni and 7) == reg
        ni < 0x4000 -> (ni and 0xF800) != 0x2800 && ((ni shr 8) and 7) == reg
        ni < 0x4400 -> (ni and 0x03C0) !in setOf(0x0200, 0x0280, 0x02C0) && (ni and 7) == reg
        ni < 0x4800 -> (ni and 0x0300) in setOf(0x0000, 0x0200) && (ni and 0x0080) == 0 && (ni and 7) == reg
        ni < 0x5000 -> ((ni shr 8) and 7) == reg
        ni < 0x6000 -> ((ni and 0x0800) != 0 || (ni and 0x0600) == 0x0600) && (ni and 7) == reg
        ni < 0x9000 -> (ni and 0x0800) != 0 && (ni and 7) == reg
        ni < 0xA000 -> (ni and 0x0800) != 0 && ((ni shr 8) and 7) == reg
        ni < 0xB000 -> ((ni shr 8) and 7) == reg
        (ni and 0xFE00) == 0xBC00 -> (ni and (1 shl reg)) != 0
        (ni and 0xFC00) == 0xB200 || (ni and 0xFC00) == 0xBA00 -> (ni and 7) == reg
        (ni and 0xF800) == 0xC800 -> ((ni shr 8) and 7) == reg || (ni and (1 shl reg)) != 0
        (ni and 0xF800) == 0xF000 -> reg <= 3
        else -> false
    }

    /** End of code before the function's literal pool (at most [maxLen] bytes from [start]). */
    private fun fnEnd(rom: LittleEndianReader, start: Int, maxLen: Int): Int {
        var end = minOf(rom.limit() - 2, start + maxLen)
        var o = start
        while (o < end) {
            val ins = half(rom, o)
            if (ins and 0xF800 == 0x4800) {
                val addr = ((o + 4) and 3.inv()) + ((ins and 0xFF) shl 2)
                if (addr in (o + 2) until end) end = addr
            }
            o += 2
        }
        return end
    }

    private fun poolContains(rom: LittleEndianReader, center: Int, word: Int, radius: Int): Boolean {
        val lo = maxOf(0, (center - radius) and 3.inv())
        val hi = minOf(rom.limit() - 4, center + radius)
        var o = lo
        while (o <= hi) {
            if (rom.getInt(o) == word) return true
            o += 4
        }
        return false
    }

    /** Search near [anchor] (±0x8000, same translation unit) first; fall back to full ROM if none found. */
    private fun findWordNearThenAll(rom: LittleEndianReader, anchor: Int, word: Int, pred: (Int) -> Boolean): List<Int> {
        val lo = maxOf(0, (anchor - 0x8000) and 3.inv())
        val hi = minOf(rom.limit() - 4, anchor + 0x8000)
        val near = ArrayList<Int>()
        var o = lo
        while (o <= hi) {
            if (rom.getInt(o) == word && pred(o)) near += o
            o += 4
        }
        if (near.isNotEmpty()) return near
        val all = ArrayList<Int>()
        o = 0
        while (o + 4 <= rom.limit()) {
            if (rom.getInt(o) == word && pred(o)) all += o
            o += 4
        }
        return all
    }

    private fun loadsWord(rom: LittleEndianReader, start: Int, want: Long, maxLen: Int): Boolean {
        val end = fnEnd(rom, start, maxLen)
        var o = start
        while (o < end) {
            if (literal(rom, o) == want) return true
            o += 2
        }
        return false
    }

    /** The bag's balls, in its order (the POKé BALLS pocket, any held; Black / White's and their sequels' are among the Items:
     * [isGen5Ball]). */
    fun balls(items: List<ItemView>): List<ItemView> =
        items.filter { (it.pocket == POCKET_POKE_BALLS || isGen5Ball(it.itemId)) && it.quantity > 0 }

    /** The ball the button throws: [last] if the bag has it, else the bag's first ball; null = none. Never a Master Ball
     * the player didn't throw last themselves: there's one, and a tap would spend it. */
    fun pick(items: List<ItemView>, last: Int?): ItemView? = balls(items).let { b ->
        b.firstOrNull { it.itemId == last } ?: b.firstOrNull { !isMasterBall(it.itemId) }
    }

    /** The ball a battle's sample shows thrown: one whose count dropped since [before] (null = none). */
    fun thrown(before: List<ItemView>, now: List<ItemView>): Int? {
        val had = balls(before).associate { it.itemId to it.quantity }
        val has = balls(now).associate { it.itemId to it.quantity }
        return had.entries.firstOrNull { (id, n) -> (has[id] ?: 0) < n }?.key
    }

    /** Whether the game would let [snap]'s player throw a ball now (the bag's own checks): a wild battle with one foe and
     * room for the catch. Unknown boxes with a full party = no. */
    fun canThrow(snap: SnapshotView): Boolean {
        if (!snap.inBattle || !ShinyHunt.wild(snap) || snap.battleOpponent.size != 1) return false
        if (snap.party.size < PARTY_SIZE) return true
        val boxes = snap.pcBoxes ?: return false
        return boxes.boxes.any { b -> b.mons.size < BOX_SLOTS || b.mons.any { it == null } }
    }

    private const val BOX_SLOTS = 30

    private fun ewram(a: Long) = a in 0x02000000L until 0x02040000L

    private fun half(rom: LittleEndianReader, at: Int) = rom.getShort(at).toInt() and 0xFFFF

    /** The word an `ldr rX, [pc, #n]` at [at] loads; null if it isn't one. */
    private fun literal(rom: LittleEndianReader, at: Int): Long? {
        val ins = half(rom, at)
        if (ins and 0xF800 != 0x4800) return null
        val addr = ((at + 4) and 3.inv()) + ((ins and 0xFF) shl 2)
        return rom.getInt(addr).toLong() and 0xFFFFFFFFL
    }

    private fun blTarget(rom: LittleEndianReader, at: Int): Int? {
        val h1 = half(rom, at)
        val h2 = half(rom, at + 2)
        if (h1 and 0xF800 != 0xF000 || h2 and 0xF800 != 0xF800) return null
        var hi = h1 and 0x7FF
        if (hi and 0x400 != 0) hi -= 0x800
        return at + 4 + (hi shl 12) + ((h2 and 0x7FF) shl 1)
    }
}
