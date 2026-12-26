package com.pokedaisy.app.companion

import com.pokedaisy.app.Prefs
import com.pokedaisy.app.companion.data.PmdRed
import com.pokedaisy.app.companion.data.RomArt
import com.pokedaisy.app.companion.data.save.GbSaves
import com.pokedaisy.app.companion.data.save.SaveEditorHacks
import com.pokedaisy.app.companion.ui.CompanionSkins
import com.pokedaisy.app.companion.ui.SettingsLook
import com.pokedaisy.app.companion.ui.theme.CustomLook
import com.pokedaisy.app.companion.ui.theme.PrefsThemeStore
import com.pokedaisy.app.companion.ui.theme.ThemeStore
import okio.Path

/**
 * Shared startup wiring used by both Android ([com.pokedaisy.app.PokeDaisyApp]) and iOS
 * ([com.pokedaisy.app.ios.IosHosts]) so both platforms initialize the same 1.7.0 feature flags,
 * look persistence, and companion runtime defaults.
 */
object SharedStartup {
    /**
     * Enables the 1.7.0 shared/shared-ui feature defaults (matching Android's `app/build.gradle.kts`):
     * every 1.7.0 [FlaggedFeatures] batch plus Mystery Dungeon ([PmdRed.enabled]) and ROM-hack save tools
     * ([SaveEditorHacks.enabled]).
     */
    fun enableReleaseDefaults() {
        FlaggedFeatures.settingsPlus = true
        FlaggedFeatures.modernLook = true
        FlaggedFeatures.gameSettings = true
        FlaggedFeatures.homeTab = true
        FlaggedFeatures.shinyHunt = true
        FlaggedFeatures.spoilerFree = true
        FlaggedFeatures.missions = true
        PmdRed.enabled = true
        SaveEditorHacks.enabled = true
        GbSaves.enabled = true
    }

    /** Counts this app start for the Library's asks (crash reports, support): capped, so the pref never grows. */
    fun countAppOpen(prefs: Prefs) {
        prefs.appOpenCount = (prefs.appOpenCount + 1).coerceAtMost(1000)
    }

    /**
     * Wires [RomArt], [ThemeStore], [FirstLook], [CustomLook], [NewFeatures], [SettingsLook],
     * [CompanionSkins], and [LightCompanion] from [prefs] and [filesDir]. Call after feature flags
     * are set so [FirstLook.settle] and [CustomLook.load] see [FlaggedFeatures.modernLook].
     */
    fun installLookAndPrefs(
        filesDir: Path,
        prefs: Prefs,
        freshInstall: Boolean,
        deviceWeak: Boolean = false,
    ) {
        RomArt.filesDir = filesDir
        ThemeStore.current = PrefsThemeStore(prefs)
        FirstLook.settle(prefs, freshInstall)
        CustomLook.dir = filesDir / "look"
        runCatching { CustomLook.load() }
        NewFeatures.init(prefs.newFeatureSince, save = { prefs.newFeatureSince = it })
        SettingsLook.descriptions = prefs.settingsDescriptions
        SettingsLook.tabs = prefs.settingsTabs
        com.pokedaisy.app.companion.ui.GuideHints.on = prefs.guideHints
        com.pokedaisy.app.companion.ui.GuideHints.onChange = { prefs.guideHints = it }
        com.pokedaisy.app.companion.ui.WildUncaughtOnly.on = prefs.wildUncaughtOnly
        com.pokedaisy.app.companion.ui.WildUncaughtOnly.onChange = { prefs.wildUncaughtOnly = it }
        SettingsLook.onChange = { d, t ->
            prefs.settingsDescriptions = d
            prefs.settingsTabs = t
        }
        CompanionSkins.enabled = prefs.gameLook
        CompanionSkins.onChange = { prefs.gameLook = it }
        TextShadows.on = prefs.textShadows
        TextShadows.onChange = { prefs.textShadows = it }
        ReduceMotion.mode = ReduceMotionMode.of(prefs.reduceMotion)
        ReduceMotion.onChange = { prefs.reduceMotion = it.id }
        LightCompanion.mode = LightCompanionMode.of(prefs.lightCompanion)
        LightCompanion.deviceWeak = prefs.lightCompanionMeasured || deviceWeak
        com.pokedaisy.app.companion.ui.CompanionTweaks.load { prefs.tweak(it) }
    }
}
