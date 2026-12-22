// GPL-3.0. See boundless.h; the app's NdsArt.readBoundless in C++, keep in sync.
#include "boundless.h"
#include <algorithm>
#include <cstring>
#include <memory>
#include <stdexcept>
#include "cart.h"
#include "data_gen.h"
#include "pk_nds_field.h"
#include "pk_nds_itcm_image.h"

namespace {
using Bytes=std::vector<uint8_t>;
std::unique_ptr<DsBoundless> loaded;

unsigned u16(const Bytes& b,size_t p){return b.at(p)|unsigned(b.at(p+1))<<8;}
uint32_t u32(const Bytes& b,size_t p){return u16(b,p)|uint32_t(u16(b,p+2))<<16;}
uint32_t crc32(const uint8_t* p,size_t n){
  uint32_t crc=~0u;
  while(n--){
    crc^=*p++;
    for(int k=0;k<8;++k)crc=crc>>1^(0xEDB88320u&-(crc&1));
  }
  return ~crc;
}
int portable(int type){return type>=9?type+1:type;}

// BoundlessBlack2.buildOf: the header's ARM9 offset and size, then the CRC32 of those bytes from the row's own start.
const PkNdsBoundlessBuild* build_of(const Bytes& rom){
  if(!pk_nds_boundless_black2(rom.data(),uint32_t(rom.size())))return nullptr;
  const uint32_t offset=u32(rom,0x20),size=u32(rom,0x2c);
  if(offset>rom.size() || size>rom.size()-offset)return nullptr;
  for(const auto& b:PK_NDS_BOUNDLESS_BUILDS)
    if(b.arm9Offset==offset && b.arm9Size==size && b.crcFrom<size &&
       crc32(rom.data()+offset+b.crcFrom,size-b.crcFrom)==b.arm9Crc)return &b;
  return nullptr;
}

// NdsArt.boundlessForms: a species' record has its first form's record at +0x1C, the place of that one's picture at +0x1E and
// how many forms there are at +0x20. The added forms' pictures are in a table of the added code, the same in every build
// (BoundlessBlack2.formPictures); retail's go by Black 2's own rule. No table, no forms: each shows as its species.
constexpr int FORM_ROWS=307,FORM_ROW=14,FORM_ROWS_BEFORE=0x148a,FORM_FRONTS=22585,FORM_ICONS=2262;
void read_forms(const Bytes& arm9,const Bytes& personal,DsBoundless& out){
  if(out.build->newSpecies<FORM_ROWS_BEFORE)return;
  const size_t at=out.build->newSpecies-FORM_ROWS_BEFORE;
  if(at+FORM_ROWS*FORM_ROW>arm9.size())return;
  std::array<std::array<int,4>,FORM_ROWS> rows; // species, form, icon, palette
  for(int i=0;i<FORM_ROWS;++i){
    const size_t row=at+size_t(i)*FORM_ROW;
    const int icon=int(u16(arm9,row+6)),bank=int(u16(arm9,row+8));
    if(int(u16(arm9,row+4))!=FORM_FRONTS+i*20 || icon!=FORM_ICONS+i*2 || bank>2)return;
    rows[i]={int(u16(arm9,row)),int(u16(arm9,row+2)),(icon-8)/2,bank};
  }
  for(int species=1;species<=DS_BOUNDLESS_LAST;++species){
    if(!ds_boundless_species(species))continue;
    const auto record=ds_cart::member(personal,species);
    if(record.size()<0x38)continue;
    const int first=int(u16(record,0x1c)),sprite=int(u16(record,0x1e)),count=record[0x20];
    for(int form=1;first && form<count;++form){
      const int id=first+form-1;
      if(id<=650 || id>DS_BOUNDLESS_LAST_FORM || ds_boundless_species(id))continue;
      const auto own=ds_cart::member(personal,id);
      if(own.size()!=record.size() || own[6]>17 || own[7]>17)continue;
      const bool added=species>=DS_BOUNDLESS_FIRST;
      DsBoundlessForm entry{id,species,form,ds_boundless_icon(species),
        added?out.iconBanks[species-DS_BOUNDLESS_FIRST]:pd_ds_data::sequelIconPalettes[species]&15};
      const auto row=std::find_if(rows.begin(),rows.end(),[&](const auto& r){return r[0]==species && r[1]==form;});
      const size_t bank=size_t(684+sprite+form+2);
      if(row!=rows.end()){entry.icon=(*row)[2];entry.bank=(*row)[3];}
      else if(sprite && !added && bank<std::size(pd_ds_data::sequelIconPalettes)){
        entry.icon=int(bank)-2;entry.bank=pd_ds_data::sequelIconPalettes[bank]&15;
      }
      out.forms.push_back(entry);
      out.types[id]={portable(own[6]),portable(own[7])};
      out.species[id]=out.species[species];
    }
  }
}

std::unique_ptr<DsBoundless> read(const Bytes& rom){
  const auto* build=build_of(rom);
  if(!build)return nullptr;
  try{
    auto out=std::make_unique<DsBoundless>();
    out->build=build;
    const Bytes arm9=pk_nds_arm9_image(rom.data(),rom.size());
    const size_t added=DS_BOUNDLESS_LAST-DS_BOUNDLESS_FIRST+1;
    if(arm9.size()<build->chart+out->chart.size() || arm9.size()<build->newSpecies+added*2)return nullptr;
    std::copy_n(arm9.begin()+build->chart,out->chart.size(),out->chart.begin());
    for(size_t i=0;i<added;++i)out->iconBanks.push_back(uint8_t(u16(arm9,build->newSpecies+i*2)>>14));

    // NameBanks' Black 2 numbers.
    const auto text=ds_cart::file(rom,"/a/0/0/2");
    const auto lines=[&](int bank,int last){return ds_cart::gen5_text(ds_cart::member(text,bank),last);};
    out->species=lines(90,DS_BOUNDLESS_LAST);
    out->moves=lines(403,2047);
    out->items=lines(64,4095);
    out->abilities=lines(374,1023);
    out->records=ds_move_records(rom,DsGame::Black2,true);
    if(out->species.size()<=DS_BOUNDLESS_LAST || out->moves.size()<=559 || out->items.size()<=638 ||
       out->abilities.size()<=164 || out->records.empty())return nullptr;

    const auto personal=ds_cart::file(rom,"/a/0/1/6");
    out->types.assign(DS_BOUNDLESS_LAST_FORM+1,{-1,-1});
    out->species.resize(DS_BOUNDLESS_LAST_FORM+1);
    for(int id=1;id<=DS_BOUNDLESS_LAST;++id){
      if(!ds_boundless_species(id))continue;
      const auto record=ds_cart::member(personal,id);
      if(record.size()<8 || record[6]>17 || record[7]>17)return nullptr;
      out->types[id]={portable(record[6]),portable(record[7])};
    }
    read_forms(arm9,personal,*out);

    // The zone table's 48-byte records: the place's name line, nine bits of the word at +0x1A (the game has more than
    // 255 places), and the wild set at +0x14 (NdsArt.hackTables), whose first eight bytes a season are the rates.
    const auto zones=ds_cart::member(ds_cart::file(rom,"/a/0/1/2"),0);
    const auto names=lines(109,511);
    const auto sets=ds_cart::file(rom,"/a/1/2/7");
    const unsigned setCount=ds_cart::members(sets);
    for(size_t zone=0;zone<zones.size()/48;++zone){
      const unsigned line=u16(zones,zone*48+0x1a)&0x1ff,set=u16(zones,zone*48+0x14)&0x1fff;
      out->places.push_back(line<names.size()?names[line]:"");
      if(set>=setCount)continue;
      const auto wild=ds_cart::member(sets,set);
      if(wild.size()<0xe8)continue;
      for(int season=0;season<4;++season){
        const size_t at=wild.size()>=0xe8*4?season*0xe8:0;
        auto& rates=out->wildRates[season];
        rates.push_back(int32_t(zone));
        rates.push_back(int32_t(u32(wild,at)));
        rates.push_back(int32_t(u32(wild,at+4)&0xffffff));
      }
    }
    return out;
  }catch(const std::exception&){return nullptr;}
}
}

