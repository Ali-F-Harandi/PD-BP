// SAVE EDITOR on a DS game's save: pd_library_saves_ds.h. The save is read once (and kept as it was read, for UNDO and
// LEAVE), edited in pd_ds_save.c's copy and written the games' way (pd_ds_build: the copy the game didn't load).
#include "pd_library_saves_ds.h"

#include <stdio.h>
#include <stdlib.h>
#include <string.h>

#include "pd_ds_cart.h"
#include "pd_ds_save.h"
#include "pd_gifts.h"
#include "pd_journey.h"
#include "pd_memory_link.h"
#include "pd_icon.h"
#include "pd_library_internal.h"
#include "pd_library_saves_ctr.h"
#include "pd_library_saves_gb.h"
#include "pd_save.h"
#include "pd_set_text.h"
#include "pd_tables.h"
#include "pd_tr.h"
#include "pd_ui.h"

#define READ_MAX (0x80000 + 0x1000) // a save and an emulator's footer after it (kept as it is)
#define ICONS 40

static void stats_window(struct pd_canvas* c, const struct pd_ds_mon* m, int x, int y, int w, int h);

// One open DS save a side (TRADE SAVES has two; the editor uses the first). `ed` is the one lib_dsed_use picked.
struct ds_side {
    bool open;
    struct pd_ds_save save;
    uint8_t* orig; // the file as read or last written
    size_t origLen;
    struct pd_ds_cart* cart;
    struct { const struct pd_library_host* host; char file[512]; } rom;
    char code[5]; // the cart's game code
    struct { int key; bool ok; uint32_t px[32 * 32]; } icons[ICONS];
    int iconNext;
};
static struct ds_side eds[2];
static int edSide;
#define ed (eds[edSide])
// A 3DS or a Game Boy save on this side: its own file answers.
#define CTR(call) do { if (lib_ctred_open()) return lib_ctred_##call; } while (0)
#define OWN(call) do { CTR(call); if (lib_gbed_open()) return lib_gbed_##call; } while (0)
#define OWN_DO(call) do { \
        if (lib_ctred_open()) { lib_ctred_##call; return; } \
        if (lib_gbed_open()) { lib_gbed_##call; return; } \
    } while (0)
static bool own_open(void) { return lib_ctred_open() || lib_gbed_open(); }

void lib_dsed_use(int side) { edSide = side == 1 ? 1 : 0; }
int lib_dsed_using(void) { return edSide; }

static bool is_ds_code(const char* code) {
    static const char* const KNOWN[] = { "IPK", "IPG", "CPU", "ADA", "APA", "IRB", "IRA", "IRE", "IRD" };
    for (size_t i = 0; i < sizeof KNOWN / sizeof *KNOWN; i++)
        if (!strncmp(code, KNOWN[i], 3)) return code[3] && code[3] != 'J' && code[3] != 'K';
    return false;
}

bool lib_dsed_editable(const struct pd_library* l, const struct pd_library_game* g) {
    if (lib_gbed_game(g)) return lib_gbed_editable(g);
    if (lib_ctred_game(g)) return lib_ctred_editable(l, g);
    return l->host && l->host->dsSaves && g->console == PD_CONSOLE_DS && !g->hack && is_ds_code(g->code);
}

void lib_dsed_close(void) {
    OWN_DO(close());
    pd_ds_close(&ed.save);
    pd_ds_cart_close(ed.cart);
    free(ed.orig);
    memset(&ed, 0, sizeof ed);
}

void lib_dsed_close_all(void) {
    for (int i = 1; i >= 0; i--) {
        edSide = i;
        lib_dsed_close();
    }
}

static const char* reopen(void) {
    pd_ds_close(&ed.save);
    return pd_ds_open(&ed.save, ed.orig, ed.origLen);
}

const char* lib_dsed_load(struct pd_library* l, int game) {
    lib_dsed_close();
    if (lib_gbed_game(&l->games[game])) return lib_gbed_load(l, game);
    if (lib_ctred_game(&l->games[game])) return lib_ctred_load(l, game);
    const struct pd_library_host* h = l->host;
    const struct pd_library_game* g = &l->games[game];
    uint8_t* buf = malloc(READ_MAX);
    if (!buf) return "Out of memory.";
    long n = h && h->read_save ? h->read_save(h->ctx, g->file, buf, READ_MAX) : -1;
    if (n <= 0) {
        free(buf);
        return "This game has no save yet.";
    }
    ed.orig = buf;
    ed.origLen = (size_t) n;
    const char* why = reopen();
    if (why) {
        lib_dsed_close();
        return "It isn't a save this editor reads.";
    }
    ed.open = true;
    ed.rom.host = h;
    snprintf(ed.rom.file, sizeof ed.rom.file, "%s", g->file);
    for (int i = 0; i < ICONS; i++) ed.icons[i].key = -1;
    return NULL;
}

static size_t cart_read(void* ctx, uint32_t off, void* buf, size_t len) {
    const struct ds_side* side = ctx;
    long n = side->rom.host->read_rom(side->rom.host->ctx, side->rom.file, (long) off, buf, (long) len);
    return n < 0 ? 0 : (size_t) n;
}

void lib_dsed_cart(struct pd_library* l, int game) {
    if (own_open()) return; // read with its save
    if (!ed.open || ed.cart || !ed.rom.host || !ed.rom.host->read_rom) return;
    ed.cart = pd_ds_cart_open(cart_read, &ed, l->games[game].code);
    snprintf(ed.code, sizeof ed.code, "%s", l->games[game].code);
}

const char* lib_dsed_look_only(void) {
    CTR(look_only());
    return NULL;
}

// --- what the views show ---

int lib_dsed_boxes(void) {
    OWN(boxes());
    return ed.open ? ed.save.l.boxes : 0;
}
int lib_dsed_current_box(void) {
    OWN(current_box());
    int b = ed.open ? pd_ds_current_box(&ed.save) : 0;
    return b >= 0 && b < lib_dsed_boxes() ? b : 0;
}
int lib_dsed_party_count(void) {
    OWN(party_count());
    return ed.open ? pd_ds_party_count(&ed.save) : 0;
}
int lib_dsed_box_count(int box) {
    OWN(box_count(box));
    return ed.open ? pd_ds_box_count(&ed.save, box) : 0;
}

void lib_dsed_box_name(int box, char* out, size_t len) {
    OWN_DO(box_name(box, out, len));
    if (ed.open) pd_ds_box_name(&ed.save, box, out, len);
    else snprintf(out, len, "BOX %d", box + 1);
}

static bool mon_at(int at, struct pd_ds_mon* m) {
    if (!ed.open || at == PD_AT_NONE) return false;
    bool ok = PD_AT_IS_PARTY(at) ? pd_ds_party_mon(&ed.save, PD_AT_PARTY_INDEX(at), m)
                                 : pd_ds_box_mon(&ed.save, at / PD_SAVE_BOX_SLOTS, at % PD_SAVE_BOX_SLOTS, m);
    return ok && !m->empty;
}

// The Pokémon's data from the cart (its form's base stats, its growth): what a box Pokémon needs to join the party, and its
// level. A Rotom or Deoxys form took its plain species' stats into the party until the game worked them out again.
static bool species_data(const struct pd_ds_mon* m, struct pd_ds_species_data* d) {
    return ed.cart && pd_ds_cart_base_form(ed.cart, m->species, m->form, d->base, &d->growth);
}

static int level_of(const struct pd_ds_mon* m, bool party) {
    struct pd_ds_species_data d;
    if (!party && !m->egg && species_data(m, &d)) {
        int lv = pd_ds_level_for(d.growth, m->exp);
        if (lv > 0) return lv;
    }
    return m->level;
}

static const char* species_name(int species, char* buf, size_t len) {
    const char* n = pd_ds_cart_species(ed.cart, species);
    if (n && *n) snprintf(buf, len, "%s", n);
    else snprintf(buf, len, "%s", pd_ds_save_species_name(species));
    return buf;
}

bool lib_dsed_mon(int at, struct lib_ds_view* out) {
    OWN(mon(at, out));
    struct pd_ds_mon m;
    if (!mon_at(at, &m)) return false;
    memset(out, 0, sizeof *out);
    out->egg = m.egg || m.badEgg;
    out->species = m.species;
    out->level = level_of(&m, PD_AT_IS_PARTY(at));
    if (out->egg) snprintf(out->name, sizeof out->name, "%s", pd_tr("EGG"));
    else if (m.nickname[0]) snprintf(out->name, sizeof out->name, "%s", m.nickname);
    else species_name(m.species, out->name, sizeof out->name);
    return true;
}

static const uint32_t* icon_of(int species, bool egg) {
    int key = species | (egg ? 0x10000 : 0);
    for (int i = 0; i < ICONS; i++)
        if (ed.icons[i].key == key) return ed.icons[i].ok ? ed.icons[i].px : NULL;
    int i = ed.iconNext;
    ed.iconNext = (ed.iconNext + 1) % ICONS;
    ed.icons[i].key = key;
    ed.icons[i].ok = pd_ds_cart_icon(ed.cart, species, egg, ed.icons[i].px);
    return ed.icons[i].ok ? ed.icons[i].px : NULL;
}

static void blit(struct pd_canvas* c, const uint32_t* px, int x, int y, int scale, bool faded) {
    for (int r = 0; r < 32; r++)
        for (int col = 0; col < 32; col++) {
            uint32_t v = px[r * 32 + col];
            if (v >> 24 < 0x80) continue; // (a 3DS game's edges are soft)
            uint32_t rgb = v & 0xFFFFFF;
            if (faded) rgb = pd_mix(rgb, PD_LIST_FILL, 150);
            pd_fill(c, x + col * scale, y + r * scale, scale, scale, rgb);
        }
}

static void draw_icon(struct pd_canvas* c, const struct pd_ds_mon* m, int x, int y, int scale, bool faded) {
    const uint32_t* px = icon_of(m->species, m->egg || m->badEgg);
    if (px) blit(c, px, x, y, scale, faded);
    else pd_draw_party_ball(c, x + (32 * scale - 20) / 2, y + (32 * scale - 20) / 2);
}

void lib_dsed_draw_mon(struct pd_canvas* c, int at, int x, int y, bool faded) {
    OWN_DO(draw_mon(c, at, x, y, faded));
    struct pd_ds_mon m;
    if (mon_at(at, &m)) draw_icon(c, &m, x, y, 1, faded);
}

const uint32_t* lib_dsed_icon(int at) {
    CTR(icon(at));
    struct pd_ds_mon m;
    return !lib_gbed_open() && ed.cart && mon_at(at, &m) ? icon_of(m.species, m.egg || m.badEgg) : NULL;
}
void lib_dsed_draw_icon(struct pd_canvas* c, const uint32_t* px, int x, int y) { blit(c, px, x, y, 1, false); }

void lib_dsed_draw_species(struct pd_canvas* c, int species, bool egg, int x, int y, int scale) {
    if (lib_ctred_open()) {
        lib_ctred_draw_species(c, species, egg, x, y, scale);
        return;
    }
    if (lib_gbed_open()) {
        lib_gbed_draw_icon(c, lib_gbed_icon(species, egg), x, y, scale, false);
        return;
    }
    const uint32_t* px = icon_of(species, egg);
    if (px) blit(c, px, x, y, scale, false);
    else pd_draw_party_ball(c, x + (32 * scale - 20) / 2, y + (32 * scale - 20) / 2);
}

// --- edits ---

const char* lib_dsed_move(int from, int to) {
    OWN(move(from, to));
    if (!ed.open || from == to) return NULL;
    struct pd_ds_save* s = &ed.save;
    int count = pd_ds_party_count(s);
    struct pd_ds_mon m;
    if (PD_AT_IS_PARTY(from) && PD_AT_IS_PARTY(to)) {
        int b = PD_AT_PARTY_INDEX(to);
        return pd_ds_party_swap(s, PD_AT_PARTY_INDEX(from), b >= count ? count - 1 : b);
    }
    if (PD_AT_IS_PARTY(from)) {
        int box = to / PD_SAVE_BOX_SLOTS, slot = to % PD_SAVE_BOX_SLOTS;
        if (pd_ds_slot_empty(s, box, slot)) return pd_ds_deposit_at(s, PD_AT_PARTY_INDEX(from), box, slot);
        struct pd_ds_species_data d;
        if (!pd_ds_box_mon(s, box, slot, &m)) return "There's no POKéMON there";
        return pd_ds_live_swap(s, PD_AT_PARTY_INDEX(from), box, slot, species_data(&m, &d) ? &d : NULL);
    }
    int box = from / PD_SAVE_BOX_SLOTS, slot = from % PD_SAVE_BOX_SLOTS;
    if (PD_AT_IS_PARTY(to)) {
        struct pd_ds_species_data d;
        if (!pd_ds_box_mon(s, box, slot, &m)) return "There's no POKéMON there";
        const struct pd_ds_species_data* data = species_data(&m, &d) ? &d : NULL;
        int p = PD_AT_PARTY_INDEX(to);
        if (p >= count) return pd_ds_live_withdraw(s, box, slot, data);
        return pd_ds_live_swap(s, p, box, slot, data);
    }
    return pd_ds_live_move(s, box, slot, to / PD_SAVE_BOX_SLOTS, to % PD_SAVE_BOX_SLOTS);
}

const char* lib_dsed_release(int at) {
    OWN(release(at));
    if (!ed.open) return "no save";
    if (PD_AT_IS_PARTY(at)) return pd_ds_party_release(&ed.save, PD_AT_PARTY_INDEX(at));
    return pd_ds_box_release(&ed.save, at / PD_SAVE_BOX_SLOTS, at % PD_SAVE_BOX_SLOTS);
}

// --- a Pokémon's page ---

const char* lib_dsed_page_editable(int at) {
    OWN(page_editable(at));
    struct pd_ds_mon m;
    if (!mon_at(at, &m)) return "There's no POKéMON there";
    if (m.egg || m.badEgg || !m.checksumOk) return "Eggs and Bad Eggs aren't edited";
    return NULL;
}

// The level the file had (the save as read: ed.orig), found by its personality and trainer: the page never takes a
// Pokémon below it (Gen4Save.levelAsRead). Kept for the last Pokémon asked.
static int level_as_read(const struct pd_ds_mon* m, bool party) {
    enum { SHEDINJA = 292 }; // shares its Ninjask's personality, and only ever was one (SaveMon.sameAs)
    static uint32_t forPid, forOt;
    static bool forShell;
    static int level;
    const bool shell = m->species == SHEDINJA;
    if (forPid == m->pid && forOt == m->otId && forShell == shell && level) return level;
    forPid = m->pid;
    forOt = m->otId;
    forShell = shell;
    level = level_of(m, party);
    static struct pd_ds_save was;
    if (!ed.orig || pd_ds_open(&was, ed.orig, ed.origLen)) return level;
    struct pd_ds_mon o;
    bool found = false;
    for (int i = 0; i < pd_ds_party_count(&was) && !found; i++)
        if (pd_ds_party_mon(&was, i, &o) && o.pid == m->pid && o.otId == m->otId && (o.species == SHEDINJA) == shell) found = true, level = o.level;
    for (int b = 0; b < was.l.boxes && !found; b++)
        for (int k = 0; k < 30 && !found; k++)
            if (pd_ds_box_mon(&was, b, k, &o) && o.pid == m->pid && o.otId == m->otId && (o.species == SHEDINJA) == shell) found = true, level = level_of(&o, false);
    pd_ds_close(&was);
    return level;
}

bool lib_dsed_page(int at, struct lib_ds_page* out) {
    OWN(page(at, out));
    struct pd_ds_mon m;
    if (!mon_at(at, &m) || m.egg || m.badEgg) return false;
    const bool party = PD_AT_IS_PARTY(at);
    out->level = level_of(&m, party);
    out->levelMin = level_as_read(&m, party);
    if (out->levelMin > out->level) out->levelMin = out->level;
    out->friendship = m.friendship;
    out->nature = m.nature;
    out->heldItem = m.heldItem;
    out->own = pd_ds_is_own(&ed.save, &m);
    for (int i = 0; i < 4; i++) out->moves[i] = m.moves[i];
    int ratio = ed.cart ? pd_ds_cart_gender_ratio(ed.cart, m.species) : -1, abilities[2] = { 0, 0 };
    out->gender = ratio == 255 ? 2 : ratio < 0 ? (m.gender & 2 ? 2 : m.gender & 1) : ratio == 254 ? 1 : ratio == 0 ? 0 : (int) (m.pid & 0xFF) < ratio;
    out->bothGenders = ratio > 0 && ratio < 254;
    out->shiny = pd_save_is_shiny(m.pid, m.otId);
    out->ability = m.ability;
    out->otherAbility = 0;
    bool hidden = ed.save.l.gen5 && pd_ds_hidden_ability(&m);
    if (ed.cart && pd_ds_cart_abilities(ed.cart, m.species, abilities) && abilities[1] && !hidden)
        out->otherAbility = m.ability == abilities[0] ? abilities[1] : m.ability == abilities[1] ? abilities[0] : 0;
    memcpy(out->ivs, m.ivs, sizeof out->ivs);
    memcpy(out->evs, m.evs, sizeof out->evs);
    snprintf(out->nickname, sizeof out->nickname, "%s", m.nickname);
    return true;
}

static void page_place(int at, int* box, int* slot) {
    if (PD_AT_IS_PARTY(at)) *box = -1, *slot = PD_AT_PARTY_INDEX(at);
    else *box = at / PD_SAVE_BOX_SLOTS, *slot = at % PD_SAVE_BOX_SLOTS;
}

static const struct pd_ds_species_data* page_data(int at, struct pd_ds_species_data* d) {
    struct pd_ds_mon m;
    return mon_at(at, &m) && species_data(&m, d) ? d : NULL;
}

const char* lib_dsed_set_level(int at, int level) {
    OWN(set_level(at, level));
    struct pd_ds_species_data d;
    int box, slot;
    page_place(at, &box, &slot);
    struct lib_ds_page p;
    if (!lib_dsed_page(at, &p)) return "There's no POKéMON there";
    if (level < p.levelMin) return "It can't go below the level it had.";
    return pd_ds_set_level(&ed.save, box, slot, level, page_data(at, &d));
}

const char* lib_dsed_set_friendship(int at, int value) {
    OWN(set_friendship(at, value));
    struct pd_ds_species_data d;
    int box, slot;
    page_place(at, &box, &slot);
    return pd_ds_set_friendship(&ed.save, box, slot, value, page_data(at, &d));
}

const char* lib_dsed_set_ivs(int at, const int ivs[6]) {
    OWN(set_ivs(at, ivs));
    struct pd_ds_species_data d;
    int box, slot;
    page_place(at, &box, &slot);
    return pd_ds_set_ivs(&ed.save, box, slot, ivs, page_data(at, &d));
}

const char* lib_dsed_set_nature(int at, int nature) {
    CTR(set_nature(at, nature));
    struct pd_ds_species_data d;
    struct pd_ds_mon m;
    int box, slot;
    page_place(at, &box, &slot);
    if (!mon_at(at, &m)) return "There's no POKéMON there";
    return pd_ds_set_nature(&ed.save, box, slot, nature, ed.cart ? pd_ds_cart_gender_ratio(ed.cart, m.species) : -1, page_data(at, &d));
}

int lib_dsed_learnable(int at, uint16_t* out, int max) {
    OWN(learnable(at, out, max));
    struct pd_ds_mon m;
    if (!ed.cart || !mon_at(at, &m)) return 0;
    struct lib_ds_page p;
    if (!lib_dsed_page(at, &p)) return 0;
    return pd_ds_cart_learnable(ed.cart, m.species, p.level, out, max);
}

const char* lib_dsed_move_name(int move) {
    OWN(move_name(move));
    const char* n = ed.cart ? pd_ds_cart_move(ed.cart, move) : NULL;
    return n && n[0] ? n : "?";
}

const char* lib_dsed_set_moves(int at, const int* moves, int count) {
    OWN(set_moves(at, moves, count));
    static uint16_t learn[1024];
    struct pd_ds_species_data d;
    struct pd_ds_mon m;
    int box, slot, pp[4] = { 0 };
    page_place(at, &box, &slot);
    if (!ed.cart || !mon_at(at, &m)) return "There's no POKéMON there";
    for (int i = 0; i < count && i < 4; i++) pp[i] = pd_ds_cart_move_pp(ed.cart, moves[i]);
    int n = lib_dsed_learnable(at, learn, 1024);
    return pd_ds_set_moves(&ed.save, box, slot, moves, count, learn, n, pp, page_data(at, &d));
}

const char* lib_dsed_ability_name(int ability) {
    CTR(ability_name(ability));
    const char* n = ed.cart ? pd_ds_cart_ability(ed.cart, ability) : NULL;
    return n && n[0] ? n : "?";
}

const char* lib_dsed_flip(int at, bool gender, bool shiny, bool ability) {
    CTR(flip(at, gender, shiny, ability));
    if (lib_gbed_open()) return lib_gbed_flip(at, gender, shiny);
    struct pd_ds_species_data d;
    struct pd_ds_mon m;
    struct lib_ds_page p;
    int box, slot, abilities[2] = { 0, 0 };
    page_place(at, &box, &slot);
    if (!ed.cart || !mon_at(at, &m) || !lib_dsed_page(at, &p)) return "There's no POKéMON there";
    pd_ds_cart_abilities(ed.cart, m.species, abilities);
    int num = -1;
    if (ability) {
        if (!p.otherAbility) return "No Pokémon like that can exist";
        num = p.otherAbility == abilities[0] ? 0 : 1;
    }
    return pd_ds_reroll(&ed.save, box, slot, -1, shiny ? !p.shiny : -1, gender ? (p.gender == 1 ? 0 : 1) : -1, num,
                        pd_ds_cart_gender_ratio(ed.cart, m.species), abilities, page_data(at, &d));
}

const char* lib_dsed_reroll(int at, int nature, int shiny, int gender, int ability) {
    OWN(reroll(at, nature, shiny, gender, ability));
    struct pd_ds_species_data d;
    struct pd_ds_mon m;
    int box, slot, abilities[2] = { 0, 0 };
    page_place(at, &box, &slot);
    if (!ed.cart || !mon_at(at, &m)) return "There's no POKéMON there";
    pd_ds_cart_abilities(ed.cart, m.species, abilities);
    return pd_ds_reroll(&ed.save, box, slot, nature, shiny, gender, ability, pd_ds_cart_gender_ratio(ed.cart, m.species), abilities,
                        page_data(at, &d));
}

const char* lib_dsed_item_own(int item) {
    OWN(item_own(item));
    const char* n = pd_ds_cart_item(ed.cart, item);
    return n && *n ? n : NULL;
}

void* lib_dsed_keep(void) {
    OWN(keep());
    return pd_ds_keep(&ed.save);
}
void lib_dsed_restore(void* kept, bool put) {
    OWN_DO(restore(kept, put));
    pd_ds_restore(&ed.save, kept, put);
}

bool lib_dsed_set_mon(int at, struct pd_set_mon* out) {
    OWN(set_mon(at, out));
    struct pd_ds_mon m;
    if (!ed.cart || !mon_at(at, &m)) return false;
    memset(out, 0, sizeof *out);
    const bool gen5 = ed.save.l.gen5, party = PD_AT_IS_PARTY(at);
    out->gen = gen5 ? 5 : 4;
    out->badEgg = m.badEgg;
    out->egg = m.egg && !m.badEgg;
    if (out->egg || out->badEgg || m.species < 1 || m.species > (gen5 ? 649 : 493)) return true;
    out->species = m.species;
    out->form = m.form;
    species_name(m.species, out->speciesOwn, sizeof out->speciesOwn);
    snprintf(out->nickname, sizeof out->nickname, "%s", m.nickname);
    out->own = pd_ds_is_own(&ed.save, &m);
    out->genderRatio = pd_ds_cart_gender_ratio(ed.cart, m.species);
    out->gender = m.gender & 2 ? 2 : m.gender & 1;
    out->item = m.heldItem;
    snprintf(out->itemOwn, sizeof out->itemOwn, "%s", m.heldItem ? pd_ds_cart_item(ed.cart, m.heldItem) : "");
    out->mail = lib_dsed_is_mail(m.heldItem);
    out->ability = m.ability;
    snprintf(out->abilityOwn, sizeof out->abilityOwn, "%s", pd_ds_cart_ability(ed.cart, m.ability));
    if (!pd_ds_cart_abilities(ed.cart, m.species, out->abilities)) out->abilities[0] = out->abilities[1] = 0;
    for (int i = 0; i < 2; i++)
        if (out->abilities[i]) snprintf(out->abilitiesOwn[i], sizeof out->abilitiesOwn[i], "%s", pd_ds_cart_ability(ed.cart, out->abilities[i]));
    if (gen5 && pd_ds_hidden_ability(&m)) out->hiddenAbility = pd_ds_cart_hidden_ability(ed.cart, m.species);
    struct pd_ds_species_data d;
    out->level = level_of(&m, party);
    out->levelMin = level_as_read(&m, party);
    out->exp = m.exp;
    out->expMax = species_data(&m, &d) ? pd_ds_exp_for(d.growth, 100) : UINT32_MAX;
    out->shiny = pd_save_is_shiny(m.pid, m.otId);
    out->friendship = m.friendship;
    out->nature = m.nature;
    memcpy(out->ivs, m.ivs, sizeof out->ivs);
    memcpy(out->evs, m.evs, sizeof out->evs);
    static uint16_t learn[1024];
    const int learns = pd_ds_cart_learnable(ed.cart, m.species, out->level, learn, 1024);
    uint16_t egg[128];
    const int eggs = pd_ds_cart_egg_moves(ed.cart, m.species, egg, 128);
    out->eggMovesKnown = eggs >= 0;
    for (int i = 0; i < 4; i++) {
        const int mv = m.moves[i], pp = mv ? pd_ds_cart_move_pp(ed.cart, mv) : 0;
        if (!mv) continue;
        out->moves[i] = mv;
        out->pp[i] = m.pp[i];
        out->ppMost[i] = pp + pp * ((m.ppBonuses >> (i * 2)) & 3) / 5;
        snprintf(out->moveOwn[i], sizeof out->moveOwn[i], "%s", pd_ds_cart_move(ed.cart, mv));
        for (int k = 0; k < learns; k++) out->learns[i] |= learn[k] == mv;
        for (int k = 0; k < eggs; k++) out->hatches[i] |= egg[k] == mv;
    }
    out->metLevel = m.metLevel;
    out->origin = m.logical[64 + 0x17];
    out->personality = m.pid;
    return true;
}

const char* lib_dsed_set_nickname(int at, const char* utf8) {
    OWN(set_nickname(at, utf8));
    struct pd_ds_species_data d;
    struct pd_ds_mon m;
    int box, slot;
    char name[32];
    page_place(at, &box, &slot);
    if (!mon_at(at, &m)) return "There's no POKéMON there";
    return pd_ds_set_nickname(&ed.save, box, slot, utf8, species_name(m.species, name, sizeof name), page_data(at, &d));
}

bool lib_dsed_is_mail(int item) {
    OWN(is_mail(item));
    return item >= 137 && item <= 148;
}

int lib_dsed_holdable(uint16_t* items, int max) {
    OWN(holdable(items, max));
    if (!ed.open) return 0;
    int kinds[8], pockets = pd_ds_bag_pockets(&ed.save, kinds), n = 0;
    static int have[PD_DS_BAG_MAX_SLOTS], counts[PD_DS_BAG_MAX_SLOTS];
    for (int p = 0; p < pockets; p++) {
        if (kinds[p] == PD_DSB_KEY || kinds[p] == PD_DSB_MAIL) continue;
        int k = pd_ds_bag_stacks(&ed.save, kinds[p], have, counts, PD_DS_BAG_MAX_SLOTS);
        for (int i = 0; i < k && n < max; i++) {
            int item = have[i];
            if (lib_dsed_is_mail(item) || (item >= 420 && item <= (ed.save.l.gen5 ? 425 : 427))) continue;
            bool dup = false;
            for (int j = 0; j < n && !dup; j++) dup = items[j] == item;
            if (!dup) items[n++] = (uint16_t) item;
        }
    }
    return n;
}

// The bag pocket an item goes into, by the cart's filing (Gen 5's five pockets mapped to the bag's), -1 unknown.
static int bag_kind_of(int item) { return pd_ds_bag_kind_of(&ed.save, ed.cart ? pd_ds_cart_item_pocket(ed.cart, item) : -1); }

const char* lib_dsed_set_item(int at, int item) {
    OWN(set_item(at, item));
    struct pd_ds_species_data d;
    struct pd_ds_mon m;
    int box, slot;
    page_place(at, &box, &slot);
    if (!mon_at(at, &m)) return "There's no POKéMON there";
    int itemKind = item ? bag_kind_of(item) : 0, heldKind = m.heldItem ? bag_kind_of(m.heldItem) : 0;
    if (itemKind < 0 || heldKind < 0) return "That item's pocket can't be read here";
    return pd_ds_set_held_item(&ed.save, box, slot, item, itemKind, heldKind, page_data(at, &d));
}

const char* lib_dsed_set_evs(int at, const int evs[6]) {
    OWN(set_evs(at, evs));
    struct pd_ds_species_data d;
    int box, slot;
    page_place(at, &box, &slot);
    return pd_ds_set_evs(&ed.save, box, slot, evs, page_data(at, &d));
}

// --- the bag ---

static int pocket_kind(int p) {
    int kinds[8], n = ed.open ? pd_ds_bag_pockets(&ed.save, kinds) : 0;
    return p >= 0 && p < n ? kinds[p] : -1;
}

int lib_dsed_pockets(void) {
    OWN(pockets());
    int kinds[8];
    return ed.open ? pd_ds_bag_pockets(&ed.save, kinds) : 0;
}

const char* lib_dsed_pocket_name(int p) {
    OWN(pocket_name(p));
    static const char* const NAMES[8] = { "ITEMS", "MEDICINE", "POKé BALLS", "TMs & HMs", "BERRIES", "MAIL", "BATTLE ITEMS", "KEY ITEMS" };
    int k = pocket_kind(p);
    return k >= 0 ? NAMES[k] : "";
}

int lib_dsed_stacks(int p, int* items, int* counts, int max) {
    OWN(stacks(p, items, counts, max));
    int k = pocket_kind(p);
    return k >= 0 ? pd_ds_bag_stacks(&ed.save, k, items, counts, max) : 0;
}

int lib_dsed_stack_most(int p, int item) {
    OWN(stack_most(p, item));
    int k = pocket_kind(p);
    return k >= 0 ? pd_ds_bag_most(&ed.save, k, item) : 0;
}

const struct lib_ds_traits* lib_dsed_traits(void) {
    static const struct lib_ds_traits DS = { false, 30, 31, 255, 510, true, true, true, true, true, true, true, false, 0, 0, 0 };
    OWN(traits());
    return &DS;
}

const char* lib_dsed_stays(int p, int item) {
    OWN(stays(p, item));
    if (lib_dsed_stack_most(p, item)) return NULL;
    return pocket_kind(p) == PD_DSB_KEY ? "Key items come from the story and stay."
         : item >= 420 && item <= 427 ? "HMs are handed out once and stay." : "A TM is one of each in this game.";
}

const char* lib_dsed_set_count(int p, int index, int count) {
    OWN(set_count(p, index, count));
    int k = pocket_kind(p);
    return k >= 0 ? pd_ds_bag_set(&ed.save, k, index, count) : "no such pocket";
}

int lib_dsed_addable(int p, uint16_t* items, int max) {
    OWN(addable(p, items, max));
    int k = pocket_kind(p), n = 0;
    if (k < 0 || k == PD_DSB_KEY || !ed.cart) return 0;
    // Gen 5 files its items in five pockets: items, medicine, TMs / HMs, berries, key items.
    static const int GEN5_KIND[5] = { PD_DSB_ITEMS, PD_DSB_MEDICINE, PD_DSB_TMHM, PD_DSB_BERRIES, PD_DSB_KEY };
    static int have[PD_DS_BAG_MAX_SLOTS], counts[PD_DS_BAG_MAX_SLOTS];
    int held = pd_ds_bag_stacks(&ed.save, k, have, counts, PD_DS_BAG_MAX_SLOTS);
    for (int item = 1; item < 700 && n < max; item++) {
        int cp = pd_ds_cart_item_pocket(ed.cart, item);
        if (cp < 0 || (ed.save.l.gen5 ? (cp > 4 || GEN5_KIND[cp] != k) : cp != k)) continue;
        if (!pd_ds_bag_add_most(&ed.save, k, item)) continue;
        const char* name = pd_ds_cart_item(ed.cart, item);
        if (!name || !*name) continue;
        bool in = false;
        for (int i = 0; i < held && !in; i++) in = have[i] == item;
        if (!in) items[n++] = (uint16_t) item;
    }
    return n;
}

int lib_dsed_add_most(int p, int item) {
    OWN(stack_most(p, item));
    int k = pocket_kind(p);
    return k >= 0 ? pd_ds_bag_add_most(&ed.save, k, item) : 0;
}

const char* lib_dsed_add(int p, int item, int count) {
    OWN(add(p, item, count));
    int k = pocket_kind(p);
    return k >= 0 ? pd_ds_bag_add(&ed.save, k, item, count) : "no such pocket";
}

bool lib_dsed_pocket_full(int p) {
    OWN(pocket_full(p));
    int k = pocket_kind(p);
    if (k < 0) return true;
    static int items[PD_DS_BAG_MAX_SLOTS], counts[PD_DS_BAG_MAX_SLOTS];
    return pd_ds_bag_stacks(&ed.save, k, items, counts, PD_DS_BAG_MAX_SLOTS) >= pd_ds_bag_slots(&ed.save, k);
}

const char* lib_dsed_item_name(int item, char* buf, size_t len) {
    OWN(item_name(item, buf, len));
    const char* n = pd_ds_cart_item(ed.cart, item);
    if (n && *n) snprintf(buf, len, "%s", n);
    else snprintf(buf, len, pd_tr("ITEM %d"), item);
    return buf;
}

void lib_dsed_draw_bag_top(struct pd_canvas* c, int p, int row, const char* hint) {
    OWN_DO(draw_bag_top(c, p, row, hint));
    if (!ed.open) return;
    static int items[PD_DS_BAG_MAX_SLOTS], counts[PD_DS_BAG_MAX_SLOTS];
    int n = lib_dsed_stacks(p, items, counts, PD_DS_BAG_MAX_SLOTS);
    struct lib_area a, b;
    lib_top_split(&a, &b);
    int x = a.x, w = a.w;
    int f = pd_title_box(c, x, a.y, w, a.h, PD_TITLE_FILL);
    int lx = x + f + 6, ty = TOP_M + f + 4, cw = w - 2 * f - 12;
    pd_text(c, lx, ty, pd_tr(lib_dsed_pocket_name(p)), PD_MUTED, PD_MUTED_SHADOW);
    char text[64], name[40];
    if (row < 0 || row >= n) {
        pd_text_fit(c, lx, ty + 24, cw, pd_tr("This pocket is empty."), PD_LABEL, PD_LABEL_SHADOW);
    } else {
        int most = lib_dsed_stack_most(p, items[row]);
        pd_text_fit(c, lx, ty + 24, cw, lib_dsed_item_name(items[row], name, sizeof name), PD_LABEL, PD_LABEL_SHADOW);
        if (pocket_kind(p) != PD_DSB_KEY) {
            if (most) snprintf(text, sizeof text, pd_tr("x%d  (a stack holds %d)"), counts[row], most);
            else snprintf(text, sizeof text, "x%d", counts[row]);
            pd_text_fit(c, lx, ty + 42, cw, text, PD_VALUE, PD_VALUE_SHADOW);
        }
        if (!most)
            pd_text_wrap(c, lx, ty + 70, cw, 16, 3,
                         pocket_kind(p) == PD_DSB_KEY ? pd_tr("Key items stay: the story needs them.")
                         : items[row] >= 420 && items[row] <= 427 ? pd_tr("HMs are handed out once and stay.")
                                                                   : pd_tr("A TM is one of each in this game."),
                         PD_MUTED, PD_MUTED_SHADOW);
    }
    if (b.w > 0) stats_window(c, NULL, b.x, b.y, b.w, b.h);
    lib_hint_bar(c, hint);
}

long lib_dsed_money(void) {
    OWN(money());
    return ed.open ? pd_ds_money(&ed.save) : 0;
}
const char* lib_dsed_set_money(long money) {
    OWN(set_money(money));
    return ed.open ? pd_ds_set_money(&ed.save, money) : "no save";
}

const char* lib_dsed_rename_box(int box, const char* utf8) {
    OWN(rename_box(box, utf8));
    return ed.open ? pd_ds_rename_box(&ed.save, box, utf8) : "no save";
}

void lib_dsed_sort_box(int box, int by) {
    OWN_DO(sort_box(box, by));
    if (ed.open) pd_ds_sort_box(&ed.save, box, by);
}

void lib_dsed_dex(int* seen, int* caught, int* total) {
    OWN_DO(dex(seen, caught, total));
    *seen = *caught = *total = 0;
    if (ed.open) pd_ds_dex_counts(&ed.save, seen, caught, total);
}

// The cart's regional Pokédex, 1 per species in it (read once per editor's cart); NULL when it can't be read.
static const uint8_t* regional_list(void) {
    static uint8_t in[650];
    static const struct pd_ds_cart* readFor;
    static bool ok;
    if (!ed.cart) return NULL;
    if (readFor != ed.cart) {
        readFor = ed.cart;
        ok = pd_ds_cart_regional(ed.cart, 1) != -2;
        for (int sp = 1; sp < 650; sp++) in[sp] = ok && pd_ds_cart_regional(ed.cart, sp) >= 0;
    }
    return ok ? in : NULL;
}

bool lib_dsed_dex_listed(int* seen, int* caught, int* total) {
    if (own_open()) {
        lib_dsed_dex(seen, caught, total);
        return true;
    }
    *seen = *caught = *total = 0;
    if (!ed.open) return false;
    const bool national = pd_ds_national_dex(&ed.save);
    const uint8_t* regional = national ? NULL : regional_list();
    const int last = ed.save.l.gen5 ? 649 : 493;
    for (int sp = 1; sp <= last; sp++) {
        if (regional && !regional[sp]) continue;
        bool s, c;
        pd_ds_dex_has(&ed.save, sp, &s, &c);
        *total += 1;
        *seen += s;
        *caught += c;
    }
    return national || !regional;
}

void lib_dsed_mark_all(bool caught) {
    OWN_DO(mark_all(caught));
    if (!ed.open) return;
    static uint8_t ratio[650];
    for (int sp = 1; sp < 650; sp++) {
        int r = ed.cart ? pd_ds_cart_gender_ratio(ed.cart, sp) : -1;
        ratio[sp] = (uint8_t) (r < 0 ? 127 : r);
    }
    pd_ds_mark_all_dex(&ed.save, caught, ratio, regional_list());
}

int lib_dsed_register_owned(void) {
    OWN(register_owned());
    return ed.open ? pd_ds_register_owned(&ed.save) : 0;
}

bool lib_dsed_changed(void) {
    OWN(changed());
    return ed.open && ed.save.dirty;
}

void lib_dsed_revert(void) {
    OWN_DO(revert());
    if (ed.open) reopen();
}

const char* lib_dsed_build(uint8_t** out, size_t* len) {
    OWN(build(out, len));
    if (!ed.open) return "no save";
    return pd_ds_build(&ed.save, out, len);
}

void lib_dsed_written(const uint8_t* bytes, size_t len) {
    OWN_DO(written(bytes, len));
    uint8_t* copy = malloc(len);
    if (!copy) return;
    memcpy(copy, bytes, len);
    free(ed.orig);
    ed.orig = copy;
    ed.origLen = len;
    reopen();
}

// --- the top screen ---

static void money_text(long v, char* buf, size_t len) {
    char n[24];
    pd_ui_format_money(v, n, sizeof n);
    snprintf(buf, len, "$%s", n);
}

// The Pokémon: its icon at twice its size, who it is, its nature, item and moves, then IVs / EVs and its OT.
static void mon_window(struct pd_canvas* c, const struct pd_ds_mon* m, bool party, int x, int y, int w, int h, const char* heading) {
    int f = pd_title_box(c, x, y, w, h, PD_TITLE_FILL);
    if (heading) pd_text_fit(c, x + f + 6, y + f + 2, w - 2 * f - 12, pd_tr(heading), PD_MUTED, PD_MUTED_SHADOW);
    int top = y + f + (heading ? 20 : 4);
    if (!m) {
        pd_text_fit(c, x + f + 6, top + 4, w - 2 * f - 12, pd_tr("An empty place."), PD_LABEL, PD_LABEL_SHADOW);
        return;
    }
    int well = 70;
    pd_round_rect(c, x + f + 4, top, well, well, 4, PD_LIST_FILL);
    draw_icon(c, m, x + f + 4 + 3, top - 1, 2, false);
    int tx = x + f + well + 10, tw = x + w - f - 6 - tx;
    char text[64], name[32];
    bool egg = m->egg || m->badEgg;
    pd_text_fit(c, tx, top, tw, egg ? pd_tr("EGG") : m->nickname[0] ? m->nickname : species_name(m->species, name, sizeof name), PD_LABEL,
                PD_LABEL_SHADOW);
    if (egg) snprintf(text, sizeof text, "%s", pd_tr("EGG"));
    else snprintf(text, sizeof text, "Lv%d  %s", level_of(m, party), species_name(m->species, name, sizeof name));
    pd_text_fit(c, tx, top + 18, tw, text, PD_VALUE, PD_VALUE_SHADOW);
    if (egg) return;
    const char* nature = m->nature >= 0 && m->nature < pd_nature_names_count ? pd_nature_names[m->nature] : "";
    snprintf(text, sizeof text, "%s%s", nature, pd_ds_shiny(m) ? "  SHINY" : "");
    pd_text_fit(c, tx, top + 36, tw, text, PD_LABEL, PD_LABEL_SHADOW);
    const char* item = m->heldItem ? pd_ds_cart_item(ed.cart, m->heldItem) : "";
    if (m->heldItem && !*item) snprintf(name, sizeof name, "#%d", m->heldItem);
    else snprintf(name, sizeof name, "%s", m->heldItem ? item : pd_tr("NONE"));
    snprintf(text, sizeof text, pd_tr("ITEM  %s"), name);
    pd_text_fit(c, tx, top + 54, tw, text, PD_MUTED, PD_MUTED_SHADOW);
    int my = top + well + 6, cw = (w - 2 * f - 12) / 2;
    for (int i = 0; i < 4; i++) {
        if (!m->moves[i]) continue;
        int ry = my + (i / 2) * 18;
        if (ry + 16 > y + h - f) break;
        const char* mv = pd_ds_cart_move(ed.cart, m->moves[i]);
        if (!*mv) snprintf(name, sizeof name, "#%d", m->moves[i]);
        pd_text_fit(c, x + f + 6 + (i % 2) * cw, ry, cw - 4, *mv ? mv : name, PD_LABEL, PD_LABEL_SHADOW);
    }
}

static void stats_window(struct pd_canvas* c, const struct pd_ds_mon* m, int x, int y, int w, int h) {
    int f = pd_list_box(c, x, y, w, h);
    int lx = x + f + 6, ty = y + f + 4, cw = w - 2 * f - 12;
    if (!m || m->egg || m->badEgg) {
        char name[24], text[40];
        pd_ds_trainer_name(&ed.save, name, sizeof name);
        pd_text(c, lx, ty, pd_tr("PLAYER"), PD_LABEL, PD_LABEL_SHADOW);
        pd_text_fit(c, lx, ty + 16, cw, name, PD_VALUE, PD_VALUE_SHADOW);
        pd_text(c, lx, ty + 38, pd_tr("MONEY"), PD_LABEL, PD_LABEL_SHADOW);
        money_text(pd_ds_money(&ed.save), text, sizeof text);
        pd_text_fit(c, lx, ty + 54, cw, text, PD_VALUE, PD_VALUE_SHADOW);
        if (ed.save.dirty) pd_text_fit(c, lx, ty + 84, cw, pd_tr("Not saved yet"), PD_MUTED, PD_MUTED_SHADOW);
        return;
    }
    static const char* const SHORT[6] = { "HP", "ATK", "DEF", "SPD", "SP.A", "SP.D" };
    // pd_ds_mon keeps the stats in the games' order (HP, Attack, Defense, Speed, Sp. Atk, Sp. Def).
    int up = m->nature / 5 + 1, down = m->nature % 5 + 1;
    pd_text_right(c, lx + cw - 34, ty, pd_tr("IV"), PD_MUTED, PD_MUTED_SHADOW);
    pd_text_right(c, lx + cw, ty, pd_tr("EV"), PD_MUTED, PD_MUTED_SHADOW);
    for (int i = 0; i < 6; i++) {
        int ry = ty + 18 + i * 17;
        uint32_t lc = up != down && i == up ? PD_VALUE : up != down && i == down ? 0x3060D0 : PD_LABEL;
        pd_text(c, lx, ry, SHORT[i], lc, PD_LABEL_SHADOW);
        char v[16];
        snprintf(v, sizeof v, "%d", m->ivs[i]);
        pd_text_right(c, lx + cw - 34, ry, v, m->ivs[i] == 31 ? PD_VALUE : PD_LABEL, m->ivs[i] == 31 ? PD_VALUE_SHADOW : PD_LABEL_SHADOW);
        snprintf(v, sizeof v, "%d", m->evs[i]);
        pd_text_right(c, lx + cw, ry, v, PD_LABEL, PD_LABEL_SHADOW);
    }
    char text[48];
    snprintf(text, sizeof text, "OT %s", m->otName);
    pd_text_fit(c, lx, ty + 18 + 6 * 17 + 6, cw, text, PD_MUTED, PD_MUTED_SHADOW);
    snprintf(text, sizeof text, "IDNo. %05d", m->otTid);
    pd_text_fit(c, lx, ty + 18 + 6 * 17 + 24, cw, text, PD_MUTED, PD_MUTED_SHADOW);
}

static void trainer_window(struct pd_canvas* c) {
    int x = TOP_M, w = TOP_W - 2 * TOP_M, h = TOP_BODY_END - TOP_M;
    int f = pd_title_box(c, x, TOP_M, w, h, PD_TITLE_FILL);
    int lx = x + f + 8, ty = TOP_M + f + 6, vx = lx + 140;
    char name[24], text[64];
    pd_ds_trainer_name(&ed.save, name, sizeof name);
    pd_text(c, lx, ty, name, PD_VALUE, PD_VALUE_SHADOW);
    snprintf(text, sizeof text, "IDNo. %05d", pd_ds_trainer_id(&ed.save));
    pd_text_right(c, x + w - f - 8, ty, text, PD_LABEL, PD_LABEL_SHADOW);
    int pc = 0;
    for (int b = 0; b < ed.save.l.boxes; b++) pc += pd_ds_box_count(&ed.save, b);
    struct { const char* label; char value[40]; } lines[4];
    lines[0].label = "MONEY";
    money_text(pd_ds_money(&ed.save), lines[0].value, sizeof lines[0].value);
    lines[1].label = "PARTY";
    snprintf(lines[1].value, sizeof lines[1].value, "%d/6", pd_ds_party_count(&ed.save));
    lines[2].label = "PC";
    snprintf(lines[2].value, sizeof lines[2].value, "%d/%d", pc, ed.save.l.boxes * 30);
    lines[3].label = "POKéDEX";
    int seen, caught, total;
    pd_ds_dex_counts(&ed.save, &seen, &caught, &total);
    snprintf(lines[3].value, sizeof lines[3].value, pd_tr("%s, %d SEEN, %d CAUGHT"), pd_tr(pd_ds_national_dex(&ed.save) ? "NATIONAL" : "REGIONAL"), seen, caught);
    for (int i = 0; i < 4; i++) {
        int ry = ty + 30 + i * 22;
        pd_text(c, lx, ry, pd_tr(lines[i].label), PD_LABEL, PD_LABEL_SHADOW);
        pd_text_fit(c, vx, ry, x + w - f - 8 - vx, pd_tr(lines[i].value), PD_VALUE, PD_VALUE_SHADOW);
    }
    if (ed.save.dirty) pd_text(c, lx, ty + 30 + 4 * 22 + 4, pd_tr("Not saved yet"), PD_MUTED, PD_MUTED_SHADOW);
}

void lib_dsed_draw_top(struct pd_canvas* c, int at, bool trainer, const char* hint) {
    OWN_DO(draw_top(c, at, trainer, hint));
    if (!ed.open) return;
    if (trainer) {
        trainer_window(c);
    } else {
        struct pd_ds_mon m;
        bool has = mon_at(at, &m);
        struct lib_area a, b;
        lib_top_split(&a, &b);
        mon_window(c, has ? &m : NULL, PD_AT_IS_PARTY(at), a.x, a.y, a.w, a.h, NULL);
        if (b.w > 0) stats_window(c, has ? &m : NULL, b.x, b.y, b.w, b.h);
    }
    lib_hint_bar(c, hint);
}

// --- TRADE SAVES between two DS saves (Gen4Trade / Gen5Trade) ---

bool lib_dsed_can_link(void) {
    if (lib_gbed_both() || lib_ctred_both()) return true;
    return eds[0].open && eds[1].open && eds[0].save.l.gen5 == eds[1].save.l.gen5;
}

static bool side_mon(struct ds_side* d, int at, struct pd_ds_mon* m) {
    int box, slot;
    page_place(at, &box, &slot);
    bool ok = box < 0 ? pd_ds_party_mon(&d->save, slot, m) : pd_ds_box_mon(&d->save, box, slot, m);
    return ok && !m->empty;
}

// What [m] from the other side becomes in [to] (Gen4Trade.arrive's values), [partner] the species coming back (Gen 5's
// trade-for-a-species evolutions). [evolve] false: it lands as it is.
static int arrival(struct ds_side* to, const struct pd_ds_mon* m, int partner, bool evolve, struct pd_ds_arrival* out) {
    memset(out, 0, sizeof *out);
    out->genderRatio = -1;
    bool used = false;
    int into = evolve && !m->egg && to->cart ? pd_ds_cart_trade_evolution(to->cart, m->species, m->heldItem, partner, &used) : 0;
    int lands = into ? into : m->species;
    if (into) {
        static char name[32];
        out->into = into;
        out->itemUsed = used;
        out->genderRatio = pd_ds_cart_gender_ratio(to->cart, into);
        snprintf(name, sizeof name, "%s", pd_ds_cart_species(to->cart, into));
        out->name = name;
        // The evolved one keeps its ability's slot (Gen4GameData / Gen5GameData.evolvedAbility); a hidden one stays hidden.
        int now[2] = { 0, 0 }, was[2] = { 0, 0 };
        pd_ds_cart_abilities(to->cart, into, now);
        pd_ds_cart_abilities(to->cart, m->species, was);
        bool hidden = to->save.l.gen5 && pd_ds_hidden_ability(m);
        if (hidden) out->ability = pd_ds_cart_hidden_ability(to->cart, into);
        else if (now[1]) out->ability = now[to->save.l.gen5 ? (m->pid >> 16) & 1 : m->pid & 1];
        else out->ability = now[0];
    }
    if (to->cart && pd_ds_cart_base(to->cart, lands, out->data.base, &out->data.growth)) out->hasData = true;
    return into;
}

// Why [m] can't go to [to] by what that game has (Gen4Trade / Gen5Trade.blocker), NULL when it can.
static const char* game_blocker(struct ds_side* to, const struct pd_ds_mon* m) {
    if (m->heldItem && to->cart && pd_ds_cart_item_pocket(to->cart, m->heldItem) < 0) return "The other game doesn't have the item it holds";
    bool dp = to->save.l.kind == PD_DS_DP;
    if (dp && m->form != 0 && (m->species == 479 || m->species == 492)) return "The other game doesn't have this form";
    return NULL;
}

const char* lib_dsed_trade_check(int atA, int atB, int* intoA, int* intoB) {
    if (lib_gbed_both()) return lib_gbed_trade_check(atA, atB, intoA, intoB);
    if (lib_ctred_both()) return lib_ctred_trade_check(atA, atB, intoA, intoB);
    *intoA = *intoB = 0;
    if (!lib_dsed_can_link()) return "These games can't link";
    struct pd_ds_mon ma, mb;
    bool hasA = side_mon(&eds[0], atA, &ma), hasB = side_mon(&eds[1], atB, &mb);
    if (!hasA && !hasB) return "Both places are empty.";
    const char* why = hasA ? game_blocker(&eds[1], &ma) : NULL;
    if (!why && hasB) why = game_blocker(&eds[0], &mb);
    if (why) return why;
    struct pd_ds_arrival ar;
    if (hasA) *intoB = arrival(&eds[1], &ma, hasB ? mb.species : 0, true, &ar);
    if (hasB) *intoA = arrival(&eds[0], &mb, hasA ? ma.species : 0, true, &ar);
    return NULL;
}

const char* lib_dsed_trade(int atA, int atB, bool evolve) {
    if (lib_gbed_both()) return lib_gbed_trade(atA, atB, evolve);
    if (lib_ctred_both()) return lib_ctred_trade(atA, atB, evolve);
    int intoA, intoB;
    const char* why = lib_dsed_trade_check(atA, atB, &intoA, &intoB);
    if (why) return why;
    struct pd_ds_mon ma, mb;
    bool hasA = side_mon(&eds[0], atA, &ma), hasB = side_mon(&eds[1], atB, &mb);
    struct pd_ds_arrival toA, toB;
    if (hasA) arrival(&eds[1], &ma, hasB ? mb.species : 0, evolve, &toB);
    if (hasB) arrival(&eds[0], &mb, hasA ? ma.species : 0, evolve, &toA);
    int boxA, slotA, boxB, slotB;
    page_place(atA, &boxA, &slotA);
    page_place(atB, &boxB, &slotB);
    // An empty party place past the last: the party's end.
    if (boxA < 0 && slotA > pd_ds_party_count(&eds[0].save)) slotA = pd_ds_party_count(&eds[0].save);
    if (boxB < 0 && slotB > pd_ds_party_count(&eds[1].save)) slotB = pd_ds_party_count(&eds[1].save);
    return pd_ds_trade(&eds[0].save, boxA, slotA, &eds[1].save, boxB, slotB, hasB ? &toA : NULL, hasA ? &toB : NULL);
}

const char* lib_dsed_species_text(int species) {
    OWN(species_text(species));
    static char buf[32];
    return species_name(species, buf, sizeof buf);
}

void lib_dsed_draw_trade_side(struct pd_canvas* c, int side, int at, int x, int y, int w, int h, const char* heading) {
    lib_dsed_use(side);
    OWN_DO(draw_trade_side(c, at, x, y, w, h, heading));
    struct pd_ds_mon m;
    bool has = ed.open && at != PD_AT_NONE && mon_at(at, &m);
    mon_window(c, has ? &m : NULL, PD_AT_IS_PARTY(at), x, y, w, h, heading);
}

// TRADE AND BACK (TradeBack.run): the Pokémon at [home]'s [at] goes to the other save's first free PC place, evolves
// there, and comes straight back to its place (a party one steps back to where it was). Every check is made first, so
// either both legs happen or neither. [into] what it became.
const char* lib_dsed_trade_back_check(int home, int at, int* into) {
    if (lib_gbed_both()) return lib_gbed_trade_back_check(home, at, into);
    if (lib_ctred_both()) return lib_ctred_trade_back_check(home, at, into);
    *into = 0;
    if (!lib_dsed_can_link()) return "These games can't link";
    struct ds_side *h = &eds[home ? 1 : 0], *p = &eds[home ? 0 : 1];
    struct pd_ds_mon m;
    if (!side_mon(h, at, &m)) return "There's no POKéMON there";
    if (m.badEgg || !m.checksumOk) return "A Bad Egg can't be traded";
    const char* why = game_blocker(p, &m);
    if (why) return why;
    struct pd_ds_arrival ar;
    *into = arrival(p, &m, 0, true, &ar);
    if (!*into) return "It wouldn't evolve in the other game";
    if (PD_AT_IS_PARTY(at) && !ar.hasData) return "Its stats can't be worked out here";
    for (int b = 0; b < p->save.l.boxes; b++)
        for (int sl = 0; sl < 30; sl++)
            if (pd_ds_slot_empty(&p->save, b, sl)) return NULL;
    return "The other game's PC is full";
}

const char* lib_dsed_trade_back(int home, int at, int* into) {
    if (lib_gbed_both()) return lib_gbed_trade_back(home, at, into);
    if (lib_ctred_both()) return lib_ctred_trade_back(home, at, into);
    const char* why = lib_dsed_trade_back_check(home, at, into);
    if (why) return why;
    struct ds_side *h = &eds[home ? 1 : 0], *p = &eds[home ? 0 : 1];
    int pb = -1, ps = -1;
    for (int b = 0; b < p->save.l.boxes && pb < 0; b++)
        for (int sl = 0; sl < 30 && pb < 0; sl++)
            if (pd_ds_slot_empty(&p->save, b, sl)) pb = b, ps = sl;
    struct pd_ds_mon m;
    side_mon(h, at, &m);
    struct pd_ds_arrival there, back;
    arrival(p, &m, 0, true, &there);
    int hb, hs;
    page_place(at, &hb, &hs);
    why = pd_ds_trade(&h->save, hb, hs, &p->save, pb, ps, NULL, &there);
    if (why) return why;
    // Back home as it is now, to its box place, or the party's end and then its old place.
    struct pd_ds_mon evolved;
    pd_ds_box_mon(&p->save, pb, ps, &evolved);
    arrival(h, &evolved, 0, false, &back);
    int end = pd_ds_party_count(&h->save);
    why = pd_ds_trade(&p->save, pb, ps, &h->save, hb, hb < 0 ? end : hs, NULL, &back);
    if (why) return why;
    if (hb < 0)
        for (int i = end; i > hs; i--) pd_ds_party_swap(&h->save, i, i - 1);
    return NULL;
}

// --- MISSING (the app's MissingDex on a DS save) ---

int lib_dsed_missing_list(struct pd_missing* out, int max) {
    OWN(missing_list(out, max));
    if (!ed.open) return 0;
    const int last = ed.save.l.gen5 ? 649 : 493;
    static int byNumber[651];
    memset(byNumber, 0, sizeof byNumber);
    int top = -1;
    bool regional = !pd_ds_national_dex(&ed.save) && regional_list();
    for (int sp = 1; sp <= last; sp++) {
        int number = regional ? pd_ds_cart_regional(ed.cart, sp) : sp;
        if (number < 0 || number > 650) continue;
        byNumber[number] = sp;
        if (number > top) top = number;
    }
    int n = 0;
    for (int number = 0; number <= top && n < max; number++) {
        int sp = byNumber[number];
        bool seen, caught;
        if (!sp) continue;
        pd_ds_dex_has(&ed.save, sp, &seen, &caught);
        if (caught) continue;
        memset(&out[n], 0, sizeof out[n]);
        out[n].number = (uint16_t) number;
        out[n].national = out[n].species = (uint16_t) sp;
        out[n].source = -1;
        n++;
    }
    return n;
}

// Why [m] can't go to [to] at all (the trade's checks that don't depend on where it lands), NULL when it can.
static const char* trip_blocker(struct ds_side* to, const struct pd_ds_mon* m) {
    if (m->species == 172 && m->form == 1 && !to->save.l.gen5) return "This Pichu can't be traded";
    return game_blocker(to, m);
}

static bool mon_of(struct ds_side* d, int i, int* at, struct pd_ds_mon* m) {
    int party = pd_ds_party_count(&d->save);
    if (i < 6) {
        if (i >= party) return false;
        *at = PD_AT_PARTY(i);
    } else {
        *at = i - 6;
        if (*at / PD_SAVE_BOX_SLOTS >= d->save.l.boxes) return false;
    }
    return side_mon(d, *at, m) && !m->badEgg && m->checksumOk;
}

bool lib_dsed_missing_add(struct pd_library* l, int game, struct pd_missing* list, int n, int source) {
    if (lib_gbed_game(&l->games[game])) return lib_gbed_missing_add(l, game, list, n, source);
    if (lib_ctred_game(&l->games[game])) return lib_ctred_missing_add(l, game, list, n, source);
    const int was = edSide;
    lib_dsed_use(1);
    if (lib_dsed_load(l, game) || !lib_dsed_can_link()) {
        lib_dsed_close();
        lib_dsed_use(was);
        return false;
    }
    lib_dsed_cart(l, game);
    struct ds_side *t = &eds[0], *o = &eds[1];
    struct pd_ds_arrival ar;
    struct pd_ds_mon m;
    const int all = 6 + 24 * PD_SAVE_BOX_SLOTS;
    for (int i = 0, at; i < all; i++) {
        if (!mon_of(o, i, &at, &m) || m.egg) continue;
        const char* why = trip_blocker(t, &m);
        int level = level_of(&m, PD_AT_IS_PARTY(at)); // side 1's cart: its species' growth
        pd_missing_offer(list, n, m.species, source, at, m.species, level, PD_MISSING_TRADE, why);
        int into = arrival(t, &m, 0, true, &ar);
        if (into) pd_missing_offer(list, n, into, source, at, m.species, level, PD_MISSING_EVOLVES, why);
    }
    lib_dsed_use(0);
    for (int i = 0, at; i < all; i++) {
        if (!mon_of(t, i, &at, &m) || m.egg) continue;
        int into = arrival(o, &m, 0, true, &ar);
        if (into) pd_missing_offer(list, n, into, source, at, m.species, level_of(&m, PD_AT_IS_PARTY(at)), PD_MISSING_TRADE_BACK, trip_blocker(o, &m));
    }
    lib_dsed_use(1);
    lib_dsed_close();
    lib_dsed_use(was);
    return true;
}

// --- JOURNEY (pd_library_saves_journey.c) ---

bool lib_dsed_journey(struct pd_journey* out) {
    OWN(journey(out));
    if (!ed.open || !ed.cart) return false;
    pd_journey_ds(out, &ed.save, ed.cart);
    return true;
}

void lib_dsed_touched(void) {
    if (!own_open()) ed.save.dirty = true; // a Game Boy or 3DS save is compared with the one read
}

// --- WONDER CARDS (pd_gifts.c) ---

// (the names after the last Pokémon's are the eggs' and forms')
static bool gift_species(void* ctx, int id) { (void) ctx; return id > 0 && id <= (ed.save.l.gen5 ? 649 : 493) && *pd_ds_cart_species(ed.cart, id); }
static bool gift_move(void* ctx, int id) { (void) ctx; return *pd_ds_cart_move(ed.cart, id); }
static int gift_pocket(void* ctx, int item) {
    (void) ctx;
    const char* n = pd_ds_cart_item(ed.cart, item);
    return *n && !(ed.save.l.gen5 && !strcmp(n, "???")) ? pd_ds_cart_item_pocket(ed.cart, item) : -1;
}

bool lib_dsed_gifts(struct pd_gifts* out) {
    static const struct pd_gift_cart CART = { NULL, gift_species, gift_move, gift_pocket };
    return !own_open() && ed.open && ed.cart && pd_gifts_open(out, &ed.save, &CART, ed.code);
}

const char* lib_dsed_gift_text(const struct pd_gift* g, char* buf, size_t len) {
    char name[64];
    if (g->kind == PD_GIFT_MON && g->egg) pd_trf(buf, len, "{0} (Egg)", species_name(g->id, name, sizeof name), NULL, NULL, NULL);
    else if (g->kind == PD_GIFT_MON) species_name(g->id, buf, len);
    else if (g->kind == PD_GIFT_ITEM) lib_dsed_item_name(g->id, buf, len);
    else snprintf(buf, len, "%s", g->kind == PD_GIFT_POKETCH ? pd_tr("A Pokétch app") : g->kind == PD_GIFT_WALKER ? pd_tr("A Pokéwalker course") : "?");
    return buf;
}

// --- MEMORY LINK (pd_memory_link.c) ---

bool lib_dsed_link(struct lib_ds_link* out) {
    static struct pd_memory_link m;
    memset(out, 0, sizeof *out);
    if (own_open() || !ed.open || !ed.cart || ed.save.l.kind != PD_DS_B2W2) return false;
    bool list = false;
    for (int i = 0; i < PD_LINK_MEMORIES; i++) {
        pd_ds_cart_memory(ed.cart, PD_LINK_TITLE + i, out->title[i], sizeof out->title[i]);
        pd_ds_cart_memory(ed.cart, PD_LINK_HINT + i, out->hint[i], sizeof out->hint[i]);
        list |= out->title[i][0] != 0;
    }
    if (!list) return false;
    out->damaged = !pd_memory_link_read(&m, &ed.save);
    if (out->damaged) return true;
    memcpy(out->open, m.open, sizeof out->open);
    for (int k = 0, n = 0; k < PD_LINK_KINDS; k++) {
        bool seen = !m.linked[k] || !m.trainer[k].name[strspn(m.trainer[k].name, " ")];
        for (int i = 0; i < n; i++) seen |= !strcmp(out->names[i], m.trainer[k].name);
        if (!seen) snprintf(out->names[n++], sizeof out->names[0], "%s", m.trainer[k].name);
    }
    return true;
}

const char* lib_dsed_link_plan(struct pd_library* l, int game, struct pd_link_plan* out) {
    static struct pd_memory_link now;
    static struct pd_link_source from;
    const int was = edSide;
    lib_dsed_use(1);
    const char* why = lib_dsed_load(l, game);
    if (!why) why = own_open() ? "Memory Link reads Black and White saves" : pd_memory_link_source(&from, &ed.save);
    lib_dsed_close();
    lib_dsed_use(was);
    if (why) return why;
    if (!ed.open || !pd_memory_link_read(&now, &ed.save)) return "This save's Memory Link data is damaged";
    pd_memory_link_plan(out, &now, &from, &ed.save);
    return out->nothingNew ? "Nothing new to link in that save" : NULL;
}

void lib_dsed_link_apply(const struct pd_link_plan* plan) {
    if (ed.open && !own_open()) pd_memory_link_apply(&ed.save, plan);
}
