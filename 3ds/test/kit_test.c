// make test-kit: pd_kit.c (game kits in this core) on the kits in docs/game-kits/examples and kits/official: each read for
// its own ROM and for nothing else's, its names, map and tables out of the ROM, its party, money and place out of a
// fixture's RAM; the same game's built-in config where there is one reads the same; bad kits are refused with a reason,
// and a kit cut or changed at random never reads outside its memory (run it with SAN=1). A ROM or fixture that isn't there
// is skipped.
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <strings.h>

#include "../core/pd_dex.h"
#include "../core/pd_game.h"
#include "../core/pd_guide.h"
#include "../core/pd_kit.h"
#include "../core/pd_blocked.h"
#include "../core/pd_map.h"
#include "../core/pd_romart.h"
#include "../core/pd_snapshot.h"
#include "../core/pd_tables.h"

static uint8_t ram[0x40000], iram[0x8000];
static int bad, checked;
static const struct pd_game* running;

#define CHECK(c, ...) do { if (!(c)) { printf("FAIL "); printf(__VA_ARGS__); printf("\n"); bad++; } } while (0)

static bool rd(void* c, uint32_t a, void* o, size_t n) {
    (void) c;
    if (a >= 0x02000000 && a < 0x02040000 && n <= 0x40000 - (a - 0x02000000)) { memcpy(o, ram + (a - 0x02000000), n); return true; }
    if (a >= 0x03000000 && a < 0x03008000 && n <= 0x8000 - (a - 0x03000000)) { memcpy(o, iram + (a - 0x03000000), n); return true; }
    return a >= 0x08000000 && running && pd_rom_read(running, a, o, n);
}

static uint8_t* load(const char* path, size_t* len) {
    FILE* f = fopen(path, "rb");
    if (!f) return NULL;
    fseek(f, 0, SEEK_END);
    long n = ftell(f);
    rewind(f);
    uint8_t* b = malloc((size_t) n + 1);
    *len = fread(b, 1, (size_t) n, f);
    b[*len] = 0;
    fclose(f);
    return b;
}

static bool fixture(const char* dir, const char* name) {
    char p[1024];
    size_t n;
    memset(ram, 0, sizeof ram);
    memset(iram, 0, sizeof iram);
    snprintf(p, sizeof p, "%s/%s/ewram.bin", dir, name);
    uint8_t* e = load(p, &n);
    if (!e) return false;
    memcpy(ram, e, n < sizeof ram ? n : sizeof ram);
    free(e);
    snprintf(p, sizeof p, "%s/%s/iwram.bin", dir, name);
    uint8_t* i = load(p, &n);
    if (i) memcpy(iram, i, n < sizeof iram ? n : sizeof iram);
    free(i);
    return i != NULL;
}

struct sample { const char *kit, *rom, *fixture, *battle; bool missing; }; // missing: it builds on a game or a record (a Kotlin table) this core hasn't
static const struct sample SAMPLES[] = {
    { "kits/official/hyper-emerald", "Pokemon Hyper Emerald Lost Artifacts (v5.7).gba", "hyper_emerald", NULL, false },
    { "kits/official/hyper-emerald", "Pokemon Hyper Emerald Lost Artifacts (v5.7) (Bugfix 2).gba", "hyper_emerald", NULL, false },
    { "kits/official/hyper-emerald", "Pokemon Hyper Emerald Lost Artifacts (v5.7) (EN+QoL).gba", "hyper_emerald", NULL, false },
    { "kits/official/hyper-emerald", "Pokemon Hyper Emerald Lost Artifacts (v5.7) (EN+QoL v2.0).gba", "hyper_emerald", NULL, false },
    { "docs/game-kits/examples/elite-redux-2.65.5.2b", "Pokemon Elite Redux (2.65.5.2b).gba", "elite_redux_v2655", "elite_redux_v2655_battle", false },
    { "docs/game-kits/examples/epsilon-emerald-v1.0.5", "Pokemon Epsilon Emerald (v1.0.5).gba", "epsilon_emerald_v1_0_5", "epsilon_emerald_v1_0_5_battle", true },
    { "docs/game-kits/examples/journey-v1.0.3", "Pokemon Journey (v1.0.3).gba", "journey", "journey_battle", false },
    { "kits/official/journey", "Pokemon Journey (v1.0.3).gba", "journey", "journey_battle", false },
    { "docs/game-kits/examples/light-platinum", "Pokemon Light Platinum (Light Platinum+).gba", "light_platinum", "light_platinum_battle", false },
    { "docs/game-kits/examples/super-mariomon-v1.4.2", "Super Mariomon (v1.4.2).gba", "mariomon_v1_4_2", "mariomon_v1_4_2_battle", false },
    { "kits/official/super-mariomon", "Super Mariomon (v1.4.2).gba", "mariomon_v1_4_2", "mariomon_v1_4_2_battle", false },
};

