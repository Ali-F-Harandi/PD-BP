package com.pokedaisy.app.ios

import com.pokedaisy.app.Hotkeys
import com.pokedaisy.app.NdsBattleTaps
import com.pokedaisy.app.companion.DsLayout
import com.pokedaisy.app.companion.DsLayouts
import com.pokedaisy.app.companion.GameAspect
import com.pokedaisy.app.companion.GameBattleInput
import com.pokedaisy.app.companion.GameRuntime
import com.pokedaisy.app.companion.QuickAction
import com.pokedaisy.app.companion.SharedSetting
import com.pokedaisy.app.companion.TelemetryStore
import com.pokedaisy.app.companion.data.BATTLE_INPUT_ACTION_SELECT
import com.pokedaisy.app.companion.data.BATTLE_INPUT_MOVE_SELECT
import com.pokedaisy.app.companion.data.GameField
import com.pokedaisy.app.companion.data.GameKind
import com.pokedaisy.app.companion.data.RomOptionPatcher
import com.pokedaisy.app.companion.data.SnapshotView
import com.pokedaisy.app.companion.ui.DsBattleMenuState
import com.pokedaisy.app.companion.ui.MenuKey
import com.pokedaisy.app.core.PkApiCore
import com.pokedaisy.app.game.GameSession
import com.pokedaisy.app.game.GameViewController
import com.pokedaisy.app.game.IosFrameBuffer
import com.pokedaisy.app.game.IosNdsBottomBuffer
import okio.Path.Companion.toPath
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * PR 4 iOS DS test coverage:
 * - Top-frame Skia ImageBitmap snapshot capture ([IosFrameBuffer] + [IosDsShots]) & frozen bottom-screen decode
 * - All 5 landscape [DsLayout] modes across iPhone, iPad, Split View / Stage Manager & rotation
 * - ONE_SCREEN auto-float, SIDE_BY_SIDE menu promotion, non-followed PIP fallback, PIP hudClear
 * - DS LAYOUT setting row, DS_LAYOUT / TOUCH_SCREEN hotkeys, Quick Menu TOUCH_SCREEN action
 * - [DsBattleMenuState] + [createIosDsBattleInput] + [NdsBattleTaps] Gen 4 & Gen 5 integration + controller D-pad/A/B
 * - [GameRuntime] DS `settledOnField`, Nuzlocke, and Shiny Alert support
 */
class IosDsLayoutsAndBattleTest {
    @Test
    fun topFrameSnapshotCapturesStagedAndExpandFramesIntoSkiaBitmapWithoutPixelCopy() {
        val frameBuffer = IosFrameBuffer()
        val shots = IosDsShots { frameBuffer.snapshotLatestCpuFrame() }
        assertFalse(shots.capture(intoField = true))
        assertNull(shots.field.value)
        assertNull(shots.latest.value)

        // Stage a 256x192 DS top frame (opaque RGBA8888, alpha 0x00 as native core may leave alpha unused).
        val topPixels = ByteArray(256 * 192 * 4) { i ->
            when (i % 4) {
                0 -> 0x20.toByte()
                1 -> 0x80.toByte()
                2 -> 0xE0.toByte()
                else -> 0x00.toByte()
            }
        }
        assertTrue(frameBuffer.publishCpuBytes(topPixels, logicalW = 256, logicalH = 192))

        var callbackShot: androidx.compose.ui.graphics.ImageBitmap? = null
        assertTrue(shots.capture(intoField = true) { callbackShot = it })
        val fieldBmp = assertNotNull(shots.field.value)
        assertEquals(256, fieldBmp.width)
        assertEquals(192, fieldBmp.height)
        assertEquals(fieldBmp, callbackShot)
        assertEquals(fieldBmp, shots.latest.value)
        assertNull(shots.current.value)

        // Stage a wider EXPAND frame (384x192) and capture into current while preserving the overworld field shot.
        val widePixels = ByteArray(384 * 192 * 4) { 0x55.toByte() }
        assertTrue(frameBuffer.publishCpuBytes(widePixels, logicalW = 384, logicalH = 192))

        assertTrue(shots.capture(intoField = false))
        val currentBmp = assertNotNull(shots.current.value)
        assertEquals(384, currentBmp.width)
        assertEquals(192, currentBmp.height)
        assertEquals(currentBmp, shots.latest.value)
        // Overworld field snapshot remains preserved until explicitly overwritten or reset.
        assertEquals(256, shots.field.value?.width)

        shots.reset()
        assertNull(shots.field.value)
        assertNull(shots.current.value)
        assertNull(shots.latest.value)
    }

