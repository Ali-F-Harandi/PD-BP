// The companion's frame: the tab bar, the open tab, overlays, and the stylus.
// Each tab draws itself in its own file (pd_ui_party.c, _battle, _bag,
// _settings); pd_ui_internal.h has what they share.
#include "pd_modern.h"
#include "pd_font.h"
#include "pd_tr.h"
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <time.h>

#include "pd_boxes.h"
#include "pd_dex.h"
#include "pd_guide.h"
#include "pd_party_art.h"
#include "pd_settings.h"
#include "pd_shiny_odds.h"
#include "pd_ui_internal.h"

static void cycle_button(struct pd_settings* s, int row);

#define CHIP_H TAB_BAR_H
#define FF_W 28
#define ICON_CHIP_W (pd_font_size_small() ? 24 : 30) // MORE / the gear: 12 px smoothed icons at SMALL
#define CHIP_GAP 2
#define SHOULDER_W 16
// How far the stylus moves on a list before it scrolls instead of tapping.
#define DRAG_SLOP 6

// The tab bar (CompanionScreen): BATTLE first while a battle's on, the chosen tabs this game has, MORE when any are
// left off it, and the gear at the end. Which tabs may sit on it, in the bar's order.
const enum pd_tab UI_BAR_CHOICE[UI_BAR_CHOICES] = {
    PD_TAB_PARTY, PD_TAB_DEX, PD_TAB_MAP, PD_TAB_BAG, PD_TAB_BOXES, PD_TAB_GUIDE, PD_TAB_NUZLOCKE, PD_TAB_HUNT, PD_TAB_MISSIONS, PD_TAB_CARD,
    PD_TAB_STATES, PD_TAB_ACHIEVEMENTS,
};
static const char* const TAB_LABELS[PD_TAB_COUNT] = {
    [PD_TAB_PARTY] = "PARTY", [PD_TAB_BAG] = "BAG", [PD_TAB_MAP] = "MAP", [PD_TAB_GUIDE] = "GUIDE",
    [PD_TAB_DEX] = "DEX", [PD_TAB_BATTLE] = "BATTLE", [PD_TAB_SETTINGS] = "", [PD_TAB_CARD] = "CARD",
    [PD_TAB_STATES] = "STATES", [PD_TAB_BOXES] = "BOXES", [PD_TAB_NUZLOCKE] = "NUZLOCKE",
    [PD_TAB_ACHIEVEMENTS] = "CHEEVOS", [PD_TAB_HUNT] = "HUNT", [PD_TAB_MISSIONS] = "MISSIONS", [PD_TAB_HOME] = "HOME",
};

const char* ui_tab_label(enum pd_tab t) {
    // MISSIONS is QUESTS where the game says so (companionTabLabel: Odyssey's and Rhythm's flag quests).
    if (t == PD_TAB_MISSIONS && ui_game && ui_game->cfg && ui_game->cfg->missionLayout == 2) return pd_tr("QUESTS");
    return t < PD_TAB_COUNT ? pd_tr(TAB_LABELS[t]) : "";
}

const struct pd_art* ui_tab_art(enum pd_tab t) {
    for (int i = 0; i < UI_BAR_CHOICES; i++)
        if (UI_BAR_CHOICE[i] == t) return &PD_TAB_ART[i];
    return NULL;
}

bool ui_tab_available(const struct pd_ui* ui, const struct pd_game* g, enum pd_tab t) {
    // A backend that draws its own tabs (ui->content) says which it has; 0 = every tab this game has.
    if (ui->availableTabs && !(ui->availableTabs & (1u << t))) return false;
    if (ui->content) return true;
    const struct pd_config* cfg = g ? g->cfg : NULL;
    switch (t) {
    case PD_TAB_DEX: return cfg && (cfg->dexEntries || pd_dex_gb_count(g));
    case PD_TAB_GUIDE: return !g || pd_guide_for(g) != NULL;
    case PD_TAB_CARD: return cfg && cfg->cardStyle;
    case PD_TAB_STATES: return ui->hostHasStates;
    case PD_TAB_BOXES: return ui->boxes != NULL;
    case PD_TAB_NUZLOCKE: return ui->nuzlockeAvailable; // the host's tracker follows this game (always under MORE)
    case PD_TAB_ACHIEVEMENTS: return ui->hostHasAchievements; // the host's RetroAchievements client
    case PD_TAB_HUNT: return ui->huntAvailable;               // a game with shinies, its hunts kept by the host
    case PD_TAB_MISSIONS: return ui->missions != NULL;        // a game with a mission log the host reads
    default: return true;
    }
}

// The chips of the chosen tabs this game has, then - while there's room - its others, in the tabs' own order. Without
// a game known yet (g NULL) the choice as it stands.

static int bar_tabs(const struct pd_ui* ui, const struct pd_game* g, enum pd_tab out[PD_MAX_BAR_TABS]) {
    int bits = ui->settings && ui->settings->tabBar ? ui->settings->tabBar : PD_TAB_BAR_DEFAULT;
    int room = ui->battleOnBar && !ui->shoulderTabs ? PD_MAX_BAR_TABS - 1 : PD_MAX_BAR_TABS;
    if (ui->homeTab) room--; // HOME is the first tab, counted in the same five (the app's HOME_TAB)
    bool picked[UI_BAR_CHOICES] = { false };
    int n = 0;
    for (int i = 0; i < UI_BAR_CHOICES && n < room; i++) {
        if ((bits >> UI_BAR_CHOICE[i] & 1) && ui_tab_available(ui, g, UI_BAR_CHOICE[i])) {
            picked[i] = true;
            n++;
        }
    }
    for (int i = 0; i < UI_BAR_CHOICES && n < room; i++) {
        if (!ui->content && (!ui->shoulderTabs || !n) && !picked[i] && ui_tab_available(ui, g, UI_BAR_CHOICE[i]) && UI_BAR_CHOICE[i] != PD_TAB_NUZLOCKE &&
            (UI_BAR_CHOICE[i] != PD_TAB_HUNT || pd_hunt_active())) { // HUNT joins while a hunt is going
            picked[i] = true;
            n++;
        }
    }
    int m = 0;
    for (int i = 0; i < UI_BAR_CHOICES; i++)
        if (picked[i]) out[m++] = UI_BAR_CHOICE[i];
    return m;
}

int ui_bar_count(const struct pd_ui* ui) {
    int bits = ui->settings && ui->settings->tabBar ? ui->settings->tabBar : PD_TAB_BAR_DEFAULT, n = 0;
    for (int i = 0; i < UI_BAR_CHOICES; i++) n += bits >> UI_BAR_CHOICE[i] & 1;
    return n;
}

// TAB BAR's rows: only the tabs this game has (GitHub #1346: CHEEVOS, CARD and NUZLOCKE were offered on games without
// them and never showed). The bits stay per tab, so a tab picked in another game is still on there.
int ui_configurable_tabs(const struct pd_ui* ui, enum pd_tab out[UI_BAR_CHOICES]) {
    int n = 0;
    for (int i = 0; i < UI_BAR_CHOICES; i++) {
        const enum pd_tab tab = UI_BAR_CHOICE[i];
        if (ui->drawnGame || ui->content ? ui_tab_available(ui, ui->drawnGame, tab)
                                         : !ui->availableTabs || (ui->availableTabs & (1u << tab)))
            out[n++] = tab;
    }
    return n;
}

int ui_more_tabs(const struct pd_ui* ui, const struct pd_game* g, enum pd_tab out[UI_BAR_CHOICES]) {
    enum pd_tab bar[PD_MAX_BAR_TABS];
    int n = bar_tabs(ui, g, bar), m = 0;
    for (int i = 0; i < UI_BAR_CHOICES; i++) {
        bool on = false;
        for (int k = 0; k < n; k++) on |= bar[k] == UI_BAR_CHOICE[i];
        if (!on && ui_tab_available(ui, g, UI_BAR_CHOICE[i])) out[m++] = UI_BAR_CHOICE[i];
    }
    return m;
}

const char* pd_hud_part_name(int part) {
    static const char* const NAMES[PD_HUD_PARTS] = { "PARTY", "MINIMAP", "POKé BALLS", "REPEL STEPS", "PC", "BAG",
                                                     "WILD POKéMON", "SHINY HUNT", "HEAL" };
    return part >= 0 && part < PD_HUD_PARTS ? NAMES[part] : "";
}

const char* pd_hud_layout_name(int layout) {
    static const char* const NAMES[PD_HUD_LAYOUTS] = { "CORNERS", "CORNERS 2", "RAILS", "DOCK", "WINGS" };
    return layout >= 0 && layout < PD_HUD_LAYOUTS ? NAMES[layout] : "";
}

int pd_hud_layout_next(int layout, bool wings) {
    static const int ORDER[] = { PD_HUD_CORNERS, PD_HUD_CORNERS_2, PD_HUD_RAILS, PD_HUD_WINGS, PD_HUD_DOCK };
    const int n = (int) (sizeof ORDER / sizeof ORDER[0]);
    int at = 0;
    while (at < n && ORDER[at] != layout) at++;
    for (int k = 1; k <= n; k++) {
        const int next = ORDER[(at + k) % n];
        if (next != PD_HUD_WINGS || wings) return next;
    }
    return PD_HUD_CORNERS;
}

const char* pd_hud_look_name(int look) {
    static const char* const NAMES[PD_HUD_LOOKS] = { "GLASS", "WHITE GLASS", "WINDOW" };
    return look >= 0 && look < PD_HUD_LOOKS ? NAMES[look] : "";
}

const char* pd_hud_size_name(int size) {
    static const char* const NAMES[PD_HUD_SIZES] = { "SMALL", "NORMAL", "LARGE" };
    return size >= 0 && size < PD_HUD_SIZES ? NAMES[size] : "";
}

void ui_toggle_act(struct pd_ui* ui, int i) {
    struct pd_settings* s = ui->settings;
    if (ui->overlay == PD_OVERLAY_MORE) {
        enum pd_tab more[UI_BAR_CHOICES];
        if (i < ui_more_tabs(ui, ui->drawnGame, more)) {
            ui->tab = more[i];
            ui->summarySlot = -1;
            ui->moreOpened = true;
        }
        ui->overlay = PD_OVERLAY_NONE;
        return;
    }
    if (ui->overlay == PD_OVERLAY_HUD) {
        // HUD, then LAYOUT / LOOK / SIZE (each cycles on a press, FieldHud.kt's fieldHudRows), then the parts.
        if (i == 0) s->hud = !s->hud;
        else if (!s->hud) return;
        else if (i == 1) {
            if (ui->hudLayoutFixed) return;
            s->hudLayout = pd_hud_layout_next(s->hudLayout, ui->hudWingsOffered);
        }
        else if (i == 2) s->hudLook = (s->hudLook + 1) % PD_HUD_LOOKS;
        else if (i == 3) s->hudSize = (s->hudSize + 1) % PD_HUD_SIZES;
        else if (i - 4 < ui_hud_parts(ui)) s->hudHidden ^= 1 << ui_hud_part(ui, i - 4);
        ui->action = PD_ACTION_SETTINGS_CHANGED;
        return;
    }
    // TAB BAR: never more than PD_MAX_BAR_TABS on, never none.
    enum pd_tab tabs[UI_BAR_CHOICES];
    const int n = ui_configurable_tabs(ui, tabs);
    if (i < 0 || i >= n) return;
    int bit = 1 << tabs[i];
    int on = 0;
    for (int k = 0; k < n; k++) on += (s->tabBar >> tabs[k]) & 1;
    if (s->tabBar & bit) {
        if (on <= 1) return;
    } else if (on >= PD_MAX_BAR_TABS) {
        return;
    }
    s->tabBar ^= bit;
    // A tab taken off the bar while it's open stays open (from MORE now).
    if (!(s->tabBar & bit) && ui->tab == tabs[i]) ui->moreOpened = true;
    ui->action = PD_ACTION_SETTINGS_CHANGED;
}

