// AREA maps: the app's AreaMap.kt / AreaMarkers.kt in C (pd_area_map.h). Every Gen 3 game keeps a map the same way:
// gMapGroups -> MapHeader (+0 layout, +4 events, +0x14 section, +0x17 type), MapLayout (+0 width, +4 height, +0xC grid of
// u16 metatile ids, +0x10 / +0x14 primary / secondary tileset), Tileset (+0 compressed, +4 tiles, +8 palettes, +0xC
// metatiles), MapEvents (+1 warp count, +8 warps of {s16 x, s16 y, u8 elevation, u8 warpId, u8 mapNum, u8 mapGroup}).
#include "pd_area_map.h"
#include "pd_area_ds.h"

#include <stdio.h>
#include <stdlib.h>
#include <string.h>

#include "pd_game.h"
#include "pd_map.h"
#include "pd_romart.h"
#include "pd_smol.h"
#include "pd_snapshot.h"

#define MAX_SIDE 512
#define MAX_WARPS 64
#define MAX_OBJECTS 64
#define MAX_BG_EVENTS 64
#define MAX_MAPS 64
#define DYNAMIC 0x7F
#define ROOF 127
#define TILES_TOTAL 1024
#define METATILES_TOTAL 1024

bool pd_area_gb_find(const struct pd_game* g, int group, int num, struct pd_area* out);
uint32_t* pd_area_gb_render(const struct pd_game* g, int group, int num, int* w, int* h);

static bool in_rom(uint32_t a) { return a >= 0x08000000u && a < 0x0A000000u; }
static uint32_t le32(const uint8_t* b) { return b[0] | (uint32_t) b[1] << 8 | (uint32_t) b[2] << 16 | (uint32_t) b[3] << 24; }
static int le16(const uint8_t* b) { return b[0] | b[1] << 8; }
static bool rd(const struct pd_game* g, uint32_t a, void* out, size_t n) { return in_rom(a) && pd_rom_read(g, a, out, n); }
static uint32_t rd32(const struct pd_game* g, uint32_t a) {
    uint8_t b[4];
    return rd(g, a, b, 4) ? le32(b) : 0;
}

struct info {
    int group, num;
    uint32_t header, layout;
    int width, height, mapsec, type, floorNum;
    int warpCount;
    uint8_t warps[MAX_WARPS][2]; // group, num
};

static uint32_t header_of(const struct pd_game* g, const struct pd_area_tables* t, int group, int num) {
    if (group < 0 || group >= t->groupCount || num < 0 || num >= t->groupSizes[group]) return 0;
    uint32_t list = rd32(g, t->mapGroups + 4u * (uint32_t) group) ^ t->mapGroupsXor;
    if (!in_rom(list)) return 0;
    uint32_t h = rd32(g, list + 4u * (uint32_t) num);
    return in_rom(h) ? h : 0;
}

static bool info(const struct pd_game* g, const struct pd_area_tables* t, int group, int num, struct info* m) {
    uint32_t h = header_of(g, t, group, num);
    uint8_t hb[0x1C], lb[0x18];
    if (!h || !rd(g, h, hb, sizeof hb)) return false;
    uint32_t layout = le32(hb);
    if (!rd(g, layout, lb, sizeof lb)) return false;
    uint32_t w = le32(lb), hh = le32(lb + 4);
    if (w < 1 || w > MAX_SIDE || hh < 1 || hh > MAX_SIDE || !in_rom(le32(lb + 0xC)) || !in_rom(le32(lb + 0x10)) ||
        !in_rom(le32(lb + 0x14)))
        return false;
    memset(m, 0, sizeof *m);
    m->group = group;
    m->num = num;
    m->header = h;
    m->layout = layout;
    m->width = (int) w;
    m->height = (int) hh;
    uint32_t events = le32(hb + 4);
    uint8_t eb[0x14];
    if (rd(g, events, eb, sizeof eb)) {
        int n = eb[1];
        uint32_t list = le32(eb + 8);
        uint8_t wb[8 * MAX_WARPS];
        if (n >= 1 && n <= MAX_WARPS && rd(g, list, wb, 8u * (size_t) n)) {
            for (int i = 0; i < n; i++) {
                if (wb[8 * i + 7] == DYNAMIC) continue;
                m->warps[m->warpCount][0] = wb[8 * i + 7];
                m->warps[m->warpCount][1] = wb[8 * i + 6];
                m->warpCount++;
            }
        }
    }
    m->floorNum = t->floorNumOff >= 0 && t->floorNumOff < 0x1C ? (int8_t) hb[t->floorNumOff] : 0;
    // SoulGold's map section is a u16, which moves the map type a byte on.
    m->mapsec = t->mapSecWide ? le16(hb + 0x14) : hb[0x14];
    m->type = hb[t->mapSecWide ? 0x18 : 0x17];
    return true;
}

