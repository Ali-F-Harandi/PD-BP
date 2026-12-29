// AREA maps (the app's AreaMap.kt / AreaMarkers.kt): the map the player is in (a cave, a building, a town or a route)
// drawn whole from the ROM, with the area's other floors (the maps joined to it by warps that share its map section and
// aren't outdoors), and the item balls / hidden items its events hold. A ROM needs only its row of
// gamedata/gen3/area_maps.toml (pd_area_maps_gen.c, by its CRC32); nothing is bundled. Red, Blue, Yellow, Gold, Silver
// and Crystal too, from the cart (pd_area_gb.c: a row with `gb` set, which the calls below hand to it), and the DS games, a
// plan drawn from their movement grids (pd_area_ds.c: a row with `ds` set, lent by the DS companion).
#ifndef PD_AREA_MAP_H
#define PD_AREA_MAP_H

#include <stdbool.h>
#include <stddef.h>
#include <stdint.h>

struct pd_game;
struct pd_snapshot;
struct pd_area_ds;
struct pd_area_ds_item;

// Where a layout's secondary tiles and metatiles start, and the palettes its primary tileset loads.
struct pd_area_numbers { int tiles, metatiles, palettes; };

// One ROM's row (AreaMapTables).
struct pd_area_tables {
    uint32_t crc, mapGroups, mapGroupsXor;
    const uint16_t* groupSizes;
    int groupCount;
    struct pd_area_numbers primary, alt; // alt: a layout whose byte +0x18 isn't 0 (Heart and Soul); tiles 0 = none
    int floorNumOff;                     // MapHeader's floor byte, -1 = none
    int metatileSize;                    // 16, 24 for three layers (Lazarus)
    int metatileMask;                    // a cell's metatile id bits, also its undefined square
    bool mapSecWide;                     // the map section a u16 at +0x14, the type at +0x18 (SoulGold)
    uint32_t itemBallScript;             // the shared item ball script, 0 = classic balls only
    int hiddenFlagBase;                  // a hidden item's flag base, -1 = unknown (never greyed)
    bool hiddenIdWide;                   // its id a u16 at +10 of the event, else a u8
    bool groundBalls;                    // some balls are painted into the map, taken through a sign's script
    bool hiddenPacked;                   // a hidden item's word: the item in 11 bits, its id in 13 (SoulGold)
    bool gb;                             // a Game Boy cart's (pd_area_gb.c), not a generated row
    // A DS cart's (pd_area_ds.c), not a generated row either: its tables, the GUIDE's items, and a number that changes with
    // the game (no pd_game holds its ROM).
    struct pd_area_ds* ds;
    const struct pd_area_ds_item* dsItems;
    int dsItemCount;
    unsigned dsId;
};
// A step's side in a map's picture: 16 pixels, a DS map's 8.
int pd_area_tile(const struct pd_area_tables* t);
// What the DS companion lends the MAP tab (pd_ui.areaLent), whose own page draws the region map: the tables, its names (of a
// map's place, of an item) and the player's head, [headSize] square, PD_MAP_CLEAR where it's clear (NULL = none).
struct pd_area_lent {
    struct pd_area_tables tables;
    void* ctx;
    const char* (*place)(void* ctx, int map);
    const char* (*item)(void* ctx, int item);
    const uint32_t* head;
    int headSize;
};
extern const struct pd_area_tables pd_area_tables[];
extern const int pd_area_tables_count;

// The row for a ROM's CRC32 when its map table reads as one in this ROM (checked once per ROM), else NULL. A Game Boy
// cart's own row where its maps read (pd_area_gb_tables).
const struct pd_area_tables* pd_area_tables_for(const struct pd_game* g, uint32_t crc);
const struct pd_area_tables* pd_area_gb_tables(const struct pd_game* g);
// Gen 2's colours: wBGPals1 (WRAM bank 5, 64 bytes) as the game loaded them, for the next Game Boy render; NULL = grey.
void pd_area_gb_palettes(const uint8_t* bg64);

