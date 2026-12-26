package com.pokedaisy.app.companion

import com.pokedaisy.app.companion.ui.ACCESS_PARTS
import com.pokedaisy.app.companion.ui.SettingRow
import com.pokedaisy.app.companion.ui.accessibilityRow
import com.pokedaisy.app.companion.ui.accessibilityRows
import com.pokedaisy.app.companion.ui.groupTitle
import com.pokedaisy.app.companion.ui.regroupSettings
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AccessibilityPageTest {
    @AfterTest fun off() { FlaggedFeatures.accessibility = false }

    private val list = listOf(
        groupTitle("SOUND"), SettingRow("GAME VOLUME", "100%") {}, SettingRow("CLICK SOUND", "ON") {},
        groupTitle("LOOK"), SettingRow("HIGH CONTRAST", "OFF") {}, SettingRow("FONT SIZE", "MEDIUM") {},
    )

    @Test fun showsWhatTheScreenHasUnderItsParts() {
        assertEquals(listOf("SEEING", "FONT SIZE", "HIGH CONTRAST", "HEARING AND VOICE", "GAME VOLUME"), accessibilityRows(list).map { it.label })
        assertEquals(emptyList(), accessibilityRows(emptyList()))
    }

    @Test fun theListKeepsItsRowsAndLeadsLookWithThePage() {
        FlaggedFeatures.accessibility = true
        val rows = regroupSettings(list + accessibilityRow {}!!) {}
        assertTrue(rows.map { it.label }.containsAll(listOf("GAME VOLUME", "HIGH CONTRAST", "FONT SIZE")))
        assertEquals("ACCESSIBILITY", rows[rows.indexOfFirst { it.label == "LOOK" } + 1].label)
    }

    @Test fun noRowTwice() = ACCESS_PARTS.flatMap { it.second }.let { assertEquals(it.size, it.toSet().size) }

    @Test fun notThereWithoutItsFlag() = assertNull(accessibilityRow {})
}
