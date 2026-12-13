package com.pokedaisy.app.companion.ui

import com.pokedaisy.app.companion.data.GameKind
import com.pokedaisy.app.companion.data.PcTownMap
import com.pokedaisy.app.companion.data.activeGame
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame

/** CUSTOMIZE's invented save: its island is the Town Map while it's up (DAISY TOWN where the save stands), and both the game
 * and a PC fan game's own map come back after. */
class InventedCompanionTest {
    @Test fun theIslandIsTheMapWhileUpAndWhatWasThereComesBack() {
        val game = activeGame
        val map = PcTownMap.model
        InventedCompanion.install()
        try {
            assertEquals(GameKind.ESSENTIALS, activeGame)
            val model = PcTownMap.model!!
            val snap = InventedCompanion.snapshot()
            assertEquals("DAISY TOWN", model.sections[snap.regionMapSectionId]?.name)
            assertEquals(8 to 15, snap.regionMapTile)
            assertEquals("ROUTE 1", model.sections[PcTownMap.sectionAt(model, 8, 12)]?.name)
        } finally {
            InventedCompanion.uninstall()
        }
        assertEquals(game, activeGame)
        assertSame(map, PcTownMap.model)
        if (map == null) assertNull(PcTownMap.model)
    }
}
