// MAP: the game's region map rebuilt from the ROM (pd_map.c), filling the tab like the app's, the
// player's head on the tile the game puts it, FireRed's corner cursor, the
// place name in the game's own label (the app's MapScreen.kt), a tap naming
// what's under it, Kanto / Sevii pages, ME and the PLACES list.
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <strings.h>

#include "pd_area_map.h"
#include "pd_map.h"
#include "pd_tr.h"
#include "pd_games.h"
#include "pd_gb.h"
#include "pd_ui_internal.h"

#define FRAME 5
#define MAX_RECTS 8
// The most MapScreen stretches the map to fill the tab (MAX_MAP_STRETCH); past it the map keeps its shape.
#define PLACE_ROW pd_list_row(18)
#define CURSOR 0xFFFFFF
#define CURSOR_ARM 5
#define CURSOR_THICK 2
// FireRed's label: a darkening strip, white text over grey.
#define FR_LABEL_SHADOW 0x636363

static const struct pd_game* lastGame;

// Where the map is drawn this time: (x, y) w x h canvas pixels for its mapW x mapH (240 x 160, a Game Boy's 160 x 144).
static struct { int x, y, w, h; } view = { MARGIN + FRAME, MARGIN + FRAME, PD_MAP_W, PD_MAP_H };
// The page's size (240 x 160, a Game Boy's 160 x 144: its pixels' row stride) and what of it is shown: its map, without
// the border around it (pd_map_art's crop).
static int mapW = PD_MAP_W, mapH = PD_MAP_H;
static struct { int l, t, r, b; } crop = { 0, 0, PD_MAP_W, PD_MAP_H };
static int sx(int mx) { return view.x + (mx - crop.l) * view.w / (crop.r - crop.l); }
static int sy(int my) { return view.y + (my - crop.t) * view.h / (crop.b - crop.t); }
static int lastPlayerPage = -1, lastPlayerTx, lastPlayerTy;

// --- the PLACES list (RegionMapModel.places) ---

struct place {
    int mapsec; // -1 = a group title
    const char* name;
};
#define MAX_PLACES 200
static struct place places[MAX_PLACES];
static int placeCount;
static unsigned placesRom;

static bool starts_route(const char* n) {
    return !strncasecmp(n, "route ", 6);
}

static bool is_town(const char* n) {
    const char* last = strrchr(n, ' ');
    last = last ? last + 1 : n;
    static const char* const WORDS[] = { "town", "city", "village", "island", "plateau" };
    for (size_t i = 0; i < sizeof(WORDS) / sizeof(WORDS[0]); i++) {
        if (!strcasecmp(last, WORDS[i])) return true;
    }
    return false;
}

static int cmp_place(const void* a, const void* b) {
    const struct place *x = a, *y = b;
    if (starts_route(x->name) && starts_route(y->name)) {
        int nx = atoi(x->name + 6), ny = atoi(y->name + 6);
        if (nx != ny) return nx - ny;
    }
    return strcasecmp(x->name, y->name);
}

static void build_places(const struct pd_game* g) {
    if (placesRom == g->loadId && placeCount) return;
    placesRom = g->loadId;
    placeCount = 0;
    static struct place towns[MAX_PLACES], routes[MAX_PLACES], other[MAX_PLACES];
    int nt = 0, nr = 0, no = 0;
    for (int id = 0; id < 256; id++) {
        const char* name = pd_mapsec_name(g, id);
        int page;
        struct pd_tile_rect r;
        if (!*name || pd_map_tiles(g, id, &page, &r, 1) < 1) continue;
        bool dup = false;
        for (int i = 0; i < nt && !dup; i++) dup = !strcasecmp(towns[i].name, name);
        for (int i = 0; i < nr && !dup; i++) dup = !strcasecmp(routes[i].name, name);
        for (int i = 0; i < no && !dup; i++) dup = !strcasecmp(other[i].name, name);
        if (dup) continue;
        struct place p = { id, name };
        if (starts_route(name)) routes[nr++] = p;
        else if (is_town(name)) towns[nt++] = p;
        else other[no++] = p;
    }
    qsort(routes, (size_t) nr, sizeof(struct place), cmp_place);
    qsort(other, (size_t) no, sizeof(struct place), cmp_place);
    struct { const char* title; struct place* list; int n; } groups[] = {
        { "TOWNS & CITIES", towns, nt }, { "ROUTES", routes, nr }, { "OTHER PLACES", other, no },
    };
    for (int gi = 0; gi < 3; gi++) {
        if (!groups[gi].n) continue;
        places[placeCount++] = (struct place) { -1, pd_tr(groups[gi].title) };
        for (int i = 0; i < groups[gi].n && placeCount < MAX_PLACES; i++) places[placeCount++] = groups[gi].list[i];
    }
}

// --- drawing ---

static void frame(struct pd_canvas* c, int x, int y, int w, int h) {
    static const struct pd_layer LAYERS[] = { { 0x293131, 2 }, { 0x8C8CCE, 1 }, { 0xFFFFFF, 2 } };
    pd_layered_box(c, x, y, w, h, 3, LAYERS, 3, 0x000000);
}

// The page scaled to the view, each canvas pixel its nearest map pixel.
static void draw_page(struct pd_canvas* c, const uint32_t* px) {
    if (c->s > 1) { // each of the canvas's pixels its nearest map pixel: the map's pixels as even as the screen allows
        const int s = c->s, vw = view.w * s, vh = view.h * s, row = c->w * s;
        for (int y = 0; y < vh; y++) {
            const int cy = view.y * s + y;
            if (cy < c->cy0 * s || cy >= c->cy1 * s) continue;
            const uint32_t* src = px + (crop.t + y * (crop.b - crop.t) / vh) * mapW;
            uint32_t* dst = c->px + (size_t) cy * row;
            for (int x = 0; x < vw; x++) {
                const int cx = view.x * s + x;
                if (cx < c->cx0 * s || cx >= c->cx1 * s) continue;
                const uint32_t v = src[crop.l + x * (crop.r - crop.l) / vw];
                if (v != PD_MAP_CLEAR) dst[cx] = v;
            }
        }
        return;
    }
    static int col[4096];
    for (int x = 0; x < view.w && x < 4096; x++) col[x] = crop.l + x * (crop.r - crop.l) / view.w;
    for (int y = 0; y < view.h; y++) {
        int cy = view.y + y;
        if (cy < c->cy0 || cy >= c->cy1) continue;
        const uint32_t* src = px + (crop.t + y * (crop.b - crop.t) / view.h) * mapW;
        uint32_t* dst = c->px + cy * c->w + view.x;
        for (int x = 0; x < view.w && x < 4096; x++) {
            int cx = view.x + x;
            if (cx >= c->cx0 && cx < c->cx1 && src[col[x]] != PD_MAP_CLEAR) dst[x] = src[col[x]];
        }
    }
}

