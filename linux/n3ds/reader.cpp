// GPL-3.0. See reader.h: Gen6Reader.kt and N3dsSession.kt's reads of the running game. Where the addresses come from is
// told there, beside each.
#include "reader.h"
#include <algorithm>
#include <cmath>
#include <cstring>
extern "C" {
#include "pd_dex.h"
#include "pd_games.h"
}

// The shared bag view's pockets for this generation (bag_view.cpp: Black / White's numbering, whose names these are).
enum { ITEMS = 0, KEYS = 1, MACHINES = 2, MEDICINE = 3, BERRIES = 4 };

struct N3dsConfig {
    struct Pocket { int offset, capacity, pocket; };
    struct Camera {
        uint32_t root;
        std::vector<int> path;
        int setupAt, pitch, yaw, distance;
        bool radians, turnsPad;
    };
    // The save's other blocks from the bag's base.
    struct Save {
        int playTime, misc, moneyAt, badgesAt;
        int zukan, ownedAt, seenAt, seenBytes, species;
        int eventWork, box, boxLayout, boxCount, layoutSize, currentBoxAt;
        int hallOfFame, repel, repelPerStep;
    };
    uint32_t party, myStatus, bag, zone;
    std::vector<Pocket> pockets;
    uint32_t staticModule;
    const char* fieldModule;
    const char* battleModule;
    std::vector<const char*> notScreens, fieldTouch;
    // X / Omega Ruby: the field object's root and the X menu's pointer in it. Sun / Moon: a byte at the end of a path.
    uint32_t fieldMenuRoot;
    int fieldMenuOffset;
    uint32_t fieldMenuWord;
    std::vector<int> fieldMenuPath;
    uint32_t fieldHold;
    std::vector<int> fieldHoldPath;
    int fieldHoldFrom; // the byte from this value up means held; 0 = bit 1 does
    // The battle: X / Omega Ruby's touch-screen controller, or Sun / Moon's menu bytes and battler pointers.
    uint32_t battleUi;
    int bagUiAt;
    std::vector<int> screensAt;
    uint32_t battleMenu;
    std::vector<int> battleMenuPath, battleSubmenuPath;
    uint32_t battlerPlayer, battlerFoe;
    int battleMovesAt, recordBattle, battleBack, paramStatsAt;
    bool foeRecords;
    int recordStatsAt, recordStagesAt;
    uint32_t playerPos;
    std::vector<int> playerPosPath;
    Camera camera;
    int languageAt, nameAt;
    bool bagGen7;
    Save save;
};

