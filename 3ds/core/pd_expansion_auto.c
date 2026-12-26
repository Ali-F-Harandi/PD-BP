// The app's ExpansionAuto.kt and MappedExpansionText.kt in C: an expansion hack read from itself (pd_expansion_auto.h).
#include "pd_expansion_auto.h"

#include <stdlib.h>
#include <string.h>

#include "pd_engine_sites.h"
#include "pd_romart.h"
#include "pd_tables.h"
#include "../../shared/src/commonMain/cpp/pk_rom_touch.h"

#define ROM_BASE 0x08000000u
// The Game Freak header (0x100) and the fields read from it.
#define GF_ICON_PALETTES 0x140
#define GF_PARTY_COUNT 0x190
#define GF_PARTY 0x194
#define GF_PLAYER_GENDER 0x1A4
#define GF_SPECIES_INFO 0x1BC
#define GF_ITEMS 0x1C8
#define GF_MOVES 0x1CC
#define EMERALD_PARTY 0x238u // Emerald's offsetof(SaveBlock1, playerParty)
#define PARTY_BYTES (6 * 100)
// gSpeciesInfo's fields read past the name (the same from 1.10 to 1.17).
#define SPECIES_ICON 0x68
#define SPECIES_ICON_PAL 0x8A
// gItemsInfo with name pointers: its name +0x14, its icon +0x24.
#define ITEM_NAME 0x14
#define ITEM_ICON 0x24
#define MIN_SECTIONS 150
#define MAX_SECTIONS 512
#define SAVE_BLOCK1_SPAN 0x4000u
#define MAX_POCKETS 10
#define KEY_SEARCH 0x200

static int why;
int pd_xauto_why(void) { return why; }

static uint32_t u32(const uint8_t* b) { return (uint32_t) b[0] | (uint32_t) b[1] << 8 | (uint32_t) b[2] << 16 | (uint32_t) b[3] << 24; }
static int u16(const uint8_t* b) { return b[0] | b[1] << 8; }

struct rom {
    const uint8_t* b;
    size_t size;
};
static bool in_rom(const struct rom* r, uint32_t p, uint32_t len) {
    return p >= ROM_BASE && (uint64_t) p - ROM_BASE + len <= r->size;
}
static const uint8_t* at(const struct rom* r, uint32_t p) {
    pk_rom_touch(r->b + (p - ROM_BASE), 0x400); // the most anything reads from one call
    return r->b + (p - ROM_BASE);
}

// The game's text at [p] (Gen3Text in the Western games' bytes) as UTF-8: false when it isn't a short name ending in 0xFF
// within 40 bytes, or holds a control code.
static bool text_at(const struct rom* r, uint32_t p, char* out, size_t outLen) {
    if (!in_rom(r, p, 1)) return false;
    size_t avail = r->size - (p - ROM_BASE), n = avail < 40 ? avail : 40;
    const uint8_t* s = at(r, p);
    size_t len = 0;
    while (len < n && s[len] != 0xFF) {
        if (s[len] >= 0xF7) return false; // a control code (placeholders, colours) isn't a name
        len++;
    }
    if (len == n || len == 0) return false;
    pd_gen3_text(s, len, out, outLen);
    return out[0] != 0 && out[0] != ' ';
}

// Latin letters in the Western games' bytes.
static int letters(const char* s, uint8_t* out) {
    int n = 0;
    for (; *s; s++) out[n++] = (uint8_t) (*s >= 'A' && *s <= 'Z' ? 0xBB + (*s - 'A') : 0xD5 + (*s - 'a'));
    return n;
}

// [needle] followed by 0xFF in hay[from, len), its offset; -1 none.
static int index_of(const uint8_t* hay, int len, const uint8_t* needle, int n, int from) {
    for (int i = from; i + n < len; i++)
        if (!memcmp(hay + i, needle, (size_t) n) && hay[i + n] == 0xFF) return i;
    return -1;
}

