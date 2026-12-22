// A pokeemerald-expansion hack nobody mapped, read without a config of its own (the app's ExpansionAuto.kt; docs/
// DEVELOPMENT.md's "Expansion hacks read by themselves"). Everything comes from the game itself: its tables from the ROM
// (the RHHEXP block's version and counts, the Game Freak header's gSpeciesInfo / gItemsInfo / gMovesInfo, each record's
// size from the names it holds, the region map's sections by their table's shape), its RAM globals from its own code
// (pd_engine_sites.h), and what a build picks freely from the running game (pd_xauto_settle: the save key the bag and
// money are hidden with, the bag's pockets, the battle's BattlePokemon size). Expansion 1.10 and later with name pointers
// in gItemsInfo; PARTY, BAG, the place's name, icons, item text and the battle's Pokemon. No DEX, GUIDE or map picture.
#ifndef PD_EXPANSION_AUTO_H
#define PD_EXPANSION_AUTO_H

#include <stdbool.h>
#include <stddef.h>
#include <stdint.h>

#include "pd_game.h"
#include "pd_snapshot.h"

struct pd_xauto {
    int major, minor, patch;
    uint32_t size;
    uint32_t speciesInfo;
    int speciesCount, speciesStride, speciesNameOff;
    uint32_t moves;
    int moveCount, moveStride;
    uint32_t items;
    int itemCount, itemStride;
    uint32_t sections;
    int sectionCount;
    uint32_t monIconPalettes, playerGenderOff;
    uint32_t moneyOff, saveBlock1PosOff; // SaveBlock1's money (right after the party), and how far past Emerald's it sits
};

// [rom] as an expansion game's, or false when it isn't one this reads (pd_xauto_why: the check that failed).
bool pd_xauto_describe(const uint8_t* rom, size_t size, struct pd_xauto* out);
int pd_xauto_why(void);

// The config [x] is read with, its globals where pd_engine_sites_find put them ([sites]); its names read from [rom] into a
// text of its own. NULL when a global it can't do without is missing, or out of memory. Freed with pd_xauto_free. The
// bag and money stay hidden until pd_xauto_settle knows the key; the battle layout is the version's likeliest until then.
struct pd_config* pd_xauto_config(const struct pd_xauto* x, const uint32_t sites[], const uint8_t* rom);
void pd_xauto_free(struct pd_config* c);

// All of it for a game nothing else reads (no config, not blocked), at its start: [g] is read with what's returned until
// pd_xauto_free, NULL when it isn't such a game. The search of its code is kept per ROM where the host keeps the ROM art.
struct pd_config* pd_xauto_setup(struct pd_game* g, struct pd_xauto* x);

// [c] fitted to the running game (reads only): the bag and money made readable once the key hiding them is known, and in a
// battle the BattlePokemon size at which the foe reads as a Pokemon of this game. True once the bag and money are known.
bool pd_xauto_settle(struct pd_config* c, const struct pd_xauto* x, pd_read_fn read, void* ctx);

#endif
