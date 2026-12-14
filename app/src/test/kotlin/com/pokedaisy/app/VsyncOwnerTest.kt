package com.pokedaisy.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The Retroid Pocket Nova: a new game view's GL thread ticks while the old one still does. */
class VsyncOwnerTest {
    private fun thread() = Thread {}

    @Test fun theNewestThreadTakesOverAndTheOldOneNeverComesBack() {
        val owner = VsyncOwner()
        val old = thread()
        val new = thread()
        assertEquals(VsyncOwner.COUNTS, owner.tick(old))
        assertEquals(VsyncOwner.COUNTS, owner.tick(old))
        assertEquals(VsyncOwner.TOOK_OVER, owner.tick(new))
        // Interleaved: only the new thread's ticks count from now on.
        repeat(10) {
            assertEquals(VsyncOwner.IGNORED, owner.tick(old))
            assertEquals(VsyncOwner.COUNTS, owner.tick(new))
        }
    }

    /** The old view's thread ticks alone, then both for a few seconds, then the new one alone: counted as one screen
     * the rate jumps 60 -> 120 -> 60 and the check strikes (the timer then paced 1x); filtered it never does. */
    @Test fun anOverlapStrikesTheCheckOnlyWhenBothThreadsCount() {
        val period = (1e9 / 60.0).toLong()
        fun run(filtered: Boolean): Boolean {
            val check = VsyncCheck()
            val owner = VsyncOwner()
            val old = thread()
            val new = thread()
            var t = 1L
            for (second in 0 until 12) repeat(60) {
                val ticking = buildList {
                    if (second < 6) add(old to t)
                    if (second >= 3) add(new to t + period / 2)
                }
                for ((th, at) in ticking) if (!filtered || owner.tick(th) != VsyncOwner.IGNORED) check.tick(at, { 60f })
                t += period
            }
            return check.unreliable
        }
        assertTrue(run(filtered = false))
        assertFalse(run(filtered = true))
    }
}
