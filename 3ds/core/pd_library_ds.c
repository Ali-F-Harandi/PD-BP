// A DS game's page in the library (opened by A on it): PLAY (the launch through TWiLight Menu++), then PARTY, BAG, DEX,
// TRAINER and BOXES read from the game's save (pd_save_ds.c) with names and icons from its cart (pd_ds_art.c). Both are read in place
// through the host, when the page opens, and freed when it closes. Nothing here writes a save.
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <strings.h>

#include "pd_ds_art.h"
#include "pd_icon.h"
#include "pd_library_internal.h"
#include "pd_save_ds.h"
#include "pd_tr.h"
#include "pd_ui.h"

void ui_hp_bar(struct pd_canvas* c, int x, int y, int barW, int hp, int maxHp); // pd_ui_widgets.c

enum tab { TAB_PLAY, TAB_PARTY, TAB_BAG, TAB_DEX, TAB_TRAINER, TAB_BOXES, TABS };
enum save_state { SAVE_OK, SAVE_NONE, SAVE_BAD };

#define PARTY_COLS 2
#define PARTY_ROWS 3
#define BOX_COLS 6
#define BOX_ROWS 5
#define ROW_H 18 // BAG's and DEX's rows

struct ds_state {
    int game; // the library's index
    enum pd_ds_game kind;
    enum save_state save;
    bool art;
    int tab, partyCur, box, boxCur;
    bool detail;
    // BAG: the pocket shown (an index into pockets()), each pocket's row; DEX: its row (National Dex number - 1). One
    // scroll each; [follow] = bring the row into view at the next draw (a key moved it).
    int pocket, bagRow[PD_DS_POCKETS], bagScroll, dexRow, dexScroll;
    bool follow;
    struct { const struct pd_library_host* host; char file[300]; } cart;
    struct pd_ds_save data;
    struct pd_ds_art names;
    // Per place of the view shown: the icon last loaded there and the key it was loaded for (0 = none yet).
    int iconKey[PD_DS_BOX_SLOTS];
    bool iconOk[PD_DS_BOX_SLOTS];
    uint32_t icons[PD_DS_BOX_SLOTS][PD_DS_ICON * PD_DS_ICON];
};

static struct ds_state* st;

static void stepper(struct pd_canvas* c, int y, const char* head);

bool lib_ds_active(const struct pd_library* l) {
    (void) l;
    return st != NULL;
}

size_t lib_ds_bytes(void) {
    if (!st) return 0;
    return sizeof *st + pd_ds_names_ram(&st->names, 0) + pd_ds_names_ram(&st->names, 1) + pd_ds_names_ram(&st->names, 2) +
           pd_ds_names_ram(&st->names, 3);
}

void lib_ds_close(struct pd_library* l) {
    if (st && st->art) pd_ds_art_close(&st->names);
    free(st);
    st = NULL;
    if (l) l->dirty = true;
}

static size_t cart_read(void* ctx, uint32_t off, void* buf, size_t len) {
    const struct ds_state* s = ctx;
    long n = s->cart.host->read_rom(s->cart.host->ctx, s->cart.file, (long) off, buf, (long) len);
    return n < 0 ? 0 : (size_t) n;
}

bool lib_ds_open(struct pd_library* l, int game) {
    const struct pd_library_host* h = l->host;
    const struct pd_library_game* g = &l->games[game];
    if (!h || !h->read_rom || strlen(g->file) >= sizeof st->cart.file) return false;
    enum pd_ds_game kind = pd_ds_game_from_code(g->code);
    if (kind == PD_DS_NONE) return false;
    lib_ds_close(NULL);
    st = calloc(1, sizeof *st);
    if (!st) return false;
    st->game = game;
    st->kind = kind;
    st->cart.host = h;
    snprintf(st->cart.file, sizeof st->cart.file, "%s", g->file);
    bool readable = pd_ds_code_readable(g->code);
    st->art = readable && pd_ds_art_open(&st->names, cart_read, st, kind);
    st->save = SAVE_NONE;
    if (h->read_ds_save) {
        uint8_t* file = malloc(PD_DS_SAVE_SIZE + 0x1000);
        long n = file ? h->read_ds_save(h->ctx, g->file, file, PD_DS_SAVE_SIZE + 0x1000) : -1;
        if (n > 0) st->save = readable && pd_ds_save_read(file, (size_t) n, kind, &st->data) ? SAVE_OK : SAVE_BAD;
        free(file);
    }
    if (st->save == SAVE_OK) st->box = st->data.currentBox;
    if (st->box < 0 || st->box >= st->data.boxCount) st->box = 0;
    l->dirty = true;
    return true;
}

// --- reading what's shown ---

static const char* species_text(const struct pd_ds_mon* m, char* buf, size_t len) {
    const char* n = st->art && !m->egg ? pd_ds_species_name(&st->names, m->species) : "";
    if (m->egg) snprintf(buf, len, "%s", pd_tr("EGG"));
    else if (*n) snprintf(buf, len, "%s", n);
    else snprintf(buf, len, "#%d", m->species);
    return buf;
}

static const char* move_text(int move, char* buf, size_t len) {
    const char* n = st->art ? pd_ds_move_name(&st->names, move) : "";
    if (*n) snprintf(buf, len, "%s", n);
    else snprintf(buf, len, "#%d", move);
    return buf;
}

// The held item, "" for none.
static const char* item_text(const struct pd_ds_mon* m, char* buf, size_t len) {
    buf[0] = 0;
    if (!m->heldItem) return buf;
    const char* n = st->art ? pd_ds_item_name(&st->names, m->heldItem) : "";
    if (*n) snprintf(buf, len, "%s", n);
    else snprintf(buf, len, "#%d", m->heldItem);
    return buf;
}

// The name a place shows: the nickname, else the species'.
static const char* mon_name(const struct pd_ds_mon* m, char* buf, size_t len) {
    if (m->egg) snprintf(buf, len, "%s", pd_tr("EGG"));
    else if (m->nickname[0]) snprintf(buf, len, "%s", m->nickname);
    else species_text(m, buf, len);
    return buf;
}

static const struct pd_ds_mon* party_mon(int i) {
    return st->save == SAVE_OK && i >= 0 && i < st->data.partyCount && !st->data.party[i].empty ? &st->data.party[i] : NULL;
}

static const struct pd_ds_mon* box_mon(int i) {
    if (st->save != SAVE_OK || st->box >= st->data.boxCount || i < 0 || i >= PD_DS_BOX_SLOTS) return NULL;
    struct pd_ds_mon* m = &st->data.boxes[st->box].mons[i];
    if (m->empty) return NULL;
    if (!m->egg && !m->level && st->art) m->level = (uint8_t) pd_ds_level_from_exp(&st->names, m->species, m->exp);
    return m;
}

