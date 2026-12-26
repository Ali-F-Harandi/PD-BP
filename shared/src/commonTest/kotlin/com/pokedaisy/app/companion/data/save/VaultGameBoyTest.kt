package com.pokedaisy.app.companion.data.save

import com.pokedaisy.app.companion.data.save.GbTestSave.mon
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.datetime.LocalDate

/** Game Boy Pokémon in the [Vault]: home again byte for byte, within a generation, and through the Time Capsule's rules. */
class VaultGameBoyTest {
    private val today = LocalDate(2026, 12, 24)
    private val red = GbTestSave.game(GbCart.RED)
    private val yellow = GbTestSave.game(GbCart.YELLOW)
    private val gold = GbTestSave.game(GbCart.GOLD)
    private val crystal = GbTestSave.game(GbCart.CRYSTAL)

    /** Two of its own in the party, [box] in the first box, and a trainer of its own ([id]). */
    private fun side(game: GbGameData, vararg box: GbBoxMon, ready: Boolean = true, metBill: Boolean = true, id: Int = 0x1234): VaultSide {
        val d = GbTestSave.blank(game)
        val l = game.layout
        fun flag(n: Int) { d[l.events + n / 8] = (d[l.events + n / 8].toInt() or (1 shl (n % 8))).toByte() }
        d[l.playerId] = (id shr 8).toByte(); d[l.playerId + 1] = id.toByte()
        if (ready) flag(if (game.gen == 1) 0x25 else 0x1F)
        if (game.gen == 2 && !metBill) flag(0x712)
        val ed = GbTestSave.editor(game, GbTestSave.seal(d, l))
        listOf(mon(game, 1, id = id), mon(game, 4, id = id)).forEachIndexed { i, m -> ed.putIncoming(MonRef.Party(i), m) }
        box.forEachIndexed { i, m -> ed.putIncoming(MonRef.Pc(BoxSlot(0, i)), m) }
        return VaultSide.of(GbTestSave.editor(game, ed.build()), game.cart.name, "")
    }
    private fun at(slot: Int, box: Int = 0) = MonRef.Pc(BoxSlot(box, slot))
    private val VaultSide.gb get() = editor as GbSaveEditor
    private fun species(side: VaultSide, box: Int = 0) = side.editor.data.boxMons(box).filter { !it.isEmpty }.map { it.species }
    private fun refused(block: () -> Unit) = assertFailsWith<SaveEditRefused> { block() }.message!!

    @Test fun inAndHomeAgainIsTheSameSave() {
        for (game in listOf(red, yellow, gold, crystal)) {
            val side = side(game, mon(game, 16), mon(game, 64, 30, nick = "SPOONS", id = 0x7777, ot = "ANN"))
            val was = side.editor.build()
            val mon = Vault.deposit(side, at(1))
            assertEquals(listOf(16), species(side))
            assertEquals(if (game.gen == 1) 67 else 71, mon.record.size)
            // Any empty place: a box has no gaps, so it goes after the last one.
            assertEquals(BoxSlot(0, 1), Vault.withdraw(mon, side, BoxSlot(0, 7), null, today))
            assertContentEquals(was, side.editor.build(), game.cart.name)
        }
    }

    @Test fun theFileKeepsThemUnderItsOwnVersion() {
        val book = VaultBook()
        assertTrue(book.encode().decodeToString().startsWith("pokedaisy-vault\t1\t"))
        val a = Vault.deposit(side(red, mon(red, 64, 30, nick = "SPOONS")), at(0))
        val b = Vault.deposit(side(crystal, mon(crystal, 152, 9), id = 7), at(0))
        book.put(a, today); book.put(b, today)
        val bytes = book.encode()
        assertTrue(bytes.decodeToString().startsWith("pokedaisy-vault\t2\t"))
        val read = (VaultBook.parse(bytes) as VaultBook.Parsed.Ok).book
        assertContentEquals(bytes, read.encode())
        for ((slot, m) in listOf(0 to a, 1 to b)) read.mon(BoxSlot(0, slot))!!.let {
            assertContentEquals(m.record, it.record); assertEquals(m.card, it.card); assertEquals(m.source, it.source)
        }
        assertTrue(read.mon(BoxSlot(0, 0))!!.card.gameBoy)
        assertEquals("SPOONS", a.card.nickname)
        // One that went out again is still in the file.
        read.takeOut(BoxSlot(0, 0), a.source, today); read.takeOut(BoxSlot(0, 1), b.source, today)
        assertTrue(read.encode().decodeToString().startsWith("pokedaisy-vault\t2\t"))
    }

