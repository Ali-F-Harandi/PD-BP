/* ADD TO STEAM: steam.h. */
#include "steam.h"

#include <ctype.h>
#include <dirent.h>
#include <limits.h>
#include <stdarg.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <time.h>

#include "cover_png.h"
#include "pd_fs.h"
#include "../3ds/desktop/pd_png.h"

#ifdef _WIN32
#define WIN32_LEAN_AND_MEAN
#include <windows.h>
#include <tlhelp32.h>
#else
#include <unistd.h>
#endif
#ifdef __APPLE__
#include <libproc.h>
#endif

#ifndef PATH_MAX
#define PATH_MAX 4096
#endif
#define MAX_FILE (8u << 20) // thousands of shortcuts; anything past it isn't one
#define KEEP_BACKUPS 10

/* ---- Steam's binary KeyValues: a type byte, the key, the value; a map runs to its 8 ---- */
enum { KV_MAP = 0, KV_STRING = 1, KV_INT = 2, KV_FLOAT = 3, KV_PTR = 4, KV_COLOR = 6, KV_UINT64 = 7, KV_END = 8, KV_INT64 = 10 };

struct kv {
  int type;
  const char *key;
  size_t value, end; // offsets: where the value starts, and past it
};

static bool kv_text(const uint8_t *d, size_t len, size_t *at) {
  const uint8_t *z = *at < len ? memchr(d + *at, 0, len - *at) : NULL;
  if (!z)
    return false;
  *at = (size_t)(z - d) + 1;
  return true;
}

/* The field at *at, *at past it. A map's end is type KV_END. False: not one this knows, or cut off. */
static bool kv_next(const uint8_t *d, size_t len, size_t *at, struct kv *f, int depth) {
  if (*at >= len || depth > 8)
    return false;
  f->type = d[(*at)++];
  if (f->type == KV_END)
    return f->end = *at, true;
  f->key = (const char *)d + *at;
  if (!kv_text(d, len, at))
    return false;
  f->value = *at;
  switch (f->type) {
  case KV_MAP:
    for (struct kv in;;) {
      if (!kv_next(d, len, at, &in, depth + 1))
        return false;
      if (in.type == KV_END)
        break;
    }
    break;
  case KV_STRING:
    if (!kv_text(d, len, at))
      return false;
    break;
  case KV_INT:
  case KV_FLOAT:
  case KV_PTR:
  case KV_COLOR:
    *at += 4;
    break;
  case KV_UINT64:
  case KV_INT64:
    *at += 8;
    break;
  default:
    return false;
  }
  f->end = *at;
  return *at <= len;
}

struct buf {
  uint8_t *p;
  size_t n, cap;
  bool bad;
};
static void put(struct buf *b, const void *data, size_t n) {
  if (b->bad)
    return;
  if (b->n + n > b->cap) {
    size_t cap = (b->n + n) * 2 + 256;
    uint8_t *p = realloc(b->p, cap);
    if (!p) {
      b->bad = true;
      return;
    }
    b->p = p, b->cap = cap;
  }
  if (n)
    memcpy(b->p + b->n, data, n);
  b->n += n;
}
static void put_key(struct buf *b, int type, const char *key) {
  const uint8_t t = (uint8_t)type;
  put(b, &t, 1);
  put(b, key, strlen(key) + 1);
}
static void put_string(struct buf *b, const char *key, const char *v) {
  put_key(b, KV_STRING, key);
  put(b, v, strlen(v) + 1);
}
static void put_int(struct buf *b, const char *key, uint32_t v) {
  const uint8_t le[4] = {(uint8_t)v, (uint8_t)(v >> 8), (uint8_t)(v >> 16), (uint8_t)(v >> 24)};
  put_key(b, KV_INT, key);
  put(b, le, 4);
}

static uint32_t crc32_of(uint32_t c, const char *s) {
  c = ~c;
  for (; *s; s++) {
    c ^= (uint8_t)*s;
    for (int k = 0; k < 8; k++)
      c = c & 1 ? 0xEDB88320u ^ (c >> 1) : c >> 1;
  }
  return ~c;
}

static uint32_t int_at(const uint8_t *p) { return p[0] | (uint32_t)p[1] << 8 | (uint32_t)p[2] << 16 | (uint32_t)p[3] << 24; }