    @Test
    fun bottomBufferSnapshotPreservesHeldFrameDuringTransitionHold() {
        val bottom = IosNdsBottomBuffer()
        assertNull(bottom.snapshotBytes())

        val beforeFade = ByteArray(IosNdsBottomBuffer.BYTE_COUNT) { if (it % 4 == 0) 0x77.toByte() else 0x11.toByte() }
        assertTrue(bottom.publishBytes(beforeFade))

        // Enter transition hold: subsequent black/fade publishes are ignored, snapshot keeps pre-fade frame.
        bottom.held = true
        val blackFrame = ByteArray(IosNdsBottomBuffer.BYTE_COUNT)
        assertFalse(bottom.publishBytes(blackFrame))

        val snap = assertNotNull(bottom.snapshotBytes())
        assertEquals(0x77.toByte(), snap[0])
        val bmp = assertNotNull(decodeRgbaImageBitmap(snap, IosNdsBottomBuffer.WIDTH, IosNdsBottomBuffer.HEIGHT))
        assertEquals(256, bmp.width)
        assertEquals(192, bmp.height)
    }

    @Test
    fun allFiveLandscapeDsLayoutsArrangeCleanlyAcrossIphoneIpadAndSplitView() {
        val sizes = listOf(
            "iPhone landscape" to (2532 to 1170),
            "iPad landscape" to (2360 to 1640),
            "iPad Split View 2/3" to (1560 to 1640),
            "Stage Manager compact" to (1200 to 820),
        )
        for ((label, dims) in sizes) {
            val (w, h) = dims
            for (layout in DsLayout.entries) {
                val plan = computeDsStagePlan(
                    nds = true,
                    upright = false,
                    savedLayout = layout,
                    followed = true,
                    menuUp = false,
                    wideScene = true,
                    aspect = GameAspect.ORIGINAL,
                    width = w,
                    height = h,
                    topStripHeight = 40,
                    pipFramePx = 4,
                )
                assertTrue(plan.stageOn, "$label $layout stageOn")
                assertEquals(layout, plan.effectiveLayout, "$label $layout effectiveLayout")
                val arr = assertNotNull(plan.arrangement, "$label $layout arrangement")
                assertTrue(arr.top.width > 0 && arr.top.height > 0, "$label $layout top positive")
                // SIDE BARS keep clear of both screens, under the status bar's strip.
                val content = assertNotNull(plan.contentRect, "$label $layout content")
                for (box in listOfNotNull(arr.top, arr.touch)) {
                    assertTrue(content.left <= box.left && content.right >= box.right &&
                        content.top <= box.top + 40 && content.bottom >= box.bottom + 40, "$label $layout bars clear of $box")
                }
                assertTrue(arr.top.left >= 0 && arr.top.right <= w, "$label $layout top in bounds")
                assertTrue(arr.top.top >= 0 && arr.top.bottom <= h - 40, "$label $layout top Y in bounds")
                if (layout == DsLayout.ONE_SCREEN) {
                    assertNull(arr.touch, "$label ONE_SCREEN has no inline touch screen")
                    assertTrue(plan.floats, "$label ONE_SCREEN floats")
                    assertFalse(plan.cornerTaken)
                } else {
                    val touch = assertNotNull(arr.touch, "$label $layout has inline touch screen")
                    assertTrue(touch.width > 0 && touch.height > 0, "$label $layout touch positive")
                    assertTrue(touch.left >= 0 && touch.right <= w, "$label $layout touch X in bounds")
                    assertTrue(touch.top >= 0 && touch.bottom <= h - 40, "$label $layout touch Y in bounds")
                }
                assertEquals(layout == DsLayout.PICTURE_IN_PICTURE, plan.pip)
                assertEquals(layout == DsLayout.LARGE_SMALL || layout == DsLayout.PICTURE_IN_PICTURE, plan.cornerTaken)
                assertEquals(layout == DsLayout.ONE_SCREEN || layout == DsLayout.PICTURE_IN_PICTURE, plan.floats)
            }
        }
    }

