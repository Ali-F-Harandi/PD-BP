// REUSABLE TMS and INSTANT TEXT (pd_rom_options.h): the app's ReusableTms.kt and InstantText.kt, the same searches.
#include "pd_rom_options.h"

#include <stdbool.h>
#include <string.h>
#include "../../shared/src/commonMain/cpp/pk_rom_touch.h"

#define ROM_BASE 0x08000000u

static unsigned u16(const uint8_t* rom, size_t o) {
    return (unsigned) rom[o] | (unsigned) rom[o + 1] << 8;
}

// Where the `bl` at ROM offset [at] goes (a ROM offset).
static long bl_target(const uint8_t* rom, long at) {
    int hi = (int) (u16(rom, (size_t) at) & 0x7FF);
    if (hi & 0x400) hi -= 0x800;
    return at + 4 + ((long) hi << 12) + ((long) (u16(rom, (size_t) at + 2) & 0x7FF) << 1);
}

// --- REUSABLE TMS ---

#define TM_SITE_LEN 16
#define TM_BRANCH 6 // the `bhi` after movs, lsls, cmp

// How many sites the engine behind the header's game code has: the FireRed engine (FireRed, LeafGreen, Ultra Violet's
// PUVV) three, Emerald / Ruby / Sapphire one.
static int expected_sites(const uint8_t* rom) {
    const char* code = (const char*) rom + 0xAC;
    pk_rom_touch(rom, 0xC0);
    if (!strncmp(code, "BPR", 3) || !strncmp(code, "BPG", 3) || !strncmp(code, "PUV", 3)) return 3;
    if (!strncmp(code, "BPE", 3) || !strncmp(code, "AXV", 3) || !strncmp(code, "AXP", 3)) return 1;
    return 0;
}

// `movs r0, #0xA9; lsls r0, r0, #1; cmp rN, r0; bhi past the call; adds r0, rN, #0; movs r1, #1; bl` at [o].
static bool tm_site(const uint8_t* rom, size_t size, size_t o) {
    if (o + TM_SITE_LEN > size || rom[o] != 0xA9 || rom[o + 1] != 0x20 || u16(rom, o + 2) != 0x0040) return false;
    unsigned cmp = u16(rom, o + 4), n = cmp & 7;
    return cmp == (0x4280 | n) && u16(rom, o + 6) == 0xD803 && u16(rom, o + 8) == (0x1C00 | (n << 3)) && u16(rom, o + 10) == 0x2101 &&
           (u16(rom, o + 12) & 0xF800) == 0xF000 && (u16(rom, o + 14) & 0xF800) == 0xF800;
}

static void tm_write(const uint8_t* rom, size_t o, struct pd_rom_write* w) {
    memset(w, 0, sizeof(*w));
    w->addr = ROM_BASE + (uint32_t) (o + TM_BRANCH);
    w->len = 2;
    memcpy(w->expect, rom + o + TM_BRANCH, 2);
    w->value[0] = 0x03; // `b` to the same place as the `bhi`
    w->value[1] = 0xE0;
}

int pd_reusable_tm_at(const uint8_t* rom, size_t size, const uint32_t* sites, int n, struct pd_rom_write* out) {
    if (size < 0xC0 || n <= 0 || n > PD_TM_SITES_MAX || n != expected_sites(rom)) return 0;
    long calls = -1;
    for (int i = 0; i < n; i++) {
        size_t o = sites[i] - ROM_BASE;
        if (sites[i] < ROM_BASE || o + TM_SITE_LEN > size) return 0;
        pk_rom_touch(rom + o, TM_SITE_LEN);
        if (!tm_site(rom, size, o)) return 0;
        long t = bl_target(rom, (long) o + 12);
        if (calls >= 0 && t != calls) return 0;
        calls = t;
        tm_write(rom, o, &out[i]);
    }
    return n;
}

void pd_tm_search_begin(struct pd_tm_search* t, const uint8_t* rom, size_t size) {
    memset(t, 0, sizeof *t);
    t->want = size < 0xC0 ? 0 : expected_sites(rom);
}

