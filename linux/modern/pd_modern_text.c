/* modern.h: the smooth fonts (Nunito, Atkinson Hyperlegible: OFL, the app's own files, built in by modern.cmake), drawn by
 * stb_truetype at the canvas's own resolution, and Noto Sans CJK's letters for what those lack (linux/modern/fonts, by
 * gen_cjk_fonts.py). Only these fonts: stb_truetype isn't made for files from outside. */
#include "modern.h"

#include <math.h>
#include <stdlib.h>
#include <string.h>

#include "pd_font.h"
#include "pd_tr.h"

#if defined(__GNUC__)
#pragma GCC diagnostic push
#pragma GCC diagnostic ignored "-Wunused-function"
#pragma GCC diagnostic ignored "-Wsign-compare"
#pragma GCC diagnostic ignored "-Wunused-parameter"
#endif
#define STBTT_STATIC
#define STB_TRUETYPE_IMPLEMENTATION
#include "stb_truetype.h"
#if defined(__GNUC__)
#pragma GCC diagnostic pop
#endif

enum { MEDIUM, SEMIBOLD, EXTRABOLD, ATKINSON, ATKINSON_BOLD, LATIN_FACES, CJK_JP = LATIN_FACES, CJK_KR, CJK_SC, FACES };
extern const unsigned char pd_face_medium[], pd_face_semibold[], pd_face_extrabold[], pd_face_atkinson[], pd_face_atkinson_bold[],
  pd_face_cjk_jp[], pd_face_cjk_kr[], pd_face_cjk_sc[];
/* How much of an em the CJK letters' strokes gain beside each Latin face: the one weight built in is Regular. */
static const float THICKER[LATIN_FACES] = {0.012f, 0.022f, 0.045f, 0, 0.035f};

/* Pixel Operator's capitals are 9 units tall, from row 4 to the baseline at 13; the app sets a smooth font at 0.9 of that. */
#define CAP_UNITS 8.1f
#define CAP_MIDDLE 8.5f

struct face {
  stbtt_fontinfo info;
  bool ok;
  float cap;             /* the capitals' height of an em */
  float perEm;           /* stbtt's scale for an em of one pixel */
  int16_t advance[0x250]; /* font units, -1 = not in the font; -2 = not asked yet */
};
static struct face faces[FACES];
static int current = SEMIBOLD;

static struct face *face_of(int i) {
  static bool made;
  if (!made) {
    static const unsigned char *const DATA[FACES] = {pd_face_medium, pd_face_semibold, pd_face_extrabold, pd_face_atkinson, pd_face_atkinson_bold,
                                                      pd_face_cjk_jp, pd_face_cjk_kr, pd_face_cjk_sc};
    for (int k = 0; k < FACES; k++) {
      struct face *f = &faces[k];
      f->ok = stbtt_InitFont(&f->info, DATA[k], 0);
      f->perEm = f->ok ? stbtt_ScaleForMappingEmToPixels(&f->info, 1) : 0;
      int x0, y0, x1, y1 = 0;
      if (f->ok)
        stbtt_GetCodepointBox(&f->info, 'H', &x0, &y0, &x1, &y1);
      f->cap = y1 * f->perEm;
      for (size_t n = 0; n < sizeof f->advance / sizeof *f->advance; n++)
        f->advance[n] = -2;
    }
    made = true;
  }
  return &faces[i];
}
static int advance_of(struct face *f, uint32_t cp) {
  const bool kept = cp < sizeof f->advance / sizeof *f->advance;
  if (kept && f->advance[cp] != -2)
    return f->advance[cp];
  int adv = -1, lsb;
  const int g = stbtt_FindGlyphIndex(&f->info, (int)cp);
  if (g)
    stbtt_GetGlyphHMetrics(&f->info, g, &adv, &lsb);
  if (kept)
    f->advance[cp] = (int16_t)adv;
  return adv;
}

/* The face that draws [cp] in [faceAt]'s text, its advance in [adv]: the face itself, else the first CJK one that has it,
 * the language on screen's own first (a kanji and a hanzi are one codepoint drawn two ways). -1: none has it. */
