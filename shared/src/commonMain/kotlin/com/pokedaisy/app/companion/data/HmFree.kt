package com.pokedaisy.app.companion.data

import kotlin.concurrent.Volatile
import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized
import okio.Path

/**
 * NO HMS NEEDED (SETTINGS > GAMEPLAY): the field moves work without a Pokémon that knows them, once the game's badge
 * for them is in - the most loved change of the ROM hacks (no "HM slave" in the party). The game's own way stays: press
 * A at a tree, a rock, a boulder, the water, a waterfall or a dive spot, the game asks, the first Pokémon that isn't an
 * egg does the cut-in. One that knows the move still goes first.
 *
 * Every field move script runs `checkpartymove MOVE_X` after its badge check, and gives up when it answers PARTY_SIZE.
 * Its command, ScrCmd_checkpartymove, is rewritten in its own 124 bytes ([CHECK_CODE], scripts/hm_free.s): nobody
 * knowing the move, it answers the first Pokémon that isn't an egg. Surf has one more check before its script: the A
 * press on water asks PartyHasMonWithSurf (field_control_avatar.c), whose `beq` past "this one knows it" turns into a
 * `nop` ([SURF_NOP]), so any Pokémon will do there. Emerald's secret bases also ask `checkpartymove`, for a TM
 * (MOVE_SECRET_POWER): that one keeps the game's rule. Nothing else in the games asks it.
 *
 * Found in the ROM by agbcc's build of both functions ([find]), all or nothing: retail FireRed / LeafGreen / Emerald /
 * Ruby / Sapphire in every language and revision, and the hacks on that code. The two must call the same GetMonData and
 * MonKnowsMove and read the same gPlayerParty, and gSpecialVar_Result must sit 0x10 past gSpecialVar_0x8004 (the
 * rewrite reaches both through one word). Builds with other shapes (gcc's: the expansion hacks, Recharged; agbcc
 * builds that changed the command) go through [locateNewer]: the same two tests, each a branch changed in place.
 *
 * FLY, FREE FLIGHT and FLASH from the companion ask for the move themselves (Fly.kt, Flash.kt): while this is on they
 * take the same Pokémon ([active]).
 *
 * Patched through [com.pokedaisy.app.MgbaCore.pkRomPatch] in 4-byte pieces with REUSABLE TMS and INSTANT TEXT, the
 * file's bytes kept for the Poller's hash and RetroAchievements' (pk_cheats.c). Played headless with `rompatch` on
 * FireRed rev 1 (Cut with nobody knowing it, Surf with and without Lapras knowing it) and Emerald (Rock Smash).
 */
object HmFree {
    class Patch(val writes: List<InstantText.Write>)

    /** The option is on and the running ROM took the patch: FLY / FREE FLIGHT / FLASH don't ask for the move either. Set
     * by the activity (any thread reads it). */
    @Volatile private var romActive = false
    /** A DS cart's NO HMS NEEDED ([DsHmFree]): hooks, not this ROM patch, set by the activity beside GameOptions' [active]. */
    @Volatile var dsActive = false
    var active: Boolean
        get() = romActive || dsActive
        set(v) { romActive = v }

    private const val ROM_BASE = 0x08000000L
    private const val ANY = -1

    /** ScrCmd_checkpartymove as agbcc built it, 124 bytes with its literals: calls and literals left out. */
    private val CHECK = sig(
        "f0b5 ????????0004070c0249062008800026 1ce0 ????????" +
            "201c2d21 ???????? 002811d1201c391c ???????? 0006000e012809d1024806800248058017e00000 ????????????????" +
            "701c0006060e052e0dd86420311c4143 0748 0c18201c0b210022 ???????? 0004050c002dd4d10020f0bc02bc08470000 ????????",
    )
    private const val CHECK_LEN = 124
    private const val C_READ_HALFWORD = 0x02
    private const val C_GET_EGG = 0x1C
    private const val C_KNOWS = 0x28
    private const val C_GET_SPECIES = 0x62
    private const val C_RESULT = 0x14
    private const val C_RESULT2 = 0x40
    private const val C_VAR_8004 = 0x44
    private const val C_PARTY = 0x78

