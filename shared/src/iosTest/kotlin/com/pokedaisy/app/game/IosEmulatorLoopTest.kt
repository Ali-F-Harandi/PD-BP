@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.pokedaisy.app.game

import com.pokedaisy.app.GbaControls
import com.pokedaisy.app.companion.data.CoreKey
import com.pokedaisy.app.companion.data.KeyCodes
import kotlinx.atomicfu.atomic
import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import platform.Foundation.NSCondition
import platform.Foundation.NSDate
import platform.Foundation.NSThread
import platform.Foundation.dateWithTimeIntervalSinceNow
import platform.GameController.*
import platform.Metal.MTLTextureDescriptor
import platform.Metal.MTLPixelFormatRGBA8Unorm
import platform.Metal.MTLStorageModeShared
import platform.Metal.MTLTextureUsageShaderRead
import platform.QuartzCore.CACurrentMediaTime
import kotlin.test.*

class IosEmulatorLoopTest {
    @Test fun singleDedicatedBackgroundThreadOwnsLifecycleTicksPostsAndTransactions() {
        val lock = SynchronizedObject()
        val observedThreads = mutableSetOf<NSThread>()
        var sawMain = false
        val events = mutableListOf<String>()

        fun mark(tag: String) {
            synchronized(lock) {
                observedThreads += NSThread.currentThread
                if (NSThread.isMainThread) sawMain = true
                events += tag
            }
        }

        val loop = IosEmulatorLoop(
            name = "test-emu-thread",
            acquireCoreLock = false,
            onStart = { mark("start"); true },
            onTick = { _, _ -> mark("tick") },
            onResumed = { mark("resumed") },
            onStop = { mark("stop") },
        )

        assertTrue(loop.start())
        assertTrue(loop.awaitStarted())
        assertTrue(loop.isRunning)
        assertTrue(loop.isReady)
        assertFalse(loop.isEmuThread)

        assertTrue(loop.post { mark("post") })
        val seq1 = loop.signalVsync(CACurrentMediaTime())
        assertTrue(loop.awaitVsync(seq1))

        val txResult = loop.runSync {
            mark("tx")
            assertTrue(loop.isEmuThread)
            // Re-entrant runSync on the emulator thread runs inline without deadlocking.
            assertEquals(42, loop.runSync { mark("reentrant"); 42 })
            "ok"
        }
        assertEquals("ok", txResult)

        // Nested park holds keep ticks blocked while still servicing synchronous transactions.
        assertTrue(loop.park())
        assertTrue(loop.park())
        loop.signalVsync(CACurrentMediaTime())
        assertEquals("paused-tx", loop.runSync { mark("paused-tx"); "paused-tx" })
        loop.unpark()
        // Still parked from the first hold.
        assertEquals("still-parked", loop.runSync { mark("still-parked"); "still-parked" })
        loop.unpark()

        val seq2 = loop.signalVsync(CACurrentMediaTime())
        assertTrue(loop.awaitVsync(seq2))
        assertTrue(loop.stopAndJoin())
        assertFalse(loop.isRunning)
        assertNull(loop.runSync { "after-stop" })

        assertFalse(sawMain, "Emulator loop callback ran on main thread")
        assertEquals(1, synchronized(lock) { observedThreads.size })
        val log = synchronized(lock) { events.toList() }
        assertEquals("start", log.first())
        assertEquals("stop", log.last())
        assertTrue("post" in log && "tx" in log && "reentrant" in log && "paused-tx" in log && "resumed" in log)
    }

