@file:OptIn(kotlinx.cinterop.BetaInteropApi::class, kotlinx.cinterop.ExperimentalForeignApi::class)

package com.pokedaisy.app.game

import com.pokedaisy.app.FfMusicCache
import com.pokedaisy.app.SteadyMusicClip
import com.pokedaisy.app.SteadyMusicPosition
import com.pokedaisy.app.core.PkApiCore
import kotlinx.atomicfu.atomic
import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized
import kotlinx.cinterop.FloatVar
import kotlinx.cinterop.ObjCObjectVar
import kotlinx.cinterop.alloc
import kotlinx.cinterop.get
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.plus
import kotlinx.cinterop.ptr
import kotlinx.cinterop.sizeOf
import kotlinx.cinterop.value
import okio.FileSystem
import okio.Path
import okio.SYSTEM
import platform.AVFAudio.AVAudioFile
import platform.AVFAudio.AVAudioPCMBuffer
import platform.AVFAudio.AVAudioPCMFormatFloat32
import platform.AVFAudio.AVAudioPlayerNode
import platform.AVFAudio.AVAudioPlayerNodeBufferLoops
import platform.Foundation.NSError
import platform.Foundation.NSLog
import platform.Foundation.NSNotificationCenter
import platform.Foundation.NSURL
import platform.QuartzCore.CACurrentMediaTime
import platform.UIKit.UIApplicationDidReceiveMemoryWarningNotification
import platform.darwin.NSObjectProtocol
import platform.darwin.dispatch_async
import platform.darwin.dispatch_queue_create
import platform.darwin.dispatch_sync
import platform.posix.memcpy
import kotlin.concurrent.Volatile

/**
 * Asynchronous clip preparation and sample-ordered intro and loop playback on the same engine as the game.
 *
 * Uses two dedicated serial GCD queues instead of bouncing through `Dispatchers.Main`:
 * - [nodeQueue] serializes all [AVAudioPlayerNode] calls (`stop`, `scheduleBuffer`, `play`) and fast LRU hits.
 * - [decodeQueue] decodes FLAC files off-main in chunks so cache misses start audio after ~0.5 s of PCM is ready
 *   (seeking directly to late offsets when starting mid-song), then stream the remaining intro/loop and promote
 *   the completed buffers into a small in-memory LRU cache.
 */
