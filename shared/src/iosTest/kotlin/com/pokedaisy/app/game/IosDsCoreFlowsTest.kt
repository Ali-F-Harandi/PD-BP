package com.pokedaisy.app.game

import com.pokedaisy.app.DsFieldStateTracker
import com.pokedaisy.app.GbaControls
import com.pokedaisy.app.Hotkeys
import com.pokedaisy.app.NdsBattleTaps
import com.pokedaisy.app.companion.data.BATTLE_INPUT_ACTION_SELECT
import com.pokedaisy.app.companion.data.CoreKey
import com.pokedaisy.app.companion.data.GameField
import com.pokedaisy.app.companion.data.KeyCodes
import okio.FileSystem
import okio.SYSTEM
import platform.GameController.*
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** iOS core-layer tests for DS frame snapshot capture, battle-tap layout routing, and GameViewController DS flows. */
class IosDsCoreFlowsTest {
    @Test
    fun frameBufferSnapshotSurvivesConsumeAndClearsOnReset() {
        val fb = IosFrameBuffer()
        assertNull(fb.snapshotLatestCpuFrame())

        val frame1 = ByteArray(256 * 192 * 4) { 0x2A }
        assertTrue(fb.publishCpuBytes(frame1, logicalW = 256, logicalH = 192))
        val snap1 = assertNotNull(fb.snapshotLatestCpuFrame())
        assertEquals(256, snap1.width)
        assertEquals(192, snap1.height)
        assertEquals(0x2A.toByte(), snap1.pixels[0])

        // Consume into presentSlot: snapshot still returns the presented CPU frame.
        assertTrue(fb.consumeCpu { _, lw, lh, _, _, _ -> lw == 256 && lh == 192 })
        val snapPresented = assertNotNull(fb.snapshotLatestCpuFrame())
        assertEquals(256, snapPresented.width)
        assertEquals(0x2A.toByte(), snapPresented.pixels[0])

        // Publish a newer frame into readySlot: snapshot returns the newer ready frame before present.
        val frame2 = ByteArray(320 * 192 * 4) { 0x6B }
        assertTrue(fb.publishCpuBytes(frame2, logicalW = 320, logicalH = 192))
        val snap2 = assertNotNull(fb.snapshotLatestCpuFrame())
        assertEquals(320, snap2.width)
        assertEquals(192, snap2.height)
        assertEquals(0x6B.toByte(), snap2.pixels[0])

        // Clear both slots -> snapshot returns null.
        fb.clearReady()
        fb.clearPresented()
        assertNull(fb.snapshotLatestCpuFrame())
    }

    @Test
    fun gameViewControllerInitializesDsFlowsAndUpdatesNdsBattleTapsLayout() {
        val gvc = GameViewController("/Documents/roms/Black2.nds", null)
        assertFalse(gvc.dsTouchWanted.value)
        assertFalse(gvc.dsMenuScreen.value)
        assertFalse(gvc.dsMenuApp.value)
        assertTrue(gvc.dsWideScene.value)
        assertFalse(gvc.dsDark.value)
        assertFalse(gvc.dsTouchBlank.value)
        assertFalse(gvc.dsHolding.value)
        assertFalse(gvc.dsHeld)
        assertFalse(gvc.dsHeldFast)
        assertNull(gvc.captureTopFrameSnapshot())

        gvc.ndsGameCode = "IREO"
        assertEquals(NdsBattleTaps.GEN5, gvc.ndsTaps.layout)
        gvc.ndsGameCode = "IPKE"
        assertEquals(NdsBattleTaps.HEARTGOLD, gvc.ndsTaps.layout)
        gvc.ndsGameCode = "CPUE"
        assertEquals(NdsBattleTaps.GEN4, gvc.ndsTaps.layout)

        // dsBattleMenuCaptured toggles cleanly without leaking keys.
        assertFalse(gvc.dsBattleMenuCaptured)
        gvc.dsBattleMenuCaptured = true
        assertTrue(gvc.dsBattleMenuCaptured)
        gvc.dsBattleMenuCaptured = false
        assertFalse(gvc.dsBattleMenuCaptured)
        assertEquals(0, gvc.controllerButtons and CoreKey.A)
        gvc.close()
    }

