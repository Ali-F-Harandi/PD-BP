// MISSIONS: the app's MissionsScreen over the log the host reads (pd_missions.h). The story's current line on top, then
// every mission the player has taken on, a reward waiting first; a tap opens one in place (one at a time): where, what it
// says now, what's left and its checklist. Only what the game's own log shows: a mission not started yet isn't listed, a
// checklist's items not found yet read ??????. Its words are the game's, read from the ROM.
#include <stdio.h>
#include <string.h>

#include "pd_missions.h"
#include "pd_tr.h"
#include "pd_ui_internal.h"

#define TITLE_H 24
#define ROW pd_list_row(18)
#define LINE pd_lh(13)
#define PAD 4
#define TEXT_MAX 600

// The rows drawn, in order: an index into the log's missions, -1 the story, -2 a heading (heading names the list).
struct row { int mission, heading; };
static struct row rows[PD_MISSIONS_MAX + 8];
static int rowCount;

static const char* const FILTERS[] = { "ALL", "ACTIVE", "REWARD", "DONE" };

static bool filter_shows(int filter, enum pd_mission_state st) {
    switch (filter) {
    case 1: return st == PD_MISSION_ACTIVE || st == PD_MISSION_INACTIVE;
    case 2: return st == PD_MISSION_REWARD;
    case 3: return st == PD_MISSION_DONE;
    default: return true;
    }
}

// The state as the game's log colours it: ACTIVE blue, REWARD red, DONE green; a quest menu's INACTIVE grey.
static int state_tag(struct pd_canvas* c, int right, int y, enum pd_mission_state st) {
    static const char* const WORDS[] = { "ACTIVE", "REWARD", "DONE", "INACTIVE" };
    static const uint32_t FILLS[] = { 0x3868D8, 0xD03838, 0x30A048, 0x7C8494 };
    const char* word = pd_tr(WORDS[st]);
    const int w = ui_game_tag(NULL, 0, 0, word, FILLS[st], 0xFFFFFF, 40);
    if (c) ui_game_tag(c, right - w, y, word, FILLS[st], 0xFFFFFF, 40);
    return w;
}

static const struct pd_mission_record* record_of(const struct pd_game* g, int index) {
    const struct pd_mission_record* recs;
    const int n = pd_mission_records(g, &recs);
    for (int i = 0; i < n; i++)
        if (recs[i].index == index) return &recs[i];
    return NULL;
}

// Wrapped text: draws it (c set) or only counts its lines; returns the height used.
static int para(struct pd_canvas* c, int x, int y, int w, int maxLines, const char* text, uint32_t color, uint32_t shadow) {
    if (!text[0]) return 0;
    const int lines = pd_text_wrap(c, x, y, w, LINE, maxLines, text, color, shadow);
    return lines * LINE;
}

// A checklist mission's items, numbered as the game numbers them: found ones named (and their text), the rest ??????.
static int checklist(struct pd_canvas* c, const struct pd_game* g, const struct pd_mission* m, int x, int y, int w) {
    const struct pd_mission_item* items;
    const int n = pd_mission_items(g, m->index, &items);
    int h = 0;
    char num[16], name[96], text[TEXT_MAX];
    const int width = n >= 100 ? 3 : 2;
    const int numW = pd_text_width(width == 3 ? "000." : "00.") + 4;
    for (int i = 0; i < n; i++) {
        const bool done = i < 64 && (m->itemsDone >> i & 1);
        snprintf(num, sizeof num, "%0*d.", width, i + 1);
        if (done) pd_mission_item_name(g, &items[i], name, sizeof name);
        else snprintf(name, sizeof name, "??????");
        const int tagW = done ? state_tag(NULL, 0, 0, PD_MISSION_DONE) + 4 : 0;
        if (c) {
            pd_text(c, x, y + h, num, PD_MUTED, PD_MUTED_SHADOW);
            pd_text_fit(c, x + numW, y + h, w - numW - tagW, name, PD_LABEL, PD_LABEL_SHADOW);
            if (done) state_tag(c, x + w, y + h - 1, PD_MISSION_DONE);
        }
        h += LINE;
        if (done) {
            pd_mission_text(g, items[i].text, NULL, NULL, text, sizeof text);
            h += para(c, x + numW, y + h, w - numW, 3, text, PD_MUTED, PD_MUTED_SHADOW);
        }
        h += 2;
    }
    return h;
}

