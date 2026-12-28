// The companion on the 3DS's 320x240 bottom screen: PARTY (with a summary on
// tap), BAG, MAP, GUIDE, POKéDEX, BATTLE (cards + your moves' verdicts) and
// SETTINGS, in the app's
// FireRed OPTION-screen look (app/.../companion/ui/GbaMenu.kt). Immediate
// mode: every pd_ui_draw records where its tappable parts went, and
// pd_ui_touch looks a tap up there - no layout pass to keep in sync.
//
// The host owns the emulator: it shows what pd_ui_draw drew, feeds the stylus
// and buttons in, and carries out what pd_ui_take_action hands back (fast-
// forward, save states, leaving the game, saving changed settings).
#ifndef PD_UI_H
#define PD_UI_H

#include <stdbool.h>

// rpcndr.h (Windows) defines small as char; this header uses it as a parameter name.
#ifdef small
#undef small
#endif

#include "pd_achievements.h"
#include "pd_canvas.h"
#include "pd_game.h"
#include "pd_games.h"
#include "pd_snapshot.h"

#define PD_UI_WIDTH 320
#define PD_UI_HEIGHT 240

enum pd_tab {
    PD_TAB_PARTY,
    PD_TAB_BAG,
    PD_TAB_MAP,
    PD_TAB_GUIDE,
    PD_TAB_DEX,
    PD_TAB_BATTLE,
    PD_TAB_SETTINGS,
    PD_TAB_CARD,
    PD_TAB_STATES,
    PD_TAB_BOXES,
    PD_TAB_NUZLOCKE,
    PD_TAB_ACHIEVEMENTS,
    PD_TAB_HUNT, // SHINY HUNT (pd_hunt.h): under MORE, on the bar while a hunt is going
    PD_TAB_MISSIONS, // a game's own mission log (pd_missions.h): under MORE where the host reads one
    PD_TAB_HOME, // the house chip's page, first on the bar when the host shows one (not in TAB BAR's list)
    PD_TAB_COUNT,
};

// How the game fills the top screen.
enum pd_screen_mode {
    PD_SCREEN_PIXEL,   // 1x, pixel for pixel
    PD_SCREEN_SHARP_125, // 1.25x, sharp bilinear
    PD_SCREEN_SHARP,   // 1.5x (fills the height), sharp bilinear
    PD_SCREEN_STRETCH, // the whole 400x240, sharp bilinear
    PD_SCREEN_MODES,
};

// How the game fills a host's screen, where the host can draw past the game's
// edges (pd_host_info.hasExpand; the Linux host: the app's ASPECT > EXPAND).
enum pd_aspect {
    PD_ASPECT_ORIGINAL, // the game's own picture, centred
    PD_ASPECT_EXPAND,   // the overworld rebuilt to the screen's edges, same scale
    PD_ASPECT_ZOOM_OUT, // EXPAND one whole scale smaller: more of the map
    PD_ASPECTS,
};

#define PD_FF_MIN 2
#define PD_FF_MAX 4
// plorpOS: the fast-forward speeds offered (the app's RATES less 1.5x), 0 = MAX: as many frames as a
// screen refresh has time for.
#define PD_FF_CHOICES 8
extern const int PD_FF_SPEEDS[PD_FF_CHOICES];
int pd_ff_index(int speed);

// plorpOS: how ORIGINAL's picture fills the screen - whole pixels, the largest 3:2, or all of it.
enum pd_scaling { PD_SCALE_INTEGER, PD_SCALE_FIT, PD_SCALE_STRETCH, PD_SCALINGS };

// AUTO ZOOM IN's choice for one kind of screen (EXPAND): pull in to 1x, keep the player's step, or show the game's own
// picture with no wide margins at all.
enum pd_auto_zoom_scene { PD_AUTO_ZOOM_1X, PD_AUTO_ZOOM_KEEP, PD_AUTO_ZOOM_ORIGINAL, PD_AUTO_ZOOM_SCENES };

// What the player set; the host loads and saves it (pd_settings.h).
// PLAYER LOOK's settings value for a Pokémon: this plus its national number.
#define PD_LOOK_MON 100

// SIDE BARS: the app's three, then the 3DS's own (pd_host_info.sideBarStyles).
enum pd_bars_style { PD_BARS_DEFAULT, PD_BARS_BLACK, PD_BARS_PICTURES, PD_BARS_WHITE, PD_BARS_GRAY, PD_BARS_THEME, PD_BARS_PATTERN,
                    PD_BARS_BLUR, PD_BARS_STYLES };

