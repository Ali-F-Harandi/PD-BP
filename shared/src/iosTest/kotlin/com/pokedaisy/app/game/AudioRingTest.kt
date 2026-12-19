@file:OptIn(ExperimentalForeignApi::class)

package com.pokedaisy.app.game

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.ShortVar
import kotlinx.cinterop.allocArray
import kotlinx.cinterop.get
import kotlinx.cinterop.memScoped
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class AudioRingTest {
    @Test
    fun keepsOrderDropsOverflowAndPadsWithSilence() {
        val ring = AudioRing(8)
        try {
            val src = ShortArray(20) { (it + 1).toShort() }
            assertEquals(5, ring.write(src, 10))
            // Three more fit: the rest of the 7 is dropped.
            assertEquals(3, ring.write(ShortArray(14) { (100 + it).toShort() }, 14))
            assertEquals(8, ring.available)
            memScoped {
                val out = allocArray<ShortVar>(24)
                assertEquals(8, ring.read(out, 12))
                assertEquals(listOf<Short>(1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 100, 101, 102, 103, 104, 105),
                    (0 until 16).map { out[it] })
                assertEquals(List(8) { 0.toShort() }, (16 until 24).map { out[it] })
            }
            assertEquals(0, ring.available)
        } finally {
            ring.free()
        }
    }

    @Test
    fun wrapsRoundTheEnd() {
        val ring = AudioRing(4)
        try {
            memScoped {
                val out = allocArray<ShortVar>(6)
                var next: Short = 0
                repeat(50) {
                    val src = ShortArray(6) { next++ }
                    assertEquals(3, ring.write(src, 6))
                    assertEquals(3, ring.read(out, 3))
                    assertEquals(src.toList(), (0 until 6).map { out[it] })
                }
            }
        } finally {
            ring.free()
        }
    }

    @Test
    fun wantsAPowerOfTwo() {
        assertFailsWith<IllegalArgumentException> { AudioRing(6) }
    }

    @Test
    fun partialOffsetWritesAndRequestDiscardSkipStaleFrames() {
        val ring = AudioRing(8)
        try {
            val src = ShortArray(16) { (it + 1).toShort() }
            // Write first 3 frames (6 shorts), then next 3 frames from offset=6.
            assertEquals(3, ring.write(src, 6, offset = 0))
            assertEquals(3, ring.write(src, 6, offset = 6))
            assertEquals(6, ring.available)

            // Request discard (simulating live <-> DS STEADY switch), then write 2 fresh frames.
            ring.requestDiscard()
            assertEquals(0, ring.available)
            val fresh = shortArrayOf(90, 91, 92, 93)
            assertEquals(2, ring.write(fresh, 4, offset = 0))
            assertEquals(2, ring.available)

            // Reader skips the 6 stale frames and receives only the 2 fresh frames + silence.
            memScoped {
                val out = allocArray<ShortVar>(8)
                assertEquals(2, ring.read(out, 4))
                assertEquals(listOf<Short>(90, 91, 92, 93, 0, 0, 0, 0), (0 until 8).map { out[it] })
            }
            assertEquals(0, ring.available)
        } finally {
            ring.free()
        }
    }

    @Test
    fun gameAudioPushDsMusicHandlesPartialCursorAndResetFlagInterleaving() {
        val audio = GameAudio()
        try {
            // Fill most of the 4096-frame ring so the first DS music read (2000 frames = 4000 shorts) only partially fits.
            val filler = ShortArray(8000) { 1 }
            assertEquals(4000, audio.ring.write(filler, 8000))
            var reads = 0
            val written1 = audio.pushDsMusic(read = { dst ->
                reads++
                for (i in 0 until 4000) dst[i] = (10 + reads).toShort()
                4000
            })
            assertEquals(96, written1)
            assertEquals(1, reads)

            // Cross-thread clearDsMusic() sets pending flag; next pushDsMusic drops the leftover cursor and reads fresh.
            audio.clearDsMusic()
            audio.ring.clear()
            val written2 = audio.pushDsMusic(read = { dst ->
                reads++
                for (i in 0 until 200) dst[i] = 77
                200
            }, targetFrames = 100)
            assertEquals(100, written2)
            assertEquals(2, reads)
            memScoped {
                val out = allocArray<ShortVar>(4)
                assertEquals(2, audio.ring.read(out, 2))
                assertEquals(listOf<Short>(77, 77, 77, 77), (0 until 4).map { out[it] })
            }
        } finally {
            audio.release()
        }
    }
}
