// WHICH GAME IS THIS? (the app's GamePickerPage): the games an unknown build of a Gen 3 game can be read as, the
// ones its party reads through tagged LIKELY, the one in use marked; NONE OF THESE under them. In the tab area in
// place of NOT SUPPORTED, and over the companion from SETTINGS > PLAYS AS. WRONG GAME? (the app's BestEffortNotices):
// the player's pick that the party doesn't read as, KEEP or PICK AGAIN.
#include <stdio.h>

#include "pd_tr.h"
#include "pd_ui_internal.h"

#include "pd_blocked.h"

#define PICK_ROW ROW_H

// A game removed at its maker's request (pd_blocked.h), the app's BlockedView: the reason, that the game still plays, and
// the maker's link: a button where the host opens links, else its address.
void ui_blocked(struct pd_ui* ui, struct pd_canvas* c, const struct pd_game* g, const struct pd_host_info* host) {
    const struct pd_blocked_game* b = g->blocked;
    int x = MARGIN, w = c->w - 2 * MARGIN, y = CONTENT_Y;
    int f = pd_header_box(c, x, y, w, 24);
    pd_text(c, x + f + 6, pd_text_y(y, 24), pd_tr("NOT AVAILABLE"), PD_HEADER_TEXT, PD_HEADER_SHADOW);
    y += 28;
    const bool button = b->url && host && host->hasLinks;
    const int bh = 24, bottom = c->h - MARGIN, h = bottom - y - (button ? bh + 4 : 0);
    int lf = pd_list_box(c, x, y, w, h);
    const int ix = x + lf + 6, iw = w - 2 * (lf + 6), top = y + lf + 1, ih = h - 2 * lf - 2, lineH = pd_lh(14);
    const char *reason = pd_tr(b->reason), *plays = pd_tr("The game still plays on its own, without the companion.");
    const char* address = b->url && !button ? b->url : NULL;
    int lines = pd_text_wrap(NULL, ix, 0, iw, lineH, 8, reason, PD_LABEL, PD_LABEL_SHADOW);
    int more = pd_text_wrap(NULL, ix, 0, iw, lineH, 3, plays, PD_LABEL, PD_LABEL_SHADOW);
    const int total = lineH + 4 + lines * lineH + 4 + more * lineH + (address ? 4 + lineH : 0);
    int ty = total < ih ? top + (ih - total) / 2 : top;
    pd_clip(c, x + lf, top, w - 2 * lf, ih);
    pd_text(c, ix + (iw - pd_text_width(b->title)) / 2, ty, b->title, PD_VALUE, PD_VALUE_SHADOW);
    ty += lineH + 4;
    pd_text_wrap_centered(c, ix, ty, iw, lineH, 8, reason, PD_LABEL, PD_LABEL_SHADOW);
    ty += lines * lineH + 4;
    pd_text_wrap_centered(c, ix, ty, iw, lineH, 3, plays, PD_MUTED, PD_MUTED_SHADOW);
    ty += more * lineH + 4;
    if (address) pd_text_wrap_centered(c, ix, ty, iw, lineH, 1, address, PD_VALUE, PD_VALUE_SHADOW);
    pd_unclip(c);
    if (button) {
        ui_button(ui, c, x, bottom - bh, w, bh, b->action, HIT_BLOCKED_LINK);
        if (ui->startId < 0) ui->startId = HIT_BLOCKED_LINK;
    }
}

