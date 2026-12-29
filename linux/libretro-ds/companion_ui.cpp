// GPL-3.0. Reuses the shared frame, row widgets, pick-list and Platinum views.
#include "pd_modern.h"
#include "companion_ui.h"
#include "../dsperate/external.h"
#include "companion_style.h"
#include "layout.h"
#include "party_view.h"
#include "bag_view.h"
#include "dex_view.h"
#include "map_view.h"
#include "guide_view.h"
#include "browser.h"
#include "libretro.h"
#include <algorithm>
#include <cerrno>
#include <cstdlib>
#include <cstring>
#include <ctime>
#include <fstream>
#include <iterator>
#include <sys/stat.h>
#include <unistd.h>
#include "../pd_fs.h"
#include "../pd_version.h"
extern "C" {
#include "pd_style.h"
#include "pd_tables.h"
#include "pd_icon.h"
#include "pd_shiny_odds.h"
#include "pd_tr.h"
#include "pd_ui_internal.h" // the shared hit ids (HIT_OPTION)
}
// SETTINGS' rows (and the host's) are HIT_OPTION + row: they must stay clear of every other id, the DS touch ids included.
static_assert(HIT_OPTION>HIT_ACH_FILTER && HIT_OPTION+DsCompanionUi::Rows+DsCompanionUi::FrontMax<DS_HIT_PARTY,
              "SETTINGS' row ids run into another hit id");
