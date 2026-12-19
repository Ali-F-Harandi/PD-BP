/* PokeDaisy as a libretro core: mGBA's own libretro core (MPL-2.0, third_party/mgba, included below
 * unchanged) with the companion layered over it. GPL-3.0, see ../NOTICE.
 *
 * mGBA's entry points are renamed with the preprocessor while its file is included, so this file can
 * define the real retro_* functions around them and reach its static state (core, data, outputBuffer)
 * without editing a line of upstream. */
#ifdef __ARM_NEON
#include <arm_neon.h>
#endif
#include "pd_backend.h"
#ifdef PD_ARMGBA
#include "cpu/jit.h" // jitInvalidate: a ROM patch's code is translated again
#endif

#include "field_items.h"
#include "flash.h"
#include "flight.h"
#include "fly.h"
#include "gb_field.h"
#include "polished_field.h"
#include "pd_binput.h"
#include "polished_action_data.h"
#include "hud.h"
#include "pd_env.h"
#include "pd_version.h"
#include "pd_guide.h"
#include "pd_tr.h"
#include "pd_qol.h"
#include "pk_call.h"
#ifndef PD_ARMGBA
#include "pk_cheats.h"
#endif
#include "pk_flight.h"
#include "pd_flight_gen.h"
#include "pk_wide.h"
#include "quick_menu.h"
#include "pd_env.h"
#include "wild.h"
#include "pd_boxes.h"
#include "pd_dex.h"
#include "pd_font.h"
#include "pd_gb.h"
#include "pd_map.h"
#include "pd_party_art.h"
#include "pd_menu.h"
#include "pd_nuzlocke.h"
#include "pd_romart.h"
#include "pd_tables.h"
#include "../3ds/host/pd_items.h"
#include "../3ds/host/pd_rom_options.h"
#include "pd_settings.h"
#include "pd_ui.h"
#include "pd_ui_internal.h"
#include "pd_wings.h"
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/stat.h>
#include <time.h>
#include "pd_fs.h"

bool pd_lr_read_memory(void *ctx, uint32_t a, void *out, size_t n);
bool pd_lr_write_memory(void *ctx, uint32_t a, const void *in, size_t n);

/* ---- keys: the retropad, as the SDL host's key enum numbers them (A..L are mGBA's own key bits) ---- */
enum { A, B, SELECT, START, RIGHT, LEFT, UP, DOWN, R, L, X, Y, L2, R2, MENU, L3, NKEYS };
static const unsigned retroId[NKEYS] = {
    RETRO_DEVICE_ID_JOYPAD_A,     RETRO_DEVICE_ID_JOYPAD_B,    RETRO_DEVICE_ID_JOYPAD_SELECT, RETRO_DEVICE_ID_JOYPAD_START,
    RETRO_DEVICE_ID_JOYPAD_RIGHT, RETRO_DEVICE_ID_JOYPAD_LEFT, RETRO_DEVICE_ID_JOYPAD_UP,     RETRO_DEVICE_ID_JOYPAD_DOWN,
    RETRO_DEVICE_ID_JOYPAD_R,     RETRO_DEVICE_ID_JOYPAD_L,    RETRO_DEVICE_ID_JOYPAD_X,      RETRO_DEVICE_ID_JOYPAD_Y,
    RETRO_DEVICE_ID_JOYPAD_L2,    RETRO_DEVICE_ID_JOYPAD_R2,   RETRO_DEVICE_ID_JOYPAD_SELECT, RETRO_DEVICE_ID_JOYPAD_L3};

/* ---- the options this layer adds to mGBA's ---- */
#define PD_OPTION_COUNT 3
static const struct retro_core_option_v2_definition pdOptions[PD_OPTION_COUNT] = {
    {"pokedaisy_canvas", "Companion canvas", NULL, "The frame size the core reports: the game sits in it at a whole scale, the companion fills it. auto = 320x240.", NULL, NULL,
     {{"auto", NULL}, {"320x240", NULL}, {"341x256", NULL}, {"400x300", NULL}, {"427x240", NULL}, {NULL, NULL}}, "auto"},
    {"pokedaisy_panel", "Panel size", NULL, "The frontend's screen. With it the core picks its own canvas: EXPAND at the game's whole scale, each ZOOM step one whole scale further out. auto = the canvas option alone.", NULL, NULL,
     {{"auto", NULL}, {"480x320", NULL}, {"480x800", NULL}, {"640x480", NULL}, {"720x480", NULL}, {"720x540", NULL}, {"720x720", NULL}, {"752x560", NULL}, {"960x544", NULL}, {"960x720", NULL}, {"1024x768", NULL}, {"1280x720", NULL}, {"1600x1440", NULL}, {"1920x1080", NULL}, {NULL, NULL}}, "auto"},
    {"pokedaisy_aspect", "Aspect", NULL, "How the game fills the screen where the host can draw past the game's edges: expand (the app's EXPAND, the map rebuilt out to the edges at the game's own scale), zoom (one scale less, more of the map), original (the game's own frame), auto (the core's own ASPECT setting).", NULL, NULL,
     {{"auto", NULL}, {"expand", NULL}, {"zoom", NULL}, {"original", NULL}, {NULL, NULL}}, "auto"},
};

static retro_environment_t realEnv;
/* diatom's "behind schedule" signal, given just before each frame (its frame skip): this frame's heavy drawing is left out. */
static bool frameLate;
static void audio_status(bool active, unsigned occupancy, bool underrun) {
  (void)active;
  (void)occupancy;
  frameLate = underrun;
}
/* The emulator's own (armGBA's frame skip registers one, again on every option change): the frontend holds one callback,
 * so both are called from it, and ours stays registered whatever the emulator sets later. */
static retro_audio_buffer_status_callback_t emuAudioStatus;
static void audio_status_both(bool active, unsigned occupancy, bool underrun) {
  audio_status(active, occupancy, underrun);
  if (emuAudioStatus)
    emuAudioStatus(active, occupancy, underrun);
}
static retro_video_refresh_t realVideo;
static retro_input_state_t realInput;
static bool optionsDirty;

static const char *pd_option(const char *key) {
  struct retro_variable v = {key, NULL};
  return realEnv && realEnv(RETRO_ENVIRONMENT_GET_VARIABLE, &v) && v.value ? v.value : NULL;
}

#ifdef PD_ARMGBA
/* armGBA's options this core can't follow, left out of the list and answered here: the LCD effects and screen sizes
 * (a frame bigger than the GBA's, which the companion draws over), the link modes (two games, or a GameCube, in one
 * frame), Low Memory (no ROM in memory to read), Threaded Video (EXPAND's middle a frame behind its margins), the save
 * sharing (another save loaded over the player's) and the Game Boy side (Gambatte isn't in this core). Each keeps the
 * value set here, else armGBA's own default. */
static const struct { const char *key, *value; } HELD[] = {
    {"armgba_low_memory", "disabled"}, {"armgba_threaded_video", "disabled"}, {"armgba_lcd_effects", "disabled"},
    {"armgba_lcd_grid", "disabled"}, {"armgba_lcd_screen", "auto"}, {"armgba_link_mode", "off"},
    {"armgba_player1_saves", "retroarch"}, {"armgba_load_save", "off"}, {"armgba_send_save", "off"},
    {"armgba_back_up_save", "off"}, {"armgba_shared_controls", "off"}, {"armgba_player2_game", "same"},
    /* armGBA 2.0's: HD Affine Backgrounds is a frame bigger than the GBA's too, and GBA Audio Output's default (Speaker:
     * the GBA's output capacitor and PWM depth, less bass) would change the sound this core has had. */
    {"armgba_hd_affine", "disabled"}, {"armgba_gba_audio_output", "disabled"},
};
static const char *const HIDDEN_PREFIX[] = {"armgba_lcd_", "armgba_gb_", "armgba_link_"};
static const char *const HIDDEN[] = {"armgba_r2_follows", "armgba_switch_controller", "armgba_player_numbers",
    "armgba_gamecube_address", "armgba_receive_into", "armgba_load_into", "armgba_keep_progress", "armgba_new_save",
    "armgba_keep_saves", "armgba_list_saves", "armgba_safe_saves"};
#define HELD_DEFAULTS_MAX 64
static struct { const char *key, *value; } heldDefaults[HELD_DEFAULTS_MAX]; // armGBA's defaults of what's hidden
static int heldDefaultsN;
static const char *held_value(const char *key) {
  for (size_t i = 0; i < sizeof HELD / sizeof *HELD; i++)
    if (!strcmp(key, HELD[i].key))
      return HELD[i].value;
  return NULL;
}
static bool option_hidden(const char *key) {
  if (held_value(key))
    return true;
  for (size_t i = 0; i < sizeof HIDDEN_PREFIX / sizeof *HIDDEN_PREFIX; i++)
    if (!strncmp(key, HIDDEN_PREFIX[i], strlen(HIDDEN_PREFIX[i])))
      return true;
  for (size_t i = 0; i < sizeof HIDDEN / sizeof *HIDDEN; i++)
    if (!strcmp(key, HIDDEN[i]))
      return true;
  return false;
}
/* What a hidden option reads as (NULL: not one). */
static const char *hidden_value(const char *key) {
  const char *v = held_value(key);
  if (v || !option_hidden(key))
    return v;
  for (int i = 0; i < heldDefaultsN; i++)
    if (!strcmp(key, heldDefaults[i].key))
      return heldDefaults[i].value;
  return NULL;
}
#endif

/* mGBA defines its options in one call; ours go in with them (an environment may take only one). */
static bool env_wrap(unsigned cmd, void *data) {
  if ((cmd == RETRO_ENVIRONMENT_SET_CORE_OPTIONS_V2_INTL || cmd == RETRO_ENVIRONMENT_SET_CORE_OPTIONS_V2) && data) {
    const struct retro_core_options_v2 *us =
        cmd == RETRO_ENVIRONMENT_SET_CORE_OPTIONS_V2_INTL ? ((struct retro_core_options_v2_intl *)data)->us : data;
    size_t n = 0;
    while (us && us->definitions[n].key)
      n++;
    static struct retro_core_option_v2_definition *defs; // the last merge's, kept while the frontend may read it
    free(defs);
    defs = calloc(n + PD_OPTION_COUNT + 1, sizeof *defs);
    if (defs && us) {
#ifdef PD_ARMGBA
      size_t kept = 0;
      heldDefaultsN = 0;
      for (size_t i = 0; i < n; i++) {
        const struct retro_core_option_v2_definition *o = &us->definitions[i];
        if (!option_hidden(o->key))
          defs[kept++] = *o;
        else if (heldDefaultsN < HELD_DEFAULTS_MAX)
          heldDefaults[heldDefaultsN].key = o->key, heldDefaults[heldDefaultsN++].value = o->default_value;
      }
      n = kept;
#else
      memcpy(defs, us->definitions, n * sizeof *defs);
#endif
      memcpy(defs + n, pdOptions, sizeof pdOptions);
      static struct retro_core_options_v2 merged;
      static struct retro_core_options_v2_intl mergedIntl;
      merged = (struct retro_core_options_v2){us->categories, defs};
      // The frontend's own language keeps mGBA's translations (ours are English only).
      mergedIntl = (struct retro_core_options_v2_intl){&merged,
          cmd == RETRO_ENVIRONMENT_SET_CORE_OPTIONS_V2_INTL ? ((struct retro_core_options_v2_intl *)data)->local : NULL};
      return realEnv(cmd, cmd == RETRO_ENVIRONMENT_SET_CORE_OPTIONS_V2_INTL ? (void *)&mergedIntl : (void *)&merged);
    }
  }
#ifdef PD_ARMGBA
  if (cmd == RETRO_ENVIRONMENT_GET_VARIABLE && data && ((struct retro_variable *)data)->key) {
    const char *v = hidden_value(((struct retro_variable *)data)->key);
    if (v) {
      ((struct retro_variable *)data)->value = v;
      return true;
    }
  }
  if (cmd == RETRO_ENVIRONMENT_SET_SUBSYSTEM_INFO)
    return false; // two linked games: not loaded by retro_load_game_special here
#endif
  if (cmd == RETRO_ENVIRONMENT_SET_AUDIO_BUFFER_STATUS_CALLBACK) {
    emuAudioStatus = data ? ((struct retro_audio_buffer_status_callback *)data)->callback : NULL;
    struct retro_audio_buffer_status_callback both = {audio_status_both};
    return realEnv(cmd, &both);
  }
  if (cmd == RETRO_ENVIRONMENT_GET_VARIABLE && data && !strcmp(((struct retro_variable *)data)->key, "mgba_sgb_borders")) {
    // EXPAND needs the Game Boy's own 160x144, so a Super Game Boy border never frames it (as the SDL host's pk_gb_config).
    ((struct retro_variable *)data)->value = "OFF";
    return true;
  }
  bool r = realEnv(cmd, data);
  if (cmd == RETRO_ENVIRONMENT_GET_VARIABLE_UPDATE && data && *(bool *)data)
    optionsDirty = true;
  return r;
}

/* ---- the frame: the canvas the frontend sees, and where the game and the overlays are drawn ---- */
#define CANVAS_MAX_W 640
#define CANVAS_MAX_H 480
static int CW = 320, CH = 240;       // the canvas now (follows the aspect, see canvas_update)
static int CWMAX = 320, CHMAX = 240; // the largest canvas: what the buffers hold and what the frontend is told is the maximum
static int menuW, menuH;
static int canvasScale = 1; // integer game-pixel multiplier for the output canvas
static int panelW, panelH;           // the frontend's screen, 0 = unknown (the canvas option alone then)
static int baseGW = 240, baseGH = 160; // the game's frame before the first picture
static uint32_t *cvs;     // the companion's canvas, 0xRRGGBB
static uint32_t *webPixels; // the companion the web page shows, 0xRRGGBB
static int webW, webH;
static bool webWasDown;
static uint16_t *out565;  // what the frontend gets
static size_t canvasCap = (size_t)CANVAS_MAX_W * CANVAS_MAX_H; // what cvs / out565 / ovPixels / ovScratch hold, in pixels
static struct pd_canvas canvas;
/* HUD > LAYOUT's WINGS (pd_wings.h): the canvas laid out for the panel (wingsL, when wingsFits), drawn this frame (wingsOn).
 * The wings' pictures are drawn into wingPic and composed at their scale into wingsFrame (the canvas in 565, the game's
 * place left alone), which every frame copies round the game: redrawn after each snapshot (wingsDirty). */
static struct pd_wings_layout wingsL;
static bool wingsFits, wingsOn, wingsDirty = true;
static int wingsFw, wingsFh, wingsPw = -1, wingsPh = -1;
static uint16_t *wingsFrame;
static size_t wingsFrameCap;
static uint32_t *wingPic;
static size_t wingPicCap;
static struct pd_wings_hits wingsHitLeft, wingsHitRight;
static int wingsCloseArmed; // frames CLOSE GAME's second press is waited for
static unsigned gameW, gameH;

static char message[128];
static int messageFrames;
static char pdStateRoot[1050] = "."; // the save folder's parent: the host's states/<ROM>.ss
static char pdGamePath[1050];
static bool quickFf;
static bool playbackHost; // the host answered PD_ENV_SET_PLAYBACK: the SDL frontends own FF speed, volume, mute and rewind
static bool appPrefsSupported; // the host answered PD_ENV_GET_APP_PREFS: RESUME GAMES / TIPS are its own
// PokeDaisy's own host (it answers PD_ENV_SET_FAST_FORWARD): the quick menu's SAVE STATE / LOAD STATE / FF are its
// (its states/ folder, its speed). RetroArch and other frontends keep their own and don't get the tiles.
static bool pdHost;
RETRO_API size_t retro_serialize_size(void);
RETRO_API bool retro_serialize(void *data, size_t size);
RETRO_API bool retro_unserialize(const void *data, size_t size);
RETRO_API void retro_get_system_av_info(struct retro_system_av_info *info);
static void notice(const char *s) {
  snprintf(message, sizeof message, "%s", s);
  messageFrames = 90;
  fprintf(stderr, "pokedaisy: %s\n", s);
}

/* The quick menu's state slot: the same states/<ROM>.ss (the GBA core .armgba.ss) the host's SAVE / LOAD hotkeys use. */
static bool quick_state_path(char *out, size_t n) {
  if (!pdGamePath[0])
    return false;
  const char *slash = strrchr(pdGamePath, '/');
  const char *backslash = strrchr(pdGamePath, '\\');
  if (backslash && (!slash || backslash > slash))
    slash = backslash;
  const char *base = slash ? slash + 1 : pdGamePath;
#ifdef PD_ARMGBA
  const char *suffix = ".armgba";
#else
  const char *suffix = "";
#endif
  snprintf(out, n, "%s/states/%s%s.ss", pdStateRoot[0] ? pdStateRoot : ".", base, suffix);
  return true;
}
static bool quick_state_exists(void) {
  char path[2200];
  if (!quick_state_path(path, sizeof path))
    return false;
  FILE *f = fopen(path, "rb");
  if (!f)
    return false;
  fclose(f);
  return true;
}
static bool state_save_path(const char *path) {
  size_t n = retro_serialize_size();
  void *data = n ? malloc(n) : NULL;
  bool ok = data && retro_serialize(data, n);
  if (ok) {
    FILE *f = fopen(path, "wb");
    ok = f && fwrite(data, 1, n, f) == n;
    if (f)
      fclose(f);
  }
  free(data);
  return ok;
}
static bool state_load_path(const char *path) {
  FILE *f = fopen(path, "rb");
  if (!f)
    return false;
  fseek(f, 0, SEEK_END);
  const long size = ftell(f);
  fseek(f, 0, SEEK_SET);
  void *data = size > 0 ? malloc((size_t)size) : NULL;
  bool ok = data && fread(data, 1, (size_t)size, f) == (size_t)size;
  fclose(f);
  if (ok)
    ok = retro_unserialize(data, (size_t)size);
  free(data);
  return ok;
}
static void state_thumb_write(int slot, const char *path); // the STATES slots, below
static bool quick_state_save(void) {
  char path[2200];
  if (!quick_state_path(path, sizeof path))
    return false;
  bool ok = state_save_path(path);
  if (ok)
    state_thumb_write(0, path);
  return ok;
}
static bool quick_state_load(void) {
  char path[2200];
  return quick_state_path(path, sizeof path) && state_load_path(path);
}

/* The quick menu's FF tile: the host owns the speed, so ask it to toggle. False when the frontend doesn't know the
 * command (RetroArch and others): the tile says so instead of looking on while nothing changes. */
static bool quick_ff_set(bool on) {
  if (!realEnv || !realEnv(PD_ENV_SET_FAST_FORWARD, &on))
    return false;
  quickFf = on;
  return true;
}

static inline uint32_t from565(uint16_t p) {
  uint32_t r = (p >> 11) & 31, g = (p >> 5) & 63, b = p & 31;
  return ((r << 3 | r >> 2) << 16) | ((g << 2 | g >> 4) << 8) | (b << 3 | b >> 2);
}
static inline uint16_t to565(uint32_t p) {
  return (uint16_t)(((p >> 8) & 0xf800) | ((p >> 5) & 0x07e0) | ((p >> 3) & 0x001f));
}


/* Frame cost by section, for finding what makes a mode slow: compiled in only with -DPD_PROFILE. */
#ifdef PD_PROFILE
#include <time.h>
static double pf_now(void) {
  struct timespec t;
  clock_gettime(CLOCK_MONOTONIC, &t);
  return (double)t.tv_sec * 1e3 + (double)t.tv_nsec / 1e6;
}
enum { PF_RUN, PF_WIDE, PF_DRAW, PF_PRESENT, PF_TOTAL, PF_CONV, PF_VIEW, PF_N };
static double pfSum[PF_N], pfMax[PF_N];
static int pfFrames;
#define PF_T(v) double v = pf_now()
static int pfLate;
/* Distributions, not averages: core time of each full frame (ms) and the wall gap between retro_run calls. */
static int pfHist[6], pfGap[5];
static double pfPrev;
static void pf_hist(double ms) { pfHist[ms < 10 ? 0 : ms < 13 ? 1 : ms < 15 ? 2 : ms < 16.7 ? 3 : ms < 20 ? 4 : 5]++; }
static void pf_gap(double now) {
  if (pfPrev > 0) { double g = now - pfPrev; pfGap[g < 15 ? 0 : g < 18.5 ? 1 : g < 25 ? 2 : g < 40 ? 3 : 4]++; }
  pfPrev = now;
}
#define PF_SKIPPED() do { double te_ = pf_now(); pf_add(PF_TOTAL, te_ - t0); pfLate++; } while (0)
static void pf_add(int i, double ms) {
  pfSum[i] += ms;
  if (ms > pfMax[i]) pfMax[i] = ms;
}
static void pf_frame(void) {
  if (++pfFrames < 600)
    return;
  fprintf(stderr, "pokedaisy: prof %d frames (%d skipped), ms avg/max: mgba %.2f/%.1f  wide %.2f/%.1f  draw %.2f/%.1f  present %.2f/%.1f  total %.2f/%.1f\n", pfFrames, pfLate,
          pfSum[PF_RUN] / pfFrames, pfMax[PF_RUN], pfSum[PF_WIDE] / pfFrames, pfMax[PF_WIDE], pfSum[PF_DRAW] / pfFrames, pfMax[PF_DRAW],
          pfSum[PF_PRESENT] / pfFrames, pfMax[PF_PRESENT], pfSum[PF_TOTAL] / pfFrames, pfMax[PF_TOTAL]);
  fprintf(stderr, "pokedaisy: prof core-ms hist <10:%d 10-13:%d 13-15:%d 15-16.7:%d 16.7-20:%d >20:%d | call-gap <15:%d 15-18.5:%d 18.5-25:%d 25-40:%d >40:%d\n", pfHist[0], pfHist[1], pfHist[2], pfHist[3], pfHist[4], pfHist[5],
          pfGap[0], pfGap[1], pfGap[2], pfGap[3], pfGap[4]);
  memset(pfHist, 0, sizeof pfHist);
  memset(pfGap, 0, sizeof pfGap);
  fprintf(stderr, "pokedaisy: prof detail ms avg: wide-convert %.2f  pk_wide_view %.2f\n", pfSum[PF_CONV] / pfFrames, pfSum[PF_VIEW] / pfFrames);
  memset(pfSum, 0, sizeof pfSum);
  memset(pfMax, 0, sizeof pfMax);
  pfFrames = 0;
  pfLate = 0;
}
#else
#define PF_T(v) (void)0
#define pf_hist(ms) ((void)0)
#define pf_gap(now) ((void)0)
#define PF_SKIPPED() (void)0
#define pf_add(i, ms) ((void)0)
#define pf_frame() ((void)0)
enum { PF_RUN, PF_WIDE, PF_DRAW, PF_PRESENT, PF_TOTAL, PF_CONV, PF_VIEW };
#endif

/* EXPAND (the game-code layer, below): the window it rebuilt past the game's edges, when this frame has one. */
static bool wideSupported, wideReady, fieldKnown;
static unsigned wideW, wideH;
static uint32_t wideSource[240 * 160], wideFrame[PK_WIDE_MAX_VIEW_W * PK_WIDE_MAX_VIEW_H];
static const uint16_t *base_pixels(void);
static uint16_t flightPixels[256 * 160];
static bool flightFrame;
static uint32_t wildSwitch;
static inline uint32_t to_xbgr(uint16_t p) {
  uint32_t r = (p >> 11) & 31, g = (p >> 5) & 63, b = p & 31;
  g |= g >> 5;   // mGBA's 565 leaves green's low bit 0; the margins (pk_wide color(), mColorFrom555) have g5>>4 there: match them or the middle's edge shows a seam
  return 0xFF000000u | ((b << 3 | b >> 2) << 16) | ((g << 2 | g >> 4) << 8) | (r << 3 | r >> 2);
}
static inline uint32_t xbgr_to_rgb(uint32_t p) { return (p & 255) << 16 | (p >> 8 & 255) << 8 | (p >> 16 & 255); }

/* The Quick Menu uses a larger logical canvas on the Brick. Preserve the frozen expanded view at panel scale. */
static void draw_wide_quick_background(void) {
  const int w = CW * (int)wideH <= CH * (int)wideW ? CW : CH * (int)wideW / (int)wideH;
  const int h = CW * (int)wideH <= CH * (int)wideW ? CW * (int)wideH / (int)wideW : CH;
  const int x0 = (CW - w) / 2, y0 = (CH - h) / 2;
  memset(cvs, 0, (size_t)CW * CH * sizeof *cvs);
  for (int y = 0; y < h; y++) {
    const uint32_t *src = wideFrame + (unsigned)y * wideH / (unsigned)h * wideW;
    uint32_t *dst = cvs + (size_t)(y0 + y) * CW + x0;
    for (int x = 0; x < w; x++)
      dst[x] = xbgr_to_rgb(src[(unsigned)x * wideW / (unsigned)w]);
  }
}

enum { CANVAS_EXPAND, CANVAS_ZOOM, CANVAS_MENU };
/* The ASPECT the picture follows: ORIGINAL while WINGS shows (the game at its own shape, the wings round it), the
 * setting otherwise. The setting itself is left as the player set it, so EXPAND comes back when WINGS goes. */
#define ASPECT() (wingsOn ? PD_ASPECT_ORIGINAL : settings.aspect)
static int game_scale(unsigned w, unsigned h) {
  if (wingsOn)
    return wingsL.gameScale;
  int sx = CW / canvasScale / (int)w, sy = CH / canvasScale / (int)h;
  int scale = sx < sy ? sx : sy;
  return (scale < 1 ? 1 : scale) * canvasScale;
}

/* The game, whole-scale and centred, over a black canvas. */
static void draw_game(void) {
  memset(cvs, 0, (size_t)CW * CH * sizeof *cvs);
  if (!outputBuffer || !gameW || !gameH)
    return;
  if (wideReady) {
    // The wide view is the canvas's own pixels (wide_window): 1:1, never scaled back up to fill a ZOOM canvas.
    const int ws = 1;
    int wx = (CW - (int)wideW * ws) / 2, wy = (CH - (int)wideH * ws) / 2;
    for (unsigned y = 0; y < wideH; y++)
      for (int k = 0; k < ws; k++) {
        int cy = wy + (int)y * ws + k;
        if (cy < 0 || cy >= CH)
          continue;
        for (unsigned x = 0; x < wideW; x++) {
          uint32_t p = xbgr_to_rgb(wideFrame[y * wideW + x]);
          for (int j = 0; j < ws; j++) {
            int cx = wx + (int)x * ws + j;
            if (cx >= 0 && cx < CW)
              cvs[(size_t)cy * CW + cx] = p;
          }
        }
      }
    return;
  }
  int s = game_scale(gameW, gameH);
  int ox = (CW - (int)gameW * s) / 2, oy = (CH - (int)gameH * s) / 2;
  for (unsigned y = 0; y < gameH; y++) {
    uint32_t *row = cvs + (size_t)(oy + (int)y * s) * CW + ox;
    if (oy + (int)y * s < 0 || oy + ((int)y + 1) * s > CH)
      continue;
    for (unsigned x = 0; x < gameW; x++) {
      uint32_t p = from565(base_pixels()[y * 256 + x]);
      for (int k = 0; k < s; k++)
        row[x * s + k] = p;
    }
    for (int k = 1; k < s; k++)
      memcpy(row + (size_t)k * CW, row, (size_t)gameW * s * sizeof *row);
  }
}


