// STEADY music on the DS: whether the song is streamed. A streamed song is a recording on the cart, not notes: the ARM9
// keeps reading the next piece of it into a small buffer that one or two channels loop. The copy that plays a song at 1x
// (pk_nds_music.h) has its ARM9 stopped, so it would play the same half second for as long as FF is on (Boundless Black
// 2's 2447, 2453 and 2481: 516 ms, over and over). The game's own sound, SPED-UP, is what such a song can have.
//
// Told by the buffer: a channel looping a sample whose bytes change under it. An instrument's never do. A sound capture
// unit's buffer does, played back by channels 1 and 3 as reverb (Platinum's opening): that's the sound unit's own work,
// which goes on in the copy, so those are left out.
#pragma once

#include <cstdint>

struct PkNdsLoopChannel { uint32_t cnt, src, bytes; };   // SOUNDxCNT, the sample's address, its length with the loop

class PkNdsStreamWatch {
public:
    // Once a frame (more does no harm), with the game's 16 channels as they are and where its two sound capture units write
    // (SNDCAPxDAD; 0 = not running).
    template <typename Read32>
    bool streamed(const PkNdsLoopChannel (&now)[16], const uint32_t (&capture)[2], Read32 read32)
    {
        bool any = false;
        for (int i = 0; i < 16; i++) {
            const PkNdsLoopChannel& c = now[i];
            Seen& s = seen[i];
            // Playing (bit 31), looping (bits 27-28 = 1), a sample (format 3 is PSG / noise), in main RAM.
            const bool loops = (c.cnt >> 31) && ((c.cnt >> 27) & 3) == 1 && ((c.cnt >> 29) & 3) != 3
                && (c.src >> 24) == 2 && c.bytes >= MIN_BYTES && !within(c, capture[0]) && !within(c, capture[1]);
            if (!loops) { s = Seen {}; continue; }
            uint32_t sum = 2166136261u;
            for (uint32_t k = 0; k < WORDS; k++) sum = (sum ^ read32((c.src + c.bytes / WORDS * k) & ~3u)) * 16777619u;
            if (s.src != c.src || s.bytes != c.bytes) s = Seen {c.src, c.bytes, sum, 0};
            else if (s.sum != sum) { s.sum = sum; s.changes++; }
            // Twice: once can be a savestate loaded, or a song's samples replaced under its last note.
            any |= s.changes >= 2;
        }
        return any;
    }

private:
    static bool within(const PkNdsLoopChannel& c, uint32_t at) { return at >= c.src && at < c.src + c.bytes; }
    static constexpr uint32_t WORDS = 32, MIN_BYTES = 1024;
    struct Seen { uint32_t src = 0, bytes = 0, sum = 0, changes = 0; };
    Seen seen[16];
};
