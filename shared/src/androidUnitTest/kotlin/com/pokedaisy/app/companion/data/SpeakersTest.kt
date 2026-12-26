package com.pokedaisy.app.companion.data

import org.junit.Assert.assertEquals
import org.junit.Test

/** READ ALOUD's voices: who says a box. Made-up words, the games' own marks. */
class SpeakersTest {
    /** Emerald's selected person: the slot, and the sprite in it. */
    private class Field(var slot: Int = 0, val sprites: Map<Int, Int> = emptyMap()) : MemoryReader {
        override fun readCoreMemory(addr: Long, size: Int): ByteArray = when (addr) {
            Speakers.SELECTED -> byteArrayOf(slot.toByte())
            else -> {
                val o = (addr - Speakers.OBJECT_EVENTS).toInt()
                check(size == 1 && o % Speakers.OBJECT_SIZE == Speakers.GRAPHICS) { "read at ${addr.toString(16)}" }
                byteArrayOf((sprites[o / Speakers.OBJECT_SIZE] ?: 0).toByte())
            }
        }
    }

    private fun message(ink: Int = -1) = DialogueMessage(emptyList(), ink)
    private fun fireRed() = Speakers(DialogueLetters.FIRERED, Field())
    private fun emerald(field: Field, own: Boolean = true) = Speakers(DialogueLetters.EMERALD, field) { own }

    @Test fun `FireRed prints men in blue and women in red`() {
        val s = fireRed()
        assertEquals(Speaker.MALE, s.of(message(8), listOf("Hi!")))
        assertEquals(Speaker.FEMALE, s.of(message(4), listOf("Hi!")))
        assertEquals("a sign", Speaker.OTHER, s.of(message(2), listOf("TOWN MAP")))
        assertEquals("not known", Speaker.OTHER, s.of(message(-1), listOf("Hi!")))
    }

    @Test fun `a name wins, and holds for the message's next boxes`() {
        val s = fireRed()
        val m = message(8)
        assertEquals(Speaker.MALE, s.of(m, listOf("Welcome!")))
        assertEquals(Speaker.FEMALE, s.of(m, listOf("MOM: You're here!")))
        assertEquals(Speaker.FEMALE, s.of(m, listOf("Come in.")))
        assertEquals(Speaker.MALE, s.of(m, listOf("Oh!", "OAK: Hello.")))
        assertEquals("the next message starts over", Speaker.MALE, s.of(message(8), listOf("Bye!")))
    }

    @Test fun `a colon alone names nobody`() {
        assertEquals(null, Speakers.byName("Remember: be kind."))
        assertEquals(null, Speakers.byName("HOURS: 9 to 5"))
        assertEquals(null, Speakers.byName(": odd"))
        assertEquals("someone, but who", Speaker.OTHER, Speakers.byName("GUIDE: This way."))
        assertEquals(Speaker.MALE, Speakers.byName("PROF. BIRCH: Hi!"))
    }

    @Test fun `Emerald goes by the sprite of whoever was talked to`() {
        val man = 19
        val woman = 16
        val sign = 59
        val field = Field(sprites = mapOf(0 to 0, 3 to man, 4 to woman, 5 to sign))
        val s = emerald(field)
        assertEquals("nobody: the player's own slot isn't a speaker", Speaker.OTHER, s.of(message(2), listOf("A sign.")))
        field.slot = 3
        assertEquals(Speaker.MALE, s.of(message(2), listOf("Hi!")))
        field.slot = 4
        val m = message(2)
        assertEquals(Speaker.FEMALE, s.of(m, listOf("Hi!")))
        field.slot = 0
        assertEquals("the same message", Speaker.FEMALE, s.of(m, listOf("Bye!")))
        field.slot = 5
        assertEquals("a thing", Speaker.OTHER, s.of(message(2), listOf("Found it!")))
        field.slot = 200
        assertEquals("no such slot", Speaker.OTHER, s.of(message(2), listOf("Hm.")))
    }

    @Test fun `a hack with sprites of its own goes by names alone`() {
        val s = emerald(Field(slot = 3, sprites = mapOf(3 to 19)), own = false)
        assertEquals(Speaker.OTHER, s.of(message(2), listOf("Hi!")))
        assertEquals(Speaker.FEMALE, s.of(message(2), listOf("MOM: Hi!")))
    }

    @Test fun `no sprite is both`() {
        for (id in 0..255) Speakers.bySprite(id)
        assertEquals(Speaker.OTHER, Speakers.bySprite(240))
        assertEquals(Speaker.MALE, Speakers.bySprite(219))
        assertEquals(Speaker.FEMALE, Speakers.bySprite(215))
    }
}
