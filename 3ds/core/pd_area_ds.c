#include "pd_area_ds.h"

#include <stdio.h>
#include <stdlib.h>
#include <string.h>

#define T PD_AREA_DS_TILE
#define BLOCK 32
#define BAND 8        // how far an outdoor map shows what it joins, in tiles
#define MAX_BLOCKS 40 // larger than any real map: the Underground's 225 aren't one place
#define SCREEN_W 16
#define SCREEN_H 12
#define HEADER 24
#define MEMBER_MAX (1u << 22)
#define GRID (BLOCK * BLOCK)

enum kind {
    NO_TILE, WALL, FLOOR, GRASS, TALL_GRASS, WATER, WATERFALL, SHALLOW, SAND, SNOW, ICE, MUD, SOIL, TREE, CLIMB, BRIDGE,
    FURNITURE, LEDGE_E, LEDGE_W, LEDGE_N, LEDGE_S
};

struct zone { int matrix, events, place; };
struct matrix { int w, h; int *lands, *zones; }; // zones NULL: none of its own
struct warp { int x, y, w, h, to; };
struct buf { uint8_t* b; uint32_t len; };

struct pd_area_ds {
    struct pd_nds nds;
    bool gen5, hgss, sequel;
    struct pd_narc matrices, events, lands;
    struct zone* zones;
    int count;
    int matrixAt;      // the matrix last read (a town and its routes ask for the same one), -1 = none
    struct matrix matrix;
    int16_t* places; // each place's zone, once asked; -1 none
};
#define PLACES 1024

static uint32_t u16(const uint8_t* b, size_t o) { return (uint32_t) b[o] | (uint32_t) b[o + 1] << 8; }
static uint32_t u32(const uint8_t* b, size_t o) { return u16(b, o) | u16(b, o + 2) << 16; }
static int s16(const uint8_t* b, size_t o) { return (int16_t) u16(b, o); }
static int least(int a, int b) { return a < b ? a : b; }
static int most(int a, int b) { return a > b ? a : b; }

// Member i's bytes from [from] on, [len] at most: freed by the caller, b NULL when there are none.
static struct buf member(const struct pd_narc* a, uint32_t i, uint32_t from, uint32_t len) {
    struct buf r = { NULL, 0 };
    uint32_t off, size;
    if (!pd_narc_member(a, i, &off, &size) || size <= from) return r;
    size -= from;
    if (size > len) size = len;
    if (size > MEMBER_MAX || !(r.b = malloc(size))) return r;
    if (a->nds->read(a->nds->ctx, off + from, r.b, size) != size) {
        free(r.b);
        r.b = NULL;
        return r;
    }
    r.len = size;
    return r;
}

// ---- the tables ----

// The map headers: the longest run of rows whose matrix and event file exist, from its first pair of equal rows on
// (EVERYWHERE and NOTHING, the same but for their last word; what stands before them can read as rows too).
static bool find_headers(const uint8_t* a, uint32_t size, int matrixAt, uint32_t matrices, uint32_t events, uint32_t* at, int* n) {
    uint32_t best = 0;
    int bestN = 0;
    for (uint32_t phase = 0; phase < HEADER; phase += 4) {
        for (uint32_t o = phase; o + HEADER <= size; o += HEADER) {
            const uint32_t start = o;
            bool real = false; // zeros read as rows as well: a real table has different ones
            for (; o + HEADER <= size && u16(a, o + (uint32_t) matrixAt) < matrices && u16(a, o + 0x10) < events; o += HEADER)
                real = real || u16(a, o + 0x10) > events / 2;
            const int run = (int) ((o - start) / HEADER);
            if (run > bestN && run < 2000 && real) best = start, bestN = run;
        }
    }
    if (bestN < 200) return false;
    for (uint32_t i = 0; i < 32; i++) {
        const uint32_t o = best + i * HEADER;
        if (u16(a, o + (uint32_t) matrixAt) || memcmp(a + o, a + o + HEADER, 0x10)) continue;
        *at = o;
        *n = bestN - (int) i;
        return true;
    }
    return false;
}

static bool gen4_zones(struct pd_area_ds* t) {
    uint32_t size, at;
    uint8_t* a = pd_nds_arm9(&t->nds, &size);
    const int matrixAt = t->hgss ? 4 : 2;
    bool ok = a && find_headers(a, size, matrixAt, t->matrices.count, t->events.count, &at, &t->count) &&
              (t->zones = malloc((size_t) t->count * sizeof *t->zones));
    for (int i = 0; ok && i < t->count; i++) {
        const uint8_t* r = a + at + (uint32_t) i * HEADER;
        t->zones[i] = (struct zone) { (int) u16(r, (size_t) matrixAt), (int) u16(r, 0x10), r[0x12] };
    }
    free(a);
    return ok;
}

