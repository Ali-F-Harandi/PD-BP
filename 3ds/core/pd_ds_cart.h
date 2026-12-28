// A DS cart's names, icons and personal data for code that also reads saves with pd_ds_save.h (whose struct names
// pd_save_ds.h shares, so the two can't be in one file): pd_ds_art behind an opaque handle.
#ifndef PD_DS_CART_H
#define PD_DS_CART_H

#include <stdbool.h>
#include <stdint.h>

#include "pd_nds.h"

struct pd_ds_cart;

// The cart behind [read] for its header's game code; NULL when the code isn't a DS game the art knows or its files
// aren't there. Free with pd_ds_cart_close.
struct pd_ds_cart* pd_ds_cart_open(pd_nds_read_fn read, void* ctx, const char* code4);
void pd_ds_cart_close(struct pd_ds_cart* c);
// UTF-8 in the cart's casing, "" when unknown.
const char* pd_ds_cart_species(struct pd_ds_cart* c, int species);
const char* pd_ds_cart_move(struct pd_ds_cart* c, int move);
const char* pd_ds_cart_item(struct pd_ds_cart* c, int item);
// Icon frame 0, 32x32 0xAARRGGBB.
bool pd_ds_cart_icon(struct pd_ds_cart* c, int species, bool egg, uint32_t* out);
// The species' base stats (HP, Attack, Defense, Speed, Sp. Atk, Sp. Def: the personal record's first six bytes) and its
// growth rate (0-5); false when the cart's personal data can't be read.
bool pd_ds_cart_base(struct pd_ds_cart* c, int species, uint8_t base[6], int* growth);
// The same for form [form] of [species] (Rotom's, Deoxys's, the Gen 5 forms'): the form's own base stats, as the game's
// CalculateMonStats takes them; the species' where the cart has no record of the form's (or numbers its records its own way).
bool pd_ds_cart_base_form(struct pd_ds_cart* c, int species, int form, uint8_t base[6], int* growth);
// The item's field pocket as the cart files it: Gen 4 0 items, 1 medicine, 2 Poke Balls, 3 TMs / HMs, 4 berries, 5 mail,
// 6 battle items, 7 key items; Gen 5 0 items, 1 medicine, 2 TMs / HMs, 3 berries, 4 key items. -1 for an unused id or
// one that can't be read.
int pd_ds_cart_item_pocket(struct pd_ds_cart* c, int item);
// The species' two abilities by the personal record (the second 0 when it has one); false when unread.
bool pd_ds_cart_abilities(struct pd_ds_cart* c, int species, int out[2]);
// An ability's name in the cart's text ("" unknown).
const char* pd_ds_cart_ability(struct pd_ds_cart* c, int ability);
// Black 2 / White 2's MEMORY LIST (a [line] of its text file, pd_memory_link.h's PD_LINK_TITLE and PD_LINK_HINT on), its line breaks spaces ("" on the other carts).
void pd_ds_cart_memory(struct pd_ds_cart* c, int line, char* out, size_t len);
// GetMonEvolution with EVOCTX_TRADE: what [species] holding [heldItem] becomes when traded (for [partner] in Gen 5), 0
// none; [itemUsed] when the item goes with it. An Everstone stops it.
int pd_ds_cart_trade_evolution(struct pd_ds_cart* c, int species, int heldItem, int partner, bool* itemUsed);
// Gen 5's hidden ability of [species] (its personal record's third), 0 none.
int pd_ds_cart_hidden_ability(struct pd_ds_cart* c, int species);
// A move's PP (its move record's), 0 when it can't be read.
int pd_ds_cart_move_pp(struct pd_ds_cart* c, int move);
// What [species] (or what it evolved from) could know at [level]: its level-up moves to then, its machines and the
// tutors' moves (into [out], at most [max]); its count.
int pd_ds_cart_learnable(struct pd_ds_cart* c, int species, int level, uint16_t* out, int max);
// What [species] can have hatched with, its family's lists (into [out], at most [max]); its count, -1 when the cart's aren't read.
int pd_ds_cart_egg_moves(struct pd_ds_cart* c, int species, uint16_t* out, int max);
// The species' gender ratio (the personal record's: 0 always male, 254 always female, 255 genderless), -1 unknown.
int pd_ds_cart_gender_ratio(struct pd_ds_cart* c, int species);
// The species' number in the game's regional Pokédex (Johto, Sinnoh, Unova; Unova's VICTINI is 0), -1 when it isn't in
// it, -2 when the cart's list can't be read.
int pd_ds_cart_regional(struct pd_ds_cart* c, int species);

#endif
