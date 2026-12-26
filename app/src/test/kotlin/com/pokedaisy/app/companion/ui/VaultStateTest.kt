package com.pokedaisy.app.companion.ui

import com.pokedaisy.app.companion.data.save.BoxSlot
import com.pokedaisy.app.companion.data.save.Gen3SaveEditor
import com.pokedaisy.app.companion.data.save.MonRef
import com.pokedaisy.app.companion.data.save.SyntheticSave
import com.pokedaisy.app.companion.data.save.Vault
import com.pokedaisy.app.companion.data.save.VaultBook
import com.pokedaisy.app.companion.data.save.VaultDesk
import com.pokedaisy.app.companion.data.save.VaultSide
import kotlinx.datetime.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The Vault's page as it's used ([VaultState]): taps, picks on one side at a time, what's said after a move, and BACK. */
class VaultStateTest {
    private fun fireRed() = VaultSide.of(Gen3SaveEditor(SyntheticSave.demoTrade().first), "Pokémon FireRed", "BPRE")
    private fun emerald() = VaultSide.of(Gen3SaveEditor(SyntheticSave.demoTrade().second), "Pokémon Emerald", "BPEE")
    private fun state() = VaultState(VaultDesk(VaultBook().encode())).apply {
        today = { LocalDate(2026, 12, 20) }
        show("fr", fireRed())
    }
    /** FireRed's first box Pokémon that may leave. */
    private fun VaultState.leaver() = MonRef.Pc(game!!.save.pc.map { it.first }.first { Vault.depositBlocker(game!!, MonRef.Pc(it)) == null })

    @Test
    fun aTapPicksOneAndAnEmptySlotTakesIt() {
        val s = state()
        val at = s.leaver()
        s.tapGame(at)
        assertEquals(listOf<MonRef>(at), s.picksGame.toList())
        s.tapGame(at)
        assertTrue(s.picksGame.isEmpty())
        s.tapGame(at)
        s.tapVault(BoxSlot(0, 12))
        assertNotNull(s.book.stored(BoxSlot(0, 12)))
        assertTrue(s.picksGame.isEmpty() && s.changed)
        assertNotNull(s.notice)
        // And moved about inside the Vault the same way.
        s.tapVault(BoxSlot(0, 12))
        assertEquals(listOf(BoxSlot(0, 12)), s.picksVault.toList())
        s.tapVault(BoxSlot(0, 3))
        assertNull(s.book.stored(BoxSlot(0, 12)))
        assertNotNull(s.book.stored(BoxSlot(0, 3)))
    }

    @Test
    fun picksAreOnOneSideOnly() {
        val s = state()
        s.tapGame(s.leaver())
        s.deposit()
        s.tapGame(s.leaver())
        s.tapVault(BoxSlot(0, 0))
        assertTrue(s.picksGame.isEmpty())
        assertEquals(1, s.picksVault.size)
        // One at a time until PICK SEVERAL.
        s.tapGame(MonRef.Party(0)); s.tapGame(MonRef.Party(1))
        assertEquals(1, s.picksGame.size)
        s.several = true
        s.tapGame(MonRef.Party(0))
        assertEquals(2, s.picksGame.size)
    }

    @Test
    fun allPicksTheBoxAndThenNoneOfIt() {
        val s = state()
        s.boxGame = s.leaver().at.box
        s.several = true
        s.wholeBox(vault = false)
        val n = s.picksGame.size
        assertTrue(n > 1)
        s.wholeBox(vault = false)
        assertTrue(s.picksGame.isEmpty())
        s.wholeBox(vault = false)
        s.deposit()
        assertEquals(n, s.book.size + ((s.over as? VaultState.Over.Stayed)?.left?.size ?: 0))
    }

    @Test
    fun backClosesWhatIsOpenFirstAndAsksAboutChanges() {
        val s = state()
        var left = false
        val back = { s.back { left = true } }
        s.over = VaultState.Over.More
        back(); assertNull(s.over)
        s.tapGame(s.leaver())
        back(); assertTrue(s.picksGame.isEmpty())
        s.tapGame(s.leaver()); s.deposit()
        back(); assertEquals(VaultState.Over.Discard, s.over); assertFalse(left)
        back(); s.undoAll()
        back(); assertTrue(left)
    }

    @Test
    fun aGameLeftAndComeBackToKeepsItsChanges() {
        val s = state()
        s.tapGame(s.leaver()); s.deposit()
        s.show("em", emerald())
        assertEquals("Pokémon Emerald", s.game!!.title)
        s.tapVault(BoxSlot(0, 0)); s.withdraw()
        assertEquals(0, s.book.size)
        // A fresh read of FireRed is ignored: the one with its changes comes back.
        s.show("fr", fireRed())
        assertTrue(s.game!!.editor.changed)
        assertEquals(setOf("fr", "em"), s.desk.changedGames.keys)
        val out = s.book.out.single()
        assertEquals(listOf("Pokémon Emerald"), s.apply { saves = mapOf("fr" to fireRed(), "em" to emerald()) }.savesWith(out.card))
    }

    @Test
    fun oneThatCantCrossSaysWhyWhereverItsTapped() {
        val s = state()
        s.show("em", emerald())
        // Not an event's, so no game takes it by trade (the Vault still keeps it).
        s.tapGame(MonRef.Pc(s.game!!.save.pc.first { it.second.species == 151 }.first)); s.deposit()
        s.show("fr", fireRed())
        s.tapGame(MonRef.Party(0)); s.deposit()
        s.tapVault(BoxSlot(0, 0))
        val why = s.blocker
        assertNotNull(why)
        // On an empty party slot too, where it would otherwise say they go into the PC.
        s.tapGame(MonRef.Party(s.game!!.editor.data.partyMons.size))
        assertEquals(why, s.notice)
    }

