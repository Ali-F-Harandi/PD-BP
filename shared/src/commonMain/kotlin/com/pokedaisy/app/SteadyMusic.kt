package com.pokedaisy.app

import okio.Path

/**
 * The on-device recording that follows the current song through fast-forward and SMART's 1× stretches.
 * [songStartedAt] is on the host's monotonic clock: when the song would have started had the game played it at 1x
 * all along, so playback starts where the game's own music stands (not where the wall clock says) and runs from there.
 */
data class SteadyMusicClip(val loop: Path, val intro: Path?, val songStartedAt: Long)

/**
 * Where the game's own background music stands, read each frame (a GBA game's m4a BGM player: [paused] = its
 * MUSICPLAYER_STATUS_PAUSE bit, which a fanfare sets while it plays over the song; [clock] = the song's ticks so far;
 * [tempo] = tempoI, the ticks per frame times 150). Null where the game's sound engine isn't read this way.
 */
data class SongPlayhead(val paused: Boolean, val clock: Long, val tempo: Int) {
    /** The song's frames so far, worked out from its ticks: for a song the watch didn't see from its first frame. */
    fun framesSoFar(): Long = if (tempo <= 0) 0L else clock * TICK / tempo

    /** True when the ticks moved in a way playing on can't explain: the song restarted, a state was loaded, REWIND. */
    fun jumpedFrom(earlier: Long): Boolean = clock < earlier || clock - earlier > MAX_TICKS_A_FRAME

    /** The game started the song again from its top (m4aMPlayStart zeroes the clock), as opposed to a jump mid-song. */
    fun startedAgainFrom(earlier: Long): Boolean = clock < earlier && clock <= MAX_TICKS_A_FRAME

    private companion object {
        const val TICK = 150             // m4a's tempo counter: a tick each time it passes 150
        const val MAX_TICKS_A_FRAME = 8L // tempoI tops out at 510 (a tempo byte of 255, doubled): under 4 ticks a frame
    }
}

/** The same song, cache ownership and pending-vs-fallback decisions on both hosts. Frame thread only. */
class SteadyMusic(private val cache: FfMusicCache, private val nowMillis: () -> Long) {
    private var songKey: String? = null
    /** The game frames the song has played: its position in the game's own time, which FF runs faster than the
     *  clock. Frames its player sat paused (a fanfare) don't count, as the song doesn't move on during them. */
    private var songFrames = 0L
    private var lastClock = -1L
    private var requested: String? = null

    var clip: SteadyMusicClip? = null
        private set
    var awaitingClip = false
        private set

    fun observe(
        key: String?, steadyEnabled: Boolean, wantsFf: Boolean, request: (String) -> Unit, willRender: (String) -> Boolean,
        playhead: SongPlayhead? = null,
    ) {
        var restarted = false
        if (key != null) {
            if (key != songKey) {
                songKey = key
                songFrames = playhead?.framesSoFar() ?: 0L
            } else if (playhead != null && lastClock >= 0 && playhead.jumpedFrom(lastClock)) {
                songFrames = playhead.framesSoFar()
                // Only a real new start replaces a clip that's playing: REWIND steps the clock back every frame.
                restarted = playhead.startedAgainFrom(lastClock)
            } else if (playhead?.paused != true) {
                songFrames++
            }
            lastClock = playhead?.clock ?: -1L
        }
        if (!steadyEnabled) requested = null
        else if (key != null && key != requested) {
            requested = key
            cache.notePlayed(key)
            if (!cache.complete(key)) request(key)
        }
        val loop = if (wantsFf && steadyEnabled && key != null) cache.fileIfCached(key) else null
        if (loop != clip?.loop || restarted && loop != null) {
            clip = if (loop != null && key != null) SteadyMusicClip(loop, cache.introIfCached(key), songStartedAt()) else null
        }
        awaitingClip = wantsFf && steadyEnabled && loop == null && key != null && willRender(key)
    }

    /** The app was paused [millis] with a clip up: the clip picks up where it was, not that much further on. */
    fun holdFor(millis: Long) {
        if (songKey == null) return
        clip = clip?.let { it.copy(songStartedAt = it.songStartedAt + millis.coerceAtLeast(0L)) }
    }

    /** Now, less the time the song has played at the game's own speed. */
    private fun songStartedAt(): Long = nowMillis() - songFrames * FRAME_MICROS / 1000L

    companion object {
        /** A GBA / Game Boy frame: 280,896 cycles of 16.78 MHz (59.7275 frames a second). */
        const val FRAME_MICROS = 16_743L
    }
}

/** Where a steady clip starts when FF begins midway through a song. Frames use the clip's original sample rate. */
class SteadyMusicPosition(val insideIntro: Boolean, val frame: Long) {
    companion object {
        fun at(elapsedMillis: Long, rate: Int, introFrames: Long, loopFrames: Long): SteadyMusicPosition {
            val frames = elapsedMillis.coerceAtLeast(0L) * rate / 1000L
            return if (frames < introFrames) SteadyMusicPosition(true, frames)
            else SteadyMusicPosition(false, (frames - introFrames) % loopFrames.coerceAtLeast(1L))
        }
    }
}
