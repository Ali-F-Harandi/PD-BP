#include "pd_qol.h"

#include <stdlib.h>
#include <string.h>

#include "../../shared/src/commonMain/cpp/pk_rom_touch.h"
#include "pd_games.h"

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

enum { SIG_CHECK, SIG_SURF, SIG_GETEXP, SIG_GETEXP_RS, SIGS };

// [sig] at [at], its signature parsed the first time.
static bool known_sig_at(const uint8_t* rom, size_t size, size_t at, int sig) {
    static const char* const HEX[SIGS] = { CHECK_SIG, SURF_SIG, GETEXP_SIG, GETEXP_RS_SIG };
    static int16_t parsed[SIGS][PD_QOL_SIG_MAX];
    static int len[SIGS];
    if (!len[sig]) {
        int wide[PD_QOL_SIG_MAX];
        const int n = sig_parse(HEX[sig], wide, PD_QOL_SIG_MAX);
        for (int i = 0; i < n; i++) parsed[sig][i] = (int16_t)wide[i];
        len[sig] = n;
    }
    const int n = len[sig];
    if (at > size || (size_t)n > size - at) return false;
    for (int i = 0; i < n; i++) if (parsed[sig][i] != ANY && rom[at + (size_t)i] != parsed[sig][i]) return false;
    return true;
}

static void site_found(struct pd_site_search* t, size_t at) {
    if (t->at) t->more = true;
    else t->at = ROM_BASE + (uint32_t)at;
}

void pd_qol_try(struct pd_qol_search* t, const uint8_t* rom, size_t size, size_t o) {
    const unsigned h = u16(rom + o);
    if (h == 0xB530) {
        if (known_sig_at(rom, size, o, SIG_SURF)) site_found(&t->surf, o);
    } else if (h == 0xB5F0) {
        if (known_sig_at(rom, size, o, SIG_CHECK)) site_found(&t->check, o);
        if (!(o & 3)) {
            if (known_sig_at(rom, size, o, SIG_GETEXP)) site_found(&t->getexp, o);
            if (known_sig_at(rom, size, o, SIG_GETEXP_RS)) site_found(&t->getexpRs, o);
        }
    }
}

uint32_t pd_qol_getexp_site(const struct pd_qol_search* t) {
    return t->getexp.at ? pd_site_end(&t->getexp) : pd_site_end(&t->getexpRs);
}

static void search_all(struct pd_qol_search* t, const uint8_t* rom, size_t size) {
    memset(t, 0, sizeof *t);
    for (size_t o = 0; o + 2 <= size; o += 2) {
        pk_rom_walk(rom, size, o, PD_HELPER_AHEAD);
        if (rom[o + 1] == 0xB5) pd_qol_try(t, rom, size, o);
    }
}

static long bl_target(const uint8_t* rom, size_t size, size_t at) {
    if (at + 4 > size) return -1;
    unsigned h1 = u16(rom + at), h2 = u16(rom + at + 2);
    if ((h1 & 0xF800) != 0xF000 || (h2 & 0xF800) != 0xF800) return -1;
    int hi = (int)(h1 & 0x7FF);
    if (hi & 0x400) hi -= 0x800;
    return (long)at + 4 + (long)hi * 4096 + ((long)(h2 & 0x7FF) << 1);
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
    struct pd_qol_search t;
    search_all(&t, rom, size);
    const int n = pd_qol_no_hms_at(rom, size, pd_site_end(&t.check), pd_site_end(&t.surf), out, max);
    if (n) return n;
    uint32_t at[PD_HM_NEWER_MAX];
    pd_qol_hm_newer(rom, size, at);
    return pd_qol_no_hms_newer_at(rom, size, at, out, max);
}