    @Test
    fun dsBattleMenuAllowsHotkeyChordsWithABAndMasksUnclaimedNavigationFromCore() {
        val pad = assertNotNull(GCController.controllerWithExtendedGamepad().extendedGamepad)
        val input = GameInput(
            pads = { listOf(pad) },
            loadControls = {
                GbaControls.KeyMaps(
                    gba = mapOf(
                        KeyCodes.BUTTON_A to CoreKey.A,
                        KeyCodes.BUTTON_B to CoreKey.B,
                        KeyCodes.BUTTON_SELECT to CoreKey.SELECT,
                        KeyCodes.BUTTON_R2 to 0,
                    ),
                    ds = mapOf(
                        KeyCodes.BUTTON_A to CoreKey.A,
                        KeyCodes.BUTTON_B to CoreKey.B,
                        KeyCodes.BUTTON_SELECT to CoreKey.SELECT,
                        KeyCodes.BUTTON_R2 to 0,
                    ),
                )
            },
        )
        val dir = FileSystem.SYSTEM_TEMPORARY_DIRECTORY / "ds-battle-hotkeys-${Random.nextLong().toULong()}"
        FileSystem.SYSTEM.createDirectories(dir)
        try {
            Hotkeys.setBindingNamed(dir, Hotkeys.Action.SAVE_STATE, listOf("BUTTON_SELECT", "BUTTON_A"))
            Hotkeys.setBindingNamed(dir, Hotkeys.Action.FF_HOLD, listOf("BUTTON_R2"))
            input.setHotkeys(Hotkeys.load(dir).forActions(listOf(Hotkeys.Action.SAVE_STATE, Hotkeys.Action.FF_HOLD)))

            val hotkeysFired = mutableListOf<Hotkeys.Event>()
            val battleBitsSeen = mutableListOf<Int>()
            input.onHotkey = { hotkeysFired += it }
            input.onDsBattleButtons = { battleBitsSeen += it }
            input.dsBattleMenuCaptured = true

            // Chord containing BUTTON_A (SELECT+A) fires SAVE_STATE without sending A to the DS battle strip or core.
            pad.buttonOptions?.setValue(1f)
            input.poll()
            pad.buttonA.setValue(1f)
            input.poll()
            assertTrue(Hotkeys.Event(Hotkeys.Action.SAVE_STATE, true) in hotkeysFired)
            assertTrue(battleBitsSeen.all { it and CoreKey.A == 0 }, "Chorded A must not trigger DS battle strip")
            assertEquals(0, input.keys() and CoreKey.A, "Chorded A must not leak to core")

            // Release SELECT+A before testing simultaneous press.
            pad.buttonA.setValue(0f)
            pad.buttonOptions?.setValue(0f)
            input.poll()

            // Simultaneous A + SELECT in the same poll (A enumerated before SELECT in GCExtendedGamepad.canonicalKeys):
            // SAVE_STATE chord fires without triggering A on the DS battle strip or leaking A to the core.
            hotkeysFired.clear()
            battleBitsSeen.clear()
            pad.buttonA.setValue(1f)
            pad.buttonOptions?.setValue(1f)
            input.poll()
            assertTrue(Hotkeys.Event(Hotkeys.Action.SAVE_STATE, true) in hotkeysFired, "Simultaneous SELECT+A must fire hotkey")
            assertTrue(battleBitsSeen.all { it and CoreKey.A == 0 }, "Simultaneous chorded A must not trigger DS battle strip")
            assertEquals(0, input.keys() and CoreKey.A, "Simultaneous chorded A must not leak to core")

            // Release SELECT+A cleanly.
            pad.buttonA.setValue(0f)
            pad.buttonOptions?.setValue(0f)
            input.poll()
            battleBitsSeen.clear()

            // Unclaimed A and D-pad route to DS battle strip and stay masked from core.
            pad.buttonA.setValue(1f)
            pad.dpad.setValueForXAxis(1f, yAxis = 0f)
            input.poll()
            assertEquals(CoreKey.A or CoreKey.RIGHT, battleBitsSeen.last())
            assertEquals(0, input.keys() and (CoreKey.A or CoreKey.RIGHT))

            // Hold FF_HOLD while releasing dsBattleMenuCaptured: FF_HOLD stays active and held A stays quarantined.
            pad.rightTrigger.setValue(1f)
            input.poll()
            assertTrue(Hotkeys.Event(Hotkeys.Action.FF_HOLD, true) in hotkeysFired)
            hotkeysFired.clear()

            input.dsBattleMenuCaptured = false
            input.poll()
            assertTrue(hotkeysFired.none { it.action == Hotkeys.Action.FF_HOLD && !it.pressed }, "Releasing battle strip must not cancel FF_HOLD")
            assertEquals(0, input.keys() and CoreKey.A, "Held A must remain quarantined until released")

            // After physically releasing and pressing A again, core receives A.
            pad.buttonA.setValue(0f)
            pad.dpad.setValueForXAxis(0f, yAxis = 0f)
            input.poll()
            pad.buttonA.setValue(1f)
            input.poll()
            assertEquals(CoreKey.A, input.keys() and CoreKey.A)
        } finally {
            FileSystem.SYSTEM.deleteRecursively(dir)
        }
    }

