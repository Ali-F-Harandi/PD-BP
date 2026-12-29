// make test-hack-reads [ROM_DIR=<dir>] [GB_ROM_DIR=<dir>] [FIXTURES=<dir>[:<dir>]]: games the core knows by their hash, read
// over their own ROM and the RAM captured from them (the app's fixtures) - the party, the bag, the money, the place and a
// battle, each against what the app's own decode tests expect (what the games' screens showed). A game whose ROM isn't there
// is skipped; a missing fixture fails. PD_READS_DUMP=1 prints what every game reads.
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

#include "../core/pd_dex.h"
#include "../core/pd_game.h"
#include "../core/pd_gb.h"
#include "../core/pd_guide.h"
#include "../core/pd_icon.h"
#include "../core/pd_modern_emerald.h"
#include "../core/pd_snapshot.h"
#include "../core/pd_tables.h"

static uint8_t ram[0x40000], iram[0x8000], wram[0x2000], wramx[0x8000];
static bool gameBoy;
static const struct pd_game* playing;
static int bad, checked;

#define CHECK(c, ...) do { if (!(c)) { printf("FAIL "); printf(__VA_ARGS__); printf("\n"); bad++; } } while (0)

static bool rd(void* c, uint32_t a, void* o, size_t n) {
    (void) c;
    if (gameBoy) {
        if (a >= 0x10000) { // a Color game's WRAM by bank (PD_WRAMX): 0x1000 a bank
            uint32_t b = a >> 16, x = (a & 0xFFFF) - 0xD000;
            if (b > 7 || x >= 0x1000 || n > 0x1000 - x) return false;
            memcpy(o, wramx + b * 0x1000 + x, n);
            return true;
        }
        if (a >= 0xC000 && a < 0xE000 && n <= 0xE000 - a) { memcpy(o, wram + (a - 0xC000), n); return true; }
        return false;
    }
    if (a >= 0x02000000 && a < 0x02040000 && n <= 0x40000 - (a - 0x02000000)) { memcpy(o, ram + (a - 0x02000000), n); return true; }
    if (a >= 0x03000000 && a < 0x03008000 && n <= 0x8000 - (a - 0x03000000)) { memcpy(o, iram + (a - 0x03000000), n); return true; }
    if (a >= 0x08000000 && playing && a - 0x08000000 < playing->romSize && n <= playing->romSize - (a - 0x08000000)) {
        memcpy(o, playing->rom + (a - 0x08000000), n);
        return true;
    }
    return false;
}

static size_t file(const char* path, void* out, size_t len) {
    FILE* f = fopen(path, "rb");
    if (!f) return 0;
    size_t n = fread(out, 1, len, f);
    fclose(f);
    return n;
}

static bool fixture(const char* dirs, const char* name) {
    char p[1024];
    memset(ram, 0, sizeof ram);
    memset(iram, 0, sizeof iram);
    memset(wram, 0, sizeof wram);
    memset(wramx, 0, sizeof wramx);
    for (const char* d = dirs; d && *d;) { // several folders, ':' between them (the fixtures are split across checkouts)
        const char* end = strchr(d, ':');
        int l = end ? (int) (end - d) : (int) strlen(d);
        snprintf(p, sizeof p, "%.*s/%s/ewram.bin", l, d, name);
        if (file(p, ram, sizeof ram)) {
            snprintf(p, sizeof p, "%.*s/%s/iwram.bin", l, d, name);
            return file(p, iram, sizeof iram) > 0;
        }
        snprintf(p, sizeof p, "%.*s/%s/wram.bin", l, d, name);
        if (file(p, wram, sizeof wram)) {
            snprintf(p, sizeof p, "%.*s/%s/wramx.bin", l, d, name);
            file(p, wramx, sizeof wramx);
            return true;
        }
        d = end ? end + 1 : NULL;
    }
    return false;
}

