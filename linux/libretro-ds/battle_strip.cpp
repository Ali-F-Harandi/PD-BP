// SPDX-License-Identifier: GPL-3.0-or-later
#include "battle_strip.h"
#include "data_gen.h"
#include "companion.h"
#include "battle_moves.h"
#include "cart_names.h"
#include "map_art.h"
extern "C" {
#include "pd_snapshot.h"
}
#include <algorithm>
#include <cstring>

bool DsBattleView::enabled(int slot) const {
  if(slot<0 || slot>=4)return false;
  if(panel==DsBattlePanel::Actions)return slot!=3 || !trainer;
  return panel==DsBattlePanel::Moves && moves[slot]>0 && pp[slot]>0;
}

namespace {
using namespace pd_ds_data;
std::vector<uint8_t> basePp;
// A hack's own names and types, from its cart (ds_battle_use_cart); empty for a retail one.
DsCartNames cart;
std::vector<DsMoveRecord> cartMoves;
bool known_species(int id,int retail){return id>=1 && id<(cart.species.empty()?retail:int(cart.species.size()));}
bool known_move(int id,int retail){return id>=0 && id<(cart.moves.empty()?retail:int(cart.moves.size()));}
// The cards' max PP: base PP and a fifth of it per PP Up (0 to 3), as the games count it; 0 when not known.
int max_pp(int move,int ups){
  if(move<=0 || size_t(move)>=basePp.size() || ups<0 || ups>3)return 0;
  const int base=basePp[move];
  return base?base+base*ups/5:0;
}
bool in_ram(uint32_t addr,unsigned last=0){
  return !(addr&3) && addr>=0x02000000 && addr<=0x023ffffc-last;
}

uint32_t gen4_battle_system(const PkNdsFieldGame* game,uint32_t (*read32)(uint32_t)) {
  const auto fs=read32(game->fieldSystemPtr);
  if(!in_ram(fs,game->offProcessManager))return {};
  const auto manager=read32(fs+game->offProcessManager);
  if(!in_ram(manager,battle_offChild))return {};
  const auto child=read32(manager+battle_offChild);
  const auto init=read32(game->battleTemplate);
  if(!init || !in_ram(child,battle_offAppData) || read32(child)!=init)return {};
  return read32(child+battle_offAppData);
}

DsBattleView read_gen4(const PkNdsFieldGame* game,uint32_t (*read32)(uint32_t)) {
  const auto system=gen4_battle_system(game,read32);
  if(!in_ram(system,game->offBattleContext))return {};
  const auto type=read32(system+battle_offBattleType);
  if(type&2)return {};
  const auto ctx=read32(system+game->offBattleContext);
  if(!in_ram(ctx,battle_offBattleMons+0x68) ||
     pk_nds_battle_command(game,read32)!=PK_NDS_BATTLE_SELECTING)return {};
  const auto step=read32(ctx)&0xff;
  if(step<1 || step>4)return {};
  // BattleMon fields from Android's Gen4Reader.decodeGen4BattleMon.
  const auto mon=ctx+battle_offBattleMons;
  DsBattleView view;
  view.species=read32(mon)&0xffff;
  if(!known_species(view.species,int(std::size(species))))return {};
  view.personality=read32(mon+0x68);
  view.trainer=type&1;
  view.panel=step<=2?DsBattlePanel::Actions:DsBattlePanel::Moves;
  // BattleMon's ppCur[4] at +0x2C, then ppUps[4] at +0x30 (level follows at +0x34, as Gen4Reader reads it).
  const auto pp=read32(mon+0x2c), ups=read32(mon+0x30);
  for(int slot=0;slot<4;++slot){
    const auto move=(read32(mon+0x0c+4*(slot/2))>>(16*(slot%2)))&0xffff;
    if(!known_move(int(move),int(std::size(moves))))return {};
    view.moves[slot]=move;
    view.pp[slot]=(pp>>(8*slot))&0xff;
    const int most=max_pp(move,(ups>>(8*slot))&0xff);
    view.maxPp[slot]=most>=view.pp[slot]?most:0;
  }
  return view;
}

uint32_t gen5_battle_proc(const PkNdsFieldGame* game,uint32_t (*read32)(uint32_t)) {
  const auto gs=read32(game->fieldSystemPtr);
  if(!in_ram(gs,game->offProcSys))return {};
  const auto ps=read32(gs+game->offProcSys);
  if(!in_ram(ps,game->offCurrentProc))return {};
  const auto proc=read32(ps+game->offCurrentProc);
  if(!in_ram(proc,game->offProcWork) || read32(proc+game->offProcOverlay)!=unsigned(game->battleOverlay))return {};
  return proc;
}

DsBattleView read_gen5(const PkNdsFieldGame* game,uint32_t (*read32)(uint32_t)) {
  const auto proc=gen5_battle_proc(game,read32);
  if(!proc)return {};
  // Gen5Reader.Gen5Battle: the setup's competitor and rule, and the
  // main module's first active player battler.
  const auto setup=read32(proc+0x10), main=read32(proc+game->offProcWork);
  if(!in_ram(setup,4) || read32(setup+4)!=0 || !in_ram(main,0xcc))return {};
  const auto mon=read32(main+0xcc), client=read32(main+game->offClient);
  if(!in_ram(mon,0x130) || !in_ram(client,0x54))return {};
  const auto view=read32(client+0x54);
  const bool sequel=game->battleOverlay==167;
  const unsigned scdOffset=sequel?0x1c4:0x180, inputOffset=sequel?0xbc:0xb0;
  if(!in_ram(view,scdOffset))return {};
  const auto scd=read32(view+scdOffset);
  if(!in_ram(scd,inputOffset))return {};
  const auto input=read32(scd+inputOffset);
  if(!in_ram(input,0x58))return {};
  // The shared field reader already checked the command, wait flag, and slide.
  const auto panel=read32(input+0x58)&0xff;
  if(panel!=1 && panel!=2)return {};
  DsBattleView result;
  result.gen5=true;
  result.trainer=read32(setup)!=0;
  result.species=read32(mon+0x0c)&0xffff;
  if(!known_species(result.species,int(std::size(unovaSpecies))))return {};
  result.panel=panel==1?DsBattlePanel::Actions:DsBattlePanel::Moves;
  // BTL_POKEPARAM's id (Gen5Reader's GEN5_POKE_ID): the place in the party it came from, the player's 0 to 5. A
  // switch reorders the battle's own array, not this.
  const auto id=(read32(mon+0x18)>>8)&0xff;
  if(id<6)result.partySlot=int(id);
  for(int slot=0;slot<4;++slot){
    const auto offset=0x104+slot*14;
    const auto id=(read32(mon+(offset&~3u))>>((offset&3)*8))&0xffff;
    if(!known_move(int(id),int(std::size(unovaMoves))))return {};
    const auto pp=offset+2;
    result.moves[slot]=id;
    result.pp[slot]=(read32(mon+(pp&~3u))>>((pp&3)*8))&0xff;
    // The byte after the current PP holds the max; trusted only where it is the base with 0 to 3 PP Ups.
    const int most=(read32(mon+((pp+1)&~3u))>>(((pp+1)&3)*8))&0xff;
    for(int k=0;k<=3;++k)
      if(most && most==max_pp(int(id),k) && most>=result.pp[slot])result.maxPp[slot]=most;
  }
  return result;
}
}

