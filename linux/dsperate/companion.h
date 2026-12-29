// GPL-3.0. Live Gen 4/5 reader adapted from the Android companion.
#pragma once
#include <cstddef>
#include <cstdint>
#include <array>
#include <vector>
#include <string>

// N3ds: a 3DS game, whose names and tables come from external.h. Boundless: the hack Boundless Black 2 (boundless.h), a Black 2
// with its own species, moves, items, zones and types: whatever goes by Black 2's own tables stays off for it. Saved by
// number (GAME CLOCK, the hunt's file), so a new one goes last. Diamond, Pearl: Platinum's species, moves, items and engine on
// their own save offsets, places and art files (ds_sinnoh is the three).
enum class DsGame { Unsupported, Platinum, Johto, Black, White, Black2, White2, N3ds, Boundless, Diamond, Pearl };
inline constexpr int DS_GAMES=int(DsGame::Pearl)+1;
bool ds_diamond_pearl(DsGame game);
bool ds_sinnoh(DsGame game);
bool ds_unova(DsGame game);
bool ds_unova_sequel(DsGame game);
// Whether [id] is a species a [game] can have, and the last id there is (Boundless Black 2's forms included).
bool ds_known_species(int id,DsGame game);
int ds_last_species(DsGame game);
// A species in its form [form] (a record's or a battler's own number): Boundless Black 2's forms have ids of their own, with
// their own icon, types, stats and moves (boundless.h). Every other game's read as their species.
int ds_form_species(int species,int form,DsGame game);
// The species behind an id, whatever its form: what a hunt, a dex or "the same Pokemon" goes by.
int ds_base_species(int id,DsGame game);
DsGame ds_companion_game(const char* sha1);
// Maps the digest of a known decrypted dump to the digest of the retail dump it
// is the same ROM as, so every digest check downstream sees one id per game.
const char* ds_canonical_sha1(const char* sha1);
// The cart behind a ROM's digest, once per loaded ROM and before ds_companion_game: a US cart's canonical digest, or, for
// a language port this reader takes (data_gen.h's ports), the digest of the US game it shares its tables and save layout
// with. Every read after it goes through that cart's own globals.
const char* ds_open_cart(const char* sha1);
// The same for the loaded ROM: a dump whose digest isn't listed is known by what it holds (gamedata/nds/contents.toml).
const char* ds_open_cart(const char* sha1,const std::vector<uint8_t>& rom);
int ds_egg_icon(DsGame game);
struct DsMon {
  int species=0, level=0, hp=0, maxHp=0, heldItem=0;
  uint32_t personality=0, experience=0, status=0;
  // Its own OT (trainer ID | secret ID << 16, block A +4, the record's +0x0C) and the Gen 4 / 5 shiny rule's answer.
  uint32_t otId=0;
  bool shiny=false;
  bool egg=false;
  int gender=0, nature=0, friendship=0;
  // Live max HP, Attack, Defense, Speed, Sp. Atk, Sp. Def, in cartridge order.
  std::array<int,6> stats{},ivs{},evs{};
  std::array<int,4> moves{}, pp{};
  std::string nickname;
};
struct DsItem { int id, count, pocket; };
// One PC box: its name, and the 30 records the game keeps (the same boxes the DS core's BOXES tab shows).
struct DsBox {
  std::string name;
  std::array<DsMon,30> mons{};
  std::array<bool,30> has{};
};
struct DsCompanion {
  DsGame game=DsGame::Platinum;
  bool valid=false, dexValid=false, nationalDex=false;
  std::vector<uint8_t> dexSeen, dexCaught;
  std::vector<uint8_t> eventFlags;
  int seenCount=0, caughtCount=0;
  int mapX=-1,mapY=-1,mapSkin=0,mapUnlock=0,playerGender=0;
  int tileX=-1,tileY=-1; // the player's own tile, in their map's matrix (the AREA map's)
  uint64_t arrivals=0;
  int repelSteps=0, money=0, badges=0, map=0;
  int hours=-1, minutes=0; // the play time, where the reader has it (a 3DS game's); -1 = not read
  std::string trainer;
  std::vector<DsMon> party;
  std::vector<DsItem> bag;
  std::vector<DsBox> boxes; // read by ds_read_boxes, beside the party
};
// A Unova Town Map: rows of seven (zone, place, x, y, kind, arrival flag, what shows it) and each zone's row (-1 = none).
struct DsMapPoints {
  const int* rows=nullptr; size_t count=0;
  const int* zones=nullptr; size_t zoneCount=0;
  const int* row(size_t i) const {return rows+i*7;}
  const int* of_zone(int zone) const {return zone>=0 && size_t(zone)<zoneCount && zones[zone]>=0?row(zones[zone]):nullptr;}
};
DsMapPoints ds_map_points(DsGame);
// DsCompanion::arrivals' bit for a place of the map, -1 when nothing marks it.
int ds_map_mark_bit(DsGame,const int* row);
bool ds_event_flag(const DsCompanion&,unsigned flag);
int ds_unova_month(const uint8_t* ram,size_t size,DsGame game);
bool ds_decode_mon(const uint8_t* raw, size_t size, DsMon& mon, DsGame game=DsGame::Platinum);
// The Gen 4 / 5 shiny rule (SHINY ALERT's read of a wild foe's record).
bool ds_shiny(uint32_t personality,uint32_t otId,bool egg);
DsCompanion ds_read_companion(const uint8_t* ram, size_t size,DsGame game=DsGame::Platinum);
// The PC's boxes from the running game's save (the same block the party comes from). False when this game's
// save isn't where the reader knows it; [out].boxes is left alone then.
struct DsDexArt;
// [art] (the cart's base stats and growth rates) gives each box Pokemon its level and full HP; without it, no HP.
bool ds_read_boxes(const uint8_t* ram, size_t size, DsGame game, DsCompanion& out, const DsDexArt* art=nullptr);
// A companion BOXES move in the running game: action 0 = deposit [partySlot] into [box], 1 = withdraw
// [box]'s [slot] into the party, 2 = swap them. Edits the live save in place; false and [error] when the game wouldn't
// (Mail held, the last POKéMON that can fight). A withdraw / swap needs [art] (the cart's base stats and growth rates)
// to give the Pokemon its real level and stats; without it the move is refused. The host checks the field is free first.
struct DsDexArt;
// Every party record whole and encrypted. The game decrypts them in place whenever it looks at one, and on the field every
// second frame ends in the middle of that: a move then would put a broken record in the box, or have the game encrypt
// whatever took its place. ds_box_move refuses until it's settled; the hosts run the game on to the next such frame first.
bool ds_party_settled(const uint8_t* ram, size_t size, DsGame game);
bool ds_box_move(const uint8_t* ram, size_t size, DsGame game, int action, int partySlot, int box, int slot, std::string& error,
                 const DsDexArt* art=nullptr);
