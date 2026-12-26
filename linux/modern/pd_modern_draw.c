/* modern.h: the shapes. Coverage is worked out per pixel from the distance to a rounded box's edge; whole rows inside are
 * plain fills, so a card costs little more than a rectangle. */
#include "modern.h"

#include <math.h>
#include <stdlib.h>
#include <string.h>

#include "pd_style.h"

#define CLEAR 0x00FF00FFu /* the overlays' "nothing here" (pd_canvas.c) */

static inline uint32_t mix8(uint32_t a, uint32_t b, int k) { /* a toward b by k / 256, no alpha */
  const uint32_t j = 256 - (uint32_t)k;
  return (((a & 0xFF00FF) * j + (b & 0xFF00FF) * (uint32_t)k) >> 8 & 0xFF00FF) | (((a & 0xFF00) * j + (b & 0xFF00) * (uint32_t)k) >> 8 & 0xFF00);
}

/* [k] / 256 of [color] over *d. On a see-through canvas the result keeps how much of it shows in the top byte. */
static inline void put(uint32_t *d, uint32_t color, int k) {
  if (k <= 0)
    return;
  const uint32_t dst = *d;
  if (k >= 255) {
    *d = color & 0xFFFFFF;
    return;
  }
  if (!(dst >> 24) && dst != CLEAR) {
    *d = mix8(dst, color, k);
    return;
  }
  const int da = dst == CLEAR ? 0 : (int)(dst >> 24), out = k + da * (256 - k) / 256;
  uint32_t rgb = 0;
  for (int sh = 0; sh <= 16; sh += 8) {
    const int s = (int)(color >> sh & 0xFF), b = (int)(dst >> sh & 0xFF);
    int v = (s * k + b * (da * (256 - k) / 256)) / (out ? out : 1);
    rgb |= (uint32_t)(v > 255 ? 255 : v) << sh;
  }
  *d = out >= 255 ? rgb : (uint32_t)(out < 1 ? 1 : out) << 24 | rgb;
}

struct rr { float x0, y0, x1, y1, r; };
static struct rr box_of(float x, float y, float w, float h, float r, float s) {
  struct rr b = {x * s, y * s, (x + w) * s, (y + h) * s, r * s};
  const float most = fminf(b.x1 - b.x0, b.y1 - b.y0) / 2;
  b.r = b.r > most ? most : b.r < 0.5f ? 0.5f : b.r;
  return b;
}
static inline float cover(const struct rr *b, float px, float py) {
  const float dx = fmaxf(fmaxf(b->x0 + b->r - px, px - (b->x1 - b->r)), 0), dy = fmaxf(fmaxf(b->y0 + b->r - py, py - (b->y1 - b->r)), 0);
  const float in = b->r + 0.5f - (dy == 0 ? dx : dx == 0 ? dy : sqrtf(dx * dx + dy * dy));
  return in <= 0 ? 0 : in >= 1 ? 1 : in;
}
/* The pixels of row [iy] a box covers whole, [*a, *b); empty when none. */
static void whole(const struct rr *b, int iy, int *a, int *e) {
  const float py = iy + 0.5f, dy = fmaxf(fmaxf(b->y0 + b->r - py, py - (b->y1 - b->r)), 0), in = b->r - 0.5f;
  *a = *e = 0;
  if (dy > in)
    return;
  const float dx = dy == 0 ? in : sqrtf(in * in - dy * dy);
  *a = (int)ceilf(b->x0 + b->r - dx - 0.5f);
  *e = (int)floorf(b->x1 - b->r + dx - 0.5f) + 1;
  if (*e < *a)
    *e = *a;
}

