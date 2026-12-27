// The save tools on a Game Boy save: pd_library_saves_gb.h.
#include "pd_library_saves_gb.h"

#include <stdio.h>
#include <stdlib.h>
#include <string.h>

#include "pd_icon.h"
#include "pd_journey.h"
#include "pd_library_internal.h"
#include "pd_save.h"
#include "pd_save_gb.h"
#include "pd_set_text.h"
#include "pd_sha1.h"
#include "pd_tables.h"
#include "pd_tr.h"
#include "pd_ui.h"

#define READ_MAX (PD_GBS_SIZE + 0x1000) // the battery RAM and an emulator's clock after it (kept as it is)
#define ROM_MAX (2 * 1024 * 1024) // Gen 2's carts; Gen 1's are half that
#define PICTURES 64 // a cart's different party icons: ten in Gen 1, 38 in Gen 2

// One open save a side, allocated while it's open: its cart's tables and icons are read out of the ROM once.
struct gb_side {
    struct pd_gbs_cart cart;
    struct pd_gbs save;
    uint8_t file[READ_MAX]; // as read or last written
    size_t fileLen;
    char label[64];
    uint8_t icon[PD_GBS_SPECIES + 2]; // by species, the egg's last; 0xFF = none
    int pictures;
    uint32_t px[PICTURES][256];
};
static struct gb_side* sides[2];
#define gs (sides[lib_dsed_using()])
#define cart_ (&gs->cart)

bool lib_gbed_open(void) { return gs != NULL; }
bool lib_gbed_both(void) { return sides[0] && sides[1]; }
bool lib_gbed_game(const struct pd_library_game* g) { return g->console == PD_CONSOLE_GB || g->console == PD_CONSOLE_GBC; }

bool lib_gbed_editable(const struct pd_library_game* g) {
    if (!lib_gbed_game(g) || !g->named) return false;
    // A game known by its No-Intro file name was never hashed: opening it does (lib_gbed_load).
    const struct pd_game_entry* e = lib_entry(g);
    return pd_gbs_known(g->sha1[0] ? g->sha1 : e ? e->sha1 : NULL);
}

void lib_gbed_close(void) {
    free(gs);
    gs = NULL;
}

static void read_icons(struct gb_side* s, const uint8_t* rom, size_t size) {
    struct pd_game g = s->cart.names;
    g.rom = rom;
    g.romSize = size;
    memset(s->icon, 0xFF, sizeof s->icon);
    for (int sp = 1; sp <= s->cart.species + 1; sp++) {
        bool egg = sp == s->cart.species + 1;
        uint32_t px[256];
        if ((egg && s->cart.gen == 1) || !pd_game_gb_icon(&g, egg ? PD_SPECIES_EGG : sp, px)) continue;
        int i = 0;
        while (i < s->pictures && memcmp(s->px[i], px, sizeof px)) i++;
        if (i == PICTURES) continue;
        if (i == s->pictures) memcpy(s->px[s->pictures++], px, sizeof px);
        s->icon[egg ? PD_GBS_SPECIES + 1 : sp] = (uint8_t) i;
    }
}

const char* lib_gbed_load(struct pd_library* l, int game) {
    lib_gbed_close();
    const struct pd_library_host* h = l->host;
    const struct pd_library_game* g = &l->games[game];
    if (!h || !h->read_save || !h->read_rom) return "This game has no save yet.";
    struct gb_side* s = calloc(1, sizeof *s);
    uint8_t* rom = malloc(ROM_MAX);
    const char* why = !s || !rom ? "Out of memory." : NULL;
    if (!why) {
        long n = h->read_save(h->ctx, g->file, s->file, sizeof s->file);
        s->fileLen = n > 0 ? (size_t) n : 0;
        if (n <= 0) why = "This game has no save yet.";
    }
    if (!why) {
        // The ROM apart from the games' own memory, which may hold a GBA game's names and icons.
        long n = h->read_rom(h->ctx, g->file, 0, rom, ROM_MAX);
        char sha1[41] = "";
        struct pd_sha1 sha;
        pd_sha1_init(&sha);
        if (n > 0) pd_sha1_update(&sha, rom, (size_t) n);
        pd_sha1_hex(&sha, sha1);
        if (n <= 0 || !pd_gbs_cart_read(&s->cart, sha1, rom, (size_t) n)) why = "It isn't a save this editor reads.";
        else read_icons(s, rom, (size_t) n);
    }
    free(rom);
    if (!why) why = pd_gbs_parse(&s->save, &s->cart, s->file, s->fileLen);
    if (why) {
        free(s);
        return why;
    }
    const char* t = !strncmp(g->title, "Pokémon ", strlen("Pokémon ")) ? g->title + strlen("Pokémon ") : g->title;
    snprintf(s->label, sizeof s->label, "%s", t);
    gs = s;
    return NULL;
}

