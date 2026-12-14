package com.pokedaisy.app.companion.coop.speed

import org.junit.Assert.assertEquals
import org.junit.Test

class SpeedStepChoiceTest {
    @Test fun thePlayersPickIsRunAndSaved() {
        val c = SpeedStepChoice()
        c.pick(3)
        assertEquals(3, c.running)
        assertEquals(3, c.saved)
    }

    @Test fun endingASharedSpeedRunsOneXButKeepsTheSavedStep() {
        val c = SpeedStepChoice()
        c.pick(2)
        c.endShared()
        assertEquals(0, c.running)
        assertEquals(2, c.saved)
        // The player's next pick counts again, for both.
        c.pick(4)
        assertEquals(4, c.running)
        assertEquals(4, c.saved)
    }
}