namespace {
constexpr int dsTabs=(1<<PD_TAB_PARTY)|(1<<PD_TAB_BAG)|(1<<PD_TAB_MAP)|(1<<PD_TAB_GUIDE)|(1<<PD_TAB_DEX)|
                      (1<<PD_TAB_BOXES)|(1<<PD_TAB_NUZLOCKE)|(1<<PD_TAB_ACHIEVEMENTS)|(1<<PD_TAB_HUNT);
// Boundless Black 2 has no GUIDE anywhere, and its boxes aren't read.
int tabs_of(DsGame game){
  return game==DsGame::Boundless?dsTabs&~((1<<PD_TAB_GUIDE)|(1<<PD_TAB_BOXES)):dsTabs;
}
using Companion=DsCompanionUi;
// The app's nine SETTINGS groups, in its order. The first two rows hide the list's descriptions and group tabs on Android;
// the desktop draws its group tabs down the side of the whole page, so those two stay out here.
enum SettingsGroup { GAME, FF_SPEED, SOUND, GAMEPLAY, SCREENS, LOOK, COMPANION, CONTROLS, APP, GROUPS };
const char* const groupNames[GROUPS]={"GAME","FF / SPEED","SOUND","GAMEPLAY","SCREENS","LOOK","COMPANION","CONTROLS","APP"};
// The rows in the order the app shows them. Conditional rows are taken out in build_order.
constexpr Companion::Row defaultOrder[]={
  Companion::GameTitle,Companion::GamePlace,Companion::GameMoney,Companion::GameHost,
  Companion::Ff,Companion::FfSpeed,Companion::GameSpeed,Companion::Rewind,Companion::SpeedOptions,Companion::FfMode,
  Companion::Volume,Companion::Mute,Companion::FfAudio,Companion::AudioEffects,
  Companion::Battles,Companion::Wild,Companion::InstantText,Companion::ReusableTms,Companion::AutoRefill,
  Companion::ExpShare,Companion::NoHms,Companion::LevelCap,Companion::TradeEvos,Companion::ShinyOdds,
  Companion::ShinyAlert,Companion::BossRetry,Companion::LowHpBeep,Companion::FieldPoison,Companion::Cheats,
  Companion::FlyStyle,Companion::FlightArea,Companion::RunIndoors,Companion::GameClock,Companion::Season,Companion::Nuzlocke,Companion::AutoRun,
  Companion::CpuBoost,
  Companion::Layout,Companion::Aspect,Companion::Zoom,Companion::AutoZoom,
  Companion::Hud,Companion::HudMinimal,Companion::HudSize,
  Companion::DisplayOptions,Companion::StatusBar,Companion::Shaders,Companion::ShaderGrid,Companion::GbaColors,
  Companion::UnlitScreen,Companion::CompanionShaders,Companion::Overlay,Companion::LightCompanion,
  Companion::DsResolution,Companion::DsSmooth,Companion::BattleZoom,Companion::DsTouchScreen,Companion::DsCore,Companion::LookAround,Companion::CompanionView,
  Companion::SwapScreens,Companion::SingleScreen,Companion::HideBattleMenu,Companion::BattleButtons,
  Companion::AppView,Companion::Theme,Companion::CompanionLook,Companion::DarkMode,Companion::FontType,Companion::FontSize,Companion::Fps,Companion::SpeedChip,
  Companion::HudButton,Companion::TabBar,Companion::MoreTabs,
  Companion::BattleStrip,Companion::PokemonPictures,Companion::BattleInfo,Companion::BattleHints,Companion::BattleView,
  Companion::OneTap,Companion::BattleStyle,Companion::LastBall,Companion::FoeIvs,Companion::GuideHints,Companion::MapOpensOn,Companion::MapItems,Companion::BattleFocus,
  Companion::ChallengeIcons,Companion::AchievementPopups,Companion::ProgressPopups,Companion::ItemPopups,
  Companion::ClickSound,Companion::Tweaks,
  Companion::CompanionButton,Companion::ScreenButton,Companion::PenSpeed,Companion::QuickStyle,
  Companion::GameButtons,Companion::Hotkeys,Companion::TouchControls,
  Companion::ResumeGames,Companion::Reset,Companion::TmVersion,Companion::Tips,Companion::Language,Companion::Discord,
  Companion::SendBugReport,Companion::Help
};
// SPEED OPTIONS, DISPLAY OPTIONS and TWEAKS: the app's own pages, with the rows this host can carry out.
static const Companion::Row SPEED_PAGE[]={Companion::FfSpeed,Companion::GameSpeed,Companion::SceneBattle,Companion::SceneText,
  Companion::SceneMenu,Companion::SceneBike,Companion::SceneSurf,Companion::FfMode};
static const Companion::Row DISPLAY_PAGE[]={Companion::StatusBar,Companion::Shaders,Companion::ShaderGrid,
  Companion::GbaColors,Companion::UnlitScreen,Companion::CompanionShaders,Companion::Overlay,
  Companion::LightCompanion,Companion::DsResolution};
static const Companion::Row TWEAKS_PAGE[]={Companion::TabAnimations,Companion::JumpBattle};
// A 3DS game's SETTINGS (set_game): its pages' rows and its own ZOOM.
static bool for3ds=false;
static bool ffSteady=false; // hasFfSteady, for label_of (the row reads FF MUSIC there)
const char* label_of(int row);
static const Companion::Row SPEED_PAGE_3DS[]={Companion::FfSpeed,Companion::GameSpeed,Companion::SceneBattle,Companion::SceneMenu,
  Companion::FfMode};
static const Companion::Row DISPLAY_PAGE_3DS[]={Companion::StatusBar,Companion::LightCompanion,Companion::DsResolution};
// QUALITY OF LIFE and BATTLE (the app's SETTINGS_PAGES): their rows that this game shows, as build_order last found them.
static const Companion::Row QOL_ROWS[]={Companion::Wild,Companion::InstantText,Companion::AutoRun,Companion::RunIndoors,
  Companion::AutoRefill,Companion::ReusableTms,Companion::NoHms,Companion::ExpShare,Companion::LevelCap,Companion::TradeEvos,
  Companion::ShinyOdds,Companion::ShinyAlert,Companion::BossRetry,Companion::LowHpBeep,Companion::FieldPoison,
  Companion::GameClock,Companion::Season};
static const Companion::Row BATTLE_ROWS[]={Companion::BattleInfo,Companion::BattleHints,Companion::BattleView,
  Companion::BattleStyle,Companion::OneTap,Companion::LastBall,Companion::FoeIvs,Companion::BattleFocus};
static std::vector<Companion::Row> qolNow,battleNow;
static int page_of_row(int row){
  for(const auto r:QOL_ROWS)if(r==row)return DsCompanionUi::SubQol;
  for(const auto r:BATTLE_ROWS)if(r==row)return DsCompanionUi::SubBattle;
  return DsCompanionUi::SubNone;
}
static const Companion::Row* page_rows(int page,int& n){
  if(page==DsCompanionUi::SubQol){n=int(qolNow.size());return qolNow.data();}
  if(page==DsCompanionUi::SubBattle){n=int(battleNow.size());return battleNow.data();}
  if(for3ds && page==DsCompanionUi::SubSpeed){n=int(sizeof SPEED_PAGE_3DS/sizeof *SPEED_PAGE_3DS);return SPEED_PAGE_3DS;}
  if(for3ds && page==DsCompanionUi::SubDisplay){n=int(sizeof DISPLAY_PAGE_3DS/sizeof *DISPLAY_PAGE_3DS);return DISPLAY_PAGE_3DS;}
  if(page==DsCompanionUi::SubSpeed){n=int(sizeof SPEED_PAGE/sizeof *SPEED_PAGE);return SPEED_PAGE;}
  if(page==DsCompanionUi::SubDisplay){n=int(sizeof DISPLAY_PAGE/sizeof *DISPLAY_PAGE);return DISPLAY_PAGE;}
  if(page==DsCompanionUi::SubTweaks){n=int(sizeof TWEAKS_PAGE/sizeof *TWEAKS_PAGE);return TWEAKS_PAGE;}
  n=0;return nullptr;
}
static const char* page_title(int page){
  return page==DsCompanionUi::SubSpeed?"SPEED OPTIONS":page==DsCompanionUi::SubDisplay?"DISPLAY OPTIONS":
    page==DsCompanionUi::SubTweaks?"TWEAKS":page==DsCompanionUi::SubQol?"QUALITY OF LIFE":
    page==DsCompanionUi::SubBattle?"BATTLE":"";
}
int group_of(int row){
  if(row==DsCompanionUi::QolPage)return GAMEPLAY;
  if(row==DsCompanionUi::BattlePage)return COMPANION;
  if(row>=DsCompanionUi::GameTitle && row<=DsCompanionUi::GameHost)return GAME;
  if(row==DsCompanionUi::SettingsFor || row==DsCompanionUi::ResetGame)return GAME;
  if(row>=DsCompanionUi::Ff && row<=DsCompanionUi::SpeedOptions)return FF_SPEED;
  if(row>=DsCompanionUi::SceneBattle && row<=DsCompanionUi::SceneSurf)return FF_SPEED;
  if(row==DsCompanionUi::FfMode)return FF_SPEED;
  if(row>=DsCompanionUi::Volume && row<=DsCompanionUi::AudioEffects)return SOUND;
  if(row==DsCompanionUi::Battles||row==DsCompanionUi::Wild||row==DsCompanionUi::InstantText||
     row==DsCompanionUi::ReusableTms||row==DsCompanionUi::AutoRefill||row==DsCompanionUi::ExpShare||
     row==DsCompanionUi::Nuzlocke||row==DsCompanionUi::AutoRun||row==DsCompanionUi::CpuBoost||
     row==DsCompanionUi::GameClock||row==DsCompanionUi::Season||
     (row>=DsCompanionUi::NoHms && row<=DsCompanionUi::RunIndoors))return GAMEPLAY;
  if(row==DsCompanionUi::Layout||row==DsCompanionUi::Aspect||row==DsCompanionUi::Zoom||
     row==DsCompanionUi::AutoZoom||row==DsCompanionUi::Hud||row==DsCompanionUi::HudMinimal||
     row==DsCompanionUi::HudSize||(row>=DsCompanionUi::DisplayOptions && row<=DsCompanionUi::BattleButtons)||
     row==DsCompanionUi::DsSmooth||row==DsCompanionUi::BattleZoom)return SCREENS;
  if(row==DsCompanionUi::AppView||row==DsCompanionUi::FontSize||row==DsCompanionUi::Theme||row==DsCompanionUi::DarkMode||
     (row>=DsCompanionUi::FontType && row<=DsCompanionUi::CompanionLook))return LOOK;
  if(row==DsCompanionUi::HudButton||row==DsCompanionUi::TabBar||
     row==DsCompanionUi::MoreTabs||row==DsCompanionUi::ClickSound||row==DsCompanionUi::BattleStrip||
     row==DsCompanionUi::BattleInfo||row==DsCompanionUi::BattleHints||row==DsCompanionUi::BattleView||
     row==DsCompanionUi::OneTap||row==DsCompanionUi::BattleStyle||row==DsCompanionUi::PokemonPictures||
     row==DsCompanionUi::TabAnimations||row==DsCompanionUi::JumpBattle||
     row==DsCompanionUi::MapOpensOn||row==DsCompanionUi::MapItems||
     (row>=DsCompanionUi::LastBall && row<=DsCompanionUi::Tweaks))return COMPANION;
  if(row==DsCompanionUi::CompanionButton||row==DsCompanionUi::ScreenButton||row==DsCompanionUi::PenSpeed||
     row==DsCompanionUi::QuickStyle||(row>=DsCompanionUi::GameButtons && row<=DsCompanionUi::TouchControls))return CONTROLS;
  if(row==DsCompanionUi::Language||row==DsCompanionUi::Tips||row==DsCompanionUi::Help||
     row==DsCompanionUi::ResumeGames||row==DsCompanionUi::Discord||row==DsCompanionUi::SendBugReport||
     row==DsCompanionUi::TmVersion||row==DsCompanionUi::Reset)return APP;
  return -1;
}
// The frontend's own rows name their group as the app does (pd_front_rows): map it onto this list's bands.
int front_group(const std::string& name){
  if(name=="GAME")return GAME;
  if(name=="FF / SPEED")return FF_SPEED;
  if(name=="SOUND")return SOUND;
  if(name=="GAMEPLAY")return GAMEPLAY;
  if(name=="SCREEN" || name=="SCREENS")return SCREENS;
  if(name=="LOOK")return LOOK;
  if(name=="COMPANION")return COMPANION;
  if(name=="CONTROLS")return CONTROLS;
  if(name=="APP" || name=="END")return APP;
  return -1;
}

// HUD opens the shared HUD page (pd_ui_settings.c's hud_page: on/off, LOOK, SIZE and each part), as on the GB/GBA cores;
// HudSize, HudBalls, HudRepel and HudMap stay rows of the enum for settings files and apply(), not of the list.
const char* const layoutNames[]={"ONE SCREEN","TOP","BOTTOM","SIDE BY SIDE","STACKED","LARGE + SMALL","PICTURE IN PICTURE"};
const char* const zoomNames[]={"1x","1.25x","1.5x","2x"};
const char* const zoom3dsNames[]={"1x","0.7x","0.6x"}; // the field camera pulled back (the app's N3DS_CAMERA_PULLS)
const char* const onOffNames[]={"OFF","ON"};
const char* const overlayNames[]={"NONE","DAISY","PIXEL"};
const char* const fontNames[]={"PIXEL SMALL","PIXEL"}; // FONT TYPE: the app's default first; PD_FONT_TYPE_NAMES where the host lends the smooth ones
const char* const viewNames[]={"RETRO","MODERN"};
const char* const buttonNames[]={"L2","R2","X","Y","NONE"};
const unsigned buttonIds[]={RETRO_DEVICE_ID_JOYPAD_L2,RETRO_DEVICE_ID_JOYPAD_R2,RETRO_DEVICE_ID_JOYPAD_X,RETRO_DEVICE_ID_JOYPAD_Y};
const char* const hudButtonNames[]={ "X", "Y", "L2", "R2", "NONE", "L3" }; // by enum pd_button
const int hudButtonIds[]={RETRO_DEVICE_ID_JOYPAD_X,RETRO_DEVICE_ID_JOYPAD_Y,RETRO_DEVICE_ID_JOYPAD_L2,RETRO_DEVICE_ID_JOYPAD_R2,-1,RETRO_DEVICE_ID_JOYPAD_L3};
const char* const speedNames[]={"SLOW","NORMAL","FAST"};
const char* const filterNames[]={"NONE","LCD","LCD PAPER","SCANLINES","CRT"};
const char* const gridNames[]={"SOFT","MEDIUM","STRONG"};
const char* const ffMusicNames[]={"STEADY","SPED-UP","OFF"};
const char* const resolutionNames[]={"ORIGINAL","2x","3x","4x","5x","6x","7x","8x"};
const char* const battleZoomNames[]={"OFF","1.25x","1.5x"};
const char* const companionViewNames[]={"WINDOW","SIDE PANEL"};
const char* const mapOpensNames[]={"AUTO","AREA MAP","REGION MAP"};
const char* const hudSizeNames[]={ "SMALL", "NORMAL", "LARGE" };
const char* const resetNames[]={"CANCEL","RESET"};
const char* const flightAreaNames[]={"VISITED","ANYWHERE"};
const char* const expShareNames[]={"OFF","SPLIT","FULL EXP"};
// SHINY ODDS (ShinyOdds.CHOICES in the app): 1 in 8192 (the game's own), then pd_shiny_odds[]'s.
const char* const shinyOddsNames[]={"NORMAL","1 IN 4096","1 IN 1024","1 IN 512","1 IN 128","1 IN 64","1 IN 32","1 IN 16","1 IN 8","1 IN 4","1 IN 1"};
static_assert(std::size(shinyOddsNames)==PD_SHINY_ODDS_CHOICES);
const char* const clockNames[]={"REAL","MORNING","DAY","NIGHT"};
const char* const seasonNames[]={"REAL","SPRING","SUMMER","AUTUMN","WINTER"};
const char* const battleViewNames[]={"BUTTONS","INFO"};
const char* const battleStyleNames[]={"GEN 4","GEN 5"};
const char* const ffSpeedNames[]={"2x","3x","4x","5x","8x","10x","MAX"};
const int ffSpeedValues[]={2,3,4,5,8,10,0};
const char* const volumeNames[]={"0%","10%","20%","30%","40%","50%","60%","70%","80%","90%","100%"};
const char* const labels[DsCompanionUi::Rows]={
  "DS LAYOUT","AUTO BATTLES","HUD","COMPANION BUTTON","SCREEN BUTTON","STYLUS SPEED","QUICK MENU","RESET SETTINGS",
  "BATTLE STRIP","MINIMAL HUD","POKé BALLS","REPEL STEPS","MINIMAP","DARK MODE","AUTO-RUN","TAB BAR","MORE TABS",
  "HUD CURSOR BUTTON","HUD SIZE","ASPECT","ZOOM","AUTO ZOOM IN","INSTANT TEXT","REUSABLE TMS","THEME","NUZLOCKE",
  "BATTLE INFO","LANGUAGE","WILD ENCOUNTERS","AUTO REFILL","EXP SHARE","DS CPU BOOST","BATTLE HINTS","BATTLE VIEW",
  "ONE-TAP MOVES","BATTLE STYLE",
  "GAME","PLACE","MONEY","HOST",
  "FF","FF SPEED","GAME SPEED","REWIND","SPEED OPTIONS","FF MODE",
  "GAME VOLUME","MUTE GAME","FF AUDIO","AUDIO EFFECTS","CLICK SOUND",
  "NO HMS NEEDED","LEVEL CAP","TRADE EVOS","SHINY ODDS","SHINY ALERT","BOSS RETRY","LOW HP BEEP","FIELD POISON",
  "CHEATS","FLY STYLE","FLIGHT AREA","RUN INDOORS",
  "DISPLAY OPTIONS","STATUS BAR","SHADERS","GRID","GBA COLORS","UNLIT SCREEN","ON COMPANION","OVERLAY",
  "LIGHT COMPANION","DS RESOLUTION","DS TOUCH SCREEN","DS CORE",
  "LOOK AROUND","COMPANION VIEW","SWAP SCREENS","SINGLE SCREEN","HIDE BATTLE MENU","BATTLE BUTTONS",
  "FONT TYPE","FPS / CPU","IN GAME",
  "LAST BALL","FOE IVS","GUIDE HINTS","BATTLE FOCUS","CHALLENGE ICONS","ACHIEVEMENT POPUPS","PROGRESS POPUPS","ITEM POPUPS",
  "TWEAKS",
  "TAB ANIMATIONS","JUMP TO BATTLE","GAME BUTTONS","HOTKEYS","TOUCH CONTROLS",
  "TIPS","HELP","VERSION","POKéMON PICTURES","RESUME GAMES","DISCORD","SEND A BUG REPORT","GAME CLOCK","SEASON",
  "BATTLE SPEED","TEXT SPEED","MENU SPEED","BIKE SPEED","SURF SPEED","SETTINGS FOR","RESET THIS GAME",
  "DS 60 FPS","BATTLE ZOOM","VIEW","FONT SIZE","QUALITY OF LIFE","BATTLE","SPEED ON SCREEN",
  "MAP OPENS ON","MAP ITEMS"
};
// Per-game settings: the DS core's own keys a game can keep its own value of (the app's PerGameSettings: DS LAYOUT,
// DS RESOLUTION, DS CPU BOOST, EXP SHARE, SHINY ODDS, AUTO-RUN, FLIGHT AREA, BATTLE BUTTONS, DS 60 FPS,
// BATTLE ZOOM), beside pd_settings' own.
const char* const dsGameKeys[]={"ds_layout","ds_resolution","ds_cpuboost","ds_expshare","ds_shinyodds","ds_autorun",
  "ds_flightanywhere","ds_battlestrip","ds_smooth","ds_battlezoom",nullptr};
// The key a row is kept under, where a game can have its own value of it; nullptr for the rest.
const char* row_key(int row){
  switch(row){
    case DsCompanionUi::Layout:return "ds_layout";
    case DsCompanionUi::DsResolution:return "ds_resolution";
    case DsCompanionUi::CpuBoost:return "ds_cpuboost";
    case DsCompanionUi::DsSmooth:return "ds_smooth";
    case DsCompanionUi::BattleZoom:return "ds_battlezoom";
    case DsCompanionUi::ExpShare:return "ds_expshare";
    case DsCompanionUi::ShinyOdds:return "ds_shinyodds";
    case DsCompanionUi::AutoRun:return "ds_autorun";
    case DsCompanionUi::FlightArea:return "ds_flightanywhere";
    case DsCompanionUi::BattleButtons:return "ds_battlestrip";
    case DsCompanionUi::Wild:return "wildoff";
    case DsCompanionUi::InstantText:return "instanttext";
    case DsCompanionUi::ReusableTms:return "reusabletms";
    case DsCompanionUi::AutoRefill:return "autorefill";
    case DsCompanionUi::NoHms:return "nohms";
    case DsCompanionUi::LevelCap:return "levelcap";
    case DsCompanionUi::TradeEvos:return "tradeevos";
    case DsCompanionUi::ShinyAlert:return "shinyalert";
    case DsCompanionUi::BossRetry:return "bossretry";
    case DsCompanionUi::LowHpBeep:return "lowhpbeep";
    case DsCompanionUi::Aspect:return "aspect";
    case DsCompanionUi::Zoom:return "zoom";
    case DsCompanionUi::AutoZoom:return "autozoom";
    case DsCompanionUi::HideBattleMenu:return "hidebattlemenu";
    case DsCompanionUi::OneTap:return "onetap";
    case DsCompanionUi::BattleStyle:return "gen5";
    case DsCompanionUi::BattleHints:return "nohints";
    default:return nullptr;
  }
}
const char* const* languageChoices(){
  static const char* names[1+PD_LANGS];
  static bool ready=false;
  if(!ready){names[0]="AUTO";for(int i=0;i<PD_LANGS;i++)names[1+i]=pd_lang_name(i);ready=true;}
  return names;
}
const char* const* choices(int row){
  if(row==DsCompanionUi::FfSpeed)return ffSpeedNames;
  if(row==DsCompanionUi::Volume)return volumeNames;
  if(row==DsCompanionUi::GameSpeed)return PD_GAME_SPEEDS;
  if(row>=DsCompanionUi::SceneBattle && row<=DsCompanionUi::SceneSurf)return PD_SCENE_SPEEDS;
  if(row==DsCompanionUi::Zoom)return for3ds?zoom3dsNames:zoomNames;
  if(row==DsCompanionUi::ExpShare)return expShareNames;
  if(row==DsCompanionUi::ShinyOdds)return shinyOddsNames;
  if(row==DsCompanionUi::GameClock)return clockNames;
  if(row==DsCompanionUi::MapOpensOn)return mapOpensNames;
  if(row==DsCompanionUi::Season)return seasonNames;
  if(row==DsCompanionUi::BattleView)return battleViewNames;
  if(row==DsCompanionUi::BattleStyle)return battleStyleNames;
  if(row==DsCompanionUi::Aspect||row==DsCompanionUi::AutoZoom||row==DsCompanionUi::InstantText||row==DsCompanionUi::ReusableTms||
     row==DsCompanionUi::Wild||row==DsCompanionUi::AutoRefill||row==DsCompanionUi::CpuBoost||row==DsCompanionUi::BattleHints||
     row==DsCompanionUi::OneTap||row==DsCompanionUi::DsSmooth)return onOffNames;
  if(row==DsCompanionUi::BattleZoom)return battleZoomNames;
  if(row==DsCompanionUi::Shaders)return filterNames;
  if(row==DsCompanionUi::ShaderGrid)return gridNames;
  if(row==DsCompanionUi::DsResolution)return resolutionNames;
  if(row==DsCompanionUi::FfAudio)return ffMusicNames;
  if(row==DsCompanionUi::CompanionView)return companionViewNames;
  if(row==DsCompanionUi::HudSize)return hudSizeNames;
  if(row==DsCompanionUi::Overlay)return overlayNames;
  if(row==DsCompanionUi::FontType)return pd_modern_installed()?PD_FONT_TYPE_NAMES:fontNames;
  if(row==DsCompanionUi::AppView)return viewNames;
  if(row==DsCompanionUi::FontSize)return PD_FONT_SIZE_NAMES;
  if(row==DsCompanionUi::Language)return languageChoices();
  return row==DsCompanionUi::Layout?layoutNames:row==DsCompanionUi::PenSpeed?speedNames:
    row==DsCompanionUi::Reset?resetNames:row==DsCompanionUi::HudButton?hudButtonNames:buttonNames;
}
const char* label_of(int row){
  return for3ds && row==DsCompanionUi::DsResolution?"3DS RESOLUTION":ffSteady && row==DsCompanionUi::FfAudio?"FF MUSIC":labels[row];
}
int count(int row){return row==DsCompanionUi::FfSpeed?7:row==DsCompanionUi::Volume?11:row==DsCompanionUi::GameSpeed?PD_GAME_SPEED_COUNT:
  row>=DsCompanionUi::SceneBattle && row<=DsCompanionUi::SceneSurf?PD_SCENE_SPEED_COUNT:
 row==DsCompanionUi::Overlay||row==DsCompanionUi::BattleZoom?3:row==DsCompanionUi::FontType?(pd_modern_installed()?PD_FONT_TYPES:2):row==DsCompanionUi::FontSize?PD_FONT_SIZES:
 row==DsCompanionUi::Shaders?5:row==DsCompanionUi::ShaderGrid?3:row==DsCompanionUi::DsResolution?8:row==DsCompanionUi::CompanionView?2:
 row==DsCompanionUi::FfAudio||row==DsCompanionUi::MapOpensOn?3:
 row==DsCompanionUi::ExpShare?3:row==DsCompanionUi::ShinyOdds?PD_SHINY_ODDS_CHOICES:row==DsCompanionUi::GameClock?4:row==DsCompanionUi::Season?5:row==DsCompanionUi::Zoom?(for3ds?3:4):row==DsCompanionUi::HudSize?PD_HUD_SIZES:row==DsCompanionUi::Layout?DS_LAYOUTS:row==DsCompanionUi::CompanionButton?4:row==DsCompanionUi::Language?1+PD_LANGS:
 row==DsCompanionUi::ScreenButton||row==DsCompanionUi::HudButton?5:row==DsCompanionUi::PenSpeed?3:2;}
}
// The rows of the DS engine, its picture and the games' code patches: left out for a 3DS game, as in the app
// (PokeDaisyActivity's N3DS_ABSENT_ROWS and the rows its settings don't build).
static bool not_for_3ds(int row){
  switch(row){
    case DsCompanionUi::Rewind:case DsCompanionUi::Cheats:case DsCompanionUi::Shaders:case DsCompanionUi::ShaderGrid:
    case DsCompanionUi::GbaColors:case DsCompanionUi::UnlitScreen:case DsCompanionUi::CompanionShaders:case DsCompanionUi::Overlay:
    case DsCompanionUi::Wild:case DsCompanionUi::InstantText:case DsCompanionUi::ReusableTms:case DsCompanionUi::ExpShare:
    case DsCompanionUi::NoHms:case DsCompanionUi::LevelCap:case DsCompanionUi::TradeEvos:case DsCompanionUi::ShinyOdds:
    case DsCompanionUi::FieldPoison:case DsCompanionUi::FlyStyle:case DsCompanionUi::FlightArea:case DsCompanionUi::RunIndoors:
    case DsCompanionUi::GameClock:case DsCompanionUi::Season:case DsCompanionUi::CpuBoost:case DsCompanionUi::AutoZoom:
    case DsCompanionUi::DsSmooth:case DsCompanionUi::DsTouchScreen:case DsCompanionUi::DsCore:case DsCompanionUi::HideBattleMenu:
    case DsCompanionUi::CompanionView:case DsCompanionUi::OneTap:case DsCompanionUi::BattleStyle:case DsCompanionUi::BattleView:
    case DsCompanionUi::LowHpBeep:case DsCompanionUi::PenSpeed:case DsCompanionUi::SceneText:case DsCompanionUi::SceneBike:case DsCompanionUi::SceneSurf:
      return true;
    default:return false;
  }
}
// A row the desktop core can't carry out: it stays in the list, greyed N/A, as the app shows a row this game can't use.
// Rows whose host has the feature (SHADERS, LOOK AROUND, COMPANION VIEW, DS RESOLUTION) follow its own flags.
bool DsCompanionUi::muted_row(int row) const{
  if(row>=Rows)return false;
  if(row==Shaders || row==ShaderGrid || row==GbaColors || row==UnlitScreen || row==CompanionShaders)return !hasShaders;
  if(row==DsResolution)return !hasDsResolution;
  if(row==DsSmooth)return !hasSmooth;
  if(row==BattleZoom)return !battle_zoom_works();
  if(row==FlightArea)return !hasFlightArea;
  if(row==ShinyAlert)return !hasShinyAlert;
  if(row==AchievementPopups || row==ProgressPopups)return !hasRaPopups;
  if(row==LookAround)return !hasLookAround;
  if(row==CompanionView)return !hasCompanionView;
  if(row==ResumeGames || row==Tips)return !hasAppPrefs;
  if(row==Discord || row==SendBugReport || row==Help)return !hasLinks;
  if(row==PenSpeed)return !hasPenSpeed;
  if(row==OneTap)return !hasOneTap;
  // BATTLE BUTTONS and HIDE BATTLE MENU are the battle strip's: only a host that draws it has them.
  if(row==BattleButtons)return !hasBattleStrip;
  // HIDE BATTLE MENU is a ROM patch (pk_wide.c in the app): the desktop cores do not patch game code.
  if(row==HideBattleMenu)return true;
  // GAME BUTTONS and HOTKEYS change in the host's own menu, which every desktop host has.
  if(row==GameButtons || row==Hotkeys)return false;
  // DS CORE names the core this build runs: one choice, MELONDS. It is a fact, not an offer.
  if(row==DsCore)return false;
  // NO HMS NEEDED and LEVEL CAP are the engine's own (pk_nds_call's hooks, pk_nds_field's cap): a host that runs it.
  if(row==NoHms)return !hasHmFree;
  if(row==LevelCap)return !hasLevelCap;
  if(row==TradeEvos)return !hasTradeEvo;
  if(row==ShinyOdds)return !hasShinyOdds;
  if(row==GameClock||row==Season)return !hasGameClock;
  if(row>=SceneBattle && row<=SceneSurf)return !hasSceneSpeeds;
  // CHEATS: a host that runs Action Replay DS codes, once the game has a cheat file with codes in it.
  if(row==Cheats)return !hasCheats;
  // The rest are the DS ROM-patch rows: the follow-up pass, greyed until the games' code is patched.
  // BOSS RETRY and LOW HP BEEP are the desktop core's own; the rest are QuietPatches' ROM changes.
  if(row>=NoHms && row<=RunIndoors && row!=BossRetry && row!=LowHpBeep)return true;
  // THEME gives way while IN GAME dresses the game in its colours (the app's themeInGameOff). CHALLENGE ICONS needs the
  // RetroAchievements badges this core cannot draw, and TOUCH CONTROLS an on-screen pad.
  if(row==Theme)return !settings.myThemeInGame;
  if(row==ChallengeIcons || row==TouchControls)return true;
  // TAB ANIMATIONS is the app's own tab slide; the DS companion has no animated tab bar to slow down.
  if(row==TabAnimations)return true;
  return false;
}
int ds_console_language(const std::string& saveDir,const std::string& romPath){
  pd_settings s{};
  pd_settings_defaults(&s);
  if(!saveDir.empty())pd_settings_load(&s,(saveDir+"/pokedaisy-ds/settings.ini").c_str());
  char code[4]={};
  std::ifstream rom(romPath,std::ios::binary);
  if(rom.seekg(12))rom.read(code,4); // the game code's fourth letter: the cart's language, P and the like for several
  pd_tr_apply(s.language,code[3]);
  switch(pd_tr_language()){
    case PD_LANG_JA:return 0;
    case PD_LANG_FR:return 2;
    case PD_LANG_DE:return 3;
    case PD_LANG_IT:return 4;
    case PD_LANG_ES:return 5;
    default:return 1; // Portuguese, Korean, Chinese: the DS has no such setting
  }
}
void DsCompanionUi::defaults(){
  pd_settings_defaults(&settings);
  settings.tabBar=dsTabs;
  layout=0;autoBattles=1;companionButton=0;screenButton=1;penSpeed=1;expShare=0;shinyOdds=0;cpuBoost=false;dsSmooth=false;battleZoom=0;
  std::fill(std::begin(clockFor),std::end(clockFor),0);std::fill(std::begin(seasonFor),std::end(seasonFor),0);
  battleStrip=true;hudMinimal=false;darkMode=false;autoRun=false;
}
void DsCompanionUi::init(const std::string& directory,int legacyLayout,bool legacyHud){
  const bool expandHost=hasExpand,zoomHost=expandZoom,cpuHost=hasCpuBoost,refillHost=hasAutoRefill,expHost=hasExpShare;
  const bool stripHost=hasBattleStrip,autoBattlesHost=hasAutoBattles,melondsHost=isMelonds;
  const bool statusHost=hasStatusBar,perfHost=hasPerf,chipHost=hasSpeedChip,ffAudioHost=hasFfAudio,steadyHost=hasFfSteady;
  const bool penHost=hasPenSpeed,oneTapHost=hasOneTap;
  const bool shadersHost=hasShaders,lookHost=hasLookAround,viewHost=hasCompanionView,resHost=hasDsResolution;
  const bool flightHost=hasFlightArea,shinyHost=hasShinyAlert,raPopupsHost=hasRaPopups;
  const bool hmHost=hasHmFree,capHost=hasLevelCap,evoHost=hasTradeEvo,cheatHost=hasCheats,oddsHost=hasShinyOdds,clockHost=hasGameClock,sceneHost=hasSceneSpeeds,smoothHost=hasSmooth,battleZoomHost=hasBattleZoom;
  const auto raPopupsValueHost=raPopups;
  const auto raPopupsFnHost=raPopupsFn;
  const int filterHost=shaderFilter,gridHost=shaderGrid,viewValueHost=companionView,resValueHost=dsResolution;
  const bool colorsHost=gbaColors,unlitHost=unlitScreen,compShadersHost=companionShaders,lookValueHost=lookAround;
  const bool flightValueHost=flightAnywhere;const int shinyCountHost=shinyCount,shinyGameHost=shinyGame;
  const auto playbackHost=playback;
  const auto playbackFnHost=playbackFn;
  // The host's box moves: the running game's own RAM, kept across the reset below (the Windows / DS cores set them
  // before init).
  const auto boxMoveHost=boxMoveFn, boxMoveToHost=boxMoveToFn;
  const std::string gameIdHost=gameId,folderHost=folder;
  *this=DsCompanionUi{};gameId=gameIdHost;folder=folderHost;hasExpand=expandHost;expandZoom=zoomHost;hasCpuBoost=cpuHost;hasAutoRefill=refillHost;
  hasExpShare=expHost;hasBattleStrip=stripHost;hasAutoBattles=autoBattlesHost;isMelonds=melondsHost;
  hasStatusBar=statusHost;hasPerf=perfHost;hasSpeedChip=chipHost;hasFfAudio=ffAudioHost;hasFfSteady=steadyHost;hasPenSpeed=penHost;hasOneTap=oneTapHost;
  hasShaders=shadersHost;hasLookAround=lookHost;hasCompanionView=viewHost;hasDsResolution=resHost;
  hasFlightArea=flightHost;hasShinyAlert=shinyHost;hasRaPopups=raPopupsHost;
  hasHmFree=hmHost;hasLevelCap=capHost;hasTradeEvo=evoHost;hasCheats=cheatHost;hasShinyOdds=oddsHost;hasGameClock=clockHost;hasSceneSpeeds=sceneHost;hasSmooth=smoothHost;hasBattleZoom=battleZoomHost;
  raPopups=raPopupsValueHost;raPopupsFn=raPopupsFnHost;
  shaderFilter=filterHost;shaderGrid=gridHost;companionView=viewValueHost;dsResolution=resValueHost;
  gbaColors=colorsHost;unlitScreen=unlitHost;companionShaders=compShadersHost;lookAround=lookValueHost;
  flightAnywhere=flightValueHost;shinyCount=shinyCountHost;shinyGame=shinyGameHost;
  playback=playbackHost;playbackFn=playbackFnHost;
  boxMoveFn=boxMoveHost;boxMoveToFn=boxMoveToHost;
  legacyLayoutValue=std::clamp(legacyLayout,0,4);legacyHudValue=legacyHud;settingsDir=directory;
  defaults();layout=legacyLayoutValue;settings.hud=legacyHud;
  if(!directory.empty()){
    const std::string sub=directory+"/"+folder;
    if(mkdir(sub.c_str(),0755)==0 || errno==EEXIST)path=sub+"/settings.ini";
  }
  bool sawZoom=false;
  if(!path.empty() && !gameId.empty()){
    const std::string games=path.substr(0,path.size()-std::strlen("/settings.ini"))+"/games";
    if(mkdir(games.c_str(),0755)==0 || errno==EEXIST)gamePath=games+"/"+gameId+".ini";
  }
  pd_settings_extra_game_keys(dsGameKeys);
  thisGame=!gamePath.empty() && pd_settings_game_this(gamePath.c_str());
  refresh_game_keys();
  const bool loaded=load_settings(sawZoom);
  // A host with EXPAND, on a settings file from before ZOOM (the row is new): EXPAND on, as the host's WIDESCREEN used to
  // force. A file with zoom= keeps whatever ASPECT the player picked, on or off.
  if(hasExpand && (!loaded || !sawZoom))settings.aspect=PD_ASPECT_EXPAND;
  finish_init();
}
void DsCompanionUi::refresh_game_keys(){
  char keys[1024];
  gameKeys.clear();
  if(!gamePath.empty() && pd_settings_game_keys(gamePath.c_str(),keys,sizeof keys)>0)gameKeys=keys;
}
// settings.ini with this game's own values over it (SETTINGS FOR), then the DS core's own keys from the same lines.
bool DsCompanionUi::load_settings(bool& sawZoom){
  sawZoom=false;
  defaults();layout=legacyLayoutValue;settings.hud=legacyHudValue;
  bool loaded=false;
  if(!path.empty()){
    std::string loadPath=path;
    // Only migrate a DS-authored legacy file; never import the GB/GBA settings.
    if(access(path.c_str(),F_OK)!=0){
      const std::string legacy=settingsDir+"/pokedaisy/settings.ini";
      std::ifstream old(legacy);std::string line;
      while(std::getline(old,line))if(line.rfind("ds_layout=",0)==0){loadPath=legacy;break;}
    }
    std::string merged;
    if(!gamePath.empty() && pd_settings_merge_game(loadPath.c_str(),gamePath.c_str(),(path+".game").c_str()))
      merged=loadPath=path+".game";
    loaded=pd_settings_load(&settings,loadPath.c_str());
    if(!loaded){defaults();layout=legacyLayoutValue;settings.hud=legacyHudValue;}
    std::ifstream file(loadPath);std::string line;
    while(std::getline(file,line)){
      auto at=line.find('=');if(at==std::string::npos)continue;
      auto key=line.substr(0,at),text=line.substr(at+1);char* end=nullptr;
      long v=std::strtol(text.c_str(),&end,10);
      if(end==text.c_str() || (*end && *end!='\r') || v<0 || v>8)continue;
      if(key=="ds_layout" && v<DS_LAYOUTS)layout=v;
      if(key=="ds_battles" && v<2)autoBattles=v;
      if(key=="ds_companionbtn" && v<4)companionButton=v;
      if(key=="ds_screenbtn" && v<5)screenButton=v;
      if(key=="ds_hudminimal" && v<2)hudMinimal=v;
      if(key=="ds_battlestrip" && v<2)battleStrip=v;
      if(key=="ds_darkmode" && v<2)darkMode=v;
      if(key=="ds_autorun" && v<2)autoRun=v;
      if(key=="ds_penspeed" && v<3)penSpeed=v;
      if(key=="ds_expshare" && v<3)expShare=v;
      if(key=="ds_shinyodds" && v<PD_SHINY_ODDS_CHOICES)shinyOdds=v;
      if(key=="ds_cpuboost" && v<2)cpuBoost=v;
      if(key=="ds_smooth" && v<2)dsSmooth=v;
      if(key=="ds_battlezoom" && v<3)battleZoom=v;
      if(key=="ds_filter" && v<5)shaderFilter=v;
      if(key=="ds_grid" && v<3)shaderGrid=v;
      if(key=="ds_gbacolors" && v<2)gbaColors=v;
      if(key=="ds_unlit" && v<2)unlitScreen=v;
      if(key=="ds_componshaders" && v<2)companionShaders=v;
      if(key=="ds_lookaround" && v<2)lookAround=v;
      if(key=="ds_companionview" && v<2)companionView=v;
      if(key=="ds_resolution" && v<8)dsResolution=v;
      if(key=="ds_flightanywhere" && v<2)flightAnywhere=v;
      if(key=="ds_shinycount" && v>=0)shinyCount=v;
      if(key=="ds_shinygame" && v>=0)shinyGame=v;
      const auto of_game=[&](const char* name){
        const size_t n=std::strlen(name);
        if(key.compare(0,n,name)!=0 || key.size()==n || key.find_first_not_of("0123456789",n)!=std::string::npos)return -1;
        const int g=std::atoi(key.c_str()+n);
        return g<DS_GAMES?g:-1;
      };
      if(const int g=of_game("ds_clock_");g>=0 && v<4)clockFor[g]=v;
      if(const int g=of_game("ds_season_");g>=0 && v<5)seasonFor[g]=v;
      if(key=="zoom")sawZoom=true;
    }
    if(!merged.empty())std::remove(merged.c_str());
  }
  return loaded;
}
void DsCompanionUi::finish_init(){
  if(companionButton==screenButton)screenButton=(companionButton+1)%4;
  if(hud_id()<0)settings.hudBtn=PD_BTN_NONE;
  settings.tabBar &= dsTabs;
  if (!settings.tabBar) settings.tabBar=dsTabs;
  build_order();
  pd_ui_init(&frame,&settings);pd_ui_init(&options,&settings);
  frame.availableTabs=tabs_of(game);
  options.keepBackdrop=true;
  frame.shoulderTabs=true;
  frame.hudLayoutFixed=true; // hud_ds_draw has one layout
  frame.guideController=true;
  frame.contentCtx=this;frame.content=[](void* ctx,pd_ui* u,pd_canvas* c){static_cast<DsCompanionUi*>(ctx)->draw_body(u,c);};
}
bool DsCompanionUi::save(){
  if(path.empty()){error="Settings storage unavailable";return false;}
  const std::string temp=path+".tmp";
  if(!pd_settings_save(&settings,temp.c_str())){error="Could not save settings";return false;}
  FILE* f=std::fopen(temp.c_str(),"a");bool ok=f;
  if(f){
    ok=std::fprintf(f,"ds_layout=%d\nds_battles=%d\nds_companionbtn=%d\nds_screenbtn=%d\nds_penspeed=%d\nds_battlestrip=%d\nds_hudminimal=%d\nds_darkmode=%d\nds_autorun=%d\nds_expshare=%d\nds_cpuboost=%d\n"
      "ds_filter=%d\nds_grid=%d\nds_gbacolors=%d\nds_unlit=%d\nds_componshaders=%d\nds_lookaround=%d\nds_companionview=%d\nds_resolution=%d\nds_flightanywhere=%d\nds_shinycount=%d\nds_shinygame=%d\nds_shinyodds=%d\nds_smooth=%d\nds_battlezoom=%d\n",
      layout,autoBattles,companionButton,screenButton,penSpeed,battleStrip,hudMinimal,darkMode,autoRun,expShare,cpuBoost?1:0,
      shaderFilter,shaderGrid,gbaColors?1:0,unlitScreen?1:0,companionShaders?1:0,lookAround?1:0,companionView,dsResolution,
      flightAnywhere?1:0,shinyCount,shinyGame,shinyOdds,dsSmooth?1:0,battleZoom)>0;
    for(size_t g=0;g<std::size(clockFor) && ok;g++)
      if(clockFor[g] || seasonFor[g])ok=std::fprintf(f,"ds_clock_%d=%d\nds_season_%d=%d\n",int(g),clockFor[g],int(g),seasonFor[g])>0;
    if(std::fflush(f) || fsync(fileno(f)))ok=false;
    if(std::fclose(f))ok=false;
  }
  if(ok && !gamePath.empty()){
    // SETTINGS FOR: the whole file split between settings.ini and this game's own (pd_settings_store_game).
    ok=pd_settings_store_game(temp.c_str(),path.c_str(),gamePath.c_str(),thisGame);
    std::remove(temp.c_str());
    const bool had=!gameKeys.empty();
    refresh_game_keys();
    if(had!=!gameKeys.empty())build_order(); // RESET THIS GAME comes and goes with the game's own values
    if(ok){error.clear();return true;}
    error="Could not save settings";return false;
  }
  if(ok && pd_rename(temp.c_str(),path.c_str())==0){error.clear();return true;}
  std::remove(temp.c_str());error="Could not save settings";return false;
}
void DsCompanionUi::zoom_next(){
  if(!hasExpand || !expandZoom)return;
  settings.aspect=PD_ASPECT_EXPAND;
  int zoom=settings.zoom;
  if(zoom<0 || zoom>3)zoom=0;
  settings.zoom=(zoom+1)%4;
  save();
}
bool DsCompanionUi::battle_zoom_next(){
  if(!battle_zoom_works())return false;
  battleZoom=(std::clamp(battleZoom,0,2)+1)%3;
  save();
  return true;
}
// NUZLOCKE: one run a game, in pokedaisy-ds/nuzlocke beside the DS settings. The same pd_nuzlocke.c the GBA / GB
// companions use, fed from this core's own save and battle reads.
static const char* nuz_game_key(DsGame game){
  switch(game){
    case DsGame::Platinum:return "platinum";
    case DsGame::Johto:return "johto";
    case DsGame::Black:return "black";
    case DsGame::White:return "white";
    case DsGame::Black2:return "black2";
    case DsGame::White2:return "white2";
    case DsGame::Boundless:return "boundless-black2";
    case DsGame::Diamond:return "diamond";
    case DsGame::Pearl:return "pearl";
    case DsGame::N3ds:return ds_external?ds_external->key():nullptr;
    default:return "ds";
  }
}
// SHINY HUNT: one file a game (HeartGold and SoulSilver apart), beside the DS settings, in the app's HuntLog text.
std::string DsCompanionUi::hunt_file() const{
  if(path.empty())return {};
  const auto slash=path.find_last_of("/\\");
  const std::string dir=slash==std::string::npos?std::string("."):path.substr(0,slash);
  const char* key=game==DsGame::Johto?(soulSilver?"soulsilver":"heartgold"):nuz_game_key(game);
  return dir+"/hunts-"+key;
}
void DsCompanionUi::hunt_load(){
  pd_hunts_reset();
  huntLoaded=true;
  huntGame=int(game)+(soulSilver?DS_GAMES:0);
  const std::string file=hunt_file();
  if(file.empty())return;
  std::ifstream f(file,std::ios::binary);
  if(!f)return;
  std::string text((std::istreambuf_iterator<char>(f)),std::istreambuf_iterator<char>());
  pd_hunt_parse(text.c_str());
}
void DsCompanionUi::hunt_save(){
  if(!huntLoaded || !pd_hunts.dirty)return;
  const std::string file=hunt_file();
  if(file.empty())return;
  pd_hunts.dirty=false;
  static char text[32768];
  const size_t n=pd_hunt_text(text,sizeof text);
  const std::string temp=file+".tmp";
  {std::ofstream f(temp,std::ios::binary|std::ios::trunc);
   if(!f)return;
   f.write(text,std::streamsize(n));
   if(!f){f.close();std::remove(temp.c_str());return;}}
  std::remove(file.c_str());
  if(std::rename(temp.c_str(),file.c_str())!=0)std::remove(temp.c_str());
}
pd_hunt_found DsCompanionUi::hunt_tick(const DsCompanion& s,const pd_snapshot& b,int64_t nowMs){
  if(!hunt_available())return {};
  if(!huntLoaded || huntGame!=int(game)+(soulSilver?DS_GAMES:0))hunt_load();
  // The battle's read in a fight (its foes and live party), else the save's party: RESETS and EGGS watch it.
  pd_snapshot sample{};
  if(b.valid && b.inBattle)sample=b;
  else{
    sample.valid=s.valid;
    for(const auto& m:s.party){
      if(sample.partyCount>=PD_PARTY_SIZE)break;
      auto& p=sample.party[sample.partyCount++];
      p.species=m.species;p.personality=m.personality;p.egg=m.egg;p.shiny=m.shiny;p.level=m.level;
    }
  }
  // A hunt is for a species, in any of its forms.
  for(auto& m:sample.battlers)m.species=ds_base_species(m.species,game);
  for(auto& m:sample.party)if(!m.egg)m.species=ds_base_species(m.species,game);
  const pd_hunt_found found=pd_hunt_sample(&presentation,&sample,true,nowMs);
  hunt_save();
  return found;
}
bool DsCompanionUi::hunt_going(){
  if(!hunt_available())return false;
  if(!huntLoaded || huntGame!=int(game)+(soulSilver?DS_GAMES:0))hunt_load();
  if(pd_hunt_active())return true;
  hunt_save(); // a hunt deleted or ended on the tab
  return false;
}
void DsCompanionUi::hunt_state_loaded(){
  if(!hunt_available() || !huntLoaded)return;
  pd_hunt_state_loaded();
  hunt_save();
}
// The shared HUNT tab and HUD ask pd_species_name / pd_mon_icon_pixels with a game that has no config: the DS game's own
// names (National Dex ids) and the cart's icons answer (pd_species_name_hook, pd_mon_icon_hook).
namespace {
DsGame hookGame=DsGame::Unsupported;
const std::vector<std::vector<uint32_t>>* hookIcons=nullptr;
const char* hook_name(int species){return hookGame==DsGame::Unsupported?nullptr:ds_species(species,hookGame);}
const uint32_t* hook_icon(int species,bool){
  static int cachedSpecies=-1;
  static const std::vector<std::vector<uint32_t>>* cachedFrom=nullptr;
  static uint32_t px[32*32];
  if(!hookIcons || species<1 || size_t(species)>=hookIcons->size() || (*hookIcons)[size_t(species)].size()!=1024)return nullptr;
  if(species!=cachedSpecies || cachedFrom!=hookIcons){
    const auto& src=(*hookIcons)[size_t(species)];
    for(int i=0;i<1024;++i)px[i]=src[size_t(i)]>>24?src[size_t(i)]&0xFFFFFF:0xFF000000u;
    cachedSpecies=species;cachedFrom=hookIcons;
  }
  return px;
}
}
static const std::vector<std::vector<uint32_t>>* itemIcons=nullptr;
static const uint32_t* item_icon(int item){
  static int cached=-1;
  static const void* from=nullptr;
  static uint32_t px[PD_ITEM_ICON*PD_ITEM_ICON];
  if(!itemIcons || item<1 || size_t(item)>=itemIcons->size() || (*itemIcons)[size_t(item)].size()<1024)return nullptr;
  if(item!=cached || from!=itemIcons){
    const auto& art=(*itemIcons)[size_t(item)];
    for(int y=0;y<PD_ITEM_ICON;++y)for(int x=0;x<PD_ITEM_ICON;++x)
      px[y*PD_ITEM_ICON+x]=art[size_t(y*32/PD_ITEM_ICON*32+x*32/PD_ITEM_ICON)];
    cached=item;from=itemIcons;
  }
  return px;
}
void ds_item_icon_hook(const std::vector<std::vector<uint32_t>>* icons){
  itemIcons=icons;pd_item_icon_hook=icons?item_icon:nullptr;
}
void ds_hunt_hooks(DsGame game,const std::vector<std::vector<uint32_t>>* icons){
  hookGame=game;hookIcons=icons;
  const bool on=game!=DsGame::Unsupported;
  pd_species_name_hook=on?hook_name:nullptr;
  pd_mon_icon_hook=on && icons?hook_icon:nullptr;
}
static int nuz_caught(void* ctx,int dex){
  const auto* s=static_cast<const DsCompanion*>(ctx);
  if(!s || !s->dexValid || dex<=0 || size_t(dex)>=s->dexCaught.size())return -1;
  return s->dexCaught[size_t(dex)]?1:0; // by number: 0 is no species
}
void DsCompanionUi::nuz_load(){
  nuzLoaded=true;nuzOn=false;
  pd_nuz_reset(&nuz,nullptr);
  if(nuzDir.empty()){
    if(path.empty())return;
    const auto slash=path.find_last_of("/\\");
    if(slash!=std::string::npos)nuzDir=path.substr(0,slash)+"/nuzlocke";
  }
  if(nuzDir.empty())return;
  if(mkdir(nuzDir.c_str(),0755)!=0 && errno!=EEXIST)return;
  const std::string file=nuzDir+"/"+nuz_game_key(game)+".txt";
  std::ifstream f(file);
  if(!f)return;
  std::string text((std::istreambuf_iterator<char>(f)),std::istreambuf_iterator<char>());
  nuzOn=text.rfind("on\t1",0)==0;
  pd_nuz_run run;
  pd_nuz_decode(&run,text.c_str());
  pd_nuz_reset(&nuz,&run);
}
void DsCompanionUi::nuz_save(){
  if(nuzDir.empty() || !nuzLoaded)return;
  std::string text="on\t"+std::to_string(nuzOn?1:0)+"\n";
  char body[48*1024];
  const size_t n=pd_nuz_encode(&nuz.run,body,sizeof body);
  if(!n)return;
  text.append(body,n);
  const std::string file=nuzDir+"/"+nuz_game_key(game)+".txt",temp=file+".tmp";
  {std::ofstream f(temp,std::ios::binary|std::ios::trunc);
   if(!f)return;
   f.write(text.data(),std::streamsize(text.size()));
   if(!f)return;}
  std::remove(file.c_str());
  if(std::rename(temp.c_str(),file.c_str())!=0)std::remove(temp.c_str());
}
void DsCompanionUi::nuz_tick(const DsCompanion& s,const pd_snapshot& b){
  if(!nuzLoaded)nuz_load();
  if(!nuzOn || !s.valid || game==DsGame::Unsupported)return;
  pd_nuz_sample sample{};
  sample.inBattle=b.valid && b.inBattle;
  sample.trainer=sample.inBattle?(b.isTrainer?1:0):-1;
  sample.area=s.map;
  const char* place=ds_place(s.map,game);
  snprintf(sample.areaName,sizeof sample.areaName,"%s",place?place:"");
  const auto& foe=b.battlers[PD_POS_OPPONENT_LEFT];
  if(foe.species>0){
    sample.foeSpecies=foe.species;
    sample.foeDex=ds_base_species(foe.species,game);
    snprintf(sample.foeName,sizeof sample.foeName,"%s",ds_species(foe.species,game));
  }
  sample.menuUp=sample.inBattle;
  // The battle's party is the live one during a fight (a faint shows there first); the save's is the one after it.
  if(b.valid && b.partyCount>0){
    for(int i=0;i<b.partyCount && i<6;i++){
      const auto& m=b.party[i];
      auto& p=sample.party[sample.partyCount++];
      p.personality=m.personality;p.species=m.species;p.level=m.level;p.hp=m.hp;p.maxHp=m.maxHp;p.egg=m.egg;
      snprintf(p.name,sizeof p.name,"%s",m.nickname[0]?m.nickname:ds_species(m.species,game));
    }
  }else{
    for(const auto& m:s.party){
      if(sample.partyCount>=6)break;
      auto& p=sample.party[sample.partyCount++];
      p.personality=m.personality;p.species=m.species;p.level=m.level;p.hp=m.hp;p.maxHp=m.maxHp;p.egg=m.egg;
      snprintf(p.name,sizeof p.name,"%s",m.nickname.empty()?ds_species(m.species,game):m.nickname.c_str());
    }
  }
  sample.caught=nuz_caught;
  sample.ctx=const_cast<DsCompanion*>(&s);
  pd_nuz_events events{};
  if(pd_nuz_feed(&nuz,&sample,&events))nuz_save();
}
void DsCompanionUi::nuz_action(bool toggle){
  if(toggle){
    nuzOn=!nuzOn;
    nuz_save();
    return;
  }
  struct pd_nuz_run* r=&nuz.run;
  switch((enum pd_nuz_edit)frame.nuzEdit){
    case PD_NUZ_EDIT_OUTCOME:pd_nuz_set_outcome(r,frame.nuzArea,frame.nuzValue);break;
    case PD_NUZ_EDIT_DEAD:{const char* where=snapshot?ds_place(snapshot->map,game):nullptr;
      pd_nuz_set_dead(r,frame.nuzPersonality,frame.nuzSpecies,true,where?where:"");break;}
    case PD_NUZ_EDIT_ALIVE:pd_nuz_set_dead(r,frame.nuzPersonality,frame.nuzSpecies,false,"");break;
    case PD_NUZ_EDIT_NEW_RUN:pd_nuz_new_run(r);break;
    case PD_NUZ_EDIT_DUPES:r->dupes=!r->dupes;break;
    case PD_NUZ_EDIT_WARNINGS:r->warnings=!r->warnings;break;
    default:return;
  }
  nuz_save();
}
bool DsCompanionUi::shiny_wild(bool shiny){
  if(!hasShinyAlert || !settings.shinyAlert)return false;
  if(shiny){
    shinyCount=0;
    save();
    return true;
  }
  if(shinyCount<999999)++shinyCount;
  save();
  return false;
}
void DsCompanionUi::open_areas(const char* romPath){
  frame.areaLent=nullptr;
  areaPane=areaButton=false;
  frame.areaPlace=frame.areaFloor=frame.areaMarker=frame.areaPickShow=frame.areaHeldGroup=-1;
  areas=DsAreaCart::open(romPath,game);
  if(areas)frame.areaLent=&areas->lent;
  build_order();
}
// The place under the map's cursor for its AREA map; -1 = where the player is.
int DsCompanionUi::area_picked()const{
  return !snapshot || (mapX==snapshot->mapX && mapY==snapshot->mapY)?-1:ds_map_place(game,mapX,mapY);
}
bool DsCompanionUi::area_minimap(const DsCompanion& s,const DsMapArt& map,pd_area_minimap* out){
  if(!areas)return false;
  areas->follow(s,map);
  return pd_ui_area_minimap(&frame,nullptr,&areas->at,nullptr,out);
}
// B on MAP: back to MORE, or out of the companion (true).
bool DsCompanionUi::leave_map(){
  if(!frame.moreOpened)return true;
  frame.overlay=PD_OVERLAY_MORE;
  choice=0;
  return false;
}
void DsCompanionUi::set_game(DsGame value,bool soulSilverVersion){
  if(int(value)!=shinyGame){
    shinyGame=int(value);
    shinyCount=0; // another game's hunt count
  }
  game=value;
  soulSilver=soulSilverVersion;
  for3ds=game==DsGame::N3ds;ffSteady=hasFfSteady;
  switch(game){
    case DsGame::Platinum:presentation.title="Pokémon Platinum";break;
    case DsGame::Johto:presentation.title=soulSilver?"Pokémon SoulSilver":"Pokémon HeartGold";break;
    case DsGame::Black:presentation.title="Pokémon Black";break;
    case DsGame::White:presentation.title="Pokémon White";break;
    case DsGame::Black2:presentation.title="Pokémon Black 2";break;
    case DsGame::White2:presentation.title="Pokémon White 2";break;
    case DsGame::Boundless:presentation.title="Pokémon Boundless Black 2";break;
    case DsGame::Diamond:presentation.title="Pokémon Diamond";break;
    case DsGame::Pearl:presentation.title="Pokémon Pearl";break;
    case DsGame::N3ds:presentation.title=ds_external?ds_external->title():nullptr;break;
    default:presentation.title=nullptr;break;
  }
  frame.availableTabs=tabs_of(game);
  if(game==DsGame::Unsupported){
    frame.availableTabs=1<<PD_TAB_PARTY;
    frame.tab=PD_TAB_SETTINGS;
  }
  nuzLoaded=false;
  nuz_load();
  build_order(); // SEASON shows for Black / White and their sequels only
}
unsigned DsCompanionUi::companion_id()const{return buttonIds[companionButton];}
int DsCompanionUi::screen_id()const{return screenButton<4?int(buttonIds[screenButton]):-1;}
int DsCompanionUi::hud_id()const{
  const int id=hudButtonIds[settings.hudBtn];
  return id==int(companion_id()) || id==screen_id() ? -1 : id;
}
int DsCompanionUi::pen_step()const{return penSpeed==0?1:penSpeed==1?3:6;}
int DsCompanionUi::value(int row)const{
  if(row>=Rows)return 0;
  if(row==AchievementPopups)return raPopups.popups?1:0;
  if(row==ProgressPopups)return raPopups.progress?1:0;
  if(row==Ff)return ff?1:0;
  if(row==FfSpeed){
    for(int i=0;i<7;++i)if(ffSpeedValues[i]==playback.ffSpeed)return i;
    return 6;
  }
  if(row==Volume)return std::clamp(playback.volume/10,0,10);
  if(row==Mute)return playback.muted?1:0;
  if(row==Rewind)return playback.rewind?1:0;
  if(row==FfAudio)return hasFfSteady?(settings.ffMusicOff?2:settings.ffMusicSteady?0:1):settings.ffAudio?1:0;
  if(row==StatusBar)return settings.statusBar?1:0;
  if(row==Fps)return settings.showPerf?1:0;
  if(row==SpeedChip)return settings.speedChip?1:0;
  if(row==GameSpeed)return std::clamp(settings.gameSpeed,0,PD_GAME_SPEED_COUNT-1);
  if(row==FfMode)return settings.ffNormal?1:0;
  if(row>=SceneBattle && row<=SceneSurf)return std::clamp(settings.sceneSpeed[row-SceneBattle],0,PD_SCENE_SPEED_COUNT-1);
  if(row==AudioEffects)return settings.audioEffects?1:0;
  if(row==ClickSound)return settings.clickSound?1:0;
  if(row==PokemonPictures)return settings.pokemonPictures?1:0;
  if(row==BattleFocus)return settings.battleFocus?1:0;
  if(row==ItemPopups)return settings.itemPopups?1:0;
  if(row==LightCompanion)return settings.lightCompanion?1:0;
  if(row==Overlay)return std::clamp(settings.overlay,0,2);
  if(row==DsCompanionUi::FontType)return pd_font_type(&settings);
  if(row==DsCompanionUi::AppView)return settings.viewModern?1:0;
  if(row==DsCompanionUi::FontSize)return pd_font_size_index(&settings);
  if(row==SwapScreens)return (second.on?second.swap:settings.swapScreens)?1:0;
  if(row==SingleScreen)return (second.has?second.single:settings.singleScreen)?1:0;
  if(row==DsTouchScreen)return settings.touchStretch?1:0;
  if(row==BattleButtons)return battleStrip?1:0;
  if(row==HideBattleMenu)return settings.hideBattleMenu?1:0;
  if(row==LastBall)return settings.lastBall?1:0;
  if(row==FoeIvs)return settings.showFoeIvs?1:0;
  if(row==GuideHints)return settings.noGuideHints?0:1;
  if(row==MapOpensOn)return std::clamp(settings.mapOpensOn,0,2);
  if(row==MapItems)return settings.mapItems?1:0;
  if(row==BossRetry)return settings.bossRetry?1:0;
  if(row==LowHpBeep)return settings.lowHpBeep?1:0;
  if(row==NoHms)return settings.noHms?1:0;
  if(row==LevelCap)return settings.levelCap?1:0;
  if(row==TradeEvos)return settings.tradeEvos?1:0;
  if(row==Cheats)return settings.cheats?1:0;
  if(row==TabAnimations)return settings.tabAnimations?1:0;
  if(row==JumpBattle)return settings.jumpBattle?1:0;
  if(row==Aspect)return settings.aspect==PD_ASPECT_ORIGINAL?0:1;
  if(row==Zoom)return std::clamp(settings.zoom,0,3);
  if(row==AutoZoom)return settings.autoZoom?1:0;
  if(row==Wild)return settings.wildOff?0:1;
  if(row==AutoRefill)return settings.autoRefill?1:0;
  if(row==ExpShare)return std::clamp(expShare,0,2);
  if(row==ShinyOdds)return std::clamp(shinyOdds,0,PD_SHINY_ODDS_CHOICES-1);
  if(row==GameClock)return std::clamp(game_clock(),0,3);
  if(row==Season)return std::clamp(game_season(),0,4);
  if(row==CpuBoost)return cpuBoost?1:0;
  if(row==DsSmooth)return dsSmooth?1:0;
  if(row==BattleZoom)return std::clamp(battleZoom,0,2);
  if(row==BattleHints)return settings.hideHints?0:1;
  if(row==BattleView)return settings.battleView?1:0;
  if(row==FlightArea)return flightAnywhere?1:0;
  if(row==ShinyAlert)return settings.shinyAlert?1:0;
  if(row==OneTap)return settings.oneTapMoves?1:0;
  if(row==BattleStyle)return settings.battleGen5?1:0;
  if(row==HudButton)return settings.hudBtn;
  if(row==HudSize)return settings.hudSize;
  if(row==DarkMode)return darkMode;
  if(row==Shaders)return std::clamp(shaderFilter,0,4);
  if(row==ShaderGrid)return std::clamp(shaderGrid,0,2);
  if(row==GbaColors)return gbaColors?1:0;
  if(row==UnlitScreen)return unlitScreen?1:0;
  if(row==CompanionShaders)return companionShaders?1:0;
  if(row==DsResolution)return std::clamp(dsResolution,0,7);
  if(row==LookAround)return lookAround?1:0;
  if(row==CompanionView)return companionView?1:0;
  if(row==AutoRun)return autoRun;
  if(row==HudMinimal)return hudMinimal;
  if(row==HudMap)return !(settings.hudHidden&(1<<PD_HUD_MAP));
  if(row==HudBalls||row==HudRepel)return !(settings.hudHidden&(1<<(row==HudBalls?PD_HUD_BALLS:PD_HUD_REPEL)));
  if(row==InstantText)return settings.instantText?1:0;
  if(row==ReusableTms)return settings.reusableTms?1:0;
  if(row==Nuzlocke)return nuzOn?1:0;
  if(row==BattleInfo)return settings.noBattleInfo?0:1;
  if(row==ResumeGames)return settings.autoResume?1:0;
  if(row==Tips)return settings.tips?1:0;
  if(row==Language)return settings.language<0?0:settings.language+1;
  if(row==Theme)return 0;
  if(row==CompanionLook)return settings.myThemeInGame?0:1;
  return row==Layout?layout:row==Battles?autoBattles:row==Hud?settings.hud:
    row==CompanionButton?companionButton:row==ScreenButton?screenButton:row==PenSpeed?penSpeed:row==QuickStyle?settings.quickGrid:row==BattleStrip?battleStrip:0;
}
// The value each row shows, including the app's rows the desktop core can only mark N/A. The GAME rows are facts, not
// switches: they show what SETTINGS' header used to.
std::string DsCompanionUi::value_text(int row)const{
  if(row>=Rows)return frontValue[row-Rows].empty()?">":frontValue[row-Rows];
  char buf[64];
  switch(row){
    case GameTitle:return presentation.title?presentation.title:"-";
    case GamePlace:return snapshot&&snapshot->valid?ds_place(snapshot->map,game):"-";
    case GameMoney:pd_ui_format_money(snapshot&&snapshot->valid?snapshot->money:-1,buf,sizeof buf);return buf;
    case GameHost:return "PokeDaisy core";
    case SettingsFor:return thisGame?"THIS GAME":"ALL GAMES";
    case ResetGame:return "...";
    case Ff:return ffFn?(ff?"ON":"OFF"):"N/A";
    case FfSpeed:return ffSpeedNames[value(FfSpeed)];
    case GameSpeed:return PD_GAME_SPEEDS[std::clamp(settings.gameSpeed,0,PD_GAME_SPEED_COUNT-1)];
    case FfMode:return settings.ffNormal?"NORMAL":"SMART";
    case SceneBattle:case SceneText:case SceneMenu:case SceneBike:case SceneSurf:
      return hasSceneSpeeds?PD_SCENE_SPEEDS[std::clamp(settings.sceneSpeed[row-SceneBattle],0,PD_SCENE_SPEED_COUNT-1)]:"N/A";
    case SpeedOptions:case DisplayOptions:case Tweaks:case BattlePage:return ""; // a page: its chevron says so
    case QolPage:{
      // How many helpers are in use: anything but the game's own way (the app's qolInUse; N/A and OFF don't count).
      int on=0;
      for(const auto r:qolNow){
        const std::string v=value_text(r);
        const char* own=r==Wild||r==LowHpBeep||r==FieldPoison?"ON":r==ShinyOdds?"NORMAL":r==GameClock||r==Season?"REAL":"OFF";
        if(v!="N/A" && v!=own && !muted_row(r))on++;
      }
      char n[8],buf[32];std::snprintf(n,sizeof n,"%d",on);
      return PD_TRF1(buf,"{0} ON",n);
    }
    case AudioEffects:return settings.audioEffects?"ON":"OFF";
    case ClickSound:return settings.clickSound?"ON":"OFF";
    case PokemonPictures:return settings.pokemonPictures?"SHOWN":"HIDDEN";
    case BattleFocus:return settings.battleFocus?"ON":"OFF";
    case ItemPopups:return settings.itemPopups?"ON":"OFF";
    case LightCompanion:return settings.lightCompanion?"ON":"OFF";
    case Overlay:return overlayNames[std::clamp(settings.overlay,0,2)];
    case FontType:return PD_FONT_TYPE_NAMES[pd_font_type(&settings)];
    case AppView:return viewNames[settings.viewModern?1:0];
    case FontSize:return pd_font_size_name(&settings);
    case SwapScreens:
    case SingleScreen:return value(row)?"ON":"OFF";
    case DsTouchScreen:return settings.touchStretch?"STRETCH":"ORIGINAL";
    case LastBall:return settings.lastBall?"ON":"OFF";
    case FoeIvs:return settings.showFoeIvs?"ON":"OFF";
    case GuideHints:return settings.noGuideHints?"OFF":"ON";
    case MapOpensOn:return mapOpensNames[value(row)];
    case MapItems:return settings.mapItems?"ON":"OFF";
    case BossRetry:return settings.bossRetry?"ON":"OFF";
    case LowHpBeep:return settings.lowHpBeep?"ON":"OFF";
    case NoHms:return hasHmFree?(settings.noHms?"ON":"OFF"):"N/A";
    case TradeEvos:return hasTradeEvo?(settings.tradeEvos?"ON":"OFF"):"N/A";
    case Cheats:return hasCheats?(settings.cheats?"ON":"OFF"):"N/A";
    case ShinyOdds:return hasShinyOdds?shinyOddsNames[std::clamp(shinyOdds,0,PD_SHINY_ODDS_CHOICES-1)]:"N/A";
    case GameClock:return hasGameClock?clockNames[std::clamp(game_clock(),0,3)]:"N/A";
    case Season:return hasGameClock?seasonNames[std::clamp(game_season(),0,4)]:"N/A";
    case LevelCap:
      if(!hasLevelCap)return "N/A";
      if(!settings.levelCap)return "OFF";
      if(levelCapNow<1)return "ON";
      std::snprintf(buf,sizeof buf,"LV %d",levelCapNow);return buf;
    case TabAnimations:return "N/A";
    case JumpBattle:return settings.jumpBattle?"ON":"OFF";
    case BattleButtons:return hasBattleStrip?(battleStrip?"ON":"OFF"):"N/A";
    case HideBattleMenu:return "N/A";
    case GameButtons:case Hotkeys:return "IN MENU";
    case DsCore:return isMelonds?"MELONDS":"DSPERATE";
    case Rewind:return playback.rewind?"ON":"OFF";
    case Volume:snprintf(buf,sizeof buf,"%d%%",std::clamp(playback.volume,0,100));return buf;
    case Mute:return playback.muted?"ON":"OFF";
    case FfAudio:return hasFfSteady?ffMusicNames[value(FfAudio)]:hasFfAudio?(settings.ffAudio?"ON":"OFF"):"N/A";
    case StatusBar:return hasStatusBar?(settings.statusBar?"ON":"OFF"):"N/A";
    case Shaders:return hasShaders?filterNames[std::clamp(shaderFilter,0,4)]:"N/A";
    case ShaderGrid:return hasShaders?gridNames[std::clamp(shaderGrid,0,2)]:"N/A";
    case GbaColors:return hasShaders?(gbaColors?"ON":"OFF"):"N/A";
    case UnlitScreen:return hasShaders?(unlitScreen?"ON":"OFF"):"N/A";
    case CompanionShaders:return hasShaders?(companionShaders?"ON":"OFF"):"N/A";
    case DsResolution:return hasDsResolution?resolutionNames[std::clamp(dsResolution,0,7)]:"N/A";
    case LookAround:return hasLookAround?(lookAround?"ON":"OFF"):"N/A";
    case CompanionView:return hasCompanionView?companionViewNames[companionView?1:0]:"N/A";
    case Fps:return hasPerf?(settings.showPerf?"ON":"OFF"):"N/A";
    case SpeedChip:return hasSpeedChip?(settings.speedChip?"ON":"OFF"):"N/A";
    case FlightArea:return hasFlightArea?flightAreaNames[flightAnywhere?1:0]:"N/A";
    case ShinyAlert:
      if(!hasShinyAlert)return "N/A";
      if(!settings.shinyAlert)return "OFF";
      snprintf(buf,sizeof buf,"ON %d",shinyCount);return buf;
    case AchievementPopups:return hasRaPopups?(raPopups.popups?"ON":"OFF"):"N/A";
    case ProgressPopups:return hasRaPopups?(raPopups.progress?"ON":"OFF"):"N/A";
    case Layout:return layoutNames[std::clamp(layout,0,DS_LAYOUTS-1)];
    case Battles:return autoBattles?"ON":"OFF";
    case Hud:return settings.hud?"ON":"OFF";
    case CompanionButton:return buttonNames[companionButton];
    case ScreenButton:return buttonNames[screenButton];
    case PenSpeed:return hasPenSpeed?speedNames[penSpeed]:"N/A";
    case QuickStyle:return settings.quickGrid?"GRID":"RING";
    case OneTap:return hasOneTap?(settings.oneTapMoves?"ON":"OFF"):"N/A";
    case Reset:return "...";
    case BattleStrip:return battleStrip?"ON":"OFF";
    case HudMinimal:return hudMinimal?"ON":"OFF";
    case HudBalls:return value(HudBalls)?"ON":"OFF";
    case HudRepel:return value(HudRepel)?"ON":"OFF";
    case HudMap:return value(HudMap)?"ON":"OFF";
    case DarkMode:return darkMode?"ON":"OFF";
    case AutoRun:return game==DsGame::Unsupported?"N/A":autoRun?"ON":"OFF";
    case TabBar:return (settings.tabBar&dsTabs)==dsTabs?"NONE HIDDEN":"OPEN";
    case MoreTabs:return game==DsGame::Unsupported?"N/A":"EDIT";
    case HudButton:return hudButtonNames[settings.hudBtn];
    case HudSize:return hudSizeNames[std::clamp(settings.hudSize,0,PD_HUD_SIZES-1)];
    case Aspect:return settings.aspect==PD_ASPECT_ORIGINAL?"ORIGINAL":"EXPAND";
    case Zoom:return for3ds?zoom3dsNames[std::clamp(settings.zoom,0,2)]:zoomNames[std::clamp(settings.zoom,0,3)];
    case AutoZoom:return settings.autoZoom?"ON":"OFF";
    case InstantText:return !gen4_patches()?"N/A":settings.instantText?"ON":"OFF";
    case ReusableTms:return !gen4_patches()?"N/A":settings.reusableTms?"ON":"OFF";
    case Theme:return pd_theme_current(&settings)->label;
    case CompanionLook:return settings.myThemeInGame?"MY THEME":"GAME COLORS";
    case Nuzlocke:return nuzOn?"ON":"OFF";
    case BattleInfo:return settings.noBattleInfo?"OFF":"ON";
    case Language:return pd_lang_label(settings.language,buf,sizeof buf);
    case Wild:return game==DsGame::Unsupported?"N/A":settings.wildOff?"OFF":"ON";
    case AutoRefill:return game==DsGame::Unsupported?"N/A":settings.autoRefill?"ON":"OFF";
    case ExpShare:return game==DsGame::Unsupported?"N/A":expShareNames[std::clamp(expShare,0,2)];
    case CpuBoost:return cpuBoost?"ON":"OFF";
    case DsSmooth:return hasSmooth?(dsSmooth?"ON":"OFF"):"N/A";
    case BattleZoom:return battle_zoom_works()?battleZoomNames[std::clamp(battleZoom,0,2)]:"N/A";
    case BattleHints:return settings.hideHints?"OFF":"ON";
    case BattleView:return settings.battleView?"INFO":"BUTTONS";
    case BattleStyle:return settings.battleGen5?"GEN 5":"GEN 4";
    case TmVersion:return PD_DESKTOP_VERSION;
    case ResumeGames:return hasAppPrefs?(settings.autoResume?"ON":"OFF"):"N/A";
    case Tips:return hasAppPrefs?(settings.tips?"ON":"OFF"):"N/A";
    case Discord:case SendBugReport:case Help:return hasLinks?"OPEN":"N/A";
    default:return "N/A";
  }
}
void DsCompanionUi::push_playback(){
  if(playbackFn)playbackFn(playback,true);
}
void DsCompanionUi::sync_app_prefs(){
  hasAppPrefs=false;
  if(!appPrefsFn)return;
  DsAppPrefs p;
  if(appPrefsFn(p,false)){
    hasAppPrefs=true;
    settings.autoResume=p.resume;
    settings.tips=p.tips;
  }
}
void DsCompanionUi::push_app_prefs(){
  if(!hasAppPrefs || !appPrefsFn)return;
  DsAppPrefs p{settings.autoResume,settings.tips};
  appPrefsFn(p,true);
}
void DsCompanionUi::apply(int row,int v){
  if(row==Ff){bool on=v!=0;if(ffFn && ffFn(on,true))ff=on;}
  else if(row==FfSpeed){playback.ffSpeed=ffSpeedValues[std::clamp(v,0,6)];push_playback();}
  else if(row==Volume){playback.volume=std::clamp(v,0,10)*10;push_playback();}
  else if(row==Mute){playback.muted=v!=0;push_playback();}
  else if(row==Rewind){playback.rewind=v!=0;push_playback();}
  else if(row==FfAudio && hasFfSteady){settings.ffMusicOff=v==2;if(v!=2)settings.ffMusicSteady=v==0;}
  else if(row==FfAudio)settings.ffAudio=v!=0;
  else if(row==StatusBar)settings.statusBar=v!=0;
  else if(row==Shaders){if(!hasShaders)return;shaderFilter=std::clamp(v,0,4);}
  else if(row==ShaderGrid){if(!hasShaders)return;shaderGrid=std::clamp(v,0,2);}
  else if(row==GbaColors){if(!hasShaders)return;gbaColors=v!=0;}
  else if(row==UnlitScreen){if(!hasShaders)return;unlitScreen=v!=0;}
  else if(row==CompanionShaders){if(!hasShaders)return;companionShaders=v!=0;}
  else if(row==DsResolution){if(!hasDsResolution)return;dsResolution=std::clamp(v,0,7);}
  else if(row==LookAround){if(!hasLookAround)return;lookAround=v!=0;}
  else if(row==CompanionView){if(!hasCompanionView)return;companionView=std::clamp(v,0,1);}
  else if(row==FlightArea){if(!hasFlightArea)return;flightAnywhere=v!=0;}
  else if(row==ShinyAlert){
    if(!hasShinyAlert)return;
    if(v && !settings.shinyAlert)shinyCount=0; // the app starts a hunt at 0
    settings.shinyAlert=v!=0;
  }
  else if(row==AchievementPopups || row==ProgressPopups){
    if(!hasRaPopups || !raPopupsFn)return;
    DsRaPopups next=raPopups;
    if(row==AchievementPopups)next.popups=v!=0;else next.progress=v!=0;
    if(raPopupsFn(next,true))raPopups=next;
  }
  else if(row==Fps)settings.showPerf=v!=0;
  else if(row==SpeedChip)settings.speedChip=v!=0;
  else if(row==GameSpeed){settings.gameSpeed=std::clamp(v,0,PD_GAME_SPEED_COUNT-1);playback.gameSpeed=settings.gameSpeed;push_playback();}
  else if(row==Aspect){settings.aspect=v?PD_ASPECT_EXPAND:PD_ASPECT_ORIGINAL;build_order();}
  else if(row==Zoom)settings.zoom=v;
  else if(row==AutoZoom)settings.autoZoom=v!=0;
  else if(row==Wild)settings.wildOff=v==0;
  else if(row==AutoRefill)settings.autoRefill=v!=0;
  else if(row==ExpShare)expShare=std::clamp(v,0,2);
  else if(row==ShinyOdds){if(!hasShinyOdds)return;shinyOdds=std::clamp(v,0,PD_SHINY_ODDS_CHOICES-1);}
  else if(row==GameClock){if(!hasGameClock)return;clockFor[int(game)]=std::clamp(v,0,3);}
  else if(row==Season){if(!hasGameClock || !ds_unova(game))return;seasonFor[int(game)]=std::clamp(v,0,4);}
  else if(row==CpuBoost)cpuBoost=v!=0;
  else if(row==DsSmooth){if(!hasSmooth)return;dsSmooth=v!=0;}
  else if(row==BattleZoom){if(!battle_zoom_works())return;battleZoom=std::clamp(v,0,2);}
  else if(row==BattleHints)settings.hideHints=v==0;
  else if(row==BattleView)settings.battleView=v?1:0;
  else if(row==OneTap){if(!hasOneTap)return;settings.oneTapMoves=v!=0;}
  else if(row==BattleStyle)settings.battleGen5=v!=0;
  else if(row==Layout){layout=v;++displayRevision;}
  else if(row==Battles)autoBattles=v;
  else if(row==Hud)settings.hud=v;
  else if(row==CompanionButton){
    if(int(buttonIds[v])==hud_id()){error="Button already controls HUD";return;}
    if(screenButton==v)screenButton=companionButton;
    companionButton=v;
  }
  else if(row==ScreenButton){
    if(companionButton==v){error="Button already opens companion";return;}
    if(v<4 && int(buttonIds[v])==hud_id()){error="Button already controls HUD";return;}
    screenButton=v;
  }
  else if(row==HudButton){
    if(v!=PD_BTN_NONE && (hudButtonIds[v]==int(companion_id()) || hudButtonIds[v]==screen_id())){
      error="Button already opens companion or switches screens";return;
    }
    settings.hudBtn=v;
  }
  else if(row==PenSpeed){if(!hasPenSpeed)return;penSpeed=v;}
  else if(row==QuickStyle)settings.quickGrid=v;
  else if(row==BattleStrip)battleStrip=v;
  else if(row==InstantText){
    if(!gen4_patches()){error="Instant Text is for the Gen 4 DS games";return;}
    settings.instantText=v!=0;
  }
  else if(row==ReusableTms){
    if(!gen4_patches()){error="Reusable TMs are for the Gen 4 DS games";return;}
    settings.reusableTms=v!=0;
  }
  else if(row==Nuzlocke){nuzOn=v!=0;nuz_save();}
  else if(row==ResumeGames){settings.autoResume=v!=0;push_app_prefs();}
  else if(row==Tips){settings.tips=v!=0;push_app_prefs();}
  else if(row==BattleInfo){settings.noBattleInfo=v==0;build_order();}
  else if(row==Language)settings.language=v==0?PD_LANG_AUTO:v-1;
  else if(row==CompanionLook)settings.myThemeInGame=v==0; // IN GAME: GAME COLORS (1) / MY THEME (0)
  else if(row==Theme){
    // The available themes in the app's order (the seasonal ones only in their window).
    std::array<int,64> ids{};int n=0;
    const time_t now=time(nullptr);
    for(int i=0;i<pd_theme_count && n<64;i++)if(pd_theme_available(&pd_themes[i],now))ids[n++]=pd_themes[i].id;
    if(n){int at=0;for(int i=0;i<n;i++)if(ids[i]==settings.theme)at=i;
      const int next=ids[(at+(v?1:0))%n];
      const struct pd_theme* old=pd_theme_current(&settings);
      for(int i=0;i<pd_theme_count;i++)if(pd_themes[i].id==next && pd_themes[i].seasonal && old && !old->seasonal)
        settings.themeBefore=old->id;
      settings.theme=next;}
  }
  else if(row==HudMinimal)hudMinimal=v;
  else if(row==HudSize)settings.hudSize=v;
  else if(row==DarkMode){darkMode=v;settings.darkAuto=false;} // a pick of its own: no longer the system's
  else if(row==AutoRun){
    if(game==DsGame::Unsupported){error="Auto-Run unavailable for this ROM";return;}
    autoRun=v;
  }
  else if(row==HudMap)settings.hudHidden^=1<<PD_HUD_MAP;
  else if(row==HudBalls||row==HudRepel)settings.hudHidden^=1<<(row==HudBalls?PD_HUD_BALLS:PD_HUD_REPEL);
  else if(row==FfMode)settings.ffNormal=v!=0;
  else if(row>=SceneBattle && row<=SceneSurf){if(!hasSceneSpeeds)return;settings.sceneSpeed[row-SceneBattle]=std::clamp(v,0,PD_SCENE_SPEED_COUNT-1);}
  else if(row==AudioEffects)settings.audioEffects=v!=0;
  else if(row==ClickSound)settings.clickSound=v!=0;
  else if(row==PokemonPictures)settings.pokemonPictures=v!=0;
  else if(row==BattleFocus)settings.battleFocus=v!=0;
  else if(row==ItemPopups)settings.itemPopups=v!=0;
  else if(row==LightCompanion)settings.lightCompanion=v!=0;
  else if(row==Overlay)settings.overlay=std::clamp(v,0,2);
  else if(row==FontType)pd_font_type_pick(&settings,std::clamp(v,0,PD_FONT_TYPES-1));
  else if(row==AppView)pd_view_pick(&settings,v!=0);
  else if(row==FontSize)settings.fontSize=PD_FONT_SIZE_PERCENT[std::clamp(v,0,PD_FONT_SIZES-1)];
  else if(row==SwapScreens){if(second.on)second.wantSwap=v!=0;else settings.swapScreens=v!=0;++displayRevision;}
  else if(row==SingleScreen){if(second.has)second.wantSingle=v!=0;else settings.singleScreen=v!=0;++displayRevision;}
  else if(row==DsTouchScreen){settings.touchStretch=v!=0;++displayRevision;}
  else if(row==BattleButtons){if(!hasBattleStrip)return;battleStrip=v!=0;++displayRevision;}
  else if(row==HideBattleMenu){if(!hasBattleStrip)return;settings.hideBattleMenu=v!=0;}
  else if(row==LastBall)settings.lastBall=v!=0;
  else if(row==FoeIvs)settings.showFoeIvs=v!=0;
  else if(row==GuideHints)settings.noGuideHints=v==0;
  else if(row==MapOpensOn){
    settings.mapOpensOn=v;frame.areaPickShow=-1; // the pick for this place gives way to it, as in the app
  }
  else if(row==MapItems)settings.mapItems=v!=0;
  else if(row==BossRetry)settings.bossRetry=v!=0;
  else if(row==LowHpBeep)settings.lowHpBeep=v!=0;
  else if(row==NoHms){if(!hasHmFree)return;settings.noHms=v!=0;}
  else if(row==LevelCap){if(!hasLevelCap)return;settings.levelCap=v!=0;}
  else if(row==TradeEvos){if(!hasTradeEvo)return;settings.tradeEvos=v!=0;}
  else if(row==Cheats){if(!hasCheats)return;settings.cheats=v!=0;}
  else if(row==TabAnimations)settings.tabAnimations=v!=0;
  else if(row==JumpBattle)settings.jumpBattle=v!=0;
  else if(row==Reset && v){
    defaults();
    // RESET SETTINGS puts every DS row back too: the shader look, RESOLUTION, LOOK AROUND, COMPANION VIEW, the
    // stylus speed, EXP SHARE / CPU BOOST, FLIGHT AREA and SHINY ALERT's count (the host's capabilities stay).
    shaderFilter=0;shaderGrid=1;gbaColors=false;unlitScreen=false;companionShaders=true;lookAround=true;
    companionView=0;dsResolution=0;flightAnywhere=false;shinyCount=0;shinyGame=int(game);
    push_app_prefs(); // RESET puts the host's RESUME GAMES / TIPS back too
    playback.gameSpeed=settings.gameSpeed;push_playback(); // and the host's GAME SPEED
    build_order();++displayRevision;frame.settings=&settings;options.settings=&settings;
  }
  save();
}

