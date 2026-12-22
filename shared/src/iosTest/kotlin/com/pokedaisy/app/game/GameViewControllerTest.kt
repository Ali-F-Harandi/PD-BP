@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.pokedaisy.app.game

import com.pokedaisy.app.core.PkApiCore
import com.pokedaisy.app.game.GameSession.FrameWork
import kotlinx.atomicfu.atomic
import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.toKString
import kotlinx.cinterop.useContents
import kotlinx.cinterop.usePinned
import platform.CoreGraphics.CGRectMake
import platform.CoreGraphics.CGSizeMake
import platform.Foundation.NSCondition
import platform.Foundation.NSDate
import platform.Foundation.NSRunLoop
import platform.Foundation.NSThread
import platform.Foundation.dateWithTimeIntervalSinceNow
import platform.Foundation.runUntilDate
import platform.MetalKit.MTKView
import platform.QuartzCore.CACurrentMediaTime
import platform.QuartzCore.CAMetalLayer
import platform.posix.getenv
import platform.posix.unlink
import kotlin.test.*

class GameViewControllerTest {
    // These tests draw by hand through the view's delegate, so no display link may tick the game meanwhile.
    init { gameDisplayLinks = false }

    @Test fun nativeFramesResumeAfterHoldPauseAndRewindOnDedicatedEmuThread() {
        val dir = assertNotNull(getenv("PK_DIAGNOSTIC_DIR")?.toKString()).trimEnd('/')
        val path = "$dir/view-controller-resume.ss"
        val save = "$dir/view-controller-resume.sav"
        unlink(path)
        unlink(save)
        val controller = GameViewController("$dir/diagnostic.gb", save) { error("Diagnostic ROM failed to open") }
        val session = GameSession(PkApiCore, PkApiCore::callSafe) { _, e -> throw e }
        val lock = SynchronizedObject()
        val events = mutableListOf<String>()
        val passes = mutableListOf<FrameWork>()
        val threads = mutableSetOf<NSThread>()
        var sawMainThreadOnCore = false
        val runningFrames = atomic(0)
        val suspends = atomic(0)
        val held = atomic(true)
        var coreStartedThread: NSThread? = null
        var coreStoppedThread: NSThread? = null

        fun recordThread() {
            val current = NSThread.currentThread
            synchronized(lock) {
                threads += current
                if (NSThread.isMainThread) sawMainThreadOnCore = true
            }
        }
        fun addEvent(event: String) = synchronized(lock) { events += event }
        fun snapshotEvents() = synchronized(lock) { events.toList() }
        fun snapshotPasses() = synchronized(lock) { passes.toList() }

        controller.speed = 0.0
        controller.rewindEnabled = true
        controller.onCoreStarted = {
            recordThread()
            coreStartedThread = NSThread.currentThread
            // Re-entrant withState from the emulator thread must run inline without deadlocking.
            assertTrue(controller.withState {
                recordThread()
                true
            })
        }
        controller.beforeCoreStop = {
            recordThread()
            coreStoppedThread = NSThread.currentThread
        }
        controller.frameGate = { keys ->
            recordThread()
            keys.takeUnless { held.value }
        }
        controller.beforeFrame = { work ->
            recordThread()
            synchronized(lock) { passes += work }
            session.servicePending(work, gba = false, gbOnField = { true })
        }
        controller.afterFrame = {
            recordThread()
            runningFrames.incrementAndGet()
        }
        controller.onForeground = {
            assertTrue(NSThread.isMainThread)
            addEvent("foreground")
        }
        controller.beforeSuspend = {
            assertTrue(NSThread.isMainThread)
            assertFalse(controller.playingForward)
            suspends.incrementAndGet()
            controller.withState {
                recordThread()
                assertTrue(controller.isEmuThread)
                PkApiCore.saveState(path)
            }
        }

        try {
            controller.loadViewIfNeeded()
            assertTrue(controller.isRunning)
            assertTrue(controller.awaitStarted(), "Emulator thread did not finish startup")
            val view = controller.view as MTKView
            val delegate = assertNotNull(view.delegate)
            fun refreshAndWait() {
                assertTrue(NSThread.isMainThread)
                delegate.drawInMTKView(view)
                assertTrue(controller.awaitVsync(), "Emulator thread did not process vsync")
            }

            session.postForward { addEvent("forward patch") }
            session.post { addEvent("held callback") }
            session.requestField(false, delayFrames = 1) { _, _ -> addEvent("field job") }

            repeat(3) { refreshAndWait() }
            assertEquals(List(3) { FrameWork.HELD }, snapshotPasses())
            assertEquals(listOf("held callback"), snapshotEvents())
            assertEquals(0, runningFrames.value)

            assertTrue(controller.pause())
            assertFalse(controller.displayRunning)
            assertEquals(1, suspends.value)
            delegate.drawInMTKView(view)
            assertEquals(3, snapshotPasses().size)
            assertEquals(0, runningFrames.value)

            // Thumbnail capture while paused still runs safely on the emulator thread.
            val pausedThumb = controller.captureThumbnail()
            assertNotNull(pausedThumb)
            assertTrue(pausedThumb.isNotEmpty())

            held.value = false
            controller.speed = 1.0
            controller.resume()
            assertTrue(controller.displayRunning)
            refreshAndWait()
            assertEquals(FrameWork.ADVANCING, snapshotPasses().last())
            assertEquals(listOf("held callback", "foreground", "forward patch"), snapshotEvents())
            assertEquals(1, runningFrames.value)
            assertTrue(controller.stagedFrameCount >= 1L)

            controller.speed = 0.0
            refreshAndWait()
            assertEquals("field job", snapshotEvents().last())
            assertTrue(runningFrames.value > 1)

            // Synchronous state save/load transactions and runBetweenFrames while running execute on the emu thread.
            var saveRan = false
            var saveResult = false
            val saveTxOk = controller.withState {
                saveRan = true
                recordThread()
                assertTrue(controller.isEmuThread)
                PkApiCore.saveState(path).also { saveResult = it }
            }
            assertTrue(saveTxOk, "save withState failed: saveRan=$saveRan saveResult=$saveResult isRunning=${controller.isRunning}")
            refreshAndWait()
            var loadRan = false
            var loadResult = false
            val loadTxOk = controller.withState {
                loadRan = true
                recordThread()
                assertTrue(controller.isEmuThread)
                PkApiCore.loadState(path).also { loadResult = it }
            }
            assertTrue(loadTxOk, "load withState failed: loadRan=$loadRan loadResult=$loadResult isRunning=${controller.isRunning}")
            assertTrue(controller.runBetweenFrames(2_000L) {
                recordThread()
                assertTrue(controller.isEmuThread)
            })

            session.postForward { addEvent("after rewind") }
            session.post { addEvent("rewind callback") }
            assertTrue(controller.canRewind)
            controller.rewindHold.update(RewindHold.Source.TOUCH, true)
            controller.applyRewindHold()
            refreshAndWait()
            assertEquals(FrameWork.REWINDING, snapshotPasses().last())
            assertEquals("rewind callback", snapshotEvents().last())
            assertFalse(controller.playingForward)

            controller.rewindHold.update(RewindHold.Source.TOUCH, false)
            controller.applyRewindHold()
            refreshAndWait()
            assertTrue(controller.playingForward)
            assertEquals(FrameWork.ADVANCING, snapshotPasses().last())
            assertEquals("after rewind", snapshotEvents().last())

            controller.close()
            assertEquals(2, suspends.value)
            assertFalse(controller.isRunning)
            assertNull(PkApiCore.readBytes(0xC000, 1))
            val framesAtClose = runningFrames.value
            delegate.drawInMTKView(view)
            assertEquals(framesAtClose, runningFrames.value)

            // Every core lifecycle, frame, and state callback ran on the exact same dedicated non-main thread.
            assertFalse(sawMainThreadOnCore, "Core callback unexpectedly ran on the main thread")
            assertNotNull(coreStartedThread)
            assertEquals(coreStartedThread, coreStoppedThread)
            assertEquals(setOf(coreStartedThread), synchronized(lock) { threads.toSet() })
        } finally {
            controller.close()
            session.close()
            unlink(path)
            unlink(save)
        }
    }

