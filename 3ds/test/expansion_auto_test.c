// make test-expansion-auto: pd_expansion_auto.c against what the app's ExpansionAutoTest checks: with nothing but the ROM
// and the running game's RAM, an expansion game reads the party, the bag, the money and the place its own config reads;
// two unmapped games get their tables and every global; older shapes and retail are left alone. A ROM or fixture that
// isn't there is skipped.
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <strings.h>

#include "../core/pd_engine_sites.h"
#include "../core/pd_expansion_auto.h"
#include "../core/pd_game.h"
#include "../core/pd_snapshot.h"
#include "../core/pd_map.h"
#include "../core/pd_tables.h"

static uint8_t ram[0x40000], iram[0x8000];
static int bad, checked;

#define CHECK(c, ...) do { if (!(c)) { printf("FAIL "); printf(__VA_ARGS__); printf("\n"); bad++; } } while (0)

static bool rd(void* c, uint32_t a, void* o, size_t n) {
    (void) c;
    if (a >= 0x02000000 && a < 0x02040000 && n <= 0x40000 - (a - 0x02000000)) { memcpy(o, ram + a - 0x02000000, n); return true; }
    if (a >= 0x03000000 && a < 0x03008000 && n <= 0x8000 - (a - 0x03000000)) { memcpy(o, iram + a - 0x03000000, n); return true; }
    return false;
}

static bool fixture(const char* dir, const char* name) {
    char p[1024];
    memset(ram, 0, sizeof ram);
    memset(iram, 0, sizeof iram);
    snprintf(p, sizeof p, "%s/%s/ewram.bin", dir, name);
    FILE* f = fopen(p, "rb");
    if (!f) { printf("skip %s (no fixture)\n", name); return false; }
    fread(ram, 1, sizeof ram, f);
    fclose(f);
    snprintf(p, sizeof p, "%s/%s/iwram.bin", dir, name);
    if ((f = fopen(p, "rb"))) { fread(iram, 1, sizeof iram, f); fclose(f); }
    return true;
}

static uint8_t* load(const char* dir, const char* file, size_t* size) {
    char p[1024];
    snprintf(p, sizeof p, "%s/%s", dir, file);
    FILE* f = fopen(p, "rb");
    if (!f) { printf("skip %s (no ROM)\n", file); return NULL; }
    fseek(f, 0, SEEK_END);
    long n = ftell(f);
    fseek(f, 0, SEEK_SET);
    uint8_t* rom = malloc((size_t) n);
    if (!rom || fread(rom, 1, (size_t) n, f) != (size_t) n) { fclose(f); free(rom); return NULL; }
    fclose(f);
    *size = (size_t) n;
    return rom;
}

static const char* name_at(const char* const* t, int n, int id) { return t && id >= 0 && id < n && t[id] ? t[id] : NULL; }

