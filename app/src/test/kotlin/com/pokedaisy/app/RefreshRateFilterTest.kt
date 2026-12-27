package com.pokedaisy.app

import org.junit.Assert.assertEquals
import org.junit.Test

class RefreshRateFilterTest {
    private fun hzOf(f: RefreshRateFilter) = 1e9 / f.period

    private fun run(f: RefreshRateFilter, hz: Double, ticks: Int) {
        val d = (1e9 / hz).toLong()
        repeat(ticks) { f.tick(d) }
    }

    @Test fun followsEveryRateChange() {
        for ((from, to) in listOf(90.0 to 120.0, 120.0 to 90.0, 60.0 to 120.0, 120.0 to 60.0, 60.0 to 30.0, 30.0 to 60.0, 60.0 to 90.0)) {
            val f = RefreshRateFilter()
            run(f, from, 600)
            assertEquals("$from Hz", from, hzOf(f), from * 0.005)
            run(f, to, 600)
            assertEquals("$from -> $to Hz", to, hzOf(f), to * 0.005)
        }
    }

    @Test fun aDroppedRefreshAndItsCatchUpChangeNothing() {
        val f = RefreshRateFilter()
        run(f, 60.0, 300)
        val before = f.period
        repeat(50) {
            f.tick(33_400_000L)   // a refresh missed
            f.tick(9_000_000L)    // the catch-up swap right after it
            run(f, 60.0, 4)
        }
        assertEquals(before, f.period, before * 0.002)
    }

    @Test fun jitterAroundTheRateStaysOnIt() {
        val f = RefreshRateFilter()
        val base = 1e9 / 120
        repeat(2000) { i -> f.tick((base * (if (i % 2 == 0) 0.93 else 1.07)).toLong()) }
        assertEquals(120.0, hzOf(f), 1.0)
    }

    /** A 120 Hz screen whose drawing sometimes takes two refreshes (EXPAND on a Retroid Pocket Duo, 1.7.3-beta.1): every
     * other refresh for a while reads as 60 Hz, and the mix after it must not leave it there, a game frame per tick. */
    @Test fun aMixOfRefreshesMissedAndNotIsNeverTheSlowerRate() {
        val r = 1e9 / 120
        for (mix in listOf(listOf(1, 1, 2), listOf(1, 2), listOf(1, 1, 1, 2, 2), listOf(1, 2, 1, 1, 2, 1, 1))) {
            val f = RefreshRateFilter()
            run(f, 120.0, 300)
            repeat(12) { f.tick((r * 2).toLong()) }
            var ticks = 0.0
            var frames = 0.0
            repeat(400) { i ->
                val n = mix[i % mix.size]
                ticks += n
                f.tick((r * n).toLong())
                frames += 1.0 / Math.round(f.period / r).let { if (it >= 2L) 1 else 2 }
            }
            // Game frames a second had every tick given its share: over 60 the game races.
            val fps = frames / (ticks * r / 1e9)
            assertEquals("$mix: $fps fps", true, fps < 63.0)
        }
    }

    /** Swaps that come in pairs (one right after the other, then a long wait) on a 60 Hz screen are 60 Hz. */
    @Test fun ticksInPairsMakeUpNoRate() {
        val f = RefreshRateFilter()
        run(f, 60.0, 300)
        repeat(400) { i -> f.tick(if (i % 2 == 0) 5_000_000L else 28_333_333L) }
        assertEquals(60.0, hzOf(f), 6.0)
    }

    /** A screen that went down to 60 Hz for good stays there through a few quick ticks. */
    @Test fun aScreenThatReallySlowedDownForgetsItsFasterRate() {
        val f = RefreshRateFilter()
        run(f, 120.0, 300)
        run(f, 60.0, 600)
        repeat(100) { i -> f.tick(if (i % 2 == 0) 5_000_000L else 28_333_333L) }
        assertEquals(60.0, hzOf(f), 6.0)
    }
}
