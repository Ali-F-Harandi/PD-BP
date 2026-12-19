package com.pokedaisy.app.cloud

import com.pokedaisy.app.companion.data.RomArt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class CloudItemsTest {
    private fun icon(argb: Int) = RomArt.Image(24, 24).also { it.argb.fill(argb) }

    @Test fun itemNInCellNInItsMiddle() {
        val ids = (1..40).toSet()
        val b = CloudItems.build(41, ids) { icon(0xFF000000.toInt() or it) }!!
        assertEquals(41, b.count)
        assertEquals(SpriteSheet.sha256(b.png), b.sha256)
        val img = RomArt.Image.decodePng(b.png)!!
        assertEquals(SpriteSheet.COLS * SpriteSheet.CELL, img.width)
        assertEquals(2 * SpriteSheet.CELL, img.height)   // 41 cells: two rows
        fun at(x: Int, y: Int) = img.argb[y * img.width + x]
        // Item 33 is cell 33: row 1, column 1, its icon 4 px in from each side.
        assertEquals(0xFF000000.toInt() or 33, at(32 + 4, 32 + 4))
        assertEquals(0, at(32 + 3, 32 + 3))
        assertEquals(0, at(0, 0))   // cell 0: no item
    }

    @Test fun tooFewIconsIsNoSheet() {
        assertNull(CloudItems.build(20, (1..5).toSet()) { icon(-1) })
        assertNull(CloudItems.build(20, (1..19).toSet()) { null })
        assertNotNull(CloudItems.build(20, (1..19).toSet()) { icon(-1) })
    }
}
