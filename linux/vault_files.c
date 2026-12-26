#ifndef _GNU_SOURCE
#define _GNU_SOURCE
#endif
#include "vault_files.h"

#include <dirent.h>
#include <errno.h>
#include <limits.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/stat.h>
#include <time.h>

#include "../3ds/core/pd_vault.h"
#include "pd_fs.h"
#include "save_journal.h"

#ifndef PATH_MAX
#define PATH_MAX 4096
#endif
#define ROOM (PATH_MAX + 96)

static void vault_path(const char *dir, char out[ROOM]) { snprintf(out, ROOM, "%s/" PD_VAULT_FILE, dir); }
static void copy_path(const char *dir, long number, char out[ROOM]) { snprintf(out, ROOM, "%s/backups/vault-%06ld.vault", dir, number); }

static bool folder(const char *path) {
  struct stat st;
  return !stat(path, &st) && S_ISDIR(st.st_mode);
}
/* The folder, its parents left alone: the saves folder it's in is there already. */
static bool make_folder(const char *path) { return folder(path) || !pd_mkdir(path) || folder(path); }

/* The whole file (free it), NULL = can't be read; [there]: something of that name is. */
static uint8_t *read_all(const char *path, size_t *len, bool *there) {
  struct stat st;
  *len = 0;
  *there = !stat(path, &st) || errno != ENOENT;
  if (!*there || stat(path, &st) || !S_ISREG(st.st_mode) || st.st_size < 0 || st.st_size > PD_VAULT_BYTES_MAX)
    return NULL;
  FILE *f = fopen(path, "rb");
  if (!f)
    return NULL;
  uint8_t *p = malloc((size_t)st.st_size + 1);
  const bool ok = p && fread(p, 1, (size_t)st.st_size, f) == (size_t)st.st_size && fgetc(f) == EOF && !ferror(f);
  fclose(f);
  if (!ok) {
    free(p);
    return NULL;
  }
  *len = (size_t)st.st_size;
  return p;
}

/* The copies' numbers, newest first (they're numbered: a handheld's clock can be years off): how many. */
static int newest_first(const void *a, const void *b) {
  const long x = *(const long *)a, y = *(const long *)b;
  return x < y ? 1 : x > y ? -1 : 0;
}
static int copies(const char *dir, long *numbers, int max) {
  char path[ROOM];
  snprintf(path, sizeof path, "%s/backups", dir);
  DIR *d = opendir(path);
  int n = 0;
  for (struct dirent *e; d && n < max && (e = readdir(d));) {
    const char *digits = e->d_name + 6;
    if (strncmp(e->d_name, "vault-", 6))
      continue;
    const size_t many = strspn(digits, "0123456789");
    if (many >= 6 && many <= 9 && !strcmp(digits + many, ".vault"))
      numbers[n++] = strtol(digits, NULL, 10);
  }
  if (d)
    closedir(d);
  qsort(numbers, (size_t)n, sizeof *numbers, newest_first);
  return n;
}
#define COPIES_SEEN 256

static bool set_aside(const char *dir) {
  char path[ROOM], aside[ROOM + 48];
  struct stat st;
  vault_path(dir, path);
  if (stat(path, &st))
    return errno == ENOENT;
  for (int i = 0; i < 100; i++) {
    snprintf(aside, sizeof aside, "%s.damaged-%lld-%d", path, (long long)time(NULL), i);
    if (stat(aside, &st))
      return !pd_rename(path, aside);
  }
  return false;
}

bool vault_files_backup(const char *dir) {
  char path[ROOM], at[ROOM];
  size_t len, had;
  bool there;
  vault_path(dir, path);
  uint8_t *bytes = read_all(path, &len, &there);
  if (!bytes)
    return false;
  long numbers[COPIES_SEEN];
  const int n = copies(dir, numbers, COPIES_SEEN);
  if (n) {
    copy_path(dir, numbers[0], at);
    uint8_t *last = read_all(at, &had, &there);
    const bool same = last && had == len && !memcmp(last, bytes, len);
    free(last);
    if (same) {
      free(bytes);
      return true;
    }
  }
  snprintf(at, sizeof at, "%s/backups", dir);
  bool ok = make_folder(at);
  copy_path(dir, n ? numbers[0] + 1 : 1, at);
  ok = ok && save_journal_publish(at, bytes, len);
  free(bytes);
  for (int i = VAULT_COPIES - 1; ok && i < n; i++) {
    copy_path(dir, numbers[i], at);
    remove(at);
  }
  return ok;
}