/* [b], less [hole] where there is one ([cut]: its edge too, for a ring; else only what it covers whole is left alone). */
static void shape(struct pd_canvas *c, const struct rr *b, const struct rr *hole, bool cut, uint32_t top, uint32_t low, int alpha) {
  const int s = pd_scale_of(c), row = c->w * s;
  int y0 = (int)floorf(b->y0), y1 = (int)ceilf(b->y1), x0 = (int)floorf(b->x0), x1 = (int)ceilf(b->x1);
  y0 = y0 < c->cy0 * s ? c->cy0 * s : y0;
  y1 = y1 > c->cy1 * s ? c->cy1 * s : y1;
  x0 = x0 < c->cx0 * s ? c->cx0 * s : x0;
  x1 = x1 > c->cx1 * s ? c->cx1 * s : x1;
  if (alpha <= 0)
    return;
  const int most = alpha >= 255 ? 256 : alpha;
  for (int y = y0; y < y1; y++) {
    uint32_t color = top & 0xFFFFFF;
    if (top != low) {
      const float t = (y + 0.5f - b->y0) / (b->y1 - b->y0);
      color = mix8(top, low, t <= 0 ? 0 : t >= 1 ? 256 : (int)(t * 256));
    }
    uint32_t *d = c->px + (size_t)y * row;
    int a, e, ha = 0, he = 0;
    whole(b, y, &a, &e);
    if (hole)
      whole(hole, y, &ha, &he);
    a = a < x0 ? x0 : a;
    e = e > x1 ? x1 : e;
    for (int x = x0; x < x1; x++) {
      if (hole && x >= ha && x < he) { /* inside the hole: on to its other side */
        x = he - 1;
        continue;
      }
      if (x >= a && x < e) {
        int to = e;
        if (hole && cut) {
          const float k = 1 - cover(hole, x + 0.5f, y + 0.5f);
          put(&d[x], color, (int)(k * most));
          continue;
        }
        if (hole && he > ha && x < ha && to > ha)
          to = ha;
        if (most >= 255) {
          for (; x < to; x++)
            d[x] = color;
        } else
          for (; x < to; x++)
            put(&d[x], color, most);
        x--;
        continue;
      }
      float k = cover(b, x + 0.5f, y + 0.5f);
      if (hole && cut)
        k *= 1 - cover(hole, x + 0.5f, y + 0.5f);
      put(&d[x], color, (int)(k * most));
    }
  }
}

static void op_box(struct pd_canvas *c, float x, float y, float w, float h, float r, uint32_t top, uint32_t low, int alpha) {
  if (w <= 0 || h <= 0)
    return;
  const struct rr b = box_of(x, y, w, h, r, (float)pd_scale_of(c));
  shape(c, &b, NULL, false, top, low, alpha);
}
static void op_frame(struct pd_canvas *c, float x, float y, float w, float h, float r, float width, uint32_t color, int alpha) {
  if (w <= 2 * width || h <= 2 * width)
    return;
  const float s = (float)pd_scale_of(c);
  const struct rr b = box_of(x, y, w, h, r, s), in = box_of(x + width, y + width, w - 2 * width, h - 2 * width, r - width, s);
  shape(c, &b, &in, true, color, color, alpha);
}
/* The colours the shadows and buttons go by: the look of whoever draws (op_colors: a core's companion in its own colours,
 * IN GAME's GAME COLORS, its own DARK MODE), else this program's. */
static bool opSet, opDarkV;
static uint32_t opAccentV, opPaperV;
static void op_colors(uint32_t accent, uint32_t paper, bool dark) { opSet = true, opAccentV = accent, opPaperV = paper, opDarkV = dark; }
static bool op_dark(void) { return opSet ? opDarkV : pd_dark; }
static uint32_t op_accent(void) { return opSet ? opAccentV : pd_style ? pd_style->headerFill : 0x3D6FE0; }
static uint32_t op_paper(void) { return opSet ? opPaperV : PD_LIST_FILL; }
/* Rings of shade wider and fainter outwards; the card's own inside is left alone. */
static void shade(struct pd_canvas *c, float x, float y, float w, float h, float r, float drop, const float (*rings)[2], int n, uint32_t color) {
  const float s = (float)pd_scale_of(c);
  const struct rr card = box_of(x, y, w, h, r, s);
  for (int i = 0; i < n; i++) {
    const float e = rings[i][0];
    const struct rr b = box_of(x - e, y - e + drop, w + 2 * e, h + 2 * e, r + e, s);
    shape(c, &b, &card, false, color, color, (int)(rings[i][1] * (op_dark() ? 512 : 256)));
  }
}
static void op_shadow(struct pd_canvas *c, float x, float y, float w, float h, float r) {
  static const float RINGS[][2] = {{2.4f, 0.025f}, {1.6f, 0.03f}, {0.8f, 0.035f}, {0, 0.04f}};
  shade(c, x, y, w, h, r, 1.1f, RINGS, 4, op_dark() ? 0x000000 : 0x1B2A55);
}

