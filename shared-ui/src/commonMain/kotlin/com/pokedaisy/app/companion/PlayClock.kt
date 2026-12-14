package com.pokedaisy.app.companion

import com.pokedaisy.app.Prefs
import kotlin.time.TimeSource

/**
 * Play time for the Library's support window ([SupportAsk]): [tick] it now and then with whether the game is playing
 * (running in front, not paused); the time since the last tick counts only then, a step at most a minute (a stall adds
 * no lump). Kept in memory and added to [Prefs.playMillis] every 30 s of play and on [flush] (call it when the game
 * stops or goes to the background).
 */
class PlayClock(private val prefs: Prefs, private val now: () -> Long = { origin.elapsedNow().inWholeMilliseconds }) {
    private var last = -1L
    private var pending = 0L

    fun tick(playing: Boolean) {
        val t = now()
        if (last >= 0 && playing) pending += (t - last).coerceIn(0L, MAX_STEP)
        last = t
        if (pending >= FLUSH_AT) write()
    }

    fun flush() {
        write()
        last = -1 // the next tick starts the clock again: time away (in the background) never counts
    }

    private fun write() {
        if (pending > 0) prefs.playMillis += pending
        pending = 0
    }

    private companion object {
        val origin = TimeSource.Monotonic.markNow()
        const val MAX_STEP = 60_000L
        const val FLUSH_AT = 30_000L
    }
}