void pd_ui_init(struct pd_ui* ui, struct pd_settings* settings) {
    memset(ui, 0, sizeof(*ui));
    ui->settingsNavId = -1;
    ui->settingsRail = -1;
    ui->optionSelectedSeen = ui->optionFollowY = ui->optionTotalSeen = ui->optionViewSeen = -1;
    ui->tab = PD_TAB_PARTY;
    ui->summarySlot = -1;
    ui->hiddenMenuCursor = -1;
    ui->summaryMove = -1;
    ui->bagSelected = -1;
    ui->boxDragFrom = ui->boxDragTo = -1;
    ui->pressedId = -1;
    ui->focusId = -1;
    ui->dexNational = -1;
    ui->mapPage = -1;
    ui->mapSel = -1;
    ui->mapDungeon = -1;
    ui->areaFloor = ui->areaMarker = ui->areaPickShow = ui->areaHeldGroup = ui->areaPlace = -1;
    ui->achOpen = -1;
    ui->missionOpen = -1;
    pd_ui_guide_reset(ui);
    ui->foeSelected = ui->foeShown = -1;
    ui->itemMoveSlot = -1;
    ui->lastFoeActive = ui->lastFoeNext = -1;
    ui->settings = settings;
}

void pd_ui_update(struct pd_ui* ui, const struct pd_snapshot* s) {
    bool on = s->valid && s->inBattle && s->battlers[PD_POS_PLAYER_LEFT].species;
    if (on && !ui->battleWasOn) {
        // BATTLE leads the bar and the last chosen tab makes room; its end brings back what was open.
        ui->tabBeforeBattle = ui->tab;
        ui->battleOnBar = true;
        ui->tab = PD_TAB_BATTLE;
        ui->summarySlot = -1;
        ui->overlay = PD_OVERLAY_NONE;
        // BATTLE VIEW: INFO or SUGGESTIONS first, or the buttons (always the buttons with BATTLE INFO off).
        ui->battlePane = ui->settings && ui->settings->battleView == 2 && ui_battle_info_on(ui) ? 1 : 0;
        ui->battleInfoOpen = ui->settings && ui->settings->battleView != 0 && ui_battle_info_on(ui);
        ui->ranAway = ui->ranWaited = false;
        ui->foeSeen = 0;
        ui->foeSelected = -1;
        ui->lastFoeActive = ui->lastFoeNext = -1;
    } else if (!on && ui->battleWasOn) {
        if (ui->tab == PD_TAB_BATTLE) ui->tab = ui->tabBeforeBattle;
        ui->battleOnBar = false;
    }
    ui->battleWasOn = on;
    // RUN's hold ends with the battle, or when the menu is back after the turn (the escape failed).
    bool myTurn = s->battleState >= PD_BATTLE_ACTION;
    if (!on || !ui->ranAway) ui->ranAway = ui->ranWaited = false;
    else if (!myTurn) ui->ranWaited = true;
    else if (ui->ranWaited) ui->ranAway = ui->ranWaited = false;
    // Our move grid and party pane sit on the action menu.
    if (s->battleState != PD_BATTLE_ACTION) ui->battleChoosingMon = ui->battleChoosingMove = false;
    // The FOE TEAM: what's been sent out or announced counts as seen; a new
    // pick by the trainer is shown, whatever was tapped (CompanionScreen).
    if (on && (s->foeActive != ui->lastFoeActive || s->foeNext != ui->lastFoeNext)) {
        if (s->foeActive >= 0) ui->foeSeen |= 1u << s->foeActive;
        if (s->foeNext >= 0) {
            ui->foeSeen |= 1u << s->foeNext;
            ui->foeSelected = -1;
        }
        ui->lastFoeActive = s->foeActive;
        ui->lastFoeNext = s->foeNext;
    }
    if (ui->foeSelected >= s->foeCount) ui->foeSelected = -1;
    if (ui->summarySlot >= s->partyCount) ui->summarySlot = -1;
    if (ui->summarySlot < 0) ui->summaryMove = -1, ui->summaryCenter = 0;
}

static const struct pd_hit* hit_at(const struct pd_ui* ui, int x, int y) {
    for (int i = ui->hitCount - 1; i >= 0; i--) {
        const struct pd_hit* h = &ui->hits[i];
        if (x >= h->x && x < h->x + h->w && y >= h->y && y < h->y + h->h) return h;
    }
    return NULL;
}

// The tab bar runs along the bottom, like the app's (CompanionScreen).

// The bar's text chips, BATTLE first.
static int chips(const struct pd_ui* ui, const struct pd_game* g, enum pd_tab out[PD_MAX_BAR_TABS + 1]) {
    enum pd_tab bar[PD_MAX_BAR_TABS];
    int n = 0, m = bar_tabs(ui, g, bar);
    bool replaceParty = false;
    if (ui->battleOnBar && ui->shoulderTabs)
        for (int i = 0; i < m; i++) replaceParty |= bar[i] == PD_TAB_PARTY;
    if (ui->battleOnBar && !replaceParty) out[n++] = PD_TAB_BATTLE;
    for (int i = 0; i < m; i++)
        out[n++] = replaceParty && bar[i] == PD_TAB_PARTY ? PD_TAB_BATTLE : bar[i];
    return n;
}

static bool on_bar(const struct pd_ui* ui, enum pd_tab t) {
    enum pd_tab tabs[PD_MAX_BAR_TABS + 1];
    int n = chips(ui, ui->drawnGame, tabs);
    for (int i = 0; i < n; i++)
        if (tabs[i] == t) return true;
    return false;
}

static void chip(struct pd_ui* ui, struct pd_canvas* c, int x, int w, bool open, int id) {
    // HeartGold's two-tone face, like every companion button (the app's tab chips).
    pd_chip_face(c, x, BAR_Y(c), w, CHIP_H, open || ui->pressedId == id);
    ui_add_hit(ui, x, BAR_Y(c), w, CHIP_H, id);
}

static void icon_chip(struct pd_ui* ui, struct pd_canvas* c, int x, const struct pd_mono* icon, bool open, int id) {
    chip(ui, c, x, ICON_CHIP_W, open, id);
    uint32_t color = pd_chip_text(open);
    if (pd_font_size_small()) {
        const int size = 12;
        ui_icon_smooth(c, NULL, icon, color, x + (ICON_CHIP_W - size) / 2, BAR_Y(c) + (CHIP_H - size) / 2, size);
    } else ui_mono(c, icon, x + (ICON_CHIP_W - icon->w) / 2, BAR_Y(c) + (CHIP_H - icon->h) / 2, 1, color);
}

static void tab_bar(struct pd_ui* ui, struct pd_canvas* c, const struct pd_game* g, const struct pd_host_info* host) {
    int by = BAR_Y(c);
    enum pd_tab tabs[PD_MAX_BAR_TABS + 1];
    enum pd_tab more[UI_BAR_CHOICES];
    int n = chips(ui, g, tabs);
    bool hasMore = ui_more_tabs(ui, g, more) > 0;
    const bool home = ui->homeTab;
    int icons = (hasMore ? 2 : 1) + (home ? 1 : 0);
    // L / R at the ends while the buttons are the companion's (ShoulderHint).
    const bool shoulderHints = ui->keyFocus && !ui->shoulderTabs;
    int keys = shoulderHints ? 2 * (SHOULDER_W + CHIP_GAP) : 0;
    // Fast-forward's chip, on the hosts that show one (libretro frontends own fast-forward).
    int ffW = host && host->hasFfChip && !host->frontendOwnsPlayback ? FF_W + CHIP_GAP : 0;
    int room = c->w - 2 * MARGIN - icons * ICON_CHIP_W - (n + icons - 1) * CHIP_GAP - keys - ffW;
    int x = MARGIN;
    // HOME, at the very left: back to PARTY and out of any overlay.
    if (home) {
        icon_chip(ui, c, x, &PD_ICON_HOME, ui->tab == PD_TAB_HOME && ui->overlay == PD_OVERLAY_NONE, HIT_HOME);
        x += ICON_CHIP_W + CHIP_GAP;
    }
    if (shoulderHints) {
        chip(ui, c, x, SHOULDER_W, false, HIT_SHOULDER_L);
        pd_text(c, x + (SHOULDER_W - pd_text_width("L")) / 2, pd_text_y(by, CHIP_H), "L", pd_chip_text(false), pd_chip_shadow(false));
        x += SHOULDER_W + CHIP_GAP;
    }
    // Equal chips while every label fits one; a longer word (another language's) gets its width and the rest
    // share what's left, so no label runs over its chip.
    int widths[PD_MAX_BAR_TABS + 1], textW = 0;
    bool equal = true;
    for (int i = 0; i < n; i++) {
        widths[i] = pd_text_width(ui_tab_label(tabs[i])) + 6;
        textW += widths[i];
        equal &= widths[i] <= room / n;
    }
    for (int i = 0, extra = room - textW; i < n; i++) {
        if (equal || extra < 0) widths[i] = room / n + (i < room % n ? 1 : 0);
        else widths[i] += extra / n + (i < extra % n ? 1 : 0);
    }
    for (int i = 0; i < n; i++) {
        int w = widths[i];
        enum pd_tab t = tabs[i];
        bool open = ui->tab == t && ui->overlay != PD_OVERLAY_MORE;
        chip(ui, c, x, w, open, HIT_TAB + (int) t);
        const char* label = ui_tab_label(t);
        int tw = pd_text_width(label);
        if (tw > w - 4) tw = w - 4;
        pd_text_fit(c, x + (w - tw) / 2, pd_text_y(by, CHIP_H), tw, label, pd_chip_text(open), pd_chip_shadow(open));
        x += w + CHIP_GAP;
    }
    // MORE: lit while a tab it opens is up. HOME and the gear are on the bar too, so neither lights it.
    bool onBar = ui->tab == PD_TAB_SETTINGS || ui->tab == PD_TAB_HOME;
    for (int i = 0; i < n; i++) onBar |= tabs[i] == ui->tab;
    if (hasMore) {
        icon_chip(ui, c, x, &PD_ICON_MORE, ui->overlay == PD_OVERLAY_MORE || !onBar, HIT_MORE);
        x += ICON_CHIP_W + CHIP_GAP;
    }
    if (ffW) {
        bool ff = host->ffOn;
        chip(ui, c, x, FF_W, ff, HIT_FF);
        uint32_t col = pd_chip_text(ff);
        pd_triangle(c, x + 7, by + CHIP_H / 2 - 4, 5, PD_RIGHT, col);
        pd_triangle(c, x + 13, by + CHIP_H / 2 - 4, 5, PD_RIGHT, col);
        x += FF_W + CHIP_GAP;
    }
    icon_chip(ui, c, x, &PD_ICON_GEAR, ui->tab == PD_TAB_SETTINGS && ui->overlay != PD_OVERLAY_MORE, HIT_TAB + PD_TAB_SETTINGS);
    if (shoulderHints) {
        x += ICON_CHIP_W + CHIP_GAP;
        chip(ui, c, x, SHOULDER_W, false, HIT_SHOULDER_R);
        pd_text(c, x + (SHOULDER_W - pd_text_width("R")) / 2, pd_text_y(by, CHIP_H), "R", pd_chip_text(false), pd_chip_shadow(false));
    }
}

