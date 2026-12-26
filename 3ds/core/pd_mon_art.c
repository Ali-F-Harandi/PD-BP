// The app's MonArt.kt in C: see pd_mon_art.h. Each reader finds its table by a record it checks (PIKACHU's, or a few
// species' palette tags), never by a hash, so a build that kept the layout reads too.
#include "pd_mon_art.h"

#include <errno.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/stat.h>
#if defined(_WIN32) && !defined(mkdir)
#include <direct.h>
#define mkdir(path, mode) _mkdir(path) // Windows' takes no mode (the Windows cores; pd_win_compat.h's for armGBA)
#endif

#include "pd_romart.h"
#include "pd_smol.h"
#include "../../shared/src/commonMain/cpp/pk_rom_touch.h"

struct rom { const uint8_t* b; size_t n; };

static bool ok(const struct rom* r, long o, long len) {
    if (o < 0 || (size_t) (o + len) > r->n) return false;
    pk_rom_touch(r->b + o, (size_t) len); // whoever asks reads them next
    return true;
}
static int u16(const struct rom* r, long o) { return ok(r, o, 2) ? r->b[o] | r->b[o + 1] << 8 : -1; }
static uint32_t u32(const struct rom* r, long o) {
    return ok(r, o, 4) ? (uint32_t) r->b[o] | (uint32_t) r->b[o + 1] << 8 | (uint32_t) r->b[o + 2] << 16 | (uint32_t) r->b[o + 3] << 24 : 0;
}
// A ROM pointer at [o] as a file offset; -1 = none.
static long ptr(const struct rom* r, long o) {
    uint32_t v = u32(r, o);
    return v >= 0x08000000u && v - 0x08000000u < r->n ? (long) (v - 0x08000000u) : -1;
}

// LZ77 at [at]: exactly [size] bytes, or (size < 0) its header's size up to 64 KB; malloc'd, NULL if it doesn't decode.
static uint8_t* lz(const struct rom* r, long at, long size, long* got) {
    if (at < 0 || !ok(r, at, 4) || r->b[at] != 0x10) return NULL;
    long n = r->b[at + 1] | r->b[at + 2] << 8 | (long) r->b[at + 3] << 16;
    if (size < 0 ? n == 0 || n > 0x10000 : n != size) return NULL;
    uint8_t* out = malloc((size_t) n);
    if (!out || pd_lz77(r->b + at, r->n - (size_t) at, out, (size_t) n) != (size_t) n) { free(out); return NULL; }
    if (got) *got = n;
    return out;
}

// smol at [at]: its first [size] bytes, from the decoded data (any length) of a 64 KB window.
static bool smol(const struct rom* r, long at, size_t size, uint8_t* dst) {
    if (at < 0) return false;
    size_t avail = r->n - (size_t) at < 0x10000 ? r->n - (size_t) at : 0x10000;
    uint8_t* out = malloc(0x10000);
    if (!out) return false;
    size_t n = pd_smol(r->b + at, avail, out, 0x10000);
    bool good = n >= size;
    if (good) memcpy(dst, out, size);
    free(out);
    return good;
}

// A 32-byte palette: LZ77 when its header says 32 bytes (a raw one can start with 0x10 too), else raw.
static bool pal(const struct rom* r, long at, uint8_t* dst) {
    if (at < 0 || !ok(r, at, 32)) return false;
    if (r->b[at] == 0x10 && r->b[at + 1] == 0x20 && r->b[at + 2] == 0 && r->b[at + 3] == 0) {
        uint8_t* d = lz(r, at, 32, NULL);
        if (!d) return false;
        memcpy(dst, d, 32);
        free(d);
        return true;
    }
    memcpy(dst, r->b + at, 32);
    return true;
}

// A front / back picture: its first 64x64 frame.
static bool pic(const struct rom* r, long at, uint8_t* dst) {
    long n = 0;
    uint8_t* d = lz(r, at, -1, &n);
    bool good = d && n >= PD_MON_ART_PIC;
    if (good) memcpy(dst, d, PD_MON_ART_PIC);
    free(d);
    return good;
}

