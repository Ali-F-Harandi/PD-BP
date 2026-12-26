// PLAYER LOOK: PlayerLook.kt and LookArt (pd_player_look.h).
#include "pd_player_look.h"

#include "pd_mon_art.h"
#include "../../shared/src/commonMain/cpp/pk_rom_touch.h"

#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/stat.h>
#if defined(_WIN32) && !defined(mkdir)
#include <direct.h>
#define mkdir(path, mode) _mkdir(path) // Windows' takes no mode (the Windows cores; pd_win_compat.h's for armGBA)
#endif

enum {
    FR_NORMAL, FR_SURF_RUN, FR_BIKE, FR_ITEM, FR_FISH, FR_VS_SEEKER_BIKE,
    EM_WALKING, EM_RUNNING, EM_MACH_BIKE, EM_ACRO_BIKE, EM_SURFING, EM_FIELD_MOVE, EM_FISHING, EM_UNDERWATER, EM_WATERING,
    EM_DECORATING, RS_NORMAL, OW_PAL, OW_REFLECTION_PAL, UNDERWATER_PAL, BACK, BACK_PAL, FRONT, FRONT_PAL, MAP_HEAD, MAP_HEAD_PAL,
};

static const char* const PART_NAMES[PD_LOOK_PARTS] = {
    "fr_normal", "fr_surf_run", "fr_bike", "fr_item", "fr_fish", "fr_vs_seeker_bike",
    "em_walking", "em_running", "em_mach_bike", "em_acro_bike", "em_surfing", "em_field_move", "em_fishing", "em_underwater",
    "em_watering", "em_decorating", "rs_normal", "ow_pal", "ow_reflection_pal", "underwater_pal", "back", "back_pal", "front",
    "front_pal", "map_head", "map_head_pal",
};
// LookPart's frame size in tiles (w x h), 0 for palettes and pictures.
static const uint8_t PART_W[PD_LOOK_PARTS] = { 2, 2, 4, 2, 4, 4, 2, 2, 4, 4, 4, 4, 4, 4, 4, 2, 2, 0, 0, 0, 8, 0, 0, 0, 0, 0 };
static const uint8_t PART_H[PD_LOOK_PARTS] = { 4, 4, 4, 4, 4, 4, 4, 4, 4, 4, 4, 4, 4, 4, 4, 4, 4, 0, 0, 0, 8, 0, 0, 0, 0, 0 };
static int frame_bytes(int p) { return PART_W[p] * PART_H[p] * 32; }

// LookChar.
static const struct {
    int engine;
    bool female;
    int frontTag, backTag;
    const char *name, *label, *game;
} CHARS[PD_LOOK_CHARS] = {
    { PD_LOOK_FIRERED, false, 0x87, 0, "red", "RED", "FIRERED" },
    { PD_LOOK_FIRERED, true, 0x88, 1, "leaf", "LEAF", "LEAFGREEN" },
    { PD_LOOK_EMERALD, false, 0x47, 0, "brendan", "BRENDAN", "EMERALD" },
    { PD_LOOK_EMERALD, true, 0x48, 1, "may", "MAY", "EMERALD" },
    { PD_LOOK_RUBY, false, 0, 0, "rs_brendan", "BRENDAN", "RUBY" },
    { PD_LOOK_RUBY, true, 1, 1, "rs_may", "MAY", "SAPPHIRE" },
    { PD_LOOK_HNS, false, 0, 0, "gold", "GOLD", "HEART AND SOUL" },
    { PD_LOOK_HNS, true, 0, 0, "kris", "KRIS", "HEART AND SOUL" },
};

const char* pd_look_label(int c) { return c >= 0 && c < PD_LOOK_CHARS ? CHARS[c].label : ""; }
const char* pd_look_game(int c) { return c >= 0 && c < PD_LOOK_CHARS ? CHARS[c].game : ""; }

int pd_look_engine(const char* code) {
    if (!code) return PD_LOOK_NONE;
    if (!strncmp(code, "BPR", 3) || !strncmp(code, "BPG", 3)) return PD_LOOK_FIRERED;
    if (!strncmp(code, "BPE", 3)) return PD_LOOK_EMERALD;
    if (!strncmp(code, "AXV", 3) || !strncmp(code, "AXP", 3)) return PD_LOOK_RUBY;
    return PD_LOOK_NONE;
}

int pd_look_self(int engine, bool female) {
    for (int c = 0; c < PD_LOOK_CHARS; c++)
        if (CHARS[c].engine == engine && CHARS[c].female == female) return c;
    return -1;
}

static int counterpart(int c) { return pd_look_self(CHARS[c].engine, !CHARS[c].female); }
static int ow_tag(int c) { return CHARS[c].female ? 0x1110 : 0x1100; }
static bool has_rival(int engine) { return engine == PD_LOOK_EMERALD || engine == PD_LOOK_RUBY; }
static bool has_sig(int c, int p) { return pd_look_sigs[c][p].size > 0; }

static uint32_t le32(const uint8_t* p) { return (uint32_t) p[0] | (uint32_t) p[1] << 8 | (uint32_t) p[2] << 16 | (uint32_t) p[3] << 24; }
static uint16_t le16(const uint8_t* p) { return (uint16_t) (p[0] | p[1] << 8); }
static void put32(uint8_t* p, uint32_t v) {
    for (int i = 0; i < 4; i++) p[i] = (uint8_t) (v >> (8 * i));
}

// ---- the scan ----

#define HITS_CAP 128
struct ref {
    uint32_t at, target;
    uint16_t half0, half1;
};
struct pd_look_scan {
    const uint8_t* rom;
    size_t size, free;
    long hits[PD_LOOK_CHARS][PD_LOOK_PARTS][HITS_CAP];
    int nhits[PD_LOOK_CHARS][PD_LOOK_PARTS];
    struct ref* refs;
    int nrefs;
    unsigned chars;
};

static int cmp_long(const void* a, const void* b) {
    const long x = *(const long*) a, y = *(const long*) b;
    return x < y ? -1 : x > y;
}

// The graphics alone, at most [cap] copies of each, and which heroes are whole: no refs, no tail.
static struct pd_look_scan* scan_graphics(const uint8_t* rom, size_t size, int cap) {
    if (!rom || size < 16) return NULL;
    struct pd_look_scan* s = calloc(1, sizeof *s);
    if (!s) return NULL;
    s->rom = rom;
    s->size = size;
    const struct pd_blob_sig* sigs[PD_LOOK_CHARS * PD_LOOK_PARTS];
    long* at[PD_LOOK_CHARS * PD_LOOK_PARTS];
    int count[PD_LOOK_CHARS * PD_LOOK_PARTS];
    for (int c = 0; c < PD_LOOK_CHARS; c++)
        for (int p = 0; p < PD_LOOK_PARTS; p++) {
            sigs[c * PD_LOOK_PARTS + p] = &pd_look_sigs[c][p];
            at[c * PD_LOOK_PARTS + p] = s->hits[c][p];
        }
    if (!pd_romart_find_all(rom, size, sigs, PD_LOOK_CHARS * PD_LOOK_PARTS, at, count, cap) && !pd_romart_stop) {
        free(s);
        return NULL;
    }
    for (int c = 0; c < PD_LOOK_CHARS; c++) {
        bool whole = true;
        for (int p = 0; p < PD_LOOK_PARTS; p++) {
            s->nhits[c][p] = count[c * PD_LOOK_PARTS + p];
            if (has_sig(c, p) && !s->nhits[c][p]) whole = false;
        }
        if (whole) s->chars |= 1u << c;
    }
    return s;
}

