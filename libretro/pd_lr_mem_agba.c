/* The companion's memory reader over armGBA: the same contract as pd_lr_mem.c's, read straight from the machine's
 * arrays so nothing a game could notice happens (a bus read costs cycles and moves the prefetcher). EWRAM, IWRAM and the
 * cartridge are what the companion reads; anything else says no. GPL-3.0, see ../NOTICE. */
#include "core.h"
#include "gba.h"

#include <stdbool.h>
#include <stdint.h>
#include <string.h>

bool pd_lr_read_memory(void *ctx, uint32_t a, void *out, size_t n) {
  (void)ctx;
  if (!gba || !n)
    return false;
  const uint8_t *base;
  size_t size, off;
  switch (a >> 24) {
  case 0x02:
    base = gba->ewram;
    size = SIZE_EWRAM;
    off = (a & 0x00ffffffu) % SIZE_EWRAM;
    break;
  case 0x03:
    base = gba->iwram;
    size = SIZE_IWRAM;
    off = (a & 0x00ffffffu) % SIZE_IWRAM;
    break;
  case 0x08: case 0x09: case 0x0a: case 0x0b: case 0x0c: case 0x0d:
    base = gba->rom;
    size = gba->romSize;
    off = a & 0x01ffffffu;
    break;
  default:
    return false;
  }
  if (!base || off > size || n > size - off)
    return false;
  memcpy(out, base + off, n);
  return true;
}

// EXP SHARE's participants byte: EWRAM / IWRAM straight from the machine's arrays. ROM patches use rom_writes_apply.
bool pd_lr_write_memory(void *ctx, uint32_t a, const void *in, size_t n) {
  (void)ctx;
  if (!gba || !n)
    return false;
  uint8_t *base;
  size_t size, off;
  switch (a >> 24) {
  case 0x02:
    base = gba->ewram;
    size = SIZE_EWRAM;
    off = (a & 0x00ffffffu) % SIZE_EWRAM;
    break;
  case 0x03:
    base = gba->iwram;
    size = SIZE_IWRAM;
    off = (a & 0x00ffffffu) % SIZE_IWRAM;
    break;
  default:
    return false;
  }
  if (!base || off > size || n > size - off)
    return false;
  memcpy(base + off, in, n);
  return true;
}

/* PLAYER LOOK's palettes already loaded (pk_cheats_repalette on mGBA): wherever one of [from] (n of them back to back)
 * sits in EWRAM (the game's palette buffers) or in the OBJ half of palette RAM, [to] goes in its place. A [from] of
 * fewer than three colours is skipped: a black or blank palette's bytes are every empty run of EWRAM. */
static bool palette_real(const uint8_t *pal) {
  uint16_t seen[3];
  int distinct = 0;
  for (int i = 0; i < 16 && distinct < 3; i++) {
    const uint16_t c = (uint16_t)(pal[i * 2] | pal[i * 2 + 1] << 8);
    bool dup = false;
    for (int j = 0; j < distinct; j++)
      dup |= seen[j] == c;
    if (!dup)
      seen[distinct++] = c;
  }
  return distinct >= 3;
}

int pd_agba_repalette(const uint8_t *from, int n, const uint8_t *to) {
  if (!gba || n < 1)
    return 0;
  int swapped = 0;
  uint8_t *ewram = gba->ewram;
  bool real[64]; // asked once each, not at every place in the RAM: that held a handheld up for 65 ms
  if (n > (int)(sizeof real / sizeof *real))
    n = (int)(sizeof real / sizeof *real);
  for (int i = 0; i < n; i++)
    real[i] = palette_real(from + i * 32);
  for (int o = 0; o + 32 <= SIZE_EWRAM; o += 2)
    for (int i = 0; i < n; i++) {
      if (!real[i] || memcmp(ewram + o, from + i * 32, 32))
        continue;
      memcpy(ewram + o, to, 32);
      swapped++;
      o += 30;
      break;
    }
  for (int slot = 16; slot < 32; slot++) {
    const uint8_t *live = (const uint8_t *)gba->palette + slot * 32;
    for (int i = 0; i < n; i++) {
      if (!real[i] || memcmp(live, from + i * 32, 32))
        continue;
      for (int c = 0; c < 16; c++)
        memoryStore16(gba, 0x05000000u + (uint32_t)(slot * 32 + c * 2), (uint16_t)(to[c * 2] | to[c * 2 + 1] << 8), NULL);
      swapped++;
      break;
    }
  }
  return swapped;
}
