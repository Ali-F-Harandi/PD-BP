package com.pokedaisy.app.companion.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The Map tab's taps, places and player tile on the bundled FireRed / Emerald tables (no ROM needed). */
class RegionMapModelTest {
    private val fireRed = RegionMapModel(regionMapImages, mapSecData, regionLayoutsFireRed)
    private val emerald = RegionMapModel(regionMapImagesEmerald, mapSecDataEmerald, regionLayoutsEmerald)
    private val soulGold = RegionMapModel(regionMapImagesSoulGold, mapSecDataSoulGold, regionLayoutsSoulGold)

    @Test fun soulGoldsU16GridNamesJohto() {
        // Its grid cells are u16 (mapsec ids run to 0x139), at (1, 1) - a row above Emerald's.
        assertEquals(0xCD, soulGold.pick(0, 15, 12)?.mapsec) // Cherrygrove City
        assertEquals(0xE8, soulGold.pick(0, 20, 12)?.mapsec) // New Bark Town
        assertEquals(listOf(MapTiles(9, 10, 1, 2)), soulGold.tilesOf(0xC6)) // Goldenrod City, 1x2
        val placeNames = soulGold.places().flatMap { it.second }.map { soulGold.sections.getValue(it).name }
        assertTrue("Violet City" in placeNames && "Route 29" in placeNames)
    }

    private val wishes = RegionMapModel(regionMapImagesWishes, mapSecDataWishes, regionLayoutsWishes)
    private val wishesV13 = RegionMapModel(regionMapImagesWishesV13, mapSecDataWishesV13, regionLayoutsWishesV13)

    @Test fun wishesJokaimIsWhereTheGamePutsIt() {
        // Its TOWN MAP (headless): MUNEN VILLAGE's head at grid (10, 14) + (1, 2) tiles, RYUDEN ISLAND's (off the grid,
        // placed by its entry) at (17, 8).
        assertEquals(MapPick(0xD1, -1), wishes.pick(0, 11, 16))
        assertEquals(11 to 16, PlayerMapTile.of(wishes, 0xD1, 3, 3, 10, 10, 8))
        assertEquals(17 to 8, PlayerMapTile.of(wishes, 0xE2, 3, 3, 10, 10, 8))
        // A Kanto id it renamed for its own place is on the map; Emerald's Hoenn leftovers aren't.
        assertEquals(MapPick(0x66, -1), wishes.pick(0, 14, 10)) // Sennen
        assertEquals(emptyList<MapTiles>(), wishes.tilesOf(0x00)) // Littleroot Town
        assertNull(wishes.pick(0, 2, 2)) // sea
        // 1.3.x: the same grid (MAPSEC_NONE 0xE6 now, past its added MEGA DIMENSION) with places drawn in.
        assertEquals(MapPick(0xD1, -1), wishesV13.pick(0, 11, 16))
        assertEquals(17 to 8, PlayerMapTile.of(wishesV13, 0xE2, 3, 3, 10, 10, 8))
        assertNull(wishesV13.pick(0, 2, 2))
    }

    @Test fun tapNamesWhatTheGameCursorWould() {
        assertEquals(MapPick(0x58, -1), fireRed.pick(0, 8, 15)) // Pallet Town
        // Mt. Moon's icon sits on Route 4: both names, like FireRed's two strips.
        assertEquals(MapPick(0x68, 0x7F), fireRed.pick(0, 13, 7))
        assertNull(fireRed.pick(0, 5, 5)) // sea
        assertEquals(MapPick(11, -1), emerald.pick(0, 13, 2)) // Fortree City
    }

    @Test fun everyGridSectionIsNamed() {
        for ((model, layouts) in listOf(fireRed to regionLayoutsFireRed, emerald to regionLayoutsEmerald, soulGold to regionLayoutsSoulGold, wishes to regionLayoutsWishes, wishesV13 to regionLayoutsWishesV13)) {
            for (l in layouts) for (layer in l.layers.indices) for (m in l.cells(layer)) {
                assertTrue("mapsec $m", m == l.none || m in model.sections)
            }
        }
    }

    @Test fun dungeonsAreFoundOnTheGrid() {
        // The tables leave them off the map; the dungeon layer has them.
        assertEquals(listOf(MapTiles(13, 7, 1, 1)), fireRed.tilesOf(0x7F)) // Mt. Moon
        assertEquals(2, fireRed.tilesOf(0x83).size) // Diglett's Cave: both ends
        assertEquals(listOf(MapTiles(12, 7, 6, 1)), fireRed.tilesOf(0x68)) // Route 4's own rect
        assertEquals(emptyList<MapTiles>(), fireRed.tilesOf(0xC4)) // MAPSEC_SPECIAL_AREA
    }