// The game read with nothing but its ROM, then with its own config: the same party, bag, money and place.
static void same_as_own(const char* roms, const char* fixtures, const char* file, const char* fix, const char* battle) {
    size_t size = 0;
    uint8_t* rom = load(roms, file, &size);
    if (!rom) return;
    struct pd_xauto x;
    CHECK(pd_xauto_describe(rom, size, &x), "%s: not read as an expansion game (check %d)", file, pd_xauto_why());
    uint32_t sites[PD_ES_COUNT] = { 0 };
    pd_engine_sites_find(rom, size, sites);
    struct pd_config* c = pd_xauto_config(&x, sites, rom);
    CHECK(c, "%s: a global it needs wasn't found", file);
    if (!c) { free(rom); return; }
    const struct pd_text* t = c->text;
    CHECK(name_at(t->species, t->speciesCount, 1) && !strcmp(t->species[1], "Bulbasaur"), "%s: species 1 %s", file,
          name_at(t->species, t->speciesCount, 1));
    CHECK(t->movesCount > 1 && t->moves[1].name && !strcmp(t->moves[1].name, "Pound") && t->moves[1].power == 40, "%s: move 1", file);
    if (!fixture(fixtures, fix)) { pd_xauto_free(c); free(rom); return; }
    struct pd_game own;
    memset(&own, 0, sizeof own);
    pd_game_detect(&own, rom, size);
    own.rom = rom;
    own.romSize = size;
    pd_game_identify(&own);
    CHECK(own.cfg && !own.unsupported, "%s: the desktop doesn't know it by itself", file);
    if (!own.cfg) { pd_xauto_free(c); free(rom); return; }
    // Until the key is known neither the bag nor the money is read.
    struct pd_game auto_ = own;
    auto_.cfg = c;
    static struct pd_snapshot mine, theirs;
    pd_snapshot_read(&mine, &auto_, rd, NULL);
    CHECK(mine.money < 0 && !mine.bagOk, "%s: bag or money before the key", file);
    CHECK(pd_xauto_settle(c, &x, rd, NULL), "%s: the save key wasn't found", file);
    pd_snapshot_read(&mine, &auto_, rd, NULL);
    pd_snapshot_read(&theirs, &own, rd, NULL);
    CHECK(theirs.partyCount >= 1 && theirs.partyCount == mine.partyCount, "%s: party %d / %d", file, mine.partyCount, theirs.partyCount);
    for (int i = 0; i < mine.partyCount && i < theirs.partyCount; i++) {
        const struct pd_mon *a = &mine.party[i], *b = &theirs.party[i];
        CHECK(a->species == b->species && a->level == b->level && a->hp == b->hp && a->maxHp == b->maxHp &&
              !memcmp(a->moves, b->moves, sizeof a->moves), "%s: slot %d (%d Lv%d vs %d Lv%d)", file, i, a->species, a->level, b->species, b->level);
        CHECK(a->species == PD_SPECIES_EGG || name_at(t->species, t->speciesCount, a->species), "%s: no name for species %d", file, a->species);
        for (int m = 0; m < PD_NUM_MOVES; m++)
            if (a->moves[m]) CHECK(a->moves[m] < t->movesCount && t->moves[a->moves[m]].name, "%s: no name for move %d", file, a->moves[m]);
    }
    CHECK(mine.money == theirs.money, "%s: money %ld / %ld", file, mine.money, theirs.money);
    CHECK(mine.mapsec == theirs.mapsec && name_at(t->mapsecs, t->mapsecsCount, mine.mapsec), "%s: place %d / %d", file, mine.mapsec, theirs.mapsec);
    int mineItems = 0, theirItems = 0;
    long mineSum = 0, theirSum = 0;
    for (int p = 0; p < PD_POCKET_COUNT; p++) {
        for (int i = 0; i < mine.bag[p].count; i++) {
            mineItems++;
            mineSum += mine.bag[p].items[i].id * 1000L + mine.bag[p].items[i].quantity;
            CHECK(name_at(t->items, t->itemsCount, mine.bag[p].items[i].id), "%s: no name for item %d", file, mine.bag[p].items[i].id);
        }
        for (int i = 0; i < theirs.bag[p].count; i++) {
            theirItems++;
            theirSum += theirs.bag[p].items[i].id * 1000L + theirs.bag[p].items[i].quantity;
        }
    }
    CHECK(mineItems == theirItems && mineSum == theirSum, "%s: bag %d items / %d", file, mineItems, theirItems);
    CHECK(c->encryptionKeyOff == own.cfg->encryptionKeyOff && c->moneyOff == own.cfg->moneyOff &&
          c->saveBlock1PosOff == own.cfg->saveBlock1PosOff, "%s: key %d money %x pos %x", file, c->encryptionKeyOff,
          (unsigned) c->moneyOff, (unsigned) c->saveBlock1PosOff);
    CHECK(c->monIconTable == own.cfg->monIconTable && c->itemIconTable == own.cfg->itemIconTable, "%s: icon tables", file);
    if (battle && fixture(fixtures, battle)) {
        pd_xauto_settle(c, &x, rd, NULL);
        const struct pd_battle_layout* l = own.cfg->battleLayout ? own.cfg->battleLayout : &pd_battle_layout_vanilla;
        CHECK(c->battleLayout->size == l->size, "%s: battle layout %d / %d", file, c->battleLayout->size, l->size);
    }
    checked++;
    pd_xauto_free(c);
    free(rom);
}

