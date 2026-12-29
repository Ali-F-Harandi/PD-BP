package com.pokedaisy.app.companion

/** Stable identities for settings implemented by both mobile hosts. Each screen owns its display labels. */
enum class SharedSetting {
    CLICK_SOUND,
    BATTLE_HINTS,
    FOE_IVS,
    TAB_BAR,
    DARK_MODE,
    THEME,
    LANGUAGE,
    TIPS,
    HELP,
    FF,
    FF_SPEED,
    GAME_SPEED,
    GAME_VOLUME,
    MUTE_GAME,
    ONE_TAP_MOVES,
    BATTLE_COACH,
    HINTS_ON_GAME,
    BATTLE_INFO,
    BATTLE_STYLE,
    BATTLE_VIEW,
    BATTLE_FOCUS,
    LAST_BALL,
    RESUME_GAMES,
    TOUCH_CONTROLS,
    COMPANION_VIEW,
    SPEED_OPTIONS,
    INSTANT_TEXT,
    REUSABLE_TMS,
    AUTO_RUN,
    RUN_INDOORS,
    WILD_ENCOUNTERS,
    GAME_BUTTONS,
    HOTKEYS,
    QUICK_MENU,
    HUD,
    BATTLE_BUTTONS,
    REWIND,
    BOSS_RETRY,
    CHEATS,
    ASPECT,
    ZOOM,
    AUTO_ZOOM_IN,
    LOOK_AROUND,
    TRADE_EVOS,
    NO_HMS_NEEDED,
    EXP_SHARE,
    LEVEL_CAP,
    DISPLAY_OPTIONS,
    FPS_CPU,
    STATUS_BAR,
    OVERLAY,
    SHADERS,
    FILTER,
    GRID,
    GBA_COLORS,
    UNLIT_SCREEN,
    ON_COMPANION,
    SMOOTHING,
    DAY_AND_NIGHT,
    SHINY_ODDS,
    SHINY_ALERT,
    UNCAUGHT_ALERT,
    LOW_HP_BEEP,
    FIELD_POISON,
    ALWAYS_CATCH,
    EASY_FISHING,
    MIRAGE_ISLAND,
    SKIP_NICKNAMES,
    TEXT_CLICK,
    NUZLOCKE,
    FLY_STYLE,
    FLIGHT_AREA,
    FLY_ON,
    FOLLOWER,
    PLAYER_LOOK,
    RIVAL_LOOK,
    TEXT_LOOK,
    RIDE_ON,
    AUTO_REFILL,
    POKEMON_PICTURES,
    // LOOK's rows (1.7.0's look batch, FlaggedFeatures.modernLook): pure shared state, so an iPad shows them too.
    VIEW,
    IN_GAME,
    FONT_TYPE,
    FONT_SIZE,
    // Rows given an id for per-game settings (GameSettings.kt); the Android companion's alone so far ([ANDROID_ONLY]).
    FF_MODE,
    FF_MUSIC,
    FF_SOUNDS,
    SCENE_SPEEDS,
    RUNNING_SHOES,
    DS_CORE,
    DS_RESOLUTION,
    N3DS_RESOLUTION,
    N3DS_CORE,
    DS_CPU_BOOST,
    DS_SMOOTH,
    BATTLE_ZOOM,
    DS_LAYOUT,
    DS_BORDER,
    HIDE_BATTLE_MENU,
    QUICK_HATCH,
    UNDO_TURN,
    /** SETTINGS FOR: ALL GAMES / THIS GAME. */
    SETTINGS_FOR,
    CUSTOMIZE,
    // Rows both hosts run that iOS showed only once they had an id (its shownRows is by id).
    WILD_PIN,
    LEVEL_UP_ALL,
    SPOILERS,
    HOME_TAB,
    CHALLENGE_ICONS,
    ACHIEVEMENT_POPUPS,
    PROGRESS_POPUPS,
    ITEM_POPUPS,
    TWEAKS,
    SIDE_BARS,
    CAMERA_NOTCH,
    DISCORD,
    BUG_REPORT,
    DETAILED_LOG;

    companion object {
        /** Rows only the Android companion draws: an iPad's SETTINGS (its shownRows) leaves them out as before. */
        val ANDROID_ONLY = setOf(DS_CORE, N3DS_CORE, HIDE_BATTLE_MENU, FF_SOUNDS)

        /** Rows with nothing to act on in Pokemon Conquest: no field to walk, no party battle, no wild Pokemon, TMs or
         * EXP, and nothing the companion could spoil (it lists what the game's own lists show). */
        val NOT_IN_CONQUEST = setOf(
            REWIND, SPOILERS, BATTLE_HINTS, FOE_IVS, ONE_TAP_MOVES, BATTLE_COACH, HINTS_ON_GAME, BATTLE_INFO, BATTLE_STYLE,
            BATTLE_VIEW, BATTLE_FOCUS, LAST_BALL, INSTANT_TEXT, REUSABLE_TMS, AUTO_RUN, RUN_INDOORS, WILD_ENCOUNTERS, HUD,
            BATTLE_BUTTONS, BOSS_RETRY, TRADE_EVOS, NO_HMS_NEEDED, EXP_SHARE, LEVEL_CAP, DAY_AND_NIGHT, SHINY_ODDS, SHINY_ALERT,
            UNCAUGHT_ALERT, LOW_HP_BEEP, FIELD_POISON, ALWAYS_CATCH, EASY_FISHING, NUZLOCKE, FLY_STYLE, FLIGHT_AREA, FLY_ON,
            FOLLOWER, PLAYER_LOOK, RIVAL_LOOK, TEXT_LOOK, RIDE_ON, AUTO_REFILL, SCENE_SPEEDS, RUNNING_SHOES, BATTLE_ZOOM,
            HIDE_BATTLE_MENU, QUICK_HATCH, UNDO_TURN, WILD_PIN, LEVEL_UP_ALL, ITEM_POPUPS,
            MIRAGE_ISLAND, SKIP_NICKNAMES, TEXT_CLICK,
        )

        fun available(running: Boolean, cheats: Boolean, gba: Boolean): Set<SharedSetting> =
            entries.filterTo(mutableSetOf()) {
                it !in ANDROID_ONLY && when (it) {
                    // A running game's own: SPOILERS is per ROM, WILD PIN / LEVEL UP ALL act on the game.
                    GAME_SPEED, FF, SPOILERS, WILD_PIN, LEVEL_UP_ALL -> running
                    CHEATS -> cheats
                    BOSS_RETRY, UNDO_TURN -> gba
                    else -> true
                }
            }
    }
}