/* ---- ModernButtons.kt ---- */
static float channel(float v) { return v <= 0.03928f ? v / 12.92f : powf((v + 0.055f) / 1.055f, 2.4f); }
static float luminance(uint32_t c) {
  return 0.2126f * channel((c >> 16 & 0xFF) / 255.f) + 0.7152f * channel((c >> 8 & 0xFF) / 255.f) + 0.0722f * channel((c & 0xFF) / 255.f);
}
/* [c]'s own hue, darker by [k] and a little stronger. */
static uint32_t darker(uint32_t c, float k) {
  const float r = c >> 16 & 0xFF, g = c >> 8 & 0xFF, b = c & 0xFF, m = fmaxf(r, fmaxf(g, b));
  const float v[3] = {(r - (m - r) * 0.12f) * k, (g - (m - g) * 0.12f) * k, (b - (m - b) * 0.12f) * k};
  uint32_t out = 0;
  for (int i = 0; i < 3; i++)
    out = out << 8 | (uint32_t)(v[i] < 0 ? 0 : v[i] > 255 ? 255 : v[i]);
  return out;
}
/* [c] dark enough for white letters. */
static uint32_t readable(uint32_t c) {
  for (int i = 0; i < 200 && 1.05f / (luminance(c) + 0.05f) < 3.1f; i++) {
    const uint32_t r = c >> 16 & 0xFF, g = c >> 8 & 0xFF, b = c & 0xFF;
    c = r > g && g > b ? (r * 99 / 100) << 16 | (g * 96 / 100) << 8 | b * 95 / 100 : darker(c, 0.965f);
  }
  return c;
}
static void op_button(struct pd_canvas *c, float x, float y, float w, float h, bool solid, uint32_t base) {
  static uint32_t last, lastReadable; /* the same few colours all the time */
  const float lift = 1.5f, d = 0.9f; /* a dp, near enough, in the menus' units */
  h -= lift;
  if (w <= 4 || h <= 4)
    return;
  const uint32_t accent = op_accent(), paper = op_dark() ? op_paper() : 0xFFFFFF;
  const float r = fminf(fminf(w, h) / 2, 14);
  static const float RINGS[][2] = {{1.5f, 0.07f}, {0.75f, 0.10f}, {0, 0.14f}};
  shade(c, x, y, w, h, r, 1.4f, RINGS, 3, op_dark() ? 0x000000 : darker(accent, 0.3f));
  const uint32_t rim = op_dark() ? mix8(op_paper(), 0xFFFFFF, 51) : 0xFFFFFF;
  op_box(c, x, y, w, h, r, rim, rim, 255);
  const float outer = 0.65f * d, line = (solid ? 1.5f : 1.3f) * d, in = outer + line;
  uint32_t edge, top, low;
  if (solid) {
    if (last != base)
      last = base, lastReadable = readable(base);
    const uint32_t k = lastReadable;
    edge = darker(k, 0.62f), top = darker(k, 0.92f), low = k;
  } else {
    edge = mix8(paper, accent, op_dark() ? 154 : 102);
    top = mix8(paper, accent, op_dark() ? 87 : 31);
    low = mix8(paper, accent, op_dark() ? 61 : 54);
  }
  op_box(c, x + outer, y + outer, w - 2 * outer, h - 2 * outer, r - outer, edge, edge, 255);
  op_box(c, x + in, y + in, w - 2 * in, h - 2 * in, r - in, top, low, 255);
}

