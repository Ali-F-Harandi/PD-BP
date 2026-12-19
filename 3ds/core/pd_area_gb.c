// AREA maps on the Game Boy games (the app's Gen1AreaMap / Gen2AreaMap): Red, Blue and Yellow (every language), Gold,
// Silver and Crystal. A cave or a building drawn whole from the cart with its other floors, a town or a route alone, a
// step 16 x 16 pixels like a GBA metatile. Read from the ROM itself, the colours the game's own palettes (Gen 1's
// SuperPalettes by SetPal_Overworld's rules, Gen 2's wBGPals1 as the game loaded them), so nothing is bundled. Behind
// pd_area_map.h's calls: pd_area_tables_for hands out a Game Boy row (gb), the rest dispatch on it. Keep in step with the
// Kotlin. A town or route is drawn with a screen of each map it joins round it, those a little darker (AreaMap.stitch).
#include "pd_area_map.h"

#include <stdio.h>
#include <stdlib.h>
#include <string.h>

#include "pd_game.h"
#include "pd_gb.h"
#include "pd_guide.h"
#include "pd_map.h"

enum { KIND_NONE, KIND_YELLOW, KIND_RED, KIND_CRYSTAL, KIND_GOLD };

#define G1_NUM_MAPS 0xF8
#define G1_FIRST_INDOOR 0x25
#define G1_NUM_CITY_MAPS 0x0B
#define G1_LAST_MAP 0xFF
#define G1_CEMETERY 0x0F
#define G1_CAVERN 0x11
#define G1_LORELEI 0xF5
#define G1_BRUNO 0xF6
#define G1_PAL_ROUTE 0x00
#define G1_PAL_GREYMON 0x19
#define G1_PAL_CAVE 0x23
#define G1_MAX_SIDE 96
#define G2_MAX_SIDE 64
#define MAX_WARPS 32
#define MAX_MAPS 64
#define ROOF 0x7F
#define BAND 5 // blocks of each joined map round a town or route (Gen1AreaMap / Gen2AreaMap's BAND_X / BAND_Y)

static struct {
    unsigned rom;
    const struct pd_game* g;
    int kind;
    bool ok;
    // Gen 1
    uint32_t headerPtrs, headerBanks, tilesets, ext, intl;
    int tilesetCount, entryBank;
    long palettes;
    // Gen 2
    uint32_t mapGroups;
    int groups, palBank;
} T;
static struct pd_area_tables gbRow = { .gb = true };
static uint8_t livePals[64];
static bool livePalsOk;

void pd_area_gb_palettes(const uint8_t* bg64) {
    livePalsOk = bg64 != NULL;
    if (bg64) memcpy(livePals, bg64, sizeof livePals);
}

static uint32_t off(int bank, int addr) { return addr < 0x4000 ? (uint32_t) addr : (uint32_t) bank * 0x4000u + (uint32_t) (addr - 0x4000); }
static int u8(uint32_t o) { return o < T.g->romSize ? T.g->rom[o] : 0; }
static int u16(uint32_t o) { return u8(o) | u8(o + 1) << 8; }
static bool fits(uint32_t o, uint32_t n) { return o + n <= T.g->romSize; }

static int kind_of(const struct pd_game* g) {
    const struct pd_gb_config* c = g && g->cfg ? g->cfg->gb : NULL;
    if (c == &pd_gb_yellow || c == &pd_gb_yellow_de || c == &pd_gb_yellow_fr || c == &pd_gb_yellow_it || c == &pd_gb_yellow_es)
        return KIND_YELLOW;
    if (c == &pd_gb_red || c == &pd_gb_blue) return KIND_RED;
    if (c == &pd_gb_crystal || c == &pd_gb_crystal_de) return KIND_CRYSTAL;
    if (c == &pd_gb_gold || c == &pd_gb_gold_de) return KIND_GOLD;
    return KIND_NONE;
}

// ---- Gen 1 ----

// The Tilesets table: the longest run of 12-byte records in bank 3 that read as tilesets.
static bool g1_tilesets(void) {
    uint32_t best = 0;
    int bestN = 0;
    const uint32_t start = 3 * 0x4000;
    for (uint32_t o = start; o < start + 0x4000;) {
        int n = 0;
        for (;; n++) {
            uint32_t r = o + 12u * (uint32_t) n;
            if (!fits(r, 12)) break;
            int b = u8(r);
            if (!(b >= 1 && b < 0x40 && u16(r + 1) >= 0x4000 && u16(r + 1) < 0x8000 && u16(r + 3) >= 0x4000 &&
                  u16(r + 3) < 0x8000 && u16(r + 5) < 0x8000 && u8(r + 11) <= 3)) break;
        }
        if (n > bestN) best = o, bestN = n;
        o += n > 0 ? 12u * (uint32_t) n : 1;
    }
    T.tilesets = best;
    T.tilesetCount = bestN;
    return bestN >= 20;
}