struct pd_settings {
    int screenMode; // enum pd_screen_mode
    int ffSpeed;    // PD_FF_MIN..PD_FF_MAX
    int guideNotice; // a bit per game kind whose GUIDE notice was accepted
    int aspect;      // enum pd_aspect (hosts with hasExpand only)
    int zoom;        // ZOOM: EXPAND's step, 0 = 1x (hosts with zoomCount > 1)
    bool autoZoom;   // AUTO ZOOM IN: ZOOM OUT steps back in off the plain overworld
    // AUTO ZOOM IN's per-scene choice (enum pd_auto_zoom_scene), for hosts with hasZoomScenes (the GBA core for now).
    int autoZoomText, autoZoomMenu, autoZoomBattle, autoZoomOther;
    bool wildOff;    // WILD ENCOUNTERS off (hosts that can: the Linux host's quick menu)
    int tabBar;      // TAB BAR: a bit per enum pd_tab on the bar (PARTY .. DEX, CARD); the rest open from MORE
    bool showPerf;   // FPS / CPU in the corner of the game (hosts with hasPerf)
    bool speedChip;  // SPEED ON SCREEN: the speed in the game's top-left corner while it isn't 1x (hosts with hasSpeedChip)
    bool hud;        // HUD over the overworld (hosts with hasHud) ...
    bool statusBar;  // STATUS BAR over the game: its name / place / money, the time and the battery (hosts that draw it)
    bool statusBarSet; // STATUS BAR was picked by the player: the 3DS and the Vita keep it off until then (statusbarset)
    int hudHidden;   // ... less these parts: a bit per enum pd_hud_part
    int hudLayout;   // enum pd_hud_layout (the app's FieldHudLayout)
    int hudLook;     // enum pd_hud_look (FieldHudLook)
    int hudSize;     // enum pd_hud_size (FieldHudSize)
    // plorpOS (its in-game menu writes these too):
    int scaling;     // enum pd_scaling, ASPECT ORIGINAL's picture
    bool ffMusicOff; // FF MUSIC: false = SPED-UP or STEADY, true = OFF (silent under fast-forward)
    bool ffMusicSteady; // FF MUSIC STEADY (the default where the host has it): each song looped at its real speed
    bool ffAudio;    // the game's sound sped up under fast-forward, else silent
    bool rewind;     // REWIND: the last ~20 s kept for the rewind hotkey
    bool runIndoors; // RUN INDOORS: every map lets the player run
    bool lcdFilter;  // optional host LCD display mask
    bool quickGrid;  // hosts with hasQuickMenu: false = RING, true = GRID
    // Hosts with hasButtonRows: the pad buttons for the quick menu, the companion and the HUD cursor (enum pd_button).
    int quickBtn, companionBtn, hudBtn;
    // The 3DS's (the companion's SETTINGS rows on hosts that show them):
    bool hideHints;  // BATTLE HINTS off
    bool oneTapMoves; // ONE-TAP MOVES: the moves on the action menu where FIGHT is
    bool battleCoach; // BATTLE COACH: the battle's numbers where you pick your move (pd_battle_numbers.h)
    bool noGameHints; // HINTS ON GAME off (it's on by default: pd_game_move_hints)
    bool battleGen5;  // BATTLE STYLE: GEN 5 (Black / White's touch screen); off = GEN 4
    bool noBattleInfo;    // BATTLE INFO off: the battle buttons alone, no INFO / SUGGESTIONS or move ratings
    int battleView;      // BATTLE VIEW: BUTTONS, INFO or SUGGESTIONS (what the BATTLE tab opens on)
    int mapOpensOn;      // MAP OPENS ON: 0 AUTO, 1 AREA MAP, 2 REGION MAP (the app's MapOpensOn)
    bool mapItems;       // MAP ITEMS: the AREA map's item balls and hidden items (OFF: it shows where things are)
    int gameClock;       // GAME CLOCK: the running game's (0 REAL, 1 MORNING, 2 DAY, 3 NIGHT); the host keeps it per game
    bool expandMenus;    // EXPAND MENUS: a menu screen's sides wide too (off: plain black beside it, the app's default)
    bool lookAround;     // LOOK AROUND: the right stick moves EXPAND's view (WideCamera.kt), on by default
    int sideBars;        // SIDE BARS beside a game that doesn't fill the screen: enum pd_bars_style
    bool showFoeIvs;     // FOE IVS: the foe's IVs in FOE DETAILS
    bool expandOff;       // the one-time switch from 1.6.0's EXPAND to SHARP 1.5x done (1.6.1; ctr/main.c): a later pick stays
    bool flyClassic;      // FLY STYLE: CLASSIC (the game's own FLY); off = SCENIC, flown over the field where the game can
    bool flightAnywhere;  // FLIGHT AREA: ANYWHERE; off = VISITED, the app's WHERE YOU'VE BEEN (only the maps this save has seen)
    int flightVehicle;    // FLY ON: linux/flight.h's enum flight_vehicle (0 the game's bird)
    int rideVehicle;      // RIDE ON: what the player rides for the bike (RideVehicle: 0 BIKE, 1 MOTORCYCLE, 2 SCOOTER)
    int playerLook;       // PLAYER LOOK: the hero the player wears (0 their own, else pd_player_look.h's PD_LOOK_* + 1, or
                          // PD_LOOK_MON + a party Pokémon's national number)
    bool rivalLook;       // RIVAL LOOK: the rival wears the look's counterpart too (the app's default: on)
    bool textLook;        // TEXT LOOK: the other game's dialogue box and letters (FireRed's in Emerald, Emerald's in FireRed)
    int gameSpeed;   // GAME SPEED: an index into PD_GAME_SPEEDS
    int gameVolume;  // GAME VOLUME: 20 ... 100
    bool gameMuted;  // MUTE GAME
    bool autoRun;    // AUTO-RUN: B held for the player while walking
    bool darkMode;   // DARK MODE
    bool fontPixel;  // FONT TYPE PIXEL (Pixel Operator); false = PIXEL SMALL, the app's default (hosts with hasFontType)
    // VIEW and the smooth fonts (pd_modern.h), on hosts that installed them; the others keep what the file says.
    bool viewModern; // VIEW: MODERN; off = RETRO
    int fontSmooth;  // FONT TYPE past the pixel fonts: 0 = fontPixel's, 1 MODERN, 2 SMOOTH, 3 SMOOTH BOLD
    int fontRetro;   // fontSmooth as it was in RETRO, back when VIEW goes back
    int fontSize;    // FONT SIZE in percent (100 = MEDIUM): the text's size where a canvas is finer than a pixel a unit
    bool noGroupTabs; // GROUP TABS off: SETTINGS' list without the groups' tabs beside it (the desktop's)
    // MY LOOK's COMPANION BACKGROUND (the desktop's, chosen in its game list and kept in its settings): 0 the game's / the
    // look's own backdrop, 1 the player's picture, 2 the same picture as the game list's (the cores ask the host for it).
    int companionBg;
    // LOOK > IN GAME: MY THEME (on) or GAME COLORS (off, the app's default): while a game runs, the desktop's menus in the
    // game's own colour (pd_look_apply), the THEME set aside.
    bool myThemeInGame;
    bool darkAuto;   // DARK MODE AUTO: darkMode follows the system (the desktop host works it out)
    bool ffNormal;   // FF MODE: NORMAL; off = SMART, 1x while the game waits for the player
    bool cheats;     // CHEATS: the game's file's codes on
    int theme;       // THEME: a pd_themes[] id
    int themeBefore; // the year-round theme a seasonal one was put on over: what comes back when its window closes
    bool libraryGrid;    // the library's VIEW: GRID; off = LIST
    bool libraryRecent;  // the library's SORT: LAST PLAYED; off = NAME
    bool reusableTms;    // REUSABLE TMS: a TM stays in the bag after it teaches (ReusableTms.kt's patch)
    bool instantText;    // INSTANT TEXT: a text box's words at once (InstantText.kt's patch)
    bool autoRefill;     // AUTO REFILL: another Repel goes on before the working one runs out (RepelRefill.kt)
    bool lowHpBeep;      // LOW HP BEEP: the game's own beep in the red; off = QuietPatches.kt's patch
    bool fieldPoison;    // FIELD POISON: the game's own damage while walking; off = QuietPatches.kt's patch
    bool shinyAlert;     // SHINY ALERT: count wild battles and stop FF when a shiny foe shows (ShinyHunt.kt)
    bool uncaughtAlert;  // UNCAUGHT ALERT: a line when a wild foe the Pokédex hasn't caught shows (UncaughtAlert.kt)
    // The app's GAMEPLAY quality-of-life toggles, shared by the desktop cores.
    bool noHms;          // NO HMS NEEDED: field moves work once the badge is in (HmFree.kt)
    bool expShare;       // EXP SHARE: the whole party gains EXP from a win (ExpShare.kt)
    bool levelCap;       // LEVEL CAP: bosses stay at or under the player's best
    int shinyOdds;       // SHINY ODDS: pd_shiny_odds[] index, 0 = the game's own 1 in 8192
    bool alwaysCatch;    // ALWAYS CATCH: every ball catches a wild Pokémon (AlwaysCatch.kt), never in a Nuzlocke run
    bool easyFishing;    // EASY FISHING: a rod always bites, one round of dots (EasyFishing.kt)
    bool bossRetry;      // BOSS RETRY: a lost boss battle can be tried again
    bool healParty;      // HEAL THE PARTY: the Pokémon Center service from the quick menu
    bool runningShoes;   // RUNNING SHOES on a Game Boy cart
    bool hideBattleMenu; // HIDE BATTLE MENU: pick from the companion, not the game's own menu
    bool lastBall;       // LAST BALL: warn before the last ball is thrown
    bool noGuideHints;   // GUIDE HINTS off: a GUIDE entry opens straight to its answer
    bool wildUncaught;   // NOT CAUGHT on GUIDE > HERE's wild POKéMON: the ones not caught yet alone
    bool turboA;         // TURBO A: holding A mashes it
    bool turboB;         // TURBO B: holding B mashes it
    bool tradeEvos;      // TRADE EVOS: the summary's EVOLVE for a Pokémon that evolves by trading
    bool quickHatch;     // QUICK HATCH: the summary's HATCH for an Egg in the party
    bool wildPin;        // WILD PIN: a PIN on GUIDE > HERE's wild rows (on by default)
    bool dayNight;       // DAY AND NIGHT: the overworld tinted by the clock (MAKEOVER; off by default)
    bool follower;       // FOLLOWER: the party's lead walking behind the player (MAKEOVER; off by default)
    bool undoTurn;       // UNDO TURN: a state as each battle turn starts, the BATTLE page's UNDO goes back to one
    // The desktop companion's own switches (the DS core's SETTINGS rows): pictures, battle focus, popups, the click and
    // the overlay. Defaults keep every look and sound the desktop builds had.
    bool pokemonPictures; // POKéMON PICTURES: icons and pictures in the party, the dex and battle info
    bool battleFocus;     // BATTLE FOCUS: the BATTLE tab opens by itself when a battle starts
    bool itemPopups;      // ITEM POPUPS: a short notice when the bag gains an item
    bool clickSound;      // CLICK SOUND: the companion's buttons click
    bool audioEffects;    // AUDIO EFFECTS: the companion's sounds (the click, LOW HP BEEP) are on at all
    bool lightCompanion;  // LIGHT COMPANION: no animated flourishes, for a slower machine
    bool swapScreens;     // SWAP SCREENS: the game's two DS screens trade places
    bool singleScreen;    // SINGLE SCREEN: one screen only (DS LAYOUT ONE SCREEN)
    bool touchStretch;    // DS TOUCH SCREEN: STRETCH the touch screen alone over the whole picture
    bool tabAnimations;   // TWEAKS: the tab bar's slides
    bool jumpBattle;      // TWEAKS: a battle takes the open tab
    int overlay;          // OVERLAY: 0 NONE, 1 DAISY, 2 PIXEL
    bool autoResume;     // RESUME GAMES: the host saves a state when a game closes and loads it when it opens
    bool tips;           // TIPS: the host shows a short tip when a game opens
    int language;        // LANGUAGE: PD_LANG_AUTO or an enum pd_lang (pd_tr.h)
    int sceneSpeed[5];   // SCENE SPEEDS (BATTLE, TEXT, MENU, BIKE, SURF) while FF is off: an index into PD_SCENE_SPEEDS, 0 = SAME
};

// NUZLOCKE's changes from its tab (PD_ACTION_NUZLOCKE_EDIT).
enum pd_nuz_edit { PD_NUZ_EDIT_OUTCOME = 1, PD_NUZ_EDIT_DEAD, PD_NUZ_EDIT_ALIVE, PD_NUZ_EDIT_NEW_RUN, PD_NUZ_EDIT_DUPES, PD_NUZ_EDIT_WARNINGS };
struct pd_nuz_run;
struct pd_mission_log;

// SCENE SPEEDS' choices (the app's SCENE_SPEEDS): SAME = GAME SPEED's, then the speeds.
#define PD_SCENE_SPEED_COUNT 6
extern const char* const PD_SCENE_SPEEDS[PD_SCENE_SPEED_COUNT];
enum pd_scene { PD_SCENE_BATTLE, PD_SCENE_TEXT, PD_SCENE_MENU, PD_SCENE_BIKE, PD_SCENE_SURF, PD_SCENES };

// L3 comes after NONE so settings files written before it existed keep their NONE (hudbtn=4).
enum pd_button { PD_BTN_X, PD_BTN_Y, PD_BTN_L2, PD_BTN_R2, PD_BTN_NONE, PD_BTN_L3, PD_BUTTONS };

// GAME SPEED's steps, as the app's SPEED_STEPS: the old five, then the slow two.
#define PD_GAME_SPEED_COUNT 7
extern const char* const PD_GAME_SPEEDS[PD_GAME_SPEED_COUNT];

// TAB BAR: at most this many tabs beside the gear (the app's MAX_BAR_TABS).
#define PD_MAX_BAR_TABS 5
#define PD_TAB_BAR_DEFAULT (1 << PD_TAB_PARTY | 1 << PD_TAB_DEX | 1 << PD_TAB_MAP | 1 << PD_TAB_BAG | 1 << PD_TAB_GUIDE)