static void draw_head(struct pd_canvas* c, const uint32_t* head, int tx, int ty) {
    // The head's 16 x 16 centred on its tile, scaled like the map.
    int x0 = sx(tx * 8 + 4 - 8), y0 = sy(ty * 8 + 4 - 8), x1 = sx(tx * 8 + 4 + 8), y1 = sy(ty * 8 + 4 + 8);
    for (int y = y0; y < y1; y++) {
        for (int x = x0; x < x1; x++) {
            uint32_t p = head[((y - y0) * 16 / (y1 - y0)) * 16 + (x - x0) * 16 / (x1 - x0)];
            if (p != PD_MAP_CLEAR) pd_fill(c, x, y, 1, 1, p);
        }
    }
}

// Four white L corners around a tile rect, out by 2 or 3 px (the blink); black on a Game Boy's light town map
// (MapLabelStyle.GEN1's cursorColor).
static void cursor_pixels(struct pd_canvas* c, int x, int y, int w, int h, bool big, uint32_t colour) {
    int out = big ? 3 : 2;
    int l = sx(x) - out, t = sy(y) - out;
    int rr = sx(x + w) + out, b = sy(y + h) + out;
    pd_clip(c, view.x, view.y, view.w, view.h);
    pd_fill(c, l, t, CURSOR_ARM, CURSOR_THICK, colour);
    pd_fill(c, l, t, CURSOR_THICK, CURSOR_ARM, colour);
    pd_fill(c, rr - CURSOR_ARM, t, CURSOR_ARM, CURSOR_THICK, colour);
    pd_fill(c, rr - CURSOR_THICK, t, CURSOR_THICK, CURSOR_ARM, colour);
    pd_fill(c, l, b - CURSOR_THICK, CURSOR_ARM, CURSOR_THICK, colour);
    pd_fill(c, l, b - CURSOR_ARM, CURSOR_THICK, CURSOR_ARM, colour);
    pd_fill(c, rr - CURSOR_ARM, b - CURSOR_THICK, CURSOR_ARM, CURSOR_THICK, colour);
    pd_fill(c, rr - CURSOR_THICK, b - CURSOR_ARM, CURSOR_THICK, CURSOR_ARM, colour);
    pd_unclip(c);
}

// Darkens a strip of the map (FireRed's label: black at 6/16).
static void darken(struct pd_canvas* c, int x, int y, int w, int h) {
    const int s = pd_scale_of(c), row = c->w * s;
    for (int yy = (y < c->cy0 ? c->cy0 : y) * s; yy < (y + h) * s && yy < c->cy1 * s; yy++) {
        for (int xx = (x < c->cx0 ? c->cx0 : x) * s; xx < (x + w) * s && xx < c->cx1 * s; xx++) {
            uint32_t p = c->px[yy * row + xx];
            uint32_t r = (p >> 16 & 0xFF) * 10 / 16, g = (p >> 8 & 0xFF) * 10 / 16, b = (p & 0xFF) * 10 / 16;
            c->px[yy * row + xx] = r << 16 | g << 8 | b;
        }
    }
}

// Returns how far down the map the label reaches where the buttons must stay clear of it (0: they don't).
static int label(struct pd_canvas* c, const struct pd_game* g, const char* name, const char* dungeon) {
    if (g->kind == PD_GAME_GB) {
        // Gen 1 / Gen 2 (MapLabelStyle.GEN1): the name in black on a white strip over the map's top row, 128 map
        // pixels wide, as tall as a line of the game's font needs; hidden when blank. The strip reaches under the
        // buttons on a small canvas, so they sit below it (blank or not: they don't jump as the label comes and goes).
        int w = sx(128) - view.x, h = sy(8) - view.y;
        if (h < 14) h = 14;
        if (!name || !*name) return h;
        pd_fill(c, view.x, view.y, w, h, PD_GB_PAPER);
        pd_text_fit(c, view.x + 3, view.y + (h - 14) / 2, w - 5, name, PD_GB_INK, PD_NO_SHADOW);
        return h;
    }
    if (g->kind == PD_GAME_EMERALD) {
        // Emerald: a framed window bottom-right, always shown.
        int w = 130, h = 30;
        int x = view.x + view.w - 2 - w, y = view.y + view.h - 2 - h;
        int f = pd_list_box(c, x, y, w, h);
        // White as in the game; DARK MODE keeps the list window's own fill, which its light title text reads on.
        if (!pd_dark) pd_fill(c, x + f, y + f, w - 2 * f, h - 2 * f, 0xFFFFFF);
        pd_text_fit(c, x + 7, pd_text_y(y, h), w - 10, name, PD_TITLE_TEXT, PD_TITLE_SHADOW);
        return 0;
    }
    // FireRed: a strip top-left per line, hidden when blank.
    const char* lines[2] = { name, dungeon };
    for (int i = 0; i < 2; i++) {
        if (!lines[i] || !*lines[i]) continue;
        int lw = view.w / 2;
        darken(c, view.x, view.y + i * 18, lw, 18);
        pd_text_fit(c, view.x + 5, view.y + i * 18 + 1, lw - 8, lines[i], 0xFFFFFF, FR_LABEL_SHADOW);
    }
    return 0;
}

// The map's buttons, a row over its top right (MapScreen's), right to left.
static int buttonRight, buttonTop;
static void map_button(struct pd_ui* ui, struct pd_canvas* c, const char* text, int id) {
    text = pd_tr(text);
    int w = pd_text_width(text) + 16;
    buttonRight -= w;
    ui_button(ui, c, buttonRight, buttonTop, w, 22, text, id);
    buttonRight -= 4;
}

// The map's view: a w x h page of which [l, r) x [t, b) is shown.
static void layout_box(struct pd_canvas* c, int width, int height, int l, int t, int r, int b) {
    mapW = width;
    mapH = height;
    crop.l = l;
    crop.t = t;
    crop.r = r;
    crop.b = b;
    int mw = crop.r - crop.l, mh = crop.b - crop.t;
    // As big as fits in its own shape, centred: never stretched (the user's call for the 3DS; the app stretches up
    // to MAX_MAP_STRETCH).
    int aw = c->w - 2 * MARGIN - 2 * FRAME, ah = c->h - CONTENT_Y - MARGIN - 2 * FRAME;
    int w = aw, h = (int) ((long) aw * mh / mw);
    if (h > ah) {
        h = ah;
        w = (int) ((long) ah * mw / mh);
    }
    view.w = w > 0 ? w : 1;
    view.h = h > 0 ? h : 1;
    view.x = MARGIN + FRAME + (aw - w) / 2;
    view.y = CONTENT_Y + FRAME + (ah - h) / 2;
}

// A page of the game's map, without the border its crop leaves out.
static void layout(struct pd_canvas* c, const struct pd_map_art* art, int page) {
    const int16_t* k = art->crop[page];
    if (k[2] > k[0] && k[3] > k[1]) layout_box(c, art->w, art->h, k[0], k[1], k[2], k[3]);
    else layout_box(c, art->w, art->h, 0, 0, art->w, art->h);
}