static bool gen5_zones(struct pd_area_ds* t, bool boundless) {
    struct pd_narc a;
    if (!pd_narc_open(&a, &t->nds, "/a/0/1/2")) return false;
    struct buf z = member(&a, 0, 0, MEMBER_MAX);
    t->count = (int) (z.len / 48);
    const bool ok = t->count && (t->zones = malloc((size_t) t->count * sizeof *t->zones));
    for (int i = 0; ok && i < t->count; i++) {
        const uint8_t* r = z.b + i * 48;
        t->zones[i] = (struct zone) { (int) u16(r, 4), t->sequel ? (int) u16(r, 0x16) : i, (int) u16(r, 0x1A) & (boundless ? 0x1FF : 0xFF) };
    }
    free(z.b);
    return ok;
}

struct pd_area_ds* pd_area_ds_open(pd_nds_read_fn read, void* ctx) {
    struct pd_area_ds* t = calloc(1, sizeof *t);
    if (!t || !pd_nds_open(&t->nds, read, ctx)) {
        free(t);
        return NULL;
    }
    t->matrixAt = -1;
    const char* code = (const char*) t->nds.header + 0x0C;
    const bool boundless = !memcmp(code, "IMWE", 4); // a code of its own, over Black 2's files
    const char *matrices = NULL, *events = NULL, *lands = NULL;
    if (!memcmp(code, "AD", 2) || !memcmp(code, "AP", 2)) {
        matrices = "/fielddata/mapmatrix/map_matrix.narc";
        events = "/fielddata/eventdata/zone_event_release.narc";
        lands = "/fielddata/land_data/land_data_release.narc";
    } else if (!memcmp(code, "CP", 2)) {
        matrices = "/fielddata/mapmatrix/map_matrix.narc";
        events = "/fielddata/eventdata/zone_event.narc";
        lands = "/fielddata/land_data/land_data.narc";
    } else if (!memcmp(code, "IP", 2)) {
        t->hgss = true;
        matrices = "/a/0/4/1";
        events = "/a/0/3/2";
        lands = "/a/0/6/5";
    } else if (boundless || !memcmp(code, "IR", 2)) {
        t->gen5 = true;
        t->sequel = boundless || (code[2] != 'B' && code[2] != 'A'); // Black and White, else their sequels
        matrices = "/a/0/0/9";
        events = t->sequel ? "/a/1/2/6" : "/a/1/2/5";
        lands = "/a/0/0/8";
    }
    if (matrices && pd_narc_open(&t->matrices, &t->nds, matrices) && pd_narc_open(&t->events, &t->nds, events) &&
        pd_narc_open(&t->lands, &t->nds, lands) && (t->gen5 ? gen5_zones(t, boundless) : gen4_zones(t)) && t->count > 200)
        return t;
    pd_area_ds_close(t);
    return NULL;
}

static void matrix_free(struct matrix* m) {
    free(m->lands);
    free(m->zones);
    memset(m, 0, sizeof *m);
}

void pd_area_ds_close(struct pd_area_ds* t) {
    if (!t) return;
    matrix_free(&t->matrix);
    free(t->places);
    free(t->zones);
    free(t);
}

int pd_area_ds_zones(const struct pd_area_ds* t) { return t ? t->count : 0; }
int pd_area_ds_place(const struct pd_area_ds* t, int zone) { return t && zone >= 0 && zone < t->count ? t->zones[zone].place : -1; }

static bool matrix_read(const struct pd_area_ds* t, const uint8_t* d, uint32_t len, struct matrix* m) {
    uint32_t o, zones = 0;
    if (len < 8) return false;
    m->w = t->gen5 ? (int) u16(d, 4) : d[0];
    m->h = t->gen5 ? (int) u16(d, 6) : d[1];
    const uint32_t n = (uint32_t) m->w * (uint32_t) m->h;
    if (!n || n > 1u << 16) return false;
    if (t->gen5) {
        o = 8;
        if (u32(d, 0)) zones = 8 + n * 4;
        if ((zones ? zones : o) + n * 4 > len) return false;
    } else {
        o = 5u + d[4];
        if (d[2]) zones = o, o += n * 2;
        if (d[3]) o += n;
        if (o + n * 2 > len) return false;
    }
    if (!(m->lands = malloc(n * sizeof *m->lands)) || (zones && !(m->zones = malloc(n * sizeof *m->zones)))) return false;
    for (uint32_t i = 0; i < n; i++) {
        m->lands[i] = t->gen5 ? (int) u32(d, o + i * 4) : u16(d, o + i * 2) == 0xFFFF ? -1 : (int) u16(d, o + i * 2);
        if (zones) m->zones[i] = t->gen5 ? (int) u32(d, zones + i * 4) : (int) u16(d, zones + i * 2);
    }
    return true;
}