struct pd_look_scan* pd_look_scan_rom(const uint8_t* rom, size_t size) {
    struct pd_look_scan* s = scan_graphics(rom, size, HITS_CAP);
    if (!s) return NULL;
    int ntargets = 0;
    for (int c = 0; c < PD_LOOK_CHARS; c++)
        for (int p = 0; p < PD_LOOK_PARTS; p++) ntargets += s->nhits[c][p];
    // The words pointing at a graphic: palette table entries ({ptr, tag}), picture tables ({ptr, size, tag}), pools.
    long* targets = malloc(sizeof *targets * (size_t) (ntargets + 1));
    int nt = 0;
    for (int c = 0; targets && c < PD_LOOK_CHARS; c++)
        for (int p = 0; p < PD_LOOK_PARTS; p++)
            for (int i = 0; i < s->nhits[c][p]; i++) targets[nt++] = s->hits[c][p][i];
    if (targets && nt) {
        qsort(targets, (size_t) nt, sizeof *targets, cmp_long);
        int cap = 0;
        for (size_t o = 0; o + 8 <= size; o += 4) {
            pk_rom_walk(rom, size, o, 8);
            const uint32_t w = le32(rom + o);
            if (w >> 25 != 4) continue;
            const long off = (long) (w - 0x08000000u);
            if (!bsearch(&off, targets, (size_t) nt, sizeof *targets, cmp_long)) continue;
            if (s->nrefs == cap) {
                cap = cap ? cap * 2 : 256;
                struct ref* r = realloc(s->refs, sizeof *r * (size_t) cap);
                if (!r) break;
                s->refs = r;
            }
            s->refs[s->nrefs++] = (struct ref) { (uint32_t) o, (uint32_t) off, le16(rom + o + 4), le16(rom + o + 6) };
        }
    }
    free(targets);
    size_t end = size;
    for (; end > 0; end--) {
        if (end == size || !(end & (PK_ROM_PIECE - 1))) pk_rom_touch(rom + (end - 1), 1);
        if (rom[end - 1] != 0xFF) break;
    }
    s->free = end;
    return s;
}

void pd_look_scan_free(struct pd_look_scan* s) {
    if (!s) return;
    free(s->refs);
    free(s);
}

// A scan kept in a file, for the next start: 32-bit words, the hits and refs after the counts.
#define SCAN_MAGIC 0x314B4C50u // "PLK1"
#define SCAN_HEAD (6 + PD_LOOK_CHARS * PD_LOOK_PARTS)

// The fingerprints it was made with: others (a new build's) make it again.
uint32_t pd_look_sigs_key(void) {
    uint32_t k = 2166136261u;
    for (int c = 0; c < PD_LOOK_CHARS; c++)
        for (int p = 0; p < PD_LOOK_PARTS; p++) {
            const struct pd_blob_sig* g = &pd_look_sigs[c][p];
            const uint32_t v[5] = { g->size, g->crc, g->headOff, (uint32_t) g->head, (uint32_t) (g->head >> 32) };
            for (int i = 0; i < 5; i++) k = (k ^ v[i]) * 16777619u;
        }
    return k;
}

bool pd_look_scan_save(const struct pd_look_scan* s, const char* path) {
    char tmp[1300];
    if (!s || snprintf(tmp, sizeof tmp, "%s.tmp", path) >= (int) sizeof tmp) return false;
    FILE* f = fopen(tmp, "wb");
    if (!f) return false;
    uint32_t h[SCAN_HEAD] = { SCAN_MAGIC, pd_look_sigs_key(), (uint32_t) s->size, (uint32_t) s->free, s->chars, (uint32_t) s->nrefs };
    for (int i = 0; i < PD_LOOK_CHARS * PD_LOOK_PARTS; i++) h[6 + i] = (uint32_t) s->nhits[i / PD_LOOK_PARTS][i % PD_LOOK_PARTS];
    bool ok = fwrite(h, sizeof h, 1, f) == 1;
    for (int c = 0; c < PD_LOOK_CHARS; c++)
        for (int p = 0; p < PD_LOOK_PARTS; p++)
            for (int i = 0; i < s->nhits[c][p]; i++) {
                const uint32_t at = (uint32_t) s->hits[c][p][i];
                ok = ok && fwrite(&at, sizeof at, 1, f) == 1;
            }
    ok = ok && fwrite(s->refs, sizeof *s->refs, (size_t) s->nrefs, f) == (size_t) s->nrefs;
    if (fclose(f) != 0) ok = false;
#if defined(__3DS__) || defined(_WIN32)
    if (ok) remove(path); // rename won't replace a file there
#endif
    if (ok) ok = rename(tmp, path) == 0;
    if (!ok) remove(tmp);
    return ok;
}

struct pd_look_scan* pd_look_scan_load(const uint8_t* rom, size_t size, const char* path) {
    FILE* f = rom ? fopen(path, "rb") : NULL;
    if (!f) return NULL;
    struct pd_look_scan* s = calloc(1, sizeof *s);
    uint32_t h[SCAN_HEAD];
    bool ok = s && fread(h, sizeof h, 1, f) == 1 && h[0] == SCAN_MAGIC && h[1] == pd_look_sigs_key() && h[2] == size && h[3] <= size && h[5] <= size / 4;
    if (ok) {
        s->rom = rom;
        s->size = size;
        s->free = h[3];
        s->chars = h[4];
        s->nrefs = (int) h[5];
        s->refs = malloc(sizeof *s->refs * ((size_t) s->nrefs + 1));
        ok = s->refs != NULL;
    }
    for (int i = 0; ok && i < PD_LOOK_CHARS * PD_LOOK_PARTS; i++) {
        const int c = i / PD_LOOK_PARTS, p = i % PD_LOOK_PARTS;
        ok = h[6 + i] <= HITS_CAP;
        for (uint32_t k = 0; ok && k < h[6 + i]; k++) {
            uint32_t at;
            ok = fread(&at, sizeof at, 1, f) == 1 && at < size;
            if (ok) s->hits[c][p][s->nhits[c][p]++] = (long) at;
        }
    }
    ok = ok && fread(s->refs, sizeof *s->refs, (size_t) s->nrefs, f) == (size_t) s->nrefs && fgetc(f) == EOF;
    for (int i = 0; ok && i < s->nrefs; i++) ok = s->refs[i].at + 8 <= size && s->refs[i].target < size;
    fclose(f);
    if (!ok) {
        pd_look_scan_free(s);
        return NULL;
    }
    return s;
}

unsigned pd_look_scan_chars(const struct pd_look_scan* s) { return s ? s->chars : 0; }

// [c]'s graphic [p] decoded (its first copy), malloc'd; NULL if the ROM doesn't have it.
static uint8_t* scan_data(const struct pd_look_scan* s, int c, int p) {
    if (!has_sig(c, p) || !s->nhits[c][p]) return NULL;
    uint8_t* out = malloc(pd_look_sigs[c][p].size);
    if (out && !pd_romart_decode(s->rom, s->size, s->hits[c][p][0], &pd_look_sigs[c][p], out)) {
        free(out);
        out = NULL;
    }
    return out;
}

// ---- kept heroes ----

static void part_path(char* out, size_t len, const char* dir, int c, int p) {
    snprintf(out, len, "%s/look/%s/%s.bin", dir, CHARS[c].name, PART_NAMES[p]);
}

static bool kept_one(const char* dir, int c) {
    for (int p = 0; p < PD_LOOK_PARTS; p++) {
        if (!has_sig(c, p)) continue;
        char path[1200];
        part_path(path, sizeof path, dir, c, p);
        struct stat st;
        if (stat(path, &st) || (uint32_t) st.st_size != pd_look_sigs[c][p].size) return false;
    }
    return true;
}

unsigned pd_look_kept(const char* dir) {
    unsigned m = 0;
    if (!dir || !*dir) return 0;
    for (int c = 0; c < PD_LOOK_CHARS; c++)
        if (kept_one(dir, c)) m |= 1u << c;
    return m;
}

int pd_look_keep(const struct pd_look_scan* s, const char* dir) {
    if (!s || !dir || !*dir) return 0;
    int kept = 0;
    for (int c = 0; c < PD_LOOK_CHARS; c++) {
        if (!(s->chars >> c & 1) || kept_one(dir, c)) continue;
        char path[1200];
        snprintf(path, sizeof path, "%s/look", dir);
        mkdir(path, 0755);
        snprintf(path, sizeof path, "%s/look/%s", dir, CHARS[c].name);
        mkdir(path, 0755);
        bool ok = true;
        for (int p = 0; p < PD_LOOK_PARTS && ok; p++) {
            if (!has_sig(c, p)) continue;
            uint8_t* d = scan_data(s, c, p);
            part_path(path, sizeof path, dir, c, p);
            FILE* f = d ? fopen(path, "wb") : NULL;
            ok = f && fwrite(d, 1, pd_look_sigs[c][p].size, f) == pd_look_sigs[c][p].size;
            if (f) fclose(f);
            free(d);
        }
        if (ok) kept++;
    }
    return kept;
}

int pd_look_keep_rom(const uint8_t* rom, size_t size, const char* dir, unsigned* whole) {
    struct pd_look_scan* s = scan_graphics(rom, size, 1);
    *whole = pd_look_scan_chars(s);
    const int n = s ? pd_look_keep(s, dir) : -1;
    pd_look_scan_free(s);
    return n;
}

typedef uint8_t* art_t[PD_LOOK_PARTS];

