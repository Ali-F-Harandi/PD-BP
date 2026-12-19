// SHINY HUNT: the app's HuntScreen - the counter on one page (the target as it looks shiny, the count, + / -, BY NOW, the
// next milestone, TIME, PER HOUR, PHASES; a RESETS hunt's LOAD SLOT / RESTART GAME; FOUND IT and OPTIONS), OPTIONS as a
// list (TARGET, METHOD, ODDS, COUNT, STEP, the phases, PUT ON HOLD, NEW HUNT, EARLIER HUNTS), and its picks. With no hunt
// going: what it does, START A HUNT and the earlier hunts. pd_hunt.c counts.
#include <stdio.h>
#include <string.h>
#include <time.h>

#include "pd_guide.h"
#include "pd_hunt.h"
#include "pd_icon.h"
#include "pd_tables.h"
#include "pd_tr.h"
#include "pd_ui_internal.h"

#define TITLE_H 24

enum view { VIEW_MAIN, VIEW_OPTIONS, VIEW_PICK, VIEW_CONFIRM };
enum pick { PICK_START, PICK_METHOD, PICK_TARGET, PICK_ODDS, PICK_STEP, PICK_COUNT, PICK_EARLIER };
enum confirm { CONFIRM_FOUND, CONFIRM_DELETE };

static const char* const METHODS[PD_HUNT_METHODS] = { "ENCOUNTERS", "RESETS", "EGGS", "BY HAND" };
static const char* const METHOD_LINES[PD_HUNT_METHODS] = {
    "Every wild POKéMON you meet counts", "A gift, a starter or a legendary: each new one after LOAD STATE counts",
    "Every egg that hatches counts", "Only + and - count",
};
static const int COUNT_STEPS[6] = { 10, 100, 1000, -1, -10, -100 };

static int64_t now_ms(void) { return (int64_t) time(NULL) * 1000; }

// 8192 -> "8,192".
static void grouped(char* out, size_t n, long v) {
    char raw[24];
    snprintf(raw, sizeof raw, "%ld", v < 0 ? -v : v);
    const int len = (int) strlen(raw);
    size_t at = 0;
    if (v < 0 && at + 1 < n) out[at++] = '-';
    for (int i = 0; i < len && at + 2 < n; i++) {
        if (i && (len - i) % 3 == 0) out[at++] = ',';
        out[at++] = raw[i];
    }
    out[at] = 0;
}

static void odds_label(char* out, size_t n, int odds) {
    char num[24];
    grouped(num, sizeof num, odds);
    snprintf(out, n, pd_tr("1 IN %s"), num);
}

static void percent(char* out, size_t n, double p) {
    if (p >= 0.999) snprintf(out, n, "99%%+");
    else if (p > 0 && p < 0.01) snprintf(out, n, "<1%%");
    else snprintf(out, n, "%d%%", (int) (p * 100));
}

static void duration(char* out, size_t n, int64_t ms) {
    const long minutes = (long) (ms / 60000);
    char mm[8];
    snprintf(mm, sizeof mm, "%02ld", minutes % 60);
    snprintf(out, n, pd_tr("%dH %sM"), (int) (minutes / 60), mm);
}

static const char* target_label(const struct pd_game* g, const struct pd_hunt* h, char* buf, size_t n) {
    if (!h->target) return pd_tr("ANY SHINY");
    if (h->targetName[0]) return h->targetName;
    return pd_species_name(g, h->target, buf, n);
}

// A POKéMON's party icon at [scale] (32 x 32 at 1), shiny where [shiny].
static void icon(struct pd_canvas* c, const struct pd_game* g, int species, bool shiny, int x, int y, int scale) {
    const uint32_t* px = species > 0 ? pd_mon_icon_pixels(g, species, shiny) : NULL;
    if (!px) return;
    for (int py = 0; py < PD_ICON; py++)
        for (int qx = 0; qx < PD_ICON; qx++) {
            const uint32_t p = px[py * PD_ICON + qx];
            if (p != 0xff000000u) pd_fill(c, x + qx * scale, y + py * scale, scale, scale, p & 0xffffff);
        }
}

// --- the list (OPTIONS, a pick, the earlier hunts) ---

enum row_kind { ROW_GROUP, ROW_ITEM, ROW_NOTE };
struct row {
    enum row_kind kind;
    char label[48], value[40], sub[96];
    int action, value2; // what a tap does (the page's own meaning), and its value
    int64_t hunt;
    int species;
    bool marked; // a pick's current choice
};
#define ROWS (PD_HUNTS_MAX + 48)
static struct row rows[ROWS];
static int rowCount;

