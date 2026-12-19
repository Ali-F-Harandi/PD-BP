/* Test runs from a file (test_runs.h). */
#include "test_runs.h"

#include "pd_fs.h"

#include <ctype.h>
#include <limits.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/stat.h>

#ifndef PATH_MAX
#define PATH_MAX 4096
#endif
#define MAX_RUNS 64
#define MAX_SHOTS 32
#define MAX_ENV 8

struct run {
  char name[64], game[PATH_MAX], keys[1024], rstick[256];
  int frames, shots[MAX_SHOTS], shotN;
  char env[MAX_ENV][160];
  int envN;
};

static struct {
  bool active;
  char dir[PATH_MAX + 80], progress[PATH_MAX + 32], name[64];
  int shots[MAX_SHOTS], shotN, frame, frames;
  FILE *timing;
  double coreSum, workSum, workWorst;
  int late;
} cur;

static void set_env(const char *name, const char *value) {
#ifdef _WIN32
  _putenv_s(name, value);
#else
  setenv(name, value, 1);
#endif
}

/* src into dst, cut to fit, always ended. */
static void copy_text(char *dst, size_t size, const char *src) {
  size_t n = strlen(src);
  if (n >= size)
    n = size - 1;
  memcpy(dst, src, n);
  dst[n] = 0;
}

static char *trim(char *s) {
  while (isspace((unsigned char)*s))
    s++;
  size_t n = strlen(s);
  while (n && isspace((unsigned char)s[n - 1]))
    s[--n] = 0;
  return s;
}

static bool name_ok(const char *s) {
  if (!*s)
    return false;
  for (; *s; s++)
    if (!isalnum((unsigned char)*s) && *s != '-' && *s != '_')
      return false;
  return true;
}

/* The runs in the file, in order; false when there is no file. */
static bool read_runs(const char *dataDir, struct run *runs, int *n) {
  char path[PATH_MAX + 32];
  snprintf(path, sizeof path, "%s/test-runs.txt", dataDir);
  FILE *f = fopen(path, "r");
  if (!f)
    return false;
  *n = 0;
  char line[1200];
  struct run *r = NULL;
  while (fgets(line, sizeof line, f)) {
    char *s = trim(line);
    if (!*s || *s == '#')
      continue;
    char *value = s;
    while (*value && !isspace((unsigned char)*value))
      value++;
    if (*value)
      *value++ = 0;
    value = trim(value);
    if (!strcmp(s, "run")) {
      if (*n >= MAX_RUNS || !name_ok(value)) {
        fprintf(stderr, "test runs: skipped a run named \"%s\" (letters, digits, - and _ only)\n", value);
        r = NULL;
        continue;
      }
      r = &runs[(*n)++];
      memset(r, 0, sizeof *r);
      copy_text(r->name, sizeof r->name, value);
      r->frames = 600;
    } else if (!r) {
      continue; // a line before any run
    } else if (!strcmp(s, "game")) {
      copy_text(r->game, sizeof r->game, value);
    } else if (!strcmp(s, "frames")) {
      r->frames = atoi(value) > 0 ? atoi(value) : r->frames;
    } else if (!strcmp(s, "shots")) {
      for (char *t = strtok(value, ", "); t && r->shotN < MAX_SHOTS; t = strtok(NULL, ", "))
        if (atoi(t) > 0)
          r->shots[r->shotN++] = atoi(t);
    } else if (!strcmp(s, "keys")) {
      copy_text(r->keys, sizeof r->keys, value);
    } else if (!strcmp(s, "rstick")) {
      copy_text(r->rstick, sizeof r->rstick, value);
    } else if (!strcmp(s, "env")) {
      if (r->envN < MAX_ENV && strchr(value, '=') && value[0] != '=')
        copy_text(r->env[r->envN++], sizeof r->env[0], value);
    }
  }
  fclose(f);
  return true;
}

/* What progress.txt says of a run: 0 never started, 1 started and not ended, 2 ended. */
static int run_state(const char *progress, const char *name) {
  FILE *f = fopen(progress, "r");
  if (!f)
    return 0;
  int state = 0;
  char line[256], word[16], who[64];
  while (fgets(line, sizeof line, f))
    if (sscanf(line, "%15s %63s", word, who) == 2 && !strcmp(who, name))
      state = !strcmp(word, "STARTED") ? 1 : 2;
  fclose(f);
  return state;
}

static void progress_line(const char *progress, const char *word, const char *name, const char *more) {
  FILE *f = fopen(progress, "a");
  if (!f)
    return;
  fprintf(f, "%s %s%s%s\n", word, name, more && *more ? " " : "", more ? more : "");
  fclose(f);
}

/* The first run not yet ended (one that started and never ended is marked CRASHED first): its index, else -1. */
static int next_run(const char *dataDir, const struct run *runs, int n, const char *progress) {
  for (int i = 0; i < n; i++) {
    const int state = run_state(progress, runs[i].name);
    if (state == 1) {
      progress_line(progress, "CRASHED", runs[i].name, "(started, never ended: skipped)");
      continue;
    }
    if (state == 0)
      return i;
  }
  (void)dataDir;
  return -1;
}

