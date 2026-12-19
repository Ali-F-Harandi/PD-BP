// Game kits on the Linux, Windows and Switch versions (docs/plans/game-kits.md): a kit.toml read into the struct pd_config
// the core already reads a game with, its names from the player's own ROM. The app's GameKits / KitNode / KitText in C, over
// tables scripts/gen_gamedata.py writes (pd_kit_fields_gen.h): what a kit may set here is what this core reads. A value it
// doesn't read is passed over; a GBA kit it can't use says why. DS kits aren't read here. Reads only: a kit is addresses and
// numbers, checked like the app's, never code.
#ifndef PD_KIT_H
#define PD_KIT_H

#include <stdbool.h>
#include <stddef.h>
#include <stdint.h>

#include "pd_game.h"

// ---- The generated tables (pd_kit_fields_gen.h) ---------------------------------------------------------------------
enum pd_kit_field_kind {
    PD_KF_NUMBER, PD_KF_BOOL, PD_KF_TEXT,
    PD_KF_NAMED,      // a value by name (a layout, an enum), or a layout spelled out
    PD_KF_LIST,       // numbers; [none] = one element's size
    PD_KF_PAIRS,      // [[a, b], ...]; [none] = one pair's size
    PD_KF_POCKETS, PD_KF_ITEM_DESCS,
};
#define PD_KIT_NO_NONE 0x7FFFFFFF
struct pd_kit_field {
    const char* path;  // as a kit spells it, from [config]: "pokedex.entries"
    size_t off, size;  // in struct pd_config
    int kind;
    long long none;    // the app's "none" value, 0 here
    long long def;     // what the field is when nothing sets it: a number ...
    const void* ptr;   // ... or a pointer
};
struct pd_kit_base { const char* key; const struct pd_config* cfg; };
struct pd_kit_record { const char *name, *path; const struct pd_config* cfg; }; // cfg has the record at path
struct pd_kit_value { const char* name; const void* ptr; long long num; };
struct pd_kit_order { const char* name; int count; unsigned char pockets[PD_BAG_POCKETS_MAX]; };
extern const struct pd_kit_field pd_kit_fields[];   // each ends with a NULL name
extern const struct pd_kit_base pd_kit_bases[];
extern const struct pd_kit_record pd_kit_records[];
extern const struct pd_kit_value pd_kit_values[];
extern const struct pd_kit_order pd_kit_orders[];

// ---- A kit's own region map ([map]), which pd_map.c draws ------------------------------------------------------------
#define PD_KIT_SCREENS 8
struct pd_kit_map {
    bool firered; // FireRed's 30x20 text screens, else Emerald's 8bpp affine one
    uint32_t tiles, palette;
    // Emerald's: how each is packed, its size unpacked (PD_KIT_PLAIN only), the palette's place, the cursor grid's.
    int tilesPacking, tilemapPacking, tilesSize, tilemapSize, paletteColours, firstColour;
    uint32_t tilemap, grid;
    int gridW, gridH, gridX, gridY, gridNone;
    uint32_t boxes; // [names]' map sections: {x, y, w, h} first in each record
    int boxesStride, boxesFirst, boxesCount;
    // FireRed's (RomRegionMap.Places).
    uint32_t tilemaps[PD_KIT_SCREENS], grids[PD_KIT_SCREENS], names, corners, dims, regions;
    int tilemapCount, gridCount, regionsStart, first, sections;
};
enum { PD_KIT_LZ77, PD_KIT_SMOL, PD_KIT_PLAIN };

// ---- Reading one ----------------------------------------------------------------------------------------------------
// [features] off, a bit each (KitFeature's keys, in its order).
enum {
    PD_KIT_OFF_WILD = 1, PD_KIT_OFF_INSTANT_TEXT = 2, PD_KIT_OFF_REUSABLE_TMS = 4, PD_KIT_OFF_HM_FREE = 8, PD_KIT_OFF_EXP_SHARE = 16,
    PD_KIT_OFF_LEVEL_CAP = 32, PD_KIT_OFF_LOW_HP_BEEP = 64, PD_KIT_OFF_FIELD_POISON = 128, PD_KIT_OFF_POKEMON_CENTER = 256,
};
#define PD_KIT_WIDE_FIELDS 36 // KitWide.FIELDS
#define PD_KIT_TOML_MAX (256 * 1024)

struct pd_kit {
    struct pd_config cfg; // what the game is read with
    char id[65], name[260], title[260];
    int version;
    bool firered;         // [game] engine: FireRed's, else Emerald's
    const struct pd_config* base; // the built-in config it builds on, NULL = none
    char baseKey[64];
    bool ownGuide;        // its maker wrote a GUIDE: the base game's pages aren't this game's
    int shinyBelow;       // -1 = not said
    int plainMons, nationalSpecies; // [battle]: -1 = not said
    unsigned off;         // PD_KIT_OFF_*
    uint32_t wideBase;    // [wide]: the row EXPAND starts from (a CRC32), 0 = none
    bool wideSet[PD_KIT_WIDE_FIELDS];
    uint32_t wide[PD_KIT_WIDE_FIELDS];
    bool hasMap;
    struct pd_kit_map map;
    int passedOver;       // values this version has no use for
    void* own;            // the memory behind cfg's pointers (pd_kit_free)
};

// The game a kit is matched against. [sha1] (40 hex) may be ""; [code] the header's four letters.
struct pd_kit_rom {
    const uint8_t* rom;
    size_t size;
    const char* sha1;
    uint32_t crc32;
    const char* code;
};

// [toml] (a kit.toml, [len] bytes) for the game [r]: the kit, or NULL. [why] (256 bytes) says why a kit that can't be used
// can't, and is "" for a good kit that is just another game's. [named] (may be NULL, 260 bytes): the kit's name once read.
struct pd_kit* pd_kit_read(const char* toml, size_t len, const struct pd_kit_rom* r, char* why, char* named);
void pd_kit_free(struct pd_kit* k);
// Reads [g] with [k] from now on (pd_game_use's way): its config, names, look and map. [k] must outlive [g]'s use.
void pd_game_use_kit(struct pd_game* g, struct pd_kit* k);

#endif
