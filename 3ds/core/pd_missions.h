// MISSIONS: a game's own mission log (the app's Missions.kt, MissionLogs.read, RomMissionText and ThumbEval): Unbound's
// Mission Log, the expansion quest menu (Lazarus, Super Mariomon) and a list of flag quests (Odyssey). Everything the
// config knows is an address (its `missions` record, pd_game.h's mission* fields); the words are read from the ROM.
#ifndef PD_MISSIONS_H
#define PD_MISSIONS_H

#include <stdbool.h>
#include <stddef.h>
#include <stdint.h>

#include "pd_game.h"
#include "pd_snapshot.h"

#define PD_MISSIONS_MAX 96
#define PD_MISSION_ITEMS_MAX 64

enum pd_mission_layout { PD_MISSION_LAYOUT_UNBOUND, PD_MISSION_LAYOUT_QUEST_MENU, PD_MISSION_LAYOUT_FLAG_QUESTS };
enum pd_mission_kind {
    PD_MISSION_KIND_TEXT, PD_MISSION_KIND_STAGES, PD_MISSION_KIND_STAT, PD_MISSION_KIND_COUNT, PD_MISSION_KIND_CHECKLIST,
    PD_MISSION_KIND_STORY,
};
// INACTIVE: a quest menu's quest given but not under way (the game lists it).
enum pd_mission_state { PD_MISSION_ACTIVE, PD_MISSION_REWARD, PD_MISSION_DONE, PD_MISSION_INACTIVE };

// One record of the table, as the ROM has it (MissionRecord).
struct pd_mission_record {
    int index;
    uint32_t name, data; // data: kind 0's description, else the kind's block
    int variable, activeAt, rewardAt, doneAt, person, mapsec, kind;
    uint32_t place, doneText; // the quest menu's: where it is (a text) and its text once done
    int unlockFlag, doneFlag; // a flag quest's
    int category;             // which of the table's lists it's in
    int itemCount, itemFirst; // its checklist / sub-quests in the item pool
    int stageCount, stageFirst;
};

// A checklist mission's item (MissionItem): done once its flag is set or its Pokémon caught; a quest menu's sub-quest.
struct pd_mission_item {
    uint32_t name, text, place; // name 0 = its Pokémon's name
    int key, icon, mapsec;
    bool iconIsSpecies, keyIsSpecies;
};

// A started mission as the save has it now (Mission).
struct pd_mission {
    int index, value, category;
    enum pd_mission_state state;
    uint32_t text;       // the description shown now
    int64_t number;      // what {FD}02 reads in text (-1 = none)
    int64_t remaining;   // the "Remaining: N" under it (-1 = none)
    int itemCount;
    uint64_t itemsDone;  // a checklist's items, bit i = item i done
};

// The log (MissionLog): the story (if started) with the start menu's line for where the player is, then the missions
// started, in the table's order.
struct pd_mission_log {
    bool valid, hasStory, hasLine;
    struct pd_mission story;
    uint32_t lineText;
    int lineMapsec; // -1 = none
    int count, doneCount;
    struct pd_mission missions[PD_MISSIONS_MAX];
    char player[24], rival[24]; // what the texts print for {FD}01 / {FD}06
};

bool pd_missions_supported(const struct pd_game* g);
// The table's records (read from the ROM once per ROM), record i at index i; 0 when the ROM doesn't have it there.
int pd_mission_records(const struct pd_game* g, const struct pd_mission_record** out);
// A record's checklist items / sub-quests.
int pd_mission_items(const struct pd_game* g, int index, const struct pd_mission_item** out);
// The log the save in RAM makes of the game's table (log->valid false: nothing to read yet).
void pd_missions_read(struct pd_mission_log* log, const struct pd_game* g, pd_read_fn read, void* ctx);

// The ROM's text at ptr as one paragraph, its {FD} placeholders filled (01 the player, 06 the rival, 02 / 03 extra);
// "" when there's none or it isn't text (a line the game builds in code).
void pd_mission_text(const struct pd_game* g, uint32_t ptr, const struct pd_mission_log* log, const char* extra, char* out,
                     size_t len);
// What a mission says now (its stage's text, {FD}02 its number).
void pd_mission_description(const struct pd_game* g, const struct pd_mission_log* log, const struct pd_mission* m, char* out,
                            size_t len);
// The game's "Remaining: N" ("" = none) and "Return to <place> to receive your reward!".
void pd_mission_remaining(const struct pd_game* g, const struct pd_mission* m, char* out, size_t len);
void pd_mission_reward(const struct pd_game* g, const struct pd_mission_log* log, const char* place, char* out, size_t len);
// Where a mission is: the quest menu's place text, else its map section's name ("" = none).
void pd_mission_place(const struct pd_game* g, const struct pd_mission_record* r, char* out, size_t len);
// A checklist item's name (its own, else its Pokémon's) and text.
void pd_mission_item_name(const struct pd_game* g, const struct pd_mission_item* it, char* out, size_t len);

// The game's own Thumb code run on the side (ThumbEval): reads from the ROM and RAM, writes into an overlay of its own,
// the hooked calls answered by C. Returns false when it couldn't run to the return (ARM code, SWI, an address it can't
// read, too many steps). The out values are read back with pd_thumb_read.
struct pd_thumb_hook {
    uint32_t addr; // Thumb bit ignored
    int32_t (*fn)(void* ctx, const int32_t args[4]);
};
bool pd_thumb_call(const struct pd_game* g, pd_read_fn read, void* ctx, const struct pd_thumb_hook* hooks, int hookCount,
                   void* hookCtx, uint32_t fn, const int32_t* args, int argc, int32_t* result);
// A byte / word of the last call's memory (its overlay over the ROM and RAM); false if unreadable.
bool pd_thumb_read(uint32_t addr, int size, uint32_t* out);
#define PD_THUMB_SCRATCH 0x0F000000u

#endif