// One row: the story (its line for where the player is) or a mission (opened: where, what it says, what's left, its
// reward line and checklist). c NULL measures it.
static int row_body(struct pd_canvas* c, const struct pd_game* g, const struct pd_mission_log* log, int mi, bool opened,
                    int x, int y, int w) {
    const struct pd_mission* m = mi < 0 ? &log->story : &log->missions[mi];
    const struct pd_mission_record* r = record_of(g, m->index);
    char name[128], text[TEXT_MAX], place[96];
    pd_mission_text(g, r ? r->name : 0, NULL, NULL, name, sizeof name);
    const int tagW = state_tag(NULL, 0, 0, m->state);
    if (c) {
        pd_text_fit(c, x, pd_text_y(y, ROW), w - tagW - 6, name, PD_LABEL, PD_LABEL_SHADOW);
        state_tag(c, x + w, y + (ROW - UI_TAG_H) / 2, m->state);
    }
    int h = ROW;
    if (mi < 0) {
        // The story: the start menu's line, under where it happens.
        const char* at = log->lineMapsec > 0 ? pd_mapsec_name(g, log->lineMapsec) : NULL;
        if (at && at[0] && strcmp(at, "Indoors") && strncmp(at, "Unknown area", 12)) {
            if (c) pd_text_fit(c, x, y + h, w, at, PD_MUTED, PD_MUTED_SHADOW);
            h += LINE;
        }
        if (log->hasLine) {
            pd_mission_text(g, log->lineText, log, NULL, text, sizeof text);
            h += para(c, x, y + h, w, 4, text, PD_VALUE, PD_VALUE_SHADOW);
        }
        return h + PAD;
    }
    if (!opened || !r) return h;
    pd_mission_place(g, r, place, sizeof place);
    if (place[0]) {
        if (c) pd_text_fit(c, x, y + h, w, place, PD_MUTED, PD_MUTED_SHADOW);
        h += LINE;
    }
    h += 2;
    pd_mission_description(g, log, m, text, sizeof text);
    h += para(c, x, y + h, w, 6, text, PD_LABEL, PD_LABEL_SHADOW);
    pd_mission_remaining(g, m, text, sizeof text);
    if (text[0]) {
        if (c) pd_text_fit(c, x, y + h + 2, w, text, PD_VALUE, PD_VALUE_SHADOW);
        h += LINE + 2;
    }
    if (m->state == PD_MISSION_REWARD && place[0]) {
        pd_mission_reward(g, log, place, text, sizeof text);
        h += 2 + para(c, x, y + h + 2, w, 2, text, PD_VALUE, PD_VALUE_SHADOW);
    }
    if (m->itemCount) h += 4 + checklist(c, g, m, x, y + h + 4, w);
    return h + PAD;
}

static int row_height(const struct pd_ui* ui, const struct pd_game* g, const struct pd_mission_log* log, int i, int w) {
    if (rows[i].mission == -2) return ROW;
    return row_body(NULL, g, log, rows[i].mission, rows[i].mission >= 0 && log->missions[rows[i].mission].index == ui->missionOpen,
                    0, 0, w);
}