    @Test
    fun dsBattleMenuSupportsTurboABBindingsAndQuarantinesTurboOnPortraitExit() {
        val pad = assertNotNull(GCController.controllerWithExtendedGamepad().extendedGamepad)
        val turboMap = mapOf(
            KeyCodes.BUTTON_A to CoreKey.A,
            KeyCodes.BUTTON_B to CoreKey.B,
            KeyCodes.BUTTON_X to (CoreKey.A or GbaControls.TURBO),
            KeyCodes.BUTTON_Y to (CoreKey.B or GbaControls.TURBO),
        )
        val input = GameInput(
            pads = { listOf(pad) },
            loadControls = { GbaControls.KeyMaps(gba = turboMap, ds = turboMap) },
        )
        val battleBitsSeen = mutableListOf<Int>()
        input.onDsBattleButtons = { battleBitsSeen += it }
        input.dsBattleMenuCaptured = true

        // Turbo A (BUTTON_X) and Turbo B (BUTTON_Y) drive A/B on the battle strip and stay masked from core.
        pad.buttonX.setValue(1f)
        pad.buttonY.setValue(1f)
        input.poll()
        assertEquals(CoreKey.A or CoreKey.B, battleBitsSeen.last())
        repeat(6) {
            assertEquals(0, input.keys() and (CoreKey.A or CoreKey.B), "Turbo A/B must be masked from core while captured")
        }

        // Release Turbo B, keep Turbo A held across portrait rotation (dsBattleMenuCaptured = false).
        pad.buttonY.setValue(0f)
        input.poll()
        assertEquals(CoreKey.A, battleBitsSeen.last())

        input.dsBattleMenuCaptured = false
        input.poll()
        repeat(6) {
            assertEquals(0, input.keys() and CoreKey.A, "Held Turbo A must stay quarantined after portrait exit")
        }

        // Release Turbo A and press again -> core now receives pulsed Turbo A.
        pad.buttonX.setValue(0f)
        input.poll()
        pad.buttonX.setValue(1f)
        input.poll()
        val pulsed = (0 until 6).map { input.keys() and CoreKey.A }
        assertTrue(pulsed.any { it == CoreKey.A }, "Fresh Turbo A press after release must reach core")
    }