// Town, city, route, underwater, ocean route, and none (0: some expansion hacks' towns).
static bool outdoor_type(int type) { return type <= 3 || type == 5 || type == 6; }

const struct pd_area_tables* pd_area_tables_for(const struct pd_game* g, uint32_t crc) {
    static const struct pd_game* checkedGame;
    static unsigned checkedRom;
    static uint32_t checkedCrc;
    static const struct pd_area_tables* ok;
    if (!g || !g->rom) return NULL;
    if (g->kind == PD_GAME_GB) return pd_area_gb_tables(g);
    unsigned id = pd_rom_id(g);
    if (checkedGame == g && checkedRom == id && checkedCrc == crc) return ok;
    checkedGame = g;
    checkedRom = id;
    checkedCrc = crc;
    ok = NULL;
    const struct pd_area_tables* t = NULL;
    for (int i = 0; i < pd_area_tables_count; i++)
        if (pd_area_tables[i].crc == crc) t = &pd_area_tables[i];
    if (!t) return NULL;
    // Two in three of the groups start with a map that reads (among each one's first four: Amethyst's groups often
    // start with deleted maps): a wrong row gives no AREA map rather than garbage.
    int groups = 0, good = 0;
    for (int gi = 0; gi < t->groupCount; gi++) {
        if (!t->groupSizes[gi]) continue;
        groups++;
        struct info m;
        for (int n = 0; n < 4 && n < t->groupSizes[gi]; n++)
            if (info(g, t, gi, n, &m)) {
                good++;
                break;
            }
    }
    if (groups && good * 3 >= groups * 2) ok = t;
    return ok;
}

static int floor_order(int n) { return n == ROOF ? 1 << 20 : n; }
static void floor_label(int n, char* out, size_t size) {
    if (n == ROOF) snprintf(out, size, "RF");
    else if (n < 0) snprintf(out, size, "B%dF", -n);
    else snprintf(out, size, "%dF", n);
}

static int cmp_floor(const void* a, const void* b) {
    const struct info* x = *(const struct info* const*) a;
    const struct info* y = *(const struct info* const*) b;
    if (x->floorNum && y->floorNum && floor_order(x->floorNum) != floor_order(y->floorNum))
        return floor_order(x->floorNum) - floor_order(y->floorNum);
    if (x->group != y->group) return x->group - y->group;
    return x->num - y->num;
}