// LoadTownMapEntry's code (`cp FIRST_INDOOR_MAP; jr c; ld bc, 4; ld hl, InternalMapEntries; ... ld hl, ExternalMapEntries`).
static bool g1_entries(void) {
    const uint8_t* rom = T.g->rom;
    for (uint32_t o = 0; o + 22 < T.g->romSize; o++) {
        if (rom[o] != 0xFE || rom[o + 1] != 0x25 || rom[o + 2] != 0x38 || rom[o + 4] != 0x01 || rom[o + 5] != 0x04 ||
            rom[o + 6] != 0x00 || rom[o + 7] != 0x21 || rom[o + 19] != 0x21) continue;
        int bank = (int) (o / 0x4000), in = u16(o + 8), ex = u16(o + 20);
        if (bank > 0 && in >= 0x4000 && in < 0x8000 && ex >= 0x4000 && ex < 0x8000) {
            T.ext = off(bank, ex);
            T.intl = off(bank, in);
            T.entryBank = bank;
            return true;
        }
    }
    return false;
}

// SuperPalettes in the town map's bank: the longest run of 4-colour palettes that all start with the same white.
static void g1_palettes(void) {
    long best = -1;
    int bestN = 0;
    const uint32_t start = (uint32_t) T.entryBank * 0x4000u;
    for (uint32_t o = start; o < start + 0x4000 - 8;) {
        int white = u16(o), n = 0;
        bool light = (white & 31) >= 24 && (white >> 5 & 31) >= 24 && (white >> 10 & 31) >= 24;
        if (light)
            while (o + 8u * (uint32_t) n + 8 <= start + 0x4000 && u16(o + 8u * (uint32_t) n) == white) n++;
        if (n > bestN) best = (long) o, bestN = n;
        o += n > 1 ? 8u * (uint32_t) n : 1;
    }
    T.palettes = bestN > G1_PAL_CAVE ? best : -1;
}

// A map connection: the edge (0 north, 1 south, 2 west, 3 east), the map, its offset along that edge in blocks.
struct conn { int edge, group, num, offset; };

struct g1info {
    int id, tileset, width, height, cell, name, warpCount, connCount;
    uint32_t blocks;
    uint8_t warps[MAX_WARPS];
    struct conn conns[4];
};

static void g1_entry(int id, int* cell, int* name) {
    *cell = *name = -1;
    if (id < G1_FIRST_INDOOR) {
        uint32_t e = T.ext + 3u * (uint32_t) id;
        *cell = u8(e);
        *name = u16(e + 1);
        return;
    }
    for (uint32_t e = T.intl; fits(e, 4) && u8(e) != 0xFF; e += 4)
        if (id < u8(e)) {
            *cell = u8(e + 1);
            *name = u16(e + 2);
            return;
        }
}

static bool g1_info(int id, struct g1info* m) {
    if (id < 0 || id >= G1_NUM_MAPS) return false;
    int bank = u8(T.headerBanks + (uint32_t) id), ptr = u16(T.headerPtrs + 2u * (uint32_t) id);
    if (bank < 1 || bank >= 0x80 || ptr < 0x4000 || ptr >= 0x8000) return false;
    uint32_t h = off(bank, ptr);
    int ts = u8(h), height = u8(h + 1), width = u8(h + 2);
    if (ts >= T.tilesetCount || width < 1 || width > G1_MAX_SIDE || height < 1 || height > G1_MAX_SIDE) return false;
    uint32_t blocks = off(bank, u16(h + 3));
    if (!fits(blocks, (uint32_t) (width * height))) return false;
    // The connections, north, south, west, east as their flags (bits 3 to 0) say: 11 bytes each, the map at +0, the
    // game's y / x scroll at +7 / +8 (a north / south one's x and a west / east one's y are -2 x the offset).
    int flags = u8(h + 9) & 0x0F, conns = 0;
    struct conn cs[4];
    for (int e = 0; e < 4; e++)
        if (flags & (8 >> e)) {
            uint32_t c = h + 10 + 11u * (uint32_t) conns;
            int scroll = (int8_t) u8(c + (e < 2 ? 8 : 7));
            cs[conns++] = (struct conn) { e, 0, u8(c), -scroll / 2 };
        }
    uint32_t ev = off(bank, u16(h + 10 + 11u * (uint32_t) conns)) + 1;
    int n = u8(ev);
    *m = (struct g1info) { .id = id, .tileset = ts & 0x7F, .width = width, .height = height, .blocks = blocks, .connCount = conns };
    memcpy(m->conns, cs, sizeof cs);
    for (int i = 0; n <= MAX_WARPS && i < n; i++) {
        int to = u8(ev + 1 + 4u * (uint32_t) i + 3);
        if (to != G1_LAST_MAP) m->warps[m->warpCount++] = (uint8_t) to;
    }
    g1_entry(id, &m->cell, &m->name);
    return true;
}

