// The save tools on a 3DS game's save: pd_library_saves_ctr.h.
#include "pd_library_saves_ctr.h"

#include <stdio.h>
#include <stdlib.h>
#include <string.h>

#include "pd_ctr_save.h"
#include "pd_icon.h"
#include "pd_journey.h"
#include "pd_library_internal.h"
#include "pd_save.h"
#include "pd_set_text.h"
#include "pd_stats.h"
#include "pd_tr.h"
#include "pd_ui.h"

// One open save a side, with its cart's tables: read with it (the cart's files are a few hundredths of a second's work).
struct ctr_side {
    struct pd_ctr_cart cart;
    struct pd_ctr_save save;
    char label[64];
};
static struct ctr_side* sides[2];
#define cs (sides[lib_dsed_using()])
#define cart_ (&cs->cart)
#define save_ (&cs->save)

bool lib_ctred_open(void) { return cs != NULL; }
bool lib_ctred_both(void) { return sides[0] && sides[1]; }
bool lib_ctred_game(const struct pd_library_game* g) { return g->console == PD_CONSOLE_3DS; }
bool lib_ctred_editable(const struct pd_library* l, const struct pd_library_game* g) {
    return lib_ctred_game(g) && l->host && l->host->ctr_cart && g->code[0];
}
bool lib_ctred_alola(const struct pd_library_game* g) { return g->code[0] == 'B' || g->code[0] == 'A'; }

void lib_ctred_close(void) {
    if (!cs) return;
    pd_ctr_close(save_);
    pd_ctr_cart_free(cart_);
    free(cs);
    cs = NULL;
}

const char* lib_ctred_load(struct pd_library* l, int game) {
    lib_ctred_close();
    const struct pd_library_host* h = l->host;
    const struct pd_library_game* g = &l->games[game];
    if (!h || !h->read_save || !h->ctr_cart) return "This game has no save yet.";
    struct ctr_side* s = calloc(1, sizeof *s);
    uint8_t* bytes = malloc(PD_CTR_MOST + 1);
    const char* why = !s || !bytes ? "Out of memory." : NULL;
    long n = why ? 0 : h->read_save(h->ctx, g->file, bytes, PD_CTR_MOST + 1);
    if (!why && n <= 0) why = "This game has no save yet.";
    if (!why && !h->ctr_cart(h->ctx, g->file, 0, &s->cart)) why = "It isn't a save this editor reads.";
    if (!why) why = pd_ctr_parse(&s->save, &s->cart, bytes, (size_t) n);
    // The names in the language the save plays in.
    enum { ENGLISH = 2 };
    const int language = why ? ENGLISH : pd_ctr_language(&s->save);
    if (language != ENGLISH) {
        struct pd_ctr_cart own;
        if (h->ctr_cart(h->ctx, g->file, language, &own)) {
            pd_ctr_cart_free(&s->cart);
            s->cart = own;
        }
    }
    free(bytes);
    if (why) {
        if (s) pd_ctr_cart_free(&s->cart);
        free(s);
        return why;
    }
    const char* t = !strncmp(g->title, "Pokémon ", strlen("Pokémon ")) ? g->title + strlen("Pokémon ") : g->title;
    snprintf(s->label, sizeof s->label, "%s", t);
    cs = s;
    return NULL;
}

const char* lib_ctred_look_only(void) { return pd_ctr_writable(save_) ? NULL : "This game's save can only be looked at"; }

// --- what the views show ---

const struct lib_ds_traits* lib_ctred_traits(void) {
    static const struct lib_ds_traits T = { .boxSlots = PD_CTR_BOX_SLOTS, .ivMax = 31, .evMax = PD_CTR_EV_MAX, .evTotal = 510, .nature = true,
                                            .ability = true, .gender = true, .shiny = true, .friendship = true, .item = true, .boxNames = true,
                                            .moneyMost = PD_CTR_MONEY, .boxNameMost = 14, .nicknameMost = 12 };
    return &T;
}

int lib_ctred_boxes(void) { return pd_ctr_boxes(save_); }
int lib_ctred_current_box(void) { return pd_ctr_current_box(save_); }
int lib_ctred_party_count(void) { return pd_ctr_party_count(save_); }
int lib_ctred_box_count(int box) { return pd_ctr_box_count(save_, box); }
void lib_ctred_box_name(int box, char* out, size_t len) {
    pd_ctr_box_name(save_, box, out, len);
    if (!out[0]) snprintf(out, len, pd_tr("BOX %d"), box + 1);
}

