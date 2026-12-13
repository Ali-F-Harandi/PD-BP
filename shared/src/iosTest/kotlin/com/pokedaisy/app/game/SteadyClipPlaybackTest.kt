@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.pokedaisy.app.game

import com.pokedaisy.app.FlacWriter
import com.pokedaisy.app.SteadyMusicClip
import com.pokedaisy.app.SteadyMusicPosition
import com.pokedaisy.app.companion.data.readBytes
import com.pokedaisy.app.companion.data.writeBytes
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.atomicfu.atomic
import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized
import kotlinx.cinterop.get
import okio.FileSystem
import okio.Path
import okio.Path.Companion.toPath
import okio.SYSTEM
import platform.AVFAudio.AVAudioEngine
import platform.AVFAudio.AVAudioEngineManualRenderingModeOffline
import platform.AVFAudio.AVAudioEngineManualRenderingStatusSuccess
import platform.AVFAudio.AVAudioFormat
import platform.AVFAudio.AVAudioPCMBuffer
import platform.AVFAudio.AVAudioPlayerNode
import platform.Foundation.NSNotificationCenter
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSUUID
import platform.UIKit.UIApplicationDidReceiveMemoryWarningNotification
import platform.darwin.DISPATCH_TIME_NOW
import platform.darwin.dispatch_semaphore_create
import platform.darwin.dispatch_semaphore_signal
import platform.darwin.dispatch_semaphore_t
import platform.darwin.dispatch_semaphore_wait
import platform.darwin.dispatch_time

class SteadyClipPlaybackTest {
    private val rate = 48000

    private fun waitSemaphore(sem: dispatch_semaphore_t, label: String, timeoutSeconds: Long = 5L) {
        val deadline = dispatch_time(DISPATCH_TIME_NOW, timeoutSeconds * 1_000_000_000L)
        assertEquals(0L, dispatch_semaphore_wait(sem, deadline), "timed out waiting for $label")
    }

    private fun withOfflineEngine(
        maxFrames: UInt = 64u,
        block: (dir: Path, engine: AVAudioEngine, node: AVAudioPlayerNode, format: AVAudioFormat) -> Unit,
    ) {
        val fs = FileSystem.SYSTEM
        val dir = NSTemporaryDirectory().toPath() / "steady-${NSUUID().UUIDString}"
        fs.createDirectories(dir)
        val engine = AVAudioEngine()
        try {
            val format = AVAudioFormat(standardFormatWithSampleRate = rate.toDouble(), channels = 2u)
            val node = AVAudioPlayerNode()
            engine.attachNode(node)
            engine.connect(node, to = engine.mainMixerNode, format = format)
            assertTrue(
                engine.enableManualRenderingMode(
                    AVAudioEngineManualRenderingModeOffline,
                    format = format,
                    maximumFrameCount = maxFrames,
                    error = null,
                ),
            )
            assertTrue(engine.startAndReturnError(null))
            block(dir, engine, node, format)
        } finally {
            engine.stop()
            fs.deleteRecursively(dir)
        }
    }

    private fun renderSamples(
        engine: AVAudioEngine,
        format: AVAudioFormat,
        chunkFrames: UInt,
        chunks: Int,
    ): List<Float> {
        val buffer = AVAudioPCMBuffer(format, frameCapacity = chunkFrames)
        val samples = ArrayList<Float>(chunkFrames.toInt() * chunks)
        repeat(chunks) {
            assertEquals(
                AVAudioEngineManualRenderingStatusSuccess,
                engine.renderOffline(chunkFrames, toBuffer = buffer, error = null),
            )
            val channel = assertNotNull(assertNotNull(buffer.floatChannelData)[0])
            repeat(buffer.frameLength.toInt()) { samples += channel[it] }
        }
        return samples
    }

    private fun writeClip(path: Path, frames: Int, sampleAt: (Int) -> Short): Path {
        val pcm = ShortArray(frames * 2) { idx -> sampleAt(idx / 2) }
        FlacWriter.write(path, pcm, pcm.size, rate)
        return path
    }

