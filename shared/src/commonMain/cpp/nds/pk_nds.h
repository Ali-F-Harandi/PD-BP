// The app's Nintendo DS cores behind a small C interface, which pokedaisy_jni.c calls when the loaded ROM is a DS
// cart (pk_nds_is_rom): melonDS (pk_nds.cpp) or DSperate (pk_nds_dsp.cpp, for devices too slow for melonDS), picked
// by pk_nds_set_core before pk_nds_init (pk_nds_core.cpp passes each call to the one that's up). One DS at a time,
// owned by the emu thread like the mGBA core; pk_nds_read is the only call other threads make, under
// pokedaisy_jni.c's core lock. DS RESOLUTION's calls only melonDS has: on DSperate they do nothing and
// report off.
#pragma once

#include <stdbool.h>
#include <stddef.h>
#include <stdint.h>

#ifdef __cplusplus
extern "C" {
#endif

#define PK_NDS_W 256
#define PK_NDS_H 192

// Whether the file at path has a DS cart header (the Nintendo logo's CRC at 0x15C).
bool pk_nds_is_rom(const char* path);

#define PK_NDS_CORE_MELONDS 0
#define PK_NDS_CORE_DSPERATE 1
#define PK_NDS_CORE_BANANADS 2
// The core the next pk_nds_init starts (PK_NDS_CORE_*; melonDS until told otherwise). Emu thread, no DS up.
void pk_nds_set_core(int core);
// The core that's up, or -1 with no DS game.
int pk_nds_core(void);
// The console's language for the next pk_nds_init (the DS firmware's: 0 Japanese, 1 English, 2 French, 3 German,
// 4 Italian, 5 Spanish; -1 = leave the generated firmware's English). A European cart with several languages shows the
// one the console is set to: they all came up in English (Discord, 2026-12-04: Mystery Dungeon on a French setup).
void pk_nds_set_language(int language);

// Boots the ROM at romPath (FreeBIOS, generated firmware: no BIOS / firmware files) with the save at savePath
// (read if it exists, written each time the game saves; NULL = none), audio resampled to sampleRate.
bool pk_nds_init(const char* romPath, const char* savePath, int sampleRate);
void pk_nds_deinit(void);
bool pk_nds_active(void);

// The GBA game in the DS's Slot 2 from the next pk_nds_init on (its ROM and its save's bytes, copied; saveLen 0 = no save;
// NULL = the slot empty). Its save's file is the host's: nothing here writes it (pk_nds_slot2.h).
void pk_nds_set_slot2(const uint8_t* rom, size_t romLen, const uint8_t* save, size_t saveLen);
// Whether a GBA game is in the slot.
bool pk_nds_slot2_in(void);
// The GBA save as the game left it, once: its length, or 0 while there's nothing new to store. Only what the game wrote,
// after it's done and its own save is on the disk; for the host to store by its rules. Emu thread, between frames, and
// after pk_nds_finish_save.
size_t pk_nds_slot2_save(uint8_t* out, size_t cap);

// GBA key bits 0-9 (A .. L, as MgbaCore.Key) plus X (bit 10) and Y (bit 11); 1 = held.
void pk_nds_set_keys(uint32_t keys);
// The stylus on the bottom screen at (x, y) in DS pixels, or lifted (down = false).
void pk_nds_touch(bool down, int x, int y);
void pk_nds_run_frame(void);

// Each screen's last frame, PK_NDS_W x PK_NDS_H, RGBA8888 bytes (mGBA's color_t layout). Emu thread, between frames.
uint32_t* pk_nds_top(void);
uint32_t* pk_nds_bottom(void);
// Optional caller-owned output buffer for zero-copy top-screen RGBA conversion (NULL restores the core's own buffer).
// Returns true if the active core accepted the direct output buffer. Emu thread.
bool pk_nds_set_top_out(uint32_t* dst, size_t capBytes);
// True if the last frame's top screen was written directly into the buffer set via pk_nds_set_top_out. Emu thread.
bool pk_nds_used_top_out(void);
// Ensures pk_nds_top() holds the last frame's top screen pixels (for occasional CPU readers like thumbnails/watch). Emu thread.
void pk_nds_sync_top(void);
// Tells the core whether any view is currently displaying the bottom screen (false lets the core skip hidden bottom work). Emu thread.
void pk_nds_set_bottom_needed(bool needed);
// Counts the bottom screen's changes: compared with the frame it last saw each time it's asked, and bumped when it differs.
// Ask once per frame, after pk_nds_run_frame (emu thread): an unchanged number = the same picture, nothing to copy or redraw.
// The same for every DS core (it reads pk_nds_bottom), on Android and iOS.
uint32_t pk_nds_bottom_changes(void);

// Up to maxFrames interleaved L/R s16 frames of audio from the last run frame; returns the frames copied.
int pk_nds_read_audio(int16_t* out, int maxFrames);
// Samples per emulated second the audio is resampled to (EmulatorEngine's vsync pacing).
void pk_nds_set_audio_rate(double rate);

// Writes a save the game made (or is still making) to the file. Returns whether one was pending.
bool pk_nds_flush_save(void);
// The save file can't be written (opened read-only, or one that can't be made): the game plays, nothing it saves is kept.
bool pk_nds_save_read_only(void);
// Runs frames until the game's save writes have been quiet for a while, at most maxFrames; returns the frames run.
int pk_nds_finish_save(int maxFrames);

bool pk_nds_save_state(const char* path);
bool pk_nds_load_state(const char* path);
// 1 = the save inside the state at path is the save file as it is now, 0 = it isn't, -1 = can't tell, 2 = the state is
// the other DS core's (it won't load: each core reads only its own).
int pk_nds_state_matches_save(const char* path);

// Reads len bytes at addr: main RAM (0x02000000-0x023FFFFF, mirrored as the DS does), shared WRAM, the ARM9's
// other memory through its bus, or the cart's ROM file at 0x08000000 + offset (DS carts aren't memory mapped).
// Any thread, under the caller's core lock.
void pk_nds_read(uint32_t addr, uint8_t* dst, int len);
// Writes main RAM only (false for any other address). Emu thread, between frames.
bool pk_nds_write(uint32_t addr, const uint8_t* src, int len);

// The field read's PK_FIELD_* / PK_NDS_FIELD_* bits for this frame (pk_nds_field.h); 0 for a cart it has no table for.
// Emu thread, between frames.
int pk_nds_field_bits(void);
// The game's own functions (pk_nds_call.h): posts PkNdsAction [action] with its four arguments for the next frame - 0 when the field isn't free,
// else the job's number - and how that job did (1 ran, 0 waiting, -1 never will). Emu thread, between frames.
int pk_nds_action(int action, const uint32_t args[4]);
int pk_nds_action_status(int seq);
// The job's results once it ran (PK_NDS_MAX_RESULTS words), false if it hasn't.
bool pk_nds_action_results(int seq, uint32_t* out);
// Gen 5's USE effect for the next ITEM action (pk_nds_call.h's PkNdsItem5Effect: heal, healDiv, revive, statusMask, pp,
// ppAll). Emu thread.
void pk_nds_item5_effect(const uint32_t effect[6]);
// Cancels and unhooks any armed pending job immediately (before saving state, rewinding, or teardown). Emu thread.
void pk_nds_action_cancel(void);
// WILD ENCOUNTERS OFF: no random encounters (the field read holds the map's grass / surf rates at 0). Emu thread.
void pk_nds_set_wild_off(bool off);
/** Code of ours into the game (INSTANT TEXT, DsInstantText.kt): main RAM or the spare ITCM (0x01FFC000..), and the JIT
 * told, so a block it compiled from there is compiled again: every DS core's recompiler. Emu thread. */
bool pk_nds_code_write(uint32_t addr, const uint8_t* src, int len);
/** DS LAYOUT floats the X menu: it comes back after a menu screen left by touch (the game closes it then). */
void pk_nds_set_keep_start_menu(bool on);
/** EXP SHARE (Gen 4 / Gen 5, every DS core): 0 off, 1 SPLIT, 2 FULL EXP; [mask] the party slots that aren't eggs. Emu thread. */
void pk_nds_set_exp_share(int mode, uint32_t mask);
/** LEVEL CAP (Platinum, HG / SS, Black / White / Black 2 / White 2 US; every DS core): 1..99, 0 = none. Emu thread. */
void pk_nds_set_level_cap(int level);
/** ALWAYS CATCH (Platinum US rev 1, HeartGold / SoulSilver US, Black / White / Black 2 / White 2 US / Europe; every DS core): every ball thrown at a wild Pokémon catches it. Emu thread. */
void pk_nds_set_always_catch(bool on);
/** LOW HP BEEP off (Platinum US rev 1, HeartGold / SoulSilver US, Black / White / Black 2 / White 2 US / Europe; every DS core): no low-HP sound in battles while [on]. Emu thread. */
void pk_nds_set_low_hp_quiet(bool on);
/** EASY FISHING (Black / White / Black 2 / White 2 US / Europe; every DS core): every cast gets a bite where something lives. Emu thread. */
void pk_nds_set_easy_fishing(bool on);
/** FIELD POISON off (Platinum US rev 1, HeartGold / SoulSilver US; every DS core): no poison damage while walking while [on]. Emu thread. */
void pk_nds_set_field_poison_quiet(bool on);

/** NO HMS NEEDED (Platinum / HG / SS, Black / White / Black 2 / White 2; every DS core): the party move checks' hooks in or out, after every frame. */
void pk_nds_set_hm_free(bool on);
/** NO HMS NEEDED's Gen 5 gate: the HMs the bag holds (bit i = HM0i+1; Gen 4 ignores it). Any thread. */
void pk_nds_set_hm_owned(uint32_t mask);
/** DS CPU BOOST: the ARM9 at twice the DS's clock (fewer of a game's own slow frames). Emu thread, between frames. */
void pk_nds_set_cpu_boost(bool on);
/** DS 60 FPS (melonDS: pk_nds_smooth.cpp, DSperate: pk_nds_dsp_smooth.cpp): the 30 fps 3D's in-between scenes, EXPAND's margins too. Emu thread,
 * between frames. */
void pk_nds_set_smooth(bool on);
/** BATTLE ZOOM (melonDS and DSperate): a Gen 5 battle's 3D drawn [percent] / 100 times further back (100 = the game's own; the
 * boxes and menus, 2D, stay as they are), eased in and out. Emu thread, between frames. */
void pk_nds_set_battle_zoom(int percent);
/** GAME CLOCK: the DS clock [seconds] off the device's, from now and at every boot / state load (melonDS and DSperate:
 * BananaDS keeps the device's time). Any thread before the game starts; the emu thread while it runs. */
void pk_nds_set_clock_offset(int64_t seconds);
/** The game has crashed: for half a second its code has run in places with none, or stood in the abort handler. 0 = no,
 * 1 = yes, 2 = yes, within a second of the start or a state load (pk_api_game_crashed's numbers). BananaDS
 * doesn't say. Emu thread. */
int pk_nds_game_crashed(void);
// Action Replay DS codes into melonDS's AREngine (it runs them on the ARM7's VBlank), replacing the ones before:
// [lengths] words of [words] per cheat, [nCheats] cheats (0 = none). The count loaded; -1 with no DS game. Emu thread.
int pk_nds_set_cheats(const uint32_t* words, int nWords, const int32_t* lengths, int nCheats);
// This host's main picture takes the stylus too: a game played on the DS's lower screen (Pokemon Conquest) is handed out
// with that one as pk_nds_top, the one EXPAND widens (pk_nds_field_main_first). Before a game starts.
void pk_nds_main_first(bool on);
// The cart's grass / surf rates by map header id, [map, grass, surf] x n (pk_nds_field_set_rates). Emu thread.
void pk_nds_set_wild_rates(const int32_t* triples, int n);
// A hack's own code in the ITCM our jobs borrow (Boundless Black 2's), [len] bytes from [addr] as its cart has them: put back
// after every job and over a loaded state's (pk_nds_call_keep_itcm). [len] 0 = none. Emu thread.
void pk_nds_keep_itcm(uint32_t addr, const uint8_t* bytes, uint32_t len);
// WILD PIN (Gen 5, every DS core): zone [zone]'s slots [first] .. + [count] held as [species] at [min]..[max] (pk_nds_field_set_wild_pin;
// [zone] -1 takes it out); its state (pk_nds_field_wild_pin_state). Emu thread.
void pk_nds_set_wild_pin(int zone, int first, int count, const uint32_t* orig, int species, int min, int max);
int pk_nds_wild_pin_state(void);
// WILD PIN (Gen 4, every DS core): map [map]'s loaded table rewritten by [n] (offset | width << 16 | check << 24, orig, value)
// triples (pk_nds_field_set_wild_pin_writes). Emu thread.
void pk_nds_set_wild_pin_writes(int map, const uint32_t* triples, int n);
// OTHER VERSION: [map, offset, own species, other species] x n (pk_nds_field_set_other_version; 0 = a game without it),
// on or off. Emu thread.
void pk_nds_set_other_version(const int32_t* quads, int n, int on);
// A game kit's DS cart, its port row (pk_nds_field_set_kit: base 0 clears it), for every core's field read. Before the
// game starts (no core needs to be up). 0 = refused.
int pk_nds_set_kit_port(int base, const char code[4], int revision, const uint32_t* words, int count);
// A Boundless Black 2 build the native side has no row for (a game kit's, or one the app read off the cart): its header's
// ARM9 size and offset, for every core's header check (pk_nds_field_set_kit_arm9; size 0 clears it). Before the game starts.
void pk_nds_set_kit_arm9(uint32_t size, uint32_t offset);

// STEADY FF music (pk_nds_music.h). The song the game is playing (its sound system's current BGM id; 0 = none or a fade
// to the next), -1 for a cart whose sound system isn't mapped. Emu thread.
int pk_nds_bgm(void);
// Whether the song can be copied now, and its player's state (pk_nds_bgm_settle in pk_nds_field.h): -1 not yet (a
// fade runs, or the song's player is paused / missing), else a state a running copy compares (another = copy again).
int pk_nds_bgm_state(void);
// Starts the music copy from the game as it is now; false if it couldn't. Emu thread, between frames.
bool pk_nds_music_start(void);
// One frame (1/60 s) of the copy's audio (stereo) into out, at most maxFrames; returns the frames written.
int pk_nds_music_read(int16_t* out, int maxFrames);
// The same for a host playing it: a copy that plays nothing while the game has a song is taken again (pk_nds_music_watch.h).
int pk_nds_music_play(int16_t* out, int maxFrames);
// Fades the copy out over frames frames (the game fading its song before the next).
void pk_nds_music_fade_out(int frames);
// Stops the copy (kept for the next start).
void pk_nds_music_stop(void);

// EXPAND (pk_nds_wide.h) on or off: the overworld's 3D drawn past the screen's edges (as far as the window needs). Emu thread.
void pk_nds_wide_enable(bool on);
// Whether the coming frame / the one after it are shown (fast-forward runs several a refresh and shows the last): an
// unseen frame skips the screens' conversion and EXPAND's composing, and EXPAND's slices are drawn only before a seen
// one. Both true by default. Emu thread, before pk_nds_run_frame.
void pk_nds_set_draw(bool draw, bool drawNext);
// Whether the last pk_nds_run_frame drew its frame: not when pk_nds_set_draw said so, nor when the frame before it
// promised it wouldn't be seen (drawNext false) - its 3D was never rendered. An undrawn frame leaves the screens and
// EXPAND's frame as the last drawn one left them. Emu thread.
bool pk_nds_frame_drawn(void);
// After pk_nds_run_frame: the window [x, x + w) x [y, y + h) of the last frame into out (w x h RGBA words) - the
// margins black off the overworld. Returns false when EXPAND is off. Emu thread.
bool pk_nds_wide_draw(uint32_t* out, int x, int y, int w, int h);
// The camera's scene (WideCamera.SCENE_*) from the field read: field, text box, a menu screen, off (a battle, no map).
int pk_nds_wide_scene(void);
/** Both engines' master brightness while it fades towards black or white (mode 1 / 2): its factor 0-16, engine A (the top
 * screen) in bits 0-7, B in bits 8-15; 0 = no fade. The games fade between two screens this way. Emu thread. */
int pk_nds_fade(void);
// The camera's window (pkWideSetView), so the slices draw only what it shows.
void pk_nds_wide_window(int x, int y, int w, int h);

// DS RESOLUTION (pk_nds_gl.h): the 3D at [scale] times the DS's (2-8, on the GPU) or the DS's own (1, the software
// renderer, pixel for pixel). Taken before the next frame runs. Emu thread.
void pk_nds_set_scale(int scale);
// Optional host hooks to release/re-acquire the DS memory lock during post-frame presentation/audio/save flush.
void pk_nds_set_mem_lock(void (*lock)(void), void (*unlock)(void));
// The scale in effect (1: software - asked for, or the GPU path isn't available).
int pk_nds_scale(void);
// Whether the GPU path can run here: -1 not tried yet, 0 no, 1 yes.
int pk_nds_gpu_supported(void);
// melonDS's own (false on the other cores): the GPU path waits for the GPU every frame, because the game keeps capturing
// the 3D (two screens of 3D, motion blur), so the 3D is read back at the next frame's first line. The CPU and GPU then
// take turns, the GPU never looks busy, and Adreno's governor keeps it at its lowest clock (Boundless Black 2's title:
// 37 fps at 2x and DS RESOLUTION 4x on a Thor, 125 MHz of 680). The engine asks for full clocks meanwhile
// (GpuClocks.kt). Emu thread, after a frame.
bool pk_nds_gpu_waits(void);
// melonDS's own: what the GPU path's picture was made of, one line for a bug report ([out] empty on the CPU path and the
// other cores). Emu thread, after a frame.
void pk_nds_describe_picture(char* out, int cap);
// Whether the last frame went out through the GPU path (into the window pk_nds_gl_set_window gave it); otherwise the
// screen shows pk_nds_top (in GPU mode its 1x copy). Emu thread.
bool pk_nds_presented(void);
// The GPU path's frame presented at [timestamp]: its window (x, y, w, h in DS pixels) and texel size into out[6].
bool pk_nds_gpu_frame_info(int64_t timestamp, int32_t out[6]);
#ifdef __ANDROID__
// The game screen's window for the GPU path's frames (EmulatorView's SurfaceTexture), or NULL; takes the reference.
// Any thread, with or without a DS up.
struct ANativeWindow;
void pk_nds_set_window(struct ANativeWindow* window);
#endif
#ifdef __APPLE__
// iOS (ANGLE Metal): retains and returns the latest GPU-composited IOSurfaceRef, writing window x, y, w, h in DS
// pixels and texel size ow, oh into out[6], a generation-qualified lease token into *outToken, and (when GPU
// shared-event sync is active) a +1 retained id<MTLSharedEvent> into *outSharedEvent (caller releases) and its wait
// value into *outSignalValue (otherwise NULL / 0). Pair every non-null return with pk_nds_iosurface_release(token).
// Emu thread.
void* pk_nds_iosurface_acquire(int32_t out[6], int64_t* outToken, void** outSharedEvent, uint64_t* outSignalValue);
// Releases a lease token acquired by pk_nds_iosurface_acquire. Safe from any thread; stale generations are ignored.
void pk_nds_iosurface_release(int64_t token);
// Disables the GPU path after a persistent Metal/IOSurface wrap failure and falls back to 1x software 3D. Emu thread.
void pk_nds_gpu_disable(void);
#endif

// The cart header's 4-letter game code (CPUE for Platinum) into out[5], and its revision byte.
bool pk_nds_rom_code(char out[5]);
int pk_nds_rom_revision(void);
uint32_t pk_nds_rom_size(void);
// Diagnostic: true when the loaded melonDS ROM is backed by MAP_PRIVATE mmap rather than the heap fallback.
bool pk_nds_rom_is_mmap(void);
// The ARM9's data TCM (16 KB), RetroAchievements' $1000000; NULL with no DS up. Emu thread.
const uint8_t* pk_nds_dtcm(void);

#ifdef __cplusplus
}
#endif
