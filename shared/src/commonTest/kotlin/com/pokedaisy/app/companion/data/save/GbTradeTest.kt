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

/** Trades between made-up Game Boy saves ([GbTestSave]): the cable club's rules, the Time Capsule's, and what arrives. */
class GbTradeTest {
    private val red = GbTestSave.game(GbCart.RED)
    private val yellow = GbTestSave.game(GbCart.YELLOW)
    private val gold = GbTestSave.game(GbCart.GOLD)
    private val crystal = GbTestSave.game(GbCart.CRYSTAL)

    private fun flag(d: ByteArray, off: Int, n: Int, on: Boolean = true) {
        val o = off + n / 8
        d[o] = (if (on) d[o].toInt() or (1 shl (n % 8)) else d[o].toInt() and (1 shl (n % 8)).inv()).toByte()
    }

    /** A save that can trade (and, on Gen 2, whose Time Capsule is open), with two Pokémon of its own in the party. */
    private fun side(game: GbGameData, ready: Boolean = true, metBill: Boolean = true, today: Boolean = false, vararg party: GbBoxMon): TradeSide {
        val d = GbTestSave.blank(game)
        val l = game.layout
        if (ready) flag(d, l.events, if (game.gen == 1) 0x25 else 0x1F)
        if (game.gen == 2 && !metBill) flag(d, l.events, 0x712)
        if (today) flag(d, l.dailyFlags, 3)
        val ed = GbTestSave.editor(game, GbTestSave.seal(d, l))
        (listOf(mon(game, 1), mon(game, 4)) + party).forEach { ed.putIncoming(MonRef.Party(ed.data.partyCount), it) }
        return TradeSide(game.cart.name, GbTestSave.editor(game, ed.build()), game.cart.code)
    }

    private fun TradeSide.at(i: Int) = (editor as GbSaveEditor).monAt(MonRef.Party(i))!!
    private val TradeSide.count get() = editor.data.partyCount
    private fun refused(block: () -> Unit) = assertFailsWith<TradeRefused> { block() }.message

    @Test fun gamesLinkOnceTheirStoryAllowsIt() {
        assertNotNull(GbTrade.linkBlocker(side(red, ready = false), side(yellow)))
        assertNotNull(GbTrade.linkBlocker(side(gold), side(crystal, ready = false)))
        assertNull(GbTrade.linkBlocker(side(red), side(yellow)))
        // Before BILL, two Gen 2 games trade; the Time Capsule waits for him and for the next day.
        assertNull(GbTrade.linkBlocker(side(gold, metBill = false), side(crystal)))
        assertNotNull(GbTrade.linkBlocker(side(gold, metBill = false), side(red)))
        assertNotNull(GbTrade.linkBlocker(side(red), side(crystal, today = true)))
        assertNull(GbTrade.linkBlocker(side(red), side(crystal)))
        assertEquals(GbTrade, side(red).rules)
    }

    @Test fun sameGenerationKeepsTheRecord() {
        val a = side(crystal, party = arrayOf(mon(crystal, 152, 33, item = 0x92, nick = "LEAFY", id = 0x7777, ot = "ANN")))
        val b = side(gold)
        val before = a.at(2)
        GbTrade.send(a, MonRef.Party(2), b, MonRef.Party(5))
        assertEquals(2, a.count)
        assertEquals(3, b.count)
        val got = b.at(2)
        assertEquals(listOf(152, 33, 0x92, 70), listOf(got.species, got.level, got.heldItem, got.friendship))
        assertEquals("LEAFY", got.nickname)
        assertEquals("ANN", got.otName)
        assertContentEquals(before.struct.copyOf().also { it[27] = 70 }, got.struct)
        assertTrue((b.editor as GbSaveEditor).caughtInDex(152))
        // Both files read back as they are.
        assertEquals("LEAFY", GbTestSave.editor(gold, b.editor.build()).monAt(MonRef.Party(2))!!.nickname)
        assertEquals(2, GbTestSave.editor(crystal, a.editor.build()).data.partyCount)
    }