// HOME's map card: the game's map around the player, without the tab's frame, label or buttons.
void ui_map_thumb(struct pd_canvas* c, const struct pd_game* g, const struct pd_snapshot* s, int x, int y, int w, int h) {
    const struct pd_map_art* art = g ? pd_map_art(g) : NULL;
    if (!art || w < 8 || h < 8) return;
    int playerPage = -1, ptx = 0, pty = 0;
    const bool hasPlayer = s && pd_map_player_tile(g, s, &playerPage, &ptx, &pty);
    int page = hasPlayer ? playerPage : 0;
    if (page < 0 || page >= art->pages) page = 0;
    const int16_t* k = art->crop[page];
    mapW = art->w;
    mapH = art->h;
    if (k[2] > k[0] && k[3] > k[1]) {
        crop.l = k[0]; crop.t = k[1]; crop.r = k[2]; crop.b = k[3];
    } else {
        crop.l = crop.t = 0; crop.r = art->w; crop.b = art->h;
    }
    view.x = x; view.y = y; view.w = w; view.h = h;
    pd_clip(c, x, y, w, h);
    draw_page(c, art->page[page]);
    if (hasPlayer && page == playerPage && art->hasHead[s->gender == 1 ? 1 : 0])
        draw_head(c, art->head[s->gender == 1 ? 1 : 0], ptx, pty);
    pd_unclip(c);
}

// ---- AREA maps (the app's AreaMapView.kt): the place the player is in drawn whole from the ROM (pd_area_map.c), its
// floors, its item balls and hidden items. Cached here by map: the player's area, the shown floor's picture, its markers.
static struct {
    const struct pd_area_tables* t;
    unsigned rom;
    int group, num;
    bool ok;
    struct pd_area area;
} areaHere = { .group = -1 };
static struct {
    unsigned rom;
    int group, num;
    uint32_t* px;
    int w, h;
} areaImg = { .group = -1 };
static struct {
    unsigned rom;
    int group, num, count;
    struct pd_area_marker m[PD_AREA_MAX_MARKERS];
} areaMarks = { .group = -1 };
static const struct pd_area* areaShown; // what ui_map_tab drew (for ui_map_act)
static bool areaShownPlace;             // ... a picked place's, not the player's
static int areaFloorShown = -1, areaHereFloor = -1;
static int areaImgW, areaImgH;
static float areaTile = 16; // a step of the drawn map in its picture's pixels

static const struct pd_area_tables* area_tables(const struct pd_ui* ui, const struct pd_game* g, const struct pd_host_info* host) {
    if (ui->areaLent) return &ui->areaLent->tables;
    return host && host->areaMapSupported && g ? pd_area_tables_for(g, host->romCrc) : NULL;
}

static unsigned area_rom(const struct pd_area_tables* t, const struct pd_game* g) { return t && t->ds ? t->dsId : pd_rom_id(g); }

// A place's AREA map (picked on the region map), when it has one worth showing; NULL otherwise.
static const struct pd_area* place_area(const struct pd_ui* ui, const struct pd_game* g, const struct pd_host_info* host, int mapsec) {
    static struct { const struct pd_area_tables* t; unsigned rom; int sec; bool ok; struct pd_area area; } cache = { .sec = -1 };
    const struct pd_area_tables* t = area_tables(ui, g, host);
    if (!t || mapsec < 0) return NULL;
    unsigned rom = area_rom(t, g);
    if (cache.t != t || cache.rom != rom || cache.sec != mapsec) {
        cache.t = t;
        cache.rom = rom;
        cache.sec = mapsec;
        int group, num;
        cache.ok = pd_area_place_map(g, t, mapsec, &group, &num) && pd_area_find(g, t, group, num, &cache.area) &&
                   pd_area_worth(&cache.area);
    }
    return cache.ok ? &cache.area : NULL;
}

// The player's area, when it's worth a map and they're on one of its floors; NULL otherwise.
static const struct pd_area* player_area(const struct pd_ui* ui, const struct pd_game* g, const struct pd_snapshot* s,
                                         const struct pd_host_info* host) {
    const struct pd_area_tables* t = area_tables(ui, g, host);
    if (!t || !s || !s->posOk) return NULL;
    unsigned rom = area_rom(t, g);
    if (areaHere.t != t || areaHere.rom != rom || areaHere.group != s->mapGroup || areaHere.num != s->mapNum) {
        areaHere.t = t;
        areaHere.rom = rom;
        areaHere.group = s->mapGroup;
        areaHere.num = s->mapNum;
        areaHere.ok = pd_area_find(g, t, s->mapGroup, s->mapNum, &areaHere.area) && pd_area_worth(&areaHere.area) &&
                      pd_area_index(&areaHere.area, s->mapGroup, s->mapNum) >= 0;
    }
    return areaHere.ok ? &areaHere.area : NULL;
}

static const struct pd_area_marker* area_markers(const struct pd_game* g, const struct pd_area_tables* t, int group,
                                                 int num, int* n) {
    unsigned rom = area_rom(t, g);
    if (areaMarks.rom != rom || areaMarks.group != group || areaMarks.num != num) {
        areaMarks.rom = rom;
        areaMarks.group = group;
        areaMarks.num = num;
        areaMarks.count = pd_area_markers(g, t, group, num, areaMarks.m, PD_AREA_MAX_MARKERS);
    }
    *n = areaMarks.count;
    return areaMarks.m;
}

static const uint32_t* area_image(const struct pd_game* g, const struct pd_area_tables* t, int group, int num) {
    unsigned rom = area_rom(t, g);
    if (areaImg.rom != rom || areaImg.group != group || areaImg.num != num) {
        free(areaImg.px);
        areaImg.rom = rom;
        areaImg.group = group;
        areaImg.num = num;
        areaImg.px = pd_area_render(g, t, group, num, &areaImg.w, &areaImg.h);
    }
    return areaImg.px;
}

void ui_map_closed(void) {
    if (!pd_area_budget() || !areaImg.px) return;
    free(areaImg.px);
    areaImg.px = NULL;
    areaImg.group = -1;
}

// AreaMapChoice.showsArea: REGION MAP / AREA MAP's pick for this area, else MAP OPENS ON's. Under AUTO a big indoor
// floor opens on its AREA map, and with MAP ITEMS on a small indoor room with an item still there too, held until the
// player leaves that floor.
static bool area_shows(struct pd_ui* ui, const struct pd_game* g, const struct pd_snapshot* s, const struct pd_area* a,
                       const struct pd_host_info* host) {
    if (!a) return false;
    const int keyG = a->floors[0].group, keyN = a->floors[0].num;
    if (ui->areaPickShow >= 0 && ui->areaPickGroup == keyG && ui->areaPickNum == keyN) return ui->areaPickShow == 1;
    const int mode = ui->settings ? ui->settings->mapOpensOn : 0;
    if (mode == 1) return true;
    if (mode == 2) return false;
    if (pd_area_opens_on(a, s->mapGroup, s->mapNum)) return true;
    if (!ui->settings || !ui->settings->mapItems || a->outdoor) return false;
    if (ui->areaHeldGroup == s->mapGroup && ui->areaHeldNum == s->mapNum) return true;
    int n;
    const struct pd_area_marker* m = area_markers(g, area_tables(ui, g, host), s->mapGroup, s->mapNum, &n);
    if (!pd_area_markers_left(m, n, s)) return false;
    ui->areaHeldGroup = s->mapGroup;
    ui->areaHeldNum = s->mapNum;
    return true;
}

