/* LINK PLAY in the pokedaisy_gba core: a pair file's two to four games all reach the frontend's picture, laid out as it asks,
 * and each player's buttons reach their own game and no other.
 *   cc -I third_party/armgba/libretro libretro/test/link_play_test.c -ldl -o link_play_test
 *   link_play_test CORE EMPTY_DIR [ROUNDS]   (1: only the first link, to start many processes: the games' threads start together once each)
 * The games are made here: each fills its screen with a colour of its own, and with red while its A is held. */
#include "libretro.h"
#include <dlfcn.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

/* DISPCNT = 0; for ever: the backdrop = A held (KEYINPUT bit 0 clear) ? 31 : IDLE */
static const uint32_t code[] = {0xe3a00301, 0xe3a01000, 0xe1c010b0, 0xe3a02405, 0xe2804e13, 0xe1d430b0, 0xe3130001,
    0x13a05004, 0x03a0501f, 0xe1c250b0, 0xeafffff9};
enum { IDLE_AT = 7, ROM_SIZE = 0x8000, SCREEN = 240 * 160 };
static const unsigned char idle[4] = {4, 8, 12, 16}; // reds of the GBA's 32; a held A's is 31

static const char *dir, *layout;
static int heldPort = -1;
static unsigned lastW, lastH, avW, avH, maxW, maxH;
static long seen[32]; // the last frame's pixels by their red, 0..31, where green and blue are 0
static bool env(unsigned cmd, void *data) {
  switch (cmd) {
  case RETRO_ENVIRONMENT_SET_PIXEL_FORMAT: return *(int *)data == RETRO_PIXEL_FORMAT_RGB565;
  case RETRO_ENVIRONMENT_GET_SAVE_DIRECTORY:
  case RETRO_ENVIRONMENT_GET_SYSTEM_DIRECTORY: *(const char **)data = dir; return true;
  case RETRO_ENVIRONMENT_GET_CORE_OPTIONS_VERSION: *(unsigned *)data = 2; return true;
  case RETRO_ENVIRONMENT_SET_CORE_OPTIONS_V2_INTL:
  case RETRO_ENVIRONMENT_SET_CORE_OPTIONS_V2: return true;
  case RETRO_ENVIRONMENT_GET_VARIABLE: { // what the desktop host answers for a pair file (linux/main.c option_value)
    struct retro_variable *v = data;
    if (layout && !strcmp(v->key, "armgba_link_screens")) { v->value = layout; return true; }
    return false;
  }
  case RETRO_ENVIRONMENT_GET_VARIABLE_UPDATE: *(bool *)data = false; return true;
  case RETRO_ENVIRONMENT_SET_GEOMETRY:
  case RETRO_ENVIRONMENT_SET_SYSTEM_AV_INFO: {
    const struct retro_game_geometry *g = data; // (the AV info starts with it)
    avW = g->base_width; avH = g->base_height;
    if (cmd == RETRO_ENVIRONMENT_SET_SYSTEM_AV_INFO) maxW = g->max_width, maxH = g->max_height;
    return true;
  }
  default: return false;
  }
}
static void video(const void *d, unsigned w, unsigned h, size_t pitch) {
  if (!d) return;
  lastW = w; lastH = h;
  memset(seen, 0, sizeof seen);
  for (unsigned y = 0; y < h; y++)
    for (unsigned x = 0; x < w; x++) {
      const uint16_t p = ((const uint16_t *)((const char *)d + y * pitch))[x];
      if (!(p & 0x7FF)) seen[p >> 11]++;
    }
}
static void audio_one(int16_t l, int16_t r) { (void)l; (void)r; }
static size_t audio(const int16_t *d, size_t n) { (void)d; return n; }
static void poll(void) {}
static int16_t input(unsigned port, unsigned dev, unsigned idx, unsigned id) {
  (void)idx;
  if ((int)port != heldPort || dev != RETRO_DEVICE_JOYPAD) return 0;
  return id == RETRO_DEVICE_ID_JOYPAD_MASK ? 1 << RETRO_DEVICE_ID_JOYPAD_A : id == RETRO_DEVICE_ID_JOYPAD_A;
}

static void write_rom(const char *path, unsigned char colour) {
  static unsigned char rom[ROM_SIZE];
  memset(rom, 0, sizeof rom);
  const uint32_t entry = 0xea00002e; // b 0xC0
  memcpy(rom, &entry, 4);
  memcpy(rom + 0xA0, "LINKPLAY", 8);
  rom[0xB2] = 0x96;
  memcpy(rom + 0xC0, code, sizeof code);
  rom[0xC0 + IDLE_AT * 4] = colour;
  FILE *f = fopen(path, "wb");
  if (!f || fwrite(rom, 1, sizeof rom, f) != sizeof rom) exit(2);
  fclose(f);
}