bool ds_box_move_to(const uint8_t* ram, size_t size, DsGame game, int fromBox, int fromSlot, int toBox, int toSlot,
                    std::string& error);
const char* ds_species(int id,DsGame game=DsGame::Platinum);
const char* ds_move(int id,DsGame game=DsGame::Platinum);
const char* ds_item(int id,DsGame game=DsGame::Platinum);
const char* ds_place(int id,DsGame game=DsGame::Platinum);
// The same in English whatever the cart's language: what the guide's pages file a place under.
const char* ds_place_english(int id,DsGame game);
// The Gen 4 character table's text for [code], "" where it has none a font here draws.
const char* ds_gen4_char(uint16_t code);

const char* ds_nature(int id);
const char* ds_status(const DsMon& mon);

int ds_move_type(int id,DsGame game=DsGame::Platinum);
int ds_move_power(int id,DsGame game=DsGame::Platinum);
int ds_species_type(int id,int slot,DsGame game=DsGame::Platinum);

enum class DsRepelResult { Used, NotAvailable, StillActive, NoneLeft };
// [topUp] adds the item's steps to a REPEL already working (AUTO REFILL): 1..20 steps left, as the app's rule.
DsRepelResult ds_use_repel(const uint8_t* ram,size_t size,DsGame game,int item,
                         void (*write8)(uint32_t,uint8_t),bool topUp=false);