// The most memory one map's picture may take, 0 = any (1 KB a metatile: a long route's is 4 MB). A host with little to
// spare sets it, and a bigger place keeps the region map.
void pd_area_set_budget(size_t bytes);

// The most memory one map's picture may take, 0 = any (1 KB a metatile: a long route's is 4 MB). A host with little to
// spare sets it: a bigger place keeps the region map, and the picture is let go while MAP isn't open.
void pd_area_set_budget(size_t bytes);
size_t pd_area_budget(void);

#define PD_AREA_MAX_FLOORS 64
#define PD_AREA_SCREEN_W 15 // the GBA's screen, in metatiles
#define PD_AREA_SCREEN_H 10

struct pd_area_floor {
    int group, num, width, height; // its size in metatiles
    int floorNum;                  // the header's floor number, 0 = none
    char label[28];                // its chip: 1F, B1F, RF, 1F-2, or 1, 2, 3 where no floor is numbered (room for any int)
    int originX, originY;          // where the map itself starts in its picture, in steps (a Game Boy town or route is
                                   // drawn with a band of the maps it joins round it; 0 elsewhere)
};
struct pd_area {
    int group, num, mapsec; // where it was asked from
    bool outdoor;           // a town or a route: one floor, no label
    int screenW, screenH;   // the screen in its units (0 = the GBA's, PD_AREA_SCREEN_W / H)
    int count;
    struct pd_area_floor floors[PD_AREA_MAX_FLOORS];
};

// The area around map (group, num), or false where it can't be read.
bool pd_area_find(const struct pd_game* g, const struct pd_area_tables* t, int group, int num, struct pd_area* out);
// The map a place (a map section) opens its AREA map on (AreaMap.placeMap): its outdoor map, else the one a warp from
// outdoors leads into, else its first. Every header is read once per ROM (the first ask). False = no map of it.
bool pd_area_place_map(const struct pd_game* g, const struct pd_area_tables* t, int mapsec, int* group, int* num);
// Its floor that is map (group, num), -1 if none.
int pd_area_index(const struct pd_area* a, int group, int num);
// Worth a map of its own: a town or route, or a cave / building with a floor read.
bool pd_area_worth(const struct pd_area* a);
// The AREA map is what that floor opens on: an indoor floor bigger than the screen.
bool pd_area_opens_on(const struct pd_area* a, int group, int num);

// Map (group, num) drawn whole, a metatile 16 x 16 pixels, both layers, in its tilesets' palettes; undefined squares
// black. A malloc'd 0xRRGGBB picture (*w x *h) the caller frees, NULL when it can't be read.
uint32_t* pd_area_render(const struct pd_game* g, const struct pd_area_tables* t, int group, int num, int* w, int* h);

// [px] (w x h) [f] times smaller, each pixel the average of its f x f block (the HUD minimap's floor: a metatile 4
// pixels). A malloc'd picture the caller frees, NULL if out of memory.
uint32_t* pd_area_shrink(const uint32_t* px, int w, int h, int f, int* outW, int* outH);

// The item balls, then the hidden items, of map (group, num).
struct pd_area_marker {
    bool hidden;
    int x, y, item;
    int flag; // the event flag the game sets once it's taken, 0 = unknown
};
#define PD_AREA_MAX_MARKERS 128
int pd_area_markers(const struct pd_game* g, const struct pd_area_tables* t, int group, int num,
                    struct pd_area_marker* out, int cap);
// The save has taken it (its flag is set); a marker without a flag, or no save read yet, never is.
bool pd_area_marker_taken(const struct pd_area_marker* m, const struct pd_snapshot* s);
// One of them is still there: a flag that isn't set (no save read = none).
bool pd_area_markers_left(const struct pd_area_marker* m, int n, const struct pd_snapshot* s);
// The marker nearest the point (tiles from the map's corner, a marker in its tile's middle) within [radius] tiles (the
// app's 0.75), -1 if none.
int pd_area_marker_hit(const struct pd_area_marker* m, int n, float tileX, float tileY, float radius);

#endif
