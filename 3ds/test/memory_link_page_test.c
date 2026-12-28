// MEMORY LINK on SAVE EDITOR's JOURNEY page (pd_library_saves.c), driven by its keys on saves held in memory, which are never
// written. With an out dir, a picture of each step.
//
//   pd_memory_link_page_test <out dir, or -> INTO=save=rom FROM=save=rom ...     (codes, as IREO and IRBO) SET_LANG=<FR, DE, ...> and
//   SET_DARK=1 (a desktop's DARK MODE) for the pictures, SET_SMALL=1 for a 3DS's screens
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

#include "../core/pd_canvas.h"
#include "../core/pd_library.h"
#include "../core/pd_library_internal.h"
#include "../core/pd_settings.h"
#include "../core/pd_sha1.h"
#include "../core/pd_style.h"
#include "../core/pd_tr.h"
#include "../desktop/pd_png.h"

#define GAMES 8
static struct { const char* rom; uint8_t *save, *bytes; long saveLen, romLen; } games[GAMES];
static int writes, shot, fails;
static const char* outDir;
static struct pd_library lib;
static struct pd_settings settings;

static void check(bool ok, const char* what) {
    printf("%s %s\n", ok ? "ok  " : "FAIL", what);
    fails += !ok;
}
static uint8_t* slurp(const char* path, long* len) {
    FILE* f = fopen(path, "rb");
    if (!f) return NULL;
    fseek(f, 0, SEEK_END);
    *len = ftell(f);
    fseek(f, 0, SEEK_SET);
    uint8_t* b = malloc((size_t) *len);
    if (fread(b, 1, (size_t) *len, f) != (size_t) *len) *len = 0;
    fclose(f);
    return b;
}
static int game_of(const char* file) {
    for (int i = 0; i < GAMES; i++)
        if (games[i].rom && !strcmp(games[i].rom, file)) return i;
    return 0;
}
static long read_rom(void* ctx, const char* file, long offset, void* buf, long len) {
    (void) ctx;
    const int g = game_of(file);
    if (offset < 0 || offset >= games[g].romLen) return 0;
    if (len > games[g].romLen - offset) len = games[g].romLen - offset;
    memcpy(buf, games[g].bytes + offset, (size_t) len);
    return len;
}
static long read_save(void* ctx, const char* file, uint8_t* buf, long max) {
    (void) ctx;
    const int g = game_of(file);
    if (games[g].saveLen > max) return -1;
    memcpy(buf, games[g].save, (size_t) games[g].saveLen);
    return games[g].saveLen;
}
static bool write_saves(void* ctx, int n, const char* const* files, const uint8_t* const* bytes, const long* lens, char* why, size_t whyLen) {
    (void) ctx, (void) n, (void) files, (void) bytes, (void) lens, (void) why, (void) whyLen;
    writes++;
    return true;
}
static struct pd_library_host host = { .read_rom = read_rom, .read_save = read_save, .write_saves = write_saves, .dsSaves = true };

static void picture(const char* name) {
    static uint32_t a[560 * 460], b[400 * 460], both[(560 + 360) * 460];
    struct pd_canvas ca, cb;
    const bool small = getenv("SET_SMALL") != NULL; // a 3DS's two screens
    const int w = small ? 320 : 528, h = small ? 240 : 440, tw = small ? 400 : 352, th = small ? 240 : 448;
    if (!small) lib_embed(w, h, tw, th);
    lib_hits_clear();
    pd_canvas_init(&cb, tw, th, b);
    lib_saves_draw_top(&lib, &cb);
    pd_canvas_init(&ca, w, h, a);
    for (int i = 0; i < w * h; i++) a[i] = 0x5070A0;
    lib_saves_draw(&lib, &ca);
    if (!strcmp(outDir, "-")) return;
    for (int y = 0; y < th; y++)
        for (int x = 0; x < w + tw; x++) both[y * (w + tw) + x] = x < w ? (y < h ? a[y * w + x] : 0x5070A0) : b[y * tw + x - w];
    char path[900];
    snprintf(path, sizeof path, "%s/%02d-%s.png", outDir, ++shot, name);
    pd_png_write(path, w + tw, th, both);
}
static void key(unsigned k) {
    lib_saves_keys(&lib, k);
    for (int i = 0; i < 4; i++) {
        lib_saves_tick(&lib);
        picture("-");
        if (strcmp(outDir, "-")) { // that one was only for the drawing's own steps
            char path[900];
            snprintf(path, sizeof path, "%s/%02d--.png", outDir, shot--);
            remove(path);
        }
    }
}

