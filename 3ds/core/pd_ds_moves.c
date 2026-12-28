#include "pd_ds_moves.h"

#include <stdlib.h>
#include <string.h>

#define MAX_MOVE 1023
#define FILE_MAX (4u << 20)

static uint32_t u16(const uint8_t* b, size_t o) { return (uint32_t) b[o] | (uint32_t) b[o + 1] << 8; }
static uint32_t u32(const uint8_t* b, size_t o) { return u16(b, o) | u16(b, o + 2) << 16; }

static uint8_t* bytes(const struct pd_nds* n, uint32_t off, uint32_t len) {
    uint8_t* b = len && len <= FILE_MAX ? malloc(len) : NULL;
    if (b && n->read(n->ctx, off, b, len) != len) {
        free(b);
        b = NULL;
    }
    return b;
}

// ARM9 overlay [id], unpacked (NdsArt.overlay).
static uint8_t* overlay(const struct pd_nds* n, uint32_t id, uint32_t* len) {
    uint8_t h[8], e[32], fat[8];
    if (n->read(n->ctx, 0x50, h, 8) != 8 || id * 32 + 32 > u32(h, 4) || n->read(n->ctx, u32(h, 0) + id * 32, e, 32) != 32 ||
        n->read(n->ctx, n->fatOff + u32(e, 0x18) * 8, fat, 8) != 8 || u32(fat, 4) <= u32(fat, 0))
        return NULL;
    *len = u32(fat, 4) - u32(fat, 0);
    uint8_t* b = bytes(n, u32(fat, 0), *len);
    return b && e[0x1F] & 1 ? pd_nds_unpack(b, len) : b;
}

static bool add(uint16_t row[PD_DS_MOVES_EGGS], uint32_t move) {
    int n = 0;
    for (; n < PD_DS_MOVES_EGGS && row[n]; n++)
        if (row[n] == move) return true;
    if (n >= PD_DS_MOVES_EGGS - 1) return false;
    row[n] = (uint16_t) move;
    return true;
}

static void clear(struct pd_ds_moves* m) { memset(m->eggs, 0, PD_DS_MOVES_SPECIES * sizeof *m->eggs); }

// Species words (20000 + the id) and moves to 0xFFFF, from No.1's: anywhere in [b].
static bool egg_words(struct pd_ds_moves* m, const uint8_t* b, uint32_t len) {
    for (uint32_t at = 0; at + 4 <= len; at += 2) {
        if (u16(b, at) != 20001) continue;
        clear(m);
        uint8_t seen[8192] = { 0 }; // a species' first row is the one the game takes
        int count = 0, row = -1;
        for (uint32_t o = at; o + 2 <= len; o += 2) {
            const uint32_t w = u16(b, o);
            if (w == 0xFFFF) {
                if (count >= 100) return true;
                break;
            }
            if (w > 20000) {
                const uint32_t s = w - 20000;
                row = -1;
                if (!(seen[s / 8] >> (s % 8) & 1)) {
                    seen[s / 8] |= (uint8_t) (1 << (s % 8));
                    count++;
                    if (s < PD_DS_MOVES_SPECIES) row = (int) s;
                }
            } else if (w < 1 || w > MAX_MOVE || (row >= 0 && !add(m->eggs[row], w))) {
                break;
            }
        }
    }
    return false;
}

// Gen 5's: a member a species, a u16 count and as many moves.
static bool egg_members(struct pd_ds_moves* m, const struct pd_nds* n, const char* path) {
    struct pd_narc a;
    uint32_t first, off, len, end = 0;
    if (!pd_narc_open(&a, n, path) || a.count < 2 || !pd_narc_member(&a, 0, &first, &len)) return false;
    for (uint32_t s = 0; s < a.count; s++)
        if (pd_narc_member(&a, s, &off, &len) && off + len > end) end = off + len;
    uint8_t* b = end > first ? bytes(n, first, end - first) : NULL;
    int count = 0;
    bool ok = b != NULL;
    clear(m);
    for (uint32_t s = 1; ok && s < a.count; s++) {
        if (!pd_narc_member(&a, s, &off, &len) || off < first || len < 2) continue;
        const uint8_t* p = b + (off - first);
        const uint32_t k = u16(p, 0);
        ok = len >= 2 + k * 2;
        for (uint32_t i = 0; ok && i < k; i++) {
            const uint32_t w = u16(p, 2 + i * 2);
            ok = w >= 1 && w <= MAX_MOVE && (s >= PD_DS_MOVES_SPECIES || add(m->eggs[s], w));
        }
        count += k > 0;
    }
    free(b);
    return ok && count >= 100;
}