// The rows: the story under STORY, then each list's missions (a reward waiting first, then under way, given, done) under
// its heading - the game's own where it has several lists (Rhythm's), else the tab's word.
static void build_rows(const struct pd_ui* ui, const struct pd_game* g, const struct pd_mission_log* log) {
    rowCount = 0;
    if (log->hasStory && filter_shows(ui->missionFilter, log->story.state)) {
        rows[rowCount++] = (struct row){ -2, -1 };
        rows[rowCount++] = (struct row){ -1, 0 };
    }
    const struct pd_config* cfg = g->cfg;
    int lists = 1;
    for (int k = 1; k < 3; k++)
        if (cfg->missionCategoryNames[k]) lists = k + 1;
    static const enum pd_mission_state ORDER[] = { PD_MISSION_REWARD, PD_MISSION_ACTIVE, PD_MISSION_INACTIVE, PD_MISSION_DONE };
    for (int cat = 0; cat < lists; cat++) {
        rows[rowCount++] = (struct row){ -2, cat };
        for (int o = 0; o < 4; o++) {
            if (!filter_shows(ui->missionFilter, ORDER[o])) continue;
            for (int i = 0; i < log->count && rowCount < (int) (sizeof rows / sizeof *rows); i++) {
                const struct pd_mission* m = &log->missions[i];
                if (m->state == ORDER[o] && (lists == 1 || m->category == cat)) rows[rowCount++] = (struct row){ i, 0 };
            }
        }
    }
}

static void heading_text(const struct pd_game* g, int cat, char* out, size_t len) {
    const struct pd_config* cfg = g->cfg;
    if (cat < 0) {
        snprintf(out, len, "%s", pd_tr("STORY"));
        return;
    }
    out[0] = 0;
    if (cfg->missionCategoryNames[1]) pd_mission_text(g, cfg->missionCategoryNames[cat], NULL, NULL, out, len);
    if (!out[0]) snprintf(out, len, "%s", ui_tab_label(PD_TAB_MISSIONS));
}