namespace {
constexpr int STRIDE = 0x1E4, PARTY_STATS_AT = 0x158, STORED = 0xE8, PARTY = 0x104;
constexpr int PANEL_PLAYER = 0xDC, PANEL_FOE = 0xE4;
constexpr int BATTLE_UI_BYTES = 0x18;
constexpr uint32_t BATTLE_UI_SEARCH = 0x40000;
constexpr int64_t X_MENU_MS = 2000;

const std::vector<N3dsConfig::Pocket> GEN6_POCKETS {
    {0x400, 400, ITEMS}, {0xA40, 96, KEYS}, {0xBC0, 106, MACHINES}, {0xD68, 64, MEDICINE}, {0xE68, 64, BERRIES}};
// Omega Ruby / Alpha Sapphire hold two machines more (Gen6Reader.kt's ORAS_POCKETS).
const std::vector<N3dsConfig::Pocket> ORAS_POCKETS {
    {0x400, 400, ITEMS}, {0xA40, 96, KEYS}, {0xBC0, 108, MACHINES}, {0xD70, 64, MEDICINE}, {0xE70, 64, BERRIES}};
const std::vector<const char*> GEN6_NOT_SCREENS {"DllTitle", "DllBackGround", "DllSequence", "DllStartMenu"};
const std::vector<const char*> GEN6_TOUCH {"DllReport", "DllPssMainMenu", "DllPssCharaMenu", "DllPssConfig", "DllPssFavorite",
    "DllPssIconSelect", "DllPssPlaySelect", "DllPssRuleSelect", "DllPssAssistPower"};
const std::vector<const char*> SM_NOT_SCREENS {"Title", "TitleMenu", "Background", "SequencePlayer", "LangSelect",
    "HeroSelect", "Object", "FieldMenu"};

N3dsConfig gen6(uint32_t party, uint32_t myStatus, uint32_t bag, uint32_t zone, uint32_t module, uint32_t menuRoot, int menuOffset,
                uint32_t hold, uint32_t battleUi) {
    N3dsConfig c {};
    c.party = party; c.myStatus = myStatus; c.bag = bag; c.zone = zone;
    c.pockets = GEN6_POCKETS;
    c.staticModule = module;
    c.fieldModule = "DllField"; c.battleModule = "DllBattle";
    c.notScreens = GEN6_NOT_SCREENS; c.fieldTouch = GEN6_TOUCH;
    c.fieldMenuRoot = menuRoot; c.fieldMenuOffset = menuOffset;
    c.fieldHold = hold;
    c.battleUi = battleUi;
    c.battleMovesAt = 0x116; c.recordBattle = 0x210; c.battleBack = 0x74; c.paramStatsAt = -1;
    c.foeRecords = true;
    c.languageAt = 0x2D; c.nameAt = 0x48;
    c.save = {0x1170, 0x3540, 0x8, 0xC, 0x1377C, 0x8, 0x68, 0x60, 721, 0x13274, 0x1F064, 0x3684, 31, 0x440, 0x43F, 0x170A0, -1, 1};
    c.camera = {menuRoot, {0xD8, 0x21C, 0xB0C}, 0x64, 0x4, 0x8, 0x1C, false, true};
    return c;
}
N3dsConfig xy(bool legacy) {
    const uint32_t d = legacy ? 0x10 : 0;
    auto c = gen6(0x08CE1CE8 + d, 0x08C79C2C + d, 0x08C67154 + d, 0x08C6709E + d, legacy ? 0x012BA000 : 0x012B6000, 0x08C54044,
                  0x40, 0x08D03400 + d, legacy ? 0x08515B00 : 0x08515980);
    c.bagUiAt = 0x170;
    c.screensAt = {0x114, 0x1C0, 0x1F0};
    return c;
}
N3dsConfig oras() {
    auto c = gen6(0x08CF727C, 0x08C7D350, 0x08C6A880, 0x08C6A7B2, 0x01307000, 0x08C57660, 0x4C, 0x08D1E3FC, 0x0852FCF0);
    c.pockets = ORAS_POCKETS;
    c.save.playTime = 0x1178; c.save.misc = 0x3548; c.save.zukan = 0x13774; c.save.eventWork = 0x1326C; c.save.box = 0x2F8C4;
    c.save.boxLayout = 0x367C; c.save.hallOfFame = 0x17BC8; c.save.repel = 0x16BFE;
    c.bagUiAt = 0x174;
    c.screensAt = {0x118, 0x1C4, 0x1F4}; // X's, 4 bytes on (the app's Gen6Reader.ORAS_SCREENS)
    c.recordStatsAt = 0xF6; c.recordStagesAt = 0x104;
    c.camera.path = {0xE8, 0x5C, 0xAF8};
    return c;
}
N3dsConfig gen7(bool ultra) {
    N3dsConfig c {};
    c.party = ultra ? 0x33F7FA44 : 0x34195E10;
    c.myStatus = ultra ? 0x33012818 : 0x330D67D0;
    c.bag = ultra ? 0x33011934 : 0x330D5934;
    c.zone = ultra ? 0x300019CC : 0x300019AC;
    if (ultra) c.pockets = {{0x000, 427, ITEMS}, {0x6AC, 198, KEYS}, {0x9C4, 108, MACHINES}, {0xB74, 60, MEDICINE}, {0xC64, 67, BERRIES}, {0xD70, 35, KEYS}, {0xDFC, 11, KEYS}};
    else c.pockets = {{0x000, 430, ITEMS}, {0x6B8, 184, KEYS}, {0x998, 108, MACHINES}, {0xB48, 64, MEDICINE}, {0xC48, 72, BERRIES}, {0xD68, 30, KEYS}};
    c.staticModule = ultra ? 0x008B2000 : 0x00869000;
    c.fieldModule = "FieldRo"; c.battleModule = "Battle";
    c.notScreens = SM_NOT_SCREENS;
    c.fieldMenuWord = 0x300002A0; c.fieldMenuPath = {0x2A8, ultra ? 0x239 : 0x235};
    c.fieldHold = ultra ? 0x30001ABC : 0x30001A9C; c.fieldHoldPath = {0x7C, 0x14C}; c.fieldHoldFrom = 3;
    c.battleMenu = 0x30000380; c.battleMenuPath = {0x1D0, 0xC08}; c.battleSubmenuPath = {0x1B8, 0x170};
    c.battlerPlayer = 0x30000404; c.battlerFoe = 0x30000420;
    c.battleMovesAt = 0x1FC; c.recordBattle = 0x2F8; c.battleBack = 0xD4; c.paramStatsAt = 8;
    c.foeRecords = true;
    c.recordStatsAt = 0x1DA; c.recordStagesAt = 0x1EA;
    c.playerPos = ultra ? 0x3000087C : 0x300002A0;
    c.playerPosPath = ultra ? std::vector<int> {0xC} : std::vector<int> {0x2A8, 0x3A4, 0x68};
    c.camera = {0x300002A0, {0x2A8}, ultra ? 0x378 : 0x374, 0x10, 0x14, 0x20, true, false};
    c.languageAt = 0x35; c.nameAt = 0x38;
    c.bagGen7 = true;
    c.save = {ultra ? 0x3FED0 : 0x3FC58, ultra ? 0x38D8 : 0x3688, 0x4, -1, ultra ? 0x23D4 : 0x238C, 0x88, 0xF0, 0x8C, 807,
              ultra ? 0x15D0 : 0x1584, ultra ? 0x417C : 0x3F04, ultra ? 0x3B90 : 0x3918, 32, 0x5E6, 0x5E3, -1, ultra ? 0x2024 : 0x1F64, 2};
    return c;
}

uint16_t u16(const uint8_t* p) { return uint16_t(p[0] | p[1] << 8); }
uint32_t u32(const uint8_t* p) { return uint32_t(p[0]) | uint32_t(p[1]) << 8 | uint32_t(p[2]) << 16 | uint32_t(p[3]) << 24; }
// A pointer into the game's heap: Gen 6's at 0x08000000, Sun / Moon's at 0x30000000.
bool in_heap(uint32_t a) { return (a >= 0x08000000 && a < 0x10000000) || (a >= 0x30000000 && a < 0x40000000); }

std::string utf8(const uint8_t* p, int units) {
    std::string out;
    for (int i = 0; i < units; i++) {
        uint32_t c = u16(p + i * 2);
        if (c == 0) break;
        if (c >= 0xD800 && c < 0xDC00 && i + 1 < units) c = 0x10000 + ((c - 0xD800) << 10) + (u16(p + ++i * 2) - 0xDC00u);
        // The games' own signs for the genders.
        if (c == 0xE08E || c == 0x246D) c = 0x2642;
        else if (c == 0xE08F || c == 0x246E) c = 0x2640;
        if (c < 0x80) out += char(c);
        else if (c < 0x800) { out += char(0xC0 | c >> 6); out += char(0x80 | (c & 63)); }
        else if (c < 0x10000) { out += char(0xE0 | c >> 12); out += char(0x80 | (c >> 6 & 63)); out += char(0x80 | (c & 63)); }
        else { out += char(0xF0 | c >> 18); out += char(0x80 | (c >> 12 & 63)); out += char(0x80 | (c >> 6 & 63)); out += char(0x80 | (c & 63)); }
    }
    return out;
}

// The party stats' one status number (1 paralysis, 2 sleep, 3 freeze, 4 burn, 5 poison) as Gen 3's bits, which the shared
// views read.
uint32_t status_bits(uint32_t n) {
    static constexpr uint32_t bits[] = {0, 0x40, 3, 0x20, 0x10, 0x08};
    return n < 6 ? bits[n] : 0;
}

uint32_t sum_of(const std::vector<uint8_t>& b) { // FNV-1a, by words
    uint32_t h = 2166136261u;
    for (size_t i = 0; i + 4 <= b.size(); i += 4) h = (h ^ u32(&b[i])) * 16777619u;
    return h;
}

bool has(const std::vector<std::string>& names, const char* one) { return std::find(names.begin(), names.end(), one) != names.end(); }
} // namespace