// What the cursor can land on (linux/main.c's focus): not the tab bar, nor a scrim, a list's drag area or its bar.
static bool focusable(int id) {
    return !(id >= HIT_TAB && id < HIT_TAB + PD_TAB_COUNT) && id != HIT_HOME && id != HIT_MORE && id != HIT_FF && id != HIT_SCRIM && id != HIT_BAG_LIST &&
        id != HIT_DEX_LIST && id != HIT_GUIDE_LIST && id != HIT_SETTINGS_LIST && id != HIT_SCROLL_BAR && id != HIT_HUNT_LIST && id != HIT_MISSION_LIST &&
        id != HIT_SHOULDER_L && id != HIT_SHOULDER_R && !(id >= HIT_SETTINGS_GROUP && id < HIT_SETTINGS_GROUP + 10);
}

static int focus_index(const struct pd_ui* ui, int id) {
    for (int i = 0; i < ui->hitCount; i++)
        if (ui->hits[i].id == id) return i;
    return -1;
}

// After a draw: the cursor's hit, moved to the screen's start on a new screen, or to the nearest item if its own went.
static int focus_resolve(struct pd_ui* ui) {
    static int lastTab = -1, lastOverlay = -1, lastSummary = -2, lastDex = -1;
    static struct pd_hit at;
    bool changed = lastTab != (int) ui->tab || lastOverlay != (int) ui->overlay || lastSummary != ui->summarySlot || lastDex != ui->dexOpen;
    lastTab = (int) ui->tab;
    lastOverlay = (int) ui->overlay;
    lastSummary = ui->summarySlot;
    lastDex = ui->dexOpen;
    int i = changed ? -1 : focus_index(ui, ui->focusId);
    if (i >= 0 && !focusable(ui->hits[i].id)) i = -1;
    if (i < 0 && !changed && ui->focusId >= 0) {
        int best = 1 << 30;
        for (int j = 0; j < ui->hitCount; j++) {
            const struct pd_hit* h = &ui->hits[j];
            int dx = h->x + h->w / 2 - (at.x + at.w / 2), dy = h->y + h->h / 2 - (at.y + at.h / 2);
            if (focusable(h->id) && dx * dx + dy * dy < best) {
                best = dx * dx + dy * dy;
                i = j;
            }
        }
    }
    if (i < 0 && ui->startId >= 0) i = focus_index(ui, ui->startId);
    for (int j = 0; i < 0 && j < ui->hitCount; j++)
        if (focusable(ui->hits[j].id)) i = j;
    ui->focusId = i >= 0 ? ui->hits[i].id : -1;
    if (i >= 0) at = ui->hits[i];
    return i;
}

// AppColors.focusRing, flush inside the element. A party slot shows its own selected look instead (pd_ui.focusId).
static void focus_ring(struct pd_ui* ui, struct pd_canvas* c) {
    int i = focus_resolve(ui);
    if (i < 0) return;
    const struct pd_hit* h = &ui->hits[i];
    if (h->id >= HIT_SLOT && h->id < HIT_SLOT + PD_PARTY_SIZE) return;
    pd_fill(c, h->x, h->y, h->w, 2, 0xFF7331);
    pd_fill(c, h->x, h->y + h->h - 2, h->w, 2, 0xFF7331);
    pd_fill(c, h->x, h->y, 2, h->h, 0xFF7331);
    pd_fill(c, h->x + h->w - 2, h->y, 2, h->h, 0xFF7331);
}

const struct pd_game* ui_game;
bool (*pd_ui_backdrop_hook)(struct pd_canvas* b);

// Built while the game loads, not by the paint after the first battle: the party slots' art, the type tags and the
// party backdrop's picture at this canvas's size.
void pd_ui_warm(struct pd_ui* ui, struct pd_canvas* c, const struct pd_game* g) {
    if (ui_gen5_style(ui, g)) ui_gen5_warm(c);
    pd_party_art_for(g);
    pd_type_tags(g);
    if (!ui->keepBackdrop) pd_party_backdrop(ui->backdropFrame ? ui->backdropFrame : c, g);
}

void pd_ui_draw(struct pd_ui* ui, struct pd_canvas* c, const struct pd_game* g,
                const struct pd_snapshot* s, const struct pd_host_info* host) {
    const bool dexFont = ui->handheldDex && ui->tab == PD_TAB_DEX;
    ui->pickerShown = false; // set again by WHICH GAME IS THIS? if it's the tab area's page this time
    const struct pd_glyph* glyphs;
    int glyphCount;
    if (dexFont) {
        pd_font_get(&glyphs, &glyphCount);
        pd_font_set(NULL, 0);
    }
    ui_game = g;
    ui->hitCount = 0;
    ui->startId = -1;
    ui->drawn = s;
    ui->drawnGame = g;
    ui->hostHasStates = host && host->hasStates;
    ui->hostHasAchievements = host && host->achievements && host->achievements->available;
    // FOE IVS is a full-page row: a compact host keeps the IV line showing, as before, since it has no row to switch it.
    ui->foeIvsSetting = host && (host->showFoeIvs || (host->hasCoreRows && host->fullSettings));
    ui->nuzlockeAvailable = host && host->nuzlockeSupported;
    ui->huntAvailable = host && host->huntSupported;
    ui->healAvailable = host && host->healPartySupported;
    ui->playerLooks = host ? host->playerLooks : 0;
    ui->lookMonCount = host ? host->lookMonCount : 0;
    for (int i = 0; i < ui->lookMonCount && i < 6; i++) {
        ui->lookMons[i] = host->lookMons[i];
        memcpy(ui->lookMonNames[i], host->lookMonNames[i], sizeof ui->lookMonNames[i]);
    }
    ui->battleCoachAvailable = host && host->battleCoachSupported;
    ui->ffSteadyAvailable = host && host->ffSteadySupported;
    // SPOILERS: a save that never answered is asked over the DEX or the GUIDE the first time one opens (pd_spoil_sample
    // asks an early save as it plays); the question waits for a free companion.
    if (host && host->spoilersSupported) {
        if (ui->tab == PD_TAB_DEX || ui->tab == PD_TAB_GUIDE) pd_spoil_page_opened();
        if (pd_spoil.asking && ui->overlay == PD_OVERLAY_NONE) {
            pd_spoil.asking = false;
            ui->overlay = PD_OVERLAY_SPOILER_ASK;
        }
    }
    ui->homeTab = host && (host->showHome || host->fullSettings);
    // The BATTLE tab: the DS battle screens' mint and Poké Ball in place of the game's backdrop (a Game Boy game keeps its
    // own plain look).
    if (!ui->keepBackdrop) {
        struct pd_canvas* b = ui->backdropFrame ? ui->backdropFrame : c;
        const bool gen5 = ui->tab == PD_TAB_BATTLE && ui->overlay != PD_OVERLAY_MORE && !pd_gb_look && ui_gen5_style(ui, g);
        if (ui->tab == PD_TAB_BATTLE && ui->overlay != PD_OVERLAY_MORE && !pd_gb_look) {
            // BATTLE STYLE > GEN 5: Black's dark closed-ball screen instead, behind INFO / SUGGESTIONS too.
            if (gen5) ui_gen5_backdrop(ui, b, s);
            else pd_battle_backdrop(b);
        }
        else if (pd_ui_backdrop_hook && pd_ui_backdrop_hook(b)) {} // MY LOOK's picture, whatever the game
        else if (!pd_party_backdrop(b, g)) pd_backdrop(b);
        if (b != c) {
            pd_canvas_copy(c, 0, 0, b, ui->backdropX, ui->backdropY, c->w, c->h);
            if (gen5) ui_gen5_backdrop(ui, c, s); // its dock follows the tab bar, which is the canvas's
        }
    }
    tab_bar(ui, c, g, host);
    // The tabs draw above the bar: the same pixels, a shorter canvas.
    struct pd_canvas full = *c, view = *c;
    view.h = BAR_Y(c) - 2;
    if (view.cy1 > view.h) view.cy1 = view.h;
    c = &view;
    if (ui->tab != PD_TAB_MAP) ui_map_closed();
    if (ui->overlay == PD_OVERLAY_MORE) {
        ui_more_page(ui, c, g);
    } else if (g->blocked && ui->tab != PD_TAB_SETTINGS && !ui->content) {
        ui_blocked(ui, c, g, host); // every tab but SETTINGS, the app's BlockedView
    } else if (ui->tab == PD_TAB_BATTLE && ui->battleSource) {
        ui_battle_tab(ui, c, g, s);
    } else if (ui->tab == PD_TAB_ACHIEVEMENTS) {
        // Before ui->content: the DS companion draws its own tabs, and its ACHIEVEMENTS is this shared one.
        ui_achievements_tab(ui, c, host);
    } else if (ui->tab == PD_TAB_HUNT) {
        ui_hunt_tab(ui, c, g, s, host);
    } else if (ui->tab == PD_TAB_MISSIONS) {
        ui_missions_tab(ui, c, g);
    } else if (ui->tab == PD_TAB_NUZLOCKE) {
        // The same, for the DS companion's NUZLOCKE (it tracks its own save).
        ui_nuzlocke_tab(ui, c, g, host);
    } else if (ui->content) {
        // A backend's own tab content (libretro's DS companion) inside the shared frame and bar.
        ui->content(ui->contentCtx, ui, c);
    } else if (ui->tab == PD_TAB_HOME && !ui->content) {
        ui_home_tab(ui, c, g, s, host);
    } else if (ui->tab == PD_TAB_SETTINGS) {
        ui_settings_tab(ui, c, g, s, host);
    } else if (!g->cfg && host && host->gameOptionCount > 0 && !host->gamePickDeclined) {
        ui_game_picker(ui, c, host, false); // an unknown build: which game is it a version of?
    } else if (!g->cfg) {
        ui_notice(c, "NOT SUPPORTED", g->unsupported ? g->unsupported : "", "SETTINGS has what was detected.");
    } else if (ui->tab == PD_TAB_PARTY) {
        ui_party_tab(ui, c, g, s, host);
    } else if (ui->tab == PD_TAB_BAG) {
        ui_bag_tab(ui, c, g, s, host);
    } else if (ui->tab == PD_TAB_MAP) {
        ui_map_tab(ui, c, g, s, host);
    } else if (ui->tab == PD_TAB_GUIDE) {
        ui_guide_tab(ui, c, g, s);
    } else if (ui->tab == PD_TAB_DEX) {
        ui_dex_tab(ui, c, g, s);
    } else if (ui->tab == PD_TAB_CARD) {
        ui_card_tab(ui, c, g, s);
    } else if (ui->tab == PD_TAB_STATES) {
        ui_states_tab(ui, c, host);
    } else if (ui->tab == PD_TAB_BOXES) {
        ui_boxes_tab(ui, c, g, s);
    } else {
        ui_battle_tab(ui, c, g, s);
    }
    // Overlays black out the whole companion, the bar too.
    c = &full;
    if (ui->overlay == PD_OVERLAY_PLACES) {
        ui_places_overlay(ui, c, g);
    } else if (ui->overlay == PD_OVERLAY_FLY) {
        ui_fly_overlay(ui, c);
    } else if (ui->overlay == PD_OVERLAY_GUIDE_NOTICE) {
        ui_guide_notice(ui, c);
    } else if (ui->overlay == PD_OVERLAY_SPOILER_ASK) {
        ui_spoil_ask(ui, c);
    } else if (ui->overlay == PD_OVERLAY_DEX_PICK) {
        ui_dex_pick_overlay(ui, c);
    } else if (ui->overlay == PD_OVERLAY_NUZ_PICK || ui->overlay == PD_OVERLAY_NUZ_CONFIRM) {
        ui_nuzlocke_overlay(ui, c);
    } else if (ui->overlay == PD_OVERLAY_PICK_GAME) {
        ui_game_picker(ui, c, host, true);
    } else if (ui->overlay == PD_OVERLAY_WRONG_GAME) {
        ui_wrong_game(ui, c, host);
    } else if (ui->overlay != PD_OVERLAY_MORE) {
        ui_overlay(ui, c);
    }
    if (ui->keyFocus) focus_ring(ui, c);
    if (dexFont) pd_font_set(glyphs, glyphCount);
}

