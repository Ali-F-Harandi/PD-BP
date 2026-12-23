// Which DS songs STEADY can't copy (pk_nds_music_stream.h): the ones streamed from the cart, and nothing else.
#include "pk_nds_music_stream.h"

#include <cstdio>
#include <vector>

static std::vector<uint32_t> ram(1 << 16);
static uint32_t read32(uint32_t addr) { return ram[(addr & 0x3FFFF) >> 2]; }
static int failed = 0;
#define CHECK(x) do { if (!(x)) { printf("line %d: %s\n", __LINE__, #x); failed++; } } while (0)

// [frames] of a channel looping [bytes] at [src], refilled each frame when [refill]: whether it ends up taken for a stream.
static bool run(uint32_t cnt, bool refill, uint32_t capture, int frames = 20, uint32_t src = 0x02001000, uint32_t bytes = 0x4000)
{
    PkNdsStreamWatch watch;
    PkNdsLoopChannel ch[16] = {};
    ch[1] = {cnt, src, bytes};
    const uint32_t captures[2] = {capture, 0};
    bool streamed = false;
    for (int f = 0; f < frames; f++) {
        if (refill) for (uint32_t i = 0; i < bytes / 4; i++) ram[((src & 0x3FFFF) >> 2) + i] = f * 7919u + i;
        streamed = watch.streamed(ch, captures, read32);
    }
    return streamed;
}

int main()
{
    const uint32_t pcm16Loop = 0xA800007F, adpcmLoop = 0xC8400232, adpcmOnce = 0xD0140354, psg = 0xE3300332;
    CHECK(run(pcm16Loop, true, 0));                  // Boundless Black 2's battle song
    CHECK(!run(pcm16Loop, false, 0));                // an instrument's sample, held
    CHECK(!run(adpcmLoop, false, 0));
    CHECK(!run(adpcmOnce, true, 0));                 // a one-shot isn't a stream's buffer
    CHECK(!run(psg, true, 0));
    CHECK(!run(pcm16Loop & 0x7FFFFFFF, true, 0));    // stopped
    CHECK(!run(pcm16Loop, true, 0x02001000));        // Platinum's opening: the sound unit's own reverb buffer
    CHECK(run(pcm16Loop, true, 0x02009000));         // ... another buffer's reverb beside a stream
    CHECK(!run(pcm16Loop, true, 0, 2));              // one change: a savestate loaded
    printf(failed ? "%d failed\n" : "ok\n", failed);
    return failed != 0;
}