bool pd_area_find(const struct pd_game* g, const struct pd_area_tables* t, int group, int num, struct pd_area* out) {
    static struct info found[MAX_MAPS]; // a few KB each: kept off the stack
    struct info start;
    if (t && t->gb) return pd_area_gb_find(g, group, num, out);
    if (t && t->ds) return pd_area_ds_find(t->ds, num, out);
    memset(out, 0, sizeof *out);
    if (!t || !info(g, t, group, num, &start)) return false;
    out->group = group;
    out->num = num;
    out->mapsec = start.mapsec;
    if (outdoor_type(start.type)) {
        out->outdoor = true;
        out->count = 1;
        out->floors[0] = (struct pd_area_floor) { group, num, start.width, start.height, 0, "", 0, 0 };
        return true;
    }
    int nFound = 0;
    int queue[MAX_MAPS * 8][2], qh = 0, qt = 0;
    queue[qt][0] = group;
    queue[qt++][1] = num;
    for (int pass = 0; pass < 2; pass++) {
        while (qh < qt && nFound < MAX_MAPS) {
            int qg = queue[qh][0], qn = queue[qh][1];
            qh++;
            bool seen = false;
            for (int i = 0; i < nFound; i++) seen |= found[i].group == qg && found[i].num == qn;
            if (seen) continue;
            struct info m;
            if (qg == group && qn == num) m = start;
            else if (!info(g, t, qg, qn, &m)) continue;
            if (outdoor_type(m.type) || m.mapsec != start.mapsec) continue;
            found[nFound++] = m;
            for (int w = 0; w < m.warpCount && qt < MAX_MAPS * 8; w++) {
                queue[qt][0] = m.warps[w][0];
                queue[qt++][1] = m.warps[w][1];
            }
        }
        // An elevator's doors are dynamic warps: nothing leads out of it, so its floors are the maps of its group
        // whose warps lead in.
        if (pass == 0 && nFound == 1) {
            for (int n = 0; n < t->groupSizes[group] && qt < MAX_MAPS * 8; n++) {
                struct info m;
                if (n == num || !info(g, t, group, n, &m)) continue;
                for (int w = 0; w < m.warpCount; w++)
                    if (m.warps[w][0] == group && m.warps[w][1] == num) {
                        queue[qt][0] = group;
                        queue[qt++][1] = n;
                        break;
                    }
            }
        } else break;
    }
    // The chips: numbered floors lowest first (1F, 1F-2 for a second map of it), then the unnumbered maps by id,
    // numbered 1, 2, 3; in an area with numbered floors only the unnumbered room the player is in.
    const struct info* list[MAX_MAPS];
    int nl = 0, numbered = 0;
    for (int i = 0; i < nFound; i++)
        if (found[i].floorNum) list[nl++] = &found[i];
    numbered = nl;
    qsort(list, (size_t) nl, sizeof list[0], cmp_floor);
    for (int i = 0; i < nFound; i++)
        if (!found[i].floorNum && (!numbered || (found[i].group == group && found[i].num == num))) list[nl++] = &found[i];
    qsort(list + numbered, (size_t) (nl - numbered), sizeof list[0], cmp_floor);
    int plain = 0;
    for (int i = 0; i < nl && out->count < PD_AREA_MAX_FLOORS; i++) {
        const struct info* m = list[i];
        struct pd_area_floor* f = &out->floors[out->count++];
        *f = (struct pd_area_floor) { m->group, m->num, m->width, m->height, m->floorNum, "", 0, 0 };
        if (m->floorNum) {
            char base[16];
            floor_label(m->floorNum, base, sizeof base);
            int same = 0;
            for (int k = 0; k < i; k++) same += list[k]->floorNum == m->floorNum;
            if (same) snprintf(f->label, sizeof f->label, "%s-%d", base, same + 1);
            else snprintf(f->label, sizeof f->label, "%s", base);
        } else {
            snprintf(f->label, sizeof f->label, "%d", ++plain);
        }
    }
    return true;
}

