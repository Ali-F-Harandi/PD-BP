// The player's settings in a small text file (key=value lines), read at start
// and written on each change. Unknown keys and bad values fall back to the
// defaults, so an old or hand-edited file never breaks a start.
#ifndef PD_SETTINGS_H
#define PD_SETTINGS_H

#include <stdbool.h>

#include "pd_ui.h"

void pd_settings_defaults(struct pd_settings* s);
// Missing file = defaults (and false).
bool pd_settings_load(struct pd_settings* s, const char* path);
bool pd_settings_save(const struct pd_settings* s, const char* path);

// Per-game settings (the app's SETTINGS FOR, PerGameSettings): a game's own file ([gamePath], key=value lines like
// settings.ini) holds only the keys it has its own value of, every one of them a per-game key.
bool pd_settings_per_game_key(const char* key);
// The settings every game uses from [path], [gamePath]'s own values over them. False if [path] isn't there.
bool pd_settings_load_game(struct pd_settings* s, const char* path, const char* gamePath);
// Writes [s] back: a key [gamePath] already holds goes there, and with [thisGame] (SETTINGS FOR: THIS GAME) also a
// per-game key whose value differs from [path]'s; everything else goes to [path]. A game file left empty is removed.
bool pd_settings_save_game(const struct pd_settings* s, const char* path, const char* gamePath, bool thisGame);
// A host's own per-game keys beside these (the DS core's ds_layout ...): a NULL-ended list it keeps alive, or NULL.
void pd_settings_extra_game_keys(const char* const* keys);
// [path] with [gamePath]'s own values over it, written to [merged] for a host that reads more than pd_settings from
// the file (the caller removes it); false (and nothing written) when the game has no file of its own.
bool pd_settings_merge_game(const char* path, const char* gamePath, const char* merged);
// pd_settings_save_game for a host that writes more than pd_settings: [full] is the whole file as it would be for every
// game, split between [path] and [gamePath] the same way.
bool pd_settings_store_game(const char* full, const char* path, const char* gamePath, bool thisGame);
// The keys [gamePath] holds, as " key key ... " in [out] (empty: none); how many.
int pd_settings_game_keys(const char* gamePath, char* out, int outSize);
// SETTINGS FOR, kept in the game's file (thisgame=1): whether THIS GAME is picked; set it.
bool pd_settings_game_this(const char* gamePath);
bool pd_settings_set_game_this(const char* gamePath, bool thisGame);
// RESET THIS GAME: every one of the game's own values gone (SETTINGS FOR stays).
bool pd_settings_reset_game(const char* gamePath);

#endif