static bool open_rom(struct pd_game* g, const char* dir, const char* name) {
    static uint8_t* rom;
    static unsigned load;
    char p[1024];
    snprintf(p, sizeof p, "%s/%s", dir, name);
    FILE* f = fopen(p, "rb");
    if (!f) return false;
    fseek(f, 0, SEEK_END);
    long n = ftell(f);
    fseek(f, 0, SEEK_SET);
    free(rom);
    rom = malloc((size_t) n);
    bool ok = rom && fread(rom, 1, (size_t) n, f) == (size_t) n;
    fclose(f);
    if (!ok) return false;
    memset(g, 0, sizeof *g);
    pd_game_detect(g, rom, (size_t) n);
    g->rom = rom;
    g->romSize = (size_t) n;
    g->loadId = ++load;
    pd_game_identify(g);
    playing = g;
    return true;
}

// The companion's own names, as every screen shows them ("?" for one it doesn't know).
static const char* species(const struct pd_game* g, int id) {
    static char b[2][64];
    static int k;
    if (id == PD_SPECIES_EGG) return "Egg";
    const char* n = pd_species_name(g, id, b[k ^= 1], sizeof b[0]);
    return n && *n && *n != '#' ? n : "?";
}
static const char* item(const struct pd_game* g, int id) {
    const char* n = pd_item_name(g, id);
    return n && *n ? n : "?";
}

struct game {
    const char* rom;
    const char* fixture; // the save on the field; "<fixture>_battle" its battle ("" = none to check)
    const char* title;
    const char* party;  // "Name Lv" of every slot, ", " between
    const char* bag;    // "Name xN" of items it has (by name; some of them), ", " between
    int items;          // how many items the whole bag has (-1 = not said by the app's test)
    long money;
    const char* place;
    int mapGroup, mapNum; // -1 = not said
    const char* mine;   // the battle: "Name Lv" on each side
    const char* foe;
    const char* moves;  // the player's, ", " between (NULL = not said)
    void (*extra)(const struct pd_game* g, const struct pd_snapshot* s); // its own checks
};

static void party_text(const struct pd_game* g, const struct pd_snapshot* s, char* out, size_t len) {
    out[0] = 0;
    for (int i = 0; i < s->partyCount; i++)
        snprintf(out + strlen(out), len - strlen(out), "%s%s %d", i ? ", " : "",
                 species(g, s->party[i].species), s->party[i].level);
}

static int bag_text(const struct pd_game* g, const struct pd_snapshot* s, char* out, size_t len) {
    int n = 0;
    out[0] = 0;
    for (int p = 0; p < PD_POCKET_COUNT; p++)
        for (int i = 0; i < s->bag[p].count; i++, n++)
            snprintf(out + strlen(out), len - strlen(out), "%s%s x%d", n ? ", " : "", item(g, s->bag[p].items[i].id),
                     s->bag[p].items[i].quantity);
    return n;
}

static void battler_text(const struct pd_game* g, const struct pd_battle_mon* m, char* out, size_t len) {
    snprintf(out, len, "%s %d", species(g, m->species), m->level);
}

static uint32_t crc_of(const void* p, size_t n) {
    const uint8_t* b = p;
    uint32_t c = ~0u;
    for (size_t i = 0; i < n; i++) {
        c ^= b[i];
        for (int k = 0; k < 8; k++) c = c >> 1 ^ (0xEDB88320u & -(c & 1));
    }
    return ~c;
}

static bool drawn(const uint32_t* px, int n) { // a picture: some of it see-through (0xFF000000), some not, three colours or more
    int solid = 0, colours = 0;
    uint32_t seen[3];
    for (int i = 0; i < n; i++) {
        if (px[i] == 0xFF000000u) continue;
        solid++;
        bool had = false;
        for (int k = 0; k < colours; k++) had |= seen[k] == px[i];
        if (!had && colours < 3) seen[colours++] = px[i];
    }
    return solid > n / 16 && solid < n && colours == 3;
}

