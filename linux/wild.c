/* WILD ENCOUNTERS: where a game keeps its sWildEncountersDisabled - the C twin of
 * the app's WildEncounters.find (WildEncounters.kt; keep in sync). Found by
 * StandardWildEncounter's code, no table per game: its first lines load the
 * switch from a literal pool, compare it with 1, call the header lookup and load
 * HEADER_NONE (0xFFFF), in agbcc's FireRed / LeafGreen and Emerald / Ruby /
 * Sapphire shapes (every language and the hacks that kept that code); the CFRU
 * hacks hook it with their own, which still reads FireRed's 0x020386DC; the expansion hacks' is gcc's. pk_wide.c's
 * pk_field_wild / pk_field_state then hold it. GPL-3.0, see ../NOTICE. */
#include "wild.h"

#include <string.h>
#include "../shared/src/commonMain/cpp/pk_rom_touch.h"

#define FIRERED_SWITCH 0x020386DCu
enum { LDR = -1, FFFF = -2, B = -3, BL1 = -4, BL2 = -5, END = -99 };
static const int FIRERED[] = {
    0xB5F0, 0x4647, 0xB480, 0x1C06, 0x0409, 0x0C0F, 0x46B8, LDR, 0x7800, 0x2801, 0xD100, B, BL1, BL2, 0x0400, 0x0C04,
    FFFF, END,
};
static const int EMERALD[] = {
    0xB5F0, 0x464F, 0x4646, 0xB4C0, 0x0400, 0x0C06, 0x46B1, 0x0409, 0x0C0F, 0x46B8, LDR, 0x7800, 0x2801, 0xD100, B,
    BL1, BL2, 0x0400, 0x0C05, FFFF, END,
};

static unsigned u16(const uint8_t* r, size_t o) {
    return r[o] | r[o + 1] << 8;
}

// The word an `ldr rX, [pc, #imm]` at o loads (false past the ROM's end).
static bool pool(const uint8_t* r, size_t size, size_t o, uint32_t* out) {
    size_t at = ((o + 4) & ~(size_t) 3) + (u16(r, o) & 0xFF) * 4;
    if (at + 4 > size) return false;
    *out = r[at] | r[at + 1] << 8 | r[at + 2] << 16 | (uint32_t) r[at + 3] << 24;
    return true;
}

static uint32_t match_at(const uint8_t* r, size_t size, long start, const int* shape) {
    if (start < 0) return 0;
    uint32_t sw = 0, v;
    for (int i = 0; shape[i] != END; i++) {
        size_t o = (size_t) start + 2 * (size_t) i;
        if (o + 2 > size) return 0;
        unsigned h = u16(r, o);
        switch (shape[i]) {
        case LDR:
            if (h >> 8 != 0x48 || !pool(r, size, o, &sw) || sw < 0x02000000u || sw >= 0x02040000u) return 0;
            break;
        case FFFF:
            if (h >> 8 != 0x48 || !pool(r, size, o, &v) || v != 0xFFFF) return 0;
            break;
        case B: if (h >> 11 != 0x1C) return 0; break;
        case BL1: if (h >> 11 != 0x1E) return 0; break;
        case BL2: if (h >> 11 != 0x1F) return 0; break;
        default: if ((int) h != shape[i]) return 0;
        }
    }
    return sw;
}

// CFRU's own: ldr rN, =0x020386DC; ldrb rM, [rN] within 4 lines; then cmp rM, #1.
static bool cfru_read(const uint8_t* r, size_t size, size_t o) {
    unsigned reg = (u16(r, o) >> 8) & 7;
    if (o + 10 > size) return false;
    for (int ld = 0; ld < 4; ld++) {
        unsigned h = u16(r, o + 2 + 2 * (size_t) ld);
        if ((h & 0xFFC0) != 0x7800 || ((h >> 3) & 7) != reg) continue;
        unsigned d = h & 7;
        for (int k = ld + 1; k < 4; k++)
            if (u16(r, o + 2 + 2 * (size_t) k) == (0x2800 | d << 8 | 1)) return true;
        return false;
    }
    return false;
}

