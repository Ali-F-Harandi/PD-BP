// SPDX-License-Identifier: GPL-3.0-or-later
// Keep DSperate's libretro lifecycle, SRAM and state format. Only presentation
// and input are adapted; there is no second launcher or save writer.
#define retro_set_environment ds_set_environment
#define retro_set_video_refresh ds_set_video_refresh
#define retro_set_input_state ds_set_input_state
#define retro_get_system_info ds_get_system_info
#define retro_get_system_av_info ds_get_system_av_info
#define retro_load_game ds_load_game
#define retro_unload_game ds_unload_game
#define retro_run ds_run
#define retro_reset ds_reset
#define retro_unserialize ds_unserialize
#include "src/libretro.cpp"
#undef retro_set_environment
#undef retro_set_video_refresh
#undef retro_set_input_state
#undef retro_get_system_info
#undef retro_get_system_av_info
#undef retro_load_game
#undef retro_unload_game
#undef retro_run
#undef retro_reset
#undef retro_unserialize
#include "companion.h"
#include "companion_ui.h"
#include "../pd_fs.h" // pd_save_path: the host's own rule for which .sav is this game's
#include "../pd_version.h"
#include "battle_strip.h"
#include "battle_moves.h"
#include "boundless.h"
#include "cart_names.h"
#include "../names_font.h"
#include "layout.h"
#include "party_view.h"
#include "bag_view.h"
#include "dex_view.h"
#include "map_view.h"
#include "guide_view.h"
#include "browser.h"
#include "data_gen.h"
#include "pk_nds_field.h"
#include "hud_window.h"
#include <ctime>
#include "pk_nds_call_memory.h"
#include "core/crypto/sha1.h"
#include <fstream>
#include <stdexcept>
extern "C" {
bool ds_unserialize(const void*, size_t); // DSperate's state loader (the included libretro.cpp's retro_unserialize)
}
// Every state this core loads (the frontend's, BOSS RETRY's) goes through here. A DSperate state carries the cart's
// save memory: loading one would put the state's (maybe older) save over the battery save the frontend then writes to
// its .srm. States never carry the save here, as the Linux host's (load_state_keeping_save) and the GB / GBA core's
// don't: the save the console held is put back, in the same buffer the frontend was given (retro_get_memory_data),
// still dirty if it was.
static bool ds_load_state_keeping_save(const void* data,size_t n){
  std::vector<uint8_t> battery;bool dirty=false;uint8_t* frontendSave=nullptr;
  if(nds&&nds->cart){battery=nds->cart->sram();dirty=nds->cart->sram_dirty();frontendSave=nds->cart->sram().data();}
  const bool ok=ds_unserialize(data,n);
  if(ok&&nds&&nds->cart&&!battery.empty()){
    auto& sram=nds->cart->sram();
    if(sram.size()==battery.size())std::memcpy(sram.data(),battery.data(),battery.size());else sram=battery;
    if(!dirty)nds->cart->clear_sram_dirty();
    if(sram.data()!=frontendSave)log(RETRO_LOG_WARN,"PokeDaisy DS: the save buffer moved on a state load\n");
  }
  if(ok&&nds)nds->io.start_rtc_clock(); // the device's time again, not the state's (Android's DSperate does the same)
  return ok;
}
extern "C" {
#include "pd_style.h"
#include "pd_tr.h"
#include "pd_ui.h"
#include "../hud.h"
#include "../quick_menu.h"
#include "../pd_env.h"
#include "../pd_look_lend.h"
#include "../side_bars.h"
#include "pd_tables.h"
#include "pd_icon.h"
}
namespace pd_ds {
// PD_DS_PERF=1: every 300 frames, where a frame's time went (ms each): DSperate's own emulation, and PokeDaisy's
// present split into composing the screens, the RGB565 copy (none where the frontend takes XRGB8888) and the HUD. Off,
// it costs a getenv at load.
bool perfOn=false;
// The last frame handed over was this layout's field picture (not the companion's or the quick menu's), and whether the
// one before was a repeat: see present_frame's skip.
bool presentedField=false,repeatedLast=false;
DsArrangement presentedArrangement;
bool same_arrangement(const DsArrangement& a,const DsArrangement& b){
  auto rect=[](const DsRect& p,const DsRect& q){return p.x==q.x&&p.y==q.y&&p.w==q.w&&p.h==q.h;};
  return rect(a.top,b.top)&&rect(a.touch,b.touch)&&a.floating==b.floating&&a.modal==b.modal&&a.useField==b.useField;
}
double perfRun=0,perfPresent=0,perfCompose=0,perfConvert=0,perfHud=0,perfLayout=0;int perfFrames=0,perfSkipped=0;
double perf_now(){timespec t;clock_gettime(CLOCK_MONOTONIC,&t);return t.tv_sec*1e3+t.tv_nsec/1e6;}
// dsperate_frameskip on a frontend with no audio buffer status callback (NXRedux, PokeDaisy's own host): nothing ever
// said a frame was late, so DSperate never skipped one. The core then times itself: a frame's work is DSperate's
// emulation and this file's drawing, not the time inside the frontend's video callback (which waits for the screen).
// Work past the budget adds up as debt; over skipDebt, the next frame's 3D raster and line output are skipped (the
// game, both CPUs and the sound run as ever), at most two in a row. A frame inside the budget pays the debt back, so a
// game that keeps up never skips. PD_DS_FRAME_BUDGET (ms) tunes the budget: a frame less what the frontend needs.
bool ownSkip=false;
double frameBudget=15.2,frameDebt=0,runStart=0,presentStart=0,frontendTime=0,frameWork=0;
constexpr double skipDebt=4.0,maxDebt=33.0;   // ms: when a skip is asked for, and the most a stall can leave owing
int skipRun=0;
void reset_skip(){frameDebt=0;skipRun=0;}
void perf_report(){
  if(!perfOn || ++perfFrames<300)return;
  const double n=perfFrames;
  std::fprintf(stderr,"PokeDaisy DS perf: emulation %.2f ms, present %.2f ms (layout %.2f, compose %.2f, rgb565 %.2f, hud %.2f) per frame, %d of %d frames skipped%s\n",
               (perfRun-perfPresent)/n,perfPresent/n,perfLayout/n,perfCompose/n,perfConvert/n,perfHud/n,
               perfSkipped,perfFrames,ownSkip?" (the core's own timing)":"");
  perfRun=perfPresent=perfCompose=perfConvert=perfHud=perfLayout=0;perfFrames=perfSkipped=0;
}
retro_environment_t environment;
int chipSent=-1; // SPEED ON SCREEN as the host last heard it (PD_ENV_SET_SPEED_CHIP): it draws the speed
// The host's FF / SPEED and SOUND values (PD_ENV_SET_PLAYBACK / GET_PLAYBACK): the SDL host owns the frame loop and the
// audio device, so the companion's rows read and write its values instead of keeping a second copy.
bool shell_playback(DsPlaybackState& state,bool write){
  if(!environment)return false;
  struct pd_playback p{state.volume,state.muted?1:0,state.ffSpeed,state.rewind?1:0,state.gameSpeed};
  if(write)return environment(PD_ENV_SET_PLAYBACK,&p);
  if(!environment(PD_ENV_GET_PLAYBACK,&p))return false;
  state.volume=p.volume<0?0:p.volume>100?100:p.volume;
  state.ffSpeed=p.ffSpeed;
  state.muted=p.muted!=0;
  state.rewind=p.rewind!=0;
  state.gameSpeed=p.gameSpeed<0?0:p.gameSpeed>PD_GAME_SPEED_COUNT-1?PD_GAME_SPEED_COUNT-1:p.gameSpeed;
  return true;
}
// The companion's ACHIEVEMENT POPUPS / PROGRESS POPUPS rows: the host's RetroAchievements switches, the same two its
// RETRO page has.
bool shell_ra_popups(DsRaPopups& state,bool write){
  if(!environment)return false;
  struct pd_ra_popups p{state.popups?1:0,state.progress?1:0};
  if(write)return environment(PD_ENV_SET_RA_POPUPS,&p);
  if(!environment(PD_ENV_GET_RA_POPUPS,&p))return false;
      state.popups = p.popups != 0;
    state.progress = p.progress != 0;
    return true;
}
// The companion's RESUME GAMES / TIPS rows: the SDL host's own (host.ini).
bool shell_app_prefs(DsAppPrefs& state,bool write){
  struct pd_app_prefs p{state.resume?1:0,state.tips?1:0};
  if(write)return environment(PD_ENV_SET_APP_PREFS,&p);
  if(!environment(PD_ENV_GET_APP_PREFS,&p))return false;
  state.resume=p.resume!=0;state.tips=p.tips!=0;
  return true;
}
// DISCORD / SEND A BUG REPORT / HELP: the host opens the link in the player's browser.
bool shell_open_url(const std::string& url){return environment(PD_ENV_OPEN_URL,const_cast<char*>(url.c_str()));}
bool shell_links(){return environment && environment(PD_ENV_OPEN_URL,nullptr);}
// CLICK SOUND / LOW HP BEEP: the host mixes a short tone; 0 click, 1 beep.
bool shell_sound(int kind){return environment && environment(PD_ENV_PLAY_SOUND,kind<0?nullptr:&kind);}
// The companion's FF row: the host's own fast-forward toggle (the menu's FF row and the hotkey share it).
bool shell_ff(bool& on,bool write){
  if(!environment)return false;
  if(write)return environment(PD_ENV_SET_FAST_FORWARD,&on);
  return environment(RETRO_ENVIRONMENT_GET_FASTFORWARDING,&on);
}
retro_video_refresh_t video;
retro_input_state_t input;
const PkNdsFieldGame* game;
// Whose screens the layouts and the battle strip follow: [game], or on a hack no hash knows the game its header and code run
// as. Read only: what writes to the game (PC, FLY, WILD) goes by [game], which a hack doesn't have.
const PkNdsFieldGame* sceneGame;
const DsBattleStyle* battleStyle=nullptr;
DsGame companionGame=DsGame::Unsupported;
bool soulSilver=false;
DsCompanion snapshot;
DsMapArt map;
std::vector<std::vector<uint32_t>> icons,hudItemIcons;
int repelFull=0;
hud_hits hudHits{};
int hudCursor=-1;
unsigned hudConsumed=0;
DsMenuKeys menuKeys; // the buttons a menu took, until they're let go
// The field HUD's own 256x192 picture, kept between frames: what it shows comes from the snapshot (read every 12th
// frame), the settings and the cursor, so it is drawn again only when one of those changes and blended over the game
// each frame. hud.c's hud_key does the same for the GB / GBA cores.
struct HudLayerKey {
  pd_settings settings;
  int right,cursor;
  bool minimal,small,pc;
  int px,w,h;             // drawn for the window (DsHudWindow): its pick
};
uint32_t hud_pixels[256*192];
HudLayerKey hudLayerKey;
hud_hits hudLayerHits{};
bool hudLayerValid=false;
// For a host that draws the HUD itself (PD_ENV_SET_HUD) and says its room in the window (PD_ENV_GET_HUD_ROOM), the HUD is
// drawn at the window's own pixels with the app's full-size parts, not blended into the 512x384 picture.
bool hudHost=false,hudWindowOn=false;
std::vector<uint32_t> hudWindowPixels,hudWindowOut; // its canvas, then as the host takes it (ARGB, 0 clear)
pd_hud hudMsg{};
void hud_send(){
  if(!hudHost || !environment)return;
  hudMsg.active=hudWindowOn?1:0;
  environment(PD_ENV_SET_HUD,&hudMsg);
}
void clear_hud_focus(){hudHits.n=0;hudCursor=-1;hudConsumed=0;hudLayerValid=false;}
bool supported=false, companion=false, quickOpen=false, swallowMenuInput=false;
bool compDimHeld=false; // the press on the dimmed game that closed the companion window: kept from the game until let go
int quickSelected=0,companionHold=0;
struct FlyDestination { int x,y; const char* name; int header=0; };
enum class FlyStage { Idle, Menu, Party, Member, Move, Town, Release };
struct FlyJob {
  FlyStage stage=FlyStage::Idle;
  unsigned started=0,ready=0,key=0,tapFrames=0;
  int slot=0,x=0,y=0;
  FlyDestination destination{};
  bool active() const {return stage!=FlyStage::Idle;}
} flyJob;
std::vector<FlyDestination> flyDestinations;
int flySelected=0,flySlot=-1;
uint32_t flyPersonality=0;
bool flyPicker=false,heldQuickConfirm=false;
int pcJob=0,flyCallJob=0;
bool flyChecking=false,autoRunThisFrame=false;
const char* flyWhy=nullptr;
constexpr size_t shortcutCapacity=6;
bool stageReady=false;
uint32_t quick_pixels[341*256];
DsCompanionUi shell;
// SIDE BARS: the companion's row, given to ds_compose and to the host (PD_ENV_SET_SIDE_BARS) when it changes; MY PICTURES
// reads <save dir>/pokedaisy/look, the GBA core's folder.
std::string sideBarsDir;
int sideBarsWas=-1;
void side_bars_sync(){
  const int mode=shell.settings.sideBars;
  if(mode==sideBarsWas)return;
  if(mode==SIDE_BARS_PICTURES)side_bars_load(sideBarsDir.c_str());
  ds_side_bars(mode);
  const pd_side_bars b{mode,sideBarsDir.c_str()};
  if(environment)environment(PD_ENV_SET_SIDE_BARS,(void*)&b);
  sideBarsWas=mode;
}
pd_achievements achievements;
// The host's RetroAchievements snapshot for the companion's ACHIEVEMENTS tab. It changes slowly, so it is fetched every
// half second (and when the tab opens), not every frame: the host builds the set's list while filling it.
void achievements_sync(){achievements.available=0;if(environment)environment(PD_ENV_GET_ACHIEVEMENTS,&achievements);
  shell.achievements=&achievements;}
DsScenePolicy scene;
DsBattleStrip battleStrip;
DsBattleTap battleTap;
DsNdsBattle battleControl; // the BATTLE tab's picks (battle_taps.h), over the strip's
DsBattleView drawnBattle,battleBalls;
std::string battleName;
std::array<uint32_t,256*192> battlePanelArt;
bool battlePanelArtValid=false;
unsigned battleHeld=0;
int holdStrip=0,restoreGrace=0;
bool battleActive=false,injectBattleTap=false,wasInBattle=false;
// BOSS RETRY: a state kept from a trainer battle's start, loaded back when the party is wiped out.
std::vector<uint8_t> bossState,bossRestoreState;
bool bossArmed=false,bossLost=false,bossRestore=false;
constexpr unsigned battleKeys=(1u<<RETRO_DEVICE_ID_JOYPAD_A)|(1u<<RETRO_DEVICE_ID_JOYPAD_B)|
  (1u<<RETRO_DEVICE_ID_JOYPAD_UP)|(1u<<RETRO_DEVICE_ID_JOYPAD_DOWN)|
  (1u<<RETRO_DEVICE_ID_JOYPAD_LEFT)|(1u<<RETRO_DEVICE_ID_JOYPAD_RIGHT);
DsArrangement arrangement;
bool manualTouch=false,fieldValid=false,fieldMenuFlow=false;
uint32_t stage[512*384],fieldFrame[256*192];
// EXPAND's picture (the app's SETTINGS > SCREEN): on a screen that isn't the DS's 4:3, the game's frame is laid on a
// canvas of the screen's shape, and the room it can't draw the map into (DSperate has no wide renderer) is a glow spread
// from the picture's own edges. 1520x576 is the most a canvas takes, the desktop core's own limit (its renderer's widest
// margins, 504 columns and 96 rows either side of the DS's 512x384): a screen past that keeps the DS's own picture.
constexpr int wideMaxW=1520,wideMaxH=576;
std::vector<uint32_t> wideStage;
int panelW=0,panelH=0;
// The glow's edge colours, per row of the left / right band and per column of the top / bottom one (x16, running sums)
// and whether they've a previous frame to ease from.
int32_t edgeBandH[2][384][3],edgeBandV[2][512][3];
int32_t edgePreH[2][385][3],edgePreV[2][513][3];
bool edgeEased=false;
// The frame handed over last: its canvas, and where the game's picture sits on it (the frontend's pointer maps through
// them).
unsigned presentedW=512,presentedH=384;
int presentedX=0,presentedY=0;
// A popup's backdrop (the held field, dimmed, and the popup's frame) stays in stage while the popup is up: ds_compose
// then draws only the live screens. fieldRevision counts fieldFrame's copies.
DsBackdrop backdrop;
unsigned fieldRevision=0;
// The HUD or the stylus cross was drawn into stage (they are part of the frame handed over): the quick menu, which
// opens over the game's picture alone, composes it again first.
bool stageMarked=false;
unsigned held_frames[16]={};
bool select_used=false, select_pulse=false;
unsigned old_buttons=0, buttons=0, tick=0, width=256, height=192;
int screen_override=0, cursor_x=128, cursor_y=96;
int layout=0; // 0 top, 1 bottom, 2 side by side, 3 stacked
// The frame as the frontend takes it: XRGB8888 as drawn, or (rgb565) converted into pixels.
bool rgb565=false;
// The companion's canvas: 341x256 (the Brick's 1024x768 at 3x) unless the frontend names its screen (pokedaisy_panel, as
// the SDL host does), then the largest whole scale that still leaves it 320x240, as the GB / GBA core's companion and
// Android's (a font pixel ~1/240-1/270 of the screen's height): a fixed 341x256 was half the width of a 1280x720 or an
// 854x480 screen and drawn 1:1 on a 640x480 one.
constexpr int uiMaxW=640,uiMaxH=480;
int uiW=341,uiH=256;
// The companion as a window over the game, for a frontend that shows one (PD_ENV_SET_COMPANION: the SDL host): the
// frontend's screen (pokedaisy_panel), and whether it does.
bool companionHost=false;
bool companionWindowed=false; // the last companion drawn was a window of the host's
bool lookLent=false;           // the host lends its MODERN drawing (pd_look_lend.h)
void choose_companion_canvas(){
  uiW=341;uiH=256;
  // The screen the picture is drawn on: the frontend's window (a resizable desktop window; the panel preset under it),
  // then the panel. EXPAND shapes the game's canvas like it (picture_canvas).
  panelW=panelH=0;
  for(const char* key:{"pokedaisy_window","pokedaisy_panel"}){
    retro_variable v{key,nullptr};
    int w=0,h=0;
    if(environment && environment(RETRO_ENVIRONMENT_GET_VARIABLE,&v) && v.value &&
       std::sscanf(v.value,"%dx%d",&w,&h)==2 && w>0 && h>0){panelW=w;panelH=h;break;}
  }
  retro_variable v{"pokedaisy_panel",nullptr};
  int w=0,h=0;
  if(!environment || !environment(RETRO_ENVIRONMENT_GET_VARIABLE,&v) || !v.value || std::sscanf(v.value,"%dx%d",&w,&h)!=2 || w<=0 || h<=0)
    return;
  panelW=w;panelH=h;
  const int s=std::max(1,std::min(w/320,h/240));
  uiW=std::clamp(w/s,320,uiMaxW);uiH=std::clamp(h/s,240,uiMaxH);
}
uint16_t pixels[uiMaxW*uiMaxH];
uint32_t ui_pixels[uiMaxW*uiMaxH],quick_stage[512*384];
// The web page's own picture of the companion, at the companion canvas's size (the page scales it to the browser).
uint32_t web_pixels[uiMaxW*uiMaxH];
// Dual-screen Linux / desktop host (PD_ENV_DUAL_SCREEN / PD_ENV_SET_SECOND_SCREEN): top screen stays on the DS top
// screen while the second display shows the DS touch screen or the companion (toggled via the host bar or L2 / R2).
bool dualHas=false, dualOn=false, dualWasOn=false;
bool dualBottomComp=false, dualTouchWas=false;
// The battle's own menu is on the touch screen: it comes back over a companion left open, until the player asks for the
// companion again in that battle (dualBattleAsked).
bool dualBattleTemp=false, dualBattleAsked=false;
bool dual_companion_shown(){return dualBottomComp && !dualBattleTemp;}
void dual_companion_toggle(){
  if(dual_companion_shown())dualBottomComp=dualBattleTemp=false;
  else{dualBattleAsked=dualBattleTemp;dualBottomComp=true;dualBattleTemp=false;}
}
int dualW=320, dualH=240;
pd_dual_screen dualState{};
uint32_t dual_pixels[uiMaxW*uiMaxH];
// The frontend's video callback, its time kept out of the frame's work (it may wait for the screen).
void show(const void* px,unsigned w,unsigned h,size_t pitch){
  if(!ownSkip){video(px,w,h,pitch);return;}
  const double t0=perf_now();
  video(px,w,h,pitch);
  frontendTime+=perf_now()-t0;
}
void submit(const uint32_t* px,unsigned w,unsigned h){
  if(!rgb565){show(px,w,h,w*4);return;}
  const double c0=perfOn?perf_now():0;
  for(unsigned i=0;i<w*h;++i)pixels[i]=ds_rgb565(px[i]);
  if(perfOn)perfConvert+=perf_now()-c0;
  show(pixels,w,h,w*2);
}

uint32_t read32(uint32_t a) {
  if (!nds || a<0x02000000 || a>0x023ffffc) return 0;
  return nds->bus.dma_read32(ds::Cpu::ARM9,a);
}
void write32(uint32_t a,uint32_t value) {
  if(nds && a>=0x02000000 && a<=0x023ffffc)nds->bus.dma_write32(ds::Cpu::ARM9,a,value);
}
// INSTANT TEXT and REUSABLE TMS (DsInstantText.kt / DsReusableTms.kt): the Gen 4 carts' printer task and
// LearnMoveToSlot found in the ARM9, patched between frames through DSperate's CPU-visible bus, which invalidates
// recompiled code. The scans are the app's own signatures and offsets.
constexpr uint32_t ARM9_BASE=0x02000000,ARM9_SCAN=0x100000,DS_TEXT_ROUTINE=0x01FFF000;
constexpr int ANY=-1;
const uint8_t DS_TEXT_CODE[]={
  0x70,0xb5,0x04,0x1c,0x00,0x25,0x20,0x1c,0xff,0xf7,0xfa,0xff,0x00,0x28,0x07,0xd1,0x01,0x35,0xff,0x2d,0x0d,0xd2,
  0x00,0x26,0x21,0x1c,0x2a,0x31,0x0e,0x70,0xf2,0xe7,0x00,0x2d,0x07,0xd0,0x01,0x28,0x04,0xd1,0x60,0x68,0xff,0xf7,
  0xe9,0xff,0x01,0x20,0x00,0xe0,0x00,0x20,0x70,0xbd,
};
struct DsTextPatch {
  bool found=false;uint32_t site=0;uint8_t original[4]{},patched[4]{},routine[sizeof DS_TEXT_CODE]{};
};
struct DsTmsPatch {
  bool found=false;uint32_t site=0;uint8_t original[2]{},patched[2]{};
};
DsTextPatch dsText;
DsTmsPatch dsTms;
unsigned dsPatchFrame=0,dsTextTries=0,dsTmsTries=0;
bool ds_bl(const std::vector<uint8_t>& b,size_t at){
  return at+3<b.size() && (b[at+1]&0xF8)==0xF0 && (b[at+3]&0xF8)==0xF8;
}
uint32_t ds_bl_target(const std::vector<uint8_t>& b,size_t at){
  const uint32_t h1=b[at]|(b[at+1]<<8),h2=b[at+2]|(b[at+3]<<8);
  int off=int((h1&0x7FF)<<12)|int((h2&0x7FF)<<1);
  if(off&0x400000)off-=0x800000;
  return uint32_t(int32_t(ARM9_BASE+at+4)+off);
}
void ds_bl_bytes(uint32_t at,uint32_t target,uint8_t out[4]){
  const int32_t off=int32_t(target)-int32_t(at+4);
  const uint16_t h1=uint16_t(0xF000|((off>>12)&0x7FF)),h2=uint16_t(0xF800|((off>>1)&0x7FF));
  out[0]=uint8_t(h1);out[1]=uint8_t(h1>>8);out[2]=uint8_t(h2);out[3]=uint8_t(h2>>8);
}
void ds_read_bytes(uint32_t at,uint8_t* out,size_t n){
  for(size_t i=0;i<n;++i)out[i]=nds->bus.dma_read8(ds::Cpu::ARM9,at+uint32_t(i));
}
void ds_write_bytes(uint32_t at,const uint8_t* in,size_t n){
  for(size_t i=0;i<n;++i)nds->bus.dma_write8(ds::Cpu::ARM9,at+uint32_t(i),in[i]);
}
bool ds_find_text(){
  static const int SIG[]={0x20,0x1C,ANY,ANY,ANY,ANY,0x00,0x28,0x04,0xD0,0x01,0x28,0x0E,0xD0,0x03,0x28,0x03,0xD0,0x10,0xBD,0x60,0x68};
  constexpr size_t SIG_SIZE=sizeof SIG/sizeof SIG[0];
  std::vector<uint8_t> ram(ARM9_SCAN);
  ds_read_bytes(ARM9_BASE,ram.data(),ram.size());
  std::vector<size_t> hits;
  for(size_t i=0;i+SIG_SIZE<=ram.size()&&hits.size()<2;i+=2){
    bool match=true;
    for(size_t k=0;k<SIG_SIZE;++k)if(SIG[k]!=ANY && ram[i+k]!=SIG[k]){match=false;break;}
    if(match && ds_bl(ram,i+2) && ds_bl(ram,i+22))hits.push_back(i);
  }
  if(hits.size()!=1)return false;
  const size_t at=hits[0];
  const uint32_t site=ARM9_BASE+uint32_t(at+2);
  const uint32_t render=ds_bl_target(ram,at+2),copy=ds_bl_target(ram,at+22);
  if(render<ARM9_BASE || render>=ARM9_BASE+ARM9_SCAN || copy<ARM9_BASE || copy>=ARM9_BASE+ARM9_SCAN)return false;
  dsText.found=true;dsText.site=site;
  std::memcpy(dsText.original,ram.data()+at+2,4);
  std::memcpy(dsText.routine,DS_TEXT_CODE,sizeof DS_TEXT_CODE);
  ds_bl_bytes(DS_TEXT_ROUTINE+8,render,dsText.routine+8);
  ds_bl_bytes(DS_TEXT_ROUTINE+42,copy,dsText.routine+42);
  ds_bl_bytes(site,DS_TEXT_ROUTINE,dsText.patched);
  return true;
}
bool ds_find_tms(){
  static const int SIG[]={0x00,0x28,ANY,0xD1,ANY,0x48,0x01,0x22,ANY,0x58,0x0C,0x23,ANY,0x68,ANY,ANY};
  constexpr size_t SIG_SIZE=sizeof SIG/sizeof SIG[0];
  std::vector<uint8_t> ram(ARM9_SCAN);
  ds_read_bytes(ARM9_BASE,ram.data(),ram.size());
  std::vector<size_t> hits;
  for(size_t i=4;i+SIG_SIZE+4<=ram.size()&&hits.size()<2;i+=2){
    bool match=true;
    for(size_t k=0;k<SIG_SIZE;++k)if(SIG[k]!=ANY && ram[i+k]!=SIG[k]){match=false;break;}
    if(match && (ram[i+15]&0xF8)==0x88 && ds_bl(ram,i-4) && ds_bl(ram,i+SIG_SIZE))hits.push_back(i);
  }
  if(hits.size()!=1)return false;
  const size_t at=hits[0];
  const int off=int8_t(ram[at+2]);
  const uint16_t b=uint16_t(0xE000|(off&0x7FF));
  dsTms.found=true;dsTms.site=ARM9_BASE+uint32_t(at+2);
  dsTms.original[0]=ram[at+2];dsTms.original[1]=ram[at+3];
  dsTms.patched[0]=uint8_t(b);dsTms.patched[1]=uint8_t(b>>8);
  return true;
}
void ds_patch_sync(){
  if(dsTms.found){
    uint8_t now[2]{};ds_read_bytes(dsTms.site,now,2);
    if(shell.settings.reusableTms && !std::memcmp(now,dsTms.original,2))ds_write_bytes(dsTms.site,dsTms.patched,2);
    else if(!shell.settings.reusableTms && !std::memcmp(now,dsTms.patched,2))ds_write_bytes(dsTms.site,dsTms.original,2);
  }
  if(dsText.found){
    uint8_t now[4]{};ds_read_bytes(dsText.site,now,4);
    if(shell.settings.instantText && !std::memcmp(now,dsText.original,4)){
      ds_write_bytes(DS_TEXT_ROUTINE,dsText.routine,sizeof dsText.routine);
      ds_write_bytes(dsText.site,dsText.patched,4);
    }else if(!shell.settings.instantText && !std::memcmp(now,dsText.patched,4))ds_write_bytes(dsText.site,dsText.original,4);
  }
}
void ds_text_tick(){
  if(!nds || companionGame==DsGame::Unsupported || !shell.gen4_patches())return;
  if(++dsPatchFrame%30)return;
  if(shell.settings.reusableTms && !dsTms.found && dsPatchFrame>=300 && dsTmsTries<20){++dsTmsTries;ds_find_tms();}
  if(shell.settings.instantText && !dsText.found && dsPatchFrame>=300 && dsTextTries<20){++dsTextTries;ds_find_text();}
  ds_patch_sync();
}
void reset_patches(){
  dsText={};dsTms={};dsPatchFrame=dsTextTries=dsTmsTries=0;
}
void set_wild_rates(){
  const auto now=std::time(nullptr);
  const auto* local=std::localtime(&now);
  const int savedMonth=ds_unova_month(nds->bus.main_ram.get(),nds->bus.main_ram_size(),companionGame);
  const int month=savedMonth>=1 && savedMonth<=12?savedMonth:local?local->tm_mon+1:1;
  const auto rates=ds_wild_rates(companionGame,month,soulSilver);
  pk_nds_field_set_rates(rates.triples,rates.count);
  pk_nds_field_reset_wild();
}
void clear_battle() {
  battleStrip={};battleTap={};drawnBattle={};battleBalls={};battleName.clear();battlePanelArtValid=false;
  battleHeld=0;holdStrip=restoreGrace=0;battleActive=injectBattleTap=wasInBattle=false;
}
bool wants_strip() {
  return !dualOn && sceneGame && battleStyle && shell.battleStrip && (shell.layout==DS_ONE || shell.one_screen()) && !screen_override &&
    !manualTouch && !companion && !quickOpen;
}
DsBattleView battle_view(int bits) {
  if(!wants_strip() || (buttons&(1u<<RETRO_DEVICE_ID_JOYPAD_SELECT)))return {};
  return ds_read_battle(sceneGame,read32,bits);
}
void quick_notice(const char* label);
void refresh_battle_companion();
// SHINY ALERT: one battle read at the start of each wild battle, its foe's shiny bit from the party record.
bool shinyBattleCounted=false;
void update_shiny_alert(int field) {
  if(!(field&PK_NDS_FIELD_BATTLE)){shinyBattleCounted=false;return;}
  if(shinyBattleCounted || !shell.settings.shinyAlert || !game || companionGame==DsGame::Unsupported)return;
  refresh_battle_companion();
  if(!shell.battle.valid)return;
  shinyBattleCounted=true;
  if(shell.battle.isTrainer)return; // a hunt counts wild battles only
  const auto& foe=shell.battle.battlers[PD_POS_OPPONENT_LEFT];
  if(!foe.species || !foe.hasIvs){shinyBattleCounted=false;return;} // the party record was not read yet
  const int battleNo=shell.shinyCount+1; // this battle's place in the hunt, before the reset
  if(shell.shiny_wild(foe.shiny)){
    bool off=false;
    if(shell.ffFn)shell.ffFn(off,true);
    shell.ff=false;
    char text[128];
    std::snprintf(text,sizeof text,"Shiny %s after %d wild battles! Fast-forward stopped.",
                  ds_species(foe.species,companionGame),battleNo);
    quick_notice(text);
  }
}
// SHINY HUNT: the active hunt's count on the HUD (FieldHud's HuntCount), its file and counter fed about once a second.
int64_t wall_ms(){return int64_t(std::time(nullptr))*1000;}
void hunt_hud(hud_state& state){
  const pd_hunt* h=!(shell.settings.hudHidden>>PD_HUD_HUNT&1) && shell.hunt_going()?pd_hunt_active():nullptr;
  state.hunting=h!=nullptr;
  state.huntCount=h?h->count:0;
  state.huntTarget=h?h->target:0;
  const int odds=h?pd_hunt_odds_of(h):0;
  state.huntChance=h && odds>0?int(pd_hunt_chance_by(h->count,odds)*100):-1;
}
void hunt_run(unsigned frame){
  if(frame%60 || companionGame==DsGame::Unsupported || !shell.hunt_going())return;
  auto save=ds_read_companion(nds->bus.main_ram.get(),nds->bus.main_ram_size(),companionGame);
  pd_snapshot battle{};
  ds_read_battle_companion(game,read32,nds->bus.main_ram.get(),nds->bus.main_ram_size(),save,battle);
  const pd_hunt_found f=shell.hunt_tick(save,battle,wall_ms());
  if(!f.any)return;
  char text[160];
  const char* name=ds_species(f.species,companionGame);
  if(f.repeat)std::snprintf(text,sizeof text,"Same %s as last time: wait a moment longer before you go",name);
  else if(f.phase)std::snprintf(text,sizeof text,"SHINY %s! A phase after %d: the hunt goes on",name,f.count);
  else std::snprintf(text,sizeof text,"SHINY %s! Found after %d",name,f.count);
  if(!f.repeat){ // fast-forward stops for a shiny, as SHINY ALERT
    bool off=false;
    if(shell.ffFn)shell.ffFn(off,true);
    shell.ff=false;
  }
  quick_notice(text);
}
void update_battle(unsigned pressed,int field) {
  battleHeld&=buttons;
  // A pick from the companion's BATTLE tab: its window goes, and the game's own buttons are pressed under it, the player's
  // keys staying out until it's played.
  if(battleControl.busy()){
    companion=false;
    battleHeld|=buttons&battleKeys;
    battleTap=battleControl.tick();
    injectBattleTap=true;
    return;
  }
  battleControl.tick();
  if(!wants_strip() || (buttons&(1u<<RETRO_DEVICE_ID_JOYPAD_SELECT))) {
    battleStrip={};battleTap={};injectBattleTap=false;return;
  }
  if(!(field&PK_NDS_FIELD_BATTLE))battleStrip.battle_over();
  const auto view=battle_view(field);
  if(view.panel!=DsBattlePanel::Native)battleHeld|=buttons&battleKeys;
  if(restoreGrace>0){--restoreGrace;pressed=0;}
  auto hit=[&](unsigned id){return bool(pressed&(1u<<id));};
  battleStrip.select(view,
    hit(RETRO_DEVICE_ID_JOYPAD_RIGHT)-hit(RETRO_DEVICE_ID_JOYPAD_LEFT),
    hit(RETRO_DEVICE_ID_JOYPAD_DOWN)-hit(RETRO_DEVICE_ID_JOYPAD_UP),
    hit(RETRO_DEVICE_ID_JOYPAD_A),hit(RETRO_DEVICE_ID_JOYPAD_B));
  injectBattleTap=battleStrip.tapFrames>0;
  battleTap=battleStrip.tick();
}
void clear_field_actions() {
  pcJob=flyCallJob=0;
  flyChecking=autoRunThisFrame=false;
  flyWhy=nullptr;
  pk_nds_field_reset_wild();
  pk_nds_call_reset();
}

void clear() {
  shell.hunt_save();
  ds_hunt_hooks(DsGame::Unsupported,nullptr);
  shinyBattleCounted=false;
  clear_field_actions();
  clear_hud_focus();
  stageReady=false;
  pk_nds_field_set_rates(nullptr,0);
  shell.dexArt={};shell.dexPage={};shell.dexCachedSpecies=0;
  clear_battle();
  flyJob={};flyPicker=heldQuickConfirm=false;flyDestinations.clear();
  supported=companion=quickOpen=select_used=select_pulse=false;quickSelected=0; game=sceneGame=nullptr; ds_battle_use_retail(); snapshot={};map={};icons.clear();hudItemIcons.clear();repelFull=0;
  companionHold=0;
  battleStyle=nullptr;
  companionGame=DsGame::Unsupported;
  soulSilver=false;
  old_buttons=buttons=tick=0;std::fill(held_frames,held_frames+16,0);
  screen_override=0;cursor_x=128;cursor_y=96;layout=0;
  presentedW=512;presentedH=384;presentedX=presentedY=0;edgeEased=false;
  scene.reset();arrangement={};manualTouch=fieldValid=fieldMenuFlow=false;
  backdrop={};
  dualHas=dualOn=dualWasOn=dualBottomComp=dualTouchWas=dualBattleTemp=dualBattleAsked=false;
  dualW=320;dualH=240;dualState={};shell.second={};
}
bool env(unsigned cmd,void* data) {
  if(cmd==RETRO_ENVIRONMENT_SET_VARIABLES) {
    auto vars=static_cast<const retro_variable*>(data);
    std::vector<retro_variable> all;
    for(;vars && vars->key;++vars)all.push_back(*vars);
    all.push_back({"pokedaisy_ds_layout","Initial DS layout (saved companion settings take priority); auto|top|bottom|stacked"});
    all.push_back({"pokedaisy_ds_hud","Initial party HUD (saved companion settings take priority); enabled|disabled"});
    all.push_back({nullptr,nullptr});
    return environment(cmd,all.data());
  }
  if(cmd==RETRO_ENVIRONMENT_SET_PIXEL_FORMAT) {
    // DSperate's own XRGB8888 where the frontend takes it: a frontend converts whatever it is given to its screen's
    // format (NXRedux: either one to RGBA, in NEON), so a pass to RGB565 here was the same work done twice. RGB565 only
    // for a frontend that takes nothing else.
    retro_pixel_format f=RETRO_PIXEL_FORMAT_XRGB8888;
    rgb565=!environment(cmd,&f);
    if(!rgb565)return true;
    f=RETRO_PIXEL_FORMAT_RGB565;
    return environment(cmd,&f);
  }
  if(cmd==RETRO_ENVIRONMENT_SET_AUDIO_BUFFER_STATUS_CALLBACK && data) {
    // Refused: the wrapper would turn dsperate_frameskip off. Keep it, on the core's own timing.
    ownSkip=!environment(cmd,data);
    return true;
  }
  return environment(cmd,data);
}
void geometry(unsigned w,unsigned h) {
  if(width==w && height==h)return;
  width=w;height=h;
  retro_game_geometry g{w,h,std::max(w,(unsigned)wideMaxW),std::max(h,(unsigned)wideMaxH),float(w)/h};
  environment(RETRO_ENVIRONMENT_SET_GEOMETRY,&g);
}
/* EXPAND's canvas (the desktop core's frame_canvas): the screen's shape around the picture's own 384 high, so the host
 * fills the screen with the game rather than showing the DS's 4:3 in bars. False keeps 512x384: ORIGINAL, a pinned DS
 * layout, or a frontend that names no screen. A screen peek keeps the canvas (the peeked screen is drawn in the picture's
 * place), so R2 doesn't resize the picture. There are no ZOOM steps (shell.expandZoom is off here): DSperate draws nothing
 * past the screens, so a step out could only shrink the game into room it can't fill. */
bool picture_canvas(int& cw,int& ch){
  cw=512;ch=384;
  if(!shell.hasExpand || shell.settings.aspect==PD_ASPECT_ORIGINAL)return false;
  if(shell.layout!=DS_ONE || panelW<=0 || panelH<=0)return false;
  const double aspect=(double)panelW/panelH;
  if(aspect>=4.0/3.0){cw=(int)std::lround(384.0*aspect);ch=384;}
  else{cw=512;ch=(int)std::lround(512.0/aspect);}
  if(cw<512||ch<384||cw>wideMaxW||ch>wideMaxH){cw=512;ch=384;return false;}
  return cw>512||ch>384;
}
/* The room a wide screen leaves is a glow spread from the picture's own edge pixels, the recipe pk_wide.c uses where it
 * can't draw past the screen: each room pixel takes the colour of the edge band it is nearest, blurred over more of that
 * edge the further out it is and dimmed towards the canvas's edge, so it follows the game (a floor, a battle's sky, a
 * flash) without inventing anything. A copy of the scene, ds_compose's spare-room cover, read as a second picture at
 * another scale beside the real one, with the picture's edges cutting across it. Past a corner the farther-off side
 * wins. The edge colours are eased over frames, so sprites and text passing the edge don't flicker the glow. */
void ambient_room(uint32_t* out,int w,int h,const uint32_t* frame,int ox,int oy){
  constexpr int band=12;
  for(int side=0;side<2;++side){
    const int x0=side?512-band:0, y0=side?384-band:0;
    for(int c=0;c<3;++c)edgePreH[side][0][c]=edgePreV[side][0][c]=0;
    for(int y=0;y<384;++y){
      int32_t sum[3]={0,0,0};
      for(int x=x0;x<x0+band;++x){
        const uint32_t v=frame[y*512+x];
        sum[0]+=(v>>16)&255;sum[1]+=(v>>8)&255;sum[2]+=v&255;
      }
      for(int c=0;c<3;++c){
        const int32_t now=sum[c]*16/band;
        edgeBandH[side][y][c]=edgeEased?(edgeBandH[side][y][c]+now)/2:now;
        edgePreH[side][y+1][c]=edgePreH[side][y][c]+edgeBandH[side][y][c];
      }
    }
    for(int x=0;x<512;++x){
      int32_t sum[3]={0,0,0};
      for(int y=y0;y<y0+band;++y){
        const uint32_t v=frame[y*512+x];
        sum[0]+=(v>>16)&255;sum[1]+=(v>>8)&255;sum[2]+=v&255;
      }
      for(int c=0;c<3;++c){
        const int32_t now=sum[c]*16/band;
        edgeBandV[side][x][c]=edgeEased?(edgeBandV[side][x][c]+now)/2:now;
        edgePreV[side][x+1][c]=edgePreV[side][x][c]+edgeBandV[side][x][c];
      }
    }
  }
  edgeEased=true;
  const int reach[4]={ox,w-512-ox,oy,h-384-oy};
  for(int y=0;y<h;++y){
    uint32_t* to=out+(size_t)y*w;
    const int py=y-oy;
    const bool ownRow=py>=0&&py<384;
    for(int x=0;x<w;++x){
      const int px=x-ox;
      if(ownRow&&px>=0&&px<512)continue; // the picture's own pixels, copied whole after the room
      const int dx=px<0?-px:px>=512?px-511:0, dy=py<0?-py:py>=384?py-383:0;
      const bool across=dx>=dy; // the left / right band, else the top / bottom one
      const int side=across?(px>=512):(py>=384);
      const int d=across?dx:dy, len=across?384:512;
      const int at=std::clamp(across?py:px,0,len-1);
      const int32_t (*pre)[3]=across?edgePreH[side]:edgePreV[side];
      const uint32_t exact=across?frame[at*512+(side?511:0)]:frame[(side?383:0)*512+at];
      const int far=reach[across?side:2+side];
      const int r=2+d*3/4; // the glow spreads as it goes out
      int bright=256-136*(d-1)/(far>1?far-1:1); // full at the game's edge, about half at the canvas's
      if(bright<120)bright=120;
      const int seam=d>=4?256:d*64; // the first pixels lean on the edge itself
      const int lo=std::max(at-r,0), hi=std::min(at+r,len-1);
      uint32_t v=0;
      for(int c=0;c<3;++c){
        const int32_t blur=(pre[hi+1][c]-pre[lo][c])/(hi-lo+1)/16;
        const int32_t e=(exact>>(16-8*c))&255;
        const int32_t mixed=(e*(256-seam)+blur*seam)>>8;
        v|=uint32_t((mixed*bright)>>8)<<(16-8*c);
      }
      to[x]=v;
    }
  }
  for(int y=0;y<384;++y)std::copy_n(frame+y*512,512,out+(size_t)(y+oy)*w+ox);
}
extern std::string notice;
extern unsigned noticeFrames;
void refresh(bool keepGuide=false) {
  auto next=ds_read_companion(nds->bus.main_ram.get(),nds->bus.main_ram_size(),companionGame);
  ds_read_boxes(nds->bus.main_ram.get(),nds->bus.main_ram_size(),companionGame,next,&shell.dexArt);
  // ITEM POPUPS: an item the bag gained since the last read gets a short notice.
  if(shell.settings.itemPopups && snapshot.valid && next.valid){
    for(const auto& item:next.bag){
      int old=0;
      for(const auto& had:snapshot.bag)if(had.id==item.id)old=had.count;
      if(item.count>old){notice="Got "+std::string(ds_item(item.id,companionGame));noticeFrames=120;}
    }
  }
  // An invalid transient read can occur as the game decrypts a record in
  // place. Keep the last coherent snapshot.
  if(next.valid){
    snapshot=std::move(next);
    shell.guideLoadedPage=-1;
    pd_ui_guide_reset(&shell.frame);
  }
  ds_map_update(map,snapshot);
  hudLayerValid=false;
}
void refresh_battle_companion(){
  ds_read_battle_companion(game,read32,nds->bus.main_ram.get(),nds->bus.main_ram_size(),snapshot,shell.battle);
  ds_battle_party(snapshot,shell.battle);
  shell.update_battle();
}
void choose_layout() {
  int bits=sceneGame?pk_nds_field_state(sceneGame,read32,nullptr,0):0;
  const bool inBattle=bits&PK_NDS_FIELD_BATTLE;
  // A screen peek in the overworld shouldn't carry into the next fight.
  // Screen changes made during a fight still give access to the native panel.
  if(inBattle&&!wasInBattle&&shell.layout==DS_ONE&&shell.battleStrip){
    screen_override=0;
    manualTouch=false;
  }
  wasInBattle=inBattle;
  auto one_colour=[](const uint32_t* px){
    uint32_t first=px[0]&0xffffff;
    for(int gy=0;gy<12;++gy)for(int gx=0;gx<16;++gx)
      if((px[(gy*16+8)*256+gx*16+8]&0xffffff)!=first)return false;
    return true;
  };
  bool topBlank=one_colour(nds->gpu.framebuffer(0)),bottomBlank=one_colour(nds->gpu.framebuffer(1));
  const bool fieldApp=!inBattle&&(bits&PK_NDS_FIELD_MENU);
  const bool fieldScreen=bits&PK_NDS_FIELD_SCREEN;
  const bool nativeX=(buttons&~hudConsumed&(1u<<RETRO_DEVICE_ID_JOYPAD_X)) &&
    shell.companion_id()!=RETRO_DEVICE_ID_JOYPAD_X && shell.screen_id()!=RETRO_DEVICE_ID_JOYPAD_X;
  if(fieldApp || (fieldScreen&&nativeX))fieldMenuFlow=true;
  else if(inBattle || (fieldScreen&&!(bits&PK_NDS_FIELD_LOCKED)&&!topBlank))fieldMenuFlow=false;
  if(topBlank&&!bottomBlank)bits|=PK_NDS_FIELD_TOUCH;
  const auto view=battle_view(bits);
  const bool stripWasUp=battleActive;
  battleActive=view.panel!=DsBattlePanel::Native;
  // BOSS RETRY: keep the state a trainer battle starts from, and load it back if the party is wiped out.
  if(battleActive && shell.settings.bossRetry){
    if(view.trainer && !bossArmed){
      const size_t n=retro_serialize_size();
      if(n){bossState.resize(n);if(retro_serialize(bossState.data(),n))bossArmed=true;else bossState.clear();}
    }
    if(bossArmed && tick%12==0){
      if(!snapshot.valid)refresh(true);
      bool all=!snapshot.party.empty();
      for(const auto& m:snapshot.party)if(m.hp>0)all=false;
      if(all)bossLost=true;
    }
  }
  if(stripWasUp && !battleActive && bossArmed){
    if(bossLost && !bossState.empty()){bossRestoreState=std::move(bossState);bossRestore=true;}
    bossArmed=bossLost=false;bossState.clear();
  }
  // FF MODE > SMART: tell the host when the game waits for the player, so FF runs at 1x there.
  if(environment){
    bool ffWait=!shell.settings.ffNormal && battleActive && (view.panel==DsBattlePanel::Actions || view.panel==DsBattlePanel::Moves);
    if(!ffWait && !shell.settings.ffNormal && sceneGame && !(bits&PK_NDS_FIELD_SCREEN))ffWait=true;
    environment(PD_ENV_SET_FF_WAIT,&ffWait);
  }
  // LOW HP BEEP: a short beep while a battle runs and a party member is in the red, once every 90 frames.
  if(battleActive && shell.settings.lowHpBeep && shell.settings.audioEffects && shell.soundFn && tick%90==0){
    if(!snapshot.valid || tick%12==0)refresh(true);
    bool low=false;
    for(const auto& m:snapshot.party)if(m.hp>0 && m.maxHp>0 && m.hp*5<=m.maxHp)low=true;
    if(low)shell.soundFn(PD_SOUND_BEEP);
  }
  if(battleActive){
    const bool changed=drawnBattle.panel!=view.panel || drawnBattle.personality!=view.personality ||
       drawnBattle.partySlot!=view.partySlot || drawnBattle.species!=view.species ||
       (view.panel==DsBattlePanel::Moves &&
        (drawnBattle.moves!=view.moves || drawnBattle.pp!=view.pp));
    if(changed)battlePanelArtValid=false;
    // The ball rows change with the turn, and the command panel comes up once a turn: read them then, and whenever it
    // comes back after the strip was away (a turn spent in the bag or on a failed run never opens the moves).
    if(changed || !stripWasUp){
      battleBalls=view;
      if(view.panel==DsBattlePanel::Actions && companionGame!=DsGame::Unsupported)
        ds_read_battle_balls(game,read32,nds->bus.main_ram.get(),nds->bus.main_ram_size(),
                             ds_read_companion(nds->bus.main_ram.get(),nds->bus.main_ram_size(),companionGame),battleBalls);
    }
    if(supported && !battlePanelArtValid){
      const auto* lower=nds->gpu.framebuffer(1);
      const bool ready=view.panel==DsBattlePanel::Actions?ds_platinum_has_command_art(lower):
        ds_platinum_has_move_art(lower,view);
      if(ready){
        std::copy_n(lower,battlePanelArt.size(),battlePanelArt.begin());
        battlePanelArtValid=true;
      }
    }
    if(drawnBattle.personality!=view.personality || drawnBattle.partySlot!=view.partySlot ||
       drawnBattle.species!=view.species || battleName.empty()){
      battleName=ds_battle_species(view);
      if(companionGame!=DsGame::Unsupported){
        // The prompt names the Pokemon as the game does, by its nickname: Gen 4 finds it by personality, Gen 5 by its
        // party slot (its battler carries no personality), the species checked either way.
        const auto party=ds_read_companion(nds->bus.main_ram.get(),nds->bus.main_ram_size(),companionGame).party;
        const auto mon=view.gen5?
          (view.partySlot>=0 && size_t(view.partySlot)<party.size()?party.begin()+view.partySlot:party.end()):
          std::find_if(party.begin(),party.end(),[&](const DsMon& candidate){return candidate.personality==view.personality;});
        if(mon!=party.end() && ds_base_species(mon->species,companionGame)==view.species && !mon->nickname.empty())battleName=mon->nickname;
      }
    }
    drawnBattle=view;
    drawnBattle.balls=battleBalls.balls;
    drawnBattle.partyBalls=battleBalls.partyBalls;drawnBattle.foeBalls=battleBalls.foeBalls;
    holdStrip=18;
  }else if(!wants_strip() || !inBattle || ((bits&PK_NDS_FIELD_TOUCH_BATTLE_MENU) &&
            !(battleStrip.moveCommitFrames>0&&battleStrip.cancelingMove))){
    holdStrip=0;drawnBattle={};battlePanelArtValid=false;
  }else if(holdStrip>0 && !(bits&PK_NDS_FIELD_TOUCH_FADES)){
    --holdStrip;
  }
  // Keep the stale move panel off the screen during a single-battle commit.
  // Explicit native transitions (including Bag and party) retain their fade.
  int displayBits=bits;
  if(inBattle&&battleStrip.moveCommitFrames>0&&!(bits&PK_NDS_FIELD_TOUCH_FADES))
    displayBits&=~(PK_NDS_FIELD_TOUCH|PK_NDS_FIELD_TOUCH_BATTLE_MENU);
  // PIP already exposes the native battle panel; it must not float twice.
  scene.tick(displayBits,topBlank,bottomBlank,!battleActive&&(shell.autoBattles||wants_strip())&&shell.layout!=DS_PIP);
  if(dualOn){
    // Dual-screen Linux host: the top display always shows the DS top screen alone; the host places the DS touch
    // screen or the companion on the second display and handles SWAP SCREENS by swapping the two physical displays.
    arrangement={{0,0,512,384},{},false,false,false};
    layout=0;
    if(!(bits&PK_NDS_FIELD_BATTLE))dualBattleAsked=false;
    dualBattleTemp=dualBottomComp && !companion && !dualBattleAsked && (bits&PK_NDS_FIELD_TOUCH_BATTLE_MENU)!=0;
    if(scene.hud&&!scene.dark&&!(bits&PK_NDS_FIELD_LOCKED)){std::memcpy(fieldFrame,nds->gpu.framebuffer(0),sizeof fieldFrame);fieldValid=true;++fieldRevision;}
    return;
  }
  dualBattleTemp=false;
  int mode=screen_override==1?DS_BOTTOM:screen_override==2?DS_TOP:shell.layout;
  // SINGLE SCREEN: one screen only, whatever DS LAYOUT was saved; off restores it.
  if(shell.one_screen() && screen_override==0)mode=DS_ONE;
  arrangement=ds_arrange(mode,scene,sceneGame!=nullptr,manualTouch&&screen_override==0);
  // DS TOUCH SCREEN: STRETCH draws the peeked touch screen over the whole picture.
  if(screen_override==1 && shell.settings.touchStretch)arrangement={{},{0,0,512,384},false,false,false};
  // SWAP SCREENS: the top and touch screens trade places.
  if(shell.swap_screens() && !arrangement.floating && !arrangement.modal &&
     arrangement.top.w>0 && arrangement.touch.w>0){const DsRect t=arrangement.top;arrangement.top=arrangement.touch;arrangement.touch=t;}
  if(mode==DS_ONE&&!manualTouch&&sceneGame&&!supported){
    arrangement=ds_arrange_one_screen(arrangement,scene,bits,topBlank,fieldValid,fieldMenuFlow);
  }else if(mode==DS_ONE&&!manualTouch&&fieldValid&&fieldMenuFlow&&!inBattle){
    // Present the last field image through the game's loading fades. The
    // native menu is shown only once the screen(s) it needs are drawn.
    if(fieldApp&&(bits&PK_NDS_FIELD_TOP_ONLY)&&!topBlank)
      arrangement={{80,60,352,264},{},false,true,true};
    else if(fieldApp&&!(bits&(PK_NDS_FIELD_TOP_ONLY|PK_NDS_FIELD_TOUCH_ONLY))&&!topBlank&&!bottomBlank)
      arrangement={{0,96,256,192},{256,96,256,192},false,true,true};
    else if(topBlank || (fieldApp&&!(bits&PK_NDS_FIELD_TOUCH_ONLY)))
      arrangement={{},{},false,false,true};
  }
  if(battleActive && !scene.dark)arrangement={{0,0,512,384},{}};
  layout=mode==DS_BOTTOM?1:mode==DS_SIDE?2:mode==DS_STACKED?3:0;
  if(scene.hud&&!scene.dark&&!(bits&PK_NDS_FIELD_LOCKED)){std::memcpy(fieldFrame,nds->gpu.framebuffer(0),sizeof fieldFrame);fieldValid=true;++fieldRevision;}
}
// The SDL host's mouse / touch, while the companion owns the picture: the same shell.touch path the
// Windows core's pointer and the web page use. The host exposes it as RETRO_DEVICE_POINTER over the
// companion canvas, so a held press reports the moving position and a scroll bar can be dragged.
void companion_pointer() {
  static bool wasDown=false;
  if(companionWindowed){wasDown=false;return;} // its window's own mouse (draw_companion), in the window's pixels
  if(compDimHeld && companion){ // the press that opened it (the HUD's, the quick menu's), until it's let go
    if(!input || !input(0,RETRO_DEVICE_POINTER,0,RETRO_DEVICE_ID_POINTER_PRESSED))compDimHeld=false;
    wasDown=false;
    return;
  }
  if(!companion || dualOn){
    if(wasDown){shell.touch(0,0,false);wasDown=false;}
    return;
  }
  if(!input){wasDown=false;return;}
  const int nx=input(0,RETRO_DEVICE_POINTER,0,RETRO_DEVICE_ID_POINTER_X);
  const int ny=input(0,RETRO_DEVICE_POINTER,0,RETRO_DEVICE_ID_POINTER_Y);
  const bool down=input(0,RETRO_DEVICE_POINTER,0,RETRO_DEVICE_ID_POINTER_PRESSED)!=0;
  const int x=std::clamp((nx+0x7FFF)*int(uiW)/0xFFFE,0,int(uiW)-1);
  const int y=std::clamp((ny+0x7FFF)*int(uiH)/0xFFFE,0,int(uiH)-1);
  if(down||wasDown)shell.touch(x,y,down);
  wasDown=down;
}
// The web page's state: its server running (the host's PD_ENV_WEB_COMPANION), and the press it had last frame.
bool webOn=false, webWasDown=false;
void draw_companion() {
  hudWindowOn=false;
  presentedField=false;
  // The host sends the panel again when its window changes size (a desktop window, gamescope): looked at twice a second.
  static unsigned panelCheck=0;
  if(panelCheck++%30==0)choose_companion_canvas();
  // As a window (a screen that holds the companion at 2x or more): the game's last picture stays, dimmed, at its own size,
  // and the companion goes to the host in a picture of its own, in the middle of the window (the app's COMPANION VIEW).
  int cw=0,ch=0;
  companionWindowed=companionHost && pd_companion_size(panelW,panelH,uiMaxW,uiMaxH,&cw,&ch);
  if(companionWindowed){
    static uint32_t dimmed[512*384];
    for(int i=0;i<512*384;++i){
      const uint32_t p=stage[i];
      dimmed[i]=0xFF000000u|(((p>>16&255)*115/255)<<16)|(((p>>8&255)*115/255)<<8)|((p&255)*115/255);
    }
    // The companion PD_COMPANION_PAD inside the window's picture, its backdrop running on under the padding. VIEW MODERN /
    // a smooth font: at the host's own pixels, with its drawing on for this picture alone (PD_ENV_GET_LOOK).
    const bool lentWas=lookLent;
    const int fine=pd_look_lend_fine(pd_look_lend_ask(environment,cw,ch,&lookLent),&shell.settings);
    if(lookLent!=lentWas)shell.build_order(); // VIEW and the smooth FONT TYPEs come with the host's drawing
    static std::vector<uint32_t> picture,inner_pixels;
    const size_t need=size_t(cw)*ch*fine*fine;
    if(picture.size()<need){picture.resize(need);inner_pixels.resize(need);}
    const int pad=PD_COMPANION_PAD,iw=cw-2*pad,ih=ch-2*pad;
    pd_canvas c;pd_canvas_init_scaled(&c,cw,ch,picture.data(),fine);
    pd_fill(&c,0,0,cw,ch,0);
    pd_canvas inner;pd_canvas_init_scaled(&inner,iw,ih,inner_pixels.data(),fine);
    if(fine>1)pd_modern_suspend(false);
    shell.backdropFrame=&c;shell.backdropX=shell.backdropY=pad;
    shell.draw(&inner,snapshot,companionGame!=DsGame::Unsupported,map,icons);
    shell.backdropFrame=nullptr;
    pd_canvas_copy(&c,pad,pad,&inner,0,0,iw,ih);
    pd_window_edge(&c,pd_cur->title,pd_cur->titleCount,4); // the app's WindowFrame
    if(fine>1){pd_modern_suspend(true);pd_look_apply(nullptr,nullptr);}
    pd_companion msg{};msg.pixels=picture.data();msg.src_w=cw*fine;msg.src_h=ch*fine;msg.active=1;
    environment(PD_ENV_SET_COMPANION,&msg);
    // The host's mouse over the window (its answer, in the picture's pixels): a press in it is the companion's, as a tap
    // (the Windows core's); a press on the dimmed game beside it closes it, and stays out of the game until let go.
    static bool touchWas=false;
    const bool on=msg.ptr_valid&&msg.ptr_down;
    if(on&&!touchWas&&!compDimHeld&&!msg.ptr_inside){compDimHeld=true;companion=false;}
    else if(on&&(msg.ptr_inside||touchWas)&&!compDimHeld){shell.touch(msg.ptr_x-pad,msg.ptr_y-pad,true);touchWas=true;}
    else if(!on&&touchWas){shell.touch(msg.ptr_x-pad,msg.ptr_y-pad,false);touchWas=false;}
    if(!on)compDimHeld=false;
    geometry(512,384);
    submit(dimmed,512,384);
    return;
  }
  if(companionHost){pd_companion none{};environment(PD_ENV_SET_COMPANION,&none);}
  // LIGHT COMPANION: draw every other frame; the panel keeps the last picture between them.
  static unsigned lightDrawn;
  static int drawnFine=1;
  if(shell.settings.lightCompanion && lightDrawn && tick-lightDrawn<2){
    geometry(uiW*drawnFine,uiH*drawnFine);submit(ui_pixels,uiW*drawnFine,uiH*drawnFine);return;
  }
  lightDrawn=tick;
  // Filling the picture (a screen too small for the window) at the panel's own pixels, as the window is drawn: the
  // frame that many times larger, within the frontend's maximum (uiMax: 640x480's 320x240 canvas at 2). Not while the
  // web page shows the frame live (it reads it a pixel a unit).
  int fine=1;
  if(panelW>0 && panelH>0 && !webOn){
    const bool lentWas=lookLent;
    pd_look_lend_ask(environment,uiW,uiH,&lookLent);
    if(lookLent!=lentWas)shell.build_order();
    if(lookLent && pd_wants_fine_canvas(&shell.settings)){
      fine=std::min({panelW/uiW,panelH/uiH,4});
      while(fine>1 && (uiW*fine>uiMaxW || uiH*fine>uiMaxH))fine--;
      if(fine<1)fine=1;
    }
  }
  drawnFine=fine;
  pd_canvas c;pd_canvas_init_scaled(&c,uiW,uiH,ui_pixels,fine);
  if(fine>1)pd_modern_suspend(false);
  shell.draw(&c,snapshot,companionGame!=DsGame::Unsupported,map,icons);
  if(fine>1){pd_modern_suspend(true);pd_look_apply(nullptr,nullptr);}
  geometry(uiW*fine,uiH*fine);
  submit(ui_pixels,uiW*fine,uiH*fine);
}
// The host's web companion (PD_ENV_WEB_COMPANION; the GB / GBA core answers it the same way). Called once a frame: the
// host says whether its page is up, and the page's press lands on the companion itself, never on the game.
void web_poll() {
  pd_web_companion web{};
  bool forwarding=false;
  const bool known=environment && environment(RETRO_ENVIRONMENT_GET_FASTFORWARDING,&forwarding);
  // Fast-forward: the page keeps the last picture, as the GB / GBA core's page does.
  webOn=environment && !(known&&forwarding) && environment(PD_ENV_WEB_COMPANION,&web) && web.enabled;
  if(!webOn) {
    if(webWasDown)shell.touch(0,0,false);
    webWasDown=false;
    return;
  }
  static unsigned canvasCheck=0;
  if(!companion && canvasCheck++%30==0)choose_companion_canvas(); // the frontend's window can change mid-game
  // The page is a second screen: its press works the companion whether or not the PC has that companion open. When the
  // PC has it open the page shows the PC's own frame, at the same canvas size; both land on the same hits.
  if(web.down)shell.touch(web.x*uiW/65535,web.y*uiH/65535,true);
  // The page reports where it let go, and that is where the release lands: a row, button or slot runs only when the tap
  // comes up on it, as the Windows core's mouse does. (The GB / GBA core's page needs no position on release: its pd_ui
  // keeps the press itself, so a release at 0,0 still runs the tap.)
  else if(webWasDown)shell.touch(web.x*uiW/65535,web.y*uiH/65535,false);
  webWasDown=web.down!=0;
}
// The page's picture: the PC's own companion frame while it has the picture, else the companion drawn into the page's
// panel with the save read kept fresh, whether or not the player has the companion open on the PC.
void web_draw() {
  if(!webOn || !environment)return;
  if(companion) {
    pd_companion_panel panel{ui_pixels,uiW,uiH};
    environment(PD_ENV_SET_COMPANION_PANEL,&panel);
    return;
  }
  if(tick&1)return; // 30 panels a second is all the page asks for
  if(!snapshot.valid || tick%12==0)refresh(true);
  std::fill_n(web_pixels,size_t(uiW)*size_t(uiH),0u);
  pd_canvas c;pd_canvas_init(&c,uiW,uiH,web_pixels);
  shell.draw(&c,snapshot,companionGame!=DsGame::Unsupported,map,icons);
  pd_companion_panel panel{web_pixels,uiW,uiH};
  environment(PD_ENV_SET_COMPANION_PANEL,&panel);
}
void dual_poll() {
  if(!environment){dualHas=dualOn=false;return;}
  pd_dual_screen d{};
  d.set_single=shell.second.wantSingle;
  d.set_swap=shell.second.wantSwap;
  dualWasOn=dualOn;
  const bool ok=environment(PD_ENV_DUAL_SCREEN,&d);
  dualHas=ok && d.has_dual!=0;
  dualOn=ok && d.enabled!=0;
  dualState=d;
  shell.second={dualHas,dualOn,d.single_screen!=0,d.swap_screens!=0,-1,-1};
  if(dualOn){
    pd_second_canvas(d.screen_w,d.screen_h,uiMaxW,uiMaxH,&dualW,&dualH);
    if(d.toggle_companion){
      dual_companion_toggle();
      if(dualBottomComp){
        refresh();refresh_battle_companion();
        shell.mapX=snapshot.mapX;shell.mapY=snapshot.mapY;
      }else{
        companion=false;
        if(dualTouchWas){shell.touch(0,0,false);dualTouchWas=false;}
      }
    }
  }else if(dualWasOn){
    if(dualTouchWas){shell.touch(0,0,false);dualTouchWas=false;}
    dualBottomComp=false;
    dualBattleTemp=false;
    pd_second_screen off{};
    environment(PD_ENV_SET_SECOND_SCREEN,&off);
  }
}
void dual_touch_companion() {
  if(!dualOn)return;
  const bool showComp=dual_companion_shown();
  if(!showComp){
    if(dualTouchWas){shell.touch(0,0,false);dualTouchWas=false;}
    return;
  }
  const int x=std::clamp(dualState.ptr_x*dualW/65535,0,dualW-1);
  const int y=std::clamp(dualState.ptr_y*dualH/65535,0,dualH-1);
  if(dualState.ptr_down && (dualState.ptr_inside || dualTouchWas)){
    shell.touch(x,y,true);
    dualTouchWas=true;
  }else if(!dualState.ptr_down && dualTouchWas){
    shell.touch(x,y,false);
    dualTouchWas=false;
  }
  if(dualState.ptr_wheel && dualState.ptr_inside)
    shell.wheel(dualState.ptr_wheel);
}
void dual_draw() {
  if(!dualOn || !environment || !nds)return;
  const bool showComp=dual_companion_shown();
  if(!showComp){
    pd_second_screen sec{};
    sec.pixels=nds->gpu.framebuffer(1);
    sec.w=256;
    sec.h=192;
    sec.active=1;
    sec.mode=PD_SECOND_DS_TOUCH;
    sec.companion_focused=0;
    sec.touch_stretch=shell.settings.touchStretch?1:0;
    sec.show_comp_btn=1;
    environment(PD_ENV_SET_SECOND_SCREEN,&sec);
    return;
  }
  if(!snapshot.valid || tick%12==0)refresh(true);
  if(wasInBattle && tick%12==0)refresh_battle_companion();
  static unsigned lastCompTick=0;
  static bool hadCompDrawn=false;
  const bool active=companion || dualState.ptr_down || dualTouchWas || dualState.ptr_wheel!=0 || !hadCompDrawn;
  const bool drawNow=active ? (!shell.settings.lightCompanion || !hadCompDrawn || tick!=lastCompTick)
                            : (!hadCompDrawn || tick-lastCompTick>=2);
  if(drawNow){
    std::fill_n(dual_pixels,size_t(dualW)*size_t(dualH),0u);
    pd_canvas c;pd_canvas_init(&c,dualW,dualH,dual_pixels);
    shell.draw(&c,snapshot,companionGame!=DsGame::Unsupported,map,icons);
    lastCompTick=tick;
    hadCompDrawn=true;
  }
  pd_second_screen sec{};
  sec.pixels=drawNow?dual_pixels:nullptr;
  sec.w=dualW;
  sec.h=dualH;
  sec.active=1;
  sec.mode=PD_SECOND_COMPANION;
  sec.companion_focused=companion?1:0;
  sec.touch_stretch=shell.settings.touchStretch?1:0;
  sec.show_comp_btn=1;
  environment(PD_ENV_SET_SECOND_SCREEN,&sec);
}
constexpr int repelItems[]={79,76,77};
int repelChoices[3],repelCount=0,repelSelected=0;
std::string repelLabels[3];
bool repelPicker=false;
bool field_free(int bits){
  return (bits&PK_NDS_FIELD_SCREEN)&&!(bits&(PK_NDS_FIELD_LOCKED|PK_NDS_FIELD_BATTLE|PK_NDS_FIELD_MENU|PK_NDS_FIELD_TEXT));
}
bool field_free(){return field_free(pk_nds_field_state(game,read32,nullptr,0));}
// The BOXES tab's moves write the running game's save image in RAM, as the app's PC moves do: only on a free field (no
// battle, menu, text or script, where the game holds the party or the box itself), never Mail (a letter in the box
// is lost) and never the party's last Pokemon that can fight. Null = allowed, else the reason shown.
// A move waits for a frame that leaves the party whole (ds_party_settled): the very next one, nearly always. The game is
// paused under the companion, so it's run here, without a button held.
void settle_party(){
  for(int i=0;i<8 && !ds_party_settled(nds->bus.main_ram.get(),nds->bus.main_ram_size(),companionGame);++i){
    ds::input::apply(*nds,ds::input::Frame{});
    nds->run_frame();
  }
}
// What the companion reads now, for FLY: a frame can end with the game halfway through a party record, which reads as no
// party at all, so it looks again a frame later instead of refusing.
DsCompanion read_party(){
  const auto read=[]{return ds_read_companion(nds->bus.main_ram.get(),nds->bus.main_ram_size(),companionGame);};
  DsCompanion now=read();
  for(int i=0;i<8 && !now.valid;++i){
    ds::input::apply(*nds,ds::input::Frame{});
    nds->run_frame();
    now=read();
  }
  return now;
}
const char* box_move_refused(int action,int partySlot,int box,int slot){
  if(!field_free())return "Move POKéMON on the field, out of battles and menus.";
  if(!snapshot.valid)return "That move didn't work.";
  const auto& party=snapshot.party;
  auto mail=[](const DsMon& m){return m.heldItem>=137 && m.heldItem<=148;};
  auto fighter=[](const DsMon& m){return !m.egg && m.hp>0;};
  if(action==0 || action==2){
    if(partySlot<0 || partySlot>=int(party.size()))return "That move didn't work.";
    if(mail(party[size_t(partySlot)]))return "Take the Mail off first.";
    bool other=false;
    for(int i=0;i<int(party.size());++i)if(i!=partySlot && fighter(party[size_t(i)]))other=true;
    // A swap brings a box Pokemon in: it counts when it can fight.
    if(!other && action==2 && box>=0 && box<int(snapshot.boxes.size()) && slot>=0 && slot<30 &&
       snapshot.boxes[size_t(box)].has[size_t(slot)] && !snapshot.boxes[size_t(box)].mons[size_t(slot)].egg)other=true;
    if(!other)return "That's your last POKéMON that can fight.";
  }
  return nullptr;
}
// A quick-menu action's answer ("No one in your party knows Fly."), shown by the core itself for two seconds. A frontend
// message (RETRO_ENVIRONMENT_SET_MESSAGE) is only logged by NXRedux, so a refused action looked like a dropped press.
std::string notice;
unsigned noticeFrames=0;
void quick_notice(const char* label){
  notice=label;
  noticeFrames=120;
}
// A slate tab under the top edge, the text at 2x where it fits the frame and at 1x where it doesn't.
void draw_notice(uint32_t* out,unsigned cw,unsigned ch){
  pd_canvas c;pd_canvas_init(&c,cw,ch,out);
  const int scale=2*pd_text_width(notice.c_str())<=int(cw)-32?2:1;
  const int w=std::min(int(cw)-8,scale*pd_text_width(notice.c_str())+24), h=16*scale+8, x=(int(cw)-w)/2, y=8;
  pd_round_rect(&c,x,y,w,h,4,0x182028);
  pd_round_rect(&c,x+2,y+2,w-4,h-4,3,0xf8f8f8);
  pd_round_rect(&c,x+4,y+4,w-8,h-8,2,0x283848);
  pd_clip(&c,x+6,y+4,w-12,h-8);
  pd_text_scaled(&c,x+12,y+4-scale,notice.c_str(),0xf8f8f8,0x101820,scale);
  pd_unclip(&c);
}
// DSperate's CPU-visible bus handles TCM mirrors and invalidates recompiled
// code on writes. The field job and its ROM-specific recipes are shared with Android.
PkNdsCallMemory field_call_memory(){
  constexpr auto cpu=ds::Cpu::ARM9;
  return {nds.get(),
    [](void* ctx,uint32_t addr){return static_cast<ds::NDS*>(ctx)->bus.dma_read32(cpu,addr);},
    [](void* ctx,uint32_t addr,uint32_t value){static_cast<ds::NDS*>(ctx)->bus.dma_write32(cpu,addr,value);},
    [](void* ctx,uint32_t addr,void* dst,uint32_t len){
      auto& bus=static_cast<ds::NDS*>(ctx)->bus;
      auto* bytes=static_cast<uint8_t*>(dst);
      for(uint32_t i=0;i<len;++i)bytes[i]=bus.dma_read8(cpu,addr+i);
    },
    [](void* ctx,uint32_t addr,const void* src,uint32_t len){
      auto& bus=static_cast<ds::NDS*>(ctx)->bus;
      const auto* bytes=static_cast<const uint8_t*>(src);
      for(uint32_t i=0;i<len;++i)bus.dma_write8(cpu,addr+i,bytes[i]);
    }};
}
// PC and FLY run in the ITCM. Boundless Black 2's own code fills it, and only the melonDS core puts that back after a job.
bool calls_supported(){return companionGame!=DsGame::Boundless && pk_nds_call_supported(game);}
void open_pc(){
  if(!field_free() || !calls_supported() || nds->cpu(ds::Cpu::ARM9).itcm_size<0x02000000){
    quick_notice("PC is unavailable here.");
    return;
  }
  pcJob=pk_nds_call_action(field_call_memory(),game,PK_NDS_ACTION_PC,nullptr);
  if(!pcJob){quick_notice("PC is unavailable here.");return;}
  heldQuickConfirm=true;
  quickOpen=false;
}
void update_pc(){
  if(!pcJob)return;
  pk_nds_call_frame(field_call_memory(),game);
  const int status=pk_nds_call_status(pcJob);
  if(!status)return;
  uint32_t results[PK_NDS_MAX_RESULTS];
  if(status<0 || (game->gen==5 && (!pk_nds_call_results(pcJob,results) || !results[1])))
    quick_notice("PC could not open here.");
  pcJob=0;
}

// Verified native overlays for Black 2 USA/Europe revision 0. Use input so the
// game checks field eligibility and owns confirmation, animation and travel.
constexpr int BLACK2_PARTY_OVERLAY=165,BLACK2_FLY_OVERLAY=144;
bool fly_supported(){return companionGame==DsGame::Black2 || (calls_supported()&&!ds_fly_spots(companionGame).empty());}
int field_overlay(){
  const uint32_t system=read32(game->fieldSystemPtr);
  const uint32_t procs=read32(system+game->offProcSys);
  const uint32_t proc=read32(procs+game->offCurrentProc);
  return proc>=0x02000000&&proc<0x02400000?int(read32(proc+game->offProcOverlay)):-1;
}

void open_fly(){
  const auto current=read_party(); // before the field check: it can run a frame
  if(!field_free()){quick_notice("Fly is available in the overworld.");return;}
  if(!current.valid){quick_notice("Party data is unavailable.");return;}
  const auto flyer=std::find_if(current.party.begin(),current.party.end(),[](const DsMon& mon){
    return !mon.egg&&std::find(mon.moves.begin(),mon.moves.end(),19)!=mon.moves.end();
  });
  if(flyer==current.party.end()){quick_notice("No one in your party knows Fly.");return;}
  flySlot=int(flyer-current.party.begin());
  flyPersonality=flyer->personality;
  flyDestinations.clear();
  if(companionGame!=DsGame::Black2){
    const auto& spots=ds_fly_spots(companionGame);
    const uint32_t args[]={game->gen!=5?uint32_t(spots.size()):0,0,0,0};
    if(nds->cpu(ds::Cpu::ARM9).itcm_size>=0x02000000)
      flyCallJob=pk_nds_call_action(field_call_memory(),game,PK_NDS_ACTION_FLY_CHECK,args);
    if(!flyCallJob){quick_notice("Fly is unavailable here.");return;}
    flyChecking=true;
    heldQuickConfirm=true;
    quickOpen=false;
    return;
  }
  for(const auto& point:pd_ds_data::sequelMapPoints){
    const int kind=point[4],bit=point[5]-2469;
    if((kind!=0&&kind!=3&&kind!=5)||bit<0||bit>=62||(!shell.flightAnywhere&&!(current.arrivals>>bit&1)))continue;
    flyDestinations.push_back({point[2],point[3],ds_place(point[0],companionGame)});
  }
  if(flyDestinations.empty()){quick_notice("No Fly destinations unlocked.");return;}
  flySelected=0;
  flyPicker=true;
}

void update_fly_call(){
  if(!flyCallJob)return;
  pk_nds_call_frame(field_call_memory(),game);
  const int status=pk_nds_call_status(flyCallJob);
  if(!status)return;
  uint32_t results[PK_NDS_MAX_RESULTS]{};
  const bool ok=status>0 && pk_nds_call_results(flyCallJob,results);
  flyCallJob=0;
  if(!flyChecking){
    if(!ok || (game->gen==5 && !results[1]))quick_notice("Fly could not start here.");
    return;
  }
  flyChecking=false;
  if(!ok || results[1]){
    const char* message="Fly is unavailable here.";
    if(ok && game->gen!=5 && results[1]==2)message="You need the badge to use Fly.";
    if(ok && game->gen!=5 && results[1]==3)message="You cannot Fly with a partner.";
    flyWhy=message;
    quickOpen=true;
    return;
  }
  const auto current=ds_read_companion(nds->bus.main_ram.get(),nds->bus.main_ram_size(),companionGame);
  const auto& spots=ds_fly_spots(companionGame);
  for(size_t i=0;i<spots.size();++i){
    const auto& spot=spots[i];
    const bool open=shell.flightAnywhere || (ds_sinnoh(companionGame) // the game's own answer for each
      ? i+2<std::size(results) && results[i+2] : ds_fly_unlocked(current,spot));
    if(open)flyDestinations.push_back({spot.x,spot.z,ds_place(spot.nameMap,companionGame),spot.header});
  }
  if(flyDestinations.empty()){
    flyWhy="No Fly destinations unlocked";
    quickOpen=true;
    return;
  }
  flySelected=0;
  flyPicker=quickOpen=true;
}

void confirm_fly(){
  const auto current=read_party(); // before the field check: it can run a frame
  if(!field_free()){quick_notice("Fly is unavailable here.");return;}
  if(flySlot<0 || size_t(flySlot)>=current.party.size()){
    quick_notice("Party data is unavailable.");return;
  }
  const auto& flyer=current.party[flySlot];
  if(flyer.personality!=flyPersonality || flyer.egg ||
     std::find(flyer.moves.begin(),flyer.moves.end(),19)==flyer.moves.end()){
    quick_notice("Your Fly user has changed.");return;
  }
  const auto& spot=flyDestinations[flySelected];
  if(companionGame==DsGame::Black2){
    flyJob={};flyJob.stage=FlyStage::Menu;flyJob.started=tick;
    flyJob.slot=flySlot;flyJob.destination=spot;
  }else{
    const uint32_t args[]={uint32_t(flySlot),uint32_t(spot.header),
      game->gen!=5?uint32_t(spot.x):0,game->gen!=5?uint32_t(spot.y):0};
    flyCallJob=pk_nds_call_action(field_call_memory(),game,PK_NDS_ACTION_FLY,args);
    if(!flyCallJob){quick_notice("Fly is unavailable here.");return;}
    heldQuickConfirm=true;
  }
  flyPicker=quickOpen=false;
}

// Match the whole native cyan Fly label so the shortcut works even when
// other field moves change its row in the party member's submenu.
int fly_row(const uint32_t* bottom){
  constexpr uint16_t glyph[]={0x1f,0xc1,0x81,0x81,0x4481,0x448f,0x4481,0x4481,0x7881,0x4081,0x4000,0x3800};
  const auto mask=[&](int y){
    uint16_t bits=0;
    for(int x=0;x<15;++x){
      const auto p=bottom[y*256+162+x];
      const int red=(p>>16)&255,green=(p>>8)&255,blue=p&255;
      if(green>125&&blue>125&&green>red+30)bits|=1<<x;
    }
    return bits;
  };
  for(int y=45;y<177;++y){
    if(mask(y)!=glyph[0])continue;
    unsigned row=1;
    while(row<std::size(glyph)&&mask(y+row)==glyph[row])++row;
    if(row==std::size(glyph))return y+5;
  }
  return -1;
}

void update_fly(){
  auto& job=flyJob;
  if(!job.active())return;
  job.key=0;
  if(job.tapFrames){--job.tapFrames;return;}
  const unsigned elapsed=tick-job.started;
  const int bits=pk_nds_field_state(game,read32,nullptr,0);
  const int overlay=field_overlay();
  if(elapsed>240||(bits&PK_NDS_FIELD_BATTLE)){
    job={};quick_notice("Fly could not open here.");return;
  }
  const auto advance=[&](FlyStage stage){job.stage=stage;job.started=tick;job.ready=0;};
  const auto tap=[&](int x,int y,FlyStage stage){job.x=x;job.y=y;job.tapFrames=5;advance(stage);};
  switch(job.stage){
  case FlyStage::Menu:
    if(!field_free()){job={};return;}
    job.key=1u<<RETRO_DEVICE_ID_JOYPAD_X;
    advance(FlyStage::Party);
    break;
  case FlyStage::Party:
    if((bits&(PK_NDS_FIELD_SCREEN|PK_NDS_FIELD_TOUCH))==(PK_NDS_FIELD_SCREEN|PK_NDS_FIELD_TOUCH)
       && elapsed>=55&&!scene.bottomBlank)tap(60,47,FlyStage::Member);
    break;
  case FlyStage::Member:
    if(overlay!=BLACK2_PARTY_OVERLAY||scene.bottomBlank){job.ready=0;break;}
    if(++job.ready>=24)tap(job.slot%2?192:64,32+(job.slot/2)*48+(job.slot%2)*8,FlyStage::Move);
    break;
  case FlyStage::Move:
    if(overlay!=BLACK2_PARTY_OVERLAY||elapsed<12)break;
    if(const int y=fly_row(nds->gpu.framebuffer(1));y>=0)tap(198,y,FlyStage::Town);
    break;
  case FlyStage::Town:
    if(overlay!=BLACK2_FLY_OVERLAY||scene.bottomBlank){job.ready=0;break;}
    if(++job.ready>=24)tap(job.destination.x,job.destination.y,FlyStage::Release);
    break;
  case FlyStage::Release:
    // A held since the picker must not confirm the native map.
    heldQuickConfirm=buttons&(1u<<RETRO_DEVICE_ID_JOYPAD_A);
    job={};
    break;
  case FlyStage::Idle: break;
  }
}

void open_repel(){
  if(!field_free()){quick_notice("Repel is available in the overworld.");return;}
  refresh();
  if(snapshot.repelSteps){quick_notice("Repel is still active.");return;}
  repelCount=0;
  for(int id:repelItems){
    const auto item=std::find_if(snapshot.bag.begin(),snapshot.bag.end(),[&](const DsItem& i){return i.id==id&&i.pocket==0;});
    if(item==snapshot.bag.end())continue;
    repelChoices[repelCount]=id;
    repelLabels[repelCount++]=std::string(ds_item(id,companionGame))+" x"+std::to_string(item->count);
  }
  if(!repelCount){quick_notice("No Repel in the Bag.");return;}
  repelPicker=true;
  repelSelected=0;
}
void use_repel(){
  using R=DsRepelResult;
  const R result=field_free()?ds_use_repel(nds->bus.main_ram.get(),nds->bus.main_ram_size(),
    companionGame,repelChoices[repelSelected],[](uint32_t addr,uint8_t value){
      nds->bus.dma_write8(ds::Cpu::ARM9,addr,value);
    }):R::NotAvailable;
  if(result==R::Used){refresh();repelFull=0;}
  quick_notice(result==R::Used?"Repel used.":result==R::StillActive?"Repel is still active.":
               result==R::NoneLeft?"No Repel in the Bag.":"Repel is unavailable here.");
}
int ds_shortcuts(quick_item (&items)[shortcutCapacity]){
  int count=0;
  const bool field=field_free();
  const char* fieldWhy=field?nullptr:"Overworld only";
  const bool canCall=nds->cpu(ds::Cpu::ARM9).itcm_size>=0x02000000;
  const bool hasRepel=std::any_of(snapshot.bag.begin(),snapshot.bag.end(),[](const DsItem& item){
    return item.pocket==0 && item.count>0 &&
      std::find(std::begin(repelItems),std::end(repelItems),item.id)!=std::end(repelItems);
  });
  const bool hasFlyer=std::any_of(snapshot.party.begin(),snapshot.party.end(),[](const DsMon& mon){
    return !mon.egg && std::find(mon.moves.begin(),mon.moves.end(),19)!=mon.moves.end();
  });
  if(calls_supported())
    items[count++]={QUICK_PC,false,false,fieldWhy?fieldWhy:!canCall?"PC unavailable":nullptr};
  if(fly_supported())
    items[count++]={QUICK_FLY,false,false,fieldWhy?fieldWhy:!hasFlyer?"No party member knows Fly":
      (!canCall && companionGame!=DsGame::Black2)?"Fly unavailable":flyWhy};
  if(companionGame!=DsGame::Unsupported){
    if(!ds_diamond_pearl(companionGame))items[count++]={QUICK_REPEL,false,false,fieldWhy?fieldWhy:snapshot.repelSteps?"Repel still active":
      !hasRepel?"No Repel in the Bag":nullptr};
    if(game)items[count++]={QUICK_WILD,shell.settings.wildOff,false,fieldWhy};
    items[count++]={QUICK_HUD,false,false,hudHits.n?nullptr:"No HUD on screen"};
  }
  items[count++]={QUICK_COMPANION,false,false,nullptr};
  return count;
}
void draw_quick() {
  hudWindowOn=false;
  presentedField=false;
  pd_canvas c;pd_canvas_init(&c,341,256,quick_pixels);
  pd_game presentation{};
  quick_item items[shortcutCapacity]{};
  const int count=ds_shortcuts(items);
  quick_set_grid(shell.settings.quickGrid);
  if(repelPicker){
    const char* labels[3]={repelLabels[0].c_str(),repelLabels[1].c_str(),repelLabels[2].c_str()};
    quick_list_draw(&c,"REPEL",labels,repelCount,repelSelected,shell.settings.hudLook);
  }else if(flyPicker){
    std::vector<const char*> labels;
    for(const auto& destination:flyDestinations)labels.push_back(destination.name);
    quick_list_draw(&c,"FLY TO",labels.data(),int(labels.size()),flySelected,shell.settings.hudLook);
  }else quick_draw(&c,&presentation,items,count,std::min(quickSelected,count-1),shell.settings.hudLook);
  quick_finish(&c);
  // Overlay the menu on the paused composition at the same geometry as gameplay.
  if(!stageReady){
    choose_layout();
    ds_compose(stage,arrangement,nds->gpu.framebuffer(0),nds->gpu.framebuffer(1));
    backdrop.held=false;
    stageReady=true;stageMarked=false;
  }else if(stageMarked){
    // Never with a battle strip: the HUD needs a free field, the cross a touch screen in view.
    ds_compose(stage,arrangement,nds->gpu.framebuffer(0),nds->gpu.framebuffer(1),fieldValid?fieldFrame:nullptr);
    backdrop.held=false;
    stageMarked=false;
  }
  // The menu is drawn at 341x256 and shown at 1.5x. Nearest-neighbour doubled every other column and row and left the
  // rest single: uneven strokes. Area-weighted, as ds_compose scales a popup: an output pixel takes the menu pixels it
  // covers by how much, so two in three are one menu pixel whole and the third is half of each neighbour.
  static int cx[512],wx[512],cy[384],wy[384];
  static bool spansReady=false;
  if(!spansReady){
    auto spans=[](int n,int source,int* first,int* share){
      for(int i=0;i<n;++i){
        const int a=i*source*256/n, b=(i+1)*source*256/n, edge=(a/256+1)*256;
        first[i]=std::min(a/256,source-1);
        share[i]=b<=edge?256:(edge-a)*256/(b-a);
      }
    };
    spans(512,341,cx,wx);spans(384,256,cy,wy);
    spansReady=true;
  }
  for(unsigned y=0;y<384;++y)for(unsigned x=0;x<512;++x){
    uint32_t base=stage[y*512+x]&0xffffff;
    base=(base&0xfefefe)>>1;
    // The covered menu pixels' colour and alpha, summed by share (a clear pixel adds nothing).
    unsigned r=0,g=0,b=0,a=0;
    auto add=[&](int sx,int sy,unsigned share){
      const uint32_t p=quick_pixels[sy*341+sx];
      if(!share || p==QUICK_CLEAR)return;
      const unsigned alpha=(p>>24)*share;
      r+=((p>>16)&255)*alpha;g+=((p>>8)&255)*alpha;b+=(p&255)*alpha;a+=alpha;
    };
    const int x1=std::min(cx[x]+1,340),y1=std::min(cy[y]+1,255);
    const unsigned sx=wx[x],sy=wy[y];
    add(cx[x],cy[y],sx*sy);add(x1,cy[y],(256-sx)*sy);add(cx[x],y1,sx*(256-sy));add(x1,y1,(256-sx)*(256-sy));
    if(a){
      // [a] is alpha (0-255) times share (0-65536); colours are already multiplied by it.
      const unsigned keep=255u*65536u-a;
      const auto over=[&](unsigned top,unsigned under){return unsigned((uint64_t(top)+uint64_t(under)*keep)/(255u*65536u));};
      base=(over(r,(base>>16)&255)<<16)|(over(g,(base>>8)&255)<<8)|over(b,base&255);
    }
    quick_stage[y*512+x]=base;
  }
  // A refused action leaves the menu open: its answer goes over the menu.
  if(noticeFrames)draw_notice(quick_stage,512,384);
  // The menu takes EXPAND's canvas too, so opening it doesn't shrink a wide picture back to the DS's 4:3.
  int cw=512,ch=384;
  if(picture_canvas(cw,ch)){
    if(wideStage.size()<size_t(cw)*ch)wideStage.resize(size_t(cw)*ch);
    const int ox=(cw-512)/2, oy=(ch-384)/2;
    ambient_room(wideStage.data(),cw,ch,quick_stage,ox,oy);
    presentedW=cw;presentedH=ch;presentedX=ox;presentedY=oy;
    geometry(cw,ch);
    submit(wideStage.data(),cw,ch);
  }else{
    geometry(512,384);
    submit(quick_stage,512,384);
  }
}
// An overlay that draws nothing: while a notice is up, it keeps ds_compose from holding a popup's backdrop (the notice is
// drawn into stage after it, and a held backdrop would keep it there once it is over).
void keep_composing(uint32_t*){}
void draw_strip(uint32_t* out){
  const bool moves=drawnBattle.panel==DsBattlePanel::Moves;
  // A tap in flight shows on the plate it lands on: B's is the move panel's back plate.
  const bool pressed=battleStrip.tapFrames>0;
  const int focus=!moves?battleStrip.actionFocus:pressed&&battleStrip.cancelingMove?4:battleStrip.moveFocus;
  ds_draw_battle_strip(out,*battleStyle,drawnBattle,battleName,focus,battleActive&&!pressed,shell.settings.lightCompanion?0:tick,
                       battlePanelArtValid?battlePanelArt.data():nullptr,pressed);
}
void present_frame(const void* data);
void present(const void* data,unsigned,unsigned,size_t) {
  const double t0=perfOn||ownSkip?perf_now():0;
  frontendTime=0;
  present_frame(data);
  if(perfOn)perfPresent+=perf_now()-t0;
  // Called by DSperate's run right after the frame: everything since runStart but the frontend's callback.
  if(ownSkip && runStart>0)frameWork=perf_now()-runStart-frontendTime;
}
// What the HUD shows of the save: the party, and the balls in the bag.
pd_snapshot hud_party(){
  pd_snapshot party{};party.valid=snapshot.valid;party.partyCount=std::min(6,int(snapshot.party.size()));
  for(int i=0;i<party.partyCount;++i){
    const auto& m=snapshot.party[i];auto& d=party.party[i];
    d.species=m.egg?PD_SPECIES_EGG:1;d.level=m.level;d.hp=m.hp;d.maxHp=m.maxHp;d.status=m.status;
  }
  party.bagOk=snapshot.valid;
  auto& balls=party.bag[PD_POCKET_BALLS];
  for(const auto& item:snapshot.bag){
    // Unova stores Poké Balls in Items, alongside held items and field tools.
    const bool unovaBall=(item.id>=1&&item.id<=16)||(item.id>=492&&item.id<=500)||item.id==576;
    const bool ball=ds_unova(companionGame)?unovaBall:item.pocket==6;
    if(ball&&balls.count<PD_POCKET_SLOTS)balls.items[balls.count++]={uint16_t(item.id),uint16_t(item.count)};
  }
  return party;
}
void present_frame(const void* data) {
  if(bossRestore){
    bossRestore=false;
    // The battery save stays the game's: a retry rewinds the battle, never the save file.
    if(!bossRestoreState.empty())ds_load_state_keeping_save(bossRestoreState.data(),bossRestoreState.size());
    bossRestoreState.clear();clear_battle();snapshot={};stageReady=false;return;
  }
  if(companion && !dualOn){hudHits.n=0;draw_companion();return;}
  // The frontend's window can change size (a resizable desktop window): looked at twice a second, as the companion's
  // canvas is.
  static unsigned panelCheck=0;
  if(panelCheck++%30==0)choose_companion_canvas();
  if(companionHost){pd_companion none{};environment(PD_ENV_SET_COMPANION,&none);} // the window goes with the companion
  // Refresh composition even when DSperate skipped rasterization: switching
  // screens must still display the latest retained framebuffer.
  (void)data;
  const double l0=perfOn?perf_now():0;
  if(hudCursor<0)choose_layout();
  if(perfOn)perfLayout+=perf_now()-l0;
  // dsperate_frameskip: a frame DSperate skipped (will_skip_frame: asked for a frame ahead, and never for a frame that
  // captures) wasn't drawn, so the screens are the last ones.
  // Where nothing of ours changed (the same layout, no cursor), show the last frame again (video(nullptr)) instead of
  // composing, converting and drawing the HUD over the same picture - the time the skip was meant to give back. Never
  // twice in a row: the HUD, the strip and a popup are at most a frame behind.
  // EXPAND's canvas for this frame. ORIGINAL, a pinned DS layout, a screen peek or a frontend that names no screen
  // keeps the DS's own 512x384.
  int cw=512,ch=384;
  const bool wide=picture_canvas(cw,ch);
  const int ox=wide?(cw-512)/2:0, oy=wide?(ch-384)/2:0;
  if(fs_mode!=Skip::Off && nds->gpu.will_skip_frame() && presentedField && !repeatedLast && hudCursor<0 && !quickOpen &&
     same_arrangement(arrangement,presentedArrangement) && size_t(cw)==presentedW && size_t(ch)==presentedH){
    // The HUD on screen is the last frame's, so its hit boxes stay: cleared here, the HUD button went unheard after it.
    repeatedLast=true;
    show(nullptr,cw,ch,cw*(rgb565?2:4));
    return;
  }
  repeatedLast=false;
  hudHits.n=0;
  hudWindowOn=false;
  const unsigned w=cw,h=ch;
  uint32_t* out=stage;
  if(wide){
    if(wideStage.size()<size_t(cw)*ch)wideStage.resize(size_t(cw)*ch);
    out=wideStage.data();
  }
  const bool showStrip=holdStrip>0 && !scene.dark && arrangement.top.w==512 && wants_strip();
  const double c0=perfOn?perf_now():0;
  side_bars_sync();
  ds_compose(stage,arrangement,nds->gpu.framebuffer(0),nds->gpu.framebuffer(1),
             fieldValid?fieldFrame:nullptr,showStrip?draw_strip:noticeFrames?keep_composing:nullptr,&backdrop,fieldRevision);
  if(wide)ambient_room(out,cw,ch,stage,ox,oy);
  // OVERLAY: a frame around the game's picture, DAISY or PIXEL.
  if(shell.settings.overlay){
    const int style=shell.settings.overlay;
    const uint32_t c1=style==1?0xF2A7C0:0x101010,c2=style==1?0xFFF3D6:0xE8E8E8;
    for(int i=0;i<3;i++){
      const uint32_t c=(i&1)?c2:c1;
      for(int x=0;x<cw;x++){out[i*cw+x]=c;out[(ch-1-i)*cw+x]=c;}
      for(int y=0;y<ch;y++){out[y*cw+i]=c;out[y*cw+cw-1-i]=c;}
    }
  }
  stageReady=true;stageMarked=false;
  geometry(w,h);
  presentedW=w;presentedH=h;presentedX=ox;presentedY=oy;
  if(perfOn)perfCompose+=perf_now()-c0;
  const double h0=perfOn?perf_now():0;
  if(hudCursor<0&&(buttons&(1u<<RETRO_DEVICE_ID_JOYPAD_SELECT))&&arrangement.touch.w>0){
    const int px=arrangement.touch.x+cursor_x*arrangement.touch.w/256;
    const int py=arrangement.touch.y+cursor_y*arrangement.touch.h/192;
    stageMarked=true;
    auto mark=[&](int x,int y){if(x>=0&&x<512&&y>=0&&y<384)out[(size_t)(y+oy)*w+unsigned(x+ox)]=0xffffff;};
    for(int d=-4;d<=4;++d){
      if(arrangement.touch.contains(px+d,py))mark(px+d,py);
      if(arrangement.touch.contains(px,py+d))mark(px,py+d);
    }
  }
  const auto& top=arrangement.top;
  if(companionGame!=DsGame::Unsupported && shell.settings.hud && scene.hud && !scene.dark &&
     (!game || field_free()) && !fieldMenuFlow &&
     top.w>0 && top.h>0 && !arrangement.floating && !arrangement.modal) {
    if(tick%12==0 || !snapshot.valid)refresh();
    stageMarked=true;
    const bool pc=calls_supported()&&nds->cpu(ds::Cpu::ARM9).itcm_size>=0x02000000;
    const bool pip=arrangement.touch.w>0 && arrangement.touch.x>top.x && arrangement.touch.x<top.x+top.w;
    // The window's own pixels, where the host draws it.
    const int topRight=pip?arrangement.touch.x-top.x:top.w;
    DsHudWindow window;
    if(hudHost && !shell.hudMinimal){
      const pd_snapshot party=hud_party();
      hud_state ask{};ask.pc=pc;
      window=ds_hud_window([](unsigned cmd,void* data){return environment(cmd,data);},top.x+ox,top.y+oy,top.w,top.h,party,ask,shell.settings,topRight);
    }
    const bool mini=!window.px && shell.settings.hudSize!=PD_HUD_LARGE;
    const int hudRight=topRight*window.w/top.w;
    // Inputs outside the key (icon art loaded late, the snapshot) catch up at refresh(), every 12 frames.
    HudLayerKey key;
    // Whole objects, padding too (memcmp below): the settings are one object, never copied member by member.
    std::memset(&key,0,sizeof key);
    std::memcpy(&key.settings,&shell.settings,sizeof key.settings);
    key.right=hudRight;key.cursor=hudCursor;key.minimal=shell.hudMinimal;key.small=pip&&!mini&&!window.px;key.pc=pc;
    key.px=window.px;key.w=window.w;key.h=window.h;
    if(hudLayerValid && !std::memcmp(&key,&hudLayerKey,sizeof key))hudHits=hudLayerHits;
    else{
    uint32_t* layer=hud_pixels;
    if(window.px){hudWindowPixels.resize(size_t(window.w)*window.h);layer=hudWindowPixels.data();}
    pd_canvas c;pd_canvas_init(&c,window.w,window.h,layer);
    const pd_snapshot party=hud_party();
    const int steps=snapshot.repelSteps;
    if(!steps)repelFull=0;
    else if(steps>repelFull)repelFull=hud_repel_full(steps);
    const auto encounters=ds_guide_here(snapshot,soulSilver);
    int wild=encounters.count ? 0 : -1;
    if(wild>=0){
      bool counted[650]{};
      for(int i=0;i<encounters.count;++i){
        const unsigned id=encounters.entries[i].species;
        if(!id || id>=std::size(counted) || counted[id])continue;
        counted[id]=true;
        if(id>=snapshot.dexCaught.size() || !snapshot.dexCaught[id])++wild;
      }
    }
    hud_state state{steps,repelFull,pc,wild,-1};
    state.mini=mini;
    state.compact=window.compact;
    state.noCompanion=dualOn;
    hunt_hud(state);
    struct HudIcons {const pd_snapshot& party;bool small;};
    HudIcons hudIcons{party,key.small};
    hud_ds_draw(&c,&party,&state,&shell.settings,&hudIcons,[](pd_canvas* c,void* ctx,const pd_mon* m,int x,int y,bool){
      const auto& hud=*static_cast<HudIcons*>(ctx);
      const int slot=m-hud.party.party;
      const auto& mon=snapshot.party[slot];
      const int size=hud.small?20:32;
      if(hud.small){x+=6;y+=5;}
      const int id=mon.egg?ds_egg_icon(companionGame):mon.species;
      if(id<0||size_t(id)>=icons.size()||icons[id].size()!=1024){
        if(companionGame!=DsGame::Platinum){
          const char number[]={char('1'+slot),0};
          pd_text(c,x+(size-8)/2,y+8,number,0xffffff,0x282828);
        }
        return;
      }
      const auto& art=icons[id];
      for(int j=0;j<size;++j)for(int i=0;i<size;++i){
        const auto p=art[(j*32/size)*32+i*32/size];
        if(p>>24)pd_fill(c,x+i,y+j,1,1,p&0xffffff);
      }
    }, [](pd_canvas* c,int id,int x,int y){
      if(id<0||size_t(id)>=hudItemIcons.size()||hudItemIcons[id].empty())return false;
      const auto& art=hudItemIcons[id];
      for(int row=0;row<PD_ITEM_ICON;++row)for(int col=0;col<PD_ITEM_ICON;++col){
        const auto p=art[(row*32/PD_ITEM_ICON)*32+col*32/PD_ITEM_ICON];
        if(p>>24)pd_fill(c,x+col,y+row,1,1,p&0xffffff);
      }
      return true;
    },79,shell.hudMinimal,hudRight,&hudHits,&ds_party_palette(companionGame));
    const auto player=ds_map_position(snapshot);
    const bool mapShown=!shell.hudMinimal&&!(shell.settings.hudHidden&(1<<PD_HUD_MAP));
    pd_area_minimap area{};
    if(mapShown&&shell.area_minimap(snapshot,map,&area))state.area=&area;
    if(mapShown&&(state.area||(!map.background.empty()&&player.x>=0&&player.y>=0)))
      hud_ds_minimap_parts(&c,&shell.settings,&state,ds_place(snapshot.map,companionGame),[](pd_canvas* c,int x,int y,int w,int h){
        ds_draw_minimap(c,snapshot,map,x,y,w,h);
      },&hudHits);
    hud_focus_draw(&c,&hudHits,hudCursor);
    hudLayerKey=key;hudLayerHits=hudHits;hudLayerValid=true;
    if(window.px){
      hudWindowOut.resize(hudWindowPixels.size());
      for(size_t i=0;i<hudWindowPixels.size();++i){
        const uint32_t p=hudWindowPixels[i];
        hudWindowOut[i]=p==QUICK_CLEAR?0:p>>24?p:p|0xff000000u;
      }
    }
    }
    hudWindowOn=window.px>0;
    if(hudWindowOn){
      hudMsg={};
      hudMsg.pixels=hudWindowOut.data();hudMsg.src_w=window.w;hudMsg.src_h=window.h;
      hudMsg.x=top.x+ox;hudMsg.y=top.y+oy;hudMsg.w=top.w;hudMsg.h=top.h;
      hudMsg.pct=100;hudMsg.px=window.px;
    }
    // Scale with the top screen and keep the picture-in-picture touch screen clear.
    const bool doubled=top.w==512 && top.h==384;
    // x / 255 for x up to 255 * 255, exactly, without a divide.
    auto div255=[](unsigned x){return (x+1+(x>>8))>>8;};
    auto blend=[&](uint32_t p,uint32_t old){
      const unsigned a=p>>24?p>>24:255;
      if(a==255)return p&0xffffff;
      const unsigned r=div255(((p>>16)&255)*a+((old>>16)&255)*(255-a));
      const unsigned g=div255(((p>>8)&255)*a+((old>>8)&255)*(255-a));
      const unsigned b=div255((p&255)*a+(old&255)*(255-a));
      return uint32_t((r<<16)|(g<<8)|b);
    };
    const int tx=top.x+ox, ty=top.y+oy; // the picture's place on EXPAND's canvas
    if(hudWindowOn);
    else if(doubled && arrangement.touch.w==0){
      // The usual One Screen field: each HUD pixel is a 2x2 block. Walk the HUD's own 256x192 and skip clear pixels.
      for(int y=0;y<192;++y){
        const auto* row=hud_pixels+y*256;
        for(int x=0;x<256;++x){
          const uint32_t p=row[x];
          if(p==QUICK_CLEAR)continue;
          const unsigned at=(size_t)(ty+2*y)*w+tx+2*x;
          const uint32_t q=blend(p,out[at]);
          out[at]=out[at+1]=out[at+w]=out[at+w+1]=q;
        }
      }
    }else for(int y=0;y<top.h;++y){
      const auto* row=hud_pixels+(doubled?y/2:y*192/top.h)*256;
      for(int x=0;x<top.w;++x){
        const uint32_t p=row[doubled?x/2:x*256/top.w];
        if(p==QUICK_CLEAR || arrangement.touch.contains(top.x+x,top.y+y))continue;
        const unsigned at=(size_t)(ty+y)*w+tx+x;
        out[at]=blend(p,out[at]);
      }
    }
  }
  if(perfOn)perfHud+=perf_now()-h0;
  // A notice goes over everything (a floating popup's dim, DS_BOTTOM's touch screen, the HUD), and marks the stage: the
  // quick menu composes it again before it opens over it.
  if(noticeFrames){draw_notice(out,w,h);stageMarked=true;}
  presentedField=true;
  presentedArrangement=arrangement;
  submit(out,w,h);
}
int16_t filtered_input(unsigned p,unsigned d,unsigned i,unsigned id) {
  if(flyCallJob)return 0;
  if(flyJob.active()){
    if(d==RETRO_DEVICE_JOYPAD)return id<16&&!!(flyJob.key&(1u<<id));
    if(d==RETRO_DEVICE_POINTER){
      if(id==RETRO_DEVICE_ID_POINTER_PRESSED)return flyJob.tapFrames>2;
      if(id==RETRO_DEVICE_ID_POINTER_X)return (flyJob.x*65535+255)/256-32767;
      if(id==RETRO_DEVICE_ID_POINTER_Y)return (flyJob.y*32768+191)/192;
    }
    return 0;
  }
  if(swallowMenuInput)return 0;
  if(d==RETRO_DEVICE_JOYPAD) {
    if(id<16 && ((hudConsumed|menuKeys.taken)&(1u<<id)))return 0;
    if(id==RETRO_DEVICE_ID_JOYPAD_A&&heldQuickConfirm)return 0;
    if(id==RETRO_DEVICE_ID_JOYPAD_SELECT && select_pulse)return 1;
    if(companion || quickOpen || (buttons&(1u<<RETRO_DEVICE_ID_JOYPAD_SELECT)))return 0;
    if(id<16 && (battleHeld&(1u<<id)))return 0;
    if(id==shell.companion_id() || int(id)==shell.screen_id())return 0;
    if(p==0 && id==RETRO_DEVICE_ID_JOYPAD_B && autoRunThisFrame)return !input(p,d,i,id);
  }
  // DSperate expects a pointer over stacked screens. Reproject the current
  // layout into that convention before its input::apply receives it.
  if(d==RETRO_DEVICE_POINTER) {
    if(compDimHeld){
      if(!input(p,d,i,RETRO_DEVICE_ID_POINTER_PRESSED))compDimHeld=false;
      return 0;
    }
    bool stylus=buttons&(1u<<RETRO_DEVICE_ID_JOYPAD_SELECT);
    if(stylus) {
      if(id==RETRO_DEVICE_ID_POINTER_PRESSED)return !!(buttons&(1u<<RETRO_DEVICE_ID_JOYPAD_A));
      if(id==RETRO_DEVICE_ID_POINTER_X)return (cursor_x*65535+255)/256-32767;
      if(id==RETRO_DEVICE_ID_POINTER_Y)return (cursor_y*32768+191)/192;
    }
    if(injectBattleTap) {
      if(id==RETRO_DEVICE_ID_POINTER_PRESSED)return battleTap.down;
      if(id==RETRO_DEVICE_ID_POINTER_X)return (battleTap.x*65535+255)/256-32767;
      if(id==RETRO_DEVICE_ID_POINTER_Y)return (battleTap.y*32768+191)/192;
    }
    if(dualOn){
      // Dual-screen Linux host: touches on the second display drive the DS touch screen directly when visible.
      if(dual_companion_shown())return 0;
      const bool hit=dualState.ptr_down && dualState.ptr_inside;
      if(id==RETRO_DEVICE_ID_POINTER_PRESSED)return hit?1:0;
      if(!hit)return 0;
      const int px=std::clamp(dualState.ptr_x*256/65536,0,255);
      const int py=std::clamp(dualState.ptr_y*192/65536,0,191);
      if(id==RETRO_DEVICE_ID_POINTER_X)return (px*65535+255)/256-32767;
      if(id==RETRO_DEVICE_ID_POINTER_Y)return (py*32768+191)/192;
      return 0;
    }
    int x=input(p,d,i,RETRO_DEVICE_ID_POINTER_X),y=input(p,d,i,RETRO_DEVICE_ID_POINTER_Y);
    // The frame handed over: EXPAND's canvas, with the game's picture at presentedX / presentedY on it.
    const int px=(x+32767)*int(presentedW)/65535-presentedX;
    const int py=(y+32767)*int(presentedH)/65535-presentedY;
    auto pen=ds_pen(arrangement,px,py);
    if(id==RETRO_DEVICE_ID_POINTER_PRESSED)return pen.valid?input(p,d,i,id):0;
    if(id==RETRO_DEVICE_ID_POINTER_X)return pen.valid?(pen.x*65535+255)/256-32767:0;
    if(id==RETRO_DEVICE_ID_POINTER_Y)return pen.valid?(pen.y*32768+191)/192:0;
  }
  return input(p,d,i,id);
}
void hud_open_target(int id) {
  if(id==HUD_PC){open_pc();return;}
  refresh();
  if(!snapshot.valid)return;
  shell.frame.overlay=PD_OVERLAY_NONE;
  shell.frame.moreOpened=false;
  shell.summary=shell.details=false;
  shell.placeRow=shell.mapAction=-1;
  if(id>=HUD_SLOT && id<HUD_SLOT+int(snapshot.party.size())){
    shell.frame.tab=PD_TAB_PARTY;
    shell.selected=id-HUD_SLOT;
    shell.summary=true;
    shell.page=shell.learnRow=0;
  }else if(id==HUD_MAP || id==HUD_MAP_BUTTON){
    shell.frame.tab=PD_TAB_MAP;
    shell.mapX=snapshot.mapX;
    shell.mapY=snapshot.mapY;
  }else if(id==HUD_WILD){
    shell.frame.tab=PD_TAB_GUIDE;
    shell.frame.guidePage=int(GuidePage::Here);
    shell.guideLoadedPage=-1;
    pd_ui_guide_reset(&shell.frame);
  }else if(id==HUD_COMPANION){
    refresh_battle_companion();
  }else if(id==HUD_HUNT){
    // HuntCount's tap: one more on a BY HAND hunt (its step), else the HUNT tab.
    pd_hunt* h=shell.hunt_going()?pd_hunt_active():nullptr;
    if(h && h->method==PD_HUNT_BY_HAND){pd_hunt_add(h->step>0?h->step:1);shell.hunt_save();hudLayerValid=false;return;}
    shell.frame.tab=PD_TAB_HUNT;
  }else if(id==HUD_BALLS || id==HUD_REPEL || id==HUD_BAG){
    shell.frame.tab=PD_TAB_BAG;
    shell.pocket=shell.scroll=0;
    if(id==HUD_BALLS && !ds_unova(companionGame))shell.pocket=DS_BAG_BALLS_TAB; // the balls: their own pocket (Unova keeps them in Items)
  }else return;
  companion=true;
  if(dualOn)dualBottomComp=true;
}

// The mouse (or a finger) over the picture: a press on one of the HUD's parts opens it, one on the quick menu picks the
// tile or row under it (as A: the edge handed back) and anywhere else closes it (as B). The press stays out of the game's
// touch screen until it's let go.
unsigned hud_pointer() {
  static bool was=false;
  const bool down=input && input(0,RETRO_DEVICE_POINTER,0,RETRO_DEVICE_ID_POINTER_PRESSED)!=0;
  const bool press=down && !was;
  was=down;
  if(!press || companion || compDimHeld || flyCallJob || flyJob.active())return 0;
  const int nx=input(0,RETRO_DEVICE_POINTER,0,RETRO_DEVICE_ID_POINTER_X);
  const int ny=input(0,RETRO_DEVICE_POINTER,0,RETRO_DEVICE_ID_POINTER_Y);
  const int px=(nx+0x7FFF)*int(presentedW)/0xFFFE - presentedX, py=(ny+0x7FFF)*int(presentedH)/0xFFFE - presentedY;
  if(quickOpen){
    const int x=px*341/512, y=py*256/384; // drawn at 341x256 over the 512x384 picture
    const int at=px<0||py<0?-1:repelPicker||flyPicker?quick_list_hit(x,y):quick_hit(x,y);
    compDimHeld=true;
    if(at<0)return 1u<<RETRO_DEVICE_ID_JOYPAD_B;
    if(repelPicker)repelSelected=std::clamp(at,0,std::max(0,repelCount-1));
    else if(flyPicker)flySelected=std::clamp(at,0,std::max(0,int(flyDestinations.size())-1));
    else quickSelected=at;
    return 1u<<RETRO_DEVICE_ID_JOYPAD_A;
  }
  const auto& top=arrangement.top;
  if(!hudHits.n || top.w<=0 || top.h<=0 || !top.contains(px,py) || arrangement.touch.contains(px,py))return 0;
  int x=(px-top.x)*256/top.w, y=(py-top.y)*192/top.h;
  if(hudWindowOn){ // the host placed it: its answer is over the HUD's own picture
    pd_hud_pointer at{};
    if(!environment(PD_ENV_GET_HUD_POINTER,&at))return 0;
    x=int(long(at.x+0x7FFF)*hudMsg.src_w/0xFFFE);
    y=int(long(at.y+0x7FFF)*hudMsg.src_h/0xFFFE);
  }
  for(int i=0;i<hudHits.n;++i){
    const auto& at=hudHits.at[i];
    if(x<at.x || y<at.y || x>=at.x+at.w || y>=at.y+at.h)continue;
    compDimHeld=true;
    hudCursor=-1;
    hud_open_target(at.id);
    break;
  }
  return 0;
}

void controls() {
  buttons=0;for(unsigned id=0;id<16;++id)if(input(0,RETRO_DEVICE_JOYPAD,0,id))buttons|=1u<<id;
  hudConsumed&=buttons;
  select_pulse=!(buttons&(1u<<RETRO_DEVICE_ID_JOYPAD_SELECT)) &&
    (old_buttons&(1u<<RETRO_DEVICE_ID_JOYPAD_SELECT)) && !select_used;
  if(!(buttons&(1u<<RETRO_DEVICE_ID_JOYPAD_SELECT)))select_used=false;
  unsigned edge=buttons&~old_buttons;old_buttons=buttons;
  {
    const bool open=companion;
    edge|=hud_pointer();
    if(companion && !open){companionHold=0;return;} // the HUD's press opened it: none of this frame's keys are its
  }
  for(unsigned id=RETRO_DEVICE_ID_JOYPAD_UP;id<=RETRO_DEVICE_ID_JOYPAD_RIGHT;++id){
    held_frames[id]=(buttons&(1u<<id))?held_frames[id]+1:0;
    if((companion || quickOpen || hudCursor>=0) && held_frames[id]>15 && (held_frames[id]-15)%5==0)edge|=1u<<id;
  }
  auto hit=[&](unsigned id){return !!(edge&(1u<<id));};
  heldQuickConfirm&=!!(buttons&(1u<<RETRO_DEVICE_ID_JOYPAD_A));
  if(flyCallJob)return;
  if(flyJob.active()){
    if(hit(RETRO_DEVICE_ID_JOYPAD_B))flyJob={};
    return;
  }
  // L3 (the desktop's QUICK MENU button): a press opens the ring, another closes it. L2 keeps its tap for the
  // companion and hold for the quick menu.
  if(hit(RETRO_DEVICE_ID_JOYPAD_L3)){
    if(quickOpen){quickOpen=false;repelPicker=flyPicker=false;return;}
    if(!companion){
      hudCursor=-1;quickOpen=true;quickSelected=0;companionHold=0;repelPicker=flyPicker=false;flyWhy=nullptr;refresh();return;
    }
  }
  const int hudButton=shell.hud_id();
  if(hudCursor>=0){
    if(buttons&(1u<<RETRO_DEVICE_ID_JOYPAD_SELECT))select_used=true;
    if(hit(RETRO_DEVICE_ID_JOYPAD_B) || hit(RETRO_DEVICE_ID_JOYPAD_A) ||
       (hudButton>=0 && hit(hudButton))){
      const int target=hudCursor;
      hudCursor=-1;
      hudConsumed|=buttons;
      if(hit(RETRO_DEVICE_ID_JOYPAD_A) && !hit(RETRO_DEVICE_ID_JOYPAD_B))hud_open_target(target);
    }else{
      const int dx=hit(RETRO_DEVICE_ID_JOYPAD_RIGHT)-hit(RETRO_DEVICE_ID_JOYPAD_LEFT);
      const int dy=hit(RETRO_DEVICE_ID_JOYPAD_DOWN)-hit(RETRO_DEVICE_ID_JOYPAD_UP);
      if(dx || dy)hudCursor=hud_step(&hudHits,hudCursor,dy?0:dx,dy);
    }
    return;
  }
  if(!companion && !quickOpen && hudButton>=0 && hit(hudButton) && hudHits.n &&
     !(buttons&(1u<<RETRO_DEVICE_ID_JOYPAD_SELECT)) && field_free()){
    hudCursor=hud_first(&hudHits);
    hudConsumed|=1u<<hudButton;
    companionHold=0;
    return;
  }
  const bool selectDown=buttons&(1u<<RETRO_DEVICE_ID_JOYPAD_SELECT);
  const bool stylusChord=selectDown && (buttons&(1u<<RETRO_DEVICE_ID_JOYPAD_Y))
                         && opt("pokedaisy_ds_select_modifier")=="enabled";
  const bool companionDown=!stylusChord && (buttons&(1u<<shell.companion_id()));
  const bool companionTap=!companionDown&&companionHold>0;
  if(!companionDown)companionHold=0;
  else if(companionHold>=0)++companionHold;
  if(!companion && companionHold>0 && (selectDown || (!quickOpen&&companionHold>=24))){
    quickOpen=!quickOpen;repelPicker=flyPicker=false;select_used=selectDown;quickSelected=0;companionHold=-1;
    if(quickOpen){flyWhy=nullptr;refresh();}
    return;
  }
  if(quickOpen){
    if(hit(RETRO_DEVICE_ID_JOYPAD_B) || hit(shell.companion_id())){
      if(companionDown)companionHold=-1;
      if(repelPicker||flyPicker){repelPicker=flyPicker=false;return;}
      quickOpen=false;return;
    }
    quick_item shortcuts[shortcutCapacity]{};
    const int count=ds_shortcuts(shortcuts);
    int dx=hit(RETRO_DEVICE_ID_JOYPAD_RIGHT)-hit(RETRO_DEVICE_ID_JOYPAD_LEFT);
    int dy=hit(RETRO_DEVICE_ID_JOYPAD_DOWN)-hit(RETRO_DEVICE_ID_JOYPAD_UP);
    if(repelPicker){
      repelSelected=std::clamp(repelSelected+dy,0,repelCount-1);
      if(hit(RETRO_DEVICE_ID_JOYPAD_A)){use_repel();repelPicker=quickOpen=false;}
      return;
    }
    if(flyPicker){
      flySelected=std::clamp(flySelected+dy,0,int(flyDestinations.size())-1);
      if(hit(RETRO_DEVICE_ID_JOYPAD_A))confirm_fly();
      return;
    }
    quickSelected=std::min(quickSelected,count-1);
    if(dx || dy){
      quick_set_grid(shell.settings.quickGrid);
      quickSelected=quick_step(count,quickSelected,dx,dy,341,256);
    }
    if(hit(RETRO_DEVICE_ID_JOYPAD_A)){
      const auto& shortcut=shortcuts[quickSelected];
      if(shortcut.why)return;
      if(shortcut.action==QUICK_PC){open_pc();return;}
      if(shortcut.action==QUICK_FLY){open_fly();return;}
      if(shortcut.action==QUICK_REPEL){open_repel();return;}
      if(shortcut.action==QUICK_WILD){
        shell.settings.wildOff=!shell.settings.wildOff;
        const bool saved=shell.save();
        quick_notice(saved?(shell.settings.wildOff?"Wild encounters off.":"Wild encounters on."):shell.error.c_str());
        quickOpen=false;
        return;
      }
      if(shortcut.action==QUICK_HUD){
        hudCursor=hud_first(&hudHits);
        hudConsumed|=buttons;
      }
      else{
        refresh();refresh_battle_companion();companion=true;
        if(dualOn)dualBottomComp=true;
        shell.mapX=snapshot.mapX;shell.mapY=snapshot.mapY;
      }
      quickOpen=false;
    }
    return;
  }
  if(companionTap) {
    companion=!companion;
    if(companion){
      if(dualOn)dualBottomComp=true;
      refresh();refresh_battle_companion();shell.mapX=snapshot.mapX;shell.mapY=snapshot.mapY;
    }
  }
  if(!companion) {
    if(dualOn && shell.screen_id()>=0 && hit(shell.screen_id())){
      dual_companion_toggle();
      if(dualBottomComp){refresh();refresh_battle_companion();shell.mapX=snapshot.mapX;shell.mapY=snapshot.mapY;}
      return;
    }
    if(stylusChord && hit(RETRO_DEVICE_ID_JOYPAD_Y)){
      manualTouch=!manualTouch;screen_override=0;select_used=true;
    }else if(shell.screen_id()>=0 && hit(shell.screen_id())){
      if(buttons&(1u<<RETRO_DEVICE_ID_JOYPAD_SELECT)){
        manualTouch=!manualTouch;screen_override=0;select_used=true;
      }else{screen_override=(screen_override+1)%3;manualTouch=false;}
    }
    if(buttons&(1u<<RETRO_DEVICE_ID_JOYPAD_SELECT)) {
      if(buttons&(1u<<RETRO_DEVICE_ID_JOYPAD_UP))cursor_y-=shell.pen_step();
      if(buttons&(1u<<RETRO_DEVICE_ID_JOYPAD_DOWN))cursor_y+=shell.pen_step();
      if(buttons&(1u<<RETRO_DEVICE_ID_JOYPAD_LEFT))cursor_x-=shell.pen_step();
      if(buttons&(1u<<RETRO_DEVICE_ID_JOYPAD_RIGHT))cursor_x+=shell.pen_step();
      cursor_x=std::clamp(cursor_x,0,255);cursor_y=std::clamp(cursor_y,0,191);
      // A SELECT tap is forwarded on release; SELECT plus pen controls is consumed.
      unsigned pen_keys=(1u<<RETRO_DEVICE_ID_JOYPAD_UP)|(1u<<RETRO_DEVICE_ID_JOYPAD_DOWN)|
        (1u<<RETRO_DEVICE_ID_JOYPAD_LEFT)|(1u<<RETRO_DEVICE_ID_JOYPAD_RIGHT)|(1u<<RETRO_DEVICE_ID_JOYPAD_A);
      if(buttons&pen_keys){
        select_used=true;
        if(arrangement.touch.w==0){
          if(shell.layout==DS_ONE||shell.layout==DS_PIP){manualTouch=true;screen_override=0;}
          else screen_override=1;
        }
      }
    }
    return;
  }
  if(dualOn && hit(RETRO_DEVICE_ID_JOYPAD_START)){companion=false;return;}
  unsigned previous_layout=shell.displayRevision;
  if(shell.control(edge) && (!shell.frame.moreOpened || !pd_ui_back(&shell.frame))){
    companion=false;
    if(dualOn)dualBottomComp=false;
  }
  if(shell.displayRevision!=previous_layout){screen_override=0;manualTouch=false;}

}
}
extern "C" {
RETRO_API void retro_set_environment(retro_environment_t cb){pd_ds::environment=cb;ds_set_environment(pd_ds::env);
  static const retro_input_descriptor d[]={
    {0,RETRO_DEVICE_JOYPAD,0,RETRO_DEVICE_ID_JOYPAD_UP,"Up"},
    {0,RETRO_DEVICE_JOYPAD,0,RETRO_DEVICE_ID_JOYPAD_DOWN,"Down"},
    {0,RETRO_DEVICE_JOYPAD,0,RETRO_DEVICE_ID_JOYPAD_LEFT,"Left"},
    {0,RETRO_DEVICE_JOYPAD,0,RETRO_DEVICE_ID_JOYPAD_RIGHT,"Right"},
    {0,RETRO_DEVICE_JOYPAD,0,RETRO_DEVICE_ID_JOYPAD_A,"DS A"},
    {0,RETRO_DEVICE_JOYPAD,0,RETRO_DEVICE_ID_JOYPAD_B,"DS B"},
    {0,RETRO_DEVICE_JOYPAD,0,RETRO_DEVICE_ID_JOYPAD_X,"DS X"},
    {0,RETRO_DEVICE_JOYPAD,0,RETRO_DEVICE_ID_JOYPAD_Y,"DS Y"},
    {0,RETRO_DEVICE_JOYPAD,0,RETRO_DEVICE_ID_JOYPAD_START,"DS Start"},
    {0,RETRO_DEVICE_JOYPAD,0,RETRO_DEVICE_ID_JOYPAD_SELECT,"DS Select / Stylus"},
    {0,RETRO_DEVICE_JOYPAD,0,RETRO_DEVICE_ID_JOYPAD_L,"DS L"},
    {0,RETRO_DEVICE_JOYPAD,0,RETRO_DEVICE_ID_JOYPAD_R,"DS R"},
    {0,RETRO_DEVICE_JOYPAD,0,RETRO_DEVICE_ID_JOYPAD_L2,"Companion"},
    {0,RETRO_DEVICE_JOYPAD,0,RETRO_DEVICE_ID_JOYPAD_R2,"Screen Auto Bottom Top"},
    {0,0,0,0,nullptr}};
  cb(RETRO_ENVIRONMENT_SET_INPUT_DESCRIPTORS,const_cast<retro_input_descriptor*>(d));}
RETRO_API void retro_set_video_refresh(retro_video_refresh_t cb){pd_ds::video=cb;ds_set_video_refresh(pd_ds::present);}
RETRO_API void retro_set_input_state(retro_input_state_t cb){pd_ds::input=cb;ds_set_input_state(pd_ds::filtered_input);}
RETRO_API void retro_get_system_info(retro_system_info* info){ds_get_system_info(info);info->library_name="PokeDaisy DS";info->library_version=PD_DESKTOP_VERSION;}
RETRO_API void retro_get_system_av_info(retro_system_av_info* info){
  ds_get_system_av_info(info);
  info->geometry={512,384,pd_ds::uiMaxW,pd_ds::uiMaxH,4.f/3.f};
}
RETRO_API bool retro_load_game(const retro_game_info* info){
  unsigned lang=0; // LANGUAGE's AUTO with no game language the menus have: the frontend's
  if(pd_ds::environment&&pd_ds::environment(RETRO_ENVIRONMENT_GET_LANGUAGE,&lang))pd_tr_set_system(pd_lang_of_libretro(lang));
  pd_ds::clear();pd_ds::width=512;pd_ds::height=384;
  pd_ds::perfOn=std::getenv("PD_DS_PERF")!=nullptr;
  pd_ds::ownSkip=false;pd_ds::reset_skip();
  if(const char* budget=std::getenv("PD_DS_FRAME_BUDGET")){
    const double ms=std::atof(budget);
    if(ms>0 && ms<=17)pd_ds::frameBudget=ms;
  }
  if(!ds_load_game(info))return false;
  // A cart DSperate doesn't list (a hack or homebrew with a code of its own) has the save chip its save file is the size
  // of, and DSperate looks for a .srm only. The host's is a .sav: without it the chip came up blank at the game's first
  // look, and that was written over the player's save.
  if(nds && nds->cart && !nds->cart->save_type_listed() && nds->cart->sram().empty() && info->path){
    const std::string saves=dir(RETRO_ENVIRONMENT_GET_SAVE_DIRECTORY);
    char sav[4096];pd_save_path(saves.empty()?".":saves.c_str(),info->path,sav,sizeof sav);
    std::ifstream f(sav,std::ios::binary|std::ios::ate);
    const std::streamoff size=f?std::streamoff(f.tellg()):0;
    if(size>0 && size<=0x800000+122){
      std::vector<ds::u8> data(static_cast<size_t>(size));f.seekg(0);
      if(f.read(reinterpret_cast<char*>(data.data()),size))nds->cart->load_save(data.data(),data.size());
    }
  }
  // The console's language is the program's, as on melonDS: DSperate's libretro boots a generated firmware in English, so
  // it is written there and the console started over (nothing has run yet). A player's own firmware.bin keeps its own.
  if(nds && nds->firmware_synthetic){
    ds::bios::UserSettings user;
    user.language=static_cast<ds::u8>(ds_console_language(dir(RETRO_ENVIRONMENT_GET_SAVE_DIRECTORY),info->path?info->path:""));
    if(user.language!=1 && nds->write_user_settings(ds::NDS::UserField::Language,user))ds_reset();
  }
  // DSperate's clock stays at 0:00 on 1/1/2000 until a frontend starts it: the device's time (day / night, berries,
  // the games' clocks). It survives a reset, which seeds it again.
  if(nds)nds->io.start_rtc_clock();
  // Read for the hash and the companion's art: a game too big for memory (or not a file) leaves the companion off
  // rather than throwing out of a C entry point.
  std::vector<uint8_t> rom;
  try{
    std::ifstream f(info->path?info->path:"",std::ios::binary|std::ios::ate);
    if(f){auto size=f.tellg();if(size>0){rom.resize(size_t(size));f.seekg(0);
      if(!f.read(reinterpret_cast<char*>(rom.data()),size))rom.clear();}}
  }catch(const std::exception&){rom.clear();rom.shrink_to_fit();
    log(RETRO_LOG_WARN,"PokeDaisy DS: couldn't read the ROM for the companion\n");}
  DsDexArt dexArt;
  if(rom.size()>=512) {
    // Preserve the existing exact-ROM guard: offsets and art are rev-specific.
    uint8_t hash[20];ds::crypto::sha1(rom.data(),rom.size(),hash);
    char dump[41];for(int i=0;i<20;++i)std::sprintf(dump+2*i,"%02x",hash[i]);
    const char* hex=ds_open_cart(dump,rom);
    pd_ds::shell.gameId=dump; // SETTINGS FOR: this cart's own settings file, by the file's SHA-1
    pd_ds::supported=!std::strcmp(hex,pd_ds_data::sha1);
    pd_ds::companionGame=ds_companion_cart(hex,rom);
    pd_ds::soulSilver=!std::strcmp(hex,pd_ds_data::soulSilverSha1);
    pd_ds::battleStyle=ds_battle_style(hex);
    ds_battle_set_base_pp({});
    ds_use_moves(DsGame::Unsupported,{},{});
    ds_use_names(ds_name_lines(rom,pd_ds::companionGame));
    pd_font_names_set(pd_names_font,pd_names_font_count);
    if(pd_ds::battleStyle)
      pd_ds::game=pk_nds_field_game(reinterpret_cast<const char*>(rom.data()+12),rom[30]);
    else if(pd_ds::companionGame==DsGame::Boundless) // Black 2's code under a header of its own
      pd_ds::game=pk_nds_field_game_rom(rom.data(),uint32_t(rom.size()));
    pd_ds::sceneGame=pd_ds::game?pd_ds::game:pk_nds_field_game_rom(rom.data(),uint32_t(rom.size()));
    if(!pd_ds::battleStyle)
      pd_ds::battleStyle=ds_battle_use_cart(rom,pd_ds::sceneGame,reinterpret_cast<const char*>(rom.data()+12));
    if(pd_ds::companionGame!=DsGame::Unsupported)pd_ds::map=ds_map_art(rom,pd_ds::companionGame);
    if(pd_ds::companionGame!=DsGame::Unsupported){
      dexArt=ds_dex_art(rom,pd_ds::companionGame);
      pd_ds::icons=ds_party_icons(rom,pd_ds::companionGame);
      ds_hunt_hooks(pd_ds::companionGame,&pd_ds::icons);
      pd_ds::hudItemIcons=ds_hud_item_icons(rom,pd_ds::companionGame);
      ds_item_icon_hook(&pd_ds::hudItemIcons);
      ds_battle_set_base_pp(ds_move_base_pp(rom,pd_ds::companionGame));
      ds_use_moves(pd_ds::companionGame,ds_companion_moves(rom,pd_ds::companionGame),ds_companion_abilities(rom,pd_ds::companionGame));
    }
  }
  // Only a host that says it draws it (PD_ENV_PROBE): a frontend answering every private command true showed nothing.
  {pd_companion ask{};ask.active=PD_ENV_PROBE;pd_ds::companionHost=pd_ds::environment && pd_ds::environment(PD_ENV_SET_COMPANION,&ask) && ask.active==1;}
  {pd_hud ask{};ask.active=PD_ENV_PROBE;pd_ds::hudHost=pd_ds::environment && pd_ds::environment(PD_ENV_SET_HUD,&ask) && ask.active==1;}
  pd_ds::choose_companion_canvas();
  // The companion's SCREEN rows, as the desktop core's: EXPAND lays the picture on a canvas shaped like the frontend's
  // screen, the game filling it (and the room DSperate can't draw the map into, its own soft edge glow). ZOOM and AUTO
  // ZOOM IN stay out of the list: with nothing drawn past the screens a step could only shrink the game.
  pd_ds::shell.hasExpand = true;
  pd_ds::shell.expandZoom = false;
  // FLY (this core has it for every supported game) can list every town or only the save's; SHINY ALERT reads the
  // wild battle's foe record below.
  pd_ds::shell.hasFlightArea = pd_ds::fly_supported();
  pd_ds::shell.hasShinyAlert = pd_ds::game && pd_ds::companionGame!=DsGame::Unsupported;
  // ACHIEVEMENT POPUPS / PROGRESS POPUPS: the host's RetroAchievements switches, when it has a client to ask.
  pd_ds::shell.hasRaPopups = pd_ds::shell_ra_popups(pd_ds::shell.raPopups,false);
  const auto old_layout=opt("pokedaisy_ds_layout");
  pd_ds::shell.boxMoveFn=[](int action,int party,int box,int slot,std::string& why){
    if(const char* refused=pd_ds::box_move_refused(action,party,box,slot)){why=refused;return false;}
    pd_ds::settle_party();
    if(!pd_ds::field_free())return false;
    return ds_box_move(nds->bus.main_ram.get(),nds->bus.main_ram_size(),pd_ds::companionGame,action,party,box,slot,why,&pd_ds::shell.dexArt);
  };
  pd_ds::shell.boxMoveToFn=[](int fromBox,int fromSlot,int toBox,int toSlot,std::string& why){
    if(const char* refused=pd_ds::box_move_refused(-1,-1,-1,-1)){why=refused;return false;}
    return ds_box_move_to(nds->bus.main_ram.get(),nds->bus.main_ram_size(),pd_ds::companionGame,
                          fromBox,fromSlot,toBox,toSlot,why);
  };
  pd_ds::sideBarsDir=std::string(dir(RETRO_ENVIRONMENT_GET_SAVE_DIRECTORY))+"/pokedaisy";
  pd_ds::sideBarsWas=-1;
  pd_ds::shell.init(dir(RETRO_ENVIRONMENT_GET_SAVE_DIRECTORY),
    old_layout=="top"?1:old_layout=="bottom"?2:old_layout=="stacked"?4:0,opt("pokedaisy_ds_hud")=="enabled");
  pd_ds::shell.raPopupsFn=pd_ds::shell_ra_popups;
  pd_ds::shell.playbackFn=pd_ds::shell_playback;
  pd_ds::shell.hasSpeedChip=pd_ds::environment && pd_ds::environment(PD_ENV_SET_SPEED_CHIP,nullptr);
  pd_ds::chipSent=-1;
  pd_ds::shell_playback(pd_ds::shell.playback,false);
  pd_ds::shell.settings.gameSpeed=pd_ds::shell.playback.gameSpeed; // GAME SPEED lives in host.ini too
  pd_ds::shell.ffFn=pd_ds::shell_ff;
  pd_ds::shell.appPrefsFn=pd_ds::shell_app_prefs;
  pd_ds::shell.sync_app_prefs();
  pd_ds::shell.openUrlFn=pd_ds::shell_open_url;
  pd_ds::shell.hasLinks=pd_ds::shell_links();
  pd_ds::shell.soundFn=pd_ds::shell_sound;
  pd_ds::shell.hasSound=pd_ds::shell_sound(-1);
  pd_ds::shell.set_game(pd_ds::companionGame,pd_ds::soulSilver);
  pd_ds::shell.open_areas(info->path);
  // The BATTLE tab's FIGHT / BAG / POKéMON / RUN, LAST BALL and ONE-TAP MOVES, on a game whose battle is read.
  pd_ds::battleControl.reset(pd_ds::game,pd_ds::read32);
  pd_ds::shell.battleControl=pd_ds::game && !pd_ds::game->battleManagerPtr && pd_ds::companionGame!=DsGame::Unsupported?&pd_ds::battleControl:nullptr;
  pd_ds::shell.lastBall=0;pd_ds::shell.lastBallLoaded=false;pd_ds::shell.ballsWere.clear();
  pd_ds::shell.hasOneTap=pd_ds::shell.battleControl!=nullptr;
  pd_ds::reset_patches();
  pd_ds::set_wild_rates();
  pd_ds::shell.dexArt=std::move(dexArt);
  log(RETRO_LOG_INFO,"PokeDaisy DS: companion %s\n",pd_ds::companionGame!=DsGame::Unsupported?"enabled":"unavailable for this ROM");
  return true;
}
RETRO_API void retro_reset(){
  if(pd_ds::shell.hunt_going() && pd_hunt_load_held(pd_ds::wall_ms()))return; // a shiny is out: SHINY HUNT keeps it
  pd_ds::shell.hunt_state_loaded();
  pd_ds::bossState.clear();pd_ds::bossRestoreState.clear();pd_ds::bossArmed=pd_ds::bossLost=pd_ds::bossRestore=false;
  pd_ds::clear_battle();pd_ds::reset_skip();pd_ds::noticeFrames=0;
  ds_reset();pd_ds::clear_hud_focus();pd_ds::stageReady=false;pd_ds::clear_field_actions();pd_ds::flyJob={};pd_ds::flyPicker=pd_ds::heldQuickConfirm=false;pd_ds::companion=pd_ds::quickOpen=false;pd_ds::shell.picker=-1;pd_ds::shell.summary=false;pd_ds::shell.details=false;pd_ds::shell.dexEntry=0;pd_ds::shell.guideLoadedPage=-1;pd_ui_guide_reset(&pd_ds::shell.frame);pd_ds::shell.placeRow=pd_ds::shell.mapAction=-1;pd_ds::screen_override=0;pd_ds::snapshot={};pd_ds::repelFull=0;pd_ds::tick=0;pd_ds::scene.reset();pd_ds::arrangement={};pd_ds::manualTouch=pd_ds::fieldValid=pd_ds::fieldMenuFlow=false;pd_ds::companionHold=0;
}
RETRO_API bool retro_unserialize(const void* data,size_t n){
  if(pd_ds::shell.hunt_going() && pd_hunt_load_held(pd_ds::wall_ms()))return false; // a shiny is out: SHINY HUNT keeps it
  pd_ds::bossState.clear();pd_ds::bossRestoreState.clear();pd_ds::bossArmed=pd_ds::bossLost=pd_ds::bossRestore=false;
  pd_ds::clear_battle();
  const bool ok=ds_load_state_keeping_save(data,n); // never the state's save over the battery save
  if(ok)pd_ds::shell.hunt_state_loaded();
  if(ok){pd_ds::reset_skip();pd_ds::noticeFrames=0;pd_ds::shell.battle={};pd_ds::shell.update_battle();pd_ds::stageReady=false;pd_ds::restoreGrace=4;pd_ds::set_wild_rates();}
  if(ok){pd_ds::clear_hud_focus();pd_ds::clear_field_actions();pd_ds::flyJob={};pd_ds::flyPicker=pd_ds::heldQuickConfirm=false;pd_ds::companion=pd_ds::quickOpen=false;pd_ds::shell.picker=-1;pd_ds::shell.summary=false;pd_ds::shell.details=false;pd_ds::shell.dexEntry=0;pd_ds::shell.guideLoadedPage=-1;pd_ui_guide_reset(&pd_ds::shell.frame);pd_ds::shell.placeRow=pd_ds::shell.mapAction=-1;pd_ds::screen_override=0;pd_ds::snapshot={};pd_ds::repelFull=0;pd_ds::tick=0;pd_ds::scene.reset();pd_ds::arrangement={};pd_ds::manualTouch=pd_ds::fieldValid=pd_ds::fieldMenuFlow=false;pd_ds::companionHold=0;}
  return ok;
}
RETRO_API void retro_unload_game(){
  pd_ds::shell.open_areas(nullptr); // the cart's file, held for them
  if(pd_ds::dualOn && pd_ds::environment){pd_second_screen off{};pd_ds::environment(PD_ENV_SET_SECOND_SCREEN,&off);}
  pd_ds::shell.achievements=nullptr;pd_ds::achievements.available=0;
  pd_ds::hudWindowOn=false;pd_ds::hud_send();
  pd_look_lend_end(&pd_ds::lookLent);
  pd_ds::reset_patches();ds_unload_game();pd_ds::clear();}
RETRO_API void retro_run(){
  if(const int chip=pd_ds::shell.settings.speedChip?1:0;pd_ds::shell.hasSpeedChip && chip!=pd_ds::chipSent){
    pd_ds::chipSent=chip;
    pd_ds::environment(PD_ENV_SET_SPEED_CHIP,&pd_ds::chipSent);
  }
  if(!nds)return;
  pd_look_backdrop_use(pd_ds::environment,&pd_ds::shell.settings); // MY LOOK's COMPANION BACKGROUND, while one is picked
  static unsigned achievementFrames=0,nuzFrames=0;
  // NUZLOCKE follows the run from the save and battle reads, whether or not the companion shows. Only while the run is
  // on, and every half second: the same sample rate the GB / GBA cores use.
  if(pd_ds::shell.nuzOn && pd_ds::companionGame!=DsGame::Unsupported && nuzFrames%30==0){
    auto save=ds_read_companion(nds->bus.main_ram.get(),nds->bus.main_ram_size(),pd_ds::companionGame);
    pd_snapshot battle{};
    ds_read_battle_companion(pd_ds::game,pd_ds::read32,nds->bus.main_ram.get(),nds->bus.main_ram_size(),save,battle);
    pd_ds::shell.nuz_tick(save,battle);
  }
  ++nuzFrames;
  pd_ds::hunt_run(nuzFrames);
  if(pd_ds::achievements.available==0 || pd_ds::shell.frame.tab==PD_TAB_ACHIEVEMENTS ? achievementFrames%15==0 :
     achievementFrames%30==0)
    pd_ds::achievements_sync();
  ++achievementFrames;
  pd_ds::ds_text_tick();
  input_poll_cb();
  pd_ds::dual_poll();
  // The frontend's settings in the companion's SETTINGS (PD_ENV_FRONT_ROWS), the row pressed last frame handed to it; its
  // menu's SETTINGS opens the companion there.
  if(pd_ds::environment){
    pd_front_rows front{};
    front.press=pd_ds::shell.take_front_press();
    if(pd_ds::environment(PD_ENV_FRONT_ROWS,&front)){
      pd_ds::shell.set_front_rows(front.count,front.label,front.value,front.group);
      if(front.open_settings){
        pd_ds::refresh();
        pd_ds::companion=true;pd_ds::quickOpen=false;pd_ds::clear_hud_focus();
        if(pd_ds::dualOn)pd_ds::dualBottomComp=true;
        pd_ds::shell.open_front_rows();
        // The A that picked the host menu's SETTINGS is still down: not a press on the row the companion opens at.
        pd_ds::old_buttons=0;
        for(unsigned id=0;id<16;++id)if(pd_ds::input(0,RETRO_DEVICE_JOYPAD,0,id))pd_ds::old_buttons|=1u<<id;
      }
    }
  }
  const unsigned previous=pd_ds::old_buttons;
  const bool menuWasOpen=(pd_ds::companion && !pd_ds::dualOn) || pd_ds::quickOpen || pd_ds::hudCursor>=0;
  pd_ds::controls();
  pd_ds::menuKeys.frame(pd_ds::buttons&~previous,pd_ds::buttons,menuWasOpen?~0u:0u);
  pd_ds::companion_pointer();
  pd_ds::dual_touch_companion();
  const int field=pk_nds_field_state(pd_ds::sceneGame,pd_ds::read32,nullptr,0);
  if(pd_ds::shell.frame.battleWasOn && !(field&PK_NDS_FIELD_BATTLE)){
    pd_ds::shell.battle={};
    pd_ds::shell.update_battle();
  }
  pd_ds::update_shiny_alert(field);
  pd_ds::update_battle(menuWasOpen?0:pd_ds::buttons&~previous,field);
  if((pd_ds::companion && !pd_ds::dualOn) || pd_ds::quickOpen || pd_ds::hudCursor>=0){
    if(pd_ds::quickOpen)pd_ds::draw_quick();
    else if(pd_ds::companion)pd_ds::draw_companion();
    else pd_ds::present(nullptr,0,0,0);
    static const int16_t silence[548*2]={};audio_batch_cb(silence,547);
  }else {
    pd_ds::update_fly();
    pd_ds::swallowMenuInput=menuWasOpen;
    if(pd_ds::field_free(field))
      pk_nds_field_state(pd_ds::game,pd_ds::read32,pd_ds::write32,pd_ds::shell.settings.wildOff);
    constexpr unsigned directions=(1u<<RETRO_DEVICE_ID_JOYPAD_UP)|(1u<<RETRO_DEVICE_ID_JOYPAD_DOWN)|
      (1u<<RETRO_DEVICE_ID_JOYPAD_LEFT)|(1u<<RETRO_DEVICE_ID_JOYPAD_RIGHT);
    pd_ds::autoRunThisFrame=pd_ds::shell.autoRun && !pd_ds::manualTouch &&
      !pd_ds::pcJob && ds_auto_run(field,pd_ds::buttons&directions,pd_ds::buttons&(1u<<RETRO_DEVICE_ID_JOYPAD_A));
    if(pd_ds::ownSkip && fs_mode!=Skip::Off){
      // Last frame's work against the budget; see ownSkip.
      pd_ds::frameDebt=std::clamp(pd_ds::frameDebt+pd_ds::frameWork-pd_ds::frameBudget,0.0,pd_ds::maxDebt);
      pd_ds::skipRun=pd_ds::frameDebt>pd_ds::skipDebt && pd_ds::skipRun<2?pd_ds::skipRun+1:0;
      fs_behind=pd_ds::skipRun>0;
      pd_ds::frameWork=pd_ds::frameBudget;   // a frame that never presents neither adds nor pays
    }
    const double r0=pd_ds::perfOn||pd_ds::ownSkip?pd_ds::perf_now():0;
    pd_ds::runStart=r0;
    ds_run();
    pd_ds::runStart=0;
    if(pd_ds::perfOn){
      pd_ds::perfRun+=pd_ds::perf_now()-r0;
      if(nds->gpu.will_skip_frame())++pd_ds::perfSkipped;
      pd_ds::perf_report();
    }
    pd_ds::update_pc();
    pd_ds::update_fly_call();
    pd_ds::swallowMenuInput=false;
    ++pd_ds::tick;
  }
  pd_ds::dual_draw();
  // Once a frame, whichever way it was drawn (the quick menu, the companion, a frame DSperate skipped).
  if(pd_ds::noticeFrames)--pd_ds::noticeFrames;
  pd_ds::hud_send();
}
}
