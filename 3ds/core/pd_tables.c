#include "pd_tables.h"
#include "pd_randomized.h"

#include "pd_game.h"
#include "pd_modern_emerald.h"
#include "pd_save.h"

#include <stdio.h>
#include <string.h>

// Upper-cases ASCII letters, leaving é (UTF-8 C3 A9) and the rest alone.
static const char* game_case(const char* src, char* buf, size_t len) {
    size_t i = 0;
    for (; src[i] && i + 1 < len; i++) {
        char c = src[i];
        buf[i] = (c >= 'a' && c <= 'z') ? (char) (c - 'a' + 'A') : c;
    }
    buf[i] = 0;
    return buf;
}

// Emerald Legacy numbers DEOXYS's other forms 412-414 (its egg 415): named and typed as DEOXYS (the game's own
// names, EmeraldTextLegacyGen.kt). No retail game has a species there (an egg is PD_SPECIES_EGG by its flag).
static int form_base(int species) {
    return species >= 412 && species <= 414 ? 410 : species;
}

static const struct pd_text* hack_text(const struct pd_game* g) {
    return g && g->cfg ? g->cfg->text : NULL;
}

const char* (*pd_species_name_hook)(int species);
const struct pd_own_types* pd_own_types;

const char* pd_species_name(const struct pd_game* g, int species, char* buf, size_t len) {
    if (species == 0) return "-";
    if (pd_species_name_hook && !(g && g->cfg)) {
        const char* own = pd_species_name_hook(species);
        if (own && *own) {
            snprintf(buf, len, "%s", own);
            return buf;
        }
    }
    if (species == PD_SPECIES_EGG) return "EGG";
    const struct pd_text* t = hack_text(g);
    if (t && t->species) {
        if (species > 0 && species < t->speciesCount && t->species[species]) {
            snprintf(buf, len, "%s", t->species[species]);
            return buf;
        }
    } else {
        species = form_base(species);
        if (species > 0 && species < pd_species_names_count && pd_species_names[species]) {
            return game_case(pd_species_names[species], buf, len);
        }
    }
    snprintf(buf, len, "#%d", species);
    return buf;
}

// The move a hack's table (when it has one) or retail's names; NULL = none.
static const struct pd_move_info* move_info(const struct pd_game* g, int move) {
    const struct pd_text* t = hack_text(g);
    int count = t && t->moves ? t->movesCount : pd_moves_count;
    const struct pd_move_info* table = t && t->moves ? t->moves : pd_moves;
    return move > 0 && move < count && table[move].name ? &table[move] : NULL;
}

const char* pd_move_name(const struct pd_game* g, int move, char* buf, size_t len) {
    if (move <= 0) return "-";
    const char* own = !(g && g->cfg) && pd_own_types && pd_own_types->moveName ? pd_own_types->moveName(move) : NULL;
    if (own && *own) {
        snprintf(buf, len, "%s", own);
        return buf;
    }
    const struct pd_move_info* m = move_info(g, move);
    if (m) {
        if (hack_text(g) && hack_text(g)->moves) {
            snprintf(buf, len, "%s", m->name);
            return buf;
        }
        return game_case(m->name, buf, len);
    }
    snprintf(buf, len, "MOVE#%d", move);
    return buf;
}

const char* pd_type_name(const struct pd_game* g, int type) {
    const struct pd_text* t = hack_text(g);
    if (t && t->typeNames) {
        return type >= 0 && type < t->typeNamesCount && t->typeNames[type] ? t->typeNames[type] : "";
    }
    if (!t && pd_own_types && pd_own_types->names) return type >= 0 && type < pd_own_types->count ? pd_own_types->names[type] : "";
    if (type >= 0 && type < pd_type_names_count && pd_type_names[type]) return pd_type_names[type];
    return "";
}

int pd_type_count(const struct pd_game* g) {
    const struct pd_text* t = hack_text(g);
    if (!t && pd_own_types && pd_own_types->names) return pd_own_types->count;
    return t && t->typeNames ? t->typeNamesCount : pd_type_names_count;
}

int pd_gender_ratio(const struct pd_game* g, int species) {
    const struct pd_text* t = hack_text(g);
    if (t && t->genderRatios) return species >= 0 && species < t->genderRatiosCount ? t->genderRatios[species] : -1;
    return species >= 0 && species < pd_gender_ratios_count ? pd_gender_ratios[species] : -1;
}

int pd_move_type(const struct pd_game* g, int move) {
    int type, power;
    if (!(g && g->cfg) && pd_own_types && pd_own_types->moveKind)
        return pd_own_types->moveKind(move, &type, &power) ? type : PD_TYPE_NONE;
    if (pd_randomized_move(g, move, &type, &power)) return type;
    const struct pd_move_info* m = move_info(g, move);
    return m ? m->type : PD_TYPE_NONE;
}

