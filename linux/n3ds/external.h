// GPL-3.0. A 3DS cart (cart.h) behind the DS companion's pages (linux/dsperate/external.h).
#pragma once
#include "cart.h"
#include "reader.h"
#include "../dsperate/external.h"

class N3dsExternal final : public DsExternal {
public:
    explicit N3dsExternal(N3dsCart& cart);
    ~N3dsExternal() override;
    // The save's language changed (the names did), or the island on show (Sun / Moon).
    void refresh();
    int island = 0;        // Sun / Moon: the picture on show, 1..4
    float islandX = -1, islandY = -1; // the player on it, -1 = not there
    bool champion = false;
    DsDexArt dex_art() const;
    DsMapArt map_art() const;

    const char* key() const override;
    const char* title() const override;
    const char* species(int id) const override { return cart.species(id); }
    const char* move(int id) const override { return cart.move(id); }
    const char* item(int id) const override { return cart.item(id); }
    const char* ability(int id) const override { return cart.ability(id); }
    const char* place(int map) const override;
    int move_type(int id) const override { const auto* m = cart.move_data(id); return m ? m->type : -1; }
    int move_power(int id) const override { const auto* m = cart.move_data(id); return m ? m->power : 0; }
    int species_type(int id, int slot) const override { const auto* r = cart.personal(id); return r ? slot ? r->type2 : r->type1 : -1; }
    int egg_icon() const override { return cart.egg_icon(); }
    int advice(const DsMon& mon, int move, int* forget) const override;
    std::vector<std::pair<std::string, int>> bag_machines(const DsCompanion& s, const DsMon& mon) const override;
    std::vector<std::string> dex_facts(int species) const override;
    bool hints = true; // BATTLE HINTS: the advice follows it
    int look() const override { return std::clamp(int(cart.title) - 1, 0, 7); }
    DsMapPosition map_max() const override;
    const char* map_label(int x, int y) const override;
    std::vector<DsMapPlace> map_places() const override;
    DsMapPosition map_position(const DsCompanion&) const override;
    DsDexPage dex_page(int species) const override;
    std::vector<DsDexMove> level_moves(int species) const override;
    std::vector<DsDexEvolution> evolutions(int species) const override;
    std::string requirement(const DsDexEvolution&) const override;
    DsGuideHere here(int map) const override;
    std::vector<DsGuideSpot> spots(int species) const override;
    const char* method(int id) const override;
    bool has_bosses() const override { return cart.has_bosses(); }
    std::vector<GuideRow> bosses(const DsCompanion&) const override;
    int level_cap(const DsCompanion&) const override;

private:
    struct Spot { std::string name; float x, y, w, h; };
    const N3dsPicture* picture() const;
    N3dsCart& cart;
    std::vector<std::vector<DsGuideEncounter>> wild; // by zone
    std::vector<const char*> methods;
    std::vector<std::pair<int, const N3dsEvolution*>> links; // from, and its evolution (DsDexEvolution.param)
    std::vector<Spot> places;
};