    @Test
    fun nativeDecoderPlaysTheRemainingIntroAndRepeatsTheLoopInOrder() = withOfflineEngine { dir, engine, node, format ->
        val intro = writeClip(dir / "intro.flac", 128) { 16000 }
        val loop = writeClip(dir / "loop.flac", 192) { if (it < 96) -8000 else 8000 }
        val music = SteadyClipPlayback.Prepared(
            SteadyMusicClip(loop, intro, 0L),
            SteadyMusicPosition(insideIntro = true, frame = 64L),
        )
        music.play(node)
        val samples = renderSamples(engine, format, 64u, 8)
        val start = samples.indexOfFirst { abs(it - 16000f / 32768) < 0.01f }
        assertTrue(start >= 0, "decoded intro is inaudible")
        for (offset in 0 until 64 + 2 * 192) {
            val expected = if (offset < 64) 16000f else if ((offset - 64) % 192 < 96) -8000f else 8000f
            assertTrue(abs(samples[start + offset] - expected / 32768) < 0.01f, "sample $offset at the intro or loop seam")
        }
        node.stop()
    }

    @Test
    fun lruCacheHitAvoidsReDecodingAndEvictsLeastRecentlyUsed() = withOfflineEngine { dir, engine, node, format ->
        val routeIntro = writeClip(dir / "route.intro.flac", 128) { 14000 }
        val routeLoop = writeClip(dir / "route.flac", 192) { -6000 }
        val battleLoop = writeClip(dir / "battle.flac", 192) { 10000 }
        val centerLoop = writeClip(dir / "center.flac", 192) { -12000 }

        var now = 10_000L
        val eventsLock = SynchronizedObject()
        val playEvents = ArrayList<Pair<Path, Boolean>>()
        val playback = SteadyClipPlayback(
            node = node,
            cacheCapacity = 2,
            firstChunkFrames = 64,
            streamChunkFrames = 64,
            clockMillis = { now },
            onPlayStarted = { clip, hit -> synchronized(eventsLock) { playEvents += clip.loop to hit } },
        )
        try {
            // 1. Route (miss -> decode #1, cached: [route])
            playback.select(SteadyMusicClip(routeLoop, routeIntro, songStartedAt = now))
            playback.awaitIdle()
            assertEquals(1, playback.decodeOpenCount)
            assertEquals(1, playback.cacheSize)

            // 2. Battle (miss -> decode #2, cached: [route, battle])
            now += 5_000L
            playback.select(SteadyMusicClip(battleLoop, null, songStartedAt = now))
            playback.awaitIdle()
            assertEquals(2, playback.decodeOpenCount)
            assertEquals(2, playback.cacheSize)

            // 3. Return to Route with a new songStartedAt (cache HIT -> 0 decodes, refreshes route: [battle, route])
            now += 5_000L
            playback.select(SteadyMusicClip(routeLoop, routeIntro, songStartedAt = now))
            playback.awaitIdle()
            assertEquals(2, playback.decodeOpenCount)
            assertEquals(2, playback.cacheSize)

            // Verify the cached route clip actually plays intro -> loop cleanly.
            val samples = renderSamples(engine, format, 64u, 7)
            val start = samples.indexOfFirst { abs(it - 14000f / 32768) < 0.01f }
            assertTrue(start >= 0, "cached route intro should be audible")
            for (offset in 0 until 128 + 192) {
                val expected = if (offset < 128) 14000f else -6000f
                assertTrue(abs(samples[start + offset] - expected / 32768) < 0.01f, "cached sample $offset mismatch")
            }

            // 4. PokeCenter (miss -> decode #3, evicts LRU=battle, cached: [route, center])
            now += 5_000L
            playback.select(SteadyMusicClip(centerLoop, null, songStartedAt = now))
            playback.awaitIdle()
            assertEquals(3, playback.decodeOpenCount)
            assertEquals(2, playback.cacheSize)

            // 5. Route is still cached (HIT -> decodeOpenCount stays 3)
            now += 5_000L
            playback.select(SteadyMusicClip(routeLoop, routeIntro, songStartedAt = now))
            playback.awaitIdle()
            assertEquals(3, playback.decodeOpenCount)

            // 6. Battle was evicted (MISS -> decode #4)
            now += 5_000L
            playback.select(SteadyMusicClip(battleLoop, null, songStartedAt = now))
            playback.awaitIdle()
            assertEquals(4, playback.decodeOpenCount)

            // 7. Memory warning clears the in-memory LRU cache.
            NSNotificationCenter.defaultCenter.postNotificationName(UIApplicationDidReceiveMemoryWarningNotification, `object` = null)
            assertEquals(0, playback.cacheSize)

            // 8. Switching back to Route after memory warning re-decodes (decode #5).
            now += 5_000L
            playback.select(SteadyMusicClip(routeLoop, routeIntro, songStartedAt = now))
            playback.awaitIdle()
            assertEquals(5, playback.decodeOpenCount)
            assertEquals(1, playback.cacheSize)

            // 9. Overwriting the clip on disk invalidates its stale cached entry on next switch (decode #6).
            writeClip(routeLoop, 256) { -9000 }
            now += 5_000L
            playback.select(SteadyMusicClip(routeLoop, routeIntro, songStartedAt = now))
            playback.awaitIdle()
            assertEquals(6, playback.decodeOpenCount)

            val recorded = synchronized(eventsLock) { playEvents.toList() }
            assertEquals(
                listOf(
                    routeLoop to false,
                    battleLoop to false,
                    routeLoop to true,
                    centerLoop to false,
                    routeLoop to true,
                    battleLoop to false,
                    routeLoop to false,
                    routeLoop to false,
                ),
                recorded,
            )
        } finally {
            playback.close()
        }
        assertEquals(0, playback.cacheSize)
        assertFalse(playback.hasMusic)
    }

