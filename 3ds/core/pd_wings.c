// HUD > LAYOUT's WINGS (pd_wings.h): the layout, the party wing, the field wing and the bars. The battle wing is in
// pd_ui_battle.c, beside the BATTLE tab's cards it reuses. The party cards, the empty places' Poke Ball outlines, the
// HERE list and QUICK BAG follow a contributor's fork of the Linux host (its pd_ui_panels.c / pd_ui_map.c wings).
#include <stdio.h>
#include <string.h>

#include "pd_dex.h"
#include "pd_guide.h"
#include "pd_gb_world.h"
#include "pd_icon.h"
#include "pd_map.h"
#include "pd_tables.h"
#include "pd_ui_internal.h"
#include "pd_wings.h"

#define LINE pd_lh(16)
#define CARD_R 4 // a card's corner
#define PAD 4    // inside a wing's window, past its frame

/* ---- the layout ---- */

static int gcd(int a, int b) {
    while (b) {
        int t = a % b;
        a = b;
        b = t;
    }
    return a;
}

static bool layout_with(int pw, int ph, int fw, int fh, int G, int v, int m, int least, struct pd_wings_layout* o) {
    const int u = gcd(G, v);
    const int W = pw / u, H = ph / u;
    if (W > PD_WINGS_MAX_W || H > PD_WINGS_MAX_H) return false;
    struct pd_wings_layout L;
    memset(&L, 0, sizeof L);
    L.w = W;
    L.h = H;
    L.unit = u;
    L.gameScale = G / u;
    L.scale = v / u;
    L.gameW = fw * L.gameScale;
    L.gameH = fh * L.gameScale;
    L.gameX = (W - L.gameW) / 2;
    L.gameY = (H - L.gameH) / 2;
    const int s = L.scale;
    L.sideW = L.gameX / s - 2 * m;
    if (L.sideW < least) return false;
    L.sideH = H / s - 2 * m;
    L.leftX = (L.gameX - L.sideW * s) / 2;
    L.rightX = L.gameX + L.gameW + (W - L.gameX - L.gameW - L.sideW * s) / 2;
    L.sideY = (H - L.sideH * s) / 2;
    // The bars: across the game's width, where the room over it holds a line and its frame (and isn't a sliver of the
    // screen: at least 8% of its height or 48 of its pixels).
    const int room = L.gameY / s - 2 * m, screenRoom = L.gameY * u, want = ph * 8 / 100 < 48 ? ph * 8 / 100 : 48;
    if (room >= 20 && screenRoom >= want) {
        L.barH = room < 28 ? room : 28;
        L.barW = L.gameW / s;
        L.barX = L.gameX + (L.gameW - L.barW * s) / 2;
        L.topY = (L.gameY - L.barH * s) / 2;
        L.bottomY = L.gameY + L.gameH + (H - L.gameY - L.gameH - L.barH * s) / 2;
    }
    *o = L;
    return true;
}

bool pd_wings_layout(int pw, int ph, int fw, int fh, struct pd_wings_layout* o) {
    if (pw <= 0 || ph <= 0 || fw <= 0 || fh <= 0) return false;
    // The companion's own scale on this screen (the largest that leaves it 320x240): the wings are drawn at that, or as
    // close under it as the room beside the game allows, never under half of it.
    int comp = pw / 320 < ph / 240 ? pw / 320 : ph / 240;
    if (comp < 1) comp = 1;
    const int vmin = (comp + 1) / 2 < 1 ? 1 : (comp + 1) / 2;
    const int maxG = pw / fw < ph / fh ? pw / fw : ph / fh;
    for (int G = maxG; G >= 1 && fh * G * 100 >= ph * 55; G--) {
        const int wing = (pw - fw * G) / 2;
        int vmax = wing / (PD_WINGS_MIN + 2 * PD_WINGS_MARGIN);
        if (vmax > comp) vmax = comp;
        for (int v = vmax; v >= vmin; v--)
            if (layout_with(pw, ph, fw, fh, G, v, PD_WINGS_MARGIN, PD_WINGS_MIN, o)) return true;
    }
    return false;
}

bool pd_wings_layout_3ds(int fw, int fh, struct pd_wings_layout* o) {
    // A margin of one pixel: a GBA game at 1x leaves 80 a side.
    return layout_with(400, 240, fw, fh, 1, 1, 1, 78, o);
}

int pd_wings_hit(const struct pd_wings_hits* h, int x, int y) {
    for (int i = h->n - 1; i >= 0; i--)
        if (x >= h->at[i].x && y >= h->at[i].y && x < h->at[i].x + h->at[i].w && y < h->at[i].y + h->at[i].h) return h->at[i].id;
    return -1;
}

static void add_hit(struct pd_wings_hits* h, int x, int y, int w, int hh, int id) {
    if (!h || h->n >= PD_WINGS_HITS) return;
    h->at[h->n].x = x;
    h->at[h->n].y = y;
    h->at[h->n].w = w;
    h->at[h->n].h = hh;
    h->at[h->n].id = id;
    h->n++;
}

