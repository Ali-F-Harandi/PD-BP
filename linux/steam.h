/* ADD TO STEAM: a game, or PokeDaisy itself, as one of Steam's "non-Steam games" (Linux, the Steam Deck, Windows).
 *
 * Steam keeps them in <Steam>/userdata/<account>/config/shortcuts.vdf, a small binary file it reads when it starts and
 * writes again when it closes. So: never written while Steam runs (Steam would drop the entry, and the file is its own),
 * backed up first, and every byte that isn't our entry stays as it was. A file this doesn't read whole isn't touched. */
#ifndef PD_STEAM_H
#define PD_STEAM_H

#include <stdbool.h>
#include <stddef.h>
#include <stdint.h>

enum steam_result {
  STEAM_ADDED,
  STEAM_UPDATED,    // it was there already: where it starts from was put right, and what artwork it lacked
  STEAM_NONE,       // no Steam on this computer
  STEAM_NO_ACCOUNT, // nobody has signed in to it yet
  STEAM_RUNNING,    // close it first
  STEAM_UNREADABLE, // a shortcuts file of a form this doesn't know: left alone
  STEAM_NO_BACKUP,  // the backup couldn't be made: left alone
  STEAM_FAILED,     // the file couldn't be written, or changed meanwhile: as it was
};

struct steam_shortcut {
  const char *name; // as Steam lists it
  const char *exe;  // this program (an AppImage's own file)
  const char *rom;  // the game it starts, or NULL for PokeDaisy itself
  const char *data; // --data's folder, whole: without it the saves are looked for where Steam starts the program
  const char *cover; // a PNG for the artwork, or NULL
};

/* Steam's folder ("" = none found). POKEDAISY_STEAM_DIR names one that isn't in a usual place. */
bool steam_root(char *out, size_t len);
bool steam_running(void);
/* Adds it for the account that signed in last. [backups]: a folder for the copies of Steam's file (made if needed). */
enum steam_result steam_add(const struct steam_shortcut *s, const char *backups);

/* ---- for steam_add and its test ---- */
extern bool (*steam_running_ask)(void); // steam_running, unless a test answers instead
/* [old] (NULL / 0 = no file yet) with [s] in it, malloc'd. *id: its number, which the artwork's files are named by.
 * NULL with *why = STEAM_UNREADABLE when old isn't a shortcuts file this reads to its end. */
uint8_t *steam_shortcuts_with(const uint8_t *old, size_t oldLen, const struct steam_shortcut *s, size_t *outLen, uint32_t *id,
                              enum steam_result *why);
bool steam_account(const char *root, char *out, size_t len);

#endif
