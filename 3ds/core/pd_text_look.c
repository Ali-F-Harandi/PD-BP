// TEXT LOOK: TextLook.kt and TextArt (pd_text_look.h).
#include "pd_text_look.h"

#include <errno.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/stat.h>
#if defined(_WIN32) && !defined(mkdir)
#include <direct.h>
#define mkdir(path, mode) _mkdir(path) // Windows' takes no mode (the Windows cores; pd_win_compat.h's for armGBA)
#endif

#include "pd_game.h"
#include "../../shared/src/commonMain/cpp/pk_rom_touch.h"

enum { BOX, BOX_PAL, FONT, FONT_WIDTHS };
static const char* const PART_FILES[PD_TEXT_PARTS] = { "box.bin", "box_pal.bin", "font.bin", "font_widths.bin" };
static const char* const STYLE_DIRS[PD_TEXT_STYLES] = { "firered", "emerald" };

int pd_text_look_host(const struct pd_game* g) {
    if (!g || !g->rom) return 0;
    if (!strncmp(g->code, "BPR", 3) || !strncmp(g->code, "BPG", 3)) return PD_TEXT_FIRERED;
    if (!strncmp(g->code, "BPE", 3)) return PD_TEXT_EMERALD;
    return 0;
}

// ---- kept art ----

static void part_path(char* out, size_t len, const char* dir, int style, int part) {
    snprintf(out, len, "%s/look/text/%s/%s", dir, STYLE_DIRS[style - 1], PART_FILES[part]);
}

static void make_dirs(const char* dir, int style) {
    char p[1200];
    snprintf(p, sizeof p, "%s/look", dir);
    mkdir(p, 0755);
    snprintf(p, sizeof p, "%s/look/text", dir);
    mkdir(p, 0755);
    snprintf(p, sizeof p, "%s/look/text/%s", dir, STYLE_DIRS[style - 1]);
    mkdir(p, 0755);
}

// [part] of [style] as kept (its fingerprint's size), malloc'd; NULL when it isn't.
static uint8_t* load_part(const char* dir, int style, int part) {
    char p[1200];
    part_path(p, sizeof p, dir, style, part);
    const uint32_t size = pd_text_look_sigs[style - 1][part].size;
    FILE* f = fopen(p, "rb");
    if (!f) return NULL;
    uint8_t* b = malloc(size + 1);
    const size_t n = b ? fread(b, 1, size + 1, f) : 0;
    fclose(f);
    if (n != size) {
        free(b);
        return NULL;
    }
    return b;
}

bool pd_text_look_kept(const char* dir, int style) {
    if (!dir || !*dir || style < 1 || style > PD_TEXT_STYLES) return false;
    uint8_t* a = load_part(dir, style, BOX);
    uint8_t* b = load_part(dir, style, BOX_PAL);
    const bool ok = a && b;
    free(a);
    free(b);
    return ok;
}

int pd_text_look_keep(const uint8_t* rom, size_t size, const char* dir) {
    if (!rom || !dir || !*dir) return 0;
    static const int PAIRS[2][2] = { { BOX, BOX_PAL }, { FONT, FONT_WIDTHS } };
    // What isn't kept yet of either style, all in one pass: a blob's first copy.
    const struct pd_blob_sig* sigs[PD_TEXT_STYLES * PD_TEXT_PARTS];
    long place[PD_TEXT_STYLES * PD_TEXT_PARTS], *at[PD_TEXT_STYLES * PD_TEXT_PARTS];
    int count[PD_TEXT_STYLES * PD_TEXT_PARTS], pair[PD_TEXT_STYLES * 2], n = 0;
    for (int style = 1; style <= PD_TEXT_STYLES; style++)
        for (int k = 0; k < 2; k++) {
            uint8_t* have[2] = { load_part(dir, style, PAIRS[k][0]), load_part(dir, style, PAIRS[k][1]) };
            const bool both = have[0] && have[1];
            free(have[0]);
            free(have[1]);
            if (both) continue;
            pair[n / 2] = (style - 1) * 2 + k;
            for (int j = 0; j < 2; j++, n++) {
                sigs[n] = &pd_text_look_sigs[style - 1][PAIRS[k][j]];
                at[n] = &place[n];
            }
        }
    if (!pd_romart_find_all(rom, size, sigs, n, at, count, 1)) return -1;
    int had = 0;
    for (int i = 0; i < n; i += 2) {
        if (!count[i] || !count[i + 1]) continue;
        const int style = pair[i / 2] / 2 + 1, k = pair[i / 2] % 2;
        make_dirs(dir, style);
        for (int j = 0; j < 2; j++) {
            char p[1200];
            part_path(p, sizeof p, dir, style, PAIRS[k][j]);
            had++;
            FILE* f = fopen(p, "wb");
            if (!f) continue;
            pk_rom_touch(rom + place[i + j], sigs[i + j]->size);
            fwrite(rom + place[i + j], 1, sigs[i + j]->size, f);
            fclose(f);
        }
    }
    return had;
}

