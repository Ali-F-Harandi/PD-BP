// BEST EFFORT's automatic match (the app's BestEffort.kt with RomNames.kt and RomNameTables.kt, keep them in step): an
// unknown build of a Gen 3 game is read through each config of its base game (pd_game_candidates), and the one that
// reads it is used without asking (SURE), else WHICH GAME IS THIS? tags the likely ones.
//
// A config is SURE when the running game's party reads through it and its names are the ROM's: its species sit at
// their own ids in the ROM's species table, it knows (nearly) all the ROM's species and has no fewer, its map
// sections are in the ROM (or read from it), and what it would show now (the party, their moves, the bag, the place)
// the ROM confirms. Two configs of different games both SURE: the player's call. A rebuild of a known game (its code
// loads the RAM globals elsewhere: pd_engine_sites.h) is read through that game's config moved onto them, and is that
// game's only when nearly all its names are the ROM's both ways. Not ported yet: the app's self-read expansion hacks.
#ifndef PD_BEST_EFFORT_H
#define PD_BEST_EFFORT_H

#include <stdbool.h>
#include <stddef.h>

#include "pd_game.h"
#include "pd_snapshot.h"

// What the ROM's text says about each config, worked out once per ROM (pd_be_text_build): its own names the ROM
// holds, its name tables located in it.
struct pd_be_text;
#define PD_BE_MAX 96 // the options a ROM can have (pd_ui.h's PD_GAME_OPTIONS_MAX)

struct pd_be_fit {
    const struct pd_candidate* k;
    const struct pd_config* cfg; // what it reads with: k->cfg, or k->cfg moved onto this ROM's globals (moved)
    bool moved;          // Fit.moved: a rebuild of k's game, read where the ROM's own code says its globals are
    bool ownGame;        // Fit.ownGame: not moved, or moved and the ROM's names are its own both ways
    bool party;          // the party reads through it (1 to 6 Pokémon that could be real)
    int partyCount;
    int off;             // ROM-side parts that don't hold here (DEX, GUIDE, item text, icons): fewer = this very build
    unsigned offParts, hasParts; // which ROM-side parts don't hold, and which its config has at all
    int shown, shownOf;  // of the names it would show now, how many the ROM confirms
    bool namesHold;      // Fit.namesHold
    bool mapKnown;       // its map sections come from the ROM's own region map, or their table was found in the ROM
    bool shownHolds;     // Fit.shownHolds
    bool sure;           // Fit.sure
    double covers, inRom; // the species table's share of the ROM's species it knows; the worst table's share of its names in the ROM
};

struct pd_be_verdict {
    int count;
    struct pd_be_fit fits[PD_BE_MAX]; // best first (BestEffort.evaluate's order)
    bool sawParty;
    int sure; // index into fits of the config to use without asking, -1 = none
    // Verdict.guess: no party yet, and only one game's names and map-section table are the ROM's: the config (an index
    // into fits) to read the ROM with until a party says more. -1 = none.
    int guess;
};

// [ks]: the ROM's options, in the app's order. NULL when [g] has no ROM or no candidate's names can be keyed (Japanese).
struct pd_be_text* pd_be_text_build(const struct pd_game* g, const struct pd_candidate* const* ks, int n);
void pd_be_text_free(struct pd_be_text* t);
// Reads only: the running game through each config, ranked. [g]: the game as detected (its ROM, its header).
void pd_be_evaluate(const struct pd_be_text* t, const struct pd_game* g, pd_read_fn read, void* ctx, struct pd_be_verdict* out);
// Worth a LIKELY tag (Verdict.likely): its names hold, and its party reads (or nothing's does yet).
bool pd_be_likely(const struct pd_be_verdict* v, const struct pd_be_fit* f);
// [k]'s config moved onto this ROM (a rebuild of its game: pd_engine_sites_move), owned by [t]; NULL = read as it is.
const struct pd_config* pd_be_moved(const struct pd_be_text* t, const struct pd_candidate* k);

#endif
