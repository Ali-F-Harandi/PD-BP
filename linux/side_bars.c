/* See side_bars.h. */
#include "side_bars.h"

#include <stdio.h>
#include <stdlib.h>

#include "cover_png.h"

static struct {
  uint32_t *px; // the file's pixels (0xAARRGGBB), NULL = none
  int w, h;
  uint32_t *fit; // cropped to fitW x fitH (0x00RRGGBB)
  int fitW, fitH;
} pics[2];

bool side_bars_load(const char *dir) {
  static const char *const NAMES[2] = {"bar-left.png", "bar-right.png"};
  for (int i = 0; i < 2; i++) {
    free(pics[i].px);
    free(pics[i].fit);
    pics[i].px = pics[i].fit = NULL;
    pics[i].fitW = pics[i].fitH = 0;
    char path[1024];
    snprintf(path, sizeof path, "%s/look/%s", dir ? dir : ".", NAMES[i]);
    pics[i].px = cover_png_read(path, &pics[i].w, &pics[i].h);
  }
  return side_bars_have();
}

bool side_bars_have(void) { return pics[0].px || pics[1].px; }

void side_bars_rooms(int cw, int ch, int gx, int gy, int gw, int gh, int rects[2][4]) {
  // Sideways when the room left and right is at least the room above and below (SideBarsFill).
  const bool sideways = gx + (cw - gx - gw) >= gy + (ch - gy - gh);
  const int a[2][4] = {
      {0, 0, sideways ? gx : cw, sideways ? ch : gy},
      {sideways ? gx + gw : 0, sideways ? 0 : gy + gh, sideways ? cw - gx - gw : cw, sideways ? ch : ch - gy - gh},
  };
  for (int i = 0; i < 2; i++)
    for (int k = 0; k < 4; k++)
      rects[i][k] = a[i][2] < 2 || a[i][3] < 2 ? 0 : a[i][k];
}

const uint32_t *side_bars_picture(int side, int w, int h) {
  if (side < 0 || side > 1 || w < 2 || h < 2)
    return NULL;
  // One picture set: both sides show it.
  const int from = pics[side].px ? side : 1 - side;
  if (!pics[from].px)
    return NULL;
  if (pics[side].fit && pics[side].fitW == w && pics[side].fitH == h)
    return pics[side].fit;
  uint32_t *out = realloc(pics[side].fit, (size_t)w * h * sizeof *out);
  if (!out)
    return NULL;
  pics[side].fit = out;
  pics[side].fitW = w;
  pics[side].fitH = h;
  // Cropped to fill (drawCropped): scaled to cover w x h, its middle kept; each pixel the average of what it covers.
  const uint32_t *src = pics[from].px;
  const int sw = pics[from].w, sh = pics[from].h;
  const double k = (double)w / sw > (double)h / sh ? (double)w / sw : (double)h / sh;
  const double cx = (sw - w / k) / 2, cy = (sh - h / k) / 2;
  for (int y = 0; y < h; y++) {
    int sy0 = (int)(cy + y / k), sy1 = (int)(cy + (y + 1) / k);
    if (sy1 <= sy0)
      sy1 = sy0 + 1;
    for (int x = 0; x < w; x++) {
      int sx0 = (int)(cx + x / k), sx1 = (int)(cx + (x + 1) / k);
      if (sx1 <= sx0)
        sx1 = sx0 + 1;
      unsigned long r = 0, g = 0, b = 0, a = 0;
      for (int sy = sy0; sy < sy1; sy++)
        for (int sx = sx0; sx < sx1; sx++) {
          const uint32_t p = src[(size_t)(sy < 0 ? 0 : sy >= sh ? sh - 1 : sy) * sw + (sx < 0 ? 0 : sx >= sw ? sw - 1 : sx)];
          const unsigned long al = p >> 24;
          r += (p >> 16 & 255) * al;
          g += (p >> 8 & 255) * al;
          b += (p & 255) * al;
          a += 255;
        }
      // See-through parts go over black, as the app's picture over its black fill.
      out[(size_t)y * w + x] = a ? (uint32_t)(r / a) << 16 | (uint32_t)(g / a) << 8 | (uint32_t)(b / a) : 0;
    }
  }
  return out;
}