// ---- code by fingerprint ----

static uint16_t h16(const uint8_t* p) { return (uint16_t) (p[0] | p[1] << 8); }
static uint32_t w32(const uint8_t* p) { return (uint32_t) p[0] | (uint32_t) p[1] << 8 | (uint32_t) p[2] << 16 | (uint32_t) p[3] << 24; }
static void put32(uint8_t* p, uint32_t v) {
    for (int i = 0; i < 4; i++) p[i] = (uint8_t) (v >> (8 * i));
}

// TextLook.mask: which bytes a build can change - each byte of a BL pair, every 4-aligned word whose top byte says it's
// an address (02 / 03 RAM, 08 / 09 ROM).
static void mask(const uint8_t* code, int n, bool* keep) {
    for (int i = 0; i < n; i++) keep[i] = true;
    for (int i = 0; i + 4 <= n;) {
        if ((h16(code + i) & 0xF800) == 0xF000 && (h16(code + i + 2) & 0xF800) == 0xF800) {
            for (int k = i; k < i + 4; k++) keep[k] = false;
            i += 4;
        } else {
            i += 2;
        }
    }
    for (int w = 0; w < n - 3; w += 4) {
        const int top = code[w + 3];
        if (top == 2 || top == 3 || top == 8 || top == 9)
            for (int k = w; k < w + 4; k++) keep[k] = false;
    }
}

// TextLook.findCode: where [sig]'s code sits in [rom], 4-aligned; how many (at most [cap]).
static int find_code(const uint8_t* rom, size_t size, const struct pd_code_sig* sig, long* out, int cap) {
    int n = 0;
    bool* keep = malloc((size_t) sig->length);
    if (!keep) return 0;
    for (size_t i = 0; i + 8 <= size && n < cap; i++) {
        pk_rom_walk(rom, size, i, 8);
        if (rom[i] != sig->anchorBytes[0] || memcmp(rom + i, sig->anchorBytes, 8)) continue;
        const long start = (long) i - sig->anchor;
        if (start < 0 || start % 4 || (size_t) start + (size_t) sig->length > size) continue;
        pk_rom_touch(rom + start, (size_t) sig->length);
        mask(rom + start, sig->length, keep);
        uint8_t* zeroed = malloc((size_t) sig->length);
        if (!zeroed) break;
        for (int k = 0; k < sig->length; k++) zeroed[k] = keep[k] ? rom[start + k] : 0;
        if (pd_crc32(zeroed, (size_t) sig->length) == sig->crc) out[n++] = start;
        free(zeroed);
    }
    free(keep);
    return n;
}

// The target of the first BL in the code at [at] (a ROM offset), or -1.
static long first_bl(const uint8_t* rom, long at, int len) {
    pk_rom_touch(rom + at, (size_t) len);
    for (long i = at; i + 4 <= at + len; i += 2) {
        const int h = h16(rom + i), h2 = h16(rom + i + 2);
        if ((h & 0xF800) == 0xF000 && (h2 & 0xF800) == 0xF800) {
            long off = (long) ((h & 0x7FF) << 12 | (h2 & 0x7FF) << 1);
            if (off & 0x400000) off -= 0x800000;
            return i + 4 + off;
        }
    }
    return -1;
}

