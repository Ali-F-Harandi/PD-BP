// BATTLE: INFO (BattleInfoScreen.kt) and SUGGESTIONS (SuggestionsScreen.kt).
//
// INFO: one white window split by rules - the foe, you, then your moves with
// their plain-words verdicts against the foe. SUGGESTIONS: the foe on a VS
// line, then the party's three best picks against it, each with its best
// move (the app's rankSuggestions). Under either, a bar: the button to the
// other pane and, in a trainer battle, the FOE TEAM - the trainer's party in
// order, Poké Balls until sent out or announced, fainted ones faded, the one
// the panes are about framed in red. Tapping one shows it (NEXT / FAINTED /
// RESERVE / UNSEEN), tapping it again follows the battle.
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

#include "pd_battle_numbers.h"
#include "pd_dex.h"
#include "pd_gb.h"
#include "pd_tr.h"
#include "pd_icon.h"
#include "pd_tables.h"
#include "pd_ui_internal.h"
#include "pd_wings.h"

#define BAR_H 34
#define ROW 34      // a card's row: the icon and two lines of text
#define RULE 5      // a separator and the space around it
#define FRAME 3     // the white window's frame
#define LINE pd_lh(16) // PD_FONT_HEIGHT at NORMAL

// BattleControlsScreen's button colours.
#define SUGGEST_GOLD 0xE8B830
#define SUGGEST_GOLD_DARK 0xA87C10
#define INFO_PURPLE 0x9068D0
#define INFO_PURPLE_DARK 0x5C3C98
#define VERDICT_GREY 0x8C8C94
#define OUT_GREEN 0x48A858

// What a card shows: a battler (types from the battle) or a party Pokémon.
struct mon_view {
    int species, level, hp, maxHp;
    int type1, type2;
    uint32_t status;
    const int* moves;
    const int* pp;
    bool shiny;
};

struct battle_data {
    const struct pd_game* game;
    const struct pd_battle_source* source;
};

static const char* species_name(const struct battle_data* d, int id, char* buf, size_t len) {
    return d->source ? d->source->species(d->source->ctx, id) : pd_species_name(d->game, id, buf, len);
}

static const char* move_name(const struct battle_data* d, int id, char* buf, size_t len) {
    return d->source ? d->source->move(d->source->ctx, id) : pd_move_name(d->game, id, buf, len);
}

static int move_type(const struct battle_data* d, int id) {
    return d->source ? d->source->moveType(d->source->ctx, id) : pd_move_type(d->game, id);
}

static int move_power(const struct battle_data* d, int id) {
    return d->source ? d->source->movePower(d->source->ctx, id) : pd_move_power(d->game, id);
}

static void species_types(const struct battle_data* d, int id, int* t1, int* t2) {
    if (d->source) d->source->speciesTypes(d->source->ctx, id, t1, t2);
    else pd_species_type_pair(d->game, id, t1, t2);
}

static bool draw_icon(const struct battle_data* d, struct pd_canvas* c, int species, bool shiny, int x, int y, bool faded) {
    return d->source ? d->source->icon(d->source->ctx, c, species, x, y, faded) :
        pd_draw_mon_icon_shiny(c, d->game, species, shiny, x, y, 1, faded);
}

static struct mon_view from_battler(const struct pd_battle_mon* b) {
    return (struct mon_view) { b->species, b->level, b->hp, b->maxHp, b->type1, b->type2, b->status, b->moves, b->pp, b->shiny };
}

static struct mon_view from_party(const struct battle_data* d, const struct pd_mon* m) {
    struct mon_view v = { m->species, m->level, m->hp, m->maxHp, PD_TYPE_NONE, PD_TYPE_NONE, m->status, m->moves, m->pp, m->shiny };
    species_types(d, m->species, &v.type1, &v.type2);
    return v;
}

// A small pill of white text (VerdictPill): returns its width.
static int pill(struct pd_canvas* c, int x, int y, const char* text, uint32_t fill) {
    return ui_game_tag(c, x, y + 2, pd_tr(text), fill, 0xFFFFFF, 0); // the app's VerdictPill is a GameTag
}

// The icon on the window's grey (a shiny one in its own colours, on pale gold in a gold frame: the app's monIconBox), or a
// ball when the ROM has no icon for it.
#define SHINY_FRAME 0xE0A820
#define SHINY_FILL 0xFFF4C8
static void icon(struct pd_canvas* c, const struct battle_data* d, int species, bool shiny, int x, int y, bool faded) {
    if (shiny) {
        pd_round_rect(c, x, y, PD_ICON + 2, PD_ICON + 2, 3, SHINY_FRAME);
        pd_round_rect(c, x + 1, y + 1, PD_ICON, PD_ICON, 2, SHINY_FILL);
    } else {
        pd_round_rect(c, x, y, PD_ICON + 2, PD_ICON + 2, 3, PD_LIST_FILL);
    }
    if (!draw_icon(d, c, species, shiny, x + 1, y + 1, faded)) ui_ball(c, x + 12, y + 12, true);
}

// A card across w: icon, then [side] name ... [state] Lv on the first line,
// types, HP bar and HP on the second.
static void card(struct pd_canvas* c, const struct battle_data* d, int x, int y, int w, const struct mon_view* m,
                 const char* side, const char* state) {
    char buf[40];
    if (side) side = pd_tr(side);
    if (state) state = pd_tr(state);
    icon(c, d, m->species, m->shiny, x, y, false);
    int tx = x + PD_ICON + 8, right = x + w;
    int ty = y + 1;
    int nx = tx;
    if (side) nx += pd_text(c, nx, ty, side, PD_VALUE, PD_VALUE_SHADOW) + 5;
    char lv[12];
    snprintf(lv, sizeof(lv), "Lv%d", m->level);
    int lvx = right - pd_text_width(lv);
    pd_text(c, lvx, ty, lv, PD_LABEL, PD_LABEL_SHADOW);
    int stateW = state && *state ? pd_text_width(state) + 6 + 4 : 0;
    const char* status = pd_status_label(m->status);
    int statusW = *status ? pd_text_width(status) + 6 + 4 : 0;
    int nameEnd = nx + pd_text_fit(c, nx, ty, lvx - 6 - stateW - statusW - nx,
                                   species_name(d, m->species, buf, sizeof(buf)), PD_LABEL, PD_LABEL_SHADOW);
    if (m->shiny) nameEnd += pd_text(c, nameEnd + 2, ty, "*", SHINY_FRAME, PD_LABEL_SHADOW) + 2;  // the app's ShinySparkle
    if (*status) {
        ui_status_badge(c, nameEnd + 4, ty + 1, m->status);
        nameEnd += statusW;
    }
    if (stateW) pill(c, nameEnd + 4, ty, state, VERDICT_GREY);

    ty += LINE + 1;
    // The types as the game's coloured tags.
    int typesW = 0;
    if (m->type1 == PD_TYPE_NONE) typesW = pd_text(c, tx, ty, "-", PD_MUTED, PD_MUTED_SHADOW);
    else {
        typesW = ui_type_badge(c, tx, ty + 3, m->type1);
        if (m->type2 != PD_TYPE_NONE && m->type2 != m->type1) typesW += 2 + ui_type_badge(c, tx + typesW + 2, ty + 3, m->type2);
    }
    char hp[16];
    snprintf(hp, sizeof(hp), "%d/%d", m->hp, m->maxHp);
    int hpx = right - pd_text_width(hp);
    pd_text(c, hpx, ty, hp, PD_LABEL, PD_LABEL_SHADOW);
    int barX = tx + (typesW > 92 ? typesW : 92) + 6;
    int barW = hpx - 6 - barX - 18;
    if (barW >= 24) ui_hp_bar(c, barX, ty + 5, barW, m->hp, m->maxHp);
}

static void rule(struct pd_canvas* c, int x, int y, int w) {
    pd_fill(c, x, y + RULE / 2, w, 1, PD_DIVIDER);
}

static void separator(struct pd_canvas* c, int x, int y, int len, bool vertical) {
    pd_separator(c, x, y, len, vertical);
}

// verdictColor: darker than the bars' colours, so white text reads on them.
static uint32_t verdict_color(int pct) {
    return pct == 0 ? 0x585048 : pct > 100 ? 0x389830 : pct < 100 ? 0xD04030 : VERDICT_GREY;
}

static const char* multiplier(int pct) {
    return pct == 0 ? "0x" : pct <= 25 ? "1/4x" : pct < 100 ? "1/2x" : pct >= 400 ? "4x" : pct >= 200 ? "2x" : "1x";
}

// A move's plain-words verdict on the foe (MoveVerdict) as a pill, or just its multiplier where [room] is short; returns the
// pill's width (0: nothing to say).
static int move_verdict(struct pd_canvas* c, const struct battle_data* d, int x, int y, int room, int move, int pp,
                        const struct mon_view* foe, bool draw) {
    char text[24];
    uint32_t fill = VERDICT_GREY;
    if (pp == 0) snprintf(text, sizeof(text), "%s", pd_tr("NO PP"));
    else if (move_power(d, move) == 0) snprintf(text, sizeof(text), "%s", pd_tr("STATUS"));
    else if (!foe) return 0;
    else {
        int pct = pd_type_multiplier_pct(d->game, move_type(d, move), foe->type1, foe->type2);
        fill = verdict_color(pct);
        const char* word = pct == 0 ? "IMMUNE" : pct > 100 ? "SUPER" : pct < 100 ? "RESISTED" : "NEUTRAL";
        snprintf(text, sizeof(text), "%s %s", pd_tr(word), multiplier(pct));
        if (ui_game_tag(NULL, 0, 0, text, 0, 0, 0) > room) snprintf(text, sizeof(text), "%s", multiplier(pct));
    }
    // MultiplierChip: a GameTag in the verdict's colour.
    return ui_game_tag(draw ? c : NULL, x, y, text, fill, 0xFFFFFF, 0);
}

