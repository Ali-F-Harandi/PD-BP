package com.pokedaisy.app.companion.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/**
 * Red / Blue / Yellow's AREA maps from the player's own carts (skipped without them): the floors of the places players
 * get lost in, the pictures (written to build/gen1-area to look at) and the same answers from every language's cart.
 */
class Gen1AreaMapTest {
    private val dir = File(RETAIL_ROM_DIR).parentFile!!.let { File(it, "gbc") }

    private fun tables(name: String, kind: GameKind): Gen1AreaMap.Tables {
        val f = File(dir, name)
        assumeTrue("$name not on this machine", f.isFile)
        return assertNotNullAndGet(Gen1AreaMap.tablesFor(f.readBytes(), kind))
    }

    private val red get() = tables("Pokemon - Red Version (USA, Europe) (SGB Enhanced).gb", GameKind.RED)
    /** A Red / Blue cart, whichever language is here (they share every map), else Green. */
    private val anyRed: Gen1AreaMap.Tables get() = listOf(
        "Pokemon - Red Version (USA, Europe) (SGB Enhanced).gb" to GameKind.RED,
        "Pokemon - Rote Edition (Germany) (SGB Enhanced).gb" to GameKind.RED,
        "Pokemon - Version Rouge (France) (SGB Enhanced).gb" to GameKind.RED,
        "Pokemon Green Translated (v1.0) (LandaR).gb" to GameKind.GREEN_JP,
    ).firstOrNull { File(dir, it.first).isFile }?.let { tables(it.first, it.second) }
        ?: run { assumeTrue("no Red / Blue cart on this machine", false); error("") }
    private val yellowIfHere: Gen1AreaMap.Tables? get() = listOf(
        "Pokemon - Yellow Version - Special Pikachu Edition (USA, Europe) (CGB+SGB Enhanced).gb",
        "Pokemon - Gelbe Edition - Special Pikachu Edition (Germany) (GBC,SGB Enhanced).gb",
    ).firstOrNull { File(dir, it).isFile }?.let { tables(it, GameKind.YELLOW) }
    private val yellow get() = tables("Pokemon - Yellow Version - Special Pikachu Edition (USA, Europe) (CGB+SGB Enhanced).gb", GameKind.YELLOW)

    private fun id(n: Int) = AreaMap.MapId(0, n)
    private fun <T> assertNotNullAndGet(v: T?): T { assertNotNull(v); return v!! }
    private fun labels(t: Gen1AreaMap.Tables, here: Int) = assertNotNullAndGet(Gen1AreaMap.area(t, id(here))).floors.map { it.label }

    @Test
    fun `the places players get lost in, with their floors`() {
        for (t in listOf(red, yellow)) {
            assertEquals(listOf("B2F", "B1F", "1F"), labels(t, 0x3B))                              // Mt. Moon
            assertEquals(listOf("B1F", "1F"), labels(t, 0x52))                                     // Rock Tunnel
            assertEquals((1..7).map { "${it}F" }, labels(t, 0x90))                                 // Pokémon Tower
            assertEquals((1..11).map { "${it}F" }, labels(t, 0xB5))                                // Silph Co.
            assertEquals(listOf("B4F", "B3F", "B2F", "B1F", "1F"), labels(t, 0xC0))                // Seafoam Islands
            assertEquals(listOf("1F", "2F", "3F"), labels(t, 0x6C))                                // Victory Road
            assertEquals(listOf("B4F", "B3F", "B2F", "B1F"), labels(t, 0xC7))                      // Rocket Hideout
            assertEquals(listOf("B1F", "1F", "2F", "3F"), labels(t, 0xA5))                         // Pokémon Mansion
            assertEquals(listOf("B1F", "1F", "2F"), labels(t, 0xE4))                               // Cerulean Cave
            assertTrue(Gen1AreaMap.area(t, id(0x3B))!!.worthShowing)
        }
    }

    @Test
    fun `no area in a shop`() {
        assertNull(Gen1AreaMap.area(anyRed, id(0x7A)))   // Celadon Mart
    }

    @Test
    fun `a town or route is its map with a screen of each map it joins round it`() {
        val t = anyRed
        // Pallet Town (10 x 9 blocks): Route 1 above, Route 21 below, five blocks of each.
        val pallet = assertNotNullAndGet(Gen1AreaMap.area(t, id(0x00)))
        assertTrue(pallet.outdoor)
        assertTrue(pallet.worthShowing)
        assertFalse(pallet.opensOn(id(0x00)))   // the region map first, AREA a button away
        assertEquals(listOf(AreaMap.Floor(id(0x00), 20, 38, null, "", 10, 9, 0, 10)), pallet.floors)
        // Viridian City (20 x 18): Route 2 above, Route 22 to the west, Route 1 below.
        val viridian = Gen1AreaMap.area(t, id(0x01))!!.floors.single()
        assertEquals(listOf(50, 56, 10, 10), listOf(viridian.width, viridian.height, viridian.originX, viridian.originY))
        // Route 23 (72 blocks long) reads too.
        assertNotNull(Gen1AreaMap.area(t, id(0x22)))
    }

