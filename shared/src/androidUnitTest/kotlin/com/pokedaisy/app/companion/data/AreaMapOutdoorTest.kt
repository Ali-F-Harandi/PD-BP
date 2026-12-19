package com.pokedaisy.app.companion.data

import com.pokedaisy.app.companion.data.AreaMap.MapId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Outdoor AREA maps ([AreaMap.area] on a town, a route) on a synthetic ROM: a map header, layout and events per map,
 * nothing from a real game. Group 0 holds the maps [map] adds, in order.
 */
class AreaMapOutdoorTest {
    private class Map(val type: Int, val w: Int, val h: Int, val mapsec: Int, val warps: List<MapId>)

    /** A 64 KB ROM at 0x08000000: the group pointer at +0x100, the header pointers at +0x200, then each map's header
     * (0x1C bytes), layout (0x18) and events (0x14 + 8 per warp) from +0x400, 0x100 apart. */
    private class FakeRom(maps: List<Map>) {
        val bytes = ByteArray(0x10000)
        val tables = AreaMapTables(mapGroups = BASE + 0x100, mapGroupSizes = listOf(maps.size), primaryTiles = 512, primaryMetatiles = 512, primaryPalettes = 6)
        val read: (Long, Int) -> ByteArray = { a, n -> bytes.copyOfRange((a - BASE).toInt(), (a - BASE).toInt() + n) }

        init {
            put32(0x100, BASE + 0x200)
            maps.forEachIndexed { i, m ->
                val header = 0x400 + 0x100 * i
                val layout = header + 0x40
                val events = header + 0x60
                put32(0x200 + 4 * i, BASE + header)
                put32(header, BASE + layout)
                put32(header + 4, BASE + events)
                bytes[header + 0x14] = m.mapsec.toByte()
                bytes[header + 0x17] = m.type.toByte()
                put32(layout, m.w.toLong())
                put32(layout + 4, m.h.toLong())
                for (o in intArrayOf(0xC, 0x10, 0x14)) put32(layout + o, BASE + 0x8000)
                bytes[events + 1] = m.warps.size.toByte()
                put32(events + 8, BASE + events + 0x20)
                m.warps.forEachIndexed { k, w ->
                    bytes[events + 0x20 + 8 * k + 6] = w.num.toByte()
                    bytes[events + 0x20 + 8 * k + 7] = w.group.toByte()
                }
            }
        }

        private fun put32(o: Int, v: Long) { for (k in 0..3) bytes[o + k] = (v shr (8 * k)).toByte() }
        private companion object { const val BASE = 0x08000000L }
    }

    private val home = MapId(0, 1)
    private val cave = MapId(0, 2)

    /** Map 0 is the outdoor one ([type], [w] x [h]); maps 1 and 2 are indoor places of the same section it leads to. */
    private fun rom(type: Int, w: Int, h: Int) = FakeRom(listOf(
        Map(type, w, h, mapsec = 7, warps = listOf(home, cave)),
        Map(4, 10, 8, mapsec = 7, warps = listOf(MapId(0, 0), cave)),
        Map(4, 40, 30, mapsec = 7, warps = listOf(home)),
    ))

    private fun area(r: FakeRom, id: MapId) = AreaMap.area(r.tables, id, r.read)

    @Test fun `outdoor map gives a one-floor area`() {
        val town = MapId(0, 0)
        for ((w, h) in listOf(20 to 20, 10 to 9)) {
            val a = area(rom(type = 3, w = w, h = h), town)
            assertNotNull("$w x $h", a)
            assertTrue(a!!.outdoor)
            assertEquals(1, a.floors.size)
            assertEquals(town, a.floors[0].id)
            assertEquals("", a.floors[0].label)
            assertTrue("$w x $h is worth showing", a.worthShowing)
        }
    }

    @Test fun `outdoor opens on the region map whatever its size`() {
        val town = area(rom(type = 3, w = 10, h = 9), MapId(0, 0))!!
        assertFalse(town.opensOn(town.here))
        val route = area(rom(type = 2, w = 40, h = 20), MapId(0, 0))!!
        assertFalse(route.opensOn(route.here))
    }

    @Test fun `indoor areas are unchanged`() {
        val a = area(rom(type = 3, w = 20, h = 20), cave)!!
        assertFalse(a.outdoor)
        assertEquals(listOf(home, cave).toSet(), a.floors.map { it.id }.toSet())
        assertTrue(a.worthShowing)  // the 40 x 30 cave is a large floor
        assertFalse(area(rom(type = 3, w = 20, h = 20), home)!!.floors.none { it.id == cave })
    }
}
