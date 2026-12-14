package com.pokedaisy.app

import com.pokedaisy.app.companion.TouchButton
import com.pokedaisy.app.companion.TouchControlsStyle
import com.pokedaisy.app.companion.ui.TouchGeometry
import com.pokedaisy.app.companion.ui.TouchHitModel
import com.pokedaisy.app.companion.ui.simulateTouchStage
import com.pokedaisy.app.companion.ui.touchHits
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TouchInputWindowsTest {
    /** A phone held sideways (1080 x 2400 at 2.625), a DS game: X / Y beside A / B, START under them. */
    private fun phone(): TouchGeometry.Placed {
        val dp = 2.625f
        val stage = simulateTouchStage(2400f, 1080f, dp)
        return TouchGeometry.place(TouchControlsStyle(), stage.area.width, stage.area.height, dp, stage.portrait, ds = true)
    }

    @Test fun oneWindowPerButtonNeverABoxRoundSeveral() {
        val p = phone()
        val windows = TouchInputWindows.reaches(TouchHitModel(p, null, false), p.w.toInt(), p.h.toInt())
        assertEquals(p.items.size, windows.size)
        // Above START, level with X: in the box round START and A / B / X / Y (where the HUD's COMPANION sat, a Discord
        // report on 1.7.0-beta.3), yet no button's. No window may take a tap there.
        val start = p.item(TouchButton.START)!!
        val x = p.item(TouchButton.X)!!
        val px = start.cx
        val py = x.cy
        assertEquals(0, touchHits(TouchHitModel(p, null, false), floatArrayOf(px), floatArrayOf(py), 1).held)
        assertFalse(windows.any { px >= it.left && px < it.right && py >= it.top && py < it.bottom })
    }

    @Test fun everyButtonsMiddleIsInAWindowThatPressesIt() {
        val p = phone()
        val model = TouchHitModel(p, null, false)
        val windows = TouchInputWindows.reaches(model, p.w.toInt(), p.h.toInt())
        for (item in p.items) {
            val cx = item.cx.coerceIn(0f, p.w - 1)
            val cy = item.cy.coerceIn(0f, p.h - 1)
            assertTrue("${item.button}", windows.any { cx >= it.left && cx < it.right && cy >= it.top && cy < it.bottom })
        }
    }
}