    @Test fun syncTransactionPreemptsFastForwardBatchViaShouldYield() {
        val batchEntered = atomic(false)
        val batchYielded = atomic(false)
        val loop = IosEmulatorLoop(
            name = "test-emu-yield",
            acquireCoreLock = false,
            onStart = { true },
            onTick = { _, shouldYield ->
                batchEntered.value = true
                val limit = CACurrentMediaTime() + 2.0
                while (!shouldYield() && CACurrentMediaTime() < limit) {
                    NSThread.sleepForTimeInterval(0.001)
                }
                batchYielded.value = shouldYield()
            },
        )
        try {
            assertTrue(loop.start())
            assertTrue(loop.awaitStarted())
            loop.signalVsync(CACurrentMediaTime())
            val waitUntil = CACurrentMediaTime() + 2.0
            while (!batchEntered.value && CACurrentMediaTime() < waitUntil) {
                NSThread.sleepForTimeInterval(0.001)
            }
            assertTrue(batchEntered.value)
            assertEquals("preempted", loop.runSync(2_000L) { "preempted" })
            assertTrue(batchYielded.value)
        } finally {
            assertTrue(loop.stopAndJoin())
        }
    }

    @Test fun postedJobsRunWhileTicksOutlastTheRefresh() {
        // Each tick takes longer than a refresh, so another vsync is always pending: posted jobs must still run.
        val ticking = atomic(true)
        val ticks = atomic(0)
        val posted = atomic(0)
        lateinit var loop: IosEmulatorLoop
        loop = IosEmulatorLoop(
            name = "test-emu-starve",
            acquireCoreLock = false,
            onStart = { true },
            onTick = { _, _ ->
                ticks.incrementAndGet()
                NSThread.sleepForTimeInterval(0.004)
            },
        )
        try {
            assertTrue(loop.start())
            assertTrue(loop.awaitStarted())
            val vsyncs = NSThread(block = {
                while (ticking.value) {
                    loop.signalVsync(CACurrentMediaTime())
                    NSThread.sleepForTimeInterval(0.001)
                }
            })
            vsyncs.start()
            val waitTicks = CACurrentMediaTime() + 2.0
            while (ticks.value < 3 && CACurrentMediaTime() < waitTicks) NSThread.sleepForTimeInterval(0.001)
            repeat(5) { assertTrue(loop.post { posted.incrementAndGet() }) }
            val waitJobs = CACurrentMediaTime() + 2.0
            while (posted.value < 5 && CACurrentMediaTime() < waitJobs) NSThread.sleepForTimeInterval(0.001)
            assertEquals(5, posted.value, "posted jobs starved behind back-to-back vsync ticks")
        } finally {
            ticking.value = false
            assertTrue(loop.stopAndJoin())
        }
    }

    @Test fun failedStartupStopsCleanlyAndRejectsTransactions() {
        val failed = atomic(false)
        val loop = IosEmulatorLoop(
            name = "test-emu-fail",
            acquireCoreLock = false,
            onStart = { false },
            onStartFailed = { failed.value = true },
            onTick = { _, _ -> error("tick should never run after failed start") },
            onStop = { error("onStop should not run when onStart failed") },
        )
        assertTrue(loop.start())
        assertFalse(loop.awaitStarted())
        assertTrue(loop.stopAndJoin())
        assertTrue(failed.value)
        assertFalse(loop.isRunning)
        assertNull(loop.runSync { true })
    }

    @Test fun parkTimeoutRollsBackHoldSoLoopKeepsRunning() {
        val tickEntered = atomic(false)
        val allowFinish = atomic(false)
        val tickCount = atomic(0)
        val loop = IosEmulatorLoop(
            name = "test-emu-park-timeout",
            acquireCoreLock = false,
            onStart = { true },
            onTick = { _, _ ->
                if (tickCount.incrementAndGet() == 1) {
                    tickEntered.value = true
                    val limit = CACurrentMediaTime() + 2.0
                    while (!allowFinish.value && CACurrentMediaTime() < limit) {
                        NSThread.sleepForTimeInterval(0.002)
                    }
                }
            },
        )
        try {
            assertTrue(loop.start())
            assertTrue(loop.awaitStarted())
            val seq1 = loop.signalVsync(CACurrentMediaTime())
            val waitUntil = CACurrentMediaTime() + 2.0
            while (!tickEntered.value && CACurrentMediaTime() < waitUntil) {
                NSThread.sleepForTimeInterval(0.001)
            }
            assertTrue(tickEntered.value)

            // Park times out while the first tick ignores shouldYield; hold must be rolled back.
            assertFalse(loop.park(timeoutMs = 30L))
            allowFinish.value = true
            assertTrue(loop.awaitVsync(seq1))

            // Because the timed-out park rolled back parkCount, subsequent vsyncs still advance.
            val seq2 = loop.signalVsync(CACurrentMediaTime())
            assertTrue(loop.awaitVsync(seq2))
            assertEquals(2, tickCount.value)
        } finally {
            allowFinish.value = true
            assertTrue(loop.stopAndJoin())
        }
    }