void ui_game_picker(struct pd_ui* ui, struct pd_canvas* c, const struct pd_host_info* host, bool overlay) {
    int n = host ? host->gameOptionCount : 0;
    if (n > PD_GAME_OPTIONS_MAX) n = PD_GAME_OPTIONS_MAX;
    ui->pickerCount = n;
    if (!overlay) ui->pickerShown = true;
    if (overlay) {
        pd_dim(c, 0xE6);
        ui_add_hit(ui, 0, 0, c->w, c->h, HIT_SCRIM);
    }
    int x = MARGIN, w = c->w - 2 * MARGIN, y = CONTENT_Y;
    int f = pd_header_box(c, x, y, w, 24);
    pd_text(c, x + f + 6, pd_text_y(y, 24), pd_tr("WHICH GAME IS THIS?"), PD_HEADER_TEXT, PD_HEADER_SHADOW);
    y += 28;
    int bh = 24, by = c->h - MARGIN - bh;
    int lf = pd_list_box(c, x, y, w, by - 4 - y);
    int ix = x + lf, iw = w - 2 * lf, iy = y + lf + 1, ih = by - 4 - y - 2 * lf - 2;
    int current = host ? host->gameOptionCurrent : -1;
    char line[256];
    if (current >= 0 && current < n)
        PD_TRF1(line, "Read as {0}. If that's not the game you're playing, pick it below.", host->gameOptions[current]);
    else
        snprintf(line, sizeof line, "%s",
                 pd_tr("PokéDaisy doesn't know this build. Pick the game it's a version of: LIKELY marks the ones your "
                       "party reads as."));
    // The line scrolls with the list: on a short screen the games get the room.
    const int lineH = pd_lh(14), textH = 3 * lineH + 6;
    int total = textH + n * PICK_ROW;
    ui_add_scroll_hit(ui, ix, iy, iw, ih, HIT_GAME_LIST);
    static int seenFocus = -1;
    if (ui->focusId != seenFocus && ui->focusId >= HIT_GAME_OPTION && ui->focusId < HIT_GAME_OPTION + n)
        ui->pickerScroll = ui_scroll_to(ui->pickerScroll, textH + (ui->focusId - HIT_GAME_OPTION) * PICK_ROW, PICK_ROW, ih);
    seenFocus = ui->focusId;
    ui->pickerScroll = ui_clamp_scroll(ui->pickerScroll, total, ih);
    if (ui->startId < 0 || overlay) ui->startId = HIT_GAME_OPTION + (current >= 0 && current < n ? current : 0);
    pd_clip(c, ix, iy, iw, ih);
    pd_text_wrap(c, ix + 6, iy + 3 - ui->pickerScroll, iw - 12, lineH, 3, line, PD_LABEL, PD_LABEL_SHADOW);
    for (int i = 0; i < n; i++) {
        int ry = iy + textH + i * PICK_ROW - ui->pickerScroll;
        if (ry + PICK_ROW <= iy) continue;
        if (ry >= iy + ih) break;
        bool on = i == current;
        if (on || ui->pressedId == HIT_GAME_OPTION + i) pd_fill(c, ix, ry, iw, PICK_ROW, PD_ROW_SELECTED);
        int tagW = host->gameLikely && host->gameLikely[i] ? ui_game_tag(NULL, 0, 0, pd_tr("LIKELY"), 0, 0, 0) + 6 : 0;
        pd_text_fit(c, ix + 14, pd_text_y(ry, PICK_ROW), iw - 24 - tagW, host->gameOptions[i], on ? PD_VALUE : PD_LABEL,
                    on ? PD_VALUE_SHADOW : PD_LABEL_SHADOW);
        if (on) pd_cursor(c, ix + 4, ry, PICK_ROW, PD_LABEL, PD_LABEL_SHADOW);
        if (tagW) ui_game_tag(c, ix + iw - 6 - (tagW - 6), ry + (PICK_ROW - 12) / 2, pd_tr("LIKELY"), 0x38A848, 0xFFFFFF, 0);
        if (i < n - 1) ui_row_divider(c, ix + 2, ry + PICK_ROW - 1, iw - 4);
        int top = ry < iy ? iy : ry, bottom = ry + PICK_ROW > iy + ih ? iy + ih : ry + PICK_ROW;
        ui_add_scroll_hit(ui, ix, top, iw, bottom - top, HIT_GAME_OPTION + i);
    }
    pd_unclip(c);
    ui_list_rail(ui, c, ix + iw, iy, ih, ui->pickerScroll, total);
    ui_button(ui, c, x, by, w, bh, "NONE OF THESE", HIT_GAME_NONE);
}

bool ui_game_picker_act(struct pd_ui* ui, int id, int count) {
    if (id >= HIT_GAME_OPTION && id < HIT_GAME_OPTION + count && id < HIT_GAME_OPTION + PD_GAME_OPTIONS_MAX) {
        ui->gamePick = id - HIT_GAME_OPTION;
    } else if (id == HIT_GAME_NONE) {
        ui->gamePick = -1;
    } else {
        return false;
    }
    ui->overlay = PD_OVERLAY_NONE;
    ui->pickerScroll = 0;
    ui->action = PD_ACTION_GAME_PICK;
    return true;
}

void ui_wrong_game(struct pd_ui* ui, struct pd_canvas* c, const struct pd_host_info* host) {
    pd_dim(c, 0xE6);
    ui_add_hit(ui, 0, 0, c->w, c->h, HIT_SCRIM);
    const int x = MARGIN, w = c->w - 2 * MARGIN;
    int y = CONTENT_Y + 4;
    const int f = pd_header_box(c, x, y, w, 24);
    pd_text_fit(c, x + f + 6, pd_text_y(y, 24), w - 2 * (f + 6), pd_tr("WRONG GAME?"), PD_HEADER_TEXT, PD_HEADER_SHADOW);
    y += 28;
    int current = host ? host->gameOptionCurrent : -1;
    const char* title = host && current >= 0 && current < host->gameOptionCount ? host->gameOptions[current] : "?";
    char text[320];
    if (host && host->gameDoubtSuggest)
        PD_TRF2(text, "Your party doesn't read as {0} - it does as {1}. Pick the game you're playing.", title,
                host->gameDoubtSuggest);
    else
        PD_TRF1(text, "Your party doesn't read as {0}: names and sprites may be wrong. Pick the game you're playing, or keep it.",
                title);
    const int tw = w - 2 * (3 + 6), lines = pd_text_wrap(NULL, 0, 0, tw, pd_lh(16), 6, text, 0, 0);
    const int h = lines * pd_lh(16) + 12, lf = pd_list_box(c, x, y, w, h);
    pd_text_wrap(c, x + lf + 6, y + lf + 2, w - 2 * (lf + 6), pd_lh(16), 6, text, PD_LABEL, PD_LABEL_SHADOW);
    y += h + 4;
    const int bw = (w - 8) / 2;
    ui_button(ui, c, x, y, bw, 24, "KEEP", HIT_GAME_KEEP);
    ui_button(ui, c, x + w - bw, y, bw, 24, "PICK AGAIN", HIT_GAME_AGAIN);
    ui->startId = HIT_GAME_AGAIN;
}

bool ui_wrong_game_act(struct pd_ui* ui, int id) {
    if (ui->overlay != PD_OVERLAY_WRONG_GAME) return false;
    if (id == HIT_GAME_AGAIN) {
        ui->overlay = PD_OVERLAY_PICK_GAME; // the doubt stays until a pick or KEEP, as the app's
        ui->pickerScroll = 0;
    } else if (id == HIT_GAME_KEEP || id == HIT_SCRIM) {
        ui->overlay = PD_OVERLAY_NONE;
        ui->action = PD_ACTION_GAME_KEEP;
    }
    return true;
}
