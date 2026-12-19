/* battery.h: a laptop's battery is BAT0 or BAT1, a handheld's whatever its charging chip's driver calls it (rk817-battery,
 * qcom-battmgr-bat, axp2202-battery, ...), so it's found by its type. A controller's or a mouse's is listed there too and
 * says its scope is Device. */
#include "battery.h"

#include <dirent.h>
#include <stdio.h>
#include <string.h>

static int read_line(const char *root, const char *name, const char *file, char *out, int size) {
  char path[512];
  *out = 0;
  if (snprintf(path, sizeof path, "%s/%s/%s", root, name, file) >= (int)sizeof path)
    return 0;
  FILE *f = fopen(path, "r");
  if (!f)
    return 0;
  if (!fgets(out, size, f))
    *out = 0;
  fclose(f);
  out[strcspn(out, "\r\n")] = 0;
  return *out != 0;
}

int pd_battery_read(const char *root, int *charging) {
  char best[128] = "";
  int charge = -1;
  *charging = 0;
  DIR *d = opendir(root);
  if (!d)
    return -1;
  for (struct dirent *e; (e = readdir(d));) {
    char line[32];
    int pct;
    if (e->d_name[0] == '.' || strlen(e->d_name) >= sizeof best)
      continue;
    if (!read_line(root, e->d_name, "type", line, sizeof line) || strcmp(line, "Battery"))
      continue;
    if (read_line(root, e->d_name, "scope", line, sizeof line) && !strcmp(line, "Device"))
      continue;
    if (!read_line(root, e->d_name, "capacity", line, sizeof line) || sscanf(line, "%d", &pct) != 1 || pct < 0)
      continue;
    // The folder comes in any order: the first by name, so two batteries (a ThinkPad's) don't take turns.
    if (charge >= 0 && strcmp(e->d_name, best) > 0)
      continue;
    strcpy(best, e->d_name);
    charge = pct > 100 ? 100 : pct;
  }
  closedir(d);
  char state[32];
  if (charge >= 0 && read_line(root, best, "status", state, sizeof state))
    *charging = !strcmp(state, "Charging");
  return charge;
}
