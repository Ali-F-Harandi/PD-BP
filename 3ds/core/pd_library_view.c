// LOOK AT A SAVE's page: pd_library_view.h.
#include "pd_library_view.h"

#include <stdio.h>
#include <stdlib.h>
#include <string.h>

#include "pd_ds_cart.h"
#include "pd_gen8_save.h"
#include "pd_icon.h"
#include "pd_library_internal.h"
#include "pd_stats.h"
#include "pd_tables.h"
#include "pd_tr.h"
#include "pd_ui.h"

enum stage { W_ASK, W_FOUND, W_OPEN };
enum tab { W_MONS, W_BAG, W_TRAINER, W_TABS };
enum { A_FILE, A_FOLDER, A_ROWS };
#define W_ICONS 64
#define W_FOUND_MAX 60
#define ROW_H 18
#define COLS 6
#define ROWS 5
#define COPY_ONE 1   // what A does on a row
#define COPY_PARTY 2

struct cart_from { const struct pd_library_host* host; char file[512]; };

struct row {
    char label[96], value[96];
    char cols[3][24]; // STATS' numbers, instead of a value
    bool group, columns, raised;
    int act;
};

struct view {
    int stage, tab;
    char said[400], note[200]; // why the last file didn't open; what the page has to say
    int ask;
    char places[W_FOUND_MAX][200];
    int found;
    int list, listScroll;      // the list on the page: a folder's saves, a pocket's items, a Pokémon's rows
    bool follow;
    uint8_t* bytes;
    struct pd_g8_save save;
    int box, cursor;           // PD_G8_PARTY: the party
    bool page;                 // the Pokémon at the cursor's own
    int pocket;
    struct cart_from from;     // a DS game of the library, for the icons
    struct pd_ds_cart* cart;
    int iconNext;
    struct { int key; bool ok; uint32_t px[32 * 32]; } icons[W_ICONS];
};
static struct view* P;

static size_t cart_read(void* ctx, uint32_t off, void* buf, size_t len) {
    const struct cart_from* f = ctx;
    const long n = f->host->read_rom(f->host->ctx, f->file, (long) off, buf, (long) len);
    return n < 0 ? 0 : (size_t) n;
}

// The sprites come from a DS game of the player's: its species have the same numbers. A Gen 5 one first, as the Vault takes, else
// the first that has them to give.
static void open_icons(struct pd_library* l) {
    if (!l->host->read_rom) return;
    P->from.host = l->host;
    for (int gen5 = 1; gen5 >= 0; gen5--) {
        for (int i = 0; i < l->count; i++) {
            if (l->games[i].console != PD_CONSOLE_DS || (strncmp(l->games[i].code, "IR", 2) == 0) != (gen5 == 1)) continue;
            snprintf(P->from.file, sizeof P->from.file, "%s", l->games[i].file);
            P->cart = pd_ds_cart_open(cart_read, &P->from, l->games[i].code);
            if (P->cart && pd_ds_cart_icon(P->cart, 25, false, P->icons[0].px)) return;
            pd_ds_cart_close(P->cart);
            P->cart = NULL;
        }
    }
}

bool lib_view_open(struct pd_library* l) {
    lib_view_close();
    if (!l->host || !l->host->pick_save) return false;
    P = calloc(1, sizeof *P);
    if (!P) return false;
    for (int i = 0; i < W_ICONS; i++) P->icons[i].key = -1;
    open_icons(l);
    return true;
}

void lib_view_close(void) {
    if (!P) return;
    pd_ds_cart_close(P->cart);
    free(P->bytes);
    free(P);
    P = NULL;
}

// --- files ---

static void list_top(void) {
    P->list = P->listScroll = 0;
    P->follow = true;
}

static void ask(const char* said) {
    P->stage = W_ASK;
    P->page = false;
    snprintf(P->said, sizeof P->said, "%s", said ? said : "");
}

// The file the player picked, or the [i]th a folder had.
static void open_file(struct pd_library* l, int i) {
    uint8_t* b = malloc(PD_G8_MAX_BYTES);
    if (!b) return;
    const long n = i < 0 ? l->host->pick_save(l->host->ctx, b, PD_G8_MAX_BYTES) : l->host->found_save(l->host->ctx, i, b, PD_G8_MAX_BYTES);
    const char* why = n < 0 ? NULL : n == 0 ? pd_tr("Can't read that file") : pd_g8_open(&P->save, b, (size_t) n);
    if (n < 0 || why) {
        free(b);
        if (why) ask(why);
        return;
    }
    free(P->bytes);
    P->bytes = b;
    P->stage = W_OPEN;
    P->tab = W_MONS;
    P->page = false;
    P->box = PD_G8_PARTY;
    P->cursor = P->pocket = 0;
    P->note[0] = 0;
    if (!P->save.intact) snprintf(P->note, sizeof P->note, "%s", pd_tr("This save is damaged, or was changed outside the game"));
}

