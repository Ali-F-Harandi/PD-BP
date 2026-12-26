package com.pokedaisy.app.companion.data

import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized
import okio.Path

/**
 * REUSABLE TMS (SETTINGS > GAMEPLAY, GitHub #135): a TM stays in the bag after it teaches a move, as an HM does.
 *
 * The games use a TM up in the party menu's code, right after the move goes in: `if (item < ITEM_HM01)
 * RemoveBagItem(item, 1)`, which agbcc built as `movs r0, #0xA9; lsls r0, r0, #1; cmp rN, r0; bhi skip; adds r0, rN,
 * #0; movs r1, #1; bl RemoveBagItem` (rN = r1 or r4, the item). Turning that `bhi` into a plain `b` skips the removal
 * for every TM, so each one acts like an HM - and nothing else changes (the friendship it gives, the quest log, selling
 * and tossing all stay the game's). The FireRed engine has three such spots (CB2_UseItem after the TM case's animation,
 * CB2_UseTMHMAfterForgettingMove, Task_LearnedMove), Emerald and Ruby / Sapphire one (the party menu's last step).
 *
 * Found in the ROM by that code, no table per game ([find]): every site must call the same function, and there must be
 * as many as the engine has ([expectedSites], by the header's game code) - so retail in every language and revision,
 * and the hacks that kept that code (Emerald Legacy's agbcc rebuild, Kaizo, Orange Islands, FireRed Rocket Edition,
 * Ultra Violet, Celia), all get it. A hack that edited them in place did it to keep its TMs: [keptInPlace]. Radical Red's, Unbound's and SoulGold's TMs never run out by themselves ([BUILT_IN]), nor
 * do Gen 5's (Black). The hacks on pokeemerald-expansion keep the rule as data, a byte a TM ([findNewer]).
 *
 * Patched through [com.pokedaisy.app.MgbaCore.pkRomPatch]: only where the ROM holds the whole site, the file's bytes
 * kept for the Poller's hash and RetroAchievements' (pk_cheats.c).
 */
object ReusableTms {
    /** One spot: [expect] is the ROM from [at] (the compare through the RemoveBagItem call); the branch to patch sits
     * [BRANCH] bytes in. */
    class Site(val at: Long, val expect: ByteArray, private val patchAt: Long? = null, private val patchValue: ByteArray? = null) {
        /** What's written where: the GBA's `bhi` made a `b` ([ALWAYS_SKIP]), or a Game Boy cart's own edit ([GbGamePatches]). */
        val branch get() = patchAt ?: (at + BRANCH)
        val value: ByteArray get() = patchValue ?: ALWAYS_SKIP
        /** Where its call goes: the build's RemoveBagItem (0 for a site that isn't that code: [findNewer]'s, a Game Boy cart's). */
        val calls: Long get() = if (expect.size >= SITE_LEN) blTarget(at + 12, expect, 12) else 0
    }

    /** Where the `bhi` sits in a [Site]: after `movs`, `lsls`, `cmp`. */
    const val BRANCH = 6L
    /** A site's length: the six instructions and the call. */
    const val SITE_LEN = 16
    /** `b` to the same place as the `bhi` it replaces (offset 3 halfwords, as the `bhi`'s). */
    val ALWAYS_SKIP = byteArrayOf(0x03, 0xE0.toByte())

    /** Games whose own TMs never run out, so the row says so instead of offering it: Radical Red, Unbound and SoulGold
     * checked headless (a TM taught on their saves stayed in the bag: SoulGold v1.1.4 and v1.2's third build), Prism and
     * Polished Crystal (a bit per TM), Ambrosia (its TeachTMHM never calls ConsumeTM). */
    val BUILT_IN = setOf(GameKind.RADICAL_RED, GameKind.UNBOUND, GameKind.SOULGOLD, GameKind.PRISM, GameKind.POLISHED_CRYSTAL, GameKind.AMBROSIA, GameKind.BLACK, GameKind.WHITE, GameKind.BLACK2, GameKind.WHITE2)

    /** The running game keeps its own TMs: a [BUILT_IN] kind, or Origin HeartGold or HG Reloaded, which run as HEARTGOLD (a
     * TM taught headless stayed in their bags; HG Reloaded's file has [DsReusableTms]' own branch in place already, which
     * turning the option off would have undone). */
    val builtIn: Boolean get() = activeGame in BUILT_IN || ((originHeartGold || hgReloaded) && activeGame == GameKind.HEARTGOLD)

