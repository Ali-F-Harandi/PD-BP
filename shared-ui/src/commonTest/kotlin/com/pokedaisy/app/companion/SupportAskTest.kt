package com.pokedaisy.app.companion

import kotlin.test.*

/** The support window's timing: at 5, 20, 50 ... 1,000 hours of play, never two asks within [SupportAsk.MIN_GAP], never
 * again after I ALREADY SUPPORT. */
class SupportAskTest {
    private val h = SupportAsk.HOUR

    @Test fun asksAfter5HoursOfPlay() {
        assertFalse(SupportAsk.due(played = 4 * h, askAt = SupportAsk.FIRST_ASK, supporter = false))
        assertTrue(SupportAsk.due(played = 5 * h, askAt = SupportAsk.FIRST_ASK, supporter = false))
        assertTrue(SupportAsk.due(played = 40 * h, askAt = SupportAsk.FIRST_ASK, supporter = false))
    }

    @Test fun remindMeLaterWaitsForTheNextPoint() {
        assertEquals(20 * h, SupportAsk.remindAt(played = 5 * h))
        assertEquals(50 * h, SupportAsk.remindAt(played = 20 * h))
        assertEquals(1000 * h, SupportAsk.remindAt(played = 750 * h))
        val at = SupportAsk.remindAt(played = 5 * h)
        assertFalse(SupportAsk.due(played = 19 * h, askAt = at, supporter = false))
        assertTrue(SupportAsk.due(played = 20 * h, askAt = at, supporter = false))
    }

    @Test fun aPointReachedLateNeverAsksTwiceInARow() {
        // Seen at 45 h (the library not opened since 20 h): 50 is within MIN_GAP, so the next is 100.
        assertEquals(100 * h, SupportAsk.remindAt(played = 45 * h))
        assertEquals(50 * h, SupportAsk.remindAt(played = 40 * h))
    }

    @Test fun noThanksSkipsOnePoint() {
        assertEquals(50 * h, SupportAsk.noThanksAt(played = 5 * h))
        assertEquals(200 * h, SupportAsk.noThanksAt(played = 50 * h))
    }

    @Test fun nothingPastTheLastPoint() {
        assertEquals(SupportAsk.NEVER, SupportAsk.remindAt(played = 1000 * h))
        assertEquals(SupportAsk.NEVER, SupportAsk.noThanksAt(played = 750 * h))
        assertFalse(SupportAsk.due(played = 5000 * h, askAt = SupportAsk.NEVER, supporter = false))
    }

    @Test fun anOldAnswerIsAskedAgainNoSoonerThan20HoursOfPlay() {
        assertEquals(50 * h, SupportAsk.afterOldAnswer(played = 12 * h))
        assertEquals(50 * h, SupportAsk.afterOldAnswer(played = 30 * h))
        assertEquals(100 * h, SupportAsk.afterOldAnswer(played = 31 * h))
    }

    @Test fun neverAgainForASupporter() {
        assertFalse(SupportAsk.due(played = 100 * h, askAt = SupportAsk.FIRST_ASK, supporter = true))
    }

    @Test fun atMostNineAsksIn1000Hours() {
        var played = 0L
        var asks = 0
        var at = SupportAsk.FIRST_ASK
        while (played <= 1100 * h) {
            if (SupportAsk.due(played, at, supporter = false)) { asks++; at = SupportAsk.remindAt(played) }
            played += h
        }
        assertEquals(SupportAsk.ASK_HOURS.size, asks)
    }

    @Test fun theSitesAreTheWebsiteSOwnPages() {
        assertEquals(
            listOf("https://buymeacoffee.com/lidor30g", "https://www.patreon.com/cw/pokedaisy", "https://ko-fi.com/pokedaisy"),
            SupportAsk.Site.entries.map { it.url },
        )
    }
}
