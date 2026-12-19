package com.pokedaisy.app.companion.coop.speed

import com.pokedaisy.app.companion.coop.CoopLink
import com.pokedaisy.app.companion.coop.CoopMessage
import com.pokedaisy.app.companion.coop.CoopPair
import com.pokedaisy.app.companion.coop.CoopPartner
import com.pokedaisy.app.companion.coop.CoopPeerId
import com.pokedaisy.app.companion.coop.CoopSaveId
import com.pokedaisy.app.companion.coop.CoopState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The one shared-speed path both hosts use: [CoopSpeedRunner] feeding a game run's [CoopSpeedHook]. */
class CoopSpeedHookTest {
    private val partner = CoopPartner(CoopPeerId("0".repeat(64)), "P", 1, false, CoopSaveId(1, 2, ByteArray(8) { 1 }))
    private val pair = CoopPair(CoopSaveId(3, 4, ByteArray(8) { 2 }), "ME", partner, null, 0L)
    private val scope = CoroutineScope(Dispatchers.Unconfined)

    private class Link : CoopLink {
        override val state = MutableStateFlow<CoopState>(CoopState.Off())
        override val messages = MutableSharedFlow<CoopMessage>()
        val sent = ArrayList<SpeedMsg>()
        override fun send(type: Int, payload: ByteArray): Boolean {
            if (state.value !is CoopState.Connected) return false
            CoopSpeedWire.decode(type, payload)?.let { sent += it }
            return true
        }
    }

    @After fun end() { scope.cancel() }

    @Test fun soloRulesWithoutALink() {
        val hook = CoopSpeedHook()
        assertFalse(hook.step(smartMode = true, requested = 2f, localSmartSlows = false))
        assertNull(hook.shared)
        assertEquals(3f, hook.requested(3f), 0f)
        assertNull("no shared speed: the host's own SMART rule", hook.slowed(3f, smartMode = true, localSmartSlows = true))
    }

    @Test fun theRunnerFeedsTheHookAndItsEndIsReported() {
        val link = Link().also { it.state.value = CoopState.Connected(partner, true) }
        val hook = CoopSpeedHook()
        val runner = CoopSpeedRunner(scope).also { it.hook = hook }
        runner.start(link, pair, { 0L }, battleBusy = { false })
        assertFalse(hook.step(smartMode = true, requested = 1f, localSmartSlows = false))
        assertEquals("linked: the shared 1x rules", 1f, hook.shared)
        assertEquals(1f, hook.requested(4f), 0f)
        assertEquals("the connect's STATE went out", SpeedMsg.State(100), link.sent.first())

        var opened = 0
        assertTrue("a speed control is taken", runner.takes(SpeedControl.FF_TOGGLE, pressed = true, connected = true) { opened++ })
        assertTrue("a release too, without opening", runner.takes(SpeedControl.FF_HOLD, pressed = false, connected = true) { opened++ })
        assertEquals(1, opened)

        runner.stop { it() }
        assertTrue("the shared speed ended", hook.step(smartMode = true, requested = 1f, localSmartSlows = false))
        assertFalse("solo again", runner.takes(SpeedControl.FF_TOGGLE, pressed = true, connected = true) { opened++ })
    }

    @Test fun aHookSetAfterTheStartGetsTheRunningSpeed() {
        val link = Link().also { it.state.value = CoopState.Connected(partner, true) }
        val runner = CoopSpeedRunner(scope)
        runner.start(link, pair, { 0L }, battleBusy = { false })
        val hook = CoopSpeedHook()
        runner.hook = hook
        hook.step(smartMode = false, requested = 1f, localSmartSlows = false)
        assertEquals(1f, hook.shared)
        assertEquals("the partner's slowdown only under a shared speed past 1x", false, hook.slowed(1f, smartMode = true, localSmartSlows = true))
    }
}