uint32_t ds_gen4_battle(const PkNdsFieldGame* game,uint32_t (*read32)(uint32_t)){return gen4_battle_system(game,read32);}
uint32_t ds_gen5_battle(const PkNdsFieldGame* game,uint32_t (*read32)(uint32_t)){return gen5_battle_proc(game,read32);}

void ds_battle_set_base_pp(std::vector<uint8_t> table){basePp=std::move(table);}

DsGame ds_battle_base(const PkNdsFieldGame* game,const char* code){
  // Origin HeartGold's battle engine is its own (battleManagerPtr).
  if(!game || !code || game->battleManagerPtr)return DsGame::Unsupported;
  if(game->gen==5)return game->battleOverlay==167?DsGame::Black2:DsGame::Black;
  if(!std::strncmp(code,"CPU",3))return DsGame::Platinum;
  if(!std::strncmp(code,"ADA",3))return DsGame::Diamond;
  if(!std::strncmp(code,"APA",3))return DsGame::Pearl;
  return !std::strncmp(code,"IPK",3) || !std::strncmp(code,"IPG",3)?DsGame::Johto:DsGame::Unsupported;
}
void ds_battle_use_retail(){cart={};cartMoves.clear();}
const DsBattleStyle* ds_battle_use_cart(const std::vector<uint8_t>& rom,const PkNdsFieldGame* game,const char* code){
  ds_battle_use_retail();
  const auto base=ds_battle_base(game,code);
  if(base==DsGame::Unsupported)return nullptr;
  auto names=ds_cart_names(rom,base);
  auto records=ds_move_records(rom,base,true);
  if(names.moves.empty() || records.size()<names.moves.size()*3/4)return nullptr;
  // Gen 4's type 9 is the "???" one move of retail's has (CURSE): a hack with more of them made it Fairy.
  if(!ds_unova(base) && std::count_if(records.begin(),records.end(),[](const DsMoveRecord& r){return r.pp>0 && r.type==9;})>2)
    for(auto& r:records)if(r.type==9)r.type=18;
  cart=std::move(names);cartMoves=std::move(records);
  std::vector<uint8_t> pp(cartMoves.size());
  std::transform(cartMoves.begin(),cartMoves.end(),pp.begin(),[](const DsMoveRecord& r){return uint8_t(std::clamp(r.pp,0,64));});
  ds_battle_set_base_pp(std::move(pp));
  return ds_battle_style(base==DsGame::Platinum?sha1:base==DsGame::Diamond?diamondSha1:base==DsGame::Pearl?pearlSha1:base==DsGame::Black2?black2Sha1:base==DsGame::Black?blackSha1:
                         std::strncmp(code,"IPG",3)?heartGoldSha1:soulSilverSha1);
}
// The game a battle's names are looked up in: the cart's own words where they were read (ds_use_names).
static DsGame named(const DsBattleView& view){
  return view.gen5?DsGame::Black:ds_names_game()!=DsGame::Unsupported?ds_names_game():DsGame::Platinum;
}
const char* ds_battle_move(const DsBattleView& view,int slot){
  const int id=view.moves[slot];
  if(!cart.moves.empty())return id>0 && size_t(id)<cart.moves.size()?cart.moves[id].c_str():"";
  return ds_move(id,named(view));
}
int ds_battle_move_type(const DsBattleView& view,int slot){
  const int id=view.moves[slot];
  if(!cart.moves.empty())return id>0 && size_t(id)<cartMoves.size()?cartMoves[id].type:-1;
  return ds_move_type(id,view.gen5?DsGame::Black:DsGame::Platinum);
}

