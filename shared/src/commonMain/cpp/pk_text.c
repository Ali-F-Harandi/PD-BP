#include "pk_text.h"

#include <stdlib.h>
#include <string.h>

#define W 240
#define H 160
#define MAX_FONTS 16
#define ROWS 16
#define KEY_ROWS 5
#define KEYS (1 << 2 * KEY_ROWS)
#define MAX_CELLS 8192
#define MAX_DOTS 48         // a row: dots and dashes, which a patterned picture is full of
#define RGB 0x00FFFFFFu
#define NO_SHADOW 0xFFFFFFFFu

typedef struct {
    uint16_t ink[ROWS], shade[ROWS];    // a bit a column, the left one the lowest
    uint8_t w, reach;                   // how far on the next letter stands; the columns with ink or shadow, up to the last
    uint8_t top, bottom;                // the rows with ink or shadow: top .. bottom - 1
    uint8_t ax, ay;                     // the first column with ink, its top pixel
    uint8_t pixels;                     // of ink
} glyph;

typedef struct {
    glyph g[256];
    uint8_t capital, small, feet, space;
} font;

enum { TAKEN_NOT, TAKEN_KEPT, TAKEN_SHADE, TAKEN_INK, TAKEN_PAPER };     // KEPT: ink of a letter left as the game drew it

typedef struct {
    int16_t x, y;
    uint8_t font, code, pixels, dead;
    uint32_t ink, shadow;
} cell;

struct pk_text {
    font fonts[MAX_FONTS];
    int count;
    int from[KEYS + 1];                 // the glyphs (font << 8 | code) that can start like each key, in [ids]
    uint16_t* ids;
    uint8_t letters[256];
    // Every glyph found on the last picture, by its anchor's row ([rows] into [raw]): the rows nothing changed near keep theirs.
    uint32_t last[H * W];
    int lastSkip[4];
    bool seen;
    cell raw[MAX_CELLS], fresh[MAX_CELLS];
    int rows[H + 1];
    cell cells[MAX_CELLS];              // those of this picture, as they're sorted out
    int order[MAX_CELLS];
    uint8_t taken[H][W];                // TAKEN_*: what a pixel is to the letters found
};

static uint32_t rd32(const uint8_t* p) { return p[0] | p[1] << 8 | p[2] << 16 | (uint32_t) p[3] << 24; }

// ---- the fonts -------------------------------------------------------------------------------------------------------------

/** Letters' widths stand at [at]: 1..16, a capital 3..12 wide, an i narrower than a W. */
static bool widths(const uint8_t* rom, size_t size, uint32_t at) {
    if (at < 0x08000000u || at - 0x08000000u + 512 > size || at - 0x08000000u < 0x4000) return false;
    const uint8_t* w = rom + (at - 0x08000000u);
    for (int i = 0; i < 256; i++) if (w[i] > 16) return false;
    for (int i = 0xBB; i < 0xD5; i++) if (w[i] < 3 || w[i] > 12) return false;
    for (int i = 0xD5; i < 0xEF; i++) if (w[i] < 2 || w[i] > 12) return false;
    return w[0xDD] < w[0xD1];
}

/** Glyph [c]'s 2bpp tiles, [each] bytes a glyph (32: one tile wide, 64: two): 1 is ink, 2 the shadow, 3 the paper. */
static bool readGlyph(const uint8_t* at, int each, int c, int w, glyph* g) {
    memset(g, 0, sizeof(*g));
    const uint8_t* p = at + c * each;
    int tiles = each / 32, past = 0;
    for (int y = 0; y < ROWS; y++)
        for (int x = 0; x < tiles * 8; x++) {
            const uint8_t* row = p + (y / 8) * tiles * 16 + (x / 8) * 16 + (y & 7) * 2;
            // Two pixels' bits run from the high end of the little-endian half-word.
            int v = (row[0] | row[1] << 8) >> (14 - 2 * (x & 7)) & 3;
            if (!v || v == 3) continue;
            if (x >= w) { past++; continue; }      // the game doesn't draw it either
            if (v == 2) g->shade[y] |= (uint16_t) (1 << x); else g->ink[y] |= (uint16_t) (1 << x);
        }
    g->w = (uint8_t) w;
    uint16_t all = 0;
    for (int y = 0; y < ROWS; y++) all |= g->ink[y] | g->shade[y];
    while (g->reach < 16 && all >> g->reach) g->reach++;
    g->top = ROWS;
    for (int y = 0; y < ROWS; y++) if (g->ink[y] | g->shade[y]) { if (y < g->top) g->top = (uint8_t) y; g->bottom = (uint8_t) (y + 1); }
    for (int x = 0; x < 16 && !g->pixels; x++)
        for (int y = 0; y < ROWS; y++) if (g->ink[y] >> x & 1) { g->ax = (uint8_t) x; g->ay = (uint8_t) y; g->pixels = 1; break; }
    g->pixels = 0;
    for (int y = 0; y < ROWS; y++) g->pixels = (uint8_t) (g->pixels + __builtin_popcount(g->ink[y]));
    return past <= 4;
}

