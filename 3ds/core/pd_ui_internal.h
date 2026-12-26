// Shared by the companion's tab files (pd_ui_*.c): layout, hit ids and the
// small widgets every tab draws with.
#ifndef PD_UI_INTERNAL_H
#define PD_UI_INTERNAL_H

#include <stddef.h>

#include "pd_icons_gen.h"
#include "pd_style.h"
#include "pd_tr.h"
#include "pd_battle_numbers.h"
#include "pd_hunt.h"
#include "pd_spoilers.h"
#include "pd_ui.h"

// Where a tab's content starts: the tab bar is along the bottom, like the app's
// (pd_ui_draw hands the tabs the canvas above it).
#define CONTENT_Y MARGIN
// The tab bar: 28 tall (22 at TEXT SIZE SMALL, whose labels are smaller), 2 above the edge.
#define TAB_BAR_H (pd_font_size_small() ? 22 : 28)
#define BAR_Y(c) ((c)->h - TAB_BAR_H - 2)
#define MARGIN 4
#define ROW_H pd_list_row(18)

// Hit ids.
// The game pd_ui_draw is drawing (its names and types for the widgets that aren't handed it).
extern const struct pd_game* ui_game;

enum {
    HIT_TAB = 140,         // + tab (past HIT_HOME: 100 + a tab ran into HIT_FF, MORE's TAB BAR and the scroll bar)
    HIT_FF = 110,
    HIT_SCROLL_BAR = 113,  // a list's bar: dragged, not tapped
    HIT_SHOULDER_L = 114,  // the L / R keys at the tab bar's ends while the buttons are the companion's
    HIT_SHOULDER_R = 115,
    HIT_MORE = 130,        // the tab bar's MORE chip
    HIT_HOME = 131,        // the tab bar's HOME chip, at its far left
    HIT_MORE_TAB_BAR = 112, // MORE's TAB BAR button
    HIT_SLOT = 200,        // + party slot
    HIT_SUMMARY_MON = 210, // + party slot: the summary's column
    HIT_SUMMARY_TAKE = 221,
    HIT_BACK = 300,
    HIT_SUMMARY_STATS = 301,
    HIT_SUMMARY_INFO = 302,
    HIT_SUMMARY_LEARN = 303,
    HIT_SUMMARY_MOVE = 304, // + move slot: open the move detail
    HIT_BAG_TAB = 400,     // + the bag's pocket tab (ALL first)
    HIT_BAG_LIST = 410,
    HIT_SETTINGS_LIST = 411, // the SETTINGS list (a drag scrolls it)
    HIT_BAG_USE = 490,
    HIT_BAG_GIVE = 491,
    HIT_ITEM_CANCEL = 492,
    HIT_ITEM_SLOT = 480,   // + party slot
    HIT_ITEM_MOVE = 486,   // + move
    HIT_SETTING = 600,     // + enum setting_row
    // + a pick-list option or an option-page row. Its own range, past every other id: the DS companion's SETTINGS has
    // more than a hundred rows (and the host's), which from 700 ran into YES / NO / the scrim and the map.
    HIT_OPTION = 50000,
    HIT_BAG_SORT = 6090,
    HIT_BOX_SLOT = 6100,   // + slot
    HIT_BOX_PREV = 6140,
    HIT_BOX_NEXT = 6141,
    HIT_BOX_NAME = 6142,
    HIT_BOX_PICK = 6150,   // + box
    HIT_BOX_MESSAGE = 6180,
    HIT_SUMMARY_PC = 6181,
    HIT_BOX_CONFIRM = 6182,
    HIT_BOX_CANCEL = 6183,
    HIT_SUMMARY_SWITCH = 6184,
    HIT_SWITCH_CANCEL = 6185,
    HIT_SUMMARY_EVOLVE = 6186,
    HIT_SUMMARY_HATCH = 6187,
    HIT_SUMMARY_CENTER = 6188, // POKéMON CENTER's button, then its pane's rows:
    HIT_CENTER_HEAL = 6189,
    HIT_CENTER_RELEARN = 6190,
    HIT_CENTER_FORGET = 6191,
    HIT_CENTER_NICKNAME = 6192,
    HIT_CENTER_MOVE = 6193, // + 0..3: FORGET's pick
    HIT_YES = 800,
    HIT_NO = 801,
    HIT_SCRIM = 802,
    HIT_MAP = 900,         // the map itself (where: the touch's start)
    HIT_MAP_REGION = 901,
    HIT_MAP_ME = 902,
    HIT_MAP_PLACES = 903,
    HIT_MAP_FLY = 904,
    HIT_MAP_TAKE_OFF = 905,
    HIT_MAP_AREA = 906,     // the region map's AREA MAP
    HIT_MAP_ZOOM = 907,     // the AREA map's ZOOM / FIT
    HIT_MAP_FLOOR = 910,    // + an AREA map floor (PD_AREA_MAX_FLOORS)
    HIT_FLY_TOWN = 1300,   // + town
    HIT_PLACE = 1000,      // + PLACES row
    HIT_DEX_LIST = 1400,
    HIT_DEX_ROW = 30000,   // + national number (up to 2048)
    HIT_DEX_READ_ONLY = 33000, // + national number, focusable for scrolling
    HIT_NUZ_ROW = 40000,   // + a NUZLOCKE row
    HIT_NUZ_LIST = 40990,  // its list (a drag scrolls it)
    HIT_NUZ_PICK = 40991,  // + 0..2: CAUGHT / MISSED / NOT USED
    HIT_NUZ_ON = 40995,    // the TURN ON button
    HIT_HUNT_ROW = 42000,  // + a HUNT list row (OPTIONS, a pick, EARLIER HUNTS)
    HIT_HUNT_LIST = 42290, // its list (a drag scrolls it)
    HIT_HUNT_START = 42291,
    HIT_HUNT_PLUS = 42292,
    HIT_HUNT_MINUS = 42293,
    HIT_HUNT_FOUND = 42294,
    HIT_HUNT_OPTIONS = 42295,
    HIT_HUNT_LOAD = 42296,
    HIT_HUNT_RESTART = 42297,
    HIT_HUNT_TARGET = 42298,
    HIT_HUNT_YES = 42299,
    HIT_HUNT_NO = 42300,
    HIT_MISSION_ROW = 43000,  // + a MISSIONS list row (the story -1 = the filter's next id below)
    HIT_MISSION_LIST = 43290, // its list (a drag scrolls it)
    HIT_MISSION_FILTER = 43291,
    HIT_GAME_OPTION = 44000, // + a WHICH GAME IS THIS? row (PD_GAME_OPTIONS_MAX)
    HIT_GAME_NONE = 44100,   // its NONE OF THESE
    HIT_BLOCKED_LINK = 44101, // a removed game's page: its one link
    HIT_GAME_LIST = 44101,   // its list (a drag scrolls it)
    HIT_GAME_KEEP = 44102,   // WRONG GAME?'s KEEP
    HIT_GAME_AGAIN = 44103,  // WRONG GAME?'s PICK AGAIN
    HIT_ACH_ROW = 41000,   // + a filtered ACHIEVEMENTS row
    HIT_ACH_LIST = 41090,  // its list (a drag scrolls it)
    HIT_ACH_FILTER = 41091, // the ALL / LOCKED / UNLOCKED filter
    HIT_DEX_TOGGLE = 1900,
    HIT_DEX_PREV = 1901,
    HIT_DEX_NEXT = 1902,
    HIT_DEX_SECTION = 1910, // + section
    HIT_DEX_PAGE = 1920,    // the section's page: a drag scrolls it
    HIT_DEX_FILTER = 1940, // + four filters
    HIT_DEX_CYCLE = 1944,
    HIT_DEX_TYPE = 1945,   // the TYPE filter's row
    HIT_DEX_NAME = 1946,   // the NAME filter's row
    HIT_DEX_PICK = 1950,   // + a TYPE / NAME choice (ALL first)
    HIT_GUIDE_PAGE = 2000, // + page
    HIT_GUIDE_ROW = 2100,  // + entry
    HIT_GUIDE_PIN = 2300,  // + entry: its PIN (WILD PIN)
    HIT_GUIDE_PIN_OFF = 2899, // a greyed PIN: swallows the tap
    HIT_GUIDE_LIST = 2900,
    HIT_NOTICE_OK = 2901,
    HIT_NOTICE_BACK = 2902,
    HIT_SPOIL_HIDE = 2903,   // the SPOILERS question's NO SPOILERS
    HIT_SPOIL_SHOW = 2904,   // its SHOW EVERYTHING
    HIT_SPOIL_REVEAL = 2905, // an unseen DEX entry's SHOW IT
    HIT_BATTLE_SUGGEST = 3000,
    HIT_BATTLE_INFO = 3001,
    HIT_FOE_SLOT = 3010,   // + foe party index
    HIT_BAG_ROW = 20000,   // + item index
    HIT_BAG_ROW_END = HIT_BAG_ROW + PD_POCKET_COUNT * PD_POCKET_SLOTS,
    HIT_BATTLE_CONTROLS = 3020, // INFO / SUGGESTIONS' way back to the controls
    HIT_BATTLE_FIGHT = 3030,
    HIT_BATTLE_BAG = 3031,
    HIT_BATTLE_RUN = 3032,
    HIT_BATTLE_POKEMON = 3033,
    HIT_BATTLE_CANCEL = 3034,
    HIT_BATTLE_MOVE = 3035, // + move
    HIT_BATTLE_UNDO = 3040, // UNDO TURN
    HIT_BATTLE_BALL = 3041, // LAST BALL
    HIT_STATE_SLOT = 3050, // + slot
    HIT_STATE_SAVE = 3070,
    HIT_STATE_LOAD = 3071,
    HIT_STATE_UNDO_SAVE = 3072,
    HIT_STATE_UNDO_LOAD = 3073,
    HIT_OPEN_CARD = 3100,
    HIT_CARD = 3101,
    HIT_SETTINGS_GROUP = 3110, // + SETTINGS' group tab (the rail)
    HIT_FOE_DETAILS = 3120,    // INFO's expand / shrink
    HIT_HOME_MAP = 3160,       // HOME's map card
    HIT_HOME_TRAINER = 3161,   // HOME's trainer card
    HIT_HOME_SHORTCUT = 3170,  // + a HOME shortcut's tab
};

