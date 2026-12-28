// WONDER CARDS on SAVE EDITOR's TRAINER page (pd_library_saves.c), driven by its keys on a save held in memory, which is never
// written. With an out dir, a picture of each step.
//
//   pd_gifts_page_test <out dir, or -> CODE=save=rom[=card file ...] ...     SET_LANG=<FR, DE, ...> and SET_DARK=1 (a desktop's DARK MODE) for
//   the pictures, SET_SMALL=1 for a 3DS's screens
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

static uint8_t *saveBytes, *romBytes;
static long saveLen, romLen;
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
static long read_rom(void* ctx, const char* file, long offset, void* buf, long len) {
    (void) ctx, (void) file;
    if (offset < 0 || offset >= romLen) return 0;
    if (len > romLen - offset) len = romLen - offset;
    memcpy(buf, romBytes + offset, (size_t) len);
    return len;
}
static const uint8_t* load_rom(void* ctx, const char* file, size_t* size) {
    (void) ctx, (void) file;
    *size = (size_t) romLen;
    return romBytes;
}
static long read_save(void* ctx, const char* file, uint8_t* buf, long max) {
    (void) ctx, (void) file;
    if (saveLen > max) return -1;
    memcpy(buf, saveBytes, (size_t) saveLen);
    return saveLen;
}
static bool write_saves(void* ctx, int n, const char* const* files, const uint8_t* const* bytes, const long* lens, char* why, size_t whyLen) {
    (void) ctx, (void) n, (void) files, (void) bytes, (void) lens, (void) why, (void) whyLen;
    writes++;
    return true;
}
static const char* cardPaths[16];
static int cards, card;
static long cardLen = -1;
static long pick_card(void* ctx, uint8_t* buf, long max) {
    (void) ctx;
    if (cardLen >= 0 || !cards) return memset(buf, 7, (size_t) max), cardLen;
    if (card >= cards) return -1;
    long n = 0;
    uint8_t* b = slurp(cardPaths[card], &n);
    if (!b) return 0;
    memcpy(buf, b, (size_t) (n < max ? n : max));
    free(b);
    return n < max ? n : max;
}
static struct pd_library_host host = { .read_rom = read_rom, .load_rom = load_rom, .read_save = read_save, .write_saves = write_saves, .dsSaves = true, .pick_card = pick_card };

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
    if (argc < 3) {
        printf("SKIPPED: no saves (GIFT_PAGES, see the Makefile)\n");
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
    for (int i = 2; i < argc; i++) {
        char* save = strchr(argv[i], '=');
        char* rom = save ? strchr(save + 1, '=') : NULL;
        if (!rom) return 2;
        *save++ = 0;
        *rom++ = 0;
        cards = 0;
        for (char* at = strchr(rom, '='); at && cards < 16; at = strchr(at, '=')) *at++ = 0, cardPaths[cards++] = at;
        free(saveBytes), free(romBytes);
        saveBytes = slurp(save, &saveLen);
        romBytes = slurp(rom, &romLen);
        check(saveBytes && romBytes, rom);
        if (!saveBytes || !romBytes) continue;
        struct pd_library_game* g = &lib.games[0];
        memset(g, 0, sizeof *g);
        g->file = rom;
        g->supported = g->named = true;
        snprintf(g->title, sizeof g->title, "%s", argv[i]);
        snprintf(g->code, sizeof g->code, "%s", argv[i]);
        g->console = strstr(rom, ".nds") ? PD_CONSOLE_DS : strstr(rom, ".gba") ? PD_CONSOLE_GBA : PD_CONSOLE_GBC;
        g->size = romLen;
        struct pd_sha1 sha;
        pd_sha1_init(&sha);
        pd_sha1_update(&sha, romBytes, (size_t) romLen);
        pd_sha1_hex(&sha, g->sha1);
        lib.list.items[0] = 0;
        lib.count = lib.list.count = 1;

        lib_saves_reset();
        lib_saves_open(&lib, PD_PAGE_EDITOR);
        key(PD_LIB_A);
        for (int k = 0; k < 2; k++) key(PD_LIB_SELECT); // BAG, TRAINER
        for (int k = 0; k < 5; k++) key(PD_LIB_DOWN);
        picture("trainer");
        // None picked, then what isn't one, then the player's card.
        cardLen = -1, card = cards;
        key(PD_LIB_A);
        check(!lib_saves_dialog(&lib), "none picked: nothing said");
        cardLen = 0;
        key(PD_LIB_A);
        check(lib_saves_dialog(&lib) && !lib_saves_unsaved(&lib), "a file that can't be read says so");
        picture("cant-read");
        key(PD_LIB_A);
        cardLen = 100;
        key(PD_LIB_A);
        check(lib_saves_dialog(&lib) && !lib_saves_unsaved(&lib), "a file that isn't a card says so");
        picture("not-a-card");
        key(PD_LIB_A);
        cardLen = -1;
        for (int c = 0; c < cards; c++) {
            card = c;
            key(PD_LIB_A);
            check(lib_saves_dialog(&lib), cardPaths[c]);
            picture("asked");
            key(PD_LIB_B);
            check(c || !lib_saves_unsaved(&lib), "CANCEL leaves the save alone");
            key(PD_LIB_A);
            key(PD_LIB_A);
            picture("added");
            key(PD_LIB_A);
            picture("list");
        }
        card = 0;
        key(PD_LIB_A);
        picture("again");
        key(PD_LIB_A);
        check(lib_saves_unsaved(&lib) == (cards > 0), "a card added is a change");
        key(PD_LIB_DOWN);
        picture("a-card");
        key(PD_LIB_A);
        check(lib_saves_dialog(&lib), "a card in the list says what it gives");
        picture("a-card-open");
        key(PD_LIB_A);
    }
    check(!writes, "nothing was written");
    printf("%d failed\n", fails);
    return fails != 0;
}
