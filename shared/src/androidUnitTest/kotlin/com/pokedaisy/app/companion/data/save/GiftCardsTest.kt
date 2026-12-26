package com.pokedaisy.app.companion.data.save

import kotlinx.datetime.LocalDate
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Wonder Cards put in a DS save (GiftCards.kt), on made-up cards and saves: where each byte goes, and what's refused. */
class GiftCardsTest {
    private val day = LocalDate(2010, 1, 11)                     // 3663 days after 2000-01-01
    private val potion = SyntheticGifts.itemCard4(17, "A POTION", 60, once = true)
    private val egg = SyntheticGifts.monCard4(SyntheticGen4.mon(0x777, 25, 125, level = 1, egg = true), "AN EGG", 61, egg = true)

    private fun editor(save: ByteArray, layout: Gen4Layout) =
        Gen4SaveEditor((Gen4SaveFile.parse(save) as Gen4SaveFile.Parsed.Ok).save, SyntheticGen4.demoGame(layout))
    private fun hg(dex: Boolean = true) = editor(SyntheticGifts.ready4(SyntheticGen4.save(), dex), Gen4Layout.HGSS)
    private fun pt() = editor(SyntheticGifts.ready4(SyntheticGen4.savePlatinum()), Gen4Layout.PLATINUM)
    private fun black() = Gen5SaveEditor((Gen5SaveFile.parse(SyntheticGifts.ready5(SyntheticGen5.save())) as Gen5SaveFile.Parsed.Ok).save, SyntheticGen5.demoGame())

    private fun refused(body: () -> Unit): String {
        try { body() } catch (e: SaveEditRefused) { return e.message!! }
        throw AssertionError("not refused")
    }
    private fun GiftAlbum.add(file: ByteArray) = add(read(file), day)

    /** The block byte for byte, by the decompilations' struct, in Platinum and HeartGold. */
    @Test
    fun aCardAndItsGiftGoWhereTheGameKeepsThem() {
        for (ed in listOf(hg(), pt())) {
            val l = ed.file.layout
            val before = ed.file.general
            ed.gifts!!.add(potion)
            ed.gifts!!.add(SyntheticGifts.bare(egg))
            val out = (Gen4SaveFile.parse(ed.build()) as Gen4SaveFile.Parsed.Ok).save.general
            val at = l.gifts
            assertEquals(1 shl (60 % 8), out[at + 60 / 8].toInt())
            assertEquals("the menu's own flag", 0x80, out[at + 255].toInt() and 0xFF)
            // The gift: its card is the first (0); the bare one says none (3).
            assertArrayEquals(potion.copyOf(0x104), out.copyOfRange(at + 0x100, at + 0x204))
            assertEquals(3, u16(out, at + 0x204 + 2) and 3)
            // The card itself, dated.
            val card = potion.copyOf().also { SyntheticSave.le32(it, 0x354, 3663) }
            assertArrayEquals(card, out.copyOfRange(at + 0x920, at + 0x920 + 0x358))
            assertEquals(SyntheticGen4.crc(out, at, l.giftsCrc), u16(out, at + l.giftsCrc))
            // And nothing else of the block, bar the footer at its end.
            for (i in 0 until l.generalSize - 20) if (i !in at..at + l.giftsCrc + 1) assertEquals("$l byte $i", before[i], out[i])
            val held = Gen4GiftAlbum.of(out, l, ed.game)!!.held
            assertEquals(listOf("A POTION", ""), held.map { it.title })
            assertEquals(listOf(CardGift.Item(17), CardGift.Mon(25, egg = true)), held.map { it.gift })
            assertTrue(held.all { it.waiting })
        }
    }

    /** Diamond / Pearl: a word per place, the cards counted from 1, no CRC (pokediamond's unk_0202AC20.s). */
    @Test
    fun diamondMarksItsPlaces() {
        val l = Gen4Layout.DP
        val g = ByteArray(l.generalSize)
        g[l.dex + 0x138] = 1
        val album = Gen4GiftAlbum.of(g, l, SyntheticGen4.demoGame(l))!!
        album.add(potion)
        album.add(SyntheticGifts.bare(egg))
        val at = 0xA6D0
        assertEquals(listOf(0xEDB88320L, 0xEDB88320L, 0L), (0..2).map { u32(g, at + 0x100 + 4 * it) })
        assertEquals(listOf(0xEDB88320L, 0L, 0L), (0..2).map { u32(g, at + 0x120 + 4 * it) })
        assertEquals("the first card is 1", 1, u16(g, at + 0x12C + 2) and 3)
        assertEquals("no card is 0", 0, u16(g, at + 0x12C + 0x104 + 2) and 3)
        assertEquals(3, u16(g, at + 0x94C))
        assertEquals(listOf("A POTION" to true, "" to true), album.held.map { it.title to it.waiting })
        // Picked up in the game: the place's word cleared.
        SyntheticSave.le32(g, at + 0x100, 0); g[at + 0x12E] = 0
        assertEquals(listOf("A POTION" to false, "" to true), album.held.map { it.title to it.waiting })
        // Words that aren't the game's: not its block.
        SyntheticSave.le32(g, at + 0x104, 5)
        assertNull(Gen4GiftAlbum.of(g, l, SyntheticGen4.demoGame(l)))
    }

