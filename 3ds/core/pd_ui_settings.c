// SETTINGS: what the companion knows about the game, then the options - and
// the black-out overlays they open: a pick-list for a multi-choice setting
// (the app's OptionSelector: never a row cycling through more than two
// values) and a YES / NO confirm (OptionConfirm).
#include "pd_modern.h"
#include <stdio.h>
#include <string.h>
#include <time.h>

#include "pd_ui_internal.h"
#include "pd_tr.h"
#include "pd_shiny_odds.h"

#define TITLE_H 24
#define LIST_Y (CONTENT_Y + TITLE_H + 4)

static const char* const SCREEN_NAMES[PD_SCREEN_MODES] = { "PIXEL 1x", "SHARP 1.25x", "SHARP 1.5x", "STRETCH" };
static const char* const ASPECT_NAMES[PD_ASPECTS] = { "ORIGINAL", "EXPAND", "ZOOM OUT" };
const char* const PD_GAME_SPEEDS[PD_GAME_SPEED_COUNT] = { "1x", "1.5x", "2x", "3x", "4x", "0.5x", "0.25x" };
const char* const PD_SCENE_SPEEDS[PD_SCENE_SPEED_COUNT] = { "SAME", "1x", "1.5x", "2x", "3x", "4x" };
static const char* const SCENE_NAMES[PD_SCENES] = { "BATTLE SPEED", "TEXT SPEED", "MENU SPEED", "BIKE SPEED", "SURF SPEED" };
static const char* const VOLUMES[5] = { "20%", "40%", "60%", "80%", "100%" };
// FLY ON (the app's FlightVehicle, linux/flight.h's enum flight_vehicle): the game's bird, or a vehicle with the player in it.
static const char* const FLY_ON_NAMES[4] = { "BIRD", "AIR BALLOON", "HELICOPTER", "ZEPPELIN" };
// BATTLE VIEW (the app's): what the BATTLE tab opens on.
static const char* const BATTLE_VIEW_NAMES[3] = { "BUTTONS", "INFO", "SUGGESTIONS" };
// GAME CLOCK (GameClock.Time in the app): the time of day a game starts at.
static const char* const GAME_CLOCK_NAMES[4] = { "REAL", "MORNING", "DAY", "NIGHT" };
static const char* const SIDE_BARS_NAMES[3] = { "DEFAULT", "BLACK", "MY PICTURES" };
const int PD_BARS_ORDER[PD_BARS_OFFERED] = { PD_BARS_DEFAULT, PD_BARS_BLACK, PD_BARS_WHITE, PD_BARS_GRAY, PD_BARS_THEME,
                                             PD_BARS_PATTERN, PD_BARS_BLUR };
const char* const PD_BARS_NAMES[PD_BARS_OFFERED] = { "DEFAULT", "BLACK", "WHITE", "GRAY", "THEME", "FLOWERS", "GAME, BLURRED" };
static int bars_row(int style) {
    for (int i = 0; i < PD_BARS_OFFERED; i++)
        if (PD_BARS_ORDER[i] == style) return i;
    return 0;
}
// FF MUSIC where the host has STEADY (the app's FfMusicMode, in its order: OFF last).
static const char* const FF_MUSIC_NAMES[3] = { "STEADY", "SPED-UP", "OFF" };
static const char* const MAP_OPENS_NAMES[3] = { "AUTO", "AREA MAP", "REGION MAP" };
static int ff_music_of(const struct pd_settings* st, bool steady) {
    return st->ffMusicOff ? 2 : steady && st->ffMusicSteady ? 0 : 1;
}
static const char* flight_vehicle_label(int v) { return FLY_ON_NAMES[v >= 0 && v < 4 ? v : 0]; }
// RIDE ON (the app's RideVehicle): the game's bike, or one of our vehicles in its place.
static const char* const RIDE_ON_NAMES[3] = { "BIKE", "MOTORCYCLE", "SCOOTER" };
static const char* ride_vehicle_label(int v) { return RIDE_ON_NAMES[v >= 0 && v < 3 ? v : 0]; }

// PLAYER LOOK's heroes (pd_player_look.h's order): the row shows the name, the pick-list the game it comes from too.
static const char* const LOOK_ROW[8] = { "RED", "LEAF", "BRENDAN", "MAY", "BRENDAN (RS)", "MAY (RS)", "GOLD", "KRIS" };
static const char* const LOOK_PICK[8] = { "RED (FIRERED)", "LEAF (LEAFGREEN)", "BRENDAN (EMERALD)", "MAY (EMERALD)",
                                          "BRENDAN (RUBY)", "MAY (SAPPHIRE)", "GOLD (HNS)", "KRIS (HNS)" };
static const char* player_look_label(const struct pd_ui* ui) {
    const int c = ui->settings->playerLook - 1;
    if (c >= 0 && c < 8) return ui->playerLooks >> c & 1 ? LOOK_ROW[c] : "OFF";
    for (int k = 0; k < ui->lookMonCount; k++)
        if (ui->settings->playerLook == PD_LOOK_MON + ui->lookMons[k]) return ui->lookMonNames[k];
    return "OFF";
}
// RIVAL LOOK goes with a hero, not a Pokémon.
static bool player_look_hero(const struct pd_ui* ui) {
    const int c = ui->settings->playerLook - 1;
    return c >= 0 && c < 8 && (ui->playerLooks >> c & 1);
}

const char* pd_aspect_name(int aspect) {
    return aspect >= 0 && aspect < PD_ASPECTS ? ASPECT_NAMES[aspect] : "";
}

const char* pd_screen_mode_name(int mode) {
    return mode >= 0 && mode < PD_SCREEN_MODES ? SCREEN_NAMES[mode] : "";
}

// PIXEL 1x and SHARP 1.25x of the game's own picture are left out (the user's call: they looked bad); EXPAND 1x is what
// ASPECT called ZOOM OUT (EXPAND's window the whole screen, a game pixel a screen pixel).
static const char* const VIEW_NAMES[PD_VIEWS] = { "SHARP 1.5x", "STRETCH", "EXPAND 1.5x", "EXPAND 1.25x", "EXPAND 1x (EXPERIMENTAL)" };
int pd_view_count(bool expand) { return expand ? PD_VIEWS : 2; }
const char* pd_view_name(int view) { return view >= 0 && view < PD_VIEWS ? VIEW_NAMES[view] : ""; }
int pd_view_of(const struct pd_settings* s, bool expand) {
    if (!expand || s->aspect == PD_ASPECT_ORIGINAL) return s->screenMode == PD_SCREEN_STRETCH ? 1 : 0;
    if (s->aspect == PD_ASPECT_ZOOM_OUT) return 4;
    return s->screenMode == PD_SCREEN_PIXEL || s->screenMode == PD_SCREEN_SHARP_125 ? 3 : 2;
}
void pd_view_set(struct pd_settings* s, int view, bool expand) {
    if (view < 0 || view >= pd_view_count(expand)) return;
    if (view < 2) {
        s->screenMode = view ? PD_SCREEN_STRETCH : PD_SCREEN_SHARP;
        if (expand) s->aspect = PD_ASPECT_ORIGINAL;
    } else if (view == 4) {
        s->aspect = PD_ASPECT_ZOOM_OUT;
        s->screenMode = PD_SCREEN_SHARP; // what AUTO ZOOM IN zooms in to
    } else {
        s->aspect = PD_ASPECT_EXPAND;
        s->screenMode = view == 3 ? PD_SCREEN_SHARP_125 : PD_SCREEN_SHARP;
    }
}

// The list's visible band (rows outside it are drawn clipped and take no taps) and its rows' height last time
// (the scroll is clamped to it before drawing, so a D-pad's step past the end never draws an empty list).
static int listTop, listBottom, lastTotal = -1;
// Where the value column starts in a row: the app's labelWeight 0.58 beside the rail (a narrower list), else 42%.
static int valuePct = 42;
#define MAX_GROUPS 10
// The rail's groups: their headings' scroll positions and the one the player picked (-1: the cursor's own).
static int groupCount, groupTop[MAX_GROUPS], picked = -1, pickedScroll;

int pd_ui_list_step(int selected, int count, int step) {
    if (count <= 0) return -1;
    int next = selected + step;
    return next < 0 ? 0 : next >= count ? count - 1 : next;
}

static void settings_nav_row(struct pd_ui* ui, int id, int y) {
    if (!ui->shoulderTabs || ui->settingsNavCount >= PD_UI_MAX_HITS) return;
    int i = ui->settingsNavCount++;
    ui->settingsNav[i].id = id;
    ui->settingsNav[i].top = y;
    ui->settingsNav[i].group = groupCount - 1; // the tab it belongs to (-1: the title's card chip)
    if (ui->settingsNavId < 0) ui->settingsNavId = id;
}

int ui_settings_follow(int scroll, int y, int height) {
    // At the first setting keep the game's context (place, money and host) visible.
    return y <= 0 ? 0 : ui_scroll_to(scroll, y, ROW_H, height);
}


// The app's lists (SUMMARY MINT's banded rows, OptionLine's cursor): every other row a shade darker, counted from each
// group's heading; the cursor's row white with a drawn arrow in the room left of the labels (the font has no arrow).
#define ROW_ARROW 8   // the labels' indent: the cursor's arrow sits in it
static int rowParity;
static const char* pendingGroup; // a group whose heading waits for its first row (an empty group draws none)
static int sectionW;             // the rows' width, for a section's band (pd_section_title)
static void group(struct pd_canvas* c, int x, int* y, const char* title);
static void group_draw(struct pd_canvas* c, int x, int* y, const char* title);
static void flush_group(struct pd_canvas* c, int x, int* y) {
    if (!pendingGroup) return;
    const char* title = pendingGroup;
    pendingGroup = NULL;
    group_draw(c, x, y, title);
}

// SETTINGS FOR (PerGameSettings): while THIS GAME is picked the list shows only the rows a game can have its own
// value of ([filtering]); a row this game has its own value of gets a mark ([gameKeys]).
static bool filtering;
static const char* gameKeys;
static const struct { int row; const char* keys; } GAME_ROWS[] = {
    { SETTING_GAME_SPEED, "speed" }, { SETTING_FF, "ff" }, { SETTING_FF_MODE, "ffnormal" },
    { SETTING_FF_MUSIC, "ffmusic ffsteady" }, { SETTING_REWIND, "rewind" }, { SETTING_ASPECT, "aspect" },
    { SETTING_VIEW, "aspect" }, { SETTING_ZOOM, "zoom" }, { SETTING_AUTO_ZOOM, "autozoom" },
    { SETTING_AUTO_ZOOM_TEXT, "aztext" }, { SETTING_AUTO_ZOOM_MENU, "azmenu" }, { SETTING_AUTO_ZOOM_BATTLE, "azbattle" },
    { SETTING_AUTO_ZOOM_OTHER, "azother" }, { SETTING_EXPAND_MENUS, "expandmenus" }, { SETTING_LOOK_AROUND, "lookaround" }, { SETTING_FILTER, "lcd" },
    { SETTING_WILD, "wildoff" }, { SETTING_AUTO_RUN, "autorun" }, { SETTING_RUN_INDOORS, "runindoors" },
    { SETTING_REUSABLE_TMS, "reusabletms" }, { SETTING_INSTANT_TEXT, "instanttext" }, { SETTING_AUTO_REFILL, "autorefill" },
    { SETTING_LOW_HP_BEEP, "lowhpbeep" }, { SETTING_FIELD_POISON, "fieldpoison" }, { SETTING_SHINY_ALERT, "shinyalert" }, { SETTING_UNCAUGHT_ALERT, "uncaughtalert" },
    { SETTING_NO_HMS, "nohms" }, { SETTING_EXP_SHARE, "expshare" }, { SETTING_LEVEL_CAP, "levelcap" },
    { SETTING_SHINY_ODDS, "shinyodds" }, { SETTING_BOSS_RETRY, "bossretry" }, { SETTING_HEAL_PARTY, "healparty" },
    { SETTING_RUNNING_SHOES, "runningshoes" }, { SETTING_HIDE_BATTLE_MENU, "hidebattlemenu" },
    { SETTING_TRADE_EVOS, "tradeevos" }, { SETTING_QUICK_HATCH, "quickhatch" }, { SETTING_UNDO_TURN, "undoturn" },
    { SETTING_WILD_PIN, "wildpin" }, { SETTING_DAY_NIGHT, "daynight" }, { SETTING_FOLLOWER, "follower" }, { SETTING_RIDE_ON, "rideon" }, { SETTING_TEXT_LOOK, "textlook" }, { SETTING_PLAYER_LOOK, "playerlook" }, { SETTING_RIVAL_LOOK, "rivallook" }, { SETTING_ALWAYS_CATCH, "alwayscatch" }, { SETTING_EASY_FISHING, "easyfishing" },
    { SETTING_FLY_STYLE, "flyclassic" }, { SETTING_FLIGHT_AREA, "flightanywhere" }, { SETTING_FLY_ON, "flyon" },
    { SETTING_BATTLE_STYLE, "gen5" }, { SETTING_ONE_TAP, "onetap" }, { SETTING_BATTLE_COACH, "battlecoach" },
    { SETTING_HINTS, "nohints" },
    // Kept for each game already (NUZLOCKE, PLAYS AS), and SETTINGS FOR's own rows: listed, never marked.
    { SETTING_NUZLOCKE, "" }, { SETTING_PLAYS_AS, "" }, { SETTING_SETTINGS_FOR, "" }, { SETTING_RESET_GAME, "" },
};

// The keys of [row] (space-separated), NULL if a game can't have its own value of it.
static const char* row_keys(int row, char* buf, int size) {
    if (row >= SETTING_SCENE && row < SETTING_SCENE + PD_SCENES) {
        snprintf(buf, (size_t) size, "scene%d", row - SETTING_SCENE);
        return buf;
    }
    for (size_t i = 0; i < sizeof GAME_ROWS / sizeof *GAME_ROWS; i++)
        if (GAME_ROWS[i].row == row) return GAME_ROWS[i].keys;
    return NULL;
}

// Whether this game has its own value of [row].
static bool row_own(int row) {
    char buf[16];
    const char* keys = row_keys(row, buf, sizeof buf);
    if (!keys || !*keys || !gameKeys || !*gameKeys) return false;
    char key[24];
    while (*keys) {
        int n = (int) strcspn(keys, " ");
        if (n > 0 && n < (int) sizeof key - 2) {
            snprintf(key, sizeof key, " %.*s ", n, keys);
            if (strstr(gameKeys, key)) return true;
        }
        keys += n;
        while (*keys == ' ') keys++;
    }
    return false;
}
void ui_list_row_back(struct pd_canvas* c, int x, int y, int w, int index, bool cursor) {
    if (cursor) pd_fill(c, x - 4, y, w + 8, ROW_H, PD_ROW_SELECTED);
    else if (index & 1) pd_fill(c, x - 4, y, w + 8, ROW_H, pd_style ? pd_style->stripe : pd_mix(PD_LIST_FILL, PD_LABEL, 20));
    if (cursor) pd_cursor(c, x - 2, y, ROW_H, PD_LABEL, PD_LABEL_SHADOW);
}

