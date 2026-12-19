// GPL-3.0. See advice.h.
#include "advice.h"
#include <algorithm>
#include <vector>

namespace {
constexpr int TYPES = 18;
constexpr float MIN_GAIN = 0.1f, MIN_GAIN_HM = 0.3f; // an HM stays for good: it has to be worth much more
constexpr float TIE = 0.01f;                         // swaps this close are a tie

struct Advisor {
    const N3dsCart& cart;
    const DsMon& mon;
    int type1 = -1, type2 = -1;

    Advisor(const N3dsCart& cart, const DsMon& mon) : cart(cart), mon(mon)
    {
        if (const auto* r = cart.personal(mon.species)) { type1 = r->type1; type2 = r->type2; }
    }
    const N3dsMove* data(int id) const { return cart.move_data(id); }
    // A status move, or a power the battle works out (its record says 1): nothing here to rate it by.
    bool unsure(int id) const { const auto* m = data(id); return !m || m->power <= 1; }
    // A hit's worth to this Pokemon before the type chart.
    float worth(int id) const
    {
        if (unsure(id)) return 0;
        const auto& m = *data(id);
        const float accuracy = m.accuracy > 0 && m.accuracy <= 100 ? m.accuracy / 100.0f : 1;
        const float own = m.type == type1 || m.type == type2 ? 1.5f : 1;
        const int attack = mon.stats[1], special = mon.stats[4], best = std::max(attack, special);
        const float share = best > 0 ? std::max(0.4f, float(m.category == 1 ? attack : special) / float(best)) : 1;
        return float(m.power) * accuracy * own * share * (m.priority > 0 ? 1.1f : 1);
    }
    // The mean, over the defending types, of the best hit the moves have on each.
    float score(const std::vector<int>& moves) const
    {
        float sum = 0;
        for (int def = 0; def < TYPES; ++def) {
            float best = 0;
            for (int id : moves) if (const float v = worth(id); v > 0) best = std::max(best, v * float(n3ds_type_pct(data(id)->type, def, def)) / 100.0f);
            sum += best;
        }
        return sum / TYPES;
    }
    // The moves a game won't let a Pokemon forget: X / Y's five, DIVE too in Omega Ruby / Alpha Sapphire, none after.
    bool hm(int id) const
    {
        if (cart.layout->family == N3dsFamily::SM) return false;
        return id == 15 || id == 19 || id == 57 || id == 70 || id == 127 || (id == 291 && cart.layout->family == N3dsFamily::ORAS);
    }
};
}

N3dsAdvice n3ds_advise(const N3dsCart& cart, const DsMon& mon, int move)
{
    std::vector<int> known;
    for (int id : mon.moves) if (id) known.push_back(id);
    if (!move || mon.egg || std::find(known.begin(), known.end(), move) != known.end()) return {};
    if (known.size() < 4) return {N3dsAdvice::Learn, 0};
    const Advisor a(cart, mon);
    if (a.unsure(move)) return {};
    const float now = a.score(known), ref = now > 0 ? now : 30.0f; // no attacks at all: a modest one to compare with
    std::vector<std::pair<int, float>> options;
    for (int out : known) {
        if (a.hm(out) || a.unsure(out)) continue;
        auto after = known;
        std::replace(after.begin(), after.end(), out, move);
        options.push_back({out, a.score(after)});
    }
    if (options.empty()) return {N3dsAdvice::Skip, 0};
    float top = 0;
    for (const auto& o : options) top = std::max(top, o.second);
    // Of the swaps that tie: a move of the new one's type first, then the weaker.
    const std::pair<int, float>* best = nullptr;
    const int type = a.data(move)->type;
    for (const auto& o : options) {
        if ((top - o.second) / ref > TIE) continue;
        if (!best) { best = &o; continue; }
        const bool same = a.data(o.first)->type == type, bestSame = a.data(best->first)->type == type;
        if (same != bestSame ? same : a.worth(o.first) < a.worth(best->first)) best = &o;
    }
    const float gain = (best->second - now) / ref;
    if (gain < (a.hm(move) ? MIN_GAIN_HM : MIN_GAIN)) return {N3dsAdvice::Skip, 0};
    return {N3dsAdvice::Replace, best->first};
}