/* ---- pieces ---- */

static int luma(uint32_t c) { return (int)((c >> 16 & 0xFF) * 3 + (c >> 8 & 0xFF) * 6 + (c & 0xFF)) / 10; }

// A wing's window: the title window's frame round the whole picture. Returns the frame's width.
static int window(struct pd_canvas* c) {
    memset(c->px, 0, pd_area_pixels(c, c->w, c->h) * sizeof *c->px);
    return pd_title_box(c, 0, 0, c->w, c->h, PD_TITLE_FILL);
}

// A card: the list's fill in a rounded edge a shade off it, an accent stripe down the left (0 = none).
static void card(struct pd_canvas* c, int x, int y, int w, int h, uint32_t accent) {
    const uint32_t fill = PD_LIST_FILL;
    const uint32_t edge = luma(fill) < 128 ? pd_mix(fill, 0xFFFFFF, 48) : pd_mix(fill, 0x000000, 40);
    pd_round_rect(c, x, y, w, h, CARD_R, edge);
    pd_round_rect(c, x + 1, y + 1, w - 2, h - 2, CARD_R - 1, fill);
    if (accent && h > 10) pd_round_rect(c, x + 2, y + 4, 2, h - 8, 1, accent);
}

// An empty party place's Poke Ball, drawn as an outline (12 x 12).
static void empty_ball(struct pd_canvas* c, int x, int y, uint32_t ink, uint32_t back) {
    pd_soft_rect(c, x, y, 12, 12, 6, ink);
    pd_soft_rect(c, x + 1, y + 1, 10, 10, 5, back);
    pd_fill(c, x + 1, y + 5, 10, 2, ink);
    pd_soft_rect(c, x + 4, y + 4, 4, 4, 2, ink);
    pd_fill(c, x + 5, y + 5, 2, 2, back);
}

// A heading in the value colour, a count (or other short text) at the right.
static void heading(struct pd_canvas* c, int x, int y, int w, const char* label, const char* count) {
    const int cw = count && *count ? pd_text_width(count) : 0;
    pd_text_fit(c, x, y, cw ? w - cw - 6 : w, pd_tr(label), PD_VALUE, PD_VALUE_SHADOW);
    if (cw) pd_text_right(c, x + w, y, count, PD_LABEL, PD_LABEL_SHADOW);
}

// A tick, 7 x 6.
static void tick(struct pd_canvas* c, int x, int y, uint32_t ink) {
    for (int i = 0; i < 3; i++) pd_fill(c, x + i, y + 3 + i, 2, 1, ink);
    for (int i = 0; i < 5; i++) pd_fill(c, x + 3 + i, y + 4 - i, 2, 1, ink);
}

// The 3DS's wings (238 tall): no headings the eye doesn't need, so six party places, the area's kinds and the moves fit.
static bool is_short(const struct pd_canvas* c) { return c->h < PD_WINGS_SHORT; }

// An HP bar without its HP tag, for a narrow wing: the frame and the fill, 6 tall.
void ui_wing_bar(struct pd_canvas* c, int x, int y, int w, int hp, int maxHp) {
    pd_round_rect(c, x, y, w, 6, 2, pd_cur->frameDark);
    pd_round_rect(c, x + 1, y + 1, w - 2, 4, 1, 0x506858);
    int fill = maxHp > 0 ? hp * (w - 2) / maxHp : 0;
    if (!fill && hp > 0) fill = 1;
    if (fill > w - 2) fill = w - 2;
    const uint32_t ink = maxHp > 0 && hp * 5 <= maxHp ? 0xF85838 : maxHp > 0 && hp * 2 <= maxHp ? 0xF8C030 : 0x58D080;
    if (fill > 0) pd_round_rect(c, x + 1, y + 1, fill, 4, 1, ink);
}

/* ---- the party wing ---- */

