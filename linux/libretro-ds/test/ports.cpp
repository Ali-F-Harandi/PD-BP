// Every language cart the DS companion takes beside the US ones (data_gen.h's ports): its globals are the ones the field reader
// has for it, and off the cart come the same icons, map, base stats and move PP as off its US cart, and a Pokedex page for every
// species. With a folder of RAM captures (one a cart, of the US cart's save loaded in it: native-capture/nds_dump), the party,
// bag, money, badges, place and boxes read as in the US cart's capture. What isn't there is left out.
//   ds-ports-test <ROM folder> [captures: <SHA-1>/mainram.bin, and mainram2.bin a frame later]
#include "companion.h"
#include "data_gen.h"
#include "map_art.h"
#include "pk_nds_field.h"
extern "C" {
#include "pd_font.h"
}
#include "../../names_font.h"
#include <cassert>
#include <cstdio>
#include <cstring>
#include <filesystem>
#include <fstream>
#include <iterator>
#include <map>
#include <set>
#include <string>
namespace fs=std::filesystem;
namespace {
using Bytes=std::vector<uint8_t>;
Bytes load(const fs::path& path){
  std::ifstream f(path,std::ios::binary|std::ios::ate);
  if(!f)return {};
  Bytes bytes(size_t(f.tellg()));
  f.seekg(0);f.read(reinterpret_cast<char*>(bytes.data()),std::streamsize(bytes.size()));
  return bytes;
}
int failures=0;
void check(bool ok,const char* cart,const char* what){if(!ok){++failures;std::printf("FAIL %s: %s\n",cart,what);}}
struct Cart {
  DsGame game=DsGame::Unsupported;
  std::vector<std::vector<uint32_t>> icons,items;
  DsMapArt map;
  DsDexArt dex;
  Bytes pp;
  DsCompanion live;
  bool captured=false;
};
std::string sha_of(const fs::path& path,const std::map<std::string,std::string>& byHeader){
  std::ifstream f(path,std::ios::binary);
  char head[0x84]={};
  if(!f.read(head,sizeof head))return "";
  uint32_t used;std::memcpy(&used,head+0x80,4);
  const auto it=byHeader.find(std::string(head+12,4)+char(head[30])+std::to_string(used));
  return it==byHeader.end()?"":it->second;
}
Cart read(const fs::path& path,const char* sha,const fs::path& captures){
  Cart c;
  const auto rom=load(path);
  c.game=ds_companion_game(ds_open_cart(sha,rom));
  c.icons=ds_party_icons(rom,c.game);c.items=ds_hud_item_icons(rom,c.game);
  c.map=ds_map_art(rom,c.game);c.dex=ds_dex_art(rom,c.game);c.pp=ds_move_base_pp(rom,c.game);
  if(!captures.empty()){
    // Every second frame ends with the party half decrypted: the one after it reads.
    for(const char* name:{"mainram.bin","mainram2.bin"}){
      const auto ram=load(captures/sha/name);
      if(ram.empty() || (c.live.valid && !c.live.party.empty()))continue;
      c.captured=true;
      c.live=ds_read_companion(ram.data(),ram.size(),c.game);
      ds_read_boxes(ram.data(),ram.size(),c.game,c.live,&c.dex);
    }
  }
  return c;
}
}
// The letters of [text] no font here draws, added to [out].
void undrawn(const std::string& text,std::set<uint32_t>& out){
  const auto* unknown=pd_font_glyph('?');
  for(size_t i=0;i<text.size();){
    const uint8_t c=uint8_t(text[i]);
    const int n=c<0x80?1:c<0xe0?2:c<0xf0?3:4;
    uint32_t cp=n==1?c:n==2?c&0x1f:c&0xf;
    for(int k=1;k<n && i+k<text.size();++k)cp=cp<<6|(uint8_t(text[i+k])&0x3f);
    if(cp!='?' && pd_font_glyph(cp)==unknown)out.insert(cp);
    i+=n;
  }
}
int main(int argc,char** argv){
  assert(argc==2 || argc==3);
  const fs::path roms=argv[1],captures=argc==3?argv[2]:"";
  std::map<std::string,std::string> byHeader,file; // header -> SHA-1 -> the cart's file
  for(const auto& c:pd_ds_data::contents)byHeader[std::string(c.code,4)+char(c.rev)+std::to_string(c.used)]=c.sha1;
  std::error_code none;
  for(const auto& e:fs::directory_iterator(roms,none)){
    const auto name=e.path().filename().string();
    if(e.path().extension()!=".nds" || (name.rfind("Pokemon - ",0) && name.rfind("Pocket Monsters",0)))continue;
    const auto sha=sha_of(e.path(),byHeader);
    if(!sha.empty())file[sha]=e.path().string();
  }
  std::map<std::string,Cart> us;
  int carts=0,live=0,skipped=0;
  for(const auto& p:pd_ds_data::ports){
    const std::string name=std::string(p.code)+" rev "+std::to_string(p.rev);
    const char* n=name.c_str();
    const auto* field=pk_nds_field_game(p.code,p.rev);
    check(field!=nullptr,n,"the field reader knows it");
    // Japanese Pearl's two builds share a code and revisions: the reader tells them apart by the cart.
    if(field && std::strncmp(p.code,"APAJ",4))check(field->fieldSystemPtr==p.system,n,"its field global is the field reader's");
    check(!std::strcmp(ds_open_cart(p.sha1),p.base),n,"it opens as its US game");
    if(!file.count(p.sha1) || !file.count(p.base)){++skipped;continue;}
    if(!us.count(p.base)){us[p.base]=read(file[p.base],p.base,captures);}
    const Cart& a=us[p.base];
    const Cart b=read(file[p.sha1],p.sha1,captures);
    check(a.game!=DsGame::Unsupported && b.game==a.game,n,"the game");
    check(!a.icons.empty() && b.icons==a.icons,n,"the party icons");
    check(!a.items.empty() && b.items==a.items,n,"the item icons");
    check((!a.map.background.empty() || !a.map.tiles.empty()) && b.map.background==a.map.background && b.map.tiles==a.map.tiles && b.map.heads==a.map.heads,n,"the map");
    check(!a.pp.empty() && b.pp==a.pp,n,"the moves' PP");
    check(a.dex.details.size()>490 && b.dex.details.size()==a.dex.details.size(),n,"the Pokedex's size");
    int empty=0,same=0,stats=0;
    std::set<uint32_t> letters;
    pd_font_names_set(pd_names_font,pd_names_font_count);
    for(size_t i=1;i<std::min(a.dex.details.size(),b.dex.details.size());++i){
      const auto &x=a.dex.details[i],&y=b.dex.details[i];
      stats+=x.stats!=y.stats || x.growth!=y.growth || x.machineBits!=y.machineBits;
      if(!ds_known_species(int(i),a.game) || x.description.empty())continue;
      empty+=y.description.empty() || y.category.empty();
      same+=y.description==x.description;
      undrawn(y.description,letters);undrawn(y.category,letters);
    }
    check(!stats,n,"the base stats");
    check(!empty,n,"a page for every species");
    if(empty)std::printf("  %d empty\n",empty);
    check(letters.empty(),n,"every letter of the pages has its picture");
    if(!letters.empty()){std::printf("  %zu:",letters.size());for(const auto cp:letters)std::printf(" %X",cp);std::puts("");}
    if(p.code[3]!='E')check(same<20,n,"the pages are in its own language");
    ++carts;
    if(!a.live.valid || !b.captured)continue;
    check(b.live.valid,n,"the capture reads");
    if(!b.live.valid)continue;
    ++live;
    const auto &x=a.live,&y=b.live;
    check(x.party.size()==y.party.size(),n,"the party's size"); // (a new game's save has none)
    for(size_t i=0;i<std::min(x.party.size(),y.party.size());++i){
      const auto &m=x.party[i],&o=y.party[i];
      check(m.species==o.species && m.level==o.level && m.hp==o.hp && m.maxHp==o.maxHp && m.personality==o.personality &&
            m.moves==o.moves && m.pp==o.pp && m.stats==o.stats && m.ivs==o.ivs && m.heldItem==o.heldItem && m.shiny==o.shiny,n,"a party Pokemon");
    }
    check(x.bag.size()==y.bag.size(),n,"the bag's size");
    for(size_t i=0;i<std::min(x.bag.size(),y.bag.size());++i)
      check(x.bag[i].id==y.bag[i].id && x.bag[i].count==y.bag[i].count && x.bag[i].pocket==y.bag[i].pocket,n,"a bag slot");
    check(x.money==y.money && x.badges==y.badges && x.playerGender==y.playerGender,n,"the trainer");
    check(x.map==y.map && x.tileX==y.tileX && x.tileY==y.tileY && x.mapX==y.mapX && x.mapY==y.mapY,n,"the place");
    if(x.map!=y.map || x.tileX!=y.tileX || x.tileY!=y.tileY)std::printf("  %d (%d, %d), not %d (%d, %d)\n",y.map,y.tileX,y.tileY,x.map,x.tileX,x.tileY);
    check(x.dexValid && y.dexValid && x.seenCount==y.seenCount && x.caughtCount==y.caughtCount && x.dexCaught==y.dexCaught,n,"the Pokedex's marks");
    check(x.eventFlags==y.eventFlags,n,"the flags");
    int boxed=0;
    check(x.boxes.size()==y.boxes.size(),n,"the boxes");
    for(size_t i=0;i<std::min(x.boxes.size(),y.boxes.size());++i)for(size_t s=0;s<30;++s){
      check(x.boxes[i].has[s]==y.boxes[i].has[s] && x.boxes[i].mons[s].personality==y.boxes[i].mons[s].personality,n,"a boxed Pokemon");
      boxed+=x.boxes[i].has[s];
    }
    std::printf("%s: party %zu, bag %zu, map %d (%d, %d), %d boxed, %s\n",n,y.party.size(),y.bag.size(),y.map,y.tileX,y.tileY,boxed,y.trainer.c_str());
  }
  std::printf("%s %d language carts beside their US ones, %d captures, %d carts not here\n",failures?"FAIL":"PASS",carts,live,skipped);
  return failures!=0;
}
