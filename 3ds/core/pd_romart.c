#include "pd_romart.h"

#include <stdio.h>
#include <stdlib.h>
#include <string.h>

#include "pd_smol.h"
#include "pd_games.h"
#include "../../shared/src/commonMain/cpp/pk_rom_touch.h"

// --- finding blobs (RomArt.find) ---

// Both hosts (the 3DS's ARM11, the desktop) are little-endian: one unaligned
// load, where a byte-by-byte build was the scan's main cost.
static uint64_t u64le(const uint8_t* p) {
    uint64_t v;
    memcpy(&v, p, sizeof(v));
    return v;
}

static uint64_t fmix(uint64_t k) {
    k ^= k >> 33;
    k *= 0xFF51AFD7ED558CCDull;
    k ^= k >> 33;
    k *= 0xC4CEB9FE1A85EC53ull;
    k ^= k >> 33;
    return k;
}

static uint64_t head_hash(const uint8_t* p) {
    return fmix(u64le(p) ^ fmix(u64le(p + 8)));
}

#define PREFILTER 0x9E3779B97F4A7C15ull

static uint16_t prefilter(uint64_t a) {
    return (uint16_t) ((a * PREFILTER) >> 48);
}

// Four bytes a step (a table for each): a 32 MB game's took an Old 3DS 3 s a byte at a time.
uint32_t pd_crc32_add(uint32_t crc, const uint8_t* data, size_t len) {
    static uint32_t table[4][256];
    static volatile bool ready; // a second thread's first call may build the same tables again, never read half of them
    if (!ready) {
        for (uint32_t n = 0; n < 256; n++) {
            uint32_t c = n;
            for (int k = 0; k < 8; k++) c = (c & 1) ? 0xEDB88320u ^ (c >> 1) : c >> 1;
            table[0][n] = c;
        }
        for (int t = 1; t < 4; t++)
            for (uint32_t n = 0; n < 256; n++) table[t][n] = table[0][table[t - 1][n] & 0xFF] ^ (table[t - 1][n] >> 8);
        __sync_synchronize();
        ready = true;
    }
    uint32_t c = ~crc;
    for (; len && ((uintptr_t) data & 3); len--) c = table[0][(c ^ *data++) & 0xFF] ^ (c >> 8);
    for (; len >= 4; len -= 4, data += 4) {
        uint32_t v;
        memcpy(&v, data, 4);
        c ^= v;
        c = table[3][c & 0xFF] ^ table[2][c >> 8 & 0xFF] ^ table[1][c >> 16 & 0xFF] ^ table[0][c >> 24];
    }
    for (; len; len--) c = table[0][(c ^ *data++) & 0xFF] ^ (c >> 8);
    return ~c;
}

uint32_t pd_crc32(const uint8_t* data, size_t len) {
    return pd_crc32_add(0, data, len);
}

size_t pd_lz77(const uint8_t* src, size_t srcLen, uint8_t* dst, size_t dstLen) {
    // The most it can read: a flag byte in nine and the header.
    const size_t most = dstLen + dstLen / 8 + 64;
    pk_rom_touch(src, srcLen < most ? srcLen : most);
    if (srcLen < 4 || src[0] != 0x10) return 0;
    size_t size = src[1] | (size_t) src[2] << 8 | (size_t) src[3] << 16;
    if (size != dstLen) return 0;
    size_t in = 4, out = 0;
    while (out < size) {
        if (in >= srcLen) return 0;
        uint8_t flags = src[in++];
        for (int bit = 7; bit >= 0 && out < size; bit--) {
            if (flags >> bit & 1) {
                if (in + 1 >= srcLen) return 0;
                unsigned d = (unsigned) src[in] << 8 | src[in + 1];
                in += 2;
                size_t disp = (d & 0xFFF) + 1, len = (d >> 12) + 3;
                if (disp > out) return 0;
                for (size_t k = 0; k < len && out < size; k++, out++) dst[out] = dst[out - disp];
            } else {
                if (in >= srcLen) return 0;
                dst[out++] = src[in++];
            }
        }
    }
    return size;
}

