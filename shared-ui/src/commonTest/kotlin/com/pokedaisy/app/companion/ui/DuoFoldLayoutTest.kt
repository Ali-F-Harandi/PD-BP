package com.pokedaisy.app.companion.ui

import com.pokedaisy.app.Prefs
import com.pokedaisy.app.companion.PreferenceStore
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DuoFoldLayoutTest {
    @Test
    fun sidePanelWindowOverridePreservesSavedPreference() {
        val docked = SidePanelState(enabled = true, window = false, docked = true, open = true)
        assertFalse(docked.isWindow)

        val closed = docked.withWindowOverride(true)
        assertTrue(closed.isWindow)
        assertFalse(closed.window)
        assertFalse(closed.open) // Window mode starts closed until opened by the user.

        val reopened = closed.withWindowOverride(false)
        assertFalse(reopened.isWindow)
        assertTrue(reopened.open) // Restores docked side panel automatically on unfold.
    }

    @Test
    fun bookModeControlsBelowGameUsesGapUnderTopAlignedGame() {
        val side = SidePanelState(enabled = true, book = 1311..1359, open = true, controlsBelowGame = true)
        val frames = gameScreenFrames(
            width = 2670,
            height = 1878,
            gameHeight = 874, // 1311 / 1.5
            gripHeight = 0,
            side = side,
            portrait = PortraitPanelState(enabled = false),
        )
        assertEquals(0f, frames.game.left)
        assertEquals(1311f, frames.game.right)
        assertEquals(874f, frames.game.bottom)
        assertEquals(874f, frames.controls.top)
        assertEquals(1878f, frames.controls.bottom)
        assertEquals(1311f, frames.controls.right)
        assertEquals(1359f, frames.companion.left)
        assertEquals(2670f, frames.companion.right)
    }

    @Test
    fun closedPortraitWindowModePlacesControlsBelowGame() {
        val side = SidePanelState(enabled = true, window = false, docked = true, controlsBelowGame = true)
            .withWindowOverride(true)
        val frames = gameScreenFrames(
            width = 1398,
            height = 2034,
            gameHeight = 932, // 1398 / 1.5
            gripHeight = 0,
            side = side,
            portrait = PortraitPanelState(enabled = false),
        )
        assertEquals(0f, frames.game.top)
        assertEquals(1398f, frames.game.right)
        assertEquals(932f, frames.game.bottom)
        assertEquals(932f, frames.controls.top)
        assertEquals(2034f, frames.controls.bottom)
        assertFalse(frames.companionShown)
    }

    private class Store(private val values: MutableMap<String, Any?> = mutableMapOf()) : PreferenceStore {
        override fun keys() = values.keys
        override fun contains(key: String) = key in values
        override fun getBoolean(key: String, default: Boolean) = values[key] as? Boolean ?: default
        override fun getInt(key: String, default: Int) = values[key] as? Int ?: default
        override fun getLong(key: String, default: Long) = values[key] as? Long ?: default
        override fun getFloat(key: String, default: Float) = values[key] as? Float ?: default
        override fun getString(key: String, default: String?) = values[key] as? String ?: default
        override fun write(values: Map<String, Any?>) {
            for ((k, v) in values) if (v == null) this.values.remove(k) else this.values[k] = v
        }
    }

    @Test
    fun tabletopControlsBottomDefaultRespectsHostDefaults() {
        val androidPrefs = Prefs(Store())
        assertFalse(androidPrefs.tabletopControlsBottom)

        val iosPrefs = Prefs(Store(), Prefs.Defaults(tabletopControlsBottom = true))
        assertTrue(iosPrefs.tabletopControlsBottom)
        iosPrefs.tabletopControlsBottom = false
        assertFalse(iosPrefs.tabletopControlsBottom)
    }

    @Test
    fun tabletopBottomSidesKeepsAllControlsClearOfCenterCompanion() {
        val w = 2007f
        val h = 1366f
        val margin = (w * 0.22f).toInt().toFloat() // 441px
        val placed = TouchGeometry.place(
            style = com.pokedaisy.app.companion.TouchControlsStyle(),
            w = w,
            h = h,
            dp = 3f,
            portrait = false,
            gameAspect = 1.5f,
            sideMarginPx = margin,
        )
        assertEquals(com.pokedaisy.app.companion.TouchPreset.SIDES, placed.preset)
        assertTrue(placed.items.isNotEmpty())
        for (item in placed.items) {
            val inLeft = item.right <= margin + 1f
            val inRight = item.left >= w - margin - 1f
            assertTrue(inLeft || inRight, "Button ${item.button} (${item.left}..${item.right}) overlaps center companion ($margin..${w - margin})")
        }
    }

    /** Android, 1.7.2 betas 1 to 3: a Pixel Fold turned so its fold lies across, TABLETOP CONTROLS on BOTTOM SIDES. The
     * controls lie over the companion's half there, so every touch on it is its own, but for a thumb's slack
     * at its very edge (the D-pad keeps hold of a finger that drifts a little). */
    @Test
    fun noTouchOnTheCompanionIsAButtonsInTabletopBottomSides() {
        val (w, h, dp) = Triple(1840, 2208, 2.625f)
        val frames = gameScreenFrames(w, h, 1100, 0, SidePanelState(),
            PortraitPanelState(enabled = true, hinge = 1104..1104, controlsBelowHinge = true))
        val margin = tabletopSideMargin(w)
        assertEquals(margin.toFloat(), frames.companion.left, 0f)
        assertEquals((w - margin).toFloat(), frames.companion.right, 0f)
        for (ds in listOf(false, true)) {
            val placed = TouchGeometry.place(com.pokedaisy.app.companion.TouchControlsStyle(), frames.controls.width,
                frames.controls.height, dp, portrait = false, gameAspect = 1.5f, ds = ds, sideMarginPx = margin.toFloat())
            var x = frames.companion.left + 20 * dp
            while (x < frames.companion.right - 20 * dp) {
                var y = 1f
                while (y < frames.controls.height) {
                    assertTrue(TouchGeometry.hits(placed, x, y, 10 * dp).isEmpty(), "ds=$ds: a button at $x, $y")
                    y += 20f
                }
                x += 20f
            }
        }
    }
}