static bool ieq(const char* a, const char* b) {
    for (; *a && *b; a++, b++) {
        char x = *a >= 'a' && *a <= 'z' ? (char) (*a - 32) : *a, y = *b >= 'a' && *b <= 'z' ? (char) (*b - 32) : *b;
        if (x != y) return false;
    }
    return !*a && !*b;
}
static bool icontains(const char* hay, const char* needle) {
    size_t n = strlen(needle);
    for (; *hay; hay++) {
        size_t i = 0;
        while (i < n && hay[i]) {
            char x = hay[i] >= 'a' && hay[i] <= 'z' ? (char) (hay[i] - 32) : hay[i];
            char y = needle[i] >= 'a' && needle[i] <= 'z' ? (char) (needle[i] - 32) : needle[i];
            if (x != y) break;
            i++;
        }
        if (i == n) return true;
    }
    return false;
}

// gRegionMapEntries by its shape: the ROM's longest run of { u8 x, y, width, height; const u8 *name } (150 at least, every
// place at least one tile wide and tall) nearly all of whose names are text.
static bool sections(const struct rom* r, uint32_t* where, int* count) {
    int best = 0;
    uint32_t bestAt = 0;
    const size_t end = r->size & ~(size_t) 3;
    size_t i = 0;
    char name[64];
    while (i + 8 <= end) {
        const uint8_t* b = r->b + i;
        pk_rom_touch(b, 8);
        bool entry = (b[7] == 0x08 || b[7] == 0x09) && b[0] < 64 && b[1] < 64 && b[2] >= 1 && b[2] <= 31 && b[3] >= 1 && b[3] <= 31;
        if (!entry) {
            i += 4;
            continue;
        }
        size_t start = i;
        int run = 0;
        while (i + 8 <= end) {
            const uint8_t* e = r->b + i;
            pk_rom_touch(e, 8);
            if (!((e[7] == 0x08 || e[7] == 0x09) && e[0] < 64 && e[1] < 64 && e[2] >= 1 && e[2] <= 31 && e[3] >= 1 && e[3] <= 31)) break;
            run++;
            i += 8;
        }
        if (run >= MIN_SECTIONS && run > best) {
            int n = run < MAX_SECTIONS ? run : MAX_SECTIONS, named = 0;
            for (int k = 0; k < n; k++) {
                pk_rom_touch(r->b + start + (size_t) k * 8, 8);
                if (text_at(r, u32(r->b + start + (size_t) k * 8 + 4), name, sizeof name)) named++;
            }
            if (named * 10 >= n * 9) {
                best = n;
                bestAt = ROM_BASE + (uint32_t) start;
            }
        }
        // The run ended where a record didn't fit: look on from the next word (records are 4-aligned too).
        if (i == start) i += 4;
    }
    if (!best) return false;
    *where = bestAt;
    *count = best;
    return true;
}

static bool no(int step) {
    why = step;
    return false;
}