// The floors' names by map id (pret's map constants, the same in every Gen 1 cart): 1 = 1F, -1 = B1F.
static int g1_floor(int id) {
    static const int16_t F[][2] = {
        { 0x34, 1 }, { 0x35, 2 },                                                    // Pewter Museum
        { 0x3B, 1 }, { 0x3C, -1 }, { 0x3D, -2 },                                     // Mt. Moon
        { 0x52, 1 }, { 0xE8, -1 },                                                   // Rock Tunnel
        { 0x5F, 1 }, { 0x60, 2 }, { 0x61, 3 }, { 0x62, -1 },                         // S.S. Anne
        { 0x6C, 1 }, { 0xC2, 2 }, { 0xC6, 3 },                                       // Victory Road
        { 0x80, 1 }, { 0x81, 2 }, { 0x82, 3 }, { 0x83, ROOF },                       // Celadon Mansion
        { 0x8E, 1 }, { 0x8F, 2 }, { 0x90, 3 }, { 0x91, 4 }, { 0x92, 5 }, { 0x93, 6 }, { 0x94, 7 }, // Pokemon Tower
        { 0xC0, 1 }, { 0x9F, -1 }, { 0xA0, -2 }, { 0xA1, -3 }, { 0xA2, -4 },         // Seafoam Islands
        { 0xA5, 1 }, { 0xD6, 2 }, { 0xD7, 3 }, { 0xD8, -1 },                         // Pokemon Mansion
        { 0xAF, 1 }, { 0xB0, 2 },                                                    // Copycat's house
        { 0xC7, -1 }, { 0xC8, -2 }, { 0xC9, -3 }, { 0xCA, -4 },                      // Rocket Hideout
        { 0xB5, 1 }, { 0xCF, 2 }, { 0xD0, 3 }, { 0xD1, 4 }, { 0xD2, 5 }, { 0xD3, 6 }, { 0xD4, 7 }, { 0xD5, 8 },
        { 0xE9, 9 }, { 0xEA, 10 }, { 0xEB, 11 },                                     // Silph Co.
        { 0xE4, 1 }, { 0xE2, 2 }, { 0xE3, -1 },                                      // Cerulean Cave
    };
    for (size_t i = 0; i < sizeof F / sizeof *F; i++)
        if (F[i][0] == id) return F[i][1];
    return 0;
}

// ---- Gen 2 ----

static bool g2_tilesets(int bank) {
    uint32_t best = 0;
    int bestN = 0;
    const uint32_t start = (uint32_t) bank * 0x4000u;
    for (uint32_t o = start; o < start + 0x4000;) {
        int n = 0;
        for (;; n++) {
            uint32_t r = o + 15u * (uint32_t) n;
            if (!fits(r, 15)) break;
            bool ok = true;
            for (int k = 0; k < 9 && ok; k += 3) {
                int b = u8(r + (uint32_t) k), p = u16(r + (uint32_t) k + 1);
                ok = b >= 1 && b < 0x80 && p >= 0x4000 && p < 0x8000;
            }
            if (!ok || u16(r + 11) != 0 || u16(r + 13) < 0x4000 || u16(r + 13) >= 0x8000) break;
        }
        if (n > bestN) best = o, bestN = n;
        o += n > 0 ? 15u * (uint32_t) n : 1;
    }
    T.tilesets = best;
    T.tilesetCount = bestN;
    return bestN >= 20;
}

struct g2info {
    int group, num, tileset, env, landmark, width, height, warpCount, connCount;
    uint32_t blocks;
    uint8_t warps[MAX_WARPS][2];
    struct conn conns[4];
};

static bool g2_header(int group, int num, uint32_t* out) {
    if (group < 1 || group > T.groups || num < 1) return false;
    uint32_t list = off(0x25, u16(T.mapGroups + 2u * (uint32_t) (group - 1))), end = 0;
    for (int k = 1; k <= T.groups; k++) {
        uint32_t o = off(0x25, u16(T.mapGroups + 2u * (uint32_t) (k - 1)));
        if (o > list && (!end || o < end)) end = o;
    }
    uint32_t h = list + 9u * (uint32_t) (num - 1);
    if (end && h + 9 > end) return false;
    *out = h;
    return fits(h, 9);
}

