package com.pokedaisy.app.companion.data.save

import com.pokedaisy.app.companion.data.save.GbTestSave.mon
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The Game Boy saves' editor over carts and saves made in code ([GbTestSave]): the file's checksums and copies, and every edit's rules. */
class GbSaveTest {
    private val carts = listOf(GbCart.RED, GbCart.YELLOW, GbCart.GOLD, GbCart.CRYSTAL)
    private val games = carts.associateWith { GbTestSave.game(it) }
    private fun pc(box: Int, slot: Int) = MonRef.Pc(BoxSlot(box, slot))
    private fun GbSaveEditor.names(at: List<GbBoxMon>) = at.filter { !it.isEmpty }.map { it.species }
    private fun GbSaveEditor.party() = data.partyMons.map { it.mon.species }
    private fun GbSaveEditor.box(b: Int) = names(data.boxMons(b))

    /** An editor whose party is [party] and box 1 [box]. */
    private fun with(cart: GbCart, party: List<Int>, box: List<Int> = emptyList(), box3: List<Int> = emptyList()): GbSaveEditor {
        val g = games.getValue(cart)
        val ed = GbTestSave.editor(g)
        party.forEach { ed.putIncoming(MonRef.Party(6), mon(g, it)) }
        box.forEach { ed.putIncoming(pc(0, 19), mon(g, it)) }
        box3.forEach { ed.putIncoming(pc(2, 19), mon(g, it)) }
        return GbTestSave.editor(g, ed.build())
    }

    /** Each checksum the games check, worked out here from the bytes alone. */
    private fun assertSealed(b: ByteArray, l: GbLayout) {
        fun sum(from: Int, n: Int) = (from until from + n).sumOf { b[it].toInt() and 0xFF }
        fun u8(o: Int) = b[o].toInt() and 0xFF
        if (l.gen == 1) {
            assertEquals(sum(0x2598, 0xF8B).inv() and 0xFF, u8(0x3523))
            if (u8(0x284C) and 0x80 != 0) for (bank in listOf(0x4000, 0x6000)) {
                assertEquals(sum(bank, 6 * 0x462).inv() and 0xFF, u8(bank + 0x1A4C))
                for (i in 0 until 6) assertEquals(sum(bank + i * 0x462, 0x462).inv() and 0xFF, u8(bank + 0x1A4D + i))
            }
        } else {
            val n = if (l == GbLayout.CRYSTAL) 0xB7A else 0xD60
            val at = if (l == GbLayout.CRYSTAL) 0x2D0D else 0x2D69
            val at2 = if (l == GbLayout.CRYSTAL) 0x1F0D else 0x7E6D
            assertEquals(sum(0x2009, n) and 0xFFFF, u8(at) or (u8(at + 1) shl 8))
            assertEquals(u8(at), u8(at2)); assertEquals(u8(at + 1), u8(at2 + 1))
            assertEquals(l.backup.sumOf { sum(it[1], it[2]) } and 0xFFFF, u8(at2) or (u8(at2 + 1) shl 8))
            // The box the PC is on: the same in the banks and in the copy it's kept open in.
            val box = l.box(u8(l.curBoxNumber))
            assertContentEquals(b.copyOfRange(box, box + 0x44E), b.copyOfRange(l.curBox, l.curBox + 0x44E))
        }
    }

    @Test
    fun aSaveIsReadCheckedAndWrittenBackTheSame() {
        for ((cart, g) in games) {
            val bytes = GbTestSave.blank(g) + byteArrayOf(1, 2, 3)   // an emulator's clock behind it
            val ed = GbTestSave.editor(g, bytes)
            assertContentEquals(bytes, ed.build(), cart.name)
            assertFalse(ed.changed)
            assertEquals("RED", ed.data.trainerName)
            assertEquals(0x1234, ed.data.trainerId)
            ed.setMoney(123_456)
            assertEquals(123_456, ed.money)
            val out = ed.build()
            assertContentEquals(byteArrayOf(1, 2, 3), out.copyOfRange(0x8000, 0x8003))
            assertSealed(out, cart.layout)
            assertEquals(123_456, GbTestSave.editor(g, out).money)
        }
    }