const N3dsConfig* n3ds_config(N3dsTitle title, uint64_t titleId) {
    static const N3dsConfig plain = xy(false), legacy = xy(true), hoenn = oras(), alola = gen7(false), ultra = gen7(true);
    switch (title) {
    // The Legacy hacks keep X's and Y's kinds under title ids of their own.
    case N3dsTitle::X: return titleId == 0x0004000000055D00ull ? &plain : &legacy;
    case N3dsTitle::Y: return titleId == 0x0004000000055E00ull ? &plain : &legacy;
    case N3dsTitle::OmegaRuby: case N3dsTitle::AlphaSapphire: return &hoenn;
    case N3dsTitle::Sun: case N3dsTitle::Moon: return &alola;
    case N3dsTitle::UltraSun: case N3dsTitle::UltraMoon: return &ultra;
    default: return nullptr;
    }
}

std::optional<N3dsMon> n3ds_decode(const uint8_t* raw, bool stored) {
    uint8_t p[PARTY] = {}, shuffled[PARTY] = {};
    const uint32_t ec = u32(raw);
    const int size = stored ? STORED : PARTY;
    std::memcpy(shuffled, raw, 8);
    uint32_t seed = ec;
    for (int i = 8; i < size; i += 2) {
        if (i == STORED) seed = ec; // the party stats: the cipher started again
        seed = seed * 0x41C64E6Du + 0x6073u;
        const uint16_t v = uint16_t(u16(raw + i) ^ (seed >> 16));
        shuffled[i] = uint8_t(v); shuffled[i + 1] = uint8_t(v >> 8);
    }
    static const char* const orders[] = {"ABCD", "ABDC", "ACBD", "ACDB", "ADBC", "ADCB", "BACD", "BADC", "BCAD", "BCDA", "BDAC", "BDCA",
        "CABD", "CADB", "CBAD", "CBDA", "CDAB", "CDBA", "DABC", "DACB", "DBAC", "DBCA", "DCAB", "DCBA"};
    const char* order = orders[((ec >> 13) & 31) % 24];
    std::memcpy(p, shuffled, sizeof p);
    for (int k = 0; k < 4; k++) std::memcpy(p + 8 + 56 * (order[k] - 'A'), shuffled + 8 + 56 * k, 56);
    uint16_t sum = 0;
    for (int i = 8; i < STORED; i += 2) sum = uint16_t(sum + u16(p + i));
    if (sum != u16(p + 6)) return {};
    N3dsMon m;
    m.species = u16(p + 8);
    if (m.species == 0) return {};
    m.personality = ec; // what the companion keys a Pokemon by
    m.pid = u32(p + 0x18);
    m.otId = u32(p + 0xC);
    m.shiny = ((m.otId ^ m.otId >> 16 ^ m.pid >> 16 ^ m.pid) & 0xFFFF) < 16;
    m.heldItem = u16(p + 0xA);
    m.experience = u32(p + 0x10);
    m.ability = p[0x14];
    m.nature = p[0x1C];
    m.form = p[0x1D] >> 3;
    m.gender = p[0x1D] & 4 ? PD_GENDER_NONE : p[0x1D] & 2 ? PD_GENDER_FEMALE : PD_GENDER_MALE;
    const uint32_t iv = u32(p + 0x74);
    for (int i = 0; i < 6; i++) { m.evs[i] = p[0x1E + i]; m.ivs[i] = int(iv >> (5 * i) & 31); }
    m.egg = iv >> 30 & 1;
    m.nickname = utf8(p + 0x40, 12);
    for (int i = 0; i < 4; i++) { m.moves[i] = u16(p + 0x5A + i * 2); m.pp[i] = p[0x62 + i]; }
    m.friendship = p[0x93] == 1 ? p[0xA2] : p[0xCA]; // toward whoever has it now
    if (!stored) {
        m.status = status_bits(u32(p + 0xE8));
        m.level = p[0xEC];
        m.hp = u16(p + 0xF0);
        m.maxHp = u16(p + 0xF2);
        m.stats[0] = m.maxHp;
        for (int i = 0; i < 5; i++) m.stats[i + 1] = u16(p + 0xF4 + i * 2);
    }
    return m;
}

void n3ds_island_spot(float x, float z, float& px, float& py) { px = -11.99f + x * 0.0059f; py = -26.09f + z * 0.0059f; }

N3dsReader::N3dsReader(const N3dsCart& cart, N3dsMemory memory)
    : cart(cart), memory(std::move(memory)), config(n3ds_config(cart.title, cart.titleId)) {}

void N3dsReader::reset() {
    seen.reset(); streak = 0; freeReads = 0;
    inBattle = false; battleInput = PD_BATTLE_NONE; battleUiSure = false;
    player.reset(); foe.reset(); foeTeam.clear(); foeActive = -1; foeSource = 0;
    partyOrder.clear(); partyOut = 0;
    boxSum = 0; samples = 0; island = 0;
    camSetup = 0; camBased = camOurs = false; yawOff = pitchOff = 0; camZone = -1;
}

bool N3dsReader::words(uint32_t at, uint32_t& out) const {
    uint8_t b[4];
    if (!memory.read(at, b, 4)) return false;
    out = u32(b);
    return true;
}

// The address a path leads to from a root (Gen6Reader.chained); 0 where a pointer isn't one into the heap.
uint32_t N3dsReader::chained(uint32_t root, const std::vector<int>& path) const {
    if (path.empty()) return root;
    uint32_t a = 0;
    if (!words(root, a)) return 0;
    for (size_t i = 0; i + 1 < path.size(); i++)
        if (!in_heap(a) || !words(a + uint32_t(path[i]), a)) return 0;
    return in_heap(a) ? a + uint32_t(path.back()) : 0;
}

// The names of the modules (CROs) loaded after the static one, its header's "next" chain.
std::vector<std::string> N3dsReader::modules() const {
    std::vector<std::string> out;
    uint32_t magic = 0, a = 0;
    if (!words(config->staticModule + 0x80, magic) || magic != 0x304F5243 || !words(config->staticModule + 0x88, a)) return out;
    for (int n = 0; n < 32 && a; n++) {
        uint32_t name = 0;
        if (!words(a + 0x84, name)) break;
        std::string s;
        for (uint32_t i = 0; i < 48; i++) {
            uint8_t c = 0;
            if (!memory.read(name + i, &c, 1) || c < 0x20 || c > 0x7E) break;
            s += char(c);
        }
        out.push_back(s);
        if (!words(a + 0x88, a)) break;
    }
    return out;
}

