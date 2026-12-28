// SETS AS TEXT AND CHECK (pd_set_text.c, pd_library_saves_text.c). Without files: the text read and written by itself. With the
// app's own answers for every Pokémon of real saves (SetTextRealTest with SET_TEXT_OUT=<folder>; each file starts with its save's
// and its ROM's path): the same text, the same CHECK, the same parts of a pasted set taken and refused; copied and pasted back a
// Pokémon stays as it is, and a set put in twice changes nothing the second time. The saves are only ever read.
//
//   pd_set_text_test [<file> ...]
#include <ctype.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

#include "../core/pd_library.h"
#include "../core/pd_library_internal.h"
#include "../core/pd_library_saves_ds.h"
#include "../core/pd_library_saves_text.h"
#include "../core/pd_save.h"
#include "../core/pd_set_text.h"
#include "../core/pd_sha1.h"
#include "../core/pd_snapshot.h"
#include "../core/pd_tables.h"

static int fails, checks;
static void check(bool ok, const char* what) {
    checks++;
    if (ok) return;
    if (++fails <= 40) printf("FAIL %s\n", what);
}

static uint8_t* slurp(const char* path, long* len) {
    FILE* f = fopen(path, "rb");
    if (!f) return NULL;
    fseek(f, 0, SEEK_END);
    *len = ftell(f);
    fseek(f, 0, SEEK_SET);
    uint8_t* b = malloc((size_t) *len + 1);
    if (fread(b, 1, (size_t) *len, f) != (size_t) *len) *len = 0;
    b[*len] = 0;
    fclose(f);
    return b;
}

static uint8_t *saveBytes, *romBytes;
static long saveLen, romLen;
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
#ifdef PD_N3DS_SAVES
#include "../../linux/n3ds/save_cart.h"
static bool ctr_cart(void* ctx, const char* file, int language, struct pd_ctr_cart* out) { return (void) ctx, n3ds_save_cart(file, language, out); }
#endif
static const struct pd_library_host HOST = { .read_rom = read_rom, .load_rom = load_rom, .read_save = read_save, .dsSaves = true,
#ifdef PD_N3DS_SAVES
    .ctr_cart = ctr_cart,
#endif
};

static void parsing(void) {
    struct pd_set s[4];
    int n = pd_set_parse("Hello there\n\nBolt (Pikachu) (F) @ Light Ball\r\nAbility: Static\nLevel: 42\nShiny: Yes\nHappiness: 7\n"
                         "EVs: 252 Atk / 4 Spc\nTimid Nature\nIVs: 0 Atk\n- Fake Out / Surf\n- Hidden Power [Ice]\n\n"
                         "=== [gen4] Team ===\n\nMr. Mime\n- Psychic\n\nFlabébé @ Leftovers\nEVs: lots\n", s, 4);
    check(n == 2, "two sets: a line of words and one with broken EVs aren't");
    check(!strcmp(s[0].species, "Pikachu") && !strcmp(s[0].nickname, "Bolt") && s[0].gender == 1 && !strcmp(s[0].item, "Light Ball"), "the first line");
    check(s[0].level == 42 && s[0].shiny == 1 && s[0].friendship == 7 && !strcmp(s[0].nature, "Timid") && !strcmp(s[0].ability, "Static"), "its lines");
    check(s[0].hasEvs && s[0].evs[1] == 252 && s[0].evs[4] == 4 && s[0].evs[5] == 4 && s[0].evs[0] == 0, "EVs, Special both");
    check(s[0].hasIvs && s[0].ivs[1] == 0 && s[0].ivs[0] == 31, "IVs, the rest 31");
    check(s[0].moveCount == 2 && !strcmp(s[0].moves[0], "Fake Out") && !strcmp(s[0].moves[1], "Hidden Power [Ice]"), "moves");
    check(!strcmp(s[1].species, "Mr. Mime") && s[1].level == -1 && s[1].shiny == -1 && !s[1].hasEvs && s[1].moveCount == 1, "what's left out");
    char* deep = malloc(100001);
    for (int i = 0; i < 100000; i++) deep[i] = "(-:/@\n \xC3"[i % 8];
    deep[100000] = 0;
    pd_set_parse(deep, s, 4);
    deep[60000] = 0;
    pd_set_parse(deep, s, 4);
    free(deep);
}

