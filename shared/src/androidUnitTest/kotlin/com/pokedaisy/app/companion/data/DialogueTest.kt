package com.pokedaisy.app.companion.data

import java.io.File
import okio.Path.Companion.toOkioPath
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/** The dialogue reader over a made-up game: FireRed's addresses, our own words. */
class DialogueTest {
    /** The few places the reader looks at, as the game has them. */
    private class Game(val at: DialogueAddresses = DialogueAddresses(0x02020034, 0x020204B4, 0x02021D18, 0x0202298C)) : MemoryReader {
        val blocks = listOf(0x02000000L to ByteArray(0x40000), 0x04000000L to ByteArray(0x60), 0x05000000L to ByteArray(0x400), 0x06000000L to ByteArray(0x18000))

        override fun readCoreMemory(addr: Long, size: Int): ByteArray {
            val (base, b) = blocks.first { addr in it.first until it.first + it.second.size }
            return b.copyOfRange((addr - base).toInt(), (addr - base).toInt() + size)
        }

        fun put(addr: Long, vararg v: Int) {
            val (base, b) = blocks.first { addr in it.first until it.first + it.second.size }
            v.forEachIndexed { i, x -> b[(addr - base).toInt() + i] = x.toByte() }
        }
        fun put16(addr: Long, v: Int) = put(addr, v and 0xFF, v shr 8)

        fun text(bytes: ByteArray) = put(at.text, *IntArray(bytes.size) { bytes[it].toInt() })

        fun battleText(bytes: ByteArray) = put(at.battleText, *IntArray(300) { if (it < bytes.size) bytes[it].toInt() else 0 })

        /** A battle's question: printed whole into window 1 by the printer every window shares. */
        fun asked(pos: Int, window: Int = 1) {
            val p = at.battleText + pos
            put(at.printers - 0x24, (p and 0xFF).toInt(), (p shr 8 and 0xFF).toInt(), (p shr 16 and 0xFF).toInt(), (p shr 24).toInt(), window, 2, 2, 2)
            put(at.printers - 0x24 + 0x0B, 2, 0x10, 0x6F)
        }

        /** The battle's background 0: 32 x 64 cells, both its text windows on it, scrolled down [y]. */
        fun battle(y: Int) {
            put16(0x04000008L, 0x9800)
            put(at.windows, 0, 2, 15, 27, 4, 0, 0x90, 0)
            put(at.windows + 12, 0, 2, 35, 14, 4, 0, 0xFC, 1)
            for (r in 0 until 4) {
                for (c in 0 until 27) put16(0x0600C000L + ((15 + r) * 32 + 2 + c) * 2, 0x90 + r * 27 + c)
                for (c in 0 until 14) put16(0x0600C000L + ((35 + r) * 32 + 2 + c) * 2, 0x1FC + r * 14 + c)
            }
            put16(0x04000012L, y)
        }

        fun printer(pos: Int, active: Boolean = true, state: Int = 0, scroll: Int = 0, window: Int = 0, text: Long = at.text) {
            val p = text + pos
            put(at.printers, (p and 0xFF).toInt(), (p shr 8 and 0xFF).toInt(), (p shr 16 and 0xFF).toInt(), (p shr 24).toInt(), window)
            put(at.printers + 0x0C, 0x20, 0x31)
            put(at.printers + 0x1B, if (active) 1 else 0, state)
            put(at.printers + 0x1F, scroll)
        }

        /** The box's window on the background's map, or off it. */
        fun box(up: Boolean) {
            for (r in 0 until 4) for (c in 0 until 26) put16(0x06000000L + 31 * 0x800 + ((15 + r) * 32 + 2 + c) * 2, if (up) 0xF198 + r * 26 + c else 0xF000)
        }

        init {
            put(at.windows, 0, 2, 15, 26, 4, 15, 0x98, 0x01)
            put16(0x04000000L, 0x7F60)
            put16(0x04000008L, 31 shl 8)
            put16(0x05000000L + 15 * 32 + 2, 0x7FFF)
            put16(0x05000000L + 15 * 32 + 4, 0x001F)
        }
    }

