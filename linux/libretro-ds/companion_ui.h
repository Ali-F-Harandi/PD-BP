// GPL-3.0. DS adapters hosted inside the portable PokeDaisy companion shell.
#pragma once
#include "companion.h"
#include "map_view.h"
#include "area_cart.h"
#include "dex_view.h"
#include "bag_view.h"
#include "battle_taps.h"
#include <string>
extern "C" {
#include "pd_boxes.h"
#include "pd_nuzlocke.h"
#include "pd_hunt.h"
#include "pd_settings.h"
}
// The host's FF / SPEED and SOUND values (linux/pd_env.h's pd_playback): the SDL hosts own the frame loop and audio
// device. A core sets playbackFn and gets the host's values into playback; the rows write them back through it.
struct DsPlaybackState {
  int volume=100;
  int ffSpeed=2; // 2..10, 0 = MAX
  bool muted=false;
  bool rewind=false;
  int gameSpeed=0; // GAME SPEED: an index into PD_GAME_SPEEDS
};
using DsPlaybackFn = bool (*)(DsPlaybackState&, bool write);
// The host's fast-forward state: write = set it, else read it. A host without one leaves FF as N/A.
using DsFfFn = bool (*)(bool& on, bool write);
// The host's RetroAchievements popup switches (PD_ENV_GET_RA_POPUPS / SET_RA_POPUPS): ACHIEVEMENT POPUPS and PROGRESS
// POPUPS, the same two its RETRO page keeps in ra.ini. A host without a client leaves both rows N/A.
struct DsRaPopups {
  bool popups=true;
  bool progress=true;
};
using DsRaPopupsFn = bool (*)(DsRaPopups&, bool write);
// RESUME GAMES and TIPS: the host's own (its resume state and its tips, in host.ini). GET fills both; SET writes them and
// the host saves. A host without them leaves the two rows N/A.
struct DsAppPrefs {
  bool resume=true;
  bool tips=true;
};
using DsAppPrefsFn = bool (*)(DsAppPrefs&, bool write);
// DISCORD / SEND A BUG REPORT / HELP: the host opens the link in the player's browser. True when it did.
using DsOpenUrlFn = bool (*)(const std::string& url);
// The console's language a DS game starts in (its firmware's: 0 Japanese, 1 English, 2 French, 3 German, 4 Italian,
// 5 Spanish), from the program's as the app does: LANGUAGE in [saveDir]'s DS settings, AUTO being the cart's own language
// or the system's (pd_tr_set_system first). Read before the game boots, so before a DsCompanionUi has its settings.
int ds_console_language(const std::string& saveDir,const std::string& romPath);
struct DsCompanionUi {
  enum Row { Layout, Battles, Hud, CompanionButton, ScreenButton, PenSpeed, QuickStyle, Reset, BattleStrip, HudMinimal, HudBalls, HudRepel, HudMap, DarkMode, AutoRun, TabBar, MoreTabs, HudButton, HudSize, Aspect, Zoom, AutoZoom, InstantText, ReusableTms, Theme, Nuzlocke, BattleInfo, Language, Wild, AutoRefill, ExpShare, CpuBoost, BattleHints, BattleView, OneTap, BattleStyle,
    // The rest of the app's SETTINGS, in its groups. Rows the DS host can't carry out stay in the list as N/A, as the
    // app greys a row a game can't use, so the groups don't lose an option between platforms.
    GameTitle, GamePlace, GameMoney, GameHost,
    Ff, FfSpeed, GameSpeed, Rewind, SpeedOptions, FfMode,
    Volume, Mute, FfAudio, AudioEffects, ClickSound,
    NoHms, LevelCap, TradeEvos, ShinyOdds, ShinyAlert, BossRetry, LowHpBeep, FieldPoison, Cheats, FlyStyle, FlightArea, RunIndoors,
    DisplayOptions, StatusBar, Shaders, ShaderGrid, GbaColors, UnlitScreen, CompanionShaders, Overlay, LightCompanion,
    DsResolution, DsTouchScreen, DsCore, LookAround, CompanionView, SwapScreens, SingleScreen,
    HideBattleMenu, BattleButtons,
    FontType, Fps, CompanionLook,
    LastBall, FoeIvs, GuideHints, BattleFocus, ChallengeIcons, AchievementPopups, ProgressPopups, ItemPopups, Tweaks,
    TabAnimations, JumpBattle,
    GameButtons, Hotkeys, TouchControls,
    Tips, Help, TmVersion,
    // The app's COMPANION and APP rows the DS core cannot carry out: they stay, greyed N/A, so the groups match it.
    PokemonPictures, ResumeGames, Discord, SendBugReport,
    // GAMEPLAY's GAME CLOCK and, in Black / White and their sequels, SEASON (GameClock in the app): per game.
    GameClock, Season,
    // SPEED OPTIONS' SCENE SPEEDS (PD_SCENE_BATTLE .. PD_SCENE_SURF, in that order): the host paces them.
    SceneBattle, SceneText, SceneMenu, SceneBike, SceneSurf,
    // GAME's SETTINGS FOR and RESET THIS GAME (the app's per-game settings): drawn first in GAME where there's a game.
    SettingsFor, ResetGame,
    // SCREENS' DS 60 FPS (the 3D's in-between scenes) and BATTLE ZOOM (a Gen 5 battle's 3D further back): per game.
    DsSmooth, BattleZoom,
    // LOOK's VIEW: RETRO / MODERN, where the host lends its MODERN drawing (pd_modern_installed).
    AppView,
    // LOOK's FONT SIZE (PD_FONT_SIZE_NAMES), there too.
    FontSize,
    // HOME's rows that open QUALITY OF LIFE and BATTLE (the app's SETTINGS_PAGES), in their first row's place.
    QolPage, BattlePage,
    // SPEED ON SCREEN, under FPS / CPU: the host draws it (PD_ENV_SET_SPEED_CHIP).
    SpeedChip,
    // COMPANION's MAP OPENS ON and MAP ITEMS (the AREA map), where the cart's maps read.
    MapOpensOn, MapItems,
    Rows };
  pd_settings settings{};
  // A host whose picture can EXPAND (the desktop core, the aarch64 DS core's): its SETTINGS gain ASPECT, and it lays the
  // game out for settings.aspect (the app's SETTINGS > SCREEN). Off: the DS layouts alone.
  bool hasExpand=false;
  // ... and ZOOM and AUTO ZOOM IN, for a host with more of the game to draw past the screen (the desktop core's wide
  // renderer). Off, those two rows are left out: a step out could only shrink the game into room it can't fill.
  bool expandZoom=true;
  // The frontend's own settings (the desktop host's A/B BUTTONS, FF SPEED, KEYBOARD ...: PD_ENV_FRONT_ROWS), at the end of
  // SETTINGS as rows Rows + i, so every setting is in one place. set_front_rows each frame; a press is taken by
  // take_front_press (-1 none) and handed back to the frontend; open_front_rows puts SETTINGS on the first of them.
  static constexpr int FrontMax=8;
  int frontCount=0;
  std::string frontLabel[FrontMax], frontValue[FrontMax], frontGroup[FrontMax];
  int frontPressed=-1;
  // A host with a second screen (PD_ENV_DUAL_SCREEN): SINGLE SCREEN, and SWAP SCREENS while the second one is used, are
  // the host's (every core's), shown and changed here but never kept in this core's own settings. want*: what the player
  // picked, for the host (-1 nothing).
  struct { bool has=false, on=false, single=false, swap=false; int wantSingle=-1, wantSwap=-1; } second;
  // DS LAYOUT's own two switches: one screen only, and the top and touch screens trading places.
  bool one_screen() const{return second.on || (!second.has && settings.singleScreen);}
  bool swap_screens() const{return !second.on && settings.swapScreens;}
  void set_front_rows(int count,const char (*labels)[24],const char (*values)[24],const char (*groups)[16]);
  int take_front_press(){const int r=frontPressed;frontPressed=-1;return r;}
  void open_front_rows();
  // A companion window's picture around the canvas (the desktop's padding, PD_COMPANION_PAD): the backdrop drawn across
  // it, its part at (backdropX, backdropY) taken under the companion, so the padding carries on the same picture.
  pd_canvas* backdropFrame=nullptr;
  int backdropX=0, backdropY=0;

