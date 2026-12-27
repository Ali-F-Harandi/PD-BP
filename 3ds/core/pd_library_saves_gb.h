// SAVE EDITOR, TRADE SAVES, MISSING and COLLECTION on a Game Boy save (pd_save_gb.c), behind pd_library_saves_ds.h's calls:
// each lib_dsed_* call asks lib_gbed_open() and hands over to its lib_gbed_* twin here when the side in use is a Game Boy
// save, so the pages are the DS saves' (what a Game Boy Pokémon hasn't is left out by lib_dsed_traits).
#ifndef PD_LIBRARY_SAVES_GB_H
#define PD_LIBRARY_SAVES_GB_H

#include "pd_library_saves_ds.h"

// The side lib_dsed_use picked holds a Game Boy save; whether both do.
bool lib_gbed_open(void);
bool lib_gbed_both(void);
bool lib_gbed_game(const struct pd_library_game* g); // a Game Boy or Color game
bool lib_gbed_editable(const struct pd_library_game* g);
const char* lib_gbed_load(struct pd_library* l, int game);
void lib_gbed_close(void);

const struct lib_ds_traits* lib_gbed_traits(void);
int lib_gbed_boxes(void);
int lib_gbed_current_box(void);
int lib_gbed_party_count(void);
int lib_gbed_box_count(int box);
void lib_gbed_box_name(int box, char* out, size_t len);
bool lib_gbed_mon(int at, struct lib_ds_view* out);
void lib_gbed_draw_mon(struct pd_canvas* c, int at, int x, int y, bool faded);
// A species' party icon, 16 x 16 ARGB; NULL = none. For COLLECTION, which keeps it past the save.
const uint32_t* lib_gbed_icon(int species, bool egg);
void lib_gbed_draw_icon(struct pd_canvas* c, const uint32_t* px, int x, int y, int scale, bool faded);
const char* lib_gbed_move(int from, int to);
const char* lib_gbed_release(int at);
const char* lib_gbed_page_editable(int at);
const char* lib_gbed_item_own(int item);
bool lib_gbed_set_mon(int at, struct pd_set_mon* out);
const char* lib_gbed_reroll(int at, int nature, int shiny, int gender, int ability);
void* lib_gbed_keep(void);
void lib_gbed_restore(void* kept, bool put);
bool lib_gbed_page(int at, struct lib_ds_page* out);
const char* lib_gbed_set_level(int at, int level);
const char* lib_gbed_set_friendship(int at, int value);
const char* lib_gbed_set_ivs(int at, const int ivs[6]);
const char* lib_gbed_set_evs(int at, const int evs[6]);
int lib_gbed_holdable(uint16_t* items, int max);
const char* lib_gbed_set_item(int at, int item);
bool lib_gbed_is_mail(int item);
const char* lib_gbed_set_nickname(int at, const char* utf8);
const char* lib_gbed_flip(int at, bool gender, bool shiny);
int lib_gbed_learnable(int at, uint16_t* out, int max);
const char* lib_gbed_move_name(int move);
const char* lib_gbed_set_moves(int at, const int* moves, int count);
int lib_gbed_pockets(void);
const char* lib_gbed_pocket_name(int p);
int lib_gbed_stacks(int p, int* items, int* counts, int max);
int lib_gbed_stack_most(int p, int item);
const char* lib_gbed_stays(int p, int item);
const char* lib_gbed_set_count(int p, int index, int count);
int lib_gbed_addable(int p, uint16_t* items, int max);
const char* lib_gbed_add(int p, int item, int count);
bool lib_gbed_pocket_full(int p);
const char* lib_gbed_item_name(int item, char* buf, size_t len);
void lib_gbed_draw_bag_top(struct pd_canvas* c, int p, int row, const char* hint);
long lib_gbed_money(void);
const char* lib_gbed_set_money(long money);
const char* lib_gbed_rename_box(int box, const char* utf8);
void lib_gbed_sort_box(int box, int by);
void lib_gbed_dex(int* seen, int* caught, int* total);
void lib_gbed_mark_all(bool caught);
int lib_gbed_register_owned(void);
bool lib_gbed_changed(void);
struct pd_journey;
bool lib_gbed_journey(struct pd_journey* out);
void lib_gbed_revert(void);
const char* lib_gbed_build(uint8_t** out, size_t* len);
void lib_gbed_written(const uint8_t* bytes, size_t len);
const char* lib_gbed_species_text(int species);
void lib_gbed_draw_top(struct pd_canvas* c, int at, bool trainer, const char* hint);
void lib_gbed_draw_trade_side(struct pd_canvas* c, int at, int x, int y, int w, int h, const char* heading);
const char* lib_gbed_trade_check(int atA, int atB, int* intoA, int* intoB);
const char* lib_gbed_trade(int atA, int atB, bool evolve);
const char* lib_gbed_trade_back_check(int home, int at, int* into);
const char* lib_gbed_trade_back(int home, int at, int* into);
int lib_gbed_missing_list(struct pd_missing* out, int max);
bool lib_gbed_missing_add(struct pd_library* l, int game, struct pd_missing* list, int n, int source);

#endif