static bool g2_info(int group, int num, struct g2info* m) {
    uint32_t h;
    if (!g2_header(group, num, &h)) return false;
    int attrBank = u8(h), attrPtr = u16(h + 3), ts = u8(h + 1);
    if (attrBank < 1 || attrBank >= 0x80 || attrPtr < 0x4000 || attrPtr >= 0x8000 || ts >= T.tilesetCount) return false;
    uint32_t a = off(attrBank, attrPtr);
    int height = u8(a + 1), width = u8(a + 2);
    if (width < 1 || width > G2_MAX_SIDE || height < 1 || height > G2_MAX_SIDE) return false;
    uint32_t blocks = off(u8(a + 3), u16(a + 4));
    if (!fits(blocks, (uint32_t) (width * height))) return false;
    uint32_t ev = off(u8(a + 6), u16(a + 9)) + 2;
    int n = u8(ev);
    *m = (struct g2info) { .group = group, .num = num, .tileset = ts, .env = u8(h + 2), .landmark = u8(h + 5),
                           .width = width, .height = height, .blocks = blocks };
    for (int i = 0; n <= MAX_WARPS && i < n; i++) {
        m->warps[i][0] = (uint8_t) u8(ev + 1 + 5u * (uint32_t) i + 3);
        m->warps[i][1] = (uint8_t) u8(ev + 1 + 5u * (uint32_t) i + 4);
        m->warpCount++;
    }
    // The connections after the attributes' flags (+11: north, south, west, east as bits 3 to 0), 12 bytes each: the
    // map's group and number, the game's y / x scroll at +8 / +9 (pret's `connection` macro).
    int flags = u8(a + 11) & 0x0F;
    uint32_t c = a + 12;
    for (int e = 0; e < 4; e++)
        if (flags & (8 >> e)) {
            int scroll = (int8_t) u8(c + (e < 2 ? 9 : 8));
            m->conns[m->connCount++] = (struct conn) { e, u8(c), u8(c + 1), -scroll / 2 };
            c += 12;
        }
    return true;
}

// TOWN 1, ROUTE 2 (and 0) are outdoors; INDOOR 3, CAVE 4, 5, GATE 6, DUNGEON 7 inside.
static bool g2_outdoor(int env) { return env <= 2; }

// ---- a town's or route's neighbours ----

// A map joined to a town or route: its size and place in blocks from the middle map's corner (connectionPlace).
struct piece { int group, num, w, h, x, y; };

static bool map_size(int group, int num, int* w, int* h) {
    if (T.kind == KIND_YELLOW || T.kind == KIND_RED) {
        struct g1info m;
        if (group != 0 || !g1_info(num, &m)) return false;
        *w = m.width, *h = m.height;
    } else {
        struct g2info m;
        if (!g2_info(group, num, &m)) return false;
        *w = m.width, *h = m.height;
    }
    return true;
}

// The pieces joined to map (group, num) of [w] x [h] blocks; how many.
static int neighbours(const struct conn* cs, int count, int group, int num, int w, int h, struct piece out[4]) {
    int n = 0;
    for (int i = 0; i < count; i++) {
        int nw, nh;
        if ((cs[i].group == group && cs[i].num == num) || !map_size(cs[i].group, cs[i].num, &nw, &nh)) continue;
        int x, y;
        switch (cs[i].edge) {
        case 0: x = cs[i].offset, y = -nh; break;
        case 1: x = cs[i].offset, y = h; break;
        case 2: x = -nw, y = cs[i].offset; break;
        default: x = w, y = cs[i].offset; break;
        }
        out[n++] = (struct piece) { cs[i].group, cs[i].num, nw, nh, x, y };
    }
    return n;
}

// The stitched picture's corner (blocks, from the middle map's) and size: the middle map and of each neighbour the part
// within BAND blocks of it (AreaMap.stitchBounds).
static void stitch_bounds(int w, int h, const struct piece* p, int n, int* l, int* t, int* bw, int* bh) {
    int left = 0, top = 0, right = w, bottom = h;
    for (int i = 0; i < n; i++) {
        int pl = p[i].x > -BAND ? p[i].x : -BAND, pt = p[i].y > -BAND ? p[i].y : -BAND;
        int pr = p[i].x + p[i].w < w + BAND ? p[i].x + p[i].w : w + BAND;
        int pb = p[i].y + p[i].h < h + BAND ? p[i].y + p[i].h : h + BAND;
        if (pl >= pr || pt >= pb) continue;
        if (pl < left) left = pl;
        if (pt < top) top = pt;
        if (pr > right) right = pr;
        if (pb > bottom) bottom = pb;
    }
    *l = left, *t = top, *bw = right - left, *bh = bottom - top;
}

