// Another emulator's save file for a GBA game, made into the plain one the cores read: what IMPORT SAVE writes.
//
// The save memory is the same everywhere (128 KB of flash for these games), the file around it isn't:
// - VisualBoyAdvance writes the memory alone, but only 64 KB of it when its save type is set to the smaller flash chip,
//   and its GameShark exports (.sps, .xps, .gsv) put a header of their own before it and a checksum after;
// - mGBA, some builds of VisualBoyAdvance-M and cart dumpers put the cartridge clock behind it (16 or 48 bytes);
// - My Boy!'s format isn't documented anywhere, so nothing here counts on a size of its own.
// So the memory is found by what the game itself wrote: every 4 KB sector ends with a signature, and that says where the
// first one starts. A file is taken only if the sectors then add up as the game reads them.
#ifndef PD_SAVE_IMPORT_H
#define PD_SAVE_IMPORT_H

#include <stdbool.h>
#include <stddef.h>
#include <stdint.h>

#define PD_SAVE_IMPORT_MAX (0x20000 + 16) // the flash, then mGBA's clock footer

enum pd_save_import {
    PD_SAVE_IMPORT_OK,
    PD_SAVE_IMPORT_HALF,  // it reads, but the file ends before the game's other slot: a newer save may have been there
    PD_SAVE_IMPORT_OTHER, // not a save of this game
};

struct pd_save_import_rom {
    char code[5]; // the ROM header's game code
    bool retail;  // known as one of the original games: its save has to read as theirs, party and PC included
};

// [file] as [rom]'s save: [out] takes PD_SAVE_IMPORT_MAX bytes, [outLen] says how many are the save's. Nothing to write
// on PD_SAVE_IMPORT_OTHER.
enum pd_save_import pd_save_import_gba(const uint8_t* file, size_t len, const struct pd_save_import_rom* rom, uint8_t* out, size_t* outLen);

#endif
