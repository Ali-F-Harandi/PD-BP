#pragma once
#include "map_art.h"
#include "guide_view.h"
#include "touch.h"
extern "C" {
#include "pd_canvas.h"
}
void ds_dex_view(pd_canvas*,const DsCompanion&,int filter,int selected,int filterFocus=-1,
                 const std::vector<std::vector<uint32_t>>* icons=nullptr,
                 const std::vector<int>* regional=nullptr,const char* modeLabel=nullptr,
                 std::vector<ds_touch_hit>* hits=nullptr,ds_list_area* list=nullptr);
enum class DsDexSection { Info, Evolve, Area, Moves, Count };
// The sections a game's entries have, a bit each.
unsigned ds_dex_sections(DsGame);
void ds_dex_entry(pd_canvas*,const DsCompanion&,int species,int number,const std::vector<std::vector<uint32_t>>&,
                  const DsDexDetails*,const DsDexPage&,const std::vector<DsDexEvolution>&,
                  const std::vector<DsGuideSpot>&,int row,int count,DsDexSection,int detailRow,
                  std::vector<ds_touch_hit>* hits=nullptr,ds_list_area* list=nullptr);
