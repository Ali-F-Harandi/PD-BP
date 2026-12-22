// The app's EngineSites.kt and NativeConfig.movedTo (keep them in step); pd_engine_sites.h says what it's for.
#include "pd_engine_sites.h"

#include <stdlib.h>
#include <string.h>

#include "pd_engine_sites_gen.h"
#include "../../shared/src/commonMain/cpp/pk_rom_touch.h"

#define MULT 1000003u

// enum pd_es_global's names, which must be the generated table's order.
static const char* const NAMES[PD_ES_COUNT] = {
    "actionCursor", "bagPockets", "battleMons", "battleStructPtr", "battleTypeFlags", "battlerControllerFuncs",
    "battlerPartyIndexes", "battlerPositions", "battlersCount", "enemyParty", "gMain", "mapHeader", "moveCursor",
    "objectEvents", "partyMenu", "playerParty", "playerPartyCount", "pokemonStoragePtr", "saveBlock1Ptr", "saveBlock2Ptr",
    "sentPokesToOpponent",
};

const char* pd_engine_sites_name(int global) {
    return global >= 0 && global < PD_ES_COUNT ? NAMES[global] : "";
}

static bool is_ram(uint32_t v) {
    return (v >= 0x02000000u && v < 0x02040000u) || (v >= 0x03000000u && v < 0x03008000u);
}

static int site_of(uint32_t fp) {
    int lo = 0, hi = PD_ES_SITES - 1;
    while (lo <= hi) {
        int mid = (lo + hi) / 2;
        if (PD_ES_SITE[mid] == fp) return PD_ES_SITE_GLOBAL[mid];
        if (PD_ES_SITE[mid] < fp) lo = mid + 1;
        else hi = mid - 1;
    }
    return -1;
}

static int cmp_u64(const void* a, const void* b) {
    uint64_t x = *(const uint64_t*) a, y = *(const uint64_t*) b;
    return x < y ? -1 : x > y;
}

uint32_t pd_engine_sites_version(void) { return PD_ES_SITES; }

bool pd_engine_sites_find(const uint8_t* rom, size_t size, uint32_t out[PD_ES_COUNT]) {
    memset(out, 0, PD_ES_COUNT * sizeof *out);
    if (PD_ES_GLOBALS != PD_ES_COUNT) return false;
    for (int i = 0; i < PD_ES_COUNT; i++)
        if (strcmp(PD_ES_NAMES[i], NAMES[i])) return false;
    if (!rom) return false;
    size_t end = (size < 0x02000000u ? size : 0x02000000u) & ~(size_t) 3;
    // Every vote as (global << 32 | the pool word), counted after a sort.
    uint64_t* votes = NULL;
    size_t n = 0, cap = 0;
#define HALF(o) ((uint32_t) rom[(o)] | (uint32_t) rom[(o) + 1] << 8)
    pk_rom_touch(rom, end < PK_ROM_PIECE ? end : PK_ROM_PIECE + 0x400);
    for (size_t at = 2 * PD_ES_BEFORE; at + 2 * PD_ES_AFTER + 2 <= end; at += 2) {
        pk_rom_walk(rom, end, at, 0x400); // a pool's word sits up to 1 KB past its `ldr`
        uint32_t insn = HALF(at);
        if ((insn & 0xF800) != 0x4800) continue;
        size_t pool = ((at + 4) & ~(size_t) 3) + (insn & 0xFF) * 4;
        if (pool + 4 > end) continue;
        uint32_t word = (uint32_t) rom[pool] | (uint32_t) rom[pool + 1] << 8 | (uint32_t) rom[pool + 2] << 16 | (uint32_t) rom[pool + 3] << 24;
        if (!is_ram(word)) continue;
        uint32_t x = 0;
        for (int k = -PD_ES_BEFORE; k <= PD_ES_AFTER; k++) {
            uint32_t c = HALF(at + 2 * k), top = c & 0xF800;
            if (top == 0x4800) c &= 0xFF00;
            else if (top == 0xF000 || top == 0xF800) c = top;
            x = x * MULT + c + (uint32_t) (k + 17);
        }
        int g = site_of(x);
        if (g < 0) continue;
        if (n == cap) {
            size_t nc = cap ? cap * 2 : 1024;
            uint64_t* v = realloc(votes, nc * sizeof *v);
            if (!v) break;
            votes = v;
            cap = nc;
        }
        votes[n++] = (uint64_t) g << 32 | word;
    }
#undef HALF
    if (!votes) return true;
    qsort(votes, n, sizeof *votes, cmp_u64);
    int total[PD_ES_COUNT] = {0}, top[PD_ES_COUNT] = {0};
    for (size_t i = 0; i < n;) {
        size_t j = i;
        while (j < n && votes[j] == votes[i]) j++;
        int g = (int) (votes[i] >> 32), count = (int) (j - i);
        total[g] += count;
        if (count > top[g]) top[g] = count, out[g] = (uint32_t) votes[i];
        i = j;
    }
    free(votes);
    for (int g = 0; g < PD_ES_COUNT; g++)
        if (top[g] < PD_ES_MIN_VOTES || top[g] < PD_ES_MIN_SHARE * total[g]) out[g] = 0;
    return true;
}