int DsCompanionUi::page_with(int row,int& at){
  const int page=page_of_row(row);
  if(page==SubNone)return SubNone;
  const auto& rows=page==SubQol?qolNow:battleNow;
  const auto found=std::find(rows.begin(),rows.end(),row);
  at=int(found-rows.begin());
  return found==rows.end()?int(SubNone):page;
}
/* The settings list: the app's nine groups in its order. ASPECT / ZOOM / AUTO ZOOM IN show on a host with EXPAND, and
 * the DS-only host rows follow the game's own flags. Rebuilt when ASPECT changes and on load. */
void DsCompanionUi::build_order(){
  order.clear();
  int lastGroup=-1;
  // SETTINGS FOR: THIS GAME lists only the rows a game can keep its own value of (the app's GameSettings).
  const bool filtering=!gamePath.empty() && thisGame;
  if(!gamePath.empty()){
    order.push_back(SettingsFor);
    if(!gameKeys.empty())order.push_back(ResetGame);
    lastGroup=GAME;
  }
  bool listed[GROUPS]={};
  qolNow.clear();battleNow.clear();
  bool openerIn[2]={};
  auto fronts=[&](int group){
    if(group<0 || filtering)return;
    listed[group]=true;
    for(int i=0;i<frontCount;++i){
      if(frontGroup[i]=="END" || front_group(frontGroup[i])!=group)continue;
      // FF SPEED and REWIND are rows of this list already, over the same host settings.
      if(playbackFn && (frontLabel[i]=="FF SPEED" || frontLabel[i]=="REWIND"))continue;
      order.push_back(Row(Rows+i));
    }
  };
  for(const Row row:defaultOrder){
    if(row==Aspect && !hasExpand)continue;
    if((row==AppView||row==FontSize) && !pd_modern_installed())continue;
    if((row==Zoom||row==AutoZoom) && (!hasExpand||!expandZoom||settings.aspect==PD_ASPECT_ORIGINAL))continue;
    if(row==Battles && !hasAutoBattles)continue;
    if(row==BattleStrip && !hasBattleStrip)continue;
    if(row==CpuBoost && !hasCpuBoost)continue;
    if(row==AutoRefill && !hasAutoRefill)continue;
    if(row==ExpShare && !hasExpShare)continue;
    if(game==DsGame::N3ds && not_for_3ds(row))continue;
    if((row==MapOpensOn || row==MapItems) && !areas)continue;
    if(row==Season && !ds_unova(game))continue; // the seasons are Black / White's and their sequels'
    if(row==FlightArea && !hasFlightArea)continue;
    if(row==ShinyAlert && !hasShinyAlert)continue;
    if((row==ShaderGrid || row==GbaColors || row==UnlitScreen || row==CompanionShaders) && !hasShaders)continue;
    if((row==BattleHints || row==BattleView) && settings.noBattleInfo)continue;
    if(filtering && !row_key(row))continue;
    const int group=group_of(row);
    if(group!=lastGroup){fronts(group);lastGroup=group;}
    // A page's rows (QUALITY OF LIFE, BATTLE) leave HOME for one row that opens the page, where the first of them was.
    // SETTINGS FOR's THIS GAME keeps its short list as it is.
    const int page=filtering?int(SubNone):page_of_row(row);
    if(page!=SubNone){
      (page==SubQol?qolNow:battleNow).push_back(row);
      bool& in=openerIn[page==SubQol?0:1];
      if(!in){in=true;order.push_back(page==SubQol?QolPage:BattlePage);}
      continue;
    }
    order.push_back(row);
  }
  for(int group=0;group<GROUPS;++group)if(!listed[group])fronts(group); // a group with none of our own rows
  // CLOSE GAME: the very end of the list, as in the app.
  if(!filtering)for(int i=0;i<frontCount;++i)if(frontGroup[i]=="END")order.push_back(Row(Rows+i));
  if(std::find(order.begin(),order.end(),setting)==order.end() && page_of_row(setting)==SubNone)
    setting=order.empty()?int(GameTitle):int(order.front());
}
void DsCompanionUi::set_front_rows(int count,const char (*labels)[24],const char (*values)[24],const char (*groups)[16]){
  count=std::clamp(count,0,FrontMax);
  bool changed=count!=frontCount;
  frontCount=count;
  for(int i=0;i<count;++i){
    if(frontLabel[i]!=labels[i] || frontGroup[i]!=groups[i])changed=true;
    frontLabel[i]=labels[i];frontValue[i]=values[i];frontGroup[i]=groups[i];
  }
  if(changed)build_order();
}
void DsCompanionUi::open_front_rows(){
  frame.tab=PD_TAB_SETTINGS;frame.overlay=PD_OVERLAY_NONE;picker=-1;subPage=SubNone;
  if(frontCount>0)setting=Rows;
}
void DsCompanionUi::draw_settings(pd_canvas* c){
  if(!snapshot)return;
  if(ffFn)ffFn(ff,false);
  if(raPopupsFn)raPopupsFn(raPopups,false);
  if(subPage!=SubNone){
    int count=0;const Companion::Row* rows=page_rows(subPage,count);
    pd_option_row list[32]{};std::vector<std::string> text;
    text.reserve(size_t(count));
    for(int i=0;i<count;++i)text.push_back(value_text(rows[i]));
    for(int i=0;i<count;++i)list[i]={pd_tr(label_of(rows[i])),pd_tr(text[size_t(i)].c_str()),nullptr};
    pd_option_source source{pd_tr(page_title(subPage)),list,count,0};
    options.optionSource=&source;options.optionSelected=std::clamp(subRow,0,std::max(0,count-1));
    options.optionRailWidth=0;options.hitCount=0;
    pd_ui_options_view(&options,c,&presentation,&battle);options.optionSource=nullptr;
    ds_touch_view(&hits,&options);
    return;
  }
  std::vector<std::string> values;
  values.reserve(order.size());
  for(const int row:order)values.push_back(value_text(row));
  pd_option_row rows[Rows+FrontMax]{};
  int n=0,selectedIndex=-1;
  int lastGroup=-1;
  for(size_t i=0;i<order.size();++i){
    const int row=order[i];
    if(row==setting){options.optionSelected=n;selectedIndex=n;}
    const int group=row>=Rows?front_group(frontGroup[row-Rows]):group_of(row);
    const bool groupStart=group>=0 && group!=lastGroup;
    const char* label=row>=Rows?frontLabel[row-Rows].c_str():label_of(row);
    // A row this game has its own value of gets the mark (SETTINGS FOR).
    const char* key=row<Rows?row_key(row):nullptr;
    const bool own=key && !gameKeys.empty() && gameKeys.find(std::string(" ")+key+" ")!=std::string::npos;
    const bool opens=row==SpeedOptions||row==DisplayOptions||row==Tweaks||row==QolPage||row==BattlePage;
    rows[n++]={pd_tr(label),pd_tr(values[i].c_str()),groupStart?pd_tr(groupNames[group]):nullptr,false,own,opens};
    if(group>=0)lastGroup=group;
  }
  // A click on the rail opens that group at the top, rather than only bringing its first row into view.
  if(jumpGroup>=0 && selectedIndex>=0){
    int y=0;
    for(int i=0;i<selectedIndex;++i)y+=ROW_H+(rows[i].group?3+ROW_H:0);
    options.settingsScroll=y;
  }
  jumpGroup=-1;
  pd_option_source source{pd_tr("SETTINGS"),rows,n,0};
  options.optionSource=&source;
  options.optionRailWidth=88;
  options.hitCount=0;
  pd_ui_options_view(&options,c,&presentation,&battle);options.optionSource=nullptr;
  ds_touch_view(&hits,&options);
  // The groups down the left, like the app's SETTINGS rail (GAME / FF / SPEED / SOUND / GAMEPLAY / SCREENS / LOOK /
  // COMPANION / CONTROLS / APP). The row's own group (group_of) is the one the rail marks.
  const int gy0=3,gh=23;
  for(int i=0;i<GROUPS;i++){
    const int gy=gy0+i*gh;
    const int openGroup=setting>=Rows?front_group(frontGroup[setting-Rows]):group_of(setting);
    const bool open=openGroup==i;
    pd_title_box(c,4,gy,84,gh-1,open?PD_TITLE_FILL:PD_LIST_FILL);
    pd_text_fit(c,10,pd_text_y(gy,gh-1),76,pd_tr(groupNames[i]),open?PD_VALUE:PD_TITLE_TEXT,open?PD_VALUE_SHADOW:PD_TITLE_SHADOW);
    ds_touch_add(&hits,4,gy,84,gh-1,HIT_SETTINGS_GROUP+i);
  }
}
// The same cell in the other half of a map drawn half at a time (DsMapViewport::half).
static int other_half(const DsMapArt& art,int x){
  const int cells=art.width/16;
  x=std::max(x,0);
  return x>=cells?x-cells:x+cells;
}
const std::vector<int>* DsCompanionUi::dex_order() const{
  if(dexArt.regional.empty() || !snapshot)return nullptr;
  if(dexMode>=0)return dexMode?nullptr:&dexArt.regional;
  if(snapshot->nationalDex)return nullptr;
  if(ds_unova(game)){
    // Android infers the National Dex from seeing a species outside Unova.
    std::vector<bool> member(snapshot->dexSeen.size());
    for(int species:dexArt.regional)if(size_t(species)<member.size())member[species]=true;
    for(size_t i=1;i<member.size();++i)
      if(snapshot->dexSeen[i] && !member[i])return nullptr;
  }
  return &dexArt.regional;
}