static struct row* add(enum row_kind kind, const char* label) {
    if (rowCount == ROWS) return NULL;
    struct row* r = &rows[rowCount++];
    memset(r, 0, sizeof *r);
    r->kind = kind;
    snprintf(r->label, sizeof r->label, "%s", label ? label : "");
    r->action = -1;
    return r;
}

enum options_action { OPT_TARGET, OPT_METHOD, OPT_ODDS, OPT_COUNT, OPT_STEP, OPT_HOLD, OPT_NEW, OPT_EARLIER };

static void earlier_rows(const struct pd_game* g) {
    bool any = false;
    for (int i = 0; i < pd_hunts.count; i++) {
        const struct pd_hunt* h = &pd_hunts.hunts[i];
        if (h->status == PD_HUNT_ACTIVE) continue;
        if (!any) add(ROW_GROUP, pd_tr("EARLIER HUNTS"));
        any = true;
        char name[48], num[24];
        struct row* r = add(ROW_ITEM, target_label(g, h, name, sizeof name));
        if (!r) break;
        grouped(num, sizeof num, h->count);
        snprintf(r->value, sizeof r->value, "%s", num);
        snprintf(r->sub, sizeof r->sub, pd_tr(h->status == PD_HUNT_FOUND ? "FOUND · %s" : "ON HOLD · %s"), pd_tr(METHODS[h->method]));
        r->action = OPT_EARLIER;
        r->hunt = h->id;
        r->species = h->target;
    }
}

static void options_rows(const struct pd_game* g, const struct pd_hunt* h) {
    char buf[48];
    add(ROW_GROUP, pd_tr("THIS HUNT"));
    struct row* r = add(ROW_ITEM, pd_tr("TARGET"));
    snprintf(r->value, sizeof r->value, "%s", target_label(g, h, buf, sizeof buf));
    r->action = OPT_TARGET;
    r = add(ROW_ITEM, pd_tr("METHOD"));
    snprintf(r->value, sizeof r->value, "%s", pd_tr(METHODS[h->method]));
    snprintf(r->sub, sizeof r->sub, "%s", pd_tr(METHOD_LINES[h->method]));
    r->action = OPT_METHOD;
    r = add(ROW_ITEM, pd_tr("ODDS"));
    odds_label(r->value, sizeof r->value, pd_hunt_odds_of(h));
    if (!h->odds) snprintf(r->sub, sizeof r->sub, "%s", pd_tr("The game's own"));
    r->action = OPT_ODDS;
    r = add(ROW_ITEM, pd_tr("COUNT"));
    grouped(r->value, sizeof r->value, h->count);
    snprintf(r->sub, sizeof r->sub, "%s", pd_tr("Add or take away many at once"));
    r->action = OPT_COUNT;
    r = add(ROW_ITEM, pd_tr("STEP"));
    snprintf(r->value, sizeof r->value, "+%d", h->step);
    snprintf(r->sub, sizeof r->sub, "%s", pd_tr("What + and - count, for hordes or several at a time"));
    r->action = OPT_STEP;
    if (h->phaseCount) {
        snprintf(buf, sizeof buf, pd_tr("PHASES (%d)"), h->phaseCount);
        add(ROW_GROUP, buf);
        for (int i = h->phaseCount - 1; i >= 0; i--) {
            r = add(ROW_NOTE, h->phases[i].name);
            if (!r) break;
            grouped(r->value, sizeof r->value, h->phases[i].count);
            r->species = h->phases[i].species;
        }
    }
    add(ROW_GROUP, pd_tr("DONE?"));
    r = add(ROW_ITEM, pd_tr("PUT ON HOLD"));
    snprintf(r->sub, sizeof r->sub, "%s", pd_tr("Keeps its count for later"));
    r->action = OPT_HOLD;
    r = add(ROW_ITEM, pd_tr("NEW HUNT"));
    r->action = OPT_NEW;
    earlier_rows(g);
}