void pd_wings_party(struct pd_canvas* c, const struct pd_game* g, const struct pd_snapshot* s, struct pd_wings_hits* hits) {
    ui_game = g;
    const int f = window(c);
    const int x = f + PAD, w = c->w - 2 * (f + PAD), bottom = c->h - f - PAD;
    int y = f + 3;
    add_hit(hits, 0, 0, c->w, c->h, PD_WINGS_HIT_PARTY);
    const bool tight = is_short(c), narrow = c->w < PD_WINGS_NARROW;
    if (!tight) {
        heading(c, x, y, w, "PARTY", NULL);
        y += LINE + 3;
    }
    if (!s->valid || s->partyCount <= 0) {
        pd_text_wrap(c, x, y, w, LINE, 2, pd_tr("NO PARTY YET"), PD_MUTED, PD_MUTED_SHADOW);
        return;
    }
    // A card a place, the six sharing the wing's height (at least the icon's): the icon, the name, then the level with
    // the HP numbers and the bar under them; a short card puts the level before the bar and leaves the numbers out.
    const int gap = tight ? 2 : 4, rowMin = PD_ICON + (tight ? 2 : 4);
    int rowH = (bottom - y + gap) / PD_PARTY_SIZE;
    if (rowH < rowMin + gap) rowH = rowMin + gap;
    if (rowH > 2 * PD_ICON + 8) rowH = 2 * PD_ICON + 8;
    const int cardH = rowH - gap;
    // tall: the name, the level, the bar, the HP numbers each a line; else the numbers beside the level where they fit.
    const bool tall = cardH >= 3 * LINE + 4;
    const uint32_t ink = luma(PD_TITLE_FILL) < 128 ? pd_mix(PD_TITLE_FILL, 0xFFFFFF, 60) : pd_mix(PD_TITLE_FILL, 0x000000, 60);
    char buf[40];
    for (int i = 0; i < PD_PARTY_SIZE && y + cardH <= bottom; i++, y += rowH) {
        if (i >= s->partyCount) { // an empty place: an outline card, a Poke Ball's outline where the icon would be
            pd_round_rect(c, x, y, w, cardH, CARD_R, ink);
            pd_round_rect(c, x + 1, y + 1, w - 2, cardH - 2, CARD_R - 1, PD_TITLE_FILL);
            empty_ball(c, x + 6 + (PD_ICON - 12) / 2, y + (cardH - 12) / 2, ink, PD_TITLE_FILL);
            continue;
        }
        const struct pd_mon* m = &s->party[i];
        const bool egg = m->species == PD_SPECIES_EGG;
        const bool fainted = !egg && m->maxHp > 0 && m->hp == 0;
        int t1 = PD_TYPE_NONE, t2 = PD_TYPE_NONE;
        if (!egg && g) pd_species_type_pair(g, m->species, &t1, &t2);
        const uint32_t accent = egg || t1 == PD_TYPE_NONE ? 0 : ui_type_color(t1);
        card(c, x, y, w, cardH, fainted ? pd_mix(accent, PD_LIST_FILL, 160) : accent);
        add_hit(hits, x, y, w, cardH, PD_WINGS_HIT_SLOT + i);
        const int iconX = x + 6, iconY = y + (cardH - PD_ICON) / 2;
        pd_clip(c, x + 1, y + 1, w - 2, cardH - 2);
        if (!pd_draw_mon_icon_shiny(c, g, m->species, m->shiny, iconX, iconY, 1, fainted)) ui_ball(c, iconX + 12, y + cardH / 2 - 4, true);
        pd_unclip(c);
        int tx = iconX + PD_ICON + 2;
        const int right = x + w - 5;
        if (narrow) { // no room for a name worth reading: the level, the bar and a status beside the icon
            if (egg) continue;
            char lv[12];
            snprintf(lv, sizeof(lv), "%d", m->level);
            tx = iconX + PD_ICON - 3;
            const char* status = pd_status_label(m->status);
            const int top = y + (cardH - LINE - 8 - (*status ? LINE : 0)) / 2;
            const int lx = tx + pd_text(c, tx, top, pd_tr("Lv"), PD_MUTED, PD_MUTED_SHADOW);
            pd_text(c, lx, top, lv, m->shiny ? 0xF8C830 : PD_LABEL, PD_LABEL_SHADOW);
            ui_wing_bar(c, tx, top + LINE + 1, right + 2 - tx, m->hp, m->maxHp);
            if (*status) ui_status_badge(c, tx, top + LINE + 9, m->status);
            continue;
        }
        const char* name = m->nickname[0] || !g ? m->nickname : pd_species_name(g, m->species, buf, sizeof(buf));
        const int starW = m->shiny ? pd_text_width("*") + 2 : 0;
        if (pd_text_width(name) + starW > right - tx) tx = iconX + PD_ICON - 4; // a long name takes the icon's clear edge
        const int lines = egg ? 1 : tall ? 4 : 3;
        int ty = y + (cardH - (lines == 4 ? 3 * LINE + 6 : lines == 3 ? 2 * LINE + 9 : LINE)) / 2;
        const int nameW = pd_text_fit(c, tx, ty, right - tx - starW, name, PD_LABEL, PD_LABEL_SHADOW);
        if (m->shiny) pd_text(c, tx + nameW + 2, ty, "*", 0xF8C830, PD_LABEL_SHADOW);
        if (egg) continue;
        char lv[12], hp[16];
        snprintf(lv, sizeof(lv), "%d", m->level);
        snprintf(hp, sizeof(hp), "%d/%d", m->hp, m->maxHp);
        ty += LINE;
        int lx = tx + pd_text(c, tx, ty, pd_tr("Lv"), PD_MUTED, PD_MUTED_SHADOW);
        lx += pd_text(c, lx, ty, lv, PD_LABEL, PD_LABEL_SHADOW) + 4;
        const char* status = pd_status_label(m->status);
        if (*status) {
            ui_status_badge(c, lx, ty + 2, m->status);
            lx += pd_text_width(status) + 10;
        }
        // The bar its own line under the level, the numbers at the level's right where they clear it, else under the bar.
        const bool besideLevel = lx + pd_text_width(hp) <= right;
        if (besideLevel) pd_text_right(c, right, ty, hp, PD_MUTED, PD_MUTED_SHADOW);
        const int barW = right - tx - 18;
        if (barW >= 12) ui_hp_bar(c, tx, ty + LINE + 1, barW, m->hp, m->maxHp);
        if (tall && !besideLevel) pd_text_right(c, right, ty + LINE + 8, hp, PD_MUTED, PD_MUTED_SHADOW);
    }
}

