// GPL-3.0. Boundless Black 2 (BoundlessBlack2.kt): Black 2 under the game code IMWE, its save and RAM at Black 2's places,
// with 376 species, 360 moves, 540 items and the Fairy type added. What retail's tables can't say is read from the player's
// cart: the names, the types, the move records, the 18 x 18 chart and the icons. Builds: gamedata/nds/boundless.toml.
#pragma once
#include <array>
#include <cstdint>
#include <string>
#include <vector>
#include "battle_moves.h"
#include "companion.h"
#include "pk_nds_boundless_gen.h"

constexpr int DS_BOUNDLESS_FIRST=710,DS_BOUNDLESS_LAST=1085; // the added species' ids; 650 the egg, 651..709 retail's forms
constexpr int DS_BOUNDLESS_LAST_FORM=1546; // the added forms' records run from 1222 to the archive's end
constexpr int DS_TYPE_FAIRY=18; // the portable type number (Gen 5's 17, over the Gen 4 gap at 9)

// BoundlessBlack2.Form: a form with a personal record of its own, whose number [id] is its species id here.
struct DsBoundlessForm {int id,species,form,icon,bank;}; // its party icon as ds_boundless_icon counts, and that one's palette

struct DsBoundless {
  const PkNdsBoundlessBuild* build=nullptr;
  std::vector<std::string> species,moves,items,abilities,places; // by id (a form's name is its species'); places by zone
  std::vector<std::array<int,2>> types; // by species, portable numbers
  std::vector<DsBoundlessForm> forms;
  std::vector<DsMoveRecord> records;
  std::array<uint8_t,18*18> chart{};    // [attack][defence] in Gen 5's numbers, 4 = 1x
  std::vector<uint8_t> iconBanks;       // the added species' icon palettes, from DS_BOUNDLESS_FIRST
  std::array<std::vector<int32_t>,4> wildRates; // by season: zone, then its two rate words (ds_wild_rates)
};
// The cart behind [digest], or Boundless Black 2 when [rom] is one of its builds and everything above reads. Once per
// loaded ROM, after ds_open_cart: any other cart drops what the last one left.
DsGame ds_companion_cart(const char* digest,const std::vector<uint8_t>& rom);
// The running cart's tables, null for every other game.
const DsBoundless* ds_boundless(DsGame game);
bool ds_boundless_species(int id);
// A record's species and form as the companion's species id, and that id's species (companion.h's ds_base_species).
int ds_boundless_form(const DsBoundless& cart,int species,int form);
int ds_boundless_base(const DsBoundless& cart,int id);
// What ds_use_moves takes for a cart of [game]: the hack's already read, any other's from [rom].
std::vector<DsMoveRecord> ds_companion_moves(const std::vector<uint8_t>& rom,DsGame game);
std::vector<std::string> ds_companion_abilities(const std::vector<uint8_t>& rom,DsGame game);
// A species' party icon in /a/0/0/7 (member 8 + 2 x this).
int ds_boundless_icon(int species);
