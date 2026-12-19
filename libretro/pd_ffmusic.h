/* FF MUSIC STEADY on the desktop: each song the game plays, recorded alone on a second, private mGBA session and cut
 * where the m4a sound engine itself loops (the app's FfMusicRenderer, M4aSongs, FfMusicKey, M4aLoopWatch,
 * M4aLoopSplice, in C), so fast-forward can play it at its real speed.
 *
 * The recorder (pd_ffmusic.c) needs mGBA and lives in the mGBA core (pokedaisy_gbc_libretro), which exports it; the armGBA
 * core finds it there at run time (pd_ffmusic_client.c), so the two emulators are never linked together. A song's clip is
 * one file, <dir>/song_<header offset, 7 hex digits>.pdfm: a 16-byte head ("PDFM", rate, intro frames, loop frames), then
 * the intro (from the song's first note to the loop's cut) and the loop, interleaved stereo s16 at the core's rate.
 * GPL-3.0 (see NOTICE). */
#ifndef PD_FFMUSIC_H
#define PD_FFMUSIC_H

#include <stddef.h>
#include <stdint.h>

#if defined(_WIN32)
#define PD_FFM_API __declspec(dllexport)
#else
#define PD_FFM_API __attribute__((visibility("default")))
#endif

#ifdef __cplusplus
extern "C" {
#endif

struct pd_ffm;

/* Starts the recorder for this ROM (copied) on a thread of its own: [rate] the core's audio rate, [dir] the folder its
 * clips go in (made if missing). NULL when the ROM's sound engine isn't one it knows. */
PD_FFM_API struct pd_ffm* pd_ffm_open(const void* rom, size_t size, int rate, const char* dir);
PD_FFM_API void pd_ffm_close(struct pd_ffm* f);
/* The song whose header is at ROM offset [header] (FfMusicKey) is heard now: recorded next, unless it has a clip. */
PD_FFM_API void pd_ffm_request(struct pd_ffm* f, uint32_t header);
/* Its clip: 1 there (its file is whole), 0 still coming, -1 never (not in the song table, ends by itself, or kept
 * getting interrupted): SPED-UP then. */
PD_FFM_API int pd_ffm_state(struct pd_ffm* f, uint32_t header);
/* For tests: the header of the song table's song [id] (M4aSongs' ids), 0 if none. */
uint32_t pd_ffm_header_of(struct pd_ffm* f, int id);

/* The live game's BGM song header (ROM offset), from SOUND_INFO_PTR's player chain (FfMusicKey.current), or 0 when
 * nothing plays. [read] fills [n] bytes at a bus address, returns nonzero on success. */
typedef int (*pd_ffm_read_fn)(void* ctx, uint32_t addr, void* out, int n);
uint32_t pd_ffm_live_key(pd_ffm_read_fn read, void* ctx);

/* The Game Boy games (the app's Gen1Music, Gen1MusicRenderer, Gen1LoopWatch): Red / Blue / Yellow's engine and Crystal's,
 * a song played from its parked main loop by the game's own PlayMusic and cut where its channels' state comes round. Its
 * key: 0x0F000000 | bank << 8 | id. NULL / 0 for a cart it doesn't know (by its file's SHA-1, lowercase hex). Not
 * exported: a Game Boy game runs on the mGBA core itself. */
struct pd_ffm_gb;
const struct pd_ffm_gb* pd_ffm_gb_tables(const char* sha1);
uint32_t pd_ffm_gb_key(const struct pd_ffm_gb* t, pd_ffm_read_fn read, void* ctx);
struct pd_ffm* pd_ffm_open_gb(const void* rom, size_t size, int rate, const char* dir, const struct pd_ffm_gb* gb);

/* A clip read back: [pcm] intro then loop, interleaved stereo. */
struct pd_ffm_clip {
    int16_t* pcm;
    uint32_t introFrames, loopFrames;
    int rate;
};
int pd_ffm_clip_load(const char* dir, uint32_t header, struct pd_ffm_clip* out);
void pd_ffm_clip_free(struct pd_ffm_clip* c);
/* The clip file's path. */
void pd_ffm_clip_path(const char* dir, uint32_t header, char* out, size_t n);

#ifdef __cplusplus
}
#endif

#endif
