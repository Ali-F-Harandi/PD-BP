// Put at the end of a copy of mGBA's gb/audio.c (pd_gb_core.cmake), in its GBAudioSample's and _sample's place: those
// stay as mgbaAudioSample / mgbaSample, for a core whose sound nobody took (pd_gb_sound.h).
#include "pd_gb_sound.h"

const bool pd_gb_sound_patched = true;

static void level(struct GBAudio* audio, struct pd_gb_sound* sound, int at) {
    int16_t left = 0, right = 0;
    GBAudioSamplePSG(audio, &left, &right);
    pd_gb_sound_level(sound, at, (left * audio->masterVolume * 6) >> 7, (right * audio->masterVolume * 6) >> 7);
}

// Every sample due by `timestamp` (the rest of the batch of 32 at most), as mGBA's loop has it. No register can change
// within them: each write brings the sound up to its own moment first.
static void GBAudioSample(struct GBAudio* audio, int32_t timestamp) {
    struct pd_gb_sound* sound = pd_gb_sound_of(audio);
    enum { interval = 32 * 2 }; // a Game Boy's (timingFactor 2): the console's CPU has no divide
    if (!sound) {
        mgbaAudioSample(audio, timestamp);
        return;
    }
    const int32_t start = audio->lastSample + audio->sampleIndex * interval;
    const int32_t due = timestamp - start;
    if (due < interval) return;
    int count = (int) ((unsigned) due / interval);
    if (count > GB_MAX_SAMPLES - audio->sampleIndex) count = GB_MAX_SAMPLES - audio->sampleIndex;

    // The first one mGBA's way, whatever was waiting; then each channel's next change, from `start`.
    GBAudioRun(audio, start, 0x1F);
    level(audio, sound, 0);
    const int32_t end = (count - 1) * interval;
    const int32_t never = 0x40000000;
    int32_t next1 = never, next2 = never, next3 = never, next4 = never;
    int32_t period1 = 0, period2 = 0, period3 = 0, period4 = 0;
    int shift3 = 0;
    if (audio->enable) {
        if (audio->playingCh1 && audio->ch1.envelope.dead != 2) {
            period1 = 4 * (2048 - audio->ch1.control.frequency) * audio->timingFactor;
            next1 = audio->ch1.lastUpdate + period1 - start;
        }
        if (audio->playingCh2 && audio->ch2.envelope.dead != 2) {
            period2 = 4 * (2048 - audio->ch2.control.frequency) * audio->timingFactor;
            next2 = audio->ch2.lastUpdate + period2 - start;
        }
        if (audio->playingCh3) {
            static const uint8_t shifts[4] = { 4, 0, 1, 2 };
            period3 = 2 * (2048 - audio->ch3.rate) * audio->timingFactor;
            next3 = audio->ch3.nextUpdate - start;
            shift3 = audio->ch3.volume > 3 ? 2 : shifts[audio->ch3.volume];
        }
        if (audio->playingCh4) {
            period4 = audio->ch4.ratio ? 2 * audio->ch4.ratio : 1;
            period4 = (period4 << audio->ch4.frequency) * 8 * audio->timingFactor;
            next4 = audio->ch4.lastEvent + period4 - start;
        }
    }
    int32_t t = 0;
    // The noise's average of several steps is for one sample: the one after it goes back to the last step's level.
    bool again = true;
    for (;;) {
        int32_t next = next1 < next2 ? next1 : next2;
        if (next3 < next) next = next3;
        if (next4 < next) next = next4;
        t += interval;
        if (!again && next > t) t += (int32_t) ((uint32_t) (next - t + interval - 1) / interval) * interval;
        if (t > end) break;
        again = false;
        if (t >= next1) {
            int steps = 0;
            do ++steps, next1 += period1; while (t >= next1);
            audio->ch1.index = (audio->ch1.index + steps) & 7;
            audio->ch1.lastUpdate += steps * period1;
            _updateSquareSample(&audio->ch1);
        }
        if (t >= next2) {
            int steps = 0;
            do ++steps, next2 += period2; while (t >= next2);
            audio->ch2.index = (audio->ch2.index + steps) & 7;
            audio->ch2.lastUpdate += steps * period2;
            _updateSquareSample(&audio->ch2);
        }
        if (t >= next3) {
            int steps = 0;
            do ++steps, next3 += period3; while (t >= next3);
            audio->ch3.window = (audio->ch3.window + steps) & 0x1F;
            int sample = audio->ch3.wavedata8[audio->ch3.window >> 1];
            if (!(audio->ch3.window & 1)) sample >>= 4;
            sample &= 0xF;
            if (audio->ch3.volume > 3) sample += sample << 1;
            audio->ch3.sample = sample >> shift3;
            audio->ch3.nextUpdate += steps * period3;
            audio->ch3.readable = true;
        }
        if (t >= next4) {
            int lsb, steps = 0, high = 0;
            const int coeff = audio->ch4.power ? 0x60 : 0x6000;
            do {
                lsb = audio->ch4.lfsr & 1;
                audio->ch4.lfsr >>= 1;
                audio->ch4.lfsr ^= lsb * coeff;
                ++steps;
                high += lsb;
                next4 += period4;
            } while (t >= next4);
            audio->ch4.sample = lsb * audio->ch4.envelope.currentVolume;
            audio->ch4.nSamples += steps;
            audio->ch4.samples += high * audio->ch4.envelope.currentVolume;
            audio->ch4.lastEvent += steps * period4;
            again = true;
        }
        level(audio, sound, (int) ((unsigned) t / interval));
    }
    if (audio->style == GB_AUDIO_DMG && audio->enable && audio->playingCh3 && audio->ch3.readable &&
         start + end - audio->ch3.nextUpdate + period3 >= 4) {
        audio->ch3.readable = false;
    }
    pd_gb_sound_pass(sound, count);
    audio->sampleIndex += count;
    if (audio->sampleIndex == GB_MAX_SAMPLES) {
        audio->lastSample += interval * GB_MAX_SAMPLES;
        audio->sampleIndex = 0;
    }
}

static void _sample(struct mTiming* timing, void* user, uint32_t cyclesLate) {
    struct GBAudio* audio = user;
    if (!pd_gb_sound_of(audio)) {
        mgbaSample(timing, user, cyclesLate);
        return;
    }
    GBAudioSample(audio, mTimingCurrentTime(audio->timing));
    mTimingSchedule(timing, &audio->sampleEvent, audio->sampleInterval * audio->timingFactor - cyclesLate);
}
