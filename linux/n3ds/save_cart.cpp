// GPL-3.0. save_cart.h: what the save tools need from a 3DS cart, out of N3dsCart and into C.
#include "cart.h"
#include "save_cart.h"
#include <algorithm>
#include <cstdlib>
#include <cstring>
#include <new>

template <class T> static T* room(size_t n)
{
    T* p = static_cast<T*>(std::calloc(std::max<size_t>(n, 1), sizeof(T)));
    if (!p) throw std::bad_alloc();
    return p;
}

static void names(const std::vector<std::string>& from, pd_ctr_names& to)
{
    size_t bytes = 0;
    for (const auto& s : from) bytes += s.size() + 1;
    to.text = room<char>(bytes);
    to.at = room<uint32_t>(from.size());
    size_t at = 0;
    for (size_t i = 0; i < from.size(); ++i) {
        to.at[i] = uint32_t(at);
        std::memcpy(to.text + at, from[i].c_str(), from[i].size() + 1);
        at += from[i].size() + 1;
    }
    to.count = int(from.size());
}

static bool fill(const N3dsCart& cart, pd_ctr_cart& c)
{
    names(cart.species_lines(), c.species);
    names(cart.move_lines(), c.moves);
    names(cart.item_lines(), c.items);
    names(cart.ability_lines(), c.abilities);
    const size_t records = cart.records.size();
    c.personal = room<pd_ctr_personal>(records);
    for (size_t i = 0; i < records; ++i) {
        const N3dsPersonal& r = cart.records[i];
        pd_ctr_personal& p = c.personal[i];
        for (size_t k = 0; k < 6; ++k) p.stats[k] = uint8_t(r.stats[k]);
        for (size_t k = 0; k < 3; ++k) p.abilities[k] = uint8_t(r.abilities[k]);
        std::copy(r.machines.begin(), r.machines.end(), p.machines);
        p.genderRatio = uint8_t(r.genderRatio), p.growth = uint8_t(r.growth), p.friendship = uint8_t(r.friendship);
        p.formCount = uint8_t(r.formCount), p.formRecords = uint16_t(r.formStats);
    }
    // A list by record, one after another.
    size_t moves = 0, evolutions = 0;
    for (size_t i = 0; i < records; ++i) {
        moves += i < cart.levelUp.size() ? cart.levelUp[i].size() : 0;
        evolutions += i < cart.evolutions.size() ? cart.evolutions[i].size() : 0;
    }
    c.levelAt = room<uint32_t>(records + 1), c.evoAt = room<uint32_t>(records + 1);
    c.levelUp = room<pd_ctr_level_move>(moves), c.evolutions = room<pd_ctr_evolution>(evolutions);
    size_t m = 0, e = 0;
    for (size_t i = 0; i < records; ++i) {
        c.levelAt[i] = uint32_t(m), c.evoAt[i] = uint32_t(e);
        if (i < cart.levelUp.size()) for (const auto& l : cart.levelUp[i]) c.levelUp[m++] = {uint16_t(l.level), uint16_t(l.move)};
        if (i < cart.evolutions.size())
            for (const auto& v : cart.evolutions[i]) c.evolutions[e++] = {uint16_t(v.method), uint16_t(v.argument), uint16_t(v.species), int16_t(v.form)};
    }
    c.levelAt[records] = uint32_t(m), c.evoAt[records] = uint32_t(e);
    c.records = int(records);
    c.pp = room<uint8_t>(cart.moves.size());
    for (size_t i = 0; i < cart.moves.size(); ++i) c.pp[i] = uint8_t(cart.moves[i].pp);
    c.movePps = int(cart.moves.size());
    c.machineMoves = room<uint16_t>(cart.machines.size()), c.machineItems = room<uint16_t>(cart.machines.size());
    for (size_t i = 0; i < cart.machines.size(); ++i) c.machineMoves[i] = uint16_t(cart.machines[i]), c.machineItems[i] = uint16_t(N3dsCart::machine_item(int(i)));
    c.machines = int(cart.machines.size());
    c.pockets = room<int8_t>(cart.itemPockets.size());
    for (size_t i = 0; i < cart.itemPockets.size(); ++i) c.pockets[i] = int8_t(cart.itemPockets[i]);
    c.pocketCount = int(cart.itemPockets.size());
    c.forms = reinterpret_cast<uint16_t (*)[2]>(room<uint16_t>(cart.dexForms.size() * 2));
    for (size_t i = 0; i < cart.dexForms.size(); ++i) c.forms[i][0] = uint16_t(cart.dexForms[i].first), c.forms[i][1] = uint16_t(cart.dexForms[i].second);
    c.formRows = int(cart.dexForms.size());
    const auto icons = cart.species_icons();
    c.icons = reinterpret_cast<uint32_t (*)[1024]>(room<uint32_t>(icons.size() * 1024));
    c.hasIcon = room<uint8_t>(icons.size());
    for (size_t i = 0; i < icons.size(); ++i) {
        if (icons[i].size() != 1024) continue;
        std::copy(icons[i].begin(), icons[i].end(), c.icons[i]);
        c.hasIcon[i] = 1;
    }
    c.iconCount = int(icons.size());
    return pd_ctr_cart_ready(&c);
}

bool n3ds_save_cart(const char* path, int language, struct pd_ctr_cart* out)
{
    std::memset(out, 0, sizeof *out);
    try {
        N3dsCart cart;
        if (!cart.open(path, true) || !pd_ctr_kind_of(cart.titleId, &out->kind)) return false;
        if (language) cart.set_language(language);
        if (fill(cart, *out)) return true;
    } catch (const std::exception&) {
        // a cart cut short, or no memory: not read
    }
    pd_ctr_cart_free(out);
    return false;
}
