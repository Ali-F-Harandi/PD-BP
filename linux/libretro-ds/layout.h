// GPL-3.0. Portable port of upstream DS layout/scene policy (54f4c66).
#pragma once
#include <cstdint>
#include "pk_nds_field.h"
struct DsScenePolicy {
  bool touch=false,menu=false,app=false,wide=false,dark=false,bottomBlank=false,hud=false;
  bool beside=false; // the Dowsing Machine is on the touch screen: ONE SCREEN keeps it in the corner
  bool darkBefore=false,fadeSeen=false,fadeOpened=false,fadeClosed=false,fadesBefore=false;
  int besideFrames=0;
  int touchFrames=0,menuFrames=0,appFrames=0,wideFrames=0,fadeFrames=0,fieldFrames=0;
  int dualScreenLitFrames=0;
  void reset(){*this=DsScenePolicy{};}
  void tick(int bits,bool topBlank,bool bottomBlank,bool floatBattle);
};
struct DsRect {
  int x=0,y=0,w=0,h=0;
  bool contains(int px,int py)const{return w>0&&h>0&&px>=x&&py>=y&&px<x+w&&py<y+h;}
};
// Saved settings keep their old IDs: AUTO becomes ONE SCREEN; append new modes.
enum DsLayout { DS_ONE=0,DS_TOP=1,DS_BOTTOM=2,DS_SIDE=3,DS_STACKED=4,DS_LARGE_SMALL=5,DS_PIP=6,DS_LAYOUTS=7 };
// A button pressed while a menu over the game had it (the quick menu, the companion, the HUD's cursor) stays the menu's until
// it's let go: the press that closes a menu lasts a few frames more, and the game would read those as a press of its own. One
// held since before the menu is the game's again once the menu closes (a direction: the player walks on).
struct DsMenuKeys {
  unsigned taken=0;
  // [pressed]: down since this frame, of [held]; [menus]: what the menus take this frame. What the game doesn't get.
  unsigned frame(unsigned pressed,unsigned held,unsigned menus){
    taken=(taken&held)|(pressed&menus);
    return menus|taken;
  }
};
inline bool ds_auto_run(int field,bool moving,bool aHeld){
  constexpr int ready=PK_NDS_FIELD_KNOWN|PK_NDS_FIELD_SCREEN;
  constexpr int blocked=PK_NDS_FIELD_LOCKED|PK_NDS_FIELD_BATTLE|PK_NDS_FIELD_BIKE|
    PK_NDS_FIELD_SURF|PK_NDS_FIELD_MENU|PK_NDS_FIELD_TOUCH;
  return moving && !aHeld && (field&(ready|blocked))==ready;
}
// A page that owns both screens at once (HeartGold / SoulSilver's summary, the PC, ...): ONE SCREEN lays it side by side,
// as the app and the manual say, rather than floating the touch screen over the page behind it.
inline bool ds_dual_screen_app(int bits){
  return (bits&PK_NDS_FIELD_MENU)&&!(bits&(PK_NDS_FIELD_BATTLE|PK_NDS_FIELD_TOUCH_ONLY|PK_NDS_FIELD_TOP_ONLY));
}
struct DsArrangement {
  DsRect top,touch;
  bool floating=false,modal=false,useField=false;
};
struct DsPen {bool valid=false;int x=0,y=0;};
DsArrangement ds_arrange(int mode,const DsScenePolicy&,bool followed,bool manual=false);
// DS LAYOUT's two-screen layouts on a window's own canvas, sized as the app sizes them (DsLayouts.arrange, shared-ui's
// DsLayoutSettings.kt: keep in step): SIDE BY SIDE and STACKED edge to edge, LARGE + SMALL's game at the full height with
// the touch screen in what is left beside it, PICTURE IN PICTURE's game at its own shape and the inset in the window's
// corner, [clearBottom] of the height above its bottom edge (a HUD whose buttons sit there). Another mode: empty.
DsArrangement ds_arrange_window(int mode,int w,int h,double clearBottom=0);
DsArrangement ds_arrange_one_screen(DsArrangement normal,const DsScenePolicy&,int bits,
                                    bool topBlank,bool fieldCached,bool fieldMenuFlow);
DsPen ds_pen(const DsArrangement&,int x,int y);
// What [out] holds from the last ds_compose, for a popup over the held field: its backdrop (the field, dimmed, and the
// popup's frame) is the same every frame, so only the live screens are drawn while the arrangement and the field
// picture (fieldRevision) stay. The caller keeps [out] between frames and writes outside the screens' rectangles only
// through ds_compose; a compose without [kept] into the same buffer must clear held.
struct DsBackdrop { bool held=false; DsArrangement a; unsigned field=0; };
// The canvas is outW x outH (the DS's own 512x384 by default); the arrangement's rectangles are in its pixels. An
// arrangement laid out on the 512x384 stage fills a window-shaped canvas by scaling its rectangles first (the DS core's
// fit_arrangement). Sources are unmodified native 256x192 framebuffers.
// SIDE BARS (the app's): what fills the canvas beside the screens where the game's picture isn't behind them: 0 DEFAULT
// (the game blurred), 1 BLACK, 2 MY PICTURES (side_bars.h, black where there are none).
void ds_side_bars(int mode);
void ds_compose(uint32_t* out,const DsArrangement&,const uint32_t* top,const uint32_t* bottom,const uint32_t* field=nullptr,
                void (*overlay)(uint32_t*)=nullptr,DsBackdrop* kept=nullptr,unsigned fieldRevision=0,
                int outW=512,int outH=384);