static void ask_act(struct pd_library* l) {
    if (P->ask == A_FILE) {
        open_file(l, -1);
        return;
    }
    const int n = l->host->find_saves(l->host->ctx, pd_g8_size, P->places, W_FOUND_MAX);
    if (n < 0) return;
    if (!n) ask(pd_tr("There's no Brilliant Diamond or Shining Pearl save in that folder"));
    else if (n == 1) open_file(l, 0);
    else {
        P->stage = W_FOUND;
        P->found = n;
        list_top();
    }
}

static int ask_rows(const struct pd_library* l) { return l->host->find_saves && l->host->found_save ? A_ROWS : 1; }

// --- what's under the cursor, and its rows ---

static bool here(struct pd_g8_mon* m) { return pd_g8_mon(&P->save, P->box, P->cursor, m); }
static int cols(void) { return P->box == PD_G8_PARTY ? 2 : COLS; }
static int rows(void) { return P->box == PD_G8_PARTY ? 3 : ROWS; }

static const char* name_of(const struct pd_g8_mon* m) {
    if (m->badEgg) return pd_tr("BAD EGG");
    if (m->egg) return pd_tr("EGG");
    if (m->nickname[0]) return m->nickname;
    return pd_g8_species_name(m->species);
}

static struct row* add(struct row* r, int* n, const char* label, const char* value) {
    struct row* o = &r[(*n)++];
    memset(o, 0, sizeof *o);
    snprintf(o->label, sizeof o->label, "%s", pd_tr(label));
    snprintf(o->value, sizeof o->value, "%s", value);
    return o;
}

#define MON_ROWS 40
static const int SHOWN[6] = { 0, 1, 2, 4, 5, 3 }; // the stats as the games' summary lists them
static int mon_rows(const struct pd_library* l, const struct pd_g8_mon* m, struct row* r) {
    static const char* const STAT[6] = { "HP", "ATTACK", "DEFENSE", "SPEED", "SP. ATK", "SP. DEF" };
    char text[96];
    int n = 0;
    if (m->badEgg) return 0;
#define NUMBER(label, v) (snprintf(text, sizeof text, "%d", v), add(r, &n, label, text))
#define NATURE(label, v) add(r, &n, label, (v) < pd_nature_names_count ? pd_nature_names[v] : "?")
    if (!m->egg) {
        snprintf(text, sizeof text, "%s  %s %03d", pd_g8_species_name(m->species), pd_tr("No."), m->species);
        add(r, &n, "SPECIES", text);
        NUMBER("LEVEL", m->level);
        NATURE("NATURE", m->nature);
        if (m->statNature != m->nature) NATURE("STATS' NATURE", m->statNature); // a mint's: the stats go by this one
        add(r, &n, "ABILITY", pd_g8_ability_name(m->ability, text, sizeof text));
        add(r, &n, "GENDER", pd_tr(m->gender == 0 ? "MALE" : m->gender == 1 ? "FEMALE" : "NONE"));
        add(r, &n, "SHINY", pd_tr(m->shiny ? "YES" : "NO"));
        const char* item = pd_g8_item_name(m->item);
        snprintf(text, sizeof text, "#%d", m->item);
        add(r, &n, "ITEM", !m->item ? pd_tr("NONE") : *item ? item : text);
        NUMBER("FRIENDSHIP", m->friendship);
        add(r, &n, "POKéRUS", pd_tr(!m->pokerus ? "NONE" : m->pokerus & 15 ? "INFECTED" : "CURED"));
    }
    add(r, &n, "OT", m->ot);
    add(r, &n, "ID No.", m->id);
    if (m->hatched || !m->metLevel) snprintf(text, sizeof text, "%s  %s", pd_g8_game_name(m->version), pd_tr("HATCHED"));
    else snprintf(text, sizeof text, "%s  Lv%d", pd_g8_game_name(m->version), m->metLevel);
    add(r, &n, "MET IN", text);
    if (m->egg) return n;
    struct row* o = add(r, &n, "STATS", "");
    o->group = o->columns = true;
    snprintf(o->cols[0], sizeof o->cols[0], "%s", pd_tr("STAT"));
    snprintf(o->cols[1], sizeof o->cols[1], "%s", pd_tr("IV"));
    snprintf(o->cols[2], sizeof o->cols[2], "%s", pd_tr("EV"));
    const int up = pd_nature_raises(m->statNature), down = pd_nature_lowers(m->statNature);
    int evs = 0;
    for (int k = 0; k < 6; k++) {
        const int i = SHOWN[k];
        o = add(r, &n, STAT[i], "");
        o->columns = true;
        o->raised = up != down && (i == up || i == down);
        if (o->raised) strncat(o->label, i == up ? " +" : " -", sizeof o->label - strlen(o->label) - 1);
        // No Pokémon has a 0: the game left its stats out.
        snprintf(o->cols[0], sizeof o->cols[0], m->stats[i] ? "%d" : "-", m->stats[i]);
        snprintf(o->cols[1], sizeof o->cols[1], "%d", m->ivs[i]);
        snprintf(o->cols[2], sizeof o->cols[2], "%d", m->evs[i]);
        evs += m->evs[i];
    }
    char many[8];
    snprintf(many, sizeof many, "%d", evs);
    PD_TRF2(text, "EVs {0} of {1}", many, "510");
    add(r, &n, "", "");
    snprintf(r[n - 1].label, sizeof r[n - 1].label, "%s", text);
    add(r, &n, "MOVES", "")->group = true;
    for (int i = 0; i < 4; i++) {
        if (!m->moves[i]) continue;
        const char* move = pd_g8_move_name(m->moves[i]);
        snprintf(text, sizeof text, "PP %d", m->pp[i]);
        o = add(r, &n, "", text);
        if (*move) snprintf(o->label, sizeof o->label, "%s", move);
        else snprintf(o->label, sizeof o->label, "#%d", m->moves[i]);
    }
    if (l->host->copy_text) {
        add(r, &n, "COPY AS TEXT", "")->act = COPY_ONE;
        if (P->box == PD_G8_PARTY && P->save.party > 1) add(r, &n, "COPY THE PARTY", "")->act = COPY_PARTY;
    }
#undef NUMBER
#undef NATURE
    return n;
}