enum setting_row {
    SETTING_SCREEN,
    SETTING_FF,
    SETTING_SAVE_STATE,
    SETTING_LOAD_STATE,
    SETTING_LEAVE,
    SETTING_ASPECT,    // hosts with hasExpand
    SETTING_AUTO_ZOOM,
    SETTING_AUTO_ZOOM_TEXT,   // hosts with hasZoomScenes: AUTO ZOOM IN's per-screen choices
    SETTING_AUTO_ZOOM_MENU,
    SETTING_AUTO_ZOOM_BATTLE,
    SETTING_AUTO_ZOOM_OTHER,
    SETTING_TAB_BAR,   // opens its page
    SETTING_HUD,       // hosts with hasHud: opens its page
    SETTING_FILTER, // optional host LCD display mask
    SETTING_QUICK_MENU, // hosts with hasQuickMenu: two styles, flips in place
    SETTING_QUICK_BTN,  // hosts with hasButtonRows: cycle X / Y / L2 / R2 / L3
    SETTING_COMPANION_BTN,
    SETTING_HUD_BTN,    // also NONE
    SETTING_PERF,      // hosts with hasPerf: flips in place
    SETTING_SPEED_CHIP, // hosts with hasSpeedChip: SPEED ON SCREEN, flips in place
    SETTING_CHEAT_HP, SETTING_CHEAT_PP, SETTING_CHEAT_MONEY, // CHEATS' BUILT IN rows (pd_host_info.builtInCheats)
    SETTING_FF_TOGGLE,
    SETTING_GAME_SPEED,
    SETTING_VOLUME,
    SETTING_MUTE,
    SETTING_DARK,
    SETTING_FF_MODE,
    SETTING_FF_MUSIC,
    SETTING_REWIND,   // hosts with frontendOwnsPlayback: the host's rewind buffer on / off
    SETTING_CHEATS,
    SETTING_THEME,
    SETTING_WILD,
    SETTING_AUTO_RUN,
    SETTING_RUN_INDOORS,
    SETTING_HINTS,
    SETTING_ONE_TAP,
    SETTING_BATTLE_STYLE,
    SETTING_BATTLE_INFO,
    SETTING_BATTLE_VIEW,
    SETTING_FOE_IVS,
    SETTING_RA_POPUPS,
    SETTING_RA_PROGRESS,
    SETTING_FLY_STYLE,
    SETTING_FLIGHT_AREA,
    SETTING_FLY_ON,
    SETTING_RESTART,
    SETTING_RESET,      // hosts with hasCoreRows: every setting back to its default, after a confirm
    SETTING_VIEW,       // VIEW: SCREEN and ASPECT as one pick-list (the full SETTINGS)
    SETTING_REUSABLE_TMS,
    SETTING_INSTANT_TEXT,
    SETTING_AUTO_REFILL,
    SETTING_LOW_HP_BEEP,
    SETTING_FIELD_POISON,
    SETTING_SHINY_ALERT,
    SETTING_UNCAUGHT_ALERT,
    SETTING_LOOK_AROUND,
    SETTING_NO_HMS,
    SETTING_EXP_SHARE,
    SETTING_LEVEL_CAP,
    SETTING_SHINY_ODDS,
    SETTING_BOSS_RETRY,
    SETTING_HEAL_PARTY,
    SETTING_RUNNING_SHOES,
    SETTING_HIDE_BATTLE_MENU,
    SETTING_LAST_BALL,
    SETTING_GUIDE_HINTS,
    SETTING_TURBO_A,
    SETTING_TURBO_B,
    SETTING_TRADE_EVOS,
    SETTING_QUICK_HATCH,
    SETTING_UNDO_TURN,
    SETTING_WILD_PIN,
    SETTING_DAY_NIGHT,
    SETTING_FOLLOWER,
    SETTING_RIDE_ON,
    SETTING_TEXT_LOOK,
    SETTING_PLAYER_LOOK,
    SETTING_RIVAL_LOOK,
    SETTING_NUZLOCKE,
    SETTING_LANGUAGE,   // LANGUAGE: a pick-list, AUTO first
    SETTING_RESUME,     // RESUME GAMES: ON / OFF (the host's own resume state)
    SETTING_TIPS,       // TIPS: ON / OFF (the host's own tips)
    SETTING_DISCORD,    // opens Discord
    SETTING_BUG_REPORT, // opens the feedback page
    SETTING_HELP,       // opens the manual
    SETTING_FONT_TYPE,  // hosts with hasFontType: PIXEL SMALL / PIXEL
    SETTING_GAME_CLOCK, // hosts with gameClockSupported: a pick-list, REAL first
    SETTING_EXPAND_MENUS, // hosts with expandMenusSupported, while EXPAND is on: ON / OFF
    SETTING_SIDE_BARS,    // hosts with sideBarsSupported: DEFAULT / BLACK / MY PICTURES (a pick-list)
    SETTING_SPOILERS,   // hosts with spoilersSupported: SHOW / HIDE (pd_spoil.choice)
    SETTING_BATTLE_COACH, // hosts with battleCoachSupported: ON / OFF, under ONE-TAP MOVES
    SETTING_HINTS_ON_GAME, // hosts with hintsOnGameSupported, BATTLE HINTS on: ON / OFF, under BATTLE COACH
    SETTING_ALWAYS_CATCH, // hosts with alwaysCatchSupported: ON / OFF (OFF IN A NUZLOCKE RUN while one runs)
    SETTING_EASY_FISHING, // hosts with easyFishingSupported: ON / OFF
    SETTING_PLAYS_AS,     // hosts with gameOptions: the game an unknown build is read as (WHICH GAME IS THIS?)
    SETTING_MAP_OPENS_ON, // hosts with areaMapSupported: AUTO / AREA MAP / REGION MAP (a pick-list)
    SETTING_MAP_ITEMS,    // hosts with areaMapSupported: ON / OFF
    SETTING_SETTINGS_FOR, // hosts with perGameSettings: ALL GAMES / THIS GAME, flips in place
    SETTING_RESET_GAME,   // ... RESET THIS GAME, once the game has its own values
    SETTING_STATUS_BAR,   // hosts with hasStatusBar: flips in place
    SETTING_APP_VIEW,     // VIEW: RETRO / MODERN, where the host draws MODERN (pd_modern_installed); flips in place
    SETTING_FONT_SIZE,    // FONT SIZE, where the host draws MODERN (pd_modern_installed): a pick-list of PD_FONT_SIZES
    // The rows on HOME that open the app's pages (the desktop cores': pd_ui_settings.c's PAGES), in its order, and
    // the page's title window, which goes back.
    SETTING_PAGE_QOL, SETTING_PAGE_BATTLE, SETTING_PAGE_SPEED, SETTING_PAGE_DISPLAY, SETTING_PAGE_BACK,
    SETTING_GROUP_TABS,   // GROUP TABS (the desktop cores'): the groups' tabs beside the list, flips in place
    SETTING_IN_GAME,      // LOOK > IN GAME (the desktop cores'): GAME COLORS / MY THEME, flips in place
    // ZOOM must stay out of SETTING_SCENE's block: its rows are SETTING_SCENE + i, so a setting sat inside it read
    // as a scene row (ZOOM's tap opened a scene's pick-list instead and the step never changed).
    SETTING_FRONT,      // + i: the frontend's own rows (pd_host_info.front*), 8 of them at most
    SETTING_FRONT_END = SETTING_FRONT + 8,
    SETTING_ZOOM,       // hosts with zoomCount > 1: EXPAND's steps out (the app's SETTINGS > SCREEN > ZOOM)
    SETTING_SCENE,      // + enum pd_scene: SCENE SPEEDS' rows, each a pick-list; the last, so nothing follows its ids
};

