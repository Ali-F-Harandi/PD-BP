// GPL-3.0. The 3DS saves' reader and editor (3ds/core/pd_ctr_save.c) held against the app's: N3dsSaveDumpTest wrote what it read
// out of the player's own saves and what a long run of edits and trades left, and this does it all over.
//   n3ds-saves-test <the dump's folder>/<n>.txt ...
#include "save_cart.h"
extern "C" {
#include "pd_save.h"
}
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <map>
#include <string>
#include <vector>

using Words = std::vector<std::string>;
struct Side { pd_ctr_cart cart {}; pd_ctr_save save {}; std::string label; std::vector<uint8_t> bytes; };
static Side side[2];
static const pd_ctr_pocket KINDS[] = {PD_CTR_ITEMS, PD_CTR_MEDICINE, PD_CTR_TMHM, PD_CTR_BERRIES, PD_CTR_KEY};

static std::vector<uint8_t> file(const std::string& path)
{
    std::vector<uint8_t> b;
    if (FILE* f = std::fopen(path.c_str(), "rb")) {
        uint8_t part[65536];
        for (size_t n; (n = std::fread(part, 1, sizeof part, f)) > 0;) b.insert(b.end(), part, part + n);
        std::fclose(f);
    }
    return b;
}
static Words split(const std::string& s, char by)
{
    Words w(1);
    for (char c : s) if (c == by) w.emplace_back(); else w.back() += c;
    return w;
}
static uint32_t crc(const uint8_t* p, size_t n, uint32_t c = 0)
{
    static uint32_t table[256];
    if (!table[1]) for (uint32_t i = 0; i < 256; ++i) { uint32_t v = i; for (int k = 0; k < 8; ++k) v = v & 1 ? v >> 1 ^ 0xEDB88320u : v >> 1; table[i] = v; }
    c = ~c;
    while (n--) c = c >> 8 ^ table[(c ^ *p++) & 255];
    return ~c;
}

// The save without what a trade or a new shininess draws at random, as the dump's.
static std::string left(const pd_ctr_save& s)
{
    static const char* ORDERS[] = {"ABCD", "ABDC", "ACBD", "ACDB", "ADBC", "ADCB", "BACD", "BADC", "BCAD", "BCDA", "BDAC", "BDCA",
                                   "CABD", "CADB", "CBAD", "CBDA", "CDAB", "CDBA", "DABC", "DACB", "DBAC", "DBCA", "DCAB", "DCBA"};
    std::vector<uint8_t> b(s.d, s.d + s.l->size);
    const auto plain = [&](size_t off) {
        const uint32_t constant = b[off] | b[off + 1] << 8 | b[off + 2] << 16 | uint32_t(b[off + 3]) << 24;
        uint32_t seed = constant;
        for (size_t o = off + 8; o < off + PD_CTR_RECORD; o += 2) {
            seed = seed * 0x41C64E6D + 0x6073;
            b[o] ^= uint8_t(seed >> 16), b[o + 1] ^= uint8_t(seed >> 24);
        }
        const char* order = ORDERS[(constant >> 13 & 31) % 24];
        for (size_t i = 0; i < 4; ++i) b[off + 8 + size_t(std::strchr(order, 'A') - order) * 56 + 0x10 + i] = 0;
        b[off + 8 + size_t(std::strchr(order, 'C') - order) * 56 + 0xA6 - 0x78] = 0;
        b[off + 6] = b[off + 7] = 0;
    };
    for (int i = 0; i < s.l->boxCount * PD_CTR_BOX_SLOTS; ++i) plain(size_t(s.l->boxes + i * PD_CTR_RECORD));
    for (int i = 0; i < 6; ++i) plain(size_t(s.l->party + i * PD_CTR_PARTY_RECORD));
    char text[16];
    std::snprintf(text, sizeof text, "%08x", crc(b.data(), b.size()));
    return text;
}

