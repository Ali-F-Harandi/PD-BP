/* SETTINGS FILE: settings_file.h. The bundle is text: a first line naming it, then each file as "=== <where>" and its
 * lines, each after a "|" (so no line of a file can pass for a header). <where> is data/<name> or saves/<path>. */
#include "settings_file.h"

#include <ctype.h>
#include <stdint.h>
#include <stdlib.h>

#include "pd_fs.h"

#define MAGIC "POKEDAISY SETTINGS 1"
#define MAX_BUNDLE (8u << 20)
#define MAX_ENTRIES 512
#ifndef PATH_MAX
#define PATH_MAX 4096
#endif

// The desktop's: the folders whose files of one kind go in whole (the games' own settings, then the cheats), the files.
static const struct pd_settings_file_folder DESKTOP_FOLDERS[] = {
    {"saves/pokedaisy/games", ".ini", true},
    {"saves/pokedaisy-ds/games", ".ini", true},
    {"saves/pokedaisy/cheats", ".cheats", false},
    {NULL, NULL, false},
};
static const char *const DESKTOP_FILES[] = {
    "data/host.ini",
    "data/library.txt",
    "data/library-titles.txt",
    "saves/pokedaisy/settings.ini",
    "saves/pokedaisy-ds/settings.ini",
    NULL,
};
// host.ini's lines that stay this device's: the window's size and place.
static const char *const DESKTOP_LOCAL_KEYS[] = {"window=", "window_pos=", "maximized=", NULL};
// host.ini's folders, kept only where this device has them.
static const char *const DESKTOP_FOLDER_KEYS[] = {"rom_dir=", "save_dir=", NULL};
static const struct pd_settings_file_layout DESKTOP = {DESKTOP_FILES, DESKTOP_FOLDERS, "data/host.ini", DESKTOP_LOCAL_KEYS,
                                                      DESKTOP_FOLDER_KEYS};
static const struct pd_settings_file_layout *L = &DESKTOP;

void pd_settings_file_use(const struct pd_settings_file_layout *layout) { L = layout ? layout : &DESKTOP; }

#define MAX_OWNED 4

static bool plain_name(const char *s, const char *ext) {
  size_t n = strlen(s), e = strlen(ext);
  if (n <= e || n > 80 || strcmp(s + n - e, ext))
    return false;
  for (size_t i = 0; i < n - e; i++)
    if (!isalnum((unsigned char)s[i]) && s[i] != '_' && s[i] != '-')
      return false;
  return true;
}

// Whether a bundle may write <where>: one of FILES, or a plainly named file in one of FOLDERS.
static bool allowed(const char *where) {
  for (size_t i = 0; L->files[i]; i++)
    if (!strcmp(where, L->files[i]))
      return true;
  for (size_t i = 0; L->folders[i].dir; i++) {
    size_t n = strlen(L->folders[i].dir);
    if (!strncmp(where, L->folders[i].dir, n) && where[n] == '/' && plain_name(where + n + 1, L->folders[i].ext))
      return true;
  }
  return false;
}

static void real_path(const char *dataDir, const char *savesDir, const char *where, char *out, size_t len) {
  if (!strncmp(where, "data/", 5))
    snprintf(out, len, "%s/%s", dataDir, where + 5);
  else
    snprintf(out, len, "%s/%s", savesDir, where + 6);
}

static char *read_all(const char *path, size_t *size) {
  FILE *f = fopen(path, "rb");
  if (!f)
    return NULL;
  size_t cap = 4096, n = 0;
  char *buf = malloc(cap + 1);
  size_t got;
  while (buf && (got = fread(buf + n, 1, cap - n, f)) > 0) {
    n += got;
    if (n > MAX_BUNDLE) {
      free(buf);
      buf = NULL;
      break;
    }
    if (n == cap) {
      char *more = realloc(buf, cap * 2 + 1);
      if (!more) {
        free(buf);
        buf = NULL;
        break;
      }
      buf = more;
      cap *= 2;
    }
  }
  fclose(f);
  if (buf) {
    buf[n] = 0;
    *size = n;
  }
  return buf;
}