    private fun enc(s: String): ByteArray {
        val out = ArrayList<Byte>()
        for (c in s) out += when (c) {
            '\n' -> 0xFE; '|' -> 0xFB; '~' -> 0xFA; '^' -> 0xFC; ' ' -> 0; '.' -> 0xAD
            in 'A'..'Z' -> 0xBB + (c - 'A')
            in 'a'..'z' -> 0xD5 + (c - 'a')
            else -> c.code   // a control code's bytes
        }.toByte()
        return (out + 0xFF.toByte()).toByteArray()
    }

    @Test fun `a message is read letter by letter once its box is up`() {
        val g = Game()
        val r = DialogueReader(g.at, g)
        g.text(enc("Hello there.\nA fine day."))
        g.printer(0)
        assertNull("the box isn't up yet", r.read())
        g.box(true)
        g.printer(5)
        val f = r.read()!!
        assertEquals(listOf("Hello there.", "A fine day."), f.message.lines.map { it.text })
        assertArrayEquals(intArrayOf(5, 0), f.shown)
        assertEquals(listOf(16, 120, 208, 32), listOf(f.x, f.y, f.w, f.h))
        assertEquals(0xFFFFFFFF.toInt(), f.palette[f.paper])
        assertEquals(0xFFFF0000.toInt(), f.palette[f.message.lines[0].inks[0].toInt()])
        assertNull(f.arrow)
        g.printer(13 + 4)
        assertArrayEquals(intArrayOf(12, 4), r.read()!!.shown)
    }

    @Test fun `a page stays up until the button, then the next one starts empty`() {
        val g = Game().apply { box(true) }
        val r = DialogueReader(g.at, g)
        g.text(enc("One.|Two."))
        g.printer(5, state = 2)
        r.read()!!.let { assertEquals(0, it.page); assertArrayEquals(intArrayOf(4), it.shown); assertNotNull(it.arrow) }
        g.printer(5)
        r.read()!!.let { assertEquals(1, it.page); assertArrayEquals(intArrayOf(0), it.shown); assertNull(it.arrow) }
    }

    @Test fun `the game's own arrow is read from the box while it waits`() {
        val g = Game().apply { box(true) }
        val r = DialogueReader(g.at, g)
        g.text(enc("One.|Two."))
        g.printer(5, state = 2)
        g.put(g.at.printers + 8, 22, 1)
        // Window pixels (23, 3) and (24, 3): the last of tile 2 and the first of tile 3, two to a byte, the left one low.
        g.put(0x06000000L + (0x198 + 2) * 32 + 3 * 4 + 3, 0x51)
        g.put(0x06000000L + (0x198 + 3) * 32 + 3 * 4, 0x16)
        val a = r.read()!!.arrow!!
        assertEquals(1, a.y)
        assertEquals(listOf(1, 5, 6, 1), a.pixels.slice(2 * DialogueArrow.W until 2 * DialogueArrow.W + 4).map { it.toInt() })
        g.printer(5)
        assertNull(r.read()!!.arrow)
    }

    @Test fun `a third line scrolls the first away`() {
        val g = Game().apply { box(true) }
        val r = DialogueReader(g.at, g)
        g.text(enc("Aa\nBb~Cc"))
        g.printer(6, state = 3)
        r.read()!!.let { assertEquals(0, it.top); assertNotNull(it.arrow); assertArrayEquals(intArrayOf(2, 2, 0), it.shown) }
        g.printer(6, state = 4, scroll = 9)
        r.read()!!.let { assertEquals(1, it.top); assertEquals(9, it.scroll) }
        g.printer(8)
        r.read()!!.let { assertEquals(1, it.top); assertEquals(0, it.scroll); assertArrayEquals(intArrayOf(2, 2, 2), it.shown) }
    }

    @Test fun `the box stays read after the last letter, until it closes`() {
        val g = Game().apply { box(true) }
        val r = DialogueReader(g.at, g)
        g.text(enc("Bye."))
        g.printer(2)
        assertNotNull(r.read())
        g.printer(5, active = false)
        // The buffer is used for something else meanwhile: the message printed is the one shown.
        g.text(enc("Other words"))
        repeat(20) { assertEquals("Bye.", r.read()!!.message.lines[0].text) }
        g.box(false)
        assertNull(r.read())
        g.box(true)
        assertNull("a box put up again by something else", r.read())
    }

