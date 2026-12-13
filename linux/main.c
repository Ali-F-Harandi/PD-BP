/* PokeDaisy Linux: an SDL2 frontend for the PokeDaisy libretro cores. The companion, HUD, quick menu, FLY / PC /
 * REPEL / BIKE and EXPAND are the cores' own (libretro/, libretro/armgba/), so this host shows exactly what the
 * cores do on every other frontend. It loads the core for the ROM from beside the binary
 * (armGBA for .gba, mGBA for .gb / .gbc, DSperate for .nds), tells it the screen (the pokedaisy_panel option: the core then picks its canvas), shows its frame at a whole scale, and owns
 * what a frontend owns: input, sound, pacing, the battery save and its backups, save states, fast-forward,
 * rewind, the LCD mask and the game list. */
#include "libretro.h"
#include "../3ds/desktop/pd_png.h"
#include "display_filter.h"
#include "pd_canvas.h"
#include "pd_menu.h"
#include "pd_style.h"
#include "pd_settings.h"
#include "pd_tr.h"
#ifdef POCKET_PC_GAMES
#include "hw_gl.h"
#include "pc_companion.h"
#include "pc_mailbox.h"
#include "pc_state.h"
#include "pc_preloads.h"
#endif
#include "web.h"
#include <SDL.h>
#include <dirent.h>
#ifdef _WIN32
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
#include "pd_fs.h"

/* Pixel art stays pixel art: every texture scales nearest. SDL_SetTextureScaleMode came in SDL 2.0.12 and older firmware
   SDL lacks it (ArkOS's: a game start died on the missing symbol), so it's looked up at run time. Without it the texture keeps
   what SDL_HINT_RENDER_SCALE_QUALITY said when it was made, which is nearest ("0") everywhere but the library's covers. */
static void texture_nearest(SDL_Texture *t) {
#ifdef _WIN32
  SDL_SetTextureScaleMode(t, SDL_ScaleModeNearest); // the SDL2 shipped beside the Windows build
#else
  static int (*setScaleMode)(SDL_Texture *, int);
  static bool looked;
  if (!looked) {
    looked = true;
    *(void **)&setScaleMode = dlsym(RTLD_DEFAULT, "SDL_SetTextureScaleMode");
  }
  if (setScaleMode && t)
    setScaleMode(t, 0); // SDL_ScaleModeNearest
#endif
}
#include "pd_env.h"

#include "bug_report.h"
#include "library.h"
#include "rom_zip.h"
#include "shared_save.h"

/* The cores' file ending: dlopen'd .so objects on Linux, .dll on Windows. */
#ifdef _WIN32
#include "SDL_syswm.h"
#include <windows.h>
#define PD_CORE_EXT ".dll"
#define PD_HOST_NAME "PokeDaisy"
#else
#define PD_CORE_EXT ".so"
#define PD_HOST_NAME "PokeDaisy Linux"
#endif

// The window's size without POCKET_FULLSCREEN / POCKET_WINDOW. Windows / Xbox opens at 16:9 so EXPAND has room to widen
// and a DS game can use its side-by-side layout (it needs at least 3:2); the 4:3 size is the Linux handhelds' screen.
#ifdef _WIN32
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

static SDL_Window *window;
static SDL_Renderer *renderer;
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
  KB_A, KB_B, KB_X, KB_Y, KB_L, KB_R, KB_L2, KB_R2, KB_START, KB_SELECT,
  KB_UP, KB_DOWN, KB_LEFT, KB_RIGHT, KB_MENU, KB_FF, KB_REWIND, KB_SAVE, KB_LOAD, KB_FULLSCREEN, KB_COUNT
};
static const char *const kbIds[KB_COUNT] = {"a",      "b",     "x",      "y",    "l1", "r1",     "l2",     "r2",
                                            "start",  "select", "up",    "down", "left", "right", "menu", "ff",
                                            "rewind", "savestate", "loadstate", "fullscreen"};
static const char *const kbLabels[KB_COUNT] = {"A",   "B",   "X",     "Y",    "L1",   "R1",     "L2",    "R2",
                                               "START", "SELECT", "UP", "DOWN", "LEFT", "RIGHT", "MENU",
                                               "FAST FORWARD", "REWIND", "SAVE STATE", "LOAD STATE", "FULLSCREEN"};
static const int kbTargets[KB_COUNT] = {A,    B,    X,   Y,    L,      R,      L2,     R2,      START,   SELECT,
                                        UP,   DOWN, LEFT, RIGHT, MENU,  FFKEY,  RWKEY,  SAVEKEY, LOADKEY, -1};
static int kbKeys[KB_COUNT] = {SDLK_z,   SDLK_x,       SDLK_TAB,  SDLK_f,     SDLK_q,     SDLK_e,   SDLK_1,
                               SDLK_2,   SDLK_RETURN,  SDLK_BACKSPACE, SDLK_UP, SDLK_DOWN, SDLK_LEFT, SDLK_RIGHT,
                               SDLK_ESCAPE, SDLK_SPACE, SDLK_r,   SDLK_F2,    SDLK_F4,  SDLK_F11};