// What only the ROM gives: every party Pokémon's icon, its types, the bag's descriptions, HERE's wild list, the Pokédex page.
static void check_rom(const struct game* t, const struct pd_game* g, const struct pd_snapshot* s, bool dump) {
    for (int i = 0; i < s->partyCount; i++) {
        int id = s->party[i].species, t1 = -1, t2 = -1;
        const uint32_t* px = pd_mon_icon_pixels(g, id, false);
        CHECK(px && drawn(px, PD_ICON * PD_ICON), "%s: no icon for %s", t->rom, species(g, id));
        if (id == PD_SPECIES_EGG) continue;
        pd_species_type_pair(g, id, &t1, &t2);
        const char *n1 = pd_type_name(g, t1), *n2 = pd_type_name(g, t2);
        CHECK(n1 && *n1 && *n1 != '?' && n2 && *n2 && *n2 != '?', "%s: %s is type %d / %d", t->rom, species(g, id), t1, t2);
        if (dump) printf("  %s: icon %08X, %s / %s\n", species(g, id), px ? crc_of(px, 4 * PD_ICON * PD_ICON) : 0, n1, n2);
    }
    if (gameBoy) return; // (no Game Boy game's item text is read here: the desktop and 3DS companion shows none)
    int items = 0, told = 0;
    for (int p = 0; p < PD_POCKET_COUNT; p++)
        for (int i = 0; i < s->bag[p].count; i++, items++) {
            const char* d = pd_item_description(g, s->bag[p].items[i].id);
            told += d && strlen(d) > 8;
            if (dump && i < 2) printf("  %s: \"%.24s...\"\n", item(g, s->bag[p].items[i].id), d ? d : ""); // (never the whole text)
        }
    if (dump) printf("  %d of %d items have a description\n", told, items);
    CHECK(told == items, "%s: %d of %d items have a description", t->rom, told, items);
}

static const struct pd_wild_set* wild_at(const struct pd_game* g, const struct pd_snapshot* s, int group, int num) {
    static struct pd_snapshot at;
    static struct pd_wild_set w;
    at = *s;
    at.mapGroup = group;
    at.mapNum = num;
    memset(&w, 0, sizeof w);
    return pd_wild_here(g, &at, &w) ? &w : NULL;
}

static void wild_text(const struct pd_game* g, const struct pd_wild_set* w, char* out, size_t len) {
    out[0] = 0;
    for (int i = 0; w && i < w->count[0]; i++)
        snprintf(out + strlen(out), len - strlen(out), "%s%s %d-%d %d%%", i ? ", " : "", species(g, w->mons[0][i].species),
                 w->mons[0][i].minLv, w->mons[0][i].maxLv, w->mons[0][i].pct);
}