bool N3dsReader::field_held() const {
    if (!config->fieldHold) return false;
    const uint32_t at = chained(config->fieldHold, config->fieldHoldPath);
    uint8_t v = 0;
    if (!at || !memory.read(at, &v, 1)) return false;
    return config->fieldHoldFrom ? v >= config->fieldHoldFrom : (v & 2) != 0;
}

std::optional<N3dsScene> N3dsReader::scene_of(const std::vector<std::string>& names) const {
    if (names.empty()) return {};
    if (has(names, config->fieldModule)) {
        for (const char* t : config->fieldTouch) if (has(names, t)) return N3dsScene::Menu;
        if (config->fieldMenuWord) {
            // Sun / Moon: the byte is set under a text box and through a door too, so not while the game holds the player,
            // and from the field (or a battle) only soon after an X press.
            const uint32_t at = chained(config->fieldMenuWord, config->fieldMenuPath);
            uint8_t v = 0;
            const bool open = at && memory.read(at, &v, 1) && v && !field_held();
            if (!open) return N3dsScene::Field;
            return (scene == N3dsScene::Field || scene == N3dsScene::Battle) && sinceXPress > X_MENU_MS ? N3dsScene::Field : N3dsScene::Menu;
        }
        uint32_t field = 0;
        uint8_t b[0x28];
        const bool open = words(config->fieldMenuRoot, field) && in_heap(field) &&
            memory.read(field + uint32_t(config->fieldMenuOffset), b, sizeof b) && u32(b) && b[0x24] == 1;
        return open ? N3dsScene::Menu : N3dsScene::Field;
    }
    // The nickname keyboard after a catch is loaded beside the battle.
    // The nickname keyboard, a contest: the touch screen's own, under the battle's module (the app's BATTLE_SCREENS).
    if (has(names, config->battleModule))
        return has(names, "DllStrInput") || has(names, "DllContestCommon") ? N3dsScene::Screen : N3dsScene::Battle;
    for (const auto& n : names)
        if (std::none_of(config->notScreens.begin(), config->notScreens.end(), [&](const char* s) { return n == s; })) return N3dsScene::Screen;
    return {};
}

bool N3dsReader::tick(int64_t nowMs, int64_t sinceX) {
    if (!config) return false;
    now = nowMs;
    sinceXPress = sinceX;
    const auto wasScene = scene;
    const auto wasInput = battleInput;
    const bool wasBattle = inBattle;
    const auto names = modules();
    onField = has(names, config->fieldModule);
    const auto read = scene_of(names);
    streak = read == seen ? streak + 1 : 1;
    seen = read;
    // Out of one of the game's screens the field's module loads about a second before the X menu is set again.
    const int needed = scene == N3dsScene::Screen && read == N3dsScene::Field ? 11 : scene == N3dsScene::Menu && read == N3dsScene::Field ? 3 : 2;
    if (read && *read != scene && streak >= needed) scene = *read;
    const bool held = onField && field_held();
    freeReads = held ? 0 : freeReads + 1;
    fieldHeld = held || freeReads < 3;
    read_battle(has(names, config->battleModule));
    return scene != wasScene || battleInput != wasInput || inBattle != wasBattle;
}

// ---- battles ------------------------------------------------------------------------------------------------------

std::optional<N3dsBattleMon> N3dsReader::battle_mon(const uint8_t* rec) const {
    N3dsBattleMon m;
    m.species = u16(rec + 0xC);
    if (m.species == 0 || m.species > 809) return {};
    m.maxHp = u16(rec + 0xE);
    m.hp = u16(rec + 0x10);
    m.level = rec[0x18];
    int n = 0;
    for (int i = 0; i < 4; i++) {
        const uint8_t* o = rec + config->battleMovesAt + i * 14;
        const int id = u16(o);
        if (id && id <= 1000) m.moves[size_t(n++)] = {id, o[2], o[3]};
    }
    m.source = u32(rec);
    m.battle = u32(rec + config->recordBattle);
    if (config->recordStatsAt) {
        const uint8_t* s = rec + config->recordStatsAt;
        const uint8_t* st = rec + config->recordStagesAt;
        // The record's order (Attack, Defense, Sp. Atk, Sp. Def, Speed) put in the companion's (Speed third).
        static constexpr int from[] = {0, 1, 4, 2, 3, 5, 6};
        m.hasStats = std::all_of(st, st + 7, [](uint8_t v) { return v <= 12; });
        for (int i = 0; i < 5; i++) m.stats[size_t(i)] = u16(s + from[i] * 2);
        for (int i = 0; i < 7 && m.hasStats; i++) m.stages[size_t(i)] = int(st[from[i]]) - 6;
    }
    return m;
}

void N3dsReader::read_battlers(uint32_t playerAt, uint32_t foeAt) {
    uint8_t rec[0x300];
    const size_t size = size_t(config->recordBattle + 4);
    uint32_t p = 0, f = 0;
    if (!words(playerAt, p) || !words(foeAt, f)) return;
    if (in_heap(p) && memory.read(p, rec, size)) player = battle_mon(rec);
    if (in_heap(f) && memory.read(f, rec, size)) foe = battle_mon(rec);
}

namespace {
// The battle's controller at a menu, as nothing else in the heap reads (Gen6Reader.battleUiAtMenu).
bool ui_at_menu(const uint8_t* b) {
    const uint32_t command = u32(b), moves = u32(b + 4), up = u32(b + 0xC);
    return (b[0x17] == 1 || b[0x17] == 2) && in_heap(command) && in_heap(moves) && command != moves && u32(b + 8) == 0 &&
        (up == 0 || up == command || up == moves) && b[0x10] == 0 && u16(b + 0x12) == 0 && b[0x14] == 0 && b[0x15] == 0 && b[0x16] == 0;
}
}

