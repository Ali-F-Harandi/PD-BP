package com.pokedaisy.app.companion

import com.pokedaisy.app.Prefs
import com.pokedaisy.app.companion.data.MissionLogs
import com.pokedaisy.app.companion.data.PmdRed
import com.pokedaisy.app.companion.data.RomArt
import com.pokedaisy.app.companion.data.save.GbSaves
import com.pokedaisy.app.companion.data.save.SaveEditorHacks
import com.pokedaisy.app.companion.ui.CompanionSkins
import com.pokedaisy.app.companion.ui.SettingsLook
import com.pokedaisy.app.companion.ui.theme.AppFont
import com.pokedaisy.app.companion.ui.theme.AppView
import com.pokedaisy.app.companion.ui.theme.CustomLook
import com.pokedaisy.app.companion.ui.theme.ThemeStore
import okio.Path.Companion.toPath
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class SharedStartupTest {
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

    @AfterTest
    fun resetGlobals() {
        FlaggedFeatures.settingsPlus = false
        FlaggedFeatures.modernLook = false
        FlaggedFeatures.gameSettings = false
        FlaggedFeatures.homeTab = false
        FlaggedFeatures.shinyHunt = false
        FlaggedFeatures.spoilerFree = false
        FlaggedFeatures.missions = false
        PmdRed.enabled = false
        SaveEditorHacks.enabled = false
        SettingsLook.descriptions = true
        SettingsLook.tabs = true
        SettingsLook.onChange = null
        CompanionSkins.enabled = true
        CompanionSkins.onChange = null
        LightCompanion.mode = LightCompanionMode.AUTO
        LightCompanion.deviceWeak = false
        CustomLook.dir = null
        ThemeStore.current = null
    }

    @Test
    fun releaseDefaultsEnableAll170SharedFlags() {
        SharedStartup.enableReleaseDefaults()
        assertTrue(FlaggedFeatures.settingsPlus)
        assertTrue(FlaggedFeatures.modernLook)
        assertTrue(FlaggedFeatures.gameSettings)
        assertTrue(FlaggedFeatures.homeTab)
        assertTrue(FlaggedFeatures.shinyHunt)
        assertTrue(FlaggedFeatures.spoilerFree)
        assertTrue(FlaggedFeatures.missions)
        assertTrue(MissionLogs.enabled)
        assertTrue(PmdRed.enabled)
        assertTrue(SaveEditorHacks.enabled)
        assertTrue(GbSaves.enabled)
    }

    @Test
    fun installLookAndPrefsWiresFreshInstallAndPersistence() {
        SharedStartup.enableReleaseDefaults()
        val store = Store(
            mutableMapOf(
                "settings_descriptions" to false,
                "settings_tabs" to false,
                "game_look" to false,
                "light_companion" to LightCompanionMode.ON.id,
                "light_companion_measured_v2" to true,
            ),
        )
        val prefs = Prefs(store)
        val dir = "/tmp/pokedaisy-shared-startup-test".toPath()

        SharedStartup.installLookAndPrefs(dir, prefs, freshInstall = true)

        assertEquals(dir, RomArt.filesDir)
        assertNotNull(ThemeStore.current)
        assertEquals(dir / "look", CustomLook.dir)
        assertEquals(AppView.MODERN.ordinal, prefs.appView)
        assertEquals(AppFont.MODERN.ordinal, prefs.appFont)
        assertFalse(FirstLook.askDue(prefs))
        assertTrue(prefs.newFeatureSince.isNotEmpty())

        // Loaded from prefs and persisted back on change.
        assertFalse(SettingsLook.descriptions)
        assertFalse(SettingsLook.tabs)
        SettingsLook.set(descriptions = true, tabs = false)
        assertTrue(prefs.settingsDescriptions)
        assertFalse(prefs.settingsTabs)

        assertFalse(CompanionSkins.enabled)
        CompanionSkins.onChange?.invoke(true)
        assertTrue(prefs.gameLook)

        assertEquals(LightCompanionMode.ON, LightCompanion.mode)
        assertTrue(LightCompanion.deviceWeak)
        assertTrue(LightCompanion.on)
    }

    @Test
    fun installLookAndPrefsForUpdateKeepsViewAndAsksCustomize() {
        SharedStartup.enableReleaseDefaults()
        val prefs = Prefs(Store())
        val dir = "/tmp/pokedaisy-shared-startup-update-test".toPath()

        SharedStartup.installLookAndPrefs(dir, prefs, freshInstall = false, deviceWeak = false)

        assertEquals(AppView.RETRO.ordinal, prefs.appView)
        assertTrue(FirstLook.askDue(prefs))
        assertEquals(LightCompanionMode.AUTO, LightCompanion.mode)
        assertFalse(LightCompanion.deviceWeak)
    }
}
