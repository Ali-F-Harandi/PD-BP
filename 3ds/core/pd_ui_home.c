// HOME (the app's companion HOME tab, HomeScreen.kt / HomeLayouts.kt): the party, the map, the trainer's money and
// badges and the clock in one page, with a row of shortcuts to the tabs that start off the bar. The desktop companion
// has one room (320x240 above its tab bar), so it draws the STANDARD shape: the party 2 x 3 on the left, the map and
// the small cards on the right, the shortcuts along the bottom.
#include <stdio.h>
#include <string.h>
#include <time.h>

#include "pd_icon.h"
#include "pd_tables.h"
#include "pd_ui_internal.h"

#define HM 4 // the page's margin
#define HG 4 // between two cards
#define HF 4 // a window's frame
#define STRIP_H 34
#define TRAINER_H 58
#define DEVICE_H 18

static void home_window(struct pd_canvas* c, int x, int y, int w, int h) {
    if (w < 8 || h < 8) return;
    pd_list_box(c, x, y, w, h);
}

static const char* mon_name(const struct pd_game* g, const struct pd_mon* m, char* buf, size_t len) {
    if (m->nickname[0]) {
        snprintf(buf, len, "%s", m->nickname);
        return buf;
    }
    return pd_species_name(g, m->species, buf, len);
}

// One party slot, the app's HOME shape: level top right, the name centred, the HP bar and its numbers under it.
static void home_slot(struct pd_ui* ui, struct pd_canvas* c, const struct pd_game* g, const struct pd_snapshot* s,
                      int index, int x, int y, int w, int h) {
    if (w < 16 || h < 18) return;
    // The app's six party places stay visible when the party is smaller: a card frame, then its fill.
    pd_round_rect(c, x, y, w, h, 2, PD_DIVIDER);
    pd_round_rect(c, x + 1, y + 1, w - 2, h - 2, 1, PD_LIST_FILL);
    if (index >= s->partyCount) return;
    const struct pd_mon* m = &s->party[index];
    const bool egg = m->egg || m->species == PD_SPECIES_EGG;
    pd_clip(c, x + 1, y + 1, w - 2, h - 2);
    char level[16];
    snprintf(level, sizeof level, "Lv%d", m->level);
    // A line's capitals are rows 4 to 12 of what is passed here (pd_text_y), so each sits a little above where it shows.
    pd_text_right(c, x + w - 3, y, level, PD_VALUE, PD_VALUE_SHADOW);
    if (m->status) ui_status_badge(c, x + 3, y + 2, m->status);
    char name[40];
    const char* label = mon_name(g, m, name, sizeof name);
    int tw = pd_text_width(label);
    if (tw > w - 4) tw = w - 4;
    pd_text_fit(c, x + (w - tw) / 2, y + 11, tw, label, PD_LABEL, PD_LABEL_SHADOW);
    if (!egg) {
        char hp[24];
        snprintf(hp, sizeof hp, "%d/%d", m->hp, m->maxHp);
        const int barW = w - 26; // ui_hp_bar adds the 16 px HP tag and its frame
        if (barW > 4) ui_hp_bar(c, x + 5, y + 27, barW, m->hp, m->maxHp);
        if (h >= 48) {
            int hw = pd_text_width(hp);
            if (hw > w - 4) hw = w - 4;
            pd_text_fit(c, x + (w - hw) / 2, y + 31, hw, hp, PD_LABEL, PD_LABEL_SHADOW);
        }
    }
    pd_unclip(c);
    ui_add_hit(ui, x, y, w, h, HIT_SLOT + index);
}

static void home_party(struct pd_ui* ui, struct pd_canvas* c, const struct pd_game* g, const struct pd_snapshot* s,
                       int x, int y, int w, int h) {
    home_window(c, x, y, w, h);
    const int ix = x + HF, iy = y + HF, iw = w - 2 * HF, ih = h - 2 * HF;
    const int cw = (iw - HG) / 2, ch = (ih - 2 * HG) / 3;
    for (int i = 0; i < PD_PARTY_SIZE; i++) {
        const int col = i % 2, row = i / 2;
        home_slot(ui, c, g, s, i, ix + col * (cw + HG), iy + row * (ch + HG), cw, ch);
    }
}

static void home_map(struct pd_ui* ui, struct pd_canvas* c, const struct pd_game* g, const struct pd_snapshot* s,
                     int x, int y, int w, int h) {
    home_window(c, x, y, w, h);
    const int ix = x + HF, iy = y + HF, iw = w - 2 * HF, ih = h - 2 * HF;
    if (iw > 8 && ih > 8) ui_map_thumb(c, g, s, ix, iy, iw, ih);
    // The place in the map's top-left corner, as the app's MAP card: a tag over the picture, not a strip under it.
    const char* name = s && s->valid ? pd_mapsec_name(g, s->mapsec) : "";
    if (name && *name && iw > 16) {
        int tw = pd_text_width(name);
        int tagW = tw + 8;
        if (tagW > iw - 6) tagW = iw - 6;
        pd_fill(c, ix + 3, iy + 3, tagW, 14, PD_HEADER_FILL);
        pd_text_fit(c, ix + 7, pd_text_y(iy + 3, 14), tagW - 8, name, PD_HEADER_TEXT, PD_HEADER_SHADOW);
    }
    ui_add_hit(ui, x, y, w, h, HIT_HOME_MAP);
}