    /** How many sites the engine behind [code] (the header's game code) has: the FireRed engine (FireRed, LeafGreen,
     * Ultra Violet's PUVV) three, Emerald / Ruby / Sapphire one; 0 = not a Gen 3 code we know. */
    fun expectedSites(code: String): Int = when {
        code.startsWith("BPR") || code.startsWith("BPG") || code.startsWith("PUV") -> 3
        code.startsWith("BPE") || code.startsWith("AXV") || code.startsWith("AXP") -> 1
        else -> 0
    }

    private val cache = HashMap<String, List<Site>>()

    private val lock = SynchronizedObject()

    /** The sites in [rom], all or none. Reads the file (a window at a time, ~100 ms for 32 MB): call it off the UI thread; cached
     * per file. */
    fun find(rom: Path): List<Site> {
        val key = fileKey(rom)
        synchronized(lock) { cache[key]?.let { return it } }
        val found = runCatching {
            withRomFile(rom) { find(FileLittleEndian(it)) }
        }.getOrDefault(emptyList())
        synchronized(lock) { cache[key] = found }
        return found
    }

    fun find(rom: LittleEndianReader): List<Site> {
        if (rom.limit() < 0xC0) return emptyList()
        val code = asciiString(ByteArray(4) { rom.get(0xAC + it) })
        val want = expectedSites(code)
        if (want == 0) return emptyList()
        val sites = ArrayList<Site>()
        var o = 0
        val end = rom.limit() - SITE_LEN
        while (o <= end) {
            siteAt(rom, o)?.let { sites += it }
            o += 2
        }
        return sites.takeIf { it.size == want && it.map { s -> s.calls }.distinct().size == 1 }
            ?: findNewer(rom).ifEmpty { findFlagGated(rom) }.ifEmpty { keptInPlace(rom)?.left ?: emptyList() }
    }

    /**
     * A build whose TMs run out only behind a flag of its own (Modern Emerald: Task_LearnedMove removes a taught TM
     * `if (item < ITEM_HM01 && FlagGet(FLAG_FINITE_TMS) == TRUE)`, the flag an option its clerk sets). gcc's shape:
     * `movs rA, #0xA9; lsls rA, rA, #1; cmp rI, rA; bhi X; movs r0, #flag; bl FlagGet; cmp r0, #1; bne X; movs r1, #1;
     * movs r0, rI; bl RemoveBagItem`, at one place only. The `bne` becomes a `b` to X: the TM stays, flag or not.
     */
    internal fun findFlagGated(rom: LittleEndianReader): List<Site> {
        val code = asciiString(ByteArray(4) { rom.get(0xAC + it) })
        if (!code.startsWith("BPE")) return emptyList()
        fun h(at: Int) = rom.getShort(at).toInt() and 0xFFFF
        val hits = ArrayList<Site>()
        var o = 0
        val end = rom.limit() - FLAG_GATED_LEN
        while (o <= end) {
            val m = h(o)
            if (m and 0xF8FF == 0x20A9) {
                val a = (m shr 8) and 7
                val cmp = h(o + 4)
                val i = cmp and 7
                val bhi = h(o + 6)
                val shapeOk = h(o + 2) == (0x0040 or (a shl 3) or a) &&                    // lsls rA, rA, #1
                    cmp and 0xFFC0 == 0x4280 && (cmp shr 3) and 7 == a &&                    // cmp rI, rA
                    bhi and 0xFF00 == 0xD800 && h(o + 8) and 0xFF00 == 0x2000 &&             // bhi X; movs r0, #flag
                    h(o + 10) and 0xF800 == 0xF000 && h(o + 12) and 0xF800 == 0xF800 &&      // bl FlagGet
                    h(o + 14) == 0x2801 && h(o + 16) and 0xFF00 == 0xD100 &&                 // cmp r0, #1; bne X
                    h(o + 18) == 0x2101 && h(o + 20) == (i shl 3) &&                         // movs r1, #1; movs r0, rI
                    h(o + 22) and 0xF800 == 0xF000 && h(o + 24) and 0xF800 == 0xF800          // bl RemoveBagItem
                if (shapeOk) {
                    fun target(at: Int, off: Int) = at + 4 + off * 2
                    val bhiTo = target(o + 6, (bhi and 0xFF).toByte().toInt())
                    val bneOff = (h(o + 16) and 0xFF).toByte().toInt()
                    if (target(o + 16, bneOff) == bhiTo) {
                        val b = 0xE000 or (bneOff and 0x7FF)
                        hits += Site(ROM_BASE + o, ByteArray(FLAG_GATED_LEN) { rom.get(o + it) }, patchAt = ROM_BASE + o + 16,
                            patchValue = byteArrayOf((b and 0xFF).toByte(), (b shr 8).toByte()))
                    }
                }
            }
            o += 2
        }
        return hits.singleOrNull()?.let { listOf(it) } ?: emptyList()
    }

