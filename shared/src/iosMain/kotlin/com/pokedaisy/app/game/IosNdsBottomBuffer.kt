@file:OptIn(ExperimentalForeignApi::class)

package com.pokedaisy.app.game

import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized
import kotlinx.cinterop.COpaquePointer
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.LongVar
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.get
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import platform.posix.memcpy
import kotlin.concurrent.Volatile

/**
 * Thread-safe staging buffer for the 256x192 Nintendo DS bottom (touch) screen RGBA8888 frame.
 *
 * Rotates three byte arrays (write / ready / read) so neither the emulator thread's [memcpy] from
 * `PkApiCore.ndsBottom()` nor the UI thread's copy into a Skia bitmap holds [lock].
 */
class IosNdsBottomBuffer {
    private val lock = SynchronizedObject()
    private var writeSlot = ByteArray(BYTE_COUNT)
    private var readySlot = ByteArray(BYTE_COUNT)
    private var readSlot = ByteArray(BYTE_COUNT)
    private var hasFrame = false
    private var dirty = false
    private var generation = 0L
    // Emu-thread 128-bit frame hash for zero-allocation static-screen deduplication (matching Android NdsBottomFrame).
    @Volatile private var lastHashValid = false
    private var lastHash1 = 0L
    private var lastHash2 = 0L

    private val sequence = MutableStateFlow(0L)

    /** Monotonic frame counter updated whenever a new bottom-screen frame is published. */
    val frameSequence: StateFlow<Long> = sequence.asStateFlow()

    /** Transition hold seam (PR 4): while true, new bottom frames are ignored and stylus input is suppressed. */
    @Volatile var held: Boolean = false

    /** True when the most recently published bottom frame is a single flat color (fade / blank screen). */
    @Volatile var blank: Boolean = false
        private set

    /** Total frames published since creation or last [clear]. */
    val publishedFrames: Long get() = synchronized(lock) { generation }

    /**
     * Emu thread: hashes [src] (256x192 RGBA8888 as 64-bit words) before copying. Identical consecutive frames return
     * false immediately with no [memcpy], no [blank] scan, and no Compose/Skia redraw.
     */
    fun publish(src: COpaquePointer): Boolean {
        if (held) return false
        val words = src.reinterpret<LongVar>()
        var h1 = HASH_INIT_1
        var h2 = HASH_INIT_2
        for (i in 0 until WORD_COUNT) {
            val v = words[i]
            h1 = (h1 xor v) * HASH_PRIME_1
            h2 = (h2 xor v).rotateLeft(13) * HASH_PRIME_2
        }
        if (lastHashValid && h1 == lastHash1 && h2 == lastHash2) return false
        val dst = writeSlot
        dst.usePinned { pinned ->
            memcpy(pinned.addressOf(0), src, BYTE_COUNT.toULong())
        }
        commitWriteSlot(dst, h1, h2)
        return true
    }

    /** Copies a 256x192 RGBA8888 frame from a Kotlin [ByteArray] (primarily for deterministic tests). */
    fun publishBytes(src: ByteArray): Boolean {
        if (held || src.size < BYTE_COUNT) return false
        return src.usePinned { pinned ->
            publish(pinned.addressOf(0))
        }
    }

    private fun commitWriteSlot(dst: ByteArray, h1: Long, h2: Long) {
        blank = isOneColor(dst)
        val seq = synchronized(lock) {
            val prev = readySlot
            readySlot = dst
            writeSlot = prev
            hasFrame = true
            dirty = true
            lastHash1 = h1
            lastHash2 = h2
            lastHashValid = true
            ++generation
        }
        sequence.value = seq
    }

    /**
     * UI thread: copies the latest published 256x192 RGBA8888 frame into [dst] without holding [lock]
     * during the copy. Returns false if no frame has been published since creation or [clear], or if [dst]
     * is smaller than [BYTE_COUNT].
     */
    fun copyLatestInto(dst: ByteArray): Boolean {
        if (dst.size < BYTE_COUNT) return false
        val slot = synchronized(lock) {
            if (!hasFrame) return false
            if (dirty) {
                val prev = readSlot
                readSlot = readySlot
                readySlot = prev
                dirty = false
            }
            readSlot
        }
        slot.copyInto(dst, destinationOffset = 0, startIndex = 0, endIndex = BYTE_COUNT)
        return true
    }

    /** UI thread: returns a fresh copy of the latest published 256x192 RGBA8888 frame (the held one while [held]), or null. */
    fun snapshotBytes(): ByteArray? {
        val dst = ByteArray(BYTE_COUNT)
        return if (copyLatestInto(dst)) dst else null
    }

    /** Clears staged frame state (on core teardown or restart). */
    fun clear() {
        held = false
        blank = false
        synchronized(lock) {
            hasFrame = false
            dirty = false
            generation = 0L
            lastHashValid = false
            lastHash1 = 0L
            lastHash2 = 0L
        }
        sequence.value = 0L
    }

    private fun isOneColor(pixels: ByteArray): Boolean {
        val r0 = pixels[0]
        val g0 = pixels[1]
        val b0 = pixels[2]
        val a0 = pixels[3]
        for (gy in 0 until 12) {
            val y = gy * HEIGHT / 12 + HEIGHT / 24
            for (gx in 0 until 16) {
                val x = gx * WIDTH / 16 + WIDTH / 32
                val off = (y * WIDTH + x) * 4
                if (pixels[off] != r0 || pixels[off + 1] != g0 || pixels[off + 2] != b0 || pixels[off + 3] != a0) {
                    return false
                }
            }
        }
        return true
    }

    companion object {
        const val WIDTH = 256
        const val HEIGHT = 192
        const val ROW_BYTES = WIDTH * 4
        const val BYTE_COUNT = WIDTH * HEIGHT * 4
        private const val WORD_COUNT = BYTE_COUNT / 8
        private const val HASH_INIT_1 = -3750763034362895579L
        private const val HASH_INIT_2 = -7046029254386353131L // 0x9E3779B97F4A7C15UL
        private const val HASH_PRIME_1 = 1099511628211L
        private const val HASH_PRIME_2 = -4658895280553007687L // 0xBF58476D1CE4E5B9UL
    }
}