// The Pokémon the cursor is on (PARTY, BOXES), NULL = none.
static const struct pd_ds_mon* cursor_mon(void) {
    if (st->tab == TAB_PARTY) return party_mon(st->partyCur);
    if (st->tab == TAB_BOXES) return box_mon(st->boxCur);
    return NULL;
}

// The pockets this game's bag screen has, in its order (Gen 5 keeps balls, mail and battle items in ITEMS).
static int pockets(const enum pd_ds_pocket** out) {
    static const enum pd_ds_pocket GEN4[] = { PD_DS_ITEMS, PD_DS_MEDICINE, PD_DS_BALLS, PD_DS_TMHM, PD_DS_BERRIES, PD_DS_MAIL, PD_DS_BATTLE, PD_DS_KEY };
    static const enum pd_ds_pocket GEN5[] = { PD_DS_ITEMS, PD_DS_MEDICINE, PD_DS_TMHM, PD_DS_BERRIES, PD_DS_KEY };
    bool gen5 = pd_ds_game_gen5(st->kind);
    *out = gen5 ? GEN5 : GEN4;
    return gen5 ? (int) (sizeof GEN5 / sizeof *GEN5) : (int) (sizeof GEN4 / sizeof *GEN4);
}

static const char* pocket_name(enum pd_ds_pocket p) {
    static const char* const NAMES[PD_DS_POCKETS] = { "ITEMS", "MEDICINE", "POKé BALLS", "TMs & HMs", "BERRIES", "MAIL", "BATTLE ITEMS", "KEY ITEMS" };
    return pd_tr(NAMES[p]);
}

static const struct pd_ds_bag_pocket* shown_pocket(enum pd_ds_pocket* which) {
    const enum pd_ds_pocket* list;
    int n = pockets(&list);
    if (st->pocket < 0 || st->pocket >= n) st->pocket = 0;
    if (which) *which = list[st->pocket];
    return &st->data.bag[list[st->pocket]];
}

static const char* item_name(int id, char* buf, size_t len) {
    const char* n = st->art ? pd_ds_item_name(&st->names, id) : "";
    if (*n) snprintf(buf, len, "%s", n);
    else snprintf(buf, len, "#%d", id);
    return buf;
}

// --- drawing pieces ---

static void blit(struct pd_canvas* c, const uint32_t* px, int x, int y, int scale) {
    for (int r = 0; r < PD_DS_ICON; r++)
        for (int col = 0; col < PD_DS_ICON; col++) {
            uint32_t v = px[r * PD_DS_ICON + col];
            if (v >> 24) pd_fill(c, x + col * scale, y + r * scale, scale, scale, v & 0xFFFFFF);
        }
}

// The icon for place [i] of the view shown, loaded the first time it's needed (or when another Pokémon is there).
static bool place_icon(int i, const struct pd_ds_mon* m, uint32_t** out) {
    int key = (m->egg ? 0x1000 : 0) | m->species | 0x2000;
    if (st->iconKey[i] != key) {
        st->iconKey[i] = key;
        st->iconOk[i] = st->art && pd_ds_icon(&st->names, m->species, m->egg, st->icons[i]);
    }
    *out = st->icons[i];
    return st->iconOk[i];
}

static void draw_mon(struct pd_canvas* c, int place, const struct pd_ds_mon* m, int x, int y, int scale) {
    uint32_t* px;
    if (place_icon(place, m, &px)) blit(c, px, x, y, scale);
    else pd_draw_party_ball(c, x + (PD_DS_ICON * scale - 20) / 2, y + (PD_DS_ICON * scale - 20) / 2);
}

static void tab_bar(struct pd_library* c0, struct pd_canvas* c) {
    static const char* const NAMES[TABS] = { "PLAY", "PARTY", "BAG", "DEX", "TRAINER", "BOXES" };
    // Each tab as wide as its word and the room left shared out; the battery only when that leaves every word whole.
    int y = TITLE_Y, gap = 3, pad = 10, text = 0, bw = lib_battery_width() ? lib_battery_width() + 14 : 0;
    for (int i = 0; i < TABS; i++) text += pd_text_width(pd_tr(NAMES[i]));
    if (bw && text + TABS * pad + gap * (TABS - 1) + bw + gap > PAGE_W) bw = 0;
    int room = PAGE_W - gap * (TABS - 1) - (bw ? bw + gap : 0);
    int extra = room > text ? (room - text) / TABS : 0, x = PAGE_X;
    (void) c0;
    if (bw) lib_battery_box(c, PAGE_X + PAGE_W - bw, y, bw, TITLE_H);
    for (int i = 0; i < TABS; i++) {
        int tw = pd_text_width(pd_tr(NAMES[i]));
        int w = i == TABS - 1 ? PAGE_X + room - x + (TABS - 1) * gap : tw + extra;
        if (room <= text) w = room / TABS;
        bool on = st->tab == i;
        pd_layered_two_tone(c, x, y, w, TITLE_H, 3, pd_cur->chip, pd_cur->chipCount, on ? pd_cur->tabSelectedFill : pd_cur->tabIdleFill, 0);
        pd_text_fit(c, x + (w - tw > 4 ? (w - tw) / 2 : 2), pd_text_y(y, TITLE_H), w - 4, pd_tr(NAMES[i]), on ? PD_VALUE : PD_LABEL,
                    on ? PD_VALUE_SHADOW : PD_LABEL_SHADOW);
        if (on) pd_fill(c, x + 4, y + TITLE_H - 5, w - 8, 2, PD_VALUE);
        lib_hit(x, y, w, TITLE_H, HIT_TAB + i);
        x += w + gap;
    }
}

// Where the game was saved, in the cart's words; NULL without a read save, the cart's names or a known map.
static const char* saved_place(void) {
    if (st->save != SAVE_OK || !st->art) return NULL;
    const char* p = pd_ds_place_name(&st->names, st->data.savedMap);
    return *p ? p : NULL;
}

static const char* save_line(void) {
    return st->save == SAVE_NONE ? pd_tr("No save yet") : st->save == SAVE_BAD ? pd_tr("Can't read this save") : NULL;
}

