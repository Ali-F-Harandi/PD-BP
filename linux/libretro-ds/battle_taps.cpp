// SPDX-License-Identifier: GPL-3.0-or-later
// See battle_taps.h. Places and waits from NdsBattleTaps.kt (each found headless there); keep in sync.
#include "battle_taps.h"
#include <algorithm>
#include "data_gen.h"

using namespace pd_ds_data;
namespace {
bool in_ram(uint32_t p,size_t n){return p>=0x02000000 && p<0x02400000 && n<=0x02400000-p;}
constexpr int TAP_FRAMES=3,GAP_FRAMES=2,SETTLE=4,TIMEOUT=120,SHIFT_WAIT=12,SWITCH_CHECK=60,BAG_SCREEN=55;
constexpr DsBattleTaps::Point LAST_USED{104,172},BALL_POCKET{192,43},USE{104,172};
constexpr DsBattleTaps::Point SLOTS[6]={{64,31},{192,31},{64,79},{192,79},{64,127},{192,127}};
const DsBattleTaps::Layout GEN4{
  {{128,90},{40,170},{215,170},{128,170}},{{64,42},{192,42},{64,113},{192,113}},{128,175},
  {{64,23},{192,23},{64,71},{192,71},{64,119},{192,119}},{128,80},60,{236,172},true};
const DsBattleTaps::Layout GEN5{
  {{128,80},{30,172},{222,172},{128,178}},{{63,56},{191,56},{63,104},{191,104}},{230,175},
  {{64,23},{192,23},{64,71},{192,71},{64,119},{192,119}},{128,80},75,{0,0},true};

// Diamond / Pearl, the US carts or a port (pk_nds_field.cpp's diamondPearl): Platinum's battle with two offsets of its own.
bool diamond_pearl(const PkNdsFieldGame* game){return game->callSet==11 || (game->callSet>=400 && game->callSet<500);}

unsigned byte_at(uint32_t (*read32)(uint32_t),uint32_t a){return (read32(a&~3u)>>(8*(a&3)))&0xff;}
unsigned half_at(uint32_t (*read32)(uint32_t),uint32_t a){return byte_at(read32,a)|byte_at(read32,a+1)<<8;}
}

pd_battle_state ds_battle_input(const PkNdsFieldGame* game,uint32_t (*read32)(uint32_t)){
  if(!game || game->battleManagerPtr)return PD_BATTLE_NONE;
  if(game->gen==5){
    const auto proc=ds_gen5_battle(game,read32);
    if(!proc)return PD_BATTLE_NONE;
    const auto main=read32(proc+game->offProcWork);
    const auto client=in_ram(main,game->offClient+4)?read32(main+game->offClient):0;
    const auto adapter=in_ram(client,game->offAdapter+4)?read32(client+game->offAdapter):0;
    if(!in_ram(adapter,game->offAdapterCommand+4))return PD_BATTLE_BUSY;
    const auto command=byte_at(read32,adapter+game->offAdapterCommand);
    if(command==5)return PD_BATTLE_PARTY_OPEN; // a fainted Pokemon's replacement
    if(command!=3)return PD_BATTLE_BUSY;
    const bool sequel=game->battleOverlay==167;
    const auto view=in_ram(client,0x58)?read32(client+0x54):0;
    const auto scd=in_ram(view,0x200)?read32(view+(sequel?0x1c4:0x180)):0;
    const auto input=in_ram(scd,0xc0)?read32(scd+(sequel?0xbc:0xb0)):0;
    if(!in_ram(input,0x5c))return PD_BATTLE_BUSY;
    const bool waiting=byte_at(read32,scd+0x60) && !read32(input+8);
    const auto panel=byte_at(read32,input+0x58),screen=byte_at(read32,scd+0x98);
    if(panel==1)return waiting?PD_BATTLE_ACTION:PD_BATTLE_BUSY;
    if(panel==2)return waiting?PD_BATTLE_MOVE:PD_BATTLE_BUSY;
    return screen==2?PD_BATTLE_BAG_OPEN:screen==3?PD_BATTLE_PARTY_OPEN:PD_BATTLE_BUSY;
  }
  const auto system=ds_gen4_battle(game,read32);
  if(!in_ram(system,0x1a0))return PD_BATTLE_NONE;
  const auto ctx=read32(system+game->offBattleContext);
  if(!in_ram(ctx,game->offCommand+4))return PD_BATTLE_NONE;
  if(read32(ctx+game->offCommand)!=5)return PD_BATTLE_BUSY; // CONTROLLER_COMMAND_SELECTION_SCREEN_INPUT
  const auto input=read32(system+0x19c);
  const unsigned panel=diamond_pearl(game)?0x4cc:0x4d0; // the panel's first text object (Gen4Battle.offPanelShown)
  const bool shown=in_ram(input,panel+4) && in_ram(read32(input+panel),4);
  const auto word=read32(ctx);
  const auto step=[&](int i){return (word>>(8*i))&0xff;};
  const bool right=!(step(0)>=1 && step(0)<=10) && step(2)>=1 && step(2)<=10;
  switch(step(right?2:0)){
    case 1:case 2:return shown?PD_BATTLE_ACTION:PD_BATTLE_BUSY;
    case 3:case 4:return shown?PD_BATTLE_MOVE:PD_BATTLE_BUSY;
    case 7:case 8:return PD_BATTLE_BAG_OPEN;
    case 9:case 10:return PD_BATTLE_PARTY_OPEN;
    default:return PD_BATTLE_BUSY;
  }
}