int ui_settings_follow(int scroll, int y, int height);
// SETTINGS' rail: a tap on group [i]'s tab scrolls the list to it.
void ui_settings_group(struct pd_ui* ui, int i);

// The tabs TAB BAR offers, in the bar's order.
#define UI_BAR_CHOICES 12
extern const enum pd_tab UI_BAR_CHOICE[UI_BAR_CHOICES];
const char* ui_tab_label(enum pd_tab t);

// The tab's coloured tile, its game's word on the chip ("BAG"), and whether this game has it.
const struct pd_art* ui_tab_art(enum pd_tab t);
// The HUD page's part rows: SHINY HUNT's only where the host keeps hunts.
static inline int ui_hud_parts(const struct pd_ui* ui) { return PD_HUD_HUNT + ui->huntAvailable + ui->healAvailable; }
// The part on the page's [row]th part row: the ones every host has, then SHINY HUNT and HEAL where they're offered.
static inline int ui_hud_part(const struct pd_ui* ui, int row) {
    return row < PD_HUD_HUNT ? row : row == PD_HUD_HUNT && ui->huntAvailable ? PD_HUD_HUNT : PD_HUD_HEAL;
}
bool ui_tab_available(const struct pd_ui* ui, const struct pd_game* g, enum pd_tab t);
// The tabs off the bar: MORE's page.
void ui_more_page(struct pd_ui* ui, struct pd_canvas* c, const struct pd_game* g);
// An icon at `scale` canvas pixels a pixel.
void ui_mono(struct pd_canvas* c, const struct pd_mono* icon, int x, int y, int scale, uint32_t color);
void ui_art(struct pd_canvas* c, const struct pd_art* art, int x, int y, int scale);
// TEXT SIZE SMALL's line between a list's rows (the bag's divider, on the grey lists): a pixel at [y], [w] wide. Nothing at NORMAL.
void ui_row_divider(struct pd_canvas* c, int x, int y, int w);
// A list row's background (the app's banded rows): every other one ([index] odd) a shade darker; the cursor's row white
// with a drawn arrow at x - 1 (labels go ROW_ARROW = 8 in from x to leave it room).
void ui_list_row_back(struct pd_canvas* c, int x, int y, int w, int index, bool cursor);
// An icon drawn [size] pixels square, smoothed: Scale2x (its edges kept), then averaged down to [size] and blended in.
// One of [art] (its colours) or [mono] (in [color]); 32 x 32 at most.
void ui_icon_smooth(struct pd_canvas* c, const struct pd_art* art, const struct pd_mono* mono, uint32_t color, int x, int y, int size);