bool pd_xauto_describe(const uint8_t* romBytes, size_t size, struct pd_xauto* out) {
    struct rom rr = { romBytes, size }, *r = &rr;
    memset(out, 0, sizeof *out);
    if (!romBytes || size < 0x400 || size > 0x2000000) return no(1);
    const uint8_t* head = romBytes;
    pk_rom_touch(head, 0x400);
    int blk = -1;
    for (int o = 0; o <= 0x400 - 24; o++)
        if (!memcmp(head + o, "RHHEXP", 6)) {
            blk = o;
            break;
        }
    if (blk < 0) return no(1);
    out->major = head[blk + 6];
    out->minor = head[blk + 7];
    out->patch = head[blk + 8];
    out->moveCount = u16(head + blk + 10);
    out->speciesCount = u16(head + blk + 12);
    out->itemCount = u16(head + blk + 20);
    out->speciesInfo = u32(head + GF_SPECIES_INFO);
    out->items = u32(head + GF_ITEMS);
    out->moves = u32(head + GF_MOVES);
    out->monIconPalettes = u32(head + GF_ICON_PALETTES);
    out->playerGenderOff = u32(head + GF_PLAYER_GENDER);
    out->size = (uint32_t) size;
    // A record keeps its species and moves in 11 bits and its item in 10: a game past those isn't this shape.
    if (out->speciesCount < 387 || out->speciesCount > 2047 || out->moveCount < 355 || out->moveCount > 2047 ||
        out->itemCount < 300 || out->itemCount > 1023 || out->playerGenderOff < 8 || out->playerGenderOff > 0x40)
        return no(2);
    uint32_t party = u32(head + GF_PARTY);
    if (party != u32(head + GF_PARTY_COUNT) + 4 || party < EMERALD_PARTY || party > EMERALD_PARTY + 0x100) return no(16);
    if (!in_rom(r, out->speciesInfo, 0x400) || !in_rom(r, out->items, 0x400) || !in_rom(r, out->moves, 0x400) ||
        !in_rom(r, out->monIconPalettes, 48))
        return no(3);

    // gSpeciesInfo: species 1 and 2's names, one record apart.
    uint8_t bulba[16], ivy[16];
    int nb = letters("Bulbasaur", bulba), ni = letters("Ivysaur", ivy);
    const uint8_t* sp = at(r, out->speciesInfo);
    int first = index_of(sp, 0x400, bulba, nb, 0);
    if (first < 0) return no(6);
    int second = index_of(sp, 0x400, ivy, ni, first + 1);
    if (second < 0) return no(7);
    out->speciesStride = second - first;
    out->speciesNameOff = first - out->speciesStride;
    if (out->speciesStride < 0x80 || out->speciesStride > 0x180 || out->speciesStride % 4 || out->speciesNameOff < 0 ||
        out->speciesNameOff >= out->speciesStride)
        return no(8);
    if (!in_rom(r, out->speciesInfo, (uint32_t) (out->speciesCount * out->speciesStride)) || out->speciesStride <= SPECIES_ICON_PAL)
        return no(9);
    // ... and its icon where this reads it: tiles in the ROM, one of the six shared palettes.
    if (!in_rom(r, u32(sp + out->speciesStride + SPECIES_ICON), 512) || (sp[out->speciesStride + SPECIES_ICON_PAL] & 7) > 5)
        return no(10);

    // gMovesInfo: a name pointer first; moves 1 and 2 are the base game's.
    const uint8_t* mv = at(r, out->moves);
    char a[64], b[64];
    for (int s = 0x20; s <= 0x60 && !out->moveStride; s += 4)
        if (text_at(r, u32(mv + s), a, sizeof a) && ieq(a, "Pound") && text_at(r, u32(mv + 2 * s), b, sizeof b) && ieq(b, "Karate Chop"))
            out->moveStride = s;
    if (!out->moveStride) return no(11);
    if (!in_rom(r, out->moves, (uint32_t) (out->moveCount * out->moveStride))) return no(12);

    // gItemsInfo: a name pointer at +0x14; the first items are Balls.
    const uint8_t* its = at(r, out->items);
    for (int s = 0x28; s <= 0x60 && !out->itemStride; s += 4) {
        bool balls = in_rom(r, u32(its + s + ITEM_ICON), 8);
        for (int k = 1; k <= 4 && balls; k++)
            balls = text_at(r, u32(its + s * k + ITEM_NAME), a, sizeof a) && icontains(a, "Ball");
        if (balls) out->itemStride = s;
    }
    if (!out->itemStride) return no(13);
    if (!in_rom(r, out->items, (uint32_t) (out->itemCount * out->itemStride))) return no(14);

    if (!sections(r, &out->sections, &out->sectionCount)) return no(15);
    out->moneyOff = party + PARTY_BYTES;
    out->saveBlock1PosOff = party - EMERALD_PARTY;
    why = 0;
    return true;
}

// ---- The config and its text --------------------------------------------------------------------------------------

extern const struct pd_text pd_text_wishes; // expansion's type numbering, names and chart (Normal = 1, Fairy = 19)