static bool readFont(const uint8_t* rom, uint32_t widthsAt, int each, font* f) {
    uint32_t o = widthsAt - 0x08000000u;
    if (o < (uint32_t) each * 512) return false;
    const uint8_t* w = rom + o;
    const uint8_t* at = w - each * 512;
    memset(f, 0, sizeof(*f));
    int wrong = 0;
    for (int c = 0; c < 256; c++) {
        bool letter = (c >= 0xA1 && c <= 0xAA) || (c >= 0xBB && c <= 0xEE);
        if (!readGlyph(at, each, c, w[c], &f->g[c]) && letter) wrong++;
        if (letter && !f->g[c].pixels) return false;
    }
    if (wrong > 6) return false;
    const glyph* h = &f->g[0xC2];
    const glyph* x = &f->g[0xEC];
    int ht = ROWS, hb = 0, xt = ROWS, xb = 0;
    for (int y = 0; y < ROWS; y++) {
        if (h->ink[y]) { if (y < ht) ht = y; hb = y + 1; }
        if (x->ink[y]) { if (y < xt) xt = y; xb = y + 1; }
    }
    f->capital = (uint8_t) (hb - ht);
    f->small = (uint8_t) (xb - xt);
    f->feet = (uint8_t) hb;
    f->space = w[0] ? w[0] : 4;
    return f->capital >= 5 && f->capital <= 14 && f->small >= 3 && f->small <= f->capital;
}

static void addFont(pk_text* t, const uint8_t* rom, size_t size, uint32_t at) {
    if (t->count >= MAX_FONTS || !widths(rom, size, at)) return;
    font* f = &t->fonts[t->count];
    if (!readFont(rom, at, 64, f) && !readFont(rom, at, 32, f)) return;
    for (int i = 0; i < t->count; i++) if (!memcmp(&t->fonts[i], f, sizeof(*f))) return;
    t->count++;
}

/** Could glyph [g] start like [key]: its first column of ink and the next, [KEY_ROWS] down from that column's top pixel? Under
 * a short glyph and beside a narrow one may be anything, the ink's own colour too. */
static bool startsLike(const glyph* g, unsigned key) {
    int rows = g->bottom - g->ay < KEY_ROWS ? g->bottom - g->ay : KEY_ROWS;
    for (int i = 0; i < rows; i++) {
        if ((g->ink[g->ay + i] >> g->ax & 1) != (key >> i & 1)) return false;
        if (g->ax + 1 < g->w && (g->ink[g->ay + i] >> (g->ax + 1) & 1) != (key >> (KEY_ROWS + i) & 1)) return false;
    }
    return true;
}

