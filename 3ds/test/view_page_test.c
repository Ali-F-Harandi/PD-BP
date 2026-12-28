// LOOK AT A SAVE's page (pd_library_view.c), driven by its keys on a save file held in memory. With an out dir, a picture of each step.
//
//   pd_view_page_test <out dir, or -> <save> [<other save>] [ICONS=code=rom ...]  SET_LANG=<FR, DE, ...> and SET_DARK=1 (a desktop's
//   DARK MODE) for the pictures, SET_SMALL=1 for a 320x240 screen
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

#include "../core/pd_canvas.h"
#include "../core/pd_library.h"
#include "../core/pd_library_internal.h"
#include "../core/pd_library_view.h"
#include "../core/pd_settings.h"
#include "../core/pd_style.h"
#include "../core/pd_tr.h"
#include "../desktop/pd_png.h"

static struct { uint8_t* b; long len; } files[4];
static int shot, fails, answer = -1, foundCount, written;
static const char* outDir;
static char copied[8000];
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
static long give(int i, uint8_t* buf, long max) {
    const long n = files[i].len < max ? files[i].len : max;
    memcpy(buf, files[i].b, (size_t) n);
    return n;
}
static long pick_save(void* ctx, uint8_t* buf, long max) { (void) ctx; return answer < 0 ? -1 : give(answer, buf, max); }
static int find_saves(void* ctx, bool (*wanted)(long), char (*places)[200], int max) {
    (void) ctx, (void) max;
    if (!wanted(files[0].len) || wanted(files[0].len - 1)) return -1;
    for (int i = 0; i < foundCount; i++) snprintf(places[i], 200, "Backups/2026-12-%02d of a console with a long name/SaveData.bin", i + 1);
    return foundCount;
}
static long found_save(void* ctx, int i, uint8_t* buf, long max) { (void) ctx, (void) i; return give(0, buf, max); }
static bool copy_text(void* ctx, const char* text) {
    (void) ctx;
    snprintf(copied, sizeof copied, "%s", text);
    return true;
}
static bool write_saves(void* ctx, int n, const char* const* f, const uint8_t* const* b, const long* l, char* why, size_t len) {
    (void) ctx, (void) n, (void) f, (void) b, (void) l, (void) why, (void) len;
    written++;
    return true;
}
static long read_rom(void* ctx, const char* file, long offset, void* buf, long len) {
    (void) ctx;
    FILE* f = fopen(file, "rb");
    if (!f) return -1;
    fseek(f, offset, SEEK_SET);
    const size_t n = fread(buf, 1, (size_t) len, f);
    fclose(f);
    return (long) n;
}
static struct pd_library_host host = { .read_rom = read_rom, .pick_save = pick_save, .find_saves = find_saves, .found_save = found_save,
                                       .copy_text = copy_text, .write_saves = write_saves };

static void picture(const char* name) {
    static uint32_t a[560 * 460], b[400 * 460], both[(560 + 360) * 460];
    struct pd_canvas ca, cb;
    const bool small = getenv("SET_SMALL") != NULL;
    const int w = small ? 320 : 528, h = small ? 240 : 440, tw = small ? 400 : 352, th = small ? 240 : 448;
    if (!small) lib_embed(w, h, tw, th);
    pd_canvas_init(&cb, tw, th, b);
    lib_view_draw_top(&lib, &cb);
    lib_hits_clear();
    pd_canvas_init(&ca, w, h, a);
    for (int i = 0; i < w * h; i++) a[i] = 0x5070A0;
    lib_view_draw(&lib, &ca);
    if (!name || !strcmp(outDir, "-")) return;
    for (int y = 0; y < th; y++)
        for (int x = 0; x < w + tw; x++) both[y * (w + tw) + x] = x < w ? (y < h ? a[y * w + x] : 0x5070A0) : b[y * tw + x - w];
    char path[900];
    snprintf(path, sizeof path, "%s/%02d-%s.png", outDir, ++shot, name);
    pd_png_write(path, w + tw, th, both);
}
static void key(unsigned k) { lib_view_keys(&lib, k), picture(NULL); }
// A tap where the page says [hit] is.
static bool tap(int hit) {
    for (int y = 0; y < 440; y += 3)
        for (int x = 0; x < 528; x += 3)
            if (lib_hit_at(x, y) == hit) return lib_view_tap(&lib, hit), picture(NULL), true;
    return false;
}

