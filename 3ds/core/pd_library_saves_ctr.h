// SAVE EDITOR, TRADE SAVES, MISSING and COLLECTION on a 3DS game's save (pd_ctr_save.c), behind pd_library_saves_ds.h's
// calls: each lib_dsed_* call hands over to its lib_ctred_* twin here when the side in use is a 3DS save. Only on a host
// that reads those carts (pd_library_host.ctr_cart: Linux, Windows, Mac). Sun to Ultra Moon open to be looked at.
#ifndef PD_LIBRARY_SAVES_CTR_H
#define PD_LIBRARY_SAVES_CTR_H

#include "pd_library_saves_ds.h"

// The side lib_dsed_use picked holds a 3DS save; whether both do.
bool lib_ctred_open(void);
bool lib_ctred_both(void);
bool lib_ctred_game(const struct pd_library_game* g);
bool lib_ctred_editable(const struct pd_library* l, const struct pd_library_game* g);
bool lib_ctred_alola(const struct pd_library_game* g); // Sun to Ultra Moon: looked at, never traded with
const char* lib_ctred_load(struct pd_library* l, int game);
void lib_ctred_close(void);
const char* lib_ctred_look_only(void);

const struct lib_ds_traits* lib_ctred_traits(void);
int lib_ctred_boxes(void);
int lib_ctred_current_box(void);
int lib_ctred_party_count(void);
int lib_ctred_box_count(int box);
void lib_ctred_box_name(int box, char* out, size_t len);
bool lib_ctred_mon(int at, struct lib_ds_view* out);
const uint32_t* lib_ctred_icon(int at);
void lib_ctred_draw_mon(struct pd_canvas* c, int at, int x, int y, bool faded);
void lib_ctred_draw_species(struct pd_canvas* c, int species, bool egg, int x, int y, int scale);
const char* lib_ctred_move(int from, int to);
const char* lib_ctred_release(int at);

const char* lib_ctred_page_editable(int at);
const char* lib_ctred_item_own(int item);
bool lib_ctred_set_mon(int at, struct pd_set_mon* out);
const char* lib_ctred_reroll(int at, int nature, int shiny, int gender, int ability);
void* lib_ctred_keep(void);
void lib_ctred_restore(void* kept, bool put);
bool lib_ctred_page(int at, struct lib_ds_page* out);
const char* lib_ctred_set_level(int at, int level);
const char* lib_ctred_set_friendship(int at, int value);
const char* lib_ctred_set_ivs(int at, const int ivs[6]);
const char* lib_ctred_set_evs(int at, const int evs[6]);
const char* lib_ctred_set_nature(int at, int nature);
int lib_ctred_holdable(uint16_t* items, int max);
const char* lib_ctred_set_item(int at, int item);
bool lib_ctred_is_mail(int item);
const char* lib_ctred_set_nickname(int at, const char* utf8);
const char* lib_ctred_flip(int at, bool gender, bool shiny, bool ability);
const char* lib_ctred_ability_name(int ability);
int lib_ctred_learnable(int at, uint16_t* out, int max);
const char* lib_ctred_move_name(int move);
const char* lib_ctred_set_moves(int at, const int* moves, int count);

int lib_ctred_pockets(void);
const char* lib_ctred_pocket_name(int p);
int lib_ctred_stacks(int p, int* items, int* counts, int max);
int lib_ctred_stack_most(int p, int item);
const char* lib_ctred_stays(int p, int item);
const char* lib_ctred_set_count(int p, int index, int count);
int lib_ctred_addable(int p, uint16_t* items, int max);
const char* lib_ctred_add(int p, int item, int count);
bool lib_ctred_pocket_full(int p);
const char* lib_ctred_item_name(int item, char* buf, size_t len);
void lib_ctred_draw_bag_top(struct pd_canvas* c, int p, int row, const char* hint);

long lib_ctred_money(void);
const char* lib_ctred_set_money(long money);
const char* lib_ctred_rename_box(int box, const char* utf8);
void lib_ctred_sort_box(int box, int by);
void lib_ctred_dex(int* seen, int* caught, int* total);
void lib_ctred_mark_all(bool caught);
int lib_ctred_register_owned(void);
bool lib_ctred_changed(void);
bool lib_ctred_journey(struct pd_journey* out);
void lib_ctred_revert(void);
const char* lib_ctred_build(uint8_t** out, size_t* len);
void lib_ctred_written(const uint8_t* bytes, size_t len);

const char* lib_ctred_species_text(int species);
void lib_ctred_draw_top(struct pd_canvas* c, int at, bool trainer, const char* hint);
void lib_ctred_draw_trade_side(struct pd_canvas* c, int at, int x, int y, int w, int h, const char* heading);

// Between the two sides (Gen6Trade): the reasons that name a game are already in the menus' language.
const char* lib_ctred_trade_check(int atA, int atB, int* intoA, int* intoB);
const char* lib_ctred_trade(int atA, int atB, bool evolve);
const char* lib_ctred_trade_back_check(int home, int at, int* into);
const char* lib_ctred_trade_back(int home, int at, int* into);
int lib_ctred_missing_list(struct pd_missing* out, int max);
bool lib_ctred_missing_add(struct pd_library* l, int game, struct pd_missing* list, int n, int source);

#endif