// The HUD's parts (the app's FieldHudPart, in its order) and SETTINGS > HUD's LAYOUT / LOOK / SIZE
// (FieldHudSettings.kt). The buttons (PC, BAG, WILD) are reached with the HUD hotkey on a host without touch.
// hudHidden keeps a bit each, by index, so a new part goes last. SHINY HUNT's row only where the host keeps hunts
// (pd_ui.huntAvailable), HEAL's only where the game has it (pd_ui.healAvailable): off until it's turned on.
enum pd_hud_part { PD_HUD_PARTY, PD_HUD_MAP, PD_HUD_BALLS, PD_HUD_REPEL, PD_HUD_PC, PD_HUD_BAG, PD_HUD_WILD, PD_HUD_HUNT, PD_HUD_HEAL, PD_HUD_PARTS };
// WINGS (pd_wings.h) is stored last, as the app's enum keeps it, but offered after RAILS by a host that draws it
// (pd_ui.hudWingsOffered: the desktop GBA / Game Boy core); elsewhere it reads as CORNERS.
enum pd_hud_layout { PD_HUD_CORNERS, PD_HUD_CORNERS_2, PD_HUD_RAILS, PD_HUD_DOCK, PD_HUD_WINGS, PD_HUD_LAYOUTS };
enum pd_hud_look { PD_HUD_GLASS, PD_HUD_WHITE_GLASS, PD_HUD_WINDOW, PD_HUD_LOOKS };
enum pd_hud_size { PD_HUD_SMALL, PD_HUD_NORMAL, PD_HUD_LARGE, PD_HUD_SIZES };
const char* pd_hud_part_name(int part);
const char* pd_hud_layout_name(int layout);
// SIDE BARS' pick-list where the host has sideBarStyles: its rows in order, and their names.
#define PD_BARS_OFFERED 7
extern const int PD_BARS_ORDER[PD_BARS_OFFERED];
extern const char* const PD_BARS_NAMES[PD_BARS_OFFERED];
// LAYOUT's next value on a press: CORNERS, CORNERS 2, RAILS, WINGS (only where [wings] is offered), DOCK, round again.
int pd_hud_layout_next(int layout, bool wings);
const char* pd_hud_look_name(int look);
const char* pd_hud_size_name(int size);
/* A host that draws the HUD scales its 256x192 picture by this percentage: 100 draws the whole box; less draws its four
 * quarters at the corners, each pct/2 percent of the box. SMALL and NORMAL use the mini HUD, half the full one's size:
 * 50 / 70 make their quarters 1/4 and 7/20 of the box. LARGE keeps the full HUD in the same quarters at 60, its art
 * twice the mini's, so about 1.7x NORMAL: big, without the whole picture covering the screen. */
static inline int pd_hud_pct(int size) {
    return size == PD_HUD_SMALL ? 50 : size == PD_HUD_NORMAL ? 70 : 60;
}

// CHEATS' BUILT IN cheats (pd_host_info.builtInCheats / builtInOn).
enum { PD_CHEAT_HP = 1, PD_CHEAT_PP = 2, PD_CHEAT_MONEY = 4 };

enum pd_action {
    PD_ACTION_NONE,
    PD_ACTION_TOGGLE_FF,
    PD_ACTION_SAVE_STATE,
    PD_ACTION_LOAD_STATE,
    PD_ACTION_LEAVE_GAME,
    PD_ACTION_SETTINGS_CHANGED,
    PD_ACTION_STATE_SLOT, // STATES picked another slot: ui.actionSlot
    PD_ACTION_RESTART_GAME,
    PD_ACTION_BLOCKED_LINK,    // a removed game's page: open its maker's link (pd_game.blocked->url)
    PD_ACTION_OPEN_DISCORD,    // DISCORD: open the server in the host's browser
    PD_ACTION_OPEN_BUG_REPORT, // SEND A BUG REPORT: open the feedback page
    PD_ACTION_OPEN_HELP,       // HELP: open the manual
    PD_ACTION_ITEM_PICK, // USE / GIVE: who it can go to (ui.itemId, ui.itemGive) is wanted
    PD_ACTION_ITEM_APPLY, // ... and the pick: ui.itemSlot, ui.itemMove
    PD_ACTION_ITEM_TAKE, // TAKE from ui.summarySlot's Pokémon
    PD_ACTION_UNDO_SAVE,
    PD_ACTION_UNDO_LOAD,
    PD_ACTION_BOX_WITHDRAW, // the PC: ui.boxShown, ui.boxSlot
    PD_ACTION_BOX_SWAP,     // ... with party slot ui.boxPartySlot
    PD_ACTION_BOX_DEPOSIT,  // party slot ui.boxPartySlot into box ui.boxTarget
    PD_ACTION_FLY_ASK,   // MAP's FLY: where it can go is wanted
    PD_ACTION_FLY_TO,    // ... and the pick: ui.flyPick
    PD_ACTION_FLIGHT,    // MAP's TAKE OFF / LAND (FREE FLIGHT)
    PD_ACTION_PARTY_SWAP, // the summary's SWITCH: party slots ui.switchFrom and ui.switchTo trade places
    PD_ACTION_TRADE_EVOLVE, // the summary's EVOLVE (TRADE EVOS): party slot ui.summarySlot evolves as a trade would
    PD_ACTION_QUICK_HATCH,  // the summary's HATCH (QUICK HATCH): party slot ui.summarySlot, an Egg, hatches on the next step
    // POKéMON CENTER (the summary's CENTER pane) on party slot ui.summarySlot: the game's own Pokémon Center services.
    PD_ACTION_CENTER_HEAL, PD_ACTION_CENTER_RELEARN, PD_ACTION_CENTER_NICKNAME,
    PD_ACTION_CENTER_FORGET, // ... move ui.centerMove (0-3)
    PD_ACTION_WILD_PIN,     // a HERE row's PIN / UNPIN (WILD PIN): ui.pinAskSpecies on ui.pinAskMethod, species 0 = unpin
    PD_ACTION_UNDO_TURN,    // the BATTLE page's UNDO (UNDO TURN): the battle back at an earlier turn's menu
    PD_ACTION_NUZLOCKE_TOGGLE, // SETTINGS' NUZLOCKE / the tab's TURN ON: this game's tracking on or off
    PD_ACTION_NUZLOCKE_EDIT,   // the NUZLOCKE tab changed the run: ui.nuzEdit / nuzEditArg
    PD_ACTION_RA_POPUPS,       // ACHIEVEMENT POPUPS / PROGRESS POPUPS: ui.actionSlot 0 / 1
    PD_ACTION_FRONT_ROW,       // one of the frontend's own rows (pd_host_info.front*) was pressed: ui.frontRow
    PD_ACTION_BOSS_RETRY,      // BOSS RETRY's RETRY: the lost trainer battle back at its start
    PD_ACTION_BUILTIN_CHEAT,   // one of CHEATS' BUILT IN rows flipped: ui.actionSlot, its PD_CHEAT_* bit
    PD_ACTION_LAST_BALL,       // LAST BALL: ui.lastBallItem thrown, without the bag
    PD_ACTION_GAME_PICK,       // WHICH GAME IS THIS?: ui.gamePick, an index into pd_host_info.gameOptions (-1 = NONE OF THESE)
    PD_ACTION_GAME_KEEP,       // WRONG GAME?'s KEEP (or BACK): the pick stays, no longer doubted
    PD_ACTION_SETTINGS_SCOPE,  // SETTINGS FOR: ALL GAMES <-> THIS GAME (the host keeps which)
    PD_ACTION_SETTINGS_RESET_GAME, // RESET THIS GAME: this game's own values gone, every game's back
};

// A party slot in USE / GIVE's pick: dimmed, or which of its moves it would help.
struct pd_item_slot {
    bool ok;
    int heldItem;
    bool moves[4];
};

// STATES: the slots, as the host keeps them. thumb: the game at a quarter of its size (120x80 RGB, 0xRRGGBB), or NULL.
#define PD_STATE_SLOTS 10
#define PD_STATE_THUMB_W 120
#define PD_STATE_THUMB_H 80
struct pd_state_slot {
    bool used;
    char when[24];
    const uint32_t* thumb;
};

// What the host tells the companion about itself.
#define PD_UI_HOST_LINES 2
#define PD_GAME_OPTIONS_MAX 96 // WHICH GAME IS THIS?'s list, at most