    @Test fun `a text printed at once is read too`() {
        val g = Game().apply { box(true) }
        val r = DialogueReader(g.at, g)
        g.printer(0, active = false)
        assertNull(r.read())
        g.text(enc("All of it."))
        g.printer(11, active = false)
        assertArrayEquals(intArrayOf(10), r.read()!!.shown)
        g.text(enc("Some more."))
        g.printer(4, active = false)
        assertNull("not at that text's end: another one was printed", r.read())
    }

    @Test fun `a battle's message is read from its own text`() {
        val g = Game().apply { battle(0) }
        val r = DialogueReader(g.at, g)
        g.battleText(enc("It fell asleep."))
        g.put(g.at.printers + 6, 2, 2)
        g.put(g.at.printers + 0x0B, 2)
        g.printer(4, text = g.at.battleText)
        val f = r.read()!!
        assertArrayEquals(intArrayOf(4), f.shown)
        assertEquals(listOf(16, 120, 216, 32), listOf(f.x, f.y, f.w, f.h))
        assertEquals(listOf(2, 2, 16), listOf(f.textX, f.textY, f.pitch))
        // Its menus are the same background scrolled down: the message is still on the map, off the screen.
        g.put16(0x04000012L, 160)
        assertNull(r.read())
    }

    @Test fun `a battle's question is read once its window is scrolled to`() {
        val g = Game().apply { battle(0) }
        val r = DialogueReader(g.at, g)
        r.read()
        g.battleText(enc("What will\nit do."))
        g.asked(17)
        assertNull("not scrolled to yet", r.read())
        // The moves are printed next, through the same printer and text.
        g.battleText(enc("Other"))
        g.asked(6, window = 3)
        g.put16(0x04000012L, 160)
        val f = r.read()!!
        assertEquals(listOf("What will", "it do."), f.message.lines.map { it.text })
        assertEquals(listOf(16, 120, 112, 32), listOf(f.x, f.y, f.w, f.h))
        assertArrayEquals(intArrayOf(9, 6), f.shown)
        g.put16(0x04000012L, 320)
        assertNull("the moves' own page", r.read())
    }

    @Test fun `with the battle menu hidden the question stays up over the moves`() {
        val g = Game().apply { battle(0) }
        var hidden = 0
        val r = DialogueReader(g.at, g) { hidden }
        r.read()
        g.battleText(enc("What will\nit do."))
        g.asked(17)
        g.put16(0x04000012L, 160)
        assertNotNull(r.read())
        g.put16(0x04000012L, 320)
        hidden = 320
        assertEquals(listOf(16, 120, 112, 32), r.read()!!.let { listOf(it.x, it.y, it.w, it.h) })
        hidden = 0
        assertNull(r.read())
    }

    @Test fun `a window in front of the box cuts it short`() {
        val g = Game().apply { battle(0) }
        val r = DialogueReader(g.at, g)
        g.battleText(enc("It grew."))
        g.printer(9, active = false, text = g.at.battleText)
        g.printer(3, text = g.at.battleText)
        assertEquals(216, r.read()!!.visible)
        // Background 1 over columns 18 up, behind the text's and then in front of it.
        for (row in 8 until 20) for (c in 18 until 30) g.put16(0x0600E000L + (row * 32 + c) * 2, 5)
        g.put16(0x0400000AL, 0x9C00)
        assertEquals(216, r.read()!!.visible)
        g.put16(0x04000008L, 0x9801)
        assertEquals(128, r.read()!!.visible)
    }

    @Test fun `a message that ends in a page break stays up, arrow and all`() {
        val g = Game().apply { box(true) }
        val r = DialogueReader(g.at, g)
        g.text(enc("Done.|"))
        g.printer(6, state = 2)
        val arrow = r.read()!!.arrow
        assertNotNull(arrow)
        // Pressed: one more frame at work before it finds the end.
        g.printer(6, state = 0)
        r.read()!!.let { assertEquals(0, it.page); assertEquals(arrow, it.arrow) }
        g.printer(7, active = false)
        repeat(8) {
            val f = r.read()!!
            assertEquals(0, f.page)
            assertArrayEquals(intArrayOf(5), f.shown)
            assertEquals(arrow, f.arrow)
        }
    }

    @Test fun `letters put in the box round the printer are the game's to show`() {
        val g = Game().apply { box(true) }
        val r = DialogueReader(g.at, g)
        g.text(enc("Bye."))
        g.printer(2)
        r.read()
        g.printer(5, active = false)
        repeat(10) { assertNotNull(r.read()) }
        g.put(0x06000000L + 0x198 * 32 + 100, 0x55)
        assertNull(r.read())
    }