static void settings_outline(struct pd_canvas* c, int x, int y, int w, int h) {
    pd_fill(c, x, y, w, 2, PD_VALUE);
    pd_fill(c, x, y + h - 2, w, 2, PD_VALUE);
    pd_fill(c, x, y, 2, h, PD_VALUE);
    pd_fill(c, x + w - 2, y, 2, h, PD_VALUE);
}

// SHINY ODDS' value: NORMAL (the game's own), else "1 IN 4096" .. "1 IN 1" (the app's shinyOddsLabel).
static const char* shiny_odds_label(int i) {
    static char labels[PD_SHINY_ODDS_CHOICES][32];
    if (i <= 0 || i >= PD_SHINY_ODDS_CHOICES) return pd_tr("NORMAL");
    char n[8];
    snprintf(n, sizeof n, "%d", pd_shiny_odds[i]);
    return PD_TRF1(labels[i], "1 IN {0}", n);
}

static void setting(struct pd_ui* ui, struct pd_canvas* c, int x, int* y, int w, enum setting_row row,
                    const char* label, const char* value);

// The app's pages off HOME (SettingRows.kt's SETTINGS_PAGES and the sub-pages SPEED OPTIONS / DISPLAY OPTIONS), on a
// host that asks for them (the desktop cores: hasCoreRows): on HOME a page's rows give way to one row that opens it,
// put where the first of them would be, a chevron at its end; the page shows its rows alone, under its own title.
enum { PG_HOME, PG_QOL, PG_BATTLE, PG_SPEED, PG_DISPLAY, PG_COUNT };
static const char* const QOL_LABELS[] = {
    "WILD ENCOUNTERS", "INSTANT TEXT", "AUTO-RUN", "RUN INDOORS", "AUTO REFILL", "REUSABLE TMS", "NO HMS NEEDED",
    "EXP SHARE", "LEVEL CAP", "TRADE EVOS", "QUICK HATCH", "WILD PIN", "SHINY ODDS", "SHINY ALERT", "UNCAUGHT ALERT", "ALWAYS CATCH",
    "EASY FISHING", "BOSS RETRY", "UNDO TURN", "HEAL THE PARTY", "RUNNING SHOES", "LOW HP BEEP", "FIELD POISON",
    "GAME CLOCK", NULL };
static const char* const BATTLE_LABELS[] = {
    "BATTLE INFO", "BATTLE HINTS", "BATTLE VIEW", "BATTLE STYLE", "ONE-TAP MOVES", "BATTLE COACH", "HINTS ON GAME", "LAST BALL", "FOE IVS",
    "BATTLE FOCUS", NULL };
static const char* const SPEED_LABELS[] = {
    "FF MODE", "FF MUSIC", "BATTLE SPEED", "TEXT SPEED", "MENU SPEED", "BIKE SPEED", "SURF SPEED", NULL };
static const char* const DISPLAY_LABELS[] = { "STATUS BAR", "FILTER", "LCD FILTER", NULL };
static const struct { const char* title; const char* const* labels; } PAGES[PG_COUNT] = {
    { "SETTINGS", NULL }, { "QUALITY OF LIFE", QOL_LABELS }, { "BATTLE", BATTLE_LABELS },
    { "SPEED OPTIONS", SPEED_LABELS }, { "DISPLAY OPTIONS", DISPLAY_LABELS } };
static bool paged;            // this host has the pages
static int pageOn;            // the one shown (PG_HOME: HOME)
static bool openerDrawn[PG_COUNT];
static int qolOn, qolOnShown; // QUALITY OF LIFE's helpers in use: counted this draw, shown from the last
static int page_of(const char* label) {
    for (int p = 1; p < PG_COUNT; p++)
        for (const char* const* l = PAGES[p].labels; *l; l++)
            if (!strcmp(*l, label)) return p;
    return PG_HOME;
}
// QUALITY OF LIFE's "N ON": a helper not left the game's own way (the app's qolInUse; N/A and WILD PIN's switch never count).
static bool qol_in_use(const char* label, const char* value) {
    if (!value || !strcmp(label, "WILD PIN")) return false;
    // HEAL THE PARTY is the quick menu's HEAL tile, there by default.
    const char* own = !strcmp(label, "WILD ENCOUNTERS") || !strcmp(label, "LOW HP BEEP") || !strcmp(label, "FIELD POISON") ||
                      !strcmp(label, "HEAL THE PARTY") ? "ON"
                    : !strcmp(label, "SHINY ODDS") ? "NORMAL" : !strcmp(label, "GAME CLOCK") ? "REAL" : "OFF";
    return strcmp(value, "N/A") && strcmp(value, pd_tr("N/A")) && strcmp(value, own) && strcmp(value, pd_tr(own));
}
// Whether [label]'s row shows on the page open; on HOME, a page's first row puts that page's own row in its place.
static bool page_shows(struct pd_ui* ui, struct pd_canvas* c, int x, int* y, int w, const char* label, const char* value,
                       bool counted) {
    if (!paged) return true;
    const int p = page_of(label);
    if (p == PG_QOL && counted && qol_in_use(label, value)) qolOn++;
    if (pageOn != PG_HOME) return p == pageOn;
    if (p == PG_HOME) return true;
    if (!openerDrawn[p]) {
        openerDrawn[p] = true;
        char n[8], buf[24];
        snprintf(n, sizeof n, "%d", qolOnShown);
        setting(ui, c, x, y, w, (enum setting_row) (SETTING_PAGE_QOL + p - PG_QOL), PAGES[p].title,
                p == PG_QOL ? PD_TRF1(buf, "{0} ON", n) : "");
    }
    return false;
}

bool pd_ui_settings_page_back(struct pd_ui* ui) {
    if (!ui->settingsPage) return false;
    ui->settingsNavId = HIT_SETTING + SETTING_PAGE_QOL + ui->settingsPage - PG_QOL; // the row that opened it
    ui->settingsPage = 0;
    ui->settingsScroll = ui->settingsHomeScroll;
    return true;
}

static void setting(struct pd_ui* ui, struct pd_canvas* c, int x, int* y, int w, enum setting_row row,
                    const char* label, const char* value) {
    char keyBuf[16];
    if (filtering && !row_keys(row, keyBuf, sizeof keyBuf)) return;
    if (!page_shows(ui, c, x, y, w, label, value, true)) return;
    flush_group(c, x, y);
    if (ui->shoulderTabs) {
        int top = *y + ui->settingsScroll - listTop;
        // HOME's first row counts as the list's top, so what's above it shows; a page's can be far down, under rows that say N/A.
        settings_nav_row(ui, HIT_SETTING + row, ui->settingsNavCount == 0 && pageOn == PG_HOME ? 0 : top);
    }
    const bool cursor = ui->shoulderTabs && ui->overlay == PD_OVERLAY_NONE && ui->settingsNavId == HIT_SETTING + (int) row;
    ui_list_row_back(c, x, *y, w, rowParity++, cursor);
    ui_row_split(c, x + ROW_ARROW, *y, w - ROW_ARROW, label, value, ui->pressedId == HIT_SETTING + (int) row, valuePct);
    // Set for this game only: a small diamond in the value's colour at the row's left, in the arrow's room.
    if (row_own(row) && !cursor) {
        const int cy = *y + ROW_H / 2;
        pd_fill(c, x + 1, cy - 1, 3, 3, PD_VALUE);
        pd_fill(c, x + 2, cy - 2, 1, 5, PD_VALUE);
        pd_fill(c, x, cy, 5, 1, PD_VALUE);
    }
    // A row that opens a page: the app's chevron at its end (SettingRow.opensPage).
    if (row >= SETTING_PAGE_QOL && row <= SETTING_PAGE_DISPLAY)
        pd_triangle(c, x + w - 9, *y + ROW_H / 2 - 4, 4, PD_RIGHT, cursor ? PD_LABEL : PD_VALUE);
    // A scroll hit: a tap is the row, a drag on it still scrolls the list.
    if (*y >= listTop && *y + ROW_H <= listBottom)
        ui_add_scroll_hit(ui, x - 4, *y, w + 8, ROW_H, HIT_SETTING + (int) row);
    *y += ROW_H;
}

static const char* auto_zoom_scene_value(int v, bool zoomed) {
    // At 1x, KEEP ZOOM and 1x are the same: show 1x, and the row cycles between 1x and NO EXPAND only.
    if (v == PD_AUTO_ZOOM_KEEP && !zoomed) return "1x";
    return v == PD_AUTO_ZOOM_KEEP ? "KEEP ZOOM" : v == PD_AUTO_ZOOM_ORIGINAL ? "NO EXPAND" : "1x";
}

// AUTO ZOOM IN's per-screen choices: what a menu, a battle or any other screen off the field shows at. Hosts with
// hasZoomScenes (the GBA core for now).
static void auto_zoom_scene_rows(struct pd_ui* ui, struct pd_canvas* c, int x, int* y, int w,
                                 const struct pd_settings* st, const struct pd_host_info* host) {
    if (!host || !host->hasZoomScenes) return;
    const bool zoomed = st->zoom > 0;
    setting(ui, c, x, y, w, SETTING_AUTO_ZOOM_TEXT, "TEXT / SIGNS", auto_zoom_scene_value(st->autoZoomText, zoomed));
    setting(ui, c, x, y, w, SETTING_AUTO_ZOOM_MENU, "FULL MENUS", auto_zoom_scene_value(st->autoZoomMenu, zoomed));
    setting(ui, c, x, y, w, SETTING_AUTO_ZOOM_BATTLE, "BATTLES", auto_zoom_scene_value(st->autoZoomBattle, zoomed));
    setting(ui, c, x, y, w, SETTING_AUTO_ZOOM_OTHER, "TITLE / OTHER", auto_zoom_scene_value(st->autoZoomOther, zoomed));
}

// EXPAND MENUS, under AUTO ZOOM IN's rows while EXPAND is on (the app's SCREEN group).
static void expand_menus_row(struct pd_ui* ui, struct pd_canvas* c, int x, int* y, int w,
                             const struct pd_settings* st, const struct pd_host_info* host) {
    if (host && host->expandMenusSupported)
        setting(ui, c, x, y, w, SETTING_EXPAND_MENUS, "EXPAND MENUS", st->expandMenus ? "ON" : "OFF");
    if (host && host->lookAroundSupported)
        setting(ui, c, x, y, w, SETTING_LOOK_AROUND, "LOOK AROUND", st->lookAround ? "ON" : "OFF");
}

// SIDE BARS, under the screen's rows (the app's GAME SCREEN group): what's beside a game that doesn't fill the screen.
static void side_bars_row(struct pd_ui* ui, struct pd_canvas* c, int x, int* y, int w,
                          const struct pd_settings* st, const struct pd_host_info* host) {
    if (host && host->sideBarStyles) setting(ui, c, x, y, w, SETTING_SIDE_BARS, "SIDE BARS", PD_BARS_NAMES[bars_row(st->sideBars)]);
    else if (host && host->sideBarsSupported)
        setting(ui, c, x, y, w, SETTING_SIDE_BARS, "SIDE BARS", SIDE_BARS_NAMES[st->sideBars >= 0 && st->sideBars < 3 ? st->sideBars : 0]);
}

// A row shown, not tappable (LOAD STATE with none yet, ASPECT N/A).
static struct pd_ui* mutedUi; // muted rows' pages need the ui (set by ui_settings_tab)
static void muted_row(struct pd_canvas* c, int x, int* y, int w, const char* label, const char* value);
// THEME, then IN GAME under it (the app's inGameRow): THEME is set aside while GAME COLORS dresses the game, greyed (the
// app's themeInGameOff). [inGameRow]: the desktop cores' (hasCoreRows); the 3DS keeps its OPTION windows, so IN GAME would
// change nothing there.
static void theme_rows(struct pd_ui* ui, struct pd_canvas* c, int x, int* y, int w, const struct pd_settings* st,
                       const char* themeName, bool inGameRow) {
    if (pd_look_game_colors()) muted_row(c, x, y, w, "THEME", themeName);
    else setting(ui, c, x, y, w, SETTING_THEME, "THEME", themeName);
    if (inGameRow) setting(ui, c, x, y, w, SETTING_IN_GAME, "IN GAME", st->myThemeInGame ? "MY THEME" : "GAME COLORS");
}

static void muted_row(struct pd_canvas* c, int x, int* y, int w, const char* label, const char* value) {
    if (filtering) return;
    if (mutedUi && !page_shows(mutedUi, c, x, y, w, label, value, false)) return;
    flush_group(c, x, y);
    ui_list_row_back(c, x, *y, w, rowParity++, false);
    x += ROW_ARROW;
    w -= ROW_ARROW;
    label = pd_tr(label);
    value = pd_tr(value);
    pd_text(c, x, pd_text_y(*y, ROW_H), label, PD_MUTED, PD_MUTED_SHADOW);
    int vx = x + w * valuePct / 100, past = x + pd_text_width(label) + 8;
    if (vx + pd_text_width(value) > x + w) vx = x + w - pd_text_width(value); // a reason longer than its column
    if (vx < past) vx = past;
    pd_text_fit(c, vx, pd_text_y(*y, ROW_H), x + w - vx, value, PD_MUTED, PD_MUTED_SHADOW);
    *y += ROW_H;
}

// The rail's groups as last drawn: each title's top in the list (content pixels) and its label; the one a tab picked, kept
// while the list stays where that tap put it (a drag or the D-pad hands the choice back to the scroll, as in GroupTabs).
static const char* groupName[MAX_GROUPS];
static bool railed;

void ui_settings_group(struct pd_ui* ui, int i) {
    if (i < 0 || i >= groupCount) return;
    // The last group goes to the list's end, so what closes the list (CLOSE GAME / RESTART GAME) shows whole.
    ui->settingsScroll = ui_clamp_scroll(i == groupCount - 1 ? lastTotal : groupTop[i], lastTotal, listBottom - listTop);
    picked = i;
    pickedScroll = ui->settingsScroll;
    ui->settingsRail = -1;
    // It also picks the group's first setting: a tap on a tab takes the list's cursor with it, so the rows start where
    // the tab did rather than at whatever was selected before.
    for (int j = 0; j < ui->settingsNavCount; j++) {
        if (ui->settingsNav[j].group != i) continue;
        ui->settingsNavId = ui->settingsNav[j].id;
        ui->settingsScroll = ui_settings_follow(ui->settingsScroll, ui->settingsNav[j].top, ui->settingsNavHeight);
        break;
    }
}

