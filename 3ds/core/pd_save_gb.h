// A Game Boy save file (Red, Blue, Yellow, Gold, Silver, Crystal: 32 KB of battery RAM) read and written the way the games'
// own save code does it: the app's GbSaveFile / GbGameData / GbSave / GbTrade (companion/data/save/), ported. Keep in sync.
//
// - Gen 1: one copy with an inverted sum, and a sum over each bank of six boxes and each box in it. The box the PC is on
//   lives in the main part; until the player first changes box the banks hold nothing.
// - Gen 2: two copies, each with a 16-bit sum; the game takes the first that adds up, so both are written the same.
// - What the cart knows (base stats, learnsets, machines, evolutions, item pockets) is read from its own ROM, found by
//   shape, not at an address.
// The Western retail carts the core knows, by SHA-1: a hack or a Japanese cart is refused, never read as retail.
#ifndef PD_SAVE_GB_H
#define PD_SAVE_GB_H

#include <stdbool.h>
#include <stddef.h>
#include <stdint.h>

#include "pd_game.h"

#define PD_GBS_SIZE 0x8000
#define PD_GBS_BOX_SLOTS 20
#define PD_GBS_PARTY 6
#define PD_GBS_NAME 11
#define PD_GBS_MAIL 0x2F
#define PD_GBS_BOX_NAME 9
#define PD_GBS_SPECIES 251
#define PD_GBS_LEARN_MAX 4096
#define PD_GBS_EGG_MAX 2048
#define PD_GBS_FLOORS 640

struct pd_gbs_layout;

// What a Game Boy cart knows that its saves don't.
struct pd_gbs_cart {
    const struct pd_gbs_layout* l;
    int gen, species, moves; // the last species (its National Dex number) and move
    bool yellow;             // its own Pikachu walks with the player
    char language;           // 'E', 'D', 'F', 'I', 'S'
    char code[5];            // GbCart's: APAE, BYTE...
    struct pd_game names;    // the names' tables (its ROM pointer isn't kept)
    uint8_t base[PD_GBS_SPECIES + 1][6];
    uint8_t growth[PD_GBS_SPECIES + 1], genders[PD_GBS_SPECIES + 1], types[PD_GBS_SPECIES + 1][2];
    uint8_t machineBits[PD_GBS_SPECIES + 1][8], machineMoves[64];
    int machines;
    uint8_t pp[252], pockets[256];
    struct { uint8_t species, method, item, into; } evos[320];
    int evoCount;
    uint16_t learnStart[PD_GBS_SPECIES + 2];
    struct { uint8_t level, move; } learn[PD_GBS_LEARN_MAX];
    // Gen 2's egg moves: a species' own are eggs[eggStart[s]] up to eggStart[s + 1]; [eggMoves] false = not found.
    bool eggMoves;
    uint16_t eggStart[PD_GBS_SPECIES + 2];
    uint8_t eggs[PD_GBS_EGG_MAX];
};

// Whether the ROM with this SHA-1 is a cart whose saves these files read.
bool pd_gbs_known(const char* sha1);
// Its tables out of its ROM (the whole file); false = not a cart it knows, or a table isn't where its shape says.
bool pd_gbs_cart_read(struct pd_gbs_cart* c, const char* sha1, const uint8_t* rom, size_t size);
bool pd_gbs_is_mail(const struct pd_gbs_cart* c, int item);
int pd_gbs_base_pp(const struct pd_gbs_cart* c, int move);
bool pd_gbs_both_genders(const struct pd_gbs_cart* c, int species);
const char* pd_gbs_species_name(const struct pd_gbs_cart* c, int species, char* buf, size_t len);

struct pd_gbs {
    const struct pd_gbs_cart* cart;
    uint8_t d[PD_GBS_SIZE], read[PD_GBS_SIZE]; // the working copy, and the save as read
    struct { uint32_t key; uint8_t level; } floors[PD_GBS_FLOORS]; // the level each Pokémon had in the file
    int floorCount;
};

// A Pokémon on its own: its party record (44 / 48 bytes; a box one's level and stats worked out), its names, the list's
// own species byte (0 = none, the egg's), and a party one's letter.
struct pd_gbm {
    uint8_t rec[48], ot[PD_GBS_NAME], nick[PD_GBS_NAME], mail[PD_GBS_MAIL];
    uint8_t listed;
    bool hasMail;
};

// NULL on success, else why not.
const char* pd_gbs_parse(struct pd_gbs* s, const struct pd_gbs_cart* cart, const uint8_t* bytes, size_t len);
// The file with the working copy in it, its sums and second copy made again, read back: [file] is the whole save as read
// (what follows the 32 KB stays). NULL on success.
const char* pd_gbs_build(const struct pd_gbs* s, uint8_t* file, size_t len);
bool pd_gbs_changed(const struct pd_gbs* s);
void pd_gbs_revert(struct pd_gbs* s);

// --- reading. A place is pd_save.h's `at`: PD_AT_PARTY(i), or PD_AT_BOX(box, slot) with 30 to a box (20 used here) ---