void ui_add_hit(struct pd_ui* ui, int x, int y, int w, int h, int id);
bool pd_ui_settings_page_back(struct pd_ui* ui); // SETTINGS' page back to HOME, its own row under the cursor
void ui_add_scroll_hit(struct pd_ui* ui, int x, int y, int w, int h, int id);

// A white framed button; pressed = grey, like the tab chips.
void ui_button(struct pd_ui* ui, struct pd_canvas* c, int x, int y, int w, int h, const char* label, int id);
// The party menu's HP bar: a dark frame, the "HP" tag, a two-tone fill.
void ui_hp_bar(struct pd_canvas* c, int x, int y, int barW, int hp, int maxHp);
void ui_status_badge(struct pd_canvas* c, int x, int y, uint32_t status);
// A message in a list window across the content area.
void ui_notice(struct pd_canvas* c, const char* title, const char* line1, const char* line2);
// WHICH GAME IS THIS? (pd_ui_picker.c): the tab area's page, or [overlay] over the companion; its taps.
void ui_blocked(struct pd_ui* ui, struct pd_canvas* c, const struct pd_game* g, const struct pd_host_info* host);
void ui_game_picker(struct pd_ui* ui, struct pd_canvas* c, const struct pd_host_info* host, bool overlay);
bool ui_game_picker_act(struct pd_ui* ui, int id, int count);
void ui_wrong_game(struct pd_ui* ui, struct pd_canvas* c, const struct pd_host_info* host);
bool ui_wrong_game_act(struct pd_ui* ui, int id);
// A LABEL  VALUE row, the value from ~42% across (OptionLine).
void ui_row(struct pd_canvas* c, int x, int y, int w, const char* label, const char* value, bool selected);
// ui_row with the value column at [valuePct] of the width (the app's labelWeight).
void ui_row_split(struct pd_canvas* c, int x, int y, int w, const char* label, const char* value, bool selected, int valuePct);

