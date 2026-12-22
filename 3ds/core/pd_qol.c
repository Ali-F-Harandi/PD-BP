#include "pd_qol.h"

#include <string.h>

#define ROM_BASE 0x08000000u
#define ANY 0x100
#define CHECK_LEN 124

// ScrCmd_checkpartymove and PartyHasMonWithSurf as agbcc built them (HmFree.kt), and the rewritten check.
static const char* const CHECK_SIG =
    "f0b5 ????????0004070c0249062008800026 1ce0 ????????"
    "201c2d21 ???????? 002811d1201c391c ???????? 0006000e012809d1024806800248058017e00000 ????????????????"
    "701c0006060e052e0dd86420311c4143 0748 0c18201c0b210022 ???????? 0004050c002dd4d10020f0bc02bc08470000 ????????";
static const char* const SURF_SIG =
    "30b50820 ???????? 000600281ad100250be0201c3921 ???????? 0006002801d0012010e0681c0006050e052d0ad8"
    "6420291c4143 0548 0c18201c0b21 ???????? 0028e6d1002030bc02bc0847 ????????";
static const uint8_t CHECK_CODE[CHECK_LEN] = {
    0xF0, 0xB5, 0xFF, 0xF7, 0xFE, 0xFF, 0x00, 0x04, 0x07, 0x0C, 0x06, 0x25, 0x00, 0x26, 0x19, 0x4C, 0x05, 0x2E, 0x17, 0xD8,
    0x20, 0x1C, 0x0B, 0x21, 0xFF, 0xF7, 0xFE, 0xFF, 0x00, 0x28, 0x11, 0xD0, 0x20, 0x1C, 0x2D, 0x21, 0xFF, 0xF7, 0xFE, 0xFF,
    0x00, 0x28, 0x08, 0xD1, 0x06, 0x2D, 0x00, 0xD1, 0x35, 0x1C, 0x20, 0x1C, 0x39, 0x1C, 0xFF, 0xF7, 0xFE, 0xFF, 0x00, 0x28,
    0x08, 0xD1, 0x76, 0x1C, 0x64, 0x34, 0xE5, 0xE7, 0x91, 0x20, 0x40, 0x00, 0x87, 0x42, 0x02, 0xD1, 0x06, 0x25, 0x00, 0xE0,
    0x35, 0x1C, 0x09, 0x49, 0x0D, 0x82, 0x06, 0x2D, 0x08, 0xD0, 0x64, 0x20, 0x68, 0x43, 0x05, 0x49, 0x40, 0x18, 0x0B, 0x21,
    0xFF, 0xF7, 0xFE, 0xFF, 0x03, 0x49, 0x08, 0x80, 0x00, 0x20, 0xF0, 0xBC, 0x02, 0xBC, 0x08, 0x47, 0x00, 0x00, 0x00, 0x00,
    0x00, 0x00, 0x00, 0x00,
};

// Cmd_getexp (FireRed / Emerald and Ruby / Sapphire's own build).
static const char* const GETEXP_SIG =
    "f0b54f464646c0b400260f480068503081460e4800684078????????0c4908700c4a022101400906490e891809788846";
static const char* const GETEXP_RS_SIG =
    "f0b557464e464546e0b40026??488246??4800684078??????????490870??4a022101400906490e891809788846";

static unsigned u16(const uint8_t* p) { return (unsigned)p[0] | (unsigned)p[1] << 8; }

static uint32_t u32(const uint8_t* p) {
    return (uint32_t)p[0] | (uint32_t)p[1] << 8 | (uint32_t)p[2] << 16 | (uint32_t)p[3] << 24;
}

static int sig_parse(const char* hex, int* out, int max) {
    int n = 0;
    while (*hex && n < max) {
        while (*hex == ' ') hex++;
        if (hex[0] == '?' && hex[1] == '?') {
            out[n++] = ANY;
            hex += 2;
        } else if (hex[0] && hex[1]) {
            int hi = hex[0] <= '9' ? hex[0] - '0' : (hex[0] | 0x20) - 'a' + 10;
            int lo = hex[1] <= '9' ? hex[1] - '0' : (hex[1] | 0x20) - 'a' + 10;
            out[n++] = hi << 4 | lo;
            hex += 2;
        } else {
            break;
        }
    }
    return n;
}

