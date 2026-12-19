// GUIDE: HERE (the area: TO DO, wild POKéMON, people, items), BOSS (the
// next bosses' teams) and the hand-written TIPS / WHERE IS / STUCK? pages -
// the app's GuideScreen. Hint first: a tap shows the hint, the next the
// answer; one entry open at a time. The first visit per game shows the app's
// "written with AI" notice.
#include <ctype.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <strings.h>

#include "pd_dex.h"
#include "pd_tr.h"
#include "pd_gb_world.h"
#include "pd_guide.h"
#include "pd_randomized.h"
#include "pd_tables.h"
#include "pd_ui_internal.h"

#define CHIP_H 22
#define ROW pd_list_row(18)
#define LINE pd_lh(16)
#define MAX_ENTRIES 160
#define MAX_SECTIONS 48
#define MAX_PAGES 8
#define MAX_BOSSES_SHOWN 4

// --- the page being shown, rebuilt every draw ---

struct view_entry {
    char title[48], detail[32];
    const char* hint;   // NULL = none
    const char* answer; // "" = nothing to reveal
    char hintBuf[96], answerBuf[220];
    bool owned;
    bool wild, toggle; // a wild POKéMON of HERE; NOT CAUGHT's own row (wild_filter)
    int pinSpecies, pinMethod; // WILD PIN: the row's PIN pins this species on this method (pinSpecies 0: no PIN)
    int spoilSpecies; // SPOILERS on HIDE: the row names this unseen species once open to its answer, and it stays shown
    int revealSteps; // cached when an adapter owns the hint and answer text
};

struct view_section {
    char heading[56], note[160];
    int first, count;
};

enum page_kind { PAGE_HERE, PAGE_BOSS, PAGE_STATIC, PAGE_WHERE };
struct page_ref {
    enum page_kind kind;
    int index; // the guide's page, for PAGE_STATIC
    const char* label;
};

static struct view_entry entries[MAX_ENTRIES];
static struct view_section sections[MAX_SECTIONS];
static int entryCount, sectionCount;
static struct page_ref pages[MAX_PAGES];
static int pageCount;


static struct view_section* add_section(const char* heading, const char* note) {
    if (sectionCount >= MAX_SECTIONS) return NULL;
    struct view_section* v = &sections[sectionCount++];
    snprintf(v->heading, sizeof(v->heading), "%s", heading ? heading : "");
    snprintf(v->note, sizeof(v->note), "%s", note ? note : "");
    v->first = entryCount;
    v->count = 0;
    return v;
}

static struct view_entry* add_entry(void) {
    if (entryCount >= MAX_ENTRIES || !sectionCount) return NULL;
    struct view_entry* e = &entries[entryCount++];
    memset(e, 0, sizeof(*e));
    e->answer = "";
    sections[sectionCount - 1].count++;
    return e;
}

static int steps(const struct view_entry* e) {
    return !e->answer ? e->revealSteps : !*e->answer ? 0 : e->hint ? 2 : 1;
}

// The pages sit in a column (GuideScreen's): room for their whole names.
// Their titles come from the generated guides; named here so gen_tr.py keeps their translations.
static const char* page_label(const char* title) {
    static const char* const TITLES[] = { "TIPS", "WHERE IS", "STUCK?" };
    (void) TITLES;
    return title;
}

// An HM by its name in the game's language: HM01, CS01 (French), VM01 (German), MN01 (Italian), MO01 (Spanish).
static bool is_hm(const char* name) {
    static const char* const WORDS[] = { "HM", "CS", "VM", "MN", "MO" };
    for (int i = 0; i < 5; i++) {
        if (strncasecmp(name, WORDS[i], 2)) continue;
        const char* p = name + 2;
        if (*p == ' ') p++;
        if (isdigit((unsigned char) *p)) return true;
    }
    return false;
}

static void build_pages(const struct pd_game* g, const struct pd_snapshot* s, const struct pd_guide* gd) {
    pageCount = 0;
    int areaCount;
    pd_areas_for(g, &areaCount);
    bool rom = pd_guide_rom_ok(g);
    // a Game Boy game: HERE where its wild tables and area data are generated (Gen 1)
    if ((areaCount || rom) && (!g->cfg->gb || areaCount || pd_gbw_for(g))) pages[pageCount++] = (struct page_ref) { PAGE_HERE, 0, "HERE" };
    if (rom && s->flagsOk && (gd->bossCount || pd_gbw_boss_count(g))) pages[pageCount++] = (struct page_ref) { PAGE_BOSS, 0, "NEXT BOSS" };
    bool whereIs = false;
    for (int i = 0; i < gd->pageCount && pageCount < MAX_PAGES; i++) {
        pages[pageCount++] = (struct page_ref) { PAGE_STATIC, i, page_label(gd->pages[i].title) };
        whereIs |= !strcmp(gd->pages[i].title, "WHERE IS");
    }
    // No hand-written WHERE IS (the ROM hacks): one built from the area data, as the app's GuideScreen does.
    if (!whereIs && areaCount && pageCount < MAX_PAGES) pages[pageCount++] = (struct page_ref) { PAGE_WHERE, 0, "WHERE IS" };
}

// --- the pages ---

static void static_entry(const struct pd_game* g, const struct pd_snapshot* s, const struct pd_guide_entry* src) {
    struct view_entry* e = add_entry();
    if (!e) return;
    snprintf(e->title, sizeof(e->title), "%s", src->title);
    e->hint = src->hint;
    e->answer = src->answer;
    e->owned = pd_guide_has(g, s, src);
}

// Guide.kt's Randomized: whether a line marked so holds on this game (the app's shownPages).
static bool shows(const struct pd_game* g, uint8_t randomized) {
    return randomized == 0 || (randomized == 2) == (g->randomized != NULL);
}

static void build_static(const struct pd_game* g, const struct pd_snapshot* s, const struct pd_guide_page* p) {
    for (int i = 0; i < p->count; i++) {
        const struct pd_guide_section* sec = &p->sections[i];
        if (!shows(g, sec->randomized)) continue;
        add_section(sec->heading, sec->note);
        for (int k = 0; k < sec->count; k++)
            if (shows(g, sec->entries[k].randomized)) static_entry(g, s, &sec->entries[k]);
        if (!sections[sectionCount - 1].count) sectionCount--;
    }
}

// The save's Pokédex mark; with SPOILERS on HIDE also what the companion read or the player showed (pd_spoilers.h).
static bool seen_species(const struct pd_game* g, const struct pd_snapshot* s, int species) {
    return pd_spoil_seen(g, s, species);
}

