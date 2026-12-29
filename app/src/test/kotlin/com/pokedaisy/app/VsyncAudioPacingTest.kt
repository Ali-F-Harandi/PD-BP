package com.pokedaisy.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/** Vsync pacing's audio guard (GitHub #80: music hiccups at 1x in 1.2.0). */
class VsyncAudioPacingTest {
    private val buffer = 4096

    @Test fun lowRunsAtOnceHighWaitsElseTheTick() {
        assertEquals(VsyncPace.CATCH_UP, vsyncPace(0, buffer))
        assertEquals(VsyncPace.CATCH_UP, vsyncPace(buffer * 3 / 8 - 1, buffer))
        assertEquals(VsyncPace.ON_TICK, vsyncPace(buffer / 2, buffer))
        assertEquals(VsyncPace.HOLD, vsyncPace(buffer * 7 / 10 + 1, buffer))
        assertEquals(VsyncPace.ON_TICK, vsyncPace(0, 0))   // no audio track: plain ticks
    }

    /**
     * The audio's refresh period (#80's "tonal shifts"): GL-thread ticks up to 2 ms either side of a 60.03 Hz refresh,
     * some skipped. The quick average the audio used to follow swings; total time over refreshes lands on the screen's
     * period, and starts over when the screen goes to 120 Hz.
     */
    @Test fun refreshAverageCancelsTickJitterAndFollowsARateChange() {
        val rnd = Random(7)
        val period = 1e9 / 60.03
        val avg = RefreshAverage()
        var fast = 0.0
        var fastLow = Double.MAX_VALUE
        var fastHigh = 0.0
        var audio = 0.0
        var refresh = 0L
        var last = 0L
        fun tickAt(p: Double, skip: Boolean) {
            refresh += if (skip) 2 else 1
            val at = (refresh * p).toLong() + rnd.nextLong(-2_000_000L, 2_000_000L)
            val d = at - last
            last = at
            fast = if (fast == 0.0) d.toDouble() else fast + (d - fast) * 0.05
            audio = avg.tick(d, fast)
        }
        repeat(1800) { i ->
            tickAt(period, skip = i % 97 == 0)
            if (i > 300) { fastLow = minOf(fastLow, fast); fastHigh = maxOf(fastHigh, fast) }
        }
        assertTrue("quick average swings: ${fastHigh / fastLow}", fastHigh / fastLow > 1.005)
        assertEquals(1.0, audio / period, 0.0005)

        // The screen goes to 120 Hz: the average starts over and finds the new period.
        val half = period / 2
        val base = last
        refresh = 0
        val from = base
        repeat(1800) { i ->
            refresh += 1
            val at = from + (refresh * half).toLong() + rnd.nextLong(-1_000_000L, 1_000_000L)
            val d = at - last
            last = at
            fast = fast + (d - fast) * 0.05
            audio = avg.tick(d, fast)
        }
        assertEquals(1.0, audio / half, 0.0005)
    }

    @Test fun oneHiccupsUnderrunsCountOnceButStayingDryStillTrips() {
        val ms = 1_000_000L
        val burst = AudioTroubleWatch()
        // The companion opening on an Air X: 20 underruns in under a second and a half.
        for (i in 0 until 20) assertFalse(burst.record(i * 70 * ms))
        // Dry all along: four episodes, within seven seconds.
        val dry = AudioTroubleWatch()
        val at = (0 until 1000).first { dry.record(it * 10 * ms) } * 10
        assertTrue("tripped after $at ms", at in 4_000..7_000)
    }

    @Test fun aLowReserveIsMadeUpPastWhereItRanLow() {
        val vsync = AudioReserve()
        assertFalse(vsync.after(buffer / 2, buffer, vsync = true))
        assertTrue(vsync.after(buffer * 3 / 8 - 1, buffer, vsync = true))
        assertTrue(vsync.after(buffer * 3 / 8 + 1, buffer, vsync = true) && vsync.low)
        assertFalse(vsync.after(buffer * 7 / 16, buffer, vsync = true) || vsync.low)
        assertFalse(vsync.after(buffer * 3 / 8 + 1, buffer, vsync = true))   // not low again until it is
        // The timer: on to three quarters, but pictures are only given up for the first part.
        val timer = AudioReserve()
        assertTrue(timer.after(0, buffer, vsync = false) && timer.low)
        assertTrue(timer.after(buffer / 2, buffer, vsync = false))
        assertFalse(timer.low)
        assertFalse(timer.after(buffer * 3 / 4, buffer, vsync = false))
        // Nothing written (FF, a clip): starts over.
        timer.after(0, buffer, vsync = false)
        assertFalse(timer.after(null, buffer, vsync = false) || timer.low)
    }

    @Test fun troubleNeedsSeveralUnderrunsCloseTogether() {
        val w = AudioTroubleWatch(max = 4, windowNanos = 10_000_000_000L)
        val s = 1_000_000_000L
        // Spread out: never trips.
        assertFalse(w.record(0))
        assertFalse(w.record(11 * s))
        assertFalse(w.record(22 * s))
        assertFalse(w.record(33 * s))
        // Four within ten seconds: trips.
        assertFalse(w.record(40 * s))
        assertFalse(w.record(42 * s))
        assertFalse(w.record(44 * s))
        assertTrue(w.record(46 * s))
    }

    /**
     * A 60 Hz screen whose refresh ticks sometimes go missing (the loop busy, or two refreshes close together
     * against a bank of one): the device plays a frame's worth of audio every refresh either way. With the guard,
     * a low buffer runs the next frame at once and the device never runs dry; ticks alone (1.2.0) drain it.
     */
    @Test fun lostRefreshesNoLongerRunTheBufferDry() {
        assertEquals(0, underruns(guard = true))
        assertTrue(underruns(guard = false) > 0)
    }

