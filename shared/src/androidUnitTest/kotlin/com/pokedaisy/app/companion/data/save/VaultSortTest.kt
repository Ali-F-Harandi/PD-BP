package com.pokedaisy.app.companion.data.save

import kotlinx.datetime.LocalDate
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The Vault put in order ([VaultSort]), and the LIVING DEX over it and the saves ([LivingDex]), on made-up saves. */
class VaultSortTest {
    private val today = LocalDate(2026, 12, 20)

    private fun fireRed() = VaultSide.of(Gen3SaveEditor(SyntheticSave.demoTrade().first), "Pokémon FireRed", "BPRE")
    private fun emerald() = VaultSide.of(Gen3SaveEditor(SyntheticSave.demoTrade().second), "Pokémon Emerald", "BPEE")
    private fun heartGold() = VaultSide.of(
        Gen4SaveEditor((Gen4SaveFile.parse(SyntheticGen4.save(national = true)) as Gen4SaveFile.Parsed.Ok).save, SyntheticGen4.demoGame()), "Pokémon HeartGold", "IPKE",
    )

    /** Every PC Pokémon that may leave, from all three games, here and there in the Vault. */
    private fun filled(): VaultDesk {
        val d = VaultDesk(VaultBook().encode())
        listOf("hg" to heartGold(), "fr" to fireRed(), "em" to emerald()).forEachIndexed { i, (key, side) ->
            d.open(key, side)
            d.deposit(side, side.save.pc.map { MonRef.Pc(it.first) }, BoxSlot(i * 3 + 1, 7), today)
        }
        return VaultDesk(d.book.encode())
    }

    private fun VaultBook.people() = all.map { (_, s) -> s.card.personality }.sorted()
    private fun VaultBook.places() = all.map { (at, s) -> at to s.card }

    @Test
    fun everyOrderKeepsEveryoneAndOneUndoPutsThemBack() {
        for (order in VaultSort.Order.entries) for (box in listOf(null, 4)) {
            val d = filled()
            val was = d.book.encode()
            val before = d.book.places()
            val elsewhere = before.filter { it.first.box != 4 }
            assertFalse(d.changed)
            val plan = d.sort(order, box)
            assertEquals("$order $box", before.map { it.second.personality }.sorted(), d.book.people())
            assertTrue(plan.moves.isNotEmpty() && d.changed && d.canUndoSort)
            if (box != null && order != VaultSort.Order.LIVING_DEX) assertEquals(elsewhere, d.book.places().filter { it.first.box != 4 })
            // In order already: nothing more to do, and the undo is still there.
            assertTrue(d.sort(order, box).moves.isEmpty())
            assertTrue(d.canUndoSort)
            // It reads back the same from its file.
            assertEquals(d.book.places(), (VaultBook.parse(d.book.encode()) as VaultBook.Parsed.Ok).book.places())
            d.undoSort()
            assertEquals(before, d.book.places())
            assertFalse(d.changed || d.canUndoSort)
            if (order != VaultSort.Order.LIVING_DEX) assertArrayEquals(was, d.book.encode())
        }
    }

    @Test
    fun theOrdersAreWhatTheySay() {
        val d = filled()
        d.sort(VaultSort.Order.NUMBER, null)
        val cards = d.book.all.map { it.second.card }
        assertEquals(cards.indices.toList(), d.book.all.map { it.first.box * 30 + it.first.slot })
        assertEquals(cards.filter { !it.egg }.map { it.national }.sorted(), cards.filter { !it.egg }.map { it.national })
        assertTrue(cards.dropWhile { !it.egg }.all { it.egg })
        d.sort(VaultSort.Order.LEVEL, null)
        d.book.all.map { it.second.card }.filter { !it.egg }.map { it.level }.let { assertEquals(it.sortedDescending(), it) }
        d.sort(VaultSort.Order.GAME, null)
        d.book.all.map { d.book.sourceOf(it.second).title }.let { assertEquals(it.sorted(), it) }
    }

