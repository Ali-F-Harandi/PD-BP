// Boundless Black 2 in the C companion: its builds told apart, its cart's tables, its DEX, machines and Town Map, then the
// party, the place and the battle in captured RAM (BoundlessBlack2Test.kt's facts). The carts and the captures aren't in the repo: what's missing is left out,
// and with none of them only the checks that need no cart run.
//   ds-boundless-test <fixtures folder> <ROM folder> [folder for pictures]
#include "boundless.h"
#include "battle_strip.h"
#include "browser.h"
#include "companion_ui.h"
#include "data_gen.h"
#include "guide_view.h"
#include "map_view.h"
#include "pk_nds_field.h"
extern "C" {
#include "pd_battle_numbers.h"
#include "pd_tables.h"
}
#include <algorithm>
#include <cassert>
#include <cstdio>
#include <cstring>
#include <fstream>
#include <iterator>
#include <string>
namespace {
std::vector<uint8_t> ram;
std::string pictures;
uint32_t read32(uint32_t a){uint32_t v=0;if(a>=0x02000000 && a<=0x023ffffc)std::memcpy(&v,ram.data()+a-0x02000000,4);return v;}
std::vector<uint8_t> load(const std::string& path){
  std::ifstream f(path,std::ios::binary|std::ios::ate);
  if(!f)return {};
  std::vector<uint8_t> bytes(size_t(f.tellg()));
  f.seekg(0);f.read(reinterpret_cast<char*>(bytes.data()),std::streamsize(bytes.size()));
  return bytes;
}
void picture(const std::string& name,const std::vector<uint32_t>& px,int w,int h){
  if(pictures.empty())return;
  std::ofstream f(pictures+"/"+name+".ppm",std::ios::binary);
  f<<"P6\n"<<w<<" "<<h<<"\n255\n";
  for(const auto p:px){const char rgb[3]={char(p>>16),char(p>>8),char(p)};f.write(rgb,3);}
}

// A decrypted record (flags 1 and 2) of one species in a form: what a game's reader makes of it, 0 = not one it takes.
int reads(int species,int form,DsGame game){
  std::vector<uint8_t> raw(pd_ds_data::unova_monSize,0);
  raw[4]=3;
  raw[8]=uint8_t(species);raw[9]=uint8_t(species>>8);
  raw[8+32+24]=uint8_t(form<<3); // block B +0x18, the blocks in their plain order (personality 0)
  const uint16_t sum=uint16_t(species+(form<<3));
  raw[6]=uint8_t(sum);raw[7]=uint8_t(sum>>8);
  auto* party=raw.data()+pd_ds_data::boxSize;
  party[4]=5;party[6]=party[8]=20;
  DsMon mon;
  return ds_decode_mon(raw.data(),raw.size(),mon,game) && mon.level==5?mon.species:0;
}
bool takes(int species,DsGame game){return reads(species,0,game)==species;}
void check_without_a_cart(){
  assert(takes(1,DsGame::Boundless) && takes(649,DsGame::Boundless) && takes(710,DsGame::Boundless) && takes(1085,DsGame::Boundless));
  assert(!takes(650,DsGame::Boundless) && !takes(709,DsGame::Boundless) && !takes(1086,DsGame::Boundless));
  assert(takes(649,DsGame::Black2) && !takes(710,DsGame::Black2));
  // A form is its species before the cart is read, and in every other game.
  assert(reads(38,1,DsGame::Boundless)==38 && reads(479,2,DsGame::Black2)==479 && ds_base_species(692,DsGame::Black2)==692);
  // Its header alone isn't enough: the ARM9 has to be a build's, byte for byte.
  std::vector<uint8_t> rom(0x4000,0);
  std::memcpy(rom.data(),"POKEMON B2",10);std::memcpy(rom.data()+12,"IMWE",4);
  const auto& row=PK_NDS_BOUNDLESS_BUILDS[0];
  for(int i=0;i<4;++i){rom[0x20+i]=uint8_t(row.arm9Offset>>(8*i));rom[0x2c+i]=uint8_t(row.arm9Size>>(8*i));}
  assert(pk_nds_boundless_black2(rom.data(),uint32_t(rom.size())));
  const char* unknown="0000000000000000000000000000000000000000";
  assert(ds_companion_cart(unknown,rom)==DsGame::Unsupported && !ds_boundless(DsGame::Boundless));
  assert(ds_companion_cart(pd_ds_data::black2Sha1,rom)==DsGame::Black2);
  puts("PASS the species each game takes, a header with no build behind it");
}

// Its forms (BoundlessBlack2Test.kt's `every form's own record and picture`): the same ids, types and names on every build.
void check_forms(const DsBoundless& b,const std::vector<std::vector<uint32_t>>& icons,const DsDexArt& dex){
  constexpr auto G=DsGame::Boundless;
  static std::vector<DsBoundlessForm> first;
  int added=0;
  for(const auto& f:b.forms){
    assert(!ds_boundless_species(f.id) && ds_boundless_species(f.species) && ds_boundless_form(b,f.species,f.form)==f.id);
    assert(ds_base_species(f.id,G)==f.species && !std::strcmp(ds_species(f.id,G),ds_species(f.species,G)));
    assert(ds_species_type(f.id,0,G)>=0 && ds_species_type(f.id,1,G)>=0 && icons[f.id].size()==1024);
    assert(dex.details[f.id].growth>=0 && !ds_level_moves(dex,G,f.id).empty());
    added+=f.id>=1222;
  }
  assert(added==DS_BOUNDLESS_LAST_FORM-1222+1);
  if(first.empty())first=b.forms;
  assert(first.size()==b.forms.size() && std::equal(first.begin(),first.end(),b.forms.begin(),[](const auto& x,const auto& y){
    return x.id==y.id && x.species==y.species && x.form==y.form && x.icon==y.icon && x.bank==y.bank;}));
  const auto types=[](int id,int a,int c){return ds_species_type(id,0,G)==a && ds_species_type(id,1,G)==c;};
  // Ninetales: Fire, its other form Ice / Fairy. Then Rotom's five and Deoxys's three, in retail's own records.
  assert(reads(38,0,G)==38 && types(38,10,10) && reads(38,1,G)==1256 && types(1256,15,DS_TYPE_FAIRY) && icons[1256]!=icons[38]);
  const int second[5]={10,11,15,2,12};
  for(int form=1;form<=5;++form)assert(reads(479,form,G)==691+form && types(691+form,13,second[form-1]) && icons[691+form]!=icons[479]);
  for(int form=1;form<=3;++form)assert(reads(386,form,G)==684+form);
  assert(reads(38,9,G)==38 && reads(201,5,G)==201); // no such form, and one that only looks different
  assert(ds_base_species(38,G)==38 && ds_base_species(0,G)==0 && ds_base_species(709,G)==709);
}

constexpr auto BB2=DsGame::Boundless;
// The National Dex by number, Black 2's Unova Dex, and an added species' own lines, picture and evolutions.
void check_dex(const DsDexArt& dex){
  const auto& order=*ds_national_order(BB2);
  assert(order.size()==1026 && order[498]==498 && order[656]==710 && order[742]==721 && order[1025]==1085);
  std::vector<bool> once(DS_BOUNDLESS_LAST+1);
  for(int n=1;n<=1025;++n){assert(ds_boundless_species(order[n]) && !once[order[n]]);once[order[n]]=true;}
  assert(!ds_national_order(DsGame::Black2));
  assert(dex.regional.size()==301 && std::all_of(dex.regional.begin(),dex.regional.end(),[](int id){return id>=1 && id<=649;}));
  for(int id=1;id<=DS_BOUNDLESS_LAST;++id)if(ds_boundless_species(id)){
    const auto& d=dex.details[id];
    if(d.category.empty() || d.description.empty() || !d.heightDm){printf("no lines: %d %s\n",id,ds_species(id,BB2));assert(false);}
  }
  for(int id:{498,649,710,721,1085}){
    const auto page=ds_dex_page(dex,BB2,id);
    const auto drawn=std::count_if(page.sprite.begin(),page.sprite.end(),[](uint32_t p){return p>>24;});
    if(page.side!=96 || drawn<=300 || page.moves.empty()){
      printf("a poor page: %d %s, side %d, %d pixels, %zu moves\n",id,ds_species(id,BB2),page.side,int(drawn),page.moves.size());
      assert(false);
    }
  }
  const auto evolves=[&](int from,int to){
    const auto links=ds_dex_evolutions(dex,from);
    return std::any_of(links.begin(),links.end(),[&](const auto& e){return e.from==from && e.to==to;});
  };
  assert(evolves(710,711) && evolves(133,923) && evolves(133,196) && evolves(498,499) && evolves(42,169));
  for(const auto& e:dex.evolutions)assert(ds_boundless_species(e.from) && ds_boundless_species(e.to));
}
// Black 2's places, then the ones it added, east of them.
void check_map(const DsMapArt& art){
  assert(art.width==512 && art.height==168 && art.background.size()==512u*168);
  assert(std::all_of(art.background.begin(),art.background.end(),[](uint32_t p){return p>>24==0xff;}));
  const auto points=ds_map_points(BB2);
  assert(points.count==137 && points.zoneCount>1200);
  for(size_t i=0;i<84;++i){ // the same places at the same points
    const auto* p=points.row(i);
    const auto* retail=pd_ds_data::sequelMapPoints[i];
    assert(p[0]==retail[0] && p[2]==retail[2] && p[3]==retail[3] && p[4]==retail[4] && p[5]==retail[5]);
  }
  const auto retail=ds_map_points(DsGame::Black2);
  for(int zone=0;zone<615;++zone)
    if(zone<355 || zone>364)assert(points.zones[zone]==retail.zones[zone]);
    else assert(points.zones[zone]==84 || points.zones[zone]==85);
  const auto place=[&](int zone){return ds_place(points.of_zone(zone)[0],BB2);};
  assert(!std::strcmp(place(427),"Aspertia City") && !std::strcmp(place(1100),"Ecruteak City") && points.of_zone(1100)[2]>256);
  assert(points.of_zone(1028)[5]==15803 && ds_boundless(BB2)->markFlags.size()==42 && !points.of_zone(-1) && !points.of_zone(9999));
  int towns=0;
  for(size_t i=0;i<points.count;++i)towns+=points.row(i)[4]!=4 && ds_map_mark_bit(BB2,points.row(i))>=0;
  assert(towns==40); // FLY's
}
void check_machines(const std::string& build,const DsDexArt& dex){
  struct Want {const char* build;size_t count;const char* last;int lastItem;};
  static const Want wants[]={{"v1.0.9",25,"HM07",1178},{"Definitive Edition v1.0.9",31,"TM125",1053},
    {"v1.1.0",100,"HM07",1178},{"Definitive Edition v1.1.0",105,"TM199",1127}};
  const auto& b=*ds_boundless(BB2);
  assert(b.tmMoves.size()==101 && std::equal(b.tmMoves.begin(),b.tmMoves.end(),pd_ds_data::tmMovesBlack));
  const auto* want=std::find_if(std::begin(wants),std::end(wants),[&](const Want& w){return build==w.build;});
  const auto teaches=[&](int species,bool hm,int number,int move){
    const auto page=ds_dex_page(dex,BB2,species);
    assert(std::is_sorted(page.machines.begin(),page.machines.end(),[](const auto& a,const auto& c){return a.hm!=c.hm?c.hm:a.number<c.number;}));
    return std::any_of(page.machines.begin(),page.machines.end(),[&](const auto& m){return m.hm==hm && m.number==number && m.move==move;});
  };
  if(want==std::end(wants)){ // read, but the bag was never tried on it
    assert(b.machines.empty() && !teaches(498,false,101,231));
    return;
  }
  const auto label=[](const DsBoundlessMachine& m){return (m.hm?"HM":"TM")+std::string(m.number<10?"0":"")+std::to_string(m.number);};
  assert(b.machines.size()==want->count && label(b.machines.back())==want->last && b.machines.back().item==want->lastItem);
  assert(label(b.machines[0])=="TM96" && b.machines[0].item==1024 && b.machines[0].move==581 && b.machines[0].bit==101);
  assert(b.machine(1029)->move==231 && label(*b.machine(1029))=="TM101" && !b.machine(1000));
  assert(b.fits(*b.machine(1029),498) && b.fits(*b.machine(1026),710) && !b.fits(*b.machine(1026),498));
  assert(teaches(498,false,101,231) && teaches(710,false,98,352) && !teaches(498,false,98,352));
}

struct Cart {std::vector<std::vector<uint32_t>> icons;DsDexArt dex;DsMapArt map;DsBattleStyle style{};const PkNdsFieldGame* field=nullptr;};
bool open_cart(const std::string& roms,const char* version,const char* build,Cart& out){
  const auto rom=load(roms+"/Pokemon Boundless Black 2 "+version+".nds");
  if(rom.empty()){printf("left out: no %s cart\n",version);return false;}
  assert(ds_companion_cart("",rom)==DsGame::Boundless);
  const auto* b=ds_boundless(DsGame::Boundless);
  assert(b && !std::strcmp(b->build->version,build) && !ds_boundless(DsGame::Black2));
  constexpr auto G=DsGame::Boundless;
  // The cart's own lines, not Black 2's tables: an added species, its icon, its page, and everything a retail one has.
  for(int id=1;id<=DS_BOUNDLESS_LAST;++id)
    if(ds_boundless_species(id))assert(*ds_species(id,G)!='?' && ds_species_type(id,0,G)>=0 && ds_species_type(id,1,G)>=0);
  assert(!std::strcmp(ds_species(498,G),"Tepig") && !std::strcmp(ds_species(710,G),"Froakie"));
  assert(!std::strcmp(ds_place(427,G),"Aspertia City") && !std::strcmp(ds_place(1028,G),"New Bark Town"));
  assert(*ds_item(1,G)!='?' && ds_move_type(33,G)==0 && !std::strcmp(ds_move(919,G),"Malignant Chain"));
  assert(!std::strcmp(ds_species(-1,G),"?") && !std::strcmp(ds_species(5000,G),"?") && !std::strcmp(ds_place(9999,G),"?"));
  assert(ds_species_type(35,0,G)==DS_TYPE_FAIRY && ds_species_type(721,0,G)==6 && ds_species_type(721,1,G)==DS_TYPE_FAIRY);
  out.icons=ds_party_icons(rom,G);
  assert(out.icons.size()==DS_BOUNDLESS_LAST_FORM+1);
  for(int id=1;id<=DS_BOUNDLESS_LAST;++id){
    if(!ds_boundless_species(id)){assert(id==650 || ds_base_species(id,G)!=id || out.icons[id].empty());continue;}
    assert(out.icons[id].size()==1024);
    assert(std::count_if(out.icons[id].begin(),out.icons[id].end(),[](uint32_t p){return p>>24;})>40);
  }
  out.dex=ds_dex_art(rom,G);
  assert(out.dex.details.size()==DS_BOUNDLESS_LAST_FORM+1 && out.dex.details[710].growth>=0 && !ds_level_moves(out.dex,G,710).empty());
  check_forms(*b,out.icons,out.dex);
  check_dex(out.dex);
  out.map=ds_map_art(rom,G);
  check_map(out.map);
  check_machines(build,out.dex);
  // Gen 6's chart with the cart's 18th type, through what the battle page and the advice ask.
  ds_use_moves(G,ds_companion_moves(rom,G),ds_companion_abilities(rom,G));
  const auto pct=[](int atk,int def){return pd_type_multiplier_pct(nullptr,atk,def,PD_TYPE_NONE);};
  assert(pd_type_count(nullptr)==19 && !std::strcmp(pd_type_name(nullptr,DS_TYPE_FAIRY),"Fairy"));
  assert(pct(DS_TYPE_FAIRY,16)==200 && pct(16,DS_TYPE_FAIRY)==0 && pct(3,DS_TYPE_FAIRY)==200);
  assert(pct(0,7)==0 && pct(7,8)==100 && pct(11,10)==200 && pct(10,10)==50 && pct(12,10)==50 && pct(0,10)==100);
  for(const auto& season:b->wildRates)assert(season.size()>300 && season.size()%3==0);
  out.field=pk_nds_field_game_rom(rom.data(),uint32_t(rom.size()));
  assert(out.field && out.field==pk_nds_field_game("IREO",0));
  assert(ds_battle_use_cart(rom,out.field,"IMWE"));
  ds_battle_set_base_pp(ds_move_base_pp(rom,G));
  printf("PASS %s: names, types, chart, icons and pages from the cart\n",build);
  return true;
}

void draw(DsCompanionUi& ui,const DsCompanion& s,const Cart& cart,pd_tab tab,const std::string& name){
  std::vector<uint32_t> px(341*256);
  pd_canvas c;pd_canvas_init(&c,341,256,px.data());
  ui.frame.tab=tab;
  static DsMapArt map; // the companion keeps a pointer to what it drew, for a tap
  map=cart.map;
  ds_map_update(map,s);
  ui.draw(&c,s,true,map,cart.icons);
  picture(name,px,341,256);
}
// WILD ENCOUNTERS turns the rates the game loaded for its zone to nothing and puts the cart's back: they have to be the same.
void check_wild_rates(const char* name,const Cart& cart,int zone){
  const auto* f=cart.field;
  const uint32_t system=read32(f->fieldSystemPtr),data=read32(system+f->offGameData),table=read32(data+f->offEventData)+f->offEncounterRates;
  const uint32_t now[2]={read32(table),read32(table+4)&0xffffff};
  bool wild=false,same=false;
  for(int month=1;month<=4;++month){
    const auto rates=ds_wild_rates(DsGame::Boundless,month,false);
    for(int i=0;i<rates.count;++i)
      if(rates.triples[i*3]==zone){wild=true;same|=uint32_t(rates.triples[i*3+1])==now[0] && uint32_t(rates.triples[i*3+2])==now[1];}
  }
  printf("%s: zone %d, wild %d, rates %08x %06x\n",name,zone,wild,now[0],now[1]);
  assert(wild?same:!now[0]);
}
// The live Pokedex and Town Map: Tepig caught, the place on the map, Aspertia City arrived at.
bool visited(const DsCompanion& s,int zone){return s.arrivals>>ds_map_mark_bit(BB2,ds_map_points(BB2).of_zone(zone))&1;}
void check_live(const DsCompanion& s){
  assert(s.dexValid && s.dexSeen.size()==DS_BOUNDLESS_LAST+1 && s.dexCaught[498] && s.caughtCount==1 && !s.dexCaught[497]);
  assert(ds_dex_rows(s,0,nullptr).size()==1025 && ds_dex_rows(s,1,nullptr).size()==1 && ds_dex_rows(s,1,nullptr)[0].number==498);
  const auto at=ds_map_position(s);
  const int* p=ds_map_points(BB2).of_zone(s.map);
  assert(p && at.x==p[2] && at.y==p[3] && s.mapX==at.x/8 && s.mapY==at.y/8 && visited(s,427) && !visited(s,1100));
}
// The added region: the place past Black 2's zones, its arrival flag in the hack's own bank, its half of the map.
void check_johto(const std::string& fixtures,const Cart& cart){
  ram=load(fixtures+"/boundless_black2_johto/mainram.bin");
  if(ram.size()!=4*1024*1024){puts("left out: no boundless_black2_johto capture");return;}
  auto s=ds_read_companion(ram.data(),ram.size(),BB2);
  assert(s.valid && s.map==1028 && !std::strcmp(ds_place(s.map,BB2),"New Bark Town") && s.mapX>=32);
  std::vector<int> open;
  const auto points=ds_map_points(BB2);
  for(size_t i=0;i<points.count;++i){
    const int bit=ds_map_mark_bit(BB2,points.row(i));
    if(bit>=0 && (s.arrivals>>bit&1))open.push_back(points.row(i)[0]);
  }
  std::sort(open.begin(),open.end());
  assert((open==std::vector<int>{397,427,1028}));
  // The MAP tab shows the half the player is in; REGION goes to the other one and back, ME back to the player.
  DsCompanionUi ui;
  ui.init("");
  ui.set_game(BB2,false);
  draw(ui,s,cart,PD_TAB_HOME,"johto-home");
  ui.mapX=s.mapX;ui.mapY=s.mapY;
  draw(ui,s,cart,PD_TAB_MAP,"johto-map");
  const auto tap=[&](int id){
    const auto hits=ui.targets();
    const auto h=std::find_if(hits.begin(),hits.end(),[&](const auto& t){return t.id==id;});
    assert(h!=hits.end());
    // The map low on its left, clear of the buttons over it.
    const int x=h->x+(id==DS_HIT_MAP?h->w/4:h->w/2),y=h->y+(id==DS_HIT_MAP?h->h*3/4:h->h/2);
    ui.touch(x,y,true);ui.touch(x,y,false);
  };
  tap(DS_HIT_MAP_REGION);
  draw(ui,s,cart,PD_TAB_MAP,"johto-map-unova");
  assert(ui.mapX==s.mapX-32);
  // A tap on the map is a place of the half that's shown.
  tap(DS_HIT_MAP);
  assert(ui.mapX>=0 && ui.mapX<32);
  tap(DS_HIT_MAP_REGION);
  draw(ui,s,cart,PD_TAB_MAP,"johto-map-back");
  tap(DS_HIT_MAP);
  assert(ui.mapX>=32 && ui.mapX<64);
  tap(DS_HIT_MAP_ME);
  assert(ui.mapX==s.mapX && ui.mapY==s.mapY);
  // Wide enough for both: the whole map, no button.
  std::vector<uint32_t> px(640*360);
  pd_canvas c;pd_canvas_init(&c,640,360,px.data());
  ui.draw(&c,s,true,cart.map,cart.icons);
  picture("johto-map-wide",px,640,360);
  for(const auto& h:ui.targets())assert(h.id!=DS_HIT_MAP_REGION);
  const auto places=ds_map_places(s);
  assert(places.size()>100 && std::any_of(places.begin(),places.end(),[](const auto& p){return !std::strcmp(p.name,"Ecruteak City") && p.position.x>=32;}));
  puts("PASS the added region");
}
// A wild battle with an added species on v1.0: its sighting is in the hack's own block, under its National number.
void check_added_sighting(const std::string& fixtures,const Cart& cart){
  ram=load(fixtures+"/boundless_black2_wild/mainram.bin");
  if(ram.size()!=4*1024*1024){puts("left out: no boundless_black2_wild capture");return;}
  auto s=ds_read_companion(ram.data(),ram.size(),BB2);
  assert(s.valid && s.dexSeen[870] && !s.dexCaught[870]);
  const auto rows=ds_dex_rows(s,2,nullptr);
  assert(std::any_of(rows.begin(),rows.end(),[](const auto& r){return r.species==870 && r.number==943;}));
  DsCompanionUi ui;
  ui.init("");
  ui.set_game(BB2,false);
  ui.dexArt=cart.dex;
  draw(ui,s,cart,PD_TAB_DEX,"dex-national");
  assert(ui.listArea.count==1025); // seen outside the Unova Dex
  ui.filter=2;
  draw(ui,s,cart,PD_TAB_DEX,"dex-seen");
  ui.dexEntry=870;
  ui.dexRow=int(std::find_if(rows.begin(),rows.end(),[](const auto& r){return r.species==870;})-rows.begin());
  for(const auto section:{DsDexSection::Info,DsDexSection::Evolve,DsDexSection::Area,DsDexSection::Moves}){
    ui.dexSection=section;
    draw(ui,s,cart,PD_TAB_DEX,"dex-entry-"+std::to_string(int(section)));
    assert(ui.dexSection==(section==DsDexSection::Area?DsDexSection::Info:section)); // no AREA here
  }
  // Nothing in the hack's block before its header is there.
  const uint32_t head=PK_NDS_BOUNDLESS_DEX_HEADER-0x02000000+ds_boundless(BB2)->build->ramShift;
  ram[head]^=1;
  assert(!ds_read_companion(ram.data(),ram.size(),BB2).dexSeen[870]);
  puts("PASS an added species in the DEX");
}
// The machines it added are a bit each, outside the save's bag.
void check_owned_machines(const std::string& fixtures,const char* name,const Cart& cart){
  ram=load(fixtures+"/"+name+"/mainram.bin");
  if(ram.size()!=4*1024*1024)return;
  const auto bag=ds_read_companion(ram.data(),ram.size(),BB2).bag;
  assert(std::none_of(bag.begin(),bag.end(),[](const auto& i){return i.id>=1024 && i.id<1024+256;}));
  const uint32_t at=PK_NDS_BOUNDLESS_OWNED_MACHINES-0x02000000+ds_boundless(BB2)->build->ramShift;
  ram[at+5/8]|=1<<5; // TM101
  ram[at+2/8]|=1<<2; // TM98
  auto s=ds_read_companion(ram.data(),ram.size(),BB2);
  assert(s.bag.size()==bag.size()+2);
  const auto& last=s.bag.back();
  assert(last.id==1029 && last.count==1 && last.pocket==2 && s.bag[s.bag.size()-2].id==1026);
  printf("%s: items 1026 '%s', 1029 '%s'\n",name,ds_item(1026,BB2),ds_item(1029,BB2));
  // LEARN offers the one that fits Tepig.
  const auto learn=ds_bag_machines(s,cart.dex,s.party[0]);
  assert(learn.size()==1 && learn[0].first=="TM101" && learn[0].second==231);
  DsCompanionUi ui;
  ui.init("");
  ui.set_game(BB2,false);
  draw(ui,s,cart,PD_TAB_BAG,std::string(name)+"-bag-machines");
  printf("PASS %s: the machines past TM95\n",name);
}
// One capture: the save's party and place, then the fight's, and the pages they draw.
void check_capture(const std::string& fixtures,const char* name,const Cart& cart,int level,int zone,int foe,int foeLevel,bool trainer){
  ram=load(fixtures+"/"+name+"/mainram.bin");
  if(ram.size()!=4*1024*1024){printf("left out: no %s capture\n",name);return;}
  constexpr auto G=DsGame::Boundless;
  DsCompanion s=ds_read_companion(ram.data(),ram.size(),G);
  assert(s.valid && s.game==G && s.party.size()==1 && s.party[0].species==498 && s.party[0].level==level);
  assert(s.party[0].hp>0 && s.party[0].maxHp>=22 && s.money>=3000 && s.map==zone && !s.bag.empty());
  check_live(s);
  check_wild_rates(name,cart,zone);
  // The live save is never written: no box is read and none is moved.
  const auto before=ram;
  std::string why;
  assert(!ds_read_boxes(ram.data(),ram.size(),G,s,&cart.dex) && s.boxes.empty());
  assert(!ds_box_move(ram.data(),ram.size(),G,0,0,0,0,why,&cart.dex) && !ds_box_move_to(ram.data(),ram.size(),G,0,0,0,1,why));
  assert(ram==before);
  DsCompanionUi ui;
  ui.init("");
  ui.set_game(G,false);
  ui.dexArt=cart.dex;
  for(pd_tab off:{PD_TAB_GUIDE,PD_TAB_BOXES})assert(!(ui.frame.availableTabs>>off&1));
  for(pd_tab on:{PD_TAB_PARTY,PD_TAB_BAG,PD_TAB_MAP,PD_TAB_DEX,PD_TAB_NUZLOCKE,PD_TAB_HUNT})assert(ui.frame.availableTabs>>on&1);
  ds_read_battle_companion(cart.field,read32,ram.data(),ram.size(),s,ui.battle);
  assert(ui.battle.valid==(foe>0));
  if(foe>0){
    const auto& them=ui.battle.battlers[PD_POS_OPPONENT_LEFT];
    const auto& me=ui.battle.battlers[PD_POS_PLAYER_LEFT];
    assert(them.species==foe && them.level==foeLevel && them.hp==them.maxHp && them.maxHp>0);
    assert(ui.battle.isTrainer==trainer && me.species==498 && me.level==level && me.type1==10);
    assert(them.type1==ds_species_type(foe,0,G) && them.type2==ds_species_type(foe,1,G));
    ds_battle_party(s,ui.battle);
    draw(ui,s,cart,PD_TAB_BATTLE,std::string(name)+"-battle");
  }else{
    draw(ui,s,cart,PD_TAB_HOME,std::string(name)+"-home");
    draw(ui,s,cart,PD_TAB_BAG,std::string(name)+"-bag");
    ui.mapX=s.mapX;ui.mapY=s.mapY;
    draw(ui,s,cart,PD_TAB_MAP,std::string(name)+"-map");
    draw(ui,s,cart,PD_TAB_DEX,std::string(name)+"-dex");
    assert(ui.listArea.count==301); // only Unova's own seen: the Unova Dex
    // The same save with added species in the party: a Bug / Fairy one and the last of them all.
    for(int id:{721,1085,35,1256,692}){
      s.party.push_back(s.party[0]);
      s.party.back().species=id;s.party.back().nickname=ds_species(id,G);
    }
    s.party[1].moves={33,919,0,0};
    draw(ui,s,cart,PD_TAB_PARTY,std::string(name)+"-party");
    ui.selected=4;ui.summary=true;ui.page=0;draw(ui,s,cart,PD_TAB_PARTY,std::string(name)+"-form");
    ui.selected=1;
    for(int page=0;page<3;++page){ui.page=page;draw(ui,s,cart,PD_TAB_PARTY,std::string(name)+"-summary-"+std::to_string(page));}
  }
  // A page this hack hasn't got, left from another game, goes HOME instead of drawing Black 2's.
  ui.summary=false;
  draw(ui,s,cart,PD_TAB_BOXES,std::string(name)+"-no-boxes");
  assert(ui.frame.tab==PD_TAB_HOME);
  printf("PASS %s\n",name);
}
// A battle whose Pokemon is an Alolan one (species 38, form 1; the Definitive Edition's rival, played headless).
void check_form_battle(const std::string& fixtures,const Cart& cart){
  const char* name="boundless_black2_definitive_form_battle";
  ram=load(fixtures+"/"+name+"/mainram.bin");
  if(ram.size()!=4*1024*1024){printf("left out: no %s capture\n",name);return;}
  constexpr auto G=DsGame::Boundless;
  DsCompanion s=ds_read_companion(ram.data(),ram.size(),G);
  assert(s.valid && s.party.size()==1 && s.party[0].species==1256 && s.party[0].level==5 && s.party[0].hp==22);
  DsCompanionUi ui;
  ui.init("");
  ui.set_game(G,false);
  ui.dexArt=cart.dex;
  const auto battle=[&]{ds_read_battle_companion(cart.field,read32,ram.data(),ram.size(),s,ui.battle);};
  battle();
  const auto& me=ui.battle.battlers[PD_POS_PLAYER_LEFT];
  const auto& them=ui.battle.battlers[PD_POS_OPPONENT_LEFT];
  assert(ui.battle.valid && me.species==1256 && me.type1==15 && me.type2==DS_TYPE_FAIRY && me.ability==66);
  assert(them.species==501 && them.hasIvs && ui.battle.foeActive==0 && ui.battle.foes[0].species==501);
  draw(ui,s,cart,PD_TAB_BATTLE,std::string(name)+"-battle");
  ds_battle_party(s,ui.battle);
  draw(ui,s,cart,PD_TAB_PARTY,std::string(name)+"-party");
  // Back in its first form in the battle and hurt there: still the party's one, its HP the battle's, as the balls have it.
  const uint32_t proc=ds_gen5_battle(cart.field,read32),mon=read32(read32(proc+cart.field->offProcWork)+0xcc);
  auto* struct5=ram.data()+(mon-0x02000000);
  assert(struct5[0x0c]==38 && struct5[0x141]==1);
  struct5[0x141]=0;struct5[0x10]=7;
  battle();
  assert(me.species==38 && ui.battle.party[0].species==38 && ui.battle.party[0].hp==7);
  ds_battle_party(s,ui.battle);
  assert(s.party[0].species==38 && s.party[0].hp==7);
  struct5[0x141]=1;struct5[0x10]=0;
  DsBattleView view;
  ds_read_battle_balls(cart.field,read32,ram.data(),ram.size(),s,view);
  assert(view.balls && view.partyBalls[0]==3 && view.foeBalls[0]==1);
  printf("PASS %s\n",name);
}
}
int main(int argc,char** argv){
  assert(argc>=3);
  const std::string fixtures=argv[1],roms=argv[2];
  if(argc>3)pictures=argv[3];
  check_without_a_cart();
  Cart cart;
  if(open_cart(roms,"(v1.0.9)","v1.0.9",cart)){
    check_capture(fixtures,"boundless_black2_v109",cart,5,427,0,0,false);
    check_capture(fixtures,"boundless_black2_v109_battle",cart,5,427,501,5,true);
    check_owned_machines(fixtures,"boundless_black2_v109",cart);
  }
  if(open_cart(roms,"(v1.1.0)","v1.1.0",cart)){
    check_capture(fixtures,"boundless_black2_v110",cart,5,427,0,0,false);
    check_capture(fixtures,"boundless_black2_v110_battle",cart,5,317,139,76,true);
    int boltund=0;
    for(int id=DS_BOUNDLESS_FIRST;id<=DS_BOUNDLESS_LAST;++id)if(!std::strcmp(ds_species(id,DsGame::Boundless),"Boltund"))boltund=id;
    check_capture(fixtures,"boundless_black2_v110_wild",cart,5,317,boltund,77,false);
    check_owned_machines(fixtures,"boundless_black2_v110",cart);
  }
  if(open_cart(roms,"(v1.0)","v1.0",cart)){
    check_johto(fixtures,cart);
    check_added_sighting(fixtures,cart);
  }
  // Every other build: told apart and read, no capture.
  static const char* const others[][2]={{"(v1.0.8)","v1.0.8"},{"(v1.0.10)","v1.0.10"},
    {"(v1.0.9) (Definitive Edition)","Definitive Edition v1.0.9"},{"(v1.0.9) (Overworld Encounters)","Overworld Encounters v1.0.9"},
    {"(v1.1.0) (Definitive Edition)","Definitive Edition v1.1.0"}};
  for(const auto& o:others)
    if(open_cart(roms,o[0],o[1],cart) && !std::strcmp(o[1],"Definitive Edition v1.0.9"))check_form_battle(fixtures,cart);
}
