/* rename() for the whole .nro (linked with -Wl,--wrap=rename, switch/CMakeLists.txt): the Switch's SD card (libnx's
 * fsdev, Horizon's RenameFile) refuses to rename onto a file that is already there, so every write that goes through a
 * temporary file kept only its first version. In 1.7.1-beta.2 that was every settings file after the first save: the
 * DS companion's SETTINGS said "Could not save settings", and the GBA / Game Boy core's settings.ini (3ds/core's
 * pd_settings_save), the flight areas and the NUZLOCKE runs never changed again. The cores call plain rename (their
 * objects aren't built with PD_SWITCH, so linux/pd_fs.h's pd_rename was the host's alone); wrapping it here covers
 * every caller, the cores, mGBA and melonDS included.
 *
 * The file in place steps aside as <to>.old first and goes only once the new one is in; a failed second step puts it
 * back (linux/pd_fs.h's pd_rename, whose pd_rename_recover brings a save back from <to>.old after a power cut). */
#include <stdio.h>
#include <sys/stat.h>

int __real_rename(const char *from, const char *to);

int __wrap_rename(const char *from, const char *to) {
  if (!__real_rename(from, to))
    return 0;
  struct stat st;
  if (stat(to, &st) || !S_ISREG(st.st_mode))
    return -1; // not "the target is there": the first answer stands
  char old[4200];
  if (snprintf(old, sizeof old, "%s.old", to) >= (int)sizeof old)
    return -1;
  remove(old);
  if (__real_rename(to, old))
    return -1;
  if (__real_rename(from, to)) {
    __real_rename(old, to);
    return -1;
  }
  remove(old);
  return 0;
}
