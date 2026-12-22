// GPL-3.0. A DS cart's own move records (the app's DsMoveStats): each move's type, kind, power, accuracy, PP, priority and
// effect. They feed the battle's numbers (pd_battle_numbers.h, Gen 4's and 5's rules), the summary's move page and LEARN's
// advice (the app's MoveAdvisor).
#pragma once
#include <cstdint>
#include <string>
#include <utility>
#include <vector>
#include "companion.h"
#include "map_art.h"

struct DsMoveRecord {
  int type=-1,category=0; // the portable type numbers; pd_move_category's order
  int power=0,accuracy=0,pp=0,priority=0; // accuracy 0: it never misses
  int effect=0,hits=0,drain=0;
};
// The cart's records and ability names, empty when they don't check out (the names below are the rest of the reader's).
// [hack]: a cart that changed some of them, so told by every record being one a game could have, not by two moves' PP.
std::vector<DsMoveRecord> ds_move_records(const std::vector<uint8_t>& rom,DsGame game,bool hack=false);
std::vector<std::string> ds_ability_names(const std::vector<uint8_t>& rom,DsGame game);
// The cart's species and move names by id, for a hack of [game]: empty when they aren't where that game keeps them.
struct DsCartNames { std::vector<std::string> species,moves; };
DsCartNames ds_cart_names(const std::vector<uint8_t>& rom,DsGame game);
// The running cart's, for everything below and for the shared pages (pd_own_types, pd_bn_rules). Empty records: off.
void ds_use_moves(DsGame game,std::vector<DsMoveRecord> records,std::vector<std::string> abilities);
const DsMoveRecord* ds_move_record(int id);

// LEARN's advice on a move (DsExternal::advice's answers): 0 none, 1 a free slot, 2 in place of *forget, 3 its moves are
// better.
int ds_advice(const DsMon& mon,int move,int* forget);
// The moves the bag's machines can teach it, each with its label ("TM24").
std::vector<std::pair<std::string,int>> ds_bag_machines(const DsCompanion&,const DsDexArt&,const DsMon&);