// The config's own address of each global (0 = it doesn't name it; it has no gObjectEvents of its own but FREE
// FLIGHT's copy, nor gSentPokesToOpponent).
static uint32_t own(const struct pd_config* c, int g) {
    switch (g) {
    case PD_ES_ACTION_CURSOR: return c->actionCursor;
    case PD_ES_BAG_POCKETS: return c->bagPockets;
    case PD_ES_BATTLE_MONS: return c->battleMons;
    case PD_ES_BATTLE_STRUCT_PTR: return c->battleStructPtr;
    case PD_ES_BATTLE_TYPE_FLAGS: return c->battleTypeFlags;
    case PD_ES_BATTLER_CONTROLLER_FUNCS: return c->battlerControllerFuncs;
    case PD_ES_BATTLER_PARTY_INDEXES: return c->battlerPartyIndexes;
    case PD_ES_BATTLER_POSITIONS: return c->battlerPositions;
    case PD_ES_BATTLERS_COUNT: return c->battlersCount;
    case PD_ES_ENEMY_PARTY: return c->enemyParty;
    case PD_ES_GMAIN: return c->gMain;
    case PD_ES_MAP_HEADER: return c->mapHeader;
    case PD_ES_MOVE_CURSOR: return c->moveCursor;
    case PD_ES_OBJECT_EVENTS: return c->flightObjectEvents;
    case PD_ES_PARTY_MENU: return c->partyMenu;
    case PD_ES_PLAYER_PARTY: return c->playerParty;
    case PD_ES_PLAYER_PARTY_COUNT: return c->playerPartyCount;
    case PD_ES_POKEMON_STORAGE_PTR: return c->pokemonStoragePtr;
    case PD_ES_SAVE_BLOCK1_PTR: return c->saveBlock1Ptr;
    case PD_ES_SAVE_BLOCK2_PTR: return c->saveBlock2Ptr;
    default: return 0;
    }
}

// The globals a moved config can't read a game without.
static const int CORE[] = {
    PD_ES_PLAYER_PARTY, PD_ES_PLAYER_PARTY_COUNT, PD_ES_SAVE_BLOCK1_PTR, PD_ES_SAVE_BLOCK2_PTR, PD_ES_GMAIN, PD_ES_MAP_HEADER,
    PD_ES_OBJECT_EVENTS, PD_ES_BAG_POCKETS, PD_ES_BATTLE_MONS, PD_ES_BATTLER_POSITIONS, PD_ES_BATTLERS_COUNT,
    PD_ES_BATTLE_TYPE_FLAGS,
};

bool pd_engine_sites_move(const struct pd_config* c, const uint32_t found[PD_ES_COUNT], struct pd_config* out) {
    if (!c || c->gb || c->staticSaveBlocks || c->bag3Off || c->itemFlagsOff) return false;
    bool moved = false;
    for (int g = 0; g < PD_ES_COUNT && !moved; g++) {
        uint32_t mine = own(c, g);
        moved = found[g] && mine && mine != found[g];
    }
    if (!moved) return false;
    for (size_t i = 0; i < sizeof CORE / sizeof *CORE; i++)
        if (!found[CORE[i]]) return false;
    struct pd_config m = *c;
    m.playerParty = found[PD_ES_PLAYER_PARTY];
    m.playerPartyCount = found[PD_ES_PLAYER_PARTY_COUNT];
    m.saveBlock1Ptr = found[PD_ES_SAVE_BLOCK1_PTR];
    m.saveBlock2Ptr = found[PD_ES_SAVE_BLOCK2_PTR];
    m.gMain = found[PD_ES_GMAIN];
    m.mapHeader = found[PD_ES_MAP_HEADER];
    m.bagPockets = found[PD_ES_BAG_POCKETS];
    m.battleMons = found[PD_ES_BATTLE_MONS];
    m.battlerPositions = found[PD_ES_BATTLER_POSITIONS];
    m.battlersCount = found[PD_ES_BATTLERS_COUNT];
    m.battleTypeFlags = found[PD_ES_BATTLE_TYPE_FLAGS];
    m.enemyParty = found[PD_ES_ENEMY_PARTY];
    m.battlerPartyIndexes = found[PD_ES_BATTLER_PARTY_INDEXES];
    m.battleStructPtr = found[PD_ES_BATTLE_STRUCT_PTR];
    m.battlerControllerFuncs = found[PD_ES_BATTLER_CONTROLLER_FUNCS];
    m.actionCursor = found[PD_ES_ACTION_CURSOR];
    m.moveCursor = found[PD_ES_MOVE_CURSOR];
    m.partyMenu = found[PD_ES_PARTY_MENU];
    m.pokemonStoragePtr = found[PD_ES_POKEMON_STORAGE_PTR];
    // The old build's code and the data only it pointed at.
    m.handleInputChooseAction = m.handleInputChooseMove = m.handleInputChooseTarget = 0;
    m.completeWhenChoseItem = m.waitForMonSelection = 0;
    m.monPalettes = 0;
    m.partyFns = NULL;
    m.cardStyle = PD_CARD_NONE;
    m.missionTable = 0;
    m.flyFlagGet = 0;
    m.flashFlagGet = 0;
    m.flightObjectEvents = 0;
    m.tmShowParty = 0;
    m.tradeEvoTarget = 0;
    m.fieldVarGet = 0;
    m.pcSetupScript = m.pcFn = 0;
    *out = m;
    return true;
}
