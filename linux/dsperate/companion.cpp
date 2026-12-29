// GPL-3.0. Gen4Reader.kt and Gen5Reader.kt save layouts and party decoding.
#include "companion.h"
#include "external.h"
#include "boundless.h"
#include "cart_names.h"
#include "data_gen.h"
#include "pk_nds_field.h"
extern "C" {
#include "pd_ds_save.h"
}
#include "map_art.h"
#include <cstdio>
#include <cstring>
#include <algorithm>
#include <array>

namespace {
// The loaded cart while it is a language port (ds_open_cart): its globals stand in for its US game's.
const pd_ds_data::Port* port=nullptr;
const char* port_digest(const char* code){
  for(const auto& p:pd_ds_data::ports)if(!std::strcmp(p.code,code))return p.sha1;
  return nullptr;
}
// CRC32 eight bytes at a time: a cart runs to 512 MB, on a handheld.
uint32_t cart_crc32(const uint8_t* p,size_t n) {
  static const auto table=[]{
    std::array<std::array<uint32_t,256>,8> t{};
    for(uint32_t i=0;i<256;++i){uint32_t c=i;for(int k=0;k<8;++k)c=c>>1^(0xEDB88320u&-(c&1));t[0][i]=c;}
    for(int s=1;s<8;++s)for(int i=0;i<256;++i)t[s][i]=t[s-1][i]>>8^t[0][t[s-1][i]&0xff];
    return t;
  }();
  uint32_t crc=~0u;
  for(;n>=8;n-=8,p+=8) {
    crc^=p[0]|uint32_t(p[1])<<8|uint32_t(p[2])<<16|uint32_t(p[3])<<24;
    crc=table[7][crc&0xff]^table[6][crc>>8&0xff]^table[5][crc>>16&0xff]^table[4][crc>>24]^
        table[3][p[4]]^table[2][p[5]]^table[1][p[6]]^table[0][p[7]];
  }
  while(n--)crc=crc>>8^table[0][(crc^*p++)&0xff];
  return ~crc;
}
uint16_t u16(const uint8_t* p) { return p[0] | uint16_t(p[1])<<8; }
uint32_t u32(const uint8_t* p) { return u16(p) | uint32_t(u16(p+2))<<16; }
void crypt(uint8_t* p, size_t n, uint32_t seed) {
  for(size_t i=0;i<n;i+=2) { seed=seed*0x41c64e6du+0x6073u; uint16_t v=u16(p+i)^(seed>>16); p[i]=v; p[i+1]=v>>8; }
}
bool checksum(const uint8_t* p, uint16_t expected) {
  uint16_t sum=0;for(int i=0;i<128;i+=2)sum+=u16(p+i);return sum==expected;
}
// A party record's status as the game keeps it (the app's dsStatusValid): Gen 4's bits, one at a time, Gen 5's number.
bool status_valid(uint32_t s,bool unova) { return unova?s<=6:s<=7 || s==8 || s==0x10 || s==0x20 || s==0x40 || s==0x80; }
// The party fields carry no checksum: a level, HP or status no Pokemon has is a record caught halfway through its decryption.
bool sane(const uint8_t* p,bool unova) { return status_valid(u32(p),unova) && p[4]>=1 && p[4]<=100 && u16(p+8)>=1 && u16(p+8)<=999 && u16(p+6)<=u16(p+8); }
std::string text(const uint8_t* p, int n) {
  std::string out;
  for(int i=0;i<n;i++) { uint16_t v=u16(p+2*i);if(v==0xffff)break;
    out+=ds_gen4_char(v);
  } return out;
}
template<size_t N> const char* name(const char* const (&a)[N],int i) { return i>=0 && size_t(i)<N && *a[i]?a[i]:"?"; }
std::string utf16_text(const uint8_t* p,int count){
  std::string out;
  for(int i=0;i<count;++i){
    const unsigned ch=u16(p+2*i);
    if(ch==0||ch==0xffff)break;
    if(ch<0x80)out+=char(ch);
    else if(ch<0x800){out+=char(0xc0|(ch>>6));out+=char(0x80|(ch&63));}
    else if(ch<0xd800||ch>0xdfff){out+=char(0xe0|(ch>>12));out+=char(0x80|((ch>>6)&63));out+=char(0x80|(ch&63));}
  }
  return out;
}
}
bool ds_diamond_pearl(DsGame game){return game==DsGame::Diamond||game==DsGame::Pearl;}
bool ds_sinnoh(DsGame game){return game==DsGame::Platinum||ds_diamond_pearl(game);}
bool ds_unova(DsGame game){return game==DsGame::Black||game==DsGame::White||ds_unova_sequel(game);}
bool ds_unova_sequel(DsGame game){return game==DsGame::Black2||game==DsGame::White2||game==DsGame::Boundless;}
int ds_last_species(DsGame game){return game==DsGame::Boundless?DS_BOUNDLESS_LAST_FORM:ds_unova(game)?649:493;}
bool ds_known_species(int id,DsGame game){
  return game==DsGame::Boundless?ds_boundless_species(id):id>=1 && id<=ds_last_species(game);
}
int ds_form_species(int species,int form,DsGame game){const auto* b=ds_boundless(game);return b?ds_boundless_form(*b,species,form):species;}
int ds_base_species(int id,DsGame game){const auto* b=ds_boundless(game);return b?ds_boundless_base(*b,id):id;}
const DsExternal* ds_external=nullptr;
int ds_external_look(DsGame game){const auto* x3=ds_external_for(game);return x3?x3->look():-1;}
int ds_egg_icon(DsGame game){if(const auto* x3=ds_external_for(game))return x3->egg_icon();return ds_unova(game)?650:pd_ds_data::iconEgg;}
const char* ds_canonical_sha1(const char* digest){
  using namespace pd_ds_data;
  // Decrypted dumps: the secure area differs, the rest of the file (every offset the
  // companion reads) is the retail layout. Listed per dump, so only ROMs somebody
  // has checked are accepted.
  if(!std::strcmp(digest,"1492557711d8cd46628fe3eeceae1dec52d33e70"))return heartGoldSha1;  // HeartGold (IPKE rev 0)
  if(!std::strcmp(digest,"d94d02ec44c8e2dfc9b744bb888cb64c49678dc2"))return black2Sha1;     // Black 2 (IREO rev 0)
  // Platinum's other CPUE carts: ARM9 byte for byte rev 1's and every global where rev 1 has it (gamedata/nds/ports.toml),
  // a few files changed (USA rev 0, the usual "(USA)" dump) or moved (Europe rev 10), read here by name. Discord,
  // 2026-12-05: Platinum on a Steam Deck had no companion.
  if(!std::strcmp(digest,"ce81046eda7d232513069519cb2085349896dec7"))return sha1;            // Platinum (CPUE rev 0)
  if(!std::strcmp(digest,"8d15cd443d4e83e20493c79d3f9dc408c4f51ae0"))return sha1;            // Platinum (CPUE rev 10)
  // The German carts as dumped for a Retroid Pocket Nova, each run with its save there.
  if(!std::strcmp(digest,"eac6055e1facbb9378ffe0a83129bf275c748c07"))return port_digest("IPKD");  // HeartGold (IPKD rev 0)
  if(!std::strcmp(digest,"277a11721d79f85d97abbf16683cf9fafef528db"))return port_digest("IPGD");  // SoulSilver (IPGD rev 0)
  return digest;
}
const char* ds_open_cart(const char* digest){
  digest=ds_canonical_sha1(digest);port=nullptr;
  for(const auto& p:pd_ds_data::ports)if(!std::strcmp(digest,p.sha1)){port=&p;return p.base;}
  return digest;
}
// The same cart dumped another way has another digest: a DSi cart's DSi area whole or blank, the first 2 KB of the program as
// the cart holds it or decrypted. The game from 0x8000 to the end its header gives is the same in all of them and no hack's
// (German White on an RG DS Plus had no companion, though the website's check takes a cart by its code).
const char* ds_open_cart(const char* digest,const std::vector<uint8_t>& rom){
  const char* known=ds_open_cart(digest);
  if(ds_companion_game(known)!=DsGame::Unsupported || rom.size()<0x8000)return known;
  const uint32_t used=u32(rom.data()+0x80);
  uint32_t crc=0;bool read=false;
  for(const auto& c:pd_ds_data::contents) {
    if(std::memcmp(c.code,rom.data()+12,4) || c.rev!=rom[30] || c.used!=used || used>rom.size())continue;
    if(!read){crc=cart_crc32(rom.data()+0x8000,used-0x8000);read=true;}
    if(c.crc32==crc)return ds_open_cart(c.sha1);
  }
  return known;
}
DsGame ds_companion_game(const char* digest){
  using namespace pd_ds_data;
  if(!std::strcmp(digest,sha1))return DsGame::Platinum;
  if(!std::strcmp(digest,heartGoldSha1)||!std::strcmp(digest,soulSilverSha1))return DsGame::Johto;
  if(!std::strcmp(digest,blackSha1))return DsGame::Black;
  if(!std::strcmp(digest,whiteSha1))return DsGame::White;
  if(!std::strcmp(digest,black2Sha1))return DsGame::Black2;
  if(!std::strcmp(digest,white2Sha1))return DsGame::White2;
  if(!std::strcmp(digest,diamondSha1))return DsGame::Diamond;
  if(!std::strcmp(digest,pearlSha1))return DsGame::Pearl;
  return DsGame::Unsupported;
}
namespace {
bool decode_mon(const uint8_t* raw,size_t size,DsMon& mon,DsGame game) {
  const bool unova=ds_unova(game);
  const size_t record=unova?pd_ds_data::unova_monSize:pd_ds_data::monSize;
  if(size<record)return false;
  uint32_t pid=u32(raw);uint16_t flags=u16(raw+4),sum=u16(raw+6);
  uint8_t blocks[128];std::memcpy(blocks,raw+8,128);
  if(flags&2) { if(!checksum(blocks,sum))return false; }
  else { crypt(blocks,128,sum);if(!checksum(blocks,sum)){std::memcpy(blocks,raw+8,128);if(!checksum(blocks,sum))return false;} }
  const char* order=pd_ds_data::orders[((pid>>13)&31)%24];
  auto block=[&](char c){return blocks+32*(std::strchr(order,c)-order);};
  const uint8_t *a=block('A'),*b=block('B'),*c=block('C');
  int species=u16(a);if(!ds_known_species(species,game))return false;
  uint8_t party[100];static_assert(pd_ds_data::monSize-pd_ds_data::boxSize==sizeof party);
  const size_t partySize=record-pd_ds_data::boxSize;
  std::memcpy(party,raw+pd_ds_data::boxSize,partySize);
  if(flags&1) { if(!sane(party,unova))return false; }
  else {crypt(party,partySize,pid);if(!sane(party,unova)){std::memcpy(party,raw+pd_ds_data::boxSize,partySize);if(!sane(party,unova))return false;} }
  mon={};mon.species=ds_form_species(species,b[24]>>3,game);mon.personality=pid;mon.level=party[4];mon.hp=u16(party+6);mon.maxHp=u16(party+8);
  mon.status=u32(party);mon.heldItem=u16(a+2);mon.experience=u32(a+8);mon.egg=(u32(b+16)>>30)&1;
  mon.otId=u32(a+4); // the record's +0x0c
  mon.shiny=ds_shiny(mon.personality,mon.otId,mon.egg);
  mon.gender=(b[24]&4)?0:(b[24]&2)?2:1;
  mon.nature=unova?b[25]:pid%25;
  mon.friendship=a[12]; // hatch counter for eggs, which the summary omits
  const uint32_t ivWord=u32(b+16);
  for(int i=0;i<6;++i){
    mon.stats[i]=u16(party+8+2*i);
    mon.ivs[i]=(ivWord>>(5*i))&31;
    mon.evs[i]=a[16+i];
  }
  mon.nickname=unova?utf16_text(c,11):text(c,11);
  if(mon.nickname.empty())mon.nickname=ds_species(species,game);
  for(int i=0;i<4;i++){mon.moves[i]=u16(b+2*i);mon.pp[i]=b[8+i];}return true;
}
struct Ram {
  const uint8_t* bytes;
  size_t size;
  const uint8_t* at(uint32_t a,size_t n) const {
    if(a<0x02000000 || a-0x02000000>size || n>size-(a-0x02000000))return nullptr;
    return bytes+a-0x02000000;
  }
  uint32_t word(uint32_t addr) const {
    const auto* p=at(addr,4);return p?u32(p):0;
  }
};

bool read_party(const Ram& ram,uint32_t addr,DsCompanion& out){
  using namespace pd_ds_data;
  const auto* head=ram.at(addr,8);
  if(!head||u32(head)>6||u32(head+4)>u32(head))return false;
  const size_t size=ds_unova(out.game)?unova_monSize:monSize;
  for(uint32_t i=0;i<u32(head+4);++i){
    const auto* record=ram.at(addr+8+i*size,size);
    DsMon mon;
    if(!record||!decode_mon(record,size,mon,out.game))return false;
    out.party.push_back(std::move(mon));
  }
  return true;
}

template<size_t N> bool read_bag(const Ram& ram,uint32_t addr,const int (&capacities)[N],DsCompanion& out){
  size_t slot=0;
  for(size_t pocket=0;pocket<N;++pocket)
    for(int i=0;i<capacities[pocket];++i,++slot){
      const auto* p=ram.at(addr+slot*4,4);
      if(!p)return false;
      if(u16(p)&&u16(p+2))out.bag.push_back({u16(p),u16(p+2),int(pocket)});
    }
  return true;
}

void read_dex(const Ram& ram,uint32_t address,DsCompanion& out,unsigned nationalOff){
  using namespace pd_ds_data;
  const bool unova=ds_unova(out.game);
  const unsigned count=unova?649:dexMax;
  const unsigned stride=unova?0x54:64, caughtBase=unova?8:dexCaughtBase;
  const auto* dex=ram.at(address,unova?caughtBase+5*stride:dexSize);
  if(!dex||u32(dex)!=dexMagic)return;
  out.dexValid=true;
  out.nationalDex=!unova&&dex[nationalOff]!=0;
  out.dexSeen.resize(count+1);out.dexCaught.resize(count+1);
  for(unsigned n=1;n<=count;++n){
    const auto bit=[&](unsigned base){return (dex[base+(n-1)/8]>>((n-1)%8))&1;};
    bool caught=bit(caughtBase),seen=bit(caughtBase+stride);
    if(unova)seen=seen||caught||bit(caughtBase+2*stride)||bit(caughtBase+3*stride)||bit(caughtBase+4*stride);
    out.dexSeen[n]=seen;out.dexCaught[n]=seen&&caught;
    out.seenCount+=seen;out.caughtCount+=out.dexCaught[n];
  }
}

// Boundless Black 2's own block for the species it added (Gen5ExtraDex): caught, the four seen, bit n = species id n.
void read_boundless_dex(const Ram& ram,const DsBoundless& b,DsCompanion& out){
  constexpr unsigned SET=0x9a;
  const auto* head=ram.at(PK_NDS_BOUNDLESS_DEX_HEADER+b.build->ramShift,8);
  const auto* bits=ram.at(PK_NDS_BOUNDLESS_DEX_DATA+b.build->ramShift,SET*5);
  if(!out.dexValid)return;
  out.dexSeen.resize(DS_BOUNDLESS_LAST+1);out.dexCaught.resize(DS_BOUNDLESS_LAST+1);
  if(!head || !bits || std::memcmp(head,"B2DEXEXT",8))return;
  for(unsigned id=DS_BOUNDLESS_FIRST;id<=unsigned(DS_BOUNDLESS_LAST);++id){
    const auto bit=[&](unsigned set){return (bits[set*SET+id/8]>>(id%8))&1;};
    const bool caught=bit(0),seen=caught||bit(1)||bit(2)||bit(3)||bit(4);
    out.dexSeen[id]=seen;out.dexCaught[id]=caught;
    out.seenCount+=seen;out.caughtCount+=caught;
  }
}
// The machines it added aren't in the save's pocket: a bit an item from 1024, one of each (Gen5Reader.boundlessMachines).
void read_boundless_machines(const Ram& ram,const DsBoundless& b,DsCompanion& out){
  std::vector<int> owned;
  for(const auto& m:b.machines){
    const auto* p=m.item<1024?nullptr:ram.at(PK_NDS_BOUNDLESS_OWNED_MACHINES+b.build->ramShift+unsigned(m.item-1024)/8,1);
    if(p && ((*p>>((m.item-1024)%8))&1))owned.push_back(m.item);
  }
  std::sort(owned.begin(),owned.end());
  for(const int item:owned)out.bag.push_back({item,1,2});
}
// A flag past the save's own, in the hack's banks (gen5BankFlag).
bool boundless_flag(const Ram& ram,const DsBoundless& b,unsigned flag){
  for(const auto& bank:PK_NDS_BOUNDLESS_FLAG_BANKS){
    if(flag<bank.first || flag>bank.last)continue;
    const auto* p=ram.at(bank.addr+b.build->ramShift+(flag-bank.first)/8,1);
    return p && ((*p>>(flag%8))&1);
  }
  return false;
}

uint32_t unova_save(const Ram& ram,DsGame game){
  using namespace pd_ds_data;
  const uint32_t controlPtr=port?port->saveData:game==DsGame::Black?unova_saveControlPtr:
    game==DsGame::White?0x020a72b8:game==DsGame::White2?0x0209a378:0x0209a338;
  const uint32_t control=ram.word(controlPtr);
  if(!ram.at(control,unova_offBackupSystem+4))return 0;
  const uint32_t backup=ram.word(control+unova_offBackupSystem);
  if(!ram.at(backup,unova_offImage+4))return 0;
  return ram.word(backup+unova_offImage);
}

DsCompanion read_other_companion(const Ram& ram,DsGame game){
  using namespace pd_ds_data;
  DsCompanion out;
  out.game=game;
  if(game==DsGame::Johto){
    const uint32_t save=ram.word(port?port->saveData:johto_saveDataPtr);
    if(!ram.at(save,johto_locationOff+johto_bodyOff+4))return out;
    const uint32_t body=save+johto_bodyOff;
    const auto* trainer=ram.at(body+johto_trainerOff,johto_kantoBadgesOff+1);
    if(!trainer||!read_party(ram,body+johto_partyOff,out)||!read_bag(ram,body+johto_bagOff,johtoPockets,out))return {};
    out.trainer=text(trainer,8);out.money=u32(trainer+20);
    out.badges=trainer[26]|(trainer[johto_kantoBadgesOff]<<8);out.playerGender=trainer[24];
    out.map=ram.word(body+johto_locationOff);
    if(const auto* flags=ram.at(body+pg_flagsOff,gen4FlagBytes))
      out.eventFlags.assign(flags,flags+gen4FlagBytes);
    if(const auto* steps=ram.at(body+johto_repelStepsOff,1))out.repelSteps=*steps;
    read_dex(ram,body+johto_pokedexOff,out,johto_nationalDexOff);
    const uint32_t gear=ram.word(body+pg_wordOff);
    out.mapSkin=std::min(5u,(gear>>18)&127);out.mapUnlock=(gear>>27)&3;
    for(unsigned i=0;i<38;++i){
      const unsigned bit=pg_firstFlag+i;
      const auto* p=ram.at(body+pg_flagsOff+bit/8,1);
      if(p&&((*p>>(bit%8))&1))out.arrivals|=uint64_t(1)<<i;
    }
    const auto point=std::find_if(std::begin(pgWorld),std::end(pgWorld),[&](const auto& p){return p[0]==out.map;});
    const bool main=std::find(std::begin(pgHeaders),std::end(pgHeaders),out.map)!=std::end(pgHeaders);
    const uint32_t field=ram.word(port?port->system:pg_fieldSystemPtr), avatar=ram.word(field+pg_offPlayerAvatar);
    const uint32_t object=ram.word(avatar+pg_offAvatarMapObject);
    const bool live=ram.at(object,pg_offObjectZ+4);
    out.tileX=int(live?ram.word(object+pg_offObjectX):ram.word(body+johto_locationOff+8));
    out.tileY=int(live?ram.word(object+pg_offObjectZ):ram.word(body+johto_locationOff+12));
    if(main&&live){
      out.mapX=ram.word(object+pg_offObjectX)/32;out.mapY=ram.word(object+pg_offObjectZ)/32+2;
    }else if(point!=std::end(pgWorld)){
      out.mapX=(*point)[1];out.mapY=(*point)[2]+2;
    }else{
      out.mapX=ram.word(body+johto_locationOff+pg_offSpecialSpawn+8)/32;
      out.mapY=ram.word(body+johto_locationOff+pg_offSpecialSpawn+12)/32+2;
    }
  }else if(ds_unova(game)){
    const uint32_t save=unova_save(ram,game);
    const bool sequel=ds_unova_sequel(game);
    if(!ram.at(save,sequel?0x26000:0x24000))return out;
    const auto* trainer=ram.at(save+unova_trainerOff,0x28);
    if(!trainer||!read_party(ram,save+unova_partyOff,out)||!read_bag(ram,save+unova_bagOff,unovaPockets,out))return {};
    out.trainer=utf16_text(trainer+4,8);out.money=ram.word(save+(sequel?0x21100:unova_moneyOff));
    out.badges=ram.word(save+(sequel?0x21104:unova_badgesOff))&255;
    out.playerGender=trainer[0x21];out.map=ram.word(save+unova_locationOff+4)&0xffff;
    const char* code=port?port->code:game==DsGame::Black?"IRBO":game==DsGame::White?"IRAO":game==DsGame::White2?"IRDO":"IREO";
    const auto* field=pk_nds_field_game(code,port?port->rev:0);
    uint32_t at=0;
    if(field){
      const uint32_t system=ram.word(field->fieldSystemPtr);
      if(ram.at(system,field->offGameData+4)){
        const uint32_t gd=ram.word(system+field->offGameData);
        if(ram.at(gd,field->offZone+2))out.map=u16(ram.at(gd+field->offZone,2));
        if(ram.at(gd,field->offZone+0x10))at=gd+field->offZone;
      }
    }
    // (Fixed point; the save's Location keeps them 0xC further on, where the field isn't up.)
    out.tileX=int32_t(ram.word(at?at+4:save+unova_locationOff+0x10))>>16;
    out.tileY=int32_t(ram.word(at?at+0xC:save+unova_locationOff+0x18))>>16;
    if(const int* p=ds_map_points(game).of_zone(out.map)){out.mapX=p[2]/8;out.mapY=p[3]/8;}
    // Gen5Reader's event-work layout (u16 vars followed by flags).
    const uint32_t flags=save+(sequel?sequel_flagsOff:unova_flagsOff);
    const size_t flagBytes=sequel?sequel_flagBytes:unova_flagBytes;
    if(const auto* bits=ram.at(flags,flagBytes))out.eventFlags.assign(bits,bits+flagBytes);
    const unsigned first=sequel?2469:2480;
    const auto flag=[&](unsigned n){
      const auto* p=ram.at(flags+n/8,1);
      return p&&((*p>>(n%8))&1);
    };
    const auto* boundless=ds_boundless(game);
    if(boundless){ // the flags its own map marks by, Johto's past the save's
      for(size_t i=0;i<boundless->markFlags.size() && i<64;++i){
        const unsigned n=unsigned(boundless->markFlags[i]);
        if(n<flagBytes*8?flag(n):boundless_flag(ram,*boundless,n))out.arrivals|=uint64_t(1)<<i;
      }
    }else{
      for(unsigned i=0;i<62;++i)if(flag(first+i))out.arrivals|=uint64_t(1)<<i;
      if(sequel){
        if(flag(2463))out.arrivals|=uint64_t(1)<<62;
        if(flag(2464))out.arrivals|=uint64_t(1)<<63;
      }else if(std::any_of(out.bag.begin(),out.bag.end(),[](const DsItem& i){return i.id==574;})){
        out.arrivals|=uint64_t(1)<<62; // Liberty Pass
      }
    }
    if(const auto* steps=ram.at(save+(sequel?0x2192d:unova_repelStepsOff),1))out.repelSteps=*steps;
    read_dex(ram,save+(sequel?0x21400:unova_pokedexOff),out,0);
    if(boundless){read_boundless_dex(ram,*boundless,out);read_boundless_machines(ram,*boundless,out);}
  }else return out;
  out.valid=true;
  return out;
}
}

