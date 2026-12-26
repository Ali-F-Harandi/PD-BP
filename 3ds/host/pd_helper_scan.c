#include "pd_helper_scan.h"

#include <stdlib.h>
#include <string.h>

#include "../../shared/src/commonMain/cpp/pk_rom_touch.h"
#include "../core/pd_romart.h"

#define FACT "helpers4" // 2: LOW HP BEEP's place is told by a stop near it; 3: ALWAYS CATCH by the odds, EASY FISHING in newer engines; 4: EXP SHARE, NO HMS NEEDED FIELD POISON and LEVEL CAP in them

// POKéMON CENTER's functions (the app's PokemonCenter.kt signatures: agbcc's build, calls and literals left out, -1).
#define CTR_SIGS (PD_SITE_CTR_WINDOW_FRAME - PD_SITE_CTR_FORGET + 1)
static const int16_t CTR_FORGET[] = { 0x70,0xb5,0x46,0x46,0x40,0xb4,0x16,0x48,0x80,0x46,0x00,0x88,0x64,0x26,0x70,0x43,0x14,0x4d,0x40,0x19,
    0x14,0x4c,0x22,0x78,0x00,0x21,-1,-1,-1,-1,0x41,0x46,0x08,0x88,0x70,0x43,0x40,0x19,0x21,0x78,-1,-1,-1,-1,0x24,0x88,0x02,0x2c,
    0x10,0xd8,0x0b,0x48,0x01,0x88,0x64,0x20, 0x100 };
static const int16_t CTR_NICKNAME[] = { 0x70,0xb5,0x56,0x46,0x4d,0x46,0x44,0x46,0x70,0xb4,0x82,0xb0,0x26,0x48,0x81,0x46,0x00,0x88,
    0x64,0x21,0x88,0x46,0x41,0x46,0x41,0x43,0x08,0x1c,0x23,0x4e,0x80,0x19,0x23,0x4a,0x02,0x21,-1,-1,-1,-1,0x49,0x46,0x08,0x88,
    0x41,0x46,0x41,0x43,0x08,0x1c,0x80,0x19,0x1f,0x49,0x8a,0x46,0x02,0x21,0x52,0x46,-1,-1,-1,-1, 0x100 };
static const int16_t CTR_OT_ID[] = { 0x10,0xb5,-1,-1,-1,-1,0x04,0x1c,0x07,0x48,0x01,0x88,0x64,0x20,0x48,0x43,0x06,0x49,0x40,0x18,
    0x01,0x21,0x00,0x22,-1,-1,-1,-1,0x84,0x42,0x09,0xd1,0x03,0x49,0x00,0x20, 0x100 };
static const int16_t CTR_RELEARN[] = { 0x00,0xb5,0x81,0xb0,-1,-1,-1,-1,0x07,0x48,0x0a,0x21,-1,-1,-1,-1,0x01,0x20,0x40,0x42,0x00,0x21,
    0x00,0x91,0x00,0x22,0x10,0x23,-1,-1,-1,-1, 0x100 };
static const int16_t CTR_RELEARN_TASK[] = { 0x10,0xb5,0x00,0x06,0x04,0x0e,0x09,0x48,0xc1,0x79,0x80,0x20,0x08,0x40,0x00,0x28,0x08,0xd1,
    0x07,0x48,-1,-1,-1,-1,0x06,0x49,0x07,0x48,0x08,0x60,0x20,0x1c,-1,-1,-1,-1,0x10,0xbc,0x01,0xbc, 0x100 };
static const int16_t CTR_WINDOW_FRAME[] = { 0x00,0xb5,0x07,0x48,0x00,0x78,0x02,0x28,0x0e,0xd1,0x06,0x4a,0x10,0x78,0x04,0x21,0x08,0x43,
    0x10,0x70,0x80,0x21,0x89,0x00,0x00,0x20,-1,-1,-1,-1,0x0b,0xe0,-1,-1,-1,-1,-1,-1,-1,-1,-1,-1,-1,-1,0x80,0x21,0x89,0x00,0x00,0x20,
    0xf0,0x22,-1,-1,-1,-1,0x85,0x21,0x89,0x00,0x00,0x20,0xe0,0x22,-1,-1,-1,-1, 0x100 };
static const int16_t* const CTR[CTR_SIGS] = { CTR_FORGET, CTR_NICKNAME, CTR_OT_ID, CTR_RELEARN, CTR_RELEARN_TASK, CTR_WINDOW_FRAME };

bool pd_center_sig_at(int which, const uint8_t* rom, size_t size, size_t o) {
    const int16_t* sig = CTR[which];
    for (int i = 0; sig[i] != 0x100; i++) {
        if (o + (size_t) i >= size) return false;
        if (sig[i] >= 0 && rom[o + (size_t) i] != sig[i]) return false;
    }
    return true;
}

struct pd_helper_search {
    uint32_t center[CTR_SIGS]; // POKéMON CENTER's: the one place each one's shape is, 1 = another too
    struct pd_qol_search qol;
    struct pd_beep_search beep;
    struct pd_site_search poison;
    struct pd_catch_search ball;
    struct pd_fish_search fish;
};

struct pd_helper_search* pd_helper_search_begin(void) { return calloc(1, sizeof(struct pd_helper_search)); }