int pd_move_power(const struct pd_game* g, int move) {
    int type, power;
    if (!(g && g->cfg) && pd_own_types && pd_own_types->moveKind)
        return pd_own_types->moveKind(move, &type, &power) ? power : 0;
    if (pd_randomized_move(g, move, &type, &power)) return power;
    const struct pd_move_info* m = move_info(g, move);
    return m ? m->power : 0;
}

// The app's movesAreVanilla: only the original games' moves have MoveStats. A hack's own move names
// mean its gBattleMoves may have changed too, so none of the table's numbers are offered there.
static bool vanilla_moves(const struct pd_game* g) {
    return !(g && g->cfg && g->cfg->text && g->cfg->text->moves);
}

// MoveStatsGen is Gen 3's table; a Game Boy game's own move data differs, so only its PP and type are shown.
static bool move_in_table(const struct pd_game* g, int move) {
    return vanilla_moves(g) && !(g && g->cfg && g->cfg->gb) && move > 0 && move <= PD_SAVE_LAST_MOVE;
}

// A game outside these tables answers for its own moves (pd_own_types).
enum { OWN_ACCURACY, OWN_PP, OWN_PRIORITY, OWN_CATEGORY };
static bool own_move(int move, int what, int* out) {
    int v[4] = {0};
    if (!pd_own_types || !pd_own_types->move || !pd_own_types->move(move, &v[0], &v[1], &v[2], &v[3])) return false;
    *out = v[what];
    return true;
}

int pd_move_accuracy(const struct pd_game* g, int move) {
    int own;
    if (own_move(move, OWN_ACCURACY, &own)) return own;
    return move_in_table(g, move) ? pd_save_move_accuracy[move] : 0;
}

int pd_move_max_pp(const struct pd_game* g, int move) {
    int own;
    if (own_move(move, OWN_PP, &own)) return own;
    return move_in_table(g, move) ? pd_save_move_pp[move] : 0;
}

int pd_move_priority(const struct pd_game* g, int move) {
    int own;
    if (own_move(move, OWN_PRIORITY, &own)) return own;
    return move_in_table(g, move) ? pd_save_move_priority[move] : 0;
}

const char* pd_move_effect_name(const struct pd_game* g, int move) {
    return move_in_table(g, move) ? pd_save_move_effect_names[pd_save_move_effect[move]] : NULL;
}

int pd_move_category(const struct pd_game* g, int move) {
    int own;
    if (own_move(move, OWN_CATEGORY, &own)) return own;
    if (!vanilla_moves(g) || (g && g->cfg && g->cfg->text && g->cfg->text->typeNames)) return PD_MOVE_CATEGORY_UNKNOWN;
    if (pd_move_power(g, move) == 0) return PD_MOVE_STATUS;
    switch (pd_move_type(g, move)) {
    case 0: case 1: case 2: case 3: case 4: case 5: case 6: case 7: case 8: // Normal .. Steel
        return PD_MOVE_PHYSICAL;
    default:
        return PD_MOVE_SPECIAL;
    }
}

static int single_pct(const struct pd_game* g, int atk, int def) {
    int pct;
    if (pd_randomized_pct(g, atk, def, &pct) || pd_modern_emerald_pct(g, atk, def, &pct)) return pct;
    const struct pd_text* t = hack_text(g);
    if (!t && pd_own_types && pd_own_types->pct) return pd_own_types->pct(atk, def);
    const struct pd_type_pair* chart = t && t->typeChart ? t->typeChart : pd_type_chart;
    int n = t && t->typeChart ? t->typeChartCount : pd_type_chart_count;
    for (int i = 0; i < n; i++) {
        if (chart[i].atk == atk && chart[i].def == def) return chart[i].pct;
    }
    return 100;
}

int pd_type_multiplier_pct(const struct pd_game* g, int atk, int def1, int def2) {
    int pct = single_pct(g, atk, def1);
    if (def2 != PD_TYPE_NONE && def2 != def1) pct = pct * single_pct(g, atk, def2) / 100;
    return pct;
}

void pd_species_type_pair(const struct pd_game* g, int species, int* t1, int* t2) {
    *t1 = *t2 = PD_TYPE_NONE;
    if (!(g && g->cfg) && pd_own_types && pd_own_types->speciesTypes) {
        pd_own_types->speciesTypes(species, t1, t2);
        return;
    }
    if (pd_randomized_types(g, species, t1, t2) || pd_modern_emerald_types(g, species, t1, t2)) return;
    const struct pd_text* t = hack_text(g);
    if (t && t->speciesTypes) {
        if (species > 0 && species < t->speciesTypesCount) {
            *t1 = t->speciesTypes[species][0];
            *t2 = t->speciesTypes[species][1];
        }
        return;
    }
    species = form_base(species);
    if (species <= 0 || species >= pd_species_type_table_count) return;
    *t1 = pd_species_type_table[species][0];
    *t2 = pd_species_type_table[species][1];
}
