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

    /** The HUD covers START while a finger holds A: the windows after START in the list are the next buttons' then, and A's
     * own must stay A's (it went to the next one, so the finger pressed a button nobody touched: FireRed's HELP by itself). */
    @Test fun aWindowWithAFingerInItNeverBecomesAnotherButtons() {
        val have = listOf("L", "R", "FF", "A", "B", "START")
        val match = TouchInputWindows.matchPads(have, listOf(false, false, false, true, false, false), listOf("L", "FF", "A", "B", "START"))
        assertEquals(2, match.to[3])   // A's window on A
        assertEquals(TouchInputWindows.MATCH_REMOVE, match.to[1])
        assertEquals(listOf(0, TouchInputWindows.MATCH_REMOVE, 1, 2, 3, 4), match.to.toList())
        assertTrue(match.add.isEmpty())
        assertFalse(match.waiting)
    }

    /** The button itself moved under the finger: its window waits for the finger to lift, the new place gets one meanwhile. */
    @Test fun aHeldWindowWaitsForItsFingerToLift() {
        val have = listOf("L", "A", "B")
        val held = TouchInputWindows.matchPads(have, listOf(false, true, false), listOf("L", "A moved", "B"))
        assertEquals(listOf(0, TouchInputWindows.MATCH_KEEP, 2), held.to.toList())
        assertEquals(listOf(1), held.add)
        assertTrue(held.waiting)
        // Moving on (a DS battle's strip, every few frames): the same two windows serve, none added each time.
        val next = TouchInputWindows.matchPads(have + "A moved", listOf(false, true, false, false), listOf("L", "A moved again", "B"))
        assertEquals(listOf(0, TouchInputWindows.MATCH_KEEP, 2, 1), next.to.toList())
        assertTrue(next.add.isEmpty())
        val lifted = TouchInputWindows.matchPads(have + "A moved", List(4) { false }, listOf("L", "A moved", "B"))
        assertEquals(listOf(0, TouchInputWindows.MATCH_REMOVE, 2, 1), lifted.to.toList())
        assertFalse(lifted.waiting)
    }

    @Test fun windowsWithNoFingerAreMovedNotRemade() {
        val match = TouchInputWindows.matchPads(listOf("a", "b"), listOf(false, false), listOf("c", "d", "e"))
        assertEquals(listOf(0, 1), match.to.toList())
        assertEquals(listOf(2), match.add)
    }
}
