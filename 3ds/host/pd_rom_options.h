// GAMEPLAY's game patches: REUSABLE TMS (the app's ReusableTms.kt) and INSTANT TEXT (InstantText.kt), found in the
// game's own code, so retail in every language and the hacks that kept that code get them, and nothing else does.
#ifndef PD_ROM_OPTIONS_H
#define PD_ROM_OPTIONS_H

#include <stdbool.h>
#include <stddef.h>
#include <stdint.h>

// [value] over the ROM's [expect] at bus address [addr], [len] bytes (2 or 4).
struct pd_rom_write {
    uint32_t addr;
    uint8_t expect[4], value[4];
    int len;
};

#define PD_TM_SITES_MAX 3
#define PD_TEXT_WRITES_MAX 12
#define PD_QUIET_WRITES_MAX 1

// REUSABLE TMS: the `bhi` before each RemoveBagItem of a TM turned into a `b` - all of the engine's sites (three in the
// FireRed engine, one in Emerald's / Ruby and Sapphire's), each calling the same function, or none. A pass over the whole
// ROM: the host keeps the answer per ROM.
int pd_reusable_tm_find(const uint8_t* rom, size_t size, struct pd_rom_write* out);

// The same search a stretch of the ROM at a time, beside others over the same bytes (pd_rom_scan.c): the stretches in
// order, from 0 to the ROM's end, each in memory with 16 bytes past it.
struct pd_tm_search {
    int want, n;
    uint32_t sites[PD_TM_SITES_MAX];
};
void pd_tm_search_begin(struct pd_tm_search* t, const uint8_t* rom, size_t size);
void pd_tm_search_step(struct pd_tm_search* t, const uint8_t* rom, size_t size, size_t from, size_t to);
int pd_tm_search_end(const struct pd_tm_search* t, const uint8_t* rom, size_t size, struct pd_rom_write* out);

// The same writes again from the sites' addresses (kept per ROM from an earlier pass); 0 if one doesn't hold its code.
int pd_reusable_tm_at(const uint8_t* rom, size_t size, const uint32_t* sites, int n, struct pd_rom_write* out);

// INSTANT TEXT: RenderFont rewritten in its own 40 bytes (the FireRed / Emerald engines), or Ruby and Sapphire's text
// delay turned into a `b` back to their print. In the ROM's first 64 KB; 0 = not this code.
int pd_instant_text_find(const uint8_t* rom, size_t size, struct pd_rom_write* out);

// LOW HP BEEP / FIELD POISON (the app's QuietPatches.kt): the one HandleLowHpMusicChange play of SE_LOW_HEALTH
// (`bl` -> two nops), and UpdatePoisonStepCounter's DoPoisonFieldEffect call (`bl` -> FLDPSN_NONE). Whole ROM; 0 = the
// code isn't there. Each is its own write set (they are independent settings).
int pd_low_hp_beep_find(const uint8_t* rom, size_t size, struct pd_rom_write* out);
int pd_field_poison_find(const uint8_t* rom, size_t size, struct pd_rom_write* out);

// ALWAYS CATCH (the app's AlwaysCatch.kt): Cmd_handleballthrow's Master Ball test (`ldrh; cmp #1; bne`, agbcc's or gcc's
// shape) has its `bne` made a `nop`, so every ball gets the Master Ball's three shakes; only where that function is entry
// 0xEF of a command table the code loads (CFRU runs its own). One write; 0 = not found. Two passes over the ROM.
int pd_always_catch_find(const uint8_t* rom, size_t size, struct pd_rom_write* out);

// EASY FISHING (the app's EasyFishing.kt): Fishing_CheckForBite's coin toss made a `b` to the bite, Fishing_CheckMoreDots'
// next round dropped (its `strh` a `nop`), both in one task step table three entries apart. Two writes; 0 = not found.
#define PD_FISHING_WRITES 2
int pd_easy_fishing_find(const uint8_t* rom, size_t size, struct pd_rom_write* out);

// The emulator self-test some hacks run at boot (Monomyth: "Timer Prescaler" and "Inst Prefetch", cycle-timing tests
// gpSP's recompiler can't pass, so the game stops on "YOUR EMULATOR IS INCOMPATIBLE!"): the test runner, found through
// its table of named tests, made to report no failures. Two writes; 0 = no such runner. Only for gpSP (the host's call).
// [from]: nothing before it holds the first test's name (0 = not known).
int pd_emu_selftest_find(const uint8_t* rom, size_t size, size_t from, struct pd_rom_write* out);
// Its first step, the name, a stretch of the ROM at a time like pd_tm_search; starts as zeros. Only a ROM that has the
// name (Monomyth's) needs the passes for its table and runner, which the end makes.
struct pd_selftest_search {
    bool seen;
    size_t at;
};
void pd_selftest_search_step(struct pd_selftest_search* t, const uint8_t* rom, size_t size, size_t from, size_t to);
int pd_selftest_search_end(const struct pd_selftest_search* t, const uint8_t* rom, size_t size, struct pd_rom_write* out);
// The same two writes for a runner found before at addr (pd_emu_selftest_find's out[0].addr): 0 if it isn't there now.
int pd_emu_selftest_at(const uint8_t* rom, size_t size, uint32_t addr, struct pd_rom_write* out);

#endif