struct pd_host_info {
    const char* labels[PD_UI_HOST_LINES]; // extra SETTINGS info rows (FILE, SPEED ...)
    char values[PD_UI_HOST_LINES][40];
    int count;
    bool ffOn;
    bool hideScreenMode; // Optional: host owns display scaling. Zero keeps the 3DS row.
    bool hasExpand;      // Optional: the host can EXPAND (ASPECT / AUTO ZOOM IN rows) ...
    bool expandGame;     // ... and does for this game (else ASPECT reads N/A)
    bool hasZoomScenes;  // Optional: AUTO ZOOM IN's per-screen rows (MENUS / BATTLES / OTHER SCREENS)
    // Optional: ZOOM's steps for this game and screen (1 = only 1x, so no ZOOM row); zoomLabels[0] is "1x".
    int zoomCount;
    const char* const* zoomLabels;
    bool hasHud;         // Optional: the host draws the HUD over the game (its SETTINGS row)
    bool hasDisplayFilter; // host implements OFF / LCD
    bool hasQuickMenu;   // host implements the selectable RING / GRID quick menu
    bool hasButtonRows;  // Optional: QUICK MENU / COMPANION / HUD CURSOR button rows (the host reads settings.*Btn)
    bool hasFfChip;      // Optional: a fast-forward chip on the tab bar (the Linux host's; the 3DS has its own hotkeys)
    bool frontendOwnsPlayback; // Optional: the frontend runs fast-forward, save states and leaving the game: no such rows
    bool hasPerf;        // Optional: the host can show FPS / CPU (its SETTINGS row)
    bool hasSpeedChip;   // Optional: the host draws SPEED ON SCREEN (its SETTINGS row)
    bool hasStatusBar;   // Optional: the host draws the status bar over the game (its SETTINGS row)
    bool hasFlightArea;  // Optional: TAKE OFF works in this game (FLIGHT AREA's row; the libretro core's free flight)
    bool hasState;      // a save state exists for LOAD STATE
    char stateWhen[24]; // when it was made, shown beside LOAD STATE
    bool fullSettings;  // Optional: SETTINGS' groups and the rows the 3DS has
    bool showHome;      // Optional: the tab bar's HOME chip at its far left (the desktop cores; fullSettings has it too)
    bool wildSupported, fieldSupported; // WILD ENCOUNTERS / the field read works on this game
    bool showFoeIvs;     // Optional: the FOE IVS row exists (the desktop DS companion): battle info may show the foe's IVs
    // Optional: the frontend's own settings (the Linux / Windows host's A/B BUTTONS, FF SPEED, KEYBOARD ...: PD_ENV_FRONT_ROWS),
    // drawn in SETTINGS under a line of their own so every setting is in one place. A value "" = a row that opens a page.
    int frontCount;
    const char* frontLabels[8];
    const char* frontValues[8];
    const char* frontGroups[8]; // the app's group each goes in ("FF / SPEED", "SCREEN", "CONTROLS" ...)
    bool hasFontType;    // FONT TYPE (PIXEL SMALL / PIXEL) by THEME or DARK MODE: the desktop cores (the 3DS is always PIXEL SMALL)
    bool hasCoreRows;    // the compact list bands its rows with the app's SCREEN / GAMEPLAY / COMPANION headings and adds
                         // AUTO-RUN / RUN INDOORS (N/A without fieldSupported), the game patches (N/A where tmsSupported /
                         // textSupported are 0), AUTO REFILL / LOW HP BEEP / FIELD POISON / SHINY ALERT (N/A unless their
                         // support flag is set), the battle rows, DARK MODE and RESET SETTINGS (the libretro cores)
    bool hasHelperRows; // the 3DS's and the Vita's full list: the same helpers' rows (pd_helpers.h), an N/A one for what this
                        // game's code doesn't have; what no build of theirs has stays out
    bool hasAppPrefs;   // Optional: RESUME GAMES and TIPS (the host keeps them: its own resume state and tips)
    bool hasLinks;      // Optional: DISCORD, SEND A BUG REPORT and HELP open in the host's browser
    int batteryPct;     // -1 = unknown
    bool charging;      // the battery is charging (a bolt by it)
    bool flyReady;      // MAP's FLY button: someone in the party can
    bool flightSupported; // FREE FLIGHT works in this game: FLY STYLE / FLIGHT AREA / FLY ON rows
    bool flightReady, flying; // MAP's TAKE OFF (someone knows FLY), and LAND while up
    bool canTake;       // the summary's TAKE
    bool canSwitchParty; // the summary's SWITCH (MonDetailScreen's): the host can trade two party records
    bool (*itemCanUse)(int item);  // Optional: what the bag's USE / GIVE can do with an item
    bool (*itemCanGive)(int item);
    bool hasStates;     // Optional: the STATES tab's slots below (the 3DS)
    struct pd_state_slot slots[PD_STATE_SLOTS];
    bool undoSave, undoLoad; // STATES' UNDO has something to put back
    bool hasCheats;          // the game has a .cheats file
    // CHEATS' BUILT IN rows (the app's BuiltInCheats): which this game can run and which are on (PD_CHEAT_* bits), kept per game.
    uint8_t builtInCheats, builtInOn;
    bool hasRaPopups;        // the host's RetroAchievements client answers the popup switches
    int raPopups, raProgress; // ACHIEVEMENT POPUPS / PROGRESS POPUPS as the host has them
    // GAMEPLAY's game patches and the trade evolutions, for this game: 0 = N/A, 1 = offered, 2 = the game's own already (ON, greyed).
    int tmsSupported, textSupported;
    bool repelRefillSupported; // AUTO REFILL: the field's Repel calls and a bag to refill from
    bool lowHpBeepSupported, fieldPoisonSupported; // QuietPatches found this game's code
    bool shinyAlertSupported;  // this game's shiny check is readable
    bool uncaughtAlertSupported; // the Pokédex's caught flags and the wild battle are read
    int shinyHuntCount;        // SHINY ALERT's wild battles since the last shiny (this game)
    bool noHmsSupported, expShareSupported, levelCapSupported, shinyOddsSupported, alwaysCatchSupported, easyFishingSupported;
    bool expShareByGame; // the game pays its whole party by itself: EXP SHARE reads ON, greyed
    // WHICH GAME IS THIS? (an unknown build of a Gen 3 game): the games it can be read as, LIKELY where its party reads
    // through them, and the one in use (-1: none). No options: NOT SUPPORTED, and no PLAYS AS row.
    const char* const* gameOptions;
    const bool* gameLikely;
    int gameOptionCount, gameOptionCurrent;
    bool gamePickDeclined; // NONE OF THESE: NOT SUPPORTED in the tab area, the picker from PLAYS AS only
    // WRONG GAME? (the host opens PD_OVERLAY_WRONG_GAME): the game the party does read as instead, NULL = none sure.
    const char* gameDoubtSuggest;
    int levelCapLevel; // LEVEL CAP: the cap in force now (0 = none: every boss beaten, or not worked out yet)
    bool gameClockSupported; // GAME CLOCK: the host can move the game's clock (settings.gameClock)
    bool expandMenusSupported; // EXPAND MENUS: the host's EXPAND can carry a menu screen's back layer out (pk_wide.c)
    bool lookAroundSupported;  // LOOK AROUND: EXPAND, and a right stick to move it with (a New 3DS's C-stick)
    bool sideBarsSupported;    // SIDE BARS: the host fills the room beside the game (DEFAULT / BLACK / MY PICTURES)
    bool sideBarStyles;        // ... the 3DS's own list for it: colours, the theme's, the app's page, the game blurred
    bool ffSteadySupported;    // FF MUSIC STEADY: the host records the songs and plays them at their speed (a pick-list)
    bool areaMapSupported;     // AREA maps (pd_area_map.h): the ROM is whole in pd_game, its CRC32 below
    uint32_t romCrc;           // the running ROM's CRC32 (the AREA map tables' key)
    // Per-game settings (SETTINGS FOR, pd_settings_save_game): the host keeps a game's own values; THIS GAME picked;
    // the keys this game has its own value of (" key key ", pd_settings_game_keys), NULL / "" = none.
    bool perGameSettings, settingsThisGame;
    const char* gameKeys;
    bool hasSceneSpeeds; // a frontendOwnsPlayback host that paces GAME SPEED and SCENE SPEEDS (PD_ENV_SET_SCENE_SPEED)
    bool bossRetrySupported, healPartySupported, runningShoesSupported;
    // POKéMON CENTER's services past HEAL THE PARTY (healPartySupported): where this game's specials were found.
    bool centerRelearnSupported, centerForgetSupported, centerNicknameSupported;
    bool hideBattleMenuWaits; // the game has it, but the companion has no second screen now (the desktop core)
    bool hideBattleMenuSupported, lastBallSupported, turboASupported, turboBSupported;
    bool tradeEvoSupported;
    bool quickHatchSupported; // QUICK HATCH: the host can make a party Egg hatch on the next step
    bool wildPinSupported;    // WILD PIN: the host can put a pin into the game it runs
    bool dayNightSupported;   // DAY AND NIGHT: the host tints this game's overworld (a GBA game without its own clock)
    bool rideSupported;       // RIDE ON: the host can put a vehicle in this game's bike sheets (pd_ride_supported)
    unsigned playerLooks;     // PLAYER LOOK: the heroes this game's player can wear (kept, not their own), a bit each
    int lookMons[6];          // PLAYER LOOK's Pokémon: the party's (national numbers) whose following sprite is kept
    char lookMonNames[6][16]; // ... and their names as the game writes them
    int lookMonCount;
    bool rivalLookSupported;  // RIVAL LOOK: the game has a rival who is the other hero (Emerald, Ruby / Sapphire)
    const char* textLookName; // TEXT LOOK: the other game's look kept for this one ("FIRERED" / "EMERALD"), NULL = none
    bool followerSupported;   // FOLLOWER: the host can draw a following Pokémon in this game
    bool followerReady;       // ... and has the sprites for one (kept from a hack with following Pokémon)
    bool undoTurnSupported;   // UNDO TURN: the host keeps battle turns' states and can load one back
    bool spoilersSupported;   // SPOILERS: the host keeps pd_spoil per game and feeds it each sample (pd_spoilers.h)
    bool battleCoachSupported; // BATTLE COACH: a GBA game on the original games' moves, its battlers' stats read
    bool hintsOnGameSupported; // HINTS ON GAME: pd_game_move_hints_game
    bool huntSupported;       // SHINY HUNT: the host keeps pd_hunts per game and feeds it (a game with shinies: not Gen 1)
    bool huntCanRestart;      // a RESETS hunt's RESTART GAME button (PD_ACTION_RESTART_GAME)
    int evolveTo[6];   // TRADE EVOS: what each party slot would become by trading now (0 = nothing), while the summary's up
    bool nuzlockeSupported, nuzlockeOn; // NUZLOCKE (per game: pd_nuzlocke): the tab and its row
    const struct pd_achievements* achievements; // RetroAchievements, for the ACHIEVEMENTS tab
    const struct pd_nuz_run* nuzRun;    // ... its run, and the area the player stands in (HERE)
    int nuzArea;
    char nuzAreaName[32];
    int slotSelected;
    const char* version; // Optional: SETTINGS > APP's VERSION row (the desktop build's own); NULL = no row
};