// Decodes the blob that would start at off; true if its CRC matches.
static bool decode(const uint8_t* rom, size_t romSize, size_t off, const struct pd_blob_sig* sig, uint8_t* out) {
    pk_rom_touch(rom + off, romSize - off < sig->size ? romSize - off : sig->size);
    if (sig->lz) {
        return pd_lz77(rom + off, romSize - off, out, sig->size) == sig->size && pd_crc32(out, sig->size) == sig->crc;
    }
    if (sig->smol) {
        size_t got = (rom[off] & 0xF) == 8 ? pd_smol_tilemap(rom + off, romSize - off, out, sig->size)
                                           : pd_smol(rom + off, romSize - off, out, sig->size);
        return got == sig->size && pd_crc32(out, sig->size) == sig->crc;
    }
    if (off + sig->size > romSize) return false;
    memcpy(out, rom + off, sig->size);
    return pd_crc32(out, sig->size) == sig->crc;
}

static uint32_t u32le(const uint8_t* p) {
    uint32_t v;
    memcpy(&v, p, sizeof(v));
    return v;
}

#define ART_BLOCK 0x1000u // what's looked at in one go, inside the 3DS's 16 KB data cache

// Which places are worth a look: the ones whose eight bytes pass a wanted blob's prefilter.
struct art_filter {
    bool zeroHead;
    uint32_t few[256];       // the top 13 bits of the blobs' prefilters: small, so it stays in the cache
    uint32_t bits[2048];     // all 16
    uint64_t times[256];     // a byte times the prefilter's factor
    short first[256], *next; // the blobs by their prefilter's low byte: a chain each, -1 = its end
    uint16_t hits[ART_BLOCK];
};

// A search of the ROM for [n] blobs: the first copy of each, its offset in at[] (-1 = none) and, with [out], its decoded
// bytes (malloc'd). A step takes any stretch of the ROM; the stretches go in order.
struct pd_art_search {
    const uint8_t* rom;
    size_t size;
    const struct pd_blob_sig* const* sigs;
    int n, left;
    struct art_filter f;
    uint8_t** out;
    long* at;
    uint8_t* scratch; // without [out]: what each is decoded into to check it
};

static void art_end(struct pd_art_search* s) {
    if (!s) return;
    free(s->scratch);
    free(s->f.next);
    free(s);
}

// [f] (zeroed) for the blobs wanted, one without a size being none; the longest one's size, 0 = none or no memory.
static uint32_t filter_begin(struct art_filter* f, const struct pd_blob_sig* const* sigs, int n) {
    for (int i = 0; i < 256; i++) {
        f->times[i] = (uint64_t) i * PREFILTER;
        f->first[i] = -1;
    }
    uint32_t biggest = 0;
    f->next = malloc((size_t) (n > 0 ? n : 1) * sizeof(*f->next));
    for (int i = 0; f->next && i < n; i++) {
        const uint16_t p = sigs[i]->pre;
        if (!sigs[i]->size) continue;
        f->few[p >> 8] |= 1u << (p >> 3 & 31);
        f->bits[p >> 5] |= 1u << (p & 31);
        f->next[i] = f->first[p & 0xFF];
        f->first[p & 0xFF] = (short) i;
        // A run of zero bytes hashes to 0 and passes the prefilter of a blob whose
        // window starts with eight zeros (Emerald's girl's card palette): skip
        // those runs unless a blob's whole window is zeros.
        f->zeroHead |= sigs[i]->head == 0;
        if (sigs[i]->size > biggest) biggest = sigs[i]->size;
    }
    return biggest;
}

static struct pd_art_search* art_begin(const uint8_t* rom, size_t size, const struct pd_blob_sig* const* sigs, int n, uint8_t** out, long* at) {
    struct pd_art_search* s = calloc(1, sizeof(*s));
    for (int i = 0; i < n; i++) {
        if (out) out[i] = NULL;
        if (at) at[i] = -1;
    }
    if (!s) return NULL;
    s->rom = rom, s->size = size, s->sigs = sigs, s->n = s->left = n, s->out = out, s->at = at;
    const uint32_t biggest = filter_begin(&s->f, sigs, n);
    if (!s->f.next || (!out && !(s->scratch = malloc(biggest ? biggest : 1)))) {
        art_end(s);
        return NULL;
    }
    return s;
}

