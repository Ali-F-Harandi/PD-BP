/* PokeDaisy Linux: an SDL2 frontend for the PokeDaisy libretro cores. The companion, HUD, quick menu, FLY / PC /
 * REPEL / BIKE and EXPAND are the cores' own (libretro/, libretro/armgba/), so this host shows exactly what the
 * cores do on every other frontend. It loads the core for the ROM from beside the binary
 * (armGBA for .gba, mGBA for .gb / .gbc, DSperate for .nds), tells it the screen (the pokedaisy_panel option: the core then picks its canvas), shows its frame at a whole scale, and owns
 * what a frontend owns: input, sound, pacing, the battery save and its backups, save states, fast-forward,
 * rewind, the LCD mask and the game list. */
#include "libretro.h"
#ifdef POCKET_VULKAN
#include "hw_vk.h"
#endif
#include "../3ds/desktop/pd_png.h"
#include "display_filter.h"
#include "pd_canvas.h"
#include "pd_menu.h"
#include "pd_style.h"
#include "pd_settings.h"
#include "pd_tr.h"
#include "status_bar.h"
#ifdef POCKET_DISCORD
#include "discord.h"
#endif
#include "test_runs.h"
#ifdef POCKET_PC_GAMES
#include "hw_gl.h"
#include "pc_companion.h"
#include "pc_mailbox.h"
#include "pc_state.h"
#include "pc_preloads.h"
#endif
#include "web.h"
#ifdef POCKET_CLOUD
#include "cloud_host.h"
#endif
#include <SDL.h>
#include <ctype.h>
#include <dirent.h>
#if defined(POCKET_STATIC_CORES)
#include "static_dl.h" // the core is linked in (the Switch's .nro): no dynamic loader
#elif defined(_WIN32)
#include "win32_dl.h"
#else
#include <dlfcn.h>
#endif
#include <errno.h>
#include <fcntl.h>
#include <limits.h>
#include <signal.h>
#include <stdarg.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <strings.h>
#include <sys/stat.h>
#include <time.h>
#include <unistd.h>
#ifdef _WIN32
#include <process.h> // _execv: SETTINGS FILE starts the program again
#endif
#include "pd_fs.h"
#ifdef __APPLE__
#include <mach-o/dyld.h> // _NSGetExecutablePath: macOS has no /proc/self/exe
#endif
#ifdef PD_SWITCH
#include "switch_host.h" // the Switch build's few calls into libnx (docs/plans/switch-port.md)
#endif

/* Pixel art stays pixel art: every texture scales nearest. SDL_SetTextureScaleMode came in SDL 2.0.12 and older firmware
   SDL lacks it (ArkOS's: a game start died on the missing symbol), so it's looked up at run time. Without it the texture keeps
   what SDL_HINT_RENDER_SCALE_QUALITY said when it was made, which is nearest ("0") everywhere but the library's covers. */
static void texture_scale(SDL_Texture *t, int smooth) {
#if defined(_WIN32) || defined(POCKET_STATIC_CORES)
  SDL_SetTextureScaleMode(t, smooth ? SDL_ScaleModeLinear : SDL_ScaleModeNearest); // the SDL2 shipped beside the Windows build
#else
  static int (*setScaleMode)(SDL_Texture *, int);
  static bool looked;
  if (!looked) {
    looked = true;
    *(void **)&setScaleMode = dlsym(RTLD_DEFAULT, "SDL_SetTextureScaleMode");
  }
  if (setScaleMode && t)
    setScaleMode(t, smooth); // SDL_ScaleModeNearest 0, SDL_ScaleModeLinear 1
#endif
}
static void texture_nearest(SDL_Texture *t) { texture_scale(t, 0); }
/* A link the companion opens (PD_ENV_OPEN_URL) in the desktop's browser. SDL_OpenURL came in SDL 2.0.14, past the
   oldest firmware SDL (2.0.10, linux/test_sdl_symbols.py), so it's looked up at run time too: without it, no link. */
static bool open_url(const char *url) {
#if defined(PD_SWITCH)
  (void)url;
  return false; // the Switch build stays offline
#elif defined(_WIN32) || defined(POCKET_STATIC_CORES)
  return SDL_OpenURL(url) == 0; // (a static build has no dlsym of its own: static_dl.h)
#else
  static int (*openUrl)(const char *);
  static bool looked;
  if (!looked) {
    looked = true;
    *(void **)&openUrl = dlsym(RTLD_DEFAULT, "SDL_OpenURL");
  }
  return openUrl && openUrl(url) == 0;
#endif
}
#include "pd_env.h"
#include "side_bars.h"
#include "pd_version.h"

#include "battery.h"
#include "bug_report.h"
#include "library.h"
#include "pick.h"
#include "rom_zip.h"
#include "second_panel.h"
#include "texture_pack.h"
#include "zlib.h" // crc32: the GBA core names a ROM's cheat file by it
#include "shared_save.h"

// Names and paths are cut to their buffers on purpose.
#pragma GCC diagnostic ignored "-Wformat-truncation"

#ifdef PD_RETROACHIEVEMENTS
#include "ra.h"
#include "rc_consoles.h"
#include "rc_libretro.h"
#endif

/* The cores' file ending: dlopen'd .so objects on Linux, .dll on Windows. */
#ifdef _WIN32
#include "SDL_syswm.h"
#include <commdlg.h>
#include <windows.h>
#define PD_CORE_EXT ".dll"
#define PD_HOST_NAME "PokeDaisy"
#elif defined(PD_SWITCH)
#define PD_CORE_EXT ".so" // the name static_cores.c knows the linked core by
#define PD_HOST_NAME "PokeDaisy"
#elif defined(__APPLE__)
#define PD_CORE_EXT ".dylib" // the Mac's cores: in the app's Contents/Frameworks (core_dir)
#define PD_HOST_NAME "PokeDaisy"
#else
#define PD_CORE_EXT ".so"
#define PD_HOST_NAME "PokeDaisy Linux"
#endif

// The window's size without POCKET_FULLSCREEN / POCKET_WINDOW. Windows / Xbox opens at 16:9 so EXPAND has room to widen
// and a DS game can use its side-by-side layout (it needs at least 3:2); the 4:3 size is the Linux handhelds' screen.
#if defined(_WIN32) || defined(PD_SWITCH) || defined(__APPLE__) // the Switch's own screen in handheld mode; docked, the display's mode
#define W 1280
#define H 720
#else
#define W 512
#define H 384
#endif
#define OVERLAY_MAX_W 1024
#define OVERLAY_MAX_H 768
#define KEY_COLOR 0xFF00FFu // the overlay's see-through colour
#define OUT_RATE 48000
#define MODIFIER_TAP_FRAMES 6 // a tap of the MODIFIER alone reaches the game this long (Game Boy menus miss 1-frame presses)

static SDL_Window *physWin[2];
static SDL_Renderer *physRen[2];
static SDL_Window *window;
static SDL_Renderer *renderer;
static SDL_Window *secWindow;
static SDL_Renderer *secRenderer;
static bool hasDualScreen;      // a second screen to use: another display, one window across both (splitMode), POCKET_DUAL_SCREEN=1
static bool handheldFullscreen; // POCKET_FULLSCREEN or non-windowed driver (no desktop window chrome)
static bool dualStartFull;      // initial fullscreen state for opening/reopening the second screen
static bool dualBuiltIn;        // the second screen is the device's own: used unless the player turns it off (a monitor waits to be asked)
static bool panelSecond;        // the second screen is a panel gamescope lends (second_panel.h): it has no window
static SDL_Surface *panelSurface; // what physRen[1] draws on then
static int secondDisplay = -1;  // the display the second window goes to; -1: the one the game's window isn't on
/* One window across both screens (BananaOS shows a 640x960 window on the RG DS's two panels): POCKET_SECOND_SCREEN=below or
 * right splits the window in half. Each half is drawn into a picture of its own with the one renderer, so everything that
 * draws a screen sees one of that size; screens_show puts the two on the window. */
enum split { SPLIT_NONE, SPLIT_BELOW, SPLIT_RIGHT };
static enum split splitMode;
static SDL_Texture *splitTex[2]; // [0] the game's, [1] the second screen's
static int splitW, splitH;       // one half's size
static void split_game(void);
static void split_second(void);
static void screens_show(void);
static void second_show(void);
static void screen_present(SDL_Renderer *r);
static void second_size(int *w, int *h);
static int second_bar(int oh);
static bool secForced = true; // the second window has to be drawn again (opened, uncovered, a new size)
static const char *shot2Path;   // --shot2 PATH: optional screenshot of the second screen
static SDL_AudioDeviceID audio;
static volatile sig_atomic_t running = 1;
static int appError;
static const char *root = ".";
/* plorpOS: --save FILE, the battery save another emulator keeps (its backups then go to DATA/backups);
 * NULL = DATA/saves/ROM.sav, or the save named after the ROM without its extension. */
static const char *saveFile;
static char romsDir[PATH_MAX], savesDir[PATH_MAX], statesDir[PATH_MAX], exeDir[PATH_MAX];
static char message[128];
static unsigned messageUntil;

#if defined(_WIN32) && !defined(PD_UWP) // a packaged app's icon is its manifest's
/* The icon the executable carries (windows/pokedaisy.rc): the title bar, the taskbar and Alt-Tab take it here, so the
 * window does not depend on SDL picking the exe's own. */
static void set_window_icon(SDL_Window *win) {
  if (!win) return;
  SDL_SysWMinfo info;
  SDL_VERSION(&info.version);
  if (!SDL_GetWindowWMInfo(win, &info) || info.subsystem != SDL_SYSWM_WINDOWS || !info.info.win.window) return;
  HICON big = (HICON)LoadImageA(NULL, MAKEINTRESOURCEA(1), IMAGE_ICON, GetSystemMetrics(SM_CXICON),
                                GetSystemMetrics(SM_CYICON), LR_SHARED);
  HICON small = (HICON)LoadImageA(NULL, MAKEINTRESOURCEA(1), IMAGE_ICON, GetSystemMetrics(SM_CXSMICON),
                                  GetSystemMetrics(SM_CYSMICON), LR_SHARED);
  if (big) SendMessage(info.info.win.window, WM_SETICON, ICON_BIG, (LPARAM)big);
  if (small) SendMessage(info.info.win.window, WM_SETICON, ICON_SMALL, (LPARAM)small);
}
#endif

static void stop(int sig) {
  (void)sig;
  running = 0;
}
static void notice(const char *s) {
  snprintf(message, sizeof message, "%s", pd_tr(s));
  messageUntil = SDL_GetTicks() + 2500;
  fprintf(stderr, "%s\n", s);
}

/* ---- input ---- */
enum {
  A,
  B,
  SELECT,
  START,
  RIGHT,
  LEFT,
  UP,
  DOWN,
  R,
  L,
  X,
  Y,
  L2,
  R2,
  MENU,
  L3,
  SUP, // the left stick's directions apart (they're also the D-pad's)
  SDOWN,
  SLEFT,
  SRIGHT,
  R3,
  P1, // the back paddles (the Steam Deck's L4 / R4 / L5 / R5, an Elite pad's), when SDL is given them
  P2,
  P3,
  P4,
  FFKEY, // the keyboard's own: fast-forward held, rewind held, save / load state
  RWKEY,
  SAVEKEY,
  LOADKEY,
  NKEYS
};
static SDL_GameController *controller;
static int linkPlayers; // LINK PLAY's pair file: 2, else 0
static bool rawTrimui;
static bool swapFace; // the host menu's A/B BUTTONS: SWAPPED (host.ini swap_ab)
/* The PANEL presets: the screen the core is told to lay its canvas out for. 0 is the window's own size. */
#define PD_PANEL_PRESETS 5
static const char *panel_preset(int panel) {
  static const char *const panels[PD_PANEL_PRESETS] = {NULL, "1280x720", "1280x800", "1920x1080", "2560x1440"};
  return panel > 0 && panel < PD_PANEL_PRESETS ? panels[panel] : NULL;
}
// A controller's face button, after the host menu's A/B BUTTONS (the keyboard's keys stay where they are).
static int face(int k) {
  if (!swapFace)
    return k;
  return k == A ? B : k == B ? A : k == X ? Y : k == Y ? X : k;
}
static unsigned held, pressed;
static bool inputReset;
static unsigned repeatAt[NKEYS];
/* The keyboard's keys, one per action and the host's FULLSCREEN: the host menu's KEYBOARD page sets them, kept in
 * host.ini (kb_*). A floor of a keyboard can't follow a game pad's layout, so each action has its own key. SDL
 * keycodes; SDLK_UNKNOWN = the row is off. */
enum {
  KB_A, KB_B, KB_X, KB_Y, KB_L, KB_R, KB_L2, KB_R2, KB_L3, KB_START, KB_SELECT,
  KB_UP, KB_DOWN, KB_LEFT, KB_RIGHT, KB_MENU, KB_FF, KB_REWIND, KB_SAVE, KB_LOAD, KB_FULLSCREEN, KB_COUNT
};
// L3: a 3DS game's swap of its two screens (the 3DS core's own button); the GBA / DS cores' quick menu too.
static const char *const kbIds[KB_COUNT] = {"a",      "b",     "x",      "y",    "l1", "r1",     "l2",     "r2", "l3",
                                            "start",  "select", "up",    "down", "left", "right", "menu", "ff",
                                            "rewind", "savestate", "loadstate", "fullscreen"};
static const char *const kbLabels[KB_COUNT] = {"A",   "B",   "X",     "Y",    "L1",   "R1",     "L2",    "R2", "L3",
                                               "START", "SELECT", "UP", "DOWN", "LEFT", "RIGHT", "MENU",
                                               "FAST FORWARD", "REWIND", "SAVE STATE", "LOAD STATE", "FULLSCREEN"};
static const int kbTargets[KB_COUNT] = {A,    B,    X,   Y,    L,      R,      L2,     R2,      L3,  START,   SELECT,
                                        UP,   DOWN, LEFT, RIGHT, MENU,  FFKEY,  RWKEY,  SAVEKEY, LOADKEY, -1};
static int kbKeys[KB_COUNT] = {SDLK_z,   SDLK_x,       SDLK_TAB,  SDLK_f,     SDLK_q,     SDLK_e,   SDLK_1,
                               SDLK_2,   SDLK_3,       SDLK_RETURN,  SDLK_BACKSPACE, SDLK_UP, SDLK_DOWN, SDLK_LEFT, SDLK_RIGHT,
                               SDLK_ESCAPE, SDLK_SPACE, SDLK_r,   SDLK_F2,    SDLK_F4,  SDLK_F11};
static int kbCapture = -1; // the KEYBOARD page's row waiting for a key, -1 none
static const int kbDefaults[KB_COUNT] = {SDLK_z,   SDLK_x,       SDLK_TAB,  SDLK_f,     SDLK_q,     SDLK_e,   SDLK_1,
                                         SDLK_2,   SDLK_3,       SDLK_RETURN,  SDLK_BACKSPACE, SDLK_UP, SDLK_DOWN, SDLK_LEFT, SDLK_RIGHT,
                                         SDLK_ESCAPE, SDLK_SPACE, SDLK_r,   SDLK_F2,    SDLK_F4,  SDLK_F11};
/* A and B always have a key (without them a keyboard player can't press anything on a page): never OFF, and a key one of
 * them has goes to another row only by swapping - A or B takes that row's old key. Returns NULL, or why it was refused. */
static bool kb_protected(int row) { return row == KB_A || row == KB_B; }
static const char *kb_assign(int row, int key) {
  if (row < 0 || row >= KB_COUNT)
    return NULL;
  if (!key && kb_protected(row))
    return row == KB_A ? "A always needs a key" : "B always needs a key";
  const int old = kbKeys[row];
  for (int i = 0; key && i < KB_COUNT; i++)
    if (i != row && kbKeys[i] == key && kb_protected(i) && !old)
      return i == KB_A ? "That key is A's: give this one another" : "That key is B's: give this one another";
  for (int i = 0; key && i < KB_COUNT; i++)
    if (i != row && kbKeys[i] == key)
      kbKeys[i] = kb_protected(i) ? old : SDLK_UNKNOWN; // A / B swap; any other row lets the key go
  kbKeys[row] = key;
  return NULL;
}
/* After host.ini: A and B with a key each (a file from before they were kept, or edited by hand). */
static void kb_keep_ab(void) {
  for (int row = KB_A; row <= KB_B; row++) {
    if (kbKeys[row])
      continue;
    int want = kbDefaults[row];
    for (int i = 0; i < KB_COUNT; i++)
      if (kbKeys[i] == want) {
        want = 0;
        break;
      }
    if (!want) { // its usual key is another row's: the first letter no row has
      for (int k = SDLK_a; k <= SDLK_z && !want; k++) {
        bool used = false;
        for (int i = 0; i < KB_COUNT; i++)
          used |= kbKeys[i] == k;
        if (!used)
          want = k;
      }
    }
    kbKeys[row] = want;
  }
}
static int lastKey;        // the key that went down this frame (that page reads it)
#ifdef PD_RETROACHIEVEMENTS
static bool raPromptInput; // the RetroAchievements prompt is taking text
#endif
#if defined(PD_UWP) && defined(PD_RETROACHIEVEMENTS)
static bool gamePastePending; // a WinRT clipboard read is running for the in-game prompt
#endif
static int keyboard(SDL_Keycode k) {
  for (int i = 0; i < KB_COUNT; i++)
    if (kbKeys[i] && kbKeys[i] == (int)k)
      return kbTargets[i];
  return -1;
}
/* The KEYBOARD page: the in-game host menu's and the game list's SETTINGS page, one list of the same keys. */
static char kbRows[KB_COUNT][48];
static const char *kbPtrs[KB_COUNT];
static struct pd_menu kbMenu;
static void kb_menu_build(void) {
  for (int i = 0; i < KB_COUNT; i++) {
    const char *name = kbKeys[i] ? SDL_GetKeyName((SDL_Keycode)kbKeys[i]) : "OFF";
    snprintf(kbRows[i], sizeof kbRows[i], "%s\t%s", kbLabels[i], kbCapture == i ? "..." : name);
    kbPtrs[i] = kbRows[i];
  }
}
static void kb_menu_open(void) {
  kb_menu_build();
  pd_menu_init(&kbMenu, "KEYBOARD", kbPtrs, KB_COUNT);
  kbMenu.overlay = true;
}
/* POCKET_FACE_LABELS=1: the controller mapping already names the face buttons by their labels (ROCKNIX's PortMaster mapping in
 * its Nintendo layout: SDL's "a" is the button marked A, wherever it sits), so A is A. Else SDL's are an Xbox pad's places
 * (A at the bottom) and the game's follow the GBA's: the bottom one is B, the right one A. */
static bool faceLabels;
/* The CONTROLLER page: which controller input plays each action, set there and kept in host.ini (ctl_*). An input is an
 * SDL_GameControllerButton, or one of the right stick's directions (a handheld's c-stick, which is no button). */
enum {
  CTL_A, CTL_B, CTL_X, CTL_Y, CTL_L, CTL_R, CTL_START, CTL_SELECT,
  CTL_UP, CTL_DOWN, CTL_LEFT, CTL_RIGHT, CTL_MENU, CTL_L3, CTL_R3, CTL_COUNT
};
static const char *const ctlIds[CTL_COUNT] = {"a", "b", "x", "y", "l1", "r1", "start", "select",
                                              "up", "down", "left", "right", "menu", "l3", "r3"};
static const char *const ctlLabels[CTL_COUNT] = {"A", "B", "X", "Y", "L1", "R1", "START", "SELECT",
                                                 "UP", "DOWN", "LEFT", "RIGHT", "MENU", "L3", "R3"};
static const int ctlTargets[CTL_COUNT] = {A, B, X, Y, L, R, START, SELECT, UP, DOWN, LEFT, RIGHT, MENU, L3, R3};
enum { CTL_RS_UP = 1000, CTL_RS_DOWN, CTL_RS_LEFT, CTL_RS_RIGHT }; // the right stick, past half way
static int ctlButtons[CTL_COUNT]; // the input per action, -1 off
static int ctlCapture = -1;        // the row waiting for a button, -1 none
static int lastCtl = -1;           // the input that went down this frame (that page reads it)
static int ctlCancel;              // MENU went down while the page waited for a button
static bool rsHeld[4];             // the right stick's directions held
static int rsKey[4] = {-1, -1, -1, -1}; // the action each pressed (for its release)
static char ctlRows[CTL_COUNT][48];
static const char *ctlPtrs[CTL_COUNT];
static struct pd_menu ctlMenu;
static const char *const ctlInputs[] = {
  "a", "b", "x", "y", "back", "guide", "start", "leftstick", "rightstick", "leftshoulder", "rightshoulder",
  "dpad_up", "dpad_down", "dpad_left", "dpad_right", "paddle1", "paddle2", "paddle3", "paddle4",
  "rs_up", "rs_down", "rs_left", "rs_right"};
#define CTL_INPUTS ((int)(sizeof ctlInputs / sizeof ctlInputs[0]))
#define CTL_BUTTONS 19 // the SDL controller buttons ctlInputs names (SDL 2.0.14's paddles are the last)
static int ctl_input_id(int input) {
  if (input >= CTL_RS_UP && input <= CTL_RS_RIGHT)
    return CTL_INPUTS - 4 + input - CTL_RS_UP;
  return input >= 0 && input < CTL_BUTTONS ? input : -1;
}
static int ctl_input_parse(const char *name) {
  for (int i = 0; i < CTL_INPUTS; i++)
    if (!strcmp(name, ctlInputs[i]))
      return i < CTL_INPUTS - 4 ? i : CTL_RS_UP + i - (CTL_INPUTS - 4);
  return -1;
}
static const char *ctl_input_id_name(int input) {
  int id = ctl_input_id(input);
  return id >= 0 ? ctlInputs[id] : "off";
}
static const char *ctl_input_name(int input) {
  switch (input) {
  case CTL_RS_UP:
    return "RIGHT STICK UP";
  case CTL_RS_DOWN:
    return "RIGHT STICK DOWN";
  case CTL_RS_LEFT:
    return "RIGHT STICK LEFT";
  case CTL_RS_RIGHT:
    return "RIGHT STICK RIGHT";
  default:
    break;
  }
  static const char *const NAMES[CTL_BUTTONS] = {
    "A", "B", "X", "Y", "BACK", "GUIDE", "START", "L STICK", "R STICK", "L1", "R1", "D-UP", "D-DOWN",
    "D-LEFT", "D-RIGHT", "PADDLE 1", "PADDLE 2", "PADDLE 3", "PADDLE 4"};
  return input >= 0 && input < CTL_BUTTONS ? NAMES[input] : "OFF";
}
static void ctl_defaults(void) {
  for (int i = 0; i < CTL_COUNT; i++)
    ctlButtons[i] = -1;
  ctlButtons[CTL_A] = faceLabels ? SDL_CONTROLLER_BUTTON_A : SDL_CONTROLLER_BUTTON_B;
  ctlButtons[CTL_B] = faceLabels ? SDL_CONTROLLER_BUTTON_B : SDL_CONTROLLER_BUTTON_A;
  ctlButtons[CTL_X] = faceLabels ? SDL_CONTROLLER_BUTTON_X : SDL_CONTROLLER_BUTTON_Y;
  ctlButtons[CTL_Y] = faceLabels ? SDL_CONTROLLER_BUTTON_Y : SDL_CONTROLLER_BUTTON_X;
  ctlButtons[CTL_L] = SDL_CONTROLLER_BUTTON_LEFTSHOULDER;
  ctlButtons[CTL_R] = SDL_CONTROLLER_BUTTON_RIGHTSHOULDER;
  ctlButtons[CTL_START] = SDL_CONTROLLER_BUTTON_START;
  ctlButtons[CTL_SELECT] = SDL_CONTROLLER_BUTTON_BACK;
  ctlButtons[CTL_MENU] = SDL_CONTROLLER_BUTTON_GUIDE;
  ctlButtons[CTL_UP] = SDL_CONTROLLER_BUTTON_DPAD_UP;
  ctlButtons[CTL_DOWN] = SDL_CONTROLLER_BUTTON_DPAD_DOWN;
  ctlButtons[CTL_LEFT] = SDL_CONTROLLER_BUTTON_DPAD_LEFT;
  ctlButtons[CTL_RIGHT] = SDL_CONTROLLER_BUTTON_DPAD_RIGHT;
  ctlButtons[CTL_L3] = SDL_CONTROLLER_BUTTON_LEFTSTICK;
  ctlButtons[CTL_R3] = SDL_CONTROLLER_BUTTON_RIGHTSTICK;
}
static void ctl_swap_faces(void) {
  int a = ctlButtons[CTL_A], b = ctlButtons[CTL_B], x = ctlButtons[CTL_X], y = ctlButtons[CTL_Y];
  ctlButtons[CTL_A] = b, ctlButtons[CTL_B] = a;
  ctlButtons[CTL_X] = y, ctlButtons[CTL_Y] = x;
}
static int ctl_key_for_input(int input) {
  for (int i = 0; i < CTL_COUNT; i++)
    if (ctlButtons[i] == input)
      return ctlTargets[i];
  // The back paddles no action took stay the host's own P1..P4, which HOTKEYS can bind (the Steam Deck's L4 / R4 / L5 / R5).
  if (input >= SDL_CONTROLLER_BUTTON_PADDLE1 && input <= SDL_CONTROLLER_BUTTON_PADDLE4)
    return P1 + input - SDL_CONTROLLER_BUTTON_PADDLE1;
  return -1;
}
static void ctl_menu_build(void) {
  for (int i = 0; i < CTL_COUNT; i++) {
    snprintf(ctlRows[i], sizeof ctlRows[i], "%s\t%s", ctlLabels[i], ctlCapture == i ? "..." : ctl_input_name(ctlButtons[i]));
    ctlPtrs[i] = ctlRows[i];
  }
}
static void ctl_menu_open(void) {
  ctl_menu_build();
  pd_menu_init(&ctlMenu, "CONTROLLER", ctlPtrs, CTL_COUNT);
  ctlMenu.overlay = true;
}
/* The right stick as four assignable inputs: a direction pressed holds its action until it comes back. */
static void key(int k, bool isDown);
static void rstick(int dir, bool on) {
  if (on == rsHeld[dir])
    return;
  rsHeld[dir] = on;
  const int input = dir == 0 ? CTL_RS_LEFT : dir == 1 ? CTL_RS_RIGHT : dir == 2 ? CTL_RS_UP : CTL_RS_DOWN;
  if (ctlCapture >= 0) {
    if (on)
      lastCtl = input;
    return;
  }
  if (on) {
    rsKey[dir] = ctl_key_for_input(input);
    if (rsKey[dir] >= 0)
      key(rsKey[dir], true);
  } else {
    if (rsKey[dir] >= 0)
      key(rsKey[dir], false);
    rsKey[dir] = -1;
  }
}
static int joy(int n) {
  static const int map[] = {B, A, Y, X, L, R, SELECT, START, MENU, -1, L2, R2};
  return n >= 0 && n < 12 ? map[n] : -1;
}
/* A direction is held by the D-pad (or the keyboard, the hat) and by the left stick apart: letting go of one keeps it
 * held while the other still has it. */
static unsigned padHeld;  // directions the D-pad, keyboard or hat hold
static bool fromStick;    // key() called by stick_dir
static int stick_of(int dir) { return dir == UP ? SUP : dir == DOWN ? SDOWN : dir == LEFT ? SLEFT : dir == RIGHT ? SRIGHT : -1; }
static void key(int k, bool isDown) {
  if (k < 0)
    return;
  unsigned bit = 1u << k;
  int stick = stick_of(k);
  if (stick >= 0) {
    if (fromStick) {
      if (!isDown && (padHeld & bit))
        return; // the D-pad still holds it
    } else {
      padHeld = isDown ? padHeld | bit : padHeld & ~bit;
      if (!isDown && (held & (1u << stick)))
        return; // the stick still holds it
    }
  }
  if (isDown) {
    if (!(held & bit)) {
      pressed |= bit;
      repeatAt[k] = SDL_GetTicks() + 400;
    }
    held |= bit;
  } else
    held &= ~bit;
}
/* The left stick is the D-pad too, but only when it crosses the threshold: a stick at rest still sends small axis
 * events (the Steam Deck's, all the time), and releasing the direction on each of them let go of a held D-pad. */
static void stick_dir(int stickKey, int dir, bool on) {
  if (on == ((held & (1u << stickKey)) != 0))
    return;
  key(stickKey, on);
  fromStick = true;
  key(dir, on);
  fromStick = false;
}
/* Controllers come and go (a USB or Bluetooth pad, a handheld whose built-in one shows up late): SDL reports the
 * ones it has a mapping for as game controllers (its own database, DATA/gamecontrollerdb.txt, or
 * SDL_GAMECONTROLLERCONFIG, which PortMaster sets). The first one is used; an unmapped device is named in the log
 * so a mapping can be added. */
static void controller_added(int index) {
  if (!SDL_IsGameController(index)) {
    char guid[64];
    SDL_JoystickGetGUIDString(SDL_JoystickGetDeviceGUID(index), guid, sizeof guid);
    fprintf(stderr,
            "Controller without a mapping: %s (%s); add one to "
            "DATA/gamecontrollerdb.txt or SDL_GAMECONTROLLERCONFIG\n",
            SDL_JoystickNameForIndex(index) ? SDL_JoystickNameForIndex(index) : "?", guid);
    return;
  }
  if (controller)
    return;
  controller = SDL_GameControllerOpen(index);
  if (controller)
    fprintf(stderr, "Controller: %s\n", SDL_GameControllerName(controller));
}
static void controller_removed(SDL_JoystickID id) {
  if (!controller || SDL_JoystickInstanceID(SDL_GameControllerGetJoystick(controller)) != id)
    return;
  SDL_GameControllerClose(controller);
  controller = NULL;
  inputReset = true;
  held = 0; // nothing stays pressed on a pad that's gone
  for (int i = 0; i < SDL_NumJoysticks() && !controller; i++)
    if (SDL_IsGameController(i))
      controller_added(i);
}
/* The pointer (a touch screen, or the mouse): where on the core's frame, for RETRO_DEVICE_POINTER. */
static SDL_Rect frameRect;
/* A core's native touch panel: the bottom screen at 256 x 192, scaled straight to its output rectangle. */
static struct pd_touch_panel panelMsg;
static bool panelPending, panelActive;
static SDL_Texture *panelTexture;
static int panelTexW, panelTexH;
/* A core's field HUD at its own resolution, drawn over its box at the window's pixels (a ZOOM step scales the canvas). */
static struct pd_hud hudMsg;
static bool hudPending, hudActive, hudHave; // hudHave: this frame sent one (a frame shown again keeps the last)
static SDL_Texture *hudTexture;
static int hudTexW, hudTexH;
/* A core's SHADERS (PD_ENV_SET_SHADERS): the latest game picture kept, and the filtered one drawn at the window's
 * pixels. The core sends the page's values every frame; with nothing sent the picture stays as it is. */
static struct pd_shaders shaderMsg;
static uint32_t *frameCopy;
static int frameCopyW, frameCopyH, frameCopyCap;
static uint32_t *filteredPixels;
static int filteredCap;
static SDL_Texture *filterTexture;
static int filterTexW, filterTexH;
static int pointerX, pointerY;
static bool pointerDown;
static void script_mouse(void);
static bool pointerHeld; // the left button is down (pointerDown is that, held for at least a frame)
static int pointerPulse;
static int wheelSteps;     // the wheel's notches this frame (+ up), for RETRO_DEVICE_MOUSE
static bool mouseRightHeld; // the right button, for LOOK AROUND (a click script or the real mouse)
static int mouseWindowX, mouseWindowY; // the pointer over the window, for the library (the cores get it normalised)
/* A core's companion window (PD_ENV_SET_COMPANION): its picture in the middle of the window at a whole scale. */
static struct pd_companion compMsg;
static bool compPending, compActive, compHave;
static SDL_Texture *compTexture;
static int compTexW, compTexH;
/* The host's rows in the companion's SETTINGS (PD_ENV_FRONT_ROWS): the core asked (so the menu is the short one), the row
 * it pressed (acted on in run_game, after the frame), and SETTINGS picked in the menu (handed to the core once). */
enum { FRONT_SWAP, FRONT_FFSPEED, FRONT_REWIND, FRONT_LCD, FRONT_KEYBOARD, FRONT_HOTKEYS, FRONT_FULLSCREEN,
       FRONT_SINGLE_SCREEN, FRONT_SWAP_SCREENS, FRONT_CLOSE, FRONT_COUNT };
static bool frontRowsCore;
static int frontPress = -1;
static int frontMap[PD_FRONT_ROWS_MAX];
static int frontMapCount;
static bool frontOpenSettings;
static Uint32 frontCloseUntil; // CLOSE GAME pressed once: the second press that means it counts until then
/* Dual-screen second display state (PD_ENV_DUAL_SCREEN / PD_ENV_SET_SECOND_SCREEN). */
static struct pd_second_screen secMsg;
static uint32_t *secPixels;
static int secPixelsCap, secPixelsW, secPixelsH;
static bool secPixelsDirty;
static SDL_Texture *secTexture;
static int secTexW, secTexH;
static SDL_Texture *secBarTexture;
static int secBarTexW, secBarTexH;
static char secBarKey[96];
static SDL_Texture *focusBarTexture;
static int focusBarTexW;
static char focusBarKey[64];
static uint32_t *secLibPx;
static int secLibBufW, secLibBufH;
static SDL_Texture *secLibTexture;
static int secLibTexW, secLibTexH;
static SDL_Texture *secCoverTex;
static int secCoverGame = -1;
static unsigned secCoverSerial;
static int secMouseX, secMouseY; // on the second screen, in its own pixels
static bool secPtrHeld, secPtrDown, secBtnHeld, secToggleRequested;
static int secPtrPulse, secWheelSteps;
static SDL_Rect secContentRect, secBtnRect;
static int pendingDualSingle = -1, pendingDualSwap = -1;
static bool dual_active(void);
static bool screens_swapped(void);
static void dual_apply(void);
static void dual_set_single_screen(bool on);
static void dual_set_swap(bool on);
static void script_mouse2(void);
static void script_fingers(void);
static bool libraryClick;              // a left press this frame
static bool libraryMenuClick;          // a right press this frame: the game under it opens its menu
static int libraryWheel;               // the wheel this frame, in the game list's own pixels (+ up)
static float libraryWheelRest;         // what's left of it under a pixel
#define WHEEL_NOTCH 48                 // a wheel notch, in those pixels
static bool menuMouseDown, menuMouseUp; // the host menu's left click edges this frame
static int menuWheel;                   // wheel notches this frame (+ up), the host menu's

/* The game's right click: a press let go where it went down (a drag is the DS core's LOOK AROUND) opens the menu, as the
 * game list's opens a game's. */
#define RIGHT_CLICK_SLOP 8
static bool gameMenuClick;
static bool rightDown;
static int rightX, rightY;

/* Where the host last drew the core's HUD (present_game): PD_ENV_GET_HUD_POINTER. */
static SDL_Rect hudPlace;
static bool hud_pointer(struct pd_hud_pointer *p) {
  if (hudPlace.w <= 0 || hudPlace.h <= 0)
    return false;
  const int x = (int)((long)(mouseWindowX - hudPlace.x) * 0xFFFE / hudPlace.w) - 0x7FFF;
  const int y = (int)((long)(mouseWindowY - hudPlace.y) * 0xFFFE / hudPlace.h) - 0x7FFF;
  p->x = x < -0x7FFF ? -0x7FFF : x > 0x7FFF ? 0x7FFF : x;
  p->y = y < -0x7FFF ? -0x7FFF : y > 0x7FFF ? 0x7FFF : y;
  return true;
}

/* Where a box of the core's canvas is in the window for its HUD: the game's picture, less what the status bar's strip or the
 * window's edge takes of it (hudRoom, present_game's). */
static SDL_Rect hudRoom;
static int canvas_w(void);
static int canvas_h(void);
static SDL_Rect hud_box(int x, int y, int w, int h) {
  SDL_Rect r = {0};
  const int cw = canvas_w(), ch = canvas_h();
  if (cw <= 0 || ch <= 0 || hudRoom.w <= 0 || hudRoom.h <= 0)
    return r;
  int x0 = frameRect.x + (int)((long)x * frameRect.w / cw), x1 = frameRect.x + (int)((long)(x + w) * frameRect.w / cw);
  int y0 = frameRect.y + (int)((long)y * frameRect.h / ch), y1 = frameRect.y + (int)((long)(y + h) * frameRect.h / ch);
  x0 = x0 < hudRoom.x ? hudRoom.x : x0;
  y0 = y0 < hudRoom.y ? hudRoom.y : y0;
  x1 = x1 > hudRoom.x + hudRoom.w ? hudRoom.x + hudRoom.w : x1;
  y1 = y1 > hudRoom.y + hudRoom.h ? hudRoom.y + hudRoom.h : y1;
  if (x1 > x0 && y1 > y0)
    r = (SDL_Rect){x0, y0, x1 - x0, y1 - y0};
  return r;
}

static void pointer_at(int x, int y) {
  if (frameRect.w <= 0 || frameRect.h <= 0)
    return;
  int px = (int)((long)(x - frameRect.x) * 0xFFFE / frameRect.w) - 0x7FFF;
  int py = (int)((long)(y - frameRect.y) * 0xFFFE / frameRect.h) - 0x7FFF;
  pointerX = px < -0x7FFF ? -0x7FFF : px > 0x7FFF ? 0x7FFF : px;
  pointerY = py < -0x7FFF ? -0x7FFF : py > 0x7FFF ? 0x7FFF : py;
}
static bool audioLost, outputChanged;
static int key_named(const char *s);
/* POCKET_KEYS="TICK:KEY[:HOLD],...": presses scripted by loop tick (each events() call), held HOLD ticks (2), for
 * tests: KEY is a key name (a, b, up, menu, start, l3, r2 ...: keyNames). */
static struct {
  unsigned at, hold;
  int key;
} script[256];
static int scriptN = -1;
static unsigned tick;
static void key(int k, bool isDown);
static void script_resize(void);
static void script_keys(void) {
  if (scriptN < 0) {
    scriptN = 0;
    char buf[1024], *save = NULL;
    snprintf(buf, sizeof buf, "%s", getenv("POCKET_KEYS") ? getenv("POCKET_KEYS") : "");
    for (char *t = strtok_r(buf, ",", &save); t && scriptN < 256; t = strtok_r(NULL, ",", &save)) {
      char name[16];
      unsigned at, hold = 2;
      if (sscanf(t, "%u:%15[^:]:%u", &at, name, &hold) >= 2 && key_named(name) >= 0) {
        script[scriptN].at = at;
        script[scriptN].hold = hold;
        script[scriptN].key = key_named(name);
        scriptN++;
      }
    }
  }
  for (int i = 0; i < scriptN; i++) {
    if (tick == script[i].at)
      key(script[i].key, true);
    if (tick == script[i].at + script[i].hold)
      key(script[i].key, false);
  }
  tick++;
}
/* POCKET_RAWKEY="TICK:KEYCODE[:HOLD]", a real SDL key event at that tick: the KEYBOARD page's capture, tested. */
static struct {
  unsigned at, hold;
  int key;
} rawscript[16];
static int rawscriptN = -1;
static void script_rawkeys(void) {
  if (rawscriptN < 0) {
    rawscriptN = 0;
    char buf[256], *save = NULL;
    snprintf(buf, sizeof buf, "%s", getenv("POCKET_RAWKEY") ? getenv("POCKET_RAWKEY") : "");
    for (char *t = strtok_r(buf, ",", &save); t && rawscriptN < 16; t = strtok_r(NULL, ",", &save)) {
      unsigned at, hold = 2;
      int code;
      if (sscanf(t, "%u:%d:%u", &at, &code, &hold) >= 2) {
        rawscript[rawscriptN].at = at;
        rawscript[rawscriptN].hold = hold;
        rawscript[rawscriptN].key = code;
        rawscriptN++;
      }
    }
  }
  for (int i = 0; i < rawscriptN; i++) {
    if (tick == rawscript[i].at || tick == rawscript[i].at + rawscript[i].hold) {
      SDL_Event e = {0};
      e.type = tick == rawscript[i].at ? SDL_KEYDOWN : SDL_KEYUP;
      e.key.type = e.type;
      e.key.state = tick == rawscript[i].at ? SDL_PRESSED : SDL_RELEASED;
      e.key.keysym.sym = (SDL_Keycode)rawscript[i].key;
      SDL_PushEvent(&e);
    }
  }
}
static void paste_prompt(void) {
#ifdef PD_RETROACHIEVEMENTS
  if (raPromptInput) {
#ifdef PD_UWP
    pd_uwp_clipboard_request();
    gamePastePending = true;
#else
    char *text = SDL_GetClipboardText();
    if (text) {
      pd_ra_prompt_text(text);
      SDL_free(text);
    }
#endif
    return;
  }
#endif
  library_ra_paste();
}

#ifdef PD_UWP
static void paste_poll(void) {
  char text[4096];
  int result = pd_uwp_clipboard_poll(text, sizeof text);
  if (result > 0) {
#ifdef PD_RETROACHIEVEMENTS
    if (gamePastePending) {
      pd_ra_prompt_text(text);
      gamePastePending = false;
    } else
#endif
      library_ra_paste_text(text);
  } else if (result < 0) {
#ifdef PD_RETROACHIEVEMENTS
    gamePastePending = false;
#endif
  }
}
#endif

static bool prompt_paste_key(const SDL_KeyboardEvent *key) {
  if (key->keysym.sym == SDLK_v && (key->keysym.mod & KMOD_CTRL))
    return true;
  return key->keysym.sym == SDLK_INSERT && (key->keysym.mod & KMOD_SHIFT);
}

static void fullscreen_toggle(void);
static bool window_hotkey(const SDL_KeyboardEvent *k);
static void window_follow(const SDL_WindowEvent *w);
/* The game list's SEARCH field is open (library_searching): text input is on, and the keyboard types into it instead of
 * pressing the game's buttons; its Backspace, Enter and Escape edit, finish and clear it. */
static bool libraryText;
static bool libraryUp; // the game list is in front (its loop), not a game: / opens its SEARCH
static bool is_sec_window(Uint32 winId) {
  return secWindow && winId == SDL_GetWindowID(secWindow);
}
/* Where a place in a window (its own points) is on the screens: true = the second screen. [x], [y] are that screen's pixels
 * (a Retina Mac's window is in points and its renderer in pixels; one window across both screens is split here). A press
 * that started on a screen stays its own until it's let go ([hold]: 0 none, 1 the game's, 2 the second). */
static bool screen_at(Uint32 winId, float wx, float wy, int hold, int *x, int *y) {
  const bool sec = is_sec_window(winId);
  SDL_Window *w = sec ? secWindow : window;
  int ww = 0, wh = 0, ow = 0, oh = 0;
  if (w)
    SDL_GetWindowSize(w, &ww, &wh);
  if (splitMode && splitW > 0 && ww > 0 && wh > 0) {
    const bool below = splitMode == SPLIT_BELOW;
    int px = (int)(wx * (float)(below ? splitW : 2 * splitW) / (float)ww);
    int py = (int)(wy * (float)(below ? 2 * splitH : splitH) / (float)wh);
    const bool isFar = below ? py >= splitH : px >= splitW;
    bool onSecond = dual_active() && isFar != screens_swapped();
    if (hold)
      onSecond = hold == 2;
    if (onSecond ? !screens_swapped() : dual_active() && screens_swapped()) { // that screen is the far half
      if (below)
        py -= splitH;
      else
        px -= splitW;
    }
    *x = px, *y = py;
    return onSecond;
  }
  if (sec)
    second_size(&ow, &oh);
  else if (renderer)
    SDL_GetRendererOutputSize(renderer, &ow, &oh);
  const bool scaled = ww > 0 && wh > 0 && ow > 0 && oh > 0 && (ww != ow || wh != oh);
  *x = scaled ? (int)(wx * (float)ow / (float)ww) : (int)wx;
  *y = scaled ? (int)(wy * (float)oh / (float)wh) : (int)wy;
  return sec;
}
static bool sec_in_rect(int x, int y, const SDL_Rect *r) {
  return r->w > 0 && r->h > 0 && x >= r->x && y >= r->y && x < r->x + r->w && y < r->y + r->h;
}
/* A press, a move or a letting go of the pointer (the mouse's left button, a finger) on one of the two screens. */
enum pointer_act { PTR_MOVE, PTR_DOWN, PTR_UP };
static void pointer_event(bool second, int x, int y, enum pointer_act act) {
  if (second) {
    secMouseX = x, secMouseY = y;
    if (act == PTR_DOWN) {
      secBtnHeld = sec_in_rect(x, y, &secBtnRect);
      if (secBtnHeld)
        secToggleRequested = true;
      else
        secPtrHeld = true, secPtrPulse = 1;
    } else if (act == PTR_UP)
      secPtrHeld = secBtnHeld = false;
    return;
  }
  mouseWindowX = x, mouseWindowY = y;
  pointer_at(x, y);
  if (act == PTR_DOWN) {
    pointerHeld = true;
    pointerPulse = 1; // a click the core sees even when press and release fall in one frame
    libraryClick = true;
    menuMouseDown = true;
  } else if (act == PTR_UP) {
    pointerHeld = false;
    menuMouseUp = true;
  }
}
static int pointer_hold(void) { return secPtrHeld || secBtnHeld ? 2 : pointerHeld ? 1 : 0; }

/* Touch screens. A window manager's touches come as mouse events too, and one screen reads those. On two screens, and
 * where there is no window manager (KMSDRM, the RG DS's firmwares), the fingers themselves are read: SDL makes no mouse
 * event of a finger there, and says which touch screen it was, not which window. */
static bool fingersRead;
#ifndef PD_SWITCH
static bool two_screen_device(void);
static bool touch_is_second(SDL_TouchID id) {
  if (panelSecond) // its touches don't come through SDL: these are the first panel's
    return screens_swapped();
  static struct {
    SDL_TouchID id;
    bool isFar; // the device's second panel
  } known[8];
  static int count;
  for (int i = 0; i < count; i++)
    if (known[i].id == id)
      return known[i].isFar != screens_swapped();
  // One touch screen on a device with two panels is the lower one's; of two, the first is the first panel's.
  bool isFar = SDL_GetNumTouchDevices() < 2 || SDL_GetTouchDevice(0) != id;
  char name[PATH_MAX] = "";
#ifdef __linux__
  // SDL's touch id is the input device's file descriptor there: which device, then where it sits in the machine.
  char link[64], event[256], sys[320];
  snprintf(link, sizeof link, "/proc/self/fd/%lld", (long long)id);
  const ssize_t n = readlink(link, event, sizeof event - 1);
  if (n > 0) {
    event[n] = 0;
    const char *base = strrchr(event, '/');
    snprintf(sys, sizeof sys, "/sys/class/input/%s/device", base ? base + 1 : event);
    if (!realpath(sys, name))
      snprintf(name, sizeof name, "%s", event);
  }
  const char *want = getenv("POCKET_SECOND_TOUCH"); // a part of the second panel's touch device's path in /sys
  if (name[0] && want && *want)
    isFar = strstr(name, want) != NULL;
  else if (two_screen_device() && strstr(name, ".i2c"))
    isFar = strstr(name, "fe5e0000.i2c") != NULL; // the RG DS's lower panel (the upper one's is on another bus)
#endif
  if (count < 8) {
    known[count].id = id;
    known[count++].isFar = isFar;
  }
  fprintf(stderr, "Touch screen: %s is the %s screen's\n", name[0] ? name : "a device", isFar ? "second" : "first");
  return isFar != screens_swapped();
}
static void finger_event(const SDL_TouchFingerEvent *f, Uint32 type) {
  static SDL_FingerID finger[2];
  static bool held[2];
  if (f->touchId == SDL_MOUSE_TOUCHID) // the mouse's own events are read
    return;
  Uint32 id = 0;
#if SDL_VERSION_ATLEAST(2, 0, 12)
  id = SDL_GetWindowFromID(f->windowID) ? f->windowID : 0; // an older SDL leaves it unset
#endif
  bool second = false;
  int x, y, ww = 0, wh = 0;
  int mine = -1; // the screen this finger went down on
  for (int i = 0; i < 2; i++)
    if (held[i] && finger[i] == f->fingerId)
      mine = i;
  if (type != SDL_FINGERDOWN && mine < 0)
    return;
  if (!id && !splitMode) { // no window: the touch screen's own panel
    second = mine >= 0 ? mine == 1 : dual_active() && touch_is_second(f->touchId);
    if (second)
      second_size(&ww, &wh);
    else
      SDL_GetRendererOutputSize(renderer, &ww, &wh);
    x = (int)(f->x * (float)ww), y = (int)(f->y * (float)wh);
  } else {
    SDL_Window *w = id && is_sec_window(id) ? secWindow : window;
    SDL_GetWindowSize(w, &ww, &wh);
    second = screen_at(id, f->x * (float)ww, f->y * (float)wh, mine + 1, &x, &y);
  }
  if (type == SDL_FINGERDOWN) {
    if (held[second]) // a second finger on the same screen
      return;
    held[second] = true, finger[second] = f->fingerId;
  }
  pointer_event(second, x, y, type == SDL_FINGERDOWN ? PTR_DOWN : type == SDL_FINGERUP ? PTR_UP : PTR_MOVE);
  if (type == SDL_FINGERUP)
    held[second] = false;
}
#endif
/* A panel with no window (second_panel.h): taken late or lost, and its touches. */
static void panel_events(void) {
  if (!panelSecond)
    return;
  if (second_panel_poll() != (panelSurface != NULL))
    dual_apply();
  int x, y;
  enum panel_touch t;
  while ((t = second_panel_touch(&x, &y)) != PANEL_TOUCH_NONE)
    pointer_event(!screens_swapped(), x, y, t == PANEL_TOUCH_DOWN ? PTR_DOWN : t == PANEL_TOUCH_UP ? PTR_UP : PTR_MOVE);
}

static void events(void) {
  pressed = 0;
  gameMenuClick = false;
  lastKey = 0;
  menuMouseDown = menuMouseUp = false;
  menuWheel = 0;
  script_rawkeys();
  panel_events();
  SDL_Event e;
  while (SDL_PollEvent(&e)) {
    if (e.type == SDL_QUIT)
      running = 0;
    if (e.type == SDL_JOYDEVICEADDED && !SDL_IsGameController(e.jdevice.which))
      controller_added(e.jdevice.which);
    if (e.type == SDL_AUDIODEVICEREMOVED && !e.adevice.iscapture && audio && e.adevice.which == audio)
      audioLost = true;
    if (e.type == SDL_CONTROLLERDEVICEADDED)
      controller_added(e.cdevice.which);
    if (e.type == SDL_CONTROLLERDEVICEREMOVED)
      controller_removed(e.cdevice.which);
    bool promptOpen = library_ra_prompt();
#ifdef PD_RETROACHIEVEMENTS
    promptOpen = promptOpen || raPromptInput;
#endif
    if (e.type == SDL_KEYDOWN && promptOpen && prompt_paste_key(&e.key)) {
      paste_prompt();
      continue;
    }
    // F11 / Alt+Enter (or the FULLSCREEN row's key): the window's, never the game's. While the KEYBOARD page waits for a
    // key, or a text prompt has the keyboard, it is that key instead.
    if ((e.type == SDL_KEYDOWN || e.type == SDL_KEYUP) && kbCapture < 0 && !promptOpen && window_hotkey(&e.key))
      continue;
    if (libraryText && !promptOpen) {
      if (e.type == SDL_TEXTINPUT) {
        library_text(e.text.text);
        continue;
      }
      if (e.type == SDL_KEYDOWN || e.type == SDL_KEYUP) {
        const SDL_Keycode k = e.key.keysym.sym;
        // Shift+Enter is a cheat code's next line, Tab / Up / Down the cheat form's other field (library.h).
        const bool enter = k == SDLK_RETURN || k == SDLK_KP_ENTER;
        if (e.type == SDL_KEYDOWN)
          library_search_key(k == SDLK_BACKSPACE                     ? LIB_SEARCH_BACKSPACE
                             : k == SDLK_ESCAPE                      ? LIB_SEARCH_CANCEL
                             : enter && (e.key.keysym.mod & KMOD_SHIFT) ? LIB_SEARCH_NEWLINE
                             : enter                                 ? LIB_SEARCH_DONE
                             : k == SDLK_TAB || k == SDLK_UP || k == SDLK_DOWN ? LIB_SEARCH_FIELD
                                                                     : -1);
        continue;
      }
    }
    if (e.type == SDL_KEYDOWN && (kbCapture >= 0 || promptOpen))
      lastKey = (int)e.key.keysym.sym; // the KEYBOARD page's / prompt's next key
    if (e.type == SDL_TEXTINPUT && promptOpen) {
#ifdef PD_RETROACHIEVEMENTS
      if (raPromptInput)
        pd_ra_prompt_text(e.text.text);
      else
#endif
        library_ra_text(e.text.text);
    } else if (e.type == SDL_KEYDOWN && !e.key.repeat && !promptOpen && libraryUp && kbCapture < 0 &&
               library_search_shortcut((int)e.key.keysym.sym)) {
      // / opened the game list's SEARCH: the list sees no key for it
    } else if ((e.type == SDL_KEYDOWN || e.type == SDL_KEYUP) && !e.key.repeat && kbCapture < 0 &&
               !(promptOpen && e.type == SDL_KEYDOWN))
      // The game sees nothing while a key is being bound, nor a typed letter while a text prompt has it ('x' / 'z' are
      // B / A on a keyboard: typing them cancelled or submitted the RetroAchievements prompt).
      key(keyboard(e.key.keysym.sym), e.type == SDL_KEYDOWN);
    if (e.type == SDL_CONTROLLERBUTTONDOWN || e.type == SDL_CONTROLLERBUTTONUP) {
      if (ctlCapture >= 0) {
        // The CONTROLLER page waits for one: MENU is its way out, never a binding.
        if (e.type == SDL_CONTROLLERBUTTONDOWN) {
          if (e.cbutton.button == SDL_CONTROLLER_BUTTON_GUIDE)
            ctlCancel = 1;
          else
            lastCtl = e.cbutton.button;
        }
      } else
        key(ctl_key_for_input(e.cbutton.button), e.type == SDL_CONTROLLERBUTTONDOWN);
    }
    if (e.type == SDL_CONTROLLERAXISMOTION) {
      if (e.caxis.axis == SDL_CONTROLLER_AXIS_TRIGGERLEFT)
        key(L2, e.caxis.value > 16000);
      if (e.caxis.axis == SDL_CONTROLLER_AXIS_TRIGGERRIGHT)
        key(R2, e.caxis.value > 16000);
      if (e.caxis.axis == SDL_CONTROLLER_AXIS_LEFTX) {
        stick_dir(SLEFT, LEFT, e.caxis.value < -16000);
        stick_dir(SRIGHT, RIGHT, e.caxis.value > 16000);
      }
      if (e.caxis.axis == SDL_CONTROLLER_AXIS_LEFTY) {
        stick_dir(SUP, UP, e.caxis.value < -16000);
        stick_dir(SDOWN, DOWN, e.caxis.value > 16000);
      }
      if (e.caxis.axis == SDL_CONTROLLER_AXIS_RIGHTX) {
        rstick(0, e.caxis.value < -16000);
        rstick(1, e.caxis.value > 16000);
      }
      if (e.caxis.axis == SDL_CONTROLLER_AXIS_RIGHTY) {
        rstick(2, e.caxis.value < -16000);
        rstick(3, e.caxis.value > 16000);
      }
    }
    if (!controller && rawTrimui && (e.type == SDL_JOYBUTTONDOWN || e.type == SDL_JOYBUTTONUP))
      key(face(joy(e.jbutton.button)), e.type == SDL_JOYBUTTONDOWN);
    if (!controller && rawTrimui && e.type == SDL_JOYHATMOTION) {
      key(UP, e.jhat.value & SDL_HAT_UP);
      key(DOWN, e.jhat.value & SDL_HAT_DOWN);
      key(LEFT, e.jhat.value & SDL_HAT_LEFT);
      key(RIGHT, e.jhat.value & SDL_HAT_RIGHT);
    }
    if (!controller && rawTrimui && e.type == SDL_JOYAXISMOTION) {
      if (e.jaxis.axis == 2)
        key(L2, e.jaxis.value > 16000);
      if (e.jaxis.axis == 5)
        key(R2, e.jaxis.value > 16000);
    }
    const bool touchCopy = fingersRead && ((e.type == SDL_MOUSEMOTION && e.motion.which == SDL_TOUCH_MOUSEID) ||
                                           ((e.type == SDL_MOUSEBUTTONDOWN || e.type == SDL_MOUSEBUTTONUP) &&
                                            e.button.which == SDL_TOUCH_MOUSEID)); // the finger itself is read below
    if ((e.type == SDL_MOUSEBUTTONDOWN || e.type == SDL_MOUSEBUTTONUP) && !touchCopy) {
      const bool isDown = e.type == SDL_MOUSEBUTTONDOWN;
      int x, y;
      const bool second = screen_at(e.button.windowID, (float)e.button.x, (float)e.button.y, isDown ? 0 : pointer_hold(), &x, &y);
      if (e.button.button == SDL_BUTTON_LEFT)
        pointer_event(second, x, y, isDown ? PTR_DOWN : PTR_UP);
      else
        pointer_event(second, x, y, PTR_MOVE);
      if (e.button.button == SDL_BUTTON_RIGHT && !second) {
        if (isDown) {
          libraryMenuClick = true;
          rightDown = true;
          rightX = x, rightY = y;
        } else {
          gameMenuClick = rightDown && abs(x - rightX) <= RIGHT_CLICK_SLOP && abs(y - rightY) <= RIGHT_CLICK_SLOP;
          rightDown = false;
        }
      }
    }
#ifndef _WIN32
    // The cursor shows while a real mouse is used (not a touch screen's mouse events) and goes at the next key / button.
    if ((e.type == SDL_MOUSEMOTION && e.motion.which != SDL_TOUCH_MOUSEID) ||
        ((e.type == SDL_MOUSEBUTTONDOWN) && e.button.which != SDL_TOUCH_MOUSEID))
      SDL_ShowCursor(SDL_ENABLE);
    else if (e.type == SDL_KEYDOWN || e.type == SDL_CONTROLLERBUTTONDOWN || e.type == SDL_JOYBUTTONDOWN)
      SDL_ShowCursor(SDL_DISABLE);
#endif
    if (e.type == SDL_MOUSEMOTION && !touchCopy) {
      int x, y;
      const bool second = screen_at(e.motion.windowID, (float)e.motion.x, (float)e.motion.y, pointer_hold(), &x, &y);
      pointer_event(second, x, y, PTR_MOVE);
    }
#ifdef PD_SWITCH
    /* The touch screen (handheld): devkitPro's SDL sends finger events and makes no mouse events of them, so the first
     * finger down is the mouse's left button here, at its place on the screen (0..1 each way). */
    if (e.type == SDL_FINGERDOWN || e.type == SDL_FINGERUP || e.type == SDL_FINGERMOTION) {
      static SDL_FingerID finger;
      static bool fingerDown;
      int ww = 0, wh = 0;
      SDL_GetWindowSize(window, &ww, &wh);
      const int fx = (int)(e.tfinger.x * ww), fy = (int)(e.tfinger.y * wh);
      if (e.type == SDL_FINGERDOWN && !fingerDown) {
        fingerDown = true;
        finger = e.tfinger.fingerId;
        mouseWindowX = fx, mouseWindowY = fy;
        pointer_at(fx, fy);
        pointerHeld = true;
        pointerPulse = 1;
        libraryClick = true;
      } else if (fingerDown && e.tfinger.fingerId == finger) {
        mouseWindowX = fx, mouseWindowY = fy;
        pointer_at(fx, fy);
        if (e.type == SDL_FINGERUP)
          fingerDown = pointerHeld = false;
      }
    }
#else
    if (fingersRead && (e.type == SDL_FINGERDOWN || e.type == SDL_FINGERUP || e.type == SDL_FINGERMOTION))
      finger_event(&e.tfinger, e.type);
#endif
    if (e.type == SDL_MOUSEWHEEL) {
      int steps = e.wheel.direction == SDL_MOUSEWHEEL_FLIPPED ? -e.wheel.y : e.wheel.y;
      bool second = is_sec_window(e.wheel.windowID);
      if (splitMode) { // one window: the screen the mouse is over
        int wx = 0, wy = 0, x, y;
        SDL_GetMouseState(&wx, &wy);
        second = screen_at(e.wheel.windowID, (float)wx, (float)wy, 0, &x, &y);
      }
      if (second) {
        secWheelSteps += steps;
        continue;
      }
      wheelSteps += steps;
      // The game list scrolls by pixels: a trackpad's small steps as they come, not rounded up to a notch each.
      float fine = (float)e.wheel.y;
#if SDL_VERSION_ATLEAST(2, 0, 18)
      SDL_version ran;
      SDL_GetVersion(&ran);
      if (SDL_VERSIONNUM(ran.major, ran.minor, ran.patch) >= SDL_VERSIONNUM(2, 0, 18))
        fine = e.wheel.preciseY;
#endif
      if (e.wheel.direction == SDL_MOUSEWHEEL_FLIPPED)
        fine = -fine;
#ifdef __APPLE__
      fine *= 12; // the system's own units: about ten points of a trackpad each, a wheel's notches already accelerated
#else
      fine *= WHEEL_NOTCH;
#endif
      libraryWheelRest += fine;
      libraryWheel += (int)libraryWheelRest;
      libraryWheelRest -= (float)(int)libraryWheelRest;
      menuWheel += steps;
    }
    if (e.type == SDL_WINDOWEVENT && e.window.event == SDL_WINDOWEVENT_CLOSE) {
      if (physWin[1] && e.window.windowID == SDL_GetWindowID(physWin[1])) {
        // Closing the second desktop window switches cleanly to SINGLE SCREEN instead of killing a running game.
        if (hasDualScreen && !handheldFullscreen)
          dual_set_single_screen(true);
        else
          running = 0;
      } else
        running = 0;
    }
    if (e.type == SDL_WINDOWEVENT && e.window.event == SDL_WINDOWEVENT_FOCUS_LOST) {
      if (is_sec_window(e.window.windowID)) {
        secPtrHeld = secPtrDown = secBtnHeld = false;
        secPtrPulse = 0;
      }
      // In dual-screen mode, touching the companion/bottom window moves compositor focus between our own two windows:
      // only drop held buttons when focus has left both PokeDaisy windows completely.
      const bool ownFocus =
          (physWin[0] && (SDL_GetWindowFlags(physWin[0]) & SDL_WINDOW_INPUT_FOCUS)) ||
          (physWin[1] && (SDL_GetWindowFlags(physWin[1]) & SDL_WINDOW_INPUT_FOCUS));
      if (!ownFocus) {
        inputReset = true;
        held = pressed = 0;
        pointerHeld = false; // its button-up may go to the window that took the focus
        pointerPulse = 0;
        pointerDown = false;
        rightDown = false;
        libraryClick = false;
        libraryWheel = 0;
      }
    }
    if (e.type == SDL_WINDOWEVENT && (e.window.event == SDL_WINDOWEVENT_EXPOSED || e.window.event == SDL_WINDOWEVENT_SIZE_CHANGED))
      secForced = true;
    if (e.type == SDL_WINDOWEVENT && e.window.event == SDL_WINDOWEVENT_SIZE_CHANGED)
      outputChanged = true;
    if (e.type == SDL_WINDOWEVENT)
      window_follow(&e.window);
  }
  script_mouse();
  script_mouse2();
  script_fingers();
  script_resize();
  script_keys();
#ifdef PD_UWP
  paste_poll();
#endif
}
/* POCKET_MOUSE="TICK:X:Y[:c],...": where the cursor is (window pixels) from that tick on, ':c' clicking then, ':r' a
 * right click (the game list's menu, the game's) that holds the right button until the next move (LOOK AROUND's drag), ':u' / ':d'
 * a wheel notch, for tests; the same tick numbering as POCKET_KEYS. */
static struct {
  unsigned at;
  int x, y, wheel;
  bool click, right;
} mscript[16];
static int mscriptN = -1;
static void script_mouse(void) {
  if (mscriptN < 0) {
    mscriptN = 0;
    char buf[512], *save = NULL;
    snprintf(buf, sizeof buf, "%s", getenv("POCKET_MOUSE") ? getenv("POCKET_MOUSE") : "");
    for (char *t = strtok_r(buf, ",", &save); t && mscriptN < 16; t = strtok_r(NULL, ",", &save)) {
      unsigned at;
      int x, y;
      char c = 0;
      if (sscanf(t, "%u:%d:%d:%c", &at, &x, &y, &c) >= 3) {
        mscript[mscriptN].at = at;
        mscript[mscriptN].x = x;
        mscript[mscriptN].y = y;
        mscript[mscriptN].wheel = c == 'd' ? -1 : c == 'u' ? 1 : 0;
        mscript[mscriptN].click = c == 'c';
        mscript[mscriptN].right = c == 'r';
        mscriptN++;
      }
    }
  }
  for (int i = 0; i < mscriptN; i++)
    if (tick == mscript[i].at) {
      mouseWindowX = mscript[i].x, mouseWindowY = mscript[i].y;
      pointer_at(mscript[i].x, mscript[i].y);
      // 'r' holds the right button from this tick on (LOOK AROUND's drag); any other scripted move lets it go.
      if (mouseRightHeld && !mscript[i].right) // let go: a click where it went down, else the drag's end
        gameMenuClick = abs(mscript[i].x - rightX) <= RIGHT_CLICK_SLOP && abs(mscript[i].y - rightY) <= RIGHT_CLICK_SLOP;
      if (mscript[i].right && !mouseRightHeld)
        rightX = mscript[i].x, rightY = mscript[i].y;
      mouseRightHeld = mscript[i].right;
      if (mscript[i].right)
        libraryMenuClick = true;
      if (mscript[i].click) {
        pointerPulse = 1;
        libraryClick = true;
        menuMouseDown = menuMouseUp = true; // a click is a press and a release
      }
      wheelSteps += mscript[i].wheel;
      libraryWheel += mscript[i].wheel * WHEEL_NOTCH;
      menuWheel += mscript[i].wheel;
    }
}
/* POCKET_MOUSE2="TICK:X:Y[:c|u|d|p|r],...": the second screen's pointer (in that screen's pixels) clicks, turns the wheel
 * (u / d), goes down and stays (p), moves there (none) or lets go (r), for tests. */
static struct {
  unsigned at;
  int x, y, wheel;
  bool click;
  enum pointer_act finger;
} mscript2[48];
static int mscript2N = -1;
static void script_mouse2(void) {
  if (mscript2N < 0) {
    mscript2N = 0;
    char buf[1024], *save = NULL;
    snprintf(buf, sizeof buf, "%s", getenv("POCKET_MOUSE2") ? getenv("POCKET_MOUSE2") : "");
    for (char *t = strtok_r(buf, ",", &save); t && mscript2N < 48; t = strtok_r(NULL, ",", &save)) {
      unsigned at;
      int x, y;
      char c = 0;
      if (sscanf(t, "%u:%d:%d:%c", &at, &x, &y, &c) >= 3) {
        mscript2[mscript2N].at = at;
        mscript2[mscript2N].x = x;
        mscript2[mscript2N].y = y;
        mscript2[mscript2N].wheel = c == 'd' ? -1 : c == 'u' ? 1 : 0;
        mscript2[mscript2N].click = c == 'c';
        mscript2[mscript2N].finger = c == 'p' ? PTR_DOWN : c == 'r' ? PTR_UP : PTR_MOVE;
        mscript2N++;
      }
    }
  }
  for (int i = 0; i < mscript2N; i++)
    if (tick == mscript2[i].at) {
      secMouseX = mscript2[i].x, secMouseY = mscript2[i].y;
      if (mscript2[i].click) {
        if (sec_in_rect(secMouseX, secMouseY, &secBtnRect))
          secToggleRequested = true;
        else
          secPtrPulse = 1;
      }
      if (mscript2[i].finger != PTR_MOVE)
        pointer_event(true, secMouseX, secMouseY, mscript2[i].finger);
      secWheelSteps += mscript2[i].wheel;
    }
}
/* POCKET_FINGER="TICK:X:Y,...": a finger's tap at that tick, X and Y in thousandths of the touch screen, as a touch screen
 * without a window manager sends it (no window named), for tests. */
static void script_fingers(void) {
#ifndef PD_SWITCH
  const char *p = getenv("POCKET_FINGER");
  unsigned at;
  int x, y, n;
  for (; p && sscanf(p, "%u:%d:%d%n", &at, &x, &y, &n) == 3; p += n, p += *p == ',') {
    if (tick != at && tick != at + 3)
      continue;
    SDL_TouchFingerEvent f = {0};
    f.touchId = 7;
    f.x = (float)x / 1000.0f, f.y = (float)y / 1000.0f;
    if (fingersRead)
      finger_event(&f, tick == at ? SDL_FINGERDOWN : SDL_FINGERUP);
  }
#endif
}
/* POCKET_RESIZE="TICK:WxH,...": resizes the window at that tick, as a dragged edge or fullscreen would, for tests:
 * the core lays its canvas out for the new panel. */
static struct {
  unsigned at;
  int w, h;
} rscript[8];
static int rscriptN = -1;
static void script_resize(void) {
  if (rscriptN < 0) {
    rscriptN = 0;
    char buf[128], *save = NULL;
    snprintf(buf, sizeof buf, "%s", getenv("POCKET_RESIZE") ? getenv("POCKET_RESIZE") : "");
    for (char *t = strtok_r(buf, ",", &save); t && rscriptN < 8; t = strtok_r(NULL, ",", &save)) {
      unsigned at;
      int w, h;
      if (sscanf(t, "%u:%dx%d", &at, &w, &h) == 3 && w > 0 && h > 0) {
        rscript[rscriptN].at = at;
        rscript[rscriptN].w = w;
        rscript[rscriptN].h = h;
        rscriptN++;
      }
    }
  }
  for (int i = 0; i < rscriptN; i++)
    if (tick == rscript[i].at && window) {
      SDL_SetWindowSize(window, rscript[i].w, rscript[i].h);
      outputChanged = true;
    }
}
static void repeat_directions(void) {
  for (int k = RIGHT; k <= DOWN; k++)
    if ((held & (1u << k)) && SDL_GetTicks() >= repeatAt[k]) {
      pressed |= 1u << k;
      repeatAt[k] = SDL_GetTicks() + 90;
    }
}
static bool down(int k) { return (pressed & (1u << k)) != 0; }

/* Hotkeys: a button per action, set on the host menu's HOTKEYS page (host.ini hk_*). FF and rewind act while held,
 * the states on the press. A hotkey's button never reaches the game. The keyboard keeps its own (Space, R, F2, F4;
 * F11 switches fullscreen). */
enum { HK_FF, HK_REWIND, HK_SAVE, HK_LOAD, HK_ACTIONS };
static const char *const hotkeyIds[HK_ACTIONS] = {"ff", "rewind", "savestate", "loadstate"};
static unsigned hotkeyMask;
// The game's own buttons and the menu's stay theirs: A, B, START, SELECT, the D-pad (and the stick's), MENU.
static bool hotkey_assignable(int k) {
  return k == L || k == R || k == X || k == Y || k == L2 || k == R2 || k == L3 || k == R3 || (k >= P1 && k <= P4);
}
// START+SELECT opens the host menu too, unless POCKET_MENU_COMBO=off (PortMaster: there it is the port's exit).
static bool comboMenu = true;
static const struct {
  const char *name;
  int key;
} keyNames[] = {{"a", A},       {"b", B},         {"x", X},         {"y", Y},           {"l1", L},
                {"r1", R},      {"l2", L2},       {"r2", R2},       {"up", UP},         {"down", DOWN},
                {"left", LEFT}, {"right", RIGHT}, {"menu", MENU},   {"select", SELECT}, {"start", START}, {"l3", L3},
                {"sup", SUP},   {"sdown", SDOWN}, {"sleft", SLEFT}, {"sright", SRIGHT}, {"r3", R3},
                {"p1", P1},     {"p2", P2},       {"p3", P3},       {"p4", P4},
                {"save", SAVEKEY}, {"load", LOADKEY}};
static int key_named(const char *s) {
  for (size_t i = 0; i < sizeof keyNames / sizeof keyNames[0]; i++)
    if (!strcmp(s, keyNames[i].name))
      return keyNames[i].key;
  return -1;
}
static const char *key_name(int k) {
  for (size_t i = 0; i < sizeof keyNames / sizeof keyNames[0]; i++)
    if (keyNames[i].key == k)
      return keyNames[i].name;
  return "off";
}
/* ---- the host's settings (DATA/host.ini): what its menu sets ---- */
static struct {
  int ffSpeed; // 0 = MAX (as many frames as fit), else 2..8
  bool rewind, lcd; // LCD FILTER
  bool swapAB; // the controller's A / B and X / Y the other way round (devices disagree on which is SDL's "A")
  bool gcAspect; // DOLPHIN CORE > ASPECT: false 4:3 (the game's own), true 16:9 (the widescreen hack)
  int gcScale;   // DOLPHIN CORE > RESOLUTION: 1x, 2x or 3x the console's own picture
  int hotkey[HK_ACTIONS]; // the HOTKEYS page's button per action, -1 none
  int dsHotkey[HK_ACTIONS];
  int modifier;
  bool fullscreen; // the FULLSCREEN setting (F11 / Alt+Enter on a desktop)
  bool fullPicked; // the player has set it: else a device with two screens of its own fills both (dual_starts_full)
  int panel;       // the PANEL setting: 0 = the window's size, else a preset the core lays out for
  bool sharedSaves;
  // The desktop window as it was left (windowedHost only): its size, its place (winPlaced), and whether it was maximized.
  int winW, winH, winX, winY;
  bool winPlaced, maximized;
  bool web;        // WEB COMPANION: the core's picture in a browser on the local network
  bool discord;    // DISCORD STATUS: the game being played on the player's Discord profile (discord.h)
  int volume;      // GAME VOLUME: 20..100, the core's samples scaled on their way to the device
  bool muted;      // MUTE GAME
  bool dsMelon;    // DS CORE: the second DS core (melonDS with real EXPAND) rather than the package's default one
  char romDir[PATH_MAX], saveDir[PATH_MAX]; // a folder of the player's, from SETTINGS > FOLDERS
  bool resume; // RESUME GAMES: save a state when a game closes, load it when it opens
  bool tips;   // TIPS: a short tip a few seconds into a game
  int tipNext; // the tip TIPS shows next
  int gameSpeed; // GAME SPEED: an index into PD_GAME_SPEEDS (the DS companion's row)
  int uiSize; // INTERFACE SIZE: the game list a step smaller (-1) or larger (1) than the display's own
  bool singleScreen; // SINGLE SCREEN: keep the second display free and show the companion over the game
  bool singlePicked; // the player has set it: else a device's own second screen is used and a desktop's isn't
  bool swapScreens;  // SWAP SCREENS: trade the game and companion / DS touch screens between the two displays
#ifdef PD_SWITCH
  bool switchBoost; // host.ini switch_boost: the processor and memory at their boost speeds while a DS game runs
#endif
} hostSet = {
  .hotkey = {R2, L2, -1, -1},
  .dsHotkey = {R2, L2, -1, -1},
  .modifier = -1, // no modifier: FAST FORWARD is R2 alone (an old SELECT default moves once, host_load)
  .gcAspect = true, // 16:9, the manual's default (a 4:3 picked in host.ini stays)
  .gcScale = 2,
  .volume = 100,
  .resume = true,
  .tips = true,
#ifdef PD_SWITCH
  // devkitPro's SDL maps the Joy-Con by position: SDL's A is the bottom button, which the Switch labels B. Swapped, the
  // button printed A is the game's A (the setting still turns it back).
  .swapAB = true,
  .switchBoost = true,
#endif
};
static char hostIni[PATH_MAX];
static void host_save(void);
static void sound_request(int kind); // the companion's CLICK SOUND / LOW HP BEEP (PD_ENV_PLAY_SOUND)
/* The running game's status-bar facts, from the core's PD_ENV_SET_STATUS_BAR (the host draws its own clock and
 * battery). */
static struct {
  char title[96], place[64];
  int money;
  bool enabled, active;
} gameStatus;
static char statusFallbackTitle[96];
/* A DS game's L2 / R2 are its companion and screen buttons: with no modifier held for them, its FAST FORWARD and REWIND
 * go back to the stick clicks (R3 / L3), and come back to R2 / L2 when a modifier is picked again. */
static void ds_hotkeys_follow_modifier(void) {
  int *ds = hostSet.dsHotkey;
  if (hostSet.modifier < 0 && ds[HK_FF] == R2 && ds[HK_REWIND] == L2) {
    ds[HK_FF] = R3;
    ds[HK_REWIND] = L3;
  } else if (hostSet.modifier >= 0 && ds[HK_FF] == R3 && ds[HK_REWIND] == L3) {
    ds[HK_FF] = R2;
    ds[HK_REWIND] = L2;
  }
}
/* A new modifier can't also be a hotkey's own button (that hotkey would never fire): the hotkey lets it go. */
static void modifier_takes(int k) {
  for (int i = 0; i < HK_ACTIONS; i++) {
    if (hostSet.hotkey[i] == k)
      hostSet.hotkey[i] = -1;
    if (hostSet.dsHotkey[i] == k)
      hostSet.dsHotkey[i] = -1;
  }
}
/* A folder from host.ini or the folder browser: '/' separators, no trailing one (except a drive's root, C:/). */
#if defined(_WIN32) && !defined(PD_UWP)
/* A path saved before 1.7.2 is in the PC's own code page; the files are UTF-8 now (pokedaisy.manifest's activeCodePage). */
static void path_to_utf8(char *p) {
  if (GetACP() != CP_UTF8 || MultiByteToWideChar(CP_UTF8, MB_ERR_INVALID_CHARS, p, -1, NULL, 0) > 0)
    return;
  DWORD cp = 0;
  wchar_t wide[PATH_MAX];
  char out[PATH_MAX];
  if (GetLocaleInfoW(LOCALE_SYSTEM_DEFAULT, LOCALE_IDEFAULTANSICODEPAGE | LOCALE_RETURN_NUMBER, (LPWSTR)&cp, sizeof cp / sizeof(WCHAR)) &&
      MultiByteToWideChar(cp, 0, p, -1, wide, PATH_MAX) > 0 &&
      WideCharToMultiByte(CP_UTF8, 0, wide, -1, out, sizeof out, NULL, NULL) > 0)
    snprintf(p, PATH_MAX, "%s", out);
}
#endif
static void path_normalize(char *p) {
  for (char *c = p; *c; c++)
    if (*c == '\\')
      *c = '/';
  size_t n = strlen(p);
  while (n > 1 && p[n - 1] == '/' && !(n == 3 && p[1] == ':'))
    p[--n] = 0;
  if (n == 2 && p[1] == ':')
    p[n++] = '/', p[n] = 0;
}
// DIR/NAME into OUT; false (OUT cut short) when it doesn't fit.
static bool path_child(char *out, size_t size, const char *dir, const char *name) {
  // Lengths checked by hand, no snprintf: a caller's fixed folder names would be -Wformat-truncation's guesses.
  const size_t n = strlen(dir), m = strlen(name), slash = n && dir[n - 1] == '/' ? 0 : 1;
  if (!size)
    return false;
  if (n + slash + m >= size) {
    out[0] = 0;
    return false;
  }
  memmove(out, dir, n); // (dir may be out itself)
  if (slash)
    out[n] = '/';
  memcpy(out + n + slash, name, m + 1);
  return true;
}
/* A folder beside DIR: the cores put their states at the save folder's parent (pd_libretro's pdStateRoot), so a save
 * folder on another drive keeps its states on that drive too. */
static void path_beside(char *out, size_t size, const char *dir, const char *name) {
  char parent[PATH_MAX] = {0};
  snprintf(parent, sizeof parent, "%s", dir);
  char *slash = strrchr(parent, '/');
  if (slash) {
    if (slash == parent)
      parent[1] = 0;
    else
      *slash = 0;
  }
  if (parent[1] == ':' && !parent[2])
    snprintf(parent + 2, sizeof parent - 2, "/");
  path_child(out, size, parent, name);
}
static void host_load(void) {
  FILE *f = fopen(hostIni, "r");
  char line[PATH_MAX];
  int v;
  bool modifierSaved = false, modifierChosen = false, ctlSaved = false;
  while (f && fgets(line, sizeof line, f)) {
    line[strcspn(line, "\r\n")] = 0;
    if (!strncmp(line, "rom_dir=", 8)) {
      snprintf(hostSet.romDir, sizeof hostSet.romDir, "%s", line + 8);
#if defined(_WIN32) && !defined(PD_UWP)
      path_to_utf8(hostSet.romDir);
#endif
      path_normalize(hostSet.romDir);
      continue;
    }
    if (!strncmp(line, "save_dir=", 9)) {
      snprintf(hostSet.saveDir, sizeof hostSet.saveDir, "%s", line + 9);
#if defined(_WIN32) && !defined(PD_UWP)
      path_to_utf8(hostSet.saveDir);
#endif
      path_normalize(hostSet.saveDir);
      continue;
    }
    if (sscanf(line, "ff_speed=%d", &v) == 1)
      hostSet.ffSpeed = v == 0 || (v >= 2 && v <= 10) ? v : 0;
    if (sscanf(line, "rewind=%d", &v) == 1)
      hostSet.rewind = v != 0;
    if (sscanf(line, "lcd=%d", &v) == 1)
      hostSet.lcd = v != 0;
    if (sscanf(line, "swap_ab=%d", &v) == 1)
      hostSet.swapAB = v != 0;
    if (sscanf(line, "gc_aspect=%d", &v) == 1)
      hostSet.gcAspect = v != 0;
    if (sscanf(line, "gc_scale=%d", &v) == 1 && v >= 1 && v <= 3)
      hostSet.gcScale = v;
    if (sscanf(line, "fullscreen=%d", &v) == 1)
      hostSet.fullscreen = v != 0;
    if (sscanf(line, "fullscreen_picked=%d", &v) == 1)
      hostSet.fullPicked = v != 0;
    if (sscanf(line, "shared_saves=%d", &v) == 1)
      hostSet.sharedSaves = v != 0;
    if (sscanf(line, "panel=%d", &v) == 1 && v >= 0 && v < PD_PANEL_PRESETS)
      hostSet.panel = v;
    int a, b;
    if (sscanf(line, "window=%dx%d", &a, &b) == 2 && a >= 320 && b >= 240 && a <= 16384 && b <= 16384)
      hostSet.winW = a, hostSet.winH = b;
    if (sscanf(line, "window_pos=%d,%d", &a, &b) == 2)
      hostSet.winX = a, hostSet.winY = b, hostSet.winPlaced = true;
    if (sscanf(line, "maximized=%d", &v) == 1)
      hostSet.maximized = v != 0;
    if (sscanf(line, "web=%d", &v) == 1)
      hostSet.web = v != 0;
    if (sscanf(line, "volume=%d", &v) == 1 && v >= 20 && v <= 100)
      hostSet.volume = v;
    if (sscanf(line, "mute=%d", &v) == 1)
      hostSet.muted = v != 0;
    if (sscanf(line, "resume=%d", &v) == 1)
      hostSet.resume = v != 0;
    if (sscanf(line, "discord=%d", &v) == 1)
      hostSet.discord = v != 0;
    if (sscanf(line, "ui_size=%d", &v) == 1)
      hostSet.uiSize = v < 0 ? -1 : v > 0;
    if (sscanf(line, "tips=%d", &v) == 1)
      hostSet.tips = v != 0;
    if (sscanf(line, "tip_next=%d", &v) == 1 && v >= 0)
      hostSet.tipNext = v;
    if (sscanf(line, "game_speed=%d", &v) == 1 && v >= 0 && v < PD_GAME_SPEED_COUNT)
      hostSet.gameSpeed = v;
    if (sscanf(line, "single_screen=%d", &v) == 1)
      hostSet.singleScreen = v != 0, hostSet.singlePicked = true;
    if (sscanf(line, "swap_screens=%d", &v) == 1)
      hostSet.swapScreens = v != 0;
    if (!strcmp(line, "ds_core=melon"))
      hostSet.dsMelon = true;
    else if (!strcmp(line, "ds_core=dsperate"))
      hostSet.dsMelon = false;
    if (sscanf(line, "hk_modifier_set=%d", &v) == 1)
      modifierChosen = v != 0;
#ifdef PD_SWITCH
    if (sscanf(line, "switch_boost=%d", &v) == 1)
      hostSet.switchBoost = v != 0;
#endif
    char modifier[16];
    if (sscanf(line, "hk_modifier=%15s", modifier) == 1) {
      int k = key_named(modifier);
      if (k == SELECT || k == START || hotkey_assignable(k) || !strcmp(modifier, "off")) {
        hostSet.modifier = k;
        modifierSaved = true;
      }
    }
    for (int i = 0; i < HK_ACTIONS; i++) {
      char key[32], name[16];
      snprintf(key, sizeof key, "hk_%s=%%15s", hotkeyIds[i]);
      if (sscanf(line, key, name) == 1)
        hostSet.hotkey[i] = hotkey_assignable(key_named(name)) ? key_named(name) : -1;
      snprintf(key, sizeof key, "ds_hk_%s=%%15s", hotkeyIds[i]);
      if (sscanf(line, key, name) == 1)
        hostSet.dsHotkey[i] = hotkey_assignable(key_named(name)) ? key_named(name) : -1;
    }
    for (int i = 0; i < KB_COUNT; i++) {
      char key[32];
      snprintf(key, sizeof key, "kb_%s=%%d", kbIds[i]);
      if (sscanf(line, key, &v) == 1 && v >= 0)
        kbKeys[i] = v;
    }
    for (int i = 0; i < CTL_COUNT; i++) {
      char key[32], name[24];
      snprintf(key, sizeof key, "ctl_%s=%%23s", ctlIds[i]);
      if (sscanf(line, key, name) == 1) {
        int input = ctl_input_parse(name);
        if (!strcmp(name, "off"))
          ctlButtons[i] = -1;
        else if (input >= 0)
          ctlButtons[i] = input;
        ctlSaved = true;
      }
    }
  }
  if (f)
    fclose(f);
  kb_keep_ab();
  // An older host.ini has A/B BUTTONS but no ctl_* lines: its swap goes into the controller map once. From then on the
  // map is the truth and the page shows what each button does, swaps included. Do it before the hotkey migration below
  // saves, or that save would write the map without the swap and the next run would load it as it is.
  if (!ctlSaved && hostSet.swapAB)
    ctl_swap_faces();
  swapFace = hostSet.swapAB;
  shared_saves_use(hostSet.sharedSaves);
  // Before 1.0.0.7 SELECT was the default MODIFIER, so every hotkey was a chord and R2 on its own did nothing.
  // Move that old default (and only the old default bindings) to no modifier once, so FAST FORWARD is R2 alone.
  const bool oldDefaultHotkeys = hostSet.hotkey[HK_FF] == R2 && hostSet.hotkey[HK_REWIND] == L2 &&
                                 hostSet.hotkey[HK_SAVE] < 0 && hostSet.hotkey[HK_LOAD] < 0 &&
                                 hostSet.dsHotkey[HK_FF] == R2 && hostSet.dsHotkey[HK_REWIND] == L2 &&
                                 hostSet.dsHotkey[HK_SAVE] < 0 && hostSet.dsHotkey[HK_LOAD] < 0;
  if (!modifierChosen && hostSet.modifier == SELECT && oldDefaultHotkeys) {
    hostSet.modifier = -1;
    ds_hotkeys_follow_modifier();
    host_save();
    fprintf(stderr, "Hotkeys: the old SELECT modifier is off; FAST FORWARD is R2 alone\n");
  }
  if (!modifierSaved && hostSet.dsHotkey[HK_FF] == R3 && hostSet.dsHotkey[HK_REWIND] == L3) {
    hostSet.dsHotkey[HK_FF] = R2;
    hostSet.dsHotkey[HK_REWIND] = L2;
  }
  ds_hotkeys_follow_modifier();
}
static void host_save(void) {
  FILE *f = fopen(hostIni, "w");
  if (!f)
    return;
  fprintf(f, "ff_speed=%d\nrewind=%d\nlcd=%d\nswap_ab=%d\ngc_aspect=%d\ngc_scale=%d\n", hostSet.ffSpeed, hostSet.rewind, hostSet.lcd,
          hostSet.swapAB, hostSet.gcAspect ? 1 : 0, hostSet.gcScale);
  fprintf(f, "fullscreen=%d\npanel=%d\nshared_saves=%d\nweb=%d\nvolume=%d\nmute=%d\n", hostSet.fullscreen, hostSet.panel,
          hostSet.sharedSaves, hostSet.web ? 1 : 0, hostSet.volume, hostSet.muted ? 1 : 0);
  if (hostSet.winW > 0)
    fprintf(f, "window=%dx%d\n", hostSet.winW, hostSet.winH);
  if (hostSet.winPlaced)
    fprintf(f, "window_pos=%d,%d\n", hostSet.winX, hostSet.winY);
  fprintf(f, "maximized=%d\n", hostSet.maximized);
  fprintf(f, "ds_core=%s\n", hostSet.dsMelon ? "melon" : "dsperate");
  fprintf(f, "discord=%d\n", hostSet.discord ? 1 : 0);
  fprintf(f, "ui_size=%d\n", hostSet.uiSize);
  fprintf(f, "resume=%d\ntips=%d\ntip_next=%d\ngame_speed=%d\n", hostSet.resume ? 1 : 0, hostSet.tips ? 1 : 0, hostSet.tipNext, hostSet.gameSpeed);
  if (hostSet.fullPicked)
    fprintf(f, "fullscreen_picked=1\n");
  if (hostSet.singlePicked)
    fprintf(f, "single_screen=%d\n", hostSet.singleScreen ? 1 : 0);
  fprintf(f, "swap_screens=%d\n", hostSet.swapScreens ? 1 : 0);
#ifdef PD_SWITCH
  fprintf(f, "switch_boost=%d\n", hostSet.switchBoost);
#endif
  fprintf(f, "rom_dir=%s\nsave_dir=%s\n", hostSet.romDir, hostSet.saveDir);
  fprintf(f, "hk_modifier=%s\nhk_modifier_set=1\n", key_name(hostSet.modifier));
  for (int i = 0; i < HK_ACTIONS; i++) {
    fprintf(f, "hk_%s=%s\n", hotkeyIds[i], key_name(hostSet.hotkey[i]));
    fprintf(f, "ds_hk_%s=%s\n", hotkeyIds[i], key_name(hostSet.dsHotkey[i]));
  }
  for (int i = 0; i < KB_COUNT; i++)
    fprintf(f, "kb_%s=%d\n", kbIds[i], kbKeys[i]);
  for (int i = 0; i < CTL_COUNT; i++)
    fprintf(f, "ctl_%s=%s\n", ctlIds[i], ctl_input_id_name(ctlButtons[i]));
  fclose(f);
}
/* The companion window's X (the app's: beside its top right corner): a key in the look's button colours, at the window's
 * scale, where the window leaves room for it on the right. A click on it lands outside the window, which closes it (the
 * core's rule), so it needs no handling of its own. A square handheld's screen has no room: none there. */
#define CLOSE_KEY 16
static SDL_Texture *closeTex;
static uint32_t closeTexKey;
static void companion_close_key(int ow, SDL_Rect win, int k) {
  const int x = win.x + win.w + 3 * k, size = CLOSE_KEY * k;
  if (x + size > ow - 2 * k)
    return;
  const struct pd_key plain = {pd_cur->title[0].color, pd_cur->titleFill, pd_two_tone_low(pd_cur->titleFill),
                               pd_cur->title[0].color, pd_cur->titleText, PD_NO_SHADOW, PD_NO_SHADOW, false};
  const struct pd_key *key = pd_style ? &pd_style->button : &plain;
  const uint32_t want = key->face ^ (key->outline << 1) ^ (key->text << 2) ^ key->depth;
  if (!closeTex || closeTexKey != want) {
    static uint32_t px[CLOSE_KEY * CLOSE_KEY];
    const uint32_t clear = 0x00FF00FF;
    for (int i = 0; i < CLOSE_KEY * CLOSE_KEY; i++)
      px[i] = clear;
    struct pd_canvas c;
    pd_canvas_init(&c, CLOSE_KEY, CLOSE_KEY, px);
    pd_key(&c, 0, 0, CLOSE_KEY, CLOSE_KEY, key);
    // The X: two 2-pixel diagonals, 8 wide, in the face's middle (over the depth edge).
    for (int i = 0; i < 7; i++) {
      pd_fill(&c, 4 + i, 3 + i, 2, 1, key->text);
      pd_fill(&c, 10 - i, 3 + i, 2, 1, key->text);
    }
    for (int i = 0; i < CLOSE_KEY * CLOSE_KEY; i++)
      px[i] = px[i] == clear ? 0 : (px[i] | 0xFF000000u);
    if (closeTex)
      SDL_DestroyTexture(closeTex);
    closeTex = SDL_CreateTexture(renderer, SDL_PIXELFORMAT_ARGB8888, SDL_TEXTUREACCESS_STATIC, CLOSE_KEY, CLOSE_KEY);
    if (!closeTex)
      return;
    SDL_SetTextureBlendMode(closeTex, SDL_BLENDMODE_BLEND);
    texture_nearest(closeTex);
    SDL_UpdateTexture(closeTex, NULL, px, CLOSE_KEY * 4);
    closeTexKey = want;
  }
  SDL_Rect dst = {x, win.y, size, size};
  SDL_RenderCopy(renderer, closeTex, NULL, &dst);
}

/* ---- the desktop window (Windows, a Linux desktop, the Steam Deck's Desktop Mode) ----
 * windowedHost: the video driver has a window manager (not KMSDRM / a handheld's framebuffer, not gamescope, which
 * fills the screen itself, not the tests' dummy / offscreen drivers) - only there does FULLSCREEN mean anything, and
 * only there is the window's size and place kept. */
static bool windowedHost;
static bool dual_active(void) {
  return hasDualScreen && !hostSet.singleScreen && (splitMode || physRen[1]);
}
static bool screens_swapped(void) { return dual_active() && hostSet.swapScreens; }
static bool window_is_fullscreen(void) {
  SDL_Window *w = physWin[0] ? physWin[0] : window;
  return w && (SDL_GetWindowFlags(w) & SDL_WINDOW_FULLSCREEN) != 0;
}
static void dual_reopen_second(void);
static void window_set_fullscreen(bool on) {
  if (!windowedHost || !physWin[0] || on == window_is_fullscreen())
    return;
  // The desktop's own mode: no mode switch, Alt+Tab stays quick, the picture is laid out again for the new size.
  SDL_SetWindowFullscreen(physWin[0], on ? SDL_WINDOW_FULLSCREEN_DESKTOP : 0);
  hostSet.fullscreen = on;
  hostSet.fullPicked = true;
  dualStartFull = on;
  if (physWin[1] && on)
    dual_reopen_second(); // made again on its own screen: where it was, it would fill the game's if the desktop put both there
  else if (physWin[1])
    SDL_SetWindowFullscreen(physWin[1], 0);
  outputChanged = true;
  host_save();
}
/* F11, or Alt+Enter: fullscreen on / off. True when the key was this (its release too, so the game never sees half of
 * it: Enter is START). */
static bool window_hotkey(const SDL_KeyboardEvent *k) {
  // The KEYBOARD page's FULLSCREEN row picks the key (F11 to start with; OFF leaves Alt+Enter).
  const bool f11 = kbKeys[KB_FULLSCREEN] && (int)k->keysym.sym == kbKeys[KB_FULLSCREEN];
  const bool altEnter = (k->keysym.sym == SDLK_RETURN || k->keysym.sym == SDLK_KP_ENTER) && (k->keysym.mod & KMOD_ALT);
  if (!windowedHost || !(f11 || altEnter))
    return false;
  if (k->type == SDL_KEYDOWN && !k->repeat)
    window_set_fullscreen(!window_is_fullscreen());
  return true;
}
/* The menus' FULLSCREEN rows: the same switch, said on screen. */
static void fullscreen_toggle(void) {
  if (!windowedHost || !window)
    return;
  window_set_fullscreen(!window_is_fullscreen());
  notice(window_is_fullscreen() ? "Fullscreen on" : "Windowed");
}
/* The window as the player leaves it: its size and place while it's a normal window, and whether it's maximized
 * (written to host.ini on quit, host_save). */
static void window_follow(const SDL_WindowEvent *w) {
  if (!windowedHost || !physWin[0] || window_is_fullscreen())
    return;
  if (w->windowID != SDL_GetWindowID(physWin[0]))
    return;
  const Uint32 flags = SDL_GetWindowFlags(physWin[0]);
  if (w->event == SDL_WINDOWEVENT_MAXIMIZED)
    hostSet.maximized = true;
  else if (w->event == SDL_WINDOWEVENT_RESTORED)
    hostSet.maximized = (flags & SDL_WINDOW_MAXIMIZED) != 0;
  if (flags & (SDL_WINDOW_MAXIMIZED | SDL_WINDOW_MINIMIZED))
    return;
  if (w->event == SDL_WINDOWEVENT_SIZE_CHANGED || w->event == SDL_WINDOWEVENT_RESIZED)
    SDL_GetWindowSize(physWin[0], &hostSet.winW, &hostSet.winH);
  if (w->event == SDL_WINDOWEVENT_MOVED) {
    SDL_GetWindowPosition(physWin[0], &hostSet.winX, &hostSet.winY);
    hostSet.winPlaced = true;
  }
}
/* The window's first size: the one it was left at, else the largest whole multiple of the GBA's 240x160 that fits 85%
 * of the desktop's usable area (1200x800 on a 1080p monitor, 960x640 on a Deck's Desktop Mode), never the old fixed
 * 512x384, which opened tiny on every monitor. */
static void window_first_size(int *w, int *h) {
  SDL_Rect usable;
  if (hostSet.winW > 0 && !SDL_GetDisplayUsableBounds(0, &usable) && hostSet.winW <= usable.w &&
      hostSet.winH <= usable.h) {
    *w = hostSet.winW;
    *h = hostSet.winH;
    return;
  }
  if (SDL_GetDisplayUsableBounds(0, &usable))
    return;
  int k = usable.w * 85 / 100 / 240, kh = usable.h * 85 / 100 / 160;
  if (kh < k)
    k = kh;
  if (k >= 2) {
    *w = 240 * k;
    *h = 160 * k;
  }
}
/* Where it opens: where it was left, when that place is still on one of the screens (a monitor unplugged since puts
 * it back in the middle). */
static bool window_first_place(int w, int h, int *x, int *y) {
  if (!hostSet.winPlaced)
    return false;
  for (int i = 0; i < SDL_GetNumVideoDisplays(); i++) {
    SDL_Rect b;
    if (SDL_GetDisplayUsableBounds(i, &b))
      continue;
    // Its title bar's middle has to be on that screen.
    const int cx = hostSet.winX + w / 2, cy = hostSet.winY + 8;
    if (cx >= b.x && cx < b.x + b.w && cy >= b.y && cy < b.y + b.h - 32) {
      *x = hostSet.winX;
      *y = hostSet.winY;
      (void)h;
      return true;
    }
  }
  return false;
}
/* The folders this run uses: LocalState's roms / saves / states unless host.ini picked others. A save folder on a drive
 * keeps its states in a states folder beside it, where the cores look for them. */
static void set_paths(void) {
  if (hostSet.romDir[0])
    snprintf(romsDir, sizeof romsDir, "%s", hostSet.romDir);
  else
    path_child(romsDir, sizeof romsDir, root, "roms");
  if (hostSet.saveDir[0]) {
    snprintf(savesDir, sizeof savesDir, "%s", hostSet.saveDir);
    path_beside(statesDir, sizeof statesDir, savesDir, "states");
  } else {
    path_child(savesDir, sizeof savesDir, root, "saves");
    path_child(statesDir, sizeof statesDir, root, "states");
  }
  path_normalize(romsDir);
  path_normalize(savesDir);
  path_normalize(statesDir);
}
// A hotkey's button as the HOTKEYS page shows it.
static const char *hotkey_label(int k) {
  static const char *const labels[] = {[START] = "START", [SELECT] = "SELECT", [L] = "L1", [R] = "R1",  [X] = "X",         [Y] = "Y",         [L2] = "L2",
                                       [R2] = "R2", [L3] = "L3", [R3] = "R3",       [P1] = "PADDLE 1", [P2] = "PADDLE 2",
                                       [P3] = "PADDLE 3", [P4] = "PADDLE 4"};
  return k >= 0 && k < (int)(sizeof labels / sizeof labels[0]) && labels[k] ? labels[k] : "OFF";
}
/* The actions held this frame; *fired: those whose button went down now. The keyboard's own keys count too. */
static unsigned hotkeys_held(const int *hotkeys, unsigned modifier, unsigned *latched, unsigned *fired) {
  unsigned on = 0;
  *fired = 0;
  hotkeyMask = 0;
  for (int i = 0; i < HK_ACTIONS; i++) {
    int k = hotkeys[i];
    // REWIND's button is the game's while REWIND is off (L2 to start with: the core's own buttons may be on it).
    if (k < 0 || (i == HK_REWIND && !hostSet.rewind))
      continue;
    unsigned bit = 1u << k;
    if (bit == modifier)
      continue;
    if (modifier) {
      if ((held & modifier) && (pressed & bit))
        *latched |= bit;
      if (!(*latched & bit) || !(held & modifier))
        continue;
    }
    hotkeyMask |= bit;
    // pressed too: a tap shorter than a frame is let go before this sees it.
    if (!((held | pressed) & bit))
      continue;
    on |= 1u << i;
    if (pressed & bit)
      *fired |= 1u << i;
  }
  if (held & (1u << FFKEY))
    on |= 1u << HK_FF;
  if (held & (1u << RWKEY))
    on |= 1u << HK_REWIND;
  if (down(SAVEKEY))
    *fired |= 1u << HK_SAVE;
  if (down(LOADKEY))
    *fired |= 1u << HK_LOAD;
  return on;
}

/* ---- files ---- */
static bool exists(const char *p) { return access(p, F_OK) == 0; }
static unsigned char *read_file(const char *path, size_t *size, size_t max) {
  FILE *f = fopen(path, "rb");
  if (!f)
    return NULL;
  fseek(f, 0, SEEK_END);
  long len = ftell(f);
  rewind(f);
  unsigned char *d = len > 0 && (size_t)len <= max ? malloc((size_t)len) : NULL;
  if (d && fread(d, 1, (size_t)len, f) != (size_t)len) {
    free(d);
    d = NULL;
  }
  fclose(f);
  *size = d ? (size_t)len : 0;
  return d;
}
// Written beside, then renamed over: a crash leaves the old file or the new one, never half of one.
static bool write_file(const char *path, const void *d, size_t n, bool sync) {
  char tmp[PATH_MAX + 8];
  snprintf(tmp, sizeof tmp, "%s.tmp", path);
  FILE *f = fopen(tmp, "wb");
  if (!f)
    return false;
  bool ok = fwrite(d, 1, n, f) == n && fflush(f) == 0 && (!sync || fsync(fileno(f)) == 0);
  ok = fclose(f) == 0 && ok;
  if (ok && pd_rename(tmp, path) == 0)
    return true;
  unlink(tmp);
  return false;
}
/* A copy of the battery save before the game opens, like Android's and as host_io.c's pocket_save_backup names them (the
 * DS path's, and the hosts' before this one): DIR/STEM.backup-YYYYmmdd-HHMMSS.EXT, a new one only when the save data
 * differs from the newest backup's, the newest 10 kept. Every save chip is a multiple of 512 bytes, so what is past the
 * last whole 512 is mGBA's clock footer, which moves every session: a save where only the clock moved is the same save.
 * A save that can't be backed up keeps the game closed. [name]: STEM, when it isn't the save's. */
static bool same_save(const unsigned char *a, size_t an, const unsigned char *b, size_t bn) {
  size_t n = an - an % 512;
  if (!n || n != bn - bn % 512)
    return an == bn && !memcmp(a, b, an);
  return !memcmp(a, b, n);
}
static int newest_first(const void *a, const void *b) { return -strcmp(*(char *const *)a, *(char *const *)b); }
static bool save_backup_as(const char *sav, const char *name, const char *dir, bool exact) {
  size_t n;
  unsigned char *d = read_file(sav, &n, 64u << 20);
  if (!d)
    return !exists(sav); // nothing to keep yet
  if (!n) {
    free(d);
    return true;
  }
  pd_mkdir(dir);
  const char *file = strrchr(sav, '/');
  file = file ? file + 1 : sav;
  const char *dot = strrchr(file, '.');
  char stem[512], ext[32] = "sav";
  snprintf(stem, sizeof stem, "%.*s.backup-", dot && dot != file ? (int)(dot - file) : (int)strlen(file), file);
  if (name)
    snprintf(stem, sizeof stem, "%.255s.backup-", name);
  if (dot && dot != file)
    snprintf(ext, sizeof ext, "%s", dot + 1);
  char *list[256];
  int count = 0;
  DIR *dd = opendir(dir);
  for (struct dirent *e; dd && (e = readdir(dd)) && count < 256;)
    if (!strncmp(e->d_name, stem, strlen(stem)) && !strstr(e->d_name, ".tmp"))
      list[count++] = strdup(e->d_name);
  if (dd)
    closedir(dd);
  qsort(list, count, sizeof *list, newest_first);
  bool write = true, ok = true;
  char path[PATH_MAX * 4 + 64];
  if (count) {
    size_t m;
    snprintf(path, sizeof path, "%s/%s", dir, list[0]);
    unsigned char *last = read_file(path, &m, 64u << 20);
    write = !last || (exact ? m != n || memcmp(last, d, n) : !same_save(last, m, d, n));
    free(last);
  }
  if (write) {
    char stamp[32];
    time_t now = time(NULL);
    strftime(stamp, sizeof stamp, "%Y%m%d-%H%M%S", localtime(&now));
    snprintf(path, sizeof path, "%s/%s%s.%s", dir, stem, stamp, ext);
    ok = write_file(path, d, n, true);
  }
  // The newest 10 stay (a new one counts as the newest).
  for (int i = ok && write ? 9 : 10; ok && i < count; i++) {
    snprintf(path, sizeof path, "%s/%s", dir, list[i]);
    unlink(path);
  }
  for (int i = 0; i < count; i++)
    free(list[i]);
  free(d);
  return ok;
}
static bool save_backup(const char *sav, const char *name, const char *dir) { return save_backup_as(sav, name, dir, false); }
/* LINK PLAY's saves. A pair file (.gba2) isn't a battery save: armGBA keeps each linked console's own, and finds them
 * the way third_party/armgba/libretro does (games.c pairFileGames / pairFileSaveDirectory, savefiles.c saveFolders /
 * playerSaveFilePath, saves.c readSave / readPlayerSave). link_save_files lists the ones that exist now: each game's
 * <name>.srm in the first of the five folders RetroArch may keep it in, and player 1's game's armGBA/Player N save
 * (or its older "<name> (Player N).srm"), each with the name its backups go under. */
#define LINK_SAVES_MAX 12
struct link_save {
  char path[PATH_MAX * 2];
  char label[300];
};
static void link_strip(const char *path, char *out, size_t size) { // armGBA's filePart: a '#' ends the path
  snprintf(out, size, "%s", path);
  char *hash = strchr(out, '#');
  if (hash)
    *hash = 0;
}
static void link_folder(const char *path, char *out, size_t size) {
  link_strip(path, out, size);
  char *slash = strrchr(out, '/');
  if (slash)
    *slash = 0;
  else
    snprintf(out, size, ".");
}
static void link_name(const char *path, char *out, size_t size) {
  char file[PATH_MAX * 2];
  link_strip(path, file, sizeof file);
  const char *slash = strrchr(file, '/');
  snprintf(out, size, "%s", slash ? slash + 1 : file);
  char *dot = strrchr(out, '.');
  if (dot && dot != out)
    *dot = 0;
}
/* The first of a game's save folders holding <name><suffix>.srm, into out; false when none does. */
static bool link_find(const char *game, const char *name, const char *suffix, const char *dir, char *out, size_t size) {
  char folder[PATH_MAX * 2], folders[5][PATH_MAX * 2];
  link_folder(game, folder, sizeof folder);
  const char *last = strrchr(folder, '/');
  const char *folderName = last ? last + 1 : folder;
  int count = 0;
  snprintf(folders[count++], sizeof folders[0], "%s", folder);
  if (*dir) {
    snprintf(folders[count++], sizeof folders[0], "%s/armGBA", dir);
    snprintf(folders[count++], sizeof folders[0], "%s/%s/armGBA", dir, folderName);
    snprintf(folders[count++], sizeof folders[0], "%s/%s", dir, folderName);
    snprintf(folders[count++], sizeof folders[0], "%s", dir);
  }
  for (int i = 0; i < count; i++)
    if (snprintf(out, size, "%s/%s%s.srm", folders[i], name, suffix) < (int)size && exists(out))
      return true;
  return false;
}
static int link_save_files(const char *pair, struct link_save *out, int max) {
  size_t n;
  char *text = (char *)read_file(pair, &n, 64u << 10);
  if (!text)
    return 0;
  char folder[PATH_MAX * 2], roms[PATH_MAX * 2], games[4][PATH_MAX * 2];
  link_folder(pair, folder, sizeof folder);
  link_folder(folder, roms, sizeof roms);
  int count = 0;
  for (char *line = text, *end = text + n; line < end && count < 4;) {
    char *next = memchr(line, '\n', (size_t)(end - line));
    char one[PATH_MAX];
    snprintf(one, sizeof one, "%.*s", (int)((next ? next : end) - line), line);
    line = next ? next + 1 : end;
    one[strcspn(one, "\r")] = 0;
    char *start = one + strspn(one, " \t");
    if (!*start || *start == '#')
      continue;
    const char *colon = strchr(start, ':'), *slash = strchr(start, '/');
    if (*start == '/')
      snprintf(games[count++], sizeof games[0], "%s", start);
    else if (colon && colon > start && (!slash || slash > colon))
      snprintf(games[count++], sizeof games[0], "%s/%.*s/%s", roms, (int)(colon - start), start, colon + 1);
    else
      snprintf(games[count++], sizeof games[0], "%s/%s", folder, start);
  }
  free(text);
  // The save directory armGBA is given with a pair file: the saves folder's parent when it is named for the pair
  // file's folder (RetroArch's saves sorted by content folder).
  char dir[PATH_MAX * 2];
  const char *folderName = strrchr(folder, '/');
  folderName = folderName ? folderName + 1 : folder;
  const char *last = strrchr(savesDir, '/');
  if (last && *folderName && !strcmp(last + 1, folderName))
    snprintf(dir, sizeof dir, "%.*s", (int)(last - savesDir), savesDir);
  else
    snprintf(dir, sizeof dir, "%s", savesDir);
  int found = 0;
  char name[256];
  for (int g = 0; g < count && found < max; g++) {
    link_name(games[g], name, sizeof name);
    if (link_find(games[g], name, "", dir, out[found].path, sizeof out[found].path))
      snprintf(out[found++].label, sizeof out[0].label, "%s", name);
  }
  if (count) {
    link_name(games[0], name, sizeof name);
    for (int p = 1; p <= 4 && found < max; p++) {
      char suffix[24];
      snprintf(suffix, sizeof suffix, " (Player %d)", p);
      if ((snprintf(out[found].path, sizeof out[found].path, "%s/armGBA/Player %d/%s.srm", dir, p, name) <
               (int)sizeof out[found].path &&
           exists(out[found].path)) ||
          link_find(games[0], name, suffix, dir, out[found].path, sizeof out[found].path))
        snprintf(out[found++].label, sizeof out[0].label, "%s%s", name, suffix);
    }
  }
  return found;
}
/* Every linked console's save before the pair file opens, as a battery save is: a backup that fails keeps the game
 * closed. */
static bool link_saves_backup(const char *pair, const char *backups) {
  struct link_save *saves = calloc(LINK_SAVES_MAX, sizeof *saves);
  if (!saves)
    return false;
  const int n = link_save_files(pair, saves, LINK_SAVES_MAX);
  bool ok = true;
  for (int i = 0; i < n && ok; i++) {
    ok = save_backup(saves[i].path, saves[i].label, backups);
    if (!ok)
      fprintf(stderr, "LINK PLAY: could not back up %s\n", saves[i].path);
  }
  free(saves);
  return ok;
}

/* RESUME GAMES never loads over newer progress: a state carries the save as it was, and the save memory it brings
 * back is written to the save file a moment later. So beside the resume state goes a stamp of the save file(s) as the
 * game left them (<state>.save: their sizes and a hash of their bytes), and a state whose stamp no longer matches (the
 * save was played elsewhere, imported, synced, or the stamp is missing) is set aside as <ss>.resume.replaced and the
 * game boots from its save, as the app does (pkStateMatchesSave). */
static unsigned long long save_stamp_hash(const char *sav, const char *pair, int *files) {
  unsigned long long h = 1469598103934665603ULL; // FNV-1a over each file's name, size and bytes
  struct link_save *list = calloc(LINK_SAVES_MAX, sizeof *list);
  int n = 0;
  if (list && pair)
    n = link_save_files(pair, list, LINK_SAVES_MAX);
  else if (list)
    snprintf(list[n++].path, sizeof list[0].path, "%s", sav);
  *files = 0;
  for (int i = 0; i < n; i++) {
    size_t size = 0;
    unsigned char *d = read_file(list[i].path, &size, 512u << 20);
    if (!d)
      continue; // no save yet: the stamp says so by leaving it out
    (*files)++;
    for (const char *c = list[i].path; *c; c++)
      h = (h ^ (unsigned char)*c) * 1099511628211ULL;
    for (int b = 0; b < 8; b++)
      h = (h ^ (unsigned char)(size >> (8 * b))) * 1099511628211ULL;
    for (size_t j = 0; j < size; j++)
      h = (h ^ d[j]) * 1099511628211ULL;
    free(d);
  }
  free(list);
  return h;
}
static void resume_stamp_path(const char *resume, char *out, size_t size) {
  if (snprintf(out, size, "%s.save", resume) >= (int)size)
    out[0] = 0;
}
static void resume_stamp_write(const char *resume, const char *sav, const char *pair) {
  char stamp[PATH_MAX * 2 + 16], line[64];
  resume_stamp_path(resume, stamp, sizeof stamp);
  if (!stamp[0])
    return;
  int files;
  const unsigned long long h = save_stamp_hash(sav, pair, &files);
  const int len = snprintf(line, sizeof line, "%d %016llx\n", files, h);
  if (!write_file(stamp, line, (size_t)len, true))
    unlink(stamp); // no stamp: the state is set aside next time rather than trusted
}
static bool resume_matches_save(const char *resume, const char *sav, const char *pair) {
  char stamp[PATH_MAX * 2 + 16], want[64];
  resume_stamp_path(resume, stamp, sizeof stamp);
  size_t n;
  char *had = stamp[0] ? (char *)read_file(stamp, &n, 256) : NULL;
  if (!had)
    return false;
  int files;
  const unsigned long long h = save_stamp_hash(sav, pair, &files);
  snprintf(want, sizeof want, "%d %016llx\n", files, h);
  const bool same = n == strlen(want) && !memcmp(had, want, n);
  free(had);
  return same;
}
static void resume_set_aside(const char *resume) {
  char aside[PATH_MAX * 2 + 24], stamp[PATH_MAX * 2 + 16];
  if (snprintf(aside, sizeof aside, "%s.replaced", resume) < (int)sizeof aside) {
    unlink(aside); // rename doesn't replace a file on Windows
    if (rename(resume, aside))
      unlink(resume);
  } else {
    unlink(resume);
  }
  resume_stamp_path(resume, stamp, sizeof stamp);
  if (stamp[0])
    unlink(stamp);
  fprintf(stderr, "RESUME: the save changed since the resume state was made: set aside, booting from the save\n");
}
#ifdef POCKET_CLOUD
/* CLOUD SYNC writes a save only after this copy of it (no backup, no write): beside the others, in the saves folder's
 * pokedaisy-backups. */
static bool cloud_backup(const char *save) {
  char dir[PATH_MAX + 32];
  snprintf(dir, sizeof dir, "%s/pokedaisy-backups", savesDir);
  return save_backup(save, NULL, dir);
}
#ifdef PD_RETROACHIEVEMENTS
/* The closing game's RetroAchievements for CLOUD SYNC (cloud_host_achievements): rcheevos' list, copied while its set
 * is still loaded. */
static void cloud_ach_add(void *ctx, uint32_t id, const char *title, const char *description, uint32_t points,
                          int unlocked, long long at, const char *badge) {
  struct cloud_ach_set *s = ctx;
  if (s->count >= CLOUD_ACH_MAX)
    return;
  struct cloud_ach *a = &s->items[s->count++];
  memset(a, 0, sizeof *a);
  a->id = id;
  a->points = points;
  a->unlocked = unlocked;
  a->at = at;
  snprintf(a->title, sizeof a->title, "%s", title);
  snprintf(a->desc, sizeof a->desc, "%s", description);
  // a name only (the web builds the URL on RetroAchievements' own host): letters, digits, '_'
  size_t n = 0;
  for (const char *c = badge ? badge : ""; *c && n < sizeof a->badge - 1; c++)
    if ((*c >= '0' && *c <= '9') || (*c >= 'a' && *c <= 'z') || (*c >= 'A' && *c <= 'Z') || *c == '_')
      a->badge[n++] = *c;
}
static struct cloud_ach_set *cloud_ach_now(void) {
  struct cloud_ach_set *s = calloc(1, sizeof *s);
  if (!s || !(s->items = calloc(CLOUD_ACH_MAX, sizeof *s->items)) ||
      !pd_ra_game_set(&s->gameId, s->title, sizeof s->title, s->user, sizeof s->user, cloud_ach_add, s) || !s->count) {
    if (s)
      free(s->items);
    free(s);
    return NULL;
  }
  return s;
}
#endif
#endif
/* The GameCube memory cards before a disc opens, as the battery saves are: Dolphin keeps them under the saves folder's
 * User/GC (a card file, or a folder of .gci saves per card), and each file there gets save_backup's copy into the same
 * place under DIR/GC, the newest 10 distinct, compared byte for byte (a card has no clock footer). A card that can't be
 * backed up keeps the game closed, as a battery save does. */
static bool gc_cards_backup_in(const char *from, const char *into, int depth) {
  DIR *d = opendir(from);
  if (!d)
    return true; // no cards yet
  bool ok = true;
  for (struct dirent *e; ok && (e = readdir(d));) {
    if (e->d_name[0] == '.')
      continue;
    char src[PATH_MAX * 2], dest[PATH_MAX * 2];
    if (snprintf(src, sizeof src, "%s/%s", from, e->d_name) >= (int)sizeof src ||
        snprintf(dest, sizeof dest, "%s/%s", into, e->d_name) >= (int)sizeof dest) {
      ok = false;
      break;
    }
    DIR *sub = opendir(src);
    if (sub) { // a region's folder, or a card's folder of .gci saves
      closedir(sub);
      ok = depth < 3 && (exists(dest) || pd_mkdir(dest) == 0) ? gc_cards_backup_in(src, dest, depth + 1) : depth >= 3;
    } else {
      ok = save_backup_as(src, NULL, into, true);
    }
  }
  closedir(d);
  return ok;
}
static bool gc_cards_backup(const char *saves, const char *backups) {
  char gc[PATH_MAX * 2], into[PATH_MAX * 2];
  if (snprintf(gc, sizeof gc, "%s/User/GC", saves) >= (int)sizeof gc ||
      snprintf(into, sizeof into, "%s/GC", backups) >= (int)sizeof into)
    return false;
  DIR *d = opendir(gc);
  if (!d)
    return true;
  closedir(d);
  if (!exists(backups) && pd_mkdir(backups) != 0)
    return false;
  if (!exists(into) && pd_mkdir(into) != 0)
    return false;
  return gc_cards_backup_in(gc, into, 0);
}

/* A 3DS game's saves (Azahar's core keeps them under the saves folder's Azahar/sdmc, the console's SD card): each
 * title's data folder and the extra data, into DIR/3DS the same way (the newest 10 distinct a file). The installed
 * updates and DLC beside them (a title's content folder) aren't saves and stay out. A save that can't be backed up
 * keeps the game closed, as a battery save does. */
static bool n3ds_saves_backup_in(const char *from, const char *into, int depth) {
  DIR *d = opendir(from);
  if (!d)
    return true;
  bool ok = true;
  for (struct dirent *e; ok && (e = readdir(d));) {
    if (e->d_name[0] == '.' || !strcmp(e->d_name, "content"))
      continue;
    char src[PATH_MAX * 2], dest[PATH_MAX * 2];
    if (snprintf(src, sizeof src, "%s/%s", from, e->d_name) >= (int)sizeof src ||
        snprintf(dest, sizeof dest, "%s/%s", into, e->d_name) >= (int)sizeof dest) {
      ok = false;
      break;
    }
    DIR *sub = opendir(src);
    if (sub) {
      closedir(sub);
      ok = depth < 10 && (exists(dest) || pd_mkdir(dest) == 0) ? n3ds_saves_backup_in(src, dest, depth + 1) : depth >= 10;
    } else {
      ok = save_backup_as(src, NULL, into, true);
    }
  }
  closedir(d);
  return ok;
}
static bool n3ds_saves_backup(const char *saves, const char *backups) {
  char sd[PATH_MAX * 2], into[PATH_MAX * 2];
  if (snprintf(sd, sizeof sd, "%s/Azahar/sdmc/Nintendo 3DS", saves) >= (int)sizeof sd ||
      snprintf(into, sizeof into, "%s/3DS", backups) >= (int)sizeof into)
    return false;
  DIR *d = opendir(sd);
  if (!d)
    return true; // no 3DS game has saved yet
  closedir(d);
  if (!exists(backups) && pd_mkdir(backups) != 0)
    return false;
  if (!exists(into) && pd_mkdir(into) != 0)
    return false;
  return n3ds_saves_backup_in(sd, into, 0);
}
/* A save put in by hand needs its format file beside its folder (data/00000001.metadata): without one the game is told
 * its save isn't formatted and formats it again at boot, deleting it (docs/3DS_GAMES_PLAN.md; the app's N3dsSaves).
 * The Pokemon games' own format (each one's new save, headless) is written for them; any other game with a save and no
 * format file isn't started. Azahar keeps a cart's save under sdmc/Nintendo 3DS/<id0>/<id1>/title/<high>/<low>/data. */
static bool n3ds_save_format(const char *saves, uint64_t title) {
  static const uint32_t KNOWN[] = {0x00055D00, 0x00055E00, 0x0011C400, 0x0011C500, 0x00164800,
                                   0x00175E00, 0x001B5000, 0x001B5100, 0x0E4C3100, 0x0E4C3200};
  char sd[PATH_MAX * 2];
  if (!title || snprintf(sd, sizeof sd, "%s/Azahar/sdmc/Nintendo 3DS", saves) >= (int)sizeof sd)
    return true;
  bool ok = true;
  DIR *d0 = opendir(sd);
  for (struct dirent *a; ok && d0 && (a = readdir(d0));) {
    if (a->d_name[0] == '.')
      continue;
    char p1[PATH_MAX * 2];
    snprintf(p1, sizeof p1, "%s/%s", sd, a->d_name);
    DIR *d1 = opendir(p1);
    for (struct dirent *b; ok && d1 && (b = readdir(d1));) {
      if (b->d_name[0] == '.')
        continue;
      char data[PATH_MAX * 3], save[PATH_MAX * 3 + 16], meta[PATH_MAX * 3 + 24];
      snprintf(data, sizeof data, "%s/%s/title/%08x/%08x/data", p1, b->d_name, (unsigned)(title >> 32), (unsigned)title);
      snprintf(save, sizeof save, "%s/00000001", data);
      snprintf(meta, sizeof meta, "%s/00000001.metadata", data);
      if (exists(meta))
        continue;
      DIR *sv = opendir(save);
      bool files = false;
      for (struct dirent *e; sv && !files && (e = readdir(sv));)
        files = e->d_name[0] != '.';
      if (sv)
        closedir(sv);
      if (!files)
        continue; // a new game: it formats its own save
      bool known = false;
      for (size_t i = 0; i < sizeof KNOWN / sizeof *KNOWN; i++)
        known = known || (uint32_t)title == KNOWN[i];
      if (!known) {
        fprintf(stderr, "3DS: %s has no format file and this game's isn't known: not started\n", save);
        ok = false;
        break;
      }
      // ArchiveFormatInfo: total size, directories, files (u32 each), duplicate data (u8), padded to 16 bytes.
      const unsigned char format[16] = {0x00, 0x00, 0x04, 0x00, 1, 0, 0, 0, 1, 0, 0, 0, 1, 0, 0, 0};
      FILE *f = fopen(meta, "wb");
      ok = f && fwrite(format, 1, sizeof format, f) == sizeof format;
      if (f)
        ok = fclose(f) == 0 && ok;
      fprintf(stderr, "3DS: wrote the save's format file (%s)\n", ok ? "done" : "failed");
    }
    if (d1)
      closedir(d1);
  }
  if (d0)
    closedir(d0);
  return ok;
}

/* ---- the core ---- */
static struct {
  void *dl;
  void (*init)(void);
  void (*deinit)(void);
  void (*set_environment)(retro_environment_t);
  void (*set_video_refresh)(retro_video_refresh_t);
  void (*set_audio_sample)(retro_audio_sample_t);
  void (*set_audio_sample_batch)(retro_audio_sample_batch_t);
  void (*set_input_poll)(retro_input_poll_t);
  void (*set_input_state)(retro_input_state_t);
  void (*set_controller_port_device)(unsigned, unsigned);
  void (*get_system_info)(struct retro_system_info *);
  void (*get_system_av_info)(struct retro_system_av_info *);
  bool (*load_game)(const struct retro_game_info *);
  void (*unload_game)(void);
  void (*run)(void);
  size_t (*serialize_size)(void);
  bool (*serialize)(void *, size_t);
  bool (*unserialize)(const void *, size_t);
  void *(*get_memory_data)(unsigned);
  size_t (*get_memory_size)(unsigned);
  void (*cheat_reset)(void);
  void (*cheat_set)(unsigned, bool, const char *);
} core;
#ifdef PD_RETROACHIEVEMENTS
/* The core publishes its memory map through SET_MEMORY_MAPS (the descriptors
 * point at its own RAM): keep a copy and let rcheevos' libretro helper turn it
 * into the console's address space. */
static struct retro_memory_descriptor raMapDescs[32];
static struct retro_memory_map raMap;
static bool raMapHave;
static rc_libretro_memory_regions_t raMemory;
static int raConsoleId;
static void ra_memory_info(uint32_t id, rc_libretro_core_memory_info_t *info) {
  info->data = core.get_memory_data ? (uint8_t *)core.get_memory_data(id) : NULL;
  info->size = info->data && core.get_memory_size ? core.get_memory_size(id) : 0;
}
static void ra_memory_forget(void) {
  raMapHave = false;
  raConsoleId = 0;
  memset(&raMemory, 0, sizeof raMemory);
}
static void ra_memory_init(int console) {
  memset(&raMemory, 0, sizeof raMemory);
  raConsoleId = console;
  if (console > 0)
    rc_libretro_memory_init(&raMemory, raMapHave ? &raMap : NULL, ra_memory_info, (uint32_t)console);
}
static uint32_t ra_read_memory(uint32_t address, uint8_t *buffer, uint32_t num_bytes, void *ctx) {
  (void)ctx;
  return rc_libretro_memory_read(&raMemory, address, buffer, num_bytes);
}
#else
static void ra_memory_forget(void) {}
static void ra_memory_init(int console) { (void)console; }
static uint32_t ra_read_memory(uint32_t address, uint8_t *buffer, uint32_t num_bytes, void *ctx) {
  (void)address, (void)buffer, (void)num_bytes, (void)ctx;
  return 0;
}
#endif

static bool core_open(const char *path) {
  core.dl = dlopen(path, RTLD_NOW | RTLD_LOCAL);
  if (!core.dl) {
    fprintf(stderr, "%s\n", dlerror());
    return false;
  }
#define SYM(field, name)                                                                                       \
  if (!(*(void **)&core.field = dlsym(core.dl, name))) {                                                       \
    fprintf(stderr, "%s: no %s\n", path, name);                                                                \
    dlclose(core.dl);                                                                                          \
    core.dl = NULL;                                                                                            \
    return false;                                                                                              \
  }
  SYM(init, "retro_init")
  SYM(deinit, "retro_deinit")
  SYM(set_environment, "retro_set_environment")
  SYM(set_video_refresh, "retro_set_video_refresh")
  SYM(set_audio_sample, "retro_set_audio_sample")
  SYM(set_audio_sample_batch, "retro_set_audio_sample_batch")
  SYM(set_input_poll, "retro_set_input_poll")
  SYM(set_input_state, "retro_set_input_state")
  SYM(set_controller_port_device, "retro_set_controller_port_device")
  SYM(get_system_info, "retro_get_system_info")
  SYM(get_system_av_info, "retro_get_system_av_info")
  SYM(load_game, "retro_load_game")
  SYM(unload_game, "retro_unload_game")
  SYM(run, "retro_run")
  SYM(serialize_size, "retro_serialize_size")
  SYM(serialize, "retro_serialize")
  SYM(unserialize, "retro_unserialize")
  SYM(get_memory_data, "retro_get_memory_data")
  SYM(get_memory_size, "retro_get_memory_size")
  SYM(cheat_reset, "retro_cheat_reset")
  SYM(cheat_set, "retro_cheat_set")
#undef SYM
  return true;
}
#ifdef POCKET_PC_GAMES
/* A hardware-rendered core (mkxp-z) runs in its own GL context (hw_gl.c): every call into it is bracketed so the
 * SDL renderer's context is current again afterwards, and the frame it read back goes into the frame texture. */
static void frame_upload(const void *data, unsigned w, unsigned h, size_t pitch);
static struct {
  void (*run)(void);
  bool (*serialize)(void *, size_t);
  bool (*unserialize)(const void *, size_t);
  size_t (*serialize_size)(void);
  void (*unload_game)(void);
  void (*deinit)(void);
} glReal;
static void pc_companion_poll(void);
static void gl_run(void) {
  hwgl_begin();
  glReal.run();
  hwgl_end();
  unsigned w, h;
  size_t pitch;
  const uint32_t *px = hwgl_frame(&w, &h, &pitch);
  if (px)
    frame_upload(px, w, h, pitch);
  pc_companion_poll();
}
/* The companion's snapshot from the game (pc_mailbox.c), handed to the companion (pc_companion.c) whenever it
 * changes; with POCKET_PC_LOG also written to DATA/pc-companion.json, at most once a second. */
static void pc_companion_poll(void) {
  static uint64_t lastWrite;
  const uint8_t *mem = core.get_memory_data(RETRO_MEMORY_SYSTEM_RAM);
  size_t size = core.get_memory_size(RETRO_MEMORY_SYSTEM_RAM), len = 0;
  uint32_t seq = 0;
  const char *json = pc_mailbox_read(mem, size, &len, &seq);
  if (!json)
    return;
  pc_companion_update(json, len);
  uint64_t now = SDL_GetTicks64();
  if (!getenv("POCKET_PC_LOG") || now - lastWrite < 1000)
    return;
  lastWrite = now;
  char path[PATH_MAX * 2], tmp[PATH_MAX * 2 + 8];
  snprintf(path, sizeof path, "%s/pc-companion.json", root);
  snprintf(tmp, sizeof tmp, "%s.tmp", path);
  FILE *f = fopen(tmp, "wb");
  if (!f)
    return;
  bool ok = fwrite(json, 1, len, f) == len;
  if (fclose(f) == 0 && ok)
    rename(tmp, path);
  fprintf(stderr, "pc companion: snapshot %u, %zu bytes\n", seq, len);
}
// The companion over a PC game: a lone tap of the MODIFIER (SELECT) opens and closes it; while it's up the game runs
// on without input and the buttons are the companion's.
static bool pcGame, pcOpen;
/* POCKET_PC_CHEAT="FRAME:ruby": for tests, a line of Ruby run in the game at that frame through the core's cheats
 * (retro_cheat_set: mkxp-z runs a cheat as Ruby), e.g. giving a party to look at. */
static void pc_test_cheat(int frame) {
  const char *spec = getenv("POCKET_PC_CHEAT"), *colon = spec ? strchr(spec, ':') : NULL;
  if (!colon || atoi(spec) != frame)
    return;
  void (*cheat_set)(unsigned, bool, const char *) = NULL;
  *(void **)&cheat_set = dlsym(core.dl, "retro_cheat_set");
  if (cheat_set) {
    cheat_set(0, true, colon + 1);
    fprintf(stderr, "pc companion: test cheat at frame %d\n", frame);
  }
}
static bool gl_serialize(void *d, size_t n) {
  hwgl_begin();
  bool ok = glReal.serialize(d, n);
  hwgl_end();
  return ok;
}
static bool gl_unserialize(const void *d, size_t n) {
  hwgl_begin();
  bool ok = glReal.unserialize(d, n);
  hwgl_end();
  return ok;
}
static size_t gl_serialize_size(void) {
  hwgl_begin();
  size_t n = glReal.serialize_size();
  hwgl_end();
  return n;
}
static void gl_unload_game(void) {
  hwgl_context_destroy();
  hwgl_begin();
  glReal.unload_game();
  hwgl_end();
}
static void gl_deinit(void) {
  hwgl_begin();
  glReal.deinit();
  hwgl_end();
  hwgl_stop();
}
static void core_wrap_gl(void) {
  glReal.run = core.run;
  glReal.serialize = core.serialize;
  glReal.unserialize = core.unserialize;
  glReal.serialize_size = core.serialize_size;
  glReal.unload_game = core.unload_game;
  glReal.deinit = core.deinit;
  core.run = gl_run;
  core.serialize = gl_serialize;
  core.unserialize = gl_unserialize;
  core.serialize_size = gl_serialize_size;
  core.unload_game = gl_unload_game;
  core.deinit = gl_deinit;
}
#endif

/* The core's options: their defaults as it declares them, and the panel this host has. */
static struct {
  const char *key, *value;
  char legacyDefault[128];
} options[160];
static int optionN;
static char panelValue[32];
static char windowValue[32];   // the window the picture is drawn in, whatever PANEL preset is held
static bool wideOffRom;        // this ROM stays 4:3 (Heart and Soul Legends: EXPAND's strips show its sea)
static bool optionsChanged;
static bool coreIsDolphin; // the GameCube / Wii core, loaded for an .iso / .ciso / .rvz
static bool coreIsN3ds;    // the 3DS core (Azahar's, with our companion): its saves in its folder
static char coreSaid[160]; // the 3DS core's last message (SET_MESSAGE): why a game didn't load, shown in its place
static bool n3dsTextures;  // ... and the game has a texture pack in Azahar's folder (texture_pack.h)
static bool n3dsVulkan;    // ... drawing with Vulkan (hw_vk.c): this build has it and the machine has a Vulkan library
static bool coreIsDs;      // a DS core: GAME SPEED is its companion's setting, not the other cores'
static bool gcGameIsXD;    // the USA XD disc, which has its own 16:9 code; the hack stretches its map transitions
static bool gcActiveAspect; // the aspect the core was loaded with: XD's own code cannot be undone mid-game

/* The disc's 6-letter id: a plain ISO has it at the start, a CISO at its first data block. Other compressed formats
 * (rvz, gcz, wbfs) don't expose it here, so they keep the widescreen hack. */
static void gc_detect_game(const char *path) {
  gcGameIsXD = false;
  const char *ext = path ? strrchr(path, '.') : NULL;
  if (!ext) return;
  long at = !strcasecmp(ext, ".iso") || !strcasecmp(ext, ".gcm") ? 0 : !strcasecmp(ext, ".ciso") ? 0x8000 : -1;
  if (at < 0) return;
  FILE *f = fopen(path, "rb");
  if (!f) return;
  unsigned char id[6];
  if (fseek(f, at, SEEK_SET) == 0 && fread(id, 1, 6, f) == 6)
    gcGameIsXD = !memcmp(id, "GXXE01", 6);
  fclose(f);
}
/* XD's 16:9 Gecko code (Dolphin's wiki: the projection, its culling fixes and the aspect constant). It is Gecko,
 * not Action Replay: Dolphin's AR interpreter runs these lines as raw AR writes, which leaves XD on a black screen. */
static const char *xd_169_code(void) {
  return "042EB168 00001783+042EB16C 000017EA+0400F614 60000000+0405C984 60000000+"
         "040875BC 60000000+0405C8AC 60000000+04086A34 60000000+04086930 60000000+"
         "044ED860 3FC962F9";
}
static const char xd_169_lines[] =
    "$XD 16:9\n"
    "042EB168 00001783\n042EB16C 000017EA\n0400F614 60000000\n0405C984 60000000\n"
    "040875BC 60000000\n0405C8AC 60000000\n04086A34 60000000\n04086930 60000000\n"
    "044ED860 3FC962F9\n";
/* A game INI ignores CRLF differences, so accept either line ending when looking for the file an older version wrote. */
static bool ini_is_text(const char *s, size_t n, const char *text) {
  size_t j = 0;
  for (size_t i = 0; i < n; i++) {
    if (s[i] == '\r')
      continue;
    if (!text[j] || s[i] != text[j])
      return false;
    j++;
  }
  return text[j] == 0;
}
/* The core reads a game's local INI (User/GameSettings/<id>.ini) with its own code list: write XD's, so the code is
 * there to switch on at load. The file is ours; a game without it (every other disc) never sees the code. */
static void gc_write_xd_ini(void) {
  if (!gcGameIsXD || !gcActiveAspect) return;
  char dir[PATH_MAX * 2], path[PATH_MAX * 2], oldText[2048], newText[2048];
  snprintf(dir, sizeof dir, "%s/User/GameSettings", savesDir);
  pd_mkdir(dir);
  snprintf(path, sizeof path, "%s/GXXE01.ini", dir);
  snprintf(oldText, sizeof oldText, "[ActionReplay]\n%s", xd_169_lines);
  snprintf(newText, sizeof newText, "[Gecko]\n%s", xd_169_lines);
  FILE *f = fopen(path, "rb");
  if (f) {
    char *buf = NULL;
    size_t got = 0, n = 0;
    if (fseek(f, 0, SEEK_END) == 0 && (n = (size_t)ftell(f)) > 0 && n < sizeof oldText) {
      rewind(f);
      buf = malloc(n + 1);
      if (buf)
        got = fread(buf, 1, n, f);
    }
    fclose(f);
    const bool old = buf && got == n && ini_is_text(buf, n, oldText);
    free(buf);
    if (!old)
      return; // a file the player added codes to stays theirs
    f = fopen(path, "wb"); // our old Action Replay file: move the same code to the Gecko section
    if (f) {
      fputs(newText, f);
      fclose(f);
      fprintf(stderr, "GameCube: XD 16:9 code fixed\n");
    }
    return;
  }
  f = fopen(path, "wb");
  if (!f) return;
  fputs(newText, f);
  fclose(f);
  fprintf(stderr, "GameCube: XD 16:9 code written\n");
}
static double gc_aspect_value(void) { return gcActiveAspect ? 16.0 / 9.0 : 4.0 / 3.0; }
/* A core option this host has to pin. Dolphin's Dual Core Mode would run its emulation on a thread of its own, where this
 * host's OpenGL context isn't current; with it off, retro_run runs the whole frame on this thread. */
/* DOLPHIN CORE > RESOLUTION: the player's pick, 1x (the console's own) to 3x. 2x is the default. */
static const char *gc_efb_scale(void) {
  static const char *const values[3] = {"1", "2", "3"};
  const char *scale = values[hostSet.gcScale >= 1 && hostSet.gcScale <= 3 ? hostSet.gcScale - 1 : 1];
  static const char *shown;
  if (shown != scale) {
    fprintf(stderr, "GameCube: internal %sx\n", scale);
    shown = scale;
  }
  return scale;
}
static const char *option_value(const char *key, const char *value) {
  if (linkPlayers >= 2 && key) {
    // LINK PLAY's pair file: both screens, and each player's save in armGBA/Player N.
    if (!strcmp(key, "armgba_link_screens"))
      return "top and bottom";
    if (!strcmp(key, "armgba_player_numbers"))
      return "enabled";
    if (!strcmp(key, "armgba_player1_saves"))
      return "armgba";
  }
  if (coreIsN3ds && key) {
    // Software drawing until this host can hand the core a Vulkan or OpenGL context of the kind it asks for
    // (docs/plans/macos-port.md's phase 2); Auto would ask for one and fail to start.
    if (!strcmp(key, "citra_graphics_api"))
      return n3dsVulkan ? "Vulkan" : "Software";
    if (!strcmp(key, "citra_custom_textures"))
      return n3dsTextures ? "enabled" : "disabled";
    // The layout, the resolution and the touch screen are our wrapper's own (libretro/n3ds/pk_n3ds_core.cpp).
  }
  if (coreIsDolphin && key) {
    if (!strcmp(key, "dolphin_main_cpu_thread"))
      return "disabled";
    // Widescreen: XD uses its own 16:9 code (the hack stretches some map transitions); other games the hack, with the
    // aspect forced. The host menu's DOLPHIN CORE page chooses.
    if (!strcmp(key, "dolphin_widescreen_hack"))
      return gcActiveAspect && !gcGameIsXD ? "enabled" : "disabled";
    if (!strcmp(key, "dolphin_aspect_ratio"))
      return gcActiveAspect ? "1" : "2";
    if (!strcmp(key, "dolphin_cheats_enabled"))
      return gcGameIsXD && gcActiveAspect ? "enabled" : "disabled";
    if (!strcmp(key, "dolphin_cheats_import"))
      return "enabled";
    if (!strcmp(key, "dolphin_efb_scale"))
      return gc_efb_scale();
  }
  return value;
}
static void options_from(const struct retro_core_option_v2_definition *d) {
  for (optionN = 0; d && d->key && optionN < (int)(sizeof options / sizeof options[0]); d++, optionN++) {
    options[optionN].key = d->key;
    options[optionN].value = option_value(d->key, d->default_value);
  }
}
static void options_from_v1(const struct retro_core_option_definition *d) {
  for (optionN = 0; d && d->key && optionN < (int)(sizeof options / sizeof options[0]); d++, optionN++) {
    options[optionN].key = d->key;
    options[optionN].value = option_value(d->key, d->default_value);
  }
}

static void options_from_variables(const struct retro_variable *v) {
  for (optionN = 0; v && v->key && optionN < (int)(sizeof options / sizeof options[0]); v++) {
    const char *first = v->value ? strchr(v->value, ';') : NULL;
    if (!first)
      continue;
    first++;
    first += strspn(first, " ");
    size_t len = strcspn(first, "|");
    if (len >= sizeof options[0].legacyDefault)
      continue;
    options[optionN].key = v->key;
    memcpy(options[optionN].legacyDefault, first, len);
    options[optionN].legacyDefault[len] = '\0';
    options[optionN].value = option_value(v->key, options[optionN].legacyDefault);
    optionN++;
  }
}

static enum retro_pixel_format pixelFormat = RETRO_PIXEL_FORMAT_0RGB1555;
static struct retro_system_av_info av;
static SDL_Texture *frameTexture;
static int textureW, textureH, frameW, frameH;
static int stateAsked;              // PD_ENV_HOST_STATE: 1 = save, 2 = load, done after the core's frame
static char stateThere[PATH_MAX * 2];   // this game's state file
static struct pd_screens screensMsg; // PD_ENV_SET_SCREENS: the 3DS core's two screens in the window
static enum retro_pixel_format textureFormat; // what frameTexture was made for: a core of another format needs a new one
static bool textureHw;                        // frameTexture holds a hardware core's read-back frame
static double srcRate = 32768, rateTrim = 1;   // the core's audio rate (SET_SYSTEM_AV_INFO can change it), the pacing's trim
static double coreAspect; // how wide the core asks its frames to be shown (Dolphin's widescreen hack: 16:9); SET_GEOMETRY's own field doesn't carry it
static bool ffNow, rewindingNow, ffQuick; // ffQuick: the quick menu's FF toggle, until it is turned off again
static bool coreShutdown; // the core asked to close the game (RETRO_ENVIRONMENT_SHUTDOWN: CLOSE GAME, the companion's and WINGS')
static bool coreRestarted; // the core started its game again (PD_ENV_RESTARTED: the companion's RESTART GAME)
static bool ffWait; // FF MODE > SMART: the core says the game is waiting for the player (PD_ENV_SET_FF_WAIT)
// CHEATS: the core says a cheat of its own is running (PD_ENV_SET_CHEATS_ACTIVE); [coreCheatsSaid] = it has said so at all.
static bool coreCheats, coreCheatsSaid;
// SHINY ODDS raised by the core (PD_ENV_SET_SHINY_ODDS_ACTIVE): achievements idle too.
static bool coreShinyOdds;
static int coreSceneSpeed = -1; // SCENE SPEEDS: the core's scene speed (a PD_GAME_SPEEDS index), -1 = GAME SPEED's
/* SIDE BARS (PD_ENV_SET_SIDE_BARS): the core's row; MY PICTURES draws side_bars.c's pictures beside the picture. */
static int sideBarsMode;
static char sideBarsDir[1024];
static SDL_Texture *sideBarsTex[2];
static int sideBarsTexW[2], sideBarsTexH[2];
static bool coreSceneSpeeds;    // the core asked (PD_ENV_SET_SCENE_SPEED's probe): GAME SPEED is its row too
static int ffSpeedNow = 1;
static bool audioRealtime; // PD_ENV_SET_AUDIO_REALTIME (defined with the audio below)
static bool hwOn; // the core draws into an OpenGL framebuffer this host reads back (the Dolphin core)

#if PD_HW_RENDER
/* ---- hardware rendering (the Dolphin core) ----
 * The GameCube / Wii core draws with OpenGL into a framebuffer, not into the software frame buffer the other cores fill.
 * This host gives it a context of its own on a hidden window, reads each frame back and shows it through the same SDL
 * texture as every other game, so the menu, the status bar and the library stay as they are. Dolphin's emulation runs
 * inside retro_run (Dual Core Mode is turned off below), so its GL calls are on this thread, with the context current. */
#ifndef PD_GLAPI
#ifdef _WIN32
#define PD_GLAPI __stdcall
#else
#define PD_GLAPI
#endif
#endif
typedef unsigned int PDGLuint;
typedef int PDGLint, PDGLsizei;
typedef unsigned int PDGLenum;
enum { PG_TEXTURE_2D = 0x0DE1, PG_RGBA = 0x1908, PG_RGBA8 = 0x8058, PG_UNSIGNED_BYTE = 0x1401,
       PG_FRAMEBUFFER = 0x8D40, PG_COLOR_ATTACHMENT0 = 0x8CE0, PG_FRAMEBUFFER_COMPLETE = 0x8CD5,
       PG_TEXTURE_MIN_FILTER = 0x2801, PG_TEXTURE_MAG_FILTER = 0x2800, PG_NEAREST = 0x2600,
       PG_TEXTURE_WRAP_S = 0x2802, PG_TEXTURE_WRAP_T = 0x2803, PG_CLAMP_TO_EDGE = 0x812F,
       PG_PACK_ALIGNMENT = 0x0D05 };
static SDL_Window *glWindow;
static SDL_GLContext glContext;
static struct retro_hw_render_callback hwRender;
static PDGLuint glFbo, glTex;
static int glFboW, glFboH;
static unsigned char *glPixels, *glFlipped;
static size_t glPixelsSize;
static void (PD_GLAPI *pgGenTextures)(PDGLsizei, PDGLuint *);
static void (PD_GLAPI *pgBindTexture)(PDGLenum, PDGLuint);
static void (PD_GLAPI *pgTexImage2D)(PDGLenum, PDGLint, PDGLint, PDGLsizei, PDGLsizei, PDGLint, PDGLenum, PDGLenum, const void *);
static void (PD_GLAPI *pgTexParameteri)(PDGLenum, PDGLenum, PDGLint);
static void (PD_GLAPI *pgGenFramebuffers)(PDGLsizei, PDGLuint *);
static void (PD_GLAPI *pgBindFramebuffer)(PDGLenum, PDGLuint);
static void (PD_GLAPI *pgFramebufferTexture2D)(PDGLenum, PDGLenum, PDGLenum, PDGLuint, PDGLint);
static PDGLenum (PD_GLAPI *pgCheckFramebufferStatus)(PDGLenum);
static void (PD_GLAPI *pgDeleteFramebuffers)(PDGLsizei, const PDGLuint *);
static void (PD_GLAPI *pgDeleteTextures)(PDGLsizei, const PDGLuint *);
static void (PD_GLAPI *pgReadPixels)(PDGLint, PDGLint, PDGLsizei, PDGLsizei, PDGLenum, PDGLenum, void *);
static void (PD_GLAPI *pgPixelStorei)(PDGLenum, PDGLint);
static void (PD_GLAPI *pgReadBuffer)(PDGLenum);

#define LOADGL(fn, name) do { void *p_ = SDL_GL_GetProcAddress(name); memcpy(&fn, &p_, sizeof p_); } while (0)
static bool gl_load(void) {
  LOADGL(pgGenTextures, "glGenTextures");
  LOADGL(pgBindTexture, "glBindTexture");
  LOADGL(pgTexImage2D, "glTexImage2D");
  LOADGL(pgTexParameteri, "glTexParameteri");
  LOADGL(pgGenFramebuffers, "glGenFramebuffers");
  LOADGL(pgBindFramebuffer, "glBindFramebuffer");
  LOADGL(pgFramebufferTexture2D, "glFramebufferTexture2D");
  LOADGL(pgCheckFramebufferStatus, "glCheckFramebufferStatus");
  LOADGL(pgDeleteFramebuffers, "glDeleteFramebuffers");
  LOADGL(pgDeleteTextures, "glDeleteTextures");
  LOADGL(pgReadPixels, "glReadPixels");
  LOADGL(pgPixelStorei, "glPixelStorei");
  LOADGL(pgReadBuffer, "glReadBuffer");
  return pgGenTextures && pgBindTexture && pgTexImage2D && pgTexParameteri && pgGenFramebuffers && pgBindFramebuffer &&
         pgFramebufferTexture2D && pgCheckFramebufferStatus && pgDeleteFramebuffers && pgDeleteTextures && pgReadPixels &&
         pgPixelStorei && pgReadBuffer;
}
#undef LOADGL
static bool gl_context_make(int major, int minor, bool coreProfile) {
  if (glContext)
    return true;
  SDL_GL_SetAttribute(SDL_GL_CONTEXT_MAJOR_VERSION, major);
  SDL_GL_SetAttribute(SDL_GL_CONTEXT_MINOR_VERSION, minor);
  SDL_GL_SetAttribute(SDL_GL_CONTEXT_PROFILE_MASK, coreProfile ? SDL_GL_CONTEXT_PROFILE_CORE : 0);
  glWindow = SDL_CreateWindow("PokeDaisy GL", 0, 0, 16, 16, SDL_WINDOW_OPENGL | SDL_WINDOW_HIDDEN);
  if (!glWindow) {
    fprintf(stderr, "GL window: %s\n", SDL_GetError());
    return false;
  }
  glContext = SDL_GL_CreateContext(glWindow);
  if (!glContext || SDL_GL_MakeCurrent(glWindow, glContext) < 0 || !gl_load()) {
    fprintf(stderr, "GL context: %s\n", SDL_GetError());
    if (glContext)
      SDL_GL_DeleteContext(glContext);
    glContext = NULL;
    SDL_DestroyWindow(glWindow);
    glWindow = NULL;
    return false;
  }
  return true;
}
static bool gl_fbo_make(int w, int h) {
  if (w < 640)
    w = 640;
  if (h < 528)
    h = 528;
  if (glFbo && w <= glFboW && h <= glFboH)
    return true;
  if (glTex)
    pgDeleteTextures(1, &glTex);
  if (glFbo)
    pgDeleteFramebuffers(1, &glFbo);
  glTex = glFbo = 0;
  pgGenTextures(1, &glTex);
  pgBindTexture(PG_TEXTURE_2D, glTex);
  pgTexParameteri(PG_TEXTURE_2D, PG_TEXTURE_MIN_FILTER, PG_NEAREST);
  pgTexParameteri(PG_TEXTURE_2D, PG_TEXTURE_MAG_FILTER, PG_NEAREST);
  pgTexParameteri(PG_TEXTURE_2D, PG_TEXTURE_WRAP_S, PG_CLAMP_TO_EDGE);
  pgTexParameteri(PG_TEXTURE_2D, PG_TEXTURE_WRAP_T, PG_CLAMP_TO_EDGE);
  pgTexImage2D(PG_TEXTURE_2D, 0, PG_RGBA8, w, h, 0, PG_RGBA, PG_UNSIGNED_BYTE, NULL);
  pgGenFramebuffers(1, &glFbo);
  pgBindFramebuffer(PG_FRAMEBUFFER, glFbo);
  pgFramebufferTexture2D(PG_FRAMEBUFFER, PG_COLOR_ATTACHMENT0, PG_TEXTURE_2D, glTex, 0);
  if (pgCheckFramebufferStatus(PG_FRAMEBUFFER) != PG_FRAMEBUFFER_COMPLETE) {
    fprintf(stderr, "GL: framebuffer incomplete\n");
    return false;
  }
  glFboW = w;
  glFboH = h;
  return true;
}
static uintptr_t PD_GLAPI hw_framebuffer(void) { return glFbo; }
static retro_proc_address_t PD_GLAPI hw_proc_address(const char *name) {
  void *p = SDL_GL_GetProcAddress(name);
  retro_proc_address_t f = NULL;
  memcpy(&f, &p, sizeof p < sizeof f ? sizeof p : sizeof f);
  return f;
}
static const char *core_dir(void);
static bool hw_render_request(void *data) {
  struct retro_hw_render_callback *cb = data;
#ifdef POCKET_VULKAN
  if (coreIsN3ds && n3dsVulkan && cb && cb->context_type == RETRO_HW_CONTEXT_VULKAN)
    return hwvk_set_render(cb, core_dir());
#endif
  if (!coreIsDolphin || !cb)
    return false;
  if (cb->context_type != RETRO_HW_CONTEXT_OPENGL_CORE && cb->context_type != RETRO_HW_CONTEXT_OPENGL)
    return false;
  const int major = cb->version_major > 0 ? cb->version_major : 3;
  const int minor = cb->version_minor > 0 ? cb->version_minor : 3;
  if (!gl_context_make(major, minor, cb->context_type == RETRO_HW_CONTEXT_OPENGL_CORE)) {
    fprintf(stderr, "GL: no context\n");
    fflush(stderr);
    return false;
  }
  if (!gl_fbo_make(640, 528)) {
    fprintf(stderr, "GL: no framebuffer\n");
    fflush(stderr);
    return false;
  }
  cb->get_current_framebuffer = hw_framebuffer;
  cb->get_proc_address = hw_proc_address;
  hwRender = *cb;
  hwOn = true;
  // The core resets its context once its own video backend exists, which is after retro_load_game returns: doing it here
  // would run its graphics startup before Dolphin has picked a backend.
  return true;
}
// The core's frame in its framebuffer, read back and flipped into the host's texture (GL reads bottom-up).
static void hw_frame(int w, int h) {
  if (!glContext || !glFbo || w <= 0 || h <= 0 || !frameTexture)
    return;
  SDL_GL_MakeCurrent(glWindow, glContext);
  if (!gl_fbo_make(w, h))
    return;
  const size_t need = (size_t)w * (size_t)h * 4;
  if (need > glPixelsSize) {
    unsigned char *a = realloc(glPixels, need), *b = realloc(glFlipped, need);
    if (!a || !b) {
      free(a ? a : glPixels);
      free(b ? b : glFlipped);
      glPixels = glFlipped = NULL;
      glPixelsSize = 0;
      return;
    }
    glPixels = a;
    glFlipped = b;
    glPixelsSize = need;
  }
  pgBindFramebuffer(PG_FRAMEBUFFER, glFbo);
  pgReadBuffer(PG_COLOR_ATTACHMENT0);
  pgPixelStorei(PG_PACK_ALIGNMENT, 1);
  pgReadPixels(0, 0, w, h, PG_RGBA, PG_UNSIGNED_BYTE, glPixels);
  for (int y = 0; y < h; y++)
    memcpy(glFlipped + (size_t)y * w * 4, glPixels + (size_t)(h - 1 - y) * w * 4, (size_t)w * 4);
  SDL_Rect r = {0, 0, w, h};
  SDL_UpdateTexture(frameTexture, &r, glFlipped, w * 4);
}
static void hw_resize(int w, int h) {
  if (!hwOn || !glContext || w <= 0 || h <= 0)
    return;
  SDL_GL_MakeCurrent(glWindow, glContext);
  gl_fbo_make(w, h);
}
static void hw_close(void) {
  hwOn = false;
  if (!glContext)
    return;
  SDL_GL_MakeCurrent(glWindow, glContext);
  if (hwRender.context_destroy)
    hwRender.context_destroy();
  if (glTex)
    pgDeleteTextures(1, &glTex);
  if (glFbo)
    pgDeleteFramebuffers(1, &glFbo);
  glTex = glFbo = 0;
  glFboW = glFboH = 0;
  free(glPixels);
  free(glFlipped);
  glPixels = glFlipped = NULL;
  glPixelsSize = 0;
  SDL_GL_DeleteContext(glContext);
  glContext = NULL;
  if (glWindow)
    SDL_DestroyWindow(glWindow);
  glWindow = NULL;
  memset(&hwRender, 0, sizeof hwRender);
}
#else
static void hw_resize(int w, int h) { (void)w; (void)h; }
static void hw_close(void) { hwOn = false; }
#endif
/* The system's language as libretro names it (GET_LANGUAGE): what LANGUAGE's AUTO uses in the cores' menus, before a
 * game's own language. Windows: the UI language; elsewhere the locale's variables (LC_ALL, LC_MESSAGES, LANG). */
static unsigned system_language(void) {
#ifdef _WIN32
  LANGID id = GetUserDefaultUILanguage();
  switch (PRIMARYLANGID(id)) {
  case LANG_FRENCH: return RETRO_LANGUAGE_FRENCH;
  case LANG_GERMAN: return RETRO_LANGUAGE_GERMAN;
  case LANG_ITALIAN: return RETRO_LANGUAGE_ITALIAN;
  case LANG_SPANISH: return RETRO_LANGUAGE_SPANISH;
  case LANG_PORTUGUESE:
    return SUBLANGID(id) == SUBLANG_PORTUGUESE_BRAZILIAN ? RETRO_LANGUAGE_PORTUGUESE_BRAZIL : RETRO_LANGUAGE_PORTUGUESE_PORTUGAL;
  case LANG_JAPANESE: return RETRO_LANGUAGE_JAPANESE;
  case LANG_KOREAN: return RETRO_LANGUAGE_KOREAN;
  case LANG_CHINESE: return RETRO_LANGUAGE_CHINESE_SIMPLIFIED;
  default: return RETRO_LANGUAGE_ENGLISH;
  }
#else
  char code[8] = "";
  const char *vars[] = {"LC_ALL", "LC_MESSAGES", "LANG"};
  for (size_t i = 0; i < sizeof vars / sizeof *vars && !code[0]; i++) {
    const char *v = getenv(vars[i]);
    if (v && *v && strcmp(v, "C") && strcmp(v, "POSIX"))
      snprintf(code, sizeof code, "%s", v);
  }
  if (!strncmp(code, "fr", 2)) return RETRO_LANGUAGE_FRENCH;
  if (!strncmp(code, "de", 2)) return RETRO_LANGUAGE_GERMAN;
  if (!strncmp(code, "it", 2)) return RETRO_LANGUAGE_ITALIAN;
  if (!strncmp(code, "es", 2)) return RETRO_LANGUAGE_SPANISH;
  if (!strncmp(code, "pt_BR", 5)) return RETRO_LANGUAGE_PORTUGUESE_BRAZIL;
  if (!strncmp(code, "pt", 2)) return RETRO_LANGUAGE_PORTUGUESE_PORTUGAL;
  if (!strncmp(code, "ja", 2)) return RETRO_LANGUAGE_JAPANESE;
  if (!strncmp(code, "ko", 2)) return RETRO_LANGUAGE_KOREAN;
  if (!strncmp(code, "zh", 2)) return RETRO_LANGUAGE_CHINESE_SIMPLIFIED;
  return RETRO_LANGUAGE_ENGLISH;
#endif
}

static void core_log(enum retro_log_level level, const char *fmt, ...) {
  if (level < RETRO_LOG_WARN && !getenv("POCKET_CORE_LOG"))
    return;
  va_list ap;
  va_start(ap, fmt);
  vfprintf(stderr, fmt, ap);
  va_end(ap);
}
static void frame_texture(void) {
  int w = (int)av.geometry.max_width, h = (int)av.geometry.max_height;
  if (frameTexture && w <= textureW && h <= textureH && pixelFormat == textureFormat && textureHw == hwOn)
    return;
  if (frameTexture)
    SDL_DestroyTexture(frameTexture);
  // A hardware core's frame is read back as RGBA bytes, which SDL reads as ABGR8888; the software cores fill 0RGB1555 /
  // RGB565 / XRGB8888 words. Always a format without alpha: the DS cores leave the top byte 0, an opaque copy writes it
  // into the window as its alpha, and a TrimUI's screen showed that as black (the game only came through behind a menu).
  frameTexture = SDL_CreateTexture(renderer,
                                   hwOn ? SDL_PIXELFORMAT_BGR888
                                   : pixelFormat == RETRO_PIXEL_FORMAT_XRGB8888 ? SDL_PIXELFORMAT_RGB888
                                   : pixelFormat == RETRO_PIXEL_FORMAT_RGB565 ? SDL_PIXELFORMAT_RGB565
                                                                              : SDL_PIXELFORMAT_RGB555,
                                   SDL_TEXTUREACCESS_STREAMING, w, h);
  textureW = w;
  textureH = h;
  textureFormat = pixelFormat;
  textureHw = hwOn;
  if (frameTexture) {
    SDL_SetTextureBlendMode(frameTexture, SDL_BLENDMODE_NONE);
    // Pixel art stays pixel art: the picture and the core's touch panel both scale nearest, so a fractional window size
    // never blurs them. The hint covers backends that ignore the per-texture mode; the mode covers the rest.
    texture_nearest(frameTexture);
  } else
    fprintf(stderr, "Texture: %s\n", SDL_GetError());
}
static bool environment(unsigned cmd, void *data) {
  switch (cmd) {
  case RETRO_ENVIRONMENT_GET_VARIABLE: {
    struct retro_variable *v = data;
    v->value = NULL;
    if (!strcmp(v->key, "pokedaisy_ds_select_modifier"))
      v->value = hostSet.modifier == SELECT ? "enabled" : "disabled";
    if (!strcmp(v->key, "pokedaisy_panel"))
      v->value = panelValue;
    if (!strcmp(v->key, "pokedaisy_window"))
      v->value = windowValue;
    // ASPECT is the companion's own (the app's SETTINGS > SCREEN): auto leaves its file's setting be.
    if (!strcmp(v->key, "pokedaisy_aspect"))
      v->value = "auto";
#ifdef POCKET_PC_GAMES
    // mkxp-z: our preload scripts on (their option is "mkxp-z_preload-" + the file name in hex; "pokedaisy_" is
    // 706f6b6564616973795f), threaded audio off (save states and rewind need it off), states up to 512 MB.
    if (!strncmp(v->key, "mkxp-z_preload-706f6b6564616973795f", 35))
      v->value = "enabled";
    if (!strcmp(v->key, "mkxp-z_threadedAudio"))
      v->value = "disabled";
    if (!strcmp(v->key, "mkxp-z_saveStateSize"))
      v->value = "512";
#endif
    // The DOLPHIN CORE page can change these while the game runs: answer with the current choice, not the one read at load.
    if (coreIsDolphin && !strcmp(v->key, "dolphin_widescreen_hack"))
      v->value = gcActiveAspect && !gcGameIsXD ? "enabled" : "disabled";
    if (coreIsDolphin && !strcmp(v->key, "dolphin_aspect_ratio"))
      v->value = gcActiveAspect ? "1" : "2";
    if (coreIsDolphin && !strcmp(v->key, "dolphin_efb_scale"))
      v->value = gc_efb_scale();
    if (coreIsDolphin && !strcmp(v->key, "dolphin_cheats_enabled"))
      v->value = gcGameIsXD && gcActiveAspect ? "enabled" : "disabled";
    if (coreIsN3ds && (!strcmp(v->key, "citra_graphics_api") || !strcmp(v->key, "citra_custom_textures")))
      v->value = option_value(v->key, NULL);
    for (int i = 0; i < optionN && !v->value; i++)
      if (!strcmp(options[i].key, v->key))
        v->value = options[i].value;
    return v->value != NULL;
  }
  case RETRO_ENVIRONMENT_GET_VARIABLE_UPDATE:
    *(bool *)data = optionsChanged;
    optionsChanged = false;
    return true;
  case RETRO_ENVIRONMENT_GET_CORE_OPTIONS_VERSION:
    *(unsigned *)data = 2;
    return true;
  case RETRO_ENVIRONMENT_SET_CORE_OPTIONS_V2:
    options_from(data ? ((const struct retro_core_options_v2 *)data)->definitions : NULL);
    return true;
  case RETRO_ENVIRONMENT_SET_CORE_OPTIONS_V2_INTL: {
    const struct retro_core_options_v2_intl *i = data;
    options_from(i && i->us ? i->us->definitions : NULL);
    return true;
  }
  case RETRO_ENVIRONMENT_SET_CORE_OPTIONS:
    options_from_v1(data);
    return true;
  case RETRO_ENVIRONMENT_SET_CORE_OPTIONS_INTL:
    options_from_v1(data ? ((const struct retro_core_options_intl *)data)->us : NULL);
    return true;
  case RETRO_ENVIRONMENT_SET_VARIABLES:
    options_from_variables(data);
    return true;
  case RETRO_ENVIRONMENT_SET_CORE_OPTIONS_DISPLAY:
  case RETRO_ENVIRONMENT_SET_INPUT_DESCRIPTORS:
  case RETRO_ENVIRONMENT_SET_SUPPORT_ACHIEVEMENTS:
    return true;
#ifdef PD_RETROACHIEVEMENTS
  case RETRO_ENVIRONMENT_SET_MEMORY_MAPS: {
    const struct retro_memory_map *m = (const struct retro_memory_map *)data;
    raMapHave = false;
    if (m && m->descriptors && m->num_descriptors && m->num_descriptors <= (unsigned)(sizeof raMapDescs / sizeof raMapDescs[0])) {
      memcpy(raMapDescs, m->descriptors, m->num_descriptors * sizeof raMapDescs[0]);
      raMap.descriptors = raMapDescs;
      raMap.num_descriptors = m->num_descriptors;
      raMapHave = true;
      if (raConsoleId > 0)
        ra_memory_init(raConsoleId);
    }
    return true;
  }
#endif
  case RETRO_ENVIRONMENT_SET_PIXEL_FORMAT: {
    enum retro_pixel_format f = *(const enum retro_pixel_format *)data;
    if (f != RETRO_PIXEL_FORMAT_XRGB8888 && f != RETRO_PIXEL_FORMAT_RGB565 && f != RETRO_PIXEL_FORMAT_0RGB1555)
      return false;
    pixelFormat = f;
    return true;
  }
  case RETRO_ENVIRONMENT_GET_PREFERRED_HW_RENDER:
    // Only the GameCube / Wii core draws in hardware; the others fill a software frame every frame.
    if (!coreIsDolphin)
      return false;
    *(enum retro_hw_context_type *)data = RETRO_HW_CONTEXT_OPENGL_CORE;
    return true;
#if PD_HW_RENDER
  case RETRO_ENVIRONMENT_SET_HW_RENDER:
    return hw_render_request(data);
  case RETRO_ENVIRONMENT_SET_HW_SHARED_CONTEXT:
    return false;
#endif
#ifdef POCKET_VULKAN
  case RETRO_ENVIRONMENT_SET_HW_RENDER_CONTEXT_NEGOTIATION_INTERFACE:
    if (!coreIsN3ds || !n3dsVulkan)
      return false;
    hwvk_set_negotiation(data);
    return true;
  case RETRO_ENVIRONMENT_GET_HW_RENDER_INTERFACE:
    if (!hwvk_on())
      return false;
    *(const void **)data = hwvk_interface();
    return true;
#endif
  case RETRO_ENVIRONMENT_SET_MESSAGE:
    // The 3DS core says why a game won't start (an encrypted dump, a format it doesn't read): shown as the notice.
    if (!coreIsN3ds || !data || !((const struct retro_message *)data)->msg)
      return false;
    snprintf(coreSaid, sizeof coreSaid, "%s", ((const struct retro_message *)data)->msg);
    notice(coreSaid);
    return true;
  case RETRO_ENVIRONMENT_GET_SAVE_DIRECTORY:
    *(const char **)data = savesDir;
    return true;
  case RETRO_ENVIRONMENT_GET_SYSTEM_DIRECTORY:
    *(const char **)data = root;
    return true;
  case RETRO_ENVIRONMENT_SET_GEOMETRY:
    // A geometry change keeps the aspect the core announced: Dolphin's widescreen hack's wider picture is reported in
    // the AV info, not in this frame shape (reading it here turned 16:9 back into the 4:3 frame's bars).
    av.geometry = *(const struct retro_game_geometry *)data;
    if (renderer)
      frame_texture();
    hw_resize((int)av.geometry.max_width, (int)av.geometry.max_height);
    return true;
  case RETRO_ENVIRONMENT_SET_SYSTEM_AV_INFO:
    av = *(const struct retro_system_av_info *)data;
    coreAspect = coreIsDolphin ? gc_aspect_value() : av.geometry.aspect_ratio;
    if (av.timing.sample_rate > 0)
      srcRate = av.timing.sample_rate; // the audio resampler follows the core's new rate
    if (renderer)
      frame_texture();
    hw_resize((int)av.geometry.max_width, (int)av.geometry.max_height);
    return true;
  case RETRO_ENVIRONMENT_GET_CAN_DUPE:
    *(bool *)data = true;
    return true;
#ifdef POCKET_PC_GAMES
  case RETRO_ENVIRONMENT_SET_HW_RENDER:
    return hwgl_set_hw_render(data);
#endif
  case RETRO_ENVIRONMENT_GET_INPUT_BITMASKS:
    return true;
  case RETRO_ENVIRONMENT_GET_LOG_INTERFACE:
    ((struct retro_log_callback *)data)->log = core_log;
    return true;
  case RETRO_ENVIRONMENT_GET_AUDIO_VIDEO_ENABLE:
    if (data)
      *(int *)data = 3;
    return true;
  case RETRO_ENVIRONMENT_GET_FASTFORWARDING:
    *(bool *)data = ffNow;
    return true;
  case RETRO_ENVIRONMENT_GET_LANGUAGE: // LANGUAGE's AUTO in the cores' menus: the system's
    if (!data)
      return false;
    *(unsigned *)data = system_language();
    return true;
  case RETRO_ENVIRONMENT_SHUTDOWN: // as the menu's QUIT: the game closes the usual way (its save, its resume state)
    coreShutdown = true;
    return true;
  case PD_ENV_RESTARTED:
    coreRestarted = true;
    return true;
  case PD_ENV_SET_FAST_FORWARD:
    ffQuick = data && *(const bool *)data;
    return true;
  case PD_ENV_SET_FF_WAIT:
    ffWait = data && *(const bool *)data;
    return true;
  case PD_ENV_SET_CHEATS_ACTIVE:
    coreCheats = data && *(const bool *)data;
    coreCheatsSaid = true;
    return true;
  case PD_ENV_SET_SHINY_ODDS_ACTIVE:
    coreShinyOdds = data && *(const bool *)data;
    return true;
  case PD_ENV_SET_AUDIO_REALTIME:
    if (data)
      audioRealtime = *(const bool *)data;
    return true;
  case PD_ENV_GET_ROMS_DIR:
    if (data)
      *(const char **)data = romsDir;
    return romsDir[0] != 0;
  case PD_ENV_SET_SIDE_BARS:
    if (data) {
      const struct pd_side_bars *b = data;
      const bool reload = b->mode == PD_SIDE_BARS_PICTURES &&
                          (sideBarsMode != PD_SIDE_BARS_PICTURES || (b->dir && strcmp(b->dir, sideBarsDir)));
      sideBarsMode = b->mode;
      if (b->dir)
        snprintf(sideBarsDir, sizeof sideBarsDir, "%s", b->dir);
      if (reload) {
        side_bars_load(sideBarsDir);
        for (int i = 0; i < 2; i++)
          sideBarsTexW[i] = sideBarsTexH[i] = 0; // the pictures changed: remake both
      }
    }
    return true;
  case PD_ENV_SET_SCENE_SPEED:
    if (data) {
      const int v = *(const int *)data;
      coreSceneSpeed = v >= 0 && v <= 4 ? v : -1;
    } else
      coreSceneSpeeds = true; // the core's probe: it shows GAME SPEED, which this host then paces for it too
    return true;
  case PD_ENV_SET_PLAYBACK: {
    // The companion's FF / SPEED and SOUND rows, and REWIND: they set the host's own values, and host.ini keeps them.
    const struct pd_playback *p = data;
    if (!p)
      return true; // a core's capability probe: this host answers
    bool changed = false;
    int volume = p->volume < 0 ? 0 : p->volume > 100 ? 100 : p->volume;
    if (hostSet.volume != volume)
      hostSet.volume = volume, changed = true;
    if (hostSet.muted != (p->muted != 0))
      hostSet.muted = p->muted != 0, changed = true;
    if (hostSet.ffSpeed != p->ffSpeed)
      hostSet.ffSpeed = p->ffSpeed, changed = true;
    if (hostSet.rewind != (p->rewind != 0))
      hostSet.rewind = p->rewind != 0, changed = true;
    const int gameSpeed = p->gameSpeed < 0 ? 0 : p->gameSpeed > PD_GAME_SPEED_COUNT - 1 ? PD_GAME_SPEED_COUNT - 1 : p->gameSpeed;
    if (hostSet.gameSpeed != gameSpeed)
      hostSet.gameSpeed = gameSpeed, changed = true;
    if (changed)
      host_save();
    return true;
  }
  case PD_ENV_GET_PLAYBACK: {
    struct pd_playback *p = data;
    if (!p)
      return false;
    p->volume = hostSet.volume;
    p->muted = hostSet.muted;
    p->ffSpeed = hostSet.ffSpeed;
    p->rewind = hostSet.rewind;
    p->gameSpeed = hostSet.gameSpeed;
    return true;
  }
  case PD_ENV_GET_APP_PREFS: {
    struct pd_app_prefs *p = data;
    if (!p)
      return false;
    p->resume = hostSet.resume ? 1 : 0;
    p->tips = hostSet.tips ? 1 : 0;
    return true;
  }
  case PD_ENV_SET_APP_PREFS: {
    const struct pd_app_prefs *p = data;
    if (!p)
      return false;
    hostSet.resume = p->resume != 0;
    hostSet.tips = p->tips != 0;
    host_save();
    return true;
  }
  case PD_ENV_PLAY_SOUND: {
    if (!data)
      return true; // a capability probe
    sound_request(*(const int *)data);
    return true;
  }
  case PD_ENV_OPEN_URL:
    if (!data)
      return true; // a core's capability probe: this host opens links
    if (open_url((const char *)data))
      return true;
    notice("Couldn't open the link");
    return false;
  case PD_ENV_GET_ACHIEVEMENTS:
#ifdef PD_RETROACHIEVEMENTS
    return pd_ra_companion((struct pd_achievements *)data);
#else
    return false;
#endif
  case PD_ENV_GET_RA_POPUPS: {
    struct pd_ra_popups *p = data;
    if (!p)
      return false;
#ifdef PD_RETROACHIEVEMENTS
    pd_ra_popups_get(&p->popups, &p->progress);
    return true;
#else
    return false;
#endif
  }
  case PD_ENV_SET_RA_POPUPS: {
    const struct pd_ra_popups *p = data;
    if (!p)
      return false;
#ifdef PD_RETROACHIEVEMENTS
    pd_ra_popups_set(p->popups, p->progress);
    return true;
#else
    return false;
#endif
  }
  case PD_ENV_SET_TOUCH_PANEL: {
    const struct pd_touch_panel *p = data;
    panelPending = p && p->active && p->pixels && p->src_w > 0 && p->src_h > 0 && p->w > 0 && p->h > 0;
    if (panelPending)
      panelMsg = *p;
    return true;
  }
  case PD_ENV_SET_HUD: {
    struct pd_hud *h = data;
    if (h && h->active == PD_ENV_PROBE) {
      // This host draws the HUD itself, at the window's pixels: say so, or the core blends it into a centred picture
      // (the HUD then sits mid-screen at every ZOOM step instead of the window's corners).
      h->active = 1;
      return true;
    }
    hudPending = h && h->active && h->pixels && h->src_w > 0 && h->src_h > 0 && h->w > 0 && h->h > 0;
    hudHave = true;
    if (hudPending)
      hudMsg = *h;
    return true;
  }
  case PD_ENV_SET_SCREENS: {
    struct pd_screens *s = data;
    if (s && s->count == PD_ENV_PROBE)
      s->count = 0;
    else if (s)
      screensMsg = *s;
    return true;
  }
  case PD_ENV_HOST_STATE:
    if (data && *(const int *)data == 0)
      return stateThere[0] && exists(stateThere);
    if (data)
      stateAsked = *(const int *)data;
    return true;
  case PD_ENV_SET_SHADERS: {
    const struct pd_shaders *s = data;
    if (!s)
      return false;
    shaderMsg = *s;
    return true;
  }
  case PD_ENV_GET_HUD_ROOM: {
    struct pd_hud_room *r = data;
    if (!r)
      return false;
    const SDL_Rect b = hud_box(r->x, r->y, r->w, r->h);
    r->out_w = b.w;
    r->out_h = b.h;
    return b.w > 0 && b.h > 0;
  }
  case PD_ENV_GET_HUD_POINTER:
    return data && hud_pointer(data);
  case PD_ENV_WEB_COMPANION: {
    struct pd_web_companion *w = data;
    if (!w)
      return false;
    w->enabled = web_running() ? 1 : 0;
    web_touch(&w->x, &w->y, &w->down);
    return true;
  }
  case PD_ENV_SET_COMPANION_PANEL: {
    const struct pd_companion_panel *p = data;
    if (p)
      web_panel(p->pixels, p->w, p->h);
    return true;
  }
  case PD_ENV_SET_COMPANION: {
    struct pd_companion *p = data;
    if (!p)
      return true;
    if (p->active == PD_ENV_PROBE) { // the core asks whether we draw it: yes
      p->active = 1;
      return true;
    }
    compPending = p->active && p->pixels && p->src_w > 0 && p->src_h > 0;
    compHave = true;
    if (compPending) {
      compMsg = *p;
      // The mouse over the picture, where this frame will draw it (the same rule as present_game's).
      int ow = W, oh = H, x, y, w, h;
      SDL_GetRendererOutputSize(renderer, &ow, &oh);
      int k = pd_companion_place(ow, oh, p->src_w, p->src_h, &x, &y, &w, &h);
      int mx = mouseWindowX - x, my = mouseWindowY - y;
      p->ptr_inside = mx >= 0 && my >= 0 && mx < w && my < h;
      p->ptr_x = mx < 0 ? 0 : mx >= w ? p->src_w - 1 : mx / k;
      p->ptr_y = my < 0 ? 0 : my >= h ? p->src_h - 1 : my / k;
      p->ptr_down = pointerDown;
      p->ptr_valid = 1;
    }
    return true;
  }
  case PD_ENV_FRONT_ROWS: {
    struct pd_front_rows *f = data;
    if (!f)
      return true;
    frontRowsCore = true;
    if (f->press >= 0 && f->press < frontMapCount)
      frontPress = frontMap[f->press];
    static const char *const labels[FRONT_COUNT] = {
        [FRONT_SWAP] = "A/B BUTTONS",           [FRONT_FFSPEED] = "FF SPEED",
        [FRONT_REWIND] = "REWIND",              [FRONT_LCD] = "LCD FILTER",
        [FRONT_KEYBOARD] = "KEYBOARD",          [FRONT_HOTKEYS] = "HOTKEYS",
        [FRONT_FULLSCREEN] = "FULLSCREEN",      [FRONT_SINGLE_SCREEN] = "SINGLE SCREEN",
        [FRONT_SWAP_SCREENS] = "SWAP SCREENS",  [FRONT_CLOSE] = "CLOSE GAME",
    };
    static const char *const groups[FRONT_COUNT] = {
        [FRONT_SWAP] = "CONTROLS",              [FRONT_FFSPEED] = "FF / SPEED",
        [FRONT_REWIND] = "FF / SPEED",          [FRONT_LCD] = "SCREEN",
        [FRONT_KEYBOARD] = "CONTROLS",          [FRONT_HOTKEYS] = "CONTROLS",
        [FRONT_FULLSCREEN] = "SCREEN",          [FRONT_SINGLE_SCREEN] = "SCREEN",
        [FRONT_SWAP_SCREENS] = "SCREEN",        [FRONT_CLOSE] = "END",
    };
    frontMapCount = 0;
    const int base[] = {FRONT_SWAP, FRONT_FFSPEED, FRONT_REWIND, FRONT_LCD, FRONT_KEYBOARD, FRONT_HOTKEYS};
    for (size_t i = 0; i < sizeof base / sizeof *base; i++)
      frontMap[frontMapCount++] = base[i];
    if (windowedHost && !handheldFullscreen && frontMapCount < PD_FRONT_ROWS_MAX)
      frontMap[frontMapCount++] = FRONT_FULLSCREEN;
    // DS cores already have native SINGLE SCREEN / SWAP SCREENS rows synced via PD_ENV_DUAL_SCREEN; GBA / GB / GBC
    // cores take them here when there's a second screen. A desktop's FULLSCREEN leaves no room
    // for SWAP SCREENS (the struct's 8): its windows are moved by hand, and the game list's SETTINGS has the row.
    if (hasDualScreen && !coreIsDs) {
      if (frontMapCount < PD_FRONT_ROWS_MAX)
        frontMap[frontMapCount++] = FRONT_SINGLE_SCREEN;
      if (!hostSet.singleScreen && frontMapCount < PD_FRONT_ROWS_MAX)
        frontMap[frontMapCount++] = FRONT_SWAP_SCREENS;
    }
    if ((coreIsDs || coreIsN3ds) && frontMapCount < PD_FRONT_ROWS_MAX) // the GBA companion has its own
      frontMap[frontMapCount++] = FRONT_CLOSE;
    f->count = frontMapCount;
    for (int i = 0; i < frontMapCount; i++) {
      const int id = frontMap[i];
      snprintf(f->label[i], sizeof f->label[i], "%s", labels[id]);
      snprintf(f->group[i], sizeof f->group[i], "%s", groups[id]);
      f->value[i][0] = 0;
      if (id == FRONT_SWAP)
        snprintf(f->value[i], 24, "%s", hostSet.swapAB ? "SWAPPED" : "NORMAL");
      else if (id == FRONT_CLOSE)
        snprintf(f->value[i], 24, "%s", frontCloseUntil && !SDL_TICKS_PASSED(SDL_GetTicks(), frontCloseUntil) ? "SURE?" : "");
      else if (id == FRONT_FFSPEED) {
        if (hostSet.ffSpeed)
          snprintf(f->value[i], 24, "%dx", hostSet.ffSpeed);
        else
          snprintf(f->value[i], 24, "MAX");
      } else if (id == FRONT_REWIND)
        snprintf(f->value[i], 24, "%s", hostSet.rewind ? "ON" : "OFF");
      else if (id == FRONT_LCD)
        snprintf(f->value[i], 24, "%s", hostSet.lcd ? "ON" : "OFF");
      else if (id == FRONT_FULLSCREEN)
        snprintf(f->value[i], 24, "%s", window_is_fullscreen() ? "ON" : "OFF");
      else if (id == FRONT_SINGLE_SCREEN)
        snprintf(f->value[i], 24, "%s", hostSet.singleScreen ? "ON" : "OFF");
      else if (id == FRONT_SWAP_SCREENS)
        snprintf(f->value[i], 24, "%s", hostSet.swapScreens ? "ON" : "OFF");
    }
    f->open_settings = frontOpenSettings;
    frontOpenSettings = false;
    return true;
  }
  case PD_ENV_DUAL_SCREEN: {
    struct pd_dual_screen *d = data;
    if (!d)
      return false;
    if (hasDualScreen) {
      if (d->set_single >= 0 && (d->set_single != 0) != hostSet.singleScreen)
        pendingDualSingle = d->set_single != 0 ? 1 : 0;
      if (d->set_swap >= 0 && (d->set_swap != 0) != hostSet.swapScreens)
        pendingDualSwap = d->set_swap != 0 ? 1 : 0;
    }
    const bool active = dual_active();
    d->has_dual = hasDualScreen ? 1 : 0;
    d->enabled = active ? 1 : 0;
    d->single_screen = hostSet.singleScreen ? 1 : 0;
    d->swap_screens = hostSet.swapScreens ? 1 : 0;
    d->screen_w = d->screen_h = 0;
    d->ptr_x = d->ptr_y = d->ptr_down = d->ptr_inside = d->ptr_wheel = d->toggle_companion = 0;
    if (active) {
      int ow, oh;
      second_size(&ow, &oh);
      d->screen_w = ow;
      d->screen_h = oh - second_bar(oh); // the room the companion has
      const int ox = secMouseX, oy = secMouseY;
      const SDL_Rect *r = &secContentRect;
      const int rw = r->w > 0 ? r->w : ow;
      const int rh = r->h > 0 ? r->h : oh;
      const int rx = r->w > 0 ? r->x : 0;
      const int ry = r->h > 0 ? r->y : 0;
      const int inside = ox >= rx && oy >= ry && ox < rx + rw && oy < ry + rh;
      int nx = rw > 1 ? (int)((long)(ox - rx) * 65535 / (rw - 1)) : 0;
      int ny = rh > 1 ? (int)((long)(oy - ry) * 65535 / (rh - 1)) : 0;
      if (nx < 0) nx = 0;
      if (nx > 65535) nx = 65535;
      if (ny < 0) ny = 0;
      if (ny > 65535) ny = 65535;
      d->ptr_x = nx;
      d->ptr_y = ny;
      d->ptr_inside = inside;
      d->ptr_down = (secPtrDown && !secBtnHeld) ? 1 : 0;
      d->ptr_wheel = secWheelSteps;
      d->toggle_companion = secToggleRequested ? 1 : 0;
      secToggleRequested = false;
    }
    return true;
  }
  case PD_ENV_SET_SECOND_SCREEN: {
    const struct pd_second_screen *p = data;
    if (!p)
      return false;
    secMsg = *p;
    if (p->active && p->pixels && p->w > 0 && p->h > 0) {
      const int need = p->w * p->h;
      if (secPixelsCap < need) {
        uint32_t *np = realloc(secPixels, (size_t)need * 4);
        if (!np)
          return false;
        secPixels = np;
        secPixelsCap = need;
      }
      const uint32_t *from = p->pixels;
      uint32_t diff = 0; // a companion that stands still costs the second screen nothing
      for (int i = 0; i < need; i++) {
        const uint32_t px = from[i] | 0xFF000000u;
        diff |= px ^ secPixels[i];
        secPixels[i] = px;
      }
      secPixelsDirty |= diff != 0 || secPixelsW != p->w || secPixelsH != p->h;
      secPixelsW = p->w;
      secPixelsH = p->h;
    } else if (!p->active) {
      secPixelsW = secPixelsH = 0;
    }
    return true;
  }
  case PD_ENV_SET_STATUS_BAR: {
    const struct pd_status_bar *s = data;
    snprintf(gameStatus.title, sizeof gameStatus.title, "%s", s && s->title ? s->title : "");
    snprintf(gameStatus.place, sizeof gameStatus.place, "%s", s && s->place ? s->place : "");
    gameStatus.money = s ? s->money : -1;
    gameStatus.enabled = s && s->enabled;
    gameStatus.active = s && s->active;
    return true;
  }
  case RETRO_ENVIRONMENT_GET_THROTTLE_STATE: {
    struct retro_throttle_state *t = data;
    t->mode = rewindingNow ? RETRO_THROTTLE_REWINDING
              : ffNow      ? RETRO_THROTTLE_FAST_FORWARD
                           : RETRO_THROTTLE_VSYNC;
    t->rate = (float)(av.timing.fps * (ffNow ? ffSpeedNow : 1));
    return true;
  }
  default:
    return false;
  }
}

/* ---- video ---- */
static void video_refresh(const void *data, unsigned w, unsigned h, size_t pitch) {
  panelActive = panelPending;
  panelPending = false;
  if (compHave) // a frame the core only repeats keeps the window as it was
    compActive = compPending;
  compPending = compHave = false;
  if (hudHave) // a frame the core only repeats keeps the HUD where it was
    hudActive = hudPending;
  hudPending = hudHave = false;
#ifdef POCKET_VULKAN
  if (data == RETRO_HW_FRAME_BUFFER_VALID && hwvk_on()) { // the 3DS core's image, read back as a software frame
    data = hwvk_frame(w, h);
    pitch = (size_t)w * 4;
  }
#endif
  if (data == RETRO_HW_FRAME_BUFFER_VALID) {
#ifdef POCKET_PC_GAMES
    if (hwgl_active()) { // read back now (our context is current); uploaded after the run
      hwgl_capture(w, h);
      return;
    }
#endif
    if (hwOn) { // a hardware core's frame, in this host's own framebuffer
      (void)pitch;
      static unsigned shownW, shownH;
      if (w != shownW || h != shownH) { // the core's frame at its internal resolution (1x, 2x or 3x native)
        fprintf(stderr, "GameCube: frame %ux%u\n", w, h);
        shownW = w, shownH = h;
      }
#if PD_HW_RENDER // the GameCube core's frame: every build that can run it, PC games or not
      hw_frame((int)w, (int)h);
#endif
      frameW = (int)w;
      frameH = (int)h;
      return;
    }
  }
  if (!data || !frameTexture) // a dupe: the last frame stays
    return;
  SDL_Rect r = {0, 0, (int)w, (int)h};
  SDL_UpdateTexture(frameTexture, &r, data, (int)pitch);
  // SHADERS draws from the picture at the window's pixels: keep this frame's (XRGB8888, the DS core's).
  if (pixelFormat == RETRO_PIXEL_FORMAT_XRGB8888) {
    const size_t need = (size_t)w * h;
    if (frameCopyCap < (int)need) {
      free(frameCopy);
      frameCopy = malloc(need * 4);
      frameCopyCap = frameCopy ? (int)need : 0;
    }
    if (frameCopy) {
      for (unsigned y = 0; y < h; y++)
        memcpy(frameCopy + (size_t)y * w, (const uint8_t *)data + (size_t)y * pitch, (size_t)w * 4);
      frameCopyW = (int)w;
      frameCopyH = (int)h;
    } else
      frameCopyW = frameCopyH = 0;
  } else
    frameCopyW = frameCopyH = 0;
  if ((int)w != frameW || (int)h != frameH) // the core's canvas: it follows the aspect and the panel
    fprintf(stderr, "Frame: %ux%u\n", w, h);
  frameW = (int)w;
  frameH = (int)h;
}
#ifdef POCKET_PC_GAMES
static void frame_upload(const void *data, unsigned w, unsigned h, size_t pitch) { video_refresh(data, w, h, pitch); }
#endif
/* The frame centred, at the largest scale the screen holds. The core sizes its canvas to the panel, so this is a whole
 * scale normally; where a whole one would leave the picture short of the screen (a canvas whose aspect isn't the
 * window's, or an odd panel) it fits instead, so the picture fills the screen rather than sitting in bars. The status
 * bar draws over the top of this frame, never changing its place. */
/* The width the core's picture should take at the frame's height. Dolphin's widescreen hack renders 16:9 into its 4:3
 * framebuffer and reports that aspect, so the picture is stretched to it rather than shown in bars. */
static double frame_pic_width(void) {
  if (hwOn && coreAspect > 0.1)
    return frameH * coreAspect;
  return frameW;
}
/* PD_ENV_SET_SCREENS: the canvas the core laid its two screens out in, instead of its frame's own size. */
static bool screens_on(void) { return screensMsg.count > 0 && screensMsg.w > 0 && screensMsg.h > 0; }
static int canvas_w(void) { return screens_on() ? screensMsg.w : frameW; }
static int canvas_h(void) { return screens_on() ? screensMsg.h : frameH; }
static SDL_Rect frame_place(int ow, int oh) {
  SDL_Rect r = {0, 0, ow, oh};
  if (frameW <= 0 || frameH <= 0)
    return r;
  double picW = frame_pic_width();
  double fit = ow / picW < oh / (double)frameH ? ow / picW : oh / (double)frameH;
  int whole = (int)fit;
  double s = whole >= 1 && whole / fit >= 0.98 ? whole : fit; // whole pixels only when they fill the screen
  r.w = (int)(picW * s + 0.5);
  r.h = (int)(frameH * s + 0.5);
  if (s == whole) {
    // A whole scale a pixel or three short of the screen would show as a thin bar down one side: cover it instead (the
    // stretch is a fraction of a pixel in a texel, invisible next to the bar).
    if (r.w < ow && ow - r.w <= 4)
      r.w = ow;
    if (r.h < oh && oh - r.h <= 4)
      r.h = oh;
  }
  r.x = (ow - r.w) / 2;
  r.y = (oh - r.h) / 2;
  return r;
}

/* The frame below the status bar's strip, at its own aspect. */
static SDL_Rect frame_place_below(int ow, int oh, int top) {
  SDL_Rect r = {0, top, ow, oh - top};
  if (frameW <= 0 || frameH <= 0)
    return r;
  double picW = frame_pic_width();
  double fitW = ow / picW, fitH = (oh - top) / (double)frameH;
  // A picture the window's own shape (EXPAND) fills the width and goes under the bottom edge by the bar's height at most;
  // any other (a 3:2 game in a 16:9 window) is shown whole, between black or the side bars.
  double s = fitW > fitH && frameH * fitW <= oh + 1.0 ? fitW : fitW < fitH ? fitW : fitH;
  r.w = (int)(picW * s + 0.5);
  r.h = (int)(frameH * s + 0.5);
  r.x = (ow - r.w) / 2;
  r.y = top;
  return r;
}

/* The in-game status bar (status_bar.c): the game's name / place / money, then the host's clock and battery. */
#define STATUS_BAR_H PD_STATUS_BAR_HEIGHT
static uint32_t statusPx[1024 * STATUS_BAR_H];
static SDL_Texture *statusTexture;
static int statusTextureW;
static char statusDrawnKey[512];

#if defined(PD_UWP)
extern int pd_uwp_battery(int *charging);
#endif
static int status_battery(int *charging) {
  *charging = 0;
#if defined(PD_UWP)
  return pd_uwp_battery(charging);
#elif defined(_WIN32)
  SYSTEM_POWER_STATUS power;
  if (GetSystemPowerStatus(&power) && power.BatteryLifePercent != 255) {
    *charging = power.ACLineStatus == 1;
    return power.BatteryLifePercent;
  }
#else
  return pd_battery_read("/sys/class/power_supply", charging);
#endif
  return -1;
}
static void status_clock(char *out, size_t size) {
  time_t now = time(NULL);
  struct tm *tm = localtime(&now);
  if (tm)
    strftime(out, size, "%H:%M", tm);
  else
    snprintf(out, size, "--:--");
}
static void status_present(const SDL_Rect *frame, int scale, int y) {
  if (!renderer || !frame || frame->w <= 0 || frame->h <= 0)
    return;
  int w = frame->w / scale;
  if (w < 160) {
    scale = 1;
    w = frame->w;
  }
  if (w > 1024)
    w = 1024;
  // The battery and the minute change slowly: sample them a second at a time, not every frame.
  static Uint32 batteryAt;
  static int battery = -2, charging;
  if (battery == -2 || SDL_GetTicks() - batteryAt >= 1000) {
    battery = status_battery(&charging);
    batteryAt = SDL_GetTicks();
  }
  char clock[8];
  status_clock(clock, sizeof clock);
  const char *title = gameStatus.title[0] ? gameStatus.title : statusFallbackTitle;
  const char *place = gameStatus.active ? gameStatus.place : "";
  const int money = gameStatus.active ? gameStatus.money : -1;
  char key[512];
  snprintf(key, sizeof key, "%s|%s|%d|%s|%d|%d|%d", title, place, money, clock, battery, charging, w);
  if (!statusTexture || statusTextureW != w || strcmp(key, statusDrawnKey)) {
    struct pd_canvas c;
    pd_canvas_init(&c, w, STATUS_BAR_H, statusPx);
    const struct status_bar_info info = {title, place, money, clock, battery, charging};
    status_bar_draw(&c, &info);
    for (int i = 0; i < w * STATUS_BAR_H; i++)
      statusPx[i] |= 0xFF000000u;
    if (statusTexture && statusTextureW != w) {
      SDL_DestroyTexture(statusTexture);
      statusTexture = NULL;
    }
    if (!statusTexture) {
      statusTexture = SDL_CreateTexture(renderer, SDL_PIXELFORMAT_ARGB8888, SDL_TEXTUREACCESS_STREAMING, w, STATUS_BAR_H);
      if (statusTexture) {
        SDL_SetTextureBlendMode(statusTexture, SDL_BLENDMODE_NONE);
        texture_nearest(statusTexture);
      }
    }
    statusTextureW = w;
    if (statusTexture)
      SDL_UpdateTexture(statusTexture, NULL, statusPx, w * 4);
    snprintf(statusDrawnKey, sizeof statusDrawnKey, "%s", key);
  }
  if (statusTexture) {
    SDL_Rect dst = {frame->x, y, w * scale, STATUS_BAR_H * scale};
    if (dst.y < 0)
      dst.y = 0;
    SDL_RenderCopy(renderer, statusTexture, NULL, &dst);
  }
}

/* The overlay (notices, the host menu, the game list): a canvas at the largest whole scale that keeps it at least
 * 320x240 (as the companion's), KEY_COLOR see-through. It grows to the window: the game list has no black bars. */
static uint32_t *overlayPx;
static int overlayBufW, overlayBufH;
/* Room for a w x h canvas, never shrinking; false only when the allocation fails (then the caller keeps a smaller
 * canvas, and the presenter letterboxes it as it did before). */
static bool px_reserve(uint32_t **buf, int *bw, int *bh, int w, int h) {
  if (w <= *bw && h <= *bh)
    return true;
  size_t cap = (size_t) (*bw) * (*bh), n = (size_t) w * h;
  uint32_t *p = realloc(*buf, (n < cap ? cap : n) * sizeof *p);
  if (!p)
    return false;
  *buf = p;
  *bw = w;
  *bh = h;
  return true;
}
static struct pd_canvas overlay;
static SDL_Texture *overlayTexture;
static int overlayTexW, overlayTexH;
static void overlay_begin(void) {
  int ow = W, oh = H;
  SDL_GetRendererOutputSize(renderer, &ow, &oh);
  int s = ow / 320 < oh / 240 ? ow / 320 : oh / 240;
  if (s < 1)
    s = 1;
  int w = (ow + s - 1) / s, h = (oh + s - 1) / s;
  if (!px_reserve(&overlayPx, &overlayBufW, &overlayBufH, w, h)) {
    w = w > overlayBufW ? overlayBufW : w;
    h = h > overlayBufH ? overlayBufH : h;
  }
  if (w < 1) w = 1;
  if (h < 1) h = 1;
  pd_canvas_init(&overlay, w, h, overlayPx);
  pd_fill(&overlay, 0, 0, w, h, KEY_COLOR);
}
static void overlay_draw(bool opaque) {
  if (!overlayTexture || overlayTexW != overlay.w || overlayTexH != overlay.h) {
    if (overlayTexture)
      SDL_DestroyTexture(overlayTexture);
    overlayTexture =
        SDL_CreateTexture(renderer, SDL_PIXELFORMAT_ARGB8888, SDL_TEXTUREACCESS_STREAMING, overlay.w, overlay.h);
    overlayTexW = overlay.w;
    overlayTexH = overlay.h;
    if (!overlayTexture)
      return;
    SDL_SetTextureBlendMode(overlayTexture, SDL_BLENDMODE_BLEND);
  }
  int n = overlay.w * overlay.h;
  for (int i = 0; i < n; i++) {
    uint32_t p = overlayPx[i] & 0xFFFFFF;
    overlayPx[i] = p == KEY_COLOR && !opaque ? 0 : 0xFF000000u | p;
  }
  SDL_UpdateTexture(overlayTexture, NULL, overlayPx, overlay.w * 4);
  int ow = W, oh = H;
  SDL_GetRendererOutputSize(renderer, &ow, &oh);
  // Rounded up: the canvas is rounded up to cover the window, so its own step must cover it too (at most a pixel
  // is cropped), or an odd width would drop the whole picture a step.
  int s = (ow + overlay.w - 1) / overlay.w;
  int sy = (oh + overlay.h - 1) / overlay.h;
  if (sy < s) s = sy;
  if (s < 1)
    s = 1;
  SDL_Rect r = {(ow - overlay.w * s) / 2, (oh - overlay.h * s) / 2, overlay.w * s, overlay.h * s};
  SDL_RenderCopy(renderer, overlayTexture, NULL, &r);
}
/* A window point on the host menu's canvas: overlay_begin's largest whole 320x240 step, centred. */
static bool overlay_point(int wx, int wy, int *x, int *y) {
  int ow = W, oh = H;
  if (renderer)
    SDL_GetRendererOutputSize(renderer, &ow, &oh);
  int s = ow / 320 < oh / 240 ? ow / 320 : oh / 240;
  if (s < 1)
    s = 1;
  int cw = ow / s, ch = oh / s;
  if (cw > OVERLAY_MAX_W) cw = OVERLAY_MAX_W;
  if (ch > OVERLAY_MAX_H) ch = OVERLAY_MAX_H;
  int rx = (ow - cw * s) / 2, ry = (oh - ch * s) / 2;
  if (wx < rx || wy < ry || wx >= rx + cw * s || wy >= ry + ch * s)
    return false;
  *x = (wx - rx) / s;
  *y = (wy - ry) / s;
  return true;
}
static bool overlay_notice(void) {
  if (SDL_GetTicks() >= messageUntil)
    return false;
  pd_fill(&overlay, 4, overlay.h - 30, overlay.w - 8, 24, 0x181818);
  pd_text_fit(&overlay, 10, overlay.h - 26, overlay.w - 20, message, 0xffffff, PD_NO_SHADOW);
  return true;
}

/* The GameCube quick menu (L3): FAST FORWARD, SAVE STATE and LOAD STATE in a small window over the game. The GBA, Game
 * Boy and DS cores draw their own quick menu; Dolphin has none, so the host keeps this one. */
static bool quickOpen;
static int quickSel;
static const char *quickStatePath;
static void quick_menu_draw(void) {
  static char ffRow[32];
  snprintf(ffRow, sizeof ffRow, "FAST FORWARD  %s", ffQuick ? "ON" : "OFF");
  const char *rows[3] = {ffRow, "SAVE STATE", "LOAD STATE"};
  const bool canLoad = quickStatePath && exists(quickStatePath);
  enum { ROW = 18, PAD = 8 };
  int w = 150;
  for (int i = 0; i < 3; i++) {
    int tw = pd_text_width(rows[i]) + 2 * PAD + 14;
    if (tw > w)
      w = tw;
  }
  if (w > overlay.w - 12)
    w = overlay.w - 12;
  int body = 3 * ROW + 18, h = 24 + body;
  int x = (overlay.w - w) / 2, y = (overlay.h - h) / 2;
  int f = pd_title_box(&overlay, x, y, w, 24, PD_TITLE_FILL);
  pd_text(&overlay, x + f + 6, pd_text_y(y, 24), "QUICK MENU", PD_TITLE_TEXT, PD_TITLE_SHADOW);
  pd_list_box(&overlay, x, y + 24, w, body);
  int lx = x + 7, ly = y + 24 + 7 + 2;
  for (int i = 0; i < 3; i++) {
    int ry = ly + i * ROW;
    bool dim = i == 2 && !canLoad;
    if (i == quickSel)
      pd_fill(&overlay, lx, ry, w - 14, ROW, PD_ROW_SELECTED);
    pd_text_fit(&overlay, lx + 6, pd_text_y(ry, ROW), w - 28, rows[i],
                dim ? PD_MUTED : i == quickSel ? PD_VALUE : PD_LABEL,
                dim ? PD_MUTED_SHADOW : i == quickSel ? PD_VALUE_SHADOW : PD_LABEL_SHADOW);
  }
}

/* LCD (the host menu's LCD FILTER): Keegan Whitacre's output-space aperture mask (pokedaisy-brick dfc62a0),
 * multiplied over the whole presented frame. */
static SDL_Texture *lcdTexture;
static int lcdW, lcdH;
static void render_lcd(void) {
  if (!hostSet.lcd)
    return;
  int w, h;
  if (SDL_GetRendererOutputSize(renderer, &w, &h) < 0 || w <= 0 || h <= 0)
    return;
  if (!lcdTexture || lcdW != w || lcdH != h) {
    SDL_DestroyTexture(lcdTexture);
    lcdTexture = NULL;
    uint32_t *mask = malloc((size_t)w * h * 4);
    if (!mask)
      return;
    for (int y = 0; y < h; y++)
      for (int x = 0; x < w; x++)
        mask[y * w + x] = pocket_lcd_pixel(x, y);
    lcdTexture = SDL_CreateTexture(renderer, SDL_PIXELFORMAT_ARGB8888, SDL_TEXTUREACCESS_STATIC, w, h);
    if (lcdTexture && (SDL_UpdateTexture(lcdTexture, NULL, mask, w * 4) < 0 ||
                       SDL_SetTextureBlendMode(lcdTexture, SDL_BLENDMODE_MOD) < 0)) {
      SDL_DestroyTexture(lcdTexture);
      lcdTexture = NULL;
    }
    free(mask);
    lcdW = w;
    lcdH = h;
  }
  if (lcdTexture)
    SDL_RenderCopy(renderer, lcdTexture, NULL, NULL);
}
/* Top-screen focus strip (Android's CompanionFocus stripe): shown along the bottom edge of the game screen while
 * controller buttons are directed to the second-screen companion (X on GB/GBA, L2 on DS), so the player always knows
 * why D-pad / A / B are controlling the other screen. */
static void present_focus_strip(int ow, int oh) {
  if (!dual_active() || !secMsg.active || !secMsg.companion_focused)
    return;
  const int s = pd_status_bar_scale(oh);
  const int bw = ow / s > 1024 ? 1024 : ow / s < 160 ? ow : ow / s;
  const int bh = 14;
  const int scale = ow / s < 160 ? 1 : s;
  const char *label = pd_tr("COMPANION CONTROLS");
  char key[64];
  snprintf(key, sizeof key, "%s|%d|%d|%x", label, bw, pd_dark, (unsigned)pd_cur->titleFill);
  if (!focusBarTexture || focusBarTexW != bw || strcmp(key, focusBarKey)) {
    static uint32_t px[1024 * 14];
    struct pd_canvas c;
    pd_canvas_init(&c, bw, bh, px);
    uint32_t bg = pd_dark ? 0x262C3C : 0xD8DEEC;
    uint32_t edge = pd_dark ? 0x6A7898 : 0x7A88A8;
    uint32_t ink = pd_dark ? 0xF0F4FF : 0x1A2030;
    pd_fill(&c, 0, 0, bw, bh, bg);
    pd_fill(&c, 0, 0, bw, 1, edge);
    int tw = pd_text_width(label);
    pd_text_fit(&c, tw < bw - 12 ? (bw - tw) / 2 : 6, 0, bw - 12, label, ink, PD_NO_SHADOW);
    for (int i = 0; i < bw * bh; i++)
      px[i] |= 0xFF000000u;
    if (focusBarTexture && focusBarTexW != bw) {
      SDL_DestroyTexture(focusBarTexture);
      focusBarTexture = NULL;
    }
    if (!focusBarTexture) {
      focusBarTexture = SDL_CreateTexture(renderer, SDL_PIXELFORMAT_ARGB8888, SDL_TEXTUREACCESS_STREAMING, bw, bh);
      if (focusBarTexture) {
        SDL_SetTextureBlendMode(focusBarTexture, SDL_BLENDMODE_NONE);
        texture_nearest(focusBarTexture);
      }
    }
    focusBarTexW = bw;
    if (focusBarTexture)
      SDL_UpdateTexture(focusBarTexture, NULL, px, bw * 4);
    snprintf(focusBarKey, sizeof focusBarKey, "%s", key);
  }
  if (focusBarTexture) {
    SDL_Rect dst = {0, oh - bh * scale, bw * scale, bh * scale};
    SDL_RenderCopy(renderer, focusBarTexture, NULL, &dst);
  }
}

/* Second-screen presenter for dual-screen Linux hosts (ROCKNIX Sway, multi-monitor Wayland/X11, KMSDRM).
 * Draws the core's companion (GB/GBC/GBA) or DS bottom touch screen / companion (DS) with the COMPANION / GAME SCREEN
 * bar or right-edge stretch tab (matching Android's dual-screen UX). */
static void present_second_library(void);
static int second_bar(int oh) { // a DS game's COMPANION / GAME SCREEN bar (DS TOUCH SCREEN on STRETCH has a tab instead)
  return coreIsDs && !(secMsg.active && (secMsg.touch_stretch || !secMsg.show_comp_btn)) ? 18 * pd_status_bar_scale(oh) : 0;
}
/* A picture at a part step (the DS's 256x192 over 592x444): first at the next whole step, pixel for pixel, then smoothed
 * down to size, so every pixel comes out as wide as the next. */
static SDL_Texture *secSharpTex;
static int secSharpW, secSharpH;
static void second_copy(SDL_Texture *tex, int w, int h, const SDL_Rect *dst) {
  const int k = (dst->w + w - 1) / w > (dst->h + h - 1) / h ? (dst->w + w - 1) / w : (dst->h + h - 1) / h;
  if (k < 2 || (dst->w == w * k && dst->h == h * k) || !SDL_RenderTargetSupported(secRenderer)) {
    SDL_RenderCopy(secRenderer, tex, NULL, dst);
    return;
  }
  if (!secSharpTex || secSharpW != w * k || secSharpH != h * k) {
    if (secSharpTex)
      SDL_DestroyTexture(secSharpTex);
    secSharpTex = SDL_CreateTexture(secRenderer, SDL_PIXELFORMAT_ARGB8888, SDL_TEXTUREACCESS_TARGET, w * k, h * k);
    secSharpW = w * k, secSharpH = h * k;
    if (secSharpTex) {
      SDL_SetTextureBlendMode(secSharpTex, SDL_BLENDMODE_NONE);
      texture_scale(secSharpTex, 1);
    }
  }
  SDL_Texture *screen = SDL_GetRenderTarget(secRenderer);
  if (!secSharpTex || SDL_SetRenderTarget(secRenderer, secSharpTex)) {
    SDL_RenderCopy(secRenderer, tex, NULL, dst);
    return;
  }
  SDL_RenderCopy(secRenderer, tex, NULL, NULL);
  SDL_SetRenderTarget(secRenderer, screen);
  SDL_RenderCopy(secRenderer, secSharpTex, NULL, dst);
}
static bool secOnLibrary; // the second screen shows the game list's page for a game
static void present_second(void) {
  if (!dual_active()) {
    secContentRect = secBtnRect = (SDL_Rect){0, 0, 0, 0};
    return;
  }
  if (!secMsg.active || secPixelsW <= 0 || secPixelsH <= 0 || !secPixels) {
    // A core with nothing for it (a 3DS or PC game), or one still starting: the game's own page, as beside the list.
    secContentRect = secBtnRect = (SDL_Rect){0, 0, 0, 0};
    present_second_library();
    return;
  }
  int ow, oh;
  second_size(&ow, &oh);
  static struct pd_second_screen shown; // what the screen shows now: drawn again only when something in it changed
  static int shownW, shownH, shownDark;
  static uint32_t shownLook;
  const bool same = !secForced && !secOnLibrary && !secPixelsDirty && shownW == ow && shownH == oh && shown.mode == secMsg.mode &&
                    shown.touch_stretch == secMsg.touch_stretch && shown.show_comp_btn == secMsg.show_comp_btn &&
                    shownDark == pd_dark && shownLook == pd_cur->titleFill && secTexture;
  if (same)
    return;
  shown = secMsg, shownW = ow, shownH = oh, shownDark = pd_dark, shownLook = pd_cur->titleFill;
  secForced = secOnLibrary = false;
  split_second();
  SDL_SetRenderDrawColor(secRenderer, 16, 18, 26, 255);
  SDL_RenderClear(secRenderer);
  secBtnRect = (SDL_Rect){0, 0, 0, 0};
  const int s = pd_status_bar_scale(oh);
  const int barH = second_bar(oh);
  const bool dsBar = barH > 0;
  const bool dsTab = coreIsDs && secMsg.show_comp_btn && secMsg.touch_stretch;
  const int availH = oh - barH > 1 ? oh - barH : oh;

  // Place the second-screen picture: fill when STRETCH in DS touch mode, else keep aspect (integer scale when close).
  SDL_Rect dst = {0, 0, ow, availH};
  if (dsTab && secMsg.mode == PD_SECOND_DS_TOUCH) {
    dst = (SDL_Rect){0, 0, ow, oh};
  } else {
    double fitW = (double)ow / secPixelsW, fitH = (double)availH / secPixelsH;
    double fit = fitW < fitH ? fitW : fitH;
    int whole = (int)fit;
    double sc = whole >= 1 && whole / fit >= 0.96 ? (double)whole : fit;
    dst.w = (int)(secPixelsW * sc + 0.5);
    dst.h = (int)(secPixelsH * sc + 0.5);
    if (sc == whole) {
      if (dst.w < ow && ow - dst.w <= 4) dst.w = ow;
      if (dst.h < availH && availH - dst.h <= 4) dst.h = availH;
    }
    dst.x = (ow - dst.w) / 2;
    dst.y = (availH - dst.h) / 2;
  }
  secContentRect = dst;

  if (!secTexture || secTexW != secPixelsW || secTexH != secPixelsH) {
    if (secTexture)
      SDL_DestroyTexture(secTexture);
    secTexture = SDL_CreateTexture(secRenderer, SDL_PIXELFORMAT_RGB888, SDL_TEXTUREACCESS_STREAMING,
                                   secPixelsW, secPixelsH);
    secTexW = secPixelsW;
    secTexH = secPixelsH;
    if (secTexture) {
      SDL_SetTextureBlendMode(secTexture, SDL_BLENDMODE_NONE);
      texture_nearest(secTexture);
    }
    secPixelsDirty = true;
  }
  if (secTexture) {
    if (secPixelsDirty) {
      SDL_UpdateTexture(secTexture, NULL, secPixels, secPixelsW * 4);
      secPixelsDirty = false;
    }
    second_copy(secTexture, secPixelsW, secPixelsH, &dst);
  }

  // DS COMPANION / GAME SCREEN bar (default) or compact right-edge tab (DS TOUCH SCREEN = STRETCH).
  if (dsBar || dsTab) {
    const char *lbl = secMsg.mode == PD_SECOND_DS_TOUCH ? pd_tr("COMPANION") : pd_tr("GAME SCREEN");
    int bw, bh;
    if (dsBar) {
      bw = ow / s;
      if (bw > 1024) bw = 1024;
      if (bw < 160) bw = 160;
      bh = 18;
      secBtnRect = (SDL_Rect){0, oh - barH, ow, barH};
    } else {
      bw = 16;
      bh = 68;
      secBtnRect = (SDL_Rect){ow - bw * s, (oh - bh * s) / 2, bw * s, bh * s};
    }
    char key[96];
    snprintf(key, sizeof key, "%d|%s|%d|%d|%d|%x", dsTab ? 1 : 0, lbl, bw, bh, pd_dark, (unsigned)pd_cur->titleFill);
    if (!secBarTexture || secBarTexW != bw || secBarTexH != bh || strcmp(key, secBarKey)) {
      static uint32_t barPx[1024 * 68];
      struct pd_canvas c;
      pd_canvas_init(&c, bw, bh, barPx);
      if (dsBar) {
        pd_fill(&c, 0, 0, bw, bh, pd_dark ? 0x121520 : 0x242A3A);
        pd_fill(&c, 0, 0, bw, 1, pd_dark ? 0x3A445E : 0x525E7C);
        int pillW = pd_text_width(lbl) + 22;
        if (pillW > bw - 12) pillW = bw - 12;
        int pillX = (bw - pillW) / 2;
        const struct pd_key plain = {pd_cur->title[0].color, pd_cur->titleFill, pd_two_tone_low(pd_cur->titleFill),
                                     pd_cur->title[0].color, pd_cur->titleText, PD_NO_SHADOW, PD_NO_SHADOW, false};
        const struct pd_key *k = pd_style ? &pd_style->button : &plain;
        pd_key(&c, pillX, 2, pillW, bh - 4, k);
        int tw = pd_text_width(lbl);
        pd_text_fit(&c, pillX + (pillW - tw) / 2, 1, pillW - 6, lbl, k->text, PD_NO_SHADOW);
      } else {
        // Right-edge floating tab (halfway down): rounded left edge with a crisp glyph/chevron.
        pd_fill(&c, 0, 0, bw, bh, 0x00FF00FFu);
        pd_round_rect(&c, 0, 0, bw + 4, bh, 4, pd_dark ? 0x2A3248 : 0x34405C);
        pd_round_rect(&c, 1, 1, bw + 3, bh - 2, 3, pd_cur->titleFill);
        const char *tag = secMsg.mode == PD_SECOND_DS_TOUCH ? "C" : "G";
        int tw = pd_text_width(tag);
        pd_text(&c, (bw - tw) / 2, (bh - 14) / 2, tag, pd_cur->titleText, PD_NO_SHADOW);
      }
      for (int i = 0; i < bw * bh; i++) {
        uint32_t p = barPx[i] & 0xFFFFFFu;
        barPx[i] = (dsTab && p == 0xFF00FFu) ? 0u : (0xFF000000u | p);
      }
      if (secBarTexture && (secBarTexW != bw || secBarTexH != bh)) {
        SDL_DestroyTexture(secBarTexture);
        secBarTexture = NULL;
      }
      if (!secBarTexture) {
        secBarTexture = SDL_CreateTexture(secRenderer, SDL_PIXELFORMAT_ARGB8888, SDL_TEXTUREACCESS_STREAMING, bw, bh);
        if (secBarTexture) {
          SDL_SetTextureBlendMode(secBarTexture, dsTab ? SDL_BLENDMODE_BLEND : SDL_BLENDMODE_NONE);
          texture_nearest(secBarTexture);
        }
      }
      secBarTexW = bw;
      secBarTexH = bh;
      if (secBarTexture)
        SDL_UpdateTexture(secBarTexture, NULL, barPx, bw * 4);
      snprintf(secBarKey, sizeof secBarKey, "%s", key);
    }
    if (secBarTexture)
      SDL_RenderCopy(secRenderer, secBarTexture, NULL, &secBtnRect);
  }
  second_show();
}
static double presentMs;
/* SIDE BARS' MY PICTURES beside the core's picture (the rest of the window stays the clear colour, black). */
static void draw_side_bars(int ow, int oh) {
  if (sideBarsMode != PD_SIDE_BARS_PICTURES || !side_bars_have() || frameRect.w <= 0 || frameRect.h <= 0)
    return;
  int rooms[2][4];
  SDL_Rect pic = frameRect;
  if (screens_on()) { // what the screens laid side by side cover, not the ones floating over them
    int left = screensMsg.w, right = 0;
    for (int i = 0; i < screensMsg.count && i < PD_SCREENS_MAX; i++)
      if (!screensMsg.at[i].frame) {
        left = screensMsg.at[i].x < left ? screensMsg.at[i].x : left;
        right = screensMsg.at[i].x + screensMsg.at[i].w > right ? screensMsg.at[i].x + screensMsg.at[i].w : right;
      }
    if (right > left) {
      pic.x += left;
      pic.w = right - left;
    }
  }
  side_bars_rooms(ow, oh, pic.x, pic.y, pic.w, pic.h, rooms);
  for (int i = 0; i < 2; i++) {
    const int w = rooms[i][2], h = rooms[i][3];
    if (!w)
      continue;
    if (!sideBarsTex[i] || sideBarsTexW[i] != w || sideBarsTexH[i] != h) {
      const uint32_t *pic = side_bars_picture(i, w, h);
      if (!pic)
        continue;
      if (sideBarsTex[i] && (sideBarsTexW[i] != w || sideBarsTexH[i] != h)) {
        SDL_DestroyTexture(sideBarsTex[i]);
        sideBarsTex[i] = NULL;
      }
      if (!sideBarsTex[i])
        sideBarsTex[i] = SDL_CreateTexture(renderer, SDL_PIXELFORMAT_RGB888, SDL_TEXTUREACCESS_STATIC, w, h);
      if (!sideBarsTex[i] || SDL_UpdateTexture(sideBarsTex[i], NULL, pic, w * 4))
        continue;
      sideBarsTexW[i] = w;
      sideBarsTexH[i] = h;
    }
    SDL_Rect r = {rooms[i][0], rooms[i][1], w, h};
    SDL_RenderCopy(renderer, sideBarsTex[i], NULL, &r);
  }
}

/* The core's two screens where it wants them (PD_ENV_SET_SCREENS): the room they leave is the game itself, blurred and a
 * shade darker (SIDE BARS DEFAULT: never black bars), a floating one over the dimmed game. */
static SDL_Texture *blurTexture;
static void draw_screens(void) {
  if (!frameTexture || frameW <= 0 || frameH <= 0)
    return;
  const float kx = (float)frameRect.w / (float)screensMsg.w, ky = (float)frameRect.h / (float)screensMsg.h;
  enum { BLUR_W = 20, BLUR_H = 12 };
  if (screensMsg.backdrop && frameCopy && frameCopyW == frameW && frameCopyH == frameH) {
    // Averages of the first part's own blocks, drawn large and smooth.
    uint32_t px[BLUR_W * BLUR_H];
    const int x0 = (int)(screensMsg.at[0].sx * frameW), y0 = (int)(screensMsg.at[0].sy * frameH);
    const int w = (int)(screensMsg.at[0].sw * frameW), h = (int)(screensMsg.at[0].sh * frameH);
    for (int by = 0; by < BLUR_H; by++)
      for (int bx = 0; bx < BLUR_W; bx++) {
        unsigned r = 0, g = 0, b = 0;
        for (int i = 0; i < 16; i++) { // a 4 x 4 of samples is enough for a block this small
          int x = x0 + (int)((bx + (i % 4 + 0.5f) / 4) * w / BLUR_W), y = y0 + (int)((by + (i / 4 + 0.5f) / 4) * h / BLUR_H);
          x = x < 0 ? 0 : x >= frameW ? frameW - 1 : x;
          y = y < 0 ? 0 : y >= frameH ? frameH - 1 : y;
          const uint32_t p = frameCopy[(size_t)y * frameW + x];
          r += p >> 16 & 0xFF, g += p >> 8 & 0xFF, b += p & 0xFF;
        }
        px[by * BLUR_W + bx] = 0xFF000000u | (r * 9 / 256) << 16 | (g * 9 / 256) << 8 | (b * 9 / 256); // 56%
      }
    if (!blurTexture) {
      blurTexture = SDL_CreateTexture(renderer, SDL_PIXELFORMAT_ARGB8888, SDL_TEXTUREACCESS_STREAMING, BLUR_W, BLUR_H);
      if (blurTexture) {
        SDL_SetTextureBlendMode(blurTexture, SDL_BLENDMODE_NONE);
        texture_scale(blurTexture, 1);
      }
    }
    if (blurTexture && SDL_UpdateTexture(blurTexture, NULL, px, BLUR_W * 4) == 0)
      SDL_RenderCopy(renderer, blurTexture, NULL, &frameRect);
  }
  // A 3D picture at any scale: smooth, not the pixel games' nearest.
  texture_scale(frameTexture, 1);
  for (int i = 0; i < screensMsg.count && i < PD_SCREENS_MAX; i++) {
    if (screensMsg.at[i].dim > 0) {
      SDL_SetRenderDrawBlendMode(renderer, SDL_BLENDMODE_BLEND);
      SDL_SetRenderDrawColor(renderer, 0, 0, 0, (Uint8)(screensMsg.at[i].dim > 255 ? 255 : screensMsg.at[i].dim));
      SDL_RenderFillRect(renderer, &frameRect);
      SDL_SetRenderDrawBlendMode(renderer, SDL_BLENDMODE_NONE);
    }
    SDL_FRect dst = {frameRect.x + screensMsg.at[i].x * kx, frameRect.y + screensMsg.at[i].y * ky,
                     screensMsg.at[i].w * kx, screensMsg.at[i].h * ky};
    if (dst.w < 1 || dst.h < 1)
      continue;
    if (screensMsg.at[i].frame) {
      const float ring = dst.w * 4.0f / 320.0f < 2 ? 2 : dst.w * 4.0f / 320.0f;
      SDL_FRect outer = {dst.x - ring, dst.y - ring, dst.w + 2 * ring, dst.h + 2 * ring};
      SDL_SetRenderDrawColor(renderer, 0x30, 0x38, 0x40, 255);
      SDL_RenderFillRectF(renderer, &outer);
      SDL_FRect inner = {dst.x - ring * 0.6f, dst.y - ring * 0.6f, dst.w + 1.2f * ring, dst.h + 1.2f * ring};
      SDL_SetRenderDrawColor(renderer, 0xF8, 0xF8, 0xF8, 255);
      SDL_RenderFillRectF(renderer, &inner);
    }
    const SDL_Rect src = {(int)(screensMsg.at[i].sx * frameW + 0.5f), (int)(screensMsg.at[i].sy * frameH + 0.5f),
                          (int)(screensMsg.at[i].sw * frameW + 0.5f), (int)(screensMsg.at[i].sh * frameH + 0.5f)};
    SDL_RenderCopyF(renderer, frameTexture, &src, &dst);
  }
  if (screensMsg.dim > 0) {
    SDL_SetRenderDrawBlendMode(renderer, SDL_BLENDMODE_BLEND);
    SDL_SetRenderDrawColor(renderer, 0, 0, 0, (Uint8)(screensMsg.dim > 255 ? 255 : screensMsg.dim));
    SDL_RenderFillRect(renderer, &frameRect);
    SDL_SetRenderDrawBlendMode(renderer, SDL_BLENDMODE_NONE);
  }
  SDL_SetRenderDrawColor(renderer, 0, 0, 0, 255);
}

static void present_game(const struct pd_menu *menu) {
  int ow = W, oh = H;
  split_game();
  SDL_GetRendererOutputSize(renderer, &ow, &oh);
  SDL_RenderClear(renderer);
  int statusScale = 0, statusH = 0;
  if (gameStatus.enabled && gameStatus.active) {
    statusScale = pd_status_bar_scale(oh);
    statusH = pd_status_bar_height(oh);
  }
  // The bar owns the top strip while it is on: the game starts below it, so the game's own map-name banner or menu is
  // never under the bar. The core's canvas is untouched; when the frame still fits the remaining screen it keeps its size.
  frameRect = screens_on() ? (SDL_Rect){0, statusH, ow, oh - statusH}
              : statusH    ? frame_place_below(ow, oh, statusH)
                           : frame_place(ow, oh);
  hudPlace = (SDL_Rect){0};
  draw_side_bars(ow, oh);
  // SHADERS (the DS core's page): the game's picture through FILTER / GRID / GBA COLORS / UNLIT SCREEN, drawn at the
  // window's own pixels so a grid line is a screen pixel. The HUD and the touch panel go over it unfiltered, as the
  // app's game view keeps its buttons crisp.
  bool filteredFrame = false;
  if (shaderMsg.apply && frameCopy && frameCopyW == frameW && frameCopyH == frameH && frameW > 0 &&
      (shaderMsg.filter > 0 || shaderMsg.gbaColors || shaderMsg.unlit) && frameRect.w > 0 && frameRect.h > 0) {
    const size_t need = (size_t)frameRect.w * frameRect.h;
    if (filteredCap < (int)need) {
      free(filteredPixels);
      filteredPixels = malloc(need * 4);
      filteredCap = filteredPixels ? (int)need : 0;
    }
    if (filteredPixels) {
      const pd_filter f = {shaderMsg.filter < 0 ? 0 : shaderMsg.filter > 4 ? 4 : shaderMsg.filter,
                           shaderMsg.grid < 0 ? 1 : shaderMsg.grid > 2 ? 2 : shaderMsg.grid,
                           shaderMsg.gbaColors, shaderMsg.unlit};
      pd_filter_render(filteredPixels, frameRect.w, frameRect.h, frameCopy, frameW, frameH, &f);
      if (!filterTexture || filterTexW != frameRect.w || filterTexH != frameRect.h) {
        if (filterTexture)
          SDL_DestroyTexture(filterTexture);
        filterTexture = SDL_CreateTexture(renderer, SDL_PIXELFORMAT_ARGB8888, SDL_TEXTUREACCESS_STREAMING,
                                          frameRect.w, frameRect.h);
        filterTexW = frameRect.w;
        filterTexH = frameRect.h;
        if (filterTexture) {
          SDL_SetTextureBlendMode(filterTexture, SDL_BLENDMODE_NONE);
          texture_nearest(filterTexture);
        }
      }
      if (filterTexture && SDL_UpdateTexture(filterTexture, NULL, filteredPixels, frameRect.w * 4) == 0) {
        SDL_FRect dst = {(float)frameRect.x, (float)frameRect.y, (float)frameRect.w, (float)frameRect.h};
        SDL_RenderCopyF(renderer, filterTexture, NULL, &dst);
        filteredFrame = true;
      }
    }
  }
  if (screens_on())
    draw_screens();
  else if (!filteredFrame && frameTexture && frameW > 0) {
    SDL_Rect src = {0, 0, frameW, frameH};
    SDL_FRect dst = {(float)frameRect.x, (float)frameRect.y, (float)frameRect.w, (float)frameRect.h};
    SDL_RenderCopyF(renderer, frameTexture, &src, &dst);
  }
  hudRoom = frameRect;
  if (hudRoom.y < statusH) {
    hudRoom.h -= statusH - hudRoom.y;
    hudRoom.y = statusH;
  }
  if (hudRoom.x < 0) {
    hudRoom.w += hudRoom.x;
    hudRoom.x = 0;
  }
  if (hudRoom.x + hudRoom.w > ow)
    hudRoom.w = ow - hudRoom.x;
  if (hudRoom.y + hudRoom.h > oh)
    hudRoom.h = oh - hudRoom.y;
  // The core's field HUD, from its own 256 x 192 picture: the frame's canvas is scaled to the window, and at a ZOOM step a
  // HUD blended into the canvas would be resampled with the picture. Drawn here it keeps the window's pixels at every step.
  if (hudActive && hudMsg.pixels && hudMsg.src_w > 0 && hudMsg.src_h > 0 && canvas_w() > 0 && canvas_h() > 0) {
    // With the status bar on, the game frame fills the width and can run past the bottom edge by a few pixels. The HUD is
    // not the game: its bottom row stays on the window's bottom edge (and its top just under the bar), so no part of it is
    // pushed out of the picture.
    SDL_Rect hudRect = frameRect;
    if (statusH) {
      hudRect.y = statusH;
      hudRect.h = oh - statusH;
    }
    hudPlace = hudRect;
    if (!hudTexture || hudTexW != hudMsg.src_w || hudTexH != hudMsg.src_h) {
      if (hudTexture)
        SDL_DestroyTexture(hudTexture);
      hudTexture = SDL_CreateTexture(renderer, SDL_PIXELFORMAT_ARGB8888, SDL_TEXTUREACCESS_STREAMING, hudMsg.src_w,
                                     hudMsg.src_h);
      hudTexW = hudMsg.src_w;
      hudTexH = hudMsg.src_h;
      if (hudTexture) {
        SDL_SetTextureBlendMode(hudTexture, SDL_BLENDMODE_BLEND);
        texture_nearest(hudTexture);
      }
    }
    if (hudTexture) {
      SDL_UpdateTexture(hudTexture, NULL, hudMsg.pixels, hudMsg.src_w * 4);
      const float sx = (float)hudRect.w / (float)canvas_w(), sy = (float)hudRect.h / (float)canvas_h();
      const float bx = (float)hudRect.x + hudMsg.x * sx, by = (float)hudRect.y + hudMsg.y * sy;
      const float bw = hudMsg.w * sx, bh = hudMsg.h * sy;
      // A box wider than the picture's shape (the DS core's EXPAND: the whole window) puts the quarters in its corners at
      // the picture's own shape, measured from the box's height, as the core's in-canvas blend does.
      const float fit = bh * hudMsg.src_w / hudMsg.src_h, aw = fit < bw - 0.5f ? fit : bw;
      // SMALL / NORMAL: each quarter of the picture at its own corner of the box, a quarter of the box's size, as the core's
      // in-canvas blend places it. Drawn from the picture's own pixels in one go, a quarter is as sharp here as at 2x.
      // A HUD drawn for another window (a resize since: stretched until the core's next one) or an older core's, whose
      // message has no px, is placed the old way.
      const SDL_Rect box = hudMsg.px > 0 ? hud_box(hudMsg.x, hudMsg.y, hudMsg.w, hudMsg.h) : (SDL_Rect){0};
      if (hudMsg.px > 0 && hudMsg.src_w == box.w / hudMsg.px && hudMsg.src_h == box.h / hudMsg.px) {
        // Drawn for this window: whole window pixels, the few left over (less than one HUD pixel) shared by both sides.
        SDL_Rect dst = {0, 0, hudMsg.src_w * hudMsg.px, hudMsg.src_h * hudMsg.px};
        dst.x = box.x + (box.w - dst.w) / 2;
        dst.y = box.y + (box.h - dst.h) / 2;
        SDL_RenderCopy(renderer, hudTexture, NULL, &dst);
        hudPlace = dst;
      } else if (hudMsg.pct >= 100 && aw >= bw) {
        SDL_FRect dst = {bx, by, bw, bh};
        SDL_RenderCopyF(renderer, hudTexture, NULL, &dst);
      } else {
        const float qw = aw * hudMsg.pct / 200.0f, qh = bh * hudMsg.pct / 200.0f;
        const float sw = (float)hudMsg.src_w / 2, sh = (float)hudMsg.src_h / 2;
        if (qw >= 1 && qh >= 1)
          for (int qy = 0; qy < 2; qy++)
            for (int qx = 0; qx < 2; qx++) {
              SDL_Rect src = {(int)(qx * sw), (int)(qy * sh), (int)sw, (int)sh};
              SDL_FRect dst = {qx ? bx + bw - qw : bx, qy ? by + bh - qh : by, qw, qh};
              SDL_RenderCopyF(renderer, hudTexture, &src, &dst);
            }
      }
    }
  }
  // The core's touch panel: its full 256 x 192 bottom screen, scaled once, here, to the panel's place in the output. Drawn
  // after the HUD, the game's bottom screen stays whole over it (large + small and picture in picture keep their corner).
  if (panelActive && panelMsg.pixels && frameW > 0 && frameH > 0) {
    if (!panelTexture || panelTexW != panelMsg.src_w || panelTexH != panelMsg.src_h) {
      if (panelTexture)
        SDL_DestroyTexture(panelTexture);
      panelTexture = SDL_CreateTexture(renderer, SDL_PIXELFORMAT_RGB888, SDL_TEXTUREACCESS_STREAMING,
                                        panelMsg.src_w, panelMsg.src_h);
      panelTexW = panelMsg.src_w;
      panelTexH = panelMsg.src_h;
      if (panelTexture) {
        SDL_SetTextureBlendMode(panelTexture, SDL_BLENDMODE_NONE);
        texture_nearest(panelTexture);
      }
    }
    if (panelTexture) {
      SDL_UpdateTexture(panelTexture, NULL, panelMsg.pixels, panelMsg.src_w * 4);
      float sx = (float)frameRect.w / (float)frameW, sy = (float)frameRect.h / (float)frameH;
      SDL_FRect dst = {(float)frameRect.x + panelMsg.x * sx, (float)frameRect.y + panelMsg.y * sy,
                       panelMsg.w * sx, panelMsg.h * sy};
      // The panel's frame, over the HUD too: it sits outside the core's 256 x 192 picture, so in picture in picture the
      // HUD's bottom-right buttons would otherwise print over the frame beside the panel. The frame is drawn round the
      // picture first and the picture covers its inside. The core leaves the frame to this host when it draws the
      // native panel.
      float ring = dst.w * 5.0f / 256.0f;
      if (ring < 2.0f)
        ring = 2.0f;
      SDL_FRect outer = {dst.x - ring, dst.y - ring, dst.w + 2 * ring, dst.h + 2 * ring};
      SDL_SetRenderDrawColor(renderer, 0x30, 0x38, 0x40, 255);
      SDL_RenderFillRectF(renderer, &outer);
      SDL_FRect inner = {dst.x - ring * 0.6f, dst.y - ring * 0.6f, dst.w + 1.2f * ring, dst.h + 1.2f * ring};
      SDL_SetRenderDrawColor(renderer, 0xF8, 0xF8, 0xF8, 255);
      SDL_RenderFillRectF(renderer, &inner);
      SDL_RenderCopyF(renderer, panelTexture, NULL, &dst);
    }
  }
  render_lcd();
  if (statusScale)
    status_present(&frameRect, statusScale, 0);
  // The core's companion window, after the LCD mask (which is the game's look, not the window's): its own picture over the
  // dimmed game, at the window's pixels.
  if (compActive && compMsg.pixels) {
    if (!compTexture || compTexW != compMsg.src_w || compTexH != compMsg.src_h) {
      if (compTexture)
        SDL_DestroyTexture(compTexture);
      compTexture = SDL_CreateTexture(renderer, SDL_PIXELFORMAT_ARGB8888, SDL_TEXTUREACCESS_STREAMING, compMsg.src_w,
                                      compMsg.src_h);
      compTexW = compMsg.src_w;
      compTexH = compMsg.src_h;
      if (compTexture) {
        SDL_SetTextureBlendMode(compTexture, SDL_BLENDMODE_BLEND); // its corners are see-through
        texture_nearest(compTexture);
      }
    }
    if (compTexture) {
      SDL_UpdateTexture(compTexture, NULL, compMsg.pixels, compMsg.src_w * 4);
      SDL_Rect dst;
      const int k = pd_companion_place(ow, oh, compMsg.src_w, compMsg.src_h, &dst.x, &dst.y, &dst.w, &dst.h);
      // The app's window shadow: black at 35%, three of its pixels down, under the rounded corners (inset by them).
      SDL_SetRenderDrawBlendMode(renderer, SDL_BLENDMODE_BLEND);
      SDL_SetRenderDrawColor(renderer, 0, 0, 0, 89);
      SDL_Rect shadow[2] = {{dst.x + 2 * k, dst.y + 3 * k, dst.w - 4 * k, dst.h}, {dst.x, dst.y + 5 * k, dst.w, dst.h - 4 * k}};
      SDL_RenderFillRects(renderer, shadow, 2);
      SDL_SetRenderDrawColor(renderer, 0, 0, 0, 255);
      SDL_SetRenderDrawBlendMode(renderer, SDL_BLENDMODE_NONE);
      SDL_RenderCopy(renderer, compTexture, NULL, &dst);
      companion_close_key(ow, dst, k);
    }
  }
  bool any = false;
  overlay_begin();
#ifdef POCKET_PC_GAMES
  if (pcOpen && !menu) {
    pc_companion_draw(&overlay);
    overlay_notice();
    overlay_draw(true);
    uint64_t t0 = SDL_GetPerformanceCounter();
    present_second();
    screens_show();
    presentMs += (double)(SDL_GetPerformanceCounter() - t0) * 1000.0 / SDL_GetPerformanceFrequency();
    return;
  }
#endif
  if (menu) {
    pd_menu_draw((struct pd_menu *)menu, &overlay);
    any = true;
  } else if (quickOpen) {
    quick_menu_draw();
    any = true;
  }
  any |= overlay_notice();
  if (any)
    overlay_draw(false);
  if (!menu)
    present_focus_strip(ow, oh);
  uint64_t t = SDL_GetPerformanceCounter();
  present_second();
  screens_show();
  presentMs += (double)(SDL_GetPerformanceCounter() - t) * 1000.0 / SDL_GetPerformanceFrequency();
}
/* ---- the two screens: windows of their own, or the halves of one (splitMode) ---- */
static SDL_Rect split_half(int second) { // where a screen's picture goes in the window
  const bool isFar = dual_active() && (second != 0) != hostSet.swapScreens;
  return (SDL_Rect){isFar && splitMode == SPLIT_RIGHT ? splitW : 0, isFar && splitMode == SPLIT_BELOW ? splitH : 0, splitW, splitH};
}
static void split_game(void) { // what's drawn next is the game's screen
  if (splitMode && splitTex[0])
    SDL_SetRenderTarget(renderer, splitTex[0]);
}
static void split_second(void) {
  if (splitMode && splitTex[1])
    SDL_SetRenderTarget(renderer, splitTex[1]);
}
static void split_fit(void) { // the halves follow the window's size
  if (!splitMode)
    return;
  int ow = 0, oh = 0;
  SDL_SetRenderTarget(physRen[0], NULL);
  SDL_GetRendererOutputSize(physRen[0], &ow, &oh);
  const int w = splitMode == SPLIT_RIGHT ? ow / 2 : ow, h = splitMode == SPLIT_BELOW ? oh / 2 : oh;
  if (w > 0 && h > 0 && (w != splitW || h != splitH || !splitTex[0] || !splitTex[1])) {
    for (int i = 0; i < 2; i++) {
      if (splitTex[i])
        SDL_DestroyTexture(splitTex[i]);
      splitTex[i] = SDL_CreateTexture(physRen[0], SDL_PIXELFORMAT_ARGB8888, SDL_TEXTUREACCESS_TARGET, w, h);
      if (!splitTex[i]) {
        fprintf(stderr, "Two screens in one window: %s\n", SDL_GetError());
        splitMode = SPLIT_NONE;
        hasDualScreen = false;
        splitW = splitH = 0;
        return;
      }
      SDL_SetTextureBlendMode(splitTex[i], SDL_BLENDMODE_NONE);
      texture_nearest(splitTex[i]);
      SDL_SetRenderTarget(physRen[0], splitTex[i]);
      SDL_SetRenderDrawColor(physRen[0], 0, 0, 0, 255);
      SDL_RenderClear(physRen[0]);
    }
    splitW = w, splitH = h;
    outputChanged = secForced = true;
  }
  split_game();
}
static void split_draw(void) { // both halves on the window
  SDL_SetRenderTarget(physRen[0], NULL);
  SDL_SetRenderDrawColor(physRen[0], 0, 0, 0, 255);
  SDL_RenderClear(physRen[0]);
  for (int i = 0; i < (dual_active() ? 2 : 1); i++) {
    const SDL_Rect at = split_half(i);
    SDL_RenderCopy(physRen[0], splitTex[i], NULL, &at);
  }
}
static void screens_show(void) { // the game's screen is drawn (with one window, both are)
  if (!splitMode) {
    screen_present(renderer);
    return;
  }
  split_draw();
  SDL_RenderPresent(physRen[0]);
  split_fit();
}
static void second_show(void) { // the second screen is drawn
  if (splitMode)
    split_game();
  else
    screen_present(secRenderer);
}
static void screen_present(SDL_Renderer *r) {
  SDL_RenderPresent(r);
  if (panelSurface && r == physRen[1])
    second_panel_show(panelSurface->pixels, panelSurface->pitch / 4);
}
static void second_size(int *w, int *h) {
  *w = 640, *h = 480;
  if (splitMode)
    *w = splitW, *h = splitH;
  else if (secRenderer)
    SDL_GetRendererOutputSize(secRenderer, w, h);
}
static bool capture_renderer(SDL_Renderer *ren, const char *path) {
  if (!ren || !path)
    return false;
  int w = W, h = H;
  SDL_GetRendererOutputSize(ren, &w, &h);
  uint32_t *px = malloc((size_t)w * h * 4);
  bool ok = px && SDL_RenderReadPixels(ren, NULL, SDL_PIXELFORMAT_ARGB8888, px, w * 4) == 0;
  for (int i = 0; ok && i < w * h; i++)
    px[i] &= 0xFFFFFF;
  ok = ok && pd_png_write(path, w, h, px);
  free(px);
  return ok;
}
static bool capture(const char *path) { return capture_renderer(renderer, path); }
/* A test's last pictures: --shot and --shot2 are the two windows; with one window across both screens --shot is the whole
 * window and --shot2 the second screen. */
static bool capture_screens(const char *shot) {
  bool ok = true;
  if (splitMode) {
    if (shot) {
      split_draw();
      ok = capture_renderer(physRen[0], shot);
    }
    if (shot2Path && dual_active()) {
      split_second();
      ok &= capture_renderer(physRen[0], shot2Path);
    }
    split_game();
    return ok;
  }
  if (shot)
    ok = capture_renderer(shot2Path && dual_active() ? physRen[0] : renderer, shot);
  if (shot2Path && dual_active())
    ok &= capture_renderer(physRen[1], shot2Path);
  return ok;
}

/* ---- audio: the core's samples resampled to the device, a little faster or slower to keep its queue near 60 ms (100
 * on the Switch: AUDIO_QUEUE_SECONDS; the screen paces the game, not the sound card); fast-forward keeps every Nth
 * sample, so it plays sped up. ---- */
static double resamplePos;
static int16_t prevL, prevR;
static unsigned audioSkip, audioKeepEvery = 1;
// audioRealtime: PD_ENV_SET_AUDIO_REALTIME, the core sends real-speed sound under FF (STEADY's clip)
static bool muted;
static int soundKind, soundLeft, soundTotal;
static double soundPhase;
static void sound_request(int kind) {
  soundKind = kind == PD_SOUND_BEEP ? PD_SOUND_BEEP : PD_SOUND_CLICK;
  soundTotal = soundLeft = soundKind == PD_SOUND_BEEP ? OUT_RATE * 140 / 1000 : OUT_RATE * 12 / 1000;
  soundPhase = 0;
}
/* The device's buffer and how much sound is kept queued ahead of it. SDL fills a device buffer from the queue and pads what
 * the queue lacks with silence, so the queue must stay well over one buffer. The Switch's SDL plays through two audren
 * buffers of [AUDIO_DEVICE_SAMPLES]: at 512 (10.7 ms each) every game crackled there, Pokemon Red at full speed on one core
 * too (Discord, 1.7.1 and 1.7.2-beta.2, six players); 2048 makes each 42.7 ms. Not tried on a console yet. */
#ifdef PD_SWITCH
#define AUDIO_DEVICE_SAMPLES 2048
#define AUDIO_QUEUE_SECONDS 0.1
#else
#define AUDIO_DEVICE_SAMPLES 512
#define AUDIO_QUEUE_SECONDS 0.06
#endif
static void audio_open(void) {
  SDL_AudioSpec want = {0};
  want.freq = OUT_RATE;
  want.format = AUDIO_S16SYS;
  want.channels = 2;
  want.samples = AUDIO_DEVICE_SAMPLES;
  audio = SDL_OpenAudioDevice(NULL, 0, &want, NULL, 0);
  if (audio)
    SDL_PauseAudioDevice(audio, 0);
  else
    fprintf(stderr, "Audio unavailable: %s\n", SDL_GetError());
}
/* A handheld's ALSA device can go bad under the app (the screen turned off and on: "ALSA write failed
 * (unrecoverable)"), and SDL then closes it for good; it's reopened as soon as SDL says so, or within a second of it
 * no longer playing. */
static void audio_check(void) {
  static Uint32 next;
  bool stopped = audio && SDL_GetAudioDeviceStatus(audio) == SDL_AUDIO_STOPPED;
  if (!audioLost && !stopped)
    return;
  if (SDL_GetTicks() < next)
    return;
  next = SDL_GetTicks() + 1000;
  if (audio)
    SDL_CloseAudioDevice(audio);
  audio = 0;
  audio_open();
  audioLost = !audio;
  if (audio)
    fprintf(stderr, "Audio device reopened\n");
}
#ifdef POCKET_TEST_AUDIO
static unsigned long audioNonzero;
#endif
static int16_t lastOut[4096 * 2];
static size_t lastOutN;
static size_t audio_batch(const int16_t *in, size_t frames) {
  static int16_t out[4096 * 2];
  if (!audio || muted || hostSet.muted)
    return frames;
  const double gain = hostSet.volume / 100.0; // GAME VOLUME
  size_t n = 0;
  double step = srcRate * rateTrim / OUT_RATE;
  const bool room = SDL_GetQueuedAudioSize(audio) < OUT_RATE * 4 / 5; // never more than 200 ms behind
  for (size_t i = 0; i < frames; i++) {
    if (!audioRealtime && audioSkip++ % audioKeepEvery)
      continue;
    int16_t l = in[2 * i], r = in[2 * i + 1];
#ifdef POCKET_TEST_AUDIO
    audioNonzero += l || r;
#endif
    while (resamplePos < 1.0) {
      if (n == 4096) { // a batch longer than the buffer: send what's made and go on (never skip ahead in the input)
        if (room)
          SDL_QueueAudio(audio, out, (Uint32)(n * 4));
        n = 0;
      }
      out[2 * n] = (int16_t)((prevL + (l - prevL) * resamplePos) * gain);
      out[2 * n + 1] = (int16_t)((prevR + (r - prevR) * resamplePos) * gain);
      n++;
      resamplePos += step;
    }
    resamplePos -= 1.0;
    prevL = l;
    prevR = r;
  }
  if (n && room) {
    SDL_QueueAudio(audio, out, (Uint32)(n * 4));
    if (n <= sizeof lastOut / sizeof lastOut[0] / 2) {
      memcpy(lastOut, out, n * 2 * sizeof lastOut[0]);
      lastOutN = n;
    }
  }
  // CLICK SOUND / LOW HP BEEP: a short square tone after the game's own batch, at the same volume.
  if (soundLeft > 0 && room) {
    int16_t snd[2048 * 2];
    int m = 0;
    const double step = (soundKind == PD_SOUND_BEEP ? 880.0 : 1600.0) / OUT_RATE;
    while (soundLeft > 0 && m < 2048) {
      soundPhase += step;
      if (soundPhase >= 1.0)
        soundPhase -= 1.0;
      const double env = (double)soundLeft / (soundTotal > 0 ? soundTotal : 1);
      const int16_t v = (int16_t)((soundPhase < 0.5 ? 1 : -1) * env * 4200 * gain);
      snd[2 * m] = v;
      snd[2 * m + 1] = v;
      --soundLeft;
      m++;
    }
    if (m)
      SDL_QueueAudio(audio, snd, (Uint32)(m * 4));
  }
  return frames;
}
// A slow GAME SPEED turn runs no emulated frame: its sound plays again so the audio keeps up with the slower picture.
static void audio_repeat_last(void) {
  if (!audio || muted || hostSet.muted || !lastOutN)
    return;
  if (SDL_GetQueuedAudioSize(audio) >= OUT_RATE * 4 / 5)
    return;
  SDL_QueueAudio(audio, lastOut, (Uint32)(lastOutN * 4));
}
static void audio_sample(int16_t l, int16_t r) {
  int16_t s[2] = {l, r};
  audio_batch(s, 1);
}
static void audio_trim(double gameHz, double paceHz) {
  double rate = paceHz > 0 && gameHz > 0 ? paceHz / gameHz : 1;
  if (audio) {
    double queued = SDL_GetQueuedAudioSize(audio) / 4.0, target = OUT_RATE * AUDIO_QUEUE_SECONDS;
    double d = (target - queued) / target;
    d = d > 1 ? 1 : d < -1 ? -1 : d;
    rate *= 1 - 0.005 * d; // short of the target: a little more output per input sample
  }
  rateTrim = rate;
}

/* ---- input to the core ---- */
static unsigned gameKeys; // this frame's joypad, in RETRO_DEVICE_ID_JOYPAD bits
static void input_poll(void) {}
/* The sticks, for the cores that want analog (Dolphin's GameCube pad): the controller's own, or the D-pad's direction
 * when only a keyboard is there, so the arrows walk too. */
static int16_t analog_state(unsigned index, unsigned id) {
  bool left = index == RETRO_DEVICE_INDEX_ANALOG_LEFT;
  bool right = index == RETRO_DEVICE_INDEX_ANALOG_RIGHT;
  if ((!left && !right) || (id != RETRO_DEVICE_ID_ANALOG_X && id != RETRO_DEVICE_ID_ANALOG_Y))
    return 0; // not a stick: the triggers are the pad's own buttons
  if (right && getenv("POCKET_RSTICK")) {
    // POCKET_RSTICK="TICK:X:Y[:HOLD],...": the right stick pushed to X / Y (-32767 .. 32767) from that tick for HOLD
    // ticks (30), for tests (a headless run has no controller); the same tick numbering as POCKET_KEYS.
    char buf[256], *save = NULL;
    snprintf(buf, sizeof buf, "%s", getenv("POCKET_RSTICK"));
    for (char *t = strtok_r(buf, ",", &save); t; t = strtok_r(NULL, ",", &save)) {
      unsigned at, hold = 30;
      int x, y;
      if (sscanf(t, "%u:%d:%d:%u", &at, &x, &y, &hold) >= 3 && tick >= at && tick < at + hold)
        return (int16_t)(id == RETRO_DEVICE_ID_ANALOG_X ? x : y);
    }
  }
  if (controller) {
    SDL_GameControllerAxis a = id != RETRO_DEVICE_ID_ANALOG_X
                                   ? (right ? SDL_CONTROLLER_AXIS_RIGHTY : SDL_CONTROLLER_AXIS_LEFTY)
                                   : (right ? SDL_CONTROLLER_AXIS_RIGHTX : SDL_CONTROLLER_AXIS_LEFTX);
    int v = SDL_GameControllerGetAxis(controller, a);
    if (v > 6000 || v < -6000)
      return (int16_t)v;
  }
  if (!left)
    return 0;
  if (id == RETRO_DEVICE_ID_ANALOG_X)
    return (gameKeys & (1u << RETRO_DEVICE_ID_JOYPAD_RIGHT))   ? 0x7fff
           : (gameKeys & (1u << RETRO_DEVICE_ID_JOYPAD_LEFT)) ? -0x7fff
                                                              : 0;
  if (id == RETRO_DEVICE_ID_ANALOG_Y)
    return (gameKeys & (1u << RETRO_DEVICE_ID_JOYPAD_DOWN)) ? 0x7fff
           : (gameKeys & (1u << RETRO_DEVICE_ID_JOYPAD_UP)) ? -0x7fff
                                                            : 0;
  return 0;
}
static int16_t input_state(unsigned port, unsigned device, unsigned index, unsigned id) {
  if (port) {
    // LINK PLAY on one keyboard: player 2 has WASD, K / L, U / I and O / P;
    // player 3 the numpad (8 / 5 / 4 / 6, 0 / ., Enter / +, 7 / 9); player 4 T / G / H / J, B / N, , / ., [ / ].
    struct link_key { SDL_Scancode key; unsigned id; };
    static const struct link_key p2[] = {
        {SDL_SCANCODE_K, RETRO_DEVICE_ID_JOYPAD_A},       {SDL_SCANCODE_L, RETRO_DEVICE_ID_JOYPAD_B},
        {SDL_SCANCODE_P, RETRO_DEVICE_ID_JOYPAD_SELECT},  {SDL_SCANCODE_O, RETRO_DEVICE_ID_JOYPAD_START},
        {SDL_SCANCODE_D, RETRO_DEVICE_ID_JOYPAD_RIGHT},   {SDL_SCANCODE_A, RETRO_DEVICE_ID_JOYPAD_LEFT},
        {SDL_SCANCODE_W, RETRO_DEVICE_ID_JOYPAD_UP},      {SDL_SCANCODE_S, RETRO_DEVICE_ID_JOYPAD_DOWN},
        {SDL_SCANCODE_I, RETRO_DEVICE_ID_JOYPAD_R},       {SDL_SCANCODE_U, RETRO_DEVICE_ID_JOYPAD_L},
    }, p3[] = {
        {SDL_SCANCODE_KP_0, RETRO_DEVICE_ID_JOYPAD_A},       {SDL_SCANCODE_KP_PERIOD, RETRO_DEVICE_ID_JOYPAD_B},
        {SDL_SCANCODE_KP_PLUS, RETRO_DEVICE_ID_JOYPAD_SELECT}, {SDL_SCANCODE_KP_ENTER, RETRO_DEVICE_ID_JOYPAD_START},
        {SDL_SCANCODE_KP_6, RETRO_DEVICE_ID_JOYPAD_RIGHT},   {SDL_SCANCODE_KP_4, RETRO_DEVICE_ID_JOYPAD_LEFT},
        {SDL_SCANCODE_KP_8, RETRO_DEVICE_ID_JOYPAD_UP},      {SDL_SCANCODE_KP_5, RETRO_DEVICE_ID_JOYPAD_DOWN},
        {SDL_SCANCODE_KP_9, RETRO_DEVICE_ID_JOYPAD_R},       {SDL_SCANCODE_KP_7, RETRO_DEVICE_ID_JOYPAD_L},
    }, p4[] = {
        {SDL_SCANCODE_B, RETRO_DEVICE_ID_JOYPAD_A},       {SDL_SCANCODE_N, RETRO_DEVICE_ID_JOYPAD_B},
        {SDL_SCANCODE_COMMA, RETRO_DEVICE_ID_JOYPAD_SELECT}, {SDL_SCANCODE_PERIOD, RETRO_DEVICE_ID_JOYPAD_START},
        {SDL_SCANCODE_J, RETRO_DEVICE_ID_JOYPAD_RIGHT},   {SDL_SCANCODE_H, RETRO_DEVICE_ID_JOYPAD_LEFT},
        {SDL_SCANCODE_T, RETRO_DEVICE_ID_JOYPAD_UP},      {SDL_SCANCODE_G, RETRO_DEVICE_ID_JOYPAD_DOWN},
        {SDL_SCANCODE_RIGHTBRACKET, RETRO_DEVICE_ID_JOYPAD_R}, {SDL_SCANCODE_LEFTBRACKET, RETRO_DEVICE_ID_JOYPAD_L},
    };
    const struct link_key *map = port == 1 ? p2 : port == 2 ? p3 : port == 3 ? p4 : NULL;
    if (linkPlayers >= 2 && port <= 3 && map && device == RETRO_DEVICE_JOYPAD) {
      const Uint8 *keys = SDL_GetKeyboardState(NULL);
      unsigned bits = 0;
      size_t count = port == 1 ? sizeof p2 / sizeof *p2 : port == 2 ? sizeof p3 / sizeof *p3 : sizeof p4 / sizeof *p4;
      for (size_t i = 0; i < count; i++)
        if (keys[map[i].key])
          bits |= 1u << map[i].id;
      return id == RETRO_DEVICE_ID_JOYPAD_MASK ? (int16_t)bits : (int16_t)((bits >> id) & 1);
    }
    return 0;
  }
  if (device == RETRO_DEVICE_ANALOG)
    return analog_state(index, id);
  if (device == RETRO_DEVICE_JOYPAD)
    return id == RETRO_DEVICE_ID_JOYPAD_MASK ? (int16_t)gameKeys : (int16_t)((gameKeys >> id) & 1);
  if (device == RETRO_DEVICE_POINTER)
    return id == RETRO_DEVICE_ID_POINTER_X         ? (int16_t)pointerX
           : id == RETRO_DEVICE_ID_POINTER_Y       ? (int16_t)pointerY
           : id == RETRO_DEVICE_ID_POINTER_PRESSED ? pointerDown
                                                   : 0;
  if (device == RETRO_DEVICE_MOUSE)
    return id == RETRO_DEVICE_ID_MOUSE_WHEELUP     ? (int16_t)(wheelSteps > 0 ? wheelSteps : 0)
           : id == RETRO_DEVICE_ID_MOUSE_WHEELDOWN ? (int16_t)(wheelSteps < 0 ? -wheelSteps : 0)
           : id == RETRO_DEVICE_ID_MOUSE_RIGHT
                 ? (int16_t)((mouseRightHeld || (SDL_GetMouseState(NULL, NULL) & SDL_BUTTON_RMASK)) != 0)
                 : 0;
  return 0;
}
static unsigned joypad(unsigned keys) {
  static const struct {
    int key;
    unsigned id;
  } map[] = {{A, RETRO_DEVICE_ID_JOYPAD_A},           {B, RETRO_DEVICE_ID_JOYPAD_B},
             {SELECT, RETRO_DEVICE_ID_JOYPAD_SELECT}, {START, RETRO_DEVICE_ID_JOYPAD_START},
             {RIGHT, RETRO_DEVICE_ID_JOYPAD_RIGHT},   {LEFT, RETRO_DEVICE_ID_JOYPAD_LEFT},
             {UP, RETRO_DEVICE_ID_JOYPAD_UP},         {DOWN, RETRO_DEVICE_ID_JOYPAD_DOWN},
             {R, RETRO_DEVICE_ID_JOYPAD_R},           {L, RETRO_DEVICE_ID_JOYPAD_L},
             {X, RETRO_DEVICE_ID_JOYPAD_X},           {Y, RETRO_DEVICE_ID_JOYPAD_Y},
             {L2, RETRO_DEVICE_ID_JOYPAD_L2},         {R2, RETRO_DEVICE_ID_JOYPAD_R2},
             {L3, RETRO_DEVICE_ID_JOYPAD_L3},         {R3, RETRO_DEVICE_ID_JOYPAD_R3}};
  unsigned bits = 0;
  for (size_t i = 0; i < sizeof map / sizeof map[0]; i++)
    if (keys & (1u << map[i].key))
      bits |= 1u << map[i].id;
  return bits;
}

/* ---- rewind: a state every few frames, kept as the newest whole state plus the differences back from it (zero runs
 * packed), within a memory budget (POCKET_REWIND_MB, default 32): about 20 s on a GBA game. A DS state is 20 MB, and
 * copying and diffing one every other frame cost more than the game did (HeartGold fell from 60 to 45 fps), so the
 * frames between two states follow what a state costs: never more than about a millisecond a frame. ---- */
#define REWIND_CAP 4096
static unsigned char *rewindNow, *rewindNext, *rewindTmp;
static size_t rewindSize, rewindBytes, rewindBudget;
static struct {
  unsigned char *d;
  size_t n;
} rewindRing[REWIND_CAP];
static int rewindHead, rewindCount, rewindTick;
static int rewindEvery = 2;   // frames between two states: grows with what one push costs
static double rewindCost;     // a push's cost, ms, averaged
static double rewindWindowMs; // this perf window's pushes, ms, for POCKET_PERF
static void rewind_clear(void) {
  for (int i = 0; i < rewindCount; i++)
    free(rewindRing[(rewindHead + i) % REWIND_CAP].d);
  rewindHead = rewindCount = 0;
  rewindBytes = 0;
  free(rewindNow);
  free(rewindNext);
  free(rewindTmp);
  rewindNow = rewindNext = rewindTmp = NULL;
  rewindSize = 0;
  rewindTick = 0;
  rewindEvery = 2;
  rewindCost = 0;
}
// b back to a: (u32 equal bytes, u32 literal bytes, a's bytes there)... Whole 8-byte words while they match or differ,
// so a 20 MB state is compared a word at a time; the literal bytes are the older state's, copied straight into place.
static size_t delta_pack(const unsigned char *a, const unsigned char *b, size_t n, unsigned char *out) {
  size_t o = 0, i = 0;
  while (i < n) {
    size_t z = i;
    while (z + 8 <= n) {
      uint64_t x, y;
      memcpy(&x, a + z, 8);
      memcpy(&y, b + z, 8);
      if (x != y)
        break;
      z += 8;
    }
    while (z < n && a[z] == b[z]) // the last few bytes of a state whose size isn't a multiple of 8
      z++;
    size_t lit = z;
    while (lit + 8 <= n) {
      uint64_t x, y;
      memcpy(&x, a + lit, 8);
      memcpy(&y, b + lit, 8);
      if (x == y)
        break;
      lit += 8;
    }
    while (lit < n && a[lit] != b[lit])
      lit++;
    uint32_t zeros = (uint32_t)(z - i), count = (uint32_t)(lit - z);
    memcpy(out + o, &zeros, 4);
    memcpy(out + o + 4, &count, 4);
    o += 8;
    memcpy(out + o, a + z, count);
    o += count;
    i = lit;
  }
  return o;
}
static void delta_apply(unsigned char *s, const unsigned char *d, size_t dn) {
  size_t i = 0, o = 0;
  while (o + 8 <= dn) {
    uint32_t zeros, count;
    memcpy(&zeros, d + o, 4);
    memcpy(&count, d + o + 4, 4);
    o += 8;
    i += zeros;
    memcpy(s + i, d + o, count);
    i += count;
    o += count;
  }
}
static void rewind_push(void) {
  uint64_t start = SDL_GetPerformanceCounter();
  size_t size = core.serialize_size();
  if (!size)
    return;
  if (size != rewindSize) {
    rewind_clear();
    rewindNow = malloc(size);
    rewindNext = malloc(size);
    rewindTmp = malloc(size * 2 + 64); // the worst packing: 8 literal bytes and their 8-byte header
    if (!rewindNow || !rewindNext || !rewindTmp || !core.serialize(rewindNow, size)) {
      rewind_clear();
      return;
    }
    rewindSize = size;
    return;
  }
  if (!rewindNext || !core.serialize(rewindNext, size))
    return;
  size_t dn = delta_pack(rewindNow, rewindNext, size, rewindTmp);
  unsigned char *d = malloc(dn);
  if (d) {
    memcpy(d, rewindTmp, dn);
    while (rewindCount && (rewindCount == REWIND_CAP || rewindBytes + dn > rewindBudget)) {
      free(rewindRing[rewindHead].d);
      rewindBytes -= rewindRing[rewindHead].n;
      rewindHead = (rewindHead + 1) % REWIND_CAP;
      rewindCount--;
    }
    int at = (rewindHead + rewindCount++) % REWIND_CAP;
    rewindRing[at].d = d;
    rewindRing[at].n = dn;
    rewindBytes += dn;
    unsigned char *was = rewindNow; // the state just made is the one the next difference is from
    rewindNow = rewindNext;
    rewindNext = was;
  }
  double ms = (double)(SDL_GetPerformanceCounter() - start) * 1000.0 / SDL_GetPerformanceFrequency();
  rewindWindowMs += ms;
  rewindCost = rewindCost > 0 ? rewindCost * 0.75 + ms * 0.25 : ms;
  int every = (int)(rewindCost + 0.999); // a millisecond a frame at most
  rewindEvery = every < 2 ? 2 : every > 30 ? 30 : every;
}
// One state back: false when there's none left.
static bool rewind_pop(void) {
  if (!rewindCount || !rewindNow)
    return false;
  int at = (rewindHead + --rewindCount) % REWIND_CAP;
  delta_apply(rewindNow, rewindRing[at].d, rewindRing[at].n);
  rewindBytes -= rewindRing[at].n;
  free(rewindRing[at].d);
  return core.unserialize(rewindNow, rewindSize);
}

/* ---- pacing: the screen's refresh when it's the game's (58-62 Hz and presents wait for it), else the timer ---- */
static bool vsyncPaced;
static int screenHz;
/* Windows: the renderer's vsync follows the pacing while a game runs. Paced by the timer (a 120 / 165 Hz screen), presents
 * that still waited for the refresh fought the timer in fullscreen (D3D with independent flip / FreeSync): the picture and
 * the sound stuttered, windowed ran smooth (GitLab #8). The menus get it back when the game closes (pacing_end). */
static void pacing_vsync(bool on) {
#if defined(_WIN32) && SDL_VERSION_ATLEAST(2, 0, 18)
  SDL_Renderer *r = physRen[0] ? physRen[0] : renderer;
  if (r && !getenv("POCKET_NO_VSYNC"))
    SDL_RenderSetVSync(r, on ? 1 : 0);
#else
  (void)on;
#endif
}
static void pacing_start(double gameHz) {
  SDL_DisplayMode mode = {0};
  screenHz = SDL_GetCurrentDisplayMode(0, &mode) == 0 ? mode.refresh_rate : 0;
  pacing_vsync(true); // as created, so the check below reads what the renderer can do
  SDL_Renderer *r = physRen[0] ? physRen[0] : renderer;
  SDL_RendererInfo info;
  vsyncPaced = !getenv("POCKET_NO_VSYNC") && screenHz >= 58 && screenHz <= 62 &&
               r && SDL_GetRendererInfo(r, &info) == 0 && (info.flags & SDL_RENDERER_PRESENTVSYNC) && gameHz > 0;
  if (!vsyncPaced)
    pacing_vsync(false);
}
static void pacing_end(void) { pacing_vsync(true); }
// A refresh-paced loop whose presents don't wait (a driver ignoring vsync) goes back to the timer.
static void pacing_check(double frameMs) {
  static double sum;
  static int count;
  if (!vsyncPaced)
    return;
  sum += frameMs;
  if (++count < 120)
    return;
  if (sum / count < 12.0) {
    vsyncPaced = false;
    fprintf(stderr, "Presents don't wait for the refresh (%.1f ms apart): pacing by the timer\n", sum / count);
  }
  sum = 0;
  count = 0;
}
/* POCKET_PERF=1: every 5 s, how the frames went. On the Switch always for a DS game (its log is the testers' host log), with
 * how the DS game started (dsModeName): DS games ran slow there and the logs couldn't say why. */
static double emuMs;
static const char *dsModeName; // the Switch's DS start: "recompiler with fast memory" ..., null elsewhere
static void perf_frame(uint64_t start, double hz) {
  static int env = -1, n, late;
  static long frames;
  static double sum, worst, presents, emus;
  static uint64_t windowStart;
  if (env < 0)
    env = getenv("POCKET_PERF") != NULL;
#ifdef PD_SWITCH
  const bool on = env || coreIsDs;
#else
  const bool on = env;
#endif
  if (!on && !pd_test_run_active())
    return;
  uint64_t end = SDL_GetPerformanceCounter(), f = SDL_GetPerformanceFrequency();
  double work = (double)(end - start) * 1000.0 / f;
  pd_test_run_frame(emuMs, work); // a test run's timing.csv
  if (!on) {
    presentMs = emuMs = 0;
    return;
  }
  if (!windowStart)
    windowStart = end;
  n++;
  frames += ffSpeedNow;
  sum += work;
  presents += presentMs;
  emus += emuMs;
  presentMs = emuMs = 0;
  worst = work > worst ? work : worst;
  late += work > 1000.0 / hz;
  if (end - windowStart >= 5 * f) {
    const double secs = (double)(end - windowStart) / f;
    fprintf(stderr,
            "perf: %d frames in %.1f s (game %.1f fps%s), core %.2f ms, work %.2f ms avg (%.2f in present) / %.2f worst, "
            "%d late, screen %d Hz, %s, audio queued %u B%s%s\n",
            n, secs, frames / secs, ffNow ? ", FF" : "", emus / n, sum / n, presents / n, worst, late, screenHz,
            vsyncPaced ? "paced by the screen" : "paced by the timer", audio ? SDL_GetQueuedAudioSize(audio) : 0,
            coreIsDs && dsModeName ? ", DS " : "", coreIsDs && dsModeName ? dsModeName : "");
    if (rewindWindowMs > 0) {
      fprintf(stderr, "perf: rewind %.2f ms a frame (%d states, %.1f MB, one every %d frames)\n", rewindWindowMs / n,
              rewindCount, rewindBytes / 1048576.0, rewindEvery);
      rewindWindowMs = 0;
    }
    n = late = 0;
    frames = 0;
    sum = worst = presents = emus = 0;
    windowStart = end;
  }
}

/* ---- a game ---- */
static void panel_follow(void) {
  int ow = W, oh = H;
  SDL_GetRendererOutputSize(renderer, &ow, &oh);
  char v[32];
  const char *fixed = panel_preset(hostSet.panel); // the PANEL preset: the screen the core lays out for
  if (fixed)
    snprintf(v, sizeof v, "%s", fixed);
  else
    snprintf(v, sizeof v, "%dx%d", ow, oh);
  snprintf(windowValue, sizeof windowValue, "%dx%d", ow, oh);
  // Heart and Soul Legends: its map is ringed by the sea, so EXPAND's margins would show that water at the
  // screen's edges. Tell the core the panel is the GBA's own 4:3 and the host letterboxes it (black bars).
  if (wideOffRom) {
    snprintf(v, sizeof v, "%dx%d", 240, 160);
    snprintf(windowValue, sizeof windowValue, "%dx%d", 240, 160);
  }
  if (strcmp(v, panelValue)) {
    snprintf(panelValue, sizeof panelValue, "%s", v);
    optionsChanged = true;
  }
}
static bool state_file(const char *ss, bool save) {
#ifdef POCKET_PC_GAMES
  // A PC game's state is the whole Ruby heap (512 MB): compressed, and taken that big (pc_state.c).
  const bool big = pcGame;
#else
  const bool big = false;
#endif
  if (save) {
    size_t n = core.serialize_size();
    void *d = n ? malloc(n) : NULL;
    Uint64 t0 = SDL_GetPerformanceCounter();
    bool ok = d && core.serialize(d, n);
    Uint64 t1 = SDL_GetPerformanceCounter();
#ifdef POCKET_PC_GAMES
    if (big)
      ok = ok && pc_state_write(ss, d, n);
    else
#endif
      ok = ok && write_file(ss, d, n, false);
    free(d);
    if (big) {
      double f = (double)SDL_GetPerformanceFrequency() / 1000.0;
      struct stat st;
      fprintf(stderr, "state: saved %zu MB in %.0f ms (core %.0f ms), file %lld MB\n", n >> 20,
              (double)(SDL_GetPerformanceCounter() - t0) / f, (double)(t1 - t0) / f,
              stat(ss, &st) == 0 ? (long long)st.st_size >> 20 : -1LL);
    }
#ifdef PD_RETROACHIEVEMENTS
    if (ok)
      pd_ra_save_progress(ss);
#endif
    return ok;
  }
  Uint64 t0 = SDL_GetPerformanceCounter();
  size_t n;
  unsigned char *d;
#ifdef POCKET_PC_GAMES
  if (big)
    d = pc_state_read(ss, &n, (size_t)1 << 30);
  else
#endif
    d = read_file(ss, &n, 512u << 20); // a GameCube state runs past 64 MB
  Uint64 t1 = SDL_GetPerformanceCounter();
  bool ok = d && core.unserialize(d, n);
  free(d);
  if (big) {
    double f = (double)SDL_GetPerformanceFrequency() / 1000.0;
    fprintf(stderr, "state: loaded %zu MB in %.0f ms (read %.0f ms)%s\n", n >> 20,
            (double)(SDL_GetPerformanceCounter() - t0) / f, (double)(t1 - t0) / f, ok ? "" : ", failed");
  }
  if (ok) {
    rewind_clear(); // its differences lead back from another history
#ifdef PD_RETROACHIEVEMENTS
    pd_ra_load_progress(ss);
#endif
  }
  return ok;
}
/* UNDO SAVE / UNDO LOAD, for the game that's open: the state SAVE STATE wrote over (<state>.undo), and where the game
 * was before the last LOAD STATE (<state>.before), each with its achievements' progress (.ra). A PC game's state is too
 * big to write twice. */
static bool undoSave, undoLoad;
static time_t undoSaved; // the state as SAVE STATE left it: saved over since (the STATES tab), it isn't ours to undo
static time_t state_time(const char *ss) {
  struct stat st;
  return stat(ss, &st) == 0 ? st.st_mtime : 0;
}
static void state_path(char *out, size_t cap, const char *ss, const char *suffix) {
  if (snprintf(out, cap, "%s%s", ss, suffix) >= (int)cap)
    out[0] = 0; // cut short, it would be another file's name
}
// A state and its achievements' progress to another name, over what was there.
static bool state_move(const char *from, const char *to) {
  char a[PATH_MAX * 2 + 24], b[PATH_MAX * 2 + 24];
  if (pd_rename(from, to) != 0)
    return false;
  state_path(a, sizeof a, from, ".ra");
  state_path(b, sizeof b, to, ".ra");
  if (*a && *b) {
    if (exists(a))
      pd_rename(a, b);
    else
      unlink(b); // the other state's progress isn't this one's
  }
  return true;
}
static void state_undo_clear(const char *ss) {
  static const char *const left[] = {".undo", ".undo.ra", ".before", ".before.ra"};
  char file[PATH_MAX * 2 + 16];
  for (size_t i = 0; i < sizeof left / sizeof *left; i++) {
    state_path(file, sizeof file, ss, left[i]);
    if (*file)
      unlink(file);
  }
  undoSave = undoLoad = false;
}
static bool state_undoable(void) {
#ifdef POCKET_PC_GAMES
  return !pcGame;
#else
  return true;
#endif
}
static const char *state_save(const char *ss) {
  char fresh[PATH_MAX * 2 + 16], undo[PATH_MAX * 2 + 16];
  state_path(fresh, sizeof fresh, ss, ".new");
  state_path(undo, sizeof undo, ss, ".undo");
  if (!state_undoable() || !exists(ss) || !*fresh || !*undo)
    return state_file(ss, true) ? "State saved" : "State save failed";
  // Written beside the old one first: a save that fails leaves the state and its UNDO SAVE as they were.
  if (!state_file(fresh, true))
    return "State save failed";
  undoSave = state_move(ss, undo);
  const bool ok = state_move(fresh, ss);
  undoSaved = state_time(ss);
  return ok ? "State saved" : "State save failed";
}
static const char *state_load(const char *ss) {
  if (!exists(ss))
    return "No state saved yet";
  char before[PATH_MAX * 2 + 16];
  state_path(before, sizeof before, ss, ".before");
  undoLoad = state_undoable() && *before && state_file(before, true);
  if (state_file(ss, false))
    return "State loaded";
  if (undoLoad)
    state_file(before, false); // half a state loaded is no place to play on from
  undoLoad = false;
  return "State load failed";
}
static const char *state_undo_save(const char *ss) {
  char undo[PATH_MAX * 2 + 16];
  state_path(undo, sizeof undo, ss, ".undo");
  undoSave = false;
  return *undo && exists(undo) && state_time(ss) == undoSaved && state_move(undo, ss) ? "The state from before is back" : "Nothing to undo";
}
static const char *state_undo_load(const char *ss) {
  char before[PATH_MAX * 2 + 16];
  state_path(before, sizeof before, ss, ".before");
  undoLoad = false;
  return *before && exists(before) && state_file(before, false) ? "Back to before the load" : "Nothing to undo";
}
/* The .sav: the core's save memory, then its cartridge clock (RETRO_MEMORY_RTC: a Game Boy MBC3's, Crystal's) right
 * after it - mGBA's own layout, which the old host wrote too. NULL out: the size. */
static size_t save_image(unsigned char *out) {
  void *mem = core.get_memory_data(RETRO_MEMORY_SAVE_RAM), *rtc = core.get_memory_data(RETRO_MEMORY_RTC);
  size_t n = mem ? core.get_memory_size(RETRO_MEMORY_SAVE_RAM) : 0, rn = rtc ? core.get_memory_size(RETRO_MEMORY_RTC) : 0;
  if (out && n)
    memcpy(out, mem, n);
  if (out && n && rn)
    memcpy(out + n, rtc, rn);
  return n ? n + rn : 0;
}
// The file's bytes into the core: the save memory, and what follows it into the clock (a GBA .sav's 16-byte clock
// footer from mGBA finds no clock memory on armGBA, so a dead battery recorded there never comes back).
static void save_load(const unsigned char *d, size_t fn) {
  void *mem = core.get_memory_data(RETRO_MEMORY_SAVE_RAM), *rtc = core.get_memory_data(RETRO_MEMORY_RTC);
  size_t n = mem ? core.get_memory_size(RETRO_MEMORY_SAVE_RAM) : 0, rn = rtc ? core.get_memory_size(RETRO_MEMORY_RTC) : 0;
  if (!n)
    return;
  memcpy(mem, d, fn < n ? fn : n);
  if (rn && fn > n)
    memcpy(rtc, d + n, fn - n < rn ? fn - n : rn);
}
struct save_baseline {
  unsigned char *data;
  size_t size;
};
// A save shared with the firmware's emulators keeps what its file holds past the core's save memory, and no clock after
// it. Its clock is the emulators' file when they have one, or else ownClock.
static bool sharedSave;
static char ownClock[PATH_MAX * 2];
static unsigned char *sharedFile;
static size_t sharedFileSize;
static void shared_load(const char *sav) {
  void *rtc = core.get_memory_data(RETRO_MEMORY_RTC);
  size_t n = core.get_memory_size(RETRO_MEMORY_SAVE_RAM), rn = rtc ? core.get_memory_size(RETRO_MEMORY_RTC) : 0, cn;
  free(sharedFile);
  sharedFile = read_file(sav, &sharedFileSize, 64u << 20);
  if (sharedFile)
    save_load(sharedFile, sharedFileSize < n ? sharedFileSize : n);
  else
    sharedFileSize = 0;
  if (!rn || shared_clock_load(sav, rtc, rn, time(NULL)))
    return;
  unsigned char *clock = read_file(ownClock, &cn, 4096);
  if (clock)
    memcpy(rtc, clock, cn < rn ? cn : rn);
  else if (sharedFileSize >= n + rn) // mGBA's .sav has it behind the save
    memcpy(rtc, sharedFile + n, rn);
  free(clock);
}
static bool write_linked(const char *path, const void *d, size_t n, bool sync) {
  char real[PATH_MAX]; // a link's file, not the link
  return write_file(realpath(path, real) ? real : path, d, n, sync);
}
static bool shared_write(const char *sav, const unsigned char *now, size_t n, const struct save_baseline *copy, bool sync) {
  size_t mem = core.get_memory_size(RETRO_MEMORY_SAVE_RAM), rn = n - mem;
  bool ok = true;
  if (copy->size != n || memcmp(now, copy->data, mem)) {
    size_t size = mem > sharedFileSize ? mem : sharedFileSize;
    unsigned char *image = malloc(size);
    if (!image)
      return false;
    if (sharedFileSize)
      memcpy(image, sharedFile, sharedFileSize);
    memcpy(image, now, mem);
    ok = write_linked(sav, image, size, sync);
    free(image);
  }
  if (rn && (copy->size != n || memcmp(now + mem, copy->data + mem, rn))) {
    unsigned char clock[256];
    char path[PATH_MAX * 2];
    size_t size = rn <= sizeof clock ? shared_clock_image(sav, now + mem, rn, clock, path, sizeof path) : 0;
    ok = (!size || write_linked(path, clock, size, sync)) && write_file(ownClock, now + mem, rn, sync) && ok;
  }
  return ok;
}
static void sram_write(const char *sav, struct save_baseline *copy, bool sync) {
  static unsigned char *now;
  static size_t nowSize;
  size_t n = save_image(NULL);
  if (!n)
    return;
  if (n > nowSize) {
    free(now);
    now = malloc(n);
    nowSize = now ? n : 0;
    if (!now)
      return;
  }
  save_image(now);
  if (n == copy->size && !memcmp(now, copy->data, n))
    return;
  if (!(sharedSave ? shared_write(sav, now, n, copy, sync) : write_file(sav, now, n, sync))) {
    notice("Save write failed");
    return;
  }
  unsigned char *previous = copy->data;
  size_t previousSize = copy->size;
  copy->data = now;
  copy->size = n;
  now = previous;
  nowSize = previousSize;
}
// The settings the old host kept in DATA/settings.ini become the core's (SAVES/pokedaisy/settings.ini), once.
static void settings_migrate(void) {
  char from[PATH_MAX + 16], dir[PATH_MAX + 16], to[PATH_MAX + 32];
  snprintf(from, sizeof from, "%s/settings.ini", root);
  snprintf(dir, sizeof dir, "%s/pokedaisy", savesDir);
  snprintf(to, sizeof to, "%s/settings.ini", dir);
  size_t n;
  unsigned char *d = exists(to) ? NULL : read_file(from, &n, 1u << 20);
  if (!d)
    return;
  pd_mkdir(dir);
  if (write_file(to, d, n, false))
    fprintf(stderr, "Settings moved from %s to %s\n", from, to);
  free(d);
}
/* The optional second DS core a package can put beside the default one: the handheld's melonDS, whose EXPAND draws the
 * map past the screens. The plain pokedaisy_ds core stays the package's default (DSperate in the aarch64 packages). */
#define DS_CORE_MELON "pokedaisy_ds_melonds_libretro" PD_CORE_EXT
static const char *core_dir(void) {
  if (getenv("POCKET_CORE_DIR"))
    return getenv("POCKET_CORE_DIR");
#ifdef __APPLE__
  // PokeDaisy.app keeps its cores in Contents/Frameworks, beside Contents/MacOS (macos/package.sh); a build folder
  // keeps them beside the binary.
  static char frameworks[PATH_MAX + 16];
  struct stat st;
  snprintf(frameworks, sizeof frameworks, "%s/../Frameworks", exeDir);
  if (strstr(exeDir, ".app/Contents/MacOS") && !stat(frameworks, &st) && S_ISDIR(st.st_mode))
    return frameworks;
#endif
  return exeDir;
}
static void core_path(char *out, size_t size, const char *name) {
  snprintf(out, size, "%s/%s", core_dir(), name);
}
#define N3DS_CORE "pokedaisy_3ds_libretro" PD_CORE_EXT
static bool core_beside(const char *name) {
  char path[PATH_MAX * 2];
  core_path(path, sizeof path, name);
  return exists(path);
}
static const char *core_for(const char *path) {
  const char *ext = strrchr(path, '.');
#ifdef POCKET_STATIC_CORES
  // The linked-in cores only (static_cores.c): mGBA's plays .gba too, and the DS one is there with POCKET_STATIC_DS.
  if (ext && (!strcasecmp(ext, ".gba") || !strcasecmp(ext, ".gb") || !strcasecmp(ext, ".gbc")))
    return "pokedaisy_gbc_libretro" PD_CORE_EXT;
#ifdef POCKET_STATIC_DS
  if (ext && !strcasecmp(ext, ".nds"))
    return "pokedaisy_ds_libretro" PD_CORE_EXT;
#endif
  return NULL;
#endif
  if (ext && (!strcasecmp(ext, ".gba") || !strcasecmp(ext, ".gba2")))
    return "pokedaisy_gba_libretro" PD_CORE_EXT;
  if (ext && (!strcasecmp(ext, ".gb") || !strcasecmp(ext, ".gbc")))
    return "pokedaisy_gbc_libretro" PD_CORE_EXT;
  if (ext && !strcasecmp(ext, ".nds")) {
    // The chosen second core, or when only one DS core was packaged, whichever is there.
    const bool melon = core_beside(DS_CORE_MELON);
    if (melon && (hostSet.dsMelon || !core_beside("pokedaisy_ds_libretro" PD_CORE_EXT)))
      return DS_CORE_MELON;
    return "pokedaisy_ds_libretro" PD_CORE_EXT;
  }
#ifdef POCKET_PC_GAMES
  // A PC fan game (Pokemon Essentials on RPG Maker XP): its Game.ini / mkxp.json, or the game folder zipped as .mkxpz.
  const char *base = strrchr(path, '/');
  base = base ? base + 1 : path;
  if (!strcasecmp(base, "Game.ini") || !strcasecmp(base, "mkxp.json") || (ext && !strcasecmp(ext, ".mkxpz")))
    return "mkxp-z_libretro" PD_CORE_EXT;
#endif
  // 3DS games (Azahar's core, where it was packaged beside the host): a decrypted cart dump or a CXI.
  if (ext && (!strcasecmp(ext, ".3ds") || !strcasecmp(ext, ".cci") || !strcasecmp(ext, ".cxi")) && core_beside(N3DS_CORE))
    return N3DS_CORE;
  // GameCube discs (Dolphin): a plain dump, or one of Dolphin's compressed forms.
  if (ext && (!strcasecmp(ext, ".iso") || !strcasecmp(ext, ".gcm") || !strcasecmp(ext, ".ciso") || !strcasecmp(ext, ".rvz") ||
              !strcasecmp(ext, ".gcz") || !strcasecmp(ext, ".wbfs") || !strcasecmp(ext, ".wia") || !strcasecmp(ext, ".tgc")))
    return "dolphin_libretro" PD_CORE_EXT;
  return NULL;
}
/* The game list shows the main Pokemon games only (the firmware's folders hold every other game too), told by the cart's
 * header: a GBA game code of FireRed / LeafGreen / Emerald / Ruby / Sapphire (the hacks keep theirs) or a hack's own,
 * a Game Boy title of Red / Blue / Green / Yellow / Gold / Silver / Crystal and their hacks (not Pinball, the card
 * games or Puzzle Challenge), a DS game code of Diamond / Pearl / Platinum / HeartGold / SoulSilver / Black / White /
 * their sequels. */
static bool n3ds_pokemon(const char *path) {
  // The game's NCCH header: at the start of a CXI, else at the cart's first partition (NCSD: its offset at 0x120, in
  // 512-byte units). Its product code (CTR-P-EKJA) names X / Y, Omega Ruby / Alpha Sapphire, Sun / Moon and the Ultras;
  // the hacks keep their base game's.
  FILE *f = fopen(path, "rb");
  if (!f)
    return false;
  unsigned char h[0x200];
  long ncch = -1;
  if (fread(h, 1, sizeof h, f) == sizeof h) {
    if (!memcmp(h + 0x100, "NCCH", 4))
      ncch = 0;
    else if (!memcmp(h + 0x100, "NCSD", 4))
      ncch = (long)((unsigned)h[0x120] | (unsigned)h[0x121] << 8 | (unsigned)h[0x122] << 16 | (unsigned)h[0x123] << 24) * 0x200;
  }
  char code[11] = {0};
  bool ok = ncch >= 0 && !fseek(f, ncch + 0x150, SEEK_SET) && fread(code, 1, 10, f) == 10;
  fclose(f);
  if (!ok || memcmp(code, "CTR-P-", 6))
    return false;
  static const char *const codes[] = {"EKJ", "EK2", "ECR", "ECL", "BND", "BNE", "A2A", "A2B"};
  for (size_t i = 0; i < sizeof codes / sizeof *codes; i++)
    if (!memcmp(code + 6, codes[i], 3))
      return true;
  return false;
}
static bool pokemon_rom(const char *path, const char *name) {
  unsigned char h[0x150];
  size_t n = rom_head(path, h, sizeof h);
  const char *ext = strrchr(name, '.');
  if (!ext)
    return false;
  if (!strcasecmp(ext, ".gba")) {
    // Retail's first three letters (the fourth is the language); a hack's own code whole (Monomyth, Ultra Violet).
    static const char *const codes[] = {"BPR", "BPG", "BPE", "AXV", "AXP", "MONE", "PUVV"};
    for (size_t i = 0; n >= 0xB0 && i < sizeof codes / sizeof *codes; i++)
      if (!memcmp(h + 0xAC, codes[i], strlen(codes[i])))
        return true;
    return false;
  }
  if (!strcasecmp(ext, ".nds")) {
    // Retail's first three letters; a hack's own code whole (Boundless Black 2's IMWE: its builds weren't listed in a
    // firmware's folders).
    static const char *const codes[] = {"ADA", "APA", "CPU", "IPK", "IPG", "IRB", "IRA", "IRE", "IRD", "IMWE"};
    for (size_t i = 0; n >= 0x10 && i < sizeof codes / sizeof *codes; i++)
      if (!memcmp(h + 0x0C, codes[i], strlen(codes[i])))
        return true;
    return false;
  }
  if (!strcasecmp(ext, ".3ds") || !strcasecmp(ext, ".cci") || !strcasecmp(ext, ".cxi"))
    return n3ds_pokemon(path);
  if (!strcasecmp(ext, ".iso") || !strcasecmp(ext, ".gcm")) {
    // A GameCube disc: the DVD magic, then XD's / Colosseum's game code at the header's start. The compressed forms
    // (.ciso, .rvz, .gcz, ...) hold no readable header here: they are listed when their name says Pokemon.
    if (n < 0x20 || h[0x1C] != 0xC2 || h[0x1D] != 0x33 || h[0x1E] != 0x9F || h[0x1F] != 0x3D)
      return false;
    return !memcmp(h, "GXX", 3) || !memcmp(h, "GC6", 3);
  }
  if (!strcasecmp(ext, ".ciso") || !strcasecmp(ext, ".rvz") || !strcasecmp(ext, ".gcz") || !strcasecmp(ext, ".wbfs") ||
      !strcasecmp(ext, ".wia") || !strcasecmp(ext, ".tgc")) {
    const char *base = strrchr(path, '/');
#ifdef _WIN32
    const char *back = strrchr(path, '\\');
    if (back && (!base || back > base))
      base = back;
#endif
    base = base ? base + 1 : path;
    for (const char *p = base; *p; p++)
      if (!strncasecmp(p, "pokemon", 7))
        return true;
    return false;
  }
  if (n < 0x144)
    return false;
  char title[17] = {0};
  memcpy(title, h + 0x134, 16);
  static const char *const spinOffs[] = {"POKECARD", "POKEPINBALL", "POKEMON PC", "POKEMONPC", "POKEMON-CG", "POKEMON PINB"};
  for (size_t i = 0; i < sizeof spinOffs / sizeof *spinOffs; i++)
    if (!strncmp(title, spinOffs[i], strlen(spinOffs[i])))
      return false;
  return !strncmp(title, "POKE", 4) || !strncmp(title, "PM_", 3) || !strncmp(title, "PK", 2);
}
#ifdef POCKET_DSPERATE
extern int pd_ds_run(const char *, const char *, int, const char *, SDL_Renderer *, bool (*)(void));
static bool ds_running(void) { return running != 0; }
#endif
#ifdef PD_RETROACHIEVEMENTS
static int ra_console_for(const char *coreName, const char *path, const unsigned char *rom, size_t romSize) {
  if (strstr(coreName, "_gba_"))
    return RC_CONSOLE_GAMEBOY_ADVANCE;
  if (strstr(coreName, "_ds_"))
    return RC_CONSOLE_NINTENDO_DS;
  if (strstr(coreName, "_gbc_")) {
    unsigned char header = 0;
    if (rom && romSize > 0x143)
      header = rom[0x143];
    else {
      FILE *f = fopen(path, "rb");
      if (f) {
        if (fseek(f, 0x143, SEEK_SET) == 0) {
          int c = fgetc(f);
          if (c != EOF)
            header = (unsigned char)c;
        }
        fclose(f);
      }
    }
    return (header & 0x80) ? RC_CONSOLE_GAMEBOY_COLOR : RC_CONSOLE_GAMEBOY;
  }
  return 0;
}
/* RetroAchievements idle while any cheat is loaded (the app's rule: RaSession.kt's achievementsIdle). The GBA core
 * loads the ROM's own <save folder>/pokedaisy/cheats/<CRC32>.cheats while the companion's CHEATS switch is on
 * (settings.ini's cheats, libretro/pd_libretro.c's cheats_load / cheats_apply) and says whether an enabled set runs
 * (PD_ENV_SET_CHEATS_ACTIVE), which run_game takes every frame; the host itself sets Dolphin's XD widescreen code. A
 * core from before that command is looked at once a second through its files: a file whose sets are all switched off
 * still counts there. */
static uint32_t cheatRomCrc;
static bool cheatRomKnown;
static bool cheats_loaded_now(bool gcCode) {
  if (gcCode)
    return true;
  if (!cheatRomKnown)
    return false;
  char dir[PATH_MAX * 2], file[PATH_MAX * 2 + 32], ini[PATH_MAX * 2 + 32];
  struct stat st;
  if (!path_child(dir, sizeof dir, savesDir, "pokedaisy"))
    return false;
  snprintf(file, sizeof file, "%s/cheats/%08x.cheats", dir, (unsigned)cheatRomCrc);
  if (stat(file, &st) || st.st_size <= 0)
    return false;
  struct pd_settings set;
  pd_settings_defaults(&set);
  snprintf(ini, sizeof ini, "%s/settings.ini", dir);
  return pd_settings_load(&set, ini) && set.cheats;
}
#endif
// The host menu's rows, top to bottom (fast-forward is the FAST FORWARD hotkey's, held).
enum { M_RESUME, M_SAVE, M_LOAD, M_HOTKEYS, M_KEYBOARD, M_CONTROLLER, M_DOLPHIN, M_DSCORE, M_REWIND, M_FFSPEED,
       M_VOLUME, M_MUTE, M_LCD, M_FULLSCREEN, M_SINGLE_SCREEN, M_SWAP_SCREENS, M_SWAP, M_RETROACHIEVEMENTS, M_WEB, M_QUIT,
       M_UNDO_SAVE, M_UNDO_LOAD, // there once there is something to undo
       M_SETTINGS, // a core with the host's rows in its SETTINGS: the short menu's way there
       M_COUNT };
/* The menu's rows by place: every row, or, for a core that shows the host's rows in its own SETTINGS
 * (PD_ENV_FRONT_ROWS), RESUME / SAVE / LOAD / SETTINGS / QUIT and the pages its SETTINGS has no row for (CONTROLLER,
 * RETROACHIEVEMENTS). DOLPHIN CORE only shows for a GameCube game, DS CORE for a DS game with both DS cores beside it. */
static const int MENU_FULL[] = {M_RESUME, M_SAVE, M_LOAD, M_UNDO_SAVE, M_UNDO_LOAD, M_HOTKEYS, M_KEYBOARD, M_CONTROLLER,
                                M_DOLPHIN, M_DSCORE, M_REWIND, M_FFSPEED, M_VOLUME, M_MUTE, M_LCD, M_FULLSCREEN, M_SINGLE_SCREEN,
                                M_SWAP_SCREENS, M_SWAP, M_RETROACHIEVEMENTS,
                                M_WEB, M_QUIT};
static const int MENU_SHORT[] = {M_RESUME, M_SAVE, M_LOAD, M_UNDO_SAVE, M_UNDO_LOAD, M_SETTINGS, M_SINGLE_SCREEN,
                                 M_SWAP_SCREENS, M_CONTROLLER, M_DSCORE,
                                 M_RETROACHIEVEMENTS,
                                 M_QUIT};
// TIPS: one short tip a few seconds into a game, then the next one next time (host.ini's tip_next). Only the host's
// notices, never the game's: the core has its own tips on Android.
static const char *const hostTips[] = {
  "TIP  Press START + SELECT for the host menu.",
  "TIP  The companion's SETTINGS > HOTKEYS page sets your controls.",
  "TIP  RESUME GAMES in APP saves a state when you leave and loads it next time.",
  "TIP  SAVE STATE and LOAD STATE are on the HOTKEYS page.",
  "TIP  Hold the fast-forward hotkey to speed the game up.",
  "TIP  REWIND in FF / SPEED steps back through the game.",
  "TIP  TIPS can be turned off in the companion's APP group.",
};
static void host_tip(void) {
  const int n = (int)(sizeof hostTips / sizeof hostTips[0]);
  if (hostSet.tipNext < 0 || hostSet.tipNext >= n)
    hostSet.tipNext = 0;
  notice(hostTips[hostSet.tipNext]);
  messageUntil = SDL_GetTicks() + 3000; // a tip stays a little longer than an action's notice
  hostSet.tipNext = (hostSet.tipNext + 1) % n;
  host_save();
}
/* A line over the game list while it waits on something: a zipped game being unpacked (a DS one runs to 512 MB). */
static const char *libraryBusy;
static void library_present(struct pd_menu *page);
static void unpacking_notice(void) {
  SDL_PumpEvents();
  libraryBusy = "Unpacking the game...";
  library_present(NULL);
  libraryBusy = NULL;
}
static void lib_busy(const char *text) {
  SDL_PumpEvents();
  libraryBusy = text;
  library_present(NULL);
  libraryBusy = NULL;
}
#ifdef POCKET_CLOUD
/* CLOUD SYNC's waits and questions before a game starts, drawn over the game list (cloud_host.h). */
static bool key_page_pointer(int *px, int *py);
static int key_page_row(struct pd_menu *page, int px, int py);
static bool cloudOverList; // the game came from the list: there is one to draw over
static bool cloud_step(const char *busy) {
  events();
  if (cloudOverList) {
    libraryBusy = busy;
    library_present(NULL);
    libraryBusy = NULL;
  }
  return !running || down(B) || down(MENU);
}
static int cloud_ask(struct pd_menu *q) {
  libraryClick = false;
  for (;;) {
    events();
    repeat_directions();
    if (!running || !cloudOverList)
      return -1; // no list to ask over (a ROM from the command line): DECIDE LATER
    if (down(UP))
      pd_menu_move(q, -1);
    if (down(DOWN))
      pd_menu_move(q, 1);
    if (down(A))
      return q->selected;
    if (down(B) || down(MENU))
      return -1;
    int px = 0, py = 0;
    if (libraryClick && key_page_pointer(&px, &py)) {
      const int row = key_page_row(q, px, py);
      libraryClick = false;
      if (row >= 0)
        return row;
    }
    libraryClick = false;
    libraryWheel = 0;
    library_present(q);
    SDL_Delay(16);
  }
}
#endif
static bool shot_tick(int frame) {
  for (const char *t = getenv("POCKET_SHOTS"); t && *t; t = strchr(t, ',') ? strchr(t, ',') + 1 : NULL)
    if (atoi(t) == frame)
      return true;
  return false;
}
static void run_game(const char *path, int maxFrames, const char *shot, bool fromList) {
  audioRealtime = false; // a new core says it again
  wideOffRom = path && strstr(path, "hns-legends") != NULL;
  const char *romPath = path;
  char unzipped[PATH_MAX - 8]; // its name and .sav still fit sav below
  if (rom_zipped(path)) {
    if (!rom_unzip(path, root, saveFile ? NULL : savesDir, fromList ? unpacking_notice : NULL, unzipped,
                   sizeof unzipped)) {
      appError = 1;
      notice("Cannot read ROM");
      return;
    }
    path = unzipped;
  }
  (void)romPath;
  {
    const char *ext = path ? strrchr(path, '.') : NULL;
    linkPlayers = 0;
    if (ext && !strcasecmp(ext, ".gba2")) {
      FILE *f = fopen(path, "rb");
      char line[PATH_MAX];
      while (f && fgets(line, sizeof line, f)) {
        char *start = line + strspn(line, " \t");
        if (*start && *start != '#' && *start != '\n' && *start != '\r')
          linkPlayers++;
      }
      if (linkPlayers < 2) linkPlayers = 0;
      if (linkPlayers > 4) linkPlayers = 4;
      if (f)
        fclose(f);
    }
    if (linkPlayers)
      fprintf(stderr, "LINK PLAY: %d players\n", linkPlayers);
  }
#ifdef POCKET_DSPERATE
  const char *ext = strrchr(path, '.');
  if (ext && !strcasecmp(ext, ".nds")) {
    if (audio) {
      SDL_CloseAudioDevice(audio);
      audio = 0;
    }
    pd_bug_note_game(path, "dsperate");
    appError = pd_ds_run(path, root, maxFrames, shot, renderer, ds_running);
    // The DS backend owns its device while running; the GB / GBA games get theirs back.
    audio_open();
    audioLost = !audio;
    held = pressed = 0;
    return;
  }
#endif
  const char *coreName = core_for(path);
  pd_bug_note_game(path, coreName);
#if defined(PD_SWITCH) && defined(POCKET_STATIC_DS_FALLBACK)
  // A DS game: melonDS's recompiler with fast memory, without it, or the build without the recompiler, as the last
  // start went (switch_host.c's marker) or L held says.
  if (coreName && !strcmp(coreName, "pokedaisy_ds_libretro" PD_CORE_EXT)) {
    const enum pd_switch_ds_mode mode = pd_switch_ds_mode(root);
    dsModeName = mode == PD_DS_INTERPRETER ? "without the recompiler"
                 : mode == PD_DS_RECOMPILER ? "recompiler without fast memory" : "recompiler with fast memory";
    if (mode == PD_DS_INTERPRETER)
      coreName = "pokedaisy_ds_interp_libretro" PD_CORE_EXT;
    else if (mode == PD_DS_RECOMPILER)
      setenv("PK_NDS_NOFASTMEM", "1", 1);
    else if (!pd_test_run_active()) // a test run may ask for it itself
      unsetenv("PK_NDS_NOFASTMEM");
  }
#elif defined(POCKET_STATIC_DS_FALLBACK)
  // The Linux build of the same, for its test: POCKET_DS_INTERP=1 starts the build without the recompiler.
  if (coreName && !strcmp(coreName, "pokedaisy_ds_libretro" PD_CORE_EXT) && getenv("POCKET_DS_INTERP"))
    coreName = "pokedaisy_ds_interp_libretro" PD_CORE_EXT;
#endif
  char corePath[PATH_MAX * 2];
  core_path(corePath, sizeof corePath, coreName ? coreName : "");
  if (!coreName || !core_open(corePath)) {
    // The second DS core is optional, and needs a newer system library than the rest of the package: a firmware without
    // it still plays the game on the default DS core.
#ifndef POCKET_STATIC_CORES // linked-in cores have no second DS core (and GCC's -Wstring-compare sees none can match)
    if (coreName && !strcmp(coreName, DS_CORE_MELON)) {
      coreName = "pokedaisy_ds_libretro" PD_CORE_EXT;
      core_path(corePath, sizeof corePath, coreName);
      if (core_open(corePath))
        notice("melonDS won't start here: using DSperate");
    }
#endif
    if (!core.dl) {
      appError = 1;
      notice(coreName ? "Core missing: put it beside " PD_HOST_NAME : "Unsupported ROM");
      return;
    }
  }
  coreIsDolphin = !strcmp(coreName, "dolphin_libretro" PD_CORE_EXT);
  coreIsN3ds = !strcmp(coreName, N3DS_CORE);
  n3dsTextures = false;
  if (coreIsN3ds) {
    char azahar[PATH_MAX + 8];
    snprintf(azahar, sizeof azahar, "%s/Azahar", savesDir);
    const int textures = texture_pack_installed(azahar, n3ds_title_id(path), NULL);
    n3dsTextures = textures > 0;
    if (n3dsTextures)
      fprintf(stderr, "3DS: texture pack, %d textures\n", textures);
  }
  coreSaid[0] = 0;
  n3dsVulkan = false;
#ifdef POCKET_VULKAN
  // POCKET_N3DS_SOFTWARE=1: the software renderer (slow), to compare with.
  n3dsVulkan = coreIsN3ds && !getenv("POCKET_N3DS_SOFTWARE") && hwvk_load(core_dir());
#endif
  if (coreIsN3ds)
    fprintf(stderr, "3DS: %s\n", n3dsVulkan ? "Vulkan" : "software drawing");
  gc_detect_game(path);
  gcActiveAspect = hostSet.gcAspect;
  struct retro_system_info system = {0};
  core.get_system_info(&system);
  size_t romSize = 0;
  unsigned char *rom = system.need_fullpath ? NULL : read_file(path, &romSize, 64u << 20);
  const char *pathExt = strrchr(path, '.');
  bool pairFile = pathExt && !strcasecmp(pathExt, ".gba2");
  if (!system.need_fullpath && !pairFile && (!rom || romSize < 0x150)) {
    free(rom);
    dlclose(core.dl);
    appError = 1;
    notice("Cannot read ROM");
    return;
  }
  // The ROM's file name: its whole name with the extension, without the folder. A Windows path may use either slash
  // (a command line launch or a shortcut passes backslashes), and the save's name follows the ROM's.
  const char *name = strrchr(path, '/');
#ifdef _WIN32
  const char *back = strrchr(path, '\\');
  if (back && (!name || back > name))
    name = back;
#endif
  name = name ? name + 1 : path;
#ifdef POCKET_PC_GAMES
  // Every PC game is a Game.ini: its states and saves are named after its folder instead.
  char folderName[256];
  if (!strcasecmp(name, "Game.ini") || !strcasecmp(name, "mkxp.json")) {
    const char *end = name > path ? name - 1 : path, *start = end; // end: the '/' before the file name
    while (start > path && start[-1] != '/')
      start--;
    snprintf(folderName, sizeof folderName, "%.*s", (int)(end - start), start);
    name = *folderName ? folderName : "pc-game";
  }
#endif
  memset(&gameStatus, 0, sizeof gameStatus);
  gameStatus.money = -1;
#ifdef POCKET_DISCORD
  const int64_t openedAt = (int64_t)time(NULL);
#endif
  snprintf(statusFallbackTitle, sizeof statusFallbackTitle, "%s", name);
  char *statusDot = strrchr(statusFallbackTitle, '.');
  if (statusDot)
    *statusDot = 0;
  statusDrawnKey[0] = 0;
  char sav[PATH_MAX * 2], ss[PATH_MAX * 2], backups[PATH_MAX * 2];
  if (saveFile) {
    snprintf(sav, sizeof sav, "%s", saveFile);
    snprintf(backups, sizeof backups, "%s/backups", root);
  } else {
    // SAVE FOLDER on a drive that isn't there: no game rather than a blank one writing a new save elsewhere.
    char ownFolder[PATH_MAX];
    struct stat ownSt;
    if (pd_game_save_folder(savesDir, pd_base_name(path), ownFolder, sizeof ownFolder) &&
        (stat(ownFolder, &ownSt) || !S_ISDIR(ownSt.st_mode))) {
      free(rom);
      dlclose(core.dl);
      appError = 1;
      notice("This game's save folder isn't there; game not opened");
      return;
    }
    pd_save_path(savesDir, path, sav, sizeof sav);
    snprintf(backups, sizeof backups, "%s/pokedaisy-backups", savesDir);
  }
  char ownSave[PATH_MAX * 2], shared[PATH_MAX * 2];
  int share = saveFile || exists(sav) ? 0 : shared_save_path(romPath, name, shared, sizeof shared);
  char *folder = share > 0 ? strrchr(shared, '/') : NULL;
  if (folder) {
    *folder = 0;
    if (!exists(shared) && pd_mkdir(shared))
      share = -1;
    *folder = '/';
  }
  if (share < 0) {
    free(rom);
    dlclose(core.dl);
    appError = 1;
    notice("Shared save can't be used; game not opened");
    return;
  }
  sharedSave = share;
  if (sharedSave) {
    snprintf(ownSave, sizeof ownSave, "%s", sav);
    snprintf(sav, sizeof sav, "%s", shared);
    snprintf(ownClock, sizeof ownClock, "%s/%s.rtc", savesDir, name);
  }
  // DS uses L2 for the Companion and R2 for screen switching. Keep the host's DS bindings separate.
  const bool dsGame = strstr(coreName, "_ds_") != NULL;
  coreIsDs = dsGame;
  web_set_game(dsGame);
  const bool dsMelonCore = !strcmp(coreName, DS_CORE_MELON);
#ifdef PD_SWITCH
  fprintf(stderr, "game: %s\n", strrchr(path, '/') ? strrchr(path, '/') + 1 : path); // (pd_switch_log keeps a game's log as host-previous.log)
  if (dsGame && hostSet.switchBoost)
    pd_switch_boost(true);
#endif
  int *hotkeys = dsGame || coreIsN3ds ? hostSet.dsHotkey : hostSet.hotkey; // both: L2 the companion, R2 the touch screen
  // Each core's states are its own format: armGBA, the handheld's melonDS and DSperate each get their own file.
  {
    // The state's file name, then joined by path_child (lengths checked by hand): a states folder the player picks is
    // as long as a path can be, which -Wformat-truncation counts against ss.
    char file[PATH_MAX];
    const char *suffix = strstr(coreName, "_gba_") ? ".armgba.ss" : dsMelonCore ? ".melon.ss" : ".ss";
    const size_t n = strlen(name), m = strlen(suffix);
    file[0] = 0;
    if (n + m < sizeof file) {
      memcpy(file, name, n);
      memcpy(file + n, suffix, m + 1);
    }
    path_child(ss, sizeof ss, statesDir, file);
  }
  // RESUME GAMES: a state of its own, saved when the game closes and loaded the next time it opens.
  char resumeState[PATH_MAX * 2 + 8];
  snprintf(resumeState, sizeof resumeState, "%s.resume", ss);
  snprintf(stateThere, sizeof stateThere, "%s", ss);
  stateAsked = 0;
  state_undo_clear(ss);
  quickStatePath = ss;
  if (strstr(coreName, "_gba_")) {
    // A GBA state from before armGBA is mGBA's: it can't load here, so say so instead of "No state saved yet".
    char old[PATH_MAX * 2 + 16];
    snprintf(old, sizeof old, "%s/%s.ss", statesDir, name);
    if (exists(old) && !exists(ss))
      notice("Your older save state doesn't load in this version");
  }
#ifdef POCKET_PC_GAMES
  // A PC game keeps its saves in the core's folder under the saves folder, not in a .sav.
  if (!strcmp(coreName, "mkxp-z_libretro" PD_CORE_EXT) && !pc_saves_backup(savesDir, backups)) {
    free(rom);
    dlclose(core.dl);
    appError = 1;
    notice("Save backup failed; game not opened");
    return;
  }
#endif
  if (coreIsN3ds && !n3ds_saves_backup(savesDir, backups)) {
    free(rom);
    dlclose(core.dl);
    appError = 1;
    notice("Save backup failed; game not opened");
    return;
  }
  if (coreIsN3ds && !n3ds_save_format(savesDir, n3ds_title_id(path))) {
    free(rom);
    dlclose(core.dl);
    appError = 1;
    notice("This save has no format file; game not opened");
    return;
  }
  if (coreIsDolphin && !gc_cards_backup(savesDir, backups)) {
    free(rom);
    dlclose(core.dl);
    appError = 1;
    notice("Memory card backup failed; game not opened");
    return;
  }
#ifdef POCKET_CLOUD
  // A newer save from another device comes down first (backed up before), or the player picks between two.
  cloudOverList = fromList;
  static const struct cloud_host_ui cloudUi = {cloud_step, cloud_ask};
  if (!saveFile && !coreIsDolphin && !coreIsN3ds && !pairFile && !cloud_host_before(romPath, path, sav, &cloudUi)) {
    free(rom);
    dlclose(core.dl);
    held = pressed = 0;
    return; // CANCEL: the game is open on another device
  }
  held = pressed = 0; // the keys that answered aren't the game's
#endif
  // A pair file isn't a battery save: armGBA keeps each linked console's own save, and every one it may use is
  // backed up the same way first.
  if (pairFile ? !link_saves_backup(path, backups) : !save_backup(sav, sharedSave ? name : NULL, backups)) {
    free(rom);
    dlclose(core.dl);
    appError = 1;
    notice("Save backup failed; game not opened");
    return;
  }
  settings_migrate();
  gc_write_xd_ini();
  optionN = 0;
  pixelFormat = RETRO_PIXEL_FORMAT_0RGB1555;
  panel_follow();
  optionsChanged = false;
  core.set_environment(environment);
  core.init();
  core.set_video_refresh(video_refresh);
  core.set_audio_sample(audio_sample);
  core.set_audio_sample_batch(audio_batch);
  core.set_input_poll(input_poll);
  core.set_input_state(input_state);
#ifdef POCKET_PC_GAMES
  if (!strcmp(coreName, "mkxp-z_libretro" PD_CORE_EXT)) {
    // The core reads preload scripts from <system dir>/mkxp-z/Scripts/Preload: put ours there (rewritten each launch).
    char dir[PATH_MAX * 2], file[PATH_MAX * 3];
    snprintf(dir, sizeof dir, "%s/mkxp-z", root);
    mkdir(dir, 0755);
    snprintf(dir, sizeof dir, "%s/mkxp-z/Scripts", root);
    mkdir(dir, 0755);
    snprintf(dir, sizeof dir, "%s/mkxp-z/Scripts/Preload", root);
    mkdir(dir, 0755);
    for (size_t i = 0; i < sizeof pcPreloads / sizeof pcPreloads[0]; i++) {
      snprintf(file, sizeof file, "%s/%s", dir, pcPreloads[i].name);
      write_file(file, pcPreloads[i].data, pcPreloads[i].size, false);
    }
  }
#endif
  struct retro_game_info info = {path, rom, romSize, NULL};
  ra_memory_forget(); // a map from the last game must not outlive it
  coreCheats = coreCheatsSaid = coreShinyOdds = coreSceneSpeeds = false; // the new game's core says its own (during load_game)
  coreSceneSpeed = -1;
  sideBarsMode = PD_SIDE_BARS_DEFAULT; // the new game's core says its own (a core that never does: black)
  if (!core.load_game(&info)) {
    hw_close(); // a hardware core may have made its context before the disc failed
#ifdef POCKET_VULKAN
    hwvk_stop();
#endif
    core.deinit();
#ifdef POCKET_PC_GAMES
    hwgl_stop();
#endif
    dlclose(core.dl);
    coreIsDolphin = false;
    coreIsN3ds = false;
    free(rom);
    appError = 1;
    notice(coreSaid[0] ? coreSaid : "ROM load failed");
    return;
  }
  if (coreIsDolphin && core.set_controller_port_device) {
    // Dolphin's GameCube pad exists only once the frontend plugs it into the port; without this every button reads 0.
    core.set_controller_port_device(0, RETRO_DEVICE_JOYPAD);
    fprintf(stderr, "GameCube: controller in port 1\n");
    fflush(stderr);
  }

#ifdef POCKET_VULKAN
  // Azahar's Vulkan core loads the game only once its context exists (its context_reset), so a failure shows here.
  if (n3dsVulkan && !hwvk_start()) {
    core.unload_game();
    hwvk_stop();
    core.deinit();
    dlclose(core.dl);
    free(rom);
    coreIsN3ds = n3dsVulkan = false;
    appError = 1;
    notice("Vulkan setup failed");
    return;
  }
#endif
#if PD_HW_RENDER
  if (hwOn && hwRender.context_reset) {
    hwRender.context_reset();
    fprintf(stderr, "GameCube: hardware rendering (OpenGL)\n");
    fflush(stderr);
  }
#endif
  core.get_system_av_info(&av);
#ifdef POCKET_PC_GAMES
  if (hwgl_active()) {
    if (!hwgl_start(av.geometry.max_width, av.geometry.max_height)) {
      core.unload_game();
      core.deinit();
      hwgl_stop();
      dlclose(core.dl);
      free(rom);
      appError = 1;
      notice("OpenGL setup failed");
      return;
    }
    core_wrap_gl();
    pc_mailbox_reset();
  }
  pcGame = !strcmp(coreName, "mkxp-z_libretro" PD_CORE_EXT);
  pcOpen = false;
  if (pcGame) {
    // Icons are read from the game's folder: a Game.ini's (a zipped .mkxpz game has none to read).
    char dir[PATH_MAX];
    const char *slash = strrchr(path, '/');
    snprintf(dir, sizeof dir, "%.*s", slash ? (int)(slash - path) : 1, slash ? path : ".");
    pc_companion_start(strstr(path, ".mkxpz") ? "" : dir);
    // POCKET_PC_COMPANION=1 opens it from the start (headless shots: --frames N --shot).
    pcOpen = getenv("POCKET_PC_COMPANION") != NULL;
  }
#endif
  coreAspect = coreIsDolphin ? gc_aspect_value() : av.geometry.aspect_ratio;
  hw_resize((int)av.geometry.max_width, (int)av.geometry.max_height);
#ifdef PD_RETROACHIEVEMENTS
  {
    int console = ra_console_for(coreName, path, rom, romSize);
    ra_memory_init(console);
    pd_ra_game_start(console, path);
    // The ROM's CRC32 for its cheat file, as the GBA core works it out (a pair file's games keep none).
    cheatRomKnown = false;
    if (strstr(coreName, "_gba_") && !pairFile) {
      size_t n = romSize;
      unsigned char *bytes = rom ? NULL : read_file(path, &n, 64u << 20);
      const unsigned char *data = rom ? rom : bytes;
      if (data && n) {
        cheatRomCrc = (uint32_t)crc32(crc32(0L, Z_NULL, 0), data, (uInt)n);
        cheatRomKnown = true;
      }
      free(bytes);
    }
  }
  bool raCheats = (coreCheatsSaid ? coreCheats : cheats_loaded_now(false)) || coreShinyOdds;
#endif
  bool gcCheatApplied = false;
  srcRate = av.timing.sample_rate > 0 ? av.timing.sample_rate : 32768;
  double hz = av.timing.fps > 0 ? av.timing.fps : 59.7275;
  frameW = frameH = 0;
  memset(&screensMsg, 0, sizeof screensMsg);
  frame_texture();
  // The battery save: the file's bytes into the core's, and written back whenever they change.
  struct save_baseline sramCopy = {0};
  {
    size_t n = save_image(NULL), fn;
    if (sharedSave && !n) { // a size not known yet: the file can't be read, so it mustn't be replaced
      sharedSave = false;
      snprintf(sav, sizeof sav, "%s", ownSave);
    }
    unsigned char *d = n && !sharedSave ? read_file(sav, &fn, 64u << 20) : NULL;
    if (d)
      save_load(d, fn);
    free(d);
    if (n && sharedSave)
      shared_load(sav);
    sramCopy.data = n ? malloc(n) : NULL;
    if (sramCopy.data)
      sramCopy.size = save_image(sramCopy.data);
  }
  bool resumePending = hostSet.resume && !maxFrames && exists(resumeState);
  if (resumePending && !resume_matches_save(resumeState, sav, pairFile ? path : NULL)) {
    resume_set_aside(resumeState); // never the state's older save over newer progress
    resumePending = false;
    notice("Your save changed since you last played: starting from it");
  }
  int rewindMB = getenv("POCKET_REWIND_MB") ? atoi(getenv("POCKET_REWIND_MB")) : 32;
  rewindBudget = (size_t)(rewindMB > 0 ? rewindMB : 32) << 20; // a bad value (negative, 0) is the default
  rewindTick = 0;
  // A PC game's state is 512 MB and a 3DS game's tens of MB: a step back every few frames can't be kept.
#ifdef POCKET_PC_GAMES
  const bool noRewind = pcGame || coreIsN3ds;
#else
  const bool noRewind = coreIsN3ds;
#endif
  bool menuOpen = false, leave = false;
  struct pd_menu menu = {0}, hkMenu = {0};
  static char rows[M_COUNT][40], hkRows[HK_ACTIONS + 1][40];
  static const char *rowPtrs[M_COUNT], *hkPtrs[HK_ACTIONS + 1];
#ifdef PD_RETROACHIEVEMENTS
  bool raPage = false, raPrompt = false;
  struct pd_menu raMenu, raPromptMenu;
  static const char *raPtrs[PD_RA_MAX_ROWS], *raPromptRows[2];
#endif
  static const char *const hkNames[HK_ACTIONS] = {"FAST FORWARD", "REWIND", "SAVE STATE", "LOAD STATE"};
  bool hkPage = false, kbPage = false, ctPage = false, gcPage = false, dsPage = false;
  bool frontPage = false; // KEYBOARD / HOTKEYS opened from the companion's SETTINGS: leaving it goes back there
  struct pd_menu gcMenu, dsMenu;
  static const char *gcPtrs[5] = {"ASPECT  4:3", "ASPECT  16:9", "RESOLUTION  1x", "RESOLUTION  2x", "RESOLUTION  3x"};
  static const char *dsPtrs[2] = {"DSPERATE  FAST", "MELONDS  WIDE"};
  int menuMap[M_COUNT], menuCount = 0;
  frontPress = -1;
  frontOpenSettings = frontRowsCore = false;
  unsigned latched = 0, menuConsumed = 0;
  bool modifierPending = false, modifierUsed = false;
  int pulseLeft = 0; // frames the modifier's own tap still reaches the game
  int capturing = -1; // the HOTKEYS row waiting for a button
  // LOAD STATE and QUIT ask first, CANCEL on top (as the hosts before this one): a stray A never loses the game's progress.
  struct pd_menu confirmMenu;
  static const char *confirmRows[2];
  int confirming = 0; // the menu row asked about (M_LOAD / M_QUIT), 0 = none
  int frames = 0;
  uint64_t due = SDL_GetPerformanceCounter(), lastStart = 0, lastFrame = due;
  ffQuick = false; // a new game starts at normal speed
  ffWait = false;
  quickOpen = false, quickSel = 0;
  web_clear_frame(); // the game list's own state stays out of the page
  pacing_start(hz);
  coreShutdown = coreRestarted = false;
  frontCloseUntil = 0;
  while (running && !leave) {
    if (coreShutdown) { // the companion's CLOSE GAME, or WINGS' pressed twice: the menu's QUIT
      coreShutdown = false;
      leave = true;
      break;
    }
    uint64_t frameStart = SDL_GetPerformanceCounter();
    // Back from a pause (a stopped process, sleep): no catching up.
    if (lastStart && (frameStart - lastStart) * 4 > SDL_GetPerformanceFrequency())
      due = frameStart;
    lastStart = frameStart;
    events();
    audio_check();
    repeat_directions();
    if (outputChanged) {
      outputChanged = false;
      panel_follow();
    }
    const unsigned menuChord = (1u << START) | (1u << SELECT);
    const bool menuChordDown = (held & menuChord) == menuChord;
    bool menuKey = down(MENU) || gameMenuClick || (comboMenu && menuChordDown && (pressed & menuChord));
    snprintf(rows[M_RESUME], 40, "RESUME");
    snprintf(rows[M_SAVE], 40, "SAVE STATE");
    snprintf(rows[M_LOAD], 40, "LOAD STATE");
    snprintf(rows[M_UNDO_SAVE], 40, "UNDO SAVE");
    snprintf(rows[M_UNDO_LOAD], 40, "UNDO LOAD");
    // A label and its value, each in the player's language (pd_menu translates whole rows only).
    if (hostSet.ffSpeed)
      snprintf(rows[M_FFSPEED], 40, "%s\t%dx", pd_tr("FF SPEED"), hostSet.ffSpeed);
    else
      snprintf(rows[M_FFSPEED], 40, "%s\t%s", pd_tr("FF SPEED"), pd_tr("MAX"));
    snprintf(rows[M_REWIND], 40, "%s\t%s", pd_tr("REWIND"), pd_tr(hostSet.rewind ? "ON" : "OFF"));
    snprintf(rows[M_VOLUME], 40, "%s\t%d%%", pd_tr("GAME VOLUME"), hostSet.volume);
    snprintf(rows[M_MUTE], 40, "%s\t%s", pd_tr("MUTE GAME"), pd_tr(hostSet.muted ? "ON" : "OFF"));
    snprintf(rows[M_LCD], 40, "%s\t%s", pd_tr("LCD FILTER"), pd_tr(hostSet.lcd ? "ON" : "OFF"));
    snprintf(rows[M_FULLSCREEN], 40, "%s\t%s", pd_tr("FULLSCREEN"), pd_tr(window_is_fullscreen() ? "ON" : "OFF"));
    snprintf(rows[M_SINGLE_SCREEN], 40, "%s\t%s", pd_tr("SINGLE SCREEN"), pd_tr(hostSet.singleScreen ? "ON" : "OFF"));
    snprintf(rows[M_SWAP_SCREENS], 40, "%s\t%s", pd_tr("SWAP SCREENS"), pd_tr(hostSet.swapScreens ? "ON" : "OFF"));
    snprintf(rows[M_SWAP], 40, "%s\t%s", pd_tr("A/B BUTTONS"), pd_tr(hostSet.swapAB ? "SWAPPED" : "NORMAL"));
    snprintf(rows[M_DSCORE], 40, "%s\t%s", pd_tr("DS CORE"), hostSet.dsMelon ? "MELONDS" : "DSPERATE");
    snprintf(rows[M_HOTKEYS], 40, "HOTKEYS");
    snprintf(rows[M_KEYBOARD], 40, "KEYBOARD");
    snprintf(rows[M_CONTROLLER], 40, "CONTROLLER");
    snprintf(rows[M_DOLPHIN], 40, "DOLPHIN CORE  %s %dx", hostSet.gcAspect ? "16:9" : "4:3", hostSet.gcScale);
    snprintf(rows[M_RETROACHIEVEMENTS], 40, "RETROACHIEVEMENTS");
    snprintf(rows[M_WEB], 40, "WEB COMPANION  %s", hostSet.web ? "ON" : "OFF");
    snprintf(rows[M_QUIT], 40, fromList ? "QUIT TO GAME LIST" : "QUIT");
    snprintf(rows[M_SETTINGS], 40, "SETTINGS");
    // DOLPHIN CORE is a GameCube game's row and DS CORE the one both DS cores are there for; the others keep their
    // order.
    const bool dsChoice = dsGame && core_beside(DS_CORE_MELON);
    menuCount = 0;
    const int *menuBase = frontRowsCore ? MENU_SHORT : MENU_FULL;
    const int menuBaseN = frontRowsCore ? (int)(sizeof MENU_SHORT / sizeof *MENU_SHORT) : (int)(sizeof MENU_FULL / sizeof *MENU_FULL);
    for (int i = 0; i < menuBaseN; i++)
      if ((menuBase[i] != M_DOLPHIN || coreIsDolphin) && (menuBase[i] != M_DSCORE || dsChoice)
          && (menuBase[i] != M_UNDO_SAVE || undoSave) && (menuBase[i] != M_UNDO_LOAD || undoLoad)
          && (menuBase[i] != M_SINGLE_SCREEN || hasDualScreen) && (menuBase[i] != M_SWAP_SCREENS || (hasDualScreen && !hostSet.singleScreen))
#ifdef PD_SWITCH // offline, and always the whole screen (docs/plans/switch-port.md)
          && menuBase[i] != M_WEB && menuBase[i] != M_FULLSCREEN
#endif
      )
        menuMap[menuCount++] = menuBase[i];
    for (int i = 0; i < menuCount; i++)
      rowPtrs[i] = rows[menuMap[i]];
    for (int i = 0; i < HK_ACTIONS; i++) {
      snprintf(hkRows[i], 40, "%s\t%s", pd_tr(hkNames[i]), capturing == i ? "..." : hotkey_label(hotkeys[i]));
      hkPtrs[i] = hkRows[i];
    }
    snprintf(hkRows[HK_ACTIONS], 40, "%s\t%s", pd_tr("MODIFIER"),
             capturing == HK_ACTIONS ? "..." : hotkey_label(hostSet.modifier));
    hkPtrs[HK_ACTIONS] = hkRows[HK_ACTIONS];
    for (int i = 0; i < KB_COUNT; i++) {
      const char *name = kbKeys[i] ? SDL_GetKeyName((SDL_Keycode)kbKeys[i]) : "OFF";
      snprintf(kbRows[i], 48, "%s\t%s", kbLabels[i], kbCapture == i ? "..." : name);
      kbPtrs[i] = kbRows[i];
    }
    kb_menu_build();
    menuConsumed &= held;
    if (inputReset || menuKey || menuChordDown) {
      quickOpen = false;
      modifierPending = modifierUsed = false;
      pulseLeft = 0;
      inputReset = false;
      if (menuKey || menuChordDown)
        menuConsumed |= held;
    }
    if (menuKey) {
      menuOpen = !menuOpen;
      hkPage = false, kbPage = false, ctPage = false, dsPage = false, frontPage = false;
      confirming = 0;
      capturing = -1;
      kbCapture = -1;
      ctlCapture = -1;
      ctlCancel = 0;
      lastCtl = -1;
#ifdef PD_RETROACHIEVEMENTS
      raPage = false;
      raPrompt = false;
      if (raPromptInput) {
        raPromptInput = false;
        SDL_StopTextInput();
        pd_ra_prompt_cancel();
      }
#endif
      if (menuOpen) {
        pd_menu_init(&menu, "POKEDAISY", rowPtrs, menuCount);
        menu.overlay = true;
      }
    }
    // GameCube quick menu: L3, unless L3 is the MODIFIER or one of the host's hotkeys. The GBA / GB / DS cores have
    // their own, so this is Dolphin's alone. It pauses the game like the host menu does.
    bool quickHotkey = false;
    for (int i = 0; i < HK_ACTIONS; i++)
      if (hotkeys[i] == L3)
        quickHotkey = true;
    const bool quickKey = coreIsDolphin && !menuOpen && hostSet.modifier != L3 && !quickHotkey && down(L3);
    bool quickFrame = quickOpen;
    if (quickKey) {
      quickOpen = !quickOpen;
      quickSel = 0;
      quickFrame = true;
    }
    if (quickOpen) {
      quickFrame = true;
      if (down(UP) || down(LEFT))
        quickSel = (quickSel + 2) % 3;
      if (down(DOWN) || down(RIGHT))
        quickSel = (quickSel + 1) % 3;
      if (down(B))
        quickOpen = false;
      else if (down(A)) {
        if (quickSel == 0) {
          ffQuick = !ffQuick;
          notice(ffQuick ? "Fast forward on" : "Fast forward off");
          quickOpen = false;
        } else if (quickSel == 1) {
          notice(state_save(ss));
          quickOpen = false;
        } else if (!exists(ss)) {
          notice("No state saved yet");
        } else {
          notice(state_load(ss));
          quickOpen = false;
        }
      }
    }
    if (quickFrame)
      menuConsumed |= (1u << L3) | (1u << A) | (1u << B) | (1u << UP) | (1u << DOWN) | (1u << LEFT) | (1u << RIGHT);
    unsigned hkFired = 0, hkOn = 0;
    hotkeyMask = 0;
    unsigned modifier = hostSet.modifier < 0 ? 0 : 1u << hostSet.modifier;
    latched &= held;
    unsigned modifierPulse = 0;
    if (!menuOpen && !quickFrame && !menuKey && !menuChordDown) {
      if (pressed & modifier & ~menuConsumed)
        modifierPending = true;
      if (!(menuConsumed & modifier))
        hkOn = hotkeys_held(hotkeys, modifier, &latched, &hkFired);
      // The DS core handles its stylus shortcuts with Select held.
      const unsigned stylus = (1u << UP) | (1u << DOWN) | (1u << LEFT) | (1u << RIGHT) | (1u << A) | (1u << Y);
      bool dsStylus = dsGame && hostSet.modifier == SELECT && (held & modifier)
                      && (held & stylus & ~latched & ~menuConsumed) && !(latched & hotkeyMask);
      modifierUsed |= !!(latched & hotkeyMask) || dsStylus;
      if (!(held & modifier)) {
        if (modifierPending && !modifierUsed) {
#ifdef POCKET_PC_GAMES
          if (pcGame)
            pcOpen = !pcOpen; // the tap is the companion's, not the game's (Essentials maps nothing to SELECT)
          else
#endif
            pulseLeft = MODIFIER_TAP_FRAMES;
        }
        modifierPending = modifierUsed = false;
      } else
        pulseLeft = 0; // held again: it's the modifier now, not a tap
      if (pulseLeft > 0)
        modifierPulse = modifier;
      if (!dsStylus)
        hotkeyMask |= modifier;
    } else
      pulseLeft = 0;
    hotkeyMask |= latched | menuConsumed;
    if (stateAsked)
      hkFired |= 1u << (stateAsked == 1 ? HK_SAVE : HK_LOAD);
    stateAsked = 0;
    if (hkFired & (1u << HK_SAVE))
      notice(state_save(ss));
    if (hkFired & (1u << HK_LOAD))
      notice(state_load(ss));
    if ((hkFired & (1u << HK_REWIND)) && !hostSet.rewind)
      notice("REWIND is off: turn it on in the menu");
    // The host menu's mouse: a click picks the row under it, the wheel moves the cursor. A press and release may come
    // in one frame (a tap): the menu's touch state keeps the row between them.
    int menuClicked = -1;
    if (menuOpen && capturing < 0 && kbCapture < 0 && ctlCapture < 0
#ifdef PD_RETROACHIEVEMENTS
        && !raPrompt
#endif
    ) {
      struct pd_menu *page = confirming ? &confirmMenu
                             : dsPage ? &dsMenu
                             : gcPage ? &gcMenu
                             : hkPage ? &hkMenu
                             : kbPage ? &kbMenu
                             : ctPage ? &ctlMenu
#ifdef PD_RETROACHIEVEMENTS
                             : raPage ? &raMenu
#endif
                             : &menu;
      const int ow = overlay.w > 0 ? overlay.w : 320, oh = overlay.h > 0 ? overlay.h : 240;
      int mx = 0, my = 0;
      const bool in = overlay_point(mouseWindowX, mouseWindowY, &mx, &my);
      if (menuMouseDown)
        pd_menu_touch_canvas(page, in ? mx : -1, in ? my : -1, true, ow, oh);
      if (menuMouseUp) {
        const int row = pd_menu_touch_canvas(page, 0, 0, false, ow, oh);
        if (row >= 0)
          menuClicked = row;
      }
      if (menuWheel)
        pd_menu_move(page, -menuWheel);
    }
    const bool menuFrame = menuOpen || quickFrame; // the frame that closes either menu is still the menu's
    if (menuOpen && capturing >= 0) {
      // The next assignable button is the hotkey (taken from any other action that had it); B cancels, SELECT = OFF.
      if (down(B))
        capturing = -1;
      else if (down(SELECT)) {
        if (capturing == HK_ACTIONS) {
          hostSet.modifier = hostSet.modifier == SELECT ? -1 : SELECT;
          if (hostSet.modifier >= 0)
            modifier_takes(hostSet.modifier);
          ds_hotkeys_follow_modifier();
        } else
          hotkeys[capturing] = -1;
        host_save();
        capturing = -1;
      } else
        for (int k = 0; k < NKEYS; k++)
          if (down(k) && (hotkey_assignable(k) || (capturing == HK_ACTIONS && k == START))) {
            if (capturing == HK_ACTIONS) {
              hostSet.modifier = k;
              modifier_takes(k);
              ds_hotkeys_follow_modifier();
            } else if (k == hostSet.modifier) {
              notice("That button is the MODIFIER");
              capturing = -1;
              break;
            } else {
              for (int j = 0; j < HK_ACTIONS; j++)
                if (hotkeys[j] == k)
                  hotkeys[j] = -1;
              hotkeys[capturing] = k;
            }
            host_save();
            capturing = -1;
            break;
          }
      hkMenu.title = capturing >= 0 ? "PRESS A BUTTON" : "HOTKEYS";
    } else if (menuOpen && confirming) {
      if (down(UP))
        pd_menu_move(&confirmMenu, -1);
      if (down(DOWN))
        pd_menu_move(&confirmMenu, 1);
      if (down(B))
        confirming = 0;
      if (menuClicked >= 0)
        confirmMenu.selected = menuClicked;
      if (down(A) || menuClicked >= 0) {
        if (confirmMenu.selected == 1 && confirming == M_LOAD) {
          notice(state_load(ss));
          menuOpen = false;
        } else if (confirmMenu.selected == 1 && confirming == M_QUIT) {
          leave = true;
        }
        confirming = 0;
      }
    } else if (menuOpen && hkPage) {
      if (down(UP))
        pd_menu_move(&hkMenu, -1);
      if (down(DOWN))
        pd_menu_move(&hkMenu, 1);
      if (down(B)) {
        hkPage = false;
        // Opened from the companion's SETTINGS: back there, not to the host menu (never set up then: B crashed).
        if (frontPage)
          menuOpen = frontPage = false;
      }
      if (menuClicked >= 0)
        hkMenu.selected = menuClicked;
      if (down(A) || menuClicked >= 0) {
        capturing = hkMenu.selected;
        hkMenu.title = "PRESS A BUTTON";
        notice(capturing == HK_ACTIONS ? "SELECT: select / off   B: cancel" : "B: cancel   SELECT: off");
      }
    } else if (menuOpen && kbCapture >= 0) {
      // The key that went down is the row's (taken from any other row that had it); B cancels, SELECT = off.
      // On a keyboard, Escape cancels and Backspace turns the row off (else they were bound, Escape taking MENU's key).
      if (lastKey == SDLK_ESCAPE)
        lastKey = 0, pressed |= 1u << B;
      else if (lastKey == SDLK_BACKSPACE || lastKey == SDLK_DELETE)
        lastKey = 0, pressed |= 1u << SELECT;
      if (lastKey) {
        const char *why = kb_assign(kbCapture, lastKey);
        if (why)
          notice(why);
        else
          host_save();
        kbCapture = -1;
        kbMenu.title = "KEYBOARD";
      } else if (down(B)) {
        kbCapture = -1;
        kbMenu.title = "KEYBOARD";
      } else if (down(SELECT)) {
        const char *why = kb_assign(kbCapture, SDLK_UNKNOWN);
        if (why)
          notice(why);
        else
          host_save();
        kbCapture = -1;
        kbMenu.title = "KEYBOARD";
      }
    } else if (menuOpen && kbPage) {
      if (down(UP))
        pd_menu_move(&kbMenu, -1);
      if (down(DOWN))
        pd_menu_move(&kbMenu, 1);
      if (down(B)) {
        kbPage = false;
        if (frontPage)
          menuOpen = frontPage = false;
      }
      if (menuClicked >= 0)
        kbMenu.selected = menuClicked;
      if (down(A) || menuClicked >= 0) {
        kbCapture = kbMenu.selected;
        held = pressed = 0; // the keys it took to get here don't assign themselves
        kbMenu.title = "PRESS A KEY";
        notice("Press a key. Esc: cancel   Backspace: off");
      }
    } else if (menuOpen && ctlCapture >= 0) {
      // The button that went down is the row's (taken from any other row that had it); MENU cancels.
      if (ctlCancel) {
        ctlCancel = 0;
        ctlCapture = -1;
        ctlMenu.title = "CONTROLLER";
        lastCtl = -1;
      } else if (lastCtl >= 0) {
        for (int i = 0; i < CTL_COUNT; i++)
          if (i != ctlCapture && ctlButtons[i] == lastCtl)
            ctlButtons[i] = -1;
        ctlButtons[ctlCapture] = lastCtl;
        host_save();
        ctlCapture = -1;
        ctlMenu.title = "CONTROLLER";
        lastCtl = -1;
        held = pressed = 0; // the button that assigned doesn't start another capture
      }
    } else if (menuOpen && ctPage) {
      if (down(UP))
        pd_menu_move(&ctlMenu, -1);
      if (down(DOWN))
        pd_menu_move(&ctlMenu, 1);
      if (down(B) || down(MENU))
        ctPage = false;
      if (menuClicked >= 0)
        ctlMenu.selected = menuClicked;
      if (down(A) || menuClicked >= 0) {
        ctlCapture = ctlMenu.selected;
        ctlCancel = 0;
        lastCtl = -1;
        held = pressed = 0; // the button it took to get here doesn't assign itself
        ctlMenu.title = "PRESS A BUTTON";
        notice("Press a button. MENU: cancel");
      }
    } else if (menuOpen && dsPage) {
      if (down(UP))
        pd_menu_move(&dsMenu, -1);
      if (down(DOWN))
        pd_menu_move(&dsMenu, 1);
      if (down(B) || down(MENU))
        dsPage = false;
      if (menuClicked >= 0)
        dsMenu.selected = menuClicked;
      if (down(A) || menuClicked >= 0) {
        hostSet.dsMelon = dsMenu.selected == 1;
        host_save();
        notice(hostSet.dsMelon ? "DS core: MELONDS, next start" : "DS core: DSPERATE, next start");
        dsPage = false;
      }
    } else if (menuOpen && gcPage) {
      if (down(UP))
        pd_menu_move(&gcMenu, -1);
      if (down(DOWN))
        pd_menu_move(&gcMenu, 1);
      if (down(B) || down(MENU))
        gcPage = false;
      if (menuClicked >= 0)
        gcMenu.selected = menuClicked;
      if (down(A) || menuClicked >= 0) {
        int pick = gcMenu.selected;
        bool next = false; // XD's own 16:9 code cannot be undone mid-game: its aspect waits for the next start
        if (pick < 2) {
          hostSet.gcAspect = pick == 1;
          const char *what = hostSet.gcAspect ? "Widescreen 16:9" : "Original 4:3";
          if (coreIsDolphin && gcGameIsXD) {
            char text[40];
            snprintf(text, sizeof text, "%s: next start", what);
            notice(text);
            next = true;
          } else {
            gcActiveAspect = hostSet.gcAspect;
            notice(what);
          }
        } else {
          char text[40];
          hostSet.gcScale = pick - 1;
          snprintf(text, sizeof text, "Resolution %dx: next start", hostSet.gcScale);
          notice(text);
          next = true;
        }
        if (!next)
          optionsChanged = true; // the core reads the new aspect on its next frame
        host_save();
        gcPage = false;
      }
#ifdef PD_RETROACHIEVEMENTS
    } else if (menuOpen && raPage) {
      if (raPrompt) {
        if (lastKey == SDLK_ESCAPE) {
          pd_ra_prompt_cancel();
          raPrompt = false;
          raPromptInput = false;
          SDL_StopTextInput();
        } else if (lastKey == SDLK_BACKSPACE || lastKey == SDLK_DELETE) {
          pd_ra_prompt_backspace();
        } else if (lastKey == SDLK_RETURN || lastKey == SDLK_KP_ENTER) {
          if (pd_ra_prompt_submit()) {
            raPrompt = false;
            raPromptInput = false;
            SDL_StopTextInput();
          }
        }
        if (down(B)) {
          pd_ra_prompt_cancel();
          raPrompt = false;
          raPromptInput = false;
          SDL_StopTextInput();
        }
        if (down(A) && pd_ra_prompt_submit()) {
          raPrompt = false;
          raPromptInput = false;
          SDL_StopTextInput();
        }
      } else {
        if (down(UP))
          pd_menu_move(&raMenu, -1);
        if (down(DOWN))
          pd_menu_move(&raMenu, 1);
        if (down(B))
          raPage = false;
        if (menuClicked >= 0)
          raMenu.selected = menuClicked;
        if (down(A) || menuClicked >= 0) {
          int action = pd_ra_menu_action(raMenu.selected);
          if (action == PD_RA_ROW_SIGN_IN) {
            pd_ra_sign_in();
            raPrompt = true;
            raPromptInput = true;
            SDL_StartTextInput();
            notice("Type, Enter: OK   Esc: cancel");
          } else if (action == PD_RA_ROW_SIGN_OUT) {
            pd_ra_sign_out();
          } else if (action == PD_RA_ROW_NOTIFICATIONS) {
            pd_ra_toggle_notifications();
          } else if (action == PD_RA_ROW_PROGRESS) {
            pd_ra_toggle_progress_notifications();
          } else {
            char detail[256];
            pd_ra_menu_detail(raMenu.selected, detail, sizeof detail);
            notice(detail);
          }
          int n = pd_ra_menu_count();
          for (int i = 0; i < n; i++)
            raPtrs[i] = pd_ra_menu_row(i);
          if (n != raMenu.count) {
            int sel = raMenu.selected;
            raMenu.count = n;
            if (sel >= n)
              sel = n - 1;
            raMenu.selected = sel < 0 ? 0 : sel;
          }
        }
      }
#endif
    } else if (menuOpen) {
      if (down(UP))
        pd_menu_move(&menu, -1);
      if (down(DOWN))
        pd_menu_move(&menu, 1);
      if (down(B))
        menuOpen = false;
      if (menuClicked >= 0)
        menu.selected = menuClicked;
      if (down(A) || menuClicked >= 0) {
        switch (menuMap[menu.selected]) {
        case M_RESUME:
          menuOpen = false;
          break;
        case M_SETTINGS: // the companion opens on its SETTINGS, at the host's rows
          frontOpenSettings = true;
          menuOpen = false;
          break;
        case M_SAVE:
          notice(state_save(ss));
          menuOpen = false;
          break;
        case M_LOAD:
          if (!exists(ss)) {
            notice("No state saved yet");
            menuOpen = false;
            break;
          }
          confirming = M_LOAD;
          confirmRows[0] = "CANCEL";
          confirmRows[1] = "LOAD STATE";
          pd_menu_init(&confirmMenu, "LOAD THE STATE?", confirmRows, 2);
          confirmMenu.overlay = true;
          break;
        case M_UNDO_SAVE:
          notice(state_undo_save(ss));
          menuOpen = false;
          break;
        case M_UNDO_LOAD:
          notice(state_undo_load(ss));
          menuOpen = false;
          break;
        case M_FFSPEED:
          hostSet.ffSpeed = hostSet.ffSpeed == 0 ? 2 : hostSet.ffSpeed >= 10 ? 0 : hostSet.ffSpeed + 1;
          host_save();
          break;
        case M_REWIND:
          hostSet.rewind = !hostSet.rewind;
          if (!hostSet.rewind)
            rewind_clear();
          host_save();
          break;
        case M_VOLUME:
          hostSet.volume = hostSet.volume >= 100 ? 20 : hostSet.volume + 20;
          host_save();
          break;
        case M_MUTE:
          hostSet.muted = !hostSet.muted;
          host_save();
          break;
        case M_LCD:
          hostSet.lcd = !hostSet.lcd;
          host_save();
          break;
        case M_FULLSCREEN:
          fullscreen_toggle();
          break;
        case M_SINGLE_SCREEN:
          dual_set_single_screen(!hostSet.singleScreen);
          notice(hostSet.singleScreen ? "Single screen on" : "Dual screen on");
          break;
        case M_SWAP_SCREENS:
          dual_set_swap(!hostSet.swapScreens);
          notice(hostSet.swapScreens ? "Screens swapped" : "Screens normal");
          break;
        case M_SWAP:
          hostSet.swapAB = swapFace = !hostSet.swapAB;
          ctl_swap_faces();
          held = 0; // the button that chose this is now the other one: let it go
          host_save();
          break;
        case M_HOTKEYS:
          hkPage = true, kbPage = false;
          pd_menu_init(&hkMenu, "HOTKEYS", hkPtrs, HK_ACTIONS + 1);
          hkMenu.overlay = true;
          break;
        case M_KEYBOARD:
          kbPage = true, hkPage = false, ctPage = false;
          kb_menu_open();
          break;
        case M_CONTROLLER:
          ctPage = true, hkPage = false, kbPage = false;
          ctlCapture = -1;
          ctl_menu_open();
          break;
        case M_DSCORE:
          dsPage = true, hkPage = false, kbPage = false, ctPage = false, gcPage = false;
          pd_menu_init(&dsMenu, "DS CORE", dsPtrs, 2);
          dsMenu.selected = hostSet.dsMelon ? 1 : 0;
          dsMenu.overlay = true;
          break;
        case M_DOLPHIN:
          gcPage = true, hkPage = false, kbPage = false;
          pd_menu_init(&gcMenu, "DOLPHIN CORE", gcPtrs, 5);
          gcMenu.selected = hostSet.gcAspect ? 1 : 0;
          gcMenu.overlay = true;
          break;
        case M_RETROACHIEVEMENTS:
#ifdef PD_RETROACHIEVEMENTS
          raPage = true;
          pd_ra_menu_open();
          {
            int n = pd_ra_menu_count();
            for (int i = 0; i < n; i++)
              raPtrs[i] = pd_ra_menu_row(i);
            pd_menu_init(&raMenu, "RETROACHIEVEMENTS", raPtrs, n);
            raMenu.overlay = true;
          }
#else
          notice("RetroAchievements is not available in this build");
#endif
          break;
        case M_WEB:
          hostSet.web = !hostSet.web;
          if (hostSet.web) {
            if (web_start())
              notice(web_url());
            else {
              hostSet.web = false;
              notice("Web companion: the port is busy");
            }
          } else {
            web_stop();
            notice("Web companion off");
          }
          host_save();
          break;
        case M_QUIT:
          confirming = M_QUIT;
          confirmRows[0] = "CANCEL";
          confirmRows[1] = fromList ? "QUIT TO GAME LIST" : "QUIT";
          pd_menu_init(&confirmMenu, "LEAVE THE GAME?", confirmRows, 2);
          confirmMenu.overlay = true;
          break;
        }
      }
    }
#ifdef PD_RETROACHIEVEMENTS
    if (menuFrame) {
      pd_ra_pump();
      const char *raPopup = pd_ra_popup();
      if (raPopup)
        notice(raPopup);
      if (menuOpen && raPage && raPrompt) {
        // Built here, not when the prompt opened: the page is drawn this same frame, and a stack menu that was
        // never initialized has no title to draw (it crashed the whole app reading a garbage pointer).
        raPromptRows[0] = pd_ra_prompt_value();
        raPromptRows[1] = "ENTER: OK   ESC: CANCEL";
        pd_menu_init(&raPromptMenu, pd_ra_prompt_title(), raPromptRows, 2);
        raPromptMenu.overlay = true;
      }
      if (menuOpen && raPage && !raPrompt) {
        int n = pd_ra_menu_count();
        for (int i = 0; i < n; i++)
          raPtrs[i] = pd_ra_menu_row(i);
        if (n != raMenu.count) {
          int sel = raMenu.selected;
          raMenu.count = n;
          if (sel >= n)
            sel = n - 1;
          raMenu.selected = sel < 0 ? 0 : sel;
        }
      }
    }
#endif
    if (menuFrame) {
      muted = true;
      gameKeys = 0;
      pointerPulse = 0; // a click on the menu is the menu's, not a touch on the game when it closes
      pointerHeld = false;
      wheelSteps = 0;   // and its wheel notches move the menu, not the game
#ifdef PD_RETROACHIEVEMENTS
      present_game(menuOpen ? (confirming ? &confirmMenu
                               : dsPage  ? &dsMenu
                               : gcPage  ? &gcMenu
                               : hkPage  ? &hkMenu
                               : kbPage  ? &kbMenu
                               : ctPage  ? &ctlMenu
                               : raPage  ? (raPrompt ? &raPromptMenu : &raMenu)
                                         : &menu)
                   : NULL);
#else
      present_game(menuOpen ? (confirming ? &confirmMenu
                                          : dsPage ? &dsMenu
                                          : gcPage ? &gcMenu
                                          : hkPage ? &hkMenu
                                          : kbPage ? &kbMenu
                                          : ctPage ? &ctlMenu
                                                   : &menu)
                            : NULL);
#endif
      if (maxFrames && ++frames >= maxFrames) { // a scripted run can end, and be captured, with the menu up
        if (shot && !capture(shot))
          appError = 1;
        break;
      }
      if (!vsyncPaced && !maxFrames)
        SDL_Delay(16);
      due = SDL_GetPerformanceCounter();
      continue;
    }
    muted = false;
    bool rewinding = (hkOn & (1u << HK_REWIND)) && hostSet.rewind && !noRewind;
    bool ff = !rewinding && ((hkOn & (1u << HK_FF)) || ffQuick || (web_running() && web_ff_on()));
    int runs = 1;
    // GAME SPEED: 1.5x..4x run more than one frame a turn; 0.5x / 0.25x run one every 2 / 4 turns and repeat the
    // last audio batch, so the picture and the sound slow together. Fast-forward still wins.
    static int speedTick;
    static double speedAccum;
    int slowEvery = 1;
    if (ff) {
      double cost = emuMs > 0 ? emuMs : 4;
      // As many frames as fit in a refresh (MAX: 80% of it), the FF SPEED asked for at most. A game whose one frame
      // already fills a refresh (a DS game on the Switch) gets no second one: run anyway, it went no faster, its
      // picture came half as often and its sound kept every other sample, so FF felt slower (Discord, 1.7.2-beta.2).
      const int fit = (int)(1000.0 / hz / cost), fitMax = (int)(800.0 / hz / cost);
      const int two = fit < 2 ? fit : 2; // MAX still takes two whenever two fill a refresh (a 2x, as before)
      runs = hostSet.ffSpeed ? (hostSet.ffSpeed < fit ? hostSet.ffSpeed : fit) : fitMax > two ? fitMax : two;
      runs = runs < 1 ? 1 : runs > 30 ? 30 : runs;
      speedAccum = 0;
    } else {
      // GAME SPEED (the DS core's row, and the GBA / Game Boy core's where it says SCENE SPEEDS work), or the scene's.
      const int sp = coreSceneSpeed >= 0 ? coreSceneSpeed
                     : !coreIsDs && !coreSceneSpeeds ? 0
                     : hostSet.gameSpeed < 0 ? 0 : hostSet.gameSpeed > PD_GAME_SPEED_COUNT - 1 ? PD_GAME_SPEED_COUNT - 1 : hostSet.gameSpeed;
      if (sp >= 1 && sp <= 4) {
        static const double ratio[5] = {1, 1.5, 2, 3, 4};
        speedAccum += ratio[sp];
        runs = (int)speedAccum;
        speedAccum -= runs;
        runs = runs < 1 ? 1 : runs > 4 ? 4 : runs;
      } else if (sp == 5) {
        slowEvery = 2;
      } else if (sp == 6) {
        slowEvery = 4;
      }
      if (slowEvery > 1)
        runs = ++speedTick % slowEvery ? 0 : 1;
    }
    if (ff && ffWait)
      runs = 1; // SMART FF: the game is waiting for the player
    ffNow = ff;
    ffSpeedNow = runs;
    rewindingNow = rewinding;
    audioKeepEvery = (unsigned)(runs > 0 ? runs : 1);
    // The mouse as the app's touch screen: a press lasts a frame at least, so a quick click still taps.
    pointerDown = pointerHeld || pointerPulse > 0;
    if (pointerPulse > 0)
      pointerPulse--;
    secPtrDown = secPtrHeld || secPtrPulse > 0;
    if (secPtrPulse > 0)
      secPtrPulse--;
#ifdef POCKET_PC_GAMES
    if (pcOpen) {
      static const struct {
        int key;
        enum pc_key pc;
      } pcKeys[] = {{UP, PC_KEY_UP},       {DOWN, PC_KEY_DOWN}, {LEFT, PC_KEY_LEFT}, {RIGHT, PC_KEY_RIGHT}, {A, PC_KEY_A},
                    {B, PC_KEY_B},         {X, PC_KEY_X},       {L, PC_KEY_L},       {R, PC_KEY_R}};
      for (size_t i = 0; i < sizeof pcKeys / sizeof pcKeys[0] && pcOpen; i++)
        if (down(pcKeys[i].key) && !(hotkeyMask & (1u << pcKeys[i].key)) && !pc_companion_key(pcKeys[i].pc))
          pcOpen = false;
      if (down(START))
        pcOpen = false;
      if (!pcOpen)
        menuConsumed |= held; // the button that closed it stays away from the game until let go
      gameKeys = 0;
    } else
#endif
      gameKeys = joypad((held & ~hotkeyMask & ~((1u << MENU) | (1u << FFKEY) | (1u << RWKEY))) | modifierPulse) |
                 (web_running() ? web_game_buttons() : 0);
    // The core's memory only exists once its emulation thread has started, so switch XD's code on at the first frame
    // that can take it (the local game INI holds it; retro_cheat_set finds it by its lines). Once a game: gcCheatApplied
    // starts false in each run_game (a static kept it set, and the next XD opened without its code).
    if (gcGameIsXD && !gcCheatApplied && core.get_memory_data &&
        core.get_memory_data(RETRO_MEMORY_SYSTEM_RAM) != NULL) {
      gcCheatApplied = true;
      if (gcActiveAspect && core.cheat_set) {
        core.cheat_set(0, true, xd_169_code());
        fprintf(stderr, "GameCube: XD 16:9 code on\n");
        fflush(stderr);
      }
    }
    uint64_t t = SDL_GetPerformanceCounter();
    if (rewinding) {
      muted = true;
      if (rewind_pop())
        core.run();
      else
        rewinding = false;
#ifdef PD_RETROACHIEVEMENTS
      pd_ra_frame(true); // no checks while the game runs its history backwards
#endif
    } else {
#ifdef PD_RETROACHIEVEMENTS
      if (coreCheatsSaid || frames % 60 == 59) {
        const bool gc = gcCheatApplied && gcActiveAspect;
        const bool cheatsNow = coreCheatsSaid ? gc || coreCheats : cheats_loaded_now(gc);
        const bool now = cheatsNow || coreShinyOdds;
        if (now != raCheats && pd_ra_game_loaded())
          notice(!now ? "Achievements back on"
                      : cheatsNow ? "Achievements paused: cheats are on" : "Achievements paused: SHINY ODDS is raised");
        raCheats = now;
      }
#endif
      for (int i = 0; i < runs && running; i++) {
        core.run();
#ifdef PD_RETROACHIEVEMENTS
        pd_ra_frame(raCheats); // idle while a cheat is loaded: no unlocks with one in
#endif
        wheelSteps = 0; // the core has read this frame's notches
        secWheelSteps = 0;
        if (modifierPulse && --pulseLeft <= 0) {
          gameKeys &= ~joypad(modifierPulse);
          modifierPulse = 0;
        }
        if (hostSet.rewind && !noRewind && ++rewindTick >= rewindEvery) { // rewind_push sets the spacing from its cost
          rewindTick = 0;
          rewind_push();
        }
      }
    }
    emuMs = (double)(SDL_GetPerformanceCounter() - t) * 1000.0 / SDL_GetPerformanceFrequency() / (runs > 0 ? runs : 1);
#ifdef PD_RETROACHIEVEMENTS
    {
      const char *raPopup = pd_ra_popup();
      if (raPopup)
        notice(raPopup);
    }
#endif
    // Apply any SINGLE SCREEN / SWAP SCREENS change requested from inside a core's companion SETTINGS safely outside core.run().
    if (pendingDualSingle >= 0)
      dual_set_single_screen(pendingDualSingle != 0);
    if (pendingDualSwap >= 0)
      dual_set_swap(pendingDualSwap != 0);
    pendingDualSingle = pendingDualSwap = -1;
    if (coreRestarted) { // the steps back lead into the play before it, and the achievements' counts are that play's
      coreRestarted = false;
      rewind_clear();
#ifdef PD_RETROACHIEVEMENTS
      pd_ra_reset();
#endif
    }
    // A host row pressed in the companion's SETTINGS (PD_ENV_FRONT_ROWS), as the menu's own row does.
    if (frontPress >= 0) {
      const int row = frontPress;
      frontPress = -1;
      switch (row) {
      case FRONT_SWAP:
        hostSet.swapAB = swapFace = !hostSet.swapAB;
        ctl_swap_faces();
        held = 0;
        host_save();
        break;
      case FRONT_FFSPEED:
        hostSet.ffSpeed = hostSet.ffSpeed == 0 ? 2 : hostSet.ffSpeed >= 8 ? 0 : hostSet.ffSpeed + 1;
        host_save();
        break;
      case FRONT_REWIND:
        hostSet.rewind = !hostSet.rewind;
        if (!hostSet.rewind)
          rewind_clear();
        host_save();
        break;
      case FRONT_LCD:
        hostSet.lcd = !hostSet.lcd;
        host_save();
        break;
      case FRONT_KEYBOARD:
        menuOpen = frontPage = kbPage = true;
        hkPage = false;
        kb_menu_open();
        held = pressed = 0; // the A that chose it isn't the page's
        break;
      case FRONT_FULLSCREEN:
        window_set_fullscreen(!window_is_fullscreen());
        break;
      case FRONT_SINGLE_SCREEN:
        dual_set_single_screen(!hostSet.singleScreen);
        notice(hostSet.singleScreen ? "Single screen on" : "Dual screen on");
        break;
      case FRONT_SWAP_SCREENS:
        dual_set_swap(!hostSet.swapScreens);
        notice(hostSet.swapScreens ? "Screens swapped" : "Screens normal");
        break;
      case FRONT_CLOSE: // "SURE?" first, as WINGS' button; then the menu's QUIT
        if (frontCloseUntil && !SDL_TICKS_PASSED(SDL_GetTicks(), frontCloseUntil))
          coreShutdown = true;
        else
          frontCloseUntil = SDL_GetTicks() + 4000;
        break;
      case FRONT_HOTKEYS:
        menuOpen = frontPage = hkPage = true;
        kbPage = false;
        pd_menu_init(&hkMenu, "HOTKEYS", hkPtrs, HK_ACTIONS + 1);
        hkMenu.overlay = true;
        held = pressed = 0;
        break;
      }
    }
    if (++frames % 120 == 0)
      sram_write(sav, &sramCopy, true);
#ifdef POCKET_DISCORD
    if (hostSet.discord) { // the list's name for the game, else the companion's (one it knows), with the place it reads
      const char *known = library_status_name(path);
      if (!known && gameStatus.title[0] && strcmp(gameStatus.title, "Unknown game"))
        known = gameStatus.title;
      if (known || frames > 600) // a moment for the companion to say which game it is
        discord_playing(known, gameStatus.place, openedAt);
      discord_tick(SDL_GetTicks());
    }
#endif
    if (resumePending && frames == 1 && state_file(resumeState, false))
      notice("Resumed where you left off");
    if (hostSet.tips && !maxFrames && frames == 180)
      host_tip();
    if (!runs)
      audio_repeat_last(); // a slow GAME SPEED turn: no new frame, so its sound plays again
#ifdef POCKET_CLOUD
    cloud_host_playing(); // a copy of the save every 10 minutes when it changed; the "open on" lease
#endif
#ifdef PD_SWITCH
    if (dsGame && frames == 600)
      pd_switch_ds_running(); // 10 s in: the core got going
    if (dsGame && frames % 600 == 0)
      pd_switch_boost_check(); // docking sets the clocks again
#endif
#ifdef POCKET_PC_GAMES
    if (pcGame)
      pc_test_cheat(frames);
#endif
    present_game(NULL);
    char testShot[PATH_MAX + 128];
    if (shot && shot_tick(frames)) { // POCKET_SHOTS="600,900": <shot>.600.png and so on, for tests
      char at[PATH_MAX + 32];
      snprintf(at, sizeof at, "%s.%d.png", shot, frames);
      capture(at);
    }
    if (pd_test_run_shot(frames, testShot, sizeof testShot) && !capture(testShot))
      fprintf(stderr, "test run: no picture at frame %d\n", frames);
    if (maxFrames && frames >= maxFrames) {
      perf_frame(frameStart, hz); // the last frame is timed too
      if (!capture_screens(shot))
        appError = 1;
      break;
    }
    uint64_t now = SDL_GetPerformanceCounter(), f = SDL_GetPerformanceFrequency();
    pacing_check((double)(now - lastFrame) * 1000.0 / f);
    lastFrame = now;
    audio_trim(hz, vsyncPaced ? screenHz : hz);
    if (!vsyncPaced && !maxFrames) {
      due += (uint64_t)(f / hz);
      if (now < due)
        SDL_Delay((Uint32)((due - now) * 1000 / f));
      else if (now - due > f / 10)
        due = now; // far behind (a stall): start again rather than run to catch up
    }
    perf_frame(frameStart, hz);
  }
  pacing_end();
  sram_write(sav, &sramCopy, true);
  state_undo_clear(ss);
  const bool resumeSaved = hostSet.resume && !maxFrames && frames > 0 && state_file(resumeState, true);
  free(sramCopy.data);
#ifdef POCKET_CLOUD
#ifdef PD_RETROACHIEVEMENTS
  cloud_host_achievements(cloud_ach_now()); // its RetroAchievements beside it, while the set is still loaded
#endif
  cloud_host_after(); // the save as the game left it goes up, in the background
#endif
#ifdef PD_SWITCH
  pd_switch_exit_watch(true); // the save is on the card: the core's closing down is watched
  if (dsGame) {
    pd_switch_ds_running(); // ended normally
    pd_switch_boost(false);
  }
#endif
  rewind_clear();
#ifdef PD_RETROACHIEVEMENTS
  pd_ra_game_stop();
#endif
  web_clear_frame(); // no companion of this game's stays on the page after it closes
  memset(&secMsg, 0, sizeof secMsg);
  secPixelsW = secPixelsH = 0;
  secPixelsDirty = false;
  secPtrHeld = secPtrDown = secBtnHeld = secToggleRequested = false;
  secPtrPulse = secWheelSteps = 0;
  pendingDualSingle = pendingDualSwap = -1;
  core.unload_game();
  hw_close();
#ifdef POCKET_VULKAN
  hwvk_stop(); // after the core has let go of its renderer, before its library goes
#endif
  compActive = compPending = compHave = false;
  core.deinit();
  dlclose(core.dl);
  memset(&core, 0, sizeof core);
  // The resume state's stamp of the save as the game left it, once the core has written its last (armGBA writes a
  // pair file's saves itself as it closes): resume_matches_save.
  if (resumeSaved)
    resume_stamp_write(resumeState, sav, pairFile ? path : NULL);
  coreIsDolphin = false;
  coreIsN3ds = false;
  coreIsDs = false;
  free(rom);
  if (audio)
    SDL_ClearQueuedAudio(audio);
  muted = false;
  held = pressed = 0;
#ifdef PD_SWITCH
  pd_switch_exit_watch(false);
#endif
}

// By the file name, whichever folder it is in.
static const char *base_name(const char *p) {
  const char *s = strrchr(p, '/');
  return s ? s + 1 : p;
}
/* ---- the library (library.c): the host's own SETTINGS rows, and its canvases and covers on the screen ---- */
static bool libraryKeyboard; // the game list's KEYBOARD row was picked: its loop opens the page
#ifdef POCKET_CLOUD
static bool libraryCloud; // the CLOUD SYNC row was picked: the same
#endif
/* The host's own SETTINGS rows: the ones every host has, SHARED SAVES only with folders to share with (sharedFound),
 * FULLSCREEN on a desktop (windowedHost), then the two folder rows. libRows maps the library's row number to the row it
 * is. */
enum { HR_LCD, HR_FF, HR_REWIND, HR_SHARED, HR_AB, HR_VOLUME, HR_MUTE, HR_KEYBOARD, HR_CONTROLLER, HR_FULLSCREEN, HR_UI_SIZE, HR_SINGLE_SCREEN, HR_SWAP_SCREENS, HR_ROMS_FOLDER, HR_SAVES_FOLDER, HR_CLOUD, HR_DISCORD, HR_WEB, HR_WEB_OPEN, HR_WEB_COPY, HR_COUNT };
static bool sharedFound;
static int libRows[HR_COUNT], libRowCount;
static int lib_rows_build(void) {
  libRowCount = 0;
  for (int r = HR_LCD; r <= HR_CONTROLLER; r++)
    if (r != HR_SHARED || sharedFound)
      libRows[libRowCount++] = r;
  if (windowedHost && !handheldFullscreen)
    libRows[libRowCount++] = HR_FULLSCREEN, libRows[libRowCount++] = HR_UI_SIZE;
  if (hasDualScreen) {
    libRows[libRowCount++] = HR_SINGLE_SCREEN;
    if (!hostSet.singleScreen)
      libRows[libRowCount++] = HR_SWAP_SCREENS;
  }
  libRows[libRowCount++] = HR_ROMS_FOLDER;
  libRows[libRowCount++] = HR_SAVES_FOLDER;
#ifdef POCKET_CLOUD
  if (cloud_host_available())
    libRows[libRowCount++] = HR_CLOUD;
#endif
#ifdef POCKET_DISCORD
  if (discord_available())
    libRows[libRowCount++] = HR_DISCORD;
#endif
#ifndef PD_SWITCH // the Switch build stays offline
  libRows[libRowCount++] = HR_WEB;
  if (hostSet.web) { // on: the page itself, and its address for a phone
    libRows[libRowCount++] = HR_WEB_OPEN;
    libRows[libRowCount++] = HR_WEB_COPY;
  }
#endif
  return libRowCount;
}
static int lib_row(int row) { return row >= 0 && row < libRowCount ? libRows[row] : row; }
static bool libraryController; // its CONTROLLER row was picked: the loop opens that page
/* A file or a folder in the computer's own window (pick.h), the list drawn on behind it where this thread waits. */
static void pick_idle(void) {
  SDL_PumpEvents();
  SDL_FlushEvents(SDL_KEYDOWN, SDL_MOUSEWHEEL); // what's typed or clicked meanwhile isn't the list's
  library_present(NULL);
}
static const char *pick_any(const char *title, int kind, const char *start) {
  const char *got = pd_pick(title, kind, start, pick_idle);
  SDL_PumpEvents();
  SDL_FlushEvents(SDL_KEYDOWN, SDL_MOUSEWHEEL);
  held = pressed = 0;
  libraryClick = pointerHeld = false;
  libraryWheel = 0;
  return got;
}
static const char *pick_save_file(const char *title) { return pick_any(title, LIB_PICK_SAVE, NULL); }
static const char *pick_cover_file(const char *title) { return pick_any(title, LIB_PICK_PICTURE, NULL); }
static const char *pick_pack_file(const char *title) { return pick_any(title, LIB_PICK_ZIP, NULL); }
static bool libraryReload;   // a folder changed: the loop rescans and opens the list again
static int libraryFolderPick; // the SETTINGS row picked (HR_ROMS_FOLDER / HR_SAVES_FOLDER), 0 = none
// SAVE FOLDER (a game's menu): the browser's third target, for the game at folderGameRom.
#define FOLDER_GAME_SAVES (HR_COUNT + 1)
static char folderGameRom[PATH_MAX];
static bool folderPage;       // the folder browser over the game list
static int folderTarget;      // HR_ROMS_FOLDER or HR_SAVES_FOLDER
static char folderCwd[PATH_MAX];
static bool folderDrivesPage; // the list of drives, opened by .. at a drive's top
/* The folder browser's rows: USE THIS FOLDER, DEFAULT and .., the folders (a name is at most 255 bytes on every file
 * system the host reads), then the drives. A folder with more subfolders than there are rows lists as many as fit. */
#define FOLDER_ROWS 1024
#define FOLDER_NAME 264
static char folderRows[FOLDER_ROWS][FOLDER_NAME];
static const char *folderPtrs[FOLDER_ROWS];
static unsigned char folderKinds[FOLDER_ROWS]; // 0 USE, 1 up, 2 folder, 3 drive, 4 unreadable, 5 default, 6 the computer's own window
static char folderDrives[FOLDER_ROWS];
static struct pd_menu folderMenu;

static bool path_parent(const char *path, char *out) {
  char tmp[PATH_MAX];
  snprintf(tmp, sizeof tmp, "%s", path);
  size_t n = strlen(tmp);
  if (!n || (n == 1 && tmp[0] == '/') || (n == 3 && tmp[1] == ':' && tmp[2] == '/'))
    return false;
  while (n > 1 && tmp[n - 1] == '/')
    tmp[--n] = 0;
  char *slash = strrchr(tmp, '/');
  if (!slash)
    return false;
  if (slash == tmp) {
    snprintf(out, PATH_MAX, "/");
    return true;
  }
  *slash = 0;
  if (tmp[1] == ':' && !tmp[2]) {
    tmp[2] = '/';
    tmp[3] = 0;
  }
  snprintf(out, PATH_MAX, "%s", tmp);
  return true;
}
static int folder_name_cmp(const void *a, const void *b) {
  return strcasecmp((const char *)a, (const char *)b);
}
static void folder_row(int *count, const char *label, unsigned kind, char drive) {
  if (*count >= FOLDER_ROWS)
    return;
  snprintf(folderRows[*count], sizeof folderRows[*count], "%s", label);
  folderPtrs[*count] = folderRows[*count];
  folderKinds[*count] = (unsigned char)kind;
  folderDrives[*count] = drive;
  (*count)++;
}
static void folder_add_drives(int *count) {
#ifdef _WIN32
  DWORD drives = GetLogicalDrives();
  for (int i = 0; i < 26; i++)
    if (drives & (1u << i)) {
      char label[32];
      snprintf(label, sizeof label, "%.24s %c:", pd_tr("DRIVE"), 'A' + i); // a row pd_menu shows as it is
      folder_row(count, label, 3, (char)('A' + i));
    }
#else
  (void)count;
#endif
}
static const char *folder_title(void) {
  return folderTarget == HR_ROMS_FOLDER ? "ROMS FOLDER" : folderTarget == FOLDER_GAME_SAVES ? "SAVE FOLDER" : "SAVES FOLDER";
}
static void folder_page_list(void) {
  int count = 0;
  if (folderDrivesPage) {
    folder_row(&count, "DEFAULT", 5, 0);
    folder_add_drives(&count);
    pd_menu_init(&folderMenu, folder_title(), folderPtrs, count);
    folderMenu.fixed = 1;
    folderMenu.overlay = true;
    return;
  }
  folder_row(&count, "USE THIS FOLDER", 0, 0);
  folder_row(&count, "DEFAULT", 5, 0);
  folder_row(&count, "..", 1, 0); // every folder, a drive's top included: it opens the drive list there
  DIR *d = opendir(folderCwd);
  if (d) {
    // Every subfolder (as many as there are rows, keeping room for the drives), sorted by name once all are read.
    const int first = count, last = FOLDER_ROWS - 26;
    struct dirent *e;
    while ((e = readdir(d)) && count < last) {
      if (!strcmp(e->d_name, ".") || !strcmp(e->d_name, ".."))
        continue;
      char child[PATH_MAX];
      struct stat st;
      if (!path_child(child, sizeof child, folderCwd, e->d_name) || stat(child, &st) || !S_ISDIR(st.st_mode))
        continue; // (d_type is missing in MinGW's dirent)
      folder_row(&count, e->d_name, 2, 0);
    }
    closedir(d);
    // Only the names move: every row here is a folder, and each pointer still names its own row.
    qsort(folderRows[first], (size_t)(count - first), sizeof folderRows[0], folder_name_cmp);
  } else {
    folder_row(&count, "(cannot open this folder)", 4, 0);
  }
  folder_add_drives(&count);
  pd_menu_init(&folderMenu, folder_title(), folderPtrs, count);
  folderMenu.fixed = 3; // USE THIS FOLDER, DEFAULT and .. stay above the scrolling folders
  folderMenu.overlay = true;
}
static void folder_page_choose(void);
/* The folder asked for in the computer's own window, then used as USE THIS FOLDER is. */
static void folder_window(void) {
  folderPage = false;
  const char *got = pick_any(pd_tr(folderTarget == HR_ROMS_FOLDER ? "Pick the folder your games are in"
                                   : folderTarget == FOLDER_GAME_SAVES ? "Pick the folder for this game's save" : "Pick the folder your saves go in"),
                             LIB_PICK_FOLDER, folderCwd);
  if (!got)
    return;
  snprintf(folderCwd, sizeof folderCwd, "%s", got);
  path_normalize(folderCwd);
  folder_page_choose();
}
static void folder_page_open(int row) {
  folderTarget = row;
  folderDrivesPage = false;
  const char *current = row == HR_ROMS_FOLDER ? romsDir : savesDir;
  char own[PATH_MAX];
  char gameName[256];
  if (row == FOLDER_GAME_SAVES && !rom_save_name(folderGameRom, savesDir, gameName, sizeof gameName))
    snprintf(gameName, sizeof gameName, "%s", pd_base_name(folderGameRom));
  if (row == FOLDER_GAME_SAVES && pd_game_save_folder(savesDir, gameName, own, sizeof own))
    current = own; // the game's own folder, where it has one
  snprintf(folderCwd, sizeof folderCwd, "%s", current);
  path_normalize(folderCwd);
  DIR *d = opendir(folderCwd);
  if (d)
    closedir(d);
  else {
    snprintf(folderCwd, sizeof folderCwd, "%s", root);
    path_normalize(folderCwd);
  }
  if (pd_pick_available()) {
    // The computer's own window. A folder of the player's already: first whether another one, or the default again.
    const bool custom = row == FOLDER_GAME_SAVES ? current == own : row == HR_ROMS_FOLDER ? hostSet.romDir[0] != 0 : hostSet.saveDir[0] != 0;
    if (!custom) {
      folder_window();
      return;
    }
    int count = 0;
    folder_row(&count, "CHOOSE A FOLDER", 6, 0);
    folder_row(&count, "DEFAULT", 5, 0);
    folder_row(&count, "CANCEL", 7, 0);
    pd_menu_init(&folderMenu, folder_title(), folderPtrs, count);
    folderMenu.overlay = true;
    folderPage = true;
    return;
  }
  folderPage = true;
  folder_page_list();
}
static void folder_page_up(void) {
  if (pd_pick_available()) {
    folderPage = false;
    return;
  }
  if (folderDrivesPage) {
    folderPage = false;
    return;
  }
  char parent[PATH_MAX];
  if (!path_parent(folderCwd, parent)) {
    folderDrivesPage = true;
    folder_page_list();
    return;
  }
  snprintf(folderCwd, sizeof folderCwd, "%s", parent);
  folder_page_list();
}
/* The companion's settings (settings.ini, FLIGHT AREA's maps) live in <save folder>/pokedaisy, where the cores read
 * them: a new save folder without one gets a copy of the old folder's, so a move doesn't start every setting over.
 * A folder that has its own keeps it (the player kept saves there before). */
static void carry_settings(const char *fromSaves, const char *toSaves) {
  char from[PATH_MAX + 16], to[PATH_MAX + 16];
  if (!path_child(from, sizeof from, fromSaves, "pokedaisy") || !path_child(to, sizeof to, toSaves, "pokedaisy") ||
      !strcmp(from, to) || exists(to))
    return;
  DIR *d = opendir(from);
  if (!d)
    return;
  pd_mkdir(to);
  struct dirent *e;
  int copied = 0;
  while ((e = readdir(d))) {
    char src[PATH_MAX + 16], dst[PATH_MAX + 16];
    struct stat st;
    if (e->d_name[0] == '.' || !path_child(src, sizeof src, from, e->d_name) ||
        !path_child(dst, sizeof dst, to, e->d_name) || stat(src, &st) || !S_ISREG(st.st_mode))
      continue;
    size_t n;
    unsigned char *data = read_file(src, &n, 16u << 20);
    if (data && write_file(dst, data, n, true))
      copied++;
    free(data);
  }
  closedir(d);
  fprintf(stderr, "Settings: %d file(s) copied from %s to %s\n", copied, from, to);
}
/* SAVE FOLDER picked ([folder]) or DEFAULT (NULL) for the game at folderGameRom. Its save is copied into the new place
 * when that has none (never moved: the save it had stays where it was, as Android's SAVE FOLDER does). */
static void game_save_folder_set(const char *folder) {
  folderPage = false;
  char before[PATH_MAX * 2], after[PATH_MAX * 2], name[256];
  if (!rom_save_name(folderGameRom, savesDir, name, sizeof name))
    snprintf(name, sizeof name, "%s", pd_base_name(folderGameRom));
  pd_save_path_named(savesDir, folderGameRom, name, before, sizeof before);
  if (!pd_set_game_save_folder(savesDir, name, folder)) {
    notice("Couldn't keep the save folder");
    return;
  }
  pd_save_path_named(savesDir, folderGameRom, name, after, sizeof after);
  if (strcmp(before, after) && exists(before) && !exists(after)) {
    size_t n = 0;
    unsigned char *data = read_file(before, &n, 64u << 20);
    bool ok = data && n && write_file(after, data, n, true);
    free(data);
    if (!ok)
      notice("The save couldn't be copied there");
  }
  libraryReload = true;
  notice(folder ? "Save folder set for this game" : "Save folder set to default");
}
void host_pick_game_save_folder(const char *romPath);
void host_pick_game_save_folder(const char *romPath) {
  snprintf(folderGameRom, sizeof folderGameRom, "%s", romPath ? romPath : "");
  if (*folderGameRom)
    libraryFolderPick = FOLDER_GAME_SAVES; // the loop opens the browser over the list
}
static void folder_page_choose(void) {
  if (folderTarget == FOLDER_GAME_SAVES) {
    game_save_folder_set(folderCwd);
    return;
  }
  if (folderTarget == HR_ROMS_FOLDER) {
    snprintf(romsDir, sizeof romsDir, "%s", folderCwd);
    snprintf(hostSet.romDir, sizeof hostSet.romDir, "%s", folderCwd);
  } else {
    carry_settings(savesDir, folderCwd);
    snprintf(savesDir, sizeof savesDir, "%s", folderCwd);
    snprintf(hostSet.saveDir, sizeof hostSet.saveDir, "%s", folderCwd);
    path_beside(statesDir, sizeof statesDir, savesDir, "states");
    path_normalize(savesDir);
    path_normalize(statesDir);
    pd_mkdir(savesDir);
    pd_mkdir(statesDir);
  }
  host_save();
  folderPage = false;
  libraryReload = true;
  notice(folderTarget == HR_ROMS_FOLDER ? "ROM folder changed" : "Save folder changed");
}
static void folder_page_default(void) {
  if (folderTarget == FOLDER_GAME_SAVES) {
    game_save_folder_set(NULL);
    return;
  }
  if (folderTarget == HR_ROMS_FOLDER) {
    hostSet.romDir[0] = 0;
    path_child(romsDir, sizeof romsDir, root, "roms");
    path_normalize(romsDir);
    pd_mkdir(romsDir);
  } else {
    hostSet.saveDir[0] = 0;
    char old[PATH_MAX];
    snprintf(old, sizeof old, "%s", savesDir);
    path_child(savesDir, sizeof savesDir, root, "saves");
    path_normalize(savesDir);
    pd_mkdir(savesDir);
    carry_settings(old, savesDir);
    path_child(statesDir, sizeof statesDir, root, "states");
    path_normalize(savesDir);
    path_normalize(statesDir);
    pd_mkdir(savesDir);
    pd_mkdir(statesDir);
  }
  host_save();
  folderPage = false;
  libraryReload = true;
  notice(folderTarget == HR_ROMS_FOLDER ? "ROM folder set to default" : "Save folder set to default");
}
static void folder_page_enter(void) {
  int row = folderMenu.selected;
  if (row < 0 || row >= folderMenu.count)
    return;
  if (folderKinds[row] == 0)
    folder_page_choose();
  else if (folderKinds[row] == 6)
    folder_window();
  else if (folderKinds[row] == 7)
    folderPage = false;
  else if (folderKinds[row] == 5)
    folder_page_default();
  else if (folderKinds[row] == 1)
    folder_page_up();
  else if (folderKinds[row] == 2) {
    char next[PATH_MAX];
    if (!path_child(next, sizeof next, folderCwd, folderRows[row]))
      return; // past PATH_MAX: not a folder the host could open
    path_normalize(next);
    snprintf(folderCwd, sizeof folderCwd, "%s", next);
    folderDrivesPage = false;
    folder_page_list();
  } else if (folderKinds[row] == 3) {
    snprintf(folderCwd, sizeof folderCwd, "%c:/", folderDrives[row]);
    folderDrivesPage = false;
    folder_page_list();
  }
}
static void folder_page_keys(void) {
  if (down(UP))
    pd_menu_move(&folderMenu, -1);
  if (down(DOWN))
    pd_menu_move(&folderMenu, 1);
  if (down(A))
    folder_page_enter();
  else if (down(B))
    folder_page_up();
  else if (down(MENU))
    folderPage = false;
}

static const char *lib_label(int row) {
  static const char *const LABELS[] = {[HR_LCD] = "LCD FILTER",       [HR_FF] = "FF SPEED",
                                       [HR_REWIND] = "REWIND",        [HR_SHARED] = "SHARED SAVES",
                                       [HR_AB] = "A/B BUTTONS",       [HR_VOLUME] = "GAME VOLUME",
                                       [HR_MUTE] = "MUTE GAME",       [HR_WEB] = "WEB COMPANION",
                                       [HR_WEB_OPEN] = "OPEN IN A BROWSER", [HR_WEB_COPY] = "COPY ITS ADDRESS",
                                       [HR_UI_SIZE] = "INTERFACE SIZE",
                                       [HR_KEYBOARD] = "KEYBOARD",    [HR_CONTROLLER] = "CONTROLLER",
                                       [HR_FULLSCREEN] = "FULLSCREEN",
                                       [HR_SINGLE_SCREEN] = "SINGLE SCREEN",
                                       [HR_SWAP_SCREENS] = "SWAP SCREENS",
                                       [HR_ROMS_FOLDER] = "ROMS FOLDER", [HR_SAVES_FOLDER] = "SAVES FOLDER",
                                       [HR_CLOUD] = "CLOUD SYNC",     [HR_DISCORD] = "DISCORD STATUS"};
  return LABELS[lib_row(row)];
}
static const char *lib_group(int row) {
  row = lib_row(row);
  if (row == HR_ROMS_FOLDER || row == HR_SAVES_FOLDER || row == HR_SHARED)
    return "FOLDERS";
  if (row == HR_VOLUME || row == HR_MUTE)
    return "SOUND";
  if (row == HR_WEB || row == HR_WEB_OPEN || row == HR_WEB_COPY || row == HR_CLOUD || row == HR_DISCORD)
    return "ONLINE";
  return row == HR_LCD || row == HR_FULLSCREEN || row == HR_UI_SIZE || row == HR_SINGLE_SCREEN || row == HR_SWAP_SCREENS ? "SCREEN" : row < HR_SHARED ? "FF / SPEED" : "CONTROLS";
}
static void lib_value(int row, char *out, int len) {
  row = lib_row(row);
  if (row == HR_LCD)
    snprintf(out, (size_t)len, "%s", hostSet.lcd ? "ON" : "OFF");
  else if (row == HR_VOLUME)
    snprintf(out, (size_t)len, "%d%%", hostSet.volume);
  else if (row == HR_MUTE)
    snprintf(out, (size_t)len, "%s", hostSet.muted ? "ON" : "OFF");
  else if (row == HR_WEB)
    snprintf(out, (size_t)len, "%s", hostSet.web ? "ON" : "OFF");
  else if (row == HR_WEB_OPEN)
    snprintf(out, (size_t)len, "OPEN");
  else if (row == HR_WEB_COPY)
    snprintf(out, (size_t)len, "%s", web_address());
  else if (row == HR_UI_SIZE)
    snprintf(out, (size_t)len, "%s", hostSet.uiSize < 0 ? "SMALL" : hostSet.uiSize ? "LARGE" : "NORMAL");
  else if (row == HR_DISCORD)
    snprintf(out, (size_t)len, "%s", hostSet.discord ? "ON" : "OFF");
  else if (row == HR_FF && hostSet.ffSpeed)
    snprintf(out, (size_t)len, "%dx", hostSet.ffSpeed);
  else if (row == HR_FF)
    snprintf(out, (size_t)len, "MAX");
  else if (row == HR_REWIND)
    snprintf(out, (size_t)len, "%s", hostSet.rewind ? "ON" : "OFF");
  else if (row == HR_SHARED)
    snprintf(out, (size_t)len, "%s", hostSet.sharedSaves ? "ON" : "OFF");
  else if (row == HR_AB)
    snprintf(out, (size_t)len, "%s", hostSet.swapAB ? "SWAPPED" : "NORMAL");
  else if (row == HR_FULLSCREEN)
    snprintf(out, (size_t)len, "%s", window_is_fullscreen() ? "ON" : "OFF");
  else if (row == HR_SINGLE_SCREEN)
    snprintf(out, (size_t)len, "%s", hostSet.singleScreen ? "ON" : "OFF");
  else if (row == HR_SWAP_SCREENS)
    snprintf(out, (size_t)len, "%s", hostSet.swapScreens ? "ON" : "OFF");
#ifdef POCKET_CLOUD
  else if (row == HR_CLOUD)
    cloud_host_value(out, len);
#endif
  else if (row == HR_ROMS_FOLDER || row == HR_SAVES_FOLDER) {
    const char *custom = row == HR_ROMS_FOLDER ? hostSet.romDir : hostSet.saveDir;
    if (!custom[0]) {
      snprintf(out, (size_t)len, "DEFAULT");
      return;
    }
    const char *path = row == HR_ROMS_FOLDER ? romsDir : savesDir;
    const char *tail = strrchr(path, '/');
    tail = tail ? tail + 1 : path;
    if (!*tail)
      tail = path;
    snprintf(out, (size_t)len, "%.18s", tail);
  }
  else
    snprintf(out, (size_t)len, "EDIT");
}
static struct lib_host libraryHost;
static void lib_step(int row, int dir) {
  row = lib_row(row);
  if (row == HR_LCD)
    hostSet.lcd = !hostSet.lcd;
  else if (row == HR_VOLUME) {
    // 20% ... 100%, the companion's GAME VOLUME steps, either way round.
    int idx = hostSet.volume / 20 - 1; // 0..4
    idx = ((idx < 0 ? 0 : idx > 4 ? 4 : idx) + dir + 5) % 5;
    hostSet.volume = (idx + 1) * 20;
  }
  else if (row == HR_MUTE)
    hostSet.muted = !hostSet.muted;
#ifdef POCKET_DISCORD
  else if (row == HR_DISCORD)
    discord_enable(hostSet.discord = !hostSet.discord);
#endif
  else if (row == HR_WEB) {
    hostSet.web = !hostSet.web;
    if (hostSet.web) {
      if (!web_start()) {
        hostSet.web = false;
        library_say("The web companion couldn't start: its port is busy");
      }
    } else
      web_stop();
    libraryHost.settings = lib_rows_build(); // its two rows come and go with it
  } else if (row == HR_WEB_OPEN) {
    if (!open_url(web_url()))
      library_say("No browser to open it in: copy the address instead");
    return;
  } else if (row == HR_WEB_COPY) {
    library_say(SDL_SetClipboardText(web_url()) ? "Couldn't copy the address" : "The address is copied");
    return;
  } else if (row == HR_UI_SIZE) {
    hostSet.uiSize = (hostSet.uiSize + 1 + dir + 3) % 3 - 1;
  } else if (row == HR_FF) {
    // MAX, 2x ... 8x, round.
    int v = hostSet.ffSpeed >= 8 ? 7 : hostSet.ffSpeed ? hostSet.ffSpeed - 1 : 0; // 0 MAX, 1..7 = 2x..8x
    v = (v + dir + 8) % 8;
    hostSet.ffSpeed = v ? v + 1 : 0;
  } else if (row == HR_REWIND)
    hostSet.rewind = !hostSet.rewind;
  else if (row == HR_SHARED) {
    hostSet.sharedSaves = !hostSet.sharedSaves;
    shared_saves_use(hostSet.sharedSaves);
    library_saves();
  } else if (row == HR_AB) {
    hostSet.swapAB = swapFace = !hostSet.swapAB;
    ctl_swap_faces();
  }
  else if (row == HR_FULLSCREEN) {
    window_set_fullscreen(!window_is_fullscreen()); // saves it
    return;
  } else if (row == HR_SINGLE_SCREEN) {
    dual_set_single_screen(!hostSet.singleScreen);
    return;
  } else if (row == HR_SWAP_SCREENS) {
    dual_set_swap(!hostSet.swapScreens);
    return;
  } else if (row == HR_ROMS_FOLDER || row == HR_SAVES_FOLDER) {
    libraryFolderPick = row;
    return;
  } else if (row == HR_CONTROLLER) {
    libraryController = true; // the loop opens the page over the list
    return;
#ifdef POCKET_CLOUD
  } else if (row == HR_CLOUD) {
    libraryCloud = true; // the loop opens the page over the list
    return;
#endif
  } else {
    libraryKeyboard = true; // the loop opens the page over the list
    return;
  }
  host_save();
}
#ifndef POCKET_VERSION
#define POCKET_VERSION "dev"
#endif
#ifndef POCKET_BUILD
#define POCKET_BUILD 0
#endif
/* SETTINGS FILE's IMPORT (settings_file.h) wrote the files back: host.ini read again (so a later write keeps them),
 * then this program starts over, as the app does. The Switch's loader starts the .nro again once the game list closes;
 * elsewhere it replaces itself (a packaged Windows app can't: the player is told to). */
static char selfExe[PATH_MAX];
static char **mainArgv;
static bool lib_settings_imported(void) {
  host_load();
#if defined(PD_SWITCH)
  return pd_switch_relaunch(NULL);
#elif defined(PD_UWP)
  return false;
#else
  if (!mainArgv || !mainArgv[0])
    return false;
  // The program and its DATA folder only: a game named on the command line isn't started again.
  static char *args[4];
  int n = 0;
  args[n++] = mainArgv[0];
  for (int i = 1; mainArgv[i]; i++)
    if (!strcmp(mainArgv[i], "--data") && mainArgv[i + 1]) {
      args[n++] = mainArgv[i];
      args[n++] = mainArgv[i + 1];
      break;
    }
  args[n] = NULL;
  fprintf(stderr, "SETTINGS FILE: imported, starting again\n");
  fflush(stderr);
  pd_bug_before_exec();
#ifdef _WIN32
  // _execv joins its arguments with spaces as they are: each one quoted, a path with spaces kept whole.
  static char quoted[3][PATH_MAX + 2];
  for (int i = 0; i < n; i++) {
    snprintf(quoted[i], sizeof quoted[i], "\"%s\"", args[i]);
    args[i] = quoted[i];
  }
  _execv(selfExe[0] ? selfExe : mainArgv[0], (const char *const *)args);
#else
  if (selfExe[0])
    execv(selfExe, args);
  execvp(mainArgv[0], args);
#endif
  return false; // still here: the files are in, the next start reads them
#endif
}
// SHARED SAVES only with folders to share, FULLSCREEN only on a desktop (windowedHost): lib_rows_build counts them.
static void lib_rescan(void) { libraryReload = true; }
static struct lib_host libraryHost = {.settings = HR_CONTROLLER + 1, .label = lib_label, .group = lib_group, .value = lib_value, .step = lib_step,
                                      .pickSave = pick_save_file, .version = PD_DESKTOP_VERSION, .pickCover = pick_cover_file,
                                      .pickSaveFolder = host_pick_game_save_folder, .settingsImported = lib_settings_imported,
                                      .pickPack = pick_pack_file, .pickAny = pick_any, .hasPickers = pd_pick_available,
                                      .rescan = lib_rescan, .busy = lib_busy};

/* The game list's source: the ROM folder (or LocalState's roms), then POCKET_ROM_DIRS. */
static int cmp(const void *a, const void *b);
static char *libPaths[1024];
static int libCount;
/* One folder's games into libPaths from [count]; the folders inside it too, [depth] levels down (DATA/roms: players
 * keep gba / nds / hacks folders there, which the list never opened: a Switch report on 1.7.1-beta.1, its DS games "not
 * detected", and a Windows one). */
static int scan_dir(const char *dir, bool firmware, int depth, int count) {
  DIR *d = opendir(dir);
  struct dirent *e;
  char path[PATH_MAX * 2];
  while (d && (e = readdir(d)) && count < 1024) {
    // Hidden files never: a Mac copying to an SD card leaves a "._<name>.gba" beside each game (its resource fork),
    // which listed as a second game that failed to load (a Steam Deck report on 1.7.0); the Android library skips them too.
    if (e->d_name[0] == '.')
      continue;
    if ((size_t)snprintf(path, sizeof path, "%s/%s", dir, e->d_name) >= sizeof path)
      continue;
    if (!core_for(e->d_name) && !rom_zipped(e->d_name)) {
      struct stat st;
      if (depth > 0 && !stat(path, &st) && S_ISDIR(st.st_mode))
        count = scan_dir(path, firmware, depth - 1, count);
      continue;
    }
    char name[256];
    if (rom_name(path, name, sizeof name) && core_for(name) && (!firmware || pokemon_rom(path, name)))
      libPaths[count++] = strdup(path);
  }
  if (d)
    closedir(d);
  return count;
}
static int scan_roms(void) {
  // The player's own folder, whole: its path never goes through the list's separator. The Switch's is "sdmc:/switch/...",
  // which split at its colon and read as a firmware's folder: only games with a known code were listed, and no folder in it
  // was opened (1.7.1's betas: Boundless Black 2 "not detected", a Discord report from six players).
  int count = scan_dir(romsDir, false, 3, 0);
  const char *more = getenv("POCKET_ROM_DIRS");
  if (!more)
    return count;
#ifdef _WIN32
  const char *dirSep = ";";
#else
  const char *dirSep = ":";
#endif
  char dirs[PATH_MAX * 2];
  snprintf(dirs, sizeof dirs, "%s", more);
  char *save = NULL;
  // The firmware's own folders as they are: they hold every other game too, and their own folders.
  for (char *dir = strtok_r(dirs, dirSep, &save); dir; dir = strtok_r(NULL, dirSep, &save))
    count = scan_dir(dir, true, 0, count);
  return count;
}
static void library_reopen(void) {
  for (int i = 0; i < libCount; i++)
    free(libPaths[i]);
  libCount = scan_roms();
  qsort(libPaths, libCount, sizeof *libPaths, cmp);
  settings_migrate(); // before the library writes its first settings: an old DATA/settings.ini wins
  sharedFound = shared_saves_find() || hostSet.sharedSaves;
  libraryHost.settings = lib_rows_build();
  library_open(libPaths, libCount, root, savesDir, &libraryHost);
#ifdef POCKET_CLOUD
  cloud_host_library(libPaths, libCount, savesDir); // signed in: every game brought in step, in the background
#endif
  for (int i = 0; i < libCount; i++)
    free(libPaths[i]);
  libCount = 0;
}

/* The library at a finer grain than the overlay (its 320x240 is the companion's): about 640x480 on a 1280x960 panel. Its
 * page, then the covers at the screen's own resolution, then a second canvas with the legend and the menus. */
static uint32_t *libraryTopPx;
static int libraryTopBufW, libraryTopBufH;
static SDL_Texture *libraryTopTexture, *coverTextures[1024];
static unsigned coverSerials[1024];
static int libraryTopW, libraryTopH;
/* The same viewport library_present draws: window pixels, the scale, the canvas and its top-left corner. */
/* How many screen pixels a pixel of the list is. In a window it's the display that decides, not the window: the text keeps
 * its size while the window is resized, and only a window too small for the page (560 x 400) steps it down. INTERFACE SIZE
 * is a step either side. A handheld, the Switch and the Deck's Game Mode fill the screen, so there the screen's size does. */
static int library_scale(int width, int height) {
  int fit = width / 560 < height / 400 ? width / 560 : height / 400;
  if (fit < 1)
    fit = 1;
  const char *forced = getenv("POCKET_UI_SCALE"); // a headless test's
  int want = forced ? atoi(forced) : 0;
  if (want <= 0) {
    if (!windowedHost)
      return fit;
    static int display; // the display's height in real pixels, read again as the window moves to another
    static unsigned readAt;
    if (!display || SDL_GetTicks() - readAt > 500) {
      SDL_DisplayMode mode;
      int ww = 0, wh = 0, index = SDL_GetWindowDisplayIndex(window);
      SDL_GetWindowSize(window, &ww, &wh);
      readAt = SDL_GetTicks();
      if (index >= 0 && !SDL_GetDesktopDisplayMode(index, &mode) && mode.h > 0)
        display = wh > 0 ? (int)((long)mode.h * height / wh) : mode.h;
      else if (!display)
        display = height;
    }
    want = display <= 900 ? display / 400 : (display + 327) / 654;
    want += hostSet.uiSize;
  }
  return want < 1 ? 1 : want > fit ? fit : want;
}
static void library_viewport(int *ow, int *oh, int *scale, int *w, int *h, int *x0, int *y0) {
  int width = W, height = H;
  SDL_GetRendererOutputSize(renderer, &width, &height);
  int s = library_scale(width, height);
  // The whole window at that step, rounded up, so the page's background reaches every edge: no black bars.
  int cw = (width + s - 1) / s, ch = (height + s - 1) / s;
  if (!px_reserve(&overlayPx, &overlayBufW, &overlayBufH, cw, ch) ||
      !px_reserve(&libraryTopPx, &libraryTopBufW, &libraryTopBufH, cw, ch)) {
    int mw = overlayBufW < libraryTopBufW ? overlayBufW : libraryTopBufW;
    int mh = overlayBufH < libraryTopBufH ? overlayBufH : libraryTopBufH;
    cw = width / s;
    ch = height / s;
    if (cw > mw) cw = mw;
    if (ch > mh) ch = mh;
  }
  if (cw < 1) cw = 1;
  if (ch < 1) ch = 1;
  *ow = width;
  *oh = height;
  *scale = s;
  *w = cw;
  *h = ch;
  *x0 = (width - cw * s) / 2;
  *y0 = (height - ch * s) / 2;
}
/* A page over the game list (KEYBOARD, CONTROLLER, CLOUD SYNC, the folder browser, the sign-in): a window in the middle of
 * the list's own canvas, its text the list's own size, as tall as its rows when they fit. */
static int keyPageW = 320, keyPageH = 240, keyPageX, keyPageY;
static void key_page_place(const struct pd_menu *page, int w, int h) {
  keyPageW = w - 8 < 400 ? w - 8 : 400;
  keyPageH = 4 + 24 + 4 + 2 * 7 + 4 + (page ? page->count : 10) * 18 + 4; // pd_menu's title, frame and rows
  if (keyPageH > h - 16)
    keyPageH = h - 16;
  keyPageX = (w - keyPageW) / 2;
  keyPageY = (h - keyPageH) / 2;
}
static bool key_page_pointer(int *px, int *py) {
  int ow, oh, s, w, h, x0, y0;
  library_viewport(&ow, &oh, &s, &w, &h, &x0, &y0);
  int cx = (mouseWindowX - x0) / s, cy = (mouseWindowY - y0) / s;
  if (cx < keyPageX || cy < keyPageY || cx >= keyPageX + keyPageW || cy >= keyPageY + keyPageH)
    return false;
  *px = cx - keyPageX;
  *py = cy - keyPageY;
  return true;
}
/* The row a click on the page landed on (then picked), -1 = none. */
static int key_page_row(struct pd_menu *page, int px, int py) {
  pd_menu_touch_canvas(page, px, py, true, keyPageW, keyPageH);
  return pd_menu_touch_canvas(page, px, py, false, keyPageW, keyPageH);
}
/* The wheel over a page: its cursor a row at a time, stopping at both ends. */
static void key_page_wheel(struct pd_menu *page) {
  static int rest;
  rest += libraryWheel;
  int steps = rest / 18;
  rest -= steps * 18;
  if (!steps || !page->count)
    return;
  int to = page->selected - steps;
  page->selected = to < 0 ? 0 : to >= page->count ? page->count - 1 : to;
}
static void library_textures_free(void) {
  for (int i = 0; i < 1024; i++)
    if (coverTextures[i]) {
      SDL_DestroyTexture(coverTextures[i]);
      coverTextures[i] = NULL;
    }
  if (libraryTopTexture)
    SDL_DestroyTexture(libraryTopTexture);
  libraryTopTexture = NULL;
}
static void sec_textures_free(void) {
  if (secSharpTex) {
    SDL_DestroyTexture(secSharpTex);
    secSharpTex = NULL;
  }
  if (secTexture) {
    SDL_DestroyTexture(secTexture);
    secTexture = NULL;
  }
  secTexW = secTexH = 0;
  if (secBarTexture) {
    SDL_DestroyTexture(secBarTexture);
    secBarTexture = NULL;
  }
  secBarTexW = secBarTexH = 0;
  secBarKey[0] = 0;
  if (secLibTexture) {
    SDL_DestroyTexture(secLibTexture);
    secLibTexture = NULL;
  }
  secLibTexW = secLibTexH = 0;
  if (secCoverTex) {
    SDL_DestroyTexture(secCoverTex);
    secCoverTex = NULL;
  }
  secCoverGame = -1;
  secCoverSerial = 0;
}
static void game_textures_free(void) {
  if (frameTexture) {
    SDL_DestroyTexture(frameTexture);
    frameTexture = NULL;
  }
  textureW = textureH = 0;
  if (hudTexture) {
    SDL_DestroyTexture(hudTexture);
    hudTexture = NULL;
  }
  hudTexW = hudTexH = 0;
  if (panelTexture) {
    SDL_DestroyTexture(panelTexture);
    panelTexture = NULL;
  }
  panelTexW = panelTexH = 0;
  if (compTexture) {
    SDL_DestroyTexture(compTexture);
    compTexture = NULL;
  }
  compTexW = compTexH = 0;
  if (overlayTexture) {
    SDL_DestroyTexture(overlayTexture);
    overlayTexture = NULL;
  }
  overlayTexW = overlayTexH = 0;
  if (lcdTexture) {
    SDL_DestroyTexture(lcdTexture);
    lcdTexture = NULL;
  }
  lcdW = lcdH = 0;
  if (statusTexture) {
    SDL_DestroyTexture(statusTexture);
    statusTexture = NULL;
  }
  statusTextureW = 0;
  statusDrawnKey[0] = 0;
  if (filterTexture) {
    SDL_DestroyTexture(filterTexture);
    filterTexture = NULL;
  }
  filterTexW = filterTexH = 0;
  if (closeTex) {
    SDL_DestroyTexture(closeTex);
    closeTex = NULL;
  }
  closeTexKey = 0;
  if (focusBarTexture) {
    SDL_DestroyTexture(focusBarTexture);
    focusBarTexture = NULL;
  }
  focusBarTexW = 0;
  focusBarKey[0] = 0;
  library_textures_free();
}
/* The second screen's window. Its name has "Secondary" in it: ROCKNIX's Sway puts such a window on the device's second
 * panel (RG DS, AYN Thor, AYANEO Pocket DS, Retroid Pocket Duo) and turns that panel on; elsewhere it opens on
 * secondDisplay. Its renderer doesn't wait for the refresh: two windows that both waited would halve the frame rate. */
static void dual_open_panel(void) { // the panel gamescope lends: drawn in memory, then put on it
  int w = 0, h = 0;
  if (!second_panel_open(&w, &h))
    return;
  panelSurface = SDL_CreateRGBSurfaceWithFormat(0, w, h, 32, SDL_PIXELFORMAT_ARGB8888);
  physRen[1] = panelSurface ? SDL_CreateSoftwareRenderer(panelSurface) : NULL;
  if (!physRen[1]) {
    fprintf(stderr, "Dual screen: %s\n", SDL_GetError());
    SDL_FreeSurface(panelSurface);
    panelSurface = NULL;
    panelSecond = hasDualScreen = false;
    second_panel_close();
    return;
  }
  fprintf(stderr, "Dual screen: the second panel is ready (%dx%d)\n", w, h);
}
static void dual_open_second(void) {
  if (!hasDualScreen || splitMode || physRen[1])
    return;
  if (panelSecond) {
    dual_open_panel();
    return;
  }
  const int ndisp = SDL_GetNumVideoDisplays();
  const int other = physWin[0] && SDL_GetWindowDisplayIndex(physWin[0]) == 1 ? 0 : 1;
  const int disp = secondDisplay >= 0 && secondDisplay < ndisp ? secondDisplay : other < ndisp ? other : 0;
  SDL_DisplayMode dm = {0};
  int sw = 640, sh = 480;
  if (SDL_GetCurrentDisplayMode(disp, &dm) == 0 && dm.w > 0 && dm.h > 0)
    sw = dm.w, sh = dm.h;
  const char *secSize = getenv("POCKET_SECOND_WINDOW");
  int fw = 0, fh = 0;
  const bool forcedSize = secSize && sscanf(secSize, "%dx%d", &fw, &fh) == 2 && fw >= 320 && fh >= 240 && fw <= 8192 && fh <= 8192;
  const bool full = dualStartFull && !forcedSize && (ndisp >= 2 || dualBuiltIn);
  const Uint32 fullFlag = windowedHost ? SDL_WINDOW_FULLSCREEN_DESKTOP | SDL_WINDOW_RESIZABLE : SDL_WINDOW_FULLSCREEN;
  const int pos = full ? SDL_WINDOWPOS_UNDEFINED_DISPLAY(disp) : SDL_WINDOWPOS_CENTERED_DISPLAY(disp);
  const int cw = full ? sw : forcedSize ? fw : sw >= 1280 ? 960 : sw >= 640 ? 640 : sw;
  const int ch = full ? sh : forcedSize ? fh : sw >= 1280 && sh >= 900 ? 720 : sh >= 480 ? 480 : sh;
  physWin[1] = SDL_CreateWindow("PokeDaisy Secondary", pos, pos, cw, ch,
                                (full ? fullFlag : SDL_WINDOW_RESIZABLE)
#ifdef __APPLE__
                                    | SDL_WINDOW_ALLOW_HIGHDPI
#endif
  );
  if (!physWin[1]) {
    fprintf(stderr, "Dual screen: could not open secondary window: %s\n", SDL_GetError());
    return;
  }
  if (windowedHost)
    SDL_SetWindowMinimumSize(physWin[1], 320, 240);
  physRen[1] = SDL_CreateRenderer(physWin[1], -1, 0);
  if (!physRen[1]) {
    fprintf(stderr, "Dual screen: could not create secondary renderer: %s\n", SDL_GetError());
    SDL_DestroyWindow(physWin[1]);
    physWin[1] = NULL;
    return;
  }
  SDL_SetRenderDrawColor(physRen[1], 16, 18, 26, 255);
  SDL_RenderClear(physRen[1]);
  SDL_RenderPresent(physRen[1]);
#ifdef __linux__
  // KMSDRM has one swap interval for all its windows, and the last renderer made set it: the game's waits again
  // (SDL_RenderSetVSync came in SDL 2.0.18: looked up at run time, as texture_scale does).
  const char *driver = SDL_GetCurrentVideoDriver();
  int (*setVSync)(SDL_Renderer *, int) = NULL;
  *(void **)&setVSync = dlsym(RTLD_DEFAULT, "SDL_RenderSetVSync");
  if (setVSync && driver && !strcasecmp(driver, "kmsdrm") && physRen[0] && !getenv("POCKET_NO_VSYNC"))
    setVSync(physRen[0], 1);
#endif
  if (physWin[0])
    SDL_RaiseWindow(physWin[0]);
  int ow = 0, oh = 0;
  SDL_GetRendererOutputSize(physRen[1], &ow, &oh);
  fprintf(stderr, "Dual screen: secondary window ready (%dx%d on display %d)\n", ow, oh,
          SDL_GetWindowDisplayIndex(physWin[1]));
}
static void dual_close_second(void) {
  if (!physWin[1] && !physRen[1])
    return;
  if (secRenderer == physRen[1])
    sec_textures_free();
  else if (renderer == physRen[1])
    game_textures_free();
  if (physRen[1]) {
    SDL_DestroyRenderer(physRen[1]);
    physRen[1] = NULL;
  }
  if (physWin[1]) {
    SDL_DestroyWindow(physWin[1]);
    physWin[1] = NULL;
  }
  if (panelSurface) {
    if (second_panel_poll()) // else gamescope took it back, and it's asked for again in a while
      second_panel_close();
    SDL_FreeSurface(panelSurface);
    panelSurface = NULL;
  }
}
static void dual_apply(void) {
  if (panelSurface && !second_panel_poll()) // gamescope took its panel back
    dual_close_second();
  const bool wantSecond = hasDualScreen && !hostSet.singleScreen;
  if (wantSecond && !physRen[1])
    dual_open_second();
  const bool active = dual_active(), swap = screens_swapped() && !splitMode;
  SDL_Window *newGameWin = swap ? physWin[1] : physWin[0];
  SDL_Renderer *newGameRen = swap ? physRen[1] : physRen[0];
  SDL_Window *newSubWin = active && !splitMode ? (swap ? physWin[0] : physWin[1]) : NULL;
  SDL_Renderer *newSubRen = !active ? NULL : splitMode || swap ? physRen[0] : physRen[1];
  if (newGameRen != renderer || newSubRen != secRenderer) {
    game_textures_free();
    sec_textures_free();
    window = newGameWin;
    renderer = newGameRen;
    secWindow = newSubWin;
    secRenderer = newSubRen;
    if (core.run && av.geometry.max_width > 0 && av.geometry.max_height > 0)
      frame_texture();
  }
  secPixelsDirty = secForced = outputChanged = true;
  secPtrHeld = secPtrDown = secBtnHeld = pointerHeld = false; // a press on a screen that has just changed places
  // One screen on a desktop reads the mouse events SDL makes of a touch; two screens, or no window manager, the fingers.
  fingersRead = active || !windowedHost;
  if (!wantSecond && (physWin[1] || physRen[1]))
    dual_close_second();
  else if (!wantSecond && panelSecond)
    second_panel_close(); // still asking for it
  libraryHost.settings = lib_rows_build();
}
static void dual_reopen_second(void) {
  dual_close_second();
  renderer = secRenderer = NULL; // the new one may get the old one's address: dual_apply must not take it for the same
  dual_apply();
}
/* A handheld with two screens of its own under a window manager (the Thor in ArmadaOS's Desktop Mode): both windows fill
 * their screens unless the player picked FULLSCREEN OFF. Wayland has no way to say where an ordinary window goes, so KWin
 * opened both on the same screen; a fullscreen one names its screen. */
static bool dual_starts_full(void) {
  return windowedHost && dualBuiltIn && !splitMode && !panelSecond && !hostSet.singleScreen && !hostSet.fullPicked &&
         !getenv("POCKET_WINDOW") && !getenv("POCKET_SECOND_WINDOW") && SDL_GetNumVideoDisplays() >= 2;
}
static void dual_set_single_screen(bool on) {
  hostSet.singleScreen = on;
  hostSet.singlePicked = true;
  host_save();
  if (dual_starts_full() && !window_is_fullscreen() && physWin[0]) {
    SDL_SetWindowFullscreen(physWin[0], SDL_WINDOW_FULLSCREEN_DESKTOP);
    dualStartFull = true;
  }
  dual_apply();
}
static void dual_set_swap(bool on) {
  hostSet.swapScreens = on;
  host_save();
  dual_apply();
}
/* A handheld with two screens of its own, by the names its firmware gives it (the device tree's, else the BIOS's). */
static bool two_screen_device(void) {
#if defined(__linux__) && !defined(PD_SWITCH)
  static const char *const files[] = {"/proc/device-tree/model", "/proc/device-tree/compatible",
                                      "/sys/class/dmi/id/product_name"};
  static const char *const names[] = {"rgds", "aynthor", "ayaneopocketds", "retroidpocketduo", "rpduo"};
  for (size_t i = 0; i < sizeof files / sizeof *files; i++) {
    char raw[512], flat[512];
    FILE *f = fopen(files[i], "rb");
    if (!f)
      continue;
    const size_t n = fread(raw, 1, sizeof raw, f);
    fclose(f);
    size_t m = 0;
    for (size_t k = 0; k < n; k++) // "Anbernic RG DS Plus", "anbernic,rg-ds" -> letters and digits alone
      if (isalnum((unsigned char)raw[k]))
        flat[m++] = (char)tolower((unsigned char)raw[k]);
    flat[m < sizeof flat ? m : sizeof flat - 1] = 0;
    for (size_t k = 0; k < sizeof names / sizeof *names; k++)
      if (strstr(flat, names[k]))
        return true;
  }
#endif
  return false;
}
/* Whether there is a second screen, and whether it's used without being asked for: a device's own is, a desktop's second
 * monitor waits for SINGLE SCREEN to be turned off. [split]: the window is across both screens.
 *   POCKET_SECOND_SCREEN=below|right   one window across both (BananaOS's patched SDL on the RG DS)
 *   POCKET_DUAL_SCREEN=1|0             a second window whatever the displays say, or never one
 *   POCKET_SECOND_DISPLAY=0|1          the display it goes on, where the lower panel isn't the one found (the log lists them) */
static void dual_detect(void) {
  const int displays = SDL_GetNumVideoDisplays();
  const char *split = getenv("POCKET_SECOND_SCREEN"), *dual = getenv("POCKET_DUAL_SCREEN"), *at = getenv("POCKET_SECOND_DISPLAY");
  const bool device = two_screen_device();
  splitMode = split && !strcmp(split, "below") ? SPLIT_BELOW : split && !strcmp(split, "right") ? SPLIT_RIGHT : SPLIT_NONE;
  bool alike = false; // two panels of one device are the same size more often than not; a TV on HDMI isn't
  if (displays >= 2) {
    SDL_DisplayMode a, b;
    alike = !SDL_GetCurrentDisplayMode(0, &a) && !SDL_GetCurrentDisplayMode(1, &b) && a.w == b.w && a.h == b.h;
  }
  if (splitMode)
    hasDualScreen = dualBuiltIn = true;
  else if (dual && !strcmp(dual, "0"))
    hasDualScreen = false;
  else if (dual && !strcmp(dual, "1"))
    hasDualScreen = dualBuiltIn = true;
  else {
    // A known device under a window manager may keep its second panel off until a window asks for it.
    hasDualScreen = displays >= 2 || (device && windowedHost);
    dualBuiltIn = hasDualScreen && (device || (handheldFullscreen && alike));
  }
  // gamescope (ArmadaOS's Game Mode on the Thor) keeps the lower panel to itself and lends it.
  panelSecond = !splitMode && !(dual && !strcmp(dual, "0")) && second_panel_offered();
  if (panelSecond)
    hasDualScreen = dualBuiltIn = true;
#ifdef PD_SWITCH
  hasDualScreen = dualBuiltIn = false;
  splitMode = SPLIT_NONE;
#endif
  if (at && (!strcmp(at, "0") || !strcmp(at, "1")))
    secondDisplay = *at - '0';
  else if (dualBuiltIn && displays >= 2) {
    // The lower panel (the right one of two side by side): under a window manager the displays come in any order. KMSDRM
    // says nothing of where they are and lines them up in its own: the second.
    SDL_Rect a = {0}, b = {0};
    SDL_GetDisplayBounds(0, &a);
    SDL_GetDisplayBounds(1, &b);
    secondDisplay = a.y > b.y || (a.y == b.y && a.x > b.x) ? 0 : 1;
  }
  if (hasDualScreen && !hostSet.singlePicked)
    hostSet.singleScreen = !dualBuiltIn;
  if (hasDualScreen)
    fprintf(stderr, "Dual screen: %s (%d display%s, single=%d, swap=%d)\n",
            splitMode ? "one window across both" : panelSecond ? "a panel gamescope lends" : device ? "a device with two screens" : "a second display", displays,
            displays == 1 ? "" : "s", hostSet.singleScreen ? 1 : 0, hostSet.swapScreens ? 1 : 0);
  for (int i = 0; hasDualScreen && i < displays && i < 4; i++) { // for a bug report: which panel is which
    SDL_Rect r = {0};
    SDL_GetDisplayBounds(i, &r);
    const char *name = SDL_GetDisplayName(i);
    fprintf(stderr, "Display %d: %s, %dx%d at %d,%d\n", i, name ? name : "?", r.w, r.h, r.x, r.y);
  }
}
static void present_second_library(void) {
  if (!dual_active())
    return;
  static unsigned drawnAt; // about 15 times a second is plenty for a page that follows the list's cursor
  if (!secForced && drawnAt && SDL_GetTicks() - drawnAt < 60)
    return;
  drawnAt = SDL_GetTicks() | 1;
  secForced = false;
  secOnLibrary = true;
  int ow, oh;
  second_size(&ow, &oh);
  int s = ow / 320 < oh / 240 ? ow / 320 : oh / 240;
  if (s < 1) s = 1;
  int cw = (ow + s - 1) / s, ch = (oh + s - 1) / s;
  if (!px_reserve(&secLibPx, &secLibBufW, &secLibBufH, cw, ch)) {
    cw = ow / s;
    ch = oh / s;
    if (cw > secLibBufW) cw = secLibBufW;
    if (ch > secLibBufH) ch = secLibBufH;
  }
  if (cw < 1 || ch < 1 || !secLibPx)
    return;
  struct pd_canvas c;
  pd_canvas_init(&c, cw, ch, secLibPx);
  struct lib_cover cv;
  bool hasCover = false;
  library_draw_second(&c, &cv, &hasCover);
  for (int i = 0; i < cw * ch; i++)
    secLibPx[i] |= 0xFF000000u;
  if (!secLibTexture || secLibTexW != cw || secLibTexH != ch) {
    if (secLibTexture)
      SDL_DestroyTexture(secLibTexture);
    secLibTexture = SDL_CreateTexture(secRenderer, SDL_PIXELFORMAT_ARGB8888, SDL_TEXTUREACCESS_STREAMING, cw, ch);
    if (secLibTexture) {
      SDL_SetTextureBlendMode(secLibTexture, SDL_BLENDMODE_NONE);
      texture_nearest(secLibTexture);
    }
    secLibTexW = cw;
    secLibTexH = ch;
  }
  split_second();
  SDL_SetRenderDrawColor(secRenderer, 16, 18, 26, 255);
  SDL_RenderClear(secRenderer);
  const int x0 = (ow - cw * s) / 2, y0 = (oh - ch * s) / 2;
  if (secLibTexture) {
    SDL_UpdateTexture(secLibTexture, NULL, secLibPx, cw * 4);
    SDL_Rect r = {x0, y0, cw * s, ch * s};
    SDL_RenderCopy(secRenderer, secLibTexture, NULL, &r);
  }
  if (hasCover && cv.px && cv.size > 0) {
    if (!secCoverTex || secCoverGame != cv.game || secCoverSerial != cv.serial + 1) {
      if (secCoverTex)
        SDL_DestroyTexture(secCoverTex);
      SDL_SetHint(SDL_HINT_RENDER_SCALE_QUALITY, "1");
      secCoverTex = SDL_CreateTexture(secRenderer, SDL_PIXELFORMAT_ARGB8888, SDL_TEXTUREACCESS_STATIC, cv.size, cv.size);
      SDL_SetHint(SDL_HINT_RENDER_SCALE_QUALITY, "0");
      if (secCoverTex) {
        SDL_SetTextureBlendMode(secCoverTex, SDL_BLENDMODE_BLEND);
        SDL_UpdateTexture(secCoverTex, NULL, cv.px, cv.size * 4);
      }
      secCoverGame = cv.game;
      secCoverSerial = cv.serial + 1;
    }
    if (secCoverTex) {
      SDL_Rect dst = {x0 + cv.x * s, y0 + cv.y * s, cv.w * s, cv.h * s};
      SDL_RenderCopy(secRenderer, secCoverTex, NULL, &dst);
    }
  }
  second_show();
}
static void library_present(struct pd_menu *page) {
  int ow, oh, s, w, h, x0, y0;
  split_game();
  library_viewport(&ow, &oh, &s, &w, &h, &x0, &y0);
  SDL_RenderClear(renderer);
  pd_canvas_init(&overlay, w, h, overlayPx);
  library_draw(&overlay);
  if (page) {
    // The list dimmed behind it, as the game list's own windows dim it.
    pd_unclip(&overlay); // the list's own drawing may have left a clip: the dim covers the whole picture
    pd_dim(&overlay, 150);
    static uint32_t pagePx[400 * 1200];
    struct pd_canvas pc;
    key_page_place(page, overlay.w, overlay.h);
    if (keyPageH > 1200)
      keyPageH = 1200;
    pd_canvas_init(&pc, keyPageW, keyPageH, pagePx);
    pd_fill(&pc, 0, 0, pc.w, pc.h, KEY_COLOR);
    pd_menu_draw(page, &pc);
    for (int y = 0; y < pc.h; y++)
      for (int x = 0; x < pc.w; x++) {
        uint32_t p = pagePx[y * pc.w + x] & 0xFFFFFFu;
        const int dx = keyPageX + x, dy = keyPageY + y; // a window smaller than the page cuts it, never writes past the canvas
        if (p != (KEY_COLOR & 0xFFFFFFu) && dx >= 0 && dy >= 0 && dx < overlay.w && dy < overlay.h)
          overlay.px[dy * overlay.w + dx] = 0xFF000000u | p;
      }
  }
  overlay_draw(true);
  if (page) { // no legend or rail over the page
    present_second_library();
    screens_show();
    return;
  }
  struct lib_cover covers[64];
  int n = library_covers(covers, 64);
  for (int i = 0; i < n; i++) {
    const struct lib_cover *cv = &covers[i];
    if (cv->game < 0 || cv->game >= 1024)
      continue;
    SDL_Texture **t = &coverTextures[cv->game];
    if (!*t || coverSerials[cv->game] != cv->serial + 1) {
      if (!*t) {
        SDL_SetHint(SDL_HINT_RENDER_SCALE_QUALITY, "1");
        *t = SDL_CreateTexture(renderer, SDL_PIXELFORMAT_ARGB8888, SDL_TEXTUREACCESS_STATIC, cv->size, cv->size);
        SDL_SetHint(SDL_HINT_RENDER_SCALE_QUALITY, "0");
        if (*t)
          SDL_SetTextureBlendMode(*t, SDL_BLENDMODE_BLEND);
      }
      if (*t)
        SDL_UpdateTexture(*t, NULL, cv->px, cv->size * 4);
      coverSerials[cv->game] = cv->serial + 1;
    }
    if (!*t)
      continue;
    SDL_Rect clip = {x0 + cv->clipX * s, y0 + cv->clipY * s, cv->clipW * s, cv->clipH * s};
    SDL_Rect dst = {x0 + cv->x * s, y0 + cv->y * s, cv->w * s, cv->h * s};
    SDL_RenderSetClipRect(renderer, &clip);
    SDL_RenderCopy(renderer, *t, NULL, &dst);
    SDL_RenderSetClipRect(renderer, NULL);
  }
  if (library_dimmed()) {
    SDL_SetRenderDrawBlendMode(renderer, SDL_BLENDMODE_BLEND);
    SDL_SetRenderDrawColor(renderer, 0, 0, 0, 150);
    SDL_RenderFillRect(renderer, NULL);
    SDL_SetRenderDrawColor(renderer, 0, 0, 0, 255);
  }
  struct pd_canvas top;
  pd_canvas_init(&top, w, h, libraryTopPx);
  library_draw_top(&top, KEY_COLOR);
  if (libraryBusy) { // the host's notice, along the list's bottom
    pd_fill(&top, 4, h - 30, w - 8, 24, 0x181818);
    pd_text_fit(&top, 10, h - 26, w - 20, pd_tr(libraryBusy), 0xffffff, PD_NO_SHADOW);
  }
  if (!libraryTopTexture || libraryTopW != w || libraryTopH != h) {
    if (libraryTopTexture)
      SDL_DestroyTexture(libraryTopTexture);
    libraryTopTexture = SDL_CreateTexture(renderer, SDL_PIXELFORMAT_ARGB8888, SDL_TEXTUREACCESS_STREAMING, w, h);
    if (libraryTopTexture)
      SDL_SetTextureBlendMode(libraryTopTexture, SDL_BLENDMODE_BLEND);
    libraryTopW = w;
    libraryTopH = h;
  }
  for (int i = 0; i < w * h; i++) {
    uint32_t p = libraryTopPx[i] & 0xFFFFFF;
    libraryTopPx[i] = p == KEY_COLOR ? 0 : 0xFF000000u | p;
  }
  if (libraryTopTexture) {
    SDL_UpdateTexture(libraryTopTexture, NULL, libraryTopPx, w * 4);
    SDL_Rect r = {x0, y0, w * s, h * s};
    SDL_RenderCopy(renderer, libraryTopTexture, NULL, &r);
  }
  present_second_library();
  screens_show();
}
/* By file name; the same file in two folders: DATA/roms' first (the library keeps the first), then by path. */
static bool in_data_roms(const char *p) {
  size_t n = strlen(root);
  return !strncmp(p, root, n) && !strncmp(p + n, "/roms/", 6);
}
static int cmp(const void *a, const void *b) {
  const char *x = *(char *const *)a, *y = *(char *const *)b;
  int c = strcasecmp(base_name(x), base_name(y));
  if (!c)
    c = strcmp(base_name(x), base_name(y));
  if (!c && in_data_roms(x) != in_data_roms(y))
    c = in_data_roms(x) ? -1 : 1;
  return c ? c : strcmp(x, y);
}
static void exe_dir(const char *argv0) {
  char p[PATH_MAX];
#if defined(PD_UWP)
  // A packaged app's own folder: the package's install folder, which holds the exe and the cores (the loader only
  // loads modules the package has). It is the folder itself, not a file's path.
  long n = pd_install_dir(p, sizeof p);
  if (n <= 0)
    snprintf(p, sizeof p, ".");
  for (char *c = p; *c; c++) // one separator throughout: base_name and the path joins below use '/'
    if (*c == '\\')
      *c = '/';
  snprintf(exeDir, sizeof exeDir, "%s", p);
  (void)argv0;
  return; // the folder itself: nothing to cut off
#elif defined(PD_SWITCH)
  // The Homebrew Menu passes the .nro's own path ("sdmc:/switch/pokedaisy/pokedaisy.nro"); without it, the folder the
  // install page names.
  long n = pd_switch_self(argv0, p, sizeof p);
#elif defined(_WIN32)
  long n = pd_exe_path(p, sizeof p); // GetModuleFileNameA: Windows has no /proc/self/exe
#elif defined(__APPLE__)
  char raw[PATH_MAX];
  uint32_t rawSize = sizeof raw;
  long n = -1;
  if (!_NSGetExecutablePath(raw, &rawSize) && realpath(raw, p))
    n = (long)strlen(p);
#else
  ssize_t n = readlink("/proc/self/exe", p, sizeof p - 1);
#endif
  if (n > 0)
    p[n] = 0;
  else
    snprintf(p, sizeof p, "%s", argv0);
  // SETTINGS FILE's start over: an AppImage's own file (its mount point goes when it closes), else this one.
  snprintf(selfExe, sizeof selfExe, "%s", getenv("APPIMAGE") && *getenv("APPIMAGE") ? getenv("APPIMAGE") : p);
#if !defined(_WIN32) && !defined(PD_SWITCH) && !defined(__APPLE__)
  // ADD TO DESKTOP starts this program: an AppImage's own file (its mount point goes when it closes), else this one.
  library_set_exe(getenv("APPIMAGE") && *getenv("APPIMAGE") ? getenv("APPIMAGE") : p);
#endif
  char *slash = strrchr(p, '/');
  if (slash)
    *slash = 0;
  else
    snprintf(p, sizeof p, ".");
#ifdef _WIN32
  for (char *c = p; *c; c++) // one separator throughout: base_name and the path joins below use '/'
    if (*c == '\\')
      *c = '/';
#endif
  snprintf(exeDir, sizeof exeDir, "%s", p);
}
int main(int argc, char **argv) {
#ifdef PD_UWP
  /* A packaged app has no console and can write nothing beside its exe: DATA (roms, saves, states, host.ini) lives in
   * the app's local folder, and stderr, where the host says what it is doing, goes to a file there. The cores stay in
   * the package, which exe_dir names. */
  static char uwpRoot[PATH_MAX], uwpLog[PATH_MAX];
  char *pref = SDL_GetPrefPath("PokeDaisy", "UwpHost");
  snprintf(uwpRoot, sizeof uwpRoot, "%s", pref ? pref : ".");
  SDL_free(pref);
  for (size_t len = strlen(uwpRoot); len > 1 && (uwpRoot[len - 1] == '/' || uwpRoot[len - 1] == '\\'); len--)
    uwpRoot[len - 1] = 0;
  for (char *c = uwpRoot; *c; c++) // one separator throughout, as exe_dir leaves them
    if (*c == '\\')
      *c = '/';
  root = uwpRoot;
  snprintf(uwpLog, sizeof uwpLog, "%s/host.log", root);
  freopen(uwpLog, "w", stderr);
  fprintf(stderr, "PokeDaisy UWP\nData: %s\n", root);
  fflush(stderr);
#endif
  const char *rom = NULL, *shot = NULL;
  int frames = 0;
  bool romFromList = false; // --from-list: the game list started this game (the Switch's fresh start per game)
  bool dataGiven = false;
  for (int i = 1; i < argc; i++) {
    if (!strcmp(argv[i], "--data") && i + 1 < argc)
      root = argv[++i], dataGiven = true;
    else if (!strcmp(argv[i], "--from-list"))
      romFromList = true;
    else if (!strcmp(argv[i], "--save") && i + 1 < argc)
      saveFile = argv[++i];
    else if (!strcmp(argv[i], "--frames") && i + 1 < argc)
      frames = atoi(argv[++i]);
    else if (!strcmp(argv[i], "--shot") && i + 1 < argc)
      shot = argv[++i];
    else if (!strcmp(argv[i], "--shot2") && i + 1 < argc)
      shot2Path = argv[++i];
    else
      rom = argv[i];
  }
  mainArgv = argv;
  exe_dir(argv[0]);
#ifdef PD_SWITCH
  /* DATA beside the .nro, as the Linux build keeps it beside itself, and stderr (where the host says what it does) into
   * DATA/host.log (a game's last one kept as host-previous.log): the console shows no terminal. */
  static char switchRoot[PATH_MAX + 8];
  if (!dataGiven) {
    snprintf(switchRoot, sizeof switchRoot, "%s/DATA", exeDir);
    root = switchRoot;
  }
  pd_mkdir(root);
  pd_switch_log(root);
  if (!pd_switch_init(root))
    return 0; // the player left at the album's notice
#elif defined(__APPLE__)
  /* Inside PokeDaisy.app DATA (roms, saves, states, host.ini) is the user's Application Support folder: the app's own
   * folder is read-only once signed, and Finder starts it with / as its working folder. A build run from its build
   * folder keeps DATA where it is started, as on Linux. */
  static char macRoot[PATH_MAX];
  if (!dataGiven && strstr(exeDir, ".app/Contents/MacOS") && getenv("HOME")) {
    snprintf(macRoot, sizeof macRoot, "%s/Library", getenv("HOME"));
    pd_mkdir(macRoot);
    snprintf(macRoot, sizeof macRoot, "%s/Library/Application Support", getenv("HOME"));
    pd_mkdir(macRoot);
    snprintf(macRoot, sizeof macRoot, "%s/Library/Application Support/PokeDaisy", getenv("HOME"));
    root = macRoot;
  }
#else
  (void)dataGiven;
#endif
  signal(SIGINT, stop);
  signal(SIGTERM, stop);
#ifdef SIGHUP // a closed terminal or session: the save goes to the card like a quit (no SIGHUP on Windows)
  signal(SIGHUP, stop);
#endif
  pd_mkdir(root);
  char path[PATH_MAX * 2];
  snprintf(hostIni, sizeof hostIni, "%s/host.ini", root);
  faceLabels = getenv("POCKET_FACE_LABELS") && !strcmp(getenv("POCKET_FACE_LABELS"), "1");
  ctl_defaults(); // the CONTROLLER page's defaults, before host.ini's own
  host_load();
#ifdef PD_SWITCH
  hostSet.web = false; // never on the Switch: it stays offline (docs/plans/switch-port.md)
#endif
  set_paths();
  pd_mkdir(romsDir);
  pd_mkdir(savesDir);
  pd_mkdir(statesDir);
  snprintf(path, sizeof path, "%s/kits", root); // game kits: the player puts .pdkit files here (kit_files.c reads them)
  pd_mkdir(path);
  // The session's log (DATA/logs/), the crash note, SEND A BUG REPORT (bug_report.h); nothing is sent by itself.
  pd_bug_init(root, savesDir, POCKET_VERSION, POCKET_BUILD);
  if (getenv("POCKET_TEST_CRASH") && !strcmp(getenv("POCKET_TEST_CRASH"), "1")) { // linux/test_bug_report.py
    fprintf(stderr, "POCKET_TEST_CRASH: crashing on purpose\n");
    volatile int *nowhere = NULL;
    *nowhere = 1;
  }
  // DATA/test-runs.txt (test_runs.h): its next run plays instead of the game list, its log in its results folder.
  static char testGame[PATH_MAX];
  if (!rom && pd_test_run_start(root, romsDir, testGame, sizeof testGame, &frames))
    rom = testGame;
#ifdef PD_SWITCH
  pd_switch_spread_cores(); // after a test run's variables, before SDL's threads
#endif
  // The app's RETRO look for the host's own windows (its menu, HOTKEYS, KEYBOARD, the game list), as the cores draw
  // the companion: the game list applies the player's THEME and DARK MODE over it (library.c's pd_look_apply).
  pd_style_enable(true);
  {
    // The player's THEME, DARK MODE and LANGUAGE (the companion's settings.ini) for the host's own windows from the
    // start, a game opened straight from the command line too; the game list applies them again when it opens.
    struct pd_settings look;
    char lookPath[PATH_MAX * 2];
    snprintf(lookPath, sizeof lookPath, "%s/pokedaisy/settings.ini", savesDir);
    pd_settings_defaults(&look);
    pd_look_apply(NULL, pd_settings_load(&look, lookPath) ? &look : NULL);
  }
  comboMenu = !(getenv("POCKET_MENU_COMBO") && !strcmp(getenv("POCKET_MENU_COMBO"), "off"));
  // A window manager can give another window the focus over the game (plorpOS's in-game menu on the GKD): the
  // controller has to keep reaching the host then.
  SDL_SetHint(SDL_HINT_JOYSTICK_ALLOW_BACKGROUND_EVENTS, "1");
#ifdef PD_SWITCH
  // The touch screen is read from its finger events (events()): no mouse events made from them as well.
  SDL_SetHint(SDL_HINT_TOUCH_MOUSE_EVENTS, "0");
#endif
#ifdef PD_UWP
  // Xbox reports the controller's B button as a system Back request. SDL only marks it handled when this hint is set;
  // otherwise the shell closes the app to the dashboard. The controller event still reaches the game separately.
  SDL_SetHint(SDL_HINT_WINRT_HANDLE_BACK_BUTTON, "1");
#endif
  if (SDL_Init(SDL_INIT_VIDEO | SDL_INIT_AUDIO | SDL_INIT_JOYSTICK | SDL_INIT_GAMECONTROLLER)) {
    fprintf(stderr, "SDL: %s\n", SDL_GetError());
    return 1;
  }
  if (getenv("POCKET_TEST_BUG_SEND") && !strcmp(getenv("POCKET_TEST_BUG_SEND"), "1")) {
    // linux/test_bug_report.py: SEND A BUG REPORT as the game list's YES would (a crash's when the last session had
    // one), to the test's POCKET_BUG_URL, and its outcome on stdout.
    pd_bug_send(pd_bug_crash_pending());
    while (pd_bug_sending())
      SDL_Delay(20);
    char code[16];
    enum pd_bug_state sent = pd_bug_take(code, sizeof code);
    printf("bug report: %d %s\n", (int)sent, code);
    SDL_Quit();
    return sent == PD_BUG_SENT ? 0 : 1;
  }
  // The web companion follows host.ini; POCKET_WEB=1 tries it without saving the setting (a headless test).
  if (getenv("POCKET_WEB") && !strcmp(getenv("POCKET_WEB"), "1"))
    hostSet.web = true;
#ifdef POCKET_DISCORD
  discord_enable(hostSet.discord);
#endif
  if (hostSet.web && !web_start()) {
    hostSet.web = false;
    fprintf(stderr, "Web companion: could not listen (is another program using the port?)\n");
  }
  SDL_SetHint(SDL_HINT_RENDER_SCALE_QUALITY, "0");
  SDL_DisplayMode display = {0};
  // Fullscreen with POCKET_FULLSCREEN, and under gamescope (the Steam Deck's Game Mode): it scales a window to the
  // screen keeping its shape, so a window there was letterboxed and EXPAND couldn't reach the edges.
  const char *desktop = getenv("XDG_CURRENT_DESKTOP");
  const bool gamescope = desktop && strstr(desktop, "gamescope");
  const char *driver = SDL_GetCurrentVideoDriver();
  windowedHost = !gamescope && driver &&
                 (!strcmp(driver, "windows") || !strcmp(driver, "x11") || !strcmp(driver, "wayland") ||
                  !strcmp(driver, "cocoa"));
  pd_pick_init(windowedHost);
  handheldFullscreen = !windowedHost || getenv("POCKET_FULLSCREEN") != NULL;
  bool fullscreen = hostSet.fullscreen || getenv("POCKET_FULLSCREEN") != NULL || gamescope;
#ifdef PD_SWITCH
  fullscreen = true; // the console's whole screen, at whatever mode it has (handheld or docked)
#endif
  dual_detect();
  fullscreen |= dual_starts_full();
  if (fullscreen && SDL_GetCurrentDisplayMode(0, &display))
    fullscreen = false;
  dualStartFull = fullscreen;
  if (hasDualScreen && !splitMode && secondDisplay == 0 && SDL_GetNumVideoDisplays() >= 2 && fullscreen)
    SDL_GetCurrentDisplayMode(1, &display); // the game's is the other one
  // POCKET_WINDOW=WxH: a window the size of a device's panel, for trying a layout on a desktop.
  int winW = W, winH = H;
  const char *size = getenv("POCKET_WINDOW");
  if (size &&
      (sscanf(size, "%dx%d", &winW, &winH) != 2 || winW < 160 || winH < 144 || winW > 8192 || winH > 8192))
    winW = W, winH = H;
  if (!size && windowedHost)
    window_first_size(&winW, &winH);
  int winX = SDL_WINDOWPOS_CENTERED, winY = SDL_WINDOWPOS_CENTERED;
  if (hasDualScreen && !splitMode && secondDisplay == 0 && SDL_GetNumVideoDisplays() >= 2)
    winX = winY = SDL_WINDOWPOS_CENTERED_DISPLAY(1);
  if (!size && windowedHost && !fullscreen)
    window_first_place(winW, winH, &winX, &winY);
  // On a desktop the fullscreen setting is the desktop's own mode (F11 switches it back and forth); a handheld's
  // framebuffer and gamescope keep the display mode they always had.
  const Uint32 fullFlag = windowedHost ? SDL_WINDOW_FULLSCREEN_DESKTOP : SDL_WINDOW_FULLSCREEN;
  window = SDL_CreateWindow(PD_HOST_NAME, winX, winY, fullscreen ? display.w : winW, fullscreen ? display.h : winH,
                            (fullscreen ? (windowedHost ? fullFlag | SDL_WINDOW_RESIZABLE : fullFlag) : SDL_WINDOW_RESIZABLE)
#ifdef __APPLE__
                                | SDL_WINDOW_ALLOW_HIGHDPI // a Retina screen's own pixels (retina_mouse)
#endif
  );
  if (window && windowedHost && !fullscreen && !size && hostSet.maximized)
    SDL_MaximizeWindow(window);
  // The companion and the game list lay out from 320x240 up: a window dragged smaller stops there.
  if (window && windowedHost)
    SDL_SetWindowMinimumSize(window, 320, 240);
#if defined(_WIN32) && !defined(PD_UWP)
  set_window_icon(window);
#endif
  // Presents wait for the refresh (the pacing, above); a driver without it gets the timer.
  renderer = window ? SDL_CreateRenderer(window, -1, getenv("POCKET_NO_VSYNC") ? 0 : SDL_RENDERER_PRESENTVSYNC) : NULL;
  if (!renderer && window)
    renderer = SDL_CreateRenderer(window, -1, 0);
  if (!renderer) {
    fprintf(stderr, "Video: %s\n", SDL_GetError());
    SDL_Quit();
    return 1;
  }
  physWin[0] = window;
  physRen[0] = renderer;
  split_fit();
  SDL_RendererInfo rendererInfo;
  if (!SDL_GetRendererInfo(renderer, &rendererInfo))
    fprintf(stderr, "Video backend: %s\n", rendererInfo.name);
  dual_apply();
#ifdef _WIN32
  // The mouse taps the library and the app's own overlays: its cursor stays on screen.
  SDL_ShowCursor(SDL_ENABLE);
#else
  // A handheld (KMSDRM, gamescope) would draw an arrow over the game: hidden until the mouse moves (events_poll).
  SDL_ShowCursor(SDL_DISABLE);
#endif
  // SDL starts text input with the window, and Steam answers it with its on-screen keyboard: the host reads keys,
  // never text. The RetroAchievements sign-in prompt turns it on while it takes a name and password.
  SDL_StopTextInput();
#ifdef PD_RETROACHIEVEMENTS
  pd_ra_init(root, PD_DESKTOP_VERSION, ra_read_memory, NULL);
#endif
  SDL_SetRenderDrawColor(renderer, 0, 0, 0, 255);
  audio_open();
  rawTrimui = getenv("POCKET_RAW_TRIMUI") && !strcmp(getenv("POCKET_RAW_TRIMUI"), "1");
  snprintf(path, sizeof path, "%s/gamecontrollerdb.txt", root);
  if (access(path, R_OK) == 0) {
    int added = SDL_GameControllerAddMappingsFromFile(path);
    fprintf(stderr, "Controller mappings from %s: %d\n", path, added);
  }
  for (int i = 0; i < SDL_NumJoysticks() && !controller; i++)
    if (SDL_IsGameController(i))
      controller_added(i);
  SDL_Joystick *js = !controller && rawTrimui && SDL_NumJoysticks() ? SDL_JoystickOpen(0) : NULL;
#ifdef POCKET_CLOUD
  cloud_host_init(root, savesDir, POCKET_VERSION, cloud_backup);
#endif
  if (rom) {
    run_game(rom, frames, shot, romFromList);
    if (pd_test_run_active()) {
      pd_test_run_end(appError == 0);
#ifdef PD_SWITCH
      if (pd_test_runs_left(root))
        pd_switch_relaunch(NULL); // the next run, in a fresh start
#endif
    }
#ifdef PD_SWITCH
    if (romFromList && running)
      pd_switch_relaunch(NULL); // QUIT TO GAME LIST: the list again, in a fresh start
#endif
  } else {
    /* DATA/roms, then the folders POCKET_ROM_DIRS names (colon-separated on Linux: the PortMaster launcher passes
     * the firmware's own gba / gb / gbc / nds folders; a Windows drive letter owns the colon, so there a semicolon
     * separates them), by file name. Those hold every other game too, so only their Pokemon games are listed
     * (pokemon_rom); DATA/roms lists whatever was put there. */
    library_reopen();
    int ticks = 0;
    bool keyPage = false; // the KEYBOARD page over the game list
    bool ctlPage = false; // the CONTROLLER page over it
    int hoverX = mouseWindowX, hoverY = mouseWindowY; // where the mouse was last seen: a row under it lights as it moves
    const char *typeAt = getenv("POCKET_TEXT"); // "TICK:text" a line: typed into the open field at that tick, for tests
    while (running && !library_quit()) {
#ifdef PD_SWITCH
      // SEARCH and CHEATS' form on the console's own keyboard (SDL's text input has brought the console down). SEARCH:
      // what's typed replaces the search, closing it without text leaves the search as it was. The form: a field at a
      // time, while its own page takes the buttons (A types the picked field).
      const char *fieldText = NULL;
      const int cheatField = library_cheat_typing(&fieldText);
      if (cheatField >= 0) {
        char typed[2048];
        library_cheat_typed(pd_switch_keyboard(pd_tr(cheatField == 0 ? "NAME" : "CODE"), fieldText, typed, sizeof typed)
                                ? typed
                                : NULL);
        held = pressed = 0;
      } else if (library_searching() && !library_cheat_form()) {
        char typed[96];
        const char *renaming = library_renaming(); // RENAME: the name, else SEARCH
        if (pd_switch_keyboard(pd_tr(renaming ? "RENAME" : "SEARCH"), renaming ? renaming : library_query(), typed, sizeof typed))
          library_search_set(typed);
        else
          library_search_key(renaming ? LIB_SEARCH_CANCEL : LIB_SEARCH_DONE);
        held = pressed = 0;
      }
#else
      // SEARCH and CHEATS' form (library_searching) and the RetroAchievements sign-in (library_ra_prompt) take text.
      if ((library_searching() || library_ra_prompt()) != libraryText) {
        libraryText = library_searching() || library_ra_prompt();
        if (libraryText)
          SDL_StartTextInput(); // Steam's on-screen keyboard comes up in Game Mode
        else
          SDL_StopTextInput();
      }
#endif
      if (typeAt) {
        unsigned at = 0;
        const char *colon = strchr(typeAt, ':');
        if (colon && sscanf(typeAt, "%u", &at) == 1 && tick >= at) {
          const char *end = strchr(colon, '\n'); // another "TICK:text" on the next line
          char typed[128];
          snprintf(typed, sizeof typed, "%.*s", end ? (int)(end - colon - 1) : (int)strlen(colon + 1), colon + 1);
          library_text(typed);
          typeAt = end ? end + 1 : NULL;
        }
      }
      libraryUp = true;
      events();
      repeat_directions();
      if (libraryReload) {
        libraryReload = false;
        folderPage = false;
        const bool inSettings = library_settings_open(); // picked there: back there
        library_reopen();
        if (inSettings)
          library_show_settings();
      }
      static const int LIB_KEYS[][2] = {{A, LIB_A},       {B, LIB_B},         {X, LIB_X},           {Y, LIB_Y},
                                        {L, LIB_L},       {R, LIB_R},         {UP, LIB_UP},         {DOWN, LIB_DOWN},
                                        {LEFT, LIB_LEFT}, {RIGHT, LIB_RIGHT}, {START, LIB_START},   {SELECT, LIB_SELECT},
                                        {MENU, LIB_MENU}};
      unsigned libDown = 0;
      for (size_t i = 0; i < sizeof LIB_KEYS / sizeof *LIB_KEYS; i++)
        if (down(LIB_KEYS[i][0]))
          libDown |= (unsigned)LIB_KEYS[i][1];
      // START + SELECT (dev's quit chord) asks to close as START or Menu do.
      if ((down(START) && (held >> SELECT & 1)) || (down(SELECT) && (held >> START & 1)))
        libDown = (libDown & ~(unsigned)LIB_SELECT) | LIB_START;
      bool cloudPage = false;
#ifdef POCKET_CLOUD
      cloud_host_tick();
      cloudPage = cloud_host_page_open();
#endif
      if (keyPage || ctlPage || folderPage || cloudPage) // those pages have the keys
        libDown = 0;
      if (library_ra_prompt()) {
        int k = lastKey;
        lastKey = 0; // one keydown is one action: a held key must not submit twice
        library_ra_key(k); // Enter / Esc / Backspace while the sign-in prompt is open
      } else
        library_keys(libDown); // typing in the prompt never reaches the rail or the pages
#ifdef PD_RETROACHIEVEMENTS
      pd_ra_pump(); // the login answer while the library is up
#endif
      library_tick();
#ifdef POCKET_DISCORD
      discord_playing(NULL, NULL, 0); // no game open: no status
      discord_tick(SDL_GetTicks());
#endif
      if (libraryFolderPick) {
        folder_page_open(libraryFolderPick);
        libraryFolderPick = 0;
        pressed = held = 0; // the A that opened the browser isn't the browser's own
        libraryClick = false;
      }
#ifdef POCKET_CLOUD
      if (libraryCloud) {
        libraryCloud = false;
        cloud_host_open();
        pressed = held = 0; // the A that opened the page isn't the page's own
        libraryClick = false;
      }
#endif
      if (libraryKeyboard) {
        libraryKeyboard = false;
        keyPage = true;
        kbCapture = -1;
        kb_menu_open();
        pressed = held = 0; // the A that opened the page isn't the page's own
        libraryClick = false; // nor is the click that did
      }
      if (libraryController) {
        libraryController = false;
        ctlPage = true;
        ctlCapture = -1;
        ctlCancel = 0;
        lastCtl = -1;
        ctl_menu_open();
        pressed = held = 0;
        libraryClick = false;
      }
      if (ctlPage) {
        int px = 0, py = 0;
        bool onPage = libraryClick && key_page_pointer(&px, &py);
        if (ctlCapture >= 0) {
          if (ctlCancel) {
            ctlCancel = 0;
            ctlCapture = -1;
            ctlMenu.title = "CONTROLLER";
            lastCtl = -1;
          } else if (lastCtl >= 0) {
            for (int i = 0; i < CTL_COUNT; i++)
              if (i != ctlCapture && ctlButtons[i] == lastCtl)
                ctlButtons[i] = -1;
            ctlButtons[ctlCapture] = lastCtl;
            host_save();
            ctlCapture = -1;
            ctlMenu.title = "CONTROLLER";
            lastCtl = -1;
            pressed = held = 0; // the button that assigned doesn't start another capture
          } else if (libraryClick && !onPage) {
            ctlPage = false, ctlCapture = -1, ctlMenu.title = "CONTROLLER";
          }
        } else if (down(UP)) {
          pd_menu_move(&ctlMenu, -1);
        } else if (down(DOWN)) {
          pd_menu_move(&ctlMenu, 1);
        } else if (down(B) || down(MENU)) {
          ctlPage = false, ctlCapture = -1, ctlMenu.title = "CONTROLLER";
        } else if (down(A)) {
          ctlCapture = ctlMenu.selected;
          ctlCancel = 0;
          lastCtl = -1;
          pressed = held = 0;
          ctlMenu.title = "PRESS A BUTTON";
          notice("Press a button. MENU: cancel");
        } else if (onPage) {
          const int row = key_page_row(&ctlMenu, px, py);
          if (row >= 0) {
            ctlMenu.selected = row;
            ctlCapture = row;
            ctlCancel = 0;
            lastCtl = -1;
            pressed = held = 0;
            ctlMenu.title = "PRESS A BUTTON";
            notice("Press a button. MENU: cancel");
          }
        } else if (libraryClick) {
          ctlPage = false; // a click beside the page closes it
        }
        ctl_menu_build();
        if (ctlCapture < 0)
          key_page_wheel(&ctlMenu);
        libraryClick = libraryMenuClick = false;
        libraryWheel = 0;
      } else if (keyPage) {
        int px = 0, py = 0;
        bool onPage = libraryClick && key_page_pointer(&px, &py);
        if (kbCapture >= 0) {
          // The key that went down is the row's (taken from any other row that had it); SELECT turns it off.
          if (lastKey == SDLK_ESCAPE)
            lastKey = 0, pressed |= 1u << B;
          else if (lastKey == SDLK_BACKSPACE || lastKey == SDLK_DELETE)
            lastKey = 0, pressed |= 1u << SELECT;
          if (lastKey) {
            const char *why = kb_assign(kbCapture, lastKey);
            if (why)
              notice(why);
            else
              host_save();
            kbCapture = -1;
            kbMenu.title = "KEYBOARD";
          } else if (down(B)) { // a controller's B cancels; a keyboard's keys are the binding
            kbCapture = -1;
            kbMenu.title = "KEYBOARD";
          } else if (down(SELECT)) {
            const char *why = kb_assign(kbCapture, SDLK_UNKNOWN);
            if (why)
              notice(why);
            else
              host_save();
            kbCapture = -1;
            kbMenu.title = "KEYBOARD";
          } else if (libraryClick && !onPage) { // a click beside the page closes it, as the app's floating touch screen does
            keyPage = false, kbCapture = -1, kbMenu.title = "KEYBOARD";
          }
        } else if (down(UP)) {
          pd_menu_move(&kbMenu, -1);
        } else if (down(DOWN)) {
          pd_menu_move(&kbMenu, 1);
        } else if (down(B) || down(MENU)) { // B or Escape closes the page
          keyPage = false, kbCapture = -1, kbMenu.title = "KEYBOARD";
        } else if (down(A)) {
          kbCapture = kbMenu.selected;
          pressed = held = 0;
          kbMenu.title = "PRESS A KEY";
        } else if (onPage) {
          // A click on a row picks it and waits for the key, as A does on the cursor.
          const int row = key_page_row(&kbMenu, px, py);
          if (row >= 0) {
            kbMenu.selected = row;
            kbCapture = row;
            pressed = held = 0;
            kbMenu.title = "PRESS A KEY";
          }
        } else if (libraryClick) {
          keyPage = false; // a click beside the page closes it
        }
        kb_menu_build();
        if (kbCapture < 0)
          key_page_wheel(&kbMenu);
        libraryClick = false;
        libraryWheel = 0;
      } else if (cloudPage) {
#ifdef POCKET_CLOUD
        struct pd_menu *cp = cloud_host_page();
        int px = 0, py = 0;
        bool onPage = libraryClick && key_page_pointer(&px, &py);
        if (down(UP))
          pd_menu_move(cp, -1);
        if (down(DOWN))
          pd_menu_move(cp, 1);
        key_page_wheel(cp);
        if (down(A))
          cloud_host_pick(cp->selected);
        else if (down(B) || down(MENU))
          cloud_host_back();
        else if (onPage) {
          const int row = key_page_row(cp, px, py);
          if (row >= 0) {
            cp->selected = row;
            cloud_host_pick(row);
          }
        } else if (libraryClick)
          cloud_host_back(); // a click beside the page closes it
#endif
        libraryClick = libraryMenuClick = false;
        libraryWheel = 0;
      } else if (folderPage) {
        folder_page_keys();
        key_page_wheel(&folderMenu);
        int px = 0, py = 0;
        bool onPage = libraryClick && key_page_pointer(&px, &py);
        if (onPage) {
          const int row = key_page_row(&folderMenu, px, py);
          if (row >= 0) {
            folderMenu.selected = row;
            folder_page_enter();
          }
        } else if (libraryClick) {
          folderPage = false; // a click beside the page closes it
        }
        libraryClick = libraryMenuClick = false;
        libraryWheel = 0;
      } else if (library_ra_prompt()) {
        int px = 0, py = 0;
        if (libraryClick && key_page_pointer(&px, &py))
          library_ra_pointer(px, py, keyPageW, keyPageH, true);
        libraryClick = libraryMenuClick = false;
        libraryWheel = 0;
      } else if (libraryClick || libraryWheel || libraryMenuClick || mouseWindowX != hoverX || mouseWindowY != hoverY) {
        int ow, oh, s, w, h, x0, y0;
        library_viewport(&ow, &oh, &s, &w, &h, &x0, &y0);
        int mx = (mouseWindowX - x0) / s, my = (mouseWindowY - y0) / s;
        if (mx >= 0 && my >= 0 && mx < w && my < h) {
          if (libraryMenuClick)
            library_menu_at(mx, my); // a right click: the game's menu, as the app's long press
          else
            if (libraryClick || libraryWheel)
              library_pointer(mx, my, libraryClick, libraryWheel);
            else
              library_hover(mx, my);
        }
        libraryClick = libraryMenuClick = false;
        libraryWheel = 0;
        hoverX = mouseWindowX, hoverY = mouseWindowY;
      }
      const char *game = library_picked();
      if (game) {
        if (libraryText) { // the game's keys are the keyboard's again
          libraryText = false;
          SDL_StopTextInput();
        }
        char picked[PATH_MAX];
        snprintf(picked, sizeof picked, "%s", game);
        appError = 0;
#ifdef PD_SWITCH
        // Every game starts in a fresh program, as RetroArch does on the console: the core is linked in, so nothing of
        // the last game's statics can carry over. The Homebrew Menu's loader starts us again with the game.
        if (pd_switch_relaunch(picked)) {
          library_played(picked);
          break;
        }
#endif
        library_pause(true); // no hashing or cover downloads while a game plays
        libraryUp = false;
        run_game(picked, 0, NULL, true); // the last game's result is the exit status
        library_pause(false);
        libraryClick = false; // a click in the game is not one in the library
        libraryWheel = 0;
        library_played(picked);
      }
      struct pd_menu *overList = folderPage ? &folderMenu : ctlPage ? &ctlMenu : keyPage ? &kbMenu : NULL;
#ifdef POCKET_CLOUD
      if (!overList && cloud_host_page_open())
        overList = cloud_host_page();
#endif
      library_present(overList ? overList : library_ra_page());
      if (frames && ++ticks >= frames) {
        if (!capture_screens(shot))
          appError = 1;
        break;
      }
      SDL_Delay(16);
    }
    library_close();
    library_textures_free();
  }
#ifdef PD_SWITCH
  pd_switch_exit_watch(true); // every save is on the card: from here the closing down is watched
#endif
  if (js)
    SDL_JoystickClose(js);
  if (controller)
    SDL_GameControllerClose(controller);
  if (audio)
    SDL_CloseAudioDevice(audio);
  game_textures_free();
  sec_textures_free();
  free(secPixels);
  free(secLibPx);
#ifdef PD_RETROACHIEVEMENTS
  pd_ra_shutdown();
#endif
#ifdef POCKET_CLOUD
  cloud_host_quit(); // a save just sent up finishes going
#endif
  if (windowedHost)
    host_save(); // the window's size, place and maximized state, as the player left them
#ifdef POCKET_DISCORD
  discord_close();
#endif
  web_stop();
  dual_close_second();
  if (physRen[0])
    SDL_DestroyRenderer(physRen[0]);
  if (physWin[0])
    SDL_DestroyWindow(physWin[0]);
  SDL_Quit();
#ifdef PD_SWITCH
  pd_switch_exit();
#endif
  return appError;
}
