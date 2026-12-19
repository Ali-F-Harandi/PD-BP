package com.pokedaisy.app.companion.data

/**
 * A Boundless Black 2 build the app has no row for ([BoundlessBlack2.BUILDS]) and no kit names, read off the player's own
 * cart: each build so far moved the tables its added code keeps and changed nothing else the app reads, so what
 * [BoundlessBlack2.Build] holds can be found again by what it is. scripts/boundless_kit.py is this search in Python (it
 * writes the build as a game kit): change them together.
 *
 * Everything must be found exactly once and agree with the rest of the cart, else [find] says no and the build stays not
 * supported:
 * - the chart: 324 bytes with the known chart's hash;
 * - the species words: the one place whose 376 words' numbers are 650 .. 1025, each once;
 * - the item ids without an icon: the longest rising run of added item ids, ending before any id past the last, its
 *   length what `/a/0/2/5`'s member count leaves ([ICON_SLACK]);
 * - the machines: the record of the first one, its stride where the next id follows, every move a move of the cart, past
 *   HM07 (the last added item) the ones an add-on put after it, going on from the last TM; of several lists the one the
 *   code points at (the Definitive Editions leave the hack's own beside their longer copy);
 * - the ITCM image: the autoload list's block that covers [BoundlessBlack2.ITCM_KEEP_ADDR]'s window;
 * - the buffers' shift: the only one where the code points at all four buffers, [MIN_REFS] times at least (31 and 29 in the
 *   eight builds known; no other shift had all four);
 * - the engine: as many personal records, items and moves as those eight, Black 2's SaveControl and GameSystem in the code.
 *
 * PC and FLY run the game's own functions, so they go by the code itself ([DsHelper.CALLS]'s windows, Black 2's: whole in
 * every build of the hack's own; the Definitive Editions changed one, and were checked by hand): not proven, they're off
 * ([BoundlessBlack2.Build.calls]).
 */
internal object BoundlessFinder {
    /** What [find] made of a cart: the build, or the one thing that wasn't as expected. */
    class Result(val build: BoundlessBlack2.Build?, val why: String)

    private const val CHART_BYTES = BoundlessBlack2.CHART_TYPES * BoundlessBlack2.CHART_TYPES
    /** The chart by a rolling hash (to find it in one pass) and by its CRC32. */
    private const val CHART_HASH = 894036578
    private const val CHART_CRC = 0x0DB3259AL
    private const val FIRST_MACHINE_ITEM = 1024
    private const val FIRST_MACHINE_MOVE = 581
    private const val PERSONALS = 1547
    private const val MOVES = 920
    private const val ICON_SLACK = 3
    private const val MIN_REFS = 16
    private const val SHIFT_REACH = 0x10000

    private var lastKey = ""
    private var last: Result? = null
    private val lock = kotlinx.atomicfu.locks.SynchronizedObject()

    /** [find], once per stored ARM9: several places ask about the running cart. */
    fun cached(read: (Long, Int) -> ByteArray?, stored: ByteArray, offset: Long): Result {
        val key = "${stored.size}-$offset-${crc32(stored)}"
        kotlinx.atomicfu.locks.synchronized(lock) { if (key == lastKey) last?.let { return it } }
        val r = runCatching { find(read, stored, offset) }.getOrElse { Result(null, "unreadable ($it)") }
        Logs.i("Boundless Black 2, a build not known (ARM9 $key): ${r.why}")
        kotlinx.atomicfu.locks.synchronized(lock) { lastKey = key; last = r }
        return r
    }

