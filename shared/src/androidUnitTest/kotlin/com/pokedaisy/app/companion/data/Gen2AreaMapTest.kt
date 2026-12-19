package com.pokedaisy.app.companion.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/**
 * Gold / Silver / Crystal's AREA maps from the player's own carts (skipped without them): the areas a tower, a cave and a
 * town give, the pictures (written to build/gen2-area to look at), and the same answers from every language's cart.
 */
class Gen2AreaMapTest {
    private val dir = File(RETAIL_ROM_DIR).parentFile!!.let { File(it, "gbc") }

    private fun tables(name: String, crystal: Boolean): Gen2AreaMap.Tables {
        val f = File(dir, name)
        assumeTrue("$name not on this machine", f.isFile)
        return assertNotNullAndGet(Gen2AreaMap.tablesFor(f.readBytes(), crystal))
    }

    private val crystal get() = tables("Pokemon - Crystal Version (USA, Europe) (Rev 1).gbc", crystal = true)
    private val noPalettes: (Long, Int) -> ByteArray = { _, n -> ByteArray(n) }

    private fun id(g: Int, n: Int) = AreaMap.MapId(g, n)
    private fun <T> assertNotNullAndGet(v: T?): T { assertNotNull(v); return v!! }

    @Test
    fun `the tables are found`() {
        val t = crystal
        assertEquals(26, t.groups)
        assertEquals(37, t.tilesetCount)
    }

    @Test
    fun `a tower's floors in the game's order, worth a map`() {
        val area = assertNotNullAndGet(Gen2AreaMap.area(crystal, id(3, 2)))
        assertEquals(listOf(id(3, 1), id(3, 2), id(3, 3)), area.floors.map { it.id })
        assertEquals(listOf("1", "2", "3"), area.floors.map { it.label })
        // 10 x 8 blocks = 20 x 16 steps: two Game Boy screens across.
        assertEquals(20 to 16, area.floors[0].width to area.floors[0].height)
        assertTrue(area.worthShowing)
        assertTrue(area.opensOn(id(3, 2)))
    }

    @Test
    fun `a cave's floors`() {
        val area = assertNotNullAndGet(Gen2AreaMap.area(crystal, id(3, 57)))
        assertEquals(setOf(id(3, 57), id(3, 58), id(3, 59), id(3, 60)), area.floors.map { it.id }.toSet())
        assertTrue(area.worthShowing)
    }

    @Test
    fun `a town is its map with a screen of each map it joins round it`() {
        // Violet City (20 x 18 blocks), where Sprout Tower's door leads: Route 36 west, Route 31 east, Route 32 south.
        val violet = assertNotNullAndGet(Gen2AreaMap.area(crystal, id(10, 5)))
        assertTrue(violet.outdoor)
        assertTrue(violet.worthShowing)
        assertFalse(violet.opensOn(id(10, 5)))
        assertEquals(listOf(AreaMap.Floor(id(10, 5), 60, 46, null, "", 10, 9, 10, 0)), violet.floors)
        val img = assertNotNullAndGet(Gen2AreaMap.render(crystal, id(10, 5), noPalettes))
        assertEquals(960 to 736, img.width to img.height)
        // Below Route 36 (west, 18 steps tall) nothing: see-through.
        assertEquals(0, img.argb[700 * img.width + 10])
    }

    @Test
    fun `every town and route, drawn with what it joins`() {
        val out = File("build/gen2-area").apply { mkdirs() }
        val t = crystal
        val report = StringBuilder()
        for (g in 1..t.groups) for (n in 1..40) {
            val a = Gen2AreaMap.area(t, id(g, n)) ?: continue
            if (!a.outdoor) continue
            assertTrue(a.worthShowing)
            val f = a.floors.single()
            report.appendLine("%d.%d %dx%d origin %d,%d".format(g, n, f.width, f.height, f.originX, f.originY))
            val img = assertNotNullAndGet(Gen2AreaMap.render(t, f.id, noPalettes))
            assertEquals(f.width * 16 to f.height * 16, img.width to img.height)
            File(out, "out_${g}_$n.png").writeBytes(img.png())
        }
        File(out, "out.txt").writeText(report.toString())
    }

    @Test
    fun `the floor drawn whole, a step 16 pixels`() {
        val out = File("build/gen2-area").apply { mkdirs() }
        val img = assertNotNullAndGet(Gen2AreaMap.render(crystal, id(3, 1), noPalettes))
        assertEquals(320 to 256, img.width to img.height)
        assertTrue(img.argb.toSet().size >= 3)
        File(out, "sprout_tower_1f.png").writeBytes(img.png())
        val cave = assertNotNullAndGet(Gen2AreaMap.render(crystal, id(3, 57), noPalettes))
        assertEquals(640 to 576, cave.width to cave.height)
        File(out, "cave.png").writeBytes(cave.png())
    }

    @Test
    fun `every language gives the same areas and pictures`() {
        val en = crystal
        val other = listOf(
            "Pokemon - Kristall-Edition (Germany).gbc",
            "Pokemon - Crystal Version (USA).gbc",
            "Pokemon - Crystal Version (Australia).gbc",
        ).map { File(dir, it) }.filter { it.isFile }.mapNotNull { Gen2AreaMap.tablesFor(it.readBytes(), crystal = true) }
        assumeTrue("no other Crystal cart on this machine", other.isNotEmpty())
        for (t in other) for (here in listOf(id(3, 2), id(3, 57), id(10, 5))) {
            assertEquals(Gen2AreaMap.area(en, here)?.floors, Gen2AreaMap.area(t, here)?.floors)
            // A town's roof signs (MART, GYM) are the language's own tiles: the same size there, not the same pixels.
            if (here.group == 10) continue
            assertTrue(Gen2AreaMap.render(en, here, noPalettes)!!.argb.contentEquals(Gen2AreaMap.render(t, here, noPalettes)!!.argb))
        }
    }

    @Test
    fun `gold and silver`() {
        for (name in listOf(
            "Pokemon - Gold Version (USA, Europe) (SGB Enhanced) (GB Compatible).gbc",
            "Pokemon - Silver Version (USA, Europe) (SGB Enhanced) (GB Compatible).gbc",
            "Pokemon - Goldene Edition (Germany) (SGB Enhanced) (GB Compatible).gbc",
        )) {
            val f = File(dir, name)
            if (!f.isFile) continue
            val t = assertNotNullAndGet(Gen2AreaMap.tablesFor(f.readBytes(), crystal = false))
            val area = assertNotNullAndGet(Gen2AreaMap.area(t, id(3, 2)))
            assertEquals(listOf(id(3, 1), id(3, 2), id(3, 3)), area.floors.map { it.id })
            val img = assertNotNullAndGet(Gen2AreaMap.render(t, id(3, 1), noPalettes))
            assertEquals(320 to 256, img.width to img.height)
            assertFalse(img.argb.all { it == 0 })
            assertNotNull(Gen2AreaMap.render(t, id(3, 13), noPalettes))
        }
    }
}