/* The usual frame (nothing over it but the HUD) goes straight into the frontend's 565 buffer, never through the 32-bit
 * canvas: that detour costs two passes over every pixel of the window. */
static bool direct565;
static const uint16_t *base_pixels(void) { return flightFrame ? flightPixels : outputBuffer; }

static inline uint16_t xbgr_to565(uint32_t p) { return (uint16_t)(((p & 0xF8) << 8) | ((p >> 5) & 0x07E0) | ((p >> 19) & 0x1F)); }
/* n pixels of XBGR into 565, 16 at a time on NEON (R,G,B are bytes 0,1,2 of each pixel). */
static void row_to565(uint16_t *dst, const uint32_t *src, unsigned n) {
  unsigned x = 0;
#ifdef __ARM_NEON
  for (; x + 16 <= n; x += 16) {
    uint8x16x4_t p = vld4q_u8((const uint8_t *)(src + x));
    uint8x16x2_t o;
    o.val[1] = vorrq_u8(vandq_u8(p.val[0], vdupq_n_u8(0xF8)), vshrq_n_u8(p.val[1], 5));
    o.val[0] = vorrq_u8(vandq_u8(vshlq_n_u8(p.val[1], 3), vdupq_n_u8(0xE0)), vshrq_n_u8(p.val[2], 3));
    vst2q_u8((uint8_t *)(dst + x), o);
  }
#endif
  for (; x < n; x++)
    dst[x] = xbgr_to565(src[x]);
}
static void draw_game_fast(void) {
  memset(out565, 0, (size_t)CW * CH * sizeof *out565);
  if (!outputBuffer || !gameW || !gameH)
    return;
  if (wideReady) {
    const int ws = 1; // wide_window's pixels: 1:1 (ZOOM's canvas is shown smaller by the frontend)
    int wx = (CW - (int)wideW * ws) / 2, wy = (CH - (int)wideH * ws) / 2;
    for (unsigned y = 0; y < wideH; y++) {
      int cy = wy + (int)y * ws;
      if (cy < 0 || cy + ws > CH)
        continue;
      uint16_t *row = out565 + (size_t)cy * CW + wx;
      const uint32_t *src = wideFrame + (size_t)y * wideW;
      if (ws == 1) {
        row_to565(row, src, wideW);
      } else {
        for (unsigned x = 0; x < wideW; x++)
          for (int j = 0; j < ws; j++)
            row[x * ws + j] = xbgr_to565(src[x]);
        for (int k = 1; k < ws; k++)
          memcpy(row + (size_t)k * CW, row, (size_t)wideW * ws * sizeof *row);
      }
    }
    return;
  }
  int s = game_scale(gameW, gameH);
  int ox = (CW - (int)gameW * s) / 2, oy = (CH - (int)gameH * s) / 2;
  for (unsigned y = 0; y < gameH; y++) {
    int cy = oy + (int)y * s;
    if (cy < 0 || cy + s > CH)
      continue;
    uint16_t *row = out565 + (size_t)cy * CW + ox;
    if (s == 1) {
      memcpy(row, base_pixels() + (size_t)y * 256, (size_t)gameW * sizeof *row);
    } else {
      for (unsigned x = 0; x < gameW; x++)
        for (int j = 0; j < s; j++)
          row[x * s + j] = base_pixels()[y * 256 + x];
      for (int k = 1; k < s; k++)
        memcpy(row + (size_t)k * CW, row, (size_t)gameW * s * sizeof *row);
    }
  }
}

/* An overlay drawn over QUICK_CLEAR and finished (quick_finish): its alpha laid over the canvas at the
 * given integer scale, its top-left at (x, y) in canvas pixels. */
static void blend_overlay(const uint32_t *px, int w, int h, int scale, int x0, int y0) {
  // A zero scale fills the output canvas, sampling the overlay with nearest-neighbor.
  const int width = scale ? w * scale : CW;
  const int height = scale ? h * scale : CH;
  for (int y = 0; y < height; y++) {
    int cy = y0 + y;
    if (cy < 0 || cy >= CH)
      continue;
    const uint32_t *row = px + (scale ? y / scale : y * h / height) * w;
    for (int x = 0; x < width; x++) {
      int cx = x0 + x;
      if (cx < 0 || cx >= CW)
        continue;
      uint32_t p = row[scale ? x / scale : x * w / width], a = p >> 24;
      if (!a)
        continue;
      if (direct565) {
        uint16_t *d16 = &out565[(size_t)cy * CW + cx];
        if (a == 255) {
          *d16 = to565(p & 0xffffff);
        } else {
          uint32_t c = from565(*d16);
          uint32_t r = ((c >> 16 & 255) * (255 - a) + (p >> 16 & 255) * a) / 255, g = ((c >> 8 & 255) * (255 - a) + (p >> 8 & 255) * a) / 255,
                   b = ((c & 255) * (255 - a) + (p & 255) * a) / 255;
          *d16 = to565(r << 16 | g << 8 | b);
        }
        continue;
      }
      uint32_t *d = &cvs[(size_t)cy * CW + cx];
      if (a == 255) {
        *d = p & 0xffffff;
      } else {
        uint32_t dr = *d >> 16 & 255, dg = *d >> 8 & 255, db = *d & 255;
        uint32_t r = (dr * (255 - a) + (p >> 16 & 255) * a) / 255, g = (dg * (255 - a) + (p >> 8 & 255) * a) / 255,
                 b = (db * (255 - a) + (p & 255) * a) / 255;
        *d = r << 16 | g << 8 | b;
      }
    }
  }
}

/* One axis of an area-weighted resample: for each of n destination pixels, the source pixels it covers (at most 3, as
 * the menu is spread by at most 2x) and their share of it out of 256. */
struct area_tap { int i[3], w[3], n; };
static void area_taps(struct area_tap *t, int n, int src) {
  for (int d = 0; d < n; d++) {
    // the destination pixel spans [d * src / n, (d + 1) * src / n) source pixels, in 1/n ths
    const long a = (long)d * src, b = (long)(d + 1) * src;
    int k = 0, left = 256;
    for (long j = a / n; j * n < b && k < 3; j++) {
      const long lo = j * n > a ? j * n : a, hi = (j + 1) * n < b ? (j + 1) * n : b;
      int w = (int)(((hi - lo) * 256 + src / 2) / src);
      if (w > left || (j + 1) * n >= b)
        w = left;
      if (w <= 0)
        continue;
      t[d].i[k] = j < src ? (int)j : src - 1;
      t[d].w[k++] = w;
      left -= w;
    }
    t[d].n = k;
  }
}
/* The overlay's own pixels spread over the whole canvas (an area-weighted resample, alpha kept), for a ZOOM step's
 * HUD: unlike nearest-neighbour at 1.5x it keeps the pixel font's strokes even. */
static void spread_overlay(const uint32_t *px, int w, int h, uint32_t *out) {
  static struct area_tap tx[PD_WINGS_MAX_W > CANVAS_MAX_W ? PD_WINGS_MAX_W : CANVAS_MAX_W],
      ty[PD_WINGS_MAX_H > CANVAS_MAX_H ? PD_WINGS_MAX_H : CANVAS_MAX_H]; // the canvas's widest (WINGS')
  area_taps(tx, CW, w);
  area_taps(ty, CH, h);
  for (int y = 0; y < CH; y++)
    for (int x = 0; x < CW; x++) {
      uint32_t aw = 0, r = 0, g = 0, b = 0;
      for (int ky = 0; ky < ty[y].n; ky++) {
        const uint32_t *row = px + (size_t) ty[y].i[ky] * w;
        for (int kx = 0; kx < tx[x].n; kx++) {
          const uint32_t p = row[tx[x].i[kx]], wa = (p >> 24) * (uint32_t) (ty[y].w[ky] * tx[x].w[kx]);
          aw += wa;
          r += (p >> 16 & 255) * (wa >> 8);
          g += (p >> 8 & 255) * (wa >> 8);
          b += (p & 255) * (wa >> 8);
        }
      }
      const uint32_t a = aw >> 16, d = aw >> 8; // alpha out of 255; the colours' common weight
      out[(size_t) y * CW + x] = a && d ? a << 24 | (r / d) << 16 | (g / d) << 8 | (b / d) : 0;
    }
}
/* The quick menu drawn at w x h laid over the whole canvas, each canvas pixel the area-weighted average of the menu
 * pixels under it (alpha-weighted, so the menu's see-through parts don't darken its edges). Unlike nearest-neighbour
 * at 1.5x it keeps the pixel font's strokes even, softened instead of alternately one and two pixels wide. */
static void blend_overlay_area(const uint32_t *px, int w, int h, uint32_t *scratch) {
  spread_overlay(px, w, h, scratch);
  blend_overlay(scratch, CW, CH, 1, 0, 0);
}

static void dim(int alpha) {
  for (size_t i = 0; i < (size_t)CW * CH; i++) {
    uint32_t p = cvs[i];
    cvs[i] = (((p >> 16 & 255) * (255 - alpha) / 255) << 16) | (((p >> 8 & 255) * (255 - alpha) / 255) << 8) |
             ((p & 255) * (255 - alpha) / 255);
  }
}

/* Convert and hand the finished canvas to the frontend. */
// Only a gameplay frame at the current geometry may be repeated.
static bool canDupe, haveGameFrame, repeatedFrame;
static bool companion; // over the game, or alone: its notices go at the top, clear of the buttons below
static bool companionClosing; // closed and its button still held: the game stays paused, so the press never reaches it
static void present(void) {
  if (messageFrames > 0) {
    int ny = companion ? 2 : CH - 50;
    pd_fill(&canvas, 4, ny, CW - 8, 24, 0x181818);
    pd_text_fit(&canvas, 10, ny + 4, CW - 20, message, 0xffffff, PD_NO_SHADOW);
    messageFrames--;
  }
  if (!direct565)
    for (size_t i = 0; i < (size_t)CW * CH; i++)
      out565[i] = to565(cvs[i]);
  realVideo(out565, (unsigned)CW, (unsigned)CH, (size_t)CW * 2);
  direct565 = false;
  repeatedFrame = false;
}

/* ---- input ---- */
static unsigned held, prevHeld, pressedKeys;
static int heldFrames[NKEYS];
static int quickBtn = L3, companionBtn = X, hudBtn = -1; // key indices, -1 none (from settings: key_of)
static unsigned gameKeys; // keys the layer presses for the game (BIKE's SELECT)
static int gameKeyFrames;
static int hudOx, hudOy, hudTW, hudTH, hudScale = 1, hudPct = 100; // where draw_hud last put the HUD (hud_hit_at)
static unsigned shortcutKeys, shortcutBlocked;
static bool shortcutExclusive;
static bool maskGame;     // while an overlay is up the game sees no keys
/* AUTO-RUN (the 3DS's pd_session): B flipped for the game while the player walks their own field, set before each
 * frame from the last one's field read. */
static unsigned autoRunFlip;

/* The pad buttons for the quick menu, the companion and the HUD cursor are PokeDaisy's own SETTINGS rows
 * (a core option is out of reach in plorpOS): each frame's key index, -1 for none. */
static int key_of(int btn) {
  return btn == PD_BTN_X ? X : btn == PD_BTN_Y ? Y : btn == PD_BTN_L2 ? L2 : btn == PD_BTN_R2 ? R2 : btn == PD_BTN_L3 ? L3 : -1;
}
static void apply_aspect_option(void);
/* Asked again whenever the frontend says an option changed, and once after the settings file is read. */
static void read_options(void) { apply_aspect_option(); }

static void poll_keys(void) {
  held = 0;
  if (realInput)
    for (int k = 0; k < NKEYS; k++)
      if (k != MENU && realInput(0, RETRO_DEVICE_JOYPAD, 0, retroId[k]))
        held |= 1u << k;
  pressedKeys = held & ~prevHeld;
#ifdef PD_KEYLOG
  {
    static int logFrame;
    logFrame++;
    for (int k = 0; k < NKEYS; k++)
      if ((pressedKeys | (prevHeld & ~held)) >> k & 1)
        fprintf(stderr, "pokedaisy: key %d %s (poll %d)\n", k, (held >> k & 1) ? "down" : "up", logFrame);
  }
#endif
  for (int k = 0; k < NKEYS; k++) {
    heldFrames[k] = (held >> k & 1) ? heldFrames[k] + 1 : 0;
    // The D-pad repeats while held: after a quarter second, every ~90 ms.
    if (k >= RIGHT && k <= DOWN && heldFrames[k] > 15 && (heldFrames[k] - 15) % 5 == 0)
      pressedKeys |= 1u << k;
  }
  prevHeld = held;
}
static bool down(int k) { return k >= 0 && (pressedKeys >> k & 1) != 0; }
// L3 is the app's default. Y stays a quick-menu key on a keyboard, where F is Y and there is no L3.
// Y stands in for L3 (devices without stick clicks) only while no other action has Y: else one press did both.
static bool quick_key(void) {
  return down(quickBtn) || (quickBtn == L3 && companionBtn != Y && hudBtn != Y && down(Y));
}

static struct pd_settings settings;

/* The core's own buttons never reach the game: armGBA maps X / Y to Turbo A / B, so the companion button (X by default)
 * used to press A as it closed the companion - a battle's action menu opened by it. L3 / L2 / R2 never reach a GBA game
 * anyway; X, Y and any other shortcut button that does are kept out here. */
static unsigned shortcut_mask(void) {
  unsigned m = 0;
  if (companionBtn >= 0) m |= 1u << companionBtn;
  if (quickBtn >= 0) m |= 1u << quickBtn;
  if (hudBtn >= 0) m |= 1u << hudBtn;
  // Y is the quick menu's key on a pad without an L3 click, under the same rule as quick_key().
  if (quickBtn == L3 && companionBtn != Y && hudBtn != Y) m |= 1u << Y;
  return m;
}

/* What mGBA reads while its frame runs. */
static int16_t masked_input(unsigned port, unsigned device, unsigned index, unsigned id) {
  if (port != 0 || device != RETRO_DEVICE_JOYPAD)
    return 0;
  unsigned keys = shortcutExclusive ? shortcutKeys :
      (((maskGame ? 0 : held & ~(shortcutBlocked | shortcut_mask())) | (gameKeyFrames > 0 ? gameKeys : 0)) ^ autoRunFlip);
  // TURBO A / TURBO B: held down, the button is pressed every other frame, as the app's turbo does, so a menu that wants
  // a release between presses still advances.
  if (!maskGame && settings.turboA && (keys & 1u << A) && (heldFrames[A] & 1)) keys &= ~(1u << A);
  if (!maskGame && settings.turboB && (keys & 1u << B) && (heldFrames[B] & 1)) keys &= ~(1u << B);
  if (id == RETRO_DEVICE_ID_JOYPAD_MASK) {
    int16_t m = 0;
    for (int k = A; k <= L; k++)
      if (keys >> k & 1)
        m |= 1 << retroId[k];
    return m;
  }
  for (int k = A; k <= L; k++)
    if (retroId[k] == id)
      return (keys >> k) & 1;
  return maskGame ? 0 : realInput(port, device, index, id);
}

/* ---- the companion ---- */
#include "pd_focus.inc"

static struct pd_game game;
/* REUSABLE TMS / INSTANT TEXT: the writes pd_rom_options found in this game's code, and the bytes they replace. */
static struct pd_rom_write tmsWrites[PD_TM_SITES_MAX], textWrites[PD_TEXT_WRITES_MAX];
static struct pd_rom_write beepWrites[PD_QUIET_WRITES_MAX], poisonWrites[PD_QUIET_WRITES_MAX];
static int tmsCount, textCount, beepCount, poisonCount;
static struct pd_rom_write hmWrites[PD_HM_WRITES_MAX];
static int hmCount;
static struct pd_qol_exp expShare;
static bool expShareOk;
/* The four option patches: their writes put into the ROM the emulator runs (PD_BE_ROM, the buffer mGBA mapped at load)
 * while the setting is on, and taken back out when it is off. A byte that is neither what the finder read nor what it
 * wrote belongs to another patch: left alone. LOW HP BEEP and FIELD POISON are on when their setting is OFF. */
static void rom_writes_apply(const struct pd_rom_write *w, int n, bool on) {
  uint8_t *rom = (uint8_t *)PD_BE_ROM();
  if (!rom)
    return;
  for (int i = 0; i < n; i++, w++) {
    uint8_t *p = rom + (w->addr - 0x08000000u);
    bool changed = false;
    if (on) {
      if (!memcmp(p, w->expect, (size_t)w->len))
        memcpy(p, w->value, (size_t)w->len), changed = true;
    } else if (!memcmp(p, w->value, (size_t)w->len)) {
      memcpy(p, w->expect, (size_t)w->len), changed = true;
    }
#ifdef PD_ARMGBA
    if (changed)
      jitInvalidate(gba, w->addr, (uint32_t)w->len);
#else
    (void)changed;
#endif
  }
}
static void rom_options_apply(void) {
  rom_writes_apply(tmsWrites, tmsCount, settings.reusableTms);
  rom_writes_apply(textWrites, textCount, settings.instantText);
  rom_writes_apply(beepWrites, beepCount, !settings.lowHpBeep);
  rom_writes_apply(poisonWrites, poisonCount, !settings.fieldPoison);
  rom_writes_apply(hmWrites, hmCount, settings.noHms);
  rom_writes_apply(expShare.writes, expShare.count, settings.expShare);
}
static struct pd_ui ui;
static struct pd_snapshot snap;
static struct pd_host_info host;
static struct pd_achievements achievementData;

/* The host's RetroAchievements snapshot, for the companion's ACHIEVEMENTS tab. The host fills this same storage (it owns
 * the rc_client); a host without it answers false, which leaves the tab off. */
static void achievements_sync(void) {
  achievementData.available = 0;
  if (realEnv)
    realEnv(PD_ENV_GET_ACHIEVEMENTS, &achievementData);
  host.achievements = &achievementData;
}

/* ACHIEVEMENT POPUPS / PROGRESS POPUPS: the host's own RetroAchievements switches (linux/ra.c keeps them in ra.ini).
 * A host without a client leaves both rows N/A. */
static void ra_popups_sync(void) {
  host.hasRaPopups = false;
  host.raPopups = host.raProgress = 0;
  struct pd_ra_popups p;
  if (realEnv && realEnv(PD_ENV_GET_RA_POPUPS, &p)) {
    host.hasRaPopups = true;
    host.raPopups = p.popups != 0;
    host.raProgress = p.progress != 0;
  }
}

/* RESUME GAMES / TIPS: the SDL hosts keep both in host.ini, with the rest of their own settings. The rows are the host's,
 * not the core's: it writes the resume state and shows the tips. A host that doesn't answer keeps both rows N/A. */
static void app_prefs_sync(void) {
  host.hasAppPrefs = false;
  struct pd_app_prefs p;
  if (realEnv && realEnv(PD_ENV_GET_APP_PREFS, &p)) {
    host.hasAppPrefs = true;
    settings.autoResume = p.resume != 0;
    settings.tips = p.tips != 0;
  }
}

static void app_prefs_push(void) {
  if (!appPrefsSupported) return;
  struct pd_app_prefs p = {settings.autoResume ? 1 : 0, settings.tips ? 1 : 0};
  realEnv(PD_ENV_SET_APP_PREFS, &p);
}

/* DISCORD / SEND A BUG REPORT / HELP: the host opens the link in the player's browser. */
static void open_link(const char *url) {
  if (!realEnv || !realEnv(PD_ENV_OPEN_URL, (void *)url)) notice("Couldn't open the link");
}
static char settingsPath[1100];
static char pdDir[1050]; // <save dir>/pokedaisy: settings.ini and FLIGHT AREA's seen maps ("" = none)

// NUZLOCKE (companion/Nuzlocke.kt, the 3DS host's pd_session.c): the run is this ROM's own file under
// <save dir>/pokedaisy/nuzlocke/<crc>.txt, fed from the companion's samples and edited from its tab.
static struct pd_nuz_tracker nuzTracker;
static bool nuzSupported, nuzOn;
static uint32_t romCrc;
static int fieldFlags;
static int frames;
// TRADE EVOS (TradeEvolution.kt, the 3DS host's pd_session.c): what each party slot becomes by trading, probed while
// the summary is open, then the game's own evolution scene on EVOLVE.
#define TRADE_MON_SIZE 100
#define EVO_MODE_TRADE 1
static bool tradeEvoOk;
static char nuzPath[1200];
static char nuzText[48 * 1024];
static char cheatText[64 * 1024];
static bool hasCheatFile, cheatsWereOn;

// CHEATS (cheats/Cheats.kt): the ROM's own file in mGBA's .cheats format, enabled sets included. The mGBA build runs it
// through pk_cheats.c; the armGBA build through armGBA's engine (pd_agba_cheats.c).
#ifdef PD_ARMGBA
#include "pd_agba_cheats.h"
#endif

static void cheats_clear(void) {
#ifdef PD_ARMGBA
  pd_agba_cheats_clear();
#else
  if (core)
    pk_cheats_clear(core);
#endif
}

// Whether [text] (mGBA's .cheats format) has a set that runs: one with a code line, not marked "!disabled" before it.
static bool cheats_any_enabled(const char *text) {
  bool nextDisabled = false, inSet = false, enabled = true;
  for (const char *p = text; p && *p;) {
    while (*p == ' ' || *p == '\t' || *p == '\r')
      p++;
    const char *nl = strchr(p, '\n');
    const size_t n = nl ? (size_t)(nl - p) : strlen(p);
    if (n && *p == '#') {
      inSet = true;
      enabled = !nextDisabled;
      nextDisabled = false;
    } else if (n && *p == '!') {
      static const char word[] = "disabled";
      bool same = n >= 9;
      for (int k = 0; same && k < 8; k++)
        same = (p[1 + k] | 0x20) == word[k];
      if (same)
        nextDisabled = true;
    } else if (n) {
      if (!inSet) {
        inSet = true;
        enabled = !nextDisabled;
        nextDisabled = false;
      }
      if (enabled)
        return true;
    }
    p = nl ? nl + 1 : NULL;
  }
  return false;
}

static void cheats_apply(void) {
  if (!core)
    return;
  const bool on = settings.cheats && hasCheatFile;
  // RetroAchievements idle while one runs: the host hears it from here, as the cheats go in or out.
  bool active = on && cheats_any_enabled(cheatText);
  if (realEnv)
    realEnv(PD_ENV_SET_CHEATS_ACTIVE, &active);
#ifdef PD_ARMGBA
  pd_agba_cheats_apply(on ? cheatText : NULL);
#else
  if (on)
    pk_cheats_apply(core, cheatText, strlen(cheatText));
  else
    pk_cheats_clear(core);
#endif
}

static void cheats_load(void) {
  hasCheatFile = false;
  cheatText[0] = 0;
  host.hasCheats = false;
  if (!pdDir[0] || !PD_BE_IS_GBA())
    return;
  char path[1200];
  snprintf(path, sizeof path, "%s/cheats/%08x.cheats", pdDir, romCrc);
  FILE *f = fopen(path, "rb");
  if (!f)
    return;
  size_t n = fread(cheatText, 1, sizeof cheatText - 1, f);
  fclose(f);
  cheatText[n] = 0;
  hasCheatFile = n > 0;
  host.hasCheats = hasCheatFile;
}

static void nuz_area(void) {
  host.nuzArea = snap.mapsec;
  const char *place = pd_mapsec_name(&game, snap.mapsec);
  snprintf(host.nuzAreaName, sizeof host.nuzAreaName, "%s", place ? place : "");
}

static void nuz_path_for(void) {
  nuzPath[0] = 0;
  if (!nuzSupported || !pdDir[0])
    return;
  char dir[1100];
  snprintf(dir, sizeof dir, "%s/nuzlocke", pdDir);
  pd_mkdir(dir);
  snprintf(nuzPath, sizeof nuzPath, "%s/%08x.txt", dir, romCrc);
}

static void nuz_save(void) {
  if (!nuzPath[0])
    return;
  int head = snprintf(nuzText, sizeof nuzText, "on\t%d\n", nuzOn ? 1 : 0);
  size_t n = pd_nuz_encode(&nuzTracker.run, nuzText + head, sizeof nuzText - (size_t) head);
  if (!n) return;
  char temp[1300];
  snprintf(temp, sizeof temp, "%s.tmp", nuzPath);
  FILE *f = fopen(temp, "w");
  if (!f) return;
  bool ok = fwrite(nuzText, 1, (size_t) head + n, f) == (size_t) head + n;
  ok = fclose(f) == 0 && ok;
  if (ok) {
    remove(nuzPath);
    ok = rename(temp, nuzPath) == 0;
  }
  if (!ok) remove(temp);
}

static void nuz_load(void) {
  nuzOn = false;
  pd_nuz_reset(&nuzTracker, NULL);
  // A game the tracker follows: the GBA games, not Emerald Rogue (a roguelike walks the same areas again every run).
  nuzSupported = game.kind != PD_GAME_GB && game.cfg && !game.cfg->gb && !(game.title && strstr(game.title, "Rogue"));
  nuz_path_for();
  FILE *f = nuzPath[0] ? fopen(nuzPath, "r") : NULL;
  if (f) {
    size_t n = fread(nuzText, 1, sizeof nuzText - 1, f);
    fclose(f);
    nuzText[n] = 0;
    nuzOn = !strncmp(nuzText, "on\t1", 4);
    struct pd_nuz_run run;
    pd_nuz_decode(&run, nuzText);
    pd_nuz_reset(&nuzTracker, &run);
  }
  host.nuzlockeSupported = nuzSupported;
  host.nuzlockeOn = nuzOn;
  host.nuzRun = &nuzTracker.run;
  nuz_area();
}

static int nuz_caught(void *ctx, int dex) {
  (void) ctx;
  return snap.dexOk && dex > 0 ? (pd_dex_caught(&snap, dex) ? 1 : 0) : -1;
}