// The places in [from, to), at most ART_BLOCK of them, whose eight bytes pass the prefilter: their offsets from [from] into
// f->hits, the last place first. At least 16 bytes lie past each.
//
// This runs over every byte of the ROM, so without the prefilter's 64-bit product for each (13 s of an Old 3DS's first
// start of a 32 MB game): going backwards, the eight bytes at i are those at i + 1 times 256, plus the byte at i, less what
// falls out of the 64 bits - and so is their product. A run of one repeated word (a hack's empty space) is looked at once.
static int art_filter(struct art_filter* f, const uint8_t* rom, size_t from, size_t to) {
    const uint32_t *few = f->few, *bits = f->bits;
    const uint64_t* times = f->times;
    const bool zeros = !f->zeroHead;
    int hits = 0, run = -1; // [before] is no word of the ROM yet
    uint64_t p = u64le(rom + to) * PREFILTER;
    uint32_t before = 0;
    size_t i = to;
#define ART_PLACE(byte, at) do { \
        p = (p << 8) + times[byte]; \
        const uint32_t top_ = (uint32_t) (p >> 32); \
        if ((few[top_ >> 24] >> (top_ >> 19 & 31) & 1) && (bits[top_ >> 21] >> (top_ >> 16 & 31) & 1)) f->hits[hits++] = (uint16_t) ((at) - from); \
    } while (0)
    for (; i > from && (i & 3); i--) ART_PLACE(rom[i - 1], i - 1);
    for (; i >= from + 4; i -= 4) {
        const uint32_t w = u32le(rom + i - 4);
        run = w == before ? run + 1 : 0;
        before = w;
        // The same word as the four after it: the same four products as the last four places, which were no hits - or
        // sixteen zeros at each, which no blob starts with.
        if (run >= 4 && (!w ? zeros : !hits || f->hits[hits - 1] >= i + 4 - from)) continue;
        ART_PLACE(w >> 24, i - 1);
        ART_PLACE(w >> 16 & 0xFF, i - 2);
        ART_PLACE(w >> 8 & 0xFF, i - 3);
        ART_PLACE(w & 0xFF, i - 4);
    }
    for (; i > from; i--) ART_PLACE(rom[i - 1], i - 1);
#undef ART_PLACE
    return hits;
}

static void art_try(struct pd_art_search* s, size_t i) {
    const uint8_t* at = s->rom + i;
    const uint64_t a = u64le(at);
    if (!s->f.zeroHead && !a && !u64le(at + 8)) return;
    const uint16_t pre = prefilter(a);
    uint64_t h = 0;
    for (int k = s->f.first[pre & 0xFF]; k >= 0; k = s->f.next[k]) {
        const struct pd_blob_sig* sig = s->sigs[k];
        if (sig->pre != pre || i < sig->headOff || (s->out ? s->out[k] != NULL : s->at[k] >= 0)) continue;
        if (!h) h = head_hash(at);
        if (sig->head != h) continue;
        uint8_t* buf = s->out ? malloc(sig->size) : s->scratch;
        if (buf && decode(s->rom, s->size, i - sig->headOff, sig, buf)) {
            if (s->out) s->out[k] = buf;
            if (s->at) s->at[k] = (long) (i - sig->headOff);
            s->left--;
        } else if (s->out) {
            free(buf);
        }
    }
}

static void art_step(struct pd_art_search* s, size_t from, size_t to) {
    if (s->size < 16) return;
    if (to > s->size - 15) to = s->size - 15;
    while (from < to && s->left > 0) {
        const size_t end = to - from < ART_BLOCK ? to : from + ART_BLOCK;
        for (int n = art_filter(&s->f, s->rom, from, end); n > 0 && s->left > 0; n--) art_try(s, from + s->f.hits[n - 1]);
        from = end;
    }
}

// Scans the ROM once for every wanted blob; each found one is decoded into
// out[i] (malloc'd, sig.size bytes), the rest left NULL; [at] (when given) where each starts, -1 = not found.
static void find_blobs(const uint8_t* rom, size_t size, const struct pd_blob_sig* const* sigs, int n, uint8_t** out, long* at) {
    struct pd_art_search* s = art_begin(rom, size, sigs, n, out, at);
    for (size_t i = 0; s && i < size && s->left > 0; i += PK_ROM_PIECE) {
        pk_rom_walk(rom, size, i, 64);
        art_step(s, i, size - i < PK_ROM_PIECE ? size : i + PK_ROM_PIECE);
    }
    art_end(s);
}