    @Test
    fun whatTheGameWouldRefuseIsRefused() {
        val a = hg().gifts!!
        a.add(potion)
        assertEquals("This save already had this card", a.refusal(a.read(potion)))
        // One that isn't for once only comes again.
        assertNull(a.refusal(a.read(SyntheticGifts.itemCard4(17, "MORE", 60))))
        a.add(SyntheticGifts.itemCard4(17, "TWO", 62)); a.add(SyntheticGifts.itemCard4(17, "THREE", 63))
        assertTrue(refused { a.add(SyntheticGifts.itemCard4(17, "FOUR", 64)) }.startsWith("The game has no room"))
        assertEquals(3, a.held.size)
        // Bare gifts fill the other five places.
        repeat(5) { a.add(SyntheticGifts.bare(potion)) }
        assertEquals("Pick up the gifts that are waiting first", refused { a.add(SyntheticGifts.bare(potion)) })
        assertEquals("Mystery Gift opens once you have the Pokédex", refused { hg(dex = false).gifts!!.add(potion) })
    }

    @Test
    fun aCardGoesByTheGamesItNames() {
        val hg = hg().gifts!!
        val pt = pt().gifts!!
        val other = "This card is for another game"
        val dp = (1L shl 10) or (1L shl 11)
        for (al in listOf(hg, pt)) {
            assertEquals(other, refused { al.read(SyntheticGifts.itemCard4(17, "D P", 60, games = dp)) })
            // Numbers 100 to 152: the later games take them too.
            al.read(SyntheticGifts.itemCard4(17, "D P", 100, games = dp))
        }
        hg.read(SyntheticGifts.itemCard4(17, "HG", 60, games = 1L shl 7))
        assertEquals(other, refused { hg.read(SyntheticGifts.itemCard4(17, "SS", 60, games = 1L shl 8)) })
        // An item, a species or a move this cart hasn't.
        assertEquals(other, refused { hg.read(SyntheticGifts.itemCard4(600, "NONE", 60)) })
        assertEquals(other, refused { hg.read(SyntheticGifts.monCard4(SyntheticGen4.mon(1, 600, 1, level = 1), "NONE", 60)) })
        // Platinum's events aren't in HeartGold.
        val letter = SyntheticGifts.card4(9, ByteArray(4), "LETTER", 60)
        assertEquals(CardGift.Item(452), pt().let { Gen4GiftAlbum.of(it.file.general, Gen4Layout.PLATINUM, itemsIn(452))!! }.read(letter).gift)
        assertEquals(other, refused { hg.read(letter) })
        // A Gen 5 card, and the other way.
        assertEquals(other, refused { hg.read(SyntheticGifts.itemCard5(17, "BLACK", 60)) })
        assertEquals(other, refused { black().gifts!!.read(potion) })
    }

    private fun itemsIn(vararg more: Int): Gen4GameData = Gen4GameData(
        species = List(494) { "S$it" }, moveNames = List(468) { "M$it" }, items = List(537) { "I$it" }, abilityNames = emptyList(),
        personal = List(494) { null }, levelUp = emptyList(), preEvolution = IntArray(494), tmMoves = IntArray(100), movePp = IntArray(468),
        itemPockets = SyntheticGen4.demoItemPockets.copyOf().also { p -> more.forEach { p[it] = 7 } }, layout = Gen4Layout.PLATINUM, cartVersion = 12,
    )