static void finish_file(const char *dataDir) {
  char from[PATH_MAX + 32], to[PATH_MAX + 32];
  snprintf(from, sizeof from, "%s/test-runs.txt", dataDir);
  snprintf(to, sizeof to, "%s/test-runs-done.txt", dataDir);
  remove(to); // a card won't rename onto a file
  rename(from, to);
}

bool pd_test_run_start(const char *dataDir, const char *romsDir, char *game, size_t gameSize, int *frames) {
  static struct run runs[MAX_RUNS];
  int n = 0;
  if (!read_runs(dataDir, runs, &n))
    return false;
  char results[PATH_MAX + 16];
  snprintf(results, sizeof results, "%s/test-results", dataDir);
  pd_mkdir(results);
  snprintf(cur.progress, sizeof cur.progress, "%s/progress.txt", results);
  const int i = next_run(dataDir, runs, n, cur.progress);
  if (i < 0) {
    finish_file(dataDir);
    fprintf(stderr, "test runs: all done, test-runs.txt is now test-runs-done.txt\n");
    return false;
  }
  const struct run *r = &runs[i];
  // The game: a path as given, else a file in the roms folder.
  struct stat st;
  if (stat(r->game, &st) == 0 || !romsDir)
    snprintf(game, gameSize, "%s", r->game);
  else
    snprintf(game, gameSize, "%s/%s", romsDir, r->game);
  copy_text(cur.name, sizeof cur.name, r->name);
  snprintf(cur.dir, sizeof cur.dir, "%s/%s", results, cur.name);
  pd_mkdir(cur.dir);
  // The run's log in its folder from the first line, so a crash keeps what it wrote.
  char path[PATH_MAX + 128];
  snprintf(path, sizeof path, "%s/log.txt", cur.dir);
  if (!freopen(path, "w", stderr))
    fprintf(stderr, "test runs: no log in %s\n", cur.dir);
  setvbuf(stderr, NULL, _IONBF, 0);
  fprintf(stderr, "test run %s: %s, %d frames\n", r->name, game, r->frames);
  set_env("POCKET_KEYS", r->keys);
  set_env("POCKET_RSTICK", r->rstick);
  for (int e = 0; e < r->envN; e++) {
    char name[160];
    copy_text(name, sizeof name, r->env[e]);
    char *eq = strchr(name, '=');
    *eq = 0;
    set_env(name, eq + 1);
    fprintf(stderr, "test run: %s=%s\n", name, eq + 1);
  }
  snprintf(path, sizeof path, "%s/timing.csv", cur.dir);
  cur.timing = fopen(path, "w");
  if (cur.timing)
    fprintf(cur.timing, "frame,core_ms,frame_ms\n");
  memcpy(cur.shots, r->shots, sizeof cur.shots);
  cur.shotN = r->shotN;
  cur.frame = 0;
  cur.frames = r->frames;
  cur.coreSum = cur.workSum = cur.workWorst = 0;
  cur.late = 0;
  cur.active = true;
  progress_line(cur.progress, "STARTED", r->name, NULL);
  *frames = r->frames;
  return true;
}

bool pd_test_run_active(void) { return cur.active; }

bool pd_test_run_shot(int frame, char *path, size_t size) {
  if (!cur.active)
    return false;
  for (int i = 0; i < cur.shotN; i++)
    if (cur.shots[i] == frame) {
      snprintf(path, size, "%s/shot-%d.png", cur.dir, frame);
      return true;
    }
  return false;
}

void pd_test_run_frame(double coreMs, double workMs) {
  if (!cur.active)
    return;
  cur.frame++;
  cur.coreSum += coreMs;
  cur.workSum += workMs;
  if (workMs > cur.workWorst)
    cur.workWorst = workMs;
  cur.late += workMs > 1000.0 / 60.0;
  if (cur.timing)
    fprintf(cur.timing, "%d,%.2f,%.2f\n", cur.frame, coreMs, workMs);
}

void pd_test_run_end(bool ok) {
  if (!cur.active)
    return;
  cur.active = false;
  if (cur.timing)
    fclose(cur.timing);
  cur.timing = NULL;
  const int n = cur.frame > 0 ? cur.frame : 1;
  char summary[256];
  snprintf(summary, sizeof summary, "%s: %d of %d frames, core %.2f ms avg, frame %.2f ms avg / %.2f worst, %d over 16.7 ms",
           ok ? "OK" : "FAILED", cur.frame, cur.frames, cur.coreSum / n, cur.workSum / n, cur.workWorst, cur.late);
  char path[PATH_MAX + 128];
  snprintf(path, sizeof path, "%s/summary.txt", cur.dir);
  FILE *f = fopen(path, "w");
  if (f) {
    fprintf(f, "%s\n", summary);
    fclose(f);
  }
  fprintf(stderr, "test run %s: %s\n", cur.name, summary);
  progress_line(cur.progress, "ENDED", cur.name, summary);
}

bool pd_test_runs_left(const char *dataDir) {
  static struct run runs[MAX_RUNS];
  int n = 0;
  if (!read_runs(dataDir, runs, &n))
    return false;
  char progress[PATH_MAX + 32];
  snprintf(progress, sizeof progress, "%s/test-results/progress.txt", dataDir);
  for (int i = 0; i < n; i++)
    if (run_state(progress, runs[i].name) == 0)
      return true;
  return false;
}
