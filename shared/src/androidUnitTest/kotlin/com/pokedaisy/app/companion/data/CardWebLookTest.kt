package com.pokedaisy.app.companion.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/** The website's card picture: the CARD tab's card, its badges alone and the map head, laid out in one picture. */
class CardWebLookTest {
    private fun card(key: String, cfg: NativeConfig) = readTrainerCard(FixtureMemoryReader.load(key), cfg)!!

    private fun art(path: String, style: CardStyle): TrainerCardArt.Art {
        val rom = File(path).takeIf { it.isFile }?.readBytes()
        assumeTrue("no ROM at $path", rom != null)
        val found = RomArt.find(rom!!)
        return TrainerCardArt.art(style) { found[it] }!!
    }

    private fun part(look: CardWebLook.Look, r: List<Int>): RomArt.Image {
        val out = RomArt.Image(r[2], r[3])
        for (y in 0 until r[3]) look.image.argb.copyInto(out.argb, y * r[2], (r[1] + y) * look.image.width + r[0], (r[1] + y) * look.image.width + r[0] + r[2])
        return out
    }

    private fun cropped(img: RomArt.Image): List<Int> {
        val (l, t, r, b) = TrainerCardArt.cardBounds(img).toList()
        return (t until b).flatMap { y -> (l until r).map { x -> img.argb[y * img.width + x] } }
    }

    private fun check(look: CardWebLook.Look, art: TrainerCardArt.Art, c: TrainerCardInfo, name: String) {
        File("build/card-web-look").apply { mkdirs() }.resolve("$name.png").writeBytes(look.image.png())
        // Its parts as the app sends them, for a look at the website's drawing of it (gameLook's parts).
        File("build/card-web-look/$name.json").writeText(look.parts.entries.joinToString(",", "{", "}") { (k, v) -> "\"$k\":$v" })
        // The front and back are the CARD tab's, pixel for pixel.
        assertEquals(cropped(TrainerCardArt.render(art, c, false, backdrop = false)), part(look, look.parts.getValue("front")).argb.toList())
        assertEquals(cropped(TrainerCardArt.render(art, c, true, backdrop = false)), part(look, look.parts.getValue("back")).argb.toList())
        // Eight badges, each a 16 x 16 with a see-through background, inside the picture.
        val badges = look.parts.getValue("badges").chunked(4)
        assertEquals(8, badges.size)
        for (b in badges) {
            assertEquals(listOf(16, 16), b.subList(2, 4))
            val img = part(look, b)
            assertTrue("a badge has a see-through corner", img.argb[0] == 0)
            assertTrue("a badge has pixels", img.argb.count { it != 0 } > 40)
        }
        for ((_, r) in look.parts) for (q in r.chunked(4)) assertTrue(q[0] + q[2] <= look.image.width && q[1] + q[3] <= look.image.height)
        assertEquals(c.badges, look.badges)
        // The badges alone for friends: a sprite sheet's row, badge i in the middle of cell i, the same pixels.
        val strip = look.badgeStrip!!
        assertEquals(1024, strip.width); assertEquals(32, strip.height)
        badges.forEachIndexed { i, b ->
            val want = part(look, b).argb.toList()
            val got = (0 until 16).flatMap { y -> (0 until 16).map { x -> strip.argb[(8 + y) * strip.width + i * 32 + 8 + x] } }
            assertEquals("badge $i", want, got)
        }
    }

    @Test fun `FireRed - the card, its badges and the head`() {
        val art = art(RomFileReader.FIRERED_REV1_PATH, CardStyle.KANTO)
        val c = card("firered_vanilla", NATIVE_FIRERED_REV1)
        val head = RomArt.Image(16, 16, IntArray(256) { 0xFF102030.toInt() })
        val look = CardWebLook.build(c, art, head)!!
        check(look, art, c, "firered")
        val h = look.parts.getValue("head")
        assertEquals(listOf(16, 16), h.subList(2, 4))
        assertEquals(0xFF102030.toInt(), part(look, h).argb[0])
        assertTrue(look.image.width <= CardWebLook.MAX_SIDE && look.image.height <= CardWebLook.MAX_SIDE)
    }

    @Test fun `Emerald - the card and its badges, no head`() {
        val art = art(RomFileReader.EMERALD_PATH, CardStyle.HOENN)
        val c = card("emerald_vanilla", NATIVE_EMERALD_RETAIL)
        val look = CardWebLook.build(c, art)!!
        check(look, art, c, "emerald")
        assertNull(look.parts["head"])
    }

    @Test fun `a card and art of another style give nothing`() {
        val art = art(RomFileReader.EMERALD_PATH, CardStyle.HOENN)
        val c = card("firered_vanilla", NATIVE_FIRERED_REV1)
        assertNull(CardWebLook.build(c, art))
        assertNotNull(CardWebLook.build(card("emerald_vanilla", NATIVE_EMERALD_RETAIL), art))
    }
}
