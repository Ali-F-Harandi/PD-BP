#include "pd_support_file.h"

#include <stdio.h>
#include <stdlib.h>
#include <string.h>

#include "pd_support.h"
#include "pd_writer.h"

static struct pd_support support;
static struct pd_support_window window;
static const char* file;
static bool changed; // play that isn't in the file yet

static void save(void) {
    char* text = malloc(160);
    if (!file || !text) {
        free(text);
        return;
    }
    const int n = pd_support_write(&support, text, 160);
    pd_writer_write(file, (uint8_t*) text, (size_t) n, NULL);
    changed = false;
}

void pd_support_file_open(const char* path) {
    char line[96], bak[256];
    pd_support_init(&support);
    file = path;
    FILE* f = fopen(path, "r");
    if (!f) { // switched off as it was replaced: the old one is still beside it
        snprintf(bak, sizeof bak, "%s.bak", path);
        f = fopen(bak, "r");
    }
    while (f && fgets(line, sizeof line, f)) pd_support_read(&support, line);
    if (f) fclose(f);
}

void pd_support_file_play(int64_t now) {
    static int64_t savedAt;
    const int64_t before = support.played;
    pd_support_tick(&support, now, true);
    changed |= support.played != before;
    // Every five minutes: often enough for a console switched off in a game, seldom enough for its card.
    if (changed && support.played - savedAt >= 5 * 60000) {
        savedAt = support.played;
        save();
    }
}

void pd_support_file_stop(void) {
    pd_support_stop(&support);
    if (changed) save();
}

bool pd_support_list_due(void) {
    if (window.open || !file || !pd_support_due(&support)) return false;
    pd_support_open(&window);
    return true;
}

bool pd_support_list_open(void) { return window.open; }

static void chose(int what) {
    if (what == PD_SUPPORT_NOTHING) return;
    pd_support_answer(&support, what == PD_SUPPORT_CHOSE_NO          ? PD_SUPPORT_NO_THANKS
                                : what == PD_SUPPORT_CHOSE_SUPPORTER ? PD_SUPPORT_SUPPORTER
                                                                     : PD_SUPPORT_LATER);
    save();
    if (what >= PD_SUPPORT_CHOSE_SITE) pd_support_show_code(&window, what - PD_SUPPORT_CHOSE_SITE);
}

bool pd_support_list_keys(int dx, int dy, bool a, bool b) {
    if (!dx && !dy && !a && !b) return false;
    if (a) chose(pd_support_press(&window));
    else if (b) chose(pd_support_back(&window));
    else pd_support_move(&window, dx, dy);
    return true;
}

bool pd_support_list_touch(int x, int y) {
    chose(pd_support_tap(&window, x, y));
    return true;
}

void pd_support_list_draw(struct pd_canvas* c) { pd_support_draw(&window, c); }