    /** [findFlagGated]'s site: the compare through the RemoveBagItem call. */
    private const val FLAG_GATED_LEN = 26

    /** What [readNewer] finds: the bytes to change, or that the game's TMs already stay ([builtIn]). */
    class Newer(val sites: List<Site>, val builtIn: Boolean)

    private val NOT_NEWER = Newer(emptyList(), false)

    /** [readNewer]'s sites. */
    internal fun findNewer(rom: LittleEndianReader): List<Site> = readNewer(rom).sites

    /**
     * pokeemerald-expansion (1.6 and later, by its RHHEXP block) keeps the rule as data: its party menu removes a taught
     * TM `if (!GetItemImportance(item))`, and its HMs stay because their record in gItemsInfo says importance 1. So each
     * TM's record gets the byte the HMs have at that place - the engine's own I_REUSABLE_TMS, one byte a TM, nothing in
     * its code touched. A TM then also can't be tossed, sold or given to hold, as an HM can't.
     *
     * Read from the ROM, nothing per game and no language's words: gItemsInfo from the Game Freak header (0x1C8), its
     * record size from the first four items' names (all Balls; a name pointer at +0x14, or the name in the record), the
     * TMs and HMs as the items named two capitals and a number ("TM01", "MT01", "HM01": the TMs are the large group, the
     * HMs the small one using the TMs' routine), and the byte as the place in a record where every HM holds one value
     * with importance 1 in its low bits, the Balls hold importance 0 and each TM holds the HMs' value or that value
     * without the bit. A hack may name its TMs after their moves and leave only its spare ones as "TM42" (Light and
     * Shadow: "Swift"), so once the routine and the byte are known every item on that routine is a TM too, whatever its
     * name. Where some TM lacks the bit at exactly one such place, those TMs are the sites; where none does
     * anywhere, the hack was built with reusable TMs ([Newer.builtIn]); anything less clear finds nothing.
     */
    internal fun readNewer(rom: LittleEndianReader): Newer {
        val limit = rom.limit()
        if (limit < 0x400) return NOT_NEWER
        // The RHHEXP block: "RHHEXP", the version's three bytes, then counts (the items' at +20).
        val block = (0..0x400 - 24).firstOrNull { o -> RHHEXP.indices.all { rom.get(o + it) == RHHEXP[it] } } ?: return NOT_NEWER
        val major = rom.get(block + 6).toInt() and 0xFF
        val minor = rom.get(block + 7).toInt() and 0xFF
        if (major < 1 || (major == 1 && minor < 6)) return NOT_NEWER
        val count = rom.getShort(block + 20).toInt() and 0xFFFF
        val items = (rom.getInt(0x1C8).toLong() and 0xFFFFFFFFL) - ROM_BASE
        if (count !in 300..2047 || items < 0x400 || items >= limit) return NOT_NEWER
        val base = items.toInt()
        fun u8(at: Int) = rom.get(at).toInt() and 0xFF
        fun word(at: Int) = rom.getInt(at).toLong() and 0xFFFFFFFFL
        fun romPointer(w: Long) = w in ROM_BASE until ROM_BASE + 0x02000000L

        /** An item's name bytes (up to 24) with [stride] and the name's place: behind a pointer at [off], or in the record. */
        fun name(k: Int, stride: Int, off: Int, pointer: Boolean): ByteArray? {
            var at = base + k * stride + off
            if (at < 0 || at + 4 > limit) return null
            if (pointer) {
                val p = word(at) - ROM_BASE
                if (p < 0 || p >= limit) return null
                at = p.toInt()
            }
            return ByteArray(minOf(24, limit - at)) { rom.get(at + it) }
        }
        fun capital(b: Byte) = (b.toInt() and 0xFF) in 0xBB..0xD4
        fun digit(b: Byte) = (b.toInt() and 0xFF) in 0xA1..0xAA
        /** A Ball's name in any language: a word or two of letters ending in "Ball" ("Master Ball", "Hyperball"). */
        fun isBall(n: ByteArray?): Boolean {
            if (n == null || !capital(n[0])) return false
            val end = n.indexOf(0xFF.toByte())
            if (end !in 5..14) return false
            if ((0 until end).any { val c = n[it].toInt() and 0xFF; c !in 0x00..0x2F && c !in 0xBB..0xEE }) return false
            val tail = n.copyOfRange(end - 4, end)
            return BALLS.any { it.contentEquals(tail) }
        }
        // The record: the first four items are Balls in every build.
        var layout: Triple<Int, Int, Boolean>? = null
        search@ for (pointer in listOf(true, false)) for (stride in 0x28..0x5C step 4) {
            if (base + count.toLong() * stride > limit) continue
            for (off in if (pointer) listOf(0x14) else (0..0x20 step 4).toList()) {
                if ((1..4).all { isBall(name(it, stride, off, pointer)) }) { layout = Triple(stride, off, pointer); break@search }
            }
        }
        val (stride, off, pointer) = layout ?: return NOT_NEWER
        fun at(k: Int, o: Int) = base + k * stride + o
        // The machines: two capitals and a number, by their two letters.
        val groups = LinkedHashMap<Int, ArrayList<Int>>()
        for (k in 1 until count) {
            val n = name(k, stride, off, pointer) ?: continue
            if (n.size < 5 || !capital(n[0]) || !capital(n[1])) continue
            val d = if (n[2] == SPACE) 3 else 2
            if (digit(n[d]) && digit(n[d + 1])) groups.getOrPut((n[0].toInt() and 0xFF) shl 8 or (n[1].toInt() and 0xFF)) { ArrayList() } += k
        }
        val tmKey = groups.maxByOrNull { it.value.size }?.key ?: return NOT_NEWER
        val tms = groups.getValue(tmKey)
        // One routine uses every TM (the record's fieldUseFunc, +8), and most HMs (some hacks use FLY's from the bag).
        val use = word(at(tms[0], 8))
        if (tms.size < 8 || use and 1L == 0L || !romPointer(use) || tms.any { word(at(it, 8)) != use }) return NOT_NEWER
        val hms = groups.filter { (key, g) -> key != tmKey && g.size <= 16 && g.count { word(at(it, 8)) == use } * 2 >= g.size }
            .values.singleOrNull() ?: return NOT_NEWER
        // The byte: importance 1 on every HM, 0 on the Balls, and on each TM the HMs' value with or without that bit.
        val places = (0 until stride).filter { o ->
            val h = u8(at(hms[0], o))
            h and 3 == 1 && !romPointer(word(at(hms[0], o and 3.inv()))) && hms.all { u8(at(it, o)) == h } &&
                tms.all { u8(at(it, o)) or 1 == h } &&
                u8(at(1, o)).let { b -> b and 3 == 0 && (2..4).all { u8(at(it, o)) == b } }
        }
        if (places.isEmpty()) return NOT_NEWER
        val machines = (1 until count).filter { word(at(it, 8)) == use && it !in hms }
        fun lacks(k: Int, o: Int) = u8(at(hms[0], o)).let { h -> u8(at(k, o)) != h && u8(at(k, o)) or 1 == h }
        val differing = places.filter { o -> machines.any { lacks(it, o) } }
        if (differing.isEmpty()) return Newer(emptyList(), builtIn = true)
        val place = differing.singleOrNull() ?: return NOT_NEWER
        val hm = rom.get(at(hms[0], place))
        val sites = machines.filter { lacks(it, place) }.map { k ->
            val a = ROM_BASE + at(k, place)
            Site(a, byteArrayOf(rom.get(at(k, place))), patchAt = a, patchValue = byteArrayOf(hm))
        }
        return if (sites.size <= MAX_TMS) Newer(sites, builtIn = false) else NOT_NEWER
    }