    @Test
    fun dsTransitionHoldPreservesSmartFfSpeedAndMutesUncappedHoldImmediatelyOnEntry() {
        val gvc = GameViewController("/Documents/roms/HeartGold.nds", null)
        gvc.setNdsActiveForTest(true)
        gvc.dsQuickLoads = true
        gvc.ndsTouchSink = { _, _, _ -> }

        // Establish active DS touch menu flow (2 frames of TOUCH).
        repeat(DsFieldStateTracker.TOUCH_ON_FRAMES) {
            gvc.stepDsFrameStateOnEmuThread(fade = 0, bits = GameField.SCREEN or GameField.TOUCH)
        }
        assertTrue(gvc.dsTouchWanted.value)

        // Case 1: SMART FF on (pre-SMART requested 2.0x, SMART menu clamp 1.0x), FF music SPED_UP (not muted at 2x).
        gvc.frameSpeed = { 1.0 }
        gvc.requestedFrameSpeed = { 2.0 }
        gvc.muteAudioAtSpeed = { false }
        val preEntryRate = gvc.effectiveSpeed()
        assertEquals(1.0, preEntryRate)

        // Enter fast hold (top + bottom fade): keeps requested 2.0x speed and unmuted FF music!
        gvc.stepDsFrameStateOnEmuThread(fade = 0x0404, bits = GameField.SCREEN or GameField.TOUCH)
        assertTrue(gvc.dsHeld)
        assertTrue(gvc.dsHeldFast)
        assertEquals(2.0, gvc.effectiveSpeed())
        assertFalse(gvc.audioSilent)
        assertFalse(gvc.shouldMuteFrameAudio(preEntryRate, gvc.effectiveSpeed()))

        // When FF music policy is OFF (mutes > 1x), audioSilent reflects it.
        gvc.muteAudioAtSpeed = { it > 1.0 }
        assertTrue(gvc.audioSilent)
        assertTrue(gvc.shouldMuteFrameAudio(preEntryRate, gvc.effectiveSpeed()))

        // Case 2: FF off (requested 1.0x) during fast hold -> immediately uncapped (0.0) and muted on entry edge.
        gvc.requestedFrameSpeed = { 1.0 }
        gvc.muteAudioAtSpeed = { false }
        val holdRate = gvc.effectiveSpeed()
        assertEquals(0.0, holdRate)
        assertTrue(gvc.audioSilent)
        assertTrue(gvc.shouldMuteFrameAudio(runRate = 1.0, postRate = holdRate), "Hold-entry frame must mute immediately")

        // Exiting the uncapped hold keeps the final uncapped frame muted (runRate == 0.0 -> postRate == 1.0),
        // then the following 1x frame resumes audio.
        gvc.dsQuickLoads = false
        gvc.stepDsFrameStateOnEmuThread(fade = 0, bits = GameField.SCREEN or GameField.TOUCH)
        assertFalse(gvc.dsHeld)
        val exitRate = gvc.effectiveSpeed()
        assertEquals(1.0, exitRate)
        assertTrue(gvc.shouldMuteFrameAudio(runRate = holdRate, postRate = exitRate), "Final uncapped hold-exit frame must stay muted")
        assertFalse(gvc.shouldMuteFrameAudio(runRate = exitRate, postRate = exitRate), "Next 1x frame resumes audio")

        // Case 3: FF off + touch-only fade (Black X menu: dsHeld true, dsHeldFast false) -> keeps 1.0x and sound.
        gvc.dsQuickLoads = true
        gvc.stepDsFrameStateOnEmuThread(fade = 0x0400, bits = GameField.SCREEN or GameField.TOUCH)
        assertTrue(gvc.dsHeld)
        assertFalse(gvc.dsHeldFast)
        assertEquals(1.0, gvc.effectiveSpeed())
        assertFalse(gvc.audioSilent)
        assertFalse(gvc.shouldMuteFrameAudio(runRate = 1.0, postRate = gvc.effectiveSpeed()))
        gvc.close()
    }