    @Test fun postStartSetupFailureStopsNativeCoreWithoutLeaking() {
        val dir = assertNotNull(getenv("PK_DIAGNOSTIC_DIR")?.toKString()).trimEnd('/')
        val save = "$dir/view-controller-start-fail.sav"
        unlink(save)
        val failed = atomic(false)
        val beforeCoreStopRan = atomic(false)
        val beforeCoreStopOnEmu = atomic(false)
        val coreStillUpDuringBeforeStop = atomic(false)
        val controller = GameViewController("$dir/diagnostic.gb", save) { failed.value = true }
        controller.beforeCoreStop = {
            beforeCoreStopRan.value = true
            beforeCoreStopOnEmu.value = controller.isEmuThread && !NSThread.isMainThread
            coreStillUpDuringBeforeStop.value = PkApiCore.readBytes(0xC000, 1) != null
        }
        controller.onCoreStarted = { error("simulated post-start setup failure") }
        try {
            controller.loadViewIfNeeded()
            assertFalse(controller.awaitStarted())
            assertFalse(controller.isRunning)
            assertTrue(beforeCoreStopRan.value, "beforeCoreStop must run when post-start setup fails")
            assertTrue(beforeCoreStopOnEmu.value, "beforeCoreStop must run on the emulator thread")
            assertTrue(coreStillUpDuringBeforeStop.value, "beforeCoreStop must run before PkApiCore.stop()")
            // Native core must have been stopped on the emu thread instead of leaking open.
            assertNull(PkApiCore.readBytes(0xC000, 1))
            val deadline = CACurrentMediaTime() + 2.0
            while (!failed.value && CACurrentMediaTime() < deadline) {
                NSRunLoop.mainRunLoop.runUntilDate(NSDate.dateWithTimeIntervalSinceNow(0.01))
            }
            assertTrue(failed.value, "onFailed did not run on main after post-start setup failure")
        } finally {
            controller.close()
            assertTrue(controller.audioRingFreed)
            unlink(save)
        }
    }