#define PD_UI_MAX_HITS 256
struct pd_hit {
    int x, y, w, h;
    int id;
    bool scroll; // part of a list that a drag scrolls
};

enum pd_overlay {
    PD_OVERLAY_NONE,
    PD_OVERLAY_PICK_SCREEN,
    PD_OVERLAY_PICK_FF,
    PD_OVERLAY_CONFIRM_SAVE,
    PD_OVERLAY_CONFIRM_LOAD,
    PD_OVERLAY_CONFIRM_LEAVE,
    PD_OVERLAY_PLACES,       // the MAP's list of places
    PD_OVERLAY_GUIDE_NOTICE, // the GUIDE's "AI-written, may be wrong" notice
    PD_OVERLAY_PICK_ASPECT,
    PD_OVERLAY_PICK_ZOOM, // ZOOM: the steps out (hosts with zoomCount > 1)
    PD_OVERLAY_PICK_VIEW,
    PD_OVERLAY_TAB_BAR, // SETTINGS > TAB BAR: each tab ON / OFF
    PD_OVERLAY_HUD,     // SETTINGS > HUD: the HUD and its parts ON / OFF
    PD_OVERLAY_MORE,    // the tabs off the bar
    PD_OVERLAY_PICK_SPEED,
    PD_OVERLAY_PICK_THEME,
    PD_OVERLAY_PICK_BOX,    // the boxes, BOXES' name or DEPOSIT's where to
    PD_OVERLAY_CONFIRM_BOX, // WITHDRAW / DEPOSIT asked
    PD_OVERLAY_PICK_VOLUME,
    PD_OVERLAY_PICK_FLY_ON, // FLY ON: what FREE FLIGHT flies on
    PD_OVERLAY_PICK_RIDE_ON, // RIDE ON: BIKE, MOTORCYCLE, SCOOTER
    PD_OVERLAY_PICK_PLAYER_LOOK, // PLAYER LOOK: OFF, then the heroes host.playerLooks offers
    PD_OVERLAY_CONFIRM_RESTART,
    PD_OVERLAY_FLY,     // MAP's FLY: the towns
    PD_OVERLAY_CONFIRM_RESET, // RESET SETTINGS asked
    PD_OVERLAY_DEX_PICK,      // the DEX's TYPE / NAME filter: a grid of choices (dexPickKind)
    PD_OVERLAY_PICK_SCENE,    // a SCENE SPEEDS row's speed (scenePick)
    PD_OVERLAY_NUZ_PICK,      // NUZLOCKE: an encounter's outcome by hand
    PD_OVERLAY_NUZ_CONFIRM,   // NUZLOCKE: FAINTED? / BRING BACK? / NEW RUN?
    PD_OVERLAY_PICK_LANGUAGE, // LANGUAGE: AUTO, then the languages
    PD_OVERLAY_PICK_BATTLE_VIEW, // BATTLE VIEW: BUTTONS, INFO or SUGGESTIONS
    PD_OVERLAY_PICK_GAME_CLOCK,  // GAME CLOCK: REAL, MORNING, DAY or NIGHT
    PD_OVERLAY_PICK_SIDE_BARS,   // SIDE BARS: DEFAULT, BLACK or MY PICTURES
    PD_OVERLAY_PICK_FF_MUSIC,    // FF MUSIC: STEADY, SPED-UP or OFF (hosts with ffSteadySupported)
    PD_OVERLAY_PICK_MAP_OPENS,   // MAP OPENS ON: AUTO, AREA MAP or REGION MAP
    PD_OVERLAY_SPOILER_ASK,      // SPOILERS: play without spoilers? (pd_spoil.asking)
    PD_OVERLAY_CONFIRM_RETRY,    // BOSS RETRY: a trainer battle lost, try it again from its start?
    PD_OVERLAY_PICK_SHINY_ODDS,  // SHINY ODDS: NORMAL, then 1 in 4096 .. 1
    PD_OVERLAY_PICK_MISSION_FILTER, // MISSIONS' filter: SHOW ALL, ACTIVE ONLY, REWARD WAITING, DONE ONLY (MissionFilter)
    PD_OVERLAY_PICK_GAME,        // WHICH GAME IS THIS? over the companion (SETTINGS > PLAYS AS)
    PD_OVERLAY_WRONG_GAME,       // WRONG GAME?: the player's pick doesn't hold with the party (KEEP / PICK AGAIN)
    PD_OVERLAY_CONFIRM_FORGET,   // POKéMON CENTER's FORGET A MOVE: ui.centerMove, asked once more
    PD_OVERLAY_PICK_FONT_TYPE,   // FONT TYPE where the host draws smooth fonts (pd_modern_installed): the five, the app's order
    PD_OVERLAY_PICK_FONT_SIZE,   // FONT SIZE there: PD_FONT_SIZE_NAMES
};

// Optional presentation data for another emulator; IDs stay native to that backend.
enum { PD_CENTER_HEAL = 1, PD_CENTER_RELEARN = 2, PD_CENTER_FORGET = 4, PD_CENTER_NICKNAME = 8 };

struct pd_party_slot_colors {
    uint32_t outline, light, fill, shade, band, stripe;
};
struct pd_party_source_palette {
    struct pd_party_slot_colors normal, selected, fainted, selectedFainted, empty;
    uint32_t text, shadow, hpFrame, hpInner, hpLabel, hpLabelShade, ball[4];
    bool hideBall, chamfer;
    int emptyAlpha; // 0 means draw the explicit empty slot
    uint32_t emptyLines;
    struct pd_hp_band hpGreen, hpYellow, hpRed, hpEmpty;
    uint32_t male, maleShadow, female, femaleShadow;
};
uint32_t pd_ui_status_color(const char* label);

struct pd_party_source {
    void* ctx;
    bool (*egg)(void*, const struct pd_mon*);
    const char* (*species)(void*, int);
    const char* (*move)(void*, int);
    int (*moveType)(void*, int);
    bool (*icon)(void*, struct pd_canvas*, const struct pd_mon*, int, int, int, bool);
    const char* (*info)(void*, const struct pd_mon*, int);
    const struct pd_party_source_palette* palette;
};

enum pd_summary_page { PD_SUMMARY_MOVES, PD_SUMMARY_STATS, PD_SUMMARY_LEARN };
struct pd_summary_learn_row { int level; const char* name; };
struct pd_summary_learn {
    const void* ctx;
    struct pd_summary_learn_row (*row)(const void*, int index, char* scratch, size_t capacity);
    int count, first;
};
struct pd_summary_move {
    const char* name;
    int type, power, pp;
    int accuracy, priority, category, maxPp; // 0 / -1 where the game's move data is its own
};
struct pd_ui;
struct pd_summary_view {
    const struct pd_game* game; // type names and effectiveness; NULL for standard DS types
    void* ctx;
    bool (*icon)(void*, struct pd_canvas*, int slot, int x, int y, bool small);
    const char* name;
    const char* primary;
    const char* secondary;
    const char* extra; // a fourth footer control (the DS DEPOSIT), NULL when the page has none
    int extraHit;
    bool secondaryLearn, handheldControls, learnPage;
    const char* speciesName;
    const char* heldItem;
    int friendship; // -1 for unavailable
    const struct pd_mon_stats* stats;
    bool dvs, gen1;
    const struct pd_summary_learn* learn;
    int selected, count, level, hp, maxHp, type1, type2;
    uint32_t status, experience, toNext;
    int expPercent; // -1 when only the current EXP is known
    bool egg, hasExperience;
    struct pd_summary_move moves[PD_NUM_MOVES];
    // Set by the host to let the move list open its detail page; moveDetail is 1-based (0 = list).
    struct pd_ui* ui;
    int moveDetail, moveRow;
    // The LEARN page's advice (the app's verdicts) in the matchups' place: the moves still to come, each with what to do
    // about it, then the bag's machines worth it (machine "TM24", level 0). adviceCount 0 = none, the matchups stay.
    struct pd_summary_advice { int level; char machine[8]; const char* move; char verdict[64]; uint32_t color; } advice[4];
    int adviceCount;
};
struct pd_bag_palette;