pk_text* pk_text_open(const uint8_t* rom, size_t size) {
    pk_text* t = calloc(1, sizeof(*t));
    if (!t) return NULL;
    // sGlyphWidthFuncs: {font id, function} from 0 up. Its functions load their font's widths, which stand behind its glyphs.
    for (size_t o = 0; o + 56 <= size && t->count < MAX_FONTS; o += 4) {
        if (rd32(rom + o)) continue;
        int n = 0;
        while (n < 12 && o + (size_t) n * 8 + 8 <= size && rd32(rom + o + n * 8) == (uint32_t) n) {
            uint32_t fn = rd32(rom + o + n * 8 + 4);
            if (!(fn & 1) || fn < 0x08000000u || fn - 0x08000000u + 0x80 > size) break;
            n++;
        }
        if (n < 7) continue;
        for (int i = 0; i < n; i++) {
            size_t f = (rd32(rom + o + i * 8 + 4) & ~1u) - 0x08000000u;
            for (int k = 0; k < 0x60; k += 2) {
                unsigned op = rom[f + k] | rom[f + k + 1] << 8;
                if (op >> 11 != 9) continue;
                size_t a = ((f + k + 4) & ~(size_t) 3) + (op & 255) * 4;
                if (a + 4 <= size) addFont(t, rom, size, rd32(rom + a));
            }
        }
    }
    if (!t->count) { free(t); return NULL; }
    for (int pass = 0; pass < 2; pass++) {
        int n = 0;
        for (int k = 0; k < KEYS; k++) {
            t->from[k] = n;
            for (int f = 0; f < t->count; f++)
                for (int c = 1; c < 256; c++) {
                    const glyph* g = &t->fonts[f].g[c];
                    // 0x55..0x59 are pairs of letters in one ("BL"): the letters' own say it better.
                    if (!g->pixels || (c >= 0x55 && c <= 0x59) || !startsLike(g, (unsigned) k)) continue;
                    if (pass) t->ids[n] = (uint16_t) (f << 8 | c);
                    n++;
                }
        }
        t->from[KEYS] = n;
        if (!pass && !(t->ids = malloc(sizeof(uint16_t) * (size_t) (n + 1)))) { free(t); return NULL; }
    }
    return t;
}

void pk_text_close(pk_text* t) { if (t) free(t->ids); free(t); }

int pk_text_fonts(const pk_text* t) { return t ? t->count : 0; }

void pk_text_letters(pk_text* t, const uint8_t* letters) { if (t) memcpy(t->letters, letters, 256); }

// ---- the picture -----------------------------------------------------------------------------------------------------------

#define AT(x, y) (px[(y) * stride + (x)] & RGB)

#define CODE_0 0xA1
#define CODE_O 0xC9
#define CODE_COLON 0xF0

static bool same(const glyph* a, const glyph* b) {
    return a->w == b->w && !memcmp(a->ink, b->ink, sizeof(a->ink)) && !memcmp(a->shade, b->shade, sizeof(a->shade));
}

static bool isDigit(int c) { return c >= 0xA1 && c <= 0xAA; }
static bool isSmall(int c) { return c >= 0xD5 && c <= 0xEE; }
static bool isLetter(int c) { return isDigit(c) || (c >= 0xBB && c <= 0xEE) || (c >= 0x01 && c <= 0x2A) || (c >= 0xF1 && c <= 0xF6); }

/** Ink at ([x], [y]) that could be a letter's: not a line longer than any of theirs. */
static bool strokeAt(const uint32_t* px, int stride, int x, int y, uint32_t ink) {
    if (AT(x, y) != ink) return false;
    int a = x, b = x;
    while (a > 0 && AT(a - 1, y) == ink) a--;
    while (b < W - 1 && AT(b + 1, y) == ink) b++;
    return b - a < 8;
}

/** Two shades of one shadow: some hacks' are see-through, so a line of the panel behind shows in them. */
static bool near(uint32_t a, uint32_t b) {
    for (int c = 0; c < 24; c += 8) if (abs((int) (a >> c & 255) - (int) (b >> c & 255)) > 32) return false;
    return true;
}

/** Is glyph [g] at cell ([x], [y]) in [ink]? Its shadow then, all of about one colour, or false. Only as far as it reaches: some
 * rebuilt games set the next letter a pixel into its cell. */
static bool matches(const uint32_t* px, int stride, const glyph* g, int x, int y, uint32_t ink, uint32_t* shadow) {
    if (x < 0 || x + g->reach > W || y + g->top < 0 || y + g->bottom > H) return false;
    uint32_t s = NO_SHADOW;
    for (int r = g->top; r < g->bottom; r++)
        for (int c = 0; c < g->reach; c++) {
            uint32_t v = AT(x + c, y + r);
            if (g->ink[r] >> c & 1) { if (v != ink) return false; }
            else {
                if (v == ink) return false;
                if (g->shade[r] >> c & 1) { if (s == NO_SHADOW) s = v; else if (v != s && !near(v, s)) return false; }
            }
        }
    // Ink going on over or under its own: a piece of a bigger letter (a long line is a frame it only touches).
    int over = y + g->top - 1, under = y + g->bottom;
    for (int c = 0; c < g->reach; c++) {
        if (over >= 0 && (g->ink[g->top] >> c & 1) && strokeAt(px, stride, x + c, over, ink)) return false;
        if (under < H && (g->ink[g->bottom - 1] >> c & 1) && strokeAt(px, stride, x + c, under, ink)) return false;
    }
    *shadow = s;
    return true;
}

