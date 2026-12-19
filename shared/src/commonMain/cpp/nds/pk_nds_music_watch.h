// STEADY music on the DS: whether the copy that plays the song (pk_nds_music.h) has gone dead. A copy taken at a bad
// moment - the sound driver waiting on the stopped ARM9, or a volume the ARM9 was about to bring up - plays nothing for
// as long as the song lasts, and nothing said so (a bug report, 1.7.1-beta.3: over five minutes of silence in Boundless
// Black 2 on a phone, the log reading "DS copy playing song 1104"). Copied again then, the silent stretch doubling each
// time, so a song that really is quiet costs a handful of copies at most.
#pragma once

#include <cstdint>

class PkNdsMusicWatch {
public:
    // After a frame of the copy's was read: its sound ([frames] stereo samples in [pcm]), the song the game plays and
    // its player's state (pk_nds_bgm / pk_nds_bgm_state). True: copy it again.
    bool dead(const int16_t* pcm, int frames, int bgm, int state)
    {
        if (bgm != song) { song = bgm; quiet = tries = 0; }
        // No song (0, or Gen 5's 0xFFFF), or the game has it at volume 0: silence is what there is to hear.
        if (frames <= 0 || bgm <= 0 || bgm == 0xFFFF || (state >= 0 && !(state & 0xFFFF))) { quiet = 0; return false; }
        for (int i = 0; i < frames * 2; i++) {
            if (pcm[i] > HEARD || pcm[i] < -HEARD) { quiet = tries = 0; return false; }
        }
        if (tries >= MAX_TRIES || ++quiet < (FIRST << tries)) return false;
        quiet = 0;
        tries++;
        return true;
    }

private:
    static constexpr int HEARD = 8, FIRST = 120 /* copy frames: 2 s */, MAX_TRIES = 4;
    int song = -1, quiet = 0, tries = 0;
};