// The list a drag scrolls right now.
static int* scroll_target(struct pd_ui* ui) {
    if (ui->overlay == PD_OVERLAY_PLACES || ui->overlay == PD_OVERLAY_FLY) return &ui->placesScroll;
    if (ui->overlay == PD_OVERLAY_PICK_GAME || (ui->overlay == PD_OVERLAY_NONE && ui->pickerShown)) return &ui->pickerScroll;
    switch (ui->tab) {
    case PD_TAB_BAG: return &ui->bagScroll;
    case PD_TAB_DEX: return ui->dexOpen && ui->dexSection ? &ui->dexPageScroll : &ui->dexScroll;
    case PD_TAB_GUIDE: return &ui->guideScroll;
    case PD_TAB_NUZLOCKE: return &ui->nuzScroll;
    case PD_TAB_HUNT: return &ui->huntScroll;
    case PD_TAB_MISSIONS: return &ui->missionScroll;
    case PD_TAB_ACHIEVEMENTS: return ui->achOpen < 0 ? &ui->achScroll : NULL;
    case PD_TAB_SETTINGS: return &ui->settingsScroll;
    default: return NULL;
    }
}

bool pd_ui_tick(struct pd_ui* ui, unsigned ms) {
    // The MAP cursor swaps sizes every 20 GBA frames, like the game's.
    bool redraw = ui_card_tick(ui, ms);
    ui->blinkMs += ms;
    if (ui->blinkMs < 333) return redraw;
    ui->blinkMs %= 333;
    ui->mapBlink = !ui->mapBlink;
    return redraw || (ui->tab == PD_TAB_MAP && ui->overlay == PD_OVERLAY_NONE);
}

static void close_overlay(struct pd_ui* ui, enum pd_action action) {
    ui->overlay = PD_OVERLAY_NONE;
    if (action != PD_ACTION_NONE) ui->action = action;
}

bool ui_summary_learn(struct pd_ui* ui) {
    if (!ui->handheldParty || ui->summarySlot < 0 || !ui->summaryCanLearn) return false;
    ui->summaryLearn = !ui->summaryLearn;
    ui->summaryStats = ui->summaryInfo = false;
    ui->summaryCenter = 0;
    ui->summaryLearnRow = 0;
    return true;
}