void pd_tm_search_step(struct pd_tm_search* t, const uint8_t* rom, size_t size, size_t from, size_t to) {
    for (size_t o = from; t->want && o < to && o + TM_SITE_LEN <= size; o += 2) {
        // Two at a time past what isn't its `movs r0, #0xA9` (this runs over the whole ROM).
        uint32_t two;
        while (o + 4 <= to && o + 4 <= size && (memcpy(&two, rom + o, 4), (two & 0xFFFF) != 0x20A9 && two >> 16 != 0x20A9)) o += 4;
        if (o >= to || !tm_site(rom, size, o)) continue;
        if (t->n == t->want) t->want = 0; // more than the engine has: a hack changed the code, so none (TMs used up elsewhere)
        else t->sites[t->n++] = ROM_BASE + (uint32_t) o;
    }
}

int pd_tm_search_end(const struct pd_tm_search* t, const uint8_t* rom, size_t size, struct pd_rom_write* out) {
    return t->want && t->n == t->want ? pd_reusable_tm_at(rom, size, t->sites, t->n, out) : 0;
}

int pd_reusable_tm_find(const uint8_t* rom, size_t size, struct pd_rom_write* out) {
    struct pd_tm_search t;
    pd_tm_search_begin(&t, rom, size);
    for (size_t o = 0; t.want && o < size; o += PK_ROM_PIECE) {
        pk_rom_walk(rom, size, o, TM_SITE_LEN);
        pd_tm_search_step(&t, rom, size, o, size - o < PK_ROM_PIECE ? size : o + PK_ROM_PIECE);
    }
    return pd_tm_search_end(&t, rom, size, out);
}

// --- INSTANT TEXT ---

#define SEARCH 0x10000
#define ANY -1
#define ANY_BL_HIGH -2 // the first half of a `bl`: 0xF0-0xF7
#define ANY_BL_LOW -3  // the second half: 0xF8-0xFF

// RenderFont as agbcc built it, through its `bx r1`; 40 bytes, the gFonts literal straight after.
static const int FONT[] = {
    0x10, 0xB5, 0x04, 0x1C, 0x61, 0x79, 0x08, 0x48, 0x02, 0x68, 0x48, 0x00, 0x40, 0x18, 0x80, 0x00, 0x80, 0x18, 0x01, 0x68,
    0x20, 0x1C, ANY, ANY_BL_HIGH, ANY, ANY_BL_LOW, 0x00, 0x04, 0x00, 0x0C, 0x02, 0x28, 0xF0, 0xD0, 0x10, 0xBC, 0x02, 0xBC,
    0x08, 0x47,
};
#define FONT_CALL 0x16 // RenderFont's call to _call_via_r1
#define NEW_CALL 0x12  // ... and where FONT_CODE has it

// The new RenderFont (InstantText.kt's FONT_CODE: it goes on after RENDER_PRINT up to the next control code, textSpeed 0).
static const uint8_t FONT_CODE[40] = {
    0x10, 0xB5, 0x04, 0x1C, 0x61, 0x79, 0x0C, 0x20, 0x41, 0x43, 0x07, 0x48, 0x00, 0x68, 0x41, 0x58, 0x20, 0x1C, 0, 0, 0, 0,
    0x41, 0x08, 0x05, 0xD2, 0xF3, 0xD1, 0x60, 0x77, 0x21, 0x68, 0x09, 0x78, 0xF7, 0x29, 0xEE, 0xD3, 0x10, 0xBD,
};

// Ruby / Sapphire's UpdateWindowText: its `PrintNextChar(win)` and the switch on the state after it ...
static const int RS_PRINT[] = { 0x20, 0x1C, ANY, ANY_BL_HIGH, ANY, ANY_BL_LOW, 0xE0, 0x8A, 0x0A, 0x28, 0x25, 0xD8, 0x80, 0x00 };
// ... and its `state = WIN_STATE_CHAR_DELAY; delayCounter = GetTextDelay(win)` with the `return 0` after it.
static const int RS_DELAY[] = {
    0x03, 0x20, 0xE0, 0x82, 0x20, 0x1C, 0x00, 0xF0, ANY, ANY_BL_LOW, 0x60, 0x73, 0x00, 0x20, 0x10, 0xBC, 0x02, 0xBC, 0x08, 0x47,
};
#define RS_GAP 0x58 // RS_DELAY past RS_PRINT (the jump table between them)

