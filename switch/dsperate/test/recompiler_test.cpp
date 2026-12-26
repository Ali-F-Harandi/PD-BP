/* The Switch's DSperate, checked on a PC: the code its recompiler makes for the console is run (a64_run.cpp) and must
 * play a game the way DSperate's interpreter does.
 *   recompiler_test ROM.nds [FRAMES] [PICTURES]
 * plays the ROM without the recompiler, then with it, pressing the same buttons, and compares every frame's picture and
 * sound and the DS's memory at the end; then once more after closing, for the code memory given back and taken again.
 * PICTURES names a folder for the last frames of each run (.ppm). */
#include "../code_memory.h"
#include "libretro.h"

#include <cstdarg>
#include <chrono>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <string>
#include <vector>

namespace pd_switch { extern int code_opened, code_closed; }

static bool jit;
static uint64_t now, heard; // this frame's picture, and its sound
static unsigned frame, width, height;
static std::vector<uint32_t> picture;

static uint64_t mix(uint64_t h, const void *data, size_t n) {
  const uint8_t *p = static_cast<const uint8_t *>(data);
  for (size_t i = 0; i < n; i++) h = (h ^ p[i]) * 0x100000001B3ull;
  return h;
}
static bool warned;
static void log_line(retro_log_level level, const char *fmt, ...) {
  char text[1024];
  va_list a;
  va_start(a, fmt);
  vsnprintf(text, sizeof text, fmt, a);
  va_end(a);
  warned = warned || (level == RETRO_LOG_WARN && strstr(text, "no JIT"));
  if (level >= RETRO_LOG_ERROR) fputs(text, stderr);
}
static bool environment(unsigned cmd, void *data) {
  switch (cmd) {
    case RETRO_ENVIRONMENT_GET_LOG_INTERFACE:
      static_cast<retro_log_callback *>(data)->log = log_line;
      return true;
    case RETRO_ENVIRONMENT_GET_VARIABLE: {
      retro_variable *v = static_cast<retro_variable *>(data);
      v->value = !strcmp(v->key, "dsperate_jit") ? (jit ? "enabled" : "disabled")
                 : !strcmp(v->key, "dsperate_frameskip") ? "disabled" : nullptr;
      return v->value != nullptr;
    }
    case RETRO_ENVIRONMENT_SET_PIXEL_FORMAT:
    case RETRO_ENVIRONMENT_SET_VARIABLES:
      return true;
    default:
      return false;
  }
}
static void video(const void *data, unsigned w, unsigned h, size_t pitch) {
  if (!data) return;
  width = w, height = h;
  picture.resize(w * h);
  for (unsigned y = 0; y < h; y++) {
    const uint32_t *line = reinterpret_cast<const uint32_t *>(static_cast<const char *>(data) + y * pitch);
    for (unsigned x = 0; x < w; x++) picture[y * w + x] = line[x] & 0xFFFFFF;
  }
  now = mix(now, picture.data(), picture.size() * 4);
}
static size_t audio(const int16_t *data, size_t n) {
  heard = mix(heard, data, n * 4);
  return n;
}
static void one_sample(int16_t, int16_t) {}
static void poll() {}
/* START, A and the bottom screen's middle, over and over: past titles and through menus. */
static int16_t input(unsigned port, unsigned device, unsigned, unsigned id) {
  if (port) return 0;
  const unsigned at = frame % 90;
  if (device == RETRO_DEVICE_JOYPAD)
    return (id == RETRO_DEVICE_ID_JOYPAD_START && at < 5) || (id == RETRO_DEVICE_ID_JOYPAD_A && at >= 30 && at < 35);
  if (device == RETRO_DEVICE_POINTER)
    return id == RETRO_DEVICE_ID_POINTER_PRESSED ? at >= 60 && at < 66 : id == RETRO_DEVICE_ID_POINTER_Y ? 0x4000 : 0;
  return 0;
}

struct Run {
  std::vector<uint64_t> frames, sound;
  uint64_t memory = 14695981039346656037ull;
  double seconds = 0;
};

