// Host C++ unit tests for DS EXP SHARE patch recovery, DS Wild Encounters state-load reset, and native DS action cancel.
#include <initializer_list>
#include <stddef.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

#include "pk_nds_call_abi.h"
#include "pk_nds_call_memory.h"
#include "pk_nds_code_settle.h"
#include "pk_nds_field.h"
#include "pk_nds_main_screen.h"
#include "pk_nds_ports_gen.h"

namespace {

static int failures = 0;

#define CHECK(cond, ...) do { if (!(cond)) { \
    fprintf(stderr, "FAIL %s:%d: ", __FILE__, __LINE__); \
    fprintf(stderr, __VA_ARGS__); \
    fputc('\n', stderr); \
    failures++; \
} } while (0)

constexpr uint32_t RAM_BASE = 0x02000000u;
constexpr uint32_t RAM_SIZE = 0x00400000u;
constexpr uint32_t ITCM_SIZE = 0x8000u;
static uint8_t ram[RAM_SIZE];
static uint8_t itcm[ITCM_SIZE];
static int write16Count = 0;

void clearMem() {
    memset(ram, 0, sizeof(ram));
    memset(itcm, 0, sizeof(itcm));
    write16Count = 0;
}

uint32_t read32(uint32_t addr) {
    if (addr < RAM_BASE || addr + 4 > RAM_BASE + RAM_SIZE) return 0;
    uint32_t off = addr - RAM_BASE;
    return (uint32_t) ram[off] |
           ((uint32_t) ram[off + 1] << 8) |
           ((uint32_t) ram[off + 2] << 16) |
           ((uint32_t) ram[off + 3] << 24);
}

void write32(uint32_t addr, uint32_t value) {
    if (addr < RAM_BASE || addr + 4 > RAM_BASE + RAM_SIZE) return;
    uint32_t off = addr - RAM_BASE;
    ram[off] = (uint8_t) (value & 0xFFu);
    ram[off + 1] = (uint8_t) ((value >> 8) & 0xFFu);
    ram[off + 2] = (uint8_t) ((value >> 16) & 0xFFu);
    ram[off + 3] = (uint8_t) ((value >> 24) & 0xFFu);
}

uint16_t read16(uint32_t addr) {
    if (addr < RAM_BASE || addr + 2 > RAM_BASE + RAM_SIZE) return 0;
    uint32_t off = addr - RAM_BASE;
    return (uint16_t) ram[off] | ((uint16_t) ram[off + 1] << 8);
}

void write16(uint32_t addr, uint16_t value) {
    if (addr < RAM_BASE || addr + 2 > RAM_BASE + RAM_SIZE) return;
    uint32_t off = addr - RAM_BASE;
    ram[off] = (uint8_t) (value & 0xFFu);
    ram[off + 1] = (uint8_t) ((value >> 8) & 0xFFu);
    write16Count++;
}

PkNdsCallMemory fakeCallMemory() {
    return {
        nullptr,
        [](void*, uint32_t addr) { return read32(addr); },
        [](void*, uint32_t addr, uint32_t value) { write32(addr, value); },
        [](void*, uint32_t addr, void* dst, uint32_t len) {
            auto* out = static_cast<uint8_t*>(dst);
            for (uint32_t i = 0; i < len; ++i) out[i] = itcm[(addr + i) & (ITCM_SIZE - 1)];
        },
        [](void*, uint32_t addr, const void* src, uint32_t len) {
            const auto* in = static_cast<const uint8_t*>(src);
            for (uint32_t i = 0; i < len; ++i) itcm[(addr + i) & (ITCM_SIZE - 1)] = in[i];
        },
    };
}

void testGen4FullExpRestoredOnFreshCoreWhenOffOrSplit() {
    const PkNdsFieldGame* plat = pk_nds_field_game("CPUE", 1);
    CHECK(plat != nullptr, "expected Platinum field game");
    if (!plat) return;
    clearMem();

    // Plant already-patched FULL EXP overlay bytes (as if loaded from a state saved with FULL EXP ON).
    const uint32_t s0 = 0x02241D34u + 0x102u;
    const uint32_t s1 = 0x02241D34u + 0x104u;
    const uint32_t s2 = 0x02241D34u + 0x142u;
    write16(s0, 0x2101u);
    write16(s1, 0x1C00u);
    write16(s2, 0x2101u);
    write16Count = 0;

    // Fresh core (patched = false) with EXP SHARE OFF (mode = 0) must still restore original instructions.
    bool stillPatched = pk_nds_exp_share_tick(plat, 0, 0, /*patched=*/false, read32, write32, write16);
    CHECK(!stillPatched, "mode=0 should return false");
    CHECK(write16Count == 3, "expected 3 writes restoring Gen 4 FULL EXP, got %d", write16Count);
    CHECK(read16(s0) == 0x9901u && read16(s1) == 0x1C20u && read16(s2) == 0x9901u, "Gen 4 originals not restored on OFF");

    // Re-plant FULL EXP patch and test fresh core (patched = false) with SPLIT (mode = 1).
    write16(s0, 0x2101u);
    write16(s1, 0x1C00u);
    write16(s2, 0x2101u);
    write16Count = 0;

    stillPatched = pk_nds_exp_share_tick(plat, 1, 0x1Fu, /*patched=*/false, read32, write32, write16);
    CHECK(!stillPatched, "mode=1 should return false");
    CHECK(write16Count == 3, "expected 3 writes restoring Gen 4 FULL EXP on SPLIT, got %d", write16Count);
    CHECK(read16(s0) == 0x9901u && read16(s1) == 0x1C20u && read16(s2) == 0x9901u, "Gen 4 originals not restored on SPLIT");

    // FULL EXP (mode = 2) patches original bytes and returns true; turning OFF restores them.
    write16Count = 0;
    CHECK(!pk_nds_exp_share_tick(plat, 2, 0x1Fu, /*patched=*/false, read32, write32, write16), "code seen for the first time");
    CHECK(read16(s0) == 0x9901u, "patched before the code had settled");
    write16(s0 - 0x800, 0x1234u);   // the game still unpacking below it: the wait starts over
    for (int i = 0; i < 2; i++)
        CHECK(!pk_nds_exp_share_tick(plat, 2, 0x1Fu, /*patched=*/false, read32, write32, write16), "mode=2 patched too early");
    CHECK(pk_nds_exp_share_tick(plat, 2, 0x1Fu, /*patched=*/false, read32, write32, write16), "mode=2 should patch");
    CHECK(read16(s0) == 0x2101u && read16(s1) == 0x1C00u && read16(s2) == 0x2101u, "Gen 4 FULL EXP bytes mismatch");
    CHECK(!pk_nds_exp_share_tick(plat, 0, 0, /*patched=*/true, read32, write32, write16), "mode=0 should unpatch");
    CHECK(read16(s0) == 0x9901u, "Gen 4 s0 not restored");
}

// LEVEL CAP read back from the code itself: a state saved in a battle carries the cap it had then, and a player's SoulSilver
// kept every level under an old one for good (EXP went on, "To Next Lv." below zero).
void testLevelCapFoundAgainAfterAStateLoad() {
    const struct { const char* code; int rev; uint32_t exp, levelUp; bool gen4; uint16_t after; } carts[] = {
        {"CPUE", 1, 0x02249008u, 0x02076B68u, true, 0xD902u}, {"IPKE", 0, 0x02245A2Cu, 0x02070E08u, true, 0xD902u},
        {"IPGE", 0, 0x02245A2Cu, 0x02070E08u, true, 0xD902u}, {"IRBO", 0, 0x021C5384u, 0x021D69C4u, false, 0xD300u},
        {"IRAO", 0, 0x021C53A4u, 0x021D69E4u, false, 0xD300u}, {"IREO", 0, 0x021A8E9Cu, 0x021BC1C4u, false, 0xD300u},
        {"IRDO", 0, 0x021A8EDCu, 0x021BC204u, false, 0xD300u},
    };
    for (const auto& c : carts) {
        const PkNdsFieldGame* g = pk_nds_field_game(c.code, c.rev);
        CHECK(g != nullptr, "no field game for %s", c.code);
        if (!g) continue;
        const uint16_t upHigh = c.gen4 ? 0x2900u : 0x2A00u;
        const uint16_t skip = c.gen4 ? 0xD100u : (c.code[2] == 'B' || c.code[2] == 'A') ? 0xDA3Du : 0xDA3Cu;
        auto battle = [&](int cap) {   // the battle's code, the game's own or with a cap in it
            write16(c.exp, (uint16_t) (0x2800u | (cap ? cap : 100)));
            write16(c.exp + 2, c.gen4 && cap ? 0xD300u : skip);
            if (!c.gen4) write16(c.levelUp, (uint16_t) (upHigh | (cap ? cap : 100)));
        };
        auto holds = [&](int cap) {
            return read16(c.exp) == (0x2800u | cap) && read16(c.levelUp) == (upHigh | cap) &&
                   read16(c.exp + 2) == (c.gen4 && cap != 100 ? 0xD300u : skip);
        };
        auto tick = [&](int cap, int written) { return pk_nds_level_cap_tick(g, cap, written, read32, write16); };

        // A state from inside a battle at 13, opened by a core that has written nothing: the cap is 17 now.
        clearMem();
        write16(c.levelUp + 2, c.after);
        battle(13);
        write16(c.levelUp, (uint16_t) (upHigh | 13));
        CHECK(tick(17, 0) == 17 && holds(17), "%s: the old cap stayed after a state load", c.code);
        // The same state with the cap off, and with another cap remembered from before the load.
        battle(13);
        write16(c.levelUp, (uint16_t) (upHigh | 13));
        CHECK(tick(0, 0) == 0 && holds(100), "%s: the old cap stayed with LEVEL CAP off", c.code);
        battle(13);
        write16(c.levelUp, (uint16_t) (upHigh | 13));
        CHECK(tick(17, 21) == 17 && holds(17), "%s: the remembered cap hid the one in the code", c.code);

        // Other code in the battle's place, with bytes like a cap's: never touched.
        clearMem();
        write16(c.exp, 0x280Du);
        write16(c.exp + 2, 0x6AA0u);
        write16(c.levelUp, c.gen4 ? 0x2964u : 0x2A0Du);
        write16(c.levelUp + 2, c.gen4 ? c.after : 0x4E26u);
        write16Count = 0;
        CHECK(tick(17, 0) == 0 && write16Count == 0, "%s: wrote into other code", c.code);

        if (!c.gen4) continue;
        // The save the bug left behind: walking about, ARM9's check still at 13. It goes back, and the next battle gets 17.
        clearMem();
        write16(c.levelUp, 0x290Du);
        write16(c.levelUp + 2, c.after);
        CHECK(tick(17, 0) == 0 && read16(c.levelUp) == 0x2964u, "%s: ARM9's old cap wasn't put back", c.code);
        battle(0);
        int in = 0;
        for (int i = 0; i < 6; i++) in = tick(17, in);
        CHECK(in == 17 && holds(17), "%s: the next battle didn't get the cap", c.code);
        clearMem();   // the battle over: its code gone, ARM9 the game's again
        write16(c.levelUp, 0x2911u);
        write16(c.levelUp + 2, c.after);
        CHECK(tick(17, in) == 0 && read16(c.levelUp) == 0x2964u, "%s: ARM9 not put back after the battle", c.code);
    }
}