uint32_t N3dsReader::find_battle_ui() {
    if (now - battleUiSearched < 1000) return 0;
    battleUiSearched = now;
    const uint32_t from = config->battleUi - BATTLE_UI_SEARCH;
    std::vector<uint8_t> window(2 * BATTLE_UI_SEARCH);
    if (!memory.read(from, window.data(), window.size())) return 0;
    uint32_t found = 0;
    const size_t size = size_t(config->recordBattle + 4);
    uint8_t rec[0x300];
    for (size_t i = 0; i + BATTLE_UI_BYTES <= window.size(); i += 4) {
        if (!ui_at_menu(&window[i])) continue;
        const uint32_t panel = u32(&window[i]);
        uint32_t p = 0, f = 0;
        const auto mon = [&](uint32_t at) { return in_heap(at) && memory.read(at, rec, size) && battle_mon(rec); };
        if (!words(panel + PANEL_PLAYER, p) || !words(panel + PANEL_FOE, f) || !mon(p) || !mon(f)) continue;
        if (found) return 0; // two places: neither is sure
        found = from + uint32_t(i);
    }
    return found;
}

void N3dsReader::read_battle(bool battleModule) {
    if (!battleModule) {
        battleUiSure = false;
        inBattle = false;
        battleInput = PD_BATTLE_NONE;
        player.reset(); foe.reset();
        foeTeam.clear(); foeActive = -1; foeSource = 0;
        partyOrder.clear(); partyOut = 0;
        return;
    }
    inBattle = true;
    battleInput = PD_BATTLE_BUSY;
    if (config->battleUi) {
        if (!battleUiAt) battleUiAt = config->battleUi;
        uint8_t ui[0x1F8]; // to the last of screensAt
        bool ok = memory.read(battleUiAt, ui, sizeof ui);
        if (!battleUiSure) {
            if (ok && ui_at_menu(ui)) battleUiSure = true;
            else if (const uint32_t at = find_battle_ui()) {
                battleUiAt = at;
                battleUiSure = true;
                ok = memory.read(at, ui, sizeof ui);
            }
        }
        // Until the controller has shown a menu, what's at the address may be anything.
        if (!ok || !battleUiSure) return;
        if (in_heap(u32(ui))) read_battlers(u32(ui) + PANEL_PLAYER, u32(ui) + PANEL_FOE);
        const bool screen = std::any_of(config->screensAt.begin(), config->screensAt.end(), [&](int at) { return in_heap(u32(ui + at)); });
        if (ui[0x17] == 1) battleInput = PD_BATTLE_ACTION;
        else if (ui[0x17] == 2) battleInput = PD_BATTLE_MOVE;
        else if (screen) battleInput = PD_BATTLE_PARTY_OPEN;
        else if (!u32(ui) && !u32(ui + 4) && !u32(ui + 0xC)) {
            // The bag's 1 stays through the turn after it: only while its own screen is there.
            if (ui[0x10] == 1 && (!config->bagUiAt || in_heap(u32(ui + config->bagUiAt)))) battleInput = PD_BATTLE_BAG_OPEN;
            else if (ui[0x10] == 2) battleInput = PD_BATTLE_PARTY_OPEN;
        }
    } else {
        const uint32_t menuAt = chained(config->battleMenu, config->battleMenuPath), subAt = chained(config->battleMenu, config->battleSubmenuPath);
        uint8_t menu = 0, sub = 0;
        if (menuAt && subAt && memory.read(menuAt, &menu, 1) && memory.read(subAt, &sub, 1)) {
            if (menu == 5) battleInput = PD_BATTLE_ACTION;
            else if (menu == 2) battleInput = PD_BATTLE_MOVE;
            else if (menu == 1) battleInput = sub == 3 || sub == 5 ? PD_BATTLE_BAG_OPEN : sub == 2 ? PD_BATTLE_PARTY_OPEN : PD_BATTLE_BUSY;
        }
        read_battlers(config->battlerPlayer, config->battlerFoe);
    }
    // The foe's side from the battle's own objects: again when the one out changes, and until it holds up.
    if (!foe) { foeTeam.clear(); foeActive = -1; foeSource = 0; }
    else if (foe->source && (foe->source != foeSource || foe->species != foeSpecies || foe->level != foeLevel)) read_foe_side();
    if (foeActive >= 0 && foe) { // the one out follows its battle record's HP
        auto& m = foeTeam[size_t(foeActive)];
        if (m.species == foe->species) { m.hp = foe->hp; m.maxHp = foe->maxHp; }
    }
    if (config->battleUi && player && player->source && player->source != partyOut) read_party_order();
}

// The Pokemon behind a battle object: its word at +4 is its record, with the party stats where this game keeps them.
std::optional<N3dsMon> N3dsReader::param_mon(uint32_t param) const {
    uint32_t core = 0, stats = 0;
    uint8_t raw[PARTY];
    if (!in_heap(param) || !words(param + 4, core) || !in_heap(core) || !memory.read(core, raw, STORED)) return {};
    if (config->paramStatsAt >= 0) { if (!words(param + uint32_t(config->paramStatsAt), stats) || !in_heap(stats)) return {}; }
    else stats = core + PARTY_STATS_AT;
    if (!memory.read(stats, raw + STORED, PARTY - STORED)) return {};
    return n3ds_decode(raw, false);
}

void N3dsReader::read_foe_side() {
    auto active = param_mon(foe->source);
    if (!active || active->species != foe->species) return;
    foeSource = foe->source; foeSpecies = foe->species; foeLevel = foe->level;
    foeTeam = {*active};
    foeActive = 0;
    uint32_t party = 0;
    uint8_t list[0x1C];
    if (!in_heap(foe->battle) || !words(foe->battle - uint32_t(config->battleBack) + 4, party) || !in_heap(party) || !memory.read(party, list, sizeof list)) return;
    const uint32_t count = u32(list + 0x18);
    if (count < 1 || count > 6) return;
    std::vector<N3dsMon> team;
    int at = -1;
    for (uint32_t i = 0; i < count; i++) {
        const uint32_t obj = u32(list + i * 4);
        if (obj == foe->source) { at = int(i); team.push_back(*active); continue; }
        auto m = param_mon(obj);
        if (!m) return;
        team.push_back(*m);
    }
    if (at < 0) return; // a party that doesn't list the one out isn't the foe's
    foeTeam = std::move(team);
    foeActive = at;
}