static void copy(struct pd_library* l, bool party) {
    static char text[6 * 900];
    size_t n = 0;
    struct pd_g8_mon m;
    struct pd_set_mon set;
    text[0] = 0;
    for (int i = party ? 0 : P->cursor; i < (party ? P->save.party : P->cursor + 1); i++) {
        if (!pd_g8_mon(&P->save, P->box, i, &m) || m.egg || m.badEgg) continue;
        if (n && n + 1 < sizeof text) text[n++] = '\n';
        pd_g8_set_mon(&m, &set);
        n += pd_set_write(&set, text + n, sizeof text - n);
    }
    snprintf(P->note, sizeof P->note, "%s", pd_tr(l->host->copy_text(l->host->ctx, text) ? "Copied" : "It couldn't be copied."));
    P->follow = true; // the note takes the list's last rows
}

// --- keys and taps ---

static void open_tab(int tab) {
    P->tab = tab;
    P->page = false;
    P->note[0] = 0;
    list_top();
}

static void step_box(int by) {
    P->box = (P->box + 1 + by + PD_G8_BOXES + 1) % (PD_G8_BOXES + 1) - 1; // the party, then the boxes
    if (P->cursor >= cols() * rows()) P->cursor = cols() * rows() - 1;
}

static void step_pocket(int by) {
    P->pocket = (P->pocket + by + PD_G8_POCKETS) % PD_G8_POCKETS;
    list_top();
}

static void open_page(void) {
    struct pd_g8_mon m;
    if (!here(&m)) return;
    P->page = true;
    P->note[0] = 0;
    list_top();
}

// The next Pokémon of the box (or party), past the empty places.
static void step_mon(int by) {
    const int n = cols() * rows();
    struct pd_g8_mon m;
    for (int i = 0, at = P->cursor; i < n; i++) {
        at = (at + by + n) % n;
        if (!pd_g8_mon(&P->save, P->box, at, &m)) continue;
        P->cursor = at;
        P->note[0] = 0;
        P->follow = true;
        return;
    }
}

static int bag(int* items, int* counts) { return pd_g8_pocket(&P->save, P->pocket, items, counts, PD_G8_POCKET_ITEMS); }

static int list_count(const struct pd_library* l) {
    static int items[PD_G8_POCKET_ITEMS], counts[PD_G8_POCKET_ITEMS];
    static struct row r[MON_ROWS];
    struct pd_g8_mon m;
    if (P->stage == W_FOUND) return P->found;
    if (P->stage == W_OPEN && P->page) return here(&m) ? mon_rows(l, &m, r) : 0;
    return P->stage == W_OPEN && P->tab == W_BAG ? bag(items, counts) : 0;
}

