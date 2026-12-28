// Black 2 / White 2's Memory Link on a save file (the app's SaveMemoryLink; docs/notes/saves.md "Memory Link in the save editor"):
// what a Black or White save remembers, put in the sequel's save the way the games' own link does it. It lives outside the two
// copies of the save (struct pd_ds_save's [link]), so nothing in the save proper changes.
#ifndef PD_MEMORY_LINK_H
#define PD_MEMORY_LINK_H

#include <stdbool.h>
#include <stddef.h>
#include <stdint.h>

#include "pd_ds_save.h"

#define PD_LINK_MEMORIES 8
// The MEMORY LIST in the cart's text (pd_ds_cart_memory): its first title's and its first hint's line.
#define PD_LINK_TITLE 144
#define PD_LINK_HINT 153

enum pd_link_kind { PD_LINK_STORY, PD_LINK_PROPS, PD_LINK_TEAM, PD_LINK_KINDS };

#define PD_LINK_RECORD 0x18
struct pd_link_trainer {
    uint8_t record[PD_LINK_RECORD]; // the trainer's ID, name, gender and version, as the link keeps them
    char name[32];
};

struct pd_memory_link {
    uint8_t block[PD_DS_LINK_LEN];
    bool linked[PD_LINK_KINDS]; // the trainers linked so far, a kind each
    struct pd_link_trainer trainer[PD_LINK_KINDS];
    bool open[PD_LINK_MEMORIES]; // in the MEMORY LIST's order
};

// The link in a Black 2 / White 2 save (one never written starts empty with the save's own keys). False: it isn't one of
// those, or its block is damaged (the game shuts its Key System then too).
bool pd_memory_link_read(struct pd_memory_link* out, const struct pd_ds_save* s);

// What a Black / White save gives.
struct pd_link_source {
    struct pd_link_trainer trainer;
    int flags, works[3], musicalA, musical;
    uint8_t props[0x20], team[0x168];
};
// NULL = read, else why the game wouldn't link to it (English, for pd_tr).
const char* pd_memory_link_source(struct pd_link_source* out, const struct pd_ds_save* from);

struct pd_link_plan {
    bool nothingNew;
    int opens; // how many memories open with it
    bool kinds[PD_LINK_KINDS];
    bool replaces; // [before] is somebody else than the one linked now: the game asks first
    struct pd_link_trainer trainer, before;
    uint8_t block[PD_DS_LINK_LEN]; // the block after it
};
// What linking [from] would do to [target], whose link is [now]. Changes nothing.
void pd_memory_link_plan(struct pd_link_plan* out, const struct pd_memory_link* now, const struct pd_link_source* from, const struct pd_ds_save* target);
// The plan done.
void pd_memory_link_apply(struct pd_ds_save* target, const struct pd_link_plan* plan);

#endif
