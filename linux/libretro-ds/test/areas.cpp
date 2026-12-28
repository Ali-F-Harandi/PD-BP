// AREA MAP in the DS companion: a cart's own maps under the player of a RAM capture, the MAP tab's pages and buttons, the
// HUD's minimap and the two settings rows. The carts and the captures aren't in the repo: a pair with one missing is left out.
//   ds-areas-test <fixtures folder> <ROM folder> [folder for pictures] [folder with DsAreaMapTest's DS_AREA_OUT]
#include "companion_ui.h"
#include "guide_view.h"
#include "libretro.h"
#include "map_view.h"
extern "C" {
#include "../../hud.h"
#include "pd_style.h"
#include "pd_tr.h"
}
#include <algorithm>
#include <cassert>
#include <cstdio>
#include <cstring>
#include <filesystem>
#include <fstream>
#include <iterator>
#include <map>
#include <string>
#include <unistd.h>
namespace {
using G=DsGame;
std::string pictures,answers;
std::vector<uint8_t> load(const std::string& path){
  std::ifstream f(path,std::ios::binary);
  return {std::istreambuf_iterator<char>(f),{}};
}
struct Screen {
  int w,h;
  std::vector<uint32_t> px;
  pd_canvas c{};
  Screen(int width,int height):w(width),h(height),px(size_t(width)*height){pd_canvas_init(&c,w,h,px.data());}
  void save(const std::string& name)const{
    if(pictures.empty())return;
    std::ofstream f(pictures+"/"+name+".ppm",std::ios::binary);
    f<<"P6\n"<<w<<" "<<h<<"\n255\n";
    for(const auto p:px){const char rgb[3]={char(p>>16),char(p>>8),char(p)};f.write(rgb,3);}
  }
};
struct Row {const char* fixture; const char* cart; G game; bool soulSilver;};
constexpr Row ROWS[]={
  {"platinum","Pokemon - Platinum Version (USA)",G::Platinum,false},
  {"diamond_town","Pokemon - Diamond Version (USA)",G::Diamond,false},
  {"pearl","Pokemon - Pearl Version (USA)",G::Pearl,false},
  {"heartgold","Pokemon - HeartGold Version (USA)",G::Johto,false},
  {"soulsilver","Pokemon - SoulSilver Version (USA)",G::Johto,true},
  {"black","Pokemon - Black Version (USA, Europe) (NDSi Enhanced)",G::Black,false},
  {"white","Pokemon - White Version (USA, Europe) (NDSi Enhanced)",G::White,false},
  {"black2","Pokemon - Black Version 2 (USA, Europe) (NDSi Enhanced)",G::Black2,false},
  {"white2","Pokemon - White Version 2 (USA, Europe) (NDSi Enhanced)",G::White2,false},
};
// The items as Android lists them: "hidden flag item" lines after the counts.
void check_items(const Row& row,const std::string& cart){
  std::ifstream f(answers+"/"+cart+".nds.txt");
  if(answers.empty() || !f)return;
  std::string line;std::getline(f,line);
  size_t count=0,zones=0;f>>count>>zones;
  // An item listed for two places is one item, by its flag: the last one's, on both sides.
  std::map<std::pair<int,int>,int> theirs,ours;
  for(size_t i=0;i<count;++i){int hidden=0,flag=0,item=0;f>>hidden>>flag>>item;theirs[{hidden,flag}]=item;}
  for(const auto& i:ds_guide_area_items(row.game))ours[{i.hidden,i.flag}]=i.item;
  const bool same=ours==theirs;
  printf("  items: %zu, Android's %zu, %s\n",ours.size(),theirs.size(),same?"the same":"DIFFERENT");
  assert(same);
}
bool check(const Row& row,const std::string& fixtures,const std::string& roms){
  const auto ram=load(fixtures+"/"+row.fixture+"/mainram.bin");
  std::string cart;
  for(const char* tail:{""," (Rev 1)"," (Rev 5)"," [b]"})if(cart.empty() && std::filesystem::exists(roms+"/"+row.cart+tail+".nds"))cart=std::string(row.cart)+tail;
  if(ram.empty() || cart.empty()){printf("%s: no %s, left out\n",row.fixture,ram.empty()?"capture":"cart");return false;}
  const std::string path=roms+"/"+cart+".nds";
  auto s=ds_read_companion(ram.data(),ram.size(),row.game);
  assert(s.valid);
  auto art=ds_map_art(load(path),row.game);
  ds_map_update(art,s);
  DsCompanionUi ui;
  const auto home=std::filesystem::current_path()/("pdds-areas-"+std::to_string(getpid()));
  std::filesystem::remove_all(home);std::filesystem::create_directories(home);
  ui.init(home.string());
  ui.set_game(row.game,row.soulSilver);
  assert(std::find(ui.order.begin(),ui.order.end(),DsCompanionUi::MapOpensOn)==ui.order.end());
  ui.open_areas(path.c_str());
  assert(ui.frame.areaLent);
  for(const auto r:{DsCompanionUi::MapOpensOn,DsCompanionUi::MapItems})assert(std::count(ui.order.begin(),ui.order.end(),r)==1);
  printf("%s: zone %d, tile %d,%d, %s\n",row.fixture,s.map,s.tileX,s.tileY,ds_place(s.map,row.game));
  // The player stands inside their own map.
  pd_area area{};
  assert(pd_area_ds_find(ui.frame.areaLent->tables.ds,s.map,&area));
  const auto* floor=std::find_if(area.floors,area.floors+area.count,[&](const auto& f){return f.num==s.map;});
  assert(floor!=area.floors+area.count);
  int w=0,h=0;
  uint32_t* plan=pd_area_ds_render(ui.frame.areaLent->tables.ds,s.map,&w,&h);
  assert(plan);free(plan);
  const int tx=s.tileX+floor->originX,ty=s.tileY+floor->originY;
  assert(tx>=0 && tx<w/PD_AREA_DS_TILE && ty>=0 && ty<h/PD_AREA_DS_TILE);
  check_items(row,cart);

  Screen big(640,480);
  const std::vector<std::vector<uint32_t>> icons;
  const auto draw=[&](Screen& to){ui.draw(&to.c,s,true,art,icons);};
  const auto press=[&](unsigned id){return ui.control(1u<<id);};
  const auto hit=[&](int id)->const ds_touch_hit*{
    for(const auto& h:ui.targets())if(h.id==id)return &h;
    return nullptr;
  };
  const auto touch=[&](int x,int y){ui.touch(x,y,true);ui.touch(x,y,false);};
  const auto tap=[&](int id){const auto* h=hit(id);assert(h);touch(h->x+h->w/2,h->y+h->h/2);};
  const auto shown=[&]{return pd_ui_map_area_shown();};
  const std::string name=row.fixture;
  ui.frame.tab=PD_TAB_MAP;ui.mapX=s.mapX;ui.mapY=s.mapY;
  ui.settings.mapOpensOn=1;ui.settings.mapItems=true;
  draw(big);assert(shown());big.save(name+"-area");
  // MAP OPENS ON: the region map, with AREA MAP beside its buttons; its press by hand and by the pad.
  ui.settings.mapOpensOn=2;
  draw(big);assert(!shown() && hit(DS_HIT_MAP_AREA) && hit(DS_HIT_MAP_AREA));big.save(name+"-region");
  tap(DS_HIT_MAP_AREA);draw(big);assert(shown());
  // ... and back, through the pane's own REGION MAP button.
  bool back=false;
  for(int i=0;i<ui.frame.hitCount && !back;++i){
    const auto h=ui.frame.hits[i];
    const auto kept=ui.frame;
    touch(h.x+h.w/2,h.y+h.h/2);
    draw(big);
    back=ui.frame.tab==PD_TAB_MAP && ui.frame.overlay==PD_OVERLAY_NONE && !shown();
    if(!back){ui.frame=kept;draw(big);}
  }
  assert(back);
  ui.mapAction=-1;ui.mapX=s.mapX;ui.mapY=s.mapY;draw(big);
  press(RETRO_DEVICE_ID_JOYPAD_B);
  for(int i=0;i<4 && ui.mapAction!=(hit(DS_HIT_MAP_REGION)?3:2);++i)press(RETRO_DEVICE_ID_JOYPAD_RIGHT);
  draw(big);assert(ui.mapAction==(hit(DS_HIT_MAP_REGION)?3:2));big.save(name+"-region-pad");
  press(RETRO_DEVICE_ID_JOYPAD_A);draw(big);assert(shown());
  press(RETRO_DEVICE_ID_JOYPAD_DOWN);press(RETRO_DEVICE_ID_JOYPAD_RIGHT);draw(big);assert(shown());
  big.save(name+"-area-pad");
  // A picked place's own map, where the game's map names its places: B comes back to the region map.
  ui.frame.areaPickShow=-1;ui.settings.mapOpensOn=2;draw(big);assert(!shown());
  int offered=0,places=0;
  for(int y=0;y<=ds_map_cursor_max(row.game).y;++y)for(int x=0;x<=ds_map_cursor_max(row.game).x;++x){
    const int place=ds_map_place(row.game,x,y);
    if(place<0 || (x==s.mapX && y==s.mapY))continue;
    ++places;
    ui.mapX=x;ui.mapY=y;draw(big);
    if(!hit(DS_HIT_MAP_AREA))continue;
    if(offered++%25==0){
      tap(DS_HIT_MAP_AREA);draw(big);
      assert(shown() && ui.frame.areaPlace==place);
      if(offered==1)big.save(name+"-picked");
      assert(!press(RETRO_DEVICE_ID_JOYPAD_B));draw(big);assert(!shown() && ui.mapX==x);
    }
  }
  printf("  places on the region map: %d, with an AREA map: %d\n",places,offered);
  assert(row.game==G::Johto ? !places : offered>10);
  // The HUD's.
  ui.settings.mapOpensOn=1;ui.mapX=s.mapX;ui.mapY=s.mapY;
  pd_area_minimap mini{};
  assert(ui.area_minimap(s,art,&mini) && mini.px && mini.playerX==s.tileX && mini.playerY==s.tileY && mini.cell==4);
  ui.settings.mapOpensOn=2;
  assert(!ui.area_minimap(s,art,&mini) || !mini.px);
  // The looks.
  ui.settings.mapOpensOn=1;
  Screen small(341,256),phone(960,544);
  draw(small);small.save(name+"-area-small");
  ui.darkMode=true;draw(phone);phone.save(name+"-area-dark");
  ui.settings.mapOpensOn=2;draw(small);small.save(name+"-region-small-dark");
  ui.darkMode=false;ui.settings.language=PD_LANG_DE;
  draw(big);big.save(name+"-region-de");ui.settings.mapOpensOn=1;draw(small);small.save(name+"-area-small-de");
  ui.settings.language=PD_LANG_EN;
  // The rows step through what they say, and leaving the game lets go of its cart.
  ui.frame.tab=PD_TAB_SETTINGS;ui.setting=DsCompanionUi::MapItems;
  draw(phone);phone.save(name+"-settings");
  ui.open_areas(nullptr);
  assert(!ui.frame.areaLent && std::find(ui.order.begin(),ui.order.end(),DsCompanionUi::MapItems)==ui.order.end());
  ui.frame.tab=PD_TAB_MAP;draw(big);assert(!shown() && !hit(DS_HIT_MAP_AREA));
  std::filesystem::remove_all(home);
  return true;
}
}
int main(int argc,char** argv){
  assert(argc>=3);
  if(argc>3)pictures=argv[3];
  if(argc>4)answers=argv[4];
  int ran=0;
  for(const auto& row:ROWS)ran+=check(row,argv[1],argv[2]);
  printf("PASS AREA MAP in %d DS games\n",ran);
}
