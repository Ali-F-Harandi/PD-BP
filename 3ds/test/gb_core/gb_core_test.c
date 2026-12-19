// 3ds/emu/pd_sm83.c against mGBA's own SM83Run: the same ROM, save and buttons on both, everything the game can see
// compared after every frame. Usage: pd_gb_core_test ROM [SAVE|-] [FRAMES] [SEED]
// The save is read into memory, never written. An even SEED saves and loads states on the way, one in three skips frames.
#include <mgba/core/config.h>
#include <mgba/core/core.h>
#include <mgba/core/log.h>
#include <mgba/gb/core.h>
#include <mgba/internal/gb/gb.h>
#include <mgba/internal/gb/renderers/software.h>
#include <mgba/internal/sm83/sm83.h>
#include <mgba-util/vfs.h>

#include "pd_gb_sound.h"
#include "pk_gb_audio.h"

#include <math.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <time.h>

#undef SM83Run
void SM83Run(struct SM83Core* cpu);
void pd_sm83_run(struct SM83Core* cpu);
static bool fast;
bool pd_test_stock; // pd_gb_draw.inc's
void pd_test_run(struct SM83Core* cpu);
void pd_test_run(struct SM83Core* cpu) { (fast ? pd_sm83_run : SM83Run)(cpu); }

static void quiet(struct mLogger* l, int c, enum mLogLevel v, const char* f, va_list a) {
    (void) l, (void) c, (void) v, (void) f, (void) a;
}
static struct mLogger logger = { .log = quiet };

static struct mCore* boot(const char* rom, const void* save, size_t size, color_t* pixels) {
    struct mCore* core = GBCoreCreate();
    core->init(core);
    mCoreInitConfig(core, NULL);
    core->opts.skipBios = true;
    core->opts.useBios = false;
    core->setVideoBuffer(core, pixels, 256);
    core->setAudioBufferSize(core, 2048);
    if (!mCoreLoadFile(core, rom)) { fprintf(stderr, "can't load %s\n", rom); exit(2); }
    struct VFile* vf = VFileMemChunk(save, size);
    core->loadSave(core, vf);
    core->rtc.override = RTC_FAKE_EPOCH;
    core->rtc.value = 1700000000000LL;
    core->reset(core);
    ((struct GB*) core->board)->audio.masterVolume = 0x80; // the app's (pk_gb_settings)
    return core;
}

static double now(void) {
    struct timespec t;
    clock_gettime(CLOCK_MONOTONIC, &t);
    return t.tv_sec + t.tv_nsec / 1e9;
}

#define SAME(what, x, y) do { \
        if ((x) != (y)) { printf("  %s: mGBA %llx, ours %llx\n", what, (unsigned long long) (x), (unsigned long long) (y)); same = false; } \
    } while (0)
#define SAME_MEM(what, x, y, n) do { \
        const uint8_t *x_ = (const uint8_t*) (x), *y_ = (const uint8_t*) (y); \
        if (memcmp(x_, y_, n)) { size_t i_ = 0; while (x_[i_] == y_[i_]) i_++; \
            printf("  %s +%zx: mGBA %02x, ours %02x\n", what, i_, x_[i_], y_[i_]); same = false; } \
    } while (0)

