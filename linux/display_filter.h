/* GPL-3.0. Subtle RGB aperture mask and horizontal LCD structure (the host menu's LCD FILTER), and the companion's
 * SHADERS page drawn over the game (FILTER, GRID, GBA COLORS and UNLIT SCREEN), as a software pass at the window's own
 * pixels. Output-space display effects; never changes emulator or companion buffers. */
#ifndef POCKET_DISPLAY_FILTER_H
#define POCKET_DISPLAY_FILTER_H
#include <math.h>
#include <stdint.h>

static inline uint32_t pocket_lcd_pixel(unsigned x,unsigned y) {
  unsigned rgb[3]={239,239,239};rgb[x%3]=255;
  if(y%3==2)for(unsigned i=0;i<3;i++)rgb[i]=rgb[i]*232/255;
  return 0xff000000u | rgb[0]<<16 | rgb[1]<<8 | rgb[2];
}

/* SHADERS' rows, as the core sends them: FILTER (ScreenFilter's order), GRID (SOFT / MEDIUM / STRONG), GBA COLORS,
 * UNLIT SCREEN. */
typedef struct {
  int filter;      /* 0 NONE, 1 LCD, 2 LCD PAPER, 3 SCANLINES, 4 CRT */
  int grid;        /* 0 SOFT, 1 MEDIUM, 2 STRONG */
  int gbaColors;
  int unlit;
} pd_filter;

/* The game's picture [src] (srcW x srcH, 0xRRGGBB) drawn into [out] (outW x outH), the window's own pixels, through
 * SHADERS. Nearest sampling, as the core's picture gets otherwise; the filters work at the window's pixels, so a grid
 * line is one window pixel and the CRT's mask is real screen pixels (the app's prescale rule). Luma in 0..255. */
