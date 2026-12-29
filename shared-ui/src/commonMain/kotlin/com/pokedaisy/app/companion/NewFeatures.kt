package com.pokedaisy.app.companion

import kotlin.time.Clock
import kotlin.concurrent.Volatile
import com.pokedaisy.app.companion.i18n.tk

/**
 * The NEW tag on a just-shipped feature's settings row (both screens: `SettingRow(labelBadge = NewFeatures.badge(id))`,
 * drawn green like the Library's NEW), for [DAYS] days from the first launch of a build that has the feature - every
 * id in [ALL] is dated at app start ([init]), so a feature that comes with an update is new to that player for a week
 * from the update. Every new feature gets one (CLAUDE.md): add its id to [ALL] and the badge to its row.
 */
object NewFeatures {
    /** Shared battle buttons on iPhone and iPad. */
    const val IOS_BATTLE_BUTTONS = "ios_battle_buttons"
    /** Shared field HUD on iPhone and iPad. */
    const val IOS_FIELD_HUD = "ios_field_hud"
    /** GAME BUTTONS in the shared iPhone/iPad setup wizard. */
    const val IOS_SETUP_BUTTONS = "ios_setup_buttons"
    /** Shared game-button capture and bindings on iPhone and iPad. */
    const val IOS_GAME_BINDINGS = "ios_game_bindings"
    const val IOS_GAME_HOTKEYS = "ios_game_hotkeys"
    const val IOS_REWIND = "ios_rewind"
    const val IOS_TOUCH_SKINS = "ios_touch_skins"
    const val IOS_SCREEN_BORDERS = "ios_screen_borders"
    const val IOS_OVERLAY_IMPORTS = "ios_overlay_imports"
    const val IOS_STATUS_BAR = "ios_status_bar"
    const val IOS_PERFORMANCE = "ios_performance"
    const val IOS_TIPS = "ios_tips"
    const val IOS_FF_AUDIO = "ios_ff_audio"
    const val IOS_STEADY_MUSIC = "ios_steady_music"
    const val IOS_CLICK_SOUND = "ios_click_sound"
    const val IOS_SAVE_EDITOR = "ios_save_editor"
    const val IOS_SAVE_TRADE = "ios_save_trade"
    const val IOS_SAVE_COLLECTION = "ios_save_collection"
    const val IOS_DS_LAYOUT = "ios_ds_layout"
    const val IOS_DS_CPU_BOOST = "ios_ds_cpu_boost"
    const val IOS_BATTLE_ZOOM = "ios_battle_zoom"
    const val IOS_DS_SAVE_TOOLS = "ios_ds_save_tools"
    const val IOS_PAL_PARK = "ios_pal_park"
    const val IOS_POKE_TRANSFER = "ios_poke_transfer"
    const val IOS_COOP = "ios_coop"
    /** CRASH REPORTS on iPhone and iPad (IosCrashReports). */
    const val IOS_CRASH_REPORTS = "ios_crash_reports"
    /** VERSION and BETA UPDATES on iPhone and iPad (IosUpdates). */
    const val IOS_UPDATES = "ios_updates"
    const val IOS_SCALEFX_SMOOTHING = "ios_scalefx_smoothing"
    const val IOS_DAY_NIGHT = "ios_day_night"
    const val IOS_SHINY_ODDS = "ios_shiny_odds"
    const val IOS_FLIGHT = "ios_flight"
    const val IOS_AUTO_REFILL = "ios_auto_refill"
    const val IOS_SHINY_ALERT = "ios_shiny_alert"
    const val IOS_LAST_BALL = "ios_last_ball"
    const val IOS_BOSS_RETRY = "ios_boss_retry"
    const val IOS_UNDO_TURN = "ios_undo_turn"
    const val IOS_LOW_HP_BEEP = "ios_low_hp_beep"
    const val IOS_FIELD_POISON = "ios_field_poison"
    const val IOS_NUZLOCKE = "ios_nuzlocke"
    const val IOS_POKEMON_COSTUMES = "ios_pokemon_costumes"
    const val IOS_RIDE_ON = "ios_ride_on"
    const val IOS_TEXT_LOOK = "ios_text_look"
    const val IOS_RIVAL_LOOK = "ios_rival_look"
    const val IOS_PLAYER_LOOK = "ios_player_look"
    const val IOS_FOLLOWER = "ios_follower"
    const val IOS_XBR_SMOOTHING = "ios_xbr_smoothing"
    const val IOS_GAME_SMOOTHING = "ios_game_smoothing"
    const val IOS_COMPANION_EFFECTS = "ios_companion_effects"
    const val IOS_SCREEN_EFFECTS = "ios_screen_effects"
    const val IOS_TOUCH_XY = "ios_touch_xy"
    const val IOS_CHEATS = "ios_cheats"
    const val IOS_FIELD_ITEMS = "ios_field_items"
    const val IOS_CLASSIC_FLY = "ios_classic_fly"
    const val IOS_GB_FIELD_ACTIONS = "ios_gb_field_actions"
    const val IOS_GB_ENCOUNTERS = "ios_gb_encounters"
    const val IOS_GAMEPLAY_MODIFIERS = "ios_gameplay_modifiers"
    const val IOS_TRADE_EVOLUTION = "ios_trade_evolution"
    const val IOS_PARTY_STORAGE = "ios_party_storage"
    const val IOS_MOVE_SCREENS = "ios_move_screens"
    const val IOS_PARTY_SERVICES = "ios_party_services"
    const val IOS_EXPAND = "ios_expand"
    const val IOS_FLASH = "ios_flash"
    const val IOS_HEAL = "ios_heal"
    const val IOS_QUICK_MENU = "ios_quick_menu"
    /** SETTINGS rows iOS shows since they got a SharedSetting id (WILD PIN, LEVEL UP ALL, SPOILERS, HOME TAB,
     * CHALLENGE ICONS, the three POPUPS rows, TWEAKS, DISCORD): their shared ids had run out on iOS. */
    const val IOS_SHOWN_SETTINGS = "ios_shown_settings"
    /** SIDE BARS, drawn beside the game on iOS too. */
    const val IOS_SIDE_BARS = "ios_side_bars"
    /** CAMERA NOTCH on iPhone, whose game screen runs beside the notch now. */
    const val IOS_CAMERA_NOTCH = "ios_camera_notch"
    /** The QUICK MENU's SOFT RESET on iPhone and iPad. */
    const val IOS_QUICK_SOFT_RESET = "ios_quick_soft_reset"
    /** Shared registered-item transactions; BIKE / ROD also available on iOS. */
    const val REGISTERED_ITEMS = "registered_items"

    /** SETTINGS > HUD (companion.ui.FieldHud). */
    const val HUD = "hud"

    /** SETTINGS > BATTLE BUTTONS (companion.ui.BattleButtons). */
    const val BATTLE_BUTTONS = "battle_buttons"

