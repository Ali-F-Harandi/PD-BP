/* n3ds_backups.h: a 3DS game's backups fit Windows' path limit where its save does, and older ones move in. argv[1]: a folder
 * of the build's, made here. */
#include "n3ds_backups.h"

#include <assert.h>
#include <stdlib.h>

#define ID PD_N3DS_ZERO_ID
#define SAVE "/title/00040000/0011c400/data/00000001"

static void folders(const char *path) {
  char p[PATH_MAX];
  snprintf(p, sizeof p, "%s", path);
  for (char *c = p + 1; *c; c++)
    if (*c == '/') {
      *c = 0;
      pd_mkdir(p);
      *c = '/';
    }
  pd_mkdir(p);
}
static void put(const char *dir, const char *in, const char *name, const char *text) {
  char p[PATH_MAX * 2];
  snprintf(p, sizeof p, "%s%s", dir, in);
  folders(p);
  snprintf(p, sizeof p, "%s%s/%s", dir, in, name);
  FILE *f = fopen(p, "wb");
  assert(f && fputs(text, f) >= 0 && !fclose(f));
}
static bool holds(const char *dir, const char *in, const char *name, const char *text) {
  char p[PATH_MAX * 2], got[64] = "";
  snprintf(p, sizeof p, "%s%s/%s", dir, in, name);
  FILE *f = fopen(p, "rb");
  if (!f)
    return false;
  const size_t n = fread(got, 1, sizeof got - 1, f);
  fclose(f);
  return n == strlen(text) && !strcmp(got, text);
}

int main(int argc, char **argv) {
  assert(argc > 1);
  char out[PATH_MAX], small[12];
  assert(!strcmp(pd_n3ds_backup_name(ID), "0") && !strcmp(pd_n3ds_backup_name("title"), "title"));
  assert(pd_n3ds_backup_path(ID "/" ID SAVE "/main", out, sizeof out) && !strcmp(out, "0/0" SAVE "/main"));
  assert(pd_n3ds_backup_path("0123456789abcdef0123456789abcdef/x", out, sizeof out) && !strcmp(out, "0123456789abcdef0123456789abcdef/x"));
  assert(pd_n3ds_backup_path("", out, sizeof out) && !*out);
  assert(!pd_n3ds_backup_path(ID "/" ID SAVE "/main", small, sizeof small));

  // The two reports' folder (PD-TEW8UR, PD-DSMAHL): the longest file a backup writes, against the save it copies.
  const char *saves = "C:/Users/someone/Downloads/PokeDaisy-1.7.2.4-windows-x86_64/PokeDaisy-1.7.2.4-windows-x86_64/saves";
  const char *files[][2] = {{SAVE "/main", SAVE "/main.backup-20261227-181514a.sav.tmp"},
                            {"/title/00040000/0011c400/data/00000001.metadata", "/title/00040000/0011c400/data/00000001.backup-20261227-181514a.metadata.tmp"}};
  for (size_t i = 0; i < sizeof files / sizeof *files; i++) {
    char rel[PATH_MAX];
    snprintf(rel, sizeof rel, ID "/" ID "%s", files[i][1]);
    assert(pd_n3ds_backup_path(rel, out, sizeof out));
    const size_t before = strlen(saves) + strlen("/pokedaisy-backups/3DS/") + strlen(rel);
    const size_t now = strlen(saves) + strlen("/pokedaisy-backups/3DS/") + strlen(out);
    const size_t save = strlen(saves) + strlen("/Azahar/sdmc/Nintendo 3DS/" ID "/" ID) + strlen(files[i][0]);
    assert(before >= 260 && now < 260 && now < save);
  }

  char dir[PATH_MAX];
  snprintf(dir, sizeof dir, "%s/%d/3DS", argv[1], (int)getpid());
  folders(dir);
  pd_n3ds_backups_tidy(dir); // nothing there yet
  put(dir, "/" ID "/" ID SAVE, "main.backup-1.sav", "one");
  pd_n3ds_backups_tidy(dir);
  assert(holds(dir, "/0/0" SAVE, "main.backup-1.sav", "one"));
  assert(!holds(dir, "/" ID "/" ID SAVE, "main.backup-1.sav", "one"));
  // An older version ran in between: its backups join the others, and none of either is lost or replaced.
  put(dir, "/" ID "/" ID SAVE, "main.backup-1.sav", "another");
  put(dir, "/" ID "/" ID SAVE, "main.backup-2.sav", "two");
  put(dir, "/" ID "/" ID "/title/00040000/00055d00/data/00000001", "main.backup-3.sav", "three");
  pd_n3ds_backups_tidy(dir);
  assert(holds(dir, "/0/0" SAVE, "main.backup-1.sav", "one"));
  assert(holds(dir, "/0/0" SAVE, "main.backup-2.sav", "two"));
  assert(holds(dir, "/0/0/title/00040000/00055d00/data/00000001", "main.backup-3.sav", "three"));
  // the one with a taken name is still somewhere
  assert(holds(dir, "/" ID "/" ID SAVE, "main.backup-1.sav", "another") || holds(dir, "/0/" ID SAVE, "main.backup-1.sav", "another"));
  pd_n3ds_backups_tidy(dir);
  assert(holds(dir, "/0/0" SAVE, "main.backup-1.sav", "one"));
  puts("n3ds backups: ok");
  return 0;
}
