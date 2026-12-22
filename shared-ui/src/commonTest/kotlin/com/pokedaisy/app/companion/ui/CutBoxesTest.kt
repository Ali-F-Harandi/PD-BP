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

    @Test fun aFrameThatSaysSomethingKeepsItsColour() {
        val red = androidx.compose.ui.graphics.Color.Red
        assertEquals(red, cutFrameColor(listOf(red to 4f)))
        assertEquals(cutLine, cutFrameColor(OptionColors.listLayers.map { (c, w) -> c to w.toFloat() }))
        // Its own colour a little thicker, never as thick as the old layered frames.
        assertEquals(6f, cutFrameWidth(listOf(red to 20f), 3f))
    }
}