// FLIGHT AREA (the app's GAMEPLAY row): where TAKE OFF may fly. Two values, so it flips in place.
// FONT TYPE: the companion's letters, PIXEL SMALL (the app's default since 2026-11-18) or PIXEL (Pixel Operator).
// Where the host draws them (pd_modern_installed: the desktop programs), MODERN, SMOOTH and SMOOTH BOLD too.
static void font_type_row(struct pd_ui* ui, struct pd_canvas* c, int x, int* y, int w, const struct pd_settings* st) {
    setting(ui, c, x, y, w, SETTING_FONT_TYPE, "FONT TYPE", PD_FONT_TYPE_NAMES[pd_font_type(st)]);
    // FONT SIZE under it, where the host draws at its screen's own pixels (the desktop programs): the 3DS has none to spare.
    if (pd_modern_installed()) setting(ui, c, x, y, w, SETTING_FONT_SIZE, "FONT SIZE", pd_font_size_name(st));
}
static void flight_area_row(struct pd_ui* ui, struct pd_canvas* c, int x, int* y, int w, const struct pd_settings* st) {
    setting(ui, c, x, y, w, SETTING_FLIGHT_AREA, "FLIGHT AREA", st->flightAnywhere ? "ANYWHERE" : "VISITED");
}

static void group(struct pd_canvas* c, int x, int* y, const char* title) {
    if (paged && pageOn != PG_HOME) return; // a page is its rows alone
    if (filtering) { // THIS GAME: a group none of whose rows show draws no heading
        pendingGroup = title;
        return;
    }
    group_draw(c, x, y, title);
}

static void group_draw(struct pd_canvas* c, int x, int* y, const char* title) {
    title = pd_tr(title);
    if (railed && groupCount < MAX_GROUPS) {
        groupTop[groupCount] = *y - listTop + 0; // the list's scroll is added back below
        groupName[groupCount++] = title;
    }
    rowParity = 0;
    *y += 3;
    pd_section_title(c, x - 4, *y, sectionW + 8, ROW_H, title);
    *y += ROW_H;
}

// The group the list is showing: the tab a pick put it on, else the one at the list's top.
static int rail_current(struct pd_ui* ui) {
    if (picked >= 0 && picked < groupCount && ui->settingsScroll != pickedScroll) picked = -1;
    if (picked >= 0 && picked < groupCount) return picked;
    int view = listBottom - listTop, selected = 0;
    if (lastTotal > view && ui->settingsScroll >= lastTotal - view - 1) selected = groupCount - 1;
    else for (int i = 0; i < groupCount; i++) if (groupTop[i] <= ui->settingsScroll + 4) selected = i;
    return groupCount > 0 ? selected : -1;
}

// SETTINGS' group tabs (TabRail, outside the card - the user's call): a tab chip's frame each, the open group's white with a
// red label like the bar's, sharing the rail's height out; a tap scrolls the list to that group. The D-pad's rail cursor
// (LEFT from the rows) has a red frame of its own.
static void group_rail(struct pd_ui* ui, struct pd_canvas* c, int x, int y, int w, int h, int scroll) {
    int selected = ui->settingsRail >= 0 && ui->settingsRail < groupCount ? ui->settingsRail : rail_current(ui);
    (void) scroll;
    // The tabs share the window's height out, the rounding spread a pixel at a time so the last ends flush with it.
    const int gap = 3, n = groupCount > 0 ? groupCount : 1;
    int room = h - gap * (n - 1), th0 = room / n;
    if (th0 > 30) th0 = 30, room = th0 * n;
    for (int i = 0, ty = y; i < groupCount; i++) {
        int th = th0 + (i < room - th0 * n ? 1 : 0);
        bool on = i == selected || ui->pressedId == HIT_SETTINGS_GROUP + i;
        pd_chip_face(c, x, ty, w, th, on);
        pd_text_fit(c, x + 4 + (w - 8 - pd_text_width(groupName[i]) > 0 ? (w - 8 - pd_text_width(groupName[i])) / 2 : 0),
                    pd_text_y(ty, th), w - 8, groupName[i], pd_style ? pd_chip_text(on) : on ? PD_VALUE : PD_LABEL,
                    pd_style ? pd_chip_shadow(on) : on ? PD_VALUE_SHADOW : PD_LABEL_SHADOW);
        ui_add_hit(ui, x, ty, w, th, HIT_SETTINGS_GROUP + i);
        if (ui->settingsRail == i) settings_outline(c, x - 1, ty - 1, w + 2, th + 2);
        ty += th + gap;
    }
}

// LEFT from the rows takes the cursor onto the rail, on the group the list is showing (or the row's own group); UP / DOWN
// move it, A opens that group (ui_settings_group, so the rows jump to its first setting), RIGHT goes back to the rows.
bool pd_ui_settings_rail_control(struct pd_ui* ui, int dx, int dy, bool accept) {
    if (!railed || groupCount <= 0) return false;
    if (ui->settingsRail < 0) {
        if (dx >= 0) return false; // only LEFT leaves the rows
        int g = rail_current(ui);
        for (int j = 0; j < ui->settingsNavCount; j++)
            if (ui->settingsNav[j].id == ui->settingsNavId) {
                if (ui->settingsNav[j].group >= 0) g = ui->settingsNav[j].group;
                break;
            }
        ui->settingsRail = g < 0 ? 0 : g;
        return true;
    }
    if (dx > 0) {
        ui->settingsRail = -1;
        return true;
    }
    if (dy) {
        int g = ui->settingsRail + dy;
        ui->settingsRail = g < 0 ? 0 : g >= groupCount ? groupCount - 1 : g;
        return true;
    }
    if (accept) {
        int g = ui->settingsRail;
        ui->settingsRail = -1;
        ui_settings_group(ui, g);
        return true;
    }
    return true; // the rail has the focus: the rows are not stepped even on an idle frame
}

/* The frontend's own rows (pd_host_info.front*) that belong in [grp] (the host names it: "FF / SPEED", "SCREEN",
 * "CONTROLS"), where Android has them. Brought here from the host's menu (settingsToFront), the list scrolls to the
 * host's first row, its group's heading above it, the cursor on it. */
static bool frontScrolled;
static void front_rows(struct pd_ui* ui, struct pd_canvas* c, int x, int* y, int w, const struct pd_host_info* host,
                       const char* grp) {
    for (int i = 0; host && i < host->frontCount && i < 8; i++) {
        if (!host->frontGroups[i] || strcmp(host->frontGroups[i], grp)) continue;
        if (ui->settingsToFront && !frontScrolled && i == 0) { // the host's first row (A/B BUTTONS, in CONTROLS)
            // A few draws running (opening the tab can reset the scroll after the first); the list's end can stop it short.
            frontScrolled = true;
            flush_group(c, x, y);
            ui->settingsNavId = HIT_SETTING + SETTING_FRONT + i;
            ui->settingsToFront--;
            ui->settingsScroll += *y - ROW_H - 3 - listTop; // its group's heading with it
            if (ui->settingsScroll < 0) ui->settingsScroll = 0;
        }
        setting(ui, c, x, y, w, (enum setting_row) (SETTING_FRONT + i), host->frontLabels[i],
                host->frontValues[i] && *host->frontValues[i] ? host->frontValues[i] : ">");
    }
}

/* Whether the frontend has rows of its own for [grp]. */
static bool has_front(const struct pd_host_info* host, const char* grp) {
    for (int i = 0; host && i < host->frontCount && i < 8; i++)
        if (host->frontGroups[i] && !strcmp(host->frontGroups[i], grp)) return true;
    return false;
}

/* The short list (the libretro cores' companion, and the desktop host's rows with it) in the app's groups and order:
 * MAKEOVER, FF / SPEED, GAMEPLAY, SCREEN, COMPANION, CONTROLS, APP; a group with nothing to show draws no heading.
 * SAVE / LOAD / LEAVE under a line at the end, as the app's CLOSE GAME / RESTART GAME. */
static void compact_rows(struct pd_ui* ui, struct pd_canvas* c, int ix, int* yp, int iw, const struct pd_host_info* host,
                         const struct pd_game* g) {
    (void) g;
    struct pd_settings* st = ui->settings;
    char buf[40];
    frontScrolled = false;
    pendingGroup = "MAKEOVER"; // its heading over the first of its rows; none of them, no heading
    if (host && host->flightSupported) {
        setting(ui, c, ix, yp, iw, SETTING_FLY_ON, "FLY ON", flight_vehicle_label(st->flightVehicle));
    }
    if (host && (host->playerLooks || host->lookMonCount)) {
        setting(ui, c, ix, yp, iw, SETTING_PLAYER_LOOK, "PLAYER LOOK", player_look_label(ui));
        if (host->rivalLookSupported && player_look_hero(ui))
            setting(ui, c, ix, yp, iw, SETTING_RIVAL_LOOK, "RIVAL LOOK", st->rivalLook ? "ON" : "OFF");
    }
    if (host && host->textLookName) {
        setting(ui, c, ix, yp, iw, SETTING_TEXT_LOOK, "TEXT LOOK", st->textLook ? host->textLookName : "OFF");
    }
    if (host && host->rideSupported) {
        setting(ui, c, ix, yp, iw, SETTING_RIDE_ON, "RIDE ON", ride_vehicle_label(st->rideVehicle));
    }
    if (host && host->followerSupported) {
        if (host->followerReady) setting(ui, c, ix, yp, iw, SETTING_FOLLOWER, "FOLLOWER", st->follower ? "ON" : "OFF");
        else muted_row(c, ix, yp, iw, "FOLLOWER", "N/A");
    }
    if (host && host->dayNightSupported) {
        setting(ui, c, ix, yp, iw, SETTING_DAY_NIGHT, "DAY AND NIGHT", st->dayNight ? "ON" : "OFF");
    }
    pendingGroup = "FF / SPEED";
    if (st->ffSpeed) snprintf(buf, sizeof(buf), "%dx", st->ffSpeed);
    else snprintf(buf, sizeof(buf), "MAX");
    if (!host || !host->frontendOwnsPlayback) setting(ui, c, ix, yp, iw, SETTING_FF, "FAST-FORWARD", buf);
    front_rows(ui, c, ix, yp, iw, host, "FF / SPEED");
    pendingGroup = "GAMEPLAY";
    if (host && host->hasFlightArea) {
        if (host->flightSupported)
            setting(ui, c, ix, yp, iw, SETTING_FLY_STYLE, "FLY STYLE", st->flyClassic ? "CLASSIC" : "SCENIC");
        flight_area_row(ui, c, ix, yp, iw, st);
    }
    // The app's GAMEPLAY rows the desktop cores have (the quick menu's WILD, the field read's RUN INDOORS), where the
    // host has FONT TYPE (the desktop cores: a handheld's short list keeps its rows as before).
    if (host && host->hasFontType && host->wildSupported)
        setting(ui, c, ix, yp, iw, SETTING_WILD, "WILD ENCOUNTERS", st->wildOff ? "OFF" : "ON");
    if (host && host->hasCoreRows && host->fieldSupported)
        setting(ui, c, ix, yp, iw, SETTING_AUTO_RUN, "AUTO-RUN", st->autoRun ? "ON" : "OFF");
    if (host && host->hasFontType && host->fieldSupported)
        setting(ui, c, ix, yp, iw, SETTING_RUN_INDOORS, "RUN INDOORS", st->runIndoors ? "ON" : "OFF");
    front_rows(ui, c, ix, yp, iw, host, "GAMEPLAY");
    pendingGroup = "SCREEN";
    if (!host || !host->hideScreenMode)
        setting(ui, c, ix, yp, iw, SETTING_SCREEN, "SCREEN",
                pd_screen_mode_name(ui->pixelOff && st->screenMode == PD_SCREEN_PIXEL ? PD_SCREEN_SHARP_125 : st->screenMode));
    if (host && host->hasExpand) {
        if (host->expandGame) {
            // ASPECT is the app's EXPAND on / off (two values, so it flips in place); ZOOM steps the view out
            // (the app's SETTINGS > SCREEN > ZOOM), and only then is there anything for AUTO ZOOM IN to do.
            const bool zoomRow = host->zoomCount > 1 && host->zoomLabels;
            const bool expanded = st->aspect != PD_ASPECT_ORIGINAL;
            setting(ui, c, ix, yp, iw, SETTING_ASPECT, "ASPECT",
                    zoomRow ? (expanded ? "EXPAND" : "ORIGINAL") : pd_aspect_name(st->aspect));
            if (zoomRow && expanded) {
                int z = st->zoom < 0 ? 0 : st->zoom >= host->zoomCount ? host->zoomCount - 1 : st->zoom;
                setting(ui, c, ix, yp, iw, SETTING_ZOOM, "ZOOM", host->zoomLabels[z]);
            }
            if (expanded && !host->hasZoomScenes && (st->aspect == PD_ASPECT_ZOOM_OUT || zoomRow))
                setting(ui, c, ix, yp, iw, SETTING_AUTO_ZOOM, "AUTO ZOOM IN", st->autoZoom ? "ON" : "OFF");
            if (expanded) {
                auto_zoom_scene_rows(ui, c, ix, yp, iw, st, host);
                expand_menus_row(ui, c, ix, yp, iw, st, host);
            }
        } else {
            muted_row(c, ix, yp, iw, "ASPECT", "N/A"); // this game's overworld can't be rebuilt: shown, not tappable
        }
    }
    side_bars_row(ui, c, ix, yp, iw, st, host);
    if (host && host->hasStatusBar) setting(ui, c, ix, yp, iw, SETTING_STATUS_BAR, "STATUS BAR", st->statusBar ? "ON" : "OFF");
    if (host && host->hasHud) setting(ui, c, ix, yp, iw, SETTING_HUD, "HUD", st->hud ? "ON" : "OFF");
    if (host && host->hasDisplayFilter)
        setting(ui, c, ix, yp, iw, SETTING_FILTER, "FILTER", st->lcdFilter ? "LCD" : "OFF");
    front_rows(ui, c, ix, yp, iw, host, "SCREEN");
    static const char* const NAMES[PD_BUTTONS] = {"X", "Y", "L2", "R2", "NONE", "L3"};
    if (host && host->hasButtonRows)
        setting(ui, c, ix, yp, iw, SETTING_COMPANION_BTN, "COMPANION BUTTON", NAMES[st->companionBtn]);
    // The app's LOOK group (DARK MODE, THEME, FONT TYPE) where the host has FONT TYPE (the desktop cores); else DARK MODE
    // stays in SCREEN.
    const bool lookGroup = host && host->hasFontType && host->hasCoreRows;
    if (host && host->hasCoreRows && !lookGroup) setting(ui, c, ix, yp, iw, SETTING_DARK, "DARK MODE", st->darkMode ? "ON" : "OFF");
    if (host && host->hasPerf) setting(ui, c, ix, yp, iw, SETTING_PERF, "FPS / CPU", st->showPerf ? "ON" : "OFF");
    if (host && host->hasSpeedChip) setting(ui, c, ix, yp, iw, SETTING_SPEED_CHIP, "SPEED ON SCREEN", st->speedChip ? "ON" : "OFF");
    if (lookGroup) {
        pendingGroup = "LOOK";
        if (pd_modern_installed()) setting(ui, c, ix, yp, iw, SETTING_APP_VIEW, "VIEW", st->viewModern ? "MODERN" : "RETRO");
        setting(ui, c, ix, yp, iw, SETTING_DARK, "DARK MODE", st->darkMode ? "ON" : "OFF");
        const char* themeName = pd_themes[0].label;
        for (int i = 0; i < pd_theme_count; i++)
            if (pd_themes[i].id == st->theme) themeName = pd_themes[i].label;
        theme_rows(ui, c, ix, yp, iw, st, themeName, true);
        font_type_row(ui, c, ix, yp, iw, st);
    } else if (host && host->hasFontType)
        font_type_row(ui, c, ix, yp, iw, st);
    pendingGroup = "COMPANION";
    snprintf(buf, sizeof(buf), pd_tr("%d TABS"), ui_bar_count(ui));
    setting(ui, c, ix, yp, iw, SETTING_TAB_BAR, "TAB BAR", buf);
    front_rows(ui, c, ix, yp, iw, host, "COMPANION");
    pendingGroup = "CONTROLS";
    front_rows(ui, c, ix, yp, iw, host, "CONTROLS");
    if (host && host->hasQuickMenu)
        setting(ui, c, ix, yp, iw, SETTING_QUICK_MENU, "QUICK MENU", st->quickGrid ? "GRID" : "RING");
    if (host && host->hasButtonRows) {
        setting(ui, c, ix, yp, iw, SETTING_QUICK_BTN, "QUICK MENU BUTTON", NAMES[st->quickBtn]);
        if (host->hasHud) setting(ui, c, ix, yp, iw, SETTING_HUD_BTN, "HUD CURSOR BUTTON", NAMES[st->hudBtn]);
    }
    pendingGroup = "APP";
    front_rows(ui, c, ix, yp, iw, host, "APP");
    if (host && host->hasCoreRows) setting(ui, c, ix, yp, iw, SETTING_RESET, "RESET SETTINGS", "...");
    if (host && host->version && !filtering) {
        ui_row(c, ix, *yp, iw, "VERSION", host->version, false);
        *yp += ROW_H;
    }
    setting(ui, c, ix, yp, iw, SETTING_LANGUAGE, "LANGUAGE", pd_lang_label(st->language, buf, sizeof buf));
    pendingGroup = NULL;
    if (!host || !host->frontendOwnsPlayback) {
        *yp += 3;
        pd_fill(c, ix, *yp, iw, 1, PD_DIVIDER);
        *yp += 4;
        rowParity = 0;
        setting(ui, c, ix, yp, iw, SETTING_SAVE_STATE, "SAVE STATE", NULL);
        if (host && host->hasState) setting(ui, c, ix, yp, iw, SETTING_LOAD_STATE, "LOAD STATE", host->stateWhen);
        else muted_row(c, ix, yp, iw, "LOAD STATE", "none yet"); // nothing to load: shown, not tappable
        setting(ui, c, ix, yp, iw, SETTING_LEAVE, "LEAVE GAME", NULL);
    }
}