static bool caught_species(const struct pd_game* g, const struct pd_snapshot* s, int species) {
    int nat = pd_dex_national(g, species);
    return nat && pd_dex_caught(s, nat);
}

// "around PALLET TOWN" or "in the GYM".
static void where_text(const struct pd_area_thing* t, const char* place, char* out, size_t len) {
    if (t->where && *t->where) {
        snprintf(out, len, pd_tr("in the %s"), t->where);
    } else {
        if (*place) snprintf(out, len, pd_tr("around %s"), place);
        else snprintf(out, len, "%s", pd_tr("nearby"));  // a hack's map sections have no names here
    }
}

static void area_entry(const struct pd_game* g, const struct pd_snapshot* s, const struct pd_area_thing* t,
                       const char* place) {
    struct view_entry* e = add_entry();
    if (!e) return;
    char at[64], name[40], buf[40];
    where_text(t, place, at, sizeof(at));
    e->owned = pd_area_done(g, s, t);
    switch (t->kind) {
    case PD_AREA_MON:
        if (pd_spoil_hides(g, s, t->id)) { // SPOILERS: where first, the POKéMON last (a tap each)
            snprintf(e->title, sizeof(e->title), "???");
            snprintf(e->hintBuf, sizeof(e->hintBuf), pd_tr("Someone %s gives you this POKéMON."), at);
            e->hint = e->hintBuf;
            snprintf(e->answerBuf, sizeof(e->answerBuf), "%s", pd_species_name(g, t->id, name, sizeof(name)));
            e->spoilSpecies = t->id;
            break;
        }
        snprintf(e->title, sizeof(e->title), "%s", pd_species_name(g, t->id, name, sizeof(name)));
        snprintf(e->answerBuf, sizeof(e->answerBuf), pd_tr("Someone %s gives you this POKéMON."), at);
        break;
    case PD_AREA_EGG:
        snprintf(e->title, sizeof(e->title), "%s", pd_tr("AN EGG"));
        snprintf(e->answerBuf, sizeof(e->answerBuf), pd_tr("Someone %s gives you an EGG: %s."), at,
                 pd_species_name(g, t->id, name, sizeof(name)));
        if (pd_spoil_hides(g, s, t->id)) e->spoilSpecies = t->id;
        break;
    case PD_AREA_TRADE:
        if (pd_spoil_hides(g, s, t->id)) {
            snprintf(e->title, sizeof(e->title), pd_tr("TRADE FOR %s"), "???");
            snprintf(e->hintBuf, sizeof(e->hintBuf), pd_tr("Someone %s trades it for your %s."), at,
                     pd_species_name(g, t->wants, buf, sizeof(buf)));
            e->hint = e->hintBuf;
            snprintf(e->answerBuf, sizeof(e->answerBuf), "%s", pd_species_name(g, t->id, name, sizeof(name)));
            e->spoilSpecies = t->id;
            break;
        }
        snprintf(e->title, sizeof(e->title), pd_tr("TRADE FOR %s"), pd_species_name(g, t->id, name, sizeof(name)));
        snprintf(e->answerBuf, sizeof(e->answerBuf), pd_tr("Someone %s trades it for your %s."), at,
                 pd_species_name(g, t->wants, buf, sizeof(buf)));
        break;
    case PD_AREA_HIDDEN:
        if (!e->owned) {
            snprintf(e->title, sizeof(e->title), "%s", pd_tr("HIDDEN ITEM"));
            snprintf(e->hintBuf, sizeof(e->hintBuf), pd_tr("Buried %s."), at);
            e->hint = e->hintBuf;
            snprintf(e->answerBuf, sizeof(e->answerBuf), "%s", pd_item_name(g, t->id));
            break;
        }
        // Found: named like any item.
        // fall through
    default: {
        const char* item = pd_item_name(g, t->id);
        if (t->qty > 1) {
            snprintf(e->title, sizeof(e->title), "%s x%d", item, t->qty);
        } else {
            snprintf(e->title, sizeof(e->title), "%s", item);
        }
        if (t->kind == PD_AREA_ITEM || t->kind == PD_AREA_HIDDEN) {
            snprintf(e->answerBuf, sizeof(e->answerBuf), pd_tr("Lying %s."), at);
        } else {
            snprintf(e->answerBuf, sizeof(e->answerBuf), pd_tr("Someone %s gives it to you."), at);
        }
        break;
    }
    }
    if (!e->answer[0]) e->answer = e->answerBuf;
}

