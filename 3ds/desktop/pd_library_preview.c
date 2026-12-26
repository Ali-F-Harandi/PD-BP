// pd_library_preview - the 3DS library on real files, both screens a PNG per step (the 400x240 top over the 320x240 bottom):
// GAMES as a list and a grid, SETTINGS and a pick-list, SAVE EDITOR (a Pokémon picked up, the money) and TRADE SAVES. ROMs
// and saves are read where they are and never written: a "write" lands in the out dir.
//
//   pd_library_preview <rom dir> <save dir> <out dir> [<fixture dir> <its ROM>]
//
// The fixture (a RAM dump and its ROM) stands in for a session that just ended: its card (pd_game_card_fill) is the one
// the first FireRed in the list shows.
#include <dirent.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

#include "../core/pd_tr.h"
#include "../core/pd_canvas.h"
#include "../core/pd_game.h"
#include "../core/pd_library.h"
#include "../core/pd_library_internal.h"
#include "../core/pd_library_saves_ds.h"
#include "../core/pd_save.h"
#include "../core/pd_settings.h"
#include "../core/pd_snapshot.h"
#include "../core/pd_style.h"
#include "../core/pd_ui.h"
#include "pd_png.h"

// The library is drawn at its own size (a console's top screen).
#undef TOP_W
#undef TOP_H
#define TOP_W 400
#define TOP_H 240

static const char* romDir;
static const char* saveDir;
static const char* outDir;

static const char* const FILES[] = {
    "Pokemon - FireRed Version (USA, Europe) (Rev 1).gba",
    "Pokemon - Emerald Version (USA, Europe).gba",
    "Pokemon - Ruby Version (USA, Europe) (Rev 1).gba",
    "Pokemon - LeafGreen Version (USA, Europe) (Rev 1).gba",
    "unbound.gba",  // Pokemon Unbound (v2.1.1.1), under a short name as the player's SD card has it
    "monomyth.gba", // Pokemon Monomyth (v1.0)
    "Pokemon Radical Red (v4.1).gba",
};
// What the short names stand for in the ROM dir.
static const char* const REAL[][2] = {
    { "unbound.gba", "Pokemon Unbound (v2.1.1.1).gba" },
    { "monomyth.gba", "Pokemon Monomyth (v1.0).gba" },
};

// PD_DS_ROM / PD_DS_SAVE / PD_DS_OUT: a DS cart and its save, read in place, and where the DS page's PNGs go (they hold the
// cart's art and the save, so keep it outside the repo). dsMode: 0 as is, 1 no save, 2 a save that won't read, 3 no cart art.
#define DS_FILE "Pokemon - HeartGold Version (USA).nds"
#define DS_FILE2 "Pokemon - SoulSilver Version (USA).nds" // TRADE SAVES' second DS save: PD_DS_ROM2 / PD_DSED_SAVE2
static int dsMode;

static void rom_path(const char* file, char* out, size_t len) {
    if (!strcmp(file, DS_FILE) && getenv("PD_DS_ROM")) {
        snprintf(out, len, "%s", getenv("PD_DS_ROM"));
        return;
    }
    if (!strcmp(file, DS_FILE2) && getenv("PD_DS_ROM2")) {
        snprintf(out, len, "%s", getenv("PD_DS_ROM2"));
        return;
    }
    const char* real = file;
    for (size_t i = 0; i < sizeof REAL / sizeof REAL[0]; i++)
        if (!strcmp(REAL[i][0], file)) real = REAL[i][1];
    snprintf(out, len, "%s/%s", romDir, real);
}

static long read_rom(void* ctx, const char* file, long offset, void* buf, long len) {
    (void) ctx;
    char path[1024];
    rom_path(file, path, sizeof path);
    if (dsMode == 3 && !strcmp(file, DS_FILE) && offset >= 0x10) return 0;
    FILE* f = fopen(path, "rb");
    if (!f) return -1;
    fseek(f, offset, SEEK_SET);
    long n = (long) fread(buf, 1, (size_t) len, f);
    fclose(f);
    return n;
}

static bool dsedMode; // the desktop's SAVE EDITOR on a DS save: read_save hands PD_DSED_SAVE over for the DS game

static long read_save(void* ctx, const char* file, uint8_t* buf, long max) {
    (void) ctx;
    if (dsedMode && (!strcmp(file, DS_FILE) || !strcmp(file, DS_FILE2))) {
        FILE* f = fopen(getenv(!strcmp(file, DS_FILE) ? "PD_DSED_SAVE" : "PD_DSED_SAVE2"), "rb");
        if (!f) return -1;
        long n = (long) fread(buf, 1, (size_t) max, f);
        fclose(f);
        return n;
    }
    char base[512], path[1024];
    snprintf(base, sizeof base, "%s", file);
    char* dot = strrchr(base, '.');
    if (dot) *dot = 0;
    static const char* const EXT[] = { ".srm", ".sav" };
    for (int i = 0; i < 2; i++) {
        snprintf(path, sizeof path, "%s/%s%s", saveDir, base, EXT[i]);
        FILE* f = fopen(path, "rb");
        if (!f) continue;
        long n = (long) fread(buf, 1, (size_t) max, f);
        fclose(f);
        return n;
    }
    return -1;
}