// HOME (the app's HomeScreen, STANDARD shape) from the DS save's own reads: the party, the map, the clock and the
// shortcuts that would otherwise sit under MORE. The shared page draws from a GBA / GB game; a DS game's map comes
// from this core, so the same shape is laid out here.
void DsCompanionUi::draw_home(pd_ui* u,pd_canvas* c){
  const int oldFont=pd_font_size_small();
  pd_font_size_set(1); // the app's dense HOME type
  constexpr int HM=4,HG=4,HF=4,STRIP_H=34;
  const auto& s=*snapshot;
  const int W=c->w;
  const int stripY=c->h-HM-STRIP_H,roomY=HM,roomH=stripY-HG-roomY;
  auto window=[&](int x,int y,int w,int h){pd_list_box(c,x,y,w,h);};
  if(roomH<48){
    // Shortcuts only: a very short companion still has the row.
  }else{
    const int leftW=(W-3*HM-HG)/2;
    const int rightX=HM+leftW+HG,rightW=W-HM-rightX;
    window(HM,roomY,leftW,roomH);
    const int ix=HM+HF,iy=roomY+HF,iw=leftW-2*HF,ih=roomH-2*HF;
    const int cw=(iw-HG)/2,ch=(ih-2*HG)/3;
    for(int i=0;i<6;i++){
      const int x=ix+(i%2)*(cw+HG),y=iy+(i/2)*(ch+HG);
      // The app's six party places stay visible when the party is smaller: a card frame, then its fill.
      pd_round_rect(c,x,y,cw,ch,2,PD_DIVIDER);
      pd_round_rect(c,x+1,y+1,cw-2,ch-2,1,PD_LIST_FILL);
      if(i<int(s.party.size())){
        const auto& m=s.party[i];
        pd_clip(c,x+1,y+1,cw-2,ch-2);
        char buf[40];
        std::snprintf(buf,sizeof buf,"Lv%d",m.level);
        pd_text_right(c,x+cw-3,y,buf,PD_VALUE,PD_VALUE_SHADOW);
        if(m.status)ui_status_badge(c,x+3,y+2,m.status);
        const char* name=m.nickname.empty()?ds_species(m.species,game):m.nickname.c_str();
        int nw=pd_text_width(name);if(nw>cw-4)nw=cw-4;
        pd_text_fit(c,x+(cw-nw)/2,y+11,nw,name,PD_LABEL,PD_LABEL_SHADOW);
        if(!m.egg){
          const int barW=cw-26; // ui_hp_bar adds the 16 px HP tag and its frame
          if(barW>4)ui_hp_bar(c,x+5,y+27,barW,m.hp,m.maxHp);
          if(ch>=48){
            char hp[24];std::snprintf(hp,sizeof hp,"%d/%d",m.hp,m.maxHp);
            int hw=pd_text_width(hp);if(hw>cw-4)hw=cw-4;
            pd_text_fit(c,x+(cw-hw)/2,y+31,hw,hp,PD_LABEL,PD_LABEL_SHADOW);
          }
        }
        pd_unclip(c);
      }
      ds_touch_add(&hits,x,y,cw,ch,DS_HIT_PARTY+i);
    }
    const int mapH=roomH-HG-18; // the map, then the clock card under it
    window(rightX,roomY,rightW,mapH);
    const int mx=rightX+HF,my=roomY+HF,mw=rightW-2*HF,mh=mapH-2*HF-11;
    if(mh>8){
      pd_fill(c,mx,my,mw,mh,PD_LIST_FILL);
      if(art && frame.availableTabs>>PD_TAB_MAP&1)ds_draw_minimap(c,s,*art,mx,my,mw,mh);
    }
    const char* place=ds_place(s.map,game);
    int pw=pd_text_width(place?place:"");if(pw>mw)pw=mw;
    // Under the map; in the middle of the card for a game with no map to draw.
    const bool mapped=frame.availableTabs>>PD_TAB_MAP&1;
    pd_text_fit(c,mx+(mw-pw)/2,mapped?roomY+mapH-HF-14:pd_text_y(roomY,mapH),pw,place?place:"",PD_LABEL,PD_LABEL_SHADOW);
    ds_touch_add(&hits,rightX,roomY,rightW,mapH,DS_HIT_HOME_MAP);
    const int clockY=roomY+mapH+HG;
    window(rightX,clockY,rightW,18);
    char clock[16];std::time_t now=std::time(nullptr);std::tm* tm=std::localtime(&now);
    std::snprintf(clock,sizeof clock,"%02d:%02d",tm?tm->tm_hour:0,tm?tm->tm_min:0);
    pd_text(c,rightX+(rightW-pd_text_width(clock))/2,pd_text_y(clockY,18),clock,PD_VALUE,PD_VALUE_SHADOW);
  }
  static const pd_tab WANTED[]={PD_TAB_NUZLOCKE,PD_TAB_ACHIEVEMENTS,PD_TAB_STATES,PD_TAB_GUIDE};
  pd_tab tabs[6];int n=0;
  for(pd_tab t:WANTED)if((u->availableTabs>>t&1) && ui_tab_available(u,nullptr,t))tabs[n++]=t;
  if(n){
    const int x0=HM,w0=W-2*HM;
    constexpr int columns=4; // the app's four HOME shortcuts, whatever number this host has
    const int tw=(w0-(columns-1)*HG)/columns;
    const int count=std::min(n,columns);
    for(int i=0;i<count;i++){
      const int x=x0+i*(tw+HG);
      window(x,stripY,tw,STRIP_H);
      const auto* art=ui_tab_art(tabs[i]);
      if(art)ui_art(c,art,x+(tw-art->w)/2,stripY+2,1);
      const char* label=ui_tab_label(tabs[i]);
      int lw=pd_text_width(label);if(lw>tw-6)lw=tw-6;
      pd_text_fit(c,x+(tw-lw)/2,stripY+STRIP_H-19,lw,label,PD_LABEL,PD_LABEL_SHADOW);
      ui_add_hit(u,x,stripY,tw,STRIP_H,HIT_HOME_SHORTCUT+(int)tabs[i]);
    }
  }
  pd_font_size_set(oldFont);
}