static void nuz_feed(void) {
  nuz_area();
  if (!nuzOn || !nuzSupported) return;
  static struct pd_nuz_sample sample;
  memset(&sample, 0, sizeof sample);
  sample.inBattle = snap.inBattle;
  sample.trainer = snap.inBattle ? (snap.isTrainer ? 1 : 0) : -1;
  sample.area = snap.mapsec;
  snprintf(sample.areaName, sizeof sample.areaName, "%s", host.nuzAreaName);
  // A foe the game's tables can't name, or at no real level, is a battle read wrong: no foe, so no encounter.
  const struct pd_battle_mon *foe = &snap.battlers[PD_POS_OPPONENT_LEFT];
  char name[40];
  const char *foeName = foe->species ? pd_species_name(&game, foe->species, name, sizeof name) : NULL;
  if (foe->species && foe->level >= 1 && foe->level <= 100 && foeName && foeName[0]) {
    sample.foeSpecies = foe->species;
    int dex = pd_dex_national(&game, foe->species);
    sample.foeDex = dex > 0 ? dex : foe->species;
    snprintf(sample.foeName, sizeof sample.foeName, "%s", foeName);
  }
  for (int i = 0; i < snap.partyCount && i < 6; i++) {
    const struct pd_mon *m = &snap.party[i];
    struct pd_nuz_party *p = &sample.party[sample.partyCount++];
    p->personality = m->personality;
    p->species = m->species;
    p->level = m->level;
    p->hp = m->hp;
    p->maxHp = m->maxHp;
    p->egg = m->egg || m->species == PD_SPECIES_EGG;
    if (m->nickname[0]) snprintf(p->name, sizeof p->name, "%s", m->nickname);
    else pd_species_name(&game, m->species, p->name, sizeof p->name);
  }
  sample.menuUp = snap.battleState == PD_BATTLE_ACTION || snap.battleState == PD_BATTLE_MOVE ||
                  snap.battleState == PD_BATTLE_BAG_OPEN || snap.battleState == PD_BATTLE_PARTY_OPEN;
  sample.caught = nuz_caught;
  sample.ctx = NULL;
  struct pd_nuz_events events = {.count = 0};
  if (pd_nuz_feed(&nuzTracker, &sample, &events)) {
    nuz_save();
  }
  if (nuzTracker.run.warnings && events.count) notice(events.text[events.count - 1]);
}

static void nuz_edit(void) {
  struct pd_nuz_run *r = &nuzTracker.run;
  switch ((enum pd_nuz_edit) ui.nuzEdit) {
  case PD_NUZ_EDIT_OUTCOME: pd_nuz_set_outcome(r, ui.nuzArea, ui.nuzValue); break;
  case PD_NUZ_EDIT_DEAD: pd_nuz_set_dead(r, ui.nuzPersonality, true, host.nuzAreaName); break;
  case PD_NUZ_EDIT_ALIVE: pd_nuz_set_dead(r, ui.nuzPersonality, false, ""); break;
  case PD_NUZ_EDIT_NEW_RUN: pd_nuz_new_run(r); break;
  case PD_NUZ_EDIT_DUPES: r->dupes = !r->dupes; break;
  case PD_NUZ_EDIT_WARNINGS: r->warnings = !r->warnings; break;
  default: return;
  }
  nuz_save();
}

static bool trade_evo_check(void) {
  const struct pd_config *cfg = game.cfg;
  if (!cfg || !cfg->tradeEvoTarget || !cfg->playerParty || !game.rom) return false;
  const uint32_t fns[4] = {cfg->tradeEvoTarget, cfg->tradeEvoScene, cfg->tradeEvoReturn, cfg->tradeEvoLock};
  for (int i = 0; i < 4; i++) {
    uint32_t o = (fns[i] & ~1u) - 0x08000000u;
    if (fns[i] < 0x08000000u || o + 32 > game.romSize || pd_crc32(game.rom + o, 32) != cfg->tradeEvoCrcs[i]) return false;
  }
  return true;
}

static uint32_t game_call(uint32_t fn, uint32_t a0, uint32_t a1, uint32_t a2, uint32_t a3, bool *ok) {
  const uint32_t args[4] = {a0, a1, a2, a3};
  uint32_t r0 = 0;
  if (!pk_call(core, fn, args, &r0)) *ok = false;
  return r0;
}

static bool trade_evo_field(void) {
  return snap.valid && !snap.inBattle && !(fieldFlags & (PK_FIELD_BATTLE | PK_FIELD_LOCKED)) && (fieldFlags & PK_FIELD_KNOWN) &&
         (!wideSupported || pk_wide_scene() == PK_WIDE_SCENE_FIELD);
}

static void trade_evo_targets(void) {
  bool want = companion && tradeEvoOk && settings.tradeEvos && ui.tab == PD_TAB_PARTY && ui.summarySlot >= 0;
  if (!want) {
    memset(host.evolveTo, 0, sizeof(host.evolveTo));
    return;
  }
  if (frames % 30 || !trade_evo_field() || !pk_call_safe(core)) return;
  const struct pd_config *cfg = game.cfg;
  for (int i = 0; i < 6; i++) {
    host.evolveTo[i] = 0;
    if (i >= snap.partyCount || snap.party[i].egg || !snap.party[i].species) continue;
    uint32_t mon = cfg->playerParty + (uint32_t) (i * TRADE_MON_SIZE);
    uint8_t saved[TRADE_MON_SIZE];
    if (!pd_lr_read_memory(core, mon, saved, sizeof(saved))) continue;
    bool ok = true;
    uint32_t target = game_call(cfg->tradeEvoTarget, mon, EVO_MODE_TRADE, 0, 0, &ok) & 0xFFFF;
    pd_lr_write_memory(core, mon, saved, sizeof(saved));
    if (ok) host.evolveTo[i] = (int) target;
  }
}

static void trade_evolve(void) {
  const struct pd_config *cfg = game.cfg;
  const int slot = ui.summarySlot;
  if (!tradeEvoOk || !settings.tradeEvos || !cfg || slot < 0 || slot >= snap.partyCount) return;
  if (!trade_evo_field() || !pk_call_safe(core)) {
    notice("Not now: close the game's menus first");
    return;
  }
  uint32_t mon = cfg->playerParty + (uint32_t) (slot * TRADE_MON_SIZE);
  bool ok = true;
  // The real thing from here: a held-item evolution's item is used up, as in a trade.
  uint32_t target = game_call(cfg->tradeEvoTarget, mon, EVO_MODE_TRADE, 0, 0, &ok) & 0xFFFF;
  if (!ok || !target) {
    notice(ok ? "It doesn't evolve by trading now" : "Couldn't evolve it");
    return;
  }
  uint32_t back = cfg->tradeEvoReturn | 1u;
  uint8_t word[4] = {(uint8_t) back, (uint8_t) (back >> 8), (uint8_t) (back >> 16), (uint8_t) (back >> 24)};
  if (!pd_lr_write_memory(core, cfg->tradeEvoAfter, word, 4)) {
    notice("Couldn't evolve it");
    return;
  }
  game_call(cfg->tradeEvoLock, 0, 0, 0, 0, &ok);
  game_call(cfg->tradeEvoScene, mon, target, 0, (uint32_t) slot, &ok);
  ui.summarySlot = -1;
  memset(host.evolveTo, 0, sizeof(host.evolveTo));
}

static void nuz_jump(void) {
  // A state load or a reset starts another game: a battle half seen is not this one's.
  nuzTracker.wasInBattle = nuzTracker.battleJudged = false;
  nuzTracker.pendingArea = -1;
  nuzTracker.pendingSpecies = nuzTracker.pendingDex = nuzTracker.settleLeft = nuzTracker.battleSamples = 0;
  nuzTracker.partyBeforeCount = 0;
  nuzTracker.caughtBefore = -1;
  nuzTracker.hpCount = 0;
}

static bool companionWas, haveGame;

/* STATES (StatesScreen.kt, the 3DS's pd_ui_states.c): ten slots in the host's states folder, slot 0 the same file the
 * quick menu and the host's SAVE / LOAD hotkeys use, the rest <ROM>.N.ss beside it. The pictures are the game's own frame,
 * 120x80, as the 3DS keeps them. */
static int stateSlot;
static bool stateUndoSave, stateUndoLoad, stateTabWas;
static int stateUndoSlot = -1;
static uint32_t stateThumbs[PD_STATE_SLOTS][PD_STATE_THUMB_W * PD_STATE_THUMB_H];

static bool state_path(int slot, char *out, size_t n) {
  char base[2200];
  if (!quick_state_path(base, sizeof base))
    return false;
  if (slot <= 0) {
    snprintf(out, n, "%s", base);
    return true;
  }
  const size_t len = strlen(base);
  if (len >= 3 && !strcmp(base + len - 3, ".ss"))
    snprintf(out, n, "%.*s.%d.ss", (int)(len - 3), base, slot);
  else
    snprintf(out, n, "%s.%d", base, slot);
  return true;
}

static bool state_undo_path(const char *name, char *out, size_t n) {
  char base[2200];
  if (!state_path(0, base, sizeof base))
    return false;
  snprintf(out, n, "%s.%s", base, name);
  return true;
}

static bool state_copy(const char *from, const char *to) {
  FILE *in = fopen(from, "rb");
  if (!in)
    return false;
  FILE *out = fopen(to, "wb");
  bool ok = out != NULL;
  static char chunk[8192];
  size_t got;
  while (ok && (got = fread(chunk, 1, sizeof chunk, in)) > 0)
    ok = fwrite(chunk, 1, got, out) == got;
  if (out && fclose(out) != 0)
    ok = false;
  fclose(in);
  return ok;
}

// The slot's picture: every [step]th pixel of the game's frame (mGBA's 256-wide 565 buffer), as RGB.
static void state_thumb_write(int slot, const char *path) {
  const uint16_t *px = base_pixels();
  if (!px || gameW <= 0 || gameH <= 0 || slot < 0 || slot >= PD_STATE_SLOTS)
    return;
  uint32_t *out = stateThumbs[slot];
  for (int y = 0; y < PD_STATE_THUMB_H; y++)
    for (int x = 0; x < PD_STATE_THUMB_W; x++)
      out[y * PD_STATE_THUMB_W + x] = from565(px[(y * (int) gameH / PD_STATE_THUMB_H) * 256 +
                                                x * (int) gameW / PD_STATE_THUMB_W]);
  char thumb[2220];
  snprintf(thumb, sizeof thumb, "%s.thumb", path);
  FILE *f = fopen(thumb, "wb");
  if (f) {
    fwrite(out, 1, sizeof stateThumbs[slot], f);
    fclose(f);
  }
}

// The slots as the tab draws them: used, when, and the picture beside the state. Called when the tab opens, every 30
// frames while it shows (a host hotkey can save slot 0 meanwhile), and after a save / load / undo.
static void state_refresh(void) {
  host.hasStates = pdHost;
  host.slotSelected = stateSlot;
  host.undoSave = stateUndoSave;
  host.undoLoad = stateUndoLoad;
  for (int i = 0; i < PD_STATE_SLOTS; i++) {
    struct pd_state_slot *s = &host.slots[i];
    memset(s, 0, sizeof *s);
    char path[2200];
    if (!state_path(i, path, sizeof path))
      continue;
    struct stat st;
    if (stat(path, &st))
      continue;
    s->used = true;
    struct tm *t = localtime(&st.st_mtime);
    if (t)
      strftime(s->when, sizeof s->when, "%m-%d %H:%M", t);
    char thumb[2220];
    snprintf(thumb, sizeof thumb, "%s.thumb", path);
    struct stat ts;
    // A host hotkey save writes the state without a picture: its older .thumb would show the wrong moment.
    if (!stat(thumb, &ts) && ts.st_mtime >= st.st_mtime) {
      FILE *f = fopen(thumb, "rb");
      if (f) {
        if (fread(stateThumbs[i], 1, sizeof stateThumbs[i], f) == sizeof stateThumbs[i])
          s->thumb = stateThumbs[i];
        fclose(f);
      }
    }
  }
}

static bool state_save(int slot) {
  char dir[2100];
  snprintf(dir, sizeof dir, "%s/states", pdStateRoot[0] ? pdStateRoot : ".");
  pd_mkdir(dir);
  char path[2200];
  if (!state_path(slot, path, sizeof path))
    return false;
  struct stat st;
  if (!stat(path, &st)) {
    char undo[2220];
    if (state_undo_path("undosave", undo, sizeof undo) && state_copy(path, undo)) {
      stateUndoSave = true;
      stateUndoSlot = slot;
    }
  }
  bool ok = state_save_path(path);
  if (ok)
    state_thumb_write(slot, path);
  state_refresh();
  return ok;
}

static bool state_load(int slot) {
  char path[2200];
  if (!state_path(slot, path, sizeof path))
    return false;
  char undo[2220];
  if (state_undo_path("undoload", undo, sizeof undo) && state_save_path(undo))
    stateUndoLoad = true;
  bool ok = state_load_path(path);
  state_refresh();
  return ok;
}

static bool state_undo_save(void) {
  if (!stateUndoSave || stateUndoSlot < 0)
    return false;
  char path[2200], undo[2220];
  if (!state_path(stateUndoSlot, path, sizeof path) || !state_undo_path("undosave", undo, sizeof undo))
    return false;
  if (!state_copy(undo, path))
    return false;
  stateUndoSave = false;
  stateUndoSlot = -1;
  state_refresh();
  return true;
}

static bool state_undo_load(void) {
  if (!stateUndoLoad)
    return false;
  char undo[2220];
  if (!state_undo_path("undoload", undo, sizeof undo))
    return false;
  bool ok = state_load_path(undo);
  if (ok)
    stateUndoLoad = false;
  state_refresh();
  return ok;
}

/* the HUD over the overworld (B2) */
static struct hud_state hudState = {.wild = -1, .focus = -1};
static struct hud_hits hudHits;
static bool hudFocus, hudShown;
/* The frontend draws the field HUD itself (PD_ENV_SET_HUD): a ZOOM step's canvas is scaled to the window, and a HUD
 * blended into it would be resampled with the picture, soft at 1x and sharp only at 2x. */
static bool hudHost, hudNativeOn;
// The companion as a window over the running game, for a frontend that shows one (PD_ENV_SET_COMPANION: the Linux /
// Windows host): its own picture, sized for the window (pd_companion_size), the game's canvas under it, dimmed.
static bool companionHost;
static uint32_t *compPx, *compInner;
static int compW, compH;               // this window's picture (companion_window); the companion is drawn PD_COMPANION_PAD inside it
static struct pd_companion compReply;  // the host's last answer: the mouse over the window
static bool compTouchWas, compDimHeld;
// The frontend's own settings in the companion's SETTINGS (PD_ENV_FRONT_ROWS): its rows, and a row pressed for it.
static struct pd_front_rows frontRows;
static int frontPress = -1;
static int hudNativePct; // SIZE the picture goes over the box for: 100 the whole box, 50 its four corners
static uint32_t *hudPixels;
static uint32_t hudDrawnKey;
static int hudW, hudH;
static int hudFieldFrames;

/* the quick menu and the game-code jobs: PC, FLY, FLASH, REPEL, BIKE (fly.c, flash.c, field_items.c) */
static bool quickOpen;
static int quickSel;
static const struct pd_config *flyCfg;
/* FLASH: the config whose functions this ROM has, and a pick waiting for a frame the game can be called in (counts the
 * frames it has waited, given up at 120 as the 3DS does). */
static const struct pd_config *flashCfg;
static int flashAsk;
static bool freeFlight, takeOff;
static int areaToldAt = -100000; // when the bird last turned at FLIGHT AREA's edge with a notice (frames)
/* FLY ON and the scenic FLY (the 3DS's flight_configure / fly_to): the profile's words, sent again with MAKEOVER's vehicle
 * when it changes (pk_flight takes a vehicle-only change mid-flight); a FLY pick waiting to be flown over the field (counts
 * the frames it has waited for one the game can be called in), to its map section. The route is linux/flight.c's, over the
 * config's flight record: a game whose config has none flies the classic way. */
static const uint32_t *flightWords;
static int flightVehicle, scenicAsk, scenicMapsec;
static struct fly_targets flyT;
static const char *flyNames[FLY_MAX_TOWNS];
static int flyAsk, flySel, flyStage, flyMapsec, flyWait;
static bool flyList;
static uint32_t flyCallback;
static bool itemsOk, pcOk, bikeOk;
/* BOXES: the PC's boxes read live (BoxesScreen.kt) and the moves (BoxSwap.kt), which wait for a frame the game's code
 * can be called in - the 3DS host's ui.boxes / boxAsk / pd_items. */
static struct pd_boxes boxes;
static bool boxesOk, boxMovesOk;
static int boxAsk;
static enum { JOB_NONE, JOB_PC, JOB_REPEL, JOB_BIKE, JOB_BIKE_WAIT, JOB_BIKE_RESTORE } job;
static int jobItem, jobFrames, jobTries, repelSel, repelKinds[REPEL_KINDS], repelKindCount;
static bool repelList, bikeWasRiding, bikeTook;
static uint16_t bikeOld;
static char repelRows[REPEL_KINDS][48];
static const char *repelNames[REPEL_KINDS];
static uint32_t *ovScratch; // the quick menu spread over the canvas (blend_overlay_area)
static uint32_t *ovPixels; // the quick menu's canvas, see-through where nothing is drawn
static const unsigned char *romData;
/* The Game Boy games' PC / FLY / WILD (gb_field.c, the app's GbField): the cart's config, the running frames left before
 * asking whether the game took a queued action, and whether the map's encounters may still be held (put back once). */
static const struct gb_field *gbf;
static int gbTake;
static bool gbWildHeld;
static size_t romLen;
static bool polishedActions;
static struct pd_binput polishedInput;

static int polished_byte(uint32_t addr) {
  uint8_t v = 0;
  pd_lr_read_memory(core, addr, &v, 1);
  return v;
}

static void polished_open_pc(void) {
  const char *why = polished_pc_reason(game.sha1, pd_lr_read_memory, core);
  if (why)
    notice(why);
  else if (!polished_pc_open(core, game.sha1, pd_lr_read_memory, core))
    notice("Could not open the PC");
}

static void polished_use(int item) {
  if (!pd_binput_field_start(&polishedInput, PD_FIELD_USE, item, 0))
    notice(pd_field_input_message(&polishedInput.field));
}

static bool polished_potion(int item) {
  return item == PD_PC_POTION;
}


static void snapshot(void) {
  pd_snapshot_read(&snap, &game, pd_lr_read_memory, core);
  wingsDirty = true; // WINGS shows what was just read
}

// A box Pokémon dragged onto another slot: the game's own record moves, nothing goes through the party.
static const char* box_move_to(void* ctx, int fromBox, int fromSlot, int toBox, int toSlot) {
  if (!boxMovesOk) return "Moving POKéMON isn't available for this game.";
  // The PC's records are the game's while it runs them: not in a battle, under a script (its save writes them out over
  // several frames with the controls locked) or on any screen but the field, as the WITHDRAW / DEPOSIT moves wait.
  if (snap.inBattle || (fieldKnown && (fieldFlags & (PK_FIELD_LOCKED | PK_FIELD_BATTLE))) ||
      (wideSupported && pk_wide_scene() != PK_WIDE_SCENE_FIELD))
    return "Not now: move POKéMON on the field, out of battles and menus.";
  if (!pd_boxes_move(&game, pd_lr_read_memory, pd_lr_write_memory, ctx, fromBox, fromSlot, toBox, toSlot))
    return "The boxes have changed. Try again.";
  pd_boxes_read(&boxes, &game, pd_lr_read_memory, ctx, ui.boxShown);
  return NULL;
}

// EXP SHARE's SPLIT: every party Pokémon that isn't an egg or fainted counts as having fought, so getexp shares the win
// across the party. The byte is gSentPokesToOpponent, found in the game's own code.
static void exp_share_tick(void) {
  if (!settings.expShare || !expShareOk || !snap.valid || !snap.inBattle)
    return;
  uint8_t mask = 0;
  for (int i = 0; i < snap.partyCount && i < PD_PARTY_SIZE; i++) {
    const struct pd_mon *m = &snap.party[i];
    if (!m->egg && m->species > 0 && m->hp > 0)
      mask |= (uint8_t)(1u << i);
  }
  uint8_t now;
  if (!mask || !pd_lr_read_memory(core, expShare.sent, &now, 1) || now == mask)
    return;
  pd_lr_write_memory(core, expShare.sent, &mask, 1);
}

/* AUTO REFILL: the kind working, and the count the last sample read, so a fresh Repel's kind is learned from its first
 * count. Only GBA field items have the calls (itemsOk). */
static int refillKind, refillPrevSteps;
static void auto_refill_tick(void) {
  if (!settings.autoRefill || !itemsOk || !game.cfg || !snap.valid || snap.inBattle ||
      companion || quickOpen || hudFocus || flyStage != 0 || !pk_call_safe(core))
    return;
  if (fieldKnown && (fieldFlags & (PK_FIELD_LOCKED | PK_FIELD_BATTLE)))
    return;
  int steps = repel_steps(core, game.cfg);
  if (steps <= 0) {
    refillPrevSteps = 0;
    refillKind = 0;
    return;
  }
  // The first count after none was working says which kind was used, as the app's kindOf does.
  if (!refillPrevSteps)
    refillKind = repel_kind_for_steps(game.cfg, romData, romLen, steps);
  refillPrevSteps = steps;
  if (steps > 20)
    return;
  const bool battle = snap.inBattle || (fieldFlags & PK_FIELD_BATTLE) != 0;
  int item = refillKind, added = 0;
  enum item_result r = item ? repel_refill(core, game.cfg, romData, romLen, item, false, battle, &added) : ITEM_NONE_LEFT;
  if (r != ITEM_USED && r != ITEM_FAILED) {
    for (int i = 0; i < 4; i++) {
      int next = game.cfg->repelItems[i];
      if (!next || next == item)
        continue;
      r = repel_refill(core, game.cfg, romData, romLen, next, false, battle, &added);
      if (r == ITEM_USED) {
        item = next;
        break;
      }
      if (r == ITEM_FAILED)
        break;
    }
  }
  if (r != ITEM_USED || !item)
    return;
  refillKind = item;
  refillPrevSteps = steps + added;
  char msg[64];
  snprintf(msg, sizeof msg, "AUTO REFILL: another Repel goes on (+%d steps)", added);
  notice(msg);
}

/* SHINY ALERT: wild battles counted once a battle, and the first shiny foe announced with FF stopped. The count lives
 * beside settings.ini, one file per game, as the app's Prefs does. */
static int shinyHunt;
static bool shinyCounted, shinyAlerted, shinyAlertWas;
static char shinyStatePath[1200];
static void shiny_hunt_save(void) {
  if (!shinyStatePath[0])
    return;
  FILE *f = fopen(shinyStatePath, "w");
  if (f) {
    fprintf(f, "%d\n", shinyHunt);
    fclose(f);
  }
}
static void shiny_hunt_setup(void) {
  shinyHunt = 0;
  shinyCounted = shinyAlerted = false;
  shinyAlertWas = settings.shinyAlert;
  shinyStatePath[0] = 0;
  if (!*pdDir || !game.sha1[0]) {
    host.shinyHuntCount = 0;
    return;
  }
  snprintf(shinyStatePath, sizeof shinyStatePath, "%s/shiny-%s", pdDir, game.sha1);
  FILE *f = fopen(shinyStatePath, "r");
  int n = 0;
  if (f && fscanf(f, "%d", &n) == 1 && n >= 0)
    shinyHunt = n;
  if (f)
    fclose(f);
  host.shinyHuntCount = shinyHunt;
}
static void shiny_hunt_tick(void) {
  if (settings.shinyAlert != shinyAlertWas) {
    shinyAlertWas = settings.shinyAlert;
    if (settings.shinyAlert) {
      shinyHunt = 0;
      shinyCounted = shinyAlerted = false;
      shiny_hunt_save();
    }
  }
  if (!settings.shinyAlert || !host.shinyAlertSupported) {
    shinyCounted = shinyAlerted = false;
    host.shinyHuntCount = shinyHunt;
    return;
  }
  if (!snap.inBattle || snap.isTrainer) {
    shinyCounted = shinyAlerted = false;
    host.shinyHuntCount = shinyHunt;
    return;
  }
  struct pd_battle_mon *a = &snap.battlers[PD_POS_OPPONENT_LEFT], *b = &snap.battlers[3];
  if (!a->species && !b->species)
    return;
  if (!shinyCounted) {
    shinyCounted = true;
    shinyHunt++;
    shiny_hunt_save();
  }
  host.shinyHuntCount = shinyHunt;
  if (shinyAlerted)
    return;
  struct pd_battle_mon *hit = a->shiny ? a : b->shiny ? b : NULL;
  if (!hit)
    return;
  shinyAlerted = true;
  int after = shinyHunt;
  shinyHunt = 0;
  shiny_hunt_save();
  host.shinyHuntCount = shinyHunt;
  char name[64], msg[160];
  const char *shown = pd_species_name(&game, hit->species, name, sizeof name);
  snprintf(msg, sizeof msg, "SHINY %s! After %d wild battles", shown, after);
  notice(msg);
  messageFrames = 300;
  if (pdHost)
    quick_ff_set(false);
  quickFf = false;
}

/* The status bar's facts for a host that draws it (PD_ENV_SET_STATUS_BAR): the same snapshot the companion and HUD
 * read, sent every frame; the host keeps its own clock and battery. */
static void send_status_bar(void) {
  if (!realEnv)
    return;
  struct pd_status_bar st;
  memset(&st, 0, sizeof st);
  st.title = game.title;
  st.place = snap.mapsec >= 0 ? pd_mapsec_name(&game, snap.mapsec) : NULL;
  st.money = snap.money >= 0 ? (int)snap.money : -1;
  st.enabled = settings.statusBar;
  st.active = haveGame && !companion && !quickOpen;
  realEnv(PD_ENV_SET_STATUS_BAR, &st);
}

/* pk_flight told the profile's words with FLY ON's vehicle (again only when it changed). */
static void flight_configure_words(void) {
  if (!flightWords)
    return;
  uint32_t w[PK_FLIGHT_WORDS];
  memcpy(w, flightWords, sizeof w);
  flightVehicle = settings.flightVehicle >= 0 && settings.flightVehicle < FLIGHT_VEHICLES ? settings.flightVehicle : 0;
  w[PK_FLIGHT_VEHICLE] = (uint32_t)flightVehicle;
  pk_flight_configure(w, PK_FLIGHT_WORDS);
}

/* The scenic FLY can plan here: FREE FLIGHT, FLY STYLE SCENIC, and the config's flight record for linux/flight.c's route
 * (retail FireRed rev 0 has a profile but no record yet: classic). */
static bool scenic_ok(void) { return freeFlight && !settings.flyClassic && game.cfg && game.cfg->flightMapGroups; }

/* FLIGHT AREA's seen maps as flight_route takes them (NULL = anywhere, or none known yet). */
static const struct flight_area *scenic_area(void) {
  static struct flight_area a;
  if (settings.flightAnywhere || pd_flight_area_count() <= 0)
    return NULL;
  flight_area_clear(&a, 1);
  for (int id = 0; id < PK_FLIGHT_AREA_BYTES * 8; id++)
    if (pd_flight_area_has(id))
      flight_area_add(&a, id);
  return &a;
}

/* The scenic FLY to [scenicMapsec], between two frames (the 3DS's flight_jobs): up on the bird where the field joins
 * here to there over seen maps, else the game's own FLY (a town past them, Saffron, surfing). */
