package com.pokedaisy.app.companion.ui

import com.pokedaisy.app.companion.data.GameKind
import com.pokedaisy.app.companion.data.activeGame
import com.pokedaisy.app.companion.ui.theme.AppView
import com.pokedaisy.app.companion.ui.theme.AppViews
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** VIEW RETRO's bordered boxes: where they apply, and which frames are the menus' own. */
class CutBoxesTest {
    private val game = activeGame
    private val inGame = OptionColors.inGame

    @BeforeTest fun retro() { AppViews.override = AppView.RETRO }
    @AfterTest fun back() {
        AppViews.override = null
        activeGame = game
        OptionColors.inGame = inGame
    }

    @Test fun inRetroButNotModernNorOnTheGameBoy() {
        assertTrue(cutBoxes)
        AppViews.override = AppView.MODERN
        assertFalse(cutBoxes)
        AppViews.override = AppView.RETRO
        OptionColors.inGame = true
        activeGame = GameKind.YELLOW
        assertFalse(cutBoxes)
        activeGame = GameKind.FIRERED
        assertTrue(cutBoxes)
    }

    /** The faint rows a box has are those the loop over them drew: one every 2 GBA pixels, clear of both cut corners. */
    @Test fun theRowsStayBetweenTheCorners() {
        for (px in listOf(1f, 2.5f, 3f, 4f)) for (height in listOf(0f, 5f, 47f, 300f, 12_345f)) {
            val cut = minOf(height * 0.2f, 3 * px)
            var drawn = 0
            while (cut + drawn * 2 * px < height - cut) drawn++
            assertEquals(drawn, cutRowCount(height, cut, px), "$height px at $px")
        }
        assertEquals(0, cutRowCount(100f, 0f, 0f))
    }

    @Test fun aFrameThatSaysSomethingKeepsItsColour() {
        val red = androidx.compose.ui.graphics.Color.Red
        assertEquals(red, cutFrameColor(listOf(red to 4f)))
        assertEquals(cutLine, cutFrameColor(OptionColors.listLayers.map { (c, w) -> c to w.toFloat() }))
        // Its own colour a little thicker, never as thick as the old layered frames.
        assertEquals(6f, cutFrameWidth(listOf(red to 20f), 3f))
    }
}
