package com.pokedaisy.app

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import okio.FileSystem
import okio.Path
import okio.SYSTEM

/** STEADY's clip starts where the game's own music stands: game frames, not the wall clock. */
class SteadyMusicTest {
    private var now = 100_000L

    private fun withSteady(block: (SteadyMusic) -> Unit) {
        val fs = FileSystem.SYSTEM
        val dir: Path = FileSystem.SYSTEM_TEMPORARY_DIRECTORY / "pokedaisy-steady-${Random.nextLong().toULong()}"
        fs.createDirectories(dir)
        try {
            val cache = FfMusicCache(dir, "aabbccdd", freeBytes = { 1L shl 30 })
            for (key in listOf(ROUTE, BATTLE)) {
                cache.writeIntro(key, ShortArray(128) { 1000 }, 128, 48000)
                cache.writeClip(key, ShortArray(256) { 2000 }, 0, 256, 48000)
            }
            block(SteadyMusic(cache) { now })
        } finally {
            // notePlayed writes the cache's .played log off this thread, so it can land while the folder goes.
            runCatching { fs.deleteRecursively(dir) }
        }
    }

    /** One game frame of [key] at [speed]x: the wall clock moves 1 / speed of a frame. */
    private fun SteadyMusic.frame(key: String?, ff: Boolean, playhead: SongPlayhead? = null, speed: Int = 1) {
        observe(key, steadyEnabled = true, wantsFf = ff, request = {}, willRender = { true }, playhead = playhead)
        now += SteadyMusic.FRAME_MICROS / 1000L / speed
    }

    private fun SteadyMusic.playedMillis(): Long = now - assertNotNull(clip).songStartedAt

    @Test
    fun aClipStartsWhereTheGameHasGotToAfterEarlierFastForward() = withSteady { steady ->
        repeat(600) { steady.frame(ROUTE, ff = false) }               // 10 s at 1x
        repeat(2400) { steady.frame(ROUTE, ff = true, speed = 4) }     // 40 s of song in 10 s of FF
        assertNotNull(steady.clip)
        repeat(600) { steady.frame(ROUTE, ff = false) }               // 10 s at 1x: the clip goes
        assertNull(steady.clip)
        steady.frame(ROUTE, ff = true)
        // The game's music is 60 s in (the wall clock says 30): the clip has to be there too.
        assertEquals((3600 * SteadyMusic.FRAME_MICROS / 1000L).toDouble(), steady.playedMillis().toDouble(), 50.0)
    }

    @Test
    fun aFanfareHoldsTheSongWhereItWas() = withSteady { steady ->
        var clock = 0L
        fun tick(paused: Boolean) {
            if (!paused) clock += 1
            steady.frame(BATTLE, ff = false, SongPlayhead(paused, clock, tempo = 150))
        }
        repeat(300) { tick(paused = false) }
        repeat(240) { tick(paused = true) }   // a level-up fanfare: the battle theme waits, then goes on
        repeat(60) { tick(paused = false) }
        steady.frame(BATTLE, ff = true, SongPlayhead(false, clock, 150))
        assertEquals((361 * SteadyMusic.FRAME_MICROS / 1000L).toDouble(), steady.playedMillis().toDouble(), 50.0)
    }

    @Test
    fun theSameSongStartedAgainStartsTheClipAgain() = withSteady { steady ->
        var clock = 0L
        repeat(1200) { clock++; steady.frame(BATTLE, ff = true, SongPlayhead(false, clock, 150)) }
        val first = assertNotNull(steady.clip)
        clock = 0L
        steady.frame(BATTLE, ff = true, SongPlayhead(false, clock, 150))
        val again = assertNotNull(steady.clip)
        assertNotEquals(first, again)
        assertEquals((0L).toDouble(), steady.playedMillis().toDouble(), 50.0)
    }

    @Test
    fun aStateLoadedMidSongIsPlacedByTheSongsTicks() = withSteady { steady ->
        steady.frame(ROUTE, ff = false)
        // Loaded into a battle 20 s in, at two ticks a frame.
        steady.frame(BATTLE, ff = true, SongPlayhead(false, clock = 2400, tempo = 300))
        assertEquals((1200 * SteadyMusic.FRAME_MICROS / 1000L).toDouble(), steady.playedMillis().toDouble(), 50.0)
    }

    private companion object {
        const val ROUTE = "song_0001000"
        const val BATTLE = "song_0002000"
    }
}