static void build_here(const struct pd_ui* ui, const struct pd_game* g, const struct pd_snapshot* s, const struct pd_guide* gd) {
    const char* place = pd_mapsec_name(g, s->mapsec);
    char key[64];
    pd_area_key(place, key, sizeof(key));
    struct view_section* intro = add_section(*place ? place : "THIS MAP", NULL);
    int before = entryCount;

    // TO DO: the hand-written entries tagged with this area (not TIPS).
    add_section("TO DO", NULL);
    for (int p = 0; p < gd->pageCount; p++) {
        if (!strcmp(gd->pages[p].title, "TIPS")) continue;
        for (int i = 0; i < gd->pages[p].count; i++) {
            const struct pd_guide_section* sec = &gd->pages[p].sections[i];
            if (!shows(g, sec->randomized)) continue;
            for (int k = 0; k < sec->count; k++) {
                if (!pd_entry_in_area(&sec->entries[k], key) || !shows(g, sec->entries[k].randomized)) continue;
                bool dup = false;
                for (int e = sections[sectionCount - 1].first; e < entryCount && !dup; e++) {
                    dup = !strcmp(entries[e].title, sec->entries[k].title);
                }
                if (!dup) static_entry(g, s, &sec->entries[k]);
            }
        }
    }
    if (!sections[sectionCount - 1].count) sectionCount--;

    // The wild POKéMON: unseen ones stay "???" until revealed.
    static struct pd_wild_set wild;
    bool hasWild = pd_wild_here(g, s, &wild), pinReason = false;
    for (int m = 0; hasWild && m < PD_WILD_METHODS; m++) {
        if (!wild.count[m]) continue;
        // Polished Crystal's grass lists follow the clock: the first says which one it is.
        const int pin = ui->wildPinOffered ? pd_wild_pin_method(m) : -1;
        // WILD PIN greyed: why, once, under the first heading with a PIN (the app's wildPinReason).
        const char* note = m == 0 ? pd_gbw_clock(g, s) : NULL;
        if (pin >= 0 && ui->wildPinBlocked && !pinReason) note = ui->wildPinBlocked, pinReason = true;
        add_section(pd_wild_method_name(m), note);
        for (int i = 0; i < wild.count[m]; i++) {
            const struct pd_wild* w = &wild.mons[m][i];
            struct view_entry* e = add_entry();
            if (!e) break;
            char name[40];
            pd_species_name(g, w->species, name, sizeof(name));
            if (w->minLv == w->maxLv) {
                snprintf(e->detail, sizeof(e->detail), "LV%d  %d%%", w->minLv, w->pct);
            } else {
                snprintf(e->detail, sizeof(e->detail), "LV%d-%d  %d%%", w->minLv, w->maxLv, w->pct);
            }
            e->owned = caught_species(g, s, w->species);
            e->wild = true;
            if (pin >= 0) e->pinSpecies = w->species, e->pinMethod = pin;
            if (seen_species(g, s, w->species)) {
                snprintf(e->title, sizeof(e->title), "%s", name);
            } else {
                snprintf(e->title, sizeof(e->title), "???");
                snprintf(e->answerBuf, sizeof(e->answerBuf), "%s", name);
                e->answer = e->answerBuf;
                if (pd_spoil_hiding()) e->spoilSpecies = w->species;
            }
        }
    }

    // PEOPLE and ITEMS of this area, what's done last.
    int n;
    const struct pd_area_thing* things = pd_areas_for(g, &n);
    for (int group = 0; group < 2; group++) {
        bool people = group == 0;
        add_section(people ? "PEOPLE" : "ITEMS", people ? "Some want something done first." : NULL);
        for (int pass = 0; pass < 2; pass++) {
            for (int i = 0; i < n; i++) {
                struct pd_area_thing view;
                const struct pd_area_thing* t = pd_randomized_area(g, &things[i], &view); // as a randomized ROM has it
                if (!t) continue;
                bool isItem = t->kind == PD_AREA_ITEM || t->kind == PD_AREA_HIDDEN;
                if (!pd_area_here(g, s, t) || isItem == people) continue;
                if (pd_area_done(g, s, t) != (pass == 1)) continue;
                area_entry(g, s, t, place);
            }
        }
        if (!sections[sectionCount - 1].count) sectionCount--;
    }

    if (intro) {
        snprintf(intro->note, sizeof(intro->note), "%s",
                 entryCount == before ? "Nothing listed for this area." : "Its buildings included. A ball = done.");
    }
}

// NOT CAUGHT (the HUD's WILD POKéMON window in the app): a row over the wild POKéMON that leaves the ones not caught yet
// alone, kept (settings.wildUncaught). Run once the page is built.
static void move_entry(int to, int from) {
    if (to == from) return;
    struct view_entry *d = &entries[to], *s = &entries[from];
    const bool hint = s->hint == s->hintBuf, answer = s->answer == s->answerBuf;
    *d = *s;
    if (hint) d->hint = d->hintBuf;
    if (answer) d->answer = d->answerBuf;
}

static void wild_filter(const struct pd_ui* ui) {
    int first = -1;
    for (int i = 0; i < sectionCount && first < 0; i++)
        if (sections[i].count && entries[sections[i].first].wild) first = i;
    if (first < 0 || sectionCount >= MAX_SECTIONS || entryCount >= MAX_ENTRIES) return;
    const bool only = ui->settings->wildUncaught;
    const int at = sections[first].first;
    for (int i = entryCount; i > at; i--) move_entry(i, i - 1);
    entryCount++;
    memset(&entries[at], 0, sizeof entries[at]);
    snprintf(entries[at].title, sizeof entries[at].title, "%s", pd_tr("NOT CAUGHT"));
    snprintf(entries[at].detail, sizeof entries[at].detail, "%s", pd_tr(only ? "ON" : "OFF"));
    entries[at].answer = "";
    entries[at].toggle = true;
    memmove(&sections[first + 1], &sections[first], (size_t) (sectionCount - first) * sizeof *sections);
    sectionCount++;
    struct view_section* head = &sections[first];
    snprintf(head->heading, sizeof head->heading, "WILD POKéMON");
    *head->note = 0;
    head->count = 1;
    for (int i = first + 1; i < sectionCount; i++) sections[i].first++;
    if (!only) return;
    int e = at + 1, kept = first + 1, left = 0;
    for (int i = first + 1; i < sectionCount; i++) {
        struct view_section sec = sections[i];
        const bool wild = sec.count && entries[sec.first].wild;
        const int begin = e;
        for (int k = sec.first; k < sec.first + sec.count; k++)
            if (!entries[k].wild || !entries[k].owned) move_entry(e++, k);
        sec.first = begin;
        sec.count = e - begin;
        if (wild) left += sec.count;
        if (!wild || sec.count) sections[kept++] = sec;
    }
    sectionCount = kept;
    entryCount = e;
    if (!left) snprintf(head->note, sizeof head->note, "You've caught every POKéMON here.");
}

// WHERE IS from the area data (GuideAreas.kt generatedWhereIs): every HM, key item and gift POKéMON someone hands
// out, the area it's in as the hint and where in it as the answer; each named once (its first area), by name.
static int by_title(const void* a, const void* b) {
    return strcmp(((const struct view_entry*) a)->title, ((const struct view_entry*) b)->title);
}