    /** 1.7.2's betas: the view knew its size, the layer drawn into stayed 0 x 0, and every game was a white screen. */
    @Test fun theLayerTakesTheViewsSizeAndFollowsItTurned() {
        val dir = assertNotNull(getenv("PK_DIAGNOSTIC_DIR")?.toKString()).trimEnd('/')
        val save = "$dir/view-controller-layer.sav"
        unlink(save)
        val controller = GameViewController("$dir/diagnostic.gb", save) { error("Diagnostic ROM failed to open") }
        try {
            controller.loadViewIfNeeded()
            assertTrue(controller.awaitStarted())
            val view = controller.view as MTKView
            val layer = view.layer as CAMetalLayer
            fun layerSize() = layer.drawableSize.useContents { width to height }

            // Only laid out, as on a device: nothing here asks the view for its drawable.
            view.setFrame(CGRectMake(0.0, 0.0, 300.0, 200.0))
            view.layoutIfNeeded()
            val scale = view.contentScaleFactor
            assertEquals(300.0 * scale to 200.0 * scale, layerSize())

            // Turned: the layer follows. (The test process has no Metal device, so no picture is drawn here.)
            view.setFrame(CGRectMake(0.0, 0.0, 200.0, 300.0))
            view.layoutIfNeeded()
            assertEquals(200.0 * scale to 300.0 * scale, layerSize())
        } finally {
            controller.close()
            unlink(save)
        }
    }

