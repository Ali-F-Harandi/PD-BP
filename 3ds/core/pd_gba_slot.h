// GBA SLOT: a GBA game in the DS's second slot while Diamond, Pearl, Platinum, HeartGold or SoulSilver runs. The rules of what the
// DS game may see and what of its writing may go into the GBA game's file: the app's GbaSlot.kt, whose words explain them.
#ifndef PD_GBA_SLOT_H
#define PD_GBA_SLOT_H

#include <stdbool.h>
#include <stddef.h>
#include <stdint.h>

#include "pd_save.h"

// The Gen 3 carts' flash: 128 KB.
#define PD_GBA_SLOT_CHIP 0x20000

// The DS carts that look at the slot, by their game code.
bool pd_gba_slot_looks(const char* dsCode);
// The DS games only see a GBA game in their own language.
bool pd_gba_slot_same_language(const char* dsCode, const char* gbaCode);
// The chip the DS game gets: the save's in [file] (true), or an erased one when that isn't a sound save of this game (false:
// never written back). Never none: the DS games take a cart without a chip for an empty slot.
bool pd_gba_slot_chip(const uint8_t* file, size_t len, const struct pd_save_layout* f, uint8_t chip[PD_GBA_SLOT_CHIP]);
// [file] with the chip as the DS game left it, what emulators keep after it as it was, into [out] ([len] bytes). false = that
// isn't a sound save, or there was none to begin with: the file stays as it is.
bool pd_gba_slot_updated(const uint8_t* file, size_t len, const struct pd_save_layout* f, const uint8_t* chip, size_t chipLen, uint8_t* out);

#endif