bool pd_area_place_map(const struct pd_game* g, const struct pd_area_tables* t, int mapsec, int* group, int* num) {
    if (t && t->ds) {
        *group = 0;
        return pd_area_ds_place_map(t->ds, mapsec, num);
    }
    // Per ROM: each section's outdoor map, its first map, and the map a warp from outdoors leads into.
    enum { SECS = 1024 };
    static const struct pd_area_tables* forT;
    static unsigned forRom;
    static int16_t outdoor[SECS][2], first[SECS][2], entered[SECS][2];
    if (!t || t->gb || mapsec < 0 || mapsec >= SECS) return false; // a Game Boy place: not yet
    unsigned rom = pd_rom_id(g);
    if (forT != t || forRom != rom) {
        forT = t;
        forRom = rom;
        memset(outdoor, 0xFF, sizeof outdoor);
        memset(first, 0xFF, sizeof first);
        memset(entered, 0xFF, sizeof entered);
        static uint16_t secOf[256][256]; // every map's section (0xFFFF = none), for the warps' targets
        memset(secOf, 0xFF, sizeof secOf);
        for (int gi = 0; gi < t->groupCount && gi < 256; gi++)
            for (int n = 0; n < t->groupSizes[gi] && n < 256; n++) {
                struct info m;
                if (!info(g, t, gi, n, &m) || m.mapsec >= SECS) continue;
                secOf[gi][n] = (uint16_t) m.mapsec;
                if (first[m.mapsec][0] < 0) first[m.mapsec][0] = (int16_t) gi, first[m.mapsec][1] = (int16_t) n;
                if (outdoor_type(m.type) && outdoor[m.mapsec][0] < 0)
                    outdoor[m.mapsec][0] = (int16_t) gi, outdoor[m.mapsec][1] = (int16_t) n;
            }
        for (int gi = 0; gi < t->groupCount && gi < 256; gi++)
            for (int n = 0; n < t->groupSizes[gi] && n < 256; n++) {
                struct info m;
                if (secOf[gi][n] == 0xFFFF || !info(g, t, gi, n, &m) || !outdoor_type(m.type)) continue;
                for (int w = 0; w < m.warpCount; w++) {
                    int wg = m.warps[w][0], wn = m.warps[w][1];
                    uint16_t sec = secOf[wg][wn];
                    if (sec != 0xFFFF && sec != m.mapsec && entered[sec][0] < 0)
                        entered[sec][0] = (int16_t) wg, entered[sec][1] = (int16_t) wn;
                }
            }
    }
    const int16_t* pick = outdoor[mapsec][0] >= 0 ? outdoor[mapsec] : entered[mapsec][0] >= 0 ? entered[mapsec] : first[mapsec];
    if (pick[0] < 0) return false;
    *group = pick[0];
    *num = pick[1];
    return true;
}

int pd_area_index(const struct pd_area* a, int group, int num) {
    for (int i = 0; a && i < a->count; i++)
        if (a->floors[i].group == group && a->floors[i].num == num) return i;
    return -1;
}

static size_t budget;
void pd_area_set_budget(size_t bytes) { budget = bytes; }
size_t pd_area_budget(void) { return budget; }

int pd_area_tile(const struct pd_area_tables* t) { return t && t->ds ? PD_AREA_DS_TILE : 16; }

bool pd_area_worth(const struct pd_area* a) {
    for (int i = 0; a && budget && i < a->count; i++)
        if ((size_t) a->floors[i].width * (size_t) a->floors[i].height * 1024 > budget) return false;
    return a && (a->outdoor || a->count > 0);
}

bool pd_area_opens_on(const struct pd_area* a, int group, int num) {
    int i = pd_area_index(a, group, num);
    if (!a || a->outdoor || i < 0) return false;
    const int sw = a->screenW ? a->screenW : PD_AREA_SCREEN_W, sh = a->screenH ? a->screenH : PD_AREA_SCREEN_H;
    return a->floors[i].width > sw || a->floors[i].height > sh;
}

// A tileset's tiles (4bpp), palettes (16 x 32 bytes) and metatiles, malloc'd.
struct tileset { uint8_t *tiles, *metas; size_t tileBytes, metaBytes; uint8_t pals[16 * 32]; };

static void tileset_free(struct tileset* s) {
    free(s->tiles);
    free(s->metas);
    memset(s, 0, sizeof *s);
}