    @Test
    fun aLivingDexPutsEachKindAtItsNumber() {
        val d = filled()
        val kinds = d.book.all.map { it.second.card }.filter { !it.egg && it.national > 0 }.map { it.national }.toSet()
        val size = d.book.size
        val plan = d.sort(VaultSort.Order.LIVING_DEX, null)
        // Platinum, HeartGold and SoulSilver's dex ends at 493: 17 boxes.
        assertEquals(17, plan.boxes)
        assertEquals(kinds.size, plan.placed)
        assertEquals(493 - kinds.size, plan.gaps)
        assertEquals(size - kinds.size, plan.spare)
        for (n in kinds) assertEquals(n, d.book.stored(BoxSlot((n - 1) / 30, (n - 1) % 30))!!.card.national)
        assertEquals(kinds.size, (0 until plan.boxes).sumOf { d.book.count(it) })
        // The same kind twice: the shiny one or the higher level has the place.
        for (n in kinds) {
            val all = d.book.all.map { it.second.card }.filter { it.national == n && !it.egg }
            val there = d.book.stored(BoxSlot((n - 1) / 30, (n - 1) % 30))!!.card
            assertTrue(if (all.any { it.shiny }) there.shiny else there.level == all.maxOf { it.level })
        }
    }

    @Test
    fun anyChangeAfterASortDropsItsUndo() {
        val d = filled()
        d.sort(VaultSort.Order.NUMBER, null)
        d.arrange(listOf(BoxSlot(0, 0)), BoxSlot(9, 9))
        assertFalse(d.canUndoSort)
        assertTrue(d.changed)
        // With changes before it, undoing the sort leaves those.
        d.sort(VaultSort.Order.LEVEL, null)
        d.undoSort()
        assertTrue(d.changed)
    }

    @Test
    fun theLivingDexCountsWhatTheCollectionDoes() {
        val fr = fireRed(); val em = emerald(); val hg = heartGold()
        val d = VaultDesk(VaultBook().encode())
        d.open("em", em)
        val sides = listOf(TradeSide("FR", fr.editor, "BPRE"), TradeSide("EM", em.editor, "BPEE"), TradeSide("HG", hg.editor, "IPKE"))
        val before = SaveCollection.species(SaveCollection.gather(sides))
        d.deposit(em, em.save.pc.map { MonRef.Pc(it.first) }, BoxSlot(0, 0), today)
        val all = SaveCollection.gather(sides) + SaveCollection.kept(d.book)
        // Moving some into the Vault changes nothing about which kinds there are.
        assertEquals(before, SaveCollection.species(all))
        val dex = LivingDex(all)
        assertEquals(SaveCollection.species(all), dex.count)
        assertEquals(dex.count, dex.regions.sumOf { dex.count(it) })
        assertEquals(listOf("KANTO", "JOHTO", "HOENN", "SINNOH"), dex.regions.map { it.name })
        assertEquals(493, dex.total)
        // GBA games alone end at Hoenn.
        assertEquals(LivingDex.Region.HOENN, LivingDex(SaveCollection.gather(sides.take(2))).regions.last())
        val inVault = all.filterIsInstance<SaveCollection.Kept>().first { !it.isEgg }
        assertTrue(dex.of(inVault.national).any { it is SaveCollection.Kept && it.at == inVault.at })
        assertEquals(1025, LivingDex.Region.entries.sumOf { it.size })
        assertEquals(LivingDex.LAST, LivingDex.Region.entries.last().to)
        assertTrue((1..LivingDex.LAST).all { LivingDex.name(it) != null })
        assertEquals(LivingDex.Region.entries.sumOf { dex.count(it, shiny = true) }, all.filter { it.isShiny && !it.isEgg && it.national > 0 }.map { it.national }.toSet().size)
    }
}
