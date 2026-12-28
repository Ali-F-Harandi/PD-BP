// GPL-3.0. The running DS cart's AREA maps (3ds/core/pd_area_ds.h) over its file, for the companion's MAP tab and the HUD.
#pragma once
#include "companion.h"
#include "map_view.h"
#include <memory>
#include <string>
extern "C" {
#include "pd_area_ds.h"
#include "pd_ui.h"
}

struct DsAreaCart {
  // The cart at [path] when the companion reads its game and its maps read; null otherwise. The file stays open and is only read.
  static std::shared_ptr<DsAreaCart> open(const char* path,DsGame game);
  ~DsAreaCart();
  DsAreaCart(const DsAreaCart&)=delete;
  DsAreaCart& operator=(const DsAreaCart&)=delete;
  // Where the player is, and their head, as the shared pages take them.
  void follow(const DsCompanion&,const DsMapArt&);
  pd_area_lent lent{};
  pd_snapshot at{};
private:
  DsAreaCart()=default;
  FILE* file=nullptr;
  DsGame game=DsGame::Unsupported;
  std::vector<pd_area_ds_item> items;
  std::vector<uint32_t> head;
  const std::vector<uint32_t>* headOf=nullptr;
};
