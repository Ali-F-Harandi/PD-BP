// See update_files.h.
#include "update_files.h"

#include <dirent.h>
#include <limits.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <strings.h>
#include <sys/stat.h>
#include <unistd.h>

#include "pd_fs.h"

#ifndef PATH_MAX
#define PATH_MAX 4096
#endif

#define MAX_ENTRIES 128 // a package has some twenty

static bool join(char out[PATH_MAX], const char *dir, const char *name) { return snprintf(out, PATH_MAX, "%s/%s", dir, name) < PATH_MAX; }

static bool there(const char *path) {
#ifdef _WIN32
  struct stat s;
  return !stat(path, &s);
#else
  struct stat s;
  return !lstat(path, &s); // a link itself, whatever it points at
#endif
}
static bool is_folder(const char *path) {
  struct stat s;
#ifdef _WIN32
  return !stat(path, &s) && S_ISDIR(s.st_mode);
#else
  return !lstat(path, &s) && S_ISDIR(s.st_mode);
#endif
}

static bool dots(const char *n) { return !strcmp(n, ".") || !strcmp(n, ".."); }

// [dir]'s entries, malloc'd each; -1 = unreadable, or more than a package has.
static int entries(const char *dir, char *names[MAX_ENTRIES]) {
  DIR *d = opendir(dir);
  int n = 0;
  if (!d)
    return -1;
  for (struct dirent *e; n >= 0 && (e = readdir(d));) {
    if (dots(e->d_name))
      continue;
    names[n < MAX_ENTRIES ? n : 0] = n < MAX_ENTRIES ? strdup(e->d_name) : names[0];
    n = n < MAX_ENTRIES && names[n] ? n + 1 : -1;
  }
  closedir(d);
  return n;
}

void update_clear(const char *dir) {
  if (!is_folder(dir)) {
    remove(dir);
    return;
  }
  // Read again after each round: deleting while a folder is being read may skip entries on some drives.
  for (int round = 0; round < 64; round++) {
    DIR *d = opendir(dir);
    int gone = 0;
    if (!d)
      return;
    for (struct dirent *e; (e = readdir(d));) {
      char path[PATH_MAX];
      if (dots(e->d_name) || !join(path, dir, e->d_name))
        continue;
      update_clear(path);
      gone += !there(path);
    }
    closedir(d);
    if (!gone)
      break;
  }
  rmdir(dir);
}

bool update_only_folder(const char *dir, char *out, size_t size) {
  char *names[MAX_ENTRIES] = {0}, path[PATH_MAX];
  const int n = entries(dir, names);
  const bool ok = n == 1 && join(path, dir, names[0]) && is_folder(path) && snprintf(out, size, "%s", names[0]) < (int)size;
  for (int i = 0; i < n; i++)
    free(names[i]);
  return ok;
}

// The marker's lines: "r <name>" a file that was there, "a <name>" a new one.
static bool mark(const char *stage, char *const *names, int n, const char *to) {
  char path[PATH_MAX], at[PATH_MAX];
  if (!join(path, stage, "swapping"))
    return false;
  FILE *f = fopen(path, "wb");
  bool ok = f != NULL;
  for (int i = 0; ok && i < n; i++)
    ok = join(at, to, names[i]) && fprintf(f, "%c %s\n", there(at) ? 'r' : 'a', names[i]) > 0;
  ok = ok && !fflush(f) && !fsync(fileno(f));
  if (f)
    ok = !fclose(f) && ok;
  return ok;
}

// Everything the marker names as it was before; what had been put in place goes to undone/.
static bool undo(const char *stage, const char *to) {
  char path[PATH_MAX], line[512], old[PATH_MAX], undone[PATH_MAX], aside[PATH_MAX], at[PATH_MAX], was[PATH_MAX];
  if (!join(path, stage, "swapping") || !join(old, stage, "old") || !join(undone, stage, "undone"))
    return false;
  FILE *f = fopen(path, "rb");
  if (!f)
    return false;
  pd_mkdir(undone);
  bool ok = true;
  while (fgets(line, sizeof line, f)) {
    line[strcspn(line, "\r\n")] = 0;
    const char *name = line + 2;
    if (strlen(line) < 3 || line[1] != ' ' || dots(name) || strpbrk(name, "/\\") || !join(at, to, name) || !join(was, old, name) ||
        !join(aside, undone, name))
      continue; // a line cut off with the rest: nothing was moved before the marker was whole
    const bool kept = there(was);
    if (!kept && line[0] == 'r')
      continue; // not reached: still the old one
    if (there(at) && (kept || line[0] == 'a'))
      ok = !rename(at, aside) && ok;
    if (kept)
      ok = !rename(was, at) && ok;
  }
  fclose(f);
  if (ok)
    remove(path); // still there otherwise: the next start tries again
  return ok;
}

static bool second_name(const char *path, const char *as) {
#ifdef _WIN32
  (void)path, (void)as;
  return false; // Windows won't put a file over a program that runs
#else
  return !is_folder(path) && !link(path, as);
#endif
}

bool update_swap(const char *stage, const char *from, const char *to, const char *last) {
  char *names[MAX_ENTRIES] = {0}, old[PATH_MAX], src[PATH_MAX], dst[PATH_MAX], was[PATH_MAX], marker[PATH_MAX];
  const int n = entries(from, names);
  int program = -1;
  bool ok = n > 0 && join(old, stage, "old") && join(marker, stage, "swapping");
  for (int i = 0; ok && i < n; i++) {
    ok = strcasecmp(names[i], "DATA") != 0;
    if (!strcmp(names[i], last))
      program = i;
  }
  ok = ok && program >= 0;
  if (ok) {
    char *t = names[program];
    names[program] = names[n - 1];
    names[n - 1] = t;
    update_clear(old);
    pd_mkdir(old);
    ok = is_folder(old) && mark(stage, names, n, to);
    bool moved = ok;
    for (int i = 0; moved && i < n; i++) {
      moved = join(src, from, names[i]) && join(dst, to, names[i]) && join(was, old, names[i]);
      // A file keeps its name until the new one takes it in one step, where the drive can hold it under two (not a FAT card).
      if (moved && there(dst) && !second_name(dst, was))
        moved = !rename(dst, was);
      moved = moved && !rename(src, dst);
    }
    if (ok && !moved)
      undo(stage, to);
    else if (ok)
      moved = !remove(marker);
    ok = ok && moved;
  }
  for (int i = 0; i < n; i++)
    free(names[i]);
  return ok;
}

bool update_recover(const char *stage, const char *to) {
  char marker[PATH_MAX];
  if (!is_folder(stage) || !join(marker, stage, "swapping"))
    return false;
  if (there(marker)) {
    const bool undone = undo(stage, to);
    if (!undone)
      return false; // old/ holds the only copy of something: kept
    update_clear(stage);
    return true;
  }
  update_clear(stage);
  return false;
}
