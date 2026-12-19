package com.pokedaisy.app.companion

import com.pokedaisy.app.companion.data.*
import kotlin.coroutines.CoroutineContext
import kotlin.test.*
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Runnable

class GameSamplerTest {
    private class Queue : CoroutineDispatcher() {
        private val tasks = ArrayDeque<Runnable>()
        override fun dispatch(context: CoroutineContext, block: Runnable) { tasks.addLast(block) }
        fun next() = tasks.removeFirst().run()
        fun drain() { while (tasks.isNotEmpty()) next() }
        /** What GameSession.close does to posted jobs when the core stops. */
        fun drop() = tasks.clear()
        val size get() = tasks.size
    }

    @Test fun aSampleLostWithTheGameQueueDoesNotStopSamplingAfterTheCoreRestarts() {
        // Dropped at each of its two hops through the game queue: the dispatch onto it and the delivery back.
        for (lostDelivery in listOf(false, true)) {
            val worker = Queue(); val game = Queue(); var delivered = 0
            val sampler = GameSampler(prepare = { { SnapshotView(connected = true) } }, current = { true },
                game = game, after = { delivered++ }, worker = worker)
            try {
                sampler.requestOnGame()
                if (lostDelivery) { game.next(); worker.next() }
                game.drop()   // HOME: the core stops, its queue goes
                // Before the fix nothing came of these: the lost read was waited for.
                sampler.requestOnGame(); game.drain(); worker.drain(); game.drain()
                assertEquals(0, delivered)
                sampler.restart()   // the core starts again
                sampler.requestOnGame(); game.next(); worker.next(); game.next()
                assertEquals(1, delivered)
                sampler.requestOnGame(); game.next(); worker.next(); game.next()
                assertEquals(2, delivered)
            } finally { sampler.close(); game.drain(); worker.drain() }
        }
    }

    @Test fun aReadFromBeforeARestartFinishingLateNeitherEndsNorRepeatsTheNewOne() {
        val worker = Queue(); val game = Queue(); var captures = 0; var delivered = 0
        val sampler = GameSampler(prepare = { captures++; { SnapshotView(connected = true) } }, current = { true },
            game = game, after = { delivered++ }, worker = worker)
        try {
            sampler.request()            // the old read: decode still on the worker
            sampler.restart()
            sampler.request()            // the new read
            assertEquals(2, captures)
            worker.next(); game.next()   // the old one lands: delivered, but the new one is still reading
            sampler.request()            // coalesced into the new read's follow-up
            assertEquals(2, captures)
            worker.next(); game.next()   // the new one lands and runs its one follow-up
            assertEquals(3, captures)
            worker.drain(); game.drain()
            assertEquals(3, delivered)
        } finally { sampler.close(); game.drain(); worker.drain() }
    }

    @Test fun aBurstUsesOneRamImageUntilDecodeEndsThenOneFollowUp() {
        val worker = Queue(); val game = Queue()
        var captures = 0; var decodes = 0; var onGameThread = true
        val received = mutableListOf<String>()
        val sampler = GameSampler(prepare = {
            assertTrue(onGameThread); val id = ++captures;
            { assertFalse(onGameThread); decodes++; SnapshotView(connected = true, error = "$id") }
        }, current = { assertTrue(onGameThread); true }, game = game,
            after = { assertTrue(onGameThread); received += it.error.orEmpty() }, worker = worker)
        try {
            repeat(500) { sampler.request() }
            assertEquals(1, captures); assertEquals(0, decodes)
            onGameThread = false; worker.next(); onGameThread = true
            assertTrue(received.isEmpty()); game.next()
            assertEquals(listOf("1"), received); assertEquals(2, captures)
            onGameThread = false; worker.next(); onGameThread = true; game.next()
            assertEquals(listOf("1", "2"), received); assertEquals(2, captures)
        } finally { sampler.close(); game.drain(); worker.drain() }
    }

    @Test fun closingBeforeWorkerOrDeliveryDiscardsTheOldGame() {
        for (decodeFirst in listOf(false, true)) {
            val worker = Queue(); val game = Queue(); var decoded = 0; var delivered = 0
            val sampler = GameSampler(prepare = { { decoded++; SnapshotView(connected = true) } }, current = { true },
                game = game, after = { delivered++ }, worker = worker)
            sampler.request()
            if (decodeFirst) worker.next()
            sampler.close(); worker.drain(); game.drain()
            assertEquals(if (decodeFirst) 1 else 0, decoded); assertEquals(0, delivered)
        }
    }

