// Diamond and Pearl in the DS companion: every cart it takes, what it reads of a RAM capture beside what the Android app reads,
// and the pictures and records it takes off the cart. The carts and the captures aren't in the repo: what's missing is left out.
//   ds-diamond-test <fixtures folder> <ROM folder> [folder with DiamondCaptureTest's DIAMOND_RAM captures and answers]
#include "companion_ui.h"
#include "data_gen.h"
#include "area_cart.h"
#include "battle_moves.h"
#include "battle_strip.h"
#include "battle_taps.h"
#include "cart_names.h"
#include "../../names_font.h"
#include "guide_view.h"
#include "map_art.h"
#include "map_view.h"
#include "pk_nds_field.h"
#include <algorithm>
#include <cassert>
#include <cstdio>
#include <cstring>
#include <filesystem>
#include <fstream>
#include <iterator>
#include <map>
#include <sstream>
#include <string>
namespace {
using G=DsGame;
struct Cart {const char* code; int revision; const char* sha1;};
constexpr Cart CARTS[]={
  {"ADAE",5,"a46233d8b79a69ea87aa295a0efad5237d02841e"},
  {"APAE",5,"99083bf15ec7c6b81b4ba241ee10abd9e80999ac"},
  {"ADAE",13,"66d2fbfb0dbc1f86a3d726971196989b950092bc"},
  {"APAE",13,"b5652db288c75417de159d93d297689c885dbbd1"},
  {"ADAI",5,"cd7bcb4de080f3548ca3fb14d946d5ddc717b03b"},
  {"APAI",5,"23c5695662e906d9d57ff6e0b3e7842b9e7a1b84"},
  {"ADAF",5,"e961e632ca6f72f81e19c5be3d93936772e8544a"},
  {"APAF",5,"dbe7ff557a2d166038f5294ed82868150fe84442"},
  {"ADAS",5,"ce2595eba1e23eacb37056598319619f81aefc29"},
  {"APAS",5,"3f0e08537c5579c9492d4a9cdff3ae30bb037f3b"},
  {"ADAD",5,"432dbe312bc51e36bb8cb6fcb5e08f6968f124a4"},
  {"APAD",5,"c13395f2a35bb9d2f8e867d9f504896398f795cb"},
  {"ADAK",0,"d53c22b2e5fd96eed843d3b45eb192c7e9379da0"},
  {"APAK",0,"d1b07c0aec0da5ba865ec1b4bc39a2be4c9fb8fc"},
  {"ADAJ",0,"fb0bba9fca12d418c8b430e8950171cc356ee981"},
  {"ADAJ",5,"32d9bb56070be14b74c7447c8b46de55cc93ac27"},
  {"APAJ",0,"d2ccb37242a39df000c8be83002a62db126aa5ea"},
  {"APAJ",1,"1f369ad17f5cda5b473841231d76e7e3e97ecb6a"},
  {"APAJ",5,"6f7592402cd5f0fb57b219a508df3826d82f75dd"},
  {"APAJ",6,"2cec46f24c0463350ed7de961dc6d3256a734772"},
};
std::vector<uint8_t> load(const std::string& path){
  std::ifstream f(path,std::ios::binary);
  return {std::istreambuf_iterator<char>(f),{}};
}
G game_of(const Cart& cart){return std::strncmp(cart.code,"APA",3)?G::Diamond:G::Pearl;}
void open_cart(const Cart& cart){
  assert(ds_companion_game(ds_open_cart(cart.sha1))==game_of(cart));
}
void check_carts(){
  for(const auto& cart:CARTS)open_cart(cart);
  size_t ports=0;
  for(const auto& p:pd_ds_data::ports)if(!std::strncmp(p.code,"ADA",3) || !std::strncmp(p.code,"APA",3))++ports;
  assert(ports+2==std::size(CARTS)); // the two USA carts aren't ports
  // One code, two builds: the digest picks the globals.
  std::map<std::string,uint32_t> saves;
  for(const auto& p:pd_ds_data::ports)saves[p.sha1]=p.saveData;
  assert(saves.at("d2ccb37242a39df000c8be83002a62db126aa5ea")!=saves.at("1f369ad17f5cda5b473841231d76e7e3e97ecb6a"));
  assert(ds_companion_game("a46233d8b79a69ea87aa295a0efad5237d02841e")==G::Diamond);
  assert(ds_sinnoh(G::Platinum) && ds_sinnoh(G::Pearl) && !ds_diamond_pearl(G::Platinum) && !ds_unova(G::Diamond));
  std::printf("PASS %zu carts, each its own game\n",std::size(CARTS));
}
// The same captures and the same answers as Android's DiamondDecodeTest and DiamondBattleTest.
void check_fixtures(const std::string& folder){
  for(const Cart* cart:{&CARTS[0],&CARTS[1]}){
    const bool pearl=game_of(*cart)==G::Pearl;
    const auto ram=load(folder+(pearl?"/pearl":"/diamond")+"/mainram.bin");
    if(ram.empty()){std::printf("SKIPPED %s's capture\n",cart->code);continue;}
    open_cart(*cart);
    const auto s=ds_read_companion(ram.data(),ram.size(),game_of(*cart));
    assert(s.valid && s.game==game_of(*cart) && s.party.size()==1);
    const auto& mon=s.party[0];
    assert(mon.species==130 && mon.level==30 && mon.hp==104 && mon.maxHp==104 && !mon.egg);
    const char* const moves[]={"Bite","Dragon Rage","Leer","Twister"};
    for(int i=0;i<4;++i)assert(!std::strcmp(ds_move(mon.moves[i],s.game),moves[i]));
    assert(s.bag.size()==1 && s.bag[0].id==17 && s.bag[0].count==5 && s.money==123456);
    assert(s.map==415 && s.tileX==4 && s.tileY==6 && !std::strcmp(ds_place(s.map,s.game),"Twinleaf Town"));
    assert(s.repelSteps==0 && s.dexValid && !s.nationalDex);
    // No counter to write: a REPEL is refused, and nothing is written.
    auto copy=ram;
    static std::vector<uint8_t>* target;target=&copy;
    assert(ds_use_repel(copy.data(),copy.size(),s.game,79,[](uint32_t a,uint8_t v){(*target)[a-0x02000000]=v;})==DsRepelResult::NotAvailable);
    assert(copy==ram);
    assert(!ds_read_companion(ram.data(),16,s.game).valid);
    // A status no Pokemon has is a record caught halfway through its decryption, not a frozen Pokemon; one it can have is read.
    uint32_t save=0;
    std::memcpy(&save,&ram[pd_ds_data::diamond_saveDataPtr-0x02000000],4);
    uint8_t* status=&copy[save-0x02000000+pd_ds_data::diamond_bodyOff+0x90+8+136];
    status[1]^=0x30;
    assert(!ds_read_companion(copy.data(),copy.size(),s.game).valid);
    status[1]^=0x30;status[0]^=0x40;
    const auto hurt=ds_read_companion(copy.data(),copy.size(),s.game);
    assert(hurt.valid && mon.status==0 && hurt.party[0].status==0x40);
    std::printf("PASS %s's capture reads as the app's\n",cart->code);
  }
  const auto town=load(folder+"/diamond_town/mainram.bin");
  if(!town.empty()){
    open_cart(CARTS[0]);
    const auto s=ds_read_companion(town.data(),town.size(),G::Diamond);
    assert(s.valid && s.map==45 && s.tileX==259 && s.tileY==749 && s.mapX==259/32 && s.mapY==749/32);
    assert(!std::strcmp(ds_place(s.map,s.game),"Oreburgh City"));
    std::puts("PASS the town capture's place");
  }
}
// A move the game keeps: its next save writes the boxes only when SaveData's word 3 says they changed, and a party caught
// halfway through the game's own decrypting is left alone.
void check_moves(const std::string& folder){
  const auto ram=load(folder+"/diamond/mainram.bin");
  if(ram.empty()){std::puts("SKIPPED the box moves");return;}
  open_cart(CARTS[0]);
  auto work=ram;
  const auto at=[&](uint32_t a){return work.data()+(a-0x02000000u);};
  uint32_t save=0;std::memcpy(&save,at(pd_ds_data::diamond_saveDataPtr),4);
  uint8_t* party=at(save+pd_ds_data::diamond_bodyOff+0x90); // max, count, then the 236-byte records
  const auto changed=[&]{uint32_t v=0;std::memcpy(&v,at(save+0x0c),4);return v;};
  const uint32_t two=2,zero=0;
  std::memcpy(party+8+236,party+8,236);std::memcpy(party+4,&two,4);
  assert(ds_read_companion(work.data(),work.size(),G::Diamond).party.size()==2 && changed()==0);
  std::string why;
  party[8+236+4]|=1; // the second one's data lies decrypted
  auto before=work;
  assert(!ds_party_settled(work.data(),work.size(),G::Diamond));
  assert(!ds_box_move(work.data(),work.size(),G::Diamond,0,0,4,0,why) && work==before);
  party[8+236+4]&=uint8_t(~1);
  assert(ds_party_settled(work.data(),work.size(),G::Diamond));
  assert(ds_box_move(work.data(),work.size(),G::Diamond,0,0,4,0,why) && changed()==1);
  std::memcpy(at(save+0x0c),&zero,4);
  assert(ds_box_move_to(work.data(),work.size(),G::Diamond,4,0,17,29,why) && changed()==1);
  std::puts("PASS a box move is flagged for the game's save, and waits for a settled party");
}
std::vector<uint8_t> battleRam;
uint32_t read32(uint32_t a){
  uint32_t v=0;
  if(a>=0x02000000 && a-0x02000000<=battleRam.size()-4)std::memcpy(&v,&battleRam[a-0x02000000],4);
  return v;
}
void check_battle(const std::string& folder){
  battleRam=load(folder+"/diamond_battle/mainram.bin");
  if(battleRam.empty()){std::puts("SKIPPED the battle capture");return;}
  open_cart(CARTS[0]);
  const auto s=ds_read_companion(battleRam.data(),battleRam.size(),G::Diamond);
  assert(s.valid && s.map==258 && !std::strcmp(ds_place(s.map,s.game),"Oreburgh Gate"));
  pd_snapshot b{};
  ds_read_battle_companion(pk_nds_field_game("ADAE",5),read32,battleRam.data(),battleRam.size(),s,b);
  assert(b.inBattle && !b.isDouble && !b.isTrainer);
  const auto& me=b.battlers[PD_POS_PLAYER_LEFT];
  const auto& foe=b.battlers[PD_POS_OPPONENT_LEFT];
  assert(me.species==130 && me.level==30 && me.hp==104 && me.maxHp==104);
  assert(foe.species==74 && foe.level==5 && foe.stages[1]==-1); // its Attack, a stage down
  std::puts("PASS the battle capture's two sides");
}
// The battle menus sit where these games keep them, not at Platinum's own two offsets: the panel's text object, and the
// bag's cursor the ball is thrown from. Every cart's field record, the ports' included.
std::vector<uint8_t> menuRam;
uint32_t menu32(uint32_t a){
  uint32_t v=0;
  if(a>=0x02000000 && a-0x02000000<=menuRam.size()-4)std::memcpy(&v,&menuRam[a-0x02000000],4);
  return v;
}
void check_menus(){
  const auto put=[](uint32_t a,uint32_t v){std::memcpy(&menuRam[a-0x02000000],&v,4);};
  const uint32_t system=0x02300000,ctx=0x02310000,input=0x02320000,text=0x02330000,field=0x02340000,cursor=0x02350000,
    manager=0x02360000,child=0x02370000,init=0x02200001;
  const auto menu=[&](const PkNdsFieldGame* game,uint32_t panel){
    menuRam.assign(0x400000,0);
    // FieldSystem's process manager, its child: the battle, whose data is the BattleSystem.
    put(game->fieldSystemPtr,field);put(field+game->offProcessManager,manager);
    put(manager+pd_ds_data::battle_offChild,child);put(game->battleTemplate,init);
    put(child,init);put(child+pd_ds_data::battle_offAppData,system);
    put(ctx,1);put(ctx+game->offCommand,5);put(system+game->offBattleContext,ctx);put(system+0x19c,input);put(input+panel,text);
    return ds_battle_input(game,menu32);
  };
  // The ball pocket opens on its first page, and the ball asked for is the third on it.
  const auto ball=[&](const PkNdsFieldGame* game,uint32_t at){
    menuRam.assign(0x400000,0);
    put(game->fieldSystemPtr,field);put(field+at,cursor);
    return ds_ball_throw(game,menu32,{1,2,4},4);
  };
  for(const auto& cart:CARTS){
    const auto* game=pk_nds_field_game(cart.code,cart.revision);
    assert(game && menu(game,0x4cc)==PD_BATTLE_ACTION && menu(game,0x4d0)==PD_BATTLE_BUSY);
    assert(ball(game,0x94)==2 && ball(game,0x98)==-1);
    assert(ds_battle_base(game,cart.code)==game_of(cart));
  }
  const auto* platinum=pk_nds_field_game("CPUE",0);
  assert(menu(platinum,0x4d0)==PD_BATTLE_ACTION && menu(platinum,0x4cc)==PD_BATTLE_BUSY);
  assert(ball(platinum,0x98)==2 && ball(platinum,0x94)==-1);
  std::printf("PASS the battle menu in %zu carts\n",std::size(CARTS));
}
void check_rates(){
  int rows=0;
  for(const G game:{G::Diamond,G::Pearl}){
    const auto rates=ds_wild_rates(game,1,false);
    assert(rates.count>100);
    rows+=rates.count;
  }
  std::printf("PASS %d maps' wild rates\n",rows);
}
std::string answer(const DsCompanion& s){
  std::ostringstream o;
  o<<"map "<<s.map<<" "<<s.tileX<<" "<<s.tileY<<" money "<<s.money<<" gender "<<s.playerGender<<"\n";
  o<<"place "<<ds_place(s.map,s.game)<<"\n";
  for(const auto& m:s.party){
    o<<"mon "<<m.species<<" "<<m.level<<" "<<m.hp<<" "<<m.maxHp<<" "<<m.experience<<" "<<m.personality<<" "<<m.heldItem
     <<" "<<int(m.egg)<<" "<<int(m.shiny);
    for(const int id:m.moves)o<<" "<<id;
    for(const int pp:m.pp)o<<" "<<pp;
    o<<"\n";
  }
  for(const auto& i:s.bag)o<<"item "<<i.id<<" "<<i.count<<"\n";
  o<<"dex "<<s.seenCount<<" "<<s.caughtCount<<" "<<int(s.nationalDex)<<"\n";
  return o.str();
}
std::vector<std::string> lines(const std::string& text){
  std::vector<std::string> out;
  std::istringstream f(text);
  for(std::string line;std::getline(f,line);)out.push_back(line);
  std::sort(out.begin(),out.end()); // the bag's pockets come in another order there
  return out;
}
int check_captures(const std::string& folder,const std::map<std::string,DsDexArt>& arts){
  int same=0,failures=0;
  for(const auto& cart:CARTS){
    const auto name=std::string(cart.code)+"-"+std::to_string(cart.revision);
    const auto ram=load(folder+"/"+name+".bin");
    const auto text=load(folder+"/"+name+".txt");
    if(ram.empty() || text.empty()){std::printf("no capture of %s\n",name.c_str());continue;}
    open_cart(cart);
    auto s=ds_read_companion(ram.data(),ram.size(),game_of(cart));
    const auto ours=answer(s),theirs=std::string(text.begin(),text.end());
    if(!s.valid || lines(ours)!=lines(theirs)){
      ++failures;
      std::printf("DIFFERENT %s\n--- here\n%s--- the app\n%s",name.c_str(),ours.c_str(),theirs.c_str());
      continue;
    }
    ++same;
    const auto art=arts.find(name);
    assert(ds_read_boxes(ram.data(),ram.size(),s.game,s,art==arts.end()?nullptr:&art->second));
    std::printf("same %s:",name.c_str());
    assert(s.boxes.size()==18);
    // The player's own names are "BOX 1" to "BOX 18", each box its own.
    for(size_t b=1;b<s.boxes.size();++b)assert(s.boxes[b].name!=s.boxes[0].name);
    for(size_t b=0;b<s.boxes.size();++b)for(int i=0;i<30;++i)if(s.boxes[b].has[i]){
      const auto& m=s.boxes[b].mons[i];
      std::printf(" %s %d: %s Lv%d %d/%d;",s.boxes[b].name.c_str(),i+1,ds_species(m.species,s.game),m.level,m.hp,m.maxHp);
    }
    std::puts("");
  }
  std::printf("%d captures read as the app's, %d not\n",same,failures);
  return failures;
}
// Off the cart itself: an icon for every species, the bag's and the HUD's item pictures, the species records and the moves.
// Every name off the cart, in its language: the first of each list, the letters all drawable, and the guide's key in English.
struct Words {char language;const char *species,*move,*item,*place,*ability;};
constexpr Words WORDS[]={
  {'E',"BULBASAUR","Pound","Master Ball","Twinleaf Town","Stench"},{'F',"BULBIZARRE","Ecras’Face","Master Ball","Bonaugure","Puanteur"},
  {'D',"BISASAM","Pfund","Meisterball","Zweiblattdorf","Duftnote"},{'I',"BULBASAUR","Botta","Master Ball","Duefoglie","Tanfo"},
  {'S',"BULBASAUR","Destructor","Master Ball","Pueblo Hojaverde","Hedor"},{'J',"フシギダネ","はたく","マスターボール","フタバタウン","あくしゅう"},
  {'K',"이상해씨","막치기","마스터볼","떡잎마을","악취"}};
void check_names(const std::vector<uint8_t>& rom,G game,char language){
  const auto* words=std::find_if(std::begin(WORDS),std::end(WORDS),[&](const auto& w){return w.language==language;});
  assert(words!=std::end(WORDS));
  const auto lines=ds_name_lines(rom,game);
  ds_use_names(lines);
  assert(ds_names_game()==game);
  assert(!std::strcmp(ds_species(1,game),words->species) && !std::strcmp(ds_move(1,game),words->move));
  assert(!std::strcmp(ds_item(1,game),words->item) && !std::strcmp(ds_place(415,game),words->place));
  assert(!std::strcmp(ds_place_english(415,game),"Twinleaf Town") && !std::strcmp(ds_map_name(1,game),words->place));
  assert(!std::strcmp(ds_species(1,G::Platinum),"BULBASAUR")); // no other game takes them
  const auto abilities=ds_ability_names(rom,game);
  assert(abilities.size()==124);
  if(abilities[1]!=words->ability)std::printf("%c ability 1: %s\n",language,abilities[1].c_str());
  assert(abilities[1]==words->ability);
  pd_font_names_set(pd_names_font,pd_names_font_count);
  const auto* unknown=pd_font_glyph('?');
  const auto drawable=[&](const std::string& s){
    for(size_t i=0;i<s.size();){
      const uint8_t c=s[i];const int n=c<0x80?1:c<0xe0?2:3;
      uint32_t cp=n==1?c:n==2?c&31:c&15;for(int k=1;k<n;++k)cp=cp<<6|(uint8_t(s[i+k])&63);
      i+=n;
      if(cp!='?' && pd_font_glyph(cp)==unknown)return false;
    }
    return true;
  };
  for(const auto* list:{&lines.species,&lines.moves,&lines.items,&lines.places,&abilities})
    for(const auto& s:*list)assert(drawable(s) && s.size()<PD_NUZ_NAME); // whole in the snapshot's and the NUZLOCKE's names
  pd_font_names_set(nullptr,0);
  ds_use_names({});
  assert(!std::strcmp(ds_species(1,game),"BULBASAUR"));
}
std::map<std::string,DsDexArt> check_roms(const std::string& folder){
  std::map<std::string,DsDexArt> arts;
  std::error_code none;
  std::vector<std::filesystem::path> files;
  for(const auto& e:std::filesystem::directory_iterator(folder,none))if(e.path().extension()==".nds")files.push_back(e.path());
  for(const auto& path:files){
    std::ifstream f(path,std::ios::binary);
    char head[32]={};
    if(!f.read(head,sizeof head))continue;
    const Cart* cart=nullptr;
    for(const auto& c:CARTS)if(!std::memcmp(head+12,c.code,4) && uint8_t(head[30])==c.revision)cart=&c;
    if(!cart)continue;
    f.close();
    const auto rom=load(path.string());
    open_cart(*cart);
    const G game=game_of(*cart);
    if(cart->code[3]=='E'){ // a hack on this cart: its battle buttons take the moves' names off it
      const auto* style=ds_battle_use_cart(rom,pk_nds_field_game(cart->code,cart->revision),cart->code);
      DsBattleView view;view.moves[0]=44;
      assert(style && style==ds_battle_style(pd_ds_data::diamondSha1) && !std::strcmp(ds_battle_move(view,0),"Bite"));
      ds_battle_use_retail();
    }
    const auto icons=ds_party_icons(rom,game);
    assert(icons.size()==495);
    for(int id=1;id<=494;++id)assert(icons[id].size()==1024 && std::any_of(icons[id].begin(),icons[id].end(),[](uint32_t p){return p>>24;}));
    const auto items=ds_hud_item_icons(rom,game);
    for(int ball=1;ball<=4;++ball)assert(items.at(ball).size()==1024);
    auto art=ds_dex_art(rom,game);
    assert(art.details.size()==494 && (art.details[1].stats==std::array<uint8_t,6>{45,49,49,45,65,65}) && art.details[1].growth==3);
    assert(!art.regional.empty() && !art.learnsets.empty() && !art.evolutions.empty());
    // The DEX's pages: a picture (noise if it's unscrambled from the wrong end: most of it would be drawn), its moves and
    // machines, and words in the cart's own language.
    assert(art.regional.size()==152);
    for(int id=1;id<=493;++id){
      const auto page=ds_dex_page(art,game,id);
      assert(page.side==80 && !page.moves.empty());
      const auto drawn=std::count_if(page.sprite.begin(),page.sprite.end(),[](uint32_t p){return p>>24;});
      assert(drawn>200 && drawn<5000);
      assert(art.details[id].description.size()>20 && !art.details[id].category.empty());
    }
    // The accents stay in ("zerstört hat."): they were dropped once, for want of the letters in the character table.
    if(cart->code[3]=='D')
      assert(std::any_of(art.details.begin(),art.details.end(),[](const auto& d){return d.description.find("ö")!=std::string::npos;}));
    check_names(rom,game,cart->code[3]);
    // The Town Map, and the places' own maps where the app has them (not in the Japanese carts).
    const auto map=ds_map_art(rom,game);
    assert(map.width==216 && map.height==168 && map.blocks.size()==21 && map.heads.size()==2);
    const auto areas=DsAreaCart::open(path.string().c_str(),game);
    assert(bool(areas)==(cart->code[3]!='J'));
    const auto pp=ds_move_base_pp(rom,game);
    assert(pp.size()>467 && ds_move_records(rom,game).size()==pp.size());
    arts.emplace(std::string(cart->code)+"-"+std::to_string(cart->revision),std::move(art));
  }
  std::printf("PASS %zu carts' icons, items, records, moves, DEX pages and maps\n",arts.size());
  return arts;
}
// What MAP, FLY and the DEX's AREA page read: Platinum's Town Map under their own names, one list of towns, wild lists apart.
void check_places(){
  for(const G game:{G::Diamond,G::Pearl}){
    DsCompanion s;s.game=game;s.valid=true;s.mapX=8;s.mapY=23;
    const auto at=ds_map_position(s);
    assert(at.x>=0 && at.y>=0);
    const auto places=ds_map_places(s);
    assert(places.size()>50);
    for(const auto& p:places)assert(ds_map_place(game,p.position.x,p.position.y)==ds_map_section(p.position.x,p.position.y));
    const auto& fly=ds_fly_spots(game);
    assert(fly.size()==20 && fly.front().header==411 && fly.front().x==116 && fly.front().z==886);
    assert(ds_fly_spots(G::Platinum).size()==20);
    assert(ds_guide_area_items(game).size()>100);
    int listed=0;
    for(int id=1;id<=493;++id)listed+=!ds_guide_spots(game,id).empty();
    assert(listed>100);
  }
  // Each version's own: 198 is Diamond's, 200 Pearl's.
  assert(!ds_guide_spots(G::Diamond,198).empty() && ds_guide_spots(G::Pearl,198).empty());
  assert(ds_guide_spots(G::Diamond,200).empty() && !ds_guide_spots(G::Pearl,200).empty());
  std::puts("PASS the Town Map's places, the towns to fly to and each version's wild lists");
}
// GUIDE: each version's wild Pokémon here, one text and one set of bosses for both (Fantina fifth, not Platinum's third).
void check_guide(){
  auto has=[](const std::vector<GuideRow>& rows,const char* title){
    return std::any_of(rows.begin(),rows.end(),[&](const GuideRow& row){return row.title==title;});};
  auto finds=[](G game,int species){
    for(int map=0;map<559;++map)for(const int hour:{5,12,22}){
      const auto here=ds_guide_here(game,map,hour,1);
      for(int i=0;i<here.count;++i)if(here.entries[i].species==species)return true;
    }
    return false;};
  assert(finds(G::Diamond,198) && !finds(G::Pearl,198) && !finds(G::Diamond,200) && finds(G::Pearl,200));
  for(const G game:{G::Diamond,G::Pearl}){
    assert(ds_guide_page_count(game)==5);
    DsCompanion s;s.game=game;s.valid=true;s.map=3; // Jubilife City
    s.eventFlags.resize(364);
    auto set=[&](int flag){s.eventFlags[flag/8]|=1u<<(flag%8);};
    const auto here=ds_guide_rows(s,GuidePage::Here);
    assert(here.front().title=="TO DO" && has(here,"OLD ROD") && here.back().title=="HIDDEN ITEM" && here.back().answer==ds_item(22,game));
    set(891);
    const auto taken=ds_guide_rows(s,GuidePage::Here);
    assert(taken.back().title==ds_item(22,game) && taken.back().done);
    auto where=ds_guide_rows(s,GuidePage::WhereIs);
    assert(where.size()==15 && where[3].title=="HM04 STRENGTH" && where[3].hint=="ROUTE 209." && !where[3].done);
    s.bag={{423,1,0}};
    assert(ds_guide_rows(s,GuidePage::WhereIs)[3].done);
    assert(ds_guide_rows(s,GuidePage::Tips).size()==2 && ds_guide_rows(s,GuidePage::Stuck).size()==6);
    auto next=[&]{const auto rows=ds_guide_rows(s,GuidePage::NextBoss);return rows.empty()?std::string():rows.front().title;};
    assert(next()=="NEXT: LEADER ROARK");
    s.badges=3;assert(next()=="NEXT: LEADER MAYLENE");
    s.badges=15;assert(next()=="NEXT: LEADER FANTINA");
    s.badges=255;assert(next()=="NEXT: ELITE FOUR AARON");
    set(1360+261);assert(next()=="NEXT: ELITE FOUR BERTHA");
    set(2404);assert(next().empty()); // the game completed, whatever a new run through the League cleared
  }
  std::puts("PASS GUIDE: here, the bosses in their order, and the written pages");
}
void check_ui(){
  DsCompanionUi ui;
  for(const G game:{G::Diamond,G::Pearl,G::Platinum}){
    ui.set_game(game);
    for(const int tab:{PD_TAB_MAP,PD_TAB_DEX,PD_TAB_GUIDE})assert(ui.frame.availableTabs>>tab&1);
    assert(ui.gen4_patches()==(game==G::Platinum));
  }
  std::puts("PASS the two Platinum patches stay off");
}
}
int main(int argc,char** argv){
  assert(argc>=3 && argc<=4);
  check_carts();
  check_fixtures(argv[1]);
  check_moves(argv[1]);
  check_battle(argv[1]);
  check_menus();
  check_rates();
  check_places();
  check_guide();
  check_ui();
  const auto arts=check_roms(argv[2]);
  return argc>3 && check_captures(argv[3],arts)?1:0;
}