// Every blob there is, for a game not known yet (pd_rom_scan.c reads its ROM once for everything): which of them it
// needs is worked out after, from [everyAt].
static char everySha1[41];
static long everyAt[PD_BLOB_COUNT];

struct pd_art_search* pd_romart_every_begin(const uint8_t* rom, size_t size) {
    static const struct pd_blob_sig* sigs[PD_BLOB_COUNT];
    for (int i = 0; i < PD_BLOB_COUNT; i++) sigs[i] = &pd_blob_sigs[i];
    everySha1[0] = 0;
    return art_begin(rom, size, sigs, PD_BLOB_COUNT, NULL, everyAt);
}

void pd_romart_every_step(struct pd_art_search* s, size_t from, size_t to) {
    if (s) art_step(s, from, to);
}

void pd_romart_every_end(struct pd_art_search* s, const char* sha1) {
    if (s) snprintf(everySha1, sizeof(everySha1), "%s", sha1);
    art_end(s);
}

void pd_romart_find(const struct pd_game* g, const struct pd_blob_sig* const* sigs, int n, uint8_t** out) {
    find_blobs(g->rom, g->romSize, sigs, n, out, NULL);
}

void pd_romart_find_at(const struct pd_game* g, const struct pd_blob_sig* const* sigs, int n, uint8_t** out, long* at) {
    find_blobs(g->rom, g->romSize, sigs, n, out, at);
}

volatile bool pd_romart_stop;

int pd_romart_find_every(const uint8_t* rom, size_t size, const struct pd_blob_sig* sig, long* at, int cap) {
    int n = 0;
    pd_romart_find_all(rom, size, &sig, 1, &at, &n, cap);
    return n;
}

// The prefilter's product at every place, and every blob compared at each place of an empty space's zeros (one hero's sheet
// starts with eight), were 24 s of a New 3DS's first start of Emerald (2026-12-24): the art's own filter goes by both.
bool pd_romart_find_all(const uint8_t* rom, size_t size, const struct pd_blob_sig* const* sigs, int n, long** at, int* count,
                        int cap) {
    int left = 0; // blobs with room for another copy
    for (int k = 0; k < n; k++) {
        count[k] = 0;
        left += sigs[k]->size && cap > 0;
    }
    if (!left || size < 16) return true;
    struct art_filter* f = calloc(1, sizeof *f); // its own: a scan on another thread may be running
    if (!f) return false;
    const uint32_t biggest = filter_begin(f, sigs, n);
    uint8_t* buf = f->next ? malloc(biggest) : NULL;
    bool all = buf != NULL;
    const size_t end = size - 15;
    for (size_t from = 0; buf && from < end && left; from += ART_BLOCK) {
        if (!(from & (PK_ROM_PIECE - 1)) && pd_romart_stop) {
            all = false;
            break;
        }
        pk_rom_walk(rom, size, from, 64);
        for (int hits = art_filter(f, rom, from, end - from < ART_BLOCK ? end : from + ART_BLOCK); hits > 0; hits--) {
            const size_t i = from + f->hits[hits - 1];
            const uint64_t a = u64le(rom + i);
            if (!f->zeroHead && !a && !u64le(rom + i + 8)) continue;
            const uint16_t pre = prefilter(a);
            uint64_t h = 0;
            for (int k = f->first[pre & 0xFF]; k >= 0; k = f->next[k]) {
                const struct pd_blob_sig* sig = sigs[k];
                if (sig->pre != pre || i < sig->headOff || count[k] >= cap) continue;
                if (!h) h = head_hash(rom + i);
                if (sig->head != h || !decode(rom, size, i - sig->headOff, sig, buf)) continue;
                at[k][count[k]++] = (long) (i - sig->headOff);
                left -= count[k] == cap;
            }
        }
    }
    free(buf);
    free(f->next);
    free(f);
    return all;
}