// --- what the views show ---

const struct lib_ds_traits* lib_gbed_traits(void) {
    static const struct lib_ds_traits GEN1 = { .dvs = true, .boxSlots = PD_GBS_BOX_SLOTS, .ivMax = 15, .evMax = 0xFFFF, .oneSpecial = true };
    static const struct lib_ds_traits GEN2 = { .dvs = true, .boxSlots = PD_GBS_BOX_SLOTS, .ivMax = 15, .evMax = 0xFFFF,
                                               .gender = true, .shiny = true, .friendship = true, .item = true, .boxNames = true };
    return cart_->gen == 1 ? &GEN1 : &GEN2;
}

int lib_gbed_boxes(void) { return pd_gbs_boxes(&gs->save); }
int lib_gbed_current_box(void) { return pd_gbs_current_box(&gs->save); }
int lib_gbed_party_count(void) { return pd_gbs_party_count(&gs->save); }
int lib_gbed_box_count(int box) { return pd_gbs_box_count(&gs->save, box); }
void lib_gbed_box_name(int box, char* out, size_t len) { pd_gbs_box_name(&gs->save, box, out, len); }

const char* lib_gbed_species_text(int species) {
    static char buf[32];
    return pd_gbs_species_name(cart_, species, buf, sizeof buf);
}

static const char* shown_name(const struct pd_gbm* m, char* out, size_t len) {
    if (pd_gbm_egg(cart_, m)) snprintf(out, len, "%s", pd_tr("EGG"));
    else pd_gbm_nickname(cart_, m, out, len);
    return out;
}

bool lib_gbed_mon(int at, struct lib_ds_view* out) {
    struct pd_gbm m;
    if (!pd_gbs_mon(&gs->save, at, &m)) return false;
    out->egg = pd_gbm_egg(cart_, &m);
    out->species = pd_gbm_species(cart_, &m);
    out->level = pd_gbm_level(cart_, &m);
    shown_name(&m, out->name, sizeof out->name);
    return true;
}

const uint32_t* lib_gbed_icon(int species, bool egg) {
    int i = egg ? gs->icon[PD_GBS_SPECIES + 1] : species > 0 && species <= PD_GBS_SPECIES ? gs->icon[species] : 0xFF;
    return i == 0xFF ? NULL : gs->px[i];
}

// 16 x 16 in the 32 x 32 place the other games' icons have: twice as large.
void lib_gbed_draw_icon(struct pd_canvas* c, const uint32_t* px, int x, int y, int scale, bool faded) {
    int s = 2 * scale;
    if (!px) {
        pd_draw_party_ball(c, x + (32 * scale - 20) / 2, y + (32 * scale - 20) / 2);
        return;
    }
    for (int r = 0; r < 16; r++)
        for (int col = 0; col < 16; col++) {
            uint32_t v = px[r * 16 + col];
            if (!(v >> 24)) continue;
            uint32_t rgb = v & 0xFFFFFF;
            pd_fill(c, x + col * s, y + r * s, s, s, faded ? pd_mix(rgb, PD_LIST_FILL, 150) : rgb);
        }
}

static const uint32_t* icon_of(const struct pd_gbm* m) {
    return pd_gbm_bad(cart_, m) ? NULL : lib_gbed_icon(pd_gbm_species(cart_, m), pd_gbm_egg(cart_, m));
}

void lib_gbed_draw_mon(struct pd_canvas* c, int at, int x, int y, bool faded) {
    struct pd_gbm m;
    if (pd_gbs_mon(&gs->save, at, &m)) lib_gbed_draw_icon(c, icon_of(&m), x, y, 1, faded);
}

// --- edits ---

const char* lib_gbed_move(int from, int to) { return pd_gbs_move(&gs->save, from, to); }
const char* lib_gbed_release(int at) { return pd_gbs_release(&gs->save, at); }
const char* lib_gbed_page_editable(int at) { return pd_gbs_editable(&gs->save, at); }

