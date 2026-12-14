package com.pokedaisy.app.companion

import com.pokedaisy.app.Prefs
import kotlin.test.Test
import kotlin.test.assertEquals

class PlayClockTest {
    @Test fun countsOnlyPlayingTimeInCappedSteps() {
        val prefs = Prefs(PrefsCompanionSettingsTest.Store())
        var t = 0L
        val clock = PlayClock(prefs) { t }
        clock.tick(true)            // the first tick only starts the clock
        t = 10_000; clock.tick(true)
        t = 20_000; clock.tick(false) // paused: not counted
        assertEquals(0L, prefs.playMillis) // still under 30 s, kept in memory
        t = 25_000; clock.tick(true)
        t = 600_000; clock.tick(true) // a stall counts a minute at most
        assertEquals(75_000L, prefs.playMillis)
        t = 605_000; clock.tick(true)
        clock.flush()
        assertEquals(80_000L, prefs.playMillis)
        t = 900_000; clock.tick(true) // back from the background: the time away isn't play
        t = 905_000; clock.tick(true)
        clock.flush()
        assertEquals(85_000L, prefs.playMillis)
    }
}
