/* A sign-in kept in the data folder without its password being readable there: that folder gets copied, synced and sent
 * around. ScreenScraper wants the password itself with every request, so it has to come back out (no hash).
 * Windows encrypts it for the user's account (DPAPI). Elsewhere it's mixed with a random key of its own length, new at every
 * save, kept in the user's config folder (XDG_CONFIG_HOME or ~/.config, pokedaisy/<name>.key, 0600): the file alone tells
 * nothing, but somebody who can read the whole account still can. Where there's no folder that lasts for the key (a handheld
 * whose home is in memory), the password is kept as it was before, in a file only the user can read. */
#ifndef PD_SECRET_FILE_H
#define PD_SECRET_FILE_H

#include <stdbool.h>
#include <stddef.h>

enum { SECRET_MAX = 96 }; // the longest password with its end

/* Writes [user] and [secret] to [path], whole or not at all; an empty user removes the file and its key. */
bool secret_file_save(const char *path, const char *name, const char *user, const char *secret);
/* Reads them back; false (both empty) with no file, or one another computer or account wrote. *plain: an older version's
 * file, the password as typed: save it again. */
bool secret_file_load(const char *path, const char *name, char *user, size_t userLen, char *secret, size_t secretLen, bool *plain);

#endif