// Super Emerald v1.8, which has no config here: expansion 1.18's 12-byte pocket records, the TMs' slots outside SaveBlock1; and
// an older build nobody mapped, whose 8-byte records number their pockets too. The same save in both.
static void super_emerald(const char* roms, const char* fixtures, const char* file, const char* fix, int stride) {
    size_t size = 0;
    uint8_t* rom = load(roms, file, &size);
    if (!rom) return;
    if (!fixture(fixtures, fix)) { free(rom); return; }
    struct pd_game g;
    memset(&g, 0, sizeof g);
    pd_game_detect(&g, rom, size);
    g.rom = rom;
    g.romSize = size;
    pd_game_identify(&g);
    struct pd_xauto x;
    struct pd_config* c = pd_xauto_setup(&g, &x);
    CHECK(c && g.cfg == c, "Super Emerald: not read by itself (check %d)", pd_xauto_why());
    if (!c) { free(rom); return; }
    CHECK(pd_xauto_settle(c, &x, rd, NULL) && c->bagStride == stride && c->bagCount == 5, "Super Emerald: bag (%d, %d)", c->bagStride, c->bagCount);
    static struct pd_snapshot s;
    pd_snapshot_read(&s, &g, rd, NULL);
    CHECK(s.partyCount == 6 && s.money == 185092, "Super Emerald: party %d, money %ld", s.partyCount, s.money);
    CHECK(s.bag[PD_POCKET_ITEMS].count == 29 && s.bag[PD_POCKET_BALLS].count == 5 && s.bag[PD_POCKET_TMHM].count == 24 &&
          s.bag[PD_POCKET_BERRIES].count == 15, "Super Emerald: pockets %d %d %d %d", s.bag[PD_POCKET_ITEMS].count,
          s.bag[PD_POCKET_BALLS].count, s.bag[PD_POCKET_TMHM].count, s.bag[PD_POCKET_BERRIES].count);
    checked++;
    pd_xauto_free(c);
    free(rom);
}

// Two games read with no config: their tables found, and every global a config needs.
// Quetzal Alpha 9's Johto: its map groups number their places from 0x100 on, on the game's own sixth map (the app's
// QuetzalJohtoTest fixture: Violet City, which used to read as Hoenn's third town).
static void quetzal_johto(const char* roms, const char* fixtures) {
    size_t size = 0;
    uint8_t* rom = load(roms, "Pokemon Quetzal (Alpha 9.0) (English).gba", &size);
    if (!rom) return;
    if (!fixture(fixtures, "quetzal_johto")) { free(rom); return; }
    struct pd_game g;
    memset(&g, 0, sizeof g);
    pd_game_detect(&g, rom, size);
    g.rom = rom;
    g.romSize = size;
    pd_game_identify(&g);
    static struct pd_snapshot s;
    pd_snapshot_read(&s, &g, rd, NULL);
    CHECK(s.mapGroup == 35 && s.mapsec == 0x102 && !strcmp(pd_mapsec_name(&g, s.mapsec), "Violet City"), "Quetzal's Johto: map %d, place %d (%s)",
          s.mapGroup, s.mapsec, pd_mapsec_name(&g, s.mapsec));
    const struct pd_map_art* art = pd_map_art(&g);
    CHECK(art && art->ok && art->pages == 6, "Quetzal: %d map pages", art ? art->pages : 0);
    int page = -1, tx = 0, ty = 0;
    CHECK(pd_map_player_tile(&g, &s, &page, &tx, &ty) && page == 5, "Quetzal's Johto: the player on page %d", page);
    const char* out = getenv("PD_MAP_OUT"); // the six pages as a PPM to look at, the player's tile in red
    FILE* f = out && art ? fopen(out, "wb") : NULL;
    if (f) {
        fprintf(f, "P6 %d %d 255\n", PD_MAP_W, PD_MAP_H * art->pages);
        for (int p = 0; p < art->pages; p++)
            for (int i = 0; i < PD_MAP_W * PD_MAP_H; i++) {
                uint32_t c = art->page[p][i];
                if (p == page && i % PD_MAP_W / 8 == tx && i / PD_MAP_W / 8 == ty) c = 0xFF0000;
                fputc(c >> 16 & 0xFF, f); fputc(c >> 8 & 0xFF, f); fputc(c & 0xFF, f);
            }
        fclose(f);
    }
    checked++;
    free(rom);
}

