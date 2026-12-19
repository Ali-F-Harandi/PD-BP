package com.pokedaisy.app.ios

import com.pokedaisy.app.companion.DsLayout
import com.pokedaisy.app.companion.FoldMode
import com.pokedaisy.app.companion.FoldPosture
import com.pokedaisy.app.companion.GameAspect
import com.pokedaisy.app.companion.ui.PortraitPanelState
import com.pokedaisy.app.companion.ui.SidePanelState
import com.pokedaisy.app.companion.ui.gameScreenFrames
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class IosFoldTest {
    @Test
    fun nonFoldableMatchesStandardPortraitAndLandscape() {
        val portrait = computeIosFoldLayout(null, 0, 0, 1179, 2556, FoldMode.HALF_OPEN, touchVisible = true, aspect = 1.5f)
        assertNull(portrait.fold)
        assertFalse(portrait.closedWindowMode)
        assertTrue(portrait.under)
        assertTrue(portrait.touchUpright)
        assertTrue(portrait.gameTopAligned)
        assertFalse(portrait.controlsBelowGame)

        val landscape = computeIosFoldLayout(null, 0, 0, 2556, 1179, FoldMode.HALF_OPEN, touchVisible = true, aspect = 1.5f)
        assertNull(landscape.fold)
        assertFalse(landscape.under)
        assertFalse(landscape.touchUpright)
        assertFalse(landscape.gameTopAligned)
        assertFalse(landscape.controlsBelowGame)
    }

    @Test
    fun duoTabletopSplitsHorizontallyWithLandscapeControlsAndBottomSidesDefault() {
        val hinge = IosHingeState(
            present = true,
            closed = false,
            halfOpened = true,
            hasDivision = true,
            horizontal = true,
            left = 0, top = 1311, right = 1878, bottom = 1359,
        )
        val layout = computeIosFoldLayout(hinge, 0, 0, 1878, 2670, FoldMode.HALF_OPEN, touchVisible = true, aspect = 1.5f)
        assertEquals(FoldPosture(FoldPosture.Kind.TABLETOP, 1311, 1359), layout.fold)
        assertTrue(layout.tabletop)
        assertTrue(layout.under)
        assertFalse(layout.closedWindowMode)
        assertFalse(layout.touchUpright)
        assertFalse(layout.gameTopAligned)
        assertTrue(IOS_PREF_DEFAULTS.tabletopControlsBottom)

        val frames = gameScreenFrames(
            width = 1878,
            height = 2670,
            gameHeight = 1252,
            gripHeight = 48,
            side = SidePanelState(enabled = false),
            portrait = PortraitPanelState(enabled = true, hinge = 1311..1359, controlsBelowHinge = true),
        )
        assertEquals(0f, frames.game.top)
        assertEquals(1311f, frames.game.bottom)
        assertEquals(1359f, frames.controls.top)
        assertEquals(2670f, frames.controls.bottom)
        assertTrue(frames.companion.left > 0f && frames.companion.right < 1878f)
    }

    @Test
    fun duoLandscapeUsesStandardModeHalfOpenAndFlat() {
        val hinge = IosHingeState(
            present = true,
            closed = false,
            halfOpened = true,
            hasDivision = true,
            horizontal = false,
            left = 1366, top = 0, right = 1486, bottom = 2007,
        )
        val layout = computeIosFoldLayout(hinge, 0, 0, 2853, 2007, FoldMode.HALF_OPEN, touchVisible = true, aspect = 1.5f)
        assertNull(layout.fold)
        assertFalse(layout.tabletop)
        assertFalse(layout.book)
        assertFalse(layout.under)
        assertFalse(layout.touchUpright)
        assertFalse(layout.gameTopAligned)
    }

    @Test
    fun duoClosedCoverScreenUsesSingleScreenWindowMode() {
        val closedHinge = IosHingeState(present = true, closed = true, halfOpened = false, hasDivision = false)

        // Closed Portrait (5.4" 1398x2034): Window mode + clean controls below top-aligned game.
        val port = computeIosFoldLayout(closedHinge, 0, 0, 1398, 2034, FoldMode.HALF_OPEN, touchVisible = true, aspect = 1.5f)
        assertNull(port.fold)
        assertTrue(port.closedWindowMode)
        assertFalse(port.under)
        assertTrue(port.controlsBelowGame)
        assertTrue(port.gameTopAligned)
        assertTrue(port.touchUpright)

        val side = SidePanelState(enabled = true, window = false, docked = true).withWindowOverride(true)
        assertTrue(side.isWindow)
        assertFalse(side.window) // Preserves saved user preference.

        // Closed Portrait DS ONE_SCREEN top-aligns above the touch deck.
        val dsPlan = computeDsStagePlan(
            nds = true,
            upright = false,
            savedLayout = DsLayout.ONE_SCREEN,
            followed = true,
            menuUp = false,
            wideScene = true,
            aspect = GameAspect.ORIGINAL,
            width = 1398,
            height = 2034,
            topStripHeight = 0,
            pipFramePx = 6,
            topAligned = true,
        )
        assertEquals(0f, dsPlan.topRect?.top)
        assertEquals(1048f, dsPlan.topRect?.bottom) // 1398 x 3/4 = 1048.5, rounded down

        // Closed Landscape (5.4" 2034x1398): Window mode + full-screen game with landscape side thumbs.
        val land = computeIosFoldLayout(closedHinge, 0, 0, 2034, 1398, FoldMode.HALF_OPEN, touchVisible = true, aspect = 1.5f)
        assertNull(land.fold)
        assertTrue(land.closedWindowMode)
        assertFalse(land.under)
        assertFalse(land.controlsBelowGame)
        assertFalse(land.touchUpright)
    }

    @Test
    fun flatUnfoldedFollowsOrientationAndSafeAreaOffset() {
        // Fully unfolded landscape uses standard landscape mode (no Book split), even under ALWAYS.
        val flatLandscapeHinge = IosHingeState(
            present = true,
            closed = false,
            halfOpened = false,
            hasDivision = true,
            horizontal = false,
            left = 1366, top = 0, right = 1486, bottom = 2007,
        )
        assertNull(computeIosFoldLayout(flatLandscapeHinge, 0, 0, 2853, 2007, FoldMode.HALF_OPEN, true, 1.5f).fold)
        assertNull(computeIosFoldLayout(flatLandscapeHinge, 0, 0, 2853, 2007, FoldMode.ALWAYS, true, 1.5f).fold)

        // Flat unfolded portrait (horizontal hinge) uses Tabletop split with safe-area offset respected.
        val flatPortraitHinge = IosHingeState(
            present = true,
            closed = false,
            halfOpened = false,
            hasDivision = true,
            horizontal = true,
            left = 0, top = 1366, right = 2007, bottom = 1486,
        )
        val flatPort = computeIosFoldLayout(flatPortraitHinge, stageX = 0, stageY = 60, stageW = 2007, stageH = 2793, FoldMode.HALF_OPEN, true, 1.5f)
        assertEquals(FoldPosture(FoldPosture.Kind.TABLETOP, 1306, 1426), flatPort.fold)
        assertTrue(flatPort.tabletop)
        assertFalse(flatPort.touchUpright)
        assertNull(computeIosFoldLayout(flatPortraitHinge, 0, 0, 2007, 2853, FoldMode.OFF, true, 1.5f).fold)
    }
}
