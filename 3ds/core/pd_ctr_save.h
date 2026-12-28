// The save of a 3DS game (X, Y, Omega Ruby, Alpha Sapphire; Sun, Moon, Ultra Sun and Ultra Moon to look at), read and written:
// the app's Gen6SaveFile / Gen6BoxMon / Gen6GameData / Gen6SaveEditor / Gen6Trade (companion/data/save/), ported. Keep in sync.
//
// - One copy, no older one for the game to fall back to: a wrong byte is a lost save. Only the changed blocks' checksums are
//   written again. Sun and later sign theirs, so every change there is refused and pd_ctr_build answers why.
// - What the cart knows (names, base stats, learnsets, machines, evolutions, item pockets) comes from the host, which has the
//   cart's reader (linux/n3ds/cart.cpp): struct pd_ctr_cart.
#ifndef PD_CTR_SAVE_H
#define PD_CTR_SAVE_H

#include <stdbool.h>
#include <stddef.h>
#include <stdint.h>

#ifdef __cplusplus
extern "C" {
#endif

#define PD_CTR_BOX_SLOTS 30
#define PD_CTR_RECORD 0xE8
#define PD_CTR_PARTY_RECORD 0x104
#define PD_CTR_MOST 0x76000 // the longest save's length
#define PD_CTR_NAME 48
#define PD_CTR_MOVES 1024
#define PD_CTR_EV_MAX 252

enum pd_ctr_kind { PD_CTR_XY, PD_CTR_ORAS, PD_CTR_SM, PD_CTR_USUM, PD_CTR_KINDS };

struct pd_ctr_layout {
    enum pd_ctr_kind kind;
    const char* label;
    int size, generation;
    int trainer, nameAt, languageAt, party, boxes, boxCount, boxNames, currentBoxAt, dex, dexOwned, money, badgesAt, playTime, lastSpecies;
    int signatureBlock; // -1 = none
};
const struct pd_ctr_layout* pd_ctr_layout_of(enum pd_ctr_kind kind);
// By the cart's title id: false for one whose saves aren't opened (X / Y Legacy's: no save of one has been checked).
bool pd_ctr_kind_of(uint64_t titleId, enum pd_ctr_kind* out);

struct pd_ctr_personal {
    uint8_t stats[6]; // HP, Attack, Defense, Speed, Sp. Atk, Sp. Def
    uint8_t genderRatio, growth, abilities[3], formCount, friendship, machines[16];
    uint16_t formRecords; // the first of its other forms' records, 0 = they share this one
};
struct pd_ctr_level_move { uint16_t level, move; };
struct pd_ctr_evolution { uint16_t method, argument, species; int16_t form; }; // [form] -1 = the one it has

// A 3DS cart's tables, filled by the host and freed by pd_ctr_cart_free: every pointer is malloc'ed, the names one block of
// 0-ended strings with an offset each. A list by personal record is [xAt[r], xAt[r + 1]).
struct pd_ctr_names { int count; char* text; uint32_t* at; };
struct pd_ctr_cart {
    enum pd_ctr_kind kind;
    struct pd_ctr_names species, moves, items, abilities;
    int records, movePps, machines, formRows, pocketCount;
    struct pd_ctr_personal* personal;
    uint32_t *levelAt, *evoAt;      // records + 1 each
    struct pd_ctr_level_move* levelUp;
    struct pd_ctr_evolution* evolutions;
    uint8_t* pp;                    // by move
    uint16_t *machineMoves, *machineItems;
    int8_t* pockets;                // by item, the cart's own number, -1 = none
    uint16_t (*forms)[2];           // the species whose forms the Pokédex keeps, each with how many, in the cart's order
    uint32_t (*icons)[1024];        // by personal record, 32 x 32 ARGB; the egg's last (iconCount - 1)
    int iconCount;
    uint8_t* hasIcon;               // iconCount
    uint16_t* before;               // each record's pre-evolution's (pd_ctr_cart_ready)
};
bool pd_ctr_cart_ready(struct pd_ctr_cart* c); // once filled; false = out of memory, or something is missing
void pd_ctr_cart_free(struct pd_ctr_cart* c);

int pd_ctr_record_of(const struct pd_ctr_cart* c, int species, int form);
const char* pd_ctr_species_name(const struct pd_ctr_cart* c, int species); // NULL = not in this game
const char* pd_ctr_move_name(const struct pd_ctr_cart* c, int move);
const char* pd_ctr_item_name(const struct pd_ctr_cart* c, int item);
const char* pd_ctr_ability_name(const struct pd_ctr_cart* c, int ability); // "" = none
int pd_ctr_base_pp(const struct pd_ctr_cart* c, int move);
int pd_ctr_abilities(const struct pd_ctr_cart* c, int species, int form, int out[2]); // how many: 1 or 2
int pd_ctr_hidden_ability(const struct pd_ctr_cart* c, int species, int form);
int pd_ctr_gender_ratio(const struct pd_ctr_cart* c, int species);
bool pd_ctr_both_genders(const struct pd_ctr_cart* c, int species);
uint32_t pd_ctr_exp_for(const struct pd_ctr_cart* c, int species, int level);
int pd_ctr_machine_move(const struct pd_ctr_cart* c, int item); // 0 = not a machine

struct pd_ctr_save {
    const struct pd_ctr_cart* cart;
    const struct pd_ctr_layout* l;
    uint8_t *d, *read; // the working copy, and the save as read
};

// One Pokémon: its record deciphered with its four parts in order, and a party one's own level, HP and stats.
struct pd_ctr_mon {
    uint8_t plain[PD_CTR_RECORD], raw[PD_CTR_RECORD];
    bool ok; // its checksum is right
    bool party;
    int partyLevel, hp, stats[6]; // HP, Attack, Defense, Speed, Sp. Atk, Sp. Def
};

// NULL on success, else why not (a line pd_tr knows).
const char* pd_ctr_parse(struct pd_ctr_save* s, const struct pd_ctr_cart* cart, const uint8_t* bytes, size_t len);
void pd_ctr_close(struct pd_ctr_save* s);
bool pd_ctr_writable(const struct pd_ctr_save* s);
bool pd_ctr_changed(const struct pd_ctr_save* s);
void pd_ctr_revert(struct pd_ctr_save* s);
void* pd_ctr_keep(const struct pd_ctr_save* s); // the edits so far; [put] puts them back, and either way they're freed
void pd_ctr_restore(struct pd_ctr_save* s, void* kept, bool put);
// The whole file with the edits, allocated, the changed blocks' checksums written again.
const char* pd_ctr_build(const struct pd_ctr_save* s, uint8_t** out, size_t* len);

// --- reading. A place is pd_save.h's `at`: PD_AT_PARTY(i), or PD_AT_BOX(box, slot) ---

void pd_ctr_trainer(const struct pd_ctr_save* s, char* out, size_t len);
void pd_ctr_trainer_id(const struct pd_ctr_save* s, char* out, size_t len); // as the game shows it: six digits in Alola
int pd_ctr_language(const struct pd_ctr_save* s);
int pd_ctr_version(const struct pd_ctr_save* s);
int pd_ctr_party_count(const struct pd_ctr_save* s);
int pd_ctr_boxes(const struct pd_ctr_save* s);
int pd_ctr_current_box(const struct pd_ctr_save* s);
int pd_ctr_box_count(const struct pd_ctr_save* s, int box);
void pd_ctr_box_name(const struct pd_ctr_save* s, int box, char* out, size_t len);
int pd_ctr_badges(const struct pd_ctr_save* s); // -1 = the game has none
int pd_ctr_hours(const struct pd_ctr_save* s);
int pd_ctr_minutes(const struct pd_ctr_save* s);
bool pd_ctr_mon(const struct pd_ctr_save* s, int at, struct pd_ctr_mon* out); // false = nothing there

void pd_ctm_read(const uint8_t record[PD_CTR_RECORD], struct pd_ctr_mon* out); // a record on its own
bool pd_ctm_empty(const struct pd_ctr_mon* m);
bool pd_ctm_bad(const struct pd_ctr_mon* m); // shown, never changed or moved
bool pd_ctm_egg(const struct pd_ctr_mon* m);
int pd_ctm_species(const struct pd_ctr_mon* m);
int pd_ctm_form(const struct pd_ctr_mon* m);
int pd_ctm_item(const struct pd_ctr_mon* m);
int pd_ctm_level(const struct pd_ctr_cart* c, const struct pd_ctr_mon* m); // a party one's is the game's own
uint32_t pd_ctm_exp(const struct pd_ctr_mon* m);
uint32_t pd_ctm_personality(const struct pd_ctr_mon* m);
int pd_ctm_ability(const struct pd_ctr_mon* m);
bool pd_ctm_hidden(const struct pd_ctr_mon* m); // it has its species' hidden ability
int pd_ctm_nature(const struct pd_ctr_mon* m);
int pd_ctm_gender(const struct pd_ctr_mon* m); // 0 male, 1 female, 2 none
int pd_ctm_friendship(const struct pd_ctr_mon* m);
int pd_ctm_move(const struct pd_ctr_mon* m, int i);
int pd_ctm_pp(const struct pd_ctr_cart* c, const struct pd_ctr_mon* m, int i, int* most);
void pd_ctm_ivs(const struct pd_ctr_mon* m, int out[6]);
void pd_ctm_evs(const struct pd_ctr_mon* m, int out[6]);
void pd_ctm_stats(const struct pd_ctr_cart* c, const struct pd_ctr_mon* m, int out[6]);
bool pd_ctm_shiny(const struct pd_ctr_mon* m);
int pd_ctm_version(const struct pd_ctr_mon* m);
int pd_ctm_met_level(const struct pd_ctr_mon* m);
bool pd_ctm_fateful(const struct pd_ctr_mon* m);
bool pd_ctm_from_older_game(const struct pd_ctr_mon* m); // its nature, gender and ability come from its personality there
void pd_ctm_nickname(const struct pd_ctr_mon* m, char* out, size_t len);
void pd_ctm_ot(const struct pd_ctr_mon* m, char* out, size_t len);
void pd_ctm_ot_id(const struct pd_ctr_mon* m, char* out, size_t len); // as its game shows it
bool pd_ctr_is_own(const struct pd_ctr_save* s, const struct pd_ctr_mon* m);

// --- edits (NULL = done, else why nothing changed) ---

const char* pd_ctr_move(struct pd_ctr_save* s, int from, int to);
const char* pd_ctr_release(struct pd_ctr_save* s, int at);
void pd_ctr_sort_box(struct pd_ctr_save* s, int box, int by); // 0 Pokédex number, 1 level, 2 name
const char* pd_ctr_rename_box(struct pd_ctr_save* s, int box, const char* utf8);
const char* pd_ctr_editable(const struct pd_ctr_save* s, int at);
int pd_ctr_level_as_read(const struct pd_ctr_save* s, int at);
const char* pd_ctr_set_level(struct pd_ctr_save* s, int at, int level);
const char* pd_ctr_set_ivs(struct pd_ctr_save* s, int at, const int ivs[6]);
const char* pd_ctr_set_evs(struct pd_ctr_save* s, int at, const int evs[6]);
const char* pd_ctr_set_friendship(struct pd_ctr_save* s, int at, int value);
int pd_ctr_nickname_max(const struct pd_ctr_save* s, int at);
const char* pd_ctr_set_nickname(struct pd_ctr_save* s, int at, const char* utf8);
// Each kept on its own; a change of shininess alone needs a new personality. The encryption constant never changes. -1 = keep;
// [ability]: which of the species' two.
const char* pd_ctr_reroll(struct pd_ctr_save* s, int at, int nature, int shiny, int gender, int ability);
// The moves it could know now (bit m of [out]): its level-up moves and machines, its earlier stages', and those it came with.
int pd_ctr_learnable(const struct pd_ctr_save* s, int at, uint8_t out[PD_CTR_MOVES / 8]);
const char* pd_ctr_set_moves(struct pd_ctr_save* s, int at, const int* moves, int n);
int pd_ctr_holdable(const struct pd_ctr_save* s, uint16_t* out, int max);
const char* pd_ctr_set_item(struct pd_ctr_save* s, int at, int item);

enum pd_ctr_pocket { PD_CTR_ITEMS, PD_CTR_MEDICINE, PD_CTR_TMHM, PD_CTR_BERRIES, PD_CTR_KEY, PD_CTR_POCKETS };
#define PD_CTR_STACKS 430
int pd_ctr_slots(const struct pd_ctr_save* s, enum pd_ctr_pocket p);
int pd_ctr_stacks(const struct pd_ctr_save* s, enum pd_ctr_pocket p, int* items, int* counts, int max);
int pd_ctr_stack_most(enum pd_ctr_pocket p, int item); // 0 = key items and HMs: they stay
const char* pd_ctr_set_count(struct pd_ctr_save* s, enum pd_ctr_pocket p, int index, int count);
int pd_ctr_addable(const struct pd_ctr_save* s, enum pd_ctr_pocket p, uint16_t* out, int max);
const char* pd_ctr_add(struct pd_ctr_save* s, enum pd_ctr_pocket p, int item, int count);

#define PD_CTR_MONEY 9999999L
long pd_ctr_money(const struct pd_ctr_save* s);
const char* pd_ctr_set_money(struct pd_ctr_save* s, long money);

bool pd_ctr_seen(const struct pd_ctr_save* s, int species);
bool pd_ctr_caught(const struct pd_ctr_save* s, int species);
void pd_ctr_dex(const struct pd_ctr_save* s, int* seen, int* caught, int* total);
const char* pd_ctr_register_owned(struct pd_ctr_save* s, int* marked);
const char* pd_ctr_mark_all(struct pd_ctr_save* s, bool caught);

// --- trades (Gen6Trade): between two X / Y / Omega Ruby / Alpha Sapphire saves ---

struct pd_ctr_side { struct pd_ctr_save* s; const char* label; };
const char* pd_ctr_link_blocker(const struct pd_ctr_side* a, const struct pd_ctr_side* b);
// Why [m] can't go to [to], NULL when it can (the link itself not looked at).
const char* pd_ctr_blocker(const struct pd_ctr_mon* m, const struct pd_ctr_side* to, char* buf, size_t len);
const char* pd_ctr_party_blocker(const struct pd_ctr_side* side, int at, char* buf, size_t len);
// What the trade turns it into, 0 = nothing ([partner]: the species it's traded for, 0 = none).
int pd_ctr_trade_evolution(const struct pd_ctr_side* to, const struct pd_ctr_mon* m, int partner);
// Either place may be empty (then the other's Pokémon goes there), not both.
const char* pd_ctr_trade_check(const struct pd_ctr_side* a, int atA, const struct pd_ctr_side* b, int atB, char* buf, size_t len);
const char* pd_ctr_trade(struct pd_ctr_side* a, int atA, struct pd_ctr_side* b, int atB, bool evolve, char* buf, size_t len);
const char* pd_ctr_trade_back_check(const struct pd_ctr_side* home, int at, const struct pd_ctr_side* partner, int* into, char* buf, size_t len);
const char* pd_ctr_trade_back(struct pd_ctr_side* home, int at, struct pd_ctr_side* partner, char* buf, size_t len);

// For JOURNEY (pd_journey.c): text of up to [n] UTF-16 characters at [src].
void pd_ctr_text(const uint8_t* src, int n, char* out, size_t len);

#ifdef __cplusplus
}
#endif
#endif
