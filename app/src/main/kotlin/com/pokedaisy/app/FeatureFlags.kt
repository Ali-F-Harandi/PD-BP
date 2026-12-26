package com.pokedaisy.app

import android.content.Context
import java.io.File

/**
 * Features merged but not shown to players yet. Each is off unless one of these turns it on:
 *
 * - **the build**: `./gradlew assembleDebug -Ppokedaisy.screenScraper=true`, or `pokedaisy.screenScraper=true` in the
 *   untracked local.properties (app/build.gradle.kts writes it into [BuildConfig]);
 * - **a marker file on the device**, for an APK already installed (any build, no reinstall):
 *   `adb shell mkdir -p /sdcard/Android/data/com.pokedaisy.app/files/features` then
 *   `adb shell touch /sdcard/Android/data/com.pokedaisy.app/files/features/screenscraper`; delete the file to turn it off.
 *   Read each time a screen asks, so it takes effect on the next library menu.
 */
object FeatureFlags {
    /**
     * ScreenScraper: game media for the library and the launcher, Settings > ScreenScraper, setup's GAME MEDIA step and
     * the update's "set it up?" popup. On for 1.7.0 (every call needs the app's developer login, a build secret); marker
     * `screenscraper`. Read into [ScreenScraperClient.enabled] when the process and the library start.
     */
    fun screenScraper(context: Context): Boolean =
        BuildConfig.FEATURE_SCREENSCRAPER || marker(context, "screenscraper") || modernLook(context)

    /** The first batch for the next release ([com.pokedaisy.app.companion.FlaggedFeatures.settingsPlus]); marker `settings-plus`. */
    fun settingsPlus(context: Context): Boolean = BuildConfig.FEATURE_SETTINGS_PLUS || marker(context, "settings-plus")

    /** The second batch for the next release ([com.pokedaisy.app.companion.FlaggedFeatures.modernLook]), ScreenScraper with
     * it; marker `modern-look`. */
    fun modernLook(context: Context): Boolean = BuildConfig.FEATURE_MODERN_LOOK || marker(context, "modern-look")

    /** [com.pokedaisy.app.companion.FlaggedFeatures.gameSettings]: SETTINGS FOR; marker `game-settings`. */
    fun gameSettings(context: Context): Boolean = BuildConfig.FEATURE_GAME_SETTINGS || marker(context, "game-settings")

    /** [com.pokedaisy.app.companion.FlaggedFeatures.homeTab]: the companion's HOME tab; marker `home-tab`. */
    fun homeTab(context: Context): Boolean = BuildConfig.FEATURE_HOME_TAB || marker(context, "home-tab")

    /** The third ([com.pokedaisy.app.companion.FlaggedFeatures.shinyHunt]): the HUNT tab; marker `shiny-hunt`. */
    fun shinyHunt(context: Context): Boolean = BuildConfig.FEATURE_SHINY_HUNT || marker(context, "shiny-hunt")

    /**
     * Game kits (docs/plans/game-kits.md): Settings > LIBRARY > GAME KITS, the library's ADD A GAME KIT, kits read by the
     * Poller ([com.pokedaisy.app.companion.kits.GameKitRegistry]) and official kits fetched. Off: none of it shows, kits
     * already added are kept but not read. Marker `game-kits`.
     */
    fun gameKits(context: Context): Boolean = BuildConfig.FEATURE_GAME_KITS || marker(context, "game-kits")

    /** The fourth ([com.pokedaisy.app.companion.FlaggedFeatures.spoilerFree]): SPOILERS; marker `spoiler-free`. */
    fun spoilerFree(context: Context): Boolean = BuildConfig.FEATURE_SPOILER_FREE || marker(context, "spoiler-free")

    /** The MISSIONS tab ([com.pokedaisy.app.companion.FlaggedFeatures.missions]): a game's own mission log; marker
     * `missions`. On for 1.7.0 (2026-11-29, the user's call). */
    fun missions(context: Context): Boolean = BuildConfig.FEATURE_MISSIONS || marker(context, "missions")