// Optional read-only bag presentation; item IDs remain backend-owned.
struct pd_bag_source {
    void* ctx;
    int tabs, count;
    const char* (*pocketName)(void*, int);
    bool (*item)(void*, int row, int* pocket, struct pd_item*, bool* quantity);
    const char* (*name)(void*, int);
};
// A list-only dex source: no ROM entry/sprite data is implied by a name.
struct pd_dex_source {
    void* ctx;
    int count, seenCount, caughtCount;
    const char* filterLabel;
    int (*national)(void*, int);
    bool (*seen)(void*, int);
    bool (*caught)(void*, int);
    const char* (*name)(void*, int);
};
// Backend-composited map art in native pixels. Cursor coordinates use those same pixels.
// No game config, ROM offsets or ownership of the supplied buffer is implied.
struct pd_map_source {
    const uint32_t* pixels;
    int width, height;
    const char* name;
    int cursorX, cursorY, cursorW, cursorH;
};
// Host-owned option rows use the established Settings frame and row widgets.
// heading: a group's title over the rows after it (the app's groupTitle), not a row: no value, no hit, but it keeps its
// place in the list (a tap's HIT_OPTION + i counts it).
// A host-owned row: [group], when set, is the heading band drawn above it (the app's GAMEPLAY / SCREEN / COMPANION).
// [marked]: set for this game only (SETTINGS FOR), drawn as the settings page's diamond.
// [opens]: a row that opens a page of its own (the app's opensPage): a chevron at its end.
struct pd_option_row { const char* label; const char* value; const char* group; bool heading; bool marked; bool opens; };
struct pd_option_source { const char* title; const struct pd_option_row* rows; int count, infoCount; };
struct pd_guide_row {
    const char *title, *detail, *hint, *answer;
    bool owned, heading;
    bool wild; // a wild POKéMON of HERE: NOT CAUGHT leaves it out once it's [owned]
};
struct pd_guide_source {
    const char* const* pages;
    int pageCount;
    const struct pd_guide_row* rows;
    int rowCount;
    int noticeBit;
    bool verified;
};
// The handheld Dex Moves pane. Providers keep cartridge ids and decoding local.
struct pd_dex_move_row {
    int number; // level, or the TM / HM number
    bool hm;
    char name[48], type[24];
};
struct pd_dex_moves_source {
    const void* ctx;
    int levels, machines;
    bool hasLevels;
    const char* machinesLabel; // NULL when the cartridge has no compatibility mapping
    void (*row)(const void*, bool machine, int index, struct pd_dex_move_row*);
};
enum pd_dex_section { PD_DEX_INFO, PD_DEX_EVOLVE, PD_DEX_AREA, PD_DEX_MOVES, PD_DEX_SECTIONS };
struct pd_dex_card {
    const char *name, *types, *measurements, *category, *abilities;
    const uint32_t* pixels;
    int pictureSize, pictureScale;
    uint32_t clear;
    int number, row, count;
    bool caught;
    unsigned pages;
    enum pd_dex_section page;
};
struct pd_dex_link_row { char name[64], requirement[80]; };
struct pd_dex_links {
    const void* ctx;
    void (*row)(const void*, int index, struct pd_dex_link_row*);
    int count;
};
struct pd_dex_pane { int x, y, w, h; };
struct pd_ui;
int pd_ui_summary_learn_last(int canvasHeight, int count); // canvas above the tab bar
void pd_ui_summary_page(struct pd_canvas*, const struct pd_summary_view*, enum pd_summary_page);
void pd_ui_summary_footer(struct pd_ui*, struct pd_canvas*, const struct pd_summary_view*, bool stats);
// Draw the four Dex filters and return the x origin of the list beside them.
int pd_ui_dex_filters(struct pd_ui*, struct pd_canvas*, const int counts[4],
                      int active, int focus, const char* region);
struct pd_dex_pane pd_ui_dex_card(struct pd_ui*, struct pd_canvas*, const struct pd_dex_card*);
void pd_ui_dex_links(struct pd_canvas*, struct pd_dex_pane, const struct pd_dex_links*, int selected);
void pd_ui_dex_info(struct pd_canvas*, struct pd_dex_pane, const char* text, const int* stats, bool gen1);
void pd_ui_dex_list_row(struct pd_canvas*, int x, int y, int w, int number, const char* name,
                        bool seen, uint32_t mark, bool selected, const uint32_t* icon, uint32_t clear);
int pd_ui_dex_machine_row(int levels);
void pd_ui_dex_moves(struct pd_canvas*, int x, int y, int w, int h,
                     const struct pd_dex_moves_source*, int selected);

// Battle readers supply their own move IDs and species data.
struct pd_battle_source {
    void* ctx;
    const char* (*species)(void*, int);
    const char* (*move)(void*, int);
    int (*moveType)(void*, int);
    int (*movePower)(void*, int);
    void (*speciesTypes)(void*, int, int*, int*);
    bool (*icon)(void*, struct pd_canvas*, int, int, int, bool);
};

struct pd_ui {
    // Optional backend content inside the shared companion frame and tab bar.
    unsigned availableTabs; // 0 preserves the original complete tab set.
    void* contentCtx;
    void (*content)(void*, struct pd_ui*, struct pd_canvas*);
    const struct pd_option_source* optionSource;
    int optionSelected;
    int optionRailWidth; // > 0: the host draws a group list down the left of its own SETTINGS rows
    const struct pd_dex_source* dexSource;
    const struct pd_bag_source* bagSource;
    const struct pd_bag_palette* bagPalette;
    bool keepBackdrop;
    // A companion window's picture around the canvas (the desktop's padding): the backdrop is drawn across it and its part
    // at (backdropX, backdropY) taken under the companion, so the padding the host shows round it carries on the same
    // picture. NULL: the backdrop fills the canvas alone.
    struct pd_canvas* backdropFrame;
    int backdropX, backdropY;
    bool bagDetails;
    bool handheldDex, handheldParty;
    bool shoulderTabs; // handheld tab cycle includes More, without D-pad tab focus
    bool hudLayoutFixed; // the host draws one HUD layout: the HUD page's LAYOUT row is N/A (the DS core)
    bool barStyles;       // SIDE BARS offers the 3DS's list (pd_host_info.sideBarStyles)
    bool hudWingsOffered; // the host draws LAYOUT's WINGS (the desktop GBA / Game Boy core): the cycle offers it
    const struct pd_party_source* partySource;
    int summaryPage;
    bool pixelOff; // SCREEN doesn't offer PIXEL 1x: EXPAND can't hold its speed that wide
    const struct pd_battle_source* battleSource;
    struct pd_binput* battleInput; // the host's, NULL = no touch controls
    const struct pd_snapshot* drawn; // what the last pd_ui_draw showed, for the taps on it
    const struct pd_game* drawnGame;
    bool hostHasStates;              // the host's STATES tab has slots to show
    bool hostHasAchievements;        // the host answered with RetroAchievements state (signed in or not)
    bool foeIvsSetting;              // SETTINGS has FOE IVS (the desktop cores); otherwise the IV line always shows
    enum pd_tab tab;
    bool homeTab; // the host shows the house chip: HOME takes a place on the bar, its page the tab
    bool homeReturn; // a summary or tab opened from HOME goes back there
    enum pd_tab tabBeforeBattle; // the tab a battle took over from
    bool battleOnBar;            // BATTLE leads the bar: a battle is on
    bool battleWasOn;
    // BATTLE: INFO (0) or SUGGESTIONS (1); the FOE TEAM's slots seen so far
    // this battle (a bit each), the one tapped (-1 = follow the battle) and
    // the one shown (set by the draw); what the last read said was out / next.
    int battlePane;
    bool battleInfoOpen;     // INFO over the touch controls (their way back shows)
    bool battleChoosingMon;  // POKéMON tapped: our party pane, not yet the game's
    bool battleChoosingMove; // FIGHT tapped: our move grid, FIGHT not sent yet
    // RUN picked: the controls stay up until the battle ends, or the menu is back after a turn (the escape failed).
    bool ranAway, ranWaited;
    unsigned foeSeen;
    int foeSelected, foeShown;
    bool foeDetails; // FOE DETAILS: INFO gives the foe the page (Prefs.foeDetails, kept across battles)
    int lastFoeActive, lastFoeNext;
    int summaryMove, summaryMoveRow; // the open move's detail in the summary, -1 = list
    int summarySlot; // party slot whose summary is open, -1 = none
    bool summaryLearn, summaryCanLearn;
    int summaryLearnRow, summaryLearnLast;
    bool summaryStats; // STATS replaces MOVES, as in MonDetailScreen
    bool summaryInfo;  // INFO (EXP, held item, type matchups) replaces them
    int summaryCenter; // POKéMON CENTER's pane in their place: 0 none, 1 its services, 2 FORGET A MOVE's pick
    int centerMove;    // FORGET's pick, asked by PD_OVERLAY_CONFIRM_FORGET
    char centerAsk[PD_NUM_MOVES][80]; // FORGET's question for each move, written as its pick is drawn
    int centerOffer;   // what CENTER offers for the summary's Pokémon (ui_party_tab): PD_CENTER_* bits, 0 = no button
    bool summarySwitching; // SWITCH: the party in the summary's place, the Pokemon tapped trades places with it
    bool summaryCanSwitch; // ... offered (set by the party tab from the host)
    int switchFrom, switchTo; // PD_ACTION_PARTY_SWAP's slots
    bool summaryEvolve;       // the summary's EVOLVE (TRADE EVOS): its Pokémon evolves by trading now
    bool summaryHatch;        // the summary's HATCH (QUICK HATCH): its Pokémon is an Egg the host can hatch
    // WILD PIN (the host sets them each frame): whether HERE's wild rows carry a PIN, why they're greyed (an English key,
    // NULL = they work), and the pin in now (species 0 = none; method 0 land, 1 water, 2 rock smash, 3 fishing).
    bool wildPinOffered;
    const char* wildPinBlocked;
    int pinnedSpecies, pinnedMethod;
    int pinAskSpecies, pinAskMethod; // a PIN / UNPIN's ask, with PD_ACTION_WILD_PIN
    int hiddenMenuCursor;     // HIDE BATTLE MENU: the hidden menu's cursor (0 FIGHT, 1 BAG, 2 POKéMON, 3 RUN; 4 + a move), -1 = none
    int undoTurns;            // UNDO TURN: how many turns the host can take back now (0: no UNDO on the BATTLE page)
    int lastBallItem, lastBallCount; // LAST BALL: the ball its button throws and how many the bag has (0: no button)
    int gamePick;      // PD_ACTION_GAME_PICK's answer: an index into the host's gameOptions, -1 = NONE OF THESE
    int pickerScroll;  // WHICH GAME IS THIS?'s list, in canvas pixels
    bool pickerShown;  // the picker was the tab area's page in the last draw (a drag scrolls it)
    int pickerCount;   // ... with this many games
    bool viewExpand; // VIEW's pick-list offers EXPAND (this game can)
    // ZOOM's steps for this game (hosts with zoomCount > 1), copied from the host for the pick-list.
    int zoomCount;
    const char* const* zoomLabels;
    // BOXES: what the host read (NULL = the tab isn't here), the box asked for, the picked slot and the box summary.
    const struct pd_boxes* boxes;
    // MISSIONS: the log the host read (NULL = the tab isn't here), its list's scroll, the mission opened (-1 = none) and the
    // filter (0 ALL, 1 ACTIVE, 2 REWARD, 3 DONE).
    const struct pd_mission_log* missions;
    int missionScroll, missionOpen, missionFilter;
    bool boxMoves;   // WITHDRAW / DEPOSIT / SWAP work here
    int boxShown, boxSlot, boxSummary, boxPartySlot, boxTarget;
    bool boxSwapPick, boxDepositing;
    char boxMessage[64];
    // A box slot under the stylus that can be dragged to another slot (from / to, -1 = nowhere), and the host's move.
    int boxDragFrom, boxDragTo;
    const char* (*boxMoveTo)(void* ctx, int fromBox, int fromSlot, int toBox, int toSlot);
    void* boxMoveToCtx;
    int bagPocket;   // the open pocket tab (native ID for bagSource, 0 is always ALL)
    int bagTabCount;
    bool bagTabs;    // the D-pad cursor is on the pocket tab bar rather than the list ...
    int bagTabKey;   // ... on this tab: its native pocket ID for a bagSource, else its place (0 is always ALL)
    unsigned bagPocketMask; // bagSource: occupied native pocket IDs plus ALL
    int bagSelected; // the item's row in that tab, -1 = none
    int bagScroll;   // pixels
    bool bagFree;    // bagSource: a finger scrolled the list, so the picked row may be out of view
    // USE / GIVE on the open item: the host's answer, the pick (itemPicking), a move's pick for that slot (-1 = none).
    int itemId, bagItemShown;
    bool itemGive, itemPicking;
    int itemSlot, itemMove, itemMoveSlot;
    struct pd_item_slot itemSlots[PD_PARTY_SIZE];