bool lib_gbed_page(int at, struct lib_ds_page* out) {
    struct pd_gbm m;
    const struct pd_gbs_cart* c = cart_;
    if (pd_gbs_editable(&gs->save, at) || !pd_gbs_mon(&gs->save, at, &m)) return false;
    memset(out, 0, sizeof *out);
    out->level = pd_gbm_level(c, &m);
    out->levelMin = pd_gbs_level_as_read(&gs->save, at);
    out->friendship = pd_gbm_friendship(c, &m);
    out->heldItem = pd_gbm_item(c, &m);
    out->own = pd_gbs_is_own(&gs->save, &m);
    out->gender = pd_gbm_gender(c, &m);
    out->bothGenders = pd_gbs_both_genders(c, pd_gbm_species(c, &m));
    out->shiny = pd_gbm_shiny(c, &m);
    for (int i = 0; i < 4; i++) out->moves[i] = pd_gbm_move(c, &m, i);
    pd_gbm_dvs(c, &m, out->ivs);
    pd_gbm_stat_exp(c, &m, out->evs);
    pd_gbm_nickname(c, &m, out->nickname, sizeof out->nickname);
    return true;
}

const char* lib_gbed_set_level(int at, int level) { return pd_gbs_set_level(&gs->save, at, level); }
const char* lib_gbed_set_friendship(int at, int value) { return pd_gbs_set_friendship(&gs->save, at, value); }
// Sp. Atk and Sp. Def are one number, the page's fifth and sixth: the one that changed sets it.
static const char* set_six(int at, const int v[6], bool exp) {
    struct pd_gbm m;
    int was[6], to[6];
    if (!pd_gbs_mon(&gs->save, at, &m)) return "There's no Pokémon there";
    if (exp) pd_gbm_stat_exp(cart_, &m, was);
    else pd_gbm_dvs(cart_, &m, was);
    memcpy(to, v, sizeof to);
    if (v[5] != was[5]) to[4] = v[5];
    return exp ? pd_gbs_set_stat_exp(&gs->save, at, to) : pd_gbs_set_dvs(&gs->save, at, to);
}
const char* lib_gbed_set_ivs(int at, const int ivs[6]) { return set_six(at, ivs, false); }
const char* lib_gbed_set_evs(int at, const int evs[6]) { return set_six(at, evs, true); }
int lib_gbed_holdable(uint16_t* items, int max) { return pd_gbs_holdable(&gs->save, items, max); }
const char* lib_gbed_set_item(int at, int item) { return pd_gbs_set_item(&gs->save, at, item); }
bool lib_gbed_is_mail(int item) { return pd_gbs_is_mail(cart_, item); }
const char* lib_gbed_set_nickname(int at, const char* utf8) { return pd_gbs_set_nickname(&gs->save, at, utf8); }

const char* lib_gbed_reroll(int at, int nature, int shiny, int gender, int ability) {
    (void) nature;
    (void) ability;
    return pd_gbs_reroll(&gs->save, at, shiny, gender);
}
const char* lib_gbed_item_own(int item) {
    const char* n = pd_item_name(&cart_->names, item);
    return n && *n ? n : NULL;
}
void* lib_gbed_keep(void) {
    struct pd_gbs* k = malloc(sizeof *k);
    if (k) *k = gs->save;
    return k;
}
void lib_gbed_restore(void* kept, bool put) {
    if (kept && put) gs->save = *(struct pd_gbs*) kept;
    free(kept);
}

bool lib_gbed_set_mon(int at, struct pd_set_mon* out) {
    struct pd_gbm m;
    const struct pd_gbs_cart* c = cart_;
    if (!pd_gbs_mon(&gs->save, at, &m)) return false;
    memset(out, 0, sizeof *out);
    out->gen = c->gen;
    out->egg = pd_gbm_egg(c, &m);
    const int sp = pd_gbm_species(c, &m);
    if (out->egg || sp < 1 || sp > c->species) return true;
    out->species = sp;
    pd_gbs_species_name(c, sp, out->speciesOwn, sizeof out->speciesOwn);
    pd_gbm_nickname(c, &m, out->nickname, sizeof out->nickname);
    out->own = pd_gbs_is_own(&gs->save, &m);
    out->genderRatio = c->genders[sp];
    out->gender = pd_gbm_gender(c, &m);
    out->item = pd_gbm_item(c, &m);
    const char* item = out->item ? pd_item_name(&c->names, out->item) : NULL;
    snprintf(out->itemOwn, sizeof out->itemOwn, "%s", item ? item : "");
    out->mail = pd_gbs_is_mail(c, out->item);
    out->level = pd_gbm_level(c, &m);
    out->levelMin = pd_gbs_level_as_read(&gs->save, at);
    out->exp = pd_gbm_exp(c, &m);
    out->expMax = pd_gbs_exp_for(c, sp, 100);
    out->shiny = pd_gbm_shiny(c, &m);
    out->friendship = pd_gbm_friendship(c, &m);
    pd_gbm_dvs(c, &m, out->ivs);
    pd_gbm_stat_exp(c, &m, out->evs);
    uint8_t learn[32], eggs[32];
    pd_gbs_learnable(c, sp, out->level, learn);
    out->eggMovesKnown = pd_gbs_egg_moves(c, sp, eggs);
    for (int i = 0; i < 4; i++) {
        const int mv = pd_gbm_move(c, &m, i);
        if (!mv) continue;
        out->moves[i] = mv;
        out->pp[i] = pd_gbm_pp(c, &m, i, &out->ppMost[i]);
        if (mv > c->moves) continue;
        pd_move_name(&c->names, mv, out->moveOwn[i], sizeof out->moveOwn[i]);
        out->learns[i] = learn[mv / 8] >> (mv % 8) & 1;
        out->hatches[i] = eggs[mv / 8] >> (mv % 8) & 1;
    }
    return true;
}