/* One word of a command line, quoted. Windows' paths hold no quotes, and their backslashes stay as they are. */
static void quoted(char *out, size_t len, const char *s) {
  size_t n = 0;
  if (len < 3)
    return;
  out[n++] = '"';
  for (; *s && n + 3 < len; s++) {
#ifdef _WIN32
    out[n++] = *s == '/' ? '\\' : *s;
#else
    if (*s == '"' || *s == '\\' || *s == '$' || *s == '`')
      out[n++] = '\\';
    out[n++] = *s;
#endif
  }
  out[n++] = '"';
  out[n] = 0;
}

/* A path put together; one that doesn't fit is none at all ("" opens nothing), never a shorter one. */
static void path_of(char *out, size_t len, const char *fmt, ...) {
  va_list v;
  va_start(v, fmt);
  const int n = vsnprintf(out, len, fmt, v);
  va_end(v);
  if (n < 0 || (size_t)n >= len)
    out[0] = 0;
}

static void folder_of(char *out, size_t len, const char *path) {
  path_of(out, len, "%s", path);
  char *a = strrchr(out, '/'), *b = strrchr(out, '\\');
  char *cut = !a || (b && b > a) ? b : a;
  if (cut)
    cut[cut == out] = 0;
}

/* An entry's program is a PokeDaisy: by its file's own name, not its folder's (another program may sit beside it). */
static bool is_pokedaisy(const char *exe) {
  for (const char *p = exe; *p; p++)
    if (*p == '/' || *p == '\\')
      exe = p + 1;
  for (; *exe; exe++)
    if (!strncasecmp(exe, "pokedaisy", 9))
      return true;
  return false;
}

/* Steam's StartDir, quoted or not, with a slash at its end or not, is the folder [dir]. */
static bool same_folder(const char *start, const char *dir) {
  size_t a = strlen(start), b = strlen(dir);
  if (a && *start == '"')
    start++, a--;
  if (a && start[a - 1] == '"')
    a--;
  while (a > 1 && (start[a - 1] == '/' || start[a - 1] == '\\'))
    a--;
  while (b > 1 && (dir[b - 1] == '/' || dir[b - 1] == '\\'))
    b--;
  if (!a || a != b)
    return false;
  for (size_t i = 0; i < a; i++)
#ifdef _WIN32
    if (tolower((unsigned char)(start[i] == '/' ? '\\' : start[i])) != tolower((unsigned char)(dir[i] == '/' ? '\\' : dir[i])))
#else
    if (start[i] != dir[i])
#endif
      return false;
  return true;
}