    /** GAME FONT and READ ALOUD (docs/plans/accessibility.md): off; `-Ppokedaisy.accessibility=true`, marker `accessibility`
     * (`dialogue-font`, its first name, still counts: the test devices have it). */
    fun accessibility(context: Context): Boolean =
        BuildConfig.FEATURE_ACCESSIBILITY || marker(context, "accessibility") || marker(context, "dialogue-font")

    /** Both batches into [com.pokedaisy.app.companion.FlaggedFeatures]: at the process's start, before anything reads the
     * settings they change, and again as the library, Settings and a game start (a marker added meanwhile). */
    fun applyBatches(context: Context) {
        com.pokedaisy.app.companion.FlaggedFeatures.settingsPlus = settingsPlus(context)
        com.pokedaisy.app.companion.FlaggedFeatures.modernLook = modernLook(context)
        com.pokedaisy.app.companion.FlaggedFeatures.gameSettings = gameSettings(context)
        com.pokedaisy.app.companion.FlaggedFeatures.homeTab = homeTab(context)
        com.pokedaisy.app.companion.FlaggedFeatures.shinyHunt = shinyHunt(context)
        com.pokedaisy.app.companion.FlaggedFeatures.spoilerFree = spoilerFree(context)
        com.pokedaisy.app.companion.FlaggedFeatures.missions = missions(context)
        com.pokedaisy.app.companion.FlaggedFeatures.accessibility = accessibility(context)
    }

    /**
     * RAOfflineProxy (docs/plans/raofflineproxy.md, achievements/RaOfflineProxy.kt): RetroAchievements through that app's
     * local proxy while it runs, so unlocks earned offline are queued there and sent later. On by default since it was
     * tried on the Thor (2026-11-29); `-Ppokedaisy.raProxy=false` builds without it, marker `ra-proxy`.
     */
    fun raProxy(context: Context): Boolean = BuildConfig.FEATURE_RA_PROXY || marker(context, "ra-proxy")

    /** THE VAULT: the library's TOOLS card and [VaultActivity]. On since 1.7.3 (the user, 2026-12-24), Android only: iPhone and the desktop keep their own off. */
    fun vault(context: Context): Boolean = BuildConfig.FEATURE_VAULT || marker(context, "vault")

    /** CO-OP: the link to a paired partner, its Settings group and invite links. Off until it ships; marker `coop`. */
    fun coop(context: Context): Boolean = BuildConfig.FEATURE_COOP || marker(context, "coop")

    /**
     * PC fan games (Pokemon Essentials on the mkxp-z core, docs/specs/pc-fan-games.md): the library's TOOLS card and
     * [PcGameActivity]. Off: not launched yet (the user's call, 2026-12-01; `-Ppokedaisy.pcGames=true` builds with them); marker `pc-games`.
     */
    fun pcGames(context: Context): Boolean = BuildConfig.FEATURE_PC_GAMES || marker(context, "pc-games")

    /**
     * CLOUD SYNC: every game's save in the project's Firebase, its Settings pages, the library's cloud tags and the check
     * before a game starts. Off by default (the user's call for 1.7.0: `-Ppokedaisy.cloudSync=true`); marker `cloudsync`.
     * Only hides the screens: the server lets in only the accounts on its invite list ([com.pokedaisy.app.cloud.CloudConfig]).
     */
    fun cloudSync(context: Context): Boolean = BuildConfig.FEATURE_CLOUDSYNC || marker(context, "cloudsync")

    /**
     * Pokémon Mystery Dungeon (Red Rescue Team, Explorers of Sky / Time / Darkness): detected and read, with screens of its
     * own (TEAM / DUNGEON / JOBS); off, the library calls them NOT SUPPORTED and nothing is read. On for 1.7.0;
     * `-Ppokedaisy.mysteryDungeon=false` builds without it, or the marker `mysterydungeon`. Read into
     * [com.pokedaisy.app.companion.data.PmdRed.enabled] when the process, the library and a game start.
     */
    fun mysteryDungeon(context: Context): Boolean = BuildConfig.FEATURE_MYSTERY_DUNGEON || marker(context, "mysterydungeon")