// A message in a window where a tab's body goes.
static void message(struct pd_canvas* c, const char* line1, const char* line2) {
    int y = TITLE_Y + TITLE_H + LIB_M + 44;
    int f = pd_list_box(c, PAGE_X, y, PAGE_W, 56);
    pd_text_fit(c, PAGE_X + f + 8, y + f + 8, PAGE_W - 2 * f - 16, line1, PD_LABEL, PD_LABEL_SHADOW);
    if (line2) pd_text_fit(c, PAGE_X + f + 8, y + f + 28, PAGE_W - 2 * f - 16, line2, PD_MUTED, PD_MUTED_SHADOW);
}

static void play_tab(struct pd_library* l, struct pd_canvas* c) {
    const struct pd_library_game* g = &l->games[st->game];
    int y = TITLE_Y + TITLE_H + LIB_M;
    int f = pd_list_box(c, PAGE_X, y, PAGE_W, 76);
    pd_text_fit(c, PAGE_X + f + 8, y + f + 6, PAGE_W - 2 * f - 16, g->title, PD_VALUE, PD_VALUE_SHADOW);
    const char* line = save_line();
    char text[128];
    if (!line) {
        char count[8];
        snprintf(count, sizeof count, "%d", st->data.partyCount);
        PD_TRF2(text, "{0}  {1}/6 in the party", st->data.trainer, count);
        line = text;
    }
    pd_text_fit(c, PAGE_X + f + 8, y + f + 28, PAGE_W - 2 * f - 16, line, st->save == SAVE_OK ? PD_LABEL : PD_MUTED,
                st->save == SAVE_OK ? PD_LABEL_SHADOW : PD_MUTED_SHADOW);
    if (!st->art) pd_text_fit(c, PAGE_X + f + 8, y + f + 46, PAGE_W - 2 * f - 16, pd_tr("Can't read this cart's names"), PD_MUTED, PD_MUTED_SHADOW);
    else if (saved_place()) {
        PD_TRF1(text, "Saved in {0}", saved_place());
        pd_text_fit(c, PAGE_X + f + 8, y + f + 46, PAGE_W - 2 * f - 16, text, PD_MUTED, PD_MUTED_SHADOW);
    }
    int bw = 150, bh = 34;
    lib_button(c, PAGE_X + (PAGE_W - bw) / 2, y + 76 + 18, bw, bh, "PLAY", l->pressedHit == HIT_BUTTON, HIT_BUTTON);
    pd_text_fit(c, PAGE_X + 4, y + 76 + 18 + bh + 10, PAGE_W - 8, pd_tr("Starts the game in TWiLight Menu++."), PD_MUTED, PD_ON_BACKDROP_SHADOW);
}

// One party place: the icon, the name, its level and species, the HP bar with its numbers, the held item.
static void party_slot(struct pd_canvas* c, int i, int x, int y, int w, int h, bool cursor) {
    const struct pd_ds_mon* m = party_mon(i);
    if (m) pd_round_rect(c, x + 2, y + 1, w - 4, h - 2, 3, pd_mix(PD_LIST_FILL, PD_TITLE_FILL, 110));
    if (cursor) pd_round_rect(c, x + 1, y, w - 2, h, 3, PD_ROW_SELECTED);
    lib_hit(x, y, w, h, HIT_SLOT + i);
    if (!m) return;
    draw_mon(c, i, m, x + 4, y + (h - 32) / 2 - 8, 1);
    char name[PD_DS_NAME_BYTES], sp[40], line[64], item[40];
    int tx = x + 40, tw = w - 44;
    pd_text_fit(c, tx, y + 1, tw, mon_name(m, name, sizeof name), PD_LABEL, PD_LABEL_SHADOW);
    if (m->egg) snprintf(line, sizeof line, "%s", pd_tr("EGG"));
    else snprintf(line, sizeof line, "%s%d %s", pd_tr("Lv"), m->level, species_text(m, sp, sizeof sp));
    pd_text_fit(c, tx, y + 14, tw, line, PD_VALUE, PD_VALUE_SHADOW);
    if (!m->egg) {
        ui_hp_bar(c, tx, y + 29, tw - 18, m->hp, m->maxHp);
        snprintf(line, sizeof line, "%d/%d", m->hp, m->maxHp);
        pd_text_fit(c, tx, y + 38, tw, line, PD_LABEL, PD_LABEL_SHADOW);
        item_text(m, item, sizeof item);
        if (item[0]) pd_text_fit(c, x + 6, y + h - 13, w - 12, item, PD_MUTED, PD_MUTED_SHADOW);
    }
}

static void party_tab(struct pd_library* l, struct pd_canvas* c) {
    (void) l;
    int y = TITLE_Y + TITLE_H + LIB_M, h = LIB_H - y - LIB_M;
    if (save_line()) {
        message(c, save_line(), NULL);
        return;
    }
    int f = pd_list_box(c, PAGE_X, y, PAGE_W, h);
    int cw = (PAGE_W - 2 * f - 4) / PARTY_COLS, ch = (h - 2 * f - 4) / PARTY_ROWS;
    int gx = PAGE_X + f + 2, gy = y + f + 2;
    for (int i = 0; i < PARTY_COLS * PARTY_ROWS; i++)
        party_slot(c, i, gx + (i % PARTY_COLS) * cw, gy + (i / PARTY_COLS) * ch, cw, ch, i == st->partyCur && !st->detail);
}

static void pips(struct pd_canvas* c, int x, int y, unsigned bits) {
    for (int i = 0; i < 8; i++) {
        bool has = bits >> i & 1;
        pd_round_rect(c, x + i * 15, y, 12, 12, 6, pd_dark ? 0x101218 : 0x585860);
        pd_round_rect(c, x + i * 15 + 1, y + 1, 10, 10, 5, has ? 0xF8C830 : (pd_dark ? 0x3A3E48 : 0xC8C8D0));
        if (has) pd_fill(c, x + i * 15 + 3, y + 3, 3, 2, 0xFFF0A0);
    }
}