static long read_ds_save(void* ctx, const char* file, uint8_t* buf, long max) {
    (void) ctx;
    (void) file;
    if (dsMode == 1 || !getenv("PD_DS_SAVE")) return -1;
    if (dsMode == 2) {
        memset(buf, 0x5A, 4096);
        return 4096;
    }
    FILE* f = fopen(getenv("PD_DS_SAVE"), "rb");
    if (!f) return -1;
    long n = (long) fread(buf, 1, (size_t) max, f);
    fclose(f);
    return n;
}

static int writes;

static bool write_saves(void* ctx, int n, const char* const* files, const uint8_t* const* bytes, const long* lens, char* why, size_t whyLen) {
    (void) ctx;
    (void) why;
    (void) whyLen;
    for (int i = 0; i < n; i++) {
        char path[1024];
        snprintf(path, sizeof path, "%s/written-%d-%s.sav", outDir, ++writes, files[i]);
        FILE* f = fopen(path, "wb");
        if (!f) return false;
        fwrite(bytes[i], 1, (size_t) lens[i], f);
        fclose(f);
    }
    return true;
}

static uint8_t romBuf[32 << 20];

static const uint8_t* load_rom(void* ctx, const char* file, size_t* size) {
    (void) ctx;
    long n = read_rom(NULL, file, 0, romBuf, sizeof romBuf);
    if (n <= 0) return NULL;
    *size = (size_t) n;
    return romBuf;
}

static struct pd_game_card fixtureCard;
static bool hasFixtureCard;

static bool read_card(void* ctx, const char* file, struct pd_game_card* out) {
    (void) ctx;
    if (!hasFixtureCard || strcmp(file, FILES[0])) return false;
    *out = fixtureCard;
    return true;
}

// The console's keyboard: what the player "typed".
static bool edit_text(void* ctx, const char* hint, const char* initial, int max, char* out, size_t outLen) {
    (void) ctx;
    (void) hint;
    (void) initial;
    (void) max;
    snprintf(out, outLen, "DAISY");
    return true;
}

static void settings_changed(void* ctx) { (void) ctx; }
static void cache_changed(void* ctx) { (void) ctx; }

static uint8_t ewram[0x40000], iwram[0x8000];

static bool fixture_read(void* ctx, uint32_t addr, void* out, size_t len) {
    const struct pd_game* g = ctx;
    if (addr >= 0x02000000 && addr + len <= 0x02040000) memcpy(out, ewram + (addr - 0x02000000), len);
    else if (addr >= 0x03000000 && addr + len <= 0x03008000) memcpy(out, iwram + (addr - 0x03000000), len);
    else return pd_rom_read(g, addr, out, len);
    return true;
}

static bool load(const char* path, uint8_t* buf, size_t len) {
    FILE* f = fopen(path, "rb");
    if (!f) return false;
    size_t n = fread(buf, 1, len, f);
    fclose(f);
    return n == len;
}

// A session that just ended: the fixture's RAM read with its ROM, made into the card the library keeps.
static void fixture_card(const char* dir, const char* romFile) {
    char path[1024];
    snprintf(path, sizeof path, "%s/ewram.bin", dir);
    if (!load(path, ewram, sizeof ewram)) return;
    snprintf(path, sizeof path, "%s/iwram.bin", dir);
    if (!load(path, iwram, sizeof iwram)) return;
    static uint8_t rom[32 << 20];
    FILE* f = fopen(romFile, "rb");
    size_t n = f ? fread(rom, 1, sizeof rom, f) : 0;
    if (f) fclose(f);
    if (n < 0xC0) return;
    static struct pd_game g;
    pd_game_detect(&g, rom, n);
    g.rom = rom;
    g.romSize = n;
    pd_game_identify(&g);
    static struct pd_snapshot snap;
    pd_snapshot_read(&snap, &g, fixture_read, &g);
    hasFixtureCard = pd_game_card_fill(&fixtureCard, &g, &snap, 1);
}

static uint32_t topPx[TOP_W * TOP_H], bottomPx[320 * 240], all[TOP_W * TOP_H * 2];
static struct pd_library lib;
static struct pd_settings lib_settings;

// SETTINGS FILE: two files to IMPORT, nothing written.
static bool preview_sf_export(void* ctx) { (void) ctx; return true; }
static int preview_sf_files(void* ctx, char names[][96], char labels[][32], int max) {
    (void) ctx;
    static const char* const LABELS[] = { "2026-12-20", "BEFORE THE LAST IMPORT" };
    int n = max < 2 ? max : 2;
    for (int i = 0; i < n; i++) {
        snprintf(names[i], 96, "pokedaisy-settings-%d.txt", i);
        snprintf(labels[i], 32, "%s", LABELS[i]);
    }
    return n;
}
static bool preview_sf_import(void* ctx, const char* name) { (void) ctx; (void) name; return false; }