static int face_for(int faceAt, uint32_t cp, int *adv) {
  struct face *own = face_of(faceAt);
  *adv = own->ok ? advance_of(own, cp) : -1;
  if (*adv >= 0)
    return faceAt;
  static struct { uint32_t cp; int16_t adv; int8_t face; uint8_t lang; } seen[2048]; /* face + 1: 0 = not asked yet */
  const int lang = pd_tr_language();
  const size_t at = (cp * 2654435761u >> 16) % (sizeof seen / sizeof *seen);
  if (seen[at].cp != cp || seen[at].lang != lang || !seen[at].face) {
    static const uint8_t ORDER[3][3] = {{CJK_JP, CJK_SC, CJK_KR}, {CJK_KR, CJK_JP, CJK_SC}, {CJK_SC, CJK_JP, CJK_KR}};
    const uint8_t *order = ORDER[lang == PD_LANG_KO ? 1 : lang == PD_LANG_ZH ? 2 : 0];
    seen[at].cp = cp, seen[at].lang = (uint8_t)lang, seen[at].face = -1, seen[at].adv = -1;
    for (int i = 0; i < 3 && seen[at].face < 0; i++) {
      struct face *f = face_of(order[i]);
      const int a = f->ok ? advance_of(f, cp) : -1;
      if (a >= 0)
        seen[at].adv = (int16_t)a, seen[at].face = (int8_t)(order[i] + 1);
    }
  }
  *adv = seen[at].adv;
  return seen[at].face > 0 ? seen[at].face - 1 : -1;
}

static uint32_t next(const char **s) {
  const unsigned char *p = (const unsigned char *)*s;
  uint32_t cp;
  int n = 1;
  if (p[0] < 0x80) cp = p[0];
  else if ((p[0] & 0xE0) == 0xC0 && p[1]) cp = (uint32_t)(p[0] & 0x1F) << 6 | (p[1] & 0x3F), n = 2;
  else if ((p[0] & 0xF0) == 0xE0 && p[1] && p[2]) cp = (uint32_t)(p[0] & 0x0F) << 12 | (uint32_t)(p[1] & 0x3F) << 6 | (p[2] & 0x3F), n = 3;
  else cp = '?';
  *s += n;
  return cp;
}

/* Drawn letters, kept: a letter at a size, a width and a quarter pixel's shift. */
struct letter { uint32_t cp; int size, wide; int16_t x, y, w, h; uint8_t face, phase; /* the face, + 16 * the Latin one beside it */ uint8_t *px; bool used; };
enum { LETTERS = 4096 };
static struct letter letters[LETTERS];
static int letterCount;
static const struct letter *letter_of(int faceAt, uint32_t cp, float em, float squeeze, int phase) {
  const int size = (int)lroundf(em * 64), wide = (int)lroundf(squeeze * 256);
  uint32_t h = (cp * 2654435761u) ^ (uint32_t)size * 40503u ^ (uint32_t)wide * 9176u ^ (uint32_t)(faceAt * 4 + phase) * 1237u;
  if (letterCount > LETTERS * 3 / 4) { /* many sizes seen: from the start again */
    for (int i = 0; i < LETTERS; i++)
      stbtt_FreeBitmap(letters[i].px, NULL);
    memset(letters, 0, sizeof letters);
    letterCount = 0;
  }
  struct letter *l;
  for (h ^= h >> 15;; h++) {
    l = &letters[h % LETTERS];
    if (!l->used)
      break;
    if (l->cp == cp && l->size == size && l->wide == wide && l->face == faceAt && l->phase == phase)
      return l;
  }
  struct face *f = face_of(faceAt & 15);
  int w = 0, hh = 0, x = 0, y = 0;
  const float sx = f->perEm * em * squeeze, sy = f->perEm * em, more = (faceAt & 15) >= CJK_JP ? THICKER[faceAt >> 4] * em : 0;
  uint8_t *px;
  if (more <= 0) {
    px = stbtt_GetCodepointBitmapSubpixel(&f->info, sx, sy, phase / 4.f, 0, (int)cp, &w, &hh, &x, &y);
  } else { /* the same letter a hair to each side, the darkest of the four kept: every stroke wider by [more] */
    int x1, y1, ax, ay;
    stbtt_GetCodepointBitmapBoxSubpixel(&f->info, (int)cp, sx, sy, phase / 4.f - more / 2, -more / 2, &x, &y, &ax, &ay);
    stbtt_GetCodepointBitmapBoxSubpixel(&f->info, (int)cp, sx, sy, phase / 4.f + more / 2, more / 2, &ax, &ay, &x1, &y1);
    w = x1 - x, hh = y1 - y;
    px = w > 0 && hh > 0 ? calloc((size_t)w, (size_t)hh) : NULL;
    for (int i = 0; px && i < 4; i++) {
      int gw = 0, gh = 0, gx = 0, gy = 0;
      uint8_t *g = stbtt_GetCodepointBitmapSubpixel(&f->info, sx, sy, phase / 4.f + (i & 1 ? more : -more) / 2, (i & 2 ? more : -more) / 2, (int)cp, &gw, &gh, &gx, &gy);
      for (int j = 0; g && j < gh; j++)
        for (int k = 0; k < gw; k++) {
          const int tx = gx - x + k, ty = gy - y + j;
          if (tx >= 0 && ty >= 0 && tx < w && ty < hh && px[ty * w + tx] < g[j * gw + k])
            px[ty * w + tx] = g[j * gw + k];
        }
      stbtt_FreeBitmap(g, NULL);
    }
  }
  *l = (struct letter){cp, size, wide, (int16_t)x, (int16_t)y, (int16_t)w, (int16_t)hh, (uint8_t)faceAt, (uint8_t)phase, px, true};
  letterCount++;
  return l;
}