int pd_qol_no_hms_at(const uint8_t* rom, size_t size, uint32_t check, uint32_t surf, struct pd_rom_write* out, int max) {
    if (check < ROM_BASE || surf < ROM_BASE || (check & 3) || max < PD_HM_WRITES_MAX) return 0;
    const long c = (long)(check - ROM_BASE), s = (long)(surf - ROM_BASE);
    if ((size_t)c + 0x100 > size || (size_t)s + 0x100 > size) return 0;
    pk_rom_touch(rom + c, 0x100);
    pk_rom_touch(rom + s, 0x100);
    if (!known_sig_at(rom, size, (size_t)c, SIG_CHECK) || !known_sig_at(rom, size, (size_t)s, SIG_SURF)) return 0;
    long readHalf = bl_target(rom, size, (size_t)c + 0x02);
    long get = bl_target(rom, size, (size_t)c + 0x1C);
    long knows = bl_target(rom, size, (size_t)c + 0x28);
    if (readHalf < 0 || get < 0 || knows < 0 || bl_target(rom, size, (size_t)c + 0x62) != get) return 0;
    if (bl_target(rom, size, (size_t)s + 0x16) != knows || bl_target(rom, size, (size_t)s + 0x3C) != get) return 0;
    uint32_t result = u32(rom + c + 0x14), var8004 = u32(rom + c + 0x44), party = u32(rom + c + 0x78);
    if (u32(rom + c + 0x40) != result || result != var8004 + 0x10 || u32(rom + s + 0x4C) != party) return 0;
    // Ruby / Sapphire's party is in IWRAM.
    if (!((party >= 0x02000000u && party < 0x02040000u) || (party >= 0x03000000u && party < 0x03008000u))) return 0;
    if (var8004 < 0x02000000u || var8004 >= 0x02040000u) return 0;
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

// --- NO HMS NEEDED in newer engines (HmFree.kt's locateNewer: what each step looks for and why is there) ---

#define HM_COMMAND 0x7C // ScrCmd_checkpartymove's number
#define HM_TABLE_MIN 0xC0
#define HM_TABLE_MAX 0x400
#define HM_REACH 0x200
#define HM_TABLES 64
#define HM_TESTS 512

struct hm_test { long callee; size_t branch; };
struct hm_tests { struct hm_test t[HM_TESTS]; int n; };

// The code a command table's word names (the ROM's or its mirror's address, Thumb), as an offset; -1 = none.
static long hm_code(uint32_t w, size_t n) {
    if (!(w & 1)) return -1;
    if (w >= ROM_BASE && w - ROM_BASE < n) return (long)((w - ROM_BASE) & ~1u);
    if (w >= 0x0A000000u && w - 0x0A000000u < n) return (long)((w - 0x0A000000u) & ~1u);
    return -1;
}

static bool hm_party_size(unsigned h) { return (h & 0xF8FF) == 0x2006; } // movs rN, #6

// A call at [o] whose yes / no is tested right after it: its branch, 0 for none.
static size_t hm_test_at(const uint8_t* rom, size_t size, size_t o, long* callee) {
    if (o + 12 > size) return 0;
    *callee = bl_target(rom, size, o);
    if ((u16(rom + o) & 0xF800) != 0xF000 || (u16(rom + o + 2) & 0xF800) != 0xF800) return 0;
    size_t q = o + 4;
    if (u16(rom + q) == 0x0600) q += 2;
    if (u16(rom + q) == 0x0E00) q += 2;
    const unsigned cmp = u16(rom + q);
    return (cmp == 0x2800 || cmp == 0x2801) && (u16(rom + q + 2) & 0xFE00) == 0xD000 ? q + 2 : 0;
}

static bool hm_add(struct hm_tests* l, long callee, size_t branch) {
    if (l->n >= HM_TESTS) return false;
    l->t[l->n++] = (struct hm_test) { callee, branch };
    return true;
}

// The only test of [callee] in [l], 0 when there is none or more than one.
static size_t hm_single(const struct hm_tests* l, long callee) {
    size_t at = 0;
    for (int i = 0; i < l->n; i++)
        if (l->t[i].callee == callee) {
            if (at) return 0;
            at = l->t[i].branch;
        }
    return at;
}

// The tests in [f, end) of calls not given a number.
static void hm_tests_in(const uint8_t* rom, size_t size, size_t f, size_t end, struct hm_tests* l) {
    l->n = 0;
    for (size_t o = f; o < end;) {
        const bool call = (u16(rom + o) & 0xF800) == 0xF000 && (u16(rom + o + 2) & 0xF800) == 0xF800;
        long callee;
        if (call && (u16(rom + o - 2) & 0xF800) != 0x2000 && (u16(rom + o - 4) & 0xFF00) != 0x2100) {
            const size_t b = hm_test_at(rom, size, o, &callee);
            if (b) hm_add(l, callee, b);
        }
        o += call ? 4 : 2;
    }
}

static int hm_answers(const uint8_t* rom, size_t f, size_t end) {
    int n = 0;
    for (size_t o = f; o < end; o += 2) n += hm_party_size(u16(rom + o));
    return n;
}

// The command starts with a jump to the hack's own, which answers PARTY_SIZE once (Clover).
static bool hm_hooked(const uint8_t* rom, size_t size, size_t f) {
    for (size_t o = f; o < f + 0x10; o += 2) {
        if ((u16(rom + o) & 0xFF00) != 0x4900 || u16(rom + o + 2) != 0x4708) continue;
        const uint32_t w = literal(rom, size, o), to = w - ROM_BASE;
        if (w < ROM_BASE || !(to & 1) || to < 0x200 || to >= size - 0x40) return false;
        return hm_answers(rom, to - 1, (size_t)to + 0x1F) == 1;
    }
    return false;
}

// The routine asked about Surf's own test of it, or of several the one in a function that starts by the badge's flag.
static size_t hm_water(const uint8_t* rom, const struct hm_tests* surf, long callee) {
    const size_t one = hm_single(surf, callee);
    if (one) return one;
    size_t at = 0;
    for (int i = 0; i < surf->n; i++) {
        if (surf->t[i].callee != callee) continue;
        const size_t b = surf->t[i].branch;
        bool flag = false;
        for (size_t o = b - 0x24; o < b && !flag; o += 2)
            flag = u16(rom + o) == 0x2008 && (u16(rom + o - 2) & 0xFF00) == 0xB500 && (u16(rom + o + 2) & 0xF800) == 0xF000 &&
                   (u16(rom + o + 4) & 0xF800) == 0xF800;
        if (!flag) continue;
        if (at) return 0;
        at = b;
    }
    return at;
}

static bool hm_word_is_nop(const uint8_t* rom, size_t n, long o) { return o >= 0 && (size_t)o + 4 <= n && u32(rom + o) == 0x47702000u; }

static int hm_tables(const uint8_t* rom, size_t n, uint32_t tables[HM_TABLES]) {
    int count = 0, run = 0;
    bool taken = false;
    for (size_t i = 0; i + 4 <= n; i += 4) {
        const long o = hm_code(u32(rom + i), n);
        if (o < 0) {
            run = 0;
            taken = false;
            continue;
        }
        if (taken || ++run < 2 || !hm_word_is_nop(rom, n, o) || !hm_word_is_nop(rom, n, hm_code(u32(rom + i - 4), n))) continue;
        const size_t t = i - 4;
        bool all = t + HM_TABLE_MIN * 4 <= n;
        for (size_t k = 2; all && k < HM_TABLE_MIN; k++) all = hm_code(u32(rom + t + k * 4), n) >= 0;
        if (all && count < HM_TABLES) tables[count++] = (uint32_t)t, taken = true;
    }
    return count;
}

// Where the command at [f] ends: at the nearest of the table's [all] after it, HM_REACH at most.
static size_t hm_end(const uint8_t* rom, size_t n, size_t t, int all, size_t f) {
    size_t end = f + HM_REACH < n - 12 ? f + HM_REACH : n - 12;
    for (int k = 0; k < all; k++) {
        const long g = hm_code(u32(rom + t + (size_t)k * 4), n);
        if (g > (long)f && (size_t)g < end) end = (size_t)g;
    }
    return end;
}

static bool hm_answered_before(const uint8_t* rom, size_t f, size_t branch) { return hm_answers(rom, f, branch) > 0; }

static void hm_search(const uint8_t* rom, size_t n, struct hm_tests* surf, struct hm_tests* calls, uint32_t out[PD_HM_NEWER_MAX]) {
    uint32_t tables[HM_TABLES];
    const int count = hm_tables(rom, n, tables);
    if (!count) return;
    long callee;
    for (size_t i = 0; i + 16 <= n; i += 2) {
        if (u16(rom + i) != 0x2139) continue; // movs r1, #MOVE_SURF
        for (size_t q = i + 2; q <= i + 4; q += 2) {
            const size_t b = hm_test_at(rom, n, q, &callee);
            if (b >= 0x28 && !hm_add(surf, callee, b)) return;
        }
    }
    // Vanilla's shape.
    size_t foundF = 0;
    long foundCallee = 0;
    int found = 0;
    for (int i = 0; i < count; i++) {
        const long at = hm_code(u32(rom + tables[i] + HM_COMMAND * 4), n);
        if (at < 4) continue;
        const size_t f = (size_t)at, end = hm_end(rom, n, tables[i], HM_TABLE_MIN, f);
        const bool hook = hm_hooked(rom, n, f);
        if (hm_answers(rom, f, end) + hook != 1) continue;
        hm_tests_in(rom, n, f, end, calls);
        for (int k = 0; k < calls->n; k++) {
            const size_t check = hm_single(calls, calls->t[k].callee), water = check ? hm_water(rom, surf, calls->t[k].callee) : 0;
            if (!water || (!hook && !hm_answered_before(rom, f, check))) continue;
            if (!found || foundF != f || foundCallee != calls->t[k].callee) found++;
            foundF = f;
            foundCallee = calls->t[k].callee;
            out[0] = ROM_BASE + (uint32_t)check;
            out[1] = ROM_BASE + (uint32_t)water;
        }
    }
    if (found == 1) return;
    memset(out, 0, PD_HM_NEWER_MAX * sizeof *out);
    // The relaxed reading: the whole table's bounds, the first-tested routine, the same check under other commands.
    found = 0;
    for (int i = 0; i < count; i++) {
        const size_t t = tables[i];
        int all = 0;
        while (t + (size_t)all * 4 + 4 <= n && all < HM_TABLE_MAX && hm_code(u32(rom + t + (size_t)all * 4), n) >= 0) all++;
        if (all <= HM_COMMAND) continue;
        const long at = hm_code(u32(rom + t + HM_COMMAND * 4), n);
        if (at < 4) continue;
        const size_t f = (size_t)at, end = hm_end(rom, n, t, all, f);
        if (hm_answers(rom, f, end) != 1) continue;
        hm_tests_in(rom, n, f, end, calls);
        size_t check = 0, water = 0;
        for (int k = 0; k < calls->n; k++) {
            const size_t c = hm_single(calls, calls->t[k].callee), w = c ? hm_single(surf, calls->t[k].callee) : 0;
            if (!w || !hm_answered_before(rom, f, c) || (check && c >= check)) continue;
            check = c;
            water = w;
            callee = calls->t[k].callee;
        }
        if (!check) continue;
        if (found++) { // more than one table's: none
            memset(out, 0, PD_HM_NEWER_MAX * sizeof *out);
            return;
        }
        out[0] = ROM_BASE + (uint32_t)check;
        out[1] = ROM_BASE + (uint32_t)water;
        int more = 2;
        for (int k = 0; k < all; k++) {
            const long g = hm_code(u32(rom + t + (size_t)k * 4), n);
            bool again = g < 4 || g == at;
            for (int b = 0; b < k && !again; b++) again = hm_code(u32(rom + t + (size_t)b * 4), n) == g;
            if (again) continue;
            const size_t gEnd = hm_end(rom, n, t, all, (size_t)g);
            hm_tests_in(rom, n, (size_t)g, gEnd, calls);
            const size_t c = hm_single(calls, callee);
            if (!c || hm_answers(rom, (size_t)g, gEnd) != 1 || !hm_answered_before(rom, (size_t)g, c)) continue;
            if (more >= PD_HM_NEWER_MAX) { // more than we can keep: none rather than some
                memset(out, 0, PD_HM_NEWER_MAX * sizeof *out);
                return;
            }
            out[more++] = ROM_BASE + (uint32_t)c;
        }
    }
}

void pd_qol_hm_newer(const uint8_t* rom, size_t size, uint32_t out[PD_HM_NEWER_MAX]) {
    memset(out, 0, PD_HM_NEWER_MAX * sizeof *out);
    const size_t n = size & ~(size_t)3;
    if (n < 0x100000 || pk_rom_on_demand()) return; // reads the whole ROM: not a piece at a time off a card
    struct hm_tests* surf = calloc(2, sizeof *surf);
    if (surf) hm_search(rom, n, surf, surf + 1, out);
    free(surf);
}

int pd_qol_no_hms_newer_at(const uint8_t* rom, size_t size, const uint32_t at[PD_HM_NEWER_MAX], struct pd_rom_write* out, int max) {
    int n = 0;
    for (; n < PD_HM_NEWER_MAX && at[n]; n++) {
        const size_t o = at[n] - ROM_BASE;
        if (n >= max || at[n] < ROM_BASE + 2 || o + 2 > size) return 0;
        pk_rom_touch(rom + o - 2, 4);
        const unsigned cmp = u16(rom + o - 2), b = u16(rom + o);
        if ((cmp != 0x2800 && cmp != 0x2801) || (b & 0xFE00) != 0xD000) return 0;
        struct pd_rom_write* w = &out[n];
        memset(w, 0, sizeof *w);
        w->addr = at[n];
        w->len = 2;
        memcpy(w->expect, rom + o, 2);
        const bool knowsTaken = (cmp == 0x2801) != ((b & 0x0100) != 0);
        // The branch the "knows it" answer takes: always, or never where it's the other one's.
        w->value[0] = knowsTaken ? rom[o] : 0xC0;
        w->value[1] = !knowsTaken ? 0x46 : rom[o] & 0x80 ? 0xE7 : 0xE0;
    }
    return n;
}

// --- EXP SHARE in the games whose getexp isn't retail's as it was (ExpShare.kt's findNewer, findByWriter, sharedByGame) ---

#define CMD_GETEXP 0x23 // getexp's command number in every Gen 3 game
#define EWRAM_AT(a) ((a) >= 0x02000000u && (a) < 0x0203FFFFu)
#define OWN_TEST 0x268 // retail's "did this one fight?", this far into getexp

// The words after a jump table's entry [fn] .. its command table's start, and whether any code loads that table.
struct cmd_tables { uint32_t at[32]; int n; };

static void table_add(struct cmd_tables* t, uint32_t at) {
    for (int i = 0; i < t->n; i++) if (t->at[i] == at) return;
    if (t->n < 32) t->at[t->n++] = at;
}

static bool table_loaded(const struct cmd_tables* t, const uint8_t* rom, size_t n) {
    if (!t->n) return false;
    for (size_t o = 0; o + 4 <= n; o += 4) {
        const uint32_t w = u32(rom + o);
        if (w >> 25 != ROM_BASE >> 25) continue;
        for (int i = 0; i < t->n; i++) if (t->at[i] == w) return true;
    }
    return false;
}

// The game runs the getexp at [c]: it is entry 0x23 of a battle script command table the code loads (CFRU keeps the old
// function and runs its own from a new table).
static bool getexp_runs(const uint8_t* rom, size_t n, size_t c) {
    struct cmd_tables t = { .n = 0 };
    const uint32_t fn = ROM_BASE + (uint32_t)c + 1;
    for (size_t o = CMD_GETEXP * 4; o + 4 <= n; o += 4)
        if (u32(rom + o) == fn) table_add(&t, ROM_BASE + (uint32_t)o - CMD_GETEXP * 4);
    return table_loaded(&t, rom, n);
}

// `ldr rBase, [pc]` at [j]: its pool's offset, or 0.
static size_t pool_of(const uint8_t* rom, size_t n, size_t j, unsigned base) {
    const unsigned y = u16(rom + j);
    if ((y & 0xF800) != 0x4800 || (y >> 8 & 7) != base) return 0;
    const size_t pool = ((j + 4) & ~(size_t)3) + (size_t)(y & 0xFF) * 4;
    return pool + 4 <= n ? pool : 0;
}

// gcc's getexp: `lsls rI, rN, #30`, `lsrs rI, rI, #31`, the array from the pool, `ldrb rD, [rB, rI]`: one address in the
// whole ROM with that shape, loaded elsewhere too.
static uint32_t exp_newer(const uint8_t* rom, size_t n) {
    uint32_t found = 0;
    for (size_t i = 8; i + 8 <= n; i += 2) {
        const unsigned w = u16(rom + i), index = w & 7;
        if ((w & 0xFFC0) != 0x0FC0 || (w >> 3 & 7) != index) continue;
        bool shifted = false;
        for (size_t b = 1; b <= 3 && !shifted; b++) shifted = (u16(rom + i - 2 * b) & 0xFFC7) == (0x0780 | index);
        if (!shifted) continue;
        for (size_t k = 1; k <= 3; k++) {
            const unsigned x = u16(rom + i + 2 * k), a = x >> 3 & 7, b = x >> 6 & 7;
            if ((x & 0xFE00) != 0x5C00) continue;
            if (a != index && b != index) break;
            const unsigned base = b == index ? a : b;
            for (size_t j = i - 8; j < i + 2 * k; j += 2) {
                const size_t pool = pool_of(rom, n, j, base);
                const uint32_t addr = pool ? u32(rom + pool) : 0;
                if (!EWRAM_AT(addr)) continue;
                if (found && found != addr) return 0;
                found = addr;
            }
            break;
        }
    }
    int loads = 0;
    for (size_t o = 0; found && o + 4 <= n && loads < 2; o += 4) loads += u32(rom + o) == found;
    return loads >= 2 ? found : 0;
}

// The array the shift at [i] ends up indexing after its mask, 0 for none; [write] = by a store.
static uint32_t masked_index(const uint8_t* rom, size_t n, size_t i, bool* write) {
    const unsigned index = u16(rom + i) & 7;
    size_t mask = 1;
    while (mask <= 4 && (u16(rom + i + 2 * mask) & 0xFFC7) != (0x4000 | index)) mask++;
    if (mask > 4) return 0;
    for (size_t k = mask + 1; k <= mask + 3; k++) {
        const unsigned x = u16(rom + i + 2 * k), a = x >> 3 & 7, b = x >> 6 & 7;
        if ((x & 0xFE00) != 0x5C00 && (x & 0xFE00) != 0x5400) continue;
        *write = (x & 0xFE00) == 0x5400;
        if (a != index && b != index) return 0;
        const unsigned base = b == index ? a : b;
        for (size_t j = i + 2 * k - 2; j >= i - 22; j -= 2) {
            if ((u16(rom + j) & 0xF800) != 0x4800 || (u16(rom + j) >> 8 & 7) != base) continue;
            const size_t pool = pool_of(rom, n, j, base);
            const uint32_t addr = pool ? u32(rom + pool) : 0;
            return EWRAM_AT(addr) ? addr : 0;
        }
        return 0;
    }
    return 0;
}

// The getexp the battle runs reads [array] by the fainted foe's flank.
static bool exp_read_by_getexp(const uint8_t* rom, size_t n, uint32_t array) {
    size_t reads[64];
    int count = 0;
    for (size_t pool = 0; pool + 4 <= n; pool += 4) {
        if (u32(rom + pool) != array) continue;
        for (size_t j = pool > 1026 ? pool - 1024 : 2; j < pool; j += 2) {
            const unsigned y = u16(rom + j);
            if ((y & 0xF800) != 0x4800 || ((j + 4) & ~(size_t)3) + (size_t)(y & 0xFF) * 4 != pool || j + 26 > n) continue;
            const unsigned before = u16(rom + j - 2);
            int index = (before & 0xFFC0) == 0x0840 ? (int)(before & 7) : -1;
            for (size_t k = 1; k <= 11; k++) {
                const unsigned x = u16(rom + j + 2 * k);
                if ((x & 0xFFC0) == 0x0E40) index = (int)(x & 7);
                else if (index >= 0 && (x & 0xFE00) == 0x1800 && ((int)(x >> 3 & 7) == index || (int)(x >> 6 & 7) == index)) {
                    const unsigned load = u16(rom + j + 2 * k + 2);
                    if ((load & 0xFFC0) == 0x7800 && (load >> 3 & 7) == (x & 7) && count < 64) reads[count++] = j;
                    break;
                }
            }
        }
    }
    struct cmd_tables t = { .n = 0 };
    for (size_t o = CMD_GETEXP * 4; count && o + 4 <= n; o += 4) {
        const uint32_t w = u32(rom + o);
        if ((w & 3) != 1 || w < ROM_BASE || w - ROM_BASE >= n) continue;
        const size_t fn = w - ROM_BASE - 1;
        for (int i = 0; i < count; i++)
            if (reads[i] >= fn && reads[i] - fn <= 0x140) {
                table_add(&t, ROM_BASE + (uint32_t)o - CMD_GETEXP * 4);
                break;
            }
    }
    return table_loaded(&t, rom, n);
}

// The same array by the code that writes it: agbcc's loop over every foe flank, or gcc's shift before its mask.
static uint32_t exp_by_writer(const uint8_t* rom, size_t n) {
    static const uint16_t LOOP[7] = { 0x2402, 0x1C08, 0x4020, 0x1040, 0x1940, 0x7003, 0x3102 };
    size_t loop = 0;
    int loops = 0;
    uint32_t masked = 0;
    bool several = false, read = false, written = false;
    for (size_t i = 24; i + 24 <= n; i += 2) {
        const unsigned w = u16(rom + i);
        if (w == LOOP[0]) {
            int k = 1;
            while (k < 7 && u16(rom + i + 2 * (size_t)k) == LOOP[k]) k++;
            if (k == 7 && (u16(rom + i - 2) & 0xFF00) == 0x4D00) loop = i - 2, loops++;
        } else if ((w & 0xFFC0) == 0x1040 || (w & 0xFFC0) == 0x0840) {
            bool write = false;
            const uint32_t addr = masked_index(rom, n, i, &write);
            if (!addr) continue;
            if (masked && masked != addr) several = true;
            masked = addr;
            if (write) written = true;
            else read = true;
        }
    }
    const uint32_t array = loops == 1 ? literal(rom, n, loop) : 0;
    if (EWRAM_AT(array)) return exp_read_by_getexp(rom, n, array) ? array : 0;
    return !several && read && written ? masked : 0;
}

uint32_t pd_qol_exp_array(const uint8_t* rom, size_t size, uint32_t* getexp) {
    if (pk_rom_on_demand() || size < 0x1000) return 0; // these read the whole ROM: not a piece at a time off a card
    const size_t n = size & ~(size_t)3;
    if (*getexp >= ROM_BASE && *getexp - ROM_BASE + 0x300 <= size && getexp_runs(rom, n, *getexp - ROM_BASE)) {
        const size_t c = *getexp - ROM_BASE;
        if (!known_sig_at(rom, size, c, SIG_GETEXP)) return 0;
        const uint8_t* t = rom + c + OWN_TEST;
        // Its test made to pass for everyone (`movs r2, #1; cmp r2, #0`: Odyssey, Let's Go): the whole party is paid anyway.
        if (u16(t) == 0x2201 && u16(t + 2) == 0x2A00) return PD_EXP_BY_GAME;
        // Or sent to a routine of the hack's (Elysium, Crystal Advance Redux): the bits still decide with its switch off.
        if (u16(t - 8) == 0x4A00 && u16(t - 6) == 0x4710 && u16(t) == 0xBC04 && u16(t + 2) == 0x2A00) {
            const uint32_t sent = literal(rom, size, c + 0x20);
            return EWRAM_AT(sent) ? sent : 0;
        }
        return 0;
    }
    *getexp = 0; // none, or one the game doesn't run
    const uint32_t sent = exp_newer(rom, n);
    return sent ? sent : exp_by_writer(rom, n);
}

bool pd_qol_exp_from(const uint8_t* rom, size_t size, uint32_t getexp, uint32_t array, struct pd_qol_exp* out) {
    if (!array) return pd_qol_exp_at(rom, size, getexp, out);
    memset(out, 0, sizeof *out);
    out->getexp = getexp >= ROM_BASE ? getexp - ROM_BASE : 0; // kept with nothing to share too: LEVEL CAP's checks are in it
    if (!EWRAM_AT(array)) return false;
    out->sent = array;
    out->gameDivides = true;
    return true;
}

bool pd_qol_exp_mark(const struct pd_qol_exp* f, const uint8_t now[2], uint8_t mask) {
    if (!mask || (now[0] == mask && now[1] == mask)) return false;
    // Found by its shape alone: the bytes must read as the game's own bits (somebody sent in, no bit past the sixth slot).
    const unsigned bits = now[0] | now[1];
    return !f->gameDivides || (bits && !(bits & 0xC0));
}

bool pd_qol_exp_find(const uint8_t* rom, size_t size, struct pd_qol_exp* out, bool* byGame) {
    struct pd_qol_search t;
    search_all(&t, rom, size);
    uint32_t getexp = pd_qol_getexp_site(&t);
    const uint32_t array = pd_qol_exp_array(rom, size, &getexp);
    *byGame = array == PD_EXP_BY_GAME;
    return pd_qol_exp_from(rom, size, getexp, array, out);
}

bool pd_qol_exp_at(const uint8_t* rom, size_t size, uint32_t getexp, struct pd_qol_exp* out) {
    memset(out, 0, sizeof *out);
    if (getexp < ROM_BASE || getexp - ROM_BASE + 0x900 > size) return false;
    const long c = (long)(getexp - ROM_BASE);
    pk_rom_touch(rom + c, 0x900); // LEVEL CAP's checks are within it too
    const bool rs = !known_sig_at(rom, size, (size_t)c, SIG_GETEXP);
    if (rs && !known_sig_at(rom, size, (size_t)c, SIG_GETEXP_RS)) return false;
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
    if (!getexp) return false;
    size_t end = (size_t)getexp + 0x900;
    if (end > size - 10) end = size - 10;
    if (end > getexp) pk_rom_touch(rom + getexp, end - getexp + 10);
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

// --- LEVEL CAP by the game's own challenge option (LevelCap.kt's findChallengeCap: Heart and Soul) ---

static bool cap_returns_max(const uint8_t* rom, size_t n, long f) {
    if (f < 0) return false;
    for (size_t o = (size_t)f; o < (size_t)f + 0x20 && o + 2 <= n; o += 2)
        if (u16(rom + o) == 0x2064) return true; // movs r0, #MAX_LEVEL
    return false;
}

static long cap_call(const uint8_t* rom, size_t n, size_t at) {
    if ((u16(rom + at) & 0xF800) != 0xF000 || (u16(rom + at + 2) & 0xF800) != 0xF800) return -1;
    return bl_target(rom, n, at);
}

// GetCurrentLevelCap's call at [i], between GetMonData(EXP) and GetMonData(LEVEL) with its `cmp r0, rN; bcc`.
static bool cap_asked(const uint8_t* rom, size_t n, size_t i) {
    long get = -1;
    for (size_t k = 4; k <= 12 && get < 0; k += 2) {
        const long g = cap_call(rom, n, i - k);
        for (size_t m = 2; g >= 0 && m <= 6; m += 2)
            if ((u16(rom + i - k - m) & 0xFF00) == 0x2100) get = g; // movs r1, #MON_DATA_EXP
    }
    for (size_t k = 4; get >= 0 && k < 0x20; k += 2) {
        if (cap_call(rom, n, i + k) != get) continue;
        for (size_t m = 4; m <= 10; m += 2)
            for (size_t b = 2; (u16(rom + i + k + m) & 0xFFC7) == 0x4280 && b <= 6; b += 2)
                if ((u16(rom + i + k + m + b) & 0xFF00) == 0xD300) return true;
    }
    return false;
}

void pd_qol_challenge_cap(const uint8_t* rom, size_t size, uint32_t sites[2]) {
    sites[0] = sites[1] = 0;
    const size_t n = size & ~(size_t)3;
    if (n < 0x100000 || pk_rom_on_demand()) return; // the whole ROM: not a piece at a time off a card
    for (size_t i = 0x10; i + 0x40 < n; i += 2) {
        if ((rom[i + 1] & 0xF8) != 0xF0 || !cap_returns_max(rom, n, cap_call(rom, n, i)) || !cap_asked(rom, n, i)) continue;
        // A `b` into the block whose `tst` + `beq` just before skips it: the option's test.
        for (size_t b = i > 0x814 ? i - 0x800 : 0x16; b < i; b += 2) {
            const unsigned w = u16(rom + b);
            if ((w & 0xF800) != 0xE000) continue;
            const long t = (long)b + 4 + (long)((int)((w & 0x7FF) ^ 0x400) - 0x400) * 2;
            if (t < (long)i - 0x40 || t >= (long)i) continue;
            for (size_t q = b - 0x14; q < b; q += 2) {
                if ((u16(rom + q) & 0xFF00) != 0xD000 || (u16(rom + q - 2) & 0xFFC0) != 0x4200) continue;
                if ((long)q + 4 + (long)(int8_t)rom[q] * 2 != (long)b + 2) continue;
                const uint32_t guard = ROM_BASE + (uint32_t)q, call = ROM_BASE + (uint32_t)i;
                if (sites[0] && (sites[0] != guard || sites[1] != call)) { // more than one: none
                    sites[0] = sites[1] = 0;
                    return;
                }
                sites[0] = guard;
                sites[1] = call;
            }
        }
    }
}

bool pd_qol_challenge_cap_at(const uint8_t* rom, size_t size, const uint32_t sites[2], struct pd_qol_level_cap* out) {
    memset(out, 0, sizeof *out);
    for (int i = 0; i < 2; i++) {
        if (sites[i] < ROM_BASE || (sites[i] & 1) || sites[i] - ROM_BASE + 4 > size) return false;
        pk_rom_touch(rom + (sites[i] - ROM_BASE), 4);
        out->sites[i] = sites[i];
        memcpy(out->expect[i], rom + (sites[i] - ROM_BASE), 4);
    }
    out->challenge = (out->expect[0][1] == 0xD0) && (out->expect[1][1] & 0xF8) == 0xF0 && (out->expect[1][3] & 0xF8) == 0xF8;
    return out->challenge;
}

void pd_qol_level_cap_bytes(const struct pd_qol_level_cap* f, int i, int level, uint8_t out[4]) {
    memcpy(out, f->expect[i], 4);
    if (f->challenge) { // the option's `beq` gone, its cap asked for answered with ours (`movs r0, #level; nop`)
        const int at = i ? 2 : 0;
        if (i) out[0] = (uint8_t)level, out[1] = 0x20;
        out[at] = 0xC0;
        out[at + 1] = 0x46;
        return;
    }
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
    pk_rom_touch(rom + c - 0x3C, 0x3C + 0x100);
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
    // PlayerHandleChooseItem: the one pool word OpenBagAndChooseItem | 1; its first call is the fade. Both are in one file of
    // the game's code, so a ROM that is read on demand is looked through round it alone.
    uint32_t want = ROM_BASE + (uint32_t)open + 1;
    long at = -1;
    size_t from = 0, to = size;
    if (pk_rom_on_demand()) {
        from = open > 0x8000 ? ((size_t)open - 0x8000) & ~(size_t)3 : 0;
        to = size - (size_t)open < 0x8000 ? size : (size_t)open + 0x8000;
        pk_rom_touch(rom + from, to - from);
    }
    for (size_t i = from; i + 4 <= to; i += 4) {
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

// --- QUICK HATCH (QuickHatch.kt) ---

#define HATCH_MON_SIZE 100
#define MON_DATA_PERSONALITY 0
#define MON_DATA_SANITY_IS_BAD_EGG 4
#define MON_DATA_FRIENDSHIP 32
#define MON_DATA_IS_EGG 45

static int hatch_counter(const struct pd_game* g, struct pd_hatch* h) {
    const struct pd_config *cfg = g->cfg;
    if (!cfg || !cfg->partyFns || !cfg->playerParty || !cfg->saveBlock1Ptr) return 0;
    const struct pd_party_fns *p = cfg->partyFns;
    if (!p->getMonData || !p->setMonData || !p->scratch || !p->partyCount) return 0;
    h->u32 = false;
    h->eggField = MON_DATA_IS_EGG + p->monFieldShift;
    // English Heart and Soul v2.0.6 by its hash (the app's own config: not the German build or Hasep, whose save blocks
    // weren't checked): its daycare's u32 stepCounter (SaveBlock1 0x3750 + two DaycareMons + offspringPersonality).
    if (g->entry && g->entry->sha1 && !strcmp(g->entry->sha1, "79ee6df0869c1773c8c6a5f764afc1f8d833d8bb") &&
            !strcmp(g->code, "BPEE")) {
        h->u32 = true;
        h->eggField = 54;
        return 0x386C;
    }
    // English Ruby / Sapphire (a 16 MB cart: a bigger one is a hack, which detect leaves without a config).
    if (g->kind == PD_GAME_EMERALD && cfg->staticSaveBlocks && (!strcmp(g->code, "AXVE") || !strcmp(g->code, "AXPE")))
        return 0x30B6;
    // The other languages' carts: known by hash under their No-Intro names (a hack's entry is named after the hack:
    // Legacy and Recharged share Emerald's code but not its save block). They share English's save layout.
    const bool retailCart = g->retail || (g->entry && g->entry->file &&
                                              (!strncmp(g->entry->file, "Pokemon - ", 10) ||
                                               !strncmp(g->entry->file, "Pocket Monsters - ", 18) ||
                                               // Emerald Kaizo: retail Emerald edited in place, its save retail's (the app's too)
                                               !strncmp(g->entry->file, "Pokemon Emerald Kaizo ", 22)));
    if (!retailCart) return 0;
    const bool japanese = g->code[3] == 'J';
    if (g->kind == PD_GAME_EMERALD && cfg->staticSaveBlocks && (!strncmp(g->code, "AXV", 3) || !strncmp(g->code, "AXP", 3)) &&
            !japanese)
        return 0x30B6;
    if (cfg->staticSaveBlocks) return 0;
    if (g->kind == PD_GAME_FIRERED && (!strncmp(g->code, "BPR", 3) || !strncmp(g->code, "BPG", 3)) && !japanese)
        return 0x309A;
    if (g->kind == PD_GAME_EMERALD && !strncmp(g->code, "BPE", 3)) return 0x314C;
    return 0;
}

bool pd_quick_hatch_find(const struct pd_game* g, struct pd_hatch* h) {
    memset(h, 0, sizeof *h);
    h->counter = hatch_counter(g, h);
    return h->counter != 0;
}

const char* pd_quick_hatch(const struct pd_game* g, const struct pd_hatch* h, int slot, uint32_t personality, pd_call_fn call,
                           pd_read_fn read, pd_write_fn write, void* ctx, bool* done) {
    static const char FAILED[] = "Couldn't hatch it", CHANGED[] = "The party changed";
    const struct pd_config* cfg = g->cfg;
    const struct pd_party_fns* p = cfg->partyFns;
    *done = false;
    uint8_t count = 0;
    if (!read(ctx, p->partyCount, &count, 1) || slot < 0 || slot >= count) return CHANGED;
    bool ok = true;
    const uint32_t mon = cfg->playerParty + (uint32_t) (slot * HATCH_MON_SIZE);
    const uint32_t friendship = (uint32_t) (MON_DATA_FRIENDSHIP + p->monFieldShift), egg = (uint32_t) h->eggField;
    if (call(ctx, p->getMonData, mon, MON_DATA_PERSONALITY, 0, &ok) != personality) return CHANGED;
    if (!call(ctx, p->getMonData, mon, egg, 0, &ok) || call(ctx, p->getMonData, mon, MON_DATA_SANITY_IS_BAD_EGG, 0, &ok))
        return ok ? "That isn't an Egg that can hatch" : FAILED;
    // The game hatches the first Egg at 0 cycles in party order: one ahead of this one would hatch in its place.
    for (int i = 0; i < slot && ok; i++) {
        const uint32_t ahead = cfg->playerParty + (uint32_t) (i * HATCH_MON_SIZE);
        if (!call(ctx, p->getMonData, ahead, egg, 0, &ok)) continue;
        if (call(ctx, p->getMonData, ahead, MON_DATA_SANITY_IS_BAD_EGG, 0, &ok)) continue;
        if (!call(ctx, p->getMonData, ahead, friendship, 0, &ok)) return "An Egg higher in the party hatches first";
    }
    // SaveBlock1: behind gSaveBlock1Ptr, or (Ruby / Sapphire) the static block itself.
    uint8_t sb[4];
    if (!ok || (!cfg->staticSaveBlocks && !read(ctx, cfg->saveBlock1Ptr, sb, 4))) return FAILED;
    const uint32_t counter = (cfg->staticSaveBlocks ? cfg->saveBlock1Ptr : u32(sb)) + (uint32_t) h->counter;
    if (counter < 0x02000000u || counter > 0x0203FFFFu) return FAILED;
    // The cycles to 0: SetMonData reads the value through a pointer (a byte for FRIENDSHIP), from the scratch word.
    uint8_t before[2], zero[2] = { 0, 0 };
    if (!read(ctx, p->scratch, before, 2) || !write(ctx, p->scratch, zero, 2)) return FAILED;
    call(ctx, p->setMonData, mon, friendship, p->scratch, &ok);
    write(ctx, p->scratch, before, 2);
    // One below where TryProduceOrHatchEgg hatches: 254 for the u8 counter, 255 for a u32 one that hatches past 255.
    uint8_t next[4] = { h->u32 ? 255 : 254, 0, 0, 0 }, check[4] = { 0 };
    const size_t size = h->u32 ? 4 : 1;
    if (!ok || call(ctx, p->getMonData, mon, friendship, 0, &ok) != 0 || (h->u32 && counter % 4) ||
        counter + size - 1 > 0x0203FFFFu || !write(ctx, counter, next, size) || !read(ctx, counter, check, size) ||
        memcmp(check, next, size))
        return FAILED;
    *done = true;
    return "It hatches on your next step";
}

// --- WILD PIN's games (WildPin.offered) ---

bool pd_wild_pin_game(const struct pd_game* g) {
    const struct pd_config *cfg = g->cfg;
    if (!cfg || cfg->gb || g->code[3] != 'E') return false;
    // The cart itself (a hack under the same header has its own name in KNOWN_ROMS), or a collection's / randomizer's copy.
    if (!g->retail && !(g->entry && g->entry->file && !strncmp(g->entry->file, "Pokemon - ", 10))) return false;
    const int r = g->revision;
    const bool listed = (!strcmp(g->code, "BPRE") && r == 1) || (!strcmp(g->code, "BPGE") && r <= 1) ||
                          !strcmp(g->code, "BPEE") || ((!strcmp(g->code, "AXVE") || !strcmp(g->code, "AXPE")) && (r == 1 || r == 2));
    // The pin's own lookup must find a header there (vanilla's one-set shape).
    return listed && cfg->wildHeaders && !cfg->wildLayout && cfg->wildSets <= 1;
}