// MAP ITEMS' markers: a ball red, a hidden item a cyan diamond (PixelIcons.itemBall / hiddenItem), dim once taken.
static void draw_marker(struct pd_canvas* c, bool hidden, int cx, int cy, int cell, bool taken) {
    static const char* const BALL[7] = { "..KKK..", ".KFFFK.", "KFHFFFK", "KFFFFFK", "KFFFFFK", ".KFFFK.", "..KKK.." };
    static const char* const HIDDEN[7] = { "...K...", "..KFK..", ".KFHFK.", "KFFFFFK", ".KFFFK.", "..KFK..", "...K..." };
    const char* const* art = hidden ? HIDDEN : BALL;
    const uint32_t fill = hidden ? 0x38C8F0 : 0xE8442C;
    int left = cx - 7 * cell / 2, top = cy - 7 * cell / 2;
    for (int r = 0; r < 7; r++) {
        for (int k = 0; k < 7; k++) {
            char ch = art[r][k];
            uint32_t col = ch == 'K' ? 0x181818 : ch == 'F' ? fill : ch == 'H' ? 0xFFFFFF : 0;
            if (ch == '.') continue;
            if (taken) { // 35%: mixed over what's under it
                for (int yy = 0; yy < cell; yy++)
                    for (int xx = 0; xx < cell; xx++) {
                        int px = left + k * cell + xx, py = top + r * cell + yy;
                        if (px < c->cx0 || px >= c->cx1 || py < c->cy0 || py >= c->cy1) continue;
                        uint32_t u = *pd_at(c, px, py);
                        uint32_t o = 0;
                        for (int sh = 0; sh < 24; sh += 8)
                            o |= ((((u >> sh) & 0xFF) * 65 + ((col >> sh) & 0xFF) * 35) / 100) << sh;
                        pd_put(c, px, py, o);
                    }
            } else {
                pd_fill(c, left + k * cell, top + r * cell, cell, cell, col);
            }
        }
    }
}

// The player's head on an AREA map, [size] square; NULL = none.
static const uint32_t* area_head(const struct pd_ui* ui, const struct pd_game* g, const struct pd_snapshot* s, int* size) {
    *size = ui->areaLent ? ui->areaLent->headSize : 16;
    if (ui->areaLent) return ui->areaLent->head;
    const struct pd_map_art* art = pd_map_art(g);
    const int gender = s->gender == 1 ? 1 : 0;
    return art && art->hasHead[gender] ? art->head[gender] : NULL;
}

