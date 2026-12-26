// THE VAULT's page (pd_library_vault.c) driven by its keys on copies of real saves held in memory: Pokémon ticked, put in,
// taken out, released, put back, a write that fails, UNDO ALL. After every step what the saves and the Vault hold together is
// what it was. With an out dir, a picture of each step.
//
//   pd_vault_page_test <out dir, or -> CODE=save=rom ...
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

#include "../core/pd_canvas.h"
#include "../core/pd_library.h"
#include "../core/pd_library_internal.h"
#include "../core/pd_library_vault.h"
#include "../core/pd_settings.h"
#include "../core/pd_sha1.h"
#include "../core/pd_style.h"
#include "../core/pd_vault_moves.h"
#include "../desktop/pd_png.h"

#define FILES 8
static struct { char rom[600]; char code[5]; uint8_t* save; long len; } files[FILES];
static int fileCount;
static uint8_t* vaultBytes;
static size_t vaultLen;
static bool failWrite;
static int writes;
static struct pd_library lib;
static struct pd_settings settings;
static const char* outDir;
static int shot, fails;

static void check(bool ok, const char* what) {
    if (!ok) fails++;
    printf("%s %s\n", ok ? "ok  " : "FAIL", what);
}

static uint8_t* slurp(const char* path, long* len) {
    FILE* f = fopen(path, "rb");
    if (!f) return NULL;
    fseek(f, 0, SEEK_END);
    *len = ftell(f);
    fseek(f, 0, SEEK_SET);
    uint8_t* b = malloc((size_t) *len + 1);
    if (fread(b, 1, (size_t) *len, f) != (size_t) *len) *len = 0;
    fclose(f);
    return b;
}
static int index_of(const char* rom) {
    for (int i = 0; i < fileCount; i++) if (!strcmp(files[i].rom, rom)) return i;
    return -1;
}

static long read_rom(void* ctx, const char* file, long offset, void* buf, long len) {
    (void) ctx;
    FILE* f = fopen(file, "rb");
    if (!f) return -1;
    long n = fseek(f, offset, SEEK_SET) ? 0 : (long) fread(buf, 1, (size_t) len, f);
    fclose(f);
    return n;
}
static const uint8_t* load_rom(void* ctx, const char* file, size_t* size) {
    (void) ctx;
    static uint8_t* rom;
    long len = 0;
    free(rom);
    rom = slurp(file, &len);
    *size = (size_t) len;
    return rom;
}
static long read_save(void* ctx, const char* file, uint8_t* buf, long max) {
    (void) ctx;
    int i = index_of(file);
    if (i < 0 || files[i].len > max) return -1;
    memcpy(buf, files[i].save, (size_t) files[i].len);
    return files[i].len;
}
static bool has_save(void* ctx, const char* file) { (void) ctx; return index_of(file) >= 0; }
static enum pd_library_vault vault_read(void* ctx, bool startOver, uint8_t** bytes, size_t* len, char* where, size_t whereLen) {
    (void) ctx;
    snprintf(where, whereLen, "saves/pokedaisy-vault");
    if (startOver || !vaultBytes) {
        struct pd_vault* v = pd_vault_new();
        free(vaultBytes);
        vaultBytes = pd_vault_encode(v, &vaultLen);
        pd_vault_free(v);
    }
    *bytes = malloc(vaultLen);
    memcpy(*bytes, vaultBytes, vaultLen);
    *len = vaultLen;
    return PD_LIBRARY_VAULT_READY;
}
static bool vault_write(void* ctx, const uint8_t* vault, size_t n, const char* file, const uint8_t* bytes, size_t len, char* why, size_t whyLen) {
    (void) ctx;
    if (failWrite) {
        snprintf(why, whyLen, "Couldn't put it in place");
        return false;
    }
    free(vaultBytes);
    vaultBytes = malloc(n);
    memcpy(vaultBytes, vault, n);
    vaultLen = n;
    if (file) {
        int i = index_of(file);
        check(files[i].len == (long) len, "the save keeps its length");
        memcpy(files[i].save, bytes, len);
    }
    writes++;
    return true;
}
static const struct pd_library_host HOST = { .read_rom = read_rom, .load_rom = load_rom, .read_save = read_save, .has_save = has_save, .dsSaves = true,
                                             .version = "test", .vault_read = vault_read, .vault_write = vault_write };