    @Test fun tradeEvolutions() {
        // Gen 1: every one; renamed as it wasn't nicknamed, the nicknamed one keeps its name.
        val a = side(red, party = arrayOf(mon(red, 64, 30), mon(red, 64, 30, nick = "SPOONS")))
        val b = side(yellow)
        assertEquals(65, GbTrade.evolution(a.at(2), b)!!.into)
        GbTrade.send(a, MonRef.Party(2), b, MonRef.Party(2))
        GbTrade.send(a, MonRef.Party(2), b, MonRef.Party(3), evolve = false)
        assertEquals(65, b.at(2).species)
        assertEquals("ALAKAZAM", b.at(2).nickname)
        assertEquals(b.at(2).partyStats[0], b.at(2).hp)
        assertEquals(64, b.at(3).species)
        assertEquals("SPOONS", b.at(3).nickname)
        val dex = b.editor as GbSaveEditor
        assertTrue(dex.caughtInDex(64) && dex.caughtInDex(65))
        // Gen 2: the one that needs an item uses it up; an Everstone stops any.
        val g = side(gold, party = arrayOf(mon(gold, 95, 30, item = 0x8F), mon(gold, 95, 30), mon(gold, 64, 30, item = GbGameData.EVERSTONE)))
        val c = side(crystal)
        assertNull(GbTrade.evolution(g.at(3), c))
        assertNull(GbTrade.evolution(g.at(4), c))
        GbTrade.send(g, MonRef.Party(2), c, MonRef.Party(2))
        assertEquals(208 to 0, c.at(2).species to c.at(2).heldItem)
    }

    @Test fun theTimeCapsuleForwards() {
        val a = side(red, party = arrayOf(mon(red, 64, 30)))
        // An evolution that needs no item happens there too.
        val b = side(crystal)
        val src = a.at(2)
        src.struct[7] = 0x19   // its catch rate: the item LEFTOVERS in Gen 2
        val got = GbTrade.toGen2(src, crystal)
        assertEquals(listOf(64, 30, 0x92, 70, 0), listOf(got.species, got.level, got.heldItem, got.friendship, got.pokerus))
        assertContentEquals(src.moves, got.moves)
        assertContentEquals(src.ivs, got.ivs)
        assertEquals(src.partyStats.take(4), got.partyStats.take(4))
        assertEquals(crystal.stats(64, 30, got.ivs, got.evs, 0).drop(4), got.partyStats.drop(4))
        assertEquals(0, GbTrade.toGen2(src.also { it.struct[7] = 0 }, crystal).heldItem)
        assertEquals(0x60, GbTrade.toGen2(src.also { it.struct[7] = 0x60 }, crystal).heldItem)
        GbTrade.send(a, MonRef.Party(2), b, MonRef.Pc(BoxSlot(3, 9)))
        assertEquals(65, (b.editor as GbSaveEditor).monAt(MonRef.Pc(BoxSlot(3, 0)))!!.species)
        assertFalse(GbTestSave.editor(crystal, b.editor.build()).monAt(MonRef.Pc(BoxSlot(3, 0)))!!.isBadEgg)
    }

    @Test fun theTimeCapsuleBack() {
        val a = side(crystal, party = arrayOf(
            mon(crystal, 81, 25, item = 0x52), mon(crystal, 152, 25), mon(crystal, 4, 25, moves = intArrayOf(33, 200)), mon(crystal, 7, 25, item = 0x9E),
        ))
        val b = side(red)
        assertNotNull(GbTrade.blocker(a.at(3), a, b))
        assertNotNull(GbTrade.blocker(a.at(4), a, b))
        assertNotNull(GbTrade.blocker(a.at(5), a, b))
        assertNotNull(GbTrade.blocker(mon(crystal, 25, 5, egg = true), a, b))
        assertNull(GbTrade.blocker(a.at(2), a, b))
        GbTrade.send(a, MonRef.Party(2), b, MonRef.Party(2))
        val got = b.at(2)
        assertEquals(listOf(81, 25, 0x52), listOf(got.species, got.level, got.catchRate))
        assertEquals(0x17, got.struct[5].toInt())   // no STEEL in Gen 1
        assertEquals(red.stats(81, 25, got.ivs, got.evs, 0)[4], got.partyStats[4])
        assertEquals("MAGNEMITE", got.nickname)
        val back = GbTestSave.editor(red, b.editor.build())
        assertEquals(81, back.monAt(MonRef.Party(2))!!.species)
        assertFalse(back.monAt(MonRef.Party(2))!!.isBadEgg)
    }