const char* lib_ctred_species_text(int species) {
    const char* n = pd_ctr_species_name(cart_, species);
    return n ? n : "?";
}

static bool egg_like(const struct pd_ctr_mon* m) { return pd_ctm_egg(m) || pd_ctm_bad(m); }

static const char* shown_name(const struct pd_ctr_mon* m, char* out, size_t len) {
    if (egg_like(m)) snprintf(out, len, "%s", pd_tr("EGG"));
    else pd_ctm_nickname(m, out, len);
    if (!out[0]) snprintf(out, len, "%s", lib_ctred_species_text(pd_ctm_species(m)));
    return out;
}

bool lib_ctred_mon(int at, struct lib_ds_view* out) {
    struct pd_ctr_mon m;
    if (at == PD_AT_NONE || !pd_ctr_mon(save_, at, &m)) return false;
    memset(out, 0, sizeof *out);
    out->egg = egg_like(&m);
    out->species = pd_ctm_species(&m);
    out->level = pd_ctm_level(cart_, &m);
    shown_name(&m, out->name, sizeof out->name);
    return true;
}

static const uint32_t* icon_at(int record, bool egg) {
    const int i = egg ? cart_->iconCount - 1 : record;
    return i >= 0 && i < cart_->iconCount && cart_->hasIcon[i] ? cart_->icons[i] : NULL;
}
static const uint32_t* icon_of(const struct pd_ctr_mon* m) {
    return icon_at(pd_ctr_record_of(cart_, pd_ctm_species(m), pd_ctm_form(m)), egg_like(m));
}

static void blit(struct pd_canvas* c, const uint32_t* px, int x, int y, int scale, bool faded) {
    if (!px) {
        pd_draw_party_ball(c, x + (32 * scale - 20) / 2, y + (32 * scale - 20) / 2);
        return;
    }
    for (int r = 0; r < 32; r++)
        for (int col = 0; col < 32; col++) {
            const uint32_t v = px[r * 32 + col];
            if (v >> 24 < 0x80) continue;
            const uint32_t rgb = v & 0xFFFFFF;
            pd_fill(c, x + col * scale, y + r * scale, scale, scale, faded ? pd_mix(rgb, PD_LIST_FILL, 150) : rgb);
        }
}

const uint32_t* lib_ctred_icon(int at) {
    struct pd_ctr_mon m;
    return at != PD_AT_NONE && pd_ctr_mon(save_, at, &m) ? icon_of(&m) : NULL;
}
void lib_ctred_draw_mon(struct pd_canvas* c, int at, int x, int y, bool faded) {
    struct pd_ctr_mon m;
    if (at != PD_AT_NONE && pd_ctr_mon(save_, at, &m)) blit(c, icon_of(&m), x, y, 1, faded);
}
void lib_ctred_draw_species(struct pd_canvas* c, int species, bool egg, int x, int y, int scale) {
    blit(c, icon_at(pd_ctr_record_of(cart_, species, 0), egg), x, y, scale, false);
}

// --- edits ---

const char* lib_ctred_move(int from, int to) { return from == to ? NULL : pd_ctr_move(save_, from, to); }
const char* lib_ctred_release(int at) { return pd_ctr_release(save_, at); }
// (a save that can only be looked at opens the page all the same)
const char* lib_ctred_page_editable(int at) {
    struct pd_ctr_mon m;
    if (at == PD_AT_NONE || !pd_ctr_mon(save_, at, &m)) return "There's no Pokémon there";
    if (egg_like(&m)) return "Eggs and Bad Eggs aren't edited";
    return NULL;
}

bool lib_ctred_page(int at, struct lib_ds_page* out) {
    struct pd_ctr_mon m;
    if (lib_ctred_page_editable(at) || !pd_ctr_mon(save_, at, &m)) return false;
    memset(out, 0, sizeof *out);
    const int sp = pd_ctm_species(&m);
    int two[2] = { 0, 0 };
    out->level = pd_ctm_level(cart_, &m);
    out->levelMin = pd_ctr_level_as_read(save_, at);
    out->friendship = pd_ctm_friendship(&m);
    out->nature = pd_ctm_nature(&m);
    out->heldItem = pd_ctm_item(&m);
    out->gender = pd_ctm_gender(&m);
    out->own = pd_ctr_is_own(save_, &m);
    out->shiny = pd_ctm_shiny(&m);
    out->bothGenders = pd_ctr_both_genders(cart_, sp);
    out->ability = pd_ctm_ability(&m);
    // A hidden one has no other, as in the app.
    if (!pd_ctm_hidden(&m) && pd_ctr_abilities(cart_, sp, pd_ctm_form(&m), two) == 2) out->otherAbility = out->ability == two[0] ? two[1] : two[0];
    for (int i = 0; i < 4; i++) out->moves[i] = pd_ctm_move(&m, i);
    pd_ctm_ivs(&m, out->ivs);
    pd_ctm_evs(&m, out->evs);
    pd_ctm_nickname(&m, out->nickname, sizeof out->nickname);
    return true;
}