static inline void pd_filter_render(uint32_t *out, int outW, int outH, const uint32_t *src, int srcW, int srcH,
                                    const pd_filter *f) {
  if (!out || !src || outW <= 0 || outH <= 0 || srcW <= 0 || srcH <= 0)
    return;
  /* GBA COLORS' transfer curve (ScreenShaders.GBA_COLOR: pow(c, 2.7), the LCD matrix, pow(c, 0.4625)), through tables:
   * 3 pows a pixel would cost more than the frame does. */
  static unsigned short lin[256], back[4096];
  static int ready;
  if (!ready) {
    for (int i = 0; i < 256; i++)
      lin[i] = (unsigned short) (pow(i / 255.0, 2.2) * 65535.0 + 0.5);
    for (int i = 0; i < 4096; i++)
      back[i] = (unsigned short) (pow(i / 4095.0, 1.0 / 2.2) * 65535.0 + 0.5);
    ready = 1;
  }
  static unsigned short lcdLin[256], lcdBack[4096];
  static int lcdReady;
  if (!lcdReady) {
    for (int i = 0; i < 256; i++)
      lcdLin[i] = (unsigned short) (pow(i / 255.0, 2.7) * 65535.0 + 0.5);
    for (int i = 0; i < 4096; i++)
      lcdBack[i] = (unsigned short) (pow(i / 4095.0, 1.0 / 2.5 + 0.0625) * 65535.0 + 0.5);
    lcdReady = 1;
  }
  const float strength = f->grid == 0 ? 0.2f : f->grid == 1 ? 0.35f : 0.5f;
  const float paperCurve = f->grid == 0 ? 0.0f : f->grid == 1 ? 0.5f : 1.0f;
  const int lcd = f->filter == 1, paper = f->filter == 2, scan = f->filter == 3, crt = f->filter == 4;
  const int gba = f->gbaColors != 0, unlit = f->unlit != 0;
  /* A source pixel at +-(0.4, 0.5) a pixel, for UNLIT's shadow: offsets in 16.16. */
  const int64_t shadowX = -39321, shadowY = -52428;
  for (int y = 0; y < outH; y++) {
    const int64_t v = ((int64_t) (2 * y + 1) * srcH << 15) / outH;
    const int iy = (int) (v >> 16) < srcH - 1 ? (int) (v >> 16) : srcH - 1;
    uint32_t *to = out + (size_t) y * outW;
    const uint32_t *row = src + (size_t) iy * srcW;
    for (int x = 0; x < outW; x++) {
      const int64_t u = ((int64_t) (2 * x + 1) * srcW << 15) / outW;
      int ix = (int) (u >> 16);
      if (ix >= srcW) ix = srcW - 1;
      uint32_t p = row[ix];
      float r = (float) ((p >> 16) & 255), g = (float) ((p >> 8) & 255), b = (float) (p & 255);
      if (gba) {
        /* The GBA's own LCD (mGBA's gba-color at its defaults): darker, with the colour bleed the palettes expect. */
        const unsigned ir = lcdLin[(unsigned) r], ig = lcdLin[(unsigned) g], ib = lcdLin[(unsigned) b];
        unsigned nr = (ir * 54 + ig * 12) / 64, ng = (ir * 6 + ig * 43 + ib * 17) / 64;
        unsigned nb = (ir * 10 + ig * 6 + ib * 47) / 64;
        nr = nr > 65535 ? 65535 : nr;
        ng = ng > 65535 ? 65535 : ng;
        nb = nb > 65535 ? 65535 : nb;
        nr = nr * 99 / 100, ng = ng * 99 / 100, nb = nb * 99 / 100;
        r = (float) (lcdBack[nr >> 4] >> 8);
        g = (float) (lcdBack[ng >> 4] >> 8);
        b = (float) (lcdBack[nb >> 4] >> 8);
      }
      if (unlit) {
        /* The first GBA's screen: white is the backing seen through the cells, and the dark pixels up-left of it cast a
         * soft shadow (ScreenShaders.UNLIT, at one tap instead of four: the window's pixels hide the rest). */
        const unsigned lr = lin[(unsigned) r], lg = lin[(unsigned) g], lb = lin[(unsigned) b];
        int64_t tu = u + shadowX, tv = v + shadowY;
        int tx = (int) (tu >> 16), ty = (int) (tv >> 16);
        if (tx < 0) tx = 0;
        if (tx >= srcW) tx = srcW - 1;
        if (ty < 0) ty = 0;
        if (ty >= srcH) ty = srcH - 1;
        const uint32_t t = src[(size_t) ty * srcW + tx];
        const float through = (lin[(t >> 16) & 255] * 0.2126f + lin[(t >> 8) & 255] * 0.7152f +
                               lin[t & 255] * 0.0722f) / 65535.0f;
        const float fold = 0.4f + 0.6f * through;
        const unsigned rr = (unsigned) (lr * 0.672f * fold), gg = (unsigned) (lg * 0.706f * fold),
                       bb = (unsigned) (lb * 0.593f * fold);
        r = (float) (back[rr > 4095 ? 4095 : rr >> 4] >> 8);
        g = (float) (back[gg > 4095 ? 4095 : gg >> 4] >> 8);
        b = (float) (back[bb > 4095 ? 4095 : bb >> 4] >> 8);
      }
      if (lcd) {
        /* A dark line along the top and left third of every source pixel. */
        const int line = ((u * 3) & 0xFFFF) < 21845 || ((v * 3) & 0xFFFF) < 21845;
        if (line) {
          const float k = 1.0f - strength;
          r *= k, g *= k, b *= k;
        }
      } else if (paper) {
        /* A soft grid round each source pixel's centre, over a dulled, papery picture. */
        float dx = (float) ((u & 0xFFFF) / 65535.0f - 0.5f), dy = (float) ((v & 0xFFFF) / 65535.0f - 0.5f);
        if (dx < 0) dx = -dx;
        if (dy < 0) dy = -dy;
        const float d = dx > dy ? dx : dy, x2 = d * d;
        const float w = 48.0f * (x2 * x2 - 2.6666667f * x2 * x2 * x2);
        float m = paperCurve > 0.5f ? w : w * w;
        m = m * 0.85f * strength;
        if (m > 1) m = 1;
        if (m > 0) {
          const float k = 1.0f - m;
          r *= k, g *= k, b *= k;
        }
        const float luma = r * 0.2126f + g * 0.7152f + b * 0.0722f;
        const float desat = 0.15f;
        r = r + (luma - r) * desat, g = g + (luma - g) * desat, b = b + (luma - b) * desat;
        r = r * (1.0f - luma / 255.0f * 0.06f), g = g * (1.0f - luma / 255.0f * 0.07f),
        b = b * (1.0f - luma / 255.0f * 0.12f);
      } else if (scan) {
        /* The top half of every source row. */
        if ((v & 0x8000) == 0) {
          r *= 0.5f, g *= 0.5f, b *= 0.5f;
        }
      } else if (crt) {
        /* A beam per source row, wider where the row is bright, and an RGB aperture mask at the window's pixels. */
        float d = (float) ((v & 0xFFFF) / 65535.0f - 0.5f);
        if (d < 0) d = -d;
        const float luma = (r * 0.2126f + g * 0.7152f + b * 0.0722f) / 255.0f;
        const float w = 0.22f + 0.25f * luma;
        const float beam = 1.0f - (d * d) / (2.0f * w * w);
        const float k = beam < 0.45f ? 0.45f : beam;
        r *= k, g *= k, b *= k;
        const int stripe = x % 3;
        if (stripe == 0) g *= 0.6f, b *= 0.6f;
        else if (stripe == 1) r *= 0.6f, b *= 0.6f;
        else r *= 0.6f, g *= 0.6f;
        r *= 1.5f, g *= 1.5f, b *= 1.5f;
      }
      if (r > 255) r = 255;
      if (g > 255) g = 255;
      if (b > 255) b = 255;
      to[x] = 0xFF000000u | ((uint32_t) (r + 0.5f) << 16) | ((uint32_t) (g + 0.5f) << 8) | (uint32_t) (b + 0.5f);
    }
  }
}
#endif