static void check(const struct game* t, const char* roms, const char* fixtures) {
    static struct pd_snapshot s;
    static char text[8192];
    struct pd_game g;
    bool dump = getenv("PD_READS_DUMP") != NULL;
    if (!open_rom(&g, roms, t->rom)) { printf("skip %s (no ROM)\n", t->rom); return; }
    checked++;
    if (dump) printf("%s\n  title %s, %s\n", t->rom, g.title ? g.title : "-", g.cfg ? "a config" : g.unsupported ? g.unsupported : "no config");
    CHECK(g.cfg && !g.unsupported, "%s: not read (%s)", t->rom, g.unsupported ? g.unsupported : "no config");
    if (!g.cfg) return;
    gameBoy = g.cfg->gb != NULL;
    CHECK(g.title && !strcmp(g.title, t->title), "%s: called %s", t->rom, g.title ? g.title : "nothing");
    if (!fixture(fixtures, t->fixture)) { CHECK(false, "%s: no fixture", t->fixture); return; }
    pd_snapshot_read(&s, &g, rd, NULL);
    party_text(&g, &s, text, sizeof text);
    if (dump) printf("  party %s\n", text);
    CHECK(!strcmp(text, t->party), "%s: party %s", t->fixture, text);
    int n = bag_text(&g, &s, text, sizeof text);
    if (dump) printf("  bag (%d) %s\n", n, text);
    CHECK(t->items < 0 || n == t->items, "%s: %d items", t->fixture, n);
    char want[128];
    for (const char* b = t->bag; b && *b;) {
        const char* end = strstr(b, ", ");
        int l = end ? (int) (end - b) : (int) strlen(b);
        snprintf(want, sizeof want, "%.*s", l, b);
        const char* at = text;
        bool found = false;
        while (!found && (at = strstr(at, want))) { // (a whole entry: "Potion x2" isn't "Super Potion x20")
            found = (at == text || at[-1] == ' ') && (at[l] == ',' || !at[l]) && (at == text || at[-2] == ',');
            at++;
        }
        CHECK(found, "%s: no %s in its bag (%s)", t->fixture, want, text);
        b = end ? end + 2 : NULL;
    }
    for (int p = 0; p < PD_POCKET_COUNT; p++)
        for (int i = 0; i < s.bag[p].count; i++)
            CHECK(s.bag[p].items[i].quantity >= 1 && s.bag[p].items[i].quantity <= 999, "%s: item %d x%d", t->fixture,
                  s.bag[p].items[i].id, s.bag[p].items[i].quantity);
    const char* place = pd_mapsec_name(&g, s.mapsec);
    if (dump) printf("  money %ld, place %d %s, map %d.%d, dex %s\n", s.money, s.mapsec, place, s.mapGroup, s.mapNum, s.dexOk ? "read" : "-");
    CHECK(s.money == t->money, "%s: money %ld", t->fixture, s.money);
    CHECK(!t->place || !strcmp(place, t->place), "%s: in %s (%d)", t->fixture, place, s.mapsec);
    CHECK(t->mapGroup < 0 || (s.mapGroup == t->mapGroup && s.mapNum == t->mapNum), "%s: map %d.%d", t->fixture, s.mapGroup, s.mapNum);
    CHECK(!s.inBattle, "%s: in a battle", t->fixture);
    check_rom(t, &g, &s, dump);
    if (t->extra) t->extra(&g, &s);
    if (!t->foe) return;
    snprintf(want, sizeof want, "%s_battle", t->fixture);
    if (!fixture(fixtures, want)) { CHECK(false, "%s: no fixture", want); return; }
    pd_snapshot_read(&s, &g, rd, NULL);
    CHECK(s.inBattle && !s.isDouble && !s.isTrainer, "%s: battle %d double %d trainer %d", want, s.inBattle, s.isDouble, s.isTrainer);
    char me[64], foe[64];
    battler_text(&g, &s.battlers[PD_POS_PLAYER_LEFT], me, sizeof me);
    battler_text(&g, &s.battlers[PD_POS_OPPONENT_LEFT], foe, sizeof foe);
    const struct pd_battle_mon* m = &s.battlers[PD_POS_PLAYER_LEFT];
    text[0] = 0;
    for (int i = 0; i < PD_NUM_MOVES; i++)
        if (m->moves[i]) {
            char nb[64];
            const char* name = pd_move_name(&g, m->moves[i], nb, sizeof nb);
            snprintf(text + strlen(text), sizeof text - strlen(text), "%s%s", i ? ", " : "", name && *name ? name : "?");
        }
    if (dump) printf("  battle %s (%s) against %s, state %d\n", me, text, foe, s.battleState);
    CHECK(!strcmp(me, t->mine), "%s: mine %s", want, me);
    CHECK(!strcmp(foe, t->foe), "%s: foe %s", want, foe);
    CHECK(!strstr(text, "?") && (!t->moves || !strcmp(text, t->moves)), "%s: moves %s", want, text);
    CHECK(s.battleState == PD_BATTLE_ACTION, "%s: battle state %d", want, s.battleState);
}

static void wild_is(const struct pd_game* g, const struct pd_snapshot* s, int group, int num, const char* want) {
    char text[1024];
    wild_text(g, wild_at(g, s, group, num), text, sizeof text);
    if (getenv("PD_READS_DUMP")) printf("  wild %d.%d %s\n", group, num, text);
    CHECK(!strcmp(text, want), "%s: wild %d.%d is %s", g->title, group, num, text);
}