    /** SETTINGS > GAME FONT: people's words in another font over the game's box. */
    const val DIALOGUE_FONT = "dialogue_font"
    /** SETTINGS > TEXT COLORS: that font in high contrast or the player's colours. */
    const val TEXT_COLORS = "text_colors"
    const val ACCESSIBILITY = "accessibility"
    /** SETTINGS > HIGH CONTRAST: the app itself black on white. */
    const val HIGH_CONTRAST = "high_contrast"
    /** SETTINGS > TEXT SHADOWS. */
    const val TEXT_SHADOWS = "text_shadows"
    /** SETTINGS > REDUCE MOTION. */
    const val REDUCE_MOTION = "reduce_motion"

    /** SETTINGS > READ ALOUD, its VOICE page, hotkeys and QUICK MENU tiles. */
    const val READ_ALOUD = "read_aloud"

    /** SETTINGS > HIDE BATTLE MENU: two screens, the game's own battle menus off its screen (pk_wide.c's menuHideBegin). */
    const val HIDE_BATTLE_MENU = "hide_battle_menu"

    /** HOTKEYS > RESTART GAME and CLOSE APP (Hotkeys.Action.badge). */
    const val GAME_HOTKEYS = "game_hotkeys"

    /** SETTINGS > COMPANION VIEW: the companion as a window over the game on one screen (SidePanel). */
    const val COMPANION_WINDOW = "companion_window"

    /** SETTINGS > HUD > PC: the game's PC from a button beside BAG. */
    const val HUD_PC = "hud_pc"

    /** SETTINGS > QUICK MENU and HOTKEYS > QUICK MENU (companion.ui.QuickMenu). */
    const val QUICK_MENU = "quick_menu"

    /** SETTINGS > HUD > REPEL STEPS: a REPEL's steps left, counting down beside the balls. */
    const val HUD_REPEL = "hud_repel"
    /** SETTINGS > HUD > MOVE ADVICE: the card over the game's forget-a-move screen (MoveLearningHudCard). */
    const val HUD_MOVE_ADVICE = "hud_move_advice"

    /** SETTINGS > SINGLE SCREEN: a two-screen device played on one, the companion over the game. */
    const val SINGLE_SCREEN = "single_screen"

    /** The MORE tab right of the gear (companion.ui.MoreScreen): its row is SETTINGS > TAB BAR. */
    const val MORE_TAB = "more_tab"

    /** The BOXES tab (companion.ui.BoxesScreen): the PC's boxes, retail FireRed first. Its rows are SETTINGS > TAB BAR's. */
    const val BOXES_TAB = "boxes_tab"
    /** The BAG's PC button on Crystal / Gold / Silver and Red / Blue / Yellow: the PC's items, WITHDRAW / DEPOSIT (GbPcItems.kt). */
    const val PC_ITEMS = "pc_items"

    /** PC fan games (PcGameActivity): a card per game under the library's TOOLS, the companion and the HUD over them. */
    const val PC_GAMES = "pc_games"

    /** MOVE on a box Pokémon's summary (BOXES): from one box to another, Gold / Silver / Crystal. */
    const val BOX_TO_BOX = "box_to_box"

    /** Crystal's TRAINER CARD (the CARD tab, Gen2TrainerCard): its row in SETTINGS > TAB BAR, while Crystal runs. */
    const val CRYSTAL_CARD = "crystal_card"

    /** Gold / Silver's TRAINER CARD (the CARD tab, Gen2TrainerCard): its row in SETTINGS > TAB BAR, while Gold or Silver runs. */
    const val GOLD_SILVER_CARD = "gold_silver_card"

    /** Red's, Blue's and Yellow's TRAINER CARD (the CARD tab, Gen1TrainerCard): its row in SETTINGS > TAB BAR, while one of them runs. */
    const val GEN1_CARD = "gen1_card"

    /** Diamond's and Pearl's DEX, MAP and GUIDE tabs: their rows in SETTINGS > TAB BAR, while one of the two runs. */
    const val DP_TABS = "dp_tabs"

    /** SETTINGS > TOUCH CONTROLS: layouts, size, opacity, extra buttons and EDIT LAYOUT (companion.ui.TouchControls). */
    const val TOUCH_CONTROLS = "touch_controls"

    /** SETTINGS > FOLD LAYOUT: a foldable half open puts the game on one side of its hinge, the companion on the other. */
    const val FOLD_LAYOUT = "fold_layout"
    /** SETTINGS > TABLETOP CONTROLS: a foldable half open like a laptop, the touch controls on the bottom half. */
    const val TABLETOP_CONTROLS = "tabletop_controls"

    /** TOUCH CONTROLS > LOOK / COLORS (and the MIRRORED / RAISED layouts): how the drawn buttons look. */
    const val TOUCH_STYLES = "touch_styles"

    /** TOUCH CONTROLS > SKINS: Delta skins (.deltaskin) in place of the drawn buttons (companion.DeltaSkin). */
    const val TOUCH_SKINS = "touch_skins"

    /** SETTINGS > COMPANION BUTTON: hide the edge button that opens the companion on one screen (SidePanel). */
    const val COMPANION_TAB = "companion_tab"

