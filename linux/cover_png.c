/* PNG covers for the library (see cover_png.h): 8-bit grey, grey + alpha, RGB, RGBA and palette images, 16-bit ones by
 * their high byte, not interlaced. */
#include "cover_png.h"

#include <math.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

#include "puff.h"

#define MAX_FILE (24u << 20)
#define MAX_SIDE 2048 // a cover is drawn at 320: a bigger picture costs a 1 GB handheld up to 48 MB to decode

static uint32_t be32(const unsigned char *p) { return (uint32_t)p[0] << 24 | (uint32_t)p[1] << 16 | (uint32_t)p[2] << 8 | p[3]; }

static unsigned char paeth(int a, int b, int c) {
  int p = a + b - c, pa = abs(p - a), pb = abs(p - b), pc = abs(p - c);
  return (unsigned char)(pa <= pb && pa <= pc ? a : pb <= pc ? b : c);
}

/* The file's pixels as 0xAARRGGBB, w * h of them (malloc'd), or NULL. */
uint32_t *cover_png_read(const char *path, int *outW, int *outH) {
  FILE *f = fopen(path, "rb");
  if (!f)
    return NULL;
  fseek(f, 0, SEEK_END);
  long size = ftell(f);
  fseek(f, 0, SEEK_SET);
  unsigned char *file = size > 0 && (unsigned long)size <= MAX_FILE ? malloc((size_t)size) : NULL;
  bool read = file && fread(file, 1, (size_t)size, f) == (size_t)size;
  fclose(f);
  static const unsigned char SIG[8] = {0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n'};
  if (!read || size < 8 + 25 || memcmp(file, SIG, 8)) {
    free(file);
    return NULL;
  }
  int w = 0, h = 0, depth = 0, type = 0, interlace = 0;
  uint32_t palette[256];
  for (int i = 0; i < 256; i++)
    palette[i] = 0xFF000000u;
  unsigned char *idat = malloc((size_t)size);
  unsigned long idatLen = 0;
  for (long at = 8; idat && at + 12 <= size;) {
    uint32_t len = be32(file + at);
    const unsigned char *kind = file + at + 4, *data = file + at + 8;
    if (len > (uint32_t)(size - at - 12))
      break;
    if (!memcmp(kind, "IHDR", 4) && len >= 13) {
      w = (int)be32(data);
      h = (int)be32(data + 4);
      depth = data[8];
      type = data[9];
      interlace = data[12];
    } else if (!memcmp(kind, "PLTE", 4)) {
      for (uint32_t i = 0; i + 2 < len && i / 3 < 256; i += 3)
        palette[i / 3] = 0xFF000000u | (uint32_t)data[i] << 16 | (uint32_t)data[i + 1] << 8 | data[i + 2];
    } else if (!memcmp(kind, "tRNS", 4) && type == 3) {
      for (uint32_t i = 0; i < len && i < 256; i++)
        palette[i] = (palette[i] & 0xFFFFFF) | (uint32_t)data[i] << 24;
    } else if (!memcmp(kind, "IDAT", 4)) {
      memcpy(idat + idatLen, data, len);
      idatLen += len;
    } else if (!memcmp(kind, "IEND", 4)) {
      break;
    }
    at += 12 + (long)len;
  }
  free(file);
  int channels = type == 0 ? 1 : type == 2 ? 3 : type == 3 ? 1 : type == 4 ? 2 : type == 6 ? 4 : 0;
  int bytes = depth == 16 ? 2 : 1;
  // 1, 2 and 4 bits a pixel: palette and grey images only (PNG allows no other).
  bool packed = depth < 8 && (type == 3 || type == 0) && (depth == 1 || depth == 2 || depth == 4);
  if (!idat || w <= 0 || h <= 0 || w > MAX_SIDE || h > MAX_SIDE || !channels || interlace ||
      !(packed || depth == 8 || (depth == 16 && type != 3)) || idatLen < 2) {
    free(idat);
    return NULL;
  }
  size_t stride = packed ? ((size_t)w * depth + 7) / 8 : (size_t)w * channels * bytes, rawLen = (stride + 1) * (size_t)h;
  unsigned char *raw = malloc(rawLen);
  unsigned long destLen = rawLen, srcLen = idatLen - 2;
  // The zlib stream's two header bytes, then raw deflate (puff's).
  if (!raw || puff(raw, &destLen, idat + 2, &srcLen) != 0 || destLen != rawLen) {
    free(idat);
    free(raw);
    return NULL;
  }
  free(idat);
  int bpp = packed ? 1 : channels * bytes; // the filters' byte step
  for (int y = 0; y < h; y++) {
    unsigned char *row = raw + (size_t)y * (stride + 1), *line = row + 1;
    const unsigned char *up = y ? raw + (size_t)(y - 1) * (stride + 1) + 1 : NULL;
    for (size_t i = 0; i < stride; i++) {
      int a = i >= (size_t)bpp ? line[i - bpp] : 0, b = up ? up[i] : 0, c = up && i >= (size_t)bpp ? up[i - bpp] : 0;
      switch (row[0]) {
      case 1: line[i] = (unsigned char)(line[i] + a); break;
      case 2: line[i] = (unsigned char)(line[i] + b); break;
      case 3: line[i] = (unsigned char)(line[i] + (a + b) / 2); break;
      case 4: line[i] = (unsigned char)(line[i] + paeth(a, b, c)); break;
      default: break;
      }
    }
  }
  uint32_t *px = malloc((size_t)w * h * 4);
  for (int y = 0; px && y < h; y++) {
    const unsigned char *line = raw + (size_t)y * (stride + 1) + 1;
    for (int x = 0; x < w; x++) {
      const unsigned char *p = line + (size_t)x * bpp;
      unsigned v[4];
      if (packed) {
        unsigned mask = (1u << depth) - 1, bit = (unsigned)x * (unsigned)depth;
        v[0] = (unsigned)(line[bit / 8] >> (8 - depth - bit % 8)) & mask;
        if (type == 0)
          v[0] = v[0] * 255 / mask;
      } else
        for (int k = 0; k < channels; k++)
          v[k] = p[k * bytes]; // a 16-bit sample's high byte
      uint32_t argb;
      if (type == 3)
        argb = palette[v[0]];
      else if (type == 0)
        argb = 0xFF000000u | v[0] << 16 | v[0] << 8 | v[0];
      else if (type == 4)
        argb = v[1] << 24 | v[0] << 16 | v[0] << 8 | v[0];
      else if (type == 2)
        argb = 0xFF000000u | v[0] << 16 | v[1] << 8 | v[2];
      else
        argb = v[3] << 24 | v[0] << 16 | v[1] << 8 | v[2];
      px[(size_t)y * w + x] = argb;
    }
  }
  free(raw);
  *outW = w;
  *outH = h;
  return px;
}

/* Catmull-Rom, a soft enough curve to shrink a box without its lines breaking up and to enlarge a small one smoothly. */
static float cubic(float x) {
  x = fabsf(x);
  return x < 1 ? (1.5f * x - 2.5f) * x * x + 1 : x < 2 ? ((-0.5f * x + 2.5f) * x - 4) * x + 2 : 0;
}
/* One axis of cover_scale: for each of [n] pixels over [from, from + side) of a line [len] long, where its weights start
 * and the weights ([taps] of them). */
static int axis(int n, float from, float side, int taps, int *first, float *weight) {
  const float ratio = side / n, wide = ratio > 1 ? ratio : 1;
  for (int i = 0; i < n; i++) {
    const float at = from + (i + 0.5f) * ratio - 0.5f;
    float sum = 0;
    first[i] = (int)ceilf(at - 2 * wide);
    for (int k = 0; k < taps; k++)
      sum += weight[i * taps + k] = cubic((first[i] + k - at) / wide);
    for (int k = 0; k < taps; k++)
      weight[i * taps + k] /= sum;
  }
  return n;
}
bool cover_scale(const uint32_t *px, int w, int h, float x0, float y0, float side, uint32_t *out, int n) {
  if (n <= 0 || side <= 0 || w <= 0 || h <= 0)
    return false;
  const float ratio = side / n;
  const int taps = (int)ceilf(4 * (ratio > 1 ? ratio : 1)) + 1;
  // Beside the picture is see-through where the square is wider than it, its own edge pixel where it is cut.
  const bool padX = x0 < -0.5f || x0 + side > w + 0.5f, padY = y0 < -0.5f || y0 + side > h + 0.5f;
  int *fx = malloc(sizeof *fx * (size_t)n * 2), *fy = fx ? fx + n : NULL;
  float *wx = malloc(sizeof *wx * (size_t)n * (size_t)taps * 2), *wy = wx ? wx + (size_t)n * taps : NULL;
  float *mid = malloc(sizeof *mid * (size_t)h * (size_t)n * 4); // the lines squeezed, their colours times their alpha
  const bool ok = fx && wx && mid;
  if (ok) {
    axis(n, x0, side, taps, fx, wx);
    axis(n, y0, side, taps, fy, wy);
    for (int y = 0; y < h; y++)
      for (int x = 0; x < n; x++) {
        float a = 0, r = 0, g = 0, b = 0;
        for (int k = 0; k < taps; k++) {
          int sx = fx[x] + k;
          if (sx < 0 || sx >= w) {
            if (padX)
              continue;
            sx = sx < 0 ? 0 : w - 1;
          }
          const uint32_t p = px[(size_t)y * w + sx];
          const float al = (p >> 24) * wx[x * taps + k];
          a += al, r += al * (p >> 16 & 0xFF), g += al * (p >> 8 & 0xFF), b += al * (p & 0xFF);
        }
        float *m = mid + ((size_t)y * n + x) * 4;
        m[0] = a, m[1] = r, m[2] = g, m[3] = b;
      }
    for (int y = 0; y < n; y++)
      for (int x = 0; x < n; x++) {
        float v[4] = {0};
        for (int k = 0; k < taps; k++) {
          int sy = fy[y] + k;
          if (sy < 0 || sy >= h) {
            if (padY)
              continue;
            sy = sy < 0 ? 0 : h - 1;
          }
          const float *m = mid + ((size_t)sy * n + x) * 4;
          for (int c = 0; c < 4; c++)
            v[c] += m[c] * wy[y * taps + k];
        }
        uint32_t p = 0;
        if (v[0] > 0.5f) {
          p = (uint32_t)(v[0] >= 255 ? 255 : v[0] + 0.5f) << 24;
          for (int c = 1; c < 4; c++) {
            const float q = v[c] / v[0];
            p |= (uint32_t)(q <= 0 ? 0 : q >= 255 ? 255 : q + 0.5f) << (24 - 8 * c);
          }
        }
        out[(size_t)y * n + x] = p;
      }
  }
  free(fx), free(wx), free(mid);
  return ok;
}

bool cover_png_square(const char *path, int size, uint32_t *out, bool fit) {
  int w, h;
  uint32_t *px = cover_png_read(path, &w, &h);
  if (!px)
    return false;
  // The middle square (the box's sides cut evenly), or with [fit] the whole picture inside one.
  const int side = fit ? (w > h ? w : h) : (w < h ? w : h);
  const bool ok = cover_scale(px, w, h, (w - side) / 2.f, (h - side) / 2.f, (float)side, out, size);
  free(px);
  return ok;
}
