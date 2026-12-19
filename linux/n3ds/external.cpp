// GPL-3.0. See external.h. What the pages say follows N3dsCompanionData.kt.
#include "advice.h"
#include "external.h"
#include <algorithm>
#include <cmath>
#include <cstring>
#include <set>
extern "C" {
#include "pd_tables.h"
#include "pd_tr.h"
#include "pd_ui.h"
}

namespace {
constexpr int METHODS = 64; // ds_guide_method's numbers from here up are ours
constexpr int CELL = 8;
int type_pct(int atk, int def) { return n3ds_type_pct(atk, def, def); }
const N3dsCart* openCart = nullptr;
bool own_move(int id, int* accuracy, int* pp, int* priority, int* category)
{
    const N3dsMove* m = openCart ? openCart->move_data(id) : nullptr;
    if (!m) return false;
    *accuracy = m->accuracy > 100 ? 0 : m->accuracy; // 101: it never misses
    *pp = m->pp;
    *priority = m->priority;
    *category = m->category; // 0 status, 1 physical, 2 special, pd_move_category's own order
    return true;
}
const char* own_move_name(int id) { return openCart && openCart->move_data(id) ? openCart->move(id) : nullptr; }
bool own_move_kind(int id, int* type, int* power)
{
    const N3dsMove* m = openCart ? openCart->move_data(id) : nullptr;
    if (!m) return false;
    *type = m->type;
    *power = m->power;
    return true;
}
bool own_species_types(int id, int* type1, int* type2)
{
    const N3dsPersonal* r = openCart ? openCart->personal(id) : nullptr;
    if (!r) return false;
    *type1 = r->type1;
    *type2 = r->type2;
    return true;
}
const char* own_item(int id) { return openCart && id > 0 ? openCart->item(id) : nullptr; }
const struct pd_own_types TYPES {n3ds_type_names, 18, type_pct, own_move, own_move_name, own_move_kind, own_species_types, own_item};
}

N3dsExternal::N3dsExternal(N3dsCart& cart) : cart(cart)
{
    ds_external = this;
    openCart = &cart;
    pd_own_types = &TYPES;
    // The wild tables by zone, a species' slots in a method as one row (the app's wild()).
    wild.resize(cart.wilds.size());
    for (size_t zone = 0; zone < cart.wilds.size(); ++zone)
        for (const auto& t : cart.wilds[zone]) {
            auto m = std::find_if(methods.begin(), methods.end(), [&](const char* s) { return !std::strcmp(s, t.method); });
            if (m == methods.end()) m = methods.insert(methods.end(), t.method);
            const uint8_t method = uint8_t(METHODS + (m - methods.begin()));
            const size_t first = wild[zone].size();
            for (const auto& s : t.slots) {
                const int id = cart.shown_id(s.species, s.form < 30 ? s.form : 0); // 30 / 31 = any form
                auto e = std::find_if(wild[zone].begin() + long(first), wild[zone].end(), [&](const DsGuideEncounter& x) { return x.species == id; });
                if (e == wild[zone].end()) wild[zone].push_back({method, uint16_t(id), uint8_t(s.low), uint8_t(s.high), uint8_t(std::min(100, s.percent))});
                else { e->low = std::min(e->low, uint8_t(s.low)); e->high = std::max(e->high, uint8_t(s.high)); e->chance = uint8_t(std::min(100, e->chance + s.percent)); }
            }
        }
    for (size_t from = 1; from < cart.evolutions.size(); ++from)
        for (const auto& e : cart.evolutions[from]) links.push_back({int(from), &e});
    refresh();
}
N3dsExternal::~N3dsExternal() { if (ds_external == this) { ds_external = nullptr; pd_own_types = nullptr; openCart = nullptr; } }

void N3dsExternal::refresh()
{
    places.clear();
    if (cart.layout->family != N3dsFamily::SM) {
        for (const auto& [zone, s] : cart.spots) {
            const char* name = cart.place(zone);
            if (*name) places.push_back({name, s.x, s.y, s.w, s.h});
        }
        return;
    }
    // Sun / Moon: an island's outdoor zones' arrival points, a name once (its zones' points averaged: a route's ends).
    std::map<std::string, std::array<float, 3>> sum;
    for (size_t z = 0; z < cart.zoneIsland.size(); ++z) {
        if (cart.zoneIsland[z] != island || !cart.zoneOutdoor[z]) continue;
        const auto [x, y] = cart.zoneArrival[z];
        const char* name = cart.place(int(z));
        if (!*name || !(x >= 0 && x <= 256 && y >= 0 && y <= 256)) continue;
        auto& s = sum[name];
        s[0] += x; s[1] += y; s[2] += 1;
    }
    for (const auto& [name, s] : sum) places.push_back({name, s[0] / s[2], s[1] / s[2], 12, 12});
}