void testGen4FullExpOnTheOtherCarts() {
    // Diamond / Pearl's own row, and German Platinum's worked-out one: the three sites in, and back.
    struct { const char* code; int rev; uint32_t at; } carts[] = {
        {"ADAE", 5, 0x022338FCu}, {"APAE", 5, 0x022338FCu}, {"CPUF", 0, 0x0224201Cu}, {"CPUD", 0, 0x02241FDCu},
        {"CPUI", 0, 0x02241EB0u}, {"ADAI", 5, 0x02233A70u}, {"APAI", 5, 0x02233A70u},
        {"ADAE", 13, 0x022338FCu}, {"APAE", 13, 0x022338FCu},
    };
    for (const auto& c : carts) {
        const PkNdsFieldGame* g = pk_nds_field_game(c.code, c.rev);
        CHECK(g != nullptr, "no field game for %s", c.code);
        if (!g) continue;
        clearMem();
        const uint32_t s0 = c.at + 0x102u, s1 = c.at + 0x104u, s2 = c.at + 0x142u;
        write16(s0, 0x9901u);
        write16(s1, 0x1C20u);
        write16(s2, 0x9901u);
        bool in = false;
        for (int i = 0; i < 8 && !in; i++) in = pk_nds_exp_share_tick(g, 2, 0x3u, false, read32, write32, write16);
        CHECK(in && read16(s0) == 0x2101u && read16(s1) == 0x1C00u && read16(s2) == 0x2101u, "%s: FULL EXP not in", c.code);
        CHECK(!pk_nds_exp_share_tick(g, 1, 0x3u, true, read32, write32, write16), "%s: SPLIT should take it out", c.code);
        CHECK(read16(s0) == 0x9901u && read16(s1) == 0x1C20u && read16(s2) == 0x9901u, "%s: not put back", c.code);
    }
}

// MODERN (mode 3) on the Gen 4 carts: FULL EXP's sites, plus GetExp's: which party slots it pays (all but eggs) and how much
// (the ones that fought the whole, the rest half). It needs the game's own who-fought masks, so it never marks them.
// [calc]: BtlCmd_CalcExpGain; [getExp]: from there to GetExp's first place; [dp]: Diamond / Pearl's stack slots and item effect.
void checkGen4ModernExp(const char* code, int revision, uint32_t calc, uint32_t getExp, bool dp = false) {
    const PkNdsFieldGame* g = pk_nds_field_game(code, revision);
    CHECK(g != nullptr, "%s: expected a field game", code);
    if (!g) return;
    clearMem();
    const uint32_t full[3] = {calc + 0x102, calc + 0x104, calc + 0x142};
    const uint16_t fullOrig[3] = {0x9901, 0x1C20, 0x9901}, fullOurs[3] = {0x2101, 0x1C00, 0x2101};
    const uint32_t first = calc + getExp;
    const uint32_t select[4] = {first, first + 0xA, first + 0xC, first + 0xE};
    const uint16_t selectOrig[4] = {0x2106, 0x0400, 0x0C00, 0x2101}, selectOurs[4] = {0x214C, 0x2800, 0xD017, 0xE00F};
    const uint32_t pay = first + 0x16C;
    const uint16_t payOrig4[16] = {0x4208, 0xD003, 0x9809, 0x309C, 0x6800, 0x900E, 0x9806, 0x2833,
                                   0xD106, 0x9809, 0x30A0, 0x9009, 0x6801, 0x980E, 0x1840, 0x900E};
    const uint16_t payOurs4[16] = {0x9A09, 0x329C, 0x6812, 0x4208, 0xD102, 0x0852, 0xD100, 0x2201,
                                   0x9806, 0x2833, 0xD103, 0x9909, 0x31A0, 0x6809, 0x1852, 0x920E};
    const uint16_t payOrigDp[16] = {0x4208, 0xD003, 0x9808, 0x309C, 0x6800, 0x900D, 0x9806, 0x2832,
                                    0xD106, 0x9808, 0x30A0, 0x9008, 0x6801, 0x980D, 0x1840, 0x900D};
    const uint16_t payOursDp[16] = {0x9A08, 0x329C, 0x6812, 0x4208, 0xD102, 0x0852, 0xD100, 0x2201,
                                    0x9806, 0x2832, 0xD103, 0x9908, 0x31A0, 0x6809, 0x1852, 0x920D};
    const uint16_t* payOrig = dp ? payOrigDp : payOrig4;
    const uint16_t* payOurs = dp ? payOursDp : payOurs4;
    auto plant = [&]() {
        // BtlCmd_CalcExpGain's own start and the halving before its first division: what a cart without an address is found by.
        const uint16_t start[4] = {0xB5F8, 0xB082, 0x1C0D, 0x1C07};
        for (int i = 0; i < 4; i++) write16(calc + i * 2, start[i]);
        write16(calc + 0x100, 0x0844);
        for (int i = 0; i < 3; i++) write16(full[i], fullOrig[i]);
        for (int i = 0; i < 4; i++) write16(select[i], selectOrig[i]);
        for (int i = 0; i < 16; i++) write16(pay + i * 2, payOrig[i]);
    };
    auto has = [&](const uint16_t* f, const uint16_t* s, const uint16_t* p) {
        for (int i = 0; i < 3; i++) if (read16(full[i]) != f[i]) return false;
        for (int i = 0; i < 4; i++) if (read16(select[i]) != s[i]) return false;
        for (int i = 0; i < 16; i++) if (read16(pay + i * 2) != p[i]) return false;
        return true;
    };
    auto tick = [&](int mode, int frames) {
        bool in = false;
        for (int i = 0; i < frames; i++) in = pk_nds_exp_share_tick(g, mode, 0x1Fu, false, read32, write32, write16);
        return in;
    };
    plant();
    CHECK(!tick(3, 1) && has(fullOrig, selectOrig, payOrig), "%s: MODERN went in before the code had settled", code);
    CHECK(tick(3, 5) && has(fullOurs, selectOurs, payOurs), "%s: MODERN not in", code);
    CHECK(tick(2, 1) && has(fullOurs, selectOrig, payOrig), "%s: MODERN to FULL EXP: only GetExp's code goes back", code);
    CHECK(tick(3, 5) && has(fullOurs, selectOurs, payOurs), "%s: FULL EXP to MODERN", code);
    CHECK(!tick(1, 1) && has(fullOrig, selectOrig, payOrig), "%s: MODERN to SPLIT", code);
    tick(3, 5);
    CHECK(!tick(0, 1) && has(fullOrig, selectOrig, payOrig), "%s: MODERN to OFF (also after a state saved with it)", code);

    // A GetExp that isn't the cart's: nothing of it is touched, FULL EXP's part runs.
    plant();
    write16(pay + 6, 0x1234);
    CHECK(tick(3, 6), "%s: FULL EXP should stand in", code);
    CHECK(read16(select[0]) == selectOrig[0] && read16(pay) == payOrig[0] && read16(full[0]) == fullOurs[0], "%s: an unknown GetExp was changed", code);
    tick(0, 1);
}

void testGen4ModernExp() {
    // Read on the carts (HeartGold) and in pret's disassemblies (Platinum rev 1, Diamond rev 5).
    checkGen4ModernExp("IPKE", 0, 0x0223E6A0u, 0x723C);
    checkGen4ModernExp("IPKE", 10, 0x0223E6A0u, 0x723C);
    checkGen4ModernExp("IPKD", 0, 0x0223E680u, 0x723C);
    checkGen4ModernExp("CPUE", 1, 0x02241D34u, 0x7184);
    checkGen4ModernExp("ADAE", 5, 0x022338FCu, 0x6EE4, true);
    checkGen4ModernExp("APAE", 5, 0x022338FCu, 0x6EE4, true);
    // The same code at the other carts' own addresses.
    checkGen4ModernExp("CPUE", 0, 0x02241D34u, 0x7184);
    checkGen4ModernExp("CPUF", 0, 0x0224201Cu, 0x7184);
    checkGen4ModernExp("CPUS", 0, 0x0224203Cu, 0x7184);
    checkGen4ModernExp("IPKF", 0, 0x0223E6C0u, 0x723C);
    checkGen4ModernExp("IPGS", 0, 0x0223E6E0u, 0x723C);
    checkGen4ModernExp("IPKI", 0, 0x0223E640u, 0x723C);
    checkGen4ModernExp("IPGK", 0, 0x0223F0A4u, 0x723C);
    checkGen4ModernExp("IPKJ", 0, 0x0223DBE8u, 0x723C);
    // GetExp a little off its usual distance (Platinum Kaizo's is 0x1C further).
    checkGen4ModernExp("CPUE", 1, 0x02241D34u, 0x7184 + 0x1C);
    checkGen4ModernExp("IPKJ", 0, 0x0223DBE8u, 0x723C - 0x40);
    // German Platinum's worked-out address, and Diamond / Pearl's other languages.
    checkGen4ModernExp("CPUD", 0, 0x02241FDCu, 0x7184);
    checkGen4ModernExp("CPUI", 0, 0x02241EB0u, 0x7184);
    checkGen4ModernExp("ADAE", 13, 0x022338FCu, 0x6EE4, true);
    checkGen4ModernExp("ADAI", 5, 0x02233A70u, 0x6EE4, true);
    checkGen4ModernExp("APAF", 5, 0x02233BFCu, 0x6EE4, true);
    checkGen4ModernExp("ADAS", 5, 0x02233C1Cu, 0x6EE4, true);
    checkGen4ModernExp("APAD", 5, 0x02233AD0u, 0x6EE4, true);
    checkGen4ModernExp("ADAK", 0, 0x02233A70u, 0x6EE4, true);
}

void testGen5FullExpRestoredOnFreshCoreWhenOff() {
    const PkNdsFieldGame* black = pk_nds_field_game("IRBO", 0);
    CHECK(black != nullptr, "expected Black field game");
    if (!black) return;
    clearMem();

    const uint32_t s0 = 0x021CB368u;
    const uint32_t s1 = 0x021CB3EEu;
    write16(s0, 0x46C0u); // THUMB_NOP
    write16(s1, 0x2101u); // movs r1, #1
    write16Count = 0;

    // Fresh core (patched = false) with mode = 0 restores Gen 5 original instructions.
    bool stillPatched = pk_nds_exp_share_tick(black, 0, 0, /*patched=*/false, read32, write32, write16);
    CHECK(!stillPatched, "Gen 5 mode=0 should return false");
    CHECK(write16Count == 2, "expected 2 writes restoring Gen 5 FULL EXP, got %d", write16Count);
    CHECK(read16(s0) == 0x1A09u && read16(s1) == 0x1C31u, "Gen 5 originals not restored");
}

void testGen4WildRatesRestoredAfterStateLoadResetOnSameMap() {
    const PkNdsFieldGame* plat = pk_nds_field_game("CPUE", 1);
    CHECK(plat != nullptr, "expected Platinum field game");
    if (!plat) return;
    clearMem();

    const uint32_t fs = 0x02100000u;
    const uint32_t pm = 0x02101000u;
    const uint32_t parent = 0x02102000u;
    const uint32_t mapData = 0x02103000u;
    const uint32_t loc = 0x02104000u;
    const uint32_t mapId = 42u;

    write32(plat->fieldSystemPtr, fs);
    write32(fs + plat->offProcessManager, pm);
    write32(pm, parent);
    write32(pm + 4, 0);
    write32(pm + 8, 0);
    write32(fs + plat->offTask, 0);
    write32(fs + plat->offRunningFieldMap, 1);
    write32(fs + plat->offMapHeaderData, mapData);
    write32(fs + plat->offLocation, loc);
    write32(loc, mapId);
    write32(mapData + plat->offGrassRate, 30u);
    write32(mapData + plat->offSurfRate, 15u);

    const int32_t rates[3] = { (int32_t) mapId, 30, 15 };
    pk_nds_field_reset_wild();
    pk_nds_field_set_rates(rates, 1);

    // Frame 1 with WILD ENCOUNTERS ON: marks (mapData, mapId) as already checked.
    int bits = pk_nds_field_state(plat, read32, write32, /*wildOff=*/0);
    CHECK((bits & PK_NDS_FIELD_KNOWN) != 0, "expected KNOWN bit");
    CHECK((bits & PK_NDS_FIELD_WILD_HELD) == 0, "expected WILD_HELD clear");
    CHECK(read32(mapData + plat->offGrassRate) == 30u && read32(mapData + plat->offSurfRate) == 15u, "initial rates changed");

    // Simulate loading a state saved on the SAME map (same mapData/mapId) while WILD ENCOUNTERS was OFF.
    write32(mapData + plat->offGrassRate, 0u);
    write32(mapData + plat->offSurfRate, 0u);
    pk_nds_field_reset_wild();

    // Next frame with WILD ENCOUNTERS ON must immediately restore cart rates for mapId.
    bits = pk_nds_field_state(plat, read32, write32, /*wildOff=*/0);
    CHECK((bits & PK_NDS_FIELD_WILD_HELD) == 0, "expected WILD_HELD clear after state load");
    CHECK(read32(mapData + plat->offGrassRate) == 30u, "Gen 4 grass rate not restored: %u", read32(mapData + plat->offGrassRate));
    CHECK(read32(mapData + plat->offSurfRate) == 15u, "Gen 4 surf rate not restored: %u", read32(mapData + plat->offSurfRate));
}

