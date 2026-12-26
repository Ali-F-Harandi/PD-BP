#include "browse.h"

#include <dirent.h>
#include <limits.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <strings.h>
#include <sys/stat.h>
#ifdef _WIN32
#include <windows.h>
#endif

#include "library.h"
#include "pd_fs.h"
#include "pd_tr.h"
#include "pick.h"

#ifndef PATH_MAX
#define PATH_MAX 4096
#endif

/* CANCEL, USE THIS FOLDER and .., the folders and the files (a name is at most 255 bytes on every file system the host
 * reads), then the drives. A folder with more in it than there are rows lists as many as fit. */
#define ROWS 1500
#define PLACES 32
enum { R_CANCEL, R_USE, R_UP, R_DIR, R_FILE, R_PLACE, R_NOTE };
static char rows[ROWS][264];
static const char *ptrs[ROWS];
static unsigned char kinds[ROWS];
static short places[ROWS]; // an R_PLACE's index in placePaths
static char placePaths[PLACES][512];
static int count, placeCount, pickKind;
static bool top; // the list of drives, opened by .. at a drive's top
static char cwd[PATH_MAX], picked[PATH_MAX], pickTitle[96];
static struct pd_menu menu;

struct pd_menu *browse_menu(void) { return &menu; }
const char *browse_path(void) { return picked; }

static void row(const char *text, int kind) {
  if (count >= ROWS)
    return;
  snprintf(rows[count], sizeof rows[0], "%s", text);
  ptrs[count] = rows[count];
  places[count] = 0;
  kinds[count++] = (unsigned char)kind;
}
#if !defined(_WIN32) && !defined(PD_SWITCH)
static void place(const char *text, const char *path) {
  struct stat st;
  if (placeCount >= PLACES || count >= ROWS || strlen(path) >= sizeof placePaths[0] || stat(path, &st) || !S_ISDIR(st.st_mode))
    return;
  for (int i = 0; i < placeCount; i++)
    if (!strcmp(placePaths[i], path))
      return;
  snprintf(placePaths[placeCount], sizeof placePaths[0], "%s", path);
  row(text, R_PLACE);
  places[count - 1] = (short)placeCount++;
}
/* The drives and cards mounted under [dir], [depth] folders down (/run/media/<user>/<card>). */
static void mounts(const char *dir, int depth) {
  DIR *d = opendir(dir);
  struct dirent *e;
  while (d && (e = readdir(d))) {
    char path[512];
    if (e->d_name[0] == '.' || snprintf(path, sizeof path, "%s/%s", dir, e->d_name) >= (int)sizeof path)
      continue;
    if (depth)
      mounts(path, depth - 1);
    else
      place(e->d_name, path);
  }
  if (d)
    closedir(d);
}
#endif
static void drives(void) {
  placeCount = 0;
#ifdef _WIN32
  const DWORD there = GetLogicalDrives();
  for (int i = 0; i < 26; i++)
    if (there & (1u << i)) {
      char label[32], path[8];
      snprintf(label, sizeof label, "%.24s %c:", pd_tr("DRIVE"), 'A' + i);
      snprintf(path, sizeof path, "%c:/", 'A' + i);
      if (placeCount < PLACES && count < ROWS) { // unasked: an empty card reader answers slowly
        snprintf(placePaths[placeCount], sizeof placePaths[0], "%s", path);
        row(label, R_PLACE);
        places[count - 1] = (short)placeCount++;
      }
    }
#elif !defined(PD_SWITCH)
  const char *home = getenv("HOME");
  if (home && *home)
    place(pd_tr("HOME FOLDER"), home);
#ifdef __APPLE__
  mounts("/Volumes", 0);
#else
  mounts("/run/media", 1);
  mounts("/run/media", 0);
  mounts("/media", 0);
  mounts("/mnt", 0);
#endif
#endif
}
static int by_name(const void *a, const void *b) { return strcasecmp((const char *)a, (const char *)b); }

