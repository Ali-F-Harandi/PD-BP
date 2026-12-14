/* Private libretro environment commands shared by PokeDaisy's cores and host. */
#ifndef PD_ENV_H
#define PD_ENV_H

#include <stdint.h>

#include "pd_achievements.h"

/* The core's quick menu asks the frontend to turn fast-forward on or off. [data] is a bool. */
#define PD_ENV_SET_FAST_FORWARD 0x20001

/* The core's floating touch screen. The core keeps the game's bottom screen at its full 256 x 192 and asks a host that
 * can draw it to do the output scaling itself, instead of scaling the pixels down into the panel first. [data] is a
 * pd_touch_panel; the pointer stays valid until the core's next frame. active = 0 withdraws the panel. */
#define PD_ENV_SET_TOUCH_PANEL 0x20002
struct pd_touch_panel {
  const uint32_t *pixels; /* src_w x src_h, XRGB8888 (0xFFRRGGBB), as the frame's pixels are */
  int src_w, src_h;
  int x, y, w, h;         /* the screen's place in the core's canvas */
  int active;
};

/* How a core asks whether the frontend draws what PD_ENV_SET_HUD / PD_ENV_SET_COMPANION hand it: once at load, a struct
 * with active = PD_ENV_PROBE. A host that draws it sets active = 1 and returns true. Some frontends return true for every
 * private command and draw nothing (the likely reason a player's GKD 350H Ultra lost the HUD in 1.6.2: it came back on
 * 1.6.0's cores, which never asked), so the answer alone is not enough: a core
 * hands the picture over only when active came back 1, and keeps drawing it into its own canvas otherwise. */
#define PD_ENV_PROBE (-1)

/* The core's field HUD at its own resolution. A ZOOM step grows the core's canvas and the frontend scales it down to
 * the window, so a HUD blended into the picture is resampled with it: sharp at whole steps, soft at 1.25x and 1.5x. A
 * host that can draw it takes the HUD's own picture instead, drawn over its box in the window's pixels, so each HUD
 * pixel reaches the window from the picture once. [data] is a pd_hud; the pixels stay valid until the core's next
 * frame. active = 0 withdraws it. */
#define PD_ENV_SET_HUD 0x20003
struct pd_hud {
  const uint32_t *pixels; /* src_w x src_h, the HUD's own 256x192, ARGB8888, alpha 0 = clear */
  int src_w, src_h;
  int x, y, w, h;         /* the HUD's box in the core's canvas (the 1x top screen's place at every ZOOM step) */
  int pct;                /* 100: the picture over the whole box. 50: each quarter at its own corner, a quarter of the box */
  int active;
};

/* The companion as a window over the running game (the app's COMPANION VIEW > WINDOW on one screen): the core keeps the
 * game's canvas (dimmed), draws the companion into a picture of its own and asks the host to show it in the middle of the
 * window at a whole scale of the window's pixels (pd_companion_place). The host answers with the mouse over it, in the
 * picture's pixels, in the same struct. [data] is a pd_companion; the pixels stay valid until the core's next frame.
 * active = 0 withdraws it. A frontend without the command: the core keeps its companion filling the canvas. */
#define PD_ENV_SET_COMPANION 0x20004
struct pd_companion {
  const uint32_t *pixels; /* src_w x src_h, ARGB8888: alpha 0 past the window's rounded corners, else 0xFF */
  int src_w, src_h;
  int active;
  /* Filled by the host: the mouse in the picture's pixels; inside = over the picture; down = its button held;
   * valid = the host knows the mouse at all. */
  int ptr_x, ptr_y, ptr_inside, ptr_down, ptr_valid;
};

/* The SDL hosts' status bar over the game: its name / place / money, the time and the battery. The core fills it
 * every frame; enabled / active 0 leaves the strip out (the setting, and the menus and overlays). [data] is a
 * pd_status_bar. */
#define PD_ENV_SET_STATUS_BAR 0x20012
struct pd_status_bar {
  const char *title, *place;
  int money;     /* -1 = unknown */
  int enabled, active;
};

/* The host's own settings in the companion's SETTINGS, so a player has one place for all of them (the host's menu then
 * keeps RESUME / SAVE / LOAD / SETTINGS / QUIT). The core calls it every frame: the host fills the rows (A/B BUTTONS,
 * FF SPEED, ...) with their values, acts on [press] (a row's index, set by the core; -1 none) after the core's frame -
 * a value flips or steps, KEYBOARD / HOTKEYS open the host's own page over the game - and sets [open_settings] once
 * when its menu's SETTINGS was picked: the core then opens the companion on SETTINGS at these rows. A frontend without
 * the command: the companion shows no such rows. [data] is a pd_front_rows. */