static void list_move(const struct pd_library* l, int by) {
    const int n = list_count(l);
    P->list += by;
    if (P->list >= n) P->list = n - 1;
    if (P->list < 0) P->list = 0;
    P->follow = true;
}

static void list_act(struct pd_library* l) {
    if (P->stage == W_FOUND) {
        if (P->list < P->found) open_file(l, P->list);
        return;
    }
    static struct row r[MON_ROWS];
    struct pd_g8_mon m;
    if (!P->page || !here(&m) || P->list >= mon_rows(l, &m, r) || !r[P->list].act) return;
    copy(l, r[P->list].act == COPY_PARTY);
}

static void back(void) {
    if (P->page) P->page = false, P->note[0] = 0;
    else ask(NULL);
}

void lib_view_keys(struct pd_library* l, unsigned down) {
    if (!P) return;
    const int dx = !!(down & PD_LIB_RIGHT) - !!(down & PD_LIB_LEFT), dy = !!(down & PD_LIB_DOWN) - !!(down & PD_LIB_UP);
    const int turn = !!(down & PD_LIB_R) - !!(down & PD_LIB_L);
    if (P->stage == W_ASK) {
        const int n = ask_rows(l);
        if (dy) P->ask = (P->ask + dy + n) % n;
        if (down & PD_LIB_A) ask_act(l);
        return;
    }
    if (down & PD_LIB_B) {
        back();
        return;
    }
    if (P->stage == W_FOUND || P->page || P->tab == W_BAG) {
        if (dy) list_move(l, dy);
        if (P->stage == W_FOUND && turn) list_move(l, turn * 8);
    }
    if (P->stage == W_OPEN) {
        if (down & (PD_LIB_SELECT | PD_LIB_X)) {
            open_tab((P->tab + 1) % W_TABS);
            return;
        }
        if (P->page) {
            if (turn || dx) step_mon(turn ? turn : dx);
        } else if (P->tab == W_BAG) {
            if (turn || dx) step_pocket(turn ? turn : dx);
        } else if (P->tab == W_MONS) {
            const int w = cols(), h = rows();
            if (dx) P->cursor = P->cursor / w * w + (P->cursor % w + dx + w) % w;
            if (dy) P->cursor = (P->cursor / w + dy + h) % h * w + P->cursor % w;
            if (turn) step_box(turn);
            if (down & PD_LIB_A) {
                open_page();
                return;
            }
        }
    }
    if (down & PD_LIB_A) list_act(l);
}

void lib_view_tap(struct pd_library* l, int hit) {
    if (!P) return;
    const bool row = hit >= HIT_EDIT_ROW && hit < HIT_EDIT_ROW + PD_G8_POCKET_ITEMS;
    if (P->stage == W_ASK) {
        if (!row) return;
        P->ask = hit - HIT_EDIT_ROW;
        ask_act(l);
    } else if (row) {
        P->list = hit - HIT_EDIT_ROW;
        list_act(l);
    } else if (P->stage != W_OPEN) return;
    else if (hit == HIT_DONE) back();
    else if (hit >= HIT_TAB && hit < HIT_TAB + W_TABS) open_tab(hit - HIT_TAB);
    else if (hit == HIT_BOX_PREV || hit == HIT_BOX_NEXT) {
        const int by = hit == HIT_BOX_NEXT ? 1 : -1;
        if (P->page) step_mon(by);
        else if (P->tab == W_BAG) step_pocket(by);
        else step_box(by);
    } else if (hit >= HIT_SLOT && hit < HIT_SLOT + COLS * ROWS) {
        P->cursor = hit - HIT_SLOT;
        open_page();
    }
}

void lib_view_wheel(int pixels) {
    if (!P || P->stage == W_ASK) return;
    if (P->stage == W_FOUND || P->page || P->tab == W_BAG) {
        P->listScroll = P->listScroll + pixels < 0 ? 0 : P->listScroll + pixels; // the drawing keeps it in the list
        P->follow = false;
        return;
    }
    static int rest;
    rest += pixels;
    if (P->tab == W_MONS && (rest >= 48 || rest <= -48)) {
        step_box(rest > 0 ? 1 : -1);
        rest = 0;
    }
}

bool lib_view_busy(void) { return P && P->stage != W_ASK; }

// --- drawing ---

