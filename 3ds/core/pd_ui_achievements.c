// ACHIEVEMENTS: the app's AchievementsScreen over the host's RetroAchievements client. The host fills a
// pd_achievements each time the set changes (linux/ra.c); this tab keeps only its filter, scroll and open entry, so the
// Game Boy, GBA and DS companions all show the same page. GROUP headers are the client's own buckets.
#include <stdio.h>
#include <string.h>

#include "pd_icon.h"
#include "pd_tr.h"
#include "pd_ui_internal.h"

#define TITLE_H 24
#define ACH_LINE pd_list_row(18)
#define ACH_SUB 9

static int shown[PD_ACHIEVEMENT_MAX]; // the filtered rows' achievement indices, in draw order
static int shownCount;

static const char* filter_name(int filter) {
    return filter == 1 ? pd_tr("LOCKED") : filter == 2 ? pd_tr("UNLOCKED") : pd_tr("ALL");
}

static bool row_wanted(const struct pd_achievement* a, int filter) {
    return filter == 0 || (filter == 1 ? !a->unlocked : a->unlocked);
}

static int achievement_count(const struct pd_achievements* ach, int filter) {
    int n = 0;
    for (int i = 0; i < ach->count; i++)
        n += row_wanted(&ach->rows[i], filter);
    return n;
}

// The filter button: a tap cycles ALL -> LOCKED -> UNLOCKED.
static void filter_button(struct pd_ui* ui, struct pd_canvas* c, const struct pd_achievements* ach, int x, int y) {
    char label[32];
    snprintf(label, sizeof label, "%s  %d", filter_name(ui->achFilter), achievement_count(ach, ui->achFilter));
    const int w = 72, h = 16;
    ui_button(ui, c, x - w, y, w, h, label, HIT_ACH_FILTER);
    ui->startId = HIT_ACH_FILTER;
}

