// WONDER CARDS in a DS save (the app's save/GiftCards.kt): the Mystery Gift cards it holds, and a card file of the player's own
// put among them the way the game does when it receives one, refusing what the game would refuse. The gift is still handed over by
// the game's delivery person, so nothing here makes a Pokémon or an item. No card comes with PokeDaisy.
#ifndef PD_GIFTS_H
#define PD_GIFTS_H

#include <stdbool.h>
#include <stddef.h>
#include <stdint.h>

#include "pd_ds_save.h"

#define PD_GIFTS_HELD 12      // the most a save holds: Gen 5's cards, or Gen 4's 3 cards and 8 gifts (11)
#define PD_GIFT_TITLE 128     // a card's title as UTF-8
#define PD_GIFT_FILE_MAX 0x1000 // a card file is far smaller: a host reads no more than this

enum pd_gift_kind { PD_GIFT_UNKNOWN, PD_GIFT_MON, PD_GIFT_ITEM, PD_GIFT_POKETCH, PD_GIFT_WALKER };
struct pd_gift {
    enum pd_gift_kind kind;
    int id; // the species, item, Pokétch app or Pokéwalker course
    bool egg;
};

// What the save's own cart answers: whether it has a species / move, an item's field pocket (-1: it hasn't that item).
struct pd_gift_cart {
    void* ctx;
    bool (*species)(void* ctx, int id);
    bool (*move)(void* ctx, int id);
    int (*pocket)(void* ctx, int item);
};

struct pd_gifts {
    struct pd_ds_save* s;
    struct pd_gift_cart cart;
    int version; // GAME_VERSION: 7 HeartGold, 8 SoulSilver, 10 Diamond, 11 Pearl, 12 Platinum; 0 in Gen 5
};

struct pd_gift_card {
    uint8_t bytes[0x358];
    int len;
    char title[PD_GIFT_TITLE]; // "" for a bare gift, which has no card to show
    struct pd_gift gift;
};
struct pd_gift_held {
    char title[PD_GIFT_TITLE];
    struct pd_gift gift; // PD_GIFT_UNKNOWN: a kind that isn't read
    bool waiting;        // the delivery person still has it for the player
};

// [s]'s cards, for the cart of game code [code]. False when they aren't where this game keeps them (a hack that moved them).
bool pd_gifts_open(struct pd_gifts* g, struct pd_ds_save* s, const struct pd_gift_cart* cart, const char* code);
int pd_gifts_held(const struct pd_gifts* g, struct pd_gift_held out[PD_GIFTS_HELD]);
// Where the delivery person stands. Every text here is English, a key for pd_tr.
const char* pd_gifts_pick_up(const struct pd_gifts* g);
// The card in [file], NULL = read, else why it isn't one for this game.
const char* pd_gifts_read(const struct pd_gifts* g, const uint8_t* file, size_t len, struct pd_gift_card* out);
// Why the game wouldn't take it now, or NULL.
const char* pd_gifts_refusal(const struct pd_gifts* g, const struct pd_gift_card* card);
// Put in the save, received on this day. NULL = done, else pd_gifts_refusal's answer and nothing changed.
const char* pd_gifts_add(struct pd_gifts* g, const struct pd_gift_card* card, int year, int month, int day);

#endif
