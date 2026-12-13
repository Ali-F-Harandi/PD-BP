package com.pokedaisy.app.companion.ui

import com.pokedaisy.app.companion.data.AreaMap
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

    @BeforeTest fun clean() { AreaMapChoice.reset(); AreaMapChoice.load(MapOpensOn.AUTO) }
    @AfterTest fun done() { AreaMapChoice.reset(); AreaMapChoice.load(MapOpensOn.AUTO) }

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
}