    @Test fun drawableResizeAndResetApplyOnEmulatorThreadNotMain() {
        val dir = assertNotNull(getenv("PK_DIAGNOSTIC_DIR")?.toKString()).trimEnd('/')
        val save = "$dir/view-controller-resize.sav"
        unlink(save)
        val controller = GameViewController("$dir/diagnostic.gb", save) { error("Diagnostic ROM failed to open") }
        try {
            controller.loadViewIfNeeded()
            assertTrue(controller.awaitStarted())
            val view = controller.view as MTKView
            val delegate = assertNotNull(view.delegate)

            // Establish an initial drawable size on the emulator thread and advance camera past the
            // return delay at a zoomed-out level so we can verify resize triggers an actual camera.reset().
            view.drawableSize = CGSizeMake(640.0, 480.0)
            controller.speed = 0.0
            delegate.drawInMTKView(view)
            assertTrue(controller.awaitVsync())
            assertEquals(640, controller.camera.viewW)
            assertEquals(480, controller.camera.viewH)

            val zoomedBeforeResize = assertNotNull(controller.runOnEmu {
                assertTrue(controller.camera.levels().size > 1)
                controller.camera.level = 1
                controller.camera.stickX = 1f
                controller.camera.frame(com.pokedaisy.app.WideCamera.SCENE_FIELD, now = 1_000_000_000L)
                controller.camera.frame(com.pokedaisy.app.WideCamera.SCENE_FIELD, now = 2_000_000_000L)
                controller.camera.frame(com.pokedaisy.app.WideCamera.SCENE_FIELD, now = 3_000_000_000L)
            })
            assertTrue(zoomedBeforeResize.scale < controller.camera.levels()[0], "Camera should be zoomed out before resize")

            // Hold the emu thread inside a tick so we can verify main-thread presentation publishes
            // the new drawable size without mutating camera.viewW/viewH concurrently.
            val blockTick = atomic(true)
            val inTick = atomic(false)
            controller.beforeFrame = {
                if (blockTick.value) {
                    inTick.value = true
                    val limit = CACurrentMediaTime() + 2.0
                    while (blockTick.value && CACurrentMediaTime() < limit) {
                        NSThread.sleepForTimeInterval(0.002)
                    }
                }
            }
            delegate.drawInMTKView(view)
            val waitUntil = CACurrentMediaTime() + 2.0
            while (!inTick.value && CACurrentMediaTime() < waitUntil) {
                NSThread.sleepForTimeInterval(0.001)
            }
            assertTrue(inTick.value)

            view.drawableSize = CGSizeMake(960.0, 640.0)
            delegate.drawInMTKView(view)
            // Main thread must NOT have written camera.viewW / viewH while the emu thread is mid-tick.
            assertEquals(640, controller.camera.viewW)
            assertEquals(480, controller.camera.viewH)

            blockTick.value = false
            assertTrue(controller.awaitVsync())
            // Next vsync applies the published drawable size and resets camera on the emulator thread.
            delegate.drawInMTKView(view)
            assertTrue(controller.awaitVsync())
            assertEquals(960, controller.camera.viewW)
            assertEquals(640, controller.camera.viewH)

            // Because camera.reset() ran on resize, the next field frame must start back at 1x fit
            // (not the previously zoomed-out scale).
            val afterResize = assertNotNull(controller.runOnEmu {
                controller.camera.stickX = 0f
                controller.camera.frame(com.pokedaisy.app.WideCamera.SCENE_FIELD, now = 3_000_000_000L)
            })
            assertEquals(controller.camera.levels()[0], afterResize.scale)
        } finally {
            controller.close()
            unlink(save)
        }
    }

    @Test fun audioRingIsNotFreedUntilEmulatorThreadExitsAfterCloseTimeout() {
        val dir = assertNotNull(getenv("PK_DIAGNOSTIC_DIR")?.toKString()).trimEnd('/')
        val save = "$dir/view-controller-audio-close.sav"
        unlink(save)
        val controller = GameViewController("$dir/diagnostic.gb", save) { error("Diagnostic ROM failed to open") }
        val inAfterFrame = atomic(false)
        val releaseAfterFrame = atomic(false)
        controller.speed = 1.0
        controller.afterFrame = {
            inAfterFrame.value = true
            val limit = CACurrentMediaTime() + 2.0
            while (!releaseAfterFrame.value && CACurrentMediaTime() < limit) {
                NSThread.sleepForTimeInterval(0.002)
            }
        }
        try {
            controller.loadViewIfNeeded()
            assertTrue(controller.awaitStarted())
            val view = controller.view as MTKView
            val delegate = assertNotNull(view.delegate)
            delegate.drawInMTKView(view)

            val waitUntil = CACurrentMediaTime() + 2.0
            while (!inAfterFrame.value && CACurrentMediaTime() < waitUntil) {
                NSThread.sleepForTimeInterval(0.001)
            }
            assertTrue(inAfterFrame.value)

            // Force pause() and stopAndJoin() to time out while afterFrame is still running
            // (right before audio.push() runs on the emulator thread).
            controller.parkTimeoutMs = 25L
            controller.stopJoinTimeoutMs = 25L
            controller.close()
            assertFalse(controller.audioRingFreed, "AudioRing must not be freed while emu thread can still call audio.push()")

            releaseAfterFrame.value = true
            assertTrue(controller.awaitStopped(2_000L))
            assertTrue(controller.audioRingFreed, "AudioRing should be freed once emu thread finishes stopping")
        } finally {
            releaseAfterFrame.value = true
            controller.awaitStopped(2_000L)
            controller.close()
            unlink(save)
        }
    }