static void shot(const char* name) {
    struct pd_canvas b, t;
    pd_canvas_init(&b, 320, 240, bottomPx);
    pd_canvas_init(&t, TOP_W, TOP_H, topPx);
    // The top screen waits for the cursor to rest: let it.
    for (int i = 0; i < 8; i++) {
        lib.frame++;
        pd_library_draw_top(&lib, &t);
    }
    pd_library_draw(&lib, &b);
    pd_library_draw_top(&lib, &t);
    for (int y = 0; y < TOP_H; y++) {
        for (int x = 0; x < TOP_W; x++) all[y * TOP_W + x] = topPx[y * TOP_W + x] & 0xFFFFFF;
        for (int x = 0; x < TOP_W; x++) all[(TOP_H + y) * TOP_W + x] = 0;
        for (int x = 0; x < 320; x++) all[(TOP_H + y) * TOP_W + 40 + x] = bottomPx[y * 320 + x] & 0xFFFFFF;
    }
    char path[1024];
    snprintf(path, sizeof path, "%s/library-%s.png", outDir, name);
    pd_png_write(path, TOP_W, TOP_H * 2, all);
    printf("%s\n", path);
}

static void keys(unsigned k) {
    pd_library_keys(&lib, k);
    for (int i = 0; i < 4; i++) pd_library_tick(&lib); // LOADING's frames
}

// A tap where the last drawing put [x, y] (bottom screen coordinates).
static void tap_at(int x, int y) {
    struct pd_canvas b;
    pd_canvas_init(&b, 320, 240, bottomPx);
    pd_library_draw(&lib, &b); // the hits as the screen shows them now
    pd_library_touch(&lib, x, y, true);
    pd_library_touch(&lib, 0, 0, false);
}

// The current box of the [n]th game the save tools list (GAMES' order, retail Gen 3 layouts): the party is that many L
// presses away.
static int current_box_of(int n) {
    static uint8_t buf[PD_SAVE_MAX_SIZE];
    static struct pd_save sv;
    for (int i = 0; i < lib.list.count; i++) {
        const struct pd_library_game* c = &lib.games[lib.list.items[i]];
        if (c->console != PD_CONSOLE_GBA || !pd_save_layout_for(c->code) || c->size > 16 * 1024 * 1024 || n--) continue;
        long len = read_save(NULL, c->file, buf, sizeof buf);
        if (len > 0 && !pd_save_parse(&sv, buf, (size_t) len, pd_save_layout_for(c->code))) return pd_save_current_box(&sv);
        return 0;
    }
    return 0;
}

static void ds_open(const struct pd_library_host* host) {
    pd_settings_defaults(&lib_settings);
    pd_library_init(&lib, &lib_settings, host);
    lib.batteryPct = 82;
    lib.games[lib.count++].file = DS_FILE;
    pd_library_refresh(&lib);
    for (int i = 0; i < 4; i++) pd_library_tick(&lib);
    keys(PD_LIB_A);
}

static void ds_shots(const struct pd_library_host* host) {
    const char* out = getenv("PD_DS_OUT");
    if (!getenv("PD_DS_ROM") || !out) {
        printf("DS page: skipped (PD_DS_ROM / PD_DS_OUT not set)\n");
        return;
    }
    outDir = out;
    dsMode = 0;
    ds_open(host);
    shot("ds-play");
    keys(PD_LIB_SELECT);
    shot("ds-party");
    keys(PD_LIB_RIGHT);
    shot("ds-party-2");
    keys(PD_LIB_A);
    shot("ds-moves");
    keys(PD_LIB_R);
    shot("ds-moves-next");
    keys(PD_LIB_B);
    keys(PD_LIB_SELECT);
    shot("ds-bag");
    keys(PD_LIB_DOWN);
    keys(PD_LIB_DOWN);
    shot("ds-bag-row");
    keys(PD_LIB_R);
    keys(PD_LIB_R);
    keys(PD_LIB_R);
    shot("ds-bag-tms");
    keys(PD_LIB_RIGHT);
    shot("ds-bag-tms-page");
    keys(PD_LIB_SELECT);
    shot("ds-dex");
    for (int i = 0; i < 24; i++) keys(PD_LIB_DOWN);
    shot("ds-dex-25");
    keys(PD_LIB_RIGHT);
    keys(PD_LIB_RIGHT);
    shot("ds-dex-page");
    keys(PD_LIB_SELECT);
    shot("ds-trainer");
    keys(PD_LIB_SELECT);
    shot("ds-boxes");
    keys(PD_LIB_RIGHT);
    shot("ds-boxes-cursor");
    keys(PD_LIB_A);
    shot("ds-box-detail");
    printf("DS page open: %zu bytes held\n", lib_ds_bytes());
    keys(PD_LIB_B);
    keys(PD_LIB_B);
    printf("DS page closed: %zu bytes held, page %d\n", lib_ds_bytes(), lib.page);
    shot("ds-back-to-games");
    // Back from TWiLight Menu++: the app starts on the game's page (its header not read yet).
    pd_settings_defaults(&lib_settings);
    pd_library_init(&lib, &lib_settings, host);
    lib.batteryPct = 82;
    lib.games[lib.count++].file = DS_FILE;
    pd_library_refresh(&lib);
    bool reopened = pd_library_open_page(&lib, DS_FILE);
    printf("DS page reopened at start: %s\n", reopened ? "yes" : "NO");
    shot("ds-reopened");
    lib_ds_close(&lib);
    const char* const names[] = { "", "ds-nosave", "ds-badsave", "ds-noart" };
    for (int mode = 1; mode <= 3; mode++) {
        dsMode = mode;
        ds_open(host);
        char name[48];
        snprintf(name, sizeof name, "%s-play", names[mode]);
        shot(name);
        keys(PD_LIB_SELECT);
        snprintf(name, sizeof name, "%s-party", names[mode]);
        shot(name);
        if (mode == 3) {
            keys(PD_LIB_SELECT);
            keys(PD_LIB_SELECT);
            snprintf(name, sizeof name, "%s-boxes", names[mode]);
            shot(name);
        }
    }
    lib_ds_close(&lib);
}

