package com.pokedaisy.app.companion.data

/**
 * A move's numbers beyond name, type and power, where the game's own move data gives them: accuracy (0 = never misses, as
 * the GBA games keep it), PP and priority. Any of them null where the table that should hold it didn't check out.
 */
data class MoveNumbers(val accuracy: Int?, val pp: Int?, val priority: Int?)

/**
 * What a GBA game's ROM says about its moves beyond the companion's tables, found by shape and checked against the move
 * table the companion already reads ([activeMoveData]: names, types, powers), never by a fixed address alone, so a hack
 * that moved or grew its tables is read where they really are, and a table that doesn't check out is left unread (the
 * move page then shows what it showed before):
 *
 * - **Descriptions** (the summary screen's text for each move, the game's own words):
 *   - a pokeemerald-expansion game keeps each move's in its gMovesInfo record, a pointer after the name's
 *     ([movesInfoTexts]: the config's table, else the one the Game Freak header names);
 *   - every other engine (retail in every language, the hacks edited in place, CFRU, older expansion builds) keeps
 *     gMoveDescriptionPointers, a run of ROM pointers indexed by move id - 1, found by scanning the ROM for a run whose
 *     entries read as wrapped texts, from where the game's code points at it ([scanTexts]).
 * - **Numbers**: gMovesInfo's accuracy / PP / priority fields (expansion; each field found in the record by checking
 *   it against the original games' values), else gBattleMoves' (12-byte records, the table the header names, else one
 *   found by its powers).
 *
 * Everything here is pure over [read] (an address and a length in, the bytes out), so a test can run it on bytes it made.
 */
internal object Gen3MoveRom {
    class Found(val texts: Map<Int, String>, val numbers: Map<Int, MoveNumbers>)

    val NONE = Found(emptyMap(), emptyMap())

    /**
     * Reads what [moves] (id -> name / type / power, the running game's) lets this ROM be checked against.
     * [movesInfoBase] / [movesInfoStride]: the config's gMovesInfo, 0 where it names none. [decode] turns a text's bytes
     * (up to its 0xFF) into one line, null where they aren't text. [numbers] false: the companion has the game's numbers
     * already ([moveStats]), so gBattleMoves isn't looked for.
     */
    fun find(
        read: (Long, Int) -> ByteArray, romSize: Long, moves: Map<Int, MoveInfo>,
        movesInfoBase: Long, movesInfoStride: Int, decode: (ByteArray) -> String?, numbers: Boolean = true,
    ): Found {
        if (moves.isEmpty() || romSize <= 0) return NONE
        val maxId = moves.keys.max()
        val rom = Rom(read, romSize, decode)
        val info = expansionTable(rom, moves, movesInfoBase, movesInfoStride)
        val texts = info?.let { movesInfoTexts(rom, it, maxId) }.orEmpty().ifEmpty { scanTexts(rom, maxId) }
        val found = if (!numbers) emptyMap()
            else info?.let { movesInfoNumbers(rom, it, maxId) }.orEmpty().ifEmpty { battleMovesNumbers(rom, moves) }
        return Found(texts, found)
    }

    // ---- reading ------------------------------------------------------------------------------------------------------

    /** The ROM through [read], with each text read once ([text] by pointer). */
    private class Rom(val read: (Long, Int) -> ByteArray, val size: Long, val decode: (ByteArray) -> String?) {
        val end = ROM_BASE + size
        private val texts = HashMap<Long, String?>()
        /** The texts read that run over more than one line: every move's description does, a list of names doesn't. */
        val multiLine = HashSet<Long>()

        fun inRom(ptr: Long) = ptr in ROM_BASE until end

        fun bytes(at: Long, n: Int): ByteArray? {
            if (!inRom(at)) return null
            val len = minOf(n.toLong(), end - at).toInt()
            return runCatching { read(at, len) }.getOrNull()?.takeIf { it.size >= len }
        }

        fun word(at: Long): Long = bytes(at, 4)?.let { Gfx.u32(it, 0) } ?: 0L

        /** The text at [ptr] if it reads as a move's description: ends within [MAX_TEXT] bytes, a few lines at most, no
         * placeholder (a battle message's "the foe's {name}"), and decodes to something. */
        fun text(ptr: Long): String? {
            if (!inRom(ptr)) return null
            if (texts.containsKey(ptr)) return texts[ptr]
            val b = bytes(ptr, MAX_TEXT)
            val t = b?.let { raw ->
                val stop = raw.indexOf(0xFF.toByte())
                if (stop < MIN_TEXT_BYTES) return@let null
                val body = raw.copyOf(stop)
                if (body.any { it == PLACEHOLDER }) return@let null
                val lines = body.count { it == NEWLINE }
                if (lines > MAX_LINES) return@let null
                if (lines > 0) multiLine += ptr
                decode(body)?.trim()?.takeIf { s -> s.length >= MIN_TEXT_CHARS && s.any { it.isLetter() } }
            }
            texts[ptr] = t
            return t
        }
    }