void ui_missions_tab(struct pd_ui* ui, struct pd_canvas* c, const struct pd_game* g) {
    const struct pd_mission_log* log = ui->missions;
    const char* title = ui_tab_label(PD_TAB_MISSIONS);
    int x = MARGIN, w = c->w - 2 * MARGIN, y = CONTENT_Y;
    int f = pd_title_box(c, x, y, w, TITLE_H, PD_TITLE_FILL);
    pd_text(c, x + f + 6, pd_text_y(y, TITLE_H), title, PD_TITLE_TEXT, PD_TITLE_SHADOW);
    const bool ready = log && log->valid && g && g->cfg;
    if (ready) {
        const int bw = 64;
        ui_button(ui, c, x + w - f - 4 - bw, y + 4, bw, 16, pd_tr(FILTERS[ui->missionFilter & 3]), HIT_MISSION_FILTER);
        if (log->count) {
            char a[12], b[12], done[48];
            snprintf(a, sizeof a, "%d", log->doneCount);
            snprintf(b, sizeof b, "%d", log->count);
            PD_TRF2(done, "{0} OF {1} DONE", a, b);
            pd_text_right(c, x + w - f - 12 - bw, pd_text_y(y, TITLE_H), done, PD_VALUE, PD_VALUE_SHADOW);
        }
    }
    y += TITLE_H + 4;
    const int lf = pd_list_box(c, x, y, w, c->h - y - MARGIN);
    const int ix = x + lf, iy = y + lf + 1, iw = w - 2 * lf, ih = c->h - y - MARGIN - 2 * lf - 2;
    if (!ready) {
        pd_text_wrap(c, ix + 8, iy + 6, iw - 16, LINE, 3, pd_tr("Waiting for the game..."), PD_LABEL, PD_LABEL_SHADOW);
        return;
    }
    build_rows(ui, g, log);
    const int tx = ix + 8, tw = iw - 18;
    // Each list says when it's empty: no mission at all yet, or none the filter shows.
    int total = 0;
    for (int i = 0; i < rowCount; i++) {
        total += row_height(ui, g, log, i, tw);
        if (rows[i].mission == -2 && rows[i].heading >= 0 && (i + 1 >= rowCount || rows[i + 1].mission == -2)) total += 3 * LINE;
    }
    // An opened mission comes up to the top of the list, so what it says shows (once per opening).
    static int scrolledFor = -1;
    if (ui->missionOpen < 0) scrolledFor = -1;
    else if (scrolledFor != ui->missionOpen) {
        int at = 0;
        for (int i = 0; i < rowCount; i++) {
            if (rows[i].mission >= 0 && log->missions[rows[i].mission].index == ui->missionOpen) {
                ui->missionScroll = at;
                break;
            }
            at += row_height(ui, g, log, i, tw);
        }
        scrolledFor = ui->missionOpen;
    } else if (ui->focusId >= HIT_MISSION_ROW && ui->focusId < HIT_MISSION_ROW + rowCount) {
        int at = 0;
        for (int i = 0; i < ui->focusId - HIT_MISSION_ROW; i++) at += row_height(ui, g, log, i, tw);
        ui->missionScroll = ui_scroll_to(ui->missionScroll, at, row_height(ui, g, log, ui->focusId - HIT_MISSION_ROW, tw), ih);
    }
    ui->missionScroll = ui_clamp_scroll(ui->missionScroll, total, ih);
    ui_add_scroll_hit(ui, ix, iy, iw, ih, HIT_MISSION_LIST);
    pd_clip(c, ix, iy, iw, ih);
    int ry = iy - ui->missionScroll;
    char heading[96];
    for (int i = 0; i < rowCount; i++) {
        const int h = row_height(ui, g, log, i, tw);
        if (rows[i].mission == -2) {
            heading_text(g, rows[i].heading, heading, sizeof heading);
            if (ry + h > iy && ry < iy + ih) pd_text_fit(c, ix + 6, pd_text_y(ry, ROW), iw - 12, heading, PD_MUTED, PD_MUTED_SHADOW);
            ry += h;
            if (rows[i].heading >= 0 && (i + 1 >= rowCount || rows[i + 1].mission == -2)) {
                para(c, tx, ry + 2, tw, 3,
                     log->count ? pd_tr("None here.") : pd_tr("No missions yet. Help someone who asks, and their mission shows up here."),
                     PD_LABEL, PD_LABEL_SHADOW);
                ry += 3 * LINE;
            }
            continue;
        }
        const int mi = rows[i].mission;
        const bool opened = mi >= 0 && log->missions[mi].index == ui->missionOpen;
        if (ry + h > iy && ry < iy + ih) {
            const int id = HIT_MISSION_ROW + i;
            if (mi >= 0 && (opened || ui->pressedId == id || ui->focusId == id)) pd_fill(c, ix, ry, iw, h, PD_ROW_SELECTED);
            row_body(c, g, log, mi, opened, tx, ry, tw);
            if (mi >= 0) {
                const int top = ry < iy ? iy : ry, bottom = ry + h > iy + ih ? iy + ih : ry + h;
                ui_add_scroll_hit(ui, ix, top, iw, bottom - top, id);
                if (i + 1 < rowCount && rows[i + 1].mission >= 0) ui_row_divider(c, ix + 4, ry + h - 1, iw - 8);
            }
        }
        ry += h;
    }
    pd_unclip(c);
    ui_list_rail(ui, c, ix + iw, iy, ih, ui->missionScroll, total);
    if (ui->startId < 0) {
        for (int i = 0; i < rowCount; i++)
            if (rows[i].mission >= 0) {
                ui->startId = HIT_MISSION_ROW + i;
                break;
            }
    }
}

bool ui_missions_act(struct pd_ui* ui, int id) {
    if (id == HIT_MISSION_FILTER) { // a pick-list, as the app's (MissionsScreen)
        ui->overlay = PD_OVERLAY_PICK_MISSION_FILTER;
        return true;
    }
    if (id >= HIT_MISSION_ROW && id < HIT_MISSION_ROW + rowCount) {
        const int mi = rows[id - HIT_MISSION_ROW].mission;
        if (mi >= 0 && ui->missions) {
            const int index = ui->missions->missions[mi].index;
            ui->missionOpen = ui->missionOpen == index ? -1 : index;
        }
        return true;
    }
    return false;
}