    /** PartyHasMonWithSurf, 0x50 bytes with its literal. */
    private val SURF = sig(
        "30b50820 ???????? 000600281ad100250be0201c3921 ???????? 0006002801d0012010e0681c0006050e052d0ad8" +
            "6420291c4143 0548 0c18201c0b21 ???????? 0028e6d1002030bc02bc0847 ????????",
    )
    private const val S_KNOWS = 0x16
    private const val S_GET_SPECIES = 0x3C
    private const val S_PARTY = 0x4C

    /** Where its `beq` (01 D0: past `return TRUE` when the Pokémon doesn't know Surf) sits, and the `nop` (mov r8, r8). */
    private const val S_BEQ = 0x1E
    private val SURF_NOP = byteArrayOf(0xC0.toByte(), 0x46)

    /**
     * scripts/hm_free.s assembled, the calls and the two literals zero ([CHECK_CODE]'s blanks, filled per ROM):
     * ScriptReadHalfword at 0x02, GetMonData at 0x18 / 0x24 / 0x64, MonKnowsMove at 0x36; gPlayerParty at 0x74,
     * gSpecialVar_0x8004 at 0x78.
     */
    private val CHECK_CODE = bytes(
        0xF0, 0xB5, 0xFF, 0xF7, 0xFE, 0xFF, 0x00, 0x04, 0x07, 0x0C, 0x06, 0x25, 0x00, 0x26, 0x19, 0x4C, 0x05, 0x2E, 0x17, 0xD8,
        0x20, 0x1C, 0x0B, 0x21, 0xFF, 0xF7, 0xFE, 0xFF, 0x00, 0x28, 0x11, 0xD0, 0x20, 0x1C, 0x2D, 0x21, 0xFF, 0xF7, 0xFE, 0xFF,
        0x00, 0x28, 0x08, 0xD1, 0x06, 0x2D, 0x00, 0xD1, 0x35, 0x1C, 0x20, 0x1C, 0x39, 0x1C, 0xFF, 0xF7, 0xFE, 0xFF, 0x00, 0x28,
        0x08, 0xD1, 0x76, 0x1C, 0x64, 0x34, 0xE5, 0xE7, 0x91, 0x20, 0x40, 0x00, 0x87, 0x42, 0x02, 0xD1, 0x06, 0x25, 0x00, 0xE0,
        0x35, 0x1C, 0x09, 0x49, 0x0D, 0x82, 0x06, 0x2D, 0x08, 0xD0, 0x64, 0x20, 0x68, 0x43, 0x05, 0x49, 0x40, 0x18, 0x0B, 0x21,
        0xFF, 0xF7, 0xFE, 0xFF, 0x03, 0x49, 0x08, 0x80, 0x00, 0x20, 0xF0, 0xBC, 0x02, 0xBC, 0x08, 0x47, 0x00, 0x00, 0x00, 0x00,
        0x00, 0x00, 0x00, 0x00,
    )
    private const val N_READ_HALFWORD = 0x02
    private val N_GET = listOf(0x18, 0x24, 0x64)
    private const val N_KNOWS = 0x36
    private const val N_PARTY = 0x74
    private const val N_VAR_8004 = 0x78

    /** What [find] found: both functions' places and what the rewrite calls / reads. */
    class Found(
        val check: Long,
        val surf: Long,
        val getMonData: Long,
        val monKnowsMove: Long,
        val party: Long,
        val var8004: Long,
        val patch: Patch,
    )

    private val cache = HashMap<String, Found?>()

    private val lock = SynchronizedObject()

