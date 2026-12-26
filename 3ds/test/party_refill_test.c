// INFINITE HP / PP's party side (pd_party_refill in pd_snapshot.c) over records of its own, the app's PartyRefillTest rules: a used
// move and lost HP back in the party record in each form a game keeps it, a record the game has open left alone.
// make -C 3ds test-party-refill
#include "../core/pd_icon.h"
#include "../core/pd_save.h"
#include "../core/pd_snapshot.h"
#include <stdio.h>
#include <string.h>

static uint8_t ewram[0x40000];
#define PARTY 0x020244ECu
#define INDEXES 0x02024000u
#define OT 0x5D31B7C4u
static int failed;
#define CHECK(ok, ...) do { if (!(ok)) { failed++; printf("FAILED line %d: ", __LINE__); printf(__VA_ARGS__); printf("\n"); } } while (0)

static bool rd(void* ctx, uint32_t a, void* out, size_t n) {
    (void) ctx;
    if (a < 0x02000000u || a + n > 0x02040000u) return false;
    memcpy(out, ewram + (a - 0x02000000u), n);
    return true;
}
static uint8_t* slot(int i, int stride) { return ewram + (PARTY - 0x02000000u) + i * stride; }

// The four moves / PP in the clear at [p]: u16s and bytes, or SoulGold v1.2.1's bit fields.
static void attacks(uint8_t* p, const int* moves, const int* pp, bool packed) {
    if (!packed) {
        for (int i = 0; i < 4; i++) p[i * 2] = (uint8_t) moves[i], p[i * 2 + 1] = (uint8_t) (moves[i] >> 8), p[8 + i] = (uint8_t) pp[i];
        return;
    }
    const unsigned w[4] = { (unsigned) moves[0], (unsigned) moves[1], (unsigned) moves[2] | (unsigned) (moves[3] & 0x1F) << 11, (unsigned) moves[3] >> 5 };
    const uint32_t ppw = (uint32_t) pp[0] | (uint32_t) pp[1] << 7 | (uint32_t) pp[2] << 14 | (uint32_t) pp[3] << 21;
    for (int i = 0; i < 4; i++) p[i * 2] = (uint8_t) w[i], p[i * 2 + 1] = (uint8_t) (w[i] >> 8), p[8 + i] = (uint8_t) (ppw >> (8 * i));
}

static void make(int i, const struct pd_party_layout* l, bool plain, uint32_t personality, const int* moves, const int* pp, int hp) {
    uint8_t* r = slot(i, l->size);
    memset(r, 0, (size_t) l->size);
    const uint32_t ot = OT;
    if (!plain) {
        struct pd_box_mon m = {0};
        memcpy(m.header, &personality, 4);
        memcpy(m.header + 4, &ot, 4);
        m.data[0] = 25;
        attacks(m.data + 12, moves, pp, false);
        m.checksumOk = true;
        pd_box_mon_encode(&m, r);
    } else {
        memcpy(r, &personality, 4);
        memcpy(r + 4, &ot, 4);
        r[l->plainBox] = 25;
        attacks(r + l->plainBox + 12, moves, pp, l->packedAttacks);
    }
    r[l->level] = 20;
    r[l->hp] = (uint8_t) hp;
    r[l->maxHp] = 60;
}

static void battler(uint8_t* mon, const int* moves, int level) {
    const struct pd_battle_layout* b = &pd_battle_layout_vanilla;
    memset(mon, 0, 128);
    mon[b->species] = 25;
    mon[b->level] = (uint8_t) level;
    for (int i = 0; i < 4; i++) mon[b->moves + i * 2] = (uint8_t) moves[i], mon[b->moves + i * 2 + 1] = (uint8_t) (moves[i] >> 8);
}

static int refill(const struct pd_config* cfg, const uint8_t* mon, const uint8_t* pp, bool hp) {
    uint32_t at = 0;
    struct pd_party_patch out[3];
    const int n = pd_party_refill(cfg, mon, 0, pp, hp, rd, NULL, &at, out);
    for (int i = 0; i < n; i++) memcpy(ewram + (at - 0x02000000u) + out[i].off, out[i].bytes, (size_t) out[i].size);
    return n;
}