/* ---- the field wing ---- */

#define WILD_MAX 24
struct wild_row {
    int species, minLv, maxLv;
    bool caught;
};

// This area's wild kinds over every method, merged per species (lowest and highest level), in the guide's order.
static int wild_rows(const struct pd_game* g, const struct pd_snapshot* s, struct wild_row* out, int* caught) {
    *caught = 0;
    if (!g->cfg || (!g->cfg->gb && !g->cfg->wildHeaders)) return 0;
    static struct pd_wild_set w;
    if (!pd_wild_here(g, s, &w)) return 0;
    int n = 0;
    for (int m = 0; m < PD_WILD_METHODS; m++)
        for (int i = 0; i < w.count[m]; i++) {
            const struct pd_wild* e = &w.mons[m][i];
            int k = 0;
            while (k < n && out[k].species != e->species) k++;
            if (k < n) {
                if (e->minLv < out[k].minLv) out[k].minLv = e->minLv;
                if (e->maxLv > out[k].maxLv) out[k].maxLv = e->maxLv;
                continue;
            }
            if (n >= WILD_MAX) continue;
            out[n].species = e->species;
            out[n].minLv = e->minLv;
            out[n].maxLv = e->maxLv;
            out[n].caught = pd_dex_caught(s, pd_dex_national(g, e->species));
            *caught += out[n].caught;
            n++;
        }
    return n;
}

static char upper(char ch) { return ch >= 'a' && ch <= 'z' ? (char) (ch - 32) : ch; }
static bool name_has(const char* name, const char* part) { // case aside (strncasecmp isn't C11)
    for (; name && *name; name++) {
        size_t k = 0;
        while (part[k] && name[k] && upper(name[k]) == upper(part[k])) k++;
        if (!part[k]) return true;
    }
    return false;
}

// The bag's balls, healing items and repellents (each -1 when the bag isn't read). By the items' names in the game's own
// words: the English games' (other languages count the balls alone).
static void quick_bag(const struct pd_game* g, const struct pd_snapshot* s, int* balls, int* heal, int* repel) {
    *balls = *heal = *repel = -1;
    if (!s->valid || !s->bagOk) return;
    *balls = *heal = *repel = 0;
    static const char* const HEALING[] = { "POTION", "RESTORE", "FRESH WATER", "SODA POP", "LEMONADE", "MOOMOO",
                                           "BERRY JUICE", "ENERGYPOWDER", "ENERGY POWDER", "ENERGY ROOT", "REVIVE" };
    for (int p = 0; p < PD_POCKET_COUNT; p++) {
        const struct pd_pocket_items* pk = &s->bag[p];
        for (int i = 0; i < pk->count && i < PD_POCKET_SLOTS; i++) {
            const int id = pk->items[i].id, q = pk->items[i].quantity;
            if (!id || !q) continue;
            if (p == PD_POCKET_BALLS) {
                *balls += q;
                continue;
            }
            if (p == PD_POCKET_KEY || p == PD_POCKET_TMHM || p == PD_POCKET_BERRIES || p == PD_POCKET_MAIL) continue;
            const char* name = pd_item_name(g, id);
            if (!name || !*name) continue;
            if (name_has(name, "REPEL")) {
                *repel += q;
                continue;
            }
            bool healing = false;
            for (size_t k = 0; !healing && k < sizeof HEALING / sizeof HEALING[0]; k++) healing = name_has(name, HEALING[k]);
            if (healing) *heal += q;
        }
    }
}

// The region map round the player's head (the HUD's minimap), mw x mh.
static void minimap(struct pd_canvas* c, const struct pd_game* g, const struct pd_snapshot* s, int x, int y, int mw, int mh) {
    const struct pd_map_art* a = pd_map_art(g);
    int page = -1, tx = 0, ty = 0;
    pd_round_rect(c, x - 1, y - 1, mw + 2, mh + 2, 2, pd_cur->frameDark);
    pd_fill(c, x, y, mw, mh, a && a->hasBackdrop ? a->backdrop : 0x283040);
    if (!a || !pd_map_player_tile(g, s, &page, &tx, &ty) || page < 0 || page >= a->pages) return;
    const int cx = tx * 8 + 4, cy = ty * 8 + 4;
    int left = cx - mw / 2, top = cy - mh / 2;
    if (left > a->w - mw) left = a->w - mw;
    if (top > a->h - mh) top = a->h - mh;
    if (left < 0) left = 0;
    if (top < 0) top = 0;
    const uint32_t* px = a->page[page];
    for (int yy = 0; yy < mh && top + yy < a->h; yy++)
        for (int xx = 0; xx < mw && left + xx < a->w; xx++) {
            const uint32_t p = px[(top + yy) * a->w + left + xx];
            if (p != PD_MAP_CLEAR) pd_fill(c, x + xx, y + yy, 1, 1, p & 0xFFFFFF);
        }
    const int gender = s->gender == 1 ? 1 : 0;
    if (a->hasHead[gender])
        for (int yy = 0; yy < 16; yy++)
            for (int xx = 0; xx < 16; xx++) {
                const uint32_t p = a->head[gender][yy * 16 + xx];
                const int dx = cx - 8 - left + xx, dy = cy - 8 - top + yy;
                if (p != PD_MAP_CLEAR && dx >= 0 && dx < mw && dy >= 0 && dy < mh) pd_fill(c, x + dx, y + dy, 1, 1, p & 0xFFFFFF);
            }
}