    @Test fun anotherGameOfItsGeneration() {
        val mon = Vault.deposit(side(crystal, mon(crystal, 152, 33, nick = "LEAFY").with(friendship = 200)), at(0))
        val to = side(gold, mon(gold, 16), id = 9)
        assertEquals(BoxSlot(0, 1), Vault.withdraw(mon, to, null, null, today))
        val got = to.gb.monAt(at(1))!!
        assertEquals(listOf("LEAFY", 152, 33, 70), listOf(got.nickname, got.species, got.level, got.friendship))
        assertTrue(to.gb.caughtInDex(152))
        // A trade evolution doesn't happen: it's storage.
        val kadabra = Vault.deposit(side(red, mon(red, 64, 30)), at(0))
        val y = side(yellow, id = 9)
        assertEquals(64, y.gb.monAt(MonRef.Pc(Vault.withdraw(kadabra, y, null, null, today)))!!.species)
        assertFalse(y.gb.caughtInDex(65))
        assertEquals(refused { Vault.withdraw(kadabra, y, null, null, today) }, Vault.withdrawBlocker(kadabra, y, null, today))
    }

    @Test fun theTimeCapsulesRules() {
        val old = Vault.deposit(side(red, mon(red, 64, 30).also { it.struct[7] = 0x19 }), at(0))
        val c = side(crystal, id = 9)
        val got = c.gb.monAt(MonRef.Pc(Vault.withdraw(old, c, null, null, today)))!!
        assertEquals(listOf(2, 64, 30, 0x92), listOf(got.gen, got.species, got.level, got.heldItem))
        // The same as the game's own link makes it.
        assertContentEquals(GbTrade.toGen2(GbBoxMon.read(old.record, crystal), crystal).struct.copyOf(32), got.struct.copyOf(32))

        val back = Vault.deposit(side(crystal, mon(crystal, 16, 12, nick = "WINGS")), at(0))
        val r = side(red, id = 9)
        val home = r.gb.monAt(MonRef.Pc(Vault.withdraw(back, r, null, null, today)))!!
        assertEquals(listOf<Any?>(1, 16, 12, "WINGS"), listOf(home.gen, home.species, home.level, home.nickname))
        fun no(m: GbBoxMon, metBill: Boolean = true) = assertNotNull(Vault.withdrawBlocker(Vault.deposit(side(crystal, m, metBill = metBill), at(0)), side(red, id = 9), null, today))
        assertTrue("CHIKORITA" in no(mon(crystal, 152)))
        assertTrue("CRUNCH" in no(mon(crystal, 16, moves = intArrayOf(242))))
        no(mon(crystal, 16, egg = true))
        assertTrue("CRYSTAL" in no(mon(crystal, 16), metBill = false))
        assertNotNull(Vault.withdrawBlocker(old, side(gold, metBill = false, id = 9), null, today))
        assertNotNull(Vault.withdrawBlocker(old, side(yellow, ready = false, id = 9), null, today))
        // Home, it needs none of that.
        val early = side(red, mon(red, 16), ready = false)
        assertNull(Vault.withdrawBlocker(Vault.deposit(early, at(0)), early, null, today))
    }