bool ui_summary_learn(struct pd_ui*);
void ui_party_tab(struct pd_ui* ui, struct pd_canvas* c, const struct pd_game* g, const struct pd_snapshot* s,
                  const struct pd_host_info* host);
void ui_battle_tab(struct pd_ui* ui, struct pd_canvas* c, const struct pd_game* g, const struct pd_snapshot* s);
void ui_bag_tab(struct pd_ui* ui, struct pd_canvas* c, const struct pd_game* g, const struct pd_snapshot* s,
                const struct pd_host_info* host);
bool ui_bag_act(struct pd_ui* ui, int id, const struct pd_snapshot* s);
// The party's slots for USE / GIVE's pick, the ones it can't go to faded.
void ui_item_grid(struct pd_ui* ui, struct pd_canvas* c, const struct pd_game* g, const struct pd_snapshot* s);
void ui_settings_tab(struct pd_ui* ui, struct pd_canvas* c, const struct pd_game* g, const struct pd_snapshot* s,
                     const struct pd_host_info* host);
void ui_map_closed(void); // another tab is open: the area picture is let go where memory is short
void ui_map_tab(struct pd_ui* ui, struct pd_canvas* c, const struct pd_game* g, const struct pd_snapshot* s,
                const struct pd_host_info* host);
// HOME's map card: the game's region map around the player in x, y, w, h (no frame, label or hits).
void ui_map_thumb(struct pd_canvas* c, const struct pd_game* g, const struct pd_snapshot* s, int x, int y, int w, int h);
void ui_home_tab(struct pd_ui* ui, struct pd_canvas* c, const struct pd_game* g, const struct pd_snapshot* s,
                 const struct pd_host_info* host);