static void types_are(const struct pd_game* g, int id, const char* a, const char* b) {
    int t1, t2;
    pd_species_type_pair(g, id, &t1, &t2);
    CHECK(!strcmp(pd_type_name(g, t1), a) && !strcmp(pd_type_name(g, t2), b), "%s: %s is %s / %s", g->title, species(g, id),
          pd_type_name(g, t1), pd_type_name(g, t2));
}

static void page_is(const struct pd_game* g, int national, int id, const char* category, int dm, int hg) {
    struct pd_dex_entry e;
    bool ok = pd_dex_available(g) && pd_dex_entry(g, national, &e);
    CHECK(ok && e.species == id && !strcmp(e.category, category) && e.heightDm == dm && e.weightHg == hg && strlen(e.description) > 20,
          "%s: No. %d is %d %s, %d dm, %d hg", g->title, national, ok ? e.species : -1, ok ? e.category : "-", ok ? e.heightDm : 0,
          ok ? e.weightHg : 0);
}

// EpsilonEmeraldDecodeTest: ROUTE 101's grass, its own Gallade (species 430, No. 412), the save's Hoenn count on its screen.
static void epsilon_extra(const struct pd_game* g, const struct pd_snapshot* s) {
    wild_is(g, s, 0, 16, "Wurmple 2-3 45%, Poochyena 2-3 45%, Zigzagoon 2-3 10%");
    page_is(g, 412, 430, "Blade", 16, 520);
    page_is(g, 1, 1, "Seed", 7, 69);
    int seen = 0, owned = 0;
    for (int i = 0; i < 241; i++) {
        int n = pd_dex_regional(g, i);
        seen += n > 0 && pd_dex_seen(s, n);
        owned += n > 0 && pd_dex_caught(s, n);
    }
    CHECK(seen == 83 && owned == 28, "%s: Hoenn seen %d, own %d", g->title, seen, owned);
}

// ModernEmeraldDecodeTest: what follows the save's settings.
static void modern_extra(const struct pd_game* g, const struct pd_snapshot* s) {
    struct pd_modern_settings m = {.shinyBelow = 8};
    struct pd_dex_entry e;
    int pct = -1;
    (void) s;
    pd_modern_emerald_use(&m);
    types_are(g, 394, "Psychic", "Psychic"); // GARDEVOIR with FAIRY TYPE off; a new species is Fairy regardless
    types_are(g, 444, "Fairy", "Fairy");
    CHECK(pd_modern_emerald_pct(g, 18, 16, &pct) && pct == 200, "Modern Emerald: Fairy on Dragon %d", pct);
    CHECK(pd_modern_emerald_pct(g, 16, 18, &pct) && pct == 0, "Modern Emerald: Dragon on Fairy %d", pct);
    CHECK(pd_dex_entry(g, 25, &e) && e.stats[2] == 30 && e.stats[3] == 40, "Modern Emerald: PIKACHU's DEF %d, SP.ATK %d", e.stats[2], e.stats[3]);
    m.fairyTypes = m.newStats = true;
    pd_modern_emerald_use(&m);
    types_are(g, 394, "Psychic", "Fairy");
    CHECK(pd_dex_entry(g, 25, &e) && e.stats[2] == 40 && e.stats[3] == 50, "Modern Emerald: NEW STATS' PIKACHU has DEF %d, SP.ATK %d", e.stats[2], e.stats[3]);
    page_is(g, 399, 423, "Blade", 16, 520);
    pd_modern_emerald_use(NULL);
    wild_is(g, s, 0, 16, "Wurmple 2-3 45%, Poochyena 2-3 45%, Zigzagoon 2-3 10%"); // ROUTE 101's own set (VAR_ENCOUNTER_TABLE 0)
}

