package com.pokedaisy.app.diag

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PictureWatchTest {
    @Test fun framesThatNeverReachTheScreen() {
        val w = PictureWatch(gapMillis = 60_000)   // these look seconds apart
        assertNull(w.sample(0, 0, 0, null))
        // Frames run, none shown: nothing until 5 s, then once.
        assertNull(w.sample(4_000, 240, 0, null))
        assertEquals(PictureWatch.Problem.NOT_SHOWN, w.sample(5_000, 300, 0, null))
        assertNull(w.sample(6_000, 360, 0, null))
        // Shown again, then stuck again: a second line.
        assertNull(w.sample(7_000, 420, 1, null))
        assertEquals(PictureWatch.Problem.NOT_SHOWN, w.sample(12_000, 720, 1, null))
    }

    @Test fun pausedIsNotStuck() {
        val w = PictureWatch(gapMillis = 60_000)   // these look seconds apart
        w.sample(0, 100, 50, null)
        // Nothing runs (paused, asleep): no frames to show.
        assertNull(w.sample(60_000, 100, 50, null))
    }

    @Test fun onePictureColourForLong() {
        val white = 0xFFFFFFFF.toInt()
        val w = PictureWatch(gapMillis = 60_000)   // these look seconds apart
        w.sample(0, 0, 0, white)
        assertNull(w.sample(14_000, 840, 840, white))
        assertEquals(PictureWatch.Problem.FLAT, w.sample(15_000, 900, 900, white))
        assertEquals(white, w.lastFlatColor)
        assertNull(w.sample(16_000, 960, 960, white))
        // A picture, then white again: counted from the start.
        assertNull(w.sample(17_000, 1020, 1020, null))
        assertNull(w.sample(18_000, 1080, 1080, white))
        assertNull(w.sample(30_000, 1800, 1800, white))
        assertEquals(PictureWatch.Problem.FLAT, w.sample(33_000, 1980, 1980, white))
    }

    @Test fun asleepDuringAFade() {
        val black = 0xFF000000.toInt()
        val w = PictureWatch()
        for (t in 0L..1_000L step 250) assertNull(w.sample(t, t / 16, t / 16, black))
        // The device sleeps for minutes, the game standing still, and goes on from the same black frame.
        for (t in 150_000L..151_000L step 250) assertNull(w.sample(t, 63 + (t - 150_000L) / 16 + 1, 62, black))
        // A picture that then stays black is still told, 15 s of play later.
        val told = (151_250L..170_000L step 250).firstOrNull { w.sample(it, it / 16, it / 16, black) == PictureWatch.Problem.FLAT }
        assertEquals(165_000L, told)
    }

    @Test fun aFadeIsNotFlat() {
        val w = PictureWatch(gapMillis = 60_000)   // these look seconds apart
        w.sample(0, 0, 0, 0xFF000000.toInt())
        w.sample(1_000, 60, 60, 0xFF101010.toInt())
        w.sample(2_000, 120, 120, null)
        assertNull(w.sample(20_000, 1200, 1200, null))
    }

    @Test fun flatColourSampling() {
        val wdt = 16
        val h = 8
        val px = ByteArray(wdt * h * 4) { 0xFF.toByte() }
        assertEquals(0xFFFFFFFF.toInt(), PictureWatch.flatColor(px, wdt, h, grid = 4))
        // The alpha byte doesn't count.
        px[3] = 0
        assertEquals(0xFFFFFFFF.toInt(), PictureWatch.flatColor(px, wdt, h, grid = 4))
        // One sampled pixel off: not flat. (x = 2, y = 1 is the grid's first point at 16 x 8 / 4.)
        val i = (1 * wdt + 2) * 4
        px[i] = 0
        assertNull(PictureWatch.flatColor(px, wdt, h, grid = 4))
        assertNull(PictureWatch.flatColor(ByteArray(4), wdt, h))
    }

    /** The field reads of two reports: SoulSilver's phrase picker (its touch screen lit), and a menu gone black on both. */
    @Test
    fun aDsMenuPageMayLeaveItsTopScreenPlain() {
        assertTrue(PictureWatch.plainTopPage(0x8A03))
        // HeartGold's main menu, waiting for CONTINUE; the overworld and a battle gone one colour still count as stuck.
        assertTrue(PictureWatch.plainTopPage(0x8801))
        assertFalse(PictureWatch.plainTopPage(0x8981))
        assertFalse(PictureWatch.plainTopPage(0x8805))
        assertFalse(PictureWatch.plainTopPage(0x18A03))
        assertFalse(PictureWatch.plainTopPage(0x0))
    }
}