    @Test
    fun chunkedFirstPlayRendersLiveBeforeRemainderFinishesAndStaysSampleExact() = withOfflineEngine { dir, engine, node, format ->
        val introFrames = 160
        val loopFrames = 256
        val intro = writeClip(dir / "chunk.intro.flac", introFrames) { if (it < 80) 15000 else 7500 }
        val loop = writeClip(dir / "chunk.flac", loopFrames) { if (it < 128) -10000 else 10000 }

        val decodedAtPlayStart = atomic(-1)
        val decodedSoFar = atomic(0)
        val firstChunkPlayed = dispatch_semaphore_create(0)
        val allowRemainingDecode = dispatch_semaphore_create(0)
        val gated = atomic(false)
        val releasedGate = atomic(false)

        fun releaseGate() {
            if (releasedGate.compareAndSet(false, true)) dispatch_semaphore_signal(allowRemainingDecode)
        }

        val playback = SteadyClipPlayback(
            node = node,
            cacheCapacity = 2,
            firstChunkFrames = 48,
            streamChunkFrames = 64,
            clockMillis = { 0L },
            onDecodeChunk = { _, total ->
                decodedSoFar.value = total
                // Block on the second chunk until node.play() from chunk 1 has run AND live rendering has been verified.
                if (total > 48 && gated.compareAndSet(false, true)) {
                    dispatch_semaphore_wait(allowRemainingDecode, dispatch_time(DISPATCH_TIME_NOW, 5_000_000_000L))
                }
            },
            onPlayStarted = { _, cacheHit ->
                assertFalse(cacheHit)
                decodedAtPlayStart.value = decodedSoFar.value
                dispatch_semaphore_signal(firstChunkPlayed)
            },
        )
        try {
            playback.select(SteadyMusicClip(loop, intro, songStartedAt = 0L))
            waitSemaphore(firstChunkPlayed, "first chunk play start")

            assertTrue(
                decodedAtPlayStart.value in 48 until (introFrames + loopFrames),
                "expected playback to start before full decode completed, decoded=${decodedAtPlayStart.value}",
            )

            // Render the first chunk LIVE while the remaining decode is still blocked!
            val earlySamples = renderSamples(engine, format, 32u, 1)
            val earlyAudible = earlySamples.indexOfFirst { abs(it - 15000f / 32768) < 0.01f }
            assertTrue(earlyAudible >= 0, "first chunk should already be rendering before remainder decodes")

            // Now allow the remainder to finish decoding and verify seamless sample-exact continuation.
            releaseGate()
            playback.awaitIdle()
            assertEquals(1, playback.cacheSize)

            val restSamples = renderSamples(engine, format, 64u, 14)
            val allSamples = earlySamples + restSamples
            val start = allSamples.indexOfFirst { abs(it - 15000f / 32768) < 0.01f }
            assertTrue(start >= 0, "chunked intro is inaudible")
            for (offset in 0 until introFrames + 2 * loopFrames) {
                val expected = when {
                    offset < 80 -> 15000f
                    offset < introFrames -> 7500f
                    (offset - introFrames) % loopFrames < 128 -> -10000f
                    else -> 10000f
                }
                assertTrue(
                    abs(allSamples[start + offset] - expected / 32768) < 0.01f,
                    "sample $offset mismatch (got=${allSamples[start + offset]}, expected=${expected / 32768})",
                )
            }
        } finally {
            releaseGate()
            playback.close()
        }
    }

