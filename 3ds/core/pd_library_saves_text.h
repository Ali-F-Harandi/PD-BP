// SETS AS TEXT AND CHECK in the save editor: pd_set_text.c on the save it has open, a GBA one (pd_save.c) or, through
// pd_library_saves_ds.h, a DS or Game Boy one.
#ifndef PD_LIBRARY_SAVES_TEXT_H
#define PD_LIBRARY_SAVES_TEXT_H

#include "pd_set_text.h"

struct pd_game;
struct pd_save;

// [gba] NULL = lib_dsed_*'s save. The Pokémon at [at] as the text and CHECK see one; false = none there.
bool lib_set_mon(const struct pd_save* gba, const struct pd_game* names, int at, struct pd_set_mon* out);
// pd_set_paste on it.
const char* lib_set_paste(struct pd_save* gba, const struct pd_game* names, int at, const char* text, bool apply, struct pd_set_lines* out,
                          int* changes);

#endif