    @Test
    fun aBrokenSaveIsRefusedAndGen2FallsBackToItsSecondCopy() {
        for ((cart, g) in games) {
            val l = cart.layout
            val bytes = GbTestSave.blank(g)
            assertIs<GbSaveFile.Parsed.Failed>(GbSaveFile.parse(ByteArray(0x8000) { -1 }, l))
            assertIs<GbSaveFile.Parsed.Failed>(GbSaveFile.parse(ByteArray(0x8000), l))
            assertIs<GbSaveFile.Parsed.Failed>(GbSaveFile.parse(ByteArray(0x2000), l))
            val broken = bytes.copyOf().also { it[l.money] = 1 }
            if (l.gen == 1) assertIs<GbSaveFile.Parsed.Failed>(GbSaveFile.parse(broken, l))
            else {
                val ed = GbTestSave.editor(g, broken)
                assertEquals(0, ed.money)
                ed.setMoney(7)
                assertSealed(ed.build(), l)
                val both = broken.copyOf().also { it[l.backupChecksum] = 1 }
                assertIs<GbSaveFile.Parsed.Failed>(GbSaveFile.parse(both, l))
            }
            // A party list that doesn't end is no save of this game.
            val list = GbTestSave.seal(bytes.copyOf().also { it[l.party + 1] = 5 }, l)
            assertIs<GbSaveFile.Parsed.Failed>(GbSaveFile.parse(list, l))
        }
    }

    @Test
    fun thePcKeepsNoGaps() {
        for (cart in carts) {
            val ed = with(cart, listOf(4, 5, 6), listOf(10, 11, 12), listOf(20))
            assertEquals(listOf(4, 5, 6), ed.party())
            assertEquals(listOf(10, 11, 12), ed.box(0))
            assertEquals(listOf(20), ed.box(2))
            // Into an empty place far down another box: it goes last, and its old box closes up.
            assertEquals(pc(2, 1), ed.landing(pc(0, 0), pc(2, 15)))
            ed.move(pc(0, 0), pc(2, 15))
            assertEquals(listOf(11, 12), ed.box(0))
            assertEquals(listOf(20, 10), ed.box(2))
            // Down its own box: last there.
            assertEquals(pc(0, 1), ed.landing(pc(0, 0), pc(0, 9)))
            ed.move(pc(0, 0), pc(0, 9))
            assertEquals(listOf(12, 11), ed.box(0))
            // Onto another: the two trade places.
            ed.move(pc(0, 0), pc(2, 1))
            assertEquals(listOf(10, 11), ed.box(0))
            assertEquals(listOf(20, 12), ed.box(2))
            // Party to PC and back.
            ed.move(MonRef.Party(0), pc(0, 5))
            assertEquals(listOf(5, 6), ed.party())
            assertEquals(listOf(10, 11, 4), ed.box(0))
            ed.move(pc(0, 1), MonRef.Party(5))
            assertEquals(listOf(5, 6, 11), ed.party())
            ed.move(pc(0, 0), MonRef.Party(1))
            assertEquals(listOf(5, 10, 11), ed.party())
            assertEquals(listOf(6, 4), ed.box(0))
            ed.release(BoxSlot(0, 0))
            assertEquals(listOf(4), ed.box(0))
            val out = ed.build()
            assertSealed(out, cart.layout)
            val again = GbTestSave.editor(ed.game, out)
            assertEquals(listOf(5, 10, 11), again.party())
            assertEquals(listOf(4), again.box(0))
            assertEquals(listOf(20, 12), again.box(2))
            for (p in again.data.partyMons) assertContentEquals(again.game.stats(p.mon, p.level), p.stats)
        }
    }

    @Test
    fun theLastFighterStaysAndAFullBoxTakesNoMore() {
        for (cart in carts) {
            val ed = with(cart, listOf(4), (1..20).toList())
            assertFailsWith<SaveEditRefused> { ed.move(MonRef.Party(0), pc(1, 0)) }
            assertEquals(BoxSlot(1, 0), ed.freePlaces(1).single())
            assertEquals(20, ed.box(0).size)
            // Swapped for one that can battle it may go.
            ed.move(MonRef.Party(0), pc(0, 3))
            assertEquals(listOf(4), ed.box(0).drop(3).take(1))
        }
    }