const char* lib_ctred_set_level(int at, int level) { return pd_ctr_set_level(save_, at, level); }
const char* lib_ctred_set_friendship(int at, int value) { return pd_ctr_set_friendship(save_, at, value); }
const char* lib_ctred_set_ivs(int at, const int ivs[6]) { return pd_ctr_set_ivs(save_, at, ivs); }
const char* lib_ctred_set_evs(int at, const int evs[6]) { return pd_ctr_set_evs(save_, at, evs); }
const char* lib_ctred_set_nature(int at, int nature) { return pd_ctr_reroll(save_, at, nature, -1, -1, -1); }
int lib_ctred_holdable(uint16_t* items, int max) { return pd_ctr_holdable(save_, items, max); }
const char* lib_ctred_set_item(int at, int item) { return pd_ctr_set_item(save_, at, item); }
bool lib_ctred_is_mail(int item) { (void) item; return false; } // none in these games
const char* lib_ctred_set_nickname(int at, const char* utf8) { return pd_ctr_set_nickname(save_, at, utf8); }
const char* lib_ctred_reroll(int at, int nature, int shiny, int gender, int ability) {
    return pd_ctr_reroll(save_, at, nature, shiny, gender, ability);
}
const char* lib_ctred_flip(int at, bool gender, bool shiny, bool ability) {
    struct lib_ds_page p;
    struct pd_ctr_mon m;
    int two[2] = { 0, 0 }, slot = -1;
    if (!lib_ctred_page(at, &p) || !pd_ctr_mon(save_, at, &m)) return "There's no Pokémon there";
    if (ability) {
        if (!p.otherAbility) return "No Pokémon like that can exist";
        pd_ctr_abilities(cart_, pd_ctm_species(&m), pd_ctm_form(&m), two);
        slot = p.otherAbility == two[0] ? 0 : 1;
    }
    return pd_ctr_reroll(save_, at, -1, shiny ? !p.shiny : -1, gender ? p.gender != 1 : -1, slot);
}
const char* lib_ctred_ability_name(int ability) {
    const char* n = pd_ctr_ability_name(cart_, ability);
    return n && *n ? n : "?";
}
const char* lib_ctred_item_own(int item) { return item > 0 ? pd_ctr_item_name(cart_, item) : NULL; }
void* lib_ctred_keep(void) { return pd_ctr_keep(save_); }
void lib_ctred_restore(void* kept, bool put) { pd_ctr_restore(save_, kept, put); }

