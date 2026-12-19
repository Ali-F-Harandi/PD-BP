/* The player's game kits on the desktop and Switch versions (docs/plans/game-kits.md): the .pdkit files in the kits folders,
 * each opened with the app's caps (KitLimits) and its kit.toml read for the game being started (3ds/core/pd_kit.c). */
#ifndef POCKET_KIT_FILES_H
#define POCKET_KIT_FILES_H

#include "pd_kit.h"

/* The kit for [r] in the folders [dirs] (NULL or "" skipped): the highest version where there are several, NULL = none.
 * [why] (600 bytes): why a kit couldn't be used ("" = nothing to say), this game's own ([own]) before a file that isn't a
 * kit at all. */
struct pd_kit *pd_kit_files_find(const char *const *dirs, int count, const struct pd_kit_rom *r, char *why, bool *own);

/* A .pdkit's kit.toml, unpacked (free it); NULL and [why] (256 bytes) when the file isn't one. */
char *pd_kit_file_toml(const char *path, size_t *len, char *why);

#endif