struct xauto {
    struct pd_config cfg; // first: pd_xauto_free gets it back from the config
    struct pd_text text;
    struct pd_item_descs descs;
    char** species;
    char** items;
    char** mapsecs;
    struct pd_move_info* moves;
    char** moveNames;
    uint8_t (*types)[2];
    uint8_t* gender;
    int speciesN, itemsN, movesN, mapsecsN;
};

static char* dup_text(const char* s) {
    size_t n = strlen(s) + 1;
    char* d = malloc(n);
    if (d) memcpy(d, s, n);
    return d;
}

static void free_names(char** names, int n) {
    for (int i = 0; names && i < n; i++) free(names[i]);
    free(names);
}

void pd_xauto_free(struct pd_config* c) {
    if (!c) return;
    struct xauto* x = (struct xauto*) c;
    free_names(x->species, x->speciesN);
    free_names(x->items, x->itemsN);
    free_names(x->mapsecs, x->mapsecsN);
    free_names(x->moveNames, x->movesN);
    free(x->moves);
    free(x->types);
    free(x->gender);
    free(x);
}

// The BattlePokemon layouts the mapped expansion builds have, the version's own first.
static const struct pd_battle_layout* const* battle_layouts(const struct pd_xauto* x) {
    static const struct pd_battle_layout* order[5];
    const struct pd_battle_layout* own = x->major > 1 || x->minor >= 16 ? &pd_battle_layout_gen3_evolved
        : x->minor == 15                                              ? &pd_battle_layout_wishes
        : x->minor >= 13                                              ? &pd_battle_layout_team_rocket_v3
                                                                      : &pd_battle_layout_expansion;
    const struct pd_battle_layout* all[5] = { &pd_battle_layout_gen3_evolved, &pd_battle_layout_wishes, &pd_battle_layout_team_rocket_v3,
                                              &pd_battle_layout_recordkeepers, &pd_battle_layout_expansion };
    int n = 0;
    order[n++] = own;
    for (int i = 0; i < 5; i++)
        if (all[i] != own) order[n++] = all[i];
    return order;
}

struct pd_config* pd_xauto_config(const struct pd_xauto* x, const uint32_t sites[], const uint8_t* romBytes) {
    static const int need[] = { PD_ES_PLAYER_PARTY, PD_ES_PLAYER_PARTY_COUNT, PD_ES_SAVE_BLOCK1_PTR, PD_ES_SAVE_BLOCK2_PTR,
                                PD_ES_GMAIN, PD_ES_MAP_HEADER, PD_ES_OBJECT_EVENTS, PD_ES_BATTLE_MONS, PD_ES_BATTLER_POSITIONS,
                                PD_ES_BATTLERS_COUNT, PD_ES_BATTLE_TYPE_FLAGS };
    for (size_t i = 0; i < sizeof need / sizeof *need; i++)
        if (!sites[need[i]]) return NULL;
    struct xauto* a = calloc(1, sizeof *a);
    if (!a) return NULL;
    struct rom rr = { romBytes, x->size }, *r = &rr;
    struct pd_config* c = &a->cfg;
    c->playerParty = sites[PD_ES_PLAYER_PARTY];
    c->playerPartyCount = sites[PD_ES_PLAYER_PARTY_COUNT];
    c->battleMons = sites[PD_ES_BATTLE_MONS];
    c->battlerPositions = sites[PD_ES_BATTLER_POSITIONS];
    c->battlersCount = sites[PD_ES_BATTLERS_COUNT];
    c->battleTypeFlags = sites[PD_ES_BATTLE_TYPE_FLAGS];
    c->gMain = sites[PD_ES_GMAIN];
    c->saveBlock1Ptr = sites[PD_ES_SAVE_BLOCK1_PTR];
    c->saveBlock2Ptr = sites[PD_ES_SAVE_BLOCK2_PTR];
    c->mapHeader = sites[PD_ES_MAP_HEADER];
    c->bagPockets = sites[PD_ES_BAG_POCKETS];
    c->enemyParty = sites[PD_ES_ENEMY_PARTY];
    c->battlerPartyIndexes = sites[PD_ES_BATTLER_PARTY_INDEXES];
    c->inBattleOff = 0x439;
    // No bag or money until pd_xauto_settle knows the key they're hidden with.
    c->bagCount = 0;
    c->encryptionKeyOff = 0xAC;
    c->moneyUnknown = true;
    c->moneyOff = x->moneyOff;
    c->saveBlock1PosOff = x->saveBlock1PosOff;
    c->playerGenderOff = x->playerGenderOff;
    c->battleLayout = battle_layouts(x)[0];
    c->partyLayout = &pd_party_layout_vanilla;
    c->speciesMask = 0x7FF;
    c->moveMask = 0x7FF;
    c->ppMask = 0x7F;
    c->heldItemMask = 0x3FF;
    c->longNicknames = x->major > 1 || x->minor >= 17; // EXPANSION_LONG_NAME_PARTY_MON
    c->eggSpecies = x->speciesCount;
    c->speciesCount = x->speciesCount;
    c->monIconTable = x->speciesInfo + SPECIES_ICON;
    c->monIconStride = x->speciesStride;
    c->monIconPaletteIndices = x->speciesInfo + SPECIES_ICON_PAL;
    c->monPalIdxStride = x->speciesStride;
    c->monPalIdxMask = 0x07;
    c->monIconPaletteTable = x->monIconPalettes;
    c->itemIconTable = x->items + ITEM_ICON;
    c->itemIconStride = x->itemStride;
    c->itemPalCompressed = false;
    a->descs = (struct pd_item_descs) { .base = x->items + ITEM_NAME, .stride = x->itemStride, .descOff = -8, .idOff = -1,
                                        .first = 0, .count = x->itemCount };
    c->itemDescs = &a->descs;