// Where [sig] matches in the first 64 KB: up to [max] offsets in [at], how many there were.
static int matches(const uint8_t* rom, size_t size, const int* sig, int len, long* at, int max) {
    pk_rom_touch(rom, size < SEARCH ? size : SEARCH);
    long end = (long) (size < SEARCH ? size : SEARCH) - len - 4;
    int n = 0;
    for (long o = 0; o <= end; o += 2) {
        bool ok = true;
        for (int i = 0; ok && i < len; i++) {
            int b = rom[o + i];
            ok = sig[i] == ANY ? true : sig[i] == ANY_BL_HIGH ? (b >= 0xF0 && b <= 0xF7) : sig[i] == ANY_BL_LOW ? b >= 0xF8 : b == sig[i];
        }
        if (!ok) continue;
        if (n < max) at[n] = o;
        n++;
    }
    return n;
}

int pd_instant_text_find(const uint8_t* rom, size_t size, struct pd_rom_write* out) {
    long font[2], print[2], delay[2];
    int nf = matches(rom, size, FONT, (int) (sizeof(FONT) / sizeof(*FONT)), font, 2);
    int np = matches(rom, size, RS_PRINT, (int) (sizeof(RS_PRINT) / sizeof(*RS_PRINT)), print, 2);
    int nd = matches(rom, size, RS_DELAY, (int) (sizeof(RS_DELAY) / sizeof(*RS_DELAY)), delay, 2);
    if (nf == 1 && np == 0) {
        long at = font[0];
        if (at % 4) return 0; // FONT_CODE's `ldr` counts on it
        uint8_t code[40];
        memcpy(code, FONT_CODE, sizeof(code));
        long target = bl_target(rom, at + FONT_CALL), off = (target - (at + NEW_CALL + 4)) >> 1;
        unsigned h1 = 0xF000 | ((unsigned long) (off >> 11) & 0x7FF), h2 = 0xF800 | ((unsigned long) off & 0x7FF);
        code[NEW_CALL] = (uint8_t) h1;
        code[NEW_CALL + 1] = (uint8_t) (h1 >> 8);
        code[NEW_CALL + 2] = (uint8_t) h2;
        code[NEW_CALL + 3] = (uint8_t) (h2 >> 8);
        int n = 0;
        for (int i = 0; i < 40 && n < PD_TEXT_WRITES_MAX; i += 4) {
            if (!memcmp(rom + at + i, code + i, 4)) continue;
            struct pd_rom_write* w = &out[n++];
            memset(w, 0, sizeof(*w));
            w->addr = ROM_BASE + (uint32_t) (at + i);
            w->len = 4;
            memcpy(w->expect, rom + at + i, 4);
            memcpy(w->value, code + i, 4);
        }
        return n;
    }
    if (nf == 0 && np == 1 && nd == 1 && delay[0] == print[0] + RS_GAP) {
        unsigned branch = 0xE000 | ((unsigned long) ((print[0] - (delay[0] + 4)) >> 1) & 0x7FF);
        struct pd_rom_write* w = &out[0];
        memset(w, 0, sizeof(*w));
        w->addr = ROM_BASE + (uint32_t) delay[0];
        w->len = 2;
        memcpy(w->expect, rom + delay[0], 2);
        w->value[0] = (uint8_t) branch;
        w->value[1] = (uint8_t) (branch >> 8);
        return 1;
    }
    return 0;
}

// --- LOW HP BEEP / FIELD POISON ---

// The `bl` at [at] as a target, or -1 when the two halfwords there aren't one.
static long quiet_bl_target(const uint8_t* rom, size_t size, size_t at) {
    if (at + 4 > size) return -1;
    unsigned h1 = u16(rom, at), h2 = u16(rom, at + 2);
    if ((h1 & 0xF800) != 0xF000 || (h2 & 0xF800) != 0xF800) return -1;
    int hi = (int) (h1 & 0x7FF);
    if (hi & 0x400) hi -= 0x800;
    return (long) at + 4 + ((long) hi << 12) + ((long) (h2 & 0x7FF) << 1);
}

