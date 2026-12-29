// make test-gbdex: a Game Boy game's POKéDEX flags read from the app's captured WRAM (fixtures/<name>/wram.bin, wramx.bin).
// The recorded values are the app's: PolishedCrystalDecodeTest (caught {16, 155}, seen {16, 152, 155}); the rest must
// be self-consistent (owned counts as seen, every bit inside the game's Dex).
#include "../core/pd_game.c"
#include "../core/pd_dex.h"
#include "../core/pd_guide.h"
#include <stdio.h>
#include <stdlib.h>

static uint8_t wram[0x2000], wramx[0x8000];
static bool rd(void* c, uint32_t a, void* o, size_t n) {
    (void) c;
    if (a >= 0x10000) {
        uint32_t b = a >> 16, x = (a & 0xFFFF) - 0xD000;
        if (b > 7 || x + n > 0x1000) return false;
        memcpy(o, wramx + b * 0x1000 + x, n);
        return true;
    }
    if (a >= 0xC000 && a + n <= 0xE000) { memcpy(o, wram + a - 0xC000, n); return true; }
    return false;
}

static int load(const char* dir, const char* name, void* buf, size_t len) {
    char p[1024];
    snprintf(p, sizeof p, "%s/%s", dir, name);
    FILE* f = fopen(p, "rb");
    if (!f) return 0;
    size_t got = fread(buf, 1, len, f);
    fclose(f);
    return got > 0;
}

struct want { const char* fixture; const struct pd_config* cfg; int dexCount; const int* caught; const int* seen; };
static const int POLISHED_CAUGHT[] = { 16, 155, 0 }, POLISHED_SEEN[] = { 16, 152, 155, 0 };
#define W(f, C, n) { f, &PD_GB_CONFIG_##C, n, NULL, NULL }
static const struct want WANT[] = {
    W("red", RED, 151), W("blue", BLUE, 151), W("yellow", YELLOW, 151), W("purered", PURE_RED, 151), W("brown", BROWN, 252), W("brown_v601", BROWN_V601, 252),
    W("red_gen2_graphics", RED_GEN2_GRAPHICS, 151), W("yellow_gen2_graphics", YELLOW_GEN2_GRAPHICS, 151), W("shin_red", SHIN_RED, 151),
    W("shin_blue", SHIN_BLUE, 151), W("puregreen", PURE_GREEN, 151),
    W("crystal", CRYSTAL, 251), W("gold", GOLD, 251), W("silver", GOLD, 251), W("crystal_clear", CRYSTAL_CLEAR, 251),
    W("crystal_de", CRYSTAL_DE, 251), W("gold_de", GOLD_DE, 251), W("silver_de", SILVER_DE, 251),
    W("ambrosia_v320", AMBROSIA, 253),
    { "polished_crystal", &PD_GB_CONFIG_POLISHED, 0x123, POLISHED_CAUGHT, POLISHED_SEEN },
    { "polished_crystal_3_3_0", &PD_GB_CONFIG_POLISHED_V330, 0x123, POLISHED_CAUGHT, POLISHED_SEEN },
};

static bool in(const int* l, int v) {
    for (; l && *l; l++) if (*l == v) return true;
    return false;
}