DsBattleView ds_read_battle(const PkNdsFieldGame* game,uint32_t (*read32)(uint32_t),int scene) {
  if(!game || game->battleManagerPtr || !(scene&PK_NDS_FIELD_TOUCH_BATTLE_MENU))return {};
  const auto view=game->gen==5?read_gen5(game,read32):read_gen4(game,read32);
  if(view.panel==DsBattlePanel::Moves &&
     std::none_of(view.pp.begin(),view.pp.end(),[](int n){return n>0;}))return {};
  return view;
}

void ds_read_battle_companion(const PkNdsFieldGame* game,uint32_t (*read32)(uint32_t),
                              const uint8_t* ram,size_t ramSize,const DsCompanion& save,pd_snapshot& out) {
  out={};
  out.foeActive=out.foeNext=-1;
  if(!game || !ram || !save.valid || game->battleManagerPtr)return;
  auto at=[&](uint32_t addr,size_t count)->const uint8_t* {
    if(addr<0x02000000)return nullptr;
    const size_t offset=addr-0x02000000;
    return offset<=ramSize && count<=ramSize-offset?ram+offset:nullptr;
  };
  auto u16=[](const uint8_t* b){return unsigned(b[0]) | (unsigned(b[1])<<8);};
  const bool gen5=game->gen==5;
  const auto same_species=[&](int a,int b){return ds_base_species(a,save.game)==ds_base_species(b,save.game);};
  uint32_t foeParty=0,foePersonality=0;
  // Yours left, the foe's left, then a double's right ones; which of yours the game is asking (BATTLE INFO's side).
  std::array<uint32_t,4> identities{},mons{};
  if(gen5){
    // Gen5Reader.Gen5Battle: setup and the battle module's two client parties.
    const auto proc=gen5_battle_proc(game,read32);
    if(!proc)return;
    const auto setup=read32(proc+0x10),main=read32(proc+game->offProcWork);
    if(!in_ram(setup,0x28) || !in_ram(main,0x138))return;
    const auto rule=read32(setup+4);
    // 1 a double, 2 a triple (its middle ones): a second Pokemon a side; 3 a rotation, one out at a time.
    out.isDouble=rule!=0;
    out.isTrainer=read32(setup)!=0;
    foeParty=read32(setup+0x28);
    const bool second=rule==1 || rule==2;
    // A tag battle's partner and second foe are clients 2 and 3, with parties of their own (0x1c each, the count last): the one
    // out is their first, not the player's or the first foe's second (Gen5Reader's `beside`).
    const auto beside=[&](unsigned client)->uint32_t{
      if(!second)return 0;
      const auto other=main+0xcc+(client+2)*0x1c;
      return read32(other+0x18)?read32(other):read32(main+0xcc+client*0x1c+4);
    };
    mons={read32(main+0xcc),read32(main+0xe8),beside(0),beside(1)};
    const auto client=read32(main+game->offClient);
    out.asksRight=second && in_ram(client,0x54) && mons[2] && read32(client+0x08)==mons[2];
  }else{
    // Gen4Reader.Gen4Battle: BattleSystem.parties and BattleContext.battleMons.
    const auto system=gen4_battle_system(game,read32);
    if(!in_ram(system,std::max<unsigned>(game->offBattleContext,0x6c)))return;
    const auto ctx=read32(system+game->offBattleContext);
    if(!in_ram(ctx,battle_offBattleMons+4*0xc0))return;
    const auto type=read32(system+battle_offBattleType);
    out.isDouble=(type&2)!=0;
    out.isTrainer=(type&1)!=0;
    // BattleContext.curCommandState, a byte a battler: the second is asked once the first has picked.
    const auto step=read32(ctx);
    const auto picking=[&](int i){const unsigned n=(step>>(8*i))&0xff;return n>=1 && n<=10;};
    out.asksRight=out.isDouble && !picking(0) && picking(2);
    foeParty=read32(system+0x6c);
    for(unsigned i=0;i<(out.isDouble?4u:2u);++i)mons[i]=ctx+battle_offBattleMons+i*0xc0;
  }
  for(unsigned i=0;i<mons.size();++i){
    const auto* b=mons[i]?at(mons[i],gen5?0x142:0xc0):nullptr;
    if(!b)continue;
    auto& m=out.battlers[i];
    const int speciesId=u16(b+(gen5?0x0c:0));
    if(!ds_known_species(speciesId,save.game))continue;
    m.level=b[gen5?0x18:0x34];
    if(m.level<1 || m.level>100)continue;
    m.maxHp=gen5?u16(b+0x0e):int(read32(mons[i]+0x50));
    if(m.maxHp<=0 || m.maxHp>999)continue;
    // BTL_POKEPARAM's form as it is now (Gen5Reader's GEN5_POKE_FORM).
    m.species=gen5?ds_form_species(speciesId,b[0x141],save.game):speciesId;
    m.hp=std::clamp(gen5?int(u16(b+0x10)):int(read32(mons[i]+0x4c)),0,m.maxHp);
    const unsigned types=gen5?0xf8:0x24;
    auto battle_type=[&](int type) {
      if(gen5 && type>=9)++type; // The portable chart keeps the Gen 4 gap at 9.
      return type<=(save.game==DsGame::Boundless?18:17) && type!=9?type:PD_TYPE_NONE; // 18: its Fairy
    };
    m.type1=battle_type(b[types]);
    m.type2=battle_type(b[types+1]);
    m.status=gen5?0:read32(mons[i]+0x6c);
    for(int k=0;k<PD_NUM_MOVES;++k){
      m.moves[k]=u16(b+(gen5?0x104+k*14:0x0c+k*2));
      m.pp[k]=b[gen5?0x106+k*14:0x2c+k];
    }
    // The battle's own stats and stages (decodeGen4BattleMon / decodeGen5BattleMon), in the shared order: Attack, Defense,
    // Speed, Sp. Atk, Sp. Def; Gen 5 keeps Speed last.
    static constexpr int GEN5_ORDER[5]={0,1,4,2,3};
    for(int k=0;k<5;++k){
      const int from=gen5?GEN5_ORDER[k]:k;
      m.stats[k]=u16(b+(gen5?0xee:2)+2*from);
      m.stages[k+1]=static_cast<signed char>(std::clamp<int>(b[(gen5?0xfc:0x19)+from],0,12)-6);
    }
    for(int k=5;k<7;++k)m.stages[k+1]=static_cast<signed char>(std::clamp<int>(b[(gen5?0xfc:0x19)+k],0,12)-6);
    m.heldItem=u16(b+(gen5?0x12:0x78));
    m.ability=gen5?int(u16(b+0x16)):int(b[0x27]);
    m.hasFacts=m.stats[0]>0 && m.stats[1]>0;
    identities[i]=gen5?b[0x19]:read32(mons[i]+0x68);
    if(i==PD_POS_OPPONENT_LEFT){
      if(gen5)out.foeActive=identities[i]%6;
      else foePersonality=identities[i];
    }
  }
  if(!out.battlers[PD_POS_PLAYER_LEFT].species && !out.battlers[2].species)return;
  if(!out.battlers[PD_POS_OPPONENT_LEFT].species && !out.battlers[3].species)return;
  out.valid=out.inBattle=true;
  auto copy=[](pd_mon& dst,const DsMon& src){
    dst.species=src.species;dst.level=src.level;dst.hp=src.hp;dst.maxHp=src.maxHp;
    dst.status=src.status;dst.personality=src.personality;dst.egg=src.egg;dst.shiny=src.shiny;
    std::copy(src.moves.begin(),src.moves.end(),dst.moves);
    std::copy(src.pp.begin(),src.pp.end(),dst.pp);
    dst.heldItem=src.heldItem;
    dst.stats.valid=src.stats[1]>0; // the party fields (pd_bn_from_party)
    for(int k=0;k<6;++k)dst.stats.values[k]=src.stats[k];
  };
  for(const auto& mon:save.party){
    if(out.partyCount==PD_PARTY_SIZE)break;
    copy(out.party[out.partyCount++],mon);
  }
  // The benched ones as the battle has them: the save's party is only written when it ends, so a Pokemon fainted or
  // levelled up in it read as before until then (Gen5Reader's withBattle). Not where the battle set the level lower (a
  // facility's level 50).
  if(gen5){
    const auto proc=gen5_battle_proc(game,read32);
    const auto main=proc?read32(proc+game->offProcWork):0;
    for(int i=0;in_ram(main,0xe4) && i<PD_PARTY_SIZE;++i){
      const auto addr=read32(main+0xcc+4*i);
      const auto* b=addr?at(addr,0x142):nullptr;
      const int slot=b?b[0x19]:PD_PARTY_SIZE;
      if(slot>=out.partyCount || !same_species(int(u16(b+0x0c)),out.party[slot].species) || b[0x18]<out.party[slot].level)continue;
      const int most=u16(b+0x0e);
      if(most<=0 || most>999)continue;
      auto& mon=out.party[slot];
      mon.species=ds_form_species(int(u16(b+0x0c)),b[0x141],save.game); // one that changed form in the battle
      mon.level=b[0x18];mon.maxHp=most;mon.hp=std::min<int>(u16(b+0x10),most);
    }
  }else{
    const auto system=gen4_battle_system(game,read32);
    const auto party=in_ram(system,0x6c)?read32(system+0x68):0;
    if(in_ram(party,8) && int(read32(party+4))==out.partyCount)for(int i=0;i<out.partyCount;++i){
      const auto* record=at(party+8+i*monSize,monSize);
      DsMon mon;
      if(!record || !ds_decode_mon(record,monSize,mon,save.game) || mon.personality!=out.party[i].personality ||
         mon.species!=out.party[i].species || mon.level<out.party[i].level)continue;
      out.party[i].level=mon.level;out.party[i].hp=mon.hp;out.party[i].maxHp=mon.maxHp;out.party[i].status=mon.status;
    }
  }
  // The active slots' records can lag HP and PP during a turn.
  for(int pos=0;pos<4;pos+=2){
    const auto& live=out.battlers[pos];
    if(!live.species)continue;
    for(int i=0;i<out.partyCount;++i){
      auto& mon=out.party[i];
      const bool same=gen5?identities[pos]==unsigned(i):identities[pos]==mon.personality;
      if(!same || !same_species(live.species,mon.species))continue;
      mon.hp=live.hp;mon.maxHp=live.maxHp;if(!gen5)mon.status=live.status;
      std::copy(std::begin(live.moves),std::end(live.moves),mon.moves);
      std::copy(std::begin(live.pp),std::end(live.pp),mon.pp);
      break;
    }
  }
  // The foe's party record names its shininess even in a wild battle (both games keep the wild foe in the same
  // party structure the trainers' is read from), which SHINY ALERT counts on. The list below is a trainer's team.
  if(in_ram(foeParty,8)){
    const unsigned wildCount=read32(foeParty+4), stride=gen5?unova_monSize:monSize;
    if(wildCount>0 && wildCount<=PD_PARTY_SIZE){
      const auto* record=at(foeParty+8,stride);
      DsMon foe;
      if(record && ds_decode_mon(record,stride,foe,save.game) &&
         same_species(foe.species,out.battlers[PD_POS_OPPONENT_LEFT].species)){
        out.battlers[PD_POS_OPPONENT_LEFT].shiny=foe.shiny;
        out.battlers[PD_POS_OPPONENT_LEFT].hasIvs=true;
        for(int k=0;k<6;++k)out.battlers[PD_POS_OPPONENT_LEFT].ivs[k]=foe.ivs[k];
      }
    }
  }
  if(!out.isTrainer || !in_ram(foeParty,8)){out.foeActive=-1;return;}
  const unsigned count=read32(foeParty+4), stride=gen5?unova_monSize:monSize;
  if(!count || count>PD_PARTY_SIZE){out.foeActive=-1;return;}
  for(unsigned i=0;i<count;++i){
    const auto* record=at(foeParty+8+i*stride,stride);
    DsMon foe;
    if(!record || !ds_decode_mon(record,stride,foe,save.game)){
      out.foeActive=-1;return;
    }
    copy(out.foes[i],foe);
    if(!gen5 && foe.personality==foePersonality && foe.species==out.battlers[PD_POS_OPPONENT_LEFT].species)
      out.foeActive=int(i);
  }
  out.foeCount=int(count);
  if(out.foeActive>=out.foeCount)out.foeActive=-1;
  if(out.foeActive>=0){
    auto& foe=out.foes[out.foeActive];
    const int now=out.battlers[PD_POS_OPPONENT_LEFT].species;
    if(now && same_species(now,foe.species))foe.species=now;
  }
}

