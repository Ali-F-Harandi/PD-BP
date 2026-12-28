// GPL-3.0. Guide HERE uses the same encounter sets as Android.
#include "guide_view.h"
#include "external.h"
#include "boundless.h"
#include <algorithm>
#include <cstdio>
#include <cstring>
#include <ctime>
#include <string_view>
extern "C" {
#include "pd_tables.h"
#include "pd_area_ds.h"
}

namespace ds_guide_data {
using Encounter=DsGuideEncounter;
struct Location {int key,offset,count;};
struct AreaItem {int place; bool hidden; int item,flag,qty; const char* where;};
struct HeaderPlace {int map,place;};
struct GuideTip {const char* section;const char* title;const char* hint;const char* answer;int item,flag;const char* areas;};
struct BossMon {int level,species,item;std::array<int,4> moves;};
struct BossTeam {
  const char *title,*where,*variant;
  int done,doneAfter,rematchFlag,offset,count,rematchOffset,rematchCount;
};
}
#include "guide_gen.h"

namespace {
using namespace ds_guide_data;
template<size_t N>
constexpr DsWildRates rates(const int32_t (&data)[N]){
  static_assert(N%3==0);
  return {data,int(N/3)};
}
template<size_t N>
DsGuideHere here(const Location (&locations)[N],const Encounter* entries,int key){
  const auto end=std::end(locations);
  const auto match=std::lower_bound(std::begin(locations),end,key,[](const Location& p,int n){return p.key<n;});
  return match!=end && match->key==key ? DsGuideHere{entries+match->offset,match->count}:DsGuideHere{};
}
constexpr const char* methods[]={"LAND","DARK GRASS","RUSTLING GRASS","SURF","RIPPLING WATER",
  "SUPER ROD","RIPPLING FISHING","OLD ROD","GOOD ROD","ROCK SMASH"};

template<size_t N>
std::vector<DsGuideSpot> spots(const Location (&locations)[N],const Encounter* entries,DsGame game,int species){
  std::vector<DsGuideSpot> result;
  for(const auto& loc:locations){
    const int map=loc.key/4;
    const unsigned variant=1u<<(loc.key%4);
    for(int i=0;i<loc.count;++i){
      const auto& e=entries[loc.offset+i];
      if(e.species!=species)continue;
      const auto* name=ds_place(map,game);
      const auto match=std::find_if(result.begin(),result.end(),[&](const DsGuideSpot& spot){
        const auto& other=spot.encounter;
        const bool samePlace=spot.map==map || (*name!='?' && std::strcmp(name,ds_place(spot.map,game))==0);
        return samePlace && other.method==e.method && other.low==e.low && other.high==e.high && other.chance==e.chance;
      });
      if(match==result.end())result.push_back({map,e,variant});
      else match->variants|=variant;
    }
  }
  return result;
}
}

DsWildRates ds_wild_rates(DsGame game,int month,bool soulSilver){
  using namespace ds_guide_data;
  const int season=(std::clamp(month,1,12)-1)%4;
  if(const auto* b=ds_boundless(game))return {b->wildRates[season].data(),int(b->wildRates[season].size()/3)};
  switch(game){
    case DsGame::Platinum:return rates(ptRates0);
    case DsGame::Diamond:return rates(diamondRates0);
    case DsGame::Pearl:return rates(pearlRates0);
    case DsGame::Johto:return soulSilver?rates(ssRates0):rates(hgRates0);
    case DsGame::Black:{
      constexpr DsWildRates seasons[]={rates(blackRates0),rates(blackRates1),rates(blackRates2),rates(blackRates3)};
      return seasons[season];
    }
    case DsGame::White:{
      constexpr DsWildRates seasons[]={rates(whiteRates0),rates(whiteRates1),rates(whiteRates2),rates(whiteRates3)};
      return seasons[season];
    }
    case DsGame::Black2:{
      constexpr DsWildRates seasons[]={rates(black2Rates0),rates(black2Rates1),rates(black2Rates2),rates(black2Rates3)};
      return seasons[season];
    }
    case DsGame::White2:{
      constexpr DsWildRates seasons[]={rates(white2Rates0),rates(white2Rates1),rates(white2Rates2),rates(white2Rates3)};
      return seasons[season];
    }
    default:return {};
  }
}