static int failed;
static void check(bool ok, int players, const char *what) {
  printf("%s %d player%s%s%s: %s\n", ok ? "ok  " : "FAIL", players, players > 1 ? "s" : "", layout ? ", " : "", layout ? layout : "", what);
  failed += !ok;
}
/* The player numbers may cover a corner of a screen, so most of it is enough. */
static bool shown(int red) { return seen[red] > SCREEN * 8 / 10; }

int main(int argc, char **argv) {
  if (argc < 3) return 2;
  dir = argv[2];
  void *so = dlopen(argv[1], RTLD_NOW | RTLD_LOCAL);
  if (!so) { fprintf(stderr, "%s\n", dlerror()); return 2; }
#define SYM(n) __typeof__(&n) n##_ = (__typeof__(&n))dlsym(so, #n)
  SYM(retro_set_environment); SYM(retro_set_video_refresh); SYM(retro_set_audio_sample); SYM(retro_set_audio_sample_batch);
  SYM(retro_set_input_poll); SYM(retro_set_input_state); SYM(retro_init); SYM(retro_load_game); SYM(retro_run);
  SYM(retro_get_system_av_info); SYM(retro_unload_game); SYM(retro_deinit); SYM(retro_reset);
  retro_set_environment_(env); retro_init_();
  retro_set_video_refresh_(video); retro_set_audio_sample_(audio_one); retro_set_audio_sample_batch_(audio);
  retro_set_input_poll_(poll); retro_set_input_state_(input);
  /* One game last: the companion's canvas has to be back after a link. */
  static const struct { int players; const char *layout; } rounds[] = {{2, NULL}, {2, "top and bottom"}, {3, NULL},
      {4, "top and bottom"}, {4, NULL}, {1, NULL}};
  const size_t all = sizeof rounds / sizeof *rounds, most = argc > 3 ? (size_t)atoi(argv[3]) : all;
  for (size_t r = 0; r < all && r < most; r++) {
    const int players = rounds[r].players;
    layout = rounds[r].layout;
    char path[4][1024], pair[1024];
    snprintf(pair, sizeof pair, "%s/pair%d.gba2", dir, players);
    FILE *f = players > 1 ? fopen(pair, "wb") : NULL;
    for (int i = 0; i < players; i++) {
      snprintf(path[i], sizeof path[i], "%s/link%d.gba", dir, i + 1);
      write_rom(path[i], idle[i]);
      if (f) fprintf(f, "%s\n", path[i]);
    }
    if (f) fclose(f);
    const char *open = players > 1 ? pair : path[0];
    static unsigned char file[ROM_SIZE];
    f = fopen(open, "rb");
    const size_t n = f ? fread(file, 1, sizeof file, f) : 0;
    if (f) fclose(f);
    struct retro_game_info gi = {open, file, n, NULL};
    heldPort = -1;
    lastW = lastH = 0;
    memset(seen, 0, sizeof seen);
    if (!retro_load_game_(&gi)) { check(false, players, "the games load"); return 1; }
    struct retro_system_av_info av;
    retro_get_system_av_info_(&av);
    avW = av.geometry.base_width; avH = av.geometry.base_height; maxW = av.geometry.max_width; maxH = av.geometry.max_height;
    for (int i = 0; i < 400; i++) retro_run_();
    char what[160];
    int on = 0;
    for (int i = 0; i < players; i++) on += shown(idle[i]);
    snprintf(what, sizeof what, "%d of %d screens in a %ux%u picture", on, players, lastW, lastH);
    check(on == players, players, what);
    snprintf(what, sizeof what, "told %ux%u, at most %ux%u", avW, avH, maxW, maxH);
    check(avW == lastW && avH == lastH && lastW <= maxW && lastH <= maxH, players, what);
    if (players == 2)
      check(layout ? lastH == 2 * 160 : lastW == 2 * 240, players, "the layout the frontend asked for");
    for (int p = 0; p < players; p++) {
      heldPort = p;
      for (int i = 0; i < 10; i++) retro_run_();
      bool ok = shown(31) && !shown(idle[p]);
      for (int i = 0; i < players; i++) ok &= i == p || shown(idle[i]);
      heldPort = -1;
      for (int i = 0; i < 10; i++) retro_run_();
      ok &= shown(idle[p]);
      snprintf(what, sizeof what, "player %d's A reaches their game alone", p + 1);
      check(ok, players, what);
    }
    retro_reset_();
    for (int i = 0; i < 400; i++) retro_run_();
    on = 0;
    for (int i = 0; i < players; i++) on += shown(idle[i]);
    check(on == players, players, "still there after a restart");
    retro_unload_game_();
  }
  retro_deinit_();
  return failed ? 1 : 0;
}