static void art_free(art_t a) {
    for (int p = 0; p < PD_LOOK_PARTS; p++) {
        free(a[p]);
        a[p] = NULL;
    }
}

// LookArt.load: [c]'s kept graphics, each at its exact size; false (nothing left loaded) otherwise.
static bool art_load(const char* dir, int c, art_t a) {
    memset(a, 0, sizeof(art_t));
    for (int p = 0; p < PD_LOOK_PARTS; p++) {
        if (!has_sig(c, p)) continue;
        char path[1200];
        part_path(path, sizeof path, dir, c, p);
        FILE* f = fopen(path, "rb");
        const uint32_t size = pd_look_sigs[c][p].size;
        a[p] = f ? malloc(size + 1) : NULL;
        const size_t n = a[p] ? fread(a[p], 1, size + 1, f) : 0;
        if (f) fclose(f);
        if (n != size) {
            art_free(a);
            return false;
        }
    }
    return true;
}

// ---- wearing ----

struct worn {
    uint8_t pal[32], refl[32];
    int map[16];
};

static int rgb(const uint8_t* p, int i) { return p[i * 2] | p[i * 2 + 1] << 8; }

static int dist(int a, int b) {
    const int dr = (a & 31) - (b & 31), dg = (a >> 5 & 31) - (b >> 5 & 31), db = (a >> 10 & 31) - (b >> 10 & 31);
    return dr * dr * 3 + dg * dg * 4 + db * db * 2;
}

// A reflection palette for a hero who has none (Ruby / Sapphire's): [pal] washed toward the water.
static void reflect(const uint8_t* pal, uint8_t* out) {
    for (int i = 0; i < 16; i++) {
        const int c = rgb(pal, i);
        const int r = ((c & 31) * 3 + 25 * 2) / 5, g = (((c >> 5) & 31) * 3 + 27 * 2) / 5, b = (((c >> 10) & 31) * 3 + 29 * 2) / 5;
        const int v = i == 0 ? c : r | g << 5 | b << 10;
        out[i * 2] = (uint8_t) v;
        out[i * 2 + 1] = (uint8_t) (v >> 8);
    }
}

// PlayerLook.wearWith: [srcPal] / [srcRefl] into [me]'s slot around its shared colours, [counts] how often the picture
// uses each of its colours (the most used get a slot of their own first).
static bool wear_with(int me, const uint8_t* srcPal, const uint8_t* srcRefl, const long* counts, art_t own, struct worn* w) {
    if (!own[OW_PAL]) return false;
    memcpy(w->pal, own[OW_PAL], 32);
    if (own[OW_REFLECTION_PAL]) memcpy(w->refl, own[OW_REFLECTION_PAL], 32);
    else reflect(w->pal, w->refl);
    const int engine = CHARS[me].engine;
    int kept[8], nk = 0;
    for (int i = 0; engine >= 0 && engine < 3 && i < 8 && pd_look_shared[engine][i] >= 0; i++) kept[nk++] = pd_look_shared[engine][i];
    for (int i = 0; i < 16; i++) w->map[i] = -1;
    w->map[0] = 0;
    // The used colours, the most used first (a stable sort: ties keep their order).
    int used[15], nu = 0;
    for (int i = 1; i <= 15; i++)
        if (counts[i] > 0) {
            int k = nu++;
            while (k > 0 && counts[used[k - 1]] < counts[i]) {
                used[k] = used[k - 1];
                k--;
            }
            used[k] = i;
        }
    for (int u = 0; u < nu; u++)
        for (int k = 0; k < nk; k++)
            if (rgb(w->pal, kept[k]) == rgb(srcPal, used[u])) {
                w->map[used[u]] = kept[k];
                break;
            }
    int freeSlots[16], nf = 0, fi = 0;
    for (int i = 1; i <= 15; i++) {
        bool k = false;
        for (int j = 0; j < nk; j++) k |= kept[j] == i;
        if (!k) freeSlots[nf++] = i;
    }
    int taken[16], nt = 0;
    for (int j = 0; j < nk; j++) taken[nt++] = kept[j];
    for (int u = 0; u < nu; u++) {
        const int i = used[u];
        if (w->map[i] >= 0) continue;
        if (fi < nf) {
            const int slot = freeSlots[fi++];
            memcpy(w->pal + slot * 2, srcPal + i * 2, 2);
            memcpy(w->refl + slot * 2, srcRefl + i * 2, 2);
            w->map[i] = slot;
            taken[nt++] = slot;
        } else {
            int best = taken[0], bd = dist(rgb(w->pal, taken[0]), rgb(srcPal, i));
            for (int j = 1; j < nt; j++) {
                const int d = dist(rgb(w->pal, taken[j]), rgb(srcPal, i));
                if (d < bd) bd = d, best = taken[j];
            }
            w->map[i] = best;
        }
    }
    for (int i = 0; i < 16; i++)
        if (w->map[i] < 0) w->map[i] = 0;
    return true;
}

// PlayerLook.wear: the palettes [me]'s slot takes to wear [look] ([art]).
static bool wear(int me, int look, art_t art, art_t own, struct worn* w) {
    if (!art[OW_PAL]) return false;
    uint8_t srcRefl[32];
    if (art[OW_REFLECTION_PAL]) memcpy(srcRefl, art[OW_REFLECTION_PAL], 32);
    else reflect(art[OW_PAL], srcRefl);
    if (CHARS[me].engine == CHARS[look].engine) {
        memcpy(w->pal, art[OW_PAL], 32);
        memcpy(w->refl, srcRefl, 32);
        for (int i = 0; i < 16; i++) w->map[i] = i;
        return true;
    }
    long counts[16] = { 0 };
    for (int p = 0; p < PD_LOOK_PARTS; p++) {
        if (!PART_W[p] || p == BACK || p == EM_UNDERWATER || !has_sig(look, p) || !art[p]) continue;
        for (uint32_t i = 0; i < pd_look_sigs[look][p].size; i++) {
            counts[art[p][i] & 15]++;
            counts[art[p][i] >> 4 & 15]++;
        }
    }
    return wear_with(me, art[OW_PAL], srcRefl, counts, own, w);
}

// A follower record's parts (pd_mon_art's layout: frames, overworld palette, front, back, battle palette).
#define MON_FRAMES(m) (m)
#define MON_OW_PAL(m) ((m) + PD_MON_ART_FRAMES)
#define MON_FRONT(m) ((m) + PD_MON_ART_FRAMES + 32)
#define MON_BACK(m) ((m) + PD_MON_ART_FRAMES + 32 + PD_MON_ART_PIC)
#define MON_PAL(m) ((m) + PD_MON_ART_FRAMES + 32 + PD_MON_ART_PIC * 2)

// PlayerLook.wearMon: a Pokémon's overworld palette worn in [me]'s slot.
static bool wear_mon(int me, const uint8_t* mon, art_t own, struct worn* w) {
    long counts[16] = { 0 };
    for (int i = 0; i < PD_MON_ART_FRAMES; i++) {
        counts[MON_FRAMES(mon)[i] & 15]++;
        counts[MON_FRAMES(mon)[i] >> 4 & 15]++;
    }
    counts[0] = 0; // see-through, never a colour to place
    uint8_t refl[32];
    reflect(MON_OW_PAL(mon), refl);
    return wear_with(me, MON_OW_PAL(mon), refl, counts, own, w);
}

// MonArt.asTrainerBack: a back picture moved down until its lowest drawn row is the frame's last.
static void as_trainer_back(const uint8_t* back, uint8_t* out) {
#define PX(b, x, y) ((b)[(((y) / 8) * 8 + (x) / 8) * 32 + ((y) % 8) * 4 + ((x) % 8) / 2] >> ((x) % 2 ? 4 : 0) & 15)
    int last = -1;
    for (int y = 0; y < 64; y++)
        for (int x = 0; x < 64 && last != y; x++)
            if (PX(back, x, y)) last = y;
    const int shift = last < 0 ? 0 : 63 - last;
    memcpy(out, back, PD_MON_ART_PIC);
    if (!shift) return;
    memset(out, 0, PD_MON_ART_PIC);
    for (int y = 0; y < 64; y++)
        for (int x = 0; x < 64; x++) {
            const int sy = y - shift, v = sy >= 0 && sy < 64 ? PX(back, x, sy) : 0;
            const int i = ((y / 8) * 8 + x / 8) * 32 + (y % 8) * 4 + (x % 8) / 2;
            out[i] = (uint8_t) (x % 2 == 0 ? (out[i] & 0xF0) | v : (out[i] & 0x0F) | v << 4);
        }
#undef PX
}