const std::vector<DsFlySpot>& ds_fly_spots(DsGame game){
  using namespace ds_guide_data;
  static const std::vector<DsFlySpot> platinum(std::begin(platinumFly),std::end(platinumFly));
  static const std::vector<DsFlySpot> diamond(std::begin(diamondFly),std::end(diamondFly)); // Pearl's too
  static const std::vector<DsFlySpot> johto(std::begin(heartgoldFly),std::end(heartgoldFly));
  static const std::vector<DsFlySpot> black(std::begin(blackFly),std::end(blackFly));
  static const std::vector<DsFlySpot> white(std::begin(whiteFly),std::end(whiteFly));
  static const std::vector<DsFlySpot> white2(std::begin(white2Fly),std::end(white2Fly));
  static const std::vector<DsFlySpot> empty;
  switch(game){
    case DsGame::Platinum:return platinum;
    case DsGame::Diamond:case DsGame::Pearl:return diamond;
    case DsGame::Johto:return johto;
    case DsGame::Black:return black;
    case DsGame::White:return white;
    case DsGame::White2:return white2;
    default:return empty;
  }
}

bool ds_fly_unlocked(const DsCompanion& s,const DsFlySpot& spot){
  if(spot.flag<0 || !ds_event_flag(s,spot.flag))return false;
  if(s.game!=DsGame::Johto || spot.region==2 || s.mapX<0 || s.mapY<2)return true;
  // Android's Pokégear region rule uses the cartridge Y, two cells above the rendered map Y.
  const int x=s.mapX,y=s.mapY-2;
  const int here=x<=21 || (x==25 && y==8)?0:x==28 && (y==6 || (y>=9 && y<=12))?2:1;
  return here==2 || spot.region==here;
}

std::vector<DsGuideSpot> ds_guide_spots(DsGame game,int species,bool soulSilver){
  if(const auto* x3=ds_external_for(game))return x3->spots(species);
  using namespace ds_guide_data;
  switch(game){
    case DsGame::Platinum:return spots(ptLocations,ptEncounters,game,species);
    case DsGame::Diamond:return spots(diamondLocations,diamondEncounters,game,species);
    case DsGame::Pearl:return spots(pearlLocations,pearlEncounters,game,species);
    case DsGame::Johto:return soulSilver?spots(ssLocations,ssEncounters,game,species):spots(hgLocations,hgEncounters,game,species);
    case DsGame::Black:return spots(blackLocations,blackEncounters,game,species);
    case DsGame::White:return spots(whiteLocations,whiteEncounters,game,species);
    case DsGame::Black2:return spots(black2Locations,black2Encounters,game,species);
    case DsGame::White2:return spots(white2Locations,white2Encounters,game,species);
    default:return {};
  }
}

// A 3DS game's methods are numbered from 64 up (linux/n3ds).
const char* ds_guide_method(int method){return method>=64&&ds_external?ds_external->method(method):methods[method];}
DsGuideHere ds_guide_here(DsGame game,int map,int hour,int month,bool soulSilver){
  if(const auto* x3=ds_external_for(game))return x3->here(map);
  using namespace ds_guide_data;
  if(map<0 || map>65535 || hour<0 || hour>23 || month<1 || month>12)return {};
  const int time=hour>=4 && hour<10?0:hour>=10 && hour<20?1:2;
  const int key=map*4+(ds_unova(game)?(month-1)%4:time);
  switch(game){
    case DsGame::Platinum:return here(ptLocations,ptEncounters,key);
    case DsGame::Diamond:return here(diamondLocations,diamondEncounters,key);
    case DsGame::Pearl:return here(pearlLocations,pearlEncounters,key);
    case DsGame::Johto:return soulSilver?here(ssLocations,ssEncounters,key):here(hgLocations,hgEncounters,key);
    case DsGame::Black:return here(blackLocations,blackEncounters,key);
    case DsGame::White:return here(whiteLocations,whiteEncounters,key);
    case DsGame::Black2:return here(black2Locations,black2Encounters,key);
    case DsGame::White2:return here(white2Locations,white2Encounters,key);
    default:return {};
  }
}
DsGuideHere ds_guide_here(const DsCompanion& s,bool soulSilver){
  const auto now=std::time(nullptr);
  std::tm local{};
  return localtime_r(&now,&local)?ds_guide_here(s.game,s.map,local.tm_hour,local.tm_mon+1,soulSilver):DsGuideHere{};
}