    @Test fun withStateBalancesParkHoldOnBeforeStateChangeFailureAndParkTimeout() {
        val dir = assertNotNull(getenv("PK_DIAGNOSTIC_DIR")?.toKString()).trimEnd('/')
        val save = "$dir/view-controller-withstate-balance.sav"
        unlink(save)
        val controller = GameViewController("$dir/diagnostic.gb", save) { error("Diagnostic ROM failed to open") }
        val blockFrame = atomic(false)
        val inFrame = atomic(false)
        val frames = atomic(0)
        controller.speed = 0.0
        controller.afterFrame = {
            frames.incrementAndGet()
            if (blockFrame.value) {
                inFrame.value = true
                val limit = CACurrentMediaTime() + 2.0
                while (blockFrame.value && CACurrentMediaTime() < limit) {
                    NSThread.sleepForTimeInterval(0.002)
                }
            }
        }
        try {
            controller.loadViewIfNeeded()
            assertTrue(controller.awaitStarted())
            val view = controller.view as MTKView
            val delegate = assertNotNull(view.delegate)

            // 1. Exception in beforeStateChange must not stick stateChanging or leak a park hold.
            controller.beforeStateChange = { error("beforeStateChange failure") }
            assertFailsWith<IllegalStateException> { controller.withState { true } }
            controller.beforeStateChange = {}
            assertTrue(controller.playingForward)
            delegate.drawInMTKView(view)
            assertTrue(controller.awaitVsync())
            assertTrue(frames.value > 0)

            // 2. Park timeout inside withState must roll back its park hold so frames keep advancing.
            blockFrame.value = true
            delegate.drawInMTKView(view)
            val waitUntil = CACurrentMediaTime() + 2.0
            while (!inFrame.value && CACurrentMediaTime() < waitUntil) {
                NSThread.sleepForTimeInterval(0.001)
            }
            assertTrue(inFrame.value)
            controller.parkTimeoutMs = 25L
            assertFalse(controller.withState { true })
            blockFrame.value = false
            assertTrue(controller.awaitVsync())
            val framesAfterTimeout = frames.value

            controller.parkTimeoutMs = IosEmulatorLoop.DEFAULT_WAIT_MS
            delegate.drawInMTKView(view)
            assertTrue(controller.awaitVsync())
            assertTrue(frames.value > framesAfterTimeout)
        } finally {
            blockFrame.value = false
            controller.close()
            unlink(save)
        }
    }

