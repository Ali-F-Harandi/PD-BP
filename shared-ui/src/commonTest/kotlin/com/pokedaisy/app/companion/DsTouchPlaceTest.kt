package com.pokedaisy.app.companion

import kotlin.test.Test
import kotlin.test.assertEquals

/** DS TOUCH SCREEN's places ([DsTouchPlace.arrange]) on the Thor's bottom screen (1240 x 1080: the 4:3 touch screen 930
 * tall) and a 4:3 one with no room under the picture (the Retroid Pocket Duo's 1280 x 960). */
class DsTouchPlaceTest {
    private val bar = 147 // 56 dp at the Thor's density

    @Test
    fun thor() {
        assertEquals(DsTouchPlace.Arranged(false, 150, 0, 930), DsTouchPlace.arrange(DsTouchPlace.TOP, 1080, 930, bar))
        assertEquals(DsTouchPlace.Arranged(true, 150, 150, 930), DsTouchPlace.arrange(DsTouchPlace.BOTTOM, 1080, 930, bar))
        // Centred would leave 75 under it, short of the bar: the bar takes its 147, the screen 3 px from the top.
        assertEquals(DsTouchPlace.Arranged(false, 147, 3, 930), DsTouchPlace.arrange(DsTouchPlace.MIDDLE, 1080, 930, bar))
    }

    @Test
    fun noBar() {
        assertEquals(DsTouchPlace.Arranged(false, 0, 75, 930), DsTouchPlace.arrange(DsTouchPlace.MIDDLE, 1080, 930, 0))
        assertEquals(DsTouchPlace.Arranged(false, 0, 150, 930), DsTouchPlace.arrange(DsTouchPlace.BOTTOM, 1080, 930, 0))
        assertEquals(DsTouchPlace.Arranged(false, 0, 0, 930), DsTouchPlace.arrange(DsTouchPlace.TOP, 1080, 930, 0))
    }

    @Test
    fun roomyScreenCentres() {
        // A tall second screen: the bar is the room under the centred picture.
        assertEquals(DsTouchPlace.Arranged(false, 200, 200, 600), DsTouchPlace.arrange(DsTouchPlace.MIDDLE, 1000, 600, bar))
    }

    @Test
    fun noRoomKeepsABar() {
        for (p in listOf(DsTouchPlace.TOP, DsTouchPlace.MIDDLE)) {
            assertEquals(DsTouchPlace.Arranged(false, bar, 0, 960 - bar), DsTouchPlace.arrange(p, 960, 960, bar))
        }
        assertEquals(DsTouchPlace.Arranged(true, bar, bar, 960 - bar), DsTouchPlace.arrange(DsTouchPlace.BOTTOM, 960, 960, bar))
    }

    @Test
    fun oldPrefIdsStay() {
        assertEquals(DsTouchPlace.TOP, DsTouchPlace.of(0))
        assertEquals(DsTouchPlace.STRETCH, DsTouchPlace.of(3))
        assertEquals(DsTouchPlace.TOP, DsTouchPlace.of(99))
    }
}