    @Test
    fun `every town and route, drawn with what it joins`() {
        val out = File("build/gen1-area").apply { mkdirs() }
        for ((name, t) in listOfNotNull("red" to anyRed, yellowIfHere?.let { "yellow" to it })) {
            val report = StringBuilder()
            for (m in 0 until 0x25) {
                val a = Gen1AreaMap.area(t, id(m)) ?: continue
                assertTrue(a.outdoor)
                assertTrue(a.worthShowing)
                val f = a.floors.single()
                report.appendLine("%02X %dx%d origin %d,%d".format(m, f.width, f.height, f.originX, f.originY))
                val img = assertNotNullAndGet(Gen1AreaMap.render(t, f.id))
                assertEquals(f.width * 16 to f.height * 16, img.width to img.height)
                File(out, "${name}_out_%02X.png".format(m)).writeBytes(img.png())
            }
            File(out, "${name}_out.txt").writeText(report.toString())
        }
    }

    @Test
    fun `every area and its floors, drawn`() {
        val out = File("build/gen1-area").apply { mkdirs() }
        for ((name, t) in listOf("red" to red, "yellow" to yellow)) {
            val seen = HashSet<Int>()
            val report = StringBuilder()
            for (m in 0x25 until 0xF8) {
                if (m in seen) continue
                val a = Gen1AreaMap.area(t, id(m)) ?: continue
                a.floors.forEach { seen += it.id.num }
                report.appendLine("%02X %s worth=%s %s".format(m, if (a.worthShowing) "*" else " ", a.worthShowing,
                    a.floors.joinToString { "%02X:%s %dx%d".format(it.id.num, it.label, it.width, it.height) }))
                if (a.worthShowing) for (f in a.floors) {
                    val img = assertNotNullAndGet(Gen1AreaMap.render(t, f.id))
                    assertEquals(f.width * 16 to f.height * 16, img.width to img.height)
                    File(out, "${name}_%02X_${f.label}.png".format(f.id.num)).writeBytes(img.png())
                }
            }
            File(out, "$name.txt").writeText(report.toString())
        }
    }

    @Test
    fun `green`() {
        val t = tables("Pokemon Green Translated (v1.0) (LandaR).gb", GameKind.GREEN_JP)
        assertEquals(listOf("B2F", "B1F", "1F"), labels(t, 0x3B))
        assertNotNull(Gen1AreaMap.render(t, id(0x3B)))
    }

    @Test
    fun `every language gives the same areas and pictures`() {
        val en = red
        val others = listOf(
            "Pokemon - Blue Version (USA, Europe) (SGB Enhanced).gb" to GameKind.BLUE,
            "Pokemon - Rote Edition (Germany) (SGB Enhanced).gb" to GameKind.RED,
            "Pokemon - Blaue Edition (Germany) (SGB Enhanced).gb" to GameKind.BLUE,
            "Pokemon - Version Rouge (France) (SGB Enhanced).gb" to GameKind.RED,
            "Pokemon - Version Bleue (France) (SGB Enhanced).gb" to GameKind.BLUE,
            "Pokemon - Versione Rossa (Italy) (SGB Enhanced).gb" to GameKind.RED,
            "Pokemon - Versione Blu (Italy) (SGB Enhanced).gb" to GameKind.BLUE,
            "Pokemon - Edicion Roja (Spain) (SGB Enhanced).gb" to GameKind.RED,
            "Pokemon - Edicion Azul (Spain) (SGB Enhanced).gb" to GameKind.BLUE,
            "Pokemon - Gelbe Edition - Special Pikachu Edition (Germany) (GBC,SGB Enhanced).gb" to GameKind.YELLOW,
        ).map { File(dir, it.first) to it.second }.filter { it.first.isFile }
        assumeTrue("no other Gen 1 cart on this machine", others.isNotEmpty())
        val yen = yellow
        for ((f, kind) in others) {
            val t = assertNotNullAndGet(Gen1AreaMap.tablesFor(f.readBytes(), kind))
            val base = if (kind == GameKind.YELLOW) yen else en
            for (here in listOf(0x3B, 0x52, 0x90, 0xB5, 0xC0, 0x6C, 0x00, 0x01, 0x0C)) {
                assertEquals(f.name, Gen1AreaMap.area(base, id(here))?.floors, Gen1AreaMap.area(t, id(here))?.floors)
                // A town's roof signs are the language's own tiles: the same size there, not the same pixels.
                if (here < 0x25) continue
                assertTrue(f.name, Gen1AreaMap.render(base, id(here))!!.argb.contentEquals(Gen1AreaMap.render(t, id(here))!!.argb))
            }
        }
    }

    /** Shin Pokémon Red: Red's maps through its own bank-0 table (a byte earlier): the same floors as Red's. */
    @Test
    fun `Shin Red reads Red's floors`() {
        val f = File(dir, "Shin Pokemon Red (v1.25.0).gb")
        assumeTrue("Shin Red not on this machine", f.isFile)
        val en = red
        gen1Shin = true
        try {
            val t = assertNotNullAndGet(Gen1AreaMap.tablesFor(f.readBytes(), GameKind.RED))
            for (here in listOf(0x3B, 0x52, 0x90, 0xB5, 0xC0, 0x6C, 0x00, 0x01, 0x0C, 0x26))
                assertEquals("map $here", Gen1AreaMap.area(en, id(here))?.floors, Gen1AreaMap.area(t, id(here))?.floors)
        } finally {
            gen1Shin = false
        }
    }
}