static void trainer_rows(struct pd_canvas* c, int x, int y, int w, int top) {
    const struct pd_ds_save* s = &st->data;
    int lx = x + 8, vx = lx + 84, ry = top;
    char text[64];
    pd_text_fit(c, lx, ry, w - 16, s->trainer, PD_VALUE, PD_VALUE_SHADOW);
    snprintf(text, sizeof text, "%s %05d", pd_tr("ID No."), s->trainerId);
    pd_text_right(c, x + w - 8, ry, text, PD_LABEL, PD_LABEL_SHADOW);
    ry += 24;
    pd_text(c, lx, ry, pd_tr("MONEY"), PD_LABEL, PD_LABEL_SHADOW);
    snprintf(text, sizeof text, "$%u", (unsigned) s->money);
    pd_text_fit(c, vx, ry, x + w - 8 - vx, text, PD_VALUE, PD_VALUE_SHADOW);
    ry += 22;
    pd_text(c, lx, ry, pd_tr("TIME"), PD_LABEL, PD_LABEL_SHADOW);
    snprintf(text, sizeof text, "%d:%02d", s->playHours, s->playMinutes);
    pd_text_fit(c, vx, ry, x + w - 8 - vx, text, PD_VALUE, PD_VALUE_SHADOW);
    ry += 22;
    bool johto = s->game == PD_DS_HEARTGOLD || s->game == PD_DS_SOULSILVER;
    pd_text(c, lx, ry, pd_tr("BADGES"), PD_LABEL, PD_LABEL_SHADOW);
    snprintf(text, sizeof text, "%d", s->badgeCount);
    pd_text_fit(c, vx, ry, x + w - 8 - vx, text, PD_VALUE, PD_VALUE_SHADOW);
    ry += 22;
    const char* region = pd_ds_game_gen5(s->game) ? "UNOVA" : johto ? "JOHTO" : "SINNOH";
    pd_text(c, lx, ry + 1, pd_tr(region), PD_MUTED, PD_MUTED_SHADOW);
    pips(c, vx, ry + 1, s->badgeBits[0]);
    if (johto) {
        ry += 20;
        pd_text(c, lx, ry + 1, pd_tr("KANTO"), PD_MUTED, PD_MUTED_SHADOW);
        pips(c, vx, ry + 1, s->badgeBits[1]);
    }
    (void) y;
}

static void trainer_tab(struct pd_library* l, struct pd_canvas* c) {
    (void) l;
    int y = TITLE_Y + TITLE_H + LIB_M;
    if (save_line()) {
        message(c, save_line(), NULL);
        return;
    }
    int f = pd_list_box(c, PAGE_X, y, PAGE_W, 150);
    trainer_rows(c, PAGE_X + f, y, PAGE_W - 2 * f, y + f + 8);
}

static void box_tab(struct pd_library* l, struct pd_canvas* c) {
    (void) l;
    int y = TITLE_Y + TITLE_H + LIB_M;
    if (save_line()) {
        message(c, save_line(), NULL);
        return;
    }
    int x = PAGE_X, w = PAGE_W;
    char head[64];
    const struct pd_ds_box* b = &st->data.boxes[st->box];
    int count = 0;
    for (int i = 0; i < PD_DS_BOX_SLOTS; i++) count += !b->mons[i].empty;
    snprintf(head, sizeof head, "%s  %d/%d", b->name, count, PD_DS_BOX_SLOTS);
    stepper(c, y, head);
    y += 23;
    int h = LIB_H - y - LIB_M;
    int f = pd_list_box(c, x, y, w, h);
    int cw = (w - 2 * f - 4) / BOX_COLS, ch = (h - 2 * f - 4) / BOX_ROWS;
    int gx = x + f + 2 + (w - 2 * f - 4 - cw * BOX_COLS) / 2, gy = y + f + 2;
    for (int i = 0; i < PD_DS_BOX_SLOTS; i++) {
        int cx = gx + (i % BOX_COLS) * cw, cy = gy + (i / BOX_COLS) * ch;
        if (i == st->boxCur && !st->detail) pd_round_rect(c, cx + 1, cy, cw - 2, ch, 3, PD_ROW_SELECTED);
        const struct pd_ds_mon* m = &b->mons[i];
        if (!m->empty) draw_mon(c, i, m, cx + (cw - 32) / 2, cy + (ch - 32) / 2 - 1, 1);
        lib_hit(cx, cy, cw, ch, HIT_SLOT + i);
    }
}

// A scrolling list of ROW_H rows in a list window, [draw] filling each one; the cursor on [row]. Returns the first row's y.
static void rows(struct pd_canvas* c, int y, int h, int n, int row, int* scroll,
                 void (*draw)(struct pd_canvas* c, int i, int x, int y, int w, bool on)) {
    int x = PAGE_X, w = PAGE_W;
    int f = pd_list_box(c, x, y, w, h);
    int top = y + f + 2, view = h - 2 * f - 4, total = n * ROW_H;
    if (st->follow) {
        int at = row * ROW_H;
        if (at < *scroll) *scroll = at;
        if (at + ROW_H > *scroll + view) *scroll = at + ROW_H - view;
    }
    if (*scroll > total - view) *scroll = total - view;
    if (*scroll < 0) *scroll = 0;
    int rw = w - 2 * f - 10 - (total > view ? 10 : 0);
    pd_clip(c, x + f, top, w - 2 * f, view);
    for (int i = *scroll / ROW_H; i < n; i++) {
        int ry = top + i * ROW_H - *scroll;
        if (ry >= top + view) break;
        draw(c, i, x + f + 5, ry, rw, i == row);
        int vy = ry < top ? top : ry, vh = (ry + ROW_H > top + view ? top + view : ry + ROW_H) - vy;
        lib_hit(x + f, vy, w - 2 * f, vh, HIT_ROW + i);
    }
    pd_unclip(c);
    lib_scroll_bar(c, x + w - f - 8, top + 1, view - 2, total, view, scroll);
}

// A window's header with ◀ / ▶ buttons (the box's and the pocket's).
static void stepper(struct pd_canvas* c, int y, const char* head) {
    int x = PAGE_X, w = PAGE_W;
    lib_button(c, x, y, 26, 20, "", false, HIT_BOX_PREV);
    pd_triangle(c, x + 9, y + 5, 5, PD_LEFT, PD_VALUE);
    lib_button(c, x + w - 26, y, 26, 20, "", false, HIT_BOX_NEXT);
    pd_triangle(c, x + w - 15, y + 5, 5, PD_RIGHT, PD_VALUE);
    int tf = pd_title_box(c, x + 29, y, w - 58, 20, PD_TITLE_FILL);
    int tw = pd_text_width(head);
    pd_text_fit(c, x + 29 + (tw < w - 58 - 2 * tf ? (w - 58 - tw) / 2 : tf + 2), pd_text_y(y, 20), w - 58 - 2 * tf - 4, head, PD_TITLE_TEXT,
                PD_TITLE_SHADOW);
}