/* ---- polygons: the cursors, the icons ---- */

static void op_triangle(struct pd_canvas *c, float x, float y, float size, enum pd_dir dir, uint32_t color) {
  /* pd_triangle's box: [size] from the base to the tip, 2 * size - 1 along the base. */
  const int s = pd_scale_of(c), row = c->w * s;
  const bool flat = dir == PD_LEFT || dir == PD_RIGHT;
  const float len = 2 * size - 1, w = (flat ? size : len) * s, h = (flat ? len : size) * s, x0 = x * s, y0 = y * s;
  for (int py = (int)floorf(y0); py < (int)ceilf(y0 + h); py++) {
    if (py < c->cy0 * s || py >= c->cy1 * s)
      continue;
    for (int px = (int)floorf(x0); px < (int)ceilf(x0 + w); px++) {
      if (px < c->cx0 * s || px >= c->cx1 * s)
        continue;
      int in = 0;
      for (int j = 0; j < 4; j++)
        for (int i = 0; i < 4; i++) {
          const float u = (px + (i + 0.5f) / 4 - x0) / w, v = (py + (j + 0.5f) / 4 - y0) / h;
          if (u < 0 || u > 1 || v < 0 || v > 1)
            continue;
          const float out = dir == PD_RIGHT ? u : dir == PD_LEFT ? 1 - u : dir == PD_DOWN ? v : 1 - v, at = flat ? v : u;
          in += fabsf(at - 0.5f) * 2 <= 1 - out;
        }
      put(&c->px[(size_t)py * row + px], color, in * 16);
    }
  }
}