    // Its names (MappedExpansionText): species, their types and gender ratios; moves; items; map sections.
    a->speciesN = x->speciesCount;
    a->species = calloc((size_t) a->speciesN, sizeof *a->species);
    a->types = calloc((size_t) a->speciesN, sizeof *a->types);
    a->gender = malloc((size_t) a->speciesN);
    a->movesN = x->moveCount;
    a->moves = calloc((size_t) a->movesN, sizeof *a->moves);
    a->moveNames = calloc((size_t) a->movesN, sizeof *a->moveNames);
    a->itemsN = x->itemCount;
    a->items = calloc((size_t) a->itemsN, sizeof *a->items);
    a->mapsecsN = x->sectionCount;
    a->mapsecs = calloc((size_t) a->mapsecsN, sizeof *a->mapsecs);
    if (!a->species || !a->types || !a->gender || !a->moves || !a->moveNames || !a->items || !a->mapsecs) {
        pd_xauto_free(c);
        return NULL;
    }
    memset(a->gender, 255, (size_t) a->speciesN);
    char name[64];
    for (int id = 1; id < a->speciesN; id++) {
        const uint8_t* e = at(r, x->speciesInfo + (uint32_t) (id * x->speciesStride));
        pd_gen3_text(e + x->speciesNameOff, 13, name, sizeof name);
        if (!name[0]) continue;
        a->species[id] = dup_text(name);
        a->types[id][0] = e[6];
        a->types[id][1] = e[7];
        a->gender[id] = e[0x12];
    }
    for (int id = 1; id < a->movesN; id++) {
        const uint8_t* e = at(r, x->moves + (uint32_t) (id * x->moveStride));
        if (!text_at(r, u32(e), name, sizeof name)) continue;
        a->moveNames[id] = dup_text(name);
        int bits = u16(e + 0x0A);
        a->moves[id] = (struct pd_move_info) { a->moveNames[id], bits & 0x1F, bits >> 7 };
    }
    for (int id = 1; id < a->itemsN; id++)
        if (text_at(r, u32(at(r, x->items + (uint32_t) (id * x->itemStride)) + ITEM_NAME), name, sizeof name))
            a->items[id] = dup_text(name);
    for (int id = 0; id < a->mapsecsN; id++)
        if (text_at(r, u32(at(r, x->sections + (uint32_t) id * 8) + 4), name, sizeof name)) a->mapsecs[id] = dup_text(name);
    a->text = (struct pd_text) {
        .species = (const char* const*) a->species, .speciesCount = a->speciesN,
        .items = (const char* const*) a->items, .itemsCount = a->itemsN,
        .moves = a->moves, .movesCount = a->movesN,
        .typeNames = pd_text_wishes.typeNames, .typeNamesCount = pd_text_wishes.typeNamesCount,
        .typeChart = pd_text_wishes.typeChart, .typeChartCount = pd_text_wishes.typeChartCount,
        .speciesTypes = (const uint8_t (*)[2]) a->types, .speciesTypesCount = a->speciesN,
        .genderRatios = a->gender, .genderRatiosCount = a->speciesN,
        .mapsecs = (const char* const*) a->mapsecs, .mapsecsCount = a->mapsecsN,
    };
    c->text = &a->text;
    return c;
}

