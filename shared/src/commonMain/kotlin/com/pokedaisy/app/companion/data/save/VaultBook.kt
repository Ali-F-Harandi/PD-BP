package com.pokedaisy.app.companion.data.save

import com.pokedaisy.app.companion.i18n.tr
import kotlinx.datetime.LocalDate
import okio.Buffer
import okio.ByteString.Companion.decodeHex
import okio.ByteString.Companion.toByteString

/**
 * The vault itself: the player's own boxes outside every game, and everything that ever left them ([out]). One text file,
 * a row per thing with tabs between its values, readable from any port and by eye:
 *
 * ```
 * pokedaisy-vault  <version>  <SHA-256 of everything after this line>
 * source  <number>  <home> <title> <game code> <language> <family> <national> <links RS> <english> <max item> <ROM CRC32>
 * box     <name>  <colour>
 * mon     <box>  <slot>  <source>  <date in>  <the Pokémon: see [monCells]>
 * out     <source>  <date out>  <where to: a home, or "">  <its title>  <the Pokémon>
 * ```
 *
 * The version is the oldest that can hold what's in it: 1 for the GBA and DS games' Pokémon alone, 2 with a Game Boy or 3DS one's.
 *
 * Nothing that leaves is forgotten: [takeOut] and [release] keep the record in [out], so whatever happens to the save it
 * went to (an older backup put back, an old state loaded), [putBack] has it. That's also why the vault is always written
 * before the saves: both what came in and what went out are in its file by then.
 */
