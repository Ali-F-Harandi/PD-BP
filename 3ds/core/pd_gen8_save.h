// A Brilliant Diamond / Shining Pearl save (SaveData.bin), only ever read, for LOOK AT A SAVE (pd_library_view.c). The app's
// Gen8SaveFile, Gen8BoxMon and Gen8SaveData (companion/data/save/Gen8Save.kt), ported: keep them in step,
// 3ds/test/gen8_save_test.c compares the two. There's no writer here on purpose. The places are the format's as the community
// documents it, not yet held against a real save.
#ifndef PD_GEN8_SAVE_H
#define PD_GEN8_SAVE_H

#include <stdbool.h>
#include <stddef.h>
#include <stdint.h>

#include "pd_gen8_names_gen.h"
#include "pd_set_text.h"

#define PD_G8_FILE "SaveData.bin"  // what the games name it
#define PD_G8_MAX_BYTES 0xEF0A5    // longer than any update's: a picked file is read no further
#define PD_G8_BOXES 40
#define PD_G8_BOX_SLOTS 30
#define PD_G8_PARTY (-1)           // the party, where a box is asked for

struct pd_g8_save {
    const uint8_t* b; // the whole file, the caller's
    size_t len;
    const char* update; // "1.0" to "1.3"
    bool intact;        // the MD5 the game keeps of the file is right; the game calls one where it isn't damaged
    bool pearl;         // Shining Pearl's
    char trainer[48], id[8], time[16]; // "47:05"
    uint32_t tid, sid, money;
    int badges, party, currentBox;
    int seen, caught;
    bool national;
};

struct pd_g8_mon {
    bool empty, egg, badEgg, shiny, hatched;
    int species, form, item, ability, nature, statNature; // [statNature]: a mint's, what the stats go by
    int gender; // 0 male, 1 female, 2 none
    int level, friendship, pokerus, version, metLevel;
    int ivs[6], evs[6], stats[6], hp; // HP, Attack, Defense, Speed, Sp. Atk, Sp. Def; [stats] all 0 = the save has none
    int moves[4], pp[4], ppUps[4];
    uint32_t exp, tid, sid, personality;
    char nickname[48], ot[48], id[8]; // "" = none
};

// Whether a file this long can be one, before it's read.
bool pd_g8_size(long size);
// Reads [b] (kept, not copied, never changed). NULL, else why not, in the menus' language; it's good until the next call.
const char* pd_g8_open(struct pd_g8_save* s, const uint8_t* b, size_t len);
// The Pokémon at [slot] of [box] (or of the party). false = nothing there; a record that doesn't add up is a Bad Egg.
bool pd_g8_mon(const struct pd_g8_save* s, int box, int slot, struct pd_g8_mon* out);
int pd_g8_box_count(const struct pd_g8_save* s, int box);
// The player's name for the box, "" when it has none.
void pd_g8_box_name(const struct pd_g8_save* s, int box, char* out, size_t len);
// A pocket's items in the order the game sorts them, at most [max]; their count.
int pd_g8_pocket(const struct pd_g8_save* s, int pocket, int* items, int* counts, int max);

// English names; "" / "#n" where neither game has one.
const char* pd_g8_species_name(int species);
const char* pd_g8_move_name(int move);
const char* pd_g8_item_name(int item);
const char* pd_g8_ability_name(int ability, char* buf, size_t len);
// The game a Pokémon comes from, in capitals; "?" for a number no game has.
const char* pd_g8_game_name(int version);
// It as COPY AS TEXT writes it (pd_set_write).
void pd_g8_set_mon(const struct pd_g8_mon* m, struct pd_set_mon* out);

#endif