// Which search a halfword's top byte can start: most of a ROM is none's, and goes by with one look at the table.
enum { NONE, QOL, BEEP, POISON, BALL, FISH };
static const uint8_t CLASS[256] = {
    [0x20] = BEEP, [0x30] = BEEP, [0x21] = FISH, [0x42] = FISH, [0x7D] = POISON, [0xB5] = QOL,
    [0x28] = BALL, [0x29] = BALL, [0x2A] = BALL, [0x2B] = BALL, [0x2C] = BALL, [0x2D] = BALL, [0x2E] = BALL, [0x2F] = BALL,
};

static void step_one(struct pd_helper_search* t, const uint8_t* rom, size_t size, size_t o) {
    switch (CLASS[rom[o + 1]]) {
    case QOL:
        pd_qol_try(&t->qol, rom, size, o);
        // POKéMON CENTER's: each one starts with a push (xx b5), as the QOL searches do.
        for (int k = 0; k < CTR_SIGS; k++)
            if (rom[o] == (uint8_t) CTR[k][0] && t->center[k] != 1 && pd_center_sig_at(k, rom, size, o))
                t->center[k] = t->center[k] ? 1 : 0x08000000u + (uint32_t) o;
        break;
    case BEEP: pd_beep_try(&t->beep, rom, size, o); break;
    case POISON: pd_poison_try(&t->poison, rom, size, o); break;
    case BALL: pd_catch_try(&t->ball, rom, size, o); break;
    case FISH: pd_fish_try(&t->fish, rom, size, o); break;
    default: break;
    }
}

void pd_helper_search_step(struct pd_helper_search* t, const uint8_t* rom, size_t size, size_t from, size_t to) {
    for (size_t o = from & ~(size_t) 3; o < to && o + 4 <= size; o += 4) {
        uint32_t w;
        memcpy(&w, rom + o, 4); // little-endian, as every device here is
        if (CLASS[w >> 8 & 0xFF] | CLASS[w >> 24]) {
            step_one(t, rom, size, o);
            if (t->ball.at) pd_catch_word(&t->ball, rom, (uint32_t) o, w);
            if (t->fish.bite) pd_fish_word(&t->fish, (uint32_t) o, w);
            step_one(t, rom, size, o + 2);
        } else {
            if (t->ball.at) pd_catch_word(&t->ball, rom, (uint32_t) o, w);
            if (t->fish.bite) pd_fish_word(&t->fish, (uint32_t) o, w);
        }
    }
}

void pd_helper_search_end(struct pd_helper_search* t, const uint8_t* rom, size_t size, uint32_t sites[PD_HELPER_SITES]) {
    memset(sites, 0, PD_HELPER_SITES * sizeof *sites);
    if (!t) return;
    sites[PD_SITE_HM_CHECK] = pd_site_end(&t->qol.check);
    sites[PD_SITE_HM_SURF] = pd_site_end(&t->qol.surf);
    sites[PD_SITE_GETEXP] = pd_qol_getexp_site(&t->qol);
    struct pd_rom_write hm[PD_HM_WRITES_MAX];
    if (!pd_qol_no_hms_at(rom, size, sites[PD_SITE_HM_CHECK], sites[PD_SITE_HM_SURF], hm, PD_HM_WRITES_MAX))
        pd_qol_hm_newer(rom, size, &sites[PD_SITE_HM_NEWER]);
    sites[PD_SITE_EXP_ARRAY] = pd_qol_exp_array(rom, size, &sites[PD_SITE_GETEXP]);
    if (!sites[PD_SITE_GETEXP]) pd_qol_challenge_cap(rom, size, &sites[PD_SITE_CAP_TEST]);
    sites[PD_SITE_BEEP] = pd_beep_end(&t->beep);
    sites[PD_SITE_POISON] = pd_poison_end(&t->poison, rom, size);
    sites[PD_SITE_CATCH] = size < 64 ? 0 : pd_catch_end(&t->ball, rom, size);
    if (pd_fish_end(&t->fish, rom, size)) {
        sites[PD_SITE_BITE] = t->fish.bite;
        sites[PD_SITE_DOTS] = t->fish.dots;
    }
    for (int k = 0; k < CTR_SIGS; k++) sites[PD_SITE_CTR_FORGET + k] = t->center[k];
    free(t);
}

bool pd_helper_sites_kept(const struct pd_game* g) {
    uint32_t sites[PD_HELPER_SITES];
    return pd_romart_facts_get(g, FACT, sites, PD_HELPER_SITES);
}

void pd_helper_sites_keep(const struct pd_game* g, const uint32_t sites[PD_HELPER_SITES]) {
    pd_romart_facts_set(g, FACT, sites, PD_HELPER_SITES);
}

void pd_helper_sites(const struct pd_game* g, uint32_t sites[PD_HELPER_SITES]) {
    if (pd_romart_facts_get(g, FACT, sites, PD_HELPER_SITES)) return;
    struct pd_helper_search* t = pd_helper_search_begin();
    for (size_t o = 0; t && o < g->romSize; o += PK_ROM_PIECE) {
        pk_rom_walk(g->rom, g->romSize, o, PD_HELPER_AHEAD);
        pd_helper_search_step(t, g->rom, g->romSize, o, g->romSize - o < PK_ROM_PIECE ? g->romSize : o + PK_ROM_PIECE);
    }
    const bool found = t != NULL;
    pd_helper_search_end(t, g->rom, g->romSize, sites);
    if (found) pd_helper_sites_keep(g, sites);
}
