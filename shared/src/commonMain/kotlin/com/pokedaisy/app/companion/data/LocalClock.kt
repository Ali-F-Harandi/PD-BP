package com.pokedaisy.app.companion.data

import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

/** The device's date and time now, in its own time zone: what java.time.LocalTime / LocalDate.now() and Calendar gave
 * (kotlinx-datetime, Kotlin Multiplatform: the iPad build has neither). */
fun localNow(): LocalDateTime = Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault())

/** GAME CLOCK's shift of the running game's clock, in seconds ([GameClock.offsetSeconds]): set by the host as the game
 * starts and on each change. 0 = the device's time. */
@kotlin.concurrent.Volatile var gameClockShiftSeconds = 0L

/** The running game's clock now: the device's, shifted by GAME CLOCK. What the companion's own reads of the game's
 * time of day and season fall back on (the DS games' hour and month). */
fun gameNow(): LocalDateTime =
    (Clock.System.now() + gameClockShiftSeconds.seconds).toLocalDateTime(TimeZone.currentSystemDefault())