// One species' pieces as a source reads them: six frames of [width] x [width] (S, S', N, N', W, W').
struct raw {
    uint8_t frames[6 * 2048];
    int width;
    uint8_t owPal[32], front[PD_MON_ART_PIC], back[PD_MON_ART_PIC], pal[32];
};

enum source { SRC_NONE = -1, SRC_HNS, SRC_ROWE, SRC_RY, SRC_SGL, SRC_COUNT };
static const char* const TAGS[SRC_COUNT] = { "HNS", "ROWE", "RY", "SGL" };

struct reader {
    enum source src;
    long base, table, list, fronts, backs, pals;
    int speciesOf[PD_MON_ART_LAST + 1]; // Recharged Yellow: national -> FireRed species id
    long palByTag[0x1000];              // R.O.W.E.: tag 0x1000 + i -> its palette
};

static bool pika_ow(const struct rom* r, long o) {
    return u16(r, o) == 0xFFFF && u16(r, o + 6) == 512 && u16(r, o + 8) == 32 && u16(r, o + 10) == 32;
}

// Heart and Soul v2.0.6 (pokeemerald-expansion): gSpeciesInfo (national ids, stride 0x10C), overworldData +0xB0 (one smol
// image of every frame), overworld palette +0xF8 (raw), frontPic / backPic +0x58 / +0x5C (smol), palette +0x60.
static bool hns_find(const struct rom* r, struct reader* rd) {
    rd->base = 0x7E6544;
    if (!pika_ow(r, rd->base + 25 * 0x10C + 0xB0)) return false;
    rd->src = SRC_HNS;
    return true;
}
static bool hns_mon(const struct rom* r, const struct reader* rd, int n, struct raw* m) {
    long rec = rd->base + (long) n * 0x10C, ow = rec + 0xB0;
    int w = u16(r, ow + 8);
    if (w != u16(r, ow + 10) || (w != 32 && w != 64)) return false;
    long images = ptr(r, ow + 0x1C);
    if (images < 0 || !smol(r, ptr(r, images), (size_t) (6 * w * w / 2), m->frames)) return false;
    long op = ptr(r, rec + 0xF8);
    if (op < 0 || !ok(r, op, 32)) return false;
    memcpy(m->owPal, r->b + op, 32);
    m->width = w;
    return smol(r, ptr(r, rec + 0x58), PD_MON_ART_PIC, m->front) && smol(r, ptr(r, rec + 0x5C), PD_MON_ART_PIC, m->back) &&
           pal(r, ptr(r, rec + 0x60), m->pal);
}

// Emerald Seaglass v3.0: gSpeciesInfo at 0x8F0780 (stride 0xD0), overworldData inline at +0xA4 (one LZ77 stream of all six
// frames), overworld palette +0xC8, frontPic +0x58 / backPic +0x60 / palette +0x68 (LZ77).
static bool sgl_find(const struct rom* r, struct reader* rd) {
    rd->base = 0x8F0780;
    long pika = rd->base + 25 * 0xD0 + 0xA4;
    if (!pika_ow(r, pika)) return false;
    long sheet = ptr(r, ptr(r, pika + 0x1C));
    if (sheet < 0 || r->b[sheet] != 0x10 || (u32(r, sheet) >> 8) != PD_MON_ART_FRAMES) return false;
    rd->src = SRC_SGL;
    return true;
}
static bool sgl_mon(const struct rom* r, const struct reader* rd, int n, struct raw* m) {
    long rec = rd->base + (long) n * 0xD0, ow = rec + 0xA4;
    int w = u16(r, ow + 8);
    if (u16(r, ow) != 0xFFFF || w != u16(r, ow + 10) || (w != 32 && w != 64)) return false;
    long images = ptr(r, ow + 0x1C);
    uint8_t* f = images < 0 ? NULL : lz(r, ptr(r, images), 6 * w * w / 2, NULL);
    if (!f) return false;
    memcpy(m->frames, f, (size_t) (6 * w * w / 2));
    free(f);
    m->width = w;
    return pal(r, ptr(r, rec + 0xC8), m->owPal) && pic(r, ptr(r, rec + 0x58), m->front) && pic(r, ptr(r, rec + 0x60), m->back) &&
           pal(r, ptr(r, rec + 0x68), m->pal);
}

