// GPL-3.0. A game the DS companion's pages draw but whose tables aren't in data_gen.h: a 3DS game's (DsGame::N3ds), read
// from the player's cart by linux/n3ds. The shared views ask this instead of the generated tables; the DS cores never
// link linux/n3ds, so they only know the interface.
#pragma once
#include "companion.h"
#include "guide_view.h"
#include "map_view.h"

struct DsExternal {
  virtual ~DsExternal()=default;
  // Its files' name (hunts, NUZLOCKE) and its title.
  virtual const char* key() const=0;
  virtual const char* title() const=0;
  virtual const char* species(int id) const=0;
  virtual const char* move(int id) const=0;
  virtual const char* item(int id) const=0;
  virtual const char* ability(int id) const=0;
  virtual const char* place(int map) const=0;
  virtual int move_type(int id) const=0;
  virtual int move_power(int id) const=0;
  virtual int species_type(int id,int slot) const=0;
  virtual int egg_icon() const=0;
  // Whose colours the pages wear: X, Y, Omega Ruby, Alpha Sapphire, Sun, Moon, Ultra Sun, Ultra Moon.
  virtual int look() const=0;
  // The map: its size in 8 px cells, what is at one, its places, the player on the picture.
  virtual DsMapPosition map_max() const=0;
  virtual const char* map_label(int x,int y) const=0;
  virtual std::vector<DsMapPlace> map_places() const=0;
  virtual DsMapPosition map_position(const DsCompanion&) const=0;
  virtual DsDexPage dex_page(int species) const=0;
  virtual std::vector<DsDexMove> level_moves(int species) const=0;
  virtual std::vector<DsDexEvolution> evolutions(int species) const=0;
  virtual std::string requirement(const DsDexEvolution&) const=0;
  virtual DsGuideHere here(int map) const=0;
  virtual std::vector<DsGuideSpot> spots(int species) const=0;
  virtual const char* method(int id) const=0;
  virtual bool has_bosses() const=0;
  virtual std::vector<GuideRow> bosses(const DsCompanion&) const=0;
  virtual int level_cap(const DsCompanion&) const=0;
  // LEARN's advice on a move still to come: 0 none, 1 a free slot, 2 in place of *forget, 3 its moves are better.
  virtual int advice(const DsMon&,int move,int* forget) const=0;
  // The moves the machines in the bag can teach it, each with its label ("TM24"): LEARN's other half.
  virtual std::vector<std::pair<std::string,int>> bag_machines(const DsCompanion&,const DsMon&) const=0;
  // A DEX entry's facts under its base stats, "LABEL\tvalue" each.
  virtual std::vector<std::string> dex_facts(int species) const=0;
};
extern const DsExternal* ds_external; // companion.cpp: null in a DS core
inline const DsExternal* ds_external_for(DsGame game){return game==DsGame::N3ds?ds_external:nullptr;}