    /** SETTINGS > REUSABLE TMS: a TM stays in the bag after it teaches a move (companion.data.ReusableTms). */
    const val REUSABLE_TMS = "reusable_tms"
    /** The POKéMON CENTER anywhere: the QUICK MENU's HEAL and the summary's CENTER (companion.data.PokemonCenter). */
    const val POKEMON_CENTER = "pokemon_center"
    /** The POKéMON CENTER on the DS games (companion.data.DsCenter): HEAL and FORGET A MOVE; the other two have tags of their own. */
    const val DS_CENTER = "ds_center"
    /** The DS bag's TMs / HMs: USE teaches one (companion.data.DsTm). */
    const val DS_TMS = "ds_tms"
    /** The 3DS games' bag: USE, GIVE and the summary's TAKE (N3dsBag). */
    const val N3DS_ITEMS = "n3ds_items"
    /** The POKéMON CENTER in the 3DS games (N3dsParty). */
    const val N3DS_CENTER = "n3ds_center"
    /** QUICK HATCH in the 3DS games. */
    const val N3DS_HATCH = "n3ds_hatch"
    /** WILD ENCOUNTERS in the 3DS games (N3dsWild). */
    const val N3DS_WILD = "n3ds_wild"
    /** The DS games' POKéMON CENTER: RELEARN A MOVE picked on the companion (companion.data.DsCenter.relearn). */
    const val DS_RELEARN = "ds_relearn"
    /** The DS games' POKéMON CENTER: NICKNAME typed on the companion (companion.data.DsCenter.nickname). */
    const val DS_NICKNAME = "ds_nickname"
    /** SETTINGS > EXP SHARE: the whole party gains EXP from a win (companion.data.ExpShare). */
    const val EXP_SHARE = "exp_share"
    /** SETTINGS > LEVEL CAP: no Pokémon past the next boss's top level (companion.data.LevelCap). */
    const val LEVEL_CAP = "level_cap"
    const val REPEL_REFILL = "repel_refill"
    const val SHINY_ALERT = "shiny_alert"
    /** SETTINGS > UNCAUGHT ALERT: a wild foe the Pokédex hasn't caught is announced (companion.data.UncaughtAlert). */
    const val UNCAUGHT_ALERT = "uncaught_alert"
    const val LAST_BALL = "last_ball"
    /** SETTINGS > BATTLE COACH: the battle numbers on the BATTLE tab, apart from ONE-TAP MOVES (OneTapCoach.kt). */
    const val BATTLE_COACH = "battle_coach"
    /** SETTINGS > HINTS ON GAME: the moves' verdicts in the game's own move box (GameMoveHints.kt). */
    const val HINTS_ON_GAME = "hints_on_game"
    /** SETTINGS > ITEM POPUPS: the OBTAINED card (ItemToast.kt). */
    const val ITEM_POPUPS = "item_popups"
    const val POKEMON_PICTURES = "pokemon_pictures"
    const val BOSS_RETRY = "boss_retry"
    /** QUALITY OF LIFE > UNDO TURN (GameBattleUndo). */
    const val UNDO_TURN = "undo_turn"
    const val LOW_HP_BEEP = "low_hp_beep"
    const val FIELD_POISON = "field_poison"
    const val ALWAYS_CATCH = "always_catch"
    const val EASY_FISHING = "easy_fishing"
    const val MIRAGE_ISLAND = "mirage_island"
    const val RUNNING_SHOES = "running_shoes"
    const val SETTINGS_LOOK = "settings_look"
    /** SETTINGS > NO HMS NEEDED: the field moves without a Pokémon that knows them (companion.data.HmFree). */
    const val HM_FREE = "hm_free"
    /** SETTINGS > TRADE EVOLUTIONS: a trade evolution from the Pokémon's summary (companion.data.TradeEvolution). */
    const val TRADE_EVOLUTIONS = "trade_evolutions"
    /** SETTINGS > WILD PIN: a PIN on GUIDE > HERE's and the HUD's grass rows picks the next wild one (companion.data.WildPin). */
    const val WILD_PIN = "wild_pin"
    const val WILD_PIN_KEEP = "wild_pin_keep"
    /** SETTINGS > QUICK HATCH: an Egg hatches on the next step, from its summary (companion.data.QuickHatch). */
    const val QUICK_HATCH = "quick_hatch"
    /** QUICK HATCH on Gold, Silver and Crystal (GbField's hatchSoon: the Egg's cycles and wStepCount). */
    const val QUICK_HATCH_GEN2 = "quick_hatch_gen2"
    /** The bag's GIVE (and the summary's TAKE) on Gold, Silver and Crystal (Gen2ItemCalls.give). */
    const val GIVE_GEN2 = "give_gen2"
    /** SETTINGS > QUALITY OF LIFE > LEVEL UP ALL: the party and PC brought up to one level (companion.data.LevelUpAll). */
    const val LEVEL_UP_ALL = "level_up_all"

    /** SETTINGS > SHINY ODDS: a wild foe shiny at the odds picked (companion.data.ShinyOdds). */
    const val SHINY_ODDS = "shiny_odds"
    /** SHINY ODDS counting starters and gifts too, in the retail GBA games (ShinyOdds.GiftWatch). */
    const val SHINY_ODDS_GIFTS = "shiny_odds_gifts"
    /** SHINY ODDS' longer list, down to 1 in 1 (CompanionSettingsScreen). */
    const val MORE_SHINY_ODDS = "more_shiny_odds"

    /** SETTINGS > SHADERS > UNLIT SCREEN: the GBA's screen with no light of its own (ScreenShaders.UNLIT). */
    const val UNLIT_SCREEN = "unlit_screen"

    /** SETTINGS > DISPLAY OPTIONS > LIGHT COMPANION: a lighter companion for slow devices (LightCompanion). */
    const val LIGHT_COMPANION = "light_companion"

    /** GAME BUTTONS > TO COMPANION (X by default): on the field of a two-screen device it takes the buttons to the
     * companion, like a DS game's menu. */
    const val X_COMPANION = "x_companion"

    /** GAME BUTTONS > START 2 / SELECT 2: the GBA / Game Boy games' spare buttons, apart from the DS games' X / Y. */
    const val GBA_BUTTONS = "gba_buttons"
    /** GAME BUTTONS' UP / DOWN / LEFT / RIGHT: more keys for the D-pad (a controller whose D-pad sends letters). */
    const val DPAD_KEYS = "dpad_keys"
    /** SETTINGS > CHALLENGE ICONS: RetroAchievements' corner icons on or off. */
    const val RA_ICONS = "ra_icons"
    /** ACHIEVEMENT POPUPS / PROGRESS POPUPS: RetroAchievements' popups (and the unlock fanfare) on or off. */
    const val RA_POPUPS = "ra_popups"
    /** RAOfflineProxy (companion SETTINGS > ACHIEVEMENTS, Settings > RetroAchievements): achievements offline through its proxy. */
    const val RA_PROXY = "ra_proxy"
    /** SETTINGS > DS TOUCH SCREEN: a DS game's touch screen stretched over the second display. */
    const val DS_TOUCH_FILL = "ds_touch_fill"
    /** SETTINGS > DS TOUCH SCREEN's TOP / MIDDLE / BOTTOM (DsTouchPlace, 1.7.2). */
    const val DS_TOUCH_PLACE = "ds_touch_place"
    /** SETTINGS > ROTATION on one screen (GameRotation, 1.7.2). */
    const val GAME_ROTATION = "game_rotation"
    /** HUD > SHOW > HEAL (1.7.2). */
    const val HUD_HEAL = "hud_heal"
    /** COMPANION > GUIDE HINTS (1.7.2). */
    const val GUIDE_HINTS = "guide_hints"

    /** SETTINGS > PLAYER LOOK: play as another game's hero (companion.data.PlayerLook). */
    const val PLAYER_LOOK = "player_look"

    /** SETTINGS > RIVAL LOOK: the rival dressed up along with the player (companion.data.PlayerLook.build's rival). */
    const val RIVAL_LOOK = "rival_look"

    /** SETTINGS > TEXT LOOK: another game's dialogue box and font (companion.data.TextLook). */
    const val TEXT_LOOK = "text_look"

    /** SETTINGS > DAY AND NIGHT: the overworld tinted by the device's clock (companion.data.DayNight). */
    const val DAY_NIGHT = "day_night"

    /** SETTINGS > FOLLOWER: the party's lead walks behind the player (pk_wide.c's follower). */
    const val FOLLOWER = "follower"
    /** FOLLOWER on Crystal (pk_gb_follow.c: the lead's party icon drawn behind the player). */
    const val FOLLOWER_CRYSTAL = "follower_crystal"
    /** FOLLOWER on Gold and Silver (the same, with their own party icons). */
    const val FOLLOWER_GOLD_SILVER = "follower_gold_silver"
    /** FOLLOWER on Red and Blue (the same, their party icons in the Super Game Boy's colours). */
    const val FOLLOWER_RED_BLUE = "follower_red_blue"

    /** HOTKEYS > COMPANION: opens the companion over the game on one screen (Hotkeys.Action.COMPANION). */
    const val COMPANION_HOTKEY = "companion_hotkey"

