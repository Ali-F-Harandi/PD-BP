package com.pokedaisy.app

import com.pokedaisy.app.companion.data.GEN1_MUSIC_YELLOW
import com.pokedaisy.app.companion.data.Gen1Music
import kotlin.concurrent.Volatile
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okio.FileSystem
import okio.Path
import okio.SYSTEM

/** A music worker holds while its game is off the screen: nothing runs, the render core goes, and the song a player was
 * waiting for is recorded once they're back. */
class MusicRendererHoldTest {
    private val song = Gen1Music.key(2, 186)
    private val tables = GEN1_MUSIC_YELLOW.copy(songs = emptyList())

    /** A core that plays [song] once PlayMusic is called, its channels back where they were every [LOOP] frames. */
    private inner class FakeCore(private val log: Log) : SoundRenderCore {
        private var frame = 0
        private var playing = false
        override val sampleRate = 4800
        init { log.opened++ }
        override fun frame() { frame++; log.frames++; busy() }
        override fun audio(out: ShortArray): Int { for (i in 0 until 160) out[i] = ((frame * 37 + i) % 2000).toShort(); return 160 }
        override fun parkGba(spin: Long) = true
        override fun gbaSong(fn: Long, song: Int, alt: Int) = true
        override fun parkGb(spin: Int) = true
        override fun gbCall(fn: Int, a: Int, c: Int, ret: Int): Boolean { playing = true; return true }
        override fun close() { log.closed++ }
        override fun readCoreMemory(addr: Long, size: Int): ByteArray = ByteArray(size).also {
            if (!playing) return it
            when (addr) {
                tables.audioRomBank -> it[0] = 2
                tables.channelSoundIds -> it[0] = 186.toByte()
                tables.channelState[0].first -> { it[0] = (frame % LOOP).toByte(); it[1] = (frame % LOOP shr 8).toByte() }
            }
        }
        /** A frame takes a moment, so a hold lands in the middle of the song. */
        private fun busy() { val t = kotlin.time.TimeSource.Monotonic.markNow(); while (log.slow && t.elapsedNow().inWholeMicroseconds < 500) Unit }
    }

    private class Log {
        @Volatile var opened = 0
        @Volatile var closed = 0
        @Volatile var frames = 0
        @Volatile var slow = true
    }

    private suspend fun until(what: () -> Boolean) = withTimeout(20_000) { while (!what()) delay(2) }

    @Test
    fun aHeldWorkerLetsGoAndPicksTheSongUpAgain() = runBlocking {
        val dir: Path = FileSystem.SYSTEM_TEMPORARY_DIRECTORY / "pokedaisy-hold-${Random.nextLong().toULong()}"
        FileSystem.SYSTEM.createDirectories(dir)
        val log = Log()
        val cache = FfMusicCache(dir, "aabbccdd", gameBoy = true, freeBytes = { 1L shl 30 })
        val worker = Gen1MusicRenderer(dir / "game.gb", tables, cache, MusicRenderHost(open = { FakeCore(log) }))
        try {
            worker.request(song)
            worker.start()
            until { log.frames > 700 }   // past the boot's 600: in the song
            worker.hold(true)
            until { log.closed == 1 }
            val at = log.frames
            delay(60)
            assertEquals(at, log.frames, "nothing runs while held")
            assertFalse(cache.complete(song))
            assertTrue(worker.willRender(song), "still on its way")

            log.slow = false
            worker.hold(false)
            until { cache.complete(song) }
            assertEquals(2, log.opened)

            worker.hold(true)
            worker.stop()
            until { log.closed == log.opened }   // a stop while held ends it
        } finally {
            worker.stop()
            FileSystem.SYSTEM.deleteRecursively(dir)
        }
    }

    private companion object { const val LOOP = 900 }
}