// The TARGET pick's choices: ANY SHINY, this battle's wild foes, the party, the wild POKéMON of this place.
static void target_rows(const struct pd_game* g, const struct pd_snapshot* s, const struct pd_hunt* h) {
    int seen[64], n = 0;
    struct row* r = add(ROW_ITEM, pd_tr("ANY SHINY"));
    r->value2 = 0;
    r->marked = !h->target;
    char name[48];
#define CHOICE(sp)                                                               \
    do {                                                                         \
        const int species_ = (sp);                                               \
        bool dup_ = species_ <= 0 || species_ == PD_SPECIES_EGG;                 \
        for (int k = 0; k < n && !dup_; k++) dup_ = seen[k] == species_;          \
        if (!dup_ && n < 64 && rowCount < ROWS) {                                \
            seen[n++] = species_;                                                \
            struct row* c_ = add(ROW_ITEM, pd_species_name(g, species_, name, sizeof name)); \
            c_->value2 = c_->species = species_;                                 \
            c_->marked = h->target == species_;                                  \
        }                                                                        \
    } while (0)
    struct pd_hunt_mon foes[2];
    const int nf = pd_hunt_foes(s, foes);
    for (int i = 0; i < nf; i++) CHOICE(foes[i].species);
    for (int i = 0; i < s->partyCount; i++)
        if (!s->party[i].egg) CHOICE(s->party[i].species);
    static struct pd_wild_set wild;
    if (pd_wild_here(g, s, &wild))
        for (int m = 0; m < PD_WILD_METHODS; m++)
            for (int i = 0; i < wild.count[m]; i++) CHOICE(wild.mons[m][i].species);
    if (h->target) CHOICE(h->target);
#undef CHOICE
}

static const char* pick_title(int pick) {
    static const char* const T[] = { "HOW ARE YOU HUNTING?", "METHOD", "TARGET", "ODDS", "STEP", "COUNT", "" };
    return pd_tr(T[pick]);
}

static void pick_rows(struct pd_ui* ui, const struct pd_game* g, const struct pd_snapshot* s, const struct pd_hunt* h) {
    char buf[48];
    switch (ui->huntPick) {
    case PICK_START:
    case PICK_METHOD:
        for (int m = 0; m < PD_HUNT_METHODS; m++) {
            struct row* r = add(ROW_ITEM, pd_tr(METHODS[m]));
            snprintf(r->sub, sizeof r->sub, "%s", pd_tr(METHOD_LINES[m]));
            r->value2 = m;
            r->marked = ui->huntPick == PICK_METHOD && h && h->method == m;
        }
        break;
    case PICK_TARGET:
        if (h) target_rows(g, s, h);
        break;
    case PICK_ODDS:
        for (int i = 0; i < PD_HUNT_ODDS_CHOICES; i++) {
            char odds[32];
            odds_label(odds, sizeof odds, PD_HUNT_ODDS[i] ? PD_HUNT_ODDS[i] : pd_hunts.gameOdds);
            if (!PD_HUNT_ODDS[i]) snprintf(buf, sizeof buf, pd_tr("GAME'S (%s)"), odds);
            struct row* r = add(ROW_ITEM, PD_HUNT_ODDS[i] ? odds : buf);
            if (!i) snprintf(r->sub, sizeof r->sub, "%s", pd_tr("A Shiny Charm, the Masuda method or a hack's own odds"));
            r->value2 = PD_HUNT_ODDS[i];
            r->marked = h && h->odds == PD_HUNT_ODDS[i];
        }
        break;
    case PICK_STEP:
        for (int i = 1; i <= 6; i++) {
            snprintf(buf, sizeof buf, "+%d", i);
            struct row* r = add(ROW_ITEM, buf);
            r->value2 = i;
            r->marked = h && h->step == i;
        }
        break;
    case PICK_COUNT:
        for (int i = 0; i < 6; i++) {
            char num[24];
            grouped(num, sizeof num, COUNT_STEPS[i] < 0 ? -COUNT_STEPS[i] : COUNT_STEPS[i]);
            snprintf(buf, sizeof buf, "%s%s", COUNT_STEPS[i] < 0 ? "-" : "+", num);
            add(ROW_ITEM, buf)->value2 = COUNT_STEPS[i];
        }
        break;
    case PICK_EARLIER:
        add(ROW_ITEM, pd_tr("CONTINUE THIS HUNT"))->value2 = 0;
        add(ROW_ITEM, pd_tr("DELETE"))->value2 = 1;
        break;
    }
}