void DsCompanionUi::draw_body(pd_ui* u,pd_canvas* c){
  if(u->tab==PD_TAB_SETTINGS){draw_settings(c);return;}
  if(!supported || !snapshot->valid){
    pd_title_box(c,4,4,c->w-8,24,PD_TITLE_FILL);
    pd_text(c,12,9,supported?"WAITING FOR SAVE DATA":"COMPANION UNAVAILABLE FOR THIS ROM",PD_TITLE_TEXT,PD_TITLE_SHADOW);return;
  }
  if(u->tab==PD_TAB_HOME){draw_home(u,c);return;}
  if(u->tab==PD_TAB_BOXES){frame.summarySlot=-1;ui_boxes_tab(u,c,&presentation,&boxSnapshot);return;}
  if(u->tab==PD_TAB_PARTY){
    u->summarySlot=summary?selected:-1;
    u->summaryEvolve=can_evolve();
    ds_party_view(c,*snapshot,*icons,selected,summary,page,&dexArt,learnRow,&learnLast,&hits,u);
  }
  if(u->tab==PD_TAB_BAG){
    if(const int key=pocket*16+frame.bagSort;key!=bagAtKey){bagAtKey=key;bagAt={};}
    const auto visible=ds_bag_view(c,*snapshot,pocket,scroll,details,frame.bagSort,bagTabKey,&hits,&bagAt);
    bagPockets=visible.occupied;
    if(pocket!=visible.active){pocket=visible.active;scroll=0;details=false;}
  }
  if(u->tab==PD_TAB_DEX){
    if(!(ds_dex_sections(game)>>int(dexSection)&1))dexSection=DsDexSection::Info; // left open in another game
    const auto* regional=dex_order();
    if(dexEntry){
      const auto entries=ds_dex_rows(*snapshot,filter,regional);
      if(dexCachedSpecies!=dexEntry){
        dexPage=ds_dex_page(dexArt,game,dexEntry);
        dexEvolutions=ds_external_for(game)?ds_external->evolutions(dexEntry):ds_dex_evolutions(dexArt,dexEntry);
        dexSpots.clear();
        dexSpotsReady=false;
        dexCachedSpecies=dexEntry;
      }
      if(dexSection==DsDexSection::Area && !dexSpotsReady){
        dexSpots=ds_guide_spots(game,dexEntry,soulSilver);
        dexSpotsReady=true;
      }
      const auto* details=size_t(dexEntry)<dexArt.details.size()?&dexArt.details[dexEntry]:nullptr;
      const int number=dexRow<int(entries.size())?entries[dexRow].number:dexEntry;
      ds_dex_entry(c,*snapshot,dexEntry,number,*icons,details,dexPage,dexEvolutions,dexSpots,
                   dexRow,int(entries.size()),dexSection,dexDetailRow,&hits,&listArea);
    }else{
      const char* label=dexArt.regional.empty()?nullptr:!regional?"NATIONAL DEX":
        ds_sinnoh(game)?"SINNOH DEX":game==DsGame::Johto?"JOHTO DEX":"UNOVA DEX";
      ds_dex_view(c,*snapshot,filter,dexRow,dexFilterFocus,icons,regional,label,&hits,&listArea);
    }
  }
  if(u->tab==PD_TAB_GUIDE){
    if(guideMap!=snapshot->map){
      guideMap=snapshot->map;
      guideLoadedPage=-1;
      if(u->guidePage==int(GuidePage::Here))pd_ui_guide_reset(u);
    }
    if(guideLoadedPage!=u->guidePage){
      guideLoadedPage=u->guidePage;
      guideRows=ds_guide_rows(*snapshot,static_cast<GuidePage>(u->guidePage),soulSilver);
    }
    ds_guide_view(u,c,*snapshot,guideRows,soulSilver);
  }
  if(u->tab==PD_TAB_MAP){
    bool here=false;
    if(areas)areas->follow(*snapshot,*art);
    areaPane=pd_ui_area_tab(u,c,&presentation,areas?&areas->at:nullptr,&here);
    if(areaPane){mapView={};areaButton=false;return;}
    // AREA MAP: the player's place, or the place the cursor is on where the game's map says which one that is.
    const int picked=area_picked();
    areaButton=picked<0?here && mapX==snapshot->mapX && mapY==snapshot->mapY:pd_ui_area_has(u,picked);
    mapView=ds_map_view(c,*snapshot,*art,mapX,mapY,mapAction,&hits,areaButton);
  }
}
// The bag's Poke Balls, in its order.
static bool ds_ball_item(const DsItem& item){
  return item.count>0 && ((item.id>=1 && item.id<=16) || (item.id>=492 && item.id<=500) || item.id==576 || item.id==851);
}
std::vector<int> DsCompanionUi::balls()const{
  std::vector<int> out;
  if(snapshot)for(const auto& item:snapshot->bag)if(ds_ball_item(item))out.push_back(item.id);
  return out;
}
std::string DsCompanionUi::ball_file()const{
  if(path.empty() || gameId.empty())return {};
  const auto slash=path.find_last_of("/\\");
  return (slash==std::string::npos?std::string("."):path.substr(0,slash))+"/lastball-"+gameId;
}
// LAST BALL (GameLastBall): the ball whose count dropped in a battle is the last one thrown; the button shows it, or the
// bag's first, in a wild battle with one foe and room for a catch, where the game's own buttons reach it.
void DsCompanionUi::ball_update(){
  frame.lastBallItem=frame.lastBallCount=0;
  if(!battleControl || !snapshot || !snapshot->valid)return;
  if(!lastBallLoaded){
    lastBallLoaded=true;
    if(FILE* f=ball_file().empty()?nullptr:std::fopen(ball_file().c_str(),"r")){
      if(std::fscanf(f,"%d",&lastBall)!=1)lastBall=0;
      std::fclose(f);
    }
  }
  std::vector<std::pair<int,int>> now;
  for(const auto& item:snapshot->bag)if(ds_ball_item(item))now.push_back({item.id,item.count});
  if(battle.valid && battle.inBattle)for(const auto& had:ballsWere){
    const auto it=std::find_if(now.begin(),now.end(),[&](const auto& b){return b.first==had.first;});
    if((it==now.end()?0:it->second)>=had.second || had.first==lastBall)continue;
    lastBall=had.first;
    if(FILE* f=ball_file().empty()?nullptr:std::fopen(ball_file().c_str(),"w")){std::fprintf(f,"%d\n",lastBall);std::fclose(f);}
  }
  ballsWere=now;
  if(!settings.lastBall || !battle.valid || !battle.inBattle || battle.isTrainer || battle.isDouble || now.empty())return;
  if(snapshot->party.size()>=6 && std::none_of(snapshot->boxes.begin(),snapshot->boxes.end(),[](const auto& box){
       return std::any_of(std::begin(box.has),std::end(box.has),[](bool has){return !has;});}))return;
  auto it=std::find_if(now.begin(),now.end(),[&](const auto& b){return b.first==lastBall;});
  if(it==now.end())it=now.begin();
  if(!battleControl->ball_ready(balls(),it->first))return;
  frame.lastBallItem=it->first;frame.lastBallCount=it->second;
}
void DsCompanionUi::update_battle(){
  battle.battleState=battleControl && battle.inBattle?battleControl->state():PD_BATTLE_NONE;
  const bool was=frame.battleWasOn;
  pd_ui_update(&frame,&battle);
  if(was!=frame.battleWasOn){
    frame.focusId=-1;
    picker=-1;
    // BATTLE FOCUS: a battle opens on its INFO page, the one screen a player reads before choosing.
    if(frame.battleWasOn && settings.battleFocus){frame.battlePane=1;frame.battleInfoOpen=true;}
    // JUMP TO BATTLE: a battle takes the open tab.
    if(frame.battleWasOn && settings.jumpBattle)frame.tab=PD_TAB_BATTLE;
  }
}
void DsCompanionUi::build_boxes(){
  boxes=pd_boxes{};boxSnapshot=pd_snapshot{};
  if(!snapshot){frame.boxes=nullptr;return;}
  const auto convert=[](const DsMon& mon,pd_mon& out){
    out={};out.species=mon.egg?PD_SPECIES_EGG:mon.species;out.level=mon.level;out.hp=mon.hp;out.maxHp=mon.maxHp;
    out.personality=mon.personality;out.experience=mon.experience;out.egg=mon.egg;out.shiny=mon.shiny;
    out.gender=static_cast<pd_gender>(mon.gender);out.heldItem=mon.heldItem;out.hasHeldItem=true;
    out.hasExperience=true;out.hasFriendship=true;out.friendship=mon.friendship;
    out.stats.nature=mon.nature;out.stats.hasNature=true;
    for(int k=0;k<6;k++){out.stats.ivs[k]=mon.ivs[k];out.stats.evs[k]=mon.evs[k];}
    for(int k=0;k<4;k++){out.moves[k]=mon.moves[k];out.pp[k]=mon.pp[k];}
    std::snprintf(out.nickname,sizeof out.nickname,"%s",mon.nickname.c_str());
  };
  boxSnapshot.valid=true;boxSnapshot.partyCount=std::min<int>(PD_PARTY_SIZE,(int)snapshot->party.size());
  for(int i=0;i<boxSnapshot.partyCount;i++)convert(snapshot->party[size_t(i)],boxSnapshot.party[i]);
  if(snapshot->boxes.empty()){frame.boxes=nullptr;frame.boxMoves=false;return;}
  const int count=std::min<int>(PD_MAX_BOXES,(int)snapshot->boxes.size());
  boxes.ok=true;boxes.boxCount=count;boxes.shown=std::clamp(frame.boxShown,0,std::max(0,count-1));
  for(int b=0;b<count;b++){
    const auto& src=snapshot->boxes[size_t(b)];
    std::snprintf(boxes.names[b],sizeof boxes.names[b],"%s",src.name.c_str());
    for(int i=0;i<PD_BOX_SLOTS;i++){
      if(!src.has[size_t(i)])continue;
      boxes.count[b]++;
      if(b!=boxes.shown)continue; // mons and has are the open box's alone
      convert(src.mons[size_t(i)],boxes.mons[i]);
      boxes.has[i]=true;
    }
  }
  // A 3DS game's boxes are a look only, as in the app: its Pokemon move in the game.
  frame.boxes=&boxes;frame.boxMoves=snapshot->game!=DsGame::N3ds;
}
static const char* ds_ui_box_move_to(void* ctx,int fromBox,int fromSlot,int toBox,int toSlot){
  auto* ui=static_cast<DsCompanionUi*>(ctx);
  if(!ui->boxMoveToFn)return "Moving POKéMON isn't available for this game.";
  std::string why;
  if(!ui->boxMoveToFn(fromBox,fromSlot,toBox,toSlot,why)){
    static char message[64];
    std::snprintf(message,sizeof message,"%s",why.empty()?"That move didn't work.":why.c_str());
    return message;
  }
  return nullptr;
}
bool DsCompanionUi::box_move(int action,int partySlot,int box,int slot){
  if(!boxMoveFn)return false;
  std::string why;
  if(!boxMoveFn(action,partySlot,box,slot,why)){
    std::snprintf(frame.boxMessage,sizeof frame.boxMessage,"%s",why.empty()?"That move didn't work.":why.c_str());
    return false;
  }
  frame.boxSummary=-1;frame.boxSwapPick=false;frame.boxSlot=-1;frame.summarySlot=-1;
  std::snprintf(frame.boxMessage,sizeof frame.boxMessage,"MOVED.");
  return true;
}
void DsCompanionUi::draw(pd_canvas* c,const DsCompanion& s,bool match,const DsMapArt& map,const std::vector<std::vector<uint32_t>>& monIcons){
  snapshot=&s;art=&map;supported=match;hits.clear();listArea={};
  build_boxes();
  frame.boxMoveTo=ds_ui_box_move_to;
  frame.boxMoveToCtx=this;
  settings.darkMode=darkMode;
  // FONT: the pixel font's two sizes, and POKéMON PICTURES: the game's icons, or none.
  const int oldFont=pd_font_size_small();
  static const std::vector<std::vector<uint32_t>> noIcons;
  icons=settings.pokemonPictures?&monIcons:&noIcons;
  // The app's RETRO look and FONT TYPE, as the GB / GBA cores draw their companion.
  pd_style_enable(true);
  // IN GAME's GAME COLORS: the running DS game's own colour (a 3DS game keeps the default look for now).
  pd_look_playing(true,pd_ds_look_hue(ds_sinnoh(game)?PD_LOOK_DS_PLATINUM:
    game==DsGame::Johto?PD_LOOK_DS_JOHTO:game==DsGame::Black||game==DsGame::White?PD_LOOK_DS_UNOVA:
    game==DsGame::Black2||game==DsGame::White2?PD_LOOK_DS_UNOVA2:-1));
  pd_look_apply(nullptr,&settings);
  pd_font_size_set(!settings.fontPixel);
  battleSource={
    this,
    [](void* ctx,int id){return ds_species(id,static_cast<DsCompanionUi*>(ctx)->game);},
    [](void* ctx,int id){return ds_move(id,static_cast<DsCompanionUi*>(ctx)->game);},
    [](void* ctx,int id){return ds_move_type(id,static_cast<DsCompanionUi*>(ctx)->game);},
    [](void* ctx,int id){return ds_move_power(id,static_cast<DsCompanionUi*>(ctx)->game);},
    [](void* ctx,int id,int* a,int* b){
      const auto game=static_cast<DsCompanionUi*>(ctx)->game;
      *a=ds_species_type(id,0,game);if(*a<0)*a=PD_TYPE_NONE;
      *b=ds_species_type(id,1,game);if(*b<0)*b=PD_TYPE_NONE;
    },
    [](void* ctx,pd_canvas* c,int id,int x,int y,bool faded){
      auto* ui=static_cast<DsCompanionUi*>(ctx);
      return ui->settings.pokemonPictures && ds_draw_party_icon(c,*ui->icons,id,x,y,1,faded);
    },
  };
  frame.battleSource=&battleSource;
  // The shared battle controls (pd_ui_battle_controls.c) over this game's own buttons.
  battle.battleState=battleControl && battle.inBattle?battleControl->state():PD_BATTLE_NONE;
  inputDriver_setup();
  ball_update();
  if(frame.tab!=PD_TAB_MAP)areaPane=false;
  frame.keyFocus=frame.tab==PD_TAB_BATTLE || areaPane;
  // The shared frame's tabs, never the ones this backend doesn't draw: MORE used to offer STATES / BOXES / NUZLOCKE on a
  // DS game because ui->content made every tab look available. ACHIEVEMENTS is the shared page (pd_ui.c), the rest here.
  frame.availableTabs=tabs_of(game);
  if(!achievements||!achievements->available)frame.availableTabs&=~(1<<PD_TAB_ACHIEVEMENTS);
  if((dsTabs&~tabs_of(game))>>frame.tab&1)frame.tab=PD_TAB_HOME; // a page the last game had
  if(game==DsGame::Unsupported)frame.availableTabs&=~(1<<PD_TAB_NUZLOCKE);
  if(!hunt_available())frame.availableTabs&=~(1<<PD_TAB_HUNT);
  else if(!huntLoaded || huntGame!=int(game)+(soulSilver?DS_GAMES:0))hunt_load();
  pd_host_info host{};host.frontendOwnsPlayback=true;host.showHome=true;host.achievements=achievements;
  host.showFoeIvs=true; // the FOE IVS row is here; the setting decides what battle info draws
  host.huntSupported=hunt_available(); // SHINY HUNT: the tab, the HUD's row, hunt_tick's file
  host.sideBarsSupported=true; // SIDE BARS: ds_compose's fill beside the screens, and the host's beside the canvas
  host.nuzlockeSupported=game!=DsGame::Unsupported;host.nuzlockeOn=nuzOn;host.nuzRun=&nuz.run;
  host.nuzArea=s.map;
  const char* nuzPlace=ds_place(s.map,game);
  snprintf(host.nuzAreaName,sizeof host.nuzAreaName,"%s",nuzPlace?nuzPlace:"");
  frame.keepBackdrop=true;
  const pd_tab backdropTab=frame.tab==PD_TAB_HOME?PD_TAB_PARTY:frame.tab;
  // MY LOOK's COMPANION BACKGROUND (pd_ui_backdrop_hook, lent by the host) in place of the game's backdrop, but in BATTLE.
  pd_canvas* under=backdropFrame?backdropFrame:c;
  if(frame.tab!=PD_TAB_BATTLE && pd_ui_backdrop_hook && pd_ui_backdrop_hook(under)){
    if(backdropFrame)pd_canvas_copy(c,0,0,backdropFrame,backdropX,backdropY,c->w,c->h);
  }else if(backdropFrame){
    ds_companion_backdrop(backdropFrame,this->game,backdropTab,pocket);
    pd_canvas_copy(c,0,0,backdropFrame,backdropX,backdropY,c->w,c->h);
    // The bag's pocket colours put a header band in line with its rows: drawn on the canvas itself too.
    if(frame.tab==PD_TAB_BAG)ds_companion_backdrop(c,this->game,frame.tab,pocket);
  }else ds_companion_backdrop(c,this->game,backdropTab,pocket);
  // The D-pad cursor's row (its pressedId) must not overwrite the pointer's while a press is held: a tap's row is acted
  // on when the pointer comes up, a frame after it went down.
  if(!frame.touching)pd_ui_tab_menu_focus(&frame,choice);
  pd_ui_draw(&frame,c,&presentation,frame.tab==PD_TAB_BOXES?&boxSnapshot:&battle,&host);
  if(!frame.touching)pd_ui_tab_menu_focus(&frame,-1);
  pd_ui choicesUi{};
  overlayHits=hits.size();
  if(picker>=0 || placeRow>=0 || frame.overlay!=PD_OVERLAY_NONE)listArea={}; // a window over the tab: not the list behind it
  if(frame.tab==PD_TAB_MAP && placeRow>=0){
    const int count=std::min(8,int(mapPlaces.size()));
    placeFirst=std::clamp(placeRow-count/2,0,int(mapPlaces.size())-count);
    const char* names[8];
    for(int i=0;i<count;++i)names[i]=mapPlaces[placeFirst+i].name;
    pd_ui_choices_view_ui(&choicesUi,c,"PLACES",names,count,placeRow-placeFirst);
    ds_touch_view(&hits,&choicesUi);
    // Its rows as just laid out: the window shows 8, a finger pulls the rest through it.
    const ds_touch_hit* top=nullptr;
    for(size_t i=overlayHits;i<hits.size();++i)if(hits[i].id==HIT_OPTION)top=&hits[i];
    if(top)listArea={top->x,top->y,top->w,top->h*count,top->h,count,int(mapPlaces.size())};
  }
  if(picker>=0){
    pd_ui_choices_view_ui(&choicesUi,c,label_of(picker),choices(picker),count(picker),choice);
    ds_touch_view(&hits,&choicesUi);
  }
  if(!error.empty()){
    pd_fill(c,4,c->h-41,c->w-8,16,0x602020);
    pd_text_fit(c,8,c->h-43,c->w-16,error.c_str(),0xffffff,PD_NO_SHADOW);
  }
  pd_font_size_set(0);
  pd_look_playing(false,-1);
  pd_look_apply(nullptr,nullptr);
  pd_font_size_set(oldFont);
}
// The party grid (two columns, row by row) as Android's focus moves over it, the GB core's focus search in cell units:
// a press goes to the nearest slot that lies that way, one that lines up first; with none that way it stays put.
static int party_grid_step(int selected,int n,int dx,int dy){
  if(n<=0)return 0;
  if(!dx && !dy)return selected;
  int best=selected,score=1<<30;
  for(int to=0;to<n;++to){
    if(to==selected)continue;
    const int cx=to%2-selected%2,cy=to/2-selected/2;
    const int along=dx?cx*dx:cy*dy;
    const int across=std::abs(dx?cy:cx);
    const int cost=along+across*4+(across?100000:0);
    if(along>0 && cost<score){best=to;score=cost;}
  }
  return best;
}
// What the touch controls ask of the running game.
void DsCompanionUi::inputDriver_setup(){
  frame.battleInput=nullptr;frame.partySource=nullptr;
  if(!battleControl)return;
  binputDriver={this,
    [](void* ctx){return static_cast<DsCompanionUi*>(ctx)->battleControl->can_switch();},
    [](void* ctx){return static_cast<DsCompanionUi*>(ctx)->battleControl->busy();},
    [](void* ctx,pd_battle_action a){
      // The shared controls' order is the GBA menu's: FIGHT, BAG, POKéMON, RUN, as the DS layouts'.
      static_cast<DsCompanionUi*>(ctx)->battleControl->action(int(a));},
    [](void* ctx,int i){static_cast<DsCompanionUi*>(ctx)->battleControl->move(i);},
    [](void* ctx,uint32_t personality,int slot){
      auto* ui=static_cast<DsCompanionUi*>(ctx);
      // Two can share a personality (a Ninjask and its Shedinja): the place tapped first.
      if(slot>=0 && slot<ui->battle.partyCount && ui->battle.party[slot].personality==personality){
        ui->battleControl->switch_to(personality,slot);return;}
      for(int i=0;i<ui->battle.partyCount;++i)
        if(ui->battle.party[i].personality==personality){ui->battleControl->switch_to(personality,i);return;}},
    [](void* ctx){static_cast<DsCompanionUi*>(ctx)->battleControl->back();}};
  binput=pd_binput{};binput.driver=&binputDriver;
  frame.battleInput=&binput;
  if(frame.tab!=PD_TAB_BATTLE)return;
  // POKéMON's party pane in the game's own slots and icons, as the PARTY tab's.
  battleParty={};battleParty.ctx=this;battleParty.palette=&ds_party_palette(game);
  battleParty.egg=[](void*,const pd_mon* m){return m->egg;};
  battleParty.species=[](void* ctx,int id){return ds_species(id,static_cast<DsCompanionUi*>(ctx)->game);};
  battleParty.icon=[](void* ctx,pd_canvas* c,const pd_mon* m,int x,int y,int scale,bool faded){
    auto* ui=static_cast<DsCompanionUi*>(ctx);
    return ds_draw_party_icon(c,*ui->icons,m->egg?ds_egg_icon(ui->game):m->species,x,y,scale,faded);};
  frame.partySource=&battleParty;
}
// A tap or A on the BATTLE tab asked for something the host does.
void DsCompanionUi::battle_action(pd_action action){
  if(action==PD_ACTION_LAST_BALL && battleControl && frame.lastBallItem>0)battleControl->throw_ball(balls(),frame.lastBallItem);
}
bool DsCompanionUi::control(unsigned pressed){
  if(pressed)bagAt.free=false; // a button brings the picked item back into view
  auto hit=[&](unsigned id){return bool(pressed&(1u<<id));};
  if((hit(RETRO_DEVICE_ID_JOYPAD_A) || hit(RETRO_DEVICE_ID_JOYPAD_B)) && settings.audioEffects &&
     settings.clickSound && soundFn)soundFn(0);
  int dy=hit(RETRO_DEVICE_ID_JOYPAD_DOWN)-hit(RETRO_DEVICE_ID_JOYPAD_UP);
  int dx=hit(RETRO_DEVICE_ID_JOYPAD_RIGHT)-hit(RETRO_DEVICE_ID_JOYPAD_LEFT);
  if(picker<0 && placeRow<0 && (frame.overlay==PD_OVERLAY_NONE || frame.overlay==PD_OVERLAY_MORE) &&
     (hit(RETRO_DEVICE_ID_JOYPAD_L) || hit(RETRO_DEVICE_ID_JOYPAD_R))){
    pd_ui_next_tab(&frame,hit(RETRO_DEVICE_ID_JOYPAD_R)?1:-1);
    pd_ui_guide_reset(&frame);
    choice=0;
    scroll=dexEntry=0;placeRow=mapAction=dexFilterFocus=-1;bagTabKey=-1;summary=details=false;error.clear();
    subPage=SubNone;return false;
  }
  if(frame.overlay==PD_OVERLAY_TAB_BAR || frame.overlay==PD_OVERLAY_MORE || frame.overlay==PD_OVERLAY_HUD){
    const int step=frame.overlay==PD_OVERLAY_MORE && dx ? dx : dy;
    choice=std::clamp(choice+step,0,std::max(0,pd_ui_tab_menu_count(&frame)-1));
    if(hit(RETRO_DEVICE_ID_JOYPAD_B))pd_ui_back(&frame);
    else if(hit(RETRO_DEVICE_ID_JOYPAD_A)){
      pd_ui_tab_menu_choose(&frame,choice);
      const auto action=pd_ui_take_action(&frame);
      if(action==PD_ACTION_SETTINGS_CHANGED)save();
      else if(action==PD_ACTION_NUZLOCKE_TOGGLE)nuz_action(true);
      else if(action==PD_ACTION_NUZLOCKE_EDIT)nuz_action(false);
      if(frame.overlay==PD_OVERLAY_NONE){
        summary=details=false;dexEntry=0;placeRow=mapAction=-1;
      }
    }
    return false;
  }
  if(frame.overlay==PD_OVERLAY_GUIDE_NOTICE){
    if(hit(RETRO_DEVICE_ID_JOYPAD_B))pd_ui_back(&frame);
    else pd_ui_guide_control(&frame,dx,dy,hit(RETRO_DEVICE_ID_JOYPAD_A));
    const auto action=pd_ui_take_action(&frame);
    if(action==PD_ACTION_SETTINGS_CHANGED)save();
    else if(action==PD_ACTION_NUZLOCKE_TOGGLE)nuz_action(true);
    else if(action==PD_ACTION_NUZLOCKE_EDIT)nuz_action(false);
    return false;
  }
  if(picker>=0){
    choice=std::clamp(choice+dy,0,count(picker)-1);
    if(hit(RETRO_DEVICE_ID_JOYPAD_B)){picker=-1;return false;}
    if(hit(RETRO_DEVICE_ID_JOYPAD_A)){int row=picker;picker=-1;apply(row,choice);}return false;
  }
  if(frame.tab==PD_TAB_SETTINGS && subPage!=SubNone){
    int count=0;const Companion::Row* rows=page_rows(subPage,count);
    if(count>0)subRow=std::clamp(subRow+dy,0,count-1);
    if(hit(RETRO_DEVICE_ID_JOYPAD_B)){
      if(subPage==SubQol||subPage==SubBattle)setting=subPage==SubQol?QolPage:BattlePage; // back on the row that opened it
      subPage=SubNone;return false;
    }
    if(hit(RETRO_DEVICE_ID_JOYPAD_A) && count>0){setting=rows[subRow];activate_setting();}
    return false;
  }
  if(frame.tab==PD_TAB_SETTINGS){
    const int index=int(std::find(order.begin(),order.end(),setting)-order.begin());
    const int n=int(order.size());
    setting=order[pd_ui_list_step(index<0||index>=n?0:index,n,dy)];
    if(hit(RETRO_DEVICE_ID_JOYPAD_B))return true;
    if(hit(RETRO_DEVICE_ID_JOYPAD_A))activate_setting();
    return false;
  }
  if(frame.tab==PD_TAB_BATTLE){
    if(hit(RETRO_DEVICE_ID_JOYPAD_B))return !pd_ui_back(&frame);
    if(dx)pd_ui_focus_move(&frame,dx<0?2:3);
    else if(dy)pd_ui_focus_move(&frame,dy<0?0:1);
    if(hit(RETRO_DEVICE_ID_JOYPAD_A)){pd_ui_focus_press(&frame);battle_action(pd_ui_take_action(&frame));}
    return false;
  }
  if(frame.tab==PD_TAB_PARTY){
    int n=snapshot?int(snapshot->party.size()):0;
    const int oldSelected=selected;
    if(summary){
      const int step=dy?dy:page==PD_SUMMARY_LEARN?0:dx;
      selected=std::clamp(selected+step,0,std::max(0,n-1));
    }else selected=party_grid_step(selected,n,dx,dy);
    const bool confirm=hit(RETRO_DEVICE_ID_JOYPAD_A);
    if(summary){
      if(oldSelected!=selected)learnRow=0;
      if(n>0 && !snapshot->party[selected].egg){
        if(hit(RETRO_DEVICE_ID_JOYPAD_SELECT)){page=page==2?0:2;learnRow=0;}
        else if(hit(RETRO_DEVICE_ID_JOYPAD_START) && can_evolve())evolveRequest=selected;
        else if(confirm)page=page==0?1:0;
        else if(dx && page==PD_SUMMARY_LEARN)learnRow=std::clamp(learnRow+dx,0,learnLast);
      }
    }else if(confirm && n>0){
      summary=true;
      page=0;
    }
    if(hit(RETRO_DEVICE_ID_JOYPAD_B)){if(summary)summary=false;else return true;}
  }else if(frame.tab==PD_TAB_BAG){
    const int tabs=ds_bag_tabs(game);
    if(bagTabKey>=0){
      // On the pocket tab bar: up / down walk it, A opens the pocket under the cursor, RIGHT / B go back to the list.
      std::vector<int> keys;
      for(int k=0;k<tabs;++k)if(bagPockets&(1u<<k))keys.push_back(k);
      if(dy)bagTabKey=pd_ui_bag_tab_step(keys.data(),int(keys.size()),bagTabKey,dy);
      if(hit(RETRO_DEVICE_ID_JOYPAD_A)){pocket=bagTabKey;scroll=0;details=false;bagTabKey=-1;}
      else if(dx>0 || hit(RETRO_DEVICE_ID_JOYPAD_B))bagTabKey=-1;
      return false;
    }
    if(!details && hit(RETRO_DEVICE_ID_JOYPAD_SELECT)){
      pd_ui_bag_cycle_sort(&frame);
      scroll=0;
    }
    if(dx<0 && __builtin_popcount(bagPockets)>1){
      // LEFT closes an open item and goes to the tab bar in the same press, on the pocket that is open.
      details=false;
      bagTabKey=pocket;
      return false;
    }
    const int count=snapshot?ds_bag_count(*snapshot,pocket):0;
    scroll=std::clamp(scroll+dy,0,std::max(0,count-1));
    if(count>0 && hit(RETRO_DEVICE_ID_JOYPAD_A))details=!details;
    if(hit(RETRO_DEVICE_ID_JOYPAD_B)){if(details)details=false;else return true;}
  }else if(frame.tab==PD_TAB_DEX){
    const auto* regional=dex_order();
    if(dexEntry){
      if(hit(RETRO_DEVICE_ID_JOYPAD_B)){dexEntry=0;return false;}
      if(hit(RETRO_DEVICE_ID_JOYPAD_SELECT)){
        do dexSection=static_cast<DsDexSection>((int(dexSection)+1)%int(DsDexSection::Count));
        while(!(ds_dex_sections(game)>>int(dexSection)&1));
        dexDetailRow=0;
      }
      const int machineRow=pd_ui_dex_machine_row(int(dexPage.moves.size()));
      int rows=0;
      if(dexSection==DsDexSection::Evolve)rows=int(dexEvolutions.size());
      if(dexSection==DsDexSection::Area)rows=int(dexSpots.size());
      if(dexSection==DsDexSection::Moves){
        rows=machineRow+1+int(dexPage.machines.size());
        if(hit(RETRO_DEVICE_ID_JOYPAD_A))dexDetailRow=dexDetailRow<machineRow?machineRow:0;
      }
      dexDetailRow=std::clamp(dexDetailRow+dy,0,std::max(0,rows-1));
      if(dx && snapshot){
        const auto entries=ds_dex_rows(*snapshot,filter,regional);
        // Android's Previous / Next entry wraps round the filtered list; an unseen species stays unopenable here.
        const int n=int(entries.size());
        for(int i=1;i<n;++i){
          const int row=((dexRow+dx*i)%n+n)%n;
          const int species=entries[row].species;
          if(snapshot->dexSeen[species]){
            dexEntry=species;dexRow=row;dexDetailRow=0;
            break;
          }
        }
      }
      return false;
    }
    if(hit(RETRO_DEVICE_ID_JOYPAD_SELECT)){filter=(filter+1)%4;dexRow=0;dexFilterFocus=-1;}
    if(dexFilterFocus>=0){
      const int last=dexArt.regional.empty()?3:4;
      dexFilterFocus=std::clamp(dexFilterFocus+dy,0,last);
      if(hit(RETRO_DEVICE_ID_JOYPAD_A)){
        if(dexFilterFocus==4)dexMode=regional?1:0;
        else filter=dexFilterFocus;
        dexRow=0;dexFilterFocus=-1;
      }else if(dx>0 || hit(RETRO_DEVICE_ID_JOYPAD_B))dexFilterFocus=-1;
      return false;
    }
    if(dx<0){dexFilterFocus=filter;return false;}
    if(snapshot && (dy || hit(RETRO_DEVICE_ID_JOYPAD_A))){
      const auto entries=ds_dex_rows(*snapshot,filter,regional);
      dexRow=std::clamp(dexRow+dy,0,std::max(0,int(entries.size())-1));
      if(hit(RETRO_DEVICE_ID_JOYPAD_A) && !entries.empty()){
        const int species=entries[dexRow].species;
        if(snapshot->dexSeen[species]){dexEntry=species;dexDetailRow=0;}
      }
    }
    if(hit(RETRO_DEVICE_ID_JOYPAD_B))return true;
  }else if(frame.tab==PD_TAB_GUIDE){
    if(hit(RETRO_DEVICE_ID_JOYPAD_B))return !pd_ui_back(&frame);
    pd_ui_guide_control(&frame,dx,dy,hit(RETRO_DEVICE_ID_JOYPAD_A));
  }else if(frame.tab==PD_TAB_MAP && areaPane){
    if(hit(RETRO_DEVICE_ID_JOYPAD_B))return !pd_ui_back(&frame) && leave_map();
    if(dx)pd_ui_focus_move(&frame,dx<0?2:3);
    else if(dy)pd_ui_focus_move(&frame,dy<0?0:1);
    if(hit(RETRO_DEVICE_ID_JOYPAD_A))pd_ui_focus_press(&frame);
  }else if(frame.tab==PD_TAB_MAP){
    auto openPlaces=[&](){
      if(!snapshot)return;
      mapPlaces=ds_map_places(*snapshot);
      if(!mapPlaces.empty())placeRow=0;
    };
    auto recenter=[&](){
      if(snapshot){mapX=snapshot->mapX;mapY=snapshot->mapY;}
    };
    if(placeRow>=0){
      placeRow=pd_ui_list_step(placeRow,int(mapPlaces.size()),dy);
      if(hit(RETRO_DEVICE_ID_JOYPAD_B)){placeRow=-1;mapAction=0;}
      else if(hit(RETRO_DEVICE_ID_JOYPAD_A)){
        const auto pos=mapPlaces[placeRow].position;
        mapX=pos.x;mapY=pos.y;placeRow=mapAction=-1;
      }
      return false;
    }
    const int buttons=art && mapView.half(*art)?3:2;
    switch(pd_ui_map_control(&mapAction,buttons+(areaButton?1:0),dx,dy,hit(RETRO_DEVICE_ID_JOYPAD_A),
                             hit(RETRO_DEVICE_ID_JOYPAD_B),hit(RETRO_DEVICE_ID_JOYPAD_SELECT))){
      case PD_MAP_CLOSE:
        mapAction=-1;
        return leave_map();
      case PD_MAP_OPEN_PLACES: openPlaces(); break;
      case PD_MAP_CHOOSE:
        if(mapAction==0)openPlaces();
        else if(mapAction==buttons){mapAction=-1;pd_ui_area_open(&frame,area_picked());}
        else if(mapAction==2)mapX=other_half(*art,mapX);
        else{recenter();mapAction=-1;}
        break;
      case PD_MAP_CENTER: recenter(); break;
      case PD_MAP_MOVE:{
        const auto bounds=ds_map_cursor_max(game);
        mapX=std::clamp(mapX+dx,0,bounds.x);
        mapY=std::clamp(mapY+dy,0,bounds.y);
        break;
      }
      case PD_MAP_IDLE: break;
    }
  }
  return false;
}

