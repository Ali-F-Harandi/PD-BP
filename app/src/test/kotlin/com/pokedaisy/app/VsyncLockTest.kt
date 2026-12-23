package com.pokedaisy.app

import org.junit.Assert.assertEquals
import org.junit.Test

/** [EmulatorEngine.vsyncLock]: when 1x follows the screen's refresh, and how many refreshes a frame. */
class VsyncLockTest {
    private fun lock(hz: Double, current: Int = 0) = EmulatorEngine.vsyncLock(hz, current)

    @Test
    fun startsPacingCloseToTheGamesRate() {
        assertEquals(1, lock(60.0))
        assertEquals(2, lock(120.0))
        assertEquals(1, lock(59.9))
        assertEquals(0, lock(90.0))   // judders either way: the timer
        assertEquals(0, lock(57.2))   // too far off to start on
        assertEquals(0, lock(0.0))
    }

    @Test
    fun aNoisyMeasureKeepsPacing() {
        // A Pixel 8 Pro on its 60 Hz screen, two seconds apart (PD-9EPFFK): it flipped to the timer and back each time.
        var n = lock(60.18)
        for (hz in listOf(58.83, 59.9, 61.61, 60.45, 58.52, 58.27, 57.2, 57.93, 61.22)) {
            n = lock(hz, n)
            assertEquals("at $hz Hz", 1, n)
        }
    }

    @Test
    fun aRealChangeOfRateStillTells() {
        assertEquals(1, lock(60.0, 2))    // 120 -> 60 Hz
        assertEquals(2, lock(120.0, 1))   // 60 -> 120 Hz
        assertEquals(0, lock(90.0, 1))    // 60 -> 90 Hz: the timer
        assertEquals(0, lock(54.0, 1))    // past the 5% band
    }
}