class VaultBook private constructor(
    private val boxList: MutableList<Box>,
    private val sources: LinkedHashMap<String, VaultSource>,
    private val mons: LinkedHashMap<BoxSlot, Stored>,
    private val outList: MutableList<Out>,
) {
    /** A box's name and colour ([BOX_COLOURS]' index). */
    data class Box(val name: String, val colour: Int)

    /** A Pokémon in a box, and the day it went in. */
    class Stored internal constructor(internal val record: ByteArray, internal val home: String, val card: VaultCard, val since: LocalDate)

    /** One that left: when, and for which save ([toHome] and [toTitle] are "" for one released). */
    class Out internal constructor(internal val record: ByteArray, internal val home: String, val card: VaultCard, val on: LocalDate, val toHome: String, val toTitle: String) {
        val released: Boolean get() = toHome.isEmpty()
    }

    constructor() : this(MutableList(FIRST_BOXES) { Box("", it % BOX_COLOURS) }, LinkedHashMap(), LinkedHashMap(), mutableListOf())

    val boxes: List<Box> get() = boxList
    val size: Int get() = mons.size
    /** Newest first. */
    val out: List<Out> get() = outList.asReversed()
    /** Every Pokémon, box by box. */
    val all: List<Pair<BoxSlot, Stored>> get() = mons.entries.map { it.key to it.value }.sortedWith(compareBy({ it.first.box }, { it.first.slot }))

    fun stored(at: BoxSlot): Stored? = mons[at]
    fun count(box: Int): Int = mons.keys.count { it.box == box }

    /** The box to open on: [last], the one shown when it was closed, unless it's empty while another isn't (a Vault
     * opened on an empty box reads as an empty Vault). */
    fun openingBox(last: Int): Int {
        val box = last.coerceIn(0, boxes.lastIndex)
        return if (count(box) > 0) box else boxes.indices.firstOrNull { count(it) > 0 } ?: box
    }
    /** The Pokémon at [at] with its save as last seen, for [Vault.withdraw]. */
    fun mon(at: BoxSlot): VaultMon? = mons[at]?.let { VaultMon(it.record, sources.getValue(it.home), it.card) }
    fun mon(out: Out): VaultMon = VaultMon(out.record, sources.getValue(out.home), out.card)
    fun sourceOf(stored: Stored): VaultSource = sources.getValue(stored.home)

    /** [source]'s save was opened: what the player did there since (its National Pokédex, its link with Hoenn) counts for its
     * Pokémon here. True when that's news. */
    fun saw(source: VaultSource): Boolean {
        val old = sources[source.home] ?: return false
        val now = if (source.rom.isEmpty()) source.copy(rom = old.rom) else source
        sources[source.home] = now
        return now != old
    }

    /** [mon] into [at], or the first place free. */
    fun put(mon: VaultMon, today: LocalDate, at: BoxSlot? = null): BoxSlot {
        val slot = place(at)
        sources[mon.source.home] = mon.source
        mons[slot] = Stored(mon.record.copyOf(), mon.source.home, mon.card, today)
        roomToSpare()
        return slot
    }

    /** The Pokémon at [at] is in [to]'s save now. */
    fun takeOut(at: BoxSlot, to: VaultSource, today: LocalDate) = leave(at, today, to.home, to.title)

    /** Let go: out of the boxes, still in [out]. */
    fun release(at: BoxSlot, today: LocalDate) = leave(at, today, "", "")

    private fun leave(at: BoxSlot, today: LocalDate, home: String, title: String) {
        val s = mons.remove(at) ?: throw SaveEditRefused(tr("There's no Pokémon there"))
        outList += Out(s.record, s.home, s.card, today, home, title)
        while (outList.size > MAX_OUT) outList.removeAt(0)
    }

    /** One that left, in the boxes again. The caller says first when its save still has it ([Vault.isIn]). */
    fun putBack(out: Out, today: LocalDate, at: BoxSlot? = null): BoxSlot {
        require(out in outList)
        val slot = place(at)
        outList.remove(out)
        mons[slot] = Stored(out.record, out.home, out.card, today)
        roomToSpare()
        return slot
    }

    /** From one place to another; the two trade places when [to] is taken. */
    fun move(from: BoxSlot, to: BoxSlot) {
        val a = mons[from] ?: throw SaveEditRefused(tr("There's no Pokémon there"))
        require(to.box in boxList.indices && to.slot in 0 until BOX_SIZE)
        if (from == to) return
        val b = mons.remove(to)
        mons[to] = a
        if (b == null) mons.remove(from) else mons[from] = b
        roomToSpare()
    }

    /** Many at once, each from its key's place to its value's ([VaultSort.Plan]): no two to one place, and none onto one that stays. */
    fun rearrange(moves: Map<BoxSlot, BoxSlot>) {
        require(moves.keys.all { it in mons } && moves.values.toSet().size == moves.size)
        require(moves.values.all { it.box in 0 until MAX_BOXES && it.slot in 0 until BOX_SIZE && (it !in mons || it in moves) })
        val them = moves.map { (from, to) -> to to mons.getValue(from) }
        moves.keys.forEach { mons.remove(it) }
        mons.putAll(them)
        while (boxList.size <= (mons.keys.maxOfOrNull { it.box } ?: 0)) boxList += Box("", boxList.size % BOX_COLOURS)
        roomToSpare()
    }

    fun setBox(box: Int, name: String, colour: Int) {
        require(colour in 0 until BOX_COLOURS)
        boxList[box] = Box(name.trim().take(BOX_NAME_MAX), colour)
    }

    private fun place(at: BoxSlot?): BoxSlot {
        if (at != null) {
            require(at.box in boxList.indices && at.slot in 0 until BOX_SIZE)
            if (at in mons) throw SaveEditRefused(tr("That slot isn't empty"))
            return at
        }
        return places().firstOrNull { it !in mons } ?: throw SaveEditRefused(tr("The Vault is full"))
    }

    /** The first empty place from [from] on, then round from the first box; null when every one is taken. */
    fun free(from: BoxSlot): BoxSlot? {
        val start = from.box * BOX_SIZE + from.slot
        val all = boxList.size * BOX_SIZE
        return (0 until all).asSequence().map { (start + it) % all }.map { BoxSlot(it / BOX_SIZE, it % BOX_SIZE) }.firstOrNull { it !in mons }
    }

    private fun places() = (0 until boxList.size * BOX_SIZE).asSequence().map { BoxSlot(it / BOX_SIZE, it % BOX_SIZE) }

    /** Another box once the last one is in use. */
    private fun roomToSpare() {
        while (boxList.size < MAX_BOXES && mons.keys.any { it.box == boxList.lastIndex }) boxList += Box("", boxList.size % BOX_COLOURS)
    }

    /**
     * [other]'s Pokémon this vault doesn't have, added; nothing here is replaced. One that's in [out] as [other] has it
     * left after [other] was written, so it stays there (PUT BACK has it). Returns how many came in. Refused, with nothing
     * changed, when they don't all fit.
     */
    fun merge(other: VaultBook): Int {
        fun key(record: ByteArray, home: String) = home to record.toByteString()
        val have = HashMap<Pair<String, okio.ByteString>, Int>()
        for (s in mons.values) key(s.record, s.home).let { have[it] = (have[it] ?: 0) + 1 }
        for (o in outList) key(o.record, o.home).let { have[it] = (have[it] ?: 0) + 1 }
        fun missing(record: ByteArray, home: String): Boolean {
            val k = key(record, home)
            val n = have[k] ?: 0
            if (n > 0) have[k] = n - 1
            return n == 0
        }
        val coming = other.all.filter { (_, s) -> missing(s.record, s.home) }
        val gone = other.outList.filter { missing(it.record, it.home) }
        if (mons.size + coming.size > MAX_BOXES * BOX_SIZE) throw SaveEditRefused(tr("The Vault is full"))
        val fresh = mons.isEmpty() && boxList.all { it.name.isEmpty() }
        while (boxList.size < other.boxList.size) boxList += other.boxList[boxList.size]
        if (fresh) for (i in other.boxList.indices) boxList[i] = other.boxList[i]
        for (s in coming.map { it.second.home } + gone.map { it.home }) if (s !in sources) sources[s] = other.sources.getValue(s)
        for ((at, s) in coming) {
            mons[at.takeIf { it !in mons } ?: place(null)] = s
            roomToSpare()
        }
        outList.addAll(gone)
        outList.sortBy { it.on }   // stable: a day's own order stays
        while (outList.size > MAX_OUT) outList.removeAt(0)
        return coming.size
    }

    // ---- The file ----

    fun encode(): ByteArray {
        val used = (mons.values.map { it.home } + outList.map { it.home }).toSet()
        val numbers = sources.keys.filter { it in used }.withIndex().associate { (i, home) -> home to i }
        val body = StringBuilder()
        fun row(vararg cells: Any) {
            cells.forEachIndexed { i, c -> if (i > 0) body.append('\t'); body.append(escape(if (c is Boolean) (if (c) "1" else "0") else c.toString())) }
            body.append('\n')
        }
        for ((home, n) in numbers) sources.getValue(home).let { s ->
            row("source", n, home, s.title, s.gameCode, s.language, s.facts.family, s.facts.national, s.facts.linkRs, s.facts.english, s.facts.maxItem, s.rom)
        }
        for (b in boxList) row("box", b.name, b.colour)
        for ((at, s) in all) row("mon", at.box, at.slot, numbers.getValue(s.home), s.since, *monCells(s.record, s.card))
        for (o in outList) row("out", numbers.getValue(o.home), o.on, o.toHome, o.toTitle, *monCells(o.record, o.card))
        val bytes = body.toString().encodeToByteArray()
        return Buffer().writeUtf8("$MAGIC\t${if (sources.any { (home, s) -> home in used && s.facts.generation !in 3..5 }) VERSION else 1}\t${bytes.toByteString().sha256().hex()}\n").write(bytes).readByteArray()
    }

    sealed interface Parsed {
        class Ok(val book: VaultBook) : Parsed
        /** Written by a newer app: never rewritten by this one. */
        data object Newer : Parsed
        data object Damaged : Parsed
    }

    companion object {
        const val MAGIC = "pokedaisy-vault"
        const val VERSION = 2
        const val BOX_SIZE = 30
        const val MAX_BOXES = 200
        const val FIRST_BOXES = 20
        const val BOX_COLOURS = 12
        const val BOX_NAME_MAX = 16
        /** How many of those that left are kept, the newest. */
        const val MAX_OUT = 5000
        /** Room for every box and all of [out], with names to spare. */
        const val MAX_BYTES = 16 * 1024 * 1024
        private val RECORD_SIZES = mapOf(1 to 67, 2 to 71, 3 to 80, 4 to 136, 5 to 136, 6 to Gen6BoxMon.SIZE)

        /** record, personality, OT IDs and name, National number, form, species' name, nickname, level, gender, nature, shiny, egg, four moves */
        private fun monCells(record: ByteArray, c: VaultCard): Array<Any> = arrayOf(
            record.toByteString().hex(), c.personality, c.otTid, c.otSid, c.otName, c.national, c.form, c.speciesName, c.nickname, c.level,
            c.gender.ordinal, c.nature, c.shiny, c.egg, *Array(4) { c.moves.getOrElse(it) { "" } },
        )
        private const val MON_CELLS = 18

        private fun escape(s: String): String =
            if (s.none { it == '\\' || it == '\t' || it == '\n' || it == '\r' }) s
            else s.replace("\\", "\\\\").replace("\t", "\\t").replace("\n", "\\n").replace("\r", "\\r")

        private fun unescape(s: String): String {
            if ('\\' !in s) return s
            val out = StringBuilder()
            var i = 0
            while (i < s.length) {
                if (s[i] != '\\') { out.append(s[i++]); continue }
                out.append(when (s[i + 1]) { 't' -> '\t'; 'n' -> '\n'; 'r' -> '\r'; '\\' -> '\\'; else -> error("escape") })
                i += 2
            }
            return out.toString()
        }

        fun parse(bytes: ByteArray): Parsed {
            val end = bytes.indexOf('\n'.code.toByte())
            if (end !in 1..200) return Parsed.Damaged
            val head = bytes.decodeToString(0, end).split('\t')
            val version = head.getOrNull(1)?.toIntOrNull()
            if (head[0] != MAGIC || version == null) return Parsed.Damaged
            if (version > VERSION) return Parsed.Newer
            val body = bytes.copyOfRange(end + 1, bytes.size)
            if (body.toByteString().sha256().hex() != head.getOrNull(2)) return Parsed.Damaged
            return runCatching { Parsed.Ok(read(body.decodeToString(throwOnInvalidSequence = true))) }.getOrDefault(Parsed.Damaged)
        }

        private fun read(body: String): VaultBook {
            val boxes = mutableListOf<Box>()
            val sources = LinkedHashMap<String, VaultSource>()
            val numbered = mutableListOf<String>()
            val mons = LinkedHashMap<BoxSlot, Stored>()
            val out = mutableListOf<Out>()
            fun flag(s: String) = when (s) { "1" -> true; "0" -> false; else -> error("flag") }
            for (line in body.lineSequence()) {
                if (line.isEmpty()) continue
                val c = line.split('\t').map(::unescape)
                /** The Pokémon in the cells from [at] on, of [home]'s save. */
                fun mon(at: Int, home: String): Pair<ByteArray, VaultCard> {
                    check(c.size == at + MON_CELLS)
                    val record = c[at].decodeHex().toByteArray()
                    val generation = sources.getValue(home).facts.generation
                    check(record.size == RECORD_SIZES[generation])
                    return record to VaultCard(
                        c[at + 1].toLong(), c[at + 2].toInt(), c[at + 3].toInt(), c[at + 4], c[at + 5].toInt(), c[at + 6].toInt(), c[at + 7], c[at + 8],
                        c[at + 9].toInt(), Gen3Gender.entries[c[at + 10].toInt()], c[at + 11].toInt(), flag(c[at + 12]), flag(c[at + 13]),
                        c.subList(at + 14, at + 18).filter { it.isNotEmpty() }, gameBoy = generation <= 2,
                    )
                }
                when (c[0]) {
                    "source" -> {
                        check(c.size == 12 && c[1].toInt() == numbered.size && c[2] !in sources)
                        numbered += c[2]
                        sources[c[2]] = VaultSource(
                            c[2], c[3], c[4], c[5].toInt(),
                            CloudTradeSave.Facts(c[6], flag(c[7]), flag(c[8]), flag(c[9]), c[10].toInt()), c[11],
                        )
                    }
                    "box" -> { check(c.size == 3 && c[2].toInt() in 0 until BOX_COLOURS); boxes += Box(c[1], c[2].toInt()) }
                    "mon" -> {
                        val at = BoxSlot(c[1].toInt(), c[2].toInt())
                        check(at.box in boxes.indices && at.slot in 0 until BOX_SIZE && at !in mons)
                        val home = numbered[c[3].toInt()]
                        val (record, card) = mon(5, home)
                        mons[at] = Stored(record, home, card, LocalDate.parse(c[4]))
                    }
                    "out" -> {
                        val home = numbered[c[1].toInt()]
                        val (record, card) = mon(5, home)
                        out += Out(record, home, card, LocalDate.parse(c[2]), c[3], c[4])
                    }
                    else -> error("row")
                }
            }
            check(boxes.size in 1..MAX_BOXES)
            return VaultBook(boxes, sources, mons, out)
        }
    }
}