const char* N3dsExternal::key() const
{
    static const char* const names[] = {"3ds", "x", "y", "omegaruby", "alphasapphire", "sun", "moon", "ultrasun", "ultramoon"};
    if (cart.titleId == 0x000400000E4C3100ull) return "x-legacy";
    if (cart.titleId == 0x000400000E4C3200ull) return "y-legacy";
    return names[int(cart.title)];
}
const char* N3dsExternal::title() const
{
    static const char* const names[] = {"Pokémon", "Pokémon X", "Pokémon Y", "Pokémon Omega Ruby", "Pokémon Alpha Sapphire", "Pokémon Sun",
        "Pokémon Moon", "Pokémon Ultra Sun", "Pokémon Ultra Moon"};
    if (cart.titleId == 0x000400000E4C3100ull) return "Pokémon X Legacy";
    if (cart.titleId == 0x000400000E4C3200ull) return "Pokémon Y Legacy";
    return names[int(cart.title)];
}
const char* N3dsExternal::place(int map) const { const char* p = map >= 0 ? cart.place(map) : ""; return *p ? p : "?"; }

// ---- the map ------------------------------------------------------------------------------------------------------

const N3dsPicture* N3dsExternal::picture() const
{
    if (cart.layout->family != N3dsFamily::SM) return cart.mapPicture.w ? &cart.mapPicture : nullptr;
    const auto& p = cart.islands[size_t(island >= 1 && island <= 4 ? island - 1 : 0)];
    return p.w ? &p : nullptr;
}
DsMapArt N3dsExternal::map_art() const
{
    DsMapArt art;
    const auto* p = picture();
    if (!p) return art;
    art.width = p->w;
    art.height = p->h;
    // The islands are cut out of nothing: the game's sea behind them.
    art.background.resize(p->argb.size());
    for (size_t i = 0; i < p->argb.size(); ++i) art.background[i] = p->argb[i] >> 24 > 0x80 ? p->argb[i] | 0xFF000000u : 0xFF3A8FC8u;
    art.base = art.background;
    if (!cart.pin.argb.empty()) art.heads = {cart.pin.argb, cart.girlPin.argb.empty() ? cart.pin.argb : cart.girlPin.argb};
    else { // Sun / Moon's has no picture in the cart we know: a round marker of our own
        std::vector<uint32_t> dot(12 * 12, 0);
        for (int y = 0; y < 12; ++y) for (int x = 0; x < 12; ++x) {
            const float d = std::hypot(float(x) - 5.5f, float(y) - 5.5f);
            if (d < 5.8f) dot[size_t(y * 12 + x)] = d < 3.2f ? 0xFFE03838u : d < 4.6f ? 0xFFFFFFFFu : 0xFF303040u;
        }
        art.heads = {dot};
    }
    return art;
}
DsMapPosition N3dsExternal::map_max() const
{
    const auto* p = picture();
    return p ? DsMapPosition {p->w / CELL - 1, p->h / CELL - 1} : DsMapPosition {0, 0};
}
const char* N3dsExternal::map_label(int x, int y) const
{
    const float px = float(x * CELL + CELL / 2), py = float(y * CELL + CELL / 2);
    const Spot* best = nullptr;
    float near = 10.0f; // a tap this close counts
    for (const auto& s : places) {
        const float dx = std::max(0.0f, std::fabs(px - s.x) - s.w / 2), dy = std::max(0.0f, std::fabs(py - s.y) - s.h / 2);
        const float d = std::hypot(dx, dy) + std::hypot(px - s.x, py - s.y) / 100.0f; // inside two: the nearer middle
        if (d < near) { near = d; best = &s; }
    }
    return best ? best->name.c_str() : "";
}
std::vector<DsMapPlace> N3dsExternal::map_places() const
{
    std::vector<DsMapPlace> out;
    std::set<std::string_view> seen;
    for (const auto& s : places)
        if (seen.insert(s.name).second) out.push_back({{int(s.x) / CELL, int(s.y) / CELL}, s.name.c_str()});
    std::sort(out.begin(), out.end(), [](const auto& a, const auto& b) { return std::strcmp(a.name, b.name) < 0; });
    return out;
}
DsMapPosition N3dsExternal::map_position(const DsCompanion& s) const
{
    if (cart.layout->family == N3dsFamily::SM) return islandX >= 0 ? DsMapPosition {int(islandX), int(islandY)} : DsMapPosition {};
    const auto spot = cart.spots.find(s.map);
    return spot == cart.spots.end() ? DsMapPosition {} : DsMapPosition {int(spot->second.x), int(spot->second.y)};
}

