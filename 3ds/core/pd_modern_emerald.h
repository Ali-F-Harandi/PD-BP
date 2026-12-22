// Modern Emerald (resetes12's pokeemerald fork, v3.6): its types, type chart, stats and shiny odds follow choices its save
// keeps (MODERN TYPES, FAIRY TYPE, TYPE CHART, NEW STATS, SHINY CHANCE and the randomizer's types / chart), so they are read
// from the running save with each snapshot. The rules and the offsets are the app's ModernEmerald.kt: keep the two in step.
#ifndef PD_MODERN_EMERALD_H
#define PD_MODERN_EMERALD_H

#include <stdbool.h>
#include <stdint.h>

#include "pd_snapshot.h" // pd_read_fn

#define PD_MODERN_TYPES 19 // its type ids, FAIRY (18) included

struct pd_modern_settings {
    bool modernTypes, fairyTypes, modernChart, randomTypes, randomChart, newStats;
    bool chaos; // the randomizer draws again on every look: nothing can follow it, so the save's own types are shown
    uint32_t trainerId;
    uint8_t permutation[PD_MODERN_TYPES]; // sTypeEffectivenessList, with randomChart
    int shinyBelow;
};

// The settings of the save in the running game's memory, kept for the calls below; the defaults (its Classic preset) while its
// save blocks can't be read. Does nothing for another game. Returns its shiny check, 0 for another game.
int pd_modern_emerald_read(const struct pd_game* g, uint32_t saveBlock1, uint32_t saveBlock2, pd_read_fn read, void* ctx);
void pd_modern_emerald_use(const struct pd_modern_settings* s); // as if read (tests); NULL = the defaults

// false = another game, or a species / pair the tables don't hold: the caller goes on to the text's own.
bool pd_modern_emerald_types(const struct pd_game* g, int species, int* t1, int* t2);
bool pd_modern_emerald_pct(const struct pd_game* g, int atk, int def, int* pct);
bool pd_modern_emerald_new_stats(const struct pd_game* g); // NEW STATS on: the base stats' `_old` set is left alone

#endif
