package com.pokedaisy.app.companion.data.save

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * DS trades between friends through the cloud, one side at a time ([CloudTradeSave.Gen4] / [CloudTradeSave.Gen5]): each
 * save knows only its own cart, the other game's facts come with the offer. Over the synthetic saves.
 */
class CloudTradeSaveTest {
    /** The demo Black with KARRABLAST (588) and SHELMET (616) evolving when traded for each other (Gen 5's method 7). */
    private fun gen5Game(): Gen5GameData {
        val evos = List(650) { s -> when (s) { 588 -> listOf(Triple(7, 616, 589)); 616 -> listOf(Triple(7, 588, 617)); else -> emptyList() } }
        return Gen5GameData(
            List(650) { com.pokedaisy.app.companion.data.speciesNamesBlack[it]?.uppercase() ?: "" },
            List(560) { com.pokedaisy.app.companion.data.moveDataBlack[it]?.name ?: "" },
            List(639) { com.pokedaisy.app.companion.data.itemNamesBlack[it] ?: "" },
            emptyList(),
            List(650) { s -> if (s == 0) null else ByteArray(0x3C).also { r -> for (i in 0 until 6) r[i] = 60; r[0x12] = 127 } },
            2, Gen5Layout.BW, evolutions = evos, movePp = IntArray(560) { if (it == 0) 0 else 20 },
        )
    }

    private fun black(): CloudTradeSave.Gen5 =
        CloudTradeSave.Gen5(Gen5SaveEditor((Gen5SaveFile.parse(SyntheticGen5.save()) as Gen5SaveFile.Parsed.Ok).save, gen5Game()), "BLACK")

    private fun gen5Mon(species: Int, pid: Long): ByteArray {
        val n = ByteArray(128)
        SyntheticSave.le16(n, 0, species)
        SyntheticSave.le32(n, 4, 0x1234_5678L)
        SyntheticSave.le32(n, 8, com.pokedaisy.app.companion.data.gen3ExperienceTables[0][20].toLong())
        "HILBERT".forEachIndexed { k, c -> SyntheticSave.le16(n, 96 + k * 2, c.code) }
        SyntheticSave.le16(n, 96 + 14, 0xFFFF)
        for (k in 0 until 11) SyntheticSave.le16(n, 64 + k * 2, 0xFFFF)
        SyntheticSave.le16(n, 32, 33)
        return Gen4BoxMon.build(pid, n)
    }

    @Test
    fun gen5PartnersEvolveEachOtherOneSideAtATime() {
        val a = black()
        val b = black()
        a.editor.putIncoming(MonRef.Pc(BoxSlot(5, 0)), gen5Mon(588, 0xA11CEL))
        b.editor.putIncoming(MonRef.Pc(BoxSlot(5, 0)), gen5Mon(616, 0xB0BL))
        val fromA = a.record(BoxSlot(5, 0))
        val fromB = b.record(BoxSlot(5, 0))
        assertEquals(589, b.evolvesInto(fromA, partner = fromB))
        assertNull(a.outgoingBlocker(a.pc.first { it.first == BoxSlot(5, 0) }.second, b.facts))
        a.takeOut(BoxSlot(5, 0))
        b.takeOut(BoxSlot(5, 0))
        val atB = b.receive(fromA, partner = fromB)
        val atA = a.receive(fromB, partner = fromA)
        assertEquals(589, b.pc.first { it.first == atB }.second.species)
        assertEquals(617, a.pc.first { it.first == atA }.second.species)
        assertTrue(b.holds(fromA))
        assertFalse(a.holds(fromA))
        try { b.receive(fromA, null); fail("the same Pokémon twice") } catch (_: TradeRefused) {}
        for (s in listOf(a, b)) assertNotNull((Gen5SaveFile.parse(s.build()) as? Gen5SaveFile.Parsed.Ok))
    }

    @Test
    fun dsGamesTradeWithinTheirGenerationAndTheOtherGamesItems() {
        val hg = CloudTradeSave.Gen4(Gen4SaveEditor((Gen4SaveFile.parse(SyntheticGen4.save()) as Gen4SaveFile.Parsed.Ok).save, SyntheticGen4.demoGame()), "HEARTGOLD")
        val black = black()
        val mon = hg.pc.first().second
        assertTrue("a DS game of another generation", hg.outgoingBlocker(mon, black.facts)!!.contains("can't link"))
        assertTrue(black.outgoingBlocker(black.pc.first().second, CloudTradeSave.Facts("E"))!!.contains("can't link"))
        assertNull(hg.outgoingBlocker(mon, CloudTradeSave.Facts("PT", maxItem = 467)))
        assertEquals(4, CloudTradeSave.Facts("HGSS").generation)
        assertEquals("HGSS", hg.facts.family)
        // A hack trades only with its own kind.
        assertTrue(hg.outgoingBlocker(mon, CloudTradeSave.Facts("HGSS:some-hack"))!!.contains("can't link"))
    }

    @Test
    fun aHeldItemTheOtherGameLacksStays() {
        val hg = CloudTradeSave.Gen4(Gen4SaveEditor((Gen4SaveFile.parse(SyntheticGen4.save()) as Gen4SaveFile.Parsed.Ok).save, SyntheticGen4.demoGame()), "HEARTGOLD")
        hg.editor.putIncoming(MonRef.Pc(BoxSlot(4, 0)), SyntheticGen4.mon(0x5151L, 25, exp = 1000, item = 500))
        val holding = hg.pc.first { it.first == BoxSlot(4, 0) }.second
        assertTrue(hg.outgoingBlocker(holding, CloudTradeSave.Facts("PT", maxItem = 467))!!.contains("item"))
        assertNull(hg.outgoingBlocker(holding, CloudTradeSave.Facts("HGSS", maxItem = 536)))
    }
}
