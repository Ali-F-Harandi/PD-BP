package com.pokedaisy.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The DS layouts' copies of the game's picture: once a second where they're quick, rarer the slower they are. */
class ShotPaceTest {
    @Test
    fun quickCopiesKeepTheirSecond() {
        val pace = ShotPace()
        assertTrue(pace.allows(0, full = false))
        pace.took(50, now = 1_050)
        assertTrue(pace.allows(2_000, full = false))
        assertTrue(pace.allows(1_051, full = true)) // a menu opening right after one
    }

    @Test
    fun slowCopiesWaitLongerAndRecover() {
        val pace = ShotPace()
        pace.took(2_000, now = 10_000)
        assertFalse(pace.allows(11_000, full = false))
        assertFalse(pace.allows(11_000, full = true))
        assertTrue(pace.allows(48_000, full = false))
        pace.took(60_000, now = 100_000)
        assertTrue(pace.allows(100_000 + ShotPace.MAX_REST_MS, full = false))
        pace.took(20, now = 500_000)
        assertTrue(pace.allows(500_500, full = false))
    }
}