    /** SETTINGS > NUZLOCKE: the NUZLOCKE tab, a run's encounters and fainted Pokémon (companion.Nuzlocke). */
    const val NUZLOCKE = "nuzlocke"

    /** SETTINGS > DS RESOLUTION: a DS game's 3D drawn at 2x to 8x on the GPU (nds/pk_nds_gl.h). */
    const val DS_RESOLUTION = "ds_resolution"
    /** SETTINGS > 3DS RESOLUTION: a 3DS game drawn at 1x to 5x the console's own (Azahar's resolution factor). */
    const val N3DS_RESOLUTION = "n3ds_resolution"
    const val DS_CPU_BOOST = "ds_cpu_boost"
    /** SETTINGS > DS 60 FPS: the DS games' 30 fps 3D with in-between scenes (nds/pk_nds_smooth.cpp). */
    const val DS_SMOOTH = "ds_smooth"

    /** SETTINGS > BATTLE ZOOM: a battle's 3D further back, its boxes kept (DS Gen 5 on melonDS and DSperate, 3DS games). */
    const val BATTLE_ZOOM = "battle_zoom"

    /** SETTINGS > ASPECT's EXPAND on a 3DS game: the top screen widened to the screen (video_core/pk_wide.h). */
    const val N3DS_EXPAND = "n3ds_expand"

    /** SETTINGS > DS CORE: DSperate, a second DS emulator for weak devices (companion.DsCore). */
    const val DS_CORE = "ds_core"
    /** SETTINGS > DS CORE's BANANADS: BananaOS's DS emulator as a third core (companion.DsCore). */
    const val DS_CORE_BANANADS = "ds_core_bananads"
    /** 3DS CORE: Azahar RF, a second 3DS core for Adreno GPUs (1.7.2). */
    const val N3DS_CORE_RF = "n3ds_core_rf"

    /** Settings > APP > BETA UPDATES: the in-app updater offers betas and release candidates too (AppUpdater). */
    const val BETA_UPDATES = "beta_updates"

    /** SETTINGS > APP > TIPS: a card now and then about a feature the player hasn't found (FeatureTips). */
    const val TIPS = "tips"

    /** Settings > FOLDERS > ROMS FOLDERS and the library's + menu: several ROMs folders linked at once (RomFolder). */
    const val ROMS_FOLDERS = "roms_folders"

    /** Settings > FOLDERS > SAVE BACKUPS: turn the start's save backups off, keep more or fewer, one folder for all. */
    const val SAVE_BACKUPS = "save_backups"
    const val BACKUPS_WHILE_PLAYING = "backups_while_playing"

    /** A game's menu > RESTORE BACKUP: backups named by the player, kept until they delete them (NamedBackups). */
    const val NAMED_BACKUPS = "named_backups"
    /** The DEX's AREA > ALL MY GAMES. */
    const val DEX_ALL_GAMES = "dex_all_games"
    /** SETTINGS > WEB COMPANION: the companion in a browser on the same network. */
    const val WEB_COMPANION = "web_companion"
    const val AUTO_STATE = "auto_state"
    const val OTHER_VERSION = "other_version"
    const val BUILT_IN_CHEATS = "built_in_cheats"

    /** SETTINGS > DISCORD: PokeDaisy's Discord server, for help, bug reports, ideas and chat (companion.Discord). */
    const val DISCORD = "discord"

    /** SETTINGS > SOUND: GAME VOLUME, MUTE GAME and HOTKEYS > MUTE (GameVolume). */
    const val GAME_VOLUME = "game_volume"

    /** SETTINGS > SOUND > AUDIO EFFECTS: the device's audio effects on the game's sound (AudioEffects). */
    const val AUDIO_EFFECTS = "audio_effects"
    /** SPEED OPTIONS > FF SOUNDS: a Game Boy game's sound effects over STEADY's song. */
    const val FF_SOUNDS = "ff_sounds"

    /** Settings > LIBRARY > PATCH A ROM and the library's + menu: a .bps patch applied to a ROM the library has (RomPatchFlow). */
    const val ROM_PATCH = "rom_patch"
    /** TOOLS > RANDOMIZE: a shuffled new game made from one of the player's own carts (RomRandomizeFlow). */
    const val RANDOMIZER = "randomizer"
    /** Settings > TOOLS > LINK PLAY (and a GBA game's library menu): two to four GBA games on one link cable (LinkActivity). */
    const val LINK_PLAY = "link_play"
    /** TOOLS > SAVE EDITOR / TRADE SAVES and a game's library menu > SAVE EDITOR: the save editor, out from behind its flag. */
    const val SAVE_TRADE = "save_trade"
    /** The save editor's second round (2026-11-15): a Pokémon's page (nature, ability, IVs / EVs, level, shiny...), the party
     * in the editor and in trades, box tools, TRAINER's Pokédex and event tickets. On the same TOOLS cards. */
    const val SAVE_EDITOR_PLUS = "save_editor_plus"
    /** GAME BUTTONS' and HOTKEYS' RESET TO DEFAULTS (GitHub discussion #923). */
    const val RESET_CONTROLS = "reset_controls"
    /** TOOLS > PAL PARK: six Pokémon from a GBA game's PC into HeartGold / SoulSilver / Platinum (save.PalPark). */
    const val PAL_PARK = "pal_park"
    /** The save editor's TRAINER > MISSING: what a Pokédex lacks and which other save can send one (save.MissingDex). */
    const val SAVE_MISSING = "save_missing"
    /** TRADE SAVES' TRADE AND BACK, and MISSING's trade evolutions. */
    const val TRADE_BACK = "trade_back"
    /** TOOLS > VAULT: Pokémon kept outside every game (save.VaultBook). */
    const val VAULT = "vault"
    /** TOOLS > COLLECTION: every save's Pokémon in one list (save.SaveCollection). */
    const val SAVE_COLLECTION = "save_collection"
    /** TOOLS > POKé TRANSFER: six Pokémon from HeartGold / SoulSilver / Platinum into Black / White and their sequels (save.PokeTransfer). */
    const val POKE_TRANSFER = "poke_transfer"
    /** The SAVE EDITOR on Black / White and their sequels' saves (save.Gen5SaveEditor): every page, MISSING through Poké Transfer, and their trades with each other (save.Gen5Trade). */
    const val SAVE_EDITOR_GEN5 = "save_editor_gen5"
    /** The SAVE EDITOR on Diamond / Pearl's saves (save.Gen4Layout.DP): every page, their trades with the other DS games, Pal Park and Poké Transfer. */
    const val SAVE_EDITOR_DP = "save_editor_dp"
    /** The SAVE EDITOR on the Game Boy games' saves, Red to Crystal (save.GbSaves): every page, MISSING, COLLECTION, and their trades with each other, the Time Capsule's too. */
    const val SAVE_EDITOR_GB = "save_editor_gb"
    /** The save tools on the 3DS games' saves (save.Gen6SaveEditor): X, Y, Omega Ruby and Alpha Sapphire edited and traded, Sun to Ultra Moon looked at. */
    const val SAVE_EDITOR_3DS = "save_editor_3ds"
    /** The SAVE EDITOR's WONDER CARDS on a DS save (save.GiftAlbum): a card file of the player's own added to it. */
    const val GIFT_CARDS = "gift_cards"
    /** MORE on a Pokémon's page in the SAVE EDITOR (save.SetText, save.MonCheck): copied out as Showdown text, a set pasted in, and CHECK. */
    const val SET_TEXT = "set_text"
    /** The SAVE EDITOR's JOURNEY page (save.SaveJourney). */
    const val SAVE_JOURNEY = "save_journey"
    /** JOURNEY's ITEMS: what was picked up on the way, with PUT BACK (save.SaveJourney.pickups). */
    const val SAVE_PICKUPS = "save_pickups"
    /** JOURNEY's MEMORY LINK in a Black 2 / White 2 save (save.SaveMemoryLink). */
    const val MEMORY_LINK = "memory_link"
    /** The NUZLOCKE tab's COPY AS TEXT (data.NuzlockeReport). */
    const val NUZLOCKE_REPORT = "nuzlocke_report"
    /** The DEX's MOVES: the MOVE TUTORS and EGG MOVES lists (data.EggMoves). */
    const val DEX_EGG_MOVES = "dex_egg_moves"
    /** TOOLS > LOOK AT A SAVE: a Brilliant Diamond / Shining Pearl save, only shown (save.Gen8SaveViewer). */
    const val SAVE_VIEW = "save_view"
    /** The QUICK MENU's TURBO A tile: holding A mashes it until it's tapped again (GbaInput.turboLatch). */
    const val QUICK_TURBO = "quick_turbo"
    /** FOLDERS > LOOK FOR NEW GAMES: the scan each time the library opens, off if you like (Prefs.findNewGames). */
    const val FIND_NEW_GAMES = "find_new_games"
    /** HUD > FADE WHILE WALKING (companion.ui.HudFade). */
    const val HUD_FADE = "hud_fade"
    /** The QUICK MENU's HUD tile: the HUD shown or hidden. */
    const val QUICK_HUD = "quick_hud"
    /** The QUICK MENU's SOFT RESET tile (the SOFT RESET hotkey's, asked first): a touch or Steam Deck player's way. */
    const val QUICK_SOFT_RESET = "quick_soft_reset"
    /** SAVE GAME on the QUICK MENU and HOME: the game's own save. */
    const val QUICK_SAVE_GAME = "quick_save_game"
    /** The Game Boy games' POKéMON CENTER (HEAL THE PARTY, FORGET A MOVE: companion.data.GbCenter) on the summary and the
     * QUICK MENU's HEAL. */
    const val GB_CENTER = "gb_center"
    /** The Game Boy games' QUICK MENU REPEL / BIKE / ROD and AUTO REFILL, through their bag USE. */
    const val GB_QUICK_ITEMS = "gb_quick_items"
    /** SHINY HUNT's OPTIONS > STEP: + and - count 2 to 6 at a time. */
    const val HUNT_STEP = "hunt_step"