// The rows, scrolled in the list window from [y] down.
static void draw_rows(struct pd_ui* ui, struct pd_canvas* c, const struct pd_game* g, int x, int y, int w, int h) {
    const int lf = pd_list_box(c, x, y, w, h);
    const int ix = x + lf, iy = y + lf + 1, iw = w - 2 * lf, ih = h - 2 * lf - 2;
    ui_add_scroll_hit(ui, ix, iy, iw, ih, HIT_HUNT_LIST);
    const int line = pd_list_row(18), subH = pd_font_text_small() ? pd_lh(9) + 1 : pd_lh(16) - 2;
    int total = 0;
    for (int i = 0; i < rowCount; i++) total += line + (rows[i].sub[0] ? subH : 0);
    static int seenFocus = -1;
    if (seenFocus >= 0 && ui->focusId != seenFocus && ui->focusId >= HIT_HUNT_ROW && ui->focusId < HIT_HUNT_ROW + rowCount) {
        int at = 0, k = ui->focusId - HIT_HUNT_ROW;
        for (int i = 0; i < k; i++) at += line + (rows[i].sub[0] ? subH : 0);
        ui->huntScroll = ui_scroll_to(ui->huntScroll, at, line + (rows[k].sub[0] ? subH : 0), ih);
    }
    seenFocus = ui->focusId;
    ui->huntScroll = ui_clamp_scroll(ui->huntScroll, total, ih);
    pd_clip(c, ix, iy, iw, ih);
    int ry = iy - ui->huntScroll, first = -1, marked = -1;
    for (int i = 0; i < rowCount; i++) {
        const struct row* r = &rows[i];
        const int rh = line + (r->sub[0] ? subH : 0);
        if (ry + rh > iy && ry < iy + ih) {
            if (r->kind == ROW_GROUP) {
                pd_text(c, ix + 6, pd_text_y(ry, line), r->label, PD_VALUE, PD_VALUE_SHADOW);
            } else {
                if (ui->pressedId == HIT_HUNT_ROW + i) pd_fill(c, ix, ry, iw, rh, PD_ROW_SELECTED);
                int tx = ix + 6;
                if (r->marked) pd_cursor(c, tx, ry, line, PD_LABEL, PD_LABEL_SHADOW);
                if (ui->huntView == VIEW_PICK) tx += 10;
                if (r->species) {
                    icon(c, g, r->species, true, tx - 4, ry + (line - 16) / 2 - 8, 1);
                    tx += 26;
                }
                const int vw = r->value[0] ? pd_text_width(r->value) : 0;
                const uint32_t ink = r->kind == ROW_NOTE ? PD_MUTED : PD_LABEL, shade = r->kind == ROW_NOTE ? PD_MUTED_SHADOW : PD_LABEL_SHADOW;
                pd_text_fit(c, tx, pd_text_y(ry, line), ix + iw - 10 - vw - 6 - tx, r->label, ink, shade);
                if (r->value[0]) pd_text_right(c, ix + iw - 10, pd_text_y(ry, line), r->value, PD_VALUE, PD_VALUE_SHADOW);
                if (r->sub[0]) {
                    const int oldFont = pd_font_size_small();
                    pd_font_size_set(1);
                    if (pd_font_text_small()) pd_text_fit(c, tx, ry + line - 2, ix + iw - 10 - tx, r->sub, PD_MUTED, PD_MUTED_SHADOW);
                    else pd_text_mini(c, tx, ry + line - 3, r->sub, PD_MUTED, PD_MUTED_SHADOW, 3, 4);
                    pd_font_size_set(oldFont);
                }
                if (r->kind == ROW_ITEM) {
                    const int top = ry < iy ? iy : ry, bottom = ry + rh > iy + ih ? iy + ih : ry + rh;
                    ui_add_scroll_hit(ui, ix, top, iw, bottom - top, HIT_HUNT_ROW + i);
                }
                if (i + 1 < rowCount && rows[i + 1].kind != ROW_GROUP) ui_row_divider(c, ix + 2, ry + rh - 1, iw - 4);
            }
        }
        if (r->kind == ROW_ITEM && first < 0) first = i;
        if (r->marked && marked < 0) marked = i;
        ry += rh;
    }
    pd_unclip(c);
    ui_list_rail(ui, c, ix + iw, iy, ih, ui->huntScroll, total);
    if (ui->startId < 0 && (marked >= 0 || first >= 0)) ui->startId = HIT_HUNT_ROW + (marked >= 0 ? marked : first);
}