bool lib_ctred_set_mon(int at, struct pd_set_mon* out) {
    struct pd_ctr_mon m;
    const struct pd_ctr_cart* c = cart_;
    if (at == PD_AT_NONE || !pd_ctr_mon(save_, at, &m)) return false;
    memset(out, 0, sizeof *out);
    out->gen = save_->l->generation;
    out->badEgg = pd_ctm_bad(&m);
    out->egg = !out->badEgg && pd_ctm_egg(&m);
    const int sp = pd_ctm_species(&m), form = pd_ctm_form(&m);
    if (out->egg || out->badEgg || !pd_ctr_species_name(c, sp)) return true;
    out->species = sp;
    out->form = form;
    snprintf(out->speciesOwn, sizeof out->speciesOwn, "%s", lib_ctred_species_text(sp));
    pd_ctm_nickname(&m, out->nickname, sizeof out->nickname);
    out->own = pd_ctr_is_own(save_, &m);
    out->genderRatio = pd_ctr_gender_ratio(c, sp);
    out->gender = pd_ctm_gender(&m);
    out->item = pd_ctm_item(&m);
    const char* item = lib_ctred_item_own(out->item);
    snprintf(out->itemOwn, sizeof out->itemOwn, "%s", item ? item : "");
    out->ability = pd_ctm_ability(&m);
    snprintf(out->abilityOwn, sizeof out->abilityOwn, "%s", pd_ctr_ability_name(c, out->ability));
    const int slots = pd_ctr_abilities(c, sp, form, out->abilities);
    for (int i = 0; i < 2; i++) {
        if (i >= slots) out->abilities[i] = 0;
        else snprintf(out->abilitiesOwn[i], sizeof out->abilitiesOwn[i], "%s", pd_ctr_ability_name(c, out->abilities[i]));
    }
    if (pd_ctm_hidden(&m)) out->hiddenAbility = pd_ctr_hidden_ability(c, sp, form);
    out->level = pd_ctm_level(c, &m);
    out->levelMin = pd_ctr_level_as_read(save_, at);
    out->exp = pd_ctm_exp(&m);
    out->expMax = pd_ctr_exp_for(c, sp, 100);
    out->shiny = pd_ctm_shiny(&m);
    out->friendship = pd_ctm_friendship(&m);
    out->nature = pd_ctm_nature(&m);
    pd_ctm_ivs(&m, out->ivs);
    pd_ctm_evs(&m, out->evs);
    uint8_t learn[PD_CTR_MOVES / 8];
    pd_ctr_learnable(save_, at, learn);
    for (int i = 0; i < 4; i++) {
        const int mv = pd_ctm_move(&m, i);
        if (!mv) continue;
        const char* name = pd_ctr_move_name(c, mv);
        out->moves[i] = mv;
        out->pp[i] = pd_ctm_pp(c, &m, i, &out->ppMost[i]);
        snprintf(out->moveOwn[i], sizeof out->moveOwn[i], "%s", name ? name : "");
        out->learns[i] = mv < PD_CTR_MOVES && learn[mv / 8] >> (mv % 8) & 1;
    }
    out->metLevel = pd_ctm_met_level(&m);
    out->origin = pd_ctm_version(&m);
    out->personality = pd_ctm_personality(&m);
    out->fateful = pd_ctm_fateful(&m);
    return true;
}

int lib_ctred_learnable(int at, uint16_t* out, int max) {
    uint8_t learn[PD_CTR_MOVES / 8];
    int n = 0;
    pd_ctr_learnable(save_, at, learn);
    for (int mv = 1; mv < PD_CTR_MOVES && n < max; mv++)
        if (learn[mv / 8] >> (mv % 8) & 1) out[n++] = (uint16_t) mv;
    return n;
}
const char* lib_ctred_move_name(int move) {
    const char* n = pd_ctr_move_name(cart_, move);
    return n ? n : "?";
}
const char* lib_ctred_set_moves(int at, const int* moves, int count) { return pd_ctr_set_moves(save_, at, moves, count); }

// --- the bag, its pockets in the games' order ---

int lib_ctred_pockets(void) { return PD_CTR_POCKETS; }
static bool pocket_ok(int p) { return p >= 0 && p < PD_CTR_POCKETS; }
const char* lib_ctred_pocket_name(int p) {
    static const char* const NAMES[PD_CTR_POCKETS] = { [PD_CTR_ITEMS] = "ITEMS", [PD_CTR_MEDICINE] = "MEDICINE", [PD_CTR_TMHM] = "TMs & HMs",
                                                       [PD_CTR_BERRIES] = "BERRIES", [PD_CTR_KEY] = "KEY ITEMS" };
    return pocket_ok(p) ? NAMES[p] : "";
}
int lib_ctred_stacks(int p, int* items, int* counts, int max) {
    return pocket_ok(p) ? pd_ctr_stacks(save_, (enum pd_ctr_pocket) p, items, counts, max) : 0;
}
int lib_ctred_stack_most(int p, int item) { return pocket_ok(p) ? pd_ctr_stack_most((enum pd_ctr_pocket) p, item) : 0; }
const char* lib_ctred_stays(int p, int item) {
    if (lib_ctred_stack_most(p, item)) return NULL;
    return p == PD_CTR_TMHM ? "HMs are handed out once and stay." : "Key items come from the story and stay.";
}
const char* lib_ctred_set_count(int p, int index, int count) { return pd_ctr_set_count(save_, (enum pd_ctr_pocket) p, index, count); }
int lib_ctred_addable(int p, uint16_t* items, int max) { return pocket_ok(p) ? pd_ctr_addable(save_, (enum pd_ctr_pocket) p, items, max) : 0; }
const char* lib_ctred_add(int p, int item, int count) { return pd_ctr_add(save_, (enum pd_ctr_pocket) p, item, count); }
bool lib_ctred_pocket_full(int p) {
    static int items[PD_CTR_STACKS], counts[PD_CTR_STACKS];
    return pocket_ok(p) && lib_ctred_stacks(p, items, counts, PD_CTR_STACKS) >= pd_ctr_slots(save_, (enum pd_ctr_pocket) p);
}
const char* lib_ctred_item_name(int item, char* buf, size_t len) {
    const char* n = pd_ctr_item_name(cart_, item);
    if (n) snprintf(buf, len, "%s", n);
    else snprintf(buf, len, pd_tr("ITEM %d"), item);
    return buf;
}