static void build_where(const struct pd_game* g, const struct pd_snapshot* s) {
    int n;
    const struct pd_area_thing* things = pd_areas_for(g, &n);
    static const char* const HEADINGS[3] = { "HMs", "KEY ITEMS", "GIFT POKéMON" };
    for (int sec = 0; sec < 3; sec++) {
        add_section(HEADINGS[sec], NULL);
        int first = entryCount;
        for (int i = 0; i < n; i++) {
            struct pd_area_thing view;
            const struct pd_area_thing* t = pd_randomized_area(g, &things[i], &view);
            if (!t) continue;
            bool gift = t->kind == PD_AREA_GIFT || t->kind == PD_AREA_KEY, mon = t->kind == PD_AREA_MON || t->kind == PD_AREA_EGG;
            char name[48], sp[40];
            if (mon) {
                if (sec != 2) continue;
                snprintf(name, sizeof(name), "%s%s", pd_species_name(g, t->id, sp, sizeof(sp)),
                         t->kind == PD_AREA_EGG ? pd_tr(" (egg)") : "");
            } else {
                if (!gift && t->kind != PD_AREA_ITEM) continue;
                const char* item = pd_item_name(g, t->id);
                bool hm = is_hm(item);
                if (sec == 2 || (sec == 0 && !hm) || (sec == 1 && (hm || t->kind != PD_AREA_KEY))) continue;
                snprintf(name, sizeof(name), "%s", item);
            }
            if (!name[0] || name[0] == '#' || !strncmp(name, "Item#", 5)) continue;  // no name to show
            bool dup = false;
            for (int k = first; k < entryCount && !dup; k++) dup = !strcmp(entries[k].title, name);
            if (dup) continue;
            struct view_entry* e = add_entry();
            if (!e) break;
            const char* area = pd_mapsec_name(g, t->mapsec);
            snprintf(e->title, sizeof(e->title), "%s", name);
            if (!area[0]) {  // a hack's map sections have no names here: say only what the data knows
                if (t->where[0]) snprintf(e->answerBuf, sizeof(e->answerBuf),
                                      pd_tr(t->kind == PD_AREA_ITEM ? "Lying in the %s." : "Someone in the %s."), t->where);
                else snprintf(e->answerBuf, sizeof(e->answerBuf), "%s", pd_tr(t->kind == PD_AREA_ITEM ? "Lying around." : "Someone has it."));
            } else {
                snprintf(e->hintBuf, sizeof(e->hintBuf), pd_tr("In %s."), area);
                e->hint = e->hintBuf;
                if (t->kind == PD_AREA_ITEM)
                    snprintf(e->answerBuf, sizeof(e->answerBuf), pd_tr(t->where[0] ? "Lying in the %s (%s)." : "Lying around %s."),
                             t->where[0] ? t->where : area, area);
                else
                    snprintf(e->answerBuf, sizeof(e->answerBuf), pd_tr(t->where[0] ? "Someone in the %s (%s)." : "Someone around %s."),
                             t->where[0] ? t->where : area, area);
            }
            e->answer = e->answerBuf;
            e->owned = pd_area_done(g, s, t);
        }
        qsort(entries + first, (size_t) (entryCount - first), sizeof(*entries), by_title);
        // These rows own their text buffers. Sorting moves the buffers with the rows.
        for (int i = first; i < entryCount; i++) {
            entries[i].hint = *entries[i].hintBuf ? entries[i].hintBuf : NULL;
            entries[i].answer = entries[i].answerBuf;
        }
        if (!sections[sectionCount - 1].count) sectionCount--;
    }
}

void pd_ui_guide_boss_note(char* note, size_t size, const char* place, int count, int ace, int best) {
    snprintf(note, size, pd_tr("%.40s · %d POKéMON · UP TO LV%d · YOUR BEST LV%d"), place, count, ace, best);
}

// A boss team's members, one entry each: level, then types as the hint, then species, moves and item as the answer.
static void team_entries(const struct pd_game* g, const struct pd_team_mon* team, int n) {
    for (int i = 0; i < n; i++) {
        struct view_entry* e = add_entry();
        if (!e) break;
        snprintf(e->title, sizeof(e->title), pd_tr("POKéMON %d"), i + 1);
        snprintf(e->detail, sizeof(e->detail), "LV%d", team[i].level);
        int t1, t2;
        pd_species_types(g, team[i].species, &t1, &t2);
        if (t1 == 255) {  // no base stats to read (a Game Boy game): no types line
        } else if (t2 != t1 && t2 != PD_TYPE_NONE) {
            snprintf(e->hintBuf, sizeof(e->hintBuf), "%s / %s", pd_type_name(g, t1), pd_type_name(g, t2));
            e->hint = e->hintBuf;
        } else {
            snprintf(e->hintBuf, sizeof(e->hintBuf), "%s", pd_type_name(g, t1));
            e->hint = e->hintBuf;
        }
        char name[40], move[32];
        int len = snprintf(e->answerBuf, sizeof(e->answerBuf), "%s:",
                           pd_species_name(g, team[i].species, name, sizeof(name)));
        bool first = true;
        for (int k = 0; k < 4 && len < (int) sizeof(e->answerBuf); k++) {
            if (!team[i].moves[k]) continue;
            len += snprintf(e->answerBuf + len, sizeof(e->answerBuf) - (size_t) len, "%s %s", first ? "" : ",",
                            pd_move_name(g, team[i].moves[k], move, sizeof(move)));
            first = false;
        }
        if (team[i].item && len < (int) sizeof(e->answerBuf)) {
            snprintf(e->answerBuf + len, sizeof(e->answerBuf) - (size_t) len, pd_tr(". HOLDS %s"),
                     pd_item_name(g, team[i].item));
        }
        e->answer = e->answerBuf;
    }
}

// A whole team under its heading (NEXT: on the first), the note saying where, how many and how strong.
static void team_section(const struct pd_game* g, const char* title, const char* where, bool first, int best,
                         const struct pd_team_mon* team, int n) {
    int ace = 0;
    for (int i = 0; i < n; i++) ace = team[i].level > ace ? team[i].level : ace;
    char heading[56], note[160];
    snprintf(heading, sizeof(heading), first ? "NEXT: %s" : "%s", title);
    pd_ui_guide_boss_note(note, sizeof note, where, n, ace, best);
    add_section(heading, note);
    team_entries(g, team, n);
}

// A Game Boy world's bosses (Polished Crystal): what's ahead in the game's order; the champion's teams side by side until the
// save picks one.
// SPOILERS on HIDE: NEXT BOSS shows the next one, the rest a count (the app's STILL AHEAD).
static int bosses_shown(void) { return pd_spoil_hiding() ? 1 : MAX_BOSSES_SHOWN; }
static void still_ahead(int later) {
    if (!pd_spoil_hiding() || later <= 0) return;
    char note[96];
    snprintf(note, sizeof note, pd_tr("%d more bosses after this one."), later);
    add_section("STILL AHEAD", note);
}