    @Test
    fun aFileThatIsntACardIsRefused() {
        val hg = hg().gifts!!
        val b = black().gifts!!
        val no = "This isn't a Wonder Card file for a DS game"
        for (al in listOf(hg, b)) for (f in listOf(ByteArray(0), ByteArray(0x1000), ByteArray(100) { 7 })) assertEquals(no, refused { al.read(f) })
        assertEquals(no, refused { hg.read(ByteArray(0x358)) })
        assertEquals(no, refused { b.read(ByteArray(0xCC)) })
        assertEquals(no, refused { b.read(ByteArray(0xCC) { 0x55 }) })
        // The Pokémon's checksum doesn't hold.
        val bad = SyntheticGifts.monCard4(SyntheticGen4.mon(1, 25, 1, level = 1), "BAD", 60).also { it[40] = (it[40] + 1).toByte() }
        assertEquals("This card is damaged", refused { hg.read(bad) })
        // A number past the flags would write over the next thing in the save: the last one is the menu's.
        for (n in listOf(0x7FF, 0x800, 0xFFFF)) assertEquals("This card is damaged", refused { hg.read(SyntheticGifts.itemCard4(17, "N", n)) })
        for (n in listOf(0, 0x800, 0xFFFF)) assertEquals("This card is damaged", refused { b.read(SyntheticGifts.itemCard5(17, "N", n)) })
        // Battle rules, a photo.
        for (k in listOf(4, 15)) assertEquals("This kind of gift can't be added", refused { hg.read(SyntheticGifts.card4(k, ByteArray(4), "K", 60)) })
        assertEquals("This kind of gift can't be added", refused { b.read(SyntheticGifts.itemCard5(17, "K", 60).also { it[0xB3] = 3 }) })
    }

    @Test
    fun blackKeepsItsCardsEncrypted() {
        val ed = black()
        val card = SyntheticGifts.monCard5(501, 33, "A FRIEND", 77)
        // As one copied from a save that had picked it up.
        ed.gifts!!.add(card.copyOf().also { it[0xB4] = 3 })
        ed.gifts!!.add(SyntheticGifts.itemCard5(17, "A POTION", 78))
        val out = ed.build()
        val l = Gen5Layout.BW
        val back = (Gen5SaveFile.parse(out) as Gen5SaveFile.Parsed.Ok).save
        val at = Gen5Layout.GIFTS
        val c = SyntheticGen4.crc(out, at, Gen5Layout.GIFTS_LEN)
        assertEquals(c, u16(out, at + Gen5Layout.GIFTS_LEN + 2))
        assertEquals(c, u16(out, l.checksums + 2 * 34))
        assertEquals("the seed stays", 0x1234_5678L, u32(out, at + 0xA90))
        val p = SyntheticGen4.crypt(out.copyOfRange(at, at + 0xA90), 0x1234_5678L)
        assertEquals((1 shl (77 % 8)) or (1 shl (78 % 8)), p[77 / 8].toInt())
        val want = card.copyOf().also { it[0xB4] = 1; it[0xAC] = 11; it[0xAD] = 1; SyntheticSave.le16(it, 0xAE, 2010) }
        assertArrayEquals(want, p.copyOfRange(0x100, 0x1CC))
        assertTrue(p.drop(0x100 + 2 * 0xCC).all { it.toInt() == 0 })
        // Nothing else changed: the card block, its two CRCs and the table's own, in both copies.
        val was = ed.file.bytes
        for (i in out.indices) {
            val o = if (i < 2 * l.size) i % l.size else -1
            if (o in at until at + Gen5Layout.GIFTS_LEN + 4 || o in l.checksums..l.checksumsCrc + 1) continue
            assertEquals("byte $i", was[i], out[i])
        }
        val again = Gen5SaveEditor(back, SyntheticGen5.demoGame())
        assertEquals(listOf("A FRIEND", "A POTION"), again.gifts!!.held.map { it.title })
        assertEquals("This save already had this card", refused { again.gifts!!.add(card) })
        for (n in 100 until 110) again.gifts!!.add(SyntheticGifts.itemCard5(17, "N", n))
        assertTrue(refused { again.gifts!!.add(SyntheticGifts.itemCard5(17, "N", 110)) }.startsWith("The game has no room"))
    }

    @Test
    fun blackRefusesTheSequelsForms() {
        val b = black().gifts!!
        assertEquals(CardGift.Mon(646), b.read(SyntheticGifts.monCard5(646, 33, "K", 9)).gift)
        assertEquals("This card is for another game", refused { b.read(SyntheticGifts.monCard5(646, 33, "K", 9, form = 1)) })
        // Its key items: only the pass Black / White hand out (450 is the bicycle).
        assertEquals("This card is for another game", refused { b.read(SyntheticGifts.itemCard5(450, "B", 9)) })
    }

    /** UNDO ALL, and a block whose CRC doesn't hold (a hack that moved it): no page. */
    @Test
    fun undoneAndUnknown() {
        val ed = hg()
        ed.gifts!!.add(potion)
        assertTrue(ed.changed)
        assertFalse(ed.fresh().changed)
        assertNull(editor(SyntheticGen4.save(), Gen4Layout.HGSS).gifts)
        assertNull(Gen5SaveEditor((Gen5SaveFile.parse(SyntheticGen5.save()) as Gen5SaveFile.Parsed.Ok).save, SyntheticGen5.demoGame()).gifts)
        assertNotNull(ed.gifts)
    }
}