static void draw_mon(struct pd_canvas* c, const struct pd_g8_mon* m, int x, int y, int scale) {
    const bool egg = m->egg || m->badEgg;
    const int key = m->species | (egg ? 0x10000 : 0);
    int at = -1;
    for (int i = 0; at < 0 && i < W_ICONS; i++) if (P->icons[i].key == key) at = i;
    if (at < 0) {
        at = P->iconNext;
        P->iconNext = (P->iconNext + 1) % W_ICONS;
        P->icons[at].key = key;
        P->icons[at].ok = P->cart && (egg || (m->species >= 1 && m->species <= PD_G8_SPECIES)) && pd_ds_cart_icon(P->cart, egg ? 1 : m->species, egg, P->icons[at].px);
    }
    if (!P->icons[at].ok) {
        pd_draw_party_ball(c, x + (32 * scale - 20) / 2, y + (32 * scale - 20) / 2);
        return;
    }
    const uint32_t* px = P->icons[at].px;
    for (int i = 0; i < 32 * 32; i++)
        if (px[i] >> 24) pd_fill(c, x + i % 32 * scale, y + i / 32 * scale, scale, scale, px[i] & 0xFFFFFF);
}

static void tabs(struct pd_canvas* c) {
    static const char* const NAMES[W_TABS] = { "POKéMON", "BAG", "TRAINER" };
    const int gap = 4, w = (PAGE_W - gap * (W_TABS - 1)) / W_TABS;
    for (int i = 0; i < W_TABS; i++) {
        const int x = PAGE_X + i * (w + gap), tw = pd_text_width(pd_tr(NAMES[i]));
        const bool on = P->tab == i;
        pd_chip_face(c, x, TITLE_Y, w, TITLE_H, on);
        pd_text_fit(c, x + (w - tw > 12 ? (w - tw) / 2 : 6), pd_text_y(TITLE_Y, TITLE_H), w - 12, pd_tr(NAMES[i]), pd_chip_text(on), pd_chip_shadow(on));
        if (on && !pd_style) pd_fill(c, x + 6, TITLE_Y + TITLE_H - 5, w - 12, 2, PD_VALUE);
        lib_hit(x, TITLE_Y, w, TITLE_H, HIT_TAB + i);
    }
}

// The list on the page: [n] rows in a window, the cursor's lit.
static void list_draw(struct pd_library* l, struct pd_canvas* c, int y, int h, const struct row* r, int n) {
    const int x = PAGE_X, w = PAGE_W, f = pd_list_box(c, x, y, w, h), top = y + f + 2, view = h - 2 * f - 4, total = n * ROW_H;
    if (P->list >= n) P->list = n ? n - 1 : 0;
    if (P->follow) {
        if (P->list * ROW_H < P->listScroll) P->listScroll = P->list * ROW_H;
        if ((P->list + 1) * ROW_H > P->listScroll + view) P->listScroll = (P->list + 1) * ROW_H - view;
        P->follow = false;
    }
    if (P->listScroll > total - view) P->listScroll = total - view;
    if (P->listScroll < 0) P->listScroll = 0;
    const int lx = x + f + 6, lw = w - 2 * f - 12 - (total > view ? 10 : 0);
    pd_clip(c, x + f, top, w - 2 * f, view);
    for (int i = P->listScroll / ROW_H; i < n; i++) {
        const int ry = top + i * ROW_H - P->listScroll, ty = pd_text_y(ry, ROW_H);
        if (ry >= top + view) break;
        const struct row* o = &r[i];
        const bool on = i == P->list || l->pressedHit == HIT_EDIT_ROW + i;
        if (on) pd_fill(c, lx - 4, ry, lw + 8, ROW_H, PD_ROW_SELECTED);
        if (o->group && !on && pd_cur->groupTitleFill != PD_NO_SHADOW) pd_fill(c, lx - 4, ry + 1, pd_text_width(o->label) + 8, ROW_H - 2, pd_cur->groupTitleFill);
        const uint32_t lc = o->group && !on ? pd_cur->groupTitleText : o->raised ? PD_VALUE : PD_LABEL;
        const uint32_t ls = o->group && !on ? pd_cur->groupTitleShadow : o->raised ? PD_VALUE_SHADOW : PD_LABEL_SHADOW;
        if (o->columns) {
            const int cw = lw / 6;
            pd_text_fit(c, lx, ty, lw - 3 * cw - 4, o->label, lc, ls);
            for (int k = 0; k < 3; k++)
                pd_text_right(c, lx + lw - (2 - k) * cw, ty, o->cols[k], o->group ? PD_MUTED : k ? PD_LABEL : PD_VALUE,
                              o->group ? PD_MUTED_SHADOW : k ? PD_LABEL_SHADOW : PD_VALUE_SHADOW);
        } else {
            // The value at the right, the label with what's left (a name of the save's or the player's is the one that's cut).
            const int need = pd_text_width(o->label), have = pd_text_width(o->value), most = lw - (need < lw * 2 / 5 ? need : lw * 2 / 5) - 10;
            const int vw = have < most ? have : most;
            pd_text_fit(c, lx, ty, have ? lw - vw - 8 : lw, o->label, lc, ls);
            if (have) pd_text_fit(c, lx + lw - vw, ty, vw, o->value, PD_VALUE, PD_VALUE_SHADOW);
        }
        const int vy = ry < top ? top : ry, vh = (ry + ROW_H > top + view ? top + view : ry + ROW_H) - vy;
        lib_hit(x + f, vy, w - 2 * f, vh, HIT_EDIT_ROW + i);
    }
    pd_unclip(c);
    lib_scroll_bar(c, x + w - f - 8, top + 1, view - 2, total, view, &P->listScroll);
}