static void act(struct pd_ui* ui, int id) {
    ui->settingsRail = -1;
    if ((ui->overlay == PD_OVERLAY_PICK_GAME || (ui->overlay == PD_OVERLAY_NONE && ui->pickerShown)) &&
        ui_game_picker_act(ui, id, ui->pickerCount))
        return;
    if (ui_wrong_game_act(ui, id)) return;
    if (id == HIT_BLOCKED_LINK) {
        ui->action = PD_ACTION_BLOCKED_LINK;
        return;
    }
    if (ui_spoil_act(ui, id) || ui_hunt_act(ui, id) || ui_missions_act(ui, id) || ui_map_act(ui, id) || ui_dex_act(ui, id) || ui_nuzlocke_act(ui, id) || ui_achievements_act(ui, id) || ui_guide_act(ui, id) || ui_battle_act(ui, id) || ui_card_act(ui, id) ||
        ui_battle_controls_act(ui, id, ui->drawn) || ui_states_act(ui, id) || ui_boxes_act(ui, id, ui->drawn) ||
        ui_bag_act(ui, id, ui->drawn)) {
        return;
    }
    // MORE is a page under the tab bar: a chip leaves it.
    if (ui->overlay == PD_OVERLAY_MORE && (id == HIT_MORE_TAB_BAR || id == HIT_MORE || (id >= HIT_TAB && id < HIT_TAB + PD_TAB_COUNT)))
        ui->overlay = id == HIT_MORE ? PD_OVERLAY_MORE : PD_OVERLAY_NONE;
    if (ui->overlay == PD_OVERLAY_TAB_BAR || ui->overlay == PD_OVERLAY_HUD || ui->overlay == PD_OVERLAY_MORE) {
        if (id >= HIT_OPTION && id < HIT_OPTION + UI_BAR_CHOICES) {
            ui_toggle_act(ui, id - HIT_OPTION);
        } else if (id == HIT_NO || id == HIT_SCRIM || id == HIT_MORE) {
            close_overlay(ui, PD_ACTION_NONE);
        }
        return;
    }
    if (ui->overlay != PD_OVERLAY_NONE) {
        if (id >= HIT_OPTION && id < HIT_OPTION + 16) {
            int i = id - HIT_OPTION;
            if (ui->overlay == PD_OVERLAY_PICK_MISSION_FILTER) { // not a setting: the list's own, kept while it runs
                if (i < 4) {
                    ui->missionFilter = i;
                    ui->missionScroll = 0;
                    ui->missionOpen = -1;
                }
                close_overlay(ui, PD_ACTION_NONE);
                return;
            }
            if (ui->overlay == PD_OVERLAY_PICK_THEME) {
                int n = 0;
                time_t now = time(NULL);
                const struct pd_theme* old = pd_theme_current(ui->settings);
                for (int k = 0; k < pd_theme_count; k++) {
                    if (!pd_theme_available(&pd_themes[k], now)) continue;
                    if (n++ == i) {
                        // A seasonal theme remembers the year-round one under it, for when its window closes.
                        if (pd_themes[k].seasonal && old && !old->seasonal) ui->settings->themeBefore = old->id;
                        ui->settings->theme = pd_themes[k].id;
                    }
                }
            }
            if (ui->overlay == PD_OVERLAY_PICK_SCREEN) ui->settings->screenMode = i + (ui->pixelOff ? 1 : 0);
            if (ui->overlay == PD_OVERLAY_PICK_FF && i < PD_FF_CHOICES) ui->settings->ffSpeed = PD_FF_SPEEDS[i];
            if (ui->overlay == PD_OVERLAY_PICK_ASPECT && i < PD_ASPECTS) ui->settings->aspect = i;
            if (ui->overlay == PD_OVERLAY_PICK_ZOOM && i < ui->zoomCount) ui->settings->zoom = i;
            if (ui->overlay == PD_OVERLAY_PICK_VIEW) pd_view_set(ui->settings, i, ui->viewExpand);
            if (ui->overlay == PD_OVERLAY_PICK_BATTLE_VIEW && i < 3) ui->settings->battleView = i;
            if (ui->overlay == PD_OVERLAY_PICK_GAME_CLOCK && i < 4) ui->settings->gameClock = i;
            if (ui->overlay == PD_OVERLAY_PICK_SIDE_BARS && i < (ui->barStyles ? PD_BARS_OFFERED : 3)) ui->settings->sideBars = ui->barStyles ? PD_BARS_ORDER[i] : i;
            if (ui->overlay == PD_OVERLAY_PICK_MAP_OPENS && i < 3) {
                ui->settings->mapOpensOn = i;
                ui->areaPickShow = -1; // the new pick shows at once
            }
            if (ui->overlay == PD_OVERLAY_PICK_FF_MUSIC && i < 3) {
                ui->settings->ffMusicOff = i == 2;
                if (i < 2) ui->settings->ffMusicSteady = i == 0;
            }
            if (ui->overlay == PD_OVERLAY_PICK_SPEED) ui->settings->gameSpeed = i;
            if (ui->overlay == PD_OVERLAY_PICK_FONT_TYPE && i < PD_FONT_TYPES) pd_font_type_pick(ui->settings, i);
            if (ui->overlay == PD_OVERLAY_PICK_FONT_SIZE && i < PD_FONT_SIZES) ui->settings->fontSize = PD_FONT_SIZE_PERCENT[i];
            if (ui->overlay == PD_OVERLAY_PICK_SCENE && i < PD_SCENE_SPEED_COUNT) ui->settings->sceneSpeed[ui->scenePick] = i;
            if (ui->overlay == PD_OVERLAY_PICK_VOLUME) ui->settings->gameVolume = (i + 1) * 20;
            if (ui->overlay == PD_OVERLAY_PICK_FLY_ON && i < 4) ui->settings->flightVehicle = i;
            if (ui->overlay == PD_OVERLAY_PICK_RIDE_ON && i < 3) ui->settings->rideVehicle = i;
            if (ui->overlay == PD_OVERLAY_PICK_PLAYER_LOOK) {
                // OFF, then the offered heroes in order, then the party's Pokémon.
                int look = 0, n = 0;
                for (int k = 0; k < 8 && i > 0; k++)
                    if ((ui->playerLooks >> k & 1) && ++n == i) look = k + 1;
                for (int k = 0; k < ui->lookMonCount && i > 0 && !look; k++)
                    if (++n == i) look = PD_LOOK_MON + ui->lookMons[k];
                ui->settings->playerLook = look;
            }
            if (ui->overlay == PD_OVERLAY_PICK_SHINY_ODDS && i < PD_SHINY_ODDS_CHOICES) ui->settings->shinyOdds = i;
            if (ui->overlay == PD_OVERLAY_PICK_LANGUAGE && i <= PD_LANGS) ui->settings->language = i == 0 ? PD_LANG_AUTO : i - 1;
            close_overlay(ui, PD_ACTION_SETTINGS_CHANGED);
        } else if (id == HIT_YES && ui->overlay == PD_OVERLAY_CONFIRM_RESET) {
            pd_settings_defaults(ui->settings);
            close_overlay(ui, PD_ACTION_SETTINGS_CHANGED);
        } else if (id == HIT_YES && ui->overlay == PD_OVERLAY_CONFIRM_FORGET) {
            ui->summaryCenter = 0;
            close_overlay(ui, PD_ACTION_CENTER_FORGET);
        } else if (id == HIT_YES) {
            enum pd_action a = ui->overlay == PD_OVERLAY_CONFIRM_SAVE ? PD_ACTION_SAVE_STATE
                : ui->overlay == PD_OVERLAY_CONFIRM_LOAD ? PD_ACTION_LOAD_STATE
                : ui->overlay == PD_OVERLAY_CONFIRM_LEAVE ? PD_ACTION_LEAVE_GAME
                : ui->overlay == PD_OVERLAY_CONFIRM_RESTART ? PD_ACTION_RESTART_GAME
                : ui->overlay == PD_OVERLAY_CONFIRM_RETRY ? PD_ACTION_BOSS_RETRY : PD_ACTION_NONE;
            close_overlay(ui, a);
        } else if (id == HIT_NO || id == HIT_SCRIM) {
            close_overlay(ui, PD_ACTION_NONE);
        }
        return;
    }
    if (id == HIT_SHOULDER_L || id == HIT_SHOULDER_R) {
        pd_ui_next_tab(ui, id == HIT_SHOULDER_L ? -1 : 1);
    } else if (id == HIT_HOME) {
        // The house chip: HOME's own page, the first tab.
        ui->tab = PD_TAB_HOME;
        ui->overlay = PD_OVERLAY_NONE;
        ui->summarySlot = -1;
        ui->summaryMove = -1;
        ui->moreOpened = false;
    } else if (id == HIT_HOME_MAP || id == HIT_HOME_TRAINER ||
               (id >= HIT_HOME_SHORTCUT && id < HIT_HOME_SHORTCUT + PD_TAB_COUNT)) {
        enum pd_tab to = id == HIT_HOME_MAP ? PD_TAB_MAP : id == HIT_HOME_TRAINER
            ? (ui_tab_available(ui, ui->drawnGame, PD_TAB_CARD) ? PD_TAB_CARD : PD_TAB_DEX)
            : (enum pd_tab) (id - HIT_HOME_SHORTCUT);
        if (ui_tab_available(ui, ui->drawnGame, to)) {
            ui->tab = to;
            ui->overlay = PD_OVERLAY_NONE;
            ui->summarySlot = -1;
            ui->summaryMove = -1;
            ui->homeReturn = true;
        }
    } else if (id >= HIT_TAB && id < HIT_TAB + PD_TAB_COUNT) {
        ui->tab = (enum pd_tab) (id - HIT_TAB);
        ui->homeReturn = false;
        ui->summarySlot = -1;
        ui->summaryMove = -1;
        ui->moreOpened = false;
        // BATTLE VIEW: the tab opens on what it says.
        if (ui->tab == PD_TAB_BATTLE) {
            ui->battlePane = ui->settings && ui->settings->battleView == 2 && ui_battle_info_on(ui) ? 1 : 0;
            ui->battleInfoOpen = ui->settings && ui->settings->battleView != 0 && ui_battle_info_on(ui);
        }
    } else if (id == HIT_MORE) {
        ui->overlay = ui->overlay == PD_OVERLAY_MORE ? PD_OVERLAY_NONE : PD_OVERLAY_MORE;
    } else if (id == HIT_MORE_TAB_BAR) {
        ui->tab = PD_TAB_SETTINGS;
        ui->overlay = PD_OVERLAY_TAB_BAR;
    } else if (id >= HIT_SETTINGS_GROUP && id < HIT_SETTINGS_GROUP + 10) {
        ui_settings_group(ui, id - HIT_SETTINGS_GROUP);
    } else if (id == HIT_SETTING + SETTING_TAB_BAR) {
        ui->overlay = PD_OVERLAY_TAB_BAR;
    } else if (id == HIT_SETTING + SETTING_HUD) {
        ui->overlay = PD_OVERLAY_HUD;
    } else if (id == HIT_SETTING + SETTING_FF_TOGGLE) {
        ui->action = PD_ACTION_TOGGLE_FF;
    } else if (id == HIT_SETTING + SETTING_GAME_SPEED) {
        ui->overlay = PD_OVERLAY_PICK_SPEED;
    } else if (id == HIT_SETTING + SETTING_VOLUME) {
        ui->overlay = PD_OVERLAY_PICK_VOLUME;
    } else if (id == HIT_SETTING + SETTING_THEME) {
        ui->overlay = PD_OVERLAY_PICK_THEME;
    } else if (id >= HIT_SETTING + SETTING_SCENE && id < HIT_SETTING + SETTING_SCENE + PD_SCENES) {
        ui->scenePick = id - HIT_SETTING - SETTING_SCENE;
        ui->overlay = PD_OVERLAY_PICK_SCENE;
    } else if (id == HIT_SETTING + SETTING_NUZLOCKE) {
        ui->action = PD_ACTION_NUZLOCKE_TOGGLE;
    } else if (id == HIT_SETTING + SETTING_FLY_ON) {
        ui->overlay = PD_OVERLAY_PICK_FLY_ON;
    } else if (id == HIT_SETTING + SETTING_PLAYER_LOOK) {
        ui->overlay = PD_OVERLAY_PICK_PLAYER_LOOK;
    } else if (id == HIT_SETTING + SETTING_RIDE_ON) {
        ui->overlay = PD_OVERLAY_PICK_RIDE_ON;
    } else if (id == HIT_SETTING + SETTING_SHINY_ODDS) {
        ui->overlay = PD_OVERLAY_PICK_SHINY_ODDS;
    } else if (id == HIT_SETTING + SETTING_PLAYS_AS) {
        ui->overlay = PD_OVERLAY_PICK_GAME;
        ui->pickerScroll = 0;
    } else if (id == HIT_SETTING + SETTING_LANGUAGE) {
        ui->overlay = PD_OVERLAY_PICK_LANGUAGE;
    } else if (id == HIT_SETTING + SETTING_RESUME) {
        ui->settings->autoResume = !ui->settings->autoResume;
        ui->action = PD_ACTION_SETTINGS_CHANGED;
    } else if (id == HIT_SETTING + SETTING_TIPS) {
        ui->settings->tips = !ui->settings->tips;
        ui->action = PD_ACTION_SETTINGS_CHANGED;
    } else if (id == HIT_SETTING + SETTING_DISCORD) {
        ui->action = PD_ACTION_OPEN_DISCORD;
    } else if (id == HIT_SETTING + SETTING_BUG_REPORT) {
        ui->action = PD_ACTION_OPEN_BUG_REPORT;
    } else if (id == HIT_SETTING + SETTING_HELP) {
        ui->action = PD_ACTION_OPEN_HELP;
    } else if (id == HIT_SETTING + SETTING_DARK || id == HIT_SETTING + SETTING_FF_MODE || id == HIT_SETTING + SETTING_CHEATS) {
        bool* flag = id == HIT_SETTING + SETTING_DARK ? &ui->settings->darkMode :
            id == HIT_SETTING + SETTING_FF_MODE ? &ui->settings->ffNormal : &ui->settings->cheats;
        *flag = !*flag;
        if (flag == &ui->settings->darkMode) ui->settings->darkAuto = false; // a pick of its own: no longer the system's
        ui->action = PD_ACTION_SETTINGS_CHANGED;
    } else if (id == HIT_SETTING + SETTING_FF_MUSIC) {
        if (ui->ffSteadyAvailable) { // three choices: a pick-list
            ui->overlay = PD_OVERLAY_PICK_FF_MUSIC;
        } else {
            ui->settings->ffMusicOff = !ui->settings->ffMusicOff;
            ui->action = PD_ACTION_SETTINGS_CHANGED;
        }
    } else if (id == HIT_SETTING + SETTING_FONT_TYPE && pd_modern_installed()) {
        ui->overlay = PD_OVERLAY_PICK_FONT_TYPE;
    } else if (id == HIT_SETTING + SETTING_FONT_SIZE) {
        ui->overlay = PD_OVERLAY_PICK_FONT_SIZE;
    } else if (id == HIT_SETTING + SETTING_FONT_TYPE) {
        // Two values: a tap flips it, as the app's pick-list would with two (the host draws the next frame in it).
        ui->settings->fontPixel = !ui->settings->fontPixel;
        ui->action = PD_ACTION_SETTINGS_CHANGED;
    } else if (id >= HIT_SETTING + SETTING_PAGE_QOL && id <= HIT_SETTING + SETTING_PAGE_DISPLAY) {
        // A page off HOME (the desktop cores'): its rows alone, from the top; BACK or its title comes back.
        ui->settingsHomeScroll = ui->settingsScroll;
        ui->settingsPage = 1 + id - (HIT_SETTING + SETTING_PAGE_QOL);
        ui->settingsScroll = 0;
        ui->settingsNavId = -1;
        ui->settingsRail = -1;
    } else if (id == HIT_SETTING + SETTING_PAGE_BACK) {
        pd_ui_settings_page_back(ui);
    } else if (id == HIT_SETTING + SETTING_GROUP_TABS) {
        ui->settings->noGroupTabs = !ui->settings->noGroupTabs;
        ui->action = PD_ACTION_SETTINGS_CHANGED;
    } else if (id == HIT_SETTING + SETTING_IN_GAME) {
        ui->settings->myThemeInGame = !ui->settings->myThemeInGame;
        ui->action = PD_ACTION_SETTINGS_CHANGED;
    } else if (id == HIT_SETTING + SETTING_APP_VIEW) {
        // VIEW: MODERN puts its own font on, RETRO gives back the one before (the app's AppViews).
        pd_view_pick(ui->settings, !ui->settings->viewModern);
        ui->action = PD_ACTION_SETTINGS_CHANGED;
    } else if (id == HIT_SETTING + SETTING_RESET) {
        ui->overlay = PD_OVERLAY_CONFIRM_RESET;
    } else if (id == HIT_SETTING + SETTING_RESTART) {
        ui->overlay = PD_OVERLAY_CONFIRM_RESTART;
    } else if (id == HIT_SETTING + SETTING_BATTLE_VIEW) {
        ui->overlay = PD_OVERLAY_PICK_BATTLE_VIEW;
    } else if (id == HIT_SETTING + SETTING_GAME_CLOCK) {
        ui->overlay = PD_OVERLAY_PICK_GAME_CLOCK;
    } else if (id == HIT_SETTING + SETTING_MAP_OPENS_ON) {
        ui->overlay = PD_OVERLAY_PICK_MAP_OPENS;
    } else if (id == HIT_SETTING + SETTING_SETTINGS_FOR) {
        ui->action = PD_ACTION_SETTINGS_SCOPE;
    } else if (id == HIT_SETTING + SETTING_RESET_GAME) {
        ui->action = PD_ACTION_SETTINGS_RESET_GAME;
    } else if (id == HIT_SETTING + SETTING_MAP_ITEMS) {
        ui->settings->mapItems = !ui->settings->mapItems;
        ui->action = PD_ACTION_SETTINGS_CHANGED;
    } else if (id == HIT_SETTING + SETTING_SPOILERS) {
        pd_spoil.choice = pd_spoil_hiding() ? PD_SPOIL_SHOW : PD_SPOIL_HIDE;
        pd_spoil.dirty = true;
    } else if (id == HIT_SETTING + SETTING_SIDE_BARS) {
        ui->overlay = PD_OVERLAY_PICK_SIDE_BARS;
    } else if (id == HIT_SETTING + SETTING_LOOK_AROUND) {
        ui->settings->lookAround = !ui->settings->lookAround;
        ui->action = PD_ACTION_SETTINGS_CHANGED;
    } else if (id == HIT_SETTING + SETTING_EXPAND_MENUS) {
        ui->settings->expandMenus = !ui->settings->expandMenus;
        ui->action = PD_ACTION_SETTINGS_CHANGED;
    } else if (id == HIT_SETTING + SETTING_FOE_IVS) {
        ui->settings->showFoeIvs = !ui->settings->showFoeIvs;
        ui->action = PD_ACTION_SETTINGS_CHANGED;
    } else if (id == HIT_SETTING + SETTING_RA_POPUPS || id == HIT_SETTING + SETTING_RA_PROGRESS) {
        ui->action = PD_ACTION_RA_POPUPS;
        ui->actionSlot = id == HIT_SETTING + SETTING_RA_PROGRESS;
    } else if (id == HIT_SETTING + SETTING_MUTE || id == HIT_SETTING + SETTING_WILD || id == HIT_SETTING + SETTING_AUTO_RUN ||
               id == HIT_SETTING + SETTING_RUN_INDOORS || id == HIT_SETTING + SETTING_HINTS || id == HIT_SETTING + SETTING_ONE_TAP ||
               id == HIT_SETTING + SETTING_BATTLE_STYLE || id == HIT_SETTING + SETTING_BATTLE_INFO ||
               id == HIT_SETTING + SETTING_FLY_STYLE ||
               id == HIT_SETTING + SETTING_FLIGHT_AREA || id == HIT_SETTING + SETTING_REUSABLE_TMS ||
               id == HIT_SETTING + SETTING_INSTANT_TEXT || id == HIT_SETTING + SETTING_AUTO_REFILL ||
               id == HIT_SETTING + SETTING_LOW_HP_BEEP || id == HIT_SETTING + SETTING_FIELD_POISON ||
               id == HIT_SETTING + SETTING_SHINY_ALERT || id == HIT_SETTING + SETTING_TRADE_EVOS ||
               id == HIT_SETTING + SETTING_UNCAUGHT_ALERT ||
               id == HIT_SETTING + SETTING_QUICK_HATCH || id == HIT_SETTING + SETTING_UNDO_TURN || id == HIT_SETTING + SETTING_WILD_PIN || id == HIT_SETTING + SETTING_DAY_NIGHT || id == HIT_SETTING + SETTING_FOLLOWER || id == HIT_SETTING + SETTING_TEXT_LOOK || id == HIT_SETTING + SETTING_RIVAL_LOOK ||
               id == HIT_SETTING + SETTING_REWIND || id == HIT_SETTING + SETTING_NO_HMS ||
               id == HIT_SETTING + SETTING_EXP_SHARE || id == HIT_SETTING + SETTING_LEVEL_CAP ||
               id == HIT_SETTING + SETTING_BOSS_RETRY ||
               id == HIT_SETTING + SETTING_HEAL_PARTY || id == HIT_SETTING + SETTING_RUNNING_SHOES ||
               id == HIT_SETTING + SETTING_HIDE_BATTLE_MENU || id == HIT_SETTING + SETTING_LAST_BALL || id == HIT_SETTING + SETTING_GUIDE_HINTS ||
               id == HIT_SETTING + SETTING_TURBO_A || id == HIT_SETTING + SETTING_TURBO_B ||
               id == HIT_SETTING + SETTING_BATTLE_COACH || id == HIT_SETTING + SETTING_ALWAYS_CATCH ||
               id == HIT_SETTING + SETTING_HINTS_ON_GAME ||
               id == HIT_SETTING + SETTING_EASY_FISHING) {
        struct pd_settings* st = ui->settings;
        bool* flag = id == HIT_SETTING + SETTING_MUTE ? &st->gameMuted : id == HIT_SETTING + SETTING_WILD ? &st->wildOff
            : id == HIT_SETTING + SETTING_AUTO_RUN ? &st->autoRun : id == HIT_SETTING + SETTING_RUN_INDOORS ? &st->runIndoors
            : id == HIT_SETTING + SETTING_HINTS ? &st->hideHints : id == HIT_SETTING + SETTING_ONE_TAP ? &st->oneTapMoves
            : id == HIT_SETTING + SETTING_BATTLE_INFO ? &st->noBattleInfo
            : id == HIT_SETTING + SETTING_FLY_STYLE ? &st->flyClassic : id == HIT_SETTING + SETTING_FLIGHT_AREA ? &st->flightAnywhere
            : id == HIT_SETTING + SETTING_REUSABLE_TMS ? &st->reusableTms
            : id == HIT_SETTING + SETTING_INSTANT_TEXT ? &st->instantText : id == HIT_SETTING + SETTING_AUTO_REFILL ? &st->autoRefill
            : id == HIT_SETTING + SETTING_LOW_HP_BEEP ? &st->lowHpBeep : id == HIT_SETTING + SETTING_FIELD_POISON ? &st->fieldPoison
            : id == HIT_SETTING + SETTING_SHINY_ALERT ? &st->shinyAlert : id == HIT_SETTING + SETTING_TRADE_EVOS ? &st->tradeEvos
            : id == HIT_SETTING + SETTING_UNCAUGHT_ALERT ? &st->uncaughtAlert
            : id == HIT_SETTING + SETTING_QUICK_HATCH ? &st->quickHatch : id == HIT_SETTING + SETTING_UNDO_TURN ? &st->undoTurn
            : id == HIT_SETTING + SETTING_WILD_PIN ? &st->wildPin
            : id == HIT_SETTING + SETTING_DAY_NIGHT ? &st->dayNight
            : id == HIT_SETTING + SETTING_FOLLOWER ? &st->follower
            : id == HIT_SETTING + SETTING_TEXT_LOOK ? &st->textLook : id == HIT_SETTING + SETTING_RIVAL_LOOK ? &st->rivalLook
            : id == HIT_SETTING + SETTING_REWIND ? &st->rewind
            : id == HIT_SETTING + SETTING_NO_HMS ? &st->noHms : id == HIT_SETTING + SETTING_EXP_SHARE ? &st->expShare
            : id == HIT_SETTING + SETTING_LEVEL_CAP ? &st->levelCap
            : id == HIT_SETTING + SETTING_BOSS_RETRY ? &st->bossRetry : id == HIT_SETTING + SETTING_HEAL_PARTY ? &st->healParty
            : id == HIT_SETTING + SETTING_RUNNING_SHOES ? &st->runningShoes : id == HIT_SETTING + SETTING_HIDE_BATTLE_MENU ? &st->hideBattleMenu
            : id == HIT_SETTING + SETTING_GUIDE_HINTS ? &st->noGuideHints
            : id == HIT_SETTING + SETTING_LAST_BALL ? &st->lastBall : id == HIT_SETTING + SETTING_TURBO_A ? &st->turboA
            : id == HIT_SETTING + SETTING_TURBO_B ? &st->turboB
            : id == HIT_SETTING + SETTING_ALWAYS_CATCH ? &st->alwaysCatch : id == HIT_SETTING + SETTING_EASY_FISHING ? &st->easyFishing
            : id == HIT_SETTING + SETTING_BATTLE_COACH ? &st->battleCoach
            : id == HIT_SETTING + SETTING_HINTS_ON_GAME ? &st->noGameHints
            : &st->battleGen5;
        *flag = !*flag;
        ui->action = PD_ACTION_SETTINGS_CHANGED;
    } else if (id == HIT_FF) {
        ui->action = PD_ACTION_TOGGLE_FF;
    } else if (id == HIT_SUMMARY_EVOLVE) {
        ui->action = PD_ACTION_TRADE_EVOLVE;
    } else if (id == HIT_SUMMARY_HATCH) {
        ui->action = PD_ACTION_QUICK_HATCH;
    } else if (id == HIT_SUMMARY_SWITCH) {
        ui->summarySwitching = true;
    } else if (id == HIT_SWITCH_CANCEL) {
        ui->summarySwitching = false;
    } else if (ui->summarySwitching && id >= HIT_SLOT && id < HIT_SLOT + PD_PARTY_SIZE) {
        // SWITCH's pick: the Pokemon tapped trades places with the summary's (itself = nothing to do).
        ui->summarySwitching = false;
        if (id - HIT_SLOT != ui->summarySlot) {
            ui->switchFrom = ui->summarySlot;
            ui->switchTo = id - HIT_SLOT;
            ui->action = PD_ACTION_PARTY_SWAP;
        }
    } else if (id >= HIT_SLOT && id < HIT_SLOT + PD_PARTY_SIZE) {
        if (ui->tab == PD_TAB_HOME) {
            ui->tab = PD_TAB_PARTY;
            ui->homeReturn = true;
        }
        ui->summarySlot = id - HIT_SLOT;
        ui->summaryStats = ui->summaryInfo = ui->summaryLearn = false;
        ui->summaryCenter = 0;
        ui->summaryLearnRow = ui->summaryMoveRow = 0;
        ui->summaryMove = -1;
    } else if (id >= HIT_SUMMARY_MON && id < HIT_SUMMARY_MON + PD_PARTY_SIZE) {
        ui->summarySlot = id - HIT_SUMMARY_MON;
        if (ui->summaryCenter == 2) ui->summaryCenter = 1;
        ui->summaryLearnRow = ui->summaryMoveRow = 0;
        ui->summaryMove = -1;
    } else if (id >= HIT_SUMMARY_MOVE && id < HIT_SUMMARY_MOVE + PD_NUM_MOVES) {
        ui->summaryMove = id - HIT_SUMMARY_MOVE;
        ui->summaryMoveRow = ui->summaryMove;
    } else if (id == HIT_SUMMARY_LEARN) {
        ui->summaryMove = -1;
        ui_summary_learn(ui);
    } else if (id == HIT_SUMMARY_STATS) {
        ui->summaryMove = -1;
        ui->summaryStats = !ui->summaryStats;
        ui->summaryInfo = ui->summaryLearn = false;
        ui->summaryCenter = 0;
    } else if (id == HIT_SUMMARY_INFO) {
        ui->summaryMove = -1;
        ui->summaryInfo = !ui->summaryInfo;
        ui->summaryStats = ui->summaryLearn = false;
        ui->summaryCenter = 0;
    } else if (id == HIT_SUMMARY_CENTER) {
        ui->summaryMove = -1;
        ui->summaryCenter = ui->summaryCenter ? 0 : 1;
        ui->summaryStats = ui->summaryInfo = ui->summaryLearn = false;
    } else if (id == HIT_CENTER_HEAL) {
        ui->action = PD_ACTION_CENTER_HEAL;
    } else if (id == HIT_CENTER_RELEARN) {
        ui->action = PD_ACTION_CENTER_RELEARN;
    } else if (id == HIT_CENTER_NICKNAME) {
        ui->action = PD_ACTION_CENTER_NICKNAME;
    } else if (id == HIT_CENTER_FORGET) {
        ui->summaryCenter = 2;
    } else if (id >= HIT_CENTER_MOVE && id < HIT_CENTER_MOVE + PD_NUM_MOVES) {
        ui->centerMove = id - HIT_CENTER_MOVE;
        ui->overlay = PD_OVERLAY_CONFIRM_FORGET;
    } else if (id == HIT_SUMMARY_TAKE) {
        ui->action = PD_ACTION_ITEM_TAKE;
    } else if (id == HIT_BACK) {
        pd_ui_back(ui);
    } else if (id >= HIT_BAG_TAB && id < HIT_BAG_LIST) {
        ui->bagPocket = id - HIT_BAG_TAB;
        ui->bagSelected = -1;
        ui->bagScroll = 0;
    } else if (id >= HIT_BAG_ROW && id < HIT_BAG_ROW_END) {
        ui->bagSelected = id - HIT_BAG_ROW;
    } else if (id == HIT_SETTING + SETTING_FILTER) {
        ui->settings->lcdFilter = !ui->settings->lcdFilter;
        ui->action = PD_ACTION_SETTINGS_CHANGED;
    } else if (id == HIT_SETTING + SETTING_QUICK_MENU) {
        ui->settings->quickGrid = !ui->settings->quickGrid;
        ui->action = PD_ACTION_SETTINGS_CHANGED;
    } else if (id >= HIT_SETTING + SETTING_QUICK_BTN && id <= HIT_SETTING + SETTING_HUD_BTN) {
        cycle_button(ui->settings, id - HIT_SETTING);
        ui->action = PD_ACTION_SETTINGS_CHANGED;
    } else if (id == HIT_SETTING + SETTING_STATUS_BAR) {
        ui->settings->statusBar = !ui->settings->statusBar;
        ui->settings->statusBarSet = true;
        ui->action = PD_ACTION_SETTINGS_CHANGED;
    } else if (id == HIT_SETTING + SETTING_PERF) {
        ui->settings->showPerf = !ui->settings->showPerf;
        ui->action = PD_ACTION_SETTINGS_CHANGED;
    } else if (id >= HIT_SETTING + SETTING_CHEAT_HP && id <= HIT_SETTING + SETTING_CHEAT_MONEY) {
        ui->actionSlot = 1 << (id - HIT_SETTING - SETTING_CHEAT_HP);
        ui->action = PD_ACTION_BUILTIN_CHEAT;
    } else if (id == HIT_SETTING + SETTING_SPEED_CHIP) {
        ui->settings->speedChip = !ui->settings->speedChip;
        ui->action = PD_ACTION_SETTINGS_CHANGED;
    } else if (id == HIT_SETTING + SETTING_VIEW) {
        ui->overlay = PD_OVERLAY_PICK_VIEW;
    } else if (id == HIT_SETTING + SETTING_AUTO_ZOOM) {
        ui->settings->autoZoom = !ui->settings->autoZoom;
        ui->action = PD_ACTION_SETTINGS_CHANGED;
    } else if (id == HIT_SETTING + SETTING_AUTO_ZOOM_TEXT || id == HIT_SETTING + SETTING_AUTO_ZOOM_MENU ||
               id == HIT_SETTING + SETTING_AUTO_ZOOM_BATTLE || id == HIT_SETTING + SETTING_AUTO_ZOOM_OTHER) {
        int* v = id == HIT_SETTING + SETTING_AUTO_ZOOM_TEXT ? &ui->settings->autoZoomText
               : id == HIT_SETTING + SETTING_AUTO_ZOOM_MENU ? &ui->settings->autoZoomMenu
               : id == HIT_SETTING + SETTING_AUTO_ZOOM_BATTLE ? &ui->settings->autoZoomBattle : &ui->settings->autoZoomOther;
        // At 1x there is no step to keep: leave KEEP ZOOM out of the cycle until a step is chosen.
        do {
            *v = (*v + 1) % PD_AUTO_ZOOM_SCENES;
        } while (ui->settings->zoom <= 0 && *v == PD_AUTO_ZOOM_KEEP);
        ui->action = PD_ACTION_SETTINGS_CHANGED;
    } else if (id >= HIT_SETTING + SETTING_FRONT && id < HIT_SETTING + SETTING_FRONT_END) {
        ui->frontRow = id - (HIT_SETTING + SETTING_FRONT);
        ui->action = PD_ACTION_FRONT_ROW;
    } else if (id == HIT_SETTING + SETTING_ZOOM) {
        ui->overlay = PD_OVERLAY_PICK_ZOOM;
    } else if (id >= HIT_SETTING && id <= HIT_SETTING + SETTING_ASPECT) {
        static const enum pd_overlay OPENS[] = {
            [SETTING_SCREEN] = PD_OVERLAY_PICK_SCREEN,
            [SETTING_FF] = PD_OVERLAY_PICK_FF,
            [SETTING_SAVE_STATE] = PD_OVERLAY_CONFIRM_SAVE,
            [SETTING_LOAD_STATE] = PD_OVERLAY_CONFIRM_LOAD,
            [SETTING_LEAVE] = PD_OVERLAY_CONFIRM_LEAVE,
            [SETTING_ASPECT] = PD_OVERLAY_PICK_ASPECT,
        };
        // With ZOOM's steps (a host that has them), ASPECT is the app's EXPAND on / off: two values, so it
        // flips in place. A host without them keeps the pick-list.
        if (id == HIT_SETTING + SETTING_ASPECT && ui->zoomCount > 1) {
            ui->settings->aspect = ui->settings->aspect == PD_ASPECT_ORIGINAL ? PD_ASPECT_EXPAND : PD_ASPECT_ORIGINAL;
            ui->action = PD_ACTION_SETTINGS_CHANGED;
        } else {
            ui->overlay = OPENS[id - HIT_SETTING];
        }
    }
}