  // The rows a host can carry out. The DSperate core has no melonDS engine under it: no CPU boost, EXP SHARE's native
  // battle patch or AUTO REFILL's direct bag writes. A host that has no battle strip (the Windows melonDS core) keeps its
  // own battle screens, so those two DSperate rows would do nothing there.
  bool hasCpuBoost=false,hasAutoRefill=false,hasExpShare=false,hasBattleStrip=true,hasAutoBattles=true;
  bool isMelonds=false; // the core is melonDS (the desktop's windows/ds-core), not DSperate: DS CORE's value
  // Hosts that can draw the game's status bar, FPS / CPU and silent fast-forward. A host without one keeps the row, as
  // N/A, so the app's groups stay whole.
  bool hasStatusBar=false,hasPerf=false,hasFfAudio=false,hasSpeedChip=false;
  // FF MUSIC in FF AUDIO's place: STEADY / SPED-UP / OFF, as the app and the GBA games (the melonDS core, pk_nds_music.h).
  bool hasFfSteady=false;
  // STYLUS SPEED needs a D-pad pen cursor (the SDL DS host's SELECT + D-pad), and ONE-TAP MOVES needs the battle tab's
  // touch controls. The Windows core's mouse is the stylus and its battle tab is read-only, so both rows stay N/A there.
  bool hasPenSpeed=true,hasOneTap=true;
  // SHADERS (the host draws the filter, GBA COLORS and UNLIT SCREEN over the game's picture; the Windows host does),
  // LOOK AROUND (a wide picture whose window can pan), COMPANION VIEW (a window over the game or a side panel) and
  // DS RESOLUTION (a GPU renderer for the DS's 3D). A host without one keeps the row as N/A.
  bool hasShaders=false,hasLookAround=false,hasCompanionView=false,hasDsResolution=false;
  // FLIGHT AREA (FLY's destinations: the towns the save has been to, or every town) and SHINY ALERT (count the wild
  // battles of a hunt and stop FF when a shiny foe is out). Both need the host's own FLY / battle reads.
  bool hasFlightArea=false,hasShinyAlert=false;
  // NO HMS NEEDED (the engine's hooks of the party move checks, a proved retail cart on melonDS) and LEVEL CAP (the
  // battle's EXP checks held at the next boss's top level, the carts the engine patches): the melonDS core's own.
  bool hasHmFree=false,hasLevelCap=false,hasTradeEvo=false,hasCheats=false,hasShinyOdds=false,hasGameClock=false,hasSceneSpeeds=false;
  // DS 60 FPS and BATTLE ZOOM: the melonDS engine's own (the scene drawn again from a camera between two, or moved
  // back). BATTLE ZOOM does something only in the games whose battles are all 3D.
  bool hasSmooth=false,hasBattleZoom=false;
  bool battle_zoom_works()const{return hasBattleZoom && (ds_unova(game) || game==DsGame::N3ds);}
  int battle_zoom_percent()const{return battleZoom==2?150:battleZoom==1?125:100;}
  // The ZOOM button in a battle BATTLE ZOOM works in: its next step. False when this game's battles don't zoom.
  bool battle_zoom_next();
  // TRADE EVOS: what each party slot would become by trading now (the host's CHECK, 0 = nothing), and the slot whose
  // EVOLVE was pressed for the host to start (-1 = none).
  int evolveTo[6]={};
  int evolveRequest=-1;
  bool can_evolve()const;
  // LEVEL CAP's level now (the host's NEXT BOSS read), shown in the row as the app does: "LV 14". 0 = none left / not read.
  int levelCapNow=0;
  // ACHIEVEMENT POPUPS and PROGRESS POPUPS need a host whose RetroAchievements client answers the two switches.
  bool hasRaPopups=false;
  DsRaPopups raPopups{};
  DsRaPopupsFn raPopupsFn=nullptr;
  DsPlaybackState playback{};
  DsPlaybackFn playbackFn=nullptr;
  bool ff=false;
  DsFfFn ffFn=nullptr;
  // The host's RESUME GAMES / TIPS and its browser for the three APP links.
  bool hasAppPrefs=false,hasLinks=false;
  // CLICK SOUND / LOW HP BEEP: the host mixes a short tone into the game's audio (PD_ENV_PLAY_SOUND).
  using DsSoundFn = bool (*)(int kind);
  bool hasSound=false;
  DsSoundFn soundFn=nullptr;
  DsAppPrefsFn appPrefsFn=nullptr;
  DsOpenUrlFn openUrlFn=nullptr;
  std::vector<Row> order; // settingsOrder: the list shown, ASPECT / ZOOM / AUTO ZOOM IN first when hasExpand
  void build_order();
  pd_ui frame{}, options{};
  // The BOXES tab's source, converted from the host's last save read. The game's own records, not a copy.
  pd_boxes boxes{};
  pd_snapshot boxSnapshot{}; // the party, for the box swap pick and the shared box actions
  // A box move in the running game (action 0 = deposit, 1 = withdraw); the host has the RAM.
  using DsBoxMoveFn = bool (*)(int action, int partySlot, int box, int slot, std::string& error);
  DsBoxMoveFn boxMoveFn = nullptr;
  // A box Pokémon dragged onto another slot of the same box; the host has the running save.
  using DsBoxMoveToFn = bool (*)(int fromBox, int fromSlot, int toBox, int toSlot, std::string& error);
  DsBoxMoveToFn boxMoveToFn = nullptr;
  // The host's RetroAchievements snapshot (PD_ENV_GET_ACHIEVEMENTS). NULL / unavailable leaves ACHIEVEMENTS off the
  // companion, as the GBA and GB companions do. The pointer belongs to the core and lives as long as the game.
  const struct pd_achievements* achievements=nullptr;
  // NUZLOCKE: the run this DS game's save tracks (its own file under pokedaisy-ds/nuzlocke), fed from the save and battle
  // reads by nuz_tick. The same shared tracker and tab as the GBA / GB companions.
  pd_nuz_tracker nuz{};
  bool nuzOn=false;
  pd_snapshot battle{};
  // The BATTLE tab's buttons and LAST BALL on this game (battle_taps.h); nullptr: INFO and SUGGESTIONS alone.
  DsBattleControl* battleControl=nullptr;
  // LAST BALL: the ball the last throw used, kept beside the settings per cart; the bag's balls as last read, to see one go.
  int lastBall=0;
  std::vector<std::pair<int,int>> ballsWere;
  bool lastBallLoaded=false;
  unsigned displayRevision=0;
  int layout=0, autoBattles=1, companionButton=0, screenButton=1, penSpeed=1, expShare=0;
  int shinyOdds=0; // SHINY ODDS: an index into pd_shiny_odds[]
  // GAME CLOCK / SEASON per DsGame (GameClock.Time / Season ids: 0 = REAL), and the running game's.
  int clockFor[DS_GAMES]={},seasonFor[DS_GAMES]={}; // by DsGame
  // INSTANT TEXT and REUSABLE TMS look for Platinum's and HeartGold's own code: not in Gen 5, nor in Diamond / Pearl.
  bool gen4_patches()const{return !ds_unova(game) && !ds_diamond_pearl(game);}
  int game_clock()const{return clockFor[int(game)];}
  int game_season()const{return ds_unova(game)?seasonFor[int(game)]:0;}
  bool cpuBoost=false;
  bool dsSmooth=false; // DS 60 FPS
  int battleZoom=0;    // BATTLE ZOOM: OFF, 1.25x, 1.5x
  bool battleStrip=true,hudMinimal=false,darkMode=false,autoRun=false;
  // SHADERS: FILTER (ScreenFilter: NONE / LCD / LCD PAPER / SCANLINES / CRT), GRID (SOFT / MEDIUM / STRONG), GBA COLORS,
  // UNLIT SCREEN and ON COMPANION. LOOK AROUND (the wide picture's window pans with the right stick), COMPANION VIEW
  // (0 WINDOW, 1 SIDE PANEL) and DS RESOLUTION (0 ORIGINAL, 1-7 = 2x-8x).
  int shaderFilter=0,shaderGrid=1,companionView=0,dsResolution=0;
  bool gbaColors=false,unlitScreen=false,companionShaders=true,lookAround=true;
  // FLIGHT AREA: ANYWHERE; off = VISITED (the towns this save has unlocked). SHINY ALERT's count: this game's wild
  // battles since it was turned on or since the last shiny, kept beside the settings.
  bool flightAnywhere=false;
  int shinyCount=0;
  int shinyGame=-1; // the DsGame that count belongs to (each game has its own hunt, as in the app)
  int selected=0,page=0,scroll=0,pocket=0,filter=0,mapX=0,mapY=0;
  int learnRow=0, learnLast=0;
  bool summary=false,details=false;
  int bagTabKey=-1; // the D-pad cursor on the bag's pocket tab bar: that tab's pocket id; -1 = on the list
  unsigned bagPockets=1;
  int dexEntry=0,dexRow=0,dexFilterFocus=-1;
  int placeRow=-1,mapAction=-1;
  int guideLoadedPage=-1,guideMap=-1;
  std::vector<GuideRow> guideRows;
  std::vector<DsMapPlace> mapPlaces;
  DsDexArt dexArt;
  int dexMode=-1,dexCachedSpecies=0,dexDetailRow=0;
  DsDexSection dexSection=DsDexSection::Info;
  std::vector<DsDexEvolution> dexEvolutions;
  std::vector<DsGuideSpot> dexSpots;
  bool dexSpotsReady=false;
  DsDexPage dexPage;
  int setting=0,picker=-1,choice=0,jumpGroup=-1;
  // SPEED OPTIONS / DISPLAY OPTIONS / TWEAKS: their own page over the list, and the row picked on it.
  enum SubPage { SubNone, SubSpeed, SubDisplay, SubTweaks, SubQol, SubBattle };
  int subPage=SubNone, subRow=0;
  // The page build_order last put a row on, and its place there; SubNone for a row of the list itself.
  static int page_with(int row,int& at);
  std::string path,error;
  // Per-game settings (SETTINGS FOR): the cart's id (its SHA-1, set by the core before init), its own file
  // (<pokedaisy-ds>/games/<id>.ini), SETTINGS FOR's THIS GAME, and the keys it holds (" key key ").
  std::string gameId,gamePath,gameKeys;
  std::string folder="pokedaisy-ds"; // the settings' folder in the save folder (a 3DS game's: pokedaisy-3ds)
  bool thisGame=false;
  bool load_settings(bool& sawZoom);
  void finish_init();
  std::string settingsDir;
  int legacyLayoutValue=0;
  bool legacyHudValue=true;
  void refresh_game_keys();
  std::string nuzDir; // <pokedaisy-ds>/nuzlocke, made by nuz_load
  bool nuzLoaded=false;
  void init(const std::string& directory,int legacyLayout=0,bool legacyHud=true);
  void set_game(DsGame game,bool soulSilverVersion=false);
  // Reads the host's RESUME GAMES / TIPS into the settings after the core has set appPrefsFn.
  void sync_app_prefs();
  bool save();
  // ZOOM's next step, from the web page's ZOOM button or a controller's R3: EXPAND, then each whole scale further out,
  // back to 1x. A host without EXPAND / ZOOM steps (the DSperate core) ignores it.
  void zoom_next();
  // Whether the row is offered (false) or greyed N/A on this host; for the tests and a host that asks.
  bool row_muted(int row) const { return muted_row(row); }
  std::string row_value(int row) const { return value_text(row); }
  void update_battle();
  void draw(pd_canvas*,const DsCompanion&,bool,const DsMapArt&,const std::vector<std::vector<uint32_t>>&);
  bool control(unsigned pressed); // true closes the companion
  // The running cart's AREA maps: after set_game, with the cart's file (null = none).
  void open_areas(const char* romPath);
  // The HUD minimap's AREA map, where MAP would open on it now; false = the region map.
  bool area_minimap(const DsCompanion&,const DsMapArt&,pd_area_minimap*);
  // A save / battle read while the game runs: Nuzlocke's encounter and faint checks. The core calls it every half second
  // (only while the run is on), so an encounter counts whether or not the companion is open.
  void nuz_tick(const DsCompanion&, const pd_snapshot&);
  // The tab's edits (PD_ACTION_NUZLOCKE_TOGGLE / _EDIT): applied and written beside the save.
  void nuz_action(bool toggle);
  // SHINY ALERT, fed once at the start of each wild battle: [shiny] = its foe is one. Counts the battle (or puts the
  // count back to 0 for a shiny) and returns true when the alert fired, so the host stops its fast-forward.
  bool shiny_wild(bool shiny);
  // SHINY HUNT (pd_hunt.h, the app's HuntLog / HuntCounter): this game's hunts in <pokedaisy-ds>/hunts-<game>, the shared
  // HUNT tab and the HUD's count. The core calls hunt_tick about once a second with the save and battle reads (it also
  // writes the file when something changed) and hunt_state_loaded after a state load or restart (a RESETS try).
  bool hunt_available() const { return !path.empty() && game!=DsGame::Unsupported; }
  pd_hunt_found hunt_tick(const DsCompanion&, const pd_snapshot&, int64_t nowMs);
  // A hunt is going (the hunts loaded first): the core's reads and the HUD's count are needed only then.
  bool hunt_going();
  void hunt_state_loaded();
  void hunt_save();
  // A pointer (the Windows core's mouse): down / held / up at (x, y) on the companion's canvas, in its own pixels. A tap
  // runs the tab, row, button or gear under it as A would; a drag on a list moves it. True while the companion takes it.
  bool touch(int x, int y, bool down);
  // The wheel, in notches (>0 down): the open tab's list moves as UP / DOWN would.
  void wheel(int notches);
  unsigned companion_id() const;
  int hud_id() const;
  int screen_id() const;
  int pen_step() const;
  // The lists a finger can pull, as last drawn: the DEX's, an entry's page or PLACES, and the bag's own.
  ds_list_area listArea;
  DsBagScroll bagAt;
  const std::vector<ds_touch_hit>& targets() const { return hits; }
private:
  std::vector<ds_touch_hit> hits; // what the last draw laid out, for the pointer
  size_t overlayHits=0;           // where the choice windows' own targets start in it
  int tapX=0, tapY=0, tapId=-1, tapFrameId=-1, placeFirst=0;
  std::shared_ptr<DsAreaCart> areas;
  bool areaPane=false;   // MAP drew an AREA map last, whose buttons are the shared frame's
  bool areaButton=false; // ... or its region map has AREA MAP
  int area_picked() const;
  bool leave_map();
  DsMapViewport mapView{};   // where the MAP tab drew the map last, for a click on it
  // A pull of one of those lists.
  int bagAtKey=-1; // the pocket and order that scroll belongs to
  enum Pull { PullNone, PullRows, PullBag, PullBagBar };
  Pull pull=PullNone;
  int tapX0=0, tapY0=0, pullFrom=0;
  bool pulled=false;
  void pull_start(int x,int y);
  void pull_move(int y);
  int frame_at(int x,int y) const;
  bool tapHeld=false, tapFrame=false, tapWindow=false, tapClose=false;
  pd_tab tapTab=PD_TAB_PARTY;
  int tap_at(int x, int y) const;
  void tap_act(int id);
  void activate_setting();
  pd_game presentation{};
  pd_battle_source battleSource{};
  pd_binput binput{};
  pd_binput_driver binputDriver{};
  pd_party_source battleParty{};
  std::vector<int> balls()const;
  void ball_update();
  void inputDriver_setup();
  void battle_action(pd_action action);
  std::string ball_file()const;
  const DsCompanion* snapshot=nullptr;
  const DsMapArt* art=nullptr;
  const std::vector<std::vector<uint32_t>>* icons=nullptr;
  bool supported=false;
  bool soulSilver=false;
  DsGame game=DsGame::Platinum;
  const std::vector<int>* dex_order() const;
  void defaults();
  void draw_body(pd_ui*,pd_canvas*);
  void build_boxes();
  bool box_move(int action, int partySlot, int box, int slot);
  void draw_home(pd_ui*,pd_canvas*);
  void draw_settings(pd_canvas*);
  void nuz_load();
  void nuz_save();
  bool huntLoaded=false;
  int huntGame=-1;   // the DsGame (+ 8 for SoulSilver) the loaded hunts belong to
  void hunt_load();
  std::string hunt_file() const;
  bool muted_row(int row) const;
  int value(int row) const;
  void apply(int row,int value);
  std::string value_text(int row) const;
  void push_playback();
  void push_app_prefs();
};
// SHINY HUNT's names and icons for the shared tab and HUD (pd_species_name_hook, pd_mon_icon_hook): the running DS game's,
// its cart's icons; DsGame::Unsupported clears them.
// The cart's item icons (ds_hud_item_icons) for the shared pages' item pictures (LAST BALL's button).
void ds_item_icon_hook(const std::vector<std::vector<uint32_t>>* icons);
void ds_hunt_hooks(DsGame, const std::vector<std::vector<uint32_t>>* icons);
