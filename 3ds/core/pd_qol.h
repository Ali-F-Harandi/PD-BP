// GAMEPLAY's portable ROM patches (the app's HmFree.kt and ExpShare.kt): NO HMS NEEDED and EXP SHARE.
#ifndef PD_QOL_H
#define PD_QOL_H

#include <stdbool.h>
#include <stddef.h>
#include <stdint.h>

#include "../host/pd_rom_options.h"
#include "pd_game.h"
#include "pd_snapshot.h"
#include "pd_binput.h" // pd_write_fn

#define PD_HM_WRITES_MAX 32

// NO HMS NEEDED: ScrCmd_checkpartymove rewritten and Surf's check bypassed. The writes are 4 bytes each (the last may be
// shorter only if the code ends unaligned, which it doesn't in the games), and that many, or 0 when the code isn't there.
int pd_qol_no_hms_find(const uint8_t* rom, size_t size, struct pd_rom_write* out, int max);

// The same in newer engines, where the check is a branch after a test (HmFree.kt's locateNewer): the branches, 0 after the
// last, found in the whole ROM (none on demand from a card), and their writes.
#define PD_HM_NEWER_MAX 8
void pd_qol_hm_newer(const uint8_t* rom, size_t size, uint32_t out[PD_HM_NEWER_MAX]);
int pd_qol_no_hms_newer_at(const uint8_t* rom, size_t size, const uint32_t at[PD_HM_NEWER_MAX], struct pd_rom_write* out, int max);

// EXP SHARE: the address of gSentPokesToOpponent (EWRAM) and FULL's two division patches. false = not this engine.
struct pd_qol_exp {
    uint32_t sent;
    struct pd_rom_write writes[2];
    int count;
    uint32_t getexp; // Cmd_getexp's ROM offset (LEVEL CAP's checks are in it), 0 = its own build of it, not found
    bool gameDivides; // only the bits to mark: no writes, the game's own build decides how a win's EXP is divided
};
// [byGame]: the game pays its whole party by itself (nothing to do: the row reads ON, greyed).
bool pd_qol_exp_find(const uint8_t* rom, size_t size, struct pd_qol_exp* out, bool* byGame);
// Whether the array's two bytes (a foe flank each) should be written as [mask] now: every frame of a battle.
bool pd_qol_exp_mark(const struct pd_qol_exp* f, const uint8_t now[2], uint8_t mask);

// Both a place at a time, beside others over the same bytes (pd_rom_options.h's *_try): asked at every halfword whose top
// byte is 0xB5. The *_at make the writes from the places found (bus addresses, 0 = none).
#define PD_QOL_SIG_MAX 160
struct pd_qol_search {
    struct pd_site_search check, surf, getexp, getexpRs;
};
void pd_qol_try(struct pd_qol_search* t, const uint8_t* rom, size_t size, size_t o);
uint32_t pd_qol_getexp_site(const struct pd_qol_search* t);
int pd_qol_no_hms_at(const uint8_t* rom, size_t size, uint32_t check, uint32_t surf, struct pd_rom_write* out, int max);
bool pd_qol_exp_at(const uint8_t* rom, size_t size, uint32_t getexp, struct pd_qol_exp* out);
// The array where getexp isn't retail's as it was, found in the whole ROM (0 on demand from a card), or PD_EXP_BY_GAME; 0 =
// retail's way (pd_qol_exp_at) or none. [getexp] is cleared where the game runs another.
#define PD_EXP_BY_GAME 1u
uint32_t pd_qol_exp_array(const uint8_t* rom, size_t size, uint32_t* getexp);
bool pd_qol_exp_from(const uint8_t* rom, size_t size, uint32_t getexp, uint32_t array, struct pd_qol_exp* out);

// LEVEL CAP (the app's LevelCap.getexpChecks): getexp's two `movs r1, #MON_DATA_LEVEL; bl GetMonData; cmp r0, #100; b<eq|ne>`,
// both calling one GetMonData; the second must skip on equal. sites[i] = the cmp's ROM address, expect = its 4 bytes now.
struct pd_qol_level_cap {
    uint32_t sites[2];
    uint8_t expect[2][4];
    bool skipsOnEqual[2];
    bool challenge; // the game's own capped EXP behind an option (pd_qol_challenge_cap): sites = the option's test, the cap's call
};
bool pd_qol_level_cap_find(const uint8_t* rom, size_t size, uint32_t getexp, struct pd_qol_level_cap* out);
// The same where getexp isn't retail's: Heart and Soul's own level cap, played as if its challenge option were on. Both places
// from the whole ROM (0 = none), then checked and made ready.
void pd_qol_challenge_cap(const uint8_t* rom, size_t size, uint32_t sites[2]);
bool pd_qol_challenge_cap_at(const uint8_t* rom, size_t size, const uint32_t sites[2], struct pd_qol_level_cap* out);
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

// QUICK HATCH (the app's QuickHatch.kt, keep in sync): the Egg's cycles (MON_DATA_FRIENDSHIP) to 0 through the game's
// SetMonData and SaveBlock1's daycare step counter to 254, so the game's own TryProduceOrHatchEgg hatches it on the next
// step ("Huh?", the scene, the nickname question). Offered on the retail carts (FireRed / LeafGreen 0x309A, Emerald 0x314C,
// Ruby / Sapphire 0x30B6 in the static gSaveBlock1) and English Heart and Soul, where the app checked it headless.
struct pd_hatch {
    int counter;  // the daycare's step counter in SaveBlock1, 0 = not offered
    bool u32;     // ... a u32 one that hatches past 255
    int eggField; // GetMonData's IS_EGG here
};
bool pd_quick_hatch_find(const struct pd_game* g, struct pd_hatch* h);
// Between two frames on a free field (the host's check): party [slot], whose Pokémon has [personality]. [call]: the game's
// function run to its return (pk_call), *ok false if it wasn't. Returns what to tell the player; *done when it will hatch.
typedef uint32_t (*pd_call_fn)(void* ctx, uint32_t fn, uint32_t a0, uint32_t a1, uint32_t a2, bool* ok);
const char* pd_quick_hatch(const struct pd_game* g, const struct pd_hatch* h, int slot, uint32_t personality, pd_call_fn call,
                           pd_read_fn read, pd_write_fn write, void* ctx, bool* done);

// Whether WILD PIN is offered in this GBA game (WildPin.offered): retail's English carts with vanilla's one-set headers.
bool pd_wild_pin_game(const struct pd_game* g);

#endif