static int dex_counts(const struct pd_snapshot* s, int* caught) {
    int seen = 0;
    *caught = 0;
    if (!s->dexOk || s->dexCount <= 0) return -1;
    for (int i = 0; i < s->dexCount && i / 8 < PD_DEX_BYTES; i++) {
        seen += s->dexSeen[i / 8] >> (i % 8) & 1;
        *caught += s->dexCaught[i / 8] >> (i % 8) & 1;
    }
    return seen;
}

#define HERE_ROW 22
#define BAG_ROW pd_lh(16)
#define BUTTON_H 22

static void button(struct pd_canvas* c, int x, int y, int w, int h, const char* label, bool lit) {
    pd_round_rect(c, x, y, w, h, 3, pd_cur->frameDark);
    pd_round_rect(c, x + 1, y + 1, w - 2, h - 2, 2, lit ? 0xD04030 : PD_LIST_FILL);
    pd_text_fit(c, x + (w - (pd_text_width(label) < w - 6 ? pd_text_width(label) : w - 6)) / 2, pd_text_y(y, h), w - 6, label,
                lit ? 0xFFFFFF : PD_LABEL, lit ? 0x802018 : PD_LABEL_SHADOW);
}

// A count's row: its label, the number at the right.
static void count_row(struct pd_canvas* c, int x, int y, int w, const char* label, int n, bool lit) {
    char v[16];
    snprintf(v, sizeof(v), "%d", n);
    pd_text_fit(c, x, y, w - pd_text_width(v) - 4, pd_tr(label), lit ? PD_VALUE : PD_LABEL, lit ? PD_VALUE_SHADOW : PD_LABEL_SHADOW);
    pd_text_right(c, x + w, y, v, lit ? PD_VALUE : PD_LABEL, lit ? PD_VALUE_SHADOW : PD_LABEL_SHADOW);
}

// The field wing's lower half on a short wing: this area's kinds as icons (a caught one whole, the rest faded), then the
// balls, a working Repel's steps and the hunt's count.
static void field_short(struct pd_canvas* c, const struct pd_game* g, const struct pd_snapshot* s, const struct pd_wings_info* info,
                        int x, int y, int w, int bottom) {
    const bool repel = info && info->repelSteps > 0, hunting = info && info->huntCount >= 0;
    const int foot = (s->bagOk + repel + hunting) * LINE;
    struct wild_row rows[WILD_MAX];
    int here = 0, kinds = wild_rows(g, s, rows, &here);
    enum { CELL = 24 }; // an icon's drawing is in its lower 24 rows
    const int cols = w / PD_ICON > 0 ? w / PD_ICON : 1, colW = w / cols;
    if (kinds > 0 && y + LINE + CELL <= bottom - foot) {
        char line[24];
        snprintf(line, sizeof(line), "%d/%d", here, kinds);
        heading(c, x, y, w, "HERE", line);
        y += LINE + 1;
        const int fit = (bottom - foot - y) / CELL * cols;
        for (int i = 0; i < kinds && i < fit; i++) {
            const int cx = x + i % cols * colW + (colW - PD_ICON) / 2, cy = y + i / cols * CELL;
            pd_clip(c, cx, cy, PD_ICON, CELL);
            pd_draw_mon_icon(c, g, rows[i].species, cx, cy + CELL - PD_ICON + 1, !rows[i].caught);
            pd_unclip(c);
        }
    }
    y = bottom - foot;
    if (s->bagOk) {
        int balls, heal, repels;
        quick_bag(g, s, &balls, &heal, &repels);
        count_row(c, x, y, w, "BALLS", balls, false);
        y += LINE;
    }
    if (repel) {
        count_row(c, x, y, w, "REPEL", info->repelSteps, true);
        y += LINE;
    }
    if (hunting) count_row(c, x, y, w, "HUNT", info->huntCount, true);
}

