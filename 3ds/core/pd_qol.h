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
    uint32_t getexp; // Cmd_getexp's ROM offset (LEVEL CAP's checks are in it)
};
bool pd_qol_exp_find(const uint8_t* rom, size_t size, struct pd_qol_exp* out);

// LEVEL CAP (the app's LevelCap.getexpChecks): getexp's two `movs r1, #MON_DATA_LEVEL; bl GetMonData; cmp r0, #100; b<eq|ne>`,
// both calling one GetMonData; the second must skip on equal. sites[i] = the cmp's ROM address, expect = its 4 bytes now.
struct pd_qol_level_cap {
    uint32_t sites[2];
    uint8_t expect[2][4];
    bool skipsOnEqual[2];
};
bool pd_qol_level_cap_find(const uint8_t* rom, size_t size, uint32_t getexp, struct pd_qol_level_cap* out);
// The 4 bytes site i gets for a cap of level (1..99): `cmp r0, #level`, the branch taken on "at or past it" (bcs / bcc).
void pd_qol_level_cap_bytes(const struct pd_qol_level_cap* f, int i, int level, uint8_t out[4]);

// LAST BALL (the app's BattleBall.find, agbcc's shape): from the config's CompleteWhenChoseItem and gBattlerControllerFuncs,
// OpenBagAndChooseItem (0x3C before it, 0x38 in Ruby / Sapphire), gSpecialVar_ItemId, gPaletteFade and
// BeginNormalPaletteFade (PlayerHandleChooseItem's first call). false = not found.
struct pd_qol_ball {
    uint32_t controllerFuncs, openBag, completeWhenChose, itemIdVar, paletteFade, beginNormalPaletteFade;
    int paletteActiveOff, paletteActiveMask; // gPaletteFade's `active`: its byte and bit (retail's 7 and 0x80)
};
bool pd_qol_ball_find(const uint8_t* rom, size_t size, uint32_t completeWhenChose, uint32_t controllerFuncs,
                      struct pd_qol_ball* out);

#endif