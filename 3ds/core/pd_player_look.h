// PLAYER LOOK (the app's PlayerLook.kt / LookArt): play one game as another game's hero - Red in Emerald, May in
// FireRed - with the sprites taken from the player's own ROM of that other game; nothing is bundled. Any FireRed /
// LeafGreen / Emerald / Ruby / Sapphire ROM (and Heart and Soul, whose Gold and Kris are worn only) leaves its heroes'
// graphics under <dir>/look/<hero>/<part>.bin, the app's layout. Dressing up is ROM blocks the core patches in (the
// file is never written) and palettes swapped where the game already loaded them. RIVAL LOOK dresses the rival as the
// look's counterpart; RIDE ON's rider goes over the worn bike sheets (RideOn.withAppearance). The fingerprints are the
// app's (3ds/tools/gen_player_look.py -> pd_player_look_gen.c).
#ifndef PD_PLAYER_LOOK_H
#define PD_PLAYER_LOOK_H

#include <stdbool.h>
#include <stddef.h>
#include <stdint.h>

#include "pd_ride.h"
#include "pd_romart.h"

#define PD_LOOK_CHARS 8  // LookChar: RED, LEAF, BRENDAN, MAY, RS_BRENDAN, RS_MAY, GOLD, KRIS
#define PD_LOOK_PARTS 26 // LookPart's order

enum { PD_LOOK_RED, PD_LOOK_LEAF, PD_LOOK_BRENDAN, PD_LOOK_MAY, PD_LOOK_RS_BRENDAN, PD_LOOK_RS_MAY, PD_LOOK_GOLD, PD_LOOK_KRIS };
// LookEngine (PD_LOOK_HNS is worn only, never dressed up).
enum { PD_LOOK_NONE = -1, PD_LOOK_FIRERED, PD_LOOK_EMERALD, PD_LOOK_RUBY, PD_LOOK_HNS };

extern const struct pd_blob_sig pd_look_sigs[PD_LOOK_CHARS][PD_LOOK_PARTS];
extern const int8_t pd_look_shared[3][8];

// The hero's name as the games write it ("RED", "MAY"...) and the game they come from ("FIRERED", "SAPPHIRE"...).
const char* pd_look_label(int c);
const char* pd_look_game(int c);
// The sprite set a header's game code has (BPR / BPG FIRERED, BPE EMERALD, AXV / AXP RUBY), else PD_LOOK_NONE.
int pd_look_engine(const char* code);
// The hero the player is in a game of [engine] by the save's gender.
int pd_look_self(int engine, bool female);

// Every copy of every hero's graphic in a ROM, the words pointing at them and where its empty tail starts (one pass:
// about half a second for 32 MB). Borrows [rom]: keep it alive while the scan is used.
struct pd_look_scan;
struct pd_look_scan* pd_look_scan_rom(const uint8_t* rom, size_t size);
void pd_look_scan_free(struct pd_look_scan* s);
// A scan kept at [path] and read back for the same ROM (the caller names the file by the ROM), NULL when it can't be used.
bool pd_look_scan_save(const struct pd_look_scan* s, const char* path);
struct pd_look_scan* pd_look_scan_load(const uint8_t* rom, size_t size, const char* path);
// The heroes all of whose graphics the scanned ROM has, a bit each.
unsigned pd_look_scan_chars(const struct pd_look_scan* s);

// Keeps every whole hero of [s] under [dir] not kept yet; returns how many it kept.
int pd_look_keep(const struct pd_look_scan* s, const char* dir);
// pd_look_keep from a ROM in memory, looking for the graphics alone. [whole]: the heroes all of whose graphics it has, a
// bit each. -1 = no memory to look.
int pd_look_keep_rom(const uint8_t* rom, size_t size, const char* dir, unsigned* whole);
// The fingerprints this build looks for: another value, and a ROM once looked through is worth another look.
uint32_t pd_look_sigs_key(void);
// The heroes kept under [dir], a bit each.
unsigned pd_look_kept(const char* dir);

// A palette already loaded to swap (pk_cheats_repalette): any of [from] becomes [to].
#define PD_LOOK_FROM 12
struct pd_look_pal {
    uint8_t from[PD_LOOK_FROM][32];
    int n;
    uint8_t to[32];
};

// What dressing up takes: [blocks] into the ROM (offsets in the file, each with the file's CRC there), then [pals]
// swapped where the game has loaded them, and [playerPal] over the player's sprite slot (pk_look_refresh).
struct pd_look_patch {
    struct pd_ride_block* blocks; // malloc'd, each data malloc'd
    int n;
    struct pd_look_pal pals[4];
    int npals;
    uint8_t playerPal[32];
    bool hasPlayerPal;
};

// The patch for the player [me] (pd_look_self) wearing [look] (-1 = their own) with the heroes kept under [dir]: with
// [rival] the rival wears the look's counterpart too, and [vehicle] (RIDE ON, 0 = the bike) puts the rider over the
// bike sheets as worn. Their own look gives no blocks but the palettes back (and the rider). False: [me] isn't whole in
// the ROM, or [look] isn't kept or can't be worn here.
bool pd_look_build(const struct pd_look_scan* s, int me, int look, bool rival, int vehicle, const char* dir, struct pd_look_patch* out);
void pd_look_patch_free(struct pd_look_patch* p);
// PlayerLook.buildMon: the patch walking [me] as a Pokémon - [mon] a follower record (pd_mon_art_record) - its six frames
// in every one of the hero's overworld records (made 32x32), its back picture through the throw, its front picture on
// the card. [party] are the other party Pokémon's records (a state may have loaded their palettes). False where the
// records or the palette aren't found.
bool pd_look_build_mon(const struct pd_look_scan* s, int me, const uint8_t* mon, const uint8_t* const* party, int nparty, const char* dir,
                       struct pd_look_patch* out);
// [c]'s kept region map head (16x16, 4bpp) and its palette, for the companion's MAP while it's worn.
bool pd_look_head(const char* dir, int c, uint8_t gfx[128], uint8_t pal[32]);

#endif