    @Test
    fun rapidSwitchCancelsInFlightChunkedDecodeWithoutOverlapOrCachePollution() = withOfflineEngine { dir, engine, node, format ->
        val trackA = writeClip(dir / "trackA.flac", 512) { 14000 }
        val trackB = writeClip(dir / "trackB.flac", 192) { -14000 }

        val clipA = SteadyMusicClip(trackA, null, songStartedAt = 0L)
        val clipB = SteadyMusicClip(trackB, null, songStartedAt = 0L)

        val trackAMidDecode = dispatch_semaphore_create(0)
        val resumeTrackA = dispatch_semaphore_create(0)
        val trackAPausedOnce = atomic(false)
        val resumedGate = atomic(false)
        val trackADecodedFrames = atomic(0)

        fun releaseGate() {
            if (resumedGate.compareAndSet(false, true)) dispatch_semaphore_signal(resumeTrackA)
        }

        val playback = SteadyClipPlayback(
            node = node,
            cacheCapacity = 4,
            firstChunkFrames = 48,
            streamChunkFrames = 64,
            clockMillis = { 0L },
            onDecodeChunk = { clip, total ->
                if (clip.loop == trackA) {
                    trackADecodedFrames.value = total
                    // Pause right after the second read (after chunk 1 has started playing) to simulate a rapid switch mid-decode.
                    if (total > 48 && trackAPausedOnce.compareAndSet(false, true)) {
                        dispatch_semaphore_signal(trackAMidDecode)
                        dispatch_semaphore_wait(resumeTrackA, dispatch_time(DISPATCH_TIME_NOW, 5_000_000_000L))
                    }
                }
            },
        )
        try {
            playback.select(clipA)
            waitSemaphore(trackAMidDecode, "track A mid-decode gate")

            // Rapidly switch away from A -> null -> B while A is paused mid-decode.
            playback.select(null)
            playback.select(clipB)
            releaseGate()

            playback.awaitIdle()

            assertTrue(playback.hasMusic)
            // Track A must have aborted before decoding the entire 512 frames and must NOT be promoted into the LRU cache.
            assertTrue(
                trackADecodedFrames.value < 512,
                "track A should abort mid-decode, but decoded ${trackADecodedFrames.value} frames",
            )
            assertEquals(1, playback.cacheSize, "only completed track B should be cached")

            // Rendered output must contain only track B's waveform (-14000) and never leak track A (+14000).
            val samples = renderSamples(engine, format, 64u, 8)
            val bStart = samples.indexOfFirst { abs(it - (-14000f / 32768)) < 0.01f }
            assertTrue(bStart >= 0, "track B should be audible after rapid switch")
            for (offset in 0 until 2 * 192) {
                assertTrue(
                    abs(samples[bStart + offset] - (-14000f / 32768)) < 0.01f,
                    "unexpected sample at $offset after rapid switch: ${samples[bStart + offset]}",
                )
            }
            assertFalse(
                samples.any { abs(it - 14000f / 32768) < 0.01f },
                "stale track A samples leaked into playback after rapid switch",
            )
        } finally {
            releaseGate()
            playback.close()
        }
    }

