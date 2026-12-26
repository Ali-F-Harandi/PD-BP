// BEST EFFORT's automatic match: the app's BestEffort.kt (romText, evaluate, Verdict), RomNames.kt (the one pass over
// the ROM for every name at once) and RomNameTables.kt (a config's name table located by its own names). Keep in step.
#include "pd_best_effort.h"

#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

#include "pd_dex.h"
#include "pd_engine_sites.h"
#include "pd_guide.h"
#include "pd_smol.h"
#include "pd_tables.h"
#include "../../shared/src/commonMain/cpp/pk_rom_touch.h"

#define TABLES 4 // species, moves, items, map sections
#define MIN_LEN 3
#define MAX_COPIES 8
#define KEY_MAX 32
#define CHUNK (1 << 20)
#define ANCHORS 8
#define SAMPLE 32
#define MAX_STRIDE 0x400
#define AGREES_MIN 0.8
#define SPECIES_AGREES_MIN 0.95
#define SPECIES_COVERS_MIN 0.7
#define MAP_IN_ROM_MIN 0.4
#define IN_ROM_MARGIN 0.15
#define MOVED_IN_ROM_MIN 0.95 // a config moved onto a rebuild is that game's with this share of its names in the ROM
#define MOVED_COVERS_MIN 0.85 // ... and this share of the ROM's names its own, table by table

// ---- The Western charset (Gen3Text's table) and RomNames' loose form ----

static uint32_t charset[256]; // the letter each byte is, 0 = none
static int16_t norm[256];     // RomNames.norm: a byte's loose form, -1 = skipped
static bool word[256];        // RomNames.wordBytes: a match may not start right after one

static void utf8_into(uint32_t* t, int at, const char* s) {
    const unsigned char* p = (const unsigned char*) s;
    for (int i = at; *p; i++) {
        uint32_t c = *p++;
        if (c >= 0xF0) c = (c & 7) << 18 | (p[0] & 0x3Fu) << 12 | (p[1] & 0x3Fu) << 6 | (p[2] & 0x3Fu), p += 3;
        else if (c >= 0xE0) c = (c & 15) << 12 | (p[0] & 0x3Fu) << 6 | (p[1] & 0x3Fu), p += 2;
        else if (c >= 0xC0) c = (c & 31) << 6 | (p[0] & 0x3Fu), p += 1;
        if (c != ' ') t[i] = c;
    }
}

static uint32_t upper(uint32_t c) {
    if (c >= 'a' && c <= 'z') return c - 32;
    if (c >= 0xE0 && c <= 0xFE && c != 0xF7) return c - 32;
    if (c == 0x153) return 0x152; // œ
    return c;
}

static int byte_of(uint32_t c) {
    for (int b = 255; b >= 0; b--) // the last byte of a letter, as the app's westernRev keeps
        if (charset[b] == c) return b;
    return -1;
}

static void charset_init(void) {
    static bool done;
    if (done) return;
    done = true;
    uint32_t* t = charset;
    t[0x00] = ' ';
    t[0x1B] = 0xE9; // é
    for (int i = 0; i < 10; i++) t[0xA1 + i] = '0' + (uint32_t) i;
    t[0xAB] = '!', t[0xAC] = '?', t[0xAD] = '.', t[0xAE] = '-', t[0xB0] = 0x2026;
    t[0xB1] = 0x201C, t[0xB2] = 0x201D, t[0xB3] = 0x2018, t[0xB4] = 0x2019;
    t[0xB5] = 0x2642, t[0xB6] = 0x2640, t[0xB8] = ',', t[0xBA] = '/';
    for (int i = 0; i < 26; i++) t[0xBB + i] = 'A' + (uint32_t) i, t[0xD5 + i] = 'a' + (uint32_t) i;
    t[0xF0] = ':';
    t[0x2D] = '&', t[0x2E] = '+', t[0x5B] = '%', t[0x5C] = '(', t[0x5D] = ')', t[0x2A] = 0xB0, t[0x35] = '=', t[0x36] = ';';
    utf8_into(t, 0x01, "ÀÁÂÇÈÉÊËÌ ÎÏÒÓÔŒÙÚÛÑßàá çèéêëì îïòóôœùúûñ");
    t[0x2B] = 0xAA, t[0x51] = 0xBF, t[0x52] = 0xA1, t[0x5A] = 0xCD, t[0x68] = 0xE2, t[0x6F] = 0xED;
    t[0x85] = '<', t[0x86] = '>', t[0xAF] = 0xB7, t[0xB9] = 0xD7;
    utf8_into(t, 0xF1, "ÄÖÜäöü");
    for (int b = 0; b < 256; b++) {
        int u = t[b] ? byte_of(upper(t[b])) : -1;
        norm[b] = (int16_t) (u >= 0 ? u : b);
    }
    norm[0x1B] = norm[0x06] = 0xBF; // é, É: E
    norm[0xB6] = 0xC0;              // ♀: F
    norm[0xB5] = 0xC7;              // ♂: M
    norm[0x00] = norm[0xAE] = norm[0xAD] = norm[0xB4] = -1;
    for (int b = 0; b < 256; b++) word[b] = (b >= 0xBB && b <= 0xD4) || (b >= 0xA1 && b <= 0xAA);
}