    @Test fun runSyncCancelsTimedOutQueuedTransactionWithoutRunningIt() {
        val tickEntered = atomic(false)
        val allowFinish = atomic(false)
        val timedOutTxRan = atomic(false)
        val loop = IosEmulatorLoop(
            name = "test-emu-tx-queued-timeout",
            acquireCoreLock = false,
            onStart = { true },
            onTick = { _, _ ->
                tickEntered.value = true
                val limit = CACurrentMediaTime() + 2.0
                while (!allowFinish.value && CACurrentMediaTime() < limit) {
                    NSThread.sleepForTimeInterval(0.002)
                }
            },
        )
        try {
            assertTrue(loop.start())
            assertTrue(loop.awaitStarted())
            val seq1 = loop.signalVsync(CACurrentMediaTime())
            val waitUntil = CACurrentMediaTime() + 2.0
            while (!tickEntered.value && CACurrentMediaTime() < waitUntil) {
                NSThread.sleepForTimeInterval(0.001)
            }
            assertTrue(tickEntered.value)

            // Queued transaction times out before the emu thread can pop it: cancelled and never runs.
            assertNull(loop.runSync(timeoutMs = 30L) {
                timedOutTxRan.value = true
                "late"
            })
            allowFinish.value = true
            assertTrue(loop.awaitVsync(seq1))
            assertEquals("after", loop.runSync { "after" })
            assertFalse(timedOutTxRan.value)
        } finally {
            allowFinish.value = true
            assertTrue(loop.stopAndJoin())
        }
    }

    @Test fun runSyncWaitsForStartedTransactionEvenAfterTimeout() {
        val gate = NSCondition()
        val fakeClock = atomic(100.0)
        var txStarted = false
        var allowFinish = false
        var callerDone = false
        var callerResult: String? = null
        val loop = IosEmulatorLoop(
            name = "test-emu-tx-started-wait",
            acquireCoreLock = false,
            onStart = { true },
            onTick = { _, _ -> },
            nowSeconds = { fakeClock.value },
        )
        try {
            assertTrue(loop.start())
            assertTrue(loop.awaitStarted())

            // With fakeClock frozen at 100.0 and timeoutMs = 20 (deadline = 100.02), left stays 0.02 > 0
            // until we advance fakeClock, so the emu thread is guaranteed to claim the tx before deadline
            // regardless of host scheduling jitter.
            val caller = NSThread(block = {
                val res = loop.runSync(timeoutMs = 20L) {
                    gate.lock()
                    try {
                        txStarted = true
                        gate.broadcast()
                        while (!allowFinish) gate.wait()
                    } finally {
                        gate.unlock()
                    }
                    "completed"
                }
                gate.lock()
                try {
                    callerResult = res
                    callerDone = true
                    gate.broadcast()
                } finally {
                    gate.unlock()
                }
            })
            caller.start()

            // Deterministically wait until the emu thread has transitioned tx to RUNNING.
            val startLimit = CACurrentMediaTime() + 2.0
            gate.lock()
            try {
                while (!txStarted && CACurrentMediaTime() < startLimit) {
                    gate.waitUntilDate(NSDate.dateWithTimeIntervalSinceNow(0.01))
                }
                assertTrue(txStarted, "Transaction did not start on emu thread")
            } finally {
                gate.unlock()
            }

            // Wait until the caller has entered the RUNNING wait loop, then advance the clock far past
            // the 100.02 deadline and wake loop.condition via unpark() until runningTxWaitPasses advances
            // past expiry (proving the caller woke past expiry and remained waiting).
            val waitLimit = CACurrentMediaTime() + 2.0
            while (loop.runningTxWaitPasses == 0 && CACurrentMediaTime() < waitLimit) {
                loop.unpark()
                NSThread.sleepForTimeInterval(0.001)
            }
            assertTrue(loop.runningTxWaitPasses > 0, "Caller did not enter RUNNING wait loop")

            val beforeExpiryPasses = loop.runningTxWaitPasses
            fakeClock.value = 200.0
            while (loop.runningTxWaitPasses == beforeExpiryPasses && CACurrentMediaTime() < waitLimit) {
                loop.unpark()
                NSThread.sleepForTimeInterval(0.001)
            }
            assertTrue(loop.runningTxWaitPasses > beforeExpiryPasses, "Caller did not wake past expiry while tx was RUNNING")

            gate.lock()
            try {
                assertFalse(callerDone, "runSync returned early while started transaction was still running")
                allowFinish = true
                gate.broadcast()
                val doneLimit = CACurrentMediaTime() + 2.0
                while (!callerDone && CACurrentMediaTime() < doneLimit) {
                    gate.waitUntilDate(NSDate.dateWithTimeIntervalSinceNow(0.01))
                }
                assertTrue(callerDone)
                assertEquals("completed", callerResult)
            } finally {
                gate.unlock()
            }
        } finally {
            gate.lock()
            allowFinish = true
            gate.broadcast()
            gate.unlock()
            assertTrue(loop.stopAndJoin())
        }
    }

