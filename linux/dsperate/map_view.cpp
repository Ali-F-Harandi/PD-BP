// GPL-3.0. Reuse app-owned map data and cartridge artwork across the Map and HUD.
#include "map_view.h"
#include "data_gen.h"
#include "companion_style.h"
#include "external.h"
#include <string_view>
#include <algorithm>
extern "C" {
#include "pd_ui.h"
}

namespace {
bool has_art(const DsMapArt& art){
  return art.width>0&&art.height>0&&art.background.size()==size_t(art.width)*art.height;
}
struct MapHead {
  const std::vector<uint32_t>* pixels=nullptr;
  int size=0;
};
MapHead head(const DsCompanion& s,const DsMapArt& art){
  if(ds_external_for(s.game)){ // the cart's own pin, whatever its size (Sun / Moon's isn't a picture: none)
    const size_t i=s.playerGender==1&&art.heads.size()>1?1:0;
    if(i>=art.heads.size()||art.heads[i].empty())return {};
    int side=1;while(size_t(side)*side<art.heads[i].size())++side;
    return {&art.heads[i],side};
  }
  const bool unova=ds_unova(s.game);
  const unsigned index=unova?0:s.playerGender==1?1:0;
  return index<art.heads.size()?MapHead{&art.heads[index],unova?48:16}:MapHead{};
}
const char* map_label(const DsCompanion& s,int x,int y){
  if(const auto* x3=ds_external_for(s.game))return x3->map_label(x,y);
  using namespace pd_ds_data;
  if(ds_sinnoh(s.game))return ds_map_name(ds_map_section(x,y),s.game);
  if(s.game==DsGame::Johto&&x>=0&&x<47&&y>=0&&y<20){
    const unsigned id=pgGrid[y*47+x];
    return id<std::size(pgPlaces)?pgPlaces[id]:"";
  }
  if(ds_unova(s.game)){
    const auto points=ds_map_points(s.game);
    for(size_t i=0;i<points.count;++i)
      if(const int* p=points.row(i);p[2]/8==x&&p[3]/8==y)return ds_place(p[0],s.game);
  }
  return "";
}
void map_head(pd_canvas* c,const DsCompanion& s,const DsMapArt& art,int x,int y){
  const auto sprite=head(s,art);
  if(!sprite.pixels)return;
  for(int row=0;row<sprite.size;++row)for(int col=0;col<sprite.size;++col){
    const auto p=(*sprite.pixels)[row*sprite.size+col];
    if(p>>24)pd_fill(c,x-sprite.size/2+col,y-sprite.size/2+row,1,1,p&0xffffff);
  }
}
}

const std::vector<uint32_t>* ds_map_head(const DsCompanion& s,const DsMapArt& art,int* size){
  const auto h=head(s,art);
  *size=h.size;
  return h.pixels && h.pixels->size()==size_t(h.size)*h.size?h.pixels:nullptr;
}

int ds_map_place(DsGame game,int x,int y){
  if(x<0 || y<0)return -1;
  if(ds_sinnoh(game))return ds_map_section(x,y);
  if(ds_unova(game)){
    const auto points=ds_map_points(game);
    for(size_t i=0;i<points.count;++i)if(const int* p=points.row(i);p[2]/8==x && p[3]/8==y)return p[1];
  }
  return -1;
}

DsMapPosition ds_map_cursor_max(DsGame game){
  if(const auto* x3=ds_external_for(game))return x3->map_max();
  if(game==DsGame::Johto)return {46,19};
  if(ds_unova(game))return {game==DsGame::Boundless?63:31,20};
  return {29,29};
}

