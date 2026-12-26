// POKéMON CENTER's RELEARN A MOVE, FORGET A MOVE and NICKNAME (HEAL THE PARTY is field_items.c's heal_party): the app's
// PokemonCenter.kt in C - each the game's own special (the Move Tutor's screen, the Move Deleter's last step, the Name
// Rater's naming screen) on the summary's Pokémon, run as a few script commands from the player's free field. Their
// functions are found in the game's specials table (pd_config's pcSpecials) by agbcc's code, the ROM's places found in
// the one pass (pd_helper_scan.c). Keep in step with PokemonCenter.kt.
#ifndef PD_CENTER_H
#define PD_CENTER_H

#include <stdbool.h>
#include <stddef.h>
#include <stdint.h>

#include "../core/pd_game.h"
#include "pd_helper_scan.h"

struct mCore;

struct pd_center {
    int forget, nickname, relearn; // the specials' indexes (what `special` takes), -1 = not in this game
    int relearnSpecial;            // Ruby / Sapphire: DisplayMoveTutorMenu's index, run by a script (-1 = none)
    uint32_t otIdNotPlayers;       // IsMonOTIDNotPlayers (NICKNAME's rule), 0 = none
    uint32_t windowFrame;          // FireRed's LoadStdWindowFrameGfx, before RELEARN's screen
    uint32_t var8004, varResult;
    uint32_t relearnInit, relearnCallback, relearnContinue; // TeachMoveRelearnerMove's task's writes
    unsigned forgetSong;           // MUS_MOVE_DELETED
};

enum pd_center_result {
    PD_CENTER_OK,          // done (FORGET), or the game's screen is on its way (NICKNAME, RELEARN)
    PD_CENTER_NOT_NOW,     // the field isn't the player's
    PD_CENTER_IN_BATTLE,
    PD_CENTER_EGG,
    PD_CENTER_TRADED,      // NICKNAME: from a trade (the Name Rater's rule)
    PD_CENTER_LAST_MOVE,   // FORGET: its only move
    PD_CENTER_LAST_SURFER, // FORGET: the party's last Surf
    PD_CENTER_PARTY_CHANGED,
    PD_CENTER_FAILED,
};

// What this ROM has ([sites] from pd_helper_sites). False when none of the three is there.
bool pd_center_find(const struct pd_config* cfg, const uint8_t* rom, size_t len, const uint32_t sites[PD_HELPER_SITES],
                    struct pd_center* out);

// NICKNAME: the game's naming screen for party slot [slot], which must still be [personality]. Between frames.
enum pd_center_result pd_center_nickname(struct mCore* core, const struct pd_config* cfg, const struct pd_center* c,
                                         const uint8_t* rom, size_t len, int slot, uint32_t personality, bool busy, bool battle);
// FORGET: move [moveIndex] (0-3) of slot [slot], which must still be [move]. [hmFree]: NO HMS NEEDED is on (nobody
// needs the last Surf then). Between frames.
enum pd_center_result pd_center_forget(struct mCore* core, const struct pd_config* cfg, const struct pd_center* c,
                                       const uint8_t* rom, size_t len, int slot, uint32_t personality, int moveIndex, int move,
                                       bool hmFree, bool busy, bool battle);
// RELEARN's first step: the checks, the controls locked, a fade to black; pd_center_relearn_finish follows TM_FADE_FRAMES
// later. Ruby / Sapphire: the tutor's script, all in one (*oneStep set, no finish). Between frames.
enum pd_center_result pd_center_relearn_start(struct mCore* core, const struct pd_config* cfg, const struct pd_center* c,
                                              const uint8_t* rom, size_t len, int slot, uint32_t personality, bool busy,
                                              bool battle, bool* oneStep);
// The screen black: the Move Tutor's screen for [slot], back to the field when it closes. If it can't start the field
// comes back as it was; [leftField]: something else took the game off the field meanwhile, then nothing at all.
bool pd_center_relearn_finish(struct mCore* core, const struct pd_config* cfg, const struct pd_center* c, int slot,
                              uint32_t personality, bool leftField);
// Why not, in the app's words ([mon]: the Pokémon's name), into [out]; NULL for PD_CENTER_OK.
const char* pd_center_reason(enum pd_center_result r, const char* mon, char* out, size_t n);

#endif