static int kbCapture = -1; // the KEYBOARD page's row waiting for a key, -1 none
static const int kbDefaults[KB_COUNT] = {SDLK_z,   SDLK_x,       SDLK_TAB,  SDLK_f,     SDLK_q,     SDLK_e,   SDLK_1,
                                         SDLK_2,   SDLK_RETURN,  SDLK_BACKSPACE, SDLK_UP, SDLK_DOWN, SDLK_LEFT, SDLK_RIGHT,
                                         SDLK_ESCAPE, SDLK_SPACE, SDLK_r,   SDLK_F2,    SDLK_F4};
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
    snprintf(kbRows[i], sizeof kbRows[i], "%s  %s", kbLabels[i], kbCapture == i ? "..." : name);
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
static int controller_button(int button) {
  if (faceLabels)
    switch (button) {
    case SDL_CONTROLLER_BUTTON_A:
      return A;
    case SDL_CONTROLLER_BUTTON_B:
      return B;
    case SDL_CONTROLLER_BUTTON_X:
      return X;
    case SDL_CONTROLLER_BUTTON_Y:
      return Y;
    default:
      break;
    }
  switch (button) {
  case SDL_CONTROLLER_BUTTON_A:
    return B;
  case SDL_CONTROLLER_BUTTON_B:
    return A;
  case SDL_CONTROLLER_BUTTON_X:
    return Y;
  case SDL_CONTROLLER_BUTTON_Y:
    return X;
  case SDL_CONTROLLER_BUTTON_BACK:
    return SELECT;
  case SDL_CONTROLLER_BUTTON_START:
    return START;
  case SDL_CONTROLLER_BUTTON_GUIDE:
    return MENU;
  case SDL_CONTROLLER_BUTTON_LEFTSTICK:
    return L3;
  case SDL_CONTROLLER_BUTTON_RIGHTSTICK:
    return R3;
  case SDL_CONTROLLER_BUTTON_PADDLE1:
    return P1;
  case SDL_CONTROLLER_BUTTON_PADDLE2:
    return P2;
  case SDL_CONTROLLER_BUTTON_PADDLE3:
    return P3;
  case SDL_CONTROLLER_BUTTON_PADDLE4:
    return P4;
  case SDL_CONTROLLER_BUTTON_LEFTSHOULDER:
    return L;
  case SDL_CONTROLLER_BUTTON_RIGHTSHOULDER:
    return R;
  case SDL_CONTROLLER_BUTTON_DPAD_UP:
    return UP;
  case SDL_CONTROLLER_BUTTON_DPAD_DOWN:
    return DOWN;
  case SDL_CONTROLLER_BUTTON_DPAD_LEFT:
    return LEFT;
  case SDL_CONTROLLER_BUTTON_DPAD_RIGHT:
    return RIGHT;
  default:
    return -1;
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
static int pointerX, pointerY;
static bool pointerDown;
static void script_mouse(void);
static bool pointerHeld; // the left button is down (pointerDown is that, held for at least a frame)
static int pointerPulse;
static int wheelSteps;     // the wheel's notches this frame (+ up), for RETRO_DEVICE_MOUSE
static int mouseWindowX, mouseWindowY; // the pointer over the window, for the library (the cores get it normalised)
/* A core's companion window (PD_ENV_SET_COMPANION): its picture in the middle of the window at a whole scale. */
static struct pd_companion compMsg;
static bool compPending, compActive, compHave;
static SDL_Texture *compTexture;
static int compTexW, compTexH;
/* The host's rows in the companion's SETTINGS (PD_ENV_FRONT_ROWS): the core asked (so the menu is the short one), the row
 * it pressed (acted on in run_game, after the frame), and SETTINGS picked in the menu (handed to the core once). */
enum { FRONT_SWAP, FRONT_FFSPEED, FRONT_REWIND, FRONT_LCD, FRONT_KEYBOARD, FRONT_HOTKEYS, FRONT_FULLSCREEN, FRONT_COUNT };
static bool frontRowsCore;
static int frontPress = -1;
static bool frontOpenSettings;
static bool libraryClick;              // a left press this frame
static bool libraryMenuClick;          // a right press this frame: the game under it opens its menu
static int libraryWheel;               // wheel notches this frame (+ up)
static bool menuMouseDown, menuMouseUp; // the host menu's left click edges this frame
static int menuWheel;                   // wheel notches this frame (+ up), the host menu's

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
static bool window_hotkey(const SDL_KeyboardEvent *k);
static void window_follow(const SDL_WindowEvent *w);
/* The game list's SEARCH field is open (library_searching): text input is on, and the keyboard types into it instead of
 * pressing the game's buttons; its Backspace, Enter and Escape edit, finish and clear it. */
static bool libraryText;
static void events(void) {
  pressed = 0;
  lastKey = 0;
  menuMouseDown = menuMouseUp = false;
  menuWheel = 0;
  script_rawkeys();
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
    if ((e.type == SDL_KEYDOWN || e.type == SDL_KEYUP) && kbCapture < 0 && window_hotkey(&e.key))
      continue; // F11 / Alt+Enter: the window's, never the game's
    if (libraryText) {
      if (e.type == SDL_TEXTINPUT) {
        library_text(e.text.text);
        continue;
      }
      if (e.type == SDL_KEYDOWN || e.type == SDL_KEYUP) {
        const SDL_Keycode k = e.key.keysym.sym;
        if (e.type == SDL_KEYDOWN)
          library_search_key(k == SDLK_BACKSPACE ? LIB_SEARCH_BACKSPACE : k == SDLK_ESCAPE ? LIB_SEARCH_CANCEL
                             : k == SDLK_RETURN || k == SDLK_KP_ENTER ? LIB_SEARCH_DONE : -1);
        continue;
      }
    }
    if (e.type == SDL_KEYDOWN && kbCapture >= 0)
      lastKey = (int)e.key.keysym.sym; // the KEYBOARD page's next key: the game sees nothing of it
    else if ((e.type == SDL_KEYDOWN || e.type == SDL_KEYUP) && !e.key.repeat)
      key(keyboard(e.key.keysym.sym), e.type == SDL_KEYDOWN);
    if (e.type == SDL_CONTROLLERBUTTONDOWN || e.type == SDL_CONTROLLERBUTTONUP)
      key(face(controller_button(e.cbutton.button)), e.type == SDL_CONTROLLERBUTTONDOWN);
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
    if (e.type == SDL_MOUSEBUTTONDOWN || e.type == SDL_MOUSEBUTTONUP) {
      mouseWindowX = e.button.x, mouseWindowY = e.button.y;
      pointer_at(e.button.x, e.button.y);
      pointerHeld = e.type == SDL_MOUSEBUTTONDOWN && e.button.button == SDL_BUTTON_LEFT;
      if (pointerHeld) {
        pointerPulse = 1; // a click the core sees even when press and release fall in one frame
        libraryClick = true;
      }
      if (e.type == SDL_MOUSEBUTTONDOWN && e.button.button == SDL_BUTTON_RIGHT)
        libraryMenuClick = true;
    }
#ifndef _WIN32
    // The cursor shows while a real mouse is used (not a touch screen's mouse events) and goes at the next key / button.
    if ((e.type == SDL_MOUSEMOTION && e.motion.which != SDL_TOUCH_MOUSEID) ||
        ((e.type == SDL_MOUSEBUTTONDOWN) && e.button.which != SDL_TOUCH_MOUSEID))
      SDL_ShowCursor(SDL_ENABLE);
    else if (e.type == SDL_KEYDOWN || e.type == SDL_CONTROLLERBUTTONDOWN || e.type == SDL_JOYBUTTONDOWN)
      SDL_ShowCursor(SDL_DISABLE);
#endif
    if (e.type == SDL_MOUSEMOTION) {
      mouseWindowX = e.motion.x, mouseWindowY = e.motion.y;
      pointer_at(e.motion.x, e.motion.y);
    }
    if (e.type == SDL_MOUSEWHEEL) {
      int steps = e.wheel.direction == SDL_MOUSEWHEEL_FLIPPED ? -e.wheel.y : e.wheel.y;
      wheelSteps += steps;
      libraryWheel += steps;
      menuWheel += steps;
    }
    if (e.type == SDL_WINDOWEVENT && e.window.event == SDL_WINDOWEVENT_FOCUS_LOST) {
      inputReset = true;
      held = pressed = 0;
      pointerHeld = false; // its button-up may go to the window that took the focus
      pointerPulse = 0;
      pointerDown = false;
      libraryClick = false;
      libraryWheel = 0;
    }
    if (e.type == SDL_WINDOWEVENT && e.window.event == SDL_WINDOWEVENT_SIZE_CHANGED)
      outputChanged = true;
    if (e.type == SDL_WINDOWEVENT)
      window_follow(&e.window);
  }
  script_mouse();
  script_resize();
  script_keys();
}
/* POCKET_MOUSE="TICK:X:Y[:c],...": where the cursor is (window pixels) from that tick on, ",c" clicking then (",r" a right click), for
 * tests; the same tick numbering as POCKET_KEYS. */
static struct {
  unsigned at;
  int x, y, wheel;
  bool click, menu; // 'c' a left click, 'r' a right one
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
        mscript[mscriptN].menu = c == 'r';
        mscriptN++;
      }
    }
  }
  for (int i = 0; i < mscriptN; i++)
    if (tick == mscript[i].at) {
      mouseWindowX = mscript[i].x, mouseWindowY = mscript[i].y;
      pointer_at(mscript[i].x, mscript[i].y);
      if (mscript[i].click) {
        pointerPulse = 1;
        libraryClick = true;
        menuMouseDown = menuMouseUp = true; // a click is a press and a release
      }
      if (mscript[i].menu)
        libraryMenuClick = true;
      wheelSteps += mscript[i].wheel;
      libraryWheel += mscript[i].wheel;
      menuWheel += mscript[i].wheel;
    }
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
  bool rewind, lcd;
  bool swapAB; // the controller's A / B and X / Y the other way round (devices disagree on which is SDL's "A")
  bool gcAspect; // DOLPHIN CORE > ASPECT: false 4:3 (the game's own), true 16:9 (the widescreen hack)
  int gcScale;   // DOLPHIN CORE > RESOLUTION: 1x, 2x or 3x the console's own picture
  int hotkey[HK_ACTIONS]; // the HOTKEYS page's button per action, -1 none
  int dsHotkey[HK_ACTIONS];
  int modifier;
  bool fullscreen; // the FULLSCREEN setting (F11 / Alt+Enter on a desktop)
  int panel;       // the PANEL setting: 0 = the window's size, else a preset the core lays out for
  bool sharedSaves;
  // The desktop window as it was left (windowedHost only): its size, its place (winPlaced), and whether it was maximized.
  int winW, winH, winX, winY;
  bool winPlaced, maximized;
  bool web;        // WEB COMPANION: the core's picture in a browser on the local network
  int volume;      // GAME VOLUME: 20..100, the core's samples scaled on their way to the device
  bool muted;      // MUTE GAME
  char romDir[PATH_MAX], saveDir[PATH_MAX]; // a folder of the player's, from SETTINGS > FOLDERS (Windows)
} hostSet = {
  .hotkey = {R2, L2, -1, -1},
  .dsHotkey = {R2, L2, -1, -1},
  .modifier = SELECT,
  .gcAspect = true, // 16:9, the manual's default (a 4:3 picked in host.ini stays)
  .gcScale = 2,
  .volume = 100,
};
static char hostIni[PATH_MAX];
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
  bool modifierSaved = false;
  while (f && fgets(line, sizeof line, f)) {
    line[strcspn(line, "\r\n")] = 0;
    if (!strncmp(line, "rom_dir=", 8)) {
      snprintf(hostSet.romDir, sizeof hostSet.romDir, "%s", line + 8);
      path_normalize(hostSet.romDir);
      continue;
    }
    if (!strncmp(line, "save_dir=", 9)) {
      snprintf(hostSet.saveDir, sizeof hostSet.saveDir, "%s", line + 9);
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
  }
  if (f)
    fclose(f);
  kb_keep_ab();
  if (!modifierSaved && hostSet.dsHotkey[HK_FF] == R3 && hostSet.dsHotkey[HK_REWIND] == L3) {
    hostSet.dsHotkey[HK_FF] = R2;
    hostSet.dsHotkey[HK_REWIND] = L2;
  }
  ds_hotkeys_follow_modifier();
  swapFace = hostSet.swapAB;
  shared_saves_use(hostSet.sharedSaves);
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
  fprintf(f, "rom_dir=%s\nsave_dir=%s\n", hostSet.romDir, hostSet.saveDir);
  fprintf(f, "hk_modifier=%s\n", key_name(hostSet.modifier));
  for (int i = 0; i < HK_ACTIONS; i++) {
    fprintf(f, "hk_%s=%s\n", hotkeyIds[i], key_name(hostSet.hotkey[i]));
    fprintf(f, "ds_hk_%s=%s\n", hotkeyIds[i], key_name(hostSet.dsHotkey[i]));
  }
  for (int i = 0; i < KB_COUNT; i++)
    fprintf(f, "kb_%s=%d\n", kbIds[i], kbKeys[i]);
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
static bool window_is_fullscreen(void) {
  return window && (SDL_GetWindowFlags(window) & SDL_WINDOW_FULLSCREEN) != 0;
}
static void window_set_fullscreen(bool on) {
  if (!windowedHost || !window || on == window_is_fullscreen())
    return;
  // The desktop's own mode: no mode switch, Alt+Tab stays quick, the picture is laid out again for the new size.
  SDL_SetWindowFullscreen(window, on ? SDL_WINDOW_FULLSCREEN_DESKTOP : 0);
  hostSet.fullscreen = on;
  outputChanged = true;
  host_save();
}
/* F11, or Alt+Enter: fullscreen on / off. True when the key was this (its release too, so the game never sees half of
 * it: Enter is START). */
static bool window_hotkey(const SDL_KeyboardEvent *k) {
  const bool f11 = k->keysym.sym == SDLK_F11;
  const bool altEnter = (k->keysym.sym == SDLK_RETURN || k->keysym.sym == SDLK_KP_ENTER) && (k->keysym.mod & KMOD_ALT);
  if (!windowedHost || !(f11 || altEnter))
    return false;
  if (k->type == SDL_KEYDOWN && !k->repeat)
    window_set_fullscreen(!window_is_fullscreen());
  return true;
}
/* The window as the player leaves it: its size and place while it's a normal window, and whether it's maximized
 * (written to host.ini on quit, host_save). */
static void window_follow(const SDL_WindowEvent *w) {
  if (!windowedHost || !window || window_is_fullscreen())
    return;
  const Uint32 flags = SDL_GetWindowFlags(window);
  if (w->event == SDL_WINDOWEVENT_MAXIMIZED)
    hostSet.maximized = true;
  else if (w->event == SDL_WINDOWEVENT_RESTORED)
    hostSet.maximized = (flags & SDL_WINDOW_MAXIMIZED) != 0;
  if (flags & (SDL_WINDOW_MAXIMIZED | SDL_WINDOW_MINIMIZED))
    return;
  if (w->event == SDL_WINDOWEVENT_SIZE_CHANGED || w->event == SDL_WINDOWEVENT_RESIZED)
    SDL_GetWindowSize(window, &hostSet.winW, &hostSet.winH);
  if (w->event == SDL_WINDOWEVENT_MOVED) {
    SDL_GetWindowPosition(window, &hostSet.winX, &hostSet.winY);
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
static bool optionsChanged;
static bool coreIsDolphin; // the GameCube / Wii core, loaded for an .iso / .ciso / .rvz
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
/* XD's 16:9 Action Replay code (Dolphin's wiki: the projection, its culling fixes and the aspect constant). */
static const char *xd_169_code(void) {
  return "042EB168 00001783+042EB16C 000017EA+0400F614 60000000+0405C984 60000000+"
         "040875BC 60000000+0405C8AC 60000000+04086A34 60000000+04086930 60000000+"
         "044ED860 3FC962F9";
}
/* The core reads a game's local INI (User/GameSettings/<id>.ini) with its own code list: write XD's, so the code is
 * there to switch on at load. The file is ours; a game without it (every other disc) never sees the code. */
static void gc_write_xd_ini(void) {
  if (!gcGameIsXD) return;
  char dir[PATH_MAX * 2], path[PATH_MAX * 2 + 32];
  snprintf(dir, sizeof dir, "%s/User/GameSettings", savesDir);
  pd_mkdir(dir);
  snprintf(path, sizeof path, "%s/GXXE01.ini", dir);
  if (exists(path))
    return; // a file the player added codes to stays theirs
  FILE *f = fopen(path, "wb");
  if (!f) return;
  fprintf(f,
          "[ActionReplay]\n$XD 16:9\n"
          "042EB168 00001783\n042EB16C 000017EA\n0400F614 60000000\n0405C984 60000000\n"
          "040875BC 60000000\n0405C8AC 60000000\n04086A34 60000000\n04086930 60000000\n"
          "044ED860 3FC962F9\n");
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
      return gcGameIsXD ? "enabled" : "disabled";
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
static enum retro_pixel_format textureFormat; // what frameTexture was made for: a core of another format needs a new one
static bool textureHw;                        // frameTexture holds a hardware core's read-back frame
static double srcRate = 32768, rateTrim = 1;   // the core's audio rate (SET_SYSTEM_AV_INFO can change it), the pacing's trim
static double coreAspect; // how wide the core asks its frames to be shown (Dolphin's widescreen hack: 16:9); SET_GEOMETRY's own field doesn't carry it
static bool ffNow, rewindingNow, ffQuick; // ffQuick: the quick menu's FF toggle, until it is turned off again
static int ffSpeedNow = 1;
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
static bool hw_render_request(void *data) {
  struct retro_hw_render_callback *cb = data;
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
  // RGB565 / XRGB8888 words.
  frameTexture = SDL_CreateTexture(renderer,
                                   hwOn ? SDL_PIXELFORMAT_ABGR8888
                                   : pixelFormat == RETRO_PIXEL_FORMAT_XRGB8888 ? SDL_PIXELFORMAT_ARGB8888
                                   : pixelFormat == RETRO_PIXEL_FORMAT_RGB565 ? SDL_PIXELFORMAT_RGB565
                                                                              : SDL_PIXELFORMAT_ARGB1555,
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
      v->value = gcGameIsXD ? "enabled" : "disabled";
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
  case PD_ENV_SET_FAST_FORWARD:
    ffQuick = data && *(const bool *)data;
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
    return true;
  }
  case PD_ENV_SET_TOUCH_PANEL: {
    const struct pd_touch_panel *p = data;
    panelPending = p && p->active && p->pixels && p->src_w > 0 && p->src_h > 0 && p->w > 0 && p->h > 0;
    if (panelPending)
      panelMsg = *p;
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
    if (f->press >= 0 && f->press < FRONT_COUNT)
      frontPress = f->press;
    static const char *const labels[FRONT_COUNT] = {"A/B BUTTONS", "FF SPEED", "REWIND", "LCD FILTER", "KEYBOARD",
                                                    "HOTKEYS",     "FULLSCREEN"};
    // Their places in the app's SETTINGS: GAME BUTTONS / HOTKEYS are CONTROLS, FF SPEED / REWIND FF / SPEED, the LCD
    // look SCREEN (its DISPLAY OPTIONS).
    static const char *const groups[FRONT_COUNT] = {"CONTROLS", "FF / SPEED", "FF / SPEED", "SCREEN", "CONTROLS",
                                                    "CONTROLS", "SCREEN"};
    // FULLSCREEN (last) only on a desktop: a handheld and gamescope always fill the screen.
    f->count = windowedHost ? FRONT_COUNT : FRONT_FULLSCREEN;
    for (int i = 0; i < f->count; i++) {
      snprintf(f->label[i], sizeof f->label[i], "%s", labels[i]);
      snprintf(f->group[i], sizeof f->group[i], "%s", groups[i]);
      f->value[i][0] = 0;
    }
    snprintf(f->value[FRONT_SWAP], 24, "%s", hostSet.swapAB ? "SWAPPED" : "NORMAL");
    if (hostSet.ffSpeed)
      snprintf(f->value[FRONT_FFSPEED], 24, "%dx", hostSet.ffSpeed);
    else
      snprintf(f->value[FRONT_FFSPEED], 24, "MAX");
    snprintf(f->value[FRONT_REWIND], 24, "%s", hostSet.rewind ? "ON" : "OFF");
    snprintf(f->value[FRONT_LCD], 24, "%s", hostSet.lcd ? "ON" : "OFF");
    if (windowedHost)
      snprintf(f->value[FRONT_FULLSCREEN], 24, "%s", window_is_fullscreen() ? "ON" : "OFF");
    f->open_settings = frontOpenSettings;
    frontOpenSettings = false;
    return true;
  }
  case PD_ENV_SET_HUD: {
    struct pd_hud *h = data;
    if (h && h->active == PD_ENV_PROBE) { // the core asks whether we draw it: yes
      h->active = 1;
      return true;
    }
    hudPending = h && h->active && h->pixels && h->src_w > 0 && h->src_h > 0 && h->w > 0 && h->h > 0;
    hudHave = true;
    if (hudPending)
      hudMsg = *h;
    return true;
  }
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
static double presentMs;
static void present_game(const struct pd_menu *menu) {
  int ow = W, oh = H;
  SDL_GetRendererOutputSize(renderer, &ow, &oh);
  SDL_RenderClear(renderer);
  frameRect = frame_place(ow, oh);
  if (frameTexture && frameW > 0) {
    SDL_Rect src = {0, 0, frameW, frameH};
    SDL_FRect dst = {(float)frameRect.x, (float)frameRect.y, (float)frameRect.w, (float)frameRect.h};
    SDL_RenderCopyF(renderer, frameTexture, &src, &dst);
  }
  // The core's touch panel: its full 256 x 192 bottom screen, scaled once, here, to the panel's place in the output.
  if (panelActive && panelMsg.pixels && frameW > 0 && frameH > 0) {
    if (!panelTexture || panelTexW != panelMsg.src_w || panelTexH != panelMsg.src_h) {
      if (panelTexture)
        SDL_DestroyTexture(panelTexture);
      panelTexture = SDL_CreateTexture(renderer, SDL_PIXELFORMAT_ARGB8888, SDL_TEXTUREACCESS_STREAMING,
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
      SDL_RenderCopyF(renderer, panelTexture, NULL, &dst);
    }
  }
  // The core's field HUD, from its own 256 x 192 picture: the frame's canvas is scaled to the window, and at a ZOOM step a
  // HUD blended into the canvas would be resampled with the picture. Drawn here it keeps the window's pixels at every step.
  if (hudActive && hudMsg.pixels && hudMsg.src_w > 0 && hudMsg.src_h > 0 && frameW > 0 && frameH > 0) {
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
      const float sx = (float)frameRect.w / (float)frameW, sy = (float)frameRect.h / (float)frameH;
      const float bx = (float)frameRect.x + hudMsg.x * sx, by = (float)frameRect.y + hudMsg.y * sy;
      const float bw = hudMsg.w * sx, bh = hudMsg.h * sy;
      // SMALL / NORMAL: each quarter of the picture at its own corner of the box, a quarter of the box's size, as the core's
      // in-canvas blend places it. Drawn from the picture's own pixels in one go, a quarter is as sharp here as at 2x.
      if (hudMsg.pct >= 100) {
        SDL_FRect dst = {bx, by, bw, bh};
        SDL_RenderCopyF(renderer, hudTexture, NULL, &dst);
      } else {
        const float qw = bw * hudMsg.pct / 200.0f, qh = bh * hudMsg.pct / 200.0f;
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
  render_lcd();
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
    SDL_RenderPresent(renderer);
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
  uint64_t t = SDL_GetPerformanceCounter();
  SDL_RenderPresent(renderer);
  presentMs += (double)(SDL_GetPerformanceCounter() - t) * 1000.0 / SDL_GetPerformanceFrequency();
}
static bool capture(const char *path) {
  int w = W, h = H;
  SDL_GetRendererOutputSize(renderer, &w, &h);
  uint32_t *px = malloc((size_t)w * h * 4);
  bool ok = px && SDL_RenderReadPixels(renderer, NULL, SDL_PIXELFORMAT_ARGB8888, px, w * 4) == 0;
  for (int i = 0; ok && i < w * h; i++)
    px[i] &= 0xFFFFFF;
  ok = ok && pd_png_write(path, w, h, px);
  free(px);
  return ok;
}

/* ---- audio: the core's samples resampled to the device, a little faster or slower to keep its queue near 60 ms
 * (the screen paces the game, not the sound card); fast-forward keeps every Nth sample, so it plays sped up. ---- */
static double resamplePos;
static int16_t prevL, prevR;
static unsigned audioSkip, audioKeepEvery = 1;
static bool muted;
static void audio_open(void) {
  SDL_AudioSpec want = {0};
  want.freq = OUT_RATE;
  want.format = AUDIO_S16SYS;
  want.channels = 2;
  want.samples = 512;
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
static size_t audio_batch(const int16_t *in, size_t frames) {
  static int16_t out[4096 * 2];
  if (!audio || muted || hostSet.muted)
    return frames;
  const double gain = hostSet.volume / 100.0; // GAME VOLUME
  size_t n = 0;
  double step = srcRate * rateTrim / OUT_RATE;
  const bool room = SDL_GetQueuedAudioSize(audio) < OUT_RATE * 4 / 5; // never more than 200 ms behind
  for (size_t i = 0; i < frames; i++) {
    if (audioSkip++ % audioKeepEvery)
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
  if (n && room)
    SDL_QueueAudio(audio, out, (Uint32)(n * 4));
  return frames;
}
static void audio_sample(int16_t l, int16_t r) {
  int16_t s[2] = {l, r};
  audio_batch(s, 1);
}
static void audio_trim(double gameHz, double paceHz) {
  double rate = paceHz > 0 && gameHz > 0 ? paceHz / gameHz : 1;
  if (audio) {
    double queued = SDL_GetQueuedAudioSize(audio) / 4.0, target = OUT_RATE * 0.06;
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
  if (port)
    return 0;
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
static void pacing_start(double gameHz) {
  SDL_DisplayMode mode = {0};
  screenHz = SDL_GetCurrentDisplayMode(0, &mode) == 0 ? mode.refresh_rate : 0;
  SDL_RendererInfo info;
  vsyncPaced = !getenv("POCKET_NO_VSYNC") && screenHz >= 58 && screenHz <= 62 &&
               SDL_GetRendererInfo(renderer, &info) == 0 && (info.flags & SDL_RENDERER_PRESENTVSYNC) && gameHz > 0;
}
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
/* POCKET_PERF=1: every 5 s, how the frames went. */
static double emuMs;
static void perf_frame(uint64_t start, double hz) {
  static int on = -1, n, late;
  static double sum, worst, presents, emus;
  static uint64_t windowStart;
  if (on < 0)
    on = getenv("POCKET_PERF") != NULL;
  if (!on)
    return;
  uint64_t end = SDL_GetPerformanceCounter(), f = SDL_GetPerformanceFrequency();
  double work = (double)(end - start) * 1000.0 / f;
  if (!windowStart)
    windowStart = end;
  n++;
  sum += work;
  presents += presentMs;
  emus += emuMs;
  presentMs = emuMs = 0;
  worst = work > worst ? work : worst;
  late += work > 1000.0 / hz;
  if (end - windowStart >= 5 * f) {
    fprintf(stderr,
            "perf: %d frames in %.1f s, core %.2f ms, work %.2f ms avg (%.2f in present) / %.2f worst, %d late, "
            "screen %d Hz, %s, audio queued %u B\n",
            n, (double)(end - windowStart) / f, emus / n, sum / n, presents / n, worst, late, screenHz,
            vsyncPaced ? "paced by the screen" : "paced by the timer", audio ? SDL_GetQueuedAudioSize(audio) : 0);
    if (rewindWindowMs > 0) {
      fprintf(stderr, "perf: rewind %.2f ms a frame (%d states, %.1f MB, one every %d frames)\n", rewindWindowMs / n,
              rewindCount, rewindBytes / 1048576.0, rewindEvery);
      rewindWindowMs = 0;
    }
    n = late = 0;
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
    return ok;
  }
  Uint64 t0 = SDL_GetPerformanceCounter();
  size_t n;
  unsigned char *d;
  if (hwOn)
    d = read_file(ss, &n, 512u << 20); // a GameCube state runs past 64 MB
#ifdef POCKET_PC_GAMES
  else if (big)
    d = pc_state_read(ss, &n, (size_t)1 << 30);
#endif
  else
    d = read_file(ss, &n, 64u << 20);
  Uint64 t1 = SDL_GetPerformanceCounter();
  bool ok = d && core.unserialize(d, n);
  free(d);
  if (big) {
    double f = (double)SDL_GetPerformanceFrequency() / 1000.0;
    fprintf(stderr, "state: loaded %zu MB in %.0f ms (read %.0f ms)%s\n", n >> 20,
            (double)(SDL_GetPerformanceCounter() - t0) / f, (double)(t1 - t0) / f, ok ? "" : ", failed");
  }
  if (ok)
    rewind_clear(); // its differences lead back from another history
  return ok;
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
static const char *core_for(const char *path) {
  const char *ext = strrchr(path, '.');
  if (ext && !strcasecmp(ext, ".gba"))
    return "pokedaisy_gba_libretro" PD_CORE_EXT;
  if (ext && (!strcasecmp(ext, ".gb") || !strcasecmp(ext, ".gbc")))
    return "pokedaisy_gbc_libretro" PD_CORE_EXT;
  if (ext && !strcasecmp(ext, ".nds"))
    return "pokedaisy_ds_libretro" PD_CORE_EXT;
#ifdef POCKET_PC_GAMES
  // A PC fan game (Pokemon Essentials on RPG Maker XP): its Game.ini / mkxp.json, or the game folder zipped as .mkxpz.
  const char *base = strrchr(path, '/');
  base = base ? base + 1 : path;
  if (!strcasecmp(base, "Game.ini") || !strcasecmp(base, "mkxp.json") || (ext && !strcasecmp(ext, ".mkxpz")))
    return "mkxp-z_libretro" PD_CORE_EXT;
#endif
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
    static const char *const codes[] = {"ADA", "APA", "CPU", "IPK", "IPG", "IRB", "IRA", "IRE", "IRD"};
    for (size_t i = 0; n >= 0x10 && i < sizeof codes / sizeof *codes; i++)
      if (!memcmp(h + 0x0C, codes[i], 3))
        return true;
    return false;
  }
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
// The host menu's rows, top to bottom (fast-forward is the FAST FORWARD hotkey's, held).
enum { M_RESUME, M_SAVE, M_LOAD, M_HOTKEYS, M_KEYBOARD, M_DOLPHIN, M_REWIND, M_FFSPEED, M_VOLUME, M_MUTE, M_LCD,
       M_FULLSCREEN, M_SWAP, M_WEB, M_QUIT,
       M_SETTINGS, // a core with the host's rows in its SETTINGS: the short menu's way there
       M_COUNT };
/* The menu's rows by place: every row, or, for a core that shows the host's rows in its own SETTINGS
 * (PD_ENV_FRONT_ROWS), RESUME / SAVE / LOAD / SETTINGS / QUIT. DOLPHIN CORE only shows for a GameCube game. */
static const int MENU_FULL[] = {M_RESUME, M_SAVE, M_LOAD, M_HOTKEYS, M_KEYBOARD, M_DOLPHIN, M_REWIND, M_FFSPEED, M_VOLUME, M_MUTE,
                                M_LCD, M_FULLSCREEN, M_SWAP, M_WEB, M_QUIT};
static const int MENU_SHORT[] = {M_RESUME, M_SAVE, M_LOAD, M_SETTINGS, M_QUIT};
/* A line over the game list while it waits on something: a zipped game being unpacked (a DS one runs to 512 MB). */
static const char *libraryBusy;
static void library_present(struct pd_menu *page);
static void unpacking_notice(void) {
  SDL_PumpEvents();
  libraryBusy = "Unpacking the game...";
  library_present(NULL);
  libraryBusy = NULL;
}
static void run_game(const char *path, int maxFrames, const char *shot, bool fromList) {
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
  char corePath[PATH_MAX * 2];
  const char *dir = getenv("POCKET_CORE_DIR") ? getenv("POCKET_CORE_DIR") : exeDir;
  snprintf(corePath, sizeof corePath, "%s/%s", dir, coreName ? coreName : "");
  if (!coreName || !core_open(corePath)) {
    appError = 1;
    notice(coreName ? "Core missing: put it beside " PD_HOST_NAME : "Unsupported ROM");
    return;
  }
  coreIsDolphin = !strcmp(coreName, "dolphin_libretro" PD_CORE_EXT);
  gc_detect_game(path);
  gcActiveAspect = hostSet.gcAspect;
  struct retro_system_info system = {0};
  core.get_system_info(&system);
  size_t romSize = 0;
  unsigned char *rom = system.need_fullpath ? NULL : read_file(path, &romSize, 64u << 20);
  if (!system.need_fullpath && (!rom || romSize < 0x150)) {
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
  char sav[PATH_MAX * 2], ss[PATH_MAX * 2], backups[PATH_MAX * 2];
  if (saveFile) {
    snprintf(sav, sizeof sav, "%s", saveFile);
    snprintf(backups, sizeof backups, "%s/backups", root);
  } else {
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
  const bool dsGame = !strcmp(coreName, "pokedaisy_ds_libretro" PD_CORE_EXT);
  int *hotkeys = dsGame ? hostSet.dsHotkey : hostSet.hotkey;
  // armGBA's states aren't mGBA's: each core its own file.
  {
    // The state's file name, then joined by path_child (lengths checked by hand): a states folder the player picks is
    // as long as a path can be, which -Wformat-truncation counts against ss.
    char file[PATH_MAX];
    const char *suffix = strstr(coreName, "_gba_") ? ".armgba.ss" : ".ss";
    const size_t n = strlen(name), m = strlen(suffix);
    file[0] = 0;
    if (n + m < sizeof file) {
      memcpy(file, name, n);
      memcpy(file + n, suffix, m + 1);
    }
    path_child(ss, sizeof ss, statesDir, file);
  }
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
  if (coreIsDolphin && !gc_cards_backup(savesDir, backups)) {
    free(rom);
    dlclose(core.dl);
    appError = 1;
    notice("Memory card backup failed; game not opened");
    return;
  }
  if (!save_backup(sav, sharedSave ? name : NULL, backups)) {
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
  if (!core.load_game(&info)) {
    hw_close(); // a hardware core may have made its context before the disc failed
    core.deinit();
#ifdef POCKET_PC_GAMES
    hwgl_stop();
#endif
    dlclose(core.dl);
    coreIsDolphin = false;
    free(rom);
    appError = 1;
    notice("ROM load failed");
    return;
  }
  if (coreIsDolphin && core.set_controller_port_device) {
    // Dolphin's GameCube pad exists only once the frontend plugs it into the port; without this every button reads 0.
    core.set_controller_port_device(0, RETRO_DEVICE_JOYPAD);
    fprintf(stderr, "GameCube: controller in port 1\n");
    fflush(stderr);
  }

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
  srcRate = av.timing.sample_rate > 0 ? av.timing.sample_rate : 32768;
  double hz = av.timing.fps > 0 ? av.timing.fps : 59.7275;
  frameW = frameH = 0;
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
  int rewindMB = getenv("POCKET_REWIND_MB") ? atoi(getenv("POCKET_REWIND_MB")) : 32;
  rewindBudget = (size_t)(rewindMB > 0 ? rewindMB : 32) << 20; // a bad value (negative, 0) is the default
  rewindTick = 0;
  // A PC game's state is 512 MB: a step back every other frame can't be kept.
#ifdef POCKET_PC_GAMES
  const bool noRewind = pcGame;
#else
  const bool noRewind = false;
#endif
  bool menuOpen = false, leave = false;
  struct pd_menu menu = {0}, hkMenu = {0};
  static char rows[M_COUNT][40], hkRows[HK_ACTIONS + 1][40];
  static const char *rowPtrs[M_COUNT], *hkPtrs[HK_ACTIONS + 1];
  static const char *const hkNames[HK_ACTIONS] = {"FAST FORWARD", "REWIND", "SAVE STATE", "LOAD STATE"};
  bool hkPage = false, kbPage = false, gcPage = false;
  bool frontPage = false; // KEYBOARD / HOTKEYS opened from the companion's SETTINGS: leaving it goes back there
  struct pd_menu gcMenu;
  static const char *gcPtrs[5] = {"ASPECT  4:3", "ASPECT  16:9", "RESOLUTION  1x", "RESOLUTION  2x", "RESOLUTION  3x"};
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
  quickOpen = false, quickSel = 0;
  web_clear_frame(); // the game list's own state stays out of the page
  pacing_start(hz);
  while (running && !leave) {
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
    bool menuKey = down(MENU) || (comboMenu && menuChordDown && (pressed & menuChord));
    snprintf(rows[M_RESUME], 40, "RESUME");
    snprintf(rows[M_SAVE], 40, "SAVE STATE");
    snprintf(rows[M_LOAD], 40, "LOAD STATE");
    // A label and its value, each in the player's language (pd_menu translates whole rows only).
    if (hostSet.ffSpeed)
      snprintf(rows[M_FFSPEED], 40, "%s  %dx", pd_tr("FF SPEED"), hostSet.ffSpeed);
    else
      snprintf(rows[M_FFSPEED], 40, "%s  %s", pd_tr("FF SPEED"), pd_tr("MAX"));
    snprintf(rows[M_REWIND], 40, "%s  %s", pd_tr("REWIND"), pd_tr(hostSet.rewind ? "ON" : "OFF"));
    snprintf(rows[M_VOLUME], 40, "%s  %d%%", pd_tr("GAME VOLUME"), hostSet.volume);
    snprintf(rows[M_MUTE], 40, "%s  %s", pd_tr("MUTE GAME"), pd_tr(hostSet.muted ? "ON" : "OFF"));
    snprintf(rows[M_LCD], 40, "%s  %s", pd_tr("LCD FILTER"), pd_tr(hostSet.lcd ? "ON" : "OFF"));
    snprintf(rows[M_FULLSCREEN], 40, "%s  %s", pd_tr("FULLSCREEN"), pd_tr(hostSet.fullscreen ? "ON" : "OFF"));
    snprintf(rows[M_SWAP], 40, "%s  %s", pd_tr("A/B BUTTONS"), pd_tr(hostSet.swapAB ? "SWAPPED" : "NORMAL"));
    snprintf(rows[M_HOTKEYS], 40, "HOTKEYS");
    snprintf(rows[M_KEYBOARD], 40, "KEYBOARD");
    snprintf(rows[M_DOLPHIN], 40, "DOLPHIN CORE  %s %dx", hostSet.gcAspect ? "16:9" : "4:3", hostSet.gcScale);
    snprintf(rows[M_WEB], 40, "WEB COMPANION  %s", hostSet.web ? "ON" : "OFF");
    snprintf(rows[M_QUIT], 40, fromList ? "QUIT TO GAME LIST" : "QUIT");
    snprintf(rows[M_SETTINGS], 40, "SETTINGS");
    menuCount = 0;
    const int *menuBase = frontRowsCore ? MENU_SHORT : MENU_FULL;
    const int menuBaseN = frontRowsCore ? (int)(sizeof MENU_SHORT / sizeof *MENU_SHORT) : (int)(sizeof MENU_FULL / sizeof *MENU_FULL);
    for (int i = 0; i < menuBaseN; i++)
      if (menuBase[i] != M_DOLPHIN || coreIsDolphin)
        menuMap[menuCount++] = menuBase[i];
    for (int i = 0; i < menuCount; i++)
      rowPtrs[i] = rows[menuMap[i]];
    for (int i = 0; i < HK_ACTIONS; i++) {
      snprintf(hkRows[i], 40, "%s  %s", pd_tr(hkNames[i]), capturing == i ? "..." : hotkey_label(hotkeys[i]));
      hkPtrs[i] = hkRows[i];
    }
    snprintf(hkRows[HK_ACTIONS], 40, "%s  %s", pd_tr("MODIFIER"),
             capturing == HK_ACTIONS ? "..." : hotkey_label(hostSet.modifier));
    hkPtrs[HK_ACTIONS] = hkRows[HK_ACTIONS];
    for (int i = 0; i < KB_COUNT; i++) {
      const char *name = kbKeys[i] ? SDL_GetKeyName((SDL_Keycode)kbKeys[i]) : "OFF";
      snprintf(kbRows[i], 48, "%s  %s", kbLabels[i], kbCapture == i ? "..." : name);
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
      hkPage = false, kbPage = false, frontPage = false;
      confirming = 0;
      capturing = -1;
      kbCapture = -1;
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
          notice(state_file(ss, true) ? "State saved" : "State save failed");
          quickOpen = false;
        } else if (!exists(ss)) {
          notice("No state saved yet");
        } else {
          notice(state_file(ss, false) ? "State loaded" : "State load failed");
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
    if (hkFired & (1u << HK_SAVE))
      notice(state_file(ss, true) ? "State saved" : "State save failed");
    if (hkFired & (1u << HK_LOAD))
      notice(!exists(ss) ? "No state saved yet" : state_file(ss, false) ? "State loaded" : "State load failed");
    if ((hkFired & (1u << HK_REWIND)) && !hostSet.rewind)
      notice("REWIND is off: turn it on in the menu");
    int menuClicked = -1;
    const bool menuFrame = menuOpen; // the frame that closes the menu is still the menu's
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
          notice(state_file(ss, false) ? "State loaded" : "State load failed");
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
          notice(state_file(ss, true) ? "State saved" : "State save failed");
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
          window_set_fullscreen(!window_is_fullscreen());
          break;
        case M_SWAP:
          hostSet.swapAB = swapFace = !hostSet.swapAB;
          held = 0; // the button that chose this is now the other one: let it go
          host_save();
          break;
        case M_HOTKEYS:
          hkPage = true, kbPage = false;
          pd_menu_init(&hkMenu, "HOTKEYS", hkPtrs, HK_ACTIONS + 1);
          hkMenu.overlay = true;
          break;
        case M_KEYBOARD:
          kbPage = true, hkPage = false;
          kb_menu_open();
          break;
        case M_DOLPHIN:
          gcPage = true, hkPage = false, kbPage = false;
          pd_menu_init(&gcMenu, "DOLPHIN CORE", gcPtrs, 5);
          gcMenu.selected = hostSet.gcAspect ? 1 : 0;
          gcMenu.overlay = true;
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
    if (menuFrame) {
      muted = true;
      gameKeys = 0;
      present_game(menuOpen ? (confirming ? &confirmMenu : gcPage ? &gcMenu : hkPage ? &hkMenu : kbPage ? &kbMenu : &menu) : NULL);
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
    bool ff = !rewinding && ((hkOn & (1u << HK_FF)) || ffQuick);
    int runs = 1;
    if (ff) {
      double cost = emuMs > 0 ? emuMs : 4;
      runs = hostSet.ffSpeed ? hostSet.ffSpeed : (int)(800.0 / hz / cost);
      runs = runs < 2 ? 2 : runs > 30 ? 30 : runs;
    }
    ffNow = ff;
    ffSpeedNow = runs;
    rewindingNow = rewinding;
    audioKeepEvery = (unsigned)runs;
    // The mouse as the app's touch screen: a press lasts a frame at least, so a quick click still taps.
    pointerDown = pointerHeld || pointerPulse > 0;
    if (pointerPulse > 0)
      pointerPulse--;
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
      gameKeys = joypad((held & ~hotkeyMask & ~((1u << MENU) | (1u << FFKEY) | (1u << RWKEY))) | modifierPulse);
    // The core's memory only exists once its emulation thread has started, so switch XD's code on at the first frame
    // that can take it (the local game INI holds it; retro_cheat_set finds it by its lines).
    static bool gcCheatApplied;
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
    } else {
      for (int i = 0; i < runs && running; i++) {
        core.run();
        wheelSteps = 0; // the core has read this frame's notches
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
    emuMs = (double)(SDL_GetPerformanceCounter() - t) * 1000.0 / SDL_GetPerformanceFrequency() / runs;
    // A host row pressed in the companion's SETTINGS (PD_ENV_FRONT_ROWS), as the menu's own row does.
    if (frontPress >= 0) {
      const int row = frontPress;
      frontPress = -1;
      switch (row) {
      case FRONT_SWAP:
        hostSet.swapAB = swapFace = !hostSet.swapAB;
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
#ifdef POCKET_PC_GAMES
    if (pcGame)
      pc_test_cheat(frames);
#endif
    present_game(NULL);
    if (maxFrames && frames >= maxFrames) {
      if (shot && !capture(shot))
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
  sram_write(sav, &sramCopy, true);
  free(sramCopy.data);
  rewind_clear();
  web_clear_frame(); // no companion of this game's stays on the page after it closes
  core.unload_game();
  hw_close();
  compActive = compPending = compHave = false;
  core.deinit();
  dlclose(core.dl);
  memset(&core, 0, sizeof core);
  coreIsDolphin = false;
  free(rom);
  if (audio)
    SDL_ClearQueuedAudio(audio);
  muted = false;
  held = pressed = 0;
}

// By the file name, whichever folder it is in.
static const char *base_name(const char *p) {
  const char *s = strrchr(p, '/');
  return s ? s + 1 : p;
}
/* ---- the library (library.c): the host's own SETTINGS rows, and its canvases and covers on the screen ---- */
static bool libraryKeyboard; // the game list's KEYBOARD row was picked: its loop opens the page
/* The host's own SETTINGS rows: the five every host has, SHARED SAVES only with folders to share with (sharedFound),
 * FULLSCREEN on a desktop (windowedHost) and the two folder rows on Windows. libRows maps the library's row number to
 * the row it is. */
enum { HR_LCD, HR_FF, HR_REWIND, HR_SHARED, HR_AB, HR_VOLUME, HR_MUTE, HR_WEB, HR_KEYBOARD, HR_FULLSCREEN, HR_ROMS_FOLDER, HR_SAVES_FOLDER, HR_COUNT };
static bool sharedFound;
static int libRows[HR_COUNT], libRowCount;
static int lib_rows_build(void) {
  libRowCount = 0;
  for (int r = HR_LCD; r <= HR_KEYBOARD; r++)
    if (r != HR_SHARED || sharedFound)
      libRows[libRowCount++] = r;
  if (windowedHost)
    libRows[libRowCount++] = HR_FULLSCREEN;
#ifdef _WIN32
  libRows[libRowCount++] = HR_ROMS_FOLDER;
  libRows[libRowCount++] = HR_SAVES_FOLDER;
#endif
  return libRowCount;
}
static int lib_row(int row) { return row >= 0 && row < libRowCount ? libRows[row] : row; }
static bool libraryReload;   // a folder changed: the loop rescans and opens the list again
static int libraryFolderPick; // the SETTINGS row picked (HR_ROMS_FOLDER / HR_SAVES_FOLDER), 0 = none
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
static unsigned char folderKinds[FOLDER_ROWS]; // 0 USE, 1 up, 2 folder, 3 drive, 4 unreadable, 5 default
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
static void folder_page_list(void) {
  int count = 0;
  if (folderDrivesPage) {
    folder_row(&count, "DEFAULT", 5, 0);
    folder_add_drives(&count);
    pd_menu_init(&folderMenu, folderTarget == HR_ROMS_FOLDER ? "ROMS FOLDER" : "SAVES FOLDER", folderPtrs, count);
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
  pd_menu_init(&folderMenu, folderTarget == HR_ROMS_FOLDER ? "ROMS FOLDER" : "SAVES FOLDER", folderPtrs, count);
  folderMenu.fixed = 3; // USE THIS FOLDER, DEFAULT and .. stay above the scrolling folders
  folderMenu.overlay = true;
}
static void folder_page_open(int row) {
  folderTarget = row;
  folderDrivesPage = false;
  const char *current = row == HR_ROMS_FOLDER ? romsDir : savesDir;
  snprintf(folderCwd, sizeof folderCwd, "%s", current);
  path_normalize(folderCwd);
  DIR *d = opendir(folderCwd);
  if (d)
    closedir(d);
  else {
    snprintf(folderCwd, sizeof folderCwd, "%s", root);
    path_normalize(folderCwd);
  }
  folderPage = true;
  folder_page_list();
}
static void folder_page_up(void) {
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
static void folder_page_choose(void) {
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
static void folder_page_wheel(int notches) {
  if (!folderMenu.count || !notches)
    return;
  int dir = notches > 0 ? -1 : 1;
  int steps = notches > 0 ? notches : -notches;
  if (steps > folderMenu.count)
    steps = folderMenu.count;
  for (int i = 0; i < steps; i++) {
    int next = folderMenu.selected + dir;
    if (next < 0 || next >= folderMenu.count)
      break; // no wrap: the wheel stops at the ends of the folder list
    folderMenu.selected = next;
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
                                       [HR_KEYBOARD] = "KEYBOARD",    [HR_FULLSCREEN] = "FULLSCREEN",
                                       [HR_ROMS_FOLDER] = "ROMS FOLDER", [HR_SAVES_FOLDER] = "SAVES FOLDER"};
  return LABELS[lib_row(row)];
}
static const char *lib_group(int row) {
  row = lib_row(row);
  if (row == HR_ROMS_FOLDER || row == HR_SAVES_FOLDER)
    return "FOLDERS";
  if (row == HR_VOLUME || row == HR_MUTE)
    return "SOUND";
  if (row == HR_WEB)
    return "APP";
  return row == HR_LCD || row == HR_FULLSCREEN ? "SCREEN" : row < HR_SHARED ? "FF / SPEED" : row == HR_SHARED ? "SAVES" : "CONTROLS";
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
    snprintf(out, (size_t)len, "%s", hostSet.web ? web_address() : "OFF");
  else if (row == HR_FF && hostSet.ffSpeed)
    snprintf(out, (size_t)len, "%dx", hostSet.ffSpeed);
  else if (row == HR_FF)
    snprintf(out, (size_t)len, "MAX");
  else if (row == HR_REWIND)
    snprintf(out, (size_t)len, "%s", hostSet.rewind ? "ON" : "OFF");
  else if (row == 3)
    snprintf(out, (size_t)len, "%s", hostSet.sharedSaves ? "ON" : "OFF");
  else if (row == 4)
    snprintf(out, (size_t)len, "%s", hostSet.swapAB ? "SWAPPED" : "NORMAL");
  else if (row == HR_FULLSCREEN)
    snprintf(out, (size_t)len, "%s", window_is_fullscreen() ? "ON" : "OFF");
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
static void lib_step(int row, int dir) {
  row = lib_row(row);
  if (row == HR_LCD)
    hostSet.lcd = !hostSet.lcd;
  else if (row == HR_VOLUME)
    hostSet.volume = hostSet.volume >= 100 ? 20 : hostSet.volume + 20;
  else if (row == HR_MUTE)
    hostSet.muted = !hostSet.muted;
  else if (row == HR_WEB) {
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
  } else if (row == HR_FF) {
    // MAX, 2x ... 8x, round.
    int v = hostSet.ffSpeed >= 8 ? 7 : hostSet.ffSpeed ? hostSet.ffSpeed - 1 : 0; // 0 MAX, 1..7 = 2x..8x
    v = (v + dir + 8) % 8;
    hostSet.ffSpeed = v ? v + 1 : 0;
  } else if (row == HR_REWIND)
    hostSet.rewind = !hostSet.rewind;
  else if (row == 3) {
    hostSet.sharedSaves = !hostSet.sharedSaves;
    shared_saves_use(hostSet.sharedSaves);
    library_saves();
  } else if (row == 4)
    hostSet.swapAB = swapFace = !hostSet.swapAB;
  else if (row == HR_FULLSCREEN) {
    window_set_fullscreen(!window_is_fullscreen()); // saves it
    return;
  } else if (row == HR_ROMS_FOLDER || row == HR_SAVES_FOLDER) {
    libraryFolderPick = row;
    return;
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
// SHARED SAVES only with folders to share, FULLSCREEN only on a desktop (windowedHost), the folders only on Windows:
// lib_rows_build counts them.
static struct lib_host libraryHost = {HR_KEYBOARD + 1, lib_label, lib_group, lib_value, lib_step, POCKET_VERSION};

/* The game list's source: the ROM folder (or LocalState's roms), then POCKET_ROM_DIRS. */
static int cmp(const void *a, const void *b);
static char *libPaths[1024];
static int libCount;
static int scan_roms(void) {
  int count = 0;
  char dirs[PATH_MAX * 2];
  char path[PATH_MAX * 2];
#ifdef _WIN32
  const char *dirSep = ";";
#else
  const char *dirSep = ":";
#endif
  snprintf(dirs, sizeof dirs, "%s%s%s", romsDir, getenv("POCKET_ROM_DIRS") ? dirSep : "",
           getenv("POCKET_ROM_DIRS") ? getenv("POCKET_ROM_DIRS") : "");
  char *save = NULL;
  bool firmware = false;
  for (char *dir = strtok_r(dirs, dirSep, &save); dir; dir = strtok_r(NULL, dirSep, &save), firmware = true) {
    DIR *d = opendir(dir);
    struct dirent *e;
    while (d && (e = readdir(d)) && count < 1024) {
      if (!core_for(e->d_name) && !rom_zipped(e->d_name))
        continue;
      char name[256];
      snprintf(path, sizeof path, "%s/%s", dir, e->d_name);
      if (rom_name(path, name, sizeof name) && core_for(name) && (!firmware || pokemon_rom(path, name)))
        libPaths[count++] = strdup(path);
    }
    if (d)
      closedir(d);
  }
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
static void library_viewport(int *ow, int *oh, int *scale, int *w, int *h, int *x0, int *y0) {
  int width = W, height = H;
  SDL_GetRendererOutputSize(renderer, &width, &height);
  int s = width / 560 < height / 400 ? width / 560 : height / 400;
  if (s < 1)
    s = 1;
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
/* The KEYBOARD page over the game list: its place in the list's canvas (a 320 x 240 page, scaled up whole) and a window
 * click mapped into that page, for the page's rows. */
static int keyPageScale = 1, keyPageX, keyPageY;
static void key_page_place(int w, int h) {
  keyPageScale = w / 320 < h / 240 ? w / 320 : h / 240;
  keyPageScale = keyPageScale < 1 ? 1 : keyPageScale;
  keyPageX = (w - 320 * keyPageScale) / 2;
  keyPageY = (h - 240 * keyPageScale) / 2;
}
static bool key_page_pointer(int *px, int *py) {
  int ow, oh, s, w, h, x0, y0;
  library_viewport(&ow, &oh, &s, &w, &h, &x0, &y0);
  key_page_place(w, h);
  int cx = (mouseWindowX - x0) / s, cy = (mouseWindowY - y0) / s;
  if (cx < keyPageX || cy < keyPageY || cx >= keyPageX + 320 * keyPageScale || cy >= keyPageY + 240 * keyPageScale)
    return false;
  *px = (cx - keyPageX) / keyPageScale;
  *py = (cy - keyPageY) / keyPageScale;
  return true;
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
static void library_present(struct pd_menu *page) {
  int ow, oh, s, w, h, x0, y0;
  library_viewport(&ow, &oh, &s, &w, &h, &x0, &y0);
  SDL_RenderClear(renderer);
  pd_canvas_init(&overlay, w, h, overlayPx);
  library_draw(&overlay);
  if (page) {
    // The KEYBOARD page over the list, the list dimmed behind it as the game list's own windows dim it. The page is
    // drawn at the host menu's own density (320x240) and scaled up whole, so its text is as large as in a game.
    pd_unclip(&overlay); // the list's own drawing may have left a clip: the dim covers the whole picture
    pd_dim(&overlay, 150);
    static uint32_t pagePx[320 * 240];
    struct pd_canvas pc;
    pd_canvas_init(&pc, 320, 240, pagePx);
    pd_fill(&pc, 0, 0, 320, 240, KEY_COLOR);
    pd_menu_draw(page, &pc);
    key_page_place(overlay.w, overlay.h);
    const int sc = keyPageScale, ox = keyPageX, oy = keyPageY;
    for (int y = 0; y < 240 * sc; y++)
      for (int x = 0; x < 320 * sc; x++) {
        uint32_t p = pagePx[(y / sc) * 320 + x / sc] & 0xFFFFFFu;
        const int dx = ox + x, dy = oy + y; // a window smaller than the page cuts it, never writes past the canvas
        if (p != (KEY_COLOR & 0xFFFFFFu) && dx >= 0 && dy >= 0 && dx < overlay.w && dy < overlay.h)
          overlay.px[dy * overlay.w + dx] = 0xFF000000u | p;
      }
  }
  overlay_draw(true);
  if (page) { // no legend or rail over the page
    SDL_RenderPresent(renderer);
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
  SDL_RenderPresent(renderer);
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
#elif defined(_WIN32)
  long n = pd_exe_path(p, sizeof p); // GetModuleFileNameA: Windows has no /proc/self/exe
#else
  ssize_t n = readlink("/proc/self/exe", p, sizeof p - 1);
#endif
  if (n > 0)
    p[n] = 0;
  else
    snprintf(p, sizeof p, "%s", argv0);
#if !defined(_WIN32) && !defined(PD_SWITCH)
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
  for (int i = 1; i < argc; i++) {
    if (!strcmp(argv[i], "--data") && i + 1 < argc)
      root = argv[++i];
    else if (!strcmp(argv[i], "--save") && i + 1 < argc)
      saveFile = argv[++i];
    else if (!strcmp(argv[i], "--frames") && i + 1 < argc)
      frames = atoi(argv[++i]);
    else if (!strcmp(argv[i], "--shot") && i + 1 < argc)
      shot = argv[++i];
    else
      rom = argv[i];
  }
  exe_dir(argv[0]);
  signal(SIGINT, stop);
  signal(SIGTERM, stop);
#ifdef SIGHUP // a closed terminal or session: the save goes to the card like a quit (no SIGHUP on Windows)
  signal(SIGHUP, stop);
#endif
  pd_mkdir(root);
  char path[PATH_MAX * 2];
  snprintf(hostIni, sizeof hostIni, "%s/host.ini", root);
  host_load();
  set_paths();
  pd_mkdir(romsDir);
  pd_mkdir(savesDir);
  pd_mkdir(statesDir);
  // The session's log (DATA/logs/), the crash note, SEND A BUG REPORT (bug_report.h); nothing is sent by itself.
  pd_bug_init(root, savesDir, POCKET_VERSION, POCKET_BUILD);
  if (getenv("POCKET_TEST_CRASH") && !strcmp(getenv("POCKET_TEST_CRASH"), "1")) { // linux/test_bug_report.py
    fprintf(stderr, "POCKET_TEST_CRASH: crashing on purpose\n");
    volatile int *nowhere = NULL;
    *nowhere = 1;
  }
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
  faceLabels = getenv("POCKET_FACE_LABELS") && !strcmp(getenv("POCKET_FACE_LABELS"), "1");
  comboMenu = !(getenv("POCKET_MENU_COMBO") && !strcmp(getenv("POCKET_MENU_COMBO"), "off"));
  // A window manager can give another window the focus over the game (plorpOS's in-game menu on the GKD): the
  // controller has to keep reaching the host then.
  SDL_SetHint(SDL_HINT_JOYSTICK_ALLOW_BACKGROUND_EVENTS, "1");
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
  bool fullscreen = hostSet.fullscreen || getenv("POCKET_FULLSCREEN") != NULL || gamescope;
  if (fullscreen && SDL_GetCurrentDisplayMode(0, &display))
    fullscreen = false;
  // POCKET_WINDOW=WxH: a window the size of a device's panel, for trying a layout on a desktop.
  int winW = W, winH = H;
  const char *size = getenv("POCKET_WINDOW");
  if (size &&
      (sscanf(size, "%dx%d", &winW, &winH) != 2 || winW < 160 || winH < 144 || winW > 8192 || winH > 8192))
    winW = W, winH = H;
  if (!size && windowedHost)
    window_first_size(&winW, &winH);
  int winX = SDL_WINDOWPOS_CENTERED, winY = SDL_WINDOWPOS_CENTERED;
  if (!size && windowedHost && !fullscreen)
    window_first_place(winW, winH, &winX, &winY);
  // On a desktop the fullscreen setting is the desktop's own mode (F11 switches it back and forth); a handheld's
  // framebuffer and gamescope keep the display mode they always had.
  const Uint32 fullFlag = windowedHost ? SDL_WINDOW_FULLSCREEN_DESKTOP : SDL_WINDOW_FULLSCREEN;
  window = SDL_CreateWindow(PD_HOST_NAME, winX, winY, fullscreen ? display.w : winW, fullscreen ? display.h : winH,
                            fullscreen ? (windowedHost ? fullFlag | SDL_WINDOW_RESIZABLE : fullFlag) : SDL_WINDOW_RESIZABLE);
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
  SDL_RendererInfo rendererInfo;
  if (!SDL_GetRendererInfo(renderer, &rendererInfo))
    fprintf(stderr, "Video backend: %s\n", rendererInfo.name);
#ifdef _WIN32
  // The mouse taps the library and the app's own overlays: its cursor stays on screen.
  SDL_ShowCursor(SDL_ENABLE);
#else
  // A handheld (KMSDRM, gamescope) would draw an arrow over the game: hidden until the mouse moves (events_poll).
  SDL_ShowCursor(SDL_DISABLE);
#endif
  // SDL starts text input with the window, and Steam answers it with its on-screen keyboard: the host reads keys,
  // never text.
  SDL_StopTextInput();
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
  if (rom)
    run_game(rom, frames, shot, false);
  else {
    /* DATA/roms, then the folders POCKET_ROM_DIRS names (colon-separated on Linux: the PortMaster launcher passes
     * the firmware's own gba / gb / gbc / nds folders; a Windows drive letter owns the colon, so there a semicolon
     * separates them), by file name. Those hold every other game too, so only their Pokemon games are listed
     * (pokemon_rom); DATA/roms lists whatever was put there. */
    library_reopen();
    int ticks = 0;
    bool keyPage = false; // the KEYBOARD page over the game list
    const char *typeAt = getenv("POCKET_TEXT"); // "TICK:text": typed into an open SEARCH field at that tick, for tests
    while (running && !library_quit()) {
      if (library_searching() != libraryText) {
        libraryText = library_searching();
        if (libraryText)
          SDL_StartTextInput(); // Steam's on-screen keyboard comes up in Game Mode
        else
          SDL_StopTextInput();
      }
      if (typeAt) {
        unsigned at = 0;
        const char *colon = strchr(typeAt, ':');
        if (colon && sscanf(typeAt, "%u", &at) == 1 && tick >= at) {
          library_text(colon + 1);
          typeAt = NULL;
        }
      }
      events();
      repeat_directions();
      if (libraryReload) {
        libraryReload = false;
        folderPage = false;
        library_reopen();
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
      if (keyPage || folderPage) // those pages have the keys
        libDown = 0;
      library_keys(libDown);
      library_tick();
      if (libraryFolderPick) {
        folder_page_open(libraryFolderPick);
        libraryFolderPick = 0;
        pressed = held = 0; // the A that opened the browser isn't the browser's own
        libraryClick = false;
      }
      if (libraryKeyboard) {
        libraryKeyboard = false;
        keyPage = true;
        kbCapture = -1;
        kb_menu_open();
        pressed = held = 0; // the A that opened the page isn't the page's own
        libraryClick = false; // nor is the click that did
      }
      if (keyPage) {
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
        } else if (down(B) || down(MENU)) { // B or Escape closes the page
          keyPage = false, kbCapture = -1, kbMenu.title = "KEYBOARD";
        } else if (down(A)) {
          kbCapture = kbMenu.selected;
          pressed = held = 0;
          kbMenu.title = "PRESS A KEY";
        } else if (onPage) {
          // A click on a row picks it and waits for the key, as A does on the cursor.
          pd_menu_touch(&kbMenu, px, py, true);
          const int row = pd_menu_touch(&kbMenu, px, py, false);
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
        libraryClick = false;
        libraryWheel = 0;
      } else if (folderPage) {
        folder_page_keys();
        folder_page_wheel(libraryWheel);
        int px = 0, py = 0;
        bool onPage = libraryClick && key_page_pointer(&px, &py);
        if (onPage) {
          pd_menu_touch(&folderMenu, px, py, true);
          const int row = pd_menu_touch(&folderMenu, px, py, false);
          if (row >= 0) {
            folderMenu.selected = row;
            folder_page_enter();
          }
        } else if (libraryClick) {
          folderPage = false; // a click beside the page closes it
        }
        libraryClick = libraryMenuClick = false;
        libraryWheel = 0;
      } else if (libraryClick || libraryWheel || libraryMenuClick) {
        int ow, oh, s, w, h, x0, y0;
        library_viewport(&ow, &oh, &s, &w, &h, &x0, &y0);
        int mx = (mouseWindowX - x0) / s, my = (mouseWindowY - y0) / s;
        if (mx >= 0 && my >= 0 && mx < w && my < h) {
          if (libraryMenuClick)
            library_menu_at(mx, my); // a right click: the game's menu, as the app's long press
          else
            library_pointer(mx, my, libraryClick, libraryWheel);
        }
        libraryClick = libraryMenuClick = false;
        libraryWheel = 0;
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
        library_pause(true); // no hashing or cover downloads while a game plays
        run_game(picked, 0, NULL, true); // the last game's result is the exit status
        library_pause(false);
        libraryClick = false; // a click in the game is not one in the library
        libraryWheel = 0;
        library_played(picked);
      }
      library_present(folderPage ? &folderMenu : keyPage ? &kbMenu : NULL);
      if (frames && ++ticks >= frames) {
        if (shot && !capture(shot))
          appError = 1;
        break;
      }
      SDL_Delay(16);
    }
    library_close();
    library_textures_free();
  }
  if (js)
    SDL_JoystickClose(js);
  if (controller)
    SDL_GameControllerClose(controller);
  if (audio)
    SDL_CloseAudioDevice(audio);
  if (frameTexture)
    SDL_DestroyTexture(frameTexture);
  if (overlayTexture)
    SDL_DestroyTexture(overlayTexture);
  if (lcdTexture)
    SDL_DestroyTexture(lcdTexture);
  if (windowedHost)
    host_save(); // the window's size, place and maximized state, as the player left them
  web_stop();
  SDL_DestroyRenderer(renderer);
  SDL_DestroyWindow(window);
  SDL_Quit();
  return appError;
}