long lib_ctred_money(void) { return pd_ctr_money(save_); }
const char* lib_ctred_set_money(long money) { return pd_ctr_set_money(save_, money); }
const char* lib_ctred_rename_box(int box, const char* utf8) { return pd_ctr_rename_box(save_, box, utf8); }
void lib_ctred_sort_box(int box, int by) { pd_ctr_sort_box(save_, box, by); }
void lib_ctred_dex(int* seen, int* caught, int* total) { pd_ctr_dex(save_, seen, caught, total); }
void lib_ctred_mark_all(bool caught) { pd_ctr_mark_all(save_, caught); }
int lib_ctred_register_owned(void) {
    int marked = 0;
    pd_ctr_register_owned(save_, &marked);
    return marked;
}
bool lib_ctred_changed(void) { return pd_ctr_changed(save_); }
bool lib_ctred_journey(struct pd_journey* out) { return pd_journey_ctr(out, save_); }
void lib_ctred_revert(void) { pd_ctr_revert(save_); }
const char* lib_ctred_build(uint8_t** out, size_t* len) { return pd_ctr_build(save_, out, len); }
void lib_ctred_written(const uint8_t* bytes, size_t len) {
    struct pd_ctr_save now;
    if (pd_ctr_parse(&now, cart_, bytes, len)) return;
    pd_ctr_close(save_);
    *save_ = now;
}

// --- the top screen ---

static void money_text(long v, char* buf, size_t len) {
    char n[24];
    pd_ui_format_money(v, n, sizeof n);
    snprintf(buf, len, "$%s", n);
}

static void mon_window(struct pd_canvas* c, const struct pd_ctr_mon* m, int x, int y, int w, int h, const char* heading) {
    int f = pd_title_box(c, x, y, w, h, PD_TITLE_FILL);
    if (heading) pd_text_fit(c, x + f + 6, y + f + 2, w - 2 * f - 12, pd_tr(heading), PD_MUTED, PD_MUTED_SHADOW);
    int top = y + f + (heading ? 20 : 4);
    if (!m) {
        pd_text_fit(c, x + f + 6, top + 4, w - 2 * f - 12, pd_tr("An empty place."), PD_LABEL, PD_LABEL_SHADOW);
        return;
    }
    int well = 70;
    pd_round_rect(c, x + f + 4, top, well, well, 4, PD_LIST_FILL);
    blit(c, icon_of(m), x + f + 4 + 3, top + 3, 2, false);
    int tx = x + f + well + 10, tw = x + w - f - 6 - tx;
    char text[96], name[48];
    pd_text_fit(c, tx, top, tw, shown_name(m, name, sizeof name), PD_LABEL, PD_LABEL_SHADOW);
    if (egg_like(m)) {
        pd_text_fit(c, tx, top + 18, tw, pd_tr("EGG"), PD_VALUE, PD_VALUE_SHADOW);
        return;
    }
    snprintf(text, sizeof text, "Lv%d  %s", pd_ctm_level(cart_, m), lib_ctred_species_text(pd_ctm_species(m)));
    pd_text_fit(c, tx, top + 18, tw, text, PD_VALUE, PD_VALUE_SHADOW);
    const int nature = pd_ctm_nature(m), item = pd_ctm_item(m);
    snprintf(text, sizeof text, "%s%s", nature < pd_nature_names_count ? pd_nature_names[nature] : "", pd_ctm_shiny(m) ? pd_tr("  SHINY") : "");
    pd_text_fit(c, tx, top + 36, tw, text, PD_LABEL, PD_LABEL_SHADOW);
    snprintf(text, sizeof text, pd_tr("ITEM  %s"), item ? lib_ctred_item_name(item, name, sizeof name) : pd_tr("NONE"));
    pd_text_fit(c, tx, top + 54, tw, text, PD_MUTED, PD_MUTED_SHADOW);
    int my = top + well + 6, cw = (w - 2 * f - 12) / 2;
    for (int i = 0; i < 4; i++) {
        const int ry = my + (i / 2) * 18, mv = pd_ctm_move(m, i);
        if (!mv || ry + 16 > y + h - f) continue;
        pd_text_fit(c, x + f + 6 + (i % 2) * cw, ry, cw - 4, lib_ctred_move_name(mv), PD_LABEL, PD_LABEL_SHADOW);
    }
}