    /** A hack that edited retail's own spots so its TMs stay: [left] = the spots it left alone, still using them up. */
    internal class Kept(val left: List<Site>)

    /**
     * The hacks laid over retail's code (FireRed rev 0, Emerald) keep their TMs by editing the very spots [find] looks
     * for, in one of three ways: the compare against the item before the first TM (Ash Gray, Let's Go, Glazed, Crystal
     * Advance Redux), the RemoveBagItem call blanked (Clover, Gaia, Odyssey), or a jump to CFRU's IsTMHMReusable
     * ([alwaysKept]: Unbound, Amethyst, GS Chronicles, Azoth, Rhythm, Sword and Shield...). Null where a spot is
     * neither that nor retail's, or none was edited.
     *
     * FireRed's first two spots are the ones a TM goes through (a free move slot; a move forgotten for it): the third
     * is left as it was in Ash Gray and Let's Go, whose TMs stay all the same. Elysium edited the second and third
     * only, so a TM taught into a free slot is spent: that spot is what's [Kept.left] to patch. Each taught headless
     * both ways (Ash Gray, Let's Go Pikachu, Elysium A; Odyssey).
     */
    internal fun keptInPlace(rom: LittleEndianReader): Kept? {
        for (spots in listOf(FIRERED_SPOTS, EMERALD_SPOTS)) {
            if (spots.any { (at, after) -> at + SITE_LEN + after.size > rom.limit() || after.indices.any { rom.get(at + SITE_LEN + it) != after[it] } }) continue
            val left = ArrayList<Site>()
            var kept = 0
            for ((at, _) in spots) when {
                keeps(rom, at) -> kept++
                else -> left += siteAt(rom, at) ?: return null
            }
            return if (kept == 0) null else Kept(left)
        }
        return null
    }