void ui_settings_tab(struct pd_ui* ui, struct pd_canvas* c, const struct pd_game* g, const struct pd_snapshot* s,
                     const struct pd_host_info* host) {
    ui->settingsNavCount = 0;
    int x = MARGIN, w = c->w - 2 * MARGIN;
    if (ui->optionRailWidth > 0) {
        x += ui->optionRailWidth;
        w -= ui->optionRailWidth;
    }
    // The full companion's long list gets its group tabs down the left, on the backdrop beside the list's window.
    // The desktop cores' grouped list (hasCoreRows) gets them too in the app's RETRO look, as the app's SETTINGS has.
    // The app's pages (PAGES): the desktop cores' full list. A page has no group tabs; GROUP TABS OFF leaves HOME without.
    paged = host && host->fullSettings && host->hasCoreRows && !ui->optionSource;
    if (!paged || ui->settingsPage < 0 || ui->settingsPage >= PG_COUNT) ui->settingsPage = 0;
    pageOn = ui->settingsPage;
    const bool hadCursor = ui->settingsNavId >= 0;
    memset(openerDrawn, 0, sizeof openerDrawn);
    qolOn = 0;
    mutedUi = ui;
    railed = host && (host->fullSettings || (host->hasCoreRows && pd_style)) && !ui->optionSource && pageOn == PG_HOME &&
             !(paged && ui->settings->noGroupTabs);
    if (!railed) ui->settingsRail = -1;
    valuePct = railed ? 58 : 42;
    groupCount = 0;
    int railX = x, railW = 0;
    if (railed) {
        static const char* const LABELS[] = { "GAME", "FF / SPEED", "SOUND", "GAMEPLAY", "SCREEN", "LOOK", "COMPANION", "CONTROLS", "APP" };
        for (unsigned i = 0; i < sizeof(LABELS) / sizeof(*LABELS); i++)
            if (pd_text_width(LABELS[i]) + 12 > railW) railW = pd_text_width(LABELS[i]) + 12;
    }
    int f = pd_header_box(c, x, CONTENT_Y, w, TITLE_H);
    int ty = pd_text_y(CONTENT_Y, TITLE_H);
    // A page's title window goes back to HOME (the app's title window's back arrow).
    const char* title = ui->optionSource ? ui->optionSource->title : pd_tr(PAGES[pageOn].title);
    int titleX = x + f + 6;
    if (pageOn != PG_HOME) {
        pd_triangle(c, titleX, CONTENT_Y + TITLE_H / 2 - 4, 4, PD_LEFT, PD_HEADER_TEXT);
        titleX += 10;
        ui_add_hit(ui, x, CONTENT_Y, w, TITLE_H, HIT_SETTING + SETTING_PAGE_BACK);
    }
    pd_text(c, titleX, ty, title, PD_HEADER_TEXT, PD_HEADER_SHADOW);
    int right = x + w - f - 6;
    // The 3DS's battery at the title window's right.
    if (host && host->batteryPct >= 0 && host->fullSettings) {
        pd_battery_draw(c, right, ty, host->batteryPct, host->charging);
        right -= pd_battery_width(host->batteryPct, host->charging) + 4;
    }
    // The TRAINER CARD is the CARD tab (on the bar, or a tile under MORE), as in the app: no button here.
    if (g->title) {
        int tx = titleX + pd_text_width(title) + 12;
        int tw = pd_text_width(g->title);
        if (tw > right - tx) tw = right - tx;
        pd_text_fit(c, right - tw, ty, tw, g->title, PD_HEADER_TEXT, PD_HEADER_SHADOW);
    }

    int lh = c->h - LIST_Y - MARGIN;
    if (railed) {
        x += railW + 4;
        w -= railW + 4;
    }
    int lf = pd_list_box(c, x, LIST_Y, w, lh);
    // The bar takes its column off the rows while there's more than fits.
    const int infoCount = ui->optionSource ? ui->optionSource->infoCount : 0;
    const int separator = infoCount ? 4 : 0;
    // A row's group heading (the app's bands over a host's own list) takes 3 px and a row above that row.
    const int groupExtra = 3 + ROW_H;
    int totalOptions = lastTotal;
    if (ui->optionSource) {
        totalOptions = separator;
        for (int i = 0; i < ui->optionSource->count; i++)
            totalOptions += ROW_H + (ui->optionSource->rows[i].group ? groupExtra : 0);
    }
    bool hasBar = totalOptions > lh - 2 * lf;
    int ix = x + lf + 4, iw = w - 2 * (lf + 4) - (hasBar ? SCROLL_BAR_W + 2 : 0);
    // The rows scroll where they don't all fit (a drag, or the D-pad past the last one shown).
    listTop = LIST_Y + lf;
    listBottom = LIST_Y + lh - lf;
    ui->settingsNavHeight = listBottom - listTop;
    ui_add_scroll_hit(ui, x, listTop, w, listBottom - listTop, HIT_SETTINGS_LIST);
    if (ui->optionSource) {
        const int n = ui->optionSource->count, view = listBottom - listTop;
        const int selected = ui->optionSelected;
        int selectedY = separator;
        for (int i = 0; i < n && i < selected; i++)
            selectedY += ROW_H + (ui->optionSource->rows[i].group ? groupExtra : 0);
        // A row that opens a group has that group's band above it: scroll to the band, not just the row.
        if (selected >= infoCount && selected < n && ui->optionSource->rows[selected].group)
            selectedY += groupExtra;
        // The list follows a new choice (the D-pad, a row tapped, a group's tab) and a rebuilt list; after a drag of
        // the bar or of the list itself it stays where the player let it go, as the app's list does.
        if (selected >= infoCount && selected < n &&
            (selected != ui->optionSelectedSeen || selectedY != ui->optionFollowY ||
             totalOptions != ui->optionTotalSeen || view != ui->optionViewSeen))
            ui->settingsScroll = ui_settings_follow(ui->settingsScroll, selected == infoCount ? 0 : selectedY, view);
        ui->optionSelectedSeen = selected;
        ui->optionFollowY = selectedY;
        ui->optionTotalSeen = totalOptions;
        ui->optionViewSeen = view;
        ui->settingsScroll = ui_clamp_scroll(ui->settingsScroll, totalOptions, view);
        pd_clip(c, x + lf, listTop, w - 2 * lf, view);
        sectionW = iw; // the bands span this list's rows (it was the last other list's width, or none)
        if (separator) pd_fill(c, ix, listTop + infoCount * ROW_H - ui->settingsScroll + 1, iw, 1, PD_DIVIDER);
        int parity = 0, ry = listTop - ui->settingsScroll;
        for (int i = 0; i < n; i++) {
            if (i == infoCount) ry += separator;
            const struct pd_option_row* row = &ui->optionSource->rows[i];
            if (row->group) {
                int gy = ry;
                group(c, ix, &gy, row->group); // draws the band and leaves gy under it
                ry = gy;
            }
            if (row->heading) parity = 0;
            if (ry + ROW_H > listTop && ry < listBottom) {
                if (row->heading) { // a group's title, as group() draws it
                    pd_section_title(c, ix - 4, ry, iw + 8, ROW_H, pd_tr(row->label));
                } else {
                    ui_list_row_back(c, ix, ry, iw, parity, i == selected);
                    ui_row(c, ix + ROW_ARROW, ry, iw - ROW_ARROW, row->label, row->value, false);
                    if (row->marked && i != selected) { // set for this game only, as setting()'s diamond
                        const int cy = ry + ROW_H / 2;
                        pd_fill(c, ix + 1, cy - 1, 3, 3, PD_VALUE);
                        pd_fill(c, ix + 2, cy - 2, 1, 5, PD_VALUE);
                        pd_fill(c, ix, cy, 5, 1, PD_VALUE);
                    }
                    if (row->opens) pd_triangle(c, ix + iw - 9, ry + ROW_H / 2 - 4, 4, PD_RIGHT, i == selected ? PD_LABEL : PD_VALUE);
                    // A host-owned list's rows: a tap is the row (its info rows take none), a drag from one scrolls the list.
                    if (i >= infoCount) ui_add_scroll_hit(ui, ix - 4, ry, iw + 8, ROW_H, HIT_OPTION + (i - infoCount));
                }
            }
            if (!row->heading) parity++;
            ry += ROW_H;
        }
        pd_unclip(c);
        if (hasBar)
            ui_scroll_rail(ui,c,x+w-lf-SCROLL_BAR_W-2,listTop+2,SCROLL_BAR_W,view-4,ui->settingsScroll,totalOptions,view);
        return;
    }
    pd_clip(c, x + lf, listTop, w - 2 * lf, listBottom - listTop);
    sectionW = iw;
    if (lastTotal >= 0) ui->settingsScroll = ui_clamp_scroll(ui->settingsScroll, lastTotal, listBottom - listTop);
    int y = listTop - ui->settingsScroll;
    char buf[40];
    struct pd_settings* st = ui->settings;
    bool full = host && host->fullSettings;
    frontScrolled = false; // the host's menu's SETTINGS scrolls to its rows once per draw at most
    ui->viewExpand = host && host->hasExpand && host->expandGame;
    ui->zoomCount = host ? host->zoomCount : 0;
    ui->zoomLabels = host ? host->zoomLabels : NULL;
    filtering = full && host && host->perGameSettings && host->settingsThisGame && !ui->optionSource;
    gameKeys = full && host && host->perGameSettings ? host->gameKeys : NULL;
    if (full) group(c, ix, &y, "GAME");
    // GROUP TABS: HOME's first row, as the app's (the tabs beside the list, off for a wider one).
    if (paged) setting(ui, c, ix, &y, iw, SETTING_GROUP_TABS, "GROUP TABS", st->noGroupTabs ? "OFF" : "ON");
    if (full && host && host->perGameSettings) {
        // SETTINGS FOR: who a change is for (the app's GameSettings); RESET THIS GAME once the game has its own values.
        setting(ui, c, ix, &y, iw, SETTING_SETTINGS_FOR, "SETTINGS FOR", host->settingsThisGame ? "THIS GAME" : "ALL GAMES");
        if (host->gameKeys && *host->gameKeys) setting(ui, c, ix, &y, iw, SETTING_RESET_GAME, "RESET THIS GAME", "...");
    }
    if (host && host->gameOptionCount > 0) {
        // PLAYS AS (the app's SETTINGS > GAME): an unknown build's game, picked in WHICH GAME IS THIS?
        int cur = host->gameOptionCurrent;
        const char* v = cur >= 0 && cur < host->gameOptionCount ? host->gameOptions[cur] : "NONE";
        if (!strncmp(v, "Pokémon ", strlen("Pokémon "))) v += strlen("Pokémon ");
        setting(ui, c, ix, &y, iw, SETTING_PLAYS_AS, "PLAYS AS", v);
    }
    if (full && host && (host->followerSupported || host->dayNightSupported || host->rideSupported || host->textLookName || host->playerLooks || host->lookMonCount)) {
        // MAKEOVER (the app's first group): the party's lead following the player (MonArt's sprites, N/A until a hack
        // with following Pokémon has been played), the overworld by the clock (DayNight.kt).
        group(c, ix, &y, "MAKEOVER");
        // PLAYER LOOK (PlayerLook.kt): another game's hero, once a ROM of that game has been played or sits beside this one;
        // RIVAL LOOK dresses the rival as the look's counterpart.
        if (host->playerLooks || host->lookMonCount) {
            setting(ui, c, ix, &y, iw, SETTING_PLAYER_LOOK, "PLAYER LOOK", player_look_label(ui));
            if (host->rivalLookSupported && player_look_hero(ui))
                setting(ui, c, ix, &y, iw, SETTING_RIVAL_LOOK, "RIVAL LOOK", st->rivalLook ? "ON" : "OFF");
        }
        // TEXT LOOK (TextLook.kt): the other game's box and letters, once a ROM of it has been played or sits beside this one.
        if (host->textLookName)
            setting(ui, c, ix, &y, iw, SETTING_TEXT_LOOK, "TEXT LOOK", st->textLook ? host->textLookName : "OFF");
        if (host->followerSupported) {
            if (host->followerReady) setting(ui, c, ix, &y, iw, SETTING_FOLLOWER, "FOLLOWER", st->follower ? "ON" : "OFF");
            else muted_row(c, ix, &y, iw, "FOLLOWER", "N/A");
        }
        // RIDE ON (RideOn.kt): one of our vehicles in the bike's place.
        if (host->rideSupported)
            setting(ui, c, ix, &y, iw, SETTING_RIDE_ON, "RIDE ON", ride_vehicle_label(st->rideVehicle));
        if (host->dayNightSupported)
            setting(ui, c, ix, &y, iw, SETTING_DAY_NIGHT, "DAY AND NIGHT", st->dayNight ? "ON" : "OFF");
    }
    const bool home = !(paged && pageOn != PG_HOME); // what only HOME shows (a page is its rows alone)
    if (s->valid && !filtering && home) {
        const char* place = pd_mapsec_name(g, s->mapsec);
        ui_row(c, ix, y, iw, "PLACE", *place ? place : "-", false);
        y += ROW_H;
        pd_ui_format_money(s->money, buf, sizeof(buf));
        ui_row(c, ix, y, iw, "MONEY", buf, false);
        y += ROW_H;
    }
    for (int i = 0; host && !filtering && home && i < host->count && i < PD_UI_HOST_LINES; i++) {
        ui_row(c, ix, y, iw, host->labels[i], host->values[i], false);
        y += ROW_H;
    }
    if (!full) {
        pd_fill(c, ix, y + 1, iw, 1, PD_DIVIDER);
        y += 4;
    }
    // PIXEL 1x is ORIGINAL's: EXPAND that wide can't keep up, so there it reads as the next size (pd_session_screen).
    ui->pixelOff = host && host->expandGame && st->aspect != PD_ASPECT_ORIGINAL;
    if (!full) {
        compact_rows(ui, c, ix, &y, iw, host, g);
    } else {
        if (full) {
            group(c, ix, &y, "FF / SPEED");
            setting(ui, c, ix, &y, iw, SETTING_FF_TOGGLE, "FF", host->ffOn ? "ON" : "OFF");
        }
        if (st->ffSpeed) snprintf(buf, sizeof(buf), "%dx", st->ffSpeed);
        else snprintf(buf, sizeof(buf), "MAX");
        if (full || !host || !host->frontendOwnsPlayback) setting(ui, c, ix, &y, iw, SETTING_FF, full ? "FF SPEED" : "FAST-FORWARD", buf);
        if (full) {
            setting(ui, c, ix, &y, iw, SETTING_FF_MODE, "FF MODE", st->ffNormal ? "NORMAL" : "SMART");
            setting(ui, c, ix, &y, iw, SETTING_FF_MUSIC, "FF MUSIC",
                    FF_MUSIC_NAMES[ff_music_of(st, host && host->ffSteadySupported)]);
            // The SDL hosts run the frame loop themselves: their REWIND sits here, and GAME SPEED / SCENE SPEEDS (which they
            // don't pace) stay out. A host that does pace them (the 3DS) keeps the app's rows.
            if (host->frontendOwnsPlayback && !host->hasSceneSpeeds)
                setting(ui, c, ix, &y, iw, SETTING_REWIND, "REWIND", st->rewind ? "ON" : "OFF");
            else {
                if (host->frontendOwnsPlayback) setting(ui, c, ix, &y, iw, SETTING_REWIND, "REWIND", st->rewind ? "ON" : "OFF");
                setting(ui, c, ix, &y, iw, SETTING_GAME_SPEED, "GAME SPEED", PD_GAME_SPEEDS[st->gameSpeed]);
                // SCENE SPEEDS (the app's SPEED OPTIONS page): what each kind of scene runs at while FF is off. TEXT, BIKE and
                // SURF need the field read (the game's own player state).
                for (int i = 0; i < PD_SCENES; i++) {
                    if (host->fieldSupported || i == PD_SCENE_BATTLE || i == PD_SCENE_MENU)
                        setting(ui, c, ix, &y, iw, (enum setting_row) (SETTING_SCENE + i), SCENE_NAMES[i], PD_SCENE_SPEEDS[st->sceneSpeed[i]]);
                    else muted_row(c, ix, &y, iw, SCENE_NAMES[i], "N/A");
                }
            }
            group(c, ix, &y, "SOUND");
            snprintf(buf, sizeof(buf), "%d%%", st->gameVolume);
            setting(ui, c, ix, &y, iw, SETTING_VOLUME, "GAME VOLUME", buf);
            setting(ui, c, ix, &y, iw, SETTING_MUTE, "MUTE GAME", st->gameMuted ? "ON" : "OFF");
            group(c, ix, &y, "GAMEPLAY");
            if (host->wildSupported) setting(ui, c, ix, &y, iw, SETTING_WILD, "WILD ENCOUNTERS", st->wildOff ? "OFF" : "ON");
            else muted_row(c, ix, &y, iw, "WILD ENCOUNTERS", "N/A");
            // FREE FLIGHT's (the app's FLY STYLE / FLIGHT AREA, and MAKEOVER's FLY ON): two values flip in place.
            if (host->flightSupported) {
                setting(ui, c, ix, &y, iw, SETTING_FLY_STYLE, "FLY STYLE", st->flyClassic ? "CLASSIC" : "SCENIC");
                setting(ui, c, ix, &y, iw, SETTING_FLIGHT_AREA, "FLIGHT AREA", st->flightAnywhere ? "ANYWHERE" : "VISITED");
                setting(ui, c, ix, &y, iw, SETTING_FLY_ON, "FLY ON", flight_vehicle_label(st->flightVehicle));
            } else {
                muted_row(c, ix, &y, iw, "FLY STYLE", "N/A");
                muted_row(c, ix, &y, iw, "FLIGHT AREA", "N/A");
            }
            if (host->fieldSupported) {
                setting(ui, c, ix, &y, iw, SETTING_AUTO_RUN, "AUTO-RUN", st->autoRun ? "ON" : "OFF");
                setting(ui, c, ix, &y, iw, SETTING_RUN_INDOORS, "RUN INDOORS", st->runIndoors ? "ON" : "OFF");
            } else {
                muted_row(c, ix, &y, iw, "AUTO-RUN", "N/A");
                muted_row(c, ix, &y, iw, "RUN INDOORS", "N/A");
            }
            // The game patches (REUSABLE TMS, INSTANT TEXT): found in the game's code, else N/A; a game whose TMs never run out
            // says ON, greyed.
            if (host->tmsSupported == 1) setting(ui, c, ix, &y, iw, SETTING_REUSABLE_TMS, "REUSABLE TMS", st->reusableTms ? "ON" : "OFF");
            else muted_row(c, ix, &y, iw, "REUSABLE TMS", host->tmsSupported == 2 ? "ON" : "N/A");
            if (host->textSupported) setting(ui, c, ix, &y, iw, SETTING_INSTANT_TEXT, "INSTANT TEXT", st->instantText ? "ON" : "OFF");
            else muted_row(c, ix, &y, iw, "INSTANT TEXT", "N/A");
            // The helpers' rows: the desktop cores', and the 3DS's and the Vita's own (pd_helpers.h). A host without them
            // leaves them out; one without a single row's feature for any game, that row (the hidden battle menu, TURBO).
            if (host->hasCoreRows || host->hasHelperRows) {
                if (host->repelRefillSupported) setting(ui, c, ix, &y, iw, SETTING_AUTO_REFILL, "AUTO REFILL", st->autoRefill ? "ON" : "OFF");
                else muted_row(c, ix, &y, iw, "AUTO REFILL", "N/A");
                if (host->lowHpBeepSupported) setting(ui, c, ix, &y, iw, SETTING_LOW_HP_BEEP, "LOW HP BEEP", st->lowHpBeep ? "ON" : "OFF");
                else muted_row(c, ix, &y, iw, "LOW HP BEEP", "N/A");
                if (host->fieldPoisonSupported) setting(ui, c, ix, &y, iw, SETTING_FIELD_POISON, "FIELD POISON", st->fieldPoison ? "ON" : "OFF");
                else muted_row(c, ix, &y, iw, "FIELD POISON", "N/A");
                if (host->shinyAlertSupported) {
                    snprintf(buf, sizeof buf, st->shinyAlert ? "ON %d" : "OFF", host->shinyHuntCount);
                    setting(ui, c, ix, &y, iw, SETTING_SHINY_ALERT, "SHINY ALERT", buf);
                } else
                    muted_row(c, ix, &y, iw, "SHINY ALERT", "N/A");
                if (host->uncaughtAlertSupported)
                    setting(ui, c, ix, &y, iw, SETTING_UNCAUGHT_ALERT, "UNCAUGHT ALERT", st->uncaughtAlert ? "ON" : "OFF");
                else muted_row(c, ix, &y, iw, "UNCAUGHT ALERT", "N/A");
                if (host->noHmsSupported) setting(ui, c, ix, &y, iw, SETTING_NO_HMS, "NO HMS NEEDED", st->noHms ? "ON" : "OFF");
                else muted_row(c, ix, &y, iw, "NO HMS NEEDED", "N/A");
                if (host->expShareSupported) setting(ui, c, ix, &y, iw, SETTING_EXP_SHARE, "EXP SHARE", st->expShare ? "ON" : "OFF");
                else muted_row(c, ix, &y, iw, "EXP SHARE", host->expShareByGame ? "ON" : "N/A");
                if (host->levelCapSupported) {
                    // The app's row: the cap in force once it's known (LV 36), else ON / OFF.
                    char lv[24], n[8];
                    snprintf(n, sizeof n, "%d", host->levelCapLevel);
                    setting(ui, c, ix, &y, iw, SETTING_LEVEL_CAP, "LEVEL CAP",
                            !st->levelCap ? "OFF" : host->levelCapLevel > 0 ? PD_TRF1(lv, "LV {0}", n) : "ON");
                }
                else muted_row(c, ix, &y, iw, "LEVEL CAP", "N/A");
                if (host->shinyOddsSupported) setting(ui, c, ix, &y, iw, SETTING_SHINY_ODDS, "SHINY ODDS", shiny_odds_label(st->shinyOdds));
                else muted_row(c, ix, &y, iw, "SHINY ODDS", "N/A");
                // ALWAYS CATCH: off in a Nuzlocke run (the host leaves the patch out meanwhile), as the app's row.
                if (!host->alwaysCatchSupported) muted_row(c, ix, &y, iw, "ALWAYS CATCH", "N/A");
                else if (host->nuzlockeOn) muted_row(c, ix, &y, iw, "ALWAYS CATCH", "OFF IN A NUZLOCKE RUN");
                else setting(ui, c, ix, &y, iw, SETTING_ALWAYS_CATCH, "ALWAYS CATCH", st->alwaysCatch ? "ON" : "OFF");
                if (host->gameClockSupported)
                    setting(ui, c, ix, &y, iw, SETTING_GAME_CLOCK, "GAME CLOCK",
                            GAME_CLOCK_NAMES[st->gameClock >= 0 && st->gameClock < 4 ? st->gameClock : 0]);
                else muted_row(c, ix, &y, iw, "GAME CLOCK", "N/A");
                if (host->easyFishingSupported) setting(ui, c, ix, &y, iw, SETTING_EASY_FISHING, "EASY FISHING", st->easyFishing ? "ON" : "OFF");
                else muted_row(c, ix, &y, iw, "EASY FISHING", "N/A");
                if (host->bossRetrySupported) setting(ui, c, ix, &y, iw, SETTING_BOSS_RETRY, "BOSS RETRY", st->bossRetry ? "ON" : "OFF");
                else muted_row(c, ix, &y, iw, "BOSS RETRY", "N/A");
                // UNDO TURN: a NUZLOCKE run keeps its turns (taking one back would break the run's rules).
                if (host->undoTurnSupported && !host->nuzlockeOn)
                    setting(ui, c, ix, &y, iw, SETTING_UNDO_TURN, "UNDO TURN", st->undoTurn ? "ON" : "OFF");
                else muted_row(c, ix, &y, iw, "UNDO TURN", host->undoTurnSupported ? "OFF IN A NUZLOCKE RUN" : "N/A");
                if (host->healPartySupported) setting(ui, c, ix, &y, iw, SETTING_HEAL_PARTY, "HEAL THE PARTY", st->healParty ? "ON" : "OFF");
                else muted_row(c, ix, &y, iw, "HEAL THE PARTY", "N/A");
                if (host->runningShoesSupported) setting(ui, c, ix, &y, iw, SETTING_RUNNING_SHOES, "RUNNING SHOES", st->runningShoes ? "ON" : "OFF");
                else if (host->hasCoreRows) muted_row(c, ix, &y, iw, "RUNNING SHOES", "N/A");
                if (host->hideBattleMenuSupported) setting(ui, c, ix, &y, iw, SETTING_HIDE_BATTLE_MENU, "HIDE BATTLE MENU", st->hideBattleMenu ? "ON" : "OFF");
                else if (host->hasCoreRows) muted_row(c, ix, &y, iw, "HIDE BATTLE MENU", host->hideBattleMenuWaits ? "NEEDS TWO SCREENS" : "N/A");
                if (host->turboASupported) setting(ui, c, ix, &y, iw, SETTING_TURBO_A, "TURBO A", st->turboA ? "ON" : "OFF");
                else if (host->hasCoreRows) muted_row(c, ix, &y, iw, "TURBO A", "N/A");
                if (host->turboBSupported) setting(ui, c, ix, &y, iw, SETTING_TURBO_B, "TURBO B", st->turboB ? "ON" : "OFF");
                else if (host->hasCoreRows) muted_row(c, ix, &y, iw, "TURBO B", "N/A");
            }
            if (host->tradeEvoSupported) setting(ui, c, ix, &y, iw, SETTING_TRADE_EVOS, "TRADE EVOS", st->tradeEvos ? "ON" : "OFF");
            else muted_row(c, ix, &y, iw, "TRADE EVOS", "N/A");
            if (host->quickHatchSupported) setting(ui, c, ix, &y, iw, SETTING_QUICK_HATCH, "QUICK HATCH", st->quickHatch ? "ON" : "OFF");
            else muted_row(c, ix, &y, iw, "QUICK HATCH", "N/A");
            // WILD PIN: the PINs on GUIDE > HERE (OFF hides them). A NUZLOCKE run greys the PINs, not this row.
            if (host->wildPinSupported) setting(ui, c, ix, &y, iw, SETTING_WILD_PIN, "WILD PIN", st->wildPin ? "ON" : "OFF");
            else muted_row(c, ix, &y, iw, "WILD PIN", "N/A");
            if (host->nuzlockeSupported) setting(ui, c, ix, &y, iw, SETTING_NUZLOCKE, "NUZLOCKE", host->nuzlockeOn ? "ON" : "OFF");
            else muted_row(c, ix, &y, iw, "NUZLOCKE", "N/A");
            if (host->hasCheats || host->builtInCheats) setting(ui, c, ix, &y, iw, SETTING_CHEATS, "CHEATS", st->cheats ? "ON" : "OFF");
            else muted_row(c, ix, &y, iw, "CHEATS", "N/A");
            // BUILT IN: cheats with no code, each this game's own, working while CHEATS is ON.
            static const struct { int bit, row; const char* label; } BUILT_IN[] = {
                { PD_CHEAT_HP, SETTING_CHEAT_HP, "INFINITE HP" }, { PD_CHEAT_PP, SETTING_CHEAT_PP, "INFINITE PP" },
                { PD_CHEAT_MONEY, SETTING_CHEAT_MONEY, "MAX MONEY" },
            };
            for (int i = 0; i < 3; i++)
                if (host->builtInCheats & BUILT_IN[i].bit)
                    setting(ui, c, ix, &y, iw, BUILT_IN[i].row, BUILT_IN[i].label, host->builtInOn & BUILT_IN[i].bit ? "ON" : "OFF");
            // A host with FREE FLIGHT of its own has FLIGHT AREA above with FLY STYLE; one with TAKE OFF alone, here.
            if (host->hasFlightArea && !host->flightSupported) flight_area_row(ui, c, ix, &y, iw, st);
            group(c, ix, &y, "SCREEN");
        }
        // PIXEL 1x is ORIGINAL's: EXPAND that wide can't keep up, so there it reads as the next size (pd_session_screen).
        ui->pixelOff = host && host->expandGame && st->aspect != PD_ASPECT_ORIGINAL;
        if (full && host && !host->hideScreenMode) {
            // One VIEW row for SCREEN and ASPECT (the user's call): how big the picture is and whether EXPAND fills past it.
            const bool expand = host->hasExpand && host->expandGame;
            const bool expanded = st->aspect != PD_ASPECT_ORIGINAL && !(st->hud && st->hudLayout == PD_HUD_WINGS && ui->hudWingsOffered);
            // HUD > LAYOUT's WINGS has the game at its own size: VIEW waits, and says what for.
            const bool wings = st->hud && st->hudLayout == PD_HUD_WINGS && ui->hudWingsOffered;
            if (wings) muted_row(c, ix, &y, iw, "VIEW", "WINGS");
            else setting(ui, c, ix, &y, iw, SETTING_VIEW, "VIEW", pd_view_name(pd_view_of(st, expand)));
            if (expand && expanded && !host->hasZoomScenes && (st->aspect == PD_ASPECT_ZOOM_OUT || (host->zoomCount > 1 && host->zoomLabels)))
                setting(ui, c, ix, &y, iw, SETTING_AUTO_ZOOM, "AUTO ZOOM IN", st->autoZoom ? "ON" : "OFF");
            if (expand && expanded) {
                auto_zoom_scene_rows(ui, c, ix, &y, iw, st, host);
                expand_menus_row(ui, c, ix, &y, iw, st, host);
            }
        } else {
        if (!host || !host->hideScreenMode)
            setting(ui, c, ix, &y, iw, SETTING_SCREEN, "SCREEN",
                    pd_screen_mode_name(ui->pixelOff && st->screenMode == PD_SCREEN_PIXEL ? PD_SCREEN_SHARP_125 : st->screenMode));
        if (host && host->hasExpand) {
            if (host->expandGame) {
                // ASPECT is the app's EXPAND on / off (two values, so it flips in place); ZOOM steps the view out
                // (the app's SETTINGS > SCREEN > ZOOM), and only then is there anything for AUTO ZOOM IN to do.
                const bool zoomRow = host->zoomCount > 1 && host->zoomLabels;
                const bool expanded = st->aspect != PD_ASPECT_ORIGINAL;
                setting(ui, c, ix, &y, iw, SETTING_ASPECT, "ASPECT",
                        zoomRow ? (expanded ? "EXPAND" : "ORIGINAL") : pd_aspect_name(st->aspect));
                if (zoomRow && expanded) {
                    int z = st->zoom < 0 ? 0 : st->zoom >= host->zoomCount ? host->zoomCount - 1 : st->zoom;
                    setting(ui, c, ix, &y, iw, SETTING_ZOOM, "ZOOM", host->zoomLabels[z]);
                }
                // AUTO ZOOM IN sits right under ZOOM whenever EXPAND is on (the app's SCREEN group): at 1x it has no step to
                // take yet, and at the first one it is already there.
                if (expanded && !host->hasZoomScenes && (st->aspect == PD_ASPECT_ZOOM_OUT || zoomRow))
                    setting(ui, c, ix, &y, iw, SETTING_AUTO_ZOOM, "AUTO ZOOM IN", st->autoZoom ? "ON" : "OFF");
                if (expanded) {
                    auto_zoom_scene_rows(ui, c, ix, &y, iw, st, host);
                    expand_menus_row(ui, c, ix, &y, iw, st, host);
                }
            } else {
                // This game's overworld can't be rebuilt: shown, not tappable.
                muted_row(c, ix, &y, iw, "ASPECT", "N/A");
            }
        }
        }
        side_bars_row(ui, c, ix, &y, iw, st, host);
        if (host && host->hasStatusBar) setting(ui, c, ix, &y, iw, SETTING_STATUS_BAR, "STATUS BAR", st->statusBar ? "ON" : "OFF");
        if (host && host->hasHud) setting(ui, c, ix, &y, iw, SETTING_HUD, "HUD", st->hud ? "ON" : "OFF");
        if (host && host->hasPerf) setting(ui, c, ix, &y, iw, SETTING_PERF, "FPS / CPU", st->showPerf ? "ON" : "OFF");
        if (host && host->hasSpeedChip) setting(ui, c, ix, &y, iw, SETTING_SPEED_CHIP, "SPEED ON SCREEN", st->speedChip ? "ON" : "OFF");
        if (host && host->hasDisplayFilter)
            setting(ui, c, ix, &y, iw, SETTING_FILTER, "FILTER", st->lcdFilter ? "LCD" : "OFF");
        // The app keeps them in GAMEPLAY; a host without the groups has them by the QUICK MENU, where TAKE OFF is: FLIGHT
        // AREA alone, or with FLY STYLE and FLY ON where the host flies FREE FLIGHT's scenic FLY and vehicles too.
        if (host && host->hasFlightArea && !full) {
            if (host->flightSupported)
                setting(ui, c, ix, &y, iw, SETTING_FLY_STYLE, "FLY STYLE", st->flyClassic ? "CLASSIC" : "SCENIC");
            flight_area_row(ui, c, ix, &y, iw, st);
            if (host->flightSupported)
                setting(ui, c, ix, &y, iw, SETTING_FLY_ON, "FLY ON", flight_vehicle_label(st->flightVehicle));
        }
        if (full) {
            group(c, ix, &y, "LOOK");
            // VIEW where the host draws MODERN (the desktop programs: pd_modern_installed), first as in the app.
            if (pd_modern_installed()) setting(ui, c, ix, &y, iw, SETTING_APP_VIEW, "VIEW", st->viewModern ? "MODERN" : "RETRO");
            setting(ui, c, ix, &y, iw, SETTING_DARK, "DARK MODE", st->darkMode ? "ON" : "OFF");
            theme_rows(ui, c, ix, &y, iw, st, pd_theme_current(st)->label, host->hasCoreRows);
            if (host->hasFontType) font_type_row(ui, c, ix, &y, iw, st);
            // The host's own SCREEN rows (LCD FILTER, FULLSCREEN). Its FF / SPEED ones are the core's FF SPEED and REWIND
            // above when the host takes PD_ENV_SET_PLAYBACK (which a full page means), so only these two groups get them.
            front_rows(ui, c, ix, &y, iw, host, "SCREEN");
            group(c, ix, &y, "COMPANION");
            if (host->spoilersSupported) setting(ui, c, ix, &y, iw, SETTING_SPOILERS, "SPOILERS", pd_spoil_hiding() ? "HIDE" : "SHOW");
            setting(ui, c, ix, &y, iw, SETTING_GUIDE_HINTS, "GUIDE HINTS", st->noGuideHints ? "OFF" : "ON");
            if (host->areaMapSupported) {
                setting(ui, c, ix, &y, iw, SETTING_MAP_OPENS_ON, "MAP OPENS ON",
                        MAP_OPENS_NAMES[st->mapOpensOn >= 0 && st->mapOpensOn < 3 ? st->mapOpensOn : 0]);
                setting(ui, c, ix, &y, iw, SETTING_MAP_ITEMS, "MAP ITEMS", st->mapItems ? "ON" : "OFF");
            }
            if (host->hasCoreRows) muted_row(c, ix, &y, iw, "POKEMON PICTURES", "N/A");
            setting(ui, c, ix, &y, iw, SETTING_BATTLE_INFO, "BATTLE INFO", st->noBattleInfo ? "OFF" : "ON");
            if (!st->noBattleInfo) {
                setting(ui, c, ix, &y, iw, SETTING_HINTS, "BATTLE HINTS", st->hideHints ? "OFF" : "ON");
                setting(ui, c, ix, &y, iw, SETTING_BATTLE_VIEW, "BATTLE VIEW",
                        BATTLE_VIEW_NAMES[st->battleView >= 0 && st->battleView < 3 ? st->battleView : 0]);
            }
            setting(ui, c, ix, &y, iw, SETTING_ONE_TAP, "ONE-TAP MOVES", st->oneTapMoves ? "ON" : "OFF");
            if (host->battleCoachSupported)
                setting(ui, c, ix, &y, iw, SETTING_BATTLE_COACH, "BATTLE COACH", st->battleCoach ? "ON" : "OFF");
            // HINTS ON GAME: the multipliers in the game's own move list; it needs BATTLE HINTS.
            if (host->hintsOnGameSupported && !st->noBattleInfo && !st->hideHints)
                setting(ui, c, ix, &y, iw, SETTING_HINTS_ON_GAME, "HINTS ON GAME", st->noGameHints ? "OFF" : "ON");
            if (host->hasCoreRows || host->hasHelperRows) {
                if (host->lastBallSupported) setting(ui, c, ix, &y, iw, SETTING_LAST_BALL, "LAST BALL", st->lastBall ? "ON" : "OFF");
                else muted_row(c, ix, &y, iw, "LAST BALL", "N/A");
            }
            setting(ui, c, ix, &y, iw, SETTING_BATTLE_STYLE, "BATTLE STYLE", st->battleGen5 ? "GEN 5" : "GEN 4");
            if (host->hasCoreRows) {
                if (!st->noBattleInfo) setting(ui, c, ix, &y, iw, SETTING_FOE_IVS, "FOE IVS", st->showFoeIvs ? "ON" : "OFF");
                muted_row(c, ix, &y, iw, "BATTLE FOCUS", "N/A");
                muted_row(c, ix, &y, iw, "CLICK SOUND", "N/A");
                muted_row(c, ix, &y, iw, "CHALLENGE ICONS", "N/A");
                if (host->hasRaPopups) {
                    setting(ui, c, ix, &y, iw, SETTING_RA_POPUPS, "ACHIEVEMENT POPUPS", host->raPopups ? "ON" : "OFF");
                    if (host->raPopups) setting(ui, c, ix, &y, iw, SETTING_RA_PROGRESS, "PROGRESS POPUPS", host->raProgress ? "ON" : "OFF");
                    else muted_row(c, ix, &y, iw, "PROGRESS POPUPS", host->raProgress ? "ON" : "OFF");
                } else {
                    muted_row(c, ix, &y, iw, "ACHIEVEMENT POPUPS", "N/A");
                    muted_row(c, ix, &y, iw, "PROGRESS POPUPS", "N/A");
                }
                muted_row(c, ix, &y, iw, "ITEM POPUPS", "N/A");
                muted_row(c, ix, &y, iw, "TWEAKS", "N/A");
            }
        }
        // QUICK MENU and the buttons that open it are the companion's own controls: the app's CONTROLS group, at the end
        // of the full list.
        if (host && (host->hasQuickMenu || host->hasButtonRows || (full && has_front(host, "CONTROLS")))) {
            group(c, ix, &y, "CONTROLS");
            // The host's own controls first (A/B BUTTONS, KEYBOARD, HOTKEYS: the app's GAME BUTTONS and HOTKEYS lead it);
            // the short list draws them in its own CONTROLS.
            if (full) front_rows(ui, c, ix, &y, iw, host, "CONTROLS");
            if (host->hasQuickMenu)
                setting(ui, c, ix, &y, iw, SETTING_QUICK_MENU, "QUICK MENU", st->quickGrid ? "GRID" : "RING");
            if (host->hasButtonRows) {
                static const char* const NAMES[PD_BUTTONS] = {"X", "Y", "L2", "R2", "NONE", "L3"};
                setting(ui, c, ix, &y, iw, SETTING_QUICK_BTN, "QUICK MENU BUTTON", NAMES[st->quickBtn]);
                setting(ui, c, ix, &y, iw, SETTING_COMPANION_BTN, "COMPANION BUTTON", NAMES[st->companionBtn]);
                if (host->hasHud) setting(ui, c, ix, &y, iw, SETTING_HUD_BTN, "HUD CURSOR BUTTON", NAMES[st->hudBtn]);
            }
        }
        // A host without the groups (the libretro cores): AUTO-RUN and DARK MODE here, the full list has them in GAMEPLAY
        // and by THEME.
        if (!full && host && host->hasCoreRows) {
            if (host->fieldSupported) setting(ui, c, ix, &y, iw, SETTING_AUTO_RUN, "AUTO-RUN", st->autoRun ? "ON" : "OFF");
            setting(ui, c, ix, &y, iw, SETTING_DARK, "DARK MODE", st->darkMode ? "ON" : "OFF");
            if (host->hasFontType) font_type_row(ui, c, ix, &y, iw, st);
        }
        snprintf(buf, sizeof(buf), pd_tr("%d TABS"), ui_bar_count(ui));
        setting(ui, c, ix, &y, iw, SETTING_TAB_BAR, "TAB BAR", buf);
        // The app's APP group: LANGUAGE last (above HELP there). The short list keeps it under the game's own rows.
        if (full) {
            // The app's APP group, ending with the rows Android ends it with: TIPS, LANGUAGE, DISCORD, SEND A BUG REPORT,
            // HELP. RESUME GAMES and TIPS are the host's own (its resume state and its tips); the links open in its browser.
            // A host without them keeps the rows, greyed N/A. RESET SETTINGS is the desktop core's own and sits above them.
            const bool appRows = host && (host->frontendOwnsPlayback || host->hasCoreRows);
            group(c, ix, &y, "APP");
            if (appRows) {
                if (host->hasAppPrefs)
                    setting(ui, c, ix, &y, iw, SETTING_RESUME, "RESUME GAMES", st->autoResume ? "ON" : "OFF");
                else
                    muted_row(c, ix, &y, iw, "RESUME GAMES", "N/A");
                if (host->hasCoreRows) setting(ui, c, ix, &y, iw, SETTING_RESET, "RESET SETTINGS", "...");
                if (host->version && !filtering && home) { // the desktop build's version, as the DS companion's VERSION row shows it
                    ui_row(c, ix, y, iw, "VERSION", host->version, false);
                    y += ROW_H;
                }
                if (host->hasAppPrefs)
                    setting(ui, c, ix, &y, iw, SETTING_TIPS, "TIPS", st->tips ? "ON" : "OFF");
                else
                    muted_row(c, ix, &y, iw, "TIPS", "N/A");
            }
            setting(ui, c, ix, &y, iw, SETTING_LANGUAGE, "LANGUAGE", pd_lang_label(st->language, buf, sizeof buf));
            if (appRows) {
                if (host->hasLinks) {
                    setting(ui, c, ix, &y, iw, SETTING_DISCORD, "DISCORD", "OPEN");
                    setting(ui, c, ix, &y, iw, SETTING_BUG_REPORT, "SEND A BUG REPORT", "OPEN");
                    setting(ui, c, ix, &y, iw, SETTING_HELP, "HELP", "OPEN");
                } else {
                    muted_row(c, ix, &y, iw, "DISCORD", "N/A");
                    muted_row(c, ix, &y, iw, "SEND A BUG REPORT", "N/A");
                    muted_row(c, ix, &y, iw, "HELP", "N/A");
                }
            }
        }
        if (!full && host && host->hasCoreRows) setting(ui, c, ix, &y, iw, SETTING_RESET, "RESET SETTINGS", "...");
        if (full && home) {
            y += 3;
            pd_fill(c, ix, y, iw, 1, PD_DIVIDER);
            y += 5;
            // CLOSE GAME / RESTART GAME, under a line.
            int bw = (iw - 6) / 2;
            // Stops of the D-pad's cursor too, one after the other past the last row: the list follows it to its very end.
            if (ui->shoulderTabs) {
                const int top = y + 26 - ROW_H + ui->settingsScroll - listTop;
                settings_nav_row(ui, HIT_SETTING + SETTING_LEAVE, top);
                settings_nav_row(ui, HIT_SETTING + SETTING_RESTART, top);
            }
            if (y + 22 > listTop && y < listBottom) {
                // Drawn whenever any of them shows (the list's clip cuts them), tappable on the part that shows.
                int first = ui->hitCount;
                ui_button(ui, c, ix, y, bw, 22, "CLOSE GAME", HIT_SETTING + SETTING_LEAVE);
                ui_button(ui, c, ix + bw + 6, y, bw, 22, "RESTART GAME", HIT_SETTING + SETTING_RESTART);
                if (ui->shoulderTabs && ui->overlay == PD_OVERLAY_NONE) {
                    if (ui->settingsNavId == HIT_SETTING + SETTING_LEAVE) settings_outline(c, ix, y, bw, 22);
                    if (ui->settingsNavId == HIT_SETTING + SETTING_RESTART) settings_outline(c, ix + bw + 6, y, bw, 22);
                }
                for (int i = first; i < ui->hitCount; i++) {
                    struct pd_hit* h = &ui->hits[i];
                    int top = h->y < listTop ? listTop : h->y, bottom = h->y + h->h > listBottom ? listBottom : h->y + h->h;
                    h->y = top;
                    h->h = bottom - top;
                }
            }
            y += 26;
        } else if (!host || !host->frontendOwnsPlayback) {
            setting(ui, c, ix, &y, iw, SETTING_SAVE_STATE, "SAVE STATE", NULL);
            if (host && host->hasState) {
                setting(ui, c, ix, &y, iw, SETTING_LOAD_STATE, "LOAD STATE", host->stateWhen);
            } else {
                // Nothing to load: shown, not tappable.
                muted_row(c, ix, &y, iw, "LOAD STATE", "none yet");
            }
            setting(ui, c, ix, &y, iw, SETTING_LEAVE, "LEAVE GAME", NULL);
        }
        if (!full) setting(ui, c, ix, &y, iw, SETTING_LANGUAGE, "LANGUAGE", pd_lang_label(st->language, buf, sizeof buf));
    }
    pd_unclip(c);
    int total = y + ui->settingsScroll - listTop, view = listBottom - listTop;
    lastTotal = total;
    qolOnShown = qolOn;
    if (railed) {
        for (int i = 0; i < groupCount; i++) groupTop[i] += ui->settingsScroll;
        group_rail(ui, c, railX, LIST_Y, railW, lh, ui->settingsScroll);
    }
    // A page just opened: the list comes to its first row that can be used, else the D-pad's cursor sat below the view.
    if (pageOn != PG_HOME && !hadCursor && ui->settingsNavCount) ui->settingsScroll = ui_settings_follow(ui->settingsScroll, ui->settingsNav[0].top, view);
    ui->settingsScroll = ui_clamp_scroll(ui->settingsScroll, total, view);
    if (total > view) {
        // Its own column: a thumb to drag, or a tap on the rail to jump there.
        int bx = x + w - lf - SCROLL_BAR_W - 2;
        ui_scroll_rail(ui, c, bx, listTop + 2, SCROLL_BAR_W, view - 4, ui->settingsScroll, total, view);
    }
}