static pk_text* sorting;
static int byLine(const void* a, const void* b) {
    const cell* p = &sorting->cells[*(const int*) a];
    const cell* q = &sorting->cells[*(const int*) b];
    if (p->font != q->font) return p->font - q->font;
    if (p->y != q->y) return p->y - q->y;
    if (p->ink != q->ink) return p->ink < q->ink ? -1 : 1;
    if (p->x != q->x) return p->x - q->x;
    return q->pixels - p->pixels;
}

typedef struct { int from, to, ink, letters; } line;    // of the sorted cells
static int byInk(const void* a, const void* b) {
    const line* p = a;
    const line* q = b;
    return q->ink != p->ink ? q->ink - p->ink : p->from - q->from;
}

/** Ink of the same colour in column [x], rows [y0] .. [y1], that no letter found owns. */
static bool stray(const pk_text* t, const uint32_t* px, int stride, int x, int y0, int y1, uint32_t ink) {
    if (x < 0 || x >= W) return false;
    for (int y = y0 < 0 ? 0 : y0; y < y1 && y < H; y++) if (!t->taken[y][x] && strokeAt(px, stride, x, y, ink)) return true;
    return false;
}

/** A word that's part of a little picture: a type's badge (32 wide) or a small label, its word some of these letters and some drawn closer. All
 * of them stay pictures, or half of a list's would change. [x0] .. [x1], [y0] .. [y1]: the word's ink. */
static bool onBadge(const uint32_t* px, int stride, int x0, int x1, int y0, int y1, uint32_t ink, uint32_t shade) {
    int x = x0 - 1, y = (y0 + y1) / 2;
    if (x < 1 || x1 >= W) return false;
    uint32_t paper = AT(x, y);
    if (paper == ink || (paper == shade && AT(x - 1, y) != paper)) return false;      // the letter before, or its shadow
#define ON_BADGE(x, y) (AT(x, y) == paper || AT(x, y) == ink || AT(x, y) == shade)
    int a = x, b = x1;
    while (a > 0 && x - a < 90 && ON_BADGE(a - 1, y)) a--;
    while (b < W && b - x1 < 90 && ON_BADGE(b, y)) b++;
    if (b - a > 90 || b - a < 16 || a == 0 || b == W) return false;
    // Another colour at its ends, or it's a gap between words.
    for (int v = y0; v < y1; v++) if (AT(a - 1, v) == paper || AT(b, v) == paper) return false;
    // A label's pill, hardly taller than its letters (FireRed's summary): none of it two rows over them or under.
    bool pill = y0 >= 2 && y1 + 1 < H;
    for (int u = a; u < b && pill; u++) if (AT(u, y0 - 2) == paper || AT(u, y1 + 1) == paper) pill = false;
    if (pill) return true;
    if (b - a < 24 || b - a > 33) return false;
    int m = (a + b) / 2, top = y, bottom = y;
    while (top > 0 && y - top < 12 && ON_BADGE(m, top - 1)) top--;
    while (bottom < H - 1 && bottom - y < 12 && ON_BADGE(m, bottom + 1)) bottom++;
    if (bottom - top + 1 > 16 || top == 0 || bottom == H - 1) return false;
    for (int u = a + 3; u < b - 3; u++) if (AT(u, top - 1) == paper || AT(u, bottom + 1) == paper) return false;
    // Its ends all the way up and down, or it's a name in a box that a sign stands beside.
    for (int v = top; v <= bottom; v++) if (AT(a - 1, v) == paper || AT(b, v) == paper) return false;
    return true;
}

