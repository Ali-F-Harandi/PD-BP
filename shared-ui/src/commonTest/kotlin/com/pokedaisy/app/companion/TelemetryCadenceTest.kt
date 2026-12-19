package com.pokedaisy.app.companion

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TelemetryCadenceTest {
    @Test fun firstCallsFireAtOnceEvenAtZero() {
        val cadence = TelemetryCadence()
        assertTrue(cadence.shouldSample(0L, inBattle = false))
        assertFalse(cadence.shouldSample(0L, inBattle = false))
        assertTrue(cadence.shouldPollBattle(0L, holdFrame = false))
        assertFalse(cadence.shouldPollBattle(0L, holdFrame = false))
    }

    @Test fun samplesOnceASecondAndFourTimesInABattle() {
        val cadence = TelemetryCadence()
        assertTrue(cadence.shouldSample(1000L, inBattle = false))
        assertFalse(cadence.shouldSample(1999L, inBattle = false))
        assertTrue(cadence.shouldSample(2000L, inBattle = false))
        assertFalse(cadence.shouldSample(2249L, inBattle = true))
        assertTrue(cadence.shouldSample(2250L, inBattle = true))
        assertTrue(cadence.shouldSample(2500L, inBattle = true))
    }

    @Test fun battleChecksEvery66msAndEveryFrameWhileHeld() {
        val cadence = TelemetryCadence()
        assertTrue(cadence.shouldPollBattle(1000L, holdFrame = false))
        assertFalse(cadence.shouldPollBattle(1065L, holdFrame = false))
        assertTrue(cadence.shouldPollBattle(1066L, holdFrame = false))
        assertTrue(cadence.shouldPollBattle(1067L, holdFrame = true))
        assertTrue(cadence.shouldPollBattle(1068L, holdFrame = true))
        // Let go: the schedule goes on from the last held frame.
        assertFalse(cadence.shouldPollBattle(1133L, holdFrame = false))
        assertTrue(cadence.shouldPollBattle(1134L, holdFrame = false))
    }

    @Test fun fastForwardDoesNotMultiplyTheReads() {
        val cadence = TelemetryCadence()
        var samples = 0
        var polls = 0
        // One second at 4x: 240 frames.
        for (frame in 0 until 240) {
            val nowMs = frame * 1000L / 240L
            if (cadence.shouldSample(nowMs, inBattle = false)) samples++
            if (cadence.shouldPollBattle(nowMs, holdFrame = false)) polls++
        }
        assertEquals(1, samples)
        assertEquals(15, polls) // ~70 ms apart: 4x frames land every ~4 ms
    }

    @Test fun aClockGoingBackAndAResetFireAtOnce() {
        val cadence = TelemetryCadence()
        assertTrue(cadence.shouldSample(5000L, inBattle = false))
        assertTrue(cadence.shouldPollBattle(5000L, holdFrame = false))
        assertTrue(cadence.shouldSample(4000L, inBattle = false))
        assertTrue(cadence.shouldPollBattle(4000L, holdFrame = false))
        assertFalse(cadence.shouldSample(4500L, inBattle = false))
        assertFalse(cadence.shouldPollBattle(4050L, holdFrame = false))
        cadence.reset()
        assertTrue(cadence.shouldSample(4500L, inBattle = false))
        assertTrue(cadence.shouldPollBattle(4050L, holdFrame = false))
    }
}