// SummaryBar: "HP" in the value colour, the bar in the window's dark frame, then hp / max.
static void hp_line(struct pd_canvas* c, int x, int y, int w, int hp, int maxHp) {
    int lx = x + pd_text(c, x, y - 3, pd_tr("HP"), PD_VALUE, PD_VALUE_SHADOW) + 3;
    char t[16];
    snprintf(t, sizeof(t), "%d/%d", hp, maxHp);
    int tw = pd_text_width(t);
    pd_text(c, x + w - tw, y - 3, t, PD_LABEL, PD_LABEL_SHADOW);
    int bw = x + w - tw - 3 - lx;
    if (bw < 8) return;
    pd_round_rect(c, lx, y + 2, bw, 6, 2, pd_cur->frameDark);
    pd_round_rect(c, lx + 1, y + 3, bw - 2, 4, 1, 0x506858);
    int inner = bw - 2, f = maxHp > 0 ? hp * inner / maxHp : 0;
    if (f == 0 && hp > 0) f = 1;
    if (f > inner) f = inner;
    uint32_t col = maxHp > 0 && hp * 5 <= maxHp ? 0xF85838 : maxHp > 0 && hp * 2 <= maxHp ? 0xF8C030 : 0x58D080;
    if (f > 0) pd_round_rect(c, lx + 1, y + 3, f, 4, 1, col);
}

#define CARD_H 46

// BattlerCard: [side] over the icon; the name (status, a state pill) / its types and level / HP, in a half of INFO.
// Whether the save's POKéDEX has [species] caught (the foe's card marks it with a Poke Ball, discussion #305).
static bool caught_species(const struct battle_data* d, const struct pd_snapshot* s, int species) {
    if (!s || !s->dexOk || !d->game || !species) return false;
    int national = pd_dex_national(d->game, species);
    return national > 0 && pd_dex_caught(s, national);
}

static void side_card(struct pd_canvas* c, const struct battle_data* d, int x, int y, int w, const struct mon_view* m,
                      const char* side, const char* state, bool caught) {
    char buf[40];
    const bool foeSide = strcmp(side, "YOU") != 0;
    side = pd_tr(side);
    if (state) state = pd_tr(state);
    int sideW;
    if (pd_style) { // the style's side tag: the cells' heading colour (YOU blue, FOE / WILD red)
        const struct pd_cells* k = foeSide ? &pd_style->foeCells : &pd_style->cells;
        sideW = pd_text_width(side) + 6;
        pd_fill(c, x - 1, y - 1, sideW, 14, k->head);
        pd_text(c, x + 2, y - 2, side, k->headText, k->headShadow);
        sideW += 1;
    } else sideW = pd_text(c, x, y - 2, side, PD_VALUE, PD_VALUE_SHADOW);
    icon(c, d, m->species, m->shiny, x, y + 12, false);
    int tx = x + PD_ICON + 2 + 5, right = x + w;
    // The name beside the side's word (FOE / GEGNER), however long that is; the types and Lv keep [tx].
    const int nx = x + sideW + 5 > tx ? x + sideW + 5 : tx;
    int stateW = state && *state ? pd_text_width(state) + 6 : 0;
    if (stateW) pill(c, right - stateW, y - 1, state, VERDICT_GREY);
    const char* status = pd_status_label(m->status);
    int statusW = *status ? pd_text_width(status) + 6 + 3 : 0, ballW = caught ? 13 : 0;
    int nameEnd = nx + pd_text_fit(c, nx, y - 2, right - nx - stateW - statusW - ballW - (stateW ? 3 : 0),
                                   species_name(d, m->species, buf, sizeof(buf)), PD_LABEL, PD_LABEL_SHADOW);
    if (m->shiny) nameEnd += pd_text(c, nameEnd + 2, y - 2, "*", SHINY_FRAME, PD_LABEL_SHADOW) + 2;
    if (caught) {
        ui_ball(c, nameEnd + 3, y + 2, true);
        nameEnd += ballW;
    }
    if (*status) ui_status_badge(c, nameEnd + 3, y + 1, m->status);
    // Types as the game's coloured tags, then Lv.
    int bx = tx, by = y + 17;
    pd_clip(c, tx, by - 2, right - tx, 16);
    if (m->type1 != PD_TYPE_NONE) bx += ui_type_badge(c, bx, by, m->type1) + 2;
    if (m->type2 != PD_TYPE_NONE && m->type2 != m->type1) bx += ui_type_badge(c, bx, by, m->type2) + 2;
    pd_unclip(c);
    char lv[12];
    snprintf(lv, sizeof(lv), "%d", m->level);
    int lvx = right - pd_text_width(lv);
    if (lvx - pd_text_width(pd_tr("Lv")) - 2 > bx) {
        pd_text(c, lvx, by - 2, lv, PD_VALUE, PD_VALUE_SHADOW);
        pd_text(c, lvx - pd_text_width(pd_tr("Lv")) - 2, by - 2, pd_tr("Lv"), PD_LABEL, PD_LABEL_SHADOW);
    }
    hp_line(c, tx, y + 33, right - tx, m->hp, m->maxHp);
}

// BattleMoveRow: a stripe in the type's colour, the name with its verdict; under them, where the row has room, the type, PWR
// and PP. Out of PP it's faded.
// [damage] (NULL: none) is its range on the foe, in PWR's place; [best] the BEST pick; [foe2] a double's other foe: each
// foe's multiplier in its own colour, left then right.
static void move_row(struct pd_canvas* c, const struct battle_data* d, int x, int y, int w, int h, int move, int pp,
                     const struct mon_view* foe, bool hints, const struct pd_bn_range* damage, bool best,
                     const struct mon_view* foe2) {
    char buf[40];
    if (!move) {
        pd_text(c, x + 8, y + (h - LINE) / 2, "-", PD_MUTED, PD_MUTED_SHADOW);
        return;
    }
    int type = move_type(d, move);
    pd_round_rect(c, x, y + 2, 3, h - 4, 1, ui_type_color(type));
    int tx = x + 8, iw = w - 8;
    bool two = h >= 30;
    int ty = two ? y + (h - 30) / 2 : y + (h - LINE) / 2;
    const char* name = move_name(d, move, buf, sizeof(buf));
    // The verdict in words where the name leaves room for them, else just its multiplier.
    const bool pair = hints && foe2 && pp && move_power(d, move) > 0;
    const int bestW = best ? ui_game_tag(NULL, 0, 0, pd_tr("BEST"), 0, 0, 0) + 3 : 0;
    int room = iw - pd_text_width(name) - 3 - bestW;
    int vw = pair ? move_verdict(c, d, 0, 0, 0, move, pp, foe, false) + 2 + move_verdict(c, d, 0, 0, 0, move, pp, foe2, false)
                  : hints ? move_verdict(c, d, 0, 0, room, move, pp, foe, false) : 0;
    uint32_t ink = pp == 0 ? PD_MUTED : PD_LABEL, inkShadow = pp == 0 ? PD_MUTED_SHADOW : PD_LABEL_SHADOW;
    const int nameW = pd_text_fit(c, tx, ty, iw - vw - (vw ? 3 : 0) - bestW, name, ink, inkShadow);
    if (best) ui_game_tag(c, tx + nameW + 3, ty + 3, pd_tr("BEST"), SUGGEST_GOLD, 0xFFFFFF, 0);
    if (pair) {
        const int first = move_verdict(c, d, tx + iw - vw, ty + 3, 0, move, pp, foe, true);
        move_verdict(c, d, tx + iw - vw + first + 2, ty + 3, 0, move, pp, foe2, true);
    } else if (vw) move_verdict(c, d, tx + iw - vw, ty + 3, room, move, pp, foe, true);
    if (!two) return;
    int ly = ty + 17;
    int bx = tx + ui_type_badge(c, tx, ly, type) + 4;
    int power = move_power(d, move);
    char line[24];
    if (damage) {
        // The share of the foe's HP says more than the power (DamageLabel), with the hits it takes where they fit.
        char words[56];
        snprintf(line, sizeof(line), "PP %d", pp);
        const int left = tx + iw - pd_text_width(line) - 4 - bx;
        pd_bn_words(words, sizeof words, damage, true);
        if (pd_text_width(words) > left) pd_bn_words(words, sizeof words, damage, false);
        const bool ko = damage->knocksOut || damage->mayKnockOut || (damage->hitsMin > 0 && damage->hitsMin <= 2);
        pd_text_fit(c, bx, ly - 2, left, words, ko ? PD_VALUE : PD_LABEL, ko ? PD_VALUE_SHADOW : PD_LABEL_SHADOW);
        pd_text_right(c, tx + iw, ly - 2, line, PD_MUTED, PD_MUTED_SHADOW);
        return;
    }
    if (power > 0) snprintf(line, sizeof(line), pd_tr("PWR %d  PP %d"), power, pp);
    else snprintf(line, sizeof(line), pd_tr("PWR -  PP %d"), pp);
    if (pd_text_width(line) > tx + iw - bx) snprintf(line, sizeof(line), "PP %d", pp);
    pd_text_right(c, tx + iw, ly - 2, line, PD_MUTED, PD_MUTED_SHADOW);
}