static void build_world_bosses(const struct pd_game* g, const struct pd_snapshot* s, int best) {
    int shown = 0, later = 0;
    for (int b = 0; b < pd_gbw_boss_count(g); b++) {
        const struct pd_gbw_boss* boss = pd_gbw_boss_at(g, b);
        if (pd_gbw_boss_done(s, boss)) continue;
        if (shown >= bosses_shown()) {
            later++;
            continue;
        }
        int teams = pd_gbw_boss_teams(s, boss);
        for (int k = 0; k < teams; k++) {
            struct pd_team_mon team[PD_TEAM_MAX];
            int n = pd_gbw_boss_team(g, s, boss, k, team);
            char where[72], name[40];
            int top = 0;
            for (int i = 1; i < n; i++) top = team[i].level > team[top].level ? i : top;
            // The heading is long enough as it is: what tells the teams apart goes first under it.
            if (teams > 1) snprintf(where, sizeof(where), pd_tr("WITH %s · %s"), pd_species_name(g, team[top].species, name, sizeof(name)), boss->where);
            else snprintf(where, sizeof(where), "%s", boss->where);
            team_section(g, boss->title, where, !shown, best, team, n);
            shown++;
        }
    }
    if (!shown) add_section("ALL DONE", "Every boss is beaten.");
    still_ahead(later);
}

static void build_bosses(const struct pd_game* g, const struct pd_snapshot* s, const struct pd_guide* gd) {
    int best = 0;
    for (int i = 0; i < s->partyCount; i++) {
        if (!s->party[i].egg && s->party[i].level > best) best = s->party[i].level;
    }
    if (pd_gbw_boss_count(g)) {
        build_world_bosses(g, s, best);
        return;
    }
    int shown = 0, later = 0;
    int order[256];
    int count = pd_boss_order(gd, s, order, 256);
    for (int oi = 0; oi < count; oi++) {
        const struct pd_boss* boss = &gd->bosses[order[oi]];
        if (pd_boss_done(boss, s)) continue;
        if (shown >= bosses_shown()) {
            later++;
            continue;
        }
        const struct pd_variant* variants = pd_boss_variants(gd, boss, s);
        if (boss->kind == PD_BOSS_TEAMVAR) {  // Gen 1's champion: the save's team byte picks one, else every team shows
            for (const uint16_t* p = boss->alts; p && p[0]; p += 2)
                if (p[0] == pd_var(s, 0x4000)) variants = NULL;
        }
        int nv = 1;
        while (variants && variants[nv].label) nv++;
        for (int vi = 0; vi < nv; vi++) {
        const struct pd_variant* var = variants ? &variants[vi] : NULL;
        struct pd_team_mon team[PD_TEAM_MAX];
        int n = pd_trainer_team(g, var ? (int) var->trainer : pd_boss_trainer(gd, boss, s), team);
        int ace = 0, aceSpecies = 0;
        for (int i = 0; i < n; i++) {
            if (team[i].level > ace) { ace = team[i].level; aceSpecies = team[i].species; }
        }
        char heading[56], note[160];
        snprintf(heading, sizeof(heading), shown || vi ? "%s" : pd_tr("NEXT: %s"), boss->title);
        if (var) {
            size_t hl = strlen(heading);
            char with[40];
            if (var->label[0]) snprintf(heading + hl, sizeof(heading) - hl, " (%s)", var->label);
            else snprintf(heading + hl, sizeof(heading) - hl, pd_tr(" (WITH %s)"), pd_species_name(g, aceSpecies, with, sizeof(with)));
        }
        pd_ui_guide_boss_note(note, sizeof note, boss->where, n, ace, best);
        add_section(heading, note);
        team_entries(g, team, n);
        }
        shown++;
    }
    if (!shown) add_section("ALL BEATEN", "Every gym leader and the League are beaten.");
    still_ahead(later);
}


// --- drawing ---

// A section's note under its heading: its lines, and a little room before the rows under it.
enum { NOTE_GAP = 3 };
static int note_height(const struct view_section* sec, int w) {
    if (!*sec->note) return 0;
    return LINE * pd_text_wrap(NULL, 0, 0, w, LINE, 3, pd_tr(sec->note), 0, 0) + (sec->count ? NOTE_GAP : 0);
}

static int draw_hint(struct pd_canvas* c, int x, int y, int w, const char* text) {
    char hint[260];
    snprintf(hint, sizeof hint, pd_tr("HINT: %s"), text);
    return pd_text_wrap(c, x, y, w, LINE, 4, hint, PD_MUTED, PD_MUTED_SHADOW);
}

static void guide_focus(struct pd_canvas* c, int x, int y, int w, int h) {
    const uint32_t color = 0xff7331;
    pd_fill(c, x, y, w, 2, color);
    pd_fill(c, x, y + h - 2, w, 2, color);
    pd_fill(c, x, y, 2, h, color);
    pd_fill(c, x + w - 2, y, 2, h, color);
}

static int entry_height(const struct pd_ui* ui, int i, int w) {
    int h = ROW;
    if (ui->guideOpen != i) return h;
    const struct view_entry* e = &entries[i];
    if (ui->guideLevel >= 1 && e->hint) h += LINE * draw_hint(NULL, 0, 0, w, e->hint);
    if (ui->guideLevel >= steps(e)) h += LINE * pd_text_wrap(NULL, 0, 0, w, LINE, 6, e->answer, 0, 0);
    return h + (h > ROW ? 4 : 0);
}

// WILD PIN's PIN on a HERE row (WildPinButton): PIN, or UNPIN while it's the one pinned; greyed while the host says why
// not. Right-aligned at [right]. Only its visible part takes taps.
static bool pinned_row(const struct pd_ui* ui, const struct view_entry* e) {
    return ui->pinnedSpecies && e->pinSpecies == ui->pinnedSpecies && e->pinMethod == ui->pinnedMethod;
}

static int pin_width(const struct pd_ui* ui, const struct view_entry* e) {
    return pd_text_width(pd_tr(pinned_row(ui, e) ? "UNPIN" : "PIN")) + 12;
}

static void pin_button(struct pd_ui* ui, struct pd_canvas* c, int i, int right, int by, int bh, int listY, int listH) {
    const struct view_entry* e = &entries[i];
    const char* label = pinned_row(ui, e) ? "UNPIN" : "PIN";
    const int bw = pin_width(ui, e), bx = right - bw;
    const bool enabled = !ui->wildPinBlocked;
    const uint32_t* before = enabled ? NULL : ui_save_rect(c, bx, by, bw, bh);
    const int id = enabled ? HIT_GUIDE_PIN + i : HIT_GUIDE_PIN_OFF, hits = ui->hitCount;
    ui_button(ui, c, bx, by, bw, bh, label, id);
    if (before) ui_fade_rect(c, before, bx, by, bw, bh, 115);
    if (ui->hitCount > hits) {
        // In the list: a drag from it scrolls, and only the part that shows takes taps.
        struct pd_hit* hit = &ui->hits[ui->hitCount - 1];
        const int top = by < listY ? listY : by, bottom = by + bh > listY + listH ? listY + listH : by + bh;
        hit->scroll = true;
        hit->y = top;
        hit->h = bottom > top ? bottom - top : 0;
    }
}