const char* lib_gbed_flip(int at, bool gender, bool shiny) {
    struct lib_ds_page p;
    if (!lib_gbed_page(at, &p)) return "There's no Pokémon there";
    return pd_gbs_reroll(&gs->save, at, shiny ? !p.shiny : -1, gender ? 1 - p.gender : -1);
}

int lib_gbed_learnable(int at, uint16_t* out, int max) {
    struct pd_gbm m;
    uint8_t learn[32];
    int n = 0;
    if (!pd_gbs_mon(&gs->save, at, &m)) return 0;
    pd_gbs_learnable(cart_, pd_gbm_species(cart_, &m), pd_gbm_level(cart_, &m), learn);
    for (int mv = 1; mv <= cart_->moves && n < max; mv++)
        if (learn[mv / 8] >> (mv % 8) & 1) out[n++] = (uint16_t) mv;
    return n;
}

const char* lib_gbed_move_name(int move) {
    static char buf[32];
    return pd_move_name(&cart_->names, move, buf, sizeof buf);
}
const char* lib_gbed_set_moves(int at, const int* moves, int count) { return pd_gbs_set_moves(&gs->save, at, moves, count); }

// --- the bag ---

int lib_gbed_pockets(void) { return pd_gbs_pockets(&gs->save); }
static bool pocket_ok(int p) { return p >= 0 && p < lib_gbed_pockets(); }
const char* lib_gbed_pocket_name(int p) {
    static const char* const NAMES[PD_GBS_POCKETS] = { "ITEMS", "POKé BALLS", "KEY ITEMS", "TMs & HMs" };
    return pocket_ok(p) ? NAMES[p] : "";
}
int lib_gbed_stacks(int p, int* items, int* counts, int max) { return pocket_ok(p) ? pd_gbs_stacks(&gs->save, (enum pd_gbs_pocket) p, items, counts, max) : 0; }
int lib_gbed_stack_most(int p, int item) { return pocket_ok(p) ? pd_gbs_stack_most(&gs->save, (enum pd_gbs_pocket) p, item) : 0; }
const char* lib_gbed_stays(int p, int item) {
    if (lib_gbed_stack_most(p, item)) return NULL;
    return pd_gbs_machine_move(cart_, item) ? "HMs are handed out once and stay." : "Key items come from the story and stay.";
}
const char* lib_gbed_set_count(int p, int index, int count) { return pd_gbs_set_count(&gs->save, (enum pd_gbs_pocket) p, index, count); }
int lib_gbed_addable(int p, uint16_t* items, int max) { return pocket_ok(p) ? pd_gbs_addable(&gs->save, (enum pd_gbs_pocket) p, items, max) : 0; }
const char* lib_gbed_add(int p, int item, int count) { return pd_gbs_add(&gs->save, (enum pd_gbs_pocket) p, item, count); }
bool lib_gbed_pocket_full(int p) {
    int items[64], counts[64];
    return p == PD_GBS_TMHM ? false : lib_gbed_stacks(p, items, counts, 64) >= pd_gbs_slots(&gs->save, (enum pd_gbs_pocket) p);
}
const char* lib_gbed_item_name(int item, char* buf, size_t len) {
    const char* n = pd_item_name(&cart_->names, item);
    if (n && *n) snprintf(buf, len, "%s", n);
    else snprintf(buf, len, pd_tr("ITEM %d"), item);
    return buf;
}

