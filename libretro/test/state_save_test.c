/* A state load must never put an old save back: pokedaisy_gba (armGBA) with one game, and with LINK PLAY's two to four.
 *   cc -I third_party/armgba/libretro libretro/test/state_save_test.c -ldl -o state_save_test
 *   state_save_test CORE EMPTY_DIR
 * The game is made here: it writes its own byte to its battery at frame 300 and nothing else. A state from frame 100 is
 * loaded at frame 700, so the state holds an empty battery and the console a written one. In LINK PLAY the core keeps
 * every player's save itself (written every 300 frames and as it closes) and gives the frontend no SAVE_RAM, so what
 * counts is its files: right before the load, and still right after the game closes. */
#include "libretro.h"
#include <dlfcn.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/stat.h>

/* mov r0,#0x4000000 / mov r4,#0xE000000 / mov r5,#0 / wait for line 160 / wait past it / r5++ / at 300: strb MARK,[r4] */
static const uint32_t code[] = {0xe3a00301, 0xe3a0440e, 0xe3a05000, 0xe1d010b6, 0xe35100a0, 0x1afffffc, 0xe1d010b6,
    0xe35100a0, 0x0afffffc, 0xe2855001, 0xe3550f4b, 0x03a02000, 0x05c42000, 0xeafffff4};
enum { MARK_AT = 11, ROM_SIZE = 0x8000 };

static const char *dir;
static bool env(unsigned cmd, void *data) {
  switch (cmd) {
  case RETRO_ENVIRONMENT_SET_PIXEL_FORMAT: return true;
  case RETRO_ENVIRONMENT_GET_SAVE_DIRECTORY:
  case RETRO_ENVIRONMENT_GET_SYSTEM_DIRECTORY: *(const char **)data = dir; return true;
  case RETRO_ENVIRONMENT_GET_CORE_OPTIONS_VERSION: *(unsigned *)data = 2; return true;
  case RETRO_ENVIRONMENT_SET_CORE_OPTIONS_V2_INTL:
  case RETRO_ENVIRONMENT_SET_CORE_OPTIONS_V2: return true;
  case RETRO_ENVIRONMENT_GET_VARIABLE_UPDATE: *(bool *)data = false; return true;
  default: return false;
  }
}
static void video(const void *d, unsigned w, unsigned h, size_t p) { (void)d; (void)w; (void)h; (void)p; }
static void audio_one(int16_t l, int16_t r) { (void)l; (void)r; }
static size_t audio(const int16_t *d, size_t n) { (void)d; return n; }
static void poll(void) {}
static int16_t input(unsigned a, unsigned b, unsigned c, unsigned d) { (void)a; (void)b; (void)c; (void)d; return 0; }

static unsigned char mark(int player) { return (unsigned char)(0x41 + player); }
static void write_rom(const char *path, unsigned char m) {
  static unsigned char rom[ROM_SIZE];
  memset(rom, 0, sizeof rom);
  const uint32_t entry = 0xea00002e; // b 0xC0
  memcpy(rom, &entry, 4);
  memcpy(rom + 0xA0, "STATESAVE", 9);
  rom[0xB2] = 0x96;
  memcpy(rom + 0xC0, code, sizeof code);
  rom[0xC0 + MARK_AT * 4] = m;
  memcpy(rom + 0x200, "SRAM_V113", 9);
  FILE *f = fopen(path, "wb");
  if (!f || fwrite(rom, 1, sizeof rom, f) != sizeof rom) exit(2);
  fclose(f);
}

/* The first byte of a linked player's save file, or 0 without one. */
static unsigned char file_byte(int players, int player) {
  char srm[1024];
  snprintf(srm, sizeof srm, "%s/game%d-%d.srm", dir, players, player + 1);
  FILE *f = fopen(srm, "rb");
  const int c = f ? fgetc(f) : 0;
  if (f) fclose(f);
  return c == EOF ? 0 : (unsigned char)c;
}