static void title(struct pd_canvas* c, const char* left, const char* right) {
    const int x = MARGIN, w = c->w - 2 * MARGIN, y = CONTENT_Y;
    const int f = pd_header_box(c, x, y, w, TITLE_H);
    const int rw = right ? pd_text_width(right) : 0;
    pd_text_fit(c, x + f + 6, pd_text_y(y, TITLE_H), w - 2 * f - 18 - rw, left, PD_HEADER_TEXT, PD_HEADER_SHADOW);
    if (right) pd_text_right(c, x + w - f - 6, pd_text_y(y, TITLE_H), right, PD_VALUE, PD_VALUE_SHADOW);
}

// --- the pages ---

// No hunt going: what it does, START A HUNT, and this game's earlier hunts.
static void start_page(struct pd_ui* ui, struct pd_canvas* c, const struct pd_game* g) {
    title(c, pd_tr("SHINY HUNT"), pd_tr("NO HUNT"));
    const int x = MARGIN, w = c->w - 2 * MARGIN;
    int y = CONTENT_Y + TITLE_H + 4;
    const char* text = pd_tr("Start a hunt and the companion counts it for you: wild encounters, resets or hatched eggs. It keeps "
                             "your odds and time, stops fast forward when a shiny shows up, and holds LOAD STATE for a moment so "
                             "a slip can't lose it.");
    const int tw = w - 2 * (3 + 8), lines = pd_text_wrap(NULL, 0, 0, tw, pd_lh(16), 8, text, 0, 0);
    const int h = lines * pd_lh(16) + 44, lf = pd_list_box(c, x, y, w, h);
    pd_text_wrap(c, x + lf + 8, y + lf + 4, w - 2 * (lf + 8), pd_lh(16), 8, text, PD_LABEL, PD_LABEL_SHADOW);
    ui_button(ui, c, x + lf + 8, y + h - lf - 30, w - 2 * (lf + 8), 24, "START A HUNT", HIT_HUNT_START);
    if (ui->startId < 0) ui->startId = HIT_HUNT_START;
    y += h + 4;
    rowCount = 0;
    earlier_rows(g);
    if (rowCount && c->h - MARGIN - y > 40) draw_rows(ui, c, g, x, y, w, c->h - MARGIN - y);
}

