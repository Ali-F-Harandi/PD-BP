package com.pokedaisy.app.companion.data.save

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The JOURNEY page on a made-up save (its writer, [SyntheticSave.demoJourney], shares nothing with the reader). */
class SaveJourneyTest {
    private val editor = Gen3SaveEditor(SyntheticSave.demoJourney())
    private fun journey(e: MonSaveEditor = editor) = SaveJourney.read(e)!!

    @Test
    fun theBossesAndTheOnesMetOnce() {
        val j = journey()
        assertTrue(j.bosses!!.isNotEmpty() && j.bosses!!.all { it.done })
        val states = j.once!!.associate { it.id to it.state }
        assertEquals(SaveJourney.Met.FOUGHT, states[OneTime.ARTICUNO])
        assertEquals(SaveJourney.Met.CAUGHT, states[OneTime.HO_OH])
        assertEquals(SaveJourney.Met.GONE, states[OneTime.LUGIA])
        assertEquals(SaveJourney.Met.NOT_YET, states[OneTime.MEWTWO])
        assertEquals(listOf(OneTime.LUGIA), j.once!!.filter { it.canReturn }.map { it.id })
    }

    @Test
    fun theDayCareTheRoamerAndTheHallOfFame() {
        val j = journey()
        val (island, route5) = j.dayCares!!
        assertEquals(listOf(25, 133), island.mons.map { it.mon.species })
        // 8000 is level 20 on the medium fast curve and 1000 level 10; 4000 steps are as many points.
        assertEquals(listOf(20 to 22, 10 to 17), island.mons.map { it.level to it.levelNow })
        assertTrue(island.eggWaiting)
        assertTrue(route5.mons.isEmpty())
        val r = j.roaming!!.single()
        assertEquals(listOf(243, 50, 120), listOf(r.species, r.level, r.hp))
        assertTrue(r.maxHp in 120..200)
        assertEquals(listOf(2, 1), j.fame!!.map { it.number })
        assertEquals(listOf("CHARIZARD", "EGG", "PIKACHU", "SNORLAX"), j.fame!![0].mons.map { it.name })
        assertEquals(listOf(true, false, false, false), j.fame!![0].mons.map { it.shiny })
        assertEquals(listOf(false, true, false, false), j.fame!![0].mons.map { it.egg })
        assertEquals(6, j.fame!![1].mons.size)
    }

    /** Other data where the Hall of Fame goes (some hacks'): no teams, not made-up ones. */
    @Test
    fun aSaveWithoutAHallOfFame() = assertEquals(emptyList<Any>(), journey(Gen3SaveEditor(SyntheticSave.demoFireRed())).fame)

    @Test
    fun bringBackClearsItsOneFlagAndIsKept() {
        val e = Gen3SaveEditor(SyntheticSave.demoJourney())
        val flags = e.data.format.flagsOff
        val before = e.snapshot().parts[1]
        SaveJourney.bringBack(e, OneTime.LUGIA)
        val after = e.snapshot().parts[1]
        assertEquals(listOf(flags + 0x2F5 / 8), before.indices.filter { before[it] != after[it] })
        assertTrue(e.changed)
        val again = Gen3SaveEditor((Gen3SaveFile.parse(e.build(), e.data.format) as Gen3SaveFile.Parsed.Ok).save)
        assertEquals(SaveJourney.Met.NOT_YET, journey(again).once!!.first { it.id == OneTime.LUGIA }.state)
        assertEquals(2, journey(again).fame!!.size)
    }

    @Test
    fun theOthersAreRefused() {
        for (id in listOf(OneTime.HO_OH, OneTime.ARTICUNO, OneTime.MEWTWO, OneTime.MEW)) {
            assertTrue(runCatching { SaveJourney.bringBack(editor, id) }.exceptionOrNull() is SaveEditRefused)
            assertFalse(editor.changed)
        }
        // Before the first win at the League nothing comes back.
        val e = Gen3SaveEditor(SyntheticSave.demoJourney())
        val snap = e.snapshot()
        val o = e.data.format.flagsOff + 0x82C / 8
        snap.parts[1][o] = (snap.parts[1][o].toInt() and (1 shl (0x82C % 8)).inv()).toByte()
        e.restore(snap)
        assertTrue(runCatching { SaveJourney.bringBack(e, OneTime.LUGIA) }.exceptionOrNull() is SaveEditRefused)
    }
}
