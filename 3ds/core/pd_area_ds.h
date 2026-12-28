// AREA maps on the DS games (the app's DsAreaMap.kt / DsAreaPaint.kt): the map the player is on, drawn from the cart's own
// movement grid (what blocks a step, what is grass, water, a ledge) in plain colours of ours. The games' maps are 3D models, so
// this is a plan of the place and not its picture. Read from the player's file through a callback, nothing bundled and no address
// kept: a hack with maps of its own shows them. Keep in step with the Kotlin, which documents the files.
#ifndef PD_AREA_DS_H
#define PD_AREA_DS_H

#include "pd_area_map.h"
#include "pd_nds.h"

#define PD_AREA_DS_TILE 8 // a tile's side in the picture, half a GBA metatile's

struct pd_area_ds; // one cart's map tables

// The cart's tables, NULL when its files don't read as one of these games'. [ctx] is kept and read from on every call below.
struct pd_area_ds* pd_area_ds_open(pd_nds_read_fn read, void* ctx);
void pd_area_ds_close(struct pd_area_ds* t);

int pd_area_ds_zones(const struct pd_area_ds* t);
// The place (the name's number) of map [zone], -1 out of range.
int pd_area_ds_place(const struct pd_area_ds* t, int zone);

// pd_area_map.h's calls for a DS map: its group is 0 and its number the zone; a floor's size is in tiles, a picture's tile
// PD_AREA_DS_TILE pixels.
bool pd_area_ds_find(struct pd_area_ds* t, int zone, struct pd_area* out);
uint32_t* pd_area_ds_render(struct pd_area_ds* t, int zone, int* w, int* h);
// The map a place opens on: its largest outdoor one, else its largest. False = none.
bool pd_area_ds_place_map(struct pd_area_ds* t, int place, int* zone);

// What the GUIDE knows of the game's items: the flag each one sets, and the item. (A later row of the same flag wins.)
struct pd_area_ds_item { bool hidden; int flag, item; };
// The item balls, then the hidden items, of map [zone]: its objects and background events whose flag is on the list.
int pd_area_ds_markers(struct pd_area_ds* t, int zone, const struct pd_area_ds_item* items, int itemCount,
                       struct pd_area_marker* out, int cap);

#endif