    /** SETTINGS > DS LAYOUT: a DS game's two screens on one (companion.DsLayout), its touch screen floating in over the
     * game when wanted; the TOUCH SCREEN hotkey and the HUD's TOUCH button open it by hand. */
    const val DS_LAYOUT = "ds_layout"

    /** CHEATS in a 3DS game: Action Replay / Gateway codes on Azahar's engine (cheats.N3dsCheats). */
    const val N3DS_CHEATS = "n3ds_cheats"

    /** DS > TOUCH SCREEN BORDER: the frame round a floating touch screen, off if you like (Prefs.dsBorder). */
    const val DS_BORDER = "ds_border"

    /** SETTINGS > BATTLE FOCUS (Prefs.battleFocus). */
    const val BATTLE_FOCUS = "battle_focus"

    /** SETTINGS > THEME on both screens: themes colour the app and the companion, limited-time ones by date (ui.theme.ThemeSpec). */
    const val THEMES = "themes"

    /**
     * SETTINGS > CO-OP > PAIR: play Emerald with a friend (companion.coop). Kept OUT of [ALL] while the co-op feature flag
     * is off (FeatureFlags.coop): it joins [ALL] when the flag goes. Until then [isNew] is true only before [init]
     * (previews), so a flagged-on build shows no tag - a tag that never expires would be wrong too.
     */
    const val COOP = "coop"

    /**
     * Settings > CLOUD SYNC: every game's save in the cloud (invite only), settings sent to another device, friends and
     * trades on the web.
     */
    const val CLOUD_SYNC = "cloud_sync"

    /** Every feature that gets the tag. */
    /** SETTINGS > BATTLE INFO: off, only the battle buttons. */
    const val BATTLE_INFO = "battle_info"
    /** SETTINGS > BATTLE VIEW: the BATTLE tab opens on INFO. */
    const val BATTLE_VIEW = "battle_view"
    /** Settings > GAME NAMES: the library by file name. */
    const val GAME_NAMES = "game_names"
    /** Settings > GAME PATHS: the file's name under a game's, only where two names match. */
    const val GAME_PATHS = "game_paths"
    /** Companion SETTINGS > SETTINGS FOR: a game's own settings (GameSettings.kt). */
    const val GAME_SETTINGS = "game_settings"
    /** Settings > SETTINGS FILE (and setup's first step): every setting exported to a file and imported back. */
    const val SETTINGS_FILE = "settings_file"
    const val SHINY_HUNT = "shiny_hunt"
    /** The MISSIONS tab: a game's own mission log (Unbound's), docs/plans/missions-tab.md. */
    const val MISSIONS_TAB = "missions_tab"
    const val SPOILER_FREE = "spoiler_free"
    /** Settings > FOLDERS > SAVE STATES: a folder of the player's own, the states listed by game with their pictures. */
    const val STATES_FOLDER = "states_folder"
    /** Settings > FOLDERS > 3DS DATA: the 3DS games' folder (saves, SD card) where the player picks, Azahar's own included. */
    const val N3DS_FOLDER = "n3ds_folder"
    /** Settings > SUPPORTED ONLY: the library without the games the companion can't read. */
    const val SUPPORTED_ONLY = "supported_only"
    /** Settings > LIBRARY > GAME KITS (docs/plans/game-kits.md; FeatureFlags.gameKits). */
    const val GAME_KITS = "game_kits"
    /** GAME KITS' OFFICIAL KITS list with GET (TOOLS > GAME KITS, Settings > LIBRARY > GAME KITS) and a game's INFO offering its kit. */
    const val KIT_DOWNLOADS = "kit_downloads"
    /** SETTINGS > INSTANT TEXT: a text box's words at once (companion.data.InstantText). */
    const val INSTANT_TEXT = "instant_text"
    /** SETTINGS > LOOK AROUND: EXPAND's right stick switched off. */
    const val LOOK_AROUND = "look_around"
    /** SETTINGS > EXPAND MENUS: menu screens wide again (off: plain bars beside them, the default since 1.7.0). */
    const val EXPAND_MENUS = "expand_menus"
    /** SETTINGS > AUTO ZOOM: one row per kind of screen (text, menus, battles, other), each 1x / KEEP ZOOM / NO EXPAND. */
    const val AUTO_ZOOM_SCREENS = "auto_zoom_screens"
    /** SETTINGS > BATTLE STYLE: the Gen 5 battle buttons (companion.ui.BattleControlsGen5). */
    const val BATTLE_STYLE = "battle_style"
    /** QUICK MENU > FLASH: the field move from the quick menu (companion.data.Flash); the QUICK MENU row carries it too. */
    const val QUICK_FLASH = "quick_flash"
    /** QUICK MENU > TOUCH SCREEN: a DS / 3DS game's touch screen in by hand on one screen (a phone has no L2). */
    const val QUICK_TOUCH = "quick_touch"
    /** SETTINGS > FONT on both screens: the pixel font or a smooth one (ui.theme.AppFont). */
    const val APP_FONT = "app_font"
    /** SETTINGS > FONT's PIXEL SMALL, the new default (the FONT row carries it now). */
    const val PIXEL_SMALL = "pixel_small"
    /** SETTINGS > FONT SIZE (SMALL / MEDIUM / LARGE). */
    const val FONT_SIZE = "font_size"
    /** FONT SIZE > MORE SIZES: any size on a slider. */
    const val MORE_FONT_SIZES = "more_font_sizes"
    /** SETTINGS > MY LOOK: the player's own themes, fonts and background pictures (ui.theme.CustomLook). */
    const val MY_LOOK = "my_look"
    /** MY LOOK > CREATE A THEME: themes made in the app, exported and shared as a file (ui.theme.ThemeFiles). */
    const val THEME_EDITOR = "theme_editor"
    /** MY LOOK's moving pictures (GIF / WebP) behind the app and the companion. */
    const val MOVING_BACKGROUNDS = "moving_backgrounds"
    /** SIDE BARS: black or the player's pictures beside a game that doesn't fill the screen. */
    const val SIDE_BARS = "side_bars"
    /** The companion's HOME tab and SETTINGS > HOME TAB (docs/plans/companion-home.md). */
    const val HOME_TAB = "home_tab"