void testGen4WildPinHealedAfterStateLoadWithNoPin() {
    const PkNdsFieldGame* plat = pk_nds_field_game("CPUE", 1);
    CHECK(plat != nullptr, "expected Platinum field game");
    if (!plat) return;
    clearMem();

    const uint32_t fs = 0x02100000u, pm = 0x02101000u, parent = 0x02102000u, mapData = 0x02103000u, loc = 0x02104000u;
    const uint32_t mapId = 42u;
    write32(plat->fieldSystemPtr, fs);
    write32(fs + plat->offProcessManager, pm);
    write32(pm, parent);
    write32(fs + plat->offRunningFieldMap, 1);
    write32(fs + plat->offMapHeaderData, mapData);
    write32(fs + plat->offLocation, loc);
    write32(loc, mapId);
    const uint32_t table = mapData + plat->offGrassRate;
    write32(table, 30u);
    write16(table + 8, 41u);    // a checked slot: the cart's species
    write16(table + 0x40, 7u);  // a stand-in word: taken whatever it holds
    pk_nds_field_reset_wild();

    // The pin goes in on a field frame.
    const uint32_t triples[6] = { 8u | 2u << 16 | 1u << 24, 41u, 63u, 0x40u | 2u << 16, 7u, 63u };
    pk_nds_field_set_wild_pin_writes((int) mapId, triples, 2);
    pk_nds_field_state(plat, read32, write32, 0);
    CHECK(read16(table + 8) == 63u && read16(table + 0x40) == 63u, "Gen 4 pin didn't go in");

    // Take it out: the game's own values come back.
    pk_nds_field_set_wild_pin_writes(-1, nullptr, 0);
    pk_nds_field_state(plat, read32, write32, 0);
    CHECK(read16(table + 8) == 41u && read16(table + 0x40) == 7u, "Gen 4 pin didn't come out");

    // A state made while it was in, loaded with no pin on: the pin's values are in RAM again, and go.
    write16(table + 8, 63u);
    write16(table + 0x40, 63u);
    pk_nds_field_reset_wild();
    pk_nds_field_state(plat, read32, write32, 0);
    CHECK(read16(table + 8) == 41u, "Gen 4 checked slot not healed: %u", read16(table + 8));
    CHECK(read16(table + 0x40) == 7u, "Gen 4 stand-in word not healed: %u", read16(table + 0x40));

    // The same state loaded with another pin asked for on the map: healed first, then the new one goes in.
    write16(table + 8, 63u);
    write16(table + 0x40, 63u);
    pk_nds_field_reset_wild();
    const uint32_t other[3] = { 8u | 2u << 16 | 1u << 24, 41u, 74u };
    pk_nds_field_set_wild_pin_writes((int) mapId, other, 1);
    pk_nds_field_state(plat, read32, write32, 0);
    CHECK(pk_nds_field_wild_pin_state() == 2 && read16(table + 8) == 74u, "new Gen 4 pin refused after a stale one: %u", read16(table + 8));
    CHECK(read16(table + 0x40) == 7u, "Gen 4 stand-in word not healed under a new pin: %u", read16(table + 0x40));
    pk_nds_field_set_wild_pin_writes(-1, nullptr, 0);
    pk_nds_field_state(plat, read32, write32, 0);
    CHECK(read16(table + 8) == 41u, "second Gen 4 pin didn't come out");
}

// OTHER VERSION: a differing slot of the map's loaded table holds either version's species, about as often; other slots, and a
// slot holding neither species, stay. Off, this game's species is back for good, also in a state saved while it was on.
void testOtherVersionRollsBothSpecies() {
    const PkNdsFieldGame* hg = pk_nds_field_game("IPKE", 0);
    CHECK(hg != nullptr && hg->rateBytes, "expected HeartGold field game");
    if (!hg) return;
    clearMem();

    const uint32_t fs = 0x02100000u, pm = 0x02101000u, parent = 0x02102000u, mapData = 0x02103000u, loc = 0x02104000u;
    const uint32_t mapId = 42u;
    write32(hg->fieldSystemPtr, fs);
    write32(fs + hg->offProcessManager, pm);
    write32(pm, parent);
    write32(fs + hg->offRunningFieldMap, 1);
    write32(fs + hg->offMapHeaderData, mapData);
    write32(fs + hg->offLocation, loc);
    write32(loc, mapId);
    const uint32_t table = mapData + hg->offGrassRate;
    pk_nds_field_reset_wild();
    write16(table + 20, 41u);
    write16(table + 22, 19u);    // not a differing slot
    write16(table + 24, 77u);    // a differing slot holding neither version's species
    const int32_t quads[8] = { (int32_t) mapId, 20, 41, 165, (int32_t) mapId, 24, 41, 165 };
    pk_nds_field_set_other_version(quads, 2, 1);

    int own = 0, other = 0;
    const int rolls = 400;
    for (int i = 0; i < rolls; i++) {
        for (int f = 0; f < 120; f++) pk_nds_field_state(hg, read32, write32, 0);
        const uint32_t now = read16(table + 20);
        own += now == 41u;
        other += now == 165u;
    }
    CHECK(own + other == rolls && own > rolls * 2 / 5 && other > rolls * 2 / 5, "own %d, other %d of %d rolls", own, other, rolls);
    CHECK(read16(table + 22) == 19u && read16(table + 24) == 77u, "slots that aren't the two versions' were touched");

    for (int f = 0; f < 4800 && read16(table + 20) != 165u; f++) pk_nds_field_state(hg, read32, write32, 0);
    CHECK(read16(table + 20) == 165u, "never rolled the other's species");
    pk_nds_field_set_other_version(quads, 2, 0);
    for (int f = 0; f < 1200; f++) {
        pk_nds_field_state(hg, read32, write32, 0);
        CHECK(read16(table + 20) == 41u, "off, but the slot holds %u", (unsigned) read16(table + 20));
    }
    CHECK(read16(table + 22) == 19u && read16(table + 24) == 77u, "turning it off touched other slots");

    // A state saved while it was on, loaded while it's off.
    write16(table + 20, 165u);
    pk_nds_field_reset_wild();
    pk_nds_field_state(hg, read32, write32, 0);
    CHECK(read16(table + 20) == 41u, "a loaded state kept the other's species: %u", (unsigned) read16(table + 20));
    pk_nds_field_set_other_version(nullptr, 0, 0);
}

// The slots are the process's: the next game's start gives its own (none), so nothing of the last one's is rolled in it.
void testOtherVersionEndsWithItsGame() {
    const PkNdsFieldGame* de = pk_nds_field_game("IPKD", 0);
    CHECK(de != nullptr && de->rateBytes, "expected German HeartGold field game");
    if (!de) return;
    clearMem();
    const uint32_t fs = 0x02100000u, pm = 0x02101000u, parent = 0x02102000u, mapData = 0x02103000u, loc = 0x02104000u;
    const uint32_t mapId = 42u;
    const int32_t quads[4] = { (int32_t) mapId, 20, 41, 165 };
    pk_nds_field_set_other_version(quads, 1, 1);

    pk_nds_field_set_other_version(nullptr, 0, 0);   // what the app sends as a game without it starts
    pk_nds_field_reset_wild();
    write32(de->fieldSystemPtr, fs);
    write32(fs + de->offProcessManager, pm);
    write32(pm, parent);
    write32(fs + de->offRunningFieldMap, 1);
    write32(fs + de->offMapHeaderData, mapData);
    write32(fs + de->offLocation, loc);
    write32(loc, mapId);
    const uint32_t slot = mapData + de->offGrassRate + 20;
    write16(slot, 41u);
    int replaced = 0;
    for (int f = 0; f < 1200; f++) {
        pk_nds_field_state(de, read32, write32, 0);
        replaced += read16(slot) != 41u;
    }
    CHECK(replaced == 0, "the last game's species for %d of 1200 frames", replaced);
}

void testWildPinOverOtherVersionsSpecies() {
    const PkNdsFieldGame* hg = pk_nds_field_game("IPKE", 0);
    CHECK(hg != nullptr && hg->rateBytes, "expected HeartGold field game");
    if (!hg) return;
    clearMem();

    const uint32_t fs = 0x02100000u, pm = 0x02101000u, parent = 0x02102000u, mapData = 0x02103000u, loc = 0x02104000u;
    const uint32_t mapId = 42u;
    write32(hg->fieldSystemPtr, fs);
    write32(fs + hg->offProcessManager, pm);
    write32(pm, parent);
    write32(fs + hg->offRunningFieldMap, 1);
    write32(fs + hg->offMapHeaderData, mapData);
    write32(fs + hg->offLocation, loc);
    write32(loc, mapId);
    const uint32_t table = mapData + hg->offGrassRate;
    pk_nds_field_reset_wild();
    const int32_t quads[4] = { (int32_t) mapId, 20, 41, 165 };
    pk_nds_field_set_other_version(quads, 1, 1);

    // The other version's species sits in the slot the pin checks: the pin still goes in, and the cart's own comes back.
    write16(table + 20, 165u);
    const uint32_t triples[3] = { 20u | 2u << 16 | 1u << 24, 41u, 63u };
    pk_nds_field_set_wild_pin_writes((int) mapId, triples, 1);
    pk_nds_field_state(hg, read32, write32, 0);
    CHECK(pk_nds_field_wild_pin_state() == 2 && read16(table + 20) == 63u, "pin refused over the other version's species: %u", read16(table + 20));
    pk_nds_field_set_other_version(quads, 1, 0);
    pk_nds_field_state(hg, read32, write32, 0);
    CHECK(read16(table + 20) == 63u, "turning OTHER VERSION off took the pin's species out: %u", read16(table + 20));
    pk_nds_field_set_wild_pin_writes(-1, nullptr, 0);
    pk_nds_field_state(hg, read32, write32, 0);
    CHECK(read16(table + 20) == 41u, "the cart's species not back after the pin: %u", read16(table + 20));
    pk_nds_field_set_other_version(nullptr, 0, 0);
}

// A door in Black / White and their sequels (White 2, headless): no process for a few frames, then the field's own with its map
// still loading. Still the overworld, busy: as a menu screen, EXPAND fell back to the 4:3 and the touch screen floated in.
// Black / White's Dowsing Machine (field_subscreen.c's kind 6) is on the touch screen while the player walks.
void testGen5DowsingSitsBesideTheGame() {
    for (const char* code : { "IRBO", "IRAO", "IREO", "IRDO" }) {
        const PkNdsFieldGame* g = pk_nds_field_game(code, 0);
        CHECK(g != nullptr, "expected the field game of %s", code);
        if (!g) continue;
        clearMem();
        const uint32_t gs = 0x02200000u, ps = 0x02201000u, proc = 0x02202000u, map = 0x02203000u, sub = 0x02204000u;
        write32(g->fieldSystemPtr, gs);
        write32(gs + g->offProcSys, ps);
        write32(ps + g->offCurrentProc, proc);
        write32(proc + g->offProcOverlay, (uint32_t) g->fieldOverlay);
        write32(gs + g->offFieldMap, map);
        write32(map + 0x24, sub);
        write32(sub + 0x14, map);
        auto bits = [&](uint32_t kind) {
            write32(sub, kind);
            return pk_nds_field_state(g, read32, write32, 0) & (PK_NDS_FIELD_SCREEN | PK_NDS_FIELD_TOUCH | PK_NDS_FIELD_TOUCH_BESIDE);
        };
        pk_nds_field_reset_wild();
        CHECK(bits(0) == PK_NDS_FIELD_SCREEN, "%s: the C-Gear", code);
        CHECK(bits(6) == (PK_NDS_FIELD_SCREEN | PK_NDS_FIELD_TOUCH_BESIDE), "%s: the Dowsing Machine", code);
        write32(sub + 0x14, 0);
        CHECK(bits(6) == PK_NDS_FIELD_SCREEN, "%s: not the field map's object", code);
    }
}