    @Test fun expiredQueuedTransactionIsCancelledByEmuThreadBeforeRunning() {
        val gate = NSCondition()
        val callerClock = atomic(100.0)
        val workerClock = atomic(100.0)
        var tickEntered = false
        var allowTickFinish = false
        var txRan = false
        var callerDone = false
        var callerResult: String? = "unset"
        lateinit var loop: IosEmulatorLoop
        loop = IosEmulatorLoop(
            name = "test-emu-tx-deadline-cancel",
            acquireCoreLock = false,
            onStart = { true },
            onTick = { _, _ ->
                gate.lock()
                try {
                    tickEntered = true
                    gate.broadcast()
                    while (!allowTickFinish) gate.wait()
                } finally {
                    gate.unlock()
                }
            },
            nowSeconds = { if (loop.isEmuThread) workerClock.value else callerClock.value },
        )
        try {
            assertTrue(loop.start())
            assertTrue(loop.awaitStarted())
            val seq1 = loop.signalVsync(100.0)
            val tickLimit = CACurrentMediaTime() + 2.0
            gate.lock()
            try {
                while (!tickEntered && CACurrentMediaTime() < tickLimit) {
                    gate.waitUntilDate(NSDate.dateWithTimeIntervalSinceNow(0.01))
                }
                assertTrue(tickEntered)
            } finally {
                gate.unlock()
            }

            // Queue a transaction whose deadline is 105.0 while the emu thread is held inside onTick.
            // callerClock stays frozen at 100.0 for the entire test so the caller can NEVER cancel on its own.
            val caller = NSThread(block = {
                val res = loop.runSync(timeoutMs = 5_000L) {
                    txRan = true
                    "should-not-run"
                }
                gate.lock()
                try {
                    callerResult = res
                    callerDone = true
                    gate.broadcast()
                } finally {
                    gate.unlock()
                }
            })
            caller.start()

            // Wait until the transaction is definitely queued (shouldYield flips true).
            val yieldLimit = CACurrentMediaTime() + 2.0
            while (!loop.shouldYield() && CACurrentMediaTime() < yieldLimit) {
                NSThread.sleepForTimeInterval(0.001)
            }
            assertTrue(loop.shouldYield())

            // Advance ONLY workerClock past 105.0 BEFORE releasing onTick; only the emu thread can cancel it.
            workerClock.value = 200.0
            gate.lock()
            try {
                allowTickFinish = true
                gate.broadcast()
                val doneLimit = CACurrentMediaTime() + 2.0
                while (!callerDone && CACurrentMediaTime() < doneLimit) {
                    gate.waitUntilDate(NSDate.dateWithTimeIntervalSinceNow(0.01))
                }
                assertTrue(callerDone)
                assertNull(callerResult)
            } finally {
                gate.unlock()
            }
            assertTrue(loop.awaitVsync(seq1))
            assertFalse(txRan, "Expired queued transaction must not execute past its deadline")
        } finally {
            gate.lock()
            allowTickFinish = true
            gate.broadcast()
            gate.unlock()
            assertTrue(loop.stopAndJoin())
        }
    }