static void scenic_job(bool busy, bool battle) {
  if (!scenicAsk)
    return;
  if (!pk_call_safe(core)) {
    if (++scenicAsk > 120) {
      scenicAsk = 0;
      notice(fly_reason(FLY_FAILED));
    }
    return;
  }
  scenicAsk = 0;
  snapshot();
  enum fly_result gate = flight_check(core, game.cfg, romData, romLen, &snap, busy, battle);
  if (gate != FLY_OK) {
    notice(fly_reason(gate));
    return;
  }
  pd_flight_area_sync(core, settings.flightAnywhere, true); // the maps up to date before the route is planned
  static uint8_t route[FLIGHT_MAX_STEPS];
  struct flight_spot here, dest;
  int steps = -1;
  if (flight_here(core, game.cfg, &here) &&
      flight_destination(core, game.cfg, romData, romLen, scenicMapsec, &dest))
    steps = flight_route(core, game.cfg, romData, romLen, &here, &dest, scenic_area(), route);
  int code = steps < 0 ? PK_FLIGHT_NOT_NOW : pk_flight_take_off(core);
  if (steps >= 0 && code == PK_FLIGHT_OK) {
    pk_flight_route(route, steps);
    return;
  }
  if (steps >= 0 && code != PK_FLIGHT_NOT_ON_FOOT) {
    notice(flight_reason(code));
    return;
  }
  flyMapsec = scenicMapsec; // no route, or surfing: the game's own FLY can
  flyStage = 1;
  flyWait = 0;
}

static int hud_wild_uncaught(const struct pd_game *g, const struct pd_snapshot *s) {
  struct pd_wild_set w;
  if (!g->cfg || (!g->cfg->gb && !g->cfg->wildHeaders)) // the Game Boy games' come from their GUIDE data
    return -1;
  if (!pd_wild_here(g, s, &w))
    return -1;
  int seen[PD_WILD_METHODS * PD_WILD_MAX], n = 0, left = 0;
  for (int m = 0; m < PD_WILD_METHODS; m++)
    for (int i = 0; i < w.count[m]; i++) {
      int sp = w.mons[m][i].species, k = 0;
      while (k < n && seen[k] != sp)
        k++;
      if (k < n)
        continue;
      seen[n++] = sp;
      left += !pd_dex_caught(s, pd_dex_national(g, sp));
    }
  return n ? left : -1;
}

static int want_canvas(void);
static int want_zoom(void);
static void canvas_for(int fw, int fh, int kind, int extra, int *w, int *h);

/* ---- HUD > LAYOUT's WINGS (pd_wings.h) ---- */

static bool grow_buffer(void **p, size_t *cap, size_t n, size_t size) {
  if (n <= *cap)
    return true;
  void *q = realloc(*p, n * size);
  if (!q)
    return false;
  *p = q;
  *cap = n;
  return true;
}

/* A wing's picture, w x h at wingsL.scale, into wingsFrame at (x0, y0). */
static void wings_blit(const uint32_t *px, int w, int h, int x0, int y0) {
  const int s = wingsL.scale;
  for (int y = 0; y < h; y++) {
    const int cy = y0 + y * s;
    if (cy < 0 || cy + s > CH || x0 < 0 || x0 + w * s > CW)
      continue;
    uint16_t *row = wingsFrame + (size_t)cy * CW + x0;
    for (int x = 0; x < w; x++) {
      const uint16_t p = to565(px[(size_t)y * w + x]);
      for (int k = 0; k < s; k++)
        row[x * s + k] = p;
    }
    for (int k = 1; k < s; k++)
      memcpy(row + (size_t)k * CW, row, (size_t)w * s * sizeof *row);
  }
}

/* Every wing and bar drawn again into wingsFrame (after a snapshot, a new canvas). */
static void wings_render(void) {
  const struct pd_wings_layout *L = &wingsL;
  const size_t side = (size_t)L->sideW * L->sideH, bar = (size_t)L->barW * L->barH;
  if (!grow_buffer((void **)&wingsFrame, &wingsFrameCap, (size_t)CW * CH, sizeof *wingsFrame) ||
      !grow_buffer((void **)&wingPic, &wingPicCap, side > bar ? side : bar, sizeof *wingPic)) {
    wingsFits = wingsOn = false;
    return;
  }
  memset(wingsFrame, 0, (size_t)CW * CH * sizeof *wingsFrame);
  // The companion's font: a Gen 2 game's own cart font is set for its HUD, the companion draws in Pixel Operator.
  const bool gen2 = game.cfg && game.cfg->gb && game.cfg->gb->gen == 2;
  const struct pd_glyph *glyphs = NULL;
  int glyphCount = 0;
  if (gen2) {
    pd_font_get(&glyphs, &glyphCount);
    pd_font_set(NULL, 0);
  }
  struct pd_canvas c;
  pd_canvas_init(&c, L->sideW, L->sideH, wingPic);
  wingsHitLeft.n = 0;
  pd_wings_party(&c, &game, &snap, &wingsHitLeft);
  wings_blit(wingPic, L->sideW, L->sideH, L->leftX, L->sideY);
  pd_canvas_init(&c, L->sideW, L->sideH, wingPic);
  wingsHitRight.n = 0;
  if (snap.inBattle) {
    pd_wings_battle(&c, &game, &snap, &wingsHitRight);
  } else {
    struct pd_wings_info info;
    memset(&info, 0, sizeof info);
    const bool gb = PD_BE_IS_GB();
    info.saveButton = true;
    info.closeButton = pdHost; // our host leaves the game on RETRO_ENVIRONMENT_SHUTDOWN
    info.closeArmed = wingsCloseArmed > 0;
    info.repelSteps = polishedActions ? polished_byte(PD_PC_REPEL_STEPS) : gb ? -1 : repel_steps(core, game.cfg);
    pd_wings_field(&c, &game, &snap, &info, &wingsHitRight);
  }
  wings_blit(wingPic, L->sideW, L->sideH, L->rightX, L->sideY);
  if (L->barH > 0) {
    pd_canvas_init(&c, L->barW, L->barH, wingPic);
    pd_wings_top(&c, &game, &snap, time(NULL));
    wings_blit(wingPic, L->barW, L->barH, L->barX, L->topY);
    pd_canvas_init(&c, L->barW, L->barH, wingPic);
    pd_wings_bottom(&c, &game, &snap);
    wings_blit(wingPic, L->barW, L->barH, L->barX, L->bottomY);
  }
  if (gen2)
    pd_font_set(glyphs, glyphCount);
}

/* The wings round the game this frame: into out565 (the direct frame) or the canvas. The game's own place is left. */
static void wings_paint(bool to565out) {
  if (!wingsOn)
    return;
  if (wingsDirty || !wingsFrame) {
    wings_render();
    wingsDirty = false;
    if (!wingsOn || !wingsFrame)
      return;
  }
  const int gx = wingsL.gameX, gy = wingsL.gameY, gw = wingsL.gameW, gh = wingsL.gameH;
  for (int y = 0; y < CH; y++) {
    const uint16_t *src = wingsFrame + (size_t)y * CW;
    const bool full = y < gy || y >= gy + gh;
    const int spans[2][2] = {{0, full ? CW : gx}, {full ? CW : gx + gw, CW}};
    for (int k = 0; k < 2; k++) {
      const int a = spans[k][0], b = spans[k][1];
      if (b <= a)
        continue;
      if (to565out) {
        memcpy(out565 + (size_t)y * CW + a, src + a, (size_t)(b - a) * sizeof *src);
      } else {
        uint32_t *d = cvs + (size_t)y * CW;
        for (int x = a; x < b; x++)
          d[x] = from565(src[x]);
      }
    }
  }
}

/* The wing part under canvas pixel (x, y): PD_WINGS_HIT_*, -1 none. */
static int wings_hit_at(int x, int y) {
  if (!wingsOn)
    return -1;
  const int s = wingsL.scale, w = wingsL.sideW * s, h = wingsL.sideH * s;
  if (y < wingsL.sideY || y >= wingsL.sideY + h)
    return -1;
  if (x >= wingsL.leftX && x < wingsL.leftX + w)
    return pd_wings_hit(&wingsHitLeft, (x - wingsL.leftX) / s, (y - wingsL.sideY) / s);
  if (x >= wingsL.rightX && x < wingsL.rightX + w)
    return pd_wings_hit(&wingsHitRight, (x - wingsL.rightX) / s, (y - wingsL.sideY) / s);
  return -1;
}

/* The HUD over the game's own picture, a canvas pixel a game pixel: SIZE picks the mini HUD (SMALL, NORMAL) or the full
 * one (LARGE). */
static void draw_hud(void) {
  hudNativeOn = false;
  int gs = game_scale(gameW, gameH);
  int ax = (CW - (int)gameW * gs) / 2, ay = (CH - (int)gameH * gs) / 2, aw = (int)gameW * gs, ah = (int)gameH * gs;
  bool base = false; // a ZOOM step: the HUD keeps the 1x picture's layout, so the frontend's smaller scale leaves it the same
  if (wideReady) { // the wide view (EXPAND, ZOOM OUT) is what is on screen: anchor to it, not to the centred game picture
    const int ws = 1; // wide_window's pixels, as draw_game draws them
    aw = (int)wideW * ws;
    ah = (int)wideH * ws;
    ax = (CW - aw) / 2;
    ay = (CH - ah) / 2;
    base = panelW && want_zoom() > 0 && !companion;
  }
  // SMALL / NORMAL: the mini HUD (a core's canvas is the game's own pixels, shown 3x to 6x); LARGE: the full one.
  hudState.mini = settings.hudSize != PD_HUD_LARGE;
  int scale = canvasScale;
  int w = aw / scale, hh = ah / scale;
  if (base) { // the canvas at 1x, the HUD's layout at every step
    int bw = 0, bh = 0;
    const int kind = want_canvas();
    canvas_for((int)gameW, (int)gameH, kind == CANVAS_MENU ? CANVAS_EXPAND : kind, 0, &bw, &bh);
    if (bw > 0 && bh > 0)
      w = bw, hh = bh;
  }
  if (!hudPixels)
    hudPixels = malloc((size_t)CANVAS_MAX_W * CANVAS_MAX_H * sizeof *hudPixels);
  if (!hudPixels)
    return;
  uint32_t key = hud_key(&game, &snap, &hudState, &settings) ^ (uint32_t)(w * 65599 + hh);
  if (key != hudDrawnKey || w != hudW || hh != hudH) {
    struct pd_canvas hc;
    pd_canvas_init(&hc, w, hh, hudPixels);
    hudShown = hud_draw(&hc, &game, &snap, &hudState, &settings, &hudHits);
    quick_finish(&hc);
    hudDrawnKey = key;
    hudW = w;
    hudH = hh;
  }

  // A host that draws the HUD itself (PD_ENV_SET_HUD: the Linux / Windows host) gets it at the window's corners when the
  // wide view is the screen (EXPAND / ZOOM: the game fills the canvas), whatever the step: SMALL the mini HUD at half a
  // game pixel, NORMAL the mini HUD at a whole one, LARGE the full HUD. (NORMAL used to be SMALL's half size too, so the
  // two looked the same: a Linux report on 1.7.0.) A game with margins round it (the Game Boy games' picture, EXPAND off)
  // keeps the HUD over its own picture, as any other frontend's does, where SMALL and NORMAL are both the mini HUD.
  if (scale == 1 && hudHost && wideReady) {
    hudOx = hudOy = 0;
    hudTW = CW;
    hudTH = CH;
    hudPct = settings.hudSize == PD_HUD_SMALL ? 50 : 100;
    hudScale = 1;
    // A frontend that draws it takes the picture at its own size instead: the same quarters, each drawn once to the
    // window, so SMALL is as sharp at 1x as it is at 2x (the spread below halves it at 1x).
    hudNativeOn = hudShown;
    hudNativePct = hudPct;
    return;
  }
  hudPct = 100;
  hudOx = ax + (aw - w * scale) / 2;
  hudOy = ay + (ah - hh * scale) / 2;
  hudTW = w * scale;
  hudTH = hh * scale;
  hudScale = scale;
  if (hudShown)
    blend_overlay(hudPixels, w, hh, scale, hudOx, hudOy);
}


/* ---- game-code layer: EXPAND (pk_wide), the field read, WILD ENCOUNTERS ---- */


/* The EXPAND window for the canvas and a fw x fh game: the canvas itself, in game pixels (pk_wide's largest view at
 * most), never smaller than the game, even margins. The canvas is the panel over a whole scale (canvas_for), so the
 * frontend shows it back at that scale: 1x the game's own pixels. ZOOM's steps grow this canvas (canvas_for), the game
 * stays 1:1 in it and the frontend scales all of it down (draw_game), which is the map further out. */
static void wide_window(unsigned fw, unsigned fh, unsigned *w, unsigned *h) {
  int width = CW / canvasScale, height = CH / canvasScale;
  unsigned x = (unsigned)width, y = (unsigned)height;
  x = x > PK_WIDE_MAX_VIEW_W ? PK_WIDE_MAX_VIEW_W : x < fw ? fw : x;
  y = y > PK_WIDE_MAX_VIEW_H ? PK_WIDE_MAX_VIEW_H : y < fh ? fh : y;
  *w = x - ((x - fw) & 1);
  *h = y - ((y - fh) & 1);
}

static bool rewinding;   // the frontend is rewinding: the camera stays where the aspect put it (no AUTO ZOOM IN on the odd frames)
/* The window for this frame, in the game frame's pixels (and wideW x wideH set). */
static struct PkWideView wide_rect(unsigned fw, unsigned fh) {
  wide_window(fw, fh, &wideW, &wideH);
  return (struct PkWideView){((int)fw - (int)wideW) / 2, ((int)fh - (int)wideH) / 2, (int)wideW, (int)wideH};
}

#ifdef PD_WIDECHECK
/* EXPAND's ground rule: the rebuilt window's middle (the game's own 240x160) must equal the frame the emulator drew, pixel
 * for pixel. Counted per frame while the scene is the field; a summary at unload (-DPD_WIDECHECK, a test build only). */
static unsigned wcAll, wcField, wcBad, wcWorst;
static int wcFirstFrame = -1, wcFirstX, wcFirstY;
static void wide_check(unsigned fw, unsigned fh, struct PkWideView v) {
  wcAll++;
  if (pk_wide_scene() != PK_WIDE_SCENE_FIELD || pk_wide_fault())
    return;
  wcField++;
  unsigned bad = 0;
  for (unsigned y = 0; y < fh; y++)
    for (unsigned x = 0; x < fw; x++)
      if (wideFrame[(size_t)((int)y - v.y) * wideW + (size_t)((int)x - v.x)] != wideSource[y * fw + x]) {
        if (!bad && wcFirstFrame < 0)
          wcFirstFrame = (int)wcAll, wcFirstX = (int)x, wcFirstY = (int)y;
        bad++;
      }
  if (bad) {
    wcBad++;
    if (bad > wcWorst)
      wcWorst = bad;
  }
}
static void wide_check_report(void) {
  fprintf(stderr, "pokedaisy: widecheck frames %u, field frames %u, frames with a differing middle %u, worst %u px%s\n", wcAll,
          wcField, wcBad, wcWorst, wcFirstFrame < 0 ? "" : " (first: see below)");
  if (wcFirstFrame >= 0)
    fprintf(stderr, "pokedaisy: widecheck first difference: frame %d at (%d,%d)\n", wcFirstFrame, wcFirstX, wcFirstY);
}
#define WIDE_CHECK(fw, fh, v) wide_check((fw), (fh), (v))
#define WIDE_CHECK_REPORT() wide_check_report()
#else
#define WIDE_CHECK(fw, fh, v) ((void)0)
#define WIDE_CHECK_REPORT() ((void)0)
#endif

#ifdef PD_CALLTEST
/* A test build's check of the game-call layer (pk_call): FLY's own first question, asked every 300 frames from the 2500th
 * while the field is free, through the real functions (the game's FlagGet and its Fly set-up); the result codes, towns and,
 * on armGBA, the steps each call took are printed, and the player's last position at unload. The same on both cores, one
 * save: their answers must agree, and the game must go on as before. */
static int ctFrame, ctCalls, ctStage, ctWait, ctMapsec;
static uint32_t ctCallback;
static struct fly_targets ctT;
#ifdef PD_ARMGBA
long pk_call_last_steps(void);
#define CT_STEPS() pk_call_last_steps()
#else
#define CT_STEPS() 0L
#endif
static void call_test(bool busy, bool battle) {
  ctFrame++;
#ifdef PD_CALLTEST_PC
  /* PC anywhere: the game's own PC menu, opened by a script written to EWRAM and run by the game (pc_open). Once, frame 3000. */
  if (flyCfg && ctFrame == 3000) {
    enum item_result r = pc_open(core, game.cfg, romData, romLen, busy, battle);
    fprintf(stderr, "pokedaisy: calltest frame %d pc_open -> %d (%ld steps), busy %d\n", ctFrame, (int)r, CT_STEPS(), busy);
  }
  return;
#endif
  if (!flyCfg || ctFrame < 2500 || ctStage >= 3 || !pk_call_safe(core))
    return;
  if (ctStage == 0 && ctFrame % 300 == 0) {
    snapshot();
    fly_targets(core, flyCfg, romData, romLen, &snap, busy, battle, &ctT);
    ctCalls++;
    fprintf(stderr, "pokedaisy: calltest frame %d busy %d: result %d flyer %d towns %d first %d (last call %ld steps)\n", ctFrame,
            busy, (int)ctT.result, ctT.flyerSlot, ctT.count, ctT.count ? ctT.towns[0] : -1, CT_STEPS());
    if (ctT.result == FLY_OK && ctT.count) {
      ctMapsec = ctT.towns[0];
      ctStage = 1;
    }
  } else if (ctStage == 1 && !busy) { /* FLY's first step: the checks again, then the Fly map closing: controls locked, a fade */
    snapshot();
    enum fly_result r = fly_start(core, flyCfg, romData, romLen, &snap, ctMapsec, &ctT, busy, battle);
    fprintf(stderr, "pokedaisy: calltest frame %d fly_start -> %d (%ld steps), from map %d.%d (%d,%d)\n", ctFrame, (int)r, CT_STEPS(),
            snap.mapGroup, snap.mapNum, snap.x, snap.y);
    ctCallback = fly_main_callback(core, flyCfg);
    ctWait = 0;
    ctStage = r == FLY_OK ? 2 : 3;
  } else if (ctStage == 2 && ++ctWait >= FLY_FADE_FRAMES) { /* the second: the game flies */
    bool ok = fly_finish(core, flyCfg, romData, romLen, ctMapsec, &ctT, fly_main_callback(core, flyCfg) != ctCallback);
    fprintf(stderr, "pokedaisy: calltest frame %d fly_finish -> %d (%ld steps)\n", ctFrame, ok, CT_STEPS());
    ctStage = 3;
  }
}
static void call_test_report(void) {
  snapshot();
  fprintf(stderr, "pokedaisy: calltest calls %d, stage %d, player at map %d.%d (%d,%d)\n", ctCalls, ctStage, snap.mapGroup,
          snap.mapNum, snap.x, snap.y);
}
#define CALL_TEST(busy, battle) call_test((busy), (battle))
#define CALL_TEST_REPORT() call_test_report()
#else
#define CALL_TEST(busy, battle) ((void)0)
#define CALL_TEST_REPORT() ((void)0)
#endif

/* After every game frame: pk_wide's RAM history, and (wideReady) this frame's window. */
static void wide_tick(void) {
  wideReady = false;
  flightFrame = false;
  if (!wideSupported && (!freeFlight || pk_flight_state() == PK_FLIGHT_IDLE))
    return;
  unsigned fw = wideSupported ? (unsigned)pk_wide_frame_w() : 240;
  unsigned fh = wideSupported ? (unsigned)pk_wide_frame_h() : 160;
  PF_T(cv0);
  for (unsigned y = 0; y < fh; y++)
    for (unsigned x = 0; x < fw; x++)
      wideSource[y * fw + x] = to_xbgr(outputBuffer[y * 256 + x]);
  if (freeFlight && pk_flight_state() != PK_FLIGHT_IDLE && fw == 240 && fh == 160) {
    // Its shadow, clouds and bird; with EXPAND drawing its picture next, the clouds go over that (pk_flight_draw_wide).
    pk_flight_draw(wideSource, 240, 160, 240, !(wideSupported && ASPECT() != PD_ASPECT_ORIGINAL));
    for (unsigned y = 0; y < 160; y++)
      row_to565(flightPixels + y * 256, wideSource + y * 240, 240);
    flightFrame = true;
  }
  if (!wideSupported)
    return;
  PF_T(cv1);
  pf_add(PF_CONV, cv1 - cv0);
  if (ASPECT() == PD_ASPECT_ORIGINAL) {
    // Nothing past the picture, but the scene still read (FLY's "on the field"): a one-pixel window.
    static uint32_t px;
    pk_wide_view(core, wideSource, &px, (struct PkWideView){0, 0, 1, 1}, NULL);
    return;
  }
  struct PkWideView v = wide_rect(fw, fh);
  PF_T(vw0);
  pk_wide_view(core, wideSource, wideFrame, v, NULL);
  if (freeFlight)
    pk_flight_draw_wide(wideFrame, v.w, v.h, v.x, v.y); // FREE FLIGHT's clouds over the whole picture
  WIDE_CHECK(fw, fh, v);
  PF_T(vw1);
  pf_add(PF_VIEW, vw1 - vw0);
  wideReady = !pk_wide_fault();
}

/* The canvas for a fw x fh game on the panel: the panel over the game's whole scale, one whole scale less per ZOOM step
 * (and one for a kind that isn't EXPAND), so the frontend shows it at exactly that integer scale. EXPAND's window is the
 * whole canvas. */
static void canvas_for(int fw, int fh, int kind, int extra, int *w, int *h) {
  int s;
  if (kind == CANVAS_MENU) {
    // The companion and its menus: the largest whole scale that still leaves them 320x240, the host menu's rule and
    // about the size Android draws its companion at (a font pixel ~1/240-1/270 of the screen's height). Taking it
    // from the game's scale less one drew a 640x480 screen's companion at 1x, everything half its size.
    s = panelW / 320 < panelH / 240 ? panelW / 320 : panelH / 240;
  } else {
    s = panelW / fw < panelH / fh ? panelW / fw : panelH / fh;
    if (kind != CANVAS_EXPAND && s > 1)
      s--;
    s -= extra; // ZOOM: each step shows one whole game scale more of the map
  }
  if (s < 1)
    s = 1;
  int x = panelW / s, y = panelH / s;
  *w = x < fw ? fw : x > CANVAS_MAX_W ? CANVAS_MAX_W : x;
  *h = y < fh ? fh : y > CANVAS_MAX_H ? CANVAS_MAX_H : y;
}

/* WINGS' layout for this panel and an fw x fh game. A frontend that doesn't say its screen (no pokedaisy_panel) gets it
 * laid out for a 16:9 1280x720 one, scaled by the frontend as it likes. */
static void wings_relayout(int fw, int fh) {
  const int pw = panelW > 0 ? panelW : 1280, ph = panelH > 0 ? panelH : 720;
  if (pw == wingsPw && ph == wingsPh && fw == wingsFw && fh == wingsFh)
    return;
  wingsPw = pw;
  wingsPh = ph;
  wingsFw = fw;
  wingsFh = fh;
  wingsFits = pd_wings_layout(pw, ph, fw, fh, &wingsL);
  wingsDirty = true;
}

static void choose_canvas(void) {
  const char *v = pd_option("pokedaisy_canvas");
  int w = 320, h = 240;
  if (v && sscanf(v, "%dx%d", &w, &h) != 2)
    w = 320, h = 240;
  CWMAX = w < 320 ? 320 : w > CANVAS_MAX_W ? CANVAS_MAX_W : w;
  CHMAX = h < 240 ? 240 : h > CANVAS_MAX_H ? CANVAS_MAX_H : h;
  struct retro_system_av_info av;
  mgba_retro_get_system_av_info(&av);
  baseGW = (int)av.geometry.base_width;
  baseGH = (int)av.geometry.base_height;
  panelW = panelH = 0;
  v = pd_option("pokedaisy_panel");
  if (v && sscanf(v, "%dx%d", &panelW, &panelH) == 2 && panelW > 0 && panelH > 0) {
    canvas_for(baseGW, baseGH, CANVAS_MENU, 0, &menuW, &menuH);
    // The frontend makes its texture max_width x max_height once, so the maximum has to be the widest canvas a ZOOM step
    // asks for (the panel over one game scale), not the companion's: the GB core drew nothing from the second step on.
    const int mw = panelW < baseGW ? baseGW : panelW;
    const int mh = panelH < baseGH ? baseGH : panelH;
    CWMAX = mw > CANVAS_MAX_W ? CANVAS_MAX_W : mw;
    CHMAX = mh > CANVAS_MAX_H ? CANVAS_MAX_H : mh;
  } else {
    panelW = panelH = 0;
    menuW = CWMAX;
    menuH = CHMAX;
  }
  CW = menuW;
  CH = menuH;
  canvasScale = 1;
  if (PD_BE_IS_GBA()) {
    CWMAX = CANVAS_MAX_W;
    CHMAX = CANVAS_MAX_H;
  }
  // WINGS' canvas can be larger than any other (the panel over a smaller whole number): the maximum the frontend is told
  // holds it whether or not WINGS is on, so switching it on never has to remake the frontend's texture.
  wingsPw = -1;
  wings_relayout((int)(gameW ? gameW : (unsigned)baseGW), (int)(gameH ? gameH : (unsigned)baseGH));
  if (wingsFits) {
    CWMAX = CWMAX > wingsL.w ? CWMAX : wingsL.w;
    CHMAX = CHMAX > wingsL.h ? CHMAX : wingsL.h;
  }
}

/* Keep GBA Quick Menu on the selected gameplay canvas. Companion has its own layout. */
/* Whether the companion opens as a window over the game (and its picture's size, compW x compH): a host that shows one,
 * on a window that holds it at 2x or more. Smaller screens keep the companion filling the canvas. */
static bool companion_window(void) {
  compW = compH = 0;
  if (!companionHost || !compPx || !compInner || panelW <= 0 || panelH <= 0)
    return false;
  int w = 0, h = 0;
  if (!pd_companion_size(panelW, panelH, CANVAS_MAX_W, CANVAS_MAX_H, &w, &h))
    return false;
  compW = w;
  compH = h;
  return true;
}

/* cvs, out565 and the quick menu's buffers at n pixels at least (WINGS' canvas outgrows CANVAS_MAX). False when they
 * can't grow: they keep the size they had. */
static bool canvas_reserve(size_t n) {
  if (n <= canvasCap || !cvs) // not made yet: retro_load_game makes them, then reserves the canvas it has
    return true;
  uint32_t *c = realloc(cvs, n * sizeof *cvs);
  if (!c)
    return false;
  cvs = c;
  uint16_t *o = realloc(out565, n * sizeof *out565);
  if (!o)
    return false;
  out565 = o;
  if (ovPixels) {
    uint32_t *p = realloc(ovPixels, n * sizeof *ovPixels);
    if (!p)
      return false;
    ovPixels = p;
  }
  if (ovScratch) {
    uint32_t *p = realloc(ovScratch, n * sizeof *ovScratch);
    if (!p)
      return false;
    ovScratch = p;
  }
  canvasCap = n;
  pd_canvas_init(&canvas, CW, CH, cvs);
  return true;
}