DsMapPoints ds_map_points(DsGame game){
  using namespace pd_ds_data;
  if(const auto* b=ds_boundless(game))return {b->mapPoints.data(),b->mapPoints.size()/7,b->mapZones.data(),b->mapZones.size()};
  if(!ds_unova(game) || game==DsGame::Boundless)return {};
  if(ds_unova_sequel(game))return {sequelMapPoints[0],std::size(sequelMapPoints),sequelMapZones,std::size(sequelMapZones)};
  return {unovaMapPoints[0],std::size(unovaMapPoints),unovaMapZones,std::size(unovaMapZones)};
}
int ds_map_mark_bit(DsGame game,const int* row){
  const int kind=row[4],flag=row[5],shown=row[6];
  const bool town=kind==0 || kind==3 || kind==5;
  if(const auto* b=ds_boundless(game)){
    const auto at=std::find(b->markFlags.begin(),b->markFlags.end(),kind==4?shown:town?flag:-1);
    return at==b->markFlags.end() || at-b->markFlags.begin()>=64?-1:int(at-b->markFlags.begin());
  }
  const bool sequel=ds_unova_sequel(game);
  if(kind==4)return !sequel || shown==2463?62:shown==2464?63:-1;
  const int bit=town && flag>=0?flag-(sequel?2469:2480):-1;
  return bit<64?bit:-1;
}