static void area_pane(struct pd_ui* ui, struct pd_canvas* c, const struct pd_game* g, const struct pd_snapshot* s,
                      const struct pd_host_info* host, const struct pd_area* a) {
    const struct pd_area_tables* t = area_tables(ui, g, host);
    const int here = pd_area_index(a, s->mapGroup, s->mapNum);
    if (ui->areaFloor >= a->count) ui->areaFloor = -1;
    const int shown = ui->areaFloor >= 0 ? ui->areaFloor : here >= 0 ? here : 0;
    areaShown = a;
    areaFloorShown = shown;
    areaHereFloor = here;
    const struct pd_area_floor* f = &a->floors[shown];
    pd_area_gb_palettes(s->gbBgPalsOk ? s->gbBgPals : NULL); // Gen 2's colours as the game has them now
    const uint32_t* px = area_image(g, t, f->group, f->num);
    if (!px) {
        ui_notice(c, "NO MAP", "This game's map isn't drawn", "here yet.");
        return;
    }
    const int iw = areaImg.w, ih = areaImg.h;
    areaTile = (float) pd_area_tile(t);
    areaImgW = iw;
    areaImgH = ih;
    // The room: the tab under a bar of buttons, a row of floor chips under it when the area has more than one.
    const int barH = 24, chipsH = a->count > 1 ? 26 : 0;
    const int top = CONTENT_Y + barH + 2;
    const int aw = c->w - 2 * MARGIN - 2 * FRAME, ah = c->h - top - MARGIN - 2 * FRAME - chipsH;
    // ZOOM: the game's own size around the player (or the floor's middle), within the map; else fitted, centred.
    const bool onFloor = shown == here;
    // A Game Boy town or route has the maps it joins round it: the map itself starts at the floor's origin.
    const int tile = pd_area_tile(t), mid = tile / 2, up = 16 / tile; // a DS map's step is half as big: shown twice the size
    const int ox = f->originX * tile, oy = f->originY * tile;
    const int fx = onFloor ? ox + s->x * tile + mid : iw / 2, fy = onFloor ? oy + s->y * tile + mid : ih / 2;
    int l = 0, tp = 0, r = iw, b = ih;
    if (ui->areaZoom && (iw * up > aw || ih * up > ah)) {
        int cw = iw * up < aw ? iw : aw / up, ch = ih * up < ah ? ih : ah / up;
        l = fx - cw / 2;
        tp = fy - ch / 2;
        if (l < 0) l = 0;
        if (tp < 0) tp = 0;
        if (l + cw > iw) l = iw - cw;
        if (tp + ch > ih) tp = ih - ch;
        r = l + cw;
        b = tp + ch;
    }
    mapW = iw;
    mapH = ih;
    crop.l = l; crop.t = tp; crop.r = r; crop.b = b;
    int mw = r - l, mh = b - tp;
    int w = aw, h = (int) ((long) aw * mh / mw);
    if (h > ah) {
        h = ah;
        w = (int) ((long) ah * mw / mh);
    }
    view.w = w > 0 ? w : 1;
    view.h = h > 0 ? h : 1;
    view.x = MARGIN + FRAME + (aw - view.w) / 2;
    view.y = top + FRAME + (ah - view.h) / 2;
    frame(c, view.x - FRAME, view.y - FRAME, view.w + 2 * FRAME, view.h + 2 * FRAME);
    pd_clip(c, view.x, view.y, view.w, view.h);
    draw_page(c, px);
    // A pixel of the markers' and the head's art: never below a canvas pixel.
    const int scale = view.w / (mw * up) > 1 ? view.w / (mw * up) : 1;
    int nm = 0;
    const struct pd_area_marker* m = ui->settings && ui->settings->mapItems ? area_markers(g, t, f->group, f->num, &nm) : NULL;
    for (int i = 0; i < nm; i++)
        draw_marker(c, m[i].hidden, sx(ox + m[i].x * tile + mid), sy(oy + m[i].y * tile + mid), scale, pd_area_marker_taken(&m[i], s));
    int headSize;
    const uint32_t* head = area_head(ui, g, s, &headSize);
    if (onFloor) {
        int cx = sx(fx), cy = sy(fy);
        if (head) {
            for (int y = 0; y < headSize * scale; y++)
                for (int x = 0; x < headSize * scale; x++) {
                    uint32_t p = head[(y / scale) * headSize + x / scale];
                    if (p != PD_MAP_CLEAR) pd_fill(c, cx - headSize * scale / 2 + x, cy - headSize * scale / 2 + y, 1, 1, p);
                }
        } else {
            cursor_pixels(c, cx - 8, cy - 8, 16, 16, false, CURSOR);
        }
    }
    pd_unclip(c);
    ui_add_hit(ui, view.x, view.y, view.w, view.h, HIT_MAP);
    // The bar: the place and the floor (or the tapped marker's item), then ME, REGION MAP and ZOOM at its right.
    char title[96];
    const struct pd_area_lent* lent = ui->areaLent;
    const char* place = lent ? lent->place(lent->ctx, f->num) : pd_mapsec_name(g, a->mapsec);
    if (ui->areaMarker >= 0 && ui->areaMarker < nm) {
        const struct pd_area_marker* k = &m[ui->areaMarker];
        snprintf(title, sizeof title, "%s%s%s", lent ? lent->item(lent->ctx, k->item) : pd_item_name(g, k->item), k->hidden ? " " : "",
                 k->hidden ? pd_tr("(hidden)") : "");
        if (pd_area_marker_taken(k, s)) {
            size_t len = strlen(title);
            snprintf(title + len, sizeof title - len, " %s", pd_tr("picked up"));
        }
    } else if (f->label[0]) {
        snprintf(title, sizeof title, "%s  %s", place ? place : "", f->label);
    } else {
        snprintf(title, sizeof title, "%s", place ? place : "");
    }
    buttonRight = c->w - MARGIN;
    buttonTop = CONTENT_Y;
    map_button(ui, c, ui->areaZoom ? "ZOOM OUT" : "ZOOM", HIT_MAP_ZOOM);
    map_button(ui, c, "REGION MAP", HIT_MAP_REGION);
    if (!onFloor && here >= 0) map_button(ui, c, "ME", HIT_MAP_ME);
    int tw = buttonRight - MARGIN;
    if (tw > 16) {
        int f0 = pd_list_box(c, MARGIN, CONTENT_Y, tw, 22);
        pd_fill(c, MARGIN + f0, CONTENT_Y + f0, tw - 2 * f0, 22 - 2 * f0, PD_TITLE_FILL);
        pd_text_fit(c, MARGIN + 6, pd_text_y(CONTENT_Y, 22), tw - 10, title, PD_TITLE_TEXT, PD_TITLE_SHADOW);
    }
    // A chip per floor along the bottom: the shown one marked, the player's with a pin dot.
    if (a->count > 1) {
        const int y = c->h - MARGIN - 22, gap = 3;
        int cw = (c->w - 2 * MARGIN - gap * (a->count - 1)) / a->count;
        if (cw > 72) cw = 72;
        if (cw < 30) cw = 30;
        int total = a->count * cw + (a->count - 1) * gap;
        // Too many to fit (Silph Co.'s eleven): the shown one kept in view.
        int x0 = total <= c->w - 2 * MARGIN ? (c->w - total) / 2 : MARGIN - (shown * (cw + gap) - (c->w - 2 * MARGIN - cw) / 2);
        if (total > c->w - 2 * MARGIN) {
            int minX = c->w - MARGIN - total;
            if (x0 > MARGIN) x0 = MARGIN;
            if (x0 < minX) x0 = minX;
        }
        pd_clip(c, MARGIN, y - 2, c->w - 2 * MARGIN, 26);
        for (int i = 0; i < a->count; i++) {
            int x = x0 + i * (cw + gap);
            if (x + cw < MARGIN || x > c->w - MARGIN) continue;
            ui_button(ui, c, x, y, cw, 22, a->floors[i].label, HIT_MAP_FLOOR + i);
            if (i == shown) pd_fill(c, x + 4, y + 22 - 5, cw - 8, 2, PD_VALUE);
            if (i == here) pd_fill(c, x + 3, y + 3, 4, 4, PD_VALUE);
        }
        pd_unclip(c);
    }
}

bool pd_ui_map_area_shown(void) { return areaShown != NULL; }

bool pd_ui_area_minimap(struct pd_ui* ui, const struct pd_game* g, const struct pd_snapshot* s,
                        const struct pd_host_info* host, struct pd_area_minimap* out) {
    static struct { unsigned rom; int group, num; uint32_t* px; int w, h; } mini = { .group = -1 };
    const struct pd_area* a = s ? player_area(ui, g, s, host) : NULL;
    if (!a || !area_shows(ui, g, s, a, host)) return false;
    const struct pd_area_tables* t = area_tables(ui, g, host);
    unsigned rom = area_rom(t, g);
    if (mini.rom != rom || mini.group != s->mapGroup || mini.num != s->mapNum) {
        free(mini.px);
        mini.px = NULL;
        mini.rom = rom;
        mini.group = s->mapGroup;
        mini.num = s->mapNum;
        int w, h;
        pd_area_gb_palettes(s->gbBgPalsOk ? s->gbBgPals : NULL);
        uint32_t* full = pd_area_render(g, t, s->mapGroup, s->mapNum, &w, &h);
        if (full) mini.px = pd_area_shrink(full, w, h, pd_area_tile(t) / 4, &mini.w, &mini.h);
        free(full);
    }
    if (!mini.px) return false;
    const int i = pd_area_index(a, s->mapGroup, s->mapNum);
    *out = (struct pd_area_minimap) { mini.px, mini.w, mini.h, 4, s->x, s->y, NULL, 0, i >= 0 ? a->floors[i].label : "",
                                      i >= 0 ? a->floors[i].originX : 0, i >= 0 ? a->floors[i].originY : 0, NULL, 0, s };
    out->head = area_head(ui, g, s, &out->headSize);
    if (ui->settings && ui->settings->mapItems) out->markers = area_markers(g, t, s->mapGroup, s->mapNum, &out->markerCount);
    return true;
}