// ---- writes, merged into blocks ----

struct write {
    uint32_t off;
    int len;
    uint8_t* data; // malloc'd
};
struct writes {
    struct write* w;
    int n, cap;
};

static bool add(struct writes* ws, uint32_t off, const uint8_t* data, int len) {
    if (ws->n == ws->cap) {
        const int cap = ws->cap ? ws->cap * 2 : 16;
        struct write* w = realloc(ws->w, sizeof *w * (size_t) cap);
        if (!w) return false;
        ws->w = w;
        ws->cap = cap;
    }
    uint8_t* d = malloc((size_t) len);
    if (!d) return false;
    memcpy(d, data, (size_t) len);
    ws->w[ws->n++] = (struct write) { off, len, d };
    return true;
}

static void free_writes(struct writes* ws) {
    for (int i = 0; i < ws->n; i++) free(ws->w[i].data);
    free(ws->w);
    *ws = (struct writes) { 0 };
}

static int cmp_write(const void* a, const void* b) {
    const struct write* x = a;
    const struct write* y = b;
    return x->off < y->off ? -1 : x->off > y->off;
}

// PlayerLook.merge: overlapping writes as one block, each with the CRC32 of the file's bytes there.
static int merge(const uint8_t* rom, struct writes* ws, struct pd_ride_block* out, int cap) {
    qsort(ws->w, (size_t) ws->n, sizeof *ws->w, cmp_write);
    int n = 0;
    for (int i = 0; i < ws->n && n < cap;) {
        uint32_t s = ws->w[i].off, e = s + (uint32_t) ws->w[i].len;
        int j = i + 1;
        while (j < ws->n && ws->w[j].off <= e) {
            const uint32_t je = ws->w[j].off + (uint32_t) ws->w[j].len;
            if (je > e) e = je;
            j++;
        }
        uint8_t* data = malloc(e - s);
        if (!data) break;
        pk_rom_touch(rom + s, e - s);
        memcpy(data, rom + s, e - s);
        for (int k = i; k < j; k++) memcpy(data + (ws->w[k].off - s), ws->w[k].data, (size_t) ws->w[k].len);
        out[n++] = (struct pd_ride_block) { s, pd_crc32(rom + s, e - s), (int) (e - s), data };
        i = j;
    }
    return n;
}

