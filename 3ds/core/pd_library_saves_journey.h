// JOURNEY in the save editor: pd_journey.c on the save it has open, a GBA one (pd_save.c) or, through pd_library_saves_ds.h, a
// DS or Game Boy one.
#ifndef PD_LIBRARY_SAVES_JOURNEY_H
#define PD_LIBRARY_SAVES_JOURNEY_H

#include "pd_journey.h"

struct pd_game;
struct pd_save;

// [gba] NULL = lib_dsed_*'s save. False = no page for it.
bool lib_journey_read(struct pd_save* gba, struct pd_journey* out);
// BRING BACK / PUT BACK on the save [j] was read from, which is read again after. NULL = done, else why not.
const char* lib_journey_bring_back(struct pd_save* gba, struct pd_journey* j, int once);
const char* lib_journey_put_back(struct pd_save* gba, struct pd_journey* j, int item);
// Names in the cart's own words.
const char* lib_journey_species(const struct pd_save* gba, const struct pd_game* names, int species, char* buf, size_t len);
const char* lib_journey_once(const struct pd_save* gba, const struct pd_game* names, const struct pd_journey* j, int once, char* buf, size_t len);
const char* lib_journey_item(const struct pd_save* gba, const struct pd_game* names, int item, char* buf, size_t len);

#endif
