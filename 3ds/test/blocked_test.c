// make test-blocked: games removed at their makers' request (pd_blocked.h, from the app's BlockedGames.kt) aren't read, whatever
// this core knows of them, and the page that says so fits every screen size and language.
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

#include "../core/pd_blocked.h"
#include "../core/pd_canvas.h"
#include "../core/pd_game.h"
#include "../core/pd_settings.h"
#include "../core/pd_tr.h"
#include "../core/pd_ui.h"

static int wrong, checked;
#define CHECK(ok, ...) do { checked++; if (!(ok)) { wrong++; printf("FAIL "); printf(__VA_ARGS__); printf("\n"); } } while (0)

static uint8_t rom[0x1000];

// [sha1] as the host hands it over (a cached hash): identify takes it as the ROM's.
static void read_game(struct pd_game* g, const char* sha1, const char* code) {
    memset(rom, 0, sizeof rom);
    memcpy(rom + 0xAC, code, 4);
    rom[0xB2] = 0x96;
    memset(g, 0, sizeof *g);
    pd_game_detect(g, rom, 0x1000000);
    g->rom = rom;
    g->romSize = sizeof rom;
    snprintf(g->sha1, sizeof g->sha1, "%s", sha1);
    pd_game_identify(g);
}

static void tap(struct pd_ui* ui, int x, int y) {
    pd_ui_touch(ui, x, y, true);
    pd_ui_touch(ui, x, y, false);
}

static void page(const struct pd_game* g, int w, int h, bool links) {
    static uint32_t px[640 * 480];
    struct pd_settings st;
    pd_settings_defaults(&st);
    struct pd_ui ui;
    pd_ui_init(&ui, &st);
    struct pd_host_info host;
    memset(&host, 0, sizeof host);
    host.hasLinks = links;
    host.perGameSettings = false;
    struct pd_snapshot s;
    memset(&s, 0, sizeof s);
    struct pd_canvas c;
    static uint32_t first[640 * 480];
    const int tabs[] = { PD_TAB_HOME, PD_TAB_PARTY, PD_TAB_BAG, PD_TAB_MAP, PD_TAB_DEX, PD_TAB_GUIDE, PD_TAB_NUZLOCKE };
    for (size_t i = 0; i < sizeof tabs / sizeof *tabs; i++) {
        pd_canvas_init(&c, w, h, px);
        memset(px, 0, sizeof px);
        ui.tab = tabs[i];
        pd_ui_draw(&ui, &c, g, &s, &host);
        // The same page on each: its window, over the bar.
        if (!i) memcpy(first, px, sizeof px);
        else CHECK(!memcmp(first, px, (size_t) w * 120 * 4), "tab %d isn't the notice", tabs[i]);
    }
    if (!links) return;
    ui.action = PD_ACTION_NONE;
    for (int y = h - 60; y < h && ui.action == PD_ACTION_NONE; y += 4) tap(&ui, w / 4, y), ui.tab = PD_TAB_PARTY;
    CHECK(ui.action == PD_ACTION_BLOCKED_LINK, "its link isn't there at %dx%d", w, h);
}

int main(int argc, char** argv) {
    struct pd_game g;
    int roms = 0;
    for (const struct pd_blocked_game* b = pd_blocked_games; b->title; b++) {
        CHECK(*b->reason && (!b->url || !strncmp(b->url, "https://", 8)), "%s has no reason", b->title);
        for (int i = 0; i < PD_BLOCKED_ROMS && b->sha1s[i]; i++) {
            roms++;
            const char* code = strstr(b->title, "EMERALD") ? "BPEE" : "BPRE";
            CHECK(pd_blocked_crc(b->crc32s[i]) == b, "%s: its CRC32 %d", b->title, i);
            read_game(&g, b->sha1s[i], code);
            const struct pd_candidate* k[8];
            CHECK(g.blocked == b && !g.cfg && !g.entry && !g.pickable && !g.retail && !g.shinyBelow && g.unsupported == b->reason &&
                      pd_game_candidates(&g, k, 8) == 0, "%s %d is still read", b->title, i);
            // The hash is a ROM this core knows: the list isn't turning away a typo.
            pd_blocked_enforced = false;
            read_game(&g, b->sha1s[i], code);
            CHECK(!g.blocked && g.cfg, "%s %d isn't a ROM this core knows", b->title, i);
            pd_blocked_enforced = true;
        }
    }
    CHECK(roms >= 10, "%d ROMs", roms);
    read_game(&g, "41cb23d8dccc8ebd7c649cd8fbb58eeace6e2fdc", "BPRE"); // retail FireRed rev 0
    CHECK(!g.blocked && g.cfg, "retail FireRed");
    read_game(&g, "0123456789abcdef0123456789abcdef01234567", "BPEE"); // an unknown build still gets the picker
    CHECK(!g.blocked && g.pickable, "an unknown Emerald hack");

    for (const struct pd_blocked_game* b = pd_blocked_games; b->title; b++)
        for (int lang = 0; lang < PD_LANGS; lang++) {
            pd_tr_apply(lang, 0);
            CHECK(!lang || strcmp(pd_tr(b->reason), b->reason), "%s: no translation %d", b->title, lang);
            read_game(&g, b->sha1s[0], "BPRE");
            page(&g, 320, 240, false);
            page(&g, 341, 256, true);
        }
    if (argc > 1) { // pictures of the page, to look at
        static uint32_t px[320 * 240];
        for (int i = 0; i < 2 * PD_LANGS; i++) {
            struct pd_settings st;
            pd_settings_defaults(&st);
            struct pd_ui ui;
            struct pd_canvas c;
            struct pd_host_info host = { .hasLinks = i & 1 };
            struct pd_snapshot s = { 0 };
            pd_ui_init(&ui, &st);
            pd_tr_apply(i / 2, 0);
            pd_canvas_init(&c, 320, 240, px);
            pd_ui_draw(&ui, &c, &g, &s, &host);
            char path[1024];
            snprintf(path, sizeof path, "%s/blocked-%d.ppm", argv[1], i);
            FILE* f = fopen(path, "wb");
            if (!f) return 1;
            fprintf(f, "P6 320 240 255\n");
            for (int p = 0; p < 320 * 240; p++) fputc(px[p] >> 16 & 255, f), fputc(px[p] >> 8 & 255, f), fputc(px[p] & 255, f);
            fclose(f);
        }
    }
    printf("%s removed games: %d ROMs, %d checks, %d wrong\n", wrong ? "FAIL" : "PASS", roms, checked, wrong);
    return wrong != 0;
}