// [i]'s Game Boy save on "disk", its cart read once; NULL = not one.
static const struct pd_gbs* gb_save(int i) {
    static struct pd_gbs_cart* carts[FILES];
    static struct pd_gbs s;
    if (!carts[i]) {
        long n = 0;
        uint8_t* rom = slurp(files[i].rom, &n);
        carts[i] = malloc(sizeof *carts[i]);
        const bool ok = pd_gbs_cart_read(carts[i], lib.games[i].sha1, rom, (size_t) n);
        free(rom);
        if (!ok) return NULL;
    }
    return pd_gbs_parse(&s, carts[i], files[i].save, (size_t) files[i].len) ? NULL : &s;
}

// How many Pokémon [i]'s save holds on "disk", and the Vault's file (its boxes).
static int in_save(int i) {
    static struct pd_save g;
    struct pd_ds_save d;
    int n = 0;
    if (lib.games[i].console == PD_CONSOLE_GBC) {
        const struct pd_gbs* s = gb_save(i);
        if (!s) return -1;
        n = pd_gbs_party_count(s);
        for (int b = 0; b < pd_gbs_boxes(s); b++) n += pd_gbs_box_count(s, b);
        return n;
    }
    if (lib.games[i].console == PD_CONSOLE_DS) {
        if (pd_ds_open(&d, files[i].save, (size_t) files[i].len)) return -1;
        n = pd_ds_party_count(&d);
        for (int b = 0; b < d.l.boxes; b++) n += pd_ds_box_count(&d, b);
        pd_ds_close(&d);
        return n;
    }
    if (pd_save_parse(&g, files[i].save, (size_t) files[i].len, pd_save_layout_for(files[i].code))) return -1;
    n = pd_save_party_count(&g);
    for (int b = 0; b < PD_SAVE_BOXES; b++) n += pd_save_box_count(&g, b);
    return n;
}
static int in_vault(int* outs) {
    struct pd_vault* v = NULL;
    if (pd_vault_parse(vaultBytes, vaultLen, &v) != PD_VAULT_OK) return -1;
    int n = pd_vault_count(v);
    if (outs) *outs = pd_vault_outs(v);
    pd_vault_free(v);
    return n;
}

static void picture(const char* name) {
    static uint32_t a[560 * 460], b[360 * 460], both[(560 + 360) * 460];
    struct pd_canvas ca, cb;
    const int w = 528, h = 440, tw = 352, th = 448;
    lib_embed(w, h, tw, th);
    lib_hits_clear();
    pd_canvas_init(&cb, tw, th, b);
    lib_vault_draw_top(&lib, &cb);
    pd_canvas_init(&ca, w, h, a);
    for (int i = 0; i < w * h; i++) a[i] = 0x5070A0;
    lib_vault_draw(&lib, &ca);
    if (!strcmp(outDir, "-")) return;
    for (int y = 0; y < 448; y++)
        for (int x = 0; x < w + tw; x++) both[y * (w + tw) + x] = x < w ? (y < h ? a[y * w + x] : 0x5070A0) : b[y * tw + x - w];
    char path[900];
    snprintf(path, sizeof path, "%s/%02d-%s.png", outDir, ++shot, name);
    pd_png_write(path, w + tw, 448, both);
    printf("     %s: %s\n", name, lib_hint);
}
static void key(unsigned k) {
    lib_vault_keys(&lib, k);
    for (int i = 0; i < 3; i++) lib_vault_tick(&lib);
}
static void save_yes(void) {
    key(PD_LIB_SELECT);
    key(PD_LIB_A);
}
// The game list's cursor on game [i], and in.
static void enter(int i) {
    for (int k = 0; k < 40; k++) key(PD_LIB_UP);
    for (int k = 0; k < i; k++) key(PD_LIB_DOWN);
    key(PD_LIB_A);
}
// From the open save's box: the party.
static void to_party(int boxes, int box) { for (int i = (box + 1 + boxes + 1) % (boxes + 1); i > 0; i--) key(PD_LIB_L); }

