// GPL-3.0. Cartridge map composition with shared map presentation.
#pragma once
#include "companion.h"
#include "map_art.h"
#include "touch.h"
extern "C" {
#include "pd_canvas.h"
}

struct DsMapPosition { int x=-1,y=-1; };
struct DsMapPlace { DsMapPosition position; const char* name; };

// Where the map was drawn, and the part of the art in it: [left] and [width] in its pixels (width 0 = all of it).
struct DsMapViewport : pd_map_viewport {
  int left=0,width=0;
  DsMapViewport(pd_map_viewport v={},int l=0,int w=0):pd_map_viewport(v),left(l),width(w){}
  bool half(const DsMapArt& art) const {return width && width<art.width;}
};
// [area]: AREA MAP under the buttons, the last of them.
DsMapViewport ds_map_view(pd_canvas*,const DsCompanion&,const DsMapArt&,int,int,int action=-1,
                            std::vector<ds_touch_hit>* hits=nullptr,bool area=false);
// The place a cell of the map stands for, by the number the cart's maps carry (Platinum, Black, White and their sequels);
// -1 = none, or a game that doesn't say.
int ds_map_place(DsGame,int x,int y);
// The player's head on the map and its side; null when the art has none.
const std::vector<uint32_t>* ds_map_head(const DsCompanion&,const DsMapArt&,int* size);
// The map cell under a canvas point of [view] (the viewport ds_map_view returned), clamped to the map's own bounds:
// what a click on the map selects.
DsMapPosition ds_map_cell_at(DsGame,const DsMapArt&,DsMapViewport view,int x,int y);

DsMapPosition ds_map_cursor_max(DsGame);
std::vector<DsMapPlace> ds_map_places(const DsCompanion&);
DsMapPosition ds_map_position(const DsCompanion&);
void ds_draw_minimap(pd_canvas*,const DsCompanion&,const DsMapArt&,int,int,int,int);
