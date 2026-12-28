#include <cstddef>

// The three DS cores behind pk_nds.h: melonDS (pk_nds.cpp, pk_ndsm_*), DSperate (pk_nds_dsp.cpp, pk_ndsd_*) and BananaDS
// (bananads/pk_nds_bnd.cpp in libpkbananads.so, pk_ndsb_*), each with
// the same functions under its own prefix. pk_nds_core.cpp's pk_nds_* hand every call to the one that's up; the rest of
// the app never knows which (pk_nds_set_core picks it before pk_nds_init).
#pragma once

#include "pk_nds.h"
#include <stddef.h>
#include <string.h>
#ifdef __ANDROID__
#include <sys/system_properties.h>
#endif

// True when this ARM64 code runs translated on an x86 Android (an Intel Chromebook's ARC through houdini, an emulator's
// ndk_translation): the device's own ABI is x86. Every core's JIT takes deliberate faults in its compiled code for fast
// memory and patches the faulting instruction; the translator never sees the patch, and every DS game stayed on a white
// screen while it ran underneath (a Lenovo 500e Chromebook, 1.7.0; GBA fine). Fast memory is off there, the JIT kept.
// Header-only: libpkbananads.so has its own copy.
static inline bool pk_nds_abi_translated(void)
{
#if defined(__ANDROID__) && defined(__aarch64__)
    char abi[PROP_VALUE_MAX] = "";
    return __system_property_get("ro.product.cpu.abi", abi) > 0 && strncmp(abi, "x86", 3) == 0;
#else
    return false;
#endif
}

// X(return type, name, (parameters), (arguments)): the calls that go to the running core. pk_nds_core.cpp defines the
// public ones from it; both cores define theirs. The ones not here are the cores' own (pk_nds.h says which).
#define PK_NDS_CORE_CALLS(X) \
    X(void, set_keys, (uint32_t keys), (keys)) \
    X(void, touch, (bool down, int x, int y), (down, x, y)) \
    X(void, run_frame, (void), ()) \
    X(uint32_t*, top, (void), ()) \
    X(uint32_t*, bottom, (void), ()) \
    X(bool, set_top_out, (uint32_t* dst, size_t capBytes), (dst, capBytes)) \
    X(bool, used_top_out, (void), ()) \
    X(void, sync_top, (void), ()) \
    X(void, set_bottom_needed, (bool needed), (needed)) \
    X(int, read_audio, (int16_t* out, int maxFrames), (out, maxFrames)) \
    X(void, set_audio_rate, (double rate), (rate)) \
    X(bool, flush_save, (void), ()) \
    X(bool, save_read_only, (void), ()) \
    X(int, finish_save, (int maxFrames), (maxFrames)) \
    X(bool, save_state, (const char* path), (path)) \
    X(bool, load_state, (const char* path), (path)) \
    X(int, state_matches_save, (const char* path), (path)) \
    X(void, read, (uint32_t addr, uint8_t* dst, int len), (addr, dst, len)) \
    X(bool, write, (uint32_t addr, const uint8_t* src, int len), (addr, src, len)) \
    X(bool, code_write, (uint32_t addr, const uint8_t* src, int len), (addr, src, len)) \
    X(int, field_bits, (void), ()) \
    X(int, action, (int action, const uint32_t args[4]), (action, args)) \
    X(int, action_status, (int seq), (seq)) \
    X(bool, action_results, (int seq, uint32_t* out), (seq, out)) \
    X(void, item5_effect, (const uint32_t effect[6]), (effect)) \
    X(void, action_cancel, (void), ()) \
    X(void, set_wild_off, (bool off), (off)) \
    X(void, set_keep_start_menu, (bool on), (on)) \
    X(void, set_exp_share, (int mode, uint32_t mask), (mode, mask)) \
    X(void, set_level_cap, (int level), (level)) \
    X(void, set_always_catch, (bool on), (on)) \
    X(void, set_low_hp_quiet, (bool on), (on)) \
    X(void, set_easy_fishing, (bool on), (on)) \
    X(void, set_field_poison_quiet, (bool on), (on)) \
    X(void, set_hm_free, (bool on), (on)) \
    X(void, set_wild_pin, (int zone, int first, int count, const uint32_t* orig, int species, int min, int max), (zone, first, count, orig, species, min, max)) \
    X(void, set_wild_pin_writes, (int map, const uint32_t* triples, int n), (map, triples, n)) \
    X(int, wild_pin_state, (void), ()) \
    X(void, set_cpu_boost, (bool on), (on)) \
    X(bool, slot2_put, (const uint8_t* rom, size_t romLen, const uint8_t* save, size_t saveLen), (rom, romLen, save, saveLen)) \
    X(bool, slot2_in, (void), ()) \
    X(size_t, slot2_save, (uint8_t* out, size_t cap), (out, cap)) \
    X(void, set_smooth, (bool on), (on)) \
    X(void, set_battle_zoom, (int percent), (percent)) \
    X(int, set_cheats, (const uint32_t* words, int nWords, const int32_t* lengths, int nCheats), (words, nWords, lengths, nCheats)) \
    X(int, bgm, (void), ()) \
    X(int, bgm_state, (void), ()) \
    X(bool, music_start, (void), ()) \
    X(int, music_read, (int16_t* out, int maxFrames), (out, maxFrames)) \
    X(void, music_fade_out, (int frames), (frames)) \
    X(void, music_stop, (void), ()) \
    X(void, wide_enable, (bool on), (on)) \
    X(void, set_draw, (bool draw, bool drawNext), (draw, drawNext)) \
    X(bool, frame_drawn, (void), ()) \
    X(bool, wide_draw, (uint32_t* out, int x, int y, int w, int h), (out, x, y, w, h)) \
    X(int, wide_scene, (void), ()) \
    X(int, fade, (void), ()) \
    X(void, wide_window, (int x, int y, int w, int h), (x, y, w, h)) \
    X(void, set_scale, (int scale), (scale)) \
    X(int, scale, (void), ()) \
    X(bool, presented, (void), ()) \
    X(bool, gpu_frame_info, (int64_t timestamp, int32_t out[6]), (timestamp, out)) \
    X(bool, rom_code, (char out[5]), (out)) \
    X(int, rom_revision, (void), ()) \
    X(uint32_t, rom_size, (void), ()) \
    X(const uint8_t*, dtcm, (void), ())