// ---- frames ----

struct frames {
    uint8_t* d;
    int n, fb;
};

static void frames_free(struct frames* f) {
    free(f->d);
    *f = (struct frames) { 0 };
}

// [c]'s graphic [p] from [art] split into its frames (a copy).
static bool frames_of(int c, art_t art, int p, struct frames* out) {
    *out = (struct frames) { 0 };
    const int fb = frame_bytes(p);
    if (!art[p] || !fb || !has_sig(c, p)) return false;
    const int n = (int) (pd_look_sigs[c][p].size / (uint32_t) fb);
    out->d = malloc((size_t) n * (size_t) fb + 1);
    if (!out->d) return false;
    memcpy(out->d, art[p], (size_t) n * (size_t) fb);
    out->n = n;
    out->fb = fb;
    return true;
}

// A 16x32 frame (2x4 tiles) centred in a 32x32 one: a blank tile column either side.
static void widen(const uint8_t* f, uint8_t* out) {
    memset(out, 0, 512);
    for (int ty = 0; ty < 4; ty++)
        for (int tx = 0; tx < 2; tx++) memcpy(out + (ty * 4 + tx + 1) * 32, f + (ty * 2 + tx) * 32, 32);
}

// A 32x32 frame's middle two tile columns: a 16x32 one.
static void narrow(const uint8_t* f, uint8_t* out) {
    for (int ty = 0; ty < 4; ty++)
        for (int tx = 0; tx < 2; tx++) memcpy(out + (ty * 2 + tx) * 32, f + (ty * 4 + tx + 1) * 32, 32);
}

static int lum(const uint8_t* p, int i) {
    const int c = rgb(p, i);
    return 3 * (c & 31) + 6 * ((c >> 5) & 31) + ((c >> 10) & 31);
}

enum { MAP_NONE, MAP_WIDEN, MAP_NARROW, MAP_UNDERWATER };
struct mapping {
    int kind;
    const uint8_t *from, *to; // MAP_UNDERWATER: widened, then recoloured from [from] to the nearest of [to] by brightness
};

// PlayerLook.pick: [src]'s frames [idx] through [m]; false if one is missing.
static bool pick(const struct frames* src, const int* idx, int k, struct mapping m, struct frames* out) {
    *out = (struct frames) { 0 };
    if (!src->d) return false;
    const int fb = m.kind == MAP_WIDEN || m.kind == MAP_UNDERWATER ? 512 : m.kind == MAP_NARROW ? 256 : src->fb;
    for (int i = 0; i < k; i++)
        if (idx[i] < 0 || idx[i] >= src->n) return false;
    out->d = malloc((size_t) k * (size_t) fb + 1);
    if (!out->d) return false;
    int map[16];
    if (m.kind == MAP_UNDERWATER) {
        map[0] = 0;
        for (int i = 1; i < 16; i++) {
            int best = 1, bd = abs(lum(m.to, 1) - lum(m.from, i));
            for (int j = 2; j <= 15; j++) {
                const int d = abs(lum(m.to, j) - lum(m.from, i));
                if (d < bd) bd = d, best = j;
            }
            map[i] = best;
        }
    }
    for (int i = 0; i < k; i++) {
        const uint8_t* f = src->d + (size_t) idx[i] * (size_t) src->fb;
        uint8_t* o = out->d + (size_t) i * (size_t) fb;
        if (m.kind == MAP_NONE) memcpy(o, f, (size_t) fb);
        else if (m.kind == MAP_NARROW) narrow(f, o);
        else {
            widen(f, o);
            if (m.kind == MAP_UNDERWATER)
                for (int b = 0; b < 512; b++) o[b] = (uint8_t) (map[o[b] & 15] | map[o[b] >> 4 & 15] << 4);
        }
    }
    out->n = k;
    out->fb = fb;
    return true;
}

// pick with [src] freed after.
static bool pick_from(struct frames src, const int* idx, int k, struct mapping m, struct frames* out) {
    const bool ok = pick(&src, idx, k, m, out);
    frames_free(&src);
    return ok;
}

// [a] then [b] (frames of one size), both freed.
static bool concat(struct frames a, struct frames b, struct frames* out) {
    *out = (struct frames) { 0 };
    bool ok = a.d && b.d && a.fb == b.fb;
    if (ok) {
        out->d = malloc((size_t) (a.n + b.n) * (size_t) a.fb + 1);
        ok = out->d != NULL;
        if (ok) {
            memcpy(out->d, a.d, (size_t) a.n * (size_t) a.fb);
            memcpy(out->d + (size_t) a.n * (size_t) a.fb, b.d, (size_t) b.n * (size_t) b.fb);
            out->n = a.n + b.n;
            out->fb = a.fb;
        }
    }
    frames_free(&a);
    frames_free(&b);
    return ok;
}

static const struct mapping NONE = { MAP_NONE, NULL, NULL };
static const struct mapping WIDEN = { MAP_WIDEN, NULL, NULL };
static const struct mapping NARROW = { MAP_NARROW, NULL, NULL };
#define IDX(...) ((const int[]) { __VA_ARGS__ }), (int) (sizeof((const int[]) { __VA_ARGS__ }) / sizeof(int))

struct look_ctx {
    int me, look;
    uint8_t** art; // look's
    uint8_t** own; // me's, from the ROM
};

static bool fr(const struct look_ctx* x, int p, struct frames* f) { return frames_of(x->look, x->art, p, f); }
static struct frames frv(const struct look_ctx* x, int p) {
    struct frames f;
    fr(x, p, &f);
    return f;
}

// [look]'s frames for one of Emerald's sheets (or its back picture).
static bool em(const struct look_ctx* x, int p, struct frames* out) {
    *out = (struct frames) { 0 };
    switch (CHARS[x->look].engine) {
    case PD_LOOK_EMERALD:
    case PD_LOOK_HNS: return fr(x, p, out);
    case PD_LOOK_RUBY: {
        if (p != EM_WALKING && p != EM_RUNNING) return fr(x, p, out);
        struct frames all;
        if (!fr(x, RS_NORMAL, &all)) return false;
        const int from = p == EM_WALKING ? 0 : 9, to = p == EM_WALKING ? (all.n < 9 ? all.n : 9) : all.n;
        int idx[64], k = 0;
        for (int i = from; i < to && k < 64; i++) idx[k++] = i;
        return pick_from(all, idx, k, NONE, out);
    }
    case PD_LOOK_FIRERED: break;
    default: return false;
    }
    switch (p) {
    case EM_WALKING: return pick_from(frv(x, FR_NORMAL), IDX(0, 1, 2, 3, 4, 5, 6, 7, 8), NONE, out);
    // FireRed's run frames (stand, step, step per direction) into Emerald's walking-style order.
    case EM_RUNNING: return pick_from(frv(x, FR_SURF_RUN), IDX(3, 6, 9, 4, 5, 7, 8, 10, 11), NONE, out);
    case EM_MACH_BIKE: return pick_from(frv(x, FR_BIKE), IDX(0, 1, 2, 3, 4, 5, 6, 7, 8), NONE, out);
    // Wheelies and hops: the bike's frame facing the same way.
    case EM_ACRO_BIKE:
        return pick_from(frv(x, FR_BIKE),
                         IDX(0, 1, 2, 3, 4, 5, 6, 7, 8, 0, 3, 0, 4, 1, 5, 1, 6, 2, 7, 2, 8, 3, 4, 5, 6, 7, 8), NONE, out);
    case EM_SURFING: return pick_from(frv(x, FR_SURF_RUN), IDX(0, 0, 1, 1, 2, 2), WIDEN, out);
    case EM_FIELD_MOVE: return pick_from(frv(x, FR_ITEM), IDX(0, 1, 2, 3, 4), WIDEN, out);
    case EM_FISHING: return pick_from(frv(x, FR_FISH), IDX(0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11), NONE, out);
    case EM_UNDERWATER: {
        if (!x->art[OW_PAL] || !x->own[UNDERWATER_PAL]) return false;
        const struct mapping m = { MAP_UNDERWATER, x->art[OW_PAL], x->own[UNDERWATER_PAL] };
        return pick_from(frv(x, FR_NORMAL), IDX(0, 1, 2), m, out);
    }
    case EM_WATERING: return pick_from(frv(x, FR_NORMAL), IDX(0, 0, 1, 1, 2, 2), WIDEN, out);
    case EM_DECORATING: return pick_from(frv(x, FR_NORMAL), IDX(0), NONE, out);
    // Emerald's throw: ready (0), wind-up (1), throw (2), standing (3); FireRed's stands on 0, throws 1-4.
    case BACK: return pick_from(frv(x, BACK), IDX(1, 2, 4, 0), NONE, out);
    default: return false;
    }
}