    @Test
    fun oneScreenPromotesToSideBySideOnMenuFallbackToPipWhenUnfollowedAndDisablesInPortrait() {
        // Followed game in ONE_SCREEN: menuUp promotes to SIDE_BY_SIDE with modal backdrop rect.
        val menuPlan = computeDsStagePlan(
            nds = true, upright = false, savedLayout = DsLayout.ONE_SCREEN, followed = true,
            menuUp = true, wideScene = false, aspect = GameAspect.WIDE,
            width = 2360, height = 1640, topStripHeight = 0, pipFramePx = 4,
        )
        assertEquals(DsLayout.SIDE_BY_SIDE, menuPlan.effectiveLayout)
        assertFalse(menuPlan.floats)
        assertNotNull(menuPlan.modalRect)
        assertNotNull(menuPlan.arrangement?.touch)

        // The Dowsing Machine, which the player walks with: in the corner meanwhile.
        val dowsing = computeDsStagePlan(
            nds = true, upright = false, savedLayout = DsLayout.ONE_SCREEN, followed = true,
            menuUp = false, wideScene = true, aspect = GameAspect.WIDE,
            width = 2360, height = 1640, topStripHeight = 0, pipFramePx = 4, touchBeside = true,
        )
        assertEquals(DsLayout.ONE_SCREEN, dowsing.chosen)
        assertTrue(dowsing.pip)

        // Unfollowed game in ONE_SCREEN falls back to PICTURE_IN_PICTURE (never strands user without touch screen).
        val unfollowed = computeDsStagePlan(
            nds = true, upright = false, savedLayout = DsLayout.ONE_SCREEN, followed = false,
            menuUp = false, wideScene = true, aspect = GameAspect.STRETCH,
            width = 2360, height = 1640, topStripHeight = 0, pipFramePx = 4,
        )
        assertEquals(DsLayout.PICTURE_IN_PICTURE, unfollowed.chosen)
        assertEquals(DsLayout.PICTURE_IN_PICTURE, unfollowed.effectiveLayout)
        assertTrue(unfollowed.pip)
        assertTrue(unfollowed.floats)
        assertTrue(unfollowed.hudClear > 0f)

        // Portrait orientation disables landscape DS stage (DsTouchPane takes over).
        val portrait = computeDsStagePlan(
            nds = true, upright = true, savedLayout = DsLayout.ONE_SCREEN, followed = true,
            menuUp = false, wideScene = true, aspect = GameAspect.ORIGINAL,
            width = 1170, height = 2532, topStripHeight = 0, pipFramePx = 4,
        )
        assertFalse(portrait.stageOn)
        assertNull(portrait.arrangement)
    }

    @Test
    fun dsLayoutSettingHotkeysAndQuickMenuWireCleanly() {
        val prevLayout = iosPreferences.dsLayout
        val prevDsActive = Hotkeys.dsActive
        try {
            iosPreferences.dsLayout = DsLayout.ONE_SCREEN
            val game = GameViewController("/Documents/roms/HeartGold.nds", null)
            val touch = IosTouchControls({ game }, { null })
            val screen = IosGameScreen(game, touch, gameBoy = false, nds = true, romCode = "IPKE")
            val settings = IosCompanionSettings(
                romPath = "/Documents/roms/HeartGold.nds", romCode = "IPKE", game = game,
                onClose = {}, onRestart = {}, onDisableResume = { true },
                onEditTouch = {}, readTouchStage = { null }, gameScreen = { screen }, nds = true,
            )

            // DS LAYOUT row available in DS settings and persists changes.
            assertTrue(SharedSetting.DS_LAYOUT in settings.shownRows)
            assertEquals(DsLayout.ONE_SCREEN, settings.dsLayout)
            settings.setDsLayout(DsLayout.LARGE_SMALL)
            assertEquals(DsLayout.LARGE_SMALL, iosPreferences.dsLayout)
            assertEquals(DsLayout.LARGE_SMALL, screen.dsLayout)

            // Non-DS settings hide DS LAYOUT row.
            val gbaSettings = IosCompanionSettings(
                romPath = "/Documents/roms/Emerald.gba", romCode = "BPEE", game = null,
                onClose = {}, onRestart = {}, onDisableResume = { true },
                onEditTouch = {}, readTouchStage = { null }, nds = false,
            )
            assertNull(gbaSettings.dsLayout)

            // Hotkeys & Quick Menu include TOUCH_SCREEN and DS_LAYOUT.
            assertTrue(Hotkeys.Action.TOUCH_SCREEN in settings.hotkeyActions)
            assertTrue(Hotkeys.Action.DS_LAYOUT in settings.hotkeyActions)
            assertTrue(QuickAction.TOUCH_SCREEN in settings.quickMenuSupportedActions)

            // nextDsLayoutFor cycles all 5 for followed games and skips ONE_SCREEN for unfollowed games.
            assertEquals(DsLayout.SIDE_BY_SIDE, nextDsLayoutFor(DsLayout.ONE_SCREEN, followed = true))
            assertEquals(DsLayout.LARGE_SMALL, nextDsLayoutFor(DsLayout.SIDE_BY_SIDE, followed = true))
            assertEquals(DsLayout.PICTURE_IN_PICTURE, nextDsLayoutFor(DsLayout.LARGE_SMALL, followed = true))
            assertEquals(DsLayout.STACKED, nextDsLayoutFor(DsLayout.PICTURE_IN_PICTURE, followed = true))
            assertEquals(DsLayout.ONE_SCREEN, nextDsLayoutFor(DsLayout.STACKED, followed = true))
            assertEquals(DsLayout.SIDE_BY_SIDE, nextDsLayoutFor(DsLayout.STACKED, followed = false))
            assertEquals(DsLayout.STACKED, nextDsLayoutFor(DsLayout.ONE_SCREEN, followed = false))

            // Landscape ONE_SCREEN: toggleDsTouch toggles manual floating window; switching to SIDE_BY_SIDE clears it.
            screen.state.setPortrait(screen.state.portrait.copy(enabled = false))
            settings.setDsLayout(DsLayout.ONE_SCREEN)
            assertTrue(screen.dsStageOn)
            assertTrue(screen.dsFloats)
            assertFalse(screen.dsWindowManual)
            screen.toggleDsTouch()
            assertTrue(screen.dsWindowManual)
            screen.nextDsLayout()
            assertEquals(DsLayout.SIDE_BY_SIDE, screen.dsLayout)
            assertFalse(screen.dsFloats)
            assertFalse(screen.dsWindowManual)
            // Manual toggle is a no-op when layout doesn't float.
            screen.toggleDsTouch()
            assertFalse(screen.dsWindowManual)
        } finally {
            iosPreferences.dsLayout = prevLayout
            Hotkeys.dsActive = prevDsActive
        }
    }