// ---- Settling on the running game ---------------------------------------------------------------------------------

static bool ewram(uint32_t p) { return p >= 0x02000000u && p < 0x02040000u; }

static bool read_u32(pd_read_fn read, void* ctx, uint32_t addr, uint32_t* v) {
    uint8_t b[4];
    if (!read(ctx, addr, b, 4)) return false;
    *v = u32(b);
    return true;
}

// A pocket's record in gBagPockets: { ItemSlot*, u8 capacity } 8 bytes apart, its slots in SaveBlock1; or from expansion 1.18
// 12 bytes apart, with a second pointer in between, the first one's capacity as a u16 at +8 and at +10 both's together in the
// low 10 bits, the pocket's own number above; 1.18's first builds have that u16 at +4 of the 8-byte record. A pocket can sit
// outside SaveBlock1 there (the TMs), so the numbers in order are what tells the table.
static bool pocket_numbered(const uint8_t* b, int index) { return u16(b + 4) >> 10 == index; }

static int pocket_capacity(const uint8_t* b, int index, int stride) {
    if (stride != 8) return u16(b + 8) & 0x3FF;
    return pocket_numbered(b, index) ? u16(b + 4) & 0x3FF : b[4];
}

static bool is_pocket(const uint8_t* b, int index, int stride, uint32_t sb1) {
    uint32_t p = u32(b);
    bool inSave = p >= sb1 && p < sb1 + SAVE_BLOCK1_SPAN;
    if (stride == 12 && (u16(b + 10) >> 10 != index || p % 4 || !ewram(p))) return false;
    bool anywhere = index > 0 && (stride == 12 || (pocket_numbered(b, index) && p % 4 == 0 && ewram(p)));
    return (inSave || anywhere) && pocket_capacity(b, index, stride) >= 1;
}

static int count_pockets(const uint8_t* b, int room, int stride, uint32_t sb1) {
    int n = 0;
    while (n < MAX_POCKETS && (n + 1) * stride <= room && is_pocket(b + n * stride, n, stride, sb1)) n++;
    return n;
}

// gBagPockets in EWRAM by its shape: five or more such records in a row ([stride] bytes apart), the older ones' slots side by
// side in SaveBlock1 without overlapping. 0 = not found.
static uint32_t find_bag_pockets(pd_read_fn read, void* ctx, uint32_t sb1, int stride) {
    static uint8_t ram[0x40000];
    if (!read(ctx, 0x02000000u, ram, sizeof ram)) return 0;
    for (int o = 0; o + 5 * stride <= (int) sizeof ram; o += 4) {
        int n = count_pockets(ram + o, (int) sizeof ram - o, stride, sb1);
        if (n < 5) continue;
        bool numbered = true;
        for (int i = 0; i < n && numbered; i++) numbered = pocket_numbered(ram + o + i * stride, i);
        if (stride == 12 || numbered) return 0x02000000u + (uint32_t) o;
        uint32_t lo = 0xFFFFFFFFu, hi = 0;
        bool apart = true;
        for (int i = 0; i < n && apart; i++) {
            const uint8_t* a = ram + o + i * stride;
            uint32_t s = u32(a), e = s + (uint32_t) pocket_capacity(a, i, stride) * 4u;
            for (int j = 0; j < n; j++) {
                if (j == i) continue;
                const uint8_t* b = ram + o + j * stride;
                uint32_t s2 = u32(b), e2 = s2 + (uint32_t) pocket_capacity(b, j, stride) * 4u;
                if (s < e2 && s2 < e) apart = false;
            }
            if (s < lo) lo = s;
            if (e > hi) hi = e;
        }
        if (apart && hi - lo <= 0x1000) return 0x02000000u + (uint32_t) o;
    }
    return 0;
}

