@file:OptIn(ExperimentalForeignApi::class)

package com.pokedaisy.app.game

import kotlinx.atomicfu.atomic
import kotlinx.cinterop.CPointer
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.ShortVar
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.allocArray
import kotlinx.cinterop.nativeHeap
import kotlinx.cinterop.plus
import kotlinx.cinterop.usePinned
import platform.posix.memcpy
import platform.posix.memset

/**
 * The game's sound between the game's thread, which [write]s each frame's samples, and the audio device's, which [read]s
 * them: one writer, one reader, no lock and nothing allocated after it's made (the device's thread must never wait).
 * Stereo frames, a left and a right sample each. A frame that doesn't fit is dropped; a read past what's there is
 * silence. [capacityFrames] is a power of two, so the counts may wrap.
 */
class AudioRing(val capacityFrames: Int) {
    init {
        require(capacityFrames > 0 && (capacityFrames and (capacityFrames - 1)) == 0) { "not a power of two: $capacityFrames" }
    }

    private val mask = capacityFrames - 1
    private val samples: CPointer<ShortVar> = nativeHeap.allocArray(capacityFrames * 2)
    // Frames ever written and ever read; only their difference matters.
    private val written = atomic(0)
    private val readCount = atomic(0)
    private val discardTarget = atomic(0)
    private val discardPending = atomic(false)
    private val freed = atomic(false)

    /** Stereo frames waiting to be heard (excluding frames marked for reader-side discard). */
    val available: Int
        get() {
            val w = written.value
            val r = if (discardPending.value) discardTarget.value else readCount.value
            return (w - r).coerceAtLeast(0)
        }

    internal val isFreed: Boolean get() = freed.value

    /**
     * Writer-side request to skip all currently queued frames on the next [read] without racing the audio render
     * thread. Subsequent [write] calls still respect [readCount] so unread slots are never overwritten while being read.
     */
    fun requestDiscard() {
        discardTarget.value = written.value
        discardPending.value = true
    }

    /** Adds [count] samples (count / 2 stereo frames) of [src] starting at [offset]; returns the frames kept. */
    fun write(src: ShortArray, count: Int, offset: Int = 0): Int {
        val w = written.value
        val frames = minOf(count / 2, capacityFrames - (w - readCount.value))
        if (frames <= 0) return 0
        val startFrame = w and mask
        val firstFrames = minOf(frames, capacityFrames - startFrame)
        val secondFrames = frames - firstFrames
        src.usePinned { pinned ->
            memcpy(samples + startFrame * 2, pinned.addressOf(offset), (firstFrames * 4).toULong())
            if (secondFrames > 0) {
                memcpy(samples, pinned.addressOf(offset + firstFrames * 2), (secondFrames * 4).toULong())
            }
        }
        written.value = w + frames
        return frames
    }

    /** Fills [frames] stereo frames of [dst] (interleaved), silence past what's there; returns the frames that were. */
    fun read(dst: CPointer<ShortVar>, frames: Int): Int {
        if (frames <= 0) return 0
        if (discardPending.value) {
            val target = discardTarget.value
            if (discardPending.compareAndSet(true, false) && target - readCount.value > 0) {
                readCount.value = target
            }
        }
        val r = readCount.value
        val got = minOf(frames, (written.value - r).coerceAtLeast(0))
        if (got > 0) {
            val startFrame = r and mask
            val firstFrames = minOf(got, capacityFrames - startFrame)
            val secondFrames = got - firstFrames
            memcpy(dst, samples + startFrame * 2, (firstFrames * 4).toULong())
            if (secondFrames > 0) {
                memcpy(dst + firstFrames * 2, samples, (secondFrames * 4).toULong())
            }
            readCount.value = r + got
        }
        if (got < frames) {
            memset(dst + got * 2, 0, ((frames - got) * 4).toULong())
        }
        return got
    }

    /** Drops what's waiting (the reader's side: call it only while nothing reads). */
    fun clear() {
        discardPending.value = false
        readCount.value = written.value
    }

    /** Frees the samples; nothing may use the ring after. Idempotent. */
    fun free() {
        if (freed.compareAndSet(false, true)) nativeHeap.free(samples.rawValue)
    }
}
