// GAMEPLAY's ROM options on the Game Boy games: the app's GbGamePatches.kt (and HmFreeGb.kt's English carts) in C, keep in
// step. INSTANT TEXT, REUSABLE TMS, LOW HP BEEP, FIELD POISON, EXP SHARE (its FULL writes; the participants byte for the
// every-frame mark), RUNNING SHOES, ALWAYS CATCH, EASY FISHING and NO HMS NEEDED, each a small edit of the cart's own code
// found by its shape (pret's pokered / pokeyellow / pokegold / pokecrystal), every one unique in the cart or none. Not here
// yet: EXP SHARE's MODERN and LEVEL CAP.
//
// A write goes through pk_cheats_patch at PD_GB_TAG + the cart offset (bank * 0x4000 + the address in its bank), 4 bytes at
// most, each checking the cart's bytes from its own place first; a trampoline's pieces come before the jump to it.
#ifndef PD_GB_PATCHES_H
#define PD_GB_PATCHES_H

#include <stdbool.h>
#include <stddef.h>
#include <stdint.h>

#define PD_GB_TAG 0x10000000u // pk_cheats.h's PK_GB_ROM_TAG

struct pd_gb_write {
    uint32_t expectOff, off; // cart offsets (no tag)
    uint8_t expectLen, len;
    uint8_t expect[24], value[4];
};

#define PD_GB_WRITES_MAX 64
struct pd_gb_patch {
    int count;
    struct pd_gb_write w[PD_GB_WRITES_MAX];
};

struct pd_gb_patches {
    struct pd_gb_patch text, tms, beep, poison, exp, run, catchAll, fish, hm;
    // EXP SHARE's participants byte (Gen 1's wPartyGainExpFlags, Gen 2's wBattleParticipantsNotFainted): a C000-CFFF
    // address, or 0x10000 | a D000-DFFF one (WRAM bank 1); 0 = none.
    uint32_t expFlags;
};

// What the cart [rom] ([size] bytes, SHA-1 [sha1] in hex: NO HMS NEEDED goes by it) has. False for anything that isn't a
// Game Boy cart.
bool pd_gb_patches_find(const uint8_t* rom, size_t size, const char* sha1, struct pd_gb_patches* out);

// The English carts' NO HMS NEEDED (pd_hm_free_gb_gen.c, from the app's HmFreeGbGen.kt): writes at cart offsets, each
// replacing [expect] (NULL: as many zeros, a bank's unused end).
struct pd_hm_gb_edit { uint32_t off; const uint8_t* expect; const uint8_t* value; int len; };
struct pd_hm_gb_cart { const char* name; const char* const* sha1s; const struct pd_hm_gb_edit* edits; int count; };
extern const struct pd_hm_gb_cart pd_hm_gb_carts[];
extern const int pd_hm_gb_cart_count;
// The other languages' carts NO HMS NEEDED is built for from their code (GbGamePatches.HM_CARTS).
extern const char* const pd_hm_gb_other_carts[];

#endif