/** Every glyph on the picture, into [cells]: anything that looks like one, the same pixels as several of them too. */
static int findCells(pk_text* t, const uint32_t* px, int stride, const int* skip) {
    static const int none[4] = { 0, 0, 0, 0 };
    const int* s = skip ? skip : none;
    bool again[H], changed[H];
    bool all = !t->seen || memcmp(s, t->lastSkip, sizeof(t->lastSkip));
    for (int y = 0; y < H; y++) {
        changed[y] = all || memcmp(t->last + y * W, px + y * stride, W * sizeof(uint32_t));
        if (changed[y]) memcpy(t->last + y * W, px + y * stride, W * sizeof(uint32_t));
        again[y] = false;
    }
    memcpy(t->lastSkip, s, sizeof(t->lastSkip));
    t->seen = true;
    // A glyph reaches a row past its own on either side of its anchor.
    for (int y = 0; y < H; y++)
        if (changed[y]) for (int v = y - ROWS < 0 ? 0 : y - ROWS; v <= y + ROWS && v < H; v++) again[v] = true;
    int n = 0;
    for (int y = 0; y < H; y++) {
        int first = n, dots = 0;
        if (!again[y]) {
            for (int i = t->rows[y]; i < t->rows[y + 1] && n < MAX_CELLS; i++) t->fresh[n++] = t->raw[i];
            t->rows[y] = first;
            continue;
        }
        for (int x = 0, plain = 0; x < W; x++) {
            uint32_t ink = AT(x, y);
            // ...and no plain area, wider than any letters that touch.
            if (x == 0 || AT(x - 1, y) != ink) { plain = x; while (plain < W && AT(plain, y) == ink) plain++; plain -= x; }
            if (plain > 24) continue;
            // A glyph's anchor is the top of its first column: nothing of the ink above it.
            if (y > 0 && AT(x, y - 1) == ink) continue;
            if (skip && x >= skip[0] && x < skip[0] + skip[2] && y >= skip[1] && y < skip[1] + skip[3]) continue;
            unsigned key = 0;
            for (int i = 0; i < KEY_ROWS && y + i < H; i++) {
                if (AT(x, y + i) == ink) key |= 1u << i;
                if (x + 1 < W && AT(x + 1, y + i) == ink) key |= 1u << (KEY_ROWS + i);
            }
            for (int i = t->from[key]; i < t->from[key + 1]; i++) {
                const glyph* g = &t->fonts[t->ids[i] >> 8].g[t->ids[i] & 255];
                uint32_t shade;
                if (!matches(px, stride, g, x - g->ax, y - g->ay, ink, &shade)) continue;
                bool dot = !isLetter(t->ids[i] & 255);
                if (n >= MAX_CELLS || (dot && dots >= MAX_DOTS)) continue;
                dots += dot;
                cell* c = &t->fresh[n++];
                c->x = (int16_t) (x - g->ax); c->y = (int16_t) (y - g->ay);
                c->font = (uint8_t) (t->ids[i] >> 8); c->code = (uint8_t) t->ids[i];
                c->pixels = g->pixels; c->dead = 0;
                c->ink = ink; c->shadow = shade;
            }
        }
        t->rows[y] = first;
    }
    t->rows[H] = n;
    memcpy(t->raw, t->fresh, sizeof(cell) * (size_t) n);
    memcpy(t->cells, t->fresh, sizeof(cell) * (size_t) n);
    return n;
}

typedef struct { int from, count, x, right; bool ok; } word;       // its cells in a line's list

/** O and 0 look the same in some of these fonts: whichever the word is made of. */
static void zeros(pk_text* t, const int* list, int m, const font* f) {
    if (!same(&f->g[CODE_0], &f->g[CODE_O])) return;
    int digits = 0, letters = 0;
    for (int k = 0; k < m; k++) {
        int code = t->cells[list[k]].code;
        if (code == CODE_0 || code == CODE_O) continue;
        if (isDigit(code)) digits++; else if (isLetter(code)) letters++;
    }
    for (int k = 0; k < m; k++) {
        cell* c = &t->cells[list[k]];
        if (c->code == CODE_0 || c->code == CODE_O) c->code = letters > digits ? CODE_O : CODE_0;
    }
}

/** Line [l]'s words into [out] from [runs] on, side by side ones as one stretch; the new count. A word with ink of its own colour
 * against it that isn't a letter found (half covered, a letter of another make, a badge) stays the game's, whole. */
