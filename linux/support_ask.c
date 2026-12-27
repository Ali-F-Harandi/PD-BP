#include "support_ask.h"

#include <SDL.h>
#include <limits.h>
#include <stdio.h>
#include <string.h>

#include "pd_fs.h"
#include "pd_support.h"

#ifndef PATH_MAX
#define PATH_MAX 4096
#endif

static struct pd_support s;
static char file[PATH_MAX];
static bool changed; // play that isn't in the file yet

static void save(void) {
  char tmp[PATH_MAX + 8], text[160];
  if (!file[0])
    return;
  snprintf(tmp, sizeof tmp, "%s.tmp", file);
  FILE *f = fopen(tmp, "w");
  if (!f)
    return;
  const int n = pd_support_write(&s, text, sizeof text);
  bool ok = fwrite(text, 1, (size_t)n, f) == (size_t)n;
  ok = fclose(f) == 0 && ok;
  if (ok && pd_rename(tmp, file) == 0)
    changed = false;
  else
    remove(tmp);
}

void support_open(const char *dataDir) {
  char line[96];
  pd_support_init(&s);
  if ((size_t)snprintf(file, sizeof file, "%s/support.txt", dataDir) >= sizeof file) {
    file[0] = 0;
    return;
  }
#ifdef PD_SWITCH
  pd_rename_recover(file);
#endif
  FILE *f = fopen(file, "r");
  while (f && fgets(line, sizeof line, f))
    pd_support_read(&s, line);
  if (f)
    fclose(f);
}

bool support_due(void) { return file[0] && pd_support_due(&s); }

void support_answer(int answer) {
  pd_support_answer(&s, answer);
  save();
}

void support_tick(bool playing) {
  const int64_t before = s.played;
  const bool time = pd_support_tick(&s, (int64_t)SDL_GetTicks(), playing);
  changed |= s.played != before;
  if (time)
    save();
}

void support_stop(void) {
  pd_support_stop(&s);
  if (changed)
    save();
}