// AmbrosiaTest: its own gender rule (the cart's GetGender), over the save's third Pokémon, its dex page and its types.
static void ambrosia_extra(const struct pd_game* g, const struct pd_snapshot* s) {
    static const struct { uint8_t dv0, dv1; int gender; } DVS[] = {
        {0xFF, 0xFE, PD_GENDER_MALE}, {0xFE, 0xFF, PD_GENDER_FEMALE}, {0xF0, 0xF1, PD_GENDER_FEMALE}, // (Crystal's rule: a male)
    };
    static struct pd_snapshot now;
    uint32_t pikachu = g->cfg->gb->partyMons + 2 * 48;
    uint8_t* dv = wramx + (pikachu >> 16) * 0x1000 + (pikachu & 0xFFFF) - 0xD000 + 21;
    for (size_t i = 0; i < sizeof DVS / sizeof *DVS; i++) {
        dv[0] = DVS[i].dv0;
        dv[1] = DVS[i].dv1;
        pd_snapshot_read(&now, g, rd, NULL);
        CHECK((int) now.party[2].gender == DVS[i].gender, "Ambrosia: DVs %02X %02X are gender %d", dv[0], dv[1], now.party[2].gender);
    }
    CHECK(!strcmp(species(g, 253), "Arceus"), "Ambrosia: 253 is %s", species(g, 253));
    page_is(g, 4, 4, "Lizard", 6, 86);
    struct pd_dex_entry e;
    CHECK(pd_dex_entry(g, 10, &e) && e.species == 10 && strstr(e.category, "entipede"), "Ambrosia: No. 10 is a %s", e.category);
    const uint32_t* egg = pd_mon_icon_pixels(g, PD_SPECIES_EGG, false);
    CHECK(egg && drawn(egg, PD_ICON * PD_ICON), "Ambrosia: no egg icon");
    (void) s;
}

#define EPSILON(v, f) {"Pokemon Epsilon Emerald (v" v ").gba", f, "Pokémon Epsilon Emerald", \
    "Kadabra 36, Manectric 36, Trapinch 27, Blaziken 44, Pelipper 43, Seedot 11", \
    "Potion x2, Silk Scarf x1, Great Ball x6, Poké Ball x2, Premier Ball x1, Nest Ball x3, Ultra Ball x6, TM05 x1, TM50 x1, " \
    "HM01 x1, HM06 x1, Cheri Berry x4, Wailmer Pail x1, Mega Bracelet x1", -1, 185092, "Route 114", 0, 29, \
    "Kadabra 36", "Zigzagoon 5", NULL, epsilon_extra}

// What the app's decode tests expect of the same fixtures (shared/src/androidUnitTest: EpsilonEmeraldDecodeTest & co.).
static const struct game GBA_GAMES[] = {
    {"Pokemon Crystal Advance Redux (22-11-25).gba", "crystal_advance_redux", "Pokémon Crystal Advance Redux",
     "Cyndaquil 5, Totodile 6, Chikorita 7", "Potion x5, Poké Ball x10", 2, 13000, NULL, -1, -1, "Cyndaquil 5", "Sentret 3", NULL, NULL},
    {"Pokemon Modern Emerald (v3.6).gba", "modern_emerald", "Pokémon Modern Emerald",
     "Treecko 5, Sylveon 30, Gardevoir 35, Marill 12, Gallade 40, Mawile 20", "Potion x5, Repel x2, Poké Ball x10, Oran Berry x3",
     -1, 3000, NULL, 25, 40, "Treecko 5", "Zigzagoon 5", NULL, modern_extra},
    EPSILON("1.0.0", "epsilon_emerald"),
    EPSILON("1.0.3", "epsilon_emerald_v1_0_3"),
    EPSILON("1.0.4", "epsilon_emerald_v1_0_4"),
    EPSILON("1.0.5", "epsilon_emerald_v1_0_5"),
    EPSILON("1.0.6", "epsilon_emerald_v1_0_6"),
    {"Pokemon FireRed & LeafGreen+ (v1.5.1).gba", "frlg_plus", "Pokémon FireRed & LeafGreen+",
     "PIKACHU 10, CHARMANDER 12, SNORLAX 8", "POTION x5, POKé BALL x10, ORAN BERRY x3, LEFTOVERS x1", 6, 3000, "PALLET TOWN", 4, 1,
     "PIKACHU 10", "PIDGEY 5", NULL, NULL},
    {"Pokemon Rhythm (v1.7.1).gba", "rhythm_v1_7_1", "Pokémon Rhythm", "Charmander 10, Pikachu 8, Magikarp 5",
     "Heart Scale x1, Potion x5, Repel x2, Stardust x1, Quest Menu x1, Poké Ball x5", 6, 5000, "Notewood Town", -1, -1,
     "Charmander 10", "Pikachu 5", "Scratch, Growl, Ember, Smokescreen", NULL},
    {"Pokemon Light Platinum (Light Platinum+).gba", "light_platinum", "Pokémon Light Platinum",
     "Rayquaza 100, Groudon 56, Zapdos 68, Blaziken 100, Charizard 100, Articuno 68", NULL, -1, 4961, NULL, -1, -1,
     "Rayquaza 100", "Pikachu 5", "Fly, Waterfall, Dive, Surf", NULL},
    {"Pokemon Light Platinum (Light Platinum+) (2026-07-25).gba", "light_platinum_b", "Pokémon Light Platinum",
     "Pidgeot 30, Pikachu 14, Charmander 12, Squirtle 12, Egg 5", "Potion x5, Poké Ball x10, Repel x3", -1, 3000, "Yellow Town", -1, -1,
     "Pidgeot 30", "Pikachu 5", NULL, NULL},
    {"Pokemon Light Platinum (Original).gba", "light_platinum_original", "Pokémon Light Platinum",
     "Staraptor 30, Pikachu 14, Charmander 12, Squirtle 12, Egg 5", "Potion x5, Poke Ball x10, Repel x3", -1, 3000, "Yellow City", -1, -1,
     "Staraptor 30", "Pikachu 5", NULL, NULL},
};