// SAVE EDITOR on a DS save, the desktop's way (dsSaves): PD_DS_ROM the cart, PD_DSED_SAVE its save, PD_DSED_OUT the
// shots and the written save. The party, a box, a Pokémon moved into the party and one into the box, one released,
// the money changed, SAVE.
// TRADE SAVES between two DS saves (PD_DS_ROM2 / PD_DSED_SAVE2 the second): the leads traded, then saved.
static void dsed_trade_shots(void) {
    const char* out = getenv("PD_DSED_OUT");
    if (!getenv("PD_DS_ROM") || !getenv("PD_DSED_SAVE") || !getenv("PD_DS_ROM2") || !getenv("PD_DSED_SAVE2") || !out) {
        printf("DS trade: skipped (PD_DS_ROM2 / PD_DSED_SAVE2 not set)\n");
        return;
    }
    outDir = out;
    dsMode = 0;
    dsedMode = true;
    static const struct pd_library_host host = {
        NULL, read_rom, read_save, write_saves, load_rom, read_card, settings_changed, cache_changed, "desktop", NULL, edit_text, NULL, true, NULL, NULL, NULL, NULL, NULL,
    };
    pd_settings_defaults(&lib_settings);
    pd_library_init(&lib, &lib_settings, &host);
    lib.batteryPct = 82;
    lib.games[lib.count++].file = DS_FILE;
    lib.games[lib.count++].file = DS_FILE2;
    pd_library_refresh(&lib);
    for (int i = 0; i < 8; i++) pd_library_tick(&lib);
    tap_at(20, 3 + 2 * 45 + 20); // TRADE SAVES on the rail
    shot("dsed-trade-pick");
    keys(PD_LIB_A);
    shot("dsed-trade-pick-second");
    keys(PD_LIB_A);
    lib_dsed_use(0);
    for (int i = 0, n = lib_dsed_current_box(); i <= n; i++) keys(PD_LIB_L); // side A's party
    keys(PD_LIB_A);                                                          // its lead
    keys(PD_LIB_X);                                                          // the other side
    lib_dsed_use(1);
    for (int i = 0, n = lib_dsed_current_box(); i <= n; i++) keys(PD_LIB_L);
    keys(PD_LIB_A);
    shot("dsed-trade");
    keys(PD_LIB_Y);
    shot("dsed-trade-done");
    keys(PD_LIB_SELECT);
    keys(PD_LIB_A);
    shot("dsed-trade-saved");
    keys(PD_LIB_A);
    // TRADE AND BACK: BOX 1's fifth Pokémon picked alone (a save where it evolves by trading: the first save's).
    keys(PD_LIB_X); // the first side
    keys(PD_LIB_R); // BOX 1
    for (int i = 0; i < 4; i++) keys(PD_LIB_RIGHT);
    keys(PD_LIB_A);
    shot("dsed-trade-back-pick");
    keys(PD_LIB_Y);
    shot("dsed-trade-back-ask");
    keys(PD_LIB_A);
    shot("dsed-trade-back-done");
    keys(PD_LIB_B); // leave without saving
    keys(PD_LIB_A);
    // MISSING on the first save, the second read for what fills it.
    for (int i = 0; i < 8; i++) pd_library_tick(&lib);
    tap_at(20, 3 + 45 + 20); // SAVE EDITOR
    keys(PD_LIB_A);
    keys(PD_LIB_SELECT);
    keys(PD_LIB_SELECT); // TRAINER
    for (int i = 0; i < 4; i++) keys(PD_LIB_DOWN); // MISSING
    keys(PD_LIB_A);
    shot("dsed-missing");
    for (int i = 0; i < 61; i++) keys(PD_LIB_DOWN); // No.065: the first save's own KADABRA, there and back
    shot("dsed-missing-row");
}