int pd_low_hp_beep_find(const uint8_t* rom, size_t size, struct pd_rom_write* out) {
    static const unsigned LOW_HEALTH_SE[] = {83, 90};
    static const uint8_t NOP2[4] = {0xC0, 0x46, 0xC0, 0x46};
    enum { MAX_SITES = 256 };
    for (size_t se = 0; se < sizeof LOW_HEALTH_SE / sizeof *LOW_HEALTH_SE; se++) {
        long target[MAX_SITES], site[MAX_SITES];
        int count[MAX_SITES], n = 0;
        for (size_t i = 0; i + 6 <= size; i += 2) {
            pk_rom_walk(rom, size, i, 8);
            if (u16(rom, i) != (0x2000u | LOW_HEALTH_SE[se])) continue;
            long t = quiet_bl_target(rom, size, i + 2);
            if (t < 0) continue;
            int k = 0;
            while (k < n && target[k] != t) k++;
            if (k == n) {
                if (n == MAX_SITES) return 0;
                target[n] = t;
                site[n] = (long) i + 2;
                count[n++] = 1;
            } else
                count[k]++;
        }
        int most = 0, lone = -1, lones = 0;
        for (int i = 0; i < n; i++) {
            if (count[i] > most) most = count[i];
            if (count[i] == 1) lone = i, lones++;
        }
        if (most < 4 || lones != 1) continue;
        struct pd_rom_write* w = &out[0];
        memset(w, 0, sizeof(*w));
        w->addr = ROM_BASE + (uint32_t) site[lone];
        w->len = 4;
        pk_rom_touch(rom + site[lone], 4);
        memcpy(w->expect, rom + site[lone], 4);
        memcpy(w->value, NOP2, 4);
        return 1;
    }
    return 0;
}

int pd_field_poison_find(const uint8_t* rom, size_t size, struct pd_rom_write* out) {
    static const uint8_t NO_POISON[4] = {0x00, 0x20, 0xC0, 0x46};
    long at = -1;
    for (size_t i = 0; i + 0x50 <= size; i += 2) {
        pk_rom_walk(rom, size, i, 0x50);
        if (u16(rom, i) != 0x7DC0 || u16(rom, i + 2) != 0x2809 || (u16(rom, i + 4) & 0xFF00) != 0xD000) continue;
        for (size_t o = i + 6; o + 14 <= i + 0x50; o += 2) {
            if (quiet_bl_target(rom, size, o) < 0) continue;
            if (u16(rom, o + 4) != 0x2801 || (u16(rom, o + 6) & 0xFF00) != 0xD000 ||
                u16(rom, o + 8) != 0x2801 || (u16(rom, o + 10) & 0xFF00) != 0xDD00 ||
                u16(rom, o + 12) != 0x2802)
                continue;
            if (at >= 0) return 0;
            at = (long) o;
            break;
        }
    }
    if (at < 0) return 0;
    struct pd_rom_write* w = &out[0];
    memset(w, 0, sizeof(*w));
    w->addr = ROM_BASE + (uint32_t) at;
    w->len = 4;
    pk_rom_touch(rom + at, 4);
    memcpy(w->expect, rom + at, 4);
    memcpy(w->value, NO_POISON, 4);
    return 1;
}

// --- ALWAYS CATCH (AlwaysCatch.kt) ---

#define CMD_HANDLEBALLTHROW 0xEF
#define CATCH_FN_REACH 0x600 // how far before the site handleballthrow may start (agbcc's 0x30F, gcc's 0x2FE)

static uint32_t u32le(const uint8_t* rom, size_t o) {
    return (uint32_t) rom[o] | (uint32_t) rom[o + 1] << 8 | (uint32_t) rom[o + 2] << 16 | (uint32_t) rom[o + 3] << 24;
}

// `movs rS, #4` after the `bne`, the shake loop's `bcc` back just before the `ldrh`.
static bool catch_agbcc(const uint8_t* rom, size_t o) {
    if ((u16(rom, o + 4) & 0xF8FF) != 0x2004) return false;
    for (int k = 2; k <= 7; k++)
        if (o >= (size_t) (2 * k) && (u16(rom, o - 2 * (size_t) k) & 0xFF80) == 0xD380) return true;
    return false;
}