long lib_gbed_money(void) { return pd_gbs_money(&gs->save); }
const char* lib_gbed_set_money(long money) { return pd_gbs_set_money(&gs->save, money); }
const char* lib_gbed_rename_box(int box, const char* utf8) { return pd_gbs_rename_box(&gs->save, box, utf8); }
void lib_gbed_sort_box(int box, int by) { pd_gbs_sort_box(&gs->save, box, by); }
void lib_gbed_dex(int* seen, int* caught, int* total) {
    *seen = *caught = 0;
    *total = cart_->species;
    for (int sp = 1; sp <= *total; sp++) *seen += pd_gbs_dex(&gs->save, sp, false), *caught += pd_gbs_dex(&gs->save, sp, true);
}
void lib_gbed_mark_all(bool caught) { pd_gbs_mark_all(&gs->save, caught); }
int lib_gbed_register_owned(void) { return pd_gbs_register_owned(&gs->save); }
bool lib_gbed_changed(void) { return pd_gbs_changed(&gs->save); }
void lib_gbed_revert(void) { pd_gbs_revert(&gs->save); }

const char* lib_gbed_build(uint8_t** out, size_t* len) {
    uint8_t* b = malloc(gs->fileLen);
    if (!b) return "Out of memory.";
    memcpy(b, gs->file, gs->fileLen);
    const char* why = pd_gbs_build(&gs->save, b, gs->fileLen);
    if (why) {
        free(b);
        return why;
    }
    *out = b;
    *len = gs->fileLen;
    return NULL;
}

void lib_gbed_written(const uint8_t* bytes, size_t len) {
    if (len > sizeof gs->file) return;
    memcpy(gs->file, bytes, len);
    gs->fileLen = len;
    pd_gbs_parse(&gs->save, &gs->cart, gs->file, len);
}

// --- the top screen ---

static void money_text(long v, char* buf, size_t len) {
    char n[24];
    pd_ui_format_money(v, n, sizeof n);
    snprintf(buf, len, "$%s", n);
}

// The Pokémon: its icon large, who it is, its item and moves.
static void mon_window(struct pd_canvas* c, const struct pd_gbm* m, int x, int y, int w, int h, const char* heading) {
    const struct pd_gbs_cart* g = cart_;
    int f = pd_title_box(c, x, y, w, h, PD_TITLE_FILL);
    if (heading) pd_text_fit(c, x + f + 6, y + f + 2, w - 2 * f - 12, pd_tr(heading), PD_MUTED, PD_MUTED_SHADOW);
    int top = y + f + (heading ? 20 : 4);
    if (!m) {
        pd_text_fit(c, x + f + 6, top + 4, w - 2 * f - 12, pd_tr("An empty place."), PD_LABEL, PD_LABEL_SHADOW);
        return;
    }
    int well = 70;
    pd_round_rect(c, x + f + 4, top, well, well, 4, PD_LIST_FILL);
    lib_gbed_draw_icon(c, icon_of(m), x + f + 4 + 3, top + 3, 2, false);
    int tx = x + f + well + 10, tw = x + w - f - 6 - tx;
    char text[64], name[48];
    bool egg = pd_gbm_egg(g, m);
    pd_text_fit(c, tx, top, tw, shown_name(m, name, sizeof name), PD_LABEL, PD_LABEL_SHADOW);
    if (egg) snprintf(text, sizeof text, "%s", pd_tr("EGG"));
    else snprintf(text, sizeof text, "Lv%d  %s", pd_gbm_level(g, m), pd_gbs_species_name(g, pd_gbm_species(g, m), name, sizeof name));
    pd_text_fit(c, tx, top + 18, tw, text, PD_VALUE, PD_VALUE_SHADOW);
    if (egg) return;
    if (g->gen == 2) {
        static const char* const GENDERS[3] = { "MALE", "FEMALE", "" };
        snprintf(text, sizeof text, "%s%s", pd_tr(GENDERS[pd_gbm_gender(g, m)]), pd_gbm_shiny(g, m) ? pd_tr("  SHINY") : "");
        pd_text_fit(c, tx, top + 36, tw, text, PD_LABEL, PD_LABEL_SHADOW);
        int item = pd_gbm_item(g, m);
        snprintf(text, sizeof text, pd_tr("ITEM  %s"), item ? lib_gbed_item_name(item, name, sizeof name) : pd_tr("NONE"));
        pd_text_fit(c, tx, top + 54, tw, text, PD_MUTED, PD_MUTED_SHADOW);
    }
    int my = top + well + 6, cw = (w - 2 * f - 12) / 2;
    for (int i = 0; i < 4; i++) {
        int ry = my + (i / 2) * 18, mv = pd_gbm_move(g, m, i);
        if (!mv || ry + 16 > y + h - f) continue;
        pd_text_fit(c, x + f + 6 + (i % 2) * cw, ry, cw - 4, lib_gbed_move_name(mv), PD_LABEL, PD_LABEL_SHADOW);
    }
}

