#ifndef _GNU_SOURCE
#define _GNU_SOURCE
#endif
#include "save_journal.h"

#include <errno.h>
#include <limits.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#if !defined(_WIN32)
#include <fcntl.h>
#include <unistd.h>
#endif

#include "../3ds/core/pd_vault.h" // pd_sha256
#include "pd_fs.h"

#ifndef PATH_MAX
#define PATH_MAX 4096
#endif
#define MAGIC "pokedaisy-saves 1"
#define BYTES_MAX (32u << 20)

bool (*save_journal_step)(void);
#define STEP() (!save_journal_step || save_journal_step())

struct side {
  char path[PATH_MAX], temp[PATH_MAX + 8], undo[PATH_MAX + 8];
  char was[65], now[65]; // SHA-256 of the file before ("-": there was none) and after
  bool vault;
  // look()'s: what the file is now, and whether its new bytes still wait beside it (they're gone once it was put in place,
  // so a save that was written and then played on is told from one played before it was written).
  enum { OLD, NEW, OTHER, GONE } is; // GONE: there was one, and there's none
  bool waits;
};
struct journal {
  int n;
  struct side sides[SAVE_JOURNAL_FILES];
};

static const char *name_of(const char *path) {
  const char *slash = strrchr(path, '/');
  return slash ? slash + 1 : path;
}

/* A file's name reaches the disk with its folder: without this a pulled battery can keep one rename and lose the one
 * before it. Windows' pd_rename waits for the disk itself; the consoles have no such call. */
static void sync_folder(const char *path) {
#if !defined(_WIN32) && !defined(PD_SWITCH) && !defined(__3DS__) && !defined(__vita__)
  char dir[PATH_MAX];
  const char *slash = strrchr(path, '/');
  snprintf(dir, sizeof dir, "%.*s", slash ? (int)(slash - path + 1) : 1, slash ? path : ".");
  int fd = open(dir, O_RDONLY);
  if (fd < 0)
    return;
  fsync(fd);
  close(fd);
#else
  (void)path;
#endif
}

static bool put(const char *from, const char *to) {
  if (pd_rename(from, to))
    return false;
  sync_folder(to);
  return true;
}

/* The whole file (free it); NULL: *absent when there's none, else it can't be read. */
static uint8_t *read_all(const char *path, size_t *len, bool *absent) {
  FILE *f = fopen(path, "rb");
  *absent = !f && errno == ENOENT;
  *len = 0;
  if (!f)
    return NULL;
  size_t room = 0;
  uint8_t *data = NULL;
  for (;;) {
    if (*len == room) {
      uint8_t *more = room < BYTES_MAX ? realloc(data, room ? room * 2 : 1u << 16) : NULL;
      if (!more)
        break;
      data = more;
      room = room ? room * 2 : 1u << 16;
    }
    size_t got = fread(data + *len, 1, room - *len, f);
    *len += got;
    if (!got) {
      if (ferror(f))
        break;
      fclose(f);
      return data;
    }
  }
  fclose(f);
  free(data);
  return NULL;
}

static void sum(const uint8_t *bytes, size_t len, char out[65]) {
  uint8_t h[32];
  pd_sha256(bytes, len, h);
  for (int i = 0; i < 32; i++)
    snprintf(out + i * 2, 3, "%02x", h[i]);
}

/* The file's SHA-256, "-" when there's none; false = it can't be read. */
static bool file_sum(const char *path, char out[65]) {
  size_t len;
  bool absent;
  uint8_t *data = read_all(path, &len, &absent);
  if (data)
    sum(data, len, out);
  else
    snprintf(out, 65, "-");
  free(data);
  return data || absent;
}

/* Written, flushed to the disk and read back; false: it's gone again. */
static bool write_checked(const char *path, const uint8_t *bytes, size_t len) {
  if (!STEP())
    return false;
  FILE *f = fopen(path, "wb");
  bool ok = f && fwrite(bytes, 1, len, f) == len && !fflush(f) && !fsync(fileno(f));
  if (f && fclose(f))
    ok = false;
  char want[65], have[65];
  sum(bytes, len, want);
  if (ok && file_sum(path, have) && !strcmp(want, have))
    return true;
  remove(path);
  return false;
}

static void names(struct side *s) {
  snprintf(s->temp, sizeof s->temp, "%s.new", s->path);
  snprintf(s->undo, sizeof s->undo, "%s.undo", s->path); // not .old: the Switch's rename keeps one of those itself
}

static void drop_extras(const struct journal *j) {
  for (int i = 0; i < j->n; i++) {
    remove(j->sides[i].temp);
    remove(j->sides[i].undo);
  }
}