static void box_draw(struct pd_canvas* c, int y, int h) {
    const int x = PAGE_X, w = PAGE_W;
    char head[120], name[80], number[12];
    if (P->box == PD_G8_PARTY) snprintf(head, sizeof head, pd_tr("PARTY  %d/6"), P->save.party);
    else {
        pd_g8_box_name(&P->save, P->box, name, sizeof name);
        snprintf(number, sizeof number, "%d", P->box + 1);
        if (!name[0]) PD_TRF1(name, "BOX {0}", number);
        snprintf(head, sizeof head, "%s  %d/%d", name, pd_g8_box_count(&P->save, P->box), PD_G8_BOX_SLOTS);
    }
    lib_arrow_head(c, x, y, w, head);
    y += 23;
    h -= 23;
    const int f = pd_list_box(c, x, y, w, h), n = cols(), m = rows();
    const int cw = (w - 2 * f - 4) / n, ch = (h - 2 * f - 4) / m, gx = x + f + 2 + (w - 2 * f - 4 - cw * n) / 2, gy = y + f + 2;
    pd_clip(c, x + f, y + f, w - 2 * f, h - 2 * f);
    for (int i = 0; i < n * m; i++) {
        const int cx = gx + i % n * cw, cy = gy + i / n * ch;
        struct pd_g8_mon mon;
        if (P->cursor == i) pd_round_rect(c, cx + 1, cy, cw - 2, ch, 3, PD_ROW_SELECTED);
        lib_hit(cx, cy, cw, ch, HIT_SLOT + i);
        if (!pd_g8_mon(&P->save, P->box, i, &mon)) continue;
        if (P->box != PD_G8_PARTY) {
            draw_mon(c, &mon, cx + (cw - 32) / 2, cy + (ch - 32) / 2 - 1, 1);
            continue;
        }
        char lv[16];
        snprintf(lv, sizeof lv, "Lv%d", mon.level);
        draw_mon(c, &mon, cx + 4, cy + (ch - 32) / 2 - 1, 1);
        pd_text_fit(c, cx + 40, cy + ch / 2 - 15, cw - 44, name_of(&mon), PD_LABEL, PD_LABEL_SHADOW);
        if (!mon.egg) pd_text(c, cx + 40, cy + ch / 2 + 1, lv, PD_VALUE, PD_VALUE_SHADOW);
    }
    pd_unclip(c);
}

static const char* const POCKETS[PD_G8_POCKETS] = {
    [PD_G8_IN_ITEMS] = "ITEMS", [PD_G8_IN_MEDICINE] = "MEDICINE", [PD_G8_IN_BALLS] = "POKé BALLS", [PD_G8_IN_BATTLE] = "BATTLE ITEMS",
    [PD_G8_IN_BERRIES] = "BERRIES", [PD_G8_IN_TMHM] = "TMs & HMs", [PD_G8_IN_TREASURE] = "TREASURES", [PD_G8_IN_KEY] = "KEY ITEMS",
};

static int trainer_rows(struct row* r) {
    char text[96], seen[8], caught[8];
    int n = 0;
    add(r, &n, "TRAINER", "")->group = true;
    add(r, &n, "GAME", P->save.pearl ? "Shining Pearl" : "Brilliant Diamond");
    add(r, &n, "NAME", P->save.trainer);
    add(r, &n, "ID No.", P->save.id);
    add(r, &n, "TIME", P->save.time);
    char money[24];
    pd_ui_format_money((long) P->save.money, money, sizeof money);
    snprintf(text, sizeof text, "$%s", money); // as the save editor writes it
    add(r, &n, "MONEY", text);
    snprintf(text, sizeof text, "%d/8", P->save.badges);
    add(r, &n, "BADGES", text);
    add(r, &n, "POKéDEX", "")->group = true;
    snprintf(seen, sizeof seen, "%d", P->save.seen);
    snprintf(caught, sizeof caught, "%d", P->save.caught);
    PD_TRF2(text, "{0} SEEN · {1} CAUGHT", seen, caught);
    add(r, &n, "NATIONAL", text);
    return n;
}