bool pd_romart_decode(const uint8_t* rom, size_t size, long off, const struct pd_blob_sig* sig, uint8_t* out) {
    return off >= 0 && (size_t) off < size && decode(rom, size, (size_t) off, sig, out);
}

// Where a game's blobs sit, kept per ROM (by its SHA-1) once found: the pass over a 32 MB ROM cost a 3DS a second or more on
// every start. A text file: "romart 1 <blob count> <signatures' key>", then a line a wanted blob, "<blob> <offset>" (-1: not in this ROM).
// Each one read back is decoded and its CRC checked again; anything off and it's the scan as before.
static char cacheDir[256];

void pd_romart_cache_dir(const char* dir) {
    snprintf(cacheDir, sizeof(cacheDir), "%s", dir ? dir : "");
}

// The signatures the offsets were found with: new ones (a regenerated table) mean a new scan.
static uint32_t sig_key(void) {
    uint32_t k = 2166136261u;
    for (int i = 0; i < PD_BLOB_COUNT; i++) k = (k ^ pd_blob_sigs[i].crc ^ (uint32_t) pd_blob_sigs[i].size) * 16777619u;
    return k;
}

static bool cache_path(const struct pd_game* g, char* path, size_t len) {
    if (!cacheDir[0] || strlen(g->sha1) != 40) return false;
    snprintf(path, len, "%s/%s.art", cacheDir, g->sha1);
    return true;
}

static bool fact_path(const struct pd_game* g, const char* name, char* path, size_t len) {
    if (!cacheDir[0] || strlen(g->sha1) != 40) return false;
    snprintf(path, len, "%s/%s.%s", cacheDir, g->sha1, name);
    return true;
}

bool pd_romart_facts_get(const struct pd_game* g, const char* name, uint32_t* values, int n) {
    char path[320];
    if (!fact_path(g, name, path, sizeof(path))) return false;
    FILE* f = fopen(path, "r");
    if (!f) return false;
    int got = 0;
    for (unsigned v; got < n && fscanf(f, "%x", &v) == 1; got++) values[got] = v;
    fclose(f);
    return got == n;
}

void pd_romart_facts_set(const struct pd_game* g, const char* name, const uint32_t* values, int n) {
    char path[320];
    if (!fact_path(g, name, path, sizeof(path))) return;
    FILE* f = fopen(path, "w");
    if (!f) return;
    for (int i = 0; i < n; i++) fprintf(f, "%08x\n", (unsigned) values[i]);
    fclose(f);
}

bool pd_romart_fact_get(const struct pd_game* g, const char* name, uint32_t* value) {
    uint32_t v;
    if (!pd_romart_facts_get(g, name, &v, 1)) return false;
    *value = v;
    return true;
}

void pd_romart_fact_set(const struct pd_game* g, const char* name, uint32_t value) { pd_romart_facts_set(g, name, &value, 1); }

bool pd_romart_kept(const struct pd_game* g) {
    char path[320];
    FILE* f = cache_path(g, path, sizeof(path)) ? fopen(path, "r") : NULL;
    if (!f) return false;
    int version = 0, count = 0;
    unsigned key = 0;
    bool ok = fscanf(f, "romart %d %d %x", &version, &count, &key) == 3 && version == 1 && count == PD_BLOB_COUNT && key == sig_key();
    fclose(f);
    return ok;
}

static bool cache_read(const struct pd_game* g, const struct pd_blob_sig* const* sigs, const int* wanted, int n, uint8_t** out) {
    char path[320];
    if (!cache_path(g, path, sizeof(path))) return false;
    FILE* f = fopen(path, "r");
    if (!f) return false;
    int version = 0, count = 0;
    unsigned key = 0;
    bool ok = fscanf(f, "romart %d %d %x", &version, &count, &key) == 3 && version == 1 && count == PD_BLOB_COUNT && key == sig_key();
    for (int i = 0; i < n; i++) out[i] = NULL;
    for (int i = 0; ok && i < n; i++) {
        int blob = -1;
        long off = -1;
        if (fscanf(f, "%d %ld", &blob, &off) != 2 || blob != wanted[i] || off < -1 || (off >= 0 && (size_t) off >= g->romSize)) {
            ok = false;
            break;
        }
        if (off < 0) continue;
        out[i] = malloc(sigs[i]->size);
        if (!out[i] || !decode(g->rom, g->romSize, (size_t) off, sigs[i], out[i])) ok = false;
    }
    fclose(f);
    if (!ok)
        for (int i = 0; i < n; i++) {
            free(out[i]);
            out[i] = NULL;
        }
    return ok;
}

