package com.pokedaisy.app.companion.data.save

/**
 * Where a retail Game Boy save keeps things, as offsets in its 32 KB file (four 8 KB banks). From pret's builds of the carts
 * (pokered, pokeyellow, pokegold and pokecrystal's .sym files: each SRAM copy's start plus the WRAM symbol's place in it) and
 * their engine/menus/save.asm; every Western release of a game has the same layout.
 */
enum class GbLayout(
    val gen: Int,
    /** What the main checksum covers. */
    val main: IntRange,
    val checksum: Int,
    /** The second copy's parts (main offset, copy offset, length) and its checksum; none in Gen 1. */
    val backup: List<IntArray>,
    val backupChecksum: Int,
    /** Gen 2's check values (99 and 127), both copies'. */
    val checkValues: List<Pair<Int, Int>>,
    val playerName: Int, val playerId: Int, val money: Int, val badges: Int, val badgeBytes: Int,
    val playHours: Int, val playMinutes: Int,
    val caught: Int, val seen: Int, val dexBytes: Int,
    val items: Int, val itemSlots: Int,
    val party: Int, val curBoxNumber: Int, val curBox: Int,
    val boxCount: Int, val boxSize: Int, val boxesPerBank: Int,
    val events: Int,
    // Gen 2 only (0 in Gen 1).
    val keyItems: Int = 0, val balls: Int = 0, val tmsHms: Int = 0, val boxNames: Int = 0,
    val unownDex: Int = 0, val firstUnown: Int = 0, val dailyFlags: Int = 0,
) {
    GEN1(
        gen = 1, main = 0x2598..0x3522, checksum = 0x3523, backup = emptyList(), backupChecksum = 0, checkValues = emptyList(),
        playerName = 0x2598, playerId = 0x2605, money = 0x25F3, badges = 0x2602, badgeBytes = 1, playHours = 0x2CED, playMinutes = 0x2CEF,
        caught = 0x25A3, seen = 0x25B6, dexBytes = 19, items = 0x25C9, itemSlots = 20,
        party = 0x2F2C, curBoxNumber = 0x284C, curBox = 0x30C0, boxCount = 12, boxSize = 0x462, boxesPerBank = 6, events = 0x29F3,
    ),
    GOLD_SILVER(
        gen = 2, main = 0x2009..0x2D68, checksum = 0x2D69,
        backup = listOf(intArrayOf(0x2009, 0x15C7, 0x226), intArrayOf(0x222F, 0x3D96, 0x1AA), intArrayOf(0x23D9, 0x0C6B, 0x47D),
            intArrayOf(0x2856, 0x7E39, 0x34), intArrayOf(0x288A, 0x10E8, 0x4DF)),
        backupChecksum = 0x7E6D, checkValues = listOf(0x2008 to 0x2D6B, 0x7E38 to 0x7E6F),
        playerName = 0x200B, playerId = 0x2009, money = 0x23DB, badges = 0x23E4, badgeBytes = 2, playHours = 0x2053, playMinutes = 0x2055,
        caught = 0x2A4C, seen = 0x2A6C, dexBytes = 32, items = 0x241F, itemSlots = 20,
        party = 0x288A, curBoxNumber = 0x2724, curBox = 0x2D6C, boxCount = 14, boxSize = 0x450, boxesPerBank = 7, events = 0x261F,
        keyItems = 0x2449, balls = 0x2464, tmsHms = 0x23E6, boxNames = 0x2727, unownDex = 0x2A8C, firstUnown = 0x2AA7, dailyFlags = 0x27D0,
    ),
    CRYSTAL(
        gen = 2, main = 0x2009..0x2B82, checksum = 0x2D0D, backup = listOf(intArrayOf(0x2009, 0x1209, 0xB7A)),
        backupChecksum = 0x1F0D, checkValues = listOf(0x2008 to 0x2D0F, 0x1208 to 0x1F0F),
        playerName = 0x200B, playerId = 0x2009, money = 0x23DC, badges = 0x23E5, badgeBytes = 2, playHours = 0x2052, playMinutes = 0x2054,
        caught = 0x2A27, seen = 0x2A47, dexBytes = 32, items = 0x2420, itemSlots = 20,
        party = 0x2865, curBoxNumber = 0x2700, curBox = 0x2D10, boxCount = 14, boxSize = 0x450, boxesPerBank = 7, events = 0x2600,
        keyItems = 0x244A, balls = 0x2465, tmsHms = 0x23E7, boxNames = 0x2703, unownDex = 0x2A67, firstUnown = 0x2A82, dailyFlags = 0x27AC,
    );

    /** Box [box]'s stored copy: banks 2 and 3 of the file. */
    fun box(box: Int): Int = BOXES + box / boxesPerBank * BANK + box % boxesPerBank * boxSize
    /** A box's or the party's record, without what only a party Pokémon has. */
    val boxMon: Int get() = if (gen == 1) 33 else 32
    val partyMon: Int get() = if (gen == 1) 44 else 48

    companion object {
        const val SIZE = 0x8000
        const val BANK = 0x2000
        const val BOXES = 0x4000
        const val BOX_SLOTS = 20
        const val PARTY_SLOTS = 6
        const val NAME = 11
        /** Gen 2's letters: the party's working copy and the one a save keeps, one a slot. */
        internal const val MAIL = 0x600
        internal const val MAIL_BACKUP = 0x71A
        internal const val MAIL_SIZE = 0x2F
    }
}

