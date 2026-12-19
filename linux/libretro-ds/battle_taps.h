// SPDX-License-Identifier: GPL-3.0-or-later
// The BATTLE tab's buttons on a DS game (the app's NdsBattleTaps): a pick is the game's own touch-screen buttons pressed with
// the stylus, a step a frame - FIGHT then the move's card, POKéMON then the Pokemon's panel and its SHIFT, BAG then the ball
// and USE. The battle's own state says when each screen takes a touch.
#pragma once
#include <cstdint>
#include <deque>
#include <string>
#include "battle_strip.h"
extern "C" {
#include "pd_binput.h"
#include "pd_snapshot.h"
}

// What the battle waits for (readGen4BattleInput / readGen5BattleInput); PD_BATTLE_NONE outside one.
pd_battle_state ds_battle_input(const PkNdsFieldGame*,uint32_t (*read32)(uint32_t));
// The party screen's panel (0 top left, 1 top right, then down) showing the Pokemon with [personality], the [slot]th of the
// save's party; -1: none (a double, the one out, not in the battle).
int ds_switch_place(const PkNdsFieldGame*,uint32_t (*read32)(uint32_t),uint32_t personality,int slot);
// How the battle bag reaches [item] ([balls]: the bag's balls in its order): its LAST USED ITEM (6), the panel 0 to 5 on the
// page the ball pocket opens on, or -1 where neither does (dsBallThrow).
int ds_ball_throw(const PkNdsFieldGame*,uint32_t (*read32)(uint32_t),const std::vector<int>& balls,int item);

struct DsBattleTaps {
  // Where a game's battle screens have their buttons, in touch-screen pixels.
  struct Point { int x,y; };
  struct Layout {
    Point actions[4];           // FIGHT, BAG, POKéMON, RUN
    Point moves[4],cancel;
    Point party[6],shift;       // shift.x 0: no switch here
    int partySettle;            // frames the bag / party screen is up before it takes a touch
    Point back;                 // its return arrow; x 0: BACK can't close it
    bool bag;                   // the battle bag's places are known
  };
  static const Layout& layout_for(const PkNdsFieldGame*);
  const Layout* layout=nullptr;
  pd_battle_state state=PD_BATTLE_NONE;
  bool busy()const{return !steps.empty();}
  void cancel(){steps.clear();frames=phase=0;}
  void action(int index);
  void move(int index);
  void switch_to(int place);
  void throw_ball(int how); // ds_ball_throw's answer
  void back();
  // Before each frame, with the battle's state: the stylus while a pick plays.
  DsBattleTap tick(pd_battle_state now);
private:
  enum Kind { Press, WaitFor, Wait, IfStill };
  struct Step { Kind kind; Point at; pd_battle_state state; int count; bool again; };
  std::deque<Step> steps;
  int frames=0,phase=0,stateFrames=0;
  Point lastSlot{};
  bool ready(bool party=false)const;
  void tap(Point p){steps.push_back({Press,p,PD_BATTLE_NONE,0,false});}
  void wait(int n){steps.push_back({Wait,{},PD_BATTLE_NONE,n,false});}
  void wait_for(pd_battle_state s,int settle){steps.push_back({WaitFor,{},s,settle,false});}
  void next(){steps.pop_front();frames=phase=0;}
};

// What the companion's BATTLE tab asks of a game's battle: its state, and the picks played on its own buttons.
struct DsBattleControl {
  virtual ~DsBattleControl()=default;
  virtual pd_battle_state state()const=0;
  virtual bool busy()const=0; // a pick is still being pressed
  virtual bool can_switch()const=0;
  virtual void action(int index)=0; // FIGHT, BAG, POKéMON, RUN
  virtual void move(int index)=0;
  virtual void switch_to(uint32_t personality,int slot)=0; // [slot]: its place in the save's party
  virtual void back()=0;
  // LAST BALL: whether [item] of the bag's [balls] can be thrown by its buttons now, and the throw.
  virtual bool ball_ready(const std::vector<int>& balls,int item)const=0;
  virtual void throw_ball(const std::vector<int>& balls,int item)=0;
};
struct DsNdsBattle final:DsBattleControl {
  DsBattleTaps taps;
  void reset(const PkNdsFieldGame*,uint32_t (*read32)(uint32_t));
  DsBattleTap tick(){return game?taps.tick(state()):DsBattleTap{};}
  pd_battle_state state()const override;
  bool busy()const override;
  bool can_switch()const override;
  void action(int index)override;
  void move(int index)override;
  void switch_to(uint32_t personality,int slot)override;
  void back()override;
  bool ball_ready(const std::vector<int>& balls,int item)const override;
  void throw_ball(const std::vector<int>& balls,int item)override;
private:
  const PkNdsFieldGame* game=nullptr;
  uint32_t (*read32)(uint32_t)=nullptr;
};