static void draw_list(struct pd_ui* ui, struct pd_canvas* c, int x, int y, int w, int h, bool follow) {
    const int focus = ui->guideController ? ui->guideRowFocus : ui->focusId - HIT_GUIDE_ROW;
    int total = 0, focusTop = -1, focusH = 0;
    for (int si = 0; si < sectionCount; si++) {
        total += ROW + note_height(&sections[si], w - 12);
        for (int i = sections[si].first; i < sections[si].first + sections[si].count; i++) {
            int eh = entry_height(ui, i, w - 30);
            if (focus == i) focusTop = total, focusH = eh;
            total += eh;
        }
        total += 4;
    }
    // The entry a host's D-pad cursor moves onto comes wholly into view (one taller than the window: from its top).
    static int seenFocus = -1;
    if (focusTop >= 0 && (follow || (!ui->guideController && ui->focusId != seenFocus)))
        ui->guideScroll = ui_scroll_to(ui->guideScroll, focusTop, focusH, h);
    if (!ui->guideController) seenFocus = ui->focusId;
    ui->guideScroll = ui_clamp_scroll(ui->guideScroll, total, h);
    ui_add_scroll_hit(ui, x, y, w, h, HIT_GUIDE_LIST);
    pd_clip(c, x, y, w, h);
    int cy = y - ui->guideScroll;
    for (int si = 0; si < sectionCount; si++) {
        const struct view_section* sec = &sections[si];
        if (pd_style) { // the style's section band (StyledGroupTitle); none for a page's untitled first part
            if (*sec->heading) pd_section_title(c, x, cy, w, ROW, pd_tr(sec->heading));
        } else
            pd_text_fit(c, x + 6, pd_text_y(cy, ROW), w - 12, pd_tr(sec->heading), PD_VALUE, PD_VALUE_SHADOW);
        cy += ROW;
        if (*sec->note) {
            pd_text_wrap(c, x + 6, cy, w - 12, LINE, 3, pd_tr(sec->note), PD_MUTED, PD_MUTED_SHADOW);
            cy += note_height(sec, w - 12);
        }
        for (int i = sec->first; i < sec->first + sec->count; i++) {
            const struct view_entry* e = &entries[i];
            int eh = entry_height(ui, i, w - 30);
            if (cy + eh > y && cy < y + h) {
                bool open = ui->guideOpen == i;
                if (open || ui->pressedId == HIT_GUIDE_ROW + i) pd_fill(c, x, cy, w, eh, PD_ROW_SELECTED);
                int ty = pd_text_y(cy, ROW);
                if (e->owned) ui_ball(c, x + 6, cy + 4, true);
                // What the next tap shows: the HINT, then the ANSWER.
                int st = steps(e), level = open ? ui->guideLevel : 0;
                const char* tag = level >= st ? "" : pd_tr((e->hint && level == 0 && !ui->settings->noGuideHints) ? "HINT" : "ANSWER");
                int right = x + w - 8;
                if (*tag) right -= pd_text_width(tag) + 8;
                if (*tag) pd_text(c, right + 8, ty, tag, PD_MUTED, PD_MUTED_SHADOW);
                const int pinRight = right; // its PIN, drawn after the row's own hit (the last one added wins a tap)
                if (e->pinSpecies) right -= pin_width(ui, e) + 8;
                if (*e->detail) {
                    pd_text_right(c, right, ty, e->detail, e->toggle ? PD_VALUE : PD_LABEL, e->toggle ? PD_VALUE_SHADOW : PD_LABEL_SHADOW);
                    right -= pd_text_width(e->detail) + 8;
                }
                pd_text_fit(c, x + 20, ty, right - x - 20, e->title, PD_LABEL, PD_LABEL_SHADOW);
                int ly = cy + ROW;
                if (open && level >= 1 && e->hint) {
                    ly += LINE * draw_hint(c, x + 20, ly, w - 30, e->hint);
                }
                if (open && level >= st && st) {
                    pd_text_wrap(c, x + 20, ly, w - 30, LINE, 6, e->answer, PD_VALUE, PD_VALUE_SHADOW);
                }
                if (ui->guideController && focus == i) guide_focus(c, x, cy, w, eh);
                int top = cy < y ? y : cy;
                int bottom = cy + eh > y + h ? y + h : cy + eh;
                ui_add_scroll_hit(ui, x, top, w, bottom - top, HIT_GUIDE_ROW + i);
                if (e->pinSpecies) pin_button(ui, c, i, pinRight, cy + 2, ROW - 4, y, h);
                if (i < sec->first + sec->count - 1) ui_row_divider(c, x + 2, cy + eh - 1, w - 4);
            }
            cy += eh;
        }
        cy += 4;
    }
    pd_unclip(c);
    ui_list_rail(ui, c, x + w, y, h, ui->guideScroll, total);
}