// The foe's defensive chart (FoeDetailsColumn's matchups): WEAK TO strongest first, RESISTS, IMMUNE TO, each a heading over
// its type chips.
static void matchups(struct pd_canvas* c, const struct battle_data* d, const struct mon_view* foe, int x, int y, int w, int bottom) {
    char buf[40], head[48];
    snprintf(head, sizeof(head), pd_tr("%s IS"), species_name(d, foe->species, buf, sizeof(buf)));
    const struct pd_cells* fc = pd_style ? &pd_style->foeCells : NULL;
    if (fc) { // the style's heading cell ("PIDGEY IS"), the groups in cells under it
        pd_cell(c, x - 3, y - 3, w + 6, 17, fc->line, fc->head);
        pd_text_fit(c, x, y - 2, w, head, fc->headText, fc->headShadow);
        y += 17;
    } else {
        pd_text_fit(c, x, y - 2, w, head, PD_VALUE, PD_VALUE_SHADOW);
        y += 15;
    }
    if (foe->type1 == PD_TYPE_NONE) {
        pd_text(c, x, y - 2, pd_tr("NO MATCHUP DATA"), PD_MUTED, PD_MUTED_SHADOW);
        return;
    }
    static const char* const HEADS[3] = { "WEAK TO", "RESISTS", "IMMUNE TO" };
    int n = pd_type_count(d->game);
    pd_clip(c, x, y - 2, w, bottom - y + 2);
    for (int g = 0; g < 3; g++) {
        int list[32], pcts[32], k = 0;
        for (int t = 0; t < n && k < 32; t++) {
            const char* name = pd_type_name(d->game, t);
            if (!name || !*name || name[0] == '?' || !strcmp(name, "MYSTERY") || !strcmp(name, "Mystery")) continue;
            int pct = pd_type_multiplier_pct(d->game, t, foe->type1, foe->type2);
            if ((g == 0 && pct > 100) || (g == 1 && pct > 0 && pct < 100) || (g == 2 && pct == 0)) {
                list[k] = t;
                pcts[k++] = pct;
            }
        }
        if (!k) continue;
        // Strongest first where it hits, weakest first where it's resisted.
        for (int i = 1; i < k; i++)
            for (int j = i; j > 0 && (g == 0 ? pcts[j] > pcts[j - 1] : pcts[j] < pcts[j - 1]); j--) {
                int tt = list[j]; list[j] = list[j - 1]; list[j - 1] = tt;
                tt = pcts[j]; pcts[j] = pcts[j - 1]; pcts[j - 1] = tt;
            }
        if (y > bottom - 12) break;
        // The short window's layout (the DS companion's 320x240): the heading opens the row and its tags follow it, so the
        // three lists fit above the frame. The style's cell keeps its band behind them.
        int lines = 1;
        for (int i = 0, cx = x + pd_text_width(pd_tr(HEADS[g])) + 5; i < k; i++) {
            int cw = ui_matchup_tag(NULL, 0, 0, d->game, list[i], pcts[i]);
            if (cx + cw > x + w) {
                cx = x;
                lines++;
            }
            cx += cw + 3;
        }
        if (fc) {
            pd_unclip(c);
            int cellH = lines * 13 + 4;
            if (y - 4 + cellH > bottom + 1) cellH = bottom + 1 - (y - 4); // a short window cuts the cell, not the frame
            pd_cell(c, x - 3, y - 4, w + 6, cellH, fc->line, (g & 1) ? fc->b : fc->a);
            pd_clip(c, x - 3, y - 4, w + 6, bottom - y + 4);
        }
        const int top = y;
        int cx = x + pd_text(c, x, y - 2, pd_tr(HEADS[g]), PD_LABEL, PD_LABEL_SHADOW) + 5;
        for (int i = 0; i < k; i++) {
            int cw = ui_matchup_tag(NULL, 0, 0, d->game, list[i], pcts[i]);
            if (cx + cw > x + w) {
                cx = x;
                y += 13;
            }
            if (y > bottom - 12) break;
            ui_matchup_tag(c, cx, y, d->game, list[i], pcts[i]);
            cx += cw + 3;
        }
        y = top + lines * 13 + (fc ? 3 : 1); // the cells share a line
    }
    pd_unclip(c);
}


// TextNavButton / the summary's Back: a PlatinumButton (HeartGold's two-tone) with a white label, or the back arrow.
static void nav_button(struct pd_ui* ui, struct pd_canvas* c, int x, int y, int w, int h, const char* label,
                       uint32_t fill, uint32_t dark, int id) {
    ui_platinum(ui, c, x, y, w, h, fill, dark, id);
    if (label) ui_platinum_label(c, x, y, w, h, label);
    else ui_platinum_back(c, x, y, w, h);
}

// The FOE TEAM, from x to the right edge.
static void foe_strip(struct pd_ui* ui, struct pd_canvas* c, const struct battle_data* d, const struct pd_snapshot* s,
                      int x, int y, int right) {
    if (s->foeCount < 2) return;
    int cell = BAR_H, gap = 3;
    int need = s->foeCount * cell + (s->foeCount - 1) * gap;
    if (right - x < need) cell = (right - x - (s->foeCount - 1) * gap) / s->foeCount;
    int sx = right - (s->foeCount * cell + (s->foeCount - 1) * gap);
    for (int i = 0; i < s->foeCount; i++, sx += cell + gap) {
        bool shown = (ui->foeSeen >> i & 1) || i == ui->foeShown;
        bool current = i == ui->foeShown;
        struct pd_layer layers[2] = { { PD_VALUE, 2 }, { PD_VALUE_SHADOW, 1 } };
        struct pd_layer plain[2] = { { 0x63737B, 2 }, { 0xCED6D6, 1 } };
        pd_layered_box(c, sx, y, cell, cell, 3, current ? layers : plain, 2, shown ? PD_TITLE_FILL : PD_LIST_FILL);
        const struct pd_mon* m = &s->foes[i];
        if (!shown) {
            ui_ball(c, sx + (cell - 10) / 2, y + (cell - 10) / 2, true);
        } else if (!draw_icon(d, c, m->species, m->shiny, sx + (cell - PD_ICON) / 2, y + (cell - PD_ICON) / 2,
                                           m->hp == 0)) {
            char lv[8];
            snprintf(lv, sizeof(lv), "%d", m->level);
            pd_text(c, sx + (cell - pd_text_width(lv)) / 2, pd_text_y(y, cell), lv,
                    m->hp ? PD_LABEL : PD_MUTED, PD_NO_SHADOW);
        }
        // SPOILERS on HIDE: a POKéMON still in its ball can't be opened.
        if ((!d->source && !pd_spoil_hiding()) || shown) ui_add_hit(ui, sx, y, cell, cell, HIT_FOE_SLOT + i);
    }
}

// The foe the panes are about: the tapped one, else the one about to come
// in, else the one out (CompanionScreen's shownFoe). A party Pokémon only
// when it isn't the one out - that one is the battler, with its live types.
static const struct pd_mon* shown_foe(struct pd_ui* ui, const struct pd_snapshot* s, const char** state) {
    int shown = ui->foeSelected >= 0 ? ui->foeSelected : s->foeNext >= 0 ? s->foeNext : s->foeActive;
    ui->foeShown = shown;
    *state = "";
    if (shown < 0 || shown >= s->foeCount || shown == s->foeActive) return NULL;
    const struct pd_mon* m = &s->foes[shown];
    if (shown == s->foeNext) *state = "NEXT";
    else if (m->hp == 0) *state = "FAINTED";
    else if (ui->foeSeen >> shown & 1) *state = "RESERVE";
    else *state = "UNSEEN";
    return m;
}

// --- SUGGESTIONS ---

struct pick {
    const struct pd_mon* mon;
    int move, pp, pct, score;
};

// Whether party Pokémon m is one of yours on the field (isOut: battlers
// carry no personality to match on).
static bool is_out(const struct pd_mon* m, const struct pd_snapshot* s) {
    for (int p = 0; p < 4; p += 2) {
        const struct pd_battle_mon* b = &s->battlers[p];
        if (b->species && b->species == m->species && b->level == m->level && b->maxHp == m->maxHp) return true;
    }
    return false;
}

static int by_score(const void* a, const void* b) {
    const struct pick *x = a, *y = b;
    if (x->score != y->score) return y->score - x->score;
    return (int) (x->mon - y->mon); // stable: party order on ties
}