static struct frames emv(const struct look_ctx* x, int p) {
    struct frames f;
    em(x, p, &f);
    return f;
}

// PlayerLook.sheet: [part]'s frames for [me]'s sheet, made from [look]'s graphics. False leaves the game's own.
static bool sheet(const struct look_ctx* x, int part, struct frames* out) {
    *out = (struct frames) { 0 };
    if (CHARS[x->me].engine == CHARS[x->look].engine) return fr(x, part, out);
    switch (CHARS[x->me].engine) {
    case PD_LOOK_EMERALD: return em(x, part, out);
    case PD_LOOK_RUBY: return part == RS_NORMAL ? concat(emv(x, EM_WALKING), emv(x, EM_RUNNING), out) : em(x, part, out);
    case PD_LOOK_FIRERED: break;
    default: return false;
    }
    switch (part) {
    case FR_NORMAL: return em(x, EM_WALKING, out);
    // Surfing (sitting, by direction), the run frames, then the two of the head shake (walking in place).
    case FR_SURF_RUN: {
        struct frames surf, run, shake, a;
        if (!pick_from(emv(x, EM_SURFING), IDX(0, 2, 4), NARROW, &surf)) return false;
        if (!pick_from(emv(x, EM_RUNNING), IDX(0, 3, 4, 1, 5, 6, 2, 7, 8), NONE, &run)) {
            frames_free(&surf);
            return false;
        }
        if (!pick_from(emv(x, EM_WALKING), IDX(3, 4), NONE, &shake)) {
            frames_free(&surf);
            frames_free(&run);
            return false;
        }
        return concat(surf, run, &a) ? concat(a, shake, out) : (frames_free(&shake), false);
    }
    case FR_BIKE: return em(x, EM_MACH_BIKE, out);
    // The field move, then the VS Seeker's raised arm (no such frames in Emerald: the field move's).
    case FR_ITEM: return pick_from(emv(x, EM_FIELD_MOVE), IDX(0, 1, 2, 3, 4, 2, 3, 4, 4), NARROW, out);
    case FR_FISH: return em(x, EM_FISHING, out);
    case FR_VS_SEEKER_BIKE: return pick_from(emv(x, EM_MACH_BIKE), IDX(0, 0, 0, 0, 0, 0), NONE, out);
    case BACK: return pick_from(emv(x, BACK), IDX(3, 0, 1, 1, 2), NONE, out);
    default: return false;
    }
}

// ---- writes ----

struct writes {
    struct pd_ride_block* w; // crc unused
    int n, cap;
};

static void add(struct writes* ws, size_t off, const uint8_t* data, size_t len) {
    if (ws->n == ws->cap) {
        const int cap = ws->cap ? ws->cap * 2 : 64;
        struct pd_ride_block* w = realloc(ws->w, sizeof *w * (size_t) cap);
        if (!w) return;
        ws->w = w;
        ws->cap = cap;
    }
    uint8_t* d = malloc(len ? len : 1);
    if (!d) return;
    memcpy(d, data, len);
    ws->w[ws->n++] = (struct pd_ride_block) { (uint32_t) off, 0, (int) len, d };
}

static void writes_free(struct writes* ws) {
    for (int i = 0; i < ws->n; i++) free(ws->w[i].data);
    free(ws->w);
    *ws = (struct writes) { 0 };
}

static void ptr_write(struct writes* ws, uint32_t at, uint32_t target) {
    uint8_t b[4];
    put32(b, 0x08000000u + target);
    add(ws, at, b, 4);
}

static int cmp_span(const void* a, const void* b) {
    const struct pd_ride_block* x = a;
    const struct pd_ride_block* y = b;
    return x->off < y->off ? -1 : x->off > y->off;
}

// PlayerLook.merge: writes merged into blocks that don't overlap (a later write wins), each with the CRC32 of the file
// under it.
static int merge(const uint8_t* rom, const struct writes* ws, struct pd_ride_block** out) {
    *out = NULL;
    if (!ws->n) return 0;
    struct pd_ride_block* spans = malloc(sizeof *spans * (size_t) ws->n);
    if (!spans) return 0;
    for (int i = 0; i < ws->n; i++) spans[i] = (struct pd_ride_block) { ws->w[i].off, (uint32_t) i, ws->w[i].len, NULL };
    // A stable sort by start (the index breaks ties).
    qsort(spans, (size_t) ws->n, sizeof *spans, cmp_span);
    for (int i = 1; i < ws->n; i++)
        for (int j = i; j > 0 && spans[j].off == spans[j - 1].off && spans[j].crc < spans[j - 1].crc; j--) {
            const struct pd_ride_block t = spans[j];
            spans[j] = spans[j - 1];
            spans[j - 1] = t;
        }
    struct pd_ride_block* blocks = malloc(sizeof *blocks * (size_t) ws->n);
    int n = 0;
    for (int i = 0; blocks && i < ws->n;) {
        uint32_t s = spans[i].off, e = s + (uint32_t) spans[i].len;
        int j = i + 1;
        while (j < ws->n && spans[j].off <= e) {
            const uint32_t je = spans[j].off + (uint32_t) spans[j].len;
            if (je > e) e = je;
            j++;
        }
        uint8_t* data = malloc(e - s + 1);
        if (!data) break;
        pk_rom_touch(rom + s, e - s);
        memcpy(data, rom + s, e - s);
        for (int k = 0; k < ws->n; k++)
            if (ws->w[k].off >= s && ws->w[k].off + (uint32_t) ws->w[k].len <= e)
                memcpy(data + (ws->w[k].off - s), ws->w[k].data, (size_t) ws->w[k].len);
        blocks[n++] = (struct pd_ride_block) { s, pd_crc32(rom + s, e - s), (int) (e - s), data };
        i = j;
    }
    free(spans);
    *out = blocks;
    return n;
}

// ---- dressing up ----

// The refs pointing at any copy of [c]'s [p], in the copies' order.
static int refs_of(const struct pd_look_scan* s, int c, int p, const struct ref** out, int cap) {
    int n = 0;
    for (int h = 0; h < s->nhits[c][p]; h++)
        for (int r = 0; r < s->nrefs && n < cap; r++)
            if ((long) s->refs[r].target == s->hits[c][p][h]) out[n++] = &s->refs[r];
    return n;
}

// [data] as a GBA LZ77 stream with no back-references (8 literals after each zero flag byte), padded to 4 bytes.
static uint8_t* lz_literal(const uint8_t* data, size_t len, size_t* outLen) {
    const size_t n = 4 + len + (len + 7) / 8;
    const size_t padded = (n + 3) & ~(size_t) 3;
    uint8_t* o = calloc(padded, 1);
    if (!o) return NULL;
    o[0] = 0x10;
    o[1] = (uint8_t) len;
    o[2] = (uint8_t) (len >> 8);
    o[3] = (uint8_t) (len >> 16);
    size_t k = 4;
    for (size_t i = 0; i < len; i += 8) {
        o[k++] = 0;
        const size_t m = len - i < 8 ? len - i : 8;
        memcpy(o + k, data + i, m);
        k += m;
    }
    *outLen = padded;
    return o;
}

struct dress_ctx {
    const struct pd_look_scan* s;
    struct writes* ws;
    size_t free;
};

// Compressed graphics: written whole into the empty tail, the words pointing at the game's own ([sites]) moved there.
static void repoint(struct dress_ctx* d, const uint8_t* data, size_t len, const struct ref* const* sites, int nsites) {
    if (!nsites || !data) return;
    size_t sl;
    uint8_t* stream = lz_literal(data, len, &sl);
    if (!stream) return;
    const size_t at = d->free;
    if (at + sl <= d->s->size) {
        d->free = (at + sl + 3) & ~(size_t) 3;
        add(d->ws, at, stream, sl);
        for (int i = 0; i < nsites; i++) ptr_write(d->ws, sites[i]->at, (uint32_t) at);
    }
    free(stream);
}

// PlayerLook.dress: [me]'s graphics as [look]'s ([art]), into the writes; compressed ones go in the empty tail from
// [d->free]. False: not this ROM.
static uint32_t mon_records(struct dress_ctx* d, int me, const uint32_t frameAt[6]);