std::vector<DsMapPlace> ds_map_places(const DsCompanion& s){
  if(const auto* x3=ds_external_for(s.game))return x3->map_places();
  std::vector<DsMapPlace> places;
  const auto bounds=ds_map_cursor_max(s.game);
  for(int y=0;y<=bounds.y;++y)for(int x=0;x<=bounds.x;++x){
    const std::string_view name=map_label(s,x,y);
    if(name.empty())continue;
    const auto same=[&](const DsMapPlace& place){return name==place.name;};
    if(std::none_of(places.begin(),places.end(),same))places.push_back({{x,y},name.data()});
  }
  std::sort(places.begin(),places.end(),[](const auto& a,const auto& b){
    return std::string_view(a.name)<std::string_view(b.name);
  });
  return places;
}

DsMapPosition ds_map_position(const DsCompanion& s){
  if(const auto* x3=ds_external_for(s.game))return x3->map_position(s);
  using namespace pd_ds_data;
  if(s.mapX<0||s.mapY<0)return {};
  if(ds_sinnoh(s.game))return {int(mapOriginX)+s.mapX*int(mapTile)+3,int(mapOriginY)+s.mapY*int(mapTile)+3};
  if(ds_unova(s.game)){
    const int* p=ds_map_points(s.game).of_zone(s.map);
    return p?DsMapPosition{p[2],p[3]}:DsMapPosition{};
  }
  return {s.mapX*8+4,s.mapY*8+4};
}

// [region]: the other half of a map drawn half at a time, null for a map drawn whole.
// [area]: AREA MAP in a row of its own under them.
static void map_actions(pd_canvas* c,pd_map_viewport view,int selected,std::vector<ds_touch_hit>* hits,const char* region,bool area){
  const char* labels[]={"PLACES","ME",region,"AREA MAP"};
  const int ids[]={DS_HIT_MAP_PLACES,DS_HIT_MAP_ME,DS_HIT_MAP_REGION,DS_HIT_MAP_AREA};
  const int last=region?2:1;
  int right=view.x+view.w-4;
  if(selected>last)selected=3;
  for(int i=area?3:last;i>=0;i=i==3?last:i-1){
    const int y=view.y+(i==3?46:20);
    const int w=pd_text_width(labels[i])+16,x=(i==3?view.x+view.w-4:right)-w;
    if(i!=3)right=x-4;
    pd_title_box(c,x,y,w,22,selected==i?PD_ROW_SELECTED:PD_TITLE_FILL);
    if(selected==i)pd_fill(c,x+3,y+18,w-6,2,PD_VALUE);
    pd_text(c,x+8,pd_text_y(y,22),labels[i],selected==i?PD_VALUE:PD_TITLE_TEXT,PD_TITLE_SHADOW);
    ds_touch_add(hits,x,y,w,22,ids[i]);
  }
}

DsMapPosition ds_map_cell_at(DsGame game,const DsMapArt& art,DsMapViewport view,int x,int y){
  if(view.w<=0||view.h<=0||art.width<=0||art.height<=0)return {};
  int tile=8,originX=0,originY=0;
  if(ds_sinnoh(game)){tile=int(pd_ds_data::mapTile);originX=int(pd_ds_data::mapOriginX);originY=int(pd_ds_data::mapOriginY);}
  const int px=view.left+(x-view.x)*(view.width?view.width:art.width)/view.w, py=(y-view.y)*art.height/view.h;
  const auto bounds=ds_map_cursor_max(game);
  DsMapPosition cell;
  cell.x=std::clamp((px-originX)/tile,0,bounds.x);
  cell.y=std::clamp((py-originY)/tile,0,bounds.y);
  return cell;
}