static const struct matrix* matrix(struct pd_area_ds* t, int i) {
    if (t->matrixAt != i) {
        struct buf d = member(&t->matrices, (uint32_t) i, 0, MEMBER_MAX);
        matrix_free(&t->matrix);
        t->matrixAt = i;
        if (d.b && !matrix_read(t, d.b, d.len, &t->matrix)) matrix_free(&t->matrix);
        free(d.b);
    }
    return t->matrix.lands ? &t->matrix : NULL;
}

// The doors, stairs and ways out of zone [z]: freed by the caller.
static struct warp* warps(struct pd_area_ds* t, const struct zone* z, int* count) {
    struct buf e = member(&t->events, (uint32_t) z->events, 0, MEMBER_MAX);
    struct warp* out = NULL;
    uint64_t at = 0, n = 0;
    *count = 0;
    if (t->gen5 && e.len >= 8) {
        at = 8 + (uint64_t) e.b[4] * 0x14 + (uint64_t) e.b[5] * 0x24;
        n = e.b[6];
    } else if (!t->gen5 && e.len >= 4) {
        at = 4 + (uint64_t) u32(e.b, 0) * 20;
        if (at + 4 <= e.len) {
            at += 4 + (uint64_t) u32(e.b, at) * 32;
            if (at + 4 <= e.len) n = u32(e.b, at), at += 4;
        }
    }
    const uint32_t size = t->gen5 ? 0x14 : 12;
    if (n && at + n * size <= e.len && (out = malloc((size_t) n * sizeof *out))) {
        for (uint64_t i = 0; i < n; i++) {
            const uint8_t* w = e.b + at + i * size;
            if (t->gen5)
                out[i] = (struct warp) { s16(w, 8) >> 4, s16(w, 12) >> 4, most(1, least(8, (int) u16(w, 14))),
                                         most(1, least(8, (int) u16(w, 16))), (int) u16(w, 0) };
            else
                out[i] = (struct warp) { (int) u16(w, 0), (int) u16(w, 2), 1, 1, (int) u16(w, 4) };
        }
        *count = (int) n;
    }
    free(e.b);
    return out;
}

// ---- a map's tiles ----

// A zone's own blocks in its matrix, and whether it's one of several zones on it: the overworld, where a town and the routes
// round it are one ground. The matrix is the tables' own: good until the next one is asked for.
struct ground { int zone; const struct matrix* m; int left, top, w, h; bool shared; };

static bool ground(struct pd_area_ds* t, int id, struct ground* g) {
    if (id < 0 || id >= t->count) return false;
    const struct matrix* m = matrix(t, t->zones[id].matrix);
    if (!m) return false;
    const int n = m->w * m->h;
    *g = (struct ground) { id, m, 0, 0, m->w, m->h, false };
    for (int i = 1; m->zones && i < n && !g->shared; i++) g->shared = m->zones[i] != m->zones[0];
    if (g->shared) {
        int l = m->w, r = -1, top = m->h, b = -1;
        for (int i = 0; i < n; i++) {
            if (m->zones[i] != id || m->lands[i] < 0) continue;
            l = least(l, i % m->w), r = most(r, i % m->w);
            top = least(top, i / m->w), b = most(b, i / m->w);
        }
        if (r < 0) return false;
        g->left = l, g->top = top, g->w = r - l + 1, g->h = b - top + 1;
    }
    return g->w * g->h <= MAX_BLOCKS;
}