uint8_t *steam_shortcuts_with(const uint8_t *old, size_t oldLen, const struct steam_shortcut *s, size_t *outLen, uint32_t *id,
                              enum steam_result *why) {
  static const uint8_t EMPTY[] = {KV_MAP, 's', 'h', 'o', 'r', 't', 'c', 'u', 't', 's', 0, KV_END, KV_END};
  char exe[PATH_MAX * 2 + 3], dir[PATH_MAX], start[PATH_MAX * 2 + 3], rom[PATH_MAX * 2 + 3] = "", args[PATH_MAX * 4 + 20] = "";
  quoted(exe, sizeof exe, s->exe);
  folder_of(dir, sizeof dir, s->exe);
  quoted(start, sizeof start, dir);
  if (s->data) {
    char data[PATH_MAX * 2 + 3];
    quoted(data, sizeof data, s->data);
    snprintf(args, sizeof args, "--data %s%s", data, s->rom ? " " : "");
  }
  if (s->rom) {
    quoted(rom, sizeof rom, s->rom);
    snprintf(args + strlen(args), sizeof args - strlen(args), "%s", rom);
  }
  *why = STEAM_UNREADABLE;
  if (!old || !oldLen)
    old = EMPTY, oldLen = sizeof EMPTY;

  // The whole file must read: one map named "shortcuts", its entries maps, the outer end, and nothing after it.
  size_t at = 0;
  struct kv top;
  if (!kv_next(old, oldLen, &at, &top, 0) || top.type != KV_MAP || strcasecmp(top.key, "shortcuts") || at + 1 != oldLen ||
      old[at] != KV_END)
    return NULL;
  const size_t listEnd = top.end - 1; // the list's own 8: a new entry goes before it
  size_t mineAt = 0, mineEnd = 0;
  long last = -1;
  // Steam's own way to number one: from its program and name, the top bit set.
  int tries = 0;
  bool byHand = false;
  uint32_t newId = crc32_of(crc32_of(0, exe), s->name) | 0x80000000u;
  for (at = top.value; at < listEnd;) {
    const size_t from = at;
    struct kv e, f;
    if (!kv_next(old, oldLen, &at, &e, 1) || e.type != KV_MAP)
      return NULL;
    const long n = strtol(e.key, NULL, 10);
    if (n > last)
      last = n;
    const char *exeOf = "", *argsOf = "", *startOf = "";
    uint32_t idOf = 0;
    for (size_t in = e.value; in < e.end - 1;) {
      if (!kv_next(old, oldLen, &in, &f, 2))
        return NULL;
      if (f.type == KV_STRING && !strcasecmp(f.key, "exe"))
        exeOf = (const char *)old + f.value;
      else if (f.type == KV_STRING && !strcasecmp(f.key, "LaunchOptions"))
        argsOf = (const char *)old + f.value;
      else if (f.type == KV_STRING && !strcasecmp(f.key, "StartDir"))
        startOf = (const char *)old + f.value;
      else if (f.type == KV_INT && !strcasecmp(f.key, "appid"))
        idOf = int_at(old + f.value);
    }
    if (idOf == newId && ++tries < 100) { // two games of one title: Steam's artwork goes by the number, so each has its own
      newId = crc32_of(newId, args) | 0x80000000u;
      at = top.value, last = -1, mineAt = mineEnd = 0; // from the first again: that one may be taken too
      continue;
    }
    // Ours already: PokeDaisy (an older version's file too) with this folder and game in its launch options, whatever
    // the player has added to them. PokeDaisy itself names no game after its folder.
    const char *in = *args ? strstr(argsOf, args) : *argsOf ? NULL : argsOf;
    if (!mineEnd && is_pokedaisy(exeOf) && in && (s->rom || !strchr(in + strlen(args), '"')))
      mineAt = from, mineEnd = at, byHand = false;
    // Added in Steam by hand, with no options: it keeps its saves where Steam starts it. Ours when that's this folder.
    else if (!mineEnd && is_pokedaisy(exeOf) && !s->rom && s->data && !*argsOf && same_folder(startOf, s->data))
      mineAt = from, mineEnd = at, byHand = true;
  }

  struct buf b = {0};
  *id = 0;
  if (mineEnd) { // where it starts from is put right (an AppImage's name changes with its version); the rest is the player's
    put(&b, old, mineAt);
    at = mineAt;
    struct kv e, f;
    kv_next(old, oldLen, &at, &e, 1);
    put(&b, old + mineAt, e.value - mineAt);
    for (size_t in = e.value; in < e.end - 1;) {
      const size_t from = in;
      kv_next(old, oldLen, &in, &f, 2);
      if (f.type == KV_STRING && !byHand && !strcasecmp(f.key, "exe"))
        put_string(&b, f.key, exe);
      else if (f.type == KV_STRING && !byHand && !strcasecmp(f.key, "StartDir"))
        put_string(&b, f.key, start);
      else
        put(&b, old + from, in - from);
      if (f.type == KV_INT && !strcasecmp(f.key, "appid"))
        *id = int_at(old + f.value);
    }
    put(&b, old + mineEnd - 1, oldLen - mineEnd + 1);
    *why = STEAM_UPDATED;
  } else {
    *id = newId;
    char key[24];
    snprintf(key, sizeof key, "%ld", last + 1);
    put(&b, old, listEnd);
    put_key(&b, KV_MAP, key);
    put_int(&b, "appid", *id);
    put_string(&b, "AppName", s->name);
    put_string(&b, "Exe", exe);
    put_string(&b, "StartDir", start);
#ifdef _WIN32
    put_string(&b, "icon", s->cover ? s->cover : s->exe); // the program's own
#else
    put_string(&b, "icon", s->cover ? s->cover : "");
#endif
    put_string(&b, "ShortcutPath", "");
    put_string(&b, "LaunchOptions", args);
    put_int(&b, "IsHidden", 0);
    put_int(&b, "AllowDesktopConfig", 1);
    put_int(&b, "AllowOverlay", 1);
    put_int(&b, "OpenVR", 0);
    put_int(&b, "Devkit", 0);
    put_string(&b, "DevkitGameID", "");
    put_int(&b, "DevkitOverrideAppID", 0);
    put_int(&b, "LastPlayTime", 0);
    put_string(&b, "FlatpakAppID", "");
    put_key(&b, KV_MAP, "tags");
    put(&b, "\x08\x08", 2); // the tags' end, the entry's
    put(&b, old + listEnd, oldLen - listEnd);
    *why = STEAM_ADDED;
  }
  if (b.bad) {
    free(b.p);
    *why = STEAM_FAILED;
    return NULL;
  }
  *outLen = b.n;
  return b.p;
}

