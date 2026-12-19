// SPOILERS' question (the app's SpoilerAskHost): NO SPOILERS / SHOW EVERYTHING, over the companion. pd_spoilers.h has the
// check itself.
#include <stdio.h>

#include "pd_ui_internal.h"

void ui_spoil_ask(struct pd_ui* ui, struct pd_canvas* c) {
    pd_dim(c, 0xE6);
    ui_add_hit(ui, 0, 0, c->w, c->h, HIT_SCRIM);
    const int x = MARGIN, w = c->w - 2 * MARGIN;
    int y = CONTENT_Y + 4;
    const int f = pd_header_box(c, x, y, w, 24);
    pd_text_fit(c, x + f + 6, pd_text_y(y, 24), w - 2 * (f + 6), pd_tr("PLAY WITHOUT SPOILERS?"), PD_HEADER_TEXT, PD_HEADER_SHADOW);
    y += 28;
    const char* text = pd_tr("The companion can show only what the game has shown you: POKéMON you've met, moves you've "
                             "learned, the boss ahead. Change it any time in SETTINGS > SPOILERS.");
    const int tw = w - 2 * (3 + 6), lines = pd_text_wrap(NULL, 0, 0, tw, pd_lh(16), 6, text, 0, 0);
    const int h = lines * pd_lh(16) + 12, lf = pd_list_box(c, x, y, w, h);
    pd_text_wrap(c, x + lf + 6, y + lf + 2, w - 2 * (lf + 6), pd_lh(16), 6, text, PD_LABEL, PD_LABEL_SHADOW);
    y += h + 4;
    const int bw = (w - 8) / 2;
    ui_button(ui, c, x, y, bw, 24, "NO SPOILERS", HIT_SPOIL_HIDE);
    ui_button(ui, c, x + w - bw, y, bw, 24, "SHOW EVERYTHING", HIT_SPOIL_SHOW);
    ui->startId = HIT_SPOIL_HIDE;
}

bool ui_spoil_act(struct pd_ui* ui, int id) {
    if (ui->overlay != PD_OVERLAY_SPOILER_ASK) return false;
    if (id == HIT_SPOIL_HIDE || id == HIT_SPOIL_SHOW) {
        pd_spoil.choice = id == HIT_SPOIL_HIDE ? PD_SPOIL_HIDE : PD_SPOIL_SHOW;
        pd_spoil.dirty = true;
        ui->overlay = PD_OVERLAY_NONE;
    }
    // Taps beside the window don't dismiss it: BACK leaves it unanswered.
    return true;
}
