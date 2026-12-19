package com.pokedaisy.app.companion.coop.speed

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SharedSpeedRulesTest {
    private val bools = listOf(false, true)

    @Test fun soloIsUnchanged() {
        assertEquals(5f, SharedSpeedRules.requested(null, 5f))
        assertEquals(0.5f, SharedSpeedRules.requested(null, 0.5f))
        for (requested in listOf(1f, 2f)) for (smart in bools) for (local in bools) for (partner in bools) {
            val today = smart && requested > 1f && local
            assertEquals(
                "requested=$requested smart=$smart local=$local partner=$partner",
                today, SharedSpeedRules.slowed(null, requested, smart, local, partner),
            )
        }
    }

    @Test fun sharedOverridesSolo() {
        assertEquals(3f, SharedSpeedRules.requested(3f, 5f))
        assertEquals(1f, SharedSpeedRules.requested(1f, 2f))
        assertEquals(1f, SharedSpeedRules.requested(1f, Float.POSITIVE_INFINITY))
    }

    @Test fun partnerSlowsEvenOnNormal() {
        assertTrue(SharedSpeedRules.slowed(2f, 2f, smartMode = false, localSmartSlows = false, partnerSlowed = true))
        assertTrue(SharedSpeedRules.slowed(2f, 2f, smartMode = true, localSmartSlows = false, partnerSlowed = true))
        // Our own SMART still slows our game under a shared speed; NORMAL ignores its own menus.
        assertTrue(SharedSpeedRules.slowed(2f, 2f, smartMode = true, localSmartSlows = true, partnerSlowed = false))
        assertFalse(SharedSpeedRules.slowed(2f, 2f, smartMode = false, localSmartSlows = true, partnerSlowed = false))
        // With no shared speed the partner's slowdown means nothing.
        assertFalse(SharedSpeedRules.slowed(null, 2f, smartMode = false, localSmartSlows = false, partnerSlowed = true))
    }

    @Test fun normalNeverSendsSlowed() {
        for (requested in listOf(1f, 2f, 4f)) for (local in bools)
            assertFalse(SharedSpeedRules.localSlowedToSend(smartMode = false, requested = requested, localSmartSlows = local))
        assertTrue(SharedSpeedRules.localSlowedToSend(smartMode = true, requested = 2f, localSmartSlows = true))
        assertFalse(SharedSpeedRules.localSlowedToSend(smartMode = true, requested = 2f, localSmartSlows = false))
    }

    @Test fun nothingSlowsAtOneX() {
        for (shared in listOf(null, 1f)) for (smart in bools) for (local in bools) for (partner in bools)
            assertFalse(SharedSpeedRules.slowed(shared, 1f, smart, local, partner))
        for (smart in bools) for (local in bools)
            assertFalse(SharedSpeedRules.localSlowedToSend(smart, 1f, local))
        assertFalse(SharedSpeedRules.slowed(2f, 0.5f, smartMode = true, localSmartSlows = true, partnerSlowed = true))
    }
}
