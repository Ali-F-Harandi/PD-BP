// FOLLOWER's (and later PLAYER LOOK's) Pokémon, the app's MonArt.kt: each species' following sprite (32x32, two frames
// facing south, north and west) and battle pictures, read from the player's own ROM of a hack with following Pokémon
// (Heart and Soul, R.O.W.E., Recharged Yellow, Emerald Seaglass) and kept decoded in <dir>/look/mon/<TAG>.bin, one
// record a species in the app's layout. Nothing is bundled. Only the first 386; a 64x64 sprite whose drawing fits its bottom middle 32x32
// is kept cropped to that.
#ifndef PD_MON_ART_H
#define PD_MON_ART_H

#include <stdbool.h>
#include <stddef.h>
#include <stdint.h>

#define PD_MON_ART_LAST 386
#define PD_MON_ART_FRAMES (6 * 512)
#define PD_MON_ART_PIC 0x800
#define PD_MON_ART_SIZE (PD_MON_ART_FRAMES + 32 + PD_MON_ART_PIC * 2 + 32)

// The source [rom] is one of (its folder's name: "HNS", "ROWE", "RY", "SGL"), or NULL.
const char* pd_mon_art_source(const uint8_t* rom, size_t size);
// Every species of [rom] kept under [dir]/look/mon; how many (0 for any other ROM, or a source kept already).
int pd_mon_art_keep(const uint8_t* rom, size_t size, const char* dir);
// [national]'s following frames and their palette, from the first source (in the app's order) that has it.
bool pd_mon_art_load(const char* dir, int national, uint8_t frames[PD_MON_ART_FRAMES], uint8_t pal[32]);
// [national]'s whole record from the first source that has it: frames, overworld palette, front and back pictures, the
// battle palette (PLAYER LOOK's Pokémon).
bool pd_mon_art_record(const char* dir, int national, uint8_t record[PD_MON_ART_SIZE]);
// How many of the four sources have something kept under [dir].
int pd_mon_art_sources(const char* dir);

#endif