    /** The patch for [rom], or null. Reads the file (a window at a time, ~150 ms for 32 MB): off the UI thread; cached per file. */
    fun find(rom: Path): Patch? = locate(rom)?.patch ?: locateNewer(rom)?.patch

    fun locate(rom: Path): Found? {
        val key = fileKey(rom)
        synchronized(lock) { if (key in cache) return cache[key] }
        val found = runCatching {
            withRomFile(rom) { locate(FileLittleEndian(it)) }
        }.getOrNull()
        synchronized(lock) { cache[key] = found }
        return found
    }

    fun locate(rom: LittleEndianReader): Found? {
        val checks = matches(rom, CHECK)
        val surfs = matches(rom, SURF)
        if (checks.size != 1 || surfs.size != 1) return null
        return locateAt(rom, checks[0], surfs[0])
    }

    /** What's at a game kit's places ([com.pokedaisy.app.companion.kits.KitFeatures]): ScrCmd_checkpartymove at ROM
     * offset [c], PartyHasMonWithSurf at [s]; null unless both are [find]'s shapes and agree as there. */
    fun locateAt(rom: LittleEndianReader, c: Int, s: Int): Found? {
        if (!matchesAt(rom, c, CHECK) || !matchesAt(rom, s, SURF)) return null
        if (c % 4 != 0) return null   // CHECK_CODE's `ldr`s count on it
        val readHalfword = blTarget(rom, c + C_READ_HALFWORD)
        val getMonData = blTarget(rom, c + C_GET_EGG)
        val knows = blTarget(rom, c + C_KNOWS)
        if (readHalfword == null || getMonData == null || knows == null) return null
        if (blTarget(rom, c + C_GET_SPECIES) != getMonData) return null
        if (blTarget(rom, s + S_KNOWS) != knows || blTarget(rom, s + S_GET_SPECIES) != getMonData) return null
        val result = word(rom, c + C_RESULT)
        val var8004 = word(rom, c + C_VAR_8004)
        val party = word(rom, c + C_PARTY)
        if (word(rom, c + C_RESULT2) != result || result != var8004 + 0x10 || word(rom, s + S_PARTY) != party) return null

        val code = CHECK_CODE.copyOf()
        bl(c + N_READ_HALFWORD, readHalfword).copyInto(code, N_READ_HALFWORD)
        N_GET.forEach { bl(c + it, getMonData).copyInto(code, it) }
        bl(c + N_KNOWS, knows).copyInto(code, N_KNOWS)
        le32(party).copyInto(code, N_PARTY)
        le32(var8004).copyInto(code, N_VAR_8004)
        val writes = (0 until CHECK_LEN step 4).map { i ->
            InstantText.Write(ROM_BASE + c + i, ByteArray(4) { rom.get(c + i + it) }, code.copyOfRange(i, i + 4))
        }.filter { !it.expect.contentEquals(it.value) } +
            InstantText.Write(ROM_BASE + s + S_BEQ, ByteArray(2) { rom.get(s + S_BEQ + it) }, SURF_NOP)
        return Found(
            ROM_BASE + c, ROM_BASE + s, ROM_BASE + getMonData, ROM_BASE + knows, party, var8004, Patch(writes),
        )
    }

    /** What [locateNewer] found: the script command table, its command 0x7C, the "knows this move" routine both tests
     * call, and where each test's branch is; [more]: the same test in the table's other commands of that shape (Heart and
     * Soul's own `checkpartymove`, command 0xF6, beside the expansion's `checkfieldmove`). */
    class Newer(
        val table: Long, val command: Long, val monKnowsMove: Long, val check: Long, val surf: Long, val patch: Patch,
        val more: List<Long> = emptyList(),
    )

    private val newerCache = HashMap<String, Newer?>()

    fun locateNewer(rom: Path): Newer? {
        val key = fileKey(rom)
        synchronized(lock) { if (key in newerCache) return newerCache[key] }
        val found = runCatching { withRomFile(rom) { locateNewer(FileLittleEndian(it)) } }.getOrNull()
        synchronized(lock) { newerCache[key] = found }
        return found
    }

