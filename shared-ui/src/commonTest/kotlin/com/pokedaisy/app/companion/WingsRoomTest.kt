package com.pokedaisy.app.companion

import com.pokedaisy.app.companion.ui.WingsRoom
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** HUD > LAYOUT > WINGS: where the game goes so the wings have room. */
class WingsRoomTest {
    private val wing = WingsRoom.minWingPx(3)

    @Test fun sixteenByNineGivesTheGameFourFifthsOfTheHeight() {
        val r = assertNotNull(WingsRoom.gameRect(1920, 1080, 1.5f, wing))
        assertEquals(864, r.height)
        assertEquals(1296, r.width)
        // Centred: wings of equal width either side, bars of equal height above and below.
        assertEquals(r.left, 1920 - r.right)
        assertEquals(r.top, 1080 - r.bottom)
        assertTrue(r.left >= wing)
    }

    @Test fun aNarrowerScreenShrinksTheGameToKeepTheWings() {
        // 16:10: at 80% of the height the wings would be too narrow, so the game gives way.
        val r = assertNotNull(WingsRoom.gameRect(1280, 800, 1.5f, wing))
        assertTrue(r.left >= wing - 1)
        assertTrue(r.height < 640)
        assertTrue(r.height >= 800 * WingsRoom.MIN_SHARE)
    }

    @Test fun noRoomOnFourByThreeOrUpright() {
        assertNull(WingsRoom.gameRect(640, 480, 1.5f, wing))
        assertNull(WingsRoom.gameRect(1080, 1920, 1.5f, wing))
        assertNull(WingsRoom.gameRect(0, 0, 1.5f, wing))
    }

    @Test fun aGameBoyGameKeepsItsShape() {
        val r = assertNotNull(WingsRoom.gameRect(1920, 1080, 10f / 9f, wing))
        assertEquals(864, r.height)
        assertEquals(960, r.width)
    }

    /** A Pixel 5 held sideways (2340 x 1080 at 2.75) with the touch controls' default layout, and the wings' game box. */
    private fun phone(ds: Boolean): Triple<List<androidx.compose.ui.geometry.Rect>, androidx.compose.ui.geometry.Rect, Int> {
        val dp = 2.75f
        val w = 2340; val h = 1080
        val k = kotlin.math.round(20f * dp / 16f).toInt()
        val game = assertNotNull(WingsRoom.gameRect(w, h, 1.5f, WingsRoom.minWingPx(k)))
        val buttons = com.pokedaisy.app.companion.ui.TouchGeometry.place(TouchControlsStyle(), w.toFloat(), h.toFloat(), dp, false, ds = ds)
            .items.map { androidx.compose.ui.geometry.Rect(it.left, it.top, it.right, it.bottom) }
        return Triple(buttons, androidx.compose.ui.geometry.Rect(game.left.toFloat(), game.top.toFloat(), game.right.toFloat(), game.bottom.toFloat()), k)
    }

    @Test fun aDsGamesButtonsLeaveTheWingsRoomBetweenTheirRows() {
        val (buttons, game, k) = phone(ds = true)
        val margin = WingsRoom.marginPx(2.75f)
        assertTrue(WingsRoom.fits(buttons, 2340f, 1080f, game, margin, WingsRoom.minRoomPx(k)))
        // The right wing keeps clear of every button over it: none of them is between its top and bottom room.
        val (top, bottom) = assertNotNull(WingsRoom.clears(buttons, game.right, 2340f, 1080f, margin, WingsRoom.minRoomPx(k)))
        for (b in buttons.filter { it.right > game.right }) assertTrue(b.bottom <= top || b.top >= 1080f - bottom, "$b")
    }

    @Test fun buttonsHalfwayUpTheWingGiveWingsUp() {
        // A GBA game: A and B halfway up the right wing, FF over them - no room between the rows, so CORNERS.
        val (buttons, game, k) = phone(ds = false)
        assertFalse(WingsRoom.fits(buttons, 2340f, 1080f, game, WingsRoom.marginPx(2.75f), WingsRoom.minRoomPx(k)))
    }

    @Test fun noTouchControlsNoRoomKept() {
        assertEquals(0f to 0f, WingsRoom.clears(emptyList(), 0f, 300f, 1080f, 27f, 400f))
    }
}