// `b T; movs r1, rS; movs r0, #0; bl F` after the `bne`, T being `movs r1, #4; movs r0, #0; bl F`.
static bool catch_gcc(const uint8_t* rom, size_t size, size_t o) {
    unsigned b = u16(rom, o + 4);
    if ((b & 0xF800) != 0xE000) return false;
    long t = (long) o + 8 + ((long) ((int) ((b & 0x7FF) ^ 0x400) - 0x400) << 1);
    if (t < 0 || (size_t) t + 8 > size) return false;
    pk_rom_touch(rom + t, 8);
    if (u16(rom, (size_t) t) != 0x2104 || u16(rom, (size_t) t + 2) != 0x2000) return false;
    if ((u16(rom, o + 6) & 0xFFC7) != 0x0001 || u16(rom, o + 8) != 0x2000) return false;
    long f = quiet_bl_target(rom, size, o + 10);
    return f >= 0 && f == quiet_bl_target(rom, size, (size_t) t + 4);
}

int pd_always_catch_find(const uint8_t* rom, size_t size, struct pd_rom_write* out) {
    if (size < 64) return 0;
    long at = -1;
    pk_rom_touch(rom, 64);
    for (size_t o = 16; o + 16 < size; o += 2) {
        pk_rom_walk(rom, size, o, 64);
        unsigned c = u16(rom, o);
        if ((c & 0xF8FF) != 0x2801 || u16(rom, o + 2) != 0xD100) continue;
        unsigned ra = c >> 8 & 7, load = u16(rom, o - 2);
        if ((load & 0xFFC0) != 0x8800 || (load & 7) != ra || !(catch_agbcc(rom, o) || catch_gcc(rom, size, o))) continue;
        if (at >= 0) return 0; // more than one: not sure which
        at = (long) o + 2;
    }
    if (at < 0) return 0;
    // The function round the site must run: entry 0xEF of a table whose address the code loads.
    const uint32_t lo = ROM_BASE + (uint32_t) at - CATCH_FN_REACH, hi = ROM_BASE + (uint32_t) at;
    const size_t n = size & ~(size_t) 3;
    uint32_t fn = 0;
    pk_rom_touch(rom, PK_ROM_PIECE < n ? PK_ROM_PIECE : n);
    for (size_t o = CMD_HANDLEBALLTHROW * 4; o + 4 <= n; o += 4) {
        pk_rom_walk(rom, n, o, 4);
        uint32_t w = u32le(rom, o);
        if (w >= lo && w < hi && (w & 1)) pk_rom_touch(rom + (w - 1 - ROM_BASE), 2);
        if (w >= lo && w < hi && (w & 1) && (u16(rom, w - 1 - ROM_BASE) & 0xFF00) == 0xB500 && w > fn) fn = w;
    }
    if (!fn) return 0;
    enum { MAX_TABLES = 16 };
    uint32_t tables[MAX_TABLES];
    int nt = 0;
    pk_rom_touch(rom, PK_ROM_PIECE < n ? PK_ROM_PIECE : n);
    for (size_t o = CMD_HANDLEBALLTHROW * 4; o + 4 <= n && nt < MAX_TABLES; o += 4) {
        pk_rom_walk(rom, n, o, 4);
        if (u32le(rom, o) == fn) tables[nt++] = ROM_BASE + (uint32_t) (o - CMD_HANDLEBALLTHROW * 4);
    }
    bool loaded = false;
    for (size_t o = 0; o + 4 <= n && !loaded; o += 4) {
        pk_rom_walk(rom, n, o, 4);
        uint32_t w = u32le(rom, o);
        for (int i = 0; i < nt && !loaded; i++) loaded = w == tables[i];
    }
    if (!loaded) return 0;
    struct pd_rom_write* w = &out[0];
    memset(w, 0, sizeof *w);
    w->addr = ROM_BASE + (uint32_t) at - 2;
    w->len = 4;
    pk_rom_touch(rom + at - 2, 4);
    memcpy(w->expect, rom + at - 2, 4);
    w->value[0] = rom[at - 2], w->value[1] = rom[at - 1], w->value[2] = 0xC0, w->value[3] = 0x46; // the cmp kept, `bne` -> nop
    return 1;
}

// --- EASY FISHING (EasyFishing.kt) ---

static long push_lr_before(const uint8_t* rom, size_t at, size_t reach) {
    for (long o = (long) (at & ~(size_t) 1); o >= 0 && at - (size_t) o <= reach; o -= 2)
        if ((u16(rom, (size_t) o) & 0xFF00) == 0xB500) return o;
    return -1;
}

