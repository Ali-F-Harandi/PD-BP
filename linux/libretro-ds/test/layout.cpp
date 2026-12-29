// GPL-3.0. Pure scene/geometry tests plus actual pixel composition, no fake game state.
#include "layout.h"
#include <cstring>
#include <iterator>
#include <cassert>
#include <vector>
#include <cstdio>
#include <string>
#include <cstdlib>
#include <sys/stat.h>
#include <unistd.h>
extern "C" {
#include "../../side_bars.h"
}
// The press that closes a menu is the menu's until it's let go; one held since before it is the game's again.
void check_menu_keys(){
  DsMenuKeys k;
  const unsigned a=1,b=2,down=4,all=~0u;
  unsigned was=0;
  const auto game=[&](unsigned held,bool menu){ // what the game gets
    const unsigned pressed=held&~was;
    was=held;
    return held&~k.frame(pressed,held,menu?all:0);
  };
  assert(game(a,false)==a && game(0,false)==0);       // no menu: the game's own press
  assert(game(down,false)==down && game(down,true)==0); // walking, and a menu opens
  assert(game(down|a,true)==0);                       // A picks a tile, which closes the menu
  assert(game(down|a,false)==down && game(down|a,false)==down); // the same press, still down
  assert(game(down,false)==down && game(down|a,false)==(down|a)); // let go, then a press of its own
  assert(game(0,false)==0 && game(b,true)==0 && game(b,false)==0 && game(0,false)==0 && game(b,false)==b);
}
int main(){
  check_menu_keys();
  const int field=PK_NDS_FIELD_KNOWN|PK_NDS_FIELD_SCREEN;
  DsScenePolicy s;
  for(int i=0;i<19;i++){s.tick(field,false,false,true);assert(!s.hud);}
  s.tick(field,false,false,true);assert(s.hud);
  s.tick(field|PK_NDS_FIELD_LOCKED,false,false,true);assert(s.hud);
  s.tick(field|PK_NDS_FIELD_TOUCH,false,false,true);assert(!s.hud);
  for(int i=0;i<20;i++)s.tick(field|PK_NDS_FIELD_LOCKED,false,false,true);
  assert(s.hud);
  s.tick(field,true,true,true);assert(!s.hud);
  s.reset();
  s.tick(PK_NDS_FIELD_TOUCH,false,false,true);assert(!s.touch);
  s.tick(PK_NDS_FIELD_TOUCH,false,false,true);assert(s.touch);
  auto floating=ds_arrange(DS_ONE,s,true);assert(floating.floating && floating.touch.w==352);
  for(int i=0;i<5;i++){s.tick(field,false,false,true);assert(s.touch);}
  s.tick(field,false,false,true);assert(!s.touch);
  s.tick(PK_NDS_FIELD_TOUCH,true,true,true);assert(s.dark && !s.touch);
  s.tick(PK_NDS_FIELD_TOUCH,false,false,true);assert(s.touch); // immediate after both-black fade
  s.reset();
  int fading=PK_NDS_FIELD_TOUCH|PK_NDS_FIELD_TOUCH_FADES;
  s.tick(fading,false,true,true);assert(s.fadeSeen&&!s.touch);
  s.tick(fading,false,false,true);assert(!s.touch);
  s.tick(fading,false,false,true);assert(s.touch);
  s.tick(fading,false,true,true);assert(!s.touch);
  for(int i=0;i<15;i++){s.tick(fading,false,false,true);assert(!s.touch);}
  s.tick(field,false,false,true);
  s.tick(fading,false,true,true);
  s.tick(fading,false,false,true);
  s.tick(fading,false,false,true);assert(s.touch);
  s.reset();for(int i=0;i<90;i++)s.tick(fading,false,false,true);
  assert(!s.touch);s.tick(fading,false,false,true);assert(s.touch); // bounded no-black fallback
  s.reset();s.tick(PK_NDS_FIELD_TOUCH_BATTLE_MENU,false,false,false);s.tick(PK_NDS_FIELD_TOUCH_BATTLE_MENU,false,false,false);assert(!s.touch);
  s.tick(PK_NDS_FIELD_TOUCH_BATTLE_MENU,false,false,true);s.tick(PK_NDS_FIELD_TOUCH_BATTLE_MENU,false,false,true);assert(s.touch);
  s.tick(PK_NDS_FIELD_MENU|PK_NDS_FIELD_TOUCH,false,false,true);s.tick(PK_NDS_FIELD_MENU|PK_NDS_FIELD_TOUCH,false,false,true);
  auto modal=ds_arrange(DS_ONE,s,true);assert(modal.modal && modal.useField && !modal.floating);
  // The Dowsing Machine: ONE SCREEN has the touch screen in the corner while it's on, and the game alone after.
  s.reset();
  for(int i=0;i<2;i++)s.tick(field|PK_NDS_FIELD_TOUCH_BESIDE,false,false,true);
  auto dowsing=ds_arrange(DS_ONE,s,true),corner=ds_arrange(DS_PIP,DsScenePolicy{},true);
  assert(s.beside&&!dowsing.floating&&dowsing.top.w==512&&dowsing.touch.x==corner.touch.x&&dowsing.touch.w==corner.touch.w);
  assert(ds_arrange_one_screen(dowsing,s,field|PK_NDS_FIELD_TOUCH_BESIDE,false,true,false).touch.w==corner.touch.w);
  assert(ds_arrange(DS_SIDE,s,true).touch.w==256&&ds_arrange(DS_ONE,s,true,true).floating);
  for(int i=0;i<6;i++)s.tick(field,false,false,true);
  assert(!s.beside&&ds_arrange(DS_ONE,s,true).touch.w==0);
  s.reset();auto fallback=ds_arrange(DS_ONE,s,false);assert(fallback.touch.w>0&&!fallback.floating);
  auto manual=ds_arrange(DS_ONE,s,true,true);assert(manual.floating);
  auto side=ds_arrange(DS_SIDE,s,true);auto stacked=ds_arrange(DS_STACKED,s,true);
  auto large=ds_arrange(DS_LARGE_SMALL,s,true);auto pip=ds_arrange(DS_PIP,s,true);
  assert(side.top.w==256&&side.touch.x==256&&side.touch.y==96);
  assert(stacked.top.x==128&&stacked.touch.y==192);
  assert(large.top.w>large.touch.w&&large.top.x+large.top.w==large.touch.x);
  assert(pip.touch.x>256&&pip.touch.y>192);
  assert(!ds_pen(side,10,100).valid && !ds_pen(side,300,40).valid);
  // On a window's own canvas: the app's sizes (DsLayouts.arrange). 16:9 gives LARGE + SMALL's touch screen a third of the
  // game's width and the whole height to the game; 4:3 a quarter, as the stage's table.
  {
    const auto whole=[](const DsRect& r,int w,int h){return r.x>=0&&r.y>=0&&r.x+r.w<=w&&r.y+r.h<=h;};
    const auto sized=[](const DsRect& r,int w,int h){return r.w==w&&r.h==h;};
    auto w=ds_arrange_window(DS_LARGE_SMALL,1920,1080);
    assert(sized(w.top,1440,1080)&&sized(w.touch,480,360)&&w.touch.x==1440&&w.touch.y==720);
    w=ds_arrange_window(DS_LARGE_SMALL,512,384);
    assert(sized(w.top,410,308)&&w.touch.x==w.top.w&&w.touch.y+w.touch.h==w.top.y+w.top.h);
    w=ds_arrange_window(DS_LARGE_SMALL,2560,1080); // at most half the large one, the pair centred
    assert(sized(w.top,1440,1080)&&w.touch.w==720&&w.top.x==200);
    w=ds_arrange_window(DS_SIDE,1920,1080);assert(sized(w.top,960,720)&&w.touch.x==960&&w.top.y==180&&w.touch.y==180);
    w=ds_arrange_window(DS_STACKED,1920,1080);assert(sized(w.top,720,540)&&w.top.x==600&&w.touch.y==540);
    w=ds_arrange_window(DS_PIP,1920,1080);
    assert(sized(w.top,1440,1080)&&w.top.x==240&&w.touch.w==461&&1920-w.touch.x-w.touch.w==32&&1080-w.touch.y-w.touch.h==32);
    const auto raised=ds_arrange_window(DS_PIP,1920,1080,0.19);
    assert(raised.touch.w==w.touch.w&&w.touch.y-raised.touch.y==205);
    assert(ds_arrange_window(DS_ONE,1920,1080).top.w==0&&ds_arrange_window(DS_SIDE,0,0).top.w==0);
    const int screens[][2]={{1280,800},{1240,1080},{640,480},{720,720},{480,800},{3440,1440}};
    for(const auto& s2:screens)for(int mode:{DS_SIDE,DS_STACKED,DS_LARGE_SMALL,DS_PIP}){
      w=ds_arrange_window(mode,s2[0],s2[1]);
      assert(w.top.w>0&&w.touch.w>0&&whole(w.top,s2[0],s2[1])&&whole(w.touch,s2[0],s2[1]));
      assert(std::abs(w.top.w*3-w.top.h*4)<=6&&std::abs(w.touch.w*3-w.touch.h*4)<=6);
    }
  }
  auto p=ds_pen(side,256,96);assert(p.valid&&p.x==0&&p.y==0);
  p=ds_pen(side,511,287);assert(p.x==255&&p.y==191);
  assert(!ds_pen(side,512,287).valid);
  for(auto a:{side,stacked,large,pip,manual}){
    p=ds_pen(a,a.touch.x+a.touch.w-1,a.touch.y+a.touch.h-1);assert(p.valid&&p.x>=253&&p.y>=189);
    assert(!ds_pen(a,a.touch.x-1,a.touch.y).valid);
  }
  std::vector<uint32_t> top(256*192,0xff00ff00),bottom(256*192,0xff0000ff),out(512*384);
  top[0]=0xffff0000;top[255]=0xffffffff;top[191*256]=0xff00ffff;top.back()=0xffffff00;
  ds_compose(out.data(),ds_arrange(DS_ONE,s,true),top.data(),bottom.data());
  assert(out[0]==0xff0000&&out[511]==0xffffff&&out[383*512]==0x00ffff&&out.back()==0xffff00);
  ds_compose(out.data(),manual,top.data(),bottom.data(),top.data());
  assert(out[manual.touch.y*512+manual.touch.x]==0x0000ff);
  ds_compose(out.data(),side,top.data(),bottom.data());assert(out[96*512]==0xff0000&&out[96*512+256]==0x0000ff);
  s.reset();
  auto automatic=[&](int bits,bool topBlank,bool bottomBlank,bool fieldCached,bool menuFlow=false){
    s.tick(bits,topBlank,bottomBlank,true);
    return ds_arrange_one_screen(ds_arrange(DS_ONE,s,true),s,bits,topBlank,fieldCached,menuFlow);
  };
  auto boot=automatic(PK_NDS_FIELD_KNOWN,false,false,false);
  assert(boot.top.y==0&&boot.touch.y==192); // Both lit during title/setup.
  assert(automatic(field,false,false,false).touch.w==0);
  auto xMenu=field|PK_NDS_FIELD_LOCKED|PK_NDS_FIELD_TOUCH;
  assert(automatic(xMenu,false,false,true).touch.w==0);
  auto fieldPopup=automatic(xMenu,false,false,true);
  assert(fieldPopup.floating&&fieldPopup.useField&&ds_pen(fieldPopup,80,60).valid);
  const int touchApp=PK_NDS_FIELD_MENU|PK_NDS_FIELD_TOUCH|PK_NDS_FIELD_TOUCH_ONLY;
  assert(automatic(touchApp,true,true,true).useField);
  auto touchPopup=automatic(touchApp,true,false,true);
  assert(touchPopup.floating&&touchPopup.touch.w==352&&touchPopup.useField);
  const int dualApp=PK_NDS_FIELD_MENU|PK_NDS_FIELD_TOUCH;
  auto waitForOtherScreen=automatic(dualApp,true,false,true);
  assert(waitForOtherScreen.useField&&waitForOtherScreen.touch.w==0);
  auto bothScreens=automatic(dualApp,false,false,true);
  assert(bothScreens.modal&&bothScreens.top.w==256&&bothScreens.touch.w==256);
  assert(automatic(field,true,true,true,true).useField);
  auto returned=automatic(field,false,false,true,true);
  assert(!returned.modal&&!returned.floating&&returned.top.w==512&&returned.touch.w==0);
  s.reset();
  for(int i=0;i<11;++i)assert(automatic(dualApp,true,false,true).touch.w==0);
  assert(automatic(dualApp,true,false,true).modal); // A legitimate blank screen can't block the app.
  {
    // A popup's kept backdrop: every frame equals a compose from nothing, as the screens, the arrangement and the held
    // field change, and through a frame that can't keep one (a battle strip's overlay).
    static uint32_t top[256*192],bottom[256*192],held[256*192],kept[512*384],fresh[512*384];
    uint32_t seed=1;
    auto noise=[&](uint32_t* px){for(int i=0;i<256*192;++i){seed=seed*1664525u+1013904223u;px[i]=seed;}};
    const DsArrangement popups[]={
      {{0,0,512,384},{80,60,352,264},true,false,true},   // the floating touch window
      {{80,60,352,264},{},false,true,true},              // a top-only popup
      {{0,96,256,192},{256,96,256,192},false,true,true}, // side by side
      {{},{},false,false,true},                          // the field held while an app loads
      {{0,0,512,384},{}},                                // the plain field: nothing kept
      {{0,96,256,192},{256,96,256,192},false,true,false},// side by side over the blurred top screen: nothing kept
    };
    DsBackdrop backdrop;
    unsigned revision=0;
    int reused=0;
    noise(held);
    for(int frame=0;frame<60;++frame){
      const auto& a=popups[(frame/4)%std::size(popups)];
      noise(top);noise(bottom);
      if(frame==30){noise(held);++revision;} // a new field picture under the same popup
      const bool strip=frame%13==5;
      auto overlay=strip?+[](uint32_t* out){out[300*512+7]=0x123456;}:nullptr;
      const bool was=backdrop.held;
      ds_compose(kept,a,top,bottom,held,overlay,&backdrop,revision);
      ds_compose(fresh,a,top,bottom,held,overlay);
      assert(!std::memcmp(kept,fresh,sizeof kept));
      if(was&&backdrop.held)++reused;
    }
    assert(reused>10);
  }
  // SIDE BARS: side by side leaves room above and below the screens. DEFAULT blurs the top screen into it, BLACK clears
  // it, MY PICTURES fills it from look/bar-left.png (one picture: both sides), the screens untouched.
  {
    std::vector<uint32_t> greenTop(256*192,0x00ff00),blueBottom(256*192,0x0000ff),bars(512*384);
    const DsArrangement sbs{{0,96,256,192},{256,96,256,192}};
    ds_side_bars(0);
    ds_compose(bars.data(),sbs,greenTop.data(),blueBottom.data());
    assert(bars[10*512+10]!=0&&bars[200*512+100]==0x00ff00);
    ds_side_bars(1);
    ds_compose(bars.data(),sbs,greenTop.data(),blueBottom.data());
    assert(bars[10*512+10]==0&&bars[380*512+500]==0&&bars[200*512+100]==0x00ff00&&bars[200*512+400]==0x0000ff);
    char dir[]="/tmp/pd-side-bars-XXXXXX";
    assert(mkdtemp(dir));
    const std::string look=std::string(dir)+"/look";
    mkdir(look.c_str(),0755);
    static const unsigned char RED[]={0x89,0x50,0x4e,0x47,0x0d,0x0a,0x1a,0x0a,0x00,0x00,0x00,0x0d,0x49,0x48,0x44,0x52,0x00,0x00,0x00,0x04,0x00,0x00,0x00,0x04,0x08,0x02,0x00,0x00,0x00,0x26,0x93,0x09,0x29,0x00,0x00,0x00,0x10,0x49,0x44,0x41,0x54,0x78,0x9c,0x63,0xf8,0xcf,0xc0,0x00,0x47,0x0c,0xc4,0x71,0x00,0xae,0x93,0x0f,0xf1,0xd0,0x5f,0x23,0x9e,0x00,0x00,0x00,0x00,0x49,0x45,0x4e,0x44,0xae,0x42,0x60,0x82};
    FILE* f=std::fopen((look+"/bar-left.png").c_str(),"wb");
    assert(f&&std::fwrite(RED,1,sizeof RED,f)==sizeof RED);
    std::fclose(f);
    assert(side_bars_load(dir));
    ds_side_bars(2);
    ds_compose(bars.data(),sbs,greenTop.data(),blueBottom.data());
    assert(bars[10*512+10]==0xff0000&&bars[380*512+500]==0xff0000&&bars[200*512+100]==0x00ff00&&bars[200*512+400]==0x0000ff);
    std::remove((look+"/bar-left.png").c_str());
    rmdir(look.c_str());
    rmdir(dir);
    ds_side_bars(0);
  }
  std::puts("PASS upstream scene timing, fade timeout, HUD gates, layouts, pointer bounds, unclipped source corners and SIDE BARS");
}