    // ---- descriptions -------------------------------------------------------------------------------------------------

    /**
     * Ids 1..[maxId] through [pointerOf], or empty unless it reads as one description table: at least [MIN_TEXTS] texts,
     * at least half of the ids up to the last one that reads, a third of them different (a wrong table repeats itself),
     * reaching [reach] of [maxId], and most of them over more than one line, as the games wrap a description (a table of
     * one-line names - Too Many Types 2's song names - reads as text too). Eight ids in a row that don't read end it.
     */
    private fun textTable(rom: Rom, maxId: Int, reach: Double, pointerOf: (Int) -> Long): Map<Int, String> {
        val out = HashMap<Int, String>()
        var last = 0
        var wrapped = 0
        for (id in 1..maxId) {
            if (id - last > MAX_GAP) break
            val ptr = pointerOf(id)
            val text = rom.text(ptr) ?: continue
            out[id] = text
            if (ptr in rom.multiLine) wrapped++
            last = id
        }
        if (out.size < MIN_TEXTS || out.size < last / 2 || out.values.toSet().size < out.size / 3) return emptyMap()
        if (wrapped < out.size * MIN_WRAPPED) return emptyMap()
        if (last < maxId * reach) return emptyMap()
        return out
    }

    /** gMovesInfo found and checked: its first record and size. */
    private class MovesInfo(val base: Long, val stride: Int)

    /**
     * The expansion's gMovesInfo: the config's, else the table the Game Freak header names (its moves word, which the
     * expansion points at gMovesInfo), at the record size whose name pointer (+0) gives [moves]' names, or whose type /
     * power field ([MOVES_INFO_BITS]) gives their powers, on [MIN_AGREE] of the moves checked. The names are what every
     * version keeps in place (Too Many Types 2's 1.12 records moved the power to a byte of its own). Null for an engine
     * without it (the header then names gBattleMoves).
     */
    private fun expansionTable(rom: Rom, moves: Map<Int, MoveInfo>, base: Long, stride: Int): MovesInfo? {
        val tries = buildList {
            if (base > 0 && stride > 0) add(base to listOf(stride))
            rom.word(GF_HEADER_MOVES).takeIf { rom.inRom(it) && it != base }?.let { add(it to (0x20..0x60 step 4).toList()) }
        }
        for ((b, strides) in tries) for (s in strides) {
            if (namesAgree(rom, moves) { id -> rom.word(b + id.toLong() * s) }) return MovesInfo(b, s)
            if (agreesOn(moves, CHECK_IDS) { id -> rom.bytes(b + id.toLong() * s + MOVES_INFO_BITS, 2)?.let { u16le(it, 0) ushr 7 } }) return MovesInfo(b, s)
        }
        return null
    }

    private fun movesInfoTexts(rom: Rom, t: MovesInfo, maxId: Int): Map<Int, String> =
        textTable(rom, maxId, REACH_RECORDS) { id -> rom.word(t.base + id.toLong() * t.stride + MOVES_INFO_DESCRIPTION) }