#define PD_ENV_FRONT_ROWS 0x20005
#define PD_FRONT_ROWS_MAX 8
struct pd_front_rows {
  int press;                            /* in: the row the player pressed this frame, -1 none */
  int count;                            /* out: the rows */
  char label[PD_FRONT_ROWS_MAX][24];
  char value[PD_FRONT_ROWS_MAX][24];    /* "" = a row that opens a page */
  char group[PD_FRONT_ROWS_MAX][16];    /* the companion's SETTINGS group it goes in, as the app has it: "FF / SPEED",
                                           "GAMEPLAY", "SCREEN", "COMPANION", "CONTROLS", "APP" */
  int open_settings;                    /* out: 1 once, when the host's menu asked for the companion's SETTINGS */
};

/* The host's web companion is on: the core draws its companion screen for it every frame, whether or not the companion
 * is open in the game, so the page is a second screen that is always there. [data] is a pd_web_companion, filled by the
 * host: enabled, and the page's latest tap over the companion picture in 0..65535. The core sends the picture back with
 * PD_ENV_SET_COMPANION_PANEL and takes the tap itself; it never reaches the game's buttons. */
#define PD_ENV_WEB_COMPANION 0x20006 /* a new command takes the next number: a core and a host built apart keep agreeing */
struct pd_web_companion {
  int enabled;  /* 1: the host's web server is running; draw and send the companion */
  int x, y;     /* the page's tap, 0..65535 over the companion picture */
  int down;
};

/* The companion picture for the web page: [pixels] is w x h XRGB8888 (0xRRGGBB, as a frame's pixels are), valid until
 * the core's next frame. Sent only while PD_ENV_WEB_COMPANION is enabled. */
#define PD_ENV_SET_COMPANION_PANEL 0x20007
struct pd_companion_panel {
  const uint32_t *pixels;
  int w, h;
};

/* The SDL hosts' status bar: its whole-pixel scale for a window [h] pixels tall, and the strip's height. A core that
 * lays its canvas out for the area under the bar (the DS core) uses the same rule, so both agree on what is left. */
#ifndef PD_GAME_SPEED_COUNT
#define PD_GAME_SPEED_COUNT 7 /* GAME SPEED's choices, the app's order: 1x, 1.5x, 2x, 3x, 4x, 0.5x, 0.25x */
#endif

/* The companion's FF / SPEED and SOUND rows, and REWIND: the SDL hosts own the audio device, the frame loop and the
 * rewind buffer, so the core tells them what the player set instead of keeping it in-house. Sent when one of them
 * changes (not at load: the host's own host.ini values are its default). [data] is a pd_playback. */
#define PD_ENV_SET_PLAYBACK 0x20008
struct pd_playback {
  int volume;  /* 0..100 */
  int muted;
  int ffSpeed; /* 2..10, 0 = MAX: the frames fast-forward runs a turn */
  int rewind;  /* REWIND on */
  int gameSpeed; /* GAME SPEED: an index into PD_GAME_SPEEDS (0 1x, 1 1.5x, 2 2x, 3 3x, 4 4x, 5 0.5x, 6 0.25x) */
};
/* The host's own values, so the companion's rows show what the host is set to when a game opens (the host's host.ini
 * is the one copy both screens write). [data] is a struct pd_playback the host fills. */
#define PD_ENV_GET_PLAYBACK 0x20009

/* The companion's ACHIEVEMENTS tab: the host's RetroAchievements state and the running game's set. [data] is a struct
 * pd_achievements the host fills; false when the host was built without RetroAchievements. The host owns a static copy,
 * so the pointer the core keeps stays valid. */
#define PD_ENV_GET_ACHIEVEMENTS 0x20013

/* The companion's ACHIEVEMENT POPUPS and PROGRESS POPUPS rows: the host's RetroAchievements popup switches, the same two
 * its RETRO page toggles and keeps in ra.ini. [data] is a struct pd_ra_popups. GET fills it; a host without
 * RetroAchievements answers false, which leaves both rows N/A. SET writes it, and the host saves it. */
#define PD_ENV_GET_RA_POPUPS 0x2000B
#define PD_ENV_SET_RA_POPUPS 0x2000C
struct pd_ra_popups {
  int popups;   /* ACHIEVEMENT POPUPS: unlocks, game complete, leaderboards and connection notices */
  int progress; /* PROGRESS POPUPS: a counting achievement's notices; off while popups is off */
};

/* The companion's RESUME GAMES and TIPS rows: the SDL hosts keep both in host.ini. GET fills them; SET writes them and the
 * host saves. A host that doesn't answer leaves the two rows N/A. */
#define PD_ENV_GET_APP_PREFS 0x2000D
#define PD_ENV_SET_APP_PREFS 0x2000E
struct pd_app_prefs {
  int resume; /* RESUME GAMES: save a state when a game closes, load it when it opens */
  int tips;   /* TIPS: a short tip when a game opens */
};

/* The companion's DISCORD, SEND A BUG REPORT and HELP rows: [data] is a const char* URL, or NULL for a capability probe
 * (true = the host can open links). The host opens it in the player's browser and returns true if it did. */
#define PD_ENV_OPEN_URL 0x2000F

