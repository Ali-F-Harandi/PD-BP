/* An R4-style cheat database (usrcheat.dat, the one most DS players have), read for one game: the desktop CHEATS'
 * IMPORT FILE takes only that game's codes, every one OFF, its folders kept in the names ("Money: Max money"), as the
 * app's CHEATS do (shared-ui's UsrCheat.kt, whose reading this follows). The file is the player's own; nothing of it is
 * bundled. Header only (no build file names it): library.c and test_usrcheat.c include it.
 *
 * The format (as DeSmuME's cheat exporter reads it): "R4 CheatCode" at 0; from 0x100 an index of 16-byte entries (the
 * cart's 4-letter game code, a CRC, a u32 offset, 4 bytes more; a zero offset ends it); at an entry's offset the game's
 * title (NUL-ended, padded to 4), a u32 whose low 28 bits count the entries, 8 u32 more (the database's master codes),
 * then the entries. A folder is a u32 with 0x10000000 set (its entry count in the low 24 bits), its name and note
 * (NUL-ended, padded to 4), then its cheats; a cheat is a u32 (the words of the record after it, low 24 bits), its name
 * and note, padded to 4, a u32 word count, then the code words in pairs. */
#ifndef PD_USRCHEAT_H
#define PD_USRCHEAT_H

#include <stdbool.h>
#include <stddef.h>
#include <stdint.h>
#include <stdio.h>
#include <string.h>

/* One cheat: its name ("Folder: name", cut to fit) and its code, "XXXXXXXX YYYYYYYY" lines joined by '\n'. Return false
 * to stop. */
typedef bool (*pd_usrcheat_fn)(void *ctx, const char *name, const char *code);

static inline uint32_t pd_usrcheat_u32(const uint8_t *b, size_t at) {
  return (uint32_t)b[at] | (uint32_t)b[at + 1] << 8 | (uint32_t)b[at + 2] << 16 | (uint32_t)b[at + 3] << 24;
}
static inline size_t pd_usrcheat_len(const uint8_t *b, size_t n, size_t at) {
  size_t k = 0;
  while (at + k < n && b[at + k])
    k++;
  return k;
}
static inline size_t pd_usrcheat_align(size_t n) { return (n + 3) & ~(size_t)3; }

static inline bool pd_usrcheat_looks(const uint8_t *db, size_t n) { return n >= 12 && !memcmp(db, "R4 CheatCode", 12); }

/* [db]'s cheats for the cart with game code [code] ("IPKE"), each handed to [fn]; [codeCap] is the longest code
 * the caller keeps (a longer one is left out, never cut: half a code would write the wrong memory). Returns how many
 * were handed over, -1 when [db] isn't a cheat database. */
static inline int pd_usrcheat_read(const uint8_t *db, size_t n, const char *code, size_t codeCap, pd_usrcheat_fn fn,
                                   void *ctx) {
  if (!pd_usrcheat_looks(db, n) || !code || strlen(code) != 4)
    return -1;
  size_t start = 0;
  for (size_t at = 0x100; at + 16 <= n; at += 16) {
    uint32_t off = pd_usrcheat_u32(db, at + 8);
    if (!off)
      break;
    if (!memcmp(db + at, code, 4) && off < n) {
      start = off;
      break;
    }
  }
  if (!start)
    return 0;
  size_t at = pd_usrcheat_align(start + pd_usrcheat_len(db, n, start) + 1);
  if (at + 4 > n)
    return 0;
  uint32_t count = pd_usrcheat_u32(db, at) & 0x0FFFFFFFu;
  at += 4 * 9;
  int given = 0;
  char name[160], folder[96], text[8192];
  for (uint32_t seen = 0; seen < count && at + 4 <= n;) {
    uint32_t inFolder = 1, head = pd_usrcheat_u32(db, at);
    folder[0] = 0;
    if ((head & 0xF0000000u) == 0x10000000u) {
      inFolder = head & 0x00FFFFFFu;
      size_t nameAt = at + 4, len = pd_usrcheat_len(db, n, nameAt);
      snprintf(folder, sizeof folder, "%.*s", (int)(len < sizeof folder ? len : sizeof folder - 1), (const char *)db + nameAt);
      size_t note = nameAt + len + 1;
      at = pd_usrcheat_align(note + pd_usrcheat_len(db, n, note) + 1);
      seen++;
    }
    for (uint32_t k = 0; k < inFolder; k++) {
      if (at + 4 > n)
        return given;
      uint32_t size = pd_usrcheat_u32(db, at) & 0x00FFFFFFu;
      size_t nameAt = at + 4, len = pd_usrcheat_len(db, n, nameAt);
      size_t noteAt = nameAt + len + 1;
      size_t data = pd_usrcheat_align(noteAt + pd_usrcheat_len(db, n, noteAt) + 1);
      if (data + 4 <= n) {
        uint32_t words = pd_usrcheat_u32(db, data);
        data += 4;
        size_t used = 0;
        bool fits = true;
        text[0] = 0;
        for (uint32_t i = 0; i + 1 < words && data + (size_t)(i + 2) * 4 <= n; i += 2) {
          if (used + 19 > codeCap || used + 19 > sizeof text) {
            fits = false;
            break;
          }
          used += (size_t)snprintf(text + used, sizeof text - used, "%s%08X %08X", used ? "\n" : "",
                                   (unsigned)pd_usrcheat_u32(db, data + (size_t)i * 4),
                                   (unsigned)pd_usrcheat_u32(db, data + (size_t)(i + 1) * 4));
        }
        int nl = (int)(len < 120 ? len : 120);
        if (folder[0])
          snprintf(name, sizeof name, "%s: %.*s", folder, nl, (const char *)db + nameAt);
        else
          snprintf(name, sizeof name, "%.*s", nl, (const char *)db + nameAt);
        char *s = name; // trimmed; an empty one is CHEAT
        while (*s == ' ')
          s++;
        size_t e = strlen(s);
        while (e && s[e - 1] == ' ')
          s[--e] = 0;
        if (fits && used) {
          given++;
          if (!fn(ctx, *s ? s : "CHEAT", text))
            return given;
        }
      }
      seen++;
      at += ((size_t)size + 1) * 4;
    }
  }
  return given;
}

#endif
