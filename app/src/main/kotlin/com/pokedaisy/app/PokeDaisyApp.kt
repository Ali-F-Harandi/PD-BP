package com.pokedaisy.app

import android.app.Application
import okio.Path.Companion.toOkioPath

/** Process start: counts the app open (for CrashReports' one-time ask) and applies the crash-report choice. */
class PokeDaisyApp : Application() {
    /** The marks on what L, R and the like do ([com.pokedaisy.app.companion.ui.PadHints]): while there's a controller, the device's own or not. */
    private fun watchControllers() {
        fun look() { com.pokedaisy.app.companion.ui.PadHints.shown = runCatching { Controllers.anyConnected() }.getOrDefault(false) }
        look()
        getSystemService(android.hardware.input.InputManager::class.java)?.registerInputDeviceListener(
            object : android.hardware.input.InputManager.InputDeviceListener {
                override fun onInputDeviceAdded(id: Int) = look()
                override fun onInputDeviceRemoved(id: Int) = look()
                override fun onInputDeviceChanged(id: Int) = look()
            }, android.os.Handler(android.os.Looper.getMainLooper()))
    }

    /** REDUCE MOTION's AUTO: Android's Remove animations (which sets the animations' length to nothing), now and as it changes. */
    private fun followRemoveAnimations() {
        fun look() {
            com.pokedaisy.app.companion.ReduceMotion.system = android.provider.Settings.Global.getFloat(
                contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
        }
        look()
        contentResolver.registerContentObserver(
            android.provider.Settings.Global.getUriFor(android.provider.Settings.Global.ANIMATOR_DURATION_SCALE), false,
            object : android.database.ContentObserver(android.os.Handler(android.os.Looper.getMainLooper())) {
                override fun onChange(selfChange: Boolean) = look()
            })
    }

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

    /** [CatchIndexService]'s process: which games are read, and how; no screens, no crash reports, no settings written. */
    private fun startForReading() {
        com.pokedaisy.app.companion.data.Logs.sink = com.pokedaisy.app.companion.data.Logs.Sink { tag, _, message, error ->
            android.util.Log.i(tag, message, error)
        }
        FeatureFlags.applyBatches(this)
        FeatureFlags.applyBlocked(this)
        FeatureFlags.applyMysteryDungeon(this)
        runCatching { GameKitFiles.load(this) }
        com.pokedaisy.app.companion.data.BestEffortStore.dir = filesDir.toOkioPath()
    }

    override fun onCreate() {
        super.onCreate()
        com.pokedaisy.app.companion.WebCompanionControl.supported = true
        if (CatchIndexService.isItsProcess()) return startForReading()
        // Bug reports' log (Diagnostics): this process's log kept on the device from its first line.
        Diagnostics.start(this)
        // A Game Boy helper's free-field check that said NOT NOW, with the RAM it read (beta reports: NOT NOW on the field).
        com.pokedaisy.app.companion.data.GbField.refusedLog = { Diagnostics.note(android.util.Log.INFO, Diagnostics.TAG, it) }
        // Debug builds: the main thread's stack logged whenever it stops for 300 ms or more.
        UiStallWatch.start(this)
        BugReports.flushQueued(this)
        // Full GPU clocks a crash left on (the driver keeps them for the whole device): back to normal.
        GpuClocks.init(this)
        // The 3DS core may be a download (NativePacks): where to look for it.
        com.pokedaisy.app.n3ds.N3dsNative.attach(this)
        // 3DS CORE's AZAHAR RF: built in, and a Snapdragon (its Adreno GPU), the only GPU the fork is made for.
        com.pokedaisy.app.companion.N3dsCore.rfRuns = FeatureFlags.n3dsRf() && com.pokedaisy.app.n3ds.N3dsNative.adrenoGpu()
        // Before anything reads the settings the next release's batches change.
        FeatureFlags.applyBatches(this)
        // The data code reads the emulator through MgbaCore (companion/data/EmulatorCore.kt).
        com.pokedaisy.app.companion.data.EmulatorCore.current = MgbaEmulatorCore
        // The data code's log lines (companion/data/Logs.kt) go to Android's log.
        com.pokedaisy.app.companion.data.Logs.sink = com.pokedaisy.app.companion.data.Logs.Sink { tag, warning, message, error ->
            // The shared code's diagnostic lines (the DS party SWITCH's): kept in a bug report even where the firmware
            // drops the app's info lines.
            if (tag == Diagnostics.TAG && error == null) Diagnostics.note(if (warning) android.util.Log.WARN else android.util.Log.INFO, tag, message)
            else if (warning) android.util.Log.w(tag, message, error) else android.util.Log.i(tag, message)
        }
        val prefs = Prefs(this)
        // SETTINGS > DETAILED LOG: what led up to a bug, in the log Diagnostics keeps.
        com.pokedaisy.app.diag.Trail.sink = { Diagnostics.note(android.util.Log.INFO, com.pokedaisy.app.diag.Trail.TAG, it) }
        com.pokedaisy.app.companion.DetailedLog.load(prefs, beta = BuildConfig.DEBUG || '-' in BuildConfig.VERSION_NAME)
        registerActivityLifecycleCallbacks(TrailLifecycle)
        registerComponentCallbacks(TrailLifecycle)
        // The look a player starts on, decided once: a new install on VIEW MODERN, an update keeps its view and is asked about
        // CUSTOMIZE on the Library (FirstLook). Before anything reads the look.
        val freshInstall = runCatching {
            packageManager.getPackageInfo(packageName, 0).let { it.firstInstallTime == it.lastUpdateTime }
        }.getOrDefault(false)
        // SETTINGS > MY LOOK animated pictures host, then shared RomArt / ThemeStore / FirstLook / CustomLook / NewFeatures /
        // SettingsLook / CompanionSkins / LightCompanion startup wiring.
        com.pokedaisy.app.companion.ui.theme.AnimatedPictures.host = AndroidAnimatedPictures()
        com.pokedaisy.app.companion.SharedStartup.installLookAndPrefs(
            filesDir = filesDir.toOkioPath(),
            prefs = prefs,
            freshInstall = freshInstall,
            deviceWeak = DevicePerformance.looksWeak(this),
        )
        followRemoveAnimations()
        com.pokedaisy.app.companion.ui.DocsSources.current = StoreDocsSource(this)
        // The screens' fonts (Pixel Operator and its fallbacks, the manual's, a game's own) from the app's assets.
        com.pokedaisy.app.companion.ui.theme.FontSource.current = AndroidFonts(this)
        // The screens' pictures: Bitmaps made from pixels, image files decoded by BitmapFactory.
        com.pokedaisy.app.companion.ui.PictureCodec.current = AndroidPictures
        // Dates and times the device's way (STATES' save times).
        // The clock (HOME's) follows the device's 12 / 24-hour setting, like the status bar's.
        val app = this
        com.pokedaisy.app.companion.ui.DeviceDates.current = object : com.pokedaisy.app.companion.ui.DeviceDates by JvmDeviceDates {
            override fun shortTime(epochMillis: Long): String =
                android.text.format.DateFormat.getTimeFormat(app).format(java.util.Date(epochMillis))
        }
        // Cheat codes checked by mGBA's own parser.
        com.pokedaisy.app.cheats.CheatParser.current = com.pokedaisy.app.cheats.MgbaCheatParser
        // COMPANION > MAP OPENS ON / the AREA map's zoom and items, kept across launches.
        com.pokedaisy.app.companion.ui.AreaMapChoice.load(com.pokedaisy.app.companion.ui.MapOpensOn.of(prefs.mapOpensOn))
        com.pokedaisy.app.companion.ui.AreaMapChoice.onChange = { prefs.mapOpensOn = it.id }
        com.pokedaisy.app.companion.ui.AreaMapChoice.loadZoom(prefs.areaMapZoom.takeIf { it > 0f })
        com.pokedaisy.app.companion.ui.AreaMapChoice.onZoomChange = { prefs.areaMapZoom = it ?: 0f }
        com.pokedaisy.app.companion.ui.AreaMapChoice.loadItems(prefs.mapItems)
        com.pokedaisy.app.companion.ui.AreaMapChoice.onItemsChange = { prefs.mapItems = it }
        // No L3 / R3 on the device's controller: QUICK MENU on Y, COMPANION on X (read before any hotkeys file is).
        Hotkeys.noStickClicks = noStickClicks()
        watchControllers()
        com.pokedaisy.app.companion.SharedStartup.countAppOpen(prefs)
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
        // DS CORE's AUTO (companion.DsCore): DSperate on a weak device or a 32-bit Android.
        com.pokedaisy.app.companion.DsCore.deviceWeak = DevicePerformance.looksWeak(this)
        com.pokedaisy.app.companion.DsCore.is64Bit = android.os.Process.is64Bit()
        // BananaDS's library is AArch64 only and uses native ELF TLS (Android 10+): offered only where it can start.
        com.pokedaisy.app.companion.DsCore.bananaRuns = android.os.Process.is64Bit() &&
            android.os.Build.SUPPORTED_64_BIT_ABIS.firstOrNull() == "arm64-v8a" && android.os.Build.VERSION.SDK_INT >= 29
    }
}