// R.O.W.E. v2.x: followers are graphics ids whose record's paletteTag is 0x1800 + species, found by that; nine raw frame
// images (3..8 = S, S', N, N', W, W'); the palette by tag in sObjectEventSpritePalettes ({data, tag}, 0x1103 first, up to
// 0x11FF); battle pictures from the tables its ROM's own symbol table names.
static bool rowe_rec_ok(const struct rom* r, long t, int s) {
    long p = ptr(r, t + 4L * s);
    return p >= 0 && ok(r, p, 0x24) && u16(r, p) == 0xFFFF && u16(r, p + 2) == 0x1800 + s;
}
static bool rowe_find(const struct rom* r, struct reader* rd) {
    const long symAt = 0xFB0670;
    rd->fronts = rd->backs = rd->pals = -1;
    for (int i = 0; i < 600; i++) {
        long name = ptr(r, symAt + i * 8L);
        if (name < 0) break;
        const char* s = (const char*) r->b + name;
        size_t room = r->n - (size_t) name < 64 ? r->n - (size_t) name : 64;
        if (!memchr(s, 0, room)) break;
        long at = (long) u32(r, symAt + i * 8L + 4) - 0x08000000L;
        if (!strcmp(s, "gMonFrontPicTable")) rd->fronts = at;
        else if (!strcmp(s, "gMonBackPicTable")) rd->backs = at;
        else if (!strcmp(s, "gMonPaletteTable")) rd->pals = at;
    }
    if (rd->fronts < 0 || rd->backs < 0 || rd->pals < 0) return false;
    static const int PROBE[] = { 1, 2, 25, 151, 252, 386 };
    rd->table = -1;
    for (long t = 0; t + 4 * 1026 <= (long) r->n; t += 4) {
        if ((u32(r, t + 4) >> 25) != 4) continue;
        bool all = true;
        for (int k = 0; k < 6 && all; k++) all = rowe_rec_ok(r, t, PROBE[k]);
        if (all) { rd->table = t; break; }
    }
    if (rd->table < 0) return false;
    long list = -1;
    for (long t = 0; t + 16 <= (long) r->n; t += 4)
        if (u16(r, t + 4) == 0x1103 && u16(r, t + 12) == 0x1104 && ptr(r, t) >= 0 && ptr(r, t + 8) >= 0) { list = t; break; }
    if (list < 0) return false;
    for (int i = 0; i < 0x1000; i++) rd->palByTag[i] = -1;
    for (long o = list; ok(r, o, 8) && u16(r, o + 4) != 0x11FF; o += 8) {
        long p = ptr(r, o);
        if (p < 0) break;
        int tag = u16(r, o + 4);
        if (tag >= 0x1000 && tag < 0x2000) rd->palByTag[tag - 0x1000] = p; // the last one, as the app's map keeps
    }
    rd->src = SRC_ROWE;
    return true;
}
static bool rowe_mon(const struct rom* r, const struct reader* rd, int n, struct raw* m) {
    if (!rowe_rec_ok(r, rd->table, n)) return false;
    long rec = ptr(r, rd->table + 4L * n);
    int w = u16(r, rec + 8);
    if (w != u16(r, rec + 10) || (w != 32 && w != 64)) return false;
    long size = (long) w * w / 2, images = ptr(r, rec + 0x1C);
    if (images < 0) return false;
    for (int i = 0; i < 6; i++) {
        long at = ptr(r, images + 8L * (3 + i));
        if (at < 0 || u16(r, images + 8L * (3 + i) + 4) != size || !ok(r, at, size)) return false;
        memcpy(m->frames + i * size, r->b + at, (size_t) size);
    }
    int tag = u16(r, rec + 2);
    long op = tag >= 0x1000 && tag < 0x2000 ? rd->palByTag[tag - 0x1000] : -1;
    if (op < 0 || !ok(r, op, 32)) return false;
    memcpy(m->owPal, r->b + op, 32);
    m->width = w;
    return pic(r, ptr(r, rd->fronts + 8L * n), m->front) && pic(r, ptr(r, rd->backs + 8L * n), m->back) &&
           pal(r, ptr(r, rd->pals + 8L * n), m->pal);
}