void ui_guide_tab(struct pd_ui* ui, struct pd_canvas* c, const struct pd_game* g, const struct pd_snapshot* s);
void ui_dex_tab(struct pd_ui* ui, struct pd_canvas* c, const struct pd_game* g, const struct pd_snapshot* s);
void ui_states_tab(struct pd_ui* ui, struct pd_canvas* c, const struct pd_host_info* host);
bool ui_states_act(struct pd_ui* ui, int id);
void ui_boxes_tab(struct pd_ui* ui, struct pd_canvas* c, const struct pd_game* g, const struct pd_snapshot* s);
bool ui_boxes_act(struct pd_ui* ui, int id, const struct pd_snapshot* s);
void ui_boxes_overlay(struct pd_ui* ui, struct pd_canvas* c);
void ui_box_message(struct pd_ui* ui, struct pd_canvas* c);
void ui_mon_summary(struct pd_ui* ui, struct pd_canvas* c, const struct pd_game* g, const struct pd_snapshot* s, const struct pd_mon* m,
                    const struct pd_mon* const* column, int columnCount, int shown, bool canTake, const char* pcLabel);
void ui_overlay(struct pd_ui* ui, struct pd_canvas* c);
// TAB BAR's / HUD's / MORE's rows: row i picked.
void ui_toggle_act(struct pd_ui* ui, int i);
// The tabs off the bar (MORE's list), in the bar's order.
int ui_configurable_tabs(const struct pd_ui*, enum pd_tab out[UI_BAR_CHOICES]);
int ui_more_tabs(const struct pd_ui* ui, const struct pd_game* g, enum pd_tab out[UI_BAR_CHOICES]);
// How many tabs TAB BAR has on the bar.
int ui_bar_count(const struct pd_ui* ui);
// Overlays drawn by their tab's file (PLACES, the GUIDE notice).
void ui_places_overlay(struct pd_ui* ui, struct pd_canvas* c, const struct pd_game* g);
void ui_fly_overlay(struct pd_ui* ui, struct pd_canvas* c);
void ui_guide_notice(struct pd_ui* ui, struct pd_canvas* c);
void ui_spoil_ask(struct pd_ui* ui, struct pd_canvas* c); // pd_ui_spoilers.c
// BATTLE COACH (pd_ui_coach.c): its numbers for the battle on screen, the advice line, the card over the moves, a move's tag.
struct ui_coach {
    bool on;            // a single foe, both sides' stats read, the row on
    enum pd_bn_order order;
    char threat[48];    // the foe's hardest hit on you ("40-47% 3HKO"), "" none
    char line[256];     // the advice, "" none
    enum pd_bn_outcome out[4];
    int switchSlot;     // a party slot that does better than staying in, -1 none
    bool speeds;
    long yours, its;
    const struct pd_battle_mon* foe;
};
void ui_coach_numbers(const struct pd_ui* ui, const struct pd_game* g, const struct pd_snapshot* s, struct ui_coach* out);
int ui_coach_line(struct pd_canvas* c, int x, int y, int w, const char* text);
bool ui_coach_strip_shown(const struct ui_coach* n);
int ui_coach_strip(struct pd_canvas* c, const struct pd_game* g, int x, int y, int w, const struct ui_coach* n, bool compact);
int ui_coach_tag(struct pd_canvas* c, int x, int y, enum pd_bn_outcome o);
void ui_coach_band_line(struct pd_canvas* c, int left, int right, int midY, const char* text, uint32_t shadow);
void ui_coach_band_strip(struct pd_canvas* c, int left, int right, int midY, const struct ui_coach* n, uint32_t shadow);
// SHINY HUNT (pd_ui_hunt.c): the tab, a tap on it, BACK through its pages.
void ui_hunt_tab(struct pd_ui* ui, struct pd_canvas* c, const struct pd_game* g, const struct pd_snapshot* s,
                 const struct pd_host_info* host);
