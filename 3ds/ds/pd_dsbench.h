// The DS spike's benchmark (docs/plans/3ds-ds-games.md, A0): DSperate's core runs a DS game with no screen or sound
// and reports how long its frames take and where the time went. The same code runs on the New 3DS (the dev build's
// `pdlink dsbench`) and on a desktop (pd_dsbench_host), so the console's frames can be checked against the desktop's by
// their hashes.
#ifndef PD_DSBENCH_H
#define PD_DSBENCH_H

#include <stdint.h>

#ifdef __cplusplus
extern "C" {
#endif

struct pd_dsbench_args {
    const char* rom;
    const char* save;     // the battery save loaded before the first frame; NULL for none
    const char* stateIn;  // a DSperate state to start from; NULL boots the game
    const char* stateOut; // where to write a state after the last frame; NULL for none
    const char* keys;     // a key script run from the first frame (lines "wait N", "hold A+START N", "touch X Y N")
    const char* report;   // the text report, appended to
    const char* shot;     // the last frame's screens as <shot>.ppm (both, stacked); NULL for none
    int frames;           // timed frames
    int warmup;           // the first frames, not timed (the script runs through them and on into the timed ones)
    int hashEvery;        // a frame hash into the report every N timed frames; 0 for none
    int cores;            // what DSperate is told the host has: 1 draws the 3D on the emulation thread
    int romSlots;         // the streamed cart's 32 KB chunks in memory
    int profile;          // 1: DSperate's stage timers (a little slower)
    volatile int* cancel; // set to stop between frames; may be NULL
    void (*progress)(void* ctx, int frame, int total, double ms); // every 30 frames; may be NULL
    // A memory line into the report at each stage ("memory: <stage>: ..."); may be NULL.
    void (*memory)(void* ctx, char* out, int len);
    void* ctx;
};

// 0 on success; otherwise the report says why.
int pd_dsbench_run(const struct pd_dsbench_args* a);

// FNV-1a over both screens' pixels (DSperate's 0xAARRGGBB words), as the report prints it.
uint32_t pd_dsbench_hash(const uint32_t* top, const uint32_t* bottom);

#ifdef __cplusplus
}
#endif

#endif
