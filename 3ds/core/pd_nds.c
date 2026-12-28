#include "pd_nds.h"

#include <stdlib.h>
#include <string.h>

#include "pd_save_ds.h"

static uint32_t u16(const uint8_t* b, size_t o) { return (uint32_t) b[o] | ((uint32_t) b[o + 1] << 8); }
static uint32_t u32(const uint8_t* b, size_t o) { return u16(b, o) | (u16(b, o + 2) << 16); }

bool pd_nds_open(struct pd_nds* n, pd_nds_read_fn read, void* ctx) {
    memset(n, 0, sizeof *n);
    n->read = read;
    n->ctx = ctx;
    uint8_t h[0x50];
    if (read(ctx, 0, h, sizeof h) != sizeof h) return false;
    memcpy(n->header, h, sizeof n->header);
    n->fntOff = u32(h, 0x40);
    n->fntLen = u32(h, 0x44);
    n->fatOff = u32(h, 0x48);
    return n->fntLen >= 8 && n->fntLen < (1u << 24);
}

bool pd_nds_find(const struct pd_nds* n, const char* path, uint32_t* off, uint32_t* len) {
    uint8_t* fnt = malloc(n->fntLen);
    if (!fnt) return false;
    bool ok = false;
    if (n->read(n->ctx, n->fntOff, fnt, n->fntLen) != n->fntLen) goto done;
    uint32_t id = 0xF000;
    while (*path == '/') path++;
    while (*path) {
        const char* end = strchr(path, '/');
        size_t nl = end ? (size_t) (end - path) : strlen(path);
        uint32_t entry = (id & 0xFFF) * 8;
        if (entry + 8 > n->fntLen) goto done;
        uint32_t p = u32(fnt, entry);
        uint32_t fileId = u16(fnt, entry + 4);
        int found = -1;
        for (;;) {
            if (p >= n->fntLen) goto done;
            uint32_t l = fnt[p++];
            if (l == 0) break;
            bool isDir = (l & 0x80) != 0;
            uint32_t sl = l & 0x7F;
            if (p + sl + (isDir ? 2 : 0) > n->fntLen) goto done;
            bool same = sl == nl && !memcmp(fnt + p, path, nl);
            p += sl;
            if (isDir) {
                uint32_t sub = u16(fnt, p);
                p += 2;
                if (same) { found = (int) sub; break; }
            } else {
                if (same) { found = (int) fileId; break; }
                fileId++;
            }
        }
        if (found < 0) goto done;
        id = (uint32_t) found;
        path += nl;
        while (*path == '/') path++;
    }
    uint8_t fat[8];
    if (n->read(n->ctx, n->fatOff + id * 8, fat, 8) != 8) goto done;
    uint32_t s = u32(fat, 0), e = u32(fat, 4);
    if (e <= s) goto done;
    *off = s;
    *len = e - s;
    ok = true;
done:
    free(fnt);
    return ok;
}

#define UNPACKED_MAX (4u << 20)

uint8_t* pd_nds_unpack(uint8_t* d, uint32_t* len) {
    const uint32_t size = *len;
    uint8_t* out = NULL;
    if (size >= 8) {
        const uint32_t word = u32(d, size - 8), grow = u32(d, size - 4), head = word >> 24, packed = word & 0xFFFFFF;
        if (grow <= UNPACKED_MAX && packed <= size && head <= packed && (out = malloc(size + grow))) {
            uint32_t src = size - head, dst = size + grow;
            const uint32_t end = size - packed;
            bool ok = true;
            memcpy(out, d, size);
            memset(out + size, 0, grow);
            while (ok && src > end) {
                uint8_t flags = d[--src];
                for (int bit = 0; bit < 8 && ok && src > end; bit++, flags = (uint8_t) (flags << 1)) {
                    if (flags & 0x80) {
                        if (src < 2) { ok = false; break; }
                        src -= 2;
                        const uint32_t v = u16(d, src), n = (v >> 12) + 3, back = (v & 0xFFF) + 3;
                        if (dst < n || dst - 1 + back >= size + grow) { ok = false; break; }
                        for (uint32_t i = 0; i < n; i++) dst--, out[dst] = out[dst + back];
                    } else if (dst) {
                        out[--dst] = d[--src];
                    } else {
                        ok = false;
                    }
                }
            }
            *len = size + grow;
            if (!ok) {
                free(out);
                out = NULL;
            }
        }
    }
    free(d);
    return out;
}