    /** A test of a call's answer: `bl X`, then `cmp r0, #0` or `#1` and a conditional branch ([branch], a ROM offset).
     * [knowsTaken]: the branch is the way taken when X answered yes. */
    private class Test(val callee: Int, val branch: Int, val knowsTaken: Boolean)

    /** The [Test] the `bl` at [o] starts, or null. agbcc narrows the answer first (`lsls r0, #24`, maybe `lsrs r0, #24`). */
    private fun testAt(rom: LittleEndianReader, o: Int): Test? {
        if (o < 0 || o + 12 > rom.limit()) return null
        val callee = blTarget(rom, o) ?: return null
        var q = o + 4
        if (u16(rom, q) == 0x0600) q += 2
        if (u16(rom, q) == 0x0E00) q += 2
        val cmp = u16(rom, q)
        val b = u16(rom, q + 2)
        if ((cmp != 0x2800 && cmp != 0x2801) || b and 0xFE00 != 0xD000) return null
        val bne = b and 0x0100 != 0
        return Test(callee, q + 2, knowsTaken = (cmp == 0x2801) != bne)
    }

    /** The write that makes [t] go the "knows it" way whatever the answer: its branch always taken, or never. */
    private fun always(rom: LittleEndianReader, t: Test): InstantText.Write {
        val old = ByteArray(2) { rom.get(t.branch + it) }
        // b<cond> imm8 -> b imm11, the same distance (sign carried into the three bits more).
        val new = if (t.knowsTaken) byteArrayOf(old[0], if (old[0] < 0) 0xE7.toByte() else 0xE0.toByte()) else SURF_NOP
        return InstantText.Write(ROM_BASE + t.branch, old, new)
    }