static std::string num(long long v) { return std::to_string(v); }
template <class T> static std::string list(const T* v, int n)
{
    std::string s;
    for (int i = 0; i < n; ++i) s += (i ? "," : "") + num(v[i]);
    return s;
}
static int place(int at) { return at < 0 ? PD_AT_PARTY(-1 - at) : at; }

static void reading(int n, std::vector<std::string>& out)
{
    const pd_ctr_save* s = &side[n].save;
    const pd_ctr_cart* c = &side[n].cart;
    const std::string me = num(n);
    const auto line = [&](Words w) { std::string l; for (auto& x : w) l += (l.empty() ? "" : "\t") + x; out.push_back(l); };
    char a[128], b[128];
    pd_ctr_trainer(s, a, sizeof a), pd_ctr_trainer_id(s, b, sizeof b);
    std::snprintf(a + 64, 32, "%d:%02d", pd_ctr_hours(s), pd_ctr_minutes(s));
    line({"trainer", me, a, b, num(pd_ctr_language(s)), num(pd_ctr_version(s)), num(pd_ctr_party_count(s)), num(pd_ctr_current_box(s)), num(pd_ctr_badges(s)), a + 64, num(pd_ctr_money(s))});
    int seen, caught, total;
    pd_ctr_dex(s, &seen, &caught, &total);
    std::vector<uint8_t> marks;
    for (int i = 1; i <= total; ++i) marks.push_back(uint8_t(pd_ctr_seen(s, i) + 2 * pd_ctr_caught(s, i)));
    line({"dex", me, num(seen), num(caught), num(total), num(crc(marks.data(), marks.size()))});
    for (int i = 0; i < pd_ctr_boxes(s); ++i) pd_ctr_box_name(s, i, a, sizeof a), line({"box", me, num(i), a, num(pd_ctr_box_count(s, i))});
    uint16_t ids[1024];
    for (int k = 0; k < 5; ++k) {
        int items[PD_CTR_STACKS], counts[PD_CTR_STACKS];
        const int have = pd_ctr_stacks(s, KINDS[k], items, counts, PD_CTR_STACKS);
        std::string all;
        for (int i = 0; i < have; ++i) all += (i ? "," : "") + num(items[i]) + "x" + num(counts[i]);
        line({"pocket", me, num(k), num(pd_ctr_slots(s, KINDS[k])), all});
        if (k < 4) line({"addable", me, num(k), list(ids, pd_ctr_addable(s, KINDS[k], ids, 1024))});
    }
    line({"holdable", me, list(ids, pd_ctr_holdable(s, ids, 1024))});
    for (int i = -6; i < pd_ctr_boxes(s) * PD_CTR_BOX_SLOTS; ++i) {
        const int shown = i < 0 ? -7 - i : i, at = place(shown);
        struct pd_ctr_mon m;
        if (!pd_ctr_mon(s, at, &m)) continue;
        if (pd_ctm_bad(&m)) { line({"bad", me, num(shown)}); continue; }
        int moves[4], pp[4], ivs[6], evs[6], stats[6];
        for (int k = 0; k < 4; ++k) moves[k] = pd_ctm_move(&m, k), pp[k] = pd_ctm_pp(c, &m, k, nullptr);
        pd_ctm_ivs(&m, ivs), pd_ctm_evs(&m, evs), pd_ctm_stats(c, &m, stats);
        char nick[64], ot[64], id[32];
        pd_ctm_nickname(&m, nick, sizeof nick), pd_ctm_ot(&m, ot, sizeof ot), pd_ctm_ot_id(&m, id, sizeof id);
        uint8_t learn[PD_CTR_MOVES / 8];
        const int learns = pd_ctr_learnable(s, at, learn);
        std::vector<uint8_t> can;
        for (int k = 0; k < PD_CTR_MOVES; ++k) if (learn[k / 8] >> (k % 8) & 1) can.push_back(uint8_t(k)), can.push_back(uint8_t(k >> 8));
        const char* own = pd_ctr_species_name(c, pd_ctm_species(&m));
        line({"mon", me, num(shown), num(pd_ctm_species(&m)), num(pd_ctm_form(&m)), num(pd_ctm_item(&m)), num(pd_ctm_level(c, &m)), num(pd_ctm_exp(&m)),
              num(pd_ctm_personality(&m)), num(pd_ctm_ability(&m)), num(pd_ctm_hidden(&m)), num(pd_ctm_nature(&m)), num(pd_ctm_gender(&m)),
              num(pd_ctm_friendship(&m)), list(moves, 4), list(pp, 4), list(ivs, 6), list(evs, 6), list(stats, 6), num(pd_ctm_shiny(&m)),
              num(pd_ctm_version(&m)), num(pd_ctm_met_level(&m)), num(pd_ctm_from_older_game(&m)), num(pd_ctm_egg(&m)), nick, ot, id,
              num(pd_ctr_is_own(s, &m)), num(pd_ctr_nickname_max(s, at)), num(pd_ctr_level_as_read(s, at)), num(learns), num(crc(can.data(), can.size())),
              own ? own : "", pd_ctr_ability_name(c, pd_ctm_ability(&m))});
    }
}

