// LOOK AT A SAVE's reader (pd_gen8_save.c) against the app's own answers (Gen8SaveDumpTest with GEN8_DUMP=<folder>): each save's
// text written here again and compared line by line.
//
//   pd_gen8_save_test <folder>
#include <dirent.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

#include "../core/pd_gen8_save.h"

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

static char* text;
static size_t at, room;
#define PUT(...) (at += (size_t) snprintf(text + at, room - at, __VA_ARGS__))
static void hex(const char* s) {
    if (!*s) PUT("-");
    for (; *s; s++) PUT("%02x", (unsigned char) *s);
}
static void six(const int* v, int n) { for (int i = 0; i < n; i++) PUT("%s%d", i ? "," : " ", v[i]); }
static const char* yes(bool b) { return b ? "true" : "false"; }

static int mons;
static void mon(const struct pd_g8_save* s, int box, int slot) {
    struct pd_g8_mon m;
    if (!pd_g8_mon(s, box, slot, &m)) return;
    mons++;
    PUT("mon %d %d %s", box, slot, yes(m.badEgg));
    if (m.badEgg) {
        PUT("\n");
        return;
    }
    PUT(" %s %s %d %d %d %d %d %d %d %d %u %d %d", yes(m.egg), yes(m.shiny), m.species, m.form, m.item, m.ability, m.nature, m.statNature, m.gender, m.level, m.exp,
        m.friendship, m.pokerus);
    PUT(" %d %d %u %u %u %s", m.metLevel, m.hp, m.personality, m.tid, m.sid, m.id);
    six(m.ivs, 6), six(m.evs, 6), six(m.stats, 6), six(m.moves, 4), six(m.pp, 4), six(m.ppUps, 4);
    PUT(" "), hex(m.nickname), PUT(" "), hex(m.ot);
    struct pd_set_mon set;
    char buf[16], out[800];
    pd_g8_set_mon(&m, &set);
    pd_set_write(&set, out, sizeof out);
    for (char* p = out; *p; p++) if (*p == '\n') *p = '~';
    PUT(" %s|%s|%s\n", pd_g8_game_name(m.version), pd_g8_ability_name(m.ability, buf, sizeof buf), out);
}

static void whole(const uint8_t* b, size_t len) {
    static struct pd_g8_save s;
    at = 0;
    const char* why = pd_g8_open(&s, b, len);
    if (why) {
        PUT("refused %s\n", why);
        return;
    }
    PUT("save %s %s %s|", s.update, yes(s.intact), s.pearl ? "Shining Pearl" : "Brilliant Diamond");
    hex(s.trainer);
    PUT("|%s|%u|%s|%d|%d|%d|%d|%d|%s\n", s.id, s.money, s.time, s.badges, s.party, s.currentBox, s.seen, s.caught, yes(s.national));
    for (int p = 0; p < PD_G8_POCKETS; p++) {
        static int items[PD_G8_POCKET_ITEMS], counts[PD_G8_POCKET_ITEMS];
        const int n = pd_g8_pocket(&s, p, items, counts, PD_G8_POCKET_ITEMS);
        PUT("pocket %d ", p);
        for (int i = 0; i < n; i++) PUT("%s%d:%d:%s", i ? "," : "", items[i], counts[i], pd_g8_item_name(items[i]));
        PUT("\n");
    }
    for (int i = 0; i < PD_G8_BOXES; i++) {
        char name[80];
        pd_g8_box_name(&s, i, name, sizeof name);
        PUT("box %d ", i), hex(name), PUT("\n");
    }
    for (int i = 0; i < s.party; i++) mon(&s, PD_G8_PARTY, i);
    for (int i = 0; i < PD_G8_BOXES; i++) for (int k = 0; k < PD_G8_BOX_SLOTS; k++) mon(&s, i, k);
}

int main(int argc, char** argv) {
    DIR* d = argc > 1 ? opendir(argv[1]) : NULL;
    if (!d) {
        printf("SKIPPED: no saves (GEN8, see the Makefile)\n");
        return 0;
    }
    text = malloc(room = 4 << 20);
    int files = 0, bad = 0;
    for (struct dirent* e; (e = readdir(d));) {
        char path[1024];
        const size_t n = strlen(e->d_name);
        if (n < 5 || strcmp(e->d_name + n - 4, ".sav")) continue;
        long len = 0, wantLen = 0;
        snprintf(path, sizeof path, "%s/%s", argv[1], e->d_name);
        uint8_t* b = slurp(path, &len);
        uint8_t* was = malloc((size_t) len);
        memcpy(was, b, (size_t) len);
        snprintf(path, sizeof path, "%s/%.*s.txt", argv[1], (int) n - 4, e->d_name);
        char* want = (char*) slurp(path, &wantLen);
        if (!want) return 2;
        whole(b, (size_t) len);
        files++;
        if (memcmp(was, b, (size_t) len)) bad++, printf("FAIL %s: the save changed\n", e->d_name);
        const char *x = want, *y = text;
        for (int line = 1; *x || *y; line++) {
            const size_t a = strcspn(x, "\n"), c = strcspn(y, "\n");
            if (a != c || memcmp(x, y, a)) {
                if (++bad < 12) printf("FAIL %s:%d\n  app: %.*s\n  here: %.*s\n", e->d_name, line, (int) a, x, (int) c, y);
            }
            x += a + (x[a] == '\n');
            y += c + (y[c] == '\n');
        }
        free(b), free(was), free(want);
    }
    closedir(d);
    printf("%d saves, %d Pokémon, %d differ\n", files, mons, bad);
    return bad != 0;
}
