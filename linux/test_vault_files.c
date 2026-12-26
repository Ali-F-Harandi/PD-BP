/* vault_files.c in a folder of the test's own: the first start, the copies, a damaged file and a missing one. */
#include "vault_files.h"

#include <assert.h>
#include <dirent.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/stat.h>
#include <unistd.h>

#include "../3ds/core/pd_vault.h"
#include "pd_fs.h"
#include "save_journal.h"

static char dir[2000], file[2100], backups[2100];

static void empty(const char *path) {
  DIR *d = opendir(path);
  for (struct dirent *e; d && (e = readdir(d));) {
    char p[4200];
    if (!strcmp(e->d_name, ".") || !strcmp(e->d_name, ".."))
      continue;
    snprintf(p, sizeof p, "%s/%s", path, e->d_name);
    if (remove(p))
      empty(p), rmdir(p);
  }
  if (d)
    closedir(d);
}
static int count(const char *path, const char *with) {
  DIR *d = opendir(path);
  int n = 0;
  for (struct dirent *e; d && (e = readdir(d));)
    n += strstr(e->d_name, with) != NULL;
  if (d)
    closedir(d);
  return n;
}
static uint8_t *slurp(const char *path, size_t *len) {
  FILE *f = fopen(path, "rb");
  assert(f);
  uint8_t *b = malloc(1 << 20);
  *len = fread(b, 1, 1 << 20, f);
  fclose(f);
  return b;
}
static void spit(const char *path, const void *b, size_t len) {
  FILE *f = fopen(path, "wb");
  assert(f && fwrite(b, 1, len, f) == len && !fclose(f));
}
static void begin(void) {
  empty(dir);
  rmdir(dir);
}
/* Opens and says how it went; the bytes stay in [got]. */
static uint8_t *got;
static size_t gotLen;
static enum pd_library_vault opens(bool known) {
  free(got);
  const enum pd_library_vault how = vault_files_open(dir, known, &got, &gotLen);
  assert((got != NULL) == (how <= PD_LIBRARY_VAULT_RESTORED));
  return how;
}
static int mons(void) {
  struct pd_vault *v = NULL;
  assert(pd_vault_parse(got, gotLen, &v) == PD_VAULT_OK);
  const int n = pd_vault_count(v);
  pd_vault_free(v);
  return n;
}

int main(int argc, char **argv) {
  assert(argc == 3);
  snprintf(dir, sizeof dir, "%s", argv[1]);
  snprintf(file, sizeof file, "%s/" PD_VAULT_FILE, dir);
  snprintf(backups, sizeof backups, "%s/backups", dir);
  size_t len, l2;
  uint8_t *sample = slurp(argv[2], &len);

  // The first start makes an empty one; the next finds it and keeps a copy.
  begin();
  assert(opens(false) == PD_LIBRARY_VAULT_READY && mons() == 0);
  assert(opens(true) == PD_LIBRARY_VAULT_READY && count(backups, ".vault") == 1);
  assert(opens(true) == PD_LIBRARY_VAULT_READY && count(backups, ".vault") == 1); // the same bytes: no second copy

  // One another device wrote is opened, and copied.
  spit(file, sample, len);
  assert(opens(true) == PD_LIBRARY_VAULT_READY && mons() > 0 && gotLen == len && !memcmp(got, sample, len));
  assert(count(backups, ".vault") == 2);

  // Damaged anywhere: the newest copy that reads, the damaged file kept beside it.
  for (size_t cut = 0; cut < len; cut += len / 7) {
    uint8_t *bad = malloc(len);
    memcpy(bad, sample, len);
    if (cut)
      spit(file, bad, cut);
    else
      bad[len / 2] ^= 1, spit(file, bad, len);
    free(bad);
    assert(opens(true) == PD_LIBRARY_VAULT_RESTORED && gotLen == len && !memcmp(got, sample, len));
    uint8_t *now = slurp(file, &l2);
    assert(l2 == len && !memcmp(now, sample, len));
    free(now);
  }
  assert(count(dir, ".damaged-") >= 7);

  // Gone, with its copies there: back from them. Gone with everything: said so, and nothing made.
  remove(file);
  assert(opens(true) == PD_LIBRARY_VAULT_RESTORED && mons() > 0);
  begin();
  assert(opens(true) == PD_LIBRARY_VAULT_MISSING);
  struct stat st;
  assert(stat(dir, &st)); // not even its folder
  assert(!pd_mkdir(dir) && opens(true) == PD_LIBRARY_VAULT_MISSING && stat(file, &st));

  // Nothing reads: left as it is, until the player says to start over; then it's still beside the new one.
  spit(file, "not a vault", 11);
  assert(opens(true) == PD_LIBRARY_VAULT_DAMAGED && opens(false) == PD_LIBRARY_VAULT_DAMAGED);
  uint8_t *left = slurp(file, &l2);
  assert(l2 == 11 && !memcmp(left, "not a vault", 11));
  free(left);
  free(got);
  assert(vault_files_start_over(dir, &got, &gotLen) == PD_LIBRARY_VAULT_READY && mons() == 0 && count(dir, ".damaged-") == 1);

  // A newer PokeDaisy's is never touched.
  spit(file, "pokedaisy-vault\t99\tx\nwhatever\n", 30);
  assert(opens(true) == PD_LIBRARY_VAULT_NEWER && count(dir, ".damaged-") == 1);

  // The app's first start, stopped before it wrote anything.
  begin();
  assert(!pd_mkdir(dir));
  spit(file, "", 0);
  assert(opens(false) == PD_LIBRARY_VAULT_READY && mons() == 0);

  // Twenty copies stay, the newest numbers.
  begin();
  assert(opens(false) == PD_LIBRARY_VAULT_READY);
  for (int i = 0; i < 25; i++) {
    struct pd_vault *v = NULL;
    assert(pd_vault_parse(sample, len, &v) == PD_VAULT_OK);
    for (int k = 0, left = i + 1; left && k < pd_vault_boxes(v) * PD_VAULT_BOX; k++)
      if (pd_vault_at(v, k / PD_VAULT_BOX, k % PD_VAULT_BOX)) {
        char day[16];
        snprintf(day, sizeof day, "2026-01-%02d", i + 1);
        assert(pd_vault_take_out(v, k, "", "", day));
        left = 0;
        break;
      }
    size_t n;
    uint8_t *b = pd_vault_encode(v, &n);
    spit(file, b, n);
    free(b);
    pd_vault_free(v);
    assert(vault_files_backup(dir));
  }
  assert(count(backups, ".vault") == VAULT_COPIES && !count(backups, ".tmp"));
  char newest[2200], oldest[2200];
  snprintf(newest, sizeof newest, "%s/vault-000025.vault", backups);
  snprintf(oldest, sizeof oldest, "%s/vault-000005.vault", backups);
  assert(!stat(newest, &st) && stat(oldest, &st));

  begin();
  free(got);
  free(sample);
  printf("PASS the Vault's folder: the first start, copies, a damaged file, a missing one, a newer one\n");
  return 0;
}
