// GAMEPLAY's portable ROM patches (the app's HmFree.kt and ExpShare.kt): NO HMS NEEDED and EXP SHARE.
#ifndef PD_QOL_H
#define PD_QOL_H

#include <stdbool.h>
#include <stddef.h>
#include <stdint.h>

#include "../host/pd_rom_options.h"

#define PD_HM_WRITES_MAX 32

// NO HMS NEEDED: ScrCmd_checkpartymove rewritten and Surf's check bypassed. The writes are 4 bytes each (the last may be
// shorter only if the code ends unaligned, which it doesn't in the games), and that many, or 0 when the code isn't there.
int pd_qol_no_hms_find(const uint8_t* rom, size_t size, struct pd_rom_write* out, int max);

// EXP SHARE: the address of gSentPokesToOpponent (EWRAM) and FULL's two division patches. false = not this engine.
struct pd_qol_exp {
    uint32_t sent;
    struct pd_rom_write writes[2];
    int count;
};
bool pd_qol_exp_find(const uint8_t* rom, size_t size, struct pd_qol_exp* out);

#endif