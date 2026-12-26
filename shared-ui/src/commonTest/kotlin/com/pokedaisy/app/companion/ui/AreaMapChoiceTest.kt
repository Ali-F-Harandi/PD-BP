package com.pokedaisy.app.companion.ui

import com.pokedaisy.app.companion.data.AreaMap
import com.pokedaisy.app.companion.data.GameKind
import com.pokedaisy.app.companion.data.areaMapFirst
import kotlin.test.*

/** SETTINGS > MAP OPENS ON and REGION MAP / AREA MAP's picks ([AreaMapChoice]). */
class AreaMapChoiceTest {
    private fun id(n: Int) = AreaMap.MapId(0, n)
    // A cave: a large floor (40 x 30) and a small stair room (10 x 9).
    private val cave = AreaMap.Area(
        id(1), 1,
        listOf(AreaMap.Floor(id(1), 40, 30, 1, "1F", 10, 9), AreaMap.Floor(id(2), 10, 9, 2, "B1F", 10, 9)),
    )
    private val town = AreaMap.Area(id(5), 5, listOf(AreaMap.Floor(id(5), 20, 18, null, "", 10, 9)), outdoor = true)
    private val route = AreaMap.Area(id(6), 6, listOf(AreaMap.Floor(id(6), 20, 36, null, "", 10, 9)), outdoor = true)

    @BeforeTest fun clean() { AreaMapChoice.reset(); AreaMapChoice.load(MapOpensOn.AUTO); AreaMapChoice.loadItems(false); AreaMapChoice.onItemsChange = null }
    @AfterTest fun done() { AreaMapChoice.reset(); AreaMapChoice.load(MapOpensOn.AUTO); AreaMapChoice.loadItems(false); AreaMapChoice.onItemsChange = null }

    @Test fun mapItemsIsOffUntilSetAndOnlySetKeepsIt() {
        assertFalse(AreaMapChoice.items)
        val kept = mutableListOf<Boolean>()
        AreaMapChoice.onItemsChange = { kept += it }
        AreaMapChoice.loadItems(true)
        assertTrue(AreaMapChoice.items)
        assertTrue(kept.isEmpty())
        AreaMapChoice.pickItems(false)
        assertFalse(AreaMapChoice.items)
        assertEquals(listOf(false), kept)
        AreaMapChoice.pickItems(true)
        assertEquals(listOf(false, true), kept)
    }

    /** A crash report from Unbound: fitted, a small map was already past a pinch's largest zoom (13.275 of 12). */
    @Test fun aPinchOnASmallMapOnABigScreenDoesNothing() {
        assertFalse(areaCanZoom(fit = 13.275f, gbaPx = 3f))
        assertFalse(areaCanZoom(fit = 12f, gbaPx = 3f))
        assertTrue(areaCanZoom(fit = 11.9f, gbaPx = 3f))
        assertEquals(12f, areaPinch(wanted = 40f, fit = 11.9f, gbaPx = 3f))   // as far in as it goes
        assertEquals(6f, areaPinch(wanted = 6f, fit = 2f, gbaPx = 3f))
        assertNull(areaPinch(wanted = 1.5f, fit = 2f, gbaPx = 3f))             // pinched out: fitted again
    }

    /** Light and Shadow: towns and routes open on the AREA map under AUTO too; the player's pick and REGION still win. */
    @Test fun areaFirstOpensOutdoorsUnderAuto() {
        assertFalse(AreaMapChoice.showsArea(town, id(5)))
        assertTrue(AreaMapChoice.showsArea(town, id(5), areaFirst = true))
        assertTrue(GameKind.LIGHT_AND_SHADOW.areaMapFirst && !GameKind.EMERALD.areaMapFirst)
        AreaMapChoice.showRegion(town)
        assertFalse(AreaMapChoice.showsArea(town, id(5), areaFirst = true))
        AreaMapChoice.reset()
        AreaMapChoice.load(MapOpensOn.REGION)
        assertFalse(AreaMapChoice.showsArea(town, id(5), areaFirst = true))
    }

    /** Their heroes are their own: no Red or Brendan on the map, whichever retail ROM's heads were scanned. */
    @Test fun noBorrowedHeadForHeroesOfTheirOwn() {
        for (game in listOf(GameKind.FIRE_OF_SKY, GameKind.WILD_INDIGO)) for (gender in 0..1) {
            assertEquals(null, MapLabelStyle.of(game).headAsset(gender, game), "$game $gender")
        }
    }

    @Test fun autoFollowsEachPlace() {
        assertTrue(AreaMapChoice.showsArea(cave, id(1)))
        assertFalse(AreaMapChoice.showsArea(cave, id(2)))
        assertFalse(AreaMapChoice.showsArea(town, id(5)))
    }

    @Test fun areaAndRegionWinEverywhere() {
        AreaMapChoice.load(MapOpensOn.AREA)
        assertTrue(AreaMapChoice.showsArea(cave, id(2)))
        assertTrue(AreaMapChoice.showsArea(town, id(5)))
        AreaMapChoice.load(MapOpensOn.REGION)
        assertFalse(AreaMapChoice.showsArea(cave, id(1)))
        assertFalse(AreaMapChoice.showsArea(route, id(6)))
        assertFalse(AreaMapChoice.showsArea(null, id(1)))
    }

    @Test fun aPickHoldsUntilThePlayerLeaves() {
        AreaMapChoice.showArea(town)
        assertTrue(AreaMapChoice.showsArea(town, id(5)))
        // On to a route: back to the setting's map.
        assertFalse(AreaMapChoice.showsArea(route, id(6)))
        AreaMapChoice.load(MapOpensOn.AREA)
        AreaMapChoice.showRegion(cave)
        assertFalse(AreaMapChoice.showsArea(cave, id(1)))
        assertFalse(AreaMapChoice.showsArea(cave, id(2)))
        assertTrue(AreaMapChoice.showsArea(route, id(6)))
    }

    @Test fun ids() {
        assertEquals(MapOpensOn.AUTO, MapOpensOn.of(0))
        assertEquals(MapOpensOn.AREA, MapOpensOn.of(1))
        assertEquals(MapOpensOn.REGION, MapOpensOn.of(2))
        assertEquals(MapOpensOn.AUTO, MapOpensOn.of(9))
    }

    @Test fun aSmallRoomOpensOnItsAreaMapWhileAnItemIsLeft() {
        // A house: one room of a screen (10 x 9).
        val house = AreaMap.Area(id(7), 7, listOf(AreaMap.Floor(id(7), 10, 9, 1, "1F", 10, 9)))
        assertFalse(AreaMapChoice.showsArea(house, id(7)))
        assertTrue(AreaMapChoice.showsArea(house, id(7), itemsLeft = true))
        // Outdoors the items change nothing: a town keeps the region map.
        assertFalse(AreaMapChoice.showsArea(town, id(5), itemsLeft = true))
        // A map outside the area (its floors not read yet) isn't opened on.
        assertFalse(AreaMapChoice.showsArea(house, id(8), itemsLeft = true))
        // REGION MAP, the setting or the player's pick, wins over the items.
        AreaMapChoice.load(MapOpensOn.REGION)
        assertFalse(AreaMapChoice.showsArea(house, id(7), itemsLeft = true))
        AreaMapChoice.load(MapOpensOn.AUTO)
        AreaMapChoice.showRegion(house)
        assertFalse(AreaMapChoice.showsArea(house, id(7), itemsLeft = true))
    }
}
