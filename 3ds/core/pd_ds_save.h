// Gen 4 / Gen 5 save files (HeartGold, SoulSilver, Platinum, Diamond, Pearl, Black, White,
// Black 2, White 2) read and written for the desktop TOOLS: COLLECTION, PAL PARK and
// POKé TRANSFER. The same block formats the app's Gen4Save / Gen5Save use, ported to C.
#ifndef PD_DS_SAVE_H
#define PD_DS_SAVE_H

#include <stdbool.h>
#include <stddef.h>
#include <stdint.h>

#include "pd_save.h"

enum pd_ds_kind {
    PD_DS_HGSS,
    PD_DS_PLATINUM,
    PD_DS_DP,
    PD_DS_BW,
    PD_DS_B2W2,
};

struct pd_ds_layout {
    enum pd_ds_kind kind;
    const char* label;
    int size;
    int general, generalSize, pc, pcSize, half;
    int boxes, boxStride, curBox, boxNames, modifiedFlags;
    int trainer, party, partyMons, nationalDex, language;
    int dex, dexLen, dexIndex, checksums, checksumsLen, boxNamesLen;
    int itemsLen, trainerLen, money, moneyLen, partyLen;
    bool gen5;
};

// Black 2 / White 2's Memory Link block (pd_memory_link.c), outside both copies of the save.
#define PD_DS_LINK 0x7E800
#define PD_DS_LINK_LEN 0x220

struct pd_ds_save {
    struct pd_ds_layout l;
    uint8_t* raw;
    size_t rawLen;
    uint8_t* general;
    uint8_t* pc;
    int half, pcHalf;
    uint32_t counter, generalCount, pcCount;
    bool dirty;
    uint8_t link[PD_DS_LINK_LEN];
};

struct pd_ds_mon {
    bool empty, badEgg, egg, checksumOk;
    int species, level, heldItem, ability, language, nature, form, gender, ball;
    int moves[4], pp[4], ppBonuses, ivs[6], evs[6], contest[6];
    uint32_t pid, otId, exp;
    int otTid, otSid;
    int friendship, metLevel, metLocation, pokerus;
    char nickname[24], otName[24];
    uint8_t raw[136];
    uint8_t logical[128];
};

// Reads [bytes] as the newest valid copy of a Gen 4 / Gen 5 save. NULL = success, else why not.
const char* pd_ds_open(struct pd_ds_save* s, const uint8_t* bytes, size_t len);
void pd_ds_close(struct pd_ds_save* s);
// The edits so far, kept to go back to (allocated, NULL = no memory); [put] puts them back, and either way they're freed.
void* pd_ds_keep(const struct pd_ds_save* s);
void pd_ds_restore(struct pd_ds_save* s, void* kept, bool put);
// The whole file with the edits saved the games' way into the copy they didn't load. Allocates [out].
const char* pd_ds_build(struct pd_ds_save* s, uint8_t** out, size_t* len);

const char* pd_ds_save_species_name(int species);
const char* pd_ds_trainer_name(const struct pd_ds_save* s, char* out, size_t len);
int pd_ds_trainer_language(const struct pd_ds_save* s);
bool pd_ds_national_dex(const struct pd_ds_save* s);
int pd_ds_current_box(const struct pd_ds_save* s);
int pd_ds_party_count(const struct pd_ds_save* s);
bool pd_ds_party_mon(const struct pd_ds_save* s, int i, struct pd_ds_mon* out);
bool pd_ds_box_mon(const struct pd_ds_save* s, int box, int slot, struct pd_ds_mon* out);
bool pd_ds_slot_empty(const struct pd_ds_save* s, int box, int slot);
int pd_ds_box_count(const struct pd_ds_save* s, int box);
const char* pd_ds_put_record(struct pd_ds_save* s, int box, int slot, const uint8_t record[136]);
// The Pokédex marks a received Pokémon makes, the games' own way (Gen4Save / Gen5SaveEditor.registerCaught): seen and
// caught, its gender, its form, its language (Pal Park into HG / SS / Platinum / D / P, Poké Transfer into Gen 5).
void pd_ds_register_caught(struct pd_ds_save* s, const uint8_t record[136]);
// The Pokédex's seen and caught counts (National numbers 1 .. [total]: 493 in Gen 4, 649 in Gen 5).
void pd_ds_dex_counts(const struct pd_ds_save* s, int* seen, int* caught, int* total);
// One species' marks in the Pokédex (a National Dex number).
void pd_ds_dex_has(const struct pd_ds_save* s, int species, bool* seen, bool* caught);
// Every Pokémon in the party and the PC registered as received (the editor's REGISTER, Gen4Save.registerOwned). How many.
int pd_ds_register_owned(struct pd_ds_save* s);
// ALL SEEN / ALL CAUGHT (Gen4Save / Gen5SaveEditor.markAllDex): every species the Pokédex lists (the regional ones until
// the National Pokédex) marked as meeting one does, with its usual gender (male where it has both) and first form; species
// already seen keep what they have. [ratio] (a gender ratio per species, 1..649) and [regional] (1 = in the regional
// Pokédex; NULL when the cart's list isn't known: every species) come from the cart.
void pd_ds_mark_all_dex(struct pd_ds_save* s, bool caught, const uint8_t ratio[650], const uint8_t* regional);
const char* pd_ds_take_out(struct pd_ds_save* s, int box, int slot);