    /** HOME's EDIT button and its shortcuts that run a QUICK MENU action. */
    const val HOME_ACTIONS = "home_actions"
    /** TAB BAR's tabs and HOME TAB's shortcuts move by a handle (the shortcuts by MOVE UP / DOWN too). */
    const val REORDER_TABS = "reorder_tabs"
    /** TAB BAR > SHOW AS ICONS + NAMES: each tab's icon with its name beside it. */
    const val TAB_ICONS_NAMED = "tab_icons_named"
    /** HUD > LAYOUT > WINGS: the game a size smaller, the party, the map and a battle's matchup in the room round it. */
    const val HUD_WINGS = "hud_wings"
    /** SETTINGS > MAP OPENS ON (AreaMapChoice.mode): AREA map, region map or each place's own default. */
    const val MAP_OPENS_ON = "map_opens_on"
    /** SETTINGS > MAP ITEMS (AreaMapChoice.items): item balls and hidden items on the AREA map and the minimap, off by default. */
    const val MAP_ITEMS = "map_items"
    /** The AREA map in the DS games (DsAreaMap): on MAP OPENS ON's and MAP ITEMS' rows, while one of them runs. */
    const val DS_AREA_MAP = "ds_area_map"
    /** TAB BAR > SHOW AS: the companion's tabs as icons. */
    const val TAB_ICONS = "tab_icons"
    /** TAB BAR > POSITION / SIZE and the library's MENU BAR / MENU BAR SIZE. */
    const val TAB_BAR_PLACE = "tab_bar_place"
    /** EDIT THEME > TEXT COLOR / SECOND COLOR. */
    const val THEME_COLORS = "theme_colors"
    /** HUD > LAYOUT's MY LAYOUT: the HUD's parts placed by hand (EDIT LAYOUT), several layouts kept. */
    const val HUD_EDITOR = "hud_editor"
    /** HUD > EDIT LAYOUT: a part can go off the game's picture, into the black bars. */
    const val HUD_BARS = "hud_bars"
    /** TOUCH CONTROLS > LAYOUT: several custom layouts kept. */
    const val TOUCH_LAYOUTS = "touch_layouts"
    /** The library's new views: CARTRIDGES, CAROUSEL, SPOTLIGHT. */
    const val LIBRARY_VIEWS = "library_views"
    /** Settings > LOOK > CUSTOMIZE: the look's settings step by step, with a preview companion (docs/plans/customize-wizard.md). */
    const val CUSTOMIZE = "customize"
    /** SCREEN > VIEW: RETRO / MODERN (AppView). */
    const val APP_VIEW = "app_view"
    /** FREE FLIGHT: TAKE OFF / LAND (the QUICK MENU's tile and its row, the MAP tab, the FREE FLIGHT hotkey). */
    const val FREE_FLIGHT = "free_flight"
    /** SETTINGS > FLY STYLE: SCENIC flies over the field to the town. */
    const val SCENIC_FLY = "scenic_fly"

    /** MAKEOVER > RIDE ON: a motorcycle or a scooter in place of the bike (companion.data.RideOn). */
    const val RIDE_ON = "ride_on"

    /** SETTINGS > FLIGHT AREA: flying only over the maps the player has seen (companion.data.FlightArea). */
    const val FLIGHT_AREA = "flight_area"
    /** MAKEOVER > FLY ON: a balloon, a helicopter or a zeppelin in place of the bird. */
    const val FLY_ON = "fly_on"
    /** SETTINGS > ZOOM: EXPAND's zoom picked from a list, without a right stick. */
    const val ZOOM_SETTING = "zoom_setting"
    /** TOUCH CONTROLS > VIBRATION as a switch with its STRENGTH under it (TouchHaptics). */
    const val TOUCH_VIBRATION = "touch_vibration"
    /** TOUCH CONTROLS > 3DS GAMES: the circle pad on the touch controls (STICK / D-PAD / BOTH). */
    const val TOUCH_STICK = "touch_stick"
    /** TOUCH CONTROLS' ZOOM / REWIND extras and X AND Y for GBA / Game Boy games. */
    const val TOUCH_MORE_BUTTONS = "touch_more_buttons"
    /** GAME LOOK: the companion and the HUD in each game's own look (CompanionSkins), and HUD > LOOK GAME. */
    const val GAME_LOOK = "game_look"

    /** CLOUD SYNC > COVERS: each game's library cover beside its save on the website (cloud/CloudCovers.kt). */
    const val CLOUD_COVERS = "cloud_covers"
    /** CLOUD SYNC > LIVE VIEW: the game as it stands goes up while it's played, for the website's LIVE tab (cloud/CloudLive.kt). */
    const val CLOUD_LIVE_VIEW = "cloud_live_view"
    /** SETTINGS > SEND A BUG REPORT: the app's log, the device and the settings to us, for a code (docs/plans/bug-reports.md). */
    const val BUG_REPORTS = "bug_reports"
    /** SETTINGS > DETAILED LOG: the log of a bug report with what led up to it ([DetailedLog]). */
    const val DETAILED_LOG = "detailed_log"
    /** Library menu > EXPORT SAVE (and iOS TOOLS > EXPORT SAVE): copy a game's battery save out to Files / storage. */
    const val EXPORT_SAVE = "export_save"