// --- overlays ---

static void title_window(struct pd_canvas* c, int y, const char* title) {
    int x = MARGIN, w = c->w - 2 * MARGIN;
    int f = pd_header_box(c, x, y, w, TITLE_H);
    pd_text(c, x + f + 6, pd_text_y(y, TITLE_H), pd_tr(title), PD_HEADER_TEXT, PD_HEADER_SHADOW);
}

static void pick_list(struct pd_ui* ui, struct pd_canvas* c, const char* title, const char* const* options, int n,
                      int current) {
    int x = MARGIN, w = c->w - 2 * MARGIN;
    int y = CONTENT_Y + 8;
    title_window(c, y, title);
    y += TITLE_H + 4;
    // Two columns when one doesn't fit the screen (down the first, then the second, like the app's long menus).
    const int cols = y + n * ROW_H + 2 * 7 + 4 > c->h - MARGIN ? 2 : 1, rows = (n + cols - 1) / cols;
    int lf = pd_list_box(c, x, y, w, rows * ROW_H + 2 * 7 + 4);
    const int colW = (w - 2 * (lf + 4)) / cols;
    ui->startId = HIT_OPTION + current; // the D-pad starts on the current choice
    for (int i = 0; i < n; i++) {
        const int ix = x + lf + 4 + (i / rows) * colW, iw = colW - (cols > 1 ? 6 : 0);
        const int ry = y + lf + 2 + (i % rows) * ROW_H;
        bool on = i == current || ui->pressedId == HIT_OPTION + i;
        if (on) pd_fill(c, ix - 4, ry, iw + 8, ROW_H, PD_ROW_SELECTED);
        pd_text(c, ix + 10, pd_text_y(ry, ROW_H), pd_tr(options[i]), on ? PD_VALUE : PD_LABEL,
                on ? PD_VALUE_SHADOW : PD_LABEL_SHADOW);
        if (i == current) pd_cursor(c, ix, ry, ROW_H, PD_LABEL, PD_LABEL_SHADOW);
        ui_add_hit(ui, ix - 4, ry, iw + 8, ROW_H, HIT_OPTION + i);
        if (i % rows < rows - 1 && i < n - 1) ui_row_divider(c, ix - 2, ry + ROW_H - 1, iw + 4);
    }
}

