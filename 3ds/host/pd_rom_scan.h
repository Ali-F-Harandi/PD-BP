// A GBA game's first start: everything the companion looks for in the whole ROM, found in one pass over it. Each search
// used to make its own, and an Old 3DS in its 64 MB mode reads the ROM from the SD card for each (ctr/rom_pager.c): 68 s
// for a 32 MB hack's first start (2026-12-16).
#ifndef PD_ROM_SCAN_H
#define PD_ROM_SCAN_H

#include <stdbool.h>
#include <stddef.h>
#include <stdint.h>

#include "../core/pd_game.h"
#include "pd_rom_options.h"

// Finds what isn't kept yet for g's ROM: its SHA-1 (into g->sha1, when that's empty), its art's places, the sound mixer's,
// WILD ENCOUNTERS' switch, REUSABLE TMS' places, the helpers' (pd_helper_scan.h) and, for gpSP, a hack's emulator self-test. The places go where each one's
// own code looks first (pd_romart_fact_get, pd_romart_scan), so nothing after needs to know this ran; without a folder to
// keep them in, they make their own passes as before. Before anything changes the ROM in memory.
// Returns the ROM's CRC32, or 0 when it wasn't worked out (the SHA-1 was known). [ahead] (or NULL): told which bytes come next, for a ROM that
// is read on demand; its last call has no length.
uint32_t pd_rom_scan(struct pd_game* g, bool gpsp, void (*ahead)(const void* at, size_t len));

// REUSABLE TMS' places kept for g's ROM (its SHA-1 known): the [n] writes pd_reusable_tm_find gave.
void pd_tms_keep(const struct pd_game* g, const struct pd_rom_write* w, int n);

#endif