    @Test fun `a screen with that background off shows no message`() {
        val g = Game().apply { box(true) }
        val r = DialogueReader(g.at, g)
        g.text(enc("Hi."))
        g.printer(2)
        g.put16(0x04000000L, 0x7E60)
        assertNull(r.read())
        g.put16(0x04000000L, 0x7F60)
        assertNotNull(r.read())
    }

    @Test fun `another window's or another buffer's text isn't a line of dialogue`() {
        val g = Game().apply { box(true) }
        val r = DialogueReader(g.at, g)
        g.text(enc("Hi."))
        g.printer(2, window = 3)
        assertNull(r.read())
        g.printer(0x2000)
        assertNull(r.read())
    }

    @Test fun `colours are followed and what can't be drawn is left to the game`() {
        val m = DialogueMessage.parse(enc("A^\u0001\u0004B"), 2, 3)!!
        assertArrayEquals(byteArrayOf(2, 4), m.lines[0].inks)
        assertEquals("AB", m.lines[0].text)
        assertArrayEquals("the printer's own shadow", byteArrayOf(3, 3), m.lines[0].shadows)
        val three = DialogueMessage.parse(enc("A^\u0004\u0005\u0001\u0006B^\u0003\u0007C"), 2, 3)!!.lines[0]
        assertArrayEquals(byteArrayOf(2, 5, 5), three.inks)
        assertArrayEquals(byteArrayOf(3, 6, 7), three.shadows)
        assertNull("a layout code", DialogueMessage.parse(enc("A^\u0013\u0020B"), 2, 3))
        assertNull("a button icon", DialogueMessage.parse(byteArrayOf(0xBB.toByte(), 0xF8.toByte(), 0, 0xFF.toByte()), 2, 3))
        assertNull("no end", DialogueMessage.parse(byteArrayOf(0xBB.toByte()), 2, 3))
    }

    @Test fun `the ink a message starts in is its own, whatever its words change to`() {
        assertEquals(8, DialogueMessage.parse(enc("AB"), 8, 3)!!.ink)
        assertEquals("the printer is before the colour", 8, DialogueMessage.parse(enc("A^\u0001\u0004B"), 8, 3, at = 1)!!.ink)
        assertEquals("past it, its ink is the word's", -1, DialogueMessage.parse(enc("A^\u0001\u0004B"), 4, 3, at = 5)!!.ink)
    }

    @Test fun `the same words printed anew are another message`() {
        val g = Game()
        val r = DialogueReader(g.at, g)
        g.text(enc("AB CD"))
        g.box(true)
        g.printer(1)
        val first = r.read()!!.message
        g.printer(3)
        assertTrue(first === r.read()!!.message)
        g.printer(1)
        assertFalse(first === r.read()!!.message)
    }

    @Test fun `found by the engine's code, and nowhere else`() {
        assertNull(DialogueAddresses.find(LittleEndianBytes(ByteArray(0x10000))))
        val roms = mapOf(
            "Pokemon - FireRed Version (USA, Europe) (Rev 1).gba" to 0x02021D18L, "Pokemon - FireRed Version (USA).gba" to 0x02021D18L,
            "Pokemon - Version Rouge Feu (France).gba" to 0x02021D18L, "Pokemon Unbound (v2.1.1.1).gba" to 0x02021D18L,
            "Pokemon Radical Red (v4.1).gba" to 0x02021D18L,
            "Pokemon - Emerald Version (USA, Europe).gba" to 0x02021FC4L, "Pokemon - Smaragd-Edition (Germany).gba" to 0x02021FC4L,
            // Its own RAM, gcc's build, another text engine.
            "Pokemon R.O.W.E. (v2.1.9.1 Experimental).gba" to null, "Pokemon Lazarus (v2.0).gba" to null,
            "Pokemon - Ruby Version (USA, Europe) (Rev 1).gba" to null,
        ).mapNotNull { (n, want) -> File(RETAIL_ROM_DIR, n).takeIf { it.isFile }?.let { Triple(n, it.toOkioPath(), want) } }
        assumeTrue("no ROMs", roms.isNotEmpty())
        for ((n, f, want) in roms) assertEquals(n, want, DialogueAddresses.find(f)?.text)
    }
}
