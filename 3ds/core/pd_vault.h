// The Vault's file (the app's VaultBook.kt): the player's own boxes outside every game, and everything that ever left them.
// The same text file on every host, so one written by the app opens here and the other way round:
//
//   pokedaisy-vault <version> <SHA-256 of everything after this line>
//   source <number> <home> <title> <game code> <language> <family> <national> <links RS> <english> <max item> <ROM CRC32>
//   box    <name> <colour>
//   mon    <box> <slot> <source> <date in> <the Pokémon>
//   out    <source> <date out> <where to: a home, or ""> <its title> <the Pokémon>
//
// with tabs between the values. Version 2 once a Game Boy or 3DS Pokémon is in it, 1 before.  Nothing that leaves is forgotten: it stays in the outs, so whatever happens to the save it
// went to, pd_vault_put_back has it. That's why the vault is always written before the saves. Plain C, no host calls.
#ifndef PD_VAULT_H
#define PD_VAULT_H

#include <stdbool.h>
#include <stddef.h>
#include <stdint.h>

#define PD_VAULT_BOX 30
#define PD_VAULT_RECORD_MAX 232
#define PD_VAULT_BOXES_MAX 200
#define PD_VAULT_BOXES_FIRST 20
#define PD_VAULT_COLOURS 12
#define PD_VAULT_OUT_MAX 5000
#define PD_VAULT_BYTES_MAX (16 * 1024 * 1024)
#define PD_VAULT_FILE "pokedaisy.vault"

// The save a Pokémon came from and what the games' rules need to know of it (VaultSource).
struct pd_vault_source {
    char *home, *title, *code, *family, *rom;
    int language, maxItem;
    bool national, linkRs, english;
};

// A Pokémon in words and numbers (VaultCard): to draw it with no ROM at hand. The record is the truth, never this.
struct pd_vault_card {
    uint64_t personality; // a Game Boy one's species, trainer ID and DVs, which change as it evolves
    int tid, sid, national, form, level, gender, nature; // gender: 0 male, 1 female, 2 none
    bool shiny, egg, gameBoy; // [gameBoy] isn't in the file: no nature, no personality
    char *ot, *species, *nickname, *moves[4]; // a move it hasn't is ""
};

struct pd_vault_mon {
    uint8_t record[PD_VAULT_RECORD_MAX];
    int len;    // 67 (Gen 1), 71 (Gen 2), 80 (Gen 3), 136 (Gen 4 / 5) or 232 (Gen 6)
    int source; // its place in the vault's sources
    char day[11]; // YYYY-MM-DD: when it went in, or (an out) left
    struct pd_vault_card card;
    char *toHome, *toTitle; // an out's: "" for one released. NULL in a box
};

struct pd_vault;

struct pd_vault* pd_vault_new(void);
void pd_vault_free(struct pd_vault* v);

enum pd_vault_parsed { PD_VAULT_OK, PD_VAULT_NEWER, PD_VAULT_DAMAGED, PD_VAULT_NO_MEMORY };
enum pd_vault_parsed pd_vault_parse(const uint8_t* bytes, size_t len, struct pd_vault** out);
// The whole file (free it), NULL without memory.
uint8_t* pd_vault_encode(const struct pd_vault* v, size_t* len);

int pd_vault_boxes(const struct pd_vault* v);
const char* pd_vault_box_name(const struct pd_vault* v, int box); // "" when the player gave it none
int pd_vault_box_count(const struct pd_vault* v, int box);
int pd_vault_count(const struct pd_vault* v);
const struct pd_vault_mon* pd_vault_at(const struct pd_vault* v, int box, int slot); // NULL = empty
int pd_vault_outs(const struct pd_vault* v);
const struct pd_vault_mon* pd_vault_out(const struct pd_vault* v, int i); // 0 = the newest
const struct pd_vault_source* pd_vault_source_of(const struct pd_vault* v, const struct pd_vault_mon* m);
// 1 to 6; and whether it's a ROM hack's own.
int pd_vault_generation(const char* family);
bool pd_vault_is_hack(const char* family);

// The first empty place from [at] (box * 30 + slot) on, then round from the first box; -1 when every one is taken.
int pd_vault_free_place(const struct pd_vault* v, int at);

// The edits. Each copies what it's given; false = nothing changed (no such place, one that's taken, no memory).
// [src]'s save was opened: what the player did there since counts for its Pokémon here.
bool pd_vault_saw(struct pd_vault* v, const struct pd_vault_source* src);
bool pd_vault_put(struct pd_vault* v, int at, const struct pd_vault_mon* m, const struct pd_vault_source* src, const char* day);
bool pd_vault_take_out(struct pd_vault* v, int at, const char* toHome, const char* toTitle, const char* day);
bool pd_vault_put_back(struct pd_vault* v, int out, int at, const char* day);
// From one place to another; the two trade places when it's taken.
bool pd_vault_move(struct pd_vault* v, int from, int to);

void pd_sha256(const uint8_t* bytes, size_t len, uint8_t out[32]);

#endif