// The running game's save, not a save file: [general] points at the save image's first block in RAM
// (the DS companion's reader knows where), [kind] picks the block layout. No copy is made and nothing
// is freed by pd_ds_close. The PC block follows the general one at its layout's offset.
const char* pd_ds_live_attach(struct pd_ds_save* s, enum pd_ds_kind kind, uint8_t* general);
// What the PC needs to put a box Pokémon in the party: its species' base stats (HP, Attack, Defense, Speed, Sp. Atk,
// Sp. Def) and growth rate (0-5), from the running cart.
struct pd_ds_species_data {
    uint8_t base[6];
    int growth;
};
// Its level from [exp] on growth rate [growth] (0 when the rate isn't one), and its six battle stats at [level].
int pd_ds_level_for(int growth, uint32_t exp);
uint32_t pd_ds_exp_for(int growth, int level); // the other way round, 0 = not a rate or a level
void pd_ds_calc_stats(const struct pd_ds_mon* m, const uint8_t base[6], int level, int out[6]);
// A party slot into [box]'s first free slot, and a box slot into the party's end, as the game's PC does: refused for
// a Pokémon holding Mail and for the last one that can fight. [data] is the box Pokémon's species' (NULL refuses:
// its party stats can't be worked out). Both edit the live save in place and return NULL on success.
const char* pd_ds_live_deposit(struct pd_ds_save* s, int partySlot, int box);
const char* pd_ds_live_withdraw(struct pd_ds_save* s, int box, int slot, const struct pd_ds_species_data* data);
// The party is full: the party's [partySlot] and the box's [box] / [slot] trade places, the box one at full HP.
const char* pd_ds_live_swap(struct pd_ds_save* s, int partySlot, int box, int slot, const struct pd_ds_species_data* data);
// Two box slots (empty ones included) trade their records, as a drag from one slot to another does.
const char* pd_ds_live_move(struct pd_ds_save* s, int fromBox, int fromSlot, int toBox, int toSlot);
// A Pokémon's page (Gen4Save / Gen5SaveEditor's setLevel, setFriendship, setIvs, setEvs): [box] < 0 = the party's
// [slot]. The record is written back the game's way (its checksum, its blocks' order) and a party Pokémon's level and
// stats worked out again from [data] (its HP moved by as much as its most). Eggs and Bad Eggs aren't edited; the level
// is set by its EXP (the growth rate in [data]), IVs 0-31, EVs 0-255 and 510 in all, friendship 0-255.
const char* pd_ds_set_level(struct pd_ds_save* s, int box, int slot, int level, const struct pd_ds_species_data* data);
const char* pd_ds_set_friendship(struct pd_ds_save* s, int box, int slot, int value, const struct pd_ds_species_data* data);
const char* pd_ds_set_ivs(struct pd_ds_save* s, int box, int slot, const int ivs[6], const struct pd_ds_species_data* data);
const char* pd_ds_set_evs(struct pd_ds_save* s, int box, int slot, const int evs[6], const struct pd_ds_species_data* data);
// GENDER / SHINY / ABILITY (and Gen 4's nature): a new personality with what's asked (-1 keeps it; [gender] 0 male, 1 female;
// [abilityNum] the slot of [abilities], the species' two from the cart), keeping the rest (Gen4Save / Gen5Save.reroll).
bool pd_ds_hidden_ability(const struct pd_ds_mon* m); // a Gen 5 Pokémon's
const char* pd_ds_reroll(struct pd_ds_save* s, int box, int slot, int nature, int shiny, int gender, int abilityNum, int genderRatio,
                         const int abilities[2], const struct pd_ds_species_data* data);