// [mon] (a follower record) instead of [look]: its frames go in through the overworld records, not the sheets.
static bool dress(struct dress_ctx* d, int me, int look, art_t art, art_t own, struct worn* worn, const uint8_t* mon) {
    const struct pd_look_scan* s = d->s;
    if (!(mon ? wear_mon(me, mon, own, worn) : wear(me, look, art, own, worn))) return false;
    // The overworld palette goes in where the object-event palette table gives the hero's tag.
    bool palIn = false;
    for (int pass = 0; pass < 2; pass++) {
        const int p = pass ? OW_REFLECTION_PAL : OW_PAL, tag = ow_tag(me) + pass;
        for (int h = 0; h < s->nhits[me][p]; h++) {
            bool tagged = false;
            for (int r = 0; r < s->nrefs; r++)
                tagged |= (long) s->refs[r].target == s->hits[me][p][h] && s->refs[r].half0 == tag;
            if (!tagged) continue;
            add(d->ws, (size_t) s->hits[me][p][h], pass ? worn->refl : worn->pal, 32);
            if (!pass) palIn = true;
        }
        if (!pass && !palIn) return false;
    }
    const struct ref* sites[64];
    // Sheets and the back picture: frame by frame, the overworld frames in the worn palette's colours.
    const struct look_ctx x = { me, look, art, own };
    for (int p = 0; p < PD_LOOK_PARTS; p++) {
        if (!PART_W[p] || !has_sig(me, p) || !s->nhits[me][p]) continue;
        if (mon) {
            // A Pokémon throws nothing: its back picture in every frame of the throw.
            if (p != BACK) continue;
            uint8_t back[PD_MON_ART_PIC];
            as_trainer_back(MON_BACK(mon), back);
            const uint32_t size = pd_look_sigs[me][p].size;
            uint8_t* bytes = malloc(size);
            if (!bytes) continue;
            for (uint32_t i = 0; i < size; i++) bytes[i] = back[i % PD_MON_ART_PIC];
            if (pd_look_sigs[me][p].lz) repoint(d, bytes, size, sites, refs_of(s, me, p, sites, 64));
            else
                for (int h = 0; h < s->nhits[me][p]; h++) add(d->ws, (size_t) s->hits[me][p][h], bytes, size);
            free(bytes);
            continue;
        }
        struct frames f;
        if (!sheet(&x, p, &f)) continue;
        const size_t size = (size_t) f.n * (size_t) f.fb;
        if (size == pd_look_sigs[me][p].size) {
            if (p != BACK && p != EM_UNDERWATER)
                for (size_t i = 0; i < size; i++) f.d[i] = (uint8_t) (worn->map[f.d[i] & 15] | worn->map[f.d[i] >> 4 & 15] << 4);
            if (pd_look_sigs[me][p].lz) repoint(d, f.d, size, sites, refs_of(s, me, p, sites, 64));
            else
                for (int h = 0; h < s->nhits[me][p]; h++) add(d->ws, (size_t) s->hits[me][p][h], f.d, size);
        }
        frames_free(&f);
    }
    // The region map head's palette: the copy nearest the head itself.
    if (s->nhits[me][MAP_HEAD] && art[MAP_HEAD_PAL] && s->nhits[me][MAP_HEAD_PAL]) {
        const long head = s->hits[me][MAP_HEAD][0];
        long best = s->hits[me][MAP_HEAD_PAL][0];
        for (int h = 1; h < s->nhits[me][MAP_HEAD_PAL]; h++)
            if (labs(s->hits[me][MAP_HEAD_PAL][h] - head) < labs(best - head)) best = s->hits[me][MAP_HEAD_PAL][h];
        add(d->ws, (size_t) best, art[MAP_HEAD_PAL], 32);
    }
    // The trainer pictures' palettes, told apart by the tables' tags (Ruby / Sapphire: the back one is the entry 24 bytes
    // past the hero's back picture entry).
    const struct ref* front[64];
    const int nFront = refs_of(s, me, FRONT, front, 64);
    int frontTag = CHARS[me].frontTag;
    for (int i = 0; i < nFront; i++)
        if (front[i]->half0 == 0x800) {
            frontTag = front[i]->half1;
            break;
        }
    const struct ref* backPal[64];
    const struct ref* backSites[64];
    const int nBackPal = refs_of(s, me, BACK_PAL, backPal, 64);
    int nBack = 0;
    if (CHARS[me].engine == PD_LOOK_RUBY) {
        const struct ref* back[64];
        const int nb = refs_of(s, me, BACK, back, 64);
        for (int i = 0; i < nBackPal; i++) {
            bool at = false;
            for (int j = 0; j < nb; j++) at |= backPal[i]->at == back[j]->at + 24;
            if (at) backSites[nBack++] = backPal[i];
        }
    } else {
        for (int i = 0; i < nBackPal; i++)
            if (backPal[i]->half0 == CHARS[me].backTag) backSites[nBack++] = backPal[i];
    }
    const struct ref* frontPal[64];
    const struct ref* frontSites[64];
    const int nFrontPal = refs_of(s, me, FRONT_PAL, frontPal, 64);
    int nFs = 0;
    for (int i = 0; i < nFrontPal; i++) {
        bool back = false;
        for (int j = 0; j < nBack; j++) back |= backSites[j]->at == frontPal[i]->at;
        if (frontPal[i]->half0 == frontTag && !back) frontSites[nFs++] = frontPal[i];
    }
    if (art[FRONT]) repoint(d, art[FRONT], mon ? PD_MON_ART_PIC : pd_look_sigs[look][FRONT].size, front, nFront);
    if (art[FRONT_PAL]) repoint(d, art[FRONT_PAL], 32, frontSites, nFs);
    if (art[BACK_PAL]) repoint(d, art[BACK_PAL], 32, backSites, nBack);
    if (!mon && art[MAP_HEAD]) {
        if (pd_look_sigs[me][MAP_HEAD].lz) repoint(d, art[MAP_HEAD], pd_look_sigs[look][MAP_HEAD].size, sites, refs_of(s, me, MAP_HEAD, sites, 64));
        else
            for (int h = 0; h < s->nhits[me][MAP_HEAD]; h++)
                add(d->ws, (size_t) s->hits[me][MAP_HEAD][h], art[MAP_HEAD], pd_look_sigs[look][MAP_HEAD].size);
    }
    if (mon) {
        // The overworld: the Pokémon's six frames (in the slot's colours) in the tail once, then every one of the hero's
        // records made 32x32 over a frame table of its own pointing at them.
        uint32_t frameAt[6];
        uint8_t frame[512];
        for (int i = 0; i < 6; i++) {
            if (d->free + 512 > s->size) return false;
            for (int b = 0; b < 512; b++) {
                const uint8_t v = MON_FRAMES(mon)[i * 512 + b];
                frame[b] = (uint8_t) (worn->map[v & 15] | worn->map[v >> 4 & 15] << 4);
            }
            frameAt[i] = (uint32_t) d->free;
            add(d->ws, d->free, frame, 512);
            d->free += 512;
        }
        const uint32_t next = mon_records(d, me, frameAt);
        if (!next) return false;
        d->free = next;
    }
    return true;
}

// A word / halfword of the ROM anywhere in it, which may not be in memory yet (pk_rom_touch.h).
static uint32_t rom32(const uint8_t* at) {
    pk_rom_touch(at, 4);
    return le32(at);
}

static int rom16(const uint8_t* at) {
    pk_rom_touch(at, 2);
    return le16(at);
}

// Which way each of a record's [n] frames faces (0 south, 1 north, 2 west, 3 east) and whether it stands: from its
// animation table at [anims] (in fours: south, north, west, east; the first four stand), the first animation deciding.
static void facings(const uint8_t* rom, size_t size, long anims, int n, int8_t* dir, int8_t* stand) {
    for (int i = 0; i < n; i++) dir[i] = -1, stand[i] = 1;
    if (anims < 0 || (size_t) anims + 4 > size) return;
    for (int k = 0; k < 40; k++) {
        if ((size_t) anims + (size_t) k * 4 + 4 > size) break;
        const long p = (long) rom32(rom + anims + k * 4) - 0x08000000L;
        if (p < 0 || (size_t) p + 4 > size) break;
        for (int c = 0; c < 64; c++) {
            if ((size_t) p + (size_t) c * 4 + 2 > size) break;
            const int v = rom16(rom + p + c * 4);
            if (v == 0xFFFF || v == 0xFFFE) break;
            if (v == 0xFFFD) continue;
            if (v < n && dir[v] < 0) dir[v] = (int8_t) (k % 4), stand[v] = k < 4;
        }
    }
}