// The MAP tab's AREA map where it comes before the region map: the player's place with a map of its own (a town, a route, a
// cave, a building; MAP OPENS ON picks which map comes first, the other a button away), or a picked place's. True = drawn;
// [here]: the player's area, NULL = none. A new place drops the floor and marker picked in the last.
static bool area_first(struct pd_ui* ui, struct pd_canvas* c, const struct pd_game* g, const struct pd_snapshot* s,
                       const struct pd_host_info* host, const struct pd_area** here) {
    lastGame = g;
    const struct pd_area* area = *here = s ? player_area(ui, g, s, host) : NULL;
    static int lastG = -1, lastN = -1;
    if (s && (s->mapGroup != lastG || s->mapNum != lastN)) {
        lastG = s->mapGroup;
        lastN = s->mapNum;
        ui->areaFloor = ui->areaMarker = -1;
        if (ui->areaHeldGroup != s->mapGroup || ui->areaHeldNum != s->mapNum) ui->areaHeldGroup = -1;
    }
    areaShown = NULL;
    areaShownPlace = false;
    // A place picked on the region map, its AREA map opened from there: REGION MAP / BACK come back.
    if (ui->areaPlace >= 0) {
        const struct pd_area* pa = place_area(ui, g, host, ui->areaPlace);
        if (pa) {
            area_pane(ui, c, g, s, host, pa);
            areaShownPlace = true;
            return true;
        }
        ui->areaPlace = -1;
    }
    if (!area || !area_shows(ui, g, s, area, host)) return false;
    area_pane(ui, c, g, s, host, area);
    return true;
}

bool pd_ui_area_tab(struct pd_ui* ui, struct pd_canvas* c, const struct pd_game* g, const struct pd_snapshot* s, bool* here) {
    const struct pd_area* a = NULL;
    *here = false;
    if (!ui->areaLent) { // the cart that lent them is gone, and what was drawn last with it
        areaShown = NULL;
        areaHere.ok = false;
        return false;
    }
    const bool drawn = area_first(ui, c, g, s, NULL, &a);
    *here = a != NULL;
    return drawn;
}

bool pd_ui_area_has(const struct pd_ui* ui, int place) { return ui->areaLent && place_area(ui, NULL, NULL, place) != NULL; }

void pd_ui_area_open(struct pd_ui* ui, int place) {
    if (place >= 0) {
        ui->areaPlace = place;
    } else {
        ui->areaPickGroup = areaHere.area.floors[0].group;
        ui->areaPickNum = areaHere.area.floors[0].num;
        ui->areaPickShow = 1;
    }
    ui->areaFloor = ui->areaMarker = -1;
}

void ui_map_tab(struct pd_ui* ui, struct pd_canvas* c, const struct pd_game* g, const struct pd_snapshot* s,
                const struct pd_host_info* host) {
    const struct pd_area* area;
    if (area_first(ui, c, g, s, host, &area)) return;
    const struct pd_map_art* art = pd_map_art(g);
    if (!art) {
        // Retail FireRed / Emerald (and the Game Boy games it draws) have their art in the ROM; a hack whose map this
        // port doesn't draw yet (SoulGold, Monomyth...) isn't the ROM's fault (Steam Deck players read it that way).
        if (g->retail || g->kind == PD_GAME_GB) ui_notice(c, "NO MAP", "The region map's art wasn't found", "in this ROM.");
        else ui_notice(c, "NO MAP", "This game's map isn't drawn", "here yet.");
        return;
    }
    int playerPage = -1, ptx = 0, pty = 0;
    bool hasPlayer = pd_map_player_tile(g, s, &playerPage, &ptx, &pty);
    lastPlayerPage = hasPlayer ? playerPage : -1;
    lastPlayerTx = ptx;
    lastPlayerTy = pty;
    int page = ui->mapPage >= 0 ? ui->mapPage : hasPlayer ? playerPage : 0;
    if (page >= art->pages) page = 0;
    layout(c, art, page);
    frame(c, view.x - FRAME, view.y - FRAME, view.w + 2 * FRAME, view.h + 2 * FRAME);
    draw_page(c, art->page[page]);

    // What the cursor and label show: the tapped place, else where the player is.
    struct pd_tile_rect rects[MAX_RECTS];
    int n = 0;
    const char* name = "";
    const char* dungeon = NULL;
    if (ui->mapSel >= 0 || ui->mapDungeon >= 0 || ui->mapPage >= 0) {
        int main = ui->mapSel >= 0 ? ui->mapSel : ui->mapDungeon;
        name = pd_mapsec_name(g, main);
        if (ui->mapDungeon >= 0) {
            rects[n++] = (struct pd_tile_rect) { ui->mapSelTx, ui->mapSelTy, 1, 1 };
            if (ui->mapSel >= 0) dungeon = pd_mapsec_name(g, ui->mapDungeon);
        } else {
            int p;
            n = pd_map_tiles(g, main, &p, rects, MAX_RECTS);
        }
    } else if (hasPlayer && page == playerPage) {
        int p;
        n = pd_map_tiles(g, pd_map_player_section(g, s), &p, rects, MAX_RECTS);
        name = pd_mapsec_name(g, s->mapsec);
    } else if (g->kind == PD_GAME_GB && !hasPlayer && s->valid && s->posOk) {
        name = pd_mapsec_name(g, s->mapsec);  // off the map (FAST SHIP): its name, no cursor
    }
    int gender = s->gender == 1 ? 1 : 0;
    pd_clip(c, view.x, view.y, view.w, view.h);
    if (hasPlayer && page == playerPage && art->hasHead[gender]) draw_head(c, art->head[gender], ptx, pty);
    pd_unclip(c);
    for (int i = 0; i < n; i++) cursor_pixels(c, rects[i].x * 8, rects[i].y * 8, rects[i].w * 8, rects[i].h * 8, ui->mapBlink, g->kind == PD_GAME_GB ? PD_GB_INK : CURSOR);
    int below = label(c, g, name, dungeon);
    ui_add_hit(ui, view.x, view.y, view.w, view.h, HIT_MAP);

    // Over the map's top right: PLACES, ME, the other page(s) (MapScreen's order, left to right).
    buttonRight = view.x + view.w - 4;
    buttonTop = view.y + (below ? below + 2 : 4);
    if (ui->shoulderTabs) {
        if (art->pages > 1) map_button(ui, c, pd_map_page_name(g, (page + 1) % art->pages), HIT_MAP_REGION);
        if (host && host->flyReady) map_button(ui, c, "FLY", HIT_MAP_FLY);
        map_button(ui, c, "ME", HIT_MAP_ME);
        map_button(ui, c, "PLACES", HIT_MAP_PLACES);
    } else {
        map_button(ui, c, "PLACES", HIT_MAP_PLACES);
        if (host && host->flyReady) map_button(ui, c, "FLY", HIT_MAP_FLY);
        // an empty tile picked on the player's own page too: its label is blank, and ME is the way back
        if (ui->mapSel >= 0 || ui->mapDungeon >= 0 || ui->mapPage >= 0)
            map_button(ui, c, "ME", HIT_MAP_ME);
        if (art->pages > 1) map_button(ui, c, pd_map_page_name(g, (page + 1) % art->pages), HIT_MAP_REGION);
    }
    // AREA MAP: the player's place has a map of its own (outdoors or in), its own map a button away; or the place picked
    // on the map has one (the app's pick card).
    if ((area && ui->mapPage < 0 && ui->mapSel < 0 && ui->mapDungeon < 0) ||
        (ui->mapSel >= 0 && place_area(ui, g, host, ui->mapDungeon >= 0 ? ui->mapDungeon : ui->mapSel))) {
        buttonRight = view.x + view.w - 4;
        buttonTop += 26;
        map_button(ui, c, "AREA MAP", HIT_MAP_AREA);
    }
    // FREE FLIGHT's TAKE OFF (LAND while up) under the row, at its right end (MapScreen's TakeOffButton, under FLY).
    if (host && host->flightReady) {
        buttonRight = view.x + view.w - 4;
        buttonTop += 26;
        map_button(ui, c, host->flying ? "LAND" : "TAKE OFF", HIT_MAP_TAKE_OFF);
    }
}

