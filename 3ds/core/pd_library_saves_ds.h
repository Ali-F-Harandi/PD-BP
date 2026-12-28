// SAVE EDITOR on a DS game's save (the desktop's TOOLS; pd_library_saves.c hands its open save over to this file):
// HeartGold / SoulSilver, Platinum, Diamond / Pearl, Black / White and their sequels, as the app's Gen4Save /
// Gen5SaveEditor read them. Its party and boxes (a Pokémon picked up and put down by the PC's rules, released) and the
// trainer's money; names and icons from the game's own cart. A Pokémon's page, the bag and the Pokédex are the app's
// alone for now.
#ifndef PD_LIBRARY_SAVES_DS_H
#define PD_LIBRARY_SAVES_DS_H

#include <stdbool.h>
#include <stddef.h>
#include <stdint.h>

#include "pd_library.h"

struct pd_canvas;

// A game whose save this editor opens: a retail DS cart it reads, on a host that hands DS saves over (dsSaves).
bool lib_dsed_editable(const struct pd_library* l, const struct pd_library_game* g);
// A Game Boy save (pd_library_saves_gb.c), on every host, and a 3DS game's (pd_library_saves_ctr.c) answer every call here
// too: which of a page's rows its Pokémon have, how many places a box has, how far its numbers go.
struct lib_ds_traits {
    bool dvs;        // DVs and stat experience where the DS games have IVs and EVs; HP's DV follows from the others
    int boxSlots, ivMax, evMax, evTotal; // evTotal 0 = each stat on its own
    bool nature, ability, gender, shiny, friendship, item, boxNames;
    bool oneSpecial; // Gen 1: Sp. Atk and Sp. Def are one
    long moneyMost;  // 0 = 999999
    int nicknameMost, boxNameMost; // letters, 0 = the usual 10 and 8
};
const struct lib_ds_traits* lib_dsed_traits(void);
// Why nothing in the open save can be changed (Sun, Moon and the Ultra games), NULL = it can.
const char* lib_dsed_look_only(void);
// Reads [game]'s save; NULL = open, else why not.
const char* lib_dsed_load(struct pd_library* l, int game);
// The game's cart for names and icons (after LOADING has shown: it reads a few KB of the cart).
void lib_dsed_cart(struct pd_library* l, int game);
void lib_dsed_close(void);
// TRADE SAVES opens two: which side the calls here act on (0 the editor's), and both closed.
void lib_dsed_use(int side);
int lib_dsed_using(void);
void lib_dsed_close_all(void);
// TRADE SAVES' DS trades, between side 0's place [atA] and side 1's [atB] (one may be empty): whether they can (the two
// saves one generation, the games having what's held), what each would evolve into (0 none), and the trade itself.
bool lib_dsed_can_link(void);
const char* lib_dsed_trade_check(int atA, int atB, int* intoA, int* intoB);
const char* lib_dsed_trade(int atA, int atB, bool evolve);
// TRADE AND BACK between DS saves: whether side [home]'s Pokémon at [at] can make the trip (and what it becomes), and the trip.
const char* lib_dsed_trade_back_check(int home, int at, int* into);
const char* lib_dsed_trade_back(int home, int at, int* into);
// MISSING on a DS save (side 0): its Pokédex's gaps (the regional one until the National, in its order), then each other
// DS save of [game] read into side 1 for the Pokémon that would fill them (closed again after). False: it couldn't be read.
struct pd_missing;
int lib_dsed_missing_list(struct pd_missing* out, int max);
bool lib_dsed_missing_add(struct pd_library* l, int game, struct pd_missing* list, int n, int source);
// A species' name by the side in use's cart.
const char* lib_dsed_species_text(int species);
// TRADE SAVES' top screen: side [side]'s pick at [at] in a window.
void lib_dsed_draw_trade_side(struct pd_canvas* c, int side, int at, int x, int y, int w, int h, const char* heading);

