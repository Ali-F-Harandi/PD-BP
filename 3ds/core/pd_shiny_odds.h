// SHINY ODDS for the GBA games (the app's ShinyOdds.kt: Target, Roller, shinyPersonality, rerollChance; keep in sync).
// A wild or legendary foe new in gEnemyParty, still before the battle draws it, is made shiny at the odds the player
// picked: its personality swapped for one shiny for the player's ID that keeps nature, gender, ability, UNOWN's letter and
// WURMPLE's branch, the substructs reordered and encrypted again. A caught one stays shiny with the setting off.
// Starters and gifts too on the retail carts (GiftWatch): a Pokémon new to the player's party, made just now, rolled the same.
#pragma once
#include <stdbool.h>
#include <stdint.h>
#include "pd_game.h"
#include "pd_binput.h" // pd_write_fn
#include "pd_snapshot.h"

#ifdef __cplusplus
extern "C" {
#endif

#define PD_SHINY_ODDS_CHOICES 11
// The choices (the app's ShinyOdds.CHOICES but its 256): the game's own 1 in 8192, then 4096, 1024, 512, 128 and down to
// every one. Settings files keep the index, so a new choice only ever goes at the end.
extern const int pd_shiny_odds[PD_SHINY_ODDS_CHOICES];

#define PD_SHINY_SLOTS 2       // a wild battle's foe is slot 0, a double's second slot 1
#define PD_SHINY_RECORD_MAX 104 // the longest party record read (Quetzal's / Rogue's)

struct pd_shiny_target {
    uint32_t enemyParty, saveBlock2Ptr, inBattle;
    bool saveBlock2Static, plaintext, national;
    uint32_t trainerIdOff;
    int shinyBelow, stride, plainSpecies, flags, eggMask, badEggMask, eggIvWord, shinyModifier, shinyBits;
    unsigned speciesMask, shinyBitsMask, shinyBitSet;
    // Starters and gifts (GiftWatch): gPlayerParty (0 = foes only), the daycare's two records in SaveBlock1 (daycareOff
    // -1 = not known) and the PC's boxes (storagePtr 0 = not read), which tell a new Pokémon from one the player had.
    uint32_t playerParty, saveBlock1Ptr, storagePtr;
    int daycareOff, daycareStride, storageBoxes, storageRecord, storageMonsOff;
    bool storageDirect;
};
// [g]'s target (the app's Poller.knownShinyTarget + targetFor): a GBA game whose hash gave it a shiny check, not a guess.
bool pd_shiny_target(const struct pd_game* g, struct pd_shiny_target* t);

#define PD_SHINY_KNOWN 4096 // the personality + OT IDs seen this session (open addressing; seeded again when 3/4 full)
struct pd_shiny_gifts {
    uint64_t known[PD_SHINY_KNOWN];
    int knownCount, frames;
    bool seeded, emptyOnField;
    uint8_t settling[PD_PARTY_SIZE][PD_SHINY_RECORD_MAX];
    bool settlingHas[PD_PARTY_SIZE], cameOnField[PD_PARTY_SIZE];
};
struct pd_shiny_roller {
    uint64_t seen[PD_SHINY_SLOTS];
    uint8_t settling[PD_SHINY_SLOTS][PD_SHINY_RECORD_MAX];
    bool settlingHas[PD_SHINY_SLOTS];
    uint64_t rng;
    struct pd_shiny_gifts gifts;
};
void pd_shiny_roller_reset(struct pd_shiny_roller* r, uint64_t seed);
// What it knew of the game may be stale (a state was loaded, it was off for a while): the gifts' watch looks again.
void pd_shiny_roller_forget(struct pd_shiny_roller* r);
// One frame: returns how many Pokémon it made shiny. [odds] 1 in it (8192 = the game's own: nothing changes). [onField]:
// the player's field screen is up (a gift's script runs there; the PC's, the party menu's and a loading save's don't).
int pd_shiny_tick(struct pd_shiny_roller* r, const struct pd_shiny_target* t, int odds, bool onField, pd_read_fn read,
                  pd_write_fn write, void* ctx);

// The chance a foe that isn't shiny by itself is made shiny, so all come out at 1 in [odds] (0 when the game's are as good).
double pd_shiny_reroll_chance(int odds, int shinyBelow);
// A personality shiny for [otId] deciding everything [old] did for [species], picked by [rng]; false if there's none.
bool pd_shiny_personality(uint32_t old, uint32_t otId, int species, bool national, uint64_t* rng, uint32_t* out);

#ifdef __cplusplus
}
#endif