    /**
     * gMoveDescriptionPointers (by id - 1): a run of ROM pointers whose entries read as [maxId] descriptions. A run is
     * tried from its start, from inside it where the pointer before isn't a description's (another table ending right
     * before this one), and from any place in it the game's code points at ([wordsInto]). The last matters: CFRU's table
     * (Radical Red's) starts with a move 0 entry ("No move information.") that reads as a description, and its code
     * points one entry on, at move 1's. A table the code points at must reach [REACH_POINTED] of the moves (Celia's has
     * texts for 627 of its 1189), any other [REACH_SCAN]. A start the code points at wins over one it doesn't (a hack
     * keeps retail's old table, unused, beside its own) where it reads nearly as many texts; then the most texts, then
     * the run closest to [maxId] long.
     */
    private fun scanTexts(rom: Rom, maxId: Int): Map<Int, String> {
        val minRun = maxOf(MIN_TEXTS, (maxId * REACH_POINTED).toInt())
        val runs = pointerRuns(rom, minRun)
        val pointedAt = wordsInto(rom, runs)
        class Pick(val texts: Map<Int, String>, val pointed: Boolean, val fit: Int)
        val picks = ArrayList<Pick>()
        for ((start, len) in runs) {
            for (k in 0..(len - minRun).coerceAtMost(MAX_STARTS_IN_RUN)) {
                val at = start + 4L * k
                val pointed = at in pointedAt
                // A table starts where the entry before it isn't one of its kind, or where the code points.
                if (k > 0 && !pointed && rom.text(rom.word(at - 4)) != null) continue
                if (!pointed && len - k < maxId * REACH_SCAN) continue
                if ((0 until QUICK_CHECK).any { rom.text(rom.word(at + 4L * it)) == null }) continue
                val found = textTable(rom, maxId, if (pointed) REACH_POINTED else REACH_SCAN) { id -> rom.word(at + 4L * (id - 1)) }
                if (found.isNotEmpty()) picks += Pick(found, pointed, kotlin.math.abs(len - k - maxId))
            }
        }
        val most = picks.maxOfOrNull { it.texts.size } ?: return emptyMap()
        val pool = picks.filter { it.pointed && it.texts.size >= most * POINTED_SHARE }.ifEmpty { picks }
        return pool.maxWith(compareBy<Pick>({ it.texts.size }, { -it.fit })).texts
    }

    /** The addresses inside [runs] some word in the ROM points at (the code's literal pools naming a table). One pass. */
    private fun wordsInto(rom: Rom, runs: List<Pair<Long, Int>>): Set<Long> {
        if (runs.isEmpty()) return emptySet()
        val out = HashSet<Long>()
        fun inside(w: Long) = runs.any { (s, l) -> w >= s && w < s + 4L * l }
        var off = 0L
        while (off < rom.size) {
            val len = minOf(CHUNK.toLong(), rom.size - off).toInt() and 3.inv()
            if (len <= 0) break
            val b = rom.bytes(ROM_BASE + off, len) ?: break
            var p = 0
            while (p + 4 <= len) {
                val w = Gfx.u32(b, p)
                if (w and 3L == 0L && rom.inRom(w) && inside(w)) out += w
                p += 4
            }
            off += len
        }
        return out
    }

    /** Every run of at least [minRun] word-aligned ROM pointers: its address and length in words. One pass in chunks. */
    private fun pointerRuns(rom: Rom, minRun: Int): List<Pair<Long, Int>> {
        val runs = ArrayList<Pair<Long, Int>>()
        var runStart = -1L
        var runLen = 0
        var off = 0L
        while (off < rom.size) {
            val len = minOf(CHUNK.toLong(), rom.size - off).toInt() and 3.inv()
            if (len <= 0) break
            val b = rom.bytes(ROM_BASE + off, len) ?: break
            var p = 0
            while (p + 4 <= len) {
                if (rom.inRom(Gfx.u32(b, p))) {
                    if (runLen == 0) runStart = ROM_BASE + off + p
                    runLen++
                } else {
                    if (runLen >= minRun) runs += runStart to runLen
                    runLen = 0
                }
                p += 4
            }
            off += len
        }
        if (runLen >= minRun) runs += runStart to runLen
        return runs
    }

    // ---- numbers ------------------------------------------------------------------------------------------------------