static bool sig_at(const uint8_t* rom, size_t size, size_t at, const int* sig, int n) {
    if (at > size || (size_t)n > size - at) return false;
    for (int i = 0; i < n; i++) if (sig[i] != ANY && rom[at + (size_t)i] != sig[i]) return false;
    return true;
}

// A unique match on [step]-byte boundaries.
static long sig_one(const uint8_t* rom, size_t size, const char* hex, int step, int* sig) {
    int n = sig_parse(hex, sig, 512);
    long found = -1;
    for (size_t o = 0; n > 0 && o + (size_t)n <= size; o += (size_t)step) {
        if (!sig_at(rom, size, o, sig, n)) continue;
        if (found >= 0) return -1;
        found = (long)o;
    }
    return found;
}

static long bl_target(const uint8_t* rom, size_t size, size_t at) {
    if (at + 4 > size) return -1;
    unsigned h1 = u16(rom + at), h2 = u16(rom + at + 2);
    if ((h1 & 0xF800) != 0xF000 || (h2 & 0xF800) != 0xF800) return -1;
    int hi = (int)(h1 & 0x7FF);
    if (hi & 0x400) hi -= 0x800;
    return (long)at + 4 + ((long)hi << 12) + ((long)(h2 & 0x7FF) << 1);
}

static uint32_t literal(const uint8_t* rom, size_t size, size_t at) {
    if (at + 4 > size) return 0;
    unsigned ins = u16(rom + at);
    size_t pool = ((at + 4) & ~(size_t)3) + ((size_t)(ins & 0xFF) << 2);
    return pool + 4 <= size ? u32(rom + pool) : 0;
}

static void bl_make(uint8_t* out, size_t at, long target) {
    long off = (target - (long)(at + 4)) >> 1;
    unsigned h1 = 0xF000u | ((unsigned)(off >> 11) & 0x7FF);
    unsigned h2 = 0xF800u | ((unsigned)off & 0x7FF);
    out[0] = (uint8_t)h1;
    out[1] = (uint8_t)(h1 >> 8);
    out[2] = (uint8_t)h2;
    out[3] = (uint8_t)(h2 >> 8);
}

static void put32(uint8_t* p, uint32_t v) {
    p[0] = (uint8_t)v;
    p[1] = (uint8_t)(v >> 8);
    p[2] = (uint8_t)(v >> 16);
    p[3] = (uint8_t)(v >> 24);
}

int pd_qol_no_hms_find(const uint8_t* rom, size_t size, struct pd_rom_write* out, int max) {
    int sig[512];
    long c = sig_one(rom, size, CHECK_SIG, 2, sig);
    long s = sig_one(rom, size, SURF_SIG, 2, sig);
    if (c < 0 || s < 0 || (c & 3) || max < PD_HM_WRITES_MAX) return 0;
    long readHalf = bl_target(rom, size, (size_t)c + 0x02);
    long get = bl_target(rom, size, (size_t)c + 0x1C);
    long knows = bl_target(rom, size, (size_t)c + 0x28);
    if (readHalf < 0 || get < 0 || knows < 0 || bl_target(rom, size, (size_t)c + 0x62) != get) return 0;
    if (bl_target(rom, size, (size_t)s + 0x16) != knows || bl_target(rom, size, (size_t)s + 0x3C) != get) return 0;
    uint32_t result = u32(rom + c + 0x14), var8004 = u32(rom + c + 0x44), party = u32(rom + c + 0x78);
    if (u32(rom + c + 0x40) != result || result != var8004 + 0x10 || u32(rom + s + 0x4C) != party) return 0;
    if (party < 0x02000000u || party >= 0x02040000u || var8004 < 0x02000000u || var8004 >= 0x02040000u) return 0;
    uint8_t code[CHECK_LEN];
    memcpy(code, CHECK_CODE, sizeof code);
    bl_make(code + 0x02, c + 0x02, readHalf);
    static const int GET_AT[] = {0x18, 0x24, 0x64};
    for (size_t i = 0; i < sizeof GET_AT / sizeof *GET_AT; i++) bl_make(code + GET_AT[i], c + GET_AT[i], get);
    bl_make(code + 0x36, c + 0x36, knows);
    put32(code + 0x74, party);
    put32(code + 0x78, var8004);
    int n = 0;
    for (int i = 0; i < CHECK_LEN; i += 4) {
        if (!memcmp(rom + c + i, code + i, 4)) continue;
        struct pd_rom_write* w = &out[n++];
        memset(w, 0, sizeof *w);
        w->addr = ROM_BASE + (uint32_t)(c + i);
        w->len = 4;
        memcpy(w->expect, rom + c + i, 4);
        memcpy(w->value, code + i, 4);
    }
    static const uint8_t NOP[2] = {0xC0, 0x46};
    if (memcmp(rom + s + 0x1E, NOP, 2)) {
        struct pd_rom_write* w = &out[n++];
        memset(w, 0, sizeof *w);
        w->addr = ROM_BASE + (uint32_t)(s + 0x1E);
        w->len = 2;
        memcpy(w->expect, rom + s + 0x1E, 2);
        memcpy(w->value, NOP, 2);
    }
    return n;
}

