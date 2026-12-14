package com.pokedaisy.app.companion.data

import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import org.junit.Assert.assertEquals
import org.junit.Test

class GameClockTest {
    private val utc = TimeZone.UTC
    private val noon = LocalDateTime(2026, 12, 2, 12, 30, 0)   // December: winter in Gen 5 ((12 - 1) % 4 = 3)

    @Test fun realIsNoShift() = assertEquals(0L, GameClock.offsetSeconds(noon, GameClock.Time.REAL, GameClock.Season.REAL, utc))

    @Test fun timesOfDayMoveTheHourToday() {
        assertEquals((23 - 12) * 3600L, GameClock.offsetSeconds(noon, GameClock.Time.NIGHT, GameClock.Season.REAL, utc))
        assertEquals((7 - 12) * 3600L, GameClock.offsetSeconds(noon, GameClock.Time.MORNING, GameClock.Season.REAL, utc))
        assertEquals((13 - 12) * 3600L, GameClock.offsetSeconds(noon, GameClock.Time.DAY, GameClock.Season.REAL, utc))
    }

    @Test fun seasonsMoveToTheNextMonthOfThem() {
        // Winter already: no move. Spring: January (next month). Autumn: March, three months on.
        assertEquals(0L, GameClock.offsetSeconds(noon, GameClock.Time.REAL, GameClock.Season.WINTER, utc))
        assertEquals(31 * 86400L, GameClock.offsetSeconds(noon, GameClock.Time.REAL, GameClock.Season.SPRING, utc))
        assertEquals((31 + 31 + 28) * 86400L, GameClock.offsetSeconds(noon, GameClock.Time.REAL, GameClock.Season.AUTUMN, utc))
    }

    @Test fun bothTogether() {
        val s = GameClock.offsetSeconds(noon, GameClock.Time.NIGHT, GameClock.Season.SPRING, utc)
        assertEquals(31 * 86400L + 11 * 3600L, s)
    }
}