static void game_of(struct pd_game* g, uint8_t* rom, size_t n) {
    memset(g, 0, sizeof *g);
    pd_game_detect(g, rom, n);
    g->rom = rom;
    g->romSize = n;
    pd_game_identify(g);
}

static int names_in(const struct pd_game* g, const char* (*name)(const struct pd_game*, int, char*, size_t), int max) {
    char b[64];
    int n = 0;
    for (int i = 1; i < max; i++) n += !strchr(name(g, i, b, sizeof b), '#');
    return n;
}

static void party(const struct pd_game* g, const struct pd_snapshot* s) {
    char b[64];
    for (int i = 0; i < s->partyCount; i++)
        printf("%s%s L%d %d/%d", i ? ", " : "", pd_species_name(g, s->party[i].species, b, sizeof b), s->party[i].level, s->party[i].hp, s->party[i].maxHp);
}

static int bag_count(const struct pd_snapshot* s) {
    int n = 0;
    for (size_t p = 0; p < sizeof s->bag / sizeof *s->bag; p++) n += s->bag[p].count;
    return n;
}

static void one(const char* repo, const char* roms, const char* fixtures, const struct sample* m, const char* toml, size_t len) {
    char path[1024], why[256], named[260];
    size_t n;
    snprintf(path, sizeof path, "%s/%s", roms, m->rom);
    uint8_t* rom = load(path, &n);
    (void) repo;
    if (!rom) { printf("skip %s: no %s\n", m->kit, m->rom); return; }
    checked++;
    static struct pd_game g, own;
    game_of(&g, rom, n);
    own = g;
    struct pd_kit_rom r = { rom, n, g.sha1, pd_crc32(rom, n), g.code };
    struct pd_kit* k = pd_kit_read(toml, len, &r, why, named);
    if (m->missing) {
        CHECK(!k && (strstr(why, "builds on a game") || strstr(why, "builds on a record")), "%s: %s", m->kit, k ? "read" : why);
        pd_kit_free(k);
        free(rom);
        return;
    }
    CHECK(k, "%s (%s): %s", m->kit, m->rom, *why ? why : "not for this ROM");
    if (!k) { free(rom); return; }
    pd_game_use_kit(&g, k);
    running = &g;
    printf("%s v%d for %s: %d species, %d moves, %d passed over, cursors %s, wide %s\n", k->name, k->version, m->rom, names_in(&g, pd_species_name, 2000),
        names_in(&g, pd_move_name, 1200), k->passedOver, k->cfg.actionCursor ? "found" : "off", k->wideBase ? "own" : "-");
    const struct pd_map_art* art = pd_map_art(&g);
    int placed = 0, page;
    struct pd_tile_rect t;
    for (int i = 0; i < 1024; i++) placed += pd_map_tiles(&g, i, &page, &t, 1) > 0;
    printf("  map: %s, %d page(s), %d places; dex %s\n", art ? "drawn" : "none", art ? art->pages : 0, placed, pd_dex_available(&g) ? "read" : "off");
    if (k->hasMap) CHECK(art && placed > 10, "%s: its own map isn't drawn (%d places)", m->kit, placed);
    const char* fx[2] = { m->fixture, m->battle };
    for (int i = 0; i < 2; i++) {
        static struct pd_snapshot a, b;
        if (!fx[i] || !fixture(fixtures, fx[i])) { if (fx[i]) printf("  (no %s fixture)\n", fx[i]); continue; }
        memset(&a, 0, sizeof a);
        pd_snapshot_read(&a, &g, rd, NULL);
        printf("  %s: ", fx[i]);
        party(&g, &a);
        printf("; money %u, %d items, at %s%s\n", (unsigned) a.money, bag_count(&a), pd_mapsec_name(&g, a.mapsec), a.inBattle ? ", in battle" : "");
        CHECK(a.valid && a.partyCount > 0, "%s: no party in %s", m->kit, fx[i]);
        CHECK(a.inBattle == (i == 1), "%s: %s in battle reads %d", m->kit, fx[i], a.inBattle);
        if (!own.cfg || own.cfg->text == NULL) continue;
        printf("  (and its own config)\n");
        // The same game read by its own built-in config.
        running = &own;
        memset(&b, 0, sizeof b);
        pd_snapshot_read(&b, &own, rd, NULL);
        running = &g;
        CHECK(a.partyCount == b.partyCount && a.money == b.money && a.mapsec == b.mapsec && (bag_count(&a) == bag_count(&b) || !bag_count(&b)) && a.inBattle == b.inBattle,
            "%s: %s reads %d Pokémon / %u / %d / %d items, its own config %d / %u / %d / %d", m->kit, fx[i], a.partyCount, (unsigned) a.money, a.mapsec,
            bag_count(&a), b.partyCount, (unsigned) b.money, b.mapsec, bag_count(&b));
        for (int p = 0; p < a.partyCount; p++) {
            char x[64], y[64];
            CHECK(a.party[p].species == b.party[p].species && a.party[p].level == b.party[p].level && a.party[p].hp == b.party[p].hp &&
                  !strcasecmp(pd_species_name(&g, a.party[p].species, x, sizeof x), pd_species_name(&own, b.party[p].species, y, sizeof y)),
                  "%s: party %d is %s L%d, its own config's %s L%d", m->kit, p, x, a.party[p].level, y, b.party[p].level);
        }
    }
    running = NULL;
    // Another ROM's hash: not this game, and no complaint.
    struct pd_kit_rom other = r;
    other.sha1 = "0000000000000000000000000000000000000000";
    other.crc32 = 1;
    struct pd_kit* no = pd_kit_read(toml, len, &other, why, named);
    CHECK(!no && !*why, "%s: taken for another ROM (%s)", m->kit, why);
    pd_kit_free(k);
    free(rom);
}