static bool tileset(const struct pd_game* g, const struct pd_area_tables* t, const struct pd_area_numbers* n,
                    uint32_t addr, bool primary, struct tileset* s) {
    memset(s, 0, sizeof *s);
    uint8_t b[0x10];
    if (!rd(g, addr, b, sizeof b)) return false;
    uint32_t tilesAt = le32(b + 4), palsAt = le32(b + 8), metasAt = le32(b + 0xC);
    if (!in_rom(tilesAt) || !in_rom(palsAt) || !in_rom(metasAt)) return false;
    int tileCount = primary ? n->tiles : TILES_TOTAL - n->tiles;
    if (b[0]) {
        uint8_t head[8];
        if (!rd(g, tilesAt, head, sizeof head)) return false;
        if (head[0] == 0x10) {
            size_t size = head[1] | (size_t) head[2] << 8 | (size_t) head[3] << 16;
            if (size < 32 || size > TILES_TOTAL * 32) return false;
            size_t avail = 4 + size + size / 8 + 8;
            const uint8_t* src = pd_rom_at(g, tilesAt, 4);
            if (!src) return false;
            size_t left = g->romSize - (tilesAt - 0x08000000u);
            if (avail > left) avail = left;
            s->tiles = malloc(size);
            if (!s->tiles || pd_lz77(src, avail, s->tiles, size) != size) return tileset_free(s), false;
            s->tileBytes = size;
        } else if (pd_is_smol(head, sizeof head)) {
            size_t size = (size_t) ((le32(head) >> 4) & 0x3FFF) * 4;
            if (size < 32 || size > TILES_TOTAL * 32) return false;
            const uint8_t* src = pd_rom_at(g, tilesAt, 8);
            if (!src) return false;
            size_t avail = g->romSize - (tilesAt - 0x08000000u);
            if (avail > size + 256) avail = size + 256;
            s->tiles = malloc(size);
            size_t got = s->tiles ? pd_smol(src, avail, s->tiles, size) : 0;
            if (!got) return tileset_free(s), false;
            s->tileBytes = got;
        } else return false;
    } else {
        s->tileBytes = (size_t) tileCount * 32;
        s->tiles = malloc(s->tileBytes);
        if (!s->tiles || !rd(g, tilesAt, s->tiles, s->tileBytes)) return tileset_free(s), false;
    }
    int metaTotal = t->metatileMask + 1 > METATILES_TOTAL ? t->metatileMask + 1 : METATILES_TOTAL;
    int metaCount = primary ? n->metatiles : metaTotal - n->metatiles;
    s->metaBytes = (size_t) metaCount * (size_t) t->metatileSize;
    s->metas = malloc(s->metaBytes);
    if (!s->metas || !rd(g, metasAt, s->metas, s->metaBytes) || !rd(g, palsAt, s->pals, sizeof s->pals))
        return tileset_free(s), false;
    return true;
}

static uint32_t bgr555(int c) {
    int r = c & 31, gg = (c >> 5) & 31, b = (c >> 10) & 31;
    return (uint32_t) ((r << 3) | (r >> 2)) << 16 | (uint32_t) ((gg << 3) | (gg >> 2)) << 8 | (uint32_t) ((b << 3) | (b >> 2));
}