    @Test fun stopAndJoinDuringStartupTransitionsToStoppingAndFailsFast() {
        val gate = NSCondition()
        var startEntered = false
        var allowStartFinish = false
        var onStopRan = false
        val loop = IosEmulatorLoop(
            name = "test-emu-stop-starting",
            acquireCoreLock = false,
            onStart = {
                gate.lock()
                try {
                    startEntered = true
                    gate.broadcast()
                    while (!allowStartFinish) gate.wait()
                } finally {
                    gate.unlock()
                }
                true
            },
            onTick = { _, _ -> error("tick must not run when stopped during startup") },
            onStop = { onStopRan = true },
        )
        try {
            assertTrue(loop.start())
            val waitStart = CACurrentMediaTime() + 2.0
            gate.lock()
            try {
                while (!startEntered && CACurrentMediaTime() < waitStart) {
                    gate.waitUntilDate(NSDate.dateWithTimeIntervalSinceNow(0.01))
                }
                assertTrue(startEntered)
            } finally {
                gate.unlock()
            }

            // stopAndJoin times out while onStart is blocked, but transitions STARTING -> STOPPING immediately.
            assertFalse(loop.stopAndJoin(timeoutMs = 20L))
            assertFalse(loop.isRunning)
            assertFalse(loop.post { })
            assertNull(loop.runSync(timeoutMs = 50L) { "should-fail-fast" })

            gate.lock()
            allowStartFinish = true
            gate.broadcast()
            gate.unlock()

            assertTrue(loop.stopAndJoin(2_000L))
            assertTrue(onStopRan)
        } finally {
            gate.lock()
            allowStartFinish = true
            gate.broadcast()
            gate.unlock()
            loop.stopAndJoin(2_000L)
        }
    }

    @Test fun frameBufferStagesIndependentCpuCopiesAndLatestLogicalTexelMetadataWithoutMetal() {
        val staging = IosFrameBuffer()
        assertFalse(staging.hasPendingFrame)
        assertFalse(staging.consumeCpu { _, _, _, _, _, _ -> error("no frame published yet") })

        val first = ByteArray(2 * 2 * 4) { 11 }
        val second = ByteArray(4 * 4 * 4) { i -> (i % 251).toByte() }
        val expectedSecond = second.copyOf()
        val win = com.pokedaisy.app.WideCamera.Window(1, 2, 2, 2, -0.5f, -1.0f, 3f)

        first.usePinned { assertTrue(staging.publishCpuFrame(it.addressOf(0), 2, 2)) }
        second.usePinned {
            assertTrue(staging.publishCpuFrame(it.addressOf(0), logicalW = 2, logicalH = 2, texelW = 4, texelH = 4, window = win))
        }
        // Mutating caller memory after publish must never corrupt the staged copy.
        second.fill(0)
        assertEquals(2L, staging.publishedFrames)
        assertTrue(staging.hasPendingFrame)

        var presented = false
        assertTrue(staging.consumeCpu { pixels, logicalW, logicalH, texelW, texelH, window ->
            presented = true
            assertEquals(2, logicalW)
            assertEquals(2, logicalH)
            assertEquals(4, texelW)
            assertEquals(4, texelH)
            assertEquals(win, window)
            assertContentEquals(expectedSecond, pixels.copyOf(texelW * texelH * 4))
            true
        })
        assertTrue(presented)
        assertFalse(staging.hasPendingFrame)
        assertFalse(staging.consumeCpu { _, _, _, _, _, _ -> error("already consumed") })

        // Reject invalid dimensions without flipping dirty.
        first.usePinned { assertFalse(staging.publishCpuFrame(it.addressOf(0), 0, 2)) }
        assertFalse(staging.hasPendingFrame)

        staging.clearReady()
        staging.clearPresented()
    }