static void home_device(struct pd_canvas* c, const struct pd_host_info* host, int x, int y, int w, int h) {
    home_window(c, x, y, w, h);
    char buf[32];
    time_t now = time(NULL);
    struct tm* tm = localtime(&now);
    snprintf(buf, sizeof buf, "%02d:%02d", tm ? tm->tm_hour : 0, tm ? tm->tm_min : 0);
    const int ty = pd_text_y(y, h);
    const bool battery = host && host->batteryPct >= 0;
    // The clock is centred when there is no battery beside it (the desktop cores have none, so its 0% never shows).
    const int tx = battery ? x + HF : x + (w - pd_text_width(buf)) / 2;
    pd_text(c, tx, ty, buf, PD_VALUE, PD_VALUE_SHADOW);
    if (battery) {
        snprintf(buf, sizeof buf, "%d%%", host->batteryPct);
        pd_text_right(c, x + w - HF, ty, buf, PD_LABEL, PD_LABEL_SHADOW);
    }
}

static void home_shortcuts(struct pd_ui* ui, struct pd_canvas* c, const struct pd_game* g, int y) {
    // The app's HOME_SHORTCUTS, in its order: NUZLOCHE, CHEEVOS, STATES, GUIDE.
    static const enum pd_tab WANTED[] = { PD_TAB_NUZLOCKE, PD_TAB_ACHIEVEMENTS, PD_TAB_STATES, PD_TAB_GUIDE };
    enum pd_tab tabs[6];
    int n = 0;
    for (unsigned i = 0; i < sizeof WANTED / sizeof *WANTED; i++)
        if (ui_tab_available(ui, g, WANTED[i])) tabs[n++] = WANTED[i];
    if (!n) return;
    const int x0 = HM, w0 = c->w - 2 * HM;
    int capacity = (w0 + HG) / (44 + HG);
    if (capacity < 1) capacity = 1;
    const int columns = 4; // the app's four HOME shortcuts, whatever number this host has
    if (capacity > columns) capacity = columns;
    if (capacity > n) capacity = n;
    const int tw = (w0 - (columns - 1) * HG) / columns;
    for (int i = 0; i < capacity; i++) {
        const int x = x0 + i * (tw + HG);
        home_window(c, x, y, tw, STRIP_H);
        // The icon in a 16 px box 3 px into the frame (at 2 it sat on the frame's inner line: an RG DS+ photo, 1.7.2 beta 5),
        // the label's capitals a pixel under the box (pd_text_y: rows 4 to 12 of the line drawn here).
        const struct pd_art* art = ui_tab_art(tabs[i]);
        if (art) ui_art(c, art, x + (tw - art->w) / 2, y + 3 + (16 - art->h) / 2, 1);
        const char* label = ui_tab_label(tabs[i]);
        int lw = pd_text_width(label);
        if (lw > tw - 6) lw = tw - 6;
        pd_text_fit(c, x + (tw - lw) / 2, y + STRIP_H - 18, lw, label, PD_LABEL, PD_LABEL_SHADOW);
        ui_add_hit(ui, x, y, tw, STRIP_H, HIT_HOME_SHORTCUT + tabs[i]);
    }
}

void ui_home_tab(struct pd_ui* ui, struct pd_canvas* c, const struct pd_game* g, const struct pd_snapshot* s,
                 const struct pd_host_info* host) {
    // The app's HOME is dense (a 320 px page holds a 2 x 3 party, four cards and a shortcut row): its small type.
    const int oldFont = pd_font_size_small();
    pd_font_size_set(1);
    const int W = c->w;
    const int stripY = c->h - HM - STRIP_H;
    const int roomY = HM, roomH = stripY - HG - roomY;
    if (roomH < 48) {
        home_shortcuts(ui, c, g, stripY);
        pd_font_size_set(oldFont);
        return;
    }
    const int leftW = (W - 3 * HM - HG) / 2;
    const int rightX = HM + leftW + HG, rightW = W - HM - rightX;
    home_party(ui, c, g, s, HM, roomY, leftW, roomH);

    // The map, then the clock / battery card under it (the app's right half).
    int mapH = roomH - HG - DEVICE_H;
    if (mapH < 56) mapH = 56;
    if (mapH > roomH - HG - DEVICE_H) mapH = roomH - HG - DEVICE_H;
    home_map(ui, c, g, s, rightX, roomY, rightW, mapH);
    home_device(c, host, rightX, roomY + mapH + HG, rightW, DEVICE_H);
    home_shortcuts(ui, c, g, stripY);
    pd_font_size_set(oldFont);
}
