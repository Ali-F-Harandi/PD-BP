/* Private libretro environment commands shared by PokeDaisy's cores and host. */
#ifndef PD_ENV_H
#define PD_ENV_H

#include <stddef.h>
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
  int active;             /* 1: a panel over the game, which the host rings in white; 2: one beside the top screen, no ring */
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
  int px;                 /* > 0: drawn for the window (PD_ENV_GET_HUD_ROOM), each HUD pixel this many of the window's, in
                           * the middle of the box; pct is then unused. 0: the picture stretched over the box */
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
                                           "GAMEPLAY", "SCREEN", "COMPANION", "CONTROLS", "APP"; "END" = the list's very end */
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

/* SHINY ODDS: the core says wild Pokémon are made shiny more often than the game's own odds ([data] a bool). Sent when
 * the game loads and whenever that changes; the host idles RetroAchievements while it's true, as for a cheat (the app's
 * achievementsIdle: sets reward a shiny). */
#define PD_ENV_SET_SHINY_ODDS_ACTIVE 0x20019

/* SCENE SPEEDS (the app's SPEED OPTIONS > SCENE SPEEDS): the speed the scene the game is in runs at while fast-forward is
 * off, in place of GAME SPEED. [data] is an int: an index into PD_GAME_SPEEDS (0 1x .. 4 4x), or -1 = GAME SPEED's. A NULL
 * [data] is the probe: a host that answers paces it, and the core shows GAME SPEED and the SCENE SPEEDS rows. */
#define PD_ENV_SET_SCENE_SPEED 0x2001A

/* SIDE BARS (the app's GAME SCREEN > SIDE BARS): what the host draws beside the core's picture where it doesn't fill the
 * window. [data] is a struct pd_side_bars, sent when the game loads and whenever the row changes; a host that never hears
 * it keeps its own (black). MY PICTURES: [dir]'s look/bar-left.png and bar-right.png (side_bars.h), each cropped to fill
 * its side. A NULL [data] is the probe: true = the host draws them. */
#define PD_ENV_SET_SIDE_BARS 0x2001B

/* FF MUSIC STEADY: what the core sends now is at the song's real speed even under fast-forward (a recorded clip,
 * libretro/pd_ffmusic.h), so the host plays every sample instead of keeping one in N. [data] is a bool, sent as it
 * changes; a NULL [data] is the probe: true = the host does this, and the core offers STEADY. */
#define PD_ENV_SET_AUDIO_REALTIME 0x2001C

/* The host's ROMs folder (a const char ** the host points at it): FOLLOWER's, PLAYER LOOK's and TEXT LOOK's sources are
 * looked for there too, not only beside the game (the app's library). Unanswered: beside the game only. */
#define PD_ENV_GET_ROMS_DIR 0x2001D

/* A two-screen console whose frame holds both screens side by side (the 3DS core): where each goes in the window. [w] x [h]
 * is the core's canvas, the window's pixels under the status bar (pokedaisy_panel's size less pd_status_bar_height); the
 * HUD's box and the pointer are in it too. The host draws [at] in order, each a part of the frame (0..1 of its width and
 * height) over its rectangle of the canvas. [data] is a struct pd_screens, sent before the frame it goes with and whenever
 * the places change; count = 0 withdraws it (the frame alone, centred). The probe: count = PD_ENV_PROBE, which a host that
 * does this answers with count = 0 and true. */
#define PD_ENV_SET_SCREENS 0x2001E
#define PD_SCREENS_MAX 4
struct pd_screens {
  int w, h;
  int count;
  struct {
    float sx, sy, sw, sh;
    int x, y, w, h;
    int dim;   /* 0..255: black over everything drawn so far, first (a window over the game) */
    int frame; /* 1: the touch window's frame round it */
  } at[PD_SCREENS_MAX];
  int backdrop; /* 1: SIDE BARS DEFAULT, the first part blurred where nothing covers the canvas */
  int dim;      /* 0..255: black over all of it, under the HUD (the companion's window is up) */
};

/* The host's own save state from the core's quick menu. [data] is an int: 0 = true while there's one to load, 1 = save it,
 * 2 = load it (after this frame, with the host's notice). A NULL [data] is the probe. */
#define PD_ENV_HOST_STATE 0x2001F

/* The mouse / finger over the HUD the host draws (PD_ENV_SET_HUD): where it is on the canvas as that HUD is placed, in
 * RETRO_DEVICE_POINTER's units (-0x7FFF .. 0x7FFF). Not always where RETRO_DEVICE_POINTER says: under the status bar the
 * HUD keeps to the window while the game's picture runs past its bottom edge. False: the two are the same place. */