int lib_dsed_boxes(void);
int lib_dsed_current_box(void);
int lib_dsed_party_count(void);
int lib_dsed_box_count(int box);
void lib_dsed_box_name(int box, char* out, size_t len);

// What a place holds (an `at`, pd_save.h's PD_AT_PARTY / PD_AT_BOX).
struct lib_ds_view {
    bool egg;
    int species, level;
    char name[40];
};
bool lib_dsed_mon(int at, struct lib_ds_view* out);
// A species' own icon, [scale] times 32 x 32.
void lib_dsed_draw_species(struct pd_canvas* c, int species, bool egg, int x, int y, int scale);
void lib_dsed_draw_mon(struct pd_canvas* c, int at, int x, int y, bool faded);
// The icon of the Pokémon at [at] of a DS or 3DS save, 32 x 32 (NULL: none, and always on a Game Boy save), until the next call; and
// one drawn.
const uint32_t* lib_dsed_icon(int at);
void lib_dsed_draw_icon(struct pd_canvas* c, const uint32_t* px, int x, int y);
// The Pokémon at [from] put at [to], the PC's way: NULL = done, else why not.
const char* lib_dsed_move(int from, int to);
const char* lib_dsed_release(int at);
// A Pokémon's page on a DS save: LEVEL (from the level the file had, up to 100), FRIENDSHIP, IVs and EVs, by Gen4Save's
// rules. lib_dsed_page_editable says why one can't be (an egg, nothing there), else NULL.
struct lib_ds_page {
    int level, levelMin, friendship, nature, heldItem, ivs[6], evs[6], moves[4];
    int gender;                    // 0 male, 1 female, 2 none
    bool own, shiny, bothGenders;  // caught by this trainer; shiny; a species that can be either
    int ability, otherAbility;     // its ability, and the one its other slot would give (0 none: one ability, or hidden)
    char nickname[40]; // up to 12 letters
};
const char* lib_dsed_page_editable(int at);
bool lib_dsed_page(int at, struct lib_ds_page* out);
const char* lib_dsed_set_level(int at, int level);
const char* lib_dsed_set_friendship(int at, int value);
const char* lib_dsed_set_ivs(int at, const int ivs[6]);
const char* lib_dsed_set_evs(int at, const int evs[6]);
const char* lib_dsed_set_nature(int at, int nature);
// ITEM: what may be given (one of each item the bag holds outside the key items, mail and HMs), and the give / take.
int lib_dsed_holdable(uint16_t* items, int max);
const char* lib_dsed_set_item(int at, int item);
bool lib_dsed_is_mail(int item);
const char* lib_dsed_set_nickname(int at, const char* utf8);
// GENDER / SHINY / ABILITY flipped (a new personality keeping the rest), an ability's name.
const char* lib_dsed_flip(int at, bool gender, bool shiny, bool ability);
const char* lib_dsed_ability_name(int ability);
// SETS AS TEXT AND CHECK (pd_set_text.h): the Pokémon at [at] as they see one, eggs too; a new personality (or DVs) with what's
// asked, -1 = keep; the edits so far kept and put back.
struct pd_set_mon;
const char* lib_dsed_item_own(int item); // the game's name for it, NULL = none by that number
bool lib_dsed_set_mon(int at, struct pd_set_mon* out);
const char* lib_dsed_reroll(int at, int nature, int shiny, int gender, int ability);
void* lib_dsed_keep(void);
void lib_dsed_restore(void* kept, bool put);
// MOVES: what it could learn by the cart (its level-up moves to now and its machines, what it evolved from too), a move's
// name, and its moves set (the cart's PP for a new one).
int lib_dsed_learnable(int at, uint16_t* out, int max);
const char* lib_dsed_move_name(int move);
const char* lib_dsed_set_moves(int at, const int* moves, int count);