namespace {
template<size_t N,size_t M>
void append_items(std::vector<GuideRow>& rows,const DsCompanion& s,
                  const HeaderPlace (&places)[N],const AreaItem (&items)[M]){
  const auto map=std::lower_bound(std::begin(places),std::end(places),s.map,
    [](const HeaderPlace& p,int n){return p.map<n;});
  if(map==std::end(places) || map->map!=s.map)return;
  const auto first=std::lower_bound(std::begin(items),std::end(items),map->place,
    [](const AreaItem& i,int p){return i.place<p;});
  // Picked-up items follow the remaining items, as in the Android Guide.
  for(bool done:{false,true}){
    for(auto item=first;item!=std::end(items) && item->place==map->place;++item){
      if(ds_event_flag(s,item->flag)!=done)continue;
      std::string name=ds_item(item->item,s.game);
      if(item->qty>1)name+=" x"+std::to_string(item->qty);
      const auto where=*item->where?std::string("in ")+item->where:std::string("around ")+ds_place(s.map,s.game);
      if(item->hidden && !done)rows.push_back({"HIDDEN ITEM","ITEMS","Buried "+where+".",name,false});
      else rows.push_back({name,"ITEMS",{},(item->hidden?"Hidden ":"Lying ")+where+".",done});
    }
  }
}
template<size_t N>
std::vector<pd_area_ds_item> area_items(const AreaItem (&items)[N]){
  std::vector<pd_area_ds_item> out;
  for(const auto& i:items)if(i.flag)out.push_back({i.hidden,i.flag,i.item});
  return out;
}
std::string area_key(const char* place){
  std::string key;
  for(;*place;++place){
    if(uint8_t(place[0])==0xc3 && (uint8_t(place[1])==0xa9 || uint8_t(place[1])==0x89)){
      key+='E';++place;
    }else if((*place>='A' && *place<='Z') || (*place>='0' && *place<='9'))key+=*place;
    else if(*place>='a' && *place<='z')key+=char(*place-'a'+'A');
  }
  return key;
}

template<size_t N>
void append_tips(std::vector<GuideRow>& rows,const DsCompanion& s,const GuideTip (&entries)[N],
                 const std::string* area){
  for(const auto& tip:entries){
    if(area){
      const std::string_view tags=tip.areas;
      bool match=false;
      for(size_t start=0;start<tags.size();){
        const size_t end=tags.find('|',start);
        if(tags.substr(start,end-start)==*area){match=true;break;}
        if(end==std::string_view::npos)break;
        start=end+1;
      }
      if(!match || std::any_of(rows.begin(),rows.end(),[&](const GuideRow& row){return row.title==tip.title;}))continue;
    }
    const bool owned=tip.item && std::any_of(s.bag.begin(),s.bag.end(),
      [&](const DsItem& item){return item.id==tip.item && item.count>0;});
    rows.push_back({tip.title,area?"TO DO":tip.section,tip.hint,tip.answer,owned||ds_event_flag(s,tip.flag)});
  }
}

void authored_rows(std::vector<GuideRow>& rows,const DsCompanion& s,GuidePage page,bool ss,
                   const std::string* area=nullptr){
  using namespace ds_guide_data;
  if(page==GuidePage::WhereIs){
    switch(s.game){
      case DsGame::Platinum:append_tips(rows,s,ptWhere,area);break;
      case DsGame::Diamond:case DsGame::Pearl:append_tips(rows,s,dpWhere,area);break;
      case DsGame::Johto:ss?append_tips(rows,s,ssWhere,area):append_tips(rows,s,hgWhere,area);break;
      case DsGame::Black:case DsGame::White:append_tips(rows,s,blackWhere,area);break;
      case DsGame::Black2:case DsGame::White2:append_tips(rows,s,black2Where,area);break;
      default:break;
    }
  }else if(page==GuidePage::Tips){
    switch(s.game){
      case DsGame::Platinum:append_tips(rows,s,ptTips,area);break;
      case DsGame::Diamond:case DsGame::Pearl:append_tips(rows,s,dpTips,area);break;
      case DsGame::Johto:ss?append_tips(rows,s,ssTips,area):append_tips(rows,s,hgTips,area);break;
      case DsGame::Black:case DsGame::White:append_tips(rows,s,blackTips,area);break;
      case DsGame::Black2:case DsGame::White2:append_tips(rows,s,black2Tips,area);break;
      default:break;
    }
  }else if(page==GuidePage::Stuck){
    if(s.game==DsGame::Platinum)append_tips(rows,s,ptStuck,area);
    if(ds_diamond_pearl(s.game))append_tips(rows,s,dpStuck,area);
    if(s.game==DsGame::Johto)ss?append_tips(rows,s,ssStuck,area):append_tips(rows,s,hgStuck,area);
  }
}

bool boss_flag(const DsCompanion& s,int flag){
  if(flag>=GEN4_BADGE_FLAG && flag<GEN4_BADGE_FLAG+16)
    return s.badges&(1u<<(flag-GEN4_BADGE_FLAG));
  if(flag==GEN5_NATIONAL_DEX_FLAG){
    // Black/White's regional Dex has only species 494 and up.
    const size_t end=std::min(s.dexSeen.size(),size_t(494));
    return std::any_of(s.dexSeen.begin(),s.dexSeen.begin()+end,[](uint8_t seen){return seen!=0;});
  }
  return ds_event_flag(s,flag);
}

template<size_t N>
std::vector<GuideRow> boss_rows(const DsCompanion& s,const BossTeam (&teams)[N],const BossMon* mons){
  std::vector<GuideRow> rows;
  const char* first=nullptr;
  int best=0;
  for(const auto& member:s.party)if(!member.egg)best=std::max(best,int(member.level));
  for(const auto& boss:teams){
    if(boss_flag(s,boss.done) || boss_flag(s,boss.doneAfter))continue;
    if(!first)first=boss.title;
    const bool next=std::strcmp(first,boss.title)==0;
    const bool rematch=boss_flag(s,boss.rematchFlag);
    const int offset=rematch?boss.rematchOffset:boss.offset;
    const int count=rematch?boss.rematchCount:boss.count;
    int ace=0;
    for(int i=0;i<count;++i)ace=std::max(ace,mons[offset+i].level);
    char note[120];
    pd_ui_guide_boss_note(note,sizeof note,boss.where,count,ace,best);
    std::string title=(next?"NEXT: ":"")+std::string(boss.title);
    if(*boss.variant)title+=" ("+std::string(boss.variant)+")";
    rows.push_back({title,note,{},{},false,true});
    for(int i=0;i<count;++i){
      const auto& mon=mons[offset+i];
      const int primary=ds_species_type(mon.species,0,s.game),secondary=ds_species_type(mon.species,1,s.game);
      std::string hint=pd_type_name(nullptr,primary);
      if(primary!=secondary)hint+=" / "+std::string(pd_type_name(nullptr,secondary));
      std::string answer=ds_species(mon.species,s.game);
      answer+=":";
      bool firstMove=true;
      for(int move:mon.moves)if(move){
        answer+=firstMove?" ":", ";
        answer+=ds_move(move,s.game);
        firstMove=false;
      }
      if(mon.item)answer+=". HOLDS "+std::string(ds_item(mon.item,s.game));
      rows.push_back({"Pokémon "+std::to_string(i+1),"Lv"+std::to_string(mon.level),hint,answer});
    }
  }
  return rows;
}

// LEVEL CAP's level (LevelCap.next in the app, keep in sync): the strongest Pokémon of the first boss NEXT BOSS has ahead,
// its variants' teams counted (a rival's team per starter); in the League, which is one run with no way out between
// the rooms, the strongest of every member still ahead there, the champion's in the end. 0 when nothing is left.
template<size_t N>
int boss_cap(const DsCompanion& s,const BossTeam (&teams)[N],const BossMon* mons){
  auto done=[&](const BossTeam& b){return boss_flag(s,b.done) || boss_flag(s,b.doneAfter);};
  size_t first=0;
  while(first<N && done(teams[first]))++first;
  if(first==N)return 0;
  const bool league=std::strcmp(teams[first].where,"POKéMON LEAGUE")==0;
  int top=0;
  for(size_t i=first;i<N;++i){
    const BossTeam& b=teams[i];
    if(league?std::strcmp(b.where,teams[first].where)!=0:std::strcmp(b.title,teams[first].title)!=0)break;
    if(done(b))continue;
    const bool rematch=boss_flag(s,b.rematchFlag);
    const int offset=rematch?b.rematchOffset:b.offset,count=rematch?b.rematchCount:b.count;
    for(int k=0;k<count;++k)top=std::max(top,mons[offset+k].level);
  }
  return top>=1 && top<100?top:0;
}
}