int pd_gbs_boxes(const struct pd_gbs* s);
int pd_gbs_party_count(const struct pd_gbs* s);
int pd_gbs_box_count(const struct pd_gbs* s, int box);
int pd_gbs_current_box(const struct pd_gbs* s);
bool pd_gbs_box_names(const struct pd_gbs* s); // Gen 2's boxes have names of their own
void pd_gbs_box_name(const struct pd_gbs* s, int box, char* out, size_t len);
void pd_gbs_trainer(const struct pd_gbs* s, char* out, size_t len);
int pd_gbs_trainer_id(const struct pd_gbs* s);
int pd_gbs_play_hours(const struct pd_gbs* s);
int pd_gbs_play_minutes(const struct pd_gbs* s);
int pd_gbs_badges(const struct pd_gbs* s);
bool pd_gbs_mon(const struct pd_gbs* s, int at, struct pd_gbm* out);

bool pd_gbm_egg(const struct pd_gbs_cart* c, const struct pd_gbm* m);
bool pd_gbm_bad(const struct pd_gbs_cart* c, const struct pd_gbm* m); // a glitch one: shown, never changed or moved
int pd_gbm_species(const struct pd_gbs_cart* c, const struct pd_gbm* m); // its National Dex number
int pd_gbm_level(const struct pd_gbs_cart* c, const struct pd_gbm* m);
int pd_gbm_item(const struct pd_gbs_cart* c, const struct pd_gbm* m);
int pd_gbm_friendship(const struct pd_gbs_cart* c, const struct pd_gbm* m);
int pd_gbm_move(const struct pd_gbs_cart* c, const struct pd_gbm* m, int i);
int pd_gbm_pp(const struct pd_gbs_cart* c, const struct pd_gbm* m, int i, int* most);
int pd_gbm_hp(const struct pd_gbs_cart* c, const struct pd_gbm* m);
int pd_gbm_ot_id(const struct pd_gbs_cart* c, const struct pd_gbm* m);
void pd_gbm_dvs(const struct pd_gbs_cart* c, const struct pd_gbm* m, int out[6]); // HP's from the others, Special in both
void pd_gbm_stat_exp(const struct pd_gbs_cart* c, const struct pd_gbm* m, int out[6]);
void pd_gbm_stats(const struct pd_gbs_cart* c, const struct pd_gbm* m, int out[6]);
bool pd_gbm_shiny(const struct pd_gbs_cart* c, const struct pd_gbm* m); // Gen 2's
int pd_gbm_gender(const struct pd_gbs_cart* c, const struct pd_gbm* m); // 0 male, 1 female, 2 none
void pd_gbm_nickname(const struct pd_gbs_cart* c, const struct pd_gbm* m, char* out, size_t len);
void pd_gbm_ot(const struct pd_gbs_cart* c, const struct pd_gbm* m, char* out, size_t len);
bool pd_gbs_is_own(const struct pd_gbs* s, const struct pd_gbm* m);

// --- edits (NULL = done, else why nothing changed) ---

const char* pd_gbs_move(struct pd_gbs* s, int from, int to);
const char* pd_gbs_release(struct pd_gbs* s, int at);
void pd_gbs_sort_box(struct pd_gbs* s, int box, int by); // 0 Pokédex number, 1 level, 2 name
const char* pd_gbs_rename_box(struct pd_gbs* s, int box, const char* utf8);
const char* pd_gbs_editable(const struct pd_gbs* s, int at);
int pd_gbs_level_as_read(const struct pd_gbs* s, int at);
const char* pd_gbs_set_level(struct pd_gbs* s, int at, int level);
const char* pd_gbs_set_dvs(struct pd_gbs* s, int at, const int dvs[6]);
const char* pd_gbs_set_stat_exp(struct pd_gbs* s, int at, const int exp[6]);
const char* pd_gbs_set_friendship(struct pd_gbs* s, int at, int value);
const char* pd_gbs_set_nickname(struct pd_gbs* s, int at, const char* utf8);
// Gen 2: the nearest DVs that give the shininess / gender asked for (-1 = keep) and leave the rest.
const char* pd_gbs_reroll(struct pd_gbs* s, int at, int shiny, int gender);
int pd_gbs_learnable(const struct pd_gbs_cart* c, int species, int level, uint8_t out[32]); // bit m; their count
// The moves a species can have hatched with, its earlier stages' too (bit m of out); false = this cart's aren't known.
bool pd_gbs_egg_moves(const struct pd_gbs_cart* c, int species, uint8_t out[32]);
uint32_t pd_gbm_exp(const struct pd_gbs_cart* c, const struct pd_gbm* m);
uint32_t pd_gbs_exp_for(const struct pd_gbs_cart* c, int species, int level);
const char* pd_gbs_set_moves(struct pd_gbs* s, int at, const int* moves, int n);
int pd_gbs_holdable(const struct pd_gbs* s, uint16_t* out, int max);
const char* pd_gbs_set_item(struct pd_gbs* s, int at, int item);

