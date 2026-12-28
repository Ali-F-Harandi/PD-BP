// JOURNEY: what a save remembers of the way so far (the app's SaveJourney, ported): the bosses beaten, the Pokémon met once,
// the Day Care, the ones roaming, the Hall of Fame and the items lying around. Read only but for BRING BACK and PUT BACK, which
// clear one flag no story script reads. No drawing here: pd_library_saves.c has the page. The lists are pd_journey_gen.c,
// written from the app's own tables by shared's JourneyTablesTest.
#ifndef PD_JOURNEY_H
#define PD_JOURNEY_H

#include <stdbool.h>
#include <stddef.h>
#include <stdint.h>

enum pd_journey_game {
    PD_JOURNEY_RUBY, PD_JOURNEY_EMERALD, PD_JOURNEY_FIRERED, PD_JOURNEY_PLATINUM, PD_JOURNEY_HEARTGOLD, PD_JOURNEY_BLACK, PD_JOURNEY_WHITE,
    PD_JOURNEY_BLACK2, PD_JOURNEY_RED, PD_JOURNEY_YELLOW, PD_JOURNEY_GOLD, PD_JOURNEY_CRYSTAL, PD_JOURNEYS,
};

// Beaten when a flag of [any] is set, or all of [all], or [unless] isn't, or variable [variable] is under [below]. A list ends
// with 0; from 0x10000 on the numbers are the badges and the National Pokédex, as the GUIDE's (GuideGen1.kt, Gen5...).
struct pd_journey_boss {
    const char *title, *where;
    const uint32_t *any, *all;
    uint32_t unless;
    int variable, below;
    bool league; // the League: won once means all of it was beaten
};
struct pd_journey_item {
    const char *place, *where; // the area, and the map in it ("" its own)
    int flag, item, quantity;
    bool hidden;
};
// A Pokémon met once: the flags for caught, gone (what the Hall of Fame's script clears) or fought (-1 = not this one's kind);
// [again]: a fought one is there on every visit while the flag is clear. Gone counts only with [needs] set, or that variable.
struct pd_journey_once {
    int gen3, national, other; // the species as Gen 3 numbers it, its National number, the second one it may be
    int caught, gone, fought;
    bool again;
    uint32_t needs;
    int needsVariable, needsValue;
};
struct pd_journey_tables {
    const struct pd_journey_boss* bosses;
    int bossCount;
    const struct pd_journey_item* items;
    int itemCount;
    const struct pd_journey_once* once;
    int onceCount;
};
extern const struct pd_journey_tables pd_journey_tables[PD_JOURNEYS];

enum pd_journey_met { PD_MET_NOT_YET, PD_MET_CAUGHT, PD_MET_FOUGHT, PD_MET_GONE };

#define PD_JOURNEY_BOSSES 40
#define PD_JOURNEY_ONCE 16
#define PD_JOURNEY_ITEMS 640
#define PD_JOURNEY_TEAMS 50

struct pd_journey_left { int species, level, levelNow; char name[40]; }; // the name as written, "" = none
struct pd_journey_day_care {
    const char* name; // where a game has two, NULL = the only one
    int count;
    struct pd_journey_left mons[2];
    bool egg;
};
struct pd_journey_roaming { int species, level, hp, maxHp; bool shiny; }; // maxHp 0 = not known
struct pd_journey_fame_mon { uint16_t species; uint8_t level; bool shiny, egg; char name[40]; };
struct pd_journey_team {
    int number;           // which win, 0 = not known
    int year, month, day; // year 0 = the game keeps no date
    int count;
    struct pd_journey_fame_mon mons[6];
};

struct pd_journey {
    const struct pd_journey_tables* t; // NULL = no lists of this game
    bool nationalIds;                  // [once]'s species by National number (the DS games)
    bool bossDone[PD_JOURNEY_BOSSES];
    int bossesDone;
    uint8_t met[PD_JOURNEY_ONCE];
    bool canReturn[PD_JOURNEY_ONCE], returned; // [returned]: one of them can come back
    // The items this cart's list has (a key item or an HM is left out), and which were picked up.
    int items, itemsTaken;
    uint16_t item[PD_JOURNEY_ITEMS]; // indexes into t->items
    bool taken[PD_JOURNEY_ITEMS];
    int dayCares;
    struct pd_journey_day_care dayCare[2];
    int roamers; // -1 = the game has none, or it was never checked
    struct pd_journey_roaming roaming[6];
    int teams; // the newest first
    struct pd_journey_team team[PD_JOURNEY_TEAMS];
    uint8_t* flags; // the save's own
};

struct pd_save;
struct pd_ds_save;
struct pd_ds_cart;
struct pd_gbs;
struct pd_ctr_save;
void pd_journey_gba(struct pd_journey* j, struct pd_save* s);
void pd_journey_ds(struct pd_journey* j, struct pd_ds_save* s, struct pd_ds_cart* cart);
void pd_journey_gb(struct pd_journey* j, struct pd_gbs* s);
// X, Y, Omega Ruby and Alpha Sapphire: the Day Care and the Hall of Fame alone. false = none of it is known (Sun and later).
bool pd_journey_ctr(struct pd_journey* j, const struct pd_ctr_save* s);

// NULL = done in the save [j] was just read from, else why not. The caller reads [j] again after.
const char* pd_journey_bring_back(struct pd_journey* j, int once);
const char* pd_journey_put_back(struct pd_journey* j, int item);

#endif
