// GPL-3.0. The names a DS cart prints, in its own language (the app's NdsArt.Names): Pokemon, moves, items and places,
// read off the player's cart. Diamond's and Pearl's so far; every other game keeps the English tables of data_gen.h.
#pragma once
#include <cstdint>
#include <string>
#include <vector>
#include "companion.h"

struct DsNameLines {
  DsGame game=DsGame::Unsupported;
  std::vector<std::string> species,moves,items,places; // [places] by the line the map headers name (diamondPlaceIds)
};
// [rom]'s own, or none where its lists aren't the size this game's are.
DsNameLines ds_name_lines(const std::vector<uint8_t>& rom,DsGame game);
// The running cart's, for ds_species / ds_move / ds_item / ds_place: a line the cart has none for is the English one.
void ds_use_names(DsNameLines lines);
// A line of its location names, which the Town Map's sections are too; null where it has none.
const char* ds_place_line(int line,DsGame game);
DsGame ds_names_game(); // the game they're for, Unsupported without any