    /**
     * The same two tests in a build [locate] doesn't know, found by what they are rather than by their bytes:
     *
     *  - the script command table: a long run of code pointers (a build may flag them with the ROM's size: 0x0A......)
     *    whose first two commands are `nop` and `nop1`, each `movs r0, #0; bx lr`;
     *  - its command 0x7C, checkpartymove (the expansion's checkfieldmove since 1.12, the same loop): the calls in it
     *    whose answer is tested and whose second argument isn't a number (GetMonData's are);
     *  - every place in the ROM that asks one of those routines about MOVE_SURF (`movs r1, #57`) and tests the answer.
     *
     * MonKnowsMove is the one routine in both lists; there must be one such routine, tested once in the command (whose
     * code must answer PARTY_SIZE first, once) and once about Surf (PartyHasMonWithSurf), else nothing. Both tests then go
     * the "knows it" way whatever the answer ([always]): the command answers the first Pokémon that isn't an egg (also
     * when a later one knows the move: the cut-in shows the first), and the A press on water needs no Surf.
     *
     * Nothing found that way, it reads more loosely: each command runs to the next one in the table's whole run (one
     * added past vanilla's may sit right after it). A hack whose command, after nobody knew the move, also takes a Pokémon that could learn it (Heart and
     * Soul, while the HM is in the bag) tests two routines there, both also asked about Surf: the one tested first is the
     * "knows it" loop, which runs before any rule of the hack's, so that's the one. Any other command of the table with the
     * same single test after its one "nobody" answer is the same check under another name (Heart and Soul's
     * `checkpartymove`, 0xF6, which its Cut, Rock Smash, Headbutt, Strength, Waterfall and Dive scripts use): its branch
     * goes the same way ([Newer.more]). The hack's own checks before the command (Heart and Soul: the HM received, the
     * badge) stay.
     *
     * A hack that asks for the HM in the bag before the party has a second "nobody" answer: nothing found.
     * Played headless (HmFreeTest's note): the command run and PartyHasMonWithSurf called in the running game, with and
     * without the two writes.
     */
    fun locateNewer(rom: LittleEndianReader): Newer? {
        val n = rom.limit() and 3.inv()
        if (n < 0x100000) return null
        fun codeOffset(w: Long): Int? {
            if (w and 1L == 0L) return null
            val o = when (w) { in ROM_BASE until ROM_BASE + n -> w - ROM_BASE; in MIRROR until MIRROR + n -> w - MIRROR; else -> return null }
            return (o and 1L.inv()).toInt()
        }
        fun isNop(o: Int?) = o != null && o + 4 <= n && rom.getInt(o) == RETURN_FALSE
        // The tables: runs of code pointers with two `return FALSE` commands side by side.
        val tables = ArrayList<Int>()
        var run = 0
        var taken = false
        var i = 0
        while (i + 4 <= n) {
            val o = codeOffset(rom.getInt(i).toLong() and 0xFFFFFFFFL)
            if (o == null) { run = 0; taken = false } else {
                run++
                if (!taken && run >= 2 && isNop(o) && isNop(codeOffset(rom.getInt(i - 4).toLong() and 0xFFFFFFFFL))) {
                    val t = i - 4
                    // Long enough to hold command 0x7C and then some.
                    if (t + TABLE_MIN * 4 <= n && (2 until TABLE_MIN).all { codeOffset(rom.getInt(t + it * 4).toLong() and 0xFFFFFFFFL) != null }) {
                        tables += t; taken = true
                    }
                }
            }
            i += 4
        }
        if (tables.isEmpty()) return null
        // Each table's whole run of command pointers.
        fun commands(t: Int): List<Int> {
            val out = ArrayList<Int>()
            var k = 0
            while (t + k * 4 + 4 <= n && k < TABLE_MAX) {
                out += codeOffset(rom.getInt(t + k * 4).toLong() and 0xFFFFFFFFL) ?: break
                k++
            }
            return out
        }
        // [f]'s code: up to the next command's, the reach at most.
        fun endOf(f: Int, all: List<Int>): Int = minOf(all.filter { it > f }.minOrNull() ?: n, f + COMMAND_REACH, n - 12)
        // The tests in [f, end) of calls not given a number, by callee.
        fun testsIn(f: Int, end: Int): HashMap<Int, ArrayList<Test>> {
            val calls = HashMap<Int, ArrayList<Test>>()
            var o = f
            while (o < end) {
                val isCall = blTarget(rom, o) != null
                // Not a call given a number (`movs r1, #n` just before, alone or before `movs r0, rN`).
                if (isCall && u16(rom, o - 2) and 0xF800 != 0x2000 && u16(rom, o - 4) and 0xFF00 != 0x2100) {
                    testAt(rom, o)?.let { calls.getOrPut(it.callee) { ArrayList() } += it }
                }
                o += if (isCall) 4 else 2
            }
            return calls
        }
        fun answers(f: Int, end: Int) = (f until end step 2).count { u16(rom, it) and 0xF8FF == 0x2006 }
        // Who is asked about Surf.
        val surf = HashMap<Int, ArrayList<Test>>()
        i = 0
        while (i + 16 <= n) {
            if (u16(rom, i) == MOVS_R1_SURF) for (q in intArrayOf(i + 2, i + 4)) {
                testAt(rom, q)?.let { surf.getOrPut(it.callee) { ArrayList() } += it }
            }
            i += 2
        }
        if (surf.isEmpty()) return null
        val found = LinkedHashMap<Pair<Int, Int>, Newer>()
        for (t in tables) {
            val f = codeOffset(rom.getInt(t + CHECK_COMMAND * 4).toLong() and 0xFFFFFFFFL) ?: continue
            val calls = HashMap<Int, ArrayList<Test>>()
            var o = f
            // The command's code runs to the next command's (they sit in the table's order, near enough).
            val next = (0 until TABLE_MIN).mapNotNull { codeOffset(rom.getInt(t + it * 4).toLong() and 0xFFFFFFFFL) }.filter { it > f }.minOrNull()
            val end = minOf(next ?: n, f + COMMAND_REACH, n - 12)
            // It answers PARTY_SIZE first (`movs rN, #6`), once: a second such answer is another rule beside the
            // party's (Generation 3 Evolved asks for the HM in the bag first), which this patch wouldn't open.
            val hook = hooked(rom, f)
            if ((f until end step 2).count { u16(rom, it) and 0xF8FF == 0x2006 } + (if (hook) 1 else 0) != 1) continue
            while (o < end) {
                val isCall = blTarget(rom, o) != null
                // Not a call given a number (`movs r1, #n` just before, alone or before `movs r0, rN`).
                if (isCall && u16(rom, o - 2) and 0xF800 != 0x2000 && u16(rom, o - 4) and 0xFF00 != 0x2100) {
                    testAt(rom, o)?.let { calls.getOrPut(it.callee) { ArrayList() } += it }
                }
                o += if (isCall) 4 else 2
            }
            for ((callee, tests) in calls) {
                val check = tests.singleOrNull() ?: continue
                val water = water(rom, surf[callee]) ?: continue
                if (!hook && (f until check.branch step 2).none { u16(rom, it) and 0xF8FF == 0x2006 }) continue
                found[f to callee] = Newer(
                    ROM_BASE + t, ROM_BASE + f, ROM_BASE + callee, ROM_BASE + check.branch, ROM_BASE + water.branch,
                    Patch(listOf(always(rom, check), always(rom, water))),
                )
            }
        }
        found.values.singleOrNull()?.let { return it }
        // None in vanilla's shape: the relaxed reading (whole-table bounds, the first-tested routine, [Newer.more]).
        val relaxed = ArrayList<Newer>()
        for (t in tables) {
            val all = commands(t)
            val f = all.getOrNull(CHECK_COMMAND) ?: continue
            val end = endOf(f, all)
            // It answers PARTY_SIZE first (`movs rN, #6`), once: a second such answer is another rule beside the
            // party's (Generation 3 Evolved asks for the HM in the bag first), which this patch wouldn't open.
            if (answers(f, end) != 1) continue
            // The routines tested once here and once about Surf; the first tested is the "knows it" loop.
            val pick = testsIn(f, end).mapNotNull { (callee, tests) ->
                val check = tests.singleOrNull() ?: return@mapNotNull null
                val water = surf[callee]?.singleOrNull() ?: return@mapNotNull null
                if ((f until check.branch step 2).none { u16(rom, it) and 0xF8FF == 0x2006 }) return@mapNotNull null
                Triple(callee, check, water)
            }.minByOrNull { it.second.branch } ?: continue
            val (callee, check, water) = pick
            // The same check under another command of this table.
            val more = all.distinct().filter { it != f }.mapNotNull { g ->
                val gEnd = endOf(g, all)
                val test = testsIn(g, gEnd)[callee]?.singleOrNull() ?: return@mapNotNull null
                if (answers(g, gEnd) != 1 || (g until test.branch step 2).none { u16(rom, it) and 0xF8FF == 0x2006 }) return@mapNotNull null
                test
            }
            relaxed += Newer(
                ROM_BASE + t, ROM_BASE + f, ROM_BASE + callee, ROM_BASE + check.branch, ROM_BASE + water.branch,
                Patch(listOf(always(rom, check), always(rom, water)) + more.map { always(rom, it) }),
                more.map { ROM_BASE + it.branch },
            )
        }
        return relaxed.singleOrNull()
    }