// The counter: the target on the left, the count and its buttons on the right, the numbers under, the buttons last.
static void counter_page(struct pd_ui* ui, struct pd_canvas* c, const struct pd_game* g, const struct pd_hunt* h,
                         const struct pd_host_info* host) {
    title(c, pd_tr("SHINY HUNT"), pd_tr(METHODS[h->method]));
    const int x = MARGIN, w = c->w - 2 * MARGIN, top = CONTENT_Y + TITLE_H + 4, bottom = c->h - MARGIN;
    const int buttonH = 24, gap = 4;
    const bool resets = h->method == PD_HUNT_RESETS;
    const bool loadSlot = resets && host && host->hasStates, restart = resets && host && host->huntCanRestart;
    const int buttonRows = (loadSlot || restart) ? 2 : 1;
    const int boxH = bottom - top - buttonRows * (buttonH + gap);
    const int lf = pd_list_box(c, x, top, w, boxH);
    const int ix = x + lf + 6, iw = w - 2 * (lf + 6), iy = top + lf + 4;
    // The target: its party icon at twice its size, shiny; a tap picks another.
    const int leftW = iw * 2 / 5;
    int scale = leftW / 40 < (boxH / 3) / 32 ? leftW / 40 : (boxH / 3) / 32;
    if (scale < 1) scale = 1;
    const int side = 32 * scale;
    char name[48];
    if (h->target) icon(c, g, h->target, true, ix + (leftW - side) / 2, iy + 2, scale);
    else if (ui_tab_art(PD_TAB_HUNT)) {
        // ANY SHINY: the tab's sparkles, as big as an icon.
        const struct pd_art* art = ui_tab_art(PD_TAB_HUNT);
        const int s2 = side / art->w > 0 ? side / art->w : 1;
        ui_art(c, art, ix + (leftW - art->w * s2) / 2, iy + 2 + (side - art->h * s2) / 2, s2);
    }
    const char* tl = target_label(g, h, name, sizeof name);
    pd_text_fit(c, ix + (leftW - pd_text_width(tl) > 0 ? (leftW - pd_text_width(tl)) / 2 : 0), iy + side + 6, leftW, tl, PD_LABEL, PD_LABEL_SHADOW);
    ui_add_hit(ui, ix, iy, leftW, side + 6 + pd_lh(16), HIT_HUNT_TARGET);
    // The count, big, with its odds; + and - beside it.
    const int rx = ix + leftW + 8, rw = ix + iw - rx;
    char num[24], buf[48];
    grouped(num, sizeof num, h->count);
    const int odds = pd_hunt_odds_of(h);
    // The count at a whole scale of the pixel font (its digits end 13 rows down), as wide as fits beside + / -.
    const int bw = 44;
    int big = c->h >= 360 ? 5 : 3;
    while (big > 1 && pd_text_width_scaled(num, big) > rw - bw - 6) big--;
    pd_text_scaled(c, rx, iy - 2 * big, num, PD_VALUE, PD_VALUE_SHADOW, big);
    odds_label(buf, sizeof buf, odds);
    const int countH = 11 * big + 4;
    pd_text_fit(c, rx, iy + countH, rw - bw - 6, buf, PD_MUTED, PD_MUTED_SHADOW);
    char plus[8], minus[8];
    snprintf(plus, sizeof plus, "+%d", h->step);
    snprintf(minus, sizeof minus, "-%d", h->step);
    ui_button(ui, c, ix + iw - bw, iy, bw, 22, plus, HIT_HUNT_PLUS);
    ui_button(ui, c, ix + iw - bw, iy + 26, bw, 22, minus, HIT_HUNT_MINUS);
    // The numbers, two to a row.
    int ny = iy + (side + 6 + pd_lh(16) > countH + pd_lh(16) ? side + 6 + pd_lh(16) : countH + pd_lh(16)) + 6;
    pd_fill(c, ix, ny - 3, iw, 1, PD_DIVIDER);
    const double chance = pd_hunt_chance_by(h->count, odds);
    static const double MILESTONES[4] = { 0.5, 0.75, 0.9, 0.99 };
    int nextCount = -1;
    double nextChance = 0;
    for (int i = 0; i < 4 && nextCount < 0; i++) {
        const int at = pd_hunt_count_for(MILESTONES[i], odds);
        if (at > h->count) nextCount = at, nextChance = MILESTONES[i];
    }
    char labels[5][32], values[5][32];
    int cells = 0;
    snprintf(labels[cells], 32, "%s", pd_tr("BY NOW"));
    percent(values[cells++], 32, chance);
    if (nextCount >= 0) {
        char pc[12];
        percent(pc, sizeof pc, nextChance);
        snprintf(labels[cells], 32, pd_tr("%s AT"), pc);
        grouped(values[cells++], 32, nextCount);
    }
    snprintf(labels[cells], 32, "%s", pd_tr("TIME"));
    duration(values[cells++], 32, h->playMs);
    snprintf(labels[cells], 32, "%s", pd_tr("PER HOUR"));
    if (h->playMs < 60000) snprintf(values[cells++], 32, "-");
    else grouped(values[cells++], 32, (long) (h->count * 3600000.0 / (double) h->playMs));
    if (h->phaseCount) {
        snprintf(labels[cells], 32, "%s", pd_tr("PHASES"));
        snprintf(values[cells++], 32, "%d", h->phaseCount);
    }
    const int colW = (iw - 10) / 2, cellH = pd_list_row(18);
    for (int i = 0; i < cells; i++) {
        const int cx = ix + (i % 2) * (colW + 10), cy = ny + (i / 2) * cellH;
        if (cy + cellH > top + boxH - lf) break;
        ui_row(c, cx, cy, colW, labels[i], values[i], false);
    }
    // The buttons: a RESETS hunt's reset from here, then FOUND IT and OPTIONS.
    int by = top + boxH + gap;
    const int half = (w - gap) / 2;
    if (buttonRows == 2) {
        if (loadSlot) {
            snprintf(buf, sizeof buf, pd_tr("LOAD SLOT %d"), host->slotSelected);
            ui_button(ui, c, x, by, restart ? half : w, buttonH, buf, HIT_HUNT_LOAD);
        }
        if (restart) ui_button(ui, c, loadSlot ? x + half + gap : x, by, loadSlot ? half : w, buttonH, "RESTART GAME", HIT_HUNT_RESTART);
        by += buttonH + gap;
    }
    ui_button(ui, c, x, by, half, buttonH, "FOUND IT", HIT_HUNT_FOUND);
    ui_button(ui, c, x + half + gap, by, half, buttonH, "OPTIONS", HIT_HUNT_OPTIONS);
    if (ui->startId < 0) ui->startId = HIT_HUNT_PLUS;
}

