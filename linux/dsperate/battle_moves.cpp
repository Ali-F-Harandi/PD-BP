// GPL-3.0. See battle_moves.h. The advice is the app's MoveAdvisor (MoveAdvice.kt) over a DS cart's records; keep in sync.
#include "battle_moves.h"
#include <algorithm>
#include <cstdlib>
#include <cstring>
#include "boundless.h"
#include "data_gen.h"
extern "C" {
#include "pd_battle_numbers.h"
#include "pd_save.h"
#include "pd_tables.h"
}

namespace {
std::vector<DsMoveRecord> records;
std::vector<std::string> abilities;
DsGame running=DsGame::Unsupported;

bool own_move(int id,int* accuracy,int* pp,int* priority,int* category){
  const auto* m=ds_move_record(id);
  if(!m)return false;
  *accuracy=m->accuracy;*pp=m->pp;*priority=m->priority;*category=m->category;
  return true;
}
const char* own_name(int id){const char* s=ds_move(id,running);return s && *s?s:nullptr;}
bool own_kind(int id,int* type,int* power){
  const auto* m=ds_move_record(id);
  if(!m)return false;
  *type=m->type<0?PD_TYPE_NONE:m->type;*power=m->power;
  return true;
}
bool own_species(int id,int* a,int* b){
  const int x=ds_species_type(id,0,running),y=ds_species_type(id,1,running);
  *a=x<0?PD_TYPE_NONE:x;*b=y<0?PD_TYPE_NONE:y;
  return x>=0;
}
const char* own_item(int id){return id>0?ds_item(id,running):nullptr;}
const char* own_ability(int id){return id>0 && size_t(id)<abilities.size()?abilities[id].c_str():nullptr;}
const struct pd_own_types TYPES{nullptr,0,nullptr,own_move,own_name,own_kind,own_species,own_item,own_ability};
// Boundless Black 2's: the portable names with Fairy after them, and the chart its cart keeps.
const char* const FAIRY_NAMES[DS_TYPE_FAIRY+1]={"Normal","Fighting","Flying","Poison","Ground","Rock","Bug","Ghost","Steel","???",
  "Fire","Water","Grass","Electric","Psychic","Ice","Dragon","Dark","Fairy"};
int fairy_pct(int atk,int def){
  const auto* b=ds_boundless(running);
  const auto cart=[](int type){return type==9 || type<0 || type>DS_TYPE_FAIRY?-1:type>9?type-1:type;};
  const int a=cart(atk),d=cart(def);
  return !b || a<0 || d<0?100:b->chart[a*18+d]*25;
}
const struct pd_own_types FAIRY_TYPES{FAIRY_NAMES,DS_TYPE_FAIRY+1,fairy_pct,own_move,own_name,own_kind,own_species,own_item,own_ability};
bool own_effect(int id,int* number,int* hits,int* drain){
  const auto* m=ds_move_record(id);
  if(!m)return false;
  *number=m->effect;*hits=m->hits;*drain=m->drain;
  return true;
}
struct pd_bn_rules rules{4,own_effect};

// ---- the advice ----
constexpr float MIN_GAIN=0.1f,MIN_GAIN_HM=0.3f,TIE=0.01f,TIER_SHARE=0.08f,BASELINE=30.0f;
// The original games' effect of a move they had (the DS games kept their ids and what they do); "" past them.
const char* effect(int id){return id>0 && id<=PD_SAVE_LAST_MOVE?pd_save_move_effect_names[pd_save_move_effect[id]]:"";}
bool in(const char* s,std::initializer_list<const char*> list){
  return std::any_of(list.begin(),list.end(),[&](const char* x){return !std::strcmp(s,x);});
}
struct Tier {int group=-1;float points=0;};
enum {INFLICT,SETUP_ATK,SETUP_SPA,SETUP_OTHER,HEAL,SHIELD,DEBUFF,WEATHER,OTHER,GROUPS};

Tier status_tier(const char* e){
  if(in(e,{"SLEEP","PARALYZE","TOXIC"}))return {INFLICT,3};
  if(in(e,{"WILL_O_WISP","POISON","YAWN","LEECH_SEED"}))return {INFLICT,2};
  if(in(e,{"CONFUSE","ATTRACT","SWAGGER","FLATTER","TEETER_DANCE"}))return {INFLICT,1};
  if(in(e,{"ATTACK_UP_2","DRAGON_DANCE","BULK_UP","BELLY_DRUM","CURSE"}))return {SETUP_ATK,3};
  if(in(e,{"ATTACK_UP"}))return {SETUP_ATK,1.5f};
  if(in(e,{"CALM_MIND","SPECIAL_ATTACK_UP_2"}))return {SETUP_SPA,3};
  if(in(e,{"SPECIAL_ATTACK_UP"}))return {SETUP_SPA,1.5f};
  if(in(e,{"SPEED_UP_2","COSMIC_POWER","DEFENSE_UP_2","SPECIAL_DEFENSE_UP_2","EVASION_UP","MINIMIZE"}))return {SETUP_OTHER,2};
  if(in(e,{"DEFENSE_UP","DEFENSE_CURL","FOCUS_ENERGY","CHARGE","STOCKPILE"}))return {SETUP_OTHER,1};
  if(in(e,{"RESTORE_HP","SOFTBOILED","MOONLIGHT","MORNING_SUN","SYNTHESIS","WISH"}))return {HEAL,3};
  if(in(e,{"PAIN_SPLIT"}))return {HEAL,2};
  if(in(e,{"REST"}))return {HEAL,1.5f};
  if(in(e,{"INGRAIN","SWALLOW"}))return {HEAL,1};
  if(in(e,{"SUBSTITUTE","REFLECT","LIGHT_SCREEN"}))return {SHIELD,2};
  if(in(e,{"PROTECT"}))return {SHIELD,1.5f};
  if(in(e,{"ENDURE","SAFEGUARD","MIST"}))return {SHIELD,0.7f};
  if(in(e,{"ATTACK_DOWN_2","DEFENSE_DOWN_2","SPEED_DOWN_2","SPECIAL_DEFENSE_DOWN_2"}))return {DEBUFF,1.5f};
  if(in(e,{"ACCURACY_DOWN"}))return {DEBUFF,1};
  if(in(e,{"ATTACK_DOWN","DEFENSE_DOWN","SPEED_DOWN","EVASION_DOWN","TICKLE"}))return {DEBUFF,0.5f};
  if(in(e,{"RAIN_DANCE","SUNNY_DAY","SANDSTORM","HAIL"}))return {WEATHER,1};
  if(in(e,{"HEAL_BELL","BATON_PASS","TAUNT","ENCORE","DISABLE","SPIKES","HAZE","PERISH_SONG","DESTINY_BOND"}))return {OTHER,1};
  if(in(e,{"SPLASH","TELEPORT","WATER_SPORT","MUD_SPORT","CAMOUFLAGE","CONVERSION","CONVERSION_2","SKETCH","FOLLOW_ME",
           "HELPING_HAND","GRUDGE","SNATCH","IMPRISON","RECYCLE","ROLE_PLAY","NIGHTMARE"}))return {OTHER,0};
  return {OTHER,0.5f};
}
Tier side_effect(const char* e){
  if(in(e,{"PARALYZE_HIT","THUNDER","FREEZE_HIT","POISON_FANG"}))return {INFLICT,3};
  if(in(e,{"BURN_HIT","BLAZE_KICK","POISON_HIT","POISON_TAIL","TRI_ATTACK"}))return {INFLICT,2};
  if(in(e,{"CONFUSE_HIT"}))return {INFLICT,1};
  if(in(e,{"FLINCH_HIT","FLINCH_MINIMIZE_HIT"}))return {OTHER,1};
  if(in(e,{"ATTACK_DOWN_HIT","DEFENSE_DOWN_HIT","SPEED_DOWN_HIT","SPECIAL_ATTACK_DOWN_HIT","SPECIAL_DEFENSE_DOWN_HIT",
           "ACCURACY_DOWN_HIT"}))return {DEBUFF,1};
  if(in(e,{"ATTACK_UP_HIT","DEFENSE_UP_HIT","ALL_STATS_UP_HIT"}))return {SETUP_OTHER,1};
  return {};
}

struct Advisor {
  const DsMon& mon;
  int type1,type2;
  explicit Advisor(const DsMon& m):mon(m),type1(ds_species_type(m.species,0,running)),type2(ds_species_type(m.species,1,running)){}
  bool unsure(int id)const{const auto* m=ds_move_record(id);return !m || (!*effect(id) && m->power<=1);}
  // A hit's worth to it before the type chart; 0 = a status move.
  float worth(int id)const{
    const auto* m=ds_move_record(id);
    if(!m || !m->power)return 0;
    const char* e=effect(id);
    float p=float(m->power);
    bool own=true; // fixed-damage moves ignore both the type bonus and the stats
    if(in(e,{"MULTI_HIT"}))p*=3;
    else if(in(e,{"DOUBLE_HIT","TWINEEDLE"}))p*=2;
    else if(in(e,{"TRIPLE_KICK"}))p=50;
    else if(in(e,{"OHKO"}))p=90,own=false;
    else if(in(e,{"LEVEL_DAMAGE"}))p=float(std::clamp(mon.level,10,100)),own=false;
    else if(in(e,{"SONICBOOM","DRAGON_RAGE"}))p=35,own=false;
    else if(in(e,{"SUPER_FANG","PSYWAVE","ENDEAVOR","COUNTER","MIRROR_COAT","BIDE"}))p=40,own=false;
    else if(in(e,{"RETURN","FRUSTRATION"}))p=70;
    else if(in(e,{"FLAIL","LOW_KICK","MAGNITUDE","WEATHER_BALL","SPIT_UP","BEAT_UP","PRESENT"}))p=55;
    else if(in(e,{"HIDDEN_POWER"}))p=50;
    else if(in(e,{"ERUPTION"}))p*=0.7f;
    else if(in(e,{"RECHARGE","RAZOR_WIND","SKULL_BASH","SKY_ATTACK","SOLAR_BEAM","FOCUS_PUNCH"}))p*=0.6f;
    else if(in(e,{"SEMI_INVULNERABLE","RAMPAGE"}))p*=0.85f;
    else if(in(e,{"RECOIL","DOUBLE_EDGE","RECOIL_IF_MISS"}))p*=0.9f;
    else if(in(e,{"OVERHEAT","SUPERPOWER"}))p*=0.8f;
    else if(in(e,{"EXPLOSION"}))p*=0.25f;
    else if(in(e,{"FAKE_OUT","SNORE","DREAM_EATER"}))p*=0.4f;
    else if(in(e,{"FALSE_SWIPE","FUTURE_SIGHT"}))p*=0.75f;
    else if(in(e,{"ROLLOUT","FURY_CUTTER"}))p*=1.5f;
    const float accuracy=m->accuracy?float(m->accuracy)/100:1;
    if(!own)return p*accuracy;
    const int attack=mon.stats[1],special=mon.stats[4],best=std::max(attack,special);
    const float share=best>0?std::max(0.4f,float(m->category==PD_MOVE_PHYSICAL?attack:special)/float(best)):1;
    return p*accuracy*(m->type==type1 || m->type==type2?1.5f:1)*share*(m->priority>0?1.1f:1);
  }
  // The mean, over the defending types, of the best hit the moves have on each.
  float attacks(const std::vector<int>& moves)const{
    float sum=0;int n=0;
    for(int def=0;def<pd_type_count(nullptr);++def){
      if(def==9)continue; // the portable chart's gap
      ++n;
      float best=0;
      for(int id:moves)if(const float v=worth(id);v>0)
        best=std::max(best,v*float(pd_type_multiplier_pct(nullptr,ds_move_record(id)->type,def,PD_TYPE_NONE))/100);
      sum+=best;
    }
    return sum/float(n);
  }
  Tier tier(int id)const{
    const auto* m=ds_move_record(id);
    if(!m)return {};
    const char* e=effect(id);
    if(m->power){
      auto t=side_effect(e);
      if(t.group>=0)t.points*=float(std::min<int>(100,pd_save_move_effect_chance[id]))/100;
      return t;
    }
    auto t=status_tier(e);
    if(t.group==SETUP_ATK && float(mon.stats[1])<float(mon.stats[4])*0.8f)t.points=0.5f;
    if(t.group==SETUP_SPA && float(mon.stats[4])<float(mon.stats[1])*0.8f)t.points=0.5f;
    return t;
  }
  float score(const std::vector<int>& moves,float ref)const{
    std::vector<Tier> tiers;
    for(int id:moves)if(const auto t=tier(id);t.group>=0)tiers.push_back(t);
    std::stable_sort(tiers.begin(),tiers.end(),[](const Tier& a,const Tier& b){return a.points>b.points;});
    int seen[GROUPS]{};
    float sum=0;
    for(const auto& t:tiers)sum+=t.points*(seen[t.group]++?0.3f:1); // a second of a kind counts for little
    return attacks(moves)+sum*TIER_SHARE*ref;
  }
};
const int* machine_moves(){
  if(const auto* b=ds_boundless(running))return b->tmMoves.data();
  return ds_unova(running)?pd_ds_data::tmMovesBlack:running==DsGame::Johto?pd_ds_data::tmMovesHeartGold:pd_ds_data::tmMovesPlatinum;
}
int machine_count(){return ds_unova(running)?101:100;}
int tm_count(){return ds_unova(running)?95:92;}
bool hm(int id){
  const int* m=machine_moves();
  if(std::find(m+tm_count(),m+machine_count(),id)!=m+machine_count())return true;
  const auto* b=ds_boundless(running);
  return b && std::any_of(b->machines.begin(),b->machines.end(),[&](const auto& k){return k.hm && k.move==id;});
}
}