    @Test fun playerTileFollowsTheGame() {
        // Route 4: 6 tiles wide; x 40 of a 90-wide map is the third (90 / 6 = 15 per tile).
        assertEquals(14 to 7, PlayerMapTile.of(fireRed, 0x68, 40, 8, 90, 20, 3))
        // Indoors in the same section: where the player was last outside.
        assertEquals(14 to 7, PlayerMapTile.of(fireRed, 0x68, 3, 3, 10, 10, 8))
        // Indoors anywhere else: the section's first tile.
        assertEquals(8 to 15, PlayerMapTile.of(fireRed, 0x58, 3, 3, 10, 10, 8))
        assertNull(PlayerMapTile.of(fireRed, 0xC4, 0, 0, 10, 10, 8))
    }

    @Test fun placesAreGrouped() {
        val groups = fireRed.places().toMap()
        val name = { id: Int -> mapSecData.getValue(id).name }
        assertEquals("Pallet Town", name(groups.getValue("TOWNS & CITIES").first()))
        assertTrue(groups.getValue("TOWNS & CITIES").map(name).containsAll(listOf("Indigo Plateau", "Seven Island")))
        val routes = groups.getValue("ROUTES").map(name)
        assertEquals(listOf("Route 1", "Route 2", "Route 3"), routes.take(3))
        assertTrue(routes.indexOf("Route 9") < routes.indexOf("Route 10"))
        // Dungeons are places too, at their grid spot.
        assertTrue("Mt Moon" in groups.getValue("OTHER PLACES").map(name))
        assertEquals("Littleroot Town", mapSecDataEmerald.getValue(emerald.places().first().second.first()).name)
    }

    @Test fun flyTownsMakeTheTownsGroup() {
        // Emerald's FLY towns (its table's sections 0-15, in its order) are TOWNS & CITIES; Mirage Island, named like a
        // town in the middle of Hoenn, goes with the other places.
        val name = { id: Int -> mapSecDataEmerald.getValue(id).name }
        val fly = (0..15).toList()
        val groups = emerald.places(fly).toMap()
        assertEquals(fly.map(name), groups.getValue("TOWNS & CITIES").map(name))
        assertTrue("Petalburg City" in groups.getValue("TOWNS & CITIES").map(name))
        assertTrue("Mirage Island" in groups.getValue("OTHER PLACES").map(name))
        // A route in the list (a game that flies to one) stays with the routes.
        val byName = { n: String -> mapSecDataEmerald.entries.first { it.value.name == n }.key }
        val withRoute = emerald.places(listOf("Littleroot Town", "Route 104", "Oldale Town").map(byName)).toMap()
        assertTrue("Route 104" in withRoute.getValue("ROUTES").map(name))
        assertEquals(listOf("Littleroot Town", "Oldale Town"), withRoute.getValue("TOWNS & CITIES").take(2).map(name))
    }

    @Test fun flyTownsOfOneRegionLeaveTheOthersTownsByName() {
        // Glazed: one picture, Tunod west and Johto east; its FLY knows Tunod's towns. Johto's towns, east of every one of
        // them, keep the name rule; a Tunod place named like a town that FLY doesn't land in goes with the others.
        val glazed = RegionMapModel(regionMapImagesGlazed, mapSecDataGlazed, regionLayoutsGlazed)
        val name = { id: Int -> mapSecDataGlazed.getValue(id).name }
        val byName = { n: String -> mapSecDataGlazed.entries.first { it.value.name == n }.key }
        val tunod = listOf("Glenwood Town", "Reefen Isle", "Stormy City", "Geminite Village", "Northcoast Town", "Southerly City",
            "Seaspray Town", "Oceanview City", "Darkwood Town", "Tunod League").map(byName)
        val groups = glazed.places(tunod).toMap()
        val towns = groups.getValue("TOWNS & CITIES").map(name)
        assertEquals(tunod.map(name), towns.take(tunod.size))
        assertTrue("Goldenrod City" in towns && "Blackthorn City" in towns && "Cianwood City" in towns)
        assertTrue("Chocco Town" in groups.getValue("OTHER PLACES").map(name))
        // A second picture FLY knows nothing of (Quetzal's Kanto and Johto beside its Hoenn): its towns by name too.
        val two = RegionMapModel(
            arrayOf("a", "b"),
            mapOf(0 to MapSecInfo("Alpha Town", 0, 2, 2, 1, 1), 1 to MapSecInfo("Beta Island", 0, 4, 4, 1, 1),
                2 to MapSecInfo("Gamma City", 0, 6, 6, 1, 1), 3 to MapSecInfo("Delta Town", 1, 4, 4, 1, 1)),
            listOf(null, null),
        )
        val g = two.places(listOf(0, 2)).toMap()
        assertEquals(listOf(0, 2, 3), g.getValue("TOWNS & CITIES"))
        assertEquals(listOf(1), g.getValue("OTHER PLACES"))
        // No FLY towns known: every name rule as before.
        assertEquals(listOf(0, 1, 2, 3), two.places().toMap().getValue("TOWNS & CITIES"))
    }
}