static const char* edit(const Words& w, char* buf, size_t len)
{
    Side &me = side[std::atoi(w[1].c_str())], &them = side[1 - std::atoi(w[1].c_str())];
    pd_ctr_save* s = &me.save;
    const std::string& op = w[2];
    const auto n = [&](size_t i) { return std::atoi(w[i].c_str()); };
    const auto many = [&](size_t i, int* out, int max) { int k = 0; if (!w[i].empty()) for (auto& x : split(w[i], ',')) if (k < max) out[k++] = std::atoi(x.c_str()); return k; };
    int v[8] = {};
    if (op == "move") return pd_ctr_move(s, place(n(3)), place(n(4)));
    if (op == "release") return pd_ctr_release(s, n(3));
    if (op == "sort") { if (!pd_ctr_writable(s)) return "look only"; pd_ctr_sort_box(s, n(3), n(4)); return nullptr; }
    if (op == "box") return pd_ctr_rename_box(s, n(3), w[4].c_str());
    if (op == "level") return pd_ctr_set_level(s, place(n(3)), n(4));
    if (op == "ivs") { many(4, v, 6); return pd_ctr_set_ivs(s, place(n(3)), v); }
    if (op == "evs") { many(4, v, 6); return pd_ctr_set_evs(s, place(n(3)), v); }
    if (op == "friendship") return pd_ctr_set_friendship(s, place(n(3)), n(4));
    if (op == "nickname") return pd_ctr_set_nickname(s, place(n(3)), w[4].c_str());
    if (op == "reroll") return pd_ctr_reroll(s, place(n(3)), n(4), n(5), n(6), n(7));
    if (op == "moves") { const int k = many(4, v, 8); return pd_ctr_set_moves(s, place(n(3)), v, k); }
    if (op == "item") return pd_ctr_set_item(s, place(n(3)), n(4));
    if (op == "count") return pd_ctr_set_count(s, KINDS[n(3)], n(4), n(5));
    if (op == "add") return pd_ctr_add(s, KINDS[n(3)], n(4), n(5));
    if (op == "money") return pd_ctr_set_money(s, std::atol(w[3].c_str()));
    if (op == "seen" || op == "caught") return pd_ctr_mark_all(s, op == "caught");
    int marked;
    if (op == "register") return pd_ctr_register_owned(s, &marked);
    if (op == "revert") { pd_ctr_revert(s); return nullptr; }
    pd_ctr_side a {s, me.label.c_str()}, b {&them.save, them.label.c_str()};
    if (op == "trade") return pd_ctr_trade(&a, place(n(3)), &b, place(n(4)), n(5), buf, len);
    if (op == "back") return pd_ctr_trade_back(&a, place(n(3)), &b, buf, len);
    std::printf("unknown edit %s\n", op.c_str());
    std::exit(2);
}

