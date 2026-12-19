/* CHEATS on armGBA: armGBA's own engine (third_party/armgba/src/cheats.c) over the same .cheats file the mGBA build
 * reads. mGBA's file has `# name` introducing a cheat, `!disabled` before one to leave it off, `!reset` / directive lines,
 * and the codes. armGBA's cheatsAdd takes one cheat's codes at a time, so this walks the file and hands over the enabled
 * cheats in order (a master code still comes before the codes it unlocks). GPL-3.0, see ../NOTICE. */
#include "core.h" /* armGBA's libretro glue: extern struct GBA *gba */
#include "gba.h"
#include "cheats.h"
#include "pd_agba_cheats.h"

#include <ctype.h>
#include <stdbool.h>
#include <stdio.h>
#include <string.h>

static struct CheatSet pdCheats;
static bool pdCheatsReady;
static bool pdCheatsActive;

static char *trim(char *s) {
  while (isspace((unsigned char)*s))
    s++;
  char *end = s + strlen(s);
  while (end > s && isspace((unsigned char)end[-1]))
    *--end = 0;
  return s;
}

static void flush(char *code, bool enabled) {
  if (enabled && code[0])
    cheatsAdd(&pdCheats, code);
  code[0] = 0;
}

void pd_agba_cheats_clear(void) {
  if (!pdCheatsReady)
    return;
  if (gba)
    cheatsClear(&pdCheats, gba);
  else
    cheatsClear(&pdCheats, NULL);
  pdCheatsActive = false;
}

void pd_agba_cheats_apply(const char *text) {
  if (!pdCheatsReady) {
    cheatsInit(&pdCheats);
    pdCheatsReady = true;
  }
  pd_agba_cheats_clear();
  if (!text || !*text)
    return;

  char code[4096];
  code[0] = 0;
  bool nextDisabled = false, inCheat = false, enabled = true;
  const char *p = text;
  while (*p) {
    const char *nl = strchr(p, '\n');
    size_t n = nl ? (size_t)(nl - p) : strlen(p);
    if (n >= sizeof code)
      n = sizeof code - 1;
    char line[4096];
    memcpy(line, p, n);
    line[n] = 0;
    char *s = trim(line);
    if (*s == '#') {
      flush(code, enabled);
      inCheat = true;
      enabled = !nextDisabled;
      nextDisabled = false;
    } else if (*s == '!') {
      if (!strcasecmp(s + 1, "disabled"))
        nextDisabled = true;
      /* !reset and the directives (GSAv1, PARv3, ...) change how the next cheat is read; armGBA's
       * autodetect reads the codes themselves, so they are skipped. */
    } else if (*s) {
      if (!inCheat) {
        inCheat = true;
        enabled = !nextDisabled;
        nextDisabled = false;
      }
      if (enabled) {
        size_t have = strlen(code);
        size_t add = strlen(s);
        if (have + add + 2 < sizeof code) {
          if (have)
            code[have++] = '\n';
          memcpy(code + have, s, add + 1);
        }
      }
    }
    if (!nl)
      break;
    p = nl + 1;
  }
  flush(code, enabled);
  pdCheatsActive = true;
}

void pd_agba_cheats_frame(void) {
  if (pdCheatsActive && gba)
    cheatsApply(&pdCheats, gba);
}
