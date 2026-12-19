package com.pokedaisy.app.achievements

import kotlin.test.*

/** Progress pop-ups only for real progress ([ProgressGate]): a measured value that jumps and falls back in a wild battle's
 * start (Emerald, LeafGreen: pop-ups for unrelated achievements in every battle) shows at most once, and never stops the
 * real progress after it from showing (Seaglass, 1.7.0 beta 1: 159 -> 160 trainers and no pop-up). */
class ProgressGateTest {
    private val hold = ProgressGate.HOLD_FRAMES

    /** An event at [frame], then the list read [after] frames later with [listed]: what showed. */
    private fun ProgressGate<String>.step(id: Int, event: String, listed: String, frame: Long, after: Long = hold): List<String> =
        listOfNotNull(offer(id, event, frame, event)) + listed(listOf(id to listed), frame + after)

    @Test
    fun realProgressShowsOnceTheListHasIt() {
        val g = ProgressGate<String>()
        g.listed(listOf(1 to "159/400"), 0)
        assertNull(g.offer(1, "160/400", 10, "160/400"))
        assertTrue(g.waiting)
        // Read too soon: still held, read again.
        assertEquals(emptyList(), g.listed(listOf(1 to "160/400"), 20))
        assertEquals(listOf("160/400"), g.listed(listOf(1 to "160/400"), 10 + hold))
        assertFalse(g.waiting)
        assertEquals(listOf("161/400"), g.step(1, "161/400", "161/400", 200))
    }

    @Test
    fun aMomentsHighReadShowsNothingAndLeavesTheNextStepShowing() {
        val g = ProgressGate<String>()
        g.listed(listOf(1 to "159/400"), 0)
        // The battle's start: a high read for a moment, gone by the time the list is read.
        assertEquals(emptyList(), g.step(1, "300/400", "159/400", 100))
        // The beta 1 gate kept 300 as the mark here, and every real step under it was dropped.
        assertEquals(listOf("160/400"), g.step(1, "160/400", "160/400", 300))
    }

    @Test
    fun aHighReadHeldThroughABattleShowsOnceAndNeverBlocksWhatComesAfter() {
        val g = ProgressGate<String>()
        g.listed(listOf(1 to "0/150"), 0)
        assertEquals(listOf("3/150"), g.step(1, "3/150", "3/150", 100))
        g.listed(listOf(1 to "3/150"), 200)   // read twice: it settles there for the battle
        // After the battle it falls back and settles where it really is.
        g.offer(1, "0/150", 300, "0/150")
        g.listed(listOf(1 to "0/150"), 330); g.listed(listOf(1 to "0/150"), 360)
        // Every battle after: the same read again shows nothing new.
        repeat(5) { assertEquals(emptyList(), g.step(1, "3/150", "3/150", 400L + it * 100)) }
        g.listed(listOf(1 to "0/150"), 1000); g.listed(listOf(1 to "0/150"), 1030)
        // Real progress still shows.
        assertEquals(listOf("1/150"), g.step(1, "1/150", "1/150", 1100))
    }

    @Test
    fun aHighMarkFromABattleThatNeverFellBackGivesWayToTheRealProgress() {
        // Seaglass, 1.7.0: the trainers' count read high in a battle while the list was read twice (other achievements'
        // events), so it settled there; it fell back with no event of its own, and every real step under the mark was
        // dropped, its list reads never alike (each one a step on).
        val g = ProgressGate<String>()
        g.listed(listOf(1 to "159/400"), 0)
        g.listed(listOf(1 to "390/400"), 100); g.listed(listOf(1 to "390/400"), 130)
        assertEquals(emptyList(), g.step(1, "160/400", "160/400", 300))
        // The second read under the mark settles it where it is: the next step shows.
        assertEquals(emptyList(), g.step(1, "161/400", "161/400", 400))
        assertEquals(listOf("162/400"), g.step(1, "162/400", "162/400", 500))
        assertEquals(listOf("163/400"), g.step(1, "163/400", "163/400", 600))
    }

    @Test
    fun aSingleLowReadDoesNotMoveTheMark() {
        val g = ProgressGate<String>()
        g.listed(listOf(1 to "159/400"), 0)
        g.listed(listOf(1 to "0/400"), 100)
        // Back where it was: not news.
        assertEquals(emptyList(), g.step(1, "159/400", "159/400", 200))
        assertEquals(listOf("160/400"), g.step(1, "160/400", "160/400", 300))
    }

    @Test
    fun theListsValuesCountAsHad() {
        val g = ProgressGate<String>()
        g.listed(listOf(7 to "20/30"), 0)
        assertNull(g.offer(7, "12/30", 10, "12/30")); assertFalse(g.waiting)
        assertNull(g.offer(7, "20/30", 10, "20/30")); assertFalse(g.waiting)
        assertEquals(listOf("21/30"), g.step(7, "21/30", "21/30", 50))
    }

    @Test
    fun resetStartsOver() {
        val g = ProgressGate<String>()
        assertEquals(listOf("50%"), g.step(2, "50%", "50%", 0))
        assertEquals(emptyList(), g.step(2, "50%", "50%", 100))
        g.reset()
        assertEquals(listOf("50%"), g.step(2, "50%", "50%", 200))
    }

    @Test
    fun unreadableProgressStillShowsAtOnce() {
        val g = ProgressGate<String>()
        assertEquals("Level 5", g.offer(3, "Level 5", 0, "Level 5"))
        assertEquals("Level 5", g.offer(3, "Level 5", 1, "Level 5"))
        assertEquals("none", g.offer(3, null, 2, "none"))
        assertFalse(g.waiting)
    }

    @Test
    fun aHeldRiseTheListCantReadIsDropped() {
        val g = ProgressGate<String>()
        assertNull(g.offer(4, "2/10", 0, "2/10"))
        assertEquals(emptyList(), g.listed(listOf(4 to null), hold))
        assertFalse(g.waiting)
    }

    @Test
    fun fractions() {
        assertEquals(0.5, progressFraction("1,000/2,000")!!, 1e-9)
        assertEquals(0.45, progressFraction("45%")!!, 1e-9)
        assertEquals(0.25, progressFraction("1 / 4")!!, 1e-9)
        assertNull(progressFraction("3/0"))
        assertNull(progressFraction(""))
        assertNull(progressFraction("abc"))
    }
}