// pret's TILE_BEHAVIOR_* (the three pairs number them alike; HeartGold's 6 is a tree to HEADBUTT, unused before).
static enum kind gen4_kind(int b, bool blocked, bool hgss) {
    switch (b) {
        case 0x10: case 0x11: case 0x15: return WATER;
        case 0x13: return WATERFALL;
        case 0x38: case 0x5D: return LEDGE_E;
        case 0x39: case 0x5C: return LEDGE_W;
        case 0x3A: case 0x5A: return LEDGE_N;
        case 0x3B: case 0x5B: return LEDGE_S;
        case 0x4B: case 0x4C: return CLIMB;
        case 0x06: return hgss ? TREE : blocked ? WALL : FLOOR;
        case 0x80: case 0x83: case 0x85: case 0x86: case 0x88: case 0x8E: case 0x8F: return blocked ? FURNITURE : FLOOR;
        case 0xA0: return SOIL;
    }
    if (b >= 0xE0 && b <= 0xEC) return blocked ? FURNITURE : FLOOR;
    if (blocked) return WALL;
    switch (b) {
        case 0x02: return GRASS;
        case 0x03: return TALL_GRASS;
        case 0x16: case 0x17: case 0x1D: return SHALLOW;
        case 0x20: return ICE;
        case 0x21: return SAND;
        case 0xA8: case 0xA9: return SNOW;
    }
    if (b >= 0x70 && b <= 0x7D) return BRIDGE;
    if (b >= 0xA1 && b <= 0xA3) return SNOW;
    if (b >= 0xA4 && b <= 0xA7) return MUD;
    return FLOOR;
}

static enum kind gen5_kind(int b, int flags) {
    if (b == 0x72) return LEDGE_E;
    if (b == 0x73) return LEDGE_W;
    if (b == 0x74) return LEDGE_N;
    if (b == 0x75) return LEDGE_S;
    if (flags & 0x10) return flags & 1 ? WATERFALL : b == 23 ? SHALLOW : WATER;
    if (flags & 1) return WALL;
    if (flags & 0x20) return b == 0x06 ? TALL_GRASS : GRASS;
    // The desert, the beaches and the buried castle (2 and 30, on the same flags, are bare earth in towns and by the road).
    if ((flags & 0x88) == 0x88 && (b == 11 || b == 25 || b == 35)) return SAND;
    return FLOOR;
}

// Land file [i]'s tiles: only its movement part is read, not the model beside it.
static bool land(const struct pd_area_ds* t, int i, uint8_t out[GRID]) {
    struct buf head = member(&t->lands, (uint32_t) i, 0, 0x18);
    uint8_t h[0x18] = { 0 };
    if (head.b) memcpy(h, head.b, head.len);
    free(head.b);
    if (!t->gen5) {
        if (head.len < 0x14) return false;
        struct buf g = member(&t->lands, (uint32_t) i, 0x10 + (t->hgss ? 4 + u16(h, 0x12) : 0), GRID * 2);
        const bool ok = g.len == GRID * 2;
        for (int n = 0; ok && n < GRID; n++) out[n] = (uint8_t) gen4_kind(g.b[n * 2], g.b[n * 2 + 1] & 0x80, t->hgss);
        free(g.b);
        return ok;
    }
    const bool gc = !memcmp(h, "GC", 2);
    const uint32_t per = gc || !memcmp(h, "WB", 2) ? 8 : !memcmp(h, "RD", 2) ? 24 : 0, size = 4 + GRID * per;
    if (head.len < 0x10 || !per) return false;
    struct buf g = member(&t->lands, (uint32_t) i, u32(h, 8), size);
    struct buf over = gc ? member(&t->lands, (uint32_t) i, u32(h, 12), size) : (struct buf) { NULL, 0 };
    const bool ok = g.len == size && u16(g.b, 0) == BLOCK && u16(g.b, 2) == BLOCK;
    for (uint32_t n = 0; ok && n < GRID; n++) {
        const uint32_t o = 4 + n * per + per - 4;
        // A tile that only the upper grid lets through is the upper one's.
        const uint8_t* from = over.len == size && u16(g.b, o + 2) & 1 && !(u16(over.b, o + 2) & 1) ? over.b : g.b;
        out[n] = (uint8_t) gen5_kind((int) u16(from, o), (int) u16(from, o + 2));
    }
    free(g.b);
    free(over.b);
    return ok;
}

// What a map's picture covers, in its matrix's tiles, and the tiles themselves (own: the map's, not a neighbour's).
struct plan { int left, top, w, h; uint8_t *kinds, *own; };

static void plan_free(struct plan* p) {
    free(p->kinds);
    free(p->own);
    p->kinds = p->own = NULL;
}

static bool open_tile(uint8_t k) { return k != NO_TILE && k != WALL; }