    /** Library menu of Diamond to SoulSilver > GBA SLOT: a GBA game in the DS's Slot 2 (companion.data.save.GbaSlot). */
    const val GBA_SLOT = "gba_slot"

    /** GAMEPLAY > GAME CLOCK / SEASON: the game's clock moved to a time of day and a season (companion.data.GameClock). */
    const val GAME_CLOCK = "game_clock"
    /** GAMEPLAY > SET CLOCK: Gold / Silver / Crystal's day and time from the device (companion.data.Gen2Clock). */
    const val SET_CLOCK = "set_clock"
    /** The QUICK MENU's and HOME's CLOCK: the game's weekday and time picked from a list. */
    const val QUICK_CLOCK = "quick_clock"

    /** A Pokémon's summary: its DEX button (the entry, as a tap on it in the party column opens it). */
    const val SUMMARY_DEX = "summary_dex"
    /** DISPLAY OPTIONS > CAMERA NOTCH: the game kept clear of a phone's front camera. */
    const val CAMERA_NOTCH = "camera_notch"
    /** SETTINGS > SPEED ON SCREEN: the game's speed in its corner while it isn't 1x. */
    const val SPEED_ON_SCREEN = "speed_on_screen"
    /** HOTKEYS > EXPAND: flips ASPECT between EXPAND and ORIGINAL in a game. */
    const val EXPAND_HOTKEY = "expand_hotkey"
    /** HOTKEYS > THROW BALL: LAST BALL's throw on a key (and its button in BATTLE BUTTONS). */
    const val THROW_BALL = "throw_ball"
    /** The TYPES tab: the game's type chart, for one type or two. */
    const val TYPES_TAB = "types_tab"
    /** SOUND > TEXT CLICK: no click as a dialogue turns its page (companion.data.TextClick). */
    const val TEXT_CLICK = "text_click"
    /** GAMEPLAY > SKIP NICKNAMES: the game doesn't ask for a nickname (companion.data.SkipNicknames). */
    const val SKIP_NICKNAMES = "skip_nicknames"

    /** The iPad game loop now supports fast-forward and per-game speed. */
    const val IPAD_PLAYBACK = "ipad_playback"

    const val IPAD_STATES = "ipad_states"
    const val IPAD_RESUME = "ipad_resume"
    const val IPAD_TOUCH = "ipad_touch"
    const val IPAD_APP_UI = "ipad_app_ui"
    const val IOS_GAME_PICKER = "ios_game_picker"
    const val IOS_FIELD_OPTIONS = "ios_field_options"
    const val IOS_GAME_OPTIONS = "ios_game_options"
    const val IOS_SCENE_SPEEDS = "ios_scene_speeds"
    const val IOS_GAME_SCREEN = "ios_game_screen"

    /** BATTLE HINTS' numbers: hits to faint the foe, who moves first and the BEST move, in INFO and BATTLE BUTTONS' move list. */
    const val BATTLE_NUMBERS = "battle_numbers"

