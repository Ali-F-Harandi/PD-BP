package com.pokedaisy.app.companion.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** READ ALOUD: what's said of a message, and when. */
class SpokenLinesTest {
    private fun line(text: String, scrolled: Boolean = false) =
        DialogueLine(text, ByteArray(text.length), ByteArray(text.length), 0, IntArray(text.length), scrolled)

    private fun frame(m: DialogueMessage, page: Int = 0, top: Int = 0, battle: Boolean = false, question: Boolean = false) = DialogueFrame(
        0, 0, 208, 32, IntArray(16), 1, m, page, top, 0, IntArray(0), null, DialogueLetters.FIRERED, 0, 1, 15, battle = battle, question = question,
    )

    @Test fun `names in capitals are words, initials stay`() {
        assertEquals("Prof. Elm likes Emberpup!", SpokenLines.speakable("PROF. ELM likes EMBERPUP!"))
        assertEquals("Pokémon and Pokédex", SpokenLines.speakable("POKéMON and POKéDEX"))
        assertEquals("I lost 5 HP. A TM!", SpokenLines.speakable("I lost 5 HP. A TM!"))
        assertEquals("Wait... what?", SpokenLines.speakable("Wait… … …  what?"))
        assertEquals("what?", SpokenLines.speakable("… what?"))
        assertNull(SpokenLines.speakable("… … …"))
        assertEquals("Hello there! Glad to meet you!", SpokenLines.speakable("Hello, there! Glad to meet you!"))
        assertEquals("If you like, come with me.", SpokenLines.speakable("If you like, come with me."))
    }

    @Test fun `each box is said once, as it opens`() {
        val m = DialogueMessage(listOf(listOf(line("One"), line("two."), line("Three.", scrolled = true)), listOf(line("Four."))))
        val s = SpokenLines()
        assertTrue(s.read(frame(m)))
        assertEquals("One two.", s.line?.text)
        assertFalse(s.read(frame(m)))
        assertTrue(s.read(frame(m, top = 1)))
        assertEquals("Three.", s.line?.text)
        assertTrue(s.read(frame(m, page = 1)))
        assertEquals("Four.", s.line?.text)
        repeat(5) { assertFalse("a blink", s.read(null)) }
        assertFalse(s.read(frame(m, page = 1)))
        repeat(5) { assertFalse(s.read(null)) }
        assertTrue("closed", s.read(null))
        assertNull(s.line)
        assertTrue("the same words again", s.read(frame(m)))
    }

    @Test fun `each language has its own short forms and signs`() {
        fun say(l: SpokenLanguage, text: String) = SpokenLines.speakable(text, l)
        assertEquals("Mondkatze hat 5 KP!", say(SpokenLanguage.GERMAN, "MONDKATZE hat 5 KP!"))
        assertEquals("Il perd 5 PV!", say(SpokenLanguage.FRENCH, "Il perd 5 PV!"))
        assertEquals("¡Pierde 5 PS!", say(SpokenLanguage.SPANISH, "¡Pierde 5 PS!"))
        assertEquals("Perde 5 PS!", say(SpokenLanguage.ITALIAN, "Perde 5 PS!"))
        assertEquals("Lost 5 Ps!", say(SpokenLanguage.ENGLISH, "Lost 5 PS!"))
        assertEquals("Mondkatze weiblich", say(SpokenLanguage.GERMAN, "MONDKATZE♀"))
        assertEquals("Oui, merci!", say(SpokenLanguage.FRENCH, "Oui, merci!"))
        assertEquals("École", say(SpokenLanguage.FRENCH, "ÉCOLE"))
        assertEquals(SpokenLanguage.GERMAN, SpokenLanguage.ofCart("BPED"))
        assertNull("no Japanese voice", SpokenLanguage.ofCart("BPEJ"))
        assertNull(SpokenLanguage.ofCart(null))
    }

    @Test fun `a battle's messages are said where they're asked for, never its question`() {
        val s = SpokenLines(battles = { true })
        assertTrue(s.read(frame(DialogueMessage(listOf(listOf(line("EMBERPUP used"), line("GUST!")))), battle = true)))
        assertEquals("Emberpup used Gust!", s.line?.text)
        assertTrue(s.line!!.battle)
        assertEquals(Speaker.OTHER, s.line?.speaker)
        val asks = frame(DialogueMessage(listOf(listOf(line("What will"), line("EMBERPUP do?")))), battle = true, question = true)
        repeat(5) { assertFalse(s.read(asks)) }
        assertTrue("the message has closed", s.read(asks))
        assertNull(s.line)
        assertFalse(s.read(asks))
    }

    @Test fun `a battle's messages are left out`() {
        val s = SpokenLines()
        assertFalse(s.read(frame(DialogueMessage(listOf(listOf(line("Go!")))), battle = true)))
        assertNull(s.line)
    }

    @Test fun `each box says who is talking`() {
        val none = object : MemoryReader { override fun readCoreMemory(addr: Long, size: Int) = ByteArray(size) }
        val s = SpokenLines(Speakers(DialogueLetters.FIRERED, none))
        val m = DialogueMessage(listOf(listOf(line("Hello.")), listOf(line("DAISY: Tea?"))), ink = 8)
        s.read(frame(m))
        assertEquals(Speaker.MALE, s.line?.speaker)
        s.read(frame(m, page = 1))
        assertEquals(Speaker.FEMALE, s.line?.speaker)
    }
}