// rankSuggestions: every living party Pokémon with a usable damaging move,
// by (its best move's power x multiplier on the foe) minus the worst the
// foe's own types do to it.
static int rank(const struct battle_data* d, const struct pd_snapshot* s, const struct mon_view* foe, struct pick* out) {
    int n = 0;
    for (int i = 0; i < s->partyCount; i++) {
        const struct pd_mon* m = &s->party[i];
        if (m->hp <= 0 || m->egg) continue;
        int best = -1, bestValue = -1;
        for (int k = 0; k < PD_NUM_MOVES; k++) {
            int power = m->moves[k] ? move_power(d, m->moves[k]) : 0;
            if (power <= 0 || m->pp[k] <= 0) continue;
            int value = power * pd_type_multiplier_pct(d->game, move_type(d, m->moves[k]), foe->type1, foe->type2);
            if (value > bestValue) {
                bestValue = value;
                best = k;
            }
        }
        if (best < 0) continue;
        int t1, t2;
        species_types(d, m->species, &t1, &t2);
        int risk = 100;
        if (foe->type1 != PD_TYPE_NONE) {
            risk = pd_type_multiplier_pct(d->game, foe->type1, t1, t2);
            if (foe->type2 != PD_TYPE_NONE && foe->type2 != foe->type1) {
                int r2 = pd_type_multiplier_pct(d->game, foe->type2, t1, t2);
                if (r2 > risk) risk = r2;
            }
        }
        int pct = pd_type_multiplier_pct(d->game, move_type(d, m->moves[best]), foe->type1, foe->type2);
        out[n++] = (struct pick) { m, m->moves[best], m->pp[best], pct, move_power(d, m->moves[best]) * pct / 100 - risk };
    }
    qsort(out, (size_t) n, sizeof(out[0]), by_score);
    return n;
}

static void suggestions(struct pd_canvas* c, const struct battle_data* d, const struct pd_snapshot* s,
                        const struct mon_view* foe, const char* foeState, int ix, int iy, int iw, int ih) {
    if (!foe) {
        pd_text(c, ix, iy, pd_tr("NO FOE ON THE FIELD"), PD_MUTED, PD_MUTED_SHADOW);
        return;
    }
    const struct pd_cells *yc = pd_style ? &pd_style->cells : NULL, *fc = pd_style ? &pd_style->foeCells : NULL;
    if (fc) pd_cell(c, ix - 3, iy - 1, iw + 6, ROW + 2, fc->line, fc->a); // the foe's VS line in its red cell
    card(c, d, ix, iy, iw, foe, "VS", foeState);
    int y = iy + ROW;
    if (!yc) rule(c, ix, y, iw);
    y += RULE;
    struct pick picks[PD_PARTY_SIZE];
    int n = rank(d, s, foe, picks);
    if (!n) {
        pd_text_wrap(c, ix, y + 2, iw, LINE, 2, pd_tr("NO USABLE DAMAGING MOVES IN YOUR PARTY"), PD_MUTED, PD_MUTED_SHADOW);
        return;
    }
    static const char* const RANKS[3] = { "1ST", "2ND", "3RD" };
    int rowH = (iy + ih - y - 2 * RULE) / 3;
    int half = (iw - RULE) / 2;
    for (int i = 0; i < n && i < 3; i++) {
        if (i) {
            if (!yc) rule(c, ix, y, iw);
            y += RULE;
        }
        // The style's picks: a cell each, its Pokémon and its move halves of it.
        if (yc) pd_cell(c, ix - 3, y - 1, iw + 6, rowH + 2, yc->line, (i & 1) ? yc->b : yc->a);
        const struct pick* p = &picks[i];
        int ry = y + (rowH - ROW) / 2;
        // The Pokémon: rank and name, then its level, HP and OUT when it's in battle.
        char buf[40];
        icon(c, d, p->mon->species, p->mon->shiny, ix, ry, false);
        int tx = ix + PD_ICON + 8, right = ix + half;
        int nx = tx + pd_text(c, tx, ry + 1, pd_tr(RANKS[i]), PD_VALUE, PD_VALUE_SHADOW) + 5;
        pd_text_fit(c, nx, ry + 1, right - nx, species_name(d, p->mon->species, buf, sizeof(buf)), PD_LABEL,
                    PD_LABEL_SHADOW);
        int ty = ry + LINE + 1;
        char lv[12];
        snprintf(lv, sizeof(lv), "Lv%d", p->mon->level);
        int bx = tx + pd_text(c, tx, ty, lv, PD_LABEL, PD_LABEL_SHADOW) + 5;
        int outW = is_out(p->mon, s) ? pd_text_width(pd_tr("OUT")) + 6 : 0;
        if (outW) pill(c, right - outW, ty, "OUT", OUT_GREEN);
        int barW = right - (outW ? outW + 5 : 0) - bx - 18;
        if (barW > 48) barW = 48;
        if (barW >= 16) ui_hp_bar(c, bx, ty + 5, barW, p->mon->hp, p->mon->maxHp);
        // Its best move against the foe.
        if (yc) pd_fill(c, ix + half + RULE / 2, y - 1, 1, rowH + 2, yc->line);
        else separator(c, ix + half + RULE / 2, y + 2, rowH - 4, true);
        move_row(c, d, ix + half + RULE, y + 1, iw - half - RULE, rowH - 2, p->move, p->pp, foe, true, NULL, false, NULL);
        y += rowH;
    }
}

// --- FOE DETAILS ---

// threatColor: a foe's move from the player's side - super effective on you is red, resisted green.
static uint32_t threat_color(int pct) {
    return pct == 0 || pct < 100 ? verdict_color(200) : pct > 100 ? verdict_color(50) : VERDICT_GREY;
}

// A foe's move (BattleMoveRow(threat, shortVerdict)): the stripe, the name, what it does to you as a multiplier pill; then
// its type and PP where the row has room.
static void threat_row(struct pd_canvas* c, const struct battle_data* d, int x, int y, int w, int h, int move, int pp,
                       const struct mon_view* you) {
    char buf[40];
    if (!move) {
        pd_text(c, x + 8, y + (h - LINE) / 2, "-", PD_MUTED, PD_MUTED_SHADOW);
        return;
    }
    int type = move_type(d, move);
    pd_round_rect(c, x, y + 2, 3, h - 4, 1, ui_type_color(type));
    int tx = x + 8, iw = w - 8;
    int ty = h >= 30 ? y + (h - 30) / 2 : y + (h - LINE) / 2;
    char pillText[8] = "";
    uint32_t fill = VERDICT_GREY;
    if (move_power(d, move) > 0 && you) {
        int pct = pd_type_multiplier_pct(d->game, type, you->type1, you->type2);
        snprintf(pillText, sizeof(pillText), "%s", multiplier(pct));
        fill = threat_color(pct);
    }
    int pw = *pillText ? ui_game_tag(NULL, 0, 0, pillText, 0, 0, 0) : 0;
    pd_text_fit(c, tx, ty, iw - pw - (pw ? 3 : 0), move_name(d, move, buf, sizeof(buf)), PD_LABEL, PD_LABEL_SHADOW);
    if (pw) {
        ui_game_tag(c, tx + iw - pw, ty + 3, pillText, fill, 0xFFFFFF, 0);
    }
    if (h < 30) return;
    int ly = ty + 17;
    ui_type_badge(c, tx, ly, type);
    char ppText[12];
    snprintf(ppText, sizeof(ppText), "PP %d", pp);
    pd_text_right(c, tx + iw, ly - 2, ppText, PD_MUTED, PD_MUTED_SHADOW);
}

// A stat stage's pill (StagePill): a raise on the foe is bad news (red), a drop good (green).
static int stage_pill(struct pd_canvas* c, int x, int y, int stage) {
    char t[6];
    snprintf(t, sizeof(t), stage > 0 ? "+%d" : "%d", stage);
    return ui_game_tag(c, x, y, t, stage > 0 ? verdict_color(50) : verdict_color(200), 0xFFFFFF, 0);
}

// FoeFacts (wide): ABILITY and HELD ITEM on a line, then the five stats as the battle has them, a stage pill on any raised or
// lowered. Returns the height drawn (0: nothing known).
static int foe_facts(struct pd_canvas* c, const struct battle_data* d, const struct pd_battle_mon* b, int x, int y, int w,
                     bool showIvs) {
    if (!b || !b->hasFacts) return 0;
    char name[32];
    int h = 0, half = w / 2;
    pd_dex_ability_name(d->game, b->ability, name, sizeof(name));
    if (*name) {
        int lw = pd_text(c, x, y - 2, pd_tr("ABILITY"), PD_LABEL, PD_LABEL_SHADOW) + 4;
        pd_text_fit(c, x + lw, y - 2, half - lw - 4, name, PD_VALUE, PD_VALUE_SHADOW);
    }
    const char* item = b->heldItem ? pd_item_name(d->game, b->heldItem) : pd_tr("NONE");
    int lw = pd_text(c, x + half, y - 2, pd_tr("ITEM"), PD_LABEL, PD_LABEL_SHADOW) + 4;
    pd_text_fit(c, x + half + lw, y - 2, w - half - lw, item && *item ? item : "-", PD_VALUE, PD_VALUE_SHADOW);
    h += 15;
    if (b->hasIvs && showIvs) {
        char ivs[40];
        snprintf(ivs, sizeof ivs, "%d/%d/%d/%d/%d/%d", b->ivs[0], b->ivs[1], b->ivs[2], b->ivs[4], b->ivs[5], b->ivs[3]);
        int label = pd_text(c, x, y + h - 2, pd_tr("IV"), PD_LABEL, PD_LABEL_SHADOW) + 4;
        pd_text_fit(c, x + label, y + h - 2, w - label, ivs, PD_VALUE, PD_VALUE_SHADOW);
        h += 15;
    }
    // The summary's order: Attack, Defense, Sp. Atk, Sp. Def, Speed (the struct's: Atk, Def, Speed, Sp. Atk, Sp. Def).
    static const int ORDER[5] = { 0, 1, 3, 4, 2 };
    static const char* const LABELS[5] = { "ATK", "DEF", "SP.ATK", "SP.DEF", "SPEED" };
    int col = w / 5;
    for (int k = 0; k < 5; k++) {
        int i = ORDER[k], cx = x + k * col;
        pd_text(c, cx, y + h - 2, pd_tr(LABELS[k]), PD_LABEL, PD_LABEL_SHADOW);
        char v[8];
        snprintf(v, sizeof(v), "%d", b->stats[i]);
        int vw = pd_text(c, cx, y + h + 12, v, PD_VALUE, PD_VALUE_SHADOW);
        int stage = b->stages[i + 1];
        if (stage) stage_pill(c, cx + vw + 2, y + h + 14, stage);
    }
    return h + 29;
}

