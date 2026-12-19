/* A bare libretro frontend for testing pokedaisy_gbc_libretro on the desktop: scripted buttons, option values, frame dumps.
 *   pd_lr_host CORE ROM SAVEDIR [-o key=value]... [-p FRAME:BUTTON[:HOLD]]... [-d FRAME:FILE.ppm]... [-n FRAMES] [-R FRAME: unload and load again after it] [-s SAVE.srm]
 *   [-w FRAME:OFFSET:HEX] [-r FRAME:OFFSET:N] (system RAM poke / peek)
 * BUTTON: a b select start right left up down r l x y l2 r2 l3. -r: write the frontend's view of the last frame size. */
#define _GNU_SOURCE
#include "libretro.h"
#include <dlfcn.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

static const char *names[] = {"b", "y", "select", "start", "up", "down", "left", "right", "a", "x", "l", "r", "l2", "r2", "l3", "r3"};
static struct { const char *k, *v; } opts[64];
static int nopts;
static struct { int frame, button, hold; } presses[256];
static int npress;
/* -w FRAME:OFFSET:HEX - bytes written into the core's system RAM after that frame (a Game Boy core: Color WRAM, C000
 * at 0 and bank N's D000 at N * 0x1000), or read: -r FRAME:OFFSET:N prints N bytes. */
static struct { int frame; long off; char *hex; int n; } pokes[64];
static int npoke;
/* -c FRAME:CODE - a cheat line handed to the core's retro_cheat_set after that frame ('+' for the space: a CodeBreaker
 * "32022FEC+0008" writes a byte every frame, as the cheat device does; a GBA core gives no system RAM to poke), -C FRAME
 * drops them all (retro_cheat_reset). */
static struct { int frame; const char *code; } cheats[64];
static int ncheat;
static struct { int frame; const char *file; } dumps[64];
static int ndump;
static int lastW, lastH;
static uint32_t shot[3840 * 2160]; // the last frame as 0xRRGGBB (RGB565 or XRGB8888 cores)
static bool xrgb; // the core asked for XRGB8888
static const char *saveDir;

static unsigned char *gbWram; // a Game Boy core's Color WRAM (its C000 memory descriptor): -w / -r go there
/* PD_LR_PLAYBACK=1: answer the SDL hosts' playback calls (pd_env.h's PD_ENV_SET_PLAYBACK / GET / SET_SCENE_SPEED), so the
 * core shows their rows, and print each scene speed the core hands over ("scene speed N at frame F"). */
#define PD_ENV_SET_PLAYBACK 0x20008
#define PD_ENV_GET_PLAYBACK 0x20009
#define PD_ENV_SET_SCENE_SPEED 0x2001A
#define PD_ENV_SET_AUDIO_REALTIME 0x2001C
static int frame;
/* PD_LR_AUDIO=FILE: every sample the core sends, raw interleaved stereo s16, into FILE; PD_LR_REALTIME=1 answers FF MUSIC
 * STEADY's call (pd_env.h's PD_ENV_SET_AUDIO_REALTIME) and prints when the core says its sound is at real speed. */