DsGame ds_companion_cart(const char* digest,const std::vector<uint8_t>& rom){
  loaded.reset();
  const DsGame game=ds_companion_game(digest);
  if(game!=DsGame::Unsupported || rom.size()<0x200)return game;
  loaded=read(rom);
  return loaded?DsGame::Boundless:DsGame::Unsupported;
}
const DsBoundless* ds_boundless(DsGame game){return game==DsGame::Boundless?loaded.get():nullptr;}
bool ds_boundless_species(int id){return (id>=1 && id<=649) || (id>=DS_BOUNDLESS_FIRST && id<=DS_BOUNDLESS_LAST);}
int ds_boundless_form(const DsBoundless& cart,int species,int form){
  if(form)for(const auto& f:cart.forms)if(f.species==species && f.form==form)return f.id;
  return species;
}
int ds_boundless_base(const DsBoundless& cart,int id){
  if(!ds_boundless_species(id))for(const auto& f:cart.forms)if(f.id==id)return f.species;
  return id;
}
int ds_boundless_icon(int species){return species>=DS_BOUNDLESS_FIRST?species+41:species;}
std::vector<DsMoveRecord> ds_companion_moves(const std::vector<uint8_t>& rom,DsGame game){
  const auto* b=ds_boundless(game);
  return b?b->records:ds_move_records(rom,game);
}
std::vector<std::string> ds_companion_abilities(const std::vector<uint8_t>& rom,DsGame game){
  const auto* b=ds_boundless(game);
  return b?b->abilities:ds_ability_names(rom,game);
}
