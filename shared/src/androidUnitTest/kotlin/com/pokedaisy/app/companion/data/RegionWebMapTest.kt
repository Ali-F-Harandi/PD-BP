package com.pokedaisy.app.companion.data

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64

/** The website's region map sheet: the MAP tab's pictures one under the other, every place with its tiles. */
class RegionWebMapTest {
    private val fireRed = RegionMapModel(regionMapImages, mapSecData, regionLayoutsFireRed)
    /** Stand-ins for the art cache's pictures: 240 x 160, a colour each so the picture's order shows. */
    private fun pic(name: String) = RomArt.Image(240, 160, IntArray(240 * 160) { 0xFF000000.toInt() or regionMapImages.indexOf(name) })

    @Test fun `FireRed - four maps stacked, every place with its tiles`() {
        val sheet = RegionWebMap.build(fireRed, ::pic)!!
        val j = JSONObject(sheet.json)
        assertEquals(RegionWebMap.VERSION, j.getInt("v"))
        assertEquals(8, j.getInt("tile"))
        val regions = j.getJSONArray("regions")
        assertEquals(4, regions.length())
        assertEquals(listOf(0, 240, 160), (0 until 3).map { regions.getJSONArray(0).getInt(it) })
        assertEquals(168, regions.getJSONArray(1).getInt(0)) // 160 + the gap
        // The picture inside is the PNG, its maps in the order of their regions.
        val png = Base64.getDecoder().decode(j.getString("png"))
        assertTrue(png.contentEquals(sheet.png))
        val img = RomArt.Image.decodePng(png)!!
        assertEquals(240, img.width)
        assertEquals(160 * 4 + 8 * 3, img.height)
        assertEquals(2, img.argb[(168 * 2) * 240] and 0xFF)
        // Pallet Town's place: its section's tiles on Kanto, as the MAP tab finds them.
        val places = j.getJSONArray("places")
        val byName = (0 until places.length()).map { places.getJSONObject(it) }.associateBy { it.getString("name").uppercase() }
        val pallet = byName.getValue("PALLET TOWN")
        assertEquals(0, pallet.getInt("r"))
        val id = pallet.getInt("id")
        val t = fireRed.tilesOf(id).first()
        assertEquals(listOf(t.x, t.y, t.w, t.h), (0 until 4).map { pallet.getJSONArray("t").getJSONArray(0).getInt(it) })
        // A dungeon with no rect of its own is placed by the grid's tiles (FireRed's caves).
        assertTrue(byName.values.any { it.getJSONArray("t").length() > 0 && fireRed.sections.getValue(it.getInt("id")).w == 0 })
    }

    /**
     * With an art cache's folder (rom-art) named by MAP_SHEET_ART or in build/map-sheet-art.txt, writes FireRed's real
     * sheet to build/region-web-map/ to look at on the website's preview.
     */
    @Test fun `FireRed - a real sheet from an art cache`() {
        val named = System.getenv("MAP_SHEET_ART") ?: java.io.File("build/map-sheet-art.txt").takeIf { it.isFile }?.readText()?.trim()
        val dir = named?.let { java.io.File(it) }
        org.junit.Assume.assumeTrue("MAP_SHEET_ART not set", dir?.isDirectory == true)
        val sheet = RegionWebMap.build(fireRed) { RomArt.Image.decodePng(dir!!.resolve("regionmap/$it.png").readBytes()) }!!
        java.io.File("build/region-web-map").apply { mkdirs() }.resolve("firered.json").writeText(sheet.json)
    }

    @Test fun `a picture not made yet gives no sheet`() {
        assertNull(RegionWebMap.build(fireRed) { if (it == "sevii45") null else pic(it) })
        assertNotNull(RegionWebMap.build(fireRed, ::pic))
    }

    @Test fun `too big to send gives no sheet`() {
        assertNull(RegionWebMap.build(fireRed) { RomArt.Image(RegionWebMap.MAX_SIDE + 1, 8) })
    }
}
