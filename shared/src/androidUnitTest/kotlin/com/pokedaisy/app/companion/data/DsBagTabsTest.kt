package com.pokedaisy.app.companion.data

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The DS games' bags: every pocket a save's items read into has a tab of its own on the ITEMS screen
 * ([activePocketOrder]), so Medicine (Gen 5, Platinum), Mail and Battle Items (Platinum) aren't only under ALL.
 */
class DsBagTabsTest {
    @After
    fun reset() {
        activeGame = GameKind.FIRERED
    }

    private fun assertTabs(kind: GameKind, items: List<Item>, order: List<Int>) {
        activeGame = kind
        assertEquals(order, activePocketOrder)
        val pockets = items.map { it.pocket }.toSet()
        assertTrue("$kind's bag read pockets $pockets, tabs $activePocketOrder", activePocketOrder.containsAll(pockets))
    }

    @Test
    fun `Gen 5 - Items, Medicine, TMs, Berries, Key Items`() {
        romLanguage = 'E'
        romGameCode = ""
        val order = listOf(POCKET_ITEMS, POCKET_MEDICINE, POCKET_TM_HM, POCKET_BERRIES, POCKET_KEY_ITEMS)
        var medicine = false
        for ((kind, fixture, cfg) in listOf(
            Triple(GameKind.BLACK, "black", GEN5_BLACK), Triple(GameKind.WHITE, "white", GEN5_WHITE),
            Triple(GameKind.BLACK2, "black2", GEN5_BLACK2), Triple(GameKind.WHITE2, "white2", GEN5_WHITE2),
        )) {
            activeGame = kind
            val t = readGen5Telemetry(FixtureMemoryReader.load(fixture), cfg)
            val items = t.items.take(t.itemCount)
            medicine = medicine || items.any { it.pocket == POCKET_MEDICINE }
            assertTabs(kind, items, order)
        }
        assertTrue("no fixture's bag holds medicine", medicine)
    }

    @Test
    fun `Platinum - its eight pockets in the game's order`() {
        romLanguage = 'E'
        romGameCode = ""
        activeGame = GameKind.PLATINUM
        val t = readGen4Telemetry(FixtureMemoryReader.load("platinum"), GEN4_PLATINUM_US)
        assertTabs(
            GameKind.PLATINUM, t.items.take(t.itemCount),
            listOf(POCKET_ITEMS, POCKET_MEDICINE, POCKET_POKE_BALLS, POCKET_TM_HM, POCKET_BERRIES, POCKET_MAIL, POCKET_BATTLE_ITEMS, POCKET_KEY_ITEMS),
        )
    }

    @Test
    fun `the GBA games keep their five`() {
        activeGame = GameKind.EMERALD
        assertEquals(pocketOrder, activePocketOrder)
    }
}