bool ui_hunt_act(struct pd_ui* ui, int id);
bool ui_hunt_back(struct pd_ui* ui);
// MISSIONS (pd_ui_missions.c): the tab and a tap on it.
void ui_missions_tab(struct pd_ui* ui, struct pd_canvas* c, const struct pd_game* g);
bool ui_missions_act(struct pd_ui* ui, int id);
bool ui_spoil_act(struct pd_ui* ui, int id);
void ui_dex_pick_overlay(struct pd_ui* ui, struct pd_canvas* c);
// NUZLOCKE (pd_ui_nuzlocke.c): the tab, its pick / confirm, a tap on them.
void ui_nuzlocke_tab(struct pd_ui* ui, struct pd_canvas* c, const struct pd_game* g, const struct pd_host_info* host);
void ui_achievements_tab(struct pd_ui* ui, struct pd_canvas* c, const struct pd_host_info* host);
bool ui_achievements_act(struct pd_ui* ui, int id);
void ui_nuzlocke_overlay(struct pd_ui* ui, struct pd_canvas* c);
bool ui_nuzlocke_act(struct pd_ui* ui, int id);

// A tap each tab's file handles; true if it was theirs.
bool ui_map_act(struct pd_ui* ui, int id);
void ui_dex_next_filter(struct pd_ui* ui);
bool ui_dex_act(struct pd_ui* ui, int id);
bool ui_guide_act(struct pd_ui* ui, int id);
bool ui_battle_act(struct pd_ui* ui, int id);
bool ui_card_act(struct pd_ui* ui, int id);
void ui_card_tab(struct pd_ui* ui, struct pd_canvas* c, const struct pd_game* g, const struct pd_snapshot* s);
bool ui_card_tick(struct pd_ui* ui, unsigned ms);

