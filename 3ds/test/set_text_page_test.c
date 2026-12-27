// CHECK, COPY AS TEXT and PASTE A SET on SAVE EDITOR's page (pd_library_saves.c), driven by its keys and taps on a real save held
// in memory, which is never written. With an out dir, a picture of each step.
//
//   pd_set_text_page_test <out dir, or -> CODE=save=rom ...     SET_LANG=<FR, DE, ...> and SET_DARK=1 (a desktop's DARK MODE) for the pictures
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
static char board[20000]; // the clipboard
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
static bool copy_text(void* ctx, const char* text) {
    (void) ctx;
    snprintf(board, sizeof board, "%s", text);
    return true;
}
static bool paste_text(void* ctx, char* out, size_t len) {
    (void) ctx;
    snprintf(out, len, "%s", board);
    return true;
}
static struct pd_library_host host = { .read_rom = read_rom, .load_rom = load_rom, .read_save = read_save, .write_saves = write_saves, .dsSaves = true };

static void picture(const char* name) {
    static uint32_t a[560 * 460], b[360 * 460], both[(560 + 360) * 460];
    struct pd_canvas ca, cb;
    const int w = 528, h = 440, tw = 352, th = 448;
    lib_embed(w, h, tw, th);
    lib_hits_clear();
    pd_canvas_init(&cb, tw, th, b);
    lib_saves_draw_top(&lib, &cb);
    pd_canvas_init(&ca, w, h, a);
    for (int i = 0; i < w * h; i++) a[i] = 0x5070A0;
    lib_saves_draw(&lib, &ca);
    if (!strcmp(outDir, "-")) return;
    for (int y = 0; y < 448; y++)
        for (int x = 0; x < w + tw; x++) both[y * (w + tw) + x] = x < w ? (y < h ? a[y * w + x] : 0x5070A0) : b[y * tw + x - w];
    char path[900];
    snprintf(path, sizeof path, "%s/%02d-%s.png", outDir, ++shot, name);
    pd_png_write(path, w + tw, 448, both);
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
        printf("SKIPPED: no saves (SET_PAGES, see the Makefile)\n");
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

        // No clipboard: CHECK alone, the last row before the first (LEVEL).
        host.copy_text = NULL, host.paste_text = NULL;
        lib_saves_reset();
        lib_saves_open(&lib, PD_PAGE_EDITOR);
        key(PD_LIB_A);
        for (int k = 0; k < 40 && !lib_saves_scroll(&lib); k++) { // the party is a step from the current box
            key(PD_LIB_Y);
            if (lib_saves_dialog(&lib)) key(PD_LIB_A);
            if (!lib_saves_scroll(&lib)) key(PD_LIB_L);
        }
        check(lib_saves_scroll(&lib) != NULL, "a Pokémon's page opens");
        picture("page");
        const int* rows = lib_saves_scroll(&lib);
        key(PD_LIB_UP);
        key(PD_LIB_A);
        if (lib_saves_dialog(&lib)) { // a GBA box Pokémon's last row is RELEASE
            key(PD_LIB_B);
            key(PD_LIB_UP);
            key(PD_LIB_A);
        }
        check(!lib_saves_dialog(&lib) && lib_saves_scroll(&lib) && lib_saves_scroll(&lib) != rows, "CHECK opens");
        picture("check");
        for (int k = 0; k < 6; k++) key(PD_LIB_DOWN);
        picture("check-end");
        key(PD_LIB_R);
        picture("check-next");
        key(PD_LIB_L);
        key(PD_LIB_B);
        check(lib_saves_scroll(&lib) == rows, "BACK goes to the page");

        host.copy_text = copy_text, host.paste_text = paste_text;
        lib_saves_open(&lib, PD_PAGE_EDITOR);
        board[0] = 0;
        key(PD_LIB_DOWN); // from CHECK: COPY AS TEXT
        picture("more");
        key(PD_LIB_A);
        check(lib_saves_dialog(&lib) && strstr(board, "Level: "), "COPY AS TEXT copies it");
        picture("copied");
        key(PD_LIB_A);
        // Pasted back it changes nothing: PASTE A SET is the last row on a GBA box Pokémon's page but RELEASE.
        key(PD_LIB_DOWN);
        key(PD_LIB_A);
        if (lib_saves_dialog(&lib)) { // that was COPY THE PARTY
            check(strstr(board, "\n\n") != NULL, "COPY THE PARTY copies them all");
            key(PD_LIB_A);
            key(PD_LIB_DOWN);
            key(PD_LIB_A);
        }
        picture("paste-same");
        check(!lib_saves_dialog(&lib) && !lib_saves_unsaved(&lib), "its own set changes nothing");
        key(PD_LIB_A);
        check(!lib_saves_dialog(&lib) && !lib_saves_unsaved(&lib), "and nothing did");
        char first[64];
        snprintf(first, sizeof first, "%.*s", (int) strcspn(board, "\n@"), board);
        snprintf(board, sizeof board, "%s @ Leftovers\nLevel: 100\nShiny: Yes\nEVs: 252 Atk / 4 Def / 252 Spe\nJolly Nature\nIVs: 30 HP\n- Protect\n- Surf\n", first);
        key(PD_LIB_A);
        picture("paste");
        key(PD_LIB_B);
        check(!lib_saves_unsaved(&lib), "CANCEL leaves it");
        key(PD_LIB_A);
        key(PD_LIB_A);
        check(lib_saves_dialog(&lib) && lib_saves_unsaved(&lib) && !writes, "PASTE puts it in, SAVE is still to be asked for");
        picture("pasted");
        key(PD_LIB_A);
        picture("page-after");
        snprintf(board, sizeof board, "hello there");
        key(PD_LIB_A);
        check(lib_saves_dialog(&lib), "words that aren't a set are refused");
        picture("not-a-set");
        key(PD_LIB_A);
    }
    printf("%d failed\n", fails);
    return fails != 0;
}
