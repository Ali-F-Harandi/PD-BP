package com.pokedaisy.app.companion.ui

import kotlin.test.Test
import kotlin.test.assertTrue

/** UNDO TURN's GEN 5 plate: on the ONE-TAP MOVES page too, clear of the move plates, the party's balls and the discs. */
class Gen5UndoPlateTest {
    @Test
    fun theOneTapPlateSitsInTheFreeEndOfThePartyRow() {
        for ((w, h) in listOf(1240f to 1000f, 1280f to 900f, 640f to 440f, 1920f to 1000f, 1080f to 940f)) {
            val g = G5.of(w, h)
            val r = gen5UndoPlate(g, oneTap = true)
            // Under the move plates (top 3, 96 tall) and above the discs (POKéMON's top at 135).
            assertTrue(r.top >= g.y(99f) && r.bottom <= g.y(135f), "$w x $h: $r")
            // Right of the party's six balls (96 game pixels, centred) and inside the pane.
            assertTrue(r.left > g.w / 2 + 48f * g.s && r.right <= g.w, "$w x $h: $r")
            assertTrue(r.width > 0f && r.height > 0f)
        }
    }
}