static void confirm_page(struct pd_ui* ui, struct pd_canvas* c, const struct pd_hunt* h) {
    char text[160], num[24];
    const bool found = ui->huntPick == CONFIRM_FOUND;
    if (found) {
        grouped(num, sizeof num, h ? h->count : 0);
        snprintf(text, sizeof text, pd_tr("Ends this hunt at %s, its shiny found."), num);
    } else snprintf(text, sizeof text, "%s", pd_tr("Forgets this hunt and its count for good."));
    title(c, pd_tr(found ? "FOUND IT?" : "DELETE THIS HUNT?"), NULL);
    const int x = MARGIN, w = c->w - 2 * MARGIN, y = CONTENT_Y + TITLE_H + 4;
    const int lf = pd_list_box(c, x, y, w, 96), ix = x + lf + 6, iw = w - 2 * (lf + 6);
    pd_text_wrap(c, ix, y + lf + 4, iw, pd_lh(16), 3, text, PD_LABEL, PD_LABEL_SHADOW);
    const int by = y + 96 - lf - 26, bw = (iw - 8) / 2;
    ui_button(ui, c, ix, by, bw, 22, "YES", HIT_HUNT_YES);
    ui_button(ui, c, ix + bw + 8, by, bw, 22, "NO", HIT_HUNT_NO);
    if (ui->startId < 0) ui->startId = HIT_HUNT_NO;
}

void ui_hunt_tab(struct pd_ui* ui, struct pd_canvas* c, const struct pd_game* g, const struct pd_snapshot* s,
                 const struct pd_host_info* host) {
    struct pd_hunt* h = pd_hunt_active();
    // A page about a hunt that's gone (found by the counter, deleted) goes back.
    if (!h && (ui->huntView == VIEW_OPTIONS || (ui->huntView == VIEW_PICK && ui->huntPick != PICK_START &&
                                                 ui->huntPick != PICK_EARLIER) ||
               (ui->huntView == VIEW_CONFIRM && ui->huntPick == CONFIRM_FOUND)))
        ui->huntView = VIEW_MAIN;
    rowCount = 0;
    if (ui->huntView == VIEW_CONFIRM) {
        confirm_page(ui, c, h);
    } else if (ui->huntView == VIEW_PICK) {
        char sp[48];
        const struct pd_hunt* about = ui->huntPick == PICK_EARLIER ? pd_hunt_find(ui->huntPicked) : h;
        title(c, ui->huntPick == PICK_EARLIER && about ? target_label(g, about, sp, sizeof sp) : pick_title(ui->huntPick), NULL);
        pick_rows(ui, g, s, h);
        draw_rows(ui, c, g, MARGIN, CONTENT_Y + TITLE_H + 4, c->w - 2 * MARGIN, c->h - CONTENT_Y - TITLE_H - 4 - MARGIN);
    } else if (ui->huntView == VIEW_OPTIONS && h) {
        title(c, pd_tr("HUNT OPTIONS"), NULL);
        options_rows(g, h);
        draw_rows(ui, c, g, MARGIN, CONTENT_Y + TITLE_H + 4, c->w - 2 * MARGIN, c->h - CONTENT_Y - TITLE_H - 4 - MARGIN);
    } else if (h) {
        counter_page(ui, c, g, h, host);
    } else {
        start_page(ui, c, g);
    }
}

static void hunt_open(struct pd_ui* ui, int view, int pick) {
    ui->huntView = view;
    ui->huntPick = pick;
    ui->huntScroll = 0;
    ui->focusId = -1;
}

bool ui_hunt_back(struct pd_ui* ui) {
    if (ui->huntView == VIEW_MAIN) return false;
    // A pick opened from OPTIONS goes back there; the rest to the counter.
    const bool fromOptions = ui->huntView == VIEW_PICK && ui->huntPick != PICK_START && pd_hunt_active();
    hunt_open(ui, fromOptions ? VIEW_OPTIONS : VIEW_MAIN, 0);
    return true;
}