    @Test fun beforeCoreStopStillRunsWhenCloseTimesOutDuringStartup() {
        val dir = assertNotNull(getenv("PK_DIAGNOSTIC_DIR")?.toKString()).trimEnd('/')
        val save = "$dir/view-controller-startup-close-timeout.sav"
        unlink(save)
        val gate = NSCondition()
        val eventLock = SynchronizedObject()
        val lifecycle = mutableListOf<String>()
        var startEntered = false
        var allowStartFinish = false
        // Mirrors RaSession's coreAttached guard: onCoreStopping() only unloads native achievements
        // if onCoreStopped() has not prematurely cleared coreAttached.
        val coreAttached = atomic(false)
        val unloadedNative = atomic(false)
        val beforeCoreStopRan = atomic(false)
        val beforeCoreStopOnEmu = atomic(false)
        val coreStillUpDuringBeforeStop = atomic(false)
        val afterCoreStopRan = atomic(false)
        val afterCoreStopOnEmu = atomic(false)
        val coreStoppedDuringAfterStop = atomic(false)
        val controller = GameViewController("$dir/diagnostic.gb", save) { error("Diagnostic ROM failed to open") }
        controller.beforeCoreStop = {
            beforeCoreStopRan.value = true
            beforeCoreStopOnEmu.value = controller.isEmuThread && !NSThread.isMainThread
            coreStillUpDuringBeforeStop.value = PkApiCore.readBytes(0xC000, 1) != null
            if (coreAttached.value) unloadedNative.value = true
            synchronized(eventLock) { lifecycle += "beforeCoreStop" }
        }
        controller.afterCoreStop = {
            afterCoreStopRan.value = true
            afterCoreStopOnEmu.value = controller.isEmuThread && !NSThread.isMainThread
            coreStoppedDuringAfterStop.value = PkApiCore.readBytes(0xC000, 1) == null
            coreAttached.value = false
            synchronized(eventLock) { lifecycle += "afterCoreStop" }
        }
        controller.onCoreStarted = {
            coreAttached.value = true
            synchronized(eventLock) { lifecycle += "attach" }
            gate.lock()
            try {
                startEntered = true
                gate.broadcast()
                while (!allowStartFinish) gate.wait()
            } finally {
                gate.unlock()
            }
        }
        try {
            controller.loadViewIfNeeded()
            val waitStart = CACurrentMediaTime() + 2.0
            gate.lock()
            try {
                while (!startEntered && CACurrentMediaTime() < waitStart) {
                    gate.waitUntilDate(NSDate.dateWithTimeIntervalSinceNow(0.01))
                }
                assertTrue(startEntered, "onCoreStarted did not start on emu thread")
            } finally {
                gate.unlock()
            }

            // close() times out waiting for stopAndJoin() while onCoreStarted is still held;
            // neither beforeCoreStop nor afterCoreStop may run prematurely (coreAttached stays true).
            controller.parkTimeoutMs = 25L
            controller.stopJoinTimeoutMs = 25L
            controller.close()
            assertTrue(coreAttached.value, "afterCoreStop must not clear coreAttached before core actually stops")
            assertFalse(beforeCoreStopRan.value)
            assertFalse(afterCoreStopRan.value)
            assertFalse(unloadedNative.value)
            assertFalse(controller.audioRingFreed)

            // Closing an idle (never-started) replacement controller must NOT invoke afterCoreStop
            // or disturb controller A's in-flight teardown / shared coreAttached state.
            val idleReplacement = GameViewController("$dir/diagnostic.gb", save) { error("Idle replacement should not start") }
            var idleAfterCoreStopRan = false
            idleReplacement.afterCoreStop = {
                idleAfterCoreStopRan = true
                coreAttached.value = false
            }
            idleReplacement.close()
            assertFalse(idleAfterCoreStopRan, "Idle never-started controller must not invoke afterCoreStop on close()")
            assertTrue(coreAttached.value, "Idle replacement close must not clear coreAttached for in-flight controller A")

            gate.lock()
            allowStartFinish = true
            gate.broadcast()
            gate.unlock()

            assertTrue(controller.awaitStopped(2_000L))
            assertTrue(beforeCoreStopRan.value, "beforeCoreStop must still run after close() timed out during startup")
            assertTrue(beforeCoreStopOnEmu.value)
            assertTrue(coreStillUpDuringBeforeStop.value)
            assertTrue(unloadedNative.value, "onCoreStopping must see coreAttached=true and unload native achievements")
            assertTrue(afterCoreStopRan.value, "afterCoreStop must finalize teardown right after PkApiCore.stop()")
            assertTrue(afterCoreStopOnEmu.value)
            assertTrue(coreStoppedDuringAfterStop.value)
            assertFalse(coreAttached.value)
            assertEquals(listOf("attach", "beforeCoreStop", "afterCoreStop"), synchronized(eventLock) { lifecycle.toList() })
            assertTrue(controller.audioRingFreed)
            assertNull(PkApiCore.readBytes(0xC000, 1))
        } finally {
            gate.lock()
            allowStartFinish = true
            gate.broadcast()
            gate.unlock()
            controller.awaitStopped(2_000L)
            controller.close()
            unlink(save)
        }
    }

