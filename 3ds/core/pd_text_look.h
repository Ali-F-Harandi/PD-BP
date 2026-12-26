// TEXT LOOK (TextLook.kt): one game's dialogue box and letters in another - FireRed's blue-and-white box and font in
// Emerald, Emerald's teal box and font in FireRed / LeafGreen - taken from the player's own ROM of that game and kept
// under <dir>/look/text/<style>/ (the app's TextArt), put into the running ROM as blocks. Nothing bundled, the save
// untouched. The fingerprints and Emerald's frame routine are the app's (3ds/tools/gen_text_look.py).
#ifndef PD_TEXT_LOOK_H
#define PD_TEXT_LOOK_H

#include <stdbool.h>
#include <stddef.h>
#include <stdint.h>

#include "pd_ride.h"
#include "pd_romart.h"

struct pd_game;

#define PD_TEXT_STYLES 2 // FIRERED (LeafGreen's is the same), EMERALD
#define PD_TEXT_PARTS 4  // BOX, BOX_PAL, FONT, FONT_WIDTHS
enum { PD_TEXT_FIRERED = 1, PD_TEXT_EMERALD = 2 }; // a style: its index + 1 (0 = none)

// Code found by fingerprint (the app's CodeSig): 8 anchor bytes at [anchor] into it, [length] bytes in all, [crc] of them
// with what a build can change zeroed (each BL, every word that reads as an address).
struct pd_code_sig {
    int anchor;
    uint8_t anchorBytes[8];
    int length;
    uint32_t crc;
};

extern const struct pd_blob_sig pd_text_look_sigs[PD_TEXT_STYLES][PD_TEXT_PARTS];
extern const struct pd_code_sig pd_text_look_code[2];
extern const int pd_text_look_code_fn;
extern const uint8_t pd_text_look_dialogue[];
extern const int pd_text_look_dialogue_size;

// The running game's own style (FireRed / LeafGreen, Emerald), else 0 (Ruby / Sapphire build theirs another way).
int pd_text_look_host(const struct pd_game* g);
// Keeps whatever [rom] has of each style under [dir]/look/text that isn't kept yet; how many such parts it had (a full
// card may have refused them), -1 = no memory to look.
int pd_text_look_keep(const uint8_t* rom, size_t size, const char* dir);
// Whether [style]'s box (and its palette) is kept under [dir].
bool pd_text_look_kept(const char* dir, int style);
// The blocks putting [style]'s kept look into g's ROM (a game of [host]'s style): the box where both have theirs, the
// font where both are the same language's. How many (at most [cap]); free each block's data. Reads the whole ROM.
int pd_text_look_build(const struct pd_game* g, int host, int style, const char* dir, struct pd_ride_block* out, int cap);

#endif