    @Test
    fun whatItHeldIsSaidForOneAndForSeveral() {
        val s = state()
        val g = s.game!!
        val all = g.save.pc.map { MonRef.Pc(it.first) } + g.editor.data.partyMons.indices.map { MonRef.Party(it) }
        val (held, bare) = all.filter { Vault.depositBlocker(g, it) == null }.partition { g.editor.monAt(it)!!.heldItem != 0 }
        s.several = true
        s.tapGame(held.first()); s.deposit()
        assertTrue(s.notice, s.notice!!.endsWith("What it held is back in the bag"))
        s.undoAll()
        s.several = true
        s.tapGame(held.first()); s.tapGame(bare.first()); s.deposit()
        assertTrue(s.notice, s.notice!!.endsWith("What they held is back in the bag"))
    }

    @Test
    fun nothingMovesWhileItIsWritten() {
        val s = state()
        s.saving = true
        s.tapGame(s.leaver())
        assertTrue(s.picksGame.isEmpty())
    }

    @Test
    fun findGoesToTheBoxWithItPicked() {
        val s = state()
        s.tapGame(s.leaver())
        s.tapVault(BoxSlot(7, 4))
        val card = s.book.stored(BoxSlot(7, 4))!!.card
        s.boxVault = 0
        s.over = VaultState.Over.Find
        assertEquals(1, s.found().size)
        s.query = card.speciesName.take(4).lowercase()
        assertEquals(1, s.found().size)
        s.query = card.national.toString()
        assertEquals(1, s.found().size)
        s.query = "zzz"
        assertTrue(s.found().isEmpty())
        s.goTo(BoxSlot(7, 4))
        assertEquals(7, s.boxVault)
        assertEquals(listOf(BoxSlot(7, 4)), s.picksVault.toList())
        assertNull(s.over)
    }

    @Test
    fun aSortIsAskedFirstAndUndoneOnce() {
        val s = state()
        s.tapGame(s.leaver())
        s.tapVault(BoxSlot(3, 9))
        s.over = VaultState.Over.Sort
        s.askSort(com.pokedaisy.app.companion.data.save.VaultSort.Order.LIVING_DEX)
        val how = s.over as VaultState.Over.SortHow
        assertEquals(1, how.dex!!.placed)
        assertNotNull(s.book.stored(BoxSlot(3, 9)))
        // BACK goes to the orders again.
        s.back {}
        assertTrue(s.over is VaultState.Over.Sort)
        s.boxVault = 5
        s.sort(how.order, box = false)
        // On the first box with anyone in it, and back where it was on UNDO SORT.
        assertTrue(s.book.count(s.boxVault) > 0)
        assertNull(s.book.stored(BoxSlot(3, 9)))
        assertTrue(s.canUndoSort)
        s.undoSort()
        assertEquals(5, s.boxVault)
        assertNotNull(s.book.stored(BoxSlot(3, 9)))
        assertFalse(s.canUndoSort)
        assertTrue(s.changed)
    }

    @Test
    fun theLivingDexOpensTheSaveOneIsIn() {
        val s = state()
        s.openLivingDex()
        // Not before the saves are read.
        assertNull(s.livingDex)
        assertNotNull(s.notice)
        s.saves = mapOf("fr" to fireRed(), "em" to emerald())
        s.tapGame(s.leaver())
        s.tapVault(BoxSlot(2, 2))
        s.openLivingDex()
        val dex = s.livingDex!!.dex
        val kept = dex.regions.flatMap { it.numbers }.flatMap { dex.of(it) }.filterIsInstance<com.pokedaisy.app.companion.data.save.SaveCollection.Kept>().single()
        // BACK closes its window first, then it.
        s.livingDex!!.picked = 1
        s.back {}
        assertNull(s.livingDex!!.picked)
        s.goTo(kept) {}
        assertNull(s.livingDex)
        assertEquals(listOf(BoxSlot(2, 2)), s.picksVault.toList())
        // One in the other game: that game asked for, and landed on once it's there.
        s.openLivingDex()
        val other = s.livingDex!!.dex.let { d -> d.regions.flatMap { it.numbers }.flatMap { d.of(it) } }
            .filterIsInstance<com.pokedaisy.app.companion.data.save.SaveCollection.Item>().first { it.source == 1 && it.at is MonRef.Pc }
        var asked: String? = null
        s.goTo(other) { asked = it }
        assertEquals("em", asked)
        s.show("em", emerald())
        assertEquals(listOf(other.at), s.picksGame.toList())
        assertEquals((other.at as MonRef.Pc).at.box, s.boxGame)
    }

    @Test
    fun theCollectionListsTheVaultAsOneMoreGame() {
        val s = state()
        s.tapGame(s.leaver())
        s.deposit()
        val c = CollectionState()
        c.load(listOf(com.pokedaisy.app.companion.data.save.TradeSide("FireRed", s.game!!.editor, "BPRE")), book = s.book)
        assertEquals(c.items.size + 1, c.shown().size)
        c.game = CollectionState.VAULT
        val kept = c.shown().single()
        assertEquals("VAULT · BOX 1", c.placeOf(kept))
        c.openLivingDex()
        assertEquals(com.pokedaisy.app.companion.data.save.SaveCollection.species(c.all), c.livingDex!!.dex.count)
        // Without a Vault, or with nothing in it: the saves alone.
        c.load(c.sides!!, book = VaultBook())
        assertNull(c.vault)
        assertEquals(-1, c.game)
        // BACK: the window, then the page over the list, then out.
        c.openLivingDex(); c.picked = c.items.first()
        assertTrue(c.back()); assertNull(c.picked)
        assertTrue(c.back()); assertNull(c.livingDex)
        assertFalse(c.back())
    }
}
