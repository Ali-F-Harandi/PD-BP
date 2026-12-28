// SETS AS TEXT AND CHECK in the shared save editor: a Pokémon as the text battle sites share (the way Showdown writes one),
// a set pasted on a Pokémon the save has, and CHECK, what the game could have made. The app's SetText, SetPaste, SetNames and
// MonCheck (companion/data/save/), ported: keep them in step, 3ds/test/set_text_test.c compares the two. Nothing here knows a
// save's format: the editor fills a pd_set_mon and gives the setters (pd_library_saves_text.c).
#ifndef PD_SET_TEXT_H
#define PD_SET_TEXT_H

#include <stdbool.h>
#include <stddef.h>
#include <stdint.h>

#define PD_SET_NAME 48
#define PD_SET_MAX_TEXT 20000 // more than any team has; a longer paste isn't read
#define PD_SET_LINES 32
#define PD_SET_LINE_LEN 360

// One Pokémon of a save. Stats in the games' order: HP, Attack, Defense, Speed, Sp. Atk, Sp. Def.
struct pd_set_mon {
    int gen;                  // 1 to 7, 8 (written only): what its record has (DVs in 1 and 2, a nature from 3 on, ...)
    int species, form;        // its National Dex number (0 = none this game has)
    char speciesOwn[PD_SET_NAME], nickname[PD_SET_NAME]; // the game's own name for it, and the one it has
    bool egg, badEgg, own;    // [own]: caught by the save's trainer
    int gender, genderRatio;  // 0 male, 1 female, 2 none; the species' (0 always male, 254 always female, 255 none)
    int item;
    char itemOwn[PD_SET_NAME]; // "" = the game has no such item
    bool mail;
    int ability, abilities[2], hiddenAbility; // [abilities]: its species' two (0 = none); its hidden one (0 = not one it has)
    char abilityOwn[PD_SET_NAME], abilitiesOwn[2][PD_SET_NAME];
    int level, levelMin;      // [levelMin]: the lowest the editor sets
    uint32_t exp, expMax;     // [expMax]: what level 100 takes
    bool shiny;
    int friendship, nature, ivs[6], evs[6];
    int moves[4], pp[4], ppMost[4]; // [ppMost] 0 = a move the game doesn't have
    char moveOwn[4][PD_SET_NAME];
    int metLevel, origin;     // from Gen 3 on: the game it comes from, by the games' own numbers
    uint32_t personality;
    bool fateful;
    bool eggMovesKnown;       // whether [hatches] means anything
    bool learns[4], hatches[4]; // each move: one it could learn here by now; one it can have hatched with
};

// Its text, every line written so that pasting it back changes nothing. The length (cut to [len]).
size_t pd_set_write(const struct pd_set_mon* m, char* out, size_t len);

// A line of CHECK's page or of what a paste would do. The text is in the menus' language.
enum pd_set_mark {
    PD_SET_OK, PD_SET_ODD, PD_SET_WRONG,             // CHECK: fine; an honest one can have it too; the game never makes it
    PD_SET_NOT_COVERED,                              // CHECK: what isn't looked at
    PD_SET_CHANGE, PD_SET_REFUSED, PD_SET_NOTE,      // a paste: what changes, what stays and why, something to know
};
struct pd_set_line {
    enum pd_set_mark mark;
    char text[PD_SET_LINE_LEN];
};
struct pd_set_lines {
    int count;
    struct pd_set_line at[PD_SET_LINES];
};
void pd_set_check(const struct pd_set_mon* m, struct pd_set_lines* out);
// CHECK's worst mark: PD_SET_OK, PD_SET_ODD or PD_SET_WRONG.
enum pd_set_mark pd_set_worst(const struct pd_set_lines* l);

// One set of a text. What it leaves out is "" / -1 / false.
struct pd_set {
    char species[PD_SET_NAME], nickname[PD_SET_NAME], item[PD_SET_NAME], ability[PD_SET_NAME], nature[PD_SET_NAME];
    char moves[4][PD_SET_NAME];
    int moveCount, gender, level, shiny, friendship;
    bool hasEvs, hasIvs;
    int evs[6], ivs[6];
};
// The sets in [text], in its order, at most [max]; their count.
int pd_set_parse(const char* text, struct pd_set* out, int max);

// The Pokémon a set goes on: the editor's own setters (each NULL = done, else why not), so only what the game could have goes in.
struct pd_set_ops {
    void* ctx;
    bool (*mon)(void* ctx, struct pd_set_mon* out);
    const char* (*level)(void* ctx, int level);
    const char* (*ivs)(void* ctx, const int ivs[6]);
    const char* (*evs)(void* ctx, const int evs[6]);
    const char* (*friendship)(void* ctx, int value);
    const char* (*nickname)(void* ctx, const char* utf8);
    const char* (*item)(void* ctx, int item);
    const char* (*moves)(void* ctx, const int* moves, int count);
    // Another personality (or DVs) with what's asked, -1 = keep; [ability]: which of the species' two.
    const char* (*reroll)(void* ctx, int nature, int shiny, int gender, int ability);
    // The game's own name by number, NULL = none.
    const char* (*item_name)(void* ctx, int item, char* buf, size_t len);
    const char* (*move_name)(void* ctx, int move, char* buf, size_t len);
    int (*learnable)(void* ctx, uint16_t* out, int max);
    // The save as it is now, to go back to: allocated, NULL = no memory. [restore] puts it back ([put]) and frees it.
    void* (*keep)(void* ctx);
    void (*restore)(void* ctx, void* kept, bool put);
};
// What pasting [text] does to the Pokémon, as lines. With [apply] it's done, else the save is left as it was. NULL, else why
// nothing in the text can go in (in the menus' language) and nothing changed. [changes]: how many things change.
const char* pd_set_paste(const struct pd_set_ops* o, const char* text, bool apply, struct pd_set_lines* out, int* changes);

#endif