    @Test
    fun midStreamDecodeErrorFailsCleanlyWithoutLoopingOrCachingPartialPrefix() = withOfflineEngine(maxFrames = 1024u) { dir, engine, node, format ->
        // Write a multi-block non-constant FLAC so truncating the tail breaks decoding AFTER chunk 1 succeeds.
        val totalFrames = FlacWriter.BLOCK * 4
        val badLoop = writeClip(dir / "truncated.flac", totalFrames) { i ->
            (((i * 37) % 16000) - 8000).toShort()
        }
        val bytes = badLoop.readBytes()
        // Keep the FLAC header + first ~2 blocks, truncating the trailing blocks so later reads error or hit premature EOF.
        badLoop.writeBytes(bytes.copyOf((bytes.size * 45) / 100))

        val playback = SteadyClipPlayback(
            node = node,
            cacheCapacity = 4,
            firstChunkFrames = 2048,
            streamChunkFrames = 2048,
            clockMillis = { 0L },
        )
        try {
            playback.select(SteadyMusicClip(badLoop, null, songStartedAt = 0L))
            playback.awaitIdle()

            assertFalse(playback.hasMusic, "mid-stream decode error must route through failure path")
            assertEquals(0, playback.cacheSize, "partial decoded prefix must never be promoted to LRU cache")

            // Node must be stopped (silent), never looping the partial prefix.
            val samples = renderSamples(engine, format, 1024u, 4)
            assertTrue(samples.all { abs(it) < 0.0001f }, "stopped node after decode error must not loop partial prefix")
        } finally {
            playback.close()
        }
    }

    @Test
    fun coldLateOffsetSeeksDirectlySoFirstChunkDecodeWorkIsBounded() = withOfflineEngine(maxFrames = 1024u) { dir, engine, node, format ->
        // 12 FLAC blocks (49,152 frames = 1.024 s at 48 kHz), with each 4096-frame block carrying a distinct amplitude.
        val blockCount = 12
        val totalFrames = FlacWriter.BLOCK * blockCount
        fun blockSample(frame: Int): Short {
            val block = (frame / FlacWriter.BLOCK) % blockCount
            return ((block + 1) * 2000).toShort()
        }
        val loop = writeClip(dir / "late_offset.flac", totalFrames, ::blockSample)

        // Start 700 ms in -> frame 33,600 (inside block 8: 8 * 4096 = 32,768).
        val elapsedMs = 700L
        val expectedStartFrame = (elapsedMs * rate / 1000L).toInt()
        val firstChunk = 2048

        val decodedSoFar = atomic(0)
        val decodedAtPlayStart = atomic(-1)
        val playStarted = dispatch_semaphore_create(0)
        val allowRemainder = dispatch_semaphore_create(0)
        val gated = atomic(false)
        val released = atomic(false)

        fun releaseGate() {
            if (released.compareAndSet(false, true)) dispatch_semaphore_signal(allowRemainder)
        }

        val playback = SteadyClipPlayback(
            node = node,
            cacheCapacity = 2,
            firstChunkFrames = firstChunk,
            streamChunkFrames = 4096,
            clockMillis = { elapsedMs },
            onDecodeChunk = { _, total ->
                decodedSoFar.value = total
                if (total > firstChunk && gated.compareAndSet(false, true)) {
                    dispatch_semaphore_wait(allowRemainder, dispatch_time(DISPATCH_TIME_NOW, 5_000_000_000L))
                }
            },
            onPlayStarted = { _, hit ->
                assertFalse(hit)
                decodedAtPlayStart.value = decodedSoFar.value
                dispatch_semaphore_signal(playStarted)
            },
        )
        try {
            playback.select(SteadyMusicClip(loop, null, songStartedAt = 0L))
            waitSemaphore(playStarted, "late-offset play start")

            // Direct seek must avoid decoding frames 0..expectedStartFrame (33,600) before starting playback!
            val maxAllowedFirstDecode = firstChunk + FlacWriter.BLOCK
            assertTrue(
                decodedAtPlayStart.value in firstChunk..maxAllowedFirstDecode,
                "expected bounded first-chunk decode <= $maxAllowedFirstDecode for late offset $expectedStartFrame, got ${decodedAtPlayStart.value}",
            )

            releaseGate()
            playback.awaitIdle()
            assertEquals(1, playback.cacheSize, "completed late-offset clip should backfill and promote to LRU")

            // Verify rendered audio starts at expectedStartFrame (block 8), wraps cleanly to block 0, and loops seamlessly.
            val tailFrames = totalFrames - expectedStartFrame
            val neededFrames = tailFrames + totalFrames + 1024
            val chunks = (neededFrames + 1023) / 1024
            val samples = renderSamples(engine, format, 1024u, chunks)
            val expectedFirst = blockSample(expectedStartFrame) / 32768f
            val start = samples.indexOfFirst { abs(it - expectedFirst) < 0.01f }
            assertTrue(start >= 0, "late-offset audio did not start at expected block 8 level")

            // Spot-check across tail, wrap boundary (frame 0), and full loop continuation.
            val checkOffsets = listOf(0, 100, tailFrames - 1, tailFrames, tailFrames + 100, tailFrames + FlacWriter.BLOCK, tailFrames + totalFrames - 1)
            for (off in checkOffsets) {
                val frame = (expectedStartFrame + off) % totalFrames
                val expected = blockSample(frame) / 32768f
                assertTrue(
                    abs(samples[start + off] - expected) < 0.01f,
                    "late-offset sample mismatch at offset $off (frame $frame): got=${samples[start + off]}, expected=$expected",
                )
            }
        } finally {
            releaseGate()
            playback.close()
        }
    }

