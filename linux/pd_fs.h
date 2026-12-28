/* Making a folder: POSIX mkdir takes a mode, Windows' _mkdir doesn't. */
#ifndef PD_FS_H
#define PD_FS_H

#include <dirent.h>
#include <stdbool.h>
#include <stdio.h>
#include <string.h>
#include <strings.h>
#include <sys/stat.h>

#ifdef PD_UWP
#include "pd_uwp_fs.h"
#define fsync(fd) _commit(fd) // a save on its way to the drive: flush the handle
static inline int pd_mkdir(const char *path) {
  return pd_uwp_mkdir(path);
}
static inline int pd_rename(const char *from, const char *to) {
  return pd_uwp_rename(from, to);
}
#elif defined(_WIN32)
#include <direct.h>
#include <io.h>
#define fsync(fd) _commit(fd) // a save on its way to the card: Windows flushes a file handle with _commit
static inline int pd_mkdir(const char *path) {
  return _mkdir(path);
}
// POSIX rename replaces a file that is already there, Windows' plain rename refuses to: every write after the first one
// (a battery save, a state, host.ini) failed. MoveFileEx replaces it, and waits for the disk like fsync does.
// Declared here rather than through <windows.h>, whose min / max macros this frontend doesn't want.
__declspec(dllimport) int __stdcall MoveFileExA(const char *from, const char *to, unsigned long flags);
static inline int pd_rename(const char *from, const char *to) {
  return MoveFileExA(from, to, 0x1ul /* REPLACE_EXISTING */ | 0x8ul /* WRITE_THROUGH */) ? 0 : -1;
}
#elif defined(PD_SWITCH)
#include <unistd.h>
static inline int pd_mkdir(const char *path) {
  return mkdir(path, 0755);
}
/* The Switch's SD card (libnx's fsdev) refuses to rename onto a file that is already there. rename() itself is wrapped
 * for the whole .nro (switch/rename.c, -Wl,--wrap=rename): the file in place steps aside as <to>.old and goes only once
 * the new one is in. Stepping aside here too would undo that: when both of the wrapper's renames failed it returns -1
 * with the only copy back at <to> (or at <to>.old), and a second step aside here removed <to>.old first. Cut off between
 * the two (the console switched off), the save is <to>.old, which pd_rename_recover brings back before it's next read. */
static inline int pd_rename(const char *from, const char *to) {
  return rename(from, to);
}
static inline void pd_rename_recover(const char *path) {
  char old[4200];
  snprintf(old, sizeof old, "%s.old", path);
  if (access(path, F_OK) && !access(old, F_OK))
    rename(old, path);
}
#elif defined(__3DS__) || defined(__vita__)
static inline int pd_mkdir(const char *path) {
  return mkdir(path, 0777);
}
/* The consoles' SD card may refuse to rename onto a file that is there (pd_settings_save removes it first): then the
 * old one goes and the rename is tried again. */
static inline int pd_rename(const char *from, const char *to) {
  if (!rename(from, to))
    return 0;
  remove(to);
  return rename(from, to);
}
#else
static inline int pd_mkdir(const char *path) {
  return mkdir(path, 0755);
}
#define pd_rename(from, to) rename(from, to)
#endif

/* Another ROM beside romPath with romName's stem (X.gb beside X.gba): then a save named after the stem could be either's.
 * romName is romPath's own file name, or the name a zipped ROM's saves go by (rom_zip.h); romPath itself never counts. */
static inline int pd_stem_shared_named(const char *romPath, const char *romName) {
  const char *slash = strrchr(romPath, '/'), *back = strrchr(romPath, '\\');
  if (back && (!slash || back > slash))
    slash = back;
  const char *self = slash ? slash + 1 : romPath, *dot = strrchr(romName, '.');
  if (!dot || dot == romName)
    return 0;
  char dir[4096];
  snprintf(dir, sizeof dir, "%.*s", slash ? (int)(slash - romPath) : 1, slash ? romPath : ".");
  DIR *d = opendir(dir);
  if (!d)
    return 1; // can't tell: don't guess
  int shared = 0;
  struct dirent *e;
  static const char *const exts[] = {".gb", ".gbc", ".gba", ".nds", ".zip", ".7z"};
  while (!shared && (e = readdir(d))) {
    const char *edot = strrchr(e->d_name, '.');
    if (!edot || edot - e->d_name != dot - romName || strncmp(e->d_name, romName, (size_t)(dot - romName)) ||
        !strcmp(e->d_name, romName) || !strcmp(e->d_name, self))
      continue;
    for (size_t k = 0; k < sizeof exts / sizeof *exts; k++)
      if (!strcasecmp(edot, exts[k]))
        shared = 1;
  }
  closedir(d);
  return shared;
}
static inline int pd_stem_shared(const char *romPath) {
  const char *slash = strrchr(romPath, '/'), *back = strrchr(romPath, '\\');
  if (back && (!slash || back > slash))
    slash = back;
  return pd_stem_shared_named(romPath, slash ? slash + 1 : romPath);
}

static inline const char *pd_base_name(const char *path) {
  const char *slash = strrchr(path, '/'), *back = strrchr(path, '\\');
  if (back && (!slash || back > slash))
    slash = back;
  return slash ? slash + 1 : path;
}

/* What a game's menu keeps for one game, in a list file of <saves>/pokedaisy: "<ROM file name><tab><value>" lines. The name is
 * the one its saves go by (the ROM's file name; a zipped ROM's own, rom_save_name). NULL as the value takes the line out. */