// An indoor map without the rest of its block, which the games leave walkable outside the walls (most of HeartGold's rooms):
// plain floor that runs to the edge with no door on it or beside it. The map as it is when that's all there is.
static bool inside(struct plan* p, const struct warp* doors, int doorCount) {
    const int n = p->w * p->h;
    uint8_t *doorAt = calloc((size_t) n, 1), *seen = calloc((size_t) n, 1), *kinds = malloc((size_t) n);
    int* part = malloc((size_t) n * sizeof *part);
    const bool ok = doorAt && seen && kinds && part;
    bool kept = false;
    if (ok) memcpy(kinds, p->kinds, (size_t) n);
    for (int d = 0; ok && d < doorCount; d++)
        for (int y = most(0, doors[d].y - p->top - 1); y <= least(p->h - 1, doors[d].y - p->top + doors[d].h); y++)
            for (int x = most(0, doors[d].x - p->left - 1); x <= least(p->w - 1, doors[d].x - p->left + doors[d].w); x++)
                doorAt[y * p->w + x] = 1;
    for (int s = 0; ok && s < n; s++) {
        if (seen[s] || !open_tile(p->kinds[s])) continue;
        bool plain = true, edge = false, door = false;
        int count = 1;
        part[0] = s;
        seen[s] = 1;
        for (int at = 0; at < count; at++) {
            const int i = part[at], x = i % p->w, y = i / p->w;
            const int next[4] = { x > 0 ? i - 1 : -1, x < p->w - 1 ? i + 1 : -1, y > 0 ? i - p->w : -1, y < p->h - 1 ? i + p->w : -1 };
            plain = plain && p->kinds[i] == FLOOR;
            edge = edge || x == 0 || y == 0 || x == p->w - 1 || y == p->h - 1;
            door = door || doorAt[i];
            for (int k = 0; k < 4; k++)
                if (next[k] >= 0 && !seen[next[k]] && open_tile(p->kinds[next[k]])) seen[next[k]] = 1, part[count++] = next[k];
        }
        if (plain && edge && !door) for (int k = 0; k < count; k++) kinds[part[k]] = NO_TILE;
        else kept = true;
    }
    if (kept) memcpy(p->kinds, kinds, (size_t) n);
    free(doorAt);
    free(seen);
    free(kinds);
    free(part);
    return ok;
}

// An indoor map down to the part with something in it and the walls round that: a house is a corner of its block.
static bool crop(struct plan* p) {
    int l = p->w, t = p->h, r = -1, b = -1;
    for (int i = 0; i < p->w * p->h; i++) {
        if (!open_tile(p->kinds[i])) continue;
        l = least(l, i % p->w), r = most(r, i % p->w);
        t = least(t, i / p->w), b = most(b, i / p->w);
    }
    if (r < 0) return false;
    l = most(0, l - 1), t = most(0, t - 2), r = least(p->w - 1, r + 1), b = least(p->h - 1, b + 1);
    const int w = r - l + 1, h = b - t + 1;
    for (int y = 0; y < h; y++) { // towards the front: a row never lands on one still to be read
        memmove(p->kinds + y * w, p->kinds + (t + y) * p->w + l, (size_t) w);
        memmove(p->own + y * w, p->own + (t + y) * p->w + l, (size_t) w);
    }
    p->left += l, p->top += t, p->w = w, p->h = h;
    return true;
}

static bool plan(struct pd_area_ds* t, const struct ground* g, struct plan* p) {
    const struct matrix* m = g->m;
    const int band = g->shared ? BAND : 0;
    p->left = most(0, g->left * BLOCK - band);
    p->top = most(0, g->top * BLOCK - band);
    const int right = least(m->w * BLOCK, (g->left + g->w) * BLOCK + band), bottom = least(m->h * BLOCK, (g->top + g->h) * BLOCK + band);
    p->w = right - p->left;
    p->h = bottom - p->top;
    p->kinds = calloc((size_t) p->w * (size_t) p->h, 1); // VOID
    p->own = calloc((size_t) p->w * (size_t) p->h, 1);
    bool any = false;
    for (int by = p->top / BLOCK; p->kinds && p->own && by <= (bottom - 1) / BLOCK; by++) {
        for (int bx = p->left / BLOCK; bx <= (right - 1) / BLOCK; bx++) {
            uint8_t grid[GRID];
            const int cell = by * m->w + bx;
            if (m->lands[cell] < 0 || !land(t, m->lands[cell], grid)) continue;
            const bool mine = !g->shared || m->zones[cell] == g->zone;
            any = any || mine;
            const int x0 = most(p->left, bx * BLOCK), x1 = least(right, (bx + 1) * BLOCK);
            for (int y = most(p->top, by * BLOCK); y < least(bottom, (by + 1) * BLOCK); y++) {
                const int i = (y - p->top) * p->w + x0 - p->left;
                memcpy(p->kinds + i, grid + (y - by * BLOCK) * BLOCK + x0 - bx * BLOCK, (size_t) (x1 - x0));
                memset(p->own + i, mine, (size_t) (x1 - x0));
            }
        }
    }
    if (any && !g->shared) {
        int n;
        struct warp* doors = warps(t, &t->zones[g->zone], &n);
        any = inside(p, doors, n) && crop(p);
        free(doors);
    }
    if (!any) plan_free(p);
    return any;
}

