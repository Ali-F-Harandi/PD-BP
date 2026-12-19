// FF MUSIC > SPED-UP: the game's sound under fast-forward, averaged down to real time (a box filter), so it plays at its
// normal length and a higher pitch. Header only; ctr/main.c feeds every core's samples through it.
#ifndef PD_FFAUDIO_H
#define PD_FFAUDIO_H

#include <stddef.h>
#include <stdint.h>

#define PD_FFAUDIO_RATIO_MAX 8.0f

struct pd_ffaudio {
    float ratio;   // game samples per sample out, 1 = untouched
    float cur;     // the ratio the sample being summed started with
    float need;    // input weight still wanted for that sample
    float acc[2];
};

static inline void pd_ffaudio_reset(struct pd_ffaudio* f) {
    f->need = 0.0f;
    f->acc[0] = f->acc[1] = 0.0f;
}

static inline void pd_ffaudio_init(struct pd_ffaudio* f) {
    f->ratio = 1.0f;
    pd_ffaudio_reset(f);
}

// The ratio takes hold from the next sample out. Under 1.001 it is 1.
static inline void pd_ffaudio_set_ratio(struct pd_ffaudio* f, float ratio) {
    if (ratio < 1.001f) ratio = 1.0f;
    if (ratio > PD_FFAUDIO_RATIO_MAX) ratio = PD_FFAUDIO_RATIO_MAX;
    f->ratio = ratio;
    if (ratio == 1.0f) pd_ffaudio_reset(f);
}

static inline int16_t pd_ffaudio_clamp(float v) {
    int n = (int) (v < 0.0f ? v - 0.5f : v + 0.5f);
    return (int16_t) (n > 32767 ? 32767 : n < -32768 ? -32768 : n);
}

// `frames` stereo frames in; the averaged frames go to `out`, which holds at least frames + 1. Returns how many.
static inline size_t pd_ffaudio_push(struct pd_ffaudio* f, const int16_t* in, size_t frames, int16_t* out) {
    if (f->ratio == 1.0f) {
        for (size_t i = 0; i < frames * 2; i++) out[i] = in[i];
        return frames;
    }
    size_t made = 0;
    for (size_t i = 0; i < frames; i++) {
        if (f->need <= 0.0f) {
            f->cur = f->ratio;
            f->need = f->cur;
        }
        float l = (float) in[i * 2], r = (float) in[i * 2 + 1];
        if (f->need >= 1.0f) {
            f->acc[0] += l;
            f->acc[1] += r;
            f->need -= 1.0f;
            if (f->need > 1e-4f) continue;
            f->need = 0.0f;
            out[made * 2] = pd_ffaudio_clamp(f->acc[0] / f->cur);
            out[made * 2 + 1] = pd_ffaudio_clamp(f->acc[1] / f->cur);
            made++;
            f->acc[0] = f->acc[1] = 0.0f;
            continue;
        }
        // This input straddles two outputs: its first part finishes this one, the rest starts the next.
        float part = f->need, rest = 1.0f - part;
        out[made * 2] = pd_ffaudio_clamp((f->acc[0] + l * part) / f->cur);
        out[made * 2 + 1] = pd_ffaudio_clamp((f->acc[1] + r * part) / f->cur);
        made++;
        f->cur = f->ratio;
        f->acc[0] = l * rest;
        f->acc[1] = r * rest;
        f->need = f->cur - rest;
    }
    return made;
}

#endif