int ds_level_cap(const DsCompanion& s){
  if(const auto* x3=ds_external_for(s.game))return s.valid?x3->level_cap(s):0;
  using namespace ds_guide_data;
  if(!s.valid || s.eventFlags.empty())return 0;
  switch(s.game){
    case DsGame::Platinum:return boss_cap(s,ptBossTeams,ptBossMons);
    case DsGame::Johto:return boss_cap(s,hgBossTeams,hgBossMons);
    case DsGame::Black:return boss_cap(s,blackBossTeams,blackBossMons);
    case DsGame::White:return boss_cap(s,whiteBossTeams,whiteBossMons);
    case DsGame::Black2:return boss_cap(s,black2BossTeams,black2BossMons);
    case DsGame::White2:return boss_cap(s,white2BossTeams,white2BossMons);
    default:return 0;
  }
}

std::vector<GuideRow> ds_guide_rows(const DsCompanion& s,GuidePage page,bool soulSilver){
  using namespace ds_guide_data;
  if(page==GuidePage::NextBoss){
    if(const auto* x3=ds_external_for(s.game))return x3->bosses(s);
    if(s.eventFlags.empty())return {};
    switch(s.game){
      case DsGame::Platinum:return boss_rows(s,ptBossTeams,ptBossMons);
      case DsGame::Diamond:case DsGame::Pearl:return boss_rows(s,dpBossTeams,dpBossMons);
      case DsGame::Johto:return boss_rows(s,hgBossTeams,hgBossMons);
      case DsGame::Black:return boss_rows(s,blackBossTeams,blackBossMons);
      case DsGame::White:return boss_rows(s,whiteBossTeams,whiteBossMons);
      case DsGame::Black2:return boss_rows(s,black2BossTeams,black2BossMons);
      case DsGame::White2:return boss_rows(s,white2BossTeams,white2BossMons);
      default:return {};
    }
  }
  std::vector<GuideRow> rows;
  if(page!=GuidePage::Here){
    authored_rows(rows,s,page,soulSilver);
    return rows;
  }
  const auto place=area_key(ds_place_english(s.map,s.game));
  authored_rows(rows,s,GuidePage::WhereIs,soulSilver,&place);
  authored_rows(rows,s,GuidePage::Stuck,soulSilver,&place);
  if(!rows.empty())rows.insert(rows.begin(),{"TO DO",{},{},{},false,true});
  const auto encounters=ds_guide_here(s,soulSilver);
  int previousMethod=-1;
  for(int i=0;i<encounters.count;++i){
    const auto& mon=encounters.entries[i];
    if(mon.method!=previousMethod){
      rows.push_back({ds_guide_method(mon.method),{},{},{},false,true});
      previousMethod=mon.method;
    }
    const bool seen=s.dexValid && mon.species<s.dexSeen.size() && s.dexSeen[mon.species];
    const bool caught=mon.species<s.dexCaught.size() && s.dexCaught[mon.species];
    const auto* name=ds_species(mon.species,s.game);
    char levels[32];
    if(mon.low==mon.high)std::snprintf(levels,sizeof levels,"Lv%d  %d%%",mon.low,mon.chance);
    else std::snprintf(levels,sizeof levels,"Lv%d-%d  %d%%",mon.low,mon.high,mon.chance);
    rows.push_back({seen?name:"???",levels,{},seen?"":name,caught,false,true});
  }
  const size_t itemsBegin=rows.size();
  switch(s.game){
    case DsGame::Platinum:append_items(rows,s,ptPlaces,ptItems);break;
    case DsGame::Diamond:case DsGame::Pearl:append_items(rows,s,dpPlaces,dpItems);break;
    case DsGame::Johto:append_items(rows,s,hgPlaces,hgItems);break;
    case DsGame::Black:append_items(rows,s,blackPlaces,blackItems);break;
    case DsGame::White:append_items(rows,s,blackPlaces,whiteItems);break;
    case DsGame::Black2:append_items(rows,s,black2Places,black2Items);break;
    case DsGame::White2:append_items(rows,s,black2Places,white2Items);break;
    default:break;
  }
  if(rows.size()>itemsBegin)rows.insert(rows.begin()+itemsBegin,{"ITEMS",{},{},{},false,true});
  return rows;
}