// The dump's next line, NULL at its end; [until]'s text up to a line that is [mark].
static char* next_line(char** at) {
    char *line = *at, *nl;
    if (!line || !*line) return NULL;
    nl = strchr(line, '\n');
    if (nl) *nl = 0;
    *at = nl ? nl + 1 : NULL;
    return line;
}
static char* block(char** at, const char* mark) {
    char *from = *at, *end = strstr(from, mark);
    if (!end) return *at = NULL;
    *at = end + strlen(mark);
    *end = 0;
    return from;
}

static const char* mark_of(enum pd_set_mark m) {
    return m == PD_SET_WRONG ? "!" : m == PD_SET_ODD ? "?" : m == PD_SET_CHANGE ? "+" : m == PD_SET_REFUSED ? "x" : m == PD_SET_NOTE ? "n" : "-";
}

// Alike but for letter case and the spaces the newer games put in a name ("LIGHTNINGROD").
static bool same_words(const char* a, const char* b) {
    for (;; a++, b++) {
        while (*a == ' ') a++;
        while (*b == ' ') b++;
        if (tolower((unsigned char) *a) != tolower((unsigned char) *b)) return false;
        if (!*a) return true;
    }
}

// The lines as the app wrote them, a refused part's reason left out (the setters say theirs their own way).
static bool same_lines(const struct pd_set_lines* l, char* theirs, const char* order, const char* name) {
    char* at = theirs;
    bool ok = true;
    for (const char* o = order; *o; o++)
        for (int i = 0; i < l->count; i++) {
            char mine[400], *line;
            if (mark_of(l->at[i].mark)[0] != *o && !(*o == '*')) continue;
            snprintf(mine, sizeof mine, "%s %s", mark_of(l->at[i].mark), l->at[i].text);
            line = next_line(&at);
            if (mine[0] == 'x' && line) {
                if (strstr(mine, ". ")) *strstr(mine, ". ") = 0;
                if (strstr(line, ". ")) *strstr(line, ". ") = 0;
            }
            if (line && same_words(line, mine)) continue;
            if (ok) {
                if (getenv("SET_TEXT_ALL")) for (int q = 0; q < l->count; q++) printf("      %s %s\n", mark_of(l->at[q].mark), l->at[q].text);
                printf("  %s\n    app: %s\n    C:   %s\n", name, line ? line : "(none)", mine);
                ok = false;
            }
        }
    char* rest = next_line(&at);
    if (rest && ok) printf("  %s\n    app: %s\n    C:   (none)\n", name, rest), ok = false;
    return ok;
}

static void plain(char* s) { // the carts' own apostrophe
    for (char* q; (q = strstr(s, "\xE2\x80\x99"));) q[0] = '\'', memmove(q + 1, q + 3, strlen(q + 3) + 1);
}