    @Test
    fun dsBattleMenuControllerAndTouchNavigationDriveNdsBattleTapsForGen4AndGen5() {
        val stylusEvents = mutableListOf<Triple<Boolean, Int, Int>>()
        val taps = NdsBattleTaps { down, x, y -> stylusEvents += Triple(down, x, y) }
        var companionClosed = 0
        val battleInput = createIosDsBattleInput(
            taps = taps,
            audioSilent = { false },
            snapshot = { SnapshotView(connected = true, game = GameKind.HEARTGOLD, inBattle = true) },
            closeCompanionWindow = { companionClosed++ },
        )

        val game = GameViewController("/Documents/roms/HeartGold.nds", null)
        val touch = IosTouchControls({ game }, { null })
        val screen = IosGameScreen(game, touch, gameBoy = false, nds = true, romCode = "IPKE")

        // Wire DsBattleMenuState callbacks exactly like DsBattleMenu composable does.
        val menu = screen.dsBattleMenu
        menu.mode = 1
        menu.actionCursor = 0
        menu.pickAction = { battleInput.selectAction(it) }
        menu.pickMove = { battleInput.selectMove(it) }
        menu.back = { battleInput.back() }

        // Gen 4 action select via controller D-pad (RIGHT -> BAG, DOWN -> RUN, LEFT -> POKEMON) + A press.
        taps.layout = NdsBattleTaps.layoutFor("IPKE")
        taps.onState(BATTLE_INPUT_ACTION_SELECT)
        screen.syncDsBattleCapture(true)
        assertTrue(game.dsBattleMenuCaptured)

        screen.handleDsBattleButtons(PkApiCore.KEY_RIGHT)
        screen.handleDsBattleButtons(0)
        assertEquals(1, menu.actionCursor)
        screen.handleDsBattleButtons(PkApiCore.KEY_DOWN)
        screen.handleDsBattleButtons(0)
        assertEquals(3, menu.actionCursor)
        screen.handleDsBattleButtons(PkApiCore.KEY_A)
        screen.handleDsBattleButtons(0)

        assertEquals(1, companionClosed) // RUN closes companion window
        assertTrue(taps.busy)
        repeat(6) { taps.tick() }
        assertTrue(Triple(true, 128, 170) in stylusEvents) // Gen 4 RUN coordinates
        assertEquals(Triple(false, 0, 0), stylusEvents.last())

        // Gen 5 move select + BACK via controller B.
        stylusEvents.clear()
        taps.layout = NdsBattleTaps.layoutFor("IRBO")
        taps.onState(BATTLE_INPUT_MOVE_SELECT)
        menu.mode = 2
        menu.moveCursor = 0
        screen.handleDsBattleButtons(PkApiCore.KEY_RIGHT)
        screen.handleDsBattleButtons(0)
        assertEquals(1, menu.moveCursor)
        screen.handleDsBattleButtons(PkApiCore.KEY_A)
        screen.handleDsBattleButtons(0)
        repeat(6) { taps.tick() }
        assertTrue(Triple(true, 191, 56) in stylusEvents) // Gen 5 move 1 coordinates

        stylusEvents.clear()
        screen.handleDsBattleButtons(PkApiCore.KEY_B)
        screen.handleDsBattleButtons(0)
        repeat(6) { taps.tick() }
        assertTrue(Triple(true, 230, 175) in stylusEvents) // Gen 5 CANCEL coordinates

        // Closing battle menu releases capture cleanly.
        menu.mode = 0
        screen.syncDsBattleCapture(false)
        assertFalse(game.dsBattleMenuCaptured)
        screen.close()
    }

