/* ROMs in .zip files (the app's RomArchive): the list reads them in place, playing one unpacks it under the name its saves
 * go by (rom_save_name), which states go by too. All but rom_unzip take a loose ROM too. */
#ifndef POCKET_ROM_ZIP_H
#define POCKET_ROM_ZIP_H

#include <stdbool.h>
#include <stddef.h>

bool rom_zipped(const char *path);
/* [path]'s file name, a zip's with its ROM's extension: the library's name for it. false = a zip without a ROM. */
bool rom_name(const char *path, char *out, size_t size);
/* The ROM file name [path]'s saves go by (the app's RomArchive.saveNames): a loose ROM's own; a zip's ROM inside's, unless
 * only the zip's own name (Pack.zip -> Pack.gba) has a save, PokeDaisy's in [savesDir] (NULL: not looked at) or a shared
 * one. */
bool rom_save_name(const char *path, const char *savesDir, char *out, size_t size);
/* The ROM's bytes in pieces; false = unreadable, or [take] returned false. */
bool rom_read(const char *path, bool (*take)(void *user, const void *data, size_t n), void *user);
/* Its first [n] bytes; how many there were. */
size_t rom_head(const char *path, void *out, size_t n);
/* Unpacks to [dataDir]/unzipped, which keeps the last game only, under rom_save_name's name; its path in [out].
 * [progress] (or NULL) says how far it is, in KB, while a copy is made: that takes a while for a big ROM. */
bool rom_unzip(const char *path, const char *dataDir, const char *savesDir, void (*progress)(int done, int total), char *out,
               size_t size);

/* A whole zip of ours (an update, checked before this) into [dir], which is there and empty: folders and files as they're named,
 * runnable where the zip says so, macOS's __MACOSX/ left out. False = unreadable, a name that would leave [dir], a link, or no room:
 * what was written stays, for the caller to clear. */
bool zip_unpack(const char *zip, const char *dir);

#endif