    private fun writeBytes(path: String, bytes: ByteArray) {
        val f = assertNotNull(platform.posix.fopen(path, "wb"), "cannot create $path")
        try {
            if (bytes.isNotEmpty()) {
                bytes.usePinned { platform.posix.fwrite(it.addressOf(0), 1u, bytes.size.toULong(), f) }
            }
        } finally {
            platform.posix.fclose(f)
        }
    }

    private fun putU32(dst: ByteArray, off: Int, v: Int) {
        dst[off] = (v and 0xFF).toByte()
        dst[off + 1] = ((v ushr 8) and 0xFF).toByte()
        dst[off + 2] = ((v ushr 16) and 0xFF).toByte()
        dst[off + 3] = ((v ushr 24) and 0xFF).toByte()
    }

    private fun minimalSyntheticNdsRom(): ByteArray {
        val rom = ByteArray(0x8000)
        "POKEMON PL  ".encodeToByteArray().copyInto(rom, 0x00)
        "CPUE".encodeToByteArray().copyInto(rom, 0x0C)
        rom[0x1E] = 1
        putU32(rom, 0x20, 0x4000)
        putU32(rom, 0x24, 0x02000800)
        putU32(rom, 0x28, 0x02000000)
        putU32(rom, 0x2C, 0xC00)
        putU32(rom, 0x30, 0x4C00)
        putU32(rom, 0x34, 0x03800000)
        putU32(rom, 0x38, 0x03800000)
        putU32(rom, 0x3C, 4)
        putU32(rom, 0x80, rom.size)
        putU32(rom, 0x84, 0x200)
        rom[0x15C] = 0x56.toByte()
        rom[0x15D] = 0xCF.toByte()
        putU32(rom, 0x4800, 0xEAFFFFFE.toInt()) // ARM9: b .
        putU32(rom, 0x4C00, 0xEAFFFFFE.toInt()) // ARM7: b .
        return rom
    }

    @Test fun ndsCoreLifecycleDisablesRewindStagesBothScreensAndCapturesTopThumbnail() {
        val dir = assertNotNull(getenv("PK_DIAGNOSTIC_DIR")?.toKString()).trimEnd('/')
        val romPath = "$dir/view-controller-nds.nds"
        val savePath = "$dir/view-controller-nds.sav"
        val statePath = "$dir/view-controller-nds.ss"
        unlink(romPath)
        unlink(savePath)
        unlink(statePath)
        writeBytes(romPath, minimalSyntheticNdsRom())
        val controller = GameViewController(romPath, savePath) { error("Synthetic NDS ROM failed to open") }
        try {
            controller.rewindEnabled = true
            controller.loadViewIfNeeded()
            assertTrue(controller.awaitStarted(), "NDS emulator thread did not finish startup")
            assertTrue(controller.ndsActive, "ndsActive must be true for NDS ROM")
            assertEquals(com.pokedaisy.app.companion.data.EmulatorCore.PLATFORM_NDS, PkApiCore.platform())
            assertEquals(256, PkApiCore.videoWidth)
            assertEquals(192, PkApiCore.videoHeight)
            assertFalse(controller.canRewind, "Rewind must remain disabled for DS games")

            // Pump main queue so async dsInput = true delivery runs.
            val deadline = CACurrentMediaTime() + 1.0
            while (!controller.dsInput && CACurrentMediaTime() < deadline) {
                NSRunLoop.mainRunLoop.runUntilDate(NSDate.dateWithTimeIntervalSinceNow(0.01))
            }
            assertTrue(controller.dsInput, "dsInput should activate automatically for DS carts")

            val view = controller.view as MTKView
            val delegate = assertNotNull(view.delegate)
            delegate.drawInMTKView(view)
            assertTrue(controller.awaitVsync(), "Emulator thread did not process DS vsync")

            assertTrue(controller.stagedFrameCount >= 1L, "Top 256x192 frame should be staged")
            assertTrue(controller.ndsBottomBuffer.publishedFrames >= 1L, "Bottom 256x192 frame should be staged")
            val bottomCopy = ByteArray(IosNdsBottomBuffer.BYTE_COUNT)
            assertTrue(controller.ndsBottomBuffer.copyLatestInto(bottomCopy))

            // Thumbnail comes from the 256x192 top screen -> 160x120 opaque PNG.
            val thumbBytes = assertNotNull(controller.captureThumbnail())
            val thumb = assertNotNull(com.pokedaisy.app.companion.data.RomArt.Image.decodePng(thumbBytes))
            assertEquals(160, thumb.width)
            assertEquals(120, thumb.height)
            assertTrue(thumb.argb.all { it ushr 24 == 255 })

            // Rewind hold must never enter REWINDING on DS.
            controller.rewindHold.update(RewindHold.Source.TOUCH, true)
            controller.applyRewindHold()
            assertEquals(FrameWork.ADVANCING, controller.completedFrameWork)

            // Save state, stateMatchesSave, and load state work cleanly over withState.
            assertTrue(controller.withState { PkApiCore.saveState(statePath) })
            // Quarter-speed slow-mo clamps cleanly to 0.5x on DS to match melonDS's 96 kHz SPU ceiling.
            controller.speed = 0.25
            assertEquals(0.5, controller.effectiveSpeed())
            controller.speed = 0.5
            assertEquals(0.5, controller.effectiveSpeed())
            controller.speed = 0.0
            assertEquals(0.0, controller.effectiveSpeed())
            controller.speed = 2.0
            assertEquals(2.0, controller.effectiveSpeed())
            controller.speed = 1.0

            assertEquals(1, controller.runOnEmu { PkApiCore.stateMatchesSave(statePath) })
            assertTrue(controller.withState { PkApiCore.loadState(statePath) })

            controller.close()
            assertFalse(controller.ndsActive)
            assertEquals(0L, controller.ndsBottomBuffer.publishedFrames)
        } finally {
            controller.close()
            unlink(romPath)
            unlink(savePath)
            unlink(statePath)
        }
    }

