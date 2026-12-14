// What the DS companion shows of a save's Pokemon, read from the player's own cart (HeartGold / SoulSilver USA,
// Platinum USA, Diamond / Pearl on Platinum's files; Black / White and their sequels): species, move and item names and the party icons. A port of
// NdsArt.readNames / monIcons (companion/data/NdsArt.kt). Nothing is bundled; each name table loads on first use.
#ifndef PD_DS_ART_H
#define PD_DS_ART_H

#include <stdbool.h>
#include <stdint.h>

#include "pd_nds.h"
#include "pd_save_ds.h"

#define PD_DS_ICON 32
#define PD_DS_ICON_CACHE 6
#define PD_DS_SPECIES_MAX 649

struct pd_ds_icon_slot {
    int key; // species, or -1 empty
    uint32_t px[PD_DS_ICON * PD_DS_ICON];
};

struct pd_ds_art {
    struct pd_nds nds;
    enum pd_ds_game game;
    bool gen5;
    int egg, iconBase; // the egg's icon number; the icon archive's first icon member
    struct pd_narc msg, icons;
    int bankSpecies, bankMoves, bankItems, bankPlaces;
    const uint16_t* placeOf; // the save's map header / zone -> its place-name line (0xFFFF none)
    int placeOfCount;
    const uint8_t* palIdx;
    uint32_t pal[16][16]; // the icon archive's NCLR rows, 0xAARRGGBB
    int palCount;
    struct pd_msg species, moves, items, places;
    bool loaded[4];
    struct pd_ds_icon_slot cache[PD_DS_ICON_CACHE];
    int cacheNext;
    struct pd_narc personal;
    bool personalOk;
    uint8_t growth[PD_DS_SPECIES_MAX + 1]; // per species: the growth rate (0..5), 0xFF = not read yet
};

// Finds the archives (reads a few KB). False for a cart this doesn't know. Header code from the cart; the game picks
// the files (SoulSilver = HeartGold's).
bool pd_ds_art_open(struct pd_ds_art* a, pd_nds_read_fn read, void* ctx, enum pd_ds_game game);
void pd_ds_art_close(struct pd_ds_art* a);

// The species' growth rate (the personal record's byte 0x13, Gen 5's 0x15: 0 medium fast, 1 erratic, 2 fluctuating, 3 medium slow, 4 fast,
// 5 slow), -1 when the cart's personal data can't be read. One small read the first time per species.
int pd_ds_growth(struct pd_ds_art* a, int species);

// A box Pokemon's level from its EXP and the species' growth rate (the same curves as Gen 3's); 0 when unknown.
int pd_ds_level_from_exp(struct pd_ds_art* a, int species, uint32_t exp);

// UTF-8, the cart's own casing; "" when the id has no line. Species 1..493 national (Gen 5: 1..649).
const char* pd_ds_species_name(struct pd_ds_art* a, int species);
const char* pd_ds_move_name(struct pd_ds_art* a, int move);
const char* pd_ds_item_name(struct pd_ds_art* a, int item);
// The place a save's map is in (pd_ds_save.savedMap: Gen 4's map header, Gen 5's zone), in the cart's words; "" when unknown.
const char* pd_ds_place_name(struct pd_ds_art* a, int map);

// The bytes the table at index t (0 species, 1 moves, 2 items, 3 places) holds in RAM, 0 until loaded.
uint32_t pd_ds_names_ram(const struct pd_ds_art* a, int t);

// Icon frame 0 as 32x32 0xAARRGGBB (transparent = 0), species national 1..493 (Gen 5: 1..649) or the egg. False when missing.
bool pd_ds_icon(struct pd_ds_art* a, int species, bool egg, uint32_t* out);

#endif