void pd_wings_field(struct pd_canvas* c, const struct pd_game* g, const struct pd_snapshot* s, const struct pd_wings_info* info,
                    struct pd_wings_hits* hits) {
    ui_game = g;
    const int f = window(c);
    const int x = f + PAD, w = c->w - 2 * (f + PAD);
    int y = f + 3, bottom = c->h - f - PAD;
    add_hit(hits, 0, 0, c->w, c->h, PD_WINGS_HIT_MAP);
    // The buttons at the foot first, so the sections above know their room.
    const bool save = info && info->saveButton, close = info && info->closeButton;
    if (save || close) {
        const char* closeLabel = pd_tr(info->closeArmed ? "SURE?" : "CLOSE GAME");
        const char* saveLabel = pd_tr("SAVE STATE");
        const bool side = save && close && pd_text_width(saveLabel) + pd_text_width(closeLabel) + 20 <= w;
        if (side) {
            const int bw = (w - 4) / 2;
            bottom -= BUTTON_H;
            button(c, x, bottom, bw, BUTTON_H, saveLabel, false);
            add_hit(hits, x, bottom, bw, BUTTON_H, PD_WINGS_HIT_SAVE);
            button(c, x + w - bw, bottom, bw, BUTTON_H, closeLabel, info->closeArmed);
            add_hit(hits, x + w - bw, bottom, bw, BUTTON_H, PD_WINGS_HIT_CLOSE);
        } else {
            if (close) {
                bottom -= BUTTON_H;
                button(c, x, bottom, w, BUTTON_H, closeLabel, info->closeArmed);
                add_hit(hits, x, bottom, w, BUTTON_H, PD_WINGS_HIT_CLOSE);
                bottom -= 4;
            }
            if (save) {
                bottom -= BUTTON_H;
                button(c, x, bottom, w, BUTTON_H, saveLabel, false);
                add_hit(hits, x, bottom, w, BUTTON_H, PD_WINGS_HIT_SAVE);
            }
        }
        bottom -= 6;
    }
    // The place, then the map round the player.
    const char* place = pd_mapsec_name(g, s->mapsec);
    if (!place || !*place) place = pd_tr("MAP");
    pd_text_fit(c, x, y, w, place, PD_VALUE, PD_VALUE_SHADOW);
    y += LINE + 2;
    if (pd_map_art(g)) {
        int mh = w * 2 / 3;
        if (mh > (bottom - y) / 3) mh = (bottom - y) / 3;
        if (mh >= 24) {
            minimap(c, g, s, x + 1, y + 1, w - 2, mh);
            y += mh + 6;
        }
    }
    char line[48];
    int caught, seen = dex_counts(s, &caught);
    if (seen >= 0 && y + 2 * LINE <= bottom) {
        // The label, its numbers beside it where they fit, else under it.
        snprintf(line, sizeof(line), "%d/%d", caught, seen);
        const char* label = pd_tr("CAUGHT / SEEN");
        if (is_short(c) && pd_text_width(label) + 6 + pd_text_width(line) > w) label = pd_tr("DEX");
        if (pd_text_width(label) + 6 + pd_text_width(line) <= w) {
            heading(c, x, y, w, label, line);
        } else {
            heading(c, x, y, w, label, NULL);
            y += LINE;
            pd_text_right(c, x + w, y, line, PD_LABEL, PD_LABEL_SHADOW);
        }
        y += LINE + 4;
    }
    // QUICK BAG under HERE: its room is kept first.
    const bool hunting = info && info->huntCount >= 0;
    if (is_short(c)) {
        field_short(c, g, s, info, x, y, w, bottom);
        return;
    }
    const int bagH = s->bagOk ? 4 * BAG_ROW + (info && info->repelSteps > 0 ? BAG_ROW : 0) + (hunting ? BAG_ROW : 0) + 4 : 0;
    struct wild_row rows[WILD_MAX];
    int here = 0, kinds = wild_rows(g, s, rows, &here);
    if (kinds > 0 && y + LINE + HERE_ROW <= bottom - bagH) {
        snprintf(line, sizeof(line), "%d/%d", here, kinds);
        heading(c, x, y, w, "HERE", line);
        y += LINE;
        const int fit = (bottom - bagH - y) / HERE_ROW;
        for (int i = 0; i < kinds && i < fit; i++, y += HERE_ROW) {
            pd_clip(c, x, y, PD_ICON, HERE_ROW);
            pd_draw_mon_icon(c, g, rows[i].species, x, y + HERE_ROW - PD_ICON + 2, !rows[i].caught);
            pd_unclip(c);
            char lv[24];
            if (rows[i].minLv > 0 && rows[i].maxLv > rows[i].minLv)
                snprintf(lv, sizeof(lv), "%s%d-%d", pd_tr("Lv"), rows[i].minLv % 1000, rows[i].maxLv % 1000);
            else if (rows[i].minLv > 0)
                snprintf(lv, sizeof(lv), "%s%d", pd_tr("Lv"), rows[i].minLv % 1000);
            else
                lv[0] = 0;
            pd_text_fit(c, x + PD_ICON + 2, pd_text_y(y, HERE_ROW), w - PD_ICON - 14, lv, rows[i].caught ? PD_LABEL : PD_MUTED,
                        rows[i].caught ? PD_LABEL_SHADOW : PD_MUTED_SHADOW);
            if (rows[i].caught) tick(c, x + w - 8, y + HERE_ROW / 2 - 3, 0x30A050);
        }
        y += 4;
    }
    if (bagH && y + bagH <= bottom + 4) {
        heading(c, x, y, w, "QUICK BAG", NULL);
        y += BAG_ROW;
        int counts[3];
        quick_bag(g, s, &counts[0], &counts[1], &counts[2]);
        static const char* const NAMES[3] = { "BALLS", "HEALING", "REPELS" };
        for (int i = 0; i < 3; i++, y += BAG_ROW) {
            char v[16];
            snprintf(v, sizeof(v), "%d", counts[i]);
            const int vw = pd_text_width(v);
            pd_text_fit(c, x + 4, y, w - vw - 10, pd_tr(NAMES[i]), PD_LABEL, PD_LABEL_SHADOW);
            pd_text_right(c, x + w, y, v, PD_LABEL, PD_LABEL_SHADOW);
        }
        if (info && info->repelSteps > 0) {
            char r[16];
            snprintf(r, sizeof(r), "%d", info->repelSteps);
            pd_text_fit(c, x + 4, y, w - pd_text_width(r) - 10, pd_tr("REPEL STEPS"), PD_VALUE, PD_VALUE_SHADOW);
            pd_text_right(c, x + w, y, r, PD_VALUE, PD_VALUE_SHADOW);
            y += BAG_ROW;
        }
        if (hunting) { // HudStatus' hunt count, as the app's WINGS shows it under the bag
            char r[16];
            snprintf(r, sizeof(r), "%d", info->huntCount);
            pd_text_fit(c, x + 4, y, w - pd_text_width(r) - 10, pd_tr("SHINY HUNT"), PD_VALUE, PD_VALUE_SHADOW);
            pd_text_right(c, x + w, y, r, PD_VALUE, PD_VALUE_SHADOW);
        }
    }
}