uint32_t* pd_area_render(const struct pd_game* g, const struct pd_area_tables* t, int group, int num, int* outW, int* outH) {
    struct info m;
    uint8_t lb[0x1C];
    if (t && t->gb) return pd_area_gb_render(g, group, num, outW, outH);
    if (t && t->ds) return pd_area_ds_render(t->ds, num, outW, outH);
    if (!t || !info(g, t, group, num, &m) || !rd(g, m.layout, lb, sizeof lb)) return NULL;
    // Heart and Soul: a layout's own numbers by its kind (+0x18).
    const struct pd_area_numbers* n = t->alt.tiles && lb[0x18] ? &t->alt : &t->primary;
    struct tileset pri, sec;
    if (!tileset(g, t, n, le32(lb + 0x10), true, &pri)) return NULL;
    if (!tileset(g, t, n, le32(lb + 0x14), false, &sec)) return tileset_free(&pri), NULL;
    // Palettes 0 until the primary's count from its list, the rest (to 13) from the secondary's, as the game loads them.
    uint32_t pal[16 * 16] = { 0 };
    for (int p = 0; p < 13; p++) {
        const uint8_t* src = p < n->palettes ? pri.pals : sec.pals;
        for (int c = 0; c < 16; c++) pal[p * 16 + c] = bgr555(le16(src + p * 32 + 2 * c));
    }
    const int w = m.width, h = m.height;
    const size_t gridBytes = (size_t) w * h * 2;
    uint32_t gridAt = le32(lb + 0xC);
    uint8_t* grid = malloc(gridBytes);
    uint32_t* img = calloc((size_t) w * 16 * (size_t) h * 16, sizeof *img);
    uint32_t* meta = malloc(sizeof(uint32_t) * 256);
    bool ok = grid && img && meta;
    if (ok) {
        // A layout's grid: raw, or LZ77 when its header says so with exactly that size (Monomyth's indoor maps).
        uint8_t head[4];
        ok = rd(g, gridAt, head, 4);
        if (ok && head[0] == 0x10 && (head[1] | (size_t) head[2] << 8 | (size_t) head[3] << 16) == gridBytes) {
            const uint8_t* src = pd_rom_at(g, gridAt, 4);
            size_t avail = g->romSize - (gridAt - 0x08000000u);
            if (avail > 4 + gridBytes + gridBytes / 8 + 8) avail = 4 + gridBytes + gridBytes / 8 + 8;
            ok = src && pd_lz77(src, avail, grid, gridBytes) == gridBytes;
        } else if (ok) {
            ok = rd(g, gridAt, grid, gridBytes);
        }
    }
    for (int my = 0; ok && my < h; my++) {
        for (int mx = 0; mx < w; mx++) {
            int mid = le16(grid + 2 * (my * w + mx)) & t->metatileMask;
            if (mid == t->metatileMask) continue;
            const uint8_t* src;
            int i;
            if (mid < n->metatiles) { src = pri.metas; i = mid; if ((size_t) (i + 1) * t->metatileSize > pri.metaBytes) continue; }
            else { src = sec.metas; i = mid - n->metatiles; if ((size_t) (i + 1) * t->metatileSize > sec.metaBytes) continue; }
            for (int k = 0; k < 256; k++) meta[k] = pal[0];
            // Each layer's four tiles, bottom layer first.
            for (int k = 0; k < t->metatileSize / 2; k++) {
                int e = le16(src + i * t->metatileSize + 2 * k);
                int tile = e & 0x3FF, p = e >> 12;
                bool hf = e & 0x400, vf = e & 0x800;
                int ox = (k & 1) * 8, oy = ((k >> 1) & 1) * 8;
                const uint8_t* ts;
                size_t tb;
                int ti;
                if (tile < n->tiles) { ts = pri.tiles; tb = pri.tileBytes; ti = tile; }
                else { ts = sec.tiles; tb = sec.tileBytes; ti = tile - n->tiles; }
                if ((size_t) ti * 32 + 32 > tb) continue;
                for (int y = 0; y < 8; y++) {
                    const uint8_t* row = ts + ti * 32 + (vf ? 7 - y : y) * 4;
                    for (int x = 0; x < 8; x++) {
                        int sx = hf ? 7 - x : x;
                        int v = (row[sx >> 1] >> ((sx & 1) * 4)) & 0xF;
                        if (v) meta[(oy + y) * 16 + ox + x] = pal[p * 16 + v];
                    }
                }
            }
            for (int y = 0; y < 16; y++) memcpy(img + (size_t) (my * 16 + y) * (size_t) (w * 16) + mx * 16, meta + y * 16, 64);
        }
    }
    free(grid);
    free(meta);
    tileset_free(&pri);
    tileset_free(&sec);
    if (!ok) {
        free(img);
        return NULL;
    }
    *outW = w * 16;
    *outH = h * 16;
    return img;
}