/* A letter none of the fonts has: the pixel font's, its pixels as big as the capitals ask. */
static float pixel_letter(struct pd_canvas *c, float x, float base, uint32_t cp, float unit, uint32_t color) {
  const struct pd_glyph *g = pd_font_pixel_glyph(cp);
  if (c) {
    const int s = pd_scale_of(c), row = c->w * s;
    for (int r = 0; r < PD_FONT_HEIGHT; r++)
      for (int k = 0; k < 16; k++) {
        if (!(g->rows[r] >> k & 1))
          continue;
        const int x0 = (int)lroundf(x + k * unit), x1 = (int)lroundf(x + (k + 1) * unit), y0 = (int)lroundf(base + (r - 13) * unit),
                  y1 = (int)lroundf(base + (r - 12) * unit);
        for (int py = y0 < c->cy0 * s ? c->cy0 * s : y0; py < y1 && py < c->cy1 * s; py++)
          for (int px = x0 < c->cx0 * s ? c->cx0 * s : x0; px < x1 && px < c->cx1 * s; px++)
            c->px[(size_t)py * row + px] = color & 0xFFFFFF;
      }
  }
  return g->advance * unit;
}

/* A run from (x, base) in the canvas's own pixels, [em] pixels to the em, its letters [squeeze] as wide. Returns its width. */
static float run(struct pd_canvas *c, int faceAt, float x, float base, const char *s, float em, float squeeze, uint32_t color) {
  const float from = x, unit = em * face_of(faceAt)->cap / 9;
  const int sc = c ? pd_scale_of(c) : 1;
  while (*s) {
    const uint32_t cp = next(&s);
    int adv;
    const int by_face = face_for(faceAt, cp, &adv);
    if (by_face < 0) {
      x += pixel_letter(c, x, base, cp, unit * (squeeze < 1 ? squeeze : 1), color);
      continue;
    }
    if (c && cp > ' ') {
      const int at = (int)floorf(x * 4 + 0.5f), whole = at >> 2;
      const struct letter *l = letter_of(by_face >= CJK_JP ? by_face | faceAt << 4 : by_face, cp, em, squeeze, at & 3);
      const int row = c->w * sc, x0 = c->cx0 * sc, x1 = c->cx1 * sc, y0 = c->cy0 * sc, y1 = c->cy1 * sc, by = (int)lroundf(base);
      for (int j = 0; l->px && j < l->h; j++) {
        const int py = by + l->y + j;
        if (py < y0 || py >= y1)
          continue;
        uint32_t *d = c->px + (size_t)py * row;
        const uint8_t *m = l->px + j * l->w;
        for (int i = 0; i < l->w; i++) {
          const int px = whole + l->x + i;
          if (m[i] && px >= x0 && px < x1)
            d[px] = pd_blend(d[px], color, m[i] + (m[i] >> 7));
        }
      }
    }
    x += adv * face_of(by_face)->perEm * em * squeeze;
  }
  return x - from;
}

static void op_face(int type) {
  current = type == PD_FONT_SMOOTH ? ATKINSON : type == PD_FONT_SMOOTH_BOLD ? ATKINSON_BOLD : SEMIBOLD;
}
static float sizeK = 1; /* FONT SIZE */
static void op_size(int percent) { sizeK = percent > 0 ? percent / 100.f : 1; }
static int op_text(struct pd_canvas *c, int x, int y, const char *s, uint32_t color, int scale, int num, int den) {
  const float k = c ? (float)pd_scale_of(c) : 1, cap = CAP_UNITS * scale * sizeK, em = cap / face_of(current)->cap;
  return (int)ceilf(run(c, current, x * k, roundf((y + CAP_MIDDLE * scale + cap / 2) * k), s, em * k, (float)num / den, color) / k - 0.05f);
}
float modern_text(struct pd_canvas *c, float x, float y, const char *s, float cap, int weight, uint32_t color) {
  const float k = c ? (float)pd_scale_of(c) : 1;
  return run(c, weight < 0 || weight > 2 ? SEMIBOLD : weight, x * k, roundf(y * k), s, cap * k / face_of(weight < 0 || weight > 2 ? SEMIBOLD : weight)->cap, 1, color) / k;
}
const struct pd_smooth_ops modern_smooth_ops = {op_face, op_text, op_size};
