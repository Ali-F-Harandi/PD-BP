// TWiLight Menu++'s settings.ini, edited as text so a DS game can be started through it (autorun). Pure C: the 3DS side
// (ctr/twl.c) reads and writes the file and makes the jump; the tests run the transforms on the host.
#ifndef PD_TWL_H
#define PD_TWL_H

#include <stddef.h>

// "sdmc:/roms/nds/X.nds" -> "sd:/roms/nds/X.nds" (TWiLight's own form). false if [path] doesn't start with "sdmc:/".
int pd_twl_rom_path(const char* path, char* out, size_t cap);

// [ini] with [SRLOADER] set to start [romPath] ("sd:/...") by itself: AUTORUNGAME = 1, ROM_PATH, PREVIOUS_USED_DEVICE = 0,
// LAUNCH_TYPE = 1. Every other line stays as it was; a missing key is added at the end of the section. [restore] gets
// what pd_twl_restore_ini needs to put all four back: a line per key, "KEY=value" as it was, or "KEY" alone when the
// section had no such key. Returns the output's length, -1 if [cap] or [restoreCap] is too small.
int pd_twl_launch_ini(const char* ini, const char* romPath, char* out, size_t cap, char* restore, size_t restoreCap);

// [ini] with the keys [restore] (pd_twl_launch_ini's) put back: each to its old value, one the section didn't have taken
// out again. Only those four keys are touched. A [restore] naming none of them is an AUTORUNGAME value alone (the first
// builds wrote that; empty = 0).
int pd_twl_restore_ini(const char* ini, const char* restore, char* out, size_t cap);

#endif