/* Whether WINGS draws this frame: chosen (HUD on, LAYOUT WINGS), a layout that fits, a game the companion reads, and the
 * game's picture on the canvas (not the companion filling it, nor a Game Boy game's quick menu, which takes the canvas). */
static void wings_sync(void) {
  wingsOn = wingsFits && settings.hud && settings.hudLayout == PD_HUD_WINGS && game.cfg &&
            !(companion && !companion_window()) && !(quickOpen && !PD_BE_IS_GBA());
}

static int want_canvas(void) {
  if ((companion && !companion_window()) || (quickOpen && !PD_BE_IS_GBA()))
    return CANVAS_MENU;
  if (ASPECT() == PD_ASPECT_ORIGINAL)
    return PD_BE_IS_GBA() ? CANVAS_EXPAND : CANVAS_ZOOM;
  return CANVAS_EXPAND; // the ZOOM step is the canvas's size (want_zoom)
}

/* ZOOM's steps for this game and panel (the companion's SETTINGS > SCREEN > ZOOM list): the canvas one whole game scale
 * further out each, up to the panel's whole scale and the largest canvas the core holds. 0 is 1x (EXPAND as it was). */
#define ZOOM_STEPS_MAX 6
static char zoomText[ZOOM_STEPS_MAX][8];
static const char *zoomTextPtr[ZOOM_STEPS_MAX];
static int zoomStepCount;
static int zoom_canvas(int fw, int fh, int level, int *w, int *h) {
  if (!panelW || fw <= 0 || fh <= 0)
    return 0;
  int s = panelW / fw < panelH / fh ? panelW / fw : panelH / fh;
  s -= level;
  if (s < 1)
    return 0;
  int x = panelW / s, y = panelH / s;
  if (x > CANVAS_MAX_W || y > CANVAS_MAX_H || x < fw || y < fh)
    return 0;
  *w = x, *h = y;
  return 1;
}
/* How much more of the map a step shows, as the app's list says it ("1x", "1.4x"): the canvas's width over 1x's. */
static int zoom_steps(void) {
  int fw = (int)(gameW ? gameW : (unsigned)baseGW), fh = (int)(gameH ? gameH : (unsigned)baseGH);
  int base = 0, n = 0;
  for (int i = 0; i < ZOOM_STEPS_MAX; i++) {
    int w = 0, h = 0;
    if (!zoom_canvas(fw, fh, i, &w, &h))
      break;
    if (!i)
      base = w;
    int tenths = base > 0 ? (w * 10 + base / 2) / base : 10;
    if (tenths < 10)
      tenths = 10;
    if (tenths % 10)
      snprintf(zoomText[i], sizeof zoomText[i], "%d.%dx", tenths / 10, tenths % 10);
    else
      snprintf(zoomText[i], sizeof zoomText[i], "%dx", tenths / 10);
    zoomTextPtr[i] = zoomText[i];
    n++;
  }
  zoomStepCount = n;
  return n;
}
/* AUTO ZOOM IN's per-screen choice for this frame (enum pd_auto_zoom_scene), -1 where nothing decides: the field
 * keeps the player's step, and a fade or a picture over the field holds whatever the camera was doing. A battle's
 * own text and level-ups are the battle; a battle's party / bag screens are menus. */
static int zoom_scene_policy(void) {
  if (ASPECT() == PD_ASPECT_ORIGINAL || !wideSupported)
    return PD_AUTO_ZOOM_1X;
  const int scene = pk_wide_scene();
  if (scene == PK_WIDE_SCENE_FIELD || scene == PK_WIDE_SCENE_FADE || scene == PK_WIDE_SCENE_OVERLAY)
    return -1;
  if (pk_wide_in_menu())
    return settings.autoZoomMenu;
  if (pk_wide_in_battle() || scene == PK_WIDE_SCENE_BATTLE_START)
    return settings.autoZoomBattle;
  if (scene == PK_WIDE_SCENE_TEXT)
    return settings.autoZoomText;
  return settings.autoZoomOther;
}
/* ORIGINAL for this screen: the game's own frame (240x160) with no wide margins, its own whole-scale picture. */
static bool want_original(void) {
  return ASPECT() != PD_ASPECT_ORIGINAL && wideSupported &&
         zoom_scene_policy() == PD_AUTO_ZOOM_ORIGINAL;
}
static int want_zoom(void) {
  if (ASPECT() == PD_ASPECT_ORIGINAL || !wideSupported)
    return 0;
  int level = settings.zoom + (settings.aspect == PD_ASPECT_ZOOM_OUT ? 1 : 0); // a file from before the list: its one step
  const int policy = zoom_scene_policy();
  // 1x pulls in, ORIGINAL shows the game's own frame (canvas_update), KEEP leaves the player's step, -1 decides nothing.
  if (!rewinding && (policy == PD_AUTO_ZOOM_1X || policy == PD_AUTO_ZOOM_ORIGINAL))
    level = 0;
  int n = zoom_steps();
  if (level >= n)
    level = n > 0 ? n - 1 : 0;
  return level < 0 ? 0 : level;
}
/* Tell the companion's SETTINGS the steps (pd_host_info): no row for a game that can't EXPAND, or a panel with only 1x. */
static void zoom_host_update(void) {
  zoom_steps();
  host.zoomCount = zoomStepCount;
  host.zoomLabels = zoomStepCount > 0 ? zoomTextPtr : NULL;
}

/* Follow the aspect: when the wanted canvas differs, resize it and tell the frontend (it rescales to the new whole factor). */
static bool canvas_reserve(size_t n);
static void wings_sync(void);
static void canvas_update(bool notify) {
  int w = menuW, h = menuH, scale = 1;
  unsigned fw = gameW ? gameW : (unsigned)baseGW, fh = gameH ? gameH : (unsigned)baseGH;
  wings_relayout((int)fw, (int)fh);
  wings_sync();
  // A GBA game on ORIGINAL, or a screen whose AUTO ZOOM IN row says NO EXPAND: the game's own frame, no wide margins.
  // A Game Boy game on ORIGINAL keeps the panel's canvas (its Quick Menu is drawn there, never doubled), and takes its
  // bare frame for NO EXPAND only while the Quick Menu is shut.
  const bool bare = PD_BE_IS_GBA() ? ASPECT() == PD_ASPECT_ORIGINAL || want_original() : want_original() && !quickOpen;
  if (wingsOn) {
    w = wingsL.w;
    h = wingsL.h;
  } else if (!companion && bare && fw && fh) {
    w = (int)fw;
    h = (int)fh;
  } else if (panelW) {
    const int kind = want_canvas();
    canvas_for((int)fw, (int)fh, kind, kind == CANVAS_MENU ? 0 : want_zoom(), &w, &h);
  }
  // While the Quick Menu is open, double the game pixels exactly so menu text and icons
  // draw at output resolution. Gameplay stays at 1x: a doubled canvas costs every frame
  // four times the pixels (Brick: 4.5 -> 7.1 ms per shown frame).
  // Unless the frontend could then show it only smaller: a doubled canvas is shown at half the game's scale, so on a panel
  // where that scale is odd (5x on 1280x960) its whole scale fell to 2x and the picture shrank while the menu was open.
  bool shrinks = false;
  if (panelW && w > 0 && h > 0) {
    int s1 = panelW / w < panelH / h ? panelW / w : panelH / h;
    int s2 = panelW / (2 * w) < panelH / (2 * h) ? panelW / (2 * w) : panelH / (2 * h);
    shrinks = 2 * s2 < s1;
  }
  if (PD_BE_IS_GBA() && !companion && quickOpen && !shrinks && !wingsOn && (w < 320 || h < 240) && w <= CWMAX / 2 && h <= CHMAX / 2) {
    scale = 2;
    w *= scale;
    h *= scale;
  }
  if (w == CW && h == CH && scale == canvasScale)
    return;
  if (!canvas_reserve((size_t)w * h)) { // no memory for WINGS' canvas: the normal HUD instead
    wingsFits = wingsOn = false;
    canvas_update(notify);
    return;
  }
  CW = w;
  CH = h;
  wingsDirty = true;
  canvasScale = scale;
  haveGameFrame = false;
  if (cvs)
    pd_canvas_init(&canvas, CW, CH, cvs);
  hudDrawnKey = 0;
  if (notify && realEnv) {
    struct retro_game_geometry g = {(unsigned)CW, (unsigned)CH, (unsigned)CWMAX, (unsigned)CHMAX, (float)CW / (float)CH};
    realEnv(RETRO_ENVIRONMENT_SET_GEOMETRY, &g);
  }
}

/* The frontend's ASPECT row (pokedaisy_aspect), for a host that can draw past the game's edges: auto leaves the core's
 * own ASPECT setting be. A change resizes the canvas at once and tells the frontend (it presents the new geometry). */
static void apply_aspect_option(void) {
  const char *a = pd_option("pokedaisy_aspect");
  if (!a || !strcmp(a, "auto"))
    return;
  int aspect = settings.aspect, zoom = settings.zoom;
  if (!strcmp(a, "expand"))
    settings.aspect = PD_ASPECT_EXPAND;
  else if (!strcmp(a, "zoom")) {
    settings.aspect = PD_ASPECT_EXPAND;
    settings.zoom = 1;
  }
  else if (!strcmp(a, "original"))
    settings.aspect = PD_ASPECT_ORIGINAL;
  if ((settings.aspect != aspect || settings.zoom != zoom) && CW > 0)
    canvas_update(true);
}
static void apply_panel_option(void) {
  const char *v = pd_option("pokedaisy_panel");
  int w = 0, h = 0;
  if (!v || sscanf(v, "%dx%d", &w, &h) != 2 || w <= 0 || h <= 0)
    w = h = 0;
  if (w == panelW && h == panelH)
    return;
  // The frontend's window changed (resized, fullscreen): the canvas has to follow it, or the picture keeps the
  // letterbox it was laid out for. A larger maximum needs the frontend's texture remade (SET_SYSTEM_AV_INFO):
  // SET_GEOMETRY may only change the base size.
  const int oldMaxW = CWMAX, oldMaxH = CHMAX;
  choose_canvas();
  canvas_update(false);
  if (!realEnv)
    return;
  if (CWMAX > oldMaxW || CHMAX > oldMaxH) {
    struct retro_system_av_info av;
    retro_get_system_av_info(&av);
    realEnv(RETRO_ENVIRONMENT_SET_SYSTEM_AV_INFO, &av);
  } else {
    struct retro_game_geometry g = {(unsigned)CW, (unsigned)CH, (unsigned)CWMAX, (unsigned)CHMAX, (float)CW / (float)CH};
    realEnv(RETRO_ENVIRONMENT_SET_GEOMETRY, &g);
  }
}

/* ZOOM's next step, from the web page's ZOOM button or a controller's R3: one whole scale further out, then back to
 * 1x. The companion's own EXPAND / ZOOM rows change the same setting. */
static void zoom_cycle(void) {
  if (!wideSupported)
    return;
  const int oldAspect = settings.aspect;
  settings.aspect = PD_ASPECT_EXPAND;
  const int n = zoom_steps();
  if (n < 1) {
    settings.aspect = oldAspect;
    return;
  }
  int z = settings.zoom;
  if (z < 0 || z >= n)
    z = 0;
  settings.zoom = (z + 1) % n;
  pd_settings_save(&settings, settingsPath);
  canvas_update(true);
}

/* ---- entry points ---- */
RETRO_API void retro_set_environment(retro_environment_t e) {
  realEnv = e;
  mgba_retro_set_environment(env_wrap);
}
/* What the capture of mGBA's own video call records: the size; the pixels stay in outputBuffer. */
static void capture_video(const void *d, unsigned w, unsigned h, size_t pitch) {
  /* A frame the capture can't hold (armGBA's larger LCD / link pictures) keeps the last one: the drawing reads
   * outputBuffer at gameW x gameH. */
  if (!PD_BE_CAPTURE(d, w, h, pitch))
    return;
  gameW = w;
  gameH = h;
}
RETRO_API void retro_set_video_refresh(retro_video_refresh_t v) {
  realVideo = v;
  mgba_retro_set_video_refresh(capture_video);
}
RETRO_API void retro_set_input_state(retro_input_state_t i) {
  realInput = i;
  mgba_retro_set_input_state(masked_input);
}
/* FF MUSIC OFF: the game's sound goes on as silence while fast-forward runs (the 3DS mutes it the same way), so the
 * frontend keeps its pace; SPED-UP passes it on. Every frontend, the SDL hosts included: the setting was only kept and
 * shown (Discord, 1.7.1-beta.3: on PortMaster every FF MUSIC choice played the sound sped up). */
static retro_audio_sample_batch_t realAudio;
static bool audioQuiet;
/* Fast-forward as the frontend runs it: the companion's FF row and chip show it (held or toggled). */
static bool ffShown;
static size_t quiet_audio(const int16_t *d, size_t frames) {
  if (!realAudio)
    return frames;
  if (!audioQuiet)
    return realAudio(d, frames);
  static const int16_t zeros[2 * 1024];
  for (size_t done = 0; done < frames;) {
    size_t n = frames - done > 1024 ? 1024 : frames - done;
    realAudio(zeros, n);
    done += n;
  }
  return frames;
}
RETRO_API void retro_set_audio_sample_batch(retro_audio_sample_batch_t a) {
  realAudio = a;
  mgba_retro_set_audio_sample_batch(quiet_audio);
}
RETRO_API void retro_get_system_info(struct retro_system_info *info) {
  mgba_retro_get_system_info(info);
  info->library_name = "PokeDaisy";
  info->library_version = PD_DESKTOP_VERSION;
#ifdef PD_ARMGBA
  info->valid_extensions = "gba|bin"; // armGBA's Game Boy side (Gambatte) isn't in this core
#endif
}
/* Linked games (a subsystem): the companion follows one game, loaded by retro_load_game. */
RETRO_API bool retro_load_game_special(unsigned type, const struct retro_game_info *info, size_t n) {
  (void)type;
  (void)info;
  (void)n;
  return false;
}
RETRO_API void retro_get_system_av_info(struct retro_system_av_info *info) {
  mgba_retro_get_system_av_info(info);
  info->geometry.base_width = (unsigned)CW;
  info->geometry.base_height = (unsigned)CH;
  info->geometry.max_width = (unsigned)CWMAX;
  info->geometry.max_height = (unsigned)CHMAX;
  info->geometry.aspect_ratio = (float)CW / (float)CH;
}

RETRO_API bool retro_load_game(const struct retro_game_info *g) {
  /* LANGUAGE's AUTO with no game language the menus have: the frontend's. */
  unsigned lang = RETRO_LANGUAGE_ENGLISH;
  if (realEnv && realEnv(RETRO_ENVIRONMENT_GET_LANGUAGE, &lang))
    pd_tr_set_system(lang == RETRO_LANGUAGE_FRENCH ? PD_LANG_FR : lang == RETRO_LANGUAGE_GERMAN ? PD_LANG_DE :
                     lang == RETRO_LANGUAGE_ITALIAN ? PD_LANG_IT : lang == RETRO_LANGUAGE_SPANISH ? PD_LANG_ES :
                     lang == RETRO_LANGUAGE_PORTUGUESE_BRAZIL ? PD_LANG_BR :
                     lang == RETRO_LANGUAGE_PORTUGUESE_PORTUGAL ? PD_LANG_PT : PD_LANG_EN);
  /* No game: armGBA offers "Start Core" (SET_SUPPORT_NO_GAME), but the companion needs one (PD_BE_AFTER_LOAD reads it). */
  if (!g || !mgba_retro_load_game(g))
    return false;
  snprintf(pdGamePath, sizeof pdGamePath, "%s", g->path ? g->path : "");
  PD_BE_AFTER_LOAD(g);
  choose_canvas();
  read_options();
  {
    // Only a host that says it draws them (PD_ENV_PROBE): a frontend answering every private command true kept nothing.
    struct pd_hud probe;
    memset(&probe, 0, sizeof probe);
    probe.active = PD_ENV_PROBE;
    hudHost = realEnv && realEnv(PD_ENV_SET_HUD, &probe) && probe.active == 1;
    struct pd_companion ask;
    memset(&ask, 0, sizeof ask);
    ask.active = PD_ENV_PROBE;
    companionHost = realEnv && realEnv(PD_ENV_SET_COMPANION, &ask) && ask.active == 1;
    if (companionHost && !compPx) {
      compPx = calloc((size_t)CANVAS_MAX_W * CANVAS_MAX_H, sizeof *compPx);
      compInner = calloc((size_t)CANVAS_MAX_W * CANVAS_MAX_H, sizeof *compInner);
    }
    compTouchWas = compDimHeld = false;
  }
  {
    struct retro_audio_buffer_status_callback abc = {audio_status_both};
    realEnv(RETRO_ENVIRONMENT_SET_AUDIO_BUFFER_STATUS_CALLBACK, &abc);
  }
  frameLate = false;
  quickFf = false;
  pdHost = realEnv && realEnv(PD_ENV_SET_FAST_FORWARD, &quickFf);
  // At the largest canvas the core ever lays out, not this panel's: the panel (and with it CWMAX) can change mid-game.
  // WINGS' larger canvas grows them (canvas_reserve).
  canvasCap = (size_t)CANVAS_MAX_W * CANVAS_MAX_H;
  cvs = calloc(canvasCap, sizeof *cvs);
  out565 = calloc(canvasCap, sizeof *out565);
  if (!cvs || !out565 || !canvas_reserve((size_t)CW * CH))
    return false;
  pd_canvas_init(&canvas, CW, CH, cvs);
  uint32_t crc = 0;
  PD_BE_CRC32(&crc);
  romCrc = crc;
  const unsigned char *rom = PD_BE_ROM();
  size_t len = PD_BE_ROM_LEN();
  pd_game_detect(&game, rom, len);
  game.rom = rom;
  game.romSize = len;
  pd_game_identify(&game);
  fprintf(stderr, "pokedaisy: %s, sha1 %s%s%s\n", game.title ? game.title : "?", game.sha1[0] ? game.sha1 : "-",
          game.unsupported ? " - " : "", game.unsupported ? game.unsupported : "");
  if (PD_BE_IS_GBA())
    pd_romart_scan(&game);
  const char *dir = NULL;
  if (realEnv(RETRO_ENVIRONMENT_GET_SAVE_DIRECTORY, &dir) && dir && *dir) {
    snprintf(pdDir, sizeof pdDir, "%s/pokedaisy", dir);
    pd_mkdir(pdDir);
    snprintf(settingsPath, sizeof settingsPath, "%s/settings.ini", pdDir);
    snprintf(pdStateRoot, sizeof pdStateRoot, "%s", dir);
    char *slash = strrchr(pdStateRoot, '/');
    char *backslash = strrchr(pdStateRoot, '\\');
    if (backslash && (!slash || backslash > slash))
      slash = backslash;
    if (slash)
      *slash = 0;
    else
      snprintf(pdStateRoot, sizeof pdStateRoot, ".");
  } else {
    *pdDir = 0;
    snprintf(settingsPath, sizeof settingsPath, "pokedaisy-settings.ini");
    snprintf(pdStateRoot, sizeof pdStateRoot, ".");
  }
  pd_settings_load(&settings, settingsPath);
  // ZOOM OUT became EXPAND's first ZOOM step. Every other file keeps its own ASPECT (ORIGINAL by default).
  if (settings.aspect == PD_ASPECT_ZOOM_OUT) {
    settings.aspect = PD_ASPECT_EXPAND;
    if (settings.zoom < 1)
      settings.zoom = 1;
  }
  // The app's RETRO look (SUMMARY MINT in PokeDaisy's blues) on the desktop: the 3DS keeps the OPTION windows.
  pd_style_enable(true);
  pd_whole_scale_art = true; // the party's backdrop and the region map at whole scales: even pixels
  pd_look_apply(&game, &settings); // DARK MODE (pd_game_detect applied the game's windows with no settings)
  autoRunFlip = 0;
  read_options(); // the frontend's ASPECT, over the file's own
  // A resident frontend loads the core again in the same process: nothing of the last game may survive.
  memset(&snap, 0, sizeof snap);
  memset(&hudState, 0, sizeof hudState);
  hudState.wild = hudState.focus = -1;
  memset(&hudHits, 0, sizeof hudHits);
  haveGameFrame = repeatedFrame = false;
  canDupe = false;
  realEnv(RETRO_ENVIRONMENT_GET_CAN_DUPE, &canDupe);
  hudDrawnKey = 0;
  hudW = hudH = 0;
  hudShown = hudFocus = false;
  hudFieldFrames = 0;
  messageFrames = 0;
  frames = 0;
  gameKeys = 0;
  gameKeyFrames = 0;
  prevHeld = held = pressedKeys = 0;
  memset(heldFrames, 0, sizeof heldFrames);
  gameW = gameH = 0;
  quickSel = 0;
  wideSupported = pk_wide_configure(crc) != 0;   // Polished Crystal 3.2.3 too (pk_wide_gb.c, by its CRC)
  wideReady = false;
  quickOpen = flyList = repelList = false; // before the canvas: an open menu doubles it (canvas_update)
  canvas_update(false);
  fieldKnown = PD_BE_IS_GBA() && pk_field_configure(crc);
  wildSwitch = fieldKnown ? pk_wild_switch_find(rom, len) : 0;
  if (wildSwitch)
    pk_field_wild(wildSwitch, settings.wildOff);
  pk_rest_reset();
  fieldFlags = 0;
  romData = rom;
  romLen = len;
  bool gba = PD_BE_IS_GBA();
  // REUSABLE TMS / INSTANT TEXT / LOW HP BEEP / FIELD POISON: found in this game's own code (the app's ReusableTms.kt,
  // InstantText.kt and QuietPatches.kt) before anything writes to it, then written in as the settings say. A Game Boy
  // game has none.
  tmsCount = textCount = beepCount = poisonCount = 0;
  hmCount = 0;
  expShareOk = false;
  memset(&expShare, 0, sizeof expShare);
  if (gba) {
    tmsCount = pd_reusable_tm_find(rom, len, tmsWrites);
    textCount = pd_instant_text_find(rom, len, textWrites);
    beepCount = pd_low_hp_beep_find(rom, len, beepWrites);
    poisonCount = pd_field_poison_find(rom, len, poisonWrites);
    hmCount = pd_qol_no_hms_find(rom, len, hmWrites, PD_HM_WRITES_MAX);
    expShareOk = pd_qol_exp_find(rom, len, &expShare);
  }
  rom_options_apply();
  flyCfg = game.cfg && gba && fly_supported(game.cfg, rom, len) ? game.cfg : NULL;
  flashCfg = game.cfg && gba && flash_supported(game.cfg, rom, len) ? game.cfg : NULL;
  flashAsk = 0;
  freeFlight = takeOff = flightFrame = false;
  flightWords = NULL;
  scenicAsk = 0;
  pk_flight_set_call(pk_call);
  pk_flight_configure(NULL, 0);
  const struct pd_flight_area_cfg *areaCfg = NULL;
  for (size_t i = 0; flyCfg && i < sizeof flight_profiles / sizeof flight_profiles[0]; i++) {
    if (!strcmp(game.sha1, flight_profiles[i].sha1)) {
      flightWords = flight_profiles[i].words;
      flight_configure_words();
      areaCfg = &flight_profiles[i].area;
      freeFlight = true;
      break;
    }
  }
  // FLIGHT AREA: the save's seen maps beside settings.ini (the app's FlightArea.Keeper), the first sync seeding them.
  pd_flight_area_begin(areaCfg, rom, len, crc, *pdDir ? pdDir : NULL);
  areaToldAt = -100000;
  itemsOk = game.cfg && gba && field_items_supported(game.cfg, rom, len);
  pcOk = itemsOk && pc_supported(game.cfg, rom, len);
  bikeOk = itemsOk && bike_supported(game.cfg);
  // BOXES: the storage the reader knows, and WITHDRAW / DEPOSIT / SWAP where the PC's own functions are the game's.
  // pd_items_setup learns the party functions those moves use (the 3DS host's pd_items_setup + pd_box_moves_ok).
  boxAsk = 0;
  memset(&boxes, 0, sizeof boxes);
  if (itemsOk)
    pd_items_setup(game.cfg, rom, len);
  boxesOk = game.cfg && pd_boxes_supported(&game);
  boxMovesOk = boxesOk && itemsOk && pd_box_moves_ok(game.cfg, game.entry ? game.entry->boxSwap : NULL, rom, len);
  gbf = !gba && game.cfg ? gb_field_find(rom, len) : NULL;
  polishedActions = !gba && game.cfg && polished_field_supported(game.sha1);
  shortcutBlocked = 0;
  shortcutExclusive = false;
  gbTake = 0;
  gbWildHeld = gbf != NULL; // a resume state taken while OFF carries the held rates: put back once when ON
  quickOpen = flyList = repelList = false;
  flyAsk = flyStage = 0;
  job = JOB_NONE;
  quick_set_grid(settings.quickGrid);
  if (!ovPixels)
    ovPixels = calloc(canvasCap, sizeof *ovPixels); // as large as the canvas grew (canvas_reserve: WINGS)
  if (!ovScratch)
    ovScratch = calloc(canvasCap, sizeof *ovScratch);
  pd_ui_init(&ui, &settings);
  ui.boxes = boxesOk ? &boxes : NULL;
  ui.boxMoves = boxMovesOk;
  ui.boxMoveTo = box_move_to;
  ui.boxMoveToCtx = core;
  ui.boxSummary = ui.boxSlot = -1;
  ui.handheldDex = ui.handheldParty = ui.guideController = ui.shoulderTabs = true;
  ui.hudWingsOffered = true; // HUD > LAYOUT's WINGS: this core draws it (pd_wings.h)
  if (polishedActions) {
    pd_binput_init(&polishedInput, &game, pd_lr_read_memory, NULL, core);
    ui.battleInput = &polishedInput;
  }
  memset(&host, 0, sizeof host);
  host.batteryPct = -1; // a desktop machine's battery isn't the game's: no 0% tag in HOME or SETTINGS
  achievements_sync();
  ra_popups_sync();
  cheats_load(); // after the memset: hasCheats is the host's, for the CHEATS row
  cheatsWereOn = settings.cheats;
  cheats_apply();
  host.hideScreenMode = true;
  host.hasQuickMenu = true;
  host.hasButtonRows = true;
  host.frontendOwnsPlayback = true;
  host.noHmsSupported = hmCount > 0;
  host.expShareSupported = expShareOk;
  host.turboASupported = host.turboBSupported = true;
  // The Game Boy games get the HUD where the field scene is known (English Yellow, Crystal: pk_wide_gb), as in the app.
  host.hasHud = PD_BE_IS_GBA() || wideSupported;
  host.hasExpand = true;
  host.hasZoomScenes = wideSupported; // AUTO ZOOM IN's per-screen rows (GBA and Game Boy)
  host.fieldSupported = fieldKnown; // AUTO-RUN and RUN INDOORS (the field read tells walking from scripts, battles and bikes)
  host.wildSupported = wildSwitch || gbf || polishedActions; // WILD ENCOUNTERS, as the quick menu's WILD
  host.hasCoreRows = true; // AUTO-RUN, RUN INDOORS, the game patches, the battle rows, DARK MODE, RESET SETTINGS
  host.hasFontType = true; // FONT TYPE, by DARK MODE
  // The new GAMEPLAY rows and SHINY ALERT's count load after the memset above (anything set before it would be wiped).
  host.repelRefillSupported = itemsOk;
  host.lowHpBeepSupported = beepCount > 0;
  host.fieldPoisonSupported = poisonCount > 0;
  host.shinyAlertSupported = PD_BE_IS_GBA() && pd_shiny_supported(&game);
  refillKind = refillPrevSteps = 0;
  shiny_hunt_setup();
  // The app's SETTINGS page, groups and all, where the host answers our playback env (the SDL frontends do: they own
  // the audio device, the frame loop and rewind). A launcher that owns them keeps the short list.
  playbackHost = realEnv && realEnv(PD_ENV_SET_PLAYBACK, NULL);
  host.fullSettings = playbackHost;
  if (playbackHost) { // the host's own values: the companion's rows start on what host.ini says
    struct pd_playback p;
    if (realEnv(PD_ENV_GET_PLAYBACK, &p)) {
      settings.gameVolume = p.volume < 0 ? 0 : p.volume > 100 ? 100 : p.volume;
      settings.gameMuted = p.muted != 0;
      if (p.ffSpeed == 0 || (p.ffSpeed >= 2 && p.ffSpeed <= 10)) settings.ffSpeed = p.ffSpeed;
      settings.rewind = p.rewind != 0;
    }
  }
  app_prefs_sync();
  appPrefsSupported = host.hasAppPrefs;
  host.hasLinks = realEnv && realEnv(PD_ENV_OPEN_URL, NULL); // a capability probe, no link
  host.tmsSupported = tmsCount ? 1 : 0; // REUSABLE TMS: the finder knows this game's code
  host.textSupported = textCount > 0;   // INSTANT TEXT
  host.hasFlightArea = freeFlight;
  host.flightSupported = freeFlight; // FLY STYLE / FLIGHT AREA / FLY ON (SCENIC needs scenic_ok, else classic)
  host.itemCanUse = polishedActions ? polished_potion : NULL;
  host.expandGame = wideSupported;
  // STATES: ten slots in the host's states folder, slot 0 the same file its SAVE / LOAD hotkeys write.
  host.hasStates = pdHost;
  host.slotSelected = stateSlot = 0;
  stateUndoSave = stateUndoLoad = false;
  stateUndoSlot = -1;
  stateTabWas = false;
  if (pdHost)
    state_refresh();
  host.count = 1;
  host.labels[0] = "HOST";
  snprintf(host.values[0], 40, "PokeDaisy core");
  host.version = PD_DESKTOP_VERSION;
  focusId = -1;
  focus_new_screen();
  companion = hudFocus = false;
  nuz_load();
  tradeEvoOk = trade_evo_check();
  host.tradeEvoSupported = tradeEvoOk;
  memset(host.evolveTo, 0, sizeof(host.evolveTo));
  companionClosing = false;
  haveGame = true;
  return true;
}