void testGen5DoorStaysTheField() {
    const int warp = PK_NDS_FIELD_SCREEN | PK_NDS_FIELD_LOCKED, menu = PK_NDS_FIELD_MENU | PK_NDS_FIELD_TOUCH;
    for (const char* code : { "IRBO", "IRDO" }) {
        const PkNdsFieldGame* g = pk_nds_field_game(code, 0);
        CHECK(g != nullptr, "expected the field game of %s", code);
        if (!g) continue;
        clearMem();
        const uint32_t gs = 0x02200000u, ps = 0x02201000u, proc = 0x02202000u, map = 0x02203000u;
        write32(g->fieldSystemPtr, gs);
        write32(gs + g->offProcSys, ps);
        auto scene = [&](bool running, int overlay, bool mapUp) {
            write32(ps + g->offCurrentProc, running ? proc : 0);
            write32(proc + g->offProcOverlay, (uint32_t) overlay);
            write32(gs + g->offFieldMap, mapUp ? map : 0);
            return pk_nds_field_state(g, read32, write32, 0);
        };
        pk_nds_field_reset_wild();
        CHECK(!(scene(true, g->fieldOverlay, false) & warp & PK_NDS_FIELD_SCREEN), "%s: a map loading from nothing isn't a door", code);
        CHECK(scene(true, g->fieldOverlay, true) & PK_NDS_FIELD_SCREEN, "%s: the overworld", code);
        for (int i = 0; i < 12; i++) CHECK((scene(false, 0, false) & (warp | menu)) == warp, "%s: a door, no process", code);
        for (int i = 0; i < 95; i++) CHECK((scene(true, g->fieldOverlay, false) & (warp | menu)) == warp, "%s: a door, loading", code);
        CHECK(!(scene(true, g->fieldOverlay, true) & PK_NDS_FIELD_LOCKED), "%s: the new map", code);
        // A menu's own screen, and the map loading again after it: as before.
        const int page = g->fieldOverlay + 1000;
        CHECK((scene(true, page, false) & (PK_NDS_FIELD_SCREEN | menu)) == menu, "%s: a menu screen", code);
        CHECK((scene(true, g->fieldOverlay, false) & (PK_NDS_FIELD_SCREEN | menu)) == menu, "%s: back from a menu", code);
        scene(true, g->fieldOverlay, true);
        CHECK(scene(true, g->battleOverlay, false) & PK_NDS_FIELD_BATTLE, "%s: a battle", code);
        CHECK(!(scene(true, g->fieldOverlay, false) & (PK_NDS_FIELD_SCREEN | menu)), "%s: back from a battle", code);
    }
}

void testGen5WildRatesRestoredAfterStateLoadResetOnSameZone() {
    const PkNdsFieldGame* black = pk_nds_field_game("IRBO", 0);
    CHECK(black != nullptr, "expected Black field game");
    if (!black) return;
    clearMem();

    const uint32_t gs = 0x02100000u;
    const uint32_t ps = 0x02101000u;
    const uint32_t proc = 0x02102000u;
    const uint32_t fieldMap = 0x02103000u;
    const uint32_t gd = 0x02104000u;
    const uint32_t ev = 0x02105000u;
    const uint32_t zone = 17u;
    const uint32_t w0Orig = 0x000A141Eu;
    const uint32_t w1Orig = 0xAA00050Au; // top byte 0xAA is flag byte, lower 24 bits are rates 4-6

    write32(black->fieldSystemPtr, gs);
    write32(gs + black->offProcSys, ps);
    write32(ps + black->offCurrentProc, proc);
    write32(proc + black->offProcOverlay, (uint32_t) black->fieldOverlay);
    write32(gs + black->offFieldMap, fieldMap);
    write32(gs + black->offEvent, 0);
    write32(gs + black->offGameData, gd);
    write32(gd + black->offZone, zone);
    write32(gd + black->offEventData, ev);
    write32(ev + black->offEncounterRates, w0Orig);
    write32(ev + black->offEncounterRates + 4, w1Orig);

    const int32_t rates[3] = { (int32_t) zone, (int32_t) w0Orig, (int32_t) (w1Orig & 0x00FFFFFFu) };
    pk_nds_field_reset_wild();
    pk_nds_field_set_rates(rates, 1);

    // Frame 1 with WILD ENCOUNTERS ON marks (table, zone) checked.
    int bits = pk_nds_field_state(black, read32, write32, /*wildOff=*/0);
    CHECK((bits & PK_NDS_FIELD_KNOWN) != 0, "expected Gen 5 KNOWN bit");
    CHECK(read32(ev + black->offEncounterRates) == w0Orig, "initial Gen 5 w0 changed");

    // Simulate loading a state saved in the SAME zone with WILD ENCOUNTERS OFF (table zeroed, flag byte preserved).
    write32(ev + black->offEncounterRates, 0u);
    write32(ev + black->offEncounterRates + 4, 0xAA000000u);
    pk_nds_field_reset_wild();

    // Next frame with WILD ENCOUNTERS ON restores all 7 rate bytes while preserving the flag byte (0xAA).
    bits = pk_nds_field_state(black, read32, write32, /*wildOff=*/0);
    CHECK((bits & PK_NDS_FIELD_WILD_HELD) == 0, "expected Gen 5 WILD_HELD clear");
    CHECK(read32(ev + black->offEncounterRates) == w0Orig, "Gen 5 w0 not restored: 0x%08X", read32(ev + black->offEncounterRates));
    CHECK(read32(ev + black->offEncounterRates + 4) == w1Orig, "Gen 5 w1 not restored: 0x%08X", read32(ev + black->offEncounterRates + 4));
}

// WILD ENCOUNTERS OFF from a frame where the table still read 0 (a zone loading: its id came in before its table), then the
// game loads the table while it's held: ON puts that back, not the zeros the hold began on. No cart rates for the zone, as
// in a hack whose table this app doesn't know (players' reports: no wild Pokemon after turning it back on).
void testWildRatesLoadedDuringTheHoldGoBack() {
    const PkNdsFieldGame* plat = pk_nds_field_game("CPUE", 1);
    const PkNdsFieldGame* black = pk_nds_field_game("IRBO", 0);
    CHECK(plat && black, "expected Platinum and Black field games");
    if (!plat || !black) return;

    clearMem();
    const uint32_t fs = 0x02100000u, pm = 0x02101000u, parent = 0x02102000u, mapData = 0x02103000u, loc = 0x02104000u;
    write32(plat->fieldSystemPtr, fs);
    write32(fs + plat->offProcessManager, pm);
    write32(pm, parent);
    write32(fs + plat->offRunningFieldMap, 1);
    write32(fs + plat->offMapHeaderData, mapData);
    write32(fs + plat->offLocation, loc);
    write32(loc, 42u);
    pk_nds_field_reset_wild();
    pk_nds_field_set_rates(nullptr, 0);
    pk_nds_field_state(plat, read32, write32, /*wildOff=*/1);            // held at 0: the table isn't in yet
    write32(mapData + plat->offGrassRate, 30u);                          // the game loads it
    write32(mapData + plat->offSurfRate, 15u);
    int bits = pk_nds_field_state(plat, read32, write32, /*wildOff=*/1);
    CHECK((bits & PK_NDS_FIELD_WILD_HELD) && read32(mapData + plat->offGrassRate) == 0u, "Gen 4 rates not held at 0");
    pk_nds_field_state(plat, read32, write32, /*wildOff=*/0);
    CHECK(read32(mapData + plat->offGrassRate) == 30u && read32(mapData + plat->offSurfRate) == 15u,
          "Gen 4 rates loaded during the hold not put back: %u %u", read32(mapData + plat->offGrassRate), read32(mapData + plat->offSurfRate));

    clearMem();
    const uint32_t gs = 0x02100000u, ps = 0x02101000u, proc = 0x02102000u, fieldMap = 0x02103000u, gd = 0x02104000u, ev = 0x02105000u;
    write32(black->fieldSystemPtr, gs);
    write32(gs + black->offProcSys, ps);
    write32(ps + black->offCurrentProc, proc);
    write32(proc + black->offProcOverlay, (uint32_t) black->fieldOverlay);
    write32(gs + black->offFieldMap, fieldMap);
    write32(gs + black->offGameData, gd);
    write32(gd + black->offZone, 17u);
    write32(gd + black->offEventData, ev);
    write32(ev + black->offEncounterRates + 4, 0xAA000000u);
    pk_nds_field_reset_wild();
    pk_nds_field_set_rates(nullptr, 0);
    pk_nds_field_state(black, read32, write32, /*wildOff=*/1);
    write32(ev + black->offEncounterRates, 0x000A141Eu);
    write32(ev + black->offEncounterRates + 4, 0xAA00050Au);
    bits = pk_nds_field_state(black, read32, write32, /*wildOff=*/1);
    CHECK((bits & PK_NDS_FIELD_WILD_HELD) && read32(ev + black->offEncounterRates) == 0u
              && read32(ev + black->offEncounterRates + 4) == 0xAA000000u, "Gen 5 rates not held at 0");
    pk_nds_field_state(black, read32, write32, /*wildOff=*/0);
    CHECK(read32(ev + black->offEncounterRates) == 0x000A141Eu && read32(ev + black->offEncounterRates + 4) == 0xAA00050Au,
          "Gen 5 rates loaded during the hold not put back: 0x%08X 0x%08X", read32(ev + black->offEncounterRates),
          read32(ev + black->offEncounterRates + 4));
}

void testGen4ActionCancelUnhooksArmedJobBeforeStateCapture() {
    const PkNdsFieldGame* plat = pk_nds_field_game("CPUE", 1);
    CHECK(plat != nullptr, "expected Platinum field game");
    if (!plat) return;
    clearMem();
    pk_nds_call_reset();

    const uint32_t fs = 0x02100000u;
    const uint32_t pm = 0x02101000u;
    const uint32_t parent = 0x02102000u;
    write32(plat->fieldSystemPtr, fs);
    write32(fs + plat->offProcessManager, pm);
    write32(pm, parent);
    write32(pm + 4, 0);
    write32(pm + 8, 0);
    write32(fs + plat->offTask, 0);
    write32(fs + plat->offRunningFieldMap, 1);
    write32(parent + 4, plat->fieldMapMain);

    PkNdsCallMemory mem = fakeCallMemory();
    const uint32_t args[4] = {0, 0, 0, 0};
    int seq = pk_nds_call_action(mem, plat, PK_NDS_ACTION_PC, args);
    CHECK(seq > 0, "expected armed Gen 4 PC action seq > 0, got %d", seq);
    CHECK(read32(parent + 4) == PK_NDS_HOOK_ADDR, "expected hook installed at parent+4, got 0x%08X", read32(parent + 4));
    CHECK(pk_nds_call_status(seq) == 0, "expected pending status 0, got %d", pk_nds_call_status(seq));

    // Cancelling before state capture / rewind / teardown immediately unhooks parent+4 and marks failed,
    // while preserving PK_NDS_JOB intact in ITCM (safe even if ARM9 entered the 3-instruction hook prologue).
    PkNdsJob beforeFirstCancel = {};
    mem.readItcm(mem.context, PK_NDS_JOB, &beforeFirstCancel, sizeof(beforeFirstCancel));
    pk_nds_call_cancel(mem, plat);
    CHECK(read32(parent + 4) == plat->fieldMapMain, "expected parent+4 restored to 0x%08X, got 0x%08X",
          plat->fieldMapMain, read32(parent + 4));
    CHECK(pk_nds_call_status(seq) == -1, "expected cancelled job status -1, got %d", pk_nds_call_status(seq));
    PkNdsJob afterUnhook = {};
    mem.readItcm(mem.context, PK_NDS_JOB, &afterUnhook, sizeof(afterUnhook));
    CHECK(memcmp(&beforeFirstCancel, &afterUnhook, sizeof(PkNdsJob)) == 0,
          "expected PK_NDS_JOB preserved intact during live cancel when unhook restores callback");

    // If the guest ARM9 hook already restored parent+4 (unfinished job in flight), pk_nds_call_cancel also preserves PK_NDS_JOB.
    int seq2 = pk_nds_call_action(mem, plat, PK_NDS_ACTION_PC, args);
    CHECK(seq2 > seq, "expected fresh action after cancel, got %d", seq2);
    PkNdsJob beforeCancel = {};
    mem.readItcm(mem.context, PK_NDS_JOB, &beforeCancel, sizeof(beforeCancel));
    CHECK(beforeCancel.seq == (uint32_t) seq2 && beforeCancel.done == 0, "expected armed unfinished job in ITCM");
    // Simulate ARM9 hook entry having already restored *(u32*)j->slot = orig while still executing ops (done == 0).
    write32(parent + 4, plat->fieldMapMain);
    pk_nds_call_cancel(mem, plat);
    PkNdsJob afterMidFlightCancel = {};
    mem.readItcm(mem.context, PK_NDS_JOB, &afterMidFlightCancel, sizeof(afterMidFlightCancel));
    CHECK(memcmp(&beforeCancel, &afterMidFlightCancel, sizeof(PkNdsJob)) == 0,
          "expected PK_NDS_JOB preserved intact when guest hook already restored callback");
    CHECK(read32(parent + 4) == plat->fieldMapMain, "expected parent+4 to remain plat->fieldMapMain");
}