// PlayerLook.monRecords: every overworld record of [me]'s, found through its frame table (its entries point into one of
// the hero's sheets), set to 32x32 frames from [frameAt] (south, south step, north, north step, west, west step). Returns
// the tail's next free byte, 0 with no record found.
static uint32_t mon_records(struct dress_ctx* d, int me, const uint32_t frameAt[6]) {
    const struct pd_look_scan* s = d->s;
    const uint8_t* rom = s->rom;
    // Each sheet's range; the walking sheet's tables run on into the running one.
    long lo[PD_LOOK_PARTS], hi[PD_LOOK_PARTS];
    for (int p = 0; p < PD_LOOK_PARTS; p++) {
        lo[p] = hi[p] = -1;
        if (PART_W[p] && p != BACK && has_sig(me, p) && s->nhits[me][p])
            lo[p] = s->hits[me][p][0], hi[p] = lo[p] + (long) pd_look_sigs[me][p].size;
    }
    const int running = lo[EM_RUNNING] >= 0 ? EM_RUNNING : lo[FR_SURF_RUN] >= 0 ? FR_SURF_RUN : -1;
    // The tables: entries pointing at a sheet's first frame, back to the first entry inside its frames. [own] is the
    // sheet (and the running one) each table's entries may point into; a later sheet's wins a table both find.
    struct table {
        long t;
        int own[2];
    };
    struct table tables[256];
    int nt = 0;
#define INSIDE(o, ow)                                                                                                            ((size_t) (o) + 8 <= s->size &&                                                                                               (((long) rom32(rom + (o)) - 0x08000000L >= lo[(ow)[0]] && (long) rom32(rom + (o)) - 0x08000000L < hi[(ow)[0]]) ||                 ((ow)[1] >= 0 && (long) rom32(rom + (o)) - 0x08000000L >= lo[(ow)[1]] && (long) rom32(rom + (o)) - 0x08000000L < hi[(ow)[1]])))
    for (int p = 0; p < PD_LOOK_PARTS; p++) {
        if (lo[p] < 0) continue;
        const int own[2] = { p, running >= 0 && (p == EM_WALKING || p == FR_NORMAL) ? running : -1 };
        for (int r = 0; r < s->nrefs; r++) {
            const struct ref* ref = &s->refs[r];
            if ((long) ref->target != lo[p] || (ref->half0 != 128 && ref->half0 != 256 && ref->half0 != 512)) continue;
            long t = ref->at;
            while (t >= 8 && INSIDE(t - 8, own) && rom16(rom + t - 4) == ref->half0) t -= 8;
            int k = 0;
            while (k < nt && tables[k].t != t) k++;
            if (k == nt) {
                if (nt == 256) continue;
                nt++;
            }
            tables[k] = (struct table) { t, { own[0], own[1] } };
        }
    }
    if (!nt) return 0;
    // The records: a word pointing at a table, 0x1C into a record of the hero's (tag 0xFFFF).
    long records[256][2];
    int nr = 0;
    pk_rom_touch(rom, 0x20);
    for (size_t o = 0x1C; o + 4 <= s->size && nr < 256; o += 4) {
        pk_rom_walk(rom, s->size, o, 4);
        const long t = (long) rom32(rom + o) - 0x08000000L;
        for (int k = 0; k < nt; k++)
            if (tables[k].t == t && rom16(rom + o - 0x1C) == 0xFFFF) {
                records[nr][0] = (long) o - 0x1C;
                records[nr++][1] = k;
                break;
            }
    }
    // The 32x32 shapes: a record of the hero's already that size (a bike's).
    long big = -1;
    for (int i = 0; i < nr && big < 0; i++)
        if (rom16(rom + records[i][0] + 8) == 32 && rom16(rom + records[i][0] + 10) == 32) big = records[i][0];
    if (big < 0) return 0;
    uint8_t oam[8];
    pk_rom_touch(rom + big, 0x18);
    memcpy(oam, rom + big + 0x10, 8);
    size_t tail = d->free;
    for (int i = 0; i < nr; i++) {
        const long r = records[i][0], t = tables[records[i][1]].t;
        const int* own = tables[records[i][1]].own;
        const int size = rom16(rom + t + 4);
        int n = 0;
        while ((size_t) (t + n * 8 + 8) <= s->size && rom16(rom + t + n * 8 + 4) == size && INSIDE(t + n * 8, own)) n++;
        if (!n) continue;
        int8_t dir[128], stand[128];
        if (n > 128) n = 128;
        facings(rom, s->size, (long) rom32(rom + r + 0x18) - 0x08000000L, n, dir, stand);
        uint8_t* table = calloc((size_t) n, 8);
        if (!table) return 0;
        static const int FIRST[4] = { 0, 2, 4, 4 };
        for (int k = 0; k < n; k++) {
            const int f = (dir[k] < 0 ? 0 : FIRST[dir[k]]) + (dir[k] < 0 || stand[k] ? 0 : 1);
            put32(table + k * 8, 0x08000000u + frameAt[f]);
            table[k * 8 + 4] = 0x00;
            table[k * 8 + 5] = 0x02; // 512 bytes
        }
        if (tail + (size_t) n * 8 > s->size) {
            free(table);
            return 0;
        }
        add(d->ws, tail, table, (size_t) n * 8);
        free(table);
        static const uint8_t SHAPE[6] = { 0x00, 0x02, 32, 0, 32, 0 };
        add(d->ws, (size_t) r + 6, SHAPE, 6);
        // A Pokémon leaves footprints, not a bike's tyre tracks (TRACKS_BIKE_TIRE 2 -> TRACKS_FOOT 1).
        if (rom[r + 0xD] == 2) {
            static const uint8_t FOOT = 1;
            add(d->ws, (size_t) r + 0xD, &FOOT, 1);
        }
        add(d->ws, (size_t) r + 0x10, oam, 8);
        ptr_write(d->ws, (uint32_t) r + 0x1C, (uint32_t) tail);
        tail = (tail + (size_t) n * 8 + 3) & ~(size_t) 3;
    }
#undef INSIDE
    return (uint32_t) tail;
}

// ---- palettes back ----

// Adds [p] to the pal's from list unless it's [to] or there already.
static void from_add(struct pd_look_pal* pal, const uint8_t* p) {
    if (!memcmp(p, pal->to, 32)) return;
    for (int i = 0; i < pal->n; i++)
        if (!memcmp(pal->from[i], p, 32)) return;
    if (pal->n < PD_LOOK_FROM) memcpy(pal->from[pal->n++], p, 32);
}

// PlayerLook.settle: whatever [me]'s slot held in another look (any kept hero's, or the game's own) becomes [worn]'s, or
// the game's own with [worn] NULL. Up to two palettes (the overworld one, the reflection one).
static int settle(const struct pd_look_scan* s, int me, const struct worn* worn, art_t* known, const struct worn* extra, int nextra,
                  struct pd_look_pal* out) {
    art_t own = { 0 };
    for (int p = 0; p < PD_LOOK_PARTS; p++) own[p] = scan_data(s, me, p);
    int n = 0;
    if (own[OW_PAL]) {
        struct worn all[PD_LOOK_CHARS];
        int na = 0;
        for (int c = 0; c < PD_LOOK_CHARS; c++)
            if (c != me && known[c][OW_PAL] && wear(me, c, known[c], own, &all[na])) na++;
        for (int pass = 0; pass < 2; pass++) {
            const uint8_t* ownPal = pass ? own[OW_REFLECTION_PAL] : own[OW_PAL];
            if (!ownPal) continue;
            struct pd_look_pal* pal = &out[n];
            pal->n = 0;
            memcpy(pal->to, worn ? (pass ? worn->refl : worn->pal) : ownPal, 32);
            for (int i = 0; i < na; i++) from_add(pal, pass ? all[i].refl : all[i].pal);
            for (int i = 0; i < nextra; i++) from_add(pal, pass ? extra[i].refl : extra[i].pal);
            from_add(pal, ownPal);
            if (pal->n) n++;
        }
    }
    art_free(own);
    return n;
}

