// SETS AS TEXT AND CHECK on the open save: pd_library_saves_text.h.
#include "pd_library_saves_text.h"

#include <stdio.h>
#include <stdlib.h>
#include <string.h>

#include "pd_library_saves_ds.h"
#include "pd_save.h"
#include "pd_set_names_gen.h"
#include "pd_snapshot.h"
#include "pd_tables.h"

static bool gba_mon(const struct pd_save* s, const struct pd_game* names, int at, struct pd_set_mon* out) {
    struct pd_box_mon m;
    struct pd_mon pm;
    if (!pd_save_record_at(s, at, &m) || pd_box_mon_empty(&m)) return false;
    memset(out, 0, sizeof *out);
    out->gen = 3;
    out->badEgg = pd_box_mon_bad_egg(&m);
    out->egg = !out->badEgg && pd_box_mon_egg(&m);
    const int sp = pd_box_mon_species(&m);
    if (out->egg || out->badEgg || sp < 1 || sp >= PD_SAVE_SPECIES || !pd_species_national[sp]) return true;
    out->species = pd_species_national[sp];
    pd_species_name(names, sp, out->speciesOwn, sizeof out->speciesOwn);
    if (pd_save_mon_at(s, at, &pm)) snprintf(out->nickname, sizeof out->nickname, "%s", pm.nickname);
    out->own = pd_save_is_own(s, at);
    const uint32_t p = out->personality = pd_box_mon_personality(&m);
    out->genderRatio = pd_save_gender_ratios[sp];
    out->gender = (int) pd_save_gender_of(sp, p);
    out->item = pd_box_mon_item(&m);
    const char* item = out->item ? pd_item_name(names, out->item) : NULL;
    snprintf(out->itemOwn, sizeof out->itemOwn, "%s", item ? item : "");
    out->mail = pd_save_is_mail(out->item);
    out->ability = pd_save_ability(sp, pd_box_mon_ability_num(&m));
    snprintf(out->abilityOwn, sizeof out->abilityOwn, "%s", pd_save_ability_name(out->ability));
    for (int i = 0; i < pd_save_ability_count(sp); i++) {
        out->abilities[i] = pd_save_ability(sp, i);
        snprintf(out->abilitiesOwn[i], sizeof out->abilitiesOwn[i], "%s", pd_save_ability_name(out->abilities[i]));
    }
    out->level = pd_save_level_at(s, at);
    out->levelMin = pd_save_level_as_read(s, at);
    out->exp = pd_box_mon_exp(&m);
    out->expMax = pd_save_exp_for(sp, 100);
    out->shiny = pd_save_is_shiny(p, pd_box_mon_ot_id(&m));
    out->friendship = pd_box_mon_friendship(&m);
    out->nature = (int) (p % 25);
    pd_box_mon_ivs(&m, out->ivs);
    pd_box_mon_evs(&m, out->evs);
    uint8_t learn[(PD_SAVE_LAST_MOVE + 8) / 8];
    pd_save_learnable(s, at, learn);
    out->eggMovesKnown = true;
    for (int i = 0; i < 4; i++) {
        const int mv = pd_box_mon_move(&m, i);
        if (!mv) continue;
        out->moves[i] = mv;
        out->pp[i] = m.data[20 + i];
        if (mv > PD_SAVE_LAST_MOVE) continue;
        const int pp = pd_save_move_pp[mv];
        out->ppMost[i] = pp + pp * (m.data[8] >> (i * 2) & 3) / 5;
        pd_move_name(names, mv, out->moveOwn[i], sizeof out->moveOwn[i]);
        out->learns[i] = learn[mv / 8] >> (mv % 8) & 1;
        for (int e = sp, guard = 0; e > 0 && e < PD_SET_EGG_SPECIES && guard < 4; e = pd_save_pre_evolution[e], guard++)
            for (int k = pd_set_egg_start[e]; k < pd_set_egg_start[e + 1]; k++) out->hatches[i] |= pd_set_egg_moves[k] == mv;
    }
    const unsigned origins = (unsigned) m.data[38] | (unsigned) m.data[39] << 8; // Misc +2: met level, game, ball
    out->metLevel = origins & 0x7F;
    out->origin = origins >> 7 & 0xF;
    out->fateful = pd_box_mon_fateful(&m);
    return true;
}