// ---- the DEX ------------------------------------------------------------------------------------------------------

DsDexArt N3dsExternal::dex_art() const
{
    DsDexArt art;
    art.details.resize(cart.records.size());
    for (size_t id = 1; id < art.details.size(); ++id) {
        const auto& r = cart.records[id];
        auto& d = art.details[id];
        for (size_t i = 0; i < 6; ++i) d.stats[i] = uint8_t(r.stats[i]);
        d.heightDm = uint32_t((r.heightCm + 5) / 10);
        d.weightHg = uint32_t(r.weightHg);
        d.growth = r.growth;
        d.category = cart.category(cart.plain_id(int(id)));
        d.description = cart.dex_text(cart.plain_id(int(id)));
        // The abilities under the text, the hidden one last (there is no line for them in the shared page).
        std::string names;
        for (size_t i = 0; i < 3; ++i) {
            const int a = r.abilities[i];
            if (!a || (i && a == r.abilities[0])) continue;
            names += (names.empty() ? "" : " / ") + std::string(cart.ability(a));
        }
        if (!names.empty()) d.description += (d.description.empty() ? "" : " ") + std::string(pd_tr("ABILITY")) + ": " + names + ".";
        d.hasMachines = !cart.machines.empty();
    }
    return art;
}
int N3dsExternal::advice(const DsMon& mon, int move, int* forget) const
{
    if (!hints) return 0;
    const N3dsAdvice a = n3ds_advise(cart, mon, move);
    *forget = a.forget;
    return int(a.verdict);
}
std::vector<std::pair<std::string, int>> N3dsExternal::bag_machines(const DsCompanion& s, const DsMon& mon) const
{
    std::vector<std::pair<std::string, int>> out;
    const auto* r = cart.personal(mon.species);
    for (size_t i = 0; r && i < cart.machines.size() && i < 128; ++i) {
        const int item = N3dsCart::machine_item(int(i));
        if ((r->machines[i / 8] >> (i % 8) & 1) && std::any_of(s.bag.begin(), s.bag.end(), [&](const DsItem& it) { return it.id == item && it.count > 0; }))
            out.push_back({N3dsCart::machine_label(int(i)), cart.machines[i]});
    }
    return out;
}
std::vector<std::string> N3dsExternal::dex_facts(int species) const
{
    static const char* const GROUPS[] = {"", "MONSTER", "WATER 1", "BUG", "FLYING", "FIELD", "FAIRY", "GRASS", "HUMAN-LIKE",
        "WATER 3", "MINERAL", "AMORPHOUS", "WATER 2", "DITTO", "DRAGON", "UNDISCOVERED"};
    const N3dsPersonal* r = cart.personal(species);
    if (!r) return {};
    std::vector<std::string> out;
    const auto group = [](int g) { return std::string(g > 0 && g < int(std::size(GROUPS)) ? GROUPS[g] : ""); };
    std::string eggs = group(r->eggGroup1);
    if (r->eggGroup2 != r->eggGroup1 && !group(r->eggGroup2).empty()) eggs += (eggs.empty() ? "" : " / ") + group(r->eggGroup2);
    if (!eggs.empty()) out.push_back(std::string(pd_tr("EGG GROUP")) + "\t" + eggs);
    std::string gender;
    if (r->genderRatio == 255) gender = pd_tr("UNKNOWN");
    else if (r->genderRatio == 254) gender = "♀ 100%";
    else if (r->genderRatio == 0) gender = "♂ 100%";
    else { // every ratio is a multiple of 12.5%, kept as a share of 255
        const int female = int(std::lround(r->genderRatio * 100 / 255.0 / 12.5)) * 125;
        char text[48];
        std::snprintf(text, sizeof text, "♂ %g%%  ♀ %g%%", (1000 - female) / 10.0, female / 10.0);
        gender = text;
    }
    out.push_back(std::string(pd_tr("GENDER")) + "\t" + gender);
    out.push_back(std::string(pd_tr("CATCH RATE")) + "\t" + std::to_string(r->catchRate));
    return out;
}
DsDexPage N3dsExternal::dex_page(int species) const
{
    DsDexPage page;
    page.moves = level_moves(species);
    if (const auto* r = cart.personal(species))
        for (size_t i = 0; i < cart.machines.size() && i < 128; ++i) if (r->machines[i / 8] >> (i % 8) & 1) {
            const std::string label = N3dsCart::machine_label(int(i));
            page.machines.push_back({label[0] == 'H', std::atoi(label.c_str() + 2), cart.machines[i]});
        }
    return page;
}
std::vector<DsDexMove> N3dsExternal::level_moves(int species) const
{
    std::vector<DsDexMove> out;
    if (species > 0 && size_t(species) < cart.levelUp.size()) for (const auto& m : cart.levelUp[size_t(species)]) out.push_back({m.level, m.move});
    return out;
}
// The whole family: up to its first stage, then every step down.
std::vector<DsDexEvolution> N3dsExternal::evolutions(int species) const
{
    int root = cart.plain_id(species);
    for (int guard = 0; guard < 4; ++guard) {
        const auto up = std::find_if(links.begin(), links.end(), [&](const auto& l) { return l.second->species == root && l.first <= cart.layout->maxSpecies; });
        if (up == links.end()) break;
        root = up->first;
    }
    std::vector<DsDexEvolution> out;
    std::vector<int> queue {root};
    for (size_t at = 0; at < queue.size() && out.size() < 16; ++at)
        for (size_t i = 0; i < links.size(); ++i) {
            const auto& [from, e] = links[i];
            if (from != queue[at]) continue;
            if (std::any_of(out.begin(), out.end(), [&](const DsDexEvolution& o) { return o.from == from && o.to == e->species && o.method == e->method; })) continue;
            out.push_back({from, e->species, e->method, int(i)});
            if (std::find(queue.begin(), queue.end(), e->species) == queue.end()) queue.push_back(e->species);
        }
    return out;
}
std::string N3dsExternal::requirement(const DsDexEvolution& e) const
{
    return e.param >= 0 && size_t(e.param) < links.size() ? cart.how(*links[size_t(e.param)].second) : "";
}

