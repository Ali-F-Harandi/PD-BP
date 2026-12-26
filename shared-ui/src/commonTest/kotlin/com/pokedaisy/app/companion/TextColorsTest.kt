package com.pokedaisy.app.companion

import com.pokedaisy.app.companion.data.ScreenTextRun
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TextColorsTest {
    private fun run(text: String, x: Int, y: Int, w: Int, ink: Int = 0xFF606060.toInt(), shadow: Int = 0xFFD0D0C8.toInt()) =
        ScreenTextRun(x, y, w, x + w, 9, 7, 11, ink, shadow, text)

    @Test fun readyPairsAreHighContrast() {
        for (c in TextColors.entries) c.pair?.let { assertTrue(it.contrast!! >= 7.0, c.label) }
        assertEquals(21.0, TextColors.contrast(TextPair.WHITE, TextPair.BLACK), 0.01)
        assertTrue(TextPair(TextColors.CREAM, TextColors.DARK_BLUE).contrast!! >= 7.0)
    }

    @Test fun warnsAboutAPairThatIsHardToRead() {
        assertTrue(TextPair(0xFF808080.toInt(), 0xFF707070.toInt()).hardToRead)
        assertFalse(TextPair(0xFF000000.toInt(), 0xFFFFF4D6.toInt()).hardToRead)
        // The game's own background: nothing to go by.
        assertFalse(TextPair(0xFF808080.toInt(), null).hardToRead)
    }

    @Test fun wordsOnALineShareABoxButNotAcrossAPicture() {
        val near = listOf(run("GOOD", 10, 10, 24), run("DAY", 38, 10, 18))
        assertEquals(1, TextBoxes.of(near, floatArrayOf(1f, 1f)).size)
        val far = listOf(run("NAME", 10, 10, 24), run("12", 90, 10, 12))
        assertEquals(2, TextBoxes.of(far, floatArrayOf(1f, 1f)).size)
    }

    @Test fun aListsBoxesTouchAndABarBetweenTwoTextsStaysClear() {
        val list = TextBoxes.of(listOf(run("ONE", 10, 10, 20), run("TWO", 10, 26, 24)), floatArrayOf(1f, 1f))
        assertEquals(list[1].y, list[0].bottom)
        // A level, and an HP count under it from another edge: the bar between them shows.
        val slot = TextBoxes.of(listOf(run("Lv50", 39, 10, 20), run("127/127", 46, 26, 34)), floatArrayOf(1f, 1f))
        assertTrue(slot[0].bottom < slot[1].y)
    }

    @Test fun boxesFadeWithTheScreen() {
        val fades = TextBoxes()
        assertEquals(1f, fades.strengths(listOf(run("HI", 0, 0, 10)))[0])
        // Halfway to black: ink and shadow both halved.
        assertEquals(0.5f, fades.strengths(listOf(run("HI", 0, 0, 10, 0xFF303030.toInt(), 0xFF686864.toInt())))[0], 0.02f)
        assertEquals(0f, fades.strengths(listOf(run("HI", 0, 0, 10, 0xFF000000.toInt(), 0)))[0])
        assertEquals(1f, fades.strengths(listOf(run("HI", 0, 0, 10)))[0])
        // A text that never had a shadow is all there.
        assertEquals(1f, TextBoxes().strengths(listOf(run("HI", 0, 0, 10, shadow = 0)))[0])
    }
}