void ds_use_moves(DsGame game,std::vector<DsMoveRecord> r,std::vector<std::string> names){
  running=game;records=std::move(r);abilities=std::move(names);
  const bool on=!records.empty() && game!=DsGame::Unsupported && game!=DsGame::N3ds;
  if(!on){
    if(pd_own_types==&TYPES || pd_own_types==&FAIRY_TYPES)pd_own_types=nullptr;
    if(pd_bn_rules==&rules)pd_bn_rules=nullptr;
    return;
  }
  rules.generation=ds_unova(game)?5:4;
  pd_own_types=ds_boundless(game)?&FAIRY_TYPES:&TYPES;
  pd_bn_rules=&rules;
}
const DsMoveRecord* ds_move_record(int id){
  return id>0 && size_t(id)<records.size() && records[id].pp>0?&records[id]:nullptr;
}

int ds_advice(const DsMon& mon,int move,int* forget){
  *forget=0;
  std::vector<int> known;
  for(int id:mon.moves)if(id)known.push_back(id);
  if(records.empty() || !move || mon.egg || std::find(known.begin(),known.end(),move)!=known.end())return 0;
  if(known.size()<4)return 1;
  const Advisor a(mon);
  if(a.unsure(move))return 0;
  const float base=a.attacks(known),ref=base>0?base:BASELINE,now=a.score(known,ref);
  std::vector<std::pair<int,float>> options;
  for(int out:known){
    if(hm(out) || a.unsure(out))continue;
    auto after=known;
    std::replace(after.begin(),after.end(),out,move);
    options.push_back({out,a.score(after,ref)});
  }
  if(options.empty())return 3;
  float top=options[0].second;
  for(const auto& o:options)top=std::max(top,o.second);
  // Of the swaps that tie: an attack of the new move's type first, then the weaker (a status move last).
  const int type=ds_move_record(move)->type;
  const auto same=[&](int id){const auto* m=ds_move_record(id);return m && m->power && m->type==type;};
  const auto value=[&](int id){const float v=a.worth(id);return v>0?v:1e9f;};
  const std::pair<int,float>* best=nullptr;
  for(const auto& o:options){
    if((top-o.second)/ref>TIE)continue;
    if(!best || (same(o.first)!=same(best->first)?same(o.first):value(o.first)<value(best->first)))best=&o;
  }
  if((best->second-now)/ref<(hm(move)?MIN_GAIN_HM:MIN_GAIN))return 3;
  *forget=best->first;
  return 2;
}