    @Test fun synchronousReadsStayOnTheCallerAndFailedCaptureCanRecover() {
        val worker = Queue(); val game = Queue(); var capture = false; var delivered = 0
        val sampler = GameSampler(prepare = { if (!capture) null else { { SnapshotView(connected = true) } } },
            current = { true }, game = game, after = { delivered++ }, asynchronous = false, worker = worker)
        try {
            sampler.request(); assertEquals(0, delivered)
            capture = true; sampler.request(); assertEquals(1, delivered)
        } finally { sampler.close(); worker.drain(); game.drain() }
    }

    @Test fun requestOnGameHopsSynchronousReadsOntoTheGameDispatcher() {
        val worker = Queue(); val game = Queue(); var delivered = 0
        val sampler = GameSampler(prepare = { { SnapshotView(connected = true) } },
            current = { true }, game = game, after = { delivered++ }, asynchronous = false, worker = worker)
        try {
            sampler.requestOnGame()
            assertEquals(0, delivered)
            game.next()
            assertEquals(1, delivered)
        } finally { sampler.close(); worker.drain(); game.drain() }
    }

    @Test fun aQueuedImageIsRejectedAfterTelemetryResetBeforeItReadsAnything() {
        val telemetry = TelemetryStore(); var reads = 0
        val oldImage = object : MemoryReader {
            override fun readCoreMemory(addr: Long, size: Int): ByteArray { reads++; error("old RAM reached the new decoder") }
        }
        val work = telemetry.deferredRefresh(oldImage)
        telemetry.reset()
        assertNull(work()); assertEquals(0, reads); assertEquals(0L, telemetry.samplesTaken)
        assertFalse(telemetry.snapshot.value.connected)
    }

    @Test fun separateCaptureAndDeliverDispatchersKeepRamCaptureOnEmuAndUiDeliveryOnMain() {
        // Asynchronous path (GBA/NDS): capture on emu, decode on worker, deliver on main, follow-up back on emu.
        run {
            val emu = Queue(); val worker = Queue(); val main = Queue()
            var stage = "idle"
            var captures = 0; var decodes = 0
            val delivered = mutableListOf<String>()
            val sampler = GameSampler(
                prepare = {
                    assertEquals("emu", stage)
                    val id = ++captures
                    { assertEquals("worker", stage); decodes++; SnapshotView(connected = true, error = "gba-$id") }
                },
                current = { true },
                game = emu,
                after = { assertEquals("main", stage); delivered += it.error.orEmpty() },
                asynchronous = true,
                worker = worker,
                deliver = main,
            )
            try {
                // Burst of requests coalesces to one emu capture until decode finishes.
                repeat(5) { sampler.requestOnGame() }
                stage = "emu"; emu.next()
                assertEquals(1, captures); assertEquals(0, decodes)
                // Second request while decoding sets follow-up flag on emu.
                sampler.requestOnGame()
                stage = "emu"; emu.next()
                assertEquals(1, captures)
                // Decode on worker, then verify a request arriving before main delivery still coalesces
                // (no overlapping second capture/decode can race ahead of main delivery).
                stage = "worker"; worker.next()
                assertEquals(1, decodes); assertTrue(delivered.isEmpty())
                sampler.requestOnGame()
                stage = "emu"; emu.next()
                assertEquals(1, captures, "Second capture must wait until main delivery finishes")
                stage = "main"; main.next()
                assertEquals(listOf("gba-1"), delivered)
                // Follow-up capture was dispatched back onto emu (NOT executed on main).
                assertEquals(1, captures)
                stage = "emu"; emu.next()
                assertEquals(2, captures)
                stage = "worker"; worker.next()
                stage = "main"; main.next()
                assertEquals(listOf("gba-1", "gba-2"), delivered)
            } finally { sampler.close(); emu.drain(); worker.drain(); main.drain() }
        }

        // Synchronous path (Game Boy): capture + decode on emu, deliver on main.
        run {
            val emu = Queue(); val worker = Queue(); val main = Queue()
            var stage = "idle"
            var captures = 0
            val delivered = mutableListOf<String>()
            val sampler = GameSampler(
                prepare = {
                    assertEquals("emu", stage)
                    val id = ++captures
                    { assertEquals("emu", stage); SnapshotView(connected = true, error = "gb-$id") }
                },
                current = { true },
                game = emu,
                after = { assertEquals("main", stage); delivered += it.error.orEmpty() },
                asynchronous = false,
                worker = worker,
                deliver = main,
            )
            try {
                sampler.requestOnGame()
                assertEquals(0, captures); assertTrue(delivered.isEmpty())
                stage = "emu"; emu.next()
                assertEquals(1, captures); assertTrue(delivered.isEmpty())
                // Coalesced request while main delivery is still pending does not overlap.
                sampler.requestOnGame()
                stage = "emu"; emu.next()
                assertEquals(1, captures)
                stage = "main"; main.next()
                assertEquals(listOf("gb-1"), delivered)
                // Follow-up runs on emu, then delivers on main.
                stage = "emu"; emu.next()
                assertEquals(2, captures)
                stage = "main"; main.next()
                assertEquals(listOf("gb-1", "gb-2"), delivered)
            } finally { sampler.close(); emu.drain(); worker.drain(); main.drain() }
        }
    }