bool lib_set_mon(const struct pd_save* gba, const struct pd_game* names, int at, struct pd_set_mon* out) {
    return gba ? gba_mon(gba, names, at, out) : lib_dsed_set_mon(at, out);
}

// The setters, on either kind of save.
struct on { struct pd_save* gba; const struct pd_game* names; int at; };
#define ON const struct on* o = ctx
static bool on_mon(void* ctx, struct pd_set_mon* out) { ON; return lib_set_mon(o->gba, o->names, o->at, out); }
static const char* on_level(void* ctx, int v) { ON; return o->gba ? pd_save_set_level(o->gba, o->at, v) : lib_dsed_set_level(o->at, v); }
static const char* on_ivs(void* ctx, const int v[6]) { ON; return o->gba ? pd_save_set_ivs(o->gba, o->at, v) : lib_dsed_set_ivs(o->at, v); }
static const char* on_evs(void* ctx, const int v[6]) { ON; return o->gba ? pd_save_set_evs(o->gba, o->at, v) : lib_dsed_set_evs(o->at, v); }
static const char* on_friendship(void* ctx, int v) {
    ON;
    return o->gba ? pd_save_set_friendship(o->gba, o->at, v) : lib_dsed_set_friendship(o->at, v);
}
static const char* on_nickname(void* ctx, const char* v) {
    ON;
    return o->gba ? pd_save_set_nickname(o->gba, o->at, v) : lib_dsed_set_nickname(o->at, v);
}
static const char* on_item(void* ctx, int v) { ON; return o->gba ? pd_save_set_held_item(o->gba, o->at, v) : lib_dsed_set_item(o->at, v); }
static const char* on_moves(void* ctx, const int* v, int n) { ON; return o->gba ? pd_save_set_moves(o->gba, o->at, v, n) : lib_dsed_set_moves(o->at, v, n); }
static const char* on_reroll(void* ctx, int nature, int shiny, int gender, int ability) {
    ON;
    return o->gba ? pd_save_reroll(o->gba, o->at, nature, shiny, gender, ability) : lib_dsed_reroll(o->at, nature, shiny, gender, ability);
}
static const char* on_item_name(void* ctx, int item, char* buf, size_t len) {
    ON;
    const char* n = o->gba ? pd_item_name(o->names, item) : lib_dsed_item_own(item);
    if (!n || !n[0]) return NULL;
    snprintf(buf, len, "%s", n);
    return buf;
}
static const char* on_move_name(void* ctx, int move, char* buf, size_t len) {
    ON;
    if (o->gba) return pd_move_name(o->names, move, buf, len);
    snprintf(buf, len, "%s", lib_dsed_move_name(move));
    return buf[0] == '?' ? NULL : buf;
}
static int on_learnable(void* ctx, uint16_t* out, int max) {
    ON;
    if (!o->gba) return lib_dsed_learnable(o->at, out, max);
    uint8_t learn[(PD_SAVE_LAST_MOVE + 8) / 8];
    int n = 0;
    pd_save_learnable(o->gba, o->at, learn);
    for (int m = 1; m <= PD_SAVE_LAST_MOVE && n < max; m++) if (learn[m / 8] >> (m % 8) & 1) out[n++] = (uint16_t) m;
    return n;
}
static void* on_keep(void* ctx) {
    ON;
    if (!o->gba) return lib_dsed_keep();
    struct pd_save* k = malloc(sizeof *k);
    if (k) *k = *o->gba;
    return k;
}
static void on_restore(void* ctx, void* kept, bool put) {
    ON;
    if (!o->gba) {
        lib_dsed_restore(kept, put);
        return;
    }
    if (kept && put) *o->gba = *(struct pd_save*) kept;
    free(kept);
}

const char* lib_set_paste(struct pd_save* gba, const struct pd_game* names, int at, const char* text, bool apply, struct pd_set_lines* out,
                          int* changes) {
    struct on on = { gba, names, at };
    const struct pd_set_ops ops = {
        &on, on_mon, on_level, on_ivs, on_evs, on_friendship, on_nickname, on_item, on_moves, on_reroll,
        on_item_name, on_move_name, on_learnable, on_keep, on_restore,
    };
    return pd_set_paste(&ops, text, apply, out, changes);
}
