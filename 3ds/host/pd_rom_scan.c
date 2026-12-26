#include "pd_rom_scan.h"

#include <stdio.h>
#include <string.h>

#include "../../linux/wild.h"
#include "../../shared/src/commonMain/cpp/pk_rom_touch.h"
#include "../core/pd_romart.h"
#include "../core/pd_sha1.h"
#include "pd_helper_scan.h"
#include "pd_mixer.h"
#include "pd_rom_options.h"

// What every search gets at a time: small enough for the 3DS's 16 KB data cache, so only the first of them waits for memory.
#define STRETCH 0x1000u
// How far the host reads ahead of the searches.
#define AHEAD (16 * PK_ROM_PIECE)

static bool kept(const struct pd_game* g, const char* name) {
    uint32_t v;
    return pd_romart_fact_get(g, name, &v);
}

void pd_tms_keep(const struct pd_game* g, const struct pd_rom_write* w, int n) {
    for (int i = 0; i < n; i++) {
        char name[16];
        snprintf(name, sizeof name, "tms%d", i);
        pd_romart_fact_set(g, name, w[i].addr - 6); // the site; the write is its `bhi`
    }
    pd_romart_fact_set(g, "tms", (uint32_t) n);
}

uint32_t pd_rom_scan(struct pd_game* g, bool gpsp, void (*ahead)(const void* at, size_t len)) {
    const uint8_t* rom = g->rom;
    const size_t size = g->romSize;
    if (!rom || size < 0x1000) return 0;
    const bool hash = strlen(g->sha1) != 40;
    const bool art = hash || !pd_romart_kept(g);
    const bool mixer = hash || !kept(g, "mixer") || !kept(g, "mixstock") || !kept(g, "mixhq");
    const bool wild = hash || !kept(g, "wild2");
    const bool tms = hash || !kept(g, "tms");
    const bool test = gpsp && (hash || !kept(g, "selftest"));
    const bool helpers = hash || !pd_helper_sites_kept(g);
    // One of them alone is its own code's pass, which may end early.
    if (!hash && art + mixer + wild + tms + test + helpers < 2) return 0;

    struct pd_sha1 sha;
    uint32_t crc = 0;
    pd_sha1_init(&sha);
    struct pd_art_search* arts = art ? pd_romart_every_begin(rom, size) : NULL;
    struct pd_mixer_search mix = { 0 };
    struct pk_wild_search wilds;
    pk_wild_search_begin(&wilds, rom, size);
    struct pd_tm_search tm;
    pd_tm_search_begin(&tm, rom, size);
    struct pd_selftest_search selftest = { 0 };
    struct pd_helper_search* helper = helpers ? pd_helper_search_begin() : NULL;

    for (size_t at = 0; at < size; at += PK_ROM_PIECE) {
        const size_t end = size - at < PK_ROM_PIECE ? size : at + PK_ROM_PIECE;
        if (ahead && end < size) ahead(rom + end, size - end < AHEAD ? size - end : AHEAD);
        pk_rom_walk(rom, size, at, PK_WILD_AHEAD); // the furthest any of them looks past where it is
        for (size_t o = at; o < end; o += STRETCH) {
            const size_t to = end - o < STRETCH ? end : o + STRETCH;
            if (hash) {
                pd_sha1_update(&sha, rom + o, to - o);
                crc = pd_crc32_add(crc, rom + o, to - o);
            }
            if (art) pd_romart_every_step(arts, o, to);
            if (mixer) pd_mixer_search_step(&mix, rom, size, o, to);
            if (wild) pk_wild_search_step(&wilds, rom, size, o, to);
            if (tms) pd_tm_search_step(&tm, rom, size, o, to);
            if (test) pd_selftest_search_step(&selftest, rom, size, o, to);
            if (helper) pd_helper_search_step(helper, rom, size, o, to);
        }
    }
    if (ahead) ahead(NULL, 0);

    if (hash) pd_sha1_hex(&sha, g->sha1);
    if (art) pd_romart_every_end(arts, g->sha1);
    if (mixer) {
        uint32_t found[3];
        pd_mixer_search_end(&mix, found);
        pd_romart_fact_set(g, "mixer", found[0]);
        pd_romart_fact_set(g, "mixstock", found[1]);
        pd_romart_fact_set(g, "mixhq", found[2]);
    }
    if (wild) pd_romart_fact_set(g, "wild2", pk_wild_search_end(&wilds));
    if (tms) {
        struct pd_rom_write w[PD_TM_SITES_MAX];
        pd_tms_keep(g, w, pd_tm_search_end(&tm, rom, size, w));
    }
    if (test) {
        struct pd_rom_write w[2];
        pd_romart_fact_set(g, "selftest", pd_selftest_search_end(&selftest, rom, size, w) ? w[0].addr : 0);
    }
    if (helper) {
        uint32_t sites[PD_HELPER_SITES];
        pd_helper_search_end(helper, rom, size, sites);
        pd_helper_sites_keep(g, sites);
    }
    return crc;
}