// Gen 4 / 5's shiny rule: the OT ID's and the personality's halves XORed under 8. An egg is never shown shiny.
bool ds_shiny(uint32_t personality,uint32_t otId,bool egg){
  return !egg && ((otId^(otId>>16)^personality^(personality>>16))&0xffff)<8;
}
bool ds_decode_mon(const uint8_t* raw, size_t size, DsMon& mon, DsGame game) {
  return decode_mon(raw,size,mon,game);
}
namespace {
// Where Platinum, and Diamond / Pearl on the same reader, keep what it reads (Android's Gen4Config).
struct Sinnoh {
  uint32_t saveData,body,trainer,party,bag,location,dex,national,system,avatar,mapObject,vars;
  int repel; // -1: not known
  const int* headers; size_t headerCount; // the overworld matrix's map headers
};
Sinnoh sinnoh(DsGame game){
  using namespace pd_ds_data;
  if(game==DsGame::Platinum)
    return {port?port->saveData:saveDataPtr,bodyOff,trainerOff,partyOff,bagOff,locationOff,pokedexOff,nationalDexOff,port?port->system:fieldSystemPtr,
            map_offPlayerAvatar,map_offAvatarMapObject,map_varsOff,int(repelStepsOff),mainHeaders,std::size(mainHeaders)};
  return {port?port->saveData:diamond_saveDataPtr,diamond_bodyOff,diamond_trainerOff,diamond_partyOff,diamond_bagOff,
          diamond_locationOff,diamond_pokedexOff,diamond_nationalDexOff,port?port->system:diamond_fieldSystemPtr,
          diamond_offPlayerAvatar,diamond_offAvatarMapObject,diamond_varsOff,-1,diamondMainHeaders,std::size(diamondMainHeaders)};
}
// The running game's save image, whose PC block the BOXES read and edit through the save editor's own layout: the live save
// pointer is the one Gen4Reader reads its party from, the image starts at save + body, and the PC block follows it at the
// layout's own offset.
bool live_save(const Ram& memory,DsGame game,pd_ds_save& save){
  using namespace pd_ds_data;
  uint32_t general=0,size=0x80000;
  pd_ds_kind kind=PD_DS_PLATINUM;
  if(ds_sinnoh(game)){
    const auto at=sinnoh(game);
    const uint32_t data=memory.word(at.saveData);
    if(!data)return false;
    general=data+at.body;
    if(game!=DsGame::Platinum)kind=PD_DS_DP;
  }else if(game==DsGame::Johto){
    const uint32_t data=memory.word(port?port->saveData:johto_saveDataPtr);
    if(!data)return false;
    general=data+johto_bodyOff;kind=PD_DS_HGSS;
  }else if(ds_unova(game)){
    general=unova_save(memory,game);
    if(!general)return false;
    const bool sequel=ds_unova_sequel(game);
    size=sequel?0x26000:0x24000;kind=sequel?PD_DS_B2W2:PD_DS_BW;
  }else return false;
  const auto* bytes=memory.at(general,size);
  return bytes && !pd_ds_live_attach(&save,kind,const_cast<uint8_t*>(bytes));
}
}
DsCompanion ds_read_companion(const uint8_t* ram,size_t size,DsGame game) {
  using namespace pd_ds_data;
  const Ram memory{ram,size};
  if(!ds_sinnoh(game))return read_other_companion(memory,game);
  const auto its=sinnoh(game);
  DsCompanion out,none;
  out.game=none.game=game;
  auto at=[&](uint32_t a,size_t n){return memory.at(a,n);};
  const uint8_t* ptr=at(its.saveData,4);if(!ptr)return out;
  uint32_t base=u32(ptr);if(base<0x02000000 || base>=0x023e0000)return out;base+=its.body;
  if(!read_party(memory,base+its.party,out))return none;
  auto trainer=at(base+its.trainer,28);if(!trainer)return none;out.trainer=text(trainer,8);out.money=u32(trainer+20);out.badges=trainer[26];
  auto loc=at(base+its.location,4);if(loc)out.map=u32(loc);
  if(!read_bag(memory,base+its.bag,pockets,out))return none;
  if(its.repel>=0)if(const auto* steps=at(base+its.repel,1))out.repelSteps=*steps;
  read_dex(memory,base+its.dex,out,its.national);
  out.playerGender=trainer[24];
  auto read=[&](uint32_t addr)->uint32_t{auto p=at(addr,4);return p?u32(p):0;};
  uint32_t fs=read(its.system),header=out.map;
  uint32_t x=read(base+its.location+8),z=read(base+its.location+12);
  if(at(fs,4)){
    uint32_t location=read(fs+map_offLocation),avatar=read(fs+its.avatar);
    uint32_t obj=at(avatar,4)?read(avatar+its.mapObject):0;
    if(at(location,4) && at(obj,4)){header=read(location);x=read(obj+map_offObjectX);z=read(obj+map_offObjectZ);out.map=header;}
  }
  out.tileX=int(x);out.tileY=int(z);
  if(std::find(its.headers,its.headers+its.headerCount,int(header))==its.headers+its.headerCount){
    x=read(base+its.location+map_offExitLocation+8);z=read(base+its.location+map_offExitLocation+12);
  }
  if(x/32<30 && z/32<30){out.mapX=x/32;out.mapY=z/32;}
  uint32_t flags=base+its.vars+map_numVars*2;
  if(const auto* bits=at(flags,gen4FlagBytes))
    out.eventFlags.assign(bits,bits+gen4FlagBytes);
  for(unsigned i=0;i<56;i++){unsigned bit=map_firstArrivalFlag+i;auto p=at(flags+bit/8,1);if(p && ((*p>>(bit%8))&1))out.arrivals|=uint64_t(1)<<i;}
  out.valid=true;return out;
}
bool ds_read_boxes(const uint8_t* ram,size_t size,DsGame game,DsCompanion& out,const DsDexArt* art){
  if(game==DsGame::Boundless)return false; // its boxes were never tried here, and a move writes the live save
  pd_ds_save save{};
  if(!ram || !size || !live_save(Ram{ram,size},game,save))return false;
  const int boxCount=save.l.boxes>0?save.l.boxes:0;
  if(!boxCount)return false;
  out.boxes.clear();out.boxes.resize(size_t(boxCount));
  const int shown=pd_ds_current_box(&save);
  for(int box=0;box<boxCount;box++){
    DsBox& b=out.boxes[size_t(box)];
    char name[64];pd_ds_box_name(&save,box,name,sizeof name);b.name=name; // "BOX n" for one without a name
    for(int slot=0;slot<30;slot++){
      pd_ds_mon dm{};
      if(!pd_ds_box_mon(&save,box,slot,&dm) || dm.empty)continue;
      DsMon& m=b.mons[size_t(slot)];
      m={};m.species=dm.species;m.level=dm.level;m.heldItem=dm.heldItem;
      // A boxed Pokemon is healed: its HP is its max HP, worked out the game's way from the cart's base stats and growth
      // rate. Without the cart's data none is shown (0 / 0: no bar), never a made-up number.
      if(art && !dm.egg && dm.species>0 && size_t(dm.species)<art->details.size()){
        const auto& d=art->details[size_t(dm.species)];
        if(d.growth>=0 && d.growth<=5 && d.stats[0]){
          const int level=pd_ds_level_for(d.growth,dm.exp);
          if(level>=1){int stats[6];pd_ds_calc_stats(&dm,d.stats.data(),level,stats);m.level=level;m.hp=m.maxHp=stats[0];}
        }
      }
      m.personality=dm.pid;m.experience=dm.exp;m.otId=dm.otId;m.egg=dm.egg;
      m.gender=dm.gender;m.nature=dm.nature;m.friendship=dm.friendship;m.nickname=dm.nickname;
      for(int i=0;i<4;i++){m.moves[i]=dm.moves[i];m.pp[i]=dm.pp[i];}
      for(int i=0;i<6;i++){m.ivs[i]=dm.ivs[i];m.evs[i]=dm.evs[i];}
      b.has[size_t(slot)]=true;
    }
  }
  (void)shown;
  return true;
}
namespace {
// The two Sinnoh games' and Platinum's save keeps its boxes in a block of their own, which the game writes only when this
// word of SaveData says they changed (pokediamond's largeSectorChanged, set by Save_SetDirtyBit). Without it a deposit's
// next save would hold the smaller party and the old boxes: the Pokemon gone. HG / SS's flags, a bit a box, are the
// layout's (pd_ds_save.c's mark_box); Gen 5 writes them all.
void boxes_changed(const uint8_t* ram,size_t size,DsGame game){
  if(!ds_sinnoh(game))return;
  const Ram memory{ram,size};
  if(const auto* word=memory.at(memory.word(sinnoh(game).saveData)+0x0c,4)){
    const uint32_t one=1;
    std::memcpy(const_cast<uint8_t*>(word),&one,4);
  }
}
}
bool ds_party_settled(const uint8_t* ram,size_t size,DsGame game){
  pd_ds_save save{};
  if(!ram || !size || !live_save(Ram{ram,size},game,save))return false;
  const size_t record=ds_unova(game)?pd_ds_data::unova_monSize:pd_ds_data::monSize,box=pd_ds_data::boxSize;
  const int count=pd_ds_party_count(&save);
  for(int i=0;i<count;++i){
    const uint8_t* raw=save.general+save.l.partyMons+size_t(i)*record;
    if(u16(raw+4)&3)return false;
    uint8_t blocks[128],party[100];
    std::memcpy(blocks,raw+8,sizeof blocks);crypt(blocks,sizeof blocks,u16(raw+6));
    std::memcpy(party,raw+box,record-box);crypt(party,record-box,u32(raw));
    if(!checksum(blocks,u16(raw+6)) || !sane(party,ds_unova(game)))return false;
  }
  return true;
}
bool ds_box_move(const uint8_t* ram,size_t size,DsGame game,int action,int partySlot,int box,int slot,std::string& error,
                 const DsDexArt* art){
  if(game==DsGame::Boundless)return false; // its boxes were never tried here, and a move writes the live save
  pd_ds_save save{};
  if(!ram || !size || !live_save(Ram{ram,size},game,save) || !ds_party_settled(ram,size,game))return false;
  // A box Pokemon joining the party gets its level and stats worked out the game's way, from its species' base stats
  // and growth rate on the cart; without them it stays in the box (never a made-up stat).
  pd_ds_species_data data{};
  bool known=false;
  if(action!=0){
    pd_ds_mon dm{};
    if(pd_ds_box_mon(&save,box,slot,&dm) && !dm.empty && art && dm.species>0 && size_t(dm.species)<art->details.size()){
      const auto& d=art->details[size_t(dm.species)];
      if(d.growth>=0 && d.growth<=5 && d.stats[0]){for(int i=0;i<6;i++)data.base[i]=d.stats[size_t(i)];data.growth=d.growth;known=true;}
    }
  }
  const char* why=action==0?pd_ds_live_deposit(&save,partySlot,box):
                  action==1?pd_ds_live_withdraw(&save,box,slot,known?&data:nullptr):
                  pd_ds_live_swap(&save,partySlot,box,slot,known?&data:nullptr);
  if(why){error=why;return false;}
  boxes_changed(ram,size,game);
  return true;
}
bool ds_box_move_to(const uint8_t* ram,size_t size,DsGame game,int fromBox,int fromSlot,int toBox,int toSlot,
                    std::string& error){
  if(game==DsGame::Boundless)return false; // its boxes were never tried here, and a move writes the live save
  pd_ds_save save{};
  if(!ram || !size || !live_save(Ram{ram,size},game,save))return false;
  const char* why=pd_ds_live_move(&save,fromBox,fromSlot,toBox,toSlot);
  if(why){error=why;return false;}
  boxes_changed(ram,size,game);
  return true;
}
bool ds_event_flag(const DsCompanion& s,unsigned flag){
  return flag>0 && flag/8<s.eventFlags.size() && (s.eventFlags[flag/8]&(1u<<(flag%8)));
}
int ds_unova_month(const uint8_t* ram,size_t size,DsGame game){
  if(!ds_unova(game))return 0;
  const Ram memory{ram,size};
  const auto save=unova_save(memory,game);
  // GuideGen5's GEN5_VAR_MONTH is variable 1 in the save's u16 event-work array.
  const auto vars=ds_unova_sequel(game)?pd_ds_data::sequel_varsOff:pd_ds_data::unova_varsOff;
  const auto* month=memory.at(save+vars+2,2);
  return month?u16(month):0;
}
namespace {
// The hack's own names, from its cart; "?" past them.
const char* own_line(const std::vector<std::string>& lines,int id){
  return id>=0 && size_t(id)<lines.size() && !lines[id].empty()?lines[id].c_str():"?";
}
}
namespace {
DsNameLines cartNames;
// The running cart's own word, null where it has none.
const char* cart_line(DsGame game,const std::vector<std::string> DsNameLines::*list,int id){
  if(game!=cartNames.game || game==DsGame::Unsupported || id<0)return nullptr;
  const auto& lines=cartNames.*list;
  return size_t(id)<lines.size() && !lines[id].empty()?lines[id].c_str():nullptr;
}
}
void ds_use_names(DsNameLines lines){cartNames=std::move(lines);}
const char* ds_place_line(int line,DsGame game){return cart_line(game,&DsNameLines::places,line);}
DsGame ds_names_game(){return cartNames.game;}
const char* ds_gen4_char(uint16_t code){
  using pd_ds_data::chars;
  const auto* c=std::lower_bound(std::begin(chars),std::end(chars),code,[](const auto& a,uint16_t b){return a.code<b;});
  return c!=std::end(chars) && c->code==code?c->text:"";
}
const char* ds_species(int id,DsGame game){if(id>0)if(const char* s=cart_line(game,&DsNameLines::species,id))return s;if(const auto* b=ds_boundless(game))return own_line(b->species,id);if(const auto* x3=ds_external_for(game))return x3->species(id);return ds_unova(game)?name(pd_ds_data::unovaSpecies,id):name(pd_ds_data::species,id);}
const char* ds_move(int id,DsGame game){if(id>0)if(const char* s=cart_line(game,&DsNameLines::moves,id))return s;if(const auto* b=ds_boundless(game))return own_line(b->moves,id);if(const auto* x3=ds_external_for(game))return x3->move(id);return ds_unova(game)?name(pd_ds_data::unovaMoves,id):name(pd_ds_data::moves,id);}
const char* ds_item(int id,DsGame game){
  if(id>0)if(const char* s=cart_line(game,&DsNameLines::items,id))return s;
  if(const auto* b=ds_boundless(game))return own_line(b->items,id);
  if(const auto* x3=ds_external_for(game))return x3->item(id);
  using namespace pd_ds_data;
  if(game==DsGame::Johto)return name(johtoItems,id);
  if(ds_unova_sequel(game)&&id>=0&&size_t(id)<std::size(sequelItems)&&*sequelItems[id])return sequelItems[id];
  return ds_unova(game)?name(unovaItems,id):name(items,id);
}
const char* ds_place(int id,DsGame game){
  if(id>=0 && size_t(id)<std::size(pd_ds_data::diamondPlaceIds) && ds_diamond_pearl(game))
    if(const char* s=cart_line(game,&DsNameLines::places,pd_ds_data::diamondPlaceIds[id]))return s;
  return ds_place_english(id,game);
}
const char* ds_place_english(int id,DsGame game){
  if(const auto* b=ds_boundless(game))return own_line(b->places,id);
  if(const auto* x3=ds_external_for(game))return x3->place(id);
  using namespace pd_ds_data;
  if(game==DsGame::Johto)return name(johtoPlaces,id);
  if(ds_unova_sequel(game))return name(sequelPlaces,id);
  if(ds_diamond_pearl(game))return name(diamondPlaces,id);
  return ds_unova(game)?name(unovaPlaces,id):name(places,id);
}