static void refused(const char* what, const char* toml, const char* says) {
    static uint8_t rom[0x1000];
    char why[256];
    struct pd_kit_rom r = { rom, sizeof rom, "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa", 0x12345678, "BPEE" };
    struct pd_kit* k = pd_kit_read(toml, strlen(toml), &r, why, NULL);
    CHECK(!k && strstr(why, says), "%s: %s (\"%s\")", what, k ? "read" : "refused otherwise", why);
    pd_kit_free(k);
    checked++;
}

#define TOP "format = 1\n[kit]\nid='a.kit'\nname='Kit'\nauthor='Me'\nversion=1\n[game]\ntitle='Game'\nengine='emerald'\ncrc32='12345678'\n"

// A kit changed at random: read or refused, never a crash (the ROM is small and the RAM empty, so every address is wrong).
static void shaken(const char* toml, size_t len, const char* crc) {
    static uint8_t rom[0x2000];
    char why[256];
    struct pd_kit_rom r = { rom, sizeof rom, "", (uint32_t) strtoul(crc, NULL, 16), "BPEE" };
    char* t = malloc(len + 1);
    char* own = malloc(len + 1); // the kit for a ROM of this size
    memcpy(own, toml, len + 1);
    for (char* p = own; (p = strstr(p, "33554432"));) memcpy(p, "8192    ", 8);
    int kept = 0;
    static struct pd_game g;
    static struct pd_snapshot s;
    memset(ram, 0x5A, sizeof ram);
    memset(iram, 0x02, sizeof iram);
    for (int round = 0; round < 3000; round++) {
        memcpy(t, own, len + 1);
        size_t n = len;
        for (int i = rand() % 4; i >= 0; i--) {
            size_t at = (size_t) rand() % n;
            if (rand() % 3) t[at] = "0123456789abcdefx='[]{},.-_\n #"[rand() % 31];
            else n = at > 300 ? at : n;
        }
        struct pd_kit* k = pd_kit_read(t, n, &r, why, NULL);
        if (!k) continue;
        kept++;
        memset(&g, 0, sizeof g);
        g.rom = rom;
        g.romSize = sizeof rom;
        g.loadId = (unsigned) round + 100000;
        strcpy(g.code, "BPEE");
        pd_game_use_kit(&g, k);
        running = &g;
        memset(&s, 0, sizeof s);
        pd_snapshot_read(&s, &g, rd, NULL);
        pd_map_art(&g);
        struct pd_dex_entry e;
        pd_dex_entry(&g, 1, &e);
        running = NULL;
        pd_kit_free(k);
    }
    free(t);
    free(own);
    printf("shaken: %d of 3000 still read\n", kept);
    checked++;
}

