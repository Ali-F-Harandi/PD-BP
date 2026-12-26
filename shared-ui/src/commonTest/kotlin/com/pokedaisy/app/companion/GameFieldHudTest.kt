package com.pokedaisy.app.companion

import com.pokedaisy.app.Prefs
import com.pokedaisy.app.companion.data.*
import androidx.compose.ui.geometry.Rect
import com.pokedaisy.app.companion.ui.HudCornerItem
import com.pokedaisy.app.companion.ui.fieldGaugeRect
import com.pokedaisy.app.companion.ui.fieldHudShown
import com.pokedaisy.app.companion.ui.hudCornerPlaces
import kotlin.test.*

class GameFieldHudTest {
    private val field = SnapshotView(connected = true, game = GameKind.EMERALD,
        location = LocationView("Test field", null, 0, 0, 0, 0))

    @Test fun requiresEnabledLandscapeAndSettledField() {
        assertTrue(fieldHudShown(true, false, true, field))
        assertFalse(fieldHudShown(false, false, true, field))
        assertFalse(fieldHudShown(true, true, true, field))
        assertFalse(fieldHudShown(true, false, false, field))
    }

    /** Wild Indigo's Oxygen gauge is drawn at (168, 16) to (232, 32) of the game's picture: the HUD's minimap steps under it. */
    @Test fun cornersKeepOffAGamesOwnGauge() {
        assertNull(fieldGaugeRect(GameKind.EMERALD, 1920f, 1080f, null))
        val expand = fieldGaugeRect(GameKind.WILD_INDIGO, 1920f, 1080f, null)!!
        assertEquals(Rect(1284f, 108f, 1716f, 216f), expand)
        // ORIGINAL's picture, EXPAND's middle and the touch controls' columns (no bottom) all put it at the same place.
        assertEquals(expand, fieldGaugeRect(GameKind.WILD_INDIGO, 1920f, 1080f, Rect(150f, 0f, 1770f, 1080f)))
        assertEquals(expand, fieldGaugeRect(GameKind.WILD_INDIGO, 1920f, 1080f, Rect(300f, 0f, 1600f, Float.MAX_VALUE)))
        // A ZOOM step shrinks it toward the middle.
        assertEquals(Rect(1152f, 284f, 1408f, 348f), fieldGaugeRect(GameKind.WILD_INDIGO, 1920f, 1080f, null, zoom = 6.75f / 4f))
        val box = Rect(20f, 20f, 1900f, 1060f)
        val map = hudCornerPlaces(listOf(HudCornerItem(370f, 240f, right = true, bottom = false)), box, listOf(expand), 7f).single()
        assertEquals(1900f, map.right)
        assertEquals(223f, map.top)
    }

    @Test fun gameTransitionsCannotExposeAnOldPartyOverlay() {
        for (snapshot in listOf(field.copy(connected = false), field.copy(game = null),
            field.copy(unsupported = true), field.copy(inBattle = true),
            field.copy(location = LocationView("", null, 0, 0, 0, 0)),
            field.copy(blocked = BlockedGame("Test", emptySet(), emptySet(), emptySet(), "Blocked")))) {
            assertFalse(fieldHudShown(true, false, true, snapshot))
        }
    }

    @Test fun settingsReuseInstalledPreferenceFormatsAcrossHostRecreation() {
        val store = PrefsCompanionSettingsTest.Store()
        val settings = PrefsCompanionSettingsTest.Settings(Prefs(store))
        settings.setFieldHud(false)
        val style = FieldHudStyle(layout = FieldHudLayout.RAILS, look = FieldHudLook.WHITE_GLASS,
            hidden = setOf(FieldHudPart.PC, FieldHudPart.REPEL))
        settings.setFieldHudStyle(style)
        val reopened = PrefsCompanionSettingsTest.Settings(Prefs(store))
        assertFalse(reopened.fieldHud)
        assertEquals(style, reopened.fieldHudStyle)
        reopened.setFieldHud(true)
        assertTrue(settings.fieldHud)
    }
}