    /** The build whose ARM9, as stored at [offset], is [stored]; [read] gives the rest of the cart (offset, length). */
    fun find(read: (Long, Int) -> ByteArray?, stored: ByteArray, offset: Long): Result {
        fun no(why: String) = Result(null, why)
        val header = read(0, 0x200)?.takeIf { it.size == 0x200 } ?: return no("no header")
        val arm9 = Gen5Lz.arm9(stored, header) ?: return no("the ARM9 doesn't unpack")
        val d = arm9.bytes

        for ((path, want) in listOf("/a/0/1/6" to PERSONALS, "/a/0/2/4" to BoundlessBlack2.LAST_ITEM + 1, "/a/0/2/1" to MOVES)) {
            val n = members(read, header, path)
            if (n != want) return no("$path has $n members, not $want")
        }
        val icons = members(read, header, "/a/0/2/5") ?: return no("no /a/0/2/5")

        val words = IntArray(d.size / 4) { i32(d, it * 4) }
        for (global in longArrayOf(GEN5_BLACK2.saveControlPtr, GEN5_BLACK2.gameSystemPtr)) {
            if (words.none { it == global.toInt() }) return no("the code doesn't name ${global.toString(16)}")
        }

        val chart = charts(d).let { it.singleOrNull() ?: return no("the chart: ${it.size} places") }
        val species = speciesWords(d).let { it.singleOrNull() ?: return no("the species words: ${it.size} places") }

        val (gaps, gapCount) = itemGaps(d) ?: return no("the items without an icon: no list, or ids past the last")
        val fewest = BoundlessBlack2.NEW_ITEM_ICONS + 2 * (2 + BoundlessBlack2.LAST_ITEM - BoundlessBlack2.LAST_RETAIL_ITEM - gapCount)
        if (icons !in fewest..fewest + ICON_SLACK) return no("$gapCount items without an icon, but $icons icon members")

        val blocks = blocks(d, arm9.ramBase)
        val machines = machines(d)
        if (machines.isEmpty()) return no("no machines")
        val pointedAt = machines.filter { m -> blocks.any { m.at in it.at until it.at + it.size && (it.address + m.at - it.at).toInt() in words } }
        val m = pointedAt.singleOrNull() ?: return no("the machines: ${machines.size} lists, the code points at ${pointedAt.size}")

        val itcm = itcmImage(blocks) ?: return no("no ITCM block over our jobs' window")
        if (itcm + (BoundlessBlack2.ITCM_KEEP_ADDR - 0x01FF8000) !in 0..d.size - BoundlessBlack2.ITCM_KEEP_LEN) return no("the ITCM image isn't in the ARM9")
        val shift = ramShift(words) ?: return no("the buffers: no shift, or more than one")

        val calls = callsProven(read, header, arm9)
        val b = BoundlessBlack2.Build(
            "a newer build", "", crc32(stored), chart = chart, newSpecies = species, itemIconGaps = gaps, itemIconGapCount = gapCount,
            newMachines = m.at, itcmInArm9 = itcm, ramShift = shift.toLong(), arm9Size = stored.size.toLong(), arm9Offset = offset,
            machineCount = m.count, machineStride = m.stride, calls = calls,
        )
        return Result(b, "read from the cart: chart ${chart.hex()}, species ${species.hex()}, $gapCount items without an icon at " +
            "${gaps.hex()}, ${m.count} machines of ${m.stride} at ${m.at.hex()}, ITCM ${itcm.hex()}, buffers +${shift.hex()}, " +
            "PC and FLY ${if (calls) "on" else "off"}")
    }

    /** [DsHelper.CALLS]' windows of retail Black 2, in this cart's ARM9 and overlays. */
    private fun callsProven(read: (Long, Int) -> ByteArray?, header: ByteArray, arm9: Gen5Lz.Arm9): Boolean {
        val windows = DsRetailCode.cart("IREO", 0)?.windows?.get(DsHelper.CALLS).orEmpty()
        val binaries = HashMap<Int, Pair<Long, ByteArray>?>()
        return windows.isNotEmpty() && windows.all { w ->
            val (ram, b) = binaries.getOrPut(w.binary) {
                if (w.binary < 0) arm9.ramBase to arm9.bytes else runCatching { DsRetailCode.overlay(read, header, w.binary) }.getOrNull()
            } ?: return@all false
            val at = w.address - ram
            at >= 0 && at + w.length <= b.size && crc32(b, at.toInt(), w.length) == w.crc
        }
    }