// The foe's IVs (FOE IVS), where the game's decoder has them: HP / Atk / Def / Sp. Atk / Sp. Def / Speed. A row of its own,
// so a game whose battle read gives no ability, item or stats (the DS companion) still shows them.
static int foe_ivs(struct pd_canvas* c, const struct pd_battle_mon* b, int x, int y, int w) {
    if (!b || !b->hasIvs) return 0;
    char ivs[40];
    snprintf(ivs, sizeof ivs, "%d/%d/%d/%d/%d/%d", b->ivs[0], b->ivs[1], b->ivs[2], b->ivs[4], b->ivs[5], b->ivs[3]);
    int label = pd_text(c, x, y - 2, pd_tr("IV"), PD_LABEL, PD_LABEL_SHADOW) + 4;
    pd_text_fit(c, x + label, y - 2, w - label, ivs, PD_VALUE, PD_VALUE_SHADOW);
    return 15;
}

// FOE DETAILS (the expand button): your side shrinks to a strip - YOU, the icon, the HP standing up - and the foe gets the
// page: its card, its facts, its moves with what each does to you, then its matchups where there's room.
static void foe_details(struct pd_canvas* c, const struct battle_data* d, const struct pd_snapshot* s, const struct mon_view* foe,
                        const char* foeState, const struct pd_battle_mon* foeBattler, const struct mon_view* you, int ix,
                        int iy, int iw, int ih, bool showIvs, bool hints) {
    const int gap = 3, strip = PD_ICON + 2 + 6;
    // The strip: YOU over the icon, then an upright HP bar emptying from the top, the numbers under it.
    const struct pd_cells* fc = pd_style ? &pd_style->foeCells : NULL;
    if (fc) { // the style's YOU tag, as INFO's
        const char* yw = pd_tr("YOU");
        pd_fill(c, ix - 1, iy + 1, pd_text_width(yw) + 6, 14, pd_style->cells.head);
        pd_text(c, ix + 2, iy, yw, pd_style->cells.headText, pd_style->cells.headShadow);
    } else
        pd_text(c, ix, iy, pd_tr("YOU"), PD_VALUE, PD_VALUE_SHADOW);
    icon(c, d, you->species, you->shiny, ix, iy + 14, false);
    int barX = ix + (PD_ICON + 2 - 8) / 2, barY = iy + 14 + PD_ICON + 2 + 6, barH = iy + ih - 32 - barY;
    if (barH > 12) {
        pd_round_rect(c, barX, barY, 8, barH, 2, pd_cur->frameDark);
        pd_round_rect(c, barX + 1, barY + 1, 6, barH - 2, 1, 0x506858);
        int inner = barH - 2, f = you->maxHp > 0 ? you->hp * inner / you->maxHp : 0;
        if (f == 0 && you->hp > 0) f = 1;
        if (f > inner) f = inner;
        uint32_t col = you->maxHp > 0 && you->hp * 5 <= you->maxHp ? 0xF85838 : you->maxHp > 0 && you->hp * 2 <= you->maxHp ? 0xF8C030 : 0x58D080;
        if (f > 0) pd_round_rect(c, barX + 1, barY + 1 + inner - f, 6, f, 1, col);
    }
    char t[12];
    snprintf(t, sizeof(t), "%d", you->hp);
    pd_text(c, ix + (PD_ICON + 2 - pd_text_width(t)) / 2, iy + ih - 30, t, PD_LABEL, PD_LABEL_SHADOW);
    snprintf(t, sizeof(t), "/%d", you->maxHp);
    pd_text(c, ix + (PD_ICON + 2 - pd_text_width(t)) / 2, iy + ih - 16, t, PD_MUTED, PD_MUTED_SHADOW);
    if (!fc) separator(c, ix + strip, iy, ih, true);
    int rx = ix + strip + 2 + gap, rw = iw - strip - 2 - gap, y = iy + 2;
    if (!foe) {
        pd_text(c, rx, y - 2, pd_tr("NO FOE"), PD_MUTED, PD_MUTED_SHADOW);
        return;
    }
    if (fc) pd_cell(c, rx - 3, iy - 1, rw + 6, CARD_H + 3, fc->line, fc->a); // the foe's card in its red cell
    side_card(c, d, rx, y, rw, foe, s->isTrainer ? "FOE" : "WILD", foeState, caught_species(d, s, foe->species));
    y = iy + CARD_H + 4;
    if (!fc) separator(c, rx, y, rw, false);
    y += 5;
    if (fc && !pd_spoil_hiding()) {
        // The style's facts (ABILITY, ITEM, IVs, stats) in a red cell: measured first under an empty clip, then drawn on it.
        pd_clip(c, 0, 0, 0, 0);
        const int factsH = foe_facts(c, d, foeBattler, rx, y, rw, showIvs);
        pd_unclip(c);
        if (factsH > 0) pd_cell(c, rx - 3, y - 3, rw + 6, factsH + 1, fc->line, fc->b);
    }
    // SPOILERS on HIDE: what the game never shows of a foe (ability, item, stats, IVs, moves) stays out; its matchups stay.
    const bool hide = pd_spoil_hiding();
    int facts = hide ? 0 : foe_facts(c, d, foeBattler, rx, y, rw, showIvs);
    y += facts;
    // No ability, item or stats to put them under (the DS companion's battle read): its own row.
    if (showIvs && !facts && !hide) y += foe_ivs(c, foeBattler, rx, y, rw);
    int bottom = iy + ih;
    // The foe's moves two by two, a row each pair.
    // The floating expand button sits in the bottom right corner: a row beside it keeps clear of it (FoeDetailsColumn's
    // bottomRoom).
    // The foe's moves two by two, a row each pair, and the room for its three matchup rows kept under them: on the DS
    // companion's 320x240 the moves took it, and RESISTS / IMMUNE TO were clipped off the page. A pair with no move at all
    // takes no row (a wild foe often knows two).
    const int lists = 3 * 13 + 2;
    int rowH = 18, colW = (rw - 6) / 2, buttonTop = bottom - (PD_ICON_SHRINK.h + 10) - 2;
    const int movesBottom = hints ? bottom - lists : bottom;
    for (int i = 0; i < PD_NUM_MOVES && !hide && y + rowH <= movesBottom; i += 2) {
        if (!foe->moves[i] && !foe->moves[i + 1]) continue;
        for (int j = 0; j < 2; j++) {
            int cw = j == 1 && y + rowH > buttonTop ? colW - (PD_ICON_SHRINK.w + 10) - 4 : colW;
            // The style's foe moves: a red cell each, rows by turn.
            if (fc) pd_cell(c, rx + j * (colW + 6) - 2, y - 1, cw + 4, rowH + 1, fc->line, ((i / 2) & 1) ? fc->b : fc->a);
            threat_row(c, d, rx + j * (colW + 6), y, cw, rowH, foe->moves[i + j], foe->pp[i + j], you);
        }
        y += rowH;
    }
    if (hints) {
        int my = y + 5;
        if (my > bottom - lists + 5) my = bottom - lists + 5;
        separator(c, rx, my - 4, rw, false);
        matchups(c, d, foe, rx, my, rw, bottom);
    }
}

// --- INFO ---

// BattleInfoScreen, split 50 / 50 YOU / FOE (the order a player asks in): the battlers' cards on top, your moves with their
// verdicts bottom left, the foe's WEAK TO / RESISTS bottom right.
// Your moves' numbers against the one foe shown (rememberMoveNumbers): each one's range, and the BEST pick. Nothing where
// the stats weren't read (a party foe's where the game's decoder has none).
struct move_numbers {
    bool has[PD_NUM_MOVES];
    struct pd_bn_range range[PD_NUM_MOVES];
    int best;
};
static void work_numbers(struct move_numbers* n, const struct pd_game* g, const struct pd_battle_mon* you,
                         const struct pd_battle_mon* foe, const struct pd_mon* party) {
    memset(n, 0, sizeof *n);
    n->best = -1;
    struct pd_bn_mon a, b;
    pd_bn_from_battler(g, &a, you);
    if (party ? !pd_bn_from_party(g, &b, party) : (pd_bn_from_battler(g, &b, foe), !foe->species)) return;
    if (!a.hasStats || !b.hasStats) return;
    for (int i = 0; i < PD_NUM_MOVES; i++)
        n->has[i] = a.moves[i] > 0 && a.pp[i] > 0 && pd_bn_damage(g, &a, &b, a.moves[i], &n->range[i]);
    n->best = pd_bn_best_move(g, &a, &b);
}