// The bag and money made readable (keyBag): the pockets counted, and the u32 key that makes the money at most 999,999 and
// every held quantity 1 to 999, looked for where the mapped builds keep it, then nowhere (both already plausible), then
// anywhere in SaveBlock2's first 0x200 bytes when every place that fits holds the same value. Nothing from an empty bag and
// no money.
static bool key_bag(struct pd_config* c, const struct pd_xauto* x, pd_read_fn read, void* ctx, uint32_t sb1, uint32_t sb2) {
    uint32_t table = c->bagPockets;
    int stride = 8;
    if (!table && !(table = find_bag_pockets(read, ctx, sb1, 8))) table = find_bag_pockets(read, ctx, sb1, stride = 12);
    if (!table) return false;
    uint8_t pockets[MAX_POCKETS * 12];
    if (!read(ctx, table, pockets, sizeof pockets)) return false;
    int count = count_pockets(pockets, MAX_POCKETS * 8, 8, sb1);
    if (count < 5) { // the newer records, read 8 bytes apart, stop after the first
        int wide = count_pockets(pockets, sizeof pockets, 12, sb1);
        if (wide >= 5) {
            count = wide;
            stride = 12;
        } else
            stride = 8;
    }
    if (!count) return false;
    static int slots[MAX_POCKETS * 64];
    int nSlots = 0;
    for (int p = 0; p < count; p++) {
        const uint8_t* at = pockets + p * stride;
        int cap = pocket_capacity(at, p, stride) < 64 ? pocket_capacity(at, p, stride) : 64;
        uint8_t b[64 * 4];
        if (!read(ctx, u32(at), b, (size_t) cap * 4)) return false;
        // Up to the first empty slot: the games keep a pocket packed, and a retail save loaded in a hack whose pocket is
        // longer leaves junk past its last item.
        for (int i = 0; i < cap && u16(b + i * 4); i++) slots[nSlots++] = u16(b + i * 4 + 2);
    }
    uint32_t money = 0;
    if (!read_u32(read, ctx, sb1 + x->moneyOff, &money)) return false;
    uint8_t block2[KEY_SEARCH];
    if (!read(ctx, sb2, block2, sizeof block2)) return false;
    static const int KEY_OFFSETS[] = { 0xAC, 0xB0, 0xB4, 0x44 };
    int keyOff = -2; // -2 = none found, -1 = no key at all
    for (size_t i = 0; i < sizeof KEY_OFFSETS / sizeof *KEY_OFFSETS && keyOff == -2; i++) {
        uint32_t k = u32(block2 + KEY_OFFSETS[i]);
        bool ok = k >> 16 != 0 && (money ^ k) <= 999999u;
        for (int s = 0; s < nSlots && ok; s++) {
            int q = slots[s] ^ (int) (k & 0xFFFF);
            ok = q >= 1 && q <= 999;
        }
        if (ok) keyOff = KEY_OFFSETS[i];
    }
    if (keyOff == -2 && (nSlots > 0 || money != 0)) {
        bool plain = money <= 999999u;
        for (int s = 0; s < nSlots && plain; s++) plain = slots[s] >= 1 && slots[s] <= 999;
        if (plain) keyOff = -1;
    }
    if (keyOff == -2) {
        int firstAt = -1;
        uint32_t firstKey = 0;
        bool same = true;
        for (int o = 0; o + 4 <= KEY_SEARCH && same; o += 4) {
            uint32_t k = u32(block2 + o);
            bool ok = k >> 16 != 0 && (money ^ k) <= 999999u;
            for (int s = 0; s < nSlots && ok; s++) {
                int q = slots[s] ^ (int) (k & 0xFFFF);
                ok = q >= 1 && q <= 999;
            }
            if (!ok) continue;
            if (firstAt < 0) {
                firstAt = o;
                firstKey = k;
            } else if (k != firstKey)
                same = false;
        }
        if (firstAt >= 0 && same) keyOff = firstAt;
    }
    if (keyOff == -2) return false;
    c->bagPockets = table;
    c->bagStride = stride;
    c->bagCount = count;
    // Past Emerald's five, a build's own pockets: under ITEMS until their kinds are known.
    static const uint8_t EMERALD[5] = { PD_POCKET_ITEMS, PD_POCKET_BALLS, PD_POCKET_TMHM, PD_POCKET_BERRIES, PD_POCKET_KEY };
    for (int i = 0; i < PD_BAG_POCKETS_MAX; i++) c->bagOrder[i] = i < 5 ? EMERALD[i] : PD_POCKET_ITEMS;
    c->encryptionKeyOff = keyOff;
    c->moneyOff = x->moneyOff;
    c->moneyUnknown = false;
    return true;
}

