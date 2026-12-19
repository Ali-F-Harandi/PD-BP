package com.pokedaisy.app

import com.pokedaisy.app.CompanionTriggers.Source.AXIS
import com.pokedaisy.app.CompanionTriggers.Source.KEY
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CompanionTriggersTest {
    private val l2 = 104
    private val r2 = 105

    @Test
    fun theyFollowTheScreenLastUsed() {
        val t = CompanionTriggers()
        assertFalse("the game's until the companion is touched", t.onCompanion)
        t.companionTouched()
        assertTrue(t.onCompanion)
        // Stepping tabs doesn't give them back.
        t.down(r2, KEY); t.up(r2, KEY)
        assertTrue(t.onCompanion)
        t.gameUsed()
        assertFalse(t.onCompanion)
    }

    @Test
    fun aPullReportedTwiceIsOnePress() {
        val t = CompanionTriggers()
        assertTrue(t.down(r2, AXIS))
        assertFalse(t.down(r2, KEY))
        t.up(r2, AXIS)
        assertFalse("still held as a key", t.down(r2, AXIS))
        t.up(r2, KEY); t.up(r2, AXIS)
        assertTrue("let go, the next pull counts", t.down(r2, KEY))
        assertTrue("the other trigger is its own", t.down(l2, KEY))
    }

    @Test
    fun aLostReleaseDoesNotStick() {
        val t = CompanionTriggers()
        t.down(l2, KEY)
        t.clear()
        assertTrue(t.down(l2, KEY))
    }
}