    /** The spot at [o] never takes a TM away. */
    private fun keeps(rom: LittleEndianReader, o: Int): Boolean {
        fun h(at: Int) = rom.getShort(at).toInt() and 0xFFFF
        if (h(o) and 0xFF00 == 0x2000 && h(o + 2) == 0x0040 && h(o + 4) and 0xFFF8 == 0x4280 && h(o + 6) == 0xD803) {   // movs r0, #n; lsls r0, r0, #1; cmp rN, r0; bhi past it
            if ((h(o) and 0xFF) * 2 < FIRST_TM) return true
            return (h(o) and 0xFF) == 0xA9 && h(o + 12) == h(o + 14) && (h(o + 12) == 0 || h(o + 12) == 0x46C0)         // the call blanked
        }
        if (h(o) != 0x4800 || h(o + 2) != 0x4700) return false                                                          // ldr r0, [pc]; bx r0
        val to = romCode(rom, o + 4) ?: return false
        if (h(to) and 0xFFC7 != 0x1C00) return false                                                                    // adds r0, rN, #0
        val call = (to + 2..to + 4 step 2).firstOrNull { h(it) and 0xF800 == 0xF000 && h(it + 2) and 0xF800 == 0xF800 } ?: return false
        val fn = (blTarget(ROM_BASE + call, ByteArray(4) { rom.get(call + it) }, 0) - ROM_BASE).toInt()
        if (fn < 0 || fn + 0x40 > rom.limit()) return false
        // Hyper Emerald: `movs r1, #1; cmp r1, #1; beq` past the removal, whatever the item.
        if ((to until to + 24 step 2).any { h(it) == 0x2101 && h(it + 2) == 0x2901 && h(it + 4) and 0xFF00 == 0xD000 }) return true
        // CFRU: `cmp r0, #0; bne` past the removal, after its IsTMHMReusable.
        return (call + 4..call + 6 step 2).any { h(it) == 0x2800 && h(it + 2) and 0xFF00 == 0xD100 } && alwaysKept(rom, fn)
    }

    /** CFRU's IsTMHMReusable at [fn] says yes to every TM: `return TRUE`, or `return TMIdFromItemId(item) != 0`. */
    private fun alwaysKept(rom: LittleEndianReader, fn: Int): Boolean {
        fun h(at: Int) = rom.getShort(at).toInt() and 0xFFFF
        // Rhythm 1.7.1 jumps on from here to a copy of its own.
        val at = if (h(fn) == 0x4901 && h(fn + 2) == 0x4708) romCode(rom, fn + 8 and 3.inv()) ?: return false else fn
        if (at + 0x40 > rom.limit() || h(at) != 0xB510) return false                                                    // push {r4, lr}
        for (o in at + 2 until at + 0x24 step 2) {
            if (h(o) == 0x2001 && h(o + 2) == 0xBD10 && o <= at + 8) return true                                        // movs r0, #1; pop {r4, pc}
            if (h(o) == 0x1E43 && h(o + 2) == 0x4198 && h(o + 4) == 0xBD10) return true                                 // r0 = r0 != 0; pop
            if (h(o) == 0x0003 && h(o + 2) == 0x2001 && h(o + 4) == 0x2B00 && h(o + 6) and 0xFF00 == 0xD100) return true // r3 = r0; r0 = 1; if (r3 != 0) return
        }
        return false
    }