// Recharged Yellow (pokefirered rebuilt with gcc): a flat array of 0x24-byte ObjectEventGraphicsInfo records by FireRed's
// species ids, its base loaded by the function that picks a follower's record (found by its first instructions, then the
// first `ldr rX, [pc, #]`), checked by shape (Unown's old slots empty). Frames one LZ77 stream; the overworld palette is the
// battle one; FireRed's ids go to national numbers through sSpeciesToNationalPokedexNum, found by its contents.
static long find_bytes(const struct rom* r, const uint8_t* needle, size_t len, long from) {
    for (long i = from; i >= 0 && (size_t) i + len <= r->n; i++) {
        const uint8_t* hit = memchr(r->b + i, needle[0], r->n - len + 1 - (size_t) i);
        if (!hit) return -1;
        i = hit - r->b;
        if (!memcmp(hit, needle, len)) return i;
    }
    return -1;
}
static bool ry_rec_ok(const struct rom* r, long base, int s) {
    long o = base + (long) s * 0x24;
    return (size_t) (base + (long) (s + 1) * 0x24) <= r->n && u16(r, o) == 0xFFFF && u16(r, o + 6) == 512 && u16(r, o + 8) == 32 &&
           u16(r, o + 10) == 32;
}
static bool ry_find(const struct rom* r, struct reader* rd) {
    static const uint8_t SIG[] = { 0x03, 0x04, 0x09, 0x06, 0x30, 0xB5, 0x1B, 0x0C, 0x08, 0x0E, 0xC9, 0x2B };
    long at = find_bytes(r, SIG, sizeof SIG, 0);
    if (at < 0 || find_bytes(r, SIG, sizeof SIG, at + 2) >= 0) return false;
    long ldr = -1;
    for (long o = at; o < at + 0x30; o += 2)
        if ((u16(r, o) >> 11) == 0x09) { ldr = o; break; }
    if (ldr < 0) return false;
    long base = ptr(r, ((ldr + 4) & ~3L) + (long) (u16(r, ldr) & 0xFF) * 4);
    if (base < 0) return false;
    static const int PROBE[] = { 0, 1, 25, 151, 251, 277, 411 };
    for (int k = 0; k < 7; k++)
        if (!ry_rec_ok(r, base, PROBE[k])) return false;
    for (long o = 252 * 0x24; o < 277 * 0x24; o++)
        if (r->b[base + o]) return false;
    // sSpeciesToNationalPokedexNum: species 1-251 are 1-251, then the old Unown slots 387-411, then Hoenn.
    uint8_t firsts[251 * 2];
    for (int i = 0; i < 251; i++) { firsts[i * 2] = (uint8_t) (i + 1); firsts[i * 2 + 1] = (uint8_t) ((i + 1) >> 8); }
    long s2n = -1;
    for (long o = find_bytes(r, firsts, sizeof firsts, 0); o >= 0; o = find_bytes(r, firsts, sizeof firsts, o + 2)) {
        bool unown = true;
        for (int i = 251; i < 276 && unown; i++) unown = u16(r, o + i * 2) == 387 + i - 251;
        if (!unown) continue;
        bool seen[387] = { false }, hoenn = true;
        for (int i = 276; i < 411 && hoenn; i++) {
            int v = u16(r, o + i * 2);
            hoenn = v >= 252 && v <= 386 && !seen[v];
            if (hoenn) seen[v] = true;
        }
        if (hoenn) { s2n = o; break; }
    }
    if (s2n < 0) return false;
    memset(rd->speciesOf, 0, sizeof rd->speciesOf);
    for (int sp = 1; sp <= 411; sp++) {
        int nat = u16(r, s2n + (sp - 1) * 2);
        if (nat >= 1 && nat <= PD_MON_ART_LAST && !rd->speciesOf[nat]) rd->speciesOf[nat] = sp;
    }
    rd->base = base;
    rd->fronts = ptr(r, 0x128);
    rd->backs = ptr(r, 0x12C);
    rd->pals = ptr(r, 0x130);
    if (rd->fronts < 0 || rd->backs < 0 || rd->pals < 0) return false;
    rd->src = SRC_RY;
    return true;
}
static bool ry_mon(const struct rom* r, const struct reader* rd, int n, struct raw* m) {
    int sp = rd->speciesOf[n];
    if (!sp || !ry_rec_ok(r, rd->base, sp)) return false;
    long images = ptr(r, rd->base + (long) sp * 0x24 + 0x1C);
    uint8_t* f = images < 0 ? NULL : lz(r, ptr(r, images), PD_MON_ART_FRAMES, NULL);
    if (!f) return false;
    memcpy(m->frames, f, PD_MON_ART_FRAMES);
    free(f);
    m->width = 32;
    if (!pal(r, ptr(r, rd->pals + 8L * sp), m->pal)) return false;
    memcpy(m->owPal, m->pal, 32);
    return pic(r, ptr(r, rd->fronts + 8L * sp), m->front) && pic(r, ptr(r, rd->backs + 8L * sp), m->back);
}