internal class SteadyClipPlayback(
    private val node: AVAudioPlayerNode,
    private val cacheCapacity: Int = DEFAULT_CACHE_CAPACITY,
    private val maxCacheBytes: Long = DEFAULT_MAX_CACHE_BYTES,
    private val firstChunkFrames: Int = FIRST_CHUNK_FRAMES,
    private val streamChunkFrames: Int = STREAM_CHUNK_FRAMES,
    private val clockMillis: () -> Long = ::steadyClockMillis,
    private val onDecodeChunk: ((SteadyMusicClip, Int) -> Unit)? = null,
    private val onPlayStarted: ((SteadyMusicClip, Boolean) -> Unit)? = null,
) {
    private val nodeQueue = dispatch_queue_create("com.pokedaisy.steady-audio.node", null)
    private val decodeQueue = dispatch_queue_create("com.pokedaisy.steady-audio.decode", null)

    // Linearizes select(), error recording, and close() so requestedClip / failedClip / generation / closed never skew.
    private val stateLock = SynchronizedObject()
    private var requestedClip: SteadyMusicClip? = null
    private var failedClip: SteadyMusicClip? = null
    @Volatile private var hasMusicCached = false
    private val generation = atomic(0L)
    private val closed = atomic(false)
    private val decodeOpens = atomic(0)

    private val cacheLock = SynchronizedObject()
    private val cache = LruCache<ClipId, DecodedClip>(cacheCapacity, maxCacheBytes) { it.byteSize }
    private var cacheClearEpoch = 0L

    private val memoryWarningObserver: NSObjectProtocol =
        NSNotificationCenter.defaultCenter.addObserverForName(
            name = UIApplicationDidReceiveMemoryWarningNotification,
            `object` = null,
            queue = null,
        ) { _ -> clearCache() }

    val hasMusic: Boolean
        get() = hasMusicCached

    internal val decodeOpenCount: Int get() = decodeOpens.value

    internal val cacheSize: Int get() = synchronized(cacheLock) { cache.size }

    internal val cacheBytes: Long get() = synchronized(cacheLock) { cache.totalBytes }

    /** Safe from any thread (including the emulator thread); never bounces through Dispatchers.Main. */
    fun select(clip: SteadyMusicClip?) {
        val gen = synchronized(stateLock) {
            if (closed.value || requestedClip == clip) return
            requestedClip = clip
            failedClip = null
            hasMusicCached = clip != null
            generation.incrementAndGet()
        }
        dispatch_async(nodeQueue) {
            if (isStale(gen)) return@dispatch_async
            runCatching { node.stop() }
            if (clip == null) return@dispatch_async

            try {
                val id = ClipId(clip.loop, clip.intro)
                val stamp = currentStamp(clip)
                val hit = lookupCached(id, stamp)
                if (hit != null) {
                    scheduleCached(hit, clip)
                    onPlayStarted?.invoke(clip, true)
                    return@dispatch_async
                }

                val startCacheEpoch = synchronized(cacheLock) { cacheClearEpoch }
                dispatch_async(decodeQueue) {
                    decodeAndPlay(clip, gen, id, stamp, startCacheEpoch)
                }
            } catch (error: Throwable) {
                failIfCurrent(gen, clip, error)
            }
        }
    }

    /** Evicts all decoded PCM buffers from RAM (called on memory pressure, cache invalidation, or close). */
    fun clearCache() {
        synchronized(cacheLock) {
            cacheClearEpoch++
            cache.clear()
        }
    }

    /** Drains pending audio/decode work in tests without sleeps. */
    internal fun awaitIdle() {
        dispatch_sync(nodeQueue) {}
        dispatch_sync(decodeQueue) {}
        dispatch_sync(nodeQueue) {}
    }

    /**
     * Stops playback, cancels any in-flight decode, clears cached PCM buffers, and drains [nodeQueue] synchronously
     * so [GameAudio] can safely stop the engine and detach [node] immediately after [close] returns.
     */
    fun close() {
        val shouldClose = synchronized(stateLock) {
            if (closed.value) false else {
                closed.value = true
                generation.incrementAndGet()
                requestedClip = null
                failedClip = null
                hasMusicCached = false
                true
            }
        }
        if (!shouldClose) return
        NSNotificationCenter.defaultCenter.removeObserver(memoryWarningObserver)
        clearCache()
        dispatch_sync(nodeQueue) {
            runCatching { node.stop() }
        }
    }

    private fun isStale(gen: Long): Boolean = closed.value || generation.value != gen

    private fun failIfCurrent(gen: Long, clip: SteadyMusicClip, error: Throwable) {
        val active = synchronized(stateLock) {
            if (closed.value || generation.value != gen) false else {
                failedClip = clip
                hasMusicCached = false
                true
            }
        }
        if (!active) return
        runCatching { node.stop() }
        NSLog("PokeDaisy: couldn't play fast-forward music: %s", error.message ?: "")
    }

    private fun dispatchOnNodeQueue(gen: Long, clip: SteadyMusicClip, block: () -> Unit) {
        dispatch_async(nodeQueue) {
            if (isStale(gen)) return@dispatch_async
            runCatching(block).onFailure { error -> failIfCurrent(gen, clip, error) }
        }
    }

    private fun lookupCached(id: ClipId, stamp: ClipStamp?): DecodedClip? = synchronized(cacheLock) {
        val entry = cache.get(id) ?: return null
        if (stamp == null || entry.stamp != stamp) {
            cache.remove(id)
            return null
        }
        entry
    }

    private fun reserveCacheSpace(incomingBytes: Long, gen: Long) {
        synchronized(cacheLock) {
            if (isStale(gen)) return
            cache.evictForIncoming(incomingBytes)
        }
    }

    private fun putCached(id: ClipId, decoded: DecodedClip, startCacheEpoch: Long, gen: Long) {
        synchronized(cacheLock) {
            if (isStale(gen) || cacheClearEpoch != startCacheEpoch) return
            cache.put(id, decoded)
        }
    }

    private fun scheduleCached(decoded: DecodedClip, clip: SteadyMusicClip) {
        val offset = SteadyMusicPosition.at(
            clockMillis() - clip.songStartedAt,
            PkApiCore.SAMPLE_RATE,
            decoded.intro?.frameLength?.toLong() ?: 0L,
            decoded.loop.frameLength.toLong(),
        )
        val head = if (offset.insideIntro && decoded.intro != null) {
            sliceOrWhole(decoded.intro, offset.frame)
        } else if (offset.frame > 0L) {
            sliceOrWhole(decoded.loop, offset.frame)
        } else null
        head?.let { node.scheduleBuffer(it, completionHandler = null) }
        node.scheduleBuffer(decoded.loop, atTime = null, options = AVAudioPlayerNodeBufferLoops, completionHandler = null)
        node.play()
    }

    private fun decodeAndPlay(
        clip: SteadyMusicClip,
        gen: Long,
        id: ClipId,
        stamp: ClipStamp?,
        startCacheEpoch: Long,
    ) {
        if (isStale(gen)) return
        try {
            decodeOpens.incrementAndGet()
            val loopFile = openAudioFile(clip.loop)
            val introFile = clip.intro?.let { runCatching { openAudioFile(it) }.getOrNull() }
            if (isStale(gen)) return

            val format = loopFile.processingFormat
            val loopTotal = loopFile.length.toInt()
            val introTotal = introFile?.length?.toInt() ?: 0
            val offset = SteadyMusicPosition.at(
                clockMillis() - clip.songStartedAt,
                PkApiCore.SAMPLE_RATE,
                introTotal.toLong(),
                loopTotal.toLong(),
            )

            val maxFileFrames = maxOf(loopTotal, introTotal).coerceAtLeast(1)
            val readCapacity = maxOf(firstChunkFrames, streamChunkFrames).coerceAtLeast(1).coerceAtMost(maxFileFrames)
            val bytesPerFrame = format.channelCount.toLong() * sizeOf<FloatVar>()
            val incomingBytes = (loopTotal.toLong() + if (introFile != null) introTotal.toLong() else 0L) * bytesPerFrame
            // Evict LRU entries before allocating full-song PCM so cold switches don't spike RAM above budget.
            reserveCacheSpace(incomingBytes, gen)

            val readBuf = AVAudioPCMBuffer(format, frameCapacity = readCapacity.toUInt())

            val fullLoop = AVAudioPCMBuffer(format, frameCapacity = loopTotal.toUInt())
            val fullIntro = if (introFile != null) AVAudioPCMBuffer(format, frameCapacity = introTotal.toUInt()) else null

            var totalDecodedForHook = 0
            var started = false

            /**
             * Reads exactly [count] frames from [file] into [dest] starting at [destOffset], throwing on any
             * decoder error or premature EOF so partial/corrupted buffers are never looped or cached.
             */
            fun readExact(file: AVAudioFile, dest: AVAudioPCMBuffer, destOffset: Int, count: Int): Boolean {
                var written = 0
                while (written < count) {
                    if (isStale(gen)) return false
                    val step = minOf(count - written, readCapacity)
                    val got = readChecked(file, readBuf, step)
                    if (got <= 0) {
                        throw IllegalStateException("truncated music clip: expected $count frames, got $written")
                    }
                    copyFrames(readBuf, 0L, dest, (destOffset + written).toLong(), got)
                    written += got
                    totalDecodedForHook += got
                    onDecodeChunk?.invoke(clip, totalDecodedForHook)
                }
                return !isStale(gen)
            }

            fun rewindToStart(file: AVAudioFile) {
                file.framePosition = 0L
                check(file.framePosition == 0L) { "couldn't rewind music clip" }
            }

            /**
             * Seeks [file] directly to [targetFrame] before first-chunk decode so cold late-offset playback does not
             * decode from frame 0. Returns the length of the un-decoded prefix [0..result) that must be backfilled
             * asynchronously from the same [AVAudioFile] handle for full looping & LRU promotion.
             */
            fun seekToOffset(file: AVAudioFile, targetFrame: Int, dest: AVAudioPCMBuffer): Int {
                if (targetFrame <= 0) return 0
                file.framePosition = targetFrame.toLong()
                val landed = file.framePosition.toInt()
                if (landed == targetFrame) return targetFrame
                if (landed in 0 until targetFrame) {
                    // Decoder snapped to a nearby block boundary: advance the small remainder into dest.
                    readExact(file, dest, landed, targetFrame - landed)
                    return landed
                }
                // Seek landed past target or invalid: rewind the same handle to 0 and advance sequentially.
                rewindToStart(file)
                readExact(file, dest, 0, targetFrame)
                return 0
            }

            fun startPlayback(oneShots: List<AVAudioPCMBuffer>, loopBuffer: AVAudioPCMBuffer? = null) {
                started = true
                dispatchOnNodeQueue(gen, clip) {
                    for (buf in oneShots) node.scheduleBuffer(buf, completionHandler = null)
                    if (loopBuffer != null) {
                        node.scheduleBuffer(loopBuffer, atTime = null, options = AVAudioPlayerNodeBufferLoops, completionHandler = null)
                    }
                    node.play()
                    onPlayStarted?.invoke(clip, false)
                }
            }

            fun enqueueOneShot(buffer: AVAudioPCMBuffer) {
                dispatchOnNodeQueue(gen, clip) {
                    node.scheduleBuffer(buffer, completionHandler = null)
                }
            }

            fun enqueueLoop(buffer: AVAudioPCMBuffer) {
                dispatchOnNodeQueue(gen, clip) {
                    node.scheduleBuffer(buffer, atTime = null, options = AVAudioPlayerNodeBufferLoops, completionHandler = null)
                }
            }

            fun streamChunks(
                file: AVAudioFile,
                dest: AVAudioPCMBuffer,
                fromFrame: Int,
                endFrame: Int,
                scheduleEach: Boolean,
            ): Boolean {
                var pos = fromFrame
                while (pos < endFrame) {
                    val step = minOf(streamChunkFrames, endFrame - pos)
                    if (!readExact(file, dest, pos, step)) return false
                    if (scheduleEach) {
                        val slice = copySlice(dest, pos.toLong(), step)
                        if (!started) startPlayback(listOf(slice)) else enqueueOneShot(slice)
                    }
                    pos += step
                }
                return !isStale(gen)
            }

            // If clip.intro was requested but failed to open or decode, keep playing the loop but skip LRU promotion
            // so a loop-only buffer isn't cached under a ClipId/stamp that expects an intro.
            var canPromote = clip.intro == null || introFile != null
            var fallbackToLoopOnly = !(offset.insideIntro && introFile != null && fullIntro != null)
            if (!fallbackToLoopOnly && introFile != null && fullIntro != null) {
                val startFrame = offset.frame.toInt().coerceIn(0, (introTotal - 1).coerceAtLeast(0))
                val introTailTotal = introTotal - startFrame
                val firstIntroCount = minOf(introTailTotal, firstChunkFrames)
                val introPrefixMissing = try {
                    val missing = seekToOffset(introFile, startFrame, fullIntro)
                    if (isStale(gen)) return
                    if (!readExact(introFile, fullIntro, startFrame, firstIntroCount)) return
                    missing
                } catch (_: Throwable) {
                    canPromote = false
                    fallbackToLoopOnly = true
                    0
                }
                if (!fallbackToLoopOnly) {
                    val firstIntroSlice = copySlice(fullIntro, startFrame.toLong(), firstIntroCount)
                    var loopPos = 0
                    var loopScheduledAsLoop = false
                    if (firstIntroCount == introTailTotal && firstIntroCount < firstChunkFrames) {
                        // Short remaining intro: bridge the opening of loop before node.play() so there is no seam underrun.
                        val loopBridge = minOf(loopTotal, firstChunkFrames - firstIntroCount)
                        if (!readExact(loopFile, fullLoop, 0, loopBridge)) return
                        loopPos = loopBridge
                        if (loopPos == loopTotal) {
                            fullLoop.frameLength = loopTotal.toUInt()
                            loopScheduledAsLoop = true
                            startPlayback(listOf(firstIntroSlice), loopBuffer = fullLoop)
                        } else {
                            startPlayback(listOf(firstIntroSlice, copySlice(fullLoop, 0L, loopPos)))
                        }
                    } else {
                        startPlayback(listOf(firstIntroSlice))
                    }

                    // Stream any remaining intro tail; if it fails mid-intro, fall straight through to the loop.
                    val introTailOk = runCatching {
                        streamChunks(introFile, fullIntro, startFrame + firstIntroCount, introTotal, scheduleEach = true)
                    }.getOrElse {
                        canPromote = false
                        !isStale(gen)
                    }
                    if (!introTailOk) return

                    // Stream remaining loop (or schedule directly as repeating loop if it fits in one chunk and wasn't bridged).
                    if (!loopScheduledAsLoop) {
                        if (loopPos == 0 && loopTotal <= streamChunkFrames) {
                            if (!readExact(loopFile, fullLoop, 0, loopTotal)) return
                            fullLoop.frameLength = loopTotal.toUInt()
                            enqueueLoop(fullLoop)
                        } else {
                            if (!streamChunks(loopFile, fullLoop, loopPos, loopTotal, scheduleEach = true)) return
                            fullLoop.frameLength = loopTotal.toUInt()
                            enqueueLoop(fullLoop)
                        }
                    }

                    // Backfill skipped intro prefix [0..introPrefixMissing) from the same handle for LRU promotion only;
                    // never fail a healthy repeating loop if this optional cache-only read fails.
                    if (canPromote && introPrefixMissing > 0) {
                        val introBackfilled = runCatching {
                            rewindToStart(introFile)
                            streamChunks(introFile, fullIntro, 0, introPrefixMissing, scheduleEach = false)
                        }.getOrElse {
                            canPromote = false
                            true
                        }
                        if (!introBackfilled) return
                    }
                    if (canPromote) fullIntro.frameLength = introTotal.toUInt()
                }
            }
            if (fallbackToLoopOnly) {
                val loopOffset = if (offset.insideIntro) {
                    SteadyMusicPosition.at(clockMillis() - clip.songStartedAt, PkApiCore.SAMPLE_RATE, 0L, loopTotal.toLong())
                } else offset
                val startFrame = loopOffset.frame.toInt().coerceIn(0, (loopTotal - 1).coerceAtLeast(0))
                val loopPrefixMissing = seekToOffset(loopFile, startFrame, fullLoop)
                if (isStale(gen)) return

                val tailTotal = loopTotal - startFrame
                val firstTailCount = minOf(tailTotal, firstChunkFrames)
                if (!readExact(loopFile, fullLoop, startFrame, firstTailCount)) return

                if (firstTailCount < tailTotal) {
                    // Start playback immediately after only firstChunkFrames from startFrame.
                    startPlayback(listOf(copySlice(fullLoop, startFrame.toLong(), firstTailCount)))
                    if (!streamChunks(loopFile, fullLoop, startFrame + firstTailCount, loopTotal, scheduleEach = true)) return
                    if (loopPrefixMissing > 0) {
                        rewindToStart(loopFile)
                        // Stream prefix chunks onto node as they decode so playback never stalls on long prefixes,
                        // then bridge [loopPrefixMissing..loopTotal) into the repeating fullLoop.
                        if (!streamChunks(loopFile, fullLoop, 0, loopPrefixMissing, scheduleEach = true)) return
                        fullLoop.frameLength = loopTotal.toUInt()
                        enqueueOneShot(copySlice(fullLoop, loopPrefixMissing.toLong(), loopTotal - loopPrefixMissing))
                        enqueueLoop(fullLoop)
                    } else {
                        fullLoop.frameLength = loopTotal.toUInt()
                        enqueueLoop(fullLoop)
                    }
                } else if (loopPrefixMissing == 0) {
                    // Entire loop is already in fullLoop.
                    fullLoop.frameLength = loopTotal.toUInt()
                    val head = if (startFrame in 1 until loopTotal) {
                        listOf(copySlice(fullLoop, startFrame.toLong(), tailTotal))
                    } else emptyList()
                    startPlayback(head, loopBuffer = fullLoop)
                } else {
                    // Late offset near the end of loop: tail fit in firstChunkFrames, backfill prefix from the same handle.
                    rewindToStart(loopFile)
                    val wrapBridge = minOf(loopPrefixMissing, (firstChunkFrames - firstTailCount).coerceAtLeast(0))
                    if (wrapBridge > 0 && !readExact(loopFile, fullLoop, 0, wrapBridge)) return

                    val tailSlice = copySlice(fullLoop, startFrame.toLong(), tailTotal)
                    if (wrapBridge == loopPrefixMissing) {
                        fullLoop.frameLength = loopTotal.toUInt()
                        startPlayback(listOf(tailSlice), loopBuffer = fullLoop)
                    } else {
                        val initial = if (wrapBridge > 0) {
                            listOf(tailSlice, copySlice(fullLoop, 0L, wrapBridge))
                        } else listOf(tailSlice)
                        startPlayback(initial)
                        if (!streamChunks(loopFile, fullLoop, wrapBridge, loopPrefixMissing, scheduleEach = true)) return
                        fullLoop.frameLength = loopTotal.toUInt()
                        enqueueOneShot(copySlice(fullLoop, loopPrefixMissing.toLong(), loopTotal - loopPrefixMissing))
                        enqueueLoop(fullLoop)
                    }
                }

                // Decode elapsed intro for LRU promotion only; if it fails, keep the healthy loop playing and skip caching.
                if (canPromote && introFile != null && fullIntro != null) {
                    val introDecodedOk = runCatching {
                        streamChunks(introFile, fullIntro, 0, introTotal, scheduleEach = false)
                    }.getOrElse {
                        canPromote = false
                        true
                    }
                    if (!introDecodedOk) return
                    if (canPromote) fullIntro.frameLength = introTotal.toUInt()
                }
            }

            if (isStale(gen) || !canPromote) return
            val readyIntro = fullIntro?.takeIf { it.frameLength > 0u }
            val latestStamp = currentStamp(clip)
            if (stamp != null && latestStamp == stamp) {
                val cachedBytes = (fullLoop.frameLength.toLong() + (readyIntro?.frameLength?.toLong() ?: 0L)) * bytesPerFrame
                putCached(id, DecodedClip(fullLoop, readyIntro, latestStamp, cachedBytes), startCacheEpoch, gen)
            }
        } catch (error: Throwable) {
            if (!isStale(gen)) {
                dispatch_async(nodeQueue) { failIfCurrent(gen, clip, error) }
            }
        }
    }

    internal data class ClipId(val loop: Path, val intro: Path?)

    internal data class ClipStamp(
        val loopSize: Long,
        val loopModified: Long,
        val introSize: Long,
        val introModified: Long,
    )

    internal class DecodedClip(
        val loop: AVAudioPCMBuffer,
        val intro: AVAudioPCMBuffer?,
        val stamp: ClipStamp,
        val byteSize: Long,
    )

    internal class LruCache<K, V>(
        private val capacity: Int,
        private val maxBytes: Long = Long.MAX_VALUE,
        private val sizeOf: (V) -> Long = { 0L },
    ) {
        private val entries = LinkedHashMap<K, V>()

        val size: Int get() = entries.size
        var totalBytes: Long = 0L
            private set

        fun get(key: K): V? {
            val value = entries.remove(key) ?: return null
            entries[key] = value
            return value
        }

        fun evictForIncoming(incomingBytes: Long) {
            if (capacity <= 0 || maxBytes <= 0L) {
                clear()
                return
            }
            while (entries.size >= capacity && entries.isNotEmpty()) {
                evictOldest()
            }
            while (entries.isNotEmpty() && totalBytes + incomingBytes > maxBytes) {
                evictOldest()
            }
        }

        fun put(key: K, value: V): V? {
            if (capacity <= 0 || maxBytes <= 0L) return null
            val valueBytes = sizeOf(value).coerceAtLeast(0L)
            if (valueBytes > maxBytes) {
                remove(key)
                return null
            }
            remove(key)
            entries[key] = value
            totalBytes += valueBytes
            var evicted: V? = null
            while (entries.size > capacity || (entries.size > 1 && totalBytes > maxBytes)) {
                evicted = evictOldest()
            }
            return evicted
        }

        fun remove(key: K): V? {
            val removed = entries.remove(key) ?: return null
            totalBytes = (totalBytes - sizeOf(removed).coerceAtLeast(0L)).coerceAtLeast(0L)
            return removed
        }

        fun clear() {
            entries.clear()
            totalBytes = 0L
        }

        private fun evictOldest(): V? {
            val eldest = entries.keys.firstOrNull() ?: return null
            return remove(eldest)
        }
    }

    internal class Prepared(clip: SteadyMusicClip, position: SteadyMusicPosition? = null) {
        private val loop = decodeAll(clip.loop)
        private val head: AVAudioPCMBuffer?

        init {
            val intro = clip.intro?.let { runCatching { decodeAll(it) }.getOrNull() }
            val offset = position ?: SteadyMusicPosition.at(
                steadyClockMillis() - clip.songStartedAt, PkApiCore.SAMPLE_RATE,
                intro?.frameLength?.toLong() ?: 0L, loop.frameLength.toLong(),
            )
            head = if (offset.insideIntro && intro != null) {
                sliceOrWhole(intro, offset.frame)
            } else if (offset.frame > 0L) {
                sliceOrWhole(loop, offset.frame)
            } else null
        }

        fun play(node: AVAudioPlayerNode) {
            head?.let { node.scheduleBuffer(it, completionHandler = null) }
            node.scheduleBuffer(loop, atTime = null, options = AVAudioPlayerNodeBufferLoops, completionHandler = null)
            node.play()
        }
    }

    companion object {
        const val DEFAULT_CACHE_CAPACITY = 2
        /** Peak decoded PCM retention budget (~48 MiB): bounds RAM during cold switches and long clips. */
        const val DEFAULT_MAX_CACHE_BYTES = 48L * 1024 * 1024
        /** ~0.5 s at 48 kHz: fast first-play decode budget on a cache miss before node.play(). */
        const val FIRST_CHUNK_FRAMES = 24_000
        /** ~1.0 s at 48 kHz: incremental decode slice size so rapid switches cancel promptly. */
        const val STREAM_CHUNK_FRAMES = 48_000

        private fun currentStamp(clip: SteadyMusicClip): ClipStamp? = try {
            val loopMeta = FileSystem.SYSTEM.metadataOrNull(clip.loop)
            if (loopMeta == null || !loopMeta.isRegularFile) {
                null
            } else {
                val introMeta = clip.intro?.let { FileSystem.SYSTEM.metadataOrNull(it) }
                ClipStamp(
                    loopSize = loopMeta.size ?: 0L,
                    loopModified = loopMeta.lastModifiedAtMillis ?: 0L,
                    introSize = introMeta?.size ?: 0L,
                    introModified = introMeta?.lastModifiedAtMillis ?: 0L,
                )
            }
        } catch (_: Throwable) {
            null
        }

        private fun openAudioFile(path: Path): AVAudioFile = memScoped {
            val error = alloc<ObjCObjectVar<NSError?>>()
            error.value = null
            val file = AVAudioFile(
                forReading = NSURL.fileURLWithPath(path.toString()),
                commonFormat = AVAudioPCMFormatFloat32,
                interleaved = false,
                error = error.ptr,
            )
            error.value?.let { throw IllegalStateException(it.localizedDescription) }
            val format = file.processingFormat
            val maximum = PkApiCore.SAMPLE_RATE.toLong() * FfMusicCache.CAPTURE_SECONDS
            check(file.length in 1L..maximum && format.sampleRate == PkApiCore.SAMPLE_RATE.toDouble() && format.channelCount == 2u) {
                "music clip format doesn't match the game audio engine"
            }
            file
        }

        private fun readChecked(file: AVAudioFile, buffer: AVAudioPCMBuffer, frameCount: Int): Int = memScoped {
            val error = alloc<ObjCObjectVar<NSError?>>()
            error.value = null
            buffer.frameLength = 0u
            val ok = file.readIntoBuffer(buffer, frameCount = frameCount.toUInt(), error = error.ptr)
            val nsError = error.value
            if (!ok || nsError != null) {
                throw IllegalStateException(nsError?.localizedDescription ?: "failed to decode music clip")
            }
            buffer.frameLength.toInt()
        }

        private fun decodeAll(path: Path): AVAudioPCMBuffer {
            val file = openAudioFile(path)
            val total = file.length.toInt()
            val pcm = AVAudioPCMBuffer(file.processingFormat, frameCapacity = total.toUInt())
            val got = readChecked(file, pcm, total)
            check(got == total && pcm.frameLength > 0u) { "empty or truncated music clip" }
            return pcm
        }

        private fun copyFrames(
            source: AVAudioPCMBuffer,
            sourceOffset: Long,
            dest: AVAudioPCMBuffer,
            destOffset: Long,
            frameCount: Int,
        ) {
            if (frameCount <= 0) return
            val input = checkNotNull(source.floatChannelData)
            val output = checkNotNull(dest.floatChannelData)
            val bytes = frameCount.toULong() * sizeOf<FloatVar>().toULong()
            repeat(source.format.channelCount.toInt()) { channel ->
                memcpy(
                    checkNotNull(output[channel]) + destOffset,
                    checkNotNull(input[channel]) + sourceOffset,
                    bytes,
                )
            }
        }

        private fun copySlice(source: AVAudioPCMBuffer, from: Long, count: Int): AVAudioPCMBuffer {
            val result = AVAudioPCMBuffer(source.format, frameCapacity = count.toUInt())
            copyFrames(source, from, result, 0L, count)
            result.frameLength = count.toUInt()
            return result
        }

        private fun sliceOrWhole(source: AVAudioPCMBuffer, from: Long): AVAudioPCMBuffer? {
            if (from <= 0L) return source
            val count = (source.frameLength.toLong() - from).toInt()
            if (count <= 0) return null
            return copySlice(source, from, count)
        }
    }
}

fun steadyClockMillis(): Long = (CACurrentMediaTime() * 1000.0).toLong()