static void unmapped(const char* roms, const char* file) {
    size_t size = 0;
    uint8_t* rom = load(roms, file, &size);
    if (!rom) return;
    struct pd_xauto x;
    CHECK(pd_xauto_describe(rom, size, &x), "%s: not read (check %d)", file, pd_xauto_why());
    uint32_t sites[PD_ES_COUNT] = { 0 };
    pd_engine_sites_find(rom, size, sites);
    struct pd_config* c = pd_xauto_config(&x, sites, rom);
    CHECK(c, "%s: a global it needs wasn't found", file);
    if (c) {
        const struct pd_text* t = c->text;
        CHECK(name_at(t->species, t->speciesCount, 2) && !strcmp(t->species[2], "Ivysaur"), "%s: species 2", file);
        CHECK(t->movesCount > 2 && t->moves[2].name && !strcmp(t->moves[2].name, "Karate Chop"), "%s: move 2", file);
        int items = 0;
        for (int i = 0; i < t->itemsCount; i++) items += t->items[i] != NULL;
        CHECK(items > 300, "%s: %d items", file, items);
        CHECK(name_at(t->mapsecs, t->mapsecsCount, 0) && !strcasecmp(t->mapsecs[0], "LITTLEROOT TOWN"), "%s: place 0 %s", file,
              name_at(t->mapsecs, t->mapsecsCount, 0));
        checked++;
    }
    pd_xauto_free(c);
    free(rom);
}

static void left_alone(const char* roms, const char* file) {
    size_t size = 0;
    uint8_t* rom = load(roms, file, &size);
    if (!rom) return;
    struct pd_xauto x;
    CHECK(!pd_xauto_describe(rom, size, &x), "%s: read as an expansion game", file);
    checked++;
    free(rom);
}

int main(int argc, char** argv) {
    const char* roms = argc > 1 ? argv[1] : ".";
    const char* fixtures = argc > 2 ? argv[2] : ".";
    same_as_own(roms, fixtures, "Pokemon Wishes of Tomorrow (v1.2.6).gba", "wishes", "wishes_battle");
    same_as_own(roms, fixtures, "Pokemon Generation 3 Evolved (v1.0.26).gba", "gen3_evolved_v1_0_26", "gen3_evolved_v1_0_26_battle");
    super_emerald(roms, fixtures, "Pokemon Super Emerald (v1.8).gba", "super_emerald", 12);
    super_emerald(roms, fixtures, "Pokemon Super Emerald (2026-12-13 build).gba", "super_emerald_older", 8);
    quetzal_johto(roms, fixtures);
    unmapped(roms, "Pokemon Homestead (v1.0.1).gba");
    unmapped(roms, "Pokemon Crestfall (v2.1.0).gba");
    unmapped(roms, "Pokemon Journey (v1.0.3).gba");
    left_alone(roms, "Pokemon - Emerald Version (USA, Europe).gba");
    left_alone(roms, "Pokemon Lazarus (v2.0).gba");
    left_alone(roms, "Pokemon Emerald Imperium (v1.3.1).gba");
    left_alone(roms, "Pokemon RecordKeepers (v1.2.1).gba");
    if (bad) {
        printf("FAIL expansion games read by themselves: %d problem(s)\n", bad);
        return 1;
    }
    printf("PASS expansion games read by themselves: %d ROM(s) checked\n", checked);
    return 0;
}