static int draw_pages(struct pd_ui* ui, struct pd_canvas* c, const char* const* labels, int count) {
    // The pages, in a column on the left like GuideScreen's: a list window from the top (no GUIDE title over it: the tab
    // chip already says so), the open page the white row.
    int colW = c->w * 30 / 100;
    int py = CONTENT_Y;
    if (pd_style) {
        // The app's GUIDE in its RETRO look: the pages as tabs down the left on the backdrop (as SETTINGS' rail), as
        // wide as the longest name, the open one pressed in.
        int tw = 0;
        for (int i = 0; i < count; i++)
            if (pd_text_width(labels[i]) > tw) tw = pd_text_width(labels[i]);
        if (tw + 16 < colW) colW = tw + 16;
        const int gap = 3, n = count > 0 ? count : 1, room = c->h - py - MARGIN - gap * (n - 1);
        int th = room / n;
        if (th > 30) th = 30;
        for (int i = 0; i < count; i++) {
            const int ty = py + i * (th + gap);
            const bool open = ui->guidePage == i || ui->pressedId == HIT_GUIDE_PAGE + i;
            pd_chip_face(c, MARGIN, ty, colW, th, open);
            pd_text_fit(c, MARGIN + 8, pd_text_y(ty, th - (open ? 1 : 2)), colW - 14, labels[i], pd_chip_text(open), pd_chip_shadow(open));
            if (ui->guideController && ui->guideRowFocus < 0 && ui->guidePageFocus == i) guide_focus(c, MARGIN, ty, colW, th);
            ui_add_hit(ui, MARGIN, ty, colW, th, HIT_GUIDE_PAGE + i);
        }
        return colW;
    }
    int pf = pd_list_box(c, MARGIN, py, colW, c->h - py - MARGIN);
    int rowH = (c->h - py - MARGIN - 2 * pf) / (count > 0 ? count : 1);
    if (rowH > 26) rowH = 26;
    for (int i = 0; i < count; i++) {
        int rx = MARGIN + pf, ry = py + pf + i * rowH, rw = colW - 2 * pf;
        bool open = ui->guidePage == i;
        if (open || ui->pressedId == HIT_GUIDE_PAGE + i) pd_fill(c, rx, ry, rw, rowH, PD_ROW_SELECTED);
        pd_text_fit(c, rx + 6, pd_text_y(ry, rowH), rw - 10, labels[i], open ? PD_VALUE : PD_LABEL,
                    open ? PD_VALUE_SHADOW : PD_LABEL_SHADOW);
        if (i < count - 1) {
            for (int dx = 4; dx < rw - 4; dx += 4) pd_fill(c, rx + dx, ry + rowH - 1, 2, 1, PD_DIVIDER);
        }
        if (ui->guideController && ui->guideRowFocus < 0 && ui->guidePageFocus == i)
            guide_focus(c, rx, ry, rw, rowH);
        ui_add_hit(ui, rx, ry, rw, rowH, HIT_GUIDE_PAGE + i);
    }

    return colW;
}

static void guide_content(struct pd_ui* ui, struct pd_canvas* c, int colW) {
    int x=MARGIN+colW+4, w=c->w-MARGIN-x;
    int f=pd_list_box(c,x,CONTENT_Y,w,c->h-CONTENT_Y-MARGIN);
    draw_list(ui,c,x+f,CONTENT_Y+f+1,w-2*f,c->h-CONTENT_Y-MARGIN-2*f-2,ui->guideFollow);
    ui->guideFollow = false;
}

void pd_ui_guide_reset(struct pd_ui* ui) {
    ui->guideRowFocus = ui->guideOpen = -1;
    ui->guidePageFocus = ui->guidePage;
    ui->guideScroll = ui->guideLevel = 0;
    ui->guideFollow = false;
}

static void guide_begin(struct pd_ui* ui, int count, int noticeBit, bool verified) {
    ui->guidePageCount = count;
    ui->guideNoticeBit = noticeBit;
    ui->guideVerified = verified;
    if (ui->guidePage < 0 || ui->guidePage >= count) {
        ui->guidePage = 0;
        pd_ui_guide_reset(ui);
    }
    if (ui->guidePageFocus >= count) ui->guidePageFocus = ui->guidePage;
    if (count && noticeBit && !(ui->settings->guideNotice & noticeBit) && ui->overlay == PD_OVERLAY_NONE) {
        ui->guideNoticeConfirm = false;
        ui->overlay = PD_OVERLAY_GUIDE_NOTICE;
    }
}

static void guide_draw(struct pd_ui* ui, struct pd_canvas* c, const char* const* labels) {
    if (ui->guideOpen >= entryCount) ui->guideOpen = -1;
    if (ui->guideRowFocus >= entryCount) ui->guideRowFocus = entryCount - 1;
    const int colW = draw_pages(ui, c, labels, ui->guidePageCount);
    guide_content(ui, c, colW);
}

void pd_ui_guide_view(struct pd_ui* ui, struct pd_canvas* c, const struct pd_guide_source* source) {
    guide_begin(ui, source->pageCount, source->noticeBit, source->verified);
    entryCount = sectionCount = 0;
    for (int i = 0; i < source->rowCount; i++) {
        const struct pd_guide_row* row = &source->rows[i];
        if (row->heading) {
            if (!add_section(row->title, row->detail)) break;
            continue;
        }
        if (!sectionCount) add_section("", NULL);
        struct view_entry* e = add_entry();
        if (!e) break;
        snprintf(e->title, sizeof e->title, "%s", row->title);
        snprintf(e->detail, sizeof e->detail, "%s", row->detail);
        e->hint = row->hint && *row->hint ? row->hint : NULL;
        e->answer = row->answer ? row->answer : "";
        e->owned = row->owned;
        e->wild = row->wild;
    }
    wild_filter(ui);
    guide_draw(ui, c, source->pages);
    // The adapter owns the strings. Input after this draw only needs the number of reveal steps.
    for (int i = 0; i < entryCount; i++) {
        entries[i].revealSteps = steps(&entries[i]);
        entries[i].hint = entries[i].answer = NULL;
    }
}

void ui_guide_tab(struct pd_ui* ui, struct pd_canvas* c, const struct pd_game* g, const struct pd_snapshot* s) {
    const struct pd_guide* gd = pd_guide_for(g);
    if (!gd) {
        ui->guidePageCount = 0;
        ui_notice(c, "NO GUIDE", "There's no guide for this game yet.", NULL);
        return;
    }
    build_pages(g, s, gd);
    const int bit = 3 + g->guide;
    const int noticeBit = 1 << (g->guide >= PD_GUIDE_RUBY && bit < 31 ? bit : (int)g->kind);
    guide_begin(ui, pageCount, noticeBit, gd->verified);
    const char* labels[MAX_PAGES];
    for (int i = 0; i < pageCount; i++) labels[i] = pd_tr(pages[i].label);

    entryCount = sectionCount = 0;
    if (!pageCount) {
        ui_notice(c, "NO GUIDE", "There's no guide for this game yet.", NULL);
        return;
    }
    const struct page_ref* p = &pages[ui->guidePage];
    if (p->kind == PAGE_HERE) {
        build_here(ui, g, s, gd);
        wild_filter(ui);
    } else if (p->kind == PAGE_BOSS) build_bosses(g, s, gd);
    else if (p->kind == PAGE_WHERE) build_where(g, s);
    else build_static(g, s, &gd->pages[p->index]);
    guide_draw(ui, c, labels);
}