    @Test
    fun dsTransitionHoldImmediatelyLiftsPenOnEmuThreadAndBlocksNdsBattleTaps() {
        val gvc = GameViewController("/Documents/roms/HeartGold.nds", null)
        val touchLog = mutableListOf<Triple<Boolean, Int, Int>>()
        gvc.ndsTouchSink = { down, x, y -> touchLog += Triple(down, x, y) }
        gvc.setNdsActiveForTest(true)
        gvc.dsQuickLoads = true

        // Establish active menu flow and queue a stylus tap via NdsBattleTaps so pen is actively down.
        repeat(DsFieldStateTracker.TOUCH_ON_FRAMES) {
            gvc.stepDsFrameStateOnEmuThread(fade = 0, bits = GameField.SCREEN or GameField.TOUCH)
        }
        gvc.ndsTaps.onState(BATTLE_INPUT_ACTION_SELECT)
        gvc.ndsTaps.selectAction(0)
        gvc.tickNdsTapsOnEmuThread()
        assertEquals(Triple(true, 128, 90), touchLog.last())
        assertTrue(gvc.ndsTaps.busy)

        // Hold entry on the emu thread must immediately lift native pen, freeze bottom buffer, and cancel NdsBattleTaps.
        touchLog.clear()
        gvc.stepDsFrameStateOnEmuThread(fade = 0x0404, bits = GameField.SCREEN or GameField.TOUCH)
        assertTrue(gvc.dsHeld)
        assertTrue(gvc.ndsBottomBuffer.held)
        assertFalse(gvc.ndsTaps.busy)
        assertTrue(Triple(false, 0, 0) in touchLog, "Hold entry must immediately send pen-up on emu thread")

        // Attempting UI-thread stylus pen-down or NdsBattleTaps picks while held must be dropped immediately.
        touchLog.clear()
        gvc.ndsTouch(true, 100, 80)
        assertTrue(touchLog.isEmpty(), "UI-thread stylus pen-down must be dropped while dsHeld is true")
        gvc.ndsTaps.onState(BATTLE_INPUT_ACTION_SELECT)
        gvc.ndsTaps.selectAction(1)
        assertFalse(gvc.ndsTaps.busy, "Battle pick during hold must be discarded immediately")
        repeat(5) { gvc.tickNdsTapsOnEmuThread() }
        assertTrue(touchLog.isEmpty(), "NdsBattleTaps must not reassert touch while transition hold is active")

        // After hold ends, the discarded pick must NOT replay, while fresh stylus / battle taps work normally.
        gvc.dsQuickLoads = false
        gvc.stepDsFrameStateOnEmuThread(fade = 0, bits = GameField.SCREEN or GameField.TOUCH)
        assertFalse(gvc.dsHeld)
        repeat(10) { gvc.tickNdsTapsOnEmuThread() }
        assertTrue(touchLog.isEmpty(), "Action picked during hold must stay discarded after hold release")

        gvc.ndsTouch(true, 100, 80)
        assertEquals(listOf(Triple(true, 100, 80)), touchLog)
        gvc.close()
    }

    @Test
    fun mutedHoldFramesDrainNativeAudioWithoutEnqueuingPcmIntoRing() {
        val audio = GameAudio()
        try {
            var drainCalls = 0
            val fakeDrain: (ShortArray) -> Int = { buf ->
                drainCalls++
                for (i in 0 until 16) buf[i] = (drainCalls * 100 + i).toShort()
                16 // 8 stereo frames
            }

            // Muted hold frames (including hold-entry and final uncapped hold-exit frame) drain native PCM
            // so the core FIFO never backs up, while keeping AudioRing empty.
            audio.liveMuted = true
            repeat(3) {
                assertEquals(16, audio.push(discard = true, drain = fakeDrain))
            }
            assertEquals(3, drainCalls, "Muted frames must still drain native core PCM")
            assertEquals(0, audio.ring.available, "Muted frames must not enqueue PCM into AudioRing")

            // Default discard follows liveMuted when caller uses audio.push(drain = ...).
            assertEquals(16, audio.push(drain = fakeDrain))
            assertEquals(4, drainCalls)
            assertEquals(0, audio.ring.available)

            // Unmuted 1x frame enqueues clean PCM into AudioRing with no stale hold-frame PCM ahead of it.
            audio.liveMuted = false
            assertEquals(16, audio.push(discard = false, drain = fakeDrain))
            assertEquals(5, drainCalls)
            assertEquals(8, audio.ring.available)
        } finally {
            audio.release()
        }
    }
}