static bool compare(struct mCore* a, struct mCore* b, const color_t* pa, const color_t* pb, bool drawn) {
    struct GB *x = a->board, *y = b->board;
    bool same = true;
    SAME("pc", x->cpu->pc, y->cpu->pc);
    SAME("af", x->cpu->af, y->cpu->af);
    SAME("bc", x->cpu->bc, y->cpu->bc);
    SAME("de", x->cpu->de, y->cpu->de);
    SAME("hl", x->cpu->hl, y->cpu->hl);
    SAME("sp", x->cpu->sp, y->cpu->sp);
    // The clock is the two together: mGBA folds one into the other at each event, and a RETI's isn't one for ours.
    SAME("clock", x->timing.masterCycles + x->cpu->cycles, y->timing.masterCycles + y->cpu->cycles);
    SAME("next event", x->cpu->nextEvent - x->cpu->cycles, y->cpu->nextEvent - y->cpu->cycles);
    SAME("state", x->cpu->executionState, y->cpu->executionState);
    SAME("halted", x->cpu->halted, y->cpu->halted);
    SAME("irq", x->cpu->irqPending, y->cpu->irqPending);
    SAME("ime", x->memory.ime, y->memory.ime);
    SAME("ie", x->memory.ie, y->memory.ie);
    SAME("divider", x->timer.internalDiv, y->timer.internalDiv);
    SAME("bank", x->memory.currentBank, y->memory.currentBank);
    SAME("sram writes", x->sramDirty, y->sramDirty);
    SAME_MEM("io", x->memory.io, y->memory.io, sizeof x->memory.io);
    SAME_MEM("hram", x->memory.hram, y->memory.hram, sizeof x->memory.hram);
    SAME_MEM("wram", x->memory.wram, y->memory.wram, GB_SIZE_WORKING_RAM);
    SAME_MEM("vram", x->video.vram, y->video.vram, GB_SIZE_VRAM);
    SAME_MEM("oam", &x->video.oam, &y->video.oam, sizeof x->video.oam);
    if (x->sramSize) SAME_MEM("sram", x->memory.sram, y->memory.sram, x->sramSize);
    if (drawn) SAME_MEM("picture", pa, pb, 256 * 224 * sizeof *pa);
    return same;
}

// The channels as they stand: what the game can read back and what the next sample is made from.
static bool compare_sound(const struct GBAudio* x, const struct GBAudio* y) {
    bool same = true;
#define CH(f) SAME("sound " #f, x->f, y->f)
    CH(ch1.index); CH(ch1.sample); CH(ch1.lastUpdate); CH(ch1.control.frequency); CH(ch1.envelope.currentVolume);
    CH(ch2.index); CH(ch2.sample); CH(ch2.lastUpdate); CH(ch2.control.frequency); CH(ch2.envelope.currentVolume);
    CH(ch3.window); CH(ch3.sample); CH(ch3.nextUpdate); CH(ch3.readable); CH(ch3.volume);
    CH(ch4.lfsr); CH(ch4.sample); CH(ch4.samples); CH(ch4.nSamples); CH(ch4.lastEvent);
    CH(playingCh1); CH(playingCh2); CH(playingCh3); CH(playingCh4); CH(frame); CH(lastSample); CH(sampleIndex);
    return same;
}

