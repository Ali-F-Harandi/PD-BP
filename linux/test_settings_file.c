/* SETTINGS FILE (settings_file.c): an export holds every settings file and none of the secrets; an import puts them
 * back, keeps this device's window and missing folders, drops a game's own settings the bundle hasn't got, leaves the
 * backup, and refuses what isn't a bundle or a path outside its list. */
#include <assert.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

#include "pd_fs.h"
#include "settings_file.h"

static void put(const char *path, const char *text) {
  FILE *f = fopen(path, "wb");
  assert(f);
  fputs(text, f);
  fclose(f);
}

static char *get(const char *path) {
  static char buf[1 << 16];
  FILE *f = fopen(path, "rb");
  if (!f)
    return NULL;
  size_t n = fread(buf, 1, sizeof buf - 1, f);
  fclose(f);
  buf[n] = 0;
  return buf;
}

static bool exists(const char *path) {
  FILE *f = fopen(path, "rb");
  if (f)
    fclose(f);
  return f != NULL;
}

int main(int argc, char **argv) {
  const char *base = argc > 1 ? argv[1] : "settings-file-test";
  char data[512], saves[512], p[1024];
  snprintf(data, sizeof data, "%s/DATA", base);
  snprintf(saves, sizeof saves, "%s/DATA/saves", base);
  pd_mkdir(base);
  pd_mkdir(data);
  pd_mkdir(saves);
  snprintf(p, sizeof p, "%s/pokedaisy", saves), pd_mkdir(p);
  snprintf(p, sizeof p, "%s/pokedaisy/games", saves), pd_mkdir(p);
  snprintf(p, sizeof p, "%s/pokedaisy/cheats", saves), pd_mkdir(p);
  snprintf(p, sizeof p, "%s/pokedaisy-ds", saves), pd_mkdir(p);
  // Leftovers of an earlier run: every settings file in DATA.
  DIR *d = opendir(data);
  for (struct dirent *e; d && (e = readdir(d));)
    if (!strncmp(e->d_name, PD_SETTINGS_FILE_PREFIX, strlen(PD_SETTINGS_FILE_PREFIX))) {
      snprintf(p, sizeof p, "%s/%s", data, e->d_name);
      remove(p);
    }
  if (d)
    closedir(d);
  snprintf(p, sizeof p, "%s/pokedaisy/games/0BADC0DE.ini", saves), remove(p);

  snprintf(p, sizeof p, "%s/host.ini", data);
  put(p, "ff_speed=4\nwindow=1280x720\nmaximized=0\nrom_dir=/no/such/folder/here\n");
  snprintf(p, sizeof p, "%s/library.txt", data);
  put(p, "view=1\nfav\t1\tFireRed.gba\n");
  snprintf(p, sizeof p, "%s/ra.ini", data);
  put(p, "token=SECRET\n");
  snprintf(p, sizeof p, "%s/pokedaisy/settings.ini", saves);
  put(p, "theme=12\r\ndarkmode=1\r\n");
  snprintf(p, sizeof p, "%s/pokedaisy/games/1A2B3C4D.ini", saves);
  put(p, "thisgame=1\nff_speed=2\n");
  snprintf(p, sizeof p, "%s/pokedaisy/cheats/1A2B3C4D.cheats", saves);
  put(p, "# Infinite money\n=== not a header\n");
  snprintf(p, sizeof p, "%s/pokedaisy-ds/settings.ini", saves);
  put(p, "dslayout=2\n");

  char name[96];
  int n = pd_settings_file_export(data, saves, 1765843200 /* 2025-12-16 */, NULL, name, sizeof name);
  assert(n == 6);
  assert(!strncmp(name, PD_SETTINGS_FILE_PREFIX "-20", strlen(PD_SETTINGS_FILE_PREFIX) + 3));
  snprintf(p, sizeof p, "%s/%s", data, name);
  const char *bundle = get(p);
  assert(bundle && !strncmp(bundle, "POKEDAISY SETTINGS 1\n", 21));
  assert(strstr(bundle, "=== data/host.ini\n|ff_speed=4\n"));
  assert(strstr(bundle, "=== saves/pokedaisy/settings.ini\n|theme=12\n|darkmode=1\n")); // CRLF read as lines
  assert(strstr(bundle, "|=== not a header\n"));
  assert(!strstr(bundle, "SECRET"));

  // Another device's own values, then the import.
  snprintf(p, sizeof p, "%s/host.ini", data);
  put(p, "ff_speed=8\nwindow=1920x1080\nmaximized=1\nrom_dir=/mine\n");
  snprintf(p, sizeof p, "%s/pokedaisy/settings.ini", saves);
  put(p, "theme=1\n");
  snprintf(p, sizeof p, "%s/pokedaisy/games/0BADC0DE.ini", saves);
  put(p, "thisgame=1\n");
  snprintf(p, sizeof p, "%s/pokedaisy/cheats/1A2B3C4D.cheats", saves);
  put(p, "# changed\n");
  int w = pd_settings_file_import(data, saves, name);
  assert(w == 6);
  snprintf(p, sizeof p, "%s/host.ini", data);
  const char *host = get(p);
  assert(strstr(host, "ff_speed=4\n"));
  assert(strstr(host, "window=1920x1080\n") && strstr(host, "maximized=1\n") && !strstr(host, "1280x720"));
  assert(strstr(host, "rom_dir=/mine\n") && !strstr(host, "/no/such"));
  snprintf(p, sizeof p, "%s/pokedaisy/settings.ini", saves);
  assert(!strcmp(get(p), "theme=12\ndarkmode=1\n"));
  snprintf(p, sizeof p, "%s/pokedaisy/cheats/1A2B3C4D.cheats", saves);
  assert(!strcmp(get(p), "# Infinite money\n=== not a header\n"));
  snprintf(p, sizeof p, "%s/pokedaisy/games/0BADC0DE.ini", saves);
  assert(!exists(p)); // a game's own settings the bundle hasn't got: gone (kept in the backup)
  snprintf(p, sizeof p, "%s/" PD_SETTINGS_FILE_BACKUP, data);
  const char *backup = get(p);
  assert(backup && strstr(backup, "=== saves/pokedaisy/games/0BADC0DE.ini\n"));

  // The list: newest first, the backup last.
  char names[PD_SETTINGS_FILE_MAX][96];
  snprintf(p, sizeof p, "%s/" PD_SETTINGS_FILE_PREFIX "-2020-01-01.txt", data);
  put(p, "POKEDAISY SETTINGS 1\n");
  int count = pd_settings_file_list(data, names, PD_SETTINGS_FILE_MAX);
  assert(count == 3 && !strcmp(names[0], name) && !strcmp(names[2], PD_SETTINGS_FILE_BACKUP));
  char label[64];
  pd_settings_file_label(names[1], label, sizeof label);
  assert(!strcmp(label, "2020-01-01"));
  pd_settings_file_label(names[2], label, sizeof label);
  assert(!strcmp(label, "BEFORE THE LAST IMPORT"));

  // Not a bundle, or a path out of its list: nothing written there.
  snprintf(p, sizeof p, "%s/" PD_SETTINGS_FILE_PREFIX "-bad.txt", data);
  put(p, "something else\n=== data/host.ini\n|x=1\n");
  assert(pd_settings_file_import(data, saves, PD_SETTINGS_FILE_PREFIX "-bad.txt") == -1);
  assert(pd_settings_file_import(data, saves, "../host.ini") == -1);
  snprintf(p, sizeof p, "%s/" PD_SETTINGS_FILE_PREFIX "-evil.txt", data);
  put(p, "POKEDAISY SETTINGS 1\n=== data/ra.ini\n|token=STOLEN\n=== saves/pokedaisy/games/../../x.ini\n|a=1\n"
         "=== saves/pokedaisy/settings.ini\n|theme=3\n");
  assert(pd_settings_file_import(data, saves, PD_SETTINGS_FILE_PREFIX "-evil.txt") == 1);
  snprintf(p, sizeof p, "%s/ra.ini", data);
  assert(!strcmp(get(p), "token=SECRET\n"));
  snprintf(p, sizeof p, "%s/x.ini", saves);
  assert(!exists(p));
  printf("PASS settings file: export, import, the backup, the list, refusals\n");
  return 0;
}
