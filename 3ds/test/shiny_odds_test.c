// SHINY ODDS' roller (pd_shiny_odds.c) over a GBA memory of its own: wild foes, and the starters and gifts' watch (the
// app's ShinyOdds.Roller / GiftWatch rules). make -C 3ds test-shiny-odds
#include "../core/pd_icon.h"
#include "../core/pd_save.h"
#include "../core/pd_shiny_odds.h"
#include <assert.h>
#include <stdio.h>
#include <string.h>

static uint8_t ewram[0x40000], iwram[0x8000];

static uint8_t* at(uint32_t a, size_t n) {
    if (a >= 0x02000000u && a + n <= 0x02040000u) return ewram + (a - 0x02000000u);
    if (a >= 0x03000000u && a + n <= 0x03008000u) return iwram + (a - 0x03000000u);
    return NULL;
}
static bool rd(void* ctx, uint32_t a, void* out, size_t n) {
    (void)ctx;
    uint8_t* p = at(a, n);
    if (!p) return false;
    memcpy(out, p, n);
    return true;
}
static bool wr(void* ctx, uint32_t a, const void* in, size_t n) {
    (void)ctx;
    uint8_t* p = at(a, n);
    if (!p) return false;
    memcpy(p, in, n);
    return true;
}
static void put32(uint32_t a, uint32_t v) { memcpy(at(a, 4), &v, 4); }

#define PLAYER 0x020244ECu
#define ENEMY 0x02024744u
#define SB1 0x02025A00u
#define SB2 0x02024A54u
#define SB1_PTR 0x03005D8Cu
#define SB2_PTR 0x03005D90u
#define IN_BATTLE 0x03002A39u
#define OT 0x5D31A2C4u

// A struct Pokemon as CreateMon leaves it: [species] at [level], met at [met], no EVs unless [ev].
static void make(uint32_t addr, uint32_t personality, uint32_t ot, int species, int level, int met, int ev) {
    struct pd_box_mon m = {0};
    memcpy(m.header, &personality, 4);
    memcpy(m.header + 4, &ot, 4);
    m.data[0] = (uint8_t)species, m.data[1] = (uint8_t)(species >> 8);
    m.data[24] = (uint8_t)ev;
    m.data[38] = (uint8_t)met;
    m.checksumOk = true;
    uint8_t rec[100] = {0};
    pd_box_mon_encode(&m, rec);
    rec[0x54] = (uint8_t)level;
    memcpy(at(addr, 100), rec, 100);
}
static uint32_t pid(uint32_t addr) { uint32_t v; memcpy(&v, at(addr, 4), 4); return v; }
static bool shiny(uint32_t addr) {
    const uint32_t p = pid(addr);
    return (((OT >> 16) ^ (OT & 0xFFFF) ^ (p >> 16) ^ (p & 0xFFFF)) & 0xFFFF) < 8;
}
static bool valid(uint32_t addr, int species) {
    struct pd_box_mon m;
    pd_box_mon_read(&m, at(addr, 100));
    return m.checksumOk && pd_box_mon_species(&m) == species;
}
static int run(struct pd_shiny_roller* r, const struct pd_shiny_target* t, int frames, bool field) {
    int n = 0;
    for (int i = 0; i < frames; i++) n += pd_shiny_tick(r, t, 1, field, rd, wr, NULL); // odds 1 in 1: every one
    return n;
}

// A shiny's party icon where no shiny colours are known (Seaglass): the normal icon, on every draw, not the first alone.
static void shiny_icon_falls_back(void) {
    static uint8_t rom[0x1000];
    const uint32_t table = 0x08000100u, idx = 0x08000200u, pals = 0x08000300u, tiles = 0x08000400u, colours = 0x08000800u;
    for (int sp = 0; sp < 4; sp++) memcpy(rom + 0x100 + sp * 4, &tiles, 4);
    memcpy(rom + 0x300, &colours, 4);
    memset(rom + 0x400, 0x11, 16 * 32);
    rom[0x802] = 0x1F;  // colour 1: red
    (void)idx;
    static struct pd_config cfg;
    cfg.monIconTable = table, cfg.monIconPaletteIndices = idx, cfg.monIconPaletteTable = pals;
    static struct pd_game g;
    g.cfg = &cfg, g.rom = rom, g.romSize = sizeof rom, g.loadId = 77;
    const uint32_t* plain = pd_mon_icon_pixels(&g, 3, false);
    assert(plain && plain[0] == 0xFF0000u);
    for (int i = 0; i < 3; i++) {
        const uint32_t* px = pd_mon_icon_pixels(&g, 3, true);
        assert(px && px[0] == 0xFF0000u);
    }
}