uint32_t* pd_area_shrink(const uint32_t* px, int w, int h, int f, int* outW, int* outH) {
    int ow = w / f > 0 ? w / f : 1, oh = h / f > 0 ? h / f : 1;
    uint32_t* out = malloc(sizeof *out * (size_t) ow * (size_t) oh);
    if (!out) return NULL;
    for (int oy = 0; oy < oh; oy++)
        for (int ox = 0; ox < ow; ox++) {
            unsigned r = 0, gg = 0, b = 0, n = 0, clear = 0;
            for (int y = oy * f; y < oy * f + f && y < h; y++)
                for (int x = ox * f; x < ox * f + f && x < w; x++) {
                    uint32_t c = px[(size_t) y * (size_t) w + (size_t) x];
                    if (c == PD_MAP_CLEAR) { // see-through: a block mostly so stays so
                        clear++;
                        continue;
                    }
                    r += (c >> 16) & 0xFF;
                    gg += (c >> 8) & 0xFF;
                    b += c & 0xFF;
                    n++;
                }
            out[(size_t) oy * (size_t) ow + (size_t) ox] = clear > n ? PD_MAP_CLEAR : n ? (r / n) << 16 | (gg / n) << 8 | b / n : 0;
        }
    *outW = ow;
    *outH = oh;
    return out;
}

// A script that gives an item once (AreaMarkers.kt's groundItem): locks, checkflag + goto_if_eq, setvar 0x8000 item, setvar
// 0x8001 qty, callstd 0 / 1, in some a compare with 0 + goto_if_eq, then setflag of the same flag.
static bool ground_item(const struct pd_game* g, uint32_t script, int* item, int* flag) {
    uint8_t s[40];
    if (!rd(g, script, s, sizeof s)) return false;
    int p = 0;
    while (p < 2 && (s[p] == 0x69 || s[p] == 0x6A || s[p] == 0x5A)) p++;
    if (s[p] != 0x2B || s[p + 3] != 0x06 || s[p + 4] != 0x01) return false;
    *flag = le16(s + p + 1);
    p += 9;
    if (s[p] != 0x1A || le16(s + p + 1) != 0x8000 || s[p + 5] != 0x1A || le16(s + p + 6) != 0x8001) return false;
    *item = le16(s + p + 3);
    p += 10;
    if (s[p] != 0x09 || s[p + 1] > 1) return false;
    p += 2;
    if (s[p] == 0x21 && le16(s + p + 3) == 0 && s[p + 5] == 0x06 && s[p + 6] == 0x01) p += 11;
    return s[p] == 0x29 && le16(s + p + 1) == *flag && *flag && *item;
}