    @Test
    fun atomicFileReplacementMidBackfillKeepsOriginalStreamConsistentAndSkipsStaleCachePromotion() = withOfflineEngine(maxFrames = 1024u) { dir, engine, node, format ->
        // Version 1: 12 blocks with positive block-indexed amplitudes.
        val v1Blocks = 12
        val v1Frames = FlacWriter.BLOCK * v1Blocks
        fun v1Sample(frame: Int): Short = (((frame / FlacWriter.BLOCK) % v1Blocks + 1) * 2000).toShort()
        val loop = writeClip(dir / "replaced.flac", v1Frames, ::v1Sample)

        val elapsedMs = 700L // frame 33,600 (inside block 8), forces prefix backfill [0..33,600)
        val expectedStartFrame = (elapsedMs * rate / 1000L).toInt()
        val firstChunk = 2048

        val playStarted = dispatch_semaphore_create(0)
        val allowBackfill = dispatch_semaphore_create(0)
        val gated = atomic(false)
        val released = atomic(false)

        fun releaseGate() {
            if (released.compareAndSet(false, true)) dispatch_semaphore_signal(allowBackfill)
        }

        val playback = SteadyClipPlayback(
            node = node,
            cacheCapacity = 2,
            firstChunkFrames = firstChunk,
            streamChunkFrames = 4096,
            clockMillis = { elapsedMs },
            onDecodeChunk = { _, total ->
                if (total > firstChunk && gated.compareAndSet(false, true)) {
                    dispatch_semaphore_wait(allowBackfill, dispatch_time(DISPATCH_TIME_NOW, 5_000_000_000L))
                }
            },
            onPlayStarted = { _, _ -> dispatch_semaphore_signal(playStarted) },
        )
        try {
            playback.select(SteadyMusicClip(loop, null, songStartedAt = 0L))
            waitSemaphore(playStarted, "v1 play start")

            // Atomically replace the FLAC on disk while the first AVAudioFile handle is still streaming/backfilling.
            writeClip(loop, FlacWriter.BLOCK * 8) { -15000 }

            releaseGate()
            playback.awaitIdle()

            // Original stream must stay healthy and play v1 consistently (no v2 splice), and must NOT cache v1 under v2's path.
            assertTrue(playback.hasMusic, "replacing file on disk mid-backfill must not abort the active stream")
            assertEquals(0, playback.cacheSize, "stale v1 buffers must not be promoted after file stamp changed")

            val tailFrames = v1Frames - expectedStartFrame
            val samples = renderSamples(engine, format, 1024u, (tailFrames + v1Frames + 1024) / 1024)
            val start = samples.indexOfFirst { abs(it - v1Sample(expectedStartFrame) / 32768f) < 0.01f }
            assertTrue(start >= 0, "v1 audio should be audible")
            assertFalse(
                samples.any { abs(it - (-15000f / 32768f)) < 0.01f },
                "v2 samples must never splice into v1's in-flight stream",
            )
            // Verify wrapped prefix frame 0 came from v1 (block 0 = 2000), not v2 (-15000).
            assertTrue(
                abs(samples[start + tailFrames] - v1Sample(0) / 32768f) < 0.01f,
                "wrapped prefix must come from original v1 handle",
            )

            // Next switch to the path decodes v2 and promotes v2 into the LRU cache.
            playback.select(SteadyMusicClip(loop, null, songStartedAt = elapsedMs))
            playback.awaitIdle()
            assertEquals(2, playback.decodeOpenCount)
            assertEquals(1, playback.cacheSize)
        } finally {
            releaseGate()
            playback.close()
        }
    }