std::vector<std::pair<std::string,int>> ds_bag_machines(const DsCompanion& s,const DsDexArt& art,const DsMon& mon){
  std::vector<std::pair<std::string,int>> out;
  if(size_t(mon.species)>=art.details.size() || !art.details[mon.species].hasMachines)return out;
  const auto& bits=art.details[mon.species].machineBits;
  for(int i=0;i<machine_count();++i){
    if(!(bits[i/8]&(1u<<(i%8))))continue;
    // MoveLearning.dsMachineItem: TM01-92, Black's TM93-95, the HMs.
    const int tms=tm_count(),item=i<92?328+i:i<tms?618+i-92:420+i-tms;
    if(std::none_of(s.bag.begin(),s.bag.end(),[&](const DsItem& it){return it.id==item && it.count>0;}))continue;
    char label[8];
    std::snprintf(label,sizeof label,i<tms?"TM%02d":"HM%02d",i<tms?i+1:i-tms+1);
    out.push_back({label,machine_moves()[i]});
  }
  if(const auto* b=ds_boundless(running))for(const auto& m:b->machines){
    if(!b->fits(m,mon.species) || std::none_of(s.bag.begin(),s.bag.end(),[&](const DsItem& it){return it.id==m.item;}))continue;
    char label[16];
    std::snprintf(label,sizeof label,m.hm?"HM%02d":"TM%02d",m.number);
    out.push_back({label,m.move});
  }
  return out;
}
