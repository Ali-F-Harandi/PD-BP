#pragma once
#include "party_view.h"
struct DsBagPockets { int active; unsigned occupied; };
// Where the bag's list stands, kept from draw to draw: its scroll in pixels, [free] while a finger has it (the picked item
// may then be out of view); and, as last drawn, the list and its scroll bar.
struct DsBagScroll {
  int scroll=0; bool free=false;
  int x=0,y=0,w=0,h=0;
  int barX=0,barW=0,barY=0,barH=0,barThumb=0,barMax=0; // barMax 0: the list fits
};
// The balls' tab ([pocket] here is a bag pocket's number + 1) in the Gen 4 games; Unova keeps them in Items.
constexpr int DS_BAG_BALLS_TAB=7;
DsBagPockets ds_bag_view(pd_canvas*,const DsCompanion&,int pocket,int selected,bool details,int sort=0,int tabKey=-1,
                         std::vector<ds_touch_hit>* hits=nullptr,DsBagScroll* at=nullptr);