static void dsed_shots(void) {
    const char* out = getenv("PD_DSED_OUT");
    if (!getenv("PD_DS_ROM") || !getenv("PD_DSED_SAVE") || !out) {
        printf("DS save editor: skipped (PD_DS_ROM / PD_DSED_SAVE / PD_DSED_OUT not set)\n");
        return;
    }
    outDir = out;
    dsMode = 0;
    dsedMode = true;
    static const struct pd_library_host host = {
        NULL, read_rom, read_save, write_saves, load_rom, read_card, settings_changed, cache_changed, "desktop", NULL, edit_text, NULL, true, NULL, NULL, NULL, NULL, NULL,
    };
    pd_settings_defaults(&lib_settings);
    pd_library_init(&lib, &lib_settings, &host);
    lib.batteryPct = 82;
    lib.games[lib.count++].file = DS_FILE;
    pd_library_refresh(&lib);
    for (int i = 0; i < 8; i++) pd_library_tick(&lib);
    tap_at(20, 3 + 45 + 20); // SAVE EDITOR on the rail
    shot("dsed-pick");
    keys(PD_LIB_A);
    shot("dsed-box");
    for (int i = 0, n = lib_dsed_current_box(); i <= n; i++) keys(PD_LIB_L); // back to the party
    shot("dsed-party");
    keys(PD_LIB_Y); // the lead's page
    shot("dsed-page");
    keys(PD_LIB_RIGHT); // a level up
    keys(PD_LIB_DOWN); // NATURE
    keys(PD_LIB_A);
    shot("dsed-page-nature");
    keys(PD_LIB_DOWN);
    keys(PD_LIB_A);
    shot("dsed-page-natured");
    keys(PD_LIB_DOWN); // GENDER
    keys(PD_LIB_DOWN); // SHINY
    keys(PD_LIB_A);
    shot("dsed-page-shiny");
    keys(PD_LIB_DOWN); // ABILITY
    keys(PD_LIB_A);
    shot("dsed-page-ability");
    keys(PD_LIB_DOWN);
    keys(PD_LIB_DOWN); // NICKNAME
    keys(PD_LIB_A); // typed DAISY
    shot("dsed-page-named");
    keys(PD_LIB_DOWN); // ITEM
    keys(PD_LIB_A);
    shot("dsed-page-item");
    keys(PD_LIB_DOWN);
    keys(PD_LIB_A); // the first item in the bag
    shot("dsed-page-given");
    keys(PD_LIB_DOWN); // HP's IV
    keys(PD_LIB_A);
    shot("dsed-page-number");
    keys(PD_LIB_UP);
    keys(PD_LIB_A);
    shot("dsed-page-done");
    for (int i = 0; i < 12; i++) keys(PD_LIB_DOWN); // past the IVs and EVs to MOVE 1
    keys(PD_LIB_A);
    shot("dsed-page-move");
    keys(PD_LIB_DOWN);
    keys(PD_LIB_DOWN);
    keys(PD_LIB_A);
    shot("dsed-page-moved");
    keys(PD_LIB_B);
    keys(PD_LIB_A); // pick up the lead
    keys(PD_LIB_R);
    shot("dsed-moving");
    keys(PD_LIB_A); // into BOX 1's first place
    shot("dsed-deposited");
    keys(PD_LIB_RIGHT);
    keys(PD_LIB_A); // the next box Pokémon ...
    keys(PD_LIB_L); // ... to the party's end
    keys(PD_LIB_DOWN);
    keys(PD_LIB_DOWN);
    keys(PD_LIB_RIGHT);
    keys(PD_LIB_A);
    shot("dsed-withdrawn");
    keys(PD_LIB_R);
    tap_at(75, 75); // BOX 1's first Pokémon picked up ...
    keys(PD_LIB_B); // ... and put back: the cursor stays on it
    tap_at(92, 225); // RELEASE
    shot("dsed-release");
    keys(PD_LIB_B); // no
    tap_at(190, 225); // BOX
    shot("dsed-box-menu");
    keys(PD_LIB_A); // RENAME THE BOX: "DAISY"
    tap_at(190, 225);
    keys(PD_LIB_DOWN);
    keys(PD_LIB_DOWN);
    keys(PD_LIB_A); // SORT BY LEVEL
    shot("dsed-box-sorted");
    keys(PD_LIB_SELECT);
    shot("dsed-bag");
    keys(PD_LIB_R); // MEDICINE
    keys(PD_LIB_DOWN);
    keys(PD_LIB_A);
    shot("dsed-bag-number");
    keys(PD_LIB_B);
    keys(PD_LIB_Y); // ADD AN ITEM in MEDICINE
    shot("dsed-bag-add");
    keys(PD_LIB_A); // the first
    keys(PD_LIB_UP);
    keys(PD_LIB_A);
    shot("dsed-bag-added");
    keys(PD_LIB_R);
    keys(PD_LIB_R); // TMs & HMs
    keys(PD_LIB_Y);
    shot("dsed-bag-add-tm");
    keys(PD_LIB_B);
    keys(PD_LIB_L);
    keys(PD_LIB_L);
    for (int i = 0; i < 6; i++) keys(PD_LIB_R); // KEY ITEMS
    keys(PD_LIB_A);
    shot("dsed-bag-key");
    keys(PD_LIB_A);
    keys(PD_LIB_SELECT);
    shot("dsed-trainer");
    keys(PD_LIB_A);
    keys(PD_LIB_UP); // the first digit up: +100,000 where there's room
    shot("dsed-money");
    keys(PD_LIB_A);
    keys(PD_LIB_DOWN); // REGISTER
    keys(PD_LIB_A);
    shot("dsed-register");
    keys(PD_LIB_A); // yes
    shot("dsed-registered");
    keys(PD_LIB_DOWN);
    keys(PD_LIB_DOWN); // ALL CAUGHT
    keys(PD_LIB_A);
    shot("dsed-all-caught");
    keys(PD_LIB_A); // yes
    shot("dsed-all-caught-done");
    keys(PD_LIB_X);
    shot("dsed-save");
    keys(PD_LIB_A);
    shot("dsed-saved");
    dsedMode = false;
}

// PD_GB_DIR / PD_GB_OUT: Game Boy carts and their saves (GOLD, CRYSTAL, RED, YELLOW as .gb + .sav), and where the save tools'
// PNGs over them go (outside the repo, as the DS ones).