// Gen 4's rows of bits: No.1's first, the forms' two sooner where the egg and the Bad Egg have none.
static bool bit_rows(struct pd_ds_moves* m, const uint8_t* b, uint32_t len, int size, int count, int records) {
    if (count != records - 3 && count != records - 1) return false;
    if (count <= 0 || (uint32_t) (count * size) > len) return false;
    for (int r = 0; r < count; r++)
        for (int bit = m->tutorCount; bit < size * 8; bit++)
            if (b[r * size + bit / 8] >> (bit % 8) & 1) return false;
    if (!(m->bits = malloc((size_t) (count * size)))) return false;
    memcpy(m->bits, b, (size_t) (count * size));
    m->rowBytes = size;
    m->rows = count;
    m->skips = count == records - 3;
    return true;
}

static bool distinct(const uint16_t* l, int n) {
    for (int i = 0; i < n; i++)
        for (int k = 0; k < i; k++)
            if (l[i] == l[k]) return false;
    return true;
}

// Platinum's: 38 of { u16 move, four shard prices, u16 0, u32 place }, then five bytes of bits a record.
static bool platinum_tutors(struct pd_ds_moves* m, const uint8_t* b, uint32_t len, int records) {
    for (uint32_t o = 0; o + 38 * 12 <= len; o += 2) {
        int i = 0;
        for (; i < 38; i++) {
            const uint8_t* e = b + o + i * 12;
            const int price = e[2] + e[3] + e[4] + e[5];
            if (u16(e, 0) < 1 || u16(e, 0) > MAX_MOVE || u16(e, 6) || u16(e, 10) || u16(e, 8) > 2 || price < 1 || price > 99) break;
            m->tutors[i] = (uint16_t) u16(e, 0);
        }
        if (i < 38 || !distinct(m->tutors, 38)) continue;
        m->tutorCount = 38;
        return bit_rows(m, b + o + 38 * 12, len - o - 38 * 12, 5, records - 3, records);
    }
    return false;
}

// HeartGold / SoulSilver's: 52 of { u16 move, u8 Battle Points, u8 place }; the bits are a file of eight bytes a record.
static bool heartgold_tutors(struct pd_ds_moves* m, const struct pd_nds* n, const uint8_t* b, uint32_t len, int records) {
    for (uint32_t o = 0; o + 52 * 4 <= len; o += 2) {
        int i = 0;
        for (; i < 52; i++) {
            const uint8_t* e = b + o + i * 4;
            if (u16(e, 0) < 1 || u16(e, 0) > MAX_MOVE || e[3] > 3 || e[2] % 8 || e[2] > 64 || (e[2] == 0) != (e[3] == 3)) break;
            m->tutors[i] = (uint16_t) u16(e, 0);
        }
        if (i < 52 || !distinct(m->tutors, 52)) continue;
        m->tutorCount = 52;
        uint32_t off, size;
        uint8_t* bits = pd_nds_find(n, "/fielddata/wazaoshie/waza_oshie.bin", &off, &size) ? bytes(n, off, size) : NULL;
        const bool ok = bits && bit_rows(m, bits, size, 8, (int) (size / 8), records);
        free(bits);
        return ok;
    }
    return false;
}

// Black 2 / White 2's four lists of { u32 move, u32 shards, u32 place in the list }, and the record's word (from 0x3C) with each one's bits.
static const int lists[4] = { 13, 15, 15, 17 }, words[4] = { 2, 0, 3, 1 };

static bool black2_tutors(struct pd_ds_moves* m, const uint8_t* b, uint32_t len, const struct pd_nds* n, const struct pd_narc* personal) {
    bool found = false;
    for (uint32_t at = 0; !found && at + 60 * 12 <= len; at += 4) {
        const uint8_t* e = b + at;
        int k = 0;
        found = true;
        for (int l = 0; l < 4 && found; l++) {
            uint32_t places = 0;
            for (int i = 0; i < lists[l] && found; i++, e += 12, k++) {
                const uint32_t place = u32(e, 8);
                found = u32(e, 0) >= 1 && u32(e, 0) <= MAX_MOVE && u32(e, 4) <= 99 && place < (uint32_t) lists[l];
                if (!found) break;
                m->tutors[k] = (uint16_t) u32(e, 0);
                places |= 1u << place;
            }
            found = found && places == (1u << lists[l]) - 1;
        }
    }
    if (!found) return false;
    // Boundless Black 2 teaches more than the overlay lists: its tutors aren't read.
    for (uint32_t r = 1; r < personal->count; r++) {
        uint32_t off, size;
        uint8_t w[16];
        if (!pd_narc_member(personal, r, &off, &size) || size != 0x4C) continue;
        if (n->read(n->ctx, off + 0x3C, w, 16) != 16) return false;
        for (int l = 0; l < 4; l++)
            if (u32(w, (size_t) words[l] * 4) >> lists[l]) return false;
    }
    m->tutorCount = 60;
    return true;
}