static bool reader_of(const struct rom* r, struct reader* rd) {
    rd->src = SRC_NONE;
    if (r->n < 0x200) return false;
    return hns_find(r, rd) || sgl_find(r, rd) || ry_find(r, rd) || rowe_find(r, rd);
}

static bool read_mon(const struct rom* r, const struct reader* rd, int n, struct raw* m) {
    switch (rd->src) {
    case SRC_HNS: return hns_mon(r, rd, n, m);
    case SRC_SGL: return sgl_mon(r, rd, n, m);
    case SRC_ROWE: return rowe_mon(r, rd, n, m);
    case SRC_RY: return ry_mon(r, rd, n, m);
    default: return false;
    }
}

// Six 64x64 frames as 32x32 ones: tile columns 2-5 and rows 4-7 (where a follower's feet are), only when every other tile
// of every frame is empty.
static bool crop64(const uint8_t* frames, uint8_t* out) {
    for (int f = 0; f < 6; f++)
        for (int ty = 0; ty < 8; ty++)
            for (int tx = 0; tx < 8; tx++) {
                const uint8_t* src = frames + f * 2048 + (ty * 8 + tx) * 32;
                if (tx >= 2 && tx <= 5 && ty >= 4 && ty <= 7)
                    memcpy(out + f * 512 + ((ty - 4) * 4 + tx - 2) * 32, src, 32);
                else
                    for (int k = 0; k < 32; k++)
                        if (src[k]) return false;
            }
    return true;
}

const char* pd_mon_art_source(const uint8_t* rom, size_t size) {
    static struct reader rd;
    struct rom r = { rom, size };
    return reader_of(&r, &rd) ? TAGS[rd.src] : NULL;
}

// ---- kept art ----

// One file a source, every species' record at its place, all zeros where the source has none: hundreds of small files took
// a card with large clusters many times their size.
#define PACK_SIZE ((long) PD_MON_ART_LAST * PD_MON_ART_SIZE)

static void pack_path(char* out, size_t outSize, const char* dir, enum source s) {
    snprintf(out, outSize, "%s/look/mon/%s.bin", dir, TAGS[s]);
}

static bool pack_kept(const char* dir, enum source s) {
    char file[1200];
    struct stat st;
    pack_path(file, sizeof file, dir, s);
    return stat(file, &st) == 0 && st.st_size == PACK_SIZE;
}