static void saves(const char* path) {
    long len = 0;
    char* text = (char*) slurp(path, &len);
    if (!text) { check(false, "the app's file opens"); return; }
    char *at = text, *sav = next_line(&at), *rom = next_line(&at);
    free(saveBytes), free(romBytes);
    saveBytes = sav ? slurp(sav, &saveLen) : NULL;
    const bool ctr = rom && strstr(rom, ".3ds") != NULL; // too big to hold: its cart is read by the host
    romBytes = ctr ? calloc(1, romLen = 0x200) : rom ? slurp(rom, &romLen) : NULL;
    const char* slash = strrchr(path, '/');
    const char* title = slash ? slash + 1 : path;
    if (!saveBytes || !romBytes) { check(false, "its save and its ROM"); return; }
    static struct pd_library lib;
    memset(&lib, 0, sizeof lib);
    lib.host = &HOST;
    lib.count = 1;
    struct pd_library_game* g = &lib.games[0];
    g->file = rom;
    g->named = g->supported = true;
    g->size = romLen;
    const bool ds = strstr(rom, ".nds") != NULL, gba = strstr(rom, ".gba") != NULL;
    g->console = ctr ? PD_CONSOLE_3DS : ds ? PD_CONSOLE_DS : gba ? PD_CONSOLE_GBA : PD_CONSOLE_GBC;
    memcpy(g->code, romBytes + (ds ? 0x0C : gba ? 0xAC : 0x13F), 4);
    if (ctr) snprintf(g->code, sizeof g->code, "%s", strstr(rom, "Sun") || strstr(rom, "Moon") ? "BND" : "EKJ");
    static struct pd_save save, before;
    struct pd_game names;
    const char* why;
    memset(&names, 0, sizeof names);
    if (gba) {
        pd_game_detect(&names, romBytes, (size_t) romLen);
        const struct pd_save_layout* f = pd_save_layout_for(g->code);
        why = f ? pd_save_parse(&save, saveBytes, (size_t) saveLen, f) : "not a game it edits";
    } else {
        if (!ds && !ctr) {
            struct pd_sha1 sha;
            pd_sha1_init(&sha);
            pd_sha1_update(&sha, romBytes, (size_t) romLen);
            pd_sha1_hex(&sha, g->sha1);
        }
        lib_dsed_use(0);
        why = lib_dsed_load(&lib, 0);
        if (!why) lib_dsed_cart(&lib, 0);
    }
    if (why) {
        printf("%s: not opened (%s)\n", title, why);
        lib_dsed_close_all();
        free(text);
        return;
    }
    struct pd_save* s = gba ? &save : NULL;
    int mons = 0, texts = 0, looks = 0, plans = 0, stays = 0, twice = 0;
    while (at && !strncmp(at, "@@ ", 3)) {
        const int place = atoi(next_line(&at) + 3);
        char *theirs = block(&at, "%%\n"), *look = block(&at, "&&\n"), *set = block(&at, "&&\n"), name[200];
        char* plan = at; // up to the next Pokémon
        char* next = strstr(plan, "\n@@ ");
        if (next) next[0] = 0, at = next + 1;
        else at = !strncmp(plan, "@@ ", 3) ? plan : NULL;
        struct pd_set_mon m;
        static char mine[4096];
        static struct pd_set_lines lines;
        mons++;
        snprintf(name, sizeof name, "%s, place %d", title, place);
        if (!lib_set_mon(s, &names, place, &m)) { check(false, name); continue; }
        pd_set_write(&m, mine, sizeof mine);
        plain(theirs), plain(mine);
        if (strcmp(mine, theirs) && texts++ < 3) printf("  %s\n--- app\n%s--- C\n%s", name, theirs, mine);
        pd_set_check(&m, &lines);
        plain(look);
        for (int i = 0; i < lines.count; i++) plain(lines.at[i].text);
        looks += !same_lines(&lines, look, "*", name);
        int changes = 0;
        if (!set[0]) continue; // only to look at
        if (gba) before = save;
        const char* no = lib_set_paste(s, &names, place, mine, true, &lines, &changes);
        stays += no || changes || lines.count || (gba && memcmp(&before, &save, sizeof save));
        no = lib_set_paste(s, &names, place, set, false, &lines, &changes);
        plans += no || !same_lines(&lines, plan, "+xn", name);
        if (gba) stays += memcmp(&before, &save, sizeof save) != 0;
        else stays += lib_dsed_changed();
        void* kept = gba ? NULL : lib_dsed_keep();
        lib_set_paste(s, &names, place, set, true, &lines, &changes);
        lib_set_paste(s, &names, place, set, false, &lines, &changes);
        // Hidden Power's note aside, all that could go in is in (Gen 2 keeps one Special, which the set has two amounts for).
        if (changes > (m.gen == 2) && twice++ < 3) for (int i = 0; i < lines.count; i++) printf("  %s, again: %s %s\n", name, mark_of(lines.at[i].mark), lines.at[i].text);
        if (gba) save = before;
        else lib_dsed_restore(kept, true);
    }
    printf("%s: %d Pokémon; differ in text %d, CHECK %d, a set %d; not left alone %d, not all in at once %d\n", title, mons, texts, looks, plans, stays, twice);
    if (!mons) { // a save with none yet
        lib_dsed_close_all();
        free(text);
        return;
    }
    check(!texts && !looks && !plans && !stays && !twice, title);
    lib_dsed_close_all();
    free(text);
}

int main(int argc, char** argv) {
    parsing();
    for (int i = 1; i < argc; i++) saves(argv[i]);
    if (argc < 2) printf("SKIPPED: the real saves (SET_TEXTS, see the Makefile)\n");
    printf("%d checks, %d failed\n", checks, fails);
    return fails != 0;
}