/* ---- where Steam is, whose it is, whether it runs ---- */
static bool is_dir(const char *p) {
  struct stat st;
  return !stat(p, &st) && S_ISDIR(st.st_mode);
}
static bool steam_at(const char *root) {
  char users[PATH_MAX + 16];
  path_of(users, sizeof users, "%s/userdata", root);
  return *root && is_dir(users);
}

bool steam_root(char *out, size_t len) {
  const char *own = getenv("POKEDAISY_STEAM_DIR");
  if (own && *own) {
    path_of(out, len, "%s", own);
    return steam_at(out);
  }
#if defined(_WIN32) && !defined(PD_UWP)
  char path[MAX_PATH];
  DWORD n = sizeof path;
  if (!RegGetValueA(HKEY_CURRENT_USER, "Software\\Valve\\Steam", "SteamPath", RRF_RT_REG_SZ, NULL, path, &n)) {
    path_of(out, len, "%s", path);
    if (steam_at(out))
      return true;
  }
#elif defined(__linux__)
  // Its own package, a distribution's, Flatpak's, Snap's.
  static const char *const PLACES[] = {".local/share/Steam", ".steam/steam", ".steam/root",
                                       ".var/app/com.valvesoftware.Steam/.local/share/Steam",
                                       ".var/app/com.valvesoftware.Steam/data/Steam", "snap/steam/common/.local/share/Steam"};
  const char *home = getenv("HOME");
  for (size_t i = 0; home && *home && i < sizeof PLACES / sizeof *PLACES; i++) {
    path_of(out, len, "%s/%s", home, PLACES[i]);
    if (steam_at(out))
      return true;
  }
#endif
  if (len)
    out[0] = 0;
  return false;
}

bool steam_running(void) {
#if defined(_WIN32) && !defined(PD_UWP)
  HANDLE all = CreateToolhelp32Snapshot(TH32CS_SNAPPROCESS, 0);
  if (all == INVALID_HANDLE_VALUE)
    return true; // can't tell: as if it does
  PROCESSENTRY32 p = {.dwSize = sizeof p};
  bool found = false;
  for (BOOL ok = Process32First(all, &p); ok && !found; ok = Process32Next(all, &p))
    found = !strcasecmp(p.szExeFile, "steam.exe");
  CloseHandle(all);
  return found;
#elif defined(__linux__)
  DIR *d = opendir("/proc");
  if (!d)
    return true; // can't tell: as if it does
  bool found = false;
  for (struct dirent *e; !found && (e = readdir(d));) {
    if (!isdigit((unsigned char)e->d_name[0]))
      continue;
    char path[300], name[32] = "";
    snprintf(path, sizeof path, "/proc/%s/comm", e->d_name);
    FILE *f = fopen(path, "r");
    if (!f)
      continue;
    if (fgets(name, sizeof name, f))
      name[strcspn(name, "\n")] = 0;
    fclose(f);
    found = !strcmp(name, "steam");
  }
  closedir(d);
  return found;
#elif defined(__APPLE__) // (steam_root finds none here by itself: Steam on a Mac isn't offered)
  pid_t all[8192];
  const int n = proc_listallpids(all, sizeof all);
  for (int i = 0; i < n; i++) {
    char name[64] = "";
    if (proc_name(all[i], name, sizeof name) > 0 && !strncasecmp(name, "steam_osx", 9))
      return true;
  }
  return n <= 0;
#else
  return true; // can't tell: as if it does
#endif
}
bool (*steam_running_ask)(void) = steam_running;