#ifdef __cplusplus
// A save the game is writing gets to finish before the core stops (pk_nds*_finish_save), for at most its frames AND this
// long: on the main thread's pause (onPause waits for it) a DS game whose save never settles - a game that hung, Boundless
// Black 2's battle freeze - ran its 600 frames for 6-10 s and Android stopped the app (Crashlytics, 1.7.0 beta 1: ANRs
// in EmulatorEngine.stopWithSuspend).
#define PK_NDS_FINISH_SAVE_NANOS 2000000000LL
#include <chrono>
static inline bool pk_nds_finish_save_in_time(std::chrono::steady_clock::time_point start) {
    return std::chrono::steady_clock::now() - start < std::chrono::nanoseconds(PK_NDS_FINISH_SAVE_NANOS);
}

#endif

#ifdef __cplusplus
extern "C" {
#endif

#define PK_NDS_DECLARE(ret, name, params, args) ret pk_ndsm_##name params; ret pk_ndsd_##name params; ret pk_ndsb_##name params;
PK_NDS_CORE_CALLS(PK_NDS_DECLARE)
#undef PK_NDS_DECLARE

bool pk_ndsm_init(const char* romPath, const char* savePath, int sampleRate);
void pk_ndsm_deinit(void);
bool pk_ndsm_active(void);
// GAME CLOCK: melonDS's and DSperate's (pk_nds_set_clock_offset hands it to both, before either starts); BananaDS keeps
// the device's time.
void pk_ndsm_set_clock_offset(int64_t seconds);
void pk_ndsd_set_clock_offset(int64_t seconds);
// The game's own code has crashed (pk_nds_game_crashed): melonDS and DSperate say.
int pk_ndsm_game_crashed(void);
int pk_ndsd_game_crashed(void);
// melonDS: the console language its firmware boots the next game with (pk_nds_set_language).
void pk_ndsm_set_language(int language);
// DSperate's and BananaDS's: the same, in their own generated firmware (a game that reads the chip, not the RAM copy:
// Mystery Dungeon's European carts started in English there, Discord, 1.7.1-beta.4).
void pk_ndsd_set_language(int language);
void pk_ndsb_set_language(int language);
// melonDS's main RAM and its mask: the DS companion reads the game's save out of it.
const uint8_t* pk_ndsm_main_ram(void);
uint32_t pk_ndsm_main_ram_size(void);
// melonDS's cart save memory as it is now (what a libretro frontend reads for RETRO_MEMORY_SAVE_RAM).
const uint8_t* pk_ndsm_save_data(void);
uint32_t pk_ndsm_save_length(void);
// A state in memory (the file's bytes): its length, written to [out] when it fits [cap] (NULL: the length alone; 0: failed).
size_t pk_ndsm_state_mem(uint8_t* out, size_t cap);
// Such a state loaded with the battery save the console holds now kept: a libretro frontend owns the save file.
bool pk_ndsm_load_state_mem_keeping_save(const uint8_t* data, size_t len);
bool pk_ndsd_init(const char* romPath, const char* savePath, int sampleRate);
void pk_ndsd_deinit(void);
bool pk_ndsd_active(void);
bool pk_ndsb_init(const char* romPath, const char* savePath, int sampleRate);
void pk_ndsb_deinit(void);
bool pk_ndsb_active(void);
// BananaDS keeps its own copy of the field read (its library's): WILD ENCOUNTERS' rates go to it too.
void pk_ndsb_set_wild_rates(const int32_t* triples, int n);
// ... and which screen is the main one (pk_nds_main_first).
void pk_ndsb_main_first(bool on);
// ... and the HMs the bag holds, for its own NO HMS NEEDED (pk_nds_set_hm_owned).
void pk_ndsb_set_hm_owned(uint32_t mask);
// The HMs the bag holds as pk_nds_set_hm_owned last said (DSperate's NO HMS NEEDED, in libpokedaisy with melonDS's).
uint32_t pk_nds_hm_owned(void);
// ... and a game kit's DS cart (pk_nds_field_set_kit).
void pk_ndsb_set_kit_port(int base, const char* code, int revision, const uint32_t* words, int count);
// ... and a game kit's Boundless Black 2 build (pk_nds_field_set_kit_arm9).
void pk_ndsb_set_kit_arm9(uint32_t size, uint32_t offset);
// DS RESOLUTION's window goes to BananaDS too (it puts its hires frames there itself); takes the reference.
struct ANativeWindow;
void pk_ndsb_set_window(struct ANativeWindow* window);

// The magic word each core's states start with (pk_nds_state_matches_save tells another core's state from its own).
#define PK_NDS_STATE_MAGIC_MELONDS 0x53444B50u   // "PKDS"
#define PK_NDS_STATE_MAGIC_DSPERATE 0x50444B50u  // "PKDP"
#define PK_NDS_STATE_MAGIC_BANANADS 0x42444B50u  // "PKDB"

#ifdef __cplusplus
}
#endif
