// The update window for the C builds: the app's UpdateDialog (AppUpdate.kt) without the notes, which the release's page has.
#include "pd_ask.h"
#include "pd_style.h"
#include "pd_tr.h"
#include "pd_update.h"

#include <stdio.h>
#include <string.h>

void pd_update_open(struct pd_update_window* w, bool page, bool install) {
    memset(w, 0, sizeof(*w));
    w->open = true;
    w->shown[PD_UPDATE_LATER - 1] = true;
    w->shown[PD_UPDATE_PAGE - 1] = page;
    w->shown[PD_UPDATE_INSTALL - 1] = install;
}

void pd_update_move(struct pd_update_window* w, int dx) {
    for (int i = w->cursor + dx; dx && i >= 0 && i < PD_UPDATE_INSTALL; i += dx)
        if (w->shown[i]) {
            w->cursor = i;
            return;
        }
}

// LATER closes it. The page and the update leave it open: the player may still want the other.
static int chose(struct pd_update_window* w, int i) {
    if (i == PD_UPDATE_LATER)
        w->open = false;
    return i;
}
int pd_update_press(struct pd_update_window* w) { return chose(w, w->cursor + 1); }
int pd_update_back(struct pd_update_window* w) { return chose(w, PD_UPDATE_LATER); }
int pd_update_tap(struct pd_update_window* w, int x, int y) {
    for (int i = 0; i < PD_UPDATE_INSTALL; i++)
        if (w->shown[i] && pd_ask_inside(w->hit[i], x, y)) {
            w->cursor = i;
            return chose(w, i + 1);
        }
    return PD_UPDATE_NOTHING; // beside it too: a stray tap doesn't put off an update
}

void pd_update_draw(struct pd_update_window* w, struct pd_canvas* c, const char* version, const char* current, int percent, const char* note) {
    if (!w->open)
        return;
    static const char* const NAMES[] = { "LATER", "RELEASE PAGE", "UPDATE" };
    const int width = c->w - 16 < 420 ? c->w - 16 : 420, in = width - 24;
    char text[200], down[64];
    PD_TRF2(text, "PokeDaisy {0} is out - you have {1}.", version, current);
    const int lines = pd_text_wrap(NULL, 0, 0, in, 16, 4, text, 0, 0);
    const int more = note && *note ? pd_text_wrap(NULL, 0, 0, in, 16, 4, note, 0, 0) : 0;
    // On its way nothing can be put off or started again: its page alone is left, where there is one.
    bool on[PD_UPDATE_INSTALL];
    int n = 0, i = 0;
    for (int b = 0; b < PD_UPDATE_INSTALL; b++) {
        on[b] = w->shown[b] && (percent < 0 || b == PD_UPDATE_PAGE - 1);
        n += on[b];
        pd_ask_place(w->hit[b], 0, 0, 0, 0);
    }
    const int bar = percent >= 0 ? 16 + 14 : 0, buttons = n ? 8 + 26 : 0;
    int y = pd_ask_frame(c, w->frame, width, 25 + 8 + lines * 16 + (more ? 4 + more * 16 : 0) + bar + buttons + 10, pd_tr("UPDATE AVAILABLE"));
    const int x = w->frame[0] + 12;
    pd_text_wrap(c, x, y, in, 16, 4, text, PD_LABEL, PD_LABEL_SHADOW);
    y += lines * 16;
    if (more) {
        pd_text_wrap(c, x, y + 4, in, 16, 4, note, PD_VALUE, PD_VALUE_SHADOW);
        y += 4 + more * 16;
    }
    if (bar) {
        char p[16];
        snprintf(p, sizeof p, "%d", percent > 100 ? 100 : percent);
        PD_TRF1(down, "DOWNLOADING… {0}%", p);
        pd_text_fit(c, x, y, in, down, PD_LABEL, PD_LABEL_SHADOW);
        pd_fill(c, x, y + 18, in, 8, PD_LABEL_SHADOW);
        pd_fill(c, x + 1, y + 19, (in - 2) * (percent > 100 ? 100 : percent) / 100, 6, PD_VALUE);
        y += bar;
    }
    y += 8;
    const int each = n ? (in - 4 * (n - 1)) / n : 0;
    for (int b = 0; b < PD_UPDATE_INSTALL; b++)
        if (on[b]) {
            pd_ask_place(w->hit[b], x + i++ * (each + 4), y, each, 26);
            pd_ask_button(c, w->hit[b], pd_tr(NAMES[b]), w->cursor == b);
        }
}