static void bag_row(struct pd_canvas* c, int i, int x, int y, int w, bool on) {
    enum pd_ds_pocket p;
    const struct pd_ds_bag_pocket* bp = shown_pocket(&p);
    if (on) pd_fill(c, x - 3, y, w + 6, ROW_H, PD_ROW_SELECTED);
    char name[40], count[12];
    int cw = 0;
    if (p != PD_DS_KEY) {
        snprintf(count, sizeof count, "x%u", (unsigned) bp->items[i].count);
        cw = pd_text_width(count) + 8;
        pd_text_right(c, x + w, y + 2, count, PD_VALUE, PD_VALUE_SHADOW);
    }
    pd_text_fit(c, x, y + 2, w - cw, item_name(bp->items[i].id, name, sizeof name), PD_LABEL, PD_LABEL_SHADOW);
}

static void bag_tab(struct pd_library* l, struct pd_canvas* c) {
    (void) l;
    int y = TITLE_Y + TITLE_H + LIB_M;
    if (save_line()) {
        message(c, save_line(), NULL);
        return;
    }
    enum pd_ds_pocket p;
    const struct pd_ds_bag_pocket* bp = shown_pocket(&p);
    stepper(c, y, pocket_name(p));
    y += 23;
    int h = LIB_H - y - LIB_M;
    if (!bp->count) {
        int f = pd_list_box(c, PAGE_X, y, PAGE_W, h);
        pd_text_fit(c, PAGE_X + f + 8, y + f + 8, PAGE_W - 2 * f - 16, pd_tr("No items in this pocket"), PD_MUTED, PD_MUTED_SHADOW);
        return;
    }
    int* row = &st->bagRow[p];
    if (*row >= bp->count) *row = bp->count - 1;
    rows(c, y, h, bp->count, *row, &st->bagScroll, bag_row);
    st->follow = false;
}

// A Poke Ball for a caught entry, a ring for a seen one.
static void dex_mark(struct pd_canvas* c, int x, int y, bool caught) {
    uint32_t ink = pd_dark ? 0x101218 : 0x404048;
    pd_round_rect(c, x, y, 10, 10, 5, ink);
    if (caught) {
        pd_round_rect(c, x + 1, y + 1, 8, 8, 4, 0xF8F8F8);
        pd_fill(c, x + 2, y + 1, 6, 4, 0xE03838);
        pd_fill(c, x + 1, y + 2, 8, 3, 0xE03838);
        pd_fill(c, x + 1, y + 5, 8, 1, ink);
    } else {
        pd_round_rect(c, x + 2, y + 2, 6, 6, 3, pd_dark ? 0x3A3E48 : 0xE0E0E8);
    }
}

static void dex_row(struct pd_canvas* c, int i, int x, int y, int w, bool on) {
    int sp = i + 1;
    bool seen = pd_ds_dex_seen(&st->data, sp), caught = pd_ds_dex_caught(&st->data, sp);
    if (on) pd_fill(c, x - 3, y, w + 6, ROW_H, PD_ROW_SELECTED);
    char num[16];
    snprintf(num, sizeof num, "%s%03d", pd_tr("No."), sp);
    pd_text(c, x, y + 2, num, seen ? PD_LABEL : PD_MUTED, seen ? PD_LABEL_SHADOW : PD_MUTED_SHADOW);
    int nx = x + 58;
    const char* name = seen && st->art ? pd_ds_species_name(&st->names, sp) : "";
    pd_text_fit(c, nx, y + 2, w - (nx - x) - 16, seen ? (*name ? name : "?") : "----------", seen ? PD_VALUE : PD_MUTED,
                seen ? PD_VALUE_SHADOW : PD_MUTED_SHADOW);
    if (seen) dex_mark(c, x + w - 11, y + 4, caught);
}

static void dex_tab(struct pd_library* l, struct pd_canvas* c) {
    (void) l;
    int y = TITLE_Y + TITLE_H + LIB_M;
    if (save_line()) {
        message(c, save_line(), NULL);
        return;
    }
    char head[64], seen[12], caught[12];
    snprintf(seen, sizeof seen, "%d", st->data.dexSeen);
    snprintf(caught, sizeof caught, "%d", st->data.dexCaught);
    snprintf(head, sizeof head, "%s %s   %s %s", pd_tr("SEEN"), seen, pd_tr("CAUGHT"), caught);
    int tf = pd_title_box(c, PAGE_X, y, PAGE_W, 20, PD_TITLE_FILL);
    pd_text_fit(c, PAGE_X + (PAGE_W - pd_text_width(head)) / 2, pd_text_y(y, 20), PAGE_W - 2 * tf - 4, head, PD_TITLE_TEXT, PD_TITLE_SHADOW);
    y += 23;
    int n = st->data.dexLast;
    if (st->dexRow >= n) st->dexRow = n - 1;
    rows(c, y, LIB_H - y - LIB_M, n, st->dexRow, &st->dexScroll, dex_row);
    st->follow = false;
}

int* lib_ds_scroll(void) {
    if (!st || st->detail || st->save != SAVE_OK) return NULL;
    return st->tab == TAB_BAG ? &st->bagScroll : st->tab == TAB_DEX ? &st->dexScroll : NULL;
}

// A Pokémon's moves and item over the tab (A on a place).
static void detail_view(struct pd_library* l, struct pd_canvas* c, const struct pd_ds_mon* m) {
    int y = TITLE_Y + TITLE_H + LIB_M, h = LIB_H - y - LIB_M - BUTTON_H - LIB_M;
    int f = pd_list_box(c, PAGE_X, y, PAGE_W, h);
    int x = PAGE_X + f + 8;
    int place = st->tab == TAB_PARTY ? st->partyCur : st->boxCur;
    draw_mon(c, place, m, x, y + f + 4, 2);
    char name[PD_DS_NAME_BYTES], sp[40], line[64], item[40];
    int tx = x + 72, tw = PAGE_X + PAGE_W - f - 8 - tx;
    pd_text_fit(c, tx, y + f + 4, tw, mon_name(m, name, sizeof name), PD_VALUE, PD_VALUE_SHADOW);
    if (m->egg) line[0] = 0;
    else if (m->level) snprintf(line, sizeof line, "%s%d %s", pd_tr("Lv"), m->level, species_text(m, sp, sizeof sp));
    else snprintf(line, sizeof line, "%s", species_text(m, sp, sizeof sp));
    pd_text_fit(c, tx, y + f + 20, tw, line, PD_LABEL, PD_LABEL_SHADOW);
    if (!m->egg && m->maxHp) {
        ui_hp_bar(c, tx, y + f + 38, tw - 18, m->hp, m->maxHp);
        snprintf(line, sizeof line, "%d/%d", m->hp, m->maxHp);
        pd_text_fit(c, tx, y + f + 47, tw, line, PD_LABEL, PD_LABEL_SHADOW);
    }
    item_text(m, item, sizeof item);
    snprintf(line, sizeof line, "%s  %s", pd_tr("ITEM"), item[0] ? item : pd_tr("NONE"));
    pd_text_fit(c, x, y + f + 72, PAGE_W - 2 * f - 16, line, item[0] ? PD_LABEL : PD_MUTED, item[0] ? PD_LABEL_SHADOW : PD_MUTED_SHADOW);
    int ry = y + f + 92;
    for (int i = 0; i < 4; i++, ry += 18) {
        if (!m->moves[i]) continue;
        char mv[48];
        pd_text_fit(c, x, ry, PAGE_W - 2 * f - 16 - 54, move_text(m->moves[i], mv, sizeof mv), PD_LABEL, PD_LABEL_SHADOW);
        snprintf(line, sizeof line, "%s %d", pd_tr("PP"), m->pp[i]);
        pd_text_right(c, PAGE_X + PAGE_W - f - 8, ry, line, PD_VALUE, PD_VALUE_SHADOW);
    }
    lib_button(c, PAGE_X, LIB_H - LIB_M - BUTTON_H, PAGE_W, BUTTON_H, "BACK", l->pressedHit == HIT_DONE, HIT_DONE);
}