    @Test fun frameBufferStagesCpuCopiesAndExternalHiResTexturesSafely() {
        val renderer = GameRenderer.create() ?: return
        val staging = IosFrameBuffer()
        assertFalse(staging.hasPendingFrame)
        assertFalse(staging.presentInto(renderer))

        // First CPU frame is overwritten before presentation; only the newest frame uploads.
        val first = ByteArray(2 * 2 * 4) { 10 }
        val second = ByteArray(2 * 2 * 4) { 77 }
        first.usePinned { assertTrue(staging.publishCpuFrame(it.addressOf(0), 2, 2)) }
        second.usePinned { assertTrue(staging.publishCpuFrame(it.addressOf(0), 2, 2)) }
        // Mutating caller memory after publish must not corrupt the staged copy.
        second.fill(0)
        assertEquals(2L, staging.publishedFrames)
        assertTrue(staging.hasPendingFrame)
        assertTrue(staging.presentInto(renderer))
        assertFalse(staging.hasPendingFrame)
        assertEquals(2, renderer.logicalWidth)
        assertEquals(2, renderer.texelWidth)
        assertFalse(renderer.isHiRes)

        // External 2x hi-res texture swaps handle with independent logical vs. texel sizes.
        val desc = MTLTextureDescriptor.texture2DDescriptorWithPixelFormat(MTLPixelFormatRGBA8Unorm, 8u, 8u, false)
        desc.usage = MTLTextureUsageShaderRead
        desc.storageMode = MTLStorageModeShared
        val ext = assertNotNull(renderer.device.newTextureWithDescriptor(desc))
        assertTrue(staging.publishExternalTexture(ext, logicalW = 2, logicalH = 2, texelW = 4, texelH = 4))
        assertTrue(staging.presentInto(renderer))
        assertEquals(2, renderer.logicalWidth)
        assertEquals(2, renderer.logicalHeight)
        assertEquals(4, renderer.texelWidth)
        assertEquals(4, renderer.texelHeight)
        assertTrue(renderer.isHiRes)

        staging.clearReady()
        staging.clearPresented()
        renderer.clearFrame()
        assertEquals(0, renderer.logicalWidth)
        assertEquals(0, renderer.texelWidth)
    }

    @Test fun gameInputPublishesImmutableManualSnapshotsAndIsolatesClearTouchAndPress() {
        val pad = assertNotNull(GCController.controllerWithExtendedGamepad().extendedGamepad)
        val input = GameInput({ listOf(pad) }, { GbaControls.KeyMaps(mapOf(KeyCodes.BUTTON_A to CoreKey.A), emptyMap()) })
        pad.buttonA.setValue(1f)
        pad.rightThumbstick.setValueForXAxis(0.6f, yAxis = -0.4f)
        input.touchKeys = CoreKey.B
        input.poll()

        val snap = input.snapshot()
        assertEquals(CoreKey.A or CoreKey.B, snap.mask)
        assertEquals(0.6f, snap.cameraX)
        assertEquals(0.4f, snap.cameraY)

        // Mutating touchKeys without poll does not alter the already-published snapshot until poll/clearTouch.
        input.touchKeys = 0
        assertEquals(CoreKey.A or CoreKey.B, input.snapshot().mask)

        // clearTouch immediately clears touch in the published snapshot while preserving hardware state.
        input.clearTouch()
        assertEquals(CoreKey.A, input.snapshot().mask)

        // Synthetic press channel is independent from the manual snapshot.
        input.setPress(CoreKey.SELECT)
        assertEquals(CoreKey.A or CoreKey.SELECT, input.keys())
        input.setPress(0)
        assertEquals(CoreKey.A, input.keys())
    }
}