// A double's side: both Pokemon in a card's height, a line each - name and level over a thin HP bar.
static void pair_card(struct pd_canvas* c, const struct battle_data* d, int x, int y, int w, const struct mon_view* a,
                      const struct mon_view* b, const char* side) {
    const struct mon_view* m[2] = { a, b };
    const bool foeSide = strcmp(side, "YOU") != 0;
    for (int i = 0; i < 2; i++) {
        char buf[40], lv[12];
        const int ry = y + i * 22;
        int nx = x;
        if (!i) {
            const char* word = pd_tr(side);
            if (pd_style) {
                const struct pd_cells* k = foeSide ? &pd_style->foeCells : &pd_style->cells;
                const int sw = pd_text_width(word) + 6;
                pd_fill(c, x - 1, ry - 1, sw, 14, k->head);
                pd_text(c, x + 2, ry - 2, word, k->headText, k->headShadow);
                nx += sw + 4;
            } else nx += pd_text(c, x, ry - 2, word, PD_VALUE, PD_VALUE_SHADOW) + 5;
        }
        snprintf(lv, sizeof lv, "Lv%d", m[i]->level);
        const int lw = pd_text_width(lv);
        const char* status = pd_status_label(m[i]->status);
        const int statusW = *status ? pd_text_width(status) + 6 + 3 : 0;
        const bool out = m[i]->hp <= 0;
        int end = nx + pd_text_fit(c, nx, ry - 2, x + w - lw - 4 - statusW - nx, species_name(d, m[i]->species, buf, sizeof buf),
                                   out ? PD_MUTED : PD_LABEL, out ? PD_MUTED_SHADOW : PD_LABEL_SHADOW);
        if (*status) ui_status_badge(c, end + 3, ry + 1, m[i]->status);
        pd_text(c, x + w - lw, ry - 2, lv, PD_LABEL, PD_LABEL_SHADOW);
        hp_line(c, x, ry + 13, w, m[i]->hp, m[i]->maxHp);
    }
}

static void info(struct pd_canvas* c, const struct battle_data* d, const struct pd_snapshot* s,
                 const struct mon_view* foe, const char* foeState, const struct mon_view* you, int ix, int iy,
                 int iw, int ih, bool hints, const struct move_numbers* numbers, const struct mon_view* foe2,
                 const struct mon_view* you2) {
    const int gap = 3;
    int half = (iw - 2 - 2 * gap) / 2, rx = ix + half + gap + 2 + gap;
    int y = iy + 2;
    const struct pd_cells *yc = pd_style ? &pd_style->cells : NULL, *fc = pd_style ? &pd_style->foeCells : NULL;
    if (yc) { // the style's cards: a cell each, the foe's in red
        pd_cell(c, ix - 3, iy - 1, half + 6, CARD_H + 3, yc->line, yc->a);
        pd_cell(c, rx - 3, iy - 1, half + 6, CARD_H + 3, fc->line, fc->a);
    }
    if (you2) pair_card(c, d, ix, y, half, you, you2, "YOU");
    else side_card(c, d, ix, y, half, you, "YOU", "", false);
    if (!yc) separator(c, ix + half + gap, iy, CARD_H + 2, true);
    if (foe && foe2) pair_card(c, d, rx, y, half, foe, foe2, s->isTrainer ? "FOE" : "WILD");
    else if (foe) side_card(c, d, rx, y, half, foe, s->isTrainer ? "FOE" : "WILD", foeState, caught_species(d, s, foe->species));
    else pd_text(c, rx, y - 2, pd_tr("NO FOE"), PD_MUTED, PD_MUTED_SHADOW);
    y = iy + CARD_H + 4;
    if (!yc) separator(c, ix, y, iw, false);
    y += 4;
    int bottom = iy + ih;
    if (!yc) separator(c, ix + half + gap, y, bottom - y, true);
    int rowH = (bottom - y) / PD_NUM_MOVES;
    for (int i = 0; i < PD_NUM_MOVES; i++) {
        // The style's moves: a cell each, sharing their edges, rows by turn.
        if (yc) pd_cell(c, ix - 3, y + i * rowH - 2, half + 6, rowH + 1, yc->line, (i & 1) ? yc->b : yc->a);
        move_row(c, d, ix, y + i * rowH, half, rowH, you->moves[i], you->pp[i], foe, hints,
                 numbers && numbers->has[i] ? &numbers->range[i] : NULL, numbers && numbers->best == i, foe2);
    }
    // A double's foes take half the column each.
    const int split = foe2 ? (bottom - y) / 2 : bottom - y;
    if (hints && foe) matchups(c, d, foe, rx, y + 2, half, y + split - (foe2 ? 4 : 0));
    if (hints && foe2) matchups(c, d, foe2, rx, y + split + 2, half, bottom);
}

void ui_battle_tab(struct pd_ui* ui, struct pd_canvas* c, const struct pd_game* g, const struct pd_snapshot* s) {
    ui_game = g;
    const struct battle_data data = {g, ui->battleSource};
    const struct pd_battle_mon *youB = &s->battlers[PD_POS_PLAYER_LEFT], *youB2 = NULL, *foeB = &s->battlers[PD_POS_OPPONENT_LEFT],
                               *foeB2 = NULL;
    // A double battle: the Pokemon the game is asking about (or the one still standing) leads, the other beside it.
    if (s->isDouble) {
        const struct pd_battle_mon *yr = &s->battlers[2], *fr = &s->battlers[3];
        const bool yl = youB->species && youB->hp > 0, right = yr->species && yr->hp > 0;
        if (yl && right) {
            youB2 = s->asksRight ? youB : yr;
            if (s->asksRight) youB = yr;
        } else if (right) youB = yr;
        if (foeB->species && foeB->hp > 0 && fr->species && fr->hp > 0) foeB2 = fr;
        else if (fr->species && fr->hp > 0) foeB = fr;
    }
    if (!s->inBattle || !youB->species) {
        ui_notice(c, "NO BATTLE", "A battle opens this tab by itself,", "and its end takes you back.");
        return;
    }
    bool controls = ui_battle_controls_usable(ui, s);
    if (!ui_battle_info_on(ui)) {
        // BATTLE INFO off: the buttons, waiting between turns too, or - where there are none (a double battle) - a word
        // to use the game's own menu.
        if (ui_battle_input_on(ui, s)) ui_battle_controls(ui, c, g, s);
        else ui_notice(c, "BATTLE", "Use the game's own menu.", "");
        return;
    }
    // RUN picked: the controls stay up until the battle ends (no INFO flashing by on the way out).
    bool hold = ui->ranAway && ui_battle_input_on(ui, s);
    if (!ui->battlePane && ((controls && !ui->battleInfoOpen) || hold)) {
        ui_battle_controls(ui, c, g, s);
        return;
    }
    // The foe: the FOE TEAM's shown one, else the battler out.
    const char* foeState;
    const struct pd_mon* party = shown_foe(ui, s, &foeState);
    struct mon_view foeView, you = from_battler(youB);
    const struct mon_view* foe = NULL;
    if (party) {
        foeView = from_party(&data, party);
        foe = &foeView;
    } else if (foeB->species) {
        foeView = from_battler(foeB);
        foe = &foeView;
    }
    struct mon_view you2View, foe2View;
    if (youB2) you2View = from_battler(youB2);
    if (foeB2) foe2View = from_battler(foeB2);
    const bool pairShown = foeB2 && !party; // a tapped foe has the page to itself

    int x = MARGIN, w = c->w - 2 * MARGIN;
    int barY = c->h - MARGIN - BAR_H;
    int h = barY - 4 - CONTENT_Y;
    int f = pd_title_box(c, x, CONTENT_Y, w, h, PD_TITLE_FILL);
    int ix = x + f + 4, iy = CONTENT_Y + f + 2, iw = w - 2 * (f + 4), ih = h - 2 * (f + 2);
    bool hints = !ui->settings || !ui->settings->hideHints;
    if (ui->battlePane) suggestions(c, &data, s, foe, foeState, ix, iy, iw, ih);
    else if (ui->foeDetails) foe_details(c, &data, s, foe, foeState, party ? NULL : foeB, &you, ix, iy, iw, ih,
                                        !ui->foeIvsSetting || (ui->settings && ui->settings->showFoeIvs), hints);
    else {
        // Against one foe, with BATTLE HINTS on: each move's damage as a share of its HP, and the BEST one.
        struct move_numbers numbers;
        const bool worked = hints && foe && !pairShown;
        if (worked) work_numbers(&numbers, g, youB, foeB, party);
        info(c, &data, s, foe, foeState, &you, ix, iy, iw, ih, hints, worked ? &numbers : NULL, pairShown ? &foe2View : NULL,
             youB2 ? &you2View : NULL);
    }
    if (!ui->battlePane) {
        // FOE DETAILS' button, floating at the window's bottom right: the expand / shrink corners.
        const struct pd_mono* glyph = ui->foeDetails ? &PD_ICON_SHRINK : &PD_ICON_EXPAND;
        int bs = glyph->w + 10, bx = x + w - f - bs - 2, by = CONTENT_Y + h - f - bs - 2;
        ui_button(ui, c, bx, by, bs, bs, "", HIT_FOE_DETAILS);
        ui_mono(c, glyph, bx + (bs - glyph->w) / 2, by + (bs - glyph->h) / 2, 1, PD_TITLE_TEXT);
    }

    // The bar: the other pane's button, then the FOE TEAM.
    // One width for both, so the same spot flips back.
    const char* label = ui->battlePane ? "INFO" : "SUGGESTIONS";
    int bw = pd_text_width(pd_tr("SUGGESTIONS")) + 20;
    if (ui->battlePane) nav_button(ui, c, x, barY, bw, BAR_H, label, INFO_PURPLE, INFO_PURPLE_DARK, HIT_BATTLE_INFO);
    else nav_button(ui, c, x, barY, bw, BAR_H, label, SUGGEST_GOLD, SUGGEST_GOLD_DARK, HIT_BATTLE_SUGGEST);
    int right = x + w, strip = x + bw + 8;
    // UNDO TURN: the square after it, once a turn can be taken back (the app's UndoTurnButton).
    if (ui->undoTurns > 0) {
        ui_undo_button(ui, c, x + bw + 4, barY, BAR_H, true);
        strip += BAR_H + 4;
    }
    // Back to the controls, while there are any to go back to.
    if (controls) {
        right -= BAR_H + 2;
        nav_button(ui, c, right + 2, barY, BAR_H, BAR_H, NULL, 0x2892CB, 0x415971, HIT_BATTLE_CONTROLS);
    }
    foe_strip(ui, c, &data, s, strip, barY, right);
}

