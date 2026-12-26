package com.pokedaisy.app.companion.ui

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** HUD > FADE WHILE WALKING: when it fades and what brings it back. */
class HudFadeTest {
    private var now = 0L
    private val fade = HudFadeState { now }

    /** Walks for [ms], a step seen every [every] (the companion's samples). */
    private fun walk(ms: Long, every: Long = 500) { val end = now + ms; while (now < end) { now += every; fade.moved() } }

    @Test fun aStepOrTwoDoesNotFade() {
        walk(1000)
        assertFalse(fade.faded)
    }

    @Test fun walkingFadesAndStandingStillKeepsIt() {
        walk(2500)
        assertTrue(fade.faded)
        now += 60_000
        assertTrue(fade.faded)
    }

    @Test fun samplesASecondApartFadeToo() {
        walk(3000, every = 1000)
        assertTrue(fade.faded)
    }

    @Test fun stepsFarApartNeverAddUp() {
        repeat(10) { now += 5000; fade.moved() }
        assertFalse(fade.faded)
    }

    @Test fun aTapBringsItBackForAWhileEvenWalking() {
        walk(3000)
        fade.tapped()
        assertFalse(fade.faded)
        walk(HudFadeState.AFTER_TAP - 500)
        assertFalse(fade.faded)
        walk(1000)
        assertTrue(fade.faded)
    }

    @Test fun resetStartsOver() {
        walk(3000)
        fade.reset()
        assertFalse(fade.faded)
        walk(1000)
        assertFalse(fade.faded)
    }
}