// What the A button does with the SETTINGS row under the cursor: open its page or pick-list, flip it, or open the choice
// window. A tap on the row does the same.
void DsCompanionUi::activate_setting(){
  error.clear();
  if(setting>=Rows){frontPressed=setting-Rows;return;} // the frontend acts on it (PD_ENV_FRONT_ROWS)
  if(muted_row(setting)){
    if(setting==BattleZoom && hasBattleZoom)error="Black, White and their sequels only";
    else if(!isMelonds && (setting==DsSmooth || setting==BattleZoom || setting==DsResolution))error="Not on this DS core: melonDS only";
    return;
  }
  // The GAME rows are facts (the game, the place, the money, the host): nothing to open or flip.
  if(setting>=GameTitle && setting<=GameHost)return;
  if(setting==SettingsFor){ // who a change is for: flips in place, the list follows
    thisGame=!thisGame;
    if(!pd_settings_set_game_this(gamePath.c_str(),thisGame))error="Could not save settings";
    refresh_game_keys();build_order();
    return;
  }
  if(setting==ResetGame){ // every one of this game's own values gone: it uses every game's again
    if(!pd_settings_reset_game(gamePath.c_str())){error="Could not save settings";return;}
    bool sawZoom=false;
    load_settings(sawZoom);
    push_playback();
    refresh_game_keys();build_order();
    return;
  }
  if(setting==Discord || setting==SendBugReport || setting==Help){
    const char* url=setting==Discord?"https://discord.gg/vcmyKZZV5q":setting==SendBugReport?"https://pokedaisy.com/feedback/#bug":"https://pokedaisy.com/docs/";
    if(!openUrlFn || !openUrlFn(url))error="Couldn't open the link";
    return;
  }
  if((setting==Ff && !ffFn) || (setting==StatusBar && !hasStatusBar) || (setting==Fps && !hasPerf) || (setting==SpeedChip && !hasSpeedChip) ||
     (setting==FfAudio && !hasFfAudio) || (setting==PenSpeed && !hasPenSpeed) ||
     (setting==OneTap && !hasOneTap) || (setting==DsResolution && !hasDsResolution) ||
     (setting==LookAround && !hasLookAround) || (setting==CompanionView && !hasCompanionView) ||
     (setting==FlightArea && !hasFlightArea) || (setting==ShinyAlert && !hasShinyAlert) ||
     (setting==NoHms && !hasHmFree) || (setting==LevelCap && !hasLevelCap) || (setting==TradeEvos && !hasTradeEvo) || (setting==Cheats && !hasCheats) || (setting==ShinyOdds && !hasShinyOdds) || ((setting==GameClock || setting==Season) && !hasGameClock) ||
     (setting>=SceneBattle && setting<=SceneSurf && !hasSceneSpeeds) ||
     ((setting==BattleButtons || setting==HideBattleMenu) && !hasBattleStrip))return;
  if(setting==SpeedOptions){subPage=SubSpeed;subRow=0;return;}
  if(setting==DisplayOptions){subPage=SubDisplay;subRow=0;return;}
  if(setting==Tweaks){subPage=SubTweaks;subRow=0;return;}
  if(setting==QolPage){subPage=SubQol;subRow=0;return;}
  if(setting==BattlePage){subPage=SubBattle;subRow=0;return;}
  if(setting==GameButtons || setting==Hotkeys){
    error="Change these in the host menu: START + SELECT";return;
  }
  if(setting==DsCore){
#ifdef __linux__ // the Linux packages carry DSperate and melonDS: the host's DS CORE row picks
    error="Change these in the host menu: START + SELECT";return;
#else
    error="This desktop build plays DS games on melonDS";return;
#endif
  }
  if(setting==Hud){
    frame.overlay=PD_OVERLAY_HUD;
    frame.overlayScroll=0;
    choice=0;
  }else if(setting==TabBar || setting==MoreTabs){
    if(game!=DsGame::Unsupported){
      frame.overlay=setting==TabBar?PD_OVERLAY_TAB_BAR:PD_OVERLAY_MORE;
      frame.overlayScroll=0;
      choice=0;
      if(!pd_ui_tab_menu_count(&frame))frame.overlay=PD_OVERLAY_NONE;
    }
  }else if(setting==Shaders || setting==ShaderGrid){
    // FILTER and GRID step through their looks on each tap, as the app's do, so each shows on the game at once.
    apply(setting,(value(setting)+1)%count(setting));
  }else if(setting==Battles || setting==QuickStyle || setting==Nuzlocke || setting==BattleInfo ||
           setting==Wild || setting==AutoRefill || setting==CpuBoost || setting==DsSmooth || setting==BattleHints ||
           setting==BattleView || setting==OneTap || setting==BattleStyle || setting==Mute || setting==Rewind ||
           setting==Ff || (setting==FfAudio && !hasFfSteady) || setting==StatusBar || setting==Fps || setting==SpeedChip || setting==GbaColors ||
           setting==AchievementPopups || setting==ProgressPopups || setting==UnlitScreen || setting==CompanionShaders || setting==LookAround || setting==FlightArea ||
           setting==ShinyAlert || setting==FfMode || setting==AudioEffects || setting==ClickSound ||
           setting==PokemonPictures || setting==BattleFocus || setting==ItemPopups || setting==LightCompanion ||
           setting==SwapScreens || setting==SingleScreen || setting==DsTouchScreen || setting==BattleButtons ||
           setting==HideBattleMenu || setting==LastBall || setting==FoeIvs || setting==GuideHints || setting==MapItems || setting==BossRetry ||
           setting==LowHpBeep || setting==TabAnimations || setting==JumpBattle || setting==NoHms || setting==LevelCap || setting==TradeEvos || setting==Cheats ||
           (setting>=BattleStrip && setting<HudButton))apply(setting,!value(setting));
  else if(setting==ResumeGames || setting==Tips)apply(setting,!value(setting));
  else if(setting==Theme)apply(setting,1);
  else if(setting==CompanionLook)apply(setting,!value(setting));
  else{picker=setting;choice=value(setting);}
}