// A town's or route's connections (none for a map indoors).
static int outdoor_conns(int group, int num, struct conn cs[4], int* w, int* h) {
    if (T.kind == KIND_YELLOW || T.kind == KIND_RED) {
        struct g1info m;
        if (group != 0 || num >= G1_FIRST_INDOOR || !g1_info(num, &m)) return -1;
        memcpy(cs, m.conns, sizeof m.conns);
        *w = m.width, *h = m.height;
        return m.connCount;
    }
    struct g2info m;
    if (!g2_info(group, num, &m) || !g2_outdoor(m.env)) return -1;
    memcpy(cs, m.conns, sizeof m.conns);
    *w = m.width, *h = m.height;
    return m.connCount;
}

// ---- the row ----

const struct pd_area_tables* pd_area_gb_tables(const struct pd_game* g) {
    if (!g || !g->rom || !g->romSize) return NULL;
    unsigned rom = pd_rom_id(g);
    int kind = kind_of(g);
    if (T.g == g && T.rom == rom && T.kind == kind) return T.ok ? &gbRow : NULL;
    memset(&T, 0, sizeof T);
    T.g = g;
    T.rom = rom;
    T.kind = kind;
    if (kind == KIND_YELLOW || kind == KIND_RED) {
        // pk_wide_gb.c's GB_ROMS rows: Yellow 0x3F:41F2 / 0x3F:43E4, Red / Blue 0x01AE / 0x03:423D.
        T.headerPtrs = kind == KIND_YELLOW ? off(0x3F, 0x41F2) : 0x01AE;
        T.headerBanks = kind == KIND_YELLOW ? off(0x3F, 0x43E4) : off(0x03, 0x423D);
        if (!g1_tilesets() || !g1_entries()) return NULL;
        g1_palettes();
        // Pallet Town: the overworld tileset, 10 x 9 blocks, in every Gen 1 cart.
        struct g1info p;
        T.ok = g1_info(0, &p) && p.tileset == 0 && p.width == 10 && p.height == 9;
    } else if (kind == KIND_CRYSTAL || kind == KIND_GOLD) {
        T.mapGroups = kind == KIND_CRYSTAL ? off(0x25, 0x4000) : off(0x25, 0x40ED);
        T.palBank = kind == KIND_CRYSTAL ? 0x13 : 0x02;
        T.groups = (u16(T.mapGroups) - (int) (0x4000 + T.mapGroups % 0x4000)) / 2;
        T.ok = T.groups >= 10 && T.groups <= 40 && g2_tilesets(kind == KIND_CRYSTAL ? 0x13 : 0x05);
    }
    return T.ok ? &gbRow : NULL;
}

// ---- areas ----

struct found { int group, num, width, height, floorNum; };

static int floor_order(int n) { return n == ROOF ? 1 << 20 : n; }
static int cmp_found(const void* a, const void* b) {
    const struct found* x = a;
    const struct found* y = b;
    if (x->floorNum && y->floorNum && floor_order(x->floorNum) != floor_order(y->floorNum))
        return floor_order(x->floorNum) - floor_order(y->floorNum);
    if (x->group != y->group) return x->group - y->group;
    return x->num - y->num;
}

// AreaMap.floors: numbered floors lowest first (1F, 1F-2 for a second map of it), then the unnumbered maps by id,
// numbered 1, 2, 3; with numbered floors only the unnumbered room the player is in.
static void label(struct pd_area* out, struct found* f, int n, int group, int num) {
    struct found list[MAX_MAPS];
    int nl = 0;
    for (int i = 0; i < n; i++)
        if (f[i].floorNum) list[nl++] = f[i];
    const int numbered = nl;
    qsort(list, (size_t) nl, sizeof *list, cmp_found);
    for (int i = 0; i < n; i++)
        if (!f[i].floorNum && (!numbered || (f[i].group == group && f[i].num == num))) list[nl++] = f[i];
    qsort(list + numbered, (size_t) (nl - numbered), sizeof *list, cmp_found);
    int plain = 0;
    for (int i = 0; i < nl && out->count < PD_AREA_MAX_FLOORS; i++) {
        struct pd_area_floor* fl = &out->floors[out->count++];
        *fl = (struct pd_area_floor) { list[i].group, list[i].num, list[i].width, list[i].height, list[i].floorNum, "", 0, 0 };
        if (list[i].floorNum) {
            char base[16];
            int v = list[i].floorNum;
            if (v == ROOF) snprintf(base, sizeof base, "RF");
            else if (v < 0) snprintf(base, sizeof base, "B%dF", -v);
            else snprintf(base, sizeof base, "%dF", v);
            int same = 0;
            for (int k = 0; k < i; k++) same += list[k].floorNum == v;
            if (same) snprintf(fl->label, sizeof fl->label, "%s-%d", base, same + 1);
            else snprintf(fl->label, sizeof fl->label, "%s", base);
        } else {
            snprintf(fl->label, sizeof fl->label, "%d", ++plain);
        }
    }
}

