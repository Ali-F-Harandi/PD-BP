// The support window for the C builds: the app's SupportWindow.kt in the canvas's own pieces.
#include "pd_canvas.h"
#include "pd_style.h"
#include "pd_ask.h"
#include "pd_support.h"
#include "pd_tr.h"

#include <string.h>

enum { NO = 3, LATER, SUPPORTER, COUNT };

void pd_support_open(struct pd_support_window* w) {
    memset(w, 0, sizeof(*w));
    w->open = true;
    w->code = -1;
    w->cursor = LATER; // where a stray A does no harm
}

void pd_support_show_code(struct pd_support_window* w, int site) {
    w->open = site >= 0 && site < PD_SUPPORT_SITES;
    w->code = site;
}

void pd_support_move(struct pd_support_window* w, int dx, int dy) {
    if (w->code >= 0)
        return;
    int* at = &w->cursor;
    if (dx)
        *at = *at < NO ? (*at + dx + 3) % 3 : *at == SUPPORTER ? SUPPORTER : *at == NO ? LATER : NO;
    if (dy > 0)
        *at = *at < NO ? (*at == 0 ? NO : LATER) : SUPPORTER;
    else if (dy < 0)
        *at = *at == SUPPORTER ? LATER : *at == LATER ? 2 : 0;
}

static int chose(struct pd_support_window* w, int i) {
    w->open = false;
    return i < NO ? PD_SUPPORT_CHOSE_SITE + i : i == NO ? PD_SUPPORT_CHOSE_NO : i == LATER ? PD_SUPPORT_CHOSE_LATER : PD_SUPPORT_CHOSE_SUPPORTER;
}

int pd_support_press(struct pd_support_window* w) { return w->code >= 0 ? pd_support_back(w) : chose(w, w->cursor); }

int pd_support_back(struct pd_support_window* w) {
    if (w->code < 0)
        return chose(w, LATER);
    w->open = false;
    return PD_SUPPORT_NOTHING;
}

bool pd_ask_inside(const int r[4], int x, int y) { return x >= r[0] && y >= r[1] && x < r[0] + r[2] && y < r[1] + r[3]; }

int pd_support_tap(struct pd_support_window* w, int x, int y) {
    if (w->code >= 0 || !pd_ask_inside(w->frame, x, y))
        return pd_support_back(w);
    for (int i = 0; i < COUNT; i++)
        if (pd_ask_inside(w->hit[i], x, y))
            return chose(w, i);
    return PD_SUPPORT_NOTHING; // the window itself
}

// The sites' own colours (PixelIcons.kt's CoffeeCup, PatreonMark, KofiMug), and the heart in the look's value colour.
static uint32_t ink(int mark, char k) {
    if (mark == PD_SUPPORT_SITES)
        return PD_VALUE;
    switch (k) {
    case 'K': return pd_dark ? 0xD8DCE4 : 0x202020;
    case 'B': return 0x784020;
    case 'C': return 0xFFDD00;
    case 'S': return 0x909090;
    case 'D': return pd_dark ? 0x9FB6C8 : 0x052D49;
    case 'P': return 0xFF424D;
    case 'H': return 0xFFA0A4;
    case 'R': return 0xFF5E5B;
    default: return 0xFFFFFF;
    }
}
static int mark_h(int mark) {
    int h = 0;
    while (h < PD_SUPPORT_MARK && pd_support_marks[mark][h])
        h++;
    return h;
}
static void draw_mark(struct pd_canvas* c, int mark, int x, int y, int cell) {
    for (int r = 0; r < mark_h(mark); r++)
        for (int i = 0; pd_support_marks[mark][r][i]; i++)
            if (pd_support_marks[mark][r][i] != '.')
                pd_fill(c, x + i * cell, y + r * cell, cell, cell, ink(mark, pd_support_marks[mark][r][i]));
}

void pd_ask_place(int r[4], int x, int y, int w, int h) { r[0] = x, r[1] = y, r[2] = w, r[3] = h; }

void pd_ask_face(struct pd_canvas* c, const int r[4], bool on) {
    pd_button_box(c, r[0], r[1], r[2], r[3], 3, pd_cur->title, pd_cur->titleCount, on ? PD_ROW_SELECTED : PD_TITLE_FILL);
}
// A button's words: the label colour always (the value one, gold in some looks, barely reads on the grey), and the list cursor
// in front of the one that's picked, where it fits.
static void name_text(struct pd_canvas* c, int x, int y, int h, int room, const char* text, bool on) {
    pd_text_fit(c, x, pd_text_y(y, h), room, text, PD_LABEL, PD_LABEL_SHADOW);
    if (on && pd_text_width(text) + 2 * PD_CURSOR_W < room) pd_cursor(c, x - PD_CURSOR_W, y, h, PD_LABEL, PD_LABEL_SHADOW);
}
void pd_ask_button(struct pd_canvas* c, const int r[4], const char* text, bool on) {
    pd_ask_face(c, r, on);
    const int width = pd_text_width(text), room = r[2] - 16;
    name_text(c, r[0] + (width < room ? (r[2] - width) / 2 : 8), r[1], r[3], room, text, on);
}