void pd_ds_moves_open(struct pd_ds_moves* m, const struct pd_nds* nds, const struct pd_narc* personal, bool gen5) {
    memset(m, 0, sizeof *m);
    m->gen5 = gen5;
    if (!(m->eggs = malloc(PD_DS_MOVES_SPECIES * sizeof *m->eggs))) return;
    uint32_t off, len;
    uint8_t* b;
    if (gen5) {
        const bool sequel = pd_narc_member(personal, 1, &off, &len) && len == 0x4C;
        m->eggsKnown = egg_members(m, nds, sequel ? "/a/1/2/4" : "/a/1/2/3");
        m->tutorsKnown = !sequel;
        if (sequel && (b = overlay(nds, 36, &len))) {
            m->tutorsKnown = black2_tutors(m, b, len, nds, personal);
            free(b);
        }
        return;
    }
    // By their own personal records first: Platinum Reforged has files under HeartGold's paths too.
    uint32_t size;
    const bool platinum = pd_nds_find(nds, "/poketool/personal/pl_personal.narc", &off, &size);
    if (platinum || pd_nds_find(nds, "/poketool/personal/personal.narc", &off, &size) || pd_nds_find(nds, "/poketool/personal_pearl/personal.narc", &off, &size)) {
        if (!(b = overlay(nds, 5, &len))) return;
        m->eggsKnown = egg_words(m, b, len);
        m->tutorsKnown = !platinum || platinum_tutors(m, b, len, (int) personal->count);
        free(b);
        return;
    }
    struct pd_narc a;
    // (The hacks with a list of another shape, a member or a fixed row a species, don't open here.)
    if (pd_narc_open(&a, nds, "/a/2/2/9") && a.count == 1 && pd_narc_member(&a, 0, &off, &len) && (b = bytes(nds, off, len))) {
        m->eggsKnown = egg_words(m, b, len);
        free(b);
    }
    if ((b = overlay(nds, 1, &len))) {
        m->tutorsKnown = heartgold_tutors(m, nds, b, len, (int) personal->count);
        free(b);
    }
}

void pd_ds_moves_close(struct pd_ds_moves* m) {
    free(m->eggs);
    free(m->bits);
    memset(m, 0, sizeof *m);
}

const uint16_t* pd_ds_moves_eggs(const struct pd_ds_moves* m, int species) {
    return m->eggsKnown && species > 0 && species < PD_DS_MOVES_SPECIES ? m->eggs[species] : NULL;
}

int pd_ds_moves_tutors(const struct pd_ds_moves* m, const struct pd_narc* personal, int record, uint16_t out[PD_DS_MOVES_TUTORS]) {
    // No table lists these: the three for the starters' last stages and the one for Dragon types (Gen 5 has a bit for each).
    static const uint16_t special5[7] = { 520, 519, 518, 338, 307, 308, 434 };
    static const uint16_t starters[12] = { 3, 154, 254, 389, 6, 157, 257, 392, 9, 160, 260, 395 };
    uint32_t off, len;
    uint8_t p[0x4C];
    int n = 0;
    if (!m->tutorsKnown || record < 1 || !pd_narc_member(personal, (uint32_t) record, &off, &len)) return -1;
    if (len > sizeof p) len = sizeof p;
    if (len < 8 || personal->nds->read(personal->nds->ctx, off, p, len) != len) return -1;
    if (m->gen5) {
        if (len < (m->tutorCount ? 0x4Cu : 0x3Cu)) return -1;
        for (int l = 0, k = 0; m->tutorCount && l < 4; k += lists[l++])
            for (int i = 0; i < lists[l]; i++)
                if (u32(p, 0x3C + (size_t) words[l] * 4) >> i & 1) out[n++] = m->tutors[k + i];
        for (int i = 0; i < 7; i++)
            if (p[0x38] >> i & 1) out[n++] = special5[i];
        return n;
    }
    if (m->bits) {
        const int row = !m->skips || record < 494 ? record - 1 : record < 496 ? -1 : record - 3;
        if (row < 0 || row >= m->rows) return -1;
        for (int i = 0; i < m->tutorCount; i++)
            if (m->bits[row * m->rowBytes + i / 8] >> (i % 8) & 1) out[n++] = m->tutors[i];
    }
    for (int i = 0; i < 12; i++)
        if (starters[i] == record) out[n++] = special5[3 + i / 4];
    if (p[6] == 16 || p[7] == 16) out[n++] = 434;
    return n;
}