void lib_ds_draw(struct pd_library* l, struct pd_canvas* c) {
    if (!st) return;
    tab_bar(l, c);
    const struct pd_ds_mon* m = cursor_mon();
    if (st->detail && m) {
        detail_view(l, c, m);
        return;
    }
    switch (st->tab) {
    case TAB_PLAY: play_tab(l, c); break;
    case TAB_PARTY: party_tab(l, c); break;
    case TAB_BAG: bag_tab(l, c); break;
    case TAB_DEX: dex_tab(l, c); break;
    case TAB_TRAINER: trainer_tab(l, c); break;
    default: box_tab(l, c); break;
    }
}

// --- the top screen ---

#define TOP_W 400

static void mon_top(struct pd_canvas* c, const struct pd_ds_mon* m) {
    int x = TOP_M, w = TOP_W - 2 * TOP_M, h = TOP_BODY_END - TOP_BODY_Y;
    int f = pd_title_box(c, x, TOP_BODY_Y, w, h, PD_TITLE_FILL);
    int place = st->tab == TAB_PARTY ? st->partyCur : st->boxCur;
    int ix = x + f + 10, iy = TOP_BODY_Y + f + 8;
    draw_mon(c, place, m, ix, iy, 2);
    char name[PD_DS_NAME_BYTES], sp[40], line[64], item[40];
    int tx = ix + 76, tw = x + w - f - 8 - tx, ty = TOP_BODY_Y + f + 6;
    pd_text_fit(c, tx, ty, tw, mon_name(m, name, sizeof name), PD_VALUE, PD_VALUE_SHADOW);
    if (m->egg) line[0] = 0;
    else if (m->level) snprintf(line, sizeof line, "%s%d  %s", pd_tr("Lv"), m->level, species_text(m, sp, sizeof sp));
    else snprintf(line, sizeof line, "%s", species_text(m, sp, sizeof sp));
    pd_text_fit(c, tx, ty + 20, tw, line, PD_LABEL, PD_LABEL_SHADOW);
    if (!m->egg && m->maxHp) {
        ui_hp_bar(c, tx, ty + 42, 70, m->hp, m->maxHp);
        snprintf(line, sizeof line, "%d/%d", m->hp, m->maxHp);
        pd_text(c, tx + 98, ty + 38, line, PD_LABEL, PD_LABEL_SHADOW);
    }
    item_text(m, item, sizeof item);
    snprintf(line, sizeof line, "%s  %s", pd_tr("ITEM"), item[0] ? item : pd_tr("NONE"));
    pd_text_fit(c, tx, ty + 60, tw, line, item[0] ? PD_LABEL : PD_MUTED, item[0] ? PD_LABEL_SHADOW : PD_MUTED_SHADOW);
    int ry = iy + 76;
    for (int i = 0; i < 4; i++, ry += 19) {
        if (!m->moves[i]) continue;
        char mv[48];
        pd_text_fit(c, ix, ry, 190, move_text(m->moves[i], mv, sizeof mv), PD_LABEL, PD_LABEL_SHADOW);
        snprintf(line, sizeof line, "%s %d", pd_tr("PP"), m->pp[i]);
        pd_text(c, ix + 200, ry, line, PD_VALUE, PD_VALUE_SHADOW);
    }
}

static void bag_top(struct pd_canvas* c) {
    int x = TOP_M, w = TOP_W - 2 * TOP_M, h = TOP_BODY_END - TOP_BODY_Y;
    int f = pd_list_box(c, x, TOP_BODY_Y, w, h);
    int lx = x + f + 8, y = TOP_BODY_Y + f + 8, tw = w - 2 * f - 16;
    enum pd_ds_pocket p;
    const struct pd_ds_bag_pocket* bp = shown_pocket(&p);
    char line[64], count[12];
    snprintf(count, sizeof count, "%d", bp->count);
    snprintf(line, sizeof line, "%s  %s", pocket_name(p), count);
    pd_text_fit(c, lx, y, tw, line, PD_MUTED, PD_MUTED_SHADOW);
    if (!bp->count) return;
    const struct pd_ds_item* it = &bp->items[st->bagRow[p] < bp->count ? st->bagRow[p] : 0];
    char name[40];
    pd_text_fit(c, lx, y + 22, tw, item_name(it->id, name, sizeof name), PD_VALUE, PD_VALUE_SHADOW);
    if (p != PD_DS_KEY) {
        snprintf(line, sizeof line, "x%u", (unsigned) it->count);
        pd_text(c, lx, y + 42, line, PD_LABEL, PD_LABEL_SHADOW);
    }
}