uint8_t* pd_nds_arm9(const struct pd_nds* n, uint32_t* len) {
    uint8_t h[0x10];
    if (n->read(n->ctx, 0x20, h, sizeof h) != sizeof h) return NULL;
    const uint32_t off = u32(h, 0), ram = u32(h, 8), size = u32(h, 12);
    uint8_t* b = size >= 8 && size <= UNPACKED_MAX ? malloc(size) : NULL;
    if (!b || n->read(n->ctx, off, b, size) != size) {
        free(b);
        return NULL;
    }
    *len = size;
    // The module parameters sit 0x1C before the nitro code's magic; +0x14 is where the packed part ends in RAM (0: not packed).
    for (uint32_t i = 0x1C; i + 8 <= size; i += 4) {
        if (u32(b, i) != 0xDEC00621u || u32(b, i + 4) != 0x2106C0DEu) continue;
        const uint32_t end = u32(b, i - 0x1C + 0x14), packed = end - ram;
        if (!end) return b;
        uint8_t* front = packed >= 8 && packed <= size ? malloc(packed) : NULL;
        uint32_t frontLen = packed;
        if (front) memcpy(front, b, packed);
        front = front ? pd_nds_unpack(front, &frontLen) : NULL;
        uint8_t* all = front ? realloc(front, frontLen + (size - packed)) : NULL;
        if (all) {
            memcpy(all + frontLen, b + packed, size - packed);
            *len = frontLen + (size - packed);
        } else {
            free(front);
        }
        free(b);
        return all;
    }
    return b;
}

bool pd_narc_open(struct pd_narc* a, const struct pd_nds* n, const char* path) {
    uint32_t off, len;
    memset(a, 0, sizeof *a);
    if (!pd_nds_find(n, path, &off, &len)) return false;
    uint8_t h[0x20];
    if (len < sizeof h || n->read(n->ctx, off, h, sizeof h) != sizeof h || memcmp(h, "NARC", 4)) return false;
    uint32_t o = u16(h, 0x0C);
    if (o + 12 > sizeof h || memcmp(h + o, "BTAF", 4)) return false; // the BTAF header is read from h
    a->nds = n;
    a->fatOff = off + o + 12;
    a->count = u16(h, o + 8);
    uint32_t btaf = u32(h, o + 4);
    uint8_t b[8];
    if (n->read(n->ctx, off + o + btaf, b, 8) != 8 || memcmp(b, "BTNF", 4)) return false;
    a->dataOff = off + o + btaf + u32(b, 4) + 8;
    return true;
}

bool pd_narc_member(const struct pd_narc* a, uint32_t i, uint32_t* off, uint32_t* len) {
    uint8_t e[8];
    if (i >= a->count || a->nds->read(a->nds->ctx, a->fatOff + i * 8, e, 8) != 8) return false;
    uint32_t s = u32(e, 0), t = u32(e, 4);
    if (t < s) return false;
    *off = a->dataOff + s;
    *len = t - s;
    return true;
}

uint32_t pd_narc_read(const struct pd_narc* a, uint32_t i, void* buf, size_t cap) {
    uint32_t off, len;
    if (!pd_narc_member(a, i, &off, &len) || len > cap) return 0;
    return a->nds->read(a->nds->ctx, off, buf, len) == len ? len : 0;
}

bool pd_msg_load(struct pd_msg* m, const struct pd_narc* a, uint32_t i) {
    memset(m, 0, sizeof *m);
    uint32_t off, len;
    if (!pd_narc_member(a, i, &off, &len) || len < 4 || len > (1u << 20)) return false;
    uint8_t* f = malloc(len);
    if (!f) return false;
    bool ok = false;
    uint32_t* offs = NULL;
    char* pool = NULL;
    if (a->nds->read(a->nds->ctx, off, f, len) != len) goto done;
    uint32_t count = u16(f, 0), key = u16(f, 2);
    if (4 + (uint64_t) count * 8 > len) goto done;
    offs = malloc((count + 1) * sizeof *offs);
    // A code is 2 bytes and at most 4 bytes of UTF-8 (usually 1-3). pool[0] is an empty line: a line with no room left
    // (lines may share their text, so a file can ask for more than this) points there.
    size_t cap = len * 2 + 8, used = 1;
    pool = malloc(cap);
    if (!offs || !pool) goto done;
    pool[0] = 0;
    for (uint32_t k = 0; k < count; k++) {
        uint32_t n = k + 1;
        uint32_t x = (765u * n * key) & 0xFFFF;
        x |= x << 16;
        uint32_t lo = u32(f, 4 + k * 8) ^ x, ln = u32(f, 8 + k * 8) ^ x;
        offs[k] = 0;
        if (lo > len || ln > len || (uint64_t) lo + (uint64_t) ln * 2 > len || used >= cap) continue;
        offs[k] = (uint32_t) used;
        uint32_t seed = (n * 596947u) & 0xFFFF;
        uint32_t codes = ln;
        for (uint32_t j = 0; j < codes; j++) {
            uint32_t c = u16(f, lo + j * 2) ^ ((seed + 18749u * j) & 0xFFFF);
            if (c == 0xFFFF) break;
            if (c == 0xFFFE) {
                if (j + 2 >= codes) break;
                uint32_t args = u16(f, lo + (j + 2) * 2) ^ ((seed + 18749u * (j + 2)) & 0xFFFF);
                j += 2 + args;
                continue;
            }
            const char* s = pd_ds_char_utf8(c);
            size_t l = strlen(s);
            if (used + l + 1 > cap) break;
            memcpy(pool + used, s, l);
            used += l;
        }
        pool[used++] = 0; // room kept by the checks above
    }
    offs[count] = (uint32_t) used;
    char* shrunk = realloc(pool, used ? used : 1);
    m->count = count;
    m->off = offs;
    m->pool = shrunk ? shrunk : pool;
    m->poolBytes = (uint32_t) used;
    offs = NULL;
    pool = NULL;
    ok = true;
done:
    free(f);
    free(offs);
    free(pool);
    return ok;
}