// A town or route's one floor: the map with a screen of each map it joins round it, the map's corner at the origin.
static void outdoor_floor(int group, int num, struct pd_area_floor* f) {
    struct conn cs[4];
    struct piece ps[4];
    int w = 0, h = 0, l, t, bw, bh;
    int nc = outdoor_conns(group, num, cs, &w, &h);
    int n = nc > 0 ? neighbours(cs, nc, group, num, w, h, ps) : 0;
    stitch_bounds(w, h, ps, n, &l, &t, &bw, &bh);
    *f = (struct pd_area_floor) { group, num, bw * 2, bh * 2, 0, "", -l * 2, -t * 2 };
}

bool pd_area_gb_find(const struct pd_game* g, int group, int num, struct pd_area* out) {
    memset(out, 0, sizeof *out);
    if (!pd_area_gb_tables(g)) return false;
    out->group = group;
    out->num = num;
    out->screenW = 10; // the Game Boy's screen in steps
    out->screenH = 9;
    struct found f[MAX_MAPS];
    int n = 0;
    if (T.kind == KIND_YELLOW || T.kind == KIND_RED) {
        // Celadon Mart and its elevator: a shop (shops keep the region map, as in every game).
        static const uint8_t STORE[] = { 0x7A, 0x7B, 0x7C, 0x7D, 0x7E, 0x7F, 0x88 };
        if (group != 0 || memchr(STORE, num, sizeof STORE)) return false;
        struct g1info start;
        if (!g1_info(num, &start)) return false;
        out->mapsec = pd_gb_gen1_area[num & 0xFF];
        if (num < G1_FIRST_INDOOR) {
            out->outdoor = true;
            out->count = 1;
            outdoor_floor(0, num, &out->floors[0]);
            return true;
        }
        // The indoor maps joined by warps (both ways: a ladder's other end may lead "outside") that share its town map
        // name or its tileset.
        static struct g1info all[G1_NUM_MAPS];
        static bool have[G1_NUM_MAPS];
        static unsigned allRom;
        if (allRom != T.rom) {
            allRom = T.rom;
            for (int id = 0; id < G1_NUM_MAPS; id++) have[id] = id >= G1_FIRST_INDOOR && g1_info(id, &all[id]);
        }
        int queue[MAX_MAPS * 4], qh = 0, qt = 0;
        bool seen[G1_NUM_MAPS] = { false };
        queue[qt++] = num;
        while (qh < qt && n < MAX_MAPS) {
            int id = queue[qh++];
            if (seen[id] || !have[id]) continue;
            seen[id] = true;
            const struct g1info* m = &all[id];
            f[n++] = (struct found) { 0, id, m->width * 2, m->height * 2, g1_floor(id) };
            for (int o = G1_FIRST_INDOOR; o < G1_NUM_MAPS && qt < MAX_MAPS * 4; o++) {
                if (!have[o] || o == id || seen[o] || !(all[o].name == m->name || all[o].tileset == m->tileset)) continue;
                bool linked = memchr(m->warps, o, (size_t) m->warpCount) || memchr(all[o].warps, id, (size_t) all[o].warpCount);
                if (linked) queue[qt++] = o;
            }
        }
    } else {
        struct g2info start;
        if (!g2_info(group, num, &start)) return false;
        out->mapsec = start.landmark;
        if (g2_outdoor(start.env)) {
            out->outdoor = true;
            out->count = 1;
            outdoor_floor(group, num, &out->floors[0]);
            return true;
        }
        int queue[MAX_MAPS * 8][2], qh = 0, qt = 0;
        queue[qt][0] = group;
        queue[qt++][1] = num;
        while (qh < qt && n < MAX_MAPS) {
            int qg = queue[qh][0], qn = queue[qh][1];
            qh++;
            bool dup = false;
            for (int i = 0; i < n && !dup; i++) dup = f[i].group == qg && f[i].num == qn;
            struct g2info m;
            if (dup || !g2_info(qg, qn, &m) || g2_outdoor(m.env) || m.landmark != start.landmark) continue;
            f[n++] = (struct found) { qg, qn, m.width * 2, m.height * 2, 0 };
            for (int w = 0; w < m.warpCount && qt < MAX_MAPS * 8; w++) {
                queue[qt][0] = m.warps[w][0];
                queue[qt++][1] = m.warps[w][1];
            }
        }
    }
    label(out, f, n, group, num);
    return out->count > 0;
}

