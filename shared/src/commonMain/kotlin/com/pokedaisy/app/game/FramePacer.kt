package com.pokedaisy.app.game

import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * How many game frames each display refresh runs, so the game keeps its own speed ([FPS], a GBA's and a Game Boy's
 * 59.73 a second) whatever the display's refresh is: the time since the last refresh adds up, and each whole frame's
 * worth runs. A long gap (the app was away, a stall) owes at most [MAX_CATCH_UP] real-time frames, scaled by the requested speed, and drops the rest.
 *
 * With [lockToRefresh], 1x on a display whose refresh is a whole multiple of the game's rate (within 1.5%: 60 / 120 Hz)
 * runs exactly one frame every [refreshesPerFrame] refreshes instead, like Android's vsync pacing: counting time at
 * 59.73 frames a second on a 60 Hz screen left one refresh in ~224 with no new frame (the picture held twice every
 * 3.7 s), and a late refresh callback (the main thread busy) made the next one run two. The game then runs 0.46% fast;
 * the host resamples its sound to match ([lockedFrameHz]).
 */
class FramePacer(var fps: Double = FPS, private val lockToRefresh: Boolean = false) {
    private var lastSeconds = -1.0
    private var owed = 0.0
    /** The display's refresh period (seconds), smoothed over refreshes; kept across [reset]: it's the screen's. */
    private var period = 0.0
    private var rejected = 0
    private var refreshes = 0
    /** Refreshes the callbacks stood for, in time, not yet counted into [refreshes]. */
    private var refreshTime = 0.0
    private var locked = 0

    /** Refreshes per game frame while the last refresh ran 1x locked to the display, else 0. */
    val refreshesPerFrame: Int get() = locked

    /** Game frames a second while locked to the display (60.0 on a 60 / 120 Hz screen), else 0. */
    val lockedFrameHz: Double get() = if (locked > 0 && period > 0.0) 1.0 / (period * locked) else 0.0

    /** Frames to run at a refresh shown at [nowSeconds] (any clock that counts seconds). */
    fun framesAt(nowSeconds: Double, speed: Double = 1.0): Int {
        require(fps.isFinite() && fps > 0.0)
        require(speed.isFinite() && speed > 0.0 && speed <= 64.0)
        if (lastSeconds < 0) {
            lastSeconds = nowSeconds
            refreshes = 0
            refreshTime = 0.0
            return 1
        }
        val elapsed = (nowSeconds - lastSeconds).coerceAtLeast(0.0)
        lastSeconds = nowSeconds
        notePeriod(elapsed)
        val n = if (lockToRefresh && speed == 1.0) lockFor(period) else 0
        if (n != locked) { locked = n; refreshes = 0; refreshTime = 0.0; owed = 0.0 }
        if (n > 0) {
            if (elapsed > MAX_CATCH_UP * n * period) { refreshes = 0; refreshTime = 0.0; return 1 }   // away: nothing owed
            // Refreshes this callback stands for, counted from the time since the first one: a late callback (the main
            // thread was busy) covers the ones it missed, and the early one after it takes back what it ran ahead.
            // Rounding each callback on its own counted a late one (over half a refresh) as two and the early one
            // after it as one more: 3 frames for 2 refreshes.
            refreshTime += elapsed / period
            val whole = refreshTime.roundToInt()
            refreshTime -= whole
            refreshes += whole
            val due = (refreshes / n).coerceAtMost(MAX_CATCH_UP)
            refreshes -= (refreshes / n) * n
            return due
        }
        // Bound a stall in real time before scaling, so fast-forward keeps its requested speed.
        owed += elapsed.coerceAtMost(MAX_CATCH_UP / fps) * fps * speed
        // Running a refresh's frame a little early keeps a 60 Hz display at one frame a refresh.
        val limit = kotlin.math.ceil(MAX_CATCH_UP * speed).toInt().coerceAtLeast(1)
        val due = (owed + EARLY).toInt().coerceIn(0, limit)
        owed = if (elapsed > MAX_CATCH_UP / fps) 0.0 else owed - due
        return due
    }

    /** A gap (a paused view, a missed refresh) or a late callback isn't a period; a run of them means the display changed. */
    private fun notePeriod(elapsed: Double) {
        if (elapsed !in MIN_PERIOD..MAX_PERIOD) return
        if (period == 0.0 || rejected >= RELEARN_AFTER) {
            period = elapsed
            rejected = 0
        } else if (abs(elapsed / period - 1.0) <= OUTLIER) {
            period += (elapsed - period) * SMOOTHING
            rejected = 0
        } else {
            rejected++
        }
    }

    private fun lockFor(p: Double): Int {
        if (p <= 0.0) return 0
        val hz = 1.0 / p
        val n = (hz / fps).roundToInt()
        return if (n >= 1 && abs(hz / n / fps - 1.0) < LOCK_TOLERANCE) n else 0
    }

    /** Starts over: after a pause, the time away isn't owed. */
    fun reset() {
        lastSeconds = -1.0
        owed = 0.0
        refreshes = 0
        refreshTime = 0.0
    }

    companion object {
        /** 2^24 cycles a second over 280,896 a frame (GBA / Game Boy: ~59.73 fps). */
        const val FPS = 16777216.0 / 280896.0
        /** ARM7 33.513982 MHz over 560,190 cycles a frame (Nintendo DS: ~59.83 fps). */
        const val NDS_FPS = 33513982.0 / 560190.0
        const val MAX_CATCH_UP = 3
        private const val EARLY = 0.25
        private const val LOCK_TOLERANCE = 0.015
        private const val MIN_PERIOD = 0.004
        private const val MAX_PERIOD = 0.034
        private const val SMOOTHING = 0.05
        private const val OUTLIER = 0.25
        private const val RELEARN_AFTER = 30
    }
}
