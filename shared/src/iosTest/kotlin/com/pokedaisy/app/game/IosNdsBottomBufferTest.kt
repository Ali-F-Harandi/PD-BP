@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.pokedaisy.app.game

import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class IosNdsBottomBufferTest {
    @Test
    fun publishesCopiesAndRetainsLatestFrameAcrossReads() {
        val buf = IosNdsBottomBuffer()
        val out = ByteArray(IosNdsBottomBuffer.BYTE_COUNT)
        assertEquals(0L, buf.publishedFrames)
        assertEquals(0L, buf.frameSequence.value)
        assertFalse(buf.copyLatestInto(out))

        // Frame 1: solid opaque red (blank = true).
        val frame1 = ByteArray(IosNdsBottomBuffer.BYTE_COUNT) { idx ->
            when (idx and 3) {
                0 -> 0xFF.toByte()
                3 -> 0xFF.toByte()
                else -> 0
            }
        }
        assertTrue(buf.publishBytes(frame1))
        assertEquals(1L, buf.publishedFrames)
        assertEquals(1L, buf.frameSequence.value)
        assertTrue(buf.blank)

        assertTrue(buf.copyLatestInto(out))
        assertContentEquals(frame1, out)
        // Re-reading without a new publish still returns the latest frame (e.g. after rotation/reattach).
        val outAgain = ByteArray(IosNdsBottomBuffer.BYTE_COUNT)
        assertTrue(buf.copyLatestInto(outAgain))
        assertContentEquals(frame1, outAgain)

        // Frame 2: non-uniform gradient (blank = false).
        val frame2 = ByteArray(IosNdsBottomBuffer.BYTE_COUNT) { idx -> (idx * 31).toByte() }
        assertTrue(buf.publishBytes(frame2))
        assertEquals(2L, buf.publishedFrames)
        assertEquals(2L, buf.frameSequence.value)
        assertFalse(buf.blank)
        assertTrue(buf.copyLatestInto(out))
        assertContentEquals(frame2, out)

        // While held, publishes are ignored and the held frame remains readable.
        buf.held = true
        assertFalse(buf.publishBytes(frame1))
        assertEquals(2L, buf.publishedFrames)
        assertTrue(buf.copyLatestInto(out))
        assertContentEquals(frame2, out)

        // Undersized buffers are rejected safely.
        buf.held = false
        assertFalse(buf.publishBytes(ByteArray(16)))
        assertFalse(buf.copyLatestInto(ByteArray(16)))

        // Clear drops staged frame state.
        buf.clear()
        assertEquals(0L, buf.publishedFrames)
        assertEquals(0L, buf.frameSequence.value)
        assertFalse(buf.held)
        assertFalse(buf.blank)
        assertFalse(buf.copyLatestInto(out))
    }

    @Test
    fun deduplicatesIdenticalFramesAndPublishesOnSinglePixelChangeOrClear() {
        val buf = IosNdsBottomBuffer()
        val out = ByteArray(IosNdsBottomBuffer.BYTE_COUNT)
        val frame = ByteArray(IosNdsBottomBuffer.BYTE_COUNT) { idx -> (idx * 17 + 3).toByte() }

        // First publish succeeds; identical repeats via publishBytes or native COpaquePointer are skipped.
        assertTrue(buf.publishBytes(frame))
        assertEquals(1L, buf.publishedFrames)
        assertEquals(1L, buf.frameSequence.value)

        assertFalse(buf.publishBytes(frame))
        assertEquals(1L, buf.publishedFrames)
        assertEquals(1L, buf.frameSequence.value)

        frame.usePinned { pinned ->
            assertFalse(buf.publish(pinned.addressOf(0)))
        }
        assertEquals(1L, buf.publishedFrames)
        assertEquals(1L, buf.frameSequence.value)

        // Mutating a single byte at the very end of the 256x192 frame triggers a new publish.
        val tweakedEnd = frame.copyOf()
        tweakedEnd[IosNdsBottomBuffer.BYTE_COUNT - 1] = (tweakedEnd[IosNdsBottomBuffer.BYTE_COUNT - 1].toInt() xor 1).toByte()
        assertTrue(buf.publishBytes(tweakedEnd))
        assertEquals(2L, buf.publishedFrames)
        assertEquals(2L, buf.frameSequence.value)
        assertTrue(buf.copyLatestInto(out))
        assertContentEquals(tweakedEnd, out)

        // Mutating a single byte at offset 0 via COpaquePointer also publishes.
        val tweakedStart = tweakedEnd.copyOf()
        tweakedStart[0] = (tweakedStart[0].toInt() xor 0x80).toByte()
        tweakedStart.usePinned { pinned ->
            assertTrue(buf.publish(pinned.addressOf(0)))
        }
        assertEquals(3L, buf.publishedFrames)
        assertEquals(3L, buf.frameSequence.value)
        assertTrue(buf.copyLatestInto(out))
        assertContentEquals(tweakedStart, out)

        // While held, a changed frame is suppressed and must not advance the stored hash.
        buf.held = true
        assertFalse(buf.publishBytes(frame))
        assertEquals(3L, buf.publishedFrames)
        assertEquals(3L, buf.frameSequence.value)
        buf.held = false
        // Identical to the pre-hold frame is still skipped; a different frame publishes immediately.
        assertFalse(buf.publishBytes(tweakedStart))
        assertEquals(3L, buf.publishedFrames)
        assertTrue(buf.publishBytes(frame))
        assertEquals(4L, buf.publishedFrames)
        assertEquals(4L, buf.frameSequence.value)

        // clear() resets hash state so publishing the exact same frame again succeeds.
        buf.clear()
        assertTrue(buf.publishBytes(frame))
        assertEquals(1L, buf.publishedFrames)
        assertEquals(1L, buf.frameSequence.value)
    }
}