// ---- pictures ----

static uint32_t bgr555(int c) {
    int r = c & 31, gg = c >> 5 & 31, b = c >> 10 & 31;
    return (uint32_t) ((r << 3 | r >> 2) << 16 | (gg << 3 | gg >> 2) << 8 | (b << 3 | b >> 2));
}

static void put_tile(uint32_t* px, int w, int x0, int y0, const uint8_t* tile, const uint32_t* colors) {
    for (int y = 0; y < 8; y++)
        for (int x = 0; x < 8; x++) {
            int c = (tile[2 * y] >> (7 - x) & 1) | (tile[2 * y + 1] >> (7 - x) & 1) << 1;
            px[(y0 + y) * w + x0 + x] = colors[c];
        }
}

// SetPal_Overworld's palette: a cave PAL_CAVE, Pokemon Tower PAL_GREYMON, Lorelei's room PAL_ROUTE, else the town it's in.
static void g1_colors(const struct g1info* m, uint32_t* out) {
    static const uint32_t GREY[4] = { 0xF8F8F8, 0xA8A8A8, 0x585858, 0x101010 };
    if (T.palettes < 0) {
        memcpy(out, GREY, sizeof GREY);
        return;
    }
    int id;
    if (m->tileset == G1_CEMETERY) id = G1_PAL_GREYMON;
    else if (m->tileset == G1_CAVERN || (m->id >= 0xE2 && m->id <= 0xE4) || m->id == G1_BRUNO) id = G1_PAL_CAVE;
    else if (m->id == G1_LORELEI) id = G1_PAL_ROUTE;
    else {
        int town = -1;
        for (int i = 0; i < G1_FIRST_INDOOR && town < 0; i++) {
            int cell, name;
            g1_entry(i, &cell, &name);
            if (name == m->name) town = i < G1_NUM_CITY_MAPS ? i : -2;
        }
        for (int i = 0; i < G1_NUM_CITY_MAPS && town == -1; i++) {
            int cell, name;
            g1_entry(i, &cell, &name);
            if (cell == m->cell) town = i;
        }
        id = town >= 0 ? town + 1 : G1_PAL_ROUTE;
    }
    for (int i = 0; i < 4; i++) out[i] = bgr555(u16((uint32_t) T.palettes + 8u * (uint32_t) id + 2u * (uint32_t) i));
}

// What drawing a map needs: its blocks, its tileset's tiles and metatiles, its colours (Gen 2: the palette map too).
struct drawn {
    int width, height;
    uint32_t blocks, meta, palMap;
    const uint8_t* gfx;
    size_t gfxSize;
    uint8_t* lz;
    uint32_t colors[32];
};

// Map (group, num) ready to draw, its colours [colors] when given (a neighbour takes the middle map's: the game colours
// the screen by the map the player is on), else its own.
static bool load(const struct pd_game* g, int group, int num, const uint32_t* colors, struct drawn* d) {
    memset(d, 0, sizeof *d);
    if (T.kind == KIND_YELLOW || T.kind == KIND_RED) {
        struct g1info m;
        if (group != 0 || !g1_info(num, &m)) return false;
        d->width = m.width;
        d->height = m.height;
        d->blocks = m.blocks;
        uint32_t ts = T.tilesets + 12u * (uint32_t) m.tileset;
        int bank = u8(ts);
        d->meta = off(bank, u16(ts + 1));
        uint32_t at = off(bank, u16(ts + 3));
        if (at >= g->romSize) return false;
        d->gfx = g->rom + at;
        d->gfxSize = g->romSize - at;
        if (colors) memcpy(d->colors, colors, sizeof d->colors);
        else g1_colors(&m, d->colors);
        return true;
    }
    struct g2info m;
    if (!g2_info(group, num, &m)) return false;
    d->width = m.width;
    d->height = m.height;
    d->blocks = m.blocks;
    uint32_t ts = T.tilesets + 15u * (uint32_t) m.tileset;
    d->lz = malloc(0x2000);
    if (!d->lz) return false;
    int n = pd_gb_lz(g->rom, g->romSize, off(u8(ts), u16(ts + 1)), d->lz, 0x2000, false);
    if (n <= 0) {
        free(d->lz);
        d->lz = NULL;
        return false;
    }
    d->gfx = d->lz;
    d->gfxSize = (size_t) n;
    d->meta = off(u8(ts + 3), u16(ts + 4));
    d->palMap = off(T.palBank, u16(ts + 13));
    if (colors) {
        memcpy(d->colors, colors, sizeof d->colors);
        return true;
    }
    // wBGPals1's 8 palettes of 4 colours as the game loaded them; grey shades if none.
    bool any = false;
    for (int i = 0; livePalsOk && i < 64; i++) any |= livePals[i] != 0;
    for (int i = 0; i < 32; i++) {
        static const uint32_t GREY[4] = { 0xF8F8F8, 0xA8A8A8, 0x585858, 0x101010 };
        d->colors[i] = any ? bgr555(livePals[2 * i] | livePals[2 * i + 1] << 8) : GREY[i % 4];
    }
    return true;
}