bool pd_ui_settings_control(struct pd_ui* ui, int dy, bool accept) {
    // Nothing pressed: the list stays where the pointer left it (a host calls this every frame; following the cursor
    // then pulled the list back from the rail's tap, the wheel and a drag on the desktop).
    if (!dy && !accept) return ui->settingsNavCount > 0;
    ui->settingsRail = -1;
    int count = ui->settingsNavCount, index = 0;
    while (index < count && ui->settingsNav[index].id != ui->settingsNavId) ++index;
    if (index == count) return false;
    index = pd_ui_list_step(index, count, dy);
    ui->settingsNavId = ui->settingsNav[index].id;
    ui->settingsScroll = ui_settings_follow(ui->settingsScroll, ui->settingsNav[index].top, ui->settingsNavHeight);
    if (accept) act(ui, ui->settingsNavId);
    return true;
}

/* A BUTTON row: the next button (X, Y, L2, R2, L3; the HUD's also NONE). A button another action already uses goes to
 * this one's old button, so no two actions ever share one; the HUD's NONE can't be handed to the other two. */
static void cycle_button(struct pd_settings* s, int row) {
    int* mine = row == SETTING_QUICK_BTN ? &s->quickBtn : row == SETTING_COMPANION_BTN ? &s->companionBtn : &s->hudBtn;
    int* all[3] = {&s->quickBtn, &s->companionBtn, &s->hudBtn};
    int old = *mine;
    for (int step = 1; step <= PD_BUTTONS; step++) {
        int next = (old + step) % PD_BUTTONS;
        if (next == PD_BTN_NONE && mine != &s->hudBtn) continue;
        int* other = NULL;
        for (int i = 0; i < 3; i++)
            if (all[i] != mine && *all[i] == next && next != PD_BTN_NONE) other = all[i];
        if (other && old == PD_BTN_NONE) continue;   // nothing to hand over
        if (other) *other = old;
        *mine = next;
        return;
    }
}