static bool write_journal(const char *path, const struct journal *j) {
  const size_t room = (size_t)j->n * (PATH_MAX + 200) + 200;
  char *text = malloc(room), body[65];
  if (!text)
    return false;
  size_t head = strlen(MAGIC) + 1 + 64 + 1, at = head;
  for (int i = 0; i < j->n; i++)
    at += (size_t)snprintf(text + at, room - at, "%s\t%s\t%s\t%s\n", j->sides[i].vault ? "vault" : "save", j->sides[i].was, j->sides[i].now, j->sides[i].path);
  sum((const uint8_t *)text + head, at - head, body);
  char first[sizeof MAGIC + 70];
  snprintf(first, sizeof first, "%s\t%s\n", MAGIC, body);
  memcpy(text, first, head);
  char tmp[PATH_MAX + 8];
  snprintf(tmp, sizeof tmp, "%s.tmp", path);
  bool ok = write_checked(tmp, (const uint8_t *)text, at) && STEP() && put(tmp, path);
  free(text);
  return ok;
}

/* false: it isn't one (never put in place half written, so another program's, or a disk's fault). */
static bool read_journal(const char *path, struct journal *j) {
  size_t len;
  bool absent, ok = false;
  uint8_t *data = read_all(path, &len, &absent);
  const size_t head = strlen(MAGIC) + 1 + 64 + 1;
  char body[65];
  j->n = 0;
  if (data && len > head && !memcmp(data, MAGIC "\t", strlen(MAGIC) + 1) && data[head - 1] == '\n' && data[len - 1] == '\n') {
    sum(data + head, len - head, body);
    ok = !memcmp(body, data + strlen(MAGIC) + 1, 64);
  }
  if (ok) {
    data[len - 1] = 0;
    for (char *line = (char *)data + head; line && ok;) {
      char *next = strchr(line, '\n');
      if (next)
        *next++ = 0;
      char *was = strchr(line, '\t'), *now = was ? strchr(was + 1, '\t') : NULL, *file = now ? strchr(now + 1, '\t') : NULL;
      ok = file && j->n < SAVE_JOURNAL_FILES && file - now == 65 && now - was <= 65 && strlen(file + 1) < PATH_MAX;
      if (ok) {
        struct side *s = &j->sides[j->n++];
        *was++ = *now++ = *file++ = 0;
        s->vault = !strcmp(line, "vault");
        snprintf(s->was, sizeof s->was, "%s", was);
        snprintf(s->now, sizeof s->now, "%s", now);
        snprintf(s->path, sizeof s->path, "%s", file);
        names(s);
      }
      line = next;
    }
  }
  free(data);
  return ok && j->n;
}

/* The bytes [s]'s save had, in place again (none when there was no save). */
static bool restore(const struct side *s) {
  if (!STEP())
    return false;
  if (!strcmp(s->was, "-")) {
    if (remove(s->path) && errno != ENOENT)
      return false;
    sync_folder(s->path);
    return true;
  }
  char have[65];
  return file_sum(s->undo, have) && !strcmp(have, s->was) && put(s->undo, s->path);
}

/* Where each file is; false = one can't be reached (its card is out). */
static bool look(struct journal *j) {
  for (int i = 0; i < j->n; i++) {
    struct side *s = &j->sides[i];
    char have[65], temp[65], undo[65];
    if (!file_sum(s->path, have) || !file_sum(s->temp, temp) || !file_sum(s->undo, undo))
      return false;
    s->waits = !strcmp(temp, s->now);
    s->is = !strcmp(have, s->now) ? NEW : !strcmp(have, s->was) ? OLD : !strcmp(have, "-") ? GONE : OTHER;
    if (s->is == GONE && !s->waits && strcmp(undo, s->was))
      return false;
  }
  return true;
}

/* Every file as it was before, after look(): the last one first, so the Vault is undone only once every save is. One that
 * was changed by something else since stays as it is. */
static bool undo_all(const struct journal *j) {
  for (int i = j->n - 1; i >= 0; i--) {
    const struct side *s = &j->sides[i];
    if ((s->is == GONE || (s->is == NEW && strcmp(s->was, s->now))) && !restore(s))
      return false;
  }
  return true;
}

static bool end(const char *journal, const struct journal *j) {
  if (!STEP())
    return false;
  if (remove(journal) && errno != ENOENT)
    return false;
  sync_folder(journal);
  drop_extras(j); // after the journal: without it nothing asks for them
  return true;
}