// The tappable thing under the pointer, from the last draw's own targets: the choice windows over the tab, then its rows,
// tabs and buttons.
int DsCompanionUi::tap_at(int x,int y) const{
  // The shared frame's own window (BOXES' box pick) takes every tap under it: its rows are frame hits, never the
  // party slots drawn behind them.
  if(frame.overlay==PD_OVERLAY_PICK_BOX && picker<0 && placeRow<0)return -1;
  // A choice window over the tab takes only its own rows: a tap beside it closes it, never the row underneath.
  const size_t begin=picker>=0 || placeRow>=0 ? overlayHits : 0;
  for(size_t i=hits.size();i-->begin;){
    const auto& h=hits[i];
    if(x>=h.x && x<h.x+h.w && y>=h.y && y<h.y+h.h)return h.id;
  }
  return -1;
}

void DsCompanionUi::tap_act(int id){
  if(id>=0 && settings.audioEffects && settings.clickSound && soundFn)soundFn(0);
  if(id>=DS_HIT_PARTY && id<DS_HIT_PARTY+6){
    const int slot=id-DS_HIT_PARTY;
    if(snapshot && slot<int(snapshot->party.size())){
      selected=slot;summary=true;page=0;learnRow=0;
      if(frame.tab==PD_TAB_HOME){frame.tab=PD_TAB_PARTY;frame.homeReturn=true;}
    }
  }else if(id==DS_HIT_HOME_MAP){
    if(!(frame.availableTabs>>PD_TAB_MAP&1))return;
    if(snapshot){mapX=snapshot->mapX;mapY=snapshot->mapY;}mapAction=-1;
    frame.tab=PD_TAB_MAP;frame.homeReturn=true;
  }else if(id>=DS_HIT_BAG_TAB && id<DS_HIT_BAG_TAB+16){
    pocket=id-DS_HIT_BAG_TAB;scroll=0;details=false;
  }else if(id==DS_HIT_BAG_SORT){
    pd_ui_bag_cycle_sort(&frame);scroll=0;
  }else if(id>=DS_HIT_BAG_ROW && id<DS_HIT_BAG_ROW_END){
    const int row=id-DS_HIT_BAG_ROW;
    bagAt.free=false;
    if(row==scroll)details=!details;
    else{scroll=row;details=true;}
  }else if(id>=DS_HIT_DEX_FILTER && id<DS_HIT_DEX_FILTER+4){
    filter=id-DS_HIT_DEX_FILTER;dexRow=0;dexEntry=0;dexFilterFocus=-1;
  }else if(id==DS_HIT_DEX_MODE){
    dexMode=dex_order()?1:0;dexRow=0;dexFilterFocus=-1;
  }else if(id>=DS_HIT_DEX_ROW && id<DS_HIT_DEX_ROW_END){
    if(snapshot){
      const auto entries=ds_dex_rows(*snapshot,filter,dex_order());
      const int row=id-DS_HIT_DEX_ROW;
      if(row>=0 && row<int(entries.size())){
        dexRow=row;
        dexEntry=entries[row].species;dexDetailRow=0;
      }
    }
  }else if(id==DS_HIT_DEX_PREV || id==DS_HIT_DEX_NEXT){
    if(snapshot){
      const auto entries=ds_dex_rows(*snapshot,filter,dex_order());
      const int n=int(entries.size());
      if(n>0){
        const int step=id==DS_HIT_DEX_NEXT?1:-1;
        dexRow=((dexRow+step)%n+n)%n;
        dexEntry=entries[dexRow].species;dexDetailRow=0;
      }
    }
  }else if(id==DS_HIT_DEX_BACK){
    dexEntry=0;
  }else if(id>=DS_HIT_DEX_SECTION && id<DS_HIT_DEX_SECTION+4){
    dexSection=static_cast<DsDexSection>(id-DS_HIT_DEX_SECTION);dexDetailRow=0;
  }else if(id>=HIT_SETTINGS_GROUP && id<HIT_SETTINGS_GROUP+(int)GROUPS){
    const int group=id-HIT_SETTINGS_GROUP;
    for(const int row:order)if((row>=Rows?front_group(frontGroup[row-Rows]):group_of(row))==group){setting=static_cast<Row>(row);jumpGroup=group;break;}
  }else if(id>=HIT_OPTION && id<HIT_OPTION+(int)Rows+FrontMax){ // room for SETTINGS' longest list (its rows and the host's)
    const int row=id-HIT_OPTION;
    if(picker>=0){
      const int which=picker;picker=-1;choice=std::clamp(row,0,count(which)-1);apply(which,choice);
    }else if(placeRow>=0 && snapshot){
      // A tap on a PLACES row goes there at once, as A does.
      const int pick=std::clamp(placeFirst+row,0,std::max(0,int(mapPlaces.size())-1));
      if(pick< int(mapPlaces.size())){const auto pos=mapPlaces[pick].position;mapX=pos.x;mapY=pos.y;placeRow=mapAction=-1;}
    }else if(frame.tab==PD_TAB_SETTINGS){
      if(subPage!=SubNone){
        int count=0;const Companion::Row* rows=page_rows(subPage,count);
        if(row<count){setting=rows[row];activate_setting();}
      }else if(row<int(order.size())){
        setting=order[row];activate_setting();
      }
    }
  }else if(id==DS_HIT_MAP){
    if(art){const auto cell=ds_map_cell_at(game,*art,mapView,tapX,tapY);mapX=cell.x;mapY=cell.y;mapAction=-1;}
  }else if(id==DS_HIT_MAP_PLACES){
    if(snapshot){mapPlaces=ds_map_places(*snapshot);if(!mapPlaces.empty())placeRow=0;mapAction=0;}
  }else if(id==DS_HIT_MAP_AREA){
    mapAction=-1;pd_ui_area_open(&frame,area_picked());
  }else if(id==DS_HIT_MAP_REGION){
    if(art){mapX=other_half(*art,mapX);mapAction=2;}
  }else if(id==DS_HIT_MAP_ME){
    if(snapshot){mapX=snapshot->mapX;mapY=snapshot->mapY;}mapAction=1;
  }
}