DsMapViewport ds_map_view(pd_canvas* c,const DsCompanion& s,const DsMapArt& art,int mapX,int mapY,int action,
                            std::vector<ds_touch_hit>* hits,bool area){
  ds_companion_backdrop(c,s.game,PD_TAB_MAP);
  if(!has_art(art)){pd_ui_map_view(c,nullptr);return {};}
  auto pixels=art.background;
  pd_canvas page;pd_canvas_init(&page,art.width,art.height,pixels.data());
  const auto player=ds_map_position(s);
  if(player.x>=0&&player.y>=0)map_head(&page,s,art,player.x,player.y);
  const char* label=map_label(s,mapX,mapY);
  if(!*label&&mapX==s.mapX&&mapY==s.mapY)label=ds_place(s.map,s.game);
  const bool sinnoh=ds_sinnoh(s.game);
  const int tile=sinnoh?pd_ds_data::mapTile:8;
  const int x=mapX<0?-1:mapX*tile+(sinnoh?int(pd_ds_data::mapOriginX):0);
  const int y=mapY<0?-1:mapY*tile+(sinnoh?int(pd_ds_data::mapOriginY):0);
  if(ds_external_look(s.game)>=0&&x>=0&&y>=0){ // a 3DS game's: the companion's own, four white corners round the cell
    const bool me=mapX==s.mapX&&mapY==s.mapY&&player.x>=0;
    const int cx=me?player.x:x+tile/2,cy=me?player.y:y+tile/2,half=me?13:8;
    for(int pass=0;pass<2;++pass)for(int sy=-1;sy<=1;sy+=2)for(int sx=-1;sx<=1;sx+=2){
      const int px=cx+sx*half,py=cy+sy*half,grow=pass?0:1;
      const uint32_t ink=pass?0xFFFFFF:0x303030;
      pd_fill(&page,std::min(px,px-sx*4)-grow,py-grow,5+2*grow,2+2*grow,ink);
      pd_fill(&page,px-grow,std::min(py,py-sy*4)-grow,2+2*grow,5+2*grow,ink);
    }
  }else if(!art.cursor.empty()&&x>=0&&y>=0){
    const int side=ds_unova(s.game)?32:16;
    const int cx=mapX==s.mapX&&mapY==s.mapY&&player.x>=0?player.x:x+tile/2;
    const int cy=mapX==s.mapX&&mapY==s.mapY&&player.y>=0?player.y:y+tile/2;
    for(int row=0;row<side;++row)for(int col=0;col<side;++col){
      const auto p=art.cursor[row*side+col];
      if(p>>24)pd_fill(&page,cx-side/2+col,cy-side/2+row,1,1,p&0xffffff);
    }
  }
  // Boundless Black 2's Unova and Johto side by side don't fit small: the half the cursor is in, as its own Town Map scrolls.
  const int half=art.width/2;
  const bool halves=s.game==DsGame::Boundless&&c->w<art.width+16;
  const int left=halves&&mapX*tile>=half?half:0,width=halves?half:art.width;
  if(halves){
    for(int row=0;row<art.height;++row)
      std::copy_n(pixels.begin()+ptrdiff_t(row)*art.width+left,half,pixels.begin()+ptrdiff_t(row)*half);
  }
  pd_map_source source{pixels.data(),width,art.height,*label?label:"No location",
    art.cursor.empty()?x-left:-1,art.cursor.empty()?y:-1,tile,tile};
  const DsMapViewport view{pd_ui_map_view(c,&source),left,width};
  ds_touch_add(hits,view.x,view.y,view.w,view.h,DS_HIT_MAP);
  map_actions(c,view,action,hits,halves?left?"UNOVA":"JOHTO":nullptr,area);
  return view;
}

void ds_draw_minimap(pd_canvas* c,const DsCompanion& s,const DsMapArt& art,int x,int y,int w,int h){
  const auto player=ds_map_position(s);
  if(!has_art(art)||player.x<0||player.y<0)return;
  w=std::min(w,art.width);h=std::min(h,art.height);
  const int left=std::clamp(player.x-w/2,0,art.width-w);
  const int top=std::clamp(player.y-h/2,0,art.height-h);
  for(int row=0;row<h;++row)for(int col=0;col<w;++col)
    pd_fill(c,x+col,y+row,1,1,art.background[(top+row)*art.width+left+col]&0xffffff);
  pd_clip(c,x,y,w,h);
  map_head(c,s,art,x+player.x-left,y+player.y-top);
  pd_unclip(c);
}
