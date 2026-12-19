// BATTLE COACH (the app's OneTapCoach.kt): against a single foe, the battle's numbers on the page that picks the move - the
// advice line where your balls are, a card over the moves (the foe, its HP and both Speeds, who moves first, its hardest
// hit on you), each move card's turn result and the better switch-in on POKéMON. SPOILERS keeps the foe's Speed and moves
// out of it, as INFO does. The numbers are pd_battle_numbers.c's.
#include <stdio.h>
#include <string.h>

#include "pd_icon.h"
#include "pd_tables.h"
#include "pd_tr.h"
#include "pd_ui_internal.h"

#define GREEN 0x389830
#define RED 0xD04030
#define GREY 0x8C8C94
#define GOLD 0xE8B830
#define BULB_LIT 0xF8C800

// The coach's line in words (coachWords): which move, how many hits, who wins the race; a losing race names the switch-in.
static void coach_words(char* out, size_t n, const struct pd_game* g, const struct pd_bn_plan* plan, const char* switchName) {
    char move[32];
    pd_move_name(g, plan->move, move, sizeof move);
    if (pd_spoil_hiding() && plan->verdict == PD_BN_KO_NOW) snprintf(out, n, pd_tr("%s can knock it out in one hit."), move);
    else switch (plan->verdict) {
    case PD_BN_KO_NOW: snprintf(out, n, pd_tr("%s knocks it out before it can move."), move); break;
    case PD_BN_WINS:
        if (plan->hits == 1) snprintf(out, n, pd_tr("%s knocks it out, and it can't beat you first."), move);
        else snprintf(out, n, pd_tr("%s wins: %d hits, it needs %d on you."), move, plan->hits, plan->foeHits > 0 ? plan->foeHits : 0);
        break;
    case PD_BN_LOSES:
        if (switchName) snprintf(out, n, pd_tr("Careful: it beats you first. %s would do better."), switchName);
        else snprintf(out, n, pd_tr("Careful: it beats you before %s does. Think about switching."), move);
        break;
    case PD_BN_CLOSE:
        snprintf(out, n, pd_tr("%s in %d hits, it needs %d: a close race."), move, plan->hits, plan->foeHits > 0 ? plan->foeHits : 0);
        break;
    case PD_BN_UNKNOWN:
        if (plan->hits == 1) snprintf(out, n, pd_tr("%s can knock it out in one hit."), move);
        else snprintf(out, n, pd_tr("%s is your best hit: %d hits to knock it out."), move, plan->hits);
        break;
    }
    // A plan that rests on a move that can miss says how often it hits.
    if (plan->accuracy < 100 && plan->verdict != PD_BN_LOSES) {
        char more[64];
        snprintf(more, sizeof more, pd_tr("It hits %d%% of the time."), plan->accuracy);
        size_t at = strlen(out);
        if (at + 1 < n) snprintf(out + at, n - at, " %s", more);
    }
}