bool save_journal_write(const char *journal, const struct save_write *files, int n, char *why, size_t whyLen) {
  static struct journal j; // too big for a console's stack
  snprintf(why, whyLen, "Couldn't write the saves");
  if (n < 1 || n > SAVE_JOURNAL_FILES)
    return false;
  if (save_journal_recover(journal) == SAVE_JOURNAL_WAITING) {
    snprintf(why, whyLen, "A save was interrupted and can't be finished yet: put its card back first");
    return false;
  }
  j.n = n;
  for (int i = 0; i < n; i++) {
    struct side *s = &j.sides[i];
    if (strlen(files[i].path) >= sizeof s->path || strpbrk(files[i].path, "\r\n") || files[i].len > BYTES_MAX)
      return false;
    snprintf(s->path, sizeof s->path, "%s", files[i].path);
    s->vault = files[i].vault;
    names(s);
  }
  for (int i = 0; i < n; i++) {
    struct side *s = &j.sides[i];
    size_t len;
    bool absent;
    uint8_t *old = read_all(s->path, &len, &absent);
    bool ok = old || absent;
    if (old)
      sum(old, len, s->was);
    else
      snprintf(s->was, sizeof s->was, "-");
    sum(files[i].bytes, files[i].len, s->now);
    ok = ok && write_checked(s->temp, files[i].bytes, files[i].len) && (!old || write_checked(s->undo, old, len));
    free(old);
    if (!ok) {
      if (save_journal_step && !save_journal_step())
        return false; // the tests' power cut leaves everything lying about
      drop_extras(&j);
      snprintf(why, whyLen, "Couldn't write %s: nothing was written", name_of(s->path));
      return false;
    }
  }
  if (!write_journal(journal, &j)) {
    if (save_journal_step && !save_journal_step())
      return false;
    // Put in place all the same (its answer lost): it must not outlive this refusal.
    end(journal, &j);
    return false;
  }
  for (int i = 0; i < n; i++) {
    if (!STEP())
      return false;
    if (put(j.sides[i].temp, j.sides[i].path))
      continue;
    // One can't be put in place: the ones before it get their old bytes back.
    const bool undone = look(&j) && undo_all(&j) && end(journal, &j);
    // Else the journal stays, and the next start sees to it.
    snprintf(why, whyLen, undone ? "Couldn't put %s in place: nothing was written" : "Couldn't put %s in place: close PokeDaisy and open it again",
             name_of(j.sides[i].path));
    return false;
  }
  end(journal, &j);
  return true;
}

bool save_journal_publish(const char *path, const uint8_t *bytes, size_t len) {
  char temp[PATH_MAX + 128];
  snprintf(temp, sizeof temp, "%s.tmp", path);
  if (strlen(temp) + 1 >= sizeof temp)
    return false;
  if (write_checked(temp, bytes, len) && put(temp, path))
    return true;
  remove(temp);
  return false;
}

enum save_journal_end save_journal_recover(const char *journal) {
  static struct journal j;
  size_t len;
  bool absent;
  uint8_t *there = read_all(journal, &len, &absent);
  free(there);
  if (absent)
    return SAVE_JOURNAL_NONE;
  if (!there)
    return SAVE_JOURNAL_WAITING;
  if (!read_journal(journal, &j)) {
    char aside[PATH_MAX + 16];
    snprintf(aside, sizeof aside, "%s.unreadable", journal);
    pd_rename(journal, aside);
    return SAVE_JOURNAL_PARTLY;
  }
  if (!look(&j))
    return SAVE_JOURNAL_WAITING;
  bool written = false, stuck = false, playedOn = false, vaultPlayedOn = false, vault = false;
  for (int i = 0; i < j.n; i++) {
    const struct side *s = &j.sides[i];
    const bool in = !s->waits && s->is != OLD;
    written |= in;
    stuck |= s->waits ? s->is == OTHER : s->is == OLD; // changed before it was written, or had its old bytes put back
    playedOn |= in && s->is == OTHER;                  // written, and changed since
    vaultPlayedOn |= in && s->is == OTHER && s->vault;
    vault |= s->vault;
  }
  bool partly = false;
  if (stuck && (!written || !vault || !playedOn)) {
    // It can't be finished. The Vault goes back too, but only when no save has been played on with what it got.
    if (!undo_all(&j))
      return SAVE_JOURNAL_WAITING;
    return !end(journal, &j) ? SAVE_JOURNAL_WAITING : playedOn ? SAVE_JOURNAL_PARTLY : SAVE_JOURNAL_UNDONE;
  }
  for (int i = 0; i < j.n; i++) {
    const struct side *s = &j.sides[i];
    if (!s->waits || s->is == NEW) {
      partly |= !s->waits && s->is == OLD;
      continue;
    }
    // Another device's Vault is there now, which may not have what this save would give it: the save keeps it.
    const bool goes = !vaultPlayedOn && s->is != OTHER;
    partly |= !goes;
    if (goes ? !STEP() || !put(s->temp, s->path) : s->is == GONE && !restore(s))
      return SAVE_JOURNAL_WAITING;
  }
  return !end(journal, &j) ? SAVE_JOURNAL_WAITING : partly ? SAVE_JOURNAL_PARTLY : SAVE_JOURNAL_DONE;
}