static uint8_t *read_all(const char *path, size_t *len) {
  FILE *f = fopen(path, "rb");
  *len = 0;
  if (!f)
    return NULL;
  uint8_t *d = NULL;
  long n = !fseek(f, 0, SEEK_END) ? ftell(f) : -1;
  if (n >= 0 && n <= (long)MAX_FILE && !fseek(f, 0, SEEK_SET) && (d = malloc((size_t)n + 1))) {
    if (fread(d, 1, (size_t)n, f) != (size_t)n) {
      free(d);
      d = NULL;
    } else {
      d[n] = 0;
      *len = (size_t)n;
    }
  }
  fclose(f);
  return d;
}

/* The account signed in last: config/loginusers.vdf's "MostRecent" one (its newest "Timestamp" when none says so), else
 * the only one there is, else the one whose settings changed last. */
bool steam_account(const char *root, char *out, size_t len) {
  char path[PATH_MAX + 64];
  path_of(path, sizeof path, "%s/config/loginusers.vdf", root);
  size_t n;
  char *text = (char *)read_all(path, &n);
  unsigned long long best = 0, who = 0;
  long long bestTime = -1;
  char key[64] = "";
  bool isKey = true;
  for (char *p = text; p && *p;) { // "key" "value" pairs and { } alone: Steam writes nothing else here
    if (*p == '{' || *p == '}') {
      isKey = true;
      p++;
    } else if (*p != '"') {
      p++;
    } else {
      char word[64];
      size_t w = 0;
      for (p++; *p && *p != '"'; p++) {
        if (*p == '\\' && p[1])
          p++;
        if (w + 1 < sizeof word)
          word[w++] = *p;
      }
      word[w] = 0;
      if (*p)
        p++;
      if (isKey && w == 17 && strspn(word, "0123456789") == w) {
        who = strtoull(word, NULL, 10);
      } else if (isKey) {
        snprintf(key, sizeof key, "%s", word);
        isKey = false;
      } else {
        isKey = true;
        const long long t = !strcasecmp(key, "MostRecent") && word[0] == '1' ? LLONG_MAX
                            : !strcasecmp(key, "Timestamp")                  ? strtoll(word, NULL, 10)
                                                                             : -1;
        if (who && t > bestTime)
          bestTime = t, best = who;
      }
    }
  }
  free(text);
  if (best > 76561197960265728ull) {
    snprintf(out, len, "%llu", best - 76561197960265728ull);
    path_of(path, sizeof path, "%s/userdata/%s", root, out);
    if (is_dir(path))
      return true;
  }
  path_of(path, sizeof path, "%s/userdata", root);
  DIR *d = opendir(path);
  time_t newest = 0;
  out[0] = 0;
  for (struct dirent *e; d && (e = readdir(d));) {
    if (strspn(e->d_name, "0123456789") != strlen(e->d_name) || !strcmp(e->d_name, "0") || strlen(e->d_name) >= len)
      continue;
    char f[PATH_MAX + 400];
    struct stat st;
    path_of(f, sizeof f, "%s/%s/config/localconfig.vdf", path, e->d_name);
    const time_t t = stat(f, &st) ? 1 : st.st_mtime;
    if (t > newest)
      newest = t, path_of(out, len, "%s", e->d_name);
  }
  if (d)
    closedir(d);
  return out[0] != 0;
}

/* ---- the files ---- */
static bool write_all(const char *path, const uint8_t *d, size_t n) {
  FILE *f = fopen(path, "wb");
  if (!f)
    return false;
  const bool wrote = fwrite(d, 1, n, f) == n && !fflush(f) && !fsync(fileno(f));
  return !fclose(f) && wrote;
}
static bool same_as(const char *path, const uint8_t *d, size_t n) {
  size_t have;
  uint8_t *now = read_all(path, &have);
  const bool same = d ? now && have == n && !memcmp(now, d, n) : !now;
  free(now);
  return same;
}

static int by_name(const void *a, const void *b) { return strcmp((const char *)a, (const char *)b); }

