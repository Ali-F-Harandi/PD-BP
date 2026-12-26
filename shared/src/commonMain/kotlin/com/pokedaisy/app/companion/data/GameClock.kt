package com.pokedaisy.app.companion.data

import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.number
import kotlinx.datetime.plus
import kotlinx.datetime.toInstant

/**
 * GAMEPLAY > GAME CLOCK (per game): the game's clock moved to a time of day ([Time]) and, in Black / White and their
 * sequels, a season ([Season]), as an offset from the device's clock ([offsetSeconds]) that the cores add to their own
 * (mGBA's wall-clock offset, melonDS's and DSperate's date set at boot / state load: pokedaisy_jni.c's pkSetClockOffset). The game's
 * clock keeps running from there; the offset is worked out again each time the game starts, so it starts at the pick.
 */
object GameClock {
    /** The time of day the game starts at. The hours are inside every game's window (Gen 2: morning 4-9, day 10-17,
     * night 18-3; Gen 4: 4-9 / 10-19 / 20-3; Gen 5's by season; Lazarus's night 20-6:59): 7:00, 13:00, 23:00. */
    enum class Time(val id: Int, val label: String, val hour: Int) {
        REAL(0, "REAL", -1), MORNING(1, "MORNING", 7), DAY(2, "DAY", 13), NIGHT(3, "NIGHT", 23);
        companion object { fun of(id: Int) = entries.firstOrNull { it.id == id } ?: REAL }
    }

    /** Gen 5's season: (month - 1) % 4, spring 0 (January, May, September) ... winter 3. */
    enum class Season(val id: Int, val label: String, val index: Int) {
        REAL(0, "REAL", -1), SPRING(1, "SPRING", 0), SUMMER(2, "SUMMER", 1), AUTUMN(3, "AUTUMN", 2), WINTER(4, "WINTER", 3);
        companion object { fun of(id: Int) = entries.firstOrNull { it.id == id } ?: REAL }
    }

    /**
     * Seconds to add to [now] so the game's clock shows [time] today and, with [season], the next month of that season
     * (this one when it already is): REAL / REAL = 0.
     */
    fun offsetSeconds(now: LocalDateTime, time: Time, season: Season, zone: TimeZone = TimeZone.currentSystemDefault()): Long {
        var date = now.date
        if (season != Season.REAL) {
            val current = (now.month.number - 1) % 4
            date = date.plus(DatePeriod(months = (season.index - current).mod(4)))
        }
        val hour = if (time == Time.REAL) now.hour else time.hour
        val target = LocalDateTime(date.year, date.month, date.day, hour, now.minute, now.second, now.nanosecond)
        return (target.toInstant(zone) - now.toInstant(zone)).inWholeSeconds
    }
}

/** Which games GAME CLOCK shows for (the host adds what its cores can move). */
object GameClockKinds {
    /** Every game the app plays but Gen 1's (no clock) and the PC games (their own). */
    val GameKind?.hasClock: Boolean get() = !isGen1 && !isPcGame
    /** Black / White and their sequels: SEASON too. */
    val GameKind?.hasSeasons: Boolean get() = isGen5
}