/* SHADERS, sent by a core whose companion has the page (the DS core): the host draws the game's picture through
 * FILTER, GRID, GBA COLORS and UNLIT SCREEN at the window's own pixels, where a grid line is a screen pixel and the
 * CRT's mask is real. [data] is a struct pd_shaders. apply = 0 draws the game plain (the companion is open and ON
 * COMPANION is off). The core sends it every frame; nothing sent leaves the host's picture plain. */
#define PD_ENV_SET_SHADERS 0x2000A
struct pd_shaders {
  int filter;   /* 0 NONE, 1 LCD, 2 LCD PAPER, 3 SCANLINES, 4 CRT */
  int grid;     /* 0 SOFT, 1 MEDIUM, 2 STRONG */
  int gbaColors, unlit;
  int apply;
};

/* FF MODE > SMART: the core says the game is waiting for the player, so fast-forward should run at 1x. [data] is a
 * bool; sent every frame while SMART is on. */
#define PD_ENV_SET_FF_WAIT 0x20011

/* The companion's CLICK SOUND and LOW HP BEEP: a short sound the host mixes into the game's audio. [data] is an int
 * pd_sound, or NULL for a capability probe. The host returns true when it played it (or can). */
#define PD_ENV_PLAY_SOUND 0x20010
enum pd_sound { PD_SOUND_CLICK = 0, PD_SOUND_BEEP = 1 };

/* CHEATS: the core says whether a cheat it loaded is running now ([data] a bool: an enabled set of the ROM's cheat file
 * with the companion's CHEATS switch on). Sent when the game loads and whenever that changes. The host idles
 * RetroAchievements while it's true (the app's achievementsIdle); a core that never sends it leaves the host to its own
 * look at the cheat file. */
#define PD_ENV_SET_CHEATS_ACTIVE 0x20014

enum { PD_STATUS_BAR_HEIGHT = 20 };
static inline int pd_status_bar_scale(int h) {
  const int s = h / 240;
  return s < 1 ? 1 : s > 4 ? 4 : s;
}
static inline int pd_status_bar_height(int h) { return PD_STATUS_BAR_HEIGHT * pd_status_bar_scale(h); }

/* Where the host puts the companion's picture in a ow x oh window: the largest whole scale that keeps it within 94% of the
 * window's height and 97% of its width (at least 1), centred. Shared, so the core sizes the picture (pd_companion_size)
 * for exactly the scale the host draws it at. Returns the scale. */
static inline int pd_companion_place(int ow, int oh, int sw, int sh, int *x, int *y, int *w, int *h) {
  int k = sw > 0 && sh > 0 ? (oh * 94 / 100) / sh : 0, kw = sw > 0 ? (ow * 97 / 100) / sw : 0;
  if (kw < k)
    k = kw;
  if (k < 1)
    k = 1;
  *w = sw * k;
  *h = sh * k;
  *x = (ow - *w) / 2;
  *y = (oh - *h) / 2;
  return k;
}

/* The companion window's padding: the companion is drawn this many pixels inside the window's picture on every side, its
 * backdrop running on under the frame (the app's window keeps its tabs clear of its frame the same way). */
#define PD_COMPANION_PAD 6

/* The companion window's picture for a ow x oh window: the companion inside it (PD_COMPANION_PAD round it) 240 to 270 game
 * pixels tall, the companion's own size on Android (a
 * font pixel about 1/240-1/270 of the screen's height; a taller picture drew every slot and row large around the same small
 * text), at the largest whole scale that keeps it within 94% of the window, 88% where that leaves more than 270 rows; as
 * wide as Android's window (0.78 of the window's aspect, between the Thor bottom screen's 1.15:1 and 1.4:1) and at least
 * 320. Returns that scale; 0 = the window can't show it at 2x (a small handheld screen: the companion fills it, as before).
 * [maxW] x [maxH]: the most the core holds. */
static inline int pd_companion_size(int ow, int oh, int maxW, int maxH, int *sw, int *sh) {
  if (ow <= 0 || oh <= 0)
    return 0;
  const int pad2 = 2 * PD_COMPANION_PAD;
  int k = (oh * 94 / 100) / (240 + pad2);
  if (k < 2)
    return 0;
  int h = (oh * 88 / 100) / k - pad2;
  if (h < 240)
    h = 240;
  if (h > 270)
    h = 270;
  int aspect1000 = (int)((long long)ow * 780 / oh); /* 0.78 of the window's aspect, in 1/1000ths */
  if (aspect1000 < 1148)
    aspect1000 = 1148;
  if (aspect1000 > 1400)
    aspect1000 = 1400;
  int w = h * aspect1000 / 1000;
  if (w > (ow * 97 / 100) / k - pad2)
    w = (ow * 97 / 100) / k - pad2;
  if (w < 320) /* the companion's layouts want 320: wider than Android's shape on a 4:3 window */
    w = 320;
  if ((w + pad2) * k > ow * 97 / 100)
    return 0;
  if (w + pad2 > maxW)
    w = maxW - pad2;
  if (h + pad2 > maxH)
    h = maxH - pad2;
  *sw = w + pad2;
  *sh = h + pad2;
  return k;
}

#endif