// A page of ON / OFF rows (TAB BAR's, HUD's), each flipped by A / a tap, or a plain list (MORE's: values NULL);
// a grey note under them. B / a tap beside it closes it.
static void toggle_page(struct pd_ui* ui, struct pd_canvas* c, const char* title, const char* const* labels,
                        const bool* on, const bool* muted, int n, const char* note, const char* const* values) {
    int x = MARGIN, w = c->w - 2 * MARGIN;
    int y = CONTENT_Y + 4;
    title_window(c, y, title);
    y += TITLE_H + 4;
    int lf = pd_list_box(c, x, y, w, n * ROW_H + 2 * 7 + 4 + (note ? 16 : 0));
    int ix = x + lf + 4, iw = w - 2 * (lf + 4);
    int ry = y + lf + 2;
    if (ui->startId < 0) ui->startId = HIT_OPTION;
    for (int i = 0; i < n; i++) {
        bool sel = ui->pressedId == HIT_OPTION + i;
        if (on) {
            // A value of its own (HUD's LAYOUT / LOOK / SIZE), else ON / OFF.
            const char* v = values && values[i] ? values[i] : on[i] ? "ON" : "OFF";
            ui_row(c, ix, ry, iw, labels[i], v, sel);
            if (muted && muted[i]) {
                // Its value while the whole thing is off: shown, greyed.
                pd_fill(c, ix + iw * 42 / 100, ry + 1, iw - iw * 42 / 100, ROW_H - 2, sel ? PD_ROW_SELECTED : PD_LIST_FILL);
                pd_text(c, ix + iw * 42 / 100, pd_text_y(ry, ROW_H), v, PD_MUTED, PD_MUTED_SHADOW);
            }
        } else {
            if (sel) pd_fill(c, ix - 4, ry, iw + 8, ROW_H, PD_ROW_SELECTED);
            pd_text(c, ix + 10, pd_text_y(ry, ROW_H), labels[i], sel ? PD_VALUE : PD_LABEL,
                    sel ? PD_VALUE_SHADOW : PD_LABEL_SHADOW);
        }
        ui_add_hit(ui, ix - 4, ry, iw + 8, ROW_H, HIT_OPTION + i);
        if (i < n - 1) ui_row_divider(c, ix - 2, ry + ROW_H - 1, iw + 4);
        ry += ROW_H;
    }
    if (note) pd_text_fit(c, ix, ry + 2, iw, note, PD_MUTED, PD_MUTED_SHADOW);
}