void ui_coach_numbers(const struct pd_ui* ui, const struct pd_game* g, const struct pd_snapshot* s, struct ui_coach* out) {
    memset(out, 0, sizeof *out);
    out->switchSlot = -1;
    const struct pd_battle_mon* yb = &s->battlers[PD_POS_PLAYER_LEFT];
    const struct pd_battle_mon* fb = &s->battlers[PD_POS_OPPONENT_LEFT];
    if (!ui->battleCoachAvailable || !ui->settings || !ui->settings->battleCoach || s->isDouble || !yb->species || !fb->species)
        return;
    struct pd_bn_mon you, foe, seen;
    pd_bn_from_battler(g, &you, yb);
    pd_bn_from_battler(g, &foe, fb);
    if (!you.hasStats || !foe.hasStats) return;
    // SPOILERS: the foe's moves and Speed stay hidden, so no threat, no turn order, and a plan from your side only.
    const bool hiding = pd_spoil_hiding();
    seen = foe;
    if (hiding) memset(seen.moves, 0, sizeof seen.moves);
    out->on = true;
    out->foe = fb;
    out->order = hiding ? PD_BN_ORDER_UNKNOWN : pd_bn_turn_order(&you, &foe);
    struct pd_bn_range back;
    if (pd_bn_hardest_hit(g, &seen, &you, &back) >= 0 && back.maxPct > 0) pd_bn_words(out->threat, sizeof out->threat, &back, true);
    // The party's best is a switch only when it beats staying in on the same race (staying takes no free hit).
    struct pd_bn_rank stay = pd_bn_switch_rank(g, &you, &seen, true), best = { 0 };
    const int outBits = ui_out_slots(s);
    for (int i = 0; i < s->partyCount; i++) {
        struct pd_bn_mon mate;
        if (outBits & (1 << i) || s->party[i].hp <= 0 || !pd_bn_from_party(g, &mate, &s->party[i])) continue;
        struct pd_bn_rank r = pd_bn_switch_rank(g, &mate, &seen, false);
        if (r.valid && (!best.valid || pd_bn_rank_cmp(&r, &best) > 0)) best = r, out->switchSlot = i;
    }
    if (out->switchSlot >= 0 && !(best.tier >= 2 && (!stay.valid || pd_bn_rank_cmp(&best, &stay) > 0))) out->switchSlot = -1;
    struct pd_bn_plan plan = pd_bn_coach_plan(g, &you, &seen);
    if (plan.valid)
        coach_words(out->line, sizeof out->line, g, &plan, out->switchSlot >= 0 ? s->party[out->switchSlot].nickname : NULL);
    // SPOILERS: a turn result is the foe's moves and Speed (KO FIRST says who's faster), so none.
    for (int i = 0; i < 4 && !hiding; i++)
        if (you.moves[i] > 0 && you.pp[i] > 0) out->out[i] = pd_bn_move_outcome(g, &you, &seen, i, true);
    out->speeds = !hiding && pd_bn_speed(&you) >= 0 && pd_bn_speed(&foe) >= 0;
    out->yours = pd_bn_speed(&you);
    out->its = pd_bn_speed(&foe);
}

// The coach line: a list window with the lit bulb and up to two lines; returns its height.
int ui_coach_line(struct pd_canvas* c, int x, int y, int w, const char* text) {
    const int lh = pd_lh(16), h = 2 * lh + 8;
    const int lf = pd_list_box(c, x, y, w, h);
    const int bx = x + lf + 4, by = y + (h - 2 * PD_ICON_BULB.h) / 2;
    ui_mono(c, &PD_ICON_BULB, bx + 1, by + 1, 2, PD_LABEL_SHADOW);
    ui_mono(c, &PD_ICON_BULB, bx, by, 2, BULB_LIT);
    const int tx = bx + 2 * PD_ICON_BULB.w + 6;
    const int lines = pd_text_wrap(NULL, 0, 0, x + w - lf - 4 - tx, lh, 2, text, 0, 0);
    pd_text_wrap(c, tx, y + (h - lines * lh) / 2, x + w - lf - 4 - tx, lh, 2, text, PD_LABEL, PD_LABEL_SHADOW);
    return h;
}

// A tag on a coloured fill (VerdictPill); c NULL measures.
static int pill(struct pd_canvas* c, int x, int y, const char* text, uint32_t fill) {
    const int w = pd_text_width(text) + 6;
    if (!c) return w;
    pd_round_rect(c, x, y, w, 12, 2, fill);
    pd_text(c, x + 3, y - 2, text, 0xFFFFFF, PD_NO_SHADOW);
    return w;
}

int ui_coach_tag(struct pd_canvas* c, int x, int y, enum pd_bn_outcome o) {
    switch (o) {
    case PD_BN_OUT_KO_FIRST: return pill(c, x, y, pd_tr("KO FIRST"), GREEN);
    case PD_BN_OUT_SURVIVE: return pill(c, x, y, pd_tr("SAFE"), GREEN);
    case PD_BN_OUT_MAY_FAINT: return pill(c, x, y, pd_tr("MAY FAINT"), GOLD);
    case PD_BN_OUT_FAINT: return pill(c, x, y, pd_tr("FAINTS"), RED);
    default: return 0;
    }
}

static int order_pill(struct pd_canvas* c, int x, int y, enum pd_bn_order o) {
    switch (o) {
    case PD_BN_YOU_FIRST: return pill(c, x, y, pd_tr("YOU MOVE FIRST"), GREEN);
    case PD_BN_FOE_FIRST: return pill(c, x, y, pd_tr("IT MOVES FIRST"), RED);
    case PD_BN_TIE: return pill(c, x, y, pd_tr("SPEED TIE"), GREY);
    default: return 0;
    }
}