int pd_ask_frame(struct pd_canvas* c, int r[4], int width, int height, const char* title) {
    pd_ask_place(r, (c->w - width) / 2, (c->h - height) / 2, width, height);
    const int x = r[0], y = r[1];
    const int edge = pd_header_box(c, x, y, width, 24);
    pd_text_fit(c, x + edge + 6, pd_text_y(y, 24), width - 2 * edge - 12, title, PD_HEADER_TEXT, PD_HEADER_SHADOW);
    pd_list_box(c, x, y + 25, width, height - 25);
    return y + 25 + 8;
}

static void draw_code(struct pd_support_window* w, struct pd_canvas* c) {
    const struct pd_support_site* site = &pd_support_sites[w->code];
    const int cell = c->h >= 360 ? 6 : c->h >= 280 ? 4 : 3, side = (PD_SUPPORT_QR + 8) * cell;
    int width = c->w - 16 < 340 ? c->w - 16 : 340;
    const int height = 25 + 8 + 20 + side + 6 + 20 + 6;
    int y = pd_ask_frame(c, w->frame, width, height, site->name);
    const int x = w->frame[0];
    pd_text_wrap_centered(c, x + 8, y, width - 16, 16, 1, pd_tr("Scan it with your phone"), PD_LABEL, PD_LABEL_SHADOW);
    y += 20;
    const int left = x + (width - side) / 2;
    pd_fill(c, left, y, side, side, 0xFFFFFF); // dark on white in every look: some cameras read nothing else
    for (int r = 0; r < PD_SUPPORT_QR; r++)
        for (int i = 0; i < PD_SUPPORT_QR; i++)
            if (pd_support_qr[w->code][r] >> (PD_SUPPORT_QR - 1 - i) & 1)
                pd_fill(c, left + (4 + i) * cell, y + (4 + r) * cell, cell, cell, 0x000000);
    pd_text_wrap_centered(c, x + 8, y + side + 6, width - 16, 16, 1, strstr(site->url, "//") + 2, PD_VALUE, PD_VALUE_SHADOW);
}

void pd_support_draw(struct pd_support_window* w, struct pd_canvas* c) {
    if (!w->open)
        return;
    if (w->code >= 0) {
        draw_code(w, c);
        return;
    }
    const int width = c->w - 16 < 420 ? c->w - 16 : 420, in = width - 24;
    const bool small = c->h < 280; // the 3DS's lower screen: the short text, tighter gaps
    const char* text = pd_tr(small ? "Free, no ads, made by one person. A small tip helps PokeDaisy grow."
        : "PokeDaisy is free, has no ads and is made by one person in their spare time. If it has made your games better and you'd like to see it grow, with more games and more features, a small tip goes a long way.");
    const int lines = pd_text_wrap(NULL, 0, 0, in, 16, small ? 3 : 8, text, 0, 0);
    const int cell = small ? 2 : 3, gap = small ? 4 : 8, tile = 16 * cell + (small ? 26 : 36), row = small ? 22 : 26;
    const int thanks = small ? 0 : 22, height = 25 + 8 + thanks + lines * 16 + gap + tile + gap + row + 4 + 22 + 10;
    int y = pd_ask_frame(c, w->frame, width, height, pd_tr("ENJOYING POKEDAISY?"));
    const int x = w->frame[0] + 12;
    if (thanks) {
        draw_mark(c, PD_SUPPORT_SITES, x, y + 3, 1);
        pd_text_fit(c, x + 12, y, in - 12, pd_tr("Thank you for playing!"), PD_VALUE, PD_VALUE_SHADOW);
        y += thanks;
    }
    pd_text_wrap(c, x, y, in, 16, small ? 3 : 8, text, PD_LABEL, PD_LABEL_SHADOW);
    y += lines * 16 + gap;
    const int each = (in - 8) / 3;
    for (int i = 0; i < PD_SUPPORT_SITES; i++) {
        int* r = w->hit[i];
        pd_ask_place(r, x + i * (each + 4), y, each, tile);
        pd_ask_face(c, r, w->cursor == i);
        draw_mark(c, i, r[0] + (each - (int) strlen(pd_support_marks[i][0]) * cell) / 2, y + 6 + (16 - mark_h(i)) * cell / 2, cell);
        const char* name = pd_support_sites[i].name;
        if (pd_text_width(name) > each - 12 && i == 0)
            name = "COFFEE"; // a tight tile's name, as the app's
        const int nw = pd_text_width(name), room = each - 12;
        const int nameH = small ? 22 : 26;
        name_text(c, r[0] + (nw < room ? (each - nw) / 2 : 6), y + tile - nameH - 1, nameH, room, name, w->cursor == i);
    }
    y += tile + gap;
    const int half = (in - 4) / 2;
    pd_ask_place(w->hit[NO], x, y, half, row);
    pd_ask_place(w->hit[LATER], x + half + 4, y, in - half - 4, row);
    pd_ask_place(w->hit[SUPPORTER], x, y + row + 4, in, 22);
    pd_ask_button(c, w->hit[NO], pd_tr("NO THANKS"), w->cursor == NO);
    pd_ask_button(c, w->hit[LATER], pd_tr("REMIND ME LATER"), w->cursor == LATER);
    pd_ask_button(c, w->hit[SUPPORTER], pd_tr("I ALREADY SUPPORT"), w->cursor == SUPPORTER);
}
