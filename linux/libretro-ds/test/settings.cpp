// Settings changes go through real controller navigation and shared rendering.
extern "C" {
#include "pd_tr.h"
}
#include "companion_ui.h"
#include "pd_shiny_odds.h"
#include "map_art.h"
#include "data_gen.h"
#include "pd_ui_internal.h"
#include "libretro.h"
extern "C" {
#include "../../hud.h"
#include "pd_style.h"
}
#include <algorithm>
#include <cassert>
#include <cstdio>
#include <cstring>
#include <fstream>
#include <iterator>
#include <filesystem>
#include <unistd.h>
static void press(DsCompanionUi& ui,unsigned id){assert(!ui.control(1u<<id));}
// A row is in the list itself, or on the QUALITY OF LIFE / BATTLE page.
static bool in_list(const DsCompanionUi& ui,int row){return std::find(ui.order.begin(),ui.order.end(),row)!=ui.order.end();}
static bool listed(DsCompanionUi& ui,int row){
  int at=0;ui.build_order(); // the pages' rows are the last view's that was built
  return in_list(ui,row) || DsCompanionUi::page_with(row,at)!=DsCompanionUi::SubNone;
}
// Goes to a row by the keys, through the page it is on; open_row then presses A on it.
static void go_to_row(DsCompanionUi& ui,int row){
  int at=0;ui.build_order();ui.subPage=DsCompanionUi::SubNone;
  const int page=in_list(ui,row)?int(DsCompanionUi::SubNone):DsCompanionUi::page_with(row,at);
  if(page==DsCompanionUi::SubNone){ui.setting=row;return;}
  ui.setting=page==DsCompanionUi::SubQol?DsCompanionUi::QolPage:DsCompanionUi::BattlePage;
  press(ui,RETRO_DEVICE_ID_JOYPAD_A);assert(ui.subPage==page);
  for(int i=0;i<at;++i)press(ui,RETRO_DEVICE_ID_JOYPAD_DOWN);
}
static void open_row(DsCompanionUi& ui,int row){
  go_to_row(ui,row);press(ui,RETRO_DEVICE_ID_JOYPAD_A);assert(ui.setting==row);
}
static std::string temp_dir(const char* tag){
  // Beside the binary: CTest can pass a POSIX TEMP the native process cannot open.
  const std::filesystem::path p=std::filesystem::current_path()/(std::string(tag)+"-"+std::to_string(getpid()));
  std::filesystem::remove_all(p); // an earlier run's: a container gives the same process ids again
  std::filesystem::create_directories(p);return p.string();
}
static void ppm(const char* path,const std::vector<uint32_t>& px,int w=341,int h=256){
  FILE* f=fopen(path,"wb");assert(f);fprintf(f,"P6\n%d %d\n255\n",w,h);
  for(auto p:px){fputc(p>>16&255,f);fputc(p>>8&255,f);fputc(p&255,f);}fclose(f);
}
// The host's RetroAchievements popup switches, as the RETRO page and its ra.ini hold them.
static bool raHostPopups=true,raHostProgress=true;static int raHostWrites=0;
static int boxMoves=0,boxMoveAction=-1;
static bool raHostWrite(DsRaPopups& p,bool write){
  if(write){raHostPopups=p.popups;raHostProgress=p.progress;++raHostWrites;}
  else{p.popups=raHostPopups;p.progress=raHostProgress;}
  return true;
}
int main(int argc,char** argv){
  assert(argc==3);
  // A directory of its own under the system's temp folder: mkdtemp is POSIX-only (the suite also builds on Windows).
  const std::string path=temp_dir("pdds-settings");
  DsCompanionUi ui;ui.init(path);assert(ui.settings.hud && ui.companion_id()==RETRO_DEVICE_ID_JOYPAD_L2);
  // APP ends as Android's does: TIPS, LANGUAGE, DISCORD, SEND A BUG REPORT, HELP.
  assert(ui.order.size()>=5);
  assert(ui.order[ui.order.size()-5]==DsCompanionUi::Tips);
  assert(ui.order[ui.order.size()-4]==DsCompanionUi::Language);
  assert(ui.order[ui.order.size()-3]==DsCompanionUi::Discord);
  assert(ui.order[ui.order.size()-2]==DsCompanionUi::SendBugReport);
  assert(ui.order.back()==DsCompanionUi::Help);
  std::ifstream f(argv[1],std::ios::binary);std::vector<uint8_t> ram{std::istreambuf_iterator<char>(f),{}};
  auto s=ds_read_companion(ram.data(),ram.size());assert(s.valid);
  // BOXES: the same Party -> PC -> party moves the core makes use the live save image, so the running game shows
  // them without a reboot. Work on a copy: the UI checks below still read the fixture as it came.
  {
    std::vector<uint8_t> work=ram;DsCompanion boxes=ds_read_companion(work.data(),work.size(),DsGame::Platinum);
    assert(ds_read_boxes(work.data(),work.size(),DsGame::Platinum,boxes));
    assert(!boxes.boxes.empty());assert(boxes.boxes[0].name=="BOX 1");   // the PC block's own offset: the box name sits past the records
    std::string why;
    // The fixture's party is its one TURTWIG: the PC keeps the last POKéMON that can fight in the party.
    assert(boxes.party.size()==1);
    assert(!ds_box_move(work.data(),work.size(),DsGame::Platinum,0,0,0,-1,why) && !why.empty());
    {
      // A second copy of it in the party (Platinum's save: the party count at +0x9C, the 236-byte records from +0xA0).
      const auto at=[&](uint32_t a){return work.data()+(a-0x02000000u);};
      uint32_t save=0;std::memcpy(&save,at(pd_ds_data::saveDataPtr),4);
      uint8_t* general=at(save+pd_ds_data::bodyOff);
      std::memcpy(general+0xA0+236,general+0xA0,236);
      const uint32_t two=2;std::memcpy(general+0x9C,&two,4);
    }
    boxes=ds_read_companion(work.data(),work.size(),DsGame::Platinum);
    assert(ds_read_boxes(work.data(),work.size(),DsGame::Platinum,boxes));
    const int partyCount=int(boxes.party.size());assert(partyCount==2);
    why.clear();
    assert(ds_box_move(work.data(),work.size(),DsGame::Platinum,0,0,0,-1,why));
    {
      // The game's next save writes its boxes only with this word set: without it the deposited one would be gone.
      uint32_t save=0,changed=0;std::memcpy(&save,work.data()+(pd_ds_data::saveDataPtr-0x02000000u),4);
      std::memcpy(&changed,work.data()+(save+0x0c-0x02000000u),4);assert(changed==1);
    }
    DsCompanion deposited=ds_read_companion(work.data(),work.size(),DsGame::Platinum);
    assert(ds_read_boxes(work.data(),work.size(),DsGame::Platinum,deposited));
    assert(int(deposited.party.size())==partyCount-1);assert(deposited.boxes[0].has[0]);
    // Dragging the deposited Pokémon to another box moves its record, and dragging it back restores it.
    assert(ds_box_move_to(work.data(),work.size(),DsGame::Platinum,0,0,1,0,why));
    DsCompanion moved=ds_read_companion(work.data(),work.size(),DsGame::Platinum);
    assert(ds_read_boxes(work.data(),work.size(),DsGame::Platinum,moved));
    assert(!moved.boxes[0].has[0] && moved.boxes[1].has[0]);
    {
      // A boxed Pokémon's HP: none without the cart's data, its full HP from the base stats with it (never made up).
      const DsMon& b=moved.boxes[1].mons[0];
      assert(b.hp==0 && b.maxHp==0);
      DsDexArt cart;cart.details.resize(700);
      for(auto& d:cart.details){d.stats={50,60,70,80,90,100};d.growth=0;}
      DsCompanion withCart=ds_read_companion(work.data(),work.size(),DsGame::Platinum);
      assert(ds_read_boxes(work.data(),work.size(),DsGame::Platinum,withCart,&cart));
      const DsMon& h=withCart.boxes[1].mons[0];
      assert(h.hp==h.maxHp && h.maxHp==(2*50+h.ivs[0]+h.evs[0]/4)*h.level/100+h.level+10);
    }
    assert(ds_box_move_to(work.data(),work.size(),DsGame::Platinum,1,0,0,0,why));
    // A withdraw needs the cart's base stats and growth rates: without them it's refused and nothing moves.
    why.clear();assert(!ds_box_move(work.data(),work.size(),DsGame::Platinum,1,-1,0,0,why) && !why.empty());
    DsDexArt art;art.details.resize(700);
    for(auto& d:art.details){d.stats={50,60,70,80,90,100};d.growth=0;}
    assert(ds_box_move(work.data(),work.size(),DsGame::Platinum,1,-1,0,0,why,&art));
    DsCompanion withdrawn=ds_read_companion(work.data(),work.size(),DsGame::Platinum);
    assert(ds_read_boxes(work.data(),work.size(),DsGame::Platinum,withdrawn));
    assert(int(withdrawn.party.size())==partyCount);assert(!withdrawn.boxes[0].has[0]);
    assert(withdrawn.party[partyCount-1].species==deposited.boxes[0].mons[0].species);
    {
      // Its party fields are the game's: full HP and stats from base stats, IVs, EVs, nature and its level.
      const DsMon& m=withdrawn.party[partyCount-1];
      assert(m.hp==m.maxHp && m.maxHp==(2*50+m.ivs[0]+m.evs[0]/4)*m.level/100+m.level+10);
    }
  }
  std::vector<uint32_t> px(341*256);pd_canvas c;pd_canvas_init(&c,341,256,px.data());
  auto draw=[&](){ui.draw(&c,s,true,{},{});};draw();
  assert(ds_read_boxes(ram.data(),ram.size(),DsGame::Platinum,s));
  ui.frame.tab=PD_TAB_BOXES;draw();
  assert(ui.frame.tab==PD_TAB_BOXES && ui.frame.boxes && ui.frame.boxes->boxCount==18 && ui.frame.boxMoves);
  {
    // Each box shows its own: one in box 1 and one in box 3, neither in the other's.
    const auto were=s.boxes;
    for(auto& b:s.boxes)b.has={};
    s.boxes[0].has[4]=s.boxes[2].has[3]=true;
    s.boxes[0].mons[4].species=74;s.boxes[2].mons[3].species=29;
    draw();
    assert(ui.frame.boxes->has[4] && !ui.frame.boxes->has[3] && ui.frame.boxes->count[0]==1 && ui.frame.boxes->count[2]==1);
    ui.frame.boxShown=2;draw();
    assert(ui.frame.boxes->has[3] && !ui.frame.boxes->has[4] && ui.frame.boxes->mons[3].species==29);
    ui.frame.boxShown=0;s.boxes=were;draw();
  }
  bool boxHit=false;for(int i=0;i<ui.frame.hitCount;i++)if(ui.frame.hits[i].id>=HIT_BOX_SLOT && ui.frame.hits[i].id<HIT_BOX_SLOT+PD_BOX_SLOTS)boxHit=true;
  assert(boxHit);
  // A party summary's DEPOSIT opens the box pick, and the picked box runs the host's live move once.
  ui.boxMoveFn=[](int action,int,int box,int,std::string&){++boxMoves;boxMoveAction=action;return box==0;};
  ui.frame.tab=PD_TAB_PARTY;ui.selected=0;ui.summary=true;draw();
  int depositX=-1,depositY=-1;
  for(int i=0;i<ui.frame.hitCount;i++)if(ui.frame.hits[i].id==HIT_SUMMARY_PC){depositX=ui.frame.hits[i].x+2;depositY=ui.frame.hits[i].y+2;}
  assert(depositX>=0);ui.touch(depositX,depositY,true);ui.touch(depositX,depositY,false);
  assert(ui.frame.overlay==PD_OVERLAY_PICK_BOX);draw();
  int pickX=-1,pickY=-1;for(int i=0;i<ui.frame.hitCount;i++)if(ui.frame.hits[i].id==HIT_BOX_PICK){pickX=ui.frame.hits[i].x+2;pickY=ui.frame.hits[i].y+2;}
  assert(pickX>=0);ui.touch(pickX,pickY,true);ui.touch(pickX,pickY,false);
  assert(boxMoves==1 && boxMoveAction==0);
  ui.summary=false;ui.frame.tab=PD_TAB_PARTY;draw();
  // HOME takes one of the bar's five places: four tab chips and gear are left.
  int tabs=0;bool home=false;for(int i=0;i<ui.frame.hitCount;i++){
    if(ui.frame.hits[i].id>=HIT_TAB && ui.frame.hits[i].id<HIT_TAB+PD_TAB_COUNT)++tabs; // the tab chips, gear and MORE aside
    home|=ui.frame.hits[i].id==HIT_HOME;
  }
  assert(tabs==5 && home);
  s.party.resize(6,s.party[0]);draw();
  press(ui,RETRO_DEVICE_ID_JOYPAD_DOWN);assert(ui.selected==2);
  press(ui,RETRO_DEVICE_ID_JOYPAD_RIGHT);assert(ui.selected==3);
  ui.selected=0;
  press(ui,RETRO_DEVICE_ID_JOYPAD_L);assert(ui.frame.tab==PD_TAB_HOME);
  press(ui,RETRO_DEVICE_ID_JOYPAD_L);assert(ui.frame.tab==PD_TAB_SETTINGS);
  draw();ppm((std::string(argv[2])+"/settings.ppm").c_str(),px);
  // The settings scroll bar drags, in the main window's own touch path: press its thumb, move down, let go.
  draw();
  const struct pd_hit* bar=nullptr;
  for(int i=0;i<ui.options.hitCount;++i)if(ui.options.hits[i].id==HIT_SCROLL_BAR)bar=&ui.options.hits[i];
  assert(bar && bar->h>24);
  const int barX=bar->x+bar->w/2,barTop=bar->y;
  const int beforeScroll=ui.options.settingsScroll;
  assert(ui.touch(barX,barTop+4,true));
  assert(ui.touch(barX,barTop+bar->h/2,true));
  assert(ui.touch(barX,barTop+bar->h/2,false));
  assert(ui.options.settingsScroll!=beforeScroll);
  // A redraw leaves the bar where the drag put it: the list follows a new choice, not every draw (a drag that
  // scrolled the selected row out of view used to snap straight back to it).
  const int draggedScroll=ui.options.settingsScroll;
  draw();
  assert(ui.options.settingsScroll==draggedScroll);
  // A finger on the rows themselves scrolls the list too, and presses nothing where it lifts (GitLab / Discord: every
  // drag flipped the setting under the finger).
  {
    ui.options.settingsScroll=0;draw();
    const int was=ui.setting;std::vector<std::string> values;
    for(int row:ui.order)values.push_back(ui.row_value(row));
    assert(ui.touch(180,160,true));
    for(int y=150;y>=60;y-=10){assert(ui.touch(180,y,true));draw();}
    assert(ui.touch(180,60,false));draw();
    assert(ui.options.settingsScroll==100 && ui.setting==was && ui.picker==-1);
    for(size_t i=0;i<ui.order.size();++i)assert(ui.row_value(ui.order[i])==values[i]);
  }
  // A new choice still comes into view: the follow is skipped for a drag, not for the D-pad.
  ui.setting=ui.order.back();
  draw();
  assert(ui.options.settingsScroll!=draggedScroll);
  // The rail now has all nine app groups, and a click on each lands on that group's first row.
  const DsCompanionUi::Row firstRow[9]={DsCompanionUi::GameTitle,DsCompanionUi::Ff,DsCompanionUi::Volume,
    DsCompanionUi::Battles,DsCompanionUi::Layout,DsCompanionUi::Theme,DsCompanionUi::HudButton,
    DsCompanionUi::CompanionButton,DsCompanionUi::ResumeGames};
  for(int group=0;group<9;++group){
    const int y=3+group*23+10;
    assert(ui.touch(20,y,true));assert(ui.touch(20,y,false));
    assert(ui.setting==firstRow[group]);
    draw();ppm((std::string(argv[2])+"/settings-group-"+std::to_string(group)+".ppm").c_str(),px);
  }
  // The GAME group's facts show (the game, place, money and host) and do nothing when pressed.
  ui.setting=DsCompanionUi::GameTitle;press(ui,RETRO_DEVICE_ID_JOYPAD_A);
  assert(ui.picker==-1 && ui.frame.overlay==PD_OVERLAY_NONE);
  ui.setting=DsCompanionUi::Layout;
  press(ui,RETRO_DEVICE_ID_JOYPAD_A);assert(ui.picker==DsCompanionUi::Layout);
  press(ui,RETRO_DEVICE_ID_JOYPAD_DOWN);draw();ppm((std::string(argv[2])+"/layout-picker.ppm").c_str(),px);
  press(ui,RETRO_DEVICE_ID_JOYPAD_DOWN);press(ui,RETRO_DEVICE_ID_JOYPAD_DOWN);
  press(ui,RETRO_DEVICE_ID_JOYPAD_A);assert(ui.layout==3 && ui.picker==-1);
  // Cancel does not apply a highlighted choice.
  press(ui,RETRO_DEVICE_ID_JOYPAD_A);press(ui,RETRO_DEVICE_ID_JOYPAD_UP);press(ui,RETRO_DEVICE_ID_JOYPAD_B);assert(ui.layout==3);
  // The app's group order puts GAME / FF / SOUND / GAMEPLAY before SCREENS, so HUD no longer follows DS LAYOUT.
  ui.setting=DsCompanionUi::Hud;assert(ui.setting==DsCompanionUi::Hud);
  // HUD opens the shared HUD page (the GB / GBA cores' own): its first row switches the HUD, B comes back. No HEAL part: a DS game has none.
  press(ui,RETRO_DEVICE_ID_JOYPAD_A);
  assert(ui.frame.overlay==PD_OVERLAY_HUD && pd_ui_tab_menu_count(&ui.frame)==4+PD_HUD_PARTS-1 && ui.settings.hud);
  press(ui,RETRO_DEVICE_ID_JOYPAD_A);assert(!ui.settings.hud);
  press(ui,RETRO_DEVICE_ID_JOYPAD_A);assert(ui.settings.hud);
  draw();ppm((std::string(argv[2])+"/hud-page.ppm").c_str(),px);
  press(ui,RETRO_DEVICE_ID_JOYPAD_DOWN);press(ui,RETRO_DEVICE_ID_JOYPAD_A);
  assert(ui.settings.hudLayout==0); // LAYOUT is N/A on DS: one layout
  press(ui,RETRO_DEVICE_ID_JOYPAD_B);assert(ui.frame.overlay==PD_OVERLAY_NONE && ui.setting==DsCompanionUi::Hud);
  // CONTROLS is its own group now, so the button row is reached by the rail rather than from HUD's neighbour.
  ui.setting=DsCompanionUi::CompanionButton;
  press(ui,RETRO_DEVICE_ID_JOYPAD_A);
  press(ui,RETRO_DEVICE_ID_JOYPAD_DOWN);press(ui,RETRO_DEVICE_ID_JOYPAD_DOWN);press(ui,RETRO_DEVICE_ID_JOYPAD_A);
  assert(ui.companion_id()==RETRO_DEVICE_ID_JOYPAD_X);
  ui.setting=DsCompanionUi::ScreenButton;
  press(ui,RETRO_DEVICE_ID_JOYPAD_A);press(ui,RETRO_DEVICE_ID_JOYPAD_DOWN);press(ui,RETRO_DEVICE_ID_JOYPAD_A);
  assert(ui.screen_id()==RETRO_DEVICE_ID_JOYPAD_R2 && !ui.error.empty());
  // Choose NONE for screen shortcut, then FAST pen speed.
  press(ui,RETRO_DEVICE_ID_JOYPAD_A);for(int i=0;i<3;i++)press(ui,RETRO_DEVICE_ID_JOYPAD_DOWN);press(ui,RETRO_DEVICE_ID_JOYPAD_A);
  press(ui,RETRO_DEVICE_ID_JOYPAD_DOWN);assert(ui.setting==DsCompanionUi::PenSpeed);
  press(ui,RETRO_DEVICE_ID_JOYPAD_A);press(ui,RETRO_DEVICE_ID_JOYPAD_DOWN);press(ui,RETRO_DEVICE_ID_JOYPAD_A);
  assert(ui.screen_id()==-1 && ui.pen_step()==6);draw();ppm((std::string(argv[2])+"/settings-controls.ppm").c_str(),px);
  // FF SPEED, GAME VOLUME, MUTE GAME and REWIND write the host's playback values through the callback.
  static int playbackWrites=0;
  struct Playback { static bool write(DsPlaybackState& s,bool set){
    if(set)++playbackWrites;
    (void)s;return true;
  }};
  ui.playbackFn=Playback::write;
  ui.playback.volume=50;ui.playback.ffSpeed=4;ui.playback.muted=false;ui.playback.rewind=false;
  ui.setting=DsCompanionUi::Volume;press(ui,RETRO_DEVICE_ID_JOYPAD_A);assert(ui.picker==DsCompanionUi::Volume);
  press(ui,RETRO_DEVICE_ID_JOYPAD_DOWN);press(ui,RETRO_DEVICE_ID_JOYPAD_A);assert(ui.playback.volume==60);
  ui.setting=DsCompanionUi::FfSpeed;press(ui,RETRO_DEVICE_ID_JOYPAD_A);
  press(ui,RETRO_DEVICE_ID_JOYPAD_DOWN);press(ui,RETRO_DEVICE_ID_JOYPAD_A);assert(ui.playback.ffSpeed==5);
  ui.setting=DsCompanionUi::Mute;press(ui,RETRO_DEVICE_ID_JOYPAD_A);assert(ui.playback.muted);
  ui.setting=DsCompanionUi::Rewind;press(ui,RETRO_DEVICE_ID_JOYPAD_A);assert(ui.playback.rewind);
    assert(playbackWrites==4);
  ui.playbackFn=nullptr;
  // APP's RESUME GAMES / TIPS are the host's own when it answers, and its three links open through it.
  static int appWrites=0;
  struct AppPrefs { static bool run(DsAppPrefs& p,bool write){
    if(write)++appWrites;
    else{p.resume=true;p.tips=true;}
    return true;
  }};
  ui.appPrefsFn=AppPrefs::run;ui.sync_app_prefs();
  assert(ui.hasAppPrefs && ui.settings.autoResume && ui.settings.tips);
  ui.setting=DsCompanionUi::ResumeGames;press(ui,RETRO_DEVICE_ID_JOYPAD_A);
  assert(!ui.settings.autoResume && appWrites==1);
  ui.setting=DsCompanionUi::Tips;press(ui,RETRO_DEVICE_ID_JOYPAD_A);
  assert(!ui.settings.tips && appWrites==2);
  static int linksOpened=0;
  struct OpenLink { static bool run(const std::string& url){++linksOpened;return !url.empty();} };
  ui.openUrlFn=OpenLink::run;ui.hasLinks=true;
  ui.setting=DsCompanionUi::Discord;press(ui,RETRO_DEVICE_ID_JOYPAD_A);
  ui.setting=DsCompanionUi::Help;press(ui,RETRO_DEVICE_ID_JOYPAD_A);
  assert(linksOpened==2 && ui.error.empty());
  ui.settings.autoResume=ui.settings.tips=true;
  assert(ui.touch(20,3+8*23+10,true));assert(ui.touch(20,3+8*23+10,false));
  ui.setting=DsCompanionUi::ResumeGames;draw();
  ppm((std::string(argv[2])+"/settings-app-host.ppm").c_str(),px);
  ui.hasAppPrefs=false;ui.hasLinks=false;ui.appPrefsFn=nullptr;ui.openUrlFn=nullptr;
  ui.setting=DsCompanionUi::Battles;
  press(ui,RETRO_DEVICE_ID_JOYPAD_A);assert(!ui.autoBattles);
  DsCompanionUi reloaded;reloaded.init(path);
  assert(reloaded.layout==3 && !reloaded.autoBattles && reloaded.settings.hud && reloaded.companion_id()==RETRO_DEVICE_ID_JOYPAD_X && reloaded.screen_id()==-1 && reloaded.pen_step()==6);
  // A cancelled reset leaves the file and current values alone.
  ui.setting=DsCompanionUi::QuickStyle;press(ui,RETRO_DEVICE_ID_JOYPAD_A);assert(ui.settings.quickGrid);
  ui.setting=DsCompanionUi::Reset;press(ui,RETRO_DEVICE_ID_JOYPAD_A);assert(ui.choice==0);press(ui,RETRO_DEVICE_ID_JOYPAD_A);assert(ui.layout==3);
  press(ui,RETRO_DEVICE_ID_JOYPAD_A);press(ui,RETRO_DEVICE_ID_JOYPAD_DOWN);press(ui,RETRO_DEVICE_ID_JOYPAD_A);
  assert(ui.layout==0 && ui.autoBattles && ui.settings.hud && ui.companion_id()==RETRO_DEVICE_ID_JOYPAD_L2);
  reloaded.init(path);assert(reloaded.layout==0 && reloaded.settings.hud);
  // Keep the two engines' preferences independent in a common frontend save directory.
  std::filesystem::create_directory(std::string(path)+"/pokedaisy");
  {std::ofstream gb(std::string(path)+"/pokedaisy/settings.ini");gb<<"hud=1\naspect=2\n";}
  DsCompanionUi separate;separate.init(path);assert(separate.settings.hud);
  std::filesystem::remove(ui.path);
  separate.init(path);assert(separate.settings.hud); // GBA file is not a DS migration source
  {std::ofstream legacy(std::string(path)+"/pokedaisy/settings.ini");legacy<<"hud=1\nds_layout=4\n";}
  separate.init(path);assert(separate.settings.hud && separate.layout==4);
  assert(separate.save()); // DS-authored legacy settings migrate without modifying the source
  // Every appended layout is selectable and survives a real settings reload.
  ui.init(path);ui.layout=0;ui.frame.tab=PD_TAB_SETTINGS;ui.setting=0;
  for(int mode=0;mode<7;++mode){
    press(ui,RETRO_DEVICE_ID_JOYPAD_A);
    for(int i=0;i<mode;++i)press(ui,RETRO_DEVICE_ID_JOYPAD_DOWN);
    press(ui,RETRO_DEVICE_ID_JOYPAD_A);assert(ui.layout==mode);
    reloaded.init(path);assert(reloaded.layout==mode);
    // Return to zero so the next selection starts at the same row.
    press(ui,RETRO_DEVICE_ID_JOYPAD_A);
    for(int i=0;i<mode;++i)press(ui,RETRO_DEVICE_ID_JOYPAD_UP);
    press(ui,RETRO_DEVICE_ID_JOYPAD_A);assert(ui.layout==0);
  }
  assert(ui.hud_id()==-1);
  ui.setting=DsCompanionUi::HudButton;
  press(ui,RETRO_DEVICE_ID_JOYPAD_A);
  press(ui,RETRO_DEVICE_ID_JOYPAD_UP); // R2 is already the screen switch.
  press(ui,RETRO_DEVICE_ID_JOYPAD_A);
  assert(ui.hud_id()==-1 && !ui.error.empty());
  press(ui,RETRO_DEVICE_ID_JOYPAD_A);
  for(int i=0;i<3;++i)press(ui,RETRO_DEVICE_ID_JOYPAD_UP);
  press(ui,RETRO_DEVICE_ID_JOYPAD_A);
  assert(ui.hud_id()==RETRO_DEVICE_ID_JOYPAD_Y);
  reloaded.init(path);
  assert(reloaded.hud_id()==RETRO_DEVICE_ID_JOYPAD_Y);
  // SIZE and the parts are rows of the HUD page: SIZE cycles NORMAL to LARGE, POKé BALLS and REPEL STEPS hide.
  ui.setting=DsCompanionUi::Hud;
  press(ui,RETRO_DEVICE_ID_JOYPAD_A);assert(ui.frame.overlay==PD_OVERLAY_HUD && ui.settings.hudSize==PD_HUD_NORMAL);
  for(int i=0;i<3;++i)press(ui,RETRO_DEVICE_ID_JOYPAD_DOWN);
  press(ui,RETRO_DEVICE_ID_JOYPAD_A);
  for(int i=0;i<PD_HUD_BALLS+1;++i)press(ui,RETRO_DEVICE_ID_JOYPAD_DOWN);
  press(ui,RETRO_DEVICE_ID_JOYPAD_A);
  press(ui,RETRO_DEVICE_ID_JOYPAD_DOWN);
  press(ui,RETRO_DEVICE_ID_JOYPAD_A);
  press(ui,RETRO_DEVICE_ID_JOYPAD_B);
  reloaded.init(path);
  assert(reloaded.settings.hudSize==PD_HUD_LARGE);
  ui.setting=DsCompanionUi::HudMinimal;
  press(ui,RETRO_DEVICE_ID_JOYPAD_A);
  reloaded.init(path);
  assert(reloaded.hudMinimal && (reloaded.settings.hudHidden&(1<<PD_HUD_BALLS))
         && (reloaded.settings.hudHidden&(1<<PD_HUD_REPEL)));
  ui.setting=DsCompanionUi::DarkMode;
  press(ui,RETRO_DEVICE_ID_JOYPAD_A);
  assert(ui.darkMode);
  reloaded.init(path);
  assert(reloaded.darkMode);
  // The lists this companion lays out itself, under a finger: the BAG's and the DEX's follow it, a press that slides off
  // its row opens nothing, and a tap opens the row it is on without the list moving away from it.
  {
    const auto bagWas=s.bag;s.bag.clear();
    for(int i=0;i<60;++i){auto item=bagWas.empty()?decltype(s.bag)::value_type{}:bagWas[0];item.id=1+i;item.count=1;item.pocket=0;s.bag.push_back(item);}
    const auto drag=[&](int x,int from,int to){
      ui.touch(x,from,true);for(int y=from;std::abs(y-to)>=10;y+=to>from?10:-10){ui.touch(x,y,true);draw();}
      ui.touch(x,to,true);ui.touch(x,to,false);draw();
    };
    ui.frame.tab=PD_TAB_BAG;ui.pocket=ui.scroll=0;ui.details=false;draw();draw();
    drag(200,170,50);
    assert(ui.bagAt.scroll==120 && ui.scroll==0 && !ui.details);
    ui.touch(200,100,true);ui.touch(200,100,false);draw();
    assert(ui.details && ui.scroll>0 && ui.bagAt.scroll==120);
    ui.details=false;draw();
    press(ui,RETRO_DEVICE_ID_JOYPAD_DOWN); // the D-pad takes over where the list stands
    draw();assert(ui.scroll*18>=ui.bagAt.scroll);
    drag(200,50,170);drag(200,50,170);assert(ui.bagAt.scroll==0);
    s.bag=bagWas;ui.scroll=0;ui.details=false;
    ui.frame.tab=PD_TAB_DEX;ui.dexRow=ui.dexEntry=0;draw();
    assert(ui.listArea.count>ui.listArea.visible);
    drag(250,170,50);
    assert(ui.listArea.first(ui.dexRow)==120/ui.listArea.row && ui.dexEntry==0);
    drag(250,50,170);assert(ui.listArea.first(ui.dexRow)==0 && ui.dexEntry==0);
    // A press that slides from one filter to another is neither's.
    const auto at=[&](int id){for(const auto& h:ui.targets())if(h.id==id)return h;assert(false);return ui.targets()[0];};
    const auto one=at(DS_HIT_DEX_FILTER+1),three=at(DS_HIT_DEX_FILTER+3);
    ui.touch(one.x+4,one.y+4,true);ui.touch(three.x+4,three.y+4,true);ui.touch(three.x+4,three.y+4,false);
    assert(ui.filter==0);
    // An open entry's INFO / EVOLVE / AREA / MOVES and B BACK take a tap.
    ui.dexEntry=387;draw();
    for(int section : {3,1,2,0}){
      const auto b=at(DS_HIT_DEX_SECTION+section);
      ui.touch(b.x+4,b.y+4,true);ui.touch(b.x+4,b.y+4,false);
      assert(int(ui.dexSection)==section);draw();
    }
    const auto b=at(DS_HIT_DEX_BACK);ui.touch(b.x+4,b.y+4,true);ui.touch(b.x+4,b.y+4,false);assert(ui.dexEntry==0);
    ui.dexRow=0;
  }
  ui.frame.tab=PD_TAB_DEX;
  draw();
  assert(!pd_dark_look && px[0]==0x1F202C);
  // The desktop cores draw the RETRO look: its dark list window (pd_style.c's RETRO[1].listFill).
  assert(std::count(px.begin(),px.end(),0x172238)>100);
  ui.frame.tab=PD_TAB_SETTINGS;
  press(ui,RETRO_DEVICE_ID_JOYPAD_A);
  reloaded.init(path);
  assert(!reloaded.darkMode);
  ui.set_game(DsGame::Platinum);
  open_row(ui,DsCompanionUi::AutoRun); // on the QUALITY OF LIFE page: B goes back to the row that opens it
  reloaded.init(path);
  assert(ui.autoRun && reloaded.autoRun);
  press(ui,RETRO_DEVICE_ID_JOYPAD_B);
  assert(ui.subPage==DsCompanionUi::SubNone && ui.setting==DsCompanionUi::QolPage);
  ui.setting=DsCompanionUi::TabBar;
  press(ui,RETRO_DEVICE_ID_JOYPAD_A);
  assert(ui.frame.overlay==PD_OVERLAY_TAB_BAR && pd_ui_tab_menu_count(&ui.frame)==9);
 // five base tabs, NUZLOCKE, ACHIEVEMENTS and HUNT
  press(ui,RETRO_DEVICE_ID_JOYPAD_DOWN);
  press(ui,RETRO_DEVICE_ID_JOYPAD_DOWN);
  press(ui,RETRO_DEVICE_ID_JOYPAD_A);
  assert(!(ui.settings.tabBar & (1<<PD_TAB_MAP)));
  draw();ppm((std::string(argv[2])+"/shared-tab-bar.ppm").c_str(),px);
  press(ui,RETRO_DEVICE_ID_JOYPAD_B);
  press(ui,RETRO_DEVICE_ID_JOYPAD_DOWN);
  press(ui,RETRO_DEVICE_ID_JOYPAD_A);
  assert(ui.frame.overlay==PD_OVERLAY_MORE && pd_ui_tab_menu_count(&ui.frame)==4); // MAP, BOXES, HUNT plus the tab the 5-wide bar keeps there
  draw();ppm((std::string(argv[2])+"/shared-more.ppm").c_str(),px);
  press(ui,RETRO_DEVICE_ID_JOYPAD_A);
  assert(ui.frame.tab==PD_TAB_MAP);
  // Hidden cards occupy the More position when using the shoulder buttons.
  press(ui,RETRO_DEVICE_ID_JOYPAD_R);
  assert(ui.frame.tab==PD_TAB_SETTINGS && ui.frame.overlay==PD_OVERLAY_NONE);
  press(ui,RETRO_DEVICE_ID_JOYPAD_L);
  assert(ui.frame.overlay==PD_OVERLAY_MORE);
  press(ui,RETRO_DEVICE_ID_JOYPAD_L);
  assert(ui.frame.tab==PD_TAB_GUIDE && ui.frame.overlay==PD_OVERLAY_NONE);
  press(ui,RETRO_DEVICE_ID_JOYPAD_R);
  assert(ui.frame.overlay==PD_OVERLAY_MORE);
  press(ui,RETRO_DEVICE_ID_JOYPAD_A);
  assert(ui.frame.tab==PD_TAB_MAP && ui.frame.moreOpened);
  reloaded.init(path);
  assert(!(reloaded.settings.tabBar & (1<<PD_TAB_MAP)) && (reloaded.frame.availableTabs & (1<<PD_TAB_MAP)));
  pd_snapshot field{};
  field.valid=true;
  const hud_state active{250,250,false,-1,-1};
  pd_settings hudOptions{};
  pd_settings_defaults(&hudOptions);
  hud_hits hits{};
  hud_ds_draw(&c,&field,&active,&hudOptions,nullptr,nullptr,
              [](pd_canvas*,int id,int,int){assert(id==79);return true;},79,true,c.w,&hits,nullptr);
  assert(hud_first(&hits)==HUD_REPEL);
  hud_ds_minimap(&c,&hudOptions,"Route 201",[](pd_canvas*,int,int,int,int){},&hits);
  assert(hud_step(&hits,HUD_REPEL,0,-1)==HUD_MAP);
  field.partyCount=1;
  field.party[0].species=25;
  field.party[0].level=15;
  field.party[0].hp=field.party[0].maxHp=20;
  std::vector<uint32_t> hudPixels(256*192);
  pd_canvas hudCanvas;pd_canvas_init(&hudCanvas,256,192,hudPixels.data());
  field.bagOk=true;
  field.bag[PD_POCKET_BALLS].count=1;
  field.bag[PD_POCKET_BALLS].items[0]={4,12};
  int partyWidth[2],partyHeight[2];
  for(int i=0;i<2;++i){
    hud_state scale=active;
    scale.mini=i==0;
    scale.pc=true;scale.wild=3;
    hudOptions.hudSize=scale.mini?PD_HUD_NORMAL:PD_HUD_LARGE;
    hud_ds_draw(&hudCanvas,&field,&scale,&hudOptions,nullptr,
                [](pd_canvas* dest,void*,const pd_mon*,int x,int y,bool){pd_fill(dest,x+6,y+6,20,20,0xF4CF54);},
                [](pd_canvas* dest,int,int x,int y){pd_fill(dest,x+8,y+3,8,16,0x80CF72);return true;},
                79,false,hudCanvas.w,&hits,nullptr);
    assert(hud_first(&hits)==HUD_SLOT);
    for(int target : {HUD_BALLS,HUD_PC,HUD_BAG,HUD_WILD,HUD_COMPANION})
      assert(std::any_of(hits.at,hits.at+hits.n,[&](const auto& hit){return hit.id==target;}));
    const auto findTarget = [&](int id) {
      return std::find_if(hits.at,hits.at+hits.n,[=](const auto& hit){return hit.id==id;});
    };
    assert(findTarget(HUD_PC)->x<findTarget(HUD_BAG)->x);
    assert(findTarget(HUD_BAG)->x<findTarget(HUD_WILD)->x);
    partyWidth[i]=hits.at[0].w;
    partyHeight[i]=hits.at[0].h;
    hud_ds_minimap(&hudCanvas,&hudOptions,"Route 201",[](pd_canvas* dest,int x,int y,int w,int h){
      assert(w==72 || w==104);
      assert(h==(w==72?40:64));
      pd_fill(dest,x,y,w,h,0x5D9375);
    },&hits);
    assert(hits.at[hits.n-1].id==HUD_MAP && hits.at[hits.n-1].w==(scale.mini?76:112));
    ppm((std::string(argv[2])+(scale.mini?"/hud-mini.ppm":"/hud-large.ppm")).c_str(),hudPixels,hudCanvas.w,hudCanvas.h);
  }
  assert(partyWidth[0]<partyWidth[1] && partyHeight[0]<partyHeight[1]);
  field.partyCount=0;field.bagOk=false;
  const hud_state noRepel{0,0,false,-1,-1};
  hud_ds_draw(&c,&field,&noRepel,&hudOptions,nullptr,nullptr,nullptr,79,true,c.w,&hits,nullptr);
  assert(hud_first(&hits)==HUD_BAG);
  ui.frame.tab=PD_TAB_BAG;
  s.bag.clear();
  draw();
  ppm((std::string(argv[2])+"/bag-empty.ppm").c_str(),px);
  // Hostile/old preference values never index a label/button array out of bounds.
  ui.save();
  {std::ofstream file(ui.path,std::ios::app);file<<"ds_layout=999\nds_companionbtn=-1\nds_penspeed=oops\n";}
  reloaded.init(path);assert(reloaded.layout==0 && reloaded.companion_id()==RETRO_DEVICE_ID_JOYPAD_L2);
  reloaded.init("/missing/pdds-parent");assert(!reloaded.save() && !reloaded.error.empty());
  // The aarch64 core's SCREEN rows: ASPECT (EXPAND on a first start) and no ZOOM / AUTO ZOOM IN, since DSperate draws
  // nothing past the DS's screens for a step out to show. The pick-list still turns EXPAND off and back on.
  {
    const std::string armPath=temp_dir("pdds-aarch64");
    DsCompanionUi handheld;handheld.hasExpand=true;handheld.expandZoom=false;handheld.init(armPath);
    assert(handheld.settings.aspect==PD_ASPECT_EXPAND);
    assert(listed(handheld,DsCompanionUi::Aspect));
    assert(!listed(handheld,DsCompanionUi::Zoom) && !listed(handheld,DsCompanionUi::AutoZoom));
    handheld.frame.tab=PD_TAB_SETTINGS;handheld.setting=DsCompanionUi::Aspect;
    press(handheld,RETRO_DEVICE_ID_JOYPAD_A);assert(handheld.picker==DsCompanionUi::Aspect);
    press(handheld,RETRO_DEVICE_ID_JOYPAD_UP);
    press(handheld,RETRO_DEVICE_ID_JOYPAD_A);
    assert(handheld.settings.aspect==PD_ASPECT_ORIGINAL && !listed(handheld,DsCompanionUi::Zoom));
    press(handheld,RETRO_DEVICE_ID_JOYPAD_A);
    press(handheld,RETRO_DEVICE_ID_JOYPAD_DOWN);
    press(handheld,RETRO_DEVICE_ID_JOYPAD_A);
    assert(handheld.settings.aspect==PD_ASPECT_EXPAND);
    handheld.draw(&c,s,true,{},{});
    ppm((std::string(argv[2])+"/settings-aarch64.ppm").c_str(),px);
    std::filesystem::remove_all(armPath);
  }
  // The desktop core's rows are the same, plus ZOOM and AUTO ZOOM IN while EXPAND is on, ORIGINAL taking them away again.
  {
    const std::string widePath=temp_dir("pdds-wide");
    DsCompanionUi desktop;desktop.hasExpand=true;desktop.init(widePath);
    assert(desktop.settings.aspect==PD_ASPECT_EXPAND);
    assert(listed(desktop,DsCompanionUi::Aspect) && listed(desktop,DsCompanionUi::Zoom) &&
           listed(desktop,DsCompanionUi::AutoZoom));
    desktop.frame.tab=PD_TAB_SETTINGS;desktop.setting=DsCompanionUi::Aspect;
    press(desktop,RETRO_DEVICE_ID_JOYPAD_A);assert(desktop.picker==DsCompanionUi::Aspect);
    press(desktop,RETRO_DEVICE_ID_JOYPAD_UP);
    press(desktop,RETRO_DEVICE_ID_JOYPAD_A);
    assert(desktop.settings.aspect==PD_ASPECT_ORIGINAL && !listed(desktop,DsCompanionUi::Zoom));
    press(desktop,RETRO_DEVICE_ID_JOYPAD_A);
    press(desktop,RETRO_DEVICE_ID_JOYPAD_DOWN);
    press(desktop,RETRO_DEVICE_ID_JOYPAD_A);
    assert(desktop.settings.aspect==PD_ASPECT_EXPAND && listed(desktop,DsCompanionUi::Zoom));
    desktop.draw(&c,s,true,{},{});
    ppm((std::string(argv[2])+"/settings-wide.ppm").c_str(),px);
    std::filesystem::remove_all(widePath);
  }
  // A host without the strip / perf / fast-forward audio capability keeps those rows as N/A: A does nothing.
  ui.frame.tab=PD_TAB_SETTINGS;
  ui.setting=DsCompanionUi::Ff;press(ui,RETRO_DEVICE_ID_JOYPAD_A);assert(!ui.ff);
  ui.setting=DsCompanionUi::StatusBar;press(ui,RETRO_DEVICE_ID_JOYPAD_A);assert(ui.settings.statusBar);
  ui.setting=DsCompanionUi::Fps;press(ui,RETRO_DEVICE_ID_JOYPAD_A);assert(!ui.settings.showPerf);
  ui.setting=DsCompanionUi::FfAudio;press(ui,RETRO_DEVICE_ID_JOYPAD_A);assert(!ui.settings.ffAudio);
  // ACHIEVEMENT POPUPS / PROGRESS POPUPS on a frontend without the host's client: both stay N/A, A does nothing.
  struct NoRa { static bool run(DsRaPopups&,bool){assert(false);return false;} };
  ui.hasRaPopups=false;ui.raPopupsFn=NoRa::run;
  ui.setting=DsCompanionUi::AchievementPopups;press(ui,RETRO_DEVICE_ID_JOYPAD_A);
  ui.setting=DsCompanionUi::ProgressPopups;press(ui,RETRO_DEVICE_ID_JOYPAD_A);
  // The melonDS desktop core's own rows: WILD, AUTO REFILL, EXP SHARE, DS CPU BOOST and the BATTLE tab's settings. Its
  // no-battle-strip host leaves AUTO BATTLES / BATTLE STRIP out; BATTLE INFO off hides only HINTS and VIEW.
  {
    const std::string melonPath=temp_dir("pdds-melonds");
    DsCompanionUi melon;
    melon.hasExpand=true;melon.hasCpuBoost=true;melon.hasAutoRefill=true;melon.hasExpShare=true;
    melon.hasBattleStrip=false;melon.hasAutoBattles=false;
    melon.hasStatusBar=melon.hasPerf=melon.hasFfAudio=true;
    melon.hasPenSpeed=melon.hasOneTap=false; // the Windows host: the mouse is the stylus, the battle tab has no controls
    melon.hasFlightArea=melon.hasShinyAlert=true; // both desktop DS cores now read the save / the wild foe
    melon.hasHmFree=melon.hasLevelCap=true;       // the app's engine: NO HMS NEEDED's hooks and LEVEL CAP's patch
    melon.hasTradeEvo=true;                       // ... and its trade evolution helper
    melon.hasCheats=true;                         // ... and a cheat file with Action Replay DS codes
    melon.hasRaPopups=true;melon.raPopupsFn=raHostWrite; // the Windows host's RetroAchievements switches
    melon.init(melonPath);melon.set_game(DsGame::Platinum);
    struct Ff { static bool run(bool& on,bool write){if(!write)on=true;return true;} };
    melon.ffFn=Ff::run;
    for(const auto row:{DsCompanionUi::Wild,DsCompanionUi::AutoRefill,DsCompanionUi::ExpShare,DsCompanionUi::CpuBoost,
                        DsCompanionUi::BattleInfo,DsCompanionUi::BattleHints,DsCompanionUi::BattleView,DsCompanionUi::OneTap,
                        DsCompanionUi::BattleStyle,DsCompanionUi::StatusBar,DsCompanionUi::Fps,DsCompanionUi::FfAudio,
                        DsCompanionUi::FlightArea,DsCompanionUi::ShinyAlert,
                        DsCompanionUi::AchievementPopups,DsCompanionUi::ProgressPopups})
      assert(listed(melon,row));
    // FLIGHT AREA's ANYWHERE and SHINY ALERT's per-battle count: the count resets with the shiny, not with each battle.
    melon.frame.tab=PD_TAB_SETTINGS;
    open_row(melon,DsCompanionUi::FlightArea);assert(melon.flightAnywhere);
    open_row(melon,DsCompanionUi::ShinyAlert);
    assert(melon.settings.shinyAlert && melon.shinyCount==0);
    assert(!melon.shiny_wild(false) && melon.shinyCount==1); // a wild battle, no shiny
    assert(!melon.shiny_wild(false) && melon.shinyCount==2);
    assert(melon.shiny_wild(true) && melon.shinyCount==0);  // the shiny: back to 0, and the host is told to stop FF
    assert(!melon.shiny_wild(false) && melon.shinyCount==1);
    // NO HMS NEEDED and LEVEL CAP: switches on the melonDS core, LEVEL CAP showing the cap the host read, as the app's
    // row does ("LV 14"); a host without the engine (DSperate) keeps both N/A, and A there changes nothing.
    assert(!melon.row_muted(DsCompanionUi::NoHms) && !melon.row_muted(DsCompanionUi::LevelCap));
    open_row(melon,DsCompanionUi::NoHms);
    assert(melon.settings.noHms && melon.row_value(DsCompanionUi::NoHms)=="ON");
    open_row(melon,DsCompanionUi::LevelCap);
    assert(melon.settings.levelCap && melon.row_value(DsCompanionUi::LevelCap)=="ON");
    melon.levelCapNow=14;assert(melon.row_value(DsCompanionUi::LevelCap)=="LV 14");
    melon.levelCapNow=0;
    // TRADE EVOS: the row switches; EVOLVE shows on the summary only for a Pokémon the host's CHECK says evolves, and
    // START (or a tap) hands that slot to the host.
    open_row(melon,DsCompanionUi::TradeEvos);
    assert(melon.settings.tradeEvos && melon.row_value(DsCompanionUi::TradeEvos)=="ON");
    melon.frame.tab=PD_TAB_PARTY;melon.summary=true;melon.selected=0;melon.page=0;
    melon.draw(&c,s,true,{},{});
    assert(!melon.can_evolve());
    press(melon,RETRO_DEVICE_ID_JOYPAD_START);assert(melon.evolveRequest==-1);
    melon.evolveTo[0]=208;melon.draw(&c,s,true,{},{});
    assert(melon.can_evolve());
    ppm((std::string(argv[2])+"/summary-evolve.ppm").c_str(),px);
    press(melon,RETRO_DEVICE_ID_JOYPAD_START);assert(melon.evolveRequest==0);
    melon.evolveRequest=-1;melon.evolveTo[0]=0;melon.summary=false;melon.frame.tab=PD_TAB_SETTINGS;
    // CHEATS: live once the host has read codes for the game.
    assert(!melon.row_muted(DsCompanionUi::Cheats) && melon.row_value(DsCompanionUi::Cheats)=="OFF");
    open_row(melon,DsCompanionUi::Cheats);
    assert(melon.settings.cheats && melon.row_value(DsCompanionUi::Cheats)=="ON");
    // SHINY ODDS: the app's pick-list (NORMAL, 1 IN 4096 ... 1 IN 1) where the host can roll the foes.
    assert(melon.row_muted(DsCompanionUi::ShinyOdds) && melon.row_value(DsCompanionUi::ShinyOdds)=="N/A");
    melon.hasShinyOdds=true;
    assert(melon.row_value(DsCompanionUi::ShinyOdds)=="NORMAL");
    open_row(melon,DsCompanionUi::ShinyOdds);assert(melon.picker==DsCompanionUi::ShinyOdds);
    for(int i=0;i<3;i++)press(melon,RETRO_DEVICE_ID_JOYPAD_DOWN);
    press(melon,RETRO_DEVICE_ID_JOYPAD_A);
    assert(melon.shinyOdds==3 && melon.row_value(DsCompanionUi::ShinyOdds)=="1 IN 512");
    { DsCompanionUi low; low.hasShinyOdds=true; low.shinyOdds=PD_SHINY_ODDS_CHOICES-1;
      assert(low.row_value(DsCompanionUi::ShinyOdds)=="1 IN 1" && pd_shiny_odds[PD_SHINY_ODDS_CHOICES-1]==1); }
    // GAME CLOCK per game; SEASON only in Black / White and their sequels (an instance of its own: switching games
    // resets SHINY ALERT's count, which the checks below follow).
    {
      const std::string clockPath=temp_dir("pdds-clock");
      DsCompanionUi clk;clk.hasGameClock=false;clk.init(clockPath);clk.set_game(DsGame::Platinum);
      assert(clk.row_value(DsCompanionUi::GameClock)=="N/A");
      clk.hasGameClock=true;clk.set_game(DsGame::Platinum);
      assert(!listed(clk,DsCompanionUi::Season) && clk.row_value(DsCompanionUi::GameClock)=="REAL");
      clk.frame.tab=PD_TAB_SETTINGS;
      open_row(clk,DsCompanionUi::GameClock);assert(clk.picker==DsCompanionUi::GameClock);
      for(int i=0;i<3;i++)press(clk,RETRO_DEVICE_ID_JOYPAD_DOWN);
      press(clk,RETRO_DEVICE_ID_JOYPAD_A);
      assert(clk.game_clock()==3 && clk.row_value(DsCompanionUi::GameClock)=="NIGHT");
      clk.set_game(DsGame::Black);
      assert(listed(clk,DsCompanionUi::Season) && clk.row_value(DsCompanionUi::GameClock)=="REAL"); // Black's own
      open_row(clk,DsCompanionUi::Season);
      for(int i=0;i<4;i++)press(clk,RETRO_DEVICE_ID_JOYPAD_DOWN);
      press(clk,RETRO_DEVICE_ID_JOYPAD_A);
      assert(clk.game_season()==4 && clk.row_value(DsCompanionUi::Season)=="WINTER");
      clk.set_game(DsGame::Platinum);
      assert(clk.game_clock()==3 && !listed(clk,DsCompanionUi::Season));
      DsCompanionUi again;again.hasGameClock=true;again.init(clockPath);
      assert(again.clockFor[int(DsGame::Platinum)]==3 && again.seasonFor[int(DsGame::Black)]==4); // kept in the file
    }
    {
      DsCompanionUi dsp;dsp.init(temp_dir("pdds-dsperate-qol"));dsp.set_game(DsGame::Platinum);
      assert(dsp.row_muted(DsCompanionUi::NoHms) && dsp.row_muted(DsCompanionUi::LevelCap) &&
             dsp.row_muted(DsCompanionUi::TradeEvos) && dsp.row_muted(DsCompanionUi::Cheats));
      assert(dsp.row_value(DsCompanionUi::NoHms)=="N/A" && dsp.row_value(DsCompanionUi::LevelCap)=="N/A");
      dsp.frame.tab=PD_TAB_SETTINGS;
      open_row(dsp,DsCompanionUi::NoHms);assert(!dsp.settings.noHms);
      open_row(dsp,DsCompanionUi::LevelCap);assert(!dsp.settings.levelCap);
    }
    assert(!listed(melon,DsCompanionUi::Battles) && !listed(melon,DsCompanionUi::BattleStrip));
    melon.frame.tab=PD_TAB_SETTINGS;
    open_row(melon,DsCompanionUi::Wild);assert(melon.settings.wildOff);
    open_row(melon,DsCompanionUi::AutoRefill);assert(melon.settings.autoRefill);
    open_row(melon,DsCompanionUi::ExpShare);assert(melon.picker==DsCompanionUi::ExpShare);
    press(melon,RETRO_DEVICE_ID_JOYPAD_DOWN);press(melon,RETRO_DEVICE_ID_JOYPAD_DOWN);press(melon,RETRO_DEVICE_ID_JOYPAD_A);
    assert(melon.expShare==2);
    open_row(melon,DsCompanionUi::CpuBoost);assert(melon.cpuBoost);
    open_row(melon,DsCompanionUi::BattleInfo);
    assert(melon.settings.noBattleInfo && !listed(melon,DsCompanionUi::BattleHints) && !listed(melon,DsCompanionUi::BattleView));
    press(melon,RETRO_DEVICE_ID_JOYPAD_A);assert(!melon.settings.noBattleInfo && listed(melon,DsCompanionUi::BattleHints));
    open_row(melon,DsCompanionUi::BattleHints);assert(melon.settings.hideHints);
    open_row(melon,DsCompanionUi::BattleView);assert(melon.settings.battleView==1);
    open_row(melon,DsCompanionUi::OneTap);assert(!melon.settings.oneTapMoves);
    open_row(melon,DsCompanionUi::PenSpeed);
    assert(melon.picker<0 && melon.pen_step()==3);
    open_row(melon,DsCompanionUi::BattleStyle);assert(melon.settings.battleGen5);
    open_row(melon,DsCompanionUi::Ff);assert(melon.ff);
    melon.draw(&c,s,true,{},{});
    ppm((std::string(argv[2])+"/settings-melonds-ff.ppm").c_str(),px);
    open_row(melon,DsCompanionUi::StatusBar);assert(!melon.settings.statusBar);
    melon.draw(&c,s,true,{},{});
    ppm((std::string(argv[2])+"/settings-melonds-status.ppm").c_str(),px);
    open_row(melon,DsCompanionUi::Fps);assert(melon.settings.showPerf);
    melon.draw(&c,s,true,{},{});
    ppm((std::string(argv[2])+"/settings-melonds-perf.ppm").c_str(),px);
    open_row(melon,DsCompanionUi::FfAudio);assert(melon.settings.ffAudio);
    // ACHIEVEMENT POPUPS and PROGRESS POPUPS write the host's switches, which are not DS settings: RESET leaves them.
    open_row(melon,DsCompanionUi::AchievementPopups);
    assert(!raHostPopups && raHostWrites==1 && !melon.raPopups.popups);
    open_row(melon,DsCompanionUi::ProgressPopups);
    assert(!raHostProgress && raHostWrites==2 && !melon.raPopups.progress);
    melon.draw(&c,s,true,{},{});
    ppm((std::string(argv[2])+"/settings-melonds.ppm").c_str(),px);
    go_to_row(melon,DsCompanionUi::Wild);melon.draw(&c,s,true,{},{});
    ppm((std::string(argv[2])+"/settings-melonds-top.ppm").c_str(),px);
    go_to_row(melon,DsCompanionUi::CpuBoost);melon.draw(&c,s,true,{},{});
    ppm((std::string(argv[2])+"/settings-melonds-screen.ppm").c_str(),px);
    pd_achievements achievements{};achievements.available=true;melon.achievements=&achievements;
    auto home=s;home.party.resize(1);
    melon.frame.tab=PD_TAB_HOME;melon.draw(&c,home,true,{},{});
    ppm((std::string(argv[2])+"/home-melonds.ppm").c_str(),px);
    melon.darkMode=true;melon.draw(&c,home,true,{},{});
    ppm((std::string(argv[2])+"/home-melonds-dark.ppm").c_str(),px);
    melon.darkMode=false;
    // ACHIEVEMENTS: titles and descriptions at the font's own size (no smoothed 3/4 line), sections cut with "...".
    achievements.signed_in=achievements.game_loaded=achievements.has_set=1;
    achievements.total=4;achievements.unlocked=1;achievements.points_unlocked=5;
    for(int i=0;i<4;i++){
      snprintf(achievements.rows[i].section,sizeof achievements.rows[i].section,"%s",i<2?"FIRST SET":"SECOND SET");
      snprintf(achievements.rows[i].title,sizeof achievements.rows[i].title,"TRIAL %d: WALKING THE %s",i+1,i%2?"ROAD":"WOODS");
      snprintf(achievements.rows[i].description,sizeof achievements.rows[i].description,
               "Finish trial %d without a single loss and tell the keeper at the gate.",i+1);
      achievements.rows[i].points=5;achievements.rows[i].unlocked=i==0;
    }
    achievements.count=4;
    melon.frame.tab=PD_TAB_ACHIEVEMENTS;melon.draw(&c,s,true,{},{});
    ppm((std::string(argv[2])+"/achievements-melonds.ppm").c_str(),px);
    melon.frame.tab=PD_TAB_SETTINGS;
    DsCompanionUi reread;
    reread.hasExpand=reread.hasCpuBoost=reread.hasAutoRefill=reread.hasExpShare=true;
    reread.hasBattleStrip=reread.hasAutoBattles=false;
    reread.hasStatusBar=reread.hasPerf=reread.hasFfAudio=true;
    reread.hasFlightArea=reread.hasShinyAlert=true;reread.hasHmFree=reread.hasLevelCap=reread.hasTradeEvo=reread.hasCheats=reread.hasShinyOdds=true;reread.init(melonPath);
    assert(reread.settings.noHms && reread.settings.levelCap && reread.settings.tradeEvos &&
           reread.settings.cheats && reread.shinyOdds==3); // kept in the DS settings file
    assert(reread.flightAnywhere && reread.settings.shinyAlert && reread.shinyCount==1);
    assert(reread.shinyGame==int(DsGame::Platinum));
    melon.set_game(DsGame::Johto);assert(melon.shinyCount==0); // another game's hunt starts at 0
    melon.set_game(DsGame::Platinum);
    assert(reread.settings.wildOff && reread.settings.autoRefill && reread.expShare==2 && reread.cpuBoost);
    assert(reread.settings.noBattleInfo==false && reread.settings.hideHints && reread.settings.battleView==1 &&
           !reread.settings.oneTapMoves && reread.settings.battleGen5);
    assert(!reread.settings.statusBar && reread.settings.showPerf && reread.settings.ffAudio);
    // RESET SETTINGS clears the DS rows too, not just the shared settings / layout values.
    melon.shaderFilter=3;melon.shaderGrid=2;melon.gbaColors=melon.unlitScreen=true;melon.companionShaders=false;
    melon.lookAround=false;melon.companionView=1;melon.dsResolution=5;melon.flightAnywhere=true;melon.shinyCount=9;
    open_row(melon,DsCompanionUi::Reset);
    press(melon,RETRO_DEVICE_ID_JOYPAD_DOWN);press(melon,RETRO_DEVICE_ID_JOYPAD_A);
    assert(melon.shaderFilter==0 && melon.shaderGrid==1 && !melon.gbaColors && !melon.unlitScreen &&
           melon.companionShaders && melon.lookAround && melon.companionView==0 && melon.dsResolution==0 &&
           !melon.flightAnywhere && melon.shinyCount==0);
    assert(!raHostPopups && !raHostProgress && raHostWrites==2); // the host's switches are not RESET's to change
    // The desktop pass: the app's FF / SOUND / SCREENS / LOOK / COMPANION rows are offered (not N/A), and the three
    // page openers show their own page; the ROM-patch and app-only rows stay N/A.
    for(const auto row:{DsCompanionUi::SpeedOptions,DsCompanionUi::DisplayOptions,DsCompanionUi::Tweaks,
                        DsCompanionUi::AudioEffects,DsCompanionUi::ClickSound,DsCompanionUi::PokemonPictures,
                        DsCompanionUi::BattleFocus,DsCompanionUi::ItemPopups,DsCompanionUi::LightCompanion,
                        DsCompanionUi::Overlay,DsCompanionUi::FontType,DsCompanionUi::CompanionLook,
                        DsCompanionUi::SwapScreens,DsCompanionUi::SingleScreen,
                        DsCompanionUi::DsTouchScreen,DsCompanionUi::LastBall,DsCompanionUi::FoeIvs,
                        DsCompanionUi::BossRetry,DsCompanionUi::LowHpBeep})assert(!melon.row_muted(row));
    assert(melon.row_value(DsCompanionUi::BossRetry)=="OFF");
    assert(melon.row_value(DsCompanionUi::LowHpBeep)=="ON");
    assert(melon.row_value(DsCompanionUi::JumpBattle)=="ON");
    assert(melon.row_value(DsCompanionUi::TabAnimations)=="N/A");
    go_to_row(melon,DsCompanionUi::LastBall);melon.draw(&c,s,true,{},{});
    ppm((std::string(argv[2])+"/settings-companion.ppm").c_str(),px);
    go_to_row(melon,DsCompanionUi::BattleButtons);melon.draw(&c,s,true,{},{});
    ppm((std::string(argv[2])+"/settings-screens.ppm").c_str(),px);
    for(const auto row:{DsCompanionUi::HideBattleMenu,DsCompanionUi::ChallengeIcons,
                        DsCompanionUi::TouchControls})assert(melon.row_muted(row));
    // The melonDS host runs the engine's NO HMS NEEDED and LEVEL CAP (set above): live rows there.
    assert(!melon.row_muted(DsCompanionUi::NoHms) && !melon.row_muted(DsCompanionUi::LevelCap) &&
           !melon.row_muted(DsCompanionUi::TradeEvos));
    melon.frame.tab=PD_TAB_SETTINGS;melon.setting=DsCompanionUi::SpeedOptions;
    press(melon,RETRO_DEVICE_ID_JOYPAD_A);assert(melon.subPage==DsCompanionUi::SubSpeed);
    // SCENE SPEEDS: N/A until the host paces them, then each a pick-list (SAME first).
    assert(melon.row_value(DsCompanionUi::SceneBattle)=="N/A");
    melon.hasSceneSpeeds=true;
    melon.draw(&c,s,true,{},{});ppm((std::string(argv[2])+"/settings-speed-options.ppm").c_str(),px);
    assert(melon.row_value(DsCompanionUi::SceneText)=="SAME");
    melon.subRow=3;press(melon,RETRO_DEVICE_ID_JOYPAD_A); // SPEED OPTIONS: FF SPEED, GAME SPEED, BATTLE, TEXT ...
    assert(melon.picker==DsCompanionUi::SceneText);
    for(int i=0;i<3;i++)press(melon,RETRO_DEVICE_ID_JOYPAD_DOWN);
    press(melon,RETRO_DEVICE_ID_JOYPAD_A);
    assert(melon.settings.sceneSpeed[PD_SCENE_TEXT]==3 && melon.row_value(DsCompanionUi::SceneText)=="2x");
    melon.settings.sceneSpeed[PD_SCENE_TEXT]=0;melon.hasSceneSpeeds=false;
    press(melon,RETRO_DEVICE_ID_JOYPAD_B);assert(melon.subPage==DsCompanionUi::SubNone);
    open_row(melon,DsCompanionUi::DisplayOptions);
    assert(melon.subPage==DsCompanionUi::SubDisplay);
    melon.draw(&c,s,true,{},{});ppm((std::string(argv[2])+"/settings-display-options.ppm").c_str(),px);
    press(melon,RETRO_DEVICE_ID_JOYPAD_B);
    open_row(melon,DsCompanionUi::Tweaks);
    assert(melon.subPage==DsCompanionUi::SubTweaks);
    melon.draw(&c,s,true,{},{});ppm((std::string(argv[2])+"/settings-tweaks.ppm").c_str(),px);
    press(melon,RETRO_DEVICE_ID_JOYPAD_B);
    open_row(melon,DsCompanionUi::Overlay);
    press(melon,RETRO_DEVICE_ID_JOYPAD_DOWN);press(melon,RETRO_DEVICE_ID_JOYPAD_A);assert(melon.settings.overlay==1);
    open_row(melon,DsCompanionUi::FontType);
    press(melon,RETRO_DEVICE_ID_JOYPAD_DOWN);press(melon,RETRO_DEVICE_ID_JOYPAD_A);assert(melon.settings.fontPixel); // FONT TYPE: PIXEL SMALL, then PIXEL
    if(!std::getenv("PD_KEEP_SHOTS"))std::filesystem::remove_all(melonPath);
  }
  // SHINY HUNT: the shared tab over this game's hunts file (pokedaisy-ds/hunts-platinum), its names the DS game's own
  // (National Dex ids: PIPLUP is 393, a Gen 3 id past 251 would name another), the count kept by hunt_tick.
  {
    ds_hunt_hooks(DsGame::Platinum,nullptr);
    char name[48];
    assert(!std::strcmp(pd_species_name(nullptr,393,name,sizeof name),"PIPLUP"));
    const std::string file=path+"/pokedaisy-ds/hunts-platinum";
    {std::ofstream h(file);h<<"v1\nhunt\t1\tENCOUNTERS\t393\t\t77\t0\t600000\tACTIVE\t0\t1\n";}
    ui.set_game(DsGame::Johto);(void)ui.hunt_going(); // another game's hunts, then this one's read again from its file
    ui.set_game(DsGame::Platinum);
    assert(ui.hunt_available() && ui.hunt_going());
    const pd_hunt* h=pd_hunt_active();
    assert(h && h->count==77 && h->target==393);
    ui.frame.overlay=PD_OVERLAY_NONE;ui.frame.tab=PD_TAB_HUNT;draw();
    if(std::getenv("PD_KEEP_SHOTS"))ppm((std::string(argv[2])+"/hunt.ppm").c_str(),px);
    // Out of battle a second's sample moves its time only; the file is written back with the count kept.
    pd_snapshot none{};
    ui.hunt_tick(s,none,1000);ui.hunt_tick(s,none,3000);
    std::ifstream back(file);std::string text{std::istreambuf_iterator<char>(back),{}};
    assert(text.find("ENCOUNTERS\t393\t")!=std::string::npos && text.find("\t77\t")!=std::string::npos);
    ds_hunt_hooks(DsGame::Unsupported,nullptr);
    ui.frame.tab=PD_TAB_PARTY;
  }
  // SETTINGS FOR (per-game settings): first in GAME once the cart is known; THIS GAME lists only the rows a game can keep
  // its own value of, a change there goes to the game's own file, another cart keeps every game's, RESET THIS GAME
  // puts it back.
  {
    const std::string gamePath=temp_dir("pdds-pergame");
    DsCompanionUi first;first.gameId="aaaa";first.init(gamePath);
    assert(!first.gamePath.empty() && first.order.front()==DsCompanionUi::SettingsFor && !first.thisGame);
    assert(!listed(first,DsCompanionUi::ResetGame) && listed(first,DsCompanionUi::Volume));
    first.layout=1;assert(first.save());
    first.frame.tab=PD_TAB_SETTINGS;first.setting=DsCompanionUi::SettingsFor;
    press(first,RETRO_DEVICE_ID_JOYPAD_A);
    assert(first.thisGame && listed(first,DsCompanionUi::Layout) && listed(first,DsCompanionUi::Wild));
    assert(!listed(first,DsCompanionUi::Volume) && !listed(first,DsCompanionUi::GameTitle));
    first.layout=3;first.settings.instantText=true;assert(first.save());
    assert(first.gameKeys.find(" ds_layout ")!=std::string::npos && first.gameKeys.find(" instanttext ")!=std::string::npos);
    assert(listed(first,DsCompanionUi::ResetGame));
    go_to_row(first,DsCompanionUi::Wild);first.draw(&c,s,true,{},{});
    ppm((std::string(argv[2])+"/settings-this-game.ppm").c_str(),px);
    DsCompanionUi again;again.gameId="aaaa";again.init(gamePath);
    assert(again.thisGame && again.layout==3 && again.settings.instantText);
    DsCompanionUi other;other.gameId="bbbb";other.init(gamePath);
    assert(!other.thisGame && other.layout==1 && !other.settings.instantText);
    again.frame.tab=PD_TAB_SETTINGS;again.setting=DsCompanionUi::ResetGame;
    press(again,RETRO_DEVICE_ID_JOYPAD_A);
    assert(again.layout==1 && !again.settings.instantText && again.gameKeys.empty() && again.thisGame);
    std::filesystem::remove_all(gamePath);
  }
  // DS 60 FPS and BATTLE ZOOM: the melonDS host's, kept per game like DS RESOLUTION; N/A on a host without them, and
  // BATTLE ZOOM on a game whose battles aren't Gen 5's 3D.
  {
    const std::string dir=temp_dir("pdds-smooth");
    DsCompanionUi plain;plain.init(dir);
    assert(plain.row_value(DsCompanionUi::DsSmooth)=="N/A" && plain.row_value(DsCompanionUi::BattleZoom)=="N/A");
    plain.frame.tab=PD_TAB_SETTINGS;plain.setting=DsCompanionUi::DsSmooth;press(plain,RETRO_DEVICE_ID_JOYPAD_A);
    assert(!plain.dsSmooth && plain.error.find("melonDS")!=std::string::npos); // it says why
    DsCompanionUi host;host.gameId="aaaa";host.hasSmooth=host.hasBattleZoom=true;host.init(dir);
    assert(host.hasSmooth && host.hasBattleZoom); // kept across init
    host.frame.tab=PD_TAB_SETTINGS;
    assert(host.row_value(DsCompanionUi::DsSmooth)=="OFF");
    host.setting=DsCompanionUi::DsSmooth;press(host,RETRO_DEVICE_ID_JOYPAD_A);
    assert(host.dsSmooth && host.row_value(DsCompanionUi::DsSmooth)=="ON");
    host.set_game(DsGame::Platinum,false);
    assert(host.row_value(DsCompanionUi::BattleZoom)=="N/A" && !host.battle_zoom_next() && host.battleZoom==0);
    host.setting=DsCompanionUi::BattleZoom;press(host,RETRO_DEVICE_ID_JOYPAD_A);
    assert(!host.error.empty() && host.battleZoom==0);
    host.error.clear();
    host.set_game(DsGame::Black,false);
    assert(host.row_value(DsCompanionUi::BattleZoom)=="OFF" && host.battle_zoom_percent()==100);
    assert(host.battle_zoom_next() && host.battleZoom==1 && host.battle_zoom_percent()==125);
    assert(host.battle_zoom_next() && host.row_value(DsCompanionUi::BattleZoom)=="1.5x");
    host.setting=DsCompanionUi::BattleZoom;host.draw(&c,s,true,{},{});
    ppm((std::string(argv[2])+"/settings-battle-zoom.ppm").c_str(),px);
    DsCompanionUi again;again.gameId="aaaa";again.hasSmooth=again.hasBattleZoom=true;again.init(dir);again.set_game(DsGame::Black,false);
    assert(again.dsSmooth && again.battleZoom==2);
    // THIS GAME's own value leaves ALL GAMES' alone.
    again.thisGame=true;again.battleZoom=1;assert(again.save());
    assert(again.gameKeys.find(" ds_battlezoom ")!=std::string::npos);
    DsCompanionUi other;other.gameId="bbbb";other.hasSmooth=other.hasBattleZoom=true;other.init(dir);
    assert(other.battleZoom==2 && other.dsSmooth);
    other.frame.tab=PD_TAB_SETTINGS;other.setting=DsCompanionUi::Reset; // the reset asks first: YES is the second choice
    press(other,RETRO_DEVICE_ID_JOYPAD_A);press(other,RETRO_DEVICE_ID_JOYPAD_DOWN);press(other,RETRO_DEVICE_ID_JOYPAD_A);
    assert(other.battleZoom==0 && !other.dsSmooth);
    // The language the DS itself starts in: the player's pick, else the cart's letter, else English.
    const auto rom=[&](char letter){
      const std::string file=dir+"/cart.nds";std::ofstream out(file,std::ios::binary);
      out<<"POKEMON TEST"<<"ABC"<<letter<<std::string(64,'\0');return file;
    };
    const std::string ini=dir+"/pokedaisy-ds/settings.ini";
    const auto pick=[&](int language){std::filesystem::create_directories(dir+"/pokedaisy-ds");std::ofstream out(ini);out<<"lang="<<pd_lang_code(language)<<"\n";};
    pick(PD_LANG_AUTO);
    assert(ds_console_language(dir,rom('F'))==2 && ds_console_language(dir,rom('D'))==3 && ds_console_language(dir,rom('I'))==4);
    assert(ds_console_language(dir,rom('S'))==5 && ds_console_language(dir,rom('J'))==0 && ds_console_language(dir,rom('E'))==1);
    pick(PD_LANG_DE);assert(ds_console_language(dir,rom('E'))==3);
    pick(PD_LANG_BR);assert(ds_console_language(dir,rom('E'))==1);
    pick(PD_LANG_EN);assert(ds_console_language("",dir+"/missing.nds")==1);
    std::filesystem::remove_all(dir);
  }
  if(!std::getenv("PD_KEEP_SHOTS"))std::filesystem::remove_all(path);
  puts("PASS shared frame, choice/cancel, preferences, remapping conflicts, atomic reload, reset, failure feedback and SHINY HUNT");
}
