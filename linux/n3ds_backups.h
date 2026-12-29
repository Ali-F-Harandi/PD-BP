/* Where a 3DS game's backups go: SAVES/pokedaisy-backups/3DS/<id0>/<id1>/title/<high>/<low>/data/00000001/, the console's
 * own folders under "Nintendo 3DS" (main.c's n3ds_saves_backup writes them, library.c's save tools and RESTORE BACKUP use
 * them). The two ids are 32 zeros each in Azahar and are written "0" here: spelled out, with the date in each backup's name,
 * the path passed Windows' 260 characters in a folder like Downloads\PokeDaisy-1.7.2.4-windows-x86_64\(the same again), the
 * copy failed and a game that had saved once never opened again. Now a backup's path is shorter than its save's own. */
#ifndef PD_N3DS_BACKUPS_H
#define PD_N3DS_BACKUPS_H

#include <limits.h>
#include <unistd.h>

#include "pd_fs.h"

#ifndef PATH_MAX
#define PATH_MAX 4096
#endif
#define PD_N3DS_ZERO_ID "00000000000000000000000000000000"

/* A folder's name in the backups: one of the console's all-zero ids is "0", anything else its own. */
static inline const char *pd_n3ds_backup_name(const char *name) {
  return strcmp(name, PD_N3DS_ZERO_ID) ? name : "0";
}

/* A path under "Nintendo 3DS/" as it is under the backups' 3DS/. false: too long for [out]. */
static inline bool pd_n3ds_backup_path(const char *rel, char *out, size_t size) {
  const size_t id = sizeof PD_N3DS_ZERO_ID - 1;
  size_t n = 0;
  while (*rel) {
    size_t len = strcspn(rel, "/"), put = len;
    if (len == id && !strncmp(rel, PD_N3DS_ZERO_ID, id))
      put = 1;
    if (n + put + 2 > size)
      return false;
    memcpy(out + n, rel, put);
    n += put;
    rel += len;
    if (*rel == '/')
      out[n++] = *rel++;
  }
  if (n >= size)
    return false;
  out[n] = 0;
  return true;
}

/* [from]'s files and folders moved into [to]. Nothing in [to] is ever replaced: what's there already stays in both. */
static inline void pd_n3ds_backups_move(const char *from, const char *to, int depth) {
  if (access(to, F_OK) && !pd_rename(from, to))
    return;
  DIR *d = depth < 10 ? opendir(from) : NULL;
  if (!d)
    return;
  if (access(to, F_OK) && pd_mkdir(to)) {
    closedir(d);
    return;
  }
  for (struct dirent *e; (e = readdir(d));) {
    char src[PATH_MAX * 2], dest[PATH_MAX * 2];
    if (!strcmp(e->d_name, ".") || !strcmp(e->d_name, "..") ||
        snprintf(src, sizeof src, "%s/%s", from, e->d_name) >= (int)sizeof src ||
        snprintf(dest, sizeof dest, "%s/%s", to, e->d_name) >= (int)sizeof dest)
      continue;
    pd_n3ds_backups_move(src, dest, depth + 1);
  }
  closedir(d);
  rmdir(from); // only once it is empty
}

/* The backups made before the ids were shortened, in with the others. [dir]: the backups' 3DS folder. */
static inline void pd_n3ds_backups_tidy(const char *dir) {
  char from[PATH_MAX * 2], to[PATH_MAX * 2];
  static const char *const PARENT[] = {"", "/0"};
  for (int i = 0; i < 2; i++) {
    if (snprintf(from, sizeof from, "%s%s/%s", dir, PARENT[i], PD_N3DS_ZERO_ID) >= (int)sizeof from ||
        snprintf(to, sizeof to, "%s%s/0", dir, PARENT[i]) >= (int)sizeof to)
      return;
    if (!access(from, F_OK))
      pd_n3ds_backups_move(from, to, 0);
  }
}
#endif