    private fun underruns(guard: Boolean): Int {
        val perFrame = 800        // audio frames a game frame makes (48 kHz / 60)
        val rng = Random(80)
        var queued = buffer / 2
        var dry = 0
        var catchUpRun = 0
        repeat(20_000) {
            // This refresh's frame, unless its tick went missing.
            if (rng.nextInt(20) != 0) queued = minOf(buffer, queued + perFrame)
            // The guard: run more frames at once while the buffer is low (at most two in a row).
            if (guard) {
                while (vsyncPace(queued, buffer) == VsyncPace.CATCH_UP && catchUpRun < 2) {
                    queued = minOf(buffer, queued + perFrame)
                    catchUpRun++
                }
                catchUpRun = 0
            }
            // The device plays a refresh's worth.
            queued -= perFrame
            if (queued < 0) {
                dry++
                queued = 0
            }
        }
        return dry
    }

    /**
     * A 120 Hz screen that goes to 60 Hz and back by itself, with stretches where its ticks agree on neither (Android 15
     * and 17, 1.7.3-beta.2: up to 78 fps at 1x). The game's speed stays the game's through all of it.
     */
    @Test fun aScreenThatKeepsChangingItsRateNeverMakesTheGameRace() {
        for (seed in 1..5) for (mixed in listOf(false, true)) {
            val rnd = Random(seed)
            val r = 1e9 / 120
            val ticks = ArrayList<Long>()
            fun stretch(seconds: Double, tick: () -> Int) {
                val end = seconds * 120
                var n = 0
                while (n < end) { val t = tick(); n += t; ticks += (t * r).toLong() + rnd.nextLong(-300_000L, 300_000L) }
            }
            stretch(5.0) { 1 }
            repeat(8) {
                stretch(1.5) { 2 }
                if (mixed) stretch(2.0) { if (rnd.nextInt(3) == 0) 2 else 1 }
                stretch(1.5) { 1 }
            }
            val fps = framesPerSecond(ticks)
            assertTrue("seed $seed mixed $mixed: ${fps.max()} fps in a 2 s window", fps.max() < 63.5)
            assertTrue("seed $seed mixed $mixed: ${fps.min()} fps in a 2 s window", fps.min() > 56.0)
        }
    }

    /** [EmulatorEngine]'s loop at 1x on these refresh [ticks], a frame's work 3 ms: the game frames a second in each 2 s. */
    private fun framesPerSecond(ticks: List<Long>): List<Double> {
        val rate = 48_000.0
        val bufferFrames = 3848
        val filter = RefreshRateFilter()
        val average = RefreshAverage()
        val reserve = AudioReserve()
        var period = 0.0
        var audioPeriod = 0.0
        var lock = 0
        var perFrame = 0
        var banked = 0
        var tickAt = 0.0
        var next = 0
        var now = 0.0
        var queued = bufferFrames / 2.0
        var catchUps = 0
        val starts = ArrayList<Double>()
        fun takeTick() {   // EmulatorEngine.onVsync
            val d = ticks[next++]
            tickAt += d
            period = filter.tick(d)
            audioPeriod = average.tick(d, period)
            if (banked < if (perFrame == 0) 1 else 2 * perFrame) banked++
        }
        fun passTo(t: Double) {
            while (next < ticks.size && tickAt + ticks[next] <= t) takeTick()
            queued = (queued - (t - now) / 1e9 * rate).coerceAtLeast(0.0)
            now = t
        }
        while (next < ticks.size) {
            starts += now
            lock = EmulatorEngine.vsyncLock(if (period > 0.0) 1e9 / period else 0.0, lock)
            val vsync = lock > 0
            if (vsync && perFrame == 0) banked = 0
            perFrame = lock
            passTo(now + 3e6)
            val refresh = (audioPeriod.takeIf { it > 0.0 } ?: period) * perFrame
            val made = if (vsync) rate * refresh / 1e9 * (1.0 + 0.005 * (1.0 - 2.0 * queued / bufferFrames)) else rate / GBA_FPS_HZ
            queued = minOf(bufferFrames.toDouble(), queued + made)
            val refill = reserve.after(queued.toInt(), bufferFrames, vsync)
            if (!vsync) {
                if (refill && catchUps < 2) { catchUps++; continue }
                catchUps = 0
                passTo(maxOf(now, starts.last() + 1e9 / GBA_FPS_HZ))
                continue
            }
            val pace = if (refill) VsyncPace.CATCH_UP else vsyncPace(queued.toInt(), bufferFrames)
            if (pace == VsyncPace.CATCH_UP && catchUps < 2) {
                catchUps++
                if (banked >= perFrame) banked -= perFrame
                continue
            }
            catchUps = 0
            if (pace == VsyncPace.HOLD) banked = 0
            while (banked < perFrame && next < ticks.size) passTo(tickAt + ticks[next])
            banked = (banked - perFrame).coerceAtLeast(0)
            if (pace == VsyncPace.HOLD) passTo(now + holdNanos((now - starts.last()).toLong()))
        }
        // From 3 s in: the first ticks only find the rate.
        return (6 until (now / 5e8).toInt() - 4).map { w -> starts.count { it >= w * 5e8 && it < w * 5e8 + 2e9 } / 2.0 }
    }

    private companion object {
        const val GBA_FPS_HZ = 16_777_216.0 / 280_896.0
    }
}