    val ALL = listOf(
        UNCAUGHT_ALERT,
        GB_CENTER,
        GB_QUICK_ITEMS,
        IOS_BATTLE_BUTTONS,
        IOS_FIELD_HUD,
        IOS_SETUP_BUTTONS,
        IOS_GAME_BINDINGS,
        IOS_GAME_HOTKEYS,
        IOS_REWIND, DP_TABS, DS_AREA_MAP, GBA_SLOT,
        IOS_TOUCH_XY,
        IOS_TOUCH_SKINS,
        IOS_SCREEN_BORDERS,
        IOS_OVERLAY_IMPORTS,
        IOS_STATUS_BAR,
        IOS_PERFORMANCE,
        IOS_TIPS,
        IOS_FF_AUDIO,
        IOS_STEADY_MUSIC,
        IOS_CLICK_SOUND,
        IOS_SAVE_EDITOR,
        IOS_SAVE_TRADE,
        IOS_SAVE_COLLECTION,
        IOS_DS_LAYOUT,
        IOS_DS_CPU_BOOST,
        IOS_BATTLE_ZOOM,
        IOS_DS_SAVE_TOOLS,
        IOS_PAL_PARK,
        IOS_POKE_TRANSFER,
        IOS_COOP,
        IOS_CRASH_REPORTS,
        IOS_UPDATES,
        IOS_SCREEN_EFFECTS, IOS_COMPANION_EFFECTS, IOS_GAME_SMOOTHING, IOS_XBR_SMOOTHING, IOS_SCALEFX_SMOOTHING, IOS_DAY_NIGHT, IOS_SHINY_ODDS, IOS_FLIGHT, IOS_FOLLOWER, IOS_PLAYER_LOOK, IOS_RIVAL_LOOK, IOS_TEXT_LOOK, IOS_RIDE_ON, IOS_POKEMON_COSTUMES, IOS_AUTO_REFILL, IOS_SHINY_ALERT, IOS_LAST_BALL, IOS_BOSS_RETRY, IOS_UNDO_TURN, IOS_LOW_HP_BEEP, IOS_FIELD_POISON, IOS_NUZLOCKE,
        IOS_CHEATS,
        IOS_FIELD_ITEMS,
        IOS_CLASSIC_FLY,
        IOS_GB_FIELD_ACTIONS,
        IOS_GB_ENCOUNTERS,
        IOS_HEAL,
        IOS_FLASH,
        IOS_EXPAND,
        IOS_PARTY_SERVICES,
        IOS_MOVE_SCREENS,
        IOS_PARTY_STORAGE,
        IOS_TRADE_EVOLUTION,
        IOS_GAMEPLAY_MODIFIERS,
        IOS_QUICK_MENU,
        IOS_SHOWN_SETTINGS, IOS_SIDE_BARS, IOS_CAMERA_NOTCH,
        IOS_QUICK_SOFT_RESET,
        REGISTERED_ITEMS,
        IOS_FIELD_OPTIONS,
        IOS_GAME_OPTIONS,
        IOS_SCENE_SPEEDS,
        IOS_GAME_SCREEN,
        IOS_GAME_PICKER,
        IPAD_APP_UI,
        IPAD_TOUCH,
        IPAD_RESUME,
        IPAD_STATES,
        IPAD_PLAYBACK,
        HUD, BATTLE_BUTTONS, GAME_HOTKEYS, COMPANION_WINDOW, HUD_PC, QUICK_MENU, HUD_REPEL, SINGLE_SCREEN, MORE_TAB, TOUCH_CONTROLS,
        COMPANION_TAB, REUSABLE_TMS, SHINY_ODDS, UNLIT_SCREEN, LIGHT_COMPANION, X_COMPANION, PLAYER_LOOK, RIVAL_LOOK, TEXT_LOOK, DAY_NIGHT,
        FOLLOWER, COMPANION_HOTKEY, NUZLOCKE, GBA_BUTTONS, DS_RESOLUTION, N3DS_RESOLUTION, TIPS, ROMS_FOLDERS, SAVE_BACKUPS, BACKUPS_WHILE_PLAYING, NAMED_BACKUPS, DEX_ALL_GAMES, WEB_COMPANION, AUTO_STATE, OTHER_VERSION, BUILT_IN_CHEATS, DISCORD, BOXES_TAB, BOX_TO_BOX,
        GAME_VOLUME, ROM_PATCH, TRADE_EVOLUTIONS, LEVEL_UP_ALL, DS_LAYOUT, DS_CPU_BOOST, DS_SMOOTH, BATTLE_ZOOM, N3DS_EXPAND, LINK_PLAY, BATTLE_FOCUS, THEMES, SAVE_TRADE, SAVE_EDITOR_PLUS, RESET_CONTROLS, FOLD_LAYOUT, TABLETOP_CONTROLS, TOUCH_STYLES, TOUCH_SKINS,
        AUDIO_EFFECTS, FF_SOUNDS, BATTLE_INFO, BATTLE_VIEW, GAME_NAMES, GAME_PATHS, SUPPORTED_ONLY, GAME_KITS, KIT_DOWNLOADS, LOOK_AROUND, INSTANT_TEXT, BATTLE_STYLE,
        QUICK_FLASH, ZOOM_SETTING, TOUCH_VIBRATION, TOUCH_MORE_BUTTONS, FREE_FLIGHT, SCENIC_FLY, FLIGHT_AREA, FLY_ON, RIDE_ON,
        DPAD_KEYS, RA_ICONS, DS_TOUCH_FILL, DS_TOUCH_PLACE, GAME_ROTATION, HUD_HEAL, GUIDE_HINTS, N3DS_CORE_RF, DS_CORE, DS_CORE_BANANADS, RA_POPUPS, HIDE_BATTLE_MENU, HM_FREE, POKEMON_CENTER, DS_CENTER, DS_TMS, DS_RELEARN, DS_NICKNAME, EXP_SHARE, LEVEL_CAP, REPEL_REFILL, SHINY_ALERT, LAST_BALL, ITEM_POPUPS, HUD_MOVE_ADVICE, BOSS_RETRY, UNDO_TURN, LOW_HP_BEEP, FIELD_POISON, ALWAYS_CATCH, EASY_FISHING, MIRAGE_ISLAND, RUNNING_SHOES, SETTINGS_LOOK,
        QUICK_TOUCH, APP_FONT, PIXEL_SMALL, FONT_SIZE, APP_VIEW, PAL_PARK, SAVE_MISSING, TRADE_BACK, SAVE_COLLECTION, POKE_TRANSFER, SAVE_EDITOR_GEN5, SAVE_EDITOR_DP, SAVE_EDITOR_GB, SAVE_EDITOR_3DS, GIFT_CARDS, SET_TEXT, SAVE_JOURNEY, MEMORY_LINK, SAVE_VIEW, QUICK_TURBO, CRYSTAL_CARD, GOLD_SILVER_CARD, GEN1_CARD,
        GAME_LOOK, POKEMON_PICTURES, BETA_UPDATES, FOLLOWER_CRYSTAL, MORE_FONT_SIZES, MY_LOOK,
        THEME_EDITOR, CUSTOMIZE, MOVING_BACKGROUNDS, SIDE_BARS, TAB_ICONS, HUD_EDITOR, TOUCH_LAYOUTS, LIBRARY_VIEWS,
        TAB_BAR_PLACE, THEME_COLORS, SETTINGS_FILE, STATES_FOLDER, GAME_SETTINGS, SHINY_HUNT, SPOILER_FREE,
        WILD_PIN, WILD_PIN_KEEP, QUICK_HATCH, QUICK_HATCH_GEN2, GIVE_GEN2, FOLLOWER_GOLD_SILVER, FOLLOWER_RED_BLUE, HOME_TAB, HOME_ACTIONS, REORDER_TABS, TAB_ICONS_NAMED, MISSIONS_TAB,
        CLOUD_SYNC, CLOUD_COVERS, CLOUD_LIVE_VIEW, BUG_REPORTS, DETAILED_LOG, RA_PROXY, PC_ITEMS, MAP_OPENS_ON, MAP_ITEMS, QUICK_SOFT_RESET, HUNT_STEP, PC_GAMES,
        SHINY_ODDS_GIFTS, MORE_SHINY_ODDS, EXPAND_MENUS, AUTO_ZOOM_SCREENS, EXPORT_SAVE, BATTLE_NUMBERS, BATTLE_COACH, HINTS_ON_GAME, HUD_WINGS, RANDOMIZER,
        N3DS_FOLDER, N3DS_ITEMS, N3DS_CENTER, N3DS_HATCH, N3DS_WILD, GAME_CLOCK, SET_CLOCK, QUICK_CLOCK, SUMMARY_DEX, EXPAND_HOTKEY, THROW_BALL, TYPES_TAB, SKIP_NICKNAMES, TEXT_CLICK, HUD_BARS, SPEED_ON_SCREEN, CAMERA_NOTCH, TOUCH_STICK, ACCESSIBILITY, HIGH_CONTRAST, REDUCE_MOTION, TEXT_COLORS, TEXT_SHADOWS, DIALOGUE_FONT, READ_ALOUD,
        VAULT, DS_BORDER, N3DS_CHEATS, QUICK_HUD, FIND_NEW_GAMES, HUD_FADE, QUICK_SAVE_GAME, NUZLOCKE_REPORT, SAVE_PICKUPS, DEX_EGG_MOVES,
    )

    private const val DAYS = 7
    private const val DAY_MS = 24 * 60 * 60 * 1000L

    @Volatile
    private var since: Map<String, Long> = emptyMap()

    @Volatile
    private var started = false

    /**
     * App start: date every feature not seen before (now); the ones seen keep their date. [seen] is what the host kept
     * (Prefs.newFeatureSince on Android); [save] gets the dates back when a feature was added.
     */
    fun init(seen: Map<String, Long>, save: (Map<String, Long>) -> Unit, now: Long = nowMillis()) {
        val all = seen + ALL.filter { it !in seen }.associateWith { now }
        if (all != seen) save(all)
        since = all
        started = true
    }

    private fun nowMillis() = Clock.System.now().toEpochMilliseconds()

    /** Still new: dated less than [DAYS] days ago. Before [init] (screenshot tests, ui-preview) every feature is. */
    fun isNew(id: String, now: Long = nowMillis()): Boolean {
        if (!started) return true
        val at = since[id] ?: return false
        return now - at < DAYS * DAY_MS
    }

    /** The row's label badge: NEW while [isNew], else none. */
    fun badge(id: String): String? = if (isNew(id)) NEW_TAG else null

    /** The tag's text, which OptionLine draws green (OptionColors.newBadge). */
    val NEW_TAG = tk("NEW")
}