// One file into the bundle: its header, then each line after a "|".
static bool put_file(FILE *out, const char *where, const char *path) {
  size_t n;
  char *text = read_all(path, &n);
  if (!text)
    return false;
  fprintf(out, "=== %s\n", where);
  for (char *line = text; *line;) {
    char *end = strchr(line, '\n');
    size_t len = end ? (size_t)(end - line) : strlen(line);
    if (len && line[len - 1] == '\r')
      len--;
    fprintf(out, "|%.*s\n", (int)len, line);
    if (!end)
      break;
    line = end + 1;
  }
  free(text);
  return true;
}

static int cmp_names(const void *a, const void *b) { return strcmp((const char *)a, (const char *)b); }

int pd_settings_file_export(const char *dataDir, const char *savesDir, time_t now, const char *name, char *out, size_t outLen) {
  char file[96];
  if (name)
    snprintf(file, sizeof file, "%s", name);
  else {
    struct tm t;
    const struct tm *lt = localtime(&now);
    if (!lt)
      return 0;
    t = *lt;
    snprintf(file, sizeof file, PD_SETTINGS_FILE_PREFIX "-%04d-%02d-%02d.txt", t.tm_year + 1900, t.tm_mon + 1, t.tm_mday);
  }
  char path[PATH_MAX], tmp[PATH_MAX + 8];
  snprintf(path, sizeof path, "%s/%s", dataDir, file);
  snprintf(tmp, sizeof tmp, "%s.tmp", path);
  FILE *f = fopen(tmp, "wb");
  if (!f)
    return 0;
  fprintf(f, "%s\n", MAGIC);
  int count = 0;
  char real[PATH_MAX], where[PATH_MAX];
  for (size_t i = 0; L->files[i]; i++) {
    real_path(dataDir, savesDir, L->files[i], real, sizeof real);
    count += put_file(f, L->files[i], real);
  }
  for (size_t i = 0; L->folders[i].dir; i++) {
    real_path(dataDir, savesDir, L->folders[i].dir, real, sizeof real);
    DIR *d = opendir(real);
    static char names[MAX_ENTRIES][96];
    int n = 0;
    for (struct dirent *e; d && (e = readdir(d)) && n < MAX_ENTRIES;)
      if (plain_name(e->d_name, L->folders[i].ext) && strlen(e->d_name) < sizeof names[0])
        strcpy(names[n++], e->d_name);
    if (d)
      closedir(d);
    qsort(names, (size_t)n, sizeof names[0], cmp_names);
    for (int k = 0; k < n; k++) {
      snprintf(where, sizeof where, "%s/%.95s", L->folders[i].dir, names[k]);
      real_path(dataDir, savesDir, where, real, sizeof real);
      count += put_file(f, where, real);
    }
  }
  bool ok = !ferror(f);
  ok = fclose(f) == 0 && ok;
  if (!ok || !count || pd_rename(tmp, path)) {
    remove(tmp);
    return 0;
  }
  if (out)
    snprintf(out, outLen, "%s", file);
  return count;
}

static bool is_bundle_name(const char *s) {
  size_t n = strlen(s), p = strlen(PD_SETTINGS_FILE_PREFIX);
  return n > p + 4 && n < 96 && !strncmp(s, PD_SETTINGS_FILE_PREFIX, p) && !strcasecmp(s + n - 4, ".txt");
}

static int cmp_newest(const void *a, const void *b) {
  const char *x = a, *y = b;
  bool bx = !strcmp(x, PD_SETTINGS_FILE_BACKUP), by = !strcmp(y, PD_SETTINGS_FILE_BACKUP);
  if (bx != by)
    return bx ? 1 : -1;
  return strcmp(y, x);
}