// RomNames.key: [utf8] as the scan compares it; its length, -1 when it can't be compared.
static int key_of(const char* utf8, uint8_t* out) {
    const unsigned char* p = (const unsigned char*) utf8;
    bool letter = false;
    int n = 0;
    while (*p) {
        uint32_t c = *p++;
        if (c >= 0xF0) c = (c & 7) << 18 | (p[0] & 0x3Fu) << 12 | (p[1] & 0x3Fu) << 6 | (p[2] & 0x3Fu), p += 3;
        else if (c >= 0xE0) c = (c & 15) << 12 | (p[0] & 0x3Fu) << 6 | (p[1] & 0x3Fu), p += 2;
        else if (c >= 0xC0) c = (c & 31) << 6 | (p[0] & 0x3Fu), p += 1;
        if ((c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z') || (c >= 0xC0 && c <= 0x24F && c != 0xD7 && c != 0xF7)) letter = true;
        if (c == ' ' || c == '-' || c == '.' || c == '\'' || c == 0x2019 || c == 0x3000) continue;
        int b;
        if (c == 0xE9 || c == 0xC9) b = 0xBF;
        else if (c == 0x2640) b = 0xC0;
        else if (c == 0x2642) b = 0xC7;
        else if ((b = byte_of(c)) < 0) return -1;
        if (norm[b] < 0) continue;
        if (n >= KEY_MAX) return -1;
        out[n++] = (uint8_t) norm[b];
    }
    return letter && n >= MIN_LEN ? n : -1;
}

// ---- Every name a config may show, found in the ROM ----

struct key {
    uint8_t len, copies;
    uint8_t b[KEY_MAX];
    int at[MAX_COPIES]; // ROM offsets of its first copies
    int nextHead;       // the next key with the same first three bytes
    uint8_t found;      // bit per table: some config's name of that table, which the ROM holds
    int stamp;
};

struct entry { int id, key; };
struct list { struct entry* e; int n, cap; };

struct table { long base; int stride; bool ptr, ok; double agrees; };

struct cfit {
    struct list own[TABLES];
    bool mapFromRom;
    double covers[TABLES]; // -1 = none
    double inRom, mapInRom; // mapInRom -1 = none
    struct table loc[TABLES];
    bool more;
    int lastSpecies;
};

struct pd_be_text {
    const uint8_t* rom;
    size_t size;
    struct key* keys;
    int nkeys, capKeys;
    int* hash; // open addressing over keys, index + 1
    int hashCap;
    int n;
    const struct pd_candidate* ks[PD_BE_MAX];
    struct cfit fit[PD_BE_MAX];
    int foundCount[TABLES];
    struct { int at, key; }* byOffset; // every copy, by offset: RomNames.keyAt
    int byOffsetCount;
    uint32_t sites[PD_ES_COUNT];          // where the ROM's own code says its RAM globals are (pd_engine_sites.h)
    struct pd_config* moved[PD_BE_MAX];  // each config rebuilt onto them (NULL: it reads the ROM as it is, or can't move)
};

static uint32_t fnv(const uint8_t* b, int n) {
    uint32_t h = 2166136261u;
    for (int i = 0; i < n; i++) h = (h ^ b[i]) * 16777619u;
    return h;
}

static int key_find(const struct pd_be_text* t, const uint8_t* b, int n) {
    if (!t->hashCap) return -1;
    for (uint32_t i = fnv(b, n) & (uint32_t) (t->hashCap - 1);; i = (i + 1) & (uint32_t) (t->hashCap - 1)) {
        int k = t->hash[i];
        if (!k) return -1;
        const struct key* e = &t->keys[k - 1];
        if (e->len == n && !memcmp(e->b, b, (size_t) n)) return k - 1;
    }
}

static int key_add(struct pd_be_text* t, const uint8_t* b, int n) {
    int found = key_find(t, b, n);
    if (found >= 0) return found;
    if (t->nkeys * 2 >= t->hashCap) {
        int cap = t->hashCap ? t->hashCap * 2 : 1 << 16;
        int* h = calloc((size_t) cap, sizeof *h);
        if (!h) return -1;
        for (int k = 0; k < t->nkeys; k++) {
            uint32_t i = fnv(t->keys[k].b, t->keys[k].len) & (uint32_t) (cap - 1);
            while (h[i]) i = (i + 1) & (uint32_t) (cap - 1);
            h[i] = k + 1;
        }
        free(t->hash);
        t->hash = h;
        t->hashCap = cap;
    }
    if (t->nkeys == t->capKeys) {
        int cap = t->capKeys ? t->capKeys * 2 : 4096;
        struct key* k = realloc(t->keys, (size_t) cap * sizeof *k);
        if (!k) return -1;
        t->keys = k;
        t->capKeys = cap;
    }
    struct key* e = &t->keys[t->nkeys];
    memset(e, 0, sizeof *e);
    e->len = (uint8_t) n;
    memcpy(e->b, b, (size_t) n);
    uint32_t i = fnv(b, n) & (uint32_t) (t->hashCap - 1);
    while (t->hash[i]) i = (i + 1) & (uint32_t) (t->hashCap - 1);
    t->hash[i] = ++t->nkeys;
    return t->nkeys - 1;
}

static void list_add(struct list* l, int id, int key) {
    if (l->n == l->cap) {
        int cap = l->cap ? l->cap * 2 : 256;
        struct entry* e = realloc(l->e, (size_t) cap * sizeof *e);
        if (!e) return;
        l->e = e;
        l->cap = cap;
    }
    l->e[l->n++] = (struct entry) {id, key};
}

static enum pd_game_kind kind_of(const struct pd_candidate* k) {
    return strstr(k->families, "BPR") || strstr(k->families, "PUV") ? PD_GAME_FIRERED : PD_GAME_EMERALD;
}

// [g] read as [k] (its config and kind, nothing set up from it): what its names and reads go through.
static void as_candidate(struct pd_game* out, const struct pd_game* g, const struct pd_candidate* k) {
    *out = *g;
    out->cfg = k->cfg;
    out->kind = kind_of(k);
    out->hackMaps = false;
    out->entry = NULL;
    out->picked = k;
}

static const char* name_at(const struct pd_game* tg, int table, int id, char* buf, size_t n) {
    const char* s;
    switch (table) {
    case 0:
        if (id == PD_SPECIES_EGG) return NULL;
        s = pd_species_name(tg, id, buf, n);
        return s && *s && *s != '#' ? s : NULL;
    case 1:
        s = pd_move_name(tg, id, buf, n);
        return s && *s && strncmp(s, "MOVE#", 5) && strcmp(s, "-") ? s : NULL;
    case 2:
        s = pd_item_name(tg, id);
        return s && *s ? s : NULL;
    default:
        s = pd_mapsec_name(tg, id);
        return s && *s ? s : NULL;
    }
}

// BestEffort.tableEntries: the names [k] would show, by table and id (map sections not for a hack whose map is read
// from its ROM).
static void entries_of(struct pd_be_text* t, struct cfit* f, const struct pd_game* g, const struct pd_candidate* k) {
    struct pd_game tg;
    as_candidate(&tg, g, k);
    const struct pd_text* tx = k->cfg ? k->cfg->text : NULL;
    f->mapFromRom = (strstr(k->families, "BPR") && strcmp(k->game, "FIRERED")) || (tx && tx->mapsecsRom);
    int counts[TABLES] = {
        tx && tx->species ? tx->speciesCount : pd_species_names_count,
        tx && tx->moves ? tx->movesCount : pd_moves_count,
        tx && tx->items ? tx->itemsCount : tg.kind == PD_GAME_EMERALD ? pd_item_names_emerald_count : pd_item_names_firered_count,
        f->mapFromRom ? 0 : tx && tx->mapsecs ? tx->mapsecsCount : tg.kind == PD_GAME_EMERALD ? pd_mapsec_emerald_count : pd_mapsec_firered_count,
    };
    char buf[96];
    uint8_t kb[KEY_MAX];
    for (int table = 0; table < TABLES; table++) {
        for (int id = table == 3 ? 0 : 1; id < counts[table]; id++) {
            const char* name = name_at(&tg, table, id, buf, sizeof buf);
            int n = name ? key_of(name, kb) : -1;
            if (n < 0) continue;
            int key = key_add(t, kb, n);
            if (key >= 0) list_add(&f->own[table], id, key);
        }
    }
}

// RomNames.scanAs: one pass, every key at once (by its first three bytes).
static void scan(struct pd_be_text* t) {
    uint64_t* bits = calloc((1u << 24) / 64, sizeof *bits);
    int* heads = malloc((size_t) t->hashCap * sizeof *heads);
    if (!bits || !heads) {
        free(bits);
        free(heads);
        return;
    }
    // Buckets by head: a small hash of heads into the keys' chains.
    int hc = t->hashCap;
    uint32_t* headOf = calloc((size_t) hc, sizeof *headOf);
    for (int i = 0; i < hc; i++) heads[i] = -1;
    int maxLen = 0;
    for (int k = 0; k < t->nkeys; k++) {
        struct key* e = &t->keys[k];
        uint32_t h = (uint32_t) e->b[0] << 16 | (uint32_t) e->b[1] << 8 | e->b[2];
        bits[h >> 6] |= 1ull << (h & 63);
        uint32_t i = (h * 2654435761u) & (uint32_t) (hc - 1);
        while (heads[i] >= 0 && headOf[i] != h) i = (i + 1) & (uint32_t) (hc - 1);
        headOf[i] = h;
        e->nextHead = heads[i];
        heads[i] = k;
        if (e->len > maxLen) maxLen = e->len;
    }
    int* f = malloc((CHUNK + 4 * KEY_MAX + 8) * sizeof *f);
    int* rawAt = malloc((CHUNK + 4 * KEY_MAX + 8) * sizeof *rawAt);
    bool* gap = malloc(CHUNK + 4 * KEY_MAX + 8);
    if (!f || !rawAt || !gap) goto done;
    int prev = 0xFF;
    for (size_t off = 0; off < t->size;) {
        int len = (int) (t->size - off < CHUNK ? t->size - off : CHUNK);
        int tail = (int) (t->size - off - (size_t) len < (size_t) (4 * maxLen + 8) ? t->size - off - (size_t) len : (size_t) (4 * maxLen + 8));
        const uint8_t* raw = t->rom + off;
        pk_rom_touch(raw, (size_t) (len + tail));
        int n = 0, starts = 0;
        bool skipped = false;
        for (int j = 0; j < len + tail; j++) {
            int v = norm[raw[j]];
            if (v >= 0) gap[n] = skipped, rawAt[n] = j, f[n++] = v, skipped = false;
            else skipped = true;
            if (j == len - 1) starts = n;
        }
        for (int i = 0; i < starts; i++) {
            int before = i == 0 ? prev : f[i - 1];
            if ((!gap[i] && word[before]) || i + MIN_LEN > n) continue;
            uint32_t h = (uint32_t) f[i] << 16 | (uint32_t) f[i + 1] << 8 | (uint32_t) f[i + 2];
            if (!(bits[h >> 6] >> (h & 63) & 1)) continue;
            uint32_t s = (h * 2654435761u) & (uint32_t) (hc - 1);
            while (heads[s] >= 0 && headOf[s] != h) s = (s + 1) & (uint32_t) (hc - 1);
            for (int k = heads[s]; k >= 0; k = t->keys[k].nextHead) {
                struct key* e = &t->keys[k];
                int end = i + e->len;
                if (end >= n || f[end] != 0xFF || e->copies >= MAX_COPIES) continue;
                int q = MIN_LEN;
                while (q < e->len && f[i + q] == e->b[q]) q++;
                if (q == e->len) e->at[e->copies++] = (int) off + rawAt[i];
            }
        }
        if (starts > 0) prev = f[starts - 1];
        off += (size_t) len;
    }
done:
    free(f);
    free(rawAt);
    free(gap);
    free(bits);
    free(heads);
    free(headOf);
}

// ---- Name tables (RomNameTables) ----

static long table_string(const struct pd_be_text* t, const struct table* tb, int id) {
    long at = tb->base + (long) id * tb->stride;
    if (at < 0 || at + 4 > (long) t->size) return -1;
    if (!tb->ptr) return at;
    const uint8_t* b = t->rom + at;
    pk_rom_touch(b, 4);
    long p = (long) ((uint32_t) b[0] | (uint32_t) b[1] << 8 | (uint32_t) b[2] << 16 | (uint32_t) b[3] << 24) - 0x08000000L;
    return p >= 0 && p < (long) t->size ? p : -1;
}

// RomNames.readsAt: the string at [off] reads as [key], then 0xFF.
static bool reads_at(const struct pd_be_text* t, long off, const struct key* key) {
    int k = 0;
    if (off >= 0 && off < (long) t->size) pk_rom_touch(t->rom + off, (size_t) key->len * 2 + 4);
    for (long i = off; i < (long) t->size && i < off + key->len * 2 + 4; i++) {
        int v = norm[t->rom[i]];
        if (v < 0) continue;
        if (k == key->len) return v == 0xFF;
        if (v != key->b[k]) return false;
        k++;
    }
    return false;
}

static bool table_reads(const struct pd_be_text* t, const struct table* tb, int id, int key) {
    long s = table_string(t, tb, id);
    return s >= 0 && reads_at(t, s, &t->keys[key]);
}

struct pointers { int* target; int* count; int (*from)[16]; int n; };

static const int* pointers_to(const struct pointers* p, int target, int* n) {
    int lo = 0, hi = p->n - 1;
    while (lo <= hi) {
        int mid = (lo + hi) / 2;
        if (p->target[mid] == target) {
            *n = p->count[mid];
            return p->from[mid];
        }
        if (p->target[mid] < target) lo = mid + 1;
        else hi = mid - 1;
    }
    *n = 0;
    return NULL;
}

// The positions a name's table entry may be at: its copies (inline), or the words pointing at them.
static int positions(const struct pd_be_text* t, int key, const struct pointers* p, int* out, int cap) {
    const struct key* e = &t->keys[key];
    int n = 0;
    for (int c = 0; c < e->copies && n < cap; c++) {
        if (!p) {
            out[n++] = e->at[c];
            continue;
        }
        int m;
        const int* from = pointers_to(p, e->at[c], &m);
        for (int i = 0; i < m && n < cap; i++) out[n++] = from[i];
    }
    return n;
}

struct vote { long k; int count; };

static int cmp_votes(const void* a, const void* b) {
    const struct vote *x = a, *y = b;
    return y->count - x->count;
}

// RomNameTables.locate: base and stride voted for by pairs of the first names' copies, checked on a spread of the rest.
static struct table locate(const struct pd_be_text* t, const struct entry* present, int n, const struct pointers* p) {
    struct table none = {0};
    if (n < 6) return none;
    int anchors = n < ANCHORS ? n : ANCHORS;
    static struct vote votes[4096];
    int nv = 0;
    int pa[128], pb[128];
    for (int i = 0; i < anchors; i++) {
        int na = positions(t, present[i].key, p, pa, 128);
        for (int j = i + 1; j < anchors; j++) {
            int did = present[j].id - present[i].id;
            if (did <= 0) continue;
            int nb = positions(t, present[j].key, p, pb, 128);
            for (int x = 0; x < na; x++)
                for (int y = 0; y < nb; y++) {
                    int d = pb[y] - pa[x];
                    if (d <= 0 || d % did) continue;
                    int s = d / did;
                    if (s < 4 || s > MAX_STRIDE) continue;
                    long base = pa[x] - (long) present[i].id * s;
                    if (base < 0) continue;
                    long k = base * (MAX_STRIDE + 1) + s;
                    int v = 0;
                    while (v < nv && votes[v].k != k) v++;
                    if (v == nv) {
                        if (nv == (int) (sizeof votes / sizeof votes[0])) continue;
                        votes[nv++] = (struct vote) {k, 0};
                    }
                    votes[v].count++;
                }
        }
    }
    qsort(votes, (size_t) nv, sizeof *votes, cmp_votes);
    struct table best = none;
    for (int v = 0; v < nv && v < 3 && votes[v].count >= 2; v++) {
        struct table tb = {votes[v].k / (MAX_STRIDE + 1), (int) (votes[v].k % (MAX_STRIDE + 1)), p != NULL, false, 0};
        int samples = n <= SAMPLE ? n : SAMPLE, ok = 0;
        for (int s = 0; s < samples; s++) {
            const struct entry* e = &present[n <= SAMPLE ? s : s * (n - 1) / (SAMPLE - 1)];
            if (table_reads(t, &tb, e->id, e->key)) ok++;
        }
        tb.agrees = (double) ok / samples;
        if (tb.agrees > best.agrees) best = tb;
    }
    best.ok = best.agrees >= AGREES_MIN;
    return best.ok ? best : none;
}

static int cmp_int(const void* a, const void* b) {
    int x = *(const int*) a, y = *(const int*) b;
    return (x > y) - (x < y);
}

// RomNameTables.pointersTo: every aligned ROM word pointing at one of the targets.
static void find_pointers(const struct pd_be_text* t, int* targets, int nt, struct pointers* p) {
    qsort(targets, (size_t) nt, sizeof *targets, cmp_int);
    int u = 0;
    for (int i = 0; i < nt; i++)
        if (!u || targets[u - 1] != targets[i]) targets[u++] = targets[i];
    p->target = targets;
    p->n = u;
    p->count = calloc((size_t) (u ? u : 1), sizeof *p->count);
    p->from = calloc((size_t) (u ? u : 1), sizeof *p->from);
    if (!p->count || !p->from) {
        p->n = 0;
        return;
    }
    for (size_t i = 0; i + 4 <= t->size; i += 4) {
        pk_rom_walk(t->rom, t->size, i, 4);
        const uint8_t* b = t->rom + i;
        if (b[3] != 0x08 && b[3] != 0x09) continue;
        int v = (int) ((uint32_t) b[0] | (uint32_t) b[1] << 8 | (uint32_t) b[2] << 16 | (uint32_t) (b[3] - 0x08) << 24);
        int lo = 0, hi = u - 1;
        while (lo <= hi) {
            int mid = (lo + hi) / 2;
            if (targets[mid] == v) {
                if (p->count[mid] < 16) p->from[mid][p->count[mid]++] = (int) i;
                break;
            }
            if (targets[mid] < v) lo = mid + 1;
            else hi = mid - 1;
        }
    }
}

// The entries of [l] whose names the ROM holds, by id (RomNameTables.present).
static int present_of(const struct pd_be_text* t, const struct list* l, struct entry* out) {
    int n = 0;
    for (int i = 0; i < l->n; i++)
        if (t->keys[l->e[i].key].copies) out[n++] = l->e[i];
    return n;
}

static int cmp_offset(const void* a, const void* b) {
    const int* x = a;
    const int* y = b;
    return (x[0] > y[0]) - (x[0] < y[0]);
}

static int key_at(const struct pd_be_text* t, long off) {
    int lo = 0, hi = t->byOffsetCount - 1;
    while (lo <= hi) {
        int mid = (lo + hi) / 2;
        if (t->byOffset[mid].at == off) return t->byOffset[mid].key;
        if (t->byOffset[mid].at < off) lo = mid + 1;
        else hi = mid - 1;
    }
    return -1;
}

struct pd_be_text* pd_be_text_build(const struct pd_game* g, const struct pd_candidate* const* ks, int n) {
    if (!g->rom || g->romSize < 0x1000 || n <= 0 || g->language == 'J') return NULL;
    charset_init();
    struct pd_be_text* t = calloc(1, sizeof *t);
    if (!t) return NULL;
    t->rom = g->rom;
    t->size = g->romSize;
    t->n = n > PD_BE_MAX ? PD_BE_MAX : n;
    for (int i = 0; i < t->n; i++) {
        t->ks[i] = ks[i];
        entries_of(t, &t->fit[i], g, ks[i]);
    }
    if (!t->nkeys) {
        pd_be_text_free(t);
        return NULL;
    }
    scan(t);
    int copies = 0;
    for (int k = 0; k < t->nkeys; k++) copies += t->keys[k].copies;
    t->byOffset = malloc((size_t) (copies ? copies : 1) * sizeof *t->byOffset);
    for (int k = 0; t->byOffset && k < t->nkeys; k++)
        for (int c = 0; c < t->keys[k].copies; c++) t->byOffset[t->byOffsetCount].at = t->keys[k].at[c], t->byOffset[t->byOffsetCount++].key = k;
    if (t->byOffset) qsort(t->byOffset, (size_t) t->byOffsetCount, sizeof *t->byOffset, cmp_offset);

    // The ROM's names per table: every config's names of that table the ROM holds.
    for (int i = 0; i < t->n; i++)
        for (int tb = 0; tb < TABLES; tb++)
            for (int e = 0; e < t->fit[i].own[tb].n; e++) {
                struct key* k = &t->keys[t->fit[i].own[tb].e[e].key];
                if (k->copies && !(k->found & 1 << tb)) k->found |= (uint8_t) (1 << tb), t->foundCount[tb]++;
            }

    // Tables: inline first, then one pass for pointer tables over every table not found.
    int maxOwn = 1;
    for (int i = 0; i < t->n; i++)
        for (int tb = 0; tb < TABLES; tb++)
            if (t->fit[i].own[tb].n > maxOwn) maxOwn = t->fit[i].own[tb].n;
    struct entry* present = malloc((size_t) maxOwn * sizeof *present);
    int* targets = malloc((size_t) t->n * TABLES * ANCHORS * MAX_COPIES * sizeof *targets);
    int nt = 0;
    bool missing[PD_BE_MAX][TABLES] = {{false}};
    for (int i = 0; present && targets && i < t->n; i++)
        for (int tb = 0; tb < TABLES; tb++) {
            int np = present_of(t, &t->fit[i].own[tb], present);
            // The same list as a config before it (every retail config shares its names): its table.
            int same = -1;
            for (int j = 0; j < i && same < 0; j++)
                if (t->fit[j].own[tb].n == t->fit[i].own[tb].n &&
                    !memcmp(t->fit[j].own[tb].e, t->fit[i].own[tb].e, (size_t) t->fit[i].own[tb].n * sizeof *present))
                    same = j;
            if (same >= 0) {
                t->fit[i].loc[tb] = t->fit[same].loc[tb];
                missing[i][tb] = missing[same][tb];
                continue;
            }
            t->fit[i].loc[tb] = locate(t, present, np, NULL);
            if (!t->fit[i].loc[tb].ok && np >= 6) {
                missing[i][tb] = true;
                for (int a = 0; a < np && a < ANCHORS; a++)
                    for (int c = 0; c < t->keys[present[a].key].copies; c++) targets[nt++] = t->keys[present[a].key].at[c];
            }
        }
    if (nt && present) {
        struct pointers p = {0};
        find_pointers(t, targets, nt, &p);
        for (int i = 0; i < t->n; i++)
            for (int tb = 0; tb < TABLES; tb++) {
                if (!missing[i][tb]) continue;
                int np = present_of(t, &t->fit[i].own[tb], present);
                t->fit[i].loc[tb] = locate(t, present, np, &p);
            }
        free(p.count);
        free(p.from);
    }
    free(targets);
    free(present);

    // Each config's text fit (BestEffort.TextFit).
    for (int i = 0; i < t->n; i++) {
        struct cfit* f = &t->fit[i];
        f->inRom = -1;
        f->mapInRom = -1;
        for (int tb = 0; tb < TABLES; tb++) {
            f->covers[tb] = -1;
            const struct list* own = &f->own[tb];
            int stamp = i * TABLES + tb + 1, held = 0;
            for (int e = 0; e < own->n; e++) {
                struct key* k = &t->keys[own->e[e].key];
                k->stamp = stamp;
                if (k->copies) held++;
            }
            if (own->n && t->foundCount[tb] >= 10) {
                int known = 0;
                for (int k = 0; k < t->nkeys; k++) known += (t->keys[k].found >> tb & 1) && t->keys[k].stamp == stamp;
                f->covers[tb] = (double) known / t->foundCount[tb];
            }
            if (own->n >= 10) {
                double share = (double) held / own->n;
                if (f->inRom < 0 || share < f->inRom) f->inRom = share;
                if (tb == 3) f->mapInRom = share;
            }
        }
        if (f->inRom < 0) f->inRom = 0;
        // Past its last species, names it doesn't have (a bigger game: forms reuse their species' names).
        const struct list* sp = &f->own[0];
        f->lastSpecies = 0;
        for (int e = 0; e < sp->n; e++) {
            if (sp->e[e].id > f->lastSpecies) f->lastSpecies = sp->e[e].id;
            t->keys[sp->e[e].key].stamp = -(i + 1);
        }
        if (f->loc[0].ok) {
            int extra = 0;
            for (int id = f->lastSpecies + 1; id <= f->lastSpecies + 6; id++) {
                long at = table_string(t, &f->loc[0], id);
                int k = at >= 0 ? key_at(t, at) : -1;
                if (k >= 0 && t->keys[k].stamp != -(i + 1)) extra++;
            }
            f->more = extra >= 3;
        }
    }
    // A rebuild of a candidate's game (its code loads the globals elsewhere) is read where they are now.
    if (pd_engine_sites_find(t->rom, t->size, t->sites)) {
        struct pd_config m;
        for (int i = 0; i < t->n; i++)
            if (pd_engine_sites_move(t->ks[i]->cfg, t->sites, &m) && (t->moved[i] = malloc(sizeof m))) *t->moved[i] = m;
    }
    return t;
}

const struct pd_config* pd_be_moved(const struct pd_be_text* t, const struct pd_candidate* k) {
    for (int i = 0; t && i < t->n; i++)
        if (t->ks[i] == k) return t->moved[i];
    return NULL;
}

void pd_be_text_free(struct pd_be_text* t) {
    if (!t) return;
    for (int i = 0; i < t->n; i++) {
        for (int tb = 0; tb < TABLES; tb++) free(t->fit[i].own[tb].e);
        free(t->moved[i]);
    }
    free(t->keys);
    free(t->hash);
    free(t->byOffset);
    free(t);
}

// ---- The ROM-side parts (BestEffort.Part): a config's tables where it says they are in this ROM ----

static uint32_t rd32(const uint8_t* b) {
    return (uint32_t) b[0] | (uint32_t) b[1] << 8 | (uint32_t) b[2] << 16 | (uint32_t) b[3] << 24;
}

static const uint8_t* rom_at(const struct pd_game* g, uint32_t addr, size_t len) {
    if (addr < 0x08000000u) return NULL;
    size_t off = addr - 0x08000000u;
    if (off + len > g->romSize) return NULL;
    pk_rom_touch(g->rom + off, len);
    return g->rom + off;
}

// monIconHolds: the species' icon tiles and palette are real (a palette with no high bits, a frame neither blank nor full).
static bool mon_icon_holds(const struct pd_game* g, const struct pd_config* c, int species) {
    int stride = c->monIconStride ? c->monIconStride : 4;
    const uint8_t* e = rom_at(g, c->monIconTable + (uint32_t) species * (uint32_t) stride, 4);
    if (!e) return false;
    uint32_t tiles = rd32(e), pal;
    if (c->monIconPalettes) {
        int palStride = c->monIconPalStride ? c->monIconPalStride : stride;
        const uint8_t* q = rom_at(g, c->monIconPalettes + (uint32_t) species * (uint32_t) palStride, 4);
        if (!q) return false;
        pal = rd32(q);
    } else {
        int idxStride = c->monPalIdxStride ? c->monPalIdxStride : 1, mask = c->monPalIdxMask ? c->monPalIdxMask : 0xFF;
        const uint8_t* q = rom_at(g, c->monIconPaletteIndices + (uint32_t) species * (uint32_t) idxStride, 1);
        const uint8_t* t = q ? rom_at(g, c->monIconPaletteTable + (uint32_t) (*q & mask) * 8u, 4) : NULL;
        if (!t) return false;
        pal = rd32(t);
    }
    const uint8_t* frame = rom_at(g, tiles, 512);
    const uint8_t* p = rom_at(g, pal, 32);
    if (!frame || !p) return false;
    for (int i = 0; i < 16; i++)
        if (p[i * 2 + 1] & 0x80) return false;
    int clear = 0;
    for (int i = 0; i < 512; i++) clear += !(frame[i] & 0x0F) + !(frame[i] & 0xF0);
    return clear >= 256 && clear < 1024;
}

// itemIconHolds: tiles (and a compressed palette) start as LZ77 / smol data.
static bool item_icon_holds(const struct pd_game* g, const struct pd_config* c, int item) {
    int extra = item - c->extraItemFirst;
    const uint8_t* e = c->extraItemIconTable && extra >= 0 && extra < c->extraItemCount
        ? rom_at(g, c->extraItemIconTable + (uint32_t) extra * (uint32_t) c->extraItemStride, 8)
        : rom_at(g, c->itemIconTable + (uint32_t) item * (uint32_t) (c->itemIconStride ? c->itemIconStride : 8), 8);
    if (!e) return false;
    const uint8_t* tiles = rom_at(g, rd32(e), 8);
    const uint8_t* pal = rom_at(g, rd32(e + 4), 8);
    if (!tiles || !pal) return false;
    if (tiles[0] != 0x10 && !pd_is_smol(tiles, 8)) return false;
    return !c->itemPalCompressed || pal[0] == 0x10;
}

// RomItemText.matchesRom: items 1..8 carry their own ids where the records hold them.
static bool item_text_holds(const struct pd_game* g, const struct pd_item_descs* t) {
    if (t->idOff < 0) return true;
    for (int k = 1; k <= 8; k++) {
        const uint8_t* b = rom_at(g, t->base + (uint32_t) (t->stride * k + t->idOff), 2);
        if (!b || (b[0] | b[1] << 8) != k) return false;
    }
    return true;
}

// How many of [tg]'s ROM-side parts don't hold here (the app's Fit.off). [species] / [items]:
// what the party and bag would show (else the first few ids).
static void parts_off(struct pd_be_fit* r, const struct pd_game* tg, const int* species, int ns, const int* items, int ni) {
    const struct pd_config* c = tg->cfg;
    enum { DEX = 1, GUIDE = 2, ITEM_TEXT = 4, MON_ICONS = 8, ITEM_ICONS = 16 };
    unsigned off = 0, has = 0;
#define PART(BIT, PRESENT, HOLDS) do { if (PRESENT) { has |= (BIT); if (!(HOLDS)) off |= (BIT); } } while (0)
    const int dex = pd_dex_rom_check(tg); // below 0 = it has none
    PART(DEX, dex >= 0, dex);
    PART(GUIDE, c->trainers && c->probeName, pd_guide_rom_ok(tg));
    PART(ITEM_TEXT, c->itemDescs, item_text_holds(tg, c->itemDescs));
    if (c->monIconTable && !c->monIconPacked && !c->monIconRecord) {
        static const int FIRST[] = {1, 4, 7, 25};
        bool ok = true;
        for (int i = 0; ok && i < (ns ? ns : 4); i++) ok = mon_icon_holds(tg, c, ns ? species[i] : FIRST[i]);
        PART(MON_ICONS, true, ok);
    }
    if (c->itemIconTable) {
        bool ok = true;
        for (int i = 0; ok && i < ni + 4; i++) ok = item_icon_holds(tg, c, i < ni ? items[i] : i - ni + 1);
        PART(ITEM_ICONS, true, ok);
    }
#undef PART
    r->offParts = off;
    r->hasParts = has;
    r->off = __builtin_popcount(off);
}

// ---- The running game through each config ----

// The app's Candidate.strict, for the configs listed with it (the rows before them are still matched without): one whose
// engine or sibling build reads just as well is used quietly only with (nearly) all its own names in the ROM.
static bool strict(const struct pd_candidate* k) {
    static const char* const IDS[] = {"CRYSTAL_ADVANCE_REDUX", "EPSILON_EMERALD_V1_0_3", "EPSILON_EMERALD_V1_0_5", "LIGHT_PLATINUM",
                                      "LIGHT_PLATINUM_B", "LIGHT_PLATINUM_ORIGINAL"};
    for (size_t i = 0; i < sizeof IDS / sizeof *IDS; i++)
        if (!strcmp(IDS[i], k->id)) return true;
    return false;
}

// Fit.ownGame: moved onto the ROM, a config is still its game only when the ROM holds (nearly) all of its own names and
// it knows (nearly) all of the ROM's, table by table: any config of the engine reads a party once moved, and another
// game's would bring its own map, look and guide along.
static bool own_game(const struct pd_candidate* k, const struct cfit* f, bool moved) {
    if (!moved) return !strict(k) || f->inRom >= MOVED_IN_ROM_MIN;
    double covers = -1;
    for (int tb = 0; tb < TABLES; tb++)
        if (f->covers[tb] >= 0 && (covers < 0 || f->covers[tb] < covers)) covers = f->covers[tb];
    return f->inRom >= MOVED_IN_ROM_MIN && (covers < 0 ? 0 : covers) >= MOVED_COVERS_MIN;
}

static bool names_hold(const struct cfit* f) {
    bool speciesHold = f->loc[0].ok && f->loc[0].agrees >= SPECIES_AGREES_MIN && !f->more;
    double covers = f->covers[0] < 0 ? 0 : f->covers[0];
    return speciesHold && covers >= SPECIES_COVERS_MIN && (f->mapFromRom || f->loc[3].ok || f->mapInRom >= MAP_IN_ROM_MIN);
}

// BestEffort.shownCheck: each name at its own id in the ROM's table when one was found, else anywhere in the ROM.
static void shown_check(const struct pd_be_text* t, const struct cfit* f, const struct pd_game* tg, const struct pd_snapshot* s,
                        int* good, int* of) {
    char buf[96];
    uint8_t kb[KEY_MAX];
    *good = *of = 0;
#define CHECK(TABLE, ID)                                                                                                     \
    do {                                                                                                                     \
        const char* nmName = name_at(tg, (TABLE), (ID), buf, sizeof buf);                                                      \
        if (!nmName) { (*of)++; break; }                                                                                      \
        int kn = key_of(nmName, kb);                                                                                         \
        if (kn < 0) break;                                                                                                   \
        (*of)++;                                                                                                             \
        int key = key_find(t, kb, kn);                                                                                       \
        if (key < 0) break;                                                                                                  \
        if (f->loc[(TABLE)].ok ? table_reads(t, &f->loc[(TABLE)], (ID), key) : t->keys[key].copies > 0) (*good)++;         \
    } while (0)
    int moves[PD_PARTY_SIZE * PD_NUM_MOVES], nm = 0;
    for (int i = 0; i < s->partyCount; i++) {
        const struct pd_mon* m = &s->party[i];
        if (m->egg || m->species == PD_SPECIES_EGG) continue;
        CHECK(0, m->species);
        for (int j = 0; j < PD_NUM_MOVES; j++) {
            int mv = m->moves[j];
            bool seen = mv == 0;
            for (int q = 0; q < nm && !seen; q++) seen = moves[q] == mv;
            if (!seen) moves[nm++] = mv;
        }
    }
    for (int q = 0; q < nm; q++) CHECK(1, moves[q]);
    int items[30], ni = 0;
    for (int p = 0; s->bagOk && p < PD_POCKET_COUNT; p++)
        for (int i = 0; i < s->bag[p].count && ni < 30; i++) {
            int id = s->bag[p].items[i].id;
            bool seen = id == 0;
            for (int q = 0; q < ni && !seen; q++) seen = items[q] == id;
            if (!seen) items[ni++] = id;
        }
    for (int q = 0; q < ni; q++) CHECK(2, items[q]);
    if (!f->mapFromRom && name_at(tg, 3, s->mapsec, buf, sizeof buf)) CHECK(3, s->mapsec);
#undef CHECK
}

static int index_of(const struct pd_be_text* t, const struct pd_candidate* k) {
    for (int i = 0; i < t->n; i++)
        if (t->ks[i] == k) return i;
    return -1;
}

static const struct pd_be_text* sortText;

static double shown_share(const struct pd_be_fit* f) {
    return f->shownOf > 0 ? (double) f->shown / f->shownOf : -1;
}

// Fit.reads: names that hold, or (no species table found at one place: Crystal Advance Redux's) its own names all in the ROM.
static bool reads(const struct pd_be_fit* r, const struct cfit* f) {
    return r->party && (r->namesHold || (!f->loc[0].ok && !r->moved && r->shownHolds && f->inRom >= MOVED_IN_ROM_MIN));
}

// BestEffort.evaluate's order.
static int cmp_fit(const void* a, const void* b) {
    const struct pd_be_fit *x = a, *y = b;
    const struct cfit *fx = &sortText->fit[index_of(sortText, x->k)], *fy = &sortText->fit[index_of(sortText, y->k)];
#define DESC(e1, e2) do { if ((e1) != (e2)) return (e1) ? -1 : 1; } while (0)
#define DESCD(v1, v2) do { if ((v1) != (v2)) return (v1) > (v2) ? -1 : 1; } while (0)
    DESC(x->sure, y->sure);
    DESC(reads(x, fx), reads(y, fy));
    // Read as it is before read as a rebuild (any config of the engine reads a party once moved).
    DESC(!(x->party && x->moved), !(y->party && y->moved));
    // Among those, the address-checked parts holding say "this very build".
    DESCD(reads(x, fx) ? -x->off : 0, reads(y, fy) ? -y->off : 0);
    DESC(x->party && x->shownHolds, y->party && y->shownHolds);
    DESCD(fx->covers[0] < 0 ? 0 : fx->covers[0], fy->covers[0] < 0 ? 0 : fy->covers[0]);
    // Before what it shows (the C side's own step): the retail configs' names are the games' spellings ("PARLYZ HEAL"), so a
    // hack edited in place confirms one more of them through retail's than through its own, whose names are its ROM's.
    DESCD(x->party && x->shownHolds ? x->inRom : -1, y->party && y->shownHolds ? y->inRom : -1);
    DESCD(shown_share(x), shown_share(y));
    DESC(x->namesHold, y->namesHold);
    DESCD(x->party ? x->partyCount : -1, y->party ? y->partyCount : -1);
    DESCD(x->inRom + (fx->mapInRom < 0 ? 0 : fx->mapInRom), y->inRom + (fy->mapInRom < 0 ? 0 : fy->mapInRom));
    // A later config is a newer build of the same game (SoulGold v1.2 after v1.1), but of two with the very same names (Unbound
    // and its translations, whose own names the C tables don't carry) the first is the one those names are; moved onto a
    // rebuild, the later build still (the nearer one).
    const struct pd_text *tx = x->k->cfg->text, *ty = y->k->cfg->text;
    bool sameNames = !x->moved && !y->moved && tx && ty && tx->species == ty->species && tx->moves == ty->moves && tx->items == ty->items &&
                     tx->mapsecs == ty->mapsecs;
    int ix = index_of(sortText, x->k), iy = index_of(sortText, y->k);
    return sameNames ? ix - iy : iy - ix;
#undef DESC
#undef DESCD
}

void pd_be_evaluate(const struct pd_be_text* t, const struct pd_game* g, pd_read_fn read, void* ctx, struct pd_be_verdict* out) {
    memset(out, 0, sizeof *out);
    out->sure = out->guess = -1;
    if (!t) return;
    static struct pd_snapshot snap;
    for (int i = 0; i < t->n; i++) {
        const struct pd_candidate* k = t->ks[i];
        const struct cfit* f = &t->fit[i];
        struct pd_be_fit* r = &out->fits[out->count++];
        r->k = k;
        r->cfg = t->moved[i] ? t->moved[i] : k->cfg;
        r->moved = t->moved[i] != NULL;
        r->ownGame = own_game(k, f, r->moved);
        r->namesHold = names_hold(f);
        r->mapKnown = f->mapFromRom || f->loc[3].ok;
        r->covers = f->covers[0] < 0 ? 0 : f->covers[0];
        r->inRom = f->inRom;
        struct pd_game tg;
        as_candidate(&tg, g, k);
        tg.cfg = r->cfg;
        r->party = pd_party_fits(r->cfg, read, ctx);
        if (!r->party) {
            parts_off(r, &tg, NULL, 0, NULL, 0);
            continue;
        }
        out->sawParty = true;
        pd_snapshot_read(&snap, &tg, read, ctx);
        int species[PD_PARTY_SIZE], ns = 0, items[20], ni = 0;
        for (int m = 0; m < snap.partyCount; m++)
            if (!snap.party[m].egg && snap.party[m].species != PD_SPECIES_EGG) species[ns++] = snap.party[m].species;
        for (int p = 0; snap.bagOk && p < PD_POCKET_COUNT; p++)
            for (int q = 0; q < snap.bag[p].count && ni < 20; q++)
                if (snap.bag[p].items[q].id) items[ni++] = snap.bag[p].items[q].id;
        parts_off(r, &tg, species, ns, items, ni);
        r->partyCount = snap.partyCount;
        shown_check(t, f, &tg, &snap, &r->shown, &r->shownOf);
        int slack = r->shownOf / 10 > 1 ? r->shownOf / 10 : 1;
        r->shownHolds = r->shownOf > 0 && r->shownOf - r->shown <= slack;
        r->sure = r->namesHold && r->shownHolds && r->ownGame;
    }
    sortText = t;
    qsort(out->fits, (size_t) out->count, sizeof *out->fits, cmp_fit);
    // Verdict.sure: the top SURE one, unless another game's is as sure (an engine sibling reading as well).
    if (out->count && out->fits[0].sure) {
        const struct pd_be_fit* top = &out->fits[0];
        bool rival = false;
        for (int i = 1; i < out->count && !rival; i++) {
            const struct pd_be_fit* o = &out->fits[i];
            // [top] is surely the game rather than [o]: more of its parts hold, or as many and clearly more of its names in the ROM.
            // One that reads the ROM as it is beats one moved onto it, never the other way. Only parts both have count: a config
            // without a DEX or a GUIDE (Super Dark Worship) can't have them off, which made it look the closer one.
            const unsigned both = top->hasParts & o->hasParts;
            const int topOff = __builtin_popcount(top->offParts & both), otherOff = __builtin_popcount(o->offParts & both);
            bool beats = top->moved != o->moved ? !top->moved
                         : topOff < otherOff || (topOff == otherOff && top->inRom >= o->inRom + IN_ROM_MARGIN);
            rival = o->sure && strcmp(o->k->game, top->k->game) && !beats;
        }
        if (!rival) out->sure = 0;
    }
    // Verdict.guess: the first config whose names and map table hold, when every such one is the same game.
    if (!out->sawParty) {
        int first = -1;
        for (int i = 0; i < out->count; i++) {
            const struct pd_be_fit* r = &out->fits[i];
            if (!r->namesHold || !r->mapKnown || !r->ownGame) continue;
            if (first < 0) {
                first = i;
            } else if (strcmp(r->k->game, out->fits[first].k->game)) {
                first = -1;
                break;
            }
        }
        out->guess = first;
    }
}

bool pd_be_likely(const struct pd_be_verdict* v, const struct pd_be_fit* f) {
    return f->namesHold && (f->party || !v->sawParty);
}