    /** The one test about Surf that the A press on water makes: the only one, or of several (FireRed & LeafGreen+ also looks
     * through the party and the boxes) the one in PartyHasMonWithSurf, which first asks whether the player is surfing
     * already (TestPlayerAvatarFlags(8)). */
    private fun water(rom: LittleEndianReader, tests: List<Test>?): Test? = tests?.singleOrNull() ?: tests?.singleOrNull { t ->
        (t.branch - 0x24 until t.branch step 2).any { it >= 2 && u16(rom, it) == 0x2008 && u16(rom, it - 2) and 0xFF00 == 0xB500 && blTarget(rom, it + 2) != null }
    }

    /** The command at [f] starts by jumping to code of the hack's (`ldr r1, =x; bx r1`, Clover) that answers PARTY_SIZE
     * there, once, before coming back. */
    private fun hooked(rom: LittleEndianReader, f: Int): Boolean {
        val o = (f until f + 0x10 step 2).firstOrNull { u16(rom, it) and 0xFF00 == 0x4900 && u16(rom, it + 2) == 0x4708 } ?: return false
        val to = (word(rom, (o + 4 and 3.inv()) + (u16(rom, o) and 0xFF) * 4) - ROM_BASE).toInt()
        if (to and 1 == 0 || to !in 0x200 until rom.limit() - 0x40) return false
        return (to - 1 until to + 0x1F step 2).count { u16(rom, it) and 0xF8FF == 0x2006 } == 1
    }