/* [d], Steam's file as it was read, kept in [dir] as shortcuts-<account>-<when>.vdf and read back; the oldest past ten go. */
static bool back_up(const char *dir, const char *account, const uint8_t *d, size_t n) {
  char path[PATH_MAX + 400], mine[80];
  pd_mkdir(dir);
  const time_t now = time(NULL);
  const struct tm *t = localtime(&now);
  char when[32] = "0";
  if (t)
    strftime(when, sizeof when, "%Y%m%d-%H%M%S", t);
  const int mineLen = snprintf(mine, sizeof mine, "shortcuts-%s-", account);
  // A second one in the same second goes beside it: a copy is never written over.
  for (int i = 0;; i++) {
    struct stat st;
    path_of(path, sizeof path, "%s/%s%s-%02d.vdf", dir, mine, when, i);
    if (stat(path, &st))
      break;
    if (i == 99)
      return false;
  }
  if (!write_all(path, d, n) || !same_as(path, d, n)) {
    remove(path);
    return false;
  }
  char names[64][128];
  int count = 0;
  DIR *all = opendir(dir);
  for (struct dirent *e; all && (e = readdir(all)) && count < 64;)
    if (!strncmp(e->d_name, mine, (size_t)mineLen) && strlen(e->d_name) < sizeof names[0])
      snprintf(names[count++], sizeof names[0], "%.127s", e->d_name);
  if (all)
    closedir(all);
  qsort(names, (size_t)count, sizeof names[0], by_name);
  for (int i = 0; i < count - KEEP_BACKUPS; i++) {
    path_of(path, sizeof path, "%s/%s", dir, names[i]);
    remove(path);
  }
  return true;
}

/* ---- the artwork, from the game's own cover ---- */
static uint32_t dim(uint32_t p) {
  const uint32_t a = p >> 24, back = 0x18 * (255 - a) / 255; // a see-through cover over near black
  uint32_t out = 0xFF000000u;
  for (int s = 0; s < 24; s += 8)
    out |= (((p >> s & 0xFF) * a / 255 + back) * 9 / 20) << s;
  return out;
}

/* w x h: the cover whole in the middle (when [front]) over itself, filling the picture, blurred and darker. */
struct box {
  int x, y, w, h;
};
static bool art(const char *path, const uint32_t *px, int cw, int ch, struct box in, int w, int h, bool front) {
  struct stat st;
  if (!*path)
    return false;
  if (!stat(path, &st))
    return true; // the player's own, or ours from before
  enum { SOFT = 24 }; // the blur: the cover at 24 x 24, enlarged smoothly
  const int big = w > h ? w : h;
  uint32_t *out = malloc((size_t)w * (size_t)h * 4), *back = malloc((size_t)big * (size_t)big * 4), *top = NULL;
  uint32_t soft[SOFT * SOFT];
  const float whole = (float)(in.w > in.h ? in.w : in.h), midX = (float)in.x + (float)in.w / 2, midY = (float)in.y + (float)in.h / 2;
  const float side = (float)(in.w < in.h ? in.w : in.h) * 0.8f; // its middle: past an icon's round corners
  bool ok = out && back && cover_scale(px, cw, ch, midX - side / 2, midY - side / 2, side, soft, SOFT) &&
            cover_scale(soft, SOFT, SOFT, 1, 1, SOFT - 2, back, big);
  if (ok)
    for (int y = 0; y < h; y++)
      for (int x = 0; x < w; x++)
        out[y * w + x] = dim(back[(y + (big - h) / 2) * big + x + (big - w) / 2]);
  if (ok && front) {
    const int n = (w < h ? w : h) * 9 / 10;
    top = malloc((size_t)n * (size_t)n * 4);
    ok = top && cover_scale(px, cw, ch, midX - whole / 2, midY - whole / 2, whole, top, n);
    for (int y = 0; ok && y < n; y++)
      for (int x = 0; x < n; x++) {
        const uint32_t p = top[y * n + x], a = p >> 24;
        uint32_t *to = &out[(y + (h - n) / 2) * w + x + (w - n) / 2], mix = 0xFF000000u;
        for (int s = 0; s < 24; s += 8)
          mix |= (((p >> s & 0xFF) * a + (*to >> s & 0xFF) * (255 - a)) / 255) << s;
        *to = mix;
      }
  }
  char tmp[PATH_MAX + 200];
  path_of(tmp, sizeof tmp, "%s.tmp", path);
  ok = ok && pd_png_write(tmp, w, h, out) && !pd_rename(tmp, path);
  if (!ok)
    remove(tmp);
  free(out);
  free(back);
  free(top);
  return ok;
}