int main(int argc, char** argv) {
    if (argc < 2) { fprintf(stderr, "usage: pd_gb_core_test ROM [SAVE|-] [FRAMES] [SEED]\n"); return 2; }
    mLogSetDefaultLogger(&logger);
    int frames = argc > 3 ? atoi(argv[3]) : 20000;
    uint32_t seed = argc > 4 ? (uint32_t) atoi(argv[4]) : 1;
    static uint8_t save[0x20030];
    size_t size = 0x8000;
    memset(save, 0xFF, sizeof save);
    bool states = seed % 2 == 0, skips = seed % 3 == 0;
    FILE* f = argc > 2 && strcmp(argv[2], "-") ? fopen(argv[2], "rb") : NULL;
    if (f) { size = fread(save, 1, sizeof save, f); fclose(f); }
    static color_t pa[256 * 256], pb[256 * 256];
    struct mCore* a = boot(argv[1], save, size, pa);
    struct mCore* b = boot(argv[1], save, size, pb);
    // Each one's sound as the console hears it: the app's resampler over mGBA's samples, and ours.
    struct pk_gb_audio soundA;
    struct pd_gb_sound soundB;
    pk_gb_audio_attach(&soundA, a, 32728.498);
    pd_gb_sound_attach(&soundB, b, 32728.498);
    pd_gb_sound_pass(&soundB, 32); // mGBA's first batch of 32 goes out before any was made
    FILE* wav = getenv("PD_GB_PCM") ? fopen(getenv("PD_GB_PCM"), "wb") : NULL; // mGBA left / right, ours left / right
    double power = 0, error = 0, ta = 0, tb = 0;
    int worst = 0;
    uint32_t keys = 0, r = seed * 2654435761u + 1;
    int hold = 0;
    for (int i = 0; i < frames; i++) {
        if (!hold--) {
            r = r * 1664525u + 1013904223u;
            // Mostly walking and A, at times B / START / SELECT: through the title, into the field, menus and battles.
            static const uint32_t pick[16] = { 1, 1, 1, 0x40, 0x80, 0x20, 0x10, 0x40, 0x80, 0x20, 0x10, 2, 2, 8, 4, 1 };
            uint32_t p = (r >> 16) & 15;
            bool tap = pick[p] < 16;
            keys = keys ? 0 : pick[p];
            hold = keys ? (tap ? 4 : 10 + (int) ((r >> 20) & 31)) : 6;
        }
        a->setKeys(a, keys);
        b->setKeys(b, keys);
        double t = now();
        fast = false;
        pd_test_stock = true;
        a->runFrame(a);
        double m = now();
        fast = true;
        pd_test_stock = false;
        // Two frames in three undrawn, as the session catches up on an Old 3DS (pd_session_run_frame).
        struct GB* gb = b->board;
        bool sgb = (gb->model & GB_MODEL_SGB) && ((struct GBVideoSoftwareRenderer*) gb->video.renderer)->sgbCommandHeader;
        bool drawn = !skips || i % 3 == 2 || sgb;
        gb->video.frameskipCounter = drawn ? 0 : 1;
        b->runFrame(b);
        tb += now() - m;
        ta += m - t;
        // With the screen switched off part way, the lines below keep an older picture: one that was skipped, on ours.
        // That's gone with the next whole one; a wrong palette or border would stay.
        static int off;
        if (drawn) off = memcmp(pa, pb, sizeof pa) ? off + 1 : 0;
        bool same = compare(a, b, pa, pb, drawn && (!skips || off > 4));
        same = compare_sound(&((struct GB*) a->board)->audio, &((struct GB*) b->board)->audio) && same;
        // Ours hands out a batch as far as it's made, mGBA's whole ones: what both have is compared.
        static int16_t pcmA[16384], pcmB[16384];
        static int na, nb;
        na += pk_gb_audio_read(&soundA, pcmA + na * 2, 4096);
        nb += pd_gb_sound_read(&soundB, pcmB + nb * 2, 4096);
        int both = na < nb ? na : nb;
        if (!states && abs(na - nb) > 16) SAME("samples", na, nb);
        for (int n = 0; n < both * 2; n++) {
            int off = pcmA[n] - pcmB[n];
            power += (double) pcmA[n] * pcmA[n];
            error += (double) off * off;
            if (abs(off) > worst) worst = abs(off);
        }
        for (int n = 0; wav && n < both; n++) { fwrite(pcmA + n * 2, 2, 2, wav); fwrite(pcmB + n * 2, 2, 2, wav); }
        memmove(pcmA, pcmA + both * 2, (size_t) (na -= both) * 4);
        memmove(pcmB, pcmB + both * 2, (size_t) (nb -= both) * 4);
        if (!same) { printf("DIFFERENT at frame %d (seed %u): %s\n", i, seed, argv[1]); return 1; }
        // A save and a load in the middle of it all, as a savestate is made (mGBA hands out the batch it was in twice, so
        // the sound is only compared without).
        if (states && i % 997 == 996) {
            static uint8_t sa[0x20000], sb[0x20000];
            a->saveState(a, sa);
            b->saveState(b, sb);
            a->loadState(a, sa);
            b->loadState(b, sb);
        }
    }
    printf("same for %d frames: mGBA %.1f us a frame, ours %.1f; the sound %.0f dB under it, %d at most (%s)\n", frames, ta / frames * 1e6, tb / frames * 1e6, !states && power > 0 && error > 0 ? 10 * log10(power / error) : 0, worst,
           argv[1]);
    return 0;
}