int pd_easy_fishing_find(const uint8_t* rom, size_t size, struct pd_rom_write* out) {
    long bite = -1, dots = -1;
    pk_rom_touch(rom, 16);
    for (size_t i = 4; i + 12 < size; i += 2) {
        pk_rom_walk(rom, size, i, 16);
        unsigned h = u16(rom, i);
        // bl Random; movs r1, #1; ands r1, r0; cmp r1, #0; beq bite; movs r0, #FISHING_NO_BITE; strh r0, [task, #8]
        if (h == 0x2101 && u16(rom, i + 2) == 0x4001 && u16(rom, i + 4) == 0x2900 && (u16(rom, i + 6) & 0xFF80) == 0xD000 &&
            (u16(rom, i + 8) & 0xF8FF) == 0x200B && (u16(rom, i + 10) & 0xFFC0) == 0x8100 &&
            (u16(rom, i - 4) & 0xF800) == 0xF000 && (u16(rom, i - 2) & 0xF800) == 0xF800) {
            if (bite >= 0) return 0;
            bite = (long) i + 6;
        }
        // cmp r1, r0; ble +2; movs r0, #FISHING_START_ROUND; strh r0, [task, #8]
        if (h == 0x4281 && u16(rom, i + 2) == 0xDD01 && u16(rom, i + 4) == 0x2003 && (u16(rom, i + 6) & 0xFFC7) == 0x8100) {
            if (dots >= 0) return 0;
            dots = (long) i + 6;
        }
    }
    if (bite < 0 || dots < 0) return 0;
    pk_rom_touch(rom + (bite > 0x100 ? bite - 0x100 : 0), 0x110);
    pk_rom_touch(rom + (dots > 0x100 ? dots - 0x100 : 0), 0x110);
    long biteFn = push_lr_before(rom, (size_t) bite, 0x100), dotsFn = push_lr_before(rom, (size_t) dots, 0x100);
    if (biteFn < 0 || dotsFn < 0) return 0;
    // The task's step table: CHECK_MORE_DOTS three entries after CHECK_FOR_BITE.
    const uint32_t biteWord = ROM_BASE + (uint32_t) biteFn + 1, dotsWord = ROM_BASE + (uint32_t) dotsFn + 1;
    bool stepped = false;
    int seen = 0;
    for (size_t i = 0; i + 4 <= size && seen < 8 && !stepped; i += 4) {
        pk_rom_walk(rom, size, i, 16);
        if (u32le(rom, i) != biteWord) continue;
        seen++;
        stepped = i + 16 <= size && u32le(rom, i + 12) == dotsWord;
    }
    if (!stepped) return 0;
    pk_rom_touch(rom + bite, 2);
    pk_rom_touch(rom + dots, 2);
    const unsigned b = 0xE000u | (u16(rom, (size_t) bite) & 0xFF);
    memset(out, 0, 2 * sizeof *out);
    out[0].addr = ROM_BASE + (uint32_t) bite, out[0].len = 2;
    memcpy(out[0].expect, rom + bite, 2);
    out[0].value[0] = (uint8_t) b, out[0].value[1] = (uint8_t) (b >> 8);
    out[1].addr = ROM_BASE + (uint32_t) dots, out[1].len = 2;
    memcpy(out[1].expect, rom + dots, 2);
    out[1].value[0] = 0xC0, out[1].value[1] = 0x46;
    return PD_FISHING_WRITES;
}

// --- the emulator self-test ---

// movs r0, #0; movs r1, #0 / bx lr; nop over the runner's first two words: no test failed (it returns a 64-bit mask).
static int selftest_writes(const uint8_t* rom, size_t start, struct pd_rom_write* out) {
    static const uint8_t v0[4] = { 0x00, 0x20, 0x00, 0x21 }, v1[4] = { 0x70, 0x47, 0xC0, 0x46 };
    out[0].addr = ROM_BASE + (uint32_t) start;
    memcpy(out[0].expect, rom + start, 4);
    memcpy(out[0].value, v0, 4);
    out[0].len = 4;
    out[1].addr = ROM_BASE + (uint32_t) start + 4;
    memcpy(out[1].expect, rom + start + 4, 4);
    memcpy(out[1].value, v1, 4);
    out[1].len = 4;
    return 2;
}