int ds_switch_place(const PkNdsFieldGame* game,uint32_t (*read32)(uint32_t),uint32_t personality,int slot){
  if(!game || !personality)return -1;
  if(game->gen==5){
    const auto proc=ds_gen5_battle(game,read32);
    const auto setup=proc?read32(proc+0x10):0,main=proc?read32(proc+game->offProcWork):0;
    if(!in_ram(setup,8) || read32(setup+4) || !in_ram(main,0xe4))return -1;
    // The main module's places, each with its place in the party it came from; the first is the one out.
    for(int i=1;i<6;++i){
      const auto mon=read32(main+0xcc+4*i);
      if(in_ram(mon,0x1c) && int(byte_at(read32,mon+0x19))==slot)return i;
    }
    return -1;
  }
  const auto system=ds_gen4_battle(game,read32);
  if(!in_ram(system,0x1a0) || (read32(system+battle_offBattleType)&2))return -1;
  const auto ctx=read32(system+game->offBattleContext),party=read32(system+0x68);
  if(!in_ram(ctx,0x3140) || !in_ram(party,8+6*monSize))return -1;
  const int count=int(std::min<uint32_t>(6,read32(party+4)));
  int index=-1,place=-1;
  unsigned seen=0;
  for(int i=0;i<count;++i)if(read32(party+8+i*monSize)==personality){index=i;break;}
  for(int i=0;i<count;++i){
    const int at=int(byte_at(read32,ctx+0x312c+i)); // BattleContext.partyOrder[0]
    if(at<count)seen|=1u<<at;
    if(at==index && place<0)place=i;
  }
  // The battle's order is the party shuffled: anything else would tap a wrong panel.
  return index>=0 && seen==(1u<<count)-1 && place>0?place:-1;
}

int ds_ball_throw(const PkNdsFieldGame* game,uint32_t (*read32)(uint32_t),const std::vector<int>& balls,int item){
  const auto found=std::find(balls.begin(),balls.end(),item);
  if(!game || found==balls.end() || game->battleManagerPtr)return -1;
  const int index=int(found-balls.begin()),pages=int(balls.size()+5)/6;
  // The bag's cursor (gen4BallCursor, gen5BallCursor): Platinum's and HeartGold's FieldSystem points at it, Black's and
  // White's GameSystem; not found on their sequels.
  const bool unova=game->gen==5,platinum=!unova && !game->rateBytes;
  if(unova && game->battleOverlay==167)return -1;
  const auto owner=read32(game->fieldSystemPtr);
  const unsigned at=unova?0x238:platinum && !diamond_pearl(game)?0x98:0x94;
  const auto cursor=in_ram(owner,at+4)?read32(owner+at):0;
  if(!in_ram(cursor,0x40))return -1;
  const unsigned page=byte_at(read32,cursor+(unova?0x1c:0x14+2)),
    last=half_at(read32,cursor+(unova?0x28:0x1e)),pocket=half_at(read32,cursor+(unova?0x2a:0x20));
  if(pocket>3)return -1;
  if(int(last)==item && pocket==2)return 6;
  if(pages>1 && !unova && !platinum)return -1; // HeartGold's page isn't checked
  return index/6==int(std::min<unsigned>(page,unsigned(pages-1)))?index%6:-1;
}

const DsBattleTaps::Layout& DsBattleTaps::layout_for(const PkNdsFieldGame* game){return game && game->gen==5?GEN5:GEN4;}