/** After a state load or a reset the game is another one: nothing the layer had started may finish in it (a FLY's warp,
 * the bike's registered item put back, a Game Boy action withdrawn), and EXPAND's RAM history is from before the jump. */
static void layer_jump(void) {
  takeOff = flightFrame = false;
  scenicAsk = 0;
  pk_flight_reset();
  pd_flight_area_resend(); // the loaded game may be another save: checked and sent again at the next sync
  if (wideSupported)
    pk_wide_jump(core, wideSource); // the loaded RAM is the next frame's history: the map past the edges at once
  else
    pk_wide_reset();
  haveGameFrame = repeatedFrame = false;
  wideReady = false;
  snap.valid = false;
  nuz_jump();
  memset(host.evolveTo, 0, sizeof(host.evolveTo));
  job = JOB_NONE;
  boxAsk = 0; // a PC move picked before the jump is not the loaded game's
  flyAsk = flyStage = 0;
  gbTake = 0;
  gameKeyFrames = 0;
  shortcutExclusive = false;
  shortcutBlocked = polishedActions ? held : 0;
  if (polishedActions) {
    pd_binput_init(&polishedInput, &game, pd_lr_read_memory, NULL, core);
    ui.battleChoosingMove = ui.battleChoosingMon = false;
  }
  gbWildHeld = gbf != NULL; // a state taken while OFF carries the held rates: put back once when ON
}

RETRO_API bool retro_unserialize(const void *d, size_t n) {
#ifdef PD_ARMGBA
  /* armGBA's state is the whole console, the cartridge's save memory with it, and its unserialize puts that back ("A
   * loaded state has every console's save as it was"): a frontend that writes the save file afterwards would take the
   * player's in-game save back to the state's. The save stays the cartridge's here, as in the mGBA core (states load
   * with SAVESTATE_RTC only) and the DS core (load_state_keeping_save): a state load or a rewind step never touches it. */
  static uint8_t keep[0x20000]; /* the largest GBA save, 1 Mbit flash */
  uint8_t *save = retro_get_memory_data(RETRO_MEMORY_SAVE_RAM);
  size_t saveSize = retro_get_memory_size(RETRO_MEMORY_SAVE_RAM);
  bool kept = save && saveSize && saveSize <= sizeof keep;
  if (kept)
    memcpy(keep, save, saveSize);
#endif
  bool r = mgba_retro_unserialize(d, n);
#ifdef PD_ARMGBA
  if (r && kept) {
    uint8_t *now = retro_get_memory_data(RETRO_MEMORY_SAVE_RAM);
    if (now && retro_get_memory_size(RETRO_MEMORY_SAVE_RAM) == saveSize)
      memcpy(now, keep, saveSize);
  }
#endif
  if (r && haveGame)
    layer_jump();
  return r;
}

RETRO_API void retro_reset(void) {
  mgba_retro_reset();
  if (haveGame && core) {
    cheats_clear();
    cheats_apply();
    cheatsWereOn = settings.cheats;
  }
  if (haveGame)
    layer_jump();
}

RETRO_API void retro_unload_game(void) {
  pk_flight_configure(NULL, 0);
  pd_flight_area_end();
  pk_flight_set_area(NULL, 0);
  freeFlight = takeOff = flightFrame = false;
  pk_wide_configure(0);
  WIDE_CHECK_REPORT();
  CALL_TEST_REPORT();
  wideSupported = wideReady = false;
  quickOpen = flyList = repelList = false;
  if (core)
    cheats_clear();
  hasCheatFile = cheatsWereOn = false;
  host.hasCheats = false;
  companionClosing = false;
  PD_BE_BEFORE_UNLOAD();
  if (hudHost && realEnv) { // the picture goes with hudPixels
    struct pd_hud off;
    memset(&off, 0, sizeof off);
    realEnv(PD_ENV_SET_HUD, &off);
    hudHost = false;
  }
  mgba_retro_unload_game();
  free(cvs);
  free(webPixels);
  webPixels = NULL;
  webW = webH = 0;
  webWasDown = false;
  free(out565);
  free(hudPixels);
  free(ovPixels);
  free(ovScratch);
  ovPixels = ovScratch = NULL;
  if (companionHost && realEnv) {
    struct pd_companion off;
    memset(&off, 0, sizeof off);
    realEnv(PD_ENV_SET_COMPANION, &off);
  }
  companionHost = false;
  free(compPx);
  free(compInner);
  compPx = compInner = NULL;
  cvs = NULL;
  out565 = NULL;
  canvasCap = (size_t)CANVAS_MAX_W * CANVAS_MAX_H;
  free(wingsFrame);
  free(wingPic);
  wingsFrame = NULL;
  wingPic = NULL;
  wingsFrameCap = wingPicCap = 0;
  wingsOn = wingsFits = false;
  wingsPw = -1;
  wingsCloseArmed = 0;
  hudPixels = NULL;
  nuzSupported = nuzOn = false;
  nuzPath[0] = 0;
  host.nuzlockeSupported = host.nuzlockeOn = false;
  host.nuzRun = NULL;
  host.achievements = NULL;
  achievementData.available = 0;
  tradeEvoOk = false;
  host.tradeEvoSupported = false;
  memset(host.evolveTo, 0, sizeof(host.evolveTo));
  haveGame = false;
}

/* The HUD's cursor goes onto it: the lead's slot where the party shows, else the first target. */
static void hud_focus_start(void) {
  hudFocus = true;
  hudState.focus = hud_first(&hudHits);
}

/* What a HUD part does when pressed (the HUD cursor's A, or a tap): its companion tab, or the game's PC. */
static void hud_press(int id) {
  if (id >= HUD_SLOT && id < HUD_SLOT + PD_PARTY_SIZE) {
    ui.tab = PD_TAB_PARTY;
    ui.summarySlot = id - HUD_SLOT;
    ui.summaryLearnRow = 0;
    ui.summaryLearn = ui.summaryInfo = ui.summaryStats = false;
  } else if (id == HUD_MAP || id == HUD_MAP_BUTTON) {
    ui.tab = PD_TAB_MAP;
    ui.mapPage = -1;
  } else if (id == HUD_BALLS || id == HUD_REPEL || id == HUD_BAG) {
    ui.tab = PD_TAB_BAG;
  } else if (id == HUD_WILD) {
    ui.tab = PD_TAB_GUIDE;
    ui.guidePage = 0;
    pd_ui_guide_reset(&ui);
  } else if (id == HUD_PC) {
    if (polishedActions) {
      shortcutBlocked |= held;
      polished_open_pc();
    } else {
      job = JOB_PC; // the game's own PC, as the quick menu's
      jobFrames = 0;
    }
  }
  if (id != HUD_PC)
    companion = true;
}

/* A tap on a wing: the party wing opens PARTY (a card its summary), the right wing MAP (BATTLE in a battle); SAVE STATE
 * saves where the host's LOAD STATE finds it; CLOSE GAME asks for a second press, then asks the host to leave the game. */
static void wings_press(int id) {
  if (id >= PD_WINGS_HIT_SLOT && id < PD_WINGS_HIT_SLOT + PD_PARTY_SIZE && id - PD_WINGS_HIT_SLOT < snap.partyCount) {
    hud_press(HUD_SLOT + id - PD_WINGS_HIT_SLOT);
  } else if (id == PD_WINGS_HIT_PARTY || (id >= PD_WINGS_HIT_SLOT && id < PD_WINGS_HIT_SLOT + PD_PARTY_SIZE)) {
    ui.tab = PD_TAB_PARTY;
    ui.summarySlot = -1;
    companion = true;
  } else if (id == PD_WINGS_HIT_MAP) {
    hud_press(HUD_MAP);
  } else if (id == PD_WINGS_HIT_BATTLE) {
    ui.tab = snap.inBattle ? PD_TAB_BATTLE : PD_TAB_MAP;
    companion = true;
  } else if (id == PD_WINGS_HIT_SAVE) {
    notice((pdHost ? quick_state_save() : state_save(0)) ? "State saved" : "State save failed");
  } else if (id == PD_WINGS_HIT_CLOSE) {
    if (wingsCloseArmed > 0) {
      wingsCloseArmed = 0;
      if (realEnv)
        realEnv(RETRO_ENVIRONMENT_SHUTDOWN, NULL);
    } else {
      wingsCloseArmed = 180; // three seconds for the second press
    }
    wingsDirty = true;
  }
}

/* A touch panel's finger (the RG Rotate passes it as the libretro pointer over the whole picture), in canvas pixels:
 * where it is, where it went down, and last frame's state. */
static bool touchDown, touchWas;
static int touchX, touchY, touchX0, touchY0;
/* The GBA Quick Menu's logical size: the same on-screen size in every view, the companion's (on the Brick a menu pixel is
 * three of the panel's, as in the Game Boy core's menu and ZOOM OUT). The frontend fits the canvas to the panel, so the
 * menu is the canvas shrunk by (companion's panel scale) / (this canvas's panel scale): ZOOM OUT's 341x256 is drawn 1:1,
 * EXPAND's 512x384 and ORIGINAL's 480x320 at 341x256 and 341x227, spread over the canvas by blend_overlay_area. An
 * unknown panel (no pokedaisy_panel) draws it 1:1. */
static void quick_size(int *w, int *h) {
  *w = CW;
  *h = CH;
  if (!PD_BE_IS_GBA() || !panelW || !panelH || menuW <= 0 || menuH <= 0)
    return;
  // canvas -> panel and companion -> panel, in 1/1024ths
  const long fit = (long)panelW * 1024 / CW < (long)panelH * 1024 / CH ? (long)panelW * 1024 / CW : (long)panelH * 1024 / CH;
  const long unit = (long)panelW * 1024 / menuW < (long)panelH * 1024 / menuH ? (long)panelW * 1024 / menuW : (long)panelH * 1024 / menuH;
  if (fit >= unit) // shown no larger than the companion: 1:1 (scaling up would leave the menu bigger than it)
    return;
  const int qw = (int)((CW * fit + unit / 2) / unit), qh = (int)((CH * fit + unit / 2) / unit);
  if (qw >= CW - 1 && qh >= CH - 1)
    return;
  *w = qw < 1 ? 1 : qw;
  *h = qh < 1 ? 1 : qh;
}
static int quick_width(void) { int w, h; quick_size(&w, &h); return w; }
static int quick_height(void) { int w, h; quick_size(&w, &h); return h; }

static void touch_poll(void) {
  touchWas = touchDown;
  touchDown = realInput && realInput(0, RETRO_DEVICE_POINTER, 0, RETRO_DEVICE_ID_POINTER_PRESSED);
  if (!touchDown)
    return;
  int x = realInput(0, RETRO_DEVICE_POINTER, 0, RETRO_DEVICE_ID_POINTER_X);
  int y = realInput(0, RETRO_DEVICE_POINTER, 0, RETRO_DEVICE_ID_POINTER_Y);
  touchX = (int)((x + 0x7fff) * (long)CW / 0xfffe);
  touchY = (int)((y + 0x7fff) * (long)CH / 0xfffe);
  touchX = touchX < 0 ? 0 : touchX >= CW ? CW - 1 : touchX;
  touchY = touchY < 0 ? 0 : touchY >= CH ? CH - 1 : touchY;
  if (!touchWas) {
    touchX0 = touchX;
    touchY0 = touchY;
  }
}
static bool touch_tapped(void) { return touchWas && !touchDown; }
/* The mouse's wheel over the picture: notches this frame (+ up), from RETRO_DEVICE_MOUSE. 0 when the frontend has none. */
static int wheel_notches(void) {
  if (!realInput)
    return 0;
  const int up = realInput(0, RETRO_DEVICE_MOUSE, 0, RETRO_DEVICE_ID_MOUSE_WHEELUP);
  const int down = realInput(0, RETRO_DEVICE_MOUSE, 0, RETRO_DEVICE_ID_MOUSE_WHEELDOWN);
  if (up > 0)
    return up;
  return down > 0 ? -down : 0;
}
/* Where the pointer is on the canvas without its button held (the mouse's arrow): the companion's wheel needs it. */
static void pointer_canvas(int* x, int* y) {
  *x = *y = 0;
  if (!realInput)
    return;
  const int px = realInput(0, RETRO_DEVICE_POINTER, 0, RETRO_DEVICE_ID_POINTER_X);
  const int py = realInput(0, RETRO_DEVICE_POINTER, 0, RETRO_DEVICE_ID_POINTER_Y);
  *x = (int)((px + 0x7fff) * (long)CW / 0xfffe);
  *y = (int)((py + 0x7fff) * (long)CH / 0xfffe);
  *x = *x < 0 ? 0 : *x >= CW ? CW - 1 : *x;
  *y = *y < 0 ? 0 : *y >= CH ? CH - 1 : *y;
}
static int hud_hit_at(int x, int y) {
  // hudHits are in the HUD's own canvas, which draw_hud puts at (hudOx, hudOy) in a hudTW x hudTH box.
  if (hudScale < 1 || x < hudOx || y < hudOy || x >= hudOx + hudTW || y >= hudOy + hudTH)
    return -1;
  x -= hudOx;
  y -= hudOy;
  if (hudPct < 100) { // the quarters (hud_quarters): each half of the HUD sits at its own edge of the box
    const int qw = hudTW * hudPct / 200, qh = hudTH * hudPct / 200;
    if (qw < 1 || qh < 1)
      return -1;
    if (x < hudTW / 2) {
      if (x >= qw)
        return -1;
      x = x * (hudW / 2) / qw;
    } else {
      const int ox = hudTW - qw;
      if (x < ox)
        return -1;
      x = hudW / 2 + (x - ox) * (hudW - hudW / 2) / qw;
    }
    if (y < hudTH / 2) {
      if (y >= qh)
        return -1;
      y = y * (hudH / 2) / qh;
    } else {
      const int oy = hudTH - qh;
      if (y < oy)
        return -1;
      y = hudH / 2 + (y - oy) * (hudH - hudH / 2) / qh;
    }
  } else {
    x = x * hudW / hudTW;
    y = y * hudH / hudTH;
  }
  for (int i = 0; i < hudHits.n; i++)
    if (x >= hudHits.at[i].x && x < hudHits.at[i].x + hudHits.at[i].w && y >= hudHits.at[i].y &&
        y < hudHits.at[i].y + hudHits.at[i].h)
      return hudHits.at[i].id;
  return -1;
}

/* Field frames in a row: the HUD comes up after 20. Also counted on a frame the frontend hides, so the HUD shows on the
 * same frame with and without fast-forward's skipped frames. */
static void hud_field_tick(void) {
  const bool field = PD_BE_IS_GB()
                         ? wideSupported && pk_wide_scene() == PK_WIDE_SCENE_FIELD && !snap.inBattle && flyStage == 0
                         : (fieldFlags & PK_FIELD_KNOWN) && !(fieldFlags & (PK_FIELD_LOCKED | PK_FIELD_BATTLE)) &&
                               (!wideSupported || pk_wide_scene() == PK_WIDE_SCENE_FIELD) && flyStage == 0;
  hudFieldFrames = field ? hudFieldFrames + 1 : 0;
}

/* The page's press, over the companion's canvas [w] x [h]: the UI keeps the press itself, so a release at the same point
 * runs the tab, row or button, and a drag scrolls the list under it. Nothing here reaches RETRO_DEVICE_POINTER or the
 * game's buttons. */
static void web_ui_touch(const struct pd_web_companion *web, int w, int h) {
  if (w <= 0 || h <= 0)
    return;
  const int x = web->x * w / 65535, y = web->y * h / 65535;
  if (web->down)
    pd_ui_touch(&ui, x, y, true);
  else if (webWasDown)
    pd_ui_touch(&ui, x, y, false);
  webWasDown = web->down != 0;
}

/* The companion for the web page when it is not the picture on the PC: the same screen drawn at the companion's own size,
 * with the page's tap taken by web_ui_touch. The draw follows the press, so its hits are the ones that tap uses. */
static void draw_web_companion(const struct pd_web_companion *web) {
  if (!realEnv)
    return;
  if (!webPixels || webW != menuW || webH != menuH) {
    free(webPixels);
    webW = menuW;
    webH = menuH;
    webPixels = webW > 0 && webH > 0 ? malloc((size_t)webW * (size_t)webH * sizeof *webPixels) : NULL;
  }
  if (!webPixels)
    return;
  (void)web;
  if (frames & 1) // 30 panels a second is all the page asks for
    return;
  struct pd_canvas c;
  pd_canvas_init(&c, webW, webH, webPixels);
  memset(webPixels, 0, (size_t)webW * (size_t)webH * sizeof *webPixels);
  pd_ui_update(&ui, &snap);
  // STATES: its slots' times and pictures, read when the tab shows (or a save / load asks), not every frame.
  const bool statesOpen = ui.tab == PD_TAB_STATES || ui.overlay == PD_OVERLAY_CONFIRM_SAVE ||
                          ui.overlay == PD_OVERLAY_CONFIRM_LOAD;
  if (host.hasStates && statesOpen && (!stateTabWas || frames % 30 == 0))
    state_refresh();
  stateTabWas = statesOpen;
  host.ffOn = ffShown;
  host.hasState = false;
  host.flightReady = freeFlight && fly_flyer(&snap) >= 0;
  host.flying = freeFlight && pk_flight_state() != PK_FLIGHT_IDLE;
  // Use the Dex's compact font throughout the GBC Companion, as the PC's companion does.
  const bool gen2 = game.cfg && game.cfg->gb && game.cfg->gb->gen == 2;
  const struct pd_glyph *glyphs = NULL;
  int glyphCount = 0;
  if (gen2) {
    pd_font_get(&glyphs, &glyphCount);
    pd_font_set(NULL, 0);
  }
  pd_ui_draw(&ui, &c, &game, &snap, &host);
  if (gen2)
    pd_font_set(glyphs, glyphCount);
  map_cursor_sync(&ui, &game, &snap);
  struct pd_companion_panel panel = {webPixels, webW, webH};
  realEnv(PD_ENV_SET_COMPANION_PANEL, &panel);
}

/* The companion's FF / SPEED and SOUND rows, and REWIND: the SDL hosts own the audio device, the frame loop and the
 * rewind buffer, so tell them what the player set. Never at load: the host's own host.ini values stay its default. */
static void playback_sync(void) {
  if (!playbackHost)
    return;
  struct pd_playback p = {settings.gameVolume, settings.gameMuted, settings.ffSpeed, settings.rewind};
  static struct pd_playback last;
  static bool have;
  if (!have) {
    last = p;
    have = true;
    return;
  }
  if (memcmp(&p, &last, sizeof p)) { // the companion's rows changed: the host applies them
    realEnv(PD_ENV_SET_PLAYBACK, &p);
    last = p;
    return;
  }
  // Nothing to send: the host menu may have changed one of its own, so take its values for the companion's rows.
  struct pd_playback h;
  if (realEnv(PD_ENV_GET_PLAYBACK, &h) && memcmp(&h, &last, sizeof h)) {
    settings.gameVolume = h.volume < 0 ? 0 : h.volume > 100 ? 100 : h.volume;
    settings.gameMuted = h.muted != 0;
    if (h.ffSpeed == 0 || (h.ffSpeed >= 2 && h.ffSpeed <= 10)) settings.ffSpeed = h.ffSpeed;
    settings.rewind = h.rewind != 0;
    last = h;
  }
}