int main(int argc, char** argv) {
    if (argc < 3) return 2;
    outDir = argv[1];
    settings.libraryGrid = false;
    lib.settings = &settings;
    lib.host = &HOST;
    lib.columns = 4;
    for (int i = 2; i < argc && fileCount < FILES; i++) {
        char* save = strchr(argv[i], '=');
        char* rom = save ? strchr(save + 1, '=') : NULL;
        if (!rom) return 2;
        *save++ = 0;
        *rom++ = 0;
        const int n = fileCount;
        files[n].save = slurp(save, &files[n].len);
        if (!files[n].save) {
            printf("SKIPPED: no save at %s\n", save);
            return 2;
        }
        snprintf(files[n].rom, sizeof files[n].rom, "%s", rom);
        snprintf(files[n].code, sizeof files[n].code, "%s", argv[i]);
        struct pd_library_game* g = &lib.games[n];
        g->file = files[n].rom;
        g->supported = g->named = true;
        const char* slash = strrchr(rom, '/');
        snprintf(g->title, sizeof g->title, "%s", slash ? slash + 1 : rom);
        if (strchr(g->title, '(')) strchr(g->title, '(')[-1] = 0;
        snprintf(g->code, sizeof g->code, "%s", argv[i]);
        g->console = strstr(rom, ".nds") ? PD_CONSOLE_DS : strstr(rom, ".gb") && !strstr(rom, ".gba") ? PD_CONSOLE_GBC : PD_CONSOLE_GBA;
        if (g->console == PD_CONSOLE_GBC) {
            long size = 0;
            uint8_t* bytes = slurp(rom, &size);
            struct pd_sha1 sha;
            pd_sha1_init(&sha);
            pd_sha1_update(&sha, bytes, (size_t) size);
            pd_sha1_hex(&sha, g->sha1);
            free(bytes);
        }
        g->size = 16 * 1024 * 1024;
        lib.list.items[n] = n;
        fileCount++;
    }
    lib.count = lib.list.count = fileCount;
    int outs;

    check(lib_vault_open(&lib), "the page opens");
    picture("pick-a-game");
    for (int gi = 0; gi < fileCount; gi++) {
        const int had = in_save(gi), kept = in_vault(&outs), before = outs, wrote = writes;
        printf("--- %s: %d Pokémon, %d in the Vault\n", lib.games[gi].title, had, kept);
        enter(gi);
        picture("the-game");
        if (lib_vault_dialog()) {
            check(false, "its save opens");
            key(PD_LIB_A);
            continue;
        }
        // The party's: ticked from the second on (one that can fight stays), put in.
        const struct pd_gbs* gbs = lib.games[gi].console == PD_CONSOLE_GBC ? gb_save(gi) : NULL;
        const int boxes = gbs ? pd_gbs_boxes(gbs) : lib.games[gi].console == PD_CONSOLE_DS ? (!strncmp(files[gi].code, "IR", 2) ? 24 : 18) : 14;
        int box = 0;
        {
            static struct pd_save g;
            struct pd_ds_save d;
            if (gbs) box = pd_gbs_current_box(gbs);
            else if (lib.games[gi].console == PD_CONSOLE_DS) pd_ds_open(&d, files[gi].save, (size_t) files[gi].len), box = pd_ds_current_box(&d), pd_ds_close(&d);
            else pd_save_parse(&g, files[gi].save, (size_t) files[gi].len, pd_save_layout_for(files[gi].code)), box = pd_save_current_box(&g);
        }
        to_party(boxes, box);
        key(PD_LIB_RIGHT);
        key(PD_LIB_A);
        key(PD_LIB_DOWN);
        key(PD_LIB_A);
        picture("ticked");
        key(PD_LIB_Y);
        picture("put-in");
        if (lib_vault_dialog()) key(PD_LIB_A);
        const bool moved = lib_vault_unsaved();
        check(in_save(gi) == had && in_vault(NULL) == kept, "nothing is written before SAVE");
        if (!moved) {
            printf("     (nothing moved: its party can't spare one)\n");
            key(PD_LIB_B);
            if (lib_vault_busy()) key(PD_LIB_B);
            continue;
        }
        // A write that fails changes nothing, and the page still has the move to try again.
        failWrite = true;
        save_yes();
        picture("not-written");
        check(lib_vault_dialog() && in_save(gi) == had && in_vault(NULL) == kept && lib_vault_unsaved(), "a write that fails leaves both as they were");
        key(PD_LIB_A);
        failWrite = false;
        key(PD_LIB_SELECT);
        picture("save-question");
        key(PD_LIB_A);
        check(writes == wrote + 1 && !lib_vault_unsaved(), "SAVE writes them together");
        const int left = in_save(gi), now = in_vault(NULL);
        check(left < had && left + now == had + kept, "what left the save is in the Vault");
        picture("saved");
        // Everything ticked in the Vault's box, taken out where the rules let it; UNDO ALL, then for good.
        key(PD_LIB_X);
        for (int k = 0; k < now; k++) lib_vault_tap(&lib, HIT_SLOT + k); // they fill box 1 from its first place on
        picture("vault-ticked");
        key(PD_LIB_Y);
        picture("taken-out");
        if (lib_vault_dialog()) key(PD_LIB_A);
        check(lib_vault_unsaved(), "those that can go home do");
        save_yes();
        const int back = in_save(gi), rest = in_vault(&outs);
        check(back + rest == left + now && back > left, "what left the Vault is in the save");
        check(outs == before + back - left, "and in TAKEN OUT");
        key(PD_LIB_X);
        picture("taken-out-list");
        key(PD_LIB_A);
        picture("put-back-refused");
        check(lib_vault_dialog(), "one a save has isn't put back");
        key(PD_LIB_A);
        check(!lib_vault_unsaved(), "nothing came of it");
        // In once more and left without saving: as it was.
        key(PD_LIB_X);
        to_party(boxes, back ? -1 : 0);
        key(PD_LIB_B);
        check(!lib_vault_dialog() && !lib_vault_busy(), "BACK goes to the games");
    }
    // One released: it leaves, and TAKEN OUT puts it back.
    {
        const int had = in_save(0), kept = in_vault(NULL);
        enter(0);
        for (int b = 0; b < 15 && !lib_vault_unsaved(); b++) {
            for (int s = 0; s < 2 && !lib_vault_unsaved(); s++) {
                key(PD_LIB_Y);
                if (lib_vault_dialog()) key(PD_LIB_A);
                key(PD_LIB_RIGHT);
            }
            key(PD_LIB_R);
        }
        if (lib_vault_unsaved()) {
            save_yes();
            check(in_vault(NULL) == kept + 1 && in_save(0) == had - 1, "one more put in");
            picture("one-in");
            key(PD_LIB_X);
            lib_vault_tap(&lib, HIT_SLOT + kept);
            lib_vault_tap(&lib, HIT_BUTTON + 1);
            picture("release-question");
            key(PD_LIB_A);
            save_yes();
            check(in_vault(NULL) == kept && in_save(0) == had - 1, "released: it's in no box");
            key(PD_LIB_X);
            key(PD_LIB_A);
            picture("put-back-question");
            key(PD_LIB_A);
            save_yes();
            check(in_vault(NULL) == kept + 1, "PUT BACK has it again");
            picture("put-back");
        } else check(false, "the first game has one to spare");
        lib_vault_ask_quit();
        picture("leave-question");
        key(PD_LIB_B);
        check(!lib.quit, "CANCEL stays");
    }
    lib_vault_close();
    for (int i = 0; i < fileCount; i++) free(files[i].save);
    free(vaultBytes);
    printf(fails ? "%d FAILED\n" : "PASS the Vault's page\n", fails);
    return fails ? 1 : 0;
}
