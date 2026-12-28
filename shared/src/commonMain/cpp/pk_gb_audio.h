#pragma once

// mGBA's volume for a Game Boy game (its full one is 0x100): there the GB mixer overflows its int16 in loud passages.
#define PK_GB_VOLUME 0x80

#include <stdbool.h>
#include <stdint.h>

#include <mgba/core/core.h>
#include <mgba/core/interface.h>

/** Where a Pokémon game's sound engine says which hardware channels its sound effects hold: four bytes from [flags],
 * [stride] apart, one per channel, an effect on it while (byte & [mask]). [alarm]: the low-HP alarm's byte (bit 7 =
 * on), played on the first channel with no effect flagged; 0 = none known. Bus addresses in C000-CFFF. */
struct pk_gb_effects {
    uint16_t flags, stride, alarm;
    uint8_t mask;
};

/** A Game Boy core's sound, resampled here instead of by the blip_buf hookup in mGBA 0.10.5's GB core: see
 * pk_gb_audio.c. Zeroed = off (a GBA core, or no core). */
struct pk_gb_audio {
    struct mAVStream stream;            // first: the core's callbacks get this pointer back
    struct blip_t* left;
    struct blip_t* right;
    int16_t lastLeft, lastRight;
    unsigned clock;                     // samples in since the last blip frame ended
    unsigned dropped;                   // samples let go because nothing read them (a full buffer)
    struct mCore* core;
    struct pk_gb_effects effects;       // pk_gb_audio_effects_only; flags 0 = every channel heard
};

/** Takes [core]'s samples from now on, resampled to [rate] a second; false (and nothing done) for a core that isn't
 * the Game Boy's. */
bool pk_gb_audio_attach(struct pk_gb_audio* a, struct mCore* core, double rate);
/** Gives [core] its own audio back and frees the buffers ([core] may be NULL once it's gone). */
void pk_gb_audio_detach(struct pk_gb_audio* a, struct mCore* core);
/** Samples out per emulated second (the vsync pacing's rate control moves it a little). */
void pk_gb_audio_set_rate(struct pk_gb_audio* a, double rate);
/** Up to [max] stereo frames into [out] (interleaved); how many. */
int pk_gb_audio_read(struct pk_gb_audio* a, int16_t* out, int max);
/** Leaves the music out of the mix from now on: only the channels [effects] says a sound effect holds are heard.
 * NULL, zero flags or an address outside C000-CFFF = everything again. The game itself runs on unchanged. */
void pk_gb_audio_effects_only(struct pk_gb_audio* a, const struct pk_gb_effects* effects);