int main(int argc, char** argv) {
    if (argc < 3) {
        printf("SKIPPED: no save (VIEW_PAGES, see the Makefile)\n");
        return 0;
    }
    outDir = argv[1];
    lib.settings = &settings;
    lib.host = &host;
    pd_settings_defaults(&settings);
    if (getenv("SET_LANG")) settings.language = pd_lang_of_code(getenv("SET_LANG"));
    if (getenv("SET_DARK")) pd_style_enable(true), settings.darkMode = 1;
    pd_look_apply(NULL, &settings);
    int n = 0;
    for (int i = 2; i < argc && n < 3; i++) {
        if (!strncmp(argv[i], "ICONS=", 6)) {
            struct pd_library_game* g = &lib.games[lib.count];
            char* rom = strchr(argv[i] + 6, '=');
            if (!rom) return 2;
            *rom++ = 0;
            g->file = rom;
            g->console = PD_CONSOLE_DS;
            g->supported = true;
            snprintf(g->code, sizeof g->code, "%s", argv[i] + 6);
            lib.count++;
        } else if (!(files[n].b = slurp(argv[i], &files[n].len))) return 1;
        else n++;
    }
    uint8_t* was = malloc((size_t) files[0].len);
    memcpy(was, files[0].b, (size_t) files[0].len);
    files[3].b = calloc(1, 64), files[3].len = 64;

    check(lib_view_open(&lib), "it opens");
    picture("ask");
    key(PD_LIB_A);
    check(!lib_view_busy(), "no file picked: still asking");
    answer = 3;
    key(PD_LIB_A);
    check(!lib_view_busy(), "another file is refused");
    picture("refused");
    key(PD_LIB_DOWN);
    key(PD_LIB_A);
    check(!lib_view_busy(), "a folder with none says so");
    picture("no-save");
    foundCount = 24;
    key(PD_LIB_A);
    check(lib_view_busy(), "several are listed");
    picture("found");
    key(PD_LIB_UP);
    key(PD_LIB_B);
    check(!lib_view_busy(), "B goes back to asking");
    foundCount = 1;
    key(PD_LIB_A);
    check(lib_view_busy(), "one alone opens");
    picture("party");
    key(PD_LIB_A);
    picture("mon");
    for (int i = 0; i < 60; i++) key(PD_LIB_DOWN);
    picture("mon-end");
    key(PD_LIB_A);
    check(copied[0] && strstr(copied, "\n\n"), "COPY THE PARTY copies them");
    picture("copied");
    key(PD_LIB_R);
    key(PD_LIB_B);
    check(lib_view_busy(), "B leaves the Pokémon, not the save");
    for (int i = 0; i < 41; i++) {
        key(PD_LIB_R);
        if (i == 0) picture("box");
        for (int k = 0; k < 6; k++) key(PD_LIB_RIGHT), key(PD_LIB_DOWN);
    }
    check(tap(HIT_BOX_NEXT), "the box's arrow is there to tap");
    picture("box-2");
    check(tap(HIT_SLOT), "so is a place");
    picture("box-mon");
    if (lib_view_busy()) tap(HIT_DONE);
    check(tap(HIT_TAB + 1), "BAG's tab");
    picture("bag");
    for (int i = 0; i < 9; i++) key(PD_LIB_R), key(PD_LIB_DOWN);
    picture("bag-2");
    lib_view_wheel(2000);
    picture(NULL);
    key(PD_LIB_SELECT);
    picture("trainer");
    key(PD_LIB_UP);
    key(PD_LIB_A);
    key(PD_LIB_B);
    check(!lib_view_busy(), "B from the save asks for a file again");
    if (n > 1) {
        answer = 1;
        key(PD_LIB_UP);
        key(PD_LIB_A);
        check(lib_view_busy(), "the other save opens");
        picture("other");
        key(PD_LIB_R);
        picture("other-box");
        key(PD_LIB_A);
        picture("other-mon");
    }
    check(!written && !memcmp(was, files[0].b, (size_t) files[0].len), "nothing was written");
    lib_view_close();
    lib_view_draw(&lib, NULL); // closed: nothing to do
    printf(fails ? "%d FAILED\n" : "view page: ok\n", fails);
    return fails != 0;
}