int main(int argc, char** argv) {
    const char *repo = argc > 1 ? argv[1] : "..", *roms = argc > 2 ? argv[2] : "", *fixtures = argc > 3 ? argv[3] : "";
    for (size_t i = 0; i < sizeof SAMPLES / sizeof *SAMPLES; i++) {
        char path[1024];
        size_t len;
        snprintf(path, sizeof path, "%s/%s/kit.toml", repo, SAMPLES[i].kit);
        char* toml = (char*) load(path, &len);
        CHECK(toml, "no %s", path);
        if (toml) one(repo, roms, fixtures, &SAMPLES[i], toml, len);
        free(toml);
    }
    refused("another format", "format = 2\n", "format");
    refused("no config", TOP, "[config]");
    refused("an unknown base", TOP "[config]\nbase='nothing'\n", "builds on");
    refused("no base and nothing set", TOP "[config]\nmoneyOff=4\n", "must be set");
    refused("a wrong type", TOP "[config]\nbase='emerald'\nplayerParty='x'\n", "should be a number");
    refused("out of range", TOP "[config]\nbase='emerald'\nplayerParty=0xF0000000\n", "out of range");
    refused("a key twice", TOP "[config]\nbase='emerald'\nbase='emerald'\n", "set twice");
    refused("a bad line", TOP "[config]\nbase\n", "can't read it");
    refused("an open string", TOP "[config]\nbase='emerald\n", "isn't closed");
    refused("a layout past its record", TOP "[config]\nbase='emerald'\n[config.battleMonLayout]\nbase='VANILLA_BATTLE_MON'\nhp=0x300\n", "outside its record");
    refused("a name past its record", TOP "[config]\nbase='emerald'\n[names]\nitems=0x08000100\nitemCount=3\nitemNameAt=40\n", "past its record");
    refused("a map with no places", TOP "[config]\nbase='emerald'\n[map]\nstyle='emerald'\ntiles=0x08000000\ntilemap=0x08000000\npalette=0x08000000\ngrid=0x08000000\n", "mapSections");
    refused("a DS kit's own", TOP "[config]\nbase='emerald'\n[battle]\npartyGrid=1\n", "true or false");
    refused("a write outside the game's memory", TOP "[config]\nbase='emerald'\n[config.fieldItems]\nbase='FIELD_ITEMS_EMERALD'\n[config.fieldItems.tm]\nspecialVarItemId=0x04000208\n", "cart or memory");
    refused("a record under none", TOP "[config]\nbase='emerald'\n[config.fieldItems.pc]\nspecial=1\n", "has no [config.fieldItems.pc]");
    refused("a save address", TOP "[config]\nbase='emerald'\n[config.fieldItems]\nbase='FIELD_ITEMS_EMERALD'\n[config.fieldItems.pc]\nscript=0x0E000000\n", "cart or memory");
    char removed[512], crc[9];
    snprintf(removed, sizeof removed, "%s[config]\nbase='emerald'\n", TOP);
    snprintf(crc, sizeof crc, "%08x", (unsigned) pd_blocked_games[0].crc32s[0]);
    memcpy(strstr(removed, "12345678"), crc, 8);
    struct pd_kit_rom gone = { (const uint8_t*) "", 0, "", pd_blocked_games[0].crc32s[0], "BPEE" };
    char why[256];
    struct pd_kit* none = pd_kit_read(removed, strlen(removed), &gone, why, NULL);
    CHECK(!none && strstr(why, "can't use a kit"), "a removed game: %s", none ? "read" : why);
    pd_kit_free(none);
    checked++;
    srand(7);
    const char* const SHAKE[][2] = { { "kits/official/hyper-emerald", "81121270" }, { "docs/game-kits/examples/super-mariomon-v1.4.2", "" } };
    for (size_t i = 0; i < 2; i++) {
        char path[1024];
        size_t len;
        snprintf(path, sizeof path, "%s/%s/kit.toml", repo, SHAKE[i][0]);
        char* toml = (char*) load(path, &len);
        const char* crc = toml ? strstr(toml, "\ncrc32 = '") : NULL;
        char c8[9] = "";
        if (crc) snprintf(c8, sizeof c8, "%.8s", crc + 10);
        if (toml) shaken(toml, len, *SHAKE[i][1] ? SHAKE[i][1] : c8);
        free(toml);
    }
    printf("%d checked, %d wrong\n", checked, bad);
    return bad ? 1 : 0;
}
