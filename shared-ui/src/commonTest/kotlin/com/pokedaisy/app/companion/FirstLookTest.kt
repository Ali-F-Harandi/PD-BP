package com.pokedaisy.app.companion

import com.pokedaisy.app.Prefs
import com.pokedaisy.app.companion.ui.theme.AppFont
import com.pokedaisy.app.companion.ui.theme.AppView
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** A new install starts on MODERN with no look windows; an update keeps its view and is asked about CUSTOMIZE once. */
class FirstLookTest {
    private class Store(val values: MutableMap<String, Any?> = mutableMapOf()) : PreferenceStore {
        override fun keys() = values.keys.toSet()
        override fun contains(key: String) = values.containsKey(key)
        override fun getBoolean(key: String, default: Boolean) = values[key] as? Boolean ?: default
        override fun getInt(key: String, default: Int) = values[key] as? Int ?: default
        override fun getLong(key: String, default: Long) = values[key] as? Long ?: default
        override fun getFloat(key: String, default: Float) = values[key] as? Float ?: default
        override fun getString(key: String, default: String?) = values[key] as? String ?: default
        override fun write(values: Map<String, Any?>) {
            for ((k, v) in values) if (v == null) this.values.remove(k) else this.values[k] = v
        }
    }

    @BeforeTest fun on() { FlaggedFeatures.modernLook = true }
    @AfterTest fun off() { FlaggedFeatures.modernLook = false }

    @Test fun itsNumbersAreTheLooks() {
        assertEquals(AppView.MODERN.ordinal, FirstLook.VIEW_MODERN)
        assertEquals(AppFont.MODERN.ordinal, FirstLook.FONT_MODERN)
    }

    @Test fun aNewInstallStartsOnModernWithItsFontAndNoAsk() {
        val prefs = Prefs(Store())
        FirstLook.settle(prefs, freshInstall = true)
        assertEquals(AppView.MODERN.ordinal, prefs.appView)
        assertEquals(AppFont.MODERN.ordinal, prefs.appFont)
        assertEquals(AppFont.PIXEL_SMALL.ordinal, prefs.appFontRetro, "RETRO gives back the default pixel font")
        assertFalse(FirstLook.askDue(prefs))
        assertTrue(prefs.appViewAsked)
    }

    @Test fun anUpdateKeepsItsViewAndIsAskedOnce() {
        val prefs = Prefs(Store(mutableMapOf("app_font" to AppFont.SMOOTH.ordinal)))
        FirstLook.settle(prefs, freshInstall = false)
        assertEquals(AppView.RETRO.ordinal, prefs.appView)
        assertEquals(AppFont.SMOOTH.ordinal, prefs.appFont)
        assertTrue(FirstLook.askDue(prefs))
        assertTrue(prefs.appViewAsked, "VIEW's own pick gave way to CUSTOMIZE's ask")
        prefs.customizeAsk = FirstLook.ASK_LATER
        assertTrue(FirstLook.askDue(prefs))
        prefs.customizeAsk = FirstLook.ASK_DONE
        assertFalse(FirstLook.askDue(prefs))
    }

    @Test fun itIsDecidedOnceAndNeverUndoesAPlayersPick() {
        val prefs = Prefs(Store())
        FirstLook.settle(prefs, freshInstall = true)
        prefs.appView = AppView.RETRO.ordinal
        FirstLook.settle(prefs, freshInstall = true)
        assertEquals(AppView.RETRO.ordinal, prefs.appView)
        // A later start after an update doesn't bring the ask back either.
        FirstLook.settle(prefs, freshInstall = false)
        assertFalse(FirstLook.askDue(prefs))
    }

    @Test fun withTheBatchOffNothingIsDecided() {
        FlaggedFeatures.modernLook = false
        val prefs = Prefs(Store())
        FirstLook.settle(prefs, freshInstall = true)
        assertFalse(prefs.lookSettled)
        assertFalse(FirstLook.askDue(prefs))
    }
}
