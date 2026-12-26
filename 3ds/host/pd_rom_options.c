// REUSABLE TMS and INSTANT TEXT (pd_rom_options.h): the app's ReusableTms.kt and InstantText.kt, the same searches.
#include "pd_rom_options.h"

#include <stdbool.h>
#include <stdlib.h>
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

// The hacks laid over retail's code (FireRed rev 0, Emerald) that keep their TMs by editing the very spots above
// (ReusableTms.kt's keptInPlace): the compare against an item before the first TM, the RemoveBagItem call blanked, or a jump
// to CFRU's IsTMHMReusable.
#define FIRST_TM 289 // ITEM_TM01, retail's number and these hacks'

// The Thumb code the pointer at [at] names, as a ROM offset, -1 for none.
static long tm_code(const uint8_t* rom, size_t size, size_t at) {
    const uint32_t w = (uint32_t) u16(rom, at) | (uint32_t) u16(rom, at + 2) << 16, o = w - ROM_BASE - 1;
    return (w & 1) && w > ROM_BASE && (size_t) o + 0x40 <= size ? (long) o : -1;
}

// CFRU's IsTMHMReusable at [fn] says yes to every TM: `return TRUE`, or `return TMIdFromItemId(item) != 0`.
static bool tm_always_kept(const uint8_t* rom, size_t size, size_t fn) {
    pk_rom_touch(rom + fn, 0x40);
    if (u16(rom, fn) == 0x4901 && u16(rom, fn + 2) == 0x4708) { // Rhythm 1.7.1 jumps on to a copy of its own
        const long to = tm_code(rom, size, (fn + 8) & ~(size_t) 3);
        if (to < 0) return false;
        fn = (size_t) to;
        pk_rom_touch(rom + fn, 0x40);
    }
    if (u16(rom, fn) != 0xB510) return false;
    for (size_t o = fn + 2; o < fn + 0x24; o += 2) {
        const unsigned a = u16(rom, o), b = u16(rom, o + 2), c = u16(rom, o + 4);
        if (a == 0x2001 && b == 0xBD10 && o <= fn + 8) return true;
        if (a == 0x1E43 && b == 0x4198 && c == 0xBD10) return true;
        if (a == 0x0003 && b == 0x2001 && c == 0x2B00 && (u16(rom, o + 6) & 0xFF00) == 0xD100) return true;
    }
    return false;
}

// The spot at [o] never takes a TM away.
static bool tm_spot_keeps(const uint8_t* rom, size_t size, size_t o) {
    const unsigned h = u16(rom, o);
    if ((h & 0xFF00) == 0x2000 && u16(rom, o + 2) == 0x0040 && (u16(rom, o + 4) & 0xFFF8) == 0x4280 && u16(rom, o + 6) == 0xD803) {
        if ((h & 0xFF) * 2 < FIRST_TM) return true;
        const unsigned call = u16(rom, o + 12);
        return (h & 0xFF) == 0xA9 && call == u16(rom, o + 14) && (!call || call == 0x46C0);
    }
    if (h != 0x4800 || u16(rom, o + 2) != 0x4700) return false; // ldr r0, [pc]; bx r0
    const long at = tm_code(rom, size, o + 4);
    if (at < 0) return false;
    const size_t to = (size_t) at;
    pk_rom_touch(rom + to, 0x40);
    if ((u16(rom, to) & 0xFFC7) != 0x1C00) return false; // adds r0, rN, #0
    size_t call = to + 2;
    while (call <= to + 4 && ((u16(rom, call) & 0xF800) != 0xF000 || (u16(rom, call + 2) & 0xF800) != 0xF800)) call += 2;
    if (call > to + 4) return false;
    const long fn = bl_target(rom, (long) call);
    if (fn < 0 || (size_t) fn + 0x40 > size) return false;
    // Hyper Emerald: `movs r1, #1; cmp r1, #1; beq` past the removal, whatever the item.
    for (size_t q = to; q < to + 24; q += 2)
        if (u16(rom, q) == 0x2101 && u16(rom, q + 2) == 0x2901 && (u16(rom, q + 4) & 0xFF00) == 0xD000) return true;
    for (size_t q = call + 4; q <= call + 6; q += 2) // CFRU: `cmp r0, #0; bne` past the removal
        if (u16(rom, q) == 0x2800 && (u16(rom, q + 2) & 0xFF00) == 0xD100) return tm_always_kept(rom, size, (size_t) fn);
    return false;
}