// The pick of ui_battle_tab's SUGGESTIONS, for the POKéMON pane: recommendedSwitch.
int ui_recommended_switch(const struct pd_snapshot* s) {
    const struct pd_battle_mon* b = &s->battlers[PD_POS_OPPONENT_LEFT];
    if (!b->species) return -1;
    struct mon_view foe = from_battler(b);
    struct pick picks[PD_PARTY_SIZE];
    const struct battle_data data = {ui_game, NULL};
    int n = rank(&data, s, &foe, picks);
    for (int i = 0; i < n; i++)
        if (!is_out(picks[i].mon, s)) return (int) (picks[i].mon - s->party);
    return -1;
}

int ui_out_slots(const struct pd_snapshot* s) {
    int bits = 0;
    for (int i = 0; i < s->partyCount; i++)
        if (is_out(&s->party[i], s)) bits |= 1 << i;
    return bits;
}

bool ui_battle_act(struct pd_ui* ui, int id) {
    if (id == HIT_BATTLE_SUGGEST || id == HIT_BATTLE_INFO) {
        ui->battlePane = id == HIT_BATTLE_SUGGEST;
        ui->battleInfoOpen = true;
        return true;
    }
    if (id == HIT_FOE_DETAILS) {
        ui->foeDetails = !ui->foeDetails;
        return true;
    }
    if (id == HIT_BATTLE_CONTROLS) {
        ui->battleInfoOpen = false;
        ui->battlePane = 0;
        return true;
    }
    if (id >= HIT_FOE_SLOT && id < HIT_FOE_SLOT + PD_PARTY_SIZE) {
        int i = id - HIT_FOE_SLOT;
        // Tapping the one shown goes back to following the battle.
        ui->foeSelected = i == ui->foeShown && ui->foeSelected >= 0 ? -1 : i;
        return true;
    }
    return false;
}

// --- HUD > LAYOUT's WINGS: the right wing in a battle (pd_wings.h) ---

// What hits the foe hard: WEAK, then the types doing 4x and 2x as the game's tags, on as many lines as [maxLines].
static int wing_weak(struct pd_canvas* c, const struct pd_game* g, int x, int y, int w, const struct mon_view* foe, int maxLines) {
    if (foe->type1 == PD_TYPE_NONE) return 0;
    const int n = pd_type_count(g), right = x + w, lineH = UI_TAG_H + 4;
    int cx = x + pd_text(c, x, y - 2, pd_tr("WEAK"), PD_VALUE, PD_VALUE_SHADOW) + 5, cy = y, lines = 1;
    bool any = false;
    for (int want = 400; want >= 200; want /= 2)
        for (int t = 0; t < n; t++) {
            const int pct = pd_type_multiplier_pct(g, t, foe->type1, foe->type2);
            if (want == 400 ? pct < 400 : (pct < 200 || pct >= 400)) continue;
            const char* name = pd_type_name(g, t);
            if (!name || !*name) continue;
            const int tw = ui_type_badge(NULL, 0, 0, t);
            if (cx + tw > right) {
                if (lines >= maxLines) continue;
                lines++;
                cy += lineH;
                cx = x + 8;
            }
            cx += ui_type_badge(c, cx, cy, t) + 3;
            any = true;
        }
    if (!any) pd_text(c, cx, y - 2, pd_tr("NOTHING"), PD_MUTED, PD_MUTED_SHADOW);
    return lines * lineH;
}

// A battler for a narrow wing (side_card wants ~130 pixels): the icon, its side's tag and name beside it; under them the
// level with the HP bar, then its types with the HP numbers. WING_CARD_H tall.
#define WING_CARD_H (PD_ICON + 4 + 2 * LINE)
static void wing_card(struct pd_canvas* c, const struct battle_data* d, int x, int y, int w, const struct mon_view* m,
                      const char* side, bool caught) {
    char buf[40];
    const bool foeSide = strcmp(side, "YOU") != 0;
    if (c->w < PD_WINGS_NARROW) { // the level and the bar beside the icon, the name a line of its own, the types
        icon(c, d, m->species, m->shiny, x, y, false);
        const int tx = x + PD_ICON + 4, right = x + w;
        snprintf(buf, sizeof(buf), "%d", m->level);
        const int lx = tx + pd_text(c, tx, y + 3, pd_tr("Lv"), PD_LABEL, PD_LABEL_SHADOW);
        pd_text(c, lx, y + 3, buf, PD_VALUE, PD_VALUE_SHADOW);
        ui_wing_bar(c, tx, y + 3 + LINE, right - tx, m->hp, m->maxHp);
        if (*pd_status_label(m->status)) ui_status_badge(c, tx, y + LINE + 10, m->status);
        else if (caught) ui_ball(c, right - 9, y + LINE + 12, true);
        int ty = y + PD_ICON + 3;
        pd_text_fit(c, x, ty, w, species_name(d, m->species, buf, sizeof(buf)), m->shiny ? SHINY_FRAME : PD_LABEL, PD_LABEL_SHADOW);
        ty += LINE + 2;
        pd_clip(c, x, ty, w, UI_TAG_H + 1);
        int at = x;
        if (m->type1 != PD_TYPE_NONE) at += ui_type_badge(c, at, ty, m->type1);
        if (m->type2 != PD_TYPE_NONE && m->type2 != m->type1) ui_type_badge(c, at, ty, m->type2);
        pd_unclip(c);
        return;
    }
    side = pd_tr(side);
    icon(c, d, m->species, m->shiny, x, y, false);
    const int tx = x + PD_ICON + 6, right = x + w;
    int sideW;
    if (pd_style) {
        const struct pd_cells* k = foeSide ? &pd_style->foeCells : &pd_style->cells;
        sideW = pd_text_width(side) + 6;
        pd_fill(c, tx - 1, y + 1, sideW, 14, k->head);
        pd_text(c, tx + 2, y, side, k->headText, k->headShadow);
    } else sideW = pd_text(c, tx, y, side, PD_VALUE, PD_VALUE_SHADOW);
    if (caught) ui_ball(c, tx + sideW + 3, y + 4, true); // caught before: the ball beside the side's tag
    const int starW = m->shiny ? pd_text_width("*") + 2 : 0;
    const int nameEnd = tx + pd_text_fit(c, tx, y + LINE + 1, right - tx - starW,
                                         species_name(d, m->species, buf, sizeof(buf)), PD_LABEL, PD_LABEL_SHADOW);
    if (m->shiny) pd_text(c, nameEnd + 2, y + LINE + 1, "*", SHINY_FRAME, PD_LABEL_SHADOW);
    int ty = y + PD_ICON + 4;
    char lv[12];
    snprintf(lv, sizeof(lv), "%d", m->level);
    int bx = x + pd_text(c, x, ty, pd_tr("Lv"), PD_LABEL, PD_LABEL_SHADOW);
    bx += pd_text(c, bx, ty, lv, PD_VALUE, PD_VALUE_SHADOW) + 4;
    const char* status = pd_status_label(m->status);
    if (*status) {
        ui_status_badge(c, bx, ty + 1, m->status);
        bx += pd_text_width(status) + 10;
    }
    if (right - bx - 18 >= 12) ui_hp_bar(c, bx, ty + 5, right - bx - 18, m->hp, m->maxHp);
    ty += LINE;
    char hp[16];
    snprintf(hp, sizeof(hp), "%d/%d", m->hp, m->maxHp);
    const int hpX = right - pd_text_width(hp);
    pd_text(c, hpX, ty, hp, PD_LABEL, PD_LABEL_SHADOW);
    const int tagY = ty + (pd_font_text_small() ? 2 : 3);
    pd_clip(c, x, tagY, hpX - 4 - x, UI_TAG_H + 1);
    int tx2 = x;
    if (m->type1 != PD_TYPE_NONE) tx2 += ui_type_badge(c, tx2, tagY, m->type1) + 2;
    if (m->type2 != PD_TYPE_NONE && m->type2 != m->type1) ui_type_badge(c, tx2, tagY, m->type2);
    pd_unclip(c);
}