// Its nature: Gen 5's own byte; in Gen 4 a new personality with that nature, the same gender (by [genderRatio], the
// cart's), shininess and ability slot (Gen4Save.reroll). The record's block order follows the new personality.
const char* pd_ds_set_nature(struct pd_ds_save* s, int box, int slot, int nature, int genderRatio, const struct pd_ds_species_data* data);
// GIVE / TAKE as the party menu does them (Gen4Save.setHeldItem): one [item] out of the bag's [itemKind] pocket (0 takes
// what it holds), the old one back into [heldKind]'s; nothing changes when the bag hasn't the item or has no room for the
// old one. Mail stays with its letter, HMs are never held.
// Its moves (Gen4Save.setMoves): 1 to 4 moves, none twice, each one it knows or one of [learnable] (the cart's,
// pd_ds_cart_learnable); a kept move keeps its PP and PP Ups, a new one gets [pp] of it (the move's base PP).
const char* pd_ds_set_moves(struct pd_ds_save* s, int box, int slot, const int* moves, int count, const uint16_t* learnable,
                            int learnableCount, const int* pp, const struct pd_ds_species_data* data);
// What a Pokémon becomes as it lands in the other save, worked out by the caller from the receiving cart (Gen4Trade /
// Gen5Trade.arrive): a trade evolution's species (0 none), whether it spends the held item, the new species' ability for
// its slot, its gender ratio and its name in that game (it renames one never nicknamed), and the base stats / growth of
// what lands (for a party slot's stats).
struct pd_ds_arrival {
    int into;
    bool itemUsed;
    int ability, genderRatio;
    const char* name;
    struct pd_ds_species_data data;
    bool hasData;
};
// TRADE between two saves of one generation (Gen4Trade / Gen5Trade.send / swap): [boxA] / [boxB] < 0 = a party slot (one
// past the last = the party's end). One side may be an empty place (a Pokémon sent, nothing back). Each received Pokémon
// is registered in its new Pokédex, evolved by [toA] / [toB] (NULL: none) and registered again. Refused, with nothing
// changed: a Bad Egg, the Spiky-eared Pichu, Mail into the PC, the last Pokémon that can fight, a full party or a taken
// place. The caller checks the games can link and the receiving game has the held item.
const char* pd_ds_trade(struct pd_ds_save* a, int boxA, int slotA, struct pd_ds_save* b, int boxB, int slotB,
                        const struct pd_ds_arrival* toA, const struct pd_ds_arrival* toB);
// Into the Vault (pd_vault_moves.c): why the Pokémon at [box] (< 0 = the party) stays, or NULL; and that Pokémon out of the
// save as its box record, holding nothing: its item back in the bag's [itemKind] pocket, a form the item gave it gone too
// ([ability]: its species' first, for that; 0 = keep it). Refused = nothing changed.
const char* pd_ds_store_blocker(const struct pd_ds_save* s, int box, int slot);
const char* pd_ds_store(struct pd_ds_save* s, int box, int slot, int itemKind, int ability, uint8_t out[136]);
// Caught by this save's trainer: its OT's ID (both halves) and name are the save's.
bool pd_ds_is_own(const struct pd_ds_save* s, const struct pd_ds_mon* m);
// A new nickname (Gen4Save.setNickname): only for a Pokémon this trainer caught, 1 to 10 characters (5 for a Japanese or
// Korean one), its "nicknamed" bit set unless it's [speciesName], the species' own name in the game's text.
const char* pd_ds_set_nickname(struct pd_ds_save* s, int box, int slot, const char* utf8, const char* speciesName,
                               const struct pd_ds_species_data* data);
const char* pd_ds_set_held_item(struct pd_ds_save* s, int box, int slot, int item, int itemKind, int heldKind,
                                const struct pd_ds_species_data* data);

// SAVE EDITOR on the desktop (SaveEditorActivity's POKéMON and TRAINER for Gen 4 / 5, Gen4Save / Gen5SaveEditor): the
// trainer's ID and money (PlayerProfile +0x14 in Gen 4, Gen 5's money block), a party slot to another place, a Pokémon
// let go, a party Pokémon put into a chosen box slot. Each refuses what the game's PC would (Mail, the last one that can
// fight) and returns NULL on success.
#define PD_DS_MAX_MONEY 999999
int pd_ds_trainer_id(const struct pd_ds_save* s);
int pd_ds_secret_id(const struct pd_ds_save* s);
// The box's name as the PC shows it (UTF-8); "BOX n" when it has none.
void pd_ds_box_name(const struct pd_ds_save* s, int box, char* out, size_t len);
long pd_ds_money(const struct pd_ds_save* s);
const char* pd_ds_set_money(struct pd_ds_save* s, long money);
const char* pd_ds_party_swap(struct pd_ds_save* s, int a, int b);
const char* pd_ds_party_release(struct pd_ds_save* s, int slot);
const char* pd_ds_box_release(struct pd_ds_save* s, int box, int slot);
const char* pd_ds_deposit_at(struct pd_ds_save* s, int partySlot, int box, int slot);
// A box's name (Gen4Save / Gen5SaveEditor.renameBox): 1 to 8 characters the games' charset has. NULL = done, else why not.
const char* pd_ds_rename_box(struct pd_ds_save* s, int box, const char* utf8);
// A box sorted (pd_save_sort_box's rules: by = 0 Pokédex number, 1 level, 2 name): eggs after, Bad Eggs last, gaps closed.
void pd_ds_sort_box(struct pd_ds_save* s, int box, int by);