void testDisarmLoadedRestoresArmedHookFromSavestateOnFreshCore() {
    // 1) Gen 4 (Platinum): armed PC hook serialized in Main RAM + ITCM loaded into a fresh core (empty host pending).
    const PkNdsFieldGame* plat = pk_nds_field_game("CPUE", 1);
    CHECK(plat != nullptr, "expected Platinum field game");
    if (!plat) return;
    clearMem();
    pk_nds_call_reset();

    const uint32_t fs = 0x02100000u;
    const uint32_t pm = 0x02101000u;
    const uint32_t parent = 0x02102000u;
    write32(plat->fieldSystemPtr, fs);
    write32(fs + plat->offProcessManager, pm);
    write32(pm, parent);
    write32(pm + 4, 0);
    write32(pm + 8, 0);
    write32(fs + plat->offTask, 0);
    write32(fs + plat->offRunningFieldMap, 1);
    write32(parent + 4, plat->fieldMapMain);

    PkNdsCallMemory mem = fakeCallMemory();
    const uint32_t args[4] = {0, 0, 0, 0};
    int seq = pk_nds_call_action(mem, plat, PK_NDS_ACTION_PC, args);
    CHECK(seq > 0, "expected Gen 4 armed action before simulated state capture");
    CHECK(read32(parent + 4) == PK_NDS_HOOK_ADDR, "expected Gen 4 hook armed in Main RAM");

    // Simulate loading that savestate on a fresh core: host pending metadata is empty, RAM+ITCM still hold the hook.
    pk_nds_call_reset();
    CHECK(pk_nds_call_disarm_loaded(mem, plat), "expected Gen 4 disarm_loaded to disarm serialized hook");
    CHECK(read32(parent + 4) == plat->fieldMapMain, "expected Gen 4 orig callback 0x%08X restored, got 0x%08X",
          plat->fieldMapMain, read32(parent + 4));
    PkNdsJob cleared = {};
    mem.readItcm(mem.context, PK_NDS_JOB, &cleared, sizeof(cleared));
    CHECK(cleared.seq == 0 && cleared.slot == 0 && cleared.orig == 0,
          "expected Gen 4 ITCM job zeroed after disarm (seq=%u slot=0x%08X orig=0x%08X)",
          cleared.seq, cleared.slot, cleared.orig);
    CHECK(!pk_nds_call_disarm_loaded(mem, plat), "second Gen 4 disarm_loaded must be a no-op");

    // Negative check: invalid/mismatched ITCM job must not overwrite Main RAM.
    write32(parent + 4, PK_NDS_HOOK_ADDR);
    PkNdsJob bogus = {};
    bogus.seq = 99;
    bogus.slot = parent + 4;
    bogus.orig = 0x02345678u; // not plat->fieldMapMain
    mem.writeItcm(mem.context, PK_NDS_JOB, &bogus, sizeof(bogus));
    CHECK(!pk_nds_call_disarm_loaded(mem, plat), "bogus ITCM job orig must be rejected");
    CHECK(read32(parent + 4) == PK_NDS_HOOK_ADDR, "rejected disarm must not modify Main RAM");

    // 2) Gen 5 (Black): armed event-starting PC hook (job.orig == returnZero) must restore eventCheck, NOT returnZero.
    const PkNdsFieldGame* black = pk_nds_field_game("IRBO", 0);
    CHECK(black != nullptr, "expected Black field game");
    if (!black) return;
    clearMem();
    pk_nds_call_reset();

    const uint32_t gameSystemPtr = 0x02146248u;
    const uint32_t eventCheck = 0x0218A075u;
    const uint32_t returnZero = 0x0200565Du;
    const uint32_t gs = 0x02100000u;
    const uint32_t ps = 0x02101000u;
    const uint32_t proc = 0x02102000u;
    const uint32_t fieldMap = 0x02103000u;
    write32(gameSystemPtr, gs);
    write32(gs + black->offProcSys, ps);
    write32(ps + black->offCurrentProc, proc);
    write32(proc + black->offProcOverlay, (uint32_t) black->fieldOverlay);
    write32(gs + 0x10u, eventCheck);
    write32(gs + 0x18u, 0);
    write32(gs + 0x20u, fieldMap);
    write32(gs + black->offFieldMap, fieldMap);
    // Gen 5 overlay guard words for Black (IRBO rev 0).
    write32(0x0218A074u, 0xB082B5F8u);
    write32(0x02158768u, 0x1C0DB538u);
    write32(0x02158920u, 0xB083B5F0u);
    write32(0x0215E840u, 0xB08AB5F8u);
    write32(0x0215EA14u, 0x1C02B510u);
    write32(0x0215EA38u, 0x1C03B538u);

    int g5Seq = pk_nds_call_action(mem, black, PK_NDS_ACTION_PC, args);
    CHECK(g5Seq > 0, "expected Gen 5 armed PC action");
    CHECK(read32(gs + 0x10u) == PK_NDS_HOOK_ADDR, "expected Gen 5 hook armed in GameSystem.eventCheck");
    PkNdsJob g5Job = {};
    mem.readItcm(mem.context, PK_NDS_JOB, &g5Job, sizeof(g5Job));
    CHECK(g5Job.orig == returnZero, "expected Gen 5 startsEvent job.orig to be returnZero (0x%08X), got 0x%08X",
          returnZero, g5Job.orig);

    // Simulate loading that savestate on a fresh core.
    pk_nds_call_reset();
    CHECK(pk_nds_call_disarm_loaded(mem, black), "expected Gen 5 disarm_loaded to disarm serialized hook");
    CHECK(read32(gs + 0x10u) == eventCheck, "expected Gen 5 eventCheck 0x%08X restored (not returnZero), got 0x%08X",
          eventCheck, read32(gs + 0x10u));
    mem.readItcm(mem.context, PK_NDS_JOB, &g5Job, sizeof(g5Job));
    CHECK(g5Job.seq == 0 && g5Job.slot == 0 && g5Job.orig == 0, "expected Gen 5 ITCM job zeroed after disarm");
    CHECK(!pk_nds_call_disarm_loaded(mem, black), "second Gen 5 disarm_loaded must be a no-op");
}

// A game kit's DS cart (pk_nds_field_set_kit) is its base's language port: a built-in port's row given again as a kit's,
// under a code no cart has, gives the same table but for its name and its callSet (the kit's own port number).
template <typename Row>
void checkKitIsItsPort(int base, const Row& row, const uint32_t* first, int words, int callBase) {
    const PkNdsFieldGame* port = pk_nds_field_game(row.code, row.revision);
    CHECK(port != nullptr, "expected the built-in port %s", row.code);
    CHECK(pk_nds_field_set_kit(base, "ZZZZ", 7, first, words), "expected %s's row taken as a kit's", row.code);
    const PkNdsFieldGame* kit = pk_nds_field_game("ZZZZ", 7);
    CHECK(kit != nullptr, "expected the kit's cart found by its header");
    if (!port || !kit) return;
    CHECK(kit->callSet == callBase + PK_NDS_KIT_PORT, "expected the kit's callSet %d, got %d", callBase + PK_NDS_KIT_PORT, kit->callSet);
    PkNdsFieldGame a = *port, b = *kit;
    a.name = b.name = nullptr;
    a.callSet = b.callSet = 0;
    CHECK(memcmp(&a, &b, sizeof a) == 0, "expected the kit's table to be %s's", row.code);
    CHECK(pk_nds_field_game("ZZZZ", 6) == nullptr, "another revision isn't the kit's cart");
    CHECK(pk_nds_field_set_kit(0, nullptr, 0, nullptr, 0), "clearing the kit's cart");
    CHECK(pk_nds_field_game("ZZZZ", 7) == nullptr, "a cleared kit's cart is no cart");
}

void testKitPortIsItsBasesPort() {
    checkKitIsItsPort(PK_NDS_KIT_HEARTGOLD, PK_NDS_PORTS4[2], &PK_NDS_PORTS4[2].fieldSystemPtr, PK_NDS_PORT4_WORDS, 100);
    checkKitIsItsPort(PK_NDS_KIT_PLATINUM, PK_NDS_PORTS4P[0], &PK_NDS_PORTS4P[0].fieldSystemPtr, PK_NDS_PORT4P_WORDS, 300);
    const PkNdsPort5& black = PK_NDS_PORTS5[0];
    checkKitIsItsPort(black.sequel ? PK_NDS_KIT_BLACK2 : PK_NDS_KIT_BLACK, black, &black.gameSystem, PK_NDS_PORT5_WORDS, 200);
    // A built-in cart always wins: a kit naming one doesn't change it.
    const PkNdsPort4P& es = PK_NDS_PORTS4P[0];
    const PkNdsFieldGame* before = pk_nds_field_game(es.code, es.revision);
    CHECK(pk_nds_field_set_kit(PK_NDS_KIT_PLATINUM, es.code, es.revision, &PK_NDS_PORTS4P[1].fieldSystemPtr, PK_NDS_PORT4P_WORDS),
          "a kit for a built-in cart is still taken (and never read)");
    CHECK(pk_nds_field_game(es.code, es.revision) == before, "the built-in cart's table stays");
    // Refused: a wrong count, a word outside main RAM, an unknown base.
    uint32_t words[PK_NDS_PORT4P_WORDS];
    memcpy(words, &es.fieldSystemPtr, sizeof words);
    CHECK(!pk_nds_field_set_kit(PK_NDS_KIT_PLATINUM, "ZZZZ", 0, words, PK_NDS_PORT4P_WORDS - 1), "a short row is refused");
    words[3] = 0x08000000u;
    CHECK(!pk_nds_field_set_kit(PK_NDS_KIT_PLATINUM, "ZZZZ", 0, words, PK_NDS_PORT4P_WORDS), "a word outside main RAM is refused");
    CHECK(pk_nds_field_game("ZZZZ", 0) == nullptr, "a refused row is no cart");
    CHECK(!pk_nds_field_set_kit(9, "ZZZZ", 0, words, PK_NDS_PORT4P_WORDS), "an unknown base is refused");
    pk_nds_field_set_kit(0, nullptr, 0, nullptr, 0);
}