static FILE *audioOut;
static bool realtimeNow;
#define PD_ENV_GET_ROMS_DIR 0x2001D
static bool playback_env(unsigned cmd, void *data, bool *answer) {
  if (cmd == PD_ENV_GET_ROMS_DIR && getenv("PD_LR_ROMS_DIR")) { // the host's ROMs folder: the looks' sources found there too
    if (data) *(const char **)data = getenv("PD_LR_ROMS_DIR");
    *answer = true;
    return true;
  }
  if (!getenv("PD_LR_PLAYBACK") && !(cmd == PD_ENV_SET_AUDIO_REALTIME && getenv("PD_LR_REALTIME"))) return false;
  if (cmd == PD_ENV_SET_PLAYBACK) { *answer = true; return true; }
  if (cmd == PD_ENV_GET_PLAYBACK) {
    int *p = data; // struct pd_playback: volume, muted, ffSpeed, rewind, gameSpeed
    if (p) { p[0] = 100; p[1] = 0; p[2] = 4; p[3] = 0; p[4] = 0; }
    *answer = true;
    return true;
  }
  if (cmd == PD_ENV_SET_AUDIO_REALTIME && getenv("PD_LR_REALTIME")) {
    if (data && *(const bool *)data != realtimeNow) {
      realtimeNow = *(const bool *)data;
      printf("real-speed sound %s at frame %d\n", realtimeNow ? "on" : "off", frame);
    }
    *answer = true;
    return true;
  }
  if (cmd == PD_ENV_SET_SCENE_SPEED) {
    if (data) printf("scene speed %d at frame %d\n", *(const int *)data, frame);
    *answer = true;
    return true;
  }
  return false;
}
static bool env(unsigned cmd, void *data) {
  bool answer;
  if (playback_env(cmd, data, &answer)) return answer;
  if (cmd == RETRO_ENVIRONMENT_SET_MEMORY_MAPS) {
    const struct retro_memory_map *mm = data;
    for (unsigned i = 0; i < mm->num_descriptors; i++)
      if (mm->descriptors[i].start == 0xC000 && mm->descriptors[i].ptr)
        gbWram = (unsigned char *)mm->descriptors[i].ptr + mm->descriptors[i].offset;
  }
  switch (cmd) {
  case RETRO_ENVIRONMENT_SET_PIXEL_FORMAT:
    if (*(int *)data != RETRO_PIXEL_FORMAT_RGB565 && *(int *)data != RETRO_PIXEL_FORMAT_XRGB8888) return false;
    xrgb = *(int *)data == RETRO_PIXEL_FORMAT_XRGB8888;
    return true;
  case RETRO_ENVIRONMENT_GET_SAVE_DIRECTORY:
  case RETRO_ENVIRONMENT_GET_SYSTEM_DIRECTORY: *(const char **)data = saveDir; return true;
  case RETRO_ENVIRONMENT_GET_CORE_OPTIONS_VERSION: *(unsigned *)data = 2; return true;
  case RETRO_ENVIRONMENT_SET_CORE_OPTIONS_V2_INTL:
  case RETRO_ENVIRONMENT_SET_CORE_OPTIONS_V2: return true;
  case RETRO_ENVIRONMENT_GET_VARIABLE: {
    struct retro_variable *v = data;
    for (int i = 0; i < nopts; i++)
      if (!strcmp(opts[i].k, v->key)) { v->value = opts[i].v; return true; }
    return false;
  }
  case RETRO_ENVIRONMENT_GET_VARIABLE_UPDATE: *(bool *)data = false; return true;
  case RETRO_ENVIRONMENT_GET_THROTTLE_STATE: {   // PD_FF=1 (or =FRAME: from that frame on): fast-forwarding at 4x, PD_RW=1: rewinding
    struct retro_throttle_state *t = data;
    const bool ffNow = getenv("PD_FF") && frame >= atoi(getenv("PD_FF"));
    t->mode = getenv("PD_RW") ? RETRO_THROTTLE_REWINDING : ffNow ? RETRO_THROTTLE_FAST_FORWARD : RETRO_THROTTLE_VSYNC;
    t->rate = ffNow ? 4 * 59.7275f : 0;
    return true;
  }
  case RETRO_ENVIRONMENT_GET_INPUT_BITMASKS: return true;
  default: return false;
  }
}
static void video(const void *d, unsigned w, unsigned h, size_t pitch) {
  if (!d || (size_t)w * h > sizeof shot / sizeof shot[0]) return; // a duped frame keeps the last one
  lastW = (int)w; lastH = (int)h;
  for (unsigned y = 0; y < h; y++)
    for (unsigned x = 0; x < w; x++) {
      const char *row = (const char *)d + y * pitch;
      uint32_t c;
      if (xrgb) {
        c = ((const uint32_t *)row)[x] & 0xFFFFFF;
      } else {
        const uint16_t p = ((const uint16_t *)row)[x];
        const unsigned r = p >> 11 & 31, g = p >> 5 & 63, b = p & 31;
        c = (r << 3 | r >> 2) << 16 | (g << 2 | g >> 4) << 8 | (b << 3 | b >> 2);
      }
      shot[y * w + x] = c;
    }
}
static void audio_one(int16_t l, int16_t r) { (void)l; (void)r; }
static size_t audio(const int16_t *d, size_t n) {
  if (!audioOut && getenv("PD_LR_AUDIO")) audioOut = fopen(getenv("PD_LR_AUDIO"), "wb");
  if (audioOut) fwrite(d, 4, n, audioOut);
  return n;
}
static void poll(void) {}
/* -t FRAME:FX:FY[:HOLD] - a finger at (FX, FY), 0..1 of the picture, from FRAME for HOLD frames (default 3): the libretro
 * pointer, as the RG Rotate's diatom passes its panel. */