/* A glyph's coverage at a size, made once. */
struct mask { int glyph, size; uint8_t *px; };
static struct mask masks[160];
static int maskCount;
static const uint8_t *mask_of(int glyph, int size) {
  for (int i = 0; i < maskCount; i++)
    if (masks[i].glyph == glyph && masks[i].size == size)
      return masks[i].px;
  if (maskCount == (int)(sizeof masks / sizeof *masks)) { /* a window dragged through many sizes: all of them again */
    while (maskCount)
      free(masks[--maskCount].px);
  }
  uint8_t *m = calloc((size_t)size, (size_t)size);
  if (!m)
    return NULL;
  const float u = size / 2400.f; /* a unit of the points, in pixels */
  const struct pd_icon_glyph *g = &pd_icon_glyphs[glyph];
  for (int k = g->first; k < g->first + g->count; k++) {
    const struct pd_icon_shape *sh = &pd_icon_shapes[k];
    const int16_t(*p)[2] = &pd_icon_points[sh->first];
    const int n = sh->count;
    const float half = sh->width * u / 2;
    float x0 = 1e9f, y0 = 1e9f, x1 = -1e9f, y1 = -1e9f;
    for (int i = 0; i < n; i++)
      x0 = fminf(x0, p[i][0] * u), x1 = fmaxf(x1, p[i][0] * u), y0 = fminf(y0, p[i][1] * u), y1 = fmaxf(y1, p[i][1] * u);
    int ax = (int)(x0 - half - 1), ay = (int)(y0 - half - 1), bx = (int)(x1 + half + 2), by = (int)(y1 + half + 2);
    ax = ax < 0 ? 0 : ax, ay = ay < 0 ? 0 : ay, bx = bx > size ? size : bx, by = by > size ? size : by;
    for (int y = ay; y < by; y++)
      for (int x = ax; x < bx; x++) {
        float cov;
        if (sh->width) {
          float best = 1e9f;
          const float px = x + 0.5f, py = y + 0.5f;
          for (int i = 0; i < n - (sh->closed ? 0 : 1); i++) {
            const int j = (i + 1) % n;
            const float ux = p[i][0] * u, uy = p[i][1] * u, vx = p[j][0] * u - ux, vy = p[j][1] * u - uy, l2 = vx * vx + vy * vy;
            float t = l2 > 0 ? ((px - ux) * vx + (py - uy) * vy) / l2 : 0;
            t = t < 0 ? 0 : t > 1 ? 1 : t;
            const float dx = px - ux - t * vx, dy = py - uy - t * vy, d2 = dx * dx + dy * dy;
            best = d2 < best ? d2 : best;
          }
          cov = half + 0.5f - sqrtf(best);
          cov = cov < 0 ? 0 : cov > 1 ? 1 : cov;
        } else {
          int in = 0;
          for (int j = 0; j < 16; j++) {
            const float px = x + (j % 4 + 0.5f) / 4, py = y + (j / 4 + 0.5f) / 4;
            bool odd = false;
            for (int a = 0, b = n - 1; a < n; b = a++) {
              const float ayy = p[a][1] * u, byy = p[b][1] * u;
              if ((ayy > py) != (byy > py) && px < (p[b][0] - p[a][0]) * u * (py - ayy) / (byy - ayy) + p[a][0] * u)
                odd = !odd;
            }
            in += odd;
          }
          cov = in / 16.f;
        }
        const int add = (int)(cov * sh->alpha), was = m[y * size + x];
        m[y * size + x] = (uint8_t)(was + (255 - was) * add / 255);
      }
  }
  masks[maskCount++] = (struct mask){glyph, size, m};
  return m;
}
void modern_icon(struct pd_canvas *c, int glyph, float x, float y, float size, uint32_t color) {
  if (glyph < 0 || glyph >= PD_GLYPHS || size <= 0)
    return;
  const int s = pd_scale_of(c), row = c->w * s, n = (int)lroundf(size * s), x0 = (int)lroundf(x * s), y0 = (int)lroundf(y * s);
  const uint8_t *m = n > 0 && n <= 1024 ? mask_of(glyph, n) : NULL;
  for (int j = 0; m && j < n; j++) {
    const int py = y0 + j;
    if (py < c->cy0 * s || py >= c->cy1 * s)
      continue;
    for (int i = 0; i < n; i++) {
      const int px = x0 + i, k = m[j * n + i];
      if (k && px >= c->cx0 * s && px < c->cx1 * s)
        put(&c->px[(size_t)py * row + px], color, k + (k >> 7));
    }
  }
}
void modern_tile(struct pd_canvas *c, int glyph, float x, float y, float size) {
  if (glyph < 0 || glyph >= PD_GLYPHS)
    return;
  const struct pd_icon_glyph *g = &pd_icon_glyphs[glyph];
  const float r = size * 0.28f;
  op_box(c, x, y + size * 0.04f, size, size, r, 0x1B2A55, 0x1B2A55, 38);
  op_box(c, x, y, size, size * 0.98f, r, mix8(g->top, 0xFFFFFF, 26), g->low, 255);
  modern_icon(c, glyph, x + size * 0.2f, y + size * 0.19f, size * 0.6f, 0xFFFFFF);
}
void modern_veil(struct pd_canvas *c, float x, float y, float w, float h, float r, uint32_t color, int alpha) {
  op_box(c, x, y, w, h, r, color, color, alpha);
}

void modern_box(struct pd_canvas *c, float x, float y, float w, float h, float r, uint32_t top, uint32_t low) { op_box(c, x, y, w, h, r, top, low, 255); }
void modern_shadow(struct pd_canvas *c, float x, float y, float w, float h, float r) { op_shadow(c, x, y, w, h, r); }
void modern_ring(struct pd_canvas *c, float x, float y, float w, float h, float r, uint32_t color) { op_frame(c, x, y, w, h, r, 1.6f, color, 255); }