static size_t put_utf8(char* out, unsigned c) {
    if (c == 0x246D) c = 0x2642;
    else if (c == 0x246E) c = 0x2640;
    if (c < 0x80) { out[0] = (char) c; return 1; }
    if (c < 0x800) { out[0] = (char) (0xC0 | c >> 6); out[1] = (char) (0x80 | (c & 63)); return 2; }
    out[0] = (char) (0xE0 | c >> 12);
    out[1] = (char) (0x80 | ((c >> 6) & 63));
    out[2] = (char) (0x80 | (c & 63));
    return 3;
}

bool pd_msg_load5(struct pd_msg* m, const struct pd_narc* a, uint32_t i) {
    memset(m, 0, sizeof *m);
    uint32_t off, len;
    if (!pd_narc_member(a, i, &off, &len) || len < 0x10 || len > (1u << 20)) return false;
    uint8_t* f = malloc(len);
    uint16_t* codes = malloc(len / 2 * sizeof *codes);
    size_t cap = len * 2 + 8, used = 1; // pool[0]: the empty line, as in pd_msg_load
    char* pool = malloc(cap);
    bool ok = false;
    uint32_t* offs = NULL;
    if (!f || !codes || !pool || a->nds->read(a->nds->ctx, off, f, len) != len) goto done;
    pool[0] = 0;
    uint32_t count = u16(f, 2), section = u32(f, 0x0C);
    offs = malloc((count + 1) * sizeof *offs);
    if (!offs) goto done;
    for (uint32_t k = 0; k < count; k++) {
        offs[k] = 0;
        uint64_t e = (uint64_t) section + 4 + (uint64_t) k * 8;
        if (e + 8 > len || used + 4 >= cap) continue;
        uint64_t lo = (uint64_t) section + u32(f, (size_t) e);
        uint32_t n = u16(f, (size_t) e + 4);
        if (n == 0 || lo + (uint64_t) n * 2 > len) continue;
        offs[k] = (uint32_t) used;
        for (uint32_t j = 0; j < n; j++) codes[j] = (uint16_t) u16(f, (size_t) lo + j * 2);
        uint32_t key = codes[n - 1] ^ 0xFFFFu;
        for (uint32_t j = n; j-- > 0;) {
            codes[j] ^= (uint16_t) key;
            key = ((key >> 3) | (key << 13)) & 0xFFFF;
        }
        for (uint32_t j = 0; j < n && used + 4 < cap; j++) {
            unsigned c = codes[j];
            if (c == 0xFFFF) break;
            if (c == 0xFFFE) pool[used++] = '\n';
            else if (c == 0xF000) {
                j += 2 + (j + 2 < n ? codes[j + 2] : 0);
            } else if (c == 0xF100) {
                uint64_t bits = 0;
                int have = 0;
                bool done = false;
                for (j++; j < n && !done; j++) {
                    bits |= (uint64_t) codes[j] << have;
                    have += 16;
                    while (have >= 9) {
                        unsigned ch = bits & 0x1FF;
                        bits >>= 9;
                        have -= 9;
                        if (ch == 0x1FF || used + 4 >= cap) { done = true; break; }
                        used += put_utf8(pool + used, ch);
                    }
                }
                break;
            } else used += put_utf8(pool + used, c);
        }
        pool[used++] = 0; // the loops stop with 2 bytes or more to spare
    }
    offs[count] = (uint32_t) used;
    char* shrunk = realloc(pool, used ? used : 1);
    m->count = count;
    m->off = offs;
    m->pool = shrunk ? shrunk : pool;
    m->poolBytes = (uint32_t) used;
    offs = NULL;
    pool = NULL;
    ok = true;
done:
    free(f);
    free(codes);
    free(offs);
    free(pool);
    return ok;
}

void pd_msg_free(struct pd_msg* m) {
    free(m->off);
    free(m->pool);
    memset(m, 0, sizeof *m);
}

const char* pd_msg_line(const struct pd_msg* m, uint32_t n) { return n < m->count ? m->pool + m->off[n] : ""; }