int pd_settings_file_list(const char *dataDir, char names[][96], int max) {
  DIR *d = opendir(dataDir);
  int n = 0;
  for (struct dirent *e; d && (e = readdir(d)) && n < max;)
    if (is_bundle_name(e->d_name))
      strcpy(names[n++], e->d_name); // is_bundle_name: under 96
  if (d)
    closedir(d);
  qsort(names, (size_t)n, 96, cmp_newest);
  return n;
}

void pd_settings_file_label(const char *name, char *out, size_t len) {
  if (!strcmp(name, PD_SETTINGS_FILE_BACKUP)) {
    snprintf(out, len, "BEFORE THE LAST IMPORT");
    return;
  }
  size_t p = strlen(PD_SETTINGS_FILE_PREFIX), n = strlen(name);
  const char *s = name + p;
  if (*s == '-')
    s++;
  int keep = (int)(n - 4 - (size_t)(s - name));
  snprintf(out, len, "%.*s", keep > 0 ? keep : 0, s);
  if (!out[0])
    snprintf(out, len, "%s", name);
}

static bool folder_exists(const char *path) {
  struct stat st;
  return path[0] && !stat(path, &st) && S_ISDIR(st.st_mode);
}

// host.ini's line for `key` in the device's own file (NULL when it has none).
static const char *local_line(const char *text, const char *key) {
  size_t k = strlen(key);
  for (const char *line = text; line && *line;) {
    if (!strncmp(line, key, k))
      return line;
    line = strchr(line, '\n');
    if (line)
      line++;
  }
  return NULL;
}

static void put_line(FILE *f, const char *line) {
  size_t len = strcspn(line, "\r\n");
  fprintf(f, "%.*s\n", (int)len, line);
}

static bool make_parents(const char *path) {
  char p[PATH_MAX];
  snprintf(p, sizeof p, "%s", path);
  for (char *s = p + 1; *s; s++)
    if (*s == '/') {
      *s = 0;
      pd_mkdir(p);
      *s = '/';
    }
  return true;
}

// One file of the bundle written in place: [from, to) is its "|" lines. host.ini keeps this device's window and
// folders where the bundle's aren't here.
static bool write_entry(const char *where, const char *path, const char *from, const char *to) {
  bool host = L->host && !strcmp(where, L->host);
  size_t oldSize;
  char *old = host ? read_all(path, &oldSize) : NULL;
  char tmp[PATH_MAX + 8];
  snprintf(tmp, sizeof tmp, "%s.tmp", path);
  make_parents(path);
  FILE *f = fopen(tmp, "wb");
  if (!f) {
    free(old);
    return false;
  }
  for (const char *line = from; line < to;) {
    const char *end = memchr(line, '\n', (size_t)(to - line));
    if (!end)
      end = to;
    if (*line == '|') {
      char text[PATH_MAX + 64];
      snprintf(text, sizeof text, "%.*s", (int)(end - line - 1), line + 1);
      bool skip = false;
      for (size_t i = 0; host && L->localKeys && L->localKeys[i]; i++)
        skip |= !strncmp(text, L->localKeys[i], strlen(L->localKeys[i]));
      for (size_t i = 0; host && !skip && L->folderKeys && L->folderKeys[i]; i++) {
        size_t k = strlen(L->folderKeys[i]);
        if (!strncmp(text, L->folderKeys[i], k) && text[k] && !folder_exists(text + k)) {
          const char *mine = old ? local_line(old, L->folderKeys[i]) : NULL;
          if (mine)
            put_line(f, mine);
          skip = true;
        }
      }
      if (!skip)
        put_line(f, text);
    }
    line = end + 1;
  }
  for (size_t i = 0; host && old && L->localKeys && L->localKeys[i]; i++) {
    const char *mine = local_line(old, L->localKeys[i]);
    if (mine)
      put_line(f, mine);
  }
  free(old);
  bool ok = !ferror(f);
  ok = fclose(f) == 0 && ok;
  if (!ok || pd_rename(tmp, path)) {
    remove(tmp);
    return false;
  }
  return true;
}