// The party screen's order (N3dsPartyOrder): the one out first, a switch trades the two places.
void N3dsReader::read_party_order() {
    uint32_t party = 0;
    uint8_t raw[0x1C];
    if (!in_heap(player->battle) || !words(player->battle - uint32_t(config->battleBack), party) || !in_heap(party) || !memory.read(party, raw, sizeof raw)) return;
    const uint32_t count = u32(raw + 0x18);
    if (count < 1 || count > 6) return;
    std::vector<uint32_t> list;
    for (uint32_t i = 0; i < count; i++) list.push_back(u32(raw + i * 4));
    if (std::find(list.begin(), list.end(), player->source) == list.end()) return;
    auto a = list, b = partyOrder;
    std::sort(a.begin(), a.end()); std::sort(b.begin(), b.end());
    if (a != b) {
        partyOrder = list;
        std::swap(partyOrder[0], *std::find(partyOrder.begin(), partyOrder.end(), player->source));
    } else {
        auto was = std::find(partyOrder.begin(), partyOrder.end(), partyOut), sent = std::find(partyOrder.begin(), partyOrder.end(), player->source);
        if (was != partyOrder.end()) std::swap(*was, *sent);
    }
    partyOut = player->source;
}

int N3dsReader::switch_slot(uint32_t key) const {
    for (size_t i = 0; i < partyOrder.size(); i++)
        if (const auto m = param_mon(partyOrder[i]); m && m->personality == key) return int(i);
    return -1;
}

// X / Omega Ruby, whose party screen's places are known, from the command or the move menu.
bool N3dsReader::can_switch() const {
    return config && config->battleUi && partyOrder.size() > 1 && (battleInput == PD_BATTLE_ACTION || battleInput == PD_BATTLE_MOVE);
}

int N3dsReader::wild() const { // a wild Pokemon is made with the player's own trainer ID, a trainer's has its own
    if (foeActive < 0 || !trainerRead) return -1;
    return foeTeam[size_t(foeActive)].otId == trainerId ? 1 : 0;
}
bool N3dsReader::reads_foe() const { return config && config->foeRecords; }

// ---- the full read ------------------------------------------------------------------------------------------------

// The party's own list (the app's Gen6Reader.partyOrder): six pointers to the slots' objects in the party's order, 0x8C before
// the records, then the count. A SWITCH in the game trades pointers, not records.
template <typename Memory> static std::vector<int> party_places(Memory& memory, uint32_t party) {
    const std::vector<int> all {0, 1, 2, 3, 4, 5};
    uint8_t list[0x1C];
    if (!memory.read(party - 0x8C, list, sizeof list)) return all;
    std::vector<int> order;
    for (int i = 0; i < 6; i++) {
        const uint32_t off = u32(list + 4 * i) - (party - 0x40);
        if (off % STRIDE || off / STRIDE >= 6 || std::find(order.begin(), order.end(), int(off / STRIDE)) != order.end()) return all;
        order.push_back(int(off / STRIDE));
    }
    if (list[0x18] >= 1 && list[0x18] <= 6) order.resize(list[0x18]);
    return order;
}

bool N3dsReader::sample(DsCompanion& out) {
    if (!config) return false;
    const auto& s = config->save;
    std::vector<uint8_t> raw(STRIDE * 6);
    uint8_t status[0x170];
    if (!memory.read(config->party, raw.data(), raw.size()) || !memory.read(config->myStatus, status, sizeof status)) return false;
    out.trainer = utf8(status + config->nameAt, 13);
    if (out.trainer.empty()) { out.valid = false; return false; } // the title: no save loaded yet
    language = status[config->languageAt];
    trainerId = u32(status);
    trainerRead = true;
    out.game = DsGame::N3ds; // the shared views ask ds_external for this one
    out.playerGender = status[5] == 1;

    party.clear();
    out.party.clear();
    for (const int i : party_places(memory, config->party)) {
        uint8_t one[PARTY];
        std::memcpy(one, &raw[size_t(i * STRIDE)], STORED);
        std::memcpy(one + STORED, &raw[size_t(i * STRIDE + PARTY_STATS_AT)], PARTY - STORED);
        if (auto m = n3ds_decode(one, false)) {
            party.push_back(*m);
            out.party.push_back(*m);
            out.party.back().species = cart.shown_id(m->species, m->form);
        }
    }
    out.bag.clear();
    std::vector<uint8_t> entries;
    for (const auto& p : config->pockets) {
        entries.resize(size_t(p.capacity) * 4);
        if (!memory.read(config->bag + uint32_t(p.offset), entries.data(), entries.size())) continue;
        for (int i = 0; i < p.capacity; i++) {
            const uint32_t v = u32(&entries[size_t(i) * 4]);
            const int id = int(config->bagGen7 ? v & 0x3FF : v & 0xFFFF), n = int(config->bagGen7 ? v >> 10 & 0x3FF : v >> 16);
            if (!id) break;
            out.bag.push_back({id, n, p.pocket});
        }
    }
    uint8_t z[2];
    zone = memory.read(config->zone, z, 2) ? u16(z) : -1;
    out.map = zone;

    uint8_t time[4], misc[0x10];
    if (memory.read(config->bag + uint32_t(s.misc), misc, sizeof misc)) {
        out.money = int(std::min<uint32_t>(u32(misc + s.moneyAt), 9999999));
        out.badges = s.badgesAt < 0 ? 0 : misc[s.badgesAt];
    }
    if (memory.read(config->bag + uint32_t(s.playTime), time, sizeof time)) { out.hours = u16(time); out.minutes = time[2]; }
    std::vector<uint8_t> dex(size_t(s.seenAt - s.ownedAt + s.seenBytes * 4));
    out.dexValid = memory.read(config->bag + uint32_t(s.zukan + s.ownedAt), dex.data(), dex.size());
    out.seenCount = out.caughtCount = 0;
    out.dexSeen.assign(size_t(s.species + 1), 0);
    out.dexCaught.assign(size_t(s.species + 1), 0);
    if (out.dexValid) for (int n = 0; n < s.species; n++) {
        const uint8_t bit = uint8_t(1 << (n & 7));
        const bool own = dex[size_t(n >> 3)] & bit;
        bool saw = own; // any of the sets: each gender, plain and shiny
        for (int set = 0; set < 4; set++) saw |= (dex[size_t(s.seenAt - s.ownedAt + set * s.seenBytes + (n >> 3))] & bit) != 0;
        if (own) { out.dexCaught[size_t(n + 1)] = 1; out.caughtCount++; }
        if (saw) { out.dexSeen[size_t(n + 1)] = 1; out.seenCount++; }
    }
    out.nationalDex = true;
    uint8_t b[12];
    champion = s.hallOfFame >= 0 && memory.read(config->bag + uint32_t(s.hallOfFame), b, 2) && u16(b) >= 1 && u16(b) <= s.species;
    out.repelSteps = s.repel >= 0 && memory.read(config->bag + uint32_t(s.repel), b, 2) ? (u16(b) + s.repelPerStep - 1) / s.repelPerStep : 0;

    // Sun / Moon: outdoors the player's position on the island's picture, indoors the last outdoor spot there.
    if (config->playerPos && zone >= 0 && size_t(zone) < cart.zoneIsland.size()) {
        const int here = cart.zoneIsland[size_t(zone)];
        const uint32_t at = here && cart.zoneOutdoor[size_t(zone)] ? chained(config->playerPos, config->playerPosPath) : 0;
        if (at && memory.read(at, b, 12)) {
            float pos[3], x, y;
            std::memcpy(pos, b, 12);
            n3ds_island_spot(pos[0], pos[2], x, y);
            if (x >= 0 && x <= 256 && y >= 0 && y <= 256) { islandX = x; islandY = y; island = here; }
        }
        if (here != island) island = 0;
    }
    if (samples++ % 5 == 0) read_boxes(out);
    out.boxes = boxes;
    out.valid = true;
    return true;
}