int main(void) {
    const int moves[4] = { 33, 45, 349, 701 }, full[4] = { 35, 40, 20, 10 }, used[4] = { 34, 40, 20, 7 };
    const uint8_t want[4] = { 35, 40, 20, 10 };
    uint8_t mon[128], before[128];
    battler(mon, moves, 20);
    const struct { const char* name; const struct pd_party_layout* l; bool plain; } forms[] = {
        { "retail", &pd_party_layout_vanilla, false },   { "CFRU", &pd_party_layout_vanilla, true },
        { "Quetzal", &pd_party_layout_quetzal, true },   { "SoulGold", &pd_party_layout_soulgold, true },
        { "SoulGold v1.2.1", &pd_party_layout_soulgold_v121, true },
    };
    for (size_t f = 0; f < sizeof forms / sizeof *forms; f++) {
        const struct pd_party_layout* l = forms[f].l;
        struct pd_config cfg = {0};
        cfg.playerParty = PARTY, cfg.partyLayout = l, cfg.speciesMask = cfg.moveMask = 0xFFFF, cfg.ppMask = 0xFF;
        for (uint32_t p = 0; p < 24; p++) {
            memset(ewram, 0, sizeof ewram);
            make(1, l, forms[f].plain, 0x1000u * 24 + p, moves, full, 60);
            memcpy(before, slot(1, l->size), (size_t) l->size);
            make(1, l, forms[f].plain, 0x1000u * 24 + p, moves, used, 12);
            CHECK(refill(&cfg, mon, want, true) > 0, "%s order %u: nothing written", forms[f].name, p);
            CHECK(!memcmp(before, slot(1, l->size), (size_t) l->size), "%s order %u: not the full record", forms[f].name, p);
            CHECK(refill(&cfg, mon, want, true) == 0, "%s order %u: not quiet", forms[f].name, p);
            if (forms[f].plain) continue;
            // Open: decrypted in place, all of it or the first words only.
            for (int words = 1; words <= 12; words++) {
                make(1, l, false, 0x1000u * 24 + p, moves, used, 60);
                const uint32_t key = (0x1000u * 24 + p) ^ OT;
                for (int i = 0; i < words * 4; i++) slot(1, l->size)[0x20 + i] ^= (uint8_t) (key >> (8 * (i % 4)));
                CHECK(refill(&cfg, mon, want, true) == 0, "order %u, %d words open: written", p, words);
            }
        }
    }
    // Whose record: a transformed battler's, another level's, and two alike with no slot to go by are nobody's.
    struct pd_config cfg = {0};
    cfg.playerParty = PARTY, cfg.speciesMask = cfg.moveMask = 0xFFFF, cfg.ppMask = 0xFF;
    memset(ewram, 0, sizeof ewram);
    make(0, &pd_party_layout_vanilla, false, 24, moves, used, 60);
    make(1, &pd_party_layout_vanilla, false, 48, moves, used, 60);
    CHECK(refill(&cfg, mon, want, false) == 0, "two alike");
    ewram[INDEXES - 0x02000000u] = 1;
    cfg.battlerPartyIndexes = INDEXES;
    memcpy(before, slot(0, 100), 100);
    CHECK(refill(&cfg, mon, want, false) == 2 && !memcmp(before, slot(0, 100), 100), "the battler's own slot");
    battler(mon, moves, 21);
    CHECK(refill(&cfg, mon, want, false) == 0, "another level");
    const int other[4] = { 53, 0, 0, 0 };
    battler(mon, other, 20);
    CHECK(refill(&cfg, mon, want, false) == 0, "transformed");
    // Bits above the PP mask stay (expansion's), and a fainted one stays fainted.
    const int high[4] = { 34 | 0x80, 40, 20, 10 };
    battler(mon, moves, 20);
    cfg.ppMask = 0x7F, cfg.battlerPartyIndexes = 0;
    memset(ewram, 0, sizeof ewram);
    make(0, &pd_party_layout_vanilla, false, 24, moves, high, 0);
    CHECK(refill(&cfg, mon, want, true) == 2, "the masked PP alone");
    struct pd_box_mon m;
    pd_box_mon_read(&m, slot(0, 100));
    CHECK(m.checksumOk && m.data[20] == (35 | 0x80), "PP %02x", m.data[20]);
    printf(failed ? "party refill: %d FAILED\n" : "party refill: ok\n", failed);
    return failed != 0;
}