int pd_area_markers(const struct pd_game* g, const struct pd_area_tables* t, int group, int num,
                    struct pd_area_marker* out, int cap) {
    struct info m;
    uint8_t eb[0x14];
    if (t && t->ds) return pd_area_ds_markers(t->ds, num, t->dsItems, t->dsItemCount, out, cap);
    if (!t || t->gb || !info(g, t, group, num, &m) || !rd(g, rd32(g, m.header + 4), eb, sizeof eb)) return 0; // no balls on a Game Boy map yet
    int count = 0;
    // The balls: the shared ball script with its item in the object's u16 at +0xE, or a classic script
    // (setvar 0x8000 item; setvar 0x8001 qty; callstd 1).
    int n = eb[0] < MAX_OBJECTS ? eb[0] : MAX_OBJECTS;
    uint8_t ob[24 * MAX_OBJECTS];
    if (n && rd(g, le32(eb + 4), ob, 24u * (size_t) n)) {
        for (int i = 0; i < n && count < cap; i++) {
            const uint8_t* o = ob + 24 * i;
            int x = (int16_t) le16(o + 4), y = (int16_t) le16(o + 6);
            if (x < 0 || x >= m.width || y < 0 || y >= m.height) continue;
            uint32_t script = le32(o + 0x10);
            int flag = le16(o + 0x14);
            if (t->itemBallScript && script == t->itemBallScript) {
                int item = le16(o + 0xE);
                if (flag && item) out[count++] = (struct pd_area_marker) { false, x, y, item, flag };
                continue;
            }
            uint8_t s[12];
            if (!rd(g, script, s, sizeof s)) continue;
            if (s[0] == 0x1A && s[1] == 0x00 && s[2] == 0x80 && s[5] == 0x1A && s[6] == 0x01 && s[7] == 0x80 &&
                s[10] == 0x09 && s[11] == 0x01 && le16(s + 3))
                out[count++] = (struct pd_area_marker) { false, x, y, le16(s + 3), flag };
        }
    }
    // The balls painted into the map (a sign's script gives the item), then the hidden items: background events of kind 7
    // (a coin pile has no item).
    n = eb[3] < MAX_BG_EVENTS ? eb[3] : MAX_BG_EVENTS;
    uint8_t bb[12 * MAX_BG_EVENTS];
    if (n && rd(g, le32(eb + 0x10), bb, 12u * (size_t) n)) {
        for (int i = 0; t->groundBalls && i < n && count < cap; i++) {
            const uint8_t* o = bb + 12 * i;
            int x = (int16_t) le16(o), y = (int16_t) le16(o + 2), item, flag;
            if (o[5] > 4 || x < 0 || x >= m.width || y < 0 || y >= m.height) continue;
            if (ground_item(g, le32(o + 8), &item, &flag)) out[count++] = (struct pd_area_marker) { false, x, y, item, flag };
        }
        for (int i = 0; i < n && count < cap; i++) {
            const uint8_t* o = bb + 12 * i;
            if (o[5] != 7) continue;
            int x = (int16_t) le16(o), y = (int16_t) le16(o + 2);
            if (x < 0 || x >= m.width || y < 0 || y >= m.height) continue;
            int item = le16(o + 8);
            if (!item) continue;
            int id = t->hiddenIdWide ? le16(o + 10) : o[10];
            if (t->hiddenPacked) {
                uint32_t word = le32(o + 8);
                item = (int) (word & 0x7FF), id = (int) (word >> 11 & 0x1FFF);
                if (!item || !(word >> 24 & 0x7F)) continue; // no quantity: not packed that way after all
            }
            // The game's pickup code wraps the sum at 16 bits.
            out[count++] = (struct pd_area_marker) { true, x, y, item, t->hiddenFlagBase < 0 ? 0 : (t->hiddenFlagBase + id) & 0xFFFF };
        }
    }
    return count;
}

bool pd_area_marker_taken(const struct pd_area_marker* m, const struct pd_snapshot* s) {
    return m->flag && s && s->flagsOk && pd_flag(s, m->flag);
}

bool pd_area_markers_left(const struct pd_area_marker* m, int n, const struct pd_snapshot* s) {
    if (!s || !s->flagsOk) return false;
    for (int i = 0; i < n; i++)
        if (m[i].flag && !pd_flag(s, m[i].flag)) return true;
    return false;
}

int pd_area_marker_hit(const struct pd_area_marker* m, int n, float tileX, float tileY, float radius) {
    int best = -1;
    float bestD = radius * radius;
    for (int i = 0; i < n; i++) {
        float dx = m[i].x + 0.5f - tileX, dy = m[i].y + 0.5f - tileY, d = dx * dx + dy * dy;
        if (d <= bestD) {
            best = i;
            bestD = d;
        }
    }
    return best;
}