    @Test
    fun rotatingToPortraitClearsDsBattleStripCaptureModeTabAndTouchDiversion() {
        val game = GameViewController("/Documents/roms/HeartGold.nds", null)
        val touch = IosTouchControls({ game }, { null })
        val screen = IosGameScreen(game, touch, gameBoy = false, nds = true, romCode = "IPKE")
        val picked = mutableListOf<Int>()

        // Landscape DS stage with active battle strip capturing D-pad/A/B, raised tab, and touch cover.
        screen.state.setPortrait(screen.state.portrait.copy(enabled = false))
        assertTrue(screen.dsStageOn)
        screen.dsBattleMenu.mode = 1
        screen.dsBattleMenu.pickAction = { picked += it }
        screen.state.tabRaised = true
        screen.syncDsBattleCapture(true)
        assertTrue(game.dsBattleMenuCaptured)
        // While landscape strip is active, touch A is diverted to the battle strip.
        assertTrue(touch.dsBattleKeys(PkApiCore.KEY_A))
        assertEquals(listOf(0), picked)
        touch.dsBattleKeys(0)
        picked.clear()

        // Rotate to portrait: underlay disposes / portrait branch clears capture, mode, and tab elevation.
        screen.state.setPortrait(screen.state.portrait.copy(enabled = true))
        screen.clearDsBattleOverlayState()
        assertFalse(screen.dsStageOn)
        assertEquals(0, screen.dsBattleMenu.mode)
        assertFalse(game.dsBattleMenuCaptured)
        assertFalse(screen.state.tabRaised)

        // Calling syncDsBattleCapture(true) in portrait must NOT re-capture.
        screen.syncDsBattleCapture(true)
        assertFalse(game.dsBattleMenuCaptured)

        // On-screen touch A is no longer diverted and does not fire stale battle actions.
        assertFalse(touch.dsBattleKeys(PkApiCore.KEY_A))
        assertTrue(picked.isEmpty())
        screen.close()
    }

    @Test
    fun gameRuntimeSupportsDsSettledOnFieldNuzlockeAndShinyAlert() {
        val telemetry = TelemetryStore()
        val battle = GameBattleInput(telemetry, romCode = null, romRev = 0)
        val patcher = object : RomOptionPatcher {
            override fun patch(expectAt: Long, expect: ByteArray, at: Long, value: ByteArray) = false
            override fun unpatch() {}
        }
        val runtime = GameRuntime(
            session = GameSession(PkApiCore, { false }) { _, _ -> },
            telemetry = telemetry,
            prefs = iosPreferences,
            battle = battle,
            optionPatcher = patcher,
            optionsAllowed = { false }, // GBA options off on DS
        )
        try {
            runtime.start("/Documents/roms/Black2.nds".toPath(), code = null, crc = 0x12345678L, gba = false, nds = true)
            telemetry.publish(SnapshotView(connected = true, game = GameKind.BLACK2))
            assertTrue(runtime.nuzlockeSupported)
            assertTrue(runtime.shinyAlertSupported(GameKind.BLACK2))
            assertTrue(runtime.shinyAlertSupported(GameKind.HEARTGOLD))

            // 20 frames of DS overworld (FIELD_SCREEN without FIELD_TEXT) settles on field.
            repeat(19) {
                runtime.tick(dsFieldBits = GameField.SCREEN)
                assertFalse(runtime.settledOnField)
            }
            runtime.tick(dsFieldBits = GameField.SCREEN)
            assertTrue(runtime.settledOnField)

            // Text box on DS drops settledOnField immediately.
            runtime.tick(dsFieldBits = GameField.SCREEN or GameField.TEXT)
            assertFalse(runtime.settledOnField)
        } finally {
            runtime.close()
        }
    }
}
