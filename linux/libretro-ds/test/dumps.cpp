// Another dump of a listed cart gets its companion (ds_open_cart's look at what the cart holds), a hack of it doesn't. Reads
// the player's own carts, which aren't in the repo: what isn't there is left out.
//   ds-dumps-test <ROM folder>
#include "companion.h"
#include "data_gen.h"
#include <cassert>
#include <cstdio>
#include <cstring>
#include <filesystem>
#include <fstream>
#include <string>
namespace fs=std::filesystem;
namespace {
const char* UNKNOWN="0000000000000000000000000000000000000000";
std::vector<uint8_t> load(const fs::path& path,size_t most=~size_t(0)){
  std::ifstream f(path,std::ios::binary|std::ios::ate);
  if(!f)return {};
  std::vector<uint8_t> bytes(std::min(size_t(f.tellg()),most));
  f.seekg(0);f.read(reinterpret_cast<char*>(bytes.data()),std::streamsize(bytes.size()));
  return bytes;
}
const pd_ds_data::Content* listed(const std::vector<uint8_t>& head){
  uint32_t used;std::memcpy(&used,head.data()+0x80,4);
  for(const auto& c:pd_ds_data::contents)
    if(!std::memcmp(c.code,head.data()+12,4) && c.rev==head[30] && c.used==used)return &c;
  return nullptr;
}
}
int main(int argc,char** argv){
  assert(argc==2);
  // No cart: too short, or a header alone.
  std::vector<uint8_t> none(0x9000,0);
  std::memcpy(none.data()+12,"IRAD",4);
  assert(ds_companion_game(ds_open_cart(UNKNOWN,{}))==DsGame::Unsupported);
  assert(ds_companion_game(ds_open_cart(UNKNOWN,none))==DsGame::Unsupported);
  assert(ds_companion_game(ds_open_cart(pd_ds_data::whiteSha1,none))==DsGame::White);
  // Every row reads as a game.
  for(const auto& c:pd_ds_data::contents)assert(ds_companion_game(ds_open_cart(c.sha1))!=DsGame::Unsupported);
  const fs::path roms=argv[1];
  auto german=load(roms/"Pokemon - Weisse Edition (Germany) (NDSi Enhanced) [b].nds");
  if(german.empty())puts("SKIPPED: no German White");
  else {
    const auto* c=listed(german);assert(c);
    german[0x4000]^=0xff;german[0x47ff]^=0xff; // the secure area
    for(size_t i=c->used;i<c->used+0x2000;++i)german[i]^=0x5a; // the DSi area
    assert(!std::strcmp(ds_open_cart(UNKNOWN,german),pd_ds_data::whiteSha1));
    german[c->used/2]^=1; // the game itself
    assert(ds_companion_game(ds_open_cart(UNKNOWN,german))==DsGame::Unsupported);
    puts("PASS German White dumped another way, and not once the game is changed");
  }
  // The folder's carts, each as a dump nobody listed: a cart is its game, a hack is nothing.
  int carts=0,others=0;
  std::error_code none_there;
  for(const auto& e:fs::directory_iterator(roms,none_there)){
    if(e.path().extension()!=".nds")continue;
    const auto head=load(e.path(),0x200);
    if(head.size()<0x200 || !listed(head)){++others;continue;}
    const auto name=e.path().filename().string();
    const bool retail=name.rfind("Pokemon - ",0)==0 || name.rfind("Pocket Monsters",0)==0;
    const bool taken=ds_companion_game(ds_open_cart(UNKNOWN,load(e.path())))!=DsGame::Unsupported;
    if(taken!=retail)printf("%s: %s\n",taken?"TAKEN":"NOT TAKEN",name.c_str());
    assert(taken==retail);
    ++carts;
  }
  printf("PASS %d files with a listed cart's header read whole, %d told by the header\n",carts,others);
  return 0;
}
