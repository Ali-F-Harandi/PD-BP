package com.pokedaisy.app.companion.data.save

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Memory Link on made-up saves: the block, the games' rules for what it brings, and what it refuses. */
class SaveMemoryLinkTest {
    private val at = 0x7E800
    private fun source(f: Gen5SaveFile) = SaveMemoryLink.Source.of(f)
    private fun reopened(e: Gen5SaveEditor) = Gen5SaveEditor((Gen5SaveFile.parse(e.build()) as Gen5SaveFile.Parsed.Ok).save, SyntheticMemoryLink.game)
    private fun open(e: Gen5SaveEditor) = e.memoryLink!!.memories.map { it.open }
    private fun refused(run: () -> Unit) = runCatching(run).exceptionOrNull() is SaveEditRefused

    @Test
    fun aFirstLinkWritesOnlyItsBlock() {
        val e = SyntheticMemoryLink.black2()
        val before = e.file.bytes
        assertTrue(open(e).none { it })
        assertFalse(e.changed)
        val from = source(SyntheticMemoryLink.black())
        val plan = e.planLink(from)
        assertFalse("a plan changes nothing", e.changed)
        assertEquals(8, plan.opens.size)
        assertNull(plan.replaces)
        assertEquals(SaveMemoryLink.Kind.entries.toSet(), plan.kinds)
        e.link(from)
        assertTrue(e.changed)
        val out = e.build()
        for (i in out.indices) if (i !in at until at + 0x220) assertEquals("byte $i", before[i], out[i])
        assertEquals(0xA10F49AEL, u32(out, at))
        assertEquals(1L, u32(out, at + 4))
        assertEquals(0x214, u16(out, at + 0xA))
        assertEquals(Gen4SaveFile.crc16(out, at + 0xC, 0x214), u16(out, at + 8))
        assertArrayEquals("the save's own keys", out.copyOfRange(0x25828, 0x25860), out.copyOfRange(at + 0xC, at + 0x44))
        val link = at + 0x44
        // The ending; 682 and 684 met, so theirs stay out; every badge.
        assertEquals(0xFF00 or 0b1010_1000 or 1, u16(out, link + 0x48))
        assertEquals(listOf(3, 0, 0), (0..2).map { u16(out, link + 0x4A + it * 2) })
        assertEquals(0xFFF, u16(out, link + 0x50))
        assertEquals(listOf(7, 1), listOf(u16(out, link + 0x70), u16(out, link + 0x72)))
        val e2 = reopened(e)
        assertTrue(open(e2).all { it })
        assertEquals(setOf("Hilbert"), e2.memoryLink!!.linked.values.map { it.name }.toSet())
        assertEquals(0x5678, e2.memoryLink!!.linked.values.first().id)
        assertEquals("MEMORY 3", e2.memoryLink!!.memories[2].title)
    }

    @Test
    fun theSameSaveAgainBringsNothing() {
        val from = source(SyntheticMemoryLink.black())
        val e = reopened(SyntheticMemoryLink.black2().also { it.link(from) })
        assertTrue(e.planLink(from).nothingNew)
        assertTrue(refused { e.link(from) })
        assertFalse(e.changed)
    }

    @Test
    fun anotherTrainerAsksAndMemoriesStay() {
        val e = reopened(SyntheticMemoryLink.black2().also { it.link(source(SyntheticMemoryLink.black(badges = 1, props = 0, won = false))) })
        // The first badge's memory alone; the second trainer has the third badge's nothing, the sixth and the ending.
        assertEquals(listOf(true, false, false, false, false, false, false, false), open(e))
        val plan = e.planLink(source(SyntheticMemoryLink.black("Hilda", badges = 0x20)))
        assertEquals("Hilbert", plan.replaces!!.name)
        assertEquals("Hilda", plan.trainer.name)
        e.link(source(SyntheticMemoryLink.black("Hilda", badges = 0x20)))
        // Badge 1's stays though Hilda hasn't got it.
        assertEquals(listOf(true, true, true, false, false, true, true, true), open(e))
        assertEquals(2L, u32(e.build(), at + 4))
        assertEquals("Hilda", e.memoryLink!!.linked.getValue(SaveMemoryLink.Kind.STORY).name)
    }

    @Test
    fun thePropsOnlyBeforeThePropCaseAndAfterAMusical() {
        fun kinds(e: Gen5SaveEditor, f: Gen5SaveFile) = e.planLink(source(f)).kinds
        assertTrue(SaveMemoryLink.Kind.PROPS in kinds(SyntheticMemoryLink.black2(), SyntheticMemoryLink.black()))
        assertFalse(SaveMemoryLink.Kind.PROPS in kinds(SyntheticMemoryLink.black2(propCase = true), SyntheticMemoryLink.black()))
        assertFalse(SaveMemoryLink.Kind.PROPS in kinds(SyntheticMemoryLink.black2(), SyntheticMemoryLink.black(props = 0)))
        assertFalse("no team before the ending", SaveMemoryLink.Kind.TEAM in kinds(SyntheticMemoryLink.black2(), SyntheticMemoryLink.black(won = false)))
    }

    @Test
    fun damagedSavesAreLeftAlone() {
        assertTrue(refused { source(SyntheticMemoryLink.black(damaged = true)) })
        assertTrue("a Black 2 save isn't a source", refused { source(SyntheticMemoryLink.black2().file) })
        val linked = SyntheticMemoryLink.black2().also { it.link(source(SyntheticMemoryLink.black())) }.build()
        linked[at + 0x100] = (linked[at + 0x100] + 1).toByte()
        val e = Gen5SaveEditor((Gen5SaveFile.parse(linked) as Gen5SaveFile.Parsed.Ok).save, SyntheticMemoryLink.game)
        assertNull(e.memoryLink)
        assertTrue(refused { e.link(source(SyntheticMemoryLink.black())) })
        assertFalse(e.changed)
    }

    @Test
    fun undoAndOtherEditsKeepIt() {
        val e = SyntheticMemoryLink.black2()
        val before = e.snapshot()
        e.link(source(SyntheticMemoryLink.black()))
        val linked = e.snapshot()
        e.restore(before)
        assertFalse(e.changed)
        e.restore(linked)
        e.renameBox(0, "LINKED")
        val again = reopened(e)
        assertTrue(open(again).all { it })
        assertEquals("LINKED", again.data.boxName(0))
        again.renameBox(0, "OTHER")
        assertTrue("a later edit leaves the link alone", open(reopened(again)).all { it })
        assertTrue(open(e.fresh()).none { it })
    }

    @Test
    fun onlyBlack2AndWhite2HaveOne() {
        val black = Gen5SaveEditor(SyntheticMemoryLink.black(), SyntheticGen5.demoGame(memories = SyntheticMemoryLink.TITLES))
        assertFalse(black.linkable)
        assertNull(black.memoryLink)
        // A cart without the MEMORY LIST.
        assertFalse(Gen5SaveEditor(SyntheticMemoryLink.black2().file, SyntheticGen5.demoGame(layout = Gen5Layout.B2W2)).linkable)
    }
}