// MAP's FLY: the towns the game would fly to.
void ui_fly_overlay(struct pd_ui* ui, struct pd_canvas* c) {
    pd_dim(c, 0xE6);
    ui_add_hit(ui, 0, 0, c->w, c->h, HIT_SCRIM);
    int x = MARGIN, w = c->w - 2 * MARGIN, y = CONTENT_Y;
    int f = pd_header_box(c, x, y, w, 24);
    pd_text(c, x + f + 6, pd_text_y(y, 24), pd_tr("FLY"), PD_HEADER_TEXT, PD_HEADER_SHADOW);
    y += 28;
    int lf = pd_list_box(c, x, y, w, c->h - y - MARGIN);
    int ix = x + lf, iy = y + lf + 1, iw = w - 2 * lf, ih = c->h - y - MARGIN - 2 * lf - 2;
    ui_add_scroll_hit(ui, ix, iy, iw, ih, HIT_SCRIM);
    ui->placesScroll = ui_clamp_scroll(ui->placesScroll, ui->flyCount * PLACE_ROW, ih);
    pd_clip(c, ix, iy, iw, ih);
    for (int i = ui->placesScroll / PLACE_ROW; i < ui->flyCount; i++) {
        int ry = iy + i * PLACE_ROW - ui->placesScroll;
        if (ry >= iy + ih) break;
        if (ui->pressedId == HIT_FLY_TOWN + i) pd_fill(c, ix, ry, iw, PLACE_ROW, PD_ROW_SELECTED);
        pd_text_fit(c, ix + 14, pd_text_y(ry, PLACE_ROW), iw - 28, ui->flyNames[i], PD_LABEL, PD_LABEL_SHADOW);
        if (i < ui->flyCount - 1) ui_row_divider(c, ix + 2, ry + PLACE_ROW - 1, iw - 4);
        int top = ry < iy ? iy : ry;
        int bottom = ry + PLACE_ROW > iy + ih ? iy + ih : ry + PLACE_ROW;
        ui_add_scroll_hit(ui, ix, top, iw, bottom - top, HIT_FLY_TOWN + i);
    }
    pd_unclip(c);
    ui_list_rail(ui, c, ix + iw, iy, ih, ui->placesScroll, ui->flyCount * PLACE_ROW);
}

void ui_places_overlay(struct pd_ui* ui, struct pd_canvas* c, const struct pd_game* g) {
    build_places(g);
    pd_dim(c, 0xE6);
    ui_add_hit(ui, 0, 0, c->w, c->h, HIT_SCRIM);
    int x = MARGIN, w = c->w - 2 * MARGIN, y = CONTENT_Y;
    int f = pd_header_box(c, x, y, w, 24);
    pd_text(c, x + f + 6, pd_text_y(y, 24), pd_tr("PLACES"), PD_HEADER_TEXT, PD_HEADER_SHADOW);
    y += 28;
    int lf = pd_list_box(c, x, y, w, c->h - y - MARGIN);
    int ix = x + lf, iy = y + lf + 1, iw = w - 2 * lf, ih = c->h - y - MARGIN - 2 * lf - 2;
    ui_add_scroll_hit(ui, ix, iy, iw, ih, HIT_SCRIM);
    // The row a host's D-pad cursor moves onto comes wholly into view (a row cut at the window's edge).
    static int seenFocus = -1;
    if (ui->focusId != seenFocus && ui->focusId >= HIT_PLACE && ui->focusId < HIT_PLACE + placeCount)
        ui->placesScroll = ui_scroll_to(ui->placesScroll, (ui->focusId - HIT_PLACE) * PLACE_ROW, PLACE_ROW, ih);
    seenFocus = ui->focusId;
    ui->placesScroll = ui_clamp_scroll(ui->placesScroll, placeCount * PLACE_ROW, ih);
    pd_clip(c, ix, iy, iw, ih);
    for (int i = ui->placesScroll / PLACE_ROW; i < placeCount; i++) {
        int ry = iy + i * PLACE_ROW - ui->placesScroll;
        if (ry >= iy + ih) break;
        int ty = pd_text_y(ry, PLACE_ROW);
        if (places[i].mapsec < 0) {
            pd_text(c, ix + 6, ty, places[i].name, PD_VALUE, PD_VALUE_SHADOW);
            continue;
        }
        if (ui->pressedId == HIT_PLACE + i) pd_fill(c, ix, ry, iw, PLACE_ROW, PD_ROW_SELECTED);
        pd_text_fit(c, ix + 14, ty, iw - 100, places[i].name, PD_LABEL, PD_LABEL_SHADOW);
        int page;
        struct pd_tile_rect r;
        if (pd_map_tiles(g, places[i].mapsec, &page, &r, 1) && page > 0) {
            pd_text_right(c, ix + iw - 10, ty, pd_map_page_name(g, page), PD_MUTED, PD_MUTED_SHADOW);
        }
        // Between two places (not over a heading).
        if (i < placeCount - 1 && places[i + 1].mapsec >= 0) ui_row_divider(c, ix + 2, ry + PLACE_ROW - 1, iw - 4);
        int top = ry < iy ? iy : ry;
        int bottom = ry + PLACE_ROW > iy + ih ? iy + ih : ry + PLACE_ROW;
        ui_add_scroll_hit(ui, ix, top, iw, bottom - top, HIT_PLACE + i);
    }
    pd_unclip(c);
    ui_list_rail(ui, c, ix + iw, iy, ih, ui->placesScroll, placeCount * PLACE_ROW);
}

