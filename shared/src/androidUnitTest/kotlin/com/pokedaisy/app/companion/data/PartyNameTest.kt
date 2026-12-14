package com.pokedaisy.app.companion.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The names the PARTY tab and its summary print (see [MonView.shownName]). */
class PartyNameTest {
    private fun mon(name: String, nickname: String? = null) =
        MonView(25, name, 10, 20, 20, "", listOf("Electric"), null, nickname = nickname)

    @Test
    fun `a stored nickname replaces the species name`() {
        assertEquals("Sparky", mon("PIKACHU", "Sparky").shownName)
        assertTrue(mon("PIKACHU", "Sparky").renamed)
    }

    @Test
    fun `no nickname, or the species' own, leaves the species name showing`() {
        assertEquals("PIKACHU", mon("PIKACHU").shownName)
        assertFalse(mon("Pikachu", "PIKACHU").renamed)
    }

    @Test
    fun `a translated ROM's unreadable nickname shows the species`() {
        assertEquals("PIKACHU", mon("PIKACHU", "IoÉ↑Ès").shownName)
        assertEquals("PIKACHU", mon("PIKACHU", "?????").shownName)
    }

    /** A translated ROM's own character set decodes as Latin-1 leftovers, "?" and U+FFFD, never as text. */
    @Test
    fun `junk is not text`() {
        assertFalse("IoÉ↑Ès".readsAsText())
        assertFalse("ÎoÉ↑Ès".readsAsText())
        assertFalse("?????".readsAsText())
        assertFalse("��".readsAsText())
        assertFalse("".readsAsText())
        assertFalse("   ".readsAsText())
    }

    /** A real name reads as text, whatever its script, and one odd letter in a long name isn't junk. */
    @Test
    fun `real names are text`() {
        assertTrue("Marill".readsAsText())
        assertTrue("Sparky".readsAsText())
        assertTrue("小丸".readsAsText())
        assertTrue("Évoli".readsAsText())
        assertTrue("abcdefÉ".readsAsText())
    }
}