    @Test fun mailGoesWithItsPokemonIntoThePartyOnly() {
        val letter = ByteArray(GbLayout.MAIL_SIZE) { (it + 1).toByte() }
        val a = side(crystal, party = arrayOf(mon(crystal, 7, 25, item = 0x9E).with(mail = letter), mon(crystal, 16)))
        val b = side(gold)
        assertNotNull(refused { GbTrade.send(a, MonRef.Party(2), b, MonRef.Pc(BoxSlot(0, 0))) })
        GbTrade.send(a, MonRef.Party(2), b, MonRef.Party(2))
        assertContentEquals(letter, GbTestSave.editor(gold, b.editor.build()).monAt(MonRef.Party(2))!!.mail)
        assertNull(GbTestSave.editor(crystal, a.editor.build()).monAt(MonRef.Party(2))!!.mail)
    }

    @Test fun whoCantLeave() {
        val y = side(yellow, party = arrayOf(mon(yellow, 25), mon(yellow, 25, ot = "ASH", id = 1)))
        val r = side(red)
        assertNotNull(refused { GbTrade.send(y, MonRef.Party(2), r, MonRef.Party(2)) })
        GbTrade.send(y, MonRef.Party(3), r, MonRef.Party(2))   // someone else's goes
        GbTrade.send(r, MonRef.Party(0), y, MonRef.Party(3))
        GbTrade.send(r, MonRef.Party(0), y, MonRef.Party(4))
        val before = r.editor.build()
        assertNotNull(refused { GbTrade.send(r, MonRef.Party(0), y, MonRef.Party(5)) })
        assertContentEquals(before, r.editor.build())
        assertNotNull(refused { GbTrade.send(r, MonRef.Party(0), y, MonRef.Party(0)) })
    }

    @Test fun swapsBothWays() {
        val a = side(gold, party = arrayOf(mon(gold, 143, 40)))
        val b = side(red, party = arrayOf(mon(red, 131, 35)))
        GbTrade.swap(a, MonRef.Party(2), b, MonRef.Party(2))
        assertEquals(131 to 143, a.at(2).species to b.at(2).species)
        assertEquals(3 to 3, a.count to b.count)
    }

    @Test fun tradeAndBackReturnsToItsPlace() {
        val a = side(red, party = arrayOf(mon(red, 64, 30), mon(red, 7)))
        val ed = a.editor as GbSaveEditor
        listOf(16, 64, 19).forEach { ed.putIncoming(MonRef.Pc(BoxSlot(0, ed.data.boxCountOf(0))), mon(red, it, 12)) }
        val b = side(crystal)
        TradeBack.run(a, MonRef.Party(2), b)
        assertEquals(listOf(1, 4, 65, 7), a.editor.data.partyMons.map { it.mon.species })
        TradeBack.run(a, MonRef.Pc(BoxSlot(0, 1)), b)
        assertEquals(listOf(16, 65, 19), (0 until 3).map { ed.data.mon(BoxSlot(0, it)).species })
        assertEquals(0, (0 until b.editor.data.boxCount).sumOf { (b.editor as GbSaveEditor).data.boxCountOf(it) })
        assertTrue((0 until 3).none { GbTestSave.editor(red, ed.build()).data.mon(BoxSlot(0, it)).isBadEgg })
    }

    @Test fun missingFindsThem() {
        val r = side(red, party = arrayOf(mon(red, 64, 30)))
        val c = side(crystal, party = arrayOf(mon(crystal, 7, 11), mon(crystal, 152, 9)))
        (r.editor as GbSaveEditor).registerOwned()
        val list = MissingDex.find(r, listOf(c))
        assertEquals(148, list.size)
        assertEquals(MissingDex.Way.TRADE, list.single { it.species == 7 }.best!!.way)
        assertTrue(list.single { it.species == 7 }.best!!.reachable)
        assertEquals(MissingDex.Way.TRADE_BACK, list.single { it.species == 65 }.best!!.way)
        assertEquals("SQUIRTLE", MissingDex.speciesName(r.editor, 7))
    }

    /** A Pokémon that came through the Time Capsule in the game itself has no level in Gen 1's box byte: the PC gives it one. */
    @Test fun depositsKeepTheLevel() {
        val a = side(red, party = arrayOf(mon(red, 64, 30).also { it.struct[3] = 0 }))
        a.editor.move(MonRef.Party(2), MonRef.Pc(BoxSlot(0, 0)))
        val again = GbTestSave.editor(red, a.editor.build())
        assertEquals(30, again.data.mon(BoxSlot(0, 0)).struct[3].toInt())
        assertFalse(again.data.mon(BoxSlot(0, 0)).isBadEgg)
    }
}