// A hack's own ITCM code under the hook (Boundless Black 2's: pk_nds_call_keep_itcm): written back once no job is in it.
void testKeptItcmPutBackAfterAJob() {
    const PkNdsFieldGame* plat = pk_nds_field_game("CPUE", 1);
    CHECK(plat != nullptr, "expected Platinum field game");
    if (!plat) return;
    clearMem();
    pk_nds_call_reset();

    const uint32_t fs = 0x02100000u, pm = 0x02101000u, parent = 0x02102000u;
    write32(plat->fieldSystemPtr, fs);
    write32(fs + plat->offProcessManager, pm);
    write32(pm, parent);
    write32(fs + plat->offTask, 0);
    write32(fs + plat->offRunningFieldMap, 1);
    write32(parent + 4, plat->fieldMapMain);

    static uint8_t hack[0x2000];
    for (uint32_t i = 0; i < sizeof(hack); i++) hack[i] = (uint8_t) (i * 7 + 3);
    auto kept = [&] { return memcmp(&itcm[PK_NDS_HOOK_ADDR & (ITCM_SIZE - 1)], hack, sizeof(hack)) == 0; };
    PkNdsCallMemory mem = fakeCallMemory();

    // Set while the hack's bytes are already written over (a resume state from an older build): the next frame heals it.
    pk_nds_call_keep_itcm(PK_NDS_HOOK_ADDR, hack, sizeof(hack));
    pk_nds_call_frame(mem, plat);
    CHECK(kept(), "expected the hack's ITCM written back on the first free frame");

    const uint32_t args[4] = {0, 0, 0, 0};
    int seq = pk_nds_call_action(mem, plat, PK_NDS_ACTION_PC, args);
    CHECK(seq > 0, "expected the PC job posted, got %d", seq);
    CHECK(!kept(), "expected the hook over the hack's code while the job waits");
    pk_nds_call_frame(mem, plat);
    CHECK(!kept(), "expected the hook left alone while the job waits");

    // The hook ran (done = seq): the results are read that frame, the hack's bytes back on the next.
    uint32_t done = (uint32_t) seq;
    mem.writeItcm(mem.context, PK_NDS_JOB + offsetof(PkNdsJob, done), &done, 4);
    write32(parent + 4, plat->fieldMapMain);
    pk_nds_call_frame(mem, plat);
    CHECK(pk_nds_call_status(seq) == 1, "expected the job done, got %d", pk_nds_call_status(seq));
    pk_nds_call_frame(mem, plat);
    CHECK(kept(), "expected the hack's ITCM back after the job");

    // A state loaded with our bytes in it (pk_nds_call_reset), then forgotten for another game.
    memset(&itcm[PK_NDS_HOOK_ADDR & (ITCM_SIZE - 1)], 0x5A, 64);
    pk_nds_call_reset();
    pk_nds_call_frame(mem, plat);
    CHECK(kept(), "expected the hack's ITCM back after a reset");
    pk_nds_call_keep_itcm(0, nullptr, 0);
    memset(&itcm[PK_NDS_HOOK_ADDR & (ITCM_SIZE - 1)], 0x5A, 64);
    pk_nds_call_reset();
    pk_nds_call_frame(mem, plat);
    CHECK(itcm[PK_NDS_HOOK_ADDR & (ITCM_SIZE - 1)] == 0x5A, "expected nothing written once forgotten");
}

// Boundless Black 2's header (pk_nds_boundless_black2): Black 2's table for each of its builds' ARM9 sizes (v1.0 / v1.0.8's
// 0x900A4, the Definitive Edition's 0x93D90, the Overworld Encounters add-on's 0x91564, v1.0.10's 0x910A4), none for another size,
// offset, code or title.
void testBoundlessBuildsByArm9Size() {
    uint8_t head[0x30];
    auto make = [&](const char* code, uint32_t off, uint32_t size) {
        memset(head, 0, sizeof(head));
        memcpy(head, "POKEMON B2", 10);
        memcpy(head + 0xC, code, 4);
        for (int i = 0; i < 4; i++) { head[0x20 + i] = (uint8_t) (off >> (8 * i)); head[0x2C + i] = (uint8_t) (size >> (8 * i)); }
        return head;
    };
    const PkNdsFieldGame* black2 = pk_nds_field_game("IREO", 0);
    CHECK(black2 != nullptr, "expected Black 2's field game");
    static const uint32_t sizes[] = {0x900A4u, 0x93D90u, 0x91564u, 0x910A4u};
    for (uint32_t size : sizes) {
        CHECK(pk_nds_boundless_black2(make("IMWE", 0x1D0DA000u, size), sizeof(head)) == 1, "expected Boundless with ARM9 size 0x%X", size);
        CHECK(pk_nds_field_game_rom(head, sizeof(head)) == black2, "expected Black 2's table with ARM9 size 0x%X", size);
    }
    CHECK(!pk_nds_boundless_black2(make("IMWE", 0x1D0DA000u, 0x900A8u), sizeof(head)), "another ARM9 size isn't Boundless");
    CHECK(!pk_nds_boundless_black2(make("IMWE", 0x1D0DB000u, 0x93D90u), sizeof(head)), "another ARM9 offset isn't Boundless");
    // v1.1.0 stored its ARM9 at 0x1D176000: that offset with its own size, and no other's.
    CHECK(pk_nds_boundless_black2(make("IMWE", 0x1D176000u, 0x920A4u), sizeof(head)) == 1, "expected v1.1.0's ARM9 offset and size");
    CHECK(pk_nds_field_game_rom(head, sizeof(head)) == black2, "expected Black 2's table for v1.1.0");
    // The Definitive Edition over v1.1.0: v1.1.0's offset, its own size.
    CHECK(pk_nds_boundless_black2(make("IMWE", 0x1D176000u, 0x96790u), sizeof(head)) == 1, "expected the Definitive Edition over v1.1.0");
    CHECK(!pk_nds_boundless_black2(make("IMWE", 0x1D0DA000u, 0x96790u), sizeof(head)), "its size at the old offset isn't Boundless");
    CHECK(!pk_nds_boundless_black2(make("IMWE", 0x1D176000u, 0x910A4u), sizeof(head)), "v1.1.0's offset with another build's size isn't Boundless");
    CHECK(!pk_nds_boundless_black2(make("IMWE", 0x1D0DA000u, 0x920A4u), sizeof(head)), "v1.1.0's size at the old offset isn't Boundless");
    CHECK(!pk_nds_boundless_black2(make("IREO", 0x1D0DA000u, 0x93D90u), sizeof(head)), "another game code isn't Boundless");
    make("IMWE", 0x1D0DA000u, 0x93D90u);
    head[0] = 'X';
    CHECK(!pk_nds_boundless_black2(head, sizeof(head)), "another title isn't Boundless");
    CHECK(!pk_nds_boundless_black2(head, 0x20), "a short header isn't Boundless");
}

} // namespace

// HeartGold / SoulSilver's field touch task (FieldSystem +0xD8): a Poke Mart's list and the bank's number pad float the
// touch screen in while up (phase 1), a script menu through its picked button's press (state 9), never the Dowsing
// Machine nor a screen on its way out. The modes / phases / states as headless on the player's save (pk_nds_field.cpp).
void testHgssFieldTouchScreens() {
    const PkNdsFieldGame* hg = pk_nds_field_game("IPKE", 0);
    CHECK(hg != nullptr, "expected HeartGold field game");
    if (!hg) return;
    clearMem();
    const uint32_t fs = 0x02100000u, pm = 0x02101000u, parent = 0x02102000u, task = 0x02103000u;
    const uint32_t touchTask = 0x02104000u, data = 0x02105000u, sub = 0x02106000u, subData = 0x02107000u;
    write32(hg->fieldSystemPtr, fs);
    write32(fs + hg->offProcessManager, pm);
    write32(pm, parent);
    write32(fs + hg->offTask, task);   // a script holds the field
    write32(fs + hg->offRunningFieldMap, 1);
    write32(fs + 0xD8, touchTask);
    write32(touchTask + 0x10, data);
    write32(data + 4, sub);
    write32(sub + 0x10, subData);
    auto touchUp = [&](uint32_t mode, uint32_t phase, uint32_t state) {
        write32(data, mode | (phase << 8));
        write32(subData, state);
        return (pk_nds_field_state(hg, read32, write32, /*wildOff=*/0) & PK_NDS_FIELD_TOUCH) != 0;
    };
    CHECK(touchUp(2, 1, 0), "a Mart's list should float the touch screen in");
    CHECK(!touchUp(2, 3, 0), "a Mart's list on its way out shouldn't");
    CHECK(!touchUp(2, 6, 0), "a Mart's list still coming in shouldn't yet");
    CHECK(touchUp(5, 1, 0), "the bank's pad should float the touch screen in");
    CHECK(!touchUp(4, 1, 0), "the Dowsing Machine shouldn't");
    auto beside = [&]() { return (pk_nds_field_state(hg, read32, write32, 0) & PK_NDS_FIELD_TOUCH_BESIDE) != 0; };
    CHECK(beside(), "the Dowsing Machine should sit beside the game");
    touchUp(4, 6, 0);
    CHECK(!beside(), "the Dowsing Machine still coming in shouldn't yet");
    touchUp(7, 1, 0);
    CHECK(!beside(), "the Union Room's screen shouldn't sit beside the game");
    CHECK(!touchUp(7, 1, 0), "the Union Room's screen shouldn't");
    CHECK(touchUp(3, 1, 4), "a script's YES / NO should");
    CHECK(touchUp(3, 1, 8), "a script's menu should");
    CHECK(touchUp(3, 1, 9), "a script menu's picked button should keep it up");
    CHECK(!touchUp(3, 1, 10), "a script menu's pick handed back shouldn't");
    CHECK(!touchUp(3, 1, 1), "a script's text box shouldn't");
    auto held = [&]() { return (pk_nds_field_state(hg, read32, write32, 0) & PK_NDS_FIELD_OVERWORLD_TOUCH) != 0; };
    touchUp(3, 1, 4);
    CHECK(held(), "a script's YES / NO should put the companion aside");
    touchUp(3, 1, 1);
    CHECK(!held(), "a script's text box should leave the companion up");
    write32(fs + hg->offTask, 0);
    CHECK(!touchUp(2, 1, 0), "no script, no Mart: a mode left behind shouldn't");
    CHECK(!held(), "a mode left behind shouldn't put the companion aside");
    touchUp(0, 0, 0);

    // The X menu, and a task it called (Task_StartMenu at 0x0203BEF1).
    auto startMenu = [&]() { return (pk_nds_field_state(hg, read32, write32, 0) & PK_NDS_FIELD_OVERWORLD_TOUCH) != 0; };
    write32(fs + hg->offTask, task);
    CHECK(!startMenu(), "a script alone isn't the X menu");
    write32(task + 4, 0x0203BEF1u);
    CHECK(startMenu(), "expected the X menu");
    const uint32_t called = 0x02108000u;
    write32(called, task);
    write32(called + 4, 0x02030001u);
    write32(fs + hg->offTask, called);
    CHECK(startMenu(), "expected a task the X menu called to count");
}

// Boundless Black 2's header: its builds' ARM9 sizes, and a game kit's build's (pk_nds_field_set_kit_arm9) while set.
void testBoundlessKitBuildsArm9Size() {
    static uint8_t head[0x30];
    memcpy(head, "POKEMON B2", 10);
    memcpy(head + 0xC, "IMWE", 4);
    auto put = [](int at, uint32_t v) { for (int i = 0; i < 4; i++) head[at + i] = (uint8_t) (v >> (8 * i)); };
    put(0x20, 0x1D0DA000u);
    put(0x2C, 0x902A4u);
    CHECK(pk_nds_boundless_black2(head, sizeof head), "v1.0.9's ARM9 size is a build's");
    put(0x2C, 0x910A4u);
    CHECK(pk_nds_boundless_black2(head, sizeof head), "v1.0.10's ARM9 size is a build's");
    put(0x2C, 0x90400u);
    CHECK(!pk_nds_boundless_black2(head, sizeof head), "an ARM9 size no build has gets no table");
    pk_nds_field_set_kit_arm9(0x90400u, 0x1D0DA000u);
    CHECK(pk_nds_boundless_black2(head, sizeof head), "a kit's build's ARM9 size is taken");
    CHECK(pk_nds_field_game_rom(head, sizeof head) != nullptr, "and runs on Black 2's table");
    put(0x20, 0x1D176000u);
    CHECK(!pk_nds_boundless_black2(head, sizeof head), "a kit's build's ARM9 size is taken at its own offset only");
    // A build the app read off the cart (BoundlessFinder) may keep its ARM9 anywhere.
    put(0x20, 0x1D200000u);
    pk_nds_field_set_kit_arm9(0x90400u, 0x1D200000u);
    CHECK(pk_nds_boundless_black2(head, sizeof head), "a build read off the cart is taken where its ARM9 is");
    put(0x2C, 0x902A4u);
    CHECK(!pk_nds_boundless_black2(head, sizeof head), "and no other size there");
    put(0x2C, 0x90400u);
    put(0x20, 0x1D0DA000u);
    pk_nds_field_set_kit_arm9(0x10u, 0x1D0DA000u);
    CHECK(!pk_nds_boundless_black2(head, sizeof head), "a size out of range clears it");
    pk_nds_field_set_kit_arm9(0x90400u, 0x1D0DA000u);
    pk_nds_field_set_kit_arm9(0, 0);
    CHECK(!pk_nds_boundless_black2(head, sizeof head), "cleared, it's gone");
}

