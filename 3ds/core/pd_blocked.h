// Games PokeDaisy doesn't read, at their makers' request: the app's BlockedGames, whose list pd_blocked_gen.c is made from.
// Such a game plays as a plain game: the companion shows the maker's reason in place of every tab but SETTINGS, nothing
// guesses or offers another game's reading, and none of the game features run (EXPAND, the field reads, the HUD, the quick
// menu, FLY, the makeover, the game-option patches, a game kit).
#ifndef PD_BLOCKED_H
#define PD_BLOCKED_H

#include <stdbool.h>
#include <stddef.h>
#include <stdint.h>

#define PD_BLOCKED_ROMS 8 // one game's builds, and the end

struct pd_blocked_game {
    const char *title, *reason; // the reason is an English line pd_tr translates
    const char *action, *url;   // its one link: the button's label and where it goes; NULL = none
    const char* sha1s[PD_BLOCKED_ROMS];
    uint32_t crc32s[PD_BLOCKED_ROMS];
};
extern const struct pd_blocked_game pd_blocked_games[]; // a NULL title ends it

// Whether the list is kept (the app's BlockedGames.enforced): true in every build. The tests that read these games' fixtures
// turn it off.
extern bool pd_blocked_enforced;

// The listed game this ROM is, by its whole file's hash; NULL = none.
const struct pd_blocked_game* pd_blocked_sha1(const char* sha1);
const struct pd_blocked_game* pd_blocked_crc(uint32_t crc32);

#endif
