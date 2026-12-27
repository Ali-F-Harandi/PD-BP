// SHINY HUNT (the HUNT tab; the app's HuntLog.kt / ShinyHunts.kt, keep in sync): a game's hunts, the one going and the
// ones before it, counted from the samples and state loads. The log's text is the app's (HuntLog.encode), so it can move
// between them. The host keeps it per game (pd_hunt_text / pd_hunt_parse) and feeds each sample (pd_hunt_sample).
#ifndef PD_HUNT_H
#define PD_HUNT_H

#include <stdbool.h>
#include <stddef.h>
#include <stdint.h>

#include "pd_game.h"
#include "pd_snapshot.h"

enum pd_hunt_method { PD_HUNT_ENCOUNTERS, PD_HUNT_RESETS, PD_HUNT_EGGS, PD_HUNT_BY_HAND, PD_HUNT_METHODS };
enum pd_hunt_status { PD_HUNT_ACTIVE, PD_HUNT_ON_HOLD, PD_HUNT_FOUND };

#define PD_HUNTS_MAX 40   // hunts kept per game; the oldest found ones go first
#define PD_HUNT_PHASES 12 // phases kept per hunt (the newest)
#define PD_HUNT_NAME 32

// A shiny met during a hunt: its species, the count it came at, when (epoch ms).
struct pd_hunt_shiny {
    int species;
    char name[PD_HUNT_NAME];
    int count;
    int64_t at;
};

struct pd_hunt {
    int64_t id; // when it was started (epoch ms)
    int method;
    int target; // the species hunted (the game's id); 0 = any shiny ends it
    char targetName[PD_HUNT_NAME];
    int count;
    int odds; // 1 in odds a try; 0 = the game's own
    int64_t playMs;
    int status;
    int64_t ended;
    int step; // what + and - add: 1 to 6
    struct pd_hunt_shiny phases[PD_HUNT_PHASES];
    int phaseCount;
    bool hasFound;
    struct pd_hunt_shiny found;
};

// What the companion reads of a Pokémon for the counter.
struct pd_hunt_mon {
    int species;
    uint32_t key; // its personality, else a mix of what's read of it: a reset giving the same Pokémon again
    bool egg, shiny;
};

struct pd_hunt_counter {
    bool battleCounted, battleShinyReported, armed, havePending;
    int sinceBattle, foeReads;
    bool partyKnown;
    int partyCount;
    uint32_t beforeKeys[PD_PARTY_SIZE]; // the party before the last load, but the try itself
    int beforeCount;
    uint32_t partyKeys[PD_PARTY_SIZE];
    bool partyEggs[PD_PARTY_SIZE];
    uint32_t lastRoll;
    struct pd_hunt_mon pending;
};

// What one sample did: tries to add, the shiny met (species 0 = none), a reset that gave the last try's Pokémon again.
struct pd_hunt_step {
    int add;
    struct pd_hunt_mon shiny;
    bool repeat;
};

// The running game's hunts and counter (one game at a time, like pd_spoil).
struct pd_hunts {
    struct pd_hunt hunts[PD_HUNTS_MAX]; // newest first; one ACTIVE at most
    int count;
    int gameOdds;       // the game's own odds (SHINY ODDS' where it's on), for a hunt without its own
    bool dirty;         // changed since the host last wrote it
    struct pd_hunt_counter counter;
    int64_t lastSampleMs, holdUntilMs;
    uint32_t lastFrames; // the last sample's frame counter (pd_snapshot.frame), 0 = none since a start or a load
    bool shinyBattle;
};

extern struct pd_hunts pd_hunts;

#define PD_HUNT_ODDS_CHOICES 8
extern const int PD_HUNT_ODDS[PD_HUNT_ODDS_CHOICES]; // 0 (the game's) then 8192 ... 512
#define PD_HUNT_NOTICE_MS 8000
#define PD_HUNT_HOLD_MS 10000 // LOAD STATE / RESTART wait this long after a shiny shows (and through its battle)

// A new game: the log empty, the counter fresh.
void pd_hunts_reset(void);
// The active hunt, or NULL.
struct pd_hunt* pd_hunt_active(void);
// The hunt with [id], or NULL.
struct pd_hunt* pd_hunt_find(int64_t id);
int pd_hunt_odds_of(const struct pd_hunt* h); // its odds, the game's when 0

// The tab's changes. [nowMs] the wall clock.
struct pd_hunt* pd_hunt_new(int method, int target, const char* targetName, int odds, int64_t nowMs);
void pd_hunt_add(int n);                          // + / - (never below 0)
void pd_hunt_hold(struct pd_hunt* h);             // ON HOLD
void pd_hunt_resume(struct pd_hunt* h);           // ACTIVE again (the one going goes ON HOLD)
void pd_hunt_mark_found(struct pd_hunt* h, int species, const char* name, int64_t nowMs);
void pd_hunt_delete(int64_t id);
void pd_hunt_changed(void); // after editing a hunt's fields in place

// The chance of at least one shiny in [count] tries at 1 in [odds] (0..1), and the tries a [chance] takes.
double pd_hunt_chance_by(int count, int odds);
int pd_hunt_count_for(double chance, int odds);

// What the sample [s] reads for the counter: its wild foes (none in a trainer's battle) and its party.
int pd_hunt_foes(const struct pd_snapshot* s, struct pd_hunt_mon out[2]);
int pd_hunt_party(const struct pd_snapshot* s, struct pd_hunt_mon out[PD_PARTY_SIZE]);

// The counter alone (HuntCounter), pure: a load / restart (returns the tries a pending one adds), a new hunt, a sample.
int pd_hunt_counter_reset(struct pd_hunt_counter* c);
void pd_hunt_counter_restart(struct pd_hunt_counter* c);
struct pd_hunt_step pd_hunt_counter_sample(struct pd_hunt_counter* c, int method, bool inBattle, bool wild,
                                           const struct pd_hunt_mon* foes, int foeCount,
                                           const struct pd_hunt_mon* party, int partyCount);

// What a sample means for the game screen: a shiny met by the active hunt ([phase]: not its target, the hunt goes on),
// or a reset that gave the same Pokémon again ([repeat]).
struct pd_hunt_found {
    bool any, phase, repeat;
    int species, count;
};
// A fresh sample of the running game (about a second apart): the active hunt's count and time move. [reads]: the game's
// shinies are read (SHINY ALERT's games); else only the time and the buttons count.
struct pd_hunt_found pd_hunt_sample(const struct pd_game* g, const struct pd_snapshot* s, bool reads, int64_t nowMs);
// A state was loaded or the game restarted.
void pd_hunt_state_loaded(void);
// SHINY ALERT's shiny with no hunt going: held all the same.
void pd_hunt_shiny_shown(bool inBattle, int64_t nowMs);
// Whether LOAD STATE / RESTART GAME should wait: a shiny is on screen (its battle, or a few seconds after it showed).
bool pd_hunt_load_held(int64_t nowMs);

// The host's file (HuntLog.encode's text).
size_t pd_hunt_text(char* out, size_t cap);
void pd_hunt_parse(const char* text);

#endif