void ui_guide_notice(struct pd_ui* ui, struct pd_canvas* c) {
    pd_dim(c, 0xE6);
    ui_add_hit(ui, 0, 0, c->w, c->h, HIT_SCRIM);
    int x = MARGIN, w = c->w - 2 * MARGIN, y = CONTENT_Y + 4;
    int f = pd_header_box(c, x, y, w, 24);
    pd_text(c, x + f + 6, pd_text_y(y, 24), pd_tr("BEFORE YOU READ"), PD_HEADER_TEXT, PD_HEADER_SHADOW);
    y += 28;
    char text[400];
    // Translated as a whole (its key keeps the %s), the unverified line too: the raw English went to every language.
    snprintf(text, sizeof(text),
             pd_tr("This guide was written with the help of AI, from the game's own data. It can still get details wrong "
                   "or leave things out: double-check anything that matters before relying on it.%s"),
             !ui->guideVerified ? pd_tr(" This game's guide hasn't been checked in-game yet.") : "");
    int h = 150;
    int lf = pd_list_box(c, x, y, w, h);
    int ty = y + lf + 2;
    ty += LINE * pd_text_wrap(c, x + lf + 6, ty, w - 2 * (lf + 6), LINE, 6, text, PD_LABEL, PD_LABEL_SHADOW) + 4;
    pd_text_wrap(c, x + lf + 6, ty, w - 2 * (lf + 6), LINE, 2,
                 pd_tr("HERE and BOSS come straight from the game's own data."), PD_MUTED, PD_MUTED_SHADOW);
    y += h + 4;
    ui_button(ui, c, x, y, 120, 24, "GO BACK", HIT_NOTICE_BACK);
    ui_button(ui, c, x + w - 140, y, 140, 24, "I UNDERSTAND", HIT_NOTICE_OK);
    if (ui->guideController)
        guide_focus(c, ui->guideNoticeConfirm ? x + w - 140 : x, y, ui->guideNoticeConfirm ? 140 : 120, 24);
}

bool ui_guide_act(struct pd_ui* ui, int id) {
    if (ui->overlay == PD_OVERLAY_GUIDE_NOTICE) {
        if (id == HIT_NOTICE_OK) {
            ui->settings->guideNotice |= ui->guideNoticeBit;
            ui->overlay = PD_OVERLAY_NONE;
            ui->action = PD_ACTION_SETTINGS_CHANGED;
        } else if (id == HIT_NOTICE_BACK) {
            ui->overlay = PD_OVERLAY_NONE;
            ui->tab = PD_TAB_PARTY;
        }
        // Taps beside the window don't dismiss it: it wants an answer.
        return true;
    }
    if (ui->tab != PD_TAB_GUIDE || ui->overlay != PD_OVERLAY_NONE) return false;
    if (id >= HIT_GUIDE_PAGE && id < HIT_GUIDE_PAGE + MAX_PAGES) {
        ui->guidePage = id - HIT_GUIDE_PAGE;
        pd_ui_guide_reset(ui);
        return true;
    }
    if (id == HIT_GUIDE_PIN_OFF) return true;
    if (id >= HIT_GUIDE_PIN && id < HIT_GUIDE_PIN + MAX_ENTRIES) {
        const int i = id - HIT_GUIDE_PIN;
        if (i >= entryCount || !entries[i].pinSpecies || ui->wildPinBlocked) return true;
        ui->pinAskSpecies = pinned_row(ui, &entries[i]) ? 0 : entries[i].pinSpecies;
        ui->pinAskMethod = entries[i].pinMethod;
        ui->action = PD_ACTION_WILD_PIN;
        return true;
    }
    if (id >= HIT_GUIDE_ROW && id < HIT_GUIDE_ROW + MAX_ENTRIES) {
        int i = id - HIT_GUIDE_ROW;
        if (i < entryCount && entries[i].toggle) {
            ui->settings->wildUncaught = !ui->settings->wildUncaught;
            ui->guideOpen = -1; // the rows under it move
            ui->guideLevel = 0;
            ui->action = PD_ACTION_SETTINGS_CHANGED;
            return true;
        }
        int st = i < entryCount ? steps(&entries[i]) : 0;
        if (!st) return true;
        if (ui->guideOpen == i && ui->guideLevel >= st) {
            ui->guideOpen = -1;
            ui->guideLevel = 0;
        } else if (ui->guideOpen == i) {
            ui->guideLevel++;
        } else {
            ui->guideOpen = i;
            ui->guideLevel = ui->settings->noGuideHints ? st : 1; // GUIDE HINTS off: straight to the answer
        }
        // SPOILERS: a row open to its answer keeps that POKéMON shown in this game.
        if (ui->guideOpen == i && ui->guideLevel >= st && entries[i].spoilSpecies) pd_spoil_reveal_mon(entries[i].spoilSpecies);
        return true;
    }
    return false;
}


void pd_ui_guide_control(struct pd_ui* ui, int dx, int dy, bool confirm) {
    if (ui->tab != PD_TAB_GUIDE || !ui->guidePageCount) return;
    if (ui->overlay == PD_OVERLAY_GUIDE_NOTICE) {
        if (dx) ui->guideNoticeConfirm = dx > 0;
        if (confirm) ui_guide_act(ui, ui->guideNoticeConfirm ? HIT_NOTICE_OK : HIT_NOTICE_BACK);
        return;
    }
    if (ui->overlay != PD_OVERLAY_NONE) return;
    if (ui->guideRowFocus >= 0) {
        if (dx < 0) {
            ui->guidePageFocus = ui->guidePage;
            ui->guideRowFocus = -1;
            return;
        }
        if (dy) {
            const int row = ui->guideRowFocus + dy;
            if (row >= 0 && row < entryCount) {
                ui->guideRowFocus = row;
                ui->guideFollow = true;
            }
        }
        if (confirm) {
            // A wild row with nothing (more) to reveal: A is its PIN (the D-pad has no stop of its own for it).
            const int i = ui->guideRowFocus, st = steps(&entries[i]);
            const bool pin = entries[i].pinSpecies && (!st || (ui->guideOpen == i && ui->guideLevel >= st));
            ui_guide_act(ui, (pin ? HIT_GUIDE_PIN : HIT_GUIDE_ROW) + i);
            ui->guideFollow = true;
        }
        return;
    }
    if (dy) {
        const int page = ui->guidePageFocus + dy;
        if (page >= 0 && page < ui->guidePageCount) ui->guidePageFocus = page;
    }
    if (confirm) ui_guide_act(ui, HIT_GUIDE_PAGE + ui->guidePageFocus);
    else if (dx > 0 && entryCount) {
        ui->guideRowFocus = ui->guideOpen >= 0 ? ui->guideOpen : 0;
        ui->guideFollow = true;
    }
}
