package com.pokedaisy.app

import com.pokedaisy.app.companion.PreferenceStore
import com.pokedaisy.app.companion.edit
import kotlin.time.Clock
import kotlinx.serialization.json.*
import com.pokedaisy.app.companion.DS_RESOLUTION_MAX
import com.pokedaisy.app.companion.FfMode
import com.pokedaisy.app.companion.GameAspect
import com.pokedaisy.app.AutoZoomMode
import com.pokedaisy.app.companion.GridStrength
import com.pokedaisy.app.companion.ScreenFilter
import com.pokedaisy.app.companion.Smoothing
import com.pokedaisy.app.companion.FfMusicMode
import com.pokedaisy.app.companion.data.LibraryView

/** App preferences, keys and legacy codecs shared by every host. Storage retains each platform's existing format. */
class Prefs(
    private val p: PreferenceStore,
    private val defaults: Defaults = Defaults(),
    private val dsCpuBoostDefault: () -> Boolean = { true },
) {
    /** Existing host defaults where the installed apps differ. An explicitly saved value always wins. */
    data class Defaults(val hotkeysEnabled: Boolean = true, val sidePanelDocked: Boolean = false,
                        val companionWindow: Boolean = true, val battleStyleNames: Boolean = false,
                        val libraryListsJson: Boolean = false, val ffMusicMode: FfMusicMode = FfMusicMode.STEADY,
                        val tabletopControlsBottom: Boolean = false)

    private fun libraryList(raw: String?): List<String> = if (defaults.libraryListsJson) runCatching {
        (raw?.let(Json::parseToJsonElement) as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }.orEmpty()
    }.getOrDefault(emptyList()) else raw?.split("\n")?.filter { it.isNotBlank() }.orEmpty()
    private fun libraryList(values: Collection<String>): String = if (defaults.libraryListsJson)
        JsonArray(values.map(::JsonPrimitive)).toString() else values.joinToString("\n")

    var lastRomPath: String?
        get() = p.getString("last_rom", null)
        set(v) = p.edit().putString("last_rom", v).apply()

    /**
     * Play history, most-recent-first, capped at [RECENT_CAP] ROM paths —
     * backs the Library screen's "Recently Played" row. Deliberately kept
     * separate from [lastRomPath] (which only ever tracks the single most
     * recent play, for the row's "PLAYING" badge) since the two have
     * different callers and different lifetimes.
     */
    fun recentRomPaths(): List<String> =
        libraryList(p.getString("recent_roms", null))

    fun pushRecentRom(path: String) {
        recordPlay(path, Clock.System.now().toEpochMilliseconds(), last = false)
    }

    /** Library launch: keep the last game, recent list and timestamp in the same storage batch. */
    fun recordRomPlayed(path: String, now: Long = Clock.System.now().toEpochMilliseconds()) = recordPlay(path, now, last = true)

    private fun recordPlay(path: String, now: Long, last: Boolean) {
        val updated = (listOf(path) + recentRomPaths().filter { it != path }).take(RECENT_CAP)
        p.edit().putString("recent_roms", libraryList(updated)).putLong("played_$path", now)
            .also { if (last) it.putString("last_rom", path) }.apply()
    }

    fun romPlayTimes(): Map<String, Long> = p.keys().filter { it.startsWith("played_") }
        .associate { it.removePrefix("played_") to p.getLong(it, 0L) }

    /** When the ROM at [path] was last started (the library's LAST PLAYED order); 0 = never, or before this was kept. */
    fun romLastPlayed(path: String): Long = p.getLong("played_$path", 0L)

    /** The library's order: a [LibrarySort] id (NAME, LAST PLAYED, DATE ADDED). */
    var librarySort: Int
        get() = p.getInt("library_sort", 0)   // LibrarySort.NAME
        set(v) = p.edit().putInt("library_sort", v).apply()

    /** The quick views' order the player dragged them into: [LibraryView] ids, comma-separated; empty = the default order. */
    var libraryViewOrder: String
        get() = if (!com.pokedaisy.app.companion.FlaggedFeatures.modernLook) "" else p.getString("library_view_order", "") ?: ""
        set(v) = p.edit().putString("library_view_order", v).apply()

    /** The library's quick view: a [LibraryView] id (ALL, FAVORITES, RECENT, a console, HACKS). */
    var libraryView: Int
        get() = p.getInt("library_view", 0)   // LibraryView.ALL
        set(v) = p.edit().putInt("library_view", v).apply()

    /** 0 = list, 1 = grid — Library screen's view-mode toggle. */
    /** The library's size steps per LIBRARY VIEW (R3 cycles them, [com.pokedaisy.app.companion.LibrarySizes]): "view:step,...". */
    var librarySizes: String
        get() = p.getString("library_sizes", "") ?: ""
        set(v) = p.edit().putString("library_sizes", v).apply()

    var libraryViewMode: Int
        get() = p.getInt("library_view_mode", 0).let { if (!com.pokedaisy.app.companion.FlaggedFeatures.modernLook && it > 1) 0 else it }
        set(v) = p.edit().putInt("library_view_mode", v).apply()

    /** Whether a ROM's cover (keyed by file name, like [romDisplayName]) was
     * explicitly picked by the user rather than auto-captured — a manual
     * cover is never overwritten by a later auto-capture backfill. */
    fun romCoverManual(fileName: String): Boolean = p.getBoolean("cover_manual_${fileName}", false)
    fun setRomCoverManual(fileName: String, manual: Boolean) =
        p.edit().putBoolean("cover_manual_${fileName}", manual).apply()

    /** Where an automatic cover came from ([CoverArtSync.Source] name), for INFO; null = unknown (older covers). */
    fun romCoverSource(fileName: String): String? = p.getString("cover_source_${fileName}", null)
    fun setRomCoverSource(fileName: String, source: String?) = p.edit().apply {
        if (source == null) remove("cover_source_${fileName}") else putString("cover_source_${fileName}", source)
    }.apply()

    /** RetroAchievements account (achievements/RetroAchievements.kt): the username and the
     * login token the server returned - never the password. Both null = signed out. */
    var raUsername: String?
        get() = p.getString("ra_username", null)
        set(v) = p.edit().putString("ra_username", v).apply()
    var raToken: String?
        get() = p.getString("ra_token", null)
        set(v) = p.edit().putString("ra_token", v).apply()

    /** RAOfflineProxy (achievements/RaOfflineProxy.kt): the proxy app the player chose to use, pinned as
     * `package:signing certificate digest` ([com.pokedaisy.app.companion.RaProxy.parsePin]), so an app put in its
     * place by someone else is never sent the login. Null = not chosen. */
    var raProxyPin: String?
        get() = p.getString("ra_proxy_pin", null)
        set(v) = p.edit().putString("ra_proxy_pin", v).apply()
    /** The player said no to using RAOfflineProxy: not asked again (until its app is replaced by another signer). */
    var raProxyDeclined: Boolean
        get() = p.getBoolean("ra_proxy_declined", false)
        set(v) = p.edit().putBoolean("ra_proxy_declined", v).apply()

    /** Achievement popups (Settings > RetroAchievements): unlocks, game complete, leaderboards
     * and the connection notices. Off also mutes the unlock fanfare. */
    var raPopups: Boolean
        get() = p.getBoolean("ra_popups", true)
        set(v) = p.edit().putBoolean("ra_popups", v).apply()

    /** PROGRESS popups only (the "38/50" notices); [raPopups] off hides these too. */
    var raProgressPopups: Boolean
        get() = p.getBoolean("ra_progress_popups", true)
        set(v) = p.edit().putBoolean("ra_progress_popups", v).apply()

    /** [PD-BP] SOFTCORE AS HARDCORE (Settings > RetroAchievements): softcore sessions report
     * unlocks, points and leaderboards as hardcore, while save states and cheats stay available. */
    var raSoftcoreAsHardcore: Boolean
        get() = p.getBoolean("ra_softcore_as_hardcore", true)
        set(v) = p.edit().putBoolean("ra_softcore_as_hardcore", v).apply()

    /** Fast-forward speed cap. 0 = unlimited. */
    var ffMaxSpeed: Float
        get() = p.getFloat("ff_max_speed", 2f)
        set(v) = p.edit().putFloat("ff_max_speed", v).apply()

    /** What fast-forward sounds like. Before the modes it was an on/off
     * "ff_music_enabled": on was today's STEADY, off stays OFF. */
    var ffMusicMode: FfMusicMode
        get() = p.getString("ff_music_mode", null)?.let { n -> FfMusicMode.entries.firstOrNull { it.name == n } }
            ?: if (p.getBoolean("ff_music_enabled", true)) defaults.ffMusicMode else FfMusicMode.OFF
        set(v) = p.edit().putString("ff_music_mode", v.name).apply()

    /** FF SOUNDS: with [ffMusicMode] STEADY, a Game Boy game's sound effects play over the song (sped up), off by default. */
    var ffSounds: Boolean
        get() = p.getBoolean("ff_sounds", false)
        set(v) = p.edit().putBoolean("ff_sounds", v).apply()

    /** Where fast-forward applies: SMART (1x on menus and the region map) or NORMAL. */
    /** REWIND: the last ~20 s kept for the rewind hotkey (memory and a little CPU while on). */
    var rewind: Boolean
        get() = p.getBoolean("rewind", false)
        set(v) = p.edit().putBoolean("rewind", v).apply()

    var ffMode: FfMode
        get() = p.getString("ff_mode", null)?.let { n -> FfMode.entries.firstOrNull { it.name == n } } ?: FfMode.SMART
        set(v) = p.edit().putString("ff_mode", v.name).apply()

    /** What FfMenuWatch learned for a ROM (by CRC): its field's and battle's gMain.callback2, 0 = not yet. */
    fun ffMenuCallbacks(romKey: String): Pair<Long, Long> {
        // v2: before it, the scan could settle on a task's slot instead of gMain (FireRed),
        // and what it learned there is wrong - not carried over.
        val v = p.getString("ff_menu_cb2_v2_$romKey", null)?.split(',') ?: return 0L to 0L
        return (v.getOrNull(0)?.toLongOrNull() ?: 0L) to (v.getOrNull(1)?.toLongOrNull() ?: 0L)
    }

    fun setFfMenuCallbacks(romKey: String, field: Long, battle: Long) =
        p.edit().putString("ff_menu_cb2_v2_$romKey", "$field,$battle").apply()

    /** Fast-forward on/off, remembered across launches (restored alongside
     * [ffMaxSpeed] on every engine creation - fresh boot or resume-from-state
     * alike, since neither carries this Kotlin-side field on its own). */
    var ffToggled: Boolean
        get() = p.getBoolean("ff_toggled", false)
        set(v) = p.edit().putBoolean("ff_toggled", v).apply()

    /** SCENE SPEEDS (GitHub #43 / #85): a battle's / a field text box's / a menu screen's speed while fast-forward is
     * off; 0 = SAME (GAME SPEED's, like the field). Every game. */
    var battleSpeed: Float
        get() = p.getFloat("scene_speed_battle", 0f)
        set(v) = p.edit().putFloat("scene_speed_battle", v).apply()
    var textSpeed: Float
        get() = p.getFloat("scene_speed_text", 0f)
        set(v) = p.edit().putFloat("scene_speed_text", v).apply()
    var menuSpeed: Float
        get() = p.getFloat("scene_speed_menu", 0f)
        set(v) = p.edit().putFloat("scene_speed_menu", v).apply()

    /** SCENE SPEEDS' BIKE / SURF SPEED: riding a bike, surfing (0 = SAME). */
    var bikeSpeed: Float
        get() = p.getFloat("scene_speed_bike", 0f)
        set(v) = p.edit().putFloat("scene_speed_bike", v).apply()
    var surfSpeed: Float
        get() = p.getFloat("scene_speed_surf", 0f)
        set(v) = p.edit().putFloat("scene_speed_surf", v).apply()

    /** AUTO-RUN: B held for the player while walking on the field (holding it walks). */
    var autoRun: Boolean
        get() = p.getBoolean("auto_run", false)
        set(v) = p.edit().putBoolean("auto_run", v).apply()

    /** RUN INDOORS: every map lets the player run (gMapHeader.allowRunning). */
    var runIndoors: Boolean
        get() = p.getBoolean("run_indoors", false)
        set(v) = p.edit().putBoolean("run_indoors", v).apply()

    /** WILD ENCOUNTERS: the percent of wild encounters left - 100 = the game's own rate (ON), 0 = none (OFF). The
     * setting is ON / OFF now (the user's call): a 75 / 50 / 25 % saved before reads as ON, with nothing left to change it. */
    var wildEncounters: Int
        get() = if (p.getInt("wild_encounters", 100) == 0) 0 else 100
        set(v) = p.edit().putInt("wild_encounters", v).apply()

    /** TRADE EVOLUTIONS: a Pokémon that evolves by trading can evolve from its summary (TradeEvolution.kt). */
    var tradeEvolutions: Boolean
        get() = p.getBoolean("trade_evolutions", false)
        set(v) = p.edit().putBoolean("trade_evolutions", v).apply()

    /** FLY STYLE: the companion's FLY the game's way (CLASSIC) or flown over the field (SCENIC, the default: a game without
     * FREE FLIGHT flies the classic way whatever this says), a [com.pokedaisy.app.companion.FlyStyle] id. */
    var flyStyleId: Int
        get() = p.getInt("fly_style", com.pokedaisy.app.companion.FlyStyle.SCENIC.id)
        set(v) = p.edit().putInt("fly_style", v).putBoolean("fly_style_asked", true).apply()
    val flyStyle: com.pokedaisy.app.companion.FlyStyle get() = com.pokedaisy.app.companion.FlyStyle.of(flyStyleId)

    /** FLIGHT AREA: where FREE FLIGHT and the scenic FLY may go, a [com.pokedaisy.app.companion.FlightAreaMode] id (0 = only
     * the maps the player has seen, the default). For every game. */
    var flightAreaId: Int
        get() = p.getInt("flight_area", com.pokedaisy.app.companion.FlightAreaMode.SEEN.id)
        set(v) = p.edit().putInt("flight_area", v).apply()
    val flightArea: com.pokedaisy.app.companion.FlightAreaMode get() = com.pokedaisy.app.companion.FlightAreaMode.of(flightAreaId)

    /** MAKEOVER > FLY ON: what FREE FLIGHT and the scenic FLY fly on, a [com.pokedaisy.app.companion.data.FlightVehicle] id
     * (0 the game's own bird). For every game. */
    var flightVehicleId: Int
        get() = p.getInt("flight_vehicle", 0)
        set(v) = p.edit().putInt("flight_vehicle", v).apply()

    /** MAKEOVER > RIDE ON: what the player rides when they get on their bike, a
     * [com.pokedaisy.app.companion.data.RideVehicle] id (0 the game's own bike). For every game. */
    var rideVehicleId: Int
        get() = p.getInt("ride_vehicle", 0)
        set(v) = p.edit().putInt("ride_vehicle", v).apply()

    /** The first scenic FLY's landing asked KEEP IT / USE CLASSIC (FlyStyleAsk), or the player picked a FLY STYLE themselves:
     * never asked again. */
    var flyStyleAsked: Boolean
        get() = p.getBoolean("fly_style_asked", false)
        set(v) = p.edit().putBoolean("fly_style_asked", v).apply()
    /** QUICK HATCH: an Egg in the party gets a HATCH button on its summary, which hatches it on the next step (QuickHatch.kt). */
    var quickHatch: Boolean
        get() = p.getBoolean("quick_hatch", false)
        set(v) = p.edit().putBoolean("quick_hatch", v).apply()

    /** REUSABLE TMS: a TM stays in the bag after it teaches a move, as an HM does (ReusableTms.kt). */
    var reusableTms: Boolean
        get() = p.getBoolean("reusable_tms", false)
        set(v) = p.edit().putBoolean("reusable_tms", v).apply()

    /** EXP SHARE: OFF / SPLIT / FULL, by [com.pokedaisy.app.companion.data.ExpShare.Mode.id]. */
    var expShare: Int
        get() = p.getInt("exp_share", 0)
        set(v) = p.edit().putInt("exp_share", v).apply()

    /** GAME LOOK (DISPLAY OPTIONS on both screens, CompanionSkins.enabled): the companion and the HUD in the running game's
     * own look. On by default. */
    var gameLook: Boolean
        get() = p.getBoolean("game_look", true)
        set(v) = p.edit().putBoolean("game_look", v).apply()

    /** SETTINGS' DESCRIPTIONS and GROUP TABS (both screens, SettingsLook): shown by default. */
    var settingsDescriptions: Boolean
        get() = p.getBoolean("settings_descriptions", true)
        set(v) = p.edit().putBoolean("settings_descriptions", v).apply()
    var settingsTabs: Boolean
        get() = p.getBoolean("settings_tabs", true)
        set(v) = p.edit().putBoolean("settings_tabs", v).apply()

    /** SETTINGS > MAP OPENS ON (both screens, AreaMapChoice.mode): a MapOpensOn id, 0 = AUTO. */
    var mapOpensOn: Int
        get() = p.getInt("map_opens_on", 0)
        set(v) = p.edit().putInt("map_opens_on", v).apply()

    /** SETTINGS > MAP ITEMS (both screens, AreaMapChoice.items): item balls and hidden items on the AREA map; off by default. */
    var mapItems: Boolean
        get() = p.getBoolean("map_items", false)
        set(v) = p.edit().putBoolean("map_items", v).apply()

    /** The MAP tab's AREA map zoom (AreaMapChoice.zoom): the game's pixels times this, 0 = fitted to the tab. */
    var areaMapZoom: Float
        get() = p.getFloat("area_map_zoom", 0f)
        set(v) = p.edit().putFloat("area_map_zoom", v).apply()

    /** CHEATS > BUILT IN: the built-in cheats on for the ROM with this CRC key (BuiltInCheats.Kind names); off by default. */
    fun builtInCheatsFor(romKey: String): Set<String> =
        p.getString("builtin_cheats_$romKey", null)?.split(',')?.filter { it.isNotBlank() }?.toSet().orEmpty()
    fun setBuiltInCheats(romKey: String, names: Set<String>) =
        p.edit().putString("builtin_cheats_$romKey", names.sorted().joinToString(",")).apply()

    /** QUALITY OF LIFE > OTHER VERSION (HeartGold / SoulSilver): the other version's wild Pokémon too (Gen4World.otherVersionSlots,
     *  pk_nds_field.cpp). Off unless picked ([PD-BP] achievements keep running while it's on). */
    var otherVersion: Boolean
        get() = p.getBoolean("other_version", false)
        set(v) = p.edit().putBoolean("other_version", v).apply()

    /** LOW HP BEEP / FIELD POISON: the game's own (ON) or turned off by a patch (QuietPatches.kt). */
    var lowHpBeep: Boolean
        get() = p.getBoolean("low_hp_beep", true)
        set(v) = p.edit().putBoolean("low_hp_beep", v).apply()
    /** RUNNING SHOES (companion GAMEPLAY, a Game Boy game): B held while walking moves at the bike's speed. Off. */
    var runningShoes: Boolean
        get() = p.getBoolean("running_shoes", false)
        set(v) = p.edit().putBoolean("running_shoes", v).apply()

    /** ALWAYS CATCH (GAMEPLAY > QUALITY OF LIFE): every ball thrown at a wild Pokémon catches it ([com.pokedaisy.app.companion.data.AlwaysCatch]). Off by default. */
    var alwaysCatch: Boolean
        get() = p.getBoolean("always_catch", false)
        set(v) = p.edit().putBoolean("always_catch", v).apply()
    var fieldPoison: Boolean
        get() = p.getBoolean("field_poison", true)
        set(v) = p.edit().putBoolean("field_poison", v).apply()

    /** EASY FISHING: a rod always bites where there's something to fish, one round of dots (EasyFishing.kt). Off. */
    var easyFishing: Boolean
        get() = p.getBoolean("easy_fishing", false)
        set(v) = p.edit().putBoolean("easy_fishing", v).apply()
    /** MIRAGE ISLAND: the island off Route 130 always there (MirageIsland.kt). Off. */
    var mirageIsland: Boolean
        get() = p.getBoolean("mirage_island", false)
        set(v) = p.edit().putBoolean("mirage_island", v).apply()
    /** TEXT CLICK (SOUND): the game's click as a dialogue turns its page (ON), or not (TextClick.kt). */
    var textClick: Boolean
        get() = p.getBoolean("text_click", true)
        set(v) = p.edit().putBoolean("text_click", v).apply()
    /** SKIP NICKNAMES: "Give a nickname?" is answered with NO, unseen (SkipNicknames.kt). Off. */
    var skipNicknames: Boolean
        get() = p.getBoolean("skip_nicknames", false)
        set(v) = p.edit().putBoolean("skip_nicknames", v).apply()

    /** AUTO REFILL: another REPEL of the kind working goes on before it runs out (RepelRefill.kt). */
    var repelRefill: Boolean
        get() = p.getBoolean("repel_refill", false)
        set(v) = p.edit().putBoolean("repel_refill", v).apply()

    /** LEVEL CAP: no Pokémon goes past the next boss's top level (LevelCap.kt). */
    var levelCap: Boolean
        get() = p.getBoolean("level_cap", false)
        set(v) = p.edit().putBoolean("level_cap", v).apply()

    /** NO HMS NEEDED: the field moves work without a Pokémon that knows them, once the badge is in (HmFree.kt). */
    var hmFree: Boolean
        get() = p.getBoolean("hm_free", false)
        set(v) = p.edit().putBoolean("hm_free", v).apply()

    /** INSTANT TEXT: a text box's words appear at once (InstantText.kt). */
    var instantText: Boolean
        get() = p.getBoolean("instant_text", false)
        set(v) = p.edit().putBoolean("instant_text", v).apply()

    /** GAMEPLAY > WILD PIN (ON by default): the PIN on HERE's and the HUD's WILD rows ([com.pokedaisy.app.companion.data.WildPin]). */
    var wildPin: Boolean
        get() = p.getBoolean("wild_pin", true)
        set(v) = p.edit().putBoolean("wild_pin", v).apply()

    /** WILD PIN's UNTIL UNPINNED (off = ONE BATTLE, the default): a pin stays through its wild battles ([com.pokedaisy.app.companion.WildPins.keep]). */
    var wildPinKeep: Boolean
        get() = p.getBoolean("wild_pin_keep", false)
        set(v) = p.edit().putBoolean("wild_pin_keep", v).apply()

    /** SHINY ODDS: a wild foe is shiny 1 in this many ([com.pokedaisy.app.companion.data.ShinyOdds]; NORMAL 8192 = the
     * game's own odds). Read through [com.pokedaisy.app.companion.data.ShinyOdds.valid]: a value not on the pick-list reads as
     * NORMAL. */
    var shinyOdds: Int
        get() = p.getInt("shiny_odds", com.pokedaisy.app.companion.data.ShinyOdds.NORMAL)
        set(v) = p.edit().putInt("shiny_odds", v).apply()

    /** PLAYER LOOK per ROM (keyed by CRC32): the hero the player wears ([com.pokedaisy.app.companion.data.LookChar]'s
     * name), null = the game's own. */
    fun playerLookFor(romKey: String): String? = p.getString("player_look_$romKey", null)
    fun setPlayerLookFor(romKey: String, look: String?) = p.edit().putString("player_look_$romKey", look).apply()

    /** FOLLOWER: the party's lead Pokémon walks behind the player (every game it works in; off to start with). */
    var follower: Boolean
        get() = p.getBoolean("follower", false)
        set(v) = p.edit().putBoolean("follower", v).apply()

    /** DAY AND NIGHT: the overworld tinted by the device's clock (every GBA game; off to start with). */
    var dayNight: Boolean
        get() = p.getBoolean("day_night", false)
        set(v) = p.edit().putBoolean("day_night", v).apply()

    /** TEXT LOOK per ROM: the style worn (a LookEngine name, "FIRERED" / "EMERALD"), null = the game's own. */
    fun textLookFor(romKey: String): String? = p.getString("text_look_$romKey", null)
    fun setTextLookFor(romKey: String, style: String?) = p.edit().putString("text_look_$romKey", style).apply()

    /** RIVAL LOOK: the rival of the other gender wears the other hero of the player's look's game (every game). */
    var rivalLook: Boolean
        get() = p.getBoolean("rival_look", true)
        set(v) = p.edit().putBoolean("rival_look", v).apply()

    /** Remembered speed-cycle index per ROM (keyed by CRC32). */
    /** BOSS RETRY: a state as each trainer battle starts, offered back after a loss (BattleRetryAsk). */
    var battleRetry: Boolean
        get() = p.getBoolean("battle_retry", false)
        set(v) = p.edit().putBoolean("battle_retry", v).apply()

    /** UNDO TURN: a state at each turn of a single battle, a few turns back (GameBattleUndo). */
    var battleUndo: Boolean
        get() = p.getBoolean("battle_undo", false)
        set(v) = p.edit().putBoolean("battle_undo", v).apply()

    /** SHINY ALERT: on, and its hunt's count of wild battles per ROM (since the last shiny, or since it was turned on). */
    var shinyAlert: Boolean
        get() = p.getBoolean("shiny_alert", false)
        set(v) = p.edit().putBoolean("shiny_alert", v).apply()
    /** UNCAUGHT ALERT: a wild foe the Pokédex hasn't caught is named on the game screen (GameUncaughtAlert). */
    var uncaughtAlert: Boolean
        get() = p.getBoolean("uncaught_alert", false)
        set(v) = p.edit().putBoolean("uncaught_alert", v).apply()
    fun shinyHuntFor(romKey: String): Int = p.getInt("shiny_hunt_$romKey", 0)
    fun setShinyHuntFor(romKey: String, count: Int) = p.edit().putInt("shiny_hunt_$romKey", count).apply()

    /** ITEM POPUPS: the OBTAINED card over the game when the bag gains an item (ItemToast.kt). */
    var itemPopups: Boolean
        get() = p.getBoolean("item_popups", true)
        set(v) = p.edit().putBoolean("item_popups", v).apply()

    /** LAST BALL: the BATTLE tab's ball button (BattleBall.kt), and the ball last thrown per ROM (0 = none yet). */
    var lastBallButton: Boolean
        get() = p.getBoolean("last_ball_button", true)
        set(v) = p.edit().putBoolean("last_ball_button", v).apply()
    fun lastBallFor(romKey: String): Int? = p.getInt("last_ball_$romKey", 0).takeIf { it != 0 }
    fun setLastBallFor(romKey: String, itemId: Int) = p.edit().putInt("last_ball_$romKey", itemId).apply()

    /** GAME CLOCK / SEASON per ROM (companion.data.GameClock's Time / Season ids, 0 = REAL). */
    fun gameClockFor(romKey: String): Int = p.getInt("game_clock_$romKey", 0)
    fun setGameClockFor(romKey: String, id: Int) = p.edit().putInt("game_clock_$romKey", id).apply()
    fun gameSeasonFor(romKey: String): Int = p.getInt("game_season_$romKey", 0)
    fun setGameSeasonFor(romKey: String, id: Int) = p.edit().putInt("game_season_$romKey", id).apply()

    fun speedIndexFor(romKey: String): Int = p.getInt("speed_$romKey", 0)
    fun setSpeedIndexFor(romKey: String, index: Int) = p.edit().putInt("speed_$romKey", index).apply()

    /** The ZOOM step the player last picked on this ROM (WideCamera.level: 0 = 1x), put back when it's played again. */
    fun zoomLevelFor(romKey: String): Int = p.getInt("zoom_$romKey", 0)
    fun setZoomLevelFor(romKey: String, level: Int) = p.edit().putInt("zoom_$romKey", level).apply()

    /** The ITEMS tab's starred items per ROM (keyed by CRC32, like [speedIndexFor]): the game's item ids. */
    fun favoriteItemsFor(romKey: String): Set<Int> =
        p.getString("favorite_items_$romKey", null)?.split(",")?.mapNotNull { it.toIntOrNull() }?.toSet() ?: emptySet()
    fun setFavoriteItemsFor(romKey: String, ids: Set<Int>) =
        p.edit().putString("favorite_items_$romKey", ids.sorted().joinToString(",")).apply()

    /** SETTINGS > NUZLOCKE per ROM (keyed by CRC32), and its run ([com.pokedaisy.app.companion.data.NuzlockeRun.encode]). */
    fun nuzlockeFor(romKey: String): Boolean = p.getBoolean("nuzlocke_$romKey", false)
    fun setNuzlockeFor(romKey: String, on: Boolean) = p.edit().putBoolean("nuzlocke_$romKey", on).apply()
    fun nuzlockeRunFor(romKey: String): String? = p.getString("nuzlocke_run_$romKey", null)
    fun setNuzlockeRunFor(romKey: String, run: String) = p.edit().putString("nuzlocke_run_$romKey", run).apply()

    /** SHINY HUNT's hunts per ROM (keyed by CRC32, [com.pokedaisy.app.companion.data.HuntLog.encode]). */
    fun huntsFor(romKey: String): String? = p.getString("hunts_$romKey", null)
    fun setHuntsFor(romKey: String, log: String) = p.edit().putString("hunts_$romKey", log).apply()

    /** SPOILERS for a ROM (CRC32 key, [com.pokedaisy.app.companion.Spoilers]): -1 never answered, 0 SHOW, 1 HIDE. */
    fun spoilersFor(romKey: String): Int = p.getInt("spoilers_$romKey", -1)
    fun setSpoilersFor(romKey: String, value: Int) = p.edit().putInt("spoilers_$romKey", value).apply()
    /** Any game's SPOILERS is on HIDE: what the library shows of every game (LIVING DEX) keeps quiet too. */
    fun hidesSpoilersAnywhere(): Boolean = p.keys().any { it.startsWith("spoilers_") && p.getInt(it, -1) == 1 }
    /** What the player tapped open while hiding spoilers in that ROM: [com.pokedaisy.app.companion.Spoilers]' keys, one a line. */
    fun spoilerShownFor(romKey: String): String = p.getString("spoiler_shown_$romKey", null) ?: ""
    fun setSpoilerShownFor(romKey: String, keys: String) = p.edit().putString("spoiler_shown_$romKey", keys).apply()
    /** The species ids the companion has read in that ROM (party, boxes, foes), comma-separated: "seen" where the Pokédex isn't read. */
    fun spoilerSeenFor(romKey: String): String = p.getString("spoiler_seen_$romKey", null) ?: ""
    fun setSpoilerSeenFor(romKey: String, ids: String) = p.edit().putString("spoiler_seen_$romKey", ids).apply()

    /** On-screen controls: 0 = auto (only if no gamepad), 1 = always, 2 = never. */
    var touchControlsMode: Int
        get() = p.getInt("touch_controls", 0)
        set(v) = p.edit().putInt("touch_controls", v).apply()

    /** Touch preferences use the same keys and migrations on every host. */
    var touchControlsStyle: com.pokedaisy.app.companion.TouchControlsStyle
        get() = com.pokedaisy.app.companion.TouchStyleCodec.read(
            text = { p.getString(it, null) }, int = p::getInt, bool = p::getBoolean,
        )
        set(v) {
            val edit = p.edit()
            com.pokedaisy.app.companion.TouchStyleCodec.write(v,
                text = { k, value -> edit.putString(k, value) },
                int = { k, value -> edit.putInt(k, value) },
                bool = { k, value -> edit.putBoolean(k, value) })
            edit.apply()
        }

    /** Whether battle-only strategic hints (move effectiveness chips, the
     * foe's Weak-to/Resists/Immune-to summary) are shown. On by default -
     * this is an opt-out for players who'd rather figure matchups out
     * themselves. Doesn't affect the Party tab's own matchup display (that's
     * dex info, not battle metagaming) or move Power (shown regardless). */
    var showHints: Boolean
        get() = p.getBoolean("show_hints", true)
        set(v) = p.edit().putBoolean("show_hints", v).apply()

    /** BATTLE INFO: off leaves only the battle buttons - no INFO, SUGGESTIONS or move ratings. On by default. */
    var battleInfo: Boolean
        get() = p.getBoolean("battle_info", true)
        set(v) = p.edit().putBoolean("battle_info", v).apply()

    /** BATTLE VIEW: the BATTLE tab opens on INFO instead of the battle buttons (GitHub #106). Off by default. */
    var battleInfoFirst: Boolean
        get() = p.getBoolean("battle_info_first", false)
        set(v) = p.edit().putBoolean("battle_info_first", v).apply()

    /** BATTLE VIEW > SUGGESTIONS: the BATTLE tab opens on SUGGESTIONS (GitHub discussions #614 / #640); wins over
     *  [battleInfoFirst]. Off by default. */
    var battleSuggestionsFirst: Boolean
        get() = p.getBoolean("battle_suggestions_first", false)
        set(v) = p.edit().putBoolean("battle_suggestions_first", v).apply()

    /** CHALLENGE ICONS: RetroAchievements' challenge badges and leaderboard values in the companion's corner. On by default. */
    var raIcons: Boolean
        get() = p.getBoolean("ra_icons", true)
        set(v) = p.edit().putBoolean("ra_icons", v).apply()

    /** GAME NAMES: the library names games by their file (GitHub #124); a RENAME still wins. Off by default. */
    var libraryFileNames: Boolean
        get() = p.getBoolean("library_file_names", false)
        set(v) = p.edit().putBoolean("library_file_names", v).apply()

    /** GAME PATHS: a [com.pokedaisy.app.companion.LibraryPathMode] id; 0 = the file's name when two games' names match. */
    var libraryPathMode: Int
        get() = p.getInt("library_path_mode", 0)
        set(v) = p.edit().putInt("library_path_mode", v).apply()

    /** SUPPORTED ONLY: the library leaves out games the companion can't read (GitHub discussion #302). Off by default. */
    var librarySupportedOnly: Boolean
        get() = p.getBoolean("library_supported_only", false)
        set(v) = p.edit().putBoolean("library_supported_only", v).apply()

    /** LOOK AROUND: EXPAND's right stick moves the view (GitHub #109). On by default. */
    var lookAround: Boolean
        get() = p.getBoolean("look_around", true)
        set(v) = p.edit().putBoolean("look_around", v).apply()

    /** POKéMON PICTURES (the Game Boy games, `pokemonPicturesOffered`): every Pokémon in the companion and the HUD (PARTY, the summary, BATTLE, BOXES, LEARN,
     * the DEX, GUIDE) shows its front picture from the cart instead of the game's party icons, which 251 species share 37
     * of. Off (GAME) by default. */
    var pokemonPictures: Boolean
        get() = p.getBoolean("pokemon_pictures", false)
        set(v) = p.edit().putBoolean("pokemon_pictures", v).apply()

    /** ONE-TAP MOVES: the battle controls' action menu shows the moves where FIGHT is, a tap
     * picking FIGHT and the move in one go. Off by default. */
    var oneTapMoves: Boolean
        get() = p.getBoolean("one_tap_moves", false)
        set(v) = p.edit().putBoolean("one_tap_moves", v).apply()

    /** HINTS ON GAME: each move's verdict in the game's own move box (GameMoveHints.kt). On by default. */
    var hintsOnGame: Boolean
        get() = p.getBoolean("hints_on_game", true)
        set(v) = p.edit().putBoolean("hints_on_game", v).apply()

    /** BATTLE COACH: the battle controls' numbers on one page - the advice line, the foe card (HP, Speeds, who moves first, its
     * hardest hit), each move's turn result and the better switch-in on POKéMON. Off by default, ONE-TAP MOVES or not. */
    var battleCoach: Boolean
        get() = p.getBoolean("battle_coach", false)
        set(v) = p.edit().putBoolean("battle_coach", v).apply()

    /** BATTLE STYLE: the battle controls' look, a [com.pokedaisy.app.companion.BattleStyle] id (0 = GEN 4, the old one). */
    var battleStyle: Int
        get() = if (defaults.battleStyleNames) com.pokedaisy.app.companion.BattleStyle.entries
            .firstOrNull { it.name == p.getString("battle_style", null) }?.id ?: 0 else p.getInt("battle_style", 0)
        set(v) {
            val edit = p.edit()
            if (defaults.battleStyleNames) edit.putString("battle_style", com.pokedaisy.app.companion.BattleStyle.of(v).name)
            else edit.putInt("battle_style", v)
            edit.apply()
        }

    /** The Library's one-time BATTLE STYLE pick has been answered (or dismissed). */
    var battleStyleAsked: Boolean
        get() = p.getBoolean("battle_style_asked", false)
        set(v) = p.edit().putBoolean("battle_style_asked", v).apply()

    /** Whether battle INFO offers the foe's IVs / EVs / nature (its STATS page).
     * Off by default - it's the one thing the game itself never tells you.
     * The party summary's own STATS page shows regardless. */
    var showFoeIvs: Boolean
        get() = p.getBoolean("show_foe_ivs", false)
        set(v) = p.edit().putBoolean("show_foe_ivs", v).apply()

    /** Whether battle INFO opens with FOE DETAILS (the foe's side widened, GitHub #34) -
     * its button's last state, kept across battles. */
    var foeDetails: Boolean
        get() = p.getBoolean("foe_details", false)
        set(v) = p.edit().putBoolean("foe_details", v).apply()

    /** SETTINGS > BATTLE FOCUS: shows battle INFO as a single page with no scrolling (BattleFocusScreen). Off by default. */
    var battleFocus: Boolean
        get() = p.getBoolean("battle_focus", false)
        set(v) = p.edit().putBoolean("battle_focus", v).apply()

    /** The CHEATS master switch (cheats/Cheats.kt): off, no cheat reaches the game,
     * whatever each one is set to. Off by default. */
    var cheatsEnabled: Boolean
        get() = p.getBoolean("cheats_enabled", false)
        set(v) = p.edit().putBoolean("cheats_enabled", v).apply()

    /** Co-op relay override ([com.pokedaisy.app.companion.coop.CoopRelay]): null = the build's relay. */
    var coopRelayUrl: String?
        get() = p.getString("coop_relay_url", null)
        set(v) = p.edit().putString("coop_relay_url", v).apply()

    /** Co-op NEARBY RANGE: how many steps away a partner's battle can be joined from. */
    var coopNearbyRange: Int
        get() = p.getInt("coop_nearby_range", 8)
        set(v) = p.edit().putInt("coop_nearby_range", v).apply()

    /** Co-op RELAY ONLY: no direct paths, no mDNS; tickets carry the relay alone. */
    var coopRelayOnly: Boolean
        get() = p.getBoolean("coop_relay_only", false)
        set(v) = p.edit().putBoolean("coop_relay_only", v).apply()

    /** The app's language: "AUTO" (the ROM's, or the device's in the Library) or
     * an AppLanguage code ("EN", "JA", ...) - see [com.pokedaisy.app.companion.i18n.L10n]. */
    var appLanguage: String
        get() = p.getString("app_language", null) ?: com.pokedaisy.app.companion.i18n.LANGUAGE_AUTO
        set(v) = p.edit().putString("app_language", v).apply()

    /**
     * Whether launching a game picks up where it was left (the suspend state written when it
     * closed, else the newest slot). Off, a launch boots the cart from its save - the title
     * screen - and only a game that's still open (back from HOME) carries on from memory.
     */
    var autoResume: Boolean
        get() = p.getBoolean("auto_resume", true)
        set(v) = p.edit().putBoolean("auto_resume", v).apply()

    /** A SETTINGS > TWEAKS switch (CompanionTweaks), on unless turned off. */
    fun tweak(key: String): Boolean = p.getBoolean("tweak_$key", true)
    fun setTweak(key: String, on: Boolean) = p.edit().putBoolean("tweak_$key", on).apply()

    /** Whether the companion's buttons play the game's click (GameClickSound). */
    var clickSound: Boolean
        get() = p.getBoolean("click_sound", true)
        set(v) = p.edit().putBoolean("click_sound", v).apply()

    /** SETTINGS > SOUND > GAME VOLUME ([GameVolume]): the game's loudness in percent of the device's volume, 100 default. */
    var gameVolume: Int
        get() = p.getInt("game_volume", 100).coerceIn(0, 100)
        set(v) = p.edit().putInt("game_volume", v.coerceIn(0, 100)).apply()

    /** SETTINGS > SOUND > MUTE GAME and the MUTE hotkey ([GameVolume]): the game silent, GAME VOLUME kept for after. */
    var gameMuted: Boolean
        get() = p.getBoolean("game_muted", false)
        set(v) = p.edit().putBoolean("game_muted", v).apply()

    /** SETTINGS > SOUND > AUDIO EFFECTS ([AudioEffects]): the game's sound through the device's audio effects, off by default. */
    var audioEffects: Boolean
        get() = p.getBoolean("audio_effects", false)
        set(v) = p.edit().putBoolean("audio_effects", v).apply()

    /** Whether the emulator hotkeys ([com.pokedaisy.app.Hotkeys]) fire at all; off, every key goes to the game. */
    var hotkeysEnabled: Boolean
        get() = p.getBoolean("hotkeys_enabled", defaults.hotkeysEnabled)
        set(v) = p.edit().putBoolean("hotkeys_enabled", v).apply()

    /** SETTINGS > FPS / CPU: the game's frames per second and the app's CPU share over the game's corner. */
    var showPerformance: Boolean
        get() = p.getBoolean("show_performance", false)
        set(v) = p.edit().putBoolean("show_performance", v).apply()

    /** DISPLAY OPTIONS > CAMERA NOTCH AVOID: the game's screen kept clear of a phone's front camera (its cutout's safe
     * insets as black margins); off, the game runs under it as before. */
    var avoidNotch: Boolean
        get() = p.getBoolean("avoid_notch", false)
        set(v) = p.edit().putBoolean("avoid_notch", v).apply()

    /** SETTINGS > SPEED ON SCREEN: the game's speed in its corner while it isn't 1x (FF, GAME SPEED, a scene's speed).
     * Off until picked: on by itself in 1.7.2 beta 1, it read as stuck on the screen. */
    var showSpeed: Boolean
        get() = p.getBoolean("show_speed", false)
        set(v) = p.edit().putBoolean("show_speed", v).apply()

    /** When each NEW-tagged feature was first seen (companion.NewFeatures), by id: "id:millis,id:millis". */
    var newFeatureSince: Map<String, Long>
        get() = p.getString("new_feature_since", null).orEmpty().split(',').mapNotNull { e ->
            val i = e.lastIndexOf(':')
            if (i <= 0) null else e.substring(i + 1).toLongOrNull()?.let { e.substring(0, i) to it }
        }.toMap()
        set(v) = p.edit().putString("new_feature_since", v.entries.joinToString(",") { "${it.key}:${it.value}" }).apply()

    /** TIPS (SETTINGS > APP, companion.FeatureTips): a card now and then about a feature the player hasn't found. */
    var tips: Boolean
        get() = p.getBoolean("tips", true)
        set(v) = p.edit().putBoolean("tips", v).apply()

    /** What companion.TipScheduler remembers: field play time, when the last card went, each tip's history. */
    val tipStore: com.pokedaisy.app.companion.TipStore = object : com.pokedaisy.app.companion.TipStore {
        override var fieldMillis: Long
            get() = p.getLong("tip_field_ms", 0)
            set(v) = p.edit().putLong("tip_field_ms", v).apply()
        override var lastClosedAt: Long
            get() = p.getLong("tip_last_closed", -1)
            set(v) = p.edit().putLong("tip_last_closed", v).apply()
        override var records: Map<com.pokedaisy.app.companion.TipId, com.pokedaisy.app.companion.TipRecord>
            // "key:shows:lastShownAt:done" per tip.
            get() = p.getString("tip_records", null).orEmpty().split(',').mapNotNull { e ->
                val f = e.split(':')
                val id = com.pokedaisy.app.companion.TipId.of(f[0]) ?: return@mapNotNull null
                if (f.size != 4) return@mapNotNull null
                id to com.pokedaisy.app.companion.TipRecord(f[1].toIntOrNull() ?: 0, f[2].toLongOrNull() ?: -1, f[3] == "1")
            }.toMap()
            set(v) = p.edit().putString(
                "tip_records",
                v.entries.joinToString(",") { (id, r) -> "${id.key}:${r.shows}:${r.lastShownAt}:${if (r.done) 1 else 0}" },
            ).apply()
    }

    /** HIDE BATTLE MENU: two screens, the game's own FIGHT / BAG and move menus left off the game's screen (the
     * companion's battle buttons pick), an arrow pointing at the companion instead (pk_wide.c's menuHideBegin). */
    var hideBattleMenu: Boolean
        get() = p.getBoolean("hide_battle_menu", true)
        set(v) = p.edit().putBoolean("hide_battle_menu", v).apply()

    /** GAME FONT: people's words over the game's dialogue box in this font; the game's own while its flag is off. */
    var dialogueFont: com.pokedaisy.app.companion.GameFont
        get() = if (!com.pokedaisy.app.companion.FlaggedFeatures.accessibility) com.pokedaisy.app.companion.DialogueFont.GAME
            else com.pokedaisy.app.companion.GameFonts.of(p.getString("dialogue_font", null))
        // The game's own letters are part of its picture: they can't take TEXT COLORS.
        set(v) = p.edit().putString("dialogue_font", v.id)
            .apply { if (v == com.pokedaisy.app.companion.DialogueFont.GAME) remove("text_colors") }.apply()

    /** TEXT COLORS: what GAME FONT's letters and the box behind them are drawn in. A pick needs our letters: SMOOTH BOLD's then. */
    var textColors: com.pokedaisy.app.companion.TextColors
        get() = if (!com.pokedaisy.app.companion.FlaggedFeatures.accessibility) com.pokedaisy.app.companion.TextColors.GAME
            else com.pokedaisy.app.companion.TextColors.of(p.getString("text_colors", null))
        set(v) {
            if (v != com.pokedaisy.app.companion.TextColors.GAME && dialogueFont == com.pokedaisy.app.companion.DialogueFont.GAME)
                dialogueFont = com.pokedaisy.app.companion.DialogueFont.SMOOTH_BOLD
            p.edit().putString("text_colors", v.id).apply()
        }

    /** TEXT COLORS > MY COLORS: cream on dark blue until the player picks; a [com.pokedaisy.app.companion.TextPair.box] of NONE is kept as 0. */
    var myTextColors: com.pokedaisy.app.companion.TextPair
        get() = com.pokedaisy.app.companion.TextPair(
            p.getInt("text_color_letters", com.pokedaisy.app.companion.TextColors.CREAM),
            p.getInt("text_color_box", com.pokedaisy.app.companion.TextColors.DARK_BLUE).takeIf { it != 0 },
        )
        set(v) = p.edit().putInt("text_color_letters", v.letters).putInt("text_color_box", v.box ?: 0).apply()

    /** What to draw the game's text in; null = its own colours. */
    val textPair: com.pokedaisy.app.companion.TextPair?
        get() = textColors.let { if (it == com.pokedaisy.app.companion.TextColors.MINE) myTextColors else it.pair }

    /** READ ALOUD: a voice for what people say; off while its flag is. */
    var readAloud: com.pokedaisy.app.companion.ReadAloudMode
        get() = if (!com.pokedaisy.app.companion.FlaggedFeatures.accessibility) com.pokedaisy.app.companion.ReadAloudMode.OFF
            else com.pokedaisy.app.companion.ReadAloudMode.of(p.getString("read_aloud", null))
        set(v) = p.edit().putString("read_aloud", v.name).apply()

    /** VOICE > VOICE SPEED, percent of the voice's own. */
    var voiceSpeed: Int
        get() = p.getInt("voice_speed", 100).coerceIn(com.pokedaisy.app.companion.VoiceSettings.SPEEDS)
        set(v) = p.edit().putInt("voice_speed", v.coerceIn(com.pokedaisy.app.companion.VoiceSettings.SPEEDS)).apply()

    /** VOICE > VOICE VOLUME, percent; [gameVolume] and [gameMuted] don't touch it. */
    var voiceVolume: Int
        get() = p.getInt("voice_volume", 100).coerceIn(0, 100)
        set(v) = p.edit().putInt("voice_volume", v.coerceIn(0, 100)).apply()

    /** VOICE > VOICES: BY CHARACTER, else ONE VOICE. */
    var voiceByCharacter: Boolean
        get() = p.getBoolean("voice_by_character", true)
        set(v) = p.edit().putBoolean("voice_by_character", v).apply()

    /** The device's voice the player picked for [role], by its name; null = ours ([com.pokedaisy.app.companion.VoicePicks]). */
    fun voiceFor(role: com.pokedaisy.app.companion.VoiceRole, language: com.pokedaisy.app.companion.data.SpokenLanguage): String? =
        p.getString(voiceKey(role, language), null)
    fun setVoiceFor(role: com.pokedaisy.app.companion.VoiceRole, language: com.pokedaisy.app.companion.data.SpokenLanguage, voice: String?) =
        p.edit().putString(voiceKey(role, language), voice).apply()
    /** Each language has its own voices, so its own picks. */
    private fun voiceKey(role: com.pokedaisy.app.companion.VoiceRole, language: com.pokedaisy.app.companion.data.SpokenLanguage) =
        "voice_${role.key}" + if (language == com.pokedaisy.app.companion.data.SpokenLanguage.ENGLISH) "" else "_${language.tag}"

    /** VOICE > VOICE LANGUAGE; null = AUTO, the game's own (a translated hack often still says it's English). */
    var voiceLanguage: com.pokedaisy.app.companion.data.SpokenLanguage?
        get() = com.pokedaisy.app.companion.data.SpokenLanguage.of(p.getString("voice_language", null))
        set(v) = p.edit().putString("voice_language", v?.tag).apply()

    /** VOICE > READ BATTLES. */
    var readBattles: Boolean
        get() = p.getBoolean("read_battles", true)
        set(v) = p.edit().putBoolean("read_battles", v).apply()

    /** BATTLE BUTTONS (companion.ui.BattleButtons): one screen, FIGHT, POKéMON and RUN beside a battle. */
    var battleButtons: Boolean
        get() = p.getBoolean("battle_buttons", true)
        set(v) = p.edit().putBoolean("battle_buttons", v).apply()

    /** FIELD HUD (companion.ui.FieldHud): the party, minimap, Poké Balls, BAG and WILD buttons over the overworld. */
    var fieldHud: Boolean
        get() = p.getBoolean("field_hud", true)
        set(v) = p.edit().putBoolean("field_hud", v).apply()

    /** The QUICK MENU's actions the player keeps (SETTINGS > QUICK MENU), by name; every one by default. */
    var quickMenuActions: Set<com.pokedaisy.app.companion.QuickAction>
        // Stored as the ones switched off, so an action added later shows by itself.
        get() {
            val off = p.getString("quick_menu_hidden", null)?.split(',').orEmpty()
            return com.pokedaisy.app.companion.QuickAction.entries.filter { it.name !in off }.toSet()
        }
        set(v) = p.edit().putString("quick_menu_hidden", com.pokedaisy.app.companion.QuickAction.entries.filter { it !in v }.joinToString(",") { it.name }).apply()

    /** QUICK MENU > STYLE: RING (default) / GRID; anything else stored (an AUTO from a test build) reads as RING. */
    var quickMenuStyle: com.pokedaisy.app.companion.QuickMenuStyle
        get() = p.getString("quick_menu_style", null)?.let { n -> com.pokedaisy.app.companion.QuickMenuStyle.entries.firstOrNull { it.name == n } }
            ?: com.pokedaisy.app.companion.QuickMenuStyle.RING
        set(v) = p.edit().putString("quick_menu_style", v.name).apply()

    /** QUICK MENU > LABELS: each action's name under its icon (ON) or icons alone. */
    var quickMenuLabels: Boolean
        get() = p.getBoolean("quick_menu_labels", true)
        set(v) = p.edit().putBoolean("quick_menu_labels", v).apply()

    /** The QUICK MENU's size as it last came up, with names under its icons ([labels]) or without; null = not opened yet. */
    fun quickMenuRoom(labels: Boolean): com.pokedaisy.app.companion.QuickMenuRoom? =
        com.pokedaisy.app.companion.QuickMenuRoom.decode(p.getString(if (labels) "quick_menu_room" else "quick_menu_room_icons", null))

    fun setQuickMenuRoom(labels: Boolean, room: com.pokedaisy.app.companion.QuickMenuRoom) =
        p.edit().putString(if (labels) "quick_menu_room" else "quick_menu_room_icons", room.encode()).apply()

    /** WILD ENCOUNTERS as it was before the QUICK MENU turned it OFF, to put back. */
    var wildEncountersBeforeOff: Int
        get() = p.getInt("wild_encounters_before_off", 100)
        set(v) = p.edit().putInt("wild_encounters_before_off", v).apply()

    /** The FIELD HUD's LAYOUT / LOOK / SIZE and the parts switched off (SETTINGS > HUD), by name. */
    var fieldHudStyle: com.pokedaisy.app.companion.FieldHudStyle
        get() {
            fun <T : Enum<T>> pick(all: Array<T>, key: String, default: T) = p.getString(key, null)?.let { n -> all.firstOrNull { it.name == n } } ?: default
            val d = com.pokedaisy.app.companion.FieldHudStyle()
            return com.pokedaisy.app.companion.FieldHudStyle(
                layout = pick(com.pokedaisy.app.companion.FieldHudLayout.values(), "field_hud_layout", d.layout),
                look = pick(com.pokedaisy.app.companion.FieldHudLook.values(), "field_hud_look", d.look),
                size = pick(com.pokedaisy.app.companion.FieldHudSize.values(), "field_hud_size", d.size),
                hidden = p.getString("field_hud_hidden", null).orEmpty().split(',')
                    .mapNotNull { n -> com.pokedaisy.app.companion.FieldHudPart.values().firstOrNull { it.name == n } }.toSet()
                    // HEAL shows only once the player has turned it on (field_hud_heal).
                    .let { if (p.getBoolean("field_hud_heal", false)) it - com.pokedaisy.app.companion.FieldHudPart.HEAL else it + com.pokedaisy.app.companion.FieldHudPart.HEAL },
                customs = p.getString("field_hud_layouts", null).orEmpty().lines().mapNotNull(com.pokedaisy.app.companion.HudCustom::decode),
                fade = p.getBoolean("field_hud_fade", false),
            ).let { it.copy(custom = p.getInt("field_hud_custom", -1).takeIf { i -> com.pokedaisy.app.companion.FlaggedFeatures.modernLook && i in it.customs.indices } ?: -1) }
        }
        set(v) = p.edit()
            .putString("field_hud_layout", v.layout.name)
            .putString("field_hud_look", v.look.name)
            .putString("field_hud_size", v.size.name)
            .putString("field_hud_hidden", (v.hidden - com.pokedaisy.app.companion.FieldHudPart.HEAL).joinToString(",") { it.name })
            .putBoolean("field_hud_heal", com.pokedaisy.app.companion.FieldHudPart.HEAL !in v.hidden)
            .putString("field_hud_layouts", v.customs.joinToString("\n") { it.encode() })
            .putInt("field_hud_custom", v.custom)
            .putBoolean("field_hud_fade", v.fade)
            .apply()

    /** Whether the game has a status bar on top (game, location, money, clock, battery). */
    var statusBar: Boolean
        get() = p.getBoolean("status_bar", false)
        set(v) = p.edit().putBoolean("status_bar", v).apply()

    /** The status bar over the companion's tabs instead of over the game. */
    var statusBarOnCompanion: Boolean
        get() = p.getBoolean("status_bar_on_companion", false)
        set(v) = p.edit().putBoolean("status_bar_on_companion", v).apply()

    /** How the game sits on the top screen: the GBA's 3:2, stretched to fill it, or WIDE (more of the
     * map at the sides). Before WIDE this was a boolean, "stretch_game", which still picks STRETCH. */
    var gameAspect: GameAspect
        get() = GameAspect.entries.firstOrNull { it.name == p.getString("game_aspect", null) }
            ?: if (p.getBoolean("stretch_game", false)) GameAspect.STRETCH else GameAspect.ORIGINAL
        set(v) = p.edit().putString("game_aspect", v.name).remove("stretch_game").apply()

    /** SCREEN > DS RESOLUTION: a DS game's 3D at this many times the DS's own (2-8: the GPU renderer,
     * nds/pk_nds_gl.h) or the DS's own on the CPU (1, the default: melonDS's software renderer, pixel for pixel). */
    /** DS CPU BOOST: the emulated ARM9 at twice the DS's clock (MgbaCore.pkNdsCpuBoost). Until the player sets it, on
     * except where the host reports a weak device: the boost about doubles the ARM9's work (HeartGold's frame 3.8 -> 7.3 ms
     * on the RP6), and a chip with only little cores (the RG DS's A55s) runs out of time with it, not without. */
    var dsCpuBoost: Boolean
        get() = if (p.contains("ds_cpu_boost")) p.getBoolean("ds_cpu_boost", true) else dsCpuBoostDefault()
        set(v) = p.edit().putBoolean("ds_cpu_boost", v).apply()

    /** TOUCH SCREEN BORDER: the frame round a DS / 3DS game's touch screen where it floats or sits over the game (and round
     * a menu page's two screens). Off: the picture alone. */
    var dsBorder: Boolean
        get() = p.getBoolean("ds_border", true)
        set(v) = p.edit().putBoolean("ds_border", v).apply()

    /** DS 60 FPS: the DS games' 3D at 60, an in-between scene from a halfway camera every other frame (MgbaCore.pkNdsSmooth,
     * nds/pk_nds_smooth.cpp; melonDS and DSperate). Off by default. */
    var dsSmooth: Boolean
        get() = p.getBoolean("ds_smooth", false)
        set(v) = p.edit().putBoolean("ds_smooth", v).apply()

    /** BATTLE ZOOM: a battle's 3D this many percent further back (100 = the game's own, then 125 / 150), its boxes and
     * menus kept as they are: the DS games whose battles are all 3D (Black, White and their sequels, on melonDS) and the
     * 3DS games ([com.pokedaisy.app.companion.BattleZoom]). */
    var battleZoom: Int
        get() = p.getInt("battle_zoom", 100).let { if (it in com.pokedaisy.app.companion.BattleZoom.STEPS) it else 100 }
        set(v) = p.edit().putInt("battle_zoom", v).apply()

    /** SCREEN > DS CORE: which emulator runs a DS game (companion.DsCore: AUTO, the default, MELONDS, DSPERATE). */
    var dsCore: com.pokedaisy.app.companion.DsCore
        get() = com.pokedaisy.app.companion.DsCore.of(p.getInt("ds_core", 0))
        set(v) = p.edit().putInt("ds_core", v.id).apply()

    /** GAME SCREEN > 3DS CORE: which build of Azahar runs a 3DS game (companion.N3dsCore: AZAHAR, the default, or
     * AZAHAR RF, offered on Adreno GPUs only). */
    var n3dsCore: com.pokedaisy.app.companion.N3dsCore
        get() = com.pokedaisy.app.companion.N3dsCore.of(p.getInt("n3ds_core", 0))
        set(v) = p.edit().putInt("n3ds_core", v.id).apply()

    var dsResolution: Int
        get() = p.getInt("ds_resolution", 1).coerceIn(1, DS_RESOLUTION_MAX)
        set(v) = p.edit().putInt("ds_resolution", v.coerceIn(1, DS_RESOLUTION_MAX)).apply()

    /** GAME SCREEN > 3DS RESOLUTION: a 3DS game drawn at this many times the console's own 400 x 240 (Azahar's
     * resolution factor; 3x was the app's fixed scale before the row). Unpicked: 1x on a weak device, else 3x
     * ([com.pokedaisy.app.companion.n3dsResolutionDefault]). */
    var n3dsResolution: Int
        get() = p.getInt("n3ds_resolution", com.pokedaisy.app.companion.n3dsResolutionDefault()).coerceIn(1, com.pokedaisy.app.companion.N3DS_RESOLUTION_MAX)
        set(v) = p.edit().putInt("n3ds_resolution", v.coerceIn(1, com.pokedaisy.app.companion.N3DS_RESOLUTION_MAX)).apply()

    /** SCREEN > DS LAYOUT: where a DS game's two screens go on one screen held sideways
     * ([com.pokedaisy.app.companion.DsLayout] id; ONE SCREEN, the default: the game alone, its touch screen floating in). */
    var dsLayout: com.pokedaisy.app.companion.DsLayout
        get() = com.pokedaisy.app.companion.DsLayout.of(p.getInt("ds_layout", 0))
        set(v) = p.edit().putInt("ds_layout", v.id).apply()

    /** EXPAND > AUTO ZOOM IN, per kind of screen: what the view does when that kind is up. A file from before the
     * per-screen rows keeps its old ON/OFF as TEXT's PULL_IN / KEEP; other screens pull in, as they always did. */
    var expandZoomText: AutoZoomMode
        get() {
            val stored = p.getInt("expand_zoom_text", -1)
            return when {
                stored >= 0 -> AutoZoomMode.of(stored)
                p.getBoolean("expand_zoom_on_text", true) -> AutoZoomMode.PULL_IN
                else -> AutoZoomMode.KEEP
            }
        }
        set(v) = p.edit().putInt("expand_zoom_text", v.id).apply()
    var expandZoomMenu: AutoZoomMode
        get() = AutoZoomMode.of(p.getInt("expand_zoom_menu", AutoZoomMode.PULL_IN.id))
        set(v) = p.edit().putInt("expand_zoom_menu", v.id).apply()
    var expandZoomBattle: AutoZoomMode
        get() = AutoZoomMode.of(p.getInt("expand_zoom_battle", AutoZoomMode.PULL_IN.id))
        set(v) = p.edit().putInt("expand_zoom_battle", v.id).apply()
    var expandZoomOther: AutoZoomMode
        get() = AutoZoomMode.of(p.getInt("expand_zoom_other", AutoZoomMode.PULL_IN.id))
        set(v) = p.edit().putInt("expand_zoom_other", v.id).apply()

    /** The old one-row AUTO ZOOM IN: TEXT's PULL_IN / KEEP. Kept for the top screen's Settings and old files. */
    var expandZoomOnText: Boolean
        get() = expandZoomText != AutoZoomMode.KEEP
        set(v) { expandZoomText = if (v) AutoZoomMode.PULL_IN else AutoZoomMode.KEEP }

    /** EXPAND > EXPAND MENUS: a GBA game's menu screens (the bag, the Pokedex, the trainer card) wide too, their back
     * layer carried on past the frame. Off by default: plain black bars beside them (players found the carried-on edges
     * glitchy, 2026-11-30); the field and battles stay wide either way. */
    var expandMenus: Boolean
        get() = p.getBoolean("expand_menus", false)
        set(v) = p.edit().putBoolean("expand_menus", v).apply()

    /** SCREEN > OVERLAY: the frame around the game, an [com.pokedaisy.app.overlay.OverlayChoice.key] - "" (none, the
     * default), a built-in frame ("builtin:DAISY") or an imported overlay ("user:<its folder>"). */
    var overlay: String
        get() = p.getString("overlay", null) ?: ""
        set(v) = p.edit().putString("overlay", v).apply()

    /** Whether the game's colours are shown as the GBA's own LCD showed them ([ScreenShaders.GBA_COLOR]). */
    var gbaColors: Boolean
        get() = p.getBoolean("gba_colors", false)
        set(v) = p.edit().putBoolean("gba_colors", v).apply()

    /** SHADERS > UNLIT SCREEN: the GBA's screen with no light of its own - white is its backing ([ScreenShaders.UNLIT]). */
    var unlitScreen: Boolean
        get() = p.getBoolean("unlit_screen", false)
        set(v) = p.edit().putBoolean("unlit_screen", v).apply()

    /** The screen effect over the game: LCD grid, scanlines or CRT ([ScreenShaders.effectFor]). */
    var screenFilter: ScreenFilter
        get() = ScreenFilter.entries.firstOrNull { it.name == p.getString("screen_filter", null) } ?: ScreenFilter.NONE
        set(v) = p.edit().putString("screen_filter", v.name).apply()

    /** DISPLAY OPTIONS > LIGHT COMPANION: AUTO / ON / OFF ([com.pokedaisy.app.companion.LightCompanionMode.id]). */
    var lightCompanion: Int
        get() = p.getInt("light_companion", 0)
        set(v) = p.edit().putInt("light_companion", v).apply()

    /** LIGHT COMPANION's AUTO saw this device's buttons come late ([com.pokedaisy.app.companion.LightCompanion.noteKeyDelay]):
     * it starts light from then on. A new key: the old one was also set by the volume keys, which Android always holds back
     * (a fast device read as slow). */
    var lightCompanionMeasured: Boolean
        get() = p.getBoolean("light_companion_measured_v2", false)
        set(v) = p.edit().putBoolean("light_companion_measured_v2", v).apply()

    /** Whether SHADERS (filter and GBA COLORS) also draw over the companion and status bar ([CompanionColors]). */
    var companionShaders: Boolean
        get() = p.getBoolean("companion_shaders", true)
        set(v) = p.edit().putBoolean("companion_shaders", v).apply()

    /** LCD / LCD PAPER's grid strength ([ScreenShaders.gridFor]). */
    var gridStrength: GridStrength
        get() = GridStrength.entries.firstOrNull { it.name == p.getString("grid_strength", null) } ?: GridStrength.MEDIUM
        set(v) = p.edit().putString("grid_strength", v.name).apply()

    /** SHADERS > SMOOTHING: xBRZ / xBR / ScaleFX over the game ([ScreenShaders.smoothingPasses]). */
    var smoothing: Smoothing
        get() = Smoothing.entries.firstOrNull { it.name == p.getString("smoothing", null) } ?: Smoothing.OFF
        set(v) = p.edit().putString("smoothing", v.name).apply()

    /** Two screens: the game on the second display and the companion on the main one -
     * for a device whose main display is its bottom screen (see PokeDaisyActivity.syncPresentation). */
    var swapScreens: Boolean
        get() = p.getBoolean("swap_screens", false)
        set(v) = p.edit().putBoolean("swap_screens", v).apply()

    /** SWAP SCREENS while the second screen is an external one (a TV over HDMI or cast - [Screens.isExternal]): its own
     * setting, on by default - the game on the TV, the companion in hand (GitHub #138: Smart View on a Galaxy Flip put
     * the companion on the TV). Kept apart, so a Thor's choice and a TV's don't overwrite each other. */
    var swapScreensExternal: Boolean
        get() = p.getBoolean("swap_screens_external", true)
        set(v) = p.edit().putBoolean("swap_screens_external", v).apply()

    /** Two screens: play on one anyway - the second is left free for other apps and the companion opens over the
     * game, as on a one-screen device (see PokeDaisyActivity.syncPresentation). A player's request: multitask
     * without closing PokeDaisy. */
    var singleScreen: Boolean
        get() = p.getBoolean("single_screen", false)
        set(v) = p.edit().putBoolean("single_screen", v).apply()

    /** A DS game on two screens: the bottom display shows the companion instead of the DS touch screen (its own
     * one button under both, COMPANION / GAME SCREEN, or BACK switch back and forth; kept). */
    var dsBottomCompanion: Boolean
        get() = p.getBoolean("ds_bottom_companion", false)
        set(v) = p.edit().putBoolean("ds_bottom_companion", v).apply()

    /** [dsBottomCompanion] for Mystery Dungeon: Explorers, kept apart: those games play on the DS's lower screen (the upper
     * one is often black), so they start on the game whatever the Pokémon games were left on (the user's report, 2026-11-29). */
    var dsBottomCompanionPmd: Boolean
        get() = p.getBoolean("ds_bottom_companion_pmd", false)
        set(v) = p.edit().putBoolean("ds_bottom_companion_pmd", v).apply()

    /** [dsBottomCompanion] for Pokemon Conquest, the other way round: it's played on the main picture (the DS's lower screen goes
     * there), and what its upper screen tells the companion tells better, so the companion is what it starts on. */
    var dsBottomCompanionConquest: Boolean
        get() = p.getBoolean("ds_bottom_companion_conquest", true)
        set(v) = p.edit().putBoolean("ds_bottom_companion_conquest", v).apply()

    /** DS TOUCH SCREEN: a DS game's touch screen on the second display at its own 4:3 with the COMPANION bar under it
     *  (ORIGINAL, false), or stretched over the whole display with a tab for the switch (STRETCH, true). */
    var dsTouchFill: Boolean
        get() = dsTouchPlace == com.pokedaisy.app.companion.DsTouchPlace.STRETCH
        set(v) { dsTouchPlace = if (v) com.pokedaisy.app.companion.DsTouchPlace.STRETCH else com.pokedaisy.app.companion.DsTouchPlace.TOP }

    /** DS TOUCH SCREEN's four places (DsTouchPlace, 1.7.2): TOP / MIDDLE / BOTTOM / STRETCH. A player who picked STRETCH
     *  before ([dsTouchFill]'s old "ds_touch_fill") keeps it. */
    var dsTouchPlace: com.pokedaisy.app.companion.DsTouchPlace
        get() = if (p.contains("ds_touch_place")) com.pokedaisy.app.companion.DsTouchPlace.of(p.getInt("ds_touch_place", 0))
            else if (p.getBoolean("ds_touch_fill", false)) com.pokedaisy.app.companion.DsTouchPlace.STRETCH
            else com.pokedaisy.app.companion.DsTouchPlace.TOP
        set(v) = p.edit().putInt("ds_touch_place", v.id).apply()

    /** GUIDE HINTS (companion.ui.GuideHints): ON = a GUIDE entry's hint before its answer. */
    var guideHints: Boolean
        get() = p.getBoolean("guide_hints", true)
        set(v) = p.edit().putBoolean("guide_hints", v).apply()

    /** The HUD's WILD POKéMON window on NOT CAUGHT (companion.ui.WildUncaughtOnly). */
    var wildUncaughtOnly: Boolean
        get() = p.getBoolean("wild_uncaught_only", false)
        set(v) = p.edit().putBoolean("wild_uncaught_only", v).apply()

    /** ROTATION (GameRotation): which way a game turns on one screen. AUTO = the device's rotation. */
    var gameRotation: com.pokedaisy.app.companion.GameRotation
        get() = com.pokedaisy.app.companion.GameRotation.of(p.getInt("game_rotation", 0))
        set(v) = p.edit().putInt("game_rotation", v.id).apply()

    /** Single-screen devices: the companion's side panel is locked beside the game (see [SidePanel]). */
    var sidePanelDocked: Boolean
        get() = p.getBoolean("side_panel_docked", defaults.sidePanelDocked)
        set(v) = p.edit().putBoolean("side_panel_docked", v).apply()

    /** Single-screen devices: the side panel's width, as a fraction of the screen's (see [SidePanel]). */
    var sidePanelWidth: Float
        get() = p.getFloat("side_panel_width", com.pokedaisy.app.companion.SIDE_PANEL_DEFAULT_WIDTH)
        set(v) = p.edit().putFloat("side_panel_width", v).apply()

    /** One screen held sideways: the companion opens as a window in the middle, over the game (true), or in the side
     * panel on the right (SETTINGS > COMPANION VIEW; see [SidePanel]). */
    var companionWindow: Boolean
        get() = p.getBoolean("companion_window", defaults.companionWindow)
        set(v) = p.edit().putBoolean("companion_window", v).apply()

    /** SETTINGS > COMPANION BUTTON: ON (0, default), BOTTOM SCREEN ONLY (1) or OFF (2). It was the ON / OFF `companion_tab`
     * until 1.7.1: an OFF there stays OFF. */
    var companionButton: com.pokedaisy.app.companion.CompanionButton
        get() {
            if (!p.contains("companion_button") && !p.getBoolean("companion_tab", true)) return com.pokedaisy.app.companion.CompanionButton.OFF
            return com.pokedaisy.app.companion.CompanionButton.of(p.getInt("companion_button", com.pokedaisy.app.companion.CompanionButton.ON.id))
        }
        set(v) = p.edit().putInt("companion_button", v.id).apply()

    /** The one-screen white edge tab and the HUD's COMPANION show ([companionButton]). */
    val companionTab: Boolean get() = companionButton.topShown

    /** A DS / 3DS game's COMPANION / GAME SCREEN switch shows ([companionButton]). */
    val companionSwitch: Boolean get() = companionButton.switchShown

    /** A phone held upright: the companion right under the game, the touch controls at the screen's bottom, instead of
     * the companion along the bottom (SETTINGS > COMPANION; see [PortraitPanel]). A DS game's touch screen takes the
     * companion's place. On by default since 1.3.2 (the user's call): only a player who picked AT BOTTOM keeps it. */
    var portraitCompanionUnderGame: Boolean
        get() = p.getBoolean("portrait_companion_under_game", true)
        set(v) = p.edit().putBoolean("portrait_companion_under_game", v).apply()

    /** SETTINGS > FOLD LAYOUT: OFF (0), HALF OPEN (1, default) or ALWAYS (2: half open and unfolded flat). It was the
     * ON / OFF `fold_layout` until 1.6.x: an OFF there stays OFF. */
    var foldMode: com.pokedaisy.app.companion.FoldMode
        get() {
            if (!p.contains("fold_mode") && !p.getBoolean("fold_layout", true)) return com.pokedaisy.app.companion.FoldMode.OFF
            return com.pokedaisy.app.companion.FoldMode.of(p.getInt("fold_mode", com.pokedaisy.app.companion.FoldMode.HALF_OPEN.id))
        }
        set(v) = p.edit().putInt("fold_mode", v.id).apply()

    val foldLayout: Boolean get() = foldMode != com.pokedaisy.app.companion.FoldMode.OFF

    /** SETTINGS > TABLETOP CONTROLS: a foldable half open like a laptop puts the touch controls on the bottom half, either side
     * of a narrower companion (BOTTOM SIDES, true), or on the top half beside the game (ON GAME, false: the default). */
    var tabletopControlsBottom: Boolean
        get() = p.getBoolean("tabletop_controls_bottom", defaults.tabletopControlsBottom)
        set(v) = p.edit().putBoolean("tabletop_controls_bottom", v).apply()

    /** This device has reported a hinge (a foldable): FOLD LAYOUT's row shows on both screens. */
    var foldSeen: Boolean
        get() = p.getBoolean("fold_seen", false)
        set(v) = p.edit().putBoolean("fold_seen", v).apply()

    /** A phone held upright in a DS game: the touch screen's slot (where the companion goes) as a ratio of the screen's
     * width, kept apart from [portraitCompanionRatio]. 0.76: the DS screen (4:3) over its COMPANION switch, with the touch
     * controls still getting the space below on a 18.5:9 phone (PortraitLayout.padInGap; 0.8 missed it by a few px). */
    var portraitDsRatio: Float
        get() = p.getFloat("portrait_ds_ratio", 0.76f)
        set(v) = p.edit().putFloat("portrait_ds_ratio", v).apply()

    /** A phone held upright: the companion's height, as a ratio of the screen's width (see [PortraitPanel]). */
    /** Upright: the companion hidden under its grip, the game alone (GitHub #125). */
    var portraitCompanionHidden: Boolean
        get() = p.getBoolean("portrait_companion_hidden", false)
        set(v) = p.edit().putBoolean("portrait_companion_hidden", v).apply()

    var portraitCompanionRatio: Float
        // PortraitLayout.DEFAULT_RATIO: the Thor bottom screen's shape (spelled out: ui-preview's data module has no UI).
        get() = p.getFloat("portrait_companion_ratio", 1080f / 1240f)
        set(v) = p.edit().putFloat("portrait_companion_ratio", v).apply()

    /** The companion tabs shown in the bottom screen's tab bar (see
     * [com.pokedaisy.app.companion.COMPANION_TABS]); the rest are
     * reached from its SETTINGS tab. A pick saved before HOME existed gets HOME first, the last tab past
     * [com.pokedaisy.app.companion.MAX_BAR_TABS] going under MORE (`companion_tabs_home`: the pick has been saved since,
     * so a HOME the player took off the bar stays off). */
    var companionTabs: List<String>
        get() {
            val stored = p.getString("companion_tabs", null)?.split(",")?.filter { it.isNotBlank() }
                ?: return com.pokedaisy.app.companion.DEFAULT_COMPANION_TABS
            if (!com.pokedaisy.app.companion.FlaggedFeatures.homeTab) return stored.filter { it != com.pokedaisy.app.companion.HomeTab.ID }
            if (p.getBoolean("companion_tabs_home", false)) return com.pokedaisy.app.companion.HomeTab.first(stored)
            return withHomeFirst(stored)
        }
        set(v) = p.edit().putString("companion_tabs", v.joinToString(",")).putBoolean("companion_tabs_home", true).apply()

    /** TYPES' chart in a game whose own the companion doesn't have. */
    var standardTypeChart: com.pokedaisy.app.companion.data.StandardChart
        get() = p.getString("type_chart", null).let { n -> com.pokedaisy.app.companion.data.StandardChart.entries.firstOrNull { it.name == n } }
            ?: com.pokedaisy.app.companion.data.StandardChart.GEN6
        set(v) = p.edit().putString("type_chart", v.name).apply()

    /** SETTINGS > HOME TAB's cards, in order ([com.pokedaisy.app.companion.HomeCard] ids); empty = every card off. */
    var homeCards: List<String>
        get() = p.getString("home_cards", null)?.split(",")?.filter { it.isNotBlank() }
            ?: com.pokedaisy.app.companion.HomeTab.DEFAULT_CARDS
        set(v) = p.edit().putString("home_cards", v.joinToString(",")).apply()

    /** HOME's shortcut places (tab ids or [com.pokedaisy.app.companion.HomeTab.idOf]'s, "" = an empty place).
     * `home_shortcuts_actions`: saved by a build whose shortcuts can be actions ([com.pokedaisy.app.companion.HomeTab.savedShortcuts]). */
    var homeShortcuts: List<String>
        get() = com.pokedaisy.app.companion.HomeTab.savedShortcuts(
            p.getString("home_shortcuts", null)?.split(","), p.getBoolean("home_shortcuts_actions", false),
        )
        set(v) = p.edit().putString("home_shortcuts", v.joinToString(",")).putBoolean("home_shortcuts_actions", true).apply()

    /** Games whose GUIDE notice ("written with AI help, may be wrong") was accepted. */
    fun guideNoticeAccepted(game: String): Boolean = game in guideNoticeGames()
    fun acceptGuideNotice(game: String) =
        p.edit().putString("guide_notice_ok", (guideNoticeGames() + game).joinToString(",")).apply()
    private fun guideNoticeGames(): Set<String> =
        p.getString("guide_notice_ok", null)?.split(",")?.filter { it.isNotBlank() }?.toSet() ?: emptySet()

    /** Display-only ROM name override (keyed by file name); null = use the file name. */
    fun romDisplayName(fileName: String): String? = p.getString("romname_${fileName}", null)
    fun romDisplayNames(): Map<String, String> = p.keys().mapNotNull { key ->
        if (!key.startsWith("romname_")) null
        else p.getString(key, null)?.let { key.removePrefix("romname_") to it }
    }.toMap()
    fun setRomDisplayName(fileName: String, name: String?) = p.edit().apply {
        if (name.isNullOrBlank()) remove("romname_${fileName}") else putString("romname_${fileName}", name.trim())
    }.apply()

    /**
     * Where the ROM was imported *from* (its original on-device path, best-effort
     * resolved from the picker's content:// URI), so the library can show that
     * instead of the copy under this app's private storage. Null if unknown (e.g.
     * a file dropped directly into the roms/ folder, or picked from a provider
     * with no real filesystem path, like Drive).
     */
    fun romSourcePath(fileName: String): String? = p.getString("romsrc_${fileName}", null)
    fun setRomSourcePath(fileName: String, path: String?) = p.edit().apply {
        if (path.isNullOrBlank()) remove("romsrc_${fileName}") else putString("romsrc_${fileName}", path)
    }.apply()

    /** Custom folder for game saves (.sav/.srm); null = the app's own files/saves/. */
    var savesDirOverride: String?
        get() = p.getString("saves_dir_override", null)
        set(v) = p.edit().putString("saves_dir_override", v).apply()

    /** The folder the Vault was first made in ([VaultFiles]), kept whatever the saves folder becomes: looked for anywhere
     * else it would seem empty. Null = never opened. */
    var vaultDir: String?
        get() = p.getString("vault_dir", null)
        set(v) = p.edit().putString("vault_dir", v).apply()

    /** The Vault's box shown when it was last closed ([com.pokedaisy.app.companion.data.save.VaultBook.openingBox]). */
    var vaultBox: Int
        get() = p.getInt("vault_box", 0)
        set(v) = p.edit().putInt("vault_box", v).apply()

    /** Custom folder for save states (a folder per game inside it, Settings > FOLDERS > SAVE STATES); null = the app's
     * own files/states/. */
    var statesDirOverride: String?
        get() = p.getString("states_dir_override", null)
        set(v) = p.edit().putString("states_dir_override", v).apply()

    /** More folders to look for a game's save in, after [savesDirOverride] (Settings > FOLDERS >
     * ALSO LOOK IN; see [SavesLocation.saveFor]). New saves still go to the saves folder. */
    var extraSaveDirs: List<String>
        get() = p.getString("extra_save_dirs", null)?.split('\n')?.filter { it.isNotBlank() }.orEmpty()
        set(v) = p.edit().putString("extra_save_dirs", v.distinct().joinToString("\n")).apply()

    /** Settings > FOLDERS > SAVE BACKUPS: a backup of the save each time a game starts ([SaveBackups]). */
    var saveBackups: Boolean
        get() = p.getBoolean("save_backups", true)
        set(v) = p.edit().putBoolean("save_backups", v).apply()

    /** SAVE BACKUPS' folder for every game's backups; null = a pokedaisy-backups folder beside each save. */
    var saveBackupsDir: String?
        get() = p.getString("save_backups_dir", null)
        set(v) = p.edit().putString("save_backups_dir", v).apply()

    /** SAVE BACKUPS > KEEP PER GAME: how many backups a game keeps, newest first. */
    var saveBackupsKeep: Int
        get() = p.getInt("save_backups_keep", 10)   // SaveBackups.KEEP
        set(v) = p.edit().putInt("save_backups_keep", v).apply()

    /** Settings > LIBRARY > AUTO STATE: the resume snapshot written every this many minutes of play too (so a crash or
     *  a dead battery loses at most that much), 0 = only when the game closes or sleeps (the default; opt-in only). */
    var autoStateMinutes: Int
        get() = p.getInt("auto_state_minutes", 0)
        set(v) = p.edit().putInt("auto_state_minutes", v).apply()

    /** SAVE BACKUPS > WHILE PLAYING: a backup every this many minutes of play too, 0 = only at a game's start (the
     *  player's choice, off unless picked). */
    var saveBackupsEvery: Int
        get() = p.getInt("save_backups_every", 0)
        set(v) = p.edit().putInt("save_backups_every", v).apply()

    /** [file]'s own save folder (the library menu's SAVE FOLDER); null = [SavesLocation.saveFor]'s search. */
    fun romSaveDir(fileName: String): String? = p.getString("romsavedir_${fileName}", null)
    fun setRomSaveDir(fileName: String, path: String?) = p.edit().apply {
        if (path.isNullOrBlank()) remove("romsavedir_${fileName}") else putString("romsavedir_${fileName}", path)
    }.apply()

    /** GBA SLOT (the library menu of Diamond to SoulSilver): the GBA game in the DS's Slot 2, null = none. On Android its
     * path, on iOS its file name (the app's folder moves with every update). */
    fun romGbaSlot(fileName: String): String? = p.getString("gbaslot_${fileName}", null)
    fun setRomGbaSlot(fileName: String, game: String?) = p.edit().apply {
        if (game.isNullOrBlank()) remove("gbaslot_${fileName}") else putString("gbaslot_${fileName}", game)
    }.apply()

    /** The player's own ROMs folders (first-time setup, the library's +, Settings > FOLDERS > ROMS FOLDERS): their
     * supported games are listed in the library and played in place, and they are rescanned for new ones whenever
     * the library opens. Several, so a player can link just `gba`, `gbc`, `nds` instead of a whole frontend tree,
     * which takes long to look through. Before there could be more than one it was `roms_folder`, read once here. */
    var romsFolders: List<String>
        get() = p.getString("roms_folders", null)?.split('\n')?.filter { it.isNotBlank() }
            ?: listOfNotNull(p.getString("roms_folder", null))
        set(v) = p.edit().putString("roms_folders", v.distinct().joinToString("\n")).remove("roms_folder").apply()

    /** FOLDERS > LOOK FOR NEW GAMES: the linked folders are looked through each time the library opens. Off: only when a
     * folder is linked, on Refresh and RESCAN, and when the last list can't be trusted ([com.pokedaisy.app] RomFolder.owesScan). */
    var findNewGames: Boolean
        get() = p.getBoolean("find_new_games", true)
        set(v) = p.edit().putBoolean("find_new_games", v).apply()

    /** A scan of the linked folders began and hasn't finished (the app was closed halfway). */
    var romScanOwed: Boolean
        get() = p.getBoolean("rom_scan_owed", false)
        set(v) = p.edit().putBoolean("rom_scan_owed", v).apply()

    /** ROMs the player hid from the library (by path; the library menu's HIDE,
     * undone in Settings > HIDDEN GAMES). The file stays where it is, its name,
     * cover and saves too; a folder rescan just doesn't add it back. */
    var hiddenRoms: Set<String>
        get() = p.getString("hidden_roms", null)?.split("\n")?.filter { it.isNotBlank() }?.toSet() ?: emptySet()
        set(v) = p.edit().putString("hidden_roms", v.joinToString("\n")).apply()

    /** RANDOMIZE's options the last time a game was made (RomRandomizeFlow.encode): its LAST TIME style. */
    var randomizeLast: String?
        get() = p.getString("randomize_last", null)
        set(v) = p.edit().putString("randomize_last", v).apply()

    /** Games the app made itself (by path: RANDOMIZE's output), which the library can DELETE even in a linked folder. */
    var madeRoms: Set<String>
        get() = p.getString("made_roms", null)?.split("\n")?.filter { it.isNotBlank() }?.toSet() ?: emptySet()
        set(v) = p.edit().putString("made_roms", v.joinToString("\n")).apply()

    /** Game kits the player turned off (by kit id): kept, not read (docs/plans/game-kits.md). */
    var gameKitsOff: Set<String>
        get() = p.getString("game_kits_off", null)?.split("\n")?.filter { it.isNotBlank() }?.toSet() ?: emptySet()
        set(v) = p.edit().putString("game_kits_off", v.joinToString("\n")).apply()

    /** OFFICIAL KITS AUTO: the library fetches our signed kits now and then (OfficialKitSync); off, it doesn't. */
    var officialKitsAuto: Boolean
        get() = p.getBoolean("official_kits_auto", true)
        set(v) = p.edit().putBoolean("official_kits_auto", v).apply()

    /** When the official kits' list was last read (ms). */
    var officialKitsCheckedAt: Long
        get() = p.getLong("official_kits_checked", 0L)
        set(v) = p.edit().putLong("official_kits_checked", v).apply()

    /** The first-import notice about kits was accepted (I UNDERSTAND): shown once. */
    var gameKitsNoticeSeen: Boolean
        get() = p.getBoolean("game_kits_notice", false)
        set(v) = p.edit().putBoolean("game_kits_notice", v).apply()

    /** Blocked games the player chose to play with a kit anyway, by kit id (the block's notice is shown once a kit). */
    var gameKitsBlockSeen: Set<String>
        get() = p.getString("game_kits_block_seen", null)?.split("\n")?.filter { it.isNotBlank() }?.toSet() ?: emptySet()
        set(v) = p.edit().putString("game_kits_block_seen", v.joinToString("\n")).apply()

    /** The player's favorite games (by path): first in the library whatever its order, a star on each. */
    var favoriteRoms: Set<String>
        get() = libraryList(p.getString("favorite_roms", null)).toSet()
        set(v) = p.edit().putString("favorite_roms", libraryList(v)).apply()

    /** Settings > APP > BETA UPDATES: the updater offers pre-releases too (AppUpdater). Unset = on while a beta
     *  build runs (someone who installed a beta by hand gets the next one), off otherwise. */
    fun betaUpdates(runningBeta: Boolean): Boolean =
        if (p.contains("beta_updates")) p.getBoolean("beta_updates", false) else runningBeta
    fun setBetaUpdates(on: Boolean) = p.edit().putBoolean("beta_updates", on).apply()

    /** Settings > APP > DETAILED LOG (companion.DetailedLog). Unset = on while a beta (or debug) build runs, off otherwise. */
    fun detailedLog(runningBeta: Boolean): Boolean =
        if (p.contains("detailed_log")) p.getBoolean("detailed_log", false) else runningBeta
    fun setDetailedLog(on: Boolean) = p.edit().putBoolean("detailed_log", on).apply()

    /** Crash reports (CrashReports.kt): off until the player opts in. */
    var crashReportsEnabled: Boolean
        get() = p.getBoolean("crash_reports_enabled", false)
        set(v) = p.edit().putBoolean("crash_reports_enabled", v).apply()

    /** The one-time "send crash reports?" ask was shown (answered or not) - never again. */
    var crashReportsAsked: Boolean
        get() = p.getBoolean("crash_reports_asked", false)
        set(v) = p.edit().putBoolean("crash_reports_asked", v).apply()

    /** App opens (process starts) so far - the ask waits for the third. */
    var appOpenCount: Int
        get() = p.getInt("app_open_count", 0)
        set(v) = p.edit().putInt("app_open_count", v).apply()

    /** First-time setup finished or skipped; it only shows while this is false and the library is empty. */
    /** The version whose WHAT'S NEW ([com.pokedaisy.app.companion.WhatsNew]) the Library last showed, or that was
     *  installed fresh (nothing to tell then); null before any. */
    var whatsNewSeen: String?
        get() = p.getString("whats_new_seen", null)
        set(v) = p.edit().putString("whats_new_seen", v).apply()

    /** How long games have run in front, not asleep, on this device (ms): only for the support window's timing. */
    var playMillis: Long
        get() = p.getLong("play_millis", 0L)
        set(v) = p.edit().putLong("play_millis", v).apply()

    /** [playMillis] at which the support window ([com.pokedaisy.app.companion.SupportAsk]) is due; each answer moves it on. */
    var supportAskAt: Long
        get() {
            // The one-time ask's answer (support_ask_done: NO THANKS or a site, 1.6 to 1.7's betas): its next point, once.
            if (p.getBoolean("support_ask_done", false)) {
                val at = com.pokedaisy.app.companion.SupportAsk.afterOldAnswer(playMillis)
                p.edit().putLong("support_ask_at", at).remove("support_ask_done").apply()
                return at
            }
            return p.getLong("support_ask_at", com.pokedaisy.app.companion.SupportAsk.FIRST_ASK)
        }
        set(v) = p.edit().putLong("support_ask_at", v).apply()

    /** The player said I ALREADY SUPPORT in the support window: it never asks again. */
    var supportAskSupporter: Boolean
        get() = p.getBoolean("support_supporter", false)
        set(v) = p.edit().putBoolean("support_supporter", v).apply()

    /** The Library's one-time EXPAND introduction ([com.pokedaisy.app.companion.ui.ExpandIntro]) has been answered. */
    var expandIntroSeen: Boolean
        get() = p.getBoolean("expand_intro_seen", false)
        set(v) = p.edit().putBoolean("expand_intro_seen", v).apply()

    /** EXPAND's one-time offer in a game it knows (the companion's ExpandIntro) has been answered. */
    var expandGameOfferSeen: Boolean
        get() = p.getBoolean("expand_game_offer_seen", false)
        set(v) = p.edit().putBoolean("expand_game_offer_seen", v).apply()

    var setupDone: Boolean
        get() = p.getBoolean("setup_done", false)
        set(v) = p.edit().putBoolean("setup_done", v).apply()

    /** Settings' RUN SETUP: the library shows setup again the next time it comes back. */
    var setupRequested: Boolean
        get() = p.getBoolean("setup_requested", false)
        set(v) = p.edit().putBoolean("setup_requested", v).apply()

    /** A ThemeSpec.id (Theme.kt's APP_THEMES / SEASONAL_THEMES): 8 = PokeDaisy, the default (DAISY_THEME_ID - spelled
     * out: ui-preview's data module has no UI). 0-7 were the old game-named themes (FireRed, LeafGreen, ...), which only
     * changed the top screen's backdrop: whoever picked one is on the default now (the user's call, 2026-11-01). */
    var appTheme: Int
        get() = p.getInt("app_theme", 8).let { if (it in 0..7) 8 else it }
        set(v) = p.edit().putInt("app_theme", v).apply()

    /** The theme worn before a limited-time one was picked: back to it once that one's dates are over. */
    var themeBeforeSeasonal: Int
        get() = p.getInt("theme_before_seasonal", 8).let { if (it in 0..7) 8 else it }
        set(v) = p.edit().putInt("theme_before_seasonal", v).apply()

    /** Limited-time themes whose "it's here" popup has shown, as "<theme id>:<first day of its window>" (once a year each). */
    var seasonalThemesShown: Set<String>
        get() = p.getString("seasonal_themes_shown", null)?.split("\n")?.filter { it.isNotBlank() }?.toSet() ?: emptySet()
        set(v) = p.edit().putString("seasonal_themes_shown", v.joinToString("\n")).apply()

    /** SETTINGS > DARK MODE: 0 off (the OPTION screen's white windows), 1 on, 2 AUTO (the device's own light / dark
     * setting; the default since 2026-12-20, the user's call: whoever never picked one follows the device). See DarkMode (companion/ui/theme/DarkMode.kt). */
    var darkMode: Int
        get() = p.getInt("dark_mode", 2)
        set(v) = p.edit().putInt("dark_mode", v).apply()

    /** SETTINGS > HIGH CONTRAST: black on white (white on black in DARK MODE) on both screens. See HighContrast. */
    var highContrast: Boolean
        get() = p.getBoolean("high_contrast", false)
        set(v) = p.edit().putBoolean("high_contrast", v).apply()

    /** SETTINGS > TEXT SHADOWS: the drop shadow under text. See TextShadows. */
    var textShadows: Boolean
        get() = p.getBoolean("text_shadows", true)
        set(v) = p.edit().putBoolean("text_shadows", v).apply()

    /** SETTINGS > REDUCE MOTION: a ReduceMotionMode id (0 AUTO, the default: the device's own switch). */
    var reduceMotion: Int
        get() = p.getInt("reduce_motion", 0)
        set(v) = p.edit().putInt("reduce_motion", v).apply()

    /** SETTINGS > FONT: the app's text font by AppFont ordinal (companion/ui/theme/AppFont.kt). Unset = AppFont.DEFAULT
     * (PIXEL SMALL, 4): a player who picked PIXEL (0) keeps it. */
    var appFont: Int
        get() = p.getInt("app_font", 4)   // AppFont.PIXEL_SMALL.ordinal (PrefsCompanionSettingsTest checks it)
        set(v) = p.edit().putInt("app_font", v).apply()

    /** SETTINGS > FONT SIZE: an AppFontSize ordinal (0 SMALL, 1 MEDIUM the default, 2 LARGE, 3 MORE SIZES). */
    var fontSize: Int
        get() = if (!com.pokedaisy.app.companion.FlaggedFeatures.modernLook) 1 else p.getInt("font_size", 1)
        set(v) = p.edit().putInt("font_size", v).apply()

    /** FONT SIZE > MORE SIZES: the text's size in percent of MEDIUM's (50 - 200). */
    var fontSizePercent: Int
        get() = if (!com.pokedaisy.app.companion.FlaggedFeatures.modernLook) 100 else p.getInt("font_size_percent", 100)
        set(v) = p.edit().putInt("font_size_percent", v).apply()

    /** FONT TYPE's added font: its file's name under files/look/fonts ("" = none; AppFonts.custom). */
    var customFont: String
        get() = if (!com.pokedaisy.app.companion.FlaggedFeatures.modernLook) "" else p.getString("custom_font", null) ?: ""
        set(v) = p.edit().putString("custom_font", v).apply()

    /** MY LOOK > APP BACKGROUND: 0 the look's own, 1 the player's picture (LookBackground). */
    var appBackground: Int
        get() = if (!com.pokedaisy.app.companion.FlaggedFeatures.modernLook) 0 else p.getInt("app_background", 0)
        set(v) = p.edit().putInt("app_background", v).apply()

    /** MY LOOK > COMPANION BACKGROUND: 0 the game's / the look's own, 1 its own picture, 2 the app's picture (LookBackground). */
    var companionBackground: Int
        get() = if (!com.pokedaisy.app.companion.FlaggedFeatures.modernLook) 0 else p.getInt("companion_background", 0)
        set(v) = p.edit().putInt("companion_background", v).apply()

    /** SIDE BARS: what's beside a game that doesn't fill the screen (a SideBars ordinal: DEFAULT, BLACK, MY PICTURES). */
    var sideBars: Int
        get() = if (!com.pokedaisy.app.companion.FlaggedFeatures.modernLook) 0 else p.getInt("side_bars", 0)
        set(v) = p.edit().putInt("side_bars", v).apply()

    /** TAB BAR > POSITION / SIZE (the companion's: a TabBarPlace ordinal, compact) and MENU BAR / MENU BAR SIZE (the
     * library's GAMES / TOOLS / SETTINGS: a MenuBarPlace ordinal, compact). */
    var tabBarPlace: Int
        get() = if (!com.pokedaisy.app.companion.FlaggedFeatures.modernLook) 0 else p.getInt("tab_bar_place", 0)
        set(v) = p.edit().putInt("tab_bar_place", v).apply()
    var tabBarCompact: Boolean
        get() = com.pokedaisy.app.companion.FlaggedFeatures.modernLook && p.getBoolean("tab_bar_compact", false)
        set(v) = p.edit().putBoolean("tab_bar_compact", v).apply()
    var menuBarPlace: Int
        get() = if (!com.pokedaisy.app.companion.FlaggedFeatures.modernLook) 0 else p.getInt("menu_bar_place", 0)
        set(v) = p.edit().putInt("menu_bar_place", v).apply()
    /** MENU BAR SIZE: a MenuBarSize ordinal. Before AUTO it was COMPACT or not ("menu_bar_compact"). */
    var menuBarSize: Int
        get() = when {
            !com.pokedaisy.app.companion.FlaggedFeatures.modernLook -> 0
            p.contains("menu_bar_size") -> p.getInt("menu_bar_size", 0)
            p.getBoolean("menu_bar_compact", false) -> 2   // MenuBarSize.COMPACT
            else -> 0
        }
        set(v) = p.edit().putInt("menu_bar_size", v).apply()

    /** COMPANION > TAB BAR's SHOW AS: false = the tabs' names, true = their icons. */
    var tabIcons: Boolean
        get() = com.pokedaisy.app.companion.FlaggedFeatures.modernLook && p.getBoolean("tab_icons", false)
        set(v) = p.edit().putBoolean("tab_icons", v).apply()

    /** SHOW AS PLAIN ICONS: with [tabIcons], the icons in the tab's one colour instead of their own. */
    var tabIconsPlain: Boolean
        get() = com.pokedaisy.app.companion.FlaggedFeatures.modernLook && p.getBoolean("tab_icons_plain", false)
        set(v) = p.edit().putBoolean("tab_icons_plain", v).apply()

    /** SHOW AS ICONS + NAMES: with [tabIcons], each tab's icon with its name beside it. */
    var tabIconsNamed: Boolean
        get() = com.pokedaisy.app.companion.FlaggedFeatures.modernLook && p.getBoolean("tab_icons_named", false)
        set(v) = p.edit().putBoolean("tab_icons_named", v).apply()

    /** The font RETRO wore before VIEW MODERN put on its own (AppViews.set gives it back). */
    var appFontRetro: Int
        get() = p.getInt("app_font_retro", 4)
        set(v) = p.edit().putInt("app_font_retro", v).apply()

    /** SETTINGS > VIEW: 0 RETRO (the default), 1 MODERN (AppView, companion/ui/theme/AppView.kt). */
    var appView: Int
        get() = if (!com.pokedaisy.app.companion.FlaggedFeatures.modernLook) 0 else p.getInt("app_view", 0)
        set(v) = p.edit().putInt("app_view", v).apply()

    /** [com.pokedaisy.app.companion.FirstLook] has run: this install's starting view and one-time asks are decided. */
    var lookSettled: Boolean
        get() = p.getBoolean("look_settled", false)
        set(v) = p.edit().putBoolean("look_settled", v).apply()

    /** CUSTOMIZE's one-time ask on the Library ([com.pokedaisy.app.companion.FirstLook]): ASK_DUE, ASK_LATER or ASK_DONE. */
    var customizeAsk: Int
        get() = p.getInt("customize_ask", com.pokedaisy.app.companion.FirstLook.ASK_DONE)
        set(v) = p.edit().putInt("customize_ask", v).apply()

    /** The VIEW picker (AppViewIntro) was answered, or this install never needed it. */
    var appViewAsked: Boolean
        get() = !com.pokedaisy.app.companion.FlaggedFeatures.modernLook || p.getBoolean("app_view_asked", false)
        set(v) = p.edit().putBoolean("app_view_asked", v).apply()

    /** User-supplied SteamGridDB API key (Settings > Cover Art) — see
     * [SteamGridDbClient]. Null/blank = cover-art fetching is off; nothing is
     * ever bundled in the APK, only fetched live and cached under
     * `files/covers/` once a key is set. */
    var steamGridDbApiKey: String?
        get() = p.getString("steamgriddb_api_key", null)
        set(v) = p.edit().putString("steamgriddb_api_key", v?.trim()?.takeIf { it.isNotEmpty() }).apply()

    /** The player's RetroAchievements *Web API* key (retroachievements.org > Settings - not
     * the sign-in token), entered in Settings > Cover Art: box art covers
     * ([RetroAchievements.gameBoxArtUrl]). Null = none. */
    var raWebApiKey: String?
        get() = p.getString("ra_web_api_key", null)
        set(v) = p.edit().putString("ra_web_api_key", v?.trim()?.takeIf { it.isNotEmpty() }).apply()

    /** The player's screenscraper.fr account (Settings > ScreenScraper, setup, the update's popup;
     * read as `screenScraperAccount`, ScreenScraperClient.kt). Its API has no login token, so the
     * password is kept here (private prefs) and sent with each call; never logged. */
    var screenScraperUser: String?
        get() = p.getString("ss_user", null)
        set(v) = p.edit().putString("ss_user", v?.trim()?.takeIf { it.isNotEmpty() }).apply()
    var screenScraperPassword: String?
        get() = p.getString("ss_password", null)
        set(v) = p.edit().putString("ss_password", v?.takeIf { it.isNotEmpty() }).apply()

    /** ScreenScraper also downloads each game's video (a few MB each) for the launcher's media screen. */
    var screenScraperVideos: Boolean
        get() = p.getBoolean("ss_videos", true)
        set(v) = p.edit().putBoolean("ss_videos", v).apply()

    /** The update's "set up ScreenScraper?" popup has been shown (whatever the answer): only once. */
    var screenScraperAsked: Boolean
        get() = p.getBoolean("ss_asked", false)
        set(v) = p.edit().putBoolean("ss_asked", v).apply()

    /** CLOUD SYNC > SYNC SAVES (on once signed in; off = nothing moves, the sign-in kept). */
    var cloudSyncSaves: Boolean
        get() = p.getBoolean("cloud_sync_saves", true)
        set(v) = p.edit().putBoolean("cloud_sync_saves", v).apply()

    /** CLOUD SYNC > ACHIEVEMENTS: each game's RetroAchievements go up beside its save (cloud/CloudAchievements.kt). */
    var cloudAchievements: Boolean
        get() = p.getBoolean("cloud_achievements", true)
        set(v) = p.edit().putBoolean("cloud_achievements", v).apply()

    /** CLOUD SYNC > COVERS: each game's library cover goes up for the website (cloud/CloudCovers.kt). */
    var cloudCovers: Boolean
        get() = p.getBoolean("cloud_covers", true)
        set(v) = p.edit().putBoolean("cloud_covers", v).apply()

    /** CLOUD SYNC > LIVE VIEW: the game as it stands goes up while it's played, for the website (cloud/CloudLive.kt). */
    var cloudLiveView: Boolean
        get() = p.getBoolean("cloud_live_view", true)
        set(v) = p.edit().putBoolean("cloud_live_view", v).apply()

    /** CLOUD SYNC > MOBILE DATA: 0 SAVES ONLY (ROMs wait for Wi-Fi), 1 EVERYTHING, 2 NOTHING. */
    var cloudMobileData: Int
        get() = p.getInt("cloud_mobile_data", 0).coerceIn(0, 2)
        set(v) = p.edit().putInt("cloud_mobile_data", v.coerceIn(0, 2)).apply()

    /** This device's name in DEVICES (empty = the model's). */
    var cloudDeviceName: String
        get() = p.getString("cloud_device_name", null).orEmpty()
        set(v) = p.edit().putString("cloud_device_name", v.take(40)).apply()

    /** With a second screen, the library is the launcher: the game list on one screen, the focused
     * game's media on the other ([LauncherScreen]). Off = the classic library on the main screen. */
    var dualScreenLauncher: Boolean
        get() = p.getBoolean("dual_screen_launcher", true)
        set(v) = p.edit().putBoolean("dual_screen_launcher", v).apply()

    /** The launcher's X: the game list on the second screen and the media on the main one. */
    var launcherSwapped: Boolean
        get() = p.getBoolean("launcher_swapped", false)
        set(v) = p.edit().putBoolean("launcher_swapped", v).apply()

    private companion object {
        const val RECENT_CAP = 10   // more than the 3 shown, so deleted ROMs don't starve the row
    }
}

/** A tab bar picked before HOME existed: HOME first, then the pick, cut to the bar's [com.pokedaisy.app.companion.MAX_BAR_TABS]
 * (the last one goes under MORE). */
internal fun withHomeFirst(stored: List<String>): List<String> =
    (listOf(com.pokedaisy.app.companion.HomeTab.ID) + stored.filter { it != com.pokedaisy.app.companion.HomeTab.ID })
        .take(com.pokedaisy.app.companion.MAX_BAR_TABS)