    /** The Thumb code the pointer at [at] names, as a ROM offset. */
    private fun romCode(rom: LittleEndianReader, at: Int): Int? {
        val w = rom.getInt(at).toLong() and 0xFFFFFFFFL
        val o = w - 1 - ROM_BASE
        return if (w and 1L == 1L && o >= 0 && o + 0x40 <= rom.limit()) o.toInt() else null
    }

    /** ITEM_TM01, retail's number and these hacks'. */
    private const val FIRST_TM = 289
    private fun code(hex: String) = ByteArray(hex.length / 2) { hex.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
    /** Retail's spots a TM goes through, each with the code right after it (which says the ROM is laid over that cart). */
    private val FIRERED_SPOTS = listOf(0x124EA0 to code("41460868dbf646fb15e00000"), 0x124F6C to code("41460868dbf6e0fa15e00000"))
    private val EMERALD_SPOTS = listOf(0x1B6EE0 to code("1449281cfaf726fe13480021"))

    private val builtInCache = HashMap<String, Boolean>()

    /** [rom] is a hack built with reusable TMs: a newer-engine one ([Newer.builtIn]), or one that kept agbcc's sites with
     * their RemoveBagItem calls made `nop`s ([callsRemoved]) or the compare lowered below the TMs ([limitLowered]): its row
     * reads ON, greyed. Reads the file's header and item table (and code): off the UI thread; cached per file. */
    fun alreadyReusable(rom: Path): Boolean {
        val key = fileKey(rom)
        synchronized(lock) { builtInCache[key]?.let { return it } }
        val found = runCatching { withRomFile(rom) { FileLittleEndian(it).let { r -> readNewer(r).builtIn || keptInPlace(r)?.left?.isEmpty() == true || callsRemoved(r) || limitLowered(r) } } }.getOrDefault(false)
        synchronized(lock) { builtInCache[key] = found }
        return found
    }

    private const val ROM_BASE = 0x08000000L
    /** More TMs than the option patches have room for beside the others (pk_cheats.c's PK_MAX_OPTIONS) is no game we know. */
    private const val MAX_TMS = 200
    private val RHHEXP = "RHHEXP".encodeToByteArray()
    // The games' text: capitals from 0xBB, small letters from 0xD5, digits from 0xA1, a space 0x00.
    private val BALLS = listOf(
        byteArrayOf(0xBC.toByte(), 0xD5.toByte(), 0xE0.toByte(), 0xE0.toByte()),   // Ball
        byteArrayOf(0xBC.toByte(), 0xBB.toByte(), 0xC6.toByte(), 0xC6.toByte()),   // BALL
        byteArrayOf(0xD6.toByte(), 0xD5.toByte(), 0xE0.toByte(), 0xE0.toByte()),   // ball
    )
    private const val SPACE = 0x00.toByte()

    /** The sites at a game kit's places ([com.pokedaisy.app.companion.kits.KitFeatures]): all of them sites calling one
     * function, else none. */
    fun findAt(rom: LittleEndianReader, at: List<Int>): List<Site> {
        val sites = at.map { siteAt(rom, it) ?: return emptyList() }
        return sites.takeIf { it.isNotEmpty() && it.map { s -> s.calls }.distinct().size == 1 } ?: emptyList()
    }

    /** Every one of the engine's sites ([expectedSites]) is there with its `bl RemoveBagItem` turned into two `nop`s
     * (`46C0 46C0`): a hack that made its TMs reusable itself (Phoenix Red v2.0, all three FireRed sites), so no
     * [siteAt] finds them and there's nothing to patch. */
    internal fun callsRemoved(rom: LittleEndianReader): Boolean {
        if (rom.limit() < 0xC0) return false
        val want = expectedSites(asciiString(ByteArray(4) { rom.get(0xAC + it) }))
        if (want == 0) return false
        var n = 0
        var o = 0
        val end = minOf(rom.limit(), 0x01000000) - SITE_LEN
        while (o <= end) {
            if (rom.get(o) == 0xA9.toByte() && rom.get(o + 1) == 0x20.toByte() && rom.getShort(o + 2) == 0x0040.toShort()) {
                val cmp = rom.getShort(o + 4).toInt() and 0xFFFF
                val r = cmp and 7
                if (cmp == 0x4280 or r && rom.getShort(o + 6) == 0xD803.toShort() &&
                    (rom.getShort(o + 8).toInt() and 0xFFFF) == (0x1C00 or (r shl 3)) && rom.getShort(o + 10) == 0x2101.toShort() &&
                    rom.getShort(o + 12) == NOP && rom.getShort(o + 14) == NOP) n++
            }
            o += 2
        }
        return n == want
    }

    private const val NOP: Short = 0x46C0

    /** Every one of the engine's sites ([expectedSites]) is there with its `movs r0, #0xA9` (ITEM_HM01 - 1, shifted)
     * lowered so no TM is over it (RiverTeal: `#0x90`, 288 = ITEM_TM01 - 1): a hack that made its TMs reusable itself,
     * so no [siteAt] finds them and there's nothing to patch. */
    internal fun limitLowered(rom: LittleEndianReader): Boolean {
        if (rom.limit() < 0xC0) return false
        val want = expectedSites(asciiString(ByteArray(4) { rom.get(0xAC + it) }))
        if (want == 0) return false
        var n = 0
        var o = 0
        val end = minOf(rom.limit(), 0x01000000) - SITE_LEN
        while (o <= end) {
            val k = rom.get(o).toInt() and 0xFF
            if (rom.get(o + 1) == 0x20.toByte() && k * 2 < FIRST_TM && rom.getShort(o + 2) == 0x0040.toShort()) {
                val cmp = rom.getShort(o + 4).toInt() and 0xFFFF
                val r = cmp and 7
                if (cmp == 0x4280 or r && rom.getShort(o + 6) == 0xD803.toShort() &&
                    (rom.getShort(o + 8).toInt() and 0xFFFF) == (0x1C00 or (r shl 3)) && rom.getShort(o + 10) == 0x2101.toShort() &&
                    (rom.getShort(o + 12).toInt() and 0xF800) == 0xF000) n++
            }
            o += 2
        }
        return n == want
    }

    private fun siteAt(rom: LittleEndianReader, o: Int): Site? {
        if (o < 0 || o % 2 != 0 || o + SITE_LEN > rom.limit()) return null
        // movs r0, #0xA9 = A9 20; lsls r0, r0, #1 = 40 00.
        if (rom.get(o) != 0xA9.toByte() || rom.get(o + 1) != 0x20.toByte() || rom.getShort(o + 2) != 0x0040.toShort()) return null
        val cmp = rom.getShort(o + 4).toInt() and 0xFFFF
        val n = cmp and 7
        val ok = cmp == 0x4280 or n &&                                              // cmp rN, r0
            rom.getShort(o + 6) == 0xD803.toShort() &&                              // bhi past the call
            (rom.getShort(o + 8).toInt() and 0xFFFF) == (0x1C00 or (n shl 3)) &&    // adds r0, rN, #0
            rom.getShort(o + 10) == 0x2101.toShort() &&                             // movs r1, #1
            (rom.getShort(o + 12).toInt() and 0xF800) == 0xF000 &&                  // bl
            (rom.getShort(o + 14).toInt() and 0xF800) == 0xF800
        return if (ok) Site(0x08000000L + o, ByteArray(SITE_LEN) { rom.get(o + it) }) else null
    }

    private fun blTarget(at: Long, b: ByteArray, off: Int): Long {
        val h1 = (b[off].toInt() and 0xFF) or ((b[off + 1].toInt() and 0xFF) shl 8)
        val h2 = (b[off + 2].toInt() and 0xFF) or ((b[off + 3].toInt() and 0xFF) shl 8)
        var hi = h1 and 0x7FF
        if (hi and 0x400 != 0) hi -= 0x800
        return at + 4 + (hi.toLong() shl 12) + ((h2 and 0x7FF).toLong() shl 1)
    }
}
