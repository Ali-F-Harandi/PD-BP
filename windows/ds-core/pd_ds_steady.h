// FF MUSIC STEADY for a DS game (the app's, EmulatorEngine's dsMusic*: keep in step). While the host fast-forwards, the
// song the game plays comes from a copy of its sound side (pk_nds_music.h) at 1x, by the clock, and the host plays every
// sample of it (PD_ENV_SET_AUDIO_REALTIME).
#pragma once

#include <chrono>
#include <cstdint>

#include "libretro.h"
#include "pd_env.h"
#include "pk_nds_cores.h"
#include "pk_nds_music_watch.h"

class SteadyMusic {
public:
    // The host plays real-speed sound under FF: STEADY is offered.
    bool connect(retro_environment_t environment)
    {
        env = environment;
        return host = env && env(PD_ENV_SET_AUDIO_REALTIME, nullptr);
    }
    // Another game, or a state loaded: the copy is of what was playing.
    void reset() { stop(); failed = false; }
    // Each frame after the game's, [wanted] while FF runs on STEADY: true = the copy has the sound, [frames] of it in
    // [out] (0 = none due yet). False: the game's own (a cart whose sound isn't mapped, or the copy didn't start).
    bool tick(bool wanted, double sampleRate, int16_t* out, int room, int& frames)
    {
        frames = 0;
        const int song = host && wanted && !failed ? pk_ndsm_bgm() : -1;
        if (song < 0) { stop(); return false; }
        // A copy is due when FF comes on and for each new song: once the sound driver has had it for a few frames and no
        // fade runs (a copy taken in between never starts the song, or stays silent), or after MAX_WAIT whatever.
        const int state = pk_ndsm_bgm_state();
        if (state != seen) { seen = state; seenFrames = 0; } else ++seenFrames;
        const bool settled = state >= 0 && seenFrames >= SETTLE;
        if (!on && wait < 0) wait = SETTLE;
        else if (on && song != playing) {
            // 0: the game fading its song out before the next.
            if (song == 0) pk_ndsm_music_fade_out(FADE); else wait = 0;
        } else if (on && wait < 0 && settled && state != copied) {
            // The same song paused, faded or resumed since the copy, which can't follow.
            if ((state & 0xFFFF) == 0) pk_ndsm_music_fade_out(FADE); else wait = SETTLE;
            copied = state;
        }
        playing = song;
        if (wait >= 0 && ++wait > SETTLE && (settled || wait > MAX_WAIT)) {
            wait = -1;
            copied = state;
            if (!on) due = now();
            if (!pk_ndsm_music_start()) { failed = true; stop(); return false; }
            on = true;
        }
        realtime(on);
        if (!on) return true;            // the copy is coming: silence, not the song sped up for a moment
        const double behind = now() - due;
        if (behind < 0) return true;
        if (behind > 0.1) due = now();   // the game stood still (a menu of the host's, a long frame): on from here
        frames = pk_ndsm_music_read(out, room);
        if (watch.dead(out, frames, song, state)) pk_ndsm_music_start();   // it plays nothing: copied again
        due += frames / sampleRate;
        return true;
    }

private:
    static constexpr int SETTLE = 4, MAX_WAIT = 300, FADE = 30;
    retro_environment_t env = nullptr;
    bool host = false, on = false, failed = false, told = false;
    int wait = -1, playing = -1, seen = -2, seenFrames = 0, copied = -1;
    PkNdsMusicWatch watch;
    double due = 0;                      // when the next frame of the copy is
    static double now()
    {
        return std::chrono::duration<double>(std::chrono::steady_clock::now().time_since_epoch()).count();
    }
    void realtime(bool yes)
    {
        if (yes == told || !env) return;
        told = yes;
        env(PD_ENV_SET_AUDIO_REALTIME, &yes);
    }
    void stop()
    {
        if (on) pk_ndsm_music_stop();
        on = false;
        wait = playing = copied = -1;
        realtime(false);
    }
};
