// The Game Boy's sound for a weak device: the same channels as mGBA's gb/audio.c, but work only where one of them changes.
//
// mGBA 0.10.5 makes a sample every 32 clocks, 2194 a frame: each runs the four channels, mixes them and takes a step of
// a high-pass filter, whose output then moves on nearly every sample, so the resampler had 2194 steps a side a frame.
// Here the time of each channel's next change is known, the samples between are skipped, the resampler gets the raw
// level's real steps and the filter runs on what comes out (a quarter of the samples, the same curve).
// The channels' state is mGBA's to the bit, so a game reads the same and a savestate is the same
// (3ds/test/gb_core compares them); pd_gb_core.cmake puts pd_gb_sound.inc into a copy of mGBA's file.
#ifndef PD_GB_SOUND_H
#define PD_GB_SOUND_H

#include <stdbool.h>
#include <stdint.h>

struct blip_t;
struct GBAudio;
struct mCore;

struct pd_gb_sound {
    struct GBAudio* audio;      // the core's, while attached
    struct blip_t* side[2];
    int level[2];               // what each side's resampler stands at
    int clock;                  // samples since its frame began
    int32_t cap[2];             // the filter's state, 16.16
    int32_t ease;               // how far it moves per output sample, 16.16
};

// The sound of one Game Boy core, from its load to its end. False = not a Game Boy core, or no memory: mGBA's own is left on.
bool pd_gb_sound_attach(struct pd_gb_sound* s, struct mCore* core, double rate);
void pd_gb_sound_detach(struct pd_gb_sound* s);
void pd_gb_sound_set_rate(struct pd_gb_sound* s, double rate);
// Up to `max` stereo samples of what the core has made; returns how many.
int pd_gb_sound_read(struct pd_gb_sound* s, int16_t* out, int max);

// mGBA's side (pd_gb_sound.inc): the attached one for this core's audio, else NULL; a level at `at` samples from now; time passed.
extern const bool pd_gb_sound_patched; // only in the copy: with mGBA's own audio.c linked in too, the link fails
struct pd_gb_sound* pd_gb_sound_of(const struct GBAudio* audio);
void pd_gb_sound_level(struct pd_gb_sound* s, int at, int left, int right);
void pd_gb_sound_pass(struct pd_gb_sound* s, int samples);

#endif