bool pd_qol_exp_find(const uint8_t* rom, size_t size, struct pd_qol_exp* out) {
    memset(out, 0, sizeof *out);
    int sig[512];
    int n = sig_parse(GETEXP_SIG, sig, 512);
    long c = -1;
    bool rs = false;
    for (size_t o = 0; n > 0 && o + (size_t)n <= size; o += 4) {
        if (rom[o] != 0xF0 || rom[o + 1] != 0xB5) continue;
        if (!sig_at(rom, size, o, sig, n)) continue;
        if (c >= 0) return false;
        c = (long)o;
    }
    if (c < 0) {
        int rn = sig_parse(GETEXP_RS_SIG, sig, 512);
        for (size_t o = 0; rn > 0 && o + (size_t)rn <= size; o += 4) {
            if (rom[o] != 0xF0 || rom[o + 1] != 0xB5) continue;
            if (!sig_at(rom, size, o, sig, rn)) continue;
            if (c >= 0) return false;
            c = (long)o;
            rs = true;
        }
    }
    if (c < 0 || (size_t)c + 0x300 > size) return false;
    uint32_t sent = literal(rom, size, (size_t)c + (rs ? 0x1E : 0x20));
    if (sent < 0x02000000u || sent >= 0x02040000u) return false;
    long div = -1;
    for (size_t i = 0; i + 6 <= 0x300; i += 2) {
        if (u16(rom + c + i) != 0x2107) continue;
        div = bl_target(rom, size, (size_t)c + i + 2);
        if (div >= 0) break;
    }
    if (div < 0) return false;
    int sites = 0;
    for (size_t i = 0; i + 8 <= 0x300; i += 2) {
        if (rom[c + (long)i + 1] != 0x1C || u16(rom + c + i + 2) != 0x1C29) continue;
        if (bl_target(rom, size, (size_t)c + i + 4) != div) continue;
        if (sites >= 2) return false;
        struct pd_rom_write* w = &out->writes[sites++];
        memset(w, 0, sizeof *w);
        w->addr = ROM_BASE + (uint32_t)(c + (long)i + 4);
        w->len = 4;
        memcpy(w->expect, rom + c + i + 4, 4);
        w->value[0] = w->value[2] = 0xC0;
        w->value[1] = w->value[3] = 0x46;
    }
    if (sites != 2) return false;
    out->sent = sent;
    out->count = sites;
    out->getexp = (uint32_t)c;
    return true;
}

bool pd_qol_level_cap_find(const uint8_t* rom, size_t size, uint32_t getexp, struct pd_qol_level_cap* out) {
    memset(out, 0, sizeof *out);
    size_t end = (size_t)getexp + 0x900;
    if (end > size - 10) end = size - 10;
    int hits = 0;
    long callee = -1;
    for (size_t i = getexp; i < end; i += 2) {
        if (u16(rom + i) != 0x2138 || u16(rom + i + 6) != 0x2864) continue; // movs r1, #0x38 ... cmp r0, #100
        unsigned cond = rom[i + 9];
        long t = bl_target(rom, size, i + 2);
        if (t < 0 || (cond != 0xD0 && cond != 0xD1)) continue;
        if (hits >= 2 || (hits && t != callee)) return false;
        callee = t;
        out->sites[hits] = ROM_BASE + (uint32_t)(i + 6);
        memcpy(out->expect[hits], rom + i + 6, 4);
        out->skipsOnEqual[hits] = cond == 0xD0;
        hits++;
    }
    return hits == 2 && out->skipsOnEqual[1]; // the second (before each EXP step) always skips on equal
}