    @Test
    fun yellowsOwnPikachuStays() {
        val g = games.getValue(GbCart.YELLOW)
        val ed = with(GbCart.YELLOW, listOf(25, 4))
        assertFailsWith<SaveEditRefused> { ed.move(MonRef.Party(0), pc(0, 0)) }
        ed.move(MonRef.Party(0), MonRef.Party(1))
        // Somebody else's goes anywhere, and Red's own does.
        ed.putIncoming(MonRef.Party(6), mon(g, 25, ot = "BLUE", id = 77))
        ed.move(MonRef.Party(2), pc(0, 0))
        assertEquals(listOf(25), ed.box(0))
        with(GbCart.RED, listOf(25, 4)).move(MonRef.Party(0), pc(0, 0))
    }

    @Test
    fun aRecordsNumbersFollowEachOther() {
        for (cart in carts) {
            val g = games.getValue(cart)
            val ed = with(cart, listOf(5, 6), listOf(7))
            for (at in listOf(MonRef.Party(0), pc(0, 0))) {
                assertEquals(20, ed.levelAsRead(at))
                ed.setLevel(at, 50)
                ed.setIvs(at, intArrayOf(0, 15, 14, 13, 12, 12))
                ed.setEvs(at, intArrayOf(65535, 0, 100, 25600, 1, 1))
                assertEquals(20, ed.levelAsRead(at), "the level it had, whatever its DVs are now")
                val m = ed.monAt(at)!!
                assertEquals(50, m.level)
                assertContentEquals(intArrayOf(8 * 1 + 4 * 0 + 2 * 1 + 0, 15, 14, 13, 12, 12), m.ivs)
                assertContentEquals(intArrayOf(65535, 0, 100, 25600, 1, 1), m.evs)
                // ((45 + 10) * 2 + 63) * 50 / 100 + 60, ((49 + 15) * 2) / 2 + 5, ((49 + 14) * 2 + 2) / 2 + 5, ((45 + 13) * 2 + 40) / 2 + 5.
                assertEquals(listOf(146, 69, 69, 83), g.stats(m, 50).take(4))
                assertContentEquals(g.stats(m, 50), m.partyStats)
                assertFailsWith<IllegalArgumentException> { ed.setLevel(at, 19) }
                assertFailsWith<IllegalArgumentException> { ed.setIvs(at, IntArray(6) { 16 }) }
                ed.setMoves(at, listOf(33, 45, if (cart.layout.gen == 1) 14 else 0xAE))
                if (cart.layout.gen == 1) assertTrue(5 in ed.learnable(at)) // TM01
                else assertFalse(5 in ed.learnable(at))
            }
        }
    }

    @Test
    fun gen2sDvsDecideWhatASwitchShows() {
        for (cart in listOf(GbCart.GOLD, GbCart.CRYSTAL)) {
            val g = games.getValue(cart)
            val ed = with(cart, listOf(5, 201))
            val at = MonRef.Party(0)
            ed.reroll(at, shiny = true)
            assertTrue(ed.monAt(at)!!.isShiny)
            assertEquals(Gen3Gender.MALE, ed.monAt(at)!!.gender)
            ed.reroll(at, gender = Gen3Gender.FEMALE)
            assertTrue(ed.monAt(at)!!.let { it.isShiny && it.gender == Gen3Gender.FEMALE })
            ed.reroll(at, shiny = false)
            assertFalse(ed.monAt(at)!!.isShiny)
            // Unown stays the letter it is.
            val u = MonRef.Party(1)
            val letter = ed.monAt(u)!!.unownLetter
            assertFailsWith<SaveEditRefused> { ed.setIvs(u, IntArray(6)) }
            runCatching { ed.reroll(u, shiny = true) }
            assertEquals(letter, ed.monAt(u)!!.unownLetter)
            assertEquals(201, g.unown)
        }
    }

