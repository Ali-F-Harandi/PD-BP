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
}