void modern_cover(struct pd_canvas *c, float x, float y, float size, uint32_t back, uint32_t shadow, const char *label) {
  static struct { int n; uint32_t back, *px; } kept[16];
  static int next;
  const int s = pd_scale_of(c), row = c->w * s, n = (int)lroundf(size * s), x0 = (int)lroundf(x * s), y0 = (int)lroundf(y * s);
  if (n < 8 || n > 2048)
    return;
  uint32_t *px = NULL;
  for (int i = 0; i < 16; i++)
    if (kept[i].n == n && kept[i].back == back)
      px = kept[i].px;
  if (!px) {
    px = malloc((size_t)n * n * 4);
    if (!px)
      return;
    const struct rr b = {0, 0, (float)n, (float)n, n * 0.075f};
    const uint32_t light = mix8(back, 0xFFFFFF, 56), dark = mix8(back, 0, 31);
    for (int j = 0; j < n; j++)
      for (int i = 0; i < n; i++) {
        const float t = (float)(i + j) / (2 * n);
        uint32_t v = t < 0.5f ? mix8(light, back, (int)(t * 512)) : mix8(back, dark, (int)((t - 0.5f) * 512));
        float k = n * 0.62f + 0.5f - hypotf(i - n * 0.95f, j - n * 0.05f);
        v = mix8(v, 0xFFFFFF, (int)(26 * (k < 0 ? 0 : k > 1 ? 1 : k)));
        k = n * 0.42f + 0.5f - hypotf(i - n * 0.05f, (float)(j - n));
        v = mix8(v, 0xFFFFFF, (int)(20 * (k < 0 ? 0 : k > 1 ? 1 : k)));
        px[j * n + i] = v | (uint32_t)(cover(&b, i + 0.5f, j + 0.5f) * 255) << 24;
      }
    free(kept[next].px);
    kept[next].n = n, kept[next].back = back, kept[next].px = px;
    next = (next + 1) % 16;
  }
  for (int j = 0; j < n; j++) {
    const int py = y0 + j;
    if (py < c->cy0 * s || py >= c->cy1 * s)
      continue;
    for (int i = 0; i < n; i++)
      if (x0 + i >= c->cx0 * s && x0 + i < c->cx1 * s)
        put(&c->px[(size_t)py * row + x0 + i], px[j * n + i], (int)(px[j * n + i] >> 24));
  }
  const float cap = size * (strlen(label) > 3 ? 0.27f : 0.33f) * 0.705f, w = modern_text(NULL, 0, 0, label, cap, 2, 0), tx = x + (size - w) / 2,
              ty = y + (size + cap) / 2, d = size / 90;
  modern_text(c, tx, ty + d, label, cap, 2, mix8(back, shadow, 90));
  modern_text(c, tx, ty, label, cap, 2, 0xFFFFFF);
}