static void gb_shots(void) {
    const char *dir = getenv("PD_GB_DIR"), *out = getenv("PD_GB_OUT");
    if (!dir || !out) {
        printf("Game Boy save tools: skipped (PD_GB_DIR / PD_GB_OUT not set)\n");
        return;
    }
    static const char* const GAMES[] = { "GOLD.gb", "CRYSTAL.gb", "RED.gb", "YELLOW.gb" };
    static const struct pd_library_host host = {
        NULL, read_rom, read_save, write_saves, load_rom, read_card, settings_changed, cache_changed, "desktop", NULL, edit_text, NULL, false, NULL, NULL, NULL, NULL, NULL,
    };
    romDir = saveDir = dir;
    outDir = out;
    pd_settings_defaults(&lib_settings);
    pd_library_init(&lib, &lib_settings, &host);
    lib.batteryPct = 82;
    for (int i = 0; i < 4; i++) lib.games[lib.count++].file = GAMES[i];
    pd_library_refresh(&lib);
    for (int i = 0; i < 4000; i++) pd_library_tick(&lib);
    for (int gen = 2; gen >= 1; gen--) {
        char name[40];
#define SHOT(n) (snprintf(name, sizeof name, "gb%d-" n, gen), shot(name))
        lib_saves_reset();
        tap_at(20, 3 + 20);
        tap_at(20, 3 + 45 + 20); // SAVE EDITOR
        SHOT("pick");
        if (gen == 1) { // the third game
            keys(PD_LIB_DOWN);
            keys(PD_LIB_DOWN);
        }
        keys(PD_LIB_A);
        SHOT("box");
        for (int i = 0, n = lib_dsed_current_box(); i <= n; i++) keys(PD_LIB_L);
        SHOT("party");
        keys(PD_LIB_Y);
        SHOT("page");
        for (int i = 0; i < (gen == 2 ? 6 : 3); i++) keys(PD_LIB_DOWN);
        keys(PD_LIB_RIGHT);
        SHOT("page-dv");
        for (int i = 0; i < 6; i++) keys(PD_LIB_DOWN);
        keys(PD_LIB_RIGHT);
        SHOT("page-exp");
        keys(PD_LIB_A);
        SHOT("page-exp-number");
        keys(PD_LIB_B);
        for (int i = 0; i < 6; i++) keys(PD_LIB_DOWN);
        keys(PD_LIB_A);
        SHOT("page-move");
        keys(PD_LIB_B);
        keys(PD_LIB_B);
        tap_at(190, 225);
        SHOT("box-menu");
        keys(PD_LIB_B);
        keys(PD_LIB_SELECT);
        SHOT("bag");
        keys(PD_LIB_Y);
        SHOT("bag-add");
        keys(PD_LIB_B);
        keys(PD_LIB_L); // the last pocket
        SHOT("bag-last");
        keys(PD_LIB_SELECT);
        SHOT("trainer");
        keys(PD_LIB_DOWN);
        keys(PD_LIB_DOWN);
        keys(PD_LIB_A);
        SHOT("all-seen");
        keys(PD_LIB_B);
        keys(PD_LIB_DOWN);
        keys(PD_LIB_DOWN);
        keys(PD_LIB_A);
        for (int i = 0; i < 12; i++) keys(0);
        SHOT("missing");
        keys(PD_LIB_B);
        keys(PD_LIB_X); // SAVE
        SHOT("save");
        keys(PD_LIB_A);
        SHOT("saved");
    }
    lib_saves_reset();
    tap_at(20, 3 + 20);
    // TRADE SAVES: Gold with Crystal, then Gold with Red over the Time Capsule.
    tap_at(20, 3 + 2 * 45 + 20);
    shot("gb-trade-pick");
    keys(PD_LIB_A);
    shot("gb-trade-pick-b");
    keys(PD_LIB_DOWN);
    keys(PD_LIB_A);
    for (int side = 0; side < 2; side++) { // each party's first
        for (int i = 0; i < 14; i++) keys(PD_LIB_L);
        keys(PD_LIB_A);
        keys(PD_LIB_X);
    }
    shot("gb-trade");
    keys(PD_LIB_Y);
    shot("gb-trade-done");
    keys(PD_LIB_SELECT); // SAVE: both files
    shot("gb-trade-save");
    keys(PD_LIB_A);
    shot("gb-trade-saved");
    lib_saves_reset();
    tap_at(20, 3 + 20);
    tap_at(20, 3 + 45 + 20);
    keys(PD_LIB_Y);
    for (int i = 0; i < 6; i++) keys(0);
    shot("gb-collection");
}

