package com.pokedaisy.app.companion.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class NuzlockeReportTest {
    private val names = mapOf(1 to "Leafy", 2 to "Birdy", 3 to "Wormy")
    private val species: (Int) -> String = { names[it].orEmpty() }

    @Test
    fun aWholeRunReadsFromItsStart() {
        val run = NuzlockeRun(
            encounters = listOf(
                NuzlockeEncounter(1, "ROUTE 1", 2, NuzlockeOutcome.CAUGHT),
                NuzlockeEncounter(2, "ROUTE 2", 3, NuzlockeOutcome.MISSED),
            ),
            mons = listOf(
                NuzlockeMon(1, 1, "EMBER", 14),
                NuzlockeMon(2, 2, "BIRDY", 11, areaName = "ROUTE 1"),
                NuzlockeMon(3, 3, "NOODLE", 9, areaName = "ROUTE 3", dead = true, diedIn = "ROUTE 4", diedLevel = 8),
            ),
            rules = NuzlockeRules(dupes = true),
        )
        assertEquals(
            """
            NUZLOCKE: My Game
            2 ALIVE · 1 FAINTED

            TEAM
            - EMBER (Leafy), Lv14, With you from the start
            - BIRDY, Lv11, Joined in ROUTE 1

            GRAVEYARD
            - NOODLE (Wormy), Lv8, Fainted in ROUTE 4

            ENCOUNTERS
            - ROUTE 1: Birdy, CAUGHT
            - ROUTE 2: Wormy, MISSED

            RULES
            - DUPES CLAUSE

            """.trimIndent(),
            NuzlockeReport.write(run, "My Game", species),
        )
    }

    /** Nothing met yet, no game name, a Pokemon marked fainted by hand somewhere unnamed: no empty titles, no loose commas. */
    @Test
    fun whatIsNotKnownIsLeftOut() {
        assertEquals("NUZLOCKE\n0 ALIVE · 0 FAINTED\n", NuzlockeReport.write(NuzlockeRun(), "", species))
        val text = NuzlockeReport.write(NuzlockeRun(mons = listOf(NuzlockeMon(1, 99, "", 5, dead = true, diedLevel = 5))), "", species)
        assertFalse(text, text.contains("()") || text.contains(", ,") || text.contains("- ,"))
    }
}