    /**
     * Accuracy, PP and priority from gMovesInfo, each field kept only if it checks out against the original games' own
     * values ([vanillaMoveStats], the moves every build keeps). Where each sits differs by version, so each is looked for
     * in the record: the known place first ([MOVES_INFO_ACCURACY], [MOVES_INFO_PP], [MOVES_INFO_PRIORITY]), then every
     * byte, and a byte read as it is, its low seven bits or halved (Too Many Types 2 keeps accuracy one bit up). PP and
     * accuracy must agree on most of the moves (later games changed a few dozen), priority must give Quick Attack and
     * Mach Punch +1, Counter a negative and agree on nearly all.
     */
    private fun movesInfoNumbers(rom: Rom, t: MovesInfo, maxId: Int): Map<Int, MoveNumbers> {
        val count = minOf(maxId, vanillaMoveStats.lastIndex)
        val records = (0..maxId).map { rom.bytes(t.base + it.toLong() * t.stride, t.stride) }
        fun byte(r: ByteArray, o: Int) = r[o].toInt() and 0xFF
        // Where a field is: the offset and the reading of its byte that agree most, at least [minAgree] ([first] wins
        // a tie). [also]: a check of its own on that reading.
        fun find(first: Int, minAgree: Double, reads: List<(Int) -> Int>, want: (Int) -> Int, also: (((Int) -> Int?) -> Boolean)? = null): ((ByteArray) -> Int)? {
            val offsets = (listOf(first) + (MOVES_INFO_FIRST_FIELD until t.stride)).distinct().filter { it < t.stride }
            var best: ((ByteArray) -> Int)? = null
            var bestShare = 0.0
            for (o in offsets) for (read in reads) {
                val share = agreement(1..count) { id -> records[id]?.let { read(byte(it, o)) == want(id) } }
                if (share < minAgree || share <= bestShare) continue
                if (also != null && !also { id -> records.getOrNull(id)?.let { read(byte(it, o)) } }) continue
                best = { r -> read(byte(r, o)) }
                bestShare = share
            }
            return best
        }
        val pp = find(MOVES_INFO_PP, MIN_PP_AGREE, listOf({ v -> v }), { vanillaMoveStats[it].pp })
        val acc = find(MOVES_INFO_ACCURACY, MIN_ACC_AGREE, listOf({ v -> v and 0x7F }, { v -> v ushr 1 }), { vanillaMoveStats[it].accuracy })
        val signed4: (Int) -> Int = { v -> ((v and 0x0F) shl 28) shr 28 }
        val prio = if (maxId < MACH_PUNCH) null else find(MOVES_INFO_PRIORITY, MIN_PRIO_AGREE, listOf(signed4), { vanillaMoveStats[it].priority }) { p ->
            p(QUICK_ATTACK) == 1 && p(MACH_PUNCH) == 1 && (p(COUNTER) ?: 0) < 0
        }
        if (pp == null && acc == null && prio == null) return emptyMap()
        val out = HashMap<Int, MoveNumbers>()
        for (id in 1..maxId) {
            val r = records[id] ?: continue
            out[id] = MoveNumbers(acc?.invoke(r), pp?.invoke(r), prio?.invoke(r))
        }
        return out
    }

    /**
     * Accuracy (+3), PP (+4) and priority (+7, signed) from gBattleMoves' 12-byte records: the table the Game Freak
     * header names where its powers (+1) are [moves]' on [MIN_AGREE] of all of them, else the first such table found by
     * scanning for the first moves' powers in a row (a hack that moved it and left the header behind).
     */
    private fun battleMovesNumbers(rom: Rom, moves: Map<Int, MoveInfo>): Map<Int, MoveNumbers> {
        val maxId = moves.keys.max()
        fun table(base: Long): Map<Int, MoveNumbers>? {
            val all = rom.bytes(base, (maxId + 1) * BATTLE_MOVE_SIZE) ?: return null
            if (!agreesOn(moves, moves.keys) { id -> all[id * BATTLE_MOVE_SIZE + 1].toInt() and 0xFF }) return null
            return (1..maxId).associateWith { id ->
                val o = id * BATTLE_MOVE_SIZE
                MoveNumbers(all[o + 3].toInt() and 0xFF, all[o + 4].toInt() and 0xFF, all[o + 7].toInt())
            }
        }
        rom.word(GF_HEADER_MOVES).takeIf { rom.inRom(it) }?.let { table(it) }?.let { return it }
        return scanBattleMoves(rom, moves)?.let { table(it) }.orEmpty()
    }

    /** Where [ANCHOR_IDS]' powers sit at +1 of 12-byte records in a row, record 0 the table's start; null if nowhere. */
    private fun scanBattleMoves(rom: Rom, moves: Map<Int, MoveInfo>): Long? {
        val powers = ANCHOR_IDS.map { moves[it]?.power ?: return null }
        if (powers.count { it > 0 } < ANCHOR_IDS.size / 2) return null
        val span = (ANCHOR_IDS.last() + 1) * BATTLE_MOVE_SIZE
        var off = 0L
        while (off < rom.size) {
            val len = minOf(CHUNK.toLong() + span, rom.size - off).toInt()
            val b = rom.bytes(ROM_BASE + off, len) ?: return null
            var p = 0
            val stop = minOf(CHUNK, len - span)
            while (p <= stop) {
                if ((b[p + BATTLE_MOVE_SIZE * ANCHOR_IDS[0] + 1].toInt() and 0xFF) == powers[0] &&
                    ANCHOR_IDS.indices.all { i -> (b[p + BATTLE_MOVE_SIZE * ANCHOR_IDS[i] + 1].toInt() and 0xFF) == powers[i] }
                ) return ROM_BASE + off + p
                p += 4
            }
            off += CHUNK
        }
        return null
    }