    private const val MIRROR = 0x0A000000L
    /** `movs r0, #0; bx lr`. */
    private const val RETURN_FALSE = 0x47702000
    private const val CHECK_COMMAND = 0x7C
    /** Vanilla's table has 0xE3 commands; fewer than this isn't it. */
    private const val TABLE_MIN = 0xC0
    /** The most commands read from a table (Heart and Soul's has 0xF8). */
    private const val TABLE_MAX = 0x400
    /** The longest the command may be (the expansion's is 0x98 with its literals, a changed one more). */
    private const val COMMAND_REACH = 0x200
    private const val MOVS_R1_SURF = 0x2139

    private fun u16(rom: LittleEndianReader, at: Int): Int = rom.getShort(at).toInt() and 0xFFFF

    /** The places [sig] matches in [rom], on 2-byte steps. */
    private fun matches(rom: LittleEndianReader, sig: IntArray): List<Int> {
        val out = ArrayList<Int>()
        val b0 = sig[0].toByte()
        val b1 = sig[1].toByte()
        val end = rom.limit() - sig.size
        var o = 0
        while (o <= end) {
            if (rom.get(o) == b0 && rom.get(o + 1) == b1 &&
                sig.indices.all { i -> sig[i] == ANY || (rom.get(o + i).toInt() and 0xFF) == sig[i] }
            ) out += o
            o += 2
        }
        return out
    }

    private fun matchesAt(rom: LittleEndianReader, o: Int, sig: IntArray): Boolean =
        o >= 0 && o % 2 == 0 && o + sig.size <= rom.limit() &&
            sig.indices.all { i -> sig[i] == ANY || (rom.get(o + i).toInt() and 0xFF) == sig[i] }

    /** Hex with `??` for a byte that may be anything (spaces ignored). */
    private fun sig(hex: String): IntArray {
        val h = hex.replace(" ", "")
        return IntArray(h.length / 2) { i ->
            val p = h.substring(i * 2, i * 2 + 2)
            if (p == "??") ANY else p.toInt(16)
        }
    }

    private fun word(rom: LittleEndianReader, at: Int): Long = rom.getInt(at).toLong() and 0xFFFFFFFFL

    private fun le32(v: Long) = ByteArray(4) { (v shr (8 * it)).toByte() }

    /** Where the `bl` at [at] goes (a ROM offset), or null if it isn't one. */
    private fun blTarget(rom: LittleEndianReader, at: Int): Int? {
        val h1 = rom.getShort(at).toInt() and 0xFFFF
        val h2 = rom.getShort(at + 2).toInt() and 0xFFFF
        if (h1 and 0xF800 != 0xF000 || h2 and 0xF800 != 0xF800) return null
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

    private fun bytes(vararg v: Int) = ByteArray(v.size) { v[it].toByte() }
}