static int writeLine(pk_text* t, const uint32_t* px, int stride, const line* l, pk_text_run* out, int runs, int max) {
    int list[W], n = 0, nw = 0, wrong = 0;
    word words[W];
    for (int a = l->from; a < l->to && n < W; a++) {
        const cell* c = &t->cells[t->order[a]];
        if (!c->dead) list[n++] = t->order[a];
    }
    const font* f = &t->fonts[t->cells[list[0]].font];
    const int cellY = t->cells[list[0]].y, y0 = cellY + f->feet - f->capital, y1 = cellY + f->feet;
    const uint32_t ink = t->cells[list[0]].ink;
    for (int i = 0; i < n; ) {
        const cell* c = &t->cells[list[i]];
        if (!t->letters[c->code]) { i++; continue; }
        // Cells next to each other: the odd printer leaves a pixel or two between its letters.
        word w = { i, 0, c->x, c->x, true };
        while (i < n && w.count < PK_TEXT_CHARS) {
            c = &t->cells[list[i]];
            if (!t->letters[c->code] || c->x - w.right > 2) break;
            w.right = c->x + f->g[c->code].w;
            w.count++;
            i++;
        }
        // A small letter stands a little apart from its neighbour, and so may the rest of a word drawn by hand.
        int first = t->cells[list[w.from]].code, last = t->cells[list[i - 1]].code;
        int before = isSmall(first) || (w.count < 2 && !isDigit(first)) ? 2 : 1;
        int after = isSmall(last) || (w.count < 2 && !isDigit(last)) ? 2 : 1;
        for (int d = 1; d <= before; d++) if (stray(t, px, stride, w.x - d, y0, y1, ink)) w.ok = false;
        for (int d = 0; d < after; d++) if (stray(t, px, stride, w.right + d, y0, y1, ink)) w.ok = false;
        if (!w.ok) wrong++;
        else if (onBadge(px, stride, w.x, w.right, y0, y1, ink, t->cells[list[w.from]].shadow)) w.ok = false;
        words[nw++] = w;
    }
    // Half of a sentence in one hand and half in another reads worse than none of it.
    if (nw > 2 && wrong * 2 >= nw) return runs;
    pk_text_run run;
    run.count = 0;
    int end = 0;        // the last word's place in the list: a picture between two ends a stretch
    for (int i = 0; i < nw; i++) {
        const word* w = &words[i];
        int spaces = 0;
        if (run.count) {
            spaces = (w->x - (run.x + run.w) + f->space / 2) / f->space;
            if (spaces < 1) spaces = 1;
            if (!w->ok || w->from != end || run.count + spaces + w->count > PK_TEXT_CHARS) {
                if (runs < max) out[runs++] = run;
                run.count = 0;
                spaces = 0;
            }
        }
        end = w->from + w->count;
        if (!w->ok) continue;
        zeros(t, list + w->from, w->count, f);
        if (!run.count) {
            memset(&run, 0, sizeof(run));
            run.x = (int16_t) w->x; run.y = (int16_t) cellY;
            run.capital = f->capital; run.small = f->small; run.feet = f->feet;
            run.ink = ink;
            run.shadow = NO_SHADOW;
        }
        while (spaces-- > 0) run.text[run.count++] = 0;
        for (int k = 0; k < w->count; k++) {
            const cell* c = &t->cells[list[w->from + k]];
            const glyph* g = &f->g[c->code];
            run.text[run.count++] = c->code;
            if (c->shadow != NO_SHADOW && run.shadow == NO_SHADOW) run.shadow = c->shadow;
            for (int r = g->top; r < g->bottom; r++)
                for (int x = 0; x < g->reach; x++) {
                    uint8_t* at = &t->taken[c->y + r][c->x + x];
                    if (g->ink[r] >> x & 1) *at = TAKEN_INK;
                    else if (g->shade[r] >> x & 1) *at = TAKEN_SHADE;
                    else if (*at == TAKEN_NOT) *at = TAKEN_PAPER;
                }
        }
        run.w = (int16_t) (w->right - run.x);
        // As far as a sign that stays the game's ("♀"), or a word that does.
        run.right = (int16_t) (end < n ? t->cells[list[end]].x : W);
    }
    if (run.count && runs < max) out[runs++] = run;
    return runs;
}

/** From its letters' cells to their ink: where the first one starts and the last one ends. */
static void toInk(const pk_text* t, const line* l, pk_text_run* run) {
    for (int a = l->from; a < l->to; a++) {
        const cell* c = &t->cells[t->order[a]];
        if (c->dead) continue;
        const glyph* g = &t->fonts[c->font].g[c->code];
        if (c->x + g->w != run->x + run->w) continue;
        bool shade = false;
        for (int r = g->top; r < g->bottom; r++) if (g->shade[r] >> (g->reach - 1) & 1) shade = true;
        run->w = (int16_t) (c->x + g->reach - shade - run->x);
        break;
    }
    for (int a = l->from; a < l->to; a++) {
        const cell* c = &t->cells[t->order[a]];
        if (c->dead || c->x != run->x) continue;
        int in = t->fonts[c->font].g[c->code].ax;
        run->x = (int16_t) (run->x + in);
        run->w = (int16_t) (run->w - in);
        break;
    }
}