    // POKéDEX: the list's scroll, the open entry (national number, 0 = the
    // list), and which dex shows (-1 = the save's own: National once it has
    // it, else the regional one).
    int dexScroll, dexOpen, dexNational;
    int bagSort; // the bag's SORT: DEFAULT, NAME, COUNT
    int dexSection, dexPageScroll, dexPageMax; // the entry's INFO / EVOLVE / AREA / MOVES
    int dexReturn; // national number to focus on return, or -1 for the first filtered row
    unsigned dexPages;
    int dexType;     // the DEX's TYPE filter: a type + 1, 0 = any
    int dexLetter;   // its NAME filter: 'A'..'Z', 0 = any
    int dexPickKind; // PD_OVERLAY_DEX_PICK's: 1 TYPE, 2 NAME
    int scenePick;   // PD_OVERLAY_PICK_SCENE's row: enum pd_scene
    // NUZLOCKE: its list's scroll, and the change PD_ACTION_NUZLOCKE_EDIT carries (enum pd_nuz_edit, the encounter's area
    // or the Pokémon's personality, the outcome).
    int nuzScroll;
    // ACHIEVEMENTS: its list's scroll, the open achievement (-1 = the list) and its filter (0 ALL, 1 LOCKED, 2 UNLOCKED).
    int achScroll, achOpen, achFilter;
    bool nuzlockeAvailable; // the host follows this game (the tab, under MORE)
    // SHINY HUNT (pd_ui_hunt.c): the tab's page (0 the counter or START A HUNT, 1 OPTIONS, 2 a pick, 3 a confirm), which
    // pick or confirm, its list's scroll, the hunt an EARLIER HUNTS row picked.
    bool huntAvailable;
    bool healAvailable; // the host's healPartySupported: HUD > HEAL's row
    int lookMons[6], lookMonCount; // PLAYER LOOK's Pokémon (pd_host_info's)
    char lookMonNames[6][16];
    unsigned playerLooks;  // PLAYER LOOK: the host's offer, for the pick-list (pd_host_info.playerLooks)
    bool battleCoachAvailable; // the host's battleCoachSupported
    bool ffSteadyAvailable;    // the host's ffSteadySupported: FF MUSIC is a pick-list of three
    int huntView, huntPick, huntScroll;
    int64_t huntPicked;
    int nuzEdit, nuzArea, nuzValue;
    uint32_t nuzPersonality;
    int nuzSpecies; // tells it from another with that personality
    char nuzTitle[48], nuzMessage[128], nuzWhere[32];
    int dexFilter, dexPage, dexDetailRow, dexLevelCount, dexMachineCount, dexLinkCount, dexSpotCount;
    // SPOILERS: the MOVES row under the cursor is a move still to come (??? until A shows it); dexRevealMove 0 = none.
    int dexRevealSpecies, dexRevealLevel, dexRevealMove;
    // MAP: the page shown (-1 = the player's), the tapped place, the cursor's blink.
    int mapPage, mapSel, mapDungeon, mapSelTx, mapSelTy;
    bool mapBlink;
    // The AREA map (pd_area_map.h): the floor shown (-1 = the player's), ZOOM (the game's own size), the tapped marker
    // (-1 = none), REGION MAP / AREA MAP's pick for the area whose first floor is areaPick* (areaPickShow -1 = none, 0
    // region, 1 area), and the floor held on its AREA map by MAP ITEMS (an item still there when the player came in).
    int areaFloor, areaMarker, areaPickGroup, areaPickNum, areaPickShow, areaHeldGroup, areaHeldNum;
    const struct pd_area_lent* areaLent; // a DS game's AREA maps (the DS companion's; NULL = the ROM in pd_game)
    int areaPlace; // a place picked on the region map whose AREA map is open (its map section), -1 = none
    bool areaZoom;
    unsigned blinkMs;
    int placesScroll;
    const char* const* flyNames; // FLY's towns, as the host found them
    int flyCount, flyPick;
    // GUIDE: the page, its scroll, the open entry and how far it's revealed.
    int guidePage, guideScroll, guideOpen, guideLevel;
    bool guideController, guideFollow, guideNoticeConfirm, guideVerified;
    int guidePageCount, guidePageFocus, guideRowFocus, guideNoticeBit;
    // TRAINER CARD: the side shown, a flip running (ms into it, 0 = none) and
    // the play time's blinking colon.
    bool cardBack, cardColon;
    int cardFlipMs;
    unsigned cardColonMs;

    enum pd_overlay overlay;
    bool moreOpened; // the open tab came from MORE (BACK doesn't send the CARD to SETTINGS then)
    int settingsNavId, settingsNavCount, settingsNavHeight;
    int settingsRail; // SETTINGS' rail cursor: -1 the list's rows, else the group tab it is on
    struct { int id, top, group; } settingsNav[PD_UI_MAX_HITS];
    int settingsScroll; // SETTINGS' list, in canvas pixels
    // The app's pages off SETTINGS' HOME (QUALITY OF LIFE, BATTLE, SPEED OPTIONS, DISPLAY OPTIONS: the desktop cores'):
    // 0 = HOME, else the page open, and HOME's scroll to come back to.
    int settingsPage, settingsHomeScroll;
    // A host-owned SETTINGS list follows the selected row only when the choice or the list changes: these remember
    // what it last followed, so a drag of the list or its bar stays where the player let it go.
    int optionSelectedSeen, optionFollowY, optionTotalSeen, optionViewSeen;
    int overlayScroll;  // the open TAB BAR / HUD toggle page's list, in canvas pixels
    struct pd_settings* settings;
    enum pd_action action;
    int actionSlot;
    int frontRow;           // PD_ACTION_FRONT_ROW's row
    int settingsToFront;    // SETTINGS draws left that scroll to the frontend's rows (the host menu's SETTINGS opened it)

    bool touching, dragging, touchScroll;
    int touchX0, touchY0, touchLastY;
    int pressedId; // what the stylus went down on (-1 = nothing)
    bool barDragging;                 // the stylus is on a list's bar
    // The last pd_ui_touch changed nothing outside a list's box (a row pressed or let go, a drag, its bar): pd_ui_draw_scrolled
    // redraws that box alone.
    bool touchScrollOnly;
    int scrollAreaX, scrollAreaY, scrollAreaW, scrollAreaH;
    int barY, barH, barThumb, barMax; // that bar, as last drawn
    bool keyFocus; // the game's buttons are on the companion: pd_ui_focus_*, L / R keys at the tab bar's ends
    int focusId;   // the hit a host's D-pad focus is on, drawn as that part's own cursor (-1 = none)
    int startId;   // set by each draw: where a D-pad starts on this screen (-1 = its first item)
    struct pd_hit hits[PD_UI_MAX_HITS];
    int hitCount;
};

// Shared modal choice window for backend-owned preferences (selection is host-owned).
void pd_ui_choices_view(struct pd_canvas*, const char*, const char* const*, int, int);
// The same window, recording its rows in [ui] for a host's pointer (HIT_OPTION + row).
void pd_ui_choices_view_ui(struct pd_ui*, struct pd_canvas*, const char*, const char* const*, int, int);