static const struct game GB_GAMES[] = {
    {"Pokemon Ambrosia (v3.2.0).gbc", "ambrosia_v320", "Pokémon Ambrosia",
     "Charmander 14, Mudkip 12, Pikachu 11, Eevee 10, Gastly 11, Drilbur 13", "Potion x3, Antidote x2, Poké Ball x10, Bicycle x1",
     -1, 6000, "New Bark Town", -1, -1, "Charmander 14", "Venipede 5", NULL, ambrosia_extra},
    // v3.2.1's own fixture isn't kept; v3.2.0's save loads in it and the two share their RAM (GEN2_AMBROSIA), so its ROM
    // reads v3.2.0's capture.
    {"Pokemon Ambrosia (v3.2.1).gbc", "ambrosia_v320", "Pokémon Ambrosia",
     "Charmander 14, Mudkip 12, Pikachu 11, Eevee 10, Gastly 11, Drilbur 13", "Potion x3, Antidote x2, Poké Ball x10, Bicycle x1",
     -1, 6000, "New Bark Town", -1, -1, "Charmander 14", "Venipede 5", NULL, ambrosia_extra},
    // v3.2.2's replaced release: the same RAM and tables as v3.2.2, so the same capture again.
    {"Pokemon Ambrosia (v3.2.2) (Alt 1).gbc", "ambrosia_v320", "Pokémon Ambrosia",
     "Charmander 14, Mudkip 12, Pikachu 11, Eevee 10, Gastly 11, Drilbur 13", "Potion x3, Antidote x2, Poké Ball x10, Bicycle x1",
     -1, 6000, "New Bark Town", -1, -1, "Charmander 14", "Venipede 5", NULL, ambrosia_extra},
};

int main(int argc, char** argv) {
    if (argc < 4) { fprintf(stderr, "usage: %s <gba ROM folder> <gbc ROM folder> <fixtures>\n", argv[0]); return 2; }
    for (size_t i = 0; i < sizeof GBA_GAMES / sizeof *GBA_GAMES; i++) check(&GBA_GAMES[i], argv[1], argv[3]);
    for (size_t i = 0; i < sizeof GB_GAMES / sizeof *GB_GAMES; i++) check(&GB_GAMES[i], argv[2], argv[3]);
    if (bad) { printf("%d failed over %d games\n", bad, checked); return 1; }
    printf("OK: %d games read as the app reads them\n", checked);
    return 0;
}