    @Test
    fun corruptOptionalIntroAfterElapsedOffsetKeepsLoopPlayingAndSkipsLruPromotion() = withOfflineEngine(maxFrames = 1024u) { dir, engine, node, format ->
        // Multi-block intro (16,384 frames = ~341 ms), truncated mid-stream so open succeeds but full decode fails.
        val introFrames = FlacWriter.BLOCK * 4
        val badIntro = writeClip(dir / "bad.intro.flac", introFrames) { i ->
            (((i * 53) % 16000) - 8000).toShort()
        }
        val introBytes = badIntro.readBytes()
        badIntro.writeBytes(introBytes.copyOf((introBytes.size * 45) / 100))

        val loop = writeClip(dir / "healthy.flac", 256) { 12000 }

        // Elapsed time (1000 ms) is past the ~341 ms intro, so playback starts directly in the loop and
        // intro decode is only an optional cache-promotion step.
        val playback = SteadyClipPlayback(
            node = node,
            cacheCapacity = 2,
            firstChunkFrames = 256,
            streamChunkFrames = 2048,
            clockMillis = { 1000L },
        )
        try {
            playback.select(SteadyMusicClip(loop, badIntro, songStartedAt = 0L))
            playback.awaitIdle()

            assertTrue(playback.hasMusic, "optional cache-only intro failure must not stop a healthy playing loop")
            assertEquals(0, playback.cacheSize, "clip with failed optional intro must not be promoted to LRU cache")

            val samples = renderSamples(engine, format, 1024u, 2)
            assertTrue(
                samples.any { abs(it - 12000f / 32768f) < 0.01f },
                "healthy repeating loop must keep playing despite optional intro failure",
            )
        } finally {
            playback.close()
        }
    }

    @Test
    fun coldSwitchEvictsLruBeforeDecodingAndEnforcesByteBudget() = withOfflineEngine { dir, _, node, _ ->
        val clipA = writeClip(dir / "evictA.flac", 192) { 4000 }
        val clipB = writeClip(dir / "evictB.flac", 192) { 8000 }
        val clipC = writeClip(dir / "evictC.flac", 192) { 12000 }

        var cacheSizeDuringColdSwitch = -1
        lateinit var playback: SteadyClipPlayback
        playback = SteadyClipPlayback(
            node = node,
            cacheCapacity = 2,
            // 192 frames * 2 channels * 4 bytes = 1536 bytes per clip; 3200 allows 2 clips, forces eviction before a 3rd.
            maxCacheBytes = 3200L,
            firstChunkFrames = 64,
            streamChunkFrames = 64,
            clockMillis = { 0L },
            onDecodeChunk = { clip, _ ->
                if (clip.loop == clipC && cacheSizeDuringColdSwitch < 0) {
                    cacheSizeDuringColdSwitch = playback.cacheSize
                }
            },
        )
        try {
            playback.select(SteadyMusicClip(clipA, null, songStartedAt = 0L))
            playback.awaitIdle()
            playback.select(SteadyMusicClip(clipB, null, songStartedAt = 0L))
            playback.awaitIdle()
            assertEquals(2, playback.cacheSize)

            // Cold switch to clipC must evict LRU (clipA) BEFORE full-song PCM allocation/decoding begins.
            playback.select(SteadyMusicClip(clipC, null, songStartedAt = 0L))
            playback.awaitIdle()
            assertEquals(1, cacheSizeDuringColdSwitch, "LRU entry must be evicted before decoding incoming clip")
            assertEquals(2, playback.cacheSize)
            assertTrue(playback.cacheBytes <= 3200L, "retained PCM bytes (${playback.cacheBytes}) must stay within budget")
        } finally {
            playback.close()
        }
    }
}
