package com.pokedaisy.app.companion.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [Gen3MoveRom] and [GbMoveRom] over ROM images made here (no game's bytes): each layout the finders know, the decoys
 * they must turn down, and the tables they must leave unread rather than guess at. ROM-backed checks of the real games
 * are [MoveTextsRomTest]'s.
 */
class MoveTextsTest {
    private val base = 0x08000000L

    /** A ROM image being laid out: [put] writes at an offset, [text] appends a 0xFF-ended ASCII text and returns its address. */
    private class Image(size: Int) {
        val b = ByteArray(size)
        var free = 0x4000
        fun u8(off: Int, v: Int) { b[off] = v.toByte() }
        fun u16(off: Int, v: Int) { u8(off, v and 0xFF); u8(off + 1, (v ushr 8) and 0xFF) }
        fun u32(off: Int, v: Long) { u16(off, (v and 0xFFFF).toInt()); u16(off + 2, ((v ushr 16) and 0xFFFF).toInt()) }
        fun text(s: String, raw: ByteArray = ByteArray(0)): Long {
            val at = free
            raw.copyInto(b, at)
            // '|' is the games' line break (0xFE).
            s.encodeToByteArray().map { if (it == '|'.code.toByte()) 0xFE.toByte() else it }.toByteArray().copyInto(b, at + raw.size)
            b[at + raw.size + s.length] = 0xFF.toByte()
            free = (at + raw.size + s.length + 4) and 3.inv()
            return 0x08000000L + at
        }
        fun alloc(n: Int): Int { val at = (free + 3) and 3.inv(); free = at + n; return at }
    }

    private fun read(img: Image): (Long, Int) -> ByteArray = { at, n ->
        val o = (at - 0x08000000L).toInt()
        img.b.copyOfRange(o, minOf(o + n, img.b.size))
    }

    private val decode: (ByteArray) -> String? = { raw ->
        raw.map { if (it == 0xFE.toByte()) '|'.code.toByte() else it }.toByteArray().decodeToString().takeIf { s -> s.all { it.code in 0x20..0x7E } }
    }

    /** Moves 1..[n] with the original games' powers where they have one (the finders check powers), 60 past them. */
    private fun moves(n: Int): Map<Int, MoveInfo> = (1..n).associateWith { id ->
        MoveInfo("Move $id", 0, moveData[id]?.power ?: (if (id % 7 == 0) 0 else 60 + id % 40))
    }

    /** Two lines, as the games wrap a description. */
    private fun description(id: Int) = "Text of move number $id,|a few words."

    /** A gMoveDescriptionPointers at [at] (by id - 1) for moves 1..[n], with its texts. */
    private fun descriptionTable(img: Image, at: Int, n: Int) {
        val ptrs = (1..n).map { img.text(description(it)) }
        ptrs.forEachIndexed { i, p -> img.u32(at + 4 * i, p) }
    }

    /** A gBattleMoves (12-byte records, record 0 empty) at [at] for [moves]: power +1, accuracy +3, PP +4, priority +7. */
    private fun battleMoves(img: Image, at: Int, moves: Map<Int, MoveInfo>) {
        for ((id, m) in moves) {
            val o = at + id * 12
            img.u8(o + 1, m.power)
            img.u8(o + 3, 90 + id % 11)
            img.u8(o + 4, 5 + id % 30)
            img.u8(o + 7, if (id == 98) 1 else if (id == 68) -5 else 0)
        }
    }

    private fun find(img: Image, moves: Map<Int, MoveInfo>, infoBase: Long = 0, infoStride: Int = 0) =
        Gen3MoveRom.find(read(img), img.b.size.toLong(), moves, infoBase, infoStride, decode)

    @Test fun retailLayout_textsByIdMinusOne_numbersFromTheHeader() {
        val img = Image(0x40000)
        val ms = moves(354)
        val table = img.alloc(4 * 354)
        descriptionTable(img, table, 354)
        val bm = img.alloc(12 * 355)
        battleMoves(img, bm, ms)
        img.u32(0x1CC, base + bm)
        val found = find(img, ms)
        assertEquals(354, found.texts.size)
        assertEquals(description(1), found.texts[1])
        assertEquals(description(354), found.texts[354])
        assertEquals(MoveNumbers(90 + 98 % 11, 5 + 98 % 30, 1), found.numbers[98])
        assertEquals(-5, found.numbers[68]?.priority)
    }

    @Test fun movedBattleMoves_foundByItsPowersWhenTheHeaderIsStale() {
        val img = Image(0x40000)
        val ms = moves(400)
        descriptionTable(img, img.alloc(4 * 400), 400)
        val bm = img.alloc(12 * 401)
        battleMoves(img, bm, ms)
        // The header still names a table of other powers (the original's, left behind by a hack that grew its moves).
        val stale = img.alloc(12 * 401)
        battleMoves(img, stale, ms.mapValues { (_, m) -> m.copy(power = (m.power + 13) and 0xFF) })
        img.u32(0x1CC, base + stale)
        val found = find(img, ms)
        assertEquals(400, found.numbers.size)
        assertEquals(5 + 300 % 30, found.numbers[300]?.pp)
    }

    @Test fun tableInsideALongerPointerRun_startsWhereTheTextsDo() {
        val img = Image(0x40000)
        val ms = moves(354)
        // 30 pointers to pictures (not text) right before the descriptions: one run of 384 pointers.
        val run = img.alloc(4 * 384)
        val picture = img.alloc(64)
        for (i in 0 until 30) img.u32(run + 4 * i, base + picture)
        descriptionTable(img, run + 4 * 30, 354)
        val found = find(img, ms)
        assertEquals(354, found.texts.size)
        assertEquals(description(1), found.texts[1])
    }

    @Test fun battleMessagesAndShortTables_areNotDescriptions() {
        val img = Image(0x40000)
        val ms = moves(354)
        // Battle messages: as many texts, but every one names a battler (0xFD placeholders).
        val msgs = img.alloc(4 * 354)
        for (i in 0 until 354) img.u32(msgs + 4 * i, img.text(" used a move $i!", byteArrayOf(0xFD.toByte(), 0x0F)))
        // The abilities' descriptions: real texts, but a table far shorter than the moves.
        val abilities = img.alloc(4 * 78)
        for (i in 0 until 78) img.u32(abilities + 4 * i, img.text("Ability text $i here."))
        val found = find(img, ms)
        assertTrue(found.texts.isEmpty())
    }

    /** Too Many Types 2's song names ("MUS-RG-CYCLING"): as many texts as moves, but one line each. */
    @Test fun oneLineNames_areNotDescriptions() {
        val img = Image(0x40000)
        val ms = moves(354)
        val names = img.alloc(4 * 400)
        for (i in 0 until 400) img.u32(names + 4 * i, img.text("MUS-SONG-NUMBER-$i"))
        assertTrue(find(img, ms).texts.isEmpty())
    }

    /** Radical Red's table starts with a move 0 entry that reads as a description; its code points at move 1's. */
    @Test fun aMoveZeroEntry_theTableStartsWhereTheCodePoints() {
        val img = Image(0x40000)
        val ms = moves(354)
        val t = img.alloc(4 * 355)
        img.u32(t, img.text("No move|information."))
        for (id in 1..354) img.u32(t + 4 * id, img.text(description(id)))
        // The code's literal pool: the table from move 1.
        val pool = img.alloc(4)
        img.u32(pool, 0x08000000L + t + 4)
        val found = find(img, ms)
        assertEquals(description(1), found.texts[1])
        assertEquals(description(36), found.texts[36])
    }

    @Test fun repeatedText_isNotATable() {
        val img = Image(0x40000)
        val ms = moves(354)
        val same = img.text("The same words for every move.")
        val t = img.alloc(4 * 354)
        for (i in 0 until 354) img.u32(t + 4 * i, same)
        assertTrue(find(img, ms).texts.isEmpty())
    }

    /** An expansion gMovesInfo (stride 0x24): name, description, effect, type:5 / category:2 / power:9, accuracy:7, PP,
     * Z-Move, priority's low nibble. The original games' accuracy / PP for their moves, as most builds keep them. */
    private fun movesInfo(img: Image, at: Int, moves: Map<Int, MoveInfo>, stride: Int) {
        for ((id, m) in moves) {
            val o = at + id * stride
            img.u32(o, img.text("Name $id"))
            img.u32(o + 4, img.text(description(id)))
            img.u16(o + 0x0A, (m.power shl 7) or (m.type and 0x1F))
            val v = vanillaMoveStats.getOrNull(id)
            img.u16(o + 0x0C, v?.accuracy ?: 100)
            img.u8(o + 0x0E, v?.pp ?: 10)
            img.u8(o + 0x10, when (id) { 98, 183 -> 1; 68 -> -5 and 0x0F; else -> 0 })
        }
    }

    @Test fun expansionRecords_fromTheHeaderAtTheirOwnStride() {
        val img = Image(0x80000)
        val ms = moves(500)
        val stride = 0x24
        val info = img.alloc(stride * 501)
        movesInfo(img, info, ms, stride)
        img.u32(0x1CC, base + info)
        val found = find(img, ms)
        assertEquals(description(450), found.texts[450])
        assertEquals(MoveNumbers(vanillaMoveStats[33].accuracy, vanillaMoveStats[33].pp, 0), found.numbers[33])
        assertEquals(1, found.numbers[98]?.priority)
        assertEquals(-5, found.numbers[68]?.priority)
    }

    @Test fun expansionRecords_fromTheConfigWhenTheHeaderIsOld() {
        val img = Image(0x80000)
        val ms = moves(500)
        val info = img.alloc(0x28 * 501)
        movesInfo(img, info, ms, 0x28)
        val found = find(img, ms, infoBase = base + info, infoStride = 0x28)
        assertEquals(description(7), found.texts[7])
    }

    @Test fun noTables_readsNothing() {
        val img = Image(0x20000)
        val found = find(img, moves(354))
        assertTrue(found.texts.isEmpty())
        assertTrue(found.numbers.isEmpty())
        assertTrue(Gen3MoveRom.find(read(img), img.b.size.toLong(), emptyMap(), 0, 0, decode).texts.isEmpty())
    }

    // ---- Game Boy ----------------------------------------------------------------------------------------------------

    private fun gbRom(stride: Int, moves: Map<Int, MoveInfo>, at: Int): ByteArray {
        val rom = ByteArray(0x8000)
        for ((id, m) in moves) {
            val o = at + (id - 1) * stride
            rom[o] = id.toByte()
            rom[o + 2] = m.power.toByte()
            rom[o + 4] = (if (id % 3 == 0) 242 else 255).toByte()
            rom[o + 5] = (5 + id % 35).toByte()
        }
        return rom
    }

    @Test fun gameBoyMoves_gen1AndGen2Strides() {
        val ms = moves(165)
        val gen1 = GbMoveRom.find(gbRom(6, ms, 0x1234), ms, gen2 = false)
        assertEquals(MoveNumbers(95, 5 + 33 % 35, null), gen1[33])
        assertEquals(MoveNumbers(100, 5 + 1 % 35, null), gen1[1])
        val ms2 = moves(251)
        assertEquals(MoveNumbers(100, 5 + 250 % 35, null), GbMoveRom.find(gbRom(7, ms2, 0x2001), ms2, gen2 = true)[250])
        // The other generation's stride finds nothing.
        assertTrue(GbMoveRom.find(gbRom(7, ms2, 0x2001), ms2, gen2 = false).isEmpty())
    }

    @Test fun gameBoyMoves_otherPowersAreNotTheTable() {
        val ms = moves(165)
        val rom = gbRom(6, ms.mapValues { (id, m) -> if (id > 30) m.copy(power = (m.power + 1) and 0xFF) else m }, 0x100)
        assertTrue(GbMoveRom.find(rom, ms, gen2 = false).isEmpty())
    }

    @Test fun oneLine_joinsLines() {
        assertEquals("A big hit. May burn.", MoveTexts.oneLine(" A big\nhit.  May  burn. "))
        assertNull(MoveTexts.oneLine("  "))
    }
}