    @Test fun ndsDrawControllerKeepsAdaptiveSkipAcrossCatchUpBatchesAndClassifiesActualDrawn() {
        val draw = NdsDrawController(com.pokedaisy.app.DsFrameSkip(budgetNanos = 14_000_000L))
        // Simulate a slow device where 1x catch-up batches repeatedly have frames == 2 or 3.
        var skippedInCatchUp = 0
        var start = 1L
        for (tick in 0 until 100) {
            val batch = if (tick % 2 == 0) 2 else 3
            var drew = false
            for (frame in 0 until batch) {
                val plan = draw.plan(rate = 1.0, frame = frame, frames = batch, drewNdsFrame = drew)
                assertTrue(plan.timed)
                val cost = if (plan.draw) 19_000_000L else 10_000_000L
                draw.complete(plan, start, cost, actuallyDrawn = plan.draw)
                start += 21_000_000L
                if (plan.draw) drew = true else skippedInCatchUp++
            }
        }
        assertTrue(draw.dsSkip.skip >= 1, "expected 1x catch-up batches to keep adaptive DsFrameSkip active, got skip=${draw.dsSkip.skip}")
        assertTrue(skippedInCatchUp > 0, "expected adaptive skip to skip frames inside 1x catch-up batches")

        // Uncapped FF resets skip and promises drawNext=false; on the first 1x frame back, native
        // PkApiCore.ndsFrameDrawn is false despite plan.draw==true. Classifying via actuallyDrawn=false
        // must not feed the fast skipped frame into drawnAvg and suppress skipping.
        val ffPlan = draw.plan(rate = 0.0, frame = 0, frames = 64, drewNdsFrame = false)
        assertTrue(ffPlan.draw)
        assertFalse(ffPlan.drawNext)
        assertFalse(ffPlan.timed)
        assertEquals(0, draw.dsSkip.skip)

        val recovery = draw.plan(rate = 1.0, frame = 0, frames = 2, drewNdsFrame = false)
        assertTrue(recovery.draw)
        assertTrue(recovery.timed)
        draw.complete(recovery, startNanos = start, coreNanos = 8_000_000L, actuallyDrawn = false)
        // Recovery retains the previous drawn-frame average, but the pacing guard needs fresh samples.
        assertTrue(draw.dsSkip.describe().startsWith("drawn 19.0 ms"), draw.dsSkip.describe())
        assertEquals(0, draw.dsSkip.skip)
    }
}