// PlayerLook.settleBoth: the player's slot and, in a game with a rival, the rival's; a palette the other slot now takes
// isn't swapped.
static int settle_both(const struct pd_look_scan* s, int me, const struct worn* worn, const struct worn* rivalWorn, art_t* known,
                       const struct worn* extra, int nextra, struct pd_look_pal* out) {
    struct pd_look_pal mine[2], theirs[2];
    const int nm = settle(s, me, worn, known, extra, nextra, mine);
    const int other = counterpart(me);
    if (!has_rival(CHARS[me].engine) || other < 0 || !(s->chars >> other & 1)) {
        memcpy(out, mine, sizeof(struct pd_look_pal) * (size_t) nm);
        return nm;
    }
    const int nt = settle(s, other, rivalWorn, known, NULL, 0, theirs);
    int n = 0;
    for (int side = 0; side < 2; side++) {
        const struct pd_look_pal* list = side ? theirs : mine;
        const struct pd_look_pal* taken = side ? mine : theirs;
        const int nl = side ? nt : nm, ntaken = side ? nm : nt;
        for (int i = 0; i < nl; i++) {
            struct pd_look_pal p = { .n = 0 };
            memcpy(p.to, list[i].to, 32);
            for (int f = 0; f < list[i].n; f++) {
                bool gone = false;
                for (int t = 0; t < ntaken; t++) gone |= !memcmp(taken[t].to, list[i].from[f], 32);
                if (!gone) memcpy(p.from[p.n++], list[i].from[f], 32);
            }
            if (p.n) out[n++] = p;
        }
    }
    return n;
}

// ---- the patch ----

bool pd_look_build(const struct pd_look_scan* s, int me, int look, bool rival, int vehicle, const char* dir, struct pd_look_patch* out) {
    memset(out, 0, sizeof *out);
    if (!s || me < 0 || me >= PD_LOOK_CHARS || !(s->chars >> me & 1) || look >= PD_LOOK_CHARS || look == me) return false;
    art_t known[PD_LOOK_CHARS];
    for (int c = 0; c < PD_LOOK_CHARS; c++)
        if (!dir || !*dir || !art_load(dir, c, known[c])) memset(known[c], 0, sizeof(art_t));
    art_t own = { 0 };
    for (int p = 0; p < PD_LOOK_PARTS; p++) own[p] = scan_data(s, me, p);
    struct writes ws = { 0 };
    struct dress_ctx d = { s, &ws, (s->free + 0x103) & ~(size_t) 3 };
    struct worn worn, rivalWorn;
    bool ok = true, rivalIn = false;
    if (look >= 0) {
        ok = known[look][OW_PAL] && dress(&d, me, look, known[look], own, &worn, NULL);
        const int other = counterpart(me), otherLook = counterpart(look);
        if (ok && rival && has_rival(CHARS[me].engine) && other >= 0 && otherLook >= 0 && other != otherLook && known[otherLook][OW_PAL] &&
            (s->chars >> other & 1)) {
            art_t otherOwn = { 0 };
            for (int p = 0; p < PD_LOOK_PARTS; p++) otherOwn[p] = scan_data(s, other, p);
            struct writes rw = { 0 };
            struct dress_ctx rd = { s, &rw, d.free };
            if (dress(&rd, other, otherLook, known[otherLook], otherOwn, &rivalWorn, NULL)) {
                for (int i = 0; i < rw.n; i++) add(&ws, rw.w[i].off, rw.w[i].data, (size_t) rw.w[i].len);
                rivalIn = true;
            }
            writes_free(&rw);
            art_free(otherOwn);
        }
    }
    if (ok) {
        out->npals = settle_both(s, me, look >= 0 ? &worn : NULL, rivalIn ? &rivalWorn : NULL, known, NULL, 0, out->pals);
        if (look >= 0) memcpy(out->playerPal, worn.pal, 32), out->hasPlayerPal = true;
        else if (own[OW_PAL]) memcpy(out->playerPal, own[OW_PAL], 32), out->hasPlayerPal = true;
        // RIDE ON (RideOn.withAppearance): the rider over the bike sheets as worn, in the worn palette.
        if (vehicle > 0 && out->hasPlayerPal && CHARS[me].engine != PD_LOOK_HNS) {
            const int parts[2] = { CHARS[me].engine == PD_LOOK_FIRERED ? FR_BIKE : EM_MACH_BIKE, EM_ACRO_BIKE };
            const int nparts = CHARS[me].engine == PD_LOOK_FIRERED ? 1 : 2;
            struct writes rider = { 0 };
            for (int k = 0; k < nparts; k++) {
                const int p = parts[k];
                const size_t size = (size_t) (p == EM_ACRO_BIKE ? 27 : 9) * 512;
                for (int h = 0; h < s->nhits[me][p]; h++) {
                    const size_t at = (size_t) s->hits[me][p][h];
                    if (at + size > s->size) continue;
                    uint8_t* sh = malloc(size);
                    uint8_t* made = malloc(size);
                    if (sh && made) {
                        pk_rom_touch(s->rom + at, size);
                        memcpy(sh, s->rom + at, size);
                        for (int i = 0; i < ws.n; i++) {
                            const size_t ws0 = ws.w[i].off, we = ws0 + (size_t) ws.w[i].len;
                            const size_t a = ws0 > at ? ws0 : at, e = we < at + size ? we : at + size;
                            if (a < e) memcpy(sh + (a - at), ws.w[i].data + (a - ws0), e - a);
                        }
                        const int len = pd_ride_sheet(vehicle, p == EM_ACRO_BIKE, sh, out->playerPal, made);
                        if (len > 0) add(&rider, at, made, (size_t) len);
                    }
                    free(sh);
                    free(made);
                }
            }
            for (int i = 0; i < rider.n; i++) add(&ws, rider.w[i].off, rider.w[i].data, (size_t) rider.w[i].len);
            writes_free(&rider);
        }
        out->n = merge(s->rom, &ws, &out->blocks);
    }
    writes_free(&ws);
    art_free(own);
    for (int c = 0; c < PD_LOOK_CHARS; c++) art_free(known[c]);
    return ok;
}

void pd_look_patch_free(struct pd_look_patch* p) {
    if (!p) return;
    for (int i = 0; i < p->n; i++) free(p->blocks[i].data);
    free(p->blocks);
    memset(p, 0, sizeof *p);
}

bool pd_look_head(const char* dir, int c, uint8_t gfx[128], uint8_t pal[32]) {
    if (!dir || !*dir || c < 0 || c >= PD_LOOK_CHARS || pd_look_sigs[c][MAP_HEAD].size != 128 || pd_look_sigs[c][MAP_HEAD_PAL].size != 32)
        return false;
    bool ok = true;
    for (int k = 0; k < 2 && ok; k++) {
        char path[1200];
        part_path(path, sizeof path, dir, c, k ? MAP_HEAD_PAL : MAP_HEAD);
        FILE* f = fopen(path, "rb");
        ok = f && fread(k ? pal : gfx, 1, k ? 32 : 128, f) == (size_t) (k ? 32 : 128);
        if (f) fclose(f);
    }
    return ok;
}

bool pd_look_build_mon(const struct pd_look_scan* s, int me, const uint8_t* mon, const uint8_t* const* party, int nparty, const char* dir,
                       struct pd_look_patch* out) {
    memset(out, 0, sizeof *out);
    if (!s || !mon || me < 0 || me >= PD_LOOK_CHARS || !(s->chars >> me & 1)) return false;
    art_t known[PD_LOOK_CHARS];
    for (int c = 0; c < PD_LOOK_CHARS; c++)
        if (!dir || !*dir || !art_load(dir, c, known[c])) memset(known[c], 0, sizeof(art_t));
    art_t own = { 0 };
    for (int p = 0; p < PD_LOOK_PARTS; p++) own[p] = scan_data(s, me, p);
    // The other party Pokémon a state may have loaded.
    struct worn extra[6];
    int nextra = 0;
    for (int i = 0; i < nparty && nextra < 6; i++)
        if (party[i] && wear_mon(me, party[i], own, &extra[nextra])) nextra++;
    art_t art = { 0 };
    art[FRONT] = (uint8_t*) MON_FRONT(mon);
    art[FRONT_PAL] = art[BACK_PAL] = (uint8_t*) MON_PAL(mon);
    struct writes ws = { 0 };
    struct dress_ctx d = { s, &ws, (s->free + 0x103) & ~(size_t) 3 };
    struct worn worn;
    const bool ok = dress(&d, me, -1, art, own, &worn, mon);
    if (ok) {
        out->npals = settle_both(s, me, &worn, NULL, known, extra, nextra, out->pals);
        memcpy(out->playerPal, worn.pal, 32);
        out->hasPlayerPal = true;
        out->n = merge(s->rom, &ws, &out->blocks);
    }
    writes_free(&ws);
    art_free(own);
    for (int c = 0; c < PD_LOOK_CHARS; c++) art_free(known[c]);
    return ok;
}