int pd_settings_file_import(const char *dataDir, const char *savesDir, const char *name) {
  if (!is_bundle_name(name) || strchr(name, '/') || strchr(name, '\\'))
    return -1;
  char path[PATH_MAX];
  snprintf(path, sizeof path, "%s/%s", dataDir, name);
  size_t size;
  char *text = read_all(path, &size);
  if (!text)
    return -1;
  size_t m = strlen(MAGIC);
  if (strncmp(text, MAGIC, m) || (text[m] != '\n' && text[m] != '\r')) {
    free(text);
    return -1;
  }
  // The settings it replaces first, to come back to.
  pd_settings_file_export(dataDir, savesDir, time(NULL), PD_SETTINGS_FILE_BACKUP, NULL, 0);
  // The games' own settings files go with the rest: one the bundle doesn't have is the bundle's every-game value.
  static bool inBundle[MAX_OWNED][MAX_ENTRIES];
  static char gameFiles[MAX_OWNED][MAX_ENTRIES][96];
  int gameCount[MAX_OWNED] = {0};
  const struct pd_settings_file_folder *owned[MAX_OWNED];
  int ownedCount = 0;
  for (size_t i = 0; L->folders[i].dir; i++)
    if (L->folders[i].owned && ownedCount < MAX_OWNED)
      owned[ownedCount++] = &L->folders[i];
  memset(inBundle, 0, sizeof inBundle);
  for (int k = 0; k < ownedCount; k++) {
    char dir[PATH_MAX];
    real_path(dataDir, savesDir, owned[k]->dir, dir, sizeof dir);
    DIR *d = opendir(dir);
    for (struct dirent *e; d && (e = readdir(d)) && gameCount[k] < MAX_ENTRIES;)
      if (plain_name(e->d_name, owned[k]->ext) && strlen(e->d_name) < sizeof gameFiles[0][0])
        strcpy(gameFiles[k][gameCount[k]++], e->d_name);
    if (d)
      closedir(d);
  }
  int written = 0;
  const char *end = text + size;
  const char *at = strstr(text, "\n=== ");
  while (at && at < end) {
    const char *head = at + 5, *eol = memchr(head, '\n', (size_t)(end - head));
    if (!eol)
      break;
    char where[PATH_MAX];
    snprintf(where, sizeof where, "%.*s", (int)(eol - head - (eol > head && eol[-1] == '\r')), head);
    const char *next = eol;
    while (next && next < end && strncmp(next, "\n=== ", 5)) {
      next = memchr(next + 1, '\n', (size_t)(end - next - 1));
      if (!next)
        next = end;
    }
    const char *bodyEnd = next && next < end ? next : end;
    if (allowed(where) && !strstr(where, "..")) {
      char real[PATH_MAX];
      real_path(dataDir, savesDir, where, real, sizeof real);
      written += write_entry(where, real, eol + 1, bodyEnd);
      for (int k = 0; k < ownedCount; k++) {
        size_t n = strlen(owned[k]->dir);
        if (!strncmp(where, owned[k]->dir, n) && where[n] == '/')
          for (int i = 0; i < gameCount[k]; i++)
            if (!strcmp(gameFiles[k][i], where + n + 1))
              inBundle[k][i] = true;
      }
    }
    at = bodyEnd < end ? bodyEnd : NULL;
  }
  for (int k = 0; k < ownedCount; k++)
    for (int i = 0; i < gameCount[k]; i++)
      if (!inBundle[k][i]) {
        char where[PATH_MAX], real[PATH_MAX];
        snprintf(where, sizeof where, "%s/%s", owned[k]->dir, gameFiles[k][i]);
        real_path(dataDir, savesDir, where, real, sizeof real);
        remove(real);
      }
  free(text);
  return written;
}
