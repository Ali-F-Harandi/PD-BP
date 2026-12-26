// PLAYER LOOK (pd_player_look.c) on the retail carts and the hacks the app dresses, PlayerLookTest.everyHeroInEveryGame:
// every hero found whole where it should be, kept, and every game's hero dressed as every other (and with RIVAL LOOK);
// blocks on the ROM, none overlapping, each CRC the file's, the worn palette in. With [APP] (the app's
// app/build/player-look) each patch is compared with the app's own: the blocks byte for byte, the palettes as sets.
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/stat.h>
#include <unistd.h>

#include "../core/pd_mon_art.h"
#include "../core/pd_player_look.h"

static int bad, checked, compared;

static uint8_t* read_rom(const char* dir, const char* name, size_t* n) {
    char p[2048];
    snprintf(p, sizeof p, "%s/%s", dir, name);
    FILE* f = fopen(p, "rb");
    if (!f) return NULL;
    uint8_t* rom = malloc(32 << 20);
    *n = rom ? fread(rom, 1, 32 << 20, f) : 0;
    fclose(f);
    return rom;
}

static const char* const NAMES[PD_LOOK_CHARS] = { "red", "leaf", "brendan", "may", "rs_brendan", "rs_may", "gold", "kris" };

static char* hex(const uint8_t* b, int n) {
    char* s = malloc((size_t) n * 2 + 1);
    for (int i = 0; i < n; i++) sprintf(s + i * 2, "%02X", b[i]);
    return s;
}

// The patch as the app's Patch.toText (pal lines with their froms sorted, so both sides compare as sets).
static char* text_of(const struct pd_look_patch* p, bool playerPal, bool pals) {
    size_t cap = 1 << 16, len = 0;
    char* out = malloc(cap);
    out[0] = 0;
#define APPEND(str)                                                                                                          \
    do {                                                                                                                     \
        const char* _s = (str);                                                                                              \
        size_t _l = strlen(_s);                                                                                              \
        while (len + _l + 1 > cap) out = realloc(out, cap *= 2);                                                             \
        memcpy(out + len, _s, _l + 1);                                                                                       \
        len += _l;                                                                                                           \
    } while (0)
    for (int i = 0; i < p->n; i++) {
        char head[40];
        snprintf(head, sizeof head, "block %08X %08X ", 0x08000000u + p->blocks[i].off, p->blocks[i].crc);
        APPEND(head);
        char* h = hex(p->blocks[i].data, p->blocks[i].len);
        APPEND(h);
        free(h);
        APPEND("\n");
    }
    for (int i = 0; pals && i < p->npals; i++) {
        char* froms[PD_LOOK_FROM];
        for (int f = 0; f < p->pals[i].n; f++) froms[f] = hex(p->pals[i].from[f], 32);
        for (int a = 0; a < p->pals[i].n; a++)
            for (int b = a + 1; b < p->pals[i].n; b++)
                if (strcmp(froms[a], froms[b]) > 0) {
                    char* t = froms[a];
                    froms[a] = froms[b];
                    froms[b] = t;
                }
        APPEND("pal ");
        for (int f = 0; f < p->pals[i].n; f++) {
            APPEND(froms[f]);
            free(froms[f]);
        }
        char* to = hex(p->pals[i].to, 32);
        APPEND(" ");
        APPEND(to);
        APPEND("\n");
        free(to);
    }
    if (playerPal && p->hasPlayerPal) {
        char* h = hex(p->playerPal, 32);
        APPEND("playerpal ");
        APPEND(h);
        APPEND("\n");
        free(h);
    }
    return out;
}