// A move for a wing: its type's stripe, the name across the row, then its type, the verdict on the foe and the PP left.
static void wing_move(struct pd_canvas* c, const struct battle_data* d, int x, int y, int w, int h, int move, int pp,
                      const struct mon_view* foe) {
    char buf[40];
    if (!move) {
        pd_text(c, x + 8, pd_text_y(y, h), "-", PD_MUTED, PD_MUTED_SHADOW);
        return;
    }
    const int type = move_type(d, move);
    pd_round_rect(c, x, y + 2, 3, h - 4, 1, ui_type_color(type));
    const int tx = x + 7, right = x + w;
    const bool two = h >= 2 * LINE;
    const int ty = two ? y + (h - 2 * LINE) / 2 : pd_text_y(y, h) + 1;
    const uint32_t ink = pp == 0 ? PD_MUTED : PD_LABEL, inkShadow = pp == 0 ? PD_MUTED_SHADOW : PD_LABEL_SHADOW;
    char ppText[16];
    snprintf(ppText, sizeof(ppText), "%d", pp);
    if (!two) { // one line: the name, the PP at its right
        const int pw = pd_text_width(ppText);
        pd_text_fit(c, tx, ty, right - tx - pw - 4, move_name(d, move, buf, sizeof(buf)), ink, inkShadow);
        pd_text(c, right - pw, ty, ppText, PD_MUTED, PD_MUTED_SHADOW);
        return;
    }
    pd_text_fit(c, tx, ty, right - tx, move_name(d, move, buf, sizeof(buf)), ink, inkShadow);
    const int ly = ty + LINE + (pd_font_text_small() ? 1 : 0);
    // A narrow wing has the type in the stripe alone.
    const int tagY = pd_font_text_small() ? ly + 1 : ly + 3;
    int bx = c->w < PD_WINGS_NARROW ? tx : tx + ui_type_badge(c, tx, tagY, type) + 3;
    // The verdict as short as it goes (its multiplier), then the PP in what's left: "PP 13", else "13", else none.
    const int vw = move_verdict(c, d, 0, 0, 0, move, pp, foe, false);
    if (vw) move_verdict(c, d, bx, tagY, 0, move, pp, foe, true);
    const int after = bx + (vw ? vw + 4 : 0);
    char full[24];
    snprintf(full, sizeof(full), "PP %d", pp);
    const char* ppShown = after + pd_text_width(full) <= right ? full : after + pd_text_width(ppText) <= right ? ppText : NULL;
    if (ppShown) pd_text(c, right - pd_text_width(ppShown), ly, ppShown, PD_MUTED, PD_MUTED_SHADOW);
}

void pd_wings_battle(struct pd_canvas* c, const struct pd_game* g, const struct pd_snapshot* s, struct pd_wings_hits* hits) {
    ui_game = g;
    memset(c->px, 0, pd_area_pixels(c, c->w, c->h) * sizeof *c->px);
    const int f = pd_title_box(c, 0, 0, c->w, c->h, PD_TITLE_FILL);
    const int x = f + 4, w = c->w - 2 * (f + 4), bottom = c->h - f - 4;
    int y = f + 5;
    if (hits && hits->n < PD_WINGS_HITS) {
        hits->at[hits->n].x = hits->at[hits->n].y = 0;
        hits->at[hits->n].w = c->w;
        hits->at[hits->n].h = c->h;
        hits->at[hits->n].id = PD_WINGS_HIT_BATTLE;
        hits->n++;
    }
    const struct battle_data d = { g, NULL };
    const struct pd_battle_mon* fb = &s->battlers[PD_POS_OPPONENT_LEFT];
    const struct pd_battle_mon* yb = &s->battlers[PD_POS_PLAYER_LEFT];
    if (!fb->species) {
        pd_text_wrap(c, x, y, w, LINE, 3, pd_tr("Waiting for the battle."), PD_MUTED, PD_MUTED_SHADOW);
        return;
    }
    const struct mon_view foe = from_battler(fb);
    const bool wide = w >= 128; // room for the BATTLE tab's own card
    if (wide) side_card(c, &d, x, y + 2, w, &foe, s->isTrainer ? "FOE" : "WILD", NULL, caught_species(&d, s, fb->species));
    else wing_card(c, &d, x, y, w, &foe, s->isTrainer ? "FOE" : "WILD", caught_species(&d, s, fb->species));
    y += (wide ? CARD_H : WING_CARD_H) + 6;
    y += wing_weak(c, g, x, y, w, &foe, 2) + 2;
    if (yb->species) {
        pd_fill(c, x, y, w, 1, PD_DIVIDER);
        y += 5;
        const struct mon_view you = from_battler(yb);
        const bool tight = c->h < PD_WINGS_SHORT; // the 3DS: yours is in the party wing, the room goes to the moves
        if (wide) side_card(c, &d, x, y + 2, w, &you, "YOU", NULL, false);
        else if (!tight) wing_card(c, &d, x, y, w, &you, "YOU", false);
        if (wide || !tight) y += (wide ? CARD_H : WING_CARD_H) + 6;
        // The moves, as tall as the room under them leaves (two lines each where it can), SWITCH TO's room kept.
        struct pick picks[PD_PARTY_SIZE];
        const int n = rank(&d, s, &foe, picks);
        const struct pd_mon* better = n && !is_out(picks[0].mon, s) ? picks[0].mon : NULL;
        const int switchH = better && !tight ? LINE + 26 : 0;
        int rowH = (bottom - switchH - y) / PD_NUM_MOVES;
        if (rowH > 34) rowH = 34;
        if (rowH >= LINE + 2) {
            for (int i = 0; i < PD_NUM_MOVES; i++, y += rowH)
                wing_move(c, &d, x, y, w, rowH - 2, yb->moves[i], yb->pp[i], &foe);
            y += 4;
        }
        if (better && y + LINE + 26 <= bottom) {
            pd_fill(c, x, y, w, 1, PD_DIVIDER);
            y += 4;
            pd_text_fit(c, x, y, w, pd_tr("SWITCH TO"), PD_VALUE, PD_VALUE_SHADOW);
            y += LINE;
            char buf[40];
            pd_clip(c, x, y, PD_ICON, 22);
            draw_icon(&d, c, better->species, better->shiny, x, y - 8, false);
            pd_unclip(c);
            const char* name = better->nickname[0] ? better->nickname : species_name(&d, better->species, buf, sizeof(buf));
            pd_text_fit(c, x + PD_ICON + 2, pd_text_y(y, 22), w - PD_ICON - 2, name, PD_LABEL, PD_LABEL_SHADOW);
        }
    }
}

// --- HINTS ON GAME (GameMoveHints.kt) ---

bool pd_game_move_hints_game(const struct pd_game* g) {
    if (!g || g->kind != PD_GAME_GB || !g->cfg || !g->cfg->gb || g->cfg->gb->language == 'J' || g->blocked) return false;
    switch (g->guide) {
    case PD_GUIDE_GB_RED: case PD_GUIDE_GB_BLUE: case PD_GUIDE_GB_YELLOW:
    case PD_GUIDE_GB_GOLD: case PD_GUIDE_GB_SILVER: case PD_GUIDE_GB_CRYSTAL:
        return true;
    default: return false;
    }
}

// MoveSelectionScreen's box: the first move on tile row 13 from column 6, the right border at column 19.
#define HINT_ROW 13
#define HINT_NAME_COL 6
#define HINT_BORDER_COL 19
#define HINT_NAME_GAP 2   // game pixels clear after a move's name
#define HINT_BORDER_GAP 1 // and before the box's border

bool pd_game_move_hints(struct pd_canvas* c, const struct pd_game* g, const struct pd_snapshot* s, int left, int top, int sx256, int sy256) {
    if (!pd_game_move_hints_game(g) || !s->valid || !s->inBattle || sx256 <= 0 || sy256 <= 0) return false;
    const struct pd_battle_mon* you = &s->battlers[PD_POS_PLAYER_LEFT];
    const struct pd_battle_mon* foe = &s->battlers[PD_POS_OPPONENT_LEFT];
    if (!you->species || !foe->species || s->battlers[PD_POS_OPPONENT_LEFT + 2].species) return false;
    bool drew = false;
    const int rowH = 8 * sy256 / 256, right = left + (HINT_BORDER_COL * 8 - HINT_BORDER_GAP) * sx256 / 256;
    for (int i = 0; i < PD_NUM_MOVES; i++) {
        int move = you->moves[i];
        if (move <= 0 || you->pp[i] == 0 || pd_move_power(g, move) == 0) continue;
        int pct = pd_type_multiplier_pct(g, pd_move_type(g, move), foe->type1, foe->type2);
        uint32_t fill = verdict_color(pct);
        // The name as the game prints it: a letter a tile (UTF-8: a character a lead byte). Its paper after it is the room.
        char name[32];
        int letters = 0;
        for (const char* p = pd_move_name(g, move, name, sizeof name); p && *p; p++) letters += ((unsigned char) *p & 0xC0) != 0x80;
        int x = left + ((HINT_NAME_COL + letters) * 8 + HINT_NAME_GAP) * sx256 / 256, room = right - x;
        if (room <= 0) continue;
        int rowTop = top + (HINT_ROW + i) * 8 * sy256 / 256;
        const char* text = multiplier(pct);
        int w = ui_game_tag(NULL, 0, 0, text, 0, 0, 0);
        if (w <= room && UI_TAG_H <= rowH + 1) {
            ui_game_tag(c, right - w, rowTop + (rowH - UI_TAG_H) / 2, text, fill, 0xFFFFFF, 0);
        } else {
            // A dot in the verdict's colour, half a row, its corners cut.
            int d = rowH / 2 < 3 ? 3 : rowH / 2;
            if (d > room) continue;
            int dx = right - d, dy = rowTop + (rowH - d) / 2;
            pd_fill(c, dx + 1, dy, d - 2, d, fill);
            pd_fill(c, dx, dy + 1, d, d - 2, fill);
        }
        drew = true;
    }
    return drew;
}