static enum pd_library_vault start(const char *dir, uint8_t **bytes, size_t *len) {
  char path[ROOM];
  struct stat st;
  vault_path(dir, path);
  if (!make_folder(dir) || !stat(path, &st) || errno != ENOENT)
    return PD_LIBRARY_VAULT_NO_ACCESS;
  struct pd_vault *v = pd_vault_new();
  uint8_t *b = v ? pd_vault_encode(v, len) : NULL;
  pd_vault_free(v);
  if (!b || !save_journal_publish(path, b, *len)) {
    free(b);
    return PD_LIBRARY_VAULT_NO_ACCESS;
  }
  *bytes = b;
  return PD_LIBRARY_VAULT_READY;
}

static enum pd_vault_parsed parses(const uint8_t *bytes, size_t len) {
  struct pd_vault *v = NULL;
  const enum pd_vault_parsed p = pd_vault_parse(bytes, len, &v);
  if (p == PD_VAULT_OK)
    pd_vault_free(v);
  return p;
}

/* The newest copy that reads, in place of a file that doesn't (kept beside it). */
static enum pd_library_vault from_copy(const char *dir, uint8_t **bytes, size_t *len) {
  long numbers[COPIES_SEEN];
  const int n = copies(dir, numbers, COPIES_SEEN);
  char path[ROOM], at[ROOM];
  vault_path(dir, path);
  for (int i = 0; i < n; i++) {
    bool there;
    copy_path(dir, numbers[i], at);
    uint8_t *b = read_all(at, len, &there);
    if (!b)
      continue;
    const enum pd_vault_parsed p = parses(b, *len);
    if (p == PD_VAULT_OK) {
      if (set_aside(dir) && save_journal_publish(path, b, *len)) {
        *bytes = b;
        return PD_LIBRARY_VAULT_RESTORED;
      }
      free(b);
      return PD_LIBRARY_VAULT_NO_ACCESS;
    }
    free(b);
    if (p == PD_VAULT_NEWER)
      return PD_LIBRARY_VAULT_NEWER;
    if (p == PD_VAULT_NO_MEMORY)
      return PD_LIBRARY_VAULT_NO_ACCESS;
  }
  return PD_LIBRARY_VAULT_DAMAGED;
}

enum pd_library_vault vault_files_open(const char *dir, bool known, uint8_t **bytes, size_t *len) {
  char path[ROOM];
  long numbers[COPIES_SEEN];
  struct stat st;
  bool there;
  *bytes = NULL;
  *len = 0;
  vault_path(dir, path);
  if (stat(path, &st)) {
    if (errno != ENOENT && errno != ENOTDIR)
      return PD_LIBRARY_VAULT_NO_ACCESS;
    if (known && !folder(dir))
      return PD_LIBRARY_VAULT_MISSING;
    if (copies(dir, numbers, COPIES_SEEN))
      return from_copy(dir, bytes, len);
    return known ? PD_LIBRARY_VAULT_MISSING : start(dir, bytes, len);
  }
  if (!S_ISREG(st.st_mode))
    return PD_LIBRARY_VAULT_DAMAGED;
  if (st.st_size > PD_VAULT_BYTES_MAX)
    return from_copy(dir, bytes, len);
  uint8_t *b = read_all(path, len, &there);
  if (!b)
    return PD_LIBRARY_VAULT_NO_ACCESS;
  const enum pd_vault_parsed p = parses(b, *len);
  if (p == PD_VAULT_OK) {
    vault_files_backup(dir);
    *bytes = b;
    return PD_LIBRARY_VAULT_READY;
  }
  free(b);
  // The app's first start stopped before anything was in it.
  if (!st.st_size && !known && !copies(dir, numbers, COPIES_SEEN))
    return vault_files_start_over(dir, bytes, len);
  return p == PD_VAULT_NEWER ? PD_LIBRARY_VAULT_NEWER : p == PD_VAULT_NO_MEMORY ? PD_LIBRARY_VAULT_NO_ACCESS : from_copy(dir, bytes, len);
}

enum pd_library_vault vault_files_start_over(const char *dir, uint8_t **bytes, size_t *len) {
  *bytes = NULL;
  *len = 0;
  return make_folder(dir) && set_aside(dir) ? start(dir, bytes, len) : PD_LIBRARY_VAULT_NO_ACCESS;
}
