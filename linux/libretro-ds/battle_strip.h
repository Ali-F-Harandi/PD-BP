// SPDX-License-Identifier: GPL-3.0-or-later
#pragma once
#include <array>
#include <cstddef>
#include <cstdint>
#include <string>
#include <vector>
#include "pk_nds_field.h"

struct DsCompanion;
struct pd_snapshot;

enum class DsGame;
enum class DsBattlePanel { Native, Actions, Moves };
enum class DsBattleLook { Platinum, HeartGold, SoulSilver, Unova, Unova2 };
struct DsBattleView {
  DsBattlePanel panel=DsBattlePanel::Native;
  bool trainer=false;
  bool gen5=false;
  int species=0;
  uint32_t personality=0;
  int partySlot=-1; // Gen 5: the battler's place in the player's party (Gen 4 matches by [personality] instead)
  std::array<int,4> moves{},pp{};
  std::array<int,4> maxPp{}; // 0 = not known (no base-PP table for this cart): the card shows PP alone
  // The touch screen's ball rows, per slot: 0 empty, 1 healthy, 2 a status condition, 3 fainted. Drawn where [balls].
  bool balls=false;
  std::array<uint8_t,6> partyBalls{},foeBalls{};
  bool enabled(int slot) const;
};

// Each move's base PP from the cart's own move table (ds_move_base_pp), for maxPp. An empty table: no maxPp.
void ds_battle_set_base_pp(std::vector<uint8_t> table);
// Call only after the exact supported ROM identity has been established.
DsBattleView ds_read_battle(const PkNdsFieldGame*,uint32_t (*read32)(uint32_t),int scene);
void ds_read_battle_companion(const PkNdsFieldGame*,uint32_t (*read32)(uint32_t),
                              const uint8_t* ram,size_t ramSize,const DsCompanion&,pd_snapshot&);
// The battle's own HP and level (and, in Gen 4, status) into the save's party: the save is written when it ends.
void ds_battle_party(DsCompanion&,const pd_snapshot& battle);
// The running battle's BattleSystem (Gen 4) and proc (Gen 5), 0 outside one.
uint32_t ds_gen4_battle(const PkNdsFieldGame*,uint32_t (*read32)(uint32_t));
uint32_t ds_gen5_battle(const PkNdsFieldGame*,uint32_t (*read32)(uint32_t));
// Fills the view's ball rows from the battle (see DsBattleView::balls); the foe's row only against a trainer.
void ds_read_battle_balls(const PkNdsFieldGame*,uint32_t (*read32)(uint32_t),
                          const uint8_t* ram,size_t ramSize,const DsCompanion&,DsBattleView&);
const char* ds_battle_species(const DsBattleView&);

struct DsBattleTap { bool down=false; int x=0,y=0; };
struct DsBattleStrip {
  DsBattlePanel panel=DsBattlePanel::Native;
  int actionFocus=0,moveFocus=0,tapFrames=0;
  int moveReadyFrames=0;
  int moveCommitFrames=0;
  bool cancelingMove=false;
  DsBattleTap tap{};
  // Whose move [moveFocus] is: the moves open on the one last picked while the same Pokemon stays out, as the game's own
  // cursor does (the app's DsBattleMenuState.openMoves). A new battle starts on the first (battle_over).
  bool moveKept=false;
  int moveSpecies=0,movePartySlot=-1;
  uint32_t movePersonality=0;
  void battle_over(){moveKept=false;}
  void select(const DsBattleView&,int dx,int dy,bool accept,bool back);
  DsBattleTap tick();
};

// Keep theme selection separate from ROM telemetry and touch coordinates.
struct DsBattleColors { uint32_t face,dark,mid,light,lit,shadow; };
struct DsBattleStyle {
  int bandTop,textTop;
  std::array<DsBattleColors,4> actions;
  DsBattleLook look=DsBattleLook::Platinum;
};
extern const DsBattleStyle ds_platinum_battle_style;
const DsBattleStyle* ds_battle_style(const char* sha1);
// The strip on a cart no hash knows (a hack): the retail game its header and code run as ([code] = the cart's game code), or
// Unsupported where there is none.
DsGame ds_battle_base(const PkNdsFieldGame*,const char* code);
// Its look, once the cart has given its own species and move names, types and PP (a hack renames and retypes some): NULL
// where it doesn't, and the touch screen floats in instead. The names go with the next ds_battle_use_retail.
const DsBattleStyle* ds_battle_use_cart(const std::vector<uint8_t>& rom,const PkNdsFieldGame*,const char* code);
void ds_battle_use_retail();
const char* ds_battle_move(const DsBattleView&,int slot);
int ds_battle_move_type(const DsBattleView&,int slot);
bool ds_platinum_has_command_art(const uint32_t* lower);
bool ds_platinum_has_move_art(const uint32_t* lower,const DsBattleView& view);
inline uint16_t ds_rgb565(uint32_t p) {
  return ((p>>8)&0xf800)|((p>>5)&0x7e0)|((p>>3)&31);
}
// The cursor's pulse: the brackets step out and back, [ds_battle_pulse_frames] frames each way. The strip's picture
// depends on [frame] through this alone.
constexpr unsigned ds_battle_pulse_frames=24;
inline bool ds_battle_pulse(unsigned frame){return (frame/ds_battle_pulse_frames)&1;}
// [active] draws the cursor on [focus] (0 to 3; 4 is the move panel's back plate); [pressed] shows that plate held down
// instead (a tap is in flight).
void ds_draw_battle_strip(uint32_t* stage,const DsBattleStyle&,const DsBattleView&,
                          const std::string& nickname,int focus,bool active,unsigned frame,
                          const uint32_t* panelArt=nullptr,bool pressed=false);