void ui_achievements_tab(struct pd_ui* ui, struct pd_canvas* c, const struct pd_host_info* host) {
    const struct pd_achievements* ach = host ? host->achievements : NULL;
    if (!ach || !ach->available) {
        ui_notice(c, "ACHIEVEMENTS", "RetroAchievements isn't built into this host.", "");
        return;
    }
    if (!ach->signed_in) {
        ui_notice(c, "ACHIEVEMENTS", "Sign in to RetroAchievements in SETTINGS.", "The game's cheevos show here once it is connected.");
        return;
    }
    if (ui->achOpen >= 0 && ui->achOpen < ach->count) {
        const struct pd_achievement* a = &ach->rows[ui->achOpen];
        int x = MARGIN, w = c->w - 2 * MARGIN, y = CONTENT_Y;
        int f = pd_title_box(c, x, y, w, TITLE_H, PD_TITLE_FILL);
        pd_text(c, x + f + 6, pd_text_y(y, TITLE_H), pd_tr("ACHIEVEMENT"), PD_TITLE_TEXT, PD_TITLE_SHADOW);
        ui_button(ui, c, x + w - 66, y + 4, 56, 16, pd_tr("BACK"), HIT_BACK);
        y += TITLE_H + 6;
        ui_icon_smooth(c, NULL, a->unlocked ? &PD_ICON_TROPHY : &PD_ICON_LOCK_CLOSED,
                       a->unlocked ? 0xffd75e : PD_MUTED, x + 8, y, 24);
        int tx = x + 42, tw = w - 52;
        char buf[40];
        pd_text_fit(c, tx, y, tw, a->title, PD_LABEL, PD_LABEL_SHADOW);
        snprintf(buf, sizeof buf, "%u PTS", (unsigned)a->points);
        pd_text_right(c, x + w - 8, y, buf, PD_VALUE, PD_VALUE_SHADOW);
        pd_text(c, tx, y + 14, a->unlocked ? pd_tr("UNLOCKED") : pd_tr("LOCKED"),
                a->unlocked ? 0xffd75e : PD_MUTED, a->unlocked ? 0x705000 : PD_MUTED_SHADOW);
        if (a->progress[0]) {
            snprintf(buf, sizeof buf, "%s", a->progress);
            pd_text_right(c, x + w - 8, y + 14, buf, PD_VALUE, PD_VALUE_SHADOW);
        } else if (!a->unlocked && a->percent > 0.0f) {
            snprintf(buf, sizeof buf, "%.0f%%", a->percent);
            pd_text_right(c, x + w - 8, y + 14, buf, PD_VALUE, PD_VALUE_SHADOW);
        }
        y += 30;
        if (a->section[0]) {
            pd_text(c, x + 4, y, a->section, PD_VALUE, PD_VALUE_SHADOW);
            y += 14;
        }
        int lf = pd_list_box(c, x, y, w, c->h - y - MARGIN);
        pd_text_wrap(c, x + lf + 6, y + lf + 4, w - 2 * (lf + 6), pd_lh(16), 12,
                     a->description[0] ? a->description : pd_tr("No description."), PD_LABEL, PD_LABEL_SHADOW);
        return;
    }

    int x = MARGIN, w = c->w - 2 * MARGIN, y = CONTENT_Y;
    int f = pd_title_box(c, x, y, w, TITLE_H, PD_TITLE_FILL);
    pd_text(c, x + f + 6, pd_text_y(y, TITLE_H), pd_tr("ACHIEVEMENTS"), PD_TITLE_TEXT, PD_TITLE_SHADOW);
    char counts[48];
    if (ach->total)
        snprintf(counts, sizeof counts, "%d/%d  %dP", ach->unlocked, ach->total, ach->points_unlocked);
    else
        snprintf(counts, sizeof counts, "%s", pd_tr("0/0"));
    pd_text_right(c, x + w - f - 84, pd_text_y(y, TITLE_H), counts, PD_VALUE, PD_VALUE_SHADOW);
    filter_button(ui, c, ach, x + w - f - 4, y + 4);
    y += TITLE_H + 4;

    // A short status line keeps a slow fetch, an offline cache and a game with no set honest.
    int lf = pd_list_box(c, x, y, w, c->h - y - MARGIN);
    int ix = x + lf, iy = y + lf + 1, iw = w - 2 * lf, ih = c->h - y - MARGIN - 2 * lf - 2;
    const char* status = NULL;
    if (ach->loading) status = pd_tr("Fetching this game's achievements...");
    else if (ach->offline && ach->error[0]) status = ach->error;
    else if (!ach->game_loaded) status = pd_tr("Play a game with RetroAchievements to see its set.");
    else if (!ach->has_set) status = pd_tr("This game has no achievements.");
    int statusH = 0;
    if (status) {
        pd_text_wrap(c, ix + 6, iy + 4, iw - 12, pd_lh(14), 2, status, PD_MUTED, PD_MUTED_SHADOW);
        statusH = pd_lh(14) * 2 + 2;
    } else if (ach->offline) {
        pd_text(c, ix + 6, iy + 4, pd_tr("OFFLINE: showing the last set saved."), PD_MUTED, PD_MUTED_SHADOW);
        statusH = pd_lh(14) + 2;
    }
    if (statusH) {
        iy += statusH;
        ih -= statusH;
    }

    shownCount = 0;
    for (int i = 0; i < ach->count; i++)
        if (row_wanted(&ach->rows[i], ui->achFilter) && shownCount < PD_ACHIEVEMENT_MAX)
            shown[shownCount++] = i;
    int total = 0;
    const char* lastSection = NULL;
    for (int i = 0; i < shownCount; i++) {
        const struct pd_achievement* a = &ach->rows[shown[i]];
        if (a->section[0] && (!lastSection || strcmp(lastSection, a->section))) total += ACH_LINE;
        lastSection = a->section;
        total += ACH_LINE + (a->description[0] ? ACH_SUB : 0);
    }
    // The D-pad cursor's row comes wholly into view.
    if (ui->focusId >= HIT_ACH_ROW && ui->focusId < HIT_ACH_ROW + shownCount) {
        int at = 0;
        const char* sec = NULL;
        for (int i = 0; i < ui->focusId - HIT_ACH_ROW; i++) {
            const struct pd_achievement* a = &ach->rows[shown[i]];
            if (a->section[0] && (!sec || strcmp(sec, a->section))) at += ACH_LINE;
            sec = a->section;
            at += ACH_LINE + (a->description[0] ? ACH_SUB : 0);
        }
        const struct pd_achievement* a = &ach->rows[shown[ui->focusId - HIT_ACH_ROW]];
        ui->achScroll = ui_scroll_to(ui->achScroll, at, ACH_LINE + (a->description[0] ? ACH_SUB : 0), ih);
    }
    ui->achScroll = ui_clamp_scroll(ui->achScroll, total, ih);
    ui_add_scroll_hit(ui, ix, iy, iw, ih, HIT_ACH_LIST);
    pd_clip(c, ix, iy, iw, ih);
    int ry = iy - ui->achScroll;
    lastSection = NULL;
    for (int i = 0; i < shownCount; i++) {
        const struct pd_achievement* a = &ach->rows[shown[i]];
        if (a->section[0] && (!lastSection || strcmp(lastSection, a->section))) {
            if (ry + ACH_LINE > iy && ry < iy + ih)
                pd_text_fit(c, ix + 6, pd_text_y(ry, ACH_LINE), iw - 12, a->section, PD_VALUE, PD_VALUE_SHADOW);
            ry += ACH_LINE;
            lastSection = a->section;
        }
        const int h = ACH_LINE + (a->description[0] ? ACH_SUB : 0);
        if (ry + h > iy && ry < iy + ih) {
            const bool sel = ui->pressedId == HIT_ACH_ROW + i || ui->focusId == HIT_ACH_ROW + i;
            if (sel) pd_fill(c, ix, ry, iw, h, PD_ROW_SELECTED);
            ui_icon_smooth(c, NULL, a->unlocked ? &PD_ICON_TROPHY : &PD_ICON_LOCK_CLOSED,
                           a->unlocked ? 0xffd75e : PD_MUTED, ix + 5, ry + 4, 10);
            char points[16];
            snprintf(points, sizeof points, "%u", (unsigned)a->points);
            const int pw = pd_text_width(points);
            pd_text_fit(c, ix + 20, pd_text_y(ry, ACH_LINE), iw - 28 - pw - 8, a->title,
                        a->unlocked ? PD_LABEL : PD_MUTED, a->unlocked ? PD_LABEL_SHADOW : PD_MUTED_SHADOW);
            pd_text_right(c, ix + iw - 10, pd_text_y(ry, ACH_LINE), points, PD_VALUE, PD_VALUE_SHADOW);
            // The description at the font's own size, cut with "..." rather than drawn as smoothed 3/4 text: on the
            // companion's pixel font that read as blur, and the list already opens the full words on a tap.
            if (a->description[0])
                pd_text_fit(c, ix + 20, ry + ACH_LINE - 3, iw - 30, a->description, PD_MUTED, PD_MUTED_SHADOW);
            int top = ry < iy ? iy : ry, bottom = ry + h > iy + ih ? iy + ih : ry + h;
            ui_add_scroll_hit(ui, ix, top, iw, bottom - top, HIT_ACH_ROW + i);
            if (i + 1 < shownCount) ui_row_divider(c, ix + 2, ry + h - 1, iw - 4);
        }
        ry += h;
    }
    pd_unclip(c);
    ui_list_rail(ui, c, ix + iw, iy, ih, ui->achScroll, total);
    if (ui->startId < 0 && shownCount) ui->startId = HIT_ACH_ROW;
}

bool ui_achievements_act(struct pd_ui* ui, int id) {
    if (id == HIT_ACH_FILTER) {
        ui->achFilter = (ui->achFilter + 1) % 3;
        ui->achScroll = 0;
        ui->achOpen = -1;
        return true;
    }
    if (id >= HIT_ACH_ROW && id < HIT_ACH_ROW + PD_ACHIEVEMENT_MAX) {
        const int row = id - HIT_ACH_ROW;
        if (row < shownCount) {
            ui->achOpen = shown[row];
            ui->achScroll = 0;
        }
        return true;
    }
    return false;
}