static void cache_write(const struct pd_game* g, const int* wanted, int n, const long* at) {
    char path[320], temp[330];
    if (!cache_path(g, path, sizeof(path))) return;
    snprintf(temp, sizeof(temp), "%s.tmp", path);
    FILE* f = fopen(temp, "w");
    if (!f) return;
    bool ok = fprintf(f, "romart 1 %d %08x\n", PD_BLOB_COUNT, (unsigned) sig_key()) > 0;
    for (int i = 0; ok && i < n; i++) ok = fprintf(f, "%d %ld\n", wanted[i], at[i]) > 0;
    ok = fclose(f) == 0 && ok;
    if (ok) {
        remove(path);
        ok = rename(temp, path) == 0;
    }
    if (!ok) remove(temp);
}

// --- the cache: every blob of the game's family, found in one pass ---

static uint8_t* found[PD_BLOB_COUNT];
static unsigned foundRom;

void pd_romart_scan(const struct pd_game* g) {
    unsigned rom = pd_rom_id(g);
    if (foundRom == rom) return;
    for (int i = 0; i < PD_BLOB_COUNT; i++) {
        free(found[i]);
        found[i] = NULL;
    }
    foundRom = rom;
    int family = g->kind == PD_GAME_FIRERED ? PD_BLOB_FIRERED : g->kind == PD_GAME_EMERALD ? PD_BLOB_EMERALD : 0;
    if (!rom || !family) return;
    // The party's art: only what this game's slots and backdrop are made of, so a ROM that has it all stops the pass early.
    bool party[PD_BLOB_COUNT] = { [PD_FR_HOLD_GFX] = true, [PD_FR_HOLD_PAL] = true };
    const struct pd_game_entry* e = g->entry;
    const struct pd_party_style* st = e ? e->partyStyle : NULL;
    if (st) {
        const short blobs[] = { st->gfx, st->pal, st->slotMain, st->slotNoHp, st->slotEmpty, st->ball, st->ballPal, st->status, st->statusPal, st->font };
        for (size_t i = 0; i < sizeof(blobs) / sizeof(*blobs); i++)
            if (blobs[i] >= 0) party[blobs[i]] = true;
    }
    for (int i = 0; e && i < e->partyBackdropCount; i++) {
        party[e->partyBackdrops[i].gfx] = true;
        party[e->partyBackdrops[i].pal] = true;
        party[e->partyBackdrops[i].map] = true;
    }
    int wanted[PD_BLOB_COUNT], n = 0;
    const struct pd_blob_sig* sigs[PD_BLOB_COUNT];
    static uint8_t* decoded[PD_BLOB_COUNT];
    for (int i = 0; i < PD_BLOB_COUNT; i++) {
        if ((pd_blob_sigs[i].family & family) || party[i]) {
            sigs[n] = &pd_blob_sigs[i];
            wanted[n++] = i;
        }
    }
    if (!cache_read(g, sigs, wanted, n, decoded)) {
        static long at[PD_BLOB_COUNT];
        if (everySha1[0] && !strcmp(everySha1, g->sha1)) {
            for (int i = 0; i < n; i++) {
                at[i] = everyAt[wanted[i]];
                decoded[i] = at[i] < 0 ? NULL : malloc(sigs[i]->size);
                if (decoded[i] && !decode(g->rom, g->romSize, (size_t) at[i], sigs[i], decoded[i])) {
                    free(decoded[i]);
                    decoded[i] = NULL;
                }
            }
        } else {
            find_blobs(g->rom, g->romSize, sigs, n, decoded, at);
        }
        cache_write(g, wanted, n, at);
    }
    for (int i = 0; i < n; i++) found[wanted[i]] = decoded[i];
}

const uint8_t* pd_romart_blob(const struct pd_game* g, enum pd_blob b) {
    pd_romart_scan(g);
    return b >= 0 && b < PD_BLOB_COUNT ? found[b] : NULL;
}