static struct { int frame, hold; double fx, fy; } touches[64];
static int ntouch;
static int16_t input(unsigned port, unsigned dev, unsigned idx, unsigned id) {
  (void)idx;
  if (!port && dev == RETRO_DEVICE_POINTER) {
    for (int i = 0; i < ntouch; i++)
      if (frame >= touches[i].frame && frame < touches[i].frame + touches[i].hold) {
        if (id == RETRO_DEVICE_ID_POINTER_PRESSED || id == RETRO_DEVICE_ID_POINTER_COUNT) return 1;
        if (id == RETRO_DEVICE_ID_POINTER_X) return (int16_t)((touches[i].fx * 2 - 1) * 0x7fff);
        if (id == RETRO_DEVICE_ID_POINTER_Y) return (int16_t)((touches[i].fy * 2 - 1) * 0x7fff);
      }
    return 0;
  }
  if (port || dev != RETRO_DEVICE_JOYPAD) return 0;
  int16_t m = 0;
  for (int i = 0; i < npress; i++)
    if (frame >= presses[i].frame && frame < presses[i].frame + presses[i].hold) m |= 1 << presses[i].button;
  return id == RETRO_DEVICE_ID_JOYPAD_MASK ? m : (m >> id) & 1;
}
static void write_ppm(const char *f) {
  FILE *o = fopen(f, "wb");
  if (!o) return;
  fprintf(o, "P6\n%d %d\n255\n", lastW, lastH);
  for (int i = 0; i < lastW * lastH; i++) {
    fputc(shot[i] >> 16 & 0xFF, o); fputc(shot[i] >> 8 & 0xFF, o); fputc(shot[i] & 0xFF, o);
  }
  fclose(o);
}
int main(int argc, char **argv) {
  if (argc < 4) return 2;
  saveDir = argv[3];
  int frames = 300, reload = 0;
  const char *savefile = NULL;
  for (int i = 4; i + 1 < argc; i += 2) {
    if (!strcmp(argv[i], "-o")) { char *e = strchr(argv[i + 1], '='); *e = 0; opts[nopts].k = argv[i + 1]; opts[nopts++].v = e + 1; }
    else if (!strcmp(argv[i], "-p")) {
      int f, h = 3; char b[16];
      if (sscanf(argv[i + 1], "%d:%15[a-z0-9]:%d", &f, b, &h) < 2) return 2;
      int k = -1;
      for (int j = 0; j < 16; j++) if (!strcmp(names[j], b)) k = j;
      if (k < 0) return 2;
      presses[npress].frame = f; presses[npress].button = k; presses[npress++].hold = h;
    } else if (!strcmp(argv[i], "-d")) { char *c = strchr(argv[i + 1], ':'); *c = 0; dumps[ndump].frame = atoi(argv[i + 1]); dumps[ndump++].file = c + 1; }
    else if (!strcmp(argv[i], "-w") || !strcmp(argv[i], "-r")) {
      char *a = argv[i + 1], *c1 = strchr(a, ':'), *c2 = c1 ? strchr(c1 + 1, ':') : NULL;
      if (!c2) return 2;
      *c1 = *c2 = 0;
      pokes[npoke].frame = atoi(a);
      pokes[npoke].off = strtol(c1 + 1, NULL, 0);
      if (argv[i][1] == 'w') pokes[npoke].hex = c2 + 1; else pokes[npoke].n = atoi(c2 + 1);
      npoke++;
    }
    else if (!strcmp(argv[i], "-t")) {
      int hold = 3;
      if (sscanf(argv[i + 1], "%d:%lf:%lf:%d", &touches[ntouch].frame, &touches[ntouch].fx, &touches[ntouch].fy, &hold) < 3) return 2;
      touches[ntouch++].hold = hold;
    }
    else if (!strcmp(argv[i], "-c") || !strcmp(argv[i], "-C")) {
      char *c = strchr(argv[i + 1], ':');
      if (c) *c = 0;
      cheats[ncheat].frame = atoi(argv[i + 1]);
      cheats[ncheat++].code = argv[i][1] == 'c' && c ? c + 1 : NULL;
    }
    else if (!strcmp(argv[i], "-n")) frames = atoi(argv[i + 1]);
    else if (!strcmp(argv[i], "-R")) reload = atoi(argv[i + 1]);
    else if (!strcmp(argv[i], "-s")) savefile = argv[i + 1];
  }
  void *so = dlopen(argv[1], RTLD_NOW | RTLD_LOCAL);
  if (!so) { fprintf(stderr, "%s\n", dlerror()); return 1; }
#define SYM(n) __typeof__(&n) n##_ = dlsym(so, #n)
  SYM(retro_set_environment); SYM(retro_set_video_refresh); SYM(retro_set_audio_sample); SYM(retro_set_audio_sample_batch);
  SYM(retro_set_input_poll); SYM(retro_set_input_state); SYM(retro_init); SYM(retro_load_game); SYM(retro_run);
  SYM(retro_get_system_av_info); SYM(retro_get_memory_data); SYM(retro_get_memory_size); SYM(retro_unload_game); SYM(retro_deinit);
  SYM(retro_cheat_set); SYM(retro_cheat_reset);
  retro_set_environment_(env); retro_init_();
  retro_set_video_refresh_(video); retro_set_audio_sample_(audio_one); retro_set_audio_sample_batch_(audio);
  retro_set_input_poll_(poll); retro_set_input_state_(input);
  FILE *f = fopen(argv[2], "rb");
  if (!f) return 1;
  fseek(f, 0, SEEK_END); long len = ftell(f); rewind(f);
  void *rom = malloc(len);
  if (fread(rom, 1, len, f) != (size_t)len) return 1;
  fclose(f);
  struct retro_game_info gi = {argv[2], rom, (size_t)len, NULL};
  if (!retro_load_game_(&gi)) { fprintf(stderr, "load failed\n"); return 1; }
  if (savefile) { // the frontend's half of a battery save: the file into the core's save memory
    void *m = retro_get_memory_data_(RETRO_MEMORY_SAVE_RAM);
    size_t n = retro_get_memory_size_(RETRO_MEMORY_SAVE_RAM);
    FILE *sf = fopen(savefile, "rb");
    if (m && sf) { size_t got = fread(m, 1, n, sf); fprintf(stderr, "save: %zu of %zu bytes\n", got, n); }
    if (sf) fclose(sf);
  }
  struct retro_system_av_info av;
  retro_get_system_av_info_(&av);
  fprintf(stderr, "av %ux%u fps %.2f\n", av.geometry.base_width, av.geometry.base_height, av.timing.fps);
  for (frame = 0; frame < frames; frame++) {
    retro_run_();
    for (int i = 0; i < ndump; i++) if (dumps[i].frame == frame) write_ppm(dumps[i].file);
    for (int i = 0; i < ncheat; i++) {
      if (cheats[i].frame != frame) continue;
      if (cheats[i].code && retro_cheat_set_) retro_cheat_set_(i, true, cheats[i].code);
      else if (!cheats[i].code && retro_cheat_reset_) retro_cheat_reset_();
    }
    for (int i = 0; i < npoke; i++) {
      if (pokes[i].frame != frame) continue;
      unsigned char *m = retro_get_memory_data_(RETRO_MEMORY_SYSTEM_RAM);
      size_t sz = retro_get_memory_size_(RETRO_MEMORY_SYSTEM_RAM);
      if (!m && gbWram) { m = gbWram; sz = 0x8000; }
      if (!m) { fprintf(stderr, "no system RAM\n"); continue; }
      if (pokes[i].hex) {
        for (size_t k = 0; pokes[i].hex[2 * k] && pokes[i].hex[2 * k + 1]; k++) {
          char b[3] = {pokes[i].hex[2 * k], pokes[i].hex[2 * k + 1], 0};
          if ((size_t)pokes[i].off + k < sz) m[pokes[i].off + k] = (unsigned char)strtol(b, NULL, 16);
        }
      } else {
        fprintf(stderr, "ram %d @0x%lx:", frame, pokes[i].off);
        for (int k = 0; k < pokes[i].n && (size_t)pokes[i].off + k < sz; k++) fprintf(stderr, " %02x", m[pokes[i].off + k]);
        fprintf(stderr, "\n");
      }
    }
    if (reload && frame == reload) { // unload and load the same game again in this process, as the resident frontend does
      retro_unload_game_();
      if (!retro_load_game_(&gi)) { fprintf(stderr, "reload failed\n"); return 1; }
    }
  }
  retro_unload_game_(); retro_deinit_();
  return 0;
}
