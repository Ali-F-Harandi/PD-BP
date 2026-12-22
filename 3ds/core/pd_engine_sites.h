// A ROM nobody mapped, read by the code it shares with the games we did map (the app's EngineSites.kt and
// NativeConfig.movedTo, keep them in step): where a Gen 3 game loads each RAM global (gPlayerParty, the save block
// pointers, gBattleMons, ...) from a literal pool, the instructions around the load are the same in every build the same
// compiler made, whatever the hack moved. pd_engine_sites_gen.h holds the fingerprints of those places; each place of the
// ROM that carries one votes for "this global is my pool word".
//
// What it finds is only a claim about the ROM: BEST EFFORT reads the running game through it and keeps what holds.
#ifndef PD_ENGINE_SITES_H
#define PD_ENGINE_SITES_H

#include <stdbool.h>
#include <stddef.h>
#include <stdint.h>

#include "pd_game.h"

enum pd_es_global {
    PD_ES_ACTION_CURSOR,
    PD_ES_BAG_POCKETS,
    PD_ES_BATTLE_MONS,
    PD_ES_BATTLE_STRUCT_PTR,
    PD_ES_BATTLE_TYPE_FLAGS,
    PD_ES_BATTLER_CONTROLLER_FUNCS,
    PD_ES_BATTLER_PARTY_INDEXES,
    PD_ES_BATTLER_POSITIONS,
    PD_ES_BATTLERS_COUNT,
    PD_ES_ENEMY_PARTY,
    PD_ES_GMAIN,
    PD_ES_MAP_HEADER,
    PD_ES_MOVE_CURSOR,
    PD_ES_OBJECT_EVENTS,
    PD_ES_PARTY_MENU,
    PD_ES_PLAYER_PARTY,
    PD_ES_PLAYER_PARTY_COUNT,
    PD_ES_POKEMON_STORAGE_PTR,
    PD_ES_SAVE_BLOCK1_PTR,
    PD_ES_SAVE_BLOCK2_PTR,
    PD_ES_SENT_POKES_TO_OPPONENT,
    PD_ES_COUNT,
};

// Each global's address in [rom] (0 = not found), by enum pd_es_global. False when the table doesn't match this enum
// (a stale pd_engine_sites_gen.h). Reads only; well under a second for 32 MB.
bool pd_engine_sites_find(const uint8_t* rom, size_t size, uint32_t out[PD_ES_COUNT]);
const char* pd_engine_sites_name(int global);
// How many fingerprints the search knows: another number, and what an older one found is searched for again.
uint32_t pd_engine_sites_version(void);

// [c] rebuilt onto [found] (NativeConfig.movedTo): its layouts and ROM tables, its RAM globals where this ROM's code
// says. False (and [out] untouched) when nothing moved (the config reads the ROM as it is), when a global it can't read
// a game without wasn't found, or for a config whose bag or save blocks aren't behind those globals. What only held at
// the old build's addresses goes: a global not found reads as absent, and everything naming the old build's code (the
// battle menus' handlers, FLY, the field items, the card, the missions...) is left out.
bool pd_engine_sites_move(const struct pd_config* c, const uint32_t found[PD_ES_COUNT], struct pd_config* out);

#endif