static void stats_window(struct pd_canvas* c, const struct pd_gbm* m, int x, int y, int w, int h) {
    const struct pd_gbs_cart* g = cart_;
    int f = pd_list_box(c, x, y, w, h);
    int lx = x + f + 6, ty = y + f + 4, cw = w - 2 * f - 12;
    char text[48], name[48];
    if (!m || pd_gbm_egg(g, m) || pd_gbm_bad(g, m)) {
        pd_gbs_trainer(&gs->save, name, sizeof name);
        pd_text(c, lx, ty, pd_tr("PLAYER"), PD_LABEL, PD_LABEL_SHADOW);
        pd_text_fit(c, lx, ty + 16, cw, name, PD_VALUE, PD_VALUE_SHADOW);
        pd_text(c, lx, ty + 38, pd_tr("MONEY"), PD_LABEL, PD_LABEL_SHADOW);
        money_text(lib_gbed_money(), text, sizeof text);
        pd_text_fit(c, lx, ty + 54, cw, text, PD_VALUE, PD_VALUE_SHADOW);
        if (lib_gbed_changed()) pd_text_fit(c, lx, ty + 84, cw, pd_tr("Not saved yet"), PD_MUTED, PD_MUTED_SHADOW);
        return;
    }
    static const char* const SHORT[6] = { "HP", "ATK", "DEF", "SPD", "SP.A", "SP.D" };
    int stats[6], dvs[6], rows = g->gen == 1 ? 5 : 6;
    pd_gbm_stats(g, m, stats);
    pd_gbm_dvs(g, m, dvs);
    pd_text_right(c, lx + cw - 34, ty, pd_tr("STAT"), PD_MUTED, PD_MUTED_SHADOW);
    pd_text_right(c, lx + cw, ty, pd_tr("DV"), PD_MUTED, PD_MUTED_SHADOW);
    for (int i = 0; i < rows; i++) {
        int ry = ty + 18 + i * 17;
        pd_text(c, lx, ry, g->gen == 1 && i == 4 ? "SPC" : SHORT[i], PD_LABEL, PD_LABEL_SHADOW);
        snprintf(text, sizeof text, "%d", stats[i]);
        pd_text_right(c, lx + cw - 34, ry, text, PD_LABEL, PD_LABEL_SHADOW);
        snprintf(text, sizeof text, "%d", dvs[i]);
        pd_text_right(c, lx + cw, ry, text, dvs[i] == 15 ? PD_VALUE : PD_LABEL, dvs[i] == 15 ? PD_VALUE_SHADOW : PD_LABEL_SHADOW);
    }
    int by = ty + 18 + 6 * 17 + 6;
    pd_gbm_ot(g, m, name, sizeof name);
    snprintf(text, sizeof text, "OT %.32s", name);
    pd_text_fit(c, lx, by, cw, text, PD_MUTED, PD_MUTED_SHADOW);
    snprintf(text, sizeof text, "IDNo. %05d", pd_gbm_ot_id(g, m));
    pd_text_fit(c, lx, by + 18, cw, text, PD_MUTED, PD_MUTED_SHADOW);
}

