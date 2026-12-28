// GPL-3.0. The running DS cart's AREA maps, read from its own file.
#include "area_cart.h"
#include "guide_view.h"
#include <algorithm>
#include <cstdio>
extern "C" {
#include "pd_map.h"
}

std::shared_ptr<DsAreaCart> DsAreaCart::open(const char* path,DsGame game){
  if(!path || game==DsGame::Unsupported || game==DsGame::N3ds)return nullptr;
  std::shared_ptr<DsAreaCart> cart(new DsAreaCart);
  cart->file=std::fopen(path,"rb");
  if(!cart->file)return nullptr;
  auto* maps=pd_area_ds_open([](void* ctx,uint32_t off,void* buf,size_t len)->size_t{
    auto* f=static_cast<FILE*>(ctx);
    return std::fseek(f,long(off),SEEK_SET)?0:std::fread(buf,1,len,f);
  },cart->file);
  if(!maps)return nullptr;
  static unsigned opened=0;
  cart->game=game;
  cart->items=ds_guide_area_items(game);
  auto& tables=cart->lent.tables;
  tables.ds=maps;
  tables.dsItems=cart->items.data();
  tables.dsItemCount=int(cart->items.size());
  tables.dsId=++opened;
  cart->lent.ctx=cart.get();
  cart->lent.place=[](void* ctx,int map){return ds_place(map,static_cast<DsAreaCart*>(ctx)->game);};
  cart->lent.item=[](void* ctx,int item){return ds_item(item,static_cast<DsAreaCart*>(ctx)->game);};
  return cart;
}

DsAreaCart::~DsAreaCart(){
  pd_area_ds_close(lent.tables.ds);
  if(file)std::fclose(file);
}

void DsAreaCart::follow(const DsCompanion& s,const DsMapArt& art){
  at.valid=s.valid;
  at.posOk=s.valid && s.tileX>=0 && s.tileY>=0;
  at.mapGroup=0;at.mapNum=s.map;
  at.x=s.tileX;at.y=s.tileY;
  at.gender=s.playerGender;
  at.flagsOk=!s.eventFlags.empty() && s.eventFlags.size()<=sizeof at.flags;
  if(at.flagsOk)std::copy(s.eventFlags.begin(),s.eventFlags.end(),at.flags);
  int size=0;
  const auto* pixels=ds_map_head(s,art,&size);
  if(pixels!=headOf){
    headOf=pixels;
    head.clear();
    if(pixels)for(const uint32_t p:*pixels)head.push_back(p>>24?p&0xffffff:PD_MAP_CLEAR);
  }
  lent.head=head.empty()?nullptr:head.data();
  lent.headSize=size;
}