static void stats_window(struct pd_canvas* c, const struct pd_ctr_mon* m, int x, int y, int w, int h) {
    int f = pd_list_box(c, x, y, w, h);
    int lx = x + f + 6, ty = y + f + 4, cw = w - 2 * f - 12;
    char name[48], text[64];
    if (!m || egg_like(m)) {
        pd_ctr_trainer(save_, name, sizeof name);
        pd_text(c, lx, ty, pd_tr("PLAYER"), PD_LABEL, PD_LABEL_SHADOW);
        pd_text_fit(c, lx, ty + 16, cw, name, PD_VALUE, PD_VALUE_SHADOW);
        pd_text(c, lx, ty + 38, pd_tr("MONEY"), PD_LABEL, PD_LABEL_SHADOW);
        money_text(lib_ctred_money(), text, sizeof text);
        pd_text_fit(c, lx, ty + 54, cw, text, PD_VALUE, PD_VALUE_SHADOW);
        if (lib_ctred_changed()) pd_text_fit(c, lx, ty + 84, cw, pd_tr("Not saved yet"), PD_MUTED, PD_MUTED_SHADOW);
        else if (lib_ctred_look_only()) pd_text_wrap(c, lx, ty + 84, cw, 16, 5, pd_tr(lib_ctred_look_only()), PD_MUTED, PD_MUTED_SHADOW);
        return;
    }
    static const char* const SHORT[6] = { "HP", "ATK", "DEF", "SPD", "SP.A", "SP.D" };
    int ivs[6], evs[6];
    pd_ctm_ivs(m, ivs);
    pd_ctm_evs(m, evs);
    const int up = pd_ctm_nature(m) / 5 + 1, down = pd_ctm_nature(m) % 5 + 1;
    pd_text_right(c, lx + cw - 34, ty, pd_tr("IV"), PD_MUTED, PD_MUTED_SHADOW);
    pd_text_right(c, lx + cw, ty, pd_tr("EV"), PD_MUTED, PD_MUTED_SHADOW);
    for (int i = 0; i < 6; i++) {
        const int ry = ty + 18 + i * 17;
        const uint32_t lc = up != down && i == up ? PD_VALUE : up != down && i == down ? 0x3060D0 : PD_LABEL;
        pd_text(c, lx, ry, SHORT[i], lc, PD_LABEL_SHADOW);
        snprintf(text, sizeof text, "%d", ivs[i]);
        pd_text_right(c, lx + cw - 34, ry, text, ivs[i] == 31 ? PD_VALUE : PD_LABEL, ivs[i] == 31 ? PD_VALUE_SHADOW : PD_LABEL_SHADOW);
        snprintf(text, sizeof text, "%d", evs[i]);
        pd_text_right(c, lx + cw, ry, text, PD_LABEL, PD_LABEL_SHADOW);
    }
    pd_ctm_ot(m, name, sizeof name);
    snprintf(text, sizeof text, "OT %.47s", name);
    pd_text_fit(c, lx, ty + 18 + 6 * 17 + 6, cw, text, PD_MUTED, PD_MUTED_SHADOW);
    pd_ctm_ot_id(m, name, sizeof name);
    snprintf(text, sizeof text, "IDNo. %.40s", name);
    pd_text_fit(c, lx, ty + 18 + 6 * 17 + 24, cw, text, PD_MUTED, PD_MUTED_SHADOW);
}