// The app's file with each pal line's froms sorted the same way.
static char* app_text(const char* path) {
    FILE* f = fopen(path, "rb");
    if (!f) return NULL;
    fseek(f, 0, SEEK_END);
    const long n = ftell(f);
    fseek(f, 0, SEEK_SET);
    char* t = malloc((size_t) n + 1);
    t[fread(t, 1, (size_t) n, f)] = 0;
    fclose(f);
    char* out = malloc((size_t) n + 2);
    size_t len = 0;
    for (char* line = strtok(t, "\n"); line; line = strtok(NULL, "\n")) {
        if (!strncmp(line, "pal ", 4)) {
            char* sp = strchr(line + 4, ' ');
            const int nf = (int) (sp - (line + 4)) / 64;
            char froms[PD_LOOK_FROM][65];
            for (int i = 0; i < nf && i < PD_LOOK_FROM; i++) memcpy(froms[i], line + 4 + i * 64, 64), froms[i][64] = 0;
            for (int a = 0; a < nf; a++)
                for (int b = a + 1; b < nf; b++)
                    if (strcmp(froms[a], froms[b]) > 0) {
                        char tmp[65];
                        memcpy(tmp, froms[a], 65);
                        memcpy(froms[a], froms[b], 65);
                        memcpy(froms[b], tmp, 65);
                    }
            len += (size_t) sprintf(out + len, "pal ");
            for (int i = 0; i < nf; i++) len += (size_t) sprintf(out + len, "%s", froms[i]);
            len += (size_t) sprintf(out + len, "%s\n", sp);
        } else {
            len += (size_t) sprintf(out + len, "%s\n", line);
        }
    }
    free(t);
    return out;
}

static void compare(const char* appDir, const char* name, const char* mine) {
    if (!appDir) return;
    char p[2048];
    snprintf(p, sizeof p, "%s/%s", appDir, name);
    char* app = app_text(p);
    if (!app) {
        printf("FAIL %s: no app file\n", name);
        bad++;
        return;
    }
    compared++;
    if (strcmp(app, mine)) {
        printf("FAIL %s: differs from the app's (%zu vs %zu bytes)\n", name, strlen(mine), strlen(app));
        bad++;
    }
    free(app);
}