static Run play(const char *rom, unsigned frames, bool with, const char *folder) {
  jit = with;
  warned = false;
  Run r;
  retro_init();
  retro_game_info game = {rom, nullptr, 0, nullptr};
  if (!retro_load_game(&game)) {
    fprintf(stderr, "can't load %s\n", rom);
    exit(2);
  }
  const auto t0 = std::chrono::steady_clock::now();
  for (frame = 0; frame < frames; frame++) {
    now = heard = 14695981039346656037ull;
    retro_run();
    r.frames.push_back(now);
    r.sound.push_back(heard);
  }
  r.seconds = std::chrono::duration<double>(std::chrono::steady_clock::now() - t0).count();
  r.memory = mix(r.memory, retro_get_memory_data(RETRO_MEMORY_SYSTEM_RAM), retro_get_memory_size(RETRO_MEMORY_SYSTEM_RAM));
  if (folder) {
    const std::string path = std::string(folder) + (with ? "/recompiler.ppm" : "/interpreter.ppm");
    if (FILE *f = fopen(path.c_str(), "wb")) {
      fprintf(f, "P6\n%u %u\n255\n", width, height);
      for (uint32_t p : picture) fputc(p >> 16 & 255, f), fputc(p >> 8 & 255, f), fputc(p & 255, f);
      fclose(f);
    }
  }
  retro_unload_game();
  retro_deinit();
  return r;
}

static int compare(const char *what, const Run &a, const Run &b) {
  size_t pictures = 0, sounds = 0, first = 0;
  for (size_t i = 0; i < a.frames.size(); i++) {
    // The first picture is drawn before the game sets any: two runs of the interpreter differ there too.
    const bool p = i && a.frames[i] != b.frames[i], s = a.sound[i] != b.sound[i];
    if ((p || s) && !pictures && !sounds) first = i;
    pictures += p, sounds += s;
  }
  if (pictures || sounds) {
    printf("FAIL %s: %zu pictures and %zu frames of sound of %zu differ, the first at %zu\n", what, pictures, sounds,
           a.frames.size(), first);
    return 1;
  }
  if (a.memory != b.memory) {
    printf("FAIL %s: the DS's memory differs after %zu frames\n", what, a.frames.size());
    return 1;
  }
  printf("ok   %s: %zu frames the same (%.1f s against %.1f s)\n", what, a.frames.size(), a.seconds, b.seconds);
  return 0;
}

int main(int argc, char **argv) {
  if (argc < 2) return 2;
  const unsigned frames = argc > 2 ? (unsigned)atoi(argv[2]) : 300;
  const char *folder = argc > 3 ? argv[3] : nullptr;
  retro_set_environment(environment);
  retro_set_video_refresh(video);
  retro_set_audio_sample(one_sample);
  retro_set_audio_sample_batch(audio);
  retro_set_input_poll(poll);
  retro_set_input_state(input);
  const Run want = play(argv[1], frames, false, folder);
  const Run got = play(argv[1], frames, true, folder);
  int bad = compare("recompiler", want, got);
  if (warned || pd_switch::code_opened != 1 || pd_switch::code_closed != 1) {
    printf("FAIL the recompiler didn't run once and close (%d opened, %d closed)\n", pd_switch::code_opened,
           pd_switch::code_closed);
    return 1;
  }
  const unsigned some = frames < 60 ? frames : 60;
  Run start = want;
  start.frames.resize(some);
  start.sound.resize(some);
  const Run again = play(argv[1], some, true, nullptr);
  start.memory = again.memory; // compared at another frame: the pictures and the sound are what's checked
  bad |= compare("opened again", start, again);
#ifdef _WIN32
  _putenv("PD_NO_CODE_MEMORY=1");
#else
  setenv("PD_NO_CODE_MEMORY", "1", 1);
#endif
  const Run without = play(argv[1], some, true, nullptr);
  start.memory = without.memory;
  bad |= compare("no code memory", start, without);
  if (!warned || pd_switch::code_opened != 2 || pd_switch::code_closed != 2) {
    printf("FAIL without code memory it should interpret (%d opened, %d closed)\n", pd_switch::code_opened,
           pd_switch::code_closed);
    bad = 1;
  }
  return bad;
}
