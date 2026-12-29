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
#include "game_save.h"
#include "polished_field.h"
#include "pd_binput.h"
#include "side_bars.h"
#include "kit_files.h"
#include "pd_blocked.h"
#include "polished_action_data.h"
#include "hud.h"
#include "pd_env.h"
#include "pd_version.h"
#include "pd_guide.h"
#include "pd_hunt.h"
#include "pd_spoilers.h"
#include "pd_tr.h"
#include "pd_qol.h"
#include "pd_gb_patches.h"
#include "pd_uncaught.h"
#include "pd_wide_look.h"
#include "pd_shiny_odds.h"
#include "pd_best_effort.h"
#include "pd_engine_sites.h"
#include "pd_expansion_auto.h"
#include "pd_area_map.h"
#include "pd_mon_art.h"
#include "pd_ride.h"
#include "pd_save_note.h"
#include "pd_text_look.h"
#include "pd_player_look.h"
#ifndef PD_ARMGBA
#include "pk_gb_follow.h"
#include "pk_host.h"
#include "pk_gb_audio.h"
#endif
#include "pk_call.h"
#ifndef PD_ARMGBA
#include "pk_cheats.h"
#endif
#include "pk_flight.h"
#include "pd_flight_gen.h"
#include "pk_wide.h"
#include "quick_menu.h"
#include "pd_env.h"
#include "pd_ffmusic.h"
#include "wild.h"
#include "pd_boxes.h"
#include "pd_missions.h"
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
#include "pd_modern.h"
#include "pd_look_lend.h"
#include "pd_ui_internal.h"
#include "pd_wings.h"
#include <math.h>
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
/* GAME CLOCK (game_clock_apply): armGBA's CLOCK OFFSET options while it's on. */
static bool clockOwned;          // GAME CLOCK is on: the clock options read as clockHours, whatever the frontend has
static bool clockUpdate;         // armGBA should read its clock options again (the next GET_VARIABLE_UPDATE says so)
static char clockHours[8] = "0"; // the offset from the device's clock, in hours (-23 .. 23)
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
    const char *key = ((struct retro_variable *)data)->key;
    // LINK PLAY: how the screens are laid out is the host's to say (linux/main.c option_value); without an answer, the default.
    if (pairFile && (!strcmp(key, "armgba_link_screens") || !strcmp(key, "armgba_player_numbers")) && realEnv(cmd, data) &&
        ((struct retro_variable *)data)->value)
      return true;
    if (clockOwned && (!strcmp(key, "armgba_clock_hours") || !strcmp(key, "armgba_clock_days"))) {
      ((struct retro_variable *)data)->value = key[13] == 'h' ? clockHours : "0";
      return true;
    }
    const char *v = hidden_value(key);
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
#ifdef PD_ARMGBA
  if (cmd == RETRO_ENVIRONMENT_GET_VARIABLE_UPDATE && data && clockUpdate) {
    clockUpdate = false; // GAME CLOCK changed: armGBA reads its clock options again
    *(bool *)data = true;
    r = true;
  }
#endif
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
static bool statusHost;              // the frontend draws the status bar (PD_ENV_SET_STATUS_BAR)
static int baseGW = 240, baseGH = 160; // the game's frame before the first picture
static uint32_t *cvs;     // the companion's canvas, 0xRRGGBB
static uint32_t *webPixels; // the companion the web page shows, 0xRRGGBB
static int webW, webH;
static bool webWasDown;
static uint32_t *dualPixels; // the companion on a dual-screen Linux / desktop host's second screen
static int dualW, dualH;
static bool dualOn, dualWasDown, dualBattleWas;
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
static int healArmed; // frames the HUD's HEAL waits for its second press (YES)
static int wingsCloseArmed; // frames CLOSE GAME's second press is waited for
static unsigned gameW, gameH;