/* ---- the flower (drawModernLogo): eight petals on a 32 x 32 grid, worked out per pixel and kept per size ---- */
static bool in_petal(float a, float b, float grow) {
  const float half = 16 - 1.15f / 2 - 9.9f + grow, wide = 3.95f + grow;
  return powf(fabsf(a) / half, 2.2f) + powf(fabsf(b) / wide, 2.2f) <= 1;
}
static uint32_t logo_at(float x, float y) { /* the colour at (x, y), its top byte whether there's any */
  static const float ANGLES[8] = {45, 135, 225, 315, 90, 270, 0, 180};
  const uint32_t INK = 0xFF26222A;
  const float dx = x - 16, dy = y - 16, d = sqrtf(dx * dx + dy * dy);
  if (d <= 2.05f) return 0xFFFFF8D8;
  if (d <= 3) return INK;
  if (d <= 5.1f) {
    /* The light on the ring's top left. */
    const float sx = x - 18.4f, sy = y - 18.4f, far = sqrtf(sx * sx + sy * sy);
    return d >= 4.1f && x < 18.3f && y < 18.3f && x + y < 29.5f && far > 6.2f ? 0xFFFFF0A0 : 0xFFF8D030;
  }
  if (d <= 6.2f) return INK;
  if (fabsf(dy) <= 0.65f && x >= 0.6f && x <= 31.4f) return INK;
  uint32_t out = 0;
  for (int i = 0; i < 8; i++) {
    const float t = ANGLES[i] * 3.14159265f / 180, cs = cosf(t), sn = sinf(t);
#define AT(px, py) ((px) * cs + (py) * sn - 9.9f), (-(px) * sn + (py) * cs)
    const bool side = ANGLES[i] == 0 || ANGLES[i] == 180, white = side ? dy > 0 : ANGLES[i] < 180;
    if (in_petal(AT(dx, dy), 0)) {
      const bool lit = in_petal(AT(dx + 0.85f, dy + 0.85f), 0);
      const bool face = lit && in_petal(AT(dx - 0.85f, dy - 0.85f), 0);
      out = white ? (lit ? 0xFFFFFFFF : 0xFFC4C8D4) : face ? 0xFFE83028 : lit ? 0xFFFF9080 : 0xFFB01C14;
    }
    if (in_petal(AT(dx, dy), 0.575f) && !in_petal(AT(dx, dy), -0.575f))
      out = INK;
#undef AT
  }
  return out;
}
void modern_logo(struct pd_canvas *c, float x, float y, float size) {
  static struct { int n; uint32_t *px; } kept[6];
  static int next;
  const int s = pd_scale_of(c), row = c->w * s, n = (int)lroundf(size * s), x0 = (int)lroundf(x * s), y0 = (int)lroundf(y * s);
  if (n < 4 || n > 1024)
    return;
  uint32_t *px = NULL;
  for (int i = 0; i < 6; i++)
    if (kept[i].n == n)
      px = kept[i].px;
  if (!px) {
    px = malloc((size_t)n * n * 4);
    if (!px)
      return;
    const int SUB = 5;
    for (int j = 0; j < n; j++)
      for (int i = 0; i < n; i++) {
        int r = 0, g = 0, b = 0, a = 0;
        for (int k = 0; k < SUB * SUB; k++) {
          const uint32_t v = logo_at((i + (k % SUB + 0.5f) / SUB) * 32 / n, (j + (k / SUB + 0.5f) / SUB) * 32 / n);
          if (v)
            r += v >> 16 & 0xFF, g += v >> 8 & 0xFF, b += v & 0xFF, a++;
        }
        px[j * n + i] = a ? (uint32_t)(a * 255 / (SUB * SUB)) << 24 | (uint32_t)(r / a) << 16 | (uint32_t)(g / a) << 8 | (uint32_t)(b / a) : 0;
      }
    free(kept[next].px);
    kept[next].n = n;
    kept[next].px = px;
    next = (next + 1) % 6;
  }
  for (int j = 0; j < n; j++) {
    const int py = y0 + j;
    if (py < c->cy0 * s || py >= c->cy1 * s)
      continue;
    for (int i = 0; i < n; i++) {
      const uint32_t v = px[j * n + i];
      if (v && x0 + i >= c->cx0 * s && x0 + i < c->cx1 * s)
        put(&c->px[(size_t)py * row + x0 + i], v & 0xFFFFFF, (int)(v >> 24) + (int)(v >> 31));
    }
  }
}