static inline bool pd_game_line(const char *savesDir, const char *file, const char *romFile, char *out, size_t size) {
  char list[4200];
  snprintf(list, sizeof list, "%s/pokedaisy/%s", savesDir, file);
  FILE *f = fopen(list, "r");
  if (!f)
    return false;
  char line[8400];
  const size_t n = strlen(romFile);
  bool found = false;
  while (!found && fgets(line, sizeof line, f)) {
    line[strcspn(line, "\r\n")] = 0;
    if (n && !strncmp(line, romFile, n) && line[n] == '\t' && line[n + 1]) {
      snprintf(out, size, "%s", line + n + 1);
      found = true;
    }
  }
  fclose(f);
  return found;
}
static inline bool pd_set_game_line(const char *savesDir, const char *file, const char *romFile, const char *value) {
  char list[4200], tmp[4210];
  snprintf(list, sizeof list, "%s/pokedaisy", savesDir);
  pd_mkdir(list);
  snprintf(list, sizeof list, "%s/pokedaisy/%s", savesDir, file);
  snprintf(tmp, sizeof tmp, "%s.tmp", list);
  FILE *in = fopen(list, "r"), *out = fopen(tmp, "w");
  if (!out) {
    if (in)
      fclose(in);
    return false;
  }
  char line[8400];
  const size_t n = strlen(romFile);
  int kept = 0;
  bool ok = true;
  while (in && fgets(line, sizeof line, in)) {
    line[strcspn(line, "\r\n")] = 0;
    if (!line[0] || (!strncmp(line, romFile, n) && line[n] == '\t'))
      continue; // the game's old line (or a blank one)
    ok = fprintf(out, "%s\n", line) > 0 && ok;
    kept++;
  }
  if (in)
    fclose(in);
  if (value && *value) {
    ok = fprintf(out, "%s\t%s\n", romFile, value) > 0 && ok;
    kept++;
  }
  ok = fclose(out) == 0 && ok;
  if (!ok) {
    remove(tmp);
    return false;
  }
  if (!kept) {
    remove(tmp);
    remove(list);
    return true;
  }
  return pd_rename(tmp, list) == 0;
}

/* SAVE FOLDER (a game's menu, Android's Prefs.romSaveDir): a game whose saves are kept in a folder of its own. Every save path
 * goes through pd_save_path_named, which looks there first. false = the game's saves are in [savesDir]. */
static inline bool pd_game_save_folder(const char *savesDir, const char *romFile, char *out, size_t size) {
  return pd_game_line(savesDir, "save-folders.txt", romFile, out, size);
}
/* SAVE FOLDER set ([folder]) or back to the save folder (NULL) for the ROM file [romFile]. false = not written. */
static inline bool pd_set_game_save_folder(const char *savesDir, const char *romFile, const char *folder) {
  return pd_set_game_line(savesDir, "save-folders.txt", romFile, folder);
}
/* GBA SLOT (a DS game's menu, Android's Prefs.romGbaSlot): the GBA game's path. false = none. */
static inline bool pd_game_gba_slot(const char *savesDir, const char *romFile, char *out, size_t size) {
  return pd_game_line(savesDir, "gba-slot.txt", romFile, out, size);
}
static inline bool pd_set_game_gba_slot(const char *savesDir, const char *romFile, const char *gba) {
  return pd_set_game_line(savesDir, "gba-slot.txt", romFile, gba);
}

/* The battery save in DIR for the ROM at romPath, named the way Android's PokeDaisy, the 3DS port and other emulators
 * name it: DIR/<base>.sav, the ROM's name without its extension (FireRed.gba -> FireRed.sav), so one save syncs between
 * them unrenamed. Up to 1.6.2 this host wrote DIR/<name>.sav (FireRed.gba.sav), which is still read: when only that one
 * is there it stays the save, and when both are, the one written last is (a copy synced in from a phone is newer than
 * the one the host wrote before). Another ROM beside it with the same base name (FireRed.gb, FireRed.gba) keeps the
 * whole name: <base>.sav could be either's. [out] may name a file that doesn't exist yet: the name this host writes.
 * romName: romPath's own, or the name a zipped ROM's saves go by (rom_save_name in rom_zip.h). */
static inline void pd_save_path_named(const char *dir, const char *romPath, const char *romName, char *out, size_t size) {
  char own[4096];
  if (pd_game_save_folder(dir, romName, own, sizeof own))
    dir = own; // SAVE FOLDER: the game's own folder
  snprintf(out, size, "%s/%s.sav", dir, romName);
#ifdef PD_SWITCH
  pd_rename_recover(out); // a write the console's power cut between its two renames
#endif
  const char *dot = strrchr(romName, '.');
  if (!dot || dot == romName || pd_stem_shared_named(romPath, romName))
    return;
  char base[4096];
  int n = snprintf(base, sizeof base, "%s/%.*s.sav", dir, (int)(dot - romName), romName);
  if (n < 0 || (size_t)n >= sizeof base || (size_t)n >= size)
    return; // too long to name: keep <romName>.sav
#ifdef PD_SWITCH
  pd_rename_recover(base);
#endif
  struct stat whole, plain;
  bool haveWhole = !stat(out, &whole), havePlain = !stat(base, &plain);
  if (haveWhole && (!havePlain || whole.st_mtime > plain.st_mtime))
    return; // only the old name, or it was written last
  memcpy(out, base, (size_t)n + 1); // n < size, checked above (snprintf here was a -Werror=format-truncation)
}
static inline void pd_save_path(const char *dir, const char *romPath, char *out, size_t size) {
  pd_save_path_named(dir, romPath, pd_base_name(romPath), out, size);
}

#endif