std::vector<pd_area_ds_item> ds_guide_area_items(DsGame game){
  switch(game){
    case DsGame::Platinum:return area_items(ptItems);
    case DsGame::Diamond:case DsGame::Pearl:return area_items(dpItems);
    case DsGame::Johto:return area_items(hgItems);
    case DsGame::Black:return area_items(blackItems);
    case DsGame::White:return area_items(whiteItems);
    case DsGame::Black2:return area_items(black2Items);
    case DsGame::White2:return area_items(white2Items);
    default:return {};
  }
}
int ds_guide_page_count(DsGame game){
  if(const auto* x3=ds_external_for(game))return x3->has_bosses()?2:1; // HERE and NEXT BOSS: no hand-written pages
  return ds_sinnoh(game) || game==DsGame::Johto?int(GuidePage::Count):int(GuidePage::Stuck);
}

void ds_guide_view(pd_ui* ui,pd_canvas* c,const DsCompanion& s,const std::vector<GuideRow>& entries,bool soulSilver){
  constexpr const char* labels[]={"HERE","NEXT BOSS","TIPS","WHERE IS","STUCK?"};
  const auto page=static_cast<GuidePage>(ui->guidePage);
  std::vector<pd_guide_row> view;
  view.reserve(entries.size()+1);
  std::string title;
  if(page==GuidePage::Here){
    const auto* place=ds_place(s.map,s.game);
    title=*place=='?'?"THIS MAP":place;
    // Capitals, the European carts' accented letters with them.
    for(size_t i=0;i<title.size();++i){
      char& ch=title[i];const uint8_t c=ch;
      if((ch>='a' && ch<='z') || (i && uint8_t(title[i-1])==0xc3 && c>=0xa0 && c<=0xbe && c!=0xb7))ch-='a'-'A';
    }
    view.push_back({title.c_str(),
      entries.empty()?"Nothing listed for this area.":"Its buildings included. A ball = done.",
      nullptr,nullptr,false,true});
  }else if(entries.empty()){
    const bool bosses=page==GuidePage::NextBoss;
    const bool beaten=bosses && (!s.eventFlags.empty() || (s.valid && ds_external_for(s.game)));
    const char* note=beaten?"Every gym leader and the League are beaten.":
      bosses?"Waiting for save progress.":"Nothing listed yet.";
    view.push_back({beaten?"ALL BEATEN":labels[int(page)],note,nullptr,nullptr,false,true});
  }
  const bool group=page==GuidePage::WhereIs || page==GuidePage::Tips || page==GuidePage::Stuck;
  const std::string* section=nullptr;
  for(const auto& entry:entries){
    if(group && (!section || *section!=entry.detail)){
      section=&entry.detail;
      view.push_back({section->c_str(),"",nullptr,nullptr,false,true});
    }
    const char* detail=group || (page==GuidePage::Here && (entry.detail=="TO DO" || entry.detail=="ITEMS"))?
      "":entry.detail.c_str();
    view.push_back({entry.title.c_str(),detail,entry.hint.c_str(),entry.answer.c_str(),entry.done,entry.heading,entry.wild});
  }
  // The DS companion has its own settings file. HeartGold and SoulSilver use different notice bits.
  const int noticeIndex=s.game==DsGame::Johto?1+int(soulSilver):
    s.game==DsGame::Platinum?0:int(s.game);
  const int noticeBit=1<<noticeIndex;
  const pd_guide_source source{labels,ds_guide_page_count(s.game),view.data(),int(view.size()),noticeBit,false};
  pd_ui_guide_view(ui,c,&source);
}