// TextLook.emeraldDialogue: Emerald's ROM calling the dialogue code for both of its frame routines - two copies in the
// ROM's last 2 KB (the standard one reading tile base 0x200 and palette 15 from two constants after them, the other the
// game's sTileNum / sPaletteNum), every pointer to the game's own routines moved to them. False where the code isn't
// Emerald's or the end isn't empty.
static bool emerald_dialogue(const uint8_t* rom, size_t size, size_t tail, struct writes* ws) {
    long hits[2];
    if (find_code(rom, size, &pd_text_look_code[0], hits, 2) != 1) return false;
    const long std = hits[0];
    if (find_code(rom, size, &pd_text_look_code[1], hits, 2) != 1) return false;
    const long custom = hits[0];
    const long fill = first_bl(rom, std, pd_text_look_code[0].length);
    if (fill <= 0) return false;
    // The custom routine's pool: &sTileNum (u16) then &sPaletteNum (u8), the only EWRAM words in it.
    uint32_t ewram[2];
    int ne = 0;
    const int customLen = pd_text_look_code[1].length;
    pk_rom_touch(rom + custom, (size_t) customLen);
    for (long o = custom; o + 4 <= custom + customLen; o += 4) {
        const uint32_t v = w32(rom + o);
        if (v >> 24 != 2) continue;
        bool dup = false;
        for (int k = 0; k < ne; k++) dup |= ewram[k] == v;
        if (dup) continue;
        if (ne == 2) return false;
        ewram[ne++] = v;
    }
    if (ne != 2) return false;
    if (ewram[0] > ewram[1]) {
        const uint32_t t = ewram[0];
        ewram[0] = ewram[1];
        ewram[1] = t;
    }
    const int len = pd_text_look_dialogue_size;
    const size_t at = (size - 0x800) & ~(size_t) 3;
    const size_t total = (size_t) len * 2 + 4;
    if (at < tail + 0x40000 || at + total > size) return false;
    pk_rom_touch(rom + at, total);
    for (size_t i = at; i < at + total; i++)
        if (rom[i] != 0xFF) return false;
    uint8_t* code = malloc((size_t) len);
    if (!code) return false;
    const size_t consts = at + (size_t) len * 2;
    const uint32_t bases[2][2] = { { 0x08000000u + (uint32_t) consts, 0x08000000u + (uint32_t) consts + 2 }, { ewram[0], ewram[1] } };
    for (int k = 0; k < 2; k++) {
        memcpy(code, pd_text_look_dialogue, (size_t) len);
        put32(code + pd_text_look_code_fn, (0x08000000u + (uint32_t) fill) | 1);
        put32(code + pd_text_look_code_fn + 4, bases[k][0]);
        put32(code + pd_text_look_code_fn + 8, bases[k][1]);
        add(ws, (uint32_t) (at + (size_t) k * (size_t) len), code, len);
    }
    free(code);
    static const uint8_t CONSTS[4] = { 0x00, 0x02, 0x0F, 0x00 };
    add(ws, (uint32_t) consts, CONSTS, 4);
    const uint32_t stdPtr = 0x08000000u + (uint32_t) std + 1, customPtr = 0x08000000u + (uint32_t) custom + 1;
    int moved = 0;
    for (size_t o = 0; o + 4 <= size; o += 4) {
        pk_rom_walk(rom, size, o, 4);
        const uint32_t v = w32(rom + o);
        uint8_t word[4];
        if (v == stdPtr) put32(word, 0x08000000u + (uint32_t) at + 1);
        else if (v == customPtr) put32(word, 0x08000000u + (uint32_t) (at + (size_t) len) + 1);
        else continue;
        add(ws, (uint32_t) o, word, 4);
        moved++;
    }
    return moved > 0;
}

// FireRed's box tiles from Emerald's (-1 keeps FireRed's own), and Emerald's slots taking FireRed's 13 tiles as they are.
static const int8_t FIRERED_FROM_EMERALD[18] = { 1, 3, 4, 5, 6, 7, 9, -1, 9, 10, 7, 9, 9, 10, -1, -1, -1, -1 };
static const int8_t FIRERED_IN_EMERALD[14] = { 0, 1, 2, 3, 4, 5, 6, 8, 9, 10, 11, 12, 13, -1 };

// TextLook.cut: [host]'s box tiles ([own], [len] bytes) with the source's ([src]) cut into them, in place.
static void cut(int host, uint8_t* own, int len, const uint8_t* src, int srcLen) {
    const int8_t* map = host == PD_TEXT_EMERALD ? FIRERED_IN_EMERALD : FIRERED_FROM_EMERALD;
    const int slots = host == PD_TEXT_EMERALD ? 14 : 18;
    for (int slot = 0; slot < slots; slot++)
        if (map[slot] >= 0 && slot * 32 + 32 <= len && map[slot] * 32 + 32 <= srcLen)
            memcpy(own + slot * 32, src + map[slot] * 32, 32);
    if (host == PD_TEXT_EMERALD) {
        // Emerald's window is a column wider and covers the right end's inner column, pale bar and all: the left end's bar
        // (colour 13 in its inner tiles) goes white too, so the box stays even.
        static const int SLOTS[2] = { 6, 10 };
        for (int k = 0; k < 2; k++)
            for (int i = SLOTS[k] * 32; i < SLOTS[k] * 32 + 32 && i < len; i++) {
                int lo = own[i] & 15, hi = own[i] >> 4;
                if (lo == 13) lo = 10;
                if (hi == 13) hi = 10;
                own[i] = (uint8_t) (lo | hi << 4);
            }
    }
}

