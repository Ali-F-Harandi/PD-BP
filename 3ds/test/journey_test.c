// JOURNEY (pd_journey.c, pd_library_saves_journey.c) against the app's own reading of real saves, and of copies with a Day Care,
// roaming Pokémon, a Hall of Fame and random flags planted in them (SaveJourneyRealTest with JOURNEY_DUMP=<folder>; each file starts
// with its save's and its ROM's path). Then every BRING BACK and PUT BACK: one bit changed, and kept in the save it writes. The
// saves themselves are only ever read.
//
//   pd_journey_test [<file> ...]
#include <stdarg.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <strings.h>

#include "../core/pd_library.h"
#include "../core/pd_library_internal.h"
#include "../core/pd_library_saves_ds.h"
#include "../core/pd_library_saves_journey.h"
#include "../core/pd_save.h"
#include "../core/pd_sha1.h"
#include "../core/pd_snapshot.h"

static int fails, checks;
static void check(bool ok, const char* what) {
    checks++;
    if (!ok) fails++, printf("FAIL %s\n", what);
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
static uint8_t* wrote;
static long wroteLen;
static bool write_saves(void* ctx, int n, const char* const* files, const uint8_t* const* bytes, const long* lens, char* why, size_t whyLen) {
    (void) ctx, (void) files, (void) why, (void) whyLen;
    if (n != 1) return false;
    free(wrote);
    wrote = malloc((size_t) lens[0]);
    memcpy(wrote, bytes[0], (size_t) lens[0]);
    wroteLen = lens[0];
    return true;
}
static const struct pd_library_host HOST = { .read_rom = read_rom, .load_rom = load_rom, .read_save = read_save, .write_saves = write_saves, .dsSaves = true };

static struct pd_library lib;
static struct pd_save gbaSave;
static struct pd_game names;
static struct pd_save* gba; // NULL = lib_dsed_*'s

static const char* open_save(bool isGba) {
    gba = NULL;
    if (!isGba) {
        lib_dsed_use(0);
        const char* why = lib_dsed_load(&lib, 0);
        if (!why) lib_dsed_cart(&lib, 0);
        return why;
    }
    const struct pd_save_layout* f = pd_save_layout_for(lib.games[0].code);
    if (!f) return "not a game it edits";
    gba = &gbaSave;
    return pd_save_parse(&gbaSave, saveBytes, (size_t) saveLen, f);
}

static char mine[400000];
static size_t mineLen;
static void add(const char* f, ...) {
    va_list a;
    va_start(a, f);
    mineLen += (size_t) vsnprintf(mine + mineLen, sizeof mine - mineLen, f, a);
    va_end(a);
}
#define TF(b) ((b) ? "true" : "false")

static void write_out(const struct pd_journey* j) {
    static const char* const STATES[] = { "NOT_YET", "CAUGHT", "FOUGHT", "GONE" };
    char n[64];
    mineLen = 0;
    mine[0] = 0;
    for (int i = 0; j->t && i < j->t->bossCount; i++) add("B %s|%s|%s\n", j->t->bosses[i].title, j->t->bosses[i].where, TF(j->bossDone[i]));
    for (int i = 0; j->t && i < j->t->onceCount; i++) add("M %s|%s|%s\n", lib_journey_once(gba, &names, j, i, n, sizeof n), STATES[j->met[i]], TF(j->canReturn[i]));
    for (int i = 0; i < j->items; i++) {
        const struct pd_journey_item* t = &j->t->items[j->item[i]];
        add("I %s|%s|%d|%d|%s|%s\n", t->place, t->where, t->item, t->quantity, TF(t->hidden), TF(j->taken[i]));
    }
    for (int i = 0; i < j->dayCares; i++) {
        const struct pd_journey_day_care* d = &j->dayCare[i];
        add("D %s|%s\n", d->name ? d->name : "-", TF(d->egg));
        for (int k = 0; k < d->count; k++) {
            const char* sp = lib_journey_species(gba, &names, d->mons[k].species, n, sizeof n);
            add("d %s|%s|%d|%d\n", sp, d->mons[k].name[0] ? d->mons[k].name : sp, d->mons[k].level, d->mons[k].levelNow);
        }
    }
    add("R %d\n", j->roamers);
    for (int i = 0; i < j->roamers; i++) {
        const struct pd_journey_roaming* r = &j->roaming[i];
        add("r %s|%d|%d|%d|%s\n", lib_journey_species(gba, &names, r->species, n, sizeof n), r->level, r->hp, r->maxHp, TF(r->shiny));
    }
    for (int i = 0; i < j->teams; i++) {
        const struct pd_journey_team* t = &j->team[i];
        if (t->year) add("F %d|%d-%d-%d\n", t->number, t->year, t->month, t->day);
        else add("F %d|-\n", t->number);
        for (int m = 0; m < t->count; m++) {
            const struct pd_journey_fame_mon* f = &t->mons[m];
            if (f->egg) add("f EGG\n");
            else add("f %d|%s|%d|%s\n", f->species, f->name[0] ? f->name : lib_journey_species(gba, &names, f->species, n, sizeof n), f->level, TF(f->shiny));
        }
    }
}

// Alike line by line, the DS carts' own apostrophe aside and in either letter case (the GBA species names differ in it).
static int differences(char* theirs, const char* title) {
    for (char* q; (q = strstr(theirs, "\xE2\x80\x99"));) q[0] = '\'', memmove(q + 1, q + 3, strlen(q + 3) + 1);
    char *a = theirs, *b = mine;
    int bad = 0;
    while (*a || *b) {
        char *ea = strchr(a, '\n'), *eb = strchr(b, '\n');
        size_t la = ea ? (size_t) (ea - a) : strlen(a), lb = eb ? (size_t) (eb - b) : strlen(b);
        if (la != lb || strncasecmp(a, b, la)) {
            if (bad++ < 4) printf("  %s\n    app: %.*s\n    C:   %.*s\n", title, (int) la, a, (int) lb, b);
        }
        a += la + (ea != NULL);
        b += lb + (eb != NULL);
    }
    return bad;
}

static int bits_apart(const uint8_t* a, const uint8_t* b, size_t n) {
    int c = 0;
    for (size_t i = 0; i < n; i++) c += __builtin_popcount((unsigned) (a[i] ^ b[i]));
    return c;
}

// Each one offered goes back by its one flag, each other is refused with nothing changed; all of them are kept in the save written.
static int edits(struct pd_journey* j, bool isGba, int* did) {
    enum { FLAGS = 0x200 };
    static struct pd_journey now;
    uint8_t before[FLAGS];
    int bad = 0;
    for (int kind = 0; kind < 2; kind++)
        for (int i = 0; j->t && i < (kind ? j->items : j->t->onceCount); i++) {
            if (!lib_journey_read(gba, &now)) return 1;
            memcpy(before, now.flags, FLAGS);
            const bool can = kind ? now.taken[i] : now.canReturn[i];
            const char* why = kind ? lib_journey_put_back(gba, &now, i) : lib_journey_bring_back(gba, &now, i);
            const int bits = bits_apart(before, now.flags, FLAGS);
            bad += can ? why || bits != 1 || (kind ? now.taken[i] : now.met[i] != PD_MET_NOT_YET) : !why || bits;
            *did += can;
        }
    if (!*did) return bad;
    write_out(&now);
    char* want = strdup(mine);
    if (isGba) {
        static uint8_t out[PD_SAVE_MAX_SIZE];
        if (pd_save_build(gba, out)) return free(want), bad + 1;
        write_saves(NULL, 1, NULL, (const uint8_t* const[]) { out }, &saveLen, NULL, 0);
    } else {
        if (!lib_dsed_changed()) bad++;
        uint8_t* out;
        size_t size;
        if (lib_dsed_build(&out, &size)) return free(want), bad + 1;
        const long len = (long) size;
        write_saves(NULL, 1, NULL, (const uint8_t* const[]) { out }, &len, NULL, 0);
        free(out);
        lib_dsed_close_all();
    }
    free(saveBytes);
    saveBytes = wrote, saveLen = wroteLen, wrote = NULL;
    if (open_save(isGba) || !lib_journey_read(gba, &now)) return free(want), bad + 1;
    write_out(&now);
    bad += strcmp(want, mine) != 0;
    free(want);
    return bad;
}

static void one(const char* path) {
    long len = 0;
    char* text = (char*) slurp(path, &len);
    if (!text) { check(false, path); return; }
    char *sav = text, *rom = strchr(sav, '\n');
    *rom++ = 0;
    char* theirs = strchr(rom, '\n');
    *theirs++ = 0;
    const char* title = strrchr(path, '/') ? strrchr(path, '/') + 1 : path;
    free(saveBytes), free(romBytes);
    saveBytes = slurp(sav, &saveLen);
    romBytes = slurp(rom, &romLen);
    if (!saveBytes || !romBytes) { check(false, "its save and its ROM"); return; }
    memset(&lib, 0, sizeof lib);
    lib.host = &HOST;
    lib.count = 1;
    struct pd_library_game* g = &lib.games[0];
    g->file = rom;
    g->named = g->supported = true;
    g->size = romLen;
    const bool ds = strstr(rom, ".nds") != NULL, isGba = strstr(rom, ".gba") != NULL;
    g->console = ds ? PD_CONSOLE_DS : isGba ? PD_CONSOLE_GBA : PD_CONSOLE_GBC;
    memcpy(g->code, romBytes + (ds ? 0x0C : isGba ? 0xAC : 0x13F), 4);
    memset(&names, 0, sizeof names);
    if (isGba) pd_game_detect(&names, romBytes, (size_t) romLen);
    else if (!ds) {
        struct pd_sha1 sha;
        pd_sha1_init(&sha);
        pd_sha1_update(&sha, romBytes, (size_t) romLen);
        pd_sha1_hex(&sha, g->sha1);
    }
    const char* why = open_save(isGba);
    static struct pd_journey j;
    if (why) printf("%s: not opened (%s)\n", title, why);
    else if (!lib_journey_read(gba, &j)) check(false, title);
    else {
        write_out(&j);
        int did = 0, bad = differences(theirs, title), wrong = edits(&j, isGba, &did);
        printf("%s: bosses %d, items %d/%d, wins %d; differ %d; %d put back, wrong %d\n", title, j.bossesDone, j.itemsTaken, j.items, j.teams, bad, did, wrong);
        check(!bad && !wrong, title);
    }
    lib_dsed_close_all();
    free(text);
}

int main(int argc, char** argv) {
    for (int i = 1; i < argc; i++) one(argv[i]);
    if (argc < 2) printf("SKIPPED: the real saves (JOURNEYS, see the Makefile)\n");
    printf("%d checks, %d failed\n", checks, fails);
    return fails != 0;
}