// The places of the games played before fill the wait's list; the game on now still gets every one of its own settled,
// also two whose addresses are 32 bytes apart.
void testPlacesSettleAfterOtherGamesFilledTheList() {
    clearMem();
    for (uint32_t i = 0; i < 40; i++) pk_nds_settle::settled(0x02010000u + i * 0x40u, 2, read32);
    bool all = false;
    for (int frame = 0; frame < 8; frame++) {
        all = true;
        for (uint32_t i = 0; i < 10; i++) all &= pk_nds_settle::settled(0x02100000u + i * 0x20u, 2, read32);
    }
    CHECK(all, "a place never settled with the list full of other games'");
}

// Italian, French, Spanish and German Diamond / Pearl (gamedata/nds/ports.toml's base "diamond"): the US table's shape at their own globals, a call set
// of their own, and the task queue's fix at their own address.
void testEuropeanLanguagesDiamondPearl() {
    const PkNdsFieldGame* us = pk_nds_field_game("ADAE", 5);
    for (const char* code : {"ADAI", "APAI", "ADAF", "APAF", "ADAS", "APAS", "ADAD", "APAD"}) {
        const PkNdsFieldGame* g = pk_nds_field_game(code, 5);
        CHECK(g != nullptr, "%s rev 5 isn't mapped", code);
        CHECK(pk_nds_field_game(code, 0) == nullptr, "%s rev 0 isn't mapped", code);
        if (!g || !us) continue;
        CHECK(g->callSet >= 400 && g->callSet < 500, "%s: callSet %d", code, g->callSet);
        CHECK(g->gen == us->gen && g->offGrassRate == us->offGrassRate && g->offMapHeaderData == us->offMapHeaderData, "%s: not Diamond's shape", code);
        CHECK(g->fieldSystemPtr != us->fieldSystemPtr, "%s: the US cart's globals", code);
    }
    const uint16_t insert[11] = {0xB538, 0x1C04, 0x2501, 0x62A5, 0xF000, 0xF804, 0x2100, 0x62A1, 0xBD38, 0x0000, 0xB5F8};
    clearMem();
    for (int i = 0; i < 11; i++) write16(0x0201B658u + i * 2, insert[i]);
    write32(0x0200CAA8u, 0x021C4998u);
    bool in = false;
    for (int i = 0; i < 8 && !in; i++) in = pk_nds_task_queue_tick(read32, write16);
    CHECK(in && read16(0x0201B658u) == 0xB510u, "the task queue's fix isn't in");
}

// Korean Diamond / Pearl (rev 0): the USA carts' functions at their own addresses, the task queue's fix too.
void testKoreanDiamondPearl() {
    const PkNdsFieldGame* us = pk_nds_field_game("ADAE", 5);
    for (const char* code : {"ADAK", "APAK"}) {
        const PkNdsFieldGame* g = pk_nds_field_game(code, 0);
        CHECK(g != nullptr, "%s rev 0 isn't mapped", code);
        CHECK(pk_nds_field_game(code, 5) == nullptr, "%s rev 5 isn't mapped", code);
        if (!g || !us) continue;
        CHECK(g->callSet >= 400 && g->callSet < 500, "%s: callSet %d", code, g->callSet);
        CHECK(g->gen == us->gen && g->offMapHeaderData == us->offMapHeaderData, "%s: not Diamond's shape", code);
        CHECK(g->fieldSystemPtr == 0x021C3008u, "%s: the globals", code);
    }
    const uint16_t insert[11] = {0xB538, 0x1C04, 0x2501, 0x62A5, 0xF000, 0xF804, 0x2100, 0x62A1, 0xBD38, 0x0000, 0xB5F8};
    clearMem();
    for (int i = 0; i < 11; i++) write16(0x0201B730u + i * 2, insert[i]);
    write32(0x0200CB84u, 0x021C1EB8u);
    bool in = false;
    for (int i = 0; i < 8 && !in; i++) in = pk_nds_task_queue_tick(read32, write16);
    CHECK(in && read16(0x0201B730u) == 0xB510u, "the task queue's fix isn't in");
}

// Japanese Diamond / Pearl: three builds, their own compiler's InsertTask and EXP routine.
void testJapaneseDiamondPearl() {
    struct { const char* code; int rev; uint32_t system; } carts[] = {
        {"ADAJ", 0, 0x021C7270u}, {"ADAJ", 5, 0x021C7270u}, {"APAJ", 0, 0x021C7270u}, {"APAJ", 5, 0x021C7270u},
        {"APAJ", 1, 0x021C73B0u}, {"APAJ", 6, 0x021C73B0u},
    };
    for (const auto& c : carts) {
        const PkNdsFieldGame* g = pk_nds_field_game(c.code, c.rev);
        CHECK(g != nullptr, "%s rev %d isn't mapped", c.code, c.rev);
        if (!g) continue;
        CHECK(g->fieldSystemPtr == c.system, "%s rev %d: the globals", c.code, c.rev);
        // FULL EXP: the three places, in and out again.
        const uint32_t exp = c.system == 0x021C73B0u ? 0x0223E660u : 0x0223E520u;
        clearMem();
        write16(exp + 0x10A, 0x1C20); write16(exp + 0x10C, 0x9901); write16(exp + 0x14A, 0x9901);
        bool in = false;
        for (int i = 0; i < 8; i++) in = pk_nds_exp_share_tick(g, 2, 1, in, read32, write32, write16);
        CHECK(in && read16(exp + 0x10A) == 0x1C00 && read16(exp + 0x10C) == 0x2101 && read16(exp + 0x14A) == 0x2101, "%s rev %d: FULL EXP", c.code, c.rev);
        in = pk_nds_exp_share_tick(g, 0, 0, in, read32, write32, write16);
        CHECK(!in && read16(exp + 0x10A) == 0x1C20 && read16(exp + 0x10C) == 0x9901 && read16(exp + 0x14A) == 0x9901, "%s rev %d: FULL EXP out", c.code, c.rev);
    }
    CHECK(pk_nds_field_game("ADAJ", 1) == nullptr && pk_nds_field_game("ADAJ", 6) == nullptr, "Diamond rev 1 / 6 aren't mapped");
    const uint16_t theirs[11] = {0xB530, 0xB081, 0x1C04, 0x2501, 0x62A5, 0xF7FF, 0xFFB5, 0x2100, 0x62A1, 0xB001, 0xBD30};
    const uint16_t ours[11] = {0xB510, 0x4C03, 0x60A4, 0xF7FF, 0xFFB7, 0x2101, 0x60A1, 0xBD10, 0x0200, 0x0400, 0xBD30};
    for (uint32_t insert : {0x0201C26Cu, 0x0201C290u}) {
        clearMem();
        for (int i = 0; i < 11; i++) write16(insert + i * 2, theirs[i]);
        write32(0x0200D178u, 0x021C6118u);
        bool in = false;
        for (int i = 0; i < 8 && !in; i++) in = pk_nds_task_queue_tick(read32, write16);
        CHECK(in, "the task queue's fix isn't in");
        for (int i = 0; i < 11; i++) CHECK(read16(insert + i * 2) == ours[i], "the task queue's fix, halfword %d", i);
        // Both calls reach the same place, 0x88 before the function.
        auto target = [&](uint32_t at, uint16_t lo) { return at + 4 - 0x1000 + (uint32_t) ((lo & 0x7FF) << 1); };
        CHECK(target(insert + 10, theirs[6]) == target(insert + 6, ours[4]), "the call's target moved");
    }
}

// Europe's English Diamond / Pearl (rev 13): the US carts' code whole, so every global and offset of theirs.
void testEuropeanDiamondPearl() {
    for (const char* code : {"ADAE", "APAE"}) {
        const PkNdsFieldGame* us = pk_nds_field_game(code, 5);
        const PkNdsFieldGame* g = pk_nds_field_game(code, 13);
        CHECK(g != nullptr, "%s rev 13 isn't mapped", code);
        CHECK(pk_nds_field_game(code, 6) == nullptr, "%s rev 6 isn't mapped", code);
        if (!g || !us) continue;
        PkNdsFieldGame same = *g;
        same.name = us->name;
        same.callSet = us->callSet;
        CHECK(memcmp(&same, us, sizeof same) == 0, "%s rev 13: not the US cart's table", code);
        CHECK(g->callSet >= 400 && g->callSet < 500, "%s rev 13: callSet %d", code, g->callSet);
    }
}

// Diamond / Pearl (USA rev 5): both codes find the one table, other revisions none; a battle's command panel up (step 1,
// BattleInput's panel pointer at +0x4CC, not Platinum's +0x4D0) is BATTLE BUTTONS' own, the party a top-screen page; and
// EXPAND's foreign props (Platinum's map structs) never write into D/P's FieldSystem.
void testDiamondPearlFieldReads() {
    const PkNdsFieldGame* d = pk_nds_field_game("ADAE", 5);
    const PkNdsFieldGame* p = pk_nds_field_game("APAE", 5);
    CHECK(d != nullptr && d == p, "expected one Diamond / Pearl table");
    CHECK(pk_nds_field_game("ADAE", 0) == nullptr, "Diamond rev 0 isn't mapped");
    if (!d) return;
    CHECK(d->callSet == 11, "expected callSet 11, got %d", d->callSet);
    clearMem();
    const uint32_t fs = 0x02100000u, pm = 0x02101000u, child = 0x02102000u, bs = 0x02103000u, ctx = 0x02104000u;
    const uint32_t input = 0x02105000u, battleInit = 0x020377F1u;
    write32(d->fieldSystemPtr, fs);
    write32(fs + d->offProcessManager, pm);
    write32(pm, 0);
    write32(pm + 4, child);
    write32(d->battleTemplate, battleInit);
    write32(child, battleInit);
    write32(child + 0x1C, bs);
    write32(bs + d->offBattleContext, ctx);
    write32(ctx, 0x0D01);                       // battler 0 at step 1: the commands
    write32(ctx + d->offCommand, 5);            // SELECTION_SCREEN_INPUT
    write32(bs + 0x19C, input);
    write32(input, bs);
    write32(input + 0x4CC, 0x02106000u);        // the panel's first text: drawn
    int bits = pk_nds_field_state(d, read32, write32, 0);
    CHECK((bits & PK_NDS_FIELD_BATTLE) != 0, "expected BATTLE, got %x", bits);
    CHECK((bits & PK_NDS_FIELD_TOUCH_BATTLE_MENU) != 0, "expected the battle buttons' panel, got %x", bits);
    CHECK(pk_nds_battle_command(d, read32) == 5, "expected command 5");
    write32(input + 0x4CC, 0);                  // the turn plays: no panel
    bits = pk_nds_field_state(d, read32, write32, 0);
    CHECK((bits & (PK_NDS_FIELD_TOUCH_BATTLE_MENU | PK_NDS_FIELD_TOUCH)) == 0, "no panel: no touch bits, got %x", bits);
    // The party (PartyMenu's init, ARM9): a top-screen page.
    write32(child, 0x0206F3FDu);
    bits = pk_nds_field_state(d, read32, write32, 0);
    CHECK((bits & PK_NDS_FIELD_TOP_ONLY) != 0, "expected the party on the top screen, got %x", bits);
    // The foreign props pass leaves D/P's memory alone.
    static uint8_t before[RAM_SIZE];
    write32(pm, 0x02107000u);
    write32(pm + 4, 0);
    memcpy(before, ram, sizeof(before));
    pk_nds_field_foreign_props(d, read32, write32, 1);
    pk_nds_field_foreign_props(d, read32, write32, 0);
    CHECK(memcmp(before, ram, sizeof(before)) == 0, "foreign props wrote into D/P's memory");
}