static void dex_top(struct pd_canvas* c) {
    int x = TOP_M, w = TOP_W - 2 * TOP_M, h = TOP_BODY_END - TOP_BODY_Y;
    int f = pd_title_box(c, x, TOP_BODY_Y, w, h, PD_TITLE_FILL);
    int sp = st->dexRow + 1;
    bool seen = pd_ds_dex_seen(&st->data, sp), caught = pd_ds_dex_caught(&st->data, sp);
    int ix = x + f + 10, iy = TOP_BODY_Y + f + 8, tx = ix + 76, tw = x + w - f - 8 - tx;
    struct pd_ds_mon m = { 0 };
    m.species = (uint16_t) sp;
    if (seen) draw_mon(c, 0, &m, ix, iy, 2);
    char line[64], num[16];
    snprintf(num, sizeof num, "%s%03d", pd_tr("No."), sp);
    pd_text(c, tx, iy, num, PD_LABEL, PD_LABEL_SHADOW);
    const char* name = seen && st->art ? pd_ds_species_name(&st->names, sp) : "";
    pd_text_fit(c, tx, iy + 20, tw, seen ? (*name ? name : "?") : "----------", seen ? PD_VALUE : PD_MUTED, seen ? PD_VALUE_SHADOW : PD_MUTED_SHADOW);
    const char* mark = caught ? "CAUGHT" : seen ? "SEEN" : "NOT SEEN";
    pd_text(c, tx, iy + 42, pd_tr(mark), caught ? PD_LABEL : PD_MUTED, caught ? PD_LABEL_SHADOW : PD_MUTED_SHADOW);
    int ry = iy + 82;
    char a[12], b[12];
    snprintf(a, sizeof a, "%d", st->data.dexSeen);
    snprintf(b, sizeof b, "%d", st->data.dexCaught);
    pd_text(c, ix, ry, pd_tr("SEEN"), PD_LABEL, PD_LABEL_SHADOW);
    pd_text(c, ix + 92, ry, a, PD_VALUE, PD_VALUE_SHADOW);
    pd_text(c, ix, ry + 20, pd_tr("CAUGHT"), PD_LABEL, PD_LABEL_SHADOW);
    pd_text(c, ix + 92, ry + 20, b, PD_VALUE, PD_VALUE_SHADOW);
    if (st->data.nationalDex) pd_text(c, ix, ry + 40, pd_tr("NATIONAL"), PD_MUTED, PD_MUTED_SHADOW);
    (void) line;
}

static void play_top(struct pd_library* l, struct pd_canvas* c) {
    const struct pd_library_game* g = &l->games[st->game];
    int x = TOP_M, w = TOP_W - 2 * TOP_M, h = TOP_BODY_END - TOP_BODY_Y - 0;
    int f = pd_list_box(c, x, TOP_BODY_Y, w, h);
    int lx = x + f + 8, y = TOP_BODY_Y + f + 8;
    const char* line = save_line();
    if (line) {
        pd_text_fit(c, lx, y, w - 2 * f - 16, line, PD_LABEL, PD_LABEL_SHADOW);
        pd_text_fit(c, lx, y + 20, w - 2 * f - 16, st->save == SAVE_NONE ? pd_tr("Play it once and save in the game.") : pd_tr("PLAY still starts it."),
                    PD_MUTED, PD_MUTED_SHADOW);
        return;
    }
    char text[48];
    pd_text(c, lx, y, pd_tr("PLAYER"), PD_LABEL, PD_LABEL_SHADOW);
    pd_text_fit(c, lx + 92, y, w - 2 * f - 108, st->data.trainer, PD_VALUE, PD_VALUE_SHADOW);
    y += 20;
    pd_text(c, lx, y, pd_tr("MONEY"), PD_LABEL, PD_LABEL_SHADOW);
    snprintf(text, sizeof text, "$%u", (unsigned) st->data.money);
    pd_text_fit(c, lx + 92, y, w - 2 * f - 108, text, PD_VALUE, PD_VALUE_SHADOW);
    y += 20;
    pd_text(c, lx, y, pd_tr("BADGES"), PD_LABEL, PD_LABEL_SHADOW);
    snprintf(text, sizeof text, "%d", st->data.badgeCount);
    pd_text_fit(c, lx + 92, y, w - 2 * f - 108, text, PD_VALUE, PD_VALUE_SHADOW);
    y += 20;
    pd_text(c, lx, y, pd_tr("PLACE"), PD_LABEL, PD_LABEL_SHADOW);
    pd_text_fit(c, lx + 92, y, w - 2 * f - 108, saved_place() ? saved_place() : "-", PD_VALUE, PD_VALUE_SHADOW);
    y += 26;
    int cell = (w - 2 * f - 16) / 6;
    for (int i = 0; i < 6; i++) {
        const struct pd_ds_mon* m = party_mon(i);
        int cx = lx + i * cell, cy = y;
        if (!m) {
            pd_round_rect(c, cx + (cell - 16) / 2, cy + 12, 16, 16, 8, pd_dark ? 0x2A2E36 : 0xE0E0E8);
            continue;
        }
        draw_mon(c, i, m, cx + (cell - 32) / 2, cy, 1);
        if (m->egg) snprintf(text, sizeof text, "%s", pd_tr("EGG"));
        else snprintf(text, sizeof text, "%s%d", pd_tr("Lv"), m->level);
        pd_text(c, cx + (cell - pd_text_width(text)) / 2, cy + 33, text, PD_LABEL, PD_LABEL_SHADOW);
    }
    (void) g;
}

void lib_ds_draw_top(struct pd_library* l, struct pd_canvas* c) {
    if (!st) return;
    const struct pd_library_game* g = &l->games[st->game];
    pd_look_apply(NULL, l->settings);
    lib_page_backdrop(c);
    lib_top_title(c, 0, g->title, "DS");
    const struct pd_ds_mon* m = cursor_mon();
    if (m) mon_top(c, m);
    else if (st->save == SAVE_OK && st->tab == TAB_BAG) bag_top(c);
    else if (st->save == SAVE_OK && st->tab == TAB_DEX) dex_top(c);
    else if (st->tab == TAB_PLAY || st->tab == TAB_TRAINER || st->save != SAVE_OK) play_top(l, c);
    else {
        int f = pd_list_box(c, TOP_M, TOP_BODY_Y, TOP_W - 2 * TOP_M, TOP_BODY_END - TOP_BODY_Y);
        pd_text(c, TOP_M + f + 8, TOP_BODY_Y + f + 8, pd_tr("An empty place."), PD_MUTED, PD_MUTED_SHADOW);
    }
    const char* hint = st->save != SAVE_OK && st->tab != TAB_PLAY ? "SELECT: TABS   B: BACK"
                       : st->tab == TAB_PLAY ? "A: PLAY   SELECT: TABS   B: BACK"
                       : st->detail         ? "B: BACK   L R: NEXT"
                       : st->tab == TAB_BOXES ? "A: DETAILS   L R: BOX   SELECT: TABS   B: BACK"
                       : st->tab == TAB_PARTY ? "A: DETAILS   SELECT: TABS   B: BACK"
                       : st->tab == TAB_BAG   ? "L R: POCKETS   SELECT: TABS   B: BACK"
                                              : "SELECT: TABS   B: BACK";
    lib_hint_bar(c, l->notice[0] ? l->notice : hint);
}

