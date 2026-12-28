// GPL-3.0. Tap targets the DS companion's own views record as they draw, for a host that feeds it a pointer (the Windows
// core's mouse). The shared pd_ui writes its own (the tab bar, the GUIDE, the settings rows); these are the views that lay
// their lists and buttons out by hand. The ids are the companion's, above the shared HIT_* range.
#pragma once
#include <vector>
extern "C" {
#include "pd_ui.h"
}
struct ds_touch_hit {
    int x, y, w, h;
    int id;
};
enum {
    DS_HIT_PARTY = 63000,        // + slot: a party grid cell
    DS_HIT_BAG_TAB = 63100,      // + the bag's pocket tab (its pocket id)
    DS_HIT_BAG_SORT = 63150,
    DS_HIT_BAG_ROW = 63200,      // + item index
    DS_HIT_BAG_ROW_END = DS_HIT_BAG_ROW + 512,
    DS_HIT_DEX_FILTER = 64000,   // + filter (ALL / OWNED / SEEN / UNKNOWN)
    DS_HIT_DEX_MODE = 64010,     // the button between the region's list and the National one
    DS_HIT_DEX_ROW = 64100,      // + row index in the filtered list
    DS_HIT_DEX_ROW_END = DS_HIT_DEX_ROW + 2048,
    DS_HIT_DEX_SECTION = 66500,  // + INFO / EVOLVE / AREA / MOVES
    DS_HIT_MAP = 66600,
    DS_HIT_MAP_PLACES,
    DS_HIT_MAP_ME,
    DS_HIT_HOME_MAP,
    DS_HIT_MAP_REGION,           // the other half of a map drawn half at a time (Boundless Black 2's)
    DS_HIT_MAP_AREA,             // AREA MAP: the player's place, or the picked one
    DS_HIT_DEX_PREV = 66700,     // < PREV on an open dex entry
    DS_HIT_DEX_NEXT,             // > NEXT on an open dex entry
    DS_HIT_DEX_BACK,             // B BACK on an open dex entry
};
// The list a finger can pull, as last drawn: whole rows, [visible] of them at a time, the picked one kept in the middle.
struct ds_list_area {
    int x = 0, y = 0, w = 0, h = 0;
    int row = 0, visible = 0, count = 0;
    bool holds(int px, int py) const { return count > visible && row > 0 && px >= x && px < x + w && py >= y && py < y + h; }
    int last() const { return count > visible ? count - visible : 0; }
    int first(int picked) const {
        const int at = picked - visible / 2;
        return at < 0 ? 0 : at > last() ? last() : at;
    }
};
inline void ds_touch_add(std::vector<ds_touch_hit>* out, int x, int y, int w, int h, int id) {
    if (out) out->push_back(ds_touch_hit{x, y, w, h, id});
}
// Every hit a shared pd_ui recorded, as it stands.
inline void ds_touch_view(std::vector<ds_touch_hit>* out, const pd_ui* ui) {
    if (!out || !ui) return;
    for (int i = 0; i < ui->hitCount; i++)
        out->push_back(ds_touch_hit{ui->hits[i].x, ui->hits[i].y, ui->hits[i].w, ui->hits[i].h, ui->hits[i].id});
}