int pd_text_look_build(const struct pd_game* g, int host, int style, const char* dir, struct pd_ride_block* out, int cap) {
    if (!g || !g->rom || host < 1 || host > PD_TEXT_STYLES || style < 1 || style > PD_TEXT_STYLES || host == style) return 0;
    const uint8_t* rom = g->rom;
    const size_t size = g->romSize;
    uint8_t* art[PD_TEXT_PARTS];
    for (int p = 0; p < PD_TEXT_PARTS; p++) art[p] = load_part(dir, style, p);
    struct writes ws = { 0 };
    const struct pd_blob_sig* hs = pd_text_look_sigs[host - 1];
    long boxAt[8], palAt[8];
    const int nBox = pd_romart_find_every(rom, size, &hs[BOX], boxAt, 8);
    size_t tail = size; // past the last byte that isn't 0xFF
    for (; tail > 0; tail--) {
        if (tail == size || !(tail & (PK_ROM_PIECE - 1))) pk_rom_touch(rom + (tail - 1), 1);
        if (rom[tail - 1] != 0xFF) break;
    }
    // Emerald drawing FireRed's box needs its frame code swapped too: without it, no box (the letters still go).
    struct writes code = { 0 };
    const bool codeOk = host != PD_TEXT_EMERALD || emerald_dialogue(rom, size, tail, &code);
    if (nBox > 0 && art[BOX] && art[BOX_PAL] && codeOk) {
        const int len = (int) hs[BOX].size;
        uint8_t* own = malloc((size_t) len);
        if (own) {
            pk_rom_touch(rom + boxAt[0], (size_t) len);
            memcpy(own, rom + boxAt[0], (size_t) len);
            cut(host, own, len, art[BOX], (int) pd_text_look_sigs[style - 1][BOX].size);
            for (int i = 0; i < nBox; i++) add(&ws, (uint32_t) boxAt[i], own, len);
            free(own);
        }
        for (int i = 0; i < code.n; i++) add(&ws, code.w[i].off, code.w[i].data, code.w[i].len);
        // The box's palette: the copy nearest its tiles (Emerald keeps the same 32 bytes again elsewhere); entries 10-15
        // the source's frame colours.
        const int nPal = pd_romart_find_every(rom, size, &hs[BOX_PAL], palAt, 8);
        long best = -1;
        for (int i = 0; i < nPal; i++)
            if (best < 0 || labs(palAt[i] - boxAt[0]) < labs(best - boxAt[0])) best = palAt[i];
        if (best >= 0) {
            uint8_t pal[32];
            pk_rom_touch(rom + best, 32);
            memcpy(pal, rom + best, 32);
            memcpy(pal + 20, art[BOX_PAL] + 20, 12);
            add(&ws, (uint32_t) best, pal, 32);
        }
    }
    free_writes(&code);
    long fontAt[8], widthsAt[8];
    const int nFont = pd_romart_find_every(rom, size, &hs[FONT], fontAt, 8);
    const int nWidths = pd_romart_find_every(rom, size, &hs[FONT_WIDTHS], widthsAt, 8);
    if (art[FONT] && art[FONT_WIDTHS] && nFont > 0 && nWidths > 0) {
        for (int i = 0; i < nFont; i++) add(&ws, (uint32_t) fontAt[i], art[FONT], (int) pd_text_look_sigs[style - 1][FONT].size);
        for (int i = 0; i < nWidths; i++)
            add(&ws, (uint32_t) widthsAt[i], art[FONT_WIDTHS], (int) pd_text_look_sigs[style - 1][FONT_WIDTHS].size);
    }
    const int n = ws.n ? merge(rom, &ws, out, cap) : 0;
    free_writes(&ws);
    for (int p = 0; p < PD_TEXT_PARTS; p++) free(art[p]);
    return n;
}