void ds_battle_party(DsCompanion& save,const pd_snapshot& battle){
  if(!battle.valid || !battle.inBattle)return;
  for(int i=0;i<battle.partyCount && size_t(i)<save.party.size();++i){
    const auto& from=battle.party[i];
    auto& mon=save.party[i];
    if(mon.egg || ds_base_species(mon.species,save.game)!=ds_base_species(from.species,save.game) || mon.personality!=from.personality)continue;
    mon.species=from.species;
    mon.level=from.level;mon.hp=from.hp;mon.maxHp=from.maxHp;mon.status=from.status;
    std::copy(std::begin(from.moves),std::end(from.moves),mon.moves.begin());
    std::copy(std::begin(from.pp),std::end(from.pp),mon.pp.begin());
  }
}

// The ball rows are the companion's battle read, a ball to a slot. Gen 4 fights on its own copy of the party
// (BattleSystem.parties[0], beside the foe's at +0x6c) and writes it back afterwards, so a benched Pokemon's faint or
// status is only there until the battle ends.
void ds_read_battle_balls(const PkNdsFieldGame* game,uint32_t (*read32)(uint32_t),
                          const uint8_t* ram,size_t ramSize,const DsCompanion& save,DsBattleView& view) {
  view.balls=false;
  view.partyBalls={};view.foeBalls={};
  pd_snapshot info;
  ds_read_battle_companion(game,read32,ram,ramSize,save,info);
  if(!info.valid || info.isDouble)return;
  auto state=[](int species,int hp,uint32_t status)->uint8_t {return !species?0:hp<=0?3:status?2:1;};
  for(int i=0;i<info.partyCount;++i)
    view.partyBalls[i]=state(info.party[i].species,info.party[i].egg?1:info.party[i].hp,info.party[i].status);
  if(game->gen!=5){
    const auto system=gen4_battle_system(game,read32);
    const auto party=in_ram(system,0x6c)?read32(system+0x68):0;
    if(in_ram(party,8) && int(read32(party+4))==info.partyCount)
      for(int i=0;i<info.partyCount;++i){
        const size_t offset=party+8+i*monSize-0x02000000;
        DsMon mon;
        if(offset+monSize>ramSize || !ds_decode_mon(ram+offset,monSize,mon,save.game))break;
        if(mon.species!=info.party[i].species)break;
        // The Pokemon out front is fresher in its battler than in either party.
        if(mon.personality==info.party[i].personality && info.party[i].species==info.battlers[PD_POS_PLAYER_LEFT].species &&
           view.personality==mon.personality)continue;
        view.partyBalls[i]=state(mon.species,mon.egg?1:mon.hp,mon.status);
      }
  }
  for(int i=0;i<info.foeCount;++i){
    const auto& foe=info.foes[i];
    const bool out=i==info.foeActive;
    const auto& live=info.battlers[PD_POS_OPPONENT_LEFT];
    view.foeBalls[i]=out?state(live.species,live.hp,live.status):state(foe.species,foe.hp,foe.status);
  }
  if(game->gen==5){
    // Gen 5's save record and the setup's foe party stay as the battle began, so a benched faint never showed there.
    // Gen5Reader.Gen5Battle's parties: the main module's two clients, 0x1c bytes each, a BTL_POKEPARAM for every place
    // in the battle's order (a switch reorders them), each with its live HP (+0x10) and its place in the party it came
    // from (+0x19; the foe's from 12). A place with no battler keeps the save's (or the setup's) reading.
    const auto proc=gen5_battle_proc(game,read32);
    const auto main=proc?read32(proc+game->offProcWork):0;
    if(in_ram(main,0xcc+2*0x1c))
      for(int client=0;client<2;++client)for(int i=0;i<6;++i){
        const auto mon=read32(main+0xcc+client*0x1c+4*i);
        if(!in_ram(mon,0x18))continue;
        const int speciesId=read32(mon+0x0c)&0xffff;
        const int slot=int((read32(mon+0x18)>>8)&0xff)%6;
        const auto& known=client?info.foes[slot]:info.party[slot];
        if(slot>=(client?info.foeCount:info.partyCount) || !speciesId || ds_base_species(known.species,save.game)!=speciesId || known.egg)continue;
        (client?view.foeBalls:view.partyBalls)[slot]=state(speciesId,int(read32(mon+0x10)&0xffff),known.status);
      }
  }
  view.balls=true;
}