// The list under the stylus: the biggest part of a list (pd_hit.scroll) at the point - its whole box, not a row.
static bool scroll_area_at(struct pd_ui* ui, int x, int y) {
    const struct pd_hit* best = NULL;
    for (int i = 0; i < ui->hitCount; i++) {
        const struct pd_hit* h = &ui->hits[i];
        if (!h->scroll || x < h->x || x >= h->x + h->w || y < h->y || y >= h->y + h->h) continue;
        if (!best || h->w * h->h > best->w * best->h) best = h;
    }
    ui->scrollAreaW = 0;
    if (!best) return false;
    ui->scrollAreaX = best->x;
    ui->scrollAreaY = best->y;
    ui->scrollAreaW = best->w;
    ui->scrollAreaH = best->h;
    return true;
}

bool pd_ui_touch(struct pd_ui* ui, int x, int y, bool down) {
    ui->touchScrollOnly = false;
    if (down) {
        const struct pd_hit* h = hit_at(ui, x, y);
        int id = h ? h->id : -1;
        if (!ui->touching) {
            // A press shows on the element it starts on ...
            ui->touching = true;
            ui->dragging = false;
            ui->touchScroll = h && h->scroll;
            ui->touchX0 = x;
            ui->touchY0 = y;
            ui->touchLastY = y;
            ui->pressedId = id;
            // A box Pokémon can be dragged onto another slot of the same box (a swap when it is taken).
            ui->boxDragFrom = ui->boxDragTo = -1;
            if (ui->tab == PD_TAB_BOXES && !ui->boxSummary && ui->boxMoves && id >= HIT_BOX_SLOT &&
                id < HIT_BOX_SLOT + PD_BOX_SLOTS && ui->boxes && ui->boxes->has[id - HIT_BOX_SLOT]) {
                ui->boxDragFrom = ui->boxDragTo = id - HIT_BOX_SLOT;
            }
            ui->barDragging = id == HIT_SCROLL_BAR;
            if (!ui->barDragging) {
                // A row pressed in a list lights inside the list alone.
                ui->touchScrollOnly = id != -1 && ui->touchScroll && scroll_area_at(ui, x, y);
                return id != -1;
            }
        }
        // ... a box Pokémon with it: the slot under the stylus is where it would go.
        if (ui->boxDragFrom >= 0) {
            ui->touchLastY = y;
            const struct pd_hit* target = hit_at(ui, x, y);
            ui->boxDragTo = target && target->id >= HIT_BOX_SLOT && target->id < HIT_BOX_SLOT + PD_BOX_SLOTS
                ? target->id - HIT_BOX_SLOT : -1;
            if (abs(x - ui->touchX0) > DRAG_SLOP || abs(y - ui->touchY0) > DRAG_SLOP) ui->dragging = true;
            return true;
        }
        // ... a list's bar follows the stylus: the thumb's middle under it ...
        if (ui->barDragging) {
            int* scroll = scroll_target(ui), span = ui->barH - ui->barThumb;
            const bool first = ui->pressedId != -1;
            int was = scroll ? *scroll : 0;
            if (scroll && span > 0) *scroll = ui_clamp_scroll((y - ui->barY - ui->barThumb / 2) * ui->barMax / span, ui->barMax, 0);
            ui->pressedId = -1;
            if (first) {
                scroll_area_at(ui, ui->touchX0, ui->touchY0);
                return true;
            }
            if (!scroll || *scroll == was) return false;
            ui->touchScrollOnly = ui->scrollAreaW > 0;
            return true;
        }
        // ... a list scrolls under a drag ...
        if (ui->touchScroll && !ui->dragging && abs(y - ui->touchY0) > DRAG_SLOP) {
            // The pressed row lets go and the list moves: all of it inside the list.
            ui->dragging = true;
            ui->pressedId = -1;
            int* scroll = scroll_target(ui);
            if (scroll) *scroll -= y - ui->touchLastY;
            ui->touchLastY = y;
            ui->touchScrollOnly = scroll_area_at(ui, ui->touchX0, ui->touchY0);
            return true;
        }
        if (ui->dragging) {
            int* scroll = scroll_target(ui);
            // A stylus held still moves nothing: no redraw.
            if (y == ui->touchLastY || !scroll) return false;
            *scroll -= y - ui->touchLastY;
            ui->touchLastY = y;
            ui->touchScrollOnly = ui->scrollAreaW > 0;
            return true;
        }
        ui->touchLastY = y;
        // ... and sliding off an element cancels it; another is never picked up.
        if (ui->pressedId != -1 && id != ui->pressedId) {
            ui->pressedId = -1;
            ui->touchScrollOnly = ui->touchScroll && ui->scrollAreaW > 0;
            return true;
        }
        return false;
    }
    if (!ui->touching) return false;
    ui->touching = false;
    if (ui->boxDragFrom >= 0) {
        const int from = ui->boxDragFrom, to = ui->boxDragTo;
        ui->boxDragFrom = ui->boxDragTo = -1;
        ui->dragging = false;
        ui->pressedId = -1;
        if (to < 0) return true;
        if (to == from) {
            act(ui, HIT_BOX_SLOT + from);
            return true;
        }
        const char* why = ui->boxMoveTo
            ? ui->boxMoveTo(ui->boxMoveToCtx, ui->boxShown, from, ui->boxShown, to)
            : "Moving between box slots isn't available here.";
        snprintf(ui->boxMessage, sizeof ui->boxMessage, "%s", why ? why : "MOVED.");
        if (!why) ui->boxSlot = to;
        return true;
    }
    if (ui->barDragging) {
        ui->barDragging = false;
        return true;
    }
    if (ui->dragging) {
        ui->dragging = false;
        ui->touchScrollOnly = ui->scrollAreaW > 0;
        return true;
    }
    int id = ui->pressedId;
    ui->pressedId = -1;
    if (id == -1) return false;
    act(ui, id);
    return true;
}