int DsCompanionUi::frame_at(int x,int y) const{
  for(int i=frame.hitCount-1;i>=0;--i){
    const pd_hit& h=frame.hits[i];
    if(x>=h.x && x<h.x+h.w && y>=h.y && y<h.y+h.h)return h.id;
  }
  return -1;
}

// The lists this companion lays out itself follow a finger as the shared ones do (pd_ui_touch): the press finds the list
// under it, and moving past the same few pixels pulls it instead of pressing a row.
constexpr int PULL_SLOP=6;
void DsCompanionUi::pull_start(int x,int y){
  tapX0=x;tapY0=y;pull=PullNone;pulled=false;
  if(listArea.holds(x,y)){
    pull=PullRows;
    pullFrom=listArea.first(placeRow>=0?placeRow:dexEntry?dexDetailRow:dexRow);
  }else if(frame.tab==PD_TAB_BAG && picker<0 && frame.overlay==PD_OVERLAY_NONE && bagAt.w>0 && bagAt.barMax>0){
    if(x>=bagAt.barX && x<bagAt.barX+bagAt.barW && y>=bagAt.barY && y<bagAt.barY+bagAt.barH){pull=PullBagBar;pulled=true;}
    else if(x>=bagAt.x && x<bagAt.x+bagAt.w && y>=bagAt.y && y<bagAt.y+bagAt.h)pull=PullBag;
    pullFrom=bagAt.scroll;
  }
}
void DsCompanionUi::pull_move(int y){
  if(pull==PullNone)return;
  if(!pulled && std::abs(y-tapY0)>PULL_SLOP)pulled=true;
  if(!pulled)return;
  if(pull==PullRows){
    if(!listArea.row)return; // the list has gone
    const int first=std::clamp(pullFrom+(tapY0-y)/listArea.row,0,listArea.last());
    int& picked=placeRow>=0?placeRow:dexEntry?dexDetailRow:dexRow;
    if(first!=listArea.first(picked))picked=std::min(first+listArea.visible/2,listArea.count-1);
  }else{
    const int span=std::max(1,bagAt.barH-bagAt.barThumb);
    const int at=pull==PullBag?pullFrom+tapY0-y:(y-bagAt.barY-bagAt.barThumb/2)*bagAt.barMax/span;
    bagAt.scroll=std::clamp(at,0,bagAt.barMax);
    bagAt.free=true;
  }
}

bool DsCompanionUi::touch(int x,int y,bool down){
  if(down){
    // What a press is on is settled where it goes down: a finger that slides off presses nothing, never the row or
    // button it happens to lift over.
    const bool first=!tapHeld;
    tapHeld=true;tapX=x;tapY=y;
    if(first){
      tapId=tap_at(x,y);tapFrameId=-1;tapFrame=false;tapClose=false;tapTab=frame.tab;
      tapWindow=picker>=0 || placeRow>=0;
      pull_start(x,y);
    }else pull_move(y);
    if(tapWindow){
      // PLACES or a settings pick-list is over the tab: its rows or nothing (a tap beside it closes it).
      if(first)tapClose=tapId<0;
      return true;
    }
    if(first){
      tapFrameId=frame_at(x,y);tapFrame=tapFrameId>=0;
      if(tapFrame)tapId=-1;
    }
    // The shared frame's own parts drag as they do under the stylus (a list, a scroll bar).
    pd_ui_touch(&frame,x,y,true);
    // SETTINGS' rows and its scroll bar are the companion's second pd_ui (the one pd_ui_options_view
    // lays out); the frame has only the tab bar and the rail. Feed both, so a drag on the bar reaches
    // settingsScroll and a tap still reaches the frame's tab bar.
    if(frame.tab==PD_TAB_SETTINGS)pd_ui_touch(&options,x,y,true);
    return true;
  }
  if(!tapHeld)return true;
  tapHeld=false;pull=PullNone;
  if(tapWindow){
    tapWindow=false;
    const int id=tapId;tapId=-1;
    if(pulled)tapClose=false;
    else if(tapClose){tapClose=false;picker=-1;placeRow=mapAction=-1;}
    else if(id>=0 && tap_at(x,y)==id)tap_act(id);
    return true;
  }
  // A drag of a list or its bar is not a tap, even when the pointer strayed off the bar before letting go.
  const bool dragged=pulled||frame.dragging||frame.barDragging||options.dragging||options.barDragging;
  pd_ui_touch(&frame,tapX,tapY,false);
  if(tapTab==PD_TAB_SETTINGS)pd_ui_touch(&options,tapX,tapY,false);
  const int id=tapId;tapId=-1;
  const bool frameTap=tapFrame;tapFrame=false;
  const int frameId=frame_at(x,y)==tapFrameId?tapFrameId:-1;tapFrameId=-1;
  if(!frameTap && !dragged && id>=0 && tap_at(x,y)==id)tap_act(id);
  // The summary's shared footer is a pd_ui, but its pages are this companion's own (INFO / STATS / LEARN). Take the hit
  // here too, or A STATS, SEL LEARN and B BACK draw without doing anything.
  if(frameTap && frame.tab==PD_TAB_PARTY && summary){
    if(frameId==HIT_SUMMARY_STATS)page=page==0?1:0;
    else if(frameId==HIT_SUMMARY_LEARN){page=page==PD_SUMMARY_LEARN?PD_SUMMARY_MOVES:PD_SUMMARY_LEARN;learnRow=0;}
    else if(frameId==HIT_SUMMARY_INFO)page=0;
    else if(frameId==HIT_BACK)summary=false;
    else if(frameId>=HIT_SUMMARY_MON && frameId<HIT_SUMMARY_MON+6){
      selected=frameId-HIT_SUMMARY_MON;page=0;learnRow=0;
    }
  }
  auto action=pd_ui_take_action(&frame);
  if(tapTab==PD_TAB_SETTINGS){const auto oa=pd_ui_take_action(&options);if(oa!=PD_ACTION_NONE)action=oa;}
  battle_action(action);
  if(action==PD_ACTION_SETTINGS_CHANGED)save();
  else if(action==PD_ACTION_TRADE_EVOLVE){if(can_evolve())evolveRequest=selected;}
  else if(action==PD_ACTION_NUZLOCKE_TOGGLE)nuz_action(true);
  else if(action==PD_ACTION_NUZLOCKE_EDIT)nuz_action(false);
  else if(action==PD_ACTION_BOX_DEPOSIT)box_move(0,frame.boxPartySlot,frame.boxTarget,-1);
  else if(action==PD_ACTION_BOX_WITHDRAW)box_move(1,-1,frame.boxShown,frame.boxSlot);
  else if(action==PD_ACTION_BOX_SWAP)box_move(2,frame.boxPartySlot,frame.boxShown,frame.boxSlot);
  if(frame.tab!=tapTab){
    pd_ui_guide_reset(&frame);
    choice=0;scroll=dexEntry=0;placeRow=mapAction=dexFilterFocus=-1;bagTabKey=-1;summary=details=false;error.clear();
  }
  return true;
}

void DsCompanionUi::wheel(int notches){
  if(!notches)return;
  // Wheel up is towards the list's start, as UP is.
  const unsigned key=notches>0?RETRO_DEVICE_ID_JOYPAD_UP:RETRO_DEVICE_ID_JOYPAD_DOWN;
  for(int n=notches>0?notches:-notches;n>0;--n)control(1u<<key);
}

// TRADE EVOS: the open summary's Pokemon evolves by trading now (the host's CHECK), with the row on.
bool DsCompanionUi::can_evolve()const{
  return hasTradeEvo && settings.tradeEvos && summary && snapshot && selected>=0 && selected<6 &&
         size_t(selected)<snapshot->party.size() && !snapshot->party[selected].egg && evolveTo[selected]>0;
}
