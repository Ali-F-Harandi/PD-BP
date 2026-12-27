/* Putting an update in place (update.c): the new version's files, already checked and unpacked, swapped for the ones there. No
 * window and no network here (test_update_files.c).
 *
 * All of it happens in one folder beside the program, [stage] (".pokedaisy-update"), so every step is a rename on one drive:
 *   new/       what the zip held
 *   old/       the files that were there, until the next start
 *   swapping   the names being swapped, only while that goes on: found at a start, the swap was cut off and is undone
 * The program itself goes last, so whatever starts after a cut is still the old one, which puts its files back. */
#ifndef POCKET_UPDATE_FILES_H
#define POCKET_UPDATE_FILES_H

#include <stdbool.h>
#include <stddef.h>

/* The one folder [dir] holds (a zip of ours has all it holds in one), its name in [out]; false = none, or more than that. */
bool update_only_folder(const char *dir, char *out, size_t size);
/* Every entry of [from] put in [to], [last] (the program's name, which must be there) after all others. An entry named DATA is
 * refused: that's the player's. On any failure all is put back as it was and it's false. */
bool update_swap(const char *stage, const char *from, const char *to, const char *last);
/* At a start: undoes a swap that was cut off (true), and clears [stage]. */
bool update_recover(const char *stage, const char *to);
/* Deletes a folder and what's in it, never through a link. */
void update_clear(const char *dir);

#endif