#define PD_ENV_GET_HUD_POINTER 0x20020
struct pd_hud_pointer {
  int x, y;
};
/* How many of the window's own pixels a box of the core's canvas gets for the HUD (what the status bar covers and what runs
 * past the window left out), so a core can draw its HUD for the window, not for the game's few pixels: [data] is a
 * pd_hud_room, w x h on the canvas in, out_w x out_h back. False: nothing drawn yet, or a host that can't say. */
#define PD_ENV_GET_HUD_ROOM 0x20021
struct pd_hud_room {
  int x, y, w, h;
  int out_w, out_h;
};
enum { PD_SIDE_BARS_DEFAULT, PD_SIDE_BARS_BLACK, PD_SIDE_BARS_PICTURES };
struct pd_side_bars {
  int mode;        /* PD_SIDE_BARS_* */
  const char *dir; /* the companion's folder (its look/ holds the pictures) */
};

/* Dual-screen Linux / desktop host: the host has a second display dedicated to the companion (GB / GBC / GBA) or to
 * the DS touch screen and companion (DS). The core calls PD_ENV_DUAL_SCREEN once a frame: the host fills in whether a
 * second display is present and active, its pixel size, any touch / mouse / wheel input landing on it (0..65535 over
 * the second-screen picture), and host-side screen settings / toggle triggers. The core can also ask the host to flip
 * SWAP SCREENS or SINGLE SCREEN when changed from inside the companion's own SETTINGS (set_swap / set_single >= 0). */
#define PD_ENV_DUAL_SCREEN 0x20022
struct pd_dual_screen {
  int has_dual;         /* out: 1 when the host detected a second display (even while SINGLE SCREEN is on) */
  int enabled;          /* out: 1 when dual-screen output is active now (has_dual && !single_screen) */
  int screen_w;         /* out: second-screen drawable width in pixels */
  int screen_h;         /* out: second-screen drawable height in pixels */
  int ptr_x;            /* out: pointer / touch X over the second-screen picture, 0..65535 */
  int ptr_y;            /* out: pointer / touch Y over the second-screen picture, 0..65535 */
  int ptr_down;         /* out: 1 while touch / left button is pressed on the second screen */
  int ptr_inside;       /* out: 1 while pointer is over the second-screen picture */
  int ptr_wheel;        /* out: scroll wheel notches over the second screen this frame */
  int toggle_companion; /* out: 1 once when the player tapped the host's COMPANION / GAME SCREEN control */
  int single_screen;    /* out: host's SINGLE SCREEN state (0 or 1) */
  int swap_screens;     /* out: host's SWAP SCREENS state (0 or 1) */
  int set_single;       /* in: -1 no change, 0 or 1 to change host's SINGLE SCREEN immediately */
  int set_swap;         /* in: -1 no change, 0 or 1 to change host's SWAP SCREENS immediately */
};

/* Second-screen picture submitted by the core each frame while PD_ENV_DUAL_SCREEN reports enabled = 1.
 * [pixels] is XRGB8888 (0xFFRRGGBB), w x h, valid until the core's next frame (NULL keeps the last picture). */
#define PD_ENV_SET_SECOND_SCREEN 0x20023
enum pd_second_mode { PD_SECOND_COMPANION = 0, PD_SECOND_DS_TOUCH = 1 };
struct pd_second_screen {
  const uint32_t *pixels;
  int w, h;
  int active;            /* 1 = show picture, 0 = inactive */
  int mode;              /* PD_SECOND_COMPANION or PD_SECOND_DS_TOUCH */
  int companion_focused; /* 1 = controller buttons are currently directed to the bottom-screen companion */
  int touch_stretch;     /* 1 = DS TOUCH SCREEN is STRETCH (fill screen, compact edge tab instead of bottom bar) */
  int show_comp_btn;     /* 1 = show the COMPANION / GAME SCREEN bar or edge tab (DS mode) */
};

/* The companion's canvas for a second screen's sw x sh: a whole scale that keeps 320x240 where that comes close to filling
 * it (320x240 on 640x480, 341x256 on 1024x768), else the largest canvas-filling scale (the host smooths the part step):
 * rounding 2.9x down to 2x drew everything small. */
static inline void pd_second_canvas(int sw, int sh, int maxW, int maxH, int *w, int *h) {
  *w = 320, *h = 240;
  if (sw <= 0 || sh <= 0)
    return;
  const double fw = sw / 320.0, fh = sh / 240.0, fit = fw < fh ? fw : fh;
  const int whole = (int)fit;
  const double k = whole >= 1 && fit - whole <= 0.5 ? whole : fit;
  *w = (int)(sw / k + 0.001), *h = (int)(sh / k + 0.001);
  *w = *w < 320 ? 320 : *w > maxW ? maxW : *w;
  *h = *h < 240 ? 240 : *h > maxH ? maxH : *h;
}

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