    /** How many members the archive [path] has (its BTAF's count), reading its head alone. */
    private fun members(read: (Long, Int) -> ByteArray?, header: ByteArray, path: String): Int? {
        val (start, end) = NdsArt.fileRange(read, header, path) ?: return null
        if (end - start < 0x1C) return null
        val head = read(start, 0x1C)?.takeIf { it.size == 0x1C } ?: return null
        return if (asciiString(head, 0, 4) == "NARC" && asciiString(head, 0x10, 4) == "BTAF") u16(head, 0x18) else null
    }

    /** Every place [CHART_BYTES] bytes are the chart. */
    private fun charts(d: ByteArray): List<Int> {
        if (d.size < CHART_BYTES) return emptyList()
        var top = 1
        repeat(CHART_BYTES - 1) { top *= HASH_BASE }
        val out = ArrayList<Int>()
        var h = 0
        for (i in d.indices) {
            if (i >= CHART_BYTES) h -= (d[i - CHART_BYTES].toInt() and 0xFF) * top
            h = h * HASH_BASE + (d[i].toInt() and 0xFF)
            val at = i - CHART_BYTES + 1
            if (at >= 0 && h == CHART_HASH && crc32(d, at, CHART_BYTES) == CHART_CRC) out += at
        }
        return out
    }
    private const val HASH_BASE = 16777619

    /** Every place whose 376 words' low 14 bits are the numbers 650 .. 1025, each once. */
    private fun speciesWords(d: ByteArray): List<Int> {
        val n = BoundlessBlack2.NEW_SPECIES_COUNT
        val first = BoundlessBlack2.LAST_NATIONAL - n + 1
        val out = ArrayList<Int>()
        for (align in 0..1) {
            val seen = IntArray(n)
            var distinct = 0
            val count = (d.size - align) / 2
            fun number(i: Int) = (u16(d, align + i * 2) and 0x3FFF) - first
            for (i in 0 until count) {
                number(i).let { if (it in 0 until n && seen[it]++ == 0) distinct++ }
                if (i >= n) number(i - n).let { if (it in 0 until n && --seen[it] == 0) distinct-- }
                if (distinct == n) out += align + (i - n + 1) * 2
            }
        }
        return out
    }

    /** The longest rising run of added item ids (offset, how many); null when another run is as long, or ids past the last
     * added item go on after it. */
    private fun itemGaps(d: ByteArray): Pair<Int, Int>? {
        val ids = BoundlessBlack2.LAST_RETAIL_ITEM + 1..BoundlessBlack2.LAST_ITEM
        var best = 0 to 0
        var ties = 0
        for (align in 0..1) {
            var start = -1
            var prev = 0
            var o = align
            while (o + 1 < d.size) {
                val v = u16(d, o)
                val inRun = start >= 0 && v in ids && v > prev
                if (!inRun) {
                    if (start >= 0) {
                        val n = (o - start) / 2
                        if (n > best.second) { best = start to n; ties = 0 } else if (n == best.second) ties++
                    }
                    start = if (v in ids) o else -1
                }
                prev = v
                o += 2
            }
        }
        val (at, n) = best
        if (n == 0 || ties > 0) return null
        val after = at + n * 2
        if (after + 2 <= d.size && u16(d, after) in ids.last + 1..ids.last + 0x400) return null
        return best
    }

    private class Machines(val at: Int, val count: Int, val stride: Int)