static void ask_draw(struct pd_library* l, struct pd_canvas* c, int y, int h) {
    static const char* const LABELS[A_ROWS] = { "OPEN A FILE", "LOOK IN A FOLDER" };
    const int x = PAGE_X, w = PAGE_W, f = pd_list_box(c, x, y, w, h), tx = x + f + 8, tw = w - 2 * f - 16;
    int at = y + f + 4;
    pd_clip(c, x + f, y + f, w - 2 * f, h - 2 * f);
    if (P->said[0]) at += 17 * pd_text_wrap(c, tx, at, tw, 17, 5, P->said, PD_VALUE, PD_VALUE_SHADOW) + 6;
    for (int i = 0; i < ask_rows(l); i++) {
        const char* under = i == A_FILE ? PD_G8_FILE : pd_tr("Finds the saves in it and in its folders");
        const int rh = 20 + 16 * pd_text_wrap(NULL, 0, 0, tw, 16, 2, under, PD_MUTED, PD_MUTED_SHADOW);
        if (P->ask == i || l->pressedHit == HIT_EDIT_ROW + i) pd_fill(c, x + f + 2, at, w - 2 * f - 4, rh, PD_ROW_SELECTED);
        pd_text_fit(c, tx, at + 2, tw, pd_tr(LABELS[i]), PD_LABEL, PD_LABEL_SHADOW);
        pd_text_wrap(c, tx, at + 18, tw, 16, 2, under, PD_MUTED, PD_MUTED_SHADOW);
        lib_hit(x + f, at, w - 2 * f, rh, HIT_EDIT_ROW + i);
        at += rh;
    }
    // Where it all fits (not under a long reason on a small screen).
    const char* names = pd_tr("The names are in English. The sprites come from a DS game in your library, if there is one.");
    if (at + 8 + 17 * pd_text_wrap(NULL, 0, 0, tw, 17, 6, names, PD_MUTED, PD_MUTED_SHADOW) <= y + h - f)
        pd_text_wrap(c, tx, at + 8, tw, 17, 6, names, PD_MUTED, PD_MUTED_SHADOW);
    pd_unclip(c);
}

void lib_view_draw(struct pd_library* l, struct pd_canvas* c) {
    if (!P) return;
    static struct row r[PD_G8_POCKET_ITEMS];
    int top = TITLE_Y + TITLE_H + LIB_M, h = LIB_H - top - LIB_M, n = 0;
    if (P->stage != W_OPEN) {
        lib_title(c, "LOOK AT A SAVE", NULL, false);
        if (P->stage == W_ASK) ask_draw(l, c, top, h);
        else {
            for (int i = 0; i < P->found; i++) add(r, &n, "", ""), snprintf(r[i].label, sizeof r[i].label, "%.*s", (int) sizeof r[i].label - 1, P->places[i]);
            list_draw(l, c, top, h, r, n);
        }
        return;
    }
    tabs(c);
    if (P->note[0]) { // under the page, on as many lines as it takes
        const int lines = pd_text_wrap(NULL, 0, 0, PAGE_W - 20, 16, 3, P->note, PD_VALUE, PD_VALUE_SHADOW), nh = lines * 16 + 10, y = LIB_H - LIB_M - nh;
        const int f = pd_list_box(c, PAGE_X, y, PAGE_W, nh);
        pd_text_wrap(c, PAGE_X + 10, y + (f > 5 ? f : 5), PAGE_W - 20, 16, 3, P->note, PD_VALUE, PD_VALUE_SHADOW);
        h -= nh + LIB_M;
    }
    struct pd_g8_mon m;
    if (P->page && here(&m)) {
        lib_arrow_head(c, PAGE_X, top, PAGE_W, name_of(&m));
        n = mon_rows(l, &m, r);
        const int bh = BUTTON_H + LIB_M;
        list_draw(l, c, top + 23, h - 23 - bh, r, n);
        lib_button(c, PAGE_X, top + h - BUTTON_H, PAGE_W, BUTTON_H, "BACK", l->pressedHit == HIT_DONE, HIT_DONE);
    } else if (P->tab == W_MONS) box_draw(c, top, h);
    else if (P->tab == W_BAG) {
        static int items[PD_G8_POCKET_ITEMS], counts[PD_G8_POCKET_ITEMS];
        char head[80];
        const int many = bag(items, counts);
        snprintf(head, sizeof head, "%s  %d", pd_tr(POCKETS[P->pocket]), many);
        lib_arrow_head(c, PAGE_X, top, PAGE_W, head);
        for (int i = 0; i < many; i++) {
            char x[16] = "";
            if (P->pocket != PD_G8_IN_KEY) snprintf(x, sizeof x, "x%d", counts[i]);
            add(r, &n, "", x);
            snprintf(r[i].label, sizeof r[i].label, "%s", pd_g8_item_name(items[i]));
        }
        list_draw(l, c, top + 23, h - 23, r, n);
    } else {
        n = trainer_rows(r);
        P->list = -1; // nothing to stand on
        P->follow = false;
        list_draw(l, c, top, h, r, n);
    }
}