/* ---- the bars ---- */

// The next boss NEXT BOSS would show (its title, and its team's top level), false when the guide has none.
static bool next_boss(const struct pd_game* g, const struct pd_snapshot* s, const char** title, int* cap) {
    *title = NULL;
    *cap = 0;
    if (!g->cfg || !s->flagsOk || !pd_guide_rom_ok(g)) return false;
    struct pd_team_mon team[PD_TEAM_MAX];
    if (pd_gbw_boss_count(g)) {
        for (int b = 0; b < pd_gbw_boss_count(g); b++) {
            const struct pd_gbw_boss* boss = pd_gbw_boss_at(g, b);
            if (pd_gbw_boss_done(s, boss)) continue;
            const int teams = pd_gbw_boss_teams(s, boss);
            for (int k = 0; k < teams; k++) {
                const int n = pd_gbw_boss_team(g, s, boss, k, team);
                for (int i = 0; i < n; i++) *cap = team[i].level > *cap ? team[i].level : *cap;
            }
            *title = boss->title;
            return true;
        }
        return false;
    }
    const struct pd_guide* gd = pd_guide_for(g);
    if (!gd || !gd->bossCount) return false;
    static int order[256];
    const int count = pd_boss_order(gd, s, order, 256);
    for (int oi = 0; oi < count; oi++) {
        const struct pd_boss* boss = &gd->bosses[order[oi]];
        if (pd_boss_done(boss, s)) continue;
        const struct pd_variant* variants = pd_boss_variants(gd, boss, s);
        int nv = 1;
        while (variants && variants[nv].label) nv++;
        for (int vi = 0; vi < nv; vi++) {
            const int n = pd_trainer_team(g, variants ? (int)variants[vi].trainer : pd_boss_trainer(gd, boss, s), team);
            for (int i = 0; i < n; i++) *cap = team[i].level > *cap ? team[i].level : *cap;
        }
        *title = boss->title;
        return true;
    }
    return false;
}

// A bar: its window, then up to three texts: at the left, in the middle and at the right. The middle is the first of
// [middle] (a longer and a shorter way to say it, NULL-ended) that clears both sides.
static void bar(struct pd_canvas* c, const char* left, const char* const* middle, const char* right, uint32_t middleInk) {
    const int f = window(c);
    const int y = pd_text_y(0, c->h), x = f + 6, r = c->w - f - 6;
    int lw = left && *left ? pd_text_width(left) : 0, rw = right && *right ? pd_text_width(right) : 0;
    // Less than two thirds of the left text: none rather than a stub (the 3DS's bars).
    if (lw && (r - x - (rw ? rw + 12 : 0)) * 3 < lw * 2) lw = 0;
    if (lw) lw = pd_text_fit(c, x, y, r - x - (rw ? rw + 12 : 0), left, PD_LABEL, PD_LABEL_SHADOW);
    if (rw && x + lw + 12 + rw <= r) pd_text_right(c, r, y, right, PD_LABEL, PD_LABEL_SHADOW);
    else rw = 0;
    for (int i = 0; middle && middle[i]; i++) {
        if (!*middle[i]) continue;
        const int mw = pd_text_width(middle[i]);
        int mx = (c->w - mw) / 2;
        if (mx < x + lw + 12) mx = x + lw + 12; // off the middle rather than over the left
        if (mx + mw + 12 > r - rw) continue;
        pd_text(c, mx, y, middle[i], middleInk, PD_VALUE_SHADOW);
        break;
    }
}