/**
 * A Game Boy save file, checked and written back the way the games do (pret's engine/menus/save.asm):
 *
 * - Gen 1 has one copy and one checksum byte (the inverted sum), which the game erases the file over when it's wrong. Each
 *   bank of six boxes has a checksum over all of them and one a box. The box the PC is on lives in the main part instead;
 *   its place in the banks is old.
 * - Gen 2 keeps two copies, each with a 16-bit sum: the game loads the first that adds up and writes the other over from it,
 *   so [build] writes both the same. Loading takes the box the PC is on from the banks and the party's letters from their
 *   second copy, so those are the ones read here, and both are written.
 *
 * [bytes] is the whole file: what follows the 32 KB (an emulator's clock) goes back untouched.
 */
class GbSaveFile private constructor(val bytes: ByteArray, val layout: GbLayout, private val fromBackup: Boolean) {

    /** A fresh copy of the 32 KB to edit; read from the second copy when only that one adds up. */
    val data: ByteArray get() {
        val d = bytes.copyOf(GbLayout.SIZE)
        if (fromBackup) for ((main, copy, n) in layout.backup) bytes.copyInto(d, main, copy, copy + n)
        return d
    }

    /** The whole file with [work] in it, its checksums and second copy made again. */
    fun withData(work: ByteArray): ByteArray {
        require(work.size == GbLayout.SIZE)
        val d = work.copyOf()
        if (layout.gen == 1) {
            d[layout.checksum] = invertedSum(d, layout.main.first, layout.main.last + 1).toByte()
            if (boxesReady(d)) for (bank in 0 until layout.boxCount / layout.boxesPerBank) {
                val base = GbLayout.BOXES + bank * GbLayout.BANK
                val sums = base + layout.boxesPerBank * layout.boxSize
                d[sums] = invertedSum(d, base, sums).toByte()
                for (i in 0 until layout.boxesPerBank) {
                    val b = base + i * layout.boxSize
                    d[sums + 1 + i] = invertedSum(d, b, b + layout.boxSize).toByte()
                }
            }
        } else {
            for ((first, second) in layout.checkValues) { d[first] = CHECK_1; d[second] = CHECK_2 }
            for ((main, copy, n) in layout.backup) d.copyInto(d, copy, main, main + n)
            val sum = sum16(d)
            for (o in listOf(layout.checksum, layout.backupChecksum)) { d[o] = sum.toByte(); d[o + 1] = (sum shr 8).toByte() }
        }
        val out = bytes.copyOf()
        d.copyInto(out)
        val again = parse(out, layout)
        check(again is Parsed.Ok && again.save.data.contentEquals(d)) { "the rebuilt save doesn't read back" }
        return out
    }

    private fun sum16(d: ByteArray): Int = sum16(d, layout)

