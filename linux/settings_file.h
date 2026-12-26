/* SETTINGS FILE (the game list's SETTINGS > APP): every setting of this host and its cores in one text file, the app's
 * SettingsFile.kt for the desktop. EXPORT writes DATA/pokedaisy-settings-<yyyy-mm-dd>.txt; IMPORT puts one back, the
 * settings it replaces kept first as DATA/pokedaisy-settings-backup.txt, then the host starts again.
 *
 * What goes in: host.ini, the game list's library.txt (views, favorites, names) and library-titles.txt, and from the
 * saves folder the cores' pokedaisy/settings.ini, pokedaisy-ds/settings.ini, each game's own settings (a .ini each in games)
 * and the cheat files (the .cheats files in pokedaisy/cheats). Never ra.ini, the cloud's keys or a cover key (files of their own),
 * nor games, saves, states or hunts. On import the window's size and place stay this device's, and a games or saves
 * folder this device doesn't have stays as it was. A file in a bundle is written only to one of those paths. */
#ifndef PD_SETTINGS_FILE_H
#define PD_SETTINGS_FILE_H

#include <stdbool.h>
#include <stddef.h>
#include <time.h>

#define PD_SETTINGS_FILE_PREFIX "pokedaisy-settings"
#define PD_SETTINGS_FILE_BACKUP "pokedaisy-settings-backup.txt"
#define PD_SETTINGS_FILE_MAX 16
/* Which files go in: NULL-terminated lists, each path "data/..." (dataDir) or "saves/..." (savesDir). A folder's files
 * whose names end with `ext` go in whole; an `owned` folder's files the bundle doesn't have are removed on import (a game's
 * own settings: none in the bundle = the bundle's every-game value). `host`'s lines starting with a localKeys entry stay
 * this device's, and a folderKeys line is kept only where this device has the folder. The desktop's is the default; the 3DS
 * and the Vita give their own (pd_settings_file_use). */
struct pd_settings_file_folder {
  const char *dir, *ext;
  bool owned;
};
struct pd_settings_file_layout {
  const char *const *files;
  const struct pd_settings_file_folder *folders;
  const char *host;
  const char *const *localKeys, *const *folderKeys;
};
void pd_settings_file_use(const struct pd_settings_file_layout *layout);

/* Writes the bundle into dataDir (name: today's, or `name` when not NULL) and puts its file name in out. Returns how
 * many files went in, 0 when nothing could be written. */
int pd_settings_file_export(const char *dataDir, const char *savesDir, time_t now, const char *name, char *out, size_t outLen);
/* The bundles in dataDir, newest first (the backup last), up to max names. */
int pd_settings_file_list(const char *dataDir, char names[][96], int max);
/* A bundle's row in IMPORT's list: its date, or BEFORE THE LAST IMPORT for the backup. */
void pd_settings_file_label(const char *name, char *out, size_t len);
/* Puts the bundle dataDir/name back (the current settings saved as the backup first). Returns how many files were
 * written, -1 when the file isn't a settings file. */
int pd_settings_file_import(const char *dataDir, const char *savesDir, const char *name);

#endif