int main(int argc, char** argv) {
    if (argc < 4) {
        printf("SKIPPED: no saves (LINK_PAGES, see the Makefile)\n");
        return 0;
    }
    outDir = argv[1];
    lib.settings = &settings;
    lib.host = &host;
    lib.columns = 4;
    pd_settings_defaults(&settings);
    if (getenv("SET_LANG")) settings.language = pd_lang_of_code(getenv("SET_LANG"));
    if (getenv("SET_DARK")) pd_style_enable(true), settings.darkMode = 1;
    pd_look_apply(NULL, &settings);
    for (int i = 0; i < argc - 2 && i < GAMES; i++) {
        char* code = argv[i + 2];
        char* save = strchr(code, '=');
        char* rom = save ? strchr(save + 1, '=') : NULL;
        if (!rom) return 2;
        *save++ = 0;
        *rom++ = 0;
        games[i].rom = rom;
        games[i].save = slurp(save, &games[i].saveLen);
        games[i].bytes = slurp(rom, &games[i].romLen);
        check(games[i].save && games[i].bytes, rom);
        if (!games[i].save || !games[i].bytes) return 1;
        struct pd_library_game* g = &lib.games[i];
        g->file = rom;
        g->supported = g->named = true;
        snprintf(g->title, sizeof g->title, "Pokémon %s Version", !strncmp(code, "IRB", 3) ? "Black" : !strncmp(code, "IRA", 3) ? "White" : !strncmp(code, "IRE", 3) ? "Black 2" : "White 2");
        snprintf(g->code, sizeof g->code, "%s", code);
        g->console = PD_CONSOLE_DS;
        g->size = games[i].romLen;
        lib.list.items[i] = i;
        lib.count = lib.list.count = i + 1;
    }
    lib_saves_reset();
    lib_saves_open(&lib, PD_PAGE_EDITOR);
    key(PD_LIB_A);
    for (int k = 0; k < 3; k++) key(PD_LIB_SELECT); // BAG, TRAINER, JOURNEY
    picture("journey");
    key(PD_LIB_DOWN);
    picture("a-memory");
    key(PD_LIB_UP);
    key(PD_LIB_A);
    check(lib_saves_dialog(&lib), "LINK A SAVE lists the games");
    picture("games");
    key(PD_LIB_B);
    check(!lib_saves_dialog(&lib) && !lib_saves_unsaved(&lib), "B leaves it alone");
    key(PD_LIB_A);
    key(PD_LIB_A);
    check(lib_saves_dialog(&lib), "the one picked is asked about");
    picture("asked");
    key(PD_LIB_B);
    check(!lib_saves_dialog(&lib) && !lib_saves_unsaved(&lib), "CANCEL leaves the save alone");
    for (int k = 0; k < 3; k++) key(PD_LIB_A);
    check(lib_saves_dialog(&lib) && lib_saves_unsaved(&lib), "LINK SAVES is a change, and says so");
    picture("linked");
    key(PD_LIB_A);
    picture("after");
    for (int k = 0; k < 8; k++) {
        key(PD_LIB_DOWN);
        key(PD_LIB_A);
        if (lib_saves_dialog(&lib)) picture("hint"), key(PD_LIB_A);
    }
    for (int k = 0; k < 8; k++) key(PD_LIB_UP);
    key(PD_LIB_A);
    key(PD_LIB_A);
    check(lib_saves_dialog(&lib), "again: nothing new");
    picture("again");
    key(PD_LIB_A);
    if (lib.count > 2) { // another's, over it
        key(PD_LIB_A);
        key(PD_LIB_DOWN);
        key(PD_LIB_A);
        picture("another");
        key(PD_LIB_B);
    }
    key(PD_LIB_B);
    check(lib_saves_dialog(&lib), "leaving asks first");
    check(!writes, "nothing was written");
    printf("%d failed\n", fails);
    return fails != 0;
}