static void list(void) {
  count = 0;
  if (top) {
    row("CANCEL", R_CANCEL);
    drives();
    pd_menu_init(&menu, pickTitle, ptrs, count);
    menu.fixed = 1;
    menu.overlay = true;
    return;
  }
  row("CANCEL", R_CANCEL);
  if (pickKind == LIB_PICK_FOLDER)
    row("USE THIS FOLDER", R_USE);
  // Where it is, beside the way up: the end of a long path is the part that says something.
  char up[264];
  const size_t n = strlen(cwd), most = 40;
  const char *tail = cwd;
  if (n > most) {
    tail = cwd + n - most;
    const char *slash = strchr(tail, '/');
    if (slash)
      tail = slash;
    while ((*tail & 0xC0) == 0x80) // never from the middle of a letter
      tail++;
  }
  snprintf(up, sizeof up, "..   (%s%.240s)", tail == cwd ? "" : "...", tail); // (at most [most] long)
  row(up, R_UP); // every folder, a drive's top included: it opens the drive list there
  const int fixed = count;
  bool any = false, opened = true;
  for (int pass = 0; pass < (pickKind == LIB_PICK_FOLDER ? 1 : 2); pass++) { // the folders, then the files, each by name
    const int first = count;
    DIR *d = opendir(cwd);
    opened = d != NULL;
    struct dirent *e;
    while (d && (e = readdir(d)) && count < ROWS - PLACES) {
      char path[PATH_MAX + 260];
      struct stat st;
      if (e->d_name[0] == '.' || (pass && !pd_pick_takes(pickKind, e->d_name)))
        continue;
      snprintf(path, sizeof path, "%s%s%s", cwd, cwd[strlen(cwd) - 1] == '/' ? "" : "/", e->d_name);
      if (stat(path, &st) || (pass ? !S_ISREG(st.st_mode) : !S_ISDIR(st.st_mode))) // (d_type is missing in MinGW's dirent)
        continue;
      row(e->d_name, pass ? R_FILE : R_DIR);
      any = true;
    }
    if (d)
      closedir(d);
    // Only the names move: every row from [first] on is of one kind, and each pointer still names its own row.
    qsort(rows[first], (size_t)(count - first), sizeof rows[0], by_name);
  }
  if (!opened)
    row("(cannot open this folder)", R_NOTE);
  else if (!any && pickKind != LIB_PICK_FOLDER)
    row("(nothing to pick here)", R_NOTE);
  drives();
  pd_menu_init(&menu, pickTitle, ptrs, count);
  menu.fixed = fixed;
  menu.overlay = true;
  menu.selected = pickKind != LIB_PICK_FOLDER && any ? fixed : 1;
}

static void enter(const char *path) {
  const size_t len = strlen(path);
  if (len >= sizeof cwd) // no folder is this long: stay, rather than open whatever its first part names
    return;
  memmove(cwd, path, len + 1);
  for (char *p = cwd; *p; p++)
    if (*p == '\\')
      *p = '/';
  size_t n = strlen(cwd);
  while (n > 1 && cwd[n - 1] == '/' && cwd[n - 2] != ':')
    cwd[--n] = 0;
  top = false;
}
void browse_open(const char *title, int kind, const char *start, const char *fallback) {
  struct stat st;
  snprintf(pickTitle, sizeof pickTitle, "%s", title);
  pickKind = kind;
  enter(start && *start && !stat(start, &st) && S_ISDIR(st.st_mode) ? start : fallback);
  list();
}

int browse_up(void) {
  if (top)
    return -1;
  char at[PATH_MAX], left[264] = "";
  snprintf(at, sizeof at, "%s", cwd);
  char *slash = strrchr(at, '/');
  const bool root = !slash || !slash[1]; // "/", "C:/", "sdmc:/"
  if (root) {
    top = true;
    list();
    if (count <= 1) // no drives to show: that was the top
      return -1;
    return 0;
  }
  snprintf(left, sizeof left, "%s", slash + 1);
  if (slash == at || (slash > at && slash[-1] == ':'))
    slash[1] = 0;
  else
    *slash = 0;
  enter(at);
  list();
  for (int i = 0; i < count; i++) // on the folder it came out of
    if (kinds[i] == R_DIR && !strcmp(rows[i], left)) {
      menu.selected = i;
      break;
    }
  return 0;
}

int browse_enter(void) {
  const int i = menu.selected;
  if (i < 0 || i >= count)
    return 0;
  char path[PATH_MAX + 260];
  snprintf(path, sizeof path, "%s%s%s", cwd, cwd[0] && cwd[strlen(cwd) - 1] == '/' ? "" : "/", rows[i]);
  switch (kinds[i]) {
  case R_CANCEL: return -1;
  case R_USE:
    snprintf(picked, sizeof picked, "%s", cwd);
    return 1;
  case R_UP: return browse_up();
  case R_FILE:
    if (strlen(path) >= sizeof picked)
      return 0;
    memcpy(picked, path, strlen(path) + 1);
    return 1;
  case R_DIR:
    if (strlen(path) >= sizeof cwd)
      return 0; // past PATH_MAX: not a folder the host could open
    enter(path);
    list();
    return 0;
  case R_PLACE:
    enter(placePaths[places[i]]);
    list();
    return 0;
  }
  return 0;
}