int pd_emu_selftest_at(const uint8_t* rom, size_t size, uint32_t addr, struct pd_rom_write* out) {
    if (addr < ROM_BASE || addr - ROM_BASE + 8 > size) return 0;
    size_t start = addr - ROM_BASE;
    pk_rom_touch(rom + start, 8);
    if (u16(rom, start) != 0xB5F0) return 0; // its push, as found
    return selftest_writes(rom, start, out);
}

static const char SELFTEST_NAME[] = "Timer Prescaler"; // with its 0

void pd_selftest_search_step(struct pd_selftest_search* t, const uint8_t* rom, size_t size, size_t from, size_t to) {
    for (size_t at = from & ~(size_t) 3; !t->seen && at < to && at + 4 <= size; at += 4) {
        const uint32_t x = u32le(rom, at) ^ 0x54545454u; // a zero byte where there's a 'T'
        if (!((x - 0x01010101u) & ~x & 0x80808080u)) continue;
        for (size_t i = at; i < at + 4; i++) {
            if (rom[i] != 'T' || i + sizeof(SELFTEST_NAME) > size || memcmp(rom + i, SELFTEST_NAME, sizeof(SELFTEST_NAME))) continue;
            t->at = i;
            t->seen = true;
            break;
        }
    }
}

int pd_selftest_search_end(const struct pd_selftest_search* t, const uint8_t* rom, size_t size, struct pd_rom_write* out) {
    return t->seen ? pd_emu_selftest_find(rom, size, t->at, out) : 0;
}

int pd_emu_selftest_find(const uint8_t* rom, size_t size, size_t from, struct pd_rom_write* out) {
    const char* name = SELFTEST_NAME;
    const size_t nameLen = sizeof(SELFTEST_NAME);
    if (size < 0x1000) return 0;
    if (from < size) pk_rom_touch(rom + from, size - from < PK_ROM_PIECE ? size - from : PK_ROM_PIECE);
    for (size_t at = from; at + nameLen <= size; at++) {
        pk_rom_walk(rom, size, at, nameLen);
        if (rom[at] != 'T' || memcmp(rom + at, name, nameLen)) continue;
        uint32_t namePtr = ROM_BASE + (uint32_t) at;
        // A table entry {u8 on, 3 pad, const char* name, bool (*test)(void)} pointing at the name.
        pk_rom_touch(rom, 16);
        for (size_t e = 4; e + 8 <= size; e += 4) {
            pk_rom_walk(rom, size, e, 8);
            if (u32le(rom, e) != namePtr) continue;
            size_t entry = e - 4;
            // The runner: a Thumb function whose literal pool holds the table's base (entry - 12 * index), looping to
            // `cmp r0, #N` / `bls`.
            for (size_t p = 0; p + 4 <= size; p += 4) {
                pk_rom_walk(rom, size, p, 4);
                uint32_t w = u32le(rom, p);
                if (w < ROM_BASE || w > ROM_BASE + entry || (ROM_BASE + entry - w) % 12 || (ROM_BASE + entry - w) / 12 > 63)
                    continue;
                // The function's start: the last `push {r4-r7, lr}` within 0x100 bytes before the pool.
                long start = -1;
                for (long q = (long) p - 2; q >= 0 && q >= (long) p - 0x100; q -= 2)
                    if (u16(rom, (size_t) q) == 0xB5F0) { start = q; break; }
                if (start < 0) continue;
                bool loop = false;
                for (long q = start; q + 4 <= (long) p; q += 2)
                    if ((u16(rom, (size_t) q) & 0xFF00) == 0x2800 && (u16(rom, (size_t) q + 2) & 0xFF00) == 0xD900) loop = true;
                if (!loop) continue;
                return selftest_writes(rom, (size_t) start, out);
            }
            // Those went over the whole ROM: back where this one is.
            pk_rom_touch(rom + e, PK_ROM_PIECE < size - e ? PK_ROM_PIECE : size - e);
        }
        pk_rom_touch(rom + at, PK_ROM_PIECE < size - at ? PK_ROM_PIECE : size - at);
    }
    return 0;
}
