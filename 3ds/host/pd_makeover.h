// MAKEOVER on a host of our own (the 3DS, the Vita): PLAYER LOOK, RIVAL LOOK and TEXT LOOK, the desktop core's rules
// (libretro/pd_libretro.c's ride_* / text_look_*: keep them in step). Each look goes in as ROM blocks over the bytes it was
// built from (the originals kept, put back when it comes off), then the palettes the game already loaded are swapped and,
// on the field, the player's sprite is set up again (pk_look_refresh).
//
// The heroes and boxes come from the games played here: starting FireRed, LeafGreen, Ruby, Sapphire or Emerald keeps its
// own under [dir]/look. Both the keeping and the build read the whole ROM, so a ROM read on demand (the Old 3DS's 64 MB
// mode) gets none of it. No RIDE ON, FOLLOWER or DAY AND NIGHT: those draw into the picture, which armGBA's and gpSP's
// renderers don't let us.
#ifndef PD_MAKEOVER_H
#define PD_MAKEOVER_H

#include <stdbool.h>
#include <stddef.h>
#include <stdint.h>

#include "../core/pd_game.h"
#include "../core/pd_player_look.h"
#include "../core/pd_snapshot.h"
#include "../core/pd_ui.h"

struct mCore;

struct pd_makeover_io {
    void* ctx;
    bool (*romWrite)(void* ctx, uint32_t addr, const uint8_t* data, int len);
    // The palettes already loaded (EWRAM's buffers and the sprites' palette RAM): any of [from] ([n] of them) becomes [to].
    void (*repalette)(void* ctx, const uint8_t* from, int n, const uint8_t* to);
};

#define PD_MAKEOVER_BLOCKS 160
struct pd_makeover {
    struct pd_makeover_io io;
    struct mCore* core;
    const struct pd_game* game;
    const uint8_t* rom;
    size_t romSize;
    char dir[256];
    bool on;     // a cart the app dresses, its ROM all in memory, a folder to keep the looks in
    int engine;  // pd_player_look.h's PD_LOOK_*
    unsigned kept;
    int textHost, textSent;
    int lookSent, rivalSent, gender;
    struct pd_look_scan* scan;
    struct pd_look_pal pals[4];
    int palCount;
    uint8_t playerPal[32];
    bool hasPlayerPal, worn, settlePending, firstLoad;
    int refreshFrames;
    unsigned settleAt;
    struct { uint32_t addr; int len; uint8_t* orig; } blocks[PD_MAKEOVER_BLOCKS];
    int blockCount, lookBlocks; // the blocks' first [lookBlocks] are PLAYER LOOK's, TEXT LOOK's after them
};

// A game started: what it can wear, and its own heroes and box kept for the others.
void pd_makeover_start(struct pd_makeover* m, struct mCore* core, const struct pd_game* g, const char* dir, const struct pd_makeover_io* io,
                       struct pd_host_info* host);
// The game closing: the ROM's own bytes back.
void pd_makeover_end(struct pd_makeover* m);
// After a sample: the looks the settings ask for, in or out. [field]: the player walks free on the field this frame.
void pd_makeover_tick(struct pd_makeover* m, const struct pd_settings* st, const struct pd_snapshot* snap, bool field, unsigned frame,
                      struct pd_host_info* host);
// A state was loaded: the palettes it brought swapped again.
void pd_makeover_jumped(struct pd_makeover* m);

#endif