static void trainer_window(struct pd_canvas* c) {
    int x = TOP_M, w = TOP_W - 2 * TOP_M, h = TOP_BODY_END - TOP_M;
    int f = pd_title_box(c, x, TOP_M, w, h, PD_TITLE_FILL);
    int lx = x + f + 8, ty = TOP_M + f + 6, vx = lx + 140, n = 0;
    char name[48], text[64];
    pd_ctr_trainer(save_, name, sizeof name);
    pd_text(c, lx, ty, name, PD_VALUE, PD_VALUE_SHADOW);
    pd_ctr_trainer_id(save_, name, sizeof name);
    snprintf(text, sizeof text, "IDNo. %.40s", name);
    pd_text_right(c, x + w - f - 8, ty, text, PD_LABEL, PD_LABEL_SHADOW);
    int pc = 0, seen, caught, total;
    for (int b = 0; b < lib_ctred_boxes(); b++) pc += lib_ctred_box_count(b);
    lib_ctred_dex(&seen, &caught, &total);
    struct { const char* label; char value[64]; } lines[6];
    lines[n].label = "MONEY";
    money_text(lib_ctred_money(), lines[n].value, sizeof lines[n].value), n++;
    lines[n].label = "TIME";
    snprintf(lines[n].value, sizeof lines[n].value, "%d:%02d", pd_ctr_hours(save_), pd_ctr_minutes(save_)), n++;
    if (pd_ctr_badges(save_) >= 0) {
        lines[n].label = "BADGES";
        snprintf(lines[n].value, sizeof lines[n].value, "%d", pd_ctr_badges(save_)), n++;
    }
    lines[n].label = "PARTY";
    snprintf(lines[n].value, sizeof lines[n].value, "%d/6", lib_ctred_party_count()), n++;
    lines[n].label = "PC";
    snprintf(lines[n].value, sizeof lines[n].value, "%d/%d", pc, lib_ctred_boxes() * PD_CTR_BOX_SLOTS), n++;
    lines[n].label = "POKéDEX";
    snprintf(lines[n].value, sizeof lines[n].value, pd_tr("%d seen, %d caught"), seen, caught), n++;
    for (int i = 0; i < n; i++) {
        const int ry = ty + 30 + i * 22;
        pd_text(c, lx, ry, pd_tr(lines[i].label), PD_LABEL, PD_LABEL_SHADOW);
        pd_text_fit(c, vx, ry, x + w - f - 8 - vx, lines[i].value, PD_VALUE, PD_VALUE_SHADOW);
    }
    const char* note = lib_ctred_changed() ? "Not saved yet" : lib_ctred_look_only();
    if (note) pd_text_fit(c, lx, ty + 30 + n * 22 + 4, w - 2 * f - 16, pd_tr(note), PD_MUTED, PD_MUTED_SHADOW);
}

void lib_ctred_draw_top(struct pd_canvas* c, int at, bool trainer, const char* hint) {
    if (trainer) trainer_window(c);
    else {
        struct pd_ctr_mon m;
        const bool has = at != PD_AT_NONE && pd_ctr_mon(save_, at, &m);
        struct lib_area a, b;
        lib_top_split(&a, &b);
        mon_window(c, has ? &m : NULL, a.x, a.y, a.w, a.h, NULL);
        if (b.w > 0) stats_window(c, has ? &m : NULL, b.x, b.y, b.w, b.h);
    }
    lib_hint_bar(c, hint);
}

void lib_ctred_draw_bag_top(struct pd_canvas* c, int p, int row, const char* hint) {
    static int items[PD_CTR_STACKS], counts[PD_CTR_STACKS];
    const int n = lib_ctred_stacks(p, items, counts, PD_CTR_STACKS);
    struct lib_area a, b;
    lib_top_split(&a, &b);
    int f = pd_title_box(c, a.x, a.y, a.w, a.h, PD_TITLE_FILL);
    int lx = a.x + f + 6, ty = TOP_M + f + 4, cw = a.w - 2 * f - 12;
    pd_text(c, lx, ty, pd_tr(lib_ctred_pocket_name(p)), PD_MUTED, PD_MUTED_SHADOW);
    char text[96], name[64];
    if (row < 0 || row >= n) pd_text_fit(c, lx, ty + 24, cw, pd_tr("This pocket is empty."), PD_LABEL, PD_LABEL_SHADOW);
    else {
        const int most = lib_ctred_stack_most(p, items[row]), move = pd_ctr_machine_move(cart_, items[row]);
        pd_text_fit(c, lx, ty + 24, cw, lib_ctred_item_name(items[row], name, sizeof name), PD_LABEL, PD_LABEL_SHADOW);
        if (most > 1) {
            snprintf(text, sizeof text, pd_tr("x%d  (a stack holds %d)"), counts[row], most);
            pd_text_fit(c, lx, ty + 42, cw, text, PD_VALUE, PD_VALUE_SHADOW);
        }
        if (move) {
            snprintf(text, sizeof text, pd_tr("TEACHES  %s"), lib_ctred_move_name(move));
            pd_text_fit(c, lx, ty + 64, cw, text, PD_LABEL, PD_LABEL_SHADOW);
        }
        if (!most) pd_text_wrap(c, lx, ty + 90, cw, 16, 3, pd_tr(lib_ctred_stays(p, items[row])), PD_MUTED, PD_MUTED_SHADOW);
    }
    if (b.w > 0) stats_window(c, NULL, b.x, b.y, b.w, b.h);
    lib_hint_bar(c, hint);
}