    // ---- checks -------------------------------------------------------------------------------------------------------

    /** [moves]' names at [CHECK_IDS] through [pointerOf], on [MIN_AGREE] of them (letters only, any case). */
    private fun namesAgree(rom: Rom, moves: Map<Int, MoveInfo>, pointerOf: (Int) -> Long): Boolean {
        fun key(s: String) = s.uppercase().filter { it.isLetterOrDigit() }
        var checked = 0
        var agree = 0
        for (id in CHECK_IDS) {
            val m = moves[id] ?: continue
            checked++
            val ptr = pointerOf(id)
            val name = rom.bytes(ptr, MAX_NAME)?.let { raw ->
                val stop = raw.indexOf(0xFF.toByte()).takeIf { it > 0 } ?: return@let null
                rom.decode(raw.copyOf(stop))
            }
            if (name != null && key(name) == key(m.name)) agree++
        }
        return checked >= MIN_CHECKED && agree >= checked * MIN_AGREE
    }

    /** Whether [valueOf] gives [moves]' power for [MIN_AGREE] of [ids] that have one (null = unreadable: disagrees). */
    private fun agreesOn(moves: Map<Int, MoveInfo>, ids: Iterable<Int>, valueOf: (Int) -> Int?): Boolean {
        var checked = 0
        var agree = 0
        for (id in ids) {
            val m = moves[id] ?: continue
            checked++
            if (valueOf(id) == m.power) agree++
        }
        return checked >= MIN_CHECKED && agree >= checked * MIN_AGREE
    }

    /** The share of [ids] for which [ok] is true (null = unreadable: not). */
    private fun agreement(ids: IntRange, ok: (Int) -> Boolean?): Double {
        if (ids.isEmpty()) return 0.0
        return ids.count { ok(it) == true }.toDouble() / ids.count()
    }

    private const val ROM_BASE = 0x08000000L
    /** The Game Freak ROM header's moves word: gBattleMoves, or gMovesInfo in the expansion. */
    private const val GF_HEADER_MOVES = 0x080001CCL
    // gMovesInfo: name and description pointers, then the effect, the type:5 / category:2 / power:9 field, accuracy:7 /
    // target:9, PP, the Z-Move byte, then priority in the next word's low four bits (signed).
    private const val MOVES_INFO_DESCRIPTION = 4
    private const val MOVES_INFO_BITS = 0x0A
    private const val MOVES_INFO_ACCURACY = 0x0C
    private const val MOVES_INFO_PP = 0x0E
    private const val MOVES_INFO_PRIORITY = 0x10
    /** A record's first byte past its name and description pointers. */
    private const val MOVES_INFO_FIRST_FIELD = 8
    private const val BATTLE_MOVE_SIZE = 12

    private const val CHUNK = 1 shl 20
    private const val MAX_TEXT = 200
    private const val MIN_TEXT_BYTES = 3
    private const val MIN_TEXT_CHARS = 3
    private const val MAX_LINES = 6
    private const val PLACEHOLDER = 0xFD.toByte()
    private const val NEWLINE = 0xFE.toByte()
    private const val MIN_TEXTS = 40
    /** A description table's share of texts over more than one line. */
    private const val MIN_WRAPPED = 0.5
    private const val MAX_NAME = 24
    private const val MAX_GAP = 8
    private const val QUICK_CHECK = 8
    /** A table the code points at wins with this share of the most texts any table read. */
    private const val POINTED_SHARE = 0.9
    /** How far inside a pointer run a table's start is looked for (a run is several tables at most). */
    private const val MAX_STARTS_IN_RUN = 4096
    /** A description table read from records must reach half the moves (some builds leave the newest blank). */
    private const val REACH_RECORDS = 0.5
    /** One found by scanning must reach three quarters: shorter tables (the abilities') aren't it. */
    private const val REACH_SCAN = 0.75
    /** A description table the game's code points at: half the moves (the rest without a text of their own). */
    private const val REACH_POINTED = 0.5
    private const val MIN_CHECKED = 20
    private const val MIN_AGREE = 0.9
    private const val MIN_PP_AGREE = 0.8
    private const val MIN_ACC_AGREE = 0.6
    private const val MIN_PRIO_AGREE = 0.95
    private val CHECK_IDS = 1..60
    /** POUND .. SAND ATTACK: their powers in a row find a moved gBattleMoves. */
    private val ANCHOR_IDS = (1..28).toList()
    private const val COUNTER = 68
    private const val QUICK_ATTACK = 98
    private const val MACH_PUNCH = 183
}