// ---- an area ----

static int by_num(const void* a, const void* b) {
    return ((const struct pd_area_floor*) a)->num - ((const struct pd_area_floor*) b)->num;
}

static void add_floor(struct pd_area* a, int zone, const struct plan* p) {
    a->floors[a->count++] = (struct pd_area_floor) { .num = zone, .width = p->w, .height = p->h, .originX = -p->left, .originY = -p->top };
}

bool pd_area_ds_find(struct pd_area_ds* t, int zone, struct pd_area* out) {
    struct ground g;
    struct plan p;
    memset(out, 0, sizeof *out);
    if (!t || !ground(t, zone, &g) || !plan(t, &g, &p)) return false;
    plan_free(&p);
    out->num = zone;
    out->mapsec = t->zones[zone].place;
    out->outdoor = g.shared;
    out->screenW = SCREEN_W;
    out->screenH = SCREEN_H;
    add_floor(out, zone, &p);
    if (g.shared) return true;
    // The maps its doors lead to that share its place.
    uint8_t* seen = calloc((size_t) t->count, 1);
    if (!seen) return true;
    seen[zone] = 1;
    for (int at = 0; at < out->count && out->count < PD_AREA_MAX_FLOORS; at++) {
        int n;
        struct warp* w = warps(t, &t->zones[out->floors[at].num], &n);
        for (int i = 0; i < n; i++) {
            const int to = w[i].to;
            if (to >= t->count || seen[to]) continue;
            seen[to] = 1;
            if (t->zones[to].place != out->mapsec || !ground(t, to, &g) || g.shared || !plan(t, &g, &p)) continue;
            plan_free(&p);
            if (out->count < PD_AREA_MAX_FLOORS) add_floor(out, to, &p);
        }
        free(w);
    }
    free(seen);
    // No floor numbers in the cart: the maps in its own order, numbered.
    qsort(out->floors, (size_t) out->count, sizeof *out->floors, by_num);
    for (int i = 0; i < out->count; i++) snprintf(out->floors[i].label, sizeof out->floors[i].label, "%d", i + 1);
    return true;
}

bool pd_area_ds_place_map(struct pd_area_ds* t, int place, int* zone) {
    if (!t || place < 0 || place >= PLACES) return false;
    if (!t->places) {
        int size[PLACES] = { 0 };
        bool shared[PLACES] = { false };
        if (!(t->places = malloc(PLACES * sizeof *t->places))) return false;
        for (int i = 0; i < PLACES; i++) t->places[i] = -1;
        for (int z = 0; z < t->count && z <= INT16_MAX; z++) {
            struct ground g;
            const int at = t->zones[z].place;
            if (at >= PLACES || !ground(t, z, &g)) continue;
            bool any = g.shared;
            for (int i = 0; !any && i < g.m->w * g.m->h; i++) any = g.m->lands[i] >= 0;
            // Outdoors before indoors, then the largest, then the first.
            if (!any || (t->places[at] >= 0 && (g.shared != shared[at] ? !g.shared : g.w * g.h <= size[at]))) continue;
            t->places[at] = (int16_t) z;
            shared[at] = g.shared;
            size[at] = g.w * g.h;
        }
    }
    *zone = t->places[place];
    return *zone >= 0;
}

