package com.pokedaisy.app.game

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class FramePacerTest {
    private fun run(hz: Double, seconds: Double, pacer: FramePacer = FramePacer()): List<Int> =
        (0 until (hz * seconds).toInt()).map { pacer.framesAt(it / hz) }

    @Test
    fun keepsTheGamesSpeedAtSixtyHertz() {
        val frames = run(60.0, 60.0)
        assertTrue(frames.all { it in 0..1 }, "never two frames a refresh")
        val total = frames.sum()
        assertTrue(kotlin.math.abs(total - FramePacer.FPS * 60) <= 2, "$total frames in a minute")
    }

    @Test
    fun runsEveryOtherRefreshAtOneTwentyHertz() {
        val frames = run(120.0, 10.0)
        assertTrue(frames.all { it in 0..1 })
        assertTrue(kotlin.math.abs(frames.sum() - FramePacer.FPS * 10) <= 2)
    }

    @Test
    fun keepsRequestedSlowAndFastSpeedsAtDifferentRefreshRates() {
        for (hz in listOf(60.0, 120.0)) for (speed in listOf(0.25, 0.5, 1.5, 2.0, 4.0, 10.0)) {
            val pacer = FramePacer()
            val frames = (0 until (hz * 10).toInt()).map { pacer.framesAt(it / hz, speed) }
            assertTrue(frames.all { it >= 0 })
            assertTrue(kotlin.math.abs(frames.sum() - FramePacer.FPS * 10 * speed) <= 12,
                "${frames.sum()} frames at ${speed}x on $hz Hz")
        }
    }

    @Test
    fun fastForwardDropsTimeSpentAwayInsteadOfCatchingUpForever() {
        val pacer = FramePacer()
        pacer.framesAt(0.0, 4.0)
        assertEquals(FramePacer.MAX_CATCH_UP * 4, pacer.framesAt(30.0, 4.0))
        assertEquals(4, pacer.framesAt(30.0 + 1 / 60.0, 4.0))
        pacer.reset()
        assertEquals(1, pacer.framesAt(60.0, 0.25))
    }

    @Test
    fun pacesNdsGamesAtNdsFps() {
        val pacer = FramePacer(FramePacer.NDS_FPS)
        val frames = run(60.0, 60.0, pacer)
        assertTrue(frames.all { it in 0..1 }, "never two DS frames a 60 Hz refresh")
        val total = frames.sum()
        assertTrue(kotlin.math.abs(total - FramePacer.NDS_FPS * 60) <= 2, "$total DS frames in a minute")
    }

    @Test
    fun aLongGapIsNotOwed() {
        val pacer = FramePacer()
        pacer.framesAt(0.0)
        assertEquals(FramePacer.MAX_CATCH_UP, pacer.framesAt(5.0))
        assertEquals(1, pacer.framesAt(5.0 + 1 / 60.0))
        pacer.reset()
        assertEquals(1, pacer.framesAt(100.0))
        assertEquals(1, pacer.framesAt(100.0 + 1 / 60.0))
    }

    private fun locked(hz: Double, seconds: Double, jitter: (Int) -> Double = { 0.0 }, fps: Double = FramePacer.FPS): Pair<FramePacer, List<Int>> {
        val pacer = FramePacer(fps, lockToRefresh = true)
        return pacer to (0 until (hz * seconds).toInt()).map { pacer.framesAt(it / hz + jitter(it)) }
    }

    @Test
    fun lockedToSixtyHertzRunsExactlyOneFrameEveryRefresh() {
        val (pacer, frames) = locked(60.0, 60.0)
        // Past the first second (the period is being learned), never a refresh without a new frame.
        assertTrue(frames.drop(60).all { it == 1 }, "a held or doubled frame: ${frames.withIndex().drop(60).filter { it.value != 1 }.take(5)}")
        assertEquals(1, pacer.refreshesPerFrame)
        assertTrue(kotlin.math.abs(pacer.lockedFrameHz - 60.0) < 0.01, "${pacer.lockedFrameHz}")
    }

    @Test
    fun lockedToOneTwentyHertzRunsEveryOtherRefresh() {
        val (pacer, frames) = locked(120.0, 10.0)
        val steady = frames.drop(120)
        assertTrue(steady.all { it in 0..1 })
        assertTrue(steady.zipWithNext().all { (a, b) -> a + b == 1 }, "not every other refresh")
        assertEquals(2, pacer.refreshesPerFrame)
    }

    @Test
    fun aLateCallbackDoesNotDoubleOrDropFrames() {
        // The main thread busy for 5 ms now and then: the callback comes late, the next one early.
        val (_, frames) = locked(60.0, 30.0, jitter = { if (it % 7 == 3) 0.005 else 0.0 })
        assertTrue(frames.drop(60).all { it == 1 }, frames.drop(60).withIndex().filter { it.value != 1 }.take(5).toString())
    }

    @Test
    fun aVeryLateCallbackKeepsTheGameOnTime() {
        // The main thread busy for 9 ms (over half a refresh) now and then: frames may bunch up, but never run ahead.
        val seconds = 60.0
        val (_, frames) = locked(60.0, seconds, jitter = { if (it % 7 == 3) 0.009 else 0.0 })
        assertTrue(kotlin.math.abs(frames.drop(60).sum() - (60.0 * seconds - 60)) <= 1, "${frames.drop(60).sum()} frames")
        assertTrue(frames.drop(60).all { it in 0..2 })
    }

    @Test
    fun aMissedRefreshIsRunNextTime() {
        val pacer = FramePacer(lockToRefresh = true)
        repeat(120) { pacer.framesAt(it / 60.0) }
        // Refresh 120 never came: 121 stands for both.
        assertEquals(2, pacer.framesAt(121 / 60.0))
        assertEquals(1, pacer.framesAt(122 / 60.0))
    }

    @Test
    fun ninetyHertzAndFastForwardStayOnTime() {
        val (pacer, frames) = locked(90.0, 20.0)
        assertEquals(0, pacer.refreshesPerFrame, "90 Hz isn't a multiple of the game's rate")
        assertTrue(kotlin.math.abs(frames.sum() - FramePacer.FPS * 20) <= 2)
        val ff = FramePacer(lockToRefresh = true)
        val ffFrames = (0 until 600).map { ff.framesAt(it / 60.0, 2.0) }
        assertEquals(0, ff.refreshesPerFrame)
        assertTrue(kotlin.math.abs(ffFrames.sum() - FramePacer.FPS * 20) <= 4)
    }

    @Test
    fun dsGamesLockToo() {
        val (pacer, frames) = locked(60.0, 10.0, fps = FramePacer.NDS_FPS)
        assertTrue(frames.drop(60).all { it == 1 })
        assertEquals(1, pacer.refreshesPerFrame)
    }

    @Test
    fun soundIsStretchedToTheDisplaysFrameAndNudgedTowardsItsTarget() {
        val exact = AudioRateControl.rate(48000.0, FramePacer.FPS, 60.0, queuedFrames = 1600, targetFrames = 1600)
        assertTrue(kotlin.math.abs(exact - 48000.0 * FramePacer.FPS / 60.0) < 1e-6)
        val low = AudioRateControl.rate(48000.0, FramePacer.FPS, 60.0, queuedFrames = 0, targetFrames = 1600)
        val high = AudioRateControl.rate(48000.0, FramePacer.FPS, 60.0, queuedFrames = 9999, targetFrames = 1600)
        assertTrue(low > exact && high < exact, "more samples a frame while the queue is low")
        assertTrue(kotlin.math.abs(low / exact - 1.0) <= AudioRateControl.MAX_NUDGE + 1e-9)
    }
}
