// What a DS cart's Pokémon can have besides their level-up moves and machines: what they hatch with and what the game's tutors
// teach. The app's DsMoves (companion/data/DsMoves.kt has where each table is and why), ported: change both.
#ifndef PD_DS_MOVES_H
#define PD_DS_MOVES_H

#include <stdbool.h>
#include <stdint.h>

#include "pd_nds.h"

#define PD_DS_MOVES_SPECIES 650
#define PD_DS_MOVES_EGGS 32   // the most one species may list
#define PD_DS_MOVES_TUTORS 80 // the most pd_ds_moves_tutors gives

struct pd_ds_moves {
    bool eggsKnown, tutorsKnown;
    bool gen5;
    uint16_t (*eggs)[PD_DS_MOVES_EGGS]; // by species, 0 ends a list
    uint8_t* bits;                      // Gen 4's rows, [rowBytes] each from No.1's; NULL: only the special tutors
    int rowBytes, rows, tutorCount;     // Gen 5: tutorCount 0 (Black / White) or 60
    bool skips;                         // the egg and the Bad Egg have no row
    uint16_t tutors[60];
};

// Reads both from [nds] with its [personal] records; a table that isn't whole is left unknown.
void pd_ds_moves_open(struct pd_ds_moves* m, const struct pd_nds* nds, const struct pd_narc* personal, bool gen5);
void pd_ds_moves_close(struct pd_ds_moves* m);
// [species]' own egg moves, its family left out (0 ends them), or NULL: not read.
const uint16_t* pd_ds_moves_eggs(const struct pd_ds_moves* m, int species);
// The moves the tutors teach the Pokémon of personal record [record]: how many of them are in [out], -1 when not read.
int pd_ds_moves_tutors(const struct pd_ds_moves* m, const struct pd_narc* personal, int record, uint16_t out[PD_DS_MOVES_TUTORS]);

#endif