void lib_ctred_draw_trade_side(struct pd_canvas* c, int at, int x, int y, int w, int h, const char* heading) {
    struct pd_ctr_mon m;
    const bool has = at != PD_AT_NONE && pd_ctr_mon(save_, at, &m);
    mon_window(c, has ? &m : NULL, x, y, w, h, heading);
}

// --- trades ---

static char whyBuf[256];
static struct pd_ctr_side side_of(int i) { return (struct pd_ctr_side) { &sides[i]->save, sides[i]->label }; }

const char* lib_ctred_trade_check(int atA, int atB, int* intoA, int* intoB) {
    const struct pd_ctr_side a = side_of(0), b = side_of(1);
    struct pd_ctr_mon ma, mb;
    *intoA = *intoB = 0;
    const char* why = pd_ctr_trade_check(&a, atA, &b, atB, whyBuf, sizeof whyBuf);
    if (why) return why;
    const bool hasA = pd_ctr_mon(a.s, atA, &ma), hasB = pd_ctr_mon(b.s, atB, &mb);
    if (hasA) *intoB = pd_ctr_trade_evolution(&b, &ma, hasB ? pd_ctm_species(&mb) : 0);
    if (hasB) *intoA = pd_ctr_trade_evolution(&a, &mb, hasA ? pd_ctm_species(&ma) : 0);
    return NULL;
}

const char* lib_ctred_trade(int atA, int atB, bool evolve) {
    struct pd_ctr_side a = side_of(0), b = side_of(1);
    return pd_ctr_trade(&a, atA, &b, atB, evolve, whyBuf, sizeof whyBuf);
}

const char* lib_ctred_trade_back_check(int home, int at, int* into) {
    const struct pd_ctr_side h = side_of(home), p = side_of(1 - home);
    *into = 0;
    return pd_ctr_trade_back_check(&h, at, &p, into, whyBuf, sizeof whyBuf);
}

const char* lib_ctred_trade_back(int home, int at, int* into) {
    struct pd_ctr_side h = side_of(home), p = side_of(1 - home);
    const char* why = lib_ctred_trade_back_check(home, at, into);
    return why ? why : pd_ctr_trade_back(&h, at, &p, whyBuf, sizeof whyBuf);
}

// --- MISSING ---

int lib_ctred_missing_list(struct pd_missing* out, int max) {
    int n = 0;
    for (int sp = 1; sp <= save_->l->lastSpecies && n < max; sp++) {
        if (pd_ctr_caught(save_, sp)) continue;
        memset(&out[n], 0, sizeof out[n]);
        out[n].number = out[n].national = out[n].species = (uint16_t) sp;
        out[n++].source = -1;
    }
    return n;
}

bool lib_ctred_missing_add(struct pd_library* l, int game, struct pd_missing* list, int n, int source) {
    const int was = lib_dsed_using();
    lib_dsed_use(1);
    bool ok = !lib_ctred_load(l, game) && sides[0];
    for (int from = 1; ok && from >= 0; from--) {
        // The other save's that fill a gap (as they are, or evolving on the way), then this one's that the trip there would evolve.
        const struct pd_ctr_side s = side_of(from), to = side_of(1 - from);
        const char* link = pd_ctr_link_blocker(&s, &to);
        for (int i = 0; i < PD_PARTY_SIZE + pd_ctr_boxes(s.s) * PD_CTR_BOX_SLOTS; i++) {
            const int k = i - PD_PARTY_SIZE, at = k < 0 ? PD_AT_PARTY(i) : PD_AT_BOX(k / PD_CTR_BOX_SLOTS, k % PD_CTR_BOX_SLOTS);
            struct pd_ctr_mon m;
            if (!pd_ctr_mon(s.s, at, &m) || egg_like(&m)) continue;
            const int sp = pd_ctm_species(&m), level = pd_ctm_level(s.s->cart, &m);
            const char* why = link ? link : pd_ctr_blocker(&m, &to, whyBuf, sizeof whyBuf);
            if (!why) why = pd_ctr_party_blocker(&s, at, whyBuf, sizeof whyBuf);
            const int into = pd_ctr_trade_evolution(&to, &m, 0);
            if (from) pd_missing_offer(list, n, sp, source, at, sp, level, PD_MISSING_TRADE, why);
            else if (into && !why) {
                int back;
                why = pd_ctr_trade_back_check(&s, at, &to, &back, whyBuf, sizeof whyBuf);
            }
            if (into) pd_missing_offer(list, n, into, source, at, sp, level, from ? PD_MISSING_EVOLVES : PD_MISSING_TRADE_BACK, why);
        }
    }
    lib_ctred_close();
    lib_dsed_use(was);
    return ok;
}