RETRO_API void retro_run(void) {
  if (!haveGame) {
    mgba_retro_run();
    return;
  }
  PF_T(t0);
#ifdef PD_PROFILE
  pf_gap(t0);
#endif
  if (optionsDirty) {
    optionsDirty = false;
    read_options();
  }
  playback_sync();
  // The ACHIEVEMENTS tab's state: the host's client changes slowly, and its set arrives asynchronously.
  if (achievementData.available == 0 || ui.tab == PD_TAB_ACHIEVEMENTS ? frames % 15 == 0 : frames % 30 == 0)
    achievements_sync();
  // The popup switches can be changed from the host menu while the game runs.
  if (ui.tab == PD_TAB_SETTINGS ? frames % 15 == 0 : frames % 30 == 0)
    ra_popups_sync();
  if (cheatsWereOn != settings.cheats) {
    cheatsWereOn = settings.cheats;
    cheats_apply();
  }
  apply_aspect_option(); // the frontend's ASPECT can change mid-game: a lookup a frame, a resize only when it does
  apply_panel_option();  // so can its window: the canvas is laid out for the panel again when that changes
  zoom_host_update();    // the companion's ZOOM list follows the game's size and the window
  canvas_update(true);   // the companion's ASPECT / ZOOM may have changed: resize only when it does
  struct pd_web_companion web;
  memset(&web, 0, sizeof web);
  const bool webOn = realEnv && realEnv(PD_ENV_WEB_COMPANION, &web) && web.enabled;
  quickBtn = key_of(settings.quickBtn);
  companionBtn = key_of(settings.companionBtn);
  hudBtn = key_of(settings.hudBtn);
  // The frontend's poll, every frame: mGBA's run polls only when the game runs, and the layer pauses it (companion,
  // quick menu, HUD cursor), where a frontend that refreshes the pad in its poll left every button frozen.
  PD_BE_INPUT_POLL();
  poll_keys();
  // ZOOM is R3: the web page's ZOOM button pulses it, and a controller's right stick click works it too.
  static bool zoomHeld;
  const bool zoomNow = realInput && realInput(0, RETRO_DEVICE_JOYPAD, 0, RETRO_DEVICE_ID_JOYPAD_R3);
  if (zoomNow && !zoomHeld)
    zoom_cycle();
  zoomHeld = zoomNow;
  shortcutBlocked &= held;
  const bool fieldRunning = polishedActions && polishedInput.field.result == PD_FIELD_RUNNING;
  const bool inputRunning = polishedActions && pd_binput_exclusive(&polishedInput);
  if (fieldRunning && down(B)) {
    pd_binput_cancel(&polishedInput);
    notice(pd_field_input_message(&polishedInput.field));
  }
  const bool airborne = freeFlight && pk_flight_state() != PK_FLIGHT_IDLE;
  if (inputRunning || airborne)
    pressedKeys = 0;
  touch_poll();
  if (inputRunning || airborne)
    touchDown = touchWas = false;
  if ((polishedActions || flashCfg) && quick_key() && !quickOpen && !companion)
    snapshot(); // FLASH dims on who knows it and the lit flag: read as the menu opens, not up to 30 frames old
  // A tap on the quick menu: a tile (or a FLY / REPEL list row) is picked as A picks it; outside, the list or the menu
  // closes as B. On the field, a tap that starts and ends on one HUD part presses it; the game picture itself does nothing.
  if (touch_tapped() && quickOpen && !companion) {
    const int x = touchX * quick_width() / CW, y = touchY * quick_height() / CH;
    int i = (flyList || repelList) ? quick_list_hit(x, y) : quick_hit(x, y);
    if (i >= 0) {
      if (flyList)
        flySel = i;
      else if (repelList)
        repelSel = i;
      else
        quickSel = i;
      pressedKeys |= 1u << A;
    } else
      pressedKeys |= 1u << B;
  } else if (touch_tapped() && !quickOpen && !companion && hudShown && !compDimHeld) { // not the click that closed the window
    int id = hud_hit_at(touchX0, touchY0);
    if (id >= 0 && id == hud_hit_at(touchX, touchY)) {
      hudFocus = false;
      hudState.focus = -1;
      hud_press(id);
    }
  }
  // A tap on a wing (WINGS): it starts and ends on the same part.
  if (touch_tapped() && !quickOpen && !companion && wingsOn && !compDimHeld) {
    const int id = wings_hit_at(touchX0, touchY0);
    if (id >= 0 && id == wings_hit_at(touchX, touchY))
      wings_press(id);
  }
  if (wingsCloseArmed > 0 && --wingsCloseArmed == 0)
    wingsDirty = true; // CLOSE GAME's question goes
  if (!touchDown && !companion)
    compDimHeld = compTouchWas = false;
  // The frontend's rows for SETTINGS, the row pressed last frame handed over; its menu's SETTINGS opens the companion there.
  if (realEnv) {
    frontRows.press = frontPress;
    frontRows.count = 0;
    frontRows.open_settings = 0;
    frontPress = -1;
    if (!realEnv(PD_ENV_FRONT_ROWS, &frontRows))
      frontRows.count = 0;
    host.frontCount = frontRows.count < 8 ? frontRows.count : 8;
    for (int i = 0; i < host.frontCount; i++) {
      host.frontLabels[i] = frontRows.label[i];
      host.frontValues[i] = frontRows.value[i];
      host.frontGroups[i] = frontRows.group[i];
    }
    if (frontRows.open_settings) {
      companion = true;
      quickOpen = flyList = repelList = hudFocus = false;
      ui.tab = PD_TAB_SETTINGS;
      ui.overlay = PD_OVERLAY_NONE;
      ui.settingsToFront = 3;
      focusId = HIT_SETTING + SETTING_FRONT;
    }
  }
  bool wasCompanion = companion;
  if (down(companionBtn) && !hudFocus) {
    companion = !companion;
    quickOpen = flyList = repelList = false;
    flyAsk = 0;
    // The frame the companion closes, none of the keys held for it reach the game: a frontend may report the close
    // button as a game button too (armGBA's X is Turbo A), and the game has been paused, so an edge is not expected.
    // Stay paused until the button is let go: a frontend that maps X to A can otherwise make the game read the A.
    if (wasCompanion && !companion)
      companionClosing = true, shortcutBlocked |= held;
  }
  // The HUD button: the cursor goes onto the HUD, the D-pad moves it, A presses what it is on, B / the button leave.
  if (hudFocus && (companion || !hudShown)) {
    hudFocus = false;
    hudState.focus = -1;
  }
  if (hudBtn >= 0 && down(hudBtn) && !companion) {
    if (hudFocus || !hudShown || !hudHits.n) {
      if (!hudFocus)
        notice("No HUD on screen");
      hudFocus = false;
      hudState.focus = -1;
    } else {
      hud_focus_start();
    }
  } else if (hudFocus) {
    if (down(B)) {
      hudFocus = false;
      hudState.focus = -1;
    } else if (down(A)) {
      int id = hudState.focus;
      hudFocus = false;
      hudState.focus = -1;
      hud_press(id);
    } else {
      int dir = down(UP) ? UP : down(DOWN) ? DOWN : down(LEFT) ? LEFT : down(RIGHT) ? RIGHT : -1;
      if (dir >= 0)
        hudState.focus = hud_step(&hudHits, hudState.focus, (dir == RIGHT) - (dir == LEFT), (dir == DOWN) - (dir == UP));
    }
  }


  // The QUICK MENU over the paused game, in the app's order (QuickAction): PC, FLY, TAKE OFF, FLASH, REPEL, BIKE, WILD,
  // COMPANION; each only where the game can, dimmed with why when not now.
  struct quick_item quick[QUICK_COUNT];
  int quickN = 0;
  char repelWhy[32] = "";
  const bool pcMenu = polishedActions && (quickOpen || quick_key());
  const char *pcFieldWhy = pcMenu ? pd_field_input_reason(game.sha1, pd_lr_read_memory, core) : NULL;
  if (pcOk || gbf || polishedActions)
    quick[quickN++] = (struct quick_item){QUICK_PC, false, false,
        pcMenu ? polished_pc_reason(game.sha1, pd_lr_read_memory, core) : NULL, 0, 0, NULL};
  if (flyCfg || gbf || polishedActions) {
    int flyer = pcMenu ? pd_field_input_flyer(game.sha1, pd_lr_read_memory, core) : fly_flyer(&snap);
    const char *why = flyer < 0 ? "No one in your party knows FLY" : NULL;
    if (pcMenu)
      why = pcFieldWhy ? pcFieldWhy : pd_field_input_fly_reason(game.sha1, pd_lr_read_memory, core);
    quick[quickN++] = (struct quick_item){QUICK_FLY, false, false, why,
        flyer < 0 || flyer >= snap.partyCount ? 0 : snap.party[flyer].species, 0, NULL};
  }
  if (freeFlight)
    quick[quickN++] = (struct quick_item){QUICK_FLIGHT, false, false,
        fly_flyer(&snap) < 0 ? "No one in your party knows FLY" : NULL, 0, 0, NULL};
  if (flashCfg) {
    // FLASH (QuickMenu.kt's quickBlocked): who knows it, then whether it's dark here at all.
    int dark = flash_dark(core, flashCfg, &snap);
    quick[quickN++] = (struct quick_item){QUICK_FLASH, false, false,
        flash_flasher(&snap) < 0 ? flash_reason(FLASH_NO_FLASHER) : dark == 0 ? flash_reason(FLASH_CANT_USE_HERE) : NULL,
        0, 0, NULL};
  }
  if (itemsOk || polishedActions) {
    repelKindCount = 0;
    for (int k = 0; k < REPEL_KINDS; k++) {
      int item = polishedActions ? (int)pd_pc_repels[k].id : repel_kinds[k][0];
      if ((!polishedActions || pcMenu) && bag_count(&snap, item) > 0)
        repelKinds[repelKindCount++] = item;
    }
    int left = pcMenu ? polished_byte(PD_PC_REPEL_STEPS) : itemsOk ? repel_steps(core, game.cfg) : 0;
    if (left)
      snprintf(repelWhy, sizeof repelWhy, "%d steps left", left);
    const char *why = pcFieldWhy ? pcFieldWhy : left ? repelWhy : repelKindCount ? NULL : "No REPEL in your bag";
    int icon = polishedActions ? (int)pd_pc_repels[0].id : repel_kinds[0][0];
    quick[quickN++] = (struct quick_item){QUICK_REPEL, false, false, why, 0,
        repelKindCount ? repelKinds[repelKindCount - 1] : icon, NULL};
  }
  if (bikeOk || polishedActions) {
    int bike = polishedActions ? (pcMenu && bag_count(&snap, PD_PC_BICYCLE) ? PD_PC_BICYCLE : 0) : bag_bike(&snap);
    bool riding = pcMenu ? polished_byte(PD_PC_PLAYER_STATE) == 1 :
        (fieldFlags & PK_FIELD_AVATAR) && (fieldFlags & PK_FIELD_BIKE);
    quick[quickN++] = (struct quick_item){QUICK_BIKE, false, false,
        pcFieldWhy ? pcFieldWhy : bike ? NULL : "No bike in your bag", 0,
        bike ? bike : polishedActions ? PD_PC_BICYCLE : 360, riding ? "GET OFF" : NULL};
  }
  if (wildSwitch || gbf || polishedActions)
    quick[quickN++] = (struct quick_item){QUICK_WILD, settings.wildOff, false,
        settings.wildOff ? NULL : pcFieldWhy, 0, 0, NULL};
  if (pdHost) {
    // The slot's file looked at only while the menu is open (a file check a frame cost frames on SD cards).
    static bool stateThere;
    static int stateChecked;
    if (quickOpen && --stateChecked <= 0) {
      stateThere = quick_state_exists();
      stateChecked = 30;
    } else if (!quickOpen) {
      stateChecked = 0;
    }
    quick[quickN++] = (struct quick_item){QUICK_SAVE_STATE, false, false, NULL, 0, 0, NULL};
    quick[quickN++] = (struct quick_item){QUICK_LOAD_STATE, false, false, stateThere ? NULL : "No state saved yet", 0, 0, NULL};
    quick[quickN++] = (struct quick_item){QUICK_FF, false, quickFf, NULL, 0, 0, NULL};
  }
  if (host.hasHud && settings.hud)
    quick[quickN++] = (struct quick_item){QUICK_HUD, false, false, hudShown && hudHits.n ? NULL : "No HUD on screen", 0, 0, NULL};
  quick[quickN++] = (struct quick_item){QUICK_COMPANION, false, false, NULL, 0, 0, NULL};
  if (quickSel >= quickN)
    quickSel = 0;
  quick_set_grid(settings.quickGrid);
  if (quick_key() && !companion && !hudFocus) {
    quickOpen = !quickOpen;
    flyList = repelList = false;
    flyAsk = 0;
  } else if (quickOpen && repelList) {
    if (down(UP))
      repelSel = (repelSel + repelKindCount - 1) % repelKindCount;
    if (down(DOWN))
      repelSel = (repelSel + 1) % repelKindCount;
    if (down(B))
      repelList = false;
    else if (down(A)) {
      quickOpen = repelList = false;
      if (polishedActions) {
        shortcutBlocked |= held; // the A that picked it stays out of the game
        polished_use(repelKinds[repelSel]);
      }
      else {
        job = JOB_REPEL;
        jobItem = repelKinds[repelSel];
        jobFrames = 0;
      }
    }
  } else if (quickOpen && flyList) {
    if (down(UP) && flyT.count)
      flySel = (flySel + flyT.count - 1) % flyT.count;
    if (down(DOWN) && flyT.count)
      flySel = (flySel + 1) % flyT.count;
    if (down(B))
      flyList = false;
    else if (down(A) && flyT.count) {
      quickOpen = flyList = false;
      flyMapsec = flyT.towns[flySel];
      if (scenic_ok()) {
        scenicMapsec = flyMapsec; // FLY STYLE SCENIC: over the field, planned between two frames
        scenicAsk = 1;
      } else {
        flyStage = 1;
        flyWait = 0;
      }
    }
  } else if (quickOpen && down(B)) {
    quickOpen = false;
  } else if (quickOpen) {
    int dx = down(RIGHT) - down(LEFT), dy = down(DOWN) - down(UP);
    if (dx || dy)
      quickSel = quick_step(quickN, quickSel, dx, dy, quick_width(), quick_height());
    if (down(A) && !quick[quickSel].why && quick[quickSel].action == QUICK_FLIGHT) {
      quickOpen = false;
      takeOff = true;
      shortcutBlocked |= held;
    } else if (down(A) && !quick[quickSel].why && quick[quickSel].action == QUICK_FLY) {
      if (polishedActions) {
        quickOpen = false;
        shortcutBlocked |= held; // the A that picked it stays out of the game
        if (!pd_binput_field_start(&polishedInput, PD_FIELD_FLY, 0, 0))
          notice(pd_field_input_message(&polishedInput.field));
      } else
        flyAsk = 1; // answered below, between two frames
    } else if (down(A) && !quick[quickSel].why && quick[quickSel].action == QUICK_REPEL && repelKindCount > 1) {
      for (int k = 0; k < repelKindCount; k++) {
        int steps = 0;
        for (int r = 0; r < REPEL_KINDS; r++)
          if ((polishedActions ? (int)pd_pc_repels[r].id : repel_kinds[r][0]) == repelKinds[k])
            steps = repel_kinds[r][1];
        snprintf(repelRows[k], sizeof repelRows[k], "%s x%d  %d steps", pd_item_name(&game, repelKinds[k]),
                 bag_count(&snap, repelKinds[k]), steps);
        repelNames[k] = repelRows[k];
      }
      repelList = true;
      repelSel = repelKindCount - 1;
    } else if (down(A) && !quick[quickSel].why) {
      quickOpen = false;
      if (polishedActions)
        shortcutBlocked |= held;
      switch (quick[quickSel].action) {
      case QUICK_PC:
        if (polishedActions)
          polished_open_pc();
        else {
          job = JOB_PC;
          jobFrames = 0;
        }
        break;
      case QUICK_REPEL:
        if (polishedActions)
          polished_use(repelKinds[0]);
        else {
          job = JOB_REPEL;
          jobItem = repelKinds[0];
          jobFrames = 0;
        }
        break;
      case QUICK_BIKE:
        if (polishedActions) {
          polished_use(PD_PC_BICYCLE);
          break;
        }
        job = JOB_BIKE;
        jobItem = bag_bike(&snap);
        jobFrames = 0;
        jobTries = 15; // PokeDaisyActivity's SELECT_TRIES
        break;
      case QUICK_FLASH:
        flashAsk = 1; // run below, between two frames
        break;
      case QUICK_WILD:
        settings.wildOff = !settings.wildOff;
        pd_settings_save(&settings, settingsPath);
        notice(settings.wildOff ? "Wild encounters off" : "Wild encounters on");
        break;
      case QUICK_SAVE_STATE:
        notice(quick_state_save() ? "State saved" : "State save failed");
        state_refresh();
        break;
      case QUICK_LOAD_STATE:
        notice(quick_state_load() ? "State loaded" : "State load failed");
        state_refresh();
        break;
      case QUICK_FF:
        notice(quick_ff_set(!quickFf) ? (quickFf ? "Fast forward on" : "Fast forward off")
                                      : "Fast forward unavailable");
        break;
      case QUICK_COMPANION:
        companion = true;
        break;
      case QUICK_HUD:
        hud_focus_start();
        break;
      default:
        break;
      }
    }
  }

  if (companion) {
    if (ui.tab != PD_TAB_BAG || ui.overlay != PD_OVERLAY_NONE)
      ui.bagTabs = false; // the pocket tab bar's cursor lives only on the bag
    // The finger over the companion, as the 3DS's stylus: down every frame it's held (drags scroll), then up. As a window,
    // the host's mouse over it, in the window's own pixels; a press on the dimmed game beside it closes it (the app's).
    if (compW > 0 && compReply.ptr_valid) {
      const bool press = compReply.ptr_down != 0;
      if (press && !compTouchWas && !compDimHeld && !compReply.ptr_inside) {
        compDimHeld = true;
        companion = false;
      } else if (press && (compReply.ptr_inside || compTouchWas) && !compDimHeld) {
        pd_ui_touch(&ui, compReply.ptr_x - PD_COMPANION_PAD, compReply.ptr_y - PD_COMPANION_PAD, true);
        compTouchWas = true;
      } else if (!press && compTouchWas) {
        pd_ui_touch(&ui, 0, 0, false);
        compTouchWas = false;
      }
      if (!press)
        compDimHeld = false;
      // The desktop's mouse wheel over a list scrolls it (the host passes its notches as RETRO_DEVICE_MOUSE).
      if (realInput && compReply.ptr_inside) {
        const int notches = realInput(0, RETRO_DEVICE_MOUSE, 0, RETRO_DEVICE_ID_MOUSE_WHEELUP) -
                            realInput(0, RETRO_DEVICE_MOUSE, 0, RETRO_DEVICE_ID_MOUSE_WHEELDOWN);
        if (notches)
          pd_ui_wheel(&ui, compReply.ptr_x - PD_COMPANION_PAD, compReply.ptr_y - PD_COMPANION_PAD, notches);
      }
    } else if (touchDown)
      pd_ui_touch(&ui, touchX, touchY, true);
    else if (touchWas)
      pd_ui_touch(&ui, 0, 0, false);
    const int wheel = wheel_notches();
    if (wheel) {
      int wx, wy;
      pointer_canvas(&wx, &wy);
      pd_ui_wheel(&ui, wx, wy, wheel);
    }
    const bool backing = down(B);
    const bool shoulder = down(L) || down(R);
    bool closeMap = false;
    const bool mapHandled = (backing || !shoulder) &&
        map_control(&ui, down(RIGHT) - down(LEFT), down(DOWN) - down(UP), down(A), backing, down(SELECT), &closeMap);
    if (polishedActions && ui.tab == PD_TAB_BAG && !ui.itemPicking && ui.overlay == PD_OVERLAY_NONE &&
        R2 != companionBtn && R2 != quickBtn && R2 != hudBtn && down(R2)) {
      const char *why = pd_field_input_reason(game.sha1, pd_lr_read_memory, core);
      if (why)
        notice(why);
      else if (pd_binput_field_start(&polishedInput, ui.bagSelected >= 0 ? PD_FIELD_ITEM : PD_FIELD_BAG,
                                    ui.bagItemShown, 0))
        companion = false;
      else
        notice(pd_field_input_message(&polishedInput.field));
    } else if (mapHandled) {
      if (closeMap) companion = false;
    } else if (backing && ui.tab == PD_TAB_BAG && ui.bagTabs && ui.overlay == PD_OVERLAY_NONE) {
      ui.bagTabs = false; // B on the pocket tab bar: back to the list
      focusId = -1;
      focus_new_screen();
    } else if (backing) {
      const bool places = ui.overlay == PD_OVERLAY_PLACES;
      const int slot = ui.tab == PD_TAB_PARTY ? ui.summarySlot : -1;
      if (polishedActions && ui.tab == PD_TAB_BATTLE && (ui.battleChoosingMove || ui.battleChoosingMon))
        ui.battleChoosingMove = ui.battleChoosingMon = false;
      else if (!pd_ui_back(&ui))
        companion = false;
      if (places) focusId = HIT_MAP_PLACES;
      if (slot >= 0 && ui.summarySlot < 0) focusId = HIT_SLOT + slot;
    } else if (shoulder) {
      pd_ui_next_tab(&ui, down(R) ? 1 : -1);
    } else {
      if (ui.tab == PD_TAB_DEX && !ui.dexOpen && ui.overlay == PD_OVERLAY_NONE && down(SELECT)) {
        ui_dex_next_filter(&ui);
        focus_new_screen();
      }
      if (ui.tab == PD_TAB_DEX && ui.dexOpen && ui.overlay == PD_OVERLAY_NONE) {
        if (down(SELECT)) ui_dex_act(&ui, HIT_DEX_CYCLE);
        if (down(LEFT) || down(RIGHT)) ui_dex_act(&ui, down(RIGHT) ? HIT_DEX_NEXT : HIT_DEX_PREV);
        if (ui.dexPage == PD_DEX_MOVES) {
          const int machine = pd_ui_dex_machine_row(ui.dexLevelCount);
          if (down(A)) ui.dexDetailRow = ui.dexDetailRow < machine ? machine : 0;
          ui.dexDetailRow += down(DOWN) - down(UP);
          if (ui.dexDetailRow < 0) ui.dexDetailRow = 0;
          if (ui.dexDetailRow > machine + ui.dexMachineCount) ui.dexDetailRow = machine + ui.dexMachineCount;
        } else if (ui.dexPage == PD_DEX_EVOLVE || ui.dexPage == PD_DEX_AREA) {
          ui.dexDetailRow += down(DOWN) - down(UP);
          const int count = ui.dexPage == PD_DEX_AREA ? ui.dexSpotCount : ui.dexLinkCount;
          const int last = count > 0 ? count - 1 : 0;
          if (ui.dexDetailRow < 0) ui.dexDetailRow = 0;
          if (ui.dexDetailRow > last) ui.dexDetailRow = last;
        }
      }
      const bool partySummary = ui.tab == PD_TAB_PARTY && ui.summarySlot >= 0 &&
          ui.summarySlot < snap.partyCount && ui.overlay == PD_OVERLAY_NONE;
      const bool bagBar = ui.tab == PD_TAB_BAG && ui.overlay == PD_OVERLAY_NONE && !ui.itemPicking &&
          (ui.bagTabs || (down(LEFT) && ui.bagTabCount > 1));
      if (bagBar) {
        // The pocket tab bar. LEFT from the list goes to it, on the open pocket (closing an open item in the same press);
        // up / down walk it, A opens the pocket under the cursor, RIGHT (B, above) goes back to the list.
        if (!ui.bagTabs) {
          ui.bagSelected = -1;
          ui.bagTabs = true;
          ui.bagTabKey = ui.bagPocket;
          focusId = -1;
        } else {
          int keys[PD_POCKET_COUNT + 1];
          const int n = ui.bagTabCount < PD_POCKET_COUNT + 1 ? ui.bagTabCount : PD_POCKET_COUNT + 1;
          for (int i = 0; i < n; i++)
            keys[i] = i;
          if (down(UP) || down(DOWN))
            ui.bagTabKey = pd_ui_bag_tab_step(keys, n, ui.bagTabKey, down(DOWN) - down(UP));
          if (down(A)) {
            ui.bagPocket = ui.bagTabKey;
            ui.bagScroll = 0;
            ui.bagSelected = -1;
            ui.bagTabs = false;
            focusId = -1;
            focus_new_screen();
          } else if (down(RIGHT)) {
            ui.bagTabs = false;
            focusId = -1;
            focus_new_screen();
          }
        }
      } else if (partySummary) {
        pd_ui_party_summary_control(&ui, &snap, down(RIGHT) - down(LEFT), down(DOWN) - down(UP), down(A), down(SELECT));
      } else if (bag_browsing(&ui)) {
        if (down(SELECT)) {
          pd_ui_bag_cycle_sort(&ui);
          focusId = -1;
          focus_new_screen();
        } else {
          if (down(UP)) focus_move(&ui, UP);
          if (down(DOWN)) focus_move(&ui, DOWN);
          if (down(A)) focus_activate(&ui);
        }
      } else if (ui.tab == PD_TAB_GUIDE && (ui.overlay == PD_OVERLAY_NONE || ui.overlay == PD_OVERLAY_GUIDE_NOTICE)) {
        pd_ui_guide_control(&ui, down(RIGHT) - down(LEFT), down(DOWN) - down(UP), down(A));
      } else if (ui.tab == PD_TAB_SETTINGS && ui.overlay == PD_OVERLAY_NONE) {
        const int dx = down(RIGHT) - down(LEFT), dy = down(DOWN) - down(UP);
        // LEFT takes the cursor onto the group tabs; there A opens one and RIGHT comes back to the rows.
        if (!pd_ui_settings_rail_control(&ui, dx, dy, down(A)))
          pd_ui_settings_control(&ui, dy, down(A));
      } else {
        for (int k = RIGHT; k <= DOWN; k++) {
          if (!down(k) || (ui.overlay == PD_OVERLAY_PLACES && (k == LEFT || k == RIGHT))) continue;
          if (ui.tab == PD_TAB_DEX && ui.dexOpen && (ui.dexPage != PD_DEX_INFO || k == LEFT || k == RIGHT)) continue;
          focus_move(&ui, k);
        }
        if (down(A) && !(ui.tab == PD_TAB_DEX && ui.dexOpen && ui.dexPage == PD_DEX_MOVES)) {
          const bool places = ui.overlay == PD_OVERLAY_PLACES;
          focus_activate(&ui);
          if (places && ui.overlay == PD_OVERLAY_NONE) focusId = HIT_MAP;
        }
      }
    }
  }
  // The web page is the companion with the PC's screen left closed: a tap there queues the same actions (the PC's
  // WITHDRAW / SWAP / DEPOSIT, a state save, FLY), and they have to run whether or not the companion is on show.
  if (companion || webOn) {
    int uiAction = pd_ui_take_action(&ui);
    switch (uiAction) {
    case PD_ACTION_BOX_WITHDRAW:
    case PD_ACTION_BOX_SWAP:
    case PD_ACTION_BOX_DEPOSIT:
      // The PC's move runs below, between two frames the game's code can be called in.
      boxAsk = uiAction;
      break;
    case PD_ACTION_FRONT_ROW: // the frontend's row: handed to it with the next frame's PD_ENV_FRONT_ROWS
      frontPress = ui.frontRow;
      break;
    case PD_ACTION_ITEM_PICK:
      if (polishedActions && polished_potion(ui.itemId) && !ui.itemGive) {
        const char *why = pd_field_input_reason(game.sha1, pd_lr_read_memory, core);
        bool eligible = false;
        memset(ui.itemSlots, 0, sizeof ui.itemSlots);
        for (int i = 0; !why && i < snap.partyCount; i++) {
          const struct pd_mon *m = &snap.party[i];
          ui.itemSlots[i].ok = !m->egg && m->hp > 0 && m->hp < m->maxHp;
          eligible |= ui.itemSlots[i].ok;
        }
        if (eligible) {
          ui.itemPicking = true;
          ui.itemMoveSlot = -1;
          focus_new_screen();
        } else
          notice(why ? why : "No party member can use a Potion");
      }
      break;
    case PD_ACTION_ITEM_APPLY:
      if (polishedActions && !pd_field_input_reason(game.sha1, pd_lr_read_memory, core) &&
          pd_binput_field_start(&polishedInput, PD_FIELD_HEAL, ui.itemId, ui.itemSlot))
        companion = false;
      else if (polishedActions)
        notice("Potion unavailable");
      break;
    case PD_ACTION_TOGGLE_FF:
      // SETTINGS' FF row and the tab bar's FF chip: the quick menu's toggle (Discord, 1.7.1-beta.2 on Switch: the row
      // stayed OFF and did nothing; only holding the FF button worked).
      if (quick_ff_set(!quickFf))
        ffShown = quickFf;
      else
        notice("Fast forward unavailable");
      break;
    case PD_ACTION_FLIGHT:
      // MAP's TAKE OFF / LAND: run between two frames, the companion closed so the field is what's flown over.
      if (freeFlight) {
        takeOff = true;
        companion = false;
      }
      break;
    case PD_ACTION_STATE_SLOT:
      if (ui.actionSlot >= 0 && ui.actionSlot < PD_STATE_SLOTS)
        stateSlot = ui.actionSlot;
      state_refresh();
      break;
    case PD_ACTION_SAVE_STATE:
      notice(state_save(stateSlot) ? "State saved" : "State save failed");
      break;
    case PD_ACTION_LOAD_STATE:
      notice(state_load(stateSlot) ? "State loaded" : "State load failed");
      break;
    case PD_ACTION_UNDO_SAVE:
      notice(state_undo_save() ? "Save undone" : "Nothing to undo");
      break;
    case PD_ACTION_UNDO_LOAD:
      notice(state_undo_load() ? "Load undone" : "Nothing to undo");
      break;
    case PD_ACTION_NUZLOCKE_TOGGLE:
      if (nuzSupported) {
        nuzOn = !nuzOn;
        host.nuzlockeOn = nuzOn;
        nuz_save();
      }
      break;
    case PD_ACTION_NUZLOCKE_EDIT:
      nuz_edit();
      break;
    case PD_ACTION_TRADE_EVOLVE:
      trade_evolve();
      break;
    case PD_ACTION_RA_POPUPS:
      if (host.hasRaPopups) {
        struct pd_ra_popups p = {host.raPopups, host.raProgress};
        if (ui.actionSlot == 0) p.popups = !p.popups;
        else p.progress = !p.progress;
        if (realEnv) realEnv(PD_ENV_SET_RA_POPUPS, &p);
        ra_popups_sync();
      }
      break;
    case PD_ACTION_OPEN_DISCORD:
      open_link("https://discord.gg/vcmyKZZV5q");
      break;
    case PD_ACTION_OPEN_BUG_REPORT:
      open_link("https://pokedaisy.com/feedback/#bug");
      break;
    case PD_ACTION_OPEN_HELP:
      open_link("https://pokedaisy.com/docs/");
      break;
    case PD_ACTION_SETTINGS_CHANGED:
      app_prefs_push();
      pd_settings_save(&settings, settingsPath);
      pd_look_apply(&game, &settings); // DARK MODE, or every setting after RESET SETTINGS
      wingsDirty = true;
      rom_options_apply();             // REUSABLE TMS / INSTANT TEXT, on or off
      pd_flight_area_resend(); // FLIGHT AREA may have flipped
      hudDrawnKey = 0;
      break;
    default:
      break;
    }
  }

  canvas_update(true);
#ifdef PD_NOSKIP
  frameLate = false;
#endif
  bool late = frameLate;
  frameLate = false;
  // Fast-forward uses the same reconstructed view. If the frontend signals audio pressure, repeat a whole
  // gameplay frame rather than drawing a sharp center over soft margins.
  bool ff = false;
  if (realEnv) {
    struct retro_throttle_state th = {0, 0.0f};
    bool got = realEnv(RETRO_ENVIRONMENT_GET_THROTTLE_STATE, &th);
    if (got)
      ff = th.mode == RETRO_THROTTLE_FAST_FORWARD;
    // Older frontends (including minarch) only expose the fast-forward flag.
    else if (!realEnv(RETRO_ENVIRONMENT_GET_FASTFORWARDING, &ff))
      ff = false;
    rewinding = got && th.mode == RETRO_THROTTLE_REWINDING;
  }
  audioQuiet = ff && settings.ffMusicOff;
  ffShown = ff;
  if (polishedActions && companion && pd_binput_busy(&polishedInput))
    companion = false; // The native battle / Bag / party resumes with the selected action.
  // The companion as a window keeps the game running under it, as the app's does (its keys stay the companion's).
  const bool companionRuns = companion && companion_window();
  // A closed companion's button still held: no game frame runs until it's let go.
  if (companionClosing && (companionBtn < 0 || !(held & 1u << companionBtn)))
    companionClosing = false;
  bool paused = (companion && !companionRuns) || hudFocus || (quickOpen && !flyAsk) || companionClosing;
  const bool expanded = wideSupported && ASPECT() != PD_ASPECT_ORIGINAL;
  const bool repeat = late && canDupe && haveGameFrame && !paused && !quickOpen &&
                      (!ff || (expanded && !repeatedFrame));
  maskGame = paused || companion;
  // The button that closed the companion / quick menu / HUD cursor (A on a pick, B backing out) is still held: it stays
  // out of the game until let go, as the app's menuHeld (GitHub #1100: on a Steam Deck it answered the game's prompt).
  static bool wasPaused;
  if (wasPaused && !(paused || companion))
    shortcutBlocked |= held;
  wasPaused = paused || companion;
  shortcutExclusive = false;
  if (!paused) {
    if (polishedActions && !rewinding && settings.wildOff &&
        !polished_wild_hold(core, game.sha1, pd_lr_read_memory, core)) {
      settings.wildOff = false;
      pd_settings_save(&settings, settingsPath);
      notice("Wild encounters restored");
    }
    const bool fieldStarted = polishedActions && polishedInput.field.result == PD_FIELD_RUNNING;
    if (polishedActions) {
      if (rewinding)
        pd_binput_cancel(&polishedInput);
      else
        shortcutKeys = pd_binput_tick(&polishedInput, &shortcutExclusive);
      shortcutExclusive |= inputRunning || (!rewinding && (shortcutKeys || pd_binput_exclusive(&polishedInput)));
      if (rewinding)
        shortcutKeys = 0;
      if (shortcutExclusive)
        shortcutBlocked |= held;
    }
    // AUTO-RUN: never in a script, a battle, a menu, on a bike (the Acro Bike's wheelie is B), on the water or under it
    // (B under the sea asks to surface: Emerald's Dive asked at every step), or with A held. Android's AutoRunPolicy.
    const unsigned dirs = 1u << UP | 1u << DOWN | 1u << LEFT | 1u << RIGHT;
    autoRunFlip = settings.autoRun && fieldKnown && !maskGame && !shortcutExclusive && (held & dirs) && !(held & 1u << A) &&
                  (fieldFlags & PK_FIELD_KNOWN) &&
                  !(fieldFlags & (PK_FIELD_LOCKED | PK_FIELD_BATTLE | PK_FIELD_BIKE | PK_FIELD_SURF | PK_FIELD_WINDOW)) &&
                  (!wideSupported || pk_wide_scene() == PK_WIDE_SCENE_FIELD)
                      ? 1u << B : 0;
    PF_T(pa);
    mgba_retro_run();
#ifdef PD_ARMGBA
    if (settings.cheats)
      pd_agba_cheats_frame();
#endif
    autoRunFlip = 0;
    if (freeFlight)
      pk_flight_tick(core);
    PF_T(pb);
    if (fieldStarted && polishedInput.field.result != PD_FIELD_RUNNING && polishedInput.field.result != PD_FIELD_CANCELLED) {
      notice(pd_field_input_message(&polishedInput.field));
      snapshot();
    }
    pf_add(PF_RUN, pb - pa);
    if (gameKeyFrames > 0)
      gameKeyFrames--;
    if (PD_BE_IS_GBA())
      pk_rest_note(core);
    if (fieldKnown)
      fieldFlags = pk_field_state(core, settings.runIndoors, wildSwitch && settings.wildOff ? 0 : 100);
    if (gbf) {
      // A queued PC / FLY the game hasn't taken by now is withdrawn (counted on frames that ran: the quick menu pauses).
      if (gbTake > 0 && --gbTake == 0 && !gb_field_taken(core, gbf))
        notice(item_reason(ITEM_NOT_NOW));
      if (settings.wildOff) {
        gb_field_hold_wild(core, gbf);
        gbWildHeld = true;
      } else if (gbWildHeld && (!wideSupported || pk_wide_scene() == PK_WIDE_SCENE_FIELD) &&
                 gb_field_release_wild(core, gbf, romData, romLen))
        gbWildHeld = false;
    }
    if (repeat && expanded)
      pk_wide_skip(core, wideSource); // Keep the RAM history current for the next drawn frame.
    else
      wide_tick();
    PF_T(pc);
    pf_add(PF_WIDE, pc - pb);
  } else {
    static const int16_t silence[2 * 1024];
    PD_BE_AUDIO(silence, 549);
  }

  const bool nuzSample = nuzOn && nuzSupported && frames % 10 == 0;
  if (!snap.valid || (companion && !wasCompanion) || (!companion && frames % (wingsOn ? 10 : 30) == 0) || nuzSample)
    snapshot();
  if (snap.valid && frames % 10 == 0)
    nuz_feed();
  trade_evo_targets();
  exp_share_tick();
  // SHINY ALERT reads every frame (the snapshot itself is refreshed above); AUTO REFILL calls the game's field code
  // only every half second, as the app's sample does, and only while the field is free.
  shiny_hunt_tick();
  if (settings.autoRefill && frames % 30 == 0)
    auto_refill_tick();
  // BOXES reads only while it's open, or a DEPOSIT wants the boxes' names (the 3DS's pd_session frame).
  if (boxesOk && (ui.tab == PD_TAB_BOXES || ui.overlay == PD_OVERLAY_PICK_BOX) &&
      (frames % 30 == 0 || ui.boxShown != boxes.shown))
    pd_boxes_read(&boxes, &game, pd_lr_read_memory, core, ui.boxShown);
  companionWas = companion;
  frames++;
  if (webOn && !ff) {
    // The page is a second screen: its press works the companion whether or not the PC has that companion open.
    web_ui_touch(&web, companion ? CW : menuW, companion ? CH : menuH);
    if (!companion)
      draw_web_companion(&web);
  } else {
    if (webWasDown)
      pd_ui_touch(&ui, 0, 0, false); // the page went away or a fast-forward: let the tap go
    webWasDown = false;
  }

  // FLY's steps and the field-item jobs, each between two frames the game's own code can be called in.
  bool flyBattle = snap.inBattle || (fieldFlags & PK_FIELD_BATTLE);
  bool flyBusy = companion || (fieldFlags & PK_FIELD_LOCKED) || (wideSupported && pk_wide_scene() != PK_WIDE_SCENE_FIELD);
  // FLIGHT AREA (the app's syncFlightArea, every half second): pk_flight told the save's seen maps, the map the player
  // stands on added while on the free field; or "anywhere".
  if (freeFlight && frames % 30 == 0)
    pd_flight_area_sync(core, settings.flightAnywhere,
                        !flyBusy && !flyBattle && pk_flight_state() == PK_FLIGHT_IDLE);
  // The bird turned at a map not seen yet: say why, now and then (it can be met many times a second).
  if (freeFlight && pk_flight_area_turned() && frames - areaToldAt > 240) {
    areaToldAt = frames;
    notice("You haven't been there yet.");
  }
  if (freeFlight && settings.flightVehicle != flightVehicle)
    flight_configure_words(); // FLY ON picked: the next frame is drawn in it, even mid-flight
  if (freeFlight)
    scenic_job(flyBusy, flyBattle);
  if (takeOff && freeFlight && pk_flight_state() != PK_FLIGHT_IDLE) {
    takeOff = false;
    pk_flight_land(); // MAP's LAND: the bird finds the nearest ground
  } else if (takeOff) {
    takeOff = false;
    snapshot();
    enum fly_result gate = fly_gate(core, flyCfg, romData, romLen, flyBusy, flyBattle);
    if (gate == FLY_OK && fly_flyer(&snap) < 0)
      gate = FLY_NO_FLYER;
    if (gate != FLY_OK)
      notice(fly_reason(gate));
    else {
      pd_flight_area_sync(core, settings.flightAnywhere, true); // the maps up to date before the bird is
      int result = pk_flight_take_off(core);
      if (result != PK_FLIGHT_OK)
        notice(result == PK_FLIGHT_NOT_ON_FOOT ? "Take off from land" : "Can't take off now");
    }
  }
  CALL_TEST(flyBusy, flyBattle);
  if ((flyCfg || gbf) && flyAsk && quickOpen && !companion) {
    bool answered = false;
    if (gbf) {
      gb_field_fly_targets(core, gbf, romData, romLen, flyBusy, &flyT);
      answered = true;
    } else if (pk_call_safe(core)) {
      snapshot();
      fly_targets(core, flyCfg, romData, romLen, &snap, flyBusy, flyBattle, &flyT);
      answered = true;
    }
    if (answered) {
      flyAsk = 0;
      if (flyT.result == FLY_OK && flyT.count) {
        for (int i = 0; i < flyT.count; i++) {
          const char *name = pd_mapsec_name(&game, flyT.towns[i]);
          flyNames[i] = name && *name ? name : "?";
        }
        flyList = true;
        flySel = 0;
      } else {
        quickOpen = false;
        notice(flyT.result == FLY_OK ? "You haven't been anywhere to FLY to yet." : fly_reason(flyT.result));
      }
    } else if (++flyAsk > 120) {
      flyAsk = 0;
      quickOpen = false;
      notice(fly_reason(FLY_FAILED));
    }
  }
  if (gbf && flyStage == 1 && !companion) {
    // The Game Boy's FLY is RAM the game's own loop acts on (Gen 1) or a queued script (Crystal): one step, then a check.
    enum fly_result r = gb_field_fly(core, gbf, romData, romLen, flyMapsec, flyBusy);
    flyStage = 0;
    if (r == FLY_OK)
      gbTake = GB_FIELD_TAKE_FRAMES;
    else
      notice(fly_reason(r));
  } else if (flyCfg && flyStage == 1 && !companion && pk_call_safe(core)) {
    snapshot();
    enum fly_result r = fly_start(core, flyCfg, romData, romLen, &snap, flyMapsec, &flyT, flyBusy, flyBattle);
    if (r == FLY_OK) {
      flyStage = 2;
      flyWait = 0;
      flyCallback = fly_main_callback(core, flyCfg);
    } else {
      flyStage = 0;
      notice(fly_reason(r));
    }
  } else if (flyCfg && flyStage == 2 && !companion && ++flyWait >= FLY_FADE_FRAMES && pk_call_safe(core)) {
    flyStage = 0;
    if (!fly_finish(core, flyCfg, romData, romLen, flyMapsec, &flyT, fly_main_callback(core, flyCfg) != flyCallback))
      notice(fly_reason(FLY_FAILED));
  }
  if (flashCfg && flashAsk && !companion) {
    if (pk_call_safe(core)) {
      snapshot();
      enum flash_result r = flash_use(core, flashCfg, romData, romLen, &snap, flyBusy, flyBattle);
      flashAsk = 0;
      if (r != FLASH_OK)
        notice(flash_reason(r));
    } else if (++flashAsk > 120) {
      flashAsk = 0;
      notice(flash_reason(FLASH_FAILED));
    }
  }
  // BOXES' WITHDRAW / SWAP / DEPOSIT: the PC's own functions between two frames, the companion left open behind it.
  // Closing both the companion and the web page drops the pick: the game is back on show, and the move would land in a
  // later state. Either one still up keeps it the companion's, and it runs while the game is safe to call (the 3DS
  // host's pd_session frame does the same).
  if (boxAsk && !companion && !webOn) {
    boxAsk = 0;
  }
  if (boxesOk && boxAsk && pk_call_safe(core)) {
    int ask = boxAsk;
    boxAsk = 0;
    bool boxBusy = flyBattle || (wideSupported && pk_wide_scene() != PK_WIDE_SCENE_FIELD);
    const struct pd_mon *boxMon = ui.boxSlot >= 0 ? &boxes.mons[ui.boxSlot] : NULL;
    const struct pd_mon *partyMon =
        ui.boxPartySlot >= 0 && ui.boxPartySlot < snap.partyCount ? &snap.party[ui.boxPartySlot] : NULL;
    char boxName[32], partyName[32], species[32];
    *boxName = *partyName = 0;
    if (boxMon) {
      if (*boxMon->nickname)
        snprintf(boxName, sizeof boxName, "%s", boxMon->nickname);
      else
        snprintf(boxName, sizeof boxName, "%s", pd_species_name(&game, boxMon->species, species, sizeof species));
    }
    if (partyMon) {
      if (*partyMon->nickname)
        snprintf(partyName, sizeof partyName, "%s", partyMon->nickname);
      else
        snprintf(partyName, sizeof partyName, "%s", pd_species_name(&game, partyMon->species, species, sizeof species));
    }
    enum pd_box_outcome r = PD_BOX_FAILED;
    if (ask == PD_ACTION_BOX_WITHDRAW && boxMon)
      r = pd_box_withdraw(core, game.cfg, boxes.shown, ui.boxSlot, boxMon->personality, boxBusy);
    else if (ask == PD_ACTION_BOX_SWAP && boxMon && partyMon)
      r = pd_box_swap(core, game.cfg, boxes.shown, ui.boxSlot, boxMon->personality, ui.boxPartySlot, partyMon->personality,
                      boxBusy);
    else if (ask == PD_ACTION_BOX_DEPOSIT && partyMon)
      r = pd_box_deposit(core, game.cfg, ui.boxPartySlot, partyMon->personality, ui.boxTarget, boxBusy);
    const char *where = boxes.names[ask == PD_ACTION_BOX_DEPOSIT ? ui.boxTarget : boxes.shown];
    if (r != PD_BOX_DONE)
      snprintf(ui.boxMessage, sizeof ui.boxMessage, "%s", pd_box_outcome_text(r));
    else if (ask == PD_ACTION_BOX_WITHDRAW)
      snprintf(ui.boxMessage, sizeof ui.boxMessage, "%s joined the party. Save in the game to keep it.", boxName);
    else if (ask == PD_ACTION_BOX_SWAP)
      snprintf(ui.boxMessage, sizeof ui.boxMessage, "%s joined the party, %s went to %s. Save to keep it.", boxName, partyName,
               where);
    else
      snprintf(ui.boxMessage, sizeof ui.boxMessage, "%s was stored in %s. Save in the game to keep it.", partyName, where);
    if (r == PD_BOX_DONE)
      ui.boxSummary = ui.boxSlot = ui.summarySlot = -1;
    pd_boxes_read(&boxes, &game, pd_lr_read_memory, core, ui.boxShown);
    // The party the companion shows is read when it opens: bring it up to date with the move now.
    if (r == PD_BOX_DONE)
      snapshot();
  }
  // pk_call_safe reads the ARM CPU: never on a Game Boy core, whose jobs need no call guard.
  bool safe = job != JOB_NONE && !companion && (gbf ? true : pk_call_safe(core));
  if (job == JOB_PC && safe) {
    job = JOB_NONE;
    enum item_result r = gbf ? gb_field_pc(core, gbf, flyBusy) : pc_open(core, game.cfg, romData, romLen, flyBusy, flyBattle);
    if (gbf && r == ITEM_USED)
      gbTake = GB_FIELD_TAKE_FRAMES;
    if (r != ITEM_USED)
      notice(item_reason(r));
  } else if (job == JOB_REPEL && safe) {
    job = JOB_NONE;
    int steps = 0;
    enum item_result r = repel_use(core, game.cfg, romData, romLen, jobItem, flyBusy, flyBattle, &steps);
    if (r == ITEM_USED) {
      char msg[48];
      snprintf(msg, sizeof msg, "Used! It lasts %d steps.", steps);
      notice(msg);
    } else
      notice(item_reason(r));
  } else if (job == JOB_BIKE && safe) {
    enum item_result r = bike_register(core, game.cfg, romData, romLen, jobItem, flyBusy, flyBattle, &bikeOld);
    if (r == ITEM_USED) {
      gameKeys = 1u << SELECT;
      gameKeyFrames = 2;
      bikeWasRiding = fieldFlags & PK_FIELD_BIKE;
      bikeTook = false;
      job = JOB_BIKE_WAIT;
      jobFrames = 0;
    } else {
      job = JOB_NONE;
      notice(item_reason(r));
    }
  } else if (job == JOB_BIKE_WAIT && !companion) {
    // SELECT again if the game dropped it (a bike rolling at full speed ignores it), but only where taking it shows
    // for sure: the riding state flips, or the field's controls stay held.
    if (((fieldFlags & PK_FIELD_BIKE) != 0) != bikeWasRiding || (fieldFlags & PK_FIELD_LOCKED))
      bikeTook = true;
    if (++jobFrames >= 10) {
      if (bikeTook || !(fieldFlags & PK_FIELD_AVATAR) || --jobTries <= 0) {
        job = JOB_BIKE_RESTORE;
      } else {
        gameKeys = 1u << SELECT;
        gameKeyFrames = 2;
      }
      jobFrames = 0;
    }
  } else if (job == JOB_BIKE_RESTORE && ++jobFrames >= 20) {
    job = JOB_NONE;
    bike_restore(core, game.cfg, jobItem, bikeOld);
  } else if ((job == JOB_PC || job == JOB_REPEL || job == JOB_BIKE) && !companion && ++jobFrames > 120) {
    job = JOB_NONE;
    notice(item_reason(ITEM_FAILED));
  }


  if (repeat) {
    repeatedFrame = true;
    realVideo(NULL, (unsigned)CW, (unsigned)CH, (size_t)CW * 2);
    PF_SKIPPED();
    pf_frame();
    return;
  }
  // A frame the frontend will not show (video bit clear, as diatom's fast-forward skip asks): the game and the layer's
  // logic ran, the drawing is left out. Only the video bit counts: a fast-forward flag alone still shows its frames.
  // A dupe needs what `repeat` needs: a frontend that takes one and a frame sent at this geometry (canvas_update clears
  // it), else the frame is drawn and sent as usual.
  int av = 3;
  const bool hidden = realEnv && realEnv(RETRO_ENVIRONMENT_GET_AUDIO_VIDEO_ENABLE, &av) && !(av & 1);
  if (hidden && canDupe && haveGameFrame) {
    if (!companion && !(quickOpen && ovPixels))
      hud_field_tick(); // as the game's own draw below would
    if (messageFrames > 0)
      messageFrames--; // as present() would: a notice lasts as many game frames hidden or shown
    realVideo(NULL, (unsigned)CW, (unsigned)CH, (size_t)CW * 2);
    PF_SKIPPED();
    pf_frame();
    return;
  }
  PF_T(td0);
  hudNativeOn = false; // the companion or the quick menu has the picture, not the HUD
  if (companion) {
    pd_ui_update(&ui, &snap);
    // STATES: its slots' times and pictures, read when the tab opens, when the companion reopens on it, and every
    // 30 frames while it shows (a host hotkey can save slot 0 meanwhile).
    const bool statesOpen = ui.tab == PD_TAB_STATES || ui.overlay == PD_OVERLAY_CONFIRM_SAVE ||
                            ui.overlay == PD_OVERLAY_CONFIRM_LOAD;
    if (host.hasStates && statesOpen && (!stateTabWas || !companionWas || frames % 30 == 0))
      state_refresh();
    stateTabWas = statesOpen;
    ui.focusId = focusId;
    host.ffOn = ffShown;
    host.hasState = false;
    host.flightReady = freeFlight && fly_flyer(&snap) >= 0; // MAP's TAKE OFF / LAND
    host.flying = freeFlight && pk_flight_state() != PK_FLIGHT_IDLE;
    // As a window: the running game under it, dimmed like the app's, and the companion drawn into its own picture.
    const struct pd_canvas gameCanvas = canvas;
    const bool window = companion_window();
    struct pd_canvas picture;
    if (window) {
      draw_game();
      wings_paint(false);
      dim(0x8C);
      // The companion inside the window's picture, PD_COMPANION_PAD from its edge; its backdrop runs on under the padding.
      pd_canvas_init(&picture, compW, compH, compPx);
      pd_canvas_init(&canvas, compW - 2 * PD_COMPANION_PAD, compH - 2 * PD_COMPANION_PAD, compInner);
      ui.backdropFrame = &picture;
      ui.backdropX = ui.backdropY = PD_COMPANION_PAD;
    }
    memset(canvas.px, 0, (size_t)canvas.w * canvas.h * sizeof *canvas.px);
    // Use the Dex's compact font throughout the GBC Companion. Restore the cart font for the in-game HUD.
    const bool gen2 = game.cfg && game.cfg->gb && game.cfg->gb->gen == 2;
    const struct pd_glyph *glyphs = NULL;
    int glyphCount = 0;
    if (gen2) {
      pd_font_get(&glyphs, &glyphCount);
      pd_font_set(NULL, 0);
    }
    // FONT TYPE: PIXEL SMALL (the app's default) or PIXEL, for the companion alone; the HUD and the quick menu keep
    // Pixel Operator as before.
    pd_font_size_set(!settings.fontPixel);
    pd_ui_draw(&ui, &canvas, &game, &snap, &host);
    pd_font_size_set(0);
    if (gen2)
      pd_font_set(glyphs, glyphCount);
    map_cursor_sync(&ui, &game, &snap);
    if (ui.tab != PD_TAB_GUIDE || (ui.overlay != PD_OVERLAY_NONE && ui.overlay != PD_OVERLAY_GUIDE_NOTICE)) {
      const int focus = focus_after_draw(&ui, focus_resolve(&ui));
      if (ui.overlay != PD_OVERLAY_NONE ||
          (ui.tab != PD_TAB_SETTINGS && (ui.tab != PD_TAB_PARTY || ui.summarySlot < 0) &&
           !(ui.tab == PD_TAB_BAG && ui.bagTabs)))
        focus_draw(&ui, focus);
    }
    if (window) {
      // The window's edge, the app's WindowFrame: the title window's frame over it, pixel corners (the host draws its shadow).
      ui.backdropFrame = NULL;
      pd_canvas_copy(&picture, PD_COMPANION_PAD, PD_COMPANION_PAD, &canvas, 0, 0, canvas.w, canvas.h);
      pd_window_edge(&picture, pd_cur->title, pd_cur->titleCount, 4);
      canvas = gameCanvas;
    }
  } else if (quickOpen && ovPixels) {
    if (polishedActions && wideReady && ASPECT() != PD_ASPECT_ORIGINAL)
      draw_wide_quick_background();
    else
      draw_game();
    wings_paint(false);
    dim(0x55);
    struct pd_canvas qc;
    pd_canvas_init(&qc, quick_width(), quick_height(), ovPixels);
    const char *const *rows = flyList ? flyNames : repelList ? repelNames : NULL;
    bool drawn = true;
    if (rows)
      quick_list_draw(&qc, flyList ? "FLY" : "REPEL", rows, flyList ? flyT.count : repelKindCount, flyList ? flySel : repelSel, settings.hudLook);
    else
      drawn = quick_draw(&qc, &game, quick, quickN, quickSel, settings.hudLook);
    if (drawn) {
      quick_finish(&qc);
      if (qc.w == CW && qc.h == CH)
        blend_overlay(ovPixels, qc.w, qc.h, 1, 0, 0);
      else
        blend_overlay_area(ovPixels, qc.w, qc.h, ovScratch);
    }
  } else {
    direct565 = messageFrames == 0;
    if (direct565)
      draw_game_fast();
    else
      draw_game();
    wings_paint(direct565);
    const bool gb = PD_BE_IS_GB();
    hud_field_tick();
    if (settings.hud && game.cfg && host.hasHud && hudFieldFrames >= 20 && !wingsOn) { // WINGS: the wings are the HUD
      int steps = polishedActions ? polished_byte(PD_PC_REPEL_STEPS) : gb ? 0 : repel_steps(core, game.cfg);
      if (steps <= 0)
        hudState.repelFull = 0;
      else if (!hudState.repelFull || steps > hudState.repelFull)
        hudState.repelFull = hud_repel_full(steps);
      hudState.repel = steps > 0 ? steps : 0;
      hudState.repelItem = polishedActions ? pd_pc_repels[0].id : 0;
      hudState.pc = pcOk || gbf || polishedActions;
      hudState.wild = hud_wild_uncaught(&game, &snap);
      draw_hud();
    } else {
      // Hidden (a menu, a battle): drawn again from scratch when it comes back. Its cached picture's key alone stayed
      // the same after the START menu, so hudShown stayed false until something in it changed (a step).
      hudShown = false;
      hudDrawnKey = 0;
    }
  }
  PF_T(td1);
  pf_add(PF_DRAW, td1 - td0);
  // The companion window, for a frontend that shows it (PD_ENV_SET_COMPANION); its answer is the mouse over it, read by
  // the next frame's companion input.
  if (companionHost && realEnv) {
    struct pd_companion cm;
    memset(&cm, 0, sizeof cm);
    if (companion && compW > 0 && compPx) {
      cm.pixels = compPx;
      cm.src_w = compW;
      cm.src_h = compH;
      cm.active = 1;
    }
    realEnv(PD_ENV_SET_COMPANION, &cm);
    compReply = cm;
  }
  // The HUD at the frontend's own pixels, for one that draws it (PD_ENV_SET_HUD). A frame it shows again sends nothing,
  // so the HUD stays as it was with the picture.
  if (hudHost && realEnv) {
    struct pd_hud hud;
    memset(&hud, 0, sizeof hud);
    if (hudNativeOn) {
      hud.pixels = hudPixels;
      hud.src_w = hudW;
      hud.src_h = hudH;
      hud.w = CW;
      hud.h = CH;
      hud.pct = hudNativePct;
      hud.active = 1;
    }
    realEnv(PD_ENV_SET_HUD, &hud);
  }
  // The web page's second screen while the companion itself has the PC's picture: the frame about to go out is the same
  // companion, at the same size, so the page shows it live instead of the last picture drawn for it.
  if (webOn && companion && realEnv) {
    struct pd_companion_panel panel = {cvs, CW, CH};
    realEnv(PD_ENV_SET_COMPANION_PANEL, &panel);
  }
  present();
  haveGameFrame = !companion && !quickOpen && !hudFocus;
  PF_T(td2);
  pf_add(PF_PRESENT, td2 - td1);
  pf_add(PF_TOTAL, td2 - t0);
#ifdef PD_PROFILE
  pf_hist(td2 - t0);
#endif
  pf_frame();
}
