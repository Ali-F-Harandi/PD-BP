package com.pokedaisy.app

import android.app.Application
import okio.Path.Companion.toOkioPath

/** Process start: counts the app open (for CrashReports' one-time ask) and applies the crash-report choice. */
class PokeDaisyApp : Application() {
    /**
     * The device's own controller has no L3 / R3 to press ([Hotkeys.noStickClicks]): the Retroid Pocket Classic by name
     * (no sticks, but its controller driver lists the stick buttons anyway), else a gamepad that says it has neither.
     * No gamepad (a phone) or one with them: false.
     */
    private fun noStickClicks(): Boolean = runCatching {
        if (android.os.Build.MODEL.equals("Retroid Pocket Classic", ignoreCase = true)) return@runCatching true
        val pads = android.view.InputDevice.getDeviceIds().toList().mapNotNull { id -> android.view.InputDevice.getDevice(id) }.filter { d ->
            !d.isVirtual && (d.sources and android.view.InputDevice.SOURCE_GAMEPAD) == android.view.InputDevice.SOURCE_GAMEPAD &&
                d.hasKeys(android.view.KeyEvent.KEYCODE_BUTTON_A)[0]
        }
        pads.isNotEmpty() && pads.none { pad: android.view.InputDevice ->
            pad.hasKeys(android.view.KeyEvent.KEYCODE_BUTTON_THUMBL, android.view.KeyEvent.KEYCODE_BUTTON_THUMBR).all { it }
        }
    }.getOrDefault(false)

