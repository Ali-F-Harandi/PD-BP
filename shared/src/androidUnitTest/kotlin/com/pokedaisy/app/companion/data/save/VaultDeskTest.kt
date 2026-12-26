package com.pokedaisy.app.companion.data.save

import kotlinx.datetime.LocalDate
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Several Pokémon at once between the vault and the games open beside it ([VaultDesk]), on made-up saves. */
class VaultDeskTest {
    private val today = LocalDate(2026, 12, 20)
    private val top = BoxSlot(0, 0)

    private fun fireRed() = VaultSide.of(Gen3SaveEditor(SyntheticSave.demoTrade().first), "Pokémon FireRed", "BPRE")
    private fun emerald() = VaultSide.of(Gen3SaveEditor(SyntheticSave.demoTrade().second), "Pokémon Emerald", "BPEE")
    private fun heartGold() = VaultSide.of(
        Gen4SaveEditor((Gen4SaveFile.parse(SyntheticGen4.save(national = true)) as Gen4SaveFile.Parsed.Ok).save, SyntheticGen4.demoGame()), "Pokémon HeartGold", "IPKE",
    )
    private fun desk(book: VaultBook = VaultBook()) = VaultDesk(book.encode())
    private fun VaultSide.mons() = editor.data.partyMons.size + save.pc.size

    @Test
    fun aWholePartyAndAPcMoveInOrderAndTheLastFighterStays() {
        val d = desk()
        val fr = d.open("fr", fireRed())
        val party = fr.editor.data.partyMons.map { it.mon.personality }
        val before = fr.mons()
        val moved = d.deposit(fr, party.indices.map { MonRef.Party(it) }, BoxSlot(3, 28), today)
        // Everyone but one who can battle; each refusal names its Pokémon and its reason.
        assertEquals(1, fr.editor.data.partyCount)
        assertEquals(1, moved.stayed.size)
        assertTrue(moved.stayed.single().why.isNotEmpty())
        assertEquals(before, fr.mons() + d.book.size)
        // In the order picked, from the place tapped on into the next box.
        assertEquals(MonRef.Pc(BoxSlot(3, 28)), moved.places[0])
        assertEquals(MonRef.Pc(BoxSlot(4, 0)), moved.places[2])
        val went = moved.places.map { d.book.stored((it as MonRef.Pc).at)!!.card.personality }
        assertEquals(party.filter { it != fr.editor.data.partyMons[0].mon.personality }, went)
        assertTrue(moved.items)
        assertTrue(d.changed)
        assertEquals(setOf("fr"), d.changedGames.keys)
    }

    @Test
    fun oneRefusedNeverStopsTheRest() {
        val d = desk()
        val fr = d.open("fr", fireRed())
        val em = d.open("em", emerald())
        val hg = d.open("hg", heartGold())
        val hgMon = hg.save.pc.first { it.second.heldItem == 0 }.first
        d.deposit(hg, listOf(MonRef.Pc(hgMon)), top, today)
        val frMon = fr.save.pc.map { it.first }.filter { Vault.depositBlocker(fr, MonRef.Pc(it)) == null }.take(2)
        d.deposit(fr, frMon.map { MonRef.Pc(it) }, top, today)
        assertEquals(3, d.book.size)
        val was = em.mons()
        val moved = d.withdraw(listOf(BoxSlot(0, 0), BoxSlot(0, 1), BoxSlot(0, 2)), em, BoxSlot(5, 29), null, today)
        // The HeartGold one can't go back to a GBA game.
        assertEquals(d.book.all.map { it.second.card.personality }, moved.stayed.map { it.card.personality })
        assertTrue(moved.stayed.any { it.card.personality == hgPersonality(d, moved) })
        assertEquals(was + moved.places.size, em.mons())
        assertEquals(moved.places.size, d.book.out.size)
        assertEquals("Pokémon Emerald", d.book.out.first().toTitle)
        assertEquals(setOf("fr", "em", "hg"), d.changedGames.keys)
        assertTrue(moved.places.isNotEmpty())
        assertTrue(d.alsoIn(d.book.out.first().card).single() === em)

        // All of it undone: every save as read, the vault too.
        d.undoAll()
        assertFalse(d.changed)
        assertEquals(0, d.book.size)
        assertTrue(d.changedGames.isEmpty())
        assertArrayEquals(fireRed().editor.build(), d.game("fr")!!.editor.build())
    }

    private fun hgPersonality(d: VaultDesk, moved: VaultDesk.Moved) =
        moved.stayed.first { s -> d.book.all.any { (at, _) -> d.book.mon(at)!!.generation == 4 && d.book.stored(at)!!.card === s.card } }.card.personality

    @Test
    fun fullBoxesAreWrappedRound() {
        val d = desk()
        val fr = d.open("fr", fireRed())
        val last = fr.editor.data.boxCount - 1
        val free = d.freeIn(fr, BoxSlot(last, 29))!!
        assertTrue(fr.editor.data.boxMons(free.box)[free.slot].isEmpty)
        val from = MonRef.Pc(fr.save.pc.first().first)
        val moved = d.arrange(fr, listOf(from), BoxSlot(last, 29))
        assertEquals(MonRef.Pc(BoxSlot(last, 29)), moved.places.single())
        // The last slot is taken now: on from the first box.
        assertEquals(0, d.freeIn(fr, BoxSlot(last, 29))!!.box)
    }

    @Test
    fun boxesReleasesAndPuttingBack() {
        val d = desk()
        val fr = d.open("fr", fireRed())
        val refs = fr.save.pc.map { MonRef.Pc(it.first) }.filter { Vault.depositBlocker(fr, it) == null }.take(2)
        d.deposit(fr, refs, top, today)
        val card = d.book.stored(top)!!.card
        d.arrange(listOf(BoxSlot(0, 0), BoxSlot(0, 1)), BoxSlot(2, 7))
        assertNull(d.book.stored(top))
        assertEquals(card, d.book.stored(BoxSlot(2, 7))!!.card)
        d.release(listOf(BoxSlot(2, 7)), today)
        assertTrue(d.book.out.single().released)
        assertEquals(BoxSlot(2, 7), d.putBack(d.book.out.single(), BoxSlot(2, 7), today))
        assertTrue(d.book.out.isEmpty())
        d.setBox(2, "FRIENDS", 4)
        assertEquals(VaultBook.Box("FRIENDS", 4), d.book.boxes[2])
        // Written and read back, then brought into an empty vault, twice: nothing doubles.
        val file = d.book.encode()
        val other = desk()
        assertEquals(2, other.import(file))
        assertEquals(0, other.import(file))
        assertEquals(2, other.book.size)
        val again = runCatching { other.import("hello".encodeToByteArray()) }.exceptionOrNull()
        assertNotNull(again as? SaveEditRefused)
        assertEquals(2, other.book.size)
    }

    @Test
    fun eachOnesSpeciesAsItsOwnGameNumbersIt() {
        val d = desk()
        val fr = d.open("fr", fireRed())
        val hg = d.open("hg", heartGold())
        val at = fr.save.pc.first { Vault.depositBlocker(fr, MonRef.Pc(it.first)) == null }
        d.deposit(fr, listOf(MonRef.Pc(at.first)), top, today)
        assertEquals(at.second.species to at.second.isEgg, Vault.speciesIn(d.book.mon(top)!!, fr))
        assertNull(Vault.speciesIn(d.book.mon(top)!!, hg))
    }
}