static void trainer_window(struct pd_canvas* c) {
    int x = TOP_M, w = TOP_W - 2 * TOP_M, h = TOP_BODY_END - TOP_M;
    int f = pd_title_box(c, x, TOP_M, w, h, PD_TITLE_FILL);
    int lx = x + f + 8, ty = TOP_M + f + 6, vx = lx + 140;
    char name[48], text[64];
    pd_gbs_trainer(&gs->save, name, sizeof name);
    pd_text(c, lx, ty, name, PD_VALUE, PD_VALUE_SHADOW);
    snprintf(text, sizeof text, "IDNo. %05d", pd_gbs_trainer_id(&gs->save));
    pd_text_right(c, x + w - f - 8, ty, text, PD_LABEL, PD_LABEL_SHADOW);
    int pc = 0, seen, caught, total;
    for (int b = 0; b < lib_gbed_boxes(); b++) pc += lib_gbed_box_count(b);
    lib_gbed_dex(&seen, &caught, &total);
    struct { const char* label; char value[64]; } lines[6];
    lines[0].label = "MONEY";
    money_text(lib_gbed_money(), lines[0].value, sizeof lines[0].value);
    lines[1].label = "TIME";
    snprintf(lines[1].value, sizeof lines[1].value, "%d:%02d", pd_gbs_play_hours(&gs->save), pd_gbs_play_minutes(&gs->save));
    lines[2].label = "BADGES";
    snprintf(lines[2].value, sizeof lines[2].value, "%d", pd_gbs_badges(&gs->save));
    lines[3].label = "PARTY";
    snprintf(lines[3].value, sizeof lines[3].value, "%d/6", lib_gbed_party_count());
    lines[4].label = "PC";
    snprintf(lines[4].value, sizeof lines[4].value, "%d/%d", pc, lib_gbed_boxes() * PD_GBS_BOX_SLOTS);
    lines[5].label = "POKéDEX";
    snprintf(lines[5].value, sizeof lines[5].value, pd_tr("%d seen, %d caught"), seen, caught);
    for (int i = 0; i < 6; i++) {
        int ry = ty + 30 + i * 22;
        pd_text(c, lx, ry, pd_tr(lines[i].label), PD_LABEL, PD_LABEL_SHADOW);
        pd_text_fit(c, vx, ry, x + w - f - 8 - vx, lines[i].value, PD_VALUE, PD_VALUE_SHADOW);
    }
    if (lib_gbed_changed()) pd_text(c, lx, ty + 30 + 6 * 22 + 4, pd_tr("Not saved yet"), PD_MUTED, PD_MUTED_SHADOW);
}

void lib_gbed_draw_top(struct pd_canvas* c, int at, bool trainer, const char* hint) {
    if (trainer) trainer_window(c);
    else {
        struct pd_gbm m;
        bool has = pd_gbs_mon(&gs->save, at, &m);
        struct lib_area a, b;
        lib_top_split(&a, &b);
        mon_window(c, has ? &m : NULL, a.x, a.y, a.w, a.h, NULL);
        if (b.w > 0) stats_window(c, has ? &m : NULL, b.x, b.y, b.w, b.h);
    }
    lib_hint_bar(c, hint);
}

void lib_gbed_draw_bag_top(struct pd_canvas* c, int p, int row, const char* hint) {
    int items[64], counts[64], n = lib_gbed_stacks(p, items, counts, 64);
    struct lib_area a, b;
    lib_top_split(&a, &b);
    int f = pd_title_box(c, a.x, a.y, a.w, a.h, PD_TITLE_FILL);
    int lx = a.x + f + 6, ty = TOP_M + f + 4, cw = a.w - 2 * f - 12;
    pd_text(c, lx, ty, pd_tr(lib_gbed_pocket_name(p)), PD_MUTED, PD_MUTED_SHADOW);
    char text[96], name[40];
    if (row < 0 || row >= n) pd_text_fit(c, lx, ty + 24, cw, pd_tr("This pocket is empty."), PD_LABEL, PD_LABEL_SHADOW);
    else {
        int most = lib_gbed_stack_most(p, items[row]), move = pd_gbs_machine_move(cart_, items[row]);
        pd_text_fit(c, lx, ty + 24, cw, lib_gbed_item_name(items[row], name, sizeof name), PD_LABEL, PD_LABEL_SHADOW);
        if (most) {
            snprintf(text, sizeof text, pd_tr("x%d  (a stack holds %d)"), counts[row], most);
            pd_text_fit(c, lx, ty + 42, cw, text, PD_VALUE, PD_VALUE_SHADOW);
        }
        if (move) {
            snprintf(text, sizeof text, pd_tr("TEACHES  %s"), lib_gbed_move_name(move));
            pd_text_fit(c, lx, ty + 64, cw, text, PD_LABEL, PD_LABEL_SHADOW);
        }
        if (!most) pd_text_wrap(c, lx, ty + 90, cw, 16, 3, pd_tr(lib_gbed_stays(p, items[row])), PD_MUTED, PD_MUTED_SHADOW);
    }
    if (b.w > 0) stats_window(c, NULL, b.x, b.y, b.w, b.h);
    lib_hint_bar(c, hint);
}

void lib_gbed_draw_trade_side(struct pd_canvas* c, int at, int x, int y, int w, int h, const char* heading) {
    struct pd_gbm m;
    bool has = pd_gbs_mon(&gs->save, at, &m);
    mon_window(c, has ? &m : NULL, x, y, w, h, heading);
}