// The map's block (bx, by) at block (cx, cy) of a picture [w] x [h] blocks; [dim]: 60% as bright (a neighbour).
static void draw_block(uint32_t* px, int w, const struct drawn* d, int bx, int by, int cx, int cy, bool dim) {
    const bool gen1 = T.kind == KIND_YELLOW || T.kind == KIND_RED;
    const int W = w * 32;
    uint32_t colors[32];
    for (int i = 0; i < 32; i++) {
        uint32_t c = d->colors[i];
        colors[i] = dim ? (((c >> 16 & 0xFF) * 3 / 5) << 16 | ((c >> 8 & 0xFF) * 3 / 5) << 8 | (c & 0xFF) * 3 / 5) : c;
    }
    for (int y = 0; y < 32; y++)
        for (int x = 0; x < 32; x++) px[(cy * 32 + y) * W + cx * 32 + x] = colors[0];
    int b = u8(d->blocks + (uint32_t) (by * d->width + bx));
    if (!gen1) b &= 0x7F; // the games double a block id into 8 bits: one over 127 wraps
    for (int ty = 0; ty < 4; ty++)
        for (int tx = 0; tx < 4; tx++) {
            int tile = u8(d->meta + (uint32_t) b * 16 + (uint32_t) (ty * 4 + tx));
            int t = tile;
            const uint32_t* pal = colors;
            if (gen1) {
                if (tile >= 0x60) continue; // the font: left as the backdrop
            } else {
                if (tile >= 0x60 && tile < 0x80) continue;
                t = tile < 0x60 ? tile : 0x60 + (tile & 0x7F);
                int pb = u8(d->palMap + (uint32_t) (tile >> 1));
                pal = colors + 4 * (((tile & 1) ? pb >> 4 : pb) & 7);
            }
            if ((size_t) t * 16 + 16 > d->gfxSize) continue;
            put_tile(px, W, cx * 32 + tx * 8, cy * 32 + ty * 8, d->gfx + t * 16, pal);
        }
}

// Map (group, num) drawn whole, a step 16 x 16 pixels (a block 32 x 32); a town or route with a screen of each map it
// joins round it, a little darker, the rest see-through (PD_MAP_CLEAR).
uint32_t* pd_area_gb_render(const struct pd_game* g, int group, int num, int* outW, int* outH) {
    if (!pd_area_gb_tables(g)) return NULL;
    struct drawn mid;
    if (!load(g, group, num, NULL, &mid)) return NULL;
    struct conn cs[4];
    struct piece ps[4];
    int w = 0, h = 0, l = 0, t = 0, bw = mid.width, bh = mid.height, n = 0;
    int nc = outdoor_conns(group, num, cs, &w, &h);
    if (nc > 0) {
        n = neighbours(cs, nc, group, num, w, h, ps);
        stitch_bounds(w, h, ps, n, &l, &t, &bw, &bh);
    }
    const size_t W = (size_t) bw * 32, H = (size_t) bh * 32;
    uint32_t* px = malloc(W * H * sizeof *px);
    if (!px) return free(mid.lz), NULL;
    for (size_t i = 0; i < W * H; i++) px[i] = PD_MAP_CLEAR;
    for (int i = 0; i < n; i++) {
        struct drawn d;
        if (!load(g, ps[i].group, ps[i].num, mid.colors, &d)) continue;
        for (int by = 0; by < d.height; by++)
            for (int bx = 0; bx < d.width; bx++) {
                int cx = ps[i].x + bx - l, cy = ps[i].y + by - t;
                if (cx >= 0 && cy >= 0 && cx < bw && cy < bh) draw_block(px, bw, &d, bx, by, cx, cy, true);
            }
        free(d.lz);
    }
    for (int by = 0; by < mid.height; by++)
        for (int bx = 0; bx < mid.width; bx++) draw_block(px, bw, &mid, bx, by, bx - l, by - t, false);
    free(mid.lz);
    *outW = (int) W;
    *outH = (int) H;
    return px;
}