/* ---- the page (ModernBackdrop) ---- */
static uint32_t hsl_color(float h, float s, float l) {
  const float ch = (1 - fabsf(2 * l - 1)) * s, x = ch * (1 - fabsf(fmodf(h / 60, 2) - 1)), m = l - ch / 2;
  float v[3] = {0, 0, 0};
  const int k = (int)(h / 60) % 6;
  v[k == 0 || k == 5 ? 0 : k == 1 || k == 2 ? 1 : 2] = ch;
  v[k == 0 ? 1 : k == 1 ? 0 : k == 2 ? 2 : k == 3 ? 1 : k == 4 ? 0 : 2] = x;
  return (uint32_t)lroundf((v[0] + m) * 255) << 16 | (uint32_t)lroundf((v[1] + m) * 255) << 8 | (uint32_t)lroundf((v[2] + m) * 255);
}
static float hue_of(uint32_t c) {
  const float r = (c >> 16 & 0xFF) / 255.f, g = (c >> 8 & 0xFF) / 255.f, b = (c & 0xFF) / 255.f, mx = fmaxf(r, fmaxf(g, b)), d = mx - fminf(r, fminf(g, b));
  if (d == 0)
    return 219;
  return mx == r ? fmodf(60 * ((g - b) / d) + 360, 360) : mx == g ? 60 * ((b - r) / d + 2) : 60 * ((r - g) / d + 4);
}
void modern_page(struct pd_canvas *c, float drift) {
  static uint32_t *page;
  static int pw, ph, pdark = -1;
  static uint32_t paccent;
  const int s = pd_scale_of(c), w = c->w * s, h = c->h * s;
  const uint32_t accent = pd_style ? pd_style->headerFill : 0x3D6FE0;
  const float hue = accent == 0x3D6FE0 || accent == 0x3560D0 ? 219 : hue_of(accent);
  if (!page || pw != w || ph != h || pdark != pd_dark || paccent != accent) {
    uint32_t *p = realloc(page, (size_t)w * h * 4);
    if (!p)
      return;
    page = p, pw = w, ph = h, pdark = pd_dark, paccent = accent;
    const float calm = hue >= 35 && hue <= 175 ? 0.7f : 1;
    const uint32_t top = pd_dark ? 0x151B2B : hsl_color(hue, 0.55f * calm, 0.91f), low = pd_dark ? 0x0E1320 : hsl_color(hue, 0.5f * calm, 0.85f);
    const uint32_t glowA = hue == 219 ? 0x5585EE : mix8(accent, 0xFFFFFF, 50), glowB = hue == 219 ? 0xFF9474 : hsl_color(fmodf(hue + 40, 360), 0.8f, 0.7f);
    const float big = w > h ? w : h, ra = big * 0.55f, rb = big * 0.5f, ax = w * 0.12f, ay = h * 0.05f, bx = w * 0.92f, by = h * 0.95f;
    /* The wash runs over many rows a step of colour: a checker of half steps keeps it from banding. */
    for (int y = 0; y < h; y++)
      for (int x = 0; x < w; x++) {
        const float t = (float)y / h, da = hypotf(x - ax, y - ay) / ra, db = hypotf(x - bx, y - by) / rb;
        const float ka = da < 1 ? (1 - da) * (pd_dark ? 0.22f : 0.20f) : 0, kb = db < 1 ? (1 - db) * (pd_dark ? 0.14f : 0.16f) : 0;
        uint32_t out = 0;
        static const float DITHER[4] = {0.125f, 0.625f, 0.875f, 0.375f};
        const float dz = DITHER[(y & 1) * 2 + (x & 1)];
        for (int sh = 16; sh >= 0; sh -= 8) {
          float v = (top >> sh & 0xFF) + ((float)(low >> sh & 0xFF) - (top >> sh & 0xFF)) * t;
          v += ((glowA >> sh & 0xFF) - v) * ka;
          v += ((glowB >> sh & 0xFF) - v) * kb;
          const int n = (int)(v + dz);
          out |= (uint32_t)(n < 0 ? 0 : n > 255 ? 255 : n) << sh;
        }
        page[(size_t)y * w + x] = out;
      }
  }
  memcpy(c->px, page, (size_t)w * h * 4);
  /* The weave: thin diagonal lines, a few percent of the ink. */
  const float gap = fmaxf((w > h ? w : h) / 38.f, 12);
  const uint32_t ink = pd_dark ? 0xFFFFFF : hsl_color(hue, 0.7f, 0.56f);
  const int k = pd_dark ? 14 : 18;
  for (int y = 0; y < h; y++) {
    uint32_t *d = c->px + (size_t)y * w;
    /* A line goes up to the right: at row y it's h - y further on than at the bottom. */
    float x = fmodf((float)(h - y) + drift * gap, gap);
    for (; x < w; x += gap) {
      const int i = (int)x;
      const float f = x - i;
      put(&d[i], ink, (int)(k * (1 - f)));
      if (i + 1 < w)
        put(&d[i + 1], ink, (int)(k * f));
    }
  }
}

extern const struct pd_smooth_ops modern_smooth_ops; /* pd_modern_text.c */
void modern_install(void) {
  static const struct pd_modern_ops OPS = {op_box, op_frame, op_shadow, op_button, op_triangle, modern_label, op_colors};
  pd_modern_install(&OPS, &modern_smooth_ops);
}