static void card_draw(struct pd_canvas* c, const struct pd_g8_mon* m, int x, int y, int w, int h) {
    const int f = pd_title_box(c, x, y, w, h, PD_TITLE_FILL), top = y + f + 4, well = 70;
    pd_round_rect(c, x + f + 4, top, well, well, 4, PD_LIST_FILL);
    draw_mon(c, m, x + f + 7, top - 1, 2);
    const int tx = x + f + well + 10, tw = x + w - f - 6 - tx;
    char text[128];
    pd_text_fit(c, tx, top, tw, name_of(m), PD_LABEL, PD_LABEL_SHADOW);
    if (m->badEgg) return;
    if (!m->egg) {
        snprintf(text, sizeof text, "Lv%d  %s", m->level, pd_g8_species_name(m->species));
        pd_text_fit(c, tx, top + 18, tw, text, PD_VALUE, PD_VALUE_SHADOW);
        snprintf(text, sizeof text, "%s%s%s", m->nature < pd_nature_names_count ? pd_nature_names[m->nature] : "", m->shiny ? "  " : "", m->shiny ? pd_tr("SHINY") : "");
        pd_text_fit(c, tx, top + 36, tw, text, PD_LABEL, PD_LABEL_SHADOW);
    }
    snprintf(text, sizeof text, "OT %s  %s", m->ot, m->id);
    pd_text_fit(c, tx, top + 54, tw, text, PD_MUTED, PD_MUTED_SHADOW);
    const int my = top + well + 6, cw = (w - 2 * f - 12) / 2;
    for (int i = 0; !m->egg && i < 4; i++) {
        const char* move = pd_g8_move_name(m->moves[i]);
        if (*move && my + i / 2 * 18 + 16 <= y + h - f) pd_text_fit(c, x + f + 6 + i % 2 * cw, my + i / 2 * 18, cw - 4, move, PD_LABEL, PD_LABEL_SHADOW);
    }
}

void lib_view_draw_top(struct pd_library* l, struct pd_canvas* c) {
    (void) l;
    if (!P) return;
    lib_page_backdrop(c);
    const int x = TOP_M, w = TOP_W - 2 * TOP_M;
    const char* hint;
    struct pd_g8_mon m;
    if (P->stage == W_OPEN && P->tab == W_MONS && here(&m)) card_draw(c, &m, x, TOP_M, w, 130);
    else {
        const int f = pd_list_box(c, x, TOP_M, w, TOP_BODY_END - TOP_M);
        int y = TOP_M + f + 6;
        const int tx = x + f + 8, tw = w - 2 * f - 16;
        if (P->stage == W_FOUND) y += 18 * pd_text_wrap(c, tx, y, tw, 18, 8, P->places[P->list], PD_LABEL, PD_LABEL_SHADOW) + 10;
        if (P->stage == W_OPEN) {
            pd_text_fit(c, tx, y, tw, P->save.pearl ? "Shining Pearl" : "Brilliant Diamond", PD_VALUE, PD_VALUE_SHADOW);
            y += 18;
            pd_text_fit(c, tx, y, tw, P->save.trainer, PD_LABEL, PD_LABEL_SHADOW);
            y += 28;
        }
        pd_text_wrap(c, tx, y, tw, 18, 12, pd_tr("For Brilliant Diamond and Shining Pearl: the party, boxes, bag and Pokédex. The file is only read, never changed."), PD_MUTED,
                     PD_MUTED_SHADOW);
    }
    if (P->stage != W_OPEN) hint = "A: PICK   B: BACK";
    else if (P->page) hint = "UP DOWN: SCROLL   L R: NEXT   B: BACK";
    else hint = P->tab == W_MONS ? "A: DETAILS   L R: BOX   SELECT: TABS   B: BACK" : P->tab == W_BAG ? "L R: POCKETS   SELECT: TABS   B: BACK" : "SELECT: TABS   B: BACK";
    lib_hint_bar(c, pd_tr(hint));
}