void pd_qol_level_cap_bytes(const struct pd_qol_level_cap* f, int i, int level, uint8_t out[4]) {
    memcpy(out, f->expect[i], 4);
    out[0] = (uint8_t)level;
    out[3] = f->skipsOnEqual[i] ? 0xD2 : 0xD3; // beq -> bcs (skip at or past the cap); bne -> bcc (on only below it)
}
static bool ewram_addr(uint32_t a) { return a >= 0x02000000u && a < 0x02040000u; }
// The word an `ldr rX, [pc, #n]` at [at] loads; 0 when it isn't one (the app's BattleBall.literal).
static uint32_t ldr_lit(const uint8_t* rom, size_t size, size_t at) {
    return at + 2 <= size && (u16(rom + at) & 0xF800) == 0x4800 ? literal(rom, size, at) : 0;
}

bool pd_qol_ball_find(const uint8_t* rom, size_t size, uint32_t completeWhenChose, uint32_t controllerFuncs,
                      struct pd_qol_ball* out) {
    memset(out, 0, sizeof *out);
    if (!completeWhenChose || !controllerFuncs || completeWhenChose < ROM_BASE) return false;
    size_t c = (completeWhenChose & ~1u) - ROM_BASE;
    if (c < 0x3C || c + 0x40 > size) return false;
    // CompleteWhenChoseItem: push {lr}; ... ldr gPaletteFade at +0x0C; ldr gSpecialVar_ItemId at +0x18; ldrh r1, [r0].
    if (u16(rom + c) != 0xB500 || u16(rom + c + 0x1A) != 0x8801) return false;
    uint32_t fade = ldr_lit(rom, size, c + 0x0C), item = ldr_lit(rom, size, c + 0x18);
    if (!ewram_addr(fade) || !ewram_addr(item)) return false;
    // The fade's `active` as the function tests it, `ldrb r1, [r0, #off]; movs r0, #mask; ands r0, r1`: Epsilon Emerald's
    // sits at +0x11 bit 0, and clearing retail's bit there left the fade to black running.
    const uint16_t ldrb = u16(rom + c + 0x0E), movs = u16(rom + c + 0x10);
    const int mask = movs & 0xFF;
    if ((ldrb & 0xF83F) != 0x7801 || (movs & 0xFF00) != 0x2000 || u16(rom + c + 0x12) != 0x4008 || !mask || (mask & (mask - 1)))
        return false;
    static const int BEFORE[2] = { 0x3C, 0x38 }; // FireRed / LeafGreen / Emerald, then Ruby / Sapphire
    long open = -1;
    for (int k = 0; k < 2 && open < 0; k++) {
        size_t o = c - (size_t)BEFORE[k];
        if (u16(rom + o) == 0xB500 && ldr_lit(rom, size, o + 2) == fade && ldr_lit(rom, size, o + 0x0E) == controllerFuncs &&
            ldr_lit(rom, size, o + 0x18) == ROM_BASE + (uint32_t)c + 1)
            open = (long)o;
    }
    if (open < 0) return false;
    // PlayerHandleChooseItem: the one pool word OpenBagAndChooseItem | 1; its first call is the fade.
    uint32_t want = ROM_BASE + (uint32_t)open + 1;
    long at = -1;
    for (size_t i = 0; i + 4 <= size; i += 4) {
        if (u32(rom + i) != want) continue;
        if (at >= 0) return false;
        at = (long)i;
    }
    if (at < 0) return false;
    long start = -1;
    for (long o = at - 2; o >= 0 && o >= at - 0x60; o -= 2)
        if (u16(rom + o) == 0xB530) { start = o; break; }
    if (start < 0 || u16(rom + start + 4) != 0x2001 || u16(rom + start + 0x0E) != 0x2310) return false;
    long call = bl_target(rom, size, (size_t)start + 0x10);
    if (call < 0) return false;
    *out = (struct pd_qol_ball) { controllerFuncs, ROM_BASE + (uint32_t)open, ROM_BASE + (uint32_t)c, item, fade,
                                  ROM_BASE + (uint32_t)call, (ldrb >> 6) & 0x1F, mask };
    return true;
}