int pd_area_ds_markers(struct pd_area_ds* t, int zone, const struct pd_area_ds_item* items, int itemCount,
                       struct pd_area_marker* out, int cap) {
    if (!t || zone < 0 || zone >= t->count) return 0;
    struct buf e = member(&t->events, (uint32_t) t->zones[zone].events, 0, MEMBER_MAX);
    int n = 0;
    if (e.len >= 8) {
        const uint64_t signs = t->gen5 ? e.b[4] : u32(e.b, 0), signsAt = t->gen5 ? 8 : 4;
        const uint64_t peopleAt = signsAt + signs * 20 + (t->gen5 ? 0 : 4), size = t->gen5 ? 0x24 : 32;
        const uint64_t people = peopleAt > e.len ? 0 : t->gen5 ? e.b[5] : u32(e.b, peopleAt - 4);
        // An event file cut short has no markers at all, as in the app.
        const bool whole = peopleAt <= e.len && peopleAt + people * size <= e.len;
        // (Gen 5 keeps its hidden items in code, not in the map's events.)
        for (int hidden = 0; whole && hidden < (t->gen5 ? 1 : 2); hidden++) {
            for (uint64_t i = 0; i < (hidden ? signs : people) && n < cap; i++) {
                const uint8_t* o = e.b + (hidden ? signsAt + i * 20 : peopleAt + i * size);
                const int script = (int) u16(o, hidden ? 0 : 10);
                if (hidden ? script < 8000 || script >= 9000 : script < 7000 || script >= 8000) continue;
                const int flag = hidden ? (t->hgss ? 800 : 730) + script - 8000 : (int) u16(o, 8);
                const uint8_t* at = o + (t->gen5 ? 0x1C : 0x18);
                for (int k = itemCount - 1; k >= 0; k--) {
                    if (items[k].hidden != (hidden != 0) || items[k].flag != flag || !flag) continue;
                    out[n++] = (struct pd_area_marker) { hidden != 0, hidden ? (int) u32(o, 4) : (int) u16(at, 0),
                                                         hidden ? (int) u32(o, 8) : (int) u16(at, 2), items[k].item, flag };
                    break;
                }
            }
        }
    }
    free(e.b);
    return n;
}

// ---- the drawing (DsAreaPaint) ----

#define C_VOID 0x202028u

static enum kind at(const struct plan* p, int x, int y) {
    return x >= 0 && x < p->w && y >= 0 && y < p->h ? (enum kind) p->kinds[y * p->w + x] : NO_TILE;
}
static bool solid(const struct plan* p, int x, int y) { return !open_tile((uint8_t) at(p, x, y)); }

static bool blade(int px, int py) {
    return ((py & 3) == 1 && (px & 3) == 1) || ((py & 3) == 2 && ((px & 3) == 0 || (px & 3) == 2));
}

static uint32_t floor_colour(bool outdoor, int px, int py) {
    // A faint line round each tile, so distances can be counted.
    if (px == T - 1 || py == T - 1) return outdoor ? 0xD8CFA4 : 0xDCD3C0;
    return outdoor ? 0xE4DCB4 : 0xE8E0D0;
}

static uint32_t ledge(int depth, uint32_t ground) { return depth == 0 ? 0x5A4428 : depth < 3 ? 0x94744A : ground; }

static uint32_t tree(int px, int py) {
    const int dx = px * 2 - (T - 1), dy = py * 2 - (T - 1), d = dx * dx + dy * dy;
    return d > 58 ? 0x3E6A44 : d > 34 ? 0x2E7A3E : dx + dy < -2 ? 0x62B45E : 0x469A4C;
}

// What stands in the way (a tree, a house, a cliff: the grid doesn't say which): a block seen from the front, its face showing
// where the tile below is open. walls: the open sides, deep: none of the eight round it is open.
struct sides { bool below, above, left, right, deep; };

static uint32_t wall(bool outdoor, const struct sides* s, int px, int py) {
    if (s->deep && !outdoor) return C_VOID;
    const uint32_t face = outdoor ? 0x4E6A58 : 0x6A5A54, light = outdoor ? 0x9CB8A2 : 0xB4A294;
    if (s->below && py >= T - 3) return face;
    if (s->above && py == 0) return light;
    if (s->left && px == 0) return light;
    if (s->right && px == T - 1) return face;
    return outdoor ? 0x7E9C86 : 0x968478;
}