bool pd_xauto_settle(struct pd_config* c, const struct pd_xauto* x, pd_read_fn read, void* ctx) {
    uint32_t sb1 = 0, sb2 = 0;
    if (!read_u32(read, ctx, c->saveBlock1Ptr, &sb1) || !read_u32(read, ctx, c->saveBlock2Ptr, &sb2) || !ewram(sb1) || !ewram(sb2))
        return c->bagCount > 0;
    if (c->bagCount == 0) key_bag(c, x, read, ctx, sb1, sb2);
    // A battle: the layout whose second battler (the foe, one record on) is a Pokemon of this game.
    uint8_t battlers = 0, inBattle = 0;
    if (read(ctx, c->battlersCount, &battlers, 1) && read(ctx, c->gMain + c->inBattleOff, &inBattle, 1) && battlers >= 2 &&
        battlers <= 4 && (inBattle & 2)) {
        const struct pd_battle_layout* const* all = battle_layouts(x);
        for (int i = 0; i < 5; i++) {
            const struct pd_battle_layout* l = all[i];
            uint8_t b[256];
            if (l->size > (int) sizeof b || !read(ctx, c->battleMons + (uint32_t) l->size, b, (size_t) l->size)) continue;
            int species = u16(b + l->species) & (int) l->speciesMask, hp = u16(b + l->hp), maxHp = u16(b + l->maxHp);
            if (species >= 1 && species < x->speciesCount && b[l->level] >= 1 && b[l->level] <= 100 && maxHp >= 1 && maxHp <= 999 &&
                hp <= maxHp) {
                c->battleLayout = l;
                break;
            }
        }
    }
    return c->bagCount > 0;
}

struct pd_config* pd_xauto_setup(struct pd_game* g, struct pd_xauto* x) {
    if (g->cfg || g->blocked || !g->rom || !pd_xauto_describe(g->rom, g->romSize, x)) return NULL;
    uint32_t kept[1 + PD_ES_COUNT] = { 0 }; // the search's version, then what it found
    if (!pd_romart_facts_get(g, "sites", kept, 1 + PD_ES_COUNT) || kept[0] != pd_engine_sites_version()) {
        kept[0] = pd_engine_sites_version();
        pd_engine_sites_find(g->rom, g->romSize, kept + 1);
        pd_romart_facts_set(g, "sites", kept, 1 + PD_ES_COUNT);
    }
    struct pd_config* c = pd_xauto_config(x, kept + 1, g->rom);
    if (!c) return NULL;
    g->cfg = c;
    g->kind = PD_GAME_EMERALD;
    g->unsupported = NULL;
    g->guessed = true; // the ROM-side parts check themselves (icons)
    g->guide = PD_GUIDE_NONE;
    g->hackMaps = false;
    g->entry = NULL;
    return c;
}