void N3dsReader::read_boxes(DsCompanion&) {
    const auto& s = config->save;
    const size_t records = size_t(s.boxCount) * 30 * STORED;
    std::vector<uint8_t> raw(size_t(s.layoutSize) + records);
    if (!memory.read(config->bag + uint32_t(s.boxLayout), raw.data(), size_t(s.layoutSize)) ||
        !memory.read(config->bag + uint32_t(s.box), raw.data() + s.layoutSize, records)) return;
    const uint32_t sum = sum_of(raw) | 1;
    if (sum == boxSum) return;
    boxSum = sum;
    boxes.assign(size_t(s.boxCount), {});
    for (int i = 0; i < s.boxCount; i++) {
        auto& box = boxes[size_t(i)];
        box.name = utf8(&raw[size_t(i) * 0x22], 0x11);
        for (int k = 0; k < 30; k++) {
            auto m = n3ds_decode(&raw[size_t(s.layoutSize) + size_t(i * 30 + k) * STORED], true);
            if (!m) continue;
            // Its level from its EXP and its stats as the game works them out when it's withdrawn, at full HP.
            if (const auto* r = cart.personal(m->species, m->form)) {
                m->level = 1;
                while (m->level < 100 && pd_exp_at(r->growth, m->level + 1) <= m->experience) m->level++;
                const auto base = [&](size_t j) { return (2 * r->stats[j] + m->ivs[j] + m->evs[j] / 4) * m->level / 100; };
                m->hp = m->maxHp = m->stats[0] = m->species == 292 ? 1 : base(0) + m->level + 10;
                const int up = m->nature / 5, down = m->nature % 5;
                for (int j = 0; j < 5; j++) {
                    const int v = base(size_t(j) + 1) + 5;
                    m->stats[size_t(j) + 1] = up == down ? v : j == up ? v * 110 / 100 : j == down ? v * 90 / 100 : v;
                }
                for (size_t j = 0; j < 4; j++) if (const auto* mv = cart.move_data(m->moves[j]); mv && !m->pp[j]) m->pp[j] = mv->pp;
            }
            box.mons[size_t(k)] = *m;
            box.mons[size_t(k)].species = cart.shown_id(m->species, m->form);
            box.has[size_t(k)] = true;
        }
    }
}

namespace {
void fill_mon(pd_mon& d, const DsMon& m) {
    d = {};
    d.species = m.species;
    std::snprintf(d.nickname, sizeof d.nickname, "%s", m.nickname.c_str());
    d.gender = pd_gender(m.gender);
    d.level = m.level; d.hp = m.hp; d.maxHp = m.maxHp; d.status = m.status;
    for (size_t i = 0; i < 4; i++) { d.moves[i] = m.moves[i]; d.pp[i] = m.pp[i]; }
    d.personality = m.personality;
    d.shiny = m.shiny;
    d.hasExperience = d.hasHeldItem = d.hasFriendship = true;
    d.experience = m.experience; d.heldItem = m.heldItem; d.friendship = m.friendship;
    d.egg = m.egg;
}
}

void N3dsReader::battle_snapshot(const DsCompanion& live, pd_snapshot& out) const {
    out = {};
    out.foeActive = out.foeNext = out.partyActive = -1;
    out.money = live.money;
    out.mapsec = live.map;
    out.valid = live.valid;
    for (const auto& m : live.party) if (out.partyCount < PD_PARTY_SIZE) fill_mon(out.party[out.partyCount++], m);
    out.inBattle = inBattle && player && foe;
    out.battleState = battleInput;
    if (!out.inBattle) return;
    const auto put = [&](pd_battle_mon& d, const N3dsBattleMon& b, const N3dsMon* own) {
        d.species = cart.shown_id(b.species, own ? own->form : 0); d.level = b.level; d.hp = b.hp; d.maxHp = b.maxHp;
        const auto* r = cart.personal(b.species, own ? own->form : 0);
        d.type1 = r ? r->type1 : -1;
        d.type2 = r ? r->type2 : -1;
        for (size_t i = 0; i < 4; i++) { d.moves[i] = b.moves[i].id; d.pp[i] = b.moves[i].pp; }
        if (own) {
            d.status = own->status; d.heldItem = own->heldItem; d.ability = own->ability; d.shiny = own->shiny;
            d.hasIvs = true;
            for (size_t i = 0; i < 6; i++) d.ivs[i] = own->ivs[i];
            for (size_t i = 0; i < 5; i++) d.stats[i] = own->stats[i + 1];
        }
        if (b.hasStats) {
            for (size_t i = 0; i < 5; i++) d.stats[i] = b.stats[i];
            for (size_t i = 0; i < 7; i++) d.stages[i + 1] = static_cast<signed char>(b.stages[i]);
        }
        d.hasFacts = own != nullptr;
    };
    // The player's battler is one of the party: the same species, and the closest level and HP.
    const N3dsMon* own = nullptr;
    for (size_t i = 0; i < party.size(); i++) {
        const auto& m = party[i];
        if (m.egg || m.species != player->species || m.level != player->level) continue;
        if (!own || (m.maxHp == player->maxHp && own->maxHp != player->maxHp)) { own = &m; out.partyActive = int(i); }
    }
    put(out.battlers[PD_POS_PLAYER_LEFT], *player, own);
    put(out.battlers[PD_POS_OPPONENT_LEFT], *foe, foeActive >= 0 ? &foeTeam[size_t(foeActive)] : nullptr);
    out.isTrainer = wild() == 0;
    if (out.isTrainer) {
        for (const auto& m : foeTeam) {
            fill_mon(out.foes[out.foeCount], m);
            out.foes[out.foeCount++].species = cart.shown_id(m.species, m.form);
        }
        out.foeActive = foeActive;
    }
}