int main(int argc, char** argv) {
    int bad = 0, games = 0;
    if (argc < 2) return 2;
    for (size_t w = 0; w < sizeof WANT / sizeof WANT[0]; w++) {
        const struct want* t = &WANT[w];
        char dir[1024];
        snprintf(dir, sizeof dir, "%s/%s", argv[1], t->fixture);
        memset(wram, 0, sizeof wram);
        memset(wramx, 0, sizeof wramx);
        if (!load(dir, "wram.bin", wram, sizeof wram)) { printf("skip %s: no fixture\n", t->fixture); continue; }
        load(dir, "wramx.bin", wramx, sizeof wramx);
        struct pd_game g;
        memset(&g, 0, sizeof g);
        g.cfg = t->cfg;
        g.kind = PD_GAME_GB;
        static struct pd_snapshot s;
        memset(&s, 0, sizeof s);
        pd_snapshot_read(&s, &g, rd, NULL);
        games++;
        int seen = 0, caught = 0;
        for (int n = 1; n <= 0x123; n++) {
            bool sn = pd_dex_seen(&s, n), cg = pd_dex_caught(&s, n);
            if (cg && !sn) { printf("FAIL %s: No.%d owned but not seen\n", t->fixture, n); bad++; }
            if (n > t->dexCount && (sn || cg)) { printf("FAIL %s: No.%d past the Dex\n", t->fixture, n); bad++; }
            seen += sn;
            caught += cg;
            if (t->caught) {
                if (cg != in(t->caught, n)) { printf("FAIL %s: No.%d caught=%d\n", t->fixture, n, cg); bad++; }
                if (sn != in(t->seen, n)) { printf("FAIL %s: No.%d seen=%d\n", t->fixture, n, sn); bad++; }
            }
        }
        if (!s.dexOk || s.dexCount != t->dexCount) { printf("FAIL %s: dexOk=%d count=%d\n", t->fixture, s.dexOk, s.dexCount); bad++; }
        printf("  %s: seen %d, caught %d\n", t->fixture, seen, caught);
    }
    // The German Gen 2 carts' entries (pd_games_gen.c): English Crystal's / Gold's / Silver's look and places, their own DEX
    // tables (metric pages: Gen2DexTables.metricBody) and art.
    static const struct { const char *de, *en; } DE[] = {
        { "accb584293ba056152f1fd908439b019017ff2fe", "f4cd194bdee0d04ca4eac29e09b8e4e9d818c133" },  // Kristall / Crystal
        { "9254195d461ea942eaaa08cc4b83de3cf82aea0d", "d8b8a3600a465308c9953dfa04f0081c05bdcb94" },  // Goldene / Gold
        { "8ecc58d621faaedf2a934bd2583d527220df7bb9", "49b163f7e57702bc939d642a18f591de55d92dae" },  // Silberne / Silver
    };
    for (size_t k = 0; k < sizeof DE / sizeof DE[0]; k++) {
        const struct pd_game_entry *de = pd_game_entry_for(DE[k].de), *en = pd_game_entry_for(DE[k].en);
        bool ok = de && en && de->language == 'D' && de->party[0] == en->party[0] && de->party[1] == en->party[1] &&
                  de->bag[0] == en->bag[0] && de->bag[1] == en->bag[1] && de->mapsecAt == en->mapsecAt && de->gbArt &&
                  de->gbDex && de->gbDex->metricBody && de->gbDex->metric && de->gbDex->count == 251;
        if (!ok) { printf("FAIL %s: no German entry like %s's\n", DE[k].de, DE[k].en); bad++; }
    }
    // Gen 1's pages from the carts (argv[2] = a folder with them): BULBASAUR's SEED page as the game prints it, MEW's (Red /
    // Blue keep it apart in bank 1), and every page and sprite reading.
    static const struct { const char* rom; const char* title; } CARTS[] = {
        {"Pokemon - Blue Version (USA, Europe) (SGB Enhanced).gb", "Blue"}, {"Pokemon - Red Version (USA, Europe) (SGB Enhanced).gb", "Red"},
        {"Pokemon - Yellow Version - Special Pikachu Edition (USA, Europe) (CGB+SGB Enhanced).gb", "Yellow"},
    };
    int pages = 0;
    for (size_t k = 0; argc > 2 && k < sizeof CARTS / sizeof CARTS[0]; k++) {
        char p[2048];
        snprintf(p, sizeof p, "%s/%s", argv[2], CARTS[k].rom);
        FILE* f = fopen(p, "rb");
        if (!f) { printf("skip %s pages (no ROM)\n", CARTS[k].title); continue; }
        static uint8_t rom[2 << 20];
        size_t n = fread(rom, 1, sizeof rom, f);
        fclose(f);
        static struct pd_game g;
        memset(&g, 0, sizeof g);
        pd_game_detect(&g, rom, n);
        g.rom = rom; g.romSize = n; g.loadId = (unsigned) k + 100;
        pd_game_identify(&g);
        struct pd_dex_entry e;
        if (!pd_dex_entry(&g, 1, &e) || strcmp(e.category, "SEED") || e.heightIn != 28 || e.weightLbs10 != 150 ||
            e.stats[0] != 45 || e.stats[4] != 65 || !e.description[0]) {
            printf("FAIL %s BULBASAUR's page ('%s', %d in, %d)\n", CARTS[k].title, e.category, e.heightIn, e.weightLbs10);
            bad++;
        }
        if (!pd_dex_entry(&g, 151, &e) || e.stats[0] != 100) { printf("FAIL %s MEW's page\n", CARTS[k].title); bad++; }
        static uint32_t sprite[PD_SPRITE * PD_SPRITE];
        for (int d = 1; d <= 151; d++) {
            if (!pd_dex_entry(&g, d, &e) || !e.category[0] || !e.description[0] || !pd_dex_sprite(&g, d, sprite)) {
                printf("FAIL %s page %d\n", CARTS[k].title, d);
                bad++;
                break;
            }
        }
        pages++;
    }
    // Polished Crystal 3.3.0: its own coding of compressed text (polished_pair_text), its guide by its own map numbers.
    static const char* const POLISHED[] = {"Pokemon Polished Crystal (v3.3.0).gbc", "Pokemon Polished Crystal (v3.3.0) (Faithful).gbc",
        "Pokemon Polished Crystal (v3.3.0) (Debug).gbc", "Pokemon Polished Crystal (v3.3.0) (Faithful) (Debug).gbc"};
    for (size_t k = 0; argc > 2 && k < sizeof POLISHED / sizeof POLISHED[0]; k++) {
        char p[2048];
        snprintf(p, sizeof p, "%s/%s", argv[2], POLISHED[k]);
        FILE* f = fopen(p, "rb");
        if (!f) { printf("skip %s pages (no ROM)\n", POLISHED[k]); continue; }
        static uint8_t rom[2 << 20];
        size_t n = fread(rom, 1, sizeof rom, f);
        fclose(f);
        static struct pd_game g;
        memset(&g, 0, sizeof g);
        pd_game_detect(&g, rom, n);
        g.rom = rom; g.romSize = n; g.loadId = (unsigned) k + 200;
        pd_game_identify(&g);
        if (!g.cfg || g.cfg->gb != &pd_gb_polished_v330 || g.guide != PD_GUIDE_GB_POLISHED_V330) { printf("FAIL %s: not 3.3.0's config\n", POLISHED[k]); bad++; continue; }
        struct pd_dex_entry e;
        static const char START[] = "While it is young, it uses the nutrients";
        if (!pd_dex_entry(&g, 1, &e) || strcmp(e.category, "Seed") || strncmp(e.description, START, sizeof START - 1)) {
            printf("FAIL %s BULBASAUR's page ('%s': %s)\n", POLISHED[k], e.category, e.description);
            bad++;
        }
        static uint32_t sprite[PD_SPRITE * PD_SPRITE];
        for (int d = 1; d <= 289; d++) {
            if (!pd_dex_entry(&g, d, &e) || !e.category[0] || strlen(e.description) < 20 || !pd_dex_sprite(&g, e.species, sprite)) {
                printf("FAIL %s page %d ('%s': %s)\n", POLISHED[k], d, e.category, e.description);
                bad++;
                break;
            }
        }
        pages++;
    }
    // Polished Crystal, 3.2.x and 3.3.0: the party's icons by MiniIconPointers, which has no entry 0 (one off, every Pokémon
    // showed the next one's shape): 255 and 256 are both the egg. The evening's grass is the day's list and the night's.
    static const char* const MINIS[] = {"Pokemon Polished Crystal (v3.2.2).gbc", "Pokemon Polished Crystal (v3.3.0).gbc"};
    for (size_t k = 0; argc > 2 && k < 2; k++) {
        char p[2048];
        snprintf(p, sizeof p, "%s/%s", argv[2], MINIS[k]);
        FILE* f = fopen(p, "rb");
        if (!f) { printf("skip %s icons (no ROM)\n", MINIS[k]); continue; }
        static uint8_t rom[2 << 20];
        size_t n = fread(rom, 1, sizeof rom, f);
        fclose(f);
        static struct pd_game g;
        memset(&g, 0, sizeof g);
        pd_game_detect(&g, rom, n);
        g.rom = rom; g.romSize = n; g.loadId = (unsigned) k + 300;
        pd_game_identify(&g);
        static uint32_t px[3][256];
        bool same = true, differs = false;
        for (int i = 0; i < 3; i++) if (!pd_gb_icon(&g, 254 + i, px[i])) { printf("FAIL %s icon %d\n", MINIS[k], 254 + i); bad++; }
        for (int i = 0; i < 256; i++) {
            same &= !px[1][i] == !px[2][i];
            differs |= !px[0][i] != !px[1][i];
        }
        if (!same || !differs) { printf("FAIL %s: icons of the wrong species\n", MINIS[k]); bad++; }
        static struct pd_snapshot s;
        static struct pd_wild_set set;
        memset(&s, 0, sizeof s);
        s.posOk = s.flagsOk = true;
        s.gbTimeOfDay = 3;
        s.mapGroup = k ? 39 : 4; // the same route: 3.3.0 numbers its maps anew
        s.mapNum = k ? 2 : 11;
        int day = 0, night = 0, sum = 0;
        pd_wild_here(&g, &s, &set);
        for (int i = 0; i < set.count[0]; i++) {
            if (set.mons[0][i].species == 16) day = set.mons[0][i].pct;
            if (set.mons[0][i].species == 163) night = set.mons[0][i].pct;
            sum += set.mons[0][i].pct;
        }
        if (day <= night || !night || sum < 97 || sum > 103) { printf("FAIL %s: the evening's grass (%d, %d, %d)\n", MINIS[k], day, night, sum); bad++; }
    }
    // Brown: 1-230 and No.252 (its flags No.231's, its page internal index 0xED's), pictures of two kinds, the rest unused.
    static const char* const BROWN[] = {"Pokemon Brown (v6.1.2).gb", "Pokemon Brown (v6.0.1).gb"};
    for (size_t k = 0; argc > 2 && k < 2; k++) {
        char p[2048];
        snprintf(p, sizeof p, "%s/%s", argv[2], BROWN[k]);
        FILE* f = fopen(p, "rb");
        if (!f) { printf("skip %s pages (no ROM)\n", BROWN[k]); continue; }
        static uint8_t rom[2 << 20];
        size_t n = fread(rom, 1, sizeof rom, f);
        fclose(f);
        static struct pd_game g;
        memset(&g, 0, sizeof g);
        pd_game_detect(&g, rom, n);
        g.rom = rom; g.romSize = n; g.loadId = (unsigned) k + 200;
        pd_game_identify(&g);
        struct pd_dex_entry e;
        static uint32_t sprite[PD_SPRITE * PD_SPRITE];
        for (int d = 1; d <= 253; d++) {
            const bool listed = d <= 230 || d == 252;
            const bool page = pd_dex_entry(&g, d, &e) && e.category[0] && e.description[0] && pd_dex_sprite(&g, d, sprite);
            if (page != listed || (pd_dex_species(&g, d) > 0) != listed) { printf("FAIL %s No.%d\n", BROWN[k], d); bad++; break; }
        }
        if (!pd_dex_entry(&g, 1, &e) || strcmp(e.category, "SEED") || e.heightIn != 28 || e.weightLbs10 != 150) { printf("FAIL %s No.1\n", BROWN[k]); bad++; }
        if (!pd_dex_entry(&g, 252, &e) || strcmp(e.category, "GLITCHBIRD")) { printf("FAIL %s No.252\n", BROWN[k]); bad++; }
        pages++;
    }
    if (argc > 2) printf("gb dex pages: %d carts\n", pages);
    printf("%s (%d games)\n", bad || !games ? "FAILED" : "PASS gb dex", games);
    return bad != 0 || !games;
}