bool ui_hunt_act(struct pd_ui* ui, int id) {
    if (ui->tab != PD_TAB_HUNT || ui->overlay != PD_OVERLAY_NONE) return false;
    struct pd_hunt* h = pd_hunt_active();
    const struct pd_game* g = ui->drawnGame;
    const struct pd_snapshot* s = ui->drawn;
    switch (id) {
    case HIT_HUNT_START: hunt_open(ui, VIEW_PICK, PICK_START); return true;
    case HIT_HUNT_PLUS: pd_hunt_add(h ? h->step : 1); return true;
    case HIT_HUNT_MINUS: pd_hunt_add(-(h ? h->step : 1)); return true;
    case HIT_HUNT_FOUND: hunt_open(ui, VIEW_CONFIRM, CONFIRM_FOUND); return true;
    case HIT_HUNT_OPTIONS: hunt_open(ui, VIEW_OPTIONS, 0); return true;
    case HIT_HUNT_TARGET: if (h) hunt_open(ui, VIEW_PICK, PICK_TARGET); return true;
    case HIT_HUNT_LOAD: ui->action = PD_ACTION_LOAD_STATE; return true;
    case HIT_HUNT_RESTART: ui->overlay = PD_OVERLAY_CONFIRM_RESTART; return true;
    case HIT_HUNT_NO: hunt_open(ui, VIEW_MAIN, 0); return true;
    case HIT_HUNT_YES:
        if (ui->huntPick == CONFIRM_FOUND && h) {
            char name[48];
            pd_hunt_mark_found(h, h->target, h->target ? target_label(g, h, name, sizeof name) : "", now_ms());
        } else if (ui->huntPick == CONFIRM_DELETE) {
            pd_hunt_delete(ui->huntPicked);
        }
        hunt_open(ui, VIEW_MAIN, 0);
        return true;
    }
    if (id < HIT_HUNT_ROW || id >= HIT_HUNT_ROW + rowCount) return id == HIT_HUNT_LIST;
    const struct row* r = &rows[id - HIT_HUNT_ROW];
    if (r->kind != ROW_ITEM) return true;
    if (ui->huntView == VIEW_PICK) {
        switch (ui->huntPick) {
        case PICK_START: {
            // A hunt started in a battle hunts its wild foe.
            struct pd_hunt_mon foes[2];
            const int nf = s ? pd_hunt_foes(s, foes) : 0;
            char name[48];
            const int target = nf ? foes[0].species : 0;
            pd_hunt_new(r->value2, target, target && g ? pd_species_name(g, target, name, sizeof name) : "", 0, now_ms());
            hunt_open(ui, VIEW_MAIN, 0);
            return true;
        }
        case PICK_METHOD:
            if (h) h->method = r->value2, pd_hunt_changed(), pd_hunt_counter_restart(&pd_hunts.counter);
            break;
        case PICK_TARGET:
            if (h) {
                h->target = r->value2;
                snprintf(h->targetName, sizeof h->targetName, "%s", r->value2 ? r->label : "");
                pd_hunt_changed();
            }
            break;
        case PICK_ODDS:
            if (h) h->odds = r->value2, pd_hunt_changed();
            break;
        case PICK_STEP:
            if (h) h->step = r->value2, pd_hunt_changed();
            break;
        case PICK_COUNT:
            pd_hunt_add(r->value2);
            break;
        case PICK_EARLIER:
            if (r->value2 == 0) {
                pd_hunt_resume(pd_hunt_find(ui->huntPicked));
                hunt_open(ui, VIEW_MAIN, 0);
            } else hunt_open(ui, VIEW_CONFIRM, CONFIRM_DELETE);
            return true;
        }
        hunt_open(ui, VIEW_OPTIONS, 0);
        return true;
    }
    switch (r->action) {
    case OPT_TARGET: hunt_open(ui, VIEW_PICK, PICK_TARGET); break;
    case OPT_METHOD: hunt_open(ui, VIEW_PICK, PICK_METHOD); break;
    case OPT_ODDS: hunt_open(ui, VIEW_PICK, PICK_ODDS); break;
    case OPT_COUNT: hunt_open(ui, VIEW_PICK, PICK_COUNT); break;
    case OPT_STEP: hunt_open(ui, VIEW_PICK, PICK_STEP); break;
    case OPT_HOLD: pd_hunt_hold(h); hunt_open(ui, VIEW_MAIN, 0); break;
    case OPT_NEW: hunt_open(ui, VIEW_PICK, PICK_START); break;
    case OPT_EARLIER:
        ui->huntPicked = r->hunt;
        hunt_open(ui, VIEW_PICK, PICK_EARLIER);
        break;
    }
    return true;
}