// --- input ---

static void step_tab(struct pd_library* l, int step) {
    st->tab = (st->tab + step + TABS) % TABS;
    st->detail = false;
    memset(st->iconKey, 0, sizeof st->iconKey);
    l->dirty = true;
}

static void step_pocket(int step) {
    const enum pd_ds_pocket* list;
    int n = pockets(&list);
    st->pocket = (st->pocket + step + n) % n;
    st->bagScroll = 0;
    st->follow = true;
}

// UP / DOWN a row, LEFT / RIGHT a page; the list's ends stop it.
static void step_row(int* row, int n, int dx, int dy) {
    int page = (LIB_H - TITLE_Y - TITLE_H - 3 * LIB_M - 23) / ROW_H - 1;
    *row += dy + dx * page;
    if (*row >= n) *row = n - 1;
    if (*row < 0) *row = 0;
    st->follow = true;
}

static void step_box(int step) {
    if (st->save != SAVE_OK || st->data.boxCount < 1) return;
    st->box = (st->box + step + st->data.boxCount) % st->data.boxCount;
    memset(st->iconKey, 0, sizeof st->iconKey);
}

static void play(struct pd_library* l) {
    l->picked = st->game;
}

static void move_cursor(int* cur, int cols, int slots, int dx, int dy) {
    int x = *cur % cols + dx, y = *cur / cols + dy, rows = slots / cols;
    if (x < 0) x = cols - 1;
    if (x >= cols) x = 0;
    if (y < 0) y = rows - 1;
    if (y >= rows) y = 0;
    *cur = y * cols + x;
}

static void step_mon(struct pd_library* l, int step) {
    int slots = st->tab == TAB_PARTY ? PARTY_COLS * PARTY_ROWS : PD_DS_BOX_SLOTS;
    int* cur = st->tab == TAB_PARTY ? &st->partyCur : &st->boxCur;
    for (int i = 0; i < slots; i++) {
        *cur = (*cur + step + slots) % slots;
        if (cursor_mon()) break;
    }
    l->dirty = true;
}

void lib_ds_keys(struct pd_library* l, unsigned down) {
    if (!st) return;
    l->dirty = true;
    if (down & PD_LIB_SELECT) {
        step_tab(l, 1);
        return;
    }
    if (st->detail) {
        if (down & PD_LIB_B) st->detail = false;
        else if (down & PD_LIB_L) step_mon(l, -1);
        else if (down & PD_LIB_R) step_mon(l, 1);
        return;
    }
    if (down & PD_LIB_B) {
        lib_ds_close(l);
        return;
    }
    int dx = !!(down & PD_LIB_RIGHT) - !!(down & PD_LIB_LEFT), dy = !!(down & PD_LIB_DOWN) - !!(down & PD_LIB_UP);
    if (st->tab == TAB_PLAY) {
        if (down & PD_LIB_A) play(l);
        if (down & PD_LIB_L) step_tab(l, -1);
        if (down & PD_LIB_R) step_tab(l, 1);
    } else if (st->tab == TAB_PARTY) {
        if (dx || dy) move_cursor(&st->partyCur, PARTY_COLS, PARTY_COLS * PARTY_ROWS, dx, dy);
        if ((down & PD_LIB_A) && cursor_mon()) st->detail = true;
        if (down & PD_LIB_L) step_tab(l, -1);
        if (down & PD_LIB_R) step_tab(l, 1);
    } else if (st->tab == TAB_BAG && st->save == SAVE_OK) {
        enum pd_ds_pocket p;
        const struct pd_ds_bag_pocket* bp = shown_pocket(&p);
        if ((dx || dy) && bp->count) step_row(&st->bagRow[p], bp->count, dx, dy);
        if (down & PD_LIB_L) step_pocket(-1);
        if (down & PD_LIB_R) step_pocket(1);
    } else if (st->tab == TAB_DEX && st->save == SAVE_OK) {
        if (dx || dy) step_row(&st->dexRow, st->data.dexLast, dx, dy);
        if (down & PD_LIB_L) step_tab(l, -1);
        if (down & PD_LIB_R) step_tab(l, 1);
    } else if (st->tab == TAB_BOXES) {
        if (dx || dy) move_cursor(&st->boxCur, BOX_COLS, PD_DS_BOX_SLOTS, dx, dy);
        if ((down & PD_LIB_A) && cursor_mon()) st->detail = true;
        if (down & PD_LIB_L) step_box(-1);
        if (down & PD_LIB_R) step_box(1);
    } else {
        if (down & PD_LIB_L) step_tab(l, -1);
        if (down & PD_LIB_R) step_tab(l, 1);
    }
}

void lib_ds_tap(struct pd_library* l, int hit) {
    if (!st) return;
    l->dirty = true;
    if (hit >= HIT_TAB && hit < HIT_TAB + TABS) {
        if (hit - HIT_TAB != st->tab) step_tab(l, hit - HIT_TAB - st->tab);
        return;
    }
    if (st->detail) {
        if (hit == HIT_DONE) st->detail = false;
        return;
    }
    if (hit == HIT_BUTTON && st->tab == TAB_PLAY) play(l);
    else if (hit == HIT_BOX_PREV && st->tab == TAB_BOXES) step_box(-1);
    else if (hit == HIT_BOX_NEXT && st->tab == TAB_BOXES) step_box(1);
    else if (hit == HIT_BOX_PREV && st->tab == TAB_BAG) step_pocket(-1);
    else if (hit == HIT_BOX_NEXT && st->tab == TAB_BAG) step_pocket(1);
    else if (hit >= HIT_ROW && hit < HIT_ROW + PD_DS_DEX_MAX && st->save == SAVE_OK && (st->tab == TAB_BAG || st->tab == TAB_DEX)) {
        enum pd_ds_pocket p;
        shown_pocket(&p);
        if (st->tab == TAB_BAG) st->bagRow[p] = hit - HIT_ROW;
        else st->dexRow = hit - HIT_ROW;
    }
    else if (hit >= HIT_SLOT && hit < HIT_SLOT + PD_DS_BOX_SLOTS && (st->tab == TAB_PARTY || st->tab == TAB_BOXES)) {
        int* cur = st->tab == TAB_PARTY ? &st->partyCur : &st->boxCur;
        int i = hit - HIT_SLOT;
        if (st->tab == TAB_PARTY && i >= PARTY_COLS * PARTY_ROWS) return;
        if (i == *cur && cursor_mon()) st->detail = true;
        *cur = i;
    }
}
