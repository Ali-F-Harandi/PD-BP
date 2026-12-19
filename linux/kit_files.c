#include "kit_files.h"

#include <dirent.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <strings.h>

#include "pd_romart.h"
#include "puff.h"

/* The app's KitLimits. */
#define PACKAGE_BYTES (2u * 1024 * 1024)
#define PACKAGE_ENTRIES 16
#define KITS_MAX 200

static unsigned u16(const uint8_t *p) { return p[0] | (unsigned)p[1] << 8; }
static uint32_t u32(const uint8_t *p) { return u16(p) | (uint32_t)u16(p + 2) << 16; }

/* kit.toml out of the zip in [z]: found through the central directory, stored or deflated, its size and CRC32 checked. */
static char *toml_in(const uint8_t *z, size_t n, size_t *len, char *why) {
  snprintf(why, 256, "It isn't a game kit");
  size_t end = n < 22 ? 0 : n - 22;
  if (n < 22)
    return NULL;
  while (end && end + 22 + 65535 > n && u32(z + end) != 0x06054B50u)
    end--;
  if (u32(z + end) != 0x06054B50u)
    return NULL;
  unsigned entries = u16(z + end + 10);
  size_t at = u32(z + end + 16);
  if (entries > PACKAGE_ENTRIES) {
    snprintf(why, 256, "The kit has too many files");
    return NULL;
  }
  for (unsigned i = 0; i < entries; i++) {
    if (at > n || n - at < 46 || u32(z + at) != 0x02014B50u)
      return NULL;
    const uint8_t *e = z + at;
    unsigned flags = u16(e + 8), method = u16(e + 10), nameLen = u16(e + 28);
    uint32_t crc = u32(e + 16), packed = u32(e + 20), size = u32(e + 24), local = u32(e + 42);
    if (n - at - 46 < nameLen)
      return NULL;
    at += 46u + nameLen + u16(e + 30) + u16(e + 32);
    if (nameLen != 8 || memcmp(e + 46, "kit.toml", 8))
      continue;
    if ((flags & 1) || (method != 0 && method != 8) || size > PD_KIT_TOML_MAX) {
      snprintf(why, 256, size > PD_KIT_TOML_MAX ? "The kit's file is too big" : "The kit is packed in a way this version can't read");
      return NULL;
    }
    if (local > n || n - local < 30 || u32(z + local) != 0x04034B50u)
      return NULL;
    size_t data = (size_t)local + 30 + u16(z + local + 26) + u16(z + local + 28);
    if (data > n || packed > n - data)
      return NULL;
    char *out = malloc((size_t)size + 1);
    if (!out)
      return NULL;
    unsigned long got = size, used = packed;
    bool ok = method == 0 ? packed == size : size && puff((unsigned char *)out, &got, z + data, &used) == 0 && got == size;
    if (ok && method == 0)
      memcpy(out, z + data, size);
    if (!ok || pd_crc32((const uint8_t *)out, size) != crc) {
      snprintf(why, 256, "The kit's file is damaged");
      free(out);
      return NULL;
    }
    out[size] = 0;
    *len = size;
    *why = 0;
    return out;
  }
  return NULL;
}

char *pd_kit_file_toml(const char *path, size_t *len, char *why) {
  FILE *f = fopen(path, "rb");
  snprintf(why, 256, "It couldn't be read");
  if (!f)
    return NULL;
  uint8_t *z = malloc(PACKAGE_BYTES + 1);
  size_t n = z ? fread(z, 1, PACKAGE_BYTES + 1, f) : 0;
  fclose(f);
  char *toml = NULL;
  if (n > PACKAGE_BYTES)
    snprintf(why, 256, "The kit is too big");
  else if (n)
    toml = toml_in(z, n, len, why);
  free(z);
  return toml;
}

static bool is_kit(const char *name) {
  size_t n = strlen(name);
  return *name != '.' && n > 6 && !strcasecmp(name + n - 6, ".pdkit");
}

struct pd_kit *pd_kit_files_find(const char *const *dirs, int count, const struct pd_kit_rom *r, char *why, bool *own) {
  struct pd_kit *best = NULL;
  int seen = 0;
  *why = 0;
  *own = false;
  for (int i = 0; i < count; i++) {
    DIR *d = dirs[i] && *dirs[i] ? opendir(dirs[i]) : NULL;
    const struct dirent *e;
    while (d && (e = readdir(d)) && seen < KITS_MAX) {
      if (!is_kit(e->d_name))
        continue;
      seen++;
      char path[2048], reason[256], named[260] = "";
      size_t len = 0;
      if ((size_t)snprintf(path, sizeof path, "%s/%s", dirs[i], e->d_name) >= sizeof path)
        continue;
      char *toml = pd_kit_file_toml(path, &len, reason);
      struct pd_kit *k = toml ? pd_kit_read(toml, len, r, reason, named) : NULL;
      free(toml);
      if (*reason) {
        fprintf(stderr, "pokedaisy: game kit %s: %s\n", e->d_name, reason);
        if (!*why || (*named && !*own))
          snprintf(why, 600, "%.250s: %.255s", *named ? named : e->d_name, reason);
        *own |= *named != 0;
      }
      if (k && best && k->version <= best->version) {
        pd_kit_free(k);
      } else if (k) {
        pd_kit_free(best);
        best = k;
      }
    }
    if (d)
      closedir(d);
  }
  return best;
}
