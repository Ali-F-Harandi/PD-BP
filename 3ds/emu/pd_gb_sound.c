// See pd_gb_sound.h.
#include "pd_gb_sound.h"

#include <string.h>

#include <mgba/core/blip_buf.h>
#include <mgba/core/core.h>
#include <mgba/internal/gb/gb.h>

#define SOURCE_RATE 131072  // a sample every 32 clocks
#define ROOM 0x2000         // the resamplers' room, in output samples
#define FRAME 4096          // samples before a frame nobody read is ended

static struct pd_gb_sound* attached;

struct pd_gb_sound* pd_gb_sound_of(const struct GBAudio* audio) {
    return attached && attached->audio == audio ? attached : NULL;
}

void pd_gb_sound_level(struct pd_gb_sound* s, int at, int left, int right) {
    if (left != s->level[0]) blip_add_delta(s->side[0], (unsigned) (s->clock + at), left - s->level[0]);
    if (right != s->level[1]) blip_add_delta(s->side[1], (unsigned) (s->clock + at), right - s->level[1]);
    s->level[0] = left;
    s->level[1] = right;
}

void pd_gb_sound_pass(struct pd_gb_sound* s, int samples) {
    s->clock += samples;
    if (s->clock < FRAME) return;
    // Nobody reads: past half the room what was made goes, the level kept.
    if (blip_samples_avail(s->side[0]) > ROOM / 2) {
        blip_clear(s->side[0]);
        blip_clear(s->side[1]);
    } else {
        blip_end_frame(s->side[0], (unsigned) s->clock);
        blip_end_frame(s->side[1], (unsigned) s->clock);
    }
    s->clock = 0;
}

bool pd_gb_sound_attach(struct pd_gb_sound* s, struct mCore* core, double rate) {
    memset(s, 0, sizeof *s);
    if (!*(const volatile bool*) &pd_gb_sound_patched || !core || core->platform(core) != mPLATFORM_GB) return false;
    s->side[0] = blip_new(ROOM);
    s->side[1] = blip_new(ROOM);
    if (!s->side[0] || !s->side[1]) {
        pd_gb_sound_detach(s);
        return false;
    }
    pd_gb_sound_set_rate(s, rate);
    s->audio = &((struct GB*) core->board)->audio;
    if (s->audio->timingFactor != 2 || s->audio->style == GB_AUDIO_GBA) {
        pd_gb_sound_detach(s);
        return false;
    }
    attached = s;
    return true;
}

void pd_gb_sound_detach(struct pd_gb_sound* s) {
    if (attached == s) attached = NULL;
    if (s->side[0]) blip_delete(s->side[0]);
    if (s->side[1]) blip_delete(s->side[1]);
    memset(s, 0, sizeof *s);
}

void pd_gb_sound_set_rate(struct pd_gb_sound* s, double rate) {
    if (!s->side[0] || rate <= 0) return;
    blip_set_rates(s->side[0], SOURCE_RATE, rate);
    blip_set_rates(s->side[1], SOURCE_RATE, rate);
    // mGBA's filter keeps 65368 / 65536 of itself a source sample (audio.c's FILTER): the same curve at this rate.
    double a = 0.0025668 * SOURCE_RATE / rate;
    s->ease = (int32_t) ((a - a * a / 2 + a * a * a / 6) * 65536 + 0.5);
}

int pd_gb_sound_read(struct pd_gb_sound* s, int16_t* out, int max) {
    if (!s->side[0]) return 0;
    if (s->clock) {
        blip_end_frame(s->side[0], (unsigned) s->clock);
        blip_end_frame(s->side[1], (unsigned) s->clock);
        s->clock = 0;
    }
    int n = blip_samples_avail(s->side[0]);
    if (n > max) n = max;
    if (n <= 0) return 0;
    for (int side = 0; side < 2; side++) {
        blip_read_samples(s->side[side], out + side, n, 1);
        int32_t cap = s->cap[side];
        const int32_t ease = s->ease;
        for (int16_t *p = out + side, *e = p + n * 2; p < e; p += 2) {
            int32_t v = *p - (cap >> 16);
            cap += v * ease;
            *p = (int16_t) (v > 32767 ? 32767 : v < -32768 ? -32768 : v);
        }
        s->cap[side] = cap;
    }
    return n;
}