    sealed class Parsed {
        class Ok(val save: GbSaveFile) : Parsed()
        class Failed(val reason: String) : Parsed()
    }

    companion object {
        private const val CHECK_1: Byte = 99
        private const val CHECK_2: Byte = 127

        internal fun invertedSum(d: ByteArray, from: Int, until: Int): Int {
            var s = 0
            for (i in from until until) s += d[i].toInt() and 0xFF
            return s.inv() and 0xFF
        }

        private fun sum16(d: ByteArray, l: GbLayout): Int {
            var s = 0
            for (i in l.main) s += d[i].toInt() and 0xFF
            return s and 0xFFFF
        }

        private fun u16le(d: ByteArray, o: Int) = (d[o].toInt() and 0xFF) or ((d[o + 1].toInt() and 0xFF) shl 8)

        /** Gen 1 sets the boxes up the first time the player changes box (wCurrentBoxNum's top bit): before, their banks hold nothing. */
        internal fun boxesReady(d: ByteArray): Boolean = d[GbLayout.GEN1.curBoxNumber].toInt() and 0x80 != 0

        fun parse(bytes: ByteArray, layout: GbLayout): Parsed {
            if (bytes.size < GbLayout.SIZE) return Parsed.Failed("too small for a Game Boy save")
            val save = if (layout.gen == 1) {
                val ok = invertedSum(bytes, layout.main.first, layout.main.last + 1) == (bytes[layout.checksum].toInt() and 0xFF)
                // An erased file is all 0xFF or all 0: neither holds a save, whatever its sum.
                if (!ok || layout.main.all { bytes[it] == bytes[layout.main.first] }) return Parsed.Failed("its checksum is wrong")
                GbSaveFile(bytes, layout, false)
            } else {
                fun good(d: ByteArray, sumAt: Int, checks: Pair<Int, Int>) =
                    d[checks.first] == CHECK_1 && d[checks.second] == CHECK_2 && sum16(d, layout) == u16le(d, sumAt)
                val second = GbSaveFile(bytes, layout, true)
                when {
                    good(bytes, layout.checksum, layout.checkValues[0]) -> GbSaveFile(bytes, layout, false)
                    good(second.data, layout.backupChecksum, layout.checkValues[1]) -> second
                    else -> return Parsed.Failed("both copies' checksums are wrong")
                }
            }
            listProblem(save.data, layout)?.let { return Parsed.Failed(it) }
            return Parsed.Ok(save)
        }

        /** Why the party's or a box's list isn't one (a count past its room, no end mark), or null. */
        private fun listProblem(d: ByteArray, l: GbLayout): String? {
            fun bad(at: Int, slots: Int): Boolean {
                val n = d[at].toInt() and 0xFF
                return n > slots || (d[at + 1 + n].toInt() and 0xFF) != 0xFF
            }
            if (bad(l.party, GbLayout.PARTY_SLOTS)) return "its party doesn't read"
            val current = currentBox(d, l)
            for (b in 0 until l.boxCount) {
                if (l.gen == 1 && b != current && !boxesReady(d)) continue
                if (!unset(d, l, b) && bad(boxOffset(d, l, b), GbLayout.BOX_SLOTS)) return "box ${b + 1} doesn't read"
            }
            return null
        }

        /** A box nothing was ever written to: erased flash or battery RAM (a Crystal save whose box the game never opened has one). */
        internal fun unset(d: ByteArray, l: GbLayout, box: Int): Boolean =
            boxOffset(d, l, box).let { d[it] == 0xFF.toByte() && d[it + 1] == 0xFF.toByte() }

        internal fun currentBox(d: ByteArray, l: GbLayout): Int =
            (d[l.curBoxNumber].toInt() and 0x7F).let { if (it < l.boxCount) it else 0 }

        /** Where box [box] is read: Gen 1's current one is in the main part, every other (and all of Gen 2's) in the banks. */
        internal fun boxOffset(d: ByteArray, l: GbLayout, box: Int): Int =
            if (l.gen == 1 && box == currentBox(d, l)) l.curBox else l.box(box)
    }
}
