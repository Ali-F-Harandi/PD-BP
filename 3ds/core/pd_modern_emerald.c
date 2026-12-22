#include "pd_modern_emerald.h"

#include <string.h>

#include "pd_tables.h"

// SaveBlock1's tx_ bitfields (offsetof compiled against the release's headers) and SaveBlock2's trainer ID.
enum { RANDOM_OFF = 0x3D9D, SHINY_OFF = 0x3DA4, TYPES_OFF = 0x3DA5, CHART_OFF = 0x3DA7, TRAINER_ID_OFF = 0x0A };

static struct pd_modern_settings now = { .shinyBelow = 8 };

static bool is_it(const struct pd_game* g) { return g && g->cfg && g->cfg->modernTypeList; }

void pd_modern_emerald_use(const struct pd_modern_settings* s) {
    now = s ? *s : (struct pd_modern_settings) { .shinyBelow = 8 };
}

static bool in_ewram(uint32_t a) { return a >= 0x02000000 && a < 0x02040000; }

int pd_modern_emerald_read(const struct pd_game* g, uint32_t sb1, uint32_t sb2, pd_read_fn read, void* ctx) {
    if (!is_it(g)) return 0;
    struct pd_modern_settings s = { .shinyBelow = 8 };
    uint8_t random, shiny, types, chart, id[4];
    if (in_ewram(sb1) && in_ewram(sb2) && read(ctx, sb1 + RANDOM_OFF, &random, 1) && read(ctx, sb1 + SHINY_OFF, &shiny, 1) &&
        read(ctx, sb1 + TYPES_OFF, &types, 1) && read(ctx, sb1 + CHART_OFF, &chart, 1) && read(ctx, sb2 + TRAINER_ID_OFF, id, 4)) {
        s.modernTypes = types & 0x20;
        s.fairyTypes = types & 0x40;
        s.newStats = types & 0x80;
        s.modernChart = chart & 0x10;
        s.chaos = random & 0x01;
        s.randomTypes = random & 0x20;
        s.randomChart = (random & 0x40) && read(ctx, g->cfg->modernTypeList, s.permutation, PD_MODERN_TYPES);
        s.trainerId = (uint32_t) id[0] | (uint32_t) id[1] << 8 | (uint32_t) id[2] << 16 | (uint32_t) id[3] << 24;
        int chance = shiny >> 4; // 0 = 1 in 8192, then 4096, 2048, 1024, 512
        if (chance >= 1 && chance <= 4) s.shinyBelow = 8 << chance;
    }
    now = s;
    return s.shinyBelow;
}

static const struct pd_species_types_row* find(const struct pd_species_types_row* t, int n, int species) {
    int lo = 0, hi = n - 1;
    while (lo <= hi) {
        int mid = (lo + hi) / 2;
        if (t[mid].species == species) return &t[mid];
        if (t[mid].species < species) lo = mid + 1;
        else hi = mid - 1;
    }
    return NULL;
}

// random.c's RandomSeededModulo without CHAOS: ISO_RANDOMIZE1 over the trainer ID, tried again while past the last whole run.
static int seeded_modulo(uint32_t value, uint32_t modulo, uint32_t trainerId) {
    uint32_t most = 0xFFFFFFFFu - 0xFFFFFFFFu % modulo, result = 0;
    int i = 0;
    do {
        result = 1103515245u * (trainerId + value + result) + 24691u;
    } while (result >= most && ++i != 5);
    return (int) (result % modulo);
}

static int random_type(int type, int which, int species) {
    // sOneTypeChallengeValidTypes: every type but "???", in the game's order.
    static const uint8_t VALID[18] = { 0, 1, 2, 3, 4, 5, 6, 7, 8, 10, 11, 12, 13, 14, 15, 16, 17, 18 };
    return VALID[seeded_modulo((uint32_t) (type + which + species), 18, now.trainerId)];
}

// pokemon.c's GetTypeBySpecies.
bool pd_modern_emerald_types(const struct pd_game* g, int species, int* t1, int* t2) {
    if (!is_it(g)) return false;
    const struct pd_species_types_row* r = NULL;
    if (!now.modernTypes) r = find(pd_table_modern_classic_types, pd_table_modern_classic_types_count, species);
    if (!r && !now.fairyTypes) r = find(pd_table_modern_no_fairy_types, pd_table_modern_no_fairy_types_count, species);
    if (!r && now.modernTypes) r = find(pd_table_modern_new_types, pd_table_modern_new_types_count, species);
    if (!r) r = find(pd_table_modern_types, pd_table_modern_types_count, species);
    if (!r) return false;
    *t1 = r->type1;
    *t2 = r->type2;
    if (now.randomTypes && !now.chaos) {
        *t1 = random_type(*t1, 1, species);
        *t2 = random_type(*t2, 2, species);
    }
    return true;
}

bool pd_modern_emerald_pct(const struct pd_game* g, int atk, int def, int* pct) {
    if (!is_it(g)) return false;
    const struct pd_type_pair* t = now.modernChart ? pd_table_modern_chart : pd_table_modern_gen6_chart;
    int n = now.modernChart ? pd_table_modern_chart_count : pd_table_modern_gen6_chart_count;
    bool swap = now.randomChart && !now.chaos;
    *pct = 100;
    for (int i = 0; i < n; i++) {
        int a = t[i].atk, d = t[i].def;
        if (swap && a < PD_MODERN_TYPES) a = now.permutation[a];
        if (swap && d < PD_MODERN_TYPES) d = now.permutation[d];
        if (a == atk && d == def) *pct = t[i].pct; // the last one wins, as in the app's map
    }
    return true;
}

bool pd_modern_emerald_new_stats(const struct pd_game* g) { return is_it(g) && now.newStats; }