int pk_text_scan(pk_text* t, const uint32_t* px, int stride, const int* skip, pk_text_run* out, int max) {
    memset(t->taken, 0, sizeof(t->taken));
    int n = findCells(t, px, stride, skip);
    if (!n) return 0;
    // Lines: the cells of one font, height and colour. Where two overlap the one with more ink is the letter ("l" in "d").
    for (int i = 0; i < n; i++) t->order[i] = i;
    sorting = t;
    qsort(t->order, (size_t) n, sizeof(int), byLine);
    static line lines[MAX_CELLS];
    int nl = 0;
    for (int i = 0; i < n; ) {
        const cell* f = &t->cells[t->order[i]];
        int j = i;
        while (j < n) {
            const cell* c = &t->cells[t->order[j]];
            if (c->font != f->font || c->y != f->y || c->ink != f->ink) break;
            j++;
        }
        for (bool again = true; again; ) {
            again = false;
            for (int a = i; a < j; a++) {
                cell* p = &t->cells[t->order[a]];
                if (p->dead) continue;
                int pr = p->x + t->fonts[p->font].g[p->code].reach;
                for (int b = a + 1; b < j; b++) {
                    cell* q = &t->cells[t->order[b]];
                    if (q->x >= pr) break;
                    if (q->dead) continue;
                    // The same shape twice (a bar and an l): the one that can be written.
                    bool better = q->pixels > p->pixels || (q->pixels == p->pixels && t->letters[q->code] && !t->letters[p->code]);
                    if (better) { p->dead = 1; again = true; break; }
                    q->dead = 1;
                    again = true;
                }
            }
        }
        // Into stretches: letters side by side, or a space apart. Further is another column.
        const font* fo = &t->fonts[f->font];
        line l = { -1, -1, 0, 0 };
        int right = 0;
        uint32_t shade = 0;
        for (int a = i; a <= j; a++) {
            const cell* c = a < j ? &t->cells[t->order[a]] : NULL;
            if (c && c->dead) continue;
            if (l.from >= 0 && (!c || c->x - right > fo->space + 3 || (c->shadow != NO_SHADOW && shade != NO_SHADOW && !near(c->shadow, shade)))) {
                lines[nl++] = l;
                l.from = -1;
            }
            if (!c) break;
            if (l.from < 0) { l.from = a; l.ink = 0; l.letters = 0; shade = NO_SHADOW; }
            l.to = a + 1;
            l.ink += c->pixels;
            l.letters++;
            if (c->shadow != NO_SHADOW && shade == NO_SHADOW) shade = c->shadow;
            right = c->x + fo->g[c->code].w;
        }
        i = j;
    }
    // Fonts share letters, and bits of a picture can look like one: the stretch with the most ink has its pixels first.
    qsort(lines, (size_t) nl, sizeof(line), byInk);
    int runs = 0;
    static int kept[MAX_CELLS];
    int nk = 0;
    for (int i = 0; i < nl; i++) {
        for (int a = lines[i].from; a < lines[i].to; a++) {
            cell* c = &t->cells[t->order[a]];
            if (c->dead) continue;
            const glyph* g = &t->fonts[c->font].g[c->code];
            for (int r = g->top; r < g->bottom && !c->dead; r++)
                for (int x = 0; x < g->reach; x++) if ((g->ink[r] >> x & 1) && t->taken[c->y + r][c->x + x]) { c->dead = 1; lines[i].letters--; break; }
        }
        // A letter or a number in it, or one sign with a shape and a shadow of its own ("+", "?"): frames are full of dots and dashes.
        bool says = false;
        int ink = 0;
        for (int a = lines[i].from; a < lines[i].to; a++) {
            const cell* c = &t->cells[t->order[a]];
            if (c->dead) continue;
            if (isLetter(c->code) || (c->pixels >= 8 && t->letters[c->code] && c->code != CODE_COLON)) says = true;
            ink += c->pixels;
        }
        // Or a full stop in another colour than its word's.
        if (!says) {
            const cell* c = &t->cells[t->order[lines[i].from]];
            for (int k = 0; k < nk && !says && !c->dead; k++) {
                const line* l = &lines[kept[k]];
                const cell* q = &t->cells[t->order[l->to - 1]];
                if (q->font == c->font && q->y == c->y && q->x + t->fonts[q->font].g[q->code].w == c->x) { says = true; ink = 8; }
            }
        }
        if (!says || (lines[i].letters < 2 && ink < 8)) { lines[i].from = -1; continue; }
        for (int a = lines[i].from; a < lines[i].to; a++) {
            const cell* c = &t->cells[t->order[a]];
            if (c->dead) continue;
            const glyph* g = &t->fonts[c->font].g[c->code];
            for (int r = g->top; r < g->bottom; r++)
                for (int x = 0; x < g->reach; x++) if (g->ink[r] >> x & 1) t->taken[c->y + r][c->x + x] = TAKEN_KEPT;
        }
        kept[nk++] = i;
    }
    for (int i = 0; i < nk; i++) {
        int from = runs;
        runs = writeLine(t, px, stride, &lines[kept[i]], out, runs, max);
        for (int k = from; k < runs; k++) toInk(t, &lines[kept[i]], &out[k]);
    }
    for (int i = 0; i < runs; i++) {
        pk_text_run* r = &out[i];
        // The paper: what stands left of the first letter's ink, on its middle row.
        int y = r->y + r->feet - r->capital / 2, x = r->x - 1;
        r->paper = AT(x < 0 ? 0 : x, y >= H ? H - 1 : y);
        if (r->shadow == NO_SHADOW) r->shadow = r->paper;
        int edge = r->right;
        // A sign in another colour that stays the game's ("♀"), or a word that does.
        for (int c = r->x + r->w; c < r->x + r->w + 6 && c < edge; c++)
            for (int v = r->y + r->feet - r->capital; v < r->y + r->feet && v < H; v++) if (v >= 0 && t->taken[v][c] == TAKEN_KEPT) edge = c - 1;
        for (int k = 0; k < runs; k++)
            if (k != i && out[k].x >= r->x + r->w && out[k].x < edge && out[k].y < r->y + r->feet && out[k].y + out[k].feet > r->y + r->feet - r->capital)
                edge = out[k].x - 2;
        r->right = (int16_t) (edge < r->x + r->w ? r->x + r->w : edge);
    }
    return runs;
}