int main(int argc, char** argv) {
    if (getenv("PD_PREVIEW_LANG")) pd_tr_force(pd_lang_of_code(getenv("PD_PREVIEW_LANG"))); // DE, FR, IT, ES, BR, PT
    if (argc != 4 && argc != 6) {
        fprintf(stderr, "usage: pd_library_preview <rom dir> <save dir> <out dir> [<fixture dir> <its ROM>]\n");
        return 2;
    }
    romDir = argv[1];
    saveDir = argv[2];
    outDir = argv[3];
    if (argc == 6) fixture_card(argv[4], argv[5]);
    static struct pd_settings settings;
    pd_settings_defaults(&settings);
    static struct pd_library_host host = {
        NULL, read_rom, read_save, write_saves, load_rom, read_card, settings_changed, cache_changed, "1.6.0 (3DS)", NULL, edit_text, read_ds_save, false, NULL, NULL,
        preview_sf_export, preview_sf_files, preview_sf_import,
    };
    host.patchDir = getenv("PD_PATCH_DIR"); // PATCH A ROM's .bps files (none without it)
    pd_library_init(&lib, &settings, &host);
    lib.batteryPct = 82;   // the 3DS host reads the console's
    for (size_t i = 0; i < sizeof FILES / sizeof FILES[0]; i++) {
        char path[1024];
        rom_path(FILES[i], path, sizeof path);
        FILE* f = fopen(path, "rb");
        if (!f) {
            printf("skip %s (not in %s)\n", FILES[i], romDir);
            continue;
        }
        fclose(f);
        lib.games[lib.count++].file = FILES[i];
    }
    pd_library_refresh(&lib);
    pd_library_played(&lib, 0, 100);
    pd_library_played(&lib, 4, 50);
    // Name every game by its contents first (the console spreads it over frames).
    for (int i = 0; i < 20000; i++) {
        pd_library_tick(&lib);
        bool done = lib.hashing < 0;
        for (int k = 0; k < lib.count; k++) done &= lib.games[k].named || lib.games[k].console != PD_CONSOLE_GBA;
        if (done) break;
    }
    for (int i = 0; i < lib.count; i++)
        printf("%-60s %-4s %s%s %s\n", lib.games[i].file, lib.games[i].code, lib.games[i].hack ? "HACK " : "", lib.games[i].title,
               lib.games[i].sha1);

    shot("games");
    keys(PD_LIB_DOWN);
    keys(PD_LIB_DOWN);
    shot("games-down");
    // X: the game's GBA CORE pick-list, MGBA picked, then the hint with it.
    keys(PD_LIB_X);
    shot("games-core");
    keys(PD_LIB_DOWN);
    keys(PD_LIB_DOWN);
    keys(PD_LIB_A);
    shot("games-core-mgba");
    keys(PD_LIB_X);
    keys(PD_LIB_UP);
    keys(PD_LIB_UP);
    keys(PD_LIB_A); // back to AUTO
    keys(PD_LIB_R);
    keys(PD_LIB_R);
    keys(PD_LIB_R);
    keys(PD_LIB_R);
    shot("games-hacks");
    keys(PD_LIB_L);
    keys(PD_LIB_L);
    keys(PD_LIB_L);
    keys(PD_LIB_L);
    settings.libraryGrid = true;
    shot("games-grid");
    settings.libraryGrid = false;

    keys(PD_LIB_SELECT);
    keys(PD_LIB_SELECT);
    keys(PD_LIB_SELECT); // SETTINGS
    shot("settings");
    keys(PD_LIB_DOWN);
    keys(PD_LIB_DOWN); // PATCH A ROM: its pick-list of .bps files (PD_PATCH_DIR)
    if (lib.patchCount) {
        keys(PD_LIB_A);
        shot("settings-patch");
        keys(PD_LIB_B);
    }
    keys(PD_LIB_DOWN); // THEME
    keys(PD_LIB_A);
    shot("settings-pick");
    keys(PD_LIB_B);
    // SETTINGS FILE (APP): EXPORT and the files to IMPORT, then back up to THEME.
    int steps = 0;
    for (const char* v; steps < 60; steps++) {
        bool g;
        int c;
        if (!strcmp(lib_settings_label(&lib, lib.settingsSelected, &v, &g, &c), "SETTINGS FILE")) break;
        keys(PD_LIB_DOWN);
    }
    keys(PD_LIB_A);
    shot("settings-file");
    keys(PD_LIB_B);
    for (; steps > 0; steps--) keys(PD_LIB_UP);
    settings.darkMode = true;
    keys(PD_LIB_SELECT); // GAMES, dark
    shot("games-dark");
    settings.darkMode = false;

    // A game picked: LOADING over both screens until it starts.
    {
        struct pd_canvas b, t;
        pd_canvas_init(&b, 320, 240, bottomPx);
        pd_canvas_init(&t, TOP_W, TOP_H, topPx);
        lib.picked = lib.list.items[1];
        pd_library_draw_loading(&lib, &b, &t);
        for (int y = 0; y < TOP_H; y++) {
            for (int x = 0; x < TOP_W; x++) all[y * TOP_W + x] = topPx[y * TOP_W + x] & 0xFFFFFF;
            for (int x = 0; x < TOP_W; x++) all[(TOP_H + y) * TOP_W + x] = 0;
            for (int x = 0; x < 320; x++) all[(TOP_H + y) * TOP_W + 40 + x] = bottomPx[y * 320 + x] & 0xFFFFFF;
        }
        char path[1024];
        snprintf(path, sizeof path, "%s/library-loading.png", outDir);
        pd_png_write(path, TOP_W, TOP_H * 2, all);
        lib.picked = -1;
    }

    // SAVE EDITOR on the first game: the box the PC opens on, a Pokémon moved, the party, a Pokémon's page and its
    // pick-lists, BAG, TRAINER, the box menu, SAVE.
    tap_at(20, 3 + 45 + 20);
    shot("editor-pick");
    // COLLECTION (Y): every save's Pokémon, by game then by level, then back to the game pick.
    keys(PD_LIB_Y);
    keys(0);
    keys(0);
    shot("collection");
    keys(PD_LIB_X);
    keys(PD_LIB_DOWN);
    shot("collection-level");
    keys(PD_LIB_A); // that save in the editor, on that Pokémon
    shot("collection-open");
    keys(PD_LIB_B); // back to the list
    keys(0);
    keys(0);
    shot("collection-back");
    keys(PD_LIB_X);
    keys(PD_LIB_X);
    keys(PD_LIB_B);
    int currentBox = current_box_of(0);
    keys(PD_LIB_A);
    shot("editor");
    keys(PD_LIB_A); // pick up the first Pokémon
    keys(PD_LIB_RIGHT);
    keys(PD_LIB_RIGHT);
    shot("editor-moving");
    keys(PD_LIB_A);
    for (int i = 0; i <= currentBox; i++) keys(PD_LIB_L);
    shot("editor-party");
    keys(PD_LIB_Y); // the lead's page
    shot("editor-mon");
    keys(PD_LIB_DOWN);
    keys(PD_LIB_RIGHT); // the next nature
    for (int i = 0; i < 8; i++) keys(PD_LIB_DOWN); // past NICKNAME and ITEM to the first IV
    keys(PD_LIB_RIGHT);
    shot("editor-mon-ivs");
    keys(PD_LIB_A);
    shot("editor-mon-number");
    keys(PD_LIB_B);
    for (int i = 0; i < 12; i++) keys(PD_LIB_DOWN); // the IVs, the EVs, then MOVE 1
    shot("editor-mon-moves");
    keys(PD_LIB_A);
    shot("editor-mon-move-pick");
    keys(PD_LIB_B);
    keys(PD_LIB_R); // the next Pokémon
    shot("editor-mon-next");
    keys(PD_LIB_B);
    keys(PD_LIB_SELECT);
    shot("editor-bag");
    keys(PD_LIB_R); // BALLS
    keys(PD_LIB_A);
    shot("editor-bag-number");
    keys(PD_LIB_B);
    keys(PD_LIB_Y);
    shot("editor-bag-add");
    keys(PD_LIB_B);
    keys(PD_LIB_SELECT);
    shot("editor-trainer");
    for (int i = 0; i < 4; i++) keys(PD_LIB_DOWN);
    shot("editor-trainer-events");
    // MISSING: the Pokédex's gaps, each with the other saves' Pokémon that fill it.
    keys(PD_LIB_DOWN);
    keys(PD_LIB_A);
    shot("editor-missing");
    for (int i = 0; i < 26; i++) keys(PD_LIB_DOWN); // ALAKAZAM: this save's KADABRA, to Ruby and back
    shot("editor-missing-row");
    keys(PD_LIB_B);
    keys(PD_LIB_SELECT); // back to POKéMON
    keys(PD_LIB_R);      // BOX 1
    tap_at(178, 225); // BOX
    shot("editor-box-menu");
    keys(PD_LIB_A); // RENAME: the keyboard types DAISY
    shot("editor-box-renamed");
    keys(PD_LIB_X); // SAVE
    shot("editor-save");
    keys(PD_LIB_A);
    shot("editor-saved");
    keys(PD_LIB_A);
    keys(PD_LIB_B);

    // TRADE SAVES: Emerald then Ruby.
    tap_at(20, 3 + 2 * 45 + 20);
    keys(PD_LIB_DOWN);
    keys(PD_LIB_A);
    shot("trade-pick-second");
    keys(PD_LIB_DOWN);
    keys(PD_LIB_A);
    keys(PD_LIB_A); // the first Pokémon of the first save
    keys(PD_LIB_X); // the other side
    for (int i = 0; i < 29; i++) keys(PD_LIB_RIGHT); // the box's last place (empty)
    keys(PD_LIB_A);
    shot("trade");
    keys(PD_LIB_Y); // no trade evolution: made at once
    shot("trade-done");
    // FireRed's party KADABRA (a trade evolution) for the other side's second Pokémon: the game's EVOLVE prompt.
    keys(PD_LIB_X); // back to the first side
    for (int i = 0; i <= current_box_of(1); i++) keys(PD_LIB_L);
    keys(PD_LIB_UP);
    keys(PD_LIB_UP); // the party's second place
    keys(PD_LIB_A);
    // Picked alone, KADABRA can go to the other game and come back evolved: Y asks (B: not now).
    shot("trade-back-pick");
    keys(PD_LIB_Y);
    shot("trade-back-ask");
    keys(PD_LIB_B);
    keys(PD_LIB_X);
    keys(PD_LIB_A);
    keys(PD_LIB_Y);
    shot("trade-evolve");
    keys(PD_LIB_A);
    shot("trade-evolved");
    keys(PD_LIB_SELECT);
    shot("trade-save");
    keys(PD_LIB_A);
    shot("trade-saved");
    keys(PD_LIB_A);
    printf("%d saves written to %s\n", writes, outDir);
    ds_shots(&host);
    gb_shots();
    dsed_shots();
    dsed_trade_shots();
    return 0;
}