    @Test fun telemetryDeferredRefreshDropsOlderCaptureAfterNewerPublishes() {
        val telemetry = TelemetryStore()
        var olderReads = 0
        val olderReader = object : MemoryReader {
            override fun readCoreMemory(addr: Long, size: Int): ByteArray { olderReads++; return ByteArray(0) }
        }
        val newerReader = object : MemoryReader {
            override fun readCoreMemory(addr: Long, size: Int): ByteArray = ByteArray(0)
        }
        val olderWork = telemetry.deferredRefresh(olderReader)
        val newerWork = telemetry.deferredRefresh(newerReader)

        val newerSnap = assertNotNull(newerWork())
        val takenAfterNewer = telemetry.samplesTaken
        assertEquals(newerSnap, telemetry.snapshot.value)

        // Older capture overtaken by newer publication must be dropped before reading RAM.
        assertNull(olderWork())
        assertEquals(0, olderReads)
        assertEquals(takenAfterNewer, telemetry.samplesTaken)
        assertEquals(newerSnap, telemetry.snapshot.value)
    }

    @Test fun aSampleWhoseOnlyChangeIsTheFrameCounterStillReachesTheCompanion() {
        // STATES re-lists its thumbnails and Mystery Dungeon's PLAY TIME ticks on it; only LIGHT COMPANION drops it.
        val mode = LightCompanion.mode
        LightCompanion.mode = LightCompanionMode.OFF
        try {
            val telemetry = TelemetryStore()
            val empty = object : MemoryReader {
                override fun readCoreMemory(addr: Long, size: Int): ByteArray = ByteArray(0)
            }
            fun publish(frames: Long) {
                val decoded = assertNotNull(telemetry.deferredDecode(empty)())
                telemetry.commit(TelemetryStore.PendingRefresh(decoded.gen, decoded.seq,
                    SnapshotView(connected = true, frameCounter = frames)))
            }
            publish(60)
            assertEquals(60L, telemetry.snapshot.value.frameCounter)
            publish(120)
            assertEquals(120L, telemetry.snapshot.value.frameCounter)
        } finally { LightCompanion.mode = mode }
    }

    @Test fun forCapturePublishesToTelemetryStoreOnlyOnDeliverAndDropsStaleSampleAfterReset() {
        val telemetry = TelemetryStore()
        val emu = Queue(); val worker = Queue(); val main = Queue()
        val reader = object : MemoryReader {
            override fun readCoreMemory(addr: Long, size: Int): ByteArray = ByteArray(0)
        }
        val delivered = mutableListOf<SnapshotView>()
        val sampler = GameSampler.forCapture(
            telemetry = telemetry,
            capture = { reader },
            asynchronous = true,
            game = emu,
            current = { true },
            after = { snap ->
                assertEquals(snap, telemetry.snapshot.value)
                delivered += snap
            },
            deliver = main,
            worker = worker,
        )
        try {
            val initial = telemetry.snapshot.value
            // 1. Capture on emu + decode on worker must NOT publish to TelemetryStore yet.
            sampler.requestOnGame()
            emu.next()
            assertEquals(initial, telemetry.snapshot.value)
            worker.next()
            assertEquals(1L, telemetry.samplesTaken)
            assertEquals(initial, telemetry.snapshot.value, "Background decode must not publish _snapshot before Main delivery")
            assertTrue(delivered.isEmpty())

            // Delivery on Main validates generation, publishes _snapshot, and notifies after().
            main.next()
            assertEquals(1, delivered.size)
            assertEquals(delivered.single(), telemetry.snapshot.value)
            assertNotEquals(initial, telemetry.snapshot.value)

            // 2. A sample decoded right before telemetry.reset() (e.g. state load) must be dropped on Main.
            sampler.requestOnGame()
            emu.next()
            worker.next()
            assertEquals(2L, telemetry.samplesTaken)
            assertEquals(1, delivered.size)

            telemetry.reset()
            val afterReset = telemetry.snapshot.value
            main.next()
            assertEquals(afterReset, telemetry.snapshot.value, "Stale pre-reset decode must not overwrite reset() on Main")
            assertEquals(1, delivered.size)
        } finally {
            sampler.close(); emu.drain(); worker.drain(); main.drain()
        }
    }
}
