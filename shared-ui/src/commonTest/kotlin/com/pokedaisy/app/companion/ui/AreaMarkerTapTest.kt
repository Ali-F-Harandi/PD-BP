package com.pokedaisy.app.companion.ui

import androidx.compose.ui.geometry.Offset
import com.pokedaisy.app.companion.data.AreaMarkers
import com.pokedaisy.app.companion.data.AreaMarkers.Kind
import com.pokedaisy.app.companion.data.AreaMarkers.Marker
import com.pokedaisy.app.companion.data.itemName
import com.pokedaisy.app.companion.i18n.tr
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** A tap on the AREA map: which tile it lands on, and what the title bar says about the marker it hits. */
class AreaMarkerTapTest {
    private val ball = Marker(Kind.BALL, 4, 3, 5, 0x10)
    private val hidden = Marker(Kind.HIDDEN, 6, 3, 7, 0x11)

    @Test fun `label is the item name with hidden and picked up added`() {
        assertEquals(itemName(5), markerLabel(ball, taken = false))
        assertEquals("${itemName(7)} ${tr("(hidden)")}", markerLabel(hidden, taken = false))
        assertEquals("${itemName(5)} ${tr("picked up")}", markerLabel(ball, taken = true))
        assertEquals("${itemName(7)} ${tr("(hidden)")} ${tr("picked up")}", markerLabel(hidden, taken = true))
    }

    @Test fun `a fitted map is centred and a tap lands on the tile under it`() {
        // A 160 x 80 map pixel picture (10 x 5 tiles) in a 400 x 300 room: 2.5 screen pixels a map pixel, centred.
        val at = areaPlacement(Offset(400f, 300f), 160, 80, scale = null, pan = Offset.Zero, focus = null)
        assertEquals(2.5f, at.s)
        assertEquals(0f, at.left)
        assertEquals(50f, at.top)
        // The middle of tile (4, 3) is 4.5 tiles = 180 px along, 3.5 tiles = 140 px down, under the top margin.
        val t = at.tileAt(Offset(180f, 50f + 140f))
        assertEquals(4.5f, t.x)
        assertEquals(3.5f, t.y)
        assertEquals(ball, AreaMarkers.hit(listOf(ball, hidden), t.x, t.y))
    }

    @Test fun `a tap in the margin or far from a marker hits nothing`() {
        val at = areaPlacement(Offset(400f, 300f), 160, 80, scale = null, pan = Offset.Zero, focus = null)
        val margin = at.tileAt(Offset(180f, 10f))
        assertNull(AreaMarkers.hit(listOf(ball, hidden), margin.x, margin.y))
        val between = at.tileAt(Offset(5.5f * 40f, 50f + 140f))
        // Midway between two markers 2 tiles apart: a tile from each, outside the radius.
        assertNull(AreaMarkers.hit(listOf(ball, hidden), between.x, between.y))
    }

    @Test fun `a zoomed map follows its focus`() {
        // 4 screen pixels a map pixel, centred on map pixel (200, 100) of a 400 x 200 picture, in a 200 x 200 room.
        val at = areaPlacement(Offset(200f, 200f), 400, 200, scale = 4f, pan = Offset.Zero, focus = Offset(200f, 100f))
        assertEquals(4f, at.s)
        // The room's middle (100, 100) is the focus: map pixel (200, 100) = tile (12.5, 6.25).
        val t = at.tileAt(Offset(100f, 100f))
        assertEquals(12.5f, t.x)
        assertEquals(6.25f, t.y)
    }
}