// ---- AUTO REFILL (N3dsRepelRefill) --------------------------------------------------------------------------------

bool N3dsReader::has_refill() const { return config && config->save.repel >= 0; }

bool N3dsReader::refill(int item, int steps) {
    if (!has_refill() || scene != N3dsScene::Field || !onField || fieldHeld || inBattle || steps <= 0) return false;
    const auto& p = config->pockets.front(); // ITEMS
    const uint32_t at = config->bag + uint32_t(p.offset), counter = config->bag + uint32_t(config->save.repel);
    std::vector<uint8_t> raw(size_t(p.capacity) * 4);
    uint8_t c[2];
    if (!memory.read(counter, c, 2) || !memory.read(at, raw.data(), raw.size())) return false;
    const int next = u16(c) + steps * config->save.repelPerStep;
    if (u16(c) == 0 || next > 0xFFFF) return false;
    const uint32_t mask = config->bagGen7 ? 0x3FF : 0xFFFF;
    const int shift = config->bagGen7 ? 10 : 16;
    int used = 0, found = -1;
    for (int i = 0; i < p.capacity && (u32(&raw[size_t(i) * 4]) & mask); i++, used++)
        if (found < 0 && int(u32(&raw[size_t(i) * 4]) & mask) == item) found = i;
    if (found < 0) return false;
    const uint32_t entry = u32(&raw[size_t(found) * 4]), count = entry >> shift & mask;
    if (!count) return false;
    // The bag first, so a write that fails never gives a spray for nothing. The last one: the entries after it move up.
    if (count > 1) {
        const uint32_t v = (entry & ~(mask << shift)) | (count - 1) << shift;
        const uint8_t b[4] = {uint8_t(v), uint8_t(v >> 8), uint8_t(v >> 16), uint8_t(v >> 24)};
        if (!memory.write(at + uint32_t(found) * 4, b, 4)) return false;
    } else {
        std::vector<uint8_t> rest(raw.begin() + (found + 1) * 4, raw.begin() + used * 4);
        rest.resize(rest.size() + 4, 0);
        if (!memory.write(at + uint32_t(found) * 4, rest.data(), rest.size())) return false;
    }
    const uint8_t b[2] = {uint8_t(next), uint8_t(next >> 8)};
    return memory.write(counter, b, 2);
}

// ---- the field camera (N3dsSession.cameraStep) --------------------------------------------------------------------

bool N3dsReader::has_camera() const { return config != nullptr; }

uint32_t N3dsReader::camera_setup() const {
    uint32_t a = 0;
    if (!words(config->camera.root, a)) return 0;
    for (int off : config->camera.path) if (!in_heap(a) || !words(a + uint32_t(off), a)) return 0;
    return in_heap(a) ? a + uint32_t(config->camera.setupAt) : 0;
}

float N3dsReader::camera(float zoom, float lookX, float lookY, float dt) {
    if (!config) return 0;
    const auto& cam = config->camera;
    const bool field = onField && (scene == N3dsScene::Field || scene == N3dsScene::Menu);
    if (!field) { camSetup = 0; return 0; }
    camResolved += dt;
    if (!camSetup || camResolved > 0.5f) {
        camSetup = camera_setup();
        camResolved = 0;
        if (!camSetup) return 0;
        uint8_t z[2];
        if (memory.read(config->zone, z, 2) && u16(z) != camZone) { // another map starts again from the game's angle
            if (camZone != -1) yawOff = pitchOff = 0;
            camZone = u16(z);
        }
    }
    const int fields[3] = {cam.pitch, cam.yaw, cam.distance};
    const float unit = cam.radians ? 180.0f / 3.14159265f : 1.0f; // degrees here whatever the game keeps
    std::array<float, 3> values;
    for (size_t k = 0; k < 3; k++) {
        if (!memory.read(camSetup + uint32_t(fields[k]), &values[k], 4)) { camSetup = 0; return 0; }
        if (k < 2) values[k] *= unit;
    }
    // A distance of 0 or less, or a tilt not looking down: not the setup (memory reused).
    if (!(values[2] > 0) || !(values[0] < 0)) { camSetup = 0; return 0; }
    for (size_t k = 0; k < 3; k++) if (!camBased || !camOurs || values[k] != camWritten[k]) camBase[k] = values[k];
    camBased = true;

    const float step = 3.0f * dt;
    camShown = std::fabs(zoom - camShown) <= step ? zoom : camShown + (zoom > camShown ? step : -step);
    yawOff = std::clamp(yawOff + lookX * 90.0f * dt, -40.0f, 40.0f);
    pitchOff = std::clamp(pitchOff + lookY * 45.0f * dt, -15.0f, 8.0f);
    const bool untouched = yawOff == 0 && pitchOff == 0 && camShown == 1.0f;
    if (untouched && !camOurs) return 0;
    const std::array<float, 3> targets {std::clamp(camBase[0] + pitchOff, std::min(-75.0f, camBase[0]), std::max(-12.0f, camBase[0])),
                                        camBase[1] + yawOff, camBase[2] * camShown};
    for (size_t k = 0; k < 3; k++) {
        const float v = k < 2 ? targets[k] / unit : targets[k];
        memory.write(camSetup + uint32_t(fields[k]), &v, 4);
        camWritten[k] = k < 2 ? v * unit : v; // as it reads back
    }
    camOurs = !untouched;
    return cam.turnsPad ? yawOff : 0;
}

void N3dsReader::camera_restore() {
    if (!config || !camSetup || !camOurs) return;
    const auto& cam = config->camera;
    const int fields[3] = {cam.pitch, cam.yaw, cam.distance};
    const float unit = cam.radians ? 180.0f / 3.14159265f : 1.0f;
    for (size_t k = 0; k < 3; k++) {
        const float v = k < 2 ? camBase[k] / unit : camBase[k];
        memory.write(camSetup + uint32_t(fields[k]), &v, 4);
        camWritten[k] = k < 2 ? v * unit : v;
    }
}
