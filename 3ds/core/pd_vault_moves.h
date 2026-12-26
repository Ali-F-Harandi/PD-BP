// Putting Pokémon into the Vault and taking them out, one at a time, by the games' own rules (the app's Vault.kt): a trade's
// between games of one generation, Pal Park's from a GBA game to a DS one, Poké Transfer's on to Black / White. The Game Boy games keep to
// themselves, the Time Capsule between their two generations. A 3DS game's Pokémon is kept and shown; no such save opens here. Never to an
// older game else, and a ROM hack's only to its own hack, which this side doesn't open. It's storage, not a trade: nothing
// evolves on the way. Each checks everything first and changes nothing when it refuses.
#ifndef PD_VAULT_MOVES_H
#define PD_VAULT_MOVES_H

#include "pd_ds_cart.h"
#include "pd_ds_save.h"
#include "pd_save.h"
#include "pd_save_gb.h"
#include "pd_vault.h"

struct pd_game;

// Something that can't happen did (no memory): the saves and the Vault as they stand here aren't to be written.
extern const char PD_VAULT_BROKEN[];

// An open save: a GBA game's ([gba]), a DS one's ([ds], with its cart) or a Game Boy one's ([gb]). [src] is what the Vault keeps of it.
struct pd_vault_side {
    struct pd_save* gba;
    struct pd_ds_save* ds;
    struct pd_gbs* gb;
    struct pd_ds_cart* cart;
    const struct pd_game* names; // a GBA one's: its ROM's move names
    char title[96], code[5];
    char home[64], family[8], rom[9];
    struct pd_vault_source src; // its texts are the ones above: pd_vault_side_read again after the struct is copied
};
// [rom]: the ROM's CRC32 as 8 hex digits, or "". The caller sets [gba], [gb], or [ds] and [cart]; false = not a save the Vault takes.
bool pd_vault_side_read(struct pd_vault_side* side, const char* title, const char* code, const char* rom);

int pd_vault_side_boxes(const struct pd_vault_side* side);

// The Pokémon at [at] in words and numbers, as the Vault would keep it, to draw it; false = nothing there. [card]'s texts are
// the ones in here: read it where it stands.
struct pd_vault_look {
    struct pd_vault_card card;
    char ot[32], species[32], nickname[32], moves[4][32];
};
bool pd_vault_look_at(const struct pd_vault_side* side, int at, struct pd_vault_look* out);

// Why the Pokémon at [at] can't go in, or NULL ([buf] may hold the answer).
const char* pd_vault_deposit_blocker(const struct pd_vault_side* side, int at, char* buf, size_t len);
// Takes it out of the save, the item it holds into that game's bag first, and puts it at the Vault's empty [place].
const char* pd_vault_deposit(struct pd_vault* v, int place, struct pd_vault_side* side, int at, const char* day, char* buf, size_t len);

// Why the Vault's Pokémon at [place] can't go to [to], or NULL.
const char* pd_vault_withdraw_blocker(const struct pd_vault* v, int place, const struct pd_vault_side* to, char* buf, size_t len);
// Takes it out of the Vault into [to]'s PC at the empty place [at] (PD_AT_NONE = the first one free), its Pokédex told.
// [landed]: where it went (in a Game Boy box, after the last one there: it has no gaps).
const char* pd_vault_withdraw(struct pd_vault* v, int place, struct pd_vault_side* to, int at, const char* day, int* landed, char* buf, size_t len);

// Whether [side]'s save has the Pokémon [card] is, as it is now or moved up a generation: what went out is still there.
bool pd_vault_is_in(const struct pd_vault_card* card, const struct pd_vault_side* side);

#endif