static void artwork(const char *config, uint32_t id, const char *cover) {
  int w, h;
  uint32_t *px = cover ? cover_png_read(cover, &w, &h) : NULL;
  if (!px)
    return;
  // The picture without the see-through margin an icon has.
  int x0 = w, y0 = h, x1 = -1, y1 = -1;
  for (int y = 0; y < h; y++)
    for (int x = 0; x < w; x++)
      if (px[(size_t)y * (size_t)w + (size_t)x] >> 24 > 127) {
        x0 = x < x0 ? x : x0, x1 = x > x1 ? x : x1;
        y0 = y < y0 ? y : y0, y1 = y;
      }
  if (x1 < 0) { // nothing in it
    free(px);
    return;
  }
  const struct box in = {x0, y0, x1 - x0 + 1, y1 - y0 + 1};
  char grid[PATH_MAX + 80], path[PATH_MAX + 160];
  path_of(grid, sizeof grid, "%s/grid", config);
  pd_mkdir(grid);
  // The library's tall one, the wide one (recent games), the game's own page (its name stands over it, so no cover there).
  static const struct {
    const char *end;
    int w, h;
    bool front;
  } KINDS[] = {{"p", 600, 900, true}, {"", 920, 430, true}, {"_hero", 960, 310, false}};
  for (size_t i = 0; i < sizeof KINDS / sizeof *KINDS; i++) {
    struct stat st;
    path_of(path, sizeof path, "%s/%u%s.jpg", grid, id, KINDS[i].end);
    if (!stat(path, &st))
      continue; // the player's own, picked in Steam
    path_of(path, sizeof path, "%s/%u%s.png", grid, id, KINDS[i].end);
    if (!art(path, px, w, h, in, KINDS[i].w, KINDS[i].h, KINDS[i].front))
      fprintf(stderr, "Steam: couldn't write %s\n", path);
  }
  free(px);
}

enum steam_result steam_add(const struct steam_shortcut *s, const char *backups) {
  char root[PATH_MAX], account[32], config[PATH_MAX + 64], path[PATH_MAX + 128], tmp[PATH_MAX + 160];
  if (!steam_root(root, sizeof root))
    return STEAM_NONE;
  if (steam_running_ask())
    return STEAM_RUNNING;
  if (!steam_account(root, account, sizeof account))
    return STEAM_NO_ACCOUNT;
  path_of(config, sizeof config, "%s/userdata/%s/config", root, account);
  if (!is_dir(config))
    return STEAM_NO_ACCOUNT;
  path_of(path, sizeof path, "%s/shortcuts.vdf", config);
  path_of(tmp, sizeof tmp, "%s.pokedaisy-tmp", path);

  struct stat st;
  const bool there = !stat(path, &st);
  size_t oldLen = 0, len = 0;
  uint8_t *old = there ? read_all(path, &oldLen) : NULL;
  if (there && !old)
    return STEAM_UNREADABLE;
  uint32_t id;
  enum steam_result r;
  uint8_t *now = steam_shortcuts_with(old, oldLen, s, &len, &id, &r);
  if (now && !(there && len == oldLen && !memcmp(now, old, len))) { // nothing to change: the file isn't written
    if (there && !back_up(backups, account, old, oldLen))
      r = STEAM_NO_BACKUP;
    // Asked again right before: Steam started meanwhile, or the file isn't the one that was read.
    else if (!write_all(tmp, now, len) || !same_as(tmp, now, len))
      r = STEAM_FAILED;
    else if (steam_running_ask())
      r = STEAM_RUNNING;
    else if (!same_as(path, old, oldLen) || pd_rename(tmp, path))
      r = STEAM_FAILED;
    if (r != STEAM_ADDED && r != STEAM_UPDATED)
      remove(tmp);
  }
  if ((r == STEAM_ADDED || r == STEAM_UPDATED) && id)
    artwork(config, id, s->cover);
  free(old);
  free(now);
  return r;
}