// BAG: pocket [p] of the bag screen's (0 .. lib_dsed_pockets() - 1), its stacks, a stack's most (0 = it stays).
#define LIB_DS_BAG_MAX 430 // a pocket's most slots (the 3DS games' ITEMS)
int lib_dsed_pockets(void);
const char* lib_dsed_pocket_name(int p);
int lib_dsed_stacks(int p, int* items, int* counts, int max);
int lib_dsed_stack_most(int p, int item);
const char* lib_dsed_stays(int p, int item); // why a stack that stays does; NULL = it can change
const char* lib_dsed_set_count(int p, int index, int count);
// ADD AN ITEM: the items the cart files in pocket [p] that it doesn't hold yet (no key items or HMs), in id order; the
// most a new stack holds; the add itself (NULL or why not).
int lib_dsed_addable(int p, uint16_t* items, int max);
int lib_dsed_add_most(int p, int item);
const char* lib_dsed_add(int p, int item, int count);
// The pocket has no free slot left.
bool lib_dsed_pocket_full(int p);
const char* lib_dsed_item_name(int item, char* buf, size_t len);
// BAG's top screen: the stack on [row] of pocket [p].
void lib_dsed_draw_bag_top(struct pd_canvas* c, int p, int row, const char* hint);

long lib_dsed_money(void);
const char* lib_dsed_set_money(long money);
// BOX's menu: a box's new name, a box sorted (0 Pokédex number, 1 level, 2 name).
const char* lib_dsed_rename_box(int box, const char* utf8);
void lib_dsed_sort_box(int box, int by);
// TRAINER's POKéDEX: seen / caught / how many the Pokédex has; REGISTER (how many registered).
void lib_dsed_dex(int* seen, int* caught, int* total);
// The Pokédex the save lists now: National (true) or the regional one; its counts over the species it lists.
bool lib_dsed_dex_listed(int* seen, int* caught, int* total);
// ALL SEEN / ALL CAUGHT over the listed species.
void lib_dsed_mark_all(bool caught);
int lib_dsed_register_owned(void);

bool lib_dsed_changed(void);
// JOURNEY (pd_library_saves_journey.h): what the save remembers of the way; false = none open. After a flag of it was cleared: the
// save counts as changed.
struct pd_journey;
bool lib_dsed_journey(struct pd_journey* out);
void lib_dsed_touched(void);
// WONDER CARDS (pd_gifts.h) of the open DS save, for its cart: false = none of it to show (a Game Boy save, no cart, a hack that
// moved them). A gift's name as the cart writes it.
struct pd_gift;
struct pd_gifts;
bool lib_dsed_gifts(struct pd_gifts* out);
const char* lib_dsed_gift_text(const struct pd_gift* g, char* buf, size_t len);
// MEMORY LINK (pd_memory_link.h) of the open Black 2 / White 2 save: false = it has none (another game, or a cart without the
// MEMORY LIST). [damaged]: the save's block isn't sound, so there's nothing to link to.
struct lib_ds_link {
    bool damaged, open[8];
    char title[8][96], hint[8][256];
    char names[3][32]; // the trainers linked so far, none twice ("" past them)
};
bool lib_dsed_link(struct lib_ds_link* out);
// What linking [game]'s save (a Black / White one, only read) would bring; NULL = [out] is it, else why it can't. Then the link done.
struct pd_link_plan;
const char* lib_dsed_link_plan(struct pd_library* l, int game, struct pd_link_plan* out);
void lib_dsed_link_apply(const struct pd_link_plan* plan);
// Back to the save as it was read (or last written).
void lib_dsed_revert(void);
// The whole file with the edits in it, the game's way (allocated: free it).
const char* lib_dsed_build(uint8_t** out, size_t* len);
// What was written is the save now.
void lib_dsed_written(const uint8_t* bytes, size_t len);

// The top screen: the Pokémon at [at] (with the player and money beside it), or the trainer; [hint] its help bar.
void lib_dsed_draw_top(struct pd_canvas* c, int at, bool trainer, const char* hint);

#endif