static void tab_bar_page(struct pd_ui* ui, struct pd_canvas* c) {
    const char* labels[UI_BAR_CHOICES];
    bool on[UI_BAR_CHOICES];
    enum pd_tab tabs[UI_BAR_CHOICES];
    const int n = ui_configurable_tabs(ui, tabs);
    for (int i = 0; i < n; i++) {
        labels[i] = ui_tab_label(tabs[i]);
        on[i] = (ui->settings->tabBar >> tabs[i]) & 1;
    }
    toggle_page(ui, c, "TAB BAR", labels, on, NULL, n, "At most 5 on the bar; the rest open from MORE.", NULL);
}

// FieldHud.kt's fieldHudRows: the switch, LAYOUT / LOOK / SIZE (a press cycles them), then which parts show.
static void hud_page(struct pd_ui* ui, struct pd_canvas* c) {
    enum { N = 4 + PD_HUD_PARTS };
    const int parts = ui_hud_parts(ui);
    const struct pd_settings* s = ui->settings;
    const char* labels[N] = { "HUD", "LAYOUT", "LOOK", "SIZE" };
    // WINGS where the host doesn't draw it reads as what's drawn: CORNERS.
    const int layout = s->hudLayout == PD_HUD_WINGS && !ui->hudWingsOffered ? PD_HUD_CORNERS : s->hudLayout;
    const char* values[N] = { NULL, pd_hud_layout_name(layout), pd_hud_look_name(s->hudLook),
                              pd_hud_size_name(s->hudSize) };
    bool on[N] = { s->hud, true, true, true }, muted[N] = { false, !s->hud, !s->hud, !s->hud };
    if (ui->hudLayoutFixed) {
        values[1] = "N/A";
        muted[1] = true;
    }
    for (int i = 0; i < parts; i++) {
        labels[4 + i] = pd_hud_part_name(ui_hud_part(ui, i));
        on[4 + i] = !((s->hudHidden >> ui_hud_part(ui, i)) & 1);
        muted[4 + i] = !s->hud;
    }
    toggle_page(ui, c, "HUD", labels, on, muted, 4 + parts, "Shown over the overworld, off in menus and battles.", values);
}