// ---- the GUIDE ----------------------------------------------------------------------------------------------------

DsGuideHere N3dsExternal::here(int map) const
{
    if (map < 0 || size_t(map) >= wild.size()) return {};
    return {wild[size_t(map)].data(), int(wild[size_t(map)].size())};
}
std::vector<DsGuideSpot> N3dsExternal::spots(int species) const
{
    std::vector<DsGuideSpot> out;
    for (size_t zone = 0; zone < wild.size(); ++zone) {
        const char* name = cart.place(int(zone));
        if (!*name) continue;
        for (const auto& e : wild[zone]) {
            if (e.species != species && cart.plain_id(e.species) != species) continue;
            if (std::any_of(out.begin(), out.end(), [&](const DsGuideSpot& s) { return s.encounter.method == e.method && !std::strcmp(cart.place(s.map), name); })) continue;
            out.push_back({int(zone), e, 7}); // 7: no time of day to name
        }
    }
    return out;
}
const char* N3dsExternal::method(int id) const { return id >= METHODS && size_t(id - METHODS) < methods.size() ? methods[size_t(id - METHODS)] : ""; }

std::vector<GuideRow> N3dsExternal::bosses(const DsCompanion& s) const
{
    std::vector<GuideRow> rows;
    if (champion || !s.valid) return rows;
    int best = 0;
    for (const auto& m : s.party) if (!m.egg) best = std::max(best, m.level);
    const auto ahead = cart.bosses_ahead(s.badges);
    for (size_t b = 0; b < ahead.size(); ++b) {
        const auto& boss = ahead[b];
        int ace = 0;
        for (const auto& m : boss.team) ace = std::max(ace, m.level);
        char note[120], buf[40];
        pd_ui_guide_boss_note(note, sizeof note, pd_tr(ahead.size() > 1 ? "POKéMON LEAGUE" : "GYM"), int(boss.team.size()), ace, best);
        rows.push_back({(b ? "" : "NEXT: ") + boss.name, note, {}, {}, false, true});
        for (size_t i = 0; i < boss.team.size(); ++i) {
            const auto& m = boss.team[i];
            const int id = cart.shown_id(m.species, m.form), a = species_type(id, 0), t = species_type(id, 1);
            std::string hint = pd_type_name(nullptr, a), answer = std::string(cart.species(id)) + ":";
            if (t != a && t >= 0) hint += " / " + std::string(pd_type_name(nullptr, t));
            for (size_t k = 0; k < m.moves.size(); ++k) if (m.moves[k]) answer += (k ? ", " : " ") + std::string(cart.move(m.moves[k]));
            if (m.item) answer += ". HOLDS " + std::string(cart.item(m.item));
            std::snprintf(buf, sizeof buf, pd_tr("POKéMON %d"), int(i) + 1);
            rows.push_back({buf, "LV" + std::to_string(m.level), hint, answer});
        }
    }
    return rows;
}
int N3dsExternal::level_cap(const DsCompanion& s) const
{
    int top = 0;
    if (!champion) for (const auto& b : cart.bosses_ahead(s.badges)) for (const auto& m : b.team) top = std::max(top, m.level);
    return top < 100 ? top : 0;
}
