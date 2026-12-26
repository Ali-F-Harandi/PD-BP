// GAMEPLAY's helpers that live in the game's code (NO HMS NEEDED, EXP SHARE and LEVEL CAP, LOW HP BEEP, FIELD POISON,
// ALWAYS CATCH, EASY FISHING) and POKéMON CENTER's specials: where each one's code is in a ROM, all found in one pass over it, beside the first start's
// other searches (pd_rom_scan.c), and kept per ROM after that.
#ifndef PD_HELPER_SCAN_H
#define PD_HELPER_SCAN_H

#include <stdbool.h>
#include <stddef.h>
#include <stdint.h>

#include "../core/pd_game.h"
#include "../core/pd_qol.h"
#include "pd_rom_options.h"

// The places, as bus addresses (0 = this game's code has none): each one's *_at makes its writes.
enum pd_helper_site {
    PD_SITE_HM_CHECK, PD_SITE_HM_SURF, PD_SITE_GETEXP, PD_SITE_BEEP, PD_SITE_POISON, PD_SITE_CATCH, PD_SITE_BITE, PD_SITE_DOTS,
    // POKéMON CENTER's specials (pd_center.c), by agbcc's code: the only place each one's shape is in the ROM, 1 = more than
    // one (pd_center_find then looks at the specials table's entries themselves), 0 = none.
    PD_SITE_CTR_FORGET, PD_SITE_CTR_NICKNAME, PD_SITE_CTR_OT_ID, PD_SITE_CTR_RELEARN, PD_SITE_CTR_RELEARN_TASK,
    PD_SITE_CTR_WINDOW_FRAME,
    PD_SITE_EXP_ARRAY, // pd_qol_exp_array's answer, not a place in the ROM
    PD_SITE_HM_NEWER, PD_SITE_HM_NEWER_LAST = PD_SITE_HM_NEWER + 7, // pd_qol_hm_newer's PD_HM_NEWER_MAX places
    PD_SITE_CAP_TEST, PD_SITE_CAP_CALL, // pd_qol_challenge_cap's two
    PD_HELPER_SITES
};

struct pd_helper_search;
struct pd_helper_search* pd_helper_search_begin(void); // NULL = no memory
// Stretches in order from 0 to the ROM's end, each in memory with PD_HELPER_AHEAD bytes past it.
void pd_helper_search_step(struct pd_helper_search* t, const uint8_t* rom, size_t size, size_t from, size_t to);
void pd_helper_search_end(struct pd_helper_search* t, const uint8_t* rom, size_t size, uint32_t sites[PD_HELPER_SITES]);

// Whether POKéMON CENTER's signature [which] (0 FORGET .. 5 WINDOW FRAME, as the sites) is at ROM offset [o].
bool pd_center_sig_at(int which, const uint8_t* rom, size_t size, size_t o);

// The places kept for g's ROM, else found now in a pass of its own (and kept).
void pd_helper_sites(const struct pd_game* g, uint32_t sites[PD_HELPER_SITES]);
bool pd_helper_sites_kept(const struct pd_game* g);
void pd_helper_sites_keep(const struct pd_game* g, const uint32_t sites[PD_HELPER_SITES]);

#endif
