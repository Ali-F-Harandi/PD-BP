package com.pokedaisy.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Two screens, a DS battle's bag / party: the touch screen comes up over the companion and goes again after. */
class DsBottomBattleTest {
    @Test fun theGamesPartyTakesTheDisplayAndGivesItBack() {
        val d = DsBottomBattle()
        assertNull(d.next(screenUp = false, showingCompanion = true))   // the action menu
        assertEquals(false, d.next(screenUp = true, showingCompanion = true))   // POKEMON: the touch screen
        assertNull(d.next(screenUp = true, showingCompanion = false))   // still up: nothing every sample
        assertEquals(true, d.next(screenUp = false, showingCompanion = false))   // closed: the companion back
    }

    @Test fun aPlayerOnTheTouchScreenIsLeftThere() {
        val d = DsBottomBattle()
        assertNull(d.next(screenUp = true, showingCompanion = false))
        assertNull(d.next(screenUp = false, showingCompanion = false))
    }

    @Test fun thePlayersOwnSwitchWhileItsUpStays() {
        val d = DsBottomBattle()
        assertEquals(false, d.next(screenUp = true, showingCompanion = true))
        assertNull(d.next(screenUp = true, showingCompanion = true))   // they went back to the companion: left alone
        assertNull(d.next(screenUp = false, showingCompanion = true))   // and it's already showing
    }
}