int main(int argc, char **argv) {
  if (argc < 3) return 2;
  dir = argv[2];
  void *so = dlopen(argv[1], RTLD_NOW | RTLD_LOCAL);
  if (!so) { fprintf(stderr, "%s\n", dlerror()); return 2; }
#define SYM(n) __typeof__(&n) n##_ = (__typeof__(&n))dlsym(so, #n)
  SYM(retro_set_environment); SYM(retro_set_video_refresh); SYM(retro_set_audio_sample); SYM(retro_set_audio_sample_batch);
  SYM(retro_set_input_poll); SYM(retro_set_input_state); SYM(retro_init); SYM(retro_load_game); SYM(retro_run);
  SYM(retro_get_memory_data); SYM(retro_get_memory_size); SYM(retro_unload_game); SYM(retro_deinit);
  SYM(retro_serialize_size); SYM(retro_serialize); SYM(retro_unserialize);
  retro_set_environment_(env); retro_init_();
  retro_set_video_refresh_(video); retro_set_audio_sample_(audio_one); retro_set_audio_sample_batch_(audio);
  retro_set_input_poll_(poll); retro_set_input_state_(input);
  /* (The games in a folder of their own: a save folder named like the games' folder reads as "sorted by content".) */
  char roms[900];
  snprintf(roms, sizeof roms, "%s/roms", dir);
  mkdir(roms, 0755);
  int failed = 0;
  /* One player again last: nothing of the link's consoles may be left over. */
  static const int rounds[] = {1, 2, 3, 4, 1};
  for (size_t round = 0; round < sizeof rounds / sizeof *rounds; round++) {
    const int players = rounds[round];
    char path[4][1024], pair[1024];
    snprintf(pair, sizeof pair, "%s/link%d.gba2", roms, players);
    FILE *f = players > 1 ? fopen(pair, "wb") : NULL;
    for (int i = 0; i < players; i++) {
      snprintf(path[i], sizeof path[i], "%s/game%d-%d.gba", roms, players, i + 1);
      write_rom(path[i], mark(i));
      if (f) fprintf(f, "%s\n", path[i]);
    }
    if (f) fclose(f);
    const char *open = players > 1 ? pair : path[0];
    static unsigned char file[ROM_SIZE];
    f = fopen(open, "rb");
    size_t n = f ? fread(file, 1, sizeof file, f) : 0;
    if (f) fclose(f);
    struct retro_game_info gi = {open, file, n, NULL};
    if (!retro_load_game_(&gi)) { printf("FAIL %d: the game didn't load\n", players); return 1; }
    for (int i = 0; i < 100; i++) retro_run_();
    const size_t size = retro_serialize_size_();
    void *state = malloc(size), *late = malloc(size);
    if (!retro_serialize_(state, size)) { printf("FAIL %d: no state\n", players); return 1; }
    for (int i = 0; i < 600; i++) retro_run_();
    retro_serialize_(late, size);
    if (!memcmp(state, late, size)) { printf("FAIL %d: the games didn't run\n", players); return 1; }
    for (int i = 0; players > 1 && i < players; i++)
      if (file_byte(players, i) != mark(i)) {
        printf("FAIL %d: player %d's save wasn't written before the load (%02X)\n", players, i + 1, file_byte(players, i));
        failed++;
      }
    const bool loaded = retro_unserialize_(state, size);
    retro_run_();
    unsigned char got[4] = {0};
    if (players == 1) {
      const unsigned char *save = retro_get_memory_data_(RETRO_MEMORY_SAVE_RAM);
      if (save && retro_get_memory_size_(RETRO_MEMORY_SAVE_RAM)) got[0] = save[0];
    }
    retro_unload_game_();
    for (int i = 0; players > 1 && i < players; i++) got[i] = file_byte(players, i);
    for (int i = 0; i < players; i++) {
      const bool ok = loaded && got[i] == mark(i);
      printf("%s %d player%s, player %d: battery %02X after the load, wrote %02X\n", ok ? "ok  " : "FAIL", players,
             players > 1 ? "s" : "", i + 1, got[i], mark(i));
      failed += !ok;
    }
    free(state); free(late);
  }
  retro_deinit_();
  return failed ? 1 : 0;
}