bool ui_coach_strip_shown(const struct ui_coach* n) { return n->on && (n->order != PD_BN_ORDER_UNKNOWN || n->threat[0]); }

// The card over the moves (OneTapStrip): the foe, its HP and the Speeds, then who moves first and its hardest hit on you.
// [compact] (a short pane): one line, no window. Returns its height.
int ui_coach_strip(struct pd_canvas* c, const struct pd_game* g, int x, int y, int w, const struct ui_coach* n, bool compact) {
    char buf[64];
    const int lh = pd_lh(16);
    if (compact) {
        int cx = x;
        int pw = order_pill(c, cx, y + (lh - 12) / 2, n->order);
        if (pw) cx += pw + 4;
        if (n->threat[0]) {
            snprintf(buf, sizeof buf, pd_tr("ITS BEST HIT ON YOU %s"), n->threat);
            pd_text_fit(c, cx, y - 1, x + w - cx, buf, PD_ON_BACKDROP, PD_ON_BACKDROP_SHADOW);
        }
        return lh;
    }
    const int h = 2 * lh + 8, lf = pd_list_box(c, x, y, w, h);
    int cx = x + lf + 6, ty = y + lf + 2, right = x + w - lf - 6;
    char name[32];
    pd_species_name(g, n->foe->species, name, sizeof name);
    cx += pd_text_fit(c, cx, ty, right - cx, name, PD_LABEL, PD_LABEL_SHADOW) + 6;
    snprintf(buf, sizeof buf, pd_tr("HP %d/%d"), n->foe->hp, n->foe->maxHp);
    if (cx < right) cx += pd_text_fit(c, cx, ty, right - cx, buf, PD_VALUE, PD_VALUE_SHADOW) + 6;
    if (n->speeds && cx < right) {
        snprintf(buf, sizeof buf, pd_tr("SPEED %d VS YOUR %d"), (int) n->its, (int) n->yours);
        pd_text_fit(c, cx, ty, right - cx, buf, PD_LABEL, PD_LABEL_SHADOW);
    }
    cx = x + lf + 6;
    ty += lh;
    int pw = order_pill(c, cx, ty + (lh - 12) / 2, n->order);
    if (pw) cx += pw + 6;
    if (n->threat[0]) {
        snprintf(buf, sizeof buf, pd_tr("ITS BEST HIT ON YOU %s"), n->threat);
        pd_text_fit(c, cx, ty - 1, right - cx, buf, PD_VALUE, PD_VALUE_SHADOW);
    }
    return h;
}

// GEN 5's bands (CoachBand / StripBand): one line centred between [left] and [right] on [midY], in the band's white words.
// The coach's line: the lit bulb, then the advice (a long one cut to fit).
void ui_coach_band_line(struct pd_canvas* c, int left, int right, int midY, const char* text, uint32_t shadow) {
    const int lh = pd_lh(16), bw = PD_ICON_BULB.w + 4, room = right - left - bw;
    if (room <= 0) return;
    int tw = pd_text_width(text);
    if (tw > room) tw = room;
    const int x = left + (right - left - bw - tw) / 2, y = midY - lh / 2;
    ui_mono(c, &PD_ICON_BULB, x + 1, midY - PD_ICON_BULB.h / 2 + 1, 1, shadow);
    ui_mono(c, &PD_ICON_BULB, x, midY - PD_ICON_BULB.h / 2, 1, BULB_LIT);
    pd_text_fit(c, x + bw, y - 1, tw, text, 0xFFFFFF, shadow);
}

// The strip: who moves first, then the foe's hardest hit on you.
void ui_coach_band_strip(struct pd_canvas* c, int left, int right, int midY, const struct ui_coach* n, uint32_t shadow) {
    char buf[64] = "";
    const int lh = pd_lh(16);
    if (n->threat[0]) snprintf(buf, sizeof buf, pd_tr("ITS BEST HIT ON YOU %s"), n->threat);
    int pw = order_pill(NULL, 0, 0, n->order), tw = buf[0] ? pd_text_width(buf) : 0;
    const int gap = pw && tw ? 6 : 0;
    if (pw + gap + tw > right - left) tw = right - left - pw - gap;
    int x = left + (right - left - pw - gap - tw) / 2;
    if (pw) x += order_pill(c, x, midY - 6, n->order) + gap;
    if (tw > 0) pd_text_fit(c, x, midY - lh / 2 - 1, tw, buf, 0xFFFFFF, shadow);
}