void pd_wings_top(struct pd_canvas* c, const struct pd_game* g, const struct pd_snapshot* s, time_t now) {
    ui_game = g;
    const char* place = pd_mapsec_name(g, s->mapsec);
    char clock[16] = "", full[96] = "", shorter[80] = "", least[64] = "";
    const struct tm* t = localtime(&now);
    if (t) strftime(clock, sizeof clock, "%H:%M", t);
    const char* boss;
    int cap;
    if (next_boss(g, s, &boss, &cap) && boss) {
        if (cap > 0) {
            snprintf(full, sizeof full, "%s: %s   %s %s%d", pd_tr("NEXT LEADER"), boss, pd_tr("CAP"), pd_tr("Lv"), cap);
            snprintf(shorter, sizeof shorter, "%s   %s %s%d", boss, pd_tr("CAP"), pd_tr("Lv"), cap);
            snprintf(least, sizeof least, "%s %s%d", pd_tr("CAP"), pd_tr("Lv"), cap);
        } else {
            snprintf(full, sizeof full, "%s: %s", pd_tr("NEXT LEADER"), boss);
            snprintf(shorter, sizeof shorter, "%s", boss);
        }
    }
    const char* middle[] = { full, shorter, least, NULL };
    bar(c, place, middle, clock, PD_VALUE);
}

// The best of the player's moves on the foe (power x multiplier, PP left), 0 = none; its multiplier in [pct].
static int best_move(const struct pd_game* g, const struct pd_battle_mon* you, const struct pd_battle_mon* foe, int* pct) {
    int best = 0, score = 0;
    *pct = 100;
    for (int i = 0; i < PD_NUM_MOVES; i++) {
        const int mv = you->moves[i];
        if (!mv || !you->pp[i]) continue;
        const int power = pd_move_power(g, mv);
        if (power <= 0) continue;
        const int type = pd_move_type(g, mv);
        const int p = pd_type_multiplier_pct(g, type, foe->type1, foe->type2);
        const int stab = type != PD_TYPE_NONE && (type == you->type1 || type == you->type2) ? 3 : 2;
        const int sc = power * p * stab;
        if (sc > score) {
            score = sc;
            best = mv;
            *pct = p;
        }
    }
    return best;
}

void pd_wings_bottom(struct pd_canvas* c, const struct pd_game* g, const struct pd_snapshot* s) {
    ui_game = g;
    char left[64] = "", middle[80] = "", shorter[64] = "", right[48] = "";
    uint32_t middleInk = PD_VALUE;
    const struct pd_battle_mon* foe = &s->battlers[PD_POS_OPPONENT_LEFT];
    const struct pd_battle_mon* you = &s->battlers[PD_POS_PLAYER_LEFT];
    if (s->inBattle && foe->species) {
        char name[40];
        snprintf(left, sizeof left, "%s  %s %s%d", pd_tr(s->isTrainer ? "FOE" : "WILD"), pd_species_name(g, foe->species, name, sizeof name),
                 pd_tr("Lv"), foe->level);
        int pct;
        const int mv = you->species ? best_move(g, you, foe, &pct) : 0;
        if (mv) {
            char mname[40];
            const char* times = pct == 0 ? "0x" : pct <= 25 ? "1/4x" : pct < 100 ? "1/2x" : pct >= 400 ? "4x" : pct >= 200 ? "2x" : "1x";
            snprintf(middle, sizeof middle, "%s: %s %s", pd_tr("BEST"), pd_move_name(g, mv, mname, sizeof mname), times);
            snprintf(shorter, sizeof shorter, "%s %s", mname, times);
            middleInk = pct > 100 ? 0x389830 : pct < 100 ? 0xD04030 : PD_VALUE;
        }
        if (!s->isTrainer)
            snprintf(right, sizeof right, "%s", pd_tr(foe->maxHp > 0 && foe->hp * 2 > foe->maxHp ? "CATCH: WEAKEN IT FIRST" : "CATCH: GOOD CHANCE"));
    } else {
        struct wild_row rows[WILD_MAX];
        int here = 0, kinds = wild_rows(g, s, rows, &here);
        if (kinds > 0) snprintf(left, sizeof left, "%s %d/%d", pd_tr("CAUGHT HERE"), here, kinds);
        if (g->cfg && g->cfg->badgeFlag > 0 && s->flagsOk) {
            int badges = 0;
            for (int i = 0; i < 8; i++) badges += pd_flag(s, g->cfg->badgeFlag + i);
            snprintf(middle, sizeof middle, "%s %d/8", pd_tr("BADGES"), badges);
        }
        if (s->money >= 0) snprintf(right, sizeof right, "$%ld", s->money);
    }
    const char* middles[] = { middle, shorter, NULL };
    bar(c, left, middles, right, middleInk);
}