const char* ds_nature(int id){return name(pd_ds_data::natures,id);}
const char* ds_status(const DsMon& m){
  if(m.hp==0)return "FAINTED";
  if(m.status&7)return "SLEEP";
  if(m.status&0x88)return "POISON";
  if(m.status&0x10)return "BURN";
  if(m.status&0x20)return "FREEZE";
  if(m.status&0x40)return "PARALYSIS";
  return "OK";
}

int ds_move_type(int id,DsGame game){
  if(const auto* b=ds_boundless(game))return id>0&&size_t(id)<b->records.size()?b->records[id].type:-1;
  if(const auto* x3=ds_external_for(game))return x3->move_type(id);
  using namespace pd_ds_data;
  if(ds_unova(game))return id>0&&size_t(id)<std::size(unovaTypes)?unovaTypes[id]:-1;
  return id>0&&size_t(id)<std::size(moveMeta)?moveMeta[id][0]:-1;
}
int ds_move_power(int id,DsGame game){
  if(const auto* b=ds_boundless(game))return id>0&&size_t(id)<b->records.size()?b->records[id].power:0;
  if(const auto* x3=ds_external_for(game))return x3->move_power(id);
  using namespace pd_ds_data;
  if(ds_unova(game))return id>0 && size_t(id)<std::size(unovaPower)?unovaPower[id]:0;
  return id>0 && size_t(id)<std::size(moveMeta)?moveMeta[id][1]:0;
}
int ds_species_type(int id,int slot,DsGame game){
  using namespace pd_ds_data;
  if(id<1||slot<0||slot>1)return -1;
  if(const auto* b=ds_boundless(game))return size_t(id)<b->types.size()?b->types[id][slot]:-1;
  if(const auto* x3=ds_external_for(game))return x3->species_type(id,slot);
  if(ds_unova(game))return size_t(id)<std::size(unovaSpeciesTypes)?unovaSpeciesTypes[id][slot]:-1;
  return size_t(id)<std::size(speciesTypes)?speciesTypes[id][slot]:-1;
}