    @Test fun whoStays() {
        val y = side(yellow, mon(yellow, 25, ot = "ASH", id = 1))
        // Its own, which the game keeps out of the PC.
        y.gb.putIncoming(MonRef.Party(2), mon(yellow, 25))
        assertNotNull(Vault.depositBlocker(y, MonRef.Party(2)))
        assertNull(Vault.depositBlocker(y, at(0)))
        val c = side(crystal, mon(crystal, 16))
        c.gb.takeOut(MonRef.Party(0))
        assertNotNull(Vault.depositBlocker(c, MonRef.Party(0)))
        val letter = side(crystal)
        letter.gb.putIncoming(MonRef.Party(2), mon(crystal, 7, item = 0x9E).with(mail = ByteArray(GbLayout.MAIL_SIZE)))
        assertNotNull(Vault.depositBlocker(letter, MonRef.Party(2)))
    }

    @Test fun whatItHoldsGoesToTheBag() {
        val c = side(crystal, mon(crystal, 16, item = 0x92))
        val stored = Vault.deposit(c, at(0))
        assertEquals(0, GbBoxMon.read(stored.record, crystal).heldItem)
        assertEquals(1, c.gb.pockets.first { it.kind == PocketKind.ITEMS }.stacks.single { it.item == 0x92 }.quantity)
    }

    /** These games have no mark that stays through an evolution but the DVs and the trainer: PUT BACK must still find it. */
    @Test fun stillFoundOnceItHasGrown() {
        val side = side(red, mon(red, 64, 20), mon(red, 16))
        val card = Vault.deposit(side, at(0)).card
        assertFalse(Vault.isIn(card, side))
        side.gb.putIncoming(at(1), mon(red, 65, 40))
        assertTrue(Vault.isIn(card, side))
        assertTrue(Vault.isIn(card, side(crystal, mon(crystal, 64, 40))))
        assertFalse(Vault.isIn(card, side(red, mon(red, 64, 40, dvs = 0x11 to 0x11))))
        assertFalse(Vault.isIn(card, side(red, mon(red, 64, 40, id = 5))))
    }

    /** Each one that leaves closes the box up behind it: the ones picked with it must still be the ones that go. */
    @Test fun severalAtOnce() {
        val book = VaultBook()
        val desk = VaultDesk(book.encode())
        val dex = listOf(16, 19, 21, 23, 27)
        val r = desk.open("r", side(red, *dex.mapIndexed { i, s -> mon(red, s, dvs = i to i) }.toTypedArray()))
        val moved = desk.deposit(r, listOf(at(0), at(2), at(3), MonRef.Party(0)), BoxSlot(0, 0), today)
        assertTrue(moved.stayed.isEmpty())
        assertEquals(listOf(16, 21, 23, 1), moved.places.map { desk.book.stored((it as MonRef.Pc).at)!!.card.national })
        assertEquals(listOf(19, 27), species(r))
        val y = desk.open("y", side(yellow, mon(yellow, 129), id = 9))
        val out = desk.withdraw(moved.places.map { (it as MonRef.Pc).at }, y, BoxSlot(0, 12), null, today)
        assertEquals(listOf(129, 16, 21, 23, 1), species(y))
        assertEquals(listOf(1, 2, 3, 4), out.places.map { (it as MonRef.Pc).at.slot })
        // Within the game: the two first to the end, and where it says they are now is where they are.
        val there = desk.arrange(y, listOf(at(0), at(1)), BoxSlot(0, 15))
        assertEquals(listOf(21, 23, 1, 129, 16), species(y))
        assertEquals(listOf(129, 16), there.places.map { y.editor.monAt(it)!!.species })
    }

    @Test fun aFullBoxGoesOnInTheNext() {
        val to = side(gold, *Array(19) { mon(gold, 16, dvs = it to 1) }, id = 9)
        val desk = VaultDesk(VaultBook().also { b -> repeat(3) { b.put(Vault.deposit(side(crystal, mon(crystal, 19, dvs = it to 2)), at(0)), today) } }.encode())
        desk.open("g", to)
        val out = desk.withdraw(List(3) { BoxSlot(0, it) }, to, BoxSlot(0, 0), null, today)
        assertEquals(listOf(BoxSlot(0, 19), BoxSlot(1, 0), BoxSlot(1, 1)), out.places.map { (it as MonRef.Pc).at })
    }
}