    /**
     * ROM hacks' saves in the SAVE EDITOR and what's built on it (TRADE SAVES, COLLECTION, MISSING, PAL PARK, POKé TRANSFER,
     * cloud trades, the web's rules sheets): off, only retail carts (and carts edited in place under retail's layout) read.
     * On for 1.7.0 (2026-11-29, the user's call); `-Ppokedaisy.saveEditorHacks=false` builds without it, or the marker
     * `save-editor-hacks`. Read into [com.pokedaisy.app.companion.data.save.SaveEditorHacks.enabled] when the process, the
     * library, the editor and a game start.
     */
    fun saveEditorHacks(context: Context): Boolean = BuildConfig.FEATURE_SAVE_EDITOR_HACKS || marker(context, "save-editor-hacks")

    /**
     * Game Boy and Game Boy Color saves (Red, Blue, Yellow, Gold, Silver, Crystal) in the SAVE EDITOR, TRADE SAVES, COLLECTION
     * and MISSING: `-Ppokedaisy.gbSaves=true` / `false`, or the marker `gb-saves`. Read into
     * [com.pokedaisy.app.companion.data.save.GbSaves.enabled] with [saveEditorHacks].
     */
    fun gbSaves(context: Context): Boolean = BuildConfig.FEATURE_GB_SAVES || marker(context, "gb-saves")

    /** [saveEditorHacks] and [gbSaves] into [com.pokedaisy.app.companion.data.save.SaveEditorHacks.enabled]. */
    fun applySaveEditorHacks(context: Context) {
        com.pokedaisy.app.companion.data.save.SaveEditorHacks.enabled = saveEditorHacks(context)
        com.pokedaisy.app.companion.data.save.GbSaves.enabled = gbSaves(context)
    }

    /** [mysteryDungeon] into [com.pokedaisy.app.companion.data.PmdRed.enabled]. */
    fun applyMysteryDungeon(context: Context) {
        com.pokedaisy.app.companion.data.PmdRed.enabled = mysteryDungeon(context)
    }

    /**
     * 3DS games (Azahar, the n3ds module): built in only with `-Ppokedaisy.n3ds=true` / local.properties, since the
     * library itself is left out of other builds, so there's no marker file for it. Android 10+ only (Azahar's floor).
     */
    fun n3ds(): Boolean = BuildConfig.FEATURE_N3DS && android.os.Build.VERSION.SDK_INT >= 29

    /** The second 3DS core (Azahar RF, the n3dsrf module, docs/plans/azahar-rf-core.md): built in with [n3ds] unless
     * `-Ppokedaisy.n3dsRf=false`. Offered only on an Adreno GPU ([com.pokedaisy.app.companion.N3dsCore.rfRuns]). */
    fun n3dsRf(): Boolean = n3ds() && BuildConfig.FEATURE_N3DS_RF

    /**
     * Wii games (Dolphin, the wii module; docs/plans/battle-revolution.md): built in only with `-Ppokedaisy.wii=true` /
     * local.properties, like [n3ds], so no marker file. Android 10+ only.
     */
    fun wii(): Boolean = BuildConfig.FEATURE_WII && android.os.Build.VERSION.SDK_INT >= 29

    /**
     * Blocked games ([com.pokedaisy.app.companion.data.BlockedGames]) play with every feature, only tagged BLOCKED in the
     * library: always in a debug build, else with `-Ppokedaisy.allowBlocked=true` or the marker `allow-blocked`. Off in a
     * release, where they play as plain games. Read into [com.pokedaisy.app.companion.data.BlockedGames.enforced] when the
     * process, the library and a game start.
     */
    fun allowBlocked(context: Context): Boolean =
        (BuildConfig.DEBUG && !BuildConfig.FEATURE_KEEP_BLOCKED) || BuildConfig.FEATURE_ALLOW_BLOCKED || marker(context, "allow-blocked")

    /** [allowBlocked] into [com.pokedaisy.app.companion.data.BlockedGames.enforced]. */
    fun applyBlocked(context: Context) {
        com.pokedaisy.app.companion.data.BlockedGames.enforced = !allowBlocked(context)
    }

    private fun marker(context: Context, name: String): Boolean =
        runCatching { File(File(AppStorage.root(context), "features"), name).isFile }.getOrDefault(false)
}