DsRepelResult ds_use_repel(const uint8_t* bytes,size_t size,DsGame game,int item,
                         void (*write8)(uint32_t,uint8_t),bool topUp){
  using namespace pd_ds_data;
  using R=DsRepelResult;
  const int steps=item==79?100:item==76?200:item==77?250:0;
  if(!steps||!write8||game==DsGame::Unsupported)return R::NotAvailable;
  const Ram ram{bytes,size};
  uint32_t bag=0,counter=0;
  int slots=0;
  if(ds_unova(game)){
    const uint32_t save=unova_save(ram,game);
    if(!ram.at(save,ds_unova_sequel(game)?0x26000:0x24000))return R::NotAvailable;
    bag=save+unova_bagOff;counter=save+(ds_unova_sequel(game)?0x2192d:unova_repelStepsOff);
    slots=unovaPockets[0];
  }else{
    if(ds_diamond_pearl(game))return R::NotAvailable; // their counter was never found
    const bool johto=game==DsGame::Johto;
    const uint32_t save=ram.word(port?port->saveData:johto?johto_saveDataPtr:saveDataPtr);
    if(save<0x02000000||save>=0x023e0000)return R::NotAvailable;
    const uint32_t body=save+(johto?johto_bodyOff:bodyOff);
    bag=body+(johto?johto_bagOff:bagOff);counter=body+(johto?johto_repelStepsOff:repelStepsOff);
    slots=johto?johtoPockets[0]:pockets[0];
  }
  const auto* items=ram.at(bag,slots*4);
  const auto* active=ram.at(counter,1);
  if(!items||!active)return R::NotAvailable;
  const unsigned activeSteps=*active;
  if(activeSteps && !topUp)return R::StillActive;
  if(topUp && (activeSteps<1 || activeSteps>20))return R::StillActive;
  // Validate both ranges before touching RAM, then complete the update between emulation frames.
  for(int i=0;i<slots;++i){
    if(u16(items+i*4)!=item||!u16(items+i*4+2))continue;
    const unsigned left=u16(items+i*4+2)-1;
    if(left){
      write8(bag+i*4+2,left&255);
      write8(bag+i*4+3,left>>8);
    }else{
      for(int j=i*4;j<(slots-1)*4;++j)write8(bag+j,items[j+4]);
      for(int j=(slots-1)*4;j<slots*4;++j)write8(bag+j,0);
    }
    write8(counter,topUp?uint8_t(std::min(255u,activeSteps+unsigned(steps))):uint8_t(steps));
    return R::Used;
  }
  return R::NoneLeft;
}