// gcc's StandardWildEncounter at o (WildEncounters.kt's gccRead: the expansion hacks): `ldr rA, =switch; ldrb rB, [rA]`,
// `cmp rB, #1` and its branch within six lines, the header lookup's call, then 0xFFFF (HEADER_NONE) loaded and compared
// with its answer. The switch, or 0.
static uint32_t gcc_read(const uint8_t* r, size_t size, size_t o) {
    uint32_t sw, v;
    const unsigned ld = u16(r, o + 2), rb = ld & 7;
    if ((ld & 0xFFC0) != 0x7800 || (ld >> 3 & 7) != (u16(r, o) >> 8 & 7) || o + 2 * 28 > size) return 0;
    if (!pool(r, size, o, &sw) || sw < 0x02000000u || sw >= 0x02040000u) return 0;
    size_t cmp = 2;
    while (cmp <= 8 && u16(r, o + 2 * cmp) != (0x2801 | rb << 8)) cmp++;
    if (cmp > 8 || u16(r, o + 2 * cmp + 2) >> 12 != 0xD) return 0;
    size_t bl = cmp + 2;
    while (bl <= cmp + 12 && (u16(r, o + 2 * bl) >> 11 != 0x1E || u16(r, o + 2 * bl + 2) >> 11 != 0x1F)) bl++;
    if (bl > cmp + 12) return 0;
    for (size_t f = bl + 2; f <= bl + 4; f++) {
        if (u16(r, o + 2 * f) >> 11 != 0x09 || !pool(r, size, o + 2 * f, &v) || v != 0xFFFF) continue;
        for (size_t k = f + 1; k <= f + 2; k++) {
            const unsigned h = u16(r, o + 2 * k);
            if ((h & 0xFFC0) == 0x4280 || (h & 0xFF00) == 0x4500) return sw;
        }
        return 0;
    }
    return 0;
}

void pk_wild_search_begin(struct pk_wild_search* s, const uint8_t* rom, size_t size) {
    memset(s, 0, sizeof *s);
    pk_rom_touch(rom, size < 0xB0 ? size : 0xB0);
    s->bpre = size >= 0xB0 && !memcmp(rom + 0xAC, "BPR", 3);
}

void pk_wild_search_step(struct pk_wild_search* s, const uint8_t* rom, size_t size, size_t from, size_t to) {
    const bool bpre = s->bpre;
    for (size_t o = from; !s->found && o < to && o + 6 <= size; o += 2) {
        // Two at a time past what is neither (this runs over the whole ROM): `ldrb r0, [r0]`, or an `ldr rX, [pc, #imm]`.
        uint32_t two;
        while (o + 4 <= to && o + 8 <= size) {
            memcpy(&two, rom + o, 4);
            if ((two & 0xFFFF) == 0x7800 || two >> 16 == 0x7800 || (two & 0xF800) == 0x4800 || two >> 27 == 0x09) break;
            o += 4;
        }
        if (o >= to || o + 6 > size) break;
        const unsigned h = u16(rom, o);
        // ldrb r0, [r0]; cmp r0, #1; bne: the switch read in both agbcc shapes.
        if (h == 0x7800 && u16(rom, o + 2) == 0x2801 && u16(rom, o + 4) == 0xD100) {
            s->found = match_at(rom, size, (long) o - 2 * 8, FIRERED);
            if (!s->found) s->found = match_at(rom, size, (long) o - 2 * 11, EMERALD);
        }
        uint32_t w;
        if (bpre && !s->cfru && h >> 11 == 0x09 && pool(rom, size, o, &w) && w == FIRERED_SWITCH)
            s->cfru = cfru_read(rom, size, o);
        if (!s->gccMany && h >> 11 == 0x09 && (w = gcc_read(rom, size, o))) {
            if (s->gcc && s->gcc != w) s->gccMany = true; // more than one byte read that way: no telling which
            else s->gcc = w;
        }
    }
}

uint32_t pk_wild_search_end(const struct pk_wild_search* s) {
    return s->found ? s->found : s->cfru ? FIRERED_SWITCH : s->gccMany ? 0 : s->gcc;
}

uint32_t pk_wild_switch_find(const uint8_t* rom, size_t size) {
    struct pk_wild_search s;
    pk_wild_search_begin(&s, rom, size);
    for (size_t o = 0; o < size && !s.found; o += PK_ROM_PIECE) {
        pk_rom_walk(rom, size, o, PK_WILD_AHEAD);
        pk_wild_search_step(&s, rom, size, o, size - o < PK_ROM_PIECE ? size : o + PK_ROM_PIECE);
    }
    return pk_wild_search_end(&s);
}