bool pd_ui_wheel(struct pd_ui* ui, int x, int y, int notches) {
    // Only a list under the pointer scrolls (the same box a drag would); a notch is the D-pad's step through a list.
    if (!notches || !scroll_area_at(ui, x, y)) return false;
    // SETTINGS keeps its cursor's row in view every draw: a notch moves the cursor, as Up / Down do, and the list follows.
    if (ui->tab == PD_TAB_SETTINGS && ui->overlay == PD_OVERLAY_NONE && !ui->optionSource && ui->settingsNavCount > 0) {
        // The cursor's step is the D-pad's: +1 is down the list, -1 up.
        pd_ui_settings_control(ui, -notches, false);
        return true;
    }
    int* scroll = scroll_target(ui);
    if (!scroll) return false;
    const int was = *scroll;
    *scroll -= notches * 36;
    if (*scroll < 0) *scroll = 0;
    // The far end is the list's own (its draw clamps the scroll to its content).
    return *scroll != was;
}

void pd_ui_draw_scrolled(struct pd_ui* ui, struct pd_canvas* c, const struct pd_game* g,
                         const struct pd_snapshot* s, const struct pd_host_info* host) {
    if (ui->scrollAreaW <= 0 || ui->tab == PD_TAB_BATTLE) {
        pd_ui_draw(ui, c, g, s, host);
        return;
    }
    // A scrolled list sits inside its own filled window, which paints over the backdrop there: it isn't drawn under it.
    const bool keep = ui->keepBackdrop;
    ui->keepBackdrop = true;
    pd_canvas_limit(c, ui->scrollAreaX, ui->scrollAreaY, ui->scrollAreaW, ui->scrollAreaH);
    pd_ui_draw(ui, c, g, s, host);
    pd_canvas_unlimit(c);
    ui->keepBackdrop = keep;
}

int pd_ui_tab_menu_count(const struct pd_ui* ui) {
    enum pd_tab tabs[UI_BAR_CHOICES];
    if (ui->overlay == PD_OVERLAY_MORE) return ui_more_tabs(ui, ui->drawnGame, tabs);
    if (ui->overlay == PD_OVERLAY_TAB_BAR) return ui_configurable_tabs(ui, tabs);
    if (ui->overlay == PD_OVERLAY_HUD) return 4 + ui_hud_parts(ui); // HUD, LAYOUT, LOOK, SIZE, then the parts
    return 0;
}

void pd_ui_tab_menu_focus(struct pd_ui* ui, int row) {
    ui->pressedId = row >= 0 && row < pd_ui_tab_menu_count(ui) ? HIT_OPTION + row : -1;
}

void pd_ui_tab_menu_choose(struct pd_ui* ui, int row) {
    if (row >= 0 && row < pd_ui_tab_menu_count(ui)) ui_toggle_act(ui, row);
}

void pd_ui_next_tab(struct pd_ui* ui, int dir) {
    // MORE is a stop of its own (its chip sits on the bar whenever tabs are off it), and L / R go on from it.
    if (ui->overlay != PD_OVERLAY_NONE && ui->overlay != PD_OVERLAY_MORE) return;
    enum pd_tab order[PD_MAX_BAR_TABS + 3];
    int n = chips(ui, ui->drawnGame, order);
    // HOME is the bar's first stop, before PARTY (the app's HOME_TAB).
    if (ui->homeTab) {
        memmove(order + 1, order, (size_t) n * sizeof *order);
        order[0] = PD_TAB_HOME;
        n++;
    }
    enum pd_tab more[UI_BAR_CHOICES];
    const bool hasMore = ui_more_tabs(ui, ui->drawnGame, more) > 0;
    // From a tab under MORE (HOME's place took its bar slot), the next stop is MORE's own.
    const bool offBar = ui->tab != PD_TAB_SETTINGS && ui->tab != PD_TAB_HOME && !on_bar(ui, ui->tab);
    const enum pd_tab current = hasMore && (ui->overlay == PD_OVERLAY_MORE || ui->moreOpened || offBar)
        ? PD_TAB_COUNT : ui->tab;
    if (hasMore) order[n++] = PD_TAB_COUNT;
    order[n++] = PD_TAB_SETTINGS;
    int at = n - 1;
    for (int i = 0; i < n; i++)
        if (order[i] == current) at = i;
    const enum pd_tab next = order[(at + n + dir) % n];
    ui->overlay = next == PD_TAB_COUNT ? PD_OVERLAY_MORE : PD_OVERLAY_NONE;
    ui->tab = next == PD_TAB_COUNT ? PD_TAB_SETTINGS : next;
    ui->summarySlot = -1;
    ui->hiddenMenuCursor = -1;
    ui->moreOpened = false;
}

void pd_ui_focus_move(struct pd_ui* ui, int direction) {
    int cur = focus_index(ui, ui->focusId);
    if (cur < 0) {
        focus_resolve(ui);
        return;
    }
    const struct pd_hit* h = &ui->hits[cur];
    int best = -1, score = 1000000;
    for (int i = 0; i < ui->hitCount; i++) {
        const struct pd_hit* t = &ui->hits[i];
        if (i == cur || !focusable(t->id)) continue;
        int dx = (t->x + t->w / 2) - (h->x + h->w / 2), dy = (t->y + t->h / 2) - (h->y + h->h / 2);
        int along = direction == 2 ? -dx : direction == 3 ? dx : direction == 0 ? -dy : dy;
        int across = direction >= 2 ? abs(dy) : abs(dx);
        if (along > 0 && along + across * 4 < score) {
            best = i;
            score = along + across * 4;
        }
    }
    if (best >= 0) {
        ui->focusId = ui->hits[best].id;
    } else if (direction < 2) {
        // Nothing further that way on this screen: the list moves on.
        int* scroll = scroll_target(ui);
        if (scroll) *scroll += direction == 1 ? 36 : -36;
    }
}

void pd_ui_focus_press(struct pd_ui* ui) {
    if (focus_index(ui, ui->focusId) >= 0) act(ui, ui->focusId);
}

bool pd_ui_back(struct pd_ui* ui) {
    if (ui->itemPicking) {
        if (ui->itemMoveSlot >= 0) ui->itemMoveSlot = -1;
        else ui->itemPicking = false;
        return true;
    }
    // The GUIDE's notice: BACK is its GO BACK.
    if (ui->overlay == PD_OVERLAY_GUIDE_NOTICE) return ui_guide_act(ui, HIT_NOTICE_BACK);
    if (ui->tab == PD_TAB_HUNT && ui->overlay == PD_OVERLAY_NONE && ui_hunt_back(ui)) return true;
    // MISSIONS: BACK closes the opened mission first.
    if (ui->tab == PD_TAB_MISSIONS && ui->overlay == PD_OVERLAY_NONE && ui->missionOpen >= 0) {
        ui->missionOpen = -1;
        return true;
    }
    // WRONG GAME?: BACK keeps the pick, as the app's notice does when it's dismissed.
    if (ui->overlay == PD_OVERLAY_WRONG_GAME) return ui_wrong_game_act(ui, HIT_GAME_KEEP);
    // The SPOILERS question: BACK leaves it unanswered (asked again on a later start, as the app's running-out bar).
    if (ui->overlay == PD_OVERLAY_SPOILER_ASK) {
        ui->overlay = PD_OVERLAY_NONE;
        return true;
    }
    if (ui->overlay != PD_OVERLAY_NONE) {
        ui->overlay = PD_OVERLAY_NONE;
        return true;
    }
    if (ui->tab == PD_TAB_SETTINGS && ui->settingsPage) return pd_ui_settings_page_back(ui);
    if (*ui->boxMessage) {
        *ui->boxMessage = 0;
        return true;
    }
    if (ui->boxSwapPick) {
        ui->boxSwapPick = false;
        return true;
    }
    if (ui->tab == PD_TAB_BOXES && ui->boxSummary >= 0) {
        ui->boxSummary = -1;
        return true;
    }
    if (ui->summarySwitching) {
        ui->summarySwitching = false;
        return true;
    }
    if (ui->summaryMove >= 0) {
        ui->summaryMove = -1;
        return true;
    }
    if (ui->summaryCenter) { // FORGET's pick back to the services, the services back to the moves
        ui->summaryCenter = ui->summaryCenter == 2 ? 1 : 0;
        return true;
    }
    if (ui->summarySlot >= 0) {
        ui->summarySlot = -1;
        if (ui->homeReturn) {
            ui->tab = PD_TAB_HOME;
            ui->homeReturn = false;
        }
        return true;
    }
    if (ui->tab == PD_TAB_BAG && ui->bagSelected >= 0) {
        ui->bagSelected = -1;
        return true;
    }
    if (ui->tab == PD_TAB_ACHIEVEMENTS && ui->achOpen >= 0) {
        ui->achOpen = -1;
        return true;
    }
    if (ui->tab == PD_TAB_DEX && ui->dexOpen) {
        if (ui->handheldDex) ui->dexReturn = ui->dexOpen;
        ui->dexOpen = 0;
        return true;
    }
    if (ui->tab == PD_TAB_MAP && ui->areaPlace >= 0) { // a picked place's AREA map: back to the region map
        ui->areaPlace = ui->areaFloor = ui->areaMarker = -1;
        return true;
    }
    if (ui->tab == PD_TAB_MAP && (ui->mapSel >= 0 || ui->mapDungeon >= 0 || ui->mapPage >= 0)) {
        ui->mapSel = ui->mapDungeon = ui->mapPage = -1;
        return true;
    }
    // A tab's own level closes first, even when HOME's place pushed the tab under MORE.
    if (ui->tab == PD_TAB_GUIDE && ui->guideOpen >= 0) {
        ui->guideOpen = -1;
        ui->guideLevel = 0;
        return true;
    }
    // BACK from a tab opened from MORE returns there; the CARD opened from SETTINGS, to SETTINGS.
    if (ui->tab == PD_TAB_CARD && !on_bar(ui, PD_TAB_CARD) && !ui->moreOpened) {
        ui->tab = PD_TAB_SETTINGS;
        return true;
    }
    if (!on_bar(ui, ui->tab) && ui->tab != PD_TAB_SETTINGS && ui->tab != PD_TAB_HOME) {
        ui->overlay = PD_OVERLAY_MORE;
        return true;
    }
    if (ui->tab == PD_TAB_BATTLE && ui->battlePane) {
        ui->battlePane = 0;
        return true;
    }
    if (ui->tab == PD_TAB_BATTLE && ui->foeSelected >= 0) {
        ui->foeSelected = -1;
        return true;
    }
    return false;
}

enum pd_action pd_ui_take_action(struct pd_ui* ui) {
    enum pd_action a = ui->action;
    ui->action = PD_ACTION_NONE;
    return a;
}