    /** Every list that starts with the first added machine's record: its stride, and as many as go on rising,
     * then past HM07 those going on from the last TM. */
    private fun machines(d: ByteArray): List<Machines> {
        val out = ArrayList<Machines>()
        for (at in 0..d.size - 4) {
            if (u16(d, at) != FIRST_MACHINE_ITEM || u16(d, at + 2) != FIRST_MACHINE_MOVE) continue
            val stride = (4..16 step 2).firstOrNull { at + it + 2 <= d.size && u16(d, at + it) == FIRST_MACHINE_ITEM + 1 } ?: continue
            var n = 1
            var last = FIRST_MACHINE_ITEM
            var hm = false
            while (at + n * stride + 4 <= d.size) {
                val item = u16(d, at + n * stride)
                val move = u16(d, at + n * stride + 2)
                if (!(if (hm) item == last + 1 else item in last + 1..BoundlessBlack2.LAST_ITEM) || move !in 1 until MOVES) break
                if (item == BoundlessBlack2.LAST_ITEM) hm = true else last = item
                n++
            }
            out += Machines(at, n, stride)
        }
        return out
    }

    /** A block the ARM9 loads: [size] bytes from [at] (unpacked) to the RAM address [address]. */
    private class Block(val address: Long, val size: Long, val at: Long)

    /** The autoload list's blocks: the module params (crt0 points at them: the list's start and end, where its blocks begin)
     * and its 16-byte entries (address, size, two more), the blocks one after another. */
    private fun blocks(d: ByteArray, ram: Long): List<Block> {
        val end = ram + d.size
        for (o in 0 until minOf(0x1000, d.size - 3) step 4) {
            val params = u32le(d, o)
            if (params !in ram + 1 until end - 0x20) continue
            val p = (params - ram).toInt()
            val list = u32le(d, p)
            val listEnd = u32le(d, p + 4)
            var from = u32le(d, p + 8) - ram
            if (list !in ram + 1 until listEnd || listEnd > end || from !in 1..list - ram || (listEnd - list) % 16 != 0L || listEnd - list >= 0x400) continue
            return ((list - ram).toInt() until (listEnd - ram).toInt() step 16).map { e ->
                Block(u32le(d, e), u32le(d, e + 4), from).also { from += it.size }
            }
        }
        return emptyList()
    }

    /** Where 0x01FF8000 would sit in the unpacked ARM9 by the block over [BoundlessBlack2.ITCM_KEEP_ADDR]'s window. */
    private fun itcmImage(blocks: List<Block>): Int? = blocks.firstOrNull {
        it.address in 0x01FF8000..BoundlessBlack2.ITCM_KEEP_ADDR &&
            it.address + it.size >= BoundlessBlack2.ITCM_KEEP_ADDR + BoundlessBlack2.ITCM_KEEP_LEN
    }?.let { (it.at - (it.address - 0x01FF8000)).toInt() }

    /** How far the added code's buffers sit past v1.0's: the only shift with words at all four. */
    private fun ramShift(words: IntArray): Int? {
        val v = BoundlessBlack2.V1_0
        val at = longArrayOf(v.dexHeader, v.dexData, v.flagBanks[0].addr, v.flagBanks[1].addr)
        val low = at.min() - SHIFT_REACH
        val refs = IntArray(((at.max() + SHIFT_REACH - low) / 4 + 1).toInt())
        for (w in words) {
            val k = (w.toLong() and 0xFFFFFFFFL) - low
            if (k >= 0 && k % 4 == 0L && k / 4 < refs.size) refs[(k / 4).toInt()]++
        }
        var found: Int? = null
        for (shift in -SHIFT_REACH..SHIFT_REACH step 4) {
            val n = at.map { refs[((it + shift - low) / 4).toInt()] }
            if (n.any { it == 0 }) continue
            if (found != null || n.sum() < MIN_REFS) return null
            found = shift
        }
        return found
    }

    private fun u16(b: ByteArray, o: Int) = (b[o].toInt() and 0xFF) or ((b[o + 1].toInt() and 0xFF) shl 8)
    private fun i32(b: ByteArray, o: Int) = u16(b, o) or (u16(b, o + 2) shl 16)
    private fun Int.hex() = "0x" + toString(16)
}