bool pd_tms_kept(const uint8_t* rom, size_t size) {
    // Retail's spots a TM goes through, each with the code right after it (the ROM is laid over that cart).
    static const struct { uint32_t at; uint8_t after[12]; } SPOTS[3] = {
        { 0x124EA0, { 0x41, 0x46, 0x08, 0x68, 0xDB, 0xF6, 0x46, 0xFB, 0x15, 0xE0, 0x00, 0x00 } },
        { 0x124F6C, { 0x41, 0x46, 0x08, 0x68, 0xDB, 0xF6, 0xE0, 0xFA, 0x15, 0xE0, 0x00, 0x00 } },
        { 0x1B6EE0, { 0x14, 0x49, 0x28, 0x1C, 0xFA, 0xF7, 0x26, 0xFE, 0x13, 0x48, 0x00, 0x21 } },
    };
    bool here[3];
    for (int i = 0; i < 3; i++) {
        here[i] = SPOTS[i].at + TM_SITE_LEN + 12 <= size;
        if (!here[i]) continue;
        pk_rom_touch(rom + SPOTS[i].at, TM_SITE_LEN + 12);
        here[i] = !memcmp(rom + SPOTS[i].at + TM_SITE_LEN, SPOTS[i].after, 12);
    }
    if (here[0] && here[1]) return tm_spot_keeps(rom, size, SPOTS[0].at) && tm_spot_keeps(rom, size, SPOTS[1].at);
    return here[2] && tm_spot_keeps(rom, size, SPOTS[2].at);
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

static uint32_t text_u32(const uint8_t* rom, size_t o) {
    return (uint32_t) u16(rom, o) | (uint32_t) u16(rom, o + 2) << 16;
}

static bool is_bl(const uint8_t* rom, size_t o) {
    return (u16(rom, o) & 0xF800) == 0xF000 && (u16(rom, o + 2) & 0xF800) == 0xF800;
}

static void write4(struct pd_rom_write* w, const uint8_t* rom, size_t at, const uint8_t value[4]) {
    memset(w, 0, sizeof *w);
    w->addr = ROM_BASE + (uint32_t) at;
    w->len = 4;
    memcpy(w->expect, rom + at, 4);
    memcpy(w->value, value, 4);
}

#define NEWER_REACH 0x44 // how far past a copy's `cmp #3` its second FlagGet test may be
#define NEWER_SPAN 0x300 // RunTextPrinters' calls end 0x20A past the last small copy at most in the builds measured
#define NEWER_COPIES_MAX 8

// pokeemerald-expansion from 1.14 (InstantText.kt's findNewer): its own instant speed, which GetPlayerTextSpeed also answers
// when FlagGet(FLAG_TEXT_SPEED_INSTANT) does, a flag most hacks leave at 0. Every such call near the text code answers yes.
static int text_newer(const uint8_t* rom, size_t size, struct pd_rom_write* out) {
    const size_t n = size & ~(size_t) 1;
    size_t first = 0, last = 0;
    unsigned option = 0;
    long flagGet = -1;
    int copies = 0;
    for (size_t o = 6; o + NEWER_REACH + 8 <= n; o += 2) {
        if (rom[o] != 3 || (rom[o + 1] & 0xF8) != 0x28 || rom[o + 3] != 0xD8 || (u16(rom, o - 2) & 0xFFC0) != 0x0F40 ||
            (u16(rom, o - 4) & 0xFFC0) != 0x0740 || (u16(rom, o - 6) & 0xF800) != 0x7800) continue;
        long callee = -1;
        int tests = 0, bne = 0;
        bool same = true;
        for (size_t q = o + 4; q < o + NEWER_REACH;) {
            if (!is_bl(rom, q)) {
                q += 2;
                continue;
            }
            if (u16(rom, q + 4) == 0x2800 && (u16(rom, q + 6) & 0xFE00) == 0xD000) {
                const long to = bl_target(rom, (long) q);
                if (tests++ && to != callee) same = false;
                callee = to;
                bne += u16(rom, q + 6) >> 8 & 1;
            }
            q += 4;
        }
        if (tests != 2 || !same || bne != 1) continue;
        const unsigned byte = u16(rom, o - 6) >> 6 & 0x1F;
        if (!copies++) first = o, option = byte, flagGet = callee;
        else if (byte != option || callee != flagGet) return 0;
        last = o;
    }
    if (copies < 4 || copies > NEWER_COPIES_MAX) return 0;
    static const uint8_t YES[4] = { 0x01, 0x20, 0xC0, 0x46 }; // movs r0, #1; nop
    const size_t end = last + NEWER_SPAN < n - 4 ? last + NEWER_SPAN : n - 4;
    int count = 0;
    for (size_t o = first; o < end;) {
        if (!is_bl(rom, o)) {
            o += 2;
            continue;
        }
        const bool zero = u16(rom, o - 2) == 0x2000 || (u16(rom, o - 4) == 0x2000 && (u16(rom, o - 2) & 0xF800) == 0x7000);
        if (zero && bl_target(rom, (long) o) == flagGet) {
            if (count == PD_TEXT_WRITES_MAX) return 0;
            write4(&out[count++], rom, o, YES);
        }
        o += 4;
    }
    return count >= 12 ? count : 0;
}

#define FONTS_READ 14 // gFontInfos is read this far
#define FONT_SHORT 2  // ... whose three copies (3 to 5) print the same
#define FONT_LOOP 40  // the new code's bytes without its 8 a font
#define FONT_VIA 18
#define DELAY_REACH 0x700

static long font_code(const uint8_t* rom, size_t n, size_t entry) {
    const uint32_t p = text_u32(rom, entry), o = p - ROM_BASE - 1;
    return (p & 1) && p > ROM_BASE && o < n - 0x100 ? (long) o : -1;
}

// RenderText, the first routine a font's function calls.
static long font_renders(const uint8_t* rom, long f) {
    for (long q = f; q < f + 0x38; q += 2)
        if (is_bl(rom, (size_t) q)) return bl_target(rom, q);
    return -1;
}

// The printer's delayCounter in RenderText at [f]: its pause counts it down (InstantText.kt's delayByte).
static int text_delay_byte(const uint8_t* rom, size_t f) {
    for (size_t a = f + 8; a < f + DELAY_REACH; a += 2) {
        const unsigned dec = u16(rom, a), x = dec & 7, st = u16(rom, a + 2);
        unsigned r;
        if ((dec & 0xF8FF) == 0x3801) r = dec >> 8 & 7;
        else if ((dec & 0xFFC0) == 0x1E40 && (dec >> 3 & 7) == x) r = x;
        else continue;
        if ((st & 7) != r) continue;
        bool loaded = false;
        for (size_t k = 1; k <= 8 && 2 * k <= a; k++) loaded |= u16(rom, a - 2 * k) == (st | 0x0800);
        if (!loaded) continue;
        if ((st & 0xF800) == 0x7000) return (int) (st >> 6 & 0x1F);
        if ((st & 0xFE00) != 0x5400) continue;
        const unsigned regs[2] = { st >> 6 & 7, st >> 3 & 7 };
        for (int i = 0; i < 2; i++)
            for (size_t k = 1; k <= 8 && 2 * k <= a; k++)
                if ((u16(rom, a - 2 * k) & 0xFF00) == (0x2000 | regs[i] << 8)) return (int) (u16(rom, a - 2 * k) & 0xFF);
    }
    return -1;
}

// The builds whose RenderFont is inlined (InstantText.kt's findFonts): FONT_SHORT's three copies point at FONT_SHORT's own
// function, and the room theirs leave takes a loop round each font's, run until something other than a letter was printed.
static int text_fonts(const uint8_t* rom, size_t size, struct pd_rom_write* out) {
    static const uint16_t SIZES[6] = { 0x0C05, 0x1006, 0x0E06, 0x0E06, 0x0E06, 0x0E06 };
    const size_t n = size & ~(size_t) 3;
    long table = -1;
    for (size_t o = 0; o + FONTS_READ * 12 <= n; o += 4) {
        if (rom[o + 4] != 0x05 || rom[o + 5] != 0x0C) continue;
        bool ok = true;
        for (size_t i = 0; ok && i < 6; i++) ok = u16(rom, o + 12 * i + 4) == SIZES[i] && font_code(rom, n, o + 12 * i) >= 0;
        if (!ok) continue;
        if (table >= 0) return 0;
        table = (long) o;
    }
    if (table < 0) return 0;
    const size_t t = (size_t) table;
    long fn[FONTS_READ];
    for (size_t i = 0; i < FONTS_READ; i++) fn[i] = font_code(rom, n, t + 12 * i);
    for (int i = 0; i < 6; i++)
        for (int k = 0; k < i; k++)
            if (fn[i] == fn[k]) return 0;
    for (size_t c = 3; c < 6; c++)
        if (memcmp(rom + t + 12 * c + 4, rom + t + 12 * FONT_SHORT + 4, 8)) return 0;
    const long render = font_renders(rom, fn[0]);
    if (render < 0 || (size_t) render + DELAY_REACH >= n) return 0;
    for (int i = 1; i < 6; i++)
        if (font_renders(rom, fn[i]) != render) return 0;
    long lo = fn[3], hi = fn[3];
    for (int i = 4; i < 6; i++) {
        if (fn[i] < lo) lo = fn[i];
        if (fn[i] > hi) hi = fn[i];
    }
    const long mid = fn[3] + fn[4] + fn[5] - lo - hi, step = mid - lo;
    if (hi - mid != step || step < 0x24 || step > 0x40 || lo % 4) return 0;
    if (fn[FONT_SHORT] != lo - step && fn[FONT_SHORT] != hi + step) return 0; // side by side with FONT_SHORT's
    int words = 0;
    for (size_t o = 0; o < n; o += 4) {
        const uint32_t w = text_u32(rom, o) - ROM_BASE - 1;
        words += w == (uint32_t) lo || w == (uint32_t) mid || w == (uint32_t) hi;
    }
    const int delay = text_delay_byte(rom, (size_t) render);
    if (words != 3 || delay < 0) return 0;
    // The fonts to run through the loop: whatever fits of those whose function is the same few lines.
    int looped[FONTS_READ], count = 0;
    const int most = (int) ((3 * step - FONT_LOOP) / 8);
    static const int FIRST[3] = { 0, 1, FONT_SHORT };
    for (int k = 0; k < 3 && count < most; k++) looped[count++] = FIRST[k];
    for (int i = 6; i < FONTS_READ && count < most; i++)
        if (fn[i] >= 0 && font_renders(rom, fn[i]) == render && fn[i] != lo && fn[i] != mid && fn[i] != hi) looped[count++] = i;
    // The code (InstantText.kt's fontLoop has it line by line).
    uint16_t h[FONTS_READ * 4 + FONT_LOOP / 2];
    int m = 0;
    const int run = count * 2, end = run + FONT_LOOP / 2;
    for (int i = 0; i < count; i++) {
        h[m++] = (uint16_t) (0x2100 | 4 * i);
        h[m] = (uint16_t) (0xE000 | ((run - (m + 2)) & 0x7FF)), m++;
    }
    h[m++] = 0xB530, h[m++] = 0x0004;
    h[m] = (uint16_t) (0xA500 | (end - ((m + 2) & ~1)) / 2), m++;
    h[m++] = 0x586D;
    const int loop = m;
    h[m++] = 0x0020, h[m++] = 0xF000;
    h[m] = (uint16_t) (0xF800 | (run + FONT_VIA - (m - 1 + 2))), m++;
    h[m++] = 0x2802;
    h[m] = (uint16_t) (0xD000 | ((loop - (m + 2)) & 0xFF)), m++;
    h[m++] = 0x2800;
    h[m] = (uint16_t) (0xD100 | (run + FONT_VIA - 1 - (m + 2))), m++;
    h[m++] = (uint16_t) (0x2100 | delay), h[m++] = 0x5460, h[m++] = 0x6821, h[m++] = 0x7809, h[m++] = 0x29F7;
    h[m] = (uint16_t) (0xD300 | ((loop - (m + 2)) & 0xFF)), m++;
    h[m++] = 0xBD30, h[m++] = 0x4728;
    while (m < end) h[m++] = 0x46C0;
    for (int i = 0; i < count; i++) {
        const uint32_t p = ROM_BASE + (uint32_t) fn[looped[i]] + 1;
        h[m++] = (uint16_t) p, h[m++] = (uint16_t) (p >> 16);
    }
    int w = 0;
    for (int i = 0; i < m; i += 2) {
        const uint8_t v[4] = { (uint8_t) h[i], (uint8_t) (h[i] >> 8), (uint8_t) h[i + 1], (uint8_t) (h[i + 1] >> 8) };
        if (!memcmp(rom + lo + 2 * i, v, 4)) continue;
        if (w == PD_TEXT_WRITES_MAX) return 0;
        write4(&out[w++], rom, (size_t) lo + 2 * (size_t) i, v);
    }
    for (int font = 0; font < FONTS_READ; font++) {
        int at = -1;
        for (int i = 0; i < count; i++)
            if (looped[i] == (font >= 3 && font <= 5 ? FONT_SHORT : font)) at = i;
        if (at < 0) continue;
        const uint32_t p = ROM_BASE + (uint32_t) lo + 4 * (uint32_t) at + 1;
        const uint8_t v[4] = { (uint8_t) p, (uint8_t) (p >> 8), (uint8_t) (p >> 16), (uint8_t) (p >> 24) };
        if (w == PD_TEXT_WRITES_MAX) return 0;
        write4(&out[w++], rom, t + 12 * (size_t) font, v);
    }
    return w;
}

static int text_oldest(const uint8_t* rom, size_t size, struct pd_rom_write* out);

int pd_instant_text_find(const uint8_t* rom, size_t size, struct pd_rom_write* out) {
    int n = text_oldest(rom, size, out);
    // The newer builds' passes read the whole ROM: not where it comes in from the card piece by piece.
    if (!n && size >= 0x100000 && !pk_rom_on_demand()) n = text_newer(rom, size, out);
    if (!n && size >= 0x100000 && !pk_rom_on_demand()) n = text_fonts(rom, size, out);
    return n;
}

// agbcc's builds, by RenderFont's or UpdateWindowText's own bytes in the first 64 KB.
static int text_oldest(const uint8_t* rom, size_t size, struct pd_rom_write* out) {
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

static const unsigned LOW_HEALTH_SE[2] = {83, 90};

// The `bl` a write of the sound's number at [i] goes on to: right after it, or past a `str rX, [sp, ..]` / an `ands` of other
// registers (gcc). 0 = none.
static size_t beep_call(const uint8_t* rom, size_t size, size_t i) {
    if (i + 8 > size) return 0;
    const unsigned next = u16(rom, i + 2);
    const size_t o = (next & 0xF800) == 0x9000 || ((next & 0xFFC0) == 0x4000 && (next & 7)) ? i + 4 : i + 2;
    return quiet_bl_target(rom, size, o) < 0 ? 0 : o;
}

void pd_beep_try(struct pd_beep_search* t, const uint8_t* rom, size_t size, size_t i) {
    if (i + 8 > size) return;
    const unsigned h = u16(rom, i);
    for (int k = 0; k < 2; k++) {
        const bool whole = h == (0x2000u | LOW_HEALTH_SE[k]);
        if (!whole && h != (0x3000u | (LOW_HEALTH_SE[k] - 2))) continue;
        const size_t o = beep_call(rom, size, i);
        if (!o) return;
        if (t->n[k] == PD_BEEP_CALLS) {
            t->full[k] = true;
            return;
        }
        struct pd_beep_call* c = &t->call[k][t->n[k]++];
        c->at = (uint32_t) i;
        c->bl = (uint32_t) o;
        c->to = (int32_t) quiet_bl_target(rom, size, o);
        c->whole = whole;
        return;
    }
}

// The one call that isn't a stop (m4aSongNumStop, the target of 4 or more) within 0x60 of one.
uint32_t pd_beep_end(const struct pd_beep_search* t) {
    for (int k = 0; k < 2; k++) {
        if (t->full[k]) return 0;
        uint32_t site = 0;
        int starts = 0;
        for (int i = 0; i < t->n[k]; i++) {
            const struct pd_beep_call* c = &t->call[k][i];
            bool start = false;
            for (int j = 0; j < t->n[k] && !start; j++) {
                const struct pd_beep_call* s = &t->call[k][j];
                const int32_t away = (int32_t) s->at - (int32_t) c->at;
                if (!s->whole || s->to == c->to || away < -0x60 || away > 0x60) continue;
                int stops = 0;
                for (int m = 0; m < t->n[k]; m++) stops += t->call[k][m].whole && t->call[k][m].to == s->to;
                start = stops >= 4;
            }
            if (start) site = ROM_BASE + c->bl, starts++;
        }
        if (starts == 1) return site;
    }
    return 0;
}

int pd_low_hp_beep_at(const uint8_t* rom, size_t size, uint32_t site, struct pd_rom_write* out) {
    static const uint8_t NOP2[4] = {0xC0, 0x46, 0xC0, 0x46};
    if (site < ROM_BASE + 4 || site - ROM_BASE + 4 > size) return 0;
    const size_t at = site - ROM_BASE;
    pk_rom_touch(rom + at - 4, 8);
    bool sound = false;
    for (size_t i = at - 4; i < at; i += 2)
        for (int k = 0; k < 2; k++) {
            const unsigned h = u16(rom, i);
            if ((h == (0x2000u | LOW_HEALTH_SE[k]) || h == (0x3000u | (LOW_HEALTH_SE[k] - 2))) && beep_call(rom, size, i) == at) sound = true;
        }
    if (!sound) return 0;
    memset(out, 0, sizeof(*out));
    out->addr = site;
    out->len = 4;
    memcpy(out->expect, rom + at, 4);
    memcpy(out->value, NOP2, 4);
    return 1;
}

int pd_low_hp_beep_find(const uint8_t* rom, size_t size, struct pd_rom_write* out) {
    struct pd_beep_search t;
    memset(&t, 0, sizeof t);
    for (size_t i = 0; i + 8 <= size; i += 2) {
        pk_rom_walk(rom, size, i, 8);
        if (rom[i + 1] == 0x20 || rom[i + 1] == 0x30) pd_beep_try(&t, rom, size, i);
    }
    return pd_low_hp_beep_at(rom, size, pd_beep_end(&t), out);
}

// The call at [o] as UpdatePoisonStepCounter's: cmp r0, #1; beq; cmp r0, #1; ble; cmp r0, #2 after it.
static bool poison_call(const uint8_t* rom, size_t size, size_t o) {
    return quiet_bl_target(rom, size, o) >= 0 && u16(rom, o + 4) == 0x2801 && (u16(rom, o + 6) & 0xFF00) == 0xD000 &&
           u16(rom, o + 8) == 0x2801 && (u16(rom, o + 10) & 0xFF00) == 0xDD00 && u16(rom, o + 12) == 0x2802;
}

void pd_poison_try(struct pd_site_search* t, const uint8_t* rom, size_t size, size_t i) {
    if (i + 0x50 > size || u16(rom, i) != 0x7DC0 || u16(rom, i + 2) != 0x2809 || (u16(rom, i + 4) & 0xFF00) != 0xD000) return;
    for (size_t o = i + 6; o + 14 <= i + 0x50; o += 2) {
        if (!poison_call(rom, size, o)) continue;
        if (t->at) t->more = true;
        else t->at = ROM_BASE + (uint32_t) o;
        return;
    }
}

// gcc's calls (QuietPatches.kt's poisonNewer): `bl; cmp r0, #FLDPSN_FNT; b<cond>` branched to, or in place with
// `subs r0, #FLDPSN_FNT; negs rB, r0` after it.
static bool poison_call_gcc(const uint8_t* rom, size_t size, size_t o) {
    if (o + 8 > size || quiet_bl_target(rom, size, o) < 0) return false;
    return (u16(rom, o + 4) == 0x2802 && (u16(rom, o + 6) & 0xF000) == 0xD000) ||
           (u16(rom, o + 4) == 0x3802 && (u16(rom, o + 6) & 0xFFF8) == 0x4240);
}

static long poison_short(const uint8_t* rom, size_t at) { return (long) at + 4 + (long) (int8_t) rom[at] * 2; }
static long poison_far(const uint8_t* rom, size_t at) { return (long) at + 4 + (long) ((int) ((u16(rom, at) & 0x7FF) ^ 0x400) - 0x400) * 2; }

// All of it inlined (Heart and Soul Legends): the `bne` over the party's loop, right after the counter's `% 4` is stored.
static bool poison_inlined(const uint8_t* rom, size_t size, size_t at) {
    if (at < 2 || at + 4 > size || (u16(rom, at) & 0xFF00) != 0xD100 || (u16(rom, at + 2) & 0xF800) != 0xE000) return false;
    if ((u16(rom, at - 2) & 0xFE00) != 0x5200 && (u16(rom, at - 2) & 0xF800) != 0x8000) return false;
    const long loop = poison_far(rom, at + 2);
    if (loop < 0 || (size_t) loop + 4 > size) return false;
    pk_rom_touch(rom + loop, 4);
    return (u16(rom, (size_t) loop) & 0xF8FF) == 0x2096 && (u16(rom, (size_t) loop + 2) & 0xFFC0) == 0x0080; // 600, the party's size
}

static uint32_t poison_newer(const uint8_t* rom, size_t size) {
    size_t call = 0, inlined = 0;
    int several = 0;
    for (size_t i = 0; i + 0x40 < size; i += 2) {
        if (rom[i + 1] != 0x7D) continue;
        const unsigned h = u16(rom, i);
        if ((h & 0xFFC0) != 0x7DC0 || u16(rom, i + 2) != (0x2809 | (h & 7) << 8) || (u16(rom, i + 4) & 0xFE00) != 0xD000) continue;
        bool mod4 = false;
        for (size_t o = i + 6; o < i + 0x30; o += 2) {
            const unsigned x = u16(rom, o);
            if ((x & 0xF8FF) == 0x2003) mod4 = true;
            if (!mod4) continue;
            size_t at = 0;
            if (quiet_bl_target(rom, size, o) >= 0 && u16(rom, o + 4) == 0x3802 && (u16(rom, o + 6) & 0xFFF8) == 0x4240) at = o;
            else {
                const bool far = (x & 0xF800) == 0xE000;
                if (!far && ((x & 0xF000) != 0xD000 || (x & 0x0F00) >= 0x0E00)) continue;
                const long to = far ? poison_far(rom, o) : poison_short(rom, o);
                if (to < 0 || (size_t) to + 8 > size || quiet_bl_target(rom, size, (size_t) to) < 0) continue;
                if (u16(rom, (size_t) to + 4) != 0x2802 || (u16(rom, (size_t) to + 6) & 0xF000) != 0xD000) continue;
                at = (size_t) to;
            }
            if (call && call != at) return 0;
            call = at;
            break;
        }
        if ((u16(rom, i + 4) & 0xFF00) != 0xD000) continue;
        size_t store = i + 6;
        bool mod = false;
        while (store < i + 0x20 && (u16(rom, store) & 0xFE00) != 0x5200 && (u16(rom, store) & 0xF800) != 0x8000)
            mod |= (u16(rom, store) & 0xF8FF) == 0x2003, store += 2;
        if (store < i + 0x20 && mod && poison_inlined(rom, size, store + 2) && poison_short(rom, store + 2) == poison_short(rom, i + 4))
            inlined = store + 2, several++;
    }
    return call ? ROM_BASE + (uint32_t) call : several == 1 ? ROM_BASE + (uint32_t) inlined : 0;
}

uint32_t pd_poison_end(const struct pd_site_search* t, const uint8_t* rom, size_t size) {
    if (t->at || t->more || size < 0x1000 || pk_rom_on_demand()) return pd_site_end(t);
    return poison_newer(rom, size); // the whole ROM: not a piece at a time off a card
}

int pd_field_poison_at(const uint8_t* rom, size_t size, uint32_t site, struct pd_rom_write* out) {
    static const uint8_t NO_POISON[4] = {0x00, 0x20, 0xC0, 0x46};
    if (site < ROM_BASE || site - ROM_BASE + 14 > size) return 0;
    const size_t at = site - ROM_BASE;
    pk_rom_touch(rom + at, 14);
    const bool call = poison_call(rom, size, at) || poison_call_gcc(rom, size, at);
    if (!call && !poison_inlined(rom, size, at)) return 0;
    memset(out, 0, sizeof(*out));
    out->addr = site;
    if (!call) { // `b` to where the `bne` goes: no step is the fourth
        const unsigned always = 0xE000 | ((unsigned) ((poison_short(rom, at) - (long) at - 4) / 2) & 0x7FF);
        out->len = 2;
        memcpy(out->expect, rom + at, 2);
        out->value[0] = (uint8_t) always;
        out->value[1] = (uint8_t) (always >> 8);
        return 1;
    }
    out->len = 4;
    memcpy(out->expect, rom + at, 4);
    memcpy(out->value, NO_POISON, 4);
    return 1;
}

int pd_field_poison_find(const uint8_t* rom, size_t size, struct pd_rom_write* out) {
    struct pd_site_search t = { 0 };
    for (size_t i = 0; i + 0x50 <= size && !t.more; i += 2) {
        pk_rom_walk(rom, size, i, 0x50);
        if (rom[i + 1] == 0x7D) pd_poison_try(&t, rom, size, i);
    }
    return pd_field_poison_at(rom, size, pd_poison_end(&t, rom, size), out);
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

// The Master Ball test at [o] (its `cmp`), in either shape.
static bool catch_site(const uint8_t* rom, size_t size, size_t o) {
    const unsigned c = u16(rom, o);
    if ((c & 0xF8FF) != 0x2801 || u16(rom, o + 2) != 0xD100) return false;
    const unsigned ra = c >> 8 & 7, load = u16(rom, o - 2);
    return (load & 0xFFC0) == 0x8800 && (load & 7) == ra && (catch_agbcc(rom, o) || catch_gcc(rom, size, o));
}

// The hacks whose ball code is their own (AlwaysCatch.kt's findOdds: CFRU's, pokeemerald-expansion's and its older
// relatives'): the sure catch, `if (odds > 254)`, whose side is then always taken. Reads all over the ROM, so only where the
// whole of it is in memory (pk_rom_on_demand).

// Where the `b` or `bl` at [at] goes, -1 for neither.
static long odds_jump(const uint8_t* rom, size_t size, size_t at) {
    const unsigned h = u16(rom, at);
    if ((h & 0xF800) == 0xE000) return (long) at + 4 + ((long) ((int) ((h & 0x7FF) ^ 0x400) - 0x400) << 1);
    return quiet_bl_target(rom, size, at);
}

// BtlController_EmitBallThrowAnim's sure catch: `movs rX, #4` with a `movs rY, #0` within four instructions.
static bool odds_throws_sure(const uint8_t* rom, size_t size, long at) {
    if (at < 8 || (size_t) at + 0x30 > size) return false;
    for (long a = at; a < at + 0x20; a += 2) {
        if ((u16(rom, (size_t) a) & 0xF8FF) != 0x2004) continue;
        for (long k = -4; k <= 4; k++)
            if ((u16(rom, (size_t) (a + 2 * k)) & 0xF8FF) == 0x2000) return true;
    }
    return false;
}

// 0xFF0000 (what the odds divide) made or loaded within [len] bytes of [at], or in a function called from there.
static bool odds_shakes(const uint8_t* rom, size_t size, long at, long len, bool callees) {
    const long end = at + len < (long) size - 12 ? at + len : (long) size - 12;
    for (long a = at; a < end; a += 2) {
        const unsigned h = u16(rom, (size_t) a);
        if ((h & 0xF8FF) == 0x20FF) { // movs rX, #255; ... lsls rY, rX, #16
            const unsigned x = h >> 8 & 7;
            for (long k = 1; k <= 3; k++)
                if ((u16(rom, (size_t) (a + 2 * k)) & 0xFFF8) == (0x0400 | x << 3)) return true;
        } else if ((h & 0xF800) == 0x4800) {
            const size_t p = (((size_t) a + 4) & ~(size_t) 3) + (h & 0xFF) * 4;
            if (p + 4 <= size && u32le(rom, p) == 0xFF0000) return true;
        }
    }
    for (long a = at; callees && a < at + 0xA0 && a + 4 <= (long) size; a += 2) {
        const long f = quiet_bl_target(rom, size, (size_t) a);
        if (f > 0 && f < (long) size - 0x100 && odds_shakes(rom, size, f, 0x60, false)) return true;
    }
    return false;
}

// A `cmp rN, #254; bls / bhi` at [o] that is the odds': 2 = the other side works the shakes out, 1 = its own throws, 0 = no.
static int odds_site(const uint8_t* rom, size_t size, size_t o) {
    if (o < 16 || o + 0x400 >= size || (u16(rom, o) & 0xF8FF) != 0x28FE) return 0;
    const unsigned b = u16(rom, o + 2), reg = u16(rom, o) >> 8 & 7;
    if ((b & 0xFF00) != 0xD900 && (b & 0xFF00) != 0xD800) return 0;
    for (size_t k = 1; k <= 3; k++) { // a byte just loaded: the "balls thrown" counter
        const unsigned l = u16(rom, o - 2 * k);
        if ((l & 0xF807) == (0x7800 | reg) || (l & 0xFE07) == (0x5C00 | reg)) return 0;
    }
    const long far = (long) o + 6 + ((long) ((int) ((b & 0xFF) ^ 0x80) - 0x80) << 1);
    long past = (long) o + 4;
    if (!(b & 0xFF)) { // round a long jump
        const long to = odds_jump(rom, size, (size_t) past);
        if (to != -1) past = to;
    }
    const bool bls = (b & 0xFF00) == 0xD900;
    const long sure = bls ? past : far, other = bls ? far : past, end = (long) size - 0x400;
    if (sure < 0 || sure >= end || other < 0 || other >= end) return 0;
    return odds_shakes(rom, size, other, 0x90, true) ? 2 : odds_throws_sure(rom, size, sure) ? 1 : 0;
}

static bool rhh_expansion(const uint8_t* rom, size_t size) {
    for (size_t o = 0; o < 0x400 - 5 && o + 6 <= size; o++)
        if (!memcmp(rom + o, "RHHEXP", 6)) return true;
    return false;
}

// Whether the game checks the code at bus address [addr] itself (GuardedCode.kt: Generation 3 Evolved 1.1.6 and later): a list
// of (function, checksum, length), sixteen or more in a row. What a hack's author guards is left as they made it.
static bool code_guarded(const uint8_t* rom, size_t size, uint32_t addr) {
    if (!rhh_expansion(rom, size)) return false;
    for (int lane = 0; lane < 3; lane++) {
        size_t start = 0;
        int run = 0, code = 0, changes = 0;
        bool in = false;
        uint32_t last = 0;
        for (size_t o = (size_t) lane * 4;; o += 12) {
            const bool more = o + 12 <= size;
            const uint32_t at = more ? u32le(rom, o) - ROM_BASE : 0, len = more ? u32le(rom, o + 8) : 0;
            if (more && at >= 0x200 && at < 0x800000 && !(at & 1) && len >= 4 && len < 0x4000 && !(len & 3)) {
                if (!run++) start = o, code = changes = 0, in = false, last = 0;
                code += at < 0x400000;
                changes += len != last;
                last = len;
                in |= addr >= ROM_BASE + at && addr < ROM_BASE + at + len;
                continue;
            }
            if (run >= 16 && in && code >= run * 3 / 4 && changes >= 8 && start) return true;
            run = 0;
            if (!more) break;
        }
    }
    return false;
}

// --- WILD ENCOUNTERS in a game with no switch (WildEncounters.kt's Gate) ---

static bool wild_pool(const uint8_t* rom, size_t size, size_t o, uint32_t* out) {
    const size_t at = ((o + 4) & ~(size_t) 3) + (size_t) (u16(rom, o) & 0xFF) * 4;
    if ((u16(rom, o) & 0xF800) != 0x4800 || at + 4 > size) return false;
    *out = u32le(rom, at);
    return true;
}

static bool wild_call(const uint8_t* rom, size_t o) { return (u16(rom, o) & 0xF800) == 0xF000 && (u16(rom, o + 2) & 0xF800) == 0xF800; }

// The start of the function whose HEADER_NONE is loaded at [o], if its lines are StandardWildEncounter's; else 0.
static size_t wild_function(const uint8_t* rom, size_t o) {
    bool ok = false;
    for (size_t i = 1; i <= 3 && !ok; i++) ok = (u16(rom, o + 2 * i) & 0xFFC0) == 0x4280 || (u16(rom, o + 2 * i) & 0xFF00) == 0x4500;
    if (!ok) return 0;
    ok = false;
    for (size_t i = 1; i <= 13 && !ok; i++) ok = (u16(rom, o + 2 * i) & 0xFFC0) == 0x8A40; // gMapHeader.mapLayoutId
    if (!ok) return 0;
    ok = false;
    for (size_t i = 2; i <= 8 && !ok; i++) ok = wild_call(rom, o - 2 * i); // the header looked up
    if (!ok) return 0;
    size_t start = 0;
    for (size_t i = 1; i <= 47 && !start; i++)
        if ((u16(rom, o - 2 * i) & 0xFFF0) == 0xB5F0 || u16(rom, o - 2 * i) == 0xB570) start = o - 2 * i;
    // r1, the last step's tile, kept.
    for (size_t i = 1; start && i <= 21; i++) {
        const unsigned h = u16(rom, start + 2 * i) & 0xFFF8;
        if (h == 0x0408 || h == 0x1C08 || h == 0x0008) return start;
    }
    return 0;
}

int pd_wild_gate_at(const uint8_t* rom, size_t size, uint32_t addr, struct pd_rom_write* out) {
    static const uint8_t RETURN_FALSE[4] = { 0x00, 0x20, 0x70, 0x47 }; // movs r0, #0; bx lr
    if (addr < ROM_BASE || (addr & 1) || addr - ROM_BASE + 4 > size) return 0;
    pk_rom_touch(rom + (addr - ROM_BASE), 4);
    memset(out, 0, sizeof *out);
    out->addr = addr;
    out->len = 4;
    memcpy(out->expect, rom + (addr - ROM_BASE), 4);
    memcpy(out->value, RETURN_FALSE, 4);
    return 1;
}

uint32_t pd_wild_gate_find(const uint8_t* rom, size_t size) {
    if (size < 0x100000 || pk_rom_on_demand()) return 0; // reads the whole ROM
    size_t starts[16], called = 0;
    int n = 0;
    const size_t end = size - 0x40;
    for (size_t o = 0x100; o < end; o += 2) {
        uint32_t v;
        if ((rom[o + 1] & 0xF8) != 0x48 || !wild_pool(rom, size, o, &v) || v != 0xFFFF) continue;
        const size_t at = wild_function(rom, o);
        bool had = !at;
        for (int i = 0; i < n; i++) had |= starts[i] == at;
        if (had) continue;
        if (n == 16) return 0;
        starts[n++] = at;
    }
    // Its caller hands it the last step's tile (`ldrh r1`) and tests the answer (Sweet Scent's has no arguments).
    for (size_t o = 0x10; n && o < end; o += 2) {
        if ((rom[o + 1] & 0xF8) != 0xF0 || !wild_call(rom, o)) continue;
        const long to = bl_target(rom, (long) o);
        int hit = -1;
        for (int i = 0; i < n; i++) if ((long) starts[i] == to) hit = i;
        if (hit < 0) continue;
        bool tile = false, tested = false;
        for (size_t i = 1; i <= 4; i++) tile |= (u16(rom, o - 2 * i) & 0xF807) == 0x8801;
        for (size_t i = 2; i <= 4; i++) tested |= (u16(rom, o + 2 * i) & 0xFFFE) == 0x2800;
        if (!tile || !tested) continue;
        if (called && called != starts[hit]) return 0;
        called = starts[hit];
    }
    return called && !code_guarded(rom, size, ROM_BASE + (uint32_t) called) ? ROM_BASE + (uint32_t) called : 0;
}

#define ODDS_REACH 0xA00 // how far before the compare the ball command may start
#define ODDS_WORDS 2048
#define ODDS_BASES 512

// The compare the battle runs: its function (the nearest `push` before it that a word names) the ball command (0xEF; 0xB0 to
// 0xD8 in the newest engines) of a table of Thumb functions whose address the code loads. 0 = none or more than one.
static uint32_t odds_end(const struct pd_catch_search* t, const uint8_t* rom, size_t size) {
    if (!t->oddsCount || t->oddsCount > PD_CATCH_ODDS) return 0;
    const size_t n = size & ~(size_t) 3;
    struct named { uint32_t fn, word; }* words = malloc(ODDS_WORDS * sizeof *words);
    struct base { uint32_t at; int site; }* bases = malloc(ODDS_BASES * sizeof *bases);
    int nw = 0, nb = 0, live = -1, liveCount = 0;
    bool seen[PD_CATCH_ODDS] = { false };
    uint32_t lo = UINT32_MAX, hi = 0;
    for (int i = 0; i < t->oddsCount; i++) {
        const uint32_t s = t->odds[i], from = s > ODDS_REACH ? s - ODDS_REACH : 0;
        if (from < lo) lo = from;
        if (s > hi) hi = s;
    }
    lo += ROM_BASE, hi += ROM_BASE + 1;
    for (size_t o = 0; words && bases && o < n; o += 4) {
        const uint32_t w = u32le(rom, o);
        if (w < lo || w > hi || !(w & 1)) continue;
        const uint32_t f = w - 1 - ROM_BASE;
        if ((u16(rom, f) & 0xFF00) != 0xB500 || nw >= ODDS_WORDS) continue;
        for (int i = 0; i < t->oddsCount; i++)
            if (f <= t->odds[i] && t->odds[i] - f <= ODDS_REACH) {
                words[nw++] = (struct named) { f, (uint32_t) o };
                break;
            }
    }
    for (int i = 0; i < t->oddsCount; i++) {
        const uint32_t s = t->odds[i];
        uint32_t fn = 0;
        for (int k = 0; k < nw; k++)
            if (words[k].fn <= s && s - words[k].fn <= ODDS_REACH && words[k].fn > fn) fn = words[k].fn;
        for (int k = 0; fn && k < nw; k++) {
            if (words[k].fn != fn) continue;
            const uint32_t w = words[k].word;
            // How many words before it are Thumb functions' addresses, as far as the table could reach.
            uint32_t run = 0;
            while (run < CMD_HANDLEBALLTHROW && w >= (run + 1) * 4) {
                const uint32_t f = u32le(rom, w - (run + 1) * 4);
                if (!(f & 1) || f - ROM_BASE < 1 || f - ROM_BASE >= n) break;
                run++;
            }
            for (uint32_t c = 0xB0; c <= CMD_HANDLEBALLTHROW; c = c == 0xD8 ? CMD_HANDLEBALLTHROW : c + 1)
                if (run >= c && nb < ODDS_BASES) bases[nb++] = (struct base) { ROM_BASE + w - c * 4, i };
        }
    }
    uint32_t blo = UINT32_MAX, bhi = 0;
    for (int k = 0; k < nb; k++) {
        if (bases[k].at < blo) blo = bases[k].at;
        if (bases[k].at > bhi) bhi = bases[k].at;
    }
    for (size_t o = 0; nb && o < n; o += 4) {
        const uint32_t w = u32le(rom, o);
        if (w < blo || w > bhi) continue;
        for (int k = 0; k < nb; k++)
            if (bases[k].at == w && !seen[bases[k].site]) seen[bases[k].site] = true, live = bases[k].site, liveCount++;
    }
    free(words);
    free(bases);
    if (!liveCount && rhh_expansion(rom, size)) // the command calls the function instead: the one compare there is
        for (int i = 0; i < t->oddsCount; i++)
            if (t->oddsStrong >> i & 1) live = i, liveCount++;
    if (liveCount != 1 || code_guarded(rom, size, ROM_BASE + t->odds[live]) || code_guarded(rom, size, ROM_BASE + t->odds[live] + 3)) return 0;
    return ROM_BASE + t->odds[live] + 2;
}

void pd_catch_try(struct pd_catch_search* t, const uint8_t* rom, size_t size, size_t o) {
    if (rom[o] == 0xFE && !pk_rom_on_demand()) {
        const int odds = odds_site(rom, size, o);
        if (odds && t->oddsCount < PD_CATCH_ODDS) {
            t->oddsStrong |= (uint32_t) (odds == 2) << t->oddsCount;
            t->odds[t->oddsCount++] = (uint32_t) o;
        } else if (odds) t->oddsCount = PD_CATCH_ODDS + 1; // too many: nothing
        return;
    }
    if (o < 16 || o + 16 >= size || t->more || !catch_site(rom, size, o)) return;
    if (t->at) {
        t->more = true; // more than one: not sure which
        return;
    }
    t->at = ROM_BASE + (uint32_t) o + 2;
    t->lo = t->at - CATCH_FN_REACH;
    t->from = (uint32_t) ((o + 3) & ~(size_t) 3);
}

// A word that is an address in the function round the site: handleballthrow's own, where a `push` is. The highest wins.
static void catch_entry(const uint8_t* rom, uint32_t w, uint32_t o, uint32_t* fn, uint32_t* tables, int* n) {
    if (!(w & 1) || o < CMD_HANDLEBALLTHROW * 4) return;
    if (w != *fn) {
        pk_rom_touch(rom + (w - 1 - ROM_BASE), 2);
        if (w < *fn || (u16(rom, w - 1 - ROM_BASE) & 0xFF00) != 0xB500) return;
        *fn = w;
        *n = 0;
    }
    if (*n < PD_CATCH_TABLES) tables[(*n)++] = ROM_BASE + o - CMD_HANDLEBALLTHROW * 4;
}

void pd_catch_word(struct pd_catch_search* t, const uint8_t* rom, uint32_t o, uint32_t w) {
    if (w - t->lo < t->at - t->lo) catch_entry(rom, w, o, &t->fn, t->tables, &t->n);
}

static uint32_t master_ball_end(const struct pd_catch_search* t, const uint8_t* rom, size_t size) {
    if (!t->at || t->more) return 0;
    const size_t n = size & ~(size_t) 3;
    // The function round the site must run: entry 0xEF of a table whose address the code loads. The pass looked for it from
    // the site on (t->from); what's before it is looked through here.
    uint32_t fn = 0, tables[PD_CATCH_TABLES];
    int nt = 0;
    for (size_t o = 0; o < t->from; o += 4) {
        pk_rom_walk(rom, n, o, 4);
        const uint32_t w = u32le(rom, o);
        if (w - t->lo < t->at - t->lo) {
            catch_entry(rom, w, (uint32_t) o, &fn, tables, &nt);
            pk_rom_touch(rom + o, 4);
        }
    }
    if (t->fn > fn) fn = t->fn, nt = 0;
    if (t->fn == fn)
        for (int i = 0; i < t->n && nt < PD_CATCH_TABLES; i++) tables[nt++] = t->tables[i];
    if (!fn) return 0;
    for (size_t o = 0; nt && o + 4 <= n; o += 4) {
        pk_rom_walk(rom, n, o, 4);
        const uint32_t w = u32le(rom, o);
        for (int i = 0; i < nt; i++)
            if (w == tables[i]) return t->at;
    }
    return 0;
}

uint32_t pd_catch_end(const struct pd_catch_search* t, const uint8_t* rom, size_t size) {
    const uint32_t at = master_ball_end(t, rom, size);
    return at ? at : odds_end(t, rom, size);
}

int pd_always_catch_at(const uint8_t* rom, size_t size, uint32_t site, struct pd_rom_write* out) {
    if (site < ROM_BASE + 18 || site - ROM_BASE + 16 >= size) return 0;
    const size_t at = site - ROM_BASE;
    pk_rom_touch(rom + at - 18, 48);
    const bool odds = !pk_rom_on_demand() && odds_site(rom, size, at - 2);
    if (!odds && !catch_site(rom, size, at - 2)) return 0;
    memset(out, 0, sizeof *out);
    out->addr = site - 2;
    out->len = 4;
    memcpy(out->expect, rom + at - 2, 4);
    // The cmp kept, `bne` -> nop.
    out->value[0] = rom[at - 2], out->value[1] = rom[at - 1], out->value[2] = 0xC0, out->value[3] = 0x46;
    if (odds && rom[at + 1] == 0xD8) { // the odds' `bhi` to the sure catch -> `b`
        const unsigned b = 0xE000 | ((unsigned) ((int) (rom[at] ^ 0x80) - 0x80) & 0x7FF);
        out->value[2] = (uint8_t) b, out->value[3] = (uint8_t) (b >> 8);
    }
    return 1;
}

int pd_always_catch_find(const uint8_t* rom, size_t size, struct pd_rom_write* out) {
    if (size < 64) return 0;
    struct pd_catch_search t = { 0 };
    pk_rom_touch(rom, 64);
    for (size_t o = 16; o + 2 <= size; o += 2) {
        pk_rom_walk(rom, size, o, 64);
        if ((rom[o + 1] & 0xF8) == 0x28) pd_catch_try(&t, rom, size, o);
        if (t.at && !(o & 3) && o + 4 <= size) pd_catch_word(&t, rom, (uint32_t) o, u32le(rom, o));
    }
    return pd_always_catch_at(rom, size, pd_catch_end(&t, rom, size), out);
}

// --- EASY FISHING (EasyFishing.kt) ---

static long push_lr_before(const uint8_t* rom, size_t at, size_t reach) {
    for (long o = (long) (at & ~(size_t) 1); o >= 0 && at - (size_t) o <= reach; o -= 2)
        if ((u16(rom, (size_t) o) & 0xFF00) == 0xB500) return o;
    return -1;
}

// bl Random; movs r1, #1; ands r1, r0; cmp r1, #0; beq bite; movs r0, #FISHING_NO_BITE; strh r0, [task, #8] from the movs.
static bool fish_bite(const uint8_t* rom, size_t i) {
    return u16(rom, i) == 0x2101 && u16(rom, i + 2) == 0x4001 && u16(rom, i + 4) == 0x2900 && (u16(rom, i + 6) & 0xFF80) == 0xD000 &&
           (u16(rom, i + 8) & 0xF8FF) == 0x200B && (u16(rom, i + 10) & 0xFFC0) == 0x8100 && (u16(rom, i - 4) & 0xF800) == 0xF000 &&
           (u16(rom, i - 2) & 0xF800) == 0xF800;
}

// cmp r1, r0; ble +2; movs r0, #FISHING_START_ROUND; strh r0, [task, #8]
static bool fish_dots(const uint8_t* rom, size_t i) {
    return u16(rom, i) == 0x4281 && u16(rom, i + 2) == 0xDD01 && u16(rom, i + 4) == 0x2003 && (u16(rom, i + 6) & 0xFFC7) == 0x8100;
}

void pd_fish_try(struct pd_fish_search* t, const uint8_t* rom, size_t size, size_t i) {
    if (i < 4 || i + 12 >= size || t->more) return;
    if (fish_bite(rom, i)) {
        if (t->bite) t->more = true;
        t->bite = ROM_BASE + (uint32_t) i + 6;
        pk_rom_touch(rom + (i > 0x100 ? i - 0x100 : 0), 0x110);
        const long fn = push_lr_before(rom, i + 6, 0x100);
        t->biteWord = fn < 0 ? 0 : ROM_BASE + (uint32_t) fn + 1;
        t->from = (uint32_t) ((i + 3) & ~(size_t) 3);
    }
    if (fish_dots(rom, i)) {
        if (t->dots) t->more = true;
        t->dots = ROM_BASE + (uint32_t) i + 6;
    }
}

void pd_fish_word(struct pd_fish_search* t, uint32_t o, uint32_t w) {
    if (w == t->biteWord && w && t->n < PD_FISH_STEPS) t->steps[t->n++] = o;
}

// pokeemerald-expansion's and its relatives' fishing (EasyFishing.kt's findNewer): the roll that ends in "no bite" never does,
// and the step that would start another round doesn't. Reads all over the ROM: only with the whole of it in memory.

// The roll at [at], its branch to "no bite" at [none]: 2 = `movs r1, #1; ands r1, r0; cmp r1, #0; beq` past it, 1 = to it.
static int fish_roll(const uint8_t* rom, size_t at) {
    const unsigned b = u16(rom, at);
    if (at >= 6 && u16(rom, at - 6) == 0x2101 && u16(rom, at - 4) == 0x4001 && u16(rom, at - 2) == 0x2900 && (b & 0xFF80) == 0xD000) return 2;
    return (b & 0xF000) == 0xD000 && (b & 0x0F00) < 0x0E00 ? 1 : 0;
}

static bool fish_newer(const uint8_t* rom, size_t size, uint32_t* bite, uint32_t* dots) {
    const size_t n = size & ~(size_t) 3;
    int found = 0;
    for (size_t none = 0x40; none + 0x200 < n; none += 2) {
        // movs rX, #8..15; strh rX, [rT, #8], after `bl; (lsls r0, #24;) cmp r0, #0; bne`.
        const unsigned store = u16(rom, none), to = u16(rom, none + 2);
        if ((store & 0xF8F8) != 0x2008 || (to & 0xFFC0) != 0x8100 || (to & 7) != (store >> 8 & 7)) continue;
        if ((u16(rom, none - 2) & 0xFF00) != 0xD100 || u16(rom, none - 4) != 0x2800) continue;
        if (!is_bl(rom, u16(rom, none - 6) == 0x0600 ? none - 10 : none - 8)) continue;
        size_t fn = none, end;
        while (none - fn <= 0x3E && (u16(rom, fn) & 0xFF00) != 0xB500) fn -= 2;
        if (none - fn > 0x3E) continue;
        for (end = fn + 0x10; end < fn + 0x110 && (u16(rom, end) & 0xFF00) != 0xB500; end += 2) {}
        bool cups = false, hold = false; // the two abilities CHECK_FOR_BITE asks about
        for (size_t q = fn; q < end; q += 2) {
            const unsigned h = u16(rom, q), op = h & 0xF800;
            if (op != 0x2000 && op != 0x2800 && op != 0x3800) continue;
            cups |= (h & 0xFF) == 21;
            hold |= (h & 0xFF) == 60;
        }
        if (!cups || !hold) continue;
        size_t roll = 0;
        int rolls = 0;
        for (size_t q = none + 4; q < end; q += 2) {
            const unsigned b = u16(rom, q);
            if ((b & 0xF000) == 0xD000 && (b & 0x0F00) < 0x0E00 && (long) q + 4 + 2 * (long) (int8_t) (b & 0xFF) == (long) none) roll = q, rolls++;
        }
        for (size_t q = none + 4; q + 10 < end; q += 2)
            if (fish_roll(rom, q + 6) == 2 && u16(rom, q + 8) == store) roll = q + 6, rolls++;
        if (rolls != 1) continue;
        // The task's step table names the function once; the steps after it are looked through for the next round's start.
        const uint32_t word = ROM_BASE + (uint32_t) fn + 1;
        size_t entry = 0;
        int named = 0;
        for (size_t o = 0; o < n && named < 2; o += 4)
            if (u32le(rom, o) == word) entry = o, named++;
        if (named != 1) continue;
        size_t again = 0;
        int rounds = 0;
        for (size_t k = 1; k <= 10 && entry + 4 * k + 4 <= n; k++) {
            const uint32_t p = u32le(rom, entry + 4 * k), step = p - ROM_BASE - 1;
            if (!(p & 1) || step >= n - 0x200) break;
            for (size_t o = step; o < step + 0x100 && (o == step || (u16(rom, o) & 0xFF00) != 0xB500); o += 2) {
                const unsigned h = u16(rom, o);
                if ((h & 0xF8FF) == 0x2003 && (u16(rom, o + 2) & 0xFFC7) == (0x8100 | (h >> 8 & 7))) again = o + 2, rounds++;
            }
        }
        if (rounds > 1) continue;
        if (found++) return false;
        *bite = ROM_BASE + (uint32_t) roll;
        *dots = rounds ? ROM_BASE + (uint32_t) again : 0;
    }
    return found == 1;
}

static bool fish_steps(const struct pd_fish_search* t, const uint8_t* rom, size_t size) {
    if (!t->bite || !t->dots || t->more || !t->biteWord) return false;
    const size_t dots = t->dots - ROM_BASE;
    pk_rom_touch(rom + (dots > 0x100 ? dots - 0x100 : 0), 0x110);
    const long dotsFn = push_lr_before(rom, dots, 0x100);
    if (dotsFn < 0) return false;
    // The task's step table: CHECK_MORE_DOTS three entries after CHECK_FOR_BITE. What's before the bite is looked through here.
    const uint32_t dotsWord = ROM_BASE + (uint32_t) dotsFn + 1;
    int seen = 0;
    for (size_t i = 0; i < t->from && seen < PD_FISH_STEPS; i += 4) {
        pk_rom_walk(rom, size, i, 16);
        if (u32le(rom, i) != t->biteWord) continue;
        seen++;
        if (i + 16 <= size && u32le(rom, i + 12) == dotsWord) return true;
    }
    for (int k = 0; k < t->n && seen < PD_FISH_STEPS; k++, seen++) {
        if ((size_t) t->steps[k] + 16 > size) continue;
        pk_rom_touch(rom + t->steps[k], 16);
        if (u32le(rom, t->steps[k] + 12) == dotsWord) return true;
    }
    return false;
}

bool pd_fish_end(struct pd_fish_search* t, const uint8_t* rom, size_t size) {
    return fish_steps(t, rom, size) || (size > 0x1000 && !pk_rom_on_demand() && fish_newer(rom, size, &t->bite, &t->dots));
}

// The newer builds' writes: the roll's branch, and the next round's `strh` where the engine has rounds.
static int fishing_newer_at(const uint8_t* rom, size_t size, uint32_t biteSite, uint32_t dotsSite, struct pd_rom_write* out) {
    if (pk_rom_on_demand() || biteSite < ROM_BASE + 10 || biteSite - ROM_BASE + 6 >= size) return 0;
    const size_t bite = biteSite - ROM_BASE;
    const int roll = fish_roll(rom, bite);
    if (!roll) return 0;
    memset(out, 0, 2 * sizeof *out);
    out[0].addr = biteSite, out[0].len = 2;
    memcpy(out[0].expect, rom + bite, 2);
    out[0].value[0] = roll == 2 ? rom[bite] : 0xC0, out[0].value[1] = roll == 2 ? 0xE0 : 0x46;
    if (!dotsSite) return 1;
    if (dotsSite < ROM_BASE + 10 || dotsSite - ROM_BASE + 6 >= size) return 0;
    const size_t dots = dotsSite - ROM_BASE;
    const unsigned h = u16(rom, dots - 2);
    if ((h & 0xF8FF) != 0x2003 || (u16(rom, dots) & 0xFFC7) != (0x8100 | (h >> 8 & 7))) return 0;
    out[1].addr = dotsSite, out[1].len = 2;
    memcpy(out[1].expect, rom + dots, 2);
    out[1].value[0] = 0xC0, out[1].value[1] = 0x46;
    return 2;
}

static int fishing_steps_at(const uint8_t* rom, size_t size, uint32_t biteSite, uint32_t dotsSite, struct pd_rom_write* out) {
    if (biteSite < ROM_BASE + 10 || dotsSite < ROM_BASE + 10 || biteSite - ROM_BASE + 6 >= size || dotsSite - ROM_BASE + 6 >= size) return 0;
    const size_t bite = biteSite - ROM_BASE, dots = dotsSite - ROM_BASE;
    pk_rom_touch(rom + bite - 10, 16);
    const bool first = fish_bite(rom, bite - 6);
    const unsigned b = 0xE000u | (u16(rom, bite) & 0xFF);
    memset(out, 0, 2 * sizeof *out);
    out[0].addr = biteSite, out[0].len = 2;
    memcpy(out[0].expect, rom + bite, 2);
    out[0].value[0] = (uint8_t) b, out[0].value[1] = (uint8_t) (b >> 8);
    pk_rom_touch(rom + dots - 6, 8);
    if (!first || !fish_dots(rom, dots - 6)) return 0;
    out[1].addr = dotsSite, out[1].len = 2;
    memcpy(out[1].expect, rom + dots, 2);
    out[1].value[0] = 0xC0, out[1].value[1] = 0x46;
    return PD_FISHING_WRITES;
}

int pd_easy_fishing_at(const uint8_t* rom, size_t size, uint32_t biteSite, uint32_t dotsSite, struct pd_rom_write* out) {
    const int n = fishing_steps_at(rom, size, biteSite, dotsSite, out);
    return n ? n : fishing_newer_at(rom, size, biteSite, dotsSite, out);
}

int pd_easy_fishing_find(const uint8_t* rom, size_t size, struct pd_rom_write* out) {
    struct pd_fish_search t = { 0 };
    pk_rom_touch(rom, 16);
    for (size_t i = 4; i + 2 <= size && !t.more; i += 2) {
        pk_rom_walk(rom, size, i, 16);
        if (rom[i + 1] == 0x21 || rom[i + 1] == 0x42) pd_fish_try(&t, rom, size, i);
        if (t.bite && !(i & 3) && i + 4 <= size) pd_fish_word(&t, (uint32_t) i, u32le(rom, i));
    }
    return pd_fish_end(&t, rom, size) ? pd_easy_fishing_at(rom, size, t.bite, t.dots, out) : 0;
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