static char message[400];
static int messageFrames;
static char pdStates[1100] = "./states"; // the host's states folder (<ROM>.ss): PD_ENV_GET_STATES_DIR's, else states beside the save folder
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
static bool noticeCorner; // the notice up is the small one at the top right (uncaught_tick)
static void notice(const char *s) {
  noticeCorner = false;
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
  snprintf(out, n, "%s/%s%s.ss", pdStates, base, suffix);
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

/* SIDE BARS (the app's SideBarsFill): MY PICTURES fills the room beside a game that doesn't fill the canvas with the
 * player's look/bar-left.png and bar-right.png, cropped; DEFAULT and BLACK leave it black (DEFAULT's theme pictures
 * aren't on the desktop). WINGS' panels have the room while they show. Into the 32-bit canvas, or the 565 one. */
static bool sideBarPictures; // settings.sideBars == MY PICTURES (settings is declared further down)
static void side_bars_fill(int gx, int gy, int gw, int gh, uint16_t *dst565) {
  if (!sideBarPictures || wingsOn || !side_bars_have())
    return;
  int rooms[2][4];
  side_bars_rooms(CW, CH, gx, gy, gw, gh, rooms);
  for (int i = 0; i < 2; i++) {
    const int x = rooms[i][0], y = rooms[i][1], w = rooms[i][2], h = rooms[i][3];
    const uint32_t *pic = w ? side_bars_picture(i, w, h) : NULL;
    if (!pic)
      continue;
    for (int r = 0; r < h; r++) {
      const uint32_t *src = pic + (size_t)r * w;
      if (dst565)
        for (int k = 0; k < w; k++)
          dst565[(size_t)(y + r) * CW + x + k] = to565(src[k]);
      else
        memcpy(cvs + (size_t)(y + r) * CW + x, src, (size_t)w * sizeof *cvs);
    }
  }
}

/* The game, whole-scale and centred, over a black canvas (or SIDE BARS' pictures). */
static void draw_game(void) {
  memset(cvs, 0, (size_t)CW * CH * sizeof *cvs);
  if (!outputBuffer || !gameW || !gameH)
    return;
  if (wideReady) {
    // The wide view is the canvas's own pixels (wide_window): 1:1, never scaled back up to fill a ZOOM canvas, and doubled
    // with the canvas the open quick menu doubles (it stood at half its size in the middle of it).
    const int ws = canvasScale;
    int wx = (CW - (int)wideW * ws) / 2, wy = (CH - (int)wideH * ws) / 2;
    side_bars_fill(wx, wy, (int)wideW, (int)wideH, NULL);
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
  side_bars_fill(ox, oy, (int)gameW * s, (int)gameH * s, NULL);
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
    const int ws = canvasScale; // wide_window's pixels: 1:1 (ZOOM's canvas is shown smaller by the frontend)
    int wx = (CW - (int)wideW * ws) / 2, wy = (CH - (int)wideH * ws) / 2;
    side_bars_fill(wx, wy, (int)wideW, (int)wideH, out565);
    // The canvas can have shrunk since this view was made (ASPECT to ORIGINAL): only the columns that are on it.
    const unsigned x0 = wx < 0 ? (unsigned)((-wx + ws - 1) / ws) : 0;
    const unsigned x1 = wx + (int)wideW * ws > CW ? (unsigned)((CW - wx) / ws) : wideW;
    for (unsigned y = 0; y < wideH; y++) {
      int cy = wy + (int)y * ws;
      if (cy < 0 || cy + ws > CH)
        continue;
      uint16_t *row = out565 + (size_t)cy * CW + wx;
      const uint32_t *src = wideFrame + (size_t)y * wideW;
      if (ws == 1) {
        row_to565(row + x0, src + x0, x1 - x0);
      } else {
        for (unsigned x = x0; x < x1; x++)
          for (int j = 0; j < ws; j++)
            row[x * ws + j] = xbgr_to565(src[x]);
        for (int k = 1; k < ws; k++)
          memcpy(row + (size_t)k * CW + x0 * ws, row + x0 * ws, (size_t)(x1 - x0) * ws * sizeof *row);
      }
    }
    return;
  }
  int s = game_scale(gameW, gameH);
  int ox = (CW - (int)gameW * s) / 2, oy = (CH - (int)gameH * s) / 2;
  side_bars_fill(ox, oy, (int)gameW * s, (int)gameH * s, out565);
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
static int frameFine = 1; // the companion filling the picture at the panel's pixels (fill_fine): its frame that much larger
static bool companion; // over the game, or alone: its notices go at the top, clear of the buttons below
static bool companionClosing; // closed and its button still held: the game stays paused, so the press never reaches it
static void present(void) {
  if (messageFrames > 0 && noticeCorner && !companion) {
    // UNCAUGHT ALERT's, in a battle: a small box at the top right, clear of the battle's own text (as the 3DS's notices).
    int w = pd_text_width(message) + 12;
    w = w > CW - 8 ? CW - 8 : w;
    pd_fill(&canvas, CW - w - 4, 4, w, 20, 0x181818);
    pd_text_fit(&canvas, CW - w + 2, 6, w - 12, message, 0xffffff, PD_NO_SHADOW);
    messageFrames--;
  } else if (messageFrames > 0) {
    // One line; a longer one (why a game kit wasn't used) wraps, up to four.
    const int lines = pd_text_wrap(NULL, 10, 0, CW - 20, 16, 4, message, 0xffffff, PD_NO_SHADOW);
    const int tall = lines < 2 ? 24 : 8 + 16 * lines;
    int ny = companion ? 2 : CH - 26 - tall;
    pd_fill(&canvas, 4, ny, CW - 8, tall, 0x181818);
    if (lines < 2)
      pd_text_fit(&canvas, 10, ny + 4, CW - 20, message, 0xffffff, PD_NO_SHADOW);
    else
      pd_text_wrap(&canvas, 10, ny + 4, CW - 20, 16, 4, message, 0xffffff, PD_NO_SHADOW);
    messageFrames--;
  }
  const int f = frameFine > 1 ? frameFine : 1; // the companion filling the picture at the panel's pixels (fill_fine)
  if (!direct565 || f > 1)
    for (size_t i = 0; i < (size_t)CW * CH * f * f; i++)
      out565[i] = to565(cvs[i]);
  realVideo(out565, (unsigned)(CW * f), (unsigned)(CH * f), (size_t)CW * f * 2);
  if (f > 1)
    pd_canvas_init(&canvas, CW, CH, cvs);
  frameFine = 1;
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

/* HIDE BATTLE MENU (the 3DS's pd_session.c menu_steer): the D-pad taken from the game while its action menu is hidden. */
static unsigned menuSteerTakes;

/* LINK PLAY: a pair file's two to four games run (armGBA). Only the games, as in the app: no companion, HUD, EXPAND or quick
 * menu, which all know one console. armGBA's picture (every screen, larger than the GBA's) goes to the frontend as it is and
 * each port's buttons to their own player; haveGame stays false. */
static bool linkOnly;

/* What mGBA reads while its frame runs. */
static int16_t masked_input(unsigned port, unsigned device, unsigned index, unsigned id) {
  if (linkOnly)
    return realInput(port, device, index, id);
  if (port != 0 || device != RETRO_DEVICE_JOYPAD)
    return 0;
  unsigned keys = shortcutExclusive ? shortcutKeys :
      (((maskGame ? 0 : held & ~(shortcutBlocked | shortcut_mask())) | (gameKeyFrames > 0 ? gameKeys : 0)) ^ autoRunFlip);
  keys &= ~menuSteerTakes;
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
static bool tmsKept; // the hack keeps its TMs by itself (pd_tms_kept): the row reads ON, greyed
// ALWAYS CATCH / EASY FISHING (pd_rom_options.c): ALWAYS CATCH is in while catchIn (catch_tick: never in a Nuzlocke run).
static struct pd_rom_write catchWrites[1], fishWrites[PD_FISHING_WRITES];
static int catchCount, fishCount;
static bool catchIn;
static struct pd_rom_write hmWrites[PD_HM_WRITES_MAX];
static int hmCount;
static struct pd_rom_write wildGate; // WILD ENCOUNTERS OFF in a game with no switch of its own for it
static int wildGateCount;
static struct pd_qol_exp expShare;
static bool expShareOk, expShareByGame; // by the game: it pays its whole party by itself, the row reads ON
static unsigned snapSerial; // counts the snapshots read (UNCAUGHT ALERT takes each once)
/* LEVEL CAP (the app's LevelCap): getexp's two level checks, rewritten for the next boss's top level while it's on. */
static struct pd_qol_level_cap levelCapSites;
static bool levelCapOk;
static uint32_t levelCapOwn[2]; // the game's own level cap's places (pd_qol_challenge_cap)
static int levelCapNow; // the cap written into the ROM, 0 = the game's own checks
static struct pd_qol_ball ballFns; // LAST BALL's functions (ball_tick)
static bool ballOk;
static void level_cap_write(int cap) {
  uint8_t *rom = (uint8_t *)PD_BE_ROM();
  if (!rom || !levelCapOk)
    return;
  for (int i = 0; i < 2; i++) {
    uint8_t *p = rom + (levelCapSites.sites[i] - 0x08000000u), was[4], want[4];
    memcpy(want, levelCapSites.expect[i], 4);
    if (levelCapNow) pd_qol_level_cap_bytes(&levelCapSites, i, levelCapNow, was);
    else memcpy(was, levelCapSites.expect[i], 4);
    if (cap) pd_qol_level_cap_bytes(&levelCapSites, i, cap, want);
    if (memcmp(p, was, 4) && memcmp(p, levelCapSites.expect[i], 4)) continue; // another patch's bytes: left alone
    memcpy(p, want, 4);
#ifdef PD_ARMGBA
    jitInvalidate(gba, levelCapSites.sites[i], 4);
#endif
  }
  levelCapNow = cap;
}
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
  rom_writes_apply(&wildGate, wildGateCount, settings.wildOff);
  rom_writes_apply(expShare.writes, expShare.count, settings.expShare);
  rom_writes_apply(fishWrites, fishCount, settings.easyFishing);
}
static struct pd_ui ui;
static struct pd_snapshot snap;
static struct pd_binput gameInput;
static struct pd_host_info host;
static struct pd_achievements achievementData;
#ifndef PD_ARMGBA
/* A Game Boy game's QUALITY OF LIFE (pd_gb_patches.h: the app's GbGamePatches), the 3DS's pd_helpers.c gb_sync: small edits
 * of the cart's own code through mGBA's GBPatch8 (pk_cheats_patch), found once at load, taken out all together and the
 * wanted ones put back in. `data` keeps the file's own bytes (mGBA copies the ROM at the first patch), so the companion and
 * the hashes never see them. Keep the rules in step. */
enum { GB_TEXT, GB_TMS, GB_BEEP, GB_POISON, GB_EXP, GB_RUN, GB_CATCH, GB_FISH, GB_HM, GB_PATCHES };
static struct pd_gb_patches gbPatches;
static unsigned gbHave, gbIn; // a bit each: the game has it, it's in now
static const struct pd_gb_patch *gb_patch_at(int i) {
  const struct pd_gb_patch *all[GB_PATCHES] = {&gbPatches.text, &gbPatches.tms, &gbPatches.beep, &gbPatches.poison, &gbPatches.exp,
                                               &gbPatches.run, &gbPatches.catchAll, &gbPatches.fish, &gbPatches.hm};
  return all[i];
}
static void gb_options_find(const void *rom, size_t len, bool on) {
  gbHave = gbIn = 0;
  if (!on || !pd_gb_patches_find(rom, len, game.sha1, &gbPatches))
    return;
  for (int i = 0; i < GB_PATCHES; i++)
    if (gb_patch_at(i)->count)
      gbHave |= 1u << i;
  if (!gbPatches.expFlags)
    gbHave &= ~(1u << GB_EXP);
}
static void gb_options_host(void) {
  if (!gbHave)
    return;
  host.textSupported = gbHave >> GB_TEXT & 1;
  host.tmsSupported = gbHave >> GB_TMS & 1;
  host.lowHpBeepSupported = gbHave >> GB_BEEP & 1;
  host.fieldPoisonSupported = gbHave >> GB_POISON & 1;
  host.expShareSupported = gbHave >> GB_EXP & 1;
  host.runningShoesSupported = gbHave >> GB_RUN & 1;
  host.alwaysCatchSupported = gbHave >> GB_CATCH & 1;
  host.easyFishingSupported = gbHave >> GB_FISH & 1;
  host.noHmsSupported = gbHave >> GB_HM & 1;
}
/* Each frame, between two of the game's: nothing to do until a setting (or a NUZLOCKE run) changed. */
static void gb_options_sync(void) {
  unsigned want = 0;
  if (settings.instantText) want |= 1u << GB_TEXT;
  if (settings.reusableTms) want |= 1u << GB_TMS;
  if (!settings.lowHpBeep) want |= 1u << GB_BEEP;
  if (!settings.fieldPoison) want |= 1u << GB_POISON;
  if (settings.expShare) want |= 1u << GB_EXP;
  if (settings.runningShoes) want |= 1u << GB_RUN;
  if (settings.alwaysCatch && !host.nuzlockeOn) want |= 1u << GB_CATCH; // never in a NUZLOCKE run
  if (settings.easyFishing) want |= 1u << GB_FISH;
  if (settings.noHms) want |= 1u << GB_HM;
  while ((want &= gbHave) != gbIn) {
    if (gbIn)
      pk_cheats_unpatch(core);
    gbIn = 0;
    for (int i = 0; i < GB_PATCHES; i++) {
      if (!(want >> i & 1))
        continue;
      const struct pd_gb_patch *p = gb_patch_at(i);
      bool all = true;
      for (int k = 0; k < p->count && all; k++) {
        const struct pd_gb_write *w = &p->w[k];
        all = pk_cheats_patch(core, PK_GB_ROM_TAG + w->expectOff, w->expect, w->expectLen, PK_GB_ROM_TAG + w->off, w->value, w->len);
      }
      if (all) {
        gbIn |= 1u << i;
        continue;
      }
      gbHave &= ~(1u << i); // the cart's bytes weren't the ones expected: left out from now on, the rest put in again
      pk_cheats_unpatch(core);
      gbIn = 0;
      break;
    }
  }
}
static bool gb_catch_in(void) { return gbIn >> GB_CATCH & 1; }
static void gb_options_end(void) {
  if (gbIn && core)
    pk_cheats_unpatch(core); // the cart's own bytes back before its core goes
  gbHave = gbIn = 0;
}
#else
static void gb_options_find(const void *rom, size_t len, bool on) { (void)rom, (void)len, (void)on; }
static void gb_options_host(void) {}
static void gb_options_sync(void) {}
static void gb_options_end(void) {}
static bool gb_catch_in(void) { return false; }
#endif
static void level_cap_tick(void) {
  if (!host.levelCapSupported) {
    if (levelCapNow) level_cap_write(0);
    return;
  }
  int cap = levelCapNow;
  if (!settings.levelCap) cap = 0;
  else if (snap.valid) cap = pd_level_cap(&game, &snap, NULL);
  host.levelCapLevel = cap;
  if (cap != levelCapNow) level_cap_write(cap);
}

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
// Per-game settings (SETTINGS FOR): this game's own file, <pdDir>/games/<CRC32>.ini ("" = none), its keys for the rows.
static char gameSettingsPath[1100];
static char gameSettingsKeys[700];
static void settings_store(void);
static char pdDir[1050]; // <save dir>/pokedaisy: settings.ini and FLIGHT AREA's seen maps ("" = none)
/* What the option patches' finders found in a ROM, kept per game (<pdDir>/finds-<sha1>) once they ran: together they read a 32 MB hack
 * some twenty times over, a second or more of every start on a slow handheld. A finder that changes what it finds bumps
 * FINDS_VERSION. Only ever used where the ROM still holds what each write expects, so an odd file is a new search. */
#define FINDS_VERSION 1
struct pd_finds {
  uint32_t version, bytes, romLen;
  int32_t gated; // the WILD ENCOUNTERS patch was looked for (no switch known)
  int32_t tms, text, beep, poison, hm, ball, fish, wild, expOk, expByGame;
  struct pd_rom_write tmsW[PD_TM_SITES_MAX], textW[PD_TEXT_WRITES_MAX], beepW[PD_QUIET_WRITES_MAX], poisonW[PD_QUIET_WRITES_MAX],
      hmW[PD_HM_WRITES_MAX], ballW[1], fishW[PD_FISHING_WRITES], wildW[1];
  struct pd_qol_exp exp;
  uint32_t cap[2]; // LEVEL CAP by the game's own challenge option
};
static bool finds_hold(const struct pd_rom_write *w, int32_t n, int max, const uint8_t *rom, size_t len) {
  if (n < 0 || n > max)
    return false;
  for (int32_t i = 0; i < n; i++) {
    const uint32_t at = w[i].addr - 0x08000000u;
    if (w[i].len <= 0 || (size_t)w[i].len > sizeof w[i].expect || w[i].addr < 0x08000000u || (size_t)at + (size_t)w[i].len > len ||
        memcmp(rom + at, w[i].expect, (size_t)w[i].len))
      return false;
  }
  return true;
}
static bool finds_path(char *path, size_t size) {
  if (!*pdDir || strlen(game.sha1) != 40)
    return false;
  return snprintf(path, size, "%s/finds-%s", pdDir, game.sha1) < (int)size;
}
static bool finds_read(struct pd_finds *k, bool gated, const uint8_t *rom, size_t len) {
  char path[1150];
  FILE *f = finds_path(path, sizeof path) ? fopen(path, "rb") : NULL;
  if (!f)
    return false;
  const bool whole = fread(k, 1, sizeof *k, f) == sizeof *k && fgetc(f) == EOF;
  fclose(f);
  return whole && k->version == FINDS_VERSION && k->bytes == sizeof *k && k->romLen == len && k->gated == gated &&
         finds_hold(k->tmsW, k->tms, PD_TM_SITES_MAX, rom, len) && finds_hold(k->textW, k->text, PD_TEXT_WRITES_MAX, rom, len) &&
         finds_hold(k->beepW, k->beep, PD_QUIET_WRITES_MAX, rom, len) && finds_hold(k->poisonW, k->poison, PD_QUIET_WRITES_MAX, rom, len) &&
         finds_hold(k->hmW, k->hm, PD_HM_WRITES_MAX, rom, len) && finds_hold(k->ballW, k->ball, 1, rom, len) &&
         finds_hold(k->fishW, k->fish, PD_FISHING_WRITES, rom, len) && finds_hold(k->wildW, k->wild, 1, rom, len) &&
         finds_hold(k->exp.writes, k->exp.count, 2, rom, len) &&
         (!k->expOk || (k->exp.sent >= 0x02000000u && k->exp.sent < 0x0203FFFFu && k->exp.getexp < len));
}
static void finds_write(const struct pd_finds *k) {
  char path[1150], temp[1160];
  if (!finds_path(path, sizeof path))
    return;
  snprintf(temp, sizeof temp, "%s.tmp", path);
  FILE *f = fopen(temp, "wb");
  if (!f)
    return;
  bool ok = fwrite(k, 1, sizeof *k, f) == sizeof *k;
  ok = fclose(f) == 0 && ok;
  if (ok) {
    remove(path); // Windows' rename doesn't replace
    ok = rename(temp, path) == 0;
  }
  if (!ok)
    remove(temp);
}
static void finds_load(const uint8_t *rom, size_t len) {
  static struct pd_finds k; // too big for a handheld's stack
  const bool gated = game.cfg && !wildSwitch;
  if (!finds_read(&k, gated, rom, len)) {
    memset(&k, 0, sizeof k);
    k.version = FINDS_VERSION;
    k.bytes = sizeof k;
    k.romLen = (uint32_t)len;
    k.gated = gated;
    k.tms = pd_reusable_tm_find(rom, len, k.tmsW);
    k.text = pd_instant_text_find(rom, len, k.textW);
    k.beep = pd_low_hp_beep_find(rom, len, k.beepW);
    k.poison = pd_field_poison_find(rom, len, k.poisonW);
    k.hm = pd_qol_no_hms_find(rom, len, k.hmW, PD_HM_WRITES_MAX);
    bool byGame = false;
    k.expOk = pd_qol_exp_find(rom, len, &k.exp, &byGame);
    k.expByGame = byGame;
    if (!k.exp.getexp)
      pd_qol_challenge_cap(rom, len, k.cap);
    k.ball = pd_always_catch_find(rom, len, k.ballW);
    k.fish = pd_easy_fishing_find(rom, len, k.fishW);
    if (gated)
      k.wild = pd_wild_gate_at(rom, len, pd_wild_gate_find(rom, len), k.wildW);
    finds_write(&k);
  }
  memcpy(tmsWrites, k.tmsW, sizeof k.tmsW), tmsCount = k.tms;
  memcpy(textWrites, k.textW, sizeof k.textW), textCount = k.text;
  memcpy(beepWrites, k.beepW, sizeof k.beepW), beepCount = k.beep;
  memcpy(poisonWrites, k.poisonW, sizeof k.poisonW), poisonCount = k.poison;
  memcpy(hmWrites, k.hmW, sizeof k.hmW), hmCount = k.hm;
  memcpy(catchWrites, k.ballW, sizeof k.ballW), catchCount = k.ball;
  memcpy(fishWrites, k.fishW, sizeof k.fishW), fishCount = k.fish;
  wildGate = k.wildW[0], wildGateCount = k.wild;
  expShare = k.exp, expShareOk = k.expOk != 0, expShareByGame = k.expByGame != 0;
  memcpy(levelCapOwn, k.cap, sizeof k.cap);
}
/* The settings written back: through the game's own file while a game has one (SETTINGS FOR), else settings.ini. */
static void settings_store(void) {
  if (*gameSettingsPath) {
    pd_settings_save_game(&settings, settingsPath, gameSettingsPath, host.settingsThisGame);
    pd_settings_game_keys(gameSettingsPath, gameSettingsKeys, sizeof gameSettingsKeys);
  } else
    pd_settings_save(&settings, settingsPath);
}
/* SIDE BARS to the host, which draws beside the picture it shows (PD_ENV_SET_SIDE_BARS): the margins past this canvas
 * (a GBA game on ORIGINAL is its own 240x160 frame) are the host's, the ones inside it this core's. */
static void side_bars_send(void) {
  const struct pd_side_bars b = {settings.sideBars, *pdDir ? pdDir : "."};
  realEnv(PD_ENV_SET_SIDE_BARS, (void *)&b);
}

// NUZLOCKE (companion/Nuzlocke.kt, the 3DS host's pd_session.c): the run is this ROM's own file under
// <save dir>/pokedaisy/nuzlocke/<crc>.txt, fed from the companion's samples and edited from its tab.
static struct pd_nuz_tracker nuzTracker;
static bool nuzSupported, nuzOn;
static uint32_t romCrc;
static int fieldFlags;
static int sceneSent; // SCENE SPEEDS: the speed last handed to the host (scene_speed_tick)
static bool sceneFieldSeen; // the player has walked the field since the game started: menus count from then on
static int frames;
static bool pickGuess; // BEST EFFORT's guess is the running game (the pick section below)
// TRADE EVOS (TradeEvolution.kt, the 3DS host's pd_session.c): what each party slot becomes by trading, probed while
// the summary is open, then the game's own evolution scene on EVOLVE.
#define TRADE_MON_SIZE 100
#define EVO_MODE_TRADE 1
static bool tradeEvoOk;
static struct pd_hatch hatch; // QUICK HATCH: what this game needs for it, counter 0 = not offered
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

static uint8_t builtIn; // CHEATS' BUILT IN ones that are on (PD_CHEAT_*), this game's (builtin_tick)
static void cheats_apply(void) {
  if (!core)
    return;
  const bool on = settings.cheats && hasCheatFile;
  // RetroAchievements idle while one runs: the host hears it from here, as the cheats go in or out.
  bool active = (on && cheats_any_enabled(cheatText)) || (settings.cheats && builtIn);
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

/* CHEATS' BUILT IN (the app's BuiltInCheats; the 3DS's pd_helpers.c, keep in step), a GBA game's way: no code to find, the
 * game's own memory as the companion maps it, each this game's own and only while CHEATS is ON. INFINITE HP: gBattleMons[0] /
 * [2]'s HP back to full each frame while above 0 (a hit bigger than its whole HP still knocks it out); INFINITE PP: a move's
 * PP back to what it had as the Pokemon came out; both in its party record too (pd_party_refill); MAX MONEY: SaveBlock1's money held at the most the game allows, stored as
 * the game stores it, which its save keeps once the game saves. */
static uint8_t builtInWho[2][PD_BATTLER_WHO], builtInPp[2][4];
static bool builtInKept[2];
static unsigned builtInFrames; // of this battle (PD_PARTY_REFILL_EVERY)
static bool builtin_path(char *path, size_t len) {
  return *pdDir && game.sha1[0] && snprintf(path, len, "%s/builtin-%s", pdDir, game.sha1) < (int)len;
}
static void builtin_load(void) {
  const struct pd_config *cfg = game.cfg;
  uint8_t can = 0;
  if (PD_BE_IS_GBA() && cfg && !game.blocked) {
    if (cfg->battleMons)
      can |= PD_CHEAT_HP | PD_CHEAT_PP;
    if (!cfg->moneyUnknown && cfg->saveBlock1Ptr && cfg->saveBlock2Ptr)
      can |= PD_CHEAT_MONEY;
  }
  int on = 0;
  char path[1200];
  FILE *f = can && builtin_path(path, sizeof path) ? fopen(path, "r") : NULL;
  if (f) {
    if (fscanf(f, "%d", &on) != 1)
      on = 0;
    fclose(f);
  }
  host.builtInCheats = can;
  host.builtInOn = builtIn = (uint8_t)on & can;
  builtInKept[0] = builtInKept[1] = false;
}
static void builtin_flip(int bit) {
  if (!(host.builtInCheats & bit))
    return;
  host.builtInOn = builtIn ^= (uint8_t)bit;
  char path[1200];
  FILE *f = builtin_path(path, sizeof path) ? fopen(path, "w") : NULL;
  if (f) {
    fprintf(f, "%d\n", builtIn);
    fclose(f);
  }
  cheats_apply(); // RetroAchievements hear it
}
static bool builtin_block(uint32_t at, uint32_t *out) {
  if (game.cfg->staticSaveBlocks)
    *out = at;
  else if (!pd_lr_read_memory(core, at, out, 4))
    return false;
  return *out >= 0x02000000u && *out < 0x04000000u;
}
static void builtin_tick(void) {
  if (!builtIn || !settings.cheats)
    return;
  const struct pd_config *cfg = game.cfg;
  if (!snap.valid || !snap.inBattle)
    builtInKept[0] = builtInKept[1] = false, builtInFrames = 0;
  if ((builtIn & (PD_CHEAT_HP | PD_CHEAT_PP)) && snap.valid && snap.inBattle) {
    const struct pd_battle_layout *l = cfg->battleLayout ? cfg->battleLayout : &pd_battle_layout_vanilla;
    uint8_t mon[256];
    const bool party = builtInFrames++ % PD_PARTY_REFILL_EVERY == 0;
    for (int k = 0; k < 2 && l->size <= (int)sizeof mon; k++) {
      const uint32_t base = cfg->battleMons + (uint32_t)(k * 2) * (uint32_t)l->size;
      if (!pd_lr_read_memory(core, base, mon, (size_t)l->size) || !((mon[l->species] | mon[l->species + 1] << 8) & l->speciesMask))
        continue;
      if (builtIn & PD_CHEAT_HP) {
        const unsigned hp = mon[l->hp] | mon[l->hp + 1] << 8, max = mon[l->maxHp] | mon[l->maxHp + 1] << 8;
        if (hp > 0 && hp < max)
          pd_lr_write_memory(core, base + (uint32_t)l->hp, mon + l->maxHp, 2);
      }
      // A Pokemon switched in is another one: its PP as it came out is what's kept.
      uint8_t who[PD_BATTLER_WHO];
      pd_battler_who(l, mon, who);
      if (!builtInKept[k] || memcmp(who, builtInWho[k], sizeof who)) {
        memcpy(builtInWho[k], who, sizeof who);
        memcpy(builtInPp[k], mon + l->pp, 4);
        builtInKept[k] = true;
      }
      for (int m = 0; m < 4; m++) // PP that went up (an Ether)
        if (mon[l->pp + m] > builtInPp[k][m])
          builtInPp[k][m] = mon[l->pp + m];
      if (party) {
        // Its record in the party, which is what's left of it after the battle. Not a battler at 0 HP: the game is about to put
        // that in its record.
        uint32_t at;
        struct pd_party_patch fix[3];
        const bool hp = (builtIn & PD_CHEAT_HP) && (mon[l->hp] | mon[l->hp + 1] << 8) > 0;
        const int n = pd_party_refill(cfg, mon, k * 2, builtIn & PD_CHEAT_PP ? builtInPp[k] : NULL, hp, pd_lr_read_memory, core, &at, fix);
        for (int i = 0; i < n; i++)
          pd_lr_write_memory(core, at + (uint32_t)fix[i].off, fix[i].bytes, (size_t)fix[i].size);
      }
      if (!(builtIn & PD_CHEAT_PP))
        continue;
      uint8_t fixed[4];
      bool low = false;
      for (int m = 0; m < 4; m++) {
        fixed[m] = mon[l->pp + m] > builtInPp[k][m] ? mon[l->pp + m] : builtInPp[k][m];
        low |= fixed[m] != mon[l->pp + m];
      }
      if (low)
        pd_lr_write_memory(core, base + (uint32_t)l->pp, fixed, 4);
    }
  }
  uint32_t sb1, sb2, key = 0, money;
  if ((builtIn & PD_CHEAT_MONEY) && builtin_block(cfg->saveBlock1Ptr, &sb1) && builtin_block(cfg->saveBlock2Ptr, &sb2) &&
      (cfg->encryptionKeyOff < 0 || pd_lr_read_memory(core, sb2 + (uint32_t)cfg->encryptionKeyOff, &key, 4)) &&
      pd_lr_read_memory(core, sb1 + cfg->moneyOff, &money, 4)) {
    const uint32_t want = (cfg->maxMoney ? cfg->maxMoney : 999999u) ^ key;
    if (money != want)
      pd_lr_write_memory(core, sb1 + cfg->moneyOff, &want, 4);
  }
}

/* HIDE BATTLE MENU (the app's syncBattleMenuHide; the 3DS's pd_session.c, keep in step): with the companion on a second
 * screen, the game's action and move menus are left off its picture (pk_wide.c finds them by their shape each frame), the
 * companion's battle buttons show the game's own cursor, and the D-pad moves it round their layout. FireRed, LeafGreen
 * and Emerald's engine. armGBA's renderer can't be hooked: its edit goes in before the frame and out after it. */
static bool menuHideOk;
static unsigned menuSteerWas;
static void menu_hide_setup(bool plain) {
  const struct pd_config *cfg = game.cfg;
  menuHideOk = PD_BE_IS_GBA() && !plain && cfg && cfg->actionCursor && cfg->moveCursor && cfg->battleTypeFlags &&
               (!strncmp(game.code, "BPR", 3) || !strncmp(game.code, "BPG", 3) || !strncmp(game.code, "BPE", 3) ||
                !strncmp(game.code, "PUV", 3)) &&
               (game.retail || game.guide == PD_GUIDE_FIRERED || game.guide == PD_GUIDE_LEAFGREEN ||
                game.guide == PD_GUIDE_EMERALD || game.guide == PD_GUIDE_EMERALD_LEGACY);
  menuSteerWas = menuSteerTakes = 0;
  ui.hiddenMenuCursor = -1;
  pk_battle_menu_hide(core, 0, 0);
#ifdef PD_ARMGBA
  pk_wide_vram_stores(1);
#endif
}
static bool menu_hide_on(void) { return menuHideOk && settings.hideBattleMenu && dualOn; }
/* One step on the companion's layout: FIGHT (0) over BAG (1), RUN (3) and POKEMON (2), side by side. */
static int menu_steer_next(int cell, unsigned key) {
  if (key & 1u << UP) return 0;
  if (key & 1u << DOWN) return cell == 0 ? 3 : cell;
  if (key & 1u << LEFT) return cell == 0 || cell == 3 ? 1 : cell == 2 ? 3 : cell;
  if (key & 1u << RIGHT) return cell == 0 || cell == 3 ? 2 : cell == 1 ? 3 : cell;
  return cell;
}
/* Before the game's frame: the menus' edit asked for, and the D-pad's step taken on the hidden action menu. */
static void menu_hide_before(void) {
  menuSteerTakes = 0;
  if (!menuHideOk)
    return;
  const unsigned dirs = 1u << UP | 1u << DOWN | 1u << LEFT | 1u << RIGHT;
  const unsigned keys = maskGame ? 0 : held & ~shortcutBlocked & dirs, fresh = keys & ~menuSteerWas;
  menuSteerWas = keys;
  const bool on = menu_hide_on();
  if (on && !shortcutExclusive && pk_battle_menu_hidden() == 160 && pd_binput_state(&gameInput) == PD_BATTLE_ACTION) {
    menuSteerTakes = dirs;
    const uint32_t at = game.cfg->actionCursor + (uint32_t)gameInput.battler;
    uint8_t cell = 0xFF;
    if (fresh && pd_lr_read_memory(core, at, &cell, 1) && cell < 4) {
      const uint8_t next = (uint8_t)menu_steer_next(cell, fresh);
      if (next != cell)
        pd_lr_write_memory(core, at, &next, 1);
    }
  }
  pk_battle_menu_hide(core, on ? 1 : 0, game.cfg->battleTypeFlags);
  if (on)
    pk_wide_before_frame(core);
}
/* After it: the edit out again, and the game's cursor for the companion's buttons (the app's menuOnCompanion). */
static void menu_hide_after(void) {
  if (!menuHideOk)
    return;
  menuSteerTakes = 0;
  const bool on = menu_hide_on();
  if (on)
    pk_wide_after_frame(core);
  int cell = -1;
  const int hidden = on ? pk_battle_menu_hidden() : 0;
  const enum pd_battle_state st = hidden ? pd_binput_state(&gameInput) : PD_BATTLE_NONE;
  const bool moves = hidden == 320 && st == PD_BATTLE_MOVE;
  if ((hidden == 160 && st == PD_BATTLE_ACTION) || moves) {
    uint8_t v = 0xFF;
    const uint32_t at = (moves ? game.cfg->moveCursor : game.cfg->actionCursor) + (uint32_t)gameInput.battler;
    if (pd_lr_read_memory(core, at, &v, 1) && v < 4)
      cell = moves ? 4 + v : v;
  }
  ui.hiddenMenuCursor = cell;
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
  case PD_NUZ_EDIT_DEAD: pd_nuz_set_dead(r, ui.nuzPersonality, ui.nuzSpecies, true, host.nuzAreaName); break;
  case PD_NUZ_EDIT_ALIVE: pd_nuz_set_dead(r, ui.nuzPersonality, ui.nuzSpecies, false, ""); break;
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

/* QUICK HATCH (pd_qol.h): the summary's HATCH. */
static uint32_t hatch_call(void *ctx, uint32_t fn, uint32_t a0, uint32_t a1, uint32_t a2, bool *ok) {
  (void)ctx;
  return game_call(fn, a0, a1, a2, 0, ok);
}
static void quick_hatch(void) {
  const int slot = ui.summarySlot;
  if (!hatch.counter || !settings.quickHatch || !game.cfg || slot < 0 || slot >= 6) return;
  if (!trade_evo_field() || !pk_call_safe(core)) {
    notice("Not now: close the game's menus first");
    return;
  }
  bool done = false;
  notice(pd_quick_hatch(&game, &hatch, slot, slot < snap.partyCount ? snap.party[slot].personality : 0, hatch_call,
                        pd_lr_read_memory, pd_lr_write_memory, core, &done));
  if (!done) return;
  ui.summarySlot = -1;
  companion = false; // the walk is the game's: back to it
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
  pd_mkdir(pdStates);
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
static int hudNativePx; // the window's pixels a HUD pixel gets (PD_ENV_GET_HUD_ROOM): 0 = the old picture over the box
static int hudBox[4];   // the box the host puts it in, on the canvas
// The companion as a window over the running game, for a frontend that shows one (PD_ENV_SET_COMPANION: the Linux /
// Windows host): its own picture, sized for the window (pd_companion_size), the game's canvas under it, dimmed.
static bool companionHost;
static uint32_t *compPx, *compInner;
static int compFine = 1;               // pixels a unit of this frame's window picture (look_fine)
static int compW, compH;               // this window's picture (companion_window); the companion is drawn PD_COMPANION_PAD inside it
static struct pd_companion compReply;  // the host's last answer: the mouse over the window
/* VIEW MODERN and the smooth fonts in the window (PD_ENV_GET_LOOK): the host's drawing, installed once it lends it, and
 * kept off (pd_modern_suspend) but while the window is drawn at the host's own pixels. compCap: what compPx / compInner
 * hold, in pixels. */
static bool lookLent;
static size_t compCap;
static int look_ask(int w, int h) {
  const bool was = lookLent;
  const int k = pd_look_lend_ask(realEnv, w, h, &lookLent);
  if (lookLent && !was)
    pd_look_apply(&game, &settings);
  return k;
}
/* The pixels a unit this frame's window is drawn at: the host's scale (at most 4: past it the host smooths it up) while
 * VIEW is MODERN or FONT TYPE smooth, else 1. Grows the buffers for it; 1 when they can't grow. */
static int look_fine(void) {
  const int s = pd_look_lend_fine(look_ask(compW, compH), &settings);
  if (s < 2)
    return 1;
  const size_t need = (size_t)compW * compH * s * s;
  if (need > compCap) {
    uint32_t *a = realloc(compPx, need * sizeof *a), *b = a ? realloc(compInner, need * sizeof *b) : NULL;
    if (a)
      compPx = a;
    if (!b)
      return 1;
    compInner = b;
    compCap = need;
  }
  return s;
}
/* The companion filling the picture (a screen too small for its window) at the panel's own pixels, as the window is
 * drawn: the canvas [frameFine] pixels a unit and the frame that much larger, while it fits the maximum the frontend was
 * told (a 640x480 panel's 320x240 canvas: 2) and the host lends its drawing; 1 = as before. Not while the web page shows
 * the frame live (it reads it a pixel a unit). */
static bool webLive; // the web page's second screen this frame (retro_run's webOn)
static int panel_room_h(void);
static bool canvas_reserve(size_t n);
static int fill_fine(void) {
  if (!realEnv || panelW <= 0 || panelH <= 0 || webLive || CW <= 0 || CH <= 0)
    return 1;
  look_ask(CW, CH); // the host's drawing, installed (its scale is the window's, not this)
  if (!lookLent || !pd_wants_fine_canvas(&settings))
    return 1;
  int f = panelW / CW < panel_room_h() / CH ? panelW / CW : panel_room_h() / CH;
  if (f > 4)
    f = 4;
  while (f > 1 && (CW * f > CWMAX || CH * f > CHMAX))
    f--;
  if (f < 2 || !canvas_reserve((size_t)CW * CH * f * f))
    return 1;
  return f;
}
static bool compTouchWas, compDimHeld;
// The frontend's own settings in the companion's SETTINGS (PD_ENV_FRONT_ROWS): its rows, and a row pressed for it.
static struct pd_front_rows frontRows;
static int frontPress = -1;
static int hudNativePct; // SIZE the picture goes over the box for: 100 the whole box, 50 its four corners
static uint32_t *hudPixels;
static const uint32_t *hudSent; // the picture last drawn: hudPixels, or draw_hud_window's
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
static bool itemsOk, pcOk, bikeOk, healOk;
/* BOXES: the PC's boxes read live (BoxesScreen.kt) and the moves (BoxSwap.kt), which wait for a frame the game's code
 * can be called in - the 3DS host's ui.boxes / boxAsk / pd_items. */
static struct pd_boxes boxes;
static bool boxesOk, boxMovesOk;
// MISSIONS (pd_missions.h): the game's own mission log, read while its tab is open.
static struct pd_mission_log missionLog;
static bool missionsOk;
static int boxAsk;
static enum { JOB_NONE, JOB_PC, JOB_SAVE, JOB_HEAL, JOB_REPEL, JOB_BIKE, JOB_BIKE_WAIT, JOB_BIKE_RESTORE } job;
static int jobItem, jobFrames, jobTries, repelSel, repelKinds[REPEL_KINDS], repelKindCount;
static bool repelList, bikeWasRiding, bikeTook;
/* SAVE GAME (game_save.h): its question's list, and whether this game's save was backed up since it was opened. */
static struct game_save gameSave;
static bool saveList, saveBackedUp;
static int saveSel;
static const char *const saveNames[2] = {"YES", "NO"};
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
/* The shared battle input (pd_binput.h, the app's BattleInputController): the BATTLE tab's FIGHT / BAG / POKEMON / RUN and
 * moves press the game's own menus. A GBA game's, and Polished Crystal's (which also runs its field actions through it). */
static bool battleInputOn;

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
  if (!pd_binput_field_start(&gameInput, PD_FIELD_USE, item, 0))
    notice(pd_field_input_message(&gameInput.field));
}

static bool polished_potion(int item) {
  return item == PD_PC_POTION;
}


/* An expansion hack nobody mapped, read from itself (pd_expansion_auto.h, the app's ExpansionAuto): its config, set up at
 * load when nothing else reads the game (no config, no kept pick), settled from the running game: the bag and money
 * once the key they're hidden with is known, the battle's record size in a battle. */
static char kitNotice[700]; // said once the game is up
static struct pd_config *xautoCfg;
static struct pd_xauto xauto;
static void xauto_setup(void) {
  pd_xauto_free(xautoCfg);
  xautoCfg = NULL;
  if (!PD_BE_IS_GBA() || !(xautoCfg = pd_xauto_setup(&game, &xauto)))
    return;
  fprintf(stderr, "pokedaisy: expansion %d.%d.%d read by itself (%d species, %d moves, %d items, %d places)\n", xauto.major,
          xauto.minor, xauto.patch, xauto.speciesCount, xauto.moveCount, xauto.itemCount, xauto.sectionCount);
}

/* The player's game kit for this ROM (linux/kit_files.c), if one of the kits folders has it: the game is read with the kit's
 * config, names and map from its start to its end. Kits are in kits/ in the host's data folder; under another frontend in
 * pokedaisy/kits/ in its system or save folder. */
static struct pd_kit *kit;
static void kit_drop(void) {
  if (!kit)
    return;
  if (game.cfg == &kit->cfg)
    game.cfg = NULL;
  game.kitMap = NULL;
  game.title = "";
  pd_kit_free(kit);
  kit = NULL;
}

static void kit_setup(uint32_t crc) {
  kit_drop();
  if (!PD_BE_IS_GBA() || !game.rom)
    return;
  const char *sys = NULL;
  char own[1100] = "", sysDir[1100] = "", sysOwn[1100] = "", why[600];
  bool ours = false;
  if (realEnv(RETRO_ENVIRONMENT_GET_SYSTEM_DIRECTORY, &sys) && sys && *sys) {
    snprintf(sysDir, sizeof sysDir, "%s/kits", sys);
    snprintf(sysOwn, sizeof sysOwn, "%s/pokedaisy/kits", sys);
  }
  if (*pdDir)
    snprintf(own, sizeof own, "%s/kits", pdDir);
  const char *dirs[] = {sysDir, sysOwn, strcmp(own, sysOwn) ? own : ""};
  struct pd_kit_rom r = {game.rom, game.romSize, game.sha1, crc, game.code};
  kit = pd_kit_files_find(dirs, 3, &r, why, &ours);
  if (!kit) {
    if (*why && (ours || !game.cfg)) // a file that isn't a kit: only where the game has nothing else (the log always says)
      snprintf(kitNotice, sizeof kitNotice, "GAME KIT NOT USED: %s", why);
    return;
  }
  pd_game_use_kit(&game, kit);
  fprintf(stderr, "pokedaisy: read with the game kit %s v%d (%d values this version has no use for)\n", kit->name, kit->version, kit->passedOver);
  snprintf(kitNotice, sizeof kitNotice, "GAME KIT: %s", kit->name);
  if (kit->wideBase && !pk_wide_knows(crc)) { // its EXPAND: the base row with the kit's own addresses
    int32_t row[PK_WIDE_ADDRS];
    if (pk_wide_row(kit->wideBase, row, PK_WIDE_ADDRS)) {
      for (int i = 0; i < PD_KIT_WIDE_FIELDS && i < PK_WIDE_ADDRS; i++)
        if (kit->wideSet[i])
          row[i] = (int32_t)kit->wide[i];
      pk_wide_add_derived(crc, kit->wideBase, row, PK_WIDE_ADDRS);
    }
  }
}

static bool day_night_game(void);
static void day_night_reset(void);
static void follower_setup(uint32_t crc);
static void ride_setup(void);
static void ride_stop(void);
static void ride_tick(void);
static void text_look_refresh(void);
static void follower_stop(void);

static void snapshot(void) {
  if (xautoCfg && game.cfg == xautoCfg)
    pd_xauto_settle(xautoCfg, &xauto, pd_lr_read_memory, core); // reads only; the key once, the battle's layout in a battle
  pd_snapshot_read(&snap, &game, pd_lr_read_memory, core);
  snapSerial++;
  if (pickGuess && !snap.partyCount) // a guess no party confirms reads the battle byte at another game's address
    snap.inBattle = false;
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
  bool can = expShareOk;
#ifndef PD_ARMGBA
  can = can || (gbIn >> GB_EXP & 1);
#endif
  if (!settings.expShare || !can || !snap.valid || !snap.inBattle)
    return;
  uint8_t mask = 0;
  for (int i = 0; i < snap.partyCount && i < PD_PARTY_SIZE; i++) {
    const struct pd_mon *m = &snap.party[i];
    if (!m->egg && m->species > 0 && m->hp > 0)
      mask |= (uint8_t)(1u << i);
  }
#ifndef PD_ARMGBA
  if (gbIn >> GB_EXP & 1) { // a Game Boy game's participants byte
    uint8_t was;
    if (mask && pd_lr_read_memory(core, gbPatches.expFlags, &was, 1) && was != mask)
      pd_lr_write_memory(core, gbPatches.expFlags, &mask, 1);
    return;
  }
#endif
  uint8_t now[2]; // a foe flank each
  if (!mask || !pd_lr_read_memory(core, expShare.sent, now, 2) || !pd_qol_exp_mark(&expShare, now, mask))
    return;
  now[0] = now[1] = mask;
  pd_lr_write_memory(core, expShare.sent, now, 2);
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
/* GAME CLOCK (GameClock in the app, keep in sync): the game starts at MORNING 7:00, DAY 13:00 or NIGHT 23:00 today and
 * runs on from there; REAL is the machine's own time. Kept per game (pdDir/clock-<sha1>), handed to mGBA's clock as an
 * offset from the machine's (mGBA reads it each time the game reads the clock). Every game with a clock: the GBA's and
 * Gold / Silver / Crystal's, not Red / Blue / Yellow. armGBA's libretro layer sets the cartridge clock itself every frame
 * (clock.c: the device's time plus its CLOCK OFFSET option, which wins over gpio.clock's hook), so there GAME CLOCK answers
 * that option (armgba_clock_days / armgba_clock_hours, whole hours: env_wrap) and has it read again (an option update). */
static char clockPath[1200];
static int clockSaved = -1;
static bool game_clock_supported(void) {
#ifdef PD_ARMGBA
  return gba != NULL;
#else
  if (!core) return false;
  if (PD_BE_IS_GBA()) return true;
  return game.cfg && game.cfg->gb && game.cfg->gb->gen == 2;
#endif
}
static void game_clock_apply(void) {
  if (!host.gameClockSupported) return;
  int64_t offset = 0;
  if (settings.gameClock > 0 && settings.gameClock < 4) {
    static const int hours[] = { 0, 7, 13, 23 };
    const time_t now = time(NULL);
    struct tm *t = localtime(&now);
    if (t) {
      struct tm target = *t;
      target.tm_hour = hours[settings.gameClock];
      target.tm_isdst = -1;
      offset = (int64_t)(mktime(&target) - now);
    }
  }
#ifdef PD_ARMGBA
  clockOwned = settings.gameClock > 0;
  long hours = (long)((offset >= 0 ? offset + 1800 : offset - 1800) / 3600);
  snprintf(clockHours, sizeof clockHours, "%ld", hours < -23 ? -23L : hours > 23 ? 23L : hours);
  clockUpdate = true;
#else
  if (!core) return;
  pk_core_clock_offset(core, offset);
#endif
}
static void undo_free(void); // UNDO TURN's ring (below, beside retro_unserialize)
static void boss_free(void);  // BOSS RETRY's state (below)
static void ball_setup(void); // LAST BALL (below)
static void shiny_setup(void); // SHINY ODDS (below)
static void shiny_tick(void);
static void wild_pin_reset(void); // WILD PIN (below)
static void game_clock_setup(void) {
  settings.gameClock = 0;
  clockPath[0] = 0;
  host.gameClockSupported = game_clock_supported();
  if (host.gameClockSupported && *pdDir && game.sha1[0]) {
    snprintf(clockPath, sizeof clockPath, "%s/clock-%s", pdDir, game.sha1);
    FILE *f = fopen(clockPath, "r");
    int n = 0;
    if (f && fscanf(f, "%d", &n) == 1 && n >= 0 && n < 4) settings.gameClock = n;
    if (f) fclose(f);
  }
  clockSaved = settings.gameClock;
  game_clock_apply();
}
static void game_clock_changed(void) {
  if (settings.gameClock == clockSaved) return;
  clockSaved = settings.gameClock;
  if (clockPath[0]) {
    FILE *f = fopen(clockPath, "w");
    if (f) {
      fprintf(f, "%d\n", settings.gameClock);
      fclose(f);
    }
  }
  game_clock_apply();
}
/* SPOILERS (pd_spoilers.h): the choice, the companion's seen list and the reveals in <pdDir>/spoilers-<sha1>, written
 * when they change (checked every second). */
static char spoilPath[1200];
static char spoilText[65536];
static void spoil_save(void) {
  if (!spoilPath[0] || !pd_spoil.dirty) return;
  pd_spoil.dirty = false;
  const size_t n = pd_spoil_text(spoilText, sizeof spoilText);
  char temp[1300];
  snprintf(temp, sizeof temp, "%s.tmp", spoilPath);
  FILE *f = fopen(temp, "w");
  if (!f) return;
  bool ok = fwrite(spoilText, 1, n, f) == n;
  ok = fclose(f) == 0 && ok;
  if (ok) {
    remove(spoilPath);
    ok = rename(temp, spoilPath) == 0;
  }
  if (!ok) remove(temp);
}
static void spoil_setup(void) {
  pd_spoil_reset();
  spoilPath[0] = 0;
  host.spoilersSupported = *pdDir && game.sha1[0] && game.cfg;
  if (!host.spoilersSupported) return;
  snprintf(spoilPath, sizeof spoilPath, "%s/spoilers-%s", pdDir, game.sha1);
  FILE *f = fopen(spoilPath, "r");
  if (!f) return;
  const size_t n = fread(spoilText, 1, sizeof spoilText - 1, f);
  fclose(f);
  spoilText[n] = 0;
  pd_spoil_parse(spoilText);
}
static void spoil_tick(void) {
  if (!host.spoilersSupported) return;
  if (snap.valid && frames % 30 == 0) pd_spoil_sample(&snap, boxesOk ? &boxes : NULL);
  if (frames % 60 == 0) spoil_save();
}
/* SHINY HUNT (pd_hunt.h): this game's hunts in <pdDir>/hunts-<sha1> (the app's HuntLog text), counted from a sample a
 * second and every state load or restart; LOAD STATE and RESTART wait while a shiny is out (pd_hunt_load_held). */
static char huntPath[1200];
static char huntText[32768];
static int64_t wall_ms(void) { return (int64_t)time(NULL) * 1000; }
static void hunt_save(void) {
  if (!huntPath[0] || !pd_hunts.dirty) return;
  pd_hunts.dirty = false;
  const size_t n = pd_hunt_text(huntText, sizeof huntText);
  char temp[1300];
  snprintf(temp, sizeof temp, "%s.tmp", huntPath);
  FILE *f = fopen(temp, "w");
  if (!f) return;
  bool ok = fwrite(huntText, 1, n, f) == n;
  ok = fclose(f) == 0 && ok;
  if (ok) {
    remove(huntPath);
    ok = rename(temp, huntPath) == 0;
  }
  if (!ok) remove(temp);
}
static void hunt_setup(void) {
  pd_hunts_reset();
  huntPath[0] = 0;
  // A game with shinies: Gen 1 has none.
  host.huntSupported = *pdDir && game.sha1[0] && game.cfg && !(game.cfg->gb && game.cfg->gb->gen == 1);
  host.huntCanRestart = false; // the host's own reset (retro_reset) is the restart here
  if (!host.huntSupported) return;
  snprintf(huntPath, sizeof huntPath, "%s/hunts-%s", pdDir, game.sha1);
  FILE *f = fopen(huntPath, "r");
  if (!f) return;
  const size_t n = fread(huntText, 1, sizeof huntText - 1, f);
  fclose(f);
  huntText[n] = 0;
  pd_hunt_parse(huntText);
}
/* FieldHud's HuntCount: the active hunt's count, its target and the chance of a shiny by now (the HUD part and WINGS). */
static void hud_hunt_state(void) {
  const struct pd_hunt *h = host.huntSupported && !(settings.hudHidden >> PD_HUD_HUNT & 1) ? pd_hunt_active() : NULL;
  hudState.hunting = h != NULL;
  hudState.huntCount = h ? h->count : 0;
  hudState.huntTarget = h ? h->target : 0;
  const int odds = h ? pd_hunt_odds_of(h) : 0;
  hudState.huntChance = h && odds > 0 ? (int)(pd_hunt_chance_by(h->count, odds) * 100) : -1;
}
static void hunt_tick(void) {
  if (!host.huntSupported) return;
  if (snap.valid && frames % 60 == 0) {
    const struct pd_hunt_found f = pd_hunt_sample(&game, &snap, host.shinyAlertSupported, wall_ms());
    if (f.any) {
      char name[64], num[24], msg[160];
      pd_species_name(&game, f.species, name, sizeof name);
      snprintf(num, sizeof num, "%d", f.count);
      if (f.repeat)
        snprintf(msg, sizeof msg, "Same %s as last time: wait a moment longer before you go", name);
      else if (f.phase)
        snprintf(msg, sizeof msg, "SHINY %s! A phase after %s: the hunt goes on", name, num);
      else
        snprintf(msg, sizeof msg, "SHINY %s! Found after %s", name, num);
      notice(msg);
      messageFrames = f.repeat ? 180 : 300;
      if (!f.repeat) { // fast-forward and turbo stop for a shiny
        if (pdHost)
          quick_ff_set(false);
        quickFf = false;
      }
    }
  }
  if (frames % 120 == 0) hunt_save();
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
  pd_hunt_shiny_shown(true, wall_ms());
  int after = shinyHunt;
  shinyHunt = 0;
  shiny_hunt_save();
  host.shinyHuntCount = shinyHunt;
  char name[64], msg[160];
  const char *shown = pd_species_name(&game, hit->species, name, sizeof name);
  snprintf(msg, sizeof msg, "SHINY %s! After %d wild battles", shown, after);
  if (pd_hunt_active()) return; // a hunt going says it itself (hunt_tick)
  notice(msg);
  messageFrames = 300;
  if (pdHost)
    quick_ff_set(false);
  quickFf = false;
}

/* UNCAUGHT ALERT (the app's GameUncaughtAlert; the 3DS's pd_helpers.c, keep in step): a wild foe the Pokedex hasn't caught,
 * named once a battle. Fed once a snapshot, not once a frame: the first samples of a battle can hold the last one's foes. */
static struct pd_uncaught uncaught;
static unsigned uncaughtSerial;
static int uncaught_dex(void *ctx, int species) {
  (void)ctx;
  const int dex = pd_dex_national(&game, species);
  return dex > 0 ? dex : 0;
}
static int uncaught_caught(void *ctx, int dex) {
  (void)ctx;
  return snap.dexOk ? (pd_dex_caught(&snap, dex) ? 1 : 0) : -1;
}
static void uncaught_tick(void) {
  if (!settings.uncaughtAlert || !host.uncaughtAlertSupported || !snap.valid) {
    memset(&uncaught, 0, sizeof uncaught);
    return;
  }
  if (uncaughtSerial == snapSerial)
    return;
  uncaughtSerial = snapSerial;
  struct pd_uncaught_foe foes[2];
  int n = 0;
  const int at[2] = {PD_POS_OPPONENT_LEFT, 3};
  char name[40];
  for (int i = 0; snap.inBattle && i < 2; i++) { // one the game's tables can't name, or at no real level: a battle read wrong
    const struct pd_battle_mon *b = &snap.battlers[at[i]];
    const char *shown = b->species ? pd_species_name(&game, b->species, name, sizeof name) : NULL;
    if (shown && shown[0] && b->level >= 1 && b->level <= 100)
      foes[n++] = (struct pd_uncaught_foe){b->species, b->level, b->maxHp, 0};
  }
  const bool menuUp = snap.battleState == PD_BATTLE_ACTION || snap.battleState == PD_BATTLE_MOVE ||
                      snap.battleState == PD_BATTLE_BAG_OPEN || snap.battleState == PD_BATTLE_PARTY_OPEN;
  const int found = pd_uncaught_sample(&uncaught, snap.inBattle, snap.inBattle ? (snap.isTrainer ? 1 : 0) : -1, foes, n, menuUp,
                                       uncaught_caught, uncaught_dex, NULL);
  if (found < 0)
    return;
  char msg[96];
  pd_trf(msg, sizeof msg, "Not caught yet: {0}!", pd_species_name(&game, foes[found].species, name, sizeof name), NULL, NULL, NULL);
  notice(msg);
  messageFrames = 360; // GameUncaughtAlert.NOTICE_MILLIS
  noticeCorner = true;
}

/* Whether the host's status bar is over the game now. The GBA quick menu leaves it up, so the picture under it doesn't
 * move as the menu opens; a Game Boy game's takes the whole screen, as the companion does. */
static bool status_bar_shown(void) {
  return statusHost && settings.statusBar && haveGame && !companion && !(quickOpen && !PD_BE_IS_GBA());
}
/* The screen's height the game's picture has: what the bar leaves of it. */
static int panel_room_h(void) { return status_bar_shown() ? panelH - pd_status_bar_height(panelH) : panelH; }

/* The status bar's facts for a host that draws it (PD_ENV_SET_STATUS_BAR): the same snapshot the companion and HUD
 * read, sent every frame; the host keeps its own clock and battery. */
static void send_status_bar(void) {
  if (!realEnv)
    return;
  struct pd_status_bar st;
  memset(&st, 0, sizeof st);
  st.title = game.title;
  st.place = snap.mapsec >= 0 ? pd_mapsec_name(&game, snap.mapsec) : NULL;
  if (st.place && !strcmp(st.place, "SPECIAL")) // Gen 2's landmark 0: no place (the title, a link room)
    st.place = NULL;
  st.money = snap.money >= 0 ? (int)snap.money : -1;
  st.enabled = settings.statusBar;
  st.active = status_bar_shown();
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

/* FLIGHT AREA: ANYWHERE, unless SPOILERS hides (then only where the save has been, the app's GameFlight). */
static bool flight_anywhere(void) { return settings.flightAnywhere && !pd_spoil_hiding(); }

/* FLIGHT AREA's seen maps as flight_route takes them (NULL = anywhere, or none known yet). */
static const struct flight_area *scenic_area(void) {
  static struct flight_area a;
  if (flight_anywhere() || pd_flight_area_count() <= 0)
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
  pd_flight_area_sync(core, flight_anywhere(), true); // the maps up to date before the route is planned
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
    hud_hunt_state();
    info.huntCount = hudState.hunting ? hudState.huntCount : -1;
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

static bool hud_pick_crowded(void *ctx, const struct hud_fit *f) {
  struct hud_state h = *(const struct hud_state *)ctx;
  h.compact = f->compact;
  h.mini = false;
  return hud_crowded(&game, &snap, &h, &settings, f->w);
}

/* The HUD drawn for the window, for a host that can say how many of its pixels there are: the app's full-size parts at the
 * finest whole size that suits the screen, where the canvas (the game's own pixels) only has room for the mini HUD. */
static bool draw_hud_window(int x, int y, int w, int h) {
  struct pd_hud_room room = {x, y, w, h, 0, 0};
  if (!hudHost || !realEnv || !realEnv(PD_ENV_GET_HUD_ROOM, &room) || room.out_w < 160 || room.out_h < 144)
    return false;
  static size_t cap;
  static uint32_t *px;
  const struct hud_fit fit = hud_fit_window(room.out_w, room.out_h, settings.hudSize, hud_pick_crowded, &hudState);
  const size_t need = (size_t)fit.w * fit.h;
  if (need > cap) {
    uint32_t *more = realloc(px, need * sizeof *px);
    if (!more)
      return false;
    px = more;
    cap = need;
    hudDrawnKey = 0;
  }
  hudState.mini = false;
  hudState.compact = fit.compact;
  const uint32_t key = hud_key(&game, &snap, &hudState, &settings) ^ (uint32_t)(fit.w * 65599 + fit.h) ^ 0x80000000u;
  if (key != hudDrawnKey || fit.w != hudW || fit.h != hudH || hudSent != px) {
    struct pd_canvas hc;
    pd_canvas_init(&hc, fit.w, fit.h, px);
    hudShown = hud_draw(&hc, &game, &snap, &hudState, &settings, &hudHits);
    quick_finish(&hc);
    hudDrawnKey = key;
    hudW = fit.w;
    hudH = fit.h;
    hudSent = px;
  }
  hudState.compact = false;
  hudBox[0] = x, hudBox[1] = y, hudBox[2] = w, hudBox[3] = h;
  // PD_ENV_GET_HUD_POINTER is on the picture as the host places it: the whole canvas is the HUD's (hud_hit_at).
  hudOx = hudOy = 0;
  hudTW = CW;
  hudTH = CH;
  hudPct = hudNativePct = 100;
  hudScale = 1;
  hudNativePx = fit.px;
  hudNativeOn = hudShown;
  return true;
}

/* HINTS ON GAME (pd_game_move_hints; the 3DS's pd_session.c): the multipliers in a Game Boy game's own move list, while it
 * waits (and a few frames past a cursor move's busy gap: Yellow's is 2). Drawn for the window through the HUD's place,
 * which is empty in a battle; a frontend that can't draw it gets it in the canvas. */
static int hintsHold;
static bool hints_wanted(void) {
  if (!host.hintsOnGameSupported || settings.noGameHints || settings.hideHints || settings.noBattleInfo || !snap.valid || !snap.inBattle) {
    hintsHold = 0;
    return false;
  }
  int cur;
  const enum pd_battle_state st = pd_gb_battle_menu(game.cfg->gb, pd_lr_read_memory, core, &cur);
  if (st == PD_BATTLE_MOVE)
    hintsHold = 12;
  else if (st != PD_BATTLE_BUSY || hintsHold <= 0)
    hintsHold = 0;
  else
    hintsHold--;
  return hintsHold > 0;
}
static void draw_hints(void) {
  // The game's own picture on the canvas: in EXPAND's it is the middle, 1:1.
  const int gs = wideReady ? canvasScale : game_scale(gameW, gameH);
  const int w = (int)gameW * gs, h = (int)gameH * gs, x = (CW - w) / 2, y = (CH - h) / 2;
  struct pd_hud_room room = {x, y, w, h, 0, 0};
  const bool native = hudHost && realEnv && realEnv(PD_ENV_GET_HUD_ROOM, &room) && room.out_w >= (int)gameW && room.out_h >= (int)gameH;
  static uint32_t *px;
  static size_t cap;
  int cw = CW, ch = CH, unit = 1;
  if (native) { // a tag as tall as a row of the game's text, in whole window pixels
    unit = room.out_w * 8 / (int)gameW / UI_TAG_H;
    unit = unit < 1 ? 1 : unit;
    cw = room.out_w / unit;
    ch = room.out_h / unit;
  }
  const size_t need = (size_t)cw * ch;
  if (need > cap) {
    uint32_t *more = realloc(px, need * sizeof *px);
    if (!more)
      return;
    px = more;
    cap = need;
  }
  for (size_t i = 0; i < need; i++)
    px[i] = QUICK_CLEAR;
  struct pd_canvas c;
  pd_canvas_init(&c, cw, ch, px);
  const struct pd_glyph *glyphs = NULL;
  int glyphCount = 0;
  pd_font_get(&glyphs, &glyphCount);
  pd_font_set(NULL, 0);
  pd_font_size_set(1);
  const int scale = native ? cw * 256 / (int)gameW : gs * 256;
  const bool drew = pd_game_move_hints(&c, &game, &snap, native ? 0 : x, native ? 0 : y, scale, scale);
  pd_font_size_set(0);
  pd_font_set(glyphs, glyphCount);
  if (!drew)
    return;
  quick_finish(&c);
  if (!native) {
    blend_overlay(px, cw, ch, 1, 0, 0);
    return;
  }
  hudSent = px;
  hudW = cw;
  hudH = ch;
  hudBox[0] = x, hudBox[1] = y, hudBox[2] = w, hudBox[3] = h;
  hudNativePct = 100;
  hudNativePx = unit;
  hudNativeOn = true;
}

/* The HUD over the game's own picture, a canvas pixel a game pixel: SIZE picks the mini HUD (SMALL, NORMAL) or the full
 * one (LARGE). */
static void draw_hud(void) {
  hudNativeOn = false;
  int gs = game_scale(gameW, gameH);
  int ax = (CW - (int)gameW * gs) / 2, ay = (CH - (int)gameH * gs) / 2, aw = (int)gameW * gs, ah = (int)gameH * gs;
  bool base = false; // a ZOOM step: the HUD keeps the 1x picture's layout, so the frontend's smaller scale leaves it the same
  if (wideReady) { // the wide view (EXPAND, ZOOM OUT) is what is on screen: anchor to it, not to the centred game picture
    const int ws = canvasScale; // wide_window's pixels, as draw_game draws them
    aw = (int)wideW * ws;
    ah = (int)wideH * ws;
    ax = (CW - aw) / 2;
    ay = (CH - ah) / 2;
    base = panelW && want_zoom() > 0 && !(companion && !dualOn);
  }
  if (draw_hud_window(ax, ay, aw, ah))
    return;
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
  if (key != hudDrawnKey || w != hudW || hh != hudH || hudSent != hudPixels) {
    struct pd_canvas hc;
    pd_canvas_init(&hc, w, hh, hudPixels);
    hudShown = hud_draw(&hc, &game, &snap, &hudState, &settings, &hudHits);
    quick_finish(&hc);
    hudDrawnKey = key;
    hudW = w;
    hudH = hh;
    hudSent = hudPixels;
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
    hudBox[0] = hudBox[1] = 0, hudBox[2] = CW, hudBox[3] = CH;
    hudNativePx = 0;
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

/* LOOK AROUND (pd_wide_look.h, the app's look-around): the right stick moves EXPAND's view, and a drag with the right mouse
 * button does where there's no stick (the DS core's update_look). Off the field, or while the companion has the keys, the
 * view goes back to the middle. */
static struct pd_wide_look look;
static void look_step(struct PkWideView *v, unsigned fw, unsigned fh) {
  static bool dragging;
  static int dragX, dragY;
  if (!settings.lookAround || !realInput) {
    look = (struct pd_wide_look){0, 0};
    dragging = false;
    return;
  }
  const bool close = maskGame || pk_wide_scene() != PK_WIDE_SCENE_FIELD || (freeFlight && pk_flight_state() != PK_FLIGHT_IDLE);
  float sx = 0, sy = 0;
  bool drag = false;
  if (!close) {
    sx = (float)realInput(0, RETRO_DEVICE_ANALOG, RETRO_DEVICE_INDEX_ANALOG_RIGHT, RETRO_DEVICE_ID_ANALOG_X) / 32767.0f;
    sy = (float)realInput(0, RETRO_DEVICE_ANALOG, RETRO_DEVICE_INDEX_ANALOG_RIGHT, RETRO_DEVICE_ID_ANALOG_Y) / 32767.0f;
    drag = realInput(0, RETRO_DEVICE_MOUSE, 0, RETRO_DEVICE_ID_MOUSE_RIGHT) != 0;
  }
  if (drag) {
    const int px = (int)((long)(realInput(0, RETRO_DEVICE_POINTER, 0, RETRO_DEVICE_ID_POINTER_X) + 0x7FFF) * CW / 0xFFFE);
    const int py = (int)((long)(realInput(0, RETRO_DEVICE_POINTER, 0, RETRO_DEVICE_ID_POINTER_Y) + 0x7FFF) * CH / 0xFFFE);
    if (dragging) {
      look.x += (float)(px - dragX) / (float)canvasScale;
      look.y += (float)(py - dragY) / (float)canvasScale;
    }
    dragX = px;
    dragY = py;
  }
  dragging = drag;
  const unsigned dirs = 1u << UP | 1u << DOWN | 1u << LEFT | 1u << RIGHT;
  int dx, dy;
  pd_wide_look_step(&look, sx, sy, !drag && !maskGame && (held & dirs), close, v->w, v->h, (int)fw, (int)fh, 1.0f / 60, &dx, &dy);
  v->x += dx;
  v->y += dy;
}

/* SPEED ON SCREEN: the host draws it, since it alone knows the speed the game runs at (PD_ENV_SET_SPEED_CHIP). */
static int speedChipSent = -1;
static void speed_chip_sync(void) {
  if (speedChipSent < 0)
    host.hasSpeedChip = realEnv && realEnv(PD_ENV_SET_SPEED_CHIP, NULL);
  const int on = settings.speedChip ? 1 : 0;
  if (!host.hasSpeedChip || on == speedChipSent)
    return;
  speedChipSent = on;
  realEnv(PD_ENV_SET_SPEED_CHIP, &speedChipSent);
}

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
  look_step(&v, fw, fh);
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
 * whole canvas. Under the host's status bar the panel is what the bar leaves: sized for all of it, the picture's last rows
 * were past the screen's bottom edge. */
static void canvas_for(int fw, int fh, int kind, int extra, int *w, int *h) {
  int s;
  const int roomH = kind == CANVAS_MENU ? panelH : panel_room_h();
  if (kind == CANVAS_MENU) {
    // The companion and its menus: the largest whole scale that still leaves them 320x240, the host menu's rule and
    // about the size Android draws its companion at (a font pixel ~1/240-1/270 of the screen's height). Taking it
    // from the game's scale less one drew a 640x480 screen's companion at 1x, everything half its size.
    s = panelW / 320 < panelH / 240 ? panelW / 320 : panelH / 240;
  } else {
    s = panelW / fw < roomH / fh ? panelW / fw : roomH / fh;
    if (kind != CANVAS_EXPAND && s > 1)
      s--;
    s -= extra; // ZOOM: each step shows one whole game scale more of the map
  }
  if (s < 1)
    s = 1;
  int x = panelW / s, y = roomH / s;
  *w = x < fw ? fw : x > CANVAS_MAX_W ? CANVAS_MAX_W : x;
  *h = y < fh ? fh : y > CANVAS_MAX_H ? CANVAS_MAX_H : y;
}

/* WINGS' layout for this panel and an fw x fh game. A frontend that doesn't say its screen (no pokedaisy_panel) gets it
 * laid out for a 16:9 1280x720 one, scaled by the frontend as it likes. */
static void wings_relayout(int fw, int fh) {
  const int pw = panelW > 0 ? panelW : 1280, ph = panelH > 0 ? panel_room_h() : 720;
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
  // The same with the status bar on and off: it comes and goes mid-game (STATUS BAR, the companion).
  struct pd_wings_layout other;
  const int otherH = status_bar_shown() ? panelH : panelH - pd_status_bar_height(panelH);
  if (panelH > 0 && pd_wings_layout(panelW, otherH, wingsFw, wingsFh, &other)) {
    CWMAX = CWMAX > other.w ? CWMAX : other.w;
    CHMAX = CHMAX > other.h ? CHMAX : other.h;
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
            !(companion && !dualOn && !companion_window()) && !(quickOpen && !PD_BE_IS_GBA());
}

static int want_canvas(void) {
  if ((companion && !dualOn && !companion_window()) || (quickOpen && !PD_BE_IS_GBA()))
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
  const int roomH = panel_room_h();
  int s = panelW / fw < roomH / fh ? panelW / fw : roomH / fh;
  s -= level;
  if (s < 1)
    return 0;
  int x = panelW / s, y = roomH / s;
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
  } else if (!(companion && !dualOn) && bare && fw && fh) {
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
    const int roomH = panel_room_h();
    int s1 = panelW / w < roomH / h ? panelW / w : roomH / h;
    int s2 = panelW / (2 * w) < roomH / (2 * h) ? panelW / (2 * w) : roomH / (2 * h);
    shrinks = 2 * s2 < s1;
  }
  if (PD_BE_IS_GBA() && !(companion && !dualOn) && quickOpen && !shrinks && !wingsOn && (w < 320 || h < 240) && w <= CWMAX / 2 && h <= CHMAX / 2) {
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
  settings_store();
  canvas_update(true);
}

/* ---- entry points ---- */
RETRO_API void retro_set_environment(retro_environment_t e) {
  realEnv = e;
  mgba_retro_set_environment(env_wrap);
}
/* What the capture of mGBA's own video call records: the size; the pixels stay in outputBuffer. */
static void capture_video(const void *d, unsigned w, unsigned h, size_t pitch) {
  if (linkOnly) {
    realVideo(d, w, h, pitch);
    return;
  }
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

/* FF MUSIC STEADY (pd_ffmusic.h): the song the game plays, recorded alone on a private mGBA session of the ROM as it's
 * heard, then played at its real speed under fast-forward from where the song is by now (the app's FfMusicPlayer). The
 * recorder lives in the mGBA core; the armGBA core finds it beside itself at run time. Only where the frontend takes the
 * sound at its real speed (PD_ENV_SET_AUDIO_REALTIME): elsewhere STEADY isn't offered. */
struct ffm_api {
  struct pd_ffm *(*open)(const void *, size_t, int, const char *);
  void (*close)(struct pd_ffm *);
  void (*request)(struct pd_ffm *, uint32_t);
  int (*state)(struct pd_ffm *, uint32_t);
};
static struct ffm_api ffmApi;
static bool ffmApiTried, ffmApiOk;
static struct pd_ffm *ffm;
static char ffmDir[1100];
static int ffmRate = 32768;
static uint32_t songKey;       // the BGM's song header now (ROM offset), 0 = none
static uint64_t songPos;       // where the song is, in samples at the core's rate since it started
static int songState;          // pd_ffm_state for songKey, rechecked every few frames
static int songCheck;
static struct pd_ffm_clip songClip; // loaded while it's songKey's
static uint32_t songClipKey;
static bool steadyOn;          // the clip is playing now (and the frontend told so)
static double steadyCarry, steadyRuns = 1;
static bool realtimeSent;
static bool ffUsed;            // FF ran in this game: only then are songs recorded (a player who never fast-forwards
static uint32_t songAsked;     // keeps their disk), each heard one asked for once
/* A Game Boy game's music (pd_ffm_gb_tables, the app's Gen1Music): its songs recorded by the mGBA core itself. */
static const struct pd_ffm_gb *gbMusic;

#if defined(PD_ARMGBA) && !defined(__SWITCH__)
#ifdef _WIN32
#include <windows.h>
#else
#include <dlfcn.h>
#endif
/* The mGBA core's file beside this one (the release ships both): its recorder. */
static bool ffm_api_load(void) {
  char path[2048];
#ifdef _WIN32
  HMODULE self = NULL;
  if (!GetModuleHandleExA(GET_MODULE_HANDLE_EX_FLAG_FROM_ADDRESS | GET_MODULE_HANDLE_EX_FLAG_UNCHANGED_REFCOUNT,
                          (LPCSTR)(void *)ffm_api_load, &self) ||
      !GetModuleFileNameA(self, path, sizeof path))
    return false;
#else
  Dl_info info;
  if (!dladdr((void *)ffm_api_load, &info) || !info.dli_fname)
    return false;
  snprintf(path, sizeof path, "%s", info.dli_fname);
#endif
  char *name = strstr(path, "pokedaisy_gba_libretro");
  if (!name)
    return false;
  memcpy(name, "pokedaisy_gbc_libretro", 22);
#ifdef _WIN32
  HMODULE lib = LoadLibraryA(path);
#define FFM_SYM(n) (void *)GetProcAddress(lib, n)
#else
  void *lib = dlopen(path, RTLD_NOW | RTLD_LOCAL);
#define FFM_SYM(n) dlsym(lib, n)
#endif
  if (!lib)
    return false;
  *(void **)&ffmApi.open = FFM_SYM("pd_ffm_open");
  *(void **)&ffmApi.close = FFM_SYM("pd_ffm_close");
  *(void **)&ffmApi.request = FFM_SYM("pd_ffm_request");
  *(void **)&ffmApi.state = FFM_SYM("pd_ffm_state");
#undef FFM_SYM
  return ffmApi.open && ffmApi.close && ffmApi.request && ffmApi.state;
}
#elif !defined(__SWITCH__)
static bool ffm_api_load(void) {
  ffmApi = (struct ffm_api){pd_ffm_open, pd_ffm_close, pd_ffm_request, pd_ffm_state};
  return true;
}
#else
static bool ffm_api_load(void) { return false; } // the Switch: no second session (its cores are linked in whole)
#endif

static bool steady_supported(void) {
  if (!ffmApiTried) {
    ffmApiTried = true;
    ffmApiOk = ffm_api_load();
  }
  return ffmApiOk && realEnv && realEnv(PD_ENV_SET_AUDIO_REALTIME, NULL);
}
static void steady_realtime(bool on) {
  if (on == realtimeSent || !realEnv)
    return;
  realtimeSent = on;
  realEnv(PD_ENV_SET_AUDIO_REALTIME, &on);
}
static void steady_stop(void) {
  if (ffm)
    ffmApi.close(ffm);
  ffm = NULL;
  pd_ffm_clip_free(&songClip);
  songClipKey = songKey = songAsked = 0;
  ffUsed = false;
  songPos = 0;
  steadyOn = false;
  steady_realtime(false);
}
static int steady_read(void *ctx, uint32_t addr, void *out, int n) {
  return pd_lr_read_memory(ctx, addr, out, (size_t)n);
}
#ifndef PD_ARMGBA
static int steady_read_gb(void *ctx, uint32_t addr, void *out, int n) { // the Game Boy's bus (audio RAM in WRAM bank 0)
  struct mCore *c = ctx;
  for (int i = 0; i < n; i++)
    ((uint8_t *)out)[i] = (uint8_t)c->busRead8(c, addr + (uint32_t)i);
  return 1;
}
#endif
/* Each frame: the song the game plays, what its clip says, and whether FF plays it now. [ff] the frontend fast-forwards
 * at [runs] game frames a refresh. */
static void steady_tick(bool ff, double runs) {
  const bool wanted = settings.ffMusicSteady && !settings.ffMusicOff && host.ffSteadySupported && (PD_BE_IS_GBA() || gbMusic);
  if (!wanted) {
    if (ffm || steadyOn)
      steady_stop();
    return;
  }
  // The song is followed from the start (where it is when FF comes), the recorder opened only once FF has run.
#ifndef PD_ARMGBA
  uint32_t key = rewinding ? songKey : gbMusic ? pd_ffm_gb_key(gbMusic, steady_read_gb, core) : pd_ffm_live_key(steady_read, core);
#else
  uint32_t key = rewinding ? songKey : pd_ffm_live_key(steady_read, core);
#endif
  if (key != songKey) {
    if (getenv("PD_FFM_DEBUG"))
      fprintf(stderr, "ffm: song %07x at frame %u\n", (unsigned)key, (unsigned)frames);
    songKey = key;
    songPos = 0;
    songCheck = 0;
  }
  ffUsed |= ff;
  if (!ffUsed)
    return;
#ifndef PD_ARMGBA
  if (!ffm && romData && *ffmDir && gbMusic)
    ffm = pd_ffm_open_gb(romData, romLen, ffmRate, ffmDir, gbMusic);
#endif
  if (!ffm && romData && *ffmDir && !gbMusic)
    ffm = ffmApi.open(romData, romLen, ffmRate, ffmDir);
  if (!ffm)
    return;
  if (songKey && songAsked != songKey) {
    songAsked = songKey;
    ffmApi.request(ffm, songKey);
  }
  if (songKey && --songCheck <= 0) {
    songState = ffmApi.state(ffm, songKey);
    songCheck = 15;
  }
  if (songKey && songState == 1 && songClipKey != songKey) {
    pd_ffm_clip_free(&songClip);
    songClipKey = pd_ffm_clip_load(ffmDir, songKey, &songClip) ? songKey : 0;
  }
  const bool play = ff && songKey && songClipKey == songKey && songClip.rate == ffmRate;
  if (play != steadyOn)
    steadyCarry = 0;
  steadyOn = play;
  steadyRuns = runs >= 1 ? runs : 1;
  steady_realtime(play);
  // Waiting for a clip that's coming: silence through FF, as the app (never the song sped up halfway).
  audioQuiet = ff && (settings.ffMusicOff || (songKey && songState == 0 && !play));
}
/* What the frontend hears comes from the game, the clip or silence, and armGBA's sound sits on a constant level of its own:
 * each change of source starts from the last sample heard and eases off over about 10 ms, so FF's start and end don't
 * click. */
enum sound_source { SOUND_GAME, SOUND_CLIP, SOUND_SILENCE };
static size_t sound_out(enum sound_source source, const int16_t *d, size_t frames) {
  static enum sound_source was;
  static int last[2];
  static float ease[2];
  if (!frames)
    return 0;
  if (source != was) {
    was = source;
    for (int c = 0; c < 2; c++)
      ease[c] = (float)(last[c] - d[c]);
  }
  last[0] = d[2 * frames - 2];
  last[1] = d[2 * frames - 1];
  if (fabsf(ease[0]) < 1 && fabsf(ease[1]) < 1)
    return realAudio(d, frames);
  int16_t out[2 * 512];
  for (size_t done = 0; done < frames;) {
    const size_t n = frames - done > 512 ? 512 : frames - done;
    for (size_t i = 0; i < n; i++)
      for (int c = 0; c < 2; c++) {
        const int v = d[2 * (done + i) + c] + (int)ease[c];
        out[2 * i + c] = (int16_t)(v > 32767 ? 32767 : v < -32768 ? -32768 : v);
        ease[c] *= 0.99f;
      }
    last[0] = out[2 * n - 2];
    last[1] = out[2 * n - 1];
    realAudio(out, n);
    done += n;
  }
  return frames;
}
/* The clip's next [n] stereo frames from where the song is, into the frontend. */
static void steady_play(size_t frames) {
  steadyCarry += (double)frames / steadyRuns;
  size_t n = (size_t)steadyCarry;
  steadyCarry -= (double)n;
  int16_t out[2 * 512];
  const uint32_t intro = songClip.introFrames, loop = songClip.loopFrames;
  while (n > 0) { // GAME VOLUME is the frontend's, as for the game's own sound
    size_t k = n > 512 ? 512 : n;
    for (size_t i = 0; i < k; i++, songPos++) {
      uint64_t at = songPos < intro ? songPos : intro + (songPos - intro) % loop;
      out[2 * i] = songClip.pcm[2 * at];
      out[2 * i + 1] = songClip.pcm[2 * at + 1];
    }
    sound_out(SOUND_CLIP, out, k);
    n -= k;
  }
}

static size_t quiet_audio(const int16_t *d, size_t frames) {
  if (!realAudio)
    return frames;
  if (steadyOn) {
    steady_play(frames);
    return frames;
  }
  if (songKey)
    songPos += frames; // the song goes on at the game's own pace
  if (!audioQuiet)
    return sound_out(SOUND_GAME, d, frames);
  static const int16_t zeros[2 * 1024];
  for (size_t done = 0; done < frames;) {
    size_t n = frames - done > 1024 ? 1024 : frames - done;
    sound_out(SOUND_SILENCE, zeros, n);
    done += n;
  }
  return frames;
}
#ifndef PD_ARMGBA
/* A Game Boy game's sound the app's way (pk_gb_audio.c): mGBA 0.10.5's own resampling pops a few times a second, and its
 * full volume clips loud passages. Taken after each frame; mGBA's own callback, replaced, never runs. */
static struct pk_gb_audio gbSound;
static void gb_sound_start(void) {
  if (pk_gb_audio_attach(&gbSound, core, SAMPLE_RATE))
    core->opts.volume = ((struct GB *)core->board)->audio.masterVolume = PK_GB_VOLUME;
}
static void gb_sound_frame(void) {
  static int16_t buf[2 * 1024];
  for (int n; gbSound.left && (n = pk_gb_audio_read(&gbSound, buf, 1024)) > 0;) {
    if (audioLowPassEnabled)
      _audioLowPassFilter(buf, n);
    quiet_audio(buf, (size_t)n);
  }
}
static void gb_sound_stop(void) { pk_gb_audio_detach(&gbSound, core); }
#else
static void gb_sound_start(void) {}
static void gb_sound_frame(void) {}
static void gb_sound_stop(void) {}
#endif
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
/* BEST EFFORT and WHICH GAME IS THIS? (the app's): an unknown build of a Gen 3 game is read as the game its party and
 * names say it is (pd_best_effort.c: SURE, checked every few seconds until one is), else as the one the player picks; the
 * answer is kept per ROM by SHA-1 in game-picks.ini beside settings.ini ("auto:" before a match's id). One made while the
 * game runs reads its party, bag and map at once; FLY, the bag's USE and the battle buttons follow from the next start,
 * which sets them up with that config, its code checked first. LIKELY: names that hold and a party that reads. A rebuild of
 * a known game (its code loads the RAM globals elsewhere: pd_engine_sites.h) is read through that game's config moved
 * onto them (pd_be_moved), worked out from the ROM again at every start (the app keeps them in its row); none of the old
 * build's code is called through it.
 * WRONG GAME? (the app's doubt): the player's own pick is judged once a party reads, as the app's Poller does; it holds
 * when it's SURE, or nothing is and its party reads with what it shows; else KEEP or PICK AGAIN. A pick that held is
 * kept as "ok:" before its id, and isn't judged again. GUESS (the app's Verdict.guess): with no party yet, a ROM whose
 * names and map table are one game's is read as it for now, kept for this run only; a party confirms it (then kept as
 * "auto:") or drops it (the SURE game instead, else the picker), as does about ten minutes with no party. */
static const struct pd_candidate *pickOptions[PD_GAME_OPTIONS_MAX];
static const char *pickNames[PD_GAME_OPTIONS_MAX];
static bool pickLikely[PD_GAME_OPTIONS_MAX];
static int pickCount, pickCheckAt;
static bool pickDeclined, pickAtStart; // NONE OF THESE; a pick the game started with
static struct pd_be_text *pickText;    // the ROM's names, worked out once at load
static bool pickJudge, pickDoubt;      // the running pick is the player's, not yet held by a party; WRONG GAME? asked
static const char *pickSuggest;        // the game that is SURE instead (WRONG GAME?'s second line)
static bool pickGuess;                 // the running game is BEST EFFORT's guess from the ROM's names, no party yet
static int pickGuessAt;                // the frame it was made
static bool pickGuessGone;             // one never read a party: no other guess this run (the picker asks)
static struct pd_game pickBase;        // the game as detected, before any pick or guess: what's judged, what pick_unguess puts back
#define PICK_GUESS_FRAMES (600 * 60) // ~10 minutes with no party: the guess goes and the player picks (GUESS_SAMPLES)

static void picks_path(char *out, size_t n) {
  snprintf(out, n, "%s/game-picks.ini", *pdDir ? pdDir : ".");
}

/* [kind]: 0 the player's pick, 1 BEST EFFORT's own ("auto:"), 2 the player's pick a party has held ("ok:"). */
static bool pick_read(const char *sha1, char *id, size_t n, int *kind) {
  char path[1100], line[256];
  picks_path(path, sizeof path);
  FILE *f = fopen(path, "r");
  if (!f)
    return false;
  bool found = false;
  size_t k = strlen(sha1);
  while (fgets(line, sizeof line, f)) {
    if (strncmp(line, sha1, k) || line[k] != '=')
      continue;
    char *v = line + k + 1;
    v[strcspn(v, "\r\n")] = 0;
    *kind = 0;
    if (!strncmp(v, "auto:", 5)) { // a match BEST EFFORT made by itself
      v += 5;
      *kind = 1;
    } else if (!strncmp(v, "ok:", 3)) {
      v += 3;
      *kind = 2;
    }
    snprintf(id, n, "%s", v);
    found = true;
  }
  fclose(f);
  return found;
}

static void pick_write(const char *sha1, const char *id) {
  char path[1100], tmp[1110], line[256];
  picks_path(path, sizeof path);
  snprintf(tmp, sizeof tmp, "%s.tmp", path);
  FILE *out = fopen(tmp, "w");
  if (!out)
    return;
  size_t k = strlen(sha1);
  FILE *in = fopen(path, "r");
  if (in) {
    while (fgets(line, sizeof line, in))
      if (strncmp(line, sha1, k) || line[k] != '=')
        fputs(line, out);
    fclose(in);
  }
  fprintf(out, "%s=%s\n", sha1, id);
  if (fclose(out) != 0) {
    remove(tmp);
    return;
  }
  remove(path); // Windows' rename won't replace a file
  rename(tmp, path);
}

/* At load, before anything is set up from the config: the options for this ROM and the pick it keeps. */
static void pick_setup(void) {
  pickCount = pickCheckAt = 0;
  pickDeclined = pickAtStart = pickJudge = pickDoubt = pickGuess = pickGuessGone = false;
  pickSuggest = NULL;
  memset(pickLikely, 0, sizeof pickLikely);
  pd_be_text_free(pickText);
  pickText = NULL;
  if (!PD_BE_IS_GBA())
    return;
  pickCount = pd_game_candidates(&game, pickOptions, PD_GAME_OPTIONS_MAX);
  for (int i = 0; i < pickCount; i++)
    pickNames[i] = pickOptions[i]->title;
  pickBase = game;
  if (pickCount)
    pickText = pd_be_text_build(&game, pickOptions, pickCount); // about 0.2 s for 32 MB
  char id[64];
  int kind = 0;
  if (!pickCount || !pick_read(game.sha1, id, sizeof id, &kind))
    return;
  if (!strcmp(id, "NONE")) {
    pickDeclined = true;
    return;
  }
  const struct pd_candidate *k = pd_candidate_by_id(id);
  if (k) {
    pd_game_use_moved(&game, k, pd_be_moved(pickText, k));
    pickAtStart = game.picked == k;
    pickJudge = pickAtStart && kind == 0;
    fprintf(stderr, "pokedaisy: read as %s (%s%s)\n", k->title, kind == 1 ? "best effort" : "picked",
            pd_be_moved(pickText, k) ? ", moved" : "");
  }
}

static void pick_host(void) {
  host.gameOptions = pickNames;
  host.gameLikely = pickLikely;
  host.gameOptionCount = pickCount;
  host.gameOptionCurrent = -1;
  for (int i = 0; i < pickCount; i++)
    if (pickOptions[i] == game.picked)
      host.gameOptionCurrent = i;
  host.gamePickDeclined = pickDeclined;
  host.gameDoubtSuggest = pickDoubt ? pickSuggest : NULL;
}

/* The running pick held (a party read with it) or was kept on WRONG GAME?: not judged again. */
static void pick_hold(void) {
  char id[80];
  snprintf(id, sizeof id, "ok:%s", game.picked->id);
  pick_write(game.sha1, id);
  pickJudge = pickDoubt = false;
  pickSuggest = NULL;
  if (ui.overlay == PD_OVERLAY_WRONG_GAME)
    ui.overlay = PD_OVERLAY_NONE;
  pick_host();
}

/* Read the ROM as [k] in place (FLY, USE and the battle buttons wait for the next start); a rebuild of [k]'s game (its code
 * loads the RAM globals elsewhere) through [k]'s config moved onto them, as the evaluation read it. */
static void pick_use(const struct pd_candidate *k) {
  pd_game_use_moved(&game, k, pd_be_moved(pickText, k));
  pd_look_apply(&game, &settings);
  memset(&snap, 0, sizeof snap);
}

/* The guess goes: the game as it was before it (an unknown build, the picker in the tab area). */
static void pick_unguess(void) {
  if (!pickGuess)
    return;
  pickGuess = false;
  game.cfg = pickBase.cfg;
  game.kind = pickBase.kind;
  game.title = pickBase.title;
  game.guide = pickBase.guide;
  game.unsupported = pickBase.unsupported;
  game.guessed = pickBase.guessed;
  game.hackMaps = pickBase.hackMaps;
  game.picked = pickBase.picked;
  game.entry = pickBase.entry;
  game.language = pickBase.language;
  pd_look_apply(&game, &settings);
  memset(&snap, 0, sizeof snap);
}

static void pick_apply(int i) {
  const struct pd_candidate *k = i >= 0 && i < pickCount ? pickOptions[i] : NULL;
  pick_unguess(); // a guess was in place only for now: the player's pick takes its place
  pick_write(game.sha1, k ? k->id : "NONE");
  pickDeclined = !k;
  pickDoubt = false;
  pickSuggest = NULL;
  // Judged once a party reads, if it's what runs now (another game waits for the next start, judged then).
  pickJudge = k && (k == game.picked || (!pickAtStart && !game.picked));
  if (pickAtStart || game.picked) {
    // Everything was set up with the game it started as: another game takes over at the next start.
    if (k != game.picked)
      notice("Close and open the game again to read it as that");
  } else if (k) {
    pick_use(k);
    notice("FLY, USE and the battle buttons come at the next start");
  }
  pick_host();
}

/* Every few seconds while nothing reads the game (and while the picker is open): each config's fit, LIKELY, the list in
 * its order, and a SURE one used without asking. */
static void pick_tick(void) {
  bool judging = (pickJudge || pickGuess) && game.picked;
  if (!pickCount || frames < pickCheckAt || (game.cfg && !judging && ui.overlay != PD_OVERLAY_PICK_GAME))
    return;
  pickCheckAt = frames + 300;
  if (pickDoubt) { // asked: shown again over the companion until KEEP or a pick, as the app's notice
    if (ui.overlay == PD_OVERLAY_NONE)
      ui.overlay = PD_OVERLAY_WRONG_GAME;
    if (ui.overlay != PD_OVERLAY_PICK_GAME)
      return;
  }
  static struct pd_be_verdict v;
  if (pickText) {
    pd_be_evaluate(pickText, &pickBase, pd_lr_read_memory, core, &v); // as the unknown build it is, whatever runs now
  } else { // names the C side can't key (a Japanese build): the party alone
    memset(&v, 0, sizeof v);
    v.sure = -1;
    for (int i = 0; i < pickCount; i++) {
      v.fits[v.count].k = pickOptions[i];
      v.fits[v.count++].party = pd_party_fits(pickOptions[i]->cfg, pd_lr_read_memory, core);
    }
  }
  // The list best first, the LIKELY ones at its top (with no party the ranking goes by how much of the ROM's species a
  // config knows, so a big hack's could lead), unless the player is looking at it over the companion.
  if (ui.overlay != PD_OVERLAY_PICK_GAME && v.count == pickCount) {
    int at = 0;
    for (int pass = 0; pass < 2; pass++)
      for (int i = 0; i < v.count; i++) {
        bool likely = pickText ? pd_be_likely(&v, &v.fits[i]) : v.fits[i].party;
        if (likely != !pass)
          continue;
        pickOptions[at] = v.fits[i].k;
        pickNames[at++] = v.fits[i].k->title;
      }
  }
  for (int i = 0; i < pickCount; i++) {
    pickLikely[i] = false;
    for (int j = 0; j < v.count; j++)
      if (v.fits[j].k == pickOptions[i])
        pickLikely[i] = pickText ? pd_be_likely(&v, &v.fits[j]) : v.fits[j].party;
  }
  // A guess a party has read through since: confirmed by the SURE build of its game, else dropped (the SURE game instead).
  if (pickGuess && v.sawParty && pickText) {
    const struct pd_candidate *guessed = game.picked;
    bool same = v.sure >= 0 && !strcmp(v.fits[v.sure].k->game, guessed->game);
    fprintf(stderr, "pokedaisy: best effort: the guess %s %s\n", guessed->id, same ? "holds" : "doesn't hold");
    pick_unguess();
    if (!same && v.sure < 0)
      notice("WHICH GAME IS THIS?");
  } else if (pickGuess && frames - pickGuessAt > PICK_GUESS_FRAMES) {
    fprintf(stderr, "pokedaisy: best effort: the guess %s never read a party, asking\n", game.picked->id);
    pick_unguess();
    pickGuessGone = true;
    pick_host();
    return;
  }
  if (v.sure >= 0 && !game.picked && !game.cfg && !pickDeclined) {
    const struct pd_candidate *k = v.fits[v.sure].k;
    char id[80];
    snprintf(id, sizeof id, "auto:%s", k->id);
    pick_write(game.sha1, id);
    pick_use(k);
    char line[160];
    if (v.fits[v.sure].moved) // a version it doesn't know: what's tied to the known one stays off (pd_engine_sites_move)
      snprintf(line, sizeof line, "Read as %s, a new version: party, bag and map", k->title);
    else
      snprintf(line, sizeof line, "Read as %s: FLY, USE and the battle buttons at the next start", k->title);
    notice(line);
    fprintf(stderr, "pokedaisy: best effort: read as %s%s\n", k->title, v.fits[v.sure].moved ? " (moved)" : "");
  } else if (v.guess >= 0 && !game.picked && !game.cfg && !pickDeclined && !pickGuessGone) {
    // No party yet, and the ROM's names are one game's: read as it for now (this run only, never written down).
    const struct pd_candidate *k = v.fits[v.guess].k;
    pick_use(k);
    pickGuess = game.picked == k;
    pickGuessAt = frames;
    if (pickGuess) {
      char line[160];
      snprintf(line, sizeof line, "Read as %s for now: checked once you have a party", k->title);
      notice(line);
      fprintf(stderr, "pokedaisy: best effort: guess %s%s\n", k->id, v.fits[v.guess].moved ? " (moved)" : "");
    }
  }
  // The player's pick, once a party reads: SURE of the same game (or nothing SURE and its party reads with what it
  // shows) holds it; anything else asks WRONG GAME?.
  if (judging && pickJudge && !pickDoubt && v.sawParty && pickText) {
    const struct pd_be_fit *sure = v.sure >= 0 ? &v.fits[v.sure] : NULL, *own = NULL;
    for (int j = 0; j < v.count; j++)
      if (v.fits[j].k == game.picked)
        own = &v.fits[j];
    if (sure ? !strcmp(sure->k->game, game.picked->game) : own && own->party && own->shownHolds) {
      fprintf(stderr, "pokedaisy: best effort: the pick %s holds\n", game.picked->id);
      pick_hold();
      return;
    }
    pickDoubt = true;
    pickSuggest = sure ? sure->k->title : NULL;
    fprintf(stderr, "pokedaisy: best effort: the pick %s doesn't hold%s%s\n", game.picked->id, sure ? ", sure of " : "",
            sure ? sure->k->id : "");
    if (ui.overlay == PD_OVERLAY_NONE || ui.overlay == PD_OVERLAY_PICK_GAME)
      ui.overlay = PD_OVERLAY_WRONG_GAME;
    if (!companion)
      notice("WRONG GAME?");
  }
  pick_host();
}

RETRO_API bool retro_load_game_special(unsigned type, const struct retro_game_info *info, size_t n) {
  (void)type;
  (void)info;
  (void)n;
  return false;
}
RETRO_API void retro_get_system_av_info(struct retro_system_av_info *info) {
  mgba_retro_get_system_av_info(info);
  if (linkOnly)
    return; // armGBA's own picture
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
    pd_tr_set_system(pd_lang_of_libretro(lang));
  /* No game: armGBA offers "Start Core" (SET_SUPPORT_NO_GAME), but the companion needs one (PD_BE_AFTER_LOAD reads it). */
  if (!g || !mgba_retro_load_game(g))
    return false;
#ifdef PD_ARMGBA
  linkOnly = gbaTogether;
  if (linkOnly) {
    /* Each game runs on a thread of its own, and armGBA's interpreter fills its handler tables at its first instruction,
     * looking only at the first entry: a second game starting meanwhile jumped through one still empty (about one start in
     * thirty crashed). One instruction that does nothing (mov r0, r0) fills them here, before any thread runs a game. */
    leanExecute(gba, 0xE1A00000, 0x08000000);
    return true;
  }
#endif
  gb_sound_start();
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
      compCap = compPx && compInner ? (size_t)CANVAS_MAX_W * CANVAS_MAX_H : 0;
    }
    if (companionHost)
      look_ask(320, 240); // VIEW / FONT TYPE's rows show what the host can draw from the first frame
    compTouchWas = compDimHeld = false;
    struct pd_status_bar bar;
    memset(&bar, 0, sizeof bar);
    statusHost = companionHost && realEnv(PD_ENV_SET_STATUS_BAR, &bar);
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
    char parent[1050];
    snprintf(parent, sizeof parent, "%s", dir);
    char *slash = strrchr(parent, '/');
    char *backslash = strrchr(parent, '\\');
    if (backslash && (!slash || backslash > slash))
      slash = backslash;
    if (slash)
      *slash = 0;
    snprintf(pdStates, sizeof pdStates, "%s/states", slash && *parent ? parent : ".");
  } else {
    *pdDir = 0;
    snprintf(settingsPath, sizeof settingsPath, "pokedaisy-settings.ini");
    snprintf(pdStates, sizeof pdStates, "./states");
  }
  const char *states = NULL;
  if (realEnv(PD_ENV_GET_STATES_DIR, (void *)&states) && states && *states)
    snprintf(pdStates, sizeof pdStates, "%s", states);
  // Per-game settings: this game's own values over every game's (its file only where the core keeps a folder).
  *gameSettingsPath = *gameSettingsKeys = 0;
  if (*pdDir && romCrc) {
    char games[1100];
    snprintf(games, sizeof games, "%s/games", pdDir);
    pd_mkdir(games);
    snprintf(gameSettingsPath, sizeof gameSettingsPath, "%s/%08x.ini", games, (unsigned)romCrc);
  }
  host.perGameSettings = *gameSettingsPath != 0;
  host.settingsThisGame = host.perGameSettings && pd_settings_game_this(gameSettingsPath);
  host.gameKeys = gameSettingsKeys;
  if (*gameSettingsPath) {
    pd_settings_load_game(&settings, settingsPath, gameSettingsPath);
    pd_settings_game_keys(gameSettingsPath, gameSettingsKeys, sizeof gameSettingsKeys);
  } else
    pd_settings_load(&settings, settingsPath);
  *kitNotice = 0;
  kit_setup(crc); // the player's game kit for this ROM, before anything else says which game it is
  pick_setup(); // WHICH GAME IS THIS?'s pick, before the config sets anything up
  xauto_setup(); // ... and with none, an expansion game read from itself
  side_bars_load(*pdDir ? pdDir : "."); // SIDE BARS' MY PICTURES
  sideBarPictures = settings.sideBars == SIDE_BARS_PICTURES;
  side_bars_send();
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
  if (*kitNotice) {
    notice(kitNotice);
    messageFrames = 300; // long enough to read why a kit wasn't used
  }
  frames = 0;
  gameKeys = 0;
  gameKeyFrames = 0;
  prevHeld = held = pressedKeys = 0;
  memset(heldFrames, 0, sizeof heldFrames);
  gameW = gameH = 0;
  quickSel = 0;
  const bool plain = game.blocked != NULL; // removed at its maker's request: the game alone, none of what follows (pd_blocked.h)
  wideSupported = pk_wide_configure(plain ? 0 : crc) != 0;   // Polished Crystal 3.2.3 too (pk_wide_gb.c, by its CRC)
  wideReady = false;
  quickOpen = flyList = repelList = saveList = false; // before the canvas: an open menu doubles it (canvas_update)
  canvas_update(false);
  fieldKnown = PD_BE_IS_GBA() && pk_field_configure(plain ? 0 : crc);
  const unsigned kitOff = kit ? kit->off : 0; // the helpers a game kit says its game shouldn't have
  wildSwitch = fieldKnown && !(kitOff & PD_KIT_OFF_WILD) ? pk_wild_switch_find(rom, len) : 0;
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
  tmsCount = textCount = beepCount = poisonCount = catchCount = fishCount = 0;
  catchIn = false; // a freshly loaded ROM
  tmsKept = false;
  levelCapOwn[0] = levelCapOwn[1] = 0;
  hmCount = 0;
  wildGateCount = 0;
  expShareOk = expShareByGame = false;
  memset(&expShare, 0, sizeof expShare);
  if (gba && !plain) {
    finds_load(rom, len);
    tmsKept = !tmsCount && pd_tms_kept(rom, len) && !(kitOff & PD_KIT_OFF_REUSABLE_TMS);
    if (kitOff & PD_KIT_OFF_WILD)
      wildGateCount = 0;
  }
  if (kitOff & PD_KIT_OFF_REUSABLE_TMS)
    tmsCount = 0;
  if (kitOff & PD_KIT_OFF_INSTANT_TEXT)
    textCount = 0;
  if (kitOff & PD_KIT_OFF_LOW_HP_BEEP)
    beepCount = 0;
  if (kitOff & PD_KIT_OFF_FIELD_POISON)
    poisonCount = 0;
  if (kitOff & PD_KIT_OFF_HM_FREE)
    hmCount = 0;
  levelCapNow = 0;
  levelCapOk = !(kitOff & PD_KIT_OFF_LEVEL_CAP) && pd_qol_level_cap_find(rom, len, expShare.getexp, &levelCapSites);
  if (!levelCapOk && !(kitOff & PD_KIT_OFF_LEVEL_CAP))
    levelCapOk = pd_qol_challenge_cap_at(rom, len, levelCapOwn, &levelCapSites);
  if (kitOff & PD_KIT_OFF_EXP_SHARE)
    expShareOk = expShareByGame = false;
  // LAST BALL: the throw's functions, and RemoveBagItem from the field items' table
  // (a game kit's: only with its code checked, like everything else of the table's)
  ballOk = gba && game.cfg && game.cfg->fieldRemoveBag && (!kit || field_items_supported(game.cfg, rom, len)) &&
           pd_qol_ball_find(rom, len, game.cfg->completeWhenChoseItem, game.cfg->battlerControllerFuncs, &ballFns);
  rom_options_apply();
  gb_options_find(rom, len, !gba && !plain);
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
  healOk = pcOk && heal_supported(game.cfg, rom, len); // HEAL THE PARTY
  bikeOk = itemsOk && bike_supported(game.cfg);
  // BOXES: the storage the reader knows, and WITHDRAW / DEPOSIT / SWAP where the PC's own functions are the game's.
  // pd_items_setup learns the party functions those moves use (the 3DS host's pd_items_setup + pd_box_moves_ok).
  boxAsk = 0;
  memset(&boxes, 0, sizeof boxes);
  if (itemsOk)
    pd_items_setup(game.cfg, rom, len);
  boxesOk = game.cfg && pd_boxes_supported(&game);
  missionsOk = pd_missions_supported(&game);
  memset(&missionLog, 0, sizeof missionLog);
  boxMovesOk = boxesOk && itemsOk && pd_box_moves_ok(game.cfg, game.entry ? game.entry->boxSwap : NULL, rom, len);
  gbf = !gba && game.cfg ? gb_field_find(rom, len) : NULL;
  game_save_setup(&gameSave, &game);
  saveBackedUp = false;
  polishedActions = !gba && game.cfg && polished_field_supported(game.sha1);
  shortcutBlocked = 0;
  shortcutExclusive = false;
  gbTake = 0;
  gbWildHeld = gbf != NULL; // a resume state taken while OFF carries the held rates: put back once when ON
  quickOpen = flyList = repelList = saveList = false;
  flyAsk = flyStage = 0;
  job = JOB_NONE;
  quick_set_grid(settings.quickGrid);
  if (!ovPixels)
    ovPixels = calloc(canvasCap, sizeof *ovPixels); // as large as the canvas grew (canvas_reserve: WINGS)
  if (!ovScratch)
    ovScratch = calloc(canvasCap, sizeof *ovScratch);
  pd_ui_init(&ui, &settings);
  ui.boxes = boxesOk ? &boxes : NULL;
  ui.missions = missionsOk ? &missionLog : NULL;
  ui.boxMoves = boxMovesOk;
  ui.boxMoveTo = box_move_to;
  ui.boxMoveToCtx = core;
  ui.boxSummary = ui.boxSlot = -1;
  ui.handheldDex = ui.handheldParty = ui.guideController = ui.shoulderTabs = true;
  ui.hudWingsOffered = true; // HUD > LAYOUT's WINGS: this core draws it (pd_wings.h)
  battleInputOn = polishedActions || (gba && game.cfg);
  if (battleInputOn) {
    // A GBA pick writes the menu's cursor and presses A once (the one-press picks); Polished Crystal's are steered.
    pd_binput_init(&gameInput, &game, pd_lr_read_memory, gba ? pd_lr_write_memory : NULL, core);
    ui.battleInput = &gameInput;
  }
  menu_hide_setup(plain);
  memset(&host, 0, sizeof host);
  host.batteryPct = -1; // a desktop machine's battery isn't the game's: no 0% tag in HOME or SETTINGS
  achievements_sync();
  ra_popups_sync();
  cheats_load(); // after the memset: hasCheats is the host's, for the CHEATS row
  builtin_load();
  cheatsWereOn = settings.cheats;
  cheats_apply();
  host.hideScreenMode = true;
  host.hasQuickMenu = !plain;
  host.hasButtonRows = true;
  host.frontendOwnsPlayback = true;
  host.noHmsSupported = hmCount > 0;
  host.expShareSupported = expShareOk;
  host.expShareByGame = expShareByGame;
  { // LEVEL CAP: getexp's checks found, and a NEXT BOSS list for the cap to follow (the app's LevelCap.hasBosses)
    const struct pd_guide *gd = PD_BE_IS_GBA() && levelCapOk ? pd_guide_for(&game) : NULL;
    host.levelCapSupported = gd && gd->bossCount > 0;
    host.levelCapLevel = 0;
  }
  host.turboASupported = host.turboBSupported = true;
  // The Game Boy games get the HUD where the field scene is known (English Yellow, Crystal: pk_wide_gb), as in the app.
  host.hasHud = (PD_BE_IS_GBA() && !plain) || wideSupported;
  host.hasExpand = true;
  host.hasZoomScenes = wideSupported; // AUTO ZOOM IN's per-screen rows (GBA and Game Boy)
  host.fieldSupported = fieldKnown; // AUTO-RUN and RUN INDOORS (the field read tells walking from scripts, battles and bikes)
  host.wildSupported = wildSwitch || wildGateCount || gbf || polishedActions; // WILD ENCOUNTERS, as the quick menu's WILD
  host.hasCoreRows = true; // AUTO-RUN, RUN INDOORS, the game patches, the battle rows, DARK MODE, RESET SETTINGS
  host.hasFontType = true; // FONT TYPE, by DARK MODE
  host.hasStatusBar = statusHost;
  // The new GAMEPLAY rows and SHINY ALERT's count load after the memset above (anything set before it would be wiped).
  host.repelRefillSupported = itemsOk;
  ballOk = ballOk && itemsOk && battleInputOn; // RemoveBagItem checked by the field items, BAG picked by the battle input
  host.lastBallSupported = ballOk;
  host.healPartySupported = healOk; // HEAL THE PARTY: the quick menu's HEAL tile
  host.lowHpBeepSupported = beepCount > 0;
  host.fieldPoisonSupported = poisonCount > 0;
  host.alwaysCatchSupported = catchCount > 0;
  host.easyFishingSupported = fishCount > 0;
  // Gen 2's battle read knows shinies by their DVs.
  const struct pd_gb_config *gbCfg = !plain && game.cfg ? game.cfg->gb : NULL;
  host.shinyAlertSupported = PD_BE_IS_GBA() ? !plain && pd_shiny_supported(&game) : gbCfg && gbCfg->gen == 2 && !gbCfg->polished;
  // UNCAUGHT ALERT: the Pokedex's caught flags and the battle's kind read.
  host.uncaughtAlertSupported = PD_BE_IS_GBA() ? !plain && game.cfg && game.cfg->dexBlock && game.cfg->dexBytes && game.cfg->battleTypeFlags
                                               : gbCfg && gbCfg->dexCaught;
  memset(&uncaught, 0, sizeof uncaught);
  // BATTLE COACH: the original games' moves (their effects and Gen 3's rules); it stays quiet where a battler's stats aren't read.
  host.battleCoachSupported = PD_BE_IS_GBA() && game.cfg && pd_move_effect_name(&game, 1) != NULL;
  pick_host();
  refillKind = refillPrevSteps = 0;
  shiny_hunt_setup();
  game_clock_setup();
  spoil_setup();
  ball_setup();
  shiny_setup();
  hunt_setup();
  // UNDO TURN: a GBA game's battles (the app's GameRuntime.battleUndoSupported).
  undo_free();
  boss_free();
  host.undoTurnSupported = PD_BE_IS_GBA() && !plain;
  host.bossRetrySupported = game.cfg && !plain; // the snapshot tells a trainer's battle from a wild one
  // WILD PIN: HERE's PINs where the app has them.
  wild_pin_reset();
  host.wildPinSupported = PD_BE_IS_GBA() && pd_wild_pin_game(&game);
  host.dayNightSupported = day_night_game();
  day_night_reset();
  follower_setup(crc);
  ride_setup();
  // EXPAND MENUS: a GBA menu screen's back layer carried out, a Game Boy game's Pokedex, card and bag wider (pk_wide_gb.c).
  host.expandMenusSupported = wideSupported;
  host.sideBarsSupported = true; // the canvas round the game: black, or MY PICTURES (side_bars.c)
  pk_wide_menu_bars(!settings.expandMenus);
  // AREA maps (pd_area_map.h): a GBA game whose CRC32 has a row in gamedata/gen3/area_maps.toml, a Game Boy cart whose
  // maps read (pd_area_gb.c: Red, Blue, Yellow, Gold, Silver, Crystal).
  host.areaMapSupported = game.rom && !plain && (PD_BE_IS_GBA() || pd_area_gb_tables(&game));
  host.romCrc = romCrc;
  // FF MUSIC STEADY: a GBA game or a Game Boy cart whose music it knows (Gen1Music's), the recorder found, a frontend
  // that plays real-speed sound under FF. Its clips per ROM.
  steady_stop();
#ifndef PD_ARMGBA
  gbMusic = PD_BE_IS_GBA() ? NULL : pd_ffm_gb_tables(game.sha1);
#endif
  host.ffSteadySupported = (PD_BE_IS_GBA() || gbMusic) && *pdDir && steady_supported();
  if (host.ffSteadySupported) {
    struct retro_system_av_info av;
    retro_get_system_av_info(&av);
    ffmRate = (int)(av.timing.sample_rate + 0.5);
    snprintf(ffmDir, sizeof ffmDir, "%s/ffmusic/%08x", pdDir, (unsigned)romCrc);
  }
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
      if (p.gameSpeed >= 0 && p.gameSpeed < PD_GAME_SPEED_COUNT) settings.gameSpeed = p.gameSpeed;
    }
  }
  // GAME SPEED and SCENE SPEEDS: the host paces them when it answers the probe (pokedaisy-linux does).
  host.hasSceneSpeeds = playbackHost && realEnv(PD_ENV_SET_SCENE_SPEED, NULL);
  sceneSent = -2;
  sceneFieldSeen = false;
  app_prefs_sync();
  appPrefsSupported = host.hasAppPrefs;
  host.hasLinks = realEnv && realEnv(PD_ENV_OPEN_URL, NULL); // a capability probe, no link
  host.tmsSupported = tmsCount ? 1 : tmsKept ? 2 : 0; // REUSABLE TMS: the finder knows this game's code, or it keeps them
  host.textSupported = textCount > 0;   // INSTANT TEXT
  gb_options_host();                    // a Game Boy game's own
  host.lookAroundSupported = wideSupported;
  look = (struct pd_wide_look){0, 0};
  host.hintsOnGameSupported = pd_game_move_hints_game(&game);
  speedChipSent = -1; // the host forgot the last game's
  speed_chip_sync();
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
  pd_quick_hatch_find(&game, &hatch);
  host.tradeEvoSupported = tradeEvoOk;
  host.quickHatchSupported = hatch.counter != 0;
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
  game_save_cancel(&gameSave); // the A it holds goes with gameKeyFrames
  boxAsk = 0; // a PC move picked before the jump is not the loaded game's
  flyAsk = flyStage = 0;
  gbTake = 0;
  gameKeyFrames = 0;
  shortcutExclusive = false;
  shortcutBlocked = polishedActions ? held : 0;
  if (battleInputOn) {
    pd_binput_init(&gameInput, &game, pd_lr_read_memory, polishedActions ? NULL : pd_lr_write_memory, core);
    ui.battleChoosingMove = ui.battleChoosingMon = false;
  }
  gbWildHeld = gbf != NULL; // a state taken while OFF carries the held rates: put back once when ON
}

/* ---- WILD PIN (the app's WildPin / WildPins): a HERE row's PIN makes the next wild encounter that way on this map the
 * pinned species. The map's slot array for that method ({u8 min, u8 max, u16 species} each) is written over in the ROM the
 * emulator runs, every slot the species at the lowest and highest level its own slots there have (fishing: all three
 * rods' 10, so any rod catches it); the game still makes the Pokemon. One encounter: the pin ends on the frame a wild
 * battle starts (a trainer's leaves it), when the player is on another map, on UNPIN, when WILD PIN goes OFF or a NUZLOCKE
 * run starts. The companion's own readers get the slots as the game has them (game.shadow: HERE's odds stay the game's).
 * RetroAchievements idle while a pin is in and through the wild battle it ended at (the host hears it as SHINY ODDS':
 * PD_ENV_SET_SHINY_ODDS_ACTIVE idles them). The app's games: retail English FireRed rev 1, LeafGreen, Emerald, Ruby and
 * Sapphire rev 1 / 2 (vanilla's one-set wild headers). */
#define PIN_MAX_BYTES 48
static bool pinBattleHold, pinWasBattle, pinRaIdle;
static uint32_t pinAddr; // 0 = no pin in
static int pinLen, pinGroup, pinNum;
static uint8_t pinOrig[PIN_MAX_BYTES], pinData[PIN_MAX_BYTES];

/* ---- SHINY ODDS (the app's ShinyOdds.Roller): a new wild foe made shiny at the odds picked, before the battle draws it
 * (pd_shiny_odds.c). The games whose hash gave them a shiny check (pd_shiny_target); foes only, not the app's gifts. */
static struct pd_shiny_target shinyTarget;
static struct pd_shiny_roller shinyRoller;
static bool shinyOk, shinyRaised, pinIdle;

/* RetroAchievements idle (the host's PD_ENV_SET_SHINY_ODDS_ACTIVE) while a pin is in or SHINY ODDS is raised. */
static void ra_idle_say(bool force) {
  const bool idle = pinIdle || shinyRaised || catchIn || gb_catch_in();
  if (idle == pinRaIdle && !force) return;
  pinRaIdle = idle;
  if (realEnv) realEnv(PD_ENV_SET_SHINY_ODDS_ACTIVE, &pinRaIdle);
}
static void wild_pin_ra(void) {
  pinIdle = pinAddr || pinBattleHold;
  ra_idle_say(false);
}
static void shiny_setup(void) {
  shinyOk = PD_BE_IS_GBA() && pd_shiny_target(&game, &shinyTarget);
  pd_shiny_roller_reset(&shinyRoller, (uint64_t)time(NULL) * 0x9E3779B97F4A7C15ull ^ (uintptr_t)&shinyRoller);
  host.shinyOddsSupported = shinyOk;
  shinyRaised = false;
  ra_idle_say(true); // a new game: the host forgot what the last one said
}
/* ALWAYS CATCH: its patch in while the setting is on and no Nuzlocke run is (the app's GameOptions.wanted, read each frame,
 * so starting or ending a run takes effect by itself); RetroAchievements idle meanwhile (setAlwaysCatchActive). */
static void catch_tick(void) {
  const bool want = catchCount > 0 && settings.alwaysCatch && !host.nuzlockeOn;
  if (want == catchIn) return;
  rom_writes_apply(catchWrites, catchCount, want);
  catchIn = want;
  ra_idle_say(false);
}
static void shiny_tick(void) {
  const int i = settings.shinyOdds > 0 && settings.shinyOdds < PD_SHINY_ODDS_CHOICES ? settings.shinyOdds : 0;
  const bool was = shinyRaised;
  shinyRaised = shinyOk && i > 0;
  ra_idle_say(false);
  if (!shinyRaised) return;
  if (!was) pd_shiny_roller_forget(&shinyRoller); // off for a while: the starters and gifts' watch looks again
  // The field screen (a gift's script runs there, text box and all): not a menu screen, a battle or a fade.
  const int scene = wideSupported ? pk_wide_scene() : -1;
  const bool field = scene == PK_WIDE_SCENE_FIELD || scene == PK_WIDE_SCENE_TEXT || scene == PK_WIDE_SCENE_OVERLAY;
  pd_shiny_tick(&shinyRoller, &shinyTarget, pd_shiny_odds[i], field, pd_lr_read_memory, pd_lr_write_memory, core);
}

/* [bytes] at [addr] in the running ROM, where it still holds [expect] (another patch's bytes are left alone). */
static void wild_pin_write(const uint8_t *bytes, const uint8_t *expect) {
  uint8_t *rom = (uint8_t *)PD_BE_ROM();
  if (!rom || !pinAddr) return;
  uint8_t *at = rom + (pinAddr - 0x08000000u);
  if (memcmp(at, expect, (size_t)pinLen)) return;
  memcpy(at, bytes, (size_t)pinLen);
#ifdef PD_ARMGBA
  jitInvalidate(gba, pinAddr, (uint32_t)pinLen);
#endif
}

static void wild_pin_clear(void) {
  if (pinAddr) {
    wild_pin_write(pinOrig, pinData);
    pinAddr = 0;
  }
  game.shadow = NULL;
  ui.pinnedSpecies = 0;
  wild_pin_ra();
}

static void wild_pin_reset(void) {
  wild_pin_clear();
  pinBattleHold = pinWasBattle = false;
  wild_pin_ra();
}

/* PIN on a HERE row: [species] on [method] (0 land, 1 water, 2 rock smash, 3 fishing) on the player's map; 0 = UNPIN. */
static void wild_pin_set(int species, int method) {
  wild_pin_clear();
  if (!species || !host.wildPinSupported || !settings.wildPin || nuzOn || !snap.valid || snap.inBattle || !snap.posOk) return;
  const int slots = pd_wild_pin_slots(method);
  const uint32_t addr = pd_wild_pin_addr(&game, snap.mapGroup, snap.mapNum, method);
  const uint8_t *orig = addr ? pd_rom_at(&game, addr, (size_t)slots * 4) : NULL;
  if (!orig || slots * 4 > PIN_MAX_BYTES) return;
  int lo = 0, hi = 0;
  for (int i = 0; i < slots; i++) {
    const uint8_t *m = orig + i * 4;
    const int sp = m[2] | m[3] << 8;
    if (sp != species || m[0] < 1 || m[0] > 100 || m[1] < m[0] || m[1] > 100) continue; // HERE's own rule for a real slot
    if (!lo || m[0] < lo) lo = m[0];
    if (m[1] > hi) hi = m[1];
  }
  if (!lo) return; // not one of this method's Pokemon here
  memcpy(pinOrig, orig, (size_t)slots * 4);
  for (int i = 0; i < slots; i++) {
    uint8_t *m = pinData + i * 4;
    m[0] = (uint8_t)lo;
    m[1] = (uint8_t)hi;
    m[2] = (uint8_t)(species & 0xFF);
    m[3] = (uint8_t)(species >> 8);
  }
  pinAddr = addr;
  pinLen = slots * 4;
  pinGroup = snap.mapGroup;
  pinNum = snap.mapNum;
  wild_pin_write(pinData, pinOrig);
  game.shadow = pinOrig;
  game.shadowAddr = pinAddr;
  game.shadowLen = (size_t)pinLen;
  ui.pinnedSpecies = species;
  ui.pinnedMethod = method;
  wild_pin_ra();
}

/* Each frame, after the snapshot: the PINs' state for HERE, and the pin's end. */
/* DAY AND NIGHT (the app's DayNight.kt and GameRuntime.stepTint): the overworld tinted by the clock, outdoors and on
 * the field, eased in and out 4 of 256 a frame; pk_wide.c's tintPalettes draws it (the renderer's palette copy only:
 * the game, its states and its save never see it). armGBA's renderer can't be hooked; the games with their own time of
 * day (Unbound, Heart and Soul, Elite Redux) keep theirs. */
static int dayTint[3] = {256, 256, 256}, daySent[3] = {256, 256, 256}, dayFrames;

static bool day_night_game(void) {
  return core && PD_BE_IS_GBA() && !game.blocked && game.guide != PD_GUIDE_UNBOUND && game.guide != PD_GUIDE_HEART_AND_SOUL &&
         game.guide != PD_GUIDE_ELITE_REDUX;
}

/* DayNight.at: the tint at [hour] (a night, a warm dawn, plain day, an orange dusk), straight between the keys. */
static void day_night_at(float hour, int out[3]) {
  static const float H[] = {0, 4.5f, 6, 7.5f, 16.5f, 18, 19.5f, 24};
  static const int C[][3] = {{135, 150, 225}, {135, 150, 225}, {245, 220, 220}, {256, 256, 256},
                             {256, 256, 256}, {255, 200, 165}, {135, 150, 225}, {135, 150, 225}};
  int i = 0;
  while (i < 6 && H[i + 1] <= hour)
    i++;
  float t = H[i + 1] > H[i] ? (hour - H[i]) / (H[i + 1] - H[i]) : 0;
  for (int c = 0; c < 3; c++)
    out[c] = (int)(C[i][c] + (C[i + 1][c] - C[i][c]) * t);
}

static void day_night_reset(void) {
  for (int c = 0; c < 3; c++)
    dayTint[c] = daySent[c] = 256;
  dayFrames = 0;
}

static void day_night_tick(void) {
  if (!host.dayNightSupported)
    return;
  int want[3] = {256, 256, 256};
  // DayNight.outdoors: town, city, route, ocean route; unknown counts as outdoors. On the field: not in a battle or a
  // menu screen (a text box keeps it, as the app's onField does).
  const int mapType = snap.posOk ? snap.mapType : -1;
  const bool outdoors = mapType < 0 || mapType == 1 || mapType == 2 || mapType == 3 || mapType == 6;
  const int scene = wideSupported ? pk_wide_scene() : PK_WIDE_SCENE_FIELD;
  const bool field = snap.valid && !snap.inBattle && !(fieldFlags & PK_FIELD_BATTLE) &&
                     (scene == PK_WIDE_SCENE_FIELD || scene == PK_WIDE_SCENE_TEXT || scene == PK_WIDE_SCENE_FADE);
  if (settings.dayNight && outdoors && field) {
    time_t now = time(NULL);
    struct tm lt;
#ifdef _WIN32
    if (!localtime_s(&lt, &now))
#else
    if (localtime_r(&now, &lt))
#endif
      day_night_at((float)lt.tm_hour + lt.tm_min / 60.0f, want);
  }
  bool changed = false;
  for (int c = 0; c < 3; c++) {
    const int d = want[c] - dayTint[c];
    dayTint[c] = d > -4 && d < 4 ? want[c] : dayTint[c] + (d > 0 ? 4 : -4);
    if (dayTint[c] != daySent[c]) {
      daySent[c] = dayTint[c];
      changed = true;
    }
  }
  // Sent again now and then while tinted: a state load or a reset leaves the renderer's own colours.
  if (changed || (++dayFrames % 60 == 0 && (daySent[0] != 256 || daySent[1] != 256 || daySent[2] != 256)))
    pk_tint_set(core, daySent[0], daySent[1], daySent[2]);
}

/* FOLLOWER (the app's GameFollower and MonArt): the party's first Pokémon that isn't an Egg walks a tile behind the
 * player, drawn by pk_wide.c as one more hardware sprite (never in the game's memory or states). Its sprites are the
 * following Pokémon of Heart and Soul, R.O.W.E., Recharged Yellow or Seaglass, from the player's own ROM: kept under
 * <pokedaisy>/look/mon the first time one of those runs, or found beside the game in its folder (a thread at load, once
 * per file: look/scanned.txt). Those games have followers of their own, so none here. */
#include <dirent.h>
/* SAVE GAME: the cart's save memory as it is now, kept as <pokedaisy>/save-backups/<game>.backup-YYYYmmdd-HHMMSS.sav (the
 * newest SAVE_BACKUPS a game) before the first one since the game was opened. Another frontend backs nothing up itself.
 * false = it couldn't be kept, so nothing is saved. */
#define SAVE_BACKUPS 5
static bool save_game_backup(void) {
  const void *save = retro_get_memory_data(RETRO_MEMORY_SAVE_RAM);
  const size_t size = retro_get_memory_size(RETRO_MEMORY_SAVE_RAM);
  if (!*pdDir || !save || !size)
    return false;
  char dir[1100], stem[300], path[1500], temp[1510];
  const char *base = pdGamePath;
  for (const char *p = pdGamePath; *p; p++)
    if (*p == '/' || *p == '\\')
      base = p + 1;
  const char *dot = strrchr(base, '.');
  if (*base)
    snprintf(stem, sizeof stem, "%.*s.backup-", dot && dot != base ? (int)(dot - base) : (int)strlen(base), base);
  else
    snprintf(stem, sizeof stem, "%08x.backup-", romCrc);
  snprintf(dir, sizeof dir, "%s/save-backups", pdDir);
  pd_mkdir(dir);
  char stamp[32];
  const time_t now = time(NULL);
  const struct tm *t = localtime(&now);
  if (!t || !strftime(stamp, sizeof stamp, "%Y%m%d-%H%M%S", t))
    return false;
  if (snprintf(path, sizeof path, "%s/%s%s.sav", dir, stem, stamp) >= (int)sizeof path)
    return false;
  snprintf(temp, sizeof temp, "%s.tmp", path);
  FILE *f = fopen(temp, "wb");
  bool ok = f && fwrite(save, 1, size, f) == size;
  if (f && fclose(f))
    ok = false;
  if (ok) {
    remove(path); // Windows' rename doesn't replace
    ok = rename(temp, path) == 0;
  }
  if (!ok) {
    remove(temp);
    return false;
  }
  // The oldest go: the names sort by their dates.
  for (;;) {
    char oldest[300] = "";
    int count = 0;
    DIR *d = opendir(dir);
    for (struct dirent *e; d && (e = readdir(d));) {
      const size_t n = strlen(e->d_name);
      if (strncmp(e->d_name, stem, strlen(stem)) || n != strlen(stem) + 19 || strcmp(e->d_name + n - 4, ".sav"))
        continue;
      count++;
      if (!*oldest || strcmp(e->d_name, oldest) < 0)
        snprintf(oldest, sizeof oldest, "%s", e->d_name);
    }
    if (d)
      closedir(d);
    if (count <= SAVE_BACKUPS || snprintf(path, sizeof path, "%s/%s", dir, oldest) >= (int)sizeof path || remove(path))
      return true;
  }
}
#define FOLLOW_THREADS 1
#ifdef _WIN32
#include <windows.h>
#else
#include <pthread.h>
#endif
// A thread of the companion's own (the ROMs' scan, the looks' scan): started, then joined once.
struct bg_thread {
#ifdef _WIN32
  HANDLE id;
#else
  pthread_t id;
#endif
  void (*run)(void);
  bool on;
};
#ifdef _WIN32
static DWORD WINAPI bg_main(LPVOID arg) {
  ((struct bg_thread *)arg)->run();
  return 0;
}
#else
static void *bg_main(void *arg) {
  ((struct bg_thread *)arg)->run();
  return NULL;
}
#endif
static bool bg_start(struct bg_thread *t, void (*run)(void)) {
  t->run = run;
#ifdef _WIN32
  t->id = CreateThread(NULL, 0, bg_main, t, 0, NULL);
  t->on = t->id != NULL;
#else
  t->on = pthread_create(&t->id, NULL, bg_main, t) == 0;
#endif
  return t->on;
}
static void bg_join(struct bg_thread *t) {
  if (!t->on)
    return;
#ifdef _WIN32
  WaitForSingleObject(t->id, INFINITE);
  CloseHandle(t->id);
#else
  pthread_join(t->id, NULL);
#endif
  t->on = false;
}
static struct bg_thread followThread;
static volatile int followScanDone; // the thread's done: the row and the sprite look again
static bool followOwn;              // this game is a source (its own followers)
static int followSent = -1;         // the national number whose sprite pk_wide.c has; 0 none, -1 nothing sent yet
static bool followShown;
static int followFrames;

#ifdef FOLLOW_THREADS
static char followRomsDir[1050]; // the host's ROMs folder (PD_ENV_GET_ROMS_DIR), "" = beside the game only

// The files already read (look/scanned.txt): "4|name|size|time" a line. NULL when there are none.
static char *follow_list_read(const char *list) {
  FILE *f = fopen(list, "rb");
  if (!f)
    return NULL;
  fseek(f, 0, SEEK_END);
  const long n = ftell(f);
  rewind(f);
  char *text = n > 0 ? malloc((size_t)n + 1) : NULL;
  if (text)
    text[fread(text, 1, (size_t)n, f)] = 0;
  fclose(f);
  return text;
}
static bool follow_listed(const char *text, const char *id) {
  const size_t n = strlen(id);
  for (const char *at = text; at && (at = strstr(at, id)); at += n)
    if ((at == text || at[-1] == '\n') && (at[n] == '\n' || at[n] == '\r' || !at[n]))
      return true;
  return false;
}
static void follow_list_add(const char *list, const char *id) {
  FILE *out = fopen(list, "a");
  if (out) {
    fprintf(out, "%s\n", id);
    fclose(out);
  }
}
static void follow_id(char *id, size_t len, const char *name, const struct stat *st) {
  // 4: FOLLOWER's sprites as one file a source (files read for less are read once more).
  snprintf(id, len, "4|%s|%lld|%lld", name, (long long)st->st_size, (long long)st->st_mtime);
}

// Every source is kept: nothing left to read.
static bool follow_all_kept(void) {
  return pd_mon_art_sources(pdDir) >= 4 && pd_text_look_kept(pdDir, PD_TEXT_FIRERED) && pd_text_look_kept(pdDir, PD_TEXT_EMERALD) &&
         pd_look_kept(pdDir) == 0xFFu;
}

// FOLLOWER's sprites, TEXT LOOK's boxes and PLAYER LOOK's heroes of one ROM, those not kept yet.
static void follow_keep(const uint8_t *rom, size_t size) {
  if (pd_mon_art_sources(pdDir) < 4)
    pd_mon_art_keep(rom, size, pdDir);
  pd_text_look_keep(rom, size, pdDir);
  unsigned whole; // the heroes it has whole: the 3DS remembers them, here every start may look again
  if (pd_look_kept(pdDir) != 0xFFu)
    pd_look_keep_rom(rom, size, pdDir, &whole);
}

// The GBA ROMs in [folder] (and its folders, [depth] more levels), each read once (by name, size and time); true once every
// source is kept. Everything looked for comes from a game with one of the main games' codes (the hacks keep theirs), so any
// other game is passed over by its header.
static bool follow_scan_dir(const char *folder, char sep, const char *list, int depth) {
  char path[2200], id[1300];
  DIR *d = opendir(folder);
  char *seen = d ? follow_list_read(list) : NULL;
  struct dirent *e;
  bool all = false;
  while (d && !all && !pd_romart_stop && (e = readdir(d))) {
    if (e->d_name[0] == '.')
      continue;
    snprintf(path, sizeof path, "%s%c%s", folder, sep, e->d_name);
    struct stat st;
    if (stat(path, &st) != 0)
      continue;
    if (S_ISDIR(st.st_mode)) {
      if (depth > 0)
        all = follow_scan_dir(path, sep, list, depth - 1);
      continue;
    }
    const char *dot = strrchr(e->d_name, '.');
#ifdef _WIN32
    if (!dot || _stricmp(dot, ".gba"))
#else
    if (!dot || strcasecmp(dot, ".gba"))
#endif
      continue;
    if (!strcmp(path, pdGamePath) || st.st_size < 0x800000 || st.st_size > 0x2000000)
      continue;
    follow_id(id, sizeof id, e->d_name, &st);
    if (follow_listed(seen, id))
      continue;
    FILE *f = fopen(path, "rb");
    char head[0xB0];
    if (f && fread(head, 1, sizeof head, f) == sizeof head && pd_look_engine(head + 0xAC) != PD_LOOK_NONE) {
      uint8_t *bytes = malloc((size_t)st.st_size);
      size_t got = 0, n = 0;
      rewind(f);
      while (bytes && !pd_romart_stop && got < (size_t)st.st_size &&
             (n = fread(bytes + got, 1, (size_t)st.st_size - got < 1u << 20 ? (size_t)st.st_size - got : 1u << 20, f)) > 0)
        got += n;
      if (bytes && got == (size_t)st.st_size) {
        follow_keep(bytes, got);
        all = follow_all_kept();
      }
      free(bytes);
    }
    if (f)
      fclose(f);
    if (pd_romart_stop)
      break; // the game is closing: this file is read again next time
    follow_list_add(list, id);
  }
  free(seen);
  if (d)
    closedir(d);
  return all;
}

// The game itself, then the GBA ROMs beside it and in the host's ROMs folder (four levels down), until every source is kept.
static void follow_scan(void) {
  char folder[1050], list[1100];
  snprintf(folder, sizeof folder, "%s", pdGamePath);
  char *slash = strrchr(folder, '/');
#ifdef _WIN32
  char *back = strrchr(folder, '\\');
  if (back && (!slash || back > slash))
    slash = back;
#endif
  const char sep = slash ? *slash : '/';
  if (slash)
    *slash = 0;
  snprintf(list, sizeof list, "%s/look", pdDir);
  pd_mkdir(list); // for the list, when nothing is found to keep
  snprintf(list, sizeof list, "%s/look/scanned.txt", pdDir);
  bool all = follow_all_kept();
  struct stat st;
  if (!all && stat(pdGamePath, &st) == 0) {
    char id[1300];
    follow_id(id, sizeof id, slash ? slash + 1 : folder, &st);
    char *seen = follow_list_read(list);
    if (!follow_listed(seen, id)) {
      follow_keep(game.rom, game.romSize);
      if (!pd_romart_stop) {
        follow_list_add(list, id);
        all = follow_all_kept();
      }
    }
    free(seen);
  }
  if (!all && slash)
    all = follow_scan_dir(folder, sep, list, 0);
  if (!all && followRomsDir[0] && (!slash || strcmp(followRomsDir, folder)))
    follow_scan_dir(followRomsDir, sep, list, 4);
  followScanDone = 1;
}
#endif

/* The Game Boy games' FOLLOWER (pk_gb_follow.c, the app's gbFollower): Red, Blue, Gold, Silver, Crystal and Green (Translated)
 * draw the lead's own party icon, both poses, from the cart (pd_gb_icon_frames) into the finished frame, the path followed from
 * the game's RAM. Nothing to keep: the row is there on every cart it knows. */
static bool gbFollow;     // this cart is one the follower knows
static int gbFollowLead;  // the Dex number whose icon it has (0 none)
#ifndef PD_ARMGBA
static uint32_t gbFollowPx[160 * 144], gbFollowWas[160 * 144];
#endif

static void gb_follow_frame(void) {
#ifndef PD_ARMGBA
  int lead = 0;
  if (settings.follower && snap.valid)
    for (int i = 0; i < snap.partyCount && !lead; i++) {
      const int species = snap.party[i].species;
      if (species > 0 && species <= 251 && species != PD_SPECIES_EGG)
        lead = species;
      else if (species > 0 && species != PD_SPECIES_EGG)
        break; // the lead isn't one the icons have (Polished's forms): none
    }
  if (lead != gbFollowLead) {
    static uint32_t icon[512];
    const bool ok = lead && pd_gb_icon_frames(&game, lead, icon);
    pk_gb_follow_set(ok ? icon : NULL);
    pk_gb_follow_show(ok);
    gbFollowLead = lead;
  }
  if (!gbFollowLead || gameW != 160 || gameH != 144)
    return;
  for (int y = 0; y < 144; y++)
    for (int x = 0; x < 160; x++)
      gbFollowPx[y * 160 + x] = gbFollowWas[y * 160 + x] = to_xbgr(outputBuffer[y * 256 + x]);
  pk_gb_follow_frame(core, gbFollowPx, 160, 144, 160);
  for (int i = 0; i < 160 * 144; i++)
    if (gbFollowPx[i] != gbFollowWas[i])
      outputBuffer[(i / 160) * 256 + i % 160] = xbgr_to565(gbFollowPx[i]);
#endif
}

/* PLAYER LOOK and RIDE ON (the app's PlayerLook / RideOn / GamePlayerLook / GameRide): one patch for the player's
 * appearance. PLAYER LOOK dresses the hero as another game's (and with RIVAL LOOK the rival as its counterpart), RIDE ON
 * puts the rider over the bike sheets as worn; both go in as ROM blocks (pk_cheats_block: the file's bytes kept, the
 * Poller's and RetroAchievements' hashes see the file), all or none. Then the palettes the game already loaded are swapped
 * (pk_cheats_repalette), again after a state load, and the player's sprite set up again on the field (pk_look_refresh).
 * The vehicle is pk_wide.c's ride sprite behind the rider while they're on the bike. The carts the app dresses only
 * (pd_ride_supported); the heroes come from the ROMs played here or beside this one (follow_scan). */
#ifdef PD_ARMGBA
/* armGBA's ROM blocks (pk_cheats.c's on mGBA): the bytes go into the ROM armGBA runs (its own copy of the file), the
 * originals kept, the recompiler told; a block over another one, or over bytes that aren't the ones it was built
 * from, is refused. The loaded palettes are swapped by pd_agba_repalette (pd_lr_mem_agba.c). */
#define AGBA_MAX_BLOCKS 160
static struct { uint32_t addr; int len; uint8_t *orig; } agbaBlocks[AGBA_MAX_BLOCKS];
static int agbaBlockCount;
int pd_agba_repalette(const uint8_t *from, int n, const uint8_t *to);

static int agba_block(uint32_t addr, const uint8_t *data, int len, uint32_t crc) {
  uint8_t *rom = core ? (uint8_t *)PD_BE_ROM() : NULL;
  const uint32_t off = addr - 0x08000000u;
  if (!rom || len < 1 || agbaBlockCount >= AGBA_MAX_BLOCKS || addr < 0x08000000u || (size_t)off + (size_t)len > PD_BE_ROM_LEN())
    return 0;
  for (int i = 0; i < agbaBlockCount; i++)
    if (addr < agbaBlocks[i].addr + (uint32_t)agbaBlocks[i].len && agbaBlocks[i].addr < addr + (uint32_t)len)
      return 0;
  if (pd_be_crc32(rom + off, (size_t)len) != crc)
    return 0;
  uint8_t *orig = malloc((size_t)len);
  if (!orig)
    return 0;
  memcpy(orig, rom + off, (size_t)len);
  memcpy(rom + off, data, (size_t)len);
  jitInvalidate(gba, addr, (uint32_t)len);
  agbaBlocks[agbaBlockCount].addr = addr;
  agbaBlocks[agbaBlockCount].len = len;
  agbaBlocks[agbaBlockCount++].orig = orig;
  return 1;
}

// The blocks inside [addr, addr + len) taken out (the file's bytes back), the others kept.
static int agba_unblock_range(uint32_t addr, uint32_t len) {
  uint8_t *rom = core ? (uint8_t *)PD_BE_ROM() : NULL; // none once the game is gone: the originals are only let go
  int removed = 0, kept = 0;
  for (int i = 0; i < agbaBlockCount; i++) {
    if (agbaBlocks[i].addr >= addr && agbaBlocks[i].addr + (uint32_t)agbaBlocks[i].len <= addr + len) {
      if (rom) {
        memcpy(rom + (agbaBlocks[i].addr - 0x08000000u), agbaBlocks[i].orig, (size_t)agbaBlocks[i].len);
        jitInvalidate(gba, agbaBlocks[i].addr, (uint32_t)agbaBlocks[i].len);
      }
      free(agbaBlocks[i].orig);
      removed++;
    } else {
      agbaBlocks[kept++] = agbaBlocks[i];
    }
  }
  agbaBlockCount = kept;
  return removed;
}
#define pk_cheats_block(c, a, d, l, k) ((void)(c), agba_block((a), (d), (l), (k)))
#define pk_cheats_unblock_range(c, a, l) ((void)(c), agba_unblock_range((a), (l)))
#define pk_cheats_repalette(c, f, n, t) ((void)(c), pd_agba_repalette((f), (n), (t)))
#endif

#define RIDE_MAX_BLOCKS 96
static struct { uint32_t addr; int len; } rideBlocks[RIDE_MAX_BLOCKS];
static int rideBlockCount, rideSentVehicle = -1, rideSentGender = -2, rideFrames;
static bool rideShown;
static bool dressSupported; // PLAYER LOOK / RIDE ON's carts (pd_ride_supported)
static int lookEngine = PD_LOOK_NONE, lookSent = -1, lookRivalSent = -1, lookRefreshFrames;
static struct pd_look_scan *lookScan;
/* A look is built from a pass over the whole ROM and the kept art. The pass takes a handheld a second or more, so it's made
 * once a ROM, on a thread, the game playing on, and kept (look/scan-<sha1>.bin); the patch goes in when it's done. */
struct look_want { int me, look, rival, vehicle, mons[6], monCount; };
static struct look_want lookJob;       // what the thread builds
static struct pd_look_patch lookPatch; // and what came of it
static bool lookBuilt, lookScanned;
static volatile bool lookJobEnded;
static struct bg_thread lookThread;
// The scan as kept from an earlier start, if it is.
static bool look_scan_kept(char *path, size_t len) {
  if (!lookScanned && *pdDir && game.sha1[0]) {
    snprintf(path, len, "%s/look/scan-%s.bin", pdDir, game.sha1);
    lookScan = pd_look_scan_load(game.rom, game.romSize, path);
    lookScanned = lookScan != NULL;
  }
  return lookScanned;
}
static void look_job(void) {
  const struct look_want w = lookJob;
  char path[1200] = "";
  if (!look_scan_kept(path, sizeof path)) {
    lookScan = pd_look_scan_rom(game.rom, game.romSize);
    lookScanned = true;
    if (*path && !pd_romart_stop) // stopped, it isn't whole
      pd_look_scan_save(lookScan, path);
  }
  if (w.look >= PD_LOOK_MON) {
    // The Pokémon, the party's others for the palettes a state may hold; no vehicle under a Pokémon (the app's).
    static uint8_t recs[6][PD_MON_ART_SIZE];
    const uint8_t *party[6];
    int np = 0, mine = -1;
    for (int k = 0; k < w.monCount; k++)
      if (pd_mon_art_record(pdDir, w.mons[k], recs[k])) {
        if (PD_LOOK_MON + w.mons[k] == w.look)
          mine = k;
        else
          party[np++] = recs[k];
      }
    lookBuilt = mine >= 0 && pd_look_build_mon(lookScan, w.me, recs[mine], party, np, pdDir, &lookPatch);
  } else {
    lookBuilt = pd_look_build(lookScan, w.me, w.look, w.rival, w.vehicle, pdDir, &lookPatch);
  }
  lookJobEnded = true;
}
static void look_patch_drop(void) {
  if (lookBuilt)
    pd_look_patch_free(&lookPatch);
  lookBuilt = false;
}
// Whether [w]'s patch is there (lookBuilt, lookPatch: the caller's now); asked again each frame until it is.
static bool look_ready(const struct look_want *w) {
  if (lookThread.on) {
    if (!lookJobEnded)
      return false;
    bg_join(&lookThread);
    if (!memcmp(w, &lookJob, sizeof *w))
      return true;
    look_patch_drop(); // changed meanwhile
  }
  lookJob = *w;
  lookJobEnded = false;
  char path[1200];
  if (w->look >= 0 && look_scan_kept(path, sizeof path)) { // quick then: worn from the first picture on
    look_job();
    return true;
  }
  if (bg_start(&lookThread, look_job))
    return false;
  look_job(); // no thread to be had: here
  return true;
}
static void look_job_stop(void) {
  pd_romart_stop = true;
  bg_join(&lookThread);
  pd_romart_stop = false;
  look_patch_drop();
  pd_look_scan_free(lookScan);
  lookScan = NULL;
  lookScanned = false;
}
static struct pd_look_pal lookPals[4];
static int lookPalCount;
static uint8_t lookPlayerPal[32];
static bool lookHasPlayerPal, lookWorn, lookSettlePending, lookFirstLoad;
static unsigned lookKept;
static int lookPartySpecies[6] = {-1}; // the party the Pokémon looks were found for
static unsigned long long lookSettleFrame;

static void look_settle(void) {
  for (int i = 0; i < lookPalCount; i++)
    pk_cheats_repalette(core, &lookPals[i].from[0][0], lookPals[i].n, lookPals[i].to);
  lookRefreshFrames = lookHasPlayerPal ? 600 : 0;
}

static void ride_unblock(void) {
  for (int i = 0; i < rideBlockCount; i++)
    if (core)
      pk_cheats_unblock_range(core, rideBlocks[i].addr, (uint32_t)rideBlocks[i].len);
  rideBlockCount = 0;
}

/* TEXT LOOK (the app's TextLook / TextArt): the other game's dialogue box and font in this one, FireRed's in Emerald and
 * Emerald's in FireRed / LeafGreen, as ROM blocks over the game's own. Each game's look is kept under <pokedaisy>/look/text
 * from a ROM of it: the running one, or one in the same folder (follow_scan). The carts RIDE ON dresses. */
#define TEXT_MAX_BLOCKS 24
static struct { uint32_t addr; int len; } textBlocks[TEXT_MAX_BLOCKS];
static int textBlockCount, textHost, textSent = -1;

static void text_look_unblock(void) {
  for (int i = 0; i < textBlockCount; i++)
    if (core)
      pk_cheats_unblock_range(core, textBlocks[i].addr, (uint32_t)textBlocks[i].len);
  textBlockCount = 0;
}

// The row's value: the other game's look, once it's kept.
static void text_look_refresh(void) {
  const int other = textHost == PD_TEXT_FIRERED ? PD_TEXT_EMERALD : PD_TEXT_FIRERED;
  host.textLookName = textHost && *pdDir && pd_text_look_kept(pdDir, other) ? (other == PD_TEXT_FIRERED ? "FIRERED" : "EMERALD") : NULL;
}

static void text_look_tick(void) {
  const int want = textHost && host.textLookName && settings.textLook ? 1 : 0;
  if (want == textSent)
    return;
  text_look_unblock();
  if (want) {
    struct pd_ride_block b[TEXT_MAX_BLOCKS];
    const int other = textHost == PD_TEXT_FIRERED ? PD_TEXT_EMERALD : PD_TEXT_FIRERED;
    const int n = pd_text_look_build(&game, textHost, other, pdDir, b, TEXT_MAX_BLOCKS);
    for (int i = 0; i < n; i++) {
      const uint32_t addr = 0x08000000u + b[i].off;
      if (textBlockCount < TEXT_MAX_BLOCKS && pk_cheats_block(core, addr, b[i].data, b[i].len, b[i].crc))
        textBlocks[textBlockCount].addr = addr, textBlocks[textBlockCount++].len = b[i].len;
      free(b[i].data);
    }
  }
  textSent = want;
}

static void ride_setup(void) {
  textHost = PD_BE_IS_GBA() && game.rom && !game.blocked && pd_ride_supported(&game) ? pd_text_look_host(&game) : 0;
  textSent = -1;
  text_look_refresh();
  rideSentVehicle = -1;
  rideSentGender = -2;
  rideShown = false;
  rideFrames = 0;
  lookSent = lookRivalSent = -1;
  lookPalCount = 0;
  lookHasPlayerPal = lookWorn = lookSettlePending = false;
  lookFirstLoad = true;
  lookRefreshFrames = 0;
  lookPartySpecies[0] = -1; // the party's looks found again
  host.lookMonCount = 0;
  dressSupported = PD_BE_IS_GBA() && game.rom && !game.blocked && pd_ride_supported(&game);
#ifdef PD_ARMGBA
  host.rideSupported = false; // its view takes the palette writes now (FOLLOWER's), but the ride hasn't been seen there yet
#else
  host.rideSupported = dressSupported;
#endif
  lookEngine = dressSupported ? pd_look_engine(game.code) : PD_LOOK_NONE;
  lookKept = lookEngine != PD_LOOK_NONE && *pdDir ? pd_look_kept(pdDir) : 0;
  host.playerLooks = 0;
  host.rivalLookSupported = lookEngine == PD_LOOK_EMERALD || lookEngine == PD_LOOK_RUBY;
}

static void ride_stop(void) {
  ride_unblock();
  text_look_unblock();
#ifdef PD_ARMGBA
  agba_unblock_range(0x08000000u, 0x02000000u); // whatever ride_unblock passed by (no core) let go
#endif
  textHost = 0;
  textSent = -1;
  host.textLookName = NULL;
  if (rideSentVehicle > 0 || rideShown) {
    pk_ride_show(core, 0);
    pk_ride_set(NULL, NULL, 32);
  }
  rideSentVehicle = -1;
  rideSentGender = -2;
  rideShown = false;
  host.rideSupported = dressSupported = false;
  look_job_stop();
  pd_map_head_worn(NULL, NULL);
  lookEngine = PD_LOOK_NONE;
  host.playerLooks = 0;
  host.rivalLookSupported = false;
}

static void ride_tick(void) {
  text_look_tick();
  if (!dressSupported)
    return;
  // The hero by the save's gender (the sheets are theirs); nothing until it's read.
  const int gender = snap.valid && (snap.gender == 0 || snap.gender == 1) ? snap.gender : -1;
  const int me = gender >= 0 && lookEngine != PD_LOOK_NONE ? pd_look_self(lookEngine, gender == 1) : -1;
  host.playerLooks = me >= 0 ? lookKept & ~(1u << me) : 0;
  // PLAYER LOOK's Pokémon: the party's whose following sprite is kept (a FOLLOWER source played here or beside the
  // game), found again when the party changes.
  if (me >= 0 && snap.valid) {
    int species[6];
    for (int i = 0; i < 6; i++)
      species[i] = i < snap.partyCount ? snap.party[i].species : 0;
    if (memcmp(species, lookPartySpecies, sizeof species)) {
      memcpy(lookPartySpecies, species, sizeof species);
      host.lookMonCount = 0;
      static uint8_t rec[PD_MON_ART_SIZE];
      for (int i = 0; i < 6 && host.followerReady; i++) {
        if (species[i] <= 0 || species[i] == PD_SPECIES_EGG)
          continue;
        int national = pd_dex_national(&game, species[i]);
        if (!national && species[i] <= 251)
          national = species[i];
        bool dup = false;
        for (int k = 0; k < host.lookMonCount; k++)
          dup |= host.lookMons[k] == national;
        if (dup || national < 1 || national > PD_MON_ART_LAST || !pd_mon_art_record(pdDir, national, rec))
          continue;
        char buf[32];
        snprintf(host.lookMonNames[host.lookMonCount], sizeof host.lookMonNames[0], "%s", pd_species_name(&game, species[i], buf, sizeof buf));
        host.lookMons[host.lookMonCount++] = national;
      }
    }
  }
  const int want = gender >= 0 && host.rideSupported && settings.rideVehicle > 0 && settings.rideVehicle <= PD_RIDE_VEHICLES ? settings.rideVehicle : 0;
  int look = me >= 0 && settings.playerLook > 0 && settings.playerLook <= PD_LOOK_CHARS && (host.playerLooks >> (settings.playerLook - 1) & 1)
                 ? settings.playerLook - 1 : -1;
  // A Pokémon look while it's in the party (the app's: only then), as PD_LOOK_MON + its number.
  for (int k = 0; me >= 0 && look < 0 && k < host.lookMonCount; k++)
    if (settings.playerLook == PD_LOOK_MON + host.lookMons[k])
      look = settings.playerLook;
  const int rival = look >= 0 && look < PD_LOOK_CHARS && host.rivalLookSupported && settings.rivalLook ? 1 : 0;
  // Their own look and the bike needs nothing, unless a look was worn: then its palettes go back.
  const bool build = me >= 0 && (want || look >= 0 || lookWorn);
  struct look_want job = {me, look, rival, want, {0}, look >= PD_LOOK_MON ? host.lookMonCount : 0};
  for (int k = 0; k < job.monCount; k++)
    job.mons[k] = host.lookMons[k];
  if ((want != rideSentVehicle || gender != rideSentGender || look != lookSent || rival != lookRivalSent) && (!build || look_ready(&job))) {
    ride_unblock();
    static uint8_t frames[PD_RIDE_SPRITE_BYTES], pal[32];
    int width = 32;
    bool sprite = false;
    if (build && lookBuilt) {
      struct pd_look_patch patch = lookPatch;
      lookBuilt = false; // freed below
      bool all = true;
      for (int i = 0; i < patch.n && all; i++) {
        const uint32_t addr = 0x08000000u + patch.blocks[i].off;
        all = rideBlockCount < RIDE_MAX_BLOCKS && pk_cheats_block(core, addr, patch.blocks[i].data, patch.blocks[i].len, patch.blocks[i].crc);
        if (all)
          rideBlocks[rideBlockCount].addr = addr, rideBlocks[rideBlockCount++].len = patch.blocks[i].len;
      }
      if (!all) { // the ROM didn't match: left as it is
        ride_unblock();
        fprintf(stderr, "pokedaisy: player look: the ROM didn't match, left as it is\n");
      }
      lookPalCount = all ? patch.npals : 0;
      memcpy(lookPals, patch.pals, sizeof lookPals);
      lookHasPlayerPal = all && patch.hasPlayerPal;
      memcpy(lookPlayerPal, patch.playerPal, 32);
      pd_look_patch_free(&patch);
      look_settle();
      if (look >= 0 && all)
        lookWorn = true;
      // The companion's MAP and the HUD's minimap show the worn hero's head, as the game's own map does.
      uint8_t head[128], headPal[32];
      const bool worn = look >= 0 && look < PD_LOOK_CHARS && all && pd_look_head(pdDir, look, head, headPal);
      pd_map_head_worn(worn ? head : NULL, worn ? headPal : NULL);
      hudDrawnKey = 0; // the minimap's head
      sprite = want && look < PD_LOOK_MON && rideBlockCount > 0 && pd_ride_sprite(want, frames, pal, &width);
    }
    pk_ride_set(sprite ? frames : NULL, sprite ? pal : NULL, width);
    rideSentVehicle = want;
    rideSentGender = gender;
    lookSent = look;
    lookRivalSent = rival;
  }
  // A state loaded (not a rewind step): its palettes put right, at most twice a second; the first one of the session
  // too, should it have been made in a look (the resume).
  if (lookSettlePending && me >= 0 && wall_ms() - lookSettleFrame >= 500) {
    lookSettlePending = false;
    lookSettleFrame = wall_ms();
    if (lookPalCount)
      look_settle();
    else if (lookFirstLoad && host.playerLooks)
      lookWorn = true, lookSent = -2; // builds the game's own palettes back on the next frame
    lookFirstLoad = false;
  }
  // GameRide.step: on the field the player walks (no battle, menu or region map); pk_wide.c checks the bike itself.
  const int scene = wideSupported ? pk_wide_scene() : PK_WIDE_SCENE_FIELD;
  const bool field = rideBlockCount > 0 && snap.valid && !snap.inBattle && fieldKnown && !(fieldFlags & PK_FIELD_BATTLE) &&
                     (scene == PK_WIDE_SCENE_FIELD || scene == PK_WIDE_SCENE_TEXT || scene == PK_WIDE_SCENE_FADE);
  if (field != rideShown || (field && ++rideFrames % 60 == 0)) {
    pk_ride_show(core, field);
    rideShown = field;
  }
  // PLAYER LOOK: the player's sprite set up again from its record and its palette slot in the look's colours, once the
  // field shows it (GamePlayerLook.fieldFrame; tried for ten seconds).
  const bool onField = snap.valid && !snap.inBattle && fieldKnown && !(fieldFlags & PK_FIELD_BATTLE) && scene == PK_WIDE_SCENE_FIELD;
  if (lookRefreshFrames > 0 && onField) {
    if (pk_look_refresh(core, lookPlayerPal))
      lookRefreshFrames = 0;
    else
      lookRefreshFrames--;
  }
}

static void follower_setup(uint32_t crc) {
  host.followerSupported = false;
  host.followerReady = false;
  followOwn = false;
  followSent = -1;
  followShown = false;
  followFrames = 0;
  followScanDone = 0;
  gbFollowLead = 0;
#ifndef PD_ARMGBA
  gbFollow = core && !PD_BE_IS_GBA() && pk_gb_follow_knows(crc);
  pk_gb_follow_forget();
  pk_gb_follow_set(NULL);
  pk_gb_follow_show(0);
  if (gbFollow) {
    host.followerSupported = host.followerReady = true;
    return;
  }
#else
  (void)crc;
#endif
#ifdef FOLLOW_THREADS
  if (!core || !PD_BE_IS_GBA() || !game.rom || game.blocked || !*pdDir)
    return;
  followOwn = pd_mon_art_source(game.rom, game.romSize) != NULL || game.guide == PD_GUIDE_SOULGOLD;
  host.followerSupported = fieldKnown && !followOwn;
  host.followerReady = pd_mon_art_sources(pdDir) > 0;
  followOwn = followOwn && game.guide != PD_GUIDE_SOULGOLD; // SoulGold isn't a source of sprites
  const char *roms = NULL;
  followRomsDir[0] = 0;
  if (realEnv && realEnv(PD_ENV_GET_ROMS_DIR, (void *)&roms) && roms && *roms)
    snprintf(followRomsDir, sizeof followRomsDir, "%s", roms);
  bg_start(&followThread, follow_scan);
#endif
}

static void follower_stop(void) {
#ifndef PD_ARMGBA
  if (gbFollow) {
    pk_gb_follow_set(NULL);
    pk_gb_follow_show(0);
  }
#endif
  gbFollow = false;
  gbFollowLead = 0;
#ifdef FOLLOW_THREADS
  // A folder of hundreds of ROMs takes the scan half a minute or more: it stops here, the rest is read in the next game.
  // The look's scan stops with it, before the flag goes down: one that broke off on it and then found it down would keep its
  // half as the whole ROM's.
  pd_romart_stop = true;
  bg_join(&followThread);
  bg_join(&lookThread);
  pd_romart_stop = false;
  if (followSent > 0 || followShown) {
    pk_follower_show(core, 0);
    pk_follower_set(NULL, NULL);
  }
#endif
  followSent = -1;
  followShown = false;
  host.followerSupported = host.followerReady = false;
}

static void follower_tick(void) {
#ifdef FOLLOW_THREADS
  if (followScanDone == 1) { // the thread kept what it found: the row and the lead's sprite look again
    followScanDone = 2;
    host.followerReady = pd_mon_art_sources(pdDir) > 0;
    text_look_refresh();
    if (lookEngine != PD_LOOK_NONE)
      lookKept = pd_look_kept(pdDir);
    lookPartySpecies[0] = -1; // a FOLLOWER source may have come: the party's Pokémon looked for again
    followSent = -1;
  }
  if (!host.followerSupported)
    return;
  int national = 0;
  if (settings.follower && host.followerReady && snap.valid)
    for (int i = 0; i < snap.partyCount; i++) {
      const int species = snap.party[i].species;
      if (species <= 0 || species == PD_SPECIES_EGG)
        continue;
      national = pd_dex_national(&game, species);
      if (!national && species <= 251)
        national = species; // the first two generations' ids are their numbers in every Gen 3 game
      break;
    }
  if (national != followSent) {
    static uint8_t frames[PD_MON_ART_FRAMES], palette[32];
    if (national > 0 && pd_mon_art_load(pdDir, national, frames, palette))
      pk_follower_set(frames, palette);
    else {
      pk_follower_set(NULL, NULL);
      national = national > 0 ? -national : 0; // no sprite for it: asked once, not every frame
    }
    followSent = national;
  }
  // The field the player walks, not surfing, no battle or menu (a text box keeps it, as the app's onField does).
  const int scene = wideSupported ? pk_wide_scene() : PK_WIDE_SCENE_FIELD;
  const bool field = followSent > 0 && snap.valid && !snap.inBattle && fieldKnown &&
                     !(fieldFlags & (PK_FIELD_BATTLE | PK_FIELD_SURF)) &&
                     (scene == PK_WIDE_SCENE_FIELD || scene == PK_WIDE_SCENE_TEXT || scene == PK_WIDE_SCENE_FADE);
  if (field != followShown || (field && ++followFrames % 60 == 0)) {
    pk_follower_show(core, field);
    followShown = field;
  }
#endif
}

static void wild_pin_tick(void) {
  const bool on = host.wildPinSupported && settings.wildPin;
  ui.wildPinOffered = on;
  ui.wildPinBlocked = nuzOn ? "OFF IN A NUZLOCKE RUN" : snap.inBattle ? "NOT IN A BATTLE" : NULL;
  const bool battle = snap.valid && snap.inBattle;
  if (pinAddr) {
    if (!on || nuzOn)
      wild_pin_clear();
    else if (battle && !pinWasBattle && !snap.isTrainer) {
      wild_pin_clear(); // the foe is made by now: one encounter
      pinBattleHold = true;
    } else if (snap.valid && snap.posOk && !battle && (snap.mapGroup != pinGroup || snap.mapNum != pinNum))
      wild_pin_clear();
  }
  if (!battle && snap.valid) pinBattleHold = false;
  pinWasBattle = battle;
  wild_pin_ra();
}

/* ---- UNDO TURN (the app's GameBattleUndo): each turn of a single battle starts with a state, kept in memory in a ring of
 * three, and the BATTLE page's UNDO loads one back: the battle at that turn's menu again. A turn starts when the action
 * menu opens after the battle ran (BUSY / NONE in between); moving between the battle's menus is the same turn, and so is
 * a RUN a trainer's battle refuses. The battle has to be out of its menus UNDO_SETTLE frames for a turn to have gone by:
 * read every frame, a menu's own way to the next (FIGHT's move list) passes through BUSY for a moment, which the app's
 * slower poll doesn't see. The ring empties when the battle ends, when any other state loads (the host's own
 * slots, a rewind step: they come through retro_unserialize), or when the game changes. Its own load keeps the ring and
 * the save (retro_unserialize never writes a state's save back). GBA games only, as in the app. */
#define UNDO_RING 3
#define UNDO_SETTLE 90
static void *undoRing[UNDO_RING];
static size_t undoRingSize;
static int undoHead = -1, undoDepth, undoLastState, undoCursor = -1, undoBusy;
static bool undoAtNewest, undoPending, undoLoading, undoOwnLoad, undoRefusedRun;
static int undoBeforeHead, undoBeforeDepth;
static bool undoBeforeNewest;
static bool undo_menu(int st) {
  return st == PD_BATTLE_ACTION || st == PD_BATTLE_MOVE || st == PD_BATTLE_TARGET || st == PD_BATTLE_PARTY_OPEN ||
         st == PD_BATTLE_BAG_OPEN;
}
static void undo_update(void) { ui.undoTurns = undoAtNewest ? undoDepth - 1 : undoDepth; }
static void undo_clear(void) {
  undoHead = -1;
  undoDepth = 0;
  undoAtNewest = undoPending = undoLoading = undoOwnLoad = undoRefusedRun = false;
  undoCursor = -1;
  undoBusy = UNDO_SETTLE; // the battle's first menu is a new turn
  undo_update();
}
static void undo_free(void) {
  for (int i = 0; i < UNDO_RING; i++) {
    free(undoRing[i]);
    undoRing[i] = NULL;
  }
  undoRingSize = 0;
  undo_clear();
  undoLastState = PD_BATTLE_NONE;
}
/* Each frame, after the snapshot: follows the battle's menus and writes a new turn's state. */
static void undo_tick(void) {
  const int st = snap.valid && snap.inBattle ? (int)snap.battleState : PD_BATTLE_NONE;
  const bool allowed = settings.undoTurn && host.undoTurnSupported && !nuzOn && !snap.isDouble && !rewinding;
  if (!allowed || st == PD_BATTLE_NONE) {
    if (undoDepth || undoPending || ui.undoTurns) undo_clear();
    undoLastState = st;
    return;
  }
  if (st == PD_BATTLE_ACTION && game.cfg && game.cfg->actionCursor) {
    uint8_t cell = 0xFF;
    if (pd_lr_read_memory(core, game.cfg->actionCursor, &cell, 1) && cell < 4) undoCursor = cell;
  }
  if (st == PD_BATTLE_ACTION && undoLoading) {
    undoLoading = false; // the loaded turn's menu: that state is the newest already
    undoAtNewest = true;
  } else if (st == PD_BATTLE_ACTION && !undo_menu(undoLastState)) {
    // A new turn's menu once the battle ran; a moment's BUSY between two menus, or a refused RUN ("No! There's no
    // running from a trainer battle!"), comes back to the same turn's.
    if (undoBusy >= UNDO_SETTLE && !undoRefusedRun) undoPending = true;
    undoRefusedRun = false;
  } else if (!undo_menu(st)) {
    if (undo_menu(undoLastState)) {
      undoBusy = 0;
      if (undoLastState == PD_BATTLE_ACTION && snap.isTrainer && undoCursor == 3) undoRefusedRun = true;
    }
    if (++undoBusy == UNDO_SETTLE && !undoRefusedRun) undoAtNewest = false; // the turn is being played
  } else {
    undoRefusedRun = false;
  }
  undoLastState = st;
  if (undoPending) {
    undoPending = false;
    const size_t n = retro_serialize_size();
    if (n && n != undoRingSize) {
      for (int i = 0; i < UNDO_RING; i++) {
        free(undoRing[i]);
        undoRing[i] = NULL;
      }
      undoRingSize = n;
      undoHead = -1;
      undoDepth = 0;
    }
    const int slot = (undoHead + 1) % UNDO_RING;
    if (n && !undoRing[slot]) undoRing[slot] = malloc(n);
    if (n && undoRing[slot] && retro_serialize(undoRing[slot], n)) {
      undoHead = slot;
      if (undoDepth < UNDO_RING) undoDepth++;
      undoAtNewest = true;
    }
  }
  undo_update();
}
/* UNDO pressed: the newest turn's start, or the one before while the game already sits at the newest's menu. */
static bool undo_turn(void) {
  if (ui.undoTurns <= 0 || undoHead < 0 || !undoRingSize) return false;
  undoBeforeHead = undoHead;
  undoBeforeDepth = undoDepth;
  undoBeforeNewest = undoAtNewest;
  if (undoAtNewest) {
    undoHead = (undoHead + UNDO_RING - 1) % UNDO_RING;
    undoDepth--;
  }
  undoAtNewest = undoLoading = undoOwnLoad = true;
  undoPending = false;
  // A load like any other: UNDO LOAD takes it back (state_load's copy).
  char undo[2220];
  if (state_undo_path("undoload", undo, sizeof undo) && state_save_path(undo))
    stateUndoLoad = true;
  bool ok = undoRing[undoHead] && retro_unserialize(undoRing[undoHead], undoRingSize);
  undoOwnLoad = false;
  if (!ok) { // the ring as it was: the game is still where it was
    undoHead = undoBeforeHead;
    undoDepth = undoBeforeDepth;
    undoAtNewest = undoBeforeNewest;
    undoLoading = false;
  }
  undo_update();
  return ok;
}

/* ---- LAST BALL (the app's GameLastBall / BattleInputController.throwBall): the BATTLE page's ball button throws the
 * ball thrown last (else the bag's first) without the bag. BAG is picked as a tap on it would; then, each frame, the
 * player's controller is caught at OpenBagAndChooseItem before the bag opens: the ball out of the bag (RemoveBagItem, as
 * the bag's own throw does), into gSpecialVar_ItemId, the controller on CompleteWhenChoseItem and the fade turned round
 * (BeginNormalPaletteFade(all, 0, 0, 0)). The game throws it. Whatever can't be done, the bag just opens, as BAG would.
 * The last ball is kept per game (lastball-<sha1>), learned from a ball count dropping in a battle. GBA games, agbcc's
 * shape (pd_qol_ball_find): FireRed / LeafGreen / Emerald / Ruby / Sapphire and the hacks on their code. */
static int ballLast, ballThrowItem, ballThrowFrames = -1;
static struct pd_item ballPrev[PD_POCKET_SLOTS];
static int ballPrevCount = -1;
static int ballBoxRoom = -1; // a full party's battle: whether a box has a free slot (-1 not read yet this battle)
static char ballPath[1100];
static void ball_setup(void) {
  ballLast = 0;
  ballThrowFrames = -1;
  ballPrevCount = -1;
  ballPath[0] = 0;
  if (!ballOk || !*pdDir || !game.sha1[0]) return;
  snprintf(ballPath, sizeof ballPath, "%s/lastball-%s", pdDir, game.sha1);
  FILE *f = fopen(ballPath, "r");
  if (f) {
    if (fscanf(f, "%d", &ballLast) != 1) ballLast = 0;
    fclose(f);
  }
}
/* The ball the button throws now (0 = no button): a wild battle with one foe and room in the party, a ball in the bag. */
static int ball_pick(int *count) {
  *count = 0;
  if (!ballOk || !settings.lastBall || !snap.valid || !snap.inBattle || snap.isTrainer || snap.isDouble ||
      !snap.bagOk)
    return 0;
  if (snap.partyCount >= PD_PARTY_SIZE) { // the catch goes to the PC: only with a box that has room (the app's canThrow)
    if (ballBoxRoom < 0) {
      static struct pd_boxes pc;
      ballBoxRoom = 0;
      if (boxesOk) {
        pd_boxes_read(&pc, &game, pd_lr_read_memory, core, 0);
        for (int b = 0; pc.ok && b < pc.boxCount && !ballBoxRoom; b++)
          if (pc.count[b] < PD_BOX_SLOTS) ballBoxRoom = 1;
      }
    }
    if (!ballBoxRoom) return 0;
  }
  const struct pd_pocket_items *balls = &snap.bag[PD_POCKET_BALLS];
  int first = -1;
  for (int i = 0; i < balls->count && i < PD_POCKET_SLOTS; i++) {
    if (!balls->items[i].quantity) continue;
    if (first < 0) first = i;
    if (balls->items[i].id == ballLast) {
      *count = balls->items[i].quantity;
      return ballLast;
    }
  }
  if (first < 0) return 0;
  *count = balls->items[first].quantity;
  return balls->items[first].id;
}
/* Each frame: the button's ball for the BATTLE page, the last ball learned, and a throw on its way. */
static void ball_tick(void) {
  if (!snap.valid || !snap.inBattle) ballBoxRoom = -1; // read again in the next battle
  ui.lastBallItem = ball_pick(&ui.lastBallCount);
  if (ballOk && snap.valid && snap.bagOk) {
    const struct pd_pocket_items *balls = &snap.bag[PD_POCKET_BALLS];
    if (snap.inBattle && ballPrevCount >= 0) { // a ball whose count dropped since the last read was thrown
      for (int i = 0; i < ballPrevCount; i++) {
        int now = 0;
        for (int j = 0; j < balls->count && j < PD_POCKET_SLOTS; j++)
          if (balls->items[j].id == ballPrev[i].id) now = balls->items[j].quantity;
        if (now < ballPrev[i].quantity && ballPrev[i].id != ballLast) {
          ballLast = ballPrev[i].id;
          FILE *f = ballPath[0] ? fopen(ballPath, "w") : NULL;
          if (f) {
            fprintf(f, "%d\n", ballLast);
            fclose(f);
          }
          break;
        }
      }
    }
    ballPrevCount = balls->count < PD_POCKET_SLOTS ? balls->count : PD_POCKET_SLOTS;
    memcpy(ballPrev, balls->items, sizeof ballPrev[0] * (size_t)ballPrevCount);
  }
  if (ballThrowFrames < 0) return;
  if (++ballThrowFrames > 180) { // the app's THROW_TIMEOUT_FRAMES: the bag opens, as BAG would
    ballThrowFrames = -1;
    return;
  }
  uint8_t raw[16];
  if (!pd_lr_read_memory(core, ballFns.controllerFuncs, raw, sizeof raw)) return;
  int battler = -1;
  for (int i = 0; i < 4 && battler < 0; i++) {
    uint32_t w = (uint32_t)raw[4 * i] | raw[4 * i + 1] << 8 | raw[4 * i + 2] << 16 | (uint32_t)raw[4 * i + 3] << 24;
    if (w == (ballFns.openBag | 1u)) battler = i;
  }
  if (battler < 0 || !pk_call_safe(core)) return; // not there yet, or mid-interrupt: the next frame
  ballThrowFrames = -1;
  bool ok = true;
  if (game_call(game.cfg->fieldRemoveBag, (uint32_t)ballThrowItem, 1, 0, 0, &ok) != 1 || !ok)
    return; // RemoveBagItem said no: the bag opens
  uint8_t fade = 0;
  pd_lr_read_memory(core, ballFns.paletteFade + (uint32_t)ballFns.paletteActiveOff, &fade, 1);
  const uint8_t id[2] = {(uint8_t)ballThrowItem, (uint8_t)(ballThrowItem >> 8)};
  const uint32_t cwci = ballFns.completeWhenChose | 1u;
  const uint8_t fn[4] = {(uint8_t)cwci, (uint8_t)(cwci >> 8), (uint8_t)(cwci >> 16), (uint8_t)(cwci >> 24)};
  const uint8_t still = fade & (uint8_t)~ballFns.paletteActiveMask;
  if (pd_lr_write_memory(core, ballFns.itemIdVar, id, 2) &&
      pd_lr_write_memory(core, ballFns.controllerFuncs + 4u * (uint32_t)battler, fn, 4) &&
      pd_lr_write_memory(core, ballFns.paletteFade + (uint32_t)ballFns.paletteActiveOff, &still, 1))
    // A fade from 0 to 0: the palettes as they were before BAG's fade began.
    game_call(ballFns.beginNormalPaletteFade, 0xFFFFFFFFu, 0, 0, 0, &ok);
}
/* The button pressed: BAG picked, the throw watched for from the next frame. */
static void ball_throw(void) {
  int count;
  const int item = ball_pick(&count);
  if (!item || !battleInputOn || pd_binput_busy(&gameInput)) return;
  pd_binput_action(&gameInput, PD_ACT_BAG);
  ballThrowItem = item;
  ballThrowFrames = 0;
}

/* ---- BOSS RETRY (the app's GameBattleRetry): a trainer battle's start kept as a state in memory; a battle that ends with
 * every Pokémon of the party fainted opens the companion on TRY THAT BATTLE AGAIN?, and RETRY loads that start back (a
 * load like any other: UNDO LOAD takes it back). Any other load (a slot, a rewind step) drops the battle's start; UNDO
 * TURN's own keeps it, since that load stays inside the battle. GBA games only, as in the app. */
static void *bossState;
static size_t bossStateSize;
static bool bossTried, bossArmed, bossLost, bossAsking, bossOwnLoad;
static void boss_clear(void) { bossTried = bossArmed = bossLost = false; }
static void boss_free(void) {
  free(bossState);
  bossState = NULL;
  bossStateSize = 0;
  boss_clear();
  bossAsking = false;
}
/* Each frame, after the snapshot (refreshed every half second with the companion closed: the party stays fainted long
 * after the battle, so a loss is never missed). */
static void boss_tick(void) {
  if (!settings.bossRetry || !host.bossRetrySupported) {
    boss_clear();
    bossAsking = false;
    return;
  }
  if (!snap.valid) return;
  if (!snap.inBattle) {
    if (bossArmed && bossLost) { // the battle lost: ask, over the game (paused while the companion is up)
      bossAsking = true;
      companion = true;
      quickOpen = false;
      ui.overlay = PD_OVERLAY_CONFIRM_RETRY;
    }
    boss_clear();
    return;
  }
  if (snap.partyCount > 0) {
    bool down = true;
    for (int i = 0; i < snap.partyCount; i++)
      if (!snap.party[i].egg && snap.party[i].hp > 0) down = false;
    if (down) bossLost = true;
  }
  if (bossTried || !snap.isTrainer) return;
  bossTried = true;
  const size_t n = retro_serialize_size();
  if (!n) return;
  if (n != bossStateSize) {
    free(bossState);
    bossState = malloc(n);
    bossStateSize = bossState ? n : 0;
  }
  bossAsking = false; // a new battle's start replaces the one asked about
  bossArmed = bossState && retro_serialize(bossState, n);
}
static bool boss_retry(void) {
  if (!bossAsking || !bossState || !bossStateSize) return false;
  bossAsking = false;
  char undo[2220];
  if (state_undo_path("undoload", undo, sizeof undo) && state_save_path(undo))
    stateUndoLoad = true;
  bossOwnLoad = true;
  const bool ok = retro_unserialize(bossState, bossStateSize);
  bossOwnLoad = false;
  return ok;
}

#ifdef PD_ARMGBA
/* armGBA's state is the whole console, the cartridge's save memory with it, and its unserialize puts that back ("A loaded
 * state has every console's save as it was"): whoever writes the save file afterwards would take the player's in-game save
 * back to the state's. The save stays the cartridge's here, as in the mGBA core (states load with SAVESTATE_RTC only) and
 * the DS core (load_state_keeping_save): a state load or a rewind step never touches it. LINK PLAY has two to four consoles
 * here, their saves written by armGBA itself and SAVE_RAM empty, so it's each console's own save memory that is kept, all of
 * it: its size reads differently in a state from before the game showed its save type. Put back after a load that failed
 * too: a linked one may have loaded player 1 before it stopped at player 2.
 * Not a linked netplay rollback: every device must run the host's machine, saves included, and armGBA keeps the player's own
 * apart until the session ends (saves.c). */
static bool unserialize_keeping_saves(const void *d, size_t n) {
  static uint8_t *keep; // MAX_PLAYERS saves, made at the first load and kept: a rewind loads a state every step
  const size_t one = sizeof gbas[0]->savedata.storage;
  if (gbaTogether && checkNetplay())
    return mgba_retro_unserialize(d, n);
  if (!keep && !(keep = malloc(MAX_PLAYERS * one)))
    return false; // no load rather than one that takes the saves back
  for (int i = 0; i < MAX_PLAYERS; i++)
    if (gbas[i])
      memcpy(keep + i * one, gbas[i]->savedata.storage, one);
  const bool ok = mgba_retro_unserialize(d, n);
  if (ok && haveGame && !gbaTogether && gbas[0]) // before the save goes back: it's told from the state's own
    pd_save_note_refresh(game.cfg, gbas[0]->iwram, gbas[0]->savedata.storage, keep, one);
  for (int i = 0; i < MAX_PLAYERS; i++)
    if (gbas[i])
      memcpy(gbas[i]->savedata.storage, keep + i * one, one);
  return ok;
}
#endif

RETRO_API bool retro_unserialize(const void *d, size_t n) {
#ifndef PD_ARMGBA
  if (gbFollow)
    pk_gb_follow_lost(); // FOLLOWER: the game jumped, the path starts again with the next step
#endif
  pd_shiny_roller_forget(&shinyRoller); // SHINY ODDS' gifts watch: the party may be another one now
  if (!rewinding)
    lookSettlePending = true; // PLAYER LOOK: the state's palettes may be another look's
  // SHINY HUNT: a shiny on screen holds LOAD STATE a moment (its battle, a few seconds after it showed); not a rewind step
  // or UNDO TURN's own load.
  if (haveGame && !undoOwnLoad && !rewinding && pd_hunt_load_held(wall_ms())) {
    notice("A shiny is out: LOAD STATE waits a moment");
    return false;
  }
#ifdef PD_ARMGBA
  bool r = unserialize_keeping_saves(d, n);
#else
  bool r = mgba_retro_unserialize(d, n);
#endif
  if (r && haveGame)
    layer_jump();
  if (r)
    memset(&uncaught, 0, sizeof uncaught); // what the memory holds from before the jump isn't known
  if (r && !undoOwnLoad) // UNDO TURN: any other load leaves the ring's turns in a timeline that's gone
    undo_clear();
  if (r && !undoOwnLoad) { // BOSS RETRY: its own load comes back to the battle's start, which it captures again
    boss_clear();
    if (!bossOwnLoad) bossAsking = false;
  }
  if (r && !undoOwnLoad && !rewinding) // SHINY HUNT: another moment, a RESETS hunt's next try
    pd_hunt_state_loaded();
  return r;
}

RETRO_API void retro_reset(void) {
  // SHINY HUNT: a shiny on screen holds RESTART a moment (a slip can't throw it away); else it's a RESETS hunt's try.
  if (haveGame && pd_hunt_load_held(wall_ms())) {
    notice("A shiny is out: RESTART waits a moment");
    return;
  }
  if (haveGame) pd_hunt_state_loaded();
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
  // Before the core goes: the ROMs' scan reads the game's ROM, and the looks' blocks and sprites go back through the core
  // (after it, mGBA's core was already freed: a crash on closing a game in a look).
  follower_stop();
  ride_stop();
  *gameSettingsPath = *gameSettingsKeys = 0; // the next game's own settings, or none
  host.perGameSettings = host.settingsThisGame = false;
  if (game.picked && game.cfg != game.picked->cfg)
    game.cfg = NULL; // a config moved onto the ROM (pd_be_moved) goes with pickText
  if (game.cfg == xautoCfg)
    game.cfg = NULL;
  pd_xauto_free(xautoCfg); // an expansion game's own config, read from it
  xautoCfg = NULL;
  kit_drop();
  pd_be_text_free(pickText); // BEST EFFORT's names for the ROM going away
  pickText = NULL;
  pickCount = 0;
  pk_flight_configure(NULL, 0);
  pd_flight_area_end();
  pk_flight_set_area(NULL, 0);
  freeFlight = takeOff = flightFrame = false;
  steady_stop(); // the recorder's session goes with the game
  gbMusic = NULL;
  pk_wide_configure(0);
  WIDE_CHECK_REPORT();
  CALL_TEST_REPORT();
  wideSupported = wideReady = false;
  quickOpen = flyList = repelList = saveList = false;
  if (core)
    cheats_clear();
  gb_options_end();
  hasCheatFile = cheatsWereOn = false;
  host.hasCheats = false;
  host.builtInCheats = host.builtInOn = builtIn = 0;
  host.uncaughtAlertSupported = false;
  companionClosing = false;
  PD_BE_BEFORE_UNLOAD();
  if (hudHost && realEnv) { // the picture goes with hudPixels
    struct pd_hud off;
    memset(&off, 0, sizeof off);
    realEnv(PD_ENV_SET_HUD, &off);
    hudHost = false;
  }
  if (realEnv) {
    struct pd_status_bar off;
    memset(&off, 0, sizeof off);
    realEnv(PD_ENV_SET_STATUS_BAR, &off);
  }
  gb_sound_stop();
  mgba_retro_unload_game();
  free(cvs);
  free(webPixels);
  webPixels = NULL;
  webW = webH = 0;
  webWasDown = false;
  if (dualOn && realEnv) {
    struct pd_second_screen off;
    memset(&off, 0, sizeof off);
    realEnv(PD_ENV_SET_SECOND_SCREEN, &off);
  }
  free(dualPixels);
  dualPixels = NULL;
  dualW = dualH = 0;
  dualOn = dualWasDown = dualBattleWas = false;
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
  statusHost = false;
  free(compPx);
  free(compInner);
  compPx = compInner = NULL;
  compCap = 0;
  pd_look_lend_end(&lookLent);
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
  wingsCloseArmed = healArmed = 0;
  hudPixels = NULL;
  nuzSupported = nuzOn = false;
  nuzPath[0] = 0;
  host.nuzlockeSupported = host.nuzlockeOn = false;
  host.nuzRun = NULL;
  host.achievements = NULL;
  achievementData.available = 0;
  tradeEvoOk = false;
  hatch.counter = 0;
  host.tradeEvoSupported = false;
  host.quickHatchSupported = false;
  host.undoTurnSupported = false;
  undo_free();
  host.bossRetrySupported = false;
  boss_free();
  host.levelCapSupported = false;
  host.levelCapLevel = levelCapNow = 0;
  levelCapOk = false;
  host.lastBallSupported = ballOk = false;
  host.shinyOddsSupported = shinyOk = shinyRaised = catchIn = false;
  host.alwaysCatchSupported = host.easyFishingSupported = false;
  ui.lastBallItem = 0;
  ballThrowFrames = -1;
  wild_pin_reset();
  host.wildPinSupported = false;
  host.dayNightSupported = false;
  day_night_reset();
  follower_stop();
  ride_stop();
  spoil_save();
  pd_spoil_reset();
  spoilPath[0] = 0;
  host.spoilersSupported = false;
  hunt_save();
  pd_hunts_reset();
  huntPath[0] = 0;
  host.huntSupported = false;
  memset(host.evolveTo, 0, sizeof(host.evolveTo));
  haveGame = linkOnly = false;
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
    ui.bagPocket = id == HUD_BALLS ? pd_ui_bag_tab_of(&game, &snap, PD_POCKET_BALLS) : 0; // the balls: their own pocket
    ui.bagSelected = -1;
    ui.bagDetails = false;
    ui.bagScroll = 0;
  } else if (id == HUD_WILD) {
    ui.tab = PD_TAB_GUIDE;
    ui.guidePage = 0;
    pd_ui_guide_reset(&ui);
  } else if (id == HUD_HUNT) {
    // HuntCount's tap: one more on a BY HAND hunt (its step), else the HUNT tab.
    struct pd_hunt *h = pd_hunt_active();
    if (h && h->method == PD_HUNT_BY_HAND) {
      pd_hunt_add(h->step > 0 ? h->step : 1);
      hunt_save();
      return;
    }
    ui.tab = PD_TAB_HUNT;
  } else if (id == HUD_HEAL) {
    if (healArmed > 0) {
      healArmed = 0;
      job = JOB_HEAL; // the nurse's script, between two frames, as the quick menu's
      jobFrames = 0;
    } else {
      healArmed = 180; // three seconds for the press that says yes
      notice("Press HEAL again to heal");
    }
    return;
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
static int hudPtrX, hudPtrY, hudPtrX0, hudPtrY0; // the same on the HUD's own place (PD_ENV_GET_HUD_POINTER)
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
  const int roomH = panel_room_h();
  const long fit = (long)panelW * 1024 / CW < (long)roomH * 1024 / CH ? (long)panelW * 1024 / CW : (long)roomH * 1024 / CH;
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
  struct pd_hud_pointer at;
  if (hudNativeOn && realEnv && realEnv(PD_ENV_GET_HUD_POINTER, &at)) {
    hudPtrX = (int)((at.x + 0x7fff) * (long)CW / 0xfffe);
    hudPtrY = (int)((at.y + 0x7fff) * (long)CH / 0xfffe);
    hudPtrX = hudPtrX < 0 ? 0 : hudPtrX >= CW ? CW - 1 : hudPtrX;
    hudPtrY = hudPtrY < 0 ? 0 : hudPtrY >= CH ? CH - 1 : hudPtrY;
  } else {
    hudPtrX = touchX;
    hudPtrY = touchY;
  }
  if (!touchWas) {
    touchX0 = touchX;
    touchY0 = touchY;
    hudPtrX0 = hudPtrX;
    hudPtrY0 = hudPtrY;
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
                         : (fieldFlags & PK_FIELD_KNOWN) && !(fieldFlags & (PK_FIELD_LOCKED | PK_FIELD_BATTLE | PK_FIELD_WINDOW)) &&
                               (!wideSupported || pk_wide_scene() == PK_WIDE_SCENE_FIELD) && flyStage == 0;
  // WINDOW: a START menu that leaves the controls free (Recharged Yellow's) is a menu too: the HUD sat over its rows on a
  // 4:3 screen (GitLab #11, a TrimUI Brick).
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

static void dual_ui_touch(const struct pd_dual_screen *dual) {
  if (dualW <= 0 || dualH <= 0)
    return;
  const int x = dual->ptr_x * dualW / 65535;
  const int y = dual->ptr_y * dualH / 65535;
  if (dual->ptr_down && (dual->ptr_inside || dualWasDown)) {
    pd_ui_touch(&ui, x, y, true);
    dualWasDown = true;
  } else if (!dual->ptr_down && dualWasDown) {
    pd_ui_touch(&ui, x, y, false);
    dualWasDown = false;
  }
  if (dual->ptr_wheel && dual->ptr_inside)
    pd_ui_wheel(&ui, x, y, dual->ptr_wheel);
}

static void draw_dual_companion(const struct pd_dual_screen *dual, bool ff, bool webOn) {
  if (!realEnv)
    return;
  int wantW = 320, wantH = 240;
  pd_second_canvas(dual->screen_w, dual->screen_h, CANVAS_MAX_W, CANVAS_MAX_H, &wantW, &wantH);
  bool resized = false;
  if (!dualPixels || dualW != wantW || dualH != wantH) {
    free(dualPixels);
    dualW = wantW;
    dualH = wantH;
    dualPixels = malloc((size_t)dualW * (size_t)dualH * sizeof *dualPixels);
    resized = true;
  }
  if (!dualPixels)
    return;
  const bool activeInput = companion || dual->ptr_down || dualWasDown || dual->ptr_wheel != 0 || resized || frames <= 2;
  const bool drawNow = activeInput ? (!settings.lightCompanion || !(frames & 1) || resized)
                                   : ff ? (frames % 8 == 0) : settings.lightCompanion ? (frames % 12 == 0) : !(frames & 1);
  if (!drawNow) {
    struct pd_second_screen sec = {NULL, dualW, dualH, 1, PD_SECOND_COMPANION, companion ? 1 : 0, 0, 0};
    realEnv(PD_ENV_SET_SECOND_SCREEN, &sec);
    return;
  }
  const struct pd_canvas savedCanvas = canvas;
  pd_canvas_init(&canvas, dualW, dualH, dualPixels);
  memset(dualPixels, 0, (size_t)dualW * (size_t)dualH * sizeof *dualPixels);
  pd_ui_update(&ui, &snap);
  const bool statesOpen = ui.tab == PD_TAB_STATES || ui.overlay == PD_OVERLAY_CONFIRM_SAVE ||
                          ui.overlay == PD_OVERLAY_CONFIRM_LOAD;
  if (host.hasStates && statesOpen && (!stateTabWas || frames % 30 == 0))
    state_refresh();
  stateTabWas = statesOpen;
  ui.focusId = companion ? focusId : -1;
  host.ffOn = ffShown;
  host.hasState = false;
  host.flightReady = freeFlight && fly_flyer(&snap) >= 0;
  host.flying = freeFlight && pk_flight_state() != PK_FLIGHT_IDLE;
  const bool gen2 = game.cfg && game.cfg->gb && game.cfg->gb->gen == 2;
  const struct pd_glyph *glyphs = NULL;
  int glyphCount = 0;
  if (gen2) {
    pd_font_get(&glyphs, &glyphCount);
    pd_font_set(NULL, 0);
  }
  pd_font_size_set(!settings.fontPixel);
  pd_ui_draw(&ui, &canvas, &game, &snap, &host);
  pd_font_size_set(0);
  if (gen2)
    pd_font_set(glyphs, glyphCount);
  map_cursor_sync(&ui, &game, &snap);
  if (companion && (ui.tab != PD_TAB_GUIDE || (ui.overlay != PD_OVERLAY_NONE && ui.overlay != PD_OVERLAY_GUIDE_NOTICE))) {
    const int focus = focus_after_draw(&ui, focus_resolve(&ui));
    if (ui.overlay != PD_OVERLAY_NONE ||
        (ui.tab != PD_TAB_SETTINGS && (ui.tab != PD_TAB_PARTY || ui.summarySlot < 0) &&
         !(ui.tab == PD_TAB_BAG && ui.bagTabs)))
      focus_draw(&ui, focus);
  }
  canvas = savedCanvas;
  struct pd_second_screen sec = {dualPixels, dualW, dualH, 1, PD_SECOND_COMPANION, companion ? 1 : 0, 0, 0};
  realEnv(PD_ENV_SET_SECOND_SCREEN, &sec);
  if (webOn) {
    struct pd_companion_panel panel = {dualPixels, dualW, dualH};
    realEnv(PD_ENV_SET_COMPANION_PANEL, &panel);
  }
}

/* The companion's FF / SPEED and SOUND rows, and REWIND: the SDL hosts own the audio device, the frame loop and the
 * rewind buffer, so tell them what the player set. Never at load: the host's own host.ini values stay its default. */
static void playback_sync(void) {
  if (!playbackHost)
    return;
  // GAME SPEED goes too, as the host keeps it: sent as 0, it put the DS core's GAME SPEED back to 1x.
  struct pd_playback p = {settings.gameVolume, settings.gameMuted, settings.ffSpeed, settings.rewind, settings.gameSpeed};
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
    if (h.gameSpeed >= 0 && h.gameSpeed < PD_GAME_SPEED_COUNT) settings.gameSpeed = h.gameSpeed;
    last = h;
  }
}

/* SCENE SPEEDS (PlaybackPolicy.scene in the app, keep in sync): the scene the game is in, and the speed its row picks
 * while FF is off, handed to the host (which paces the frames). MENU: the party / bag in a battle, a menu screen (EXPAND's
 * read); BATTLE; TEXT: a text box on the locked field; SURF / BIKE: the game's own player state, controls free. */
static int sceneSent = -2;
static void scene_speed_tick(void) {
  if (!host.hasSceneSpeeds)
    return;
  int scene = -1;
  const bool battling = snap.inBattle || (fieldFlags & PK_FIELD_BATTLE);
  if (fieldKnown && (fieldFlags & (PK_FIELD_LOCKED | PK_FIELD_AVATAR)) == PK_FIELD_AVATAR)
    sceneFieldSeen = true;
  // A menu screen only once the field has been seen: the title and the intro aren't menus (the app's menu watch
  // knows none before it has learned the field's callback either).
  if (snap.battleState == PD_BATTLE_PARTY_OPEN || snap.battleState == PD_BATTLE_BAG_OPEN ||
      (sceneFieldSeen && wideSupported && PD_BE_IS_GBA() && pk_wide_in_menu()))
    scene = PD_SCENE_MENU;
  else if (snap.battleState != PD_BATTLE_NONE || battling)
    scene = PD_SCENE_BATTLE;
  else if (fieldKnown && (fieldFlags & PK_FIELD_TEXT))
    scene = PD_SCENE_TEXT;
  else if (fieldKnown && (fieldFlags & (PK_FIELD_LOCKED | PK_FIELD_AVATAR)) == PK_FIELD_AVATAR && (fieldFlags & PK_FIELD_SURF))
    scene = PD_SCENE_SURF;
  else if (fieldKnown && (fieldFlags & (PK_FIELD_LOCKED | PK_FIELD_AVATAR)) == PK_FIELD_AVATAR && (fieldFlags & PK_FIELD_BIKE))
    scene = PD_SCENE_BIKE;
  // SAME (0) = GAME SPEED's; 1x .. 4x are PD_GAME_SPEEDS' first five.
  const int pick = scene >= 0 ? settings.sceneSpeed[scene] : 0;
  const int speed = pick > 0 && pick < PD_SCENE_SPEED_COUNT ? pick - 1 : -1;
  if (speed == sceneSent)
    return;
  sceneSent = speed;
  realEnv(PD_ENV_SET_SCENE_SPEED, &sceneSent);
}

RETRO_API void retro_run(void) {
  if (!haveGame) {
    mgba_retro_run();
    gb_sound_frame();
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
  struct pd_dual_screen dual;
  memset(&dual, 0, sizeof dual);
  dual.set_single = dual.set_swap = -1;
  const bool wasDualOn = dualOn;
  dualOn = realEnv && realEnv(PD_ENV_DUAL_SCREEN, &dual) && dual.enabled;
  hudState.noCompanion = dualOn;
  if (dualOn) {
    int dw = 320, dh = 240;
    pd_second_canvas(dual.screen_w, dual.screen_h, CANVAS_MAX_W, CANVAS_MAX_H, &dw, &dh);
    if (!dualW || !dualH)
      dualW = dw, dualH = dh;
  } else if (wasDualOn && dualWasDown) {
    pd_ui_touch(&ui, 0, 0, false);
    dualWasDown = false;
  }
  canvas_update(true);   // the companion's ASPECT / ZOOM may have changed: resize only when it does
  struct pd_web_companion web;
  memset(&web, 0, sizeof web);
  const bool webOn = realEnv && realEnv(PD_ENV_WEB_COMPANION, &web) && web.enabled;
  webLive = webOn;
  pd_look_backdrop_use(realEnv, &settings); // MY LOOK's COMPANION BACKGROUND, while one is picked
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
  const bool fieldRunning = polishedActions && gameInput.field.result == PD_FIELD_RUNNING;
  const bool inputRunning = battleInputOn && pd_binput_exclusive(&gameInput);
  if (fieldRunning && down(B)) {
    pd_binput_cancel(&gameInput);
    notice(pd_field_input_message(&gameInput.field));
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
    int i = (flyList || repelList || saveList) ? quick_list_hit(x, y) : quick_hit(x, y);
    if (i >= 0) {
      if (flyList)
        flySel = i;
      else if (repelList)
        repelSel = i;
      else if (saveList)
        saveSel = i;
      else
        quickSel = i;
      pressedKeys |= 1u << A;
    } else
      pressedKeys |= 1u << B;
  } else if (touch_tapped() && !quickOpen && !companion && hudShown && !compDimHeld) { // not the click that closed the window
    int id = hud_hit_at(hudPtrX0, hudPtrY0);
    if (id >= 0 && id == hud_hit_at(hudPtrX, hudPtrY)) {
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
  if (healArmed > 0)
    healArmed--;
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
      quickOpen = flyList = repelList = saveList = hudFocus = false;
      ui.tab = PD_TAB_SETTINGS;
      ui.overlay = PD_OVERLAY_NONE;
      ui.settingsToFront = 3;
      focusId = HIT_SETTING + SETTING_FRONT;
    }
  }
  bool wasCompanion = companion;
  if (down(companionBtn) && !hudFocus) {
    companion = !companion;
    quickOpen = flyList = repelList = saveList = false;
    flyAsk = 0;
    // The frame the companion closes, none of the keys held for it reach the game: a frontend may report the close
    // button as a game button too (armGBA's X is Turbo A), and the game has been paused, so an edge is not expected.
    // Stay paused until the button is let go: a frontend that maps X to A can otherwise make the game read the A.
    if (wasCompanion && !companion)
      companionClosing = true, shortcutBlocked |= held;
    // The frame it opens, no press reaches its page either: a frontend that reports the button as A too pressed the row
    // the cursor was left on (Discord, 1.7.2-beta.6 on an RG34XXSP: SETTINGS opened in FF SPEED's pick-list). A key
    // held through the open gives no new press until it's let go.
    if (!wasCompanion && companion)
      pressedKeys = 0;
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
  if (healOk && settings.healParty) // HEAL THE PARTY: the app's HEAL tile, after PC
    quick[quickN++] = (struct quick_item){QUICK_HEAL, false, false, NULL, 0, 0, NULL};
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
  if (host.wildSupported)
    quick[quickN++] = (struct quick_item){QUICK_WILD, settings.wildOff, false,
        settings.wildOff ? NULL : pcFieldWhy, 0, 0, NULL};
  if (gameSave.ok)
    quick[quickN++] = (struct quick_item){QUICK_SAVE_GAME, false, false, snap.inBattle ? "Not during a battle" : NULL, 0, 0, NULL};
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
  if (quick_key() && !companion && !hudFocus && !game.blocked) {
    quickOpen = !quickOpen;
    flyList = repelList = saveList = false;
    flyAsk = 0;
  } else if (quickOpen && saveList) {
    // SAVE GAME's question: YES highlighted, as in the game.
    if (down(UP) || down(DOWN))
      saveSel ^= 1;
    if (down(B) || (down(A) && saveSel))
      saveList = false;
    else if (down(A)) {
      quickOpen = saveList = false;
      shortcutBlocked |= held; // the A that said YES stays out of the game
      job = JOB_SAVE;
      jobFrames = 0;
    }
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
        if (!pd_binput_field_start(&gameInput, PD_FIELD_FLY, 0, 0))
          notice(pd_field_input_message(&gameInput.field));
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
    } else if (down(A) && !quick[quickSel].why && quick[quickSel].action == QUICK_SAVE_GAME) {
      saveList = true; // the save it has is gone after: asked first
      saveSel = 0;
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
      case QUICK_HEAL:
        job = JOB_HEAL; // the nurse's script, between two frames
        jobFrames = 0;
        break;
      case QUICK_WILD:
        settings.wildOff = !settings.wildOff;
        rom_writes_apply(&wildGate, wildGateCount, settings.wildOff);
        settings_store();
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
    // On dual-screen hosts, the companion lives on the second screen (its touch/wheel is handled by dual_ui_touch);
    // START also returns controller buttons to the game from anywhere, matching Android's dual-screen focus mode.
    if (!dualOn) {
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
    } else if (down(START)) {
      companion = false;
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
      else if (pd_binput_field_start(&gameInput, ui.bagSelected >= 0 ? PD_FIELD_ITEM : PD_FIELD_BAG,
                                    ui.bagItemShown, 0))
        companion = false;
      else
        notice(pd_field_input_message(&gameInput.field));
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
          // A on a move still to come (SPOILERS) shows it; else it jumps between the level-up and TM lists.
          if (down(A) && ui.dexRevealMove) pd_spoil_reveal_move(ui.dexRevealSpecies, ui.dexRevealLevel, ui.dexRevealMove);
          else if (down(A)) ui.dexDetailRow = ui.dexDetailRow < machine ? machine : 0;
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
  // Direct touch / mouse / wheel on the second screen works the companion live without pausing the game.
  if (dualOn)
    dual_ui_touch(&dual);
  // The web page and dual-screen companion keep the PC's screen on the game: a tap there queues the same actions
  // (the PC's WITHDRAW / SWAP / DEPOSIT, a state save, FLY), and they have to run whether or not companion focus is on.
  if (companion || webOn || dualOn) {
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
          pd_binput_field_start(&gameInput, PD_FIELD_HEAL, ui.itemId, ui.itemSlot))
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
    case PD_ACTION_LAST_BALL:
      ball_throw(); // the companion closes as the pick starts, as for BAG
      break;
    case PD_ACTION_GAME_PICK:
      pick_apply(ui.gamePick);
      break;
    case PD_ACTION_GAME_KEEP:
      if (game.picked)
        pick_hold();
      break;
    case PD_ACTION_BOSS_RETRY:
      if (boss_retry()) companion = false;
      else notice("State load failed");
      break;
    case PD_ACTION_NUZLOCKE_TOGGLE:
      if (nuzSupported) {
        nuzOn = !nuzOn;
        host.nuzlockeOn = nuzOn;
        nuz_save();
      }
      break;
    case PD_ACTION_BUILTIN_CHEAT:
      builtin_flip(ui.actionSlot);
      break;
    case PD_ACTION_NUZLOCKE_EDIT:
      nuz_edit();
      break;
    case PD_ACTION_TRADE_EVOLVE:
      trade_evolve();
      break;
    case PD_ACTION_QUICK_HATCH:
      quick_hatch();
      break;
    case PD_ACTION_WILD_PIN:
      if (!ui.wildPinBlocked) wild_pin_set(ui.pinAskSpecies, ui.pinAskMethod);
      break;
    case PD_ACTION_UNDO_TURN:
      undo_turn(); // the battle back at that turn's menu, no notice (as the app)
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
    case PD_ACTION_LEAVE_GAME:
      // CLOSE GAME: the host's QUIT, as WINGS' own button.
      if (realEnv) realEnv(RETRO_ENVIRONMENT_SHUTDOWN, NULL);
      break;
    case PD_ACTION_RESTART_GAME: {
      const bool held = pd_hunt_load_held(wall_ms()); // a shiny is out: retro_reset says so and stays
      retro_reset();
      if (!held) {
        companion = false;
        if (realEnv) realEnv(PD_ENV_RESTARTED, NULL);
      }
      break;
    }
    case PD_ACTION_BLOCKED_LINK:
      if (game.blocked && game.blocked->url) open_link(game.blocked->url);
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
    case PD_ACTION_SETTINGS_SCOPE:
      // SETTINGS FOR flipped: kept in the game's file; nothing else changes.
      host.settingsThisGame = !host.settingsThisGame;
      pd_settings_set_game_this(gameSettingsPath, host.settingsThisGame);
      ui.settingsScroll = 0;
      break;
    case PD_ACTION_SETTINGS_RESET_GAME:
    case PD_ACTION_SETTINGS_CHANGED:
      if (uiAction == PD_ACTION_SETTINGS_RESET_GAME) {
        // RESET THIS GAME: the game's own values gone, every game's read back in their place.
        pd_settings_reset_game(gameSettingsPath);
        pd_settings_load_game(&settings, settingsPath, gameSettingsPath);
      }
      app_prefs_push();
      settings_store();
      pd_look_apply(&game, &settings); // DARK MODE, or every setting after RESET SETTINGS
      wingsDirty = true;
      rom_options_apply();             // REUSABLE TMS / INSTANT TEXT, on or off
      pd_flight_area_resend(); // FLIGHT AREA may have flipped
      game_clock_changed();    // GAME CLOCK: this game's, kept beside it
      pk_wide_menu_bars(!settings.expandMenus);
      // SIDE BARS: MY PICTURES picked reads the look folder again (pictures put there since the game started).
      static int sideBarsWas = -1;
      if (settings.sideBars == SIDE_BARS_PICTURES && sideBarsWas != SIDE_BARS_PICTURES)
        side_bars_load(*pdDir ? pdDir : ".");
      sideBarsWas = settings.sideBars;
      sideBarPictures = settings.sideBars == SIDE_BARS_PICTURES;
      side_bars_send();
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
  double got_rate = 0; // the frontend's frames a second (fps x FF's speed), for STEADY's real-speed sound
  if (realEnv) {
    struct retro_throttle_state th = {0, 0.0f};
    bool got = realEnv(RETRO_ENVIRONMENT_GET_THROTTLE_STATE, &th);
    if (got) {
      ff = th.mode == RETRO_THROTTLE_FAST_FORWARD;
      got_rate = th.rate;
    }
    // Older frontends (including minarch) only expose the fast-forward flag.
    else if (!realEnv(RETRO_ENVIRONMENT_GET_FASTFORWARDING, &ff))
      ff = false;
    rewinding = got && th.mode == RETRO_THROTTLE_REWINDING;
  }
  audioQuiet = ff && settings.ffMusicOff;
  {
    struct retro_system_av_info av;
    retro_get_system_av_info(&av);
    double runs = ff && got_rate > 0 && av.timing.fps > 0 ? got_rate / av.timing.fps : 1;
    steady_tick(ff, runs);
  }
  ffShown = ff;
  if (battleInputOn && companion && pd_binput_busy(&gameInput))
    companion = false; // The native battle / Bag / party resumes with the selected action.
  // The companion as a window or on a second screen keeps the game running (its keys stay the companion's while focused).
  const bool companionRuns = companion && (dualOn || companion_window());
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
      settings_store();
      notice("Wild encounters restored");
    }
    const bool fieldStarted = polishedActions && gameInput.field.result == PD_FIELD_RUNNING;
    if (battleInputOn) {
      if (rewinding)
        pd_binput_cancel(&gameInput);
      else
        shortcutKeys = pd_binput_tick(&gameInput, &shortcutExclusive);
      shortcutExclusive |= inputRunning || (!rewinding && (shortcutKeys || pd_binput_exclusive(&gameInput)));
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
    menu_hide_before();
    PF_T(pa);
#ifndef PD_ARMGBA
    // The save's clock is read by the core's deferred setup, after game_clock_setup: here before the game's first look at
    // it (a state load brings its own too).
    if (core) {
      if (deferredSetup) _doDeferredSetup();
      pk_gb_clock_settle(core);
    }
#endif
    mgba_retro_run();
    menu_hide_after();
    gb_sound_frame();
#ifdef PD_ARMGBA
    if (settings.cheats)
      pd_agba_cheats_frame();
#endif
    autoRunFlip = 0;
    if (freeFlight)
      pk_flight_tick(core);
    PF_T(pb);
    if (fieldStarted && gameInput.field.result != PD_FIELD_RUNNING && gameInput.field.result != PD_FIELD_CANCELLED) {
      notice(pd_field_input_message(&gameInput.field));
      snapshot();
    }
    pf_add(PF_RUN, pb - pa);
    if (gameKeyFrames > 0)
      gameKeyFrames--;
    if (PD_BE_IS_GBA())
      pk_rest_note(core);
    if (fieldKnown)
      fieldFlags = pk_field_state(core, settings.runIndoors, wildSwitch && settings.wildOff ? 0 : 100);
    if (gameSave.active) {
      // The game's save window: A while its script holds the field, and not once after.
      bool a = false;
      enum game_save_result r = game_save_frame(&gameSave, core, &game, &a);
      gameKeys = a ? 1u << A : 0;
      gameKeyFrames = a;
      if (r != GAME_SAVE_RUNNING && game_save_reason(r))
        notice(pd_tr(game_save_reason(r)));
    }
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
    if (gbFollow)
      gb_follow_frame(); // FOLLOWER on a Game Boy game: into the frame before EXPAND reads it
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
  if (!snap.valid || (companion && !wasCompanion) ||
      (!companion && frames % (wingsOn || dualOn ? 12 : 30) == 0) || nuzSample)
    snapshot();
  // On dual-screen hosts, entering a battle returns controller focus to the game automatically (like Android).
  {
    const bool nowBattle = snap.inBattle || (fieldFlags & PK_FIELD_BATTLE) != 0;
    if (dualOn && companion && !dualBattleWas && nowBattle)
      companion = false;
    dualBattleWas = nowBattle;
  }
  if (snap.valid && frames % 10 == 0)
    nuz_feed();
  trade_evo_targets();
  exp_share_tick();
  // SHINY ALERT reads every frame (the snapshot itself is refreshed above); AUTO REFILL calls the game's field code
  // only every half second, as the app's sample does, and only while the field is free.
  shiny_hunt_tick();
  if (rewinding)
    memset(&uncaught, 0, sizeof uncaught);
  else
    uncaught_tick();
  builtin_tick();
  gb_options_sync();
  scene_speed_tick();
  speed_chip_sync();
  host.hideBattleMenuSupported = menuHideOk && dualOn; // its buttons are on the second screen
  host.hideBattleMenuWaits = menuHideOk && !dualOn;
  undo_tick();
  boss_tick();
  ball_tick();
  shiny_tick();
  catch_tick();
  pick_tick();
  if (frames % 120 == 0) // LEVEL CAP: worked out every two seconds, as the app's level-cap thread does
    level_cap_tick();
  wild_pin_tick();
  day_night_tick();
  follower_tick();
  ride_tick();
  spoil_tick();
  hunt_tick();
  if (settings.autoRefill && frames % 30 == 0)
    auto_refill_tick();
  // BOXES reads only while it's open, or a DEPOSIT wants the boxes' names (the 3DS's pd_session frame).
  // MISSIONS reads while it's open (a story line runs the game's own code on the side: not every frame).
  if (missionsOk && ui.tab == PD_TAB_MISSIONS && (frames % 30 == 0 || !missionLog.valid))
    pd_missions_read(&missionLog, &game, pd_lr_read_memory, core);
  if (boxesOk && (ui.tab == PD_TAB_BOXES || ui.overlay == PD_OVERLAY_PICK_BOX) &&
      (frames % 30 == 0 || ui.boxShown != boxes.shown))
    pd_boxes_read(&boxes, &game, pd_lr_read_memory, core, ui.boxShown);
  companionWas = companion;
  frames++;
  if (webOn && !ff && !dualOn) {
    // The page is a second screen: its press works the companion whether or not the PC has that companion open.
    web_ui_touch(&web, companion ? CW : menuW, companion ? CH : menuH);
    if (!companion)
      draw_web_companion(&web);
  } else if (webOn && !ff && dualOn) {
    web_ui_touch(&web, dualW > 0 ? dualW : menuW, dualH > 0 ? dualH : menuH);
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
    pd_flight_area_sync(core, flight_anywhere(),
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
      pd_flight_area_sync(core, flight_anywhere(), true); // the maps up to date before the bird is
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
  } else if (job == JOB_HEAL && safe) {
    job = JOB_NONE;
    enum item_result r = heal_party(core, game.cfg, romData, romLen, flyBusy, flyBattle);
    if (r == ITEM_USED)
      snapshot(); // the party the HUD shows, back to full
    else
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
  } else if (job == JOB_SAVE && safe) {
    job = JOB_NONE;
    enum game_save_result r = !(saveBackedUp = saveBackedUp || save_game_backup()) ? GAME_SAVE_NO_BACKUP
        : game_save_start(&gameSave, core, &game, retro_get_memory_data(RETRO_MEMORY_SAVE_RAM),
                          retro_get_memory_size(RETRO_MEMORY_SAVE_RAM), flyBusy, flyBattle);
    if (game_save_reason(r))
      notice(pd_tr(game_save_reason(r)));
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
  } else if ((job == JOB_PC || job == JOB_SAVE || job == JOB_HEAL || job == JOB_REPEL || job == JOB_BIKE) && !companion && ++jobFrames > 120) {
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
  if (companion && !dualOn) {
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
    compFine = 1;
    if (window) {
      draw_game();
      wings_paint(false);
      dim(0x8C);
      // The companion inside the window's picture, PD_COMPANION_PAD from its edge; its backdrop runs on under the padding.
      // MODERN / a smooth font: at the host's own pixels, with its drawing on for this picture alone.
      compFine = look_fine();
      if (compFine > 1) {
        pd_modern_suspend(false);
        pd_look_apply(&game, &settings);
      }
      pd_canvas_init_scaled(&picture, compW, compH, compPx, compFine);
      pd_canvas_init_scaled(&canvas, compW - 2 * PD_COMPANION_PAD, compH - 2 * PD_COMPANION_PAD, compInner, compFine);
      ui.backdropFrame = &picture;
      ui.backdropX = ui.backdropY = PD_COMPANION_PAD;
    } else if ((frameFine = fill_fine()) > 1) {
      // Filling the picture: the same at the panel's pixels, the frame frameFine times larger (present).
      compFine = frameFine;
      pd_modern_suspend(false);
      pd_look_apply(&game, &settings);
      pd_canvas_init_scaled(&canvas, CW, CH, cvs, compFine);
    }
    memset(canvas.px, 0, (size_t)canvas.w * canvas.h * compFine * compFine * sizeof *canvas.px);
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
      if (compFine > 1) {
        pd_modern_suspend(true);
        pd_look_apply(&game, &settings);
      }
    } else if (frameFine > 1) {
      pd_modern_suspend(true);
      pd_look_apply(&game, &settings);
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
    const char *const *rows = flyList ? flyNames : repelList ? repelNames : saveList ? saveNames : NULL;
    bool drawn = true;
    if (rows)
      quick_list_draw(&qc, flyList ? "FLY" : repelList ? "REPEL" : pd_tr("Save the game?"), rows,
                      flyList ? flyT.count : repelList ? repelKindCount : 2, flyList ? flySel : repelList ? repelSel : saveSel, settings.hudLook);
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
    const bool hints = hints_wanted();
    direct565 = messageFrames == 0 && (!hints || hudHost);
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
      hudState.heal = healOk && settings.healParty;
      hudState.healArmed = healArmed > 0;
      hudState.wild = hud_wild_uncaught(&game, &snap);
      hud_hunt_state();
      // MAP OPENS ON's AREA map on the minimap where the MAP tab would show it (HudAreaMap).
      static struct pd_area_minimap hudArea;
      hudState.area = pd_ui_area_minimap(&ui, &game, &snap, &host, &hudArea) ? &hudArea : NULL;
      draw_hud();
    } else {
      // Hidden (a menu, a battle): drawn again from scratch when it comes back. Its cached picture's key alone stayed
      // the same after the START menu, so hudShown stayed false until something in it changed (a step).
      hudShown = false;
      hudDrawnKey = 0;
      if (hints)
        draw_hints();
    }
  }
  PF_T(td1);
  pf_add(PF_DRAW, td1 - td0);
  // The companion window, for a frontend that shows it (PD_ENV_SET_COMPANION); its answer is the mouse over it, read by
  // the next frame's companion input.
  if (companionHost && realEnv) {
    struct pd_companion cm;
    memset(&cm, 0, sizeof cm);
    if (companion && !dualOn && compW > 0 && compPx) {
      cm.pixels = compPx;
      cm.src_w = compW * compFine;
      cm.src_h = compH * compFine;
      cm.active = 1;
    }
    realEnv(PD_ENV_SET_COMPANION, &cm);
    compReply = cm;
  }
  // Dual-screen host: draw and submit the live companion on the second screen.
  if (dualOn)
    draw_dual_companion(&dual, ff, webOn && !ff);
  else if (wasDualOn && realEnv) {
    struct pd_second_screen off;
    memset(&off, 0, sizeof off);
    realEnv(PD_ENV_SET_SECOND_SCREEN, &off);
  }
  // The HUD at the frontend's own pixels, for one that draws it (PD_ENV_SET_HUD). A frame it shows again sends nothing,
  // so the HUD stays as it was with the picture.
  if (hudHost && realEnv) {
    struct pd_hud hud;
    memset(&hud, 0, sizeof hud);
    if (hudNativeOn) {
      hud.pixels = hudSent;
      hud.src_w = hudW;
      hud.src_h = hudH;
      hud.x = hudBox[0];
      hud.y = hudBox[1];
      hud.w = hudBox[2];
      hud.h = hudBox[3];
      hud.pct = hudNativePct;
      hud.px = hudNativePx;
      hud.active = 1;
    }
    realEnv(PD_ENV_SET_HUD, &hud);
  }
  send_status_bar();
  // The web page's second screen while the companion itself has the PC's picture: the frame about to go out is the same
  // companion, at the same size, so the page shows it live instead of the last picture drawn for it.
  if (webOn && !dualOn && companion && realEnv) {
    struct pd_companion_panel panel = {cvs, CW, CH};
    realEnv(PD_ENV_SET_COMPANION_PANEL, &panel);
  }
  present();
  haveGameFrame = !(companion && !dualOn) && !quickOpen && !hudFocus;
  PF_T(td2);
  pf_add(PF_PRESENT, td2 - td1);
  pf_add(PF_TOTAL, td2 - t0);
#ifdef PD_PROFILE
  pf_hist(td2 - t0);
#endif
  pf_frame();
}