// Shared party body, including its original frames, HP bars, status and summary.
struct pd_map_viewport { int x, y, w, h; };
struct pd_map_viewport pd_ui_map_view(struct pd_canvas*, const struct pd_map_source*);
enum pd_map_input {
    PD_MAP_IDLE, PD_MAP_MOVE, PD_MAP_CENTER, PD_MAP_OPEN_PLACES, PD_MAP_CHOOSE, PD_MAP_CLOSE,
};
// action is -1 on the grid, or the index of the focused button.
enum pd_map_input pd_ui_map_control(int* action, int count, int dx, int dy, bool accept, bool back, bool places);
int pd_ui_list_step(int selected, int count, int step);
bool pd_ui_settings_control(struct pd_ui*, int dy, bool accept);

// The HUD minimap's AREA map (HudAreaMap): the player's floor a quarter size (a metatile [cell] pixels), where the MAP
// tab would show the AREA map now, the player at (playerX, playerY) of it, MAP ITEMS' markers (none while it's off) and
// the floor's label. False = the region map.
struct pd_area_marker;
struct pd_area_minimap {
    const uint32_t* px;
    int w, h, cell, playerX, playerY;
    const struct pd_area_marker* markers;
    int markerCount;
    const char* floor;
    int originX, originY; // where the map starts in the picture, in steps (a Game Boy town's joined maps round it)
    const uint32_t* head; // the player's, [headSize] square, PD_MAP_CLEAR where it's clear; NULL = none
    int headSize;
    const struct pd_snapshot* s; // whose flags say what's taken
};
// The MAP tab's last draw showed an AREA map (a host's region-map tile cursor stays off it).
bool pd_ui_map_area_shown(void);
bool pd_ui_area_minimap(struct pd_ui* ui, const struct pd_game* g, const struct pd_snapshot* s,
                        const struct pd_host_info* host, struct pd_area_minimap* out);
// A DS game's AREA map (pd_ui.areaLent), for the DS companion's own MAP tab. pd_ui_area_tab draws it where it comes first
// (pd_ui_map_area_shown; its buttons are the shared ones) and says whether the player's place has one; _has: a place of the
// region map (the maps' own number for it) has one; _open: AREA MAP's press for that place, -1 = the player's.
bool pd_ui_area_tab(struct pd_ui* ui, struct pd_canvas* c, const struct pd_game* g, const struct pd_snapshot* s, bool* here);
bool pd_ui_area_has(const struct pd_ui* ui, int place);
void pd_ui_area_open(struct pd_ui* ui, int place);
// SETTINGS' rail: LEFT from the rows takes the cursor onto the group tabs, UP / DOWN move it, A opens the group
// (like a tap: the list jumps to its first setting), RIGHT goes back to the rows.
bool pd_ui_settings_rail_control(struct pd_ui*, int dx, int dy, bool accept);
void pd_ui_format_money(long, char*, size_t);
void pd_ui_options_view(struct pd_ui*,struct pd_canvas*,const struct pd_game*,const struct pd_snapshot*);
void pd_ui_guide_view(struct pd_ui*, struct pd_canvas*, const struct pd_guide_source*);
void pd_ui_guide_reset(struct pd_ui*);
/* Where [pocket] (PD_POCKET_*) is among the shared bag's tabs (pd_ui.bagPocket), 0 (ALL) when it holds nothing. */
int pd_ui_bag_tab_of(const struct pd_game*, const struct pd_snapshot*, int pocket);
void pd_ui_guide_control(struct pd_ui*, int dx, int dy, bool confirm);
void pd_ui_guide_boss_note(char*, size_t, const char* place, int count, int ace, int best);
void pd_ui_dex_view(struct pd_ui*,struct pd_canvas*,const struct pd_game*,const struct pd_snapshot*,int selected);
void pd_ui_bag_cycle_sort(struct pd_ui*);
// The tab bar's D-pad step: the key after / before `key` in `keys` (the tabs in the order they are drawn), the ends
// stopping the cursor; a key not among them starts from the first.
int pd_ui_bag_tab_step(const int* keys, int count, int key, int dy);
void pd_ui_bag_view(struct pd_ui*, struct pd_canvas*, const struct pd_game*, const struct pd_snapshot*);
void pd_ui_party_view(struct pd_ui*, struct pd_canvas*, const struct pd_game*,
                      const struct pd_snapshot*, int selected);
void pd_ui_init(struct pd_ui* ui, struct pd_settings* settings);
// Follows the game: a battle opens BATTLE, its end goes back.
void pd_ui_update(struct pd_ui* ui, const struct pd_snapshot* s);
// Makes ahead what the BATTLE tab keeps (BATTLE STYLE GEN 5's ball screens), over [c] - the whole companion, which the next
// draw paints over: done once a game is up, so the first battle's screen doesn't render them while the game waits.
void pd_ui_warm(struct pd_ui* ui, struct pd_canvas* c, const struct pd_game* g);
void pd_ui_draw(struct pd_ui* ui, struct pd_canvas* c, const struct pd_game* g,
                const struct pd_snapshot* s, const struct pd_host_info* host);
// MY LOOK's COMPANION BACKGROUND: set by a core whose host keeps the player's picture (pd_look_lend.h); it fills [b] with
// it in place of the backdrop behind every tab but BATTLE, or returns false (no picture: the backdrop as before).
extern bool (*pd_ui_backdrop_hook)(struct pd_canvas* b);
// Stylus: down / held / up at (x, y). Returns true if the screen needs a redraw: with touchScrollOnly set, only the
// list being dragged moved (pd_ui_draw_scrolled).
// A mouse wheel's [notches] (+ up) over (x, y): the list under it scrolls, two rows a notch. True when it moved (redraw).
bool pd_ui_wheel(struct pd_ui* ui, int x, int y, int notches);
bool pd_ui_touch(struct pd_ui* ui, int x, int y, bool down);
// Mouse wheel: notches (+ away from the player / up) scroll the list under (x, y); its draw clamps the far end.
bool pd_ui_wheel(struct pd_ui* ui, int x, int y, int notches);
// When nothing but pd_ui_touch's scroll-only changes (touchScrollOnly) came since the last draw, over the picture it left:
// the list's box alone (the same pixels a whole redraw gives there; the rest of the canvas is left as it was). The host
// keeps track of that; with no list box known it's a whole pd_ui_draw.
void pd_ui_draw_scrolled(struct pd_ui* ui, struct pd_canvas* c, const struct pd_game* g,
                         const struct pd_snapshot* s, const struct pd_host_info* host);
// Buttons the GBA doesn't have (the 3DS's X / Y): next / previous tab, BACK.
// Controller access to the same TAB BAR / MORE overlays used by touch hosts.
int pd_ui_tab_menu_count(const struct pd_ui*);
void pd_ui_tab_menu_focus(struct pd_ui*, int row);
void pd_ui_tab_menu_choose(struct pd_ui*, int row);
void pd_ui_next_tab(struct pd_ui* ui, int dir);
void pd_ui_party_summary_control(struct pd_ui*, const struct pd_snapshot*, int dx, int dy, bool confirm, bool select);
// The buttons on the companion (keyFocus): a direction (0 up, 1 down, 2 left, 3 right), A on what the cursor's on.
void pd_ui_focus_move(struct pd_ui* ui, int direction);
void pd_ui_focus_press(struct pd_ui* ui);
bool pd_ui_tap(struct pd_ui* ui, int x, int y);
// HINTS ON GAME (the app's GameMoveHints): each damaging move's multiplier on the foe inside the game's own move list, at
// the box's right edge on that move's line, in the verdict's colour; a dot where the name leaves no room for the tag.
// English and European Red, Blue, Yellow, Gold, Silver and Crystal (MoveSelectionScreen's box, tiles (4, 12) to (19, 17)).
// [left] / [top]: the game picture's corner on [c], [sx256] / [sy256] screen pixels a game pixel x 256 across and down
// (STRETCH's differ). Draws nothing (false) where
// the snapshot has no single battle or no move to mark; the host shows it while the move list waits.
bool pd_game_move_hints_game(const struct pd_game* g);
bool pd_game_move_hints(struct pd_canvas* c, const struct pd_game* g, const struct pd_snapshot* s, int left, int top, int sx256, int sy256);
bool pd_ui_back(struct pd_ui* ui);
// The last thing the player asked the host for (once), or PD_ACTION_NONE.
enum pd_action pd_ui_take_action(struct pd_ui* ui);
// Time passing (milliseconds since the last call): true when something on
// screen animates and needs a redraw (the MAP cursor's blink, the TRAINER
// CARD's colon and flip).
bool pd_ui_tick(struct pd_ui* ui, unsigned ms);

const char* pd_screen_mode_name(int mode);
const char* pd_aspect_name(int aspect);
// VIEW: SCREEN and ASPECT as one pick-list - SHARP 1.5x and STRETCH (the game's own picture), then EXPAND 1.5x, 1.25x
// and 1x (ASPECT's ZOOM OUT) where the game can EXPAND ([expand]). pd_view_set in a game without EXPAND sets the
// picture's size alone. PIXEL 1x and SHARP 1.25x of the game's own picture are gone (pd_settings_load moves them).
#define PD_VIEWS 5
int pd_view_count(bool expand);
const char* pd_view_name(int view);
int pd_view_of(const struct pd_settings* s, bool expand);
void pd_view_set(struct pd_settings* s, int view, bool expand);

#endif