// MoreScreen: every tab this game has off the bar as an app tile, a line, and the way to SETTINGS' page for it.
void ui_more_page(struct pd_ui* ui, struct pd_canvas* c, const struct pd_game* g) {
    // MoreScreen.kt: square tiles across the whole width with one gap everywhere (between tiles and round the grid), a rule,
    // then the line left of TAB BAR. Tiles are a tab chip's frame, lighter (TILE_LIGHTEN / TILE_LOW), still two-tone.
    enum pd_tab more[UI_BAR_CHOICES];
    int n = ui_more_tabs(ui, g, more);
    int x = MARGIN, w = c->w - 2 * MARGIN;
    // No MORE title over it: the MORE chip is lit on the bar.
    int y = CONTENT_Y, h = c->h - y - 2;
    const bool smallText = pd_font_text_small();
    // The band under the rule: the note's two lines or TAB BAR's button, a gap above and below (40 tall at NORMAL).
    const int gap = 6, bottomH = 2 + 2 * gap + (smallText ? 28 : 40);
    int f = 0;
    for (int i = 0; i < pd_cur->listCount; i++) f += pd_cur->list[i].width;
    int ix = x + f + gap, iy = y + f + gap, iw = w - 2 * (f + gap), gridH = h - 2 * f - gap - bottomH;
    // As many columns as fit tiles 64 wide, four at most - five when the rows wouldn't fit the 3DS's short screen.
    int cols = (iw + gap) / (64 + gap);
    if (cols > 4) cols = 4;
    if (cols < 1) cols = 1;
    int tile = (iw - gap * (cols - 1)) / cols;
    while ((n + cols - 1) / cols * (tile + gap) - gap > gridH && cols < 6) {
        cols++;
        tile = (iw - gap * (cols - 1)) / cols;
    }
    int rows = n > 0 ? (n + cols - 1) / cols : 1, tileH = tile;
    // SMALL: square tiles, four to a row, and the window ends under its note (no empty band between the tiles and the rule).
    if (smallText) {
        int want = 2 * f + gap + rows * (tile + gap) + bottomH;
        if (want < h) h = want;
        gridH = h - 2 * f - gap - bottomH;
    }
    f = pd_list_box(c, x, y, w, h);
    const int capTop = smallText ? 5 : 4, capH = smallText ? 8 : 9;
    uint32_t idle = pd_mix(pd_cur->tabIdleFill, PD_TITLE_FILL, 230); // 0.9
    for (int i = 0; i < n; i++) {
        int tx = ix + (i % cols) * (tile + gap), ty = iy + (i / cols) * (tileH + gap);
        bool pressed = ui->pressedId == HIT_OPTION + i;
        uint32_t fill = pressed ? pd_cur->tabSelectedFill : idle;
        if (pd_style) pd_key(c, tx, ty, tile, tileH, pressed ? &pd_style->tabOpen : &pd_style->button); // MORE's tiles as keys
        else pd_layered_two_tone(c, tx, ty, tile, tileH, 3, pd_cur->chip, pd_cur->chipCount, fill, pd_mix(fill, pd_two_tone_low(fill), 128));
        const struct pd_art* art = ui_tab_art(more[i]);
        int icon = tileH - capH - 18;
        if (icon > 28) icon = 28; // Scale2x's 32 averaged down: the smoothing shows
        if (icon > tile - 12) icon = tile - 12;
        if (icon < 12) icon = 12;
        int block = (art ? icon + 5 : 0) + capH, top = ty + (tileH - block) / 2;
        if (art) {
            if (smallText) ui_icon_smooth(c, art, NULL, 0, tx + (tile - icon) / 2, top, icon);
            else {
                int iconScale = tile >= 52 ? 2 : 1;
                ui_art(c, art, tx + (tile - 16 * iconScale) / 2, ty + (tile - 16 - 16 * iconScale) / 2, iconScale);
            }
        }
        const char* label = ui_tab_label(more[i]);
        int ly = smallText ? top + (art ? icon + 5 : 0) - capTop : ty + tile - 17;
        pd_text_fit(c, tx + 2 + (tile - 4 - pd_text_width(label) > 0 ? (tile - 4 - pd_text_width(label)) / 2 : 0), ly,
                    tile - 4, label, pd_style ? (pressed ? pd_style->tabOpen.text : pd_style->button.text) : pressed ? PD_VALUE : PD_TITLE_TEXT,
                    pd_style ? (pressed ? pd_style->tabOpen.shadow : pd_style->button.shadow) : pressed ? PD_VALUE_SHADOW : PD_TITLE_SHADOW);
        ui_add_hit(ui, tx, ty, tile, tileH, HIT_OPTION + i);
    }
    // The rule: the window's own inner frame, dark over light (Separator).
    int ry = y + h - f - bottomH;
    pd_separator(c, ix, ry, iw, false);
    int bw = 86, bh = 22, by = ry + 2 + gap + ((pd_font_text_small() ? 28 : 40) - bh) / 2;
    pd_text_wrap(c, ix, ry + 2 + gap - (pd_font_text_small() ? 4 : 3), iw - bw - gap, pd_lh(13), pd_font_text_small() ? 2 : 3,
                 pd_tr("Tabs that aren't on the tab bar are here. Pick the bar's tabs in TAB BAR."), PD_LABEL, PD_LABEL_SHADOW);
    int bx = ix + iw - bw;
    ui_button(ui, c, bx, by, bw, bh, "", HIT_MORE_TAB_BAR);
    const int gear = pd_font_text_small() ? 12 : PD_ICON_GEAR.w;
    int lw = gear + 4 + pd_text_width(pd_tr("TAB BAR")), lx = bx + (bw - lw) / 2;
    if (gear != PD_ICON_GEAR.w) ui_icon_smooth(c, NULL, &PD_ICON_GEAR, PD_TITLE_TEXT, lx, by + (bh - gear) / 2, gear);
    else ui_mono(c, &PD_ICON_GEAR, lx, by + (bh - PD_ICON_GEAR.h) / 2, 1, PD_TITLE_TEXT);
    pd_text(c, lx + gear + 4, pd_text_y(by, bh), pd_tr("TAB BAR"), PD_TITLE_TEXT, PD_TITLE_SHADOW);
}

static void confirm(struct pd_ui* ui, struct pd_canvas* c, const char* title, const char* text, const char* yes) {
    int x = MARGIN, w = c->w - 2 * MARGIN;
    int y = CONTENT_Y + 8;
    title_window(c, y, title);
    y += TITLE_H + 4;
    int h = 3 * 16 + 2 * 7 + 6;
    int lf = pd_list_box(c, x, y, w, h);
    pd_text_wrap(c, x + lf + 6, y + lf + 2, w - 2 * (lf + 6), pd_lh(16), 3, pd_tr(text), PD_LABEL, PD_LABEL_SHADOW);
    y += h + 6;
    int bw = 96;
    ui->startId = HIT_NO; // cancel first
    ui_button(ui, c, c->w / 2 - bw - 6, y, bw, 24, yes, HIT_YES);
    ui_button(ui, c, c->w / 2 + 6, y, bw, 24, "CANCEL", HIT_NO);
}

void ui_overlay(struct pd_ui* ui, struct pd_canvas* c) {
    if (ui->overlay == PD_OVERLAY_NONE) return;
    pd_dim(c, 0xE6);
    // Swallows taps beside the windows (they close the overlay).
    ui_add_hit(ui, 0, 0, c->w, c->h, HIT_SCRIM);
    static const char* const FF[PD_FF_CHOICES] = { "2x", "3x", "4x", "5x", "6x", "8x", "10x", "MAX" };
    switch (ui->overlay) {
    case PD_OVERLAY_PICK_SCREEN:
    {
        int skip = ui->pixelOff ? 1 : 0, mode = ui->settings->screenMode - skip;
        pick_list(ui, c, "SCREEN", SCREEN_NAMES + skip, PD_SCREEN_MODES - skip, mode < 0 ? 0 : mode);
        break;
    }
    case PD_OVERLAY_PICK_ASPECT:
        pick_list(ui, c, "ASPECT", ASPECT_NAMES, PD_ASPECTS, ui->settings->aspect);
        break;
    case PD_OVERLAY_PICK_ZOOM:
        if (ui->zoomCount > 0 && ui->zoomLabels)
            pick_list(ui, c, "ZOOM", ui->zoomLabels, ui->zoomCount, ui->settings->zoom);
        break;
    case PD_OVERLAY_PICK_VIEW: {
        const bool expand = ui->viewExpand;
        pick_list(ui, c, "VIEW", VIEW_NAMES, pd_view_count(expand), pd_view_of(ui->settings, expand));
        break;
    }
    case PD_OVERLAY_PICK_SIDE_BARS:
        if (ui->barStyles) {
            pick_list(ui, c, "SIDE BARS", PD_BARS_NAMES, PD_BARS_OFFERED, bars_row(ui->settings->sideBars));
            break;
        }
        pick_list(ui, c, "SIDE BARS", SIDE_BARS_NAMES, 3,
                  ui->settings->sideBars >= 0 && ui->settings->sideBars < 3 ? ui->settings->sideBars : 0);
        break;
    case PD_OVERLAY_PICK_MAP_OPENS:
        pick_list(ui, c, "MAP OPENS ON", MAP_OPENS_NAMES, 3,
                  ui->settings->mapOpensOn >= 0 && ui->settings->mapOpensOn < 3 ? ui->settings->mapOpensOn : 0);
        break;
    case PD_OVERLAY_PICK_FF_MUSIC:
        pick_list(ui, c, "FF MUSIC", FF_MUSIC_NAMES, 3, ff_music_of(ui->settings, true));
        break;
    case PD_OVERLAY_PICK_FONT_TYPE:
        pick_list(ui, c, "FONT TYPE", PD_FONT_TYPE_NAMES, PD_FONT_TYPES, pd_font_type(ui->settings));
        break;
    case PD_OVERLAY_PICK_FONT_SIZE:
        pick_list(ui, c, "FONT SIZE", PD_FONT_SIZE_NAMES, PD_FONT_SIZES, pd_font_size_index(ui->settings));
        break;
    case PD_OVERLAY_PICK_MISSION_FILTER: {
        static const char* const NAMES[] = { "SHOW ALL", "ACTIVE ONLY", "REWARD WAITING", "DONE ONLY" };
        pick_list(ui, c, "FILTER", NAMES, 4, ui->missionFilter & 3);
        break;
    }
    case PD_OVERLAY_PICK_GAME_CLOCK:
        pick_list(ui, c, "GAME CLOCK", GAME_CLOCK_NAMES, 4,
                  ui->settings->gameClock >= 0 && ui->settings->gameClock < 4 ? ui->settings->gameClock : 0);
        break;
    case PD_OVERLAY_PICK_BATTLE_VIEW:
        pick_list(ui, c, "BATTLE VIEW", BATTLE_VIEW_NAMES, 3,
                  ui->settings->battleView >= 0 && ui->settings->battleView < 3 ? ui->settings->battleView : 0);
        break;
    case PD_OVERLAY_PICK_FF:
        pick_list(ui, c, "FAST-FORWARD", FF, PD_FF_CHOICES, pd_ff_index(ui->settings->ffSpeed));
        break;
    case PD_OVERLAY_PICK_SPEED:
        pick_list(ui, c, "GAME SPEED", PD_GAME_SPEEDS, PD_GAME_SPEED_COUNT, ui->settings->gameSpeed);
        break;
    case PD_OVERLAY_PICK_SCENE:
        pick_list(ui, c, SCENE_NAMES[ui->scenePick], PD_SCENE_SPEEDS, PD_SCENE_SPEED_COUNT, ui->settings->sceneSpeed[ui->scenePick]);
        break;
    case PD_OVERLAY_PICK_BOX:
        ui_boxes_overlay(ui, c);
        break;
    case PD_OVERLAY_PICK_THEME: {
        // The same list the app offers today: every year-round theme, then the limited ones in their window.
        static const char* names[32];
        int n = 0, current = 0;
        time_t now = time(NULL);
        const struct pd_theme* worn = pd_theme_current(ui->settings);
        for (int i = 0; i < pd_theme_count && n < 32; i++) {
            if (!pd_theme_available(&pd_themes[i], now)) continue;
            if (&pd_themes[i] == worn) current = n;
            names[n++] = pd_themes[i].label;
        }
        pick_list(ui, c, "THEME", names, n, current);
        break;
    }
    case PD_OVERLAY_PICK_VOLUME:
        pick_list(ui, c, "GAME VOLUME", VOLUMES, 5, ui->settings->gameVolume / 20 - 1);
        break;
    case PD_OVERLAY_PICK_SHINY_ODDS: {
        static const char* names[PD_SHINY_ODDS_CHOICES];
        for (int i = 0; i < PD_SHINY_ODDS_CHOICES; i++) names[i] = shiny_odds_label(i);
        pick_list(ui, c, "SHINY ODDS", names, PD_SHINY_ODDS_CHOICES, ui->settings->shinyOdds);
        break;
    }
    case PD_OVERLAY_PICK_PLAYER_LOOK: {
        const char* opts[15] = { "OFF" };
        int n = 1, cur = 0;
        for (int k = 0; k < 8; k++)
            if ((ui->playerLooks >> k & 1)) {
                if (ui->settings->playerLook == k + 1) cur = n;
                opts[n++] = LOOK_PICK[k];
            }
        for (int k = 0; k < ui->lookMonCount && n < 15; k++) {
            if (ui->settings->playerLook == PD_LOOK_MON + ui->lookMons[k]) cur = n;
            opts[n++] = ui->lookMonNames[k];
        }
        pick_list(ui, c, "PLAYER LOOK", opts, n, cur);
        break;
    }
    case PD_OVERLAY_PICK_RIDE_ON:
        pick_list(ui, c, "RIDE ON", RIDE_ON_NAMES, 3, ui->settings->rideVehicle >= 0 && ui->settings->rideVehicle < 3 ? ui->settings->rideVehicle : 0);
        break;
    case PD_OVERLAY_PICK_FLY_ON:
        pick_list(ui, c, "FLY ON", FLY_ON_NAMES, 4, ui->settings->flightVehicle);
        break;
    case PD_OVERLAY_PICK_LANGUAGE: {
        // AUTO, then each language in its own words (never translated: a player lost in a language finds theirs).
        static const char* names[1 + PD_LANGS];
        names[0] = "AUTO";
        for (int i = 0; i < PD_LANGS; i++) names[1 + i] = pd_lang_name(i);
        int lang = ui->settings->language;
        pick_list(ui, c, "LANGUAGE", names, 1 + PD_LANGS, lang >= 0 && lang < PD_LANGS ? 1 + lang : 0);
        break;
    }
    case PD_OVERLAY_TAB_BAR:
        tab_bar_page(ui, c);
        break;
    case PD_OVERLAY_HUD:
        hud_page(ui, c);
        break;
    case PD_OVERLAY_CONFIRM_SAVE:
        confirm(ui, c, "SAVE STATE",
                "Save a state of the game as it is now? It replaces the last one. The save file isn't touched.",
                "SAVE");
        break;
    case PD_OVERLAY_CONFIRM_LOAD:
        confirm(ui, c, "LOAD STATE",
                "Go back to the saved state? Play since then is lost; the save file isn't touched.", "LOAD");
        break;
    case PD_OVERLAY_CONFIRM_LEAVE:
        confirm(ui, c, "CLOSE GAME",
                "Back to the game list? What the game saved stays saved; anything since is lost.", "CLOSE");
        break;
    case PD_OVERLAY_CONFIRM_RESET:
        confirm(ui, c, "RESET SETTINGS",
                "Put every companion setting back to how it started? Your saves and states aren't touched.", "RESET");
        break;
    case PD_OVERLAY_CONFIRM_FORGET:
        confirm(ui, c, "FORGET A MOVE", ui->centerAsk[ui->centerMove & 3], "FORGET");
        break;
    case PD_OVERLAY_CONFIRM_RESTART:
        confirm(ui, c, "RESTART GAME", "Start the game again from its save? Anything since the last save is lost.", "RESTART");
        break;
    case PD_OVERLAY_CONFIRM_RETRY:
        // BOSS RETRY: the app's card, as a question over the companion (the host opened it when the battle was lost).
        confirm(ui, c, "TRY THAT BATTLE AGAIN?", "Go back to the start of the battle you lost, as if it never happened.",
                "RETRY");
        break;
    default:
        break;
    }
}

void pd_ui_options_view(struct pd_ui* ui,struct pd_canvas* c,const struct pd_game* g,const struct pd_snapshot* s){
    // The host-owned list is SETTINGS' own: its drag target is settingsScroll, not whichever tab the
    // reusable UI was on before (the DS companion keeps a second pd_ui for this list).
    ui->tab=PD_TAB_SETTINGS;
    ui->overlay=PD_OVERLAY_NONE;
    ui->hitCount=0;
    if (!ui->keepBackdrop) pd_backdrop(c);
    ui_settings_tab(ui,c,g,s,NULL);
}

void pd_ui_choices_view_ui(struct pd_ui* ui,struct pd_canvas* c,const char* title,const char* const* choices,int count,int selected){
    if(count<1 || count>8)return;
    ui->pressedId=-1;ui->hitCount=0;
    pd_dim(c,230);
    pick_list(ui,c,title,choices,count,selected);
}

void pd_ui_choices_view(struct pd_canvas* c,const char* title,const char* const* choices,int count,int selected){
    struct pd_ui ui={0};
    pd_ui_choices_view_ui(&ui,c,title,choices,count,selected);
}