int main(int argc, char** argv)
{
    int wrong = 0;
    for (int f = 1; f < argc; ++f) {
        const std::string path = argv[f], folder = path.substr(0, path.rfind('/') + 1);
        const auto bytes = file(path);
        if (bytes.empty()) { std::printf("no %s\n", path.c_str()); return 2; }
        std::vector<std::string> lines = split(std::string(bytes.begin(), bytes.end()), '\n');
        long read = 0, edits = 0, done = 0;
        int bad = 0;
        std::map<std::string, int> words;
        const auto differ = [&](const std::string& app, const std::string& here) { if (bad++ < 12) std::printf("  app:  %.400s\n  here: %.400s\n", app.c_str(), here.c_str()); };
        for (size_t i = 0; i < lines.size() && !lines[i].empty();) {
            const Words w = split(lines[i], '\t');
            if (w[0] == "game") {
                Side& s = side[std::atoi(w[1].c_str())];
                s.label = w[4], s.bytes = file(folder + w[3]);
                const char* why = n3ds_save_cart(w[2].c_str(), 0, &s.cart) ? pd_ctr_parse(&s.save, &s.cart, s.bytes.data(), s.bytes.size()) : "no cart";
                if (why) { std::printf("%s: %s\n", s.label.c_str(), why); return 1; }
                ++i;
            } else if (w[0] == "op") {
                char buf[256] = "";
                const char* why = edit(w, buf, sizeof buf);
                const size_t k = w.size() - 4;
                const std::string a = left(side[0].save), b = left(side[1].save);
                ++edits, done += !why;
                if ((why ? "no" : "ok") != w[k] || a != w[k + 1] || b != w[k + 2]) {
                    differ(lines[i], std::string(why ? why : "ok") + " " + a + " " + b);
                    if (bad > 3) break; // everything after it differs too
                }
                if (why) ++words[w[2] + ": " + w[k + 3] + "  |  " + why];
                ++i;
            } else if (w[0] == "build") {
                uint8_t* out;
                size_t len;
                const char* why = pd_ctr_build(&side[std::atoi(w[1].c_str())].save, &out, &len);
                if (why) differ(lines[i], why); else std::free(out);
                ++i;
            } else {
                std::vector<std::string> here;
                const int n = std::atoi(w[1].c_str());
                reading(n, here);
                const bool drawn = edits > 0; // personalities, once edited, are each side's own
                for (const auto& h : here) {
                    std::string a = i < lines.size() ? lines[i++] : "", b = h;
                    if (drawn && a.rfind("mon\t", 0) == 0 && b.rfind("mon\t", 0) == 0) {
                        Words p = split(a, '\t'), q = split(b, '\t');
                        p[8] = q[8];
                        a = b = "";
                        for (auto& x : p) a += x + "\t";
                        for (auto& x : q) b += x + "\t";
                    }
                    ++read;
                    if (a != b) differ(a, b);
                }
            }
        }
        // An untouched save builds to the file it came from.
        for (Side& s : side) {
            pd_ctr_revert(&s.save);
            uint8_t* out = nullptr;
            size_t len = 0;
            const char* why = pd_ctr_build(&s.save, &out, &len);
            if (pd_ctr_writable(&s.save) ? why || len != s.bytes.size() || std::memcmp(out, s.bytes.data(), len) : !why) differ(s.label + ": the file", "another");
            std::free(out);
        }
        std::printf("%s + %s: %ld lines read, %ld edits (%ld done), %d differ\n", side[0].label.c_str(), side[1].label.c_str(), read, edits, done, bad);
        if (std::getenv("WORDS")) for (const auto& [text, n] : words) std::printf("  %4d %s\n", n, text.c_str());
        for (Side& s : side) pd_ctr_close(&s.save), pd_ctr_cart_free(&s.cart);
        wrong += bad;
    }
    return wrong != 0;
}