    @Test
    fun eggsAndLettersKeepTheirPlaces() {
        val g = games.getValue(GbCart.CRYSTAL)
        val ed = with(GbCart.CRYSTAL, listOf(5))
        ed.putIncoming(MonRef.Party(6), mon(g, 6, egg = true))
        val letter = ByteArray(GbLayout.MAIL_SIZE) { 7 }
        ed.putIncoming(MonRef.Party(6), mon(g, 7, item = 0x9E).with(mail = letter))
        assertTrue(ed.monAt(MonRef.Party(1))!!.isEgg)
        assertEquals(0, ed.monAt(MonRef.Party(1))!!.hp)
        assertFailsWith<SaveEditRefused> { ed.move(MonRef.Party(2), pc(0, 0)) }
        assertFailsWith<SaveEditRefused> { ed.setHeldItem(MonRef.Party(2), 0) }
        ed.move(MonRef.Party(1), pc(0, 0))
        assertTrue(ed.monAt(pc(0, 0))!!.isEgg)
        // The letter moved up with its holder.
        assertContentEquals(letter, ed.monAt(MonRef.Party(1))!!.mail)
        ed.move(MonRef.Party(1), MonRef.Party(0))
        val out = ed.build()
        assertContentEquals(letter, out.copyOfRange(0x600, 0x62F))
        assertContentEquals(letter, out.copyOfRange(0x71A, 0x749))
        assertFailsWith<SaveEditRefused> { ed.release(BoxSlot(0, 0)) }
    }

    @Test
    fun theBagTakesWhatTheGameWould() {
        val ed = with(GbCart.GOLD, listOf(5))
        ed.addItem(PocketKind.BALLS, 5, 10)
        ed.addItem(PocketKind.ITEMS, 9, 1)
        ed.addItem(PocketKind.TMHM, 0xBF, 2)
        assertEquals(0xDF, ed.tmMove(0xBF))
        assertFailsWith<IllegalArgumentException> { ed.addItem(PocketKind.ITEMS, 0x19, 1) }   // an unused item
        assertFailsWith<IllegalArgumentException> { ed.addItem(PocketKind.TMHM, 0xF3, 1) }    // an HM
        ed.setHeldItem(MonRef.Party(0), 9)
        assertEquals(emptyList(), ed.pocket(PocketKind.ITEMS)!!.stacks)
        ed.setHeldItem(MonRef.Party(0), 5)
        assertEquals(listOf(ItemStack(9, 1)), ed.pocket(PocketKind.ITEMS)!!.stacks)
        assertEquals(listOf(ItemStack(5, 9)), ed.pocket(PocketKind.BALLS)!!.stacks)
        ed.setQuantity(PocketKind.BALLS, 0, 0)
        assertEquals(ItemStack(0xBF, 2), ed.pocket(PocketKind.TMHM)!!.stacks.single())

        val red = with(GbCart.RED, listOf(5))
        red.addItem(PocketKind.ITEMS, 0x14, 99)
        red.addItem(PocketKind.ITEMS, 0xC9, 1)
        assertEquals(5, red.tmMove(0xC9))
        assertFailsWith<IllegalArgumentException> { red.addItem(PocketKind.ITEMS, 0x05, 1) }   // the TOWN MAP
        assertFailsWith<IllegalArgumentException> { red.setQuantity(PocketKind.ITEMS, 0, 100) }
        assertFalse(red.canEditItems)
        assertEquals(listOf(ItemStack(0x14, 99), ItemStack(0xC9, 1)), GbTestSave.editor(red.game, red.build()).pockets.single().stacks)
    }

    @Test
    fun theDexAndNames() {
        for (cart in carts) {
            val ed = with(cart, listOf(5, 6), listOf(7))
            assertEquals(0, ed.dex.caught)
            ed.registerOwned()
            assertEquals(3, ed.dex.caught)
            assertEquals(3, ed.dex.seen)
            ed.markAllDex(caught = false)
            assertEquals(ed.game.speciesCount, ed.dex.seen)
            assertEquals(3, ed.dex.caught)
            ed.setNickname(MonRef.Party(0), "Ab-Cd!")
            assertEquals("Ab-Cd!", GbTestSave.editor(ed.game, ed.build()).monAt(MonRef.Party(0))!!.nickname)
            assertNull(ed.game.names.encode("ELEVENCHARS"))
            if (cart.layout.gen == 1) assertFailsWith<IllegalArgumentException> { ed.renameBox(0, "X") }
            else {
                ed.renameBox(3, "Mine 4")
                assertEquals("Mine 4", ed.data.boxName(3))
                assertFalse(ed.canWrite("4"))
            }
        }
    }

    @Test
    fun aSnapshotPutsEverythingBack() {
        for (cart in carts) {
            val ed = with(cart, listOf(5, 6), listOf(7))
            val before = ed.snapshot()
            ed.move(MonRef.Party(0), pc(4, 0))
            assertTrue(ed.changed)
            ed.restore(before)
            assertFalse(ed.changed)
        }
    }
}