int main(int argc, char** argv) {
    const char* dir = argc > 1 ? argv[1] : ".";
    const char* appDir = argc > 2 ? argv[2] : NULL;
    char look[] = "/tmp/pd_player_look_XXXXXX";
    if (!mkdtemp(look)) return 2;
    static const struct { const char* key; const char* file; unsigned want; bool dress; } ROMS[] = {
        { "firered", "Pokemon - FireRed Version (USA, Europe) (Rev 1).gba", 3, true },
        { "firered_rev0", "Pokemon - FireRed Version (USA).gba", 3, true },
        { "leafgreen", "Pokemon - LeafGreen Version (USA, Europe) (Rev 1).gba", 3, true },
        { "emerald", "Pokemon - Emerald Version (USA, Europe).gba", 12, true },
        { "ruby", "Pokemon - Ruby Version (USA, Europe) (Rev 1).gba", 48, true },
        { "ruby_rev2", "Pokemon - Ruby Version (USA, Europe) (Rev 2).gba", 48, true },
        { "sapphire", "Pokemon - Sapphire Version (USA, Europe) (Rev 1).gba", 48, true },
        { "heart_and_soul", "Pokemon Heart and Soul (v2.0.6).gba", 192, false },
        { "kaizo", "Pokemon Emerald Kaizo (v2.0).gba", 12, true },
        { "legacy", "Pokemon Emerald Legacy (v1.1.4).gba", 12, true },
        { "imperium", "Pokemon Emerald Imperium (v1.3.1).gba", 12, true },
        { "ultra_violet", "Pokemon Ultra Violet (v1.22).gba", 3, true },
    };
    enum { N = sizeof ROMS / sizeof *ROMS };
    uint8_t* roms[N] = { NULL };
    size_t sizes[N];
    struct pd_look_scan* scans[N] = { NULL };
    for (int r = 0; r < N; r++) {
        roms[r] = read_rom(dir, ROMS[r].file, &sizes[r]);
        if (!roms[r]) {
            printf("skip %s (no ROM)\n", ROMS[r].key);
            continue;
        }
        scans[r] = pd_look_scan_rom(roms[r], sizes[r]);
        if (pd_look_scan_chars(scans[r]) != ROMS[r].want) {
            printf("FAIL %s: heroes %X, want %X\n", ROMS[r].key, pd_look_scan_chars(scans[r]), ROMS[r].want);
            bad++;
        }
        // The scan kept in a file and read back is what the rest of the test builds from; one cut short, or another ROM's
        // (its size), isn't read.
        char kept[64];
        snprintf(kept, sizeof kept, "/tmp/pd_player_look_scan_%d.bin", (int) getpid());
        struct pd_look_scan* back = pd_look_scan_save(scans[r], kept) ? pd_look_scan_load(roms[r], sizes[r], kept) : NULL;
        if (!back || pd_look_scan_chars(back) != pd_look_scan_chars(scans[r]) || pd_look_scan_load(roms[r], sizes[r] - 4, kept)) {
            printf("FAIL %s: the kept scan\n", ROMS[r].key);
            bad++;
        }
        struct stat st;
        if (stat(kept, &st) != 0 || truncate(kept, st.st_size - 4) != 0 || pd_look_scan_load(roms[r], sizes[r], kept)) {
            printf("FAIL %s: a scan cut short was read\n", ROMS[r].key);
            bad++;
        }
        remove(kept);
        if (back) {
            pd_look_scan_free(scans[r]);
            scans[r] = back;
        }
        // The app's art is the retail carts' and Heart and Soul's, never the hacks'.
        if (r < 8) pd_look_keep(scans[r], look);
    }
    const unsigned kept = pd_look_kept(look);
    for (int r = 0; r < N; r++) {
        if (!scans[r] || !ROMS[r].dress) continue;
        for (int me = 0; me < PD_LOOK_CHARS; me++) {
            if (!(pd_look_scan_chars(scans[r]) >> me & 1)) continue;
            for (int lk = -1; lk < PD_LOOK_CHARS; lk++) {
                if (lk == me || (lk >= 0 && !(kept >> lk & 1))) continue;
                const bool canRival = me >= 2 && me <= 5 && (pd_look_scan_chars(scans[r]) >> (me ^ 1) & 1);
                for (int rival = 0; rival <= (lk >= 0 && canRival); rival++) {
                    struct pd_look_patch p;
                    if (!pd_look_build(scans[r], me, lk, rival, 0, look, &p)) {
                        printf("FAIL %s: %s as %d\n", ROMS[r].key, NAMES[me], lk);
                        bad++;
                        continue;
                    }
                    checked++;
                    uint32_t end = 0;
                    bool palIn = lk < 0;
                    for (int i = 0; i < p.n; i++) {
                        if (p.blocks[i].off < end || p.blocks[i].off + (uint32_t) p.blocks[i].len > sizes[r] ||
                            pd_crc32(roms[r] + p.blocks[i].off, (size_t) p.blocks[i].len) != p.blocks[i].crc) {
                            printf("FAIL %s %s as %d: block at %X\n", ROMS[r].key, NAMES[me], lk, p.blocks[i].off);
                            bad++;
                        }
                        end = p.blocks[i].off + (uint32_t) p.blocks[i].len;
                        for (int k = 0; !palIn && k + 32 <= p.blocks[i].len; k++) palIn = !memcmp(p.blocks[i].data + k, p.playerPal, 32);
                    }
                    if (!palIn) {
                        printf("FAIL %s %s as %d: no worn palette\n", ROMS[r].key, NAMES[me], lk);
                        bad++;
                    }
                    char name[200];
                    if (lk >= 0) {
                        snprintf(name, sizeof name, "%s-%s-as-%s%s.txt", ROMS[r].key, NAMES[me], NAMES[lk], rival ? "-rival" : "");
                        char* t = text_of(&p, true, true);
                        compare(appDir, name, t);
                        free(t);
                    } else if (!(me >= 2 && me <= 5)) {
                        // The game's own: the app's file is settle's alone (no rival), so only where there's no rival.
                        snprintf(name, sizeof name, "%s-%s-own.txt", ROMS[r].key, NAMES[me]);
                        char* t = text_of(&p, false, true);
                        compare(appDir, name, t);
                        free(t);
                    }
                    // RIDE ON over the look: the rider's sheets in, still no overlaps.
                    if (lk >= 0 && !rival) {
                        struct pd_look_patch q;
                        if (pd_look_build(scans[r], me, lk, false, 1, look, &q)) {
                            uint32_t e = 0;
                            for (int i = 0; i < q.n; i++) {
                                if (q.blocks[i].off < e) {
                                    printf("FAIL %s %s as %d + ride: overlap\n", ROMS[r].key, NAMES[me], lk);
                                    bad++;
                                }
                                e = q.blocks[i].off + (uint32_t) q.blocks[i].len;
                            }
                            pd_look_patch_free(&q);
                        }
                    }
                    pd_look_patch_free(&p);
                }
            }
        }
    }
    // Walking as a Pokémon (PlayerLookTest.pokemonLooks): Heart and Soul's followers kept, each retail game's heroes as
    // three of them, no other look known.
    char mon[] = "/tmp/pd_player_look_mon_XXXXXX";
    int mons = 0;
    if (scans[7] && mkdtemp(mon) && pd_mon_art_keep(roms[7], sizes[7], mon) >= PD_MON_ART_LAST - 5) {
        static uint8_t rec[PD_MON_ART_SIZE];
        for (int r = 0; r < 7; r++) {
            if (!scans[r]) continue;
            for (int me = 0; me < PD_LOOK_CHARS; me++) {
                if (!(pd_look_scan_chars(scans[r]) >> me & 1)) continue;
                static const int NS[3] = { 25, 64, 258 };
                for (int k = 0; k < 3; k++) {
                    struct pd_look_patch p;
                    if (!pd_mon_art_record(mon, NS[k], rec) || !pd_look_build_mon(scans[r], me, rec, NULL, 0, mon, &p)) {
                        printf("FAIL %s %s as #%d\n", ROMS[r].key, NAMES[me], NS[k]);
                        bad++;
                        continue;
                    }
                    mons++;
                    uint32_t e = 0;
                    for (int i = 0; i < p.n; i++) {
                        if (p.blocks[i].off < e || pd_crc32(roms[r] + p.blocks[i].off, (size_t) p.blocks[i].len) != p.blocks[i].crc) {
                            printf("FAIL %s %s as #%d: block at %X\n", ROMS[r].key, NAMES[me], NS[k], p.blocks[i].off);
                            bad++;
                        }
                        e = p.blocks[i].off + (uint32_t) p.blocks[i].len;
                    }
                    char name[200];
                    snprintf(name, sizeof name, "%s-%s-as-mon%d.txt", ROMS[r].key, NAMES[me], NS[k]);
                    char* t = text_of(&p, true, true);
                    compare(appDir, name, t);
                    free(t);
                    pd_look_patch_free(&p);
                }
            }
        }
        char rmm[256];
        snprintf(rmm, sizeof rmm, "rm -rf '%s'", mon);
        if (system(rmm)) { /* a temp folder left behind */ }
    }
    checked += mons;
    for (int r = 0; r < N; r++) {
        pd_look_scan_free(scans[r]);
        free(roms[r]);
    }
    char rm[256];
    snprintf(rm, sizeof rm, "rm -rf '%s'", look);
    if (system(rm)) { /* a temp folder left behind */ }
    if (bad) {
        printf("%d failures (%d patches, %d compared with the app's)\n", bad, checked, compared);
        return 1;
    }
    printf("PASS PLAYER LOOK: %d patches built (%d as a Pokemon), %d the app's byte for byte\n", checked, mons, compared);
    return 0;
}