int main(void) {
    shiny_icon_falls_back();
    put32(SB1_PTR, SB1);
    put32(SB2_PTR, SB2);
    put32(SB2 + 0x0A, OT);
    struct pd_shiny_target t = {
        .enemyParty = ENEMY, .saveBlock2Ptr = SB2_PTR, .inBattle = IN_BATTLE, .trainerIdOff = 0x0A, .shinyBelow = 8,
        .stride = 100, .plainSpecies = 0x20, .flags = 0x13, .eggMask = 4, .badEggMask = 1, .eggIvWord = -1, .shinyBits = -1,
        .speciesMask = 0xFFFF, .playerParty = PLAYER, .saveBlock1Ptr = SB1_PTR, .daycareOff = 0x3030, .daycareStride = 0x8C,
    };
    struct pd_shiny_roller r;
    pd_shiny_roller_reset(&r, 42);

    // The party the save loaded, and one in the daycare: never touched.
    make(PLAYER, 0x11112222u, OT, 64, 36, 16, 5);
    make(PLAYER + 100, 0x33334444u, OT, 25, 20, 3, 0);
    make(SB1 + 0x3030, 0x55556666u, OT, 152, 12, 5, 0);
    assert(run(&r, &t, 4, true) == 0 && pid(PLAYER) == 0x11112222u && pid(PLAYER + 100) == 0x33334444u);

    // A gift on the field (a script's givemon): made shiny, its nature, gender byte and species kept.
    make(PLAYER + 200, 0x0BADF00Du, OT, 133, 5, 5, 0);
    assert(run(&r, &t, 3, true) == 1);
    assert(shiny(PLAYER + 200) && pid(PLAYER + 200) % 25 == 0x0BADF00Du % 25 && (pid(PLAYER + 200) & 0xFF) == 0x0D);
    assert(valid(PLAYER + 200, 133));
    assert(run(&r, &t, 4, true) == 0); // looked at once

    // An egg on the field (met at 0): hatches shiny.
    make(PLAYER + 300, 0x12345678u, OT, 175, 5, 0, 0);
    uint8_t* egg = at(PLAYER + 300, 100);
    {
        struct pd_box_mon m;
        pd_box_mon_read(&m, egg);
        m.data[36 + 7] |= 0x40; // the IV word's bit 30: an egg
        pd_box_mon_encode(&m, egg);
    }
    assert(run(&r, &t, 3, true) == 1 && shiny(PLAYER + 300));

    // Taken back from the daycare: it was known, left be. A Pokémon the player raised (EVs) and a trade (another OT) too.
    memset(at(PLAYER + 300, 100), 0, 100);
    make(PLAYER + 300, 0x55556666u, OT, 152, 14, 5, 0);
    make(PLAYER + 400, 0x77778888u, OT, 1, 20, 20, 30);
    assert(run(&r, &t, 3, true) == 0);
    memset(at(PLAYER + 400, 100), 0, 100);
    make(PLAYER + 400, 0x9999AAAAu, 0x01020304u, 1, 20, 20, 0);
    assert(run(&r, &t, 3, true) == 0 && pid(PLAYER + 400) == 0x9999AAAAu);

    // Off the field (the PC's screen, a menu): not a gift.
    memset(at(PLAYER + 400, 100), 0, 100);
    make(PLAYER + 400, 0x13572468u, OT, 4, 10, 10, 0);
    assert(run(&r, &t, 3, false) == 0 && pid(PLAYER + 400) == 0x13572468u);

    // A save or a state coming in (a new party at once): all of it the player's already.
    pd_shiny_roller_forget(&r);
    assert(run(&r, &t, 1, false) == 0);
    for (int s = 0; s < 6; s++) make(PLAYER + 100u * (uint32_t)s, 0xA0000000u + (uint32_t)s * 77, OT, 10 + s, 5, 5, 0);
    assert(run(&r, &t, 3, true) == 0 && !shiny(PLAYER) && pid(PLAYER) == 0xA0000000u);

    // The starter: the party empty on the field, then one Pokémon from the starter screen (off the field).
    memset(at(PLAYER, 600), 0, 600);
    pd_shiny_roller_forget(&r);
    assert(run(&r, &t, 2, true) == 0);
    make(PLAYER, 0x2468ACE0u, OT, 252, 5, 5, 0);
    assert(run(&r, &t, 3, false) == 1 && shiny(PLAYER) && valid(PLAYER, 252));

    // A foe still being made (its substructs not written), the same for several frames: waited for, then made shiny.
    make(ENEMY, 0x27182818u, OT, 261, 3, 3, 0);
    {
        uint8_t done[100];
        memcpy(done, at(ENEMY, 100), 100);
        memset(at(ENEMY + 0x20, 68), 0, 68);
        assert(run(&r, &t, 5, true) == 0 && pid(ENEMY) == 0x27182818u);
        memcpy(at(ENEMY, 100), done, 100);
        assert(run(&r, &t, 3, true) == 1 && shiny(ENEMY) && valid(ENEMY, 261));
    }

    // A wild foe before the battle: made shiny; once in the battle, never.
    make(ENEMY, 0x31415926u, OT, 261, 3, 3, 0);
    assert(run(&r, &t, 3, true) == 1 && shiny(ENEMY) && valid(ENEMY, 261));
    *at(IN_BATTLE, 1) = 2;
    make(ENEMY, 0x27182818u, OT, 263, 3, 3, 0);
    assert(run(&r, &t, 3, true) == 0 && pid(ENEMY) == 0x27182818u);
    // A trainer's (its own OT): left be.
    *at(IN_BATTLE, 1) = 0;
    make(ENEMY, 0x16180339u, 0x0000BEEFu, 263, 3, 3, 0);
    assert(run(&r, &t, 3, true) == 0 && pid(ENEMY) == 0x16180339u);

    puts("PASS SHINY ODDS: wild foes, gifts, eggs and the starter made shiny; the party, daycare, trades, raised ones and loads left be");
    return 0;
}