int pd_mon_art_keep(const uint8_t* rom, size_t size, const char* dir) {
    static struct reader rd;
    struct rom r = { rom, size };
    if (!dir || !*dir || !reader_of(&r, &rd) || pack_kept(dir, rd.src)) return 0;
    struct raw* m = malloc(sizeof *m);
    uint8_t* pack = calloc(1, PACK_SIZE);
    int kept = 0;
    int n = 1;
    for (; m && pack && n <= PD_MON_ART_LAST && !pd_romart_stop; n++) {
        uint8_t* out = pack + (long) (n - 1) * PD_MON_ART_SIZE;
        memset(m, 0, sizeof *m);
        if (!read_mon(&r, &rd, n, m)) continue;
        if (m->width == 32) memcpy(out, m->frames, PD_MON_ART_FRAMES);
        else if (!crop64(m->frames, out)) {
            memset(out, 0, PD_MON_ART_FRAMES);
            continue;
        }
        memcpy(out + PD_MON_ART_FRAMES, m->owPal, 32);
        memcpy(out + PD_MON_ART_FRAMES + 32, m->front, PD_MON_ART_PIC);
        memcpy(out + PD_MON_ART_FRAMES + 32 + PD_MON_ART_PIC, m->back, PD_MON_ART_PIC);
        memcpy(out + PD_MON_ART_FRAMES + 32 + 2 * PD_MON_ART_PIC, m->pal, 32);
        kept++;
    }
    free(m);
    if (kept && n > PD_MON_ART_LAST) { // stopped half way: the source is read again next time
        char file[1200], tmp[1210];
        snprintf(file, sizeof file, "%s/look", dir);
        mkdir(dir, 0755);
        mkdir(file, 0755);
        snprintf(file, sizeof file, "%s/look/mon", dir);
        mkdir(file, 0755);
        pack_path(file, sizeof file, dir, rd.src);
        snprintf(tmp, sizeof tmp, "%s.tmp", file);
        FILE* f = fopen(tmp, "wb");
        bool wrote = f && fwrite(pack, 1, PACK_SIZE, f) == PACK_SIZE;
        if (f && fclose(f) != 0) wrote = false;
#if defined(__3DS__) || defined(_WIN32)
        if (wrote) remove(file); // rename won't replace a file there
#endif
        if (!wrote || rename(tmp, file) != 0) {
            remove(tmp);
            kept = 0;
        }
    } else
        kept = 0;
    free(pack);
    return kept;
}

// [n] bytes of [national]'s record from the first source that has it.
static bool record_read(const char* dir, int national, uint8_t* out, size_t n) {
    if (!dir || !*dir || national < 1 || national > PD_MON_ART_LAST) return false;
    char file[1200];
    for (int s = 0; s < SRC_COUNT; s++) {
        if (!pack_kept(dir, s)) continue;
        pack_path(file, sizeof file, dir, s);
        FILE* f = fopen(file, "rb");
        if (!f) continue;
        const bool read = fseek(f, (long) (national - 1) * PD_MON_ART_SIZE, SEEK_SET) == 0 && fread(out, 1, n, f) == n;
        fclose(f);
        for (size_t i = 0; read && i < n; i++)
            if (out[i]) return true;
    }
    return false;
}

bool pd_mon_art_load(const char* dir, int national, uint8_t frames[PD_MON_ART_FRAMES], uint8_t palette[32]) {
    uint8_t head[PD_MON_ART_FRAMES + 32];
    if (!record_read(dir, national, head, sizeof head)) return false;
    memcpy(frames, head, PD_MON_ART_FRAMES);
    memcpy(palette, head + PD_MON_ART_FRAMES, 32);
    return true;
}

int pd_mon_art_sources(const char* dir) {
    int n = 0;
    for (int s = 0; dir && *dir && s < SRC_COUNT; s++) n += pack_kept(dir, s);
    return n;
}

bool pd_mon_art_record(const char* dir, int national, uint8_t record[PD_MON_ART_SIZE]) {
    return record_read(dir, national, record, PD_MON_ART_SIZE);
}