// BATTLE's touch controls (pd_ui_battle_controls.c): whether they show now, the pane, a tap on it.
bool ui_battle_controls_usable(const struct pd_ui* ui, const struct pd_snapshot* s);
void ui_battle_controls(struct pd_ui* ui, struct pd_canvas* c, const struct pd_game* g, const struct pd_snapshot* s);
bool ui_battle_controls_act(struct pd_ui* ui, int id, const struct pd_snapshot* s);
// The party's slot SUGGESTIONS would send in (not one already out), or -1; a bit per party slot on the field.
int ui_recommended_switch(const struct pd_snapshot* s);
int ui_out_slots(const struct pd_snapshot* s);
// PARTY's grid in the canvas; with [out] / [best] its picker: those slots tagged, tapping sends a Pokémon in.
void ui_party_grid(struct pd_ui* ui, struct pd_canvas* c, const struct pd_game* g, const struct pd_snapshot* s, int best, int out);
// A beveled colour button (PlatinumButton), id < 0 = not tappable.
// What a move does to the foe, as a chip (MultiplierChip): returns its width (c NULL: just measures).
int ui_mult_chip(struct pd_canvas* c, int x, int y, int pct);
// BATTLE STYLE > GEN 5 (pd_ui_battle_gen5.c): the controls' pane, and the closed ball behind INFO / SUGGESTIONS.
void ui_battle_gen5(struct pd_ui* ui, struct pd_canvas* c, const struct pd_game* g, const struct pd_snapshot* s, bool busy);
void ui_gen5_closed_ball(struct pd_canvas* c);
void ui_gen5_warm(struct pd_canvas* c);
// The BATTLE tab's backdrop in GEN 5: the closed ball, or only the strip under the pane while the controls cover it.
void ui_gen5_backdrop(struct pd_ui* ui, struct pd_canvas* c, const struct pd_snapshot* s);
// Whether the BATTLE tab takes GEN 5's look for this game.
bool ui_gen5_style(const struct pd_ui* ui, const struct pd_game* g);
// BATTLE INFO on (INFO, SUGGESTIONS and the move ratings), and the ratings with BATTLE HINTS too.
bool ui_battle_info_on(const struct pd_ui* ui);
bool ui_battle_hints_on(const struct pd_ui* ui);
// The battle's touch input is there for a single battle (whatever the game waits for now).
bool ui_battle_input_on(const struct pd_ui* ui, const struct pd_snapshot* s);
void ui_platinum(struct pd_ui* ui, struct pd_canvas* c, int x, int y, int w, int h, uint32_t fill, uint32_t frame, int id);
// A PlatinumButton's label / back arrow, centred: white on its colour, the window's ink on a Game Boy game's plain box.
void ui_platinum_label(struct pd_canvas* c, int x, int y, int w, int h, const char* text);
void ui_platinum_back(struct pd_canvas* c, int x, int y, int w, int h);
// UNDO TURN's square (ui->undoTurns in its corner), HIT_BATTLE_UNDO.
void ui_undo_button(struct pd_ui* ui, struct pd_canvas* c, int x, int y, int size, bool enabled);
// Blends what was just drawn in a rectangle over [before] (w x h pixels saved first): alpha 0-255.
// Keeps what's under [x, y, w, h] for ui_fade_rect (one rectangle at a time).
const uint32_t* ui_save_rect(const struct pd_canvas* c, int x, int y, int w, int h);
void ui_fade_rect(struct pd_canvas* c, const uint32_t* before, int x, int y, int w, int h, int alpha);
// A type's colour (AppColors.typeColors), and its badge: returns the width.
uint32_t ui_type_color(int type);
int ui_type_badge(struct pd_canvas* c, int x, int y, int type);
// ui_type_badge for a page drawing another game than ui_game (the DS views' summary): its names and its ROM's tags.
int ui_type_badge_for(struct pd_canvas* c, int x, int y, const struct pd_game* g, int type);
// The app's GameTag (Components.kt): one flat colour, a pixel notched from each corner, the text in capitals with the
// games' #424242 shadow, 12 tall, 4 either side, at least [minW] wide. c NULL = measure. Returns the width.
#define UI_TAG_H 12
#define UI_TAG_SHADOW 0x424242u
int ui_game_tag(struct pd_canvas* c, int x, int y, const char* text, uint32_t fill, uint32_t ink, int minW);
// A type tag with its multiplier inside ("GROUND 2x"), TypeBadgeWithLabel's: always drawn (the ROM's tag has no room).
int ui_matchup_tag(struct pd_canvas* c, int x, int y, const struct pd_game* g, int type, int pct);

// The lists' caught / seen mark: a Poké Ball, or a grey one.
void ui_ball(struct pd_canvas* c, int x, int y, bool caught);

// A scrolled list's offset clamped to its content: max(0, total - view).
int ui_clamp_scroll(int scroll, int total, int view);
// The scroll that keeps a row (top..top+h in list pixels) wholly in a view of [view] pixels, moved as little as can be.
int ui_scroll_to(int scroll, int top, int h, int view);
// A thin scroll bar along a list's right edge.
void ui_scroll_bar(struct pd_canvas* c, int x, int y, int h, int scroll, int total, uint32_t color);
// A list's bar to drag (SETTINGS): the rail in x, y, w, h, the thumb for scroll of total with view shown.
#define SCROLL_BAR_W 8
void ui_scroll_rail(struct pd_ui* ui, struct pd_canvas* c, int x, int y, int w, int h, int scroll, int total, int view);
// A list's rail in the room its rows keep clear at their right edge ([right] = the list's inner right): dragged like SETTINGS'.
void ui_list_rail(struct pd_ui* ui, struct pd_canvas* c, int right, int y, int h, int scroll, int total);

#endif