bool ui_map_act(struct pd_ui* ui, int id) {
    if (ui->overlay == PD_OVERLAY_FLY) {
        if (id >= HIT_FLY_TOWN && id < HIT_FLY_TOWN + ui->flyCount) {
            ui->flyPick = id - HIT_FLY_TOWN;
            ui->overlay = PD_OVERLAY_NONE;
            ui->action = PD_ACTION_FLY_TO;
            return true;
        }
        if (id == HIT_SCRIM) {
            ui->overlay = PD_OVERLAY_NONE;
            return true;
        }
        return false;
    }
    if (ui->overlay == PD_OVERLAY_PLACES) {
        if (id >= HIT_PLACE && id < HIT_PLACE + placeCount && places[id - HIT_PLACE].mapsec >= 0 && lastGame) {
            int mapsec = places[id - HIT_PLACE].mapsec, page;
            struct pd_tile_rect r;
            if (pd_map_tiles(lastGame, mapsec, &page, &r, 1)) {
                ui->mapPage = page;
                ui->mapSel = mapsec;
                ui->mapDungeon = -1;
            }
            ui->overlay = PD_OVERLAY_NONE;
            return true;
        }
        if (id == HIT_SCRIM) {
            ui->overlay = PD_OVERLAY_NONE;
            return true;
        }
        return false;
    }
    if (ui->tab != PD_TAB_MAP || ui->overlay != PD_OVERLAY_NONE || !lastGame) return false;
    if (areaShown) {
        const struct pd_area* a = areaShown;
        if (id >= HIT_MAP_FLOOR && id < HIT_MAP_FLOOR + a->count) {
            ui->areaFloor = id - HIT_MAP_FLOOR;
            ui->areaMarker = -1;
            return true;
        }
        switch (id) {
        case HIT_MAP: { // a tap on a marker names it, anywhere else clears the name
            if (!areaMarks.count || areaMarks.group != a->floors[areaFloorShown].group ||
                areaMarks.num != a->floors[areaFloorShown].num || !ui->settings || !ui->settings->mapItems) {
                ui->areaMarker = -1;
                return true;
            }
            const struct pd_area_floor* sf = &a->floors[areaFloorShown];
            float tx = (crop.l + (float) (ui->touchX0 - view.x) * (crop.r - crop.l) / view.w) / areaTile - sf->originX;
            float ty = (crop.t + (float) (ui->touchY0 - view.y) * (crop.b - crop.t) / view.h) / areaTile - sf->originY;
            // Within 0.75 of a tile, or 6 canvas pixels on a map fitted small.
            float tilePx = (float) view.w * areaTile / (float) (crop.r - crop.l);
            ui->areaMarker = pd_area_marker_hit(areaMarks.m, areaMarks.count, tx, ty, tilePx > 8 ? 0.75f : 6.0f / tilePx);
            return true;
        }
        case HIT_MAP_REGION:
            if (areaShownPlace) { // back to the region map, the place still picked
                ui->areaPlace = ui->areaFloor = ui->areaMarker = -1;
                return true;
            }
            ui->areaPickGroup = a->floors[0].group;
            ui->areaPickNum = a->floors[0].num;
            ui->areaPickShow = 0;
            return true;
        case HIT_MAP_ME:
            ui->areaFloor = -1;
            ui->areaMarker = -1;
            return true;
        case HIT_MAP_ZOOM:
            ui->areaZoom = !ui->areaZoom;
            return true;
        default:
            return false;
        }
    }
    if (id == HIT_MAP_AREA && (ui->mapSel >= 0 || areaHere.ok)) {
        pd_ui_area_open(ui, ui->mapDungeon >= 0 && ui->mapSel >= 0 ? ui->mapDungeon : ui->mapSel);
        return true;
    }
    const struct pd_map_art* art = pd_map_art(lastGame);
    int pages = art ? art->pages : 1;
    int shown = ui->mapPage >= 0 ? ui->mapPage : lastPlayerPage >= 0 ? lastPlayerPage : 0;
    switch (id) {
    case HIT_MAP: {
        int tx = (crop.l + (ui->touchX0 - view.x) * (crop.r - crop.l) / view.w) / 8;
        int ty = (crop.t + (ui->touchY0 - view.y) * (crop.b - crop.t) / view.h) / 8;
        // The player's own tile: back to following the player.
        if (shown == lastPlayerPage && tx == lastPlayerTx && ty == lastPlayerTy) {
            ui->mapSel = ui->mapDungeon = -1;
            ui->mapPage = -1;
            return true;
        }
        int mapsec, dungeon;
        pd_map_pick(lastGame, shown, tx, ty, &mapsec, &dungeon);
        ui->mapPage = shown;
        ui->mapSel = mapsec;
        ui->mapDungeon = dungeon;
        ui->mapSelTx = tx;
        ui->mapSelTy = ty;
        return true;
    }
    case HIT_MAP_REGION:
        ui->mapPage = (shown + 1) % pages;
        ui->mapSel = ui->mapDungeon = -1;
        return true;
    case HIT_MAP_ME:
        ui->mapPage = ui->mapSel = ui->mapDungeon = -1;
        return true;
    case HIT_MAP_PLACES:
        ui->overlay = PD_OVERLAY_PLACES;
        ui->placesScroll = 0;
        return true;
    case HIT_MAP_FLY:
        ui->action = PD_ACTION_FLY_ASK;
        return true;
    case HIT_MAP_TAKE_OFF:
        ui->action = PD_ACTION_FLIGHT;
        return true;
    default:
        return false;
    }
}

// The same map frame, bounded stretch, nearest-neighbour scaling, label and cursor
// for another backend's already-composed art. The normal GBA path still builds its
// own page, head and selection above.
enum pd_map_input pd_ui_map_control(int* action, int count, int dx, int dy, bool accept, bool back, bool places) {
    if (*action >= count) *action = -1;
    if (back) {
        if (*action >= 0 || count == 0) return PD_MAP_CLOSE;
        *action = 0;
        return PD_MAP_IDLE;
    }
    if (*action >= 0) {
        *action = pd_ui_list_step(*action, count, dx);
        if (accept) return PD_MAP_CHOOSE;
        if (dy < 0) *action = -1;
        return PD_MAP_IDLE;
    }
    if (places && count) return PD_MAP_OPEN_PLACES;
    if (accept) return PD_MAP_CENTER;
    return dx || dy ? PD_MAP_MOVE : PD_MAP_IDLE;
}

struct pd_map_viewport pd_ui_map_view(struct pd_canvas* c, const struct pd_map_source* source) {
    if (!source || !source->pixels || source->width < 1 || source->height < 1 ||
        source->width > 4096 || source->height > 4096 || c->w < 32 || c->h < 32 || c->w > 4096) {
        ui_notice(c, "NO MAP", "The region map's art wasn't found", "in this ROM.");
        return (struct pd_map_viewport){0};
    }
    layout_box(c, source->width, source->height, 0, 0, source->width, source->height);
    frame(c, view.x - FRAME, view.y - FRAME, view.w + 2 * FRAME, view.h + 2 * FRAME);
    draw_page(c, source->pixels);
    if (source->cursorX >= 0 && source->cursorY >= 0 && source->cursorW > 0 && source->cursorH > 0 &&
        source->cursorX <= mapW - source->cursorW && source->cursorY <= mapH - source->cursorH)
        cursor_pixels(c, source->cursorX, source->cursorY, source->cursorW, source->cursorH, false, CURSOR);
    const struct pd_game game = {0};
    label(c, &game, source->name, NULL);
    return (struct pd_map_viewport){view.x, view.y, view.w, view.h};
}
