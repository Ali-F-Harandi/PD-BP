package com.pokedaisy.app.companion.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** What pk_text.c's runs read as, over made-up ones in our own words. */
class ScreenTextTest {
    private fun run(x: Int, y: Int, w: Int, right: Int, ink: Int, shadow: Int, paper: Int, codes: List<Int>) = ByteArray(ScreenText.SIZE).also { b ->
        listOf(x, y, w, right).forEachIndexed { i, v -> b[i * 2] = v.toByte(); b[i * 2 + 1] = (v shr 8).toByte() }
        listOf(9, 6, 12, codes.size).forEachIndexed { i, v -> b[8 + i] = v.toByte() }
        listOf(ink, shadow, paper).forEachIndexed { i, v -> for (k in 0 until 4) b[12 + i * 4 + k] = (v shr (8 * k)).toByte() }
        codes.forEachIndexed { i, c -> b[24 + i] = c.toByte() }
    }

    private fun letters(s: String) = s.map {
        when (it) {
            ' ' -> 0
            in 'A'..'Z' -> 0xBB + (it - 'A')
            in 'a'..'z' -> 0xD5 + (it - 'a')
            in '0'..'9' -> 0xA1 + (it - '0')
            else -> 0xBA
        }
    }

    private fun reader(vararg runs: ByteArray, box: (List<Int>) -> Unit = {}) = ScreenText { _, x, y, w, h, out ->
        box(listOf(x, y, w, h))
        runs.forEachIndexed { i, r -> r.copyInto(out, i * ScreenText.SIZE) }
        runs.size
    }

    @Test fun `a run's place, colours and words`() {
        // R, G, B from the low byte up.
        val r = reader(run(300, -2, 40, 120, 0x030201, 0x060504, 0xFFFFFF, letters("Our bag")), run(8, 9, 20, 40, 0, 0xFFFFFF, 0xFFFFFF, letters("12/ 30"))).read(null)
        assertEquals(ScreenTextRun(300, -2, 40, 120, 9, 6, 12, 0xFF010203.toInt(), 0xFF040506.toInt(), "Our bag"), r[0])
        assertFalse(r[0].number)
        assertEquals("12/ 30", r[1].text)
        assertEquals("the shadow in the paper's colour is none", 0, r[1].shadow)
        assertTrue(r[1].number)
    }

    @Test fun `the same picture is the same list`() {
        val text = reader(run(1, 2, 3, 4, 0, 0, 0, letters("Map")))
        assertSame(text.read(null), text.read(null))
    }

    @Test fun `signs without a letter of ours stay the game's`() {
        assertNotNull(ScreenText.glyph(0xBB))
        assertEquals("Lv", ScreenText.glyph(0x34))
        assertEquals("é", ScreenText.glyph(0x1B))
        for (code in listOf(0x00, 0x79, 0xB5, 0xB6, 0xB7, 0xEF, 0xFF)) assertNull(code.toString(16), ScreenText.glyph(code))
    }
}