// --- trades: the same generation, or the Time Capsule between the two ---

static char whyBuf[200];
static struct pd_gbs_side side_of(int i) { return (struct pd_gbs_side){ &sides[i]->save, sides[i]->label }; }

const char* lib_gbed_trade_check(int atA, int atB, int* intoA, int* intoB) {
    struct pd_gbs_side a = side_of(0), b = side_of(1);
    struct pd_gbm m;
    *intoA = *intoB = 0;
    const char* why = pd_gbs_trade_check(&a, atA, &b, atB, whyBuf, sizeof whyBuf);
    if (why) return why;
    if (pd_gbs_mon(a.s, atA, &m)) *intoB = pd_gbs_trade_evolution(&b, a.s->cart, &m);
    if (pd_gbs_mon(b.s, atB, &m)) *intoA = pd_gbs_trade_evolution(&a, b.s->cart, &m);
    return NULL;
}

const char* lib_gbed_trade(int atA, int atB, bool evolve) {
    struct pd_gbs_side a = side_of(0), b = side_of(1);
    return pd_gbs_trade(&a, atA, &b, atB, evolve, whyBuf, sizeof whyBuf);
}

const char* lib_gbed_trade_back_check(int home, int at, int* into) {
    struct pd_gbs_side h = side_of(home), p = side_of(1 - home);
    struct pd_gbm m;
    *into = 0;
    if (!pd_gbs_mon(h.s, at, &m)) return "There's no Pokémon there";
    const char* why = pd_gbs_blocker(&h, &m, &p, whyBuf, sizeof whyBuf);
    if (why) return why;
    *into = pd_gbs_trade_evolution(&p, h.s->cart, &m);
    return *into ? NULL : "It wouldn't evolve in the other game";
}

const char* lib_gbed_trade_back(int home, int at, int* into) {
    const char* why = lib_gbed_trade_back_check(home, at, into);
    struct pd_gbs_side h = side_of(home), p = side_of(1 - home);
    return why ? why : pd_gbs_trade_back(&h, at, &p, whyBuf, sizeof whyBuf);
}

// --- MISSING ---

int lib_gbed_missing_list(struct pd_missing* out, int max) {
    int n = 0;
    for (int sp = 1; sp <= cart_->species && n < max; sp++) {
        if (pd_gbs_dex(&gs->save, sp, true)) continue;
        memset(&out[n], 0, sizeof out[n]);
        out[n].number = out[n].national = out[n].species = (uint16_t) sp;
        out[n++].source = -1;
    }
    return n;
}

bool lib_gbed_missing_add(struct pd_library* l, int game, struct pd_missing* list, int n, int source) {
    const int was = lib_dsed_using();
    lib_dsed_use(1);
    bool ok = !lib_gbed_load(l, game) && sides[0];
    for (int from = 1; ok && from >= 0; from--) {
        // The other save's that fill a gap (as they are, or evolving on the way), then this one's that the trip there would evolve.
        struct pd_gbs_side s = side_of(from), to = side_of(1 - from);
        for (int i = 0; i < PD_GBS_PARTY + pd_gbs_boxes(s.s) * PD_GBS_BOX_SLOTS; i++) {
            int at = i < PD_GBS_PARTY ? PD_AT_PARTY(i) : PD_AT_BOX((i - PD_GBS_PARTY) / PD_GBS_BOX_SLOTS, (i - PD_GBS_PARTY) % PD_GBS_BOX_SLOTS);
            struct pd_gbm m;
            if (!pd_gbs_mon(s.s, at, &m) || pd_gbm_egg(s.s->cart, &m) || pd_gbm_bad(s.s->cart, &m)) continue;
            int sp = pd_gbm_species(s.s->cart, &m), level = pd_gbm_level(s.s->cart, &m);
            const char* why = pd_gbs_blocker(&s, &m, &to, whyBuf, sizeof whyBuf);
            int into = pd_gbs_trade_evolution(&to, s.s->cart, &m);
            if (from) pd_missing_offer(list, n, sp, source, at, sp, level, PD_MISSING_TRADE, why);
            if (into) pd_missing_offer(list, n, into, source, at, sp, level, from ? PD_MISSING_EVOLVES : PD_MISSING_TRADE_BACK, why);
        }
    }
    lib_gbed_close();
    lib_dsed_use(was);
    return ok;
}

bool lib_gbed_journey(struct pd_journey* out) {
    pd_journey_gb(out, &gs->save);
    return true;
}
