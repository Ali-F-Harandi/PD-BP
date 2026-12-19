#pragma once
#include "party_view.h"
struct DsBagPockets { int active; unsigned occupied; };
// The balls' tab ([pocket] here is a bag pocket's number + 1) in the Gen 4 games; Unova keeps them in Items.
constexpr int DS_BAG_BALLS_TAB=7;
DsBagPockets ds_bag_view(pd_canvas*,const DsCompanion&,int pocket,int selected,bool details,int sort=0,int tabKey=-1,
                         std::vector<ds_touch_hit>* hits=nullptr);
