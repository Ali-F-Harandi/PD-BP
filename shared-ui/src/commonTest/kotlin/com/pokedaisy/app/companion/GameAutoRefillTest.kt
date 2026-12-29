package com.pokedaisy.app.companion

import com.pokedaisy.app.Prefs
import com.pokedaisy.app.companion.data.GameCalls
import com.pokedaisy.app.companion.data.GameKind
import com.pokedaisy.app.companion.data.ItemUseOutcome
import com.pokedaisy.app.companion.data.ItemUseResult
import com.pokedaisy.app.companion.data.ItemView
import com.pokedaisy.app.companion.data.MemoryReader
import com.pokedaisy.app.companion.data.RepelRefill
import com.pokedaisy.app.companion.data.SnapshotView
import com.pokedaisy.app.companion.data.activeGame
import com.pokedaisy.app.game.GameSession
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class GameAutoRefillTest {
    private var previousGame = GameKind.EMERALD
    @BeforeTest fun rememberGame() { previousGame = activeGame; activeGame = GameKind.EMERALD }
    @AfterTest fun restoreGame() { activeGame = previousGame }

    @Test fun keepsTheActiveKindAndInvalidatesWorkQueuedBeforeAStateChange() {
        val calls = object : GameCalls {
            override fun call(fn: Long, a0: Int, a1: Int, a2: Int, a3: Int) = 0L
            override fun read(addr: Long, len: Int) = ByteArray(len)
            override fun write(addr: Long, bytes: ByteArray) = false
        }
        val session = GameSession(calls, { true }) { _, error -> throw error }
        val refill = GameAutoRefill(Prefs(PrefsCompanionSettingsTest.Store()), session)
        val bag = listOf(ItemView(86, "Repel", 3, null), ItemView(83, "Super Repel", 3, null))
        val snapshot = SnapshotView(connected = true, items = bag)
        val attempted = mutableListOf<Int>()
        val notices = mutableListOf<Int>()

        fun observe(steps: Int, snap: SnapshotView = snapshot) = refill.observe(snap, steps, prepare = { (id, _) ->
            { _, _ -> attempted += id; ItemUseOutcome(ItemUseResult.USED) }
        }, used = { notices += it })

        refill.set(true)
        observe(80)
        observe(10)
        observe(9)
        session.serviceField(true, true)
        assertEquals(listOf(86), attempted)

        observe(110) // The larger sum includes the previous Repel's remaining steps.
        observe(8)
        session.serviceField(true, true)
        assertEquals(listOf(86, 86), attempted)

        observe(1)
        refill.reset()
        observe(8, snapshot.copy(inBattle = true))
        session.serviceField(true, true)
        assertEquals(listOf(86, 86), attempted)
        assertEquals(attempted, notices)
    }

    /** Surfing (a step every 8 frames) at [speed] from 100 steps, a sample a second, whatever its phase: the refills that went on. */
    private fun surf(speed: Int, phase: Int, polled: Boolean): Pair<Int, Boolean> {
        val calls = object : GameCalls {
            override fun call(fn: Long, a0: Int, a1: Int, a2: Int, a3: Int) = 0L
            override fun read(addr: Long, len: Int) = ByteArray(len)
            override fun write(addr: Long, bytes: ByteArray) = false
        }
        val reader = object : MemoryReader { override fun readCoreMemory(address: Long, length: Int) = ByteArray(length) }
        val session = GameSession(calls, { true }) { _, error -> throw error }
        val refill = GameAutoRefill(Prefs(PrefsCompanionSettingsTest.Store()), session)
        val snapshot = SnapshotView(connected = true, items = listOf(ItemView(86, "Repel", 9, null)))
        refill.set(true)
        var steps = 100
        var refills = 0
        var woreOff = false
        for (frame in 0 until 60 * speed * 10) {
            if (frame % 8 == 7 && steps > 0 && --steps == 0) woreOff = true
            val ms = frame * 1000L / (60 * speed)
            // The Repel going on is sampled; from there, once a second.
            if (frame == 0 || frame % (60 * speed) == phase) refill.observe(snapshot, steps, prepare = { { _, _ ->
                if (steps in 1..RepelRefill.REFILL_AT) { steps += 100; refills++; ItemUseOutcome(ItemUseResult.USED) }
                else ItemUseOutcome(ItemUseResult.NOT_NOW)
            } }, read = { steps }) {}
            if (polled) refill.poll(ms, reader)
            session.serviceField(true, true)
            if (woreOff) break
        }
        return refills to woreOff
    }

    @Test fun surfingInFastForwardNeverOutrunsTheRefill() {
        // The samples alone lose it at 4x for some of a second's phases: the bug.
        assertTrue((0 until 240 step 10).any { surf(4, it, polled = false).second })
        for (speed in listOf(1, 2, 4, 8, 16)) for (phase in 0 until 60 * speed step 7 * speed) {
            val (refills, woreOff) = surf(speed, phase, polled = true)
            assertFalse(woreOff, "wore off at ${speed}x, phase $phase")
            assertTrue(refills > 0 || speed == 1, "no refill at ${speed}x")
        }
    }

    @Test fun pollStopsWithTheSwitchAndAReset() {
        val calls = object : GameCalls {
            override fun call(fn: Long, a0: Int, a1: Int, a2: Int, a3: Int) = 0L
            override fun read(addr: Long, len: Int) = ByteArray(len)
            override fun write(addr: Long, bytes: ByteArray) = false
        }
        val reader = object : MemoryReader { override fun readCoreMemory(address: Long, length: Int) = ByteArray(length) }
        val session = GameSession(calls, { true }) { _, error -> throw error }
        val refill = GameAutoRefill(Prefs(PrefsCompanionSettingsTest.Store()), session)
        val snapshot = SnapshotView(connected = true, items = listOf(ItemView(86, "Repel", 9, null)))
        var tries = 0
        fun ready(snap: SnapshotView = snapshot) = refill.observe(snap, 50, prepare = { { _, _ -> tries++; ItemUseOutcome(ItemUseResult.USED) } }, read = { 9 }) {}
        fun poll(ms: Long) { refill.poll(ms, reader); session.serviceField(true, true) }
        refill.set(true)
        ready(); refill.set(false); poll(0)
        refill.set(true); ready(); refill.reset(); poll(100)
        ready(snapshot.copy(inBattle = true)); poll(200)
        ready(snapshot.copy(items = emptyList())); poll(300)
        assertEquals(0, tries)
        ready(); poll(400)
        assertEquals(1, tries)
        poll(500) // the same count: a sample tries again, not every poll
        assertEquals(1, tries)
    }
}