static uint32_t colour(enum kind k, bool outdoor, const struct sides* s, int px, int py, int odd) {
    const uint32_t ground = floor_colour(outdoor, px, py);
    switch (k) {
        case NO_TILE: return C_VOID;
        case WALL: return wall(outdoor, s, px, py);
        case FLOOR: return ground;
        case GRASS: return blade(px, py) ? 0x2F8A3A : 0x5DBB55;
        case TALL_GRASS: return blade(px, py) || blade(px, py + 1) ? 0x1E6A32 : 0x3F9A46;
        case WATER:
            return (py == 2 && px >= 1 && px <= 3 && odd == 0) || (py == 6 && px >= 4 && px <= 6 && odd == 2) ? 0x8CC8F4 : 0x4A90D9;
        case WATERFALL: return px % 3 == 0 ? 0xFFFFFF : 0x8CC8F4;
        case SHALLOW: return py == 4 && px >= 2 && px <= 5 ? 0xC8E8F8 : 0x90C8E8;
        case SAND: return px == 2 + odd && py == 5 - odd ? 0xD0B070 : 0xE8D090;
        case SNOW: return px == 2 + odd && py == 5 - odd ? 0xC0D4E8 : 0xF0F6FC;
        case ICE: return px + py == 5 || px + py == 7 ? 0xFFFFFF : 0xB8E4F4;
        case MUD: return blade(px, py) ? 0x6B5030 : 0x94784C;
        case SOIL: return py % 3 == 0 ? 0x6E4A28 : 0x946838;
        case TREE: return tree(px, py);
        case CLIMB: return (px + py) % 4 == 0 ? 0x6E5638 : 0xA88858;
        case BRIDGE: return py % 4 == 3 ? 0x8A6236 : 0xC89858;
        case FURNITURE: return py == 0 || px == 0 || px == T - 1 ? 0x7A5230 : py >= T - 2 ? 0x5E3E22 : 0xB07C48;
        // The bar is the drop, on the side the player lands.
        case LEDGE_S: return ledge(T - 1 - py, ground);
        case LEDGE_N: return ledge(py, ground);
        case LEDGE_E: return ledge(T - 1 - px, ground);
        case LEDGE_W: return ledge(px, ground);
    }
    return C_VOID;
}

static uint32_t dimmed(uint32_t c) {
    return ((c >> 16 & 0xFF) * 3 / 5) << 16 | ((c >> 8 & 0xFF) * 3 / 5) << 8 | (c & 0xFF) * 3 / 5;
}

uint32_t* pd_area_ds_render(struct pd_area_ds* t, int zone, int* w, int* h) {
    struct ground g;
    struct plan p;
    if (!t || !ground(t, zone, &g) || !plan(t, &g, &p)) return NULL;
    const int row = p.w * T;
    uint32_t* img = malloc((size_t) row * (size_t) (p.h * T) * sizeof *img);
    for (int y = 0; img && y < p.h; y++) {
        for (int x = 0; x < p.w; x++) {
            const enum kind k = at(&p, x, y);
            struct sides s = { 0 };
            if (k == WALL) {
                s = (struct sides) { !solid(&p, x, y + 1), !solid(&p, x, y - 1), !solid(&p, x - 1, y), !solid(&p, x + 1, y), true };
                for (int i = 0; i < 9; i++) s.deep = s.deep && solid(&p, x + i % 3 - 1, y + i / 3 - 1);
            }
            const bool dim = !p.own[y * p.w + x];
            for (int i = 0; i < T * T; i++) {
                const uint32_t c = colour(k, g.shared, &s, i % T, i / T, (x * 7 + y * 13) & 3);
                img[(y * T + i / T) * row + x * T + i % T] = dim ? dimmed(c) : c;
            }
        }
    }
    // A door, stairs or a way out: a mat, where the player can get to it (the games park the doors they don't use in a corner).
    int n = 0;
    struct warp* doors = img ? warps(t, &t->zones[zone], &n) : NULL;
    for (int d = 0; d < n; d++) {
        for (int i = 0; i < doors[d].w * doors[d].h; i++) {
            const int x = doors[d].x - p.left + i % doors[d].w, y = doors[d].y - p.top + i / doors[d].w;
            if (x < 0 || x >= p.w || y < 0 || y >= p.h) continue;
            if (solid(&p, x, y) && solid(&p, x, y + 1) && solid(&p, x, y - 1) && solid(&p, x + 1, y) && solid(&p, x - 1, y)) continue;
            for (int py = 1; py < T - 1; py++)
                for (int px = 1; px < T - 1; px++)
                    img[(y * T + py) * row + x * T + px] = py == 1 || py == T - 2 || px == 1 || px == T - 2 ? 0x8C2C18 : 0xE86840;
        }
    }
    free(doors);
    *w = p.w * T;
    *h = p.h * T;
    plan_free(&p);
    return img;
}