enum pd_gbs_pocket { PD_GBS_ITEMS, PD_GBS_BALLS, PD_GBS_KEY, PD_GBS_TMHM, PD_GBS_POCKETS };
int pd_gbs_pockets(const struct pd_gbs* s); // Gen 1 has the first alone
int pd_gbs_stacks(const struct pd_gbs* s, enum pd_gbs_pocket p, int* items, int* counts, int max);
int pd_gbs_slots(const struct pd_gbs* s, enum pd_gbs_pocket p);
int pd_gbs_stack_most(const struct pd_gbs* s, enum pd_gbs_pocket p, int item); // 0 = key items and HMs: they stay
const char* pd_gbs_set_count(struct pd_gbs* s, enum pd_gbs_pocket p, int index, int count);
int pd_gbs_addable(const struct pd_gbs* s, enum pd_gbs_pocket p, uint16_t* out, int max);
const char* pd_gbs_add(struct pd_gbs* s, enum pd_gbs_pocket p, int item, int count);
int pd_gbs_machine_move(const struct pd_gbs_cart* c, int item); // 0 = not a machine

long pd_gbs_money(const struct pd_gbs* s);
const char* pd_gbs_set_money(struct pd_gbs* s, long money);

bool pd_gbs_dex(const struct pd_gbs* s, int species, bool caught);

// For JOURNEY (pd_journey.c): where its flags are, a name's text, a Gen 1 index's National number, and a Day Care's Pokémon
// at [at] (its name, its trainer's, its box record): the level it was left at and the one its experience makes; false = none.
struct pd_gbs_places { int events, badges, firstUnown; };
void pd_gbs_places(const struct pd_gbs* s, struct pd_gbs_places* out);
void pd_gbs_text(const struct pd_gbs_cart* c, const uint8_t* src, int max, char* out, size_t len);
int pd_gbs_dex_of(int internal);
bool pd_gbs_left(const struct pd_gbs_cart* c, const uint8_t* at, int* species, int* level, int* now, char* name, size_t len);
int pd_gbs_register_owned(struct pd_gbs* s); // how many it marked
void pd_gbs_mark_all(struct pd_gbs* s, bool caught);

// --- trades (GbTrade): the same generation, or the Time Capsule between the two ---

struct pd_gbs_side { struct pd_gbs* s; const char* label; };
// Why [m] of [from] can't go to [to], NULL when it can.
const char* pd_gbs_blocker(const struct pd_gbs_side* from, const struct pd_gbm* m, const struct pd_gbs_side* to, char* buf, size_t len);
int pd_gbs_trade_evolution(const struct pd_gbs_side* to, const struct pd_gbs_cart* from, const struct pd_gbm* m); // 0 = none
const char* pd_gbs_trade_check(const struct pd_gbs_side* a, int atA, const struct pd_gbs_side* b, int atB, char* buf, size_t len);
const char* pd_gbs_trade(struct pd_gbs_side* a, int atA, struct pd_gbs_side* b, int atB, bool evolve, char* buf, size_t len);
// TRADE AND BACK: [home]'s Pokémon at [at] goes to [partner], evolves and comes back to its place; both put back if refused.
const char* pd_gbs_trade_back(struct pd_gbs_side* home, int at, struct pd_gbs_side* partner, char* buf, size_t len);

// --- one Pokémon outside any save, for the Vault: its party record, names and list byte (GbBoxMon.encode) ---

#define PD_GBM_GEN1 67
#define PD_GBM_GEN2 71
int pd_gbm_encode(const struct pd_gbs_cart* c, const struct pd_gbm* m, uint8_t* out); // how long it is
int pd_gbm_decode(const uint8_t* record, int len, struct pd_gbm* m);                  // its generation, 0 = not one
// Of a decoded one, whose generation needn't be the cart's.
int pd_gbm_national(int gen, const struct pd_gbm* m);
int pd_gbm_dv_word(int gen, const struct pd_gbm* m);
int pd_gbm_trainer(int gen, const struct pd_gbm* m);
bool pd_gbs_same_line(const struct pd_gbs_cart* c, int a, int b); // one can have evolved into the other
bool pd_gbs_links(const struct pd_gbs* s);                         // its Cable Club trades already
bool pd_gbs_time_capsule(const struct pd_gbs* s);                  // Gen 2: open
const char* pd_gbs_leaving_blocker(const struct pd_gbs_side* from, int at, char* buf, size_t len);
void pd_gbs_take_out(struct pd_gbs* s, int at);
bool pd_gbs_return_item(struct pd_gbs* s, int item); // back into the bag; false = no room
// [m], of generation [gen], from a save called [label] ([links], [capsule]: that save's own), made the record [to] takes; or why not.
const char* pd_gbs_arriving(int gen, bool links, bool capsule, const char* label, const struct pd_gbs_side* to, struct pd_gbm* m, char* buf, size_t len);
const char* pd_gbs_receive_blocker(const struct pd_gbs* s, const struct pd_gbm* m);
// At the end of [box]'s list (a box has no gaps): where, or PD_AT_NONE. [caught]: the Pokédex is told.
int pd_gbs_receive(struct pd_gbs* s, int box, const struct pd_gbm* m, bool caught);

#endif