/* The core started its game again by itself (the companion's RESTART GAME): the host's rewind and achievements start over
 * with it. No [data]. */
#define PD_ENV_RESTARTED 0x20024

/* VIEW MODERN and the smooth fonts in a core's companion window (3ds/core/pd_modern.h). The host draws them for its game
 * list and lends the same functions: the core installs them and draws the window's picture at the scale the host will
 * show it at, so each of the window's pixels is drawn once. The core fills [src_w] x [src_h], its picture's size in its
 * own units (pd_companion_size), every frame it draws the window; the host answers [scale], the whole number it shows
 * that size at (pd_companion_place), and the two tables. A picture sent with PD_ENV_SET_COMPANION that is [src_w] x
 * [src_h] times a whole number u is then u pixels a unit: the host shows it at scale / u, and still answers the mouse in
 * the units. [version] is PD_LOOK_VERSION both ways; a host that doesn't know it, or has no tables, returns false. */
#define PD_ENV_GET_LOOK 0x20025
#define PD_LOOK_VERSION 2
struct pd_modern_ops;
struct pd_smooth_ops;
struct pd_look_lend {
  int version;
  int src_w, src_h; /* in: the picture in the core's units */
  int scale;        /* out */
  const struct pd_modern_ops *shapes;
  const struct pd_smooth_ops *text;
};

/* MY LOOK's COMPANION BACKGROUND: the player's picture behind the companion's tabs, which the host keeps (its game list's
 * SETTINGS picks it). The core asks with its canvas's size in pixels ([w] x [h], at most 4096 a side), [which] (0 = the
 * host's own pick, 1 = the companion's own picture, 2 = the game list's) and [dark] (DARK MODE: the picture dimmed, as the app's backdropScrim);
 * the host answers [px], w * h of 0xRRGGBB rows top first, the picture cut to that shape, good until the next call. False:
 * no such picture (the core draws its own backdrop). [version] is PD_BACKDROP_VERSION both ways. */
#define PD_ENV_GET_BACKDROP 0x20026
#define PD_BACKDROP_VERSION 1
struct pd_backdrop_lend {
  int version;
  int w, h, which;
  bool dark;
  const uint32_t *px; /* out */
};

/* The host's save states folder (a const char ** the host points at it): SETTINGS > FOLDERS > SAVE STATES. Unanswered: the
 * states folder beside the save folder, as ever. */
#define PD_ENV_GET_STATES_DIR 0x20027

/* SPEED ON SCREEN: the game's speed in its picture's top-left corner whenever it isn't 1x, FF's in gold. The host paces the
 * game, so it draws this. [data] is an int, 1 on / 0 off, sent when it changes; NULL is a capability probe (true). A new
 * game's core says it again. */
#define PD_ENV_SET_SPEED_CHIP 0x20028

/* The second screen's picture as a part of the game's own frame, for a core that never holds that part as pixels (the 3DS
 * core's touch screen, drawn by the GPU and read back by the host): [data] is a pd_second_frame, sent before the frame it
 * goes with; sx, sy, sw, sh are fractions of the frame. While active the host crops that part of each frame it's handed into
 * the second screen's picture, and PD_ENV_SET_SECOND_SCREEN (pixels NULL) still says its mode and buttons. active = 0 hands
 * the picture back to PD_ENV_SET_SECOND_SCREEN. A NULL [data] is the probe: a host that does this answers true, and with
 * any other the core keeps that part in the window as before. */
#define PD_ENV_SET_SECOND_FROM_FRAME 0x20029
struct pd_second_frame {
  int active;
  float sx, sy, sw, sh;
};

/* GBA SLOT: a GBA game in the DS's second slot. The core asks for it as a game
 * starts or restarts ([data] a pd_gba_slot; false = the slot stays empty) and copies it; the host may free the ROM once the
 * core has drawn a frame. The save is the chip alone, 128 KB. */
#define PD_ENV_GET_GBA_SLOT 0x20030
struct pd_gba_slot {
  const uint8_t *rom;
  size_t romSize;
  const uint8_t *save;
  size_t saveSize;
};
/* The GBA save as the DS game left it ([data] a pd_gba_slot, its ROM unused), sent once the game is done with it and its own
 * save is on the disk. The host puts the DS save on the disk by its own path first, then stores this one by the save rules
 * and tells the player. false = the DS save couldn't be written: the core keeps it and sends it again. */
#define PD_ENV_SET_GBA_SLOT_SAVE 0x20031
/* The game is about to close ([data] a bool the host sets): with a GBA game in the slot, the core lets both saves finish,
 * sends PD_ENV_SET_GBA_SLOT_SAVE and draws nothing. Before the host's last write of the save and its resume state. */
#define PD_ENV_GET_GBA_SLOT_CLOSING 0x20032

#endif