// The bag (SAVE EDITOR's BAG, Gen4Save / Gen5SaveEditor's rules): its pockets in the bag screen's order, each pocket's
// stacks in the save's order. A stack's count goes from 1 to its most (Gen 4: 999, 99 a TM; Gen 5: 999, a TM is one),
// 0 takes it out and the stacks after it move up. Key items and HMs stay as they are (pd_ds_bag_most 0).
enum pd_ds_bag_kind { PD_DSB_ITEMS, PD_DSB_MEDICINE, PD_DSB_BALLS, PD_DSB_TMHM, PD_DSB_BERRIES, PD_DSB_MAIL, PD_DSB_BATTLE, PD_DSB_KEY };
#define PD_DS_BAG_MAX_SLOTS 310
// The bag's pocket for the cart's filing of an item (pd_ds_cart_item_pocket), -1 unknown.
int pd_ds_bag_kind_of(const struct pd_ds_save* s, int cartPocket);
int pd_ds_bag_pockets(const struct pd_ds_save* s, int kinds[8]);
int pd_ds_bag_stacks(const struct pd_ds_save* s, int kind, int* items, int* counts, int max);
int pd_ds_bag_most(const struct pd_ds_save* s, int kind, int item);
const char* pd_ds_bag_set(struct pd_ds_save* s, int kind, int index, int count);
// ADD AN ITEM (Gen4Save / Gen5SaveEditor.addItem): a new stack of [count] in the pocket's first free slot (Gen 4's TMs and
// berries kept in item order, as the game does). The caller picks an item the cart files in this pocket; key items, HMs
// and an item the pocket holds already are refused. NULL when added, else why not.
const char* pd_ds_bag_add(struct pd_ds_save* s, int kind, int item, int count);
// The most a new stack of [item] may hold there (a Gen 5 TM: one).
int pd_ds_bag_add_most(const struct pd_ds_save* s, int kind, int item);
// How many stacks the pocket has room for.
int pd_ds_bag_slots(const struct pd_ds_save* s, int kind);

// PAL PARK: a Gen 3 box record's 136-byte Gen 4 record for [dst]'s game (PalPark.convert), from a [gbaVersion] cart
// (pd_ds_palpark_version: Deoxys' form follows it).
const char* pd_ds_palpark_record_for(const struct pd_ds_save* dst, const struct pd_box_mon* m, int gbaVersion, uint8_t out[136]);
int pd_ds_palpark_version(const char* gameCode);
// The same for a HeartGold / SoulSilver save in [language] (kept for older callers).
const char* pd_ds_palpark_record(const struct pd_box_mon* m, int gbaVersion, int language, uint8_t out[136]);
// Why [m] can't migrate, or NULL.
const char* pd_ds_palpark_blocker(const struct pd_box_mon* m);
// POKé TRANSFER: a Gen 4 record's 136-byte Gen 5 record.
const char* pd_ds_transfer_record(const uint8_t in[136], uint8_t out[136]);
const char* pd_ds_transfer_blocker(const struct pd_ds_mon* m, bool johto);

// The Gen 4 record's fields as the tools show them.
void pd_ds_read_record(const uint8_t raw[136], bool party, const uint8_t* partyBytes, struct pd_ds_mon* out);
bool pd_ds_shiny(const struct pd_ds_mon* m);
// For JOURNEY (pd_journey.c), which reads places of its own: a box record of either generation, a name of up to [chars]
// characters as UTF-8, the save blocks' CRC, and whether [magic] is a Gen 4 footer's.
void pd_ds_record(const uint8_t raw[136], bool gen5, struct pd_ds_mon* out);
void pd_ds_text(const uint8_t* b, int chars, bool gen5, char* out, size_t len);
uint16_t pd_ds_crc(const uint8_t* b, int len);
bool pd_ds_magic(uint32_t magic);

// Puts a held item back into a Gen 4 save's bag (POKé TRANSFER). False when no pocket has room.
bool pd_ds_return_item(struct pd_ds_save* s, int item);

#endif
