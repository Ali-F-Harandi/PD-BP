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
#define PD_TEXT_WRITES_MAX 48 // RenderFont's ten, the engine's own calls (24 at most), or the fonts' loop and their table
#define PD_QUIET_WRITES_MAX 1

// REUSABLE TMS: the `bhi` before each RemoveBagItem of a TM turned into a `b` - all of the engine's sites (three in the
// FireRed engine, one in Emerald's / Ruby and Sapphire's), each calling the same function, or none. A pass over the whole
// ROM: the host keeps the answer per ROM.
int pd_reusable_tm_find(const uint8_t* rom, size_t size, struct pd_rom_write* out);
// A hack laid over retail's code that already keeps its TMs there: nothing to patch, the row reads ON. A few reads.
bool pd_tms_kept(const uint8_t* rom, size_t size);

// WILD ENCOUNTERS where no switch is known (pk_wild_switch_find gave 0): StandardWildEncounter's own address, 0 = not found (or
// on demand from a card: it reads the whole ROM), and the write that has it answer "none" while OFF.
uint32_t pd_wild_gate_find(const uint8_t* rom, size_t size);
int pd_wild_gate_at(const uint8_t* rom, size_t size, uint32_t addr, struct pd_rom_write* out);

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

// The four searches here and pd_qol.h's two a place at a time, beside others over the same bytes (pd_rom_scan.c): each
// *_try is asked at every halfword whose top byte can start its code (pd_helper_scan.c), in order, from 0 to the ROM's
// end, with PD_HELPER_AHEAD bytes past it in memory; all start as zeros. The *_at make the writes from a place found
// before (a bus address, 0 = none), or 0 where the code isn't there now.
#define PD_HELPER_AHEAD 0x100
struct pd_site_search { // one place, and whether there was another
    uint32_t at;
    bool more;
};
static inline uint32_t pd_site_end(const struct pd_site_search* t) { return t->more ? 0 : t->at; }

#define PD_BEEP_CALLS 256
struct pd_beep_call {
    uint32_t at, bl; // ROM offsets: the number written, the `bl`
    int32_t to;
    bool whole; // `movs r0, #n`, not gcc's `adds r0, #n-2`
};
struct pd_beep_search {
    struct pd_beep_call call[2][PD_BEEP_CALLS];
    int n[2];
    bool full[2];
};
void pd_beep_try(struct pd_beep_search* t, const uint8_t* rom, size_t size, size_t i); // 0x20.., 0x30..
uint32_t pd_beep_end(const struct pd_beep_search* t);
int pd_low_hp_beep_at(const uint8_t* rom, size_t size, uint32_t site, struct pd_rom_write* out);
void pd_poison_try(struct pd_site_search* t, const uint8_t* rom, size_t size, size_t i); // 0x7D..
uint32_t pd_poison_end(const struct pd_site_search* t, const uint8_t* rom, size_t size); // agbcc's place, else gcc's in the whole ROM
int pd_field_poison_at(const uint8_t* rom, size_t size, uint32_t site, struct pd_rom_write* out);

// ALWAYS CATCH (the app's AlwaysCatch.kt): Cmd_handleballthrow's Master Ball test (`ldrh; cmp #1; bne`, agbcc's or gcc's
// shape) has its `bne` made a `nop`, so every ball gets the Master Ball's three shakes; only where that function is entry
// 0xEF of a command table the code loads. Where a hack's ball code is its own, the sure catch's `if (odds > 254)` is always
// taken instead (with the whole ROM in memory: not on an Old 3DS's). One write; 0 = not found. Up to four passes over the ROM.
int pd_always_catch_find(const uint8_t* rom, size_t size, struct pd_rom_write* out);
// [word]: each aligned word from the site on (once at is set), for the table the function is in.
#define PD_CATCH_TABLES 16
#define PD_CATCH_ODDS 32
struct pd_catch_search {
    uint32_t at, lo, from, fn, tables[PD_CATCH_TABLES];
    uint32_t odds[PD_CATCH_ODDS], oddsStrong; // the `cmp rN, #254` that may be the odds' (offsets); a bit each: the likelier ones
    int n, oddsCount;
    bool more;
};
void pd_catch_try(struct pd_catch_search* t, const uint8_t* rom, size_t size, size_t o); // 0x28.. - 0x2F..
void pd_catch_word(struct pd_catch_search* t, const uint8_t* rom, uint32_t o, uint32_t w);
uint32_t pd_catch_end(const struct pd_catch_search* t, const uint8_t* rom, size_t size);
int pd_always_catch_at(const uint8_t* rom, size_t size, uint32_t site, struct pd_rom_write* out);

// EASY FISHING (the app's EasyFishing.kt): Fishing_CheckForBite's coin toss made a `b` to the bite, Fishing_CheckMoreDots'
// next round dropped (its `strh` a `nop`), both in one task step table three entries apart; the newer engines' roll and round
// too, with the whole ROM in memory. Two writes, or one where the engine has no rounds; 0 = not found.
#define PD_FISHING_WRITES 2
int pd_easy_fishing_find(const uint8_t* rom, size_t size, struct pd_rom_write* out);
#define PD_FISH_STEPS 8
struct pd_fish_search {
    uint32_t bite, dots, biteWord, from, steps[PD_FISH_STEPS];
    int n;
    bool more;
};
void pd_fish_try(struct pd_fish_search* t, const uint8_t* rom, size_t size, size_t i); // 0x21.., 0x42..
void pd_fish_word(struct pd_fish_search* t, uint32_t o, uint32_t w); // each aligned word once bite is set
bool pd_fish_end(struct pd_fish_search* t, const uint8_t* rom, size_t size);
int pd_easy_fishing_at(const uint8_t* rom, size_t size, uint32_t biteSite, uint32_t dotsSite, struct pd_rom_write* out);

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