const char* ds_battle_species(const DsBattleView& view){
  if(!cart.species.empty())return view.species>0 && size_t(view.species)<cart.species.size()?cart.species[view.species].c_str():"";
  return ds_species(view.species,named(view));
}

void DsBattleStrip::select(const DsBattleView& view,int dx,int dy,bool accept,bool back) {
  if(view.panel!=panel && view.panel==DsBattlePanel::Moves){
    if(!moveKept||moveSpecies!=view.species||movePersonality!=view.personality||movePartySlot!=view.partySlot||
       !view.moves[moveFocus])moveFocus=0;
    moveKept=true;moveSpecies=view.species;movePersonality=view.personality;movePartySlot=view.partySlot;
    moveReadyFrames=0;
    while(moveFocus<3 && !view.enabled(moveFocus))++moveFocus;
  }
  panel=view.panel;
  if(panel==DsBattlePanel::Native || tapFrames)return;
  const bool moves=panel==DsBattlePanel::Moves;
  int& focus=moves?moveFocus:actionFocus;
  if(!view.enabled(focus))for(int i=0;i<4;++i)if(view.enabled(i)){focus=i;break;}
  const int next=std::clamp(focus%2+dx,0,1)+2*std::clamp(focus/2+dy,0,1);
  if(view.enabled(next))focus=next;
  // Gen 5 briefly reports a ready move panel between two native slides.
  // Wait for it to stay ready before injecting a tap, as Android does.
  if(moves&&view.gen5&&moveReadyFrames<4 && ++moveReadyFrames<4)return;
  // Native touch targets from Android's NdsBattleTaps.Layout.
  static constexpr DsBattleTap actions[]={{true,128,90},{true,40,170},{true,215,170},{true,128,170}};
  static constexpr DsBattleTap cards[]={{true,64,42},{true,192,42},{true,64,113},{true,192,113}};
  static constexpr DsBattleTap unovaActions[]={{true,128,80},{true,30,172},{true,222,172},{true,128,178}};
  static constexpr DsBattleTap unovaCards[]={{true,63,56},{true,191,56},{true,63,104},{true,191,104}};
  if(moves && back){
    tap=view.gen5?DsBattleTap{true,230,175}:DsBattleTap{true,128,175};
    moveCommitFrames=18;
    cancelingMove=true;
  }
  else if(accept && view.enabled(focus)){
    tap=moves?(view.gen5?unovaCards:cards)[focus]:(view.gen5?unovaActions:actions)[focus];
    // A single battle briefly retains the old move panel while resolving
    // the target. Let an actual native prompt through if it persists.
    if(moves){moveCommitFrames=18;cancelingMove=false;}
  }
  else return;
  tapFrames=5;
}
DsBattleTap DsBattleStrip::tick(){
  if(moveCommitFrames>0)--moveCommitFrames;
  return tapFrames && tapFrames-->2?tap:DsBattleTap{};
}