// One pick at a time, from the menu the battle shows (a switch also from the party screen a faint opened).
bool DsBattleTaps::ready(bool party)const{
  return layout && steps.empty() && (state==PD_BATTLE_ACTION || state==PD_BATTLE_MOVE || (party && state==PD_BATTLE_PARTY_OPEN));
}
void DsBattleTaps::action(int index){
  if(ready() && index>=0 && index<4)tap(layout->actions[index]);
}
void DsBattleTaps::move(int index){
  if(!ready() || index<0 || index>3)return;
  if(state!=PD_BATTLE_MOVE){tap(layout->actions[0]);wait_for(PD_BATTLE_MOVE,SETTLE);}
  tap(layout->moves[index]);
}
void DsBattleTaps::switch_to(int place){
  if(!ready(true) || place<0 || place>5 || !layout->shift.x)return;
  if(state!=PD_BATTLE_PARTY_OPEN)tap(layout->actions[2]);
  wait_for(PD_BATTLE_PARTY_OPEN,layout->partySettle);
  lastSlot=layout->party[place];
  tap(lastSlot);wait(SHIFT_WAIT);tap(layout->shift);
  // The screen can drop a touch while it fades in: the panel and SHIFT once more where it's still up.
  wait(SWITCH_CHECK);
  steps.push_back({IfStill,{},PD_BATTLE_PARTY_OPEN,0,true});
}
void DsBattleTaps::throw_ball(int how){
  if(!ready() || how<0 || how>6 || !layout->bag)return;
  tap(layout->actions[1]);
  wait_for(PD_BATTLE_BAG_OPEN,layout->partySettle);
  if(how==6)tap(LAST_USED);
  else{tap(BALL_POCKET);wait(BAG_SCREEN);tap(SLOTS[how]);}
  wait(BAG_SCREEN);
  tap(USE);
}
void DsBattleTaps::back(){
  if(!layout || !steps.empty())return;
  if(state==PD_BATTLE_MOVE)tap(layout->cancel);
  else if((state==PD_BATTLE_BAG_OPEN || state==PD_BATTLE_PARTY_OPEN) && layout->back.x){
    if(stateFrames<layout->partySettle)wait(layout->partySettle-stateFrames);
    // The arrow sits where the command panel has POKéMON: only while that screen is still up.
    steps.push_back({IfStill,layout->back,state,0,false});
  }
}
DsBattleTap DsBattleTaps::tick(pd_battle_state now){
  stateFrames=now==state?stateFrames+1:0;
  state=now;
  if(now==PD_BATTLE_NONE)cancel();
  if(steps.empty())return {};
  const Step s=steps.front();
  switch(s.kind){
    case Press:{
      const bool down=frames<TAP_FRAMES;
      if(++frames>=TAP_FRAMES+GAP_FRAMES)next();
      return {down,s.at.x,s.at.y};
    }
    case WaitFor:
      if(!phase){
        if(now==s.state){phase=1;frames=0;}
        else if(++frames>=TIMEOUT)cancel();
      }else if(now!=s.state)phase=frames=0;
      else if(++frames>=s.count)next();
      break;
    case Wait:
      if(++frames>=s.count)next();
      break;
    case IfStill:
      next();
      if(now!=s.state)break;
      if(s.again){tap(lastSlot);wait(SHIFT_WAIT);tap(layout->shift);}
      else tap(s.at);
      break;
  }
  return {};
}

// ---- the controller ----
void DsNdsBattle::reset(const PkNdsFieldGame* g,uint32_t (*read)(uint32_t)){
  game=g && !g->battleManagerPtr?g:nullptr;read32=read;
  taps=DsBattleTaps{};
  if(game)taps.layout=&DsBattleTaps::layout_for(game);
}
pd_battle_state DsNdsBattle::state()const{return game?ds_battle_input(game,read32):PD_BATTLE_NONE;}
bool DsNdsBattle::busy()const{return taps.busy();}
bool DsNdsBattle::can_switch()const{return game && taps.layout->shift.x;}
void DsNdsBattle::action(int index){taps.state=state();taps.action(index);}
void DsNdsBattle::move(int index){taps.state=state();taps.move(index);}
void DsNdsBattle::switch_to(uint32_t personality,int slot){
  taps.state=state();taps.switch_to(game?ds_switch_place(game,read32,personality,slot):-1);
}
void DsNdsBattle::back(){taps.state=state();taps.back();}
bool DsNdsBattle::ball_ready(const std::vector<int>& balls,int item)const{
  return game && taps.layout->bag && ds_ball_throw(game,read32,balls,item)>=0;
}
void DsNdsBattle::throw_ball(const std::vector<int>& balls,int item){
  taps.state=state();taps.throw_ball(game?ds_ball_throw(game,read32,balls,item):-1);
}