// A cart's code, by what it holds: Platinum Kaizo's own (JAK7) and a cart that keeps retail's code are CPUE, Platinum Reforged's
// rebuild under that header CPUZ (Black 2's battle engine on the row), any other rebuild a code no table knows.
void testCartCodes() {
    static uint8_t rom[0x43000];
    auto put = [](int at, uint32_t v) { for (int i = 0; i < 4; i++) rom[at + i] = (uint8_t) (v >> (8 * i)); };
    auto code = [](const char* header, uint32_t len) {
        static char out[5];
        memcpy(rom + 0xC, header, 4);
        pk_nds_cart_code(rom, len, out);
        return out;
    };
    rom[0x1E] = 1;
    put(0x20, 0x4000);
    put(0x2C, 0x105E98);
    CHECK(!strcmp(code("CPUE", sizeof rom), "CPUZ"), "Platinum Reforged's rebuild");
    CHECK(!strcmp(code("JAK7", sizeof rom), "CPUZ"), "Kaizo's code is read as CPUE before the probe");
    CHECK(!strcmp(code("IPKE", sizeof rom), "IPKE"), "no other game is probed");
    CHECK(!strcmp(code("CPUE", 0x200), "CPUE"), "a ROM that isn't all here is as its header says");
    put(0x2C, 0x105F00);
    CHECK(!strcmp(code("CPUE", sizeof rom), "CPU?"), "an unknown rebuild");
    CHECK(!pk_nds_field_game("CPU?", 1), "no table for an unknown rebuild");
    static const uint8_t retail[8] = { 0xF8, 0xB5, 0x05, 0x1C, 0x0E, 0x1C, 0x17, 0x1C };
    memcpy(rom + 0x4000 + 0x3E880, retail, 8);
    CHECK(!strcmp(code("CPUE", sizeof rom), "CPUE"), "retail's code");
    CHECK(!strcmp(code("JAK7", sizeof rom), "CPUE"), "Kaizo keeps retail's code");
    const PkNdsFieldGame* reforged = pk_nds_field_game("CPUZ", 1);
    CHECK(reforged && reforged->battle5Template && reforged->battle5ProcSys, "Reforged's battles are Black 2's engine");
    CHECK(!pk_nds_field_game("CPUE", 1)->battle5Template, "retail Platinum's aren't");
}

// Pokemon Conquest: which screen is the main one, and what its scenes say, only where the host asked for the swap.
static void testConquestPlaysTheLowerScreen() {
    for (const char* code : {"VPYT", "VPYP", "VPYJ"}) {
        clearMem();
        const PkNdsFieldGame* g = pk_nds_field_game(code, 0);
        CHECK(g != nullptr, "%s has no field table", code);
        if (!g) continue;
        const uint32_t session = 0x0226FDD0u;
        auto scene = [&](uint32_t n) {
            write32(0x020C4D48u + 15 * 4 + (code[3] == 'J' ? 0x40 : 0), session);
            write32(session, n << 8);
            return pk_nds_field_state(g, read32, nullptr, 0);
        };
        pk_nds_field_main_first(0);
        CHECK(!pk_nds_plays_lower(g), "%s swapped for a host that didn't ask", code);
        CHECK(scene(4) == PK_NDS_FIELD_KNOWN, "%s reports scenes to a host that didn't ask", code);
        pk_nds_field_main_first(1);
        CHECK(pk_nds_plays_lower(g), "%s isn't played on the lower screen", code);
        CHECK(scene(4) == (PK_NDS_FIELD_KNOWN | PK_NDS_FIELD_BATTLE), "%s: a battle", code);
        CHECK(scene(3) == (PK_NDS_FIELD_KNOWN | PK_NDS_FIELD_STAGE), "%s: the map", code);
        CHECK(scene(2) == (PK_NDS_FIELD_KNOWN | PK_NDS_FIELD_STAGE | PK_NDS_FIELD_TEXT), "%s: the title", code);

        // The opening film: the lower screen black, the upper one takes the main place, and gives it back at once.
        PkNdsMainScreen pick;
        CHECK(pick.screen(g) == 1, "%s starts on the upper screen", code);
        for (int i = 0; i < 19; i++) pick.after(g, PK_NDS_FIELD_KNOWN, true, false);
        CHECK(pick.screen(g) == 1, "%s: a fade swapped the screens", code);
        pick.after(g, PK_NDS_FIELD_KNOWN, true, false);
        CHECK(pick.screen(g) == 0, "%s: the film stays on the other screen", code);
        for (int i = 0; i < 4; i++) pick.after(g, PK_NDS_FIELD_KNOWN, false, true);
        pick.after(g, PK_NDS_FIELD_KNOWN, false, false);
        CHECK(pick.screen(g) == 1, "%s: the lower screen didn't come back", code);
    }
    pk_nds_field_main_first(0);
}

// Origin HeartGold's move-learning prompts run with the touch controller's input handler at 0: a YES / NO question
// (the touch menu's panel 4) and the forget-a-move list (manager +0x26C reading 9) are the touch screen's, and the plain turn
// is nothing.
void testOriginLearnPrompts() {
    static uint8_t rom[0x4000 + 0x27740];
    memset(rom, 0, sizeof(rom));
    memcpy(rom + 0xC, "IPKJ", 4);
    const uint32_t sig = 0x021D11B0u;
    memcpy(rom + 0x4000 + 0x2773C, &sig, 4);
    const PkNdsFieldGame* g = pk_nds_field_game_rom(rom, sizeof(rom));
    CHECK(g != nullptr && g->battleManagerPtr != 0, "expected Origin HeartGold's table");
    if (!g || !g->battleManagerPtr) return;
    clearMem();
    const uint32_t fs = 0x02100000u, pm = 0x02101000u, child = 0x02102000u, mgr = 0x02103000u;
    const uint32_t ctl = 0x02104000u, ui = 0x02105000u, battleInit = 0x0203DA51u, menu = 0x02106000u;
    write32(g->fieldSystemPtr, fs);
    write32(fs + g->offProcessManager, pm);
    write32(pm, 0);
    write32(pm + 4, child);
    write32(g->battleTemplate, battleInit);
    write32(child, battleInit);
    write32(g->battleManagerPtr, mgr);
    write32(mgr + g->offBattleUi, ctl);
    write32(mgr + g->offBattlePanels, ui);
    int bits = pk_nds_field_state(g, read32, write32, 0);
    CHECK((bits & PK_NDS_FIELD_TOUCH) == 0, "the turn plays: no touch, got %x", bits);
    write32(g->touchMenuPtr, menu);
    write32(menu + 0x3D0, 0x404);
    write32(menu + 0x1B0, 0x10100);
    bits = pk_nds_field_state(g, read32, write32, 0);
    CHECK((bits & PK_NDS_FIELD_TOUCH) != 0 && (bits & PK_NDS_FIELD_BATTLE) != 0, "YES / NO: touch, got %x", bits);
    write32(menu + 0x1B0, 0x10000);
    bits = pk_nds_field_state(g, read32, write32, 0);
    CHECK((bits & PK_NDS_FIELD_TOUCH) == 0, "answered: no touch, got %x", bits);
    // A battle fled: the commands' panel leaves its ready byte set.
    write32(menu + 0x3D0, 0x401);
    write32(menu + 0x1B0, 0x10100);
    bits = pk_nds_field_state(g, read32, write32, 0);
    CHECK((bits & PK_NDS_FIELD_TOUCH) == 0, "fled: no touch, got %x", bits);
    write32(mgr + g->offBattleStage, g->learnListStage);
    bits = pk_nds_field_state(g, read32, write32, 0);
    CHECK((bits & PK_NDS_FIELD_TOUCH) != 0 && (bits & PK_NDS_FIELD_TOUCH_FADES) != 0, "forget list: touch, got %x", bits);
    write32(ctl + g->offUiHandler, g->commandsFn);   // the bag's and the party's handlers stay as they were
    write32(ui + g->offPanelFn, g->commandsFn);
    bits = pk_nds_field_state(g, read32, write32, 0);
    CHECK((bits & PK_NDS_FIELD_TOUCH_BATTLE_MENU) != 0, "commands: battle buttons, got %x", bits);
    write32(ctl + g->offUiHandler, g->panelInputFn);
    // Every move ran these with the handler still set, and the touch screen took the companion's place for the turn.
    for (uint32_t quiet : { 0x02202125u, 0x022021F1u, 0x022025CDu }) {
        write32(ui + g->offPanelFn, quiet);
        bits = pk_nds_field_state(g, read32, write32, 0);
        CHECK((bits & PK_NDS_FIELD_BATTLE) != 0 && (bits & (PK_NDS_FIELD_TOUCH | PK_NDS_FIELD_TOUCH_BATTLE_MENU)) == 0,
              "panel %x asks for nothing, got %x", quiet, bits);
    }
    write32(ui + g->offPanelFn, 0x022021F1u);
    write32(ctl + g->offUiHandler, 0x02203B61u);
    bits = pk_nds_field_state(g, read32, write32, 0);
    CHECK((bits & PK_NDS_FIELD_TOUCH) != 0, "the party after a faint: touch, got %x", bits);
    write32(ctl + g->offUiHandler, g->panelInputFn);
    for (uint32_t screen : { 0x02202955u, 0x0220270Du }) {
        write32(ui + g->offPanelFn, screen);
        bits = pk_nds_field_state(g, read32, write32, 0);
        CHECK((bits & PK_NDS_FIELD_TOUCH) != 0, "the bag / the party: touch, got %x", bits);
    }
}

int main() {
    testCartCodes();
    testPlacesSettleAfterOtherGamesFilledTheList();
    testKitPortIsItsBasesPort();
    testBoundlessKitBuildsArm9Size();
    testBoundlessBuildsByArm9Size();
    testGen4FullExpOnTheOtherCarts();
    testLevelCapFoundAgainAfterAStateLoad();
    testGen4FullExpRestoredOnFreshCoreWhenOffOrSplit();
    testGen4ModernExp();
    testGen5FullExpRestoredOnFreshCoreWhenOff();
    testGen4WildRatesRestoredAfterStateLoadResetOnSameMap();
    testGen4WildPinHealedAfterStateLoadWithNoPin();
    testOtherVersionRollsBothSpecies();
    testWildPinOverOtherVersionsSpecies();
    testOtherVersionEndsWithItsGame();
    testGen5DowsingSitsBesideTheGame();
    testGen5DoorStaysTheField();
    testGen5WildRatesRestoredAfterStateLoadResetOnSameZone();
    testWildRatesLoadedDuringTheHoldGoBack();
    testGen4ActionCancelUnhooksArmedJobBeforeStateCapture();
    testDisarmLoadedRestoresArmedHookFromSavestateOnFreshCore();
    testKeptItcmPutBackAfterAJob();
    testHgssFieldTouchScreens();
    testDiamondPearlFieldReads();
    testEuropeanLanguagesDiamondPearl();
    testKoreanDiamondPearl();
    testJapaneseDiamondPearl();
    testEuropeanDiamondPearl();
    testConquestPlaysTheLowerScreen();
    testOriginLearnPrompts();
    if (failures) {
        fprintf(stderr, "pk_nds_field_test: %d failure(s)\n", failures);
        return 1;
    }
    puts("pk_nds_field_test: OK");
    return 0;
}