/** The pixel nearest ([x], [y]) with what's behind the letters there, as y * W + x; -1 none. On its own row inside their cells
 * first, where nothing else stands; a row of shadow from end to end takes the row above's, or the one under. */
static int paperAt(const pk_text* t, int x, int y) {
    static const int8_t rows[] = { 0, -1, 1, -2, 2 };
    for (int k = 0; k < 5; k++) {
        int v = y + rows[k];
        if (v < 0 || v >= H) continue;
        for (int d = k ? 0 : 1; d < 12; d++) {
            if (x - d >= 0 && t->taken[v][x - d] == TAKEN_PAPER) return v * W + x - d;
            if (x + d < W && t->taken[v][x + d] == TAKEN_PAPER) return v * W + x + d;
        }
    }
    // A mark above its word's small letters: no cell but its own there.
    for (int d = 1; d < 12; d++) {
        if (x - d >= 0 && t->taken[y][x - d] == TAKEN_NOT) return y * W + x - d;
        if (x + d < W && t->taken[y][x + d] == TAKEN_NOT) return y * W + x + d;
    }
    return -1;
}

void pk_text_erase(const pk_text* t, const uint32_t* frame, int fs, uint32_t* out, int stride, int w, int h, int dx, int dy) {
    for (int y = 0; y < H; y++) {
        if (y + dy < 0 || y + dy >= h) continue;
        for (int x = 0; x < W; x++) {
            if ((t->taken[y][x] != TAKEN_INK && t->taken[y][x] != TAKEN_SHADE) || x + dx < 0 || x + dx >= w) continue;
            int from = paperAt(t, x, y);
            if (from < 0) continue;
            // From the same picture where it has that pixel: EXPAND may have dimmed it.
            int fx = from % W + dx, fy = from / W + dy;
            out[(y + dy) * stride + x + dx] = fx >= 0 && fx < w && fy >= 0 && fy < h ? out[fy * stride + fx] : frame[from / W * fs + from % W];
        }
    }
}
