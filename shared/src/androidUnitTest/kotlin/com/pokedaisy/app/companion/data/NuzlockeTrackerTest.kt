package com.pokedaisy.app.companion.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NuzlockeTrackerTest {
    private val starter = NuzlockePartyMon(personality = 0x1111, species = 4, name = "STARTER", level = 5, hp = 20, maxHp = 20)
    private val catch = NuzlockePartyMon(personality = 0x2222, species = 16, name = "BIRD", level = 3, hp = 12, maxHp = 12)

    private fun field(vararg party: NuzlockePartyMon, area: Int = 101, caught: Set<Int>? = setOf(4)) =
        NuzlockeSample(false, null, area, "ROUTE $area", 0, "", party.toList(), caught)

    private fun wild(vararg party: NuzlockePartyMon, foe: Int = 16, area: Int = 101, caught: Set<Int>? = setOf(4), trainer: Boolean? = false) =
        NuzlockeSample(true, trainer, area, "ROUTE $area", foe, "FOE$foe", party.toList(), caught)

    /** A battle's first samples: the last battle's foe still in memory, the battle's menu not up yet. */
    private fun opening(vararg party: NuzlockePartyMon, staleFoe: Int, area: Int = 101, caught: Set<Int>? = setOf(4)) =
        wild(*party, foe = staleFoe, area = area, caught = caught).copy(menuUp = false)

    /** A gift (SoulGold's ZIGZAGOON in Cherrygrove: Discord, 2026-12-04) uses up its area; a PC withdrawal or a hatch doesn't. */
    @Test
    fun aGiftUsesUpItsArea() {
        val gift = NuzlockePartyMon(personality = 0x3333, species = 263, name = "GIFT", level = 5, hp = 20, maxHp = 20)
        val t = NuzlockeTracker()
        t.feed(field(starter, area = 3))
        val events = t.feed(field(starter, gift, area = 3, caught = setOf(4, 263)))
        assertEquals(NuzlockeOutcome.CAUGHT, t.run.encounterAt(3)?.outcome)
        assertEquals(263, t.run.encounterAt(3)?.species)
        assertEquals("ROUTE 3", t.run.monOf(0x3333)?.areaName)
        assertTrue(events.any { it is NuzlockeEvent.Caught })
        // The starter, the run's first party, isn't one.
        assertEquals(null, NuzlockeTracker().also { it.feed(field(starter, area = 7)) }.run.encounterAt(7))

        // Taken out of the PC: caught long before.
        val boxed = NuzlockePartyMon(personality = 0x4444, species = 16, name = "BOXED", level = 9, hp = 30, maxHp = 30)
        val pc = NuzlockeTracker()
        pc.feed(field(starter, caught = setOf(4, 16)))
        pc.feed(field(starter, boxed, caught = setOf(4, 16)))
        assertEquals(null, pc.run.encounterAt(101))

        // An egg that hatched.
        val egg = NuzlockePartyMon(personality = 0x5555, species = 175, name = "EGG", level = 1, hp = 10, maxHp = 10, isEgg = true)
        val h = NuzlockeTracker()
        h.feed(field(starter))
        h.feed(field(starter, egg))
        h.feed(field(starter, egg.copy(isEgg = false, name = "HATCH"), caught = setOf(4, 175)))
        assertEquals(null, h.run.encounterAt(101))
    }

    @Test
    fun theLastBattlesFoeIsNotThisBattlesEncounter() {
        val t = NuzlockeTracker()
        t.feed(field(starter))
        val events = t.feed(opening(starter, staleFoe = 23))
        assertTrue(events.isEmpty())
        assertEquals(null, t.run.encounterAt(101))
        t.feed(wild(starter, foe = 16))
        assertEquals(16, t.run.encounterAt(101)?.species)
        // The catch is seen, so it isn't marked missed (the report: every encounter MISSED).
        t.feed(wild(starter, catch, foe = 16))
        assertEquals(NuzlockeOutcome.CAUGHT, t.run.encounterAt(101)?.outcome)
    }

    @Test
    fun aStaleFoeDoesNotCallTheDupesClause() {
        val t = NuzlockeTracker(NuzlockeRun(rules = NuzlockeRules(dupes = true)))
        t.feed(field(starter, caught = setOf(4, 23)))
        assertTrue(t.feed(opening(starter, staleFoe = 23, caught = setOf(4, 23))).isEmpty())
        val events = t.feed(wild(starter, foe = 16, caught = setOf(4, 23)))
        assertFalse(events.any { it is NuzlockeEvent.Dupe })
        assertEquals(16, t.run.encounterAt(101)?.species)
    }

    @Test
    fun aGameWithNoBattleMenuReadStillGetsItsEncounter() {
        val t = NuzlockeTracker()
        t.feed(field(starter))
        repeat(NuzlockeTracker.FOE_SAMPLES) { t.feed(opening(starter, staleFoe = 16)) }
        assertEquals(null, t.run.encounterAt(101))
        t.feed(opening(starter, staleFoe = 16))
        assertEquals(16, t.run.encounterAt(101)?.species)
    }

    /** Past Gen 2 the game's species ids and the Pokédex's numbers differ: a catch sent to the PC is found by its number. */
    @Test
    fun aHoennCatchSentToThePcCountsByItsDexNumber() {
        val t = NuzlockeTracker()
        t.feed(field(starter))
        t.feed(wild(starter, foe = 277).copy(foeDex = 252))
        t.feed(wild(starter, foe = 277, caught = setOf(4, 252)).copy(foeDex = 252))
        assertEquals(NuzlockeOutcome.CAUGHT, t.run.encounterAt(101)?.outcome)
    }

    @Test
    fun theStartingPartyJoinsFromTheStart() {
        val t = NuzlockeTracker()
        t.feed(field(starter))
        assertEquals(listOf(""), t.run.mons.map { it.areaName })
    }

    @Test
    fun aCatchSettlesTheArea() {
        val t = NuzlockeTracker()
        t.feed(field(starter))
        val first = t.feed(wild(starter))
        assertTrue(first.single() is NuzlockeEvent.FirstEncounter)
        assertEquals(NuzlockeOutcome.NOW, t.run.encounterAt(101)!!.outcome)
        val caught = t.feed(wild(starter, catch, caught = setOf(4, 16)))
        assertEquals(NuzlockeEvent.Caught("BIRD", "ROUTE 101"), caught.single())
        assertEquals(NuzlockeOutcome.CAUGHT, t.run.encounterAt(101)!!.outcome)
        assertEquals("ROUTE 101", t.run.monOf(0x2222)!!.areaName)
    }

    @Test
    fun aCatchSentToThePcCountsByTheDex() {
        val t = NuzlockeTracker()
        t.feed(field(starter))
        t.feed(wild(starter))
        t.feed(field(starter, caught = setOf(4, 16)))
        assertEquals(NuzlockeOutcome.CAUGHT, t.run.encounterAt(101)!!.outcome)
    }

    @Test
    fun aBattleWithoutACatchIsMissedOnceSettled() {
        val t = NuzlockeTracker()
        t.feed(field(starter))
        t.feed(wild(starter))
        repeat(NuzlockeTracker.SETTLE_SAMPLES - 1) { t.feed(field(starter)) }
        assertEquals(NuzlockeOutcome.NOW, t.run.encounterAt(101)!!.outcome)
        t.feed(field(starter))
        assertEquals(NuzlockeOutcome.MISSED, t.run.encounterAt(101)!!.outcome)
    }

    @Test
    fun aSecondWildBattleInTheAreaWarns() {
        val t = NuzlockeTracker()
        t.feed(field(starter))
        t.feed(wild(starter))
        repeat(NuzlockeTracker.SETTLE_SAMPLES) { t.feed(field(starter)) }
        val events = t.feed(wild(starter, foe = 19))
        assertEquals(NuzlockeEvent.AreaUsed("ROUTE 101"), events.single())
        assertEquals(16, t.run.encounterAt(101)!!.species)
    }

    @Test
    fun trainerBattlesAndUnreadBattlesUseNothing() {
        val t = NuzlockeTracker()
        t.feed(field(starter))
        assertTrue(t.feed(wild(starter, trainer = true)).isEmpty())
        t.feed(field(starter))
        assertTrue(t.feed(wild(starter, trainer = null)).isEmpty())
        assertTrue(t.run.encounters.isEmpty())
    }

    @Test
    fun theDupesClauseSkipsACaughtSpecies() {
        val t = NuzlockeTracker(NuzlockeRun(rules = NuzlockeRules(dupes = true)))
        t.feed(field(starter))
        val events = t.feed(wild(starter, foe = 4))
        assertEquals(NuzlockeEvent.Dupe("FOE4"), events.single())
        assertTrue(t.run.encounters.isEmpty())
    }

    @Test
    fun aFaintIsFinalAfterTwoSamples() {
        val t = NuzlockeTracker()
        t.feed(field(starter))
        val down = starter.copy(hp = 0)
        assertTrue(t.feed(field(down)).isEmpty())
        assertEquals(NuzlockeEvent.Died("STARTER"), t.feed(field(down)).single())
        assertTrue(t.run.isDead(0x1111))
        // Healed at a Pokémon Center: still out, with a reminder.
        assertEquals(NuzlockeEvent.DeadInParty("STARTER"), t.feed(field(starter)).single())
        assertTrue(t.run.isDead(0x1111))
    }

    private val nincada = NuzlockePartyMon(personality = 0x4444, species = 301, name = "NINCADA", level = 19, hp = 30, maxHp = 30)
    private val ninjask = nincada.copy(species = 302, name = "NINJASK", level = 20, hp = 40, maxHp = 40)
    private val shedinja = nincada.copy(species = 303, name = "SHEDINJA", level = 20, hp = 1, maxHp = 1)

    /** A Ninjask and the Shedinja left behind as it evolved: one personality, two Pokémon of the run. */
    @Test
    fun aNinjaskAndItsShedinjaAreTwoOfTheRun() {
        val t = NuzlockeTracker()
        t.feed(field(starter, area = 1))
        t.feed(field(starter, nincada, area = 1))
        val caught = setOf(4, 301)
        t.feed(field(starter, nincada, area = 7, caught = caught))
        // It evolves in area 7: the new one isn't a gift, so the area isn't used up, and it comes from where its twin did.
        assertTrue(t.feed(field(starter, ninjask, shedinja, area = 7, caught = caught + setOf(302, 303))).isEmpty())
        assertEquals(null, t.run.encounterAt(7))
        assertEquals(listOf("STARTER", "NINJASK", "SHEDINJA"), t.run.mons.map { it.name })
        assertEquals("ROUTE 1", t.run.mons[2].areaName)
        // Nothing changes from sample to sample.
        val settled = t.run
        t.feed(field(shedinja, ninjask, starter, area = 7))
        assertEquals(settled, t.run)
        // Shedinja faints with Ninjask beside it.
        t.feed(field(starter, ninjask, shedinja.copy(hp = 0), area = 7))
        assertEquals(NuzlockeEvent.Died("SHEDINJA"), t.feed(field(starter, ninjask, shedinja.copy(hp = 0), area = 7)).single())
        assertTrue(t.run.isDead(0x4444, 303))
        assertFalse(t.run.isDead(0x4444, 302))
        assertEquals(listOf("STARTER", "NINJASK"), t.run.alive.map { it.name })
        // The living one keeps its level up to date, and the pair survives the round trip.
        t.feed(field(starter, ninjask.copy(level = 21), area = 7))
        assertEquals(21, t.run.mons[1].level)
        assertEquals(t.run, NuzlockeRun.decode(t.run.encode()))
    }

    /** The one with no other in the party: its faint is its own, not its boxed twin's. */
    @Test
    fun aFaintWithTheTwinInThePcIsItsOwn() {
        val t = NuzlockeTracker()
        t.feed(field(starter, ninjask, shedinja))
        t.feed(field(starter, shedinja))
        repeat(2) { t.feed(field(starter, shedinja.copy(hp = 0))) }
        assertTrue(t.feed(field(starter, ninjask)).isEmpty())
        assertTrue(t.run.isDead(0x4444, 303))
        assertFalse(t.run.isDead(0x4444, 302))
    }

    /** A run from before the two were told apart: one entry between them. */
    @Test
    fun anOldRunsOneEntryBecomesTwo() {
        val old = NuzlockeRun(mons = listOf(NuzlockeMon(0x4444, 303, "SHEDINJA", 20, "ROUTE 1", dead = true, diedIn = "ROUTE 2", diedLevel = 20)))
        val t = NuzlockeTracker(old)
        t.feed(field(ninjask, shedinja.copy(hp = 0)))
        assertEquals(listOf(303 to true, 302 to false), t.run.mons.map { it.species to it.dead })
    }

    @Test
    fun aTornReadDoesNotKill() {
        val t = NuzlockeTracker()
        t.feed(field(starter))
        t.feed(field(starter.copy(hp = 0)))
        t.feed(field(starter))
        t.feed(field(starter.copy(hp = 0)))
        assertFalse(t.run.isDead(0x1111))
    }

    @Test
    fun theTitleScreenIsIgnored() {
        val t = NuzlockeTracker()
        assertTrue(t.feed(field()).isEmpty())
        assertTrue(t.run.mons.isEmpty())
    }

    @Test
    fun aRunSurvivesItsText() {
        val run = NuzlockeRun(
            encounters = listOf(NuzlockeEncounter(101, "ROUTE\t101", 16, NuzlockeOutcome.CAUGHT), NuzlockeEncounter(102, "ROUTE 102", 19, NuzlockeOutcome.NOW)),
            mons = listOf(NuzlockeMon(0xFFFFFFFFL, 4, "STARTER", 9, "", dead = true, diedIn = "ROUTE 102", diedLevel = 8)),
            rules = NuzlockeRules(dupes = true, warnings = false),
        )
        val back = NuzlockeRun.decode(run.encode())
        assertEquals("ROUTE 101", back.encounters[0].areaName)
        // A battle the game was closed in reads as missed.
        assertEquals(NuzlockeOutcome.MISSED, back.encounters[1].outcome)
        assertEquals(run.mons, back.mons)
        assertEquals(run.rules, back.rules)
        assertEquals(NuzlockeRun(), NuzlockeRun.decode(null))
    }
}