    override fun onCreate() {
        super.onCreate()
        // Bug reports' log (Diagnostics): this process's log kept on the device from its first line.
        Diagnostics.start(this)
        // Debug builds: the main thread's stack logged whenever it stops for 300 ms or more.
        UiStallWatch.start(this)
        BugReports.flushQueued(this)
        // The 3DS core may be a download (NativePacks): where to look for it.
        com.pokedaisy.app.n3ds.N3dsNative.attach(this)
        // Before anything reads the settings the next release's batches change.
        FeatureFlags.applyBatches(this)
        // The data code reads the emulator through MgbaCore (companion/data/EmulatorCore.kt).
        com.pokedaisy.app.companion.data.EmulatorCore.current = MgbaEmulatorCore
        // The app's files folder, where the screens find the art RomArt rebuilt from the player's ROMs.
        com.pokedaisy.app.companion.data.RomArt.filesDir = filesDir.toOkioPath()
        // The data code's log lines (companion/data/Logs.kt) go to Android's log.
        com.pokedaisy.app.companion.data.Logs.sink = com.pokedaisy.app.companion.data.Logs.Sink { tag, warning, message, error ->
            if (warning) android.util.Log.w(tag, message, error) else android.util.Log.i(tag, message)
        }
        // THEME and DARK MODE are saved in the app's Prefs.
        com.pokedaisy.app.companion.ui.theme.ThemeStore.current =
            com.pokedaisy.app.companion.ui.theme.PrefsThemeStore(Prefs(this))
        // The look a player starts on, decided once: a new install on VIEW MODERN, an update keeps its view and is asked about
        // CUSTOMIZE on the Library (FirstLook). Before anything reads the look.
        val freshInstall = runCatching {
            packageManager.getPackageInfo(packageName, 0).let { it.firstInstallTime == it.lastUpdateTime }
        }.getOrDefault(false)
        com.pokedaisy.app.companion.FirstLook.settle(Prefs(this), freshInstall)
        com.pokedaisy.app.companion.ui.DocsSources.current = StoreDocsSource(this)
        // The screens' fonts (Pixel Operator and its fallbacks, the manual's, a game's own) from the app's assets.
        com.pokedaisy.app.companion.ui.theme.FontSource.current = AndroidFonts(this)
        // The screens' pictures: Bitmaps made from pixels, image files decoded by BitmapFactory.
        com.pokedaisy.app.companion.ui.PictureCodec.current = AndroidPictures
        // SETTINGS > MY LOOK: the player's fonts, themes and pictures (read before the theme and font are put on).
        com.pokedaisy.app.companion.ui.theme.CustomLook.dir = filesDir.toOkioPath() / "look"
        com.pokedaisy.app.companion.ui.theme.AnimatedPictures.host = AndroidAnimatedPictures()
        runCatching { com.pokedaisy.app.companion.ui.theme.CustomLook.load() }
        // Dates and times the device's way (STATES' save times).
        // The clock (HOME's) follows the device's 12 / 24-hour setting, like the status bar's.
        val app = this
        com.pokedaisy.app.companion.ui.DeviceDates.current = object : com.pokedaisy.app.companion.ui.DeviceDates by JvmDeviceDates {
            override fun shortTime(epochMillis: Long): String =
                android.text.format.DateFormat.getTimeFormat(app).format(java.util.Date(epochMillis))
        }
        // Cheat codes checked by mGBA's own parser.
        com.pokedaisy.app.cheats.CheatParser.current = com.pokedaisy.app.cheats.MgbaCheatParser
        // The NEW tags' week starts with the first launch of a build that has the feature.
        Prefs(this).let { p -> com.pokedaisy.app.companion.NewFeatures.init(p.newFeatureSince, { p.newFeatureSince = it }) }
        // SETTINGS' DESCRIPTIONS / GROUP TABS, kept across launches.
        Prefs(this).let { p ->
            com.pokedaisy.app.companion.ui.SettingsLook.descriptions = p.settingsDescriptions
            com.pokedaisy.app.companion.ui.SettingsLook.tabs = p.settingsTabs
            com.pokedaisy.app.companion.ui.SettingsLook.onChange = { d, t -> p.settingsDescriptions = d; p.settingsTabs = t }
            com.pokedaisy.app.companion.ui.CompanionSkins.enabled = p.gameLook
            com.pokedaisy.app.companion.ui.CompanionSkins.onChange = { p.gameLook = it }
            com.pokedaisy.app.companion.ui.AreaMapChoice.load(com.pokedaisy.app.companion.ui.MapOpensOn.of(p.mapOpensOn))
            com.pokedaisy.app.companion.ui.AreaMapChoice.onChange = { p.mapOpensOn = it.id }
            com.pokedaisy.app.companion.ui.AreaMapChoice.loadZoom(p.areaMapZoom.takeIf { it > 0f })
            com.pokedaisy.app.companion.ui.AreaMapChoice.onZoomChange = { p.areaMapZoom = it ?: 0f }
        }
        // No L3 / R3 on the device's controller: QUICK MENU on Y, COMPANION on X (read before any hotkeys file is).
        Hotkeys.noStickClicks = noStickClicks()
        val prefs = Prefs(this)
        prefs.appOpenCount = (prefs.appOpenCount + 1).coerceAtMost(1000)
        CrashReports.apply(prefs.crashReportsEnabled)
        // SOUND > GAME VOLUME / MUTE GAME: every player of the game's sound reads it from here.
        GameVolume.load(prefs)
        AudioEffects.load(prefs)
        // TOUCH CONTROLS > SKIN: Delta skins' PDF / PNG pictures.
        com.pokedaisy.app.companion.ui.SkinImages.decode = SkinBitmaps::decode
        com.pokedaisy.app.companion.data.onGameIdentified = { kind, how ->
            CrashReports.gameIdentified(kind, how)
            Diagnostics.gameIdentified(kind, how)
        }
        SaveBackups.settings = SaveBackups.Settings.from(prefs)
        ScreenScraperClient.enabled = FeatureFlags.screenScraper(this)
        // CLOUD SYNC (hidden): its sign-in read back, if the flag is on and the build has the project's keys.
        com.pokedaisy.app.cloud.Cloud.init(this)
        FeatureFlags.applyBlocked(this)
        FeatureFlags.applyMysteryDungeon(this)
        FeatureFlags.applySaveEditorHacks(this)
        // Game kits (FeatureFlags.gameKits): the kept ones read into the registry the Poller and the library look in.
        runCatching { GameKitFiles.load(this) }
        // LIGHT COMPANION: the player's pick, and AUTO's verdict (a device that looks weak, or whose buttons came late before).
        com.pokedaisy.app.companion.LightCompanion.mode = com.pokedaisy.app.companion.LightCompanionMode.of(prefs.lightCompanion)
        com.pokedaisy.app.companion.LightCompanion.deviceWeak = prefs.lightCompanionMeasured || DevicePerformance.looksWeak(this)
        // DS CORE's AUTO (companion.DsCore): DSperate on a weak device or a 32-bit Android.
        com.pokedaisy.app.companion.DsCore.deviceWeak = DevicePerformance.looksWeak(this)
        com.pokedaisy.app.companion.DsCore.is64Bit = android.os.Process.is64Bit()
        // BananaDS's library is AArch64 only and uses native ELF TLS (Android 10+): offered only where it can start.
        com.pokedaisy.app.companion.DsCore.bananaRuns = android.os.Process.is64Bit() &&
            android.os.Build.SUPPORTED_64_BIT_ABIS.firstOrNull() == "arm64-v8a" && android.os.Build.VERSION.SDK_INT >= 29
    }
}
